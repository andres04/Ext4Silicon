package io.github.andres04.ext4silicon.domain.model

enum class PartitionEncryptionProbe {
    PLAIN_EXT4,
    LUKS_ENCRYPTED,
    UNKNOWN,
}

enum class MountStepKey {
    PREPARING_KERNEL,
    BUILDING_OVERLAY,
    CLEANING_ORPHAN_SESSION,
    STARTING_VM,
    VM_STARTED_SENDING_CONFIG,
    INSTALLING_ALPINE_TOOLS,
    LOADING_CACHED_ALPINE_TOOLS,
    OPENING_LUKS,
    MOUNTING_EXT4,
    LUKS_UNLOCKED_MOUNTING_EXT4,
    EXT4_MOUNTED_STARTING_SMB,
    SMB_READY_CONNECTING_FINDER,
    MOUNTING_SMB_IN_MACOS,
    UNMOUNTING_MACOS_VOLUME,
    UNMOUNTING_EXT4_AND_SHUTTING_DOWN,
    CUSTOM,
}

class FullDiskAccessRequiredException(
    val deviceNode: String,
    val rawDetails: String,
) : Exception(
    "macOS blocked access to $deviceNode (Operation not permitted). " +
        "Enable Full Disk Access in System Settings -> Privacy & Security.",
)

class MacAdminPasswordRequiredException(
    val reason: String,
) : Exception(reason)

class InvalidMacAdminPasswordException(
    message: String = "Incorrect macOS administrator password.",
) : Exception(message)

data class MountSession(
    val deviceIdentifier: String,
    val rawDeviceNode: String,
    val shareName: String,
    val volumePath: String,
    val smbPort: Int,
    val isEncrypted: Boolean,
    val isReadOnly: Boolean,
)

sealed interface MountProgress {
    data class Step(
        val detail: String,
        val key: MountStepKey = MountStepKey.CUSTOM,
        val arg: String = "",
        val stepNumber: Int = 0,
        val totalSteps: Int = 0,
    ) : MountProgress

    data class Mounted(val session: MountSession) : MountProgress
    data class WrongPassphrase(val message: String) : MountProgress
    data class MacAdminPasswordRequired(val reason: String) : MountProgress
    data class InvalidMacAdminPassword(val message: String) : MountProgress
    data class Unmounting(
        val detail: String,
        val key: MountStepKey = MountStepKey.CUSTOM,
        val arg: String = "",
        val stepNumber: Int = 0,
        val totalSteps: Int = 0,
    ) : MountProgress

    data object Unmounted : MountProgress
    data class Failed(
        val message: String,
        val requiresFullDiskAccess: Boolean = false,
        val requiresQemuInstall: Boolean = false,
        val isVolumeBusy: Boolean = false,
    ) : MountProgress
}
