import Darwin
import Foundation

private let helperVersion = "1.0.4"
private let socketPath = "/var/run/ext4silicon-helper.sock"
private let allowedQemuBinaries: Set<String> = [
    "/opt/homebrew/bin/qemu-system-aarch64",
    "/usr/local/bin/qemu-system-aarch64",
]

private let deviceRegex = try! NSRegularExpression(pattern: "^/dev/r?disk[0-9]+(s[0-9]+)?$")
private let luksMagic: [UInt8] = [0x4C, 0x55, 0x4B, 0x53, 0xBA, 0xBE]

private struct HelperRequest: Decodable {
    let action: String
    let deviceNode: String?
    let qemuBinary: String?
    let kernelPath: String?
    let initramfsPath: String?
    let isoPath: String?
    let ovlDir: String?
    let readOnly: Bool?
    let ctrlSockPath: String?
    let pidFilePath: String?
    let logFilePath: String?
    let pkgCachePath: String?
    let pkgCacheReadOnly: Bool?
    let pid: Int32?
}

private struct HelperResponse: Encodable {
    let ok: Bool
    let version: String?
    let probe: String?
    let pid: Int32?
    let code: String?
    let error: String?

    init(
        ok: Bool,
        version: String? = nil,
        probe: String? = nil,
        pid: Int32? = nil,
        code: String? = nil,
        error: String? = nil
    ) {
        self.ok = ok
        self.version = version
        self.probe = probe
        self.pid = pid
        self.code = code
        self.error = error
    }
}

private func isValidDeviceNode(_ path: String) -> Bool {
    let range = NSRange(location: 0, length: path.utf16.count)
    return deviceRegex.firstMatch(in: path, options: [], range: range) != nil
}

private func homeDirectory(for uid: uid_t) -> String? {
    guard let pw = getpwuid(uid), let dir = pw.pointee.pw_dir else { return nil }
    return String(cString: dir)
}

private func isAllowedUserPath(_ path: String, userHome: String) -> Bool {
    let standardized = URL(fileURLWithPath: path).standardizedFileURL.path
    let allowedRoot = URL(fileURLWithPath: userHome).appendingPathComponent(".ext4silicon").standardizedFileURL.path
    return standardized == allowedRoot || standardized.hasPrefix(allowedRoot + "/")
}

private func probePartition(deviceNode: String) -> HelperResponse {
    guard isValidDeviceNode(deviceNode) else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "Invalid device node: \(deviceNode)")
    }

    let rawNode = deviceNode.replacingOccurrences(of: "/dev/disk", with: "/dev/rdisk")
    let blockNode = rawNode.replacingOccurrences(of: "/dev/rdisk", with: "/dev/disk")

    func readHeader(path: String) -> (bytes: [UInt8]?, errNo: Int32) {
        let fd = open(path, O_RDONLY)
        if fd < 0 {
            return (nil, errno)
        }
        defer { close(fd) }
        var buffer = [UInt8](repeating: 0, count: 4096)
        let capacity = buffer.count
        var total = 0
        while total < capacity {
            let remaining = capacity - total
            let n = buffer.withUnsafeMutableBytes { ptr -> Int in
                guard let base = ptr.baseAddress else { return -1 }
                return read(fd, base.advanced(by: total), remaining)
            }
            if n < 0 {
                return (nil, errno)
            }
            if n == 0 {
                break
            }
            total += n
        }
        return (Array(buffer.prefix(total)), 0)
    }

    var result = readHeader(path: rawNode)
    if result.bytes == nil || (result.bytes?.count ?? 0) < 2048 {
        let fallback = readHeader(path: blockNode)
        if let fbBytes = fallback.bytes, fbBytes.count >= 2048 {
            result = fallback
        } else if result.errNo == EPERM || fallback.errNo == EPERM {
            return HelperResponse(
                ok: false,
                code: "FDA_REQUIRED",
                error: "Operation not permitted reading \(rawNode) (errno=\(EPERM)). Enable Full Disk Access for Ext4Silicon."
            )
        } else {
            let msg = String(cString: strerror(fallback.errNo != 0 ? fallback.errNo : result.errNo))
            return HelperResponse(ok: false, code: "IO_ERROR", error: "Failed reading \(rawNode): \(msg)")
        }
    }

    guard let bytes = result.bytes, bytes.count >= 1082 else {
        return HelperResponse(ok: true, probe: "UNKNOWN")
    }

    if bytes.count >= luksMagic.count && Array(bytes[0..<luksMagic.count]) == luksMagic {
        return HelperResponse(ok: true, probe: "LUKS_ENCRYPTED")
    }

    if bytes[1080] == 0x53 && bytes[1081] == 0xEF {
        return HelperResponse(ok: true, probe: "PLAIN_EXT4")
    }

    return HelperResponse(ok: true, probe: "UNKNOWN")
}

private func runProcess(executable: String, arguments: [String]) -> (exitCode: Int32, output: String) {
    let process = Process()
    process.executableURL = URL(fileURLWithPath: executable)
    process.arguments = arguments

    let pipe = Pipe()
    process.standardOutput = pipe
    process.standardError = pipe

    do {
        try process.run()
        // Drain pipe BEFORE waitUntilExit to prevent 64KB pipe-buffer deadlock (e.g. `ps -eo`)
        let data = pipe.fileHandleForReading.readDataToEndOfFile()
        process.waitUntilExit()
        let out = String(data: data, encoding: .utf8) ?? ""
        return (process.terminationStatus, out)
    } catch {
        return (-1, error.localizedDescription)
    }
}

private func runDaemonizingProcess(executable: String, arguments: [String], outputFile: String) -> (exitCode: Int32, output: String) {
    // Use a regular file (NOT a Pipe) so the daemonized child inheriting stdout/stderr
    // never keeps an EOF-blocking pipe open after the launcher process exits.
    FileManager.default.createFile(atPath: outputFile, contents: nil)
    guard let outHandle = FileHandle(forWritingAtPath: outputFile) else {
        return (-1, "Could not open launch output file \(outputFile)")
    }
    defer { try? outHandle.close() }

    let process = Process()
    process.executableURL = URL(fileURLWithPath: executable)
    process.arguments = arguments
    process.standardInput = FileHandle.nullDevice
    process.standardOutput = outHandle
    process.standardError = outHandle

    do {
        try process.run()
        process.waitUntilExit()
        let out = (try? String(contentsOfFile: outputFile, encoding: .utf8)) ?? ""
        return (process.terminationStatus, out)
    } catch {
        return (-1, error.localizedDescription)
    }
}

private func launchQemu(req: HelperRequest, callerUid: uid_t, callerGid: gid_t) -> HelperResponse {
    guard let userHome = homeDirectory(for: callerUid) else {
        return HelperResponse(ok: false, code: "AUTH_ERROR", error: "Could not resolve caller home directory.")
    }
    guard
        let qemuBinary = req.qemuBinary,
        let kernelPath = req.kernelPath,
        let initramfsPath = req.initramfsPath,
        let isoPath = req.isoPath,
        let ovlDir = req.ovlDir,
        let deviceNode = req.deviceNode,
        let ctrlSockPath = req.ctrlSockPath,
        let pidFilePath = req.pidFilePath,
        let logFilePath = req.logFilePath
    else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "Missing required launch_qemu parameters.")
    }

    guard allowedQemuBinaries.contains(qemuBinary), FileManager.default.isExecutableFile(atPath: qemuBinary) else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "Unsupported QEMU binary: \(qemuBinary)")
    }
    guard isValidDeviceNode(deviceNode) else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "Invalid device node: \(deviceNode)")
    }

    var userPaths = [kernelPath, initramfsPath, isoPath, ovlDir, ctrlSockPath, pidFilePath, logFilePath]
    if let pkgCachePath = req.pkgCachePath {
        userPaths.append(pkgCachePath)
    }
    for p in userPaths {
        guard isAllowedUserPath(p, userHome: userHome) else {
            return HelperResponse(ok: false, code: "INVALID_ARG", error: "Path outside ~/.ext4silicon: \(p)")
        }
    }

    // Best-effort unmount of any macOS partition on this device node before passing raw block device
    _ = runProcess(executable: "/usr/sbin/diskutil", arguments: ["unmount", "force", deviceNode])

    let isReadOnly = req.readOnly ?? false
    let targetDriveSpec = isReadOnly
        ? "file=\(deviceNode),format=raw,if=virtio,cache=none,readonly=on"
        : "file=\(deviceNode),format=raw,if=virtio,cache=none"

    var qemuArgs: [String] = [
        "-daemonize",
        "-pidfile", pidFilePath,
        "-M", "virt,highmem=on",
        "-accel", "hvf",
        "-cpu", "host",
        "-smp", "2",
        "-m", "2048",
        "-kernel", kernelPath,
        "-initrd", initramfsPath,
        "-append", "console=ttyAMA0 alpine_dev=vda:iso9660 modloop=/boot/modloop-virt modules=loop,squashfs,iso9660,virtio_blk,virtio_net,virtio_console,virtio_balloon,af_packet,ext4,dm_crypt",
        "-drive", "file=\(isoPath),format=raw,readonly=on,if=virtio",
        "-drive", "file=fat:ro:\(ovlDir),format=raw,if=virtio,readonly=on",
        "-drive", "\(targetDriveSpec)",
    ]
    if let pkgCachePath = req.pkgCachePath {
        let cacheSpec = (req.pkgCacheReadOnly ?? false)
            ? "file=\(pkgCachePath),format=raw,if=virtio,readonly=on"
            : "file=\(pkgCachePath),format=raw,if=virtio"
        qemuArgs.append(contentsOf: ["-drive", cacheSpec])
    }
    qemuArgs.append(contentsOf: [
        "-netdev", "vmnet-shared,id=net0",
        "-device", "virtio-net-pci,netdev=net0",
        "-device", "virtio-balloon-pci,free-page-reporting=on",
        "-device", "virtio-serial-pci",
        "-chardev", "socket,id=ctrl,path=\(ctrlSockPath),server=on,wait=off",
        "-device", "virtserialport,chardev=ctrl,name=ext4silicon.ctrl",
        "-display", "none",
        "-serial", "file:\(logFilePath)",
    ])

    let launchErrFile = logFilePath + ".launch"
    let launchResult = runDaemonizingProcess(executable: qemuBinary, arguments: qemuArgs, outputFile: launchErrFile)
    if FileManager.default.fileExists(atPath: launchErrFile) {
        _ = chown(launchErrFile, callerUid, callerGid)
    }
    if launchResult.exitCode != 0 {
        let out = launchResult.output.trimmingCharacters(in: .whitespacesAndNewlines)
        let isFda = out.localizedCaseInsensitiveContains("Operation not permitted")
        return HelperResponse(
            ok: false,
            code: isFda ? "FDA_REQUIRED" : "QEMU_ERROR",
            error: out.isEmpty ? "qemu-system-aarch64 exited with code \(launchResult.exitCode)" : out
        )
    }

    // Wait briefly for ctrl.sock and qemu.pid to appear, then hand ownership to caller user
    for _ in 0..<40 {
        if FileManager.default.fileExists(atPath: ctrlSockPath) && FileManager.default.fileExists(atPath: pidFilePath) {
            break
        }
        usleep(100_000)
    }

    if FileManager.default.fileExists(atPath: ctrlSockPath) {
        _ = chown(ctrlSockPath, callerUid, callerGid)
        _ = chmod(ctrlSockPath, 0o600)
    }
    if FileManager.default.fileExists(atPath: pidFilePath) {
        _ = chown(pidFilePath, callerUid, callerGid)
        _ = chmod(pidFilePath, 0o644)
    }
    if FileManager.default.fileExists(atPath: logFilePath) {
        _ = chown(logFilePath, callerUid, callerGid)
        _ = chmod(logFilePath, 0o644)
    }

    let pidString = (try? String(contentsOfFile: pidFilePath, encoding: .utf8))?
        .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    guard let qemuPid = Int32(pidString), qemuPid > 1 else {
        return HelperResponse(ok: false, code: "QEMU_ERROR", error: "QEMU started but pidfile was missing or invalid.")
    }

    return HelperResponse(ok: true, pid: qemuPid)
}

private func isQemuProcess(_ pid: Int32) -> Bool {
    guard pid > 1 else { return false }
    let res = runProcess(executable: "/bin/ps", arguments: ["-p", "\(pid)", "-o", "comm="])
    return res.exitCode == 0 && res.output.contains("qemu-system-aarch64")
}

private func killQemu(pid: Int32) -> HelperResponse {
    guard pid > 1 else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "Invalid PID.")
    }
    if !isQemuProcess(pid) {
        return HelperResponse(ok: true)
    }
    _ = kill(pid, SIGTERM)
    for _ in 0..<20 {
        if kill(pid, 0) != 0 {
            return HelperResponse(ok: true)
        }
        usleep(100_000)
    }
    if isQemuProcess(pid) {
        _ = kill(pid, SIGKILL)
    }
    return HelperResponse(ok: true)
}

private func cleanupOrphan(deviceNode: String) -> HelperResponse {
    guard isValidDeviceNode(deviceNode) else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "Invalid device node: \(deviceNode)")
    }
    let res = runProcess(executable: "/bin/ps", arguments: ["-eo", "pid=,command="])
    guard res.exitCode == 0 else { return HelperResponse(ok: true) }

    for rawLine in res.output.components(separatedBy: .newlines) {
        let line = rawLine.trimmingCharacters(in: .whitespaces)
        if line.isEmpty { continue }
        guard line.contains("qemu-system-aarch64"),
              line.contains("file=\(deviceNode)"),
              line.contains("ext4silicon")
        else { continue }

        let parts = line.split(maxSplits: 1, whereSeparator: { $0.isWhitespace })
        if let first = parts.first, let pid = Int32(first) {
            _ = killQemu(pid: pid)
        }
    }
    return HelperResponse(ok: true)
}

private func handleClient(fd: Int32) {
    defer { close(fd) }

    var callerUid: uid_t = 0
    var callerGid: gid_t = 0
    if getpeereid(fd, &callerUid, &callerGid) != 0 {
        sendResponse(fd: fd, response: HelperResponse(ok: false, code: "AUTH_ERROR", error: "getpeereid failed"))
        return
    }

    var requestData = Data()
    var chunk = [UInt8](repeating: 0, count: 4096)
    while requestData.count < 65_536 {
        let n = read(fd, &chunk, chunk.count)
        if n <= 0 { break }
        requestData.append(contentsOf: chunk[0..<n])
        if chunk[0..<n].contains(UInt8(ascii: "\n")) {
            break
        }
    }

    guard let line = String(data: requestData, encoding: .utf8)?
        .components(separatedBy: .newlines)
        .first?
        .trimmingCharacters(in: .whitespacesAndNewlines),
        !line.isEmpty,
        let jsonData = line.data(using: .utf8),
        let request = try? JSONDecoder().decode(HelperRequest.self, from: jsonData)
    else {
        sendResponse(fd: fd, response: HelperResponse(ok: false, code: "INVALID_JSON", error: "Malformed JSON request"))
        return
    }

    let response: HelperResponse
    switch request.action {
    case "ping":
        response = HelperResponse(ok: true, version: helperVersion)
    case "probe":
        response = probePartition(deviceNode: request.deviceNode ?? "")
    case "launch_qemu":
        response = launchQemu(req: request, callerUid: callerUid, callerGid: callerGid)
    case "kill_qemu":
        response = killQemu(pid: request.pid ?? -1)
    case "cleanup_orphan":
        response = cleanupOrphan(deviceNode: request.deviceNode ?? "")
    default:
        response = HelperResponse(ok: false, code: "UNKNOWN_ACTION", error: "Unsupported action: \(request.action)")
    }

    sendResponse(fd: fd, response: response)
}

private func sendResponse(fd: Int32, response: HelperResponse) {
    guard var data = try? JSONEncoder().encode(response) else { return }
    data.append(UInt8(ascii: "\n"))
    data.withUnsafeBytes { ptr in
        guard let base = ptr.baseAddress else { return }
        var sent = 0
        while sent < data.count {
            let n = write(fd, base.advanced(by: sent), data.count - sent)
            if n <= 0 { break }
            sent += n
        }
    }
}

private func runServer() -> Never {
    signal(SIGPIPE, SIG_IGN)
    unlink(socketPath)

    let serverFd = socket(AF_UNIX, SOCK_STREAM, 0)
    guard serverFd >= 0 else {
        perror("socket")
        exit(1)
    }

    var addr = sockaddr_un()
    addr.sun_family = sa_family_t(AF_UNIX)
    let maxLen = MemoryLayout.size(ofValue: addr.sun_path)
    _ = socketPath.withCString { cstr in
        strncpy(&addr.sun_path.0, cstr, maxLen - 1)
    }

    let addrLen = socklen_t(MemoryLayout<sockaddr_un>.size)
    let bindResult = withUnsafePointer(to: &addr) { ptr in
        ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sockPtr in
            bind(serverFd, sockPtr, addrLen)
        }
    }
    guard bindResult == 0 else {
        perror("bind")
        exit(1)
    }

    // Allow local user's Ext4Silicon.app to connect; caller UID is strictly checked via getpeereid
    chmod(socketPath, 0o666)

    guard listen(serverFd, 16) == 0 else {
        perror("listen")
        exit(1)
    }

    while true {
        let clientFd = accept(serverFd, nil, nil)
        if clientFd < 0 {
            if errno == EINTR { continue }
            usleep(50_000)
            continue
        }
        DispatchQueue.global(qos: .userInitiated).async {
            handleClient(fd: clientFd)
        }
    }
}

runServer()
