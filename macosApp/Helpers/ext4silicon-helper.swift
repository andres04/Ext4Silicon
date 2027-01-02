import Darwin
import Foundation

private let helperVersion = "2.1.1"
private let socketPath = "/var/run/ext4silicon-helper.sock"
private let allowedQemuBinaries: Set<String> = [
    "/opt/homebrew/bin/qemu-system-aarch64",
    "/usr/local/bin/qemu-system-aarch64",
]

private let deviceRegex = try! NSRegularExpression(pattern: "^/dev/r?disk[0-9]+(s[0-9]+)?$")
private let slotIdRegex = try! NSRegularExpression(pattern: "^[a-zA-Z0-9_]{1,32}$")
private let luksMagic: [UInt8] = [0x4C, 0x55, 0x4B, 0x53, 0xBA, 0xBE]
private let bitlockerMagic: [UInt8] = [0x2D, 0x46, 0x56, 0x45, 0x2D, 0x46, 0x53, 0x2D] // "-FVE-FS-" at offset 3
private let ntfsMagic: [UInt8] = [0x4E, 0x54, 0x46, 0x53, 0x20, 0x20, 0x20, 0x20] // "NTFS    " at offset 3
private let lvm2Magic: [UInt8] = [0x4C, 0x56, 0x4D, 0x32, 0x20, 0x30, 0x30, 0x31] // "LVM2 001"
private let lvm2Offsets: [Int] = [536, 24, 1560, 2072] // sectors 1, 0, 2, 3 + 24
private let xfsMagic: [UInt8] = [0x58, 0x46, 0x53, 0x42] // "XFSB" at offset 0
private let f2fsMagic: [UInt8] = [0x10, 0x20, 0xF5, 0xF2] // 0xF2F52010 LE at offset 1024
private let btrfsMagic: [UInt8] = [0x5F, 0x42, 0x48, 0x52, 0x66, 0x53, 0x5F, 0x4D] // "_BHRfS_M" at offset 65600
private let btrfsMagicOffset = 65_600 // 64 KiB + 0x40
private let probeReadLength = 69_632 // 68 KiB (4 KiB-aligned for /dev/rdiskX)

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
    let qmpSockPath: String?
    let pidFilePath: String?
    let logFilePath: String?
    let pkgCachePath: String?
    let pkgCacheReadOnly: Bool?
    let slotId: String?
    let lun: Int?
    let pid: Int32?
}

private struct HelperResponse: Encodable {
    let ok: Bool
    let version: String?
    let probe: String?
    let label: String?
    let pid: Int32?
    let code: String?
    let error: String?

    init(
        ok: Bool,
        version: String? = nil,
        probe: String? = nil,
        label: String? = nil,
        pid: Int32? = nil,
        code: String? = nil,
        error: String? = nil
    ) {
        self.ok = ok
        self.version = version
        self.probe = probe
        self.label = label
        self.pid = pid
        self.code = code
        self.error = error
    }
}

private func isValidDeviceNode(_ path: String) -> Bool {
    let range = NSRange(location: 0, length: path.utf16.count)
    return deviceRegex.firstMatch(in: path, options: [], range: range) != nil
}

private func isValidSlotId(_ slot: String) -> Bool {
    let range = NSRange(location: 0, length: slot.utf16.count)
    return slotIdRegex.firstMatch(in: slot, options: [], range: range) != nil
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
        var buffer = [UInt8](repeating: 0, count: probeReadLength)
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

    func readUInt32LE(_ offset: Int) -> UInt32 {
        guard offset + 4 <= bytes.count else { return 0 }
        return UInt32(bytes[offset])
            | (UInt32(bytes[offset + 1]) << 8)
            | (UInt32(bytes[offset + 2]) << 16)
            | (UInt32(bytes[offset + 3]) << 24)
    }

    func readCString(_ offset: Int, maxLen: Int) -> String? {
        guard offset >= 0 && offset < bytes.count else { return nil }
        let end = min(offset + maxLen, bytes.count)
        var slice: [UInt8] = []
        slice.reserveCapacity(end - offset)
        for i in offset..<end {
            let b = bytes[i]
            if b == 0 { break }
            slice.append(b)
        }
        guard !slice.isEmpty,
              let raw = String(bytes: slice, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines),
              !raw.isEmpty
        else { return nil }
        return raw
    }

    func readUtf16LEString(_ offset: Int, maxCodeUnits: Int) -> String? {
        guard offset >= 0 && offset + 2 <= bytes.count else { return nil }
        var units: [UInt16] = []
        units.reserveCapacity(min(maxCodeUnits, 64))
        for i in 0..<maxCodeUnits {
            let pos = offset + i * 2
            if pos + 2 > bytes.count { break }
            let u = UInt16(bytes[pos]) | (UInt16(bytes[pos + 1]) << 8)
            if u == 0 { break }
            units.append(u)
        }
        guard !units.isEmpty else { return nil }
        let raw = String(utf16CodeUnits: units, count: units.count).trimmingCharacters(in: .whitespacesAndNewlines)
        return raw.isEmpty ? nil : raw
    }

    // 1. LUKS v1/v2 header at offset 0 (LUKS2 optional label at offset 0x18, 48 bytes)
    if bytes.count >= luksMagic.count && Array(bytes[0..<luksMagic.count]) == luksMagic {
        let luksVer = bytes.count >= 8 ? ((UInt16(bytes[6]) << 8) | UInt16(bytes[7])) : 0
        let label = (luksVer == 2) ? readCString(0x18, maxLen: 48) : nil
        return HelperResponse(ok: true, probe: "LUKS_ENCRYPTED", label: label)
    }

    // 2. Windows BitLocker header at offset 3 ("-FVE-FS-")
    if bytes.count >= 3 + bitlockerMagic.count && Array(bytes[3..<(3 + bitlockerMagic.count)]) == bitlockerMagic {
        return HelperResponse(ok: true, probe: "BITLOCKER_ENCRYPTED")
    }

    // 2b. Plain NTFS boot sector at offset 3 ("NTFS    ")
    if bytes.count >= 3 + ntfsMagic.count && Array(bytes[3..<(3 + ntfsMagic.count)]) == ntfsMagic {
        return HelperResponse(ok: true, probe: "PLAIN_NTFS")
    }

    // 3. LVM2 Physical Volume label ("LVM2 001" in label sectors 0..3)
    for offset in lvm2Offsets {
        if bytes.count >= offset + lvm2Magic.count && Array(bytes[offset..<(offset + lvm2Magic.count)]) == lvm2Magic {
            return HelperResponse(ok: true, probe: "PLAIN_LVM2")
        }
    }

    // 4. XFS primary superblock at offset 0 ("XFSB"), sb_fname at 0x6C (12 bytes)
    if bytes.count >= xfsMagic.count && Array(bytes[0..<xfsMagic.count]) == xfsMagic {
        return HelperResponse(ok: true, probe: "PLAIN_XFS", label: readCString(0x6C, maxLen: 12))
    }

    // 5. Btrfs primary superblock at offset 65600 (64 KiB + 0x40: "_BHRfS_M"), label at 64 KiB + 0x12B (256 bytes)
    if bytes.count >= btrfsMagicOffset + btrfsMagic.count &&
        Array(bytes[btrfsMagicOffset..<(btrfsMagicOffset + btrfsMagic.count)]) == btrfsMagic
    {
        return HelperResponse(ok: true, probe: "PLAIN_BTRFS", label: readCString(65_536 + 0x12B, maxLen: 256))
    }

    // 6. F2FS superblock at offset 1024 (0xF2F52010 LE), volume_name UTF-16LE at 1024 + 0x7C
    if bytes.count >= 1028 && Array(bytes[1024..<1028]) == f2fsMagic {
        return HelperResponse(ok: true, probe: "PLAIN_F2FS", label: readUtf16LEString(1024 + 0x7C, maxCodeUnits: 256))
    }

    // 7. ext2 / ext3 / ext4 superblock at offset 1080 (1024 + 0x38: 0xEF53 LE), s_volume_name at 1024 + 0x78 (16 bytes)
    if bytes[1080] == 0x53 && bytes[1081] == 0xEF {
        let label = readCString(1024 + 0x78, maxLen: 16)
        let inodesCount = readUInt32LE(1024)
        if inodesCount == 0 {
            return HelperResponse(ok: true, probe: "PLAIN_EXT4", label: label)
        }
        let compat = readUInt32LE(1024 + 0x5C)
        let incompat = readUInt32LE(1024 + 0x60)
        let roCompat = readUInt32LE(1024 + 0x64)
        let hasExt4Features = (incompat & 0x02C0) != 0 || (roCompat & 0x0078) != 0
        if hasExt4Features {
            return HelperResponse(ok: true, probe: "PLAIN_EXT4", label: label)
        } else if (compat & 0x0004) != 0 {
            return HelperResponse(ok: true, probe: "PLAIN_EXT3", label: label)
        } else {
            return HelperResponse(ok: true, probe: "PLAIN_EXT2", label: label)
        }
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
        let data = pipe.fileHandleForReading.readDataToEndOfFile()
        process.waitUntilExit()
        let out = String(data: data, encoding: .utf8) ?? ""
        return (process.terminationStatus, out)
    } catch {
        return (-1, error.localizedDescription)
    }
}

private func runDaemonizingProcess(executable: String, arguments: [String], outputFile: String) -> (exitCode: Int32, output: String) {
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

// MARK: - QMP Unix Domain Socket Client

private final class QmpClient {
    private let fd: Int32
    private var readBuf = Data()

    init?(socketPath: String) {
        let s = socket(AF_UNIX, SOCK_STREAM, 0)
        guard s >= 0 else { return nil }

        var tv = timeval(tv_sec: 10, tv_usec: 0)
        setsockopt(s, SOL_SOCKET, SO_RCVTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))
        setsockopt(s, SOL_SOCKET, SO_SNDTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))

        var addr = sockaddr_un()
        addr.sun_family = sa_family_t(AF_UNIX)
        let pathBytes = Array(socketPath.utf8)
        guard pathBytes.count < MemoryLayout.size(ofValue: addr.sun_path) else {
            close(s)
            return nil
        }
        withUnsafeMutablePointer(to: &addr.sun_path) { ptr in
            ptr.withMemoryRebound(to: UInt8.self, capacity: pathBytes.count + 1) { dst in
                for i in 0..<pathBytes.count { dst[i] = pathBytes[i] }
                dst[pathBytes.count] = 0
            }
        }
        let rc = withUnsafePointer(to: &addr) { ptr in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sockPtr in
                connect(s, sockPtr, socklen_t(MemoryLayout<sockaddr_un>.size))
            }
        }
        guard rc == 0 else {
            close(s)
            return nil
        }
        self.fd = s
    }

    deinit {
        close(fd)
    }

    private func readLine() -> String? {
        while true {
            if let nl = readBuf.firstIndex(of: UInt8(ascii: "\n")) {
                let lineData = readBuf[..<nl]
                readBuf.removeSubrange(...nl)
                return String(data: lineData, encoding: .utf8)
            }
            var tmp = [UInt8](repeating: 0, count: 4096)
            let n = read(fd, &tmp, tmp.count)
            if n <= 0 { return nil }
            readBuf.append(contentsOf: tmp[0..<n])
        }
    }

    private func writeLine(_ json: String) -> Bool {
        let bytes = Array((json + "\n").utf8)
        return bytes.withUnsafeBytes { ptr in
            guard let base = ptr.baseAddress else { return false }
            var sent = 0
            while sent < bytes.count {
                let n = write(fd, base.advanced(by: sent), bytes.count - sent)
                if n <= 0 { return false }
                sent += n
            }
            return true
        }
    }

    func handshake() -> Bool {
        guard readLine() != nil else { return false }
        let res = execute(["execute": "qmp_capabilities"])
        return res.ok
    }

    func execute(_ command: [String: Any]) -> (ok: Bool, error: String?) {
        guard let data = try? JSONSerialization.data(withJSONObject: command),
              let jsonStr = String(data: data, encoding: .utf8),
              writeLine(jsonStr)
        else {
            return (false, "Failed to encode or send QMP command")
        }

        // Skip asynchronous QMP {"event": ...} notifications until we receive {"return": ...} or {"error": ...}
        for _ in 0..<32 {
            guard let line = readLine(),
                  let lineData = line.data(using: .utf8),
                  let obj = try? JSONSerialization.jsonObject(with: lineData) as? [String: Any]
            else {
                return (false, "QMP connection closed before response")
            }
            if obj["return"] != nil {
                return (true, nil)
            }
            if let err = obj["error"] as? [String: Any] {
                let desc = err["desc"] as? String ?? "QMP error"
                return (false, desc)
            }
        }
        return (false, "QMP response timeout")
    }
}

// MARK: - Single Shared MicroVM Launch & Hot-Plug Actions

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
        let ctrlSockPath = req.ctrlSockPath,
        let qmpSockPath = req.qmpSockPath,
        let pidFilePath = req.pidFilePath,
        let logFilePath = req.logFilePath
    else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "Missing required launch_qemu parameters.")
    }

    guard allowedQemuBinaries.contains(qemuBinary), FileManager.default.isExecutableFile(atPath: qemuBinary) else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "Unsupported QEMU binary: \(qemuBinary)")
    }

    var userPaths = [kernelPath, initramfsPath, isoPath, ovlDir, ctrlSockPath, qmpSockPath, pidFilePath, logFilePath]
    if let pkgCachePath = req.pkgCachePath {
        userPaths.append(pkgCachePath)
    }
    for p in userPaths {
        guard isAllowedUserPath(p, userHome: userHome) else {
            return HelperResponse(ok: false, code: "INVALID_ARG", error: "Path outside ~/.ext4silicon: \(p)")
        }
    }

    // Reap any stale/orphaned QEMU still bound to this exact shared VM pidfile before launching a new one
    let psRes = runProcess(executable: "/bin/ps", arguments: ["-eo", "pid=,command="])
    if psRes.exitCode == 0 {
        for rawLine in psRes.output.components(separatedBy: .newlines) {
            let line = rawLine.trimmingCharacters(in: .whitespaces)
            if line.contains("qemu-system-aarch64") && line.contains(pidFilePath) {
                let parts = line.split(maxSplits: 1, whereSeparator: { $0.isWhitespace })
                if let first = parts.first, let stalePid = Int32(first), stalePid > 1 {
                    _ = killQemu(pid: stalePid)
                }
            }
        }
    }

    // Remove stale sockets before launching the shared VM
    unlink(ctrlSockPath)
    unlink(qmpSockPath)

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
        "-append", "console=ttyAMA0 alpine_dev=vda:iso9660 modloop=/boot/modloop-virt modules=loop,squashfs,iso9660,virtio_blk,virtio_scsi,sd_mod,virtio_net,virtio_console,virtio_balloon,af_packet,ext4,dm_crypt",
        "-drive", "file=\(isoPath),format=raw,readonly=on,if=virtio",
        "-drive", "file=fat:ro:\(ovlDir),format=raw,if=virtio,readonly=on",
    ]
    if let pkgCachePath = req.pkgCachePath {
        let cacheSpec = (req.pkgCacheReadOnly ?? false)
            ? "file=\(pkgCachePath),format=raw,if=virtio,readonly=on,file.locking=off"
            : "file=\(pkgCachePath),format=raw,if=virtio"
        qemuArgs.append(contentsOf: ["-drive", cacheSpec])
    }

    let vmMac = String(
        format: "52:54:00:%02x:%02x:%02x",
        Int.random(in: 0x00...0xFF),
        Int.random(in: 0x00...0xFF),
        Int.random(in: 0x00...0xFF)
    )
    qemuArgs.append(contentsOf: [
        "-device", "virtio-scsi-pci,id=scsi0",
        "-netdev", "vmnet-shared,id=net0",
        "-device", "virtio-net-pci,netdev=net0,mac=\(vmMac)",
        "-device", "virtio-balloon-pci,free-page-reporting=on",
        "-device", "virtio-serial-pci",
        "-chardev", "socket,id=ctrl,path=\(ctrlSockPath),server=on,wait=off",
        "-device", "virtserialport,chardev=ctrl,name=ext4silicon.ctrl",
        "-qmp", "unix:\(qmpSockPath),server=on,wait=off",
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

    // Wait briefly for ctrl.sock, qmp.sock, and qemu.pid to appear
    for _ in 0..<40 {
        if FileManager.default.fileExists(atPath: ctrlSockPath) &&
            FileManager.default.fileExists(atPath: qmpSockPath) &&
            FileManager.default.fileExists(atPath: pidFilePath)
        {
            break
        }
        usleep(100_000)
    }

    // Keep qmp.sock root-only (0600) so only this privileged helper can issue QMP commands
    if FileManager.default.fileExists(atPath: qmpSockPath) {
        _ = chmod(qmpSockPath, 0o600)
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

private func attachDisk(req: HelperRequest, callerUid: uid_t) -> HelperResponse {
    guard let userHome = homeDirectory(for: callerUid) else {
        return HelperResponse(ok: false, code: "AUTH_ERROR", error: "Could not resolve caller home directory.")
    }
    guard
        let qmpSockPath = req.qmpSockPath,
        let deviceNode = req.deviceNode,
        let slotId = req.slotId,
        let lun = req.lun,
        lun >= 1 && lun <= 250
    else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "Missing required attach_disk parameters.")
    }
    guard isAllowedUserPath(qmpSockPath, userHome: userHome) else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "QMP path outside ~/.ext4silicon")
    }
    guard isValidDeviceNode(deviceNode) else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "Invalid device node: \(deviceNode)")
    }
    guard isValidSlotId(slotId) else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "Invalid slotId: \(slotId)")
    }

    // Cleanly release any macOS mount (e.g. macOS read-only NTFS mount) before attaching raw block device
    let rawNode = deviceNode.replacingOccurrences(of: "/dev/disk", with: "/dev/rdisk")
    let blockNode = rawNode.replacingOccurrences(of: "/dev/rdisk", with: "/dev/disk")
    let gracefulUnmount = runProcess(executable: "/usr/sbin/diskutil", arguments: ["unmount", blockNode])
    if gracefulUnmount.exitCode != 0 {
        _ = runProcess(executable: "/usr/sbin/diskutil", arguments: ["unmount", "force", blockNode])
    }

    guard let qmp = QmpClient(socketPath: qmpSockPath), qmp.handshake() else {
        return HelperResponse(ok: false, code: "QMP_ERROR", error: "Failed to connect to QEMU QMP socket.")
    }

    let isReadOnly = req.readOnly ?? false
    let blkNode = "blk_\(slotId)"
    let devId = "dev_\(slotId)"

    // Best-effort cleanup in case a previous failed attempt left the same slot registered
    _ = qmp.execute(["execute": "device_del", "arguments": ["id": devId]])
    _ = qmp.execute(["execute": "blockdev-del", "arguments": ["node-name": blkNode]])

    // Try host_device (official QMP driver for /dev/rdisk* on macOS) with O_DIRECT first,
    // then buffered host_device (for virtual disk images / non-aligned USB bridges),
    // then buffered file as final fallback.
    let candidates: [[String: Any]] = [
        [
            "execute": "blockdev-add",
            "arguments": [
                "driver": "raw",
                "node-name": blkNode,
                "read-only": isReadOnly,
                "file": [
                    "driver": "host_device",
                    "filename": rawNode,
                    "read-only": isReadOnly,
                    "locking": "off",
                    "cache": ["direct": true, "no-flush": false],
                ],
            ],
        ],
        [
            "execute": "blockdev-add",
            "arguments": [
                "driver": "raw",
                "node-name": blkNode,
                "read-only": isReadOnly,
                "file": [
                    "driver": "host_device",
                    "filename": rawNode,
                    "read-only": isReadOnly,
                    "locking": "off",
                ],
            ],
        ],
        [
            "execute": "blockdev-add",
            "arguments": [
                "driver": "raw",
                "node-name": blkNode,
                "read-only": isReadOnly,
                "file": [
                    "driver": "file",
                    "filename": rawNode,
                    "read-only": isReadOnly,
                    "locking": "off",
                ],
            ],
        ],
    ]

    var addBlk: (ok: Bool, error: String?) = (false, "blockdev-add failed")
    for candidate in candidates {
        addBlk = qmp.execute(candidate)
        if addBlk.ok { break }
        if addBlk.error?.localizedCaseInsensitiveContains("Operation not permitted") ?? false {
            break
        }
    }

    if !addBlk.ok {
        let err = addBlk.error ?? "blockdev-add failed"
        let isFda = err.localizedCaseInsensitiveContains("Operation not permitted")
        return HelperResponse(ok: false, code: isFda ? "FDA_REQUIRED" : "QMP_ERROR", error: err)
    }

    let addDev = qmp.execute([
        "execute": "device_add",
        "arguments": [
            "driver": "scsi-hd",
            "id": devId,
            "drive": blkNode,
            "bus": "scsi0.0",
            "channel": 0,
            "scsi-id": 0,
            "lun": lun,
        ],
    ])
    if !addDev.ok {
        _ = qmp.execute(["execute": "blockdev-del", "arguments": ["node-name": blkNode]])
        return HelperResponse(ok: false, code: "QMP_ERROR", error: addDev.error ?? "device_add failed")
    }

    return HelperResponse(ok: true)
}

private func detachDisk(req: HelperRequest, callerUid: uid_t) -> HelperResponse {
    guard let userHome = homeDirectory(for: callerUid) else {
        return HelperResponse(ok: false, code: "AUTH_ERROR", error: "Could not resolve caller home directory.")
    }
    guard let qmpSockPath = req.qmpSockPath, let slotId = req.slotId else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "Missing required detach_disk parameters.")
    }
    guard isAllowedUserPath(qmpSockPath, userHome: userHome), isValidSlotId(slotId) else {
        return HelperResponse(ok: false, code: "INVALID_ARG", error: "Invalid detach_disk arguments.")
    }

    guard let qmp = QmpClient(socketPath: qmpSockPath), qmp.handshake() else {
        return HelperResponse(ok: true)
    }

    let blkNode = "blk_\(slotId)"
    let devId = "dev_\(slotId)"
    _ = qmp.execute(["execute": "device_del", "arguments": ["id": devId]])

    for _ in 0..<10 {
        let delBlk = qmp.execute(["execute": "blockdev-del", "arguments": ["node-name": blkNode]])
        if delBlk.ok || (delBlk.error?.localizedCaseInsensitiveContains("Cannot find") ?? false) {
            break
        }
        usleep(120_000)
    }
    return HelperResponse(ok: true)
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
    case "attach_disk":
        response = attachDisk(req: request, callerUid: callerUid)
    case "detach_disk":
        response = detachDisk(req: request, callerUid: callerUid)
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
    let pathBytes = Array(socketPath.utf8)
    withUnsafeMutablePointer(to: &addr.sun_path) { ptr in
        ptr.withMemoryRebound(to: UInt8.self, capacity: pathBytes.count + 1) { dst in
            for i in 0..<pathBytes.count {
                dst[i] = pathBytes[i]
            }
            dst[pathBytes.count] = 0
        }
    }

    let bindRes = withUnsafePointer(to: &addr) { ptr in
        ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sockPtr in
            bind(serverFd, sockPtr, socklen_t(MemoryLayout<sockaddr_un>.size))
        }
    }
    guard bindRes == 0 else {
        perror("bind")
        exit(1)
    }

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
