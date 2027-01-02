package io.github.andres04.ext4silicon.domain.model

enum class DiskConnectionType {
    USB,
    THUNDERBOLT,
    NVME,
    SATA,
    INTERNAL,
    UNKNOWN,
}

enum class KnownFilesystem(val id: String) {
    EXT4("ext4"),
    EXT3("ext3"),
    EXT2("ext2"),
    BTRFS("btrfs"),
    XFS("xfs"),
    F2FS("f2fs"),
    LVM2("lvm2"),
    NTFS("ntfs"),
    ;

    companion object {
        fun fromId(raw: String?): KnownFilesystem? {
            val normalized = raw?.trim()?.lowercase() ?: return null
            return entries.firstOrNull { it.id == normalized }
        }
    }
}

enum class DetectionMethod {
    SUPERBLOCK_EXT4,
    SUPERBLOCK_EXT2_EXT3,
    SUPERBLOCK_BTRFS,
    SUPERBLOCK_XFS,
    SUPERBLOCK_F2FS,
    SUPERBLOCK_LVM2,
    SUPERBLOCK_NTFS,
    SUPERBLOCK_LUKS,
    SUPERBLOCK_BITLOCKER,
    DISKUTIL_LINUX_GPT,
    DISKUTIL_LINUX_MBR,
    DISKUTIL_FS_HINT,
    EXTERNAL_UNRECOGNIZED,
    PERMISSION_REQUIRED,
    OTHER,
}

enum class Ext4CandidateStatus {
    CONFIRMED_EXT4,
    CONFIRMED_LINUX_FS,
    CONFIRMED_NTFS,
    POSSIBLE_LUKS,
    POSSIBLE_BITLOCKER,
    LINUX_PARTITION,
    UNRECOGNIZED_EXTERNAL,
    NON_LINUX,
}

enum class PartitionClassificationReason {
    SUPERBLOCK_VERIFIED,
    FILESYSTEM_HINT,
    EXTERNAL_NTFS_READ_WRITE,
    GPT_LINUX_LUKS,
    GPT_LINUX_ROOT_ARM64,
    GPT_LINUX_ROOT_X64,
    GPT_LINUX_HOME,
    GPT_LINUX_VAR,
    GPT_LINUX_BOOT,
    GPT_LINUX_FILESYSTEM,
    GPT_LINUX_LVM,
    MBR_LINUX,
    EXTERNAL_UNMOUNTED_POTENTIAL_ENCRYPTED,
    EXTERNAL_UNMOUNTED_UNKNOWN,
    NON_LINUX,
}

data class DiskPartition(
    val deviceIdentifier: String,
    val deviceNode: String,
    val rawDeviceNode: String,
    val parentDiskIdentifier: String,
    val diskName: String,
    val diskUuid: String?,
    val volumeUuid: String?,
    val volumeName: String?,
    val contentType: String?,
    val filesystemType: String?,
    val mountPoint: String?,
    val sizeBytes: Long,
    val isInternal: Boolean,
    val isRemovable: Boolean,
    val isEjectable: Boolean,
    val connectionType: DiskConnectionType,
    val status: Ext4CandidateStatus,
    val detectionMethod: DetectionMethod,
    val classificationReason: PartitionClassificationReason,
) {
    val isExt4Candidate: Boolean
        get() = status != Ext4CandidateStatus.NON_LINUX

    val uniqueKey: String
        get() = diskUuid ?: volumeUuid ?: deviceNode
}

enum class DiskScanNoteKey {
    UNPRIVILEGED_SCAN,
    RAW_READ_BLOCKED,
    NO_EXT4_FOUND,
}

data class DiskScanReport(
    val totalPhysicalDisks: Int,
    val totalScannedPartitions: Int,
    val allPartitions: List<DiskPartition>,
    val ext4Candidates: List<DiskPartition>,
    val notes: List<String>,
    val noteKeys: List<DiskScanNoteKey> = emptyList(),
)
