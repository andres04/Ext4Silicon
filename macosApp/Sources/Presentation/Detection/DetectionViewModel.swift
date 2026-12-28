import AppKit
import Foundation
import SwiftUI

@MainActor
final class DetectionViewModel: ObservableObject {
    @Published var language: AppLanguage = .english
    @Published var themeMode: AppThemeMode = .dark
    @Published var alpineStatus: AlpineStatusItem = .notDownloaded
    @Published var alpineStoragePath: String = ""
    @Published var qemuStatus: QemuStatusItem = .checking
    @Published var scanReport: ScanReportItem? = nil
    @Published var showAllPartitions: Bool = false
    @Published var logs: [LogEntry] = []
    @Published var logFilePath: String = ""
    @Published var isDownloadingAlpine: Bool = false
    @Published var isInstallingQemu: Bool = false
    @Published var isScanningDisks: Bool = false
    @Published var showAlpineSetupDialog: Bool = false
    @Published var showAboutDialog: Bool = false
    @Published var probingDeviceId: String? = nil
    @Published var mountingDeviceId: String? = nil
    @Published var mountStatusDetail: String? = nil
    @Published var mountedSessions: [String: MountSessionItem] = [:]
    @Published var luksDialogPartition: PartitionItem? = nil
    @Published var luksDialogError: String? = nil
    @Published var luksPassphraseInput: String = ""
    @Published var luksShowPassword: Bool = false
    @Published var macAdminPrompt: MacAdminPromptState? = nil
    @Published var macAdminPasswordInput: String = ""
    @Published var showFullDiskAccessDialog: Bool = false
    @Published var fullDiskAccessDetail: String? = nil
    @Published var errorMessage: String? = nil
    @Published var userMessage: String? = nil

    private var systemUsername: String = NSUserName()
    private var pendingAdminAction: ((String) -> Void)? = nil
    private var pendingMountEncrypted: Bool = false
    private var lastLuksPassphraseTemp: String? = nil
    private var client: KotlinCoreClient!

    var strings: AppStrings { AppStrings.forLanguage(language) }
    var palette: Ext4Palette { Ext4Palette.forMode(themeMode) }

    var isEnvironmentReady: Bool { alpineStatus.isReady && qemuStatus.isReady }

    var isBusy: Bool {
        isDownloadingAlpine || isInstallingQemu || isScanningDisks || probingDeviceId != nil || mountingDeviceId != nil
    }

    var displayedPartitions: [PartitionItem] {
        guard let scanReport else { return [] }
        return showAllPartitions ? scanReport.allPartitions : scanReport.ext4Candidates
    }

    init() {
        self.client = KotlinCoreClient(
            onEvent: { [weak self] payload in
                Task { @MainActor [weak self] in
                    self?.handleBridgeEvent(payload)
                }
            },
            onBridgeError: { [weak self] msg in
                Task { @MainActor [weak self] in
                    self?.errorMessage = msg
                    self?.appendLog(.error, msg)
                }
            }
        )
        client.start()
    }

    deinit {
        client?.stop()
    }

    // MARK: - User Actions

    func selectLanguage(_ newLang: AppLanguage) {
        language = newLang
        client.send(BridgeCommandPayload(action: "set_language", code: newLang.rawValue))
    }

    func toggleThemeMode() {
        themeMode = (themeMode == .dark) ? .light : .dark
        client.send(BridgeCommandPayload(action: "set_theme", code: themeMode.rawValue))
    }

    func openAboutDialog() {
        if showAboutDialog {
            if !NativeWindowManager.shared.bringToFrontIfOpen(id: WindowID.about) {
                showAboutDialog = false
                DispatchQueue.main.async { [weak self] in self?.showAboutDialog = true }
            }
        } else {
            showAboutDialog = true
        }
    }

    func openAlpineSetupDialog() {
        if showAlpineSetupDialog {
            if !NativeWindowManager.shared.bringToFrontIfOpen(id: WindowID.setup) {
                showAlpineSetupDialog = false
                DispatchQueue.main.async { [weak self] in self?.showAlpineSetupDialog = true }
            }
        } else {
            showAlpineSetupDialog = true
        }
    }

    func scanDisks() {
        guard !isScanningDisks else { return }
        isScanningDisks = true
        errorMessage = nil
        appendLog(.info, strings.logScanningDisks)
        client.send(BridgeCommandPayload(action: "scan_disks"))
    }

    func downloadAlpine(forceRedownload: Bool) {
        isDownloadingAlpine = true
        errorMessage = nil
        client.send(BridgeCommandPayload(action: "download_alpine", forceRedownload: forceRedownload))
    }

    func removeAlpine() {
        client.send(BridgeCommandPayload(action: "remove_alpine"))
    }

    func installQemu() {
        isInstallingQemu = true
        errorMessage = nil
        client.send(BridgeCommandPayload(action: "install_qemu"))
    }

    func cancelCurrentOperation() {
        client.send(BridgeCommandPayload(action: "cancel"))
        isDownloadingAlpine = false
        isInstallingQemu = false
        isScanningDisks = false
        probingDeviceId = nil
        mountingDeviceId = nil
        mountStatusDetail = nil
        appendLog(.warning, strings.logOperationCanceled)
        userMessage = strings.msgOperationCanceled
    }

    func onMountPartitionClicked(_ partition: PartitionItem) {
        if !isEnvironmentReady {
            var missing: [String] = []
            if !alpineStatus.isReady { missing.append("Alpine Linux") }
            if !qemuStatus.isReady { missing.append("QEMU") }
            userMessage = strings.msgSetupMissing(missing.joined(separator: " & "))
            showAlpineSetupDialog = true
            return
        }

        if let existing = mountedSessions[partition.deviceIdentifier] {
            openMountedVolume(existing.volumePath)
            return
        }

        errorMessage = nil
        probingDeviceId = partition.deviceIdentifier
        appendLog(.info, strings.msgProbingPartition(partition.rawDeviceNode))
        client.send(BridgeCommandPayload(action: "probe_partition", deviceIdentifier: partition.deviceIdentifier))
    }

    func submitLuksPassphrase(_ passphrase: String) {
        guard let partition = luksDialogPartition else { return }
        luksDialogError = nil
        lastLuksPassphraseTemp = passphrase
        luksDialogPartition = nil
        startMount(partition: partition, isEncrypted: true, luksPassphrase: passphrase, macAdminPassword: nil)
    }

    func dismissLuksDialog() {
        luksDialogPartition = nil
        luksDialogError = nil
        luksPassphraseInput = ""
        luksShowPassword = false
        lastLuksPassphraseTemp = nil
    }

    func submitMacAdminPassword(_ password: String) {
        macAdminPrompt?.isSubmitting = true
        macAdminPrompt?.errorMessage = nil
        macAdminPasswordInput = ""
        if let action = pendingAdminAction {
            action(password)
        }
    }

    func dismissMacAdminDialog() {
        macAdminPrompt = nil
        macAdminPasswordInput = ""
        pendingAdminAction = nil
        probingDeviceId = nil
        mountingDeviceId = nil
        mountStatusDetail = nil
    }

    func onUnmountPartitionClicked(_ session: MountSessionItem) {
        errorMessage = nil
        mountingDeviceId = session.deviceIdentifier
        mountStatusDetail = strings.msgUnmounting(session.volumePath)
        appendLog(.info, strings.msgUnmounting(session.volumePath))
        client.send(BridgeCommandPayload(action: "unmount_partition", deviceIdentifier: session.deviceIdentifier))
    }

    func openMountedVolume(_ volumePath: String) {
        client.send(BridgeCommandPayload(action: "open_volume", volumePath: volumePath))
    }

    func openFullDiskAccessSettings() {
        client.send(BridgeCommandPayload(action: "open_fda_settings"))
    }

    func copyLogsToClipboard() {
        let text = logs.map { "[\($0.timestamp)] [\($0.level.rawValue)] \($0.message)" }.joined(separator: "\n")
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(text, forType: .string)
        userMessage = strings.msgLogsCopied
    }

    func clearLogs() {
        logs.removeAll()
    }

    // MARK: - Bridge Event Handling

    private func startMount(
        partition: PartitionItem,
        isEncrypted: Bool,
        luksPassphrase: String?,
        macAdminPassword: String?
    ) {
        guard let isoPath = alpineStatus.localPath else {
            showAlpineSetupDialog = true
            return
        }
        pendingMountEncrypted = isEncrypted
        mountingDeviceId = partition.deviceIdentifier
        mountStatusDetail = strings.msgStartingMount(partition.rawDeviceNode)
        appendLog(.info, strings.msgStartingMount(partition.rawDeviceNode))

        let luksB64 = luksPassphrase.map { Data($0.utf8).base64EncodedString() }
        let adminB64 = macAdminPassword.map { Data($0.utf8).base64EncodedString() }

        client.send(BridgeCommandPayload(
            action: "mount_partition",
            deviceIdentifier: partition.deviceIdentifier,
            alpineIsoPath: isoPath,
            luksPassphraseBase64: luksB64,
            macAdminPasswordBase64: adminB64
        ))
    }

    private func handleBridgeEvent(_ ev: BridgeEventPayload) {
        switch ev.event {
        case "bridge_ready":
            client.send(BridgeCommandPayload(action: "init"))

        case "init_result":
            language = AppLanguage.fromCode(ev.languageCode)
            themeMode = AppThemeMode.fromCode(ev.themeCode)
            if let u = ev.systemUsername, !u.isEmpty { systemUsername = u }
            alpineStoragePath = ev.alpineStoragePath ?? ""
            logFilePath = ev.logFilePath ?? ""
            if let a = ev.alpineStatus { alpineStatus = a }
            if let q = ev.qemuStatus { qemuStatus = q }
            if let list = ev.activeSessions {
                var map: [String: MountSessionItem] = [:]
                for s in list {
                    map[s.deviceIdentifier] = s
                }
                mountedSessions = map
            }

            appendLog(.info, strings.logAppStarted)
            if alpineStatus.isReady, let fn = alpineStatus.fileName, let sz = alpineStatus.sizeBytes {
                appendLog(.success, strings.logAlpineCached(fileName: fn, size: FormatUtils.formatBytes(sz)))
            } else {
                appendLog(.warning, strings.logAlpineNotDownloaded)
            }
            if qemuStatus.isReady, let ver = qemuStatus.version, let path = qemuStatus.binaryPath {
                appendLog(.success, strings.logQemuDetected(version: ver, path: path))
            } else {
                appendLog(.warning, strings.logQemuNotInstalled)
            }
            for session in mountedSessions.values {
                appendLog(.success, strings.logSessionRestored(path: session.volumePath, device: session.deviceIdentifier))
            }
            if !isEnvironmentReady {
                showAlpineSetupDialog = true
            }
            scanDisks()

        case "scan_result":
            isScanningDisks = false
            if let report = ev.scanReport {
                scanReport = report
                appendLog(.success, strings.logScanCompleted(candidates: report.ext4Candidates.count, disks: report.totalPhysicalDisks))
                for rawKey in report.noteKeys {
                    if let key = DiskScanNoteKey(rawValue: rawKey) {
                        appendLog(.warning, strings.scanNoteText(key))
                    }
                }
            }

        case "scan_error":
            isScanningDisks = false
            let err = ev.error ?? strings.msgScanError
            errorMessage = err
            appendLog(.error, err)

        case "alpine_status":
            if let status = ev.alpineStatus {
                alpineStatus = status
                if status.isReady || status.kind == "FAILED" || status.kind == "NOT_DOWNLOADED" {
                    isDownloadingAlpine = false
                }
                if status.isReady, let fn = status.fileName, let sz = status.sizeBytes {
                    appendLog(.success, strings.logAlpineCached(fileName: fn, size: FormatUtils.formatBytes(sz)))
                    if isEnvironmentReady { showAlpineSetupDialog = false }
                } else if status.kind == "FAILED", let msg = status.message {
                    errorMessage = msg
                    appendLog(.error, msg)
                }
            }

        case "qemu_status":
            if let status = ev.qemuStatus {
                qemuStatus = status
                if status.isReady || status.kind == "FAILED" || status.kind == "NOT_INSTALLED" {
                    isInstallingQemu = false
                }
                if status.isReady, let ver = status.version, let path = status.binaryPath {
                    appendLog(.success, strings.logQemuDetected(version: ver, path: path))
                    if isEnvironmentReady { showAlpineSetupDialog = false }
                } else if status.kind == "FAILED", let msg = status.message {
                    errorMessage = msg
                    appendLog(.error, msg)
                }
            }

        case "probe_result":
            probingDeviceId = nil
            macAdminPrompt = nil
            pendingAdminAction = nil
            guard let devId = ev.deviceIdentifier,
                  let partition = scanReport?.allPartitions.first(where: { $0.deviceIdentifier == devId }) else {
                return
            }
            if ev.probeResult == "LUKS_ENCRYPTED" {
                luksDialogPartition = partition
                luksDialogError = nil
            } else {
                startMount(partition: partition, isEncrypted: false, luksPassphrase: nil, macAdminPassword: nil)
            }

        case "probe_need_admin":
            probingDeviceId = nil
            guard let devId = ev.deviceIdentifier else { return }
            macAdminPrompt = MacAdminPromptState(username: systemUsername, reason: ev.reason ?? strings.macAdminDialogSubtitle)
            pendingAdminAction = { [weak self] pass in
                guard let self else { return }
                self.probingDeviceId = devId
                let b64 = Data(pass.utf8).base64EncodedString()
                self.client.send(BridgeCommandPayload(action: "probe_partition", deviceIdentifier: devId, macAdminPasswordBase64: b64))
            }

        case "probe_invalid_admin":
            probingDeviceId = nil
            macAdminPrompt?.isSubmitting = false
            macAdminPrompt?.errorMessage = strings.msgInvalidMacAdminPassword

        case "probe_error":
            probingDeviceId = nil
            macAdminPrompt = nil
            pendingAdminAction = nil
            if ev.requiresFullDiskAccess == true {
                fullDiskAccessDetail = ev.rawDetails ?? ev.error
                showFullDiskAccessDialog = true
                openFullDiskAccessSettings()
                appendLog(.warning, ev.error ?? strings.fdaDialogTitle)
            } else {
                let msg = ev.error ?? strings.msgProbeUnexpectedError
                errorMessage = msg
                appendLog(.error, msg)
            }

        case "mount_progress":
            handleMountProgress(ev)

        case "unmount_progress":
            handleUnmountProgress(ev)

        case "canceled":
            isDownloadingAlpine = false
            isInstallingQemu = false
            isScanningDisks = false
            probingDeviceId = nil
            mountingDeviceId = nil
            mountStatusDetail = nil

        default:
            break
        }
    }

    private func handleMountProgress(_ ev: BridgeEventPayload) {
        let devId = ev.deviceIdentifier ?? ""
        switch ev.progressKind {
        case "STEP":
            let key = MountStepKey(rawValue: ev.stepKey ?? "CUSTOM") ?? .custom
            let baseText = strings.mountStepText(key, arg: ev.stepArg ?? "", fallback: ev.detail ?? "")
            let prefix = (ev.stepNumber ?? 0) > 0 && (ev.totalSteps ?? 0) > 0 ? "(\(ev.stepNumber!)/\(ev.totalSteps!)) " : ""
            let line = "\(prefix)\(baseText)"
            mountStatusDetail = line
            appendLog(.info, line)

        case "MOUNTED":
            mountingDeviceId = nil
            mountStatusDetail = nil
            macAdminPrompt = nil
            pendingAdminAction = nil
            lastLuksPassphraseTemp = nil
            if let session = ev.session {
                mountedSessions[session.deviceIdentifier] = session
                appendLog(.success, strings.logMountedSuccess(path: session.volumePath, port: session.smbPort))
                userMessage = strings.msgMountedFinderOpened(session.volumePath)
            }

        case "WRONG_PASSPHRASE":
            mountingDeviceId = nil
            mountStatusDetail = nil
            lastLuksPassphraseTemp = nil
            if let part = scanReport?.allPartitions.first(where: { $0.deviceIdentifier == devId }) {
                luksDialogPartition = part
                luksDialogError = strings.msgWrongLuksPassphrase
            }
            appendLog(.warning, strings.msgWrongLuksPassphrase)

        case "NEED_ADMIN":
            mountingDeviceId = nil
            mountStatusDetail = nil
            guard let part = scanReport?.allPartitions.first(where: { $0.deviceIdentifier == devId }) else { return }
            let encrypted = pendingMountEncrypted
            let luks = lastLuksPassphraseTemp
            macAdminPrompt = MacAdminPromptState(username: systemUsername, reason: ev.reason ?? strings.macAdminDialogSubtitle)
            pendingAdminAction = { [weak self] pass in
                self?.startMount(partition: part, isEncrypted: encrypted, luksPassphrase: luks, macAdminPassword: pass)
            }

        case "INVALID_ADMIN":
            mountingDeviceId = nil
            mountStatusDetail = nil
            macAdminPrompt?.isSubmitting = false
            macAdminPrompt?.errorMessage = strings.msgInvalidMacAdminPassword

        case "FAILED":
            mountingDeviceId = nil
            mountStatusDetail = nil
            macAdminPrompt = nil
            pendingAdminAction = nil
            lastLuksPassphraseTemp = nil
            if ev.requiresFullDiskAccess == true {
                fullDiskAccessDetail = ev.error
                showFullDiskAccessDialog = true
                openFullDiskAccessSettings()
                appendLog(.warning, ev.error ?? strings.fdaDialogTitle)
            } else if ev.requiresQemuInstall == true {
                showAlpineSetupDialog = true
                errorMessage = ev.error
                appendLog(.error, ev.error ?? "QEMU missing")
            } else {
                let msg = ev.error ?? "Mount failed."
                errorMessage = msg
                appendLog(.error, msg)
            }

        default:
            break
        }
    }

    private func handleUnmountProgress(_ ev: BridgeEventPayload) {
        let devId = ev.deviceIdentifier ?? ""
        switch ev.progressKind {
        case "UNMOUNTING":
            let key = MountStepKey(rawValue: ev.stepKey ?? "CUSTOM") ?? .custom
            let baseText = strings.mountStepText(key, arg: ev.stepArg ?? "", fallback: ev.detail ?? "")
            let prefix = (ev.stepNumber ?? 0) > 0 && (ev.totalSteps ?? 0) > 0 ? "(\(ev.stepNumber!)/\(ev.totalSteps!)) " : ""
            let line = "\(prefix)\(baseText)"
            mountStatusDetail = line
            appendLog(.info, line)

        case "UNMOUNTED":
            mountingDeviceId = nil
            mountStatusDetail = nil
            if let removed = mountedSessions.removeValue(forKey: devId) {
                appendLog(.success, strings.logUnmountedSuccess(removed.volumePath))
                userMessage = strings.msgUnmountedSafely(removed.shareName)
            }

        case "FAILED":
            mountingDeviceId = nil
            mountStatusDetail = nil
            let msg: String
            if ev.isVolumeBusy == true, let sess = mountedSessions[devId] {
                msg = strings.msgUnmountBusy(sess.shareName)
            } else {
                msg = ev.error ?? "Unmount failed."
            }
            errorMessage = msg
            appendLog(.error, msg)

        default:
            break
        }
    }

    private func appendLog(_ level: LogLevel, _ message: String) {
        let ts = FormatUtils.currentTimestamp()
        logs.append(LogEntry(timestamp: ts, level: level, message: message))
        client.send(BridgeCommandPayload(action: "append_log", timestamp: ts, level: level.rawValue, message: message))
    }
}
