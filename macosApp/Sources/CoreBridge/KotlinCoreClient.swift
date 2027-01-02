import Ext4SiliconCore
import Foundation

struct BridgeEventPayload: Decodable, Sendable {
    let id: String?
    let event: String
    let languageCode: String?
    let themeCode: String?
    let systemUsername: String?
    let alpineStoragePath: String?
    let logFilePath: String?
    let alpineStatus: AlpineStatusItem?
    let qemuStatus: QemuStatusItem?
    let activeSessions: [MountSessionItem]?
    let scanReport: ScanReportItem?
    let probeResult: String?
    let deviceIdentifier: String?
    let progressKind: String?
    let detail: String?
    let stepKey: String?
    let stepArg: String?
    let stepNumber: Int?
    let totalSteps: Int?
    let session: MountSessionItem?
    let requiresFullDiskAccess: Bool?
    let requiresQemuInstall: Bool?
    let isVolumeBusy: Bool?
    let reason: String?
    let rawDetails: String?
    let errorCode: String?
    let error: String?
}

struct BridgeCommandPayload: Encodable {
    var id: String? = nil
    let action: String
    var forceRedownload: Bool? = nil
    var deviceIdentifier: String? = nil
    var alpineIsoPath: String? = nil
    var luksPassphraseBase64: String? = nil
    var encryptionMode: String? = nil
    var volumePath: String? = nil
    var code: String? = nil
    var timestamp: String? = nil
    var level: String? = nil
    var message: String? = nil
}

/// Presentation-layer adapter calling the Kotlin/Native `Ext4SiliconCore` framework
/// directly in-process on Apple Silicon.
final class KotlinCoreClient: @unchecked Sendable {
    private var bridge: CoreSwiftBridge?
    private let onEvent: @Sendable (BridgeEventPayload) -> Void
    private let onBridgeError: @Sendable (String) -> Void

    init(
        onEvent: @escaping @Sendable (BridgeEventPayload) -> Void,
        onBridgeError: @escaping @Sendable (String) -> Void
    ) {
        self.onEvent = onEvent
        self.onBridgeError = onBridgeError
    }

    func start() {
        guard bridge == nil else { return }
        let decoder = JSONDecoder()
        let onEvent = self.onEvent
        let core = CoreSwiftBridge { jsonString in
            guard let data = jsonString.data(using: .utf8),
                  let payload = try? decoder.decode(BridgeEventPayload.self, from: data) else {
                return
            }
            onEvent(payload)
        }
        self.bridge = core
        core.start()
    }

    func send(_ command: BridgeCommandPayload) {
        guard let bridge else { return }
        guard let data = try? JSONEncoder().encode(command),
              let jsonString = String(data: data, encoding: .utf8) else {
            return
        }
        bridge.dispatchCommand(commandJson: jsonString)
    }

    func stop() {
        bridge?.shutdown()
        bridge = nil
    }
}
