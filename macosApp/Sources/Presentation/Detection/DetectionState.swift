import Foundation

enum AppInfo {
    static let name = "Ext4Silicon"
    static let version = "1.1.0"
    static let author = "Andrés Escobar"
    static let githubURL = "https://github.com/andres04/Ext4Silicon"
    static let sponsorURL = "https://github.com/sponsors/andres04"
    static let kofiURL = "https://ko-fi.com/andres04"
    static let paypalURL = "https://paypal.me/andresdev04"
    static let license = "GNU GPL v3.0"
}

enum AppLanguage: String, CaseIterable, Identifiable, Sendable {
    case english = "en"
    case spanish = "es"
    case french = "fr"
    case german = "de"
    case portuguese = "pt"
    case italian = "it"
    case japanese = "ja"
    case korean = "ko"
    case mandarin = "zh"

    var id: String { rawValue }

    var shortCode: String {
        switch self {
        case .english: "EN"
        case .spanish: "ES"
        case .french: "FR"
        case .german: "DE"
        case .portuguese: "PT"
        case .italian: "IT"
        case .japanese: "JA"
        case .korean: "KO"
        case .mandarin: "ZH"
        }
    }

    var nativeName: String {
        switch self {
        case .english: "English"
        case .spanish: "Español"
        case .french: "Français"
        case .german: "Deutsch"
        case .portuguese: "Português"
        case .italian: "Italiano"
        case .japanese: "日本語"
        case .korean: "한국어"
        case .mandarin: "中文"
        }
    }

    static func fromCode(_ code: String?) -> AppLanguage {
        guard let code else { return .english }
        let primary = code.lowercased().split(separator: "-").first.map(String.init) ?? code.lowercased()
        return allCases.first { $0.rawValue == primary } ?? .english
    }
}

enum AppThemeMode: String, Sendable {
    case dark = "dark"
    case light = "light"

    static func fromCode(_ code: String?) -> AppThemeMode {
        code?.lowercased() == "light" ? .light : .dark
    }
}

enum LogLevel: String, Sendable {
    case info = "INFO"
    case success = "SUCCESS"
    case warning = "WARNING"
    case error = "ERROR"
}

enum EncryptionModeItem: String, Sendable {
    case none = "NONE"
    case luks = "LUKS"
    case bitlocker = "BITLOCKER"
    case veracrypt = "VERACRYPT"

    var badgeLabel: String {
        switch self {
        case .none: ""
        case .luks: "LUKS"
        case .bitlocker: "BitLocker"
        case .veracrypt: "VeraCrypt"
        }
    }
}

struct LogEntry: Identifiable, Sendable {
    let id = UUID()
    let timestamp: String
    let level: LogLevel
    let message: String
}

enum DiskScanNoteKey: String, Sendable {
    case unprivilegedScan = "UNPRIVILEGED_SCAN"
    case rawReadBlocked = "RAW_READ_BLOCKED"
    case noExt4Found = "NO_EXT4_FOUND"
}

enum MountStepKey: String, Sendable {
    case preparingKernel = "PREPARING_KERNEL"
    case buildingOverlay = "BUILDING_OVERLAY"
    case cleaningOrphanSession = "CLEANING_ORPHAN_SESSION"
    case startingVm = "STARTING_VM"
    case vmStartedSendingConfig = "VM_STARTED_SENDING_CONFIG"
    case installingAlpineTools = "INSTALLING_ALPINE_TOOLS"
    case loadingCachedAlpineTools = "LOADING_CACHED_ALPINE_TOOLS"
    case openingLuks = "OPENING_LUKS"
    case mountingExt4 = "MOUNTING_EXT4"
    case luksUnlockedMountingExt4 = "LUKS_UNLOCKED_MOUNTING_EXT4"
    case ext4MountedStartingSmb = "EXT4_MOUNTED_STARTING_SMB"
    case smbReadyConnectingFinder = "SMB_READY_CONNECTING_FINDER"
    case mountingSmbInMacOs = "MOUNTING_SMB_IN_MACOS"
    case unmountingMacOsVolume = "UNMOUNTING_MACOS_VOLUME"
    case unmountingExt4AndShuttingDown = "UNMOUNTING_EXT4_AND_SHUTTING_DOWN"
    case custom = "CUSTOM"
}

struct PartitionItem: Identifiable, Hashable, Decodable, Sendable {
    var id: String { deviceIdentifier }
    let deviceIdentifier: String
    let deviceNode: String
    let rawDeviceNode: String
    let parentDiskIdentifier: String
    let diskName: String
    let diskUuid: String?
    let volumeUuid: String?
    let volumeName: String?
    let contentType: String?
    let filesystemType: String?
    let mountPoint: String?
    let sizeBytes: Int64
    let isInternal: Bool
    let connectionType: String
    let status: String
    let detectionMethod: String
    let statusReason: String
    let isExt4Candidate: Bool

    var displayTitle: String {
        if let volumeName, !volumeName.isEmpty { return volumeName }
        if !diskName.isEmpty { return diskName }
        return deviceIdentifier
    }

    var displayUuid: String? { volumeUuid ?? diskUuid }
}

struct ScanReportItem: Decodable, Sendable {
    let totalPhysicalDisks: Int
    let totalScannedPartitions: Int
    let allPartitions: [PartitionItem]
    let ext4Candidates: [PartitionItem]
    let noteKeys: [String]
}

struct MountSessionItem: Identifiable, Equatable, Decodable, Sendable {
    var id: String { deviceIdentifier }
    let deviceIdentifier: String
    let rawDeviceNode: String
    let shareName: String
    let volumePath: String
    let smbPort: Int
    let isEncrypted: Bool
    let isReadOnly: Bool
    let filesystemType: String?
}

struct AlpineStatusItem: Equatable, Decodable, Sendable {
    let kind: String
    let fileName: String?
    let localPath: String?
    let sizeBytes: Int64?
    let bytesDownloaded: Int64?
    let totalBytes: Int64?
    let flavor: String?
    let version: String?
    let sha256Verified: Bool?
    let fromCache: Bool?
    let message: String?

    static let notDownloaded = AlpineStatusItem(
        kind: "NOT_DOWNLOADED", fileName: nil, localPath: nil, sizeBytes: nil,
        bytesDownloaded: nil, totalBytes: nil, flavor: nil, version: nil,
        sha256Verified: nil, fromCache: nil, message: nil
    )

    var isReady: Bool { kind == "READY" }

    var downloadFraction: Double {
        guard let dl = bytesDownloaded, let total = totalBytes, total > 0 else { return 0 }
        return min(max(Double(dl) / Double(total), 0), 1)
    }
}

struct QemuStatusItem: Equatable, Decodable, Sendable {
    let kind: String
    let homebrewAvailable: BooleanOrNil?
    let detail: String?
    let binaryPath: String?
    let version: String?
    let message: String?

    typealias BooleanOrNil = Bool

    static let checking = QemuStatusItem(
        kind: "CHECKING", homebrewAvailable: nil, detail: nil, binaryPath: nil, version: nil, message: nil
    )

    var isReady: Bool { kind == "READY" }
}

enum FormatUtils {
    static func formatBytes(_ bytes: Int64) -> String {
        if bytes <= 0 { return "0 B" }
        let kb = 1_000.0
        let mb = kb * 1_000.0
        let gb = mb * 1_000.0
        let tb = gb * 1_000.0
        let v = Double(bytes)
        if v >= tb { return String(format: "%.2f TB", v / tb) }
        if v >= gb { return String(format: "%.1f GB", v / gb) }
        if v >= mb { return String(format: "%.1f MB", v / mb) }
        if v >= kb { return String(format: "%.1f KB", v / kb) }
        return "\(bytes) B"
    }

    static func currentTimestamp() -> String {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss"
        return f.string(from: Date())
    }
}
