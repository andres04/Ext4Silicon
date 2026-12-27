import Foundation
import LocalAuthentication

let reason = CommandLine.arguments.dropFirst().first ?? "Authenticate to mount Linux ext4 drives with Ext4Silicon."

let context = LAContext()
context.localizedFallbackTitle = ""

var policyError: NSError?
guard context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &policyError) else {
    let msg = policyError?.localizedDescription ?? "macOS authentication policy unavailable."
    FileHandle.standardError.write(Data((msg + "\n").utf8))
    exit(1)
}

let semaphore = DispatchSemaphore(value: 0)
var exitCode: Int32 = 1

context.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason) { success, error in
    if success {
        exitCode = 0
    } else if let laError = error as? LAError {
        switch laError.code {
        case .userCancel, .appCancel, .systemCancel:
            exitCode = 2
        default:
            FileHandle.standardError.write(Data((laError.localizedDescription + "\n").utf8))
            exitCode = 1
        }
    } else {
        let msg = error?.localizedDescription ?? "Authentication failed."
        FileHandle.standardError.write(Data((msg + "\n").utf8))
        exitCode = 1
    }
    semaphore.signal()
}

semaphore.wait()
exit(exitCode)
