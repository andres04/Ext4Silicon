package io.github.andres04.ext4silicon.domain.model

enum class EncryptionMode {
    NONE,
    LUKS,
    BITLOCKER,
    VERACRYPT,
}

enum class PartitionEncryptionProbe(val filesystemLabel: String? = null) {
    PLAIN_EXT4(KnownFilesystem.EXT4.id),
    PLAIN_EXT3(KnownFilesystem.EXT3.id),
    PLAIN_EXT2(KnownFilesystem.EXT2.id),
    PLAIN_BTRFS(KnownFilesystem.BTRFS.id),
    PLAIN_XFS(KnownFilesystem.XFS.id),
    PLAIN_F2FS(KnownFilesystem.F2FS.id),
    PLAIN_LVM2(KnownFilesystem.LVM2.id),
    PLAIN_NTFS(KnownFilesystem.NTFS.id),
    LUKS_ENCRYPTED(null),
    BITLOCKER_ENCRYPTED(null),
    UNKNOWN(null),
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

/**
 * Typed domain error codes so the presentation layer can localize user-facing messages
 * across all supported languages instead of relying on hardcoded domain strings.
 */
enum class MountErrorCode {
    ALPINE_IMAGE_MISSING,
    EMPTY_PASSPHRASE,
    INVALID_PASSPHRASE,
    INVALID_DEVICE_NODE,
    QEMU_NOT_INSTALLED,
    VOLUME_BUSY,
    FULL_DISK_ACCESS_REQUIRED,
    VM_CONTROL_UNREACHABLE,
    UNEXPECTED_MOUNT_ERROR,
    UNEXPECTED_UNMOUNT_ERROR,
    CUSTOM,
}

class FullDiskAccessRequiredException(
    val deviceNode: String,
    val rawDetails: String,
) : Exception(
    "macOS blocked access to $deviceNode (Operation not permitted). " +
        "Enable Full Disk Access in System Settings -> Privacy & Security.",
)

data class MountSession(
    val deviceIdentifier: String,
    val rawDeviceNode: String,
    val shareName: String,
    val volumePath: String,
    val smbPort: Int,
    val isEncrypted: Boolean,
    val isReadOnly: Boolean,
    val filesystemType: String = KnownFilesystem.EXT4.id,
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

    data class WrongPassphrase(
        val message: String,
        val errorCode: MountErrorCode = MountErrorCode.INVALID_PASSPHRASE,
    ) : MountProgress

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
        val errorCode: MountErrorCode = MountErrorCode.CUSTOM,
        val requiresFullDiskAccess: Boolean = false,
        val requiresQemuInstall: Boolean = false,
        val isVolumeBusy: Boolean = false,
    ) : MountProgress
}
