package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.DetectionMethod
import io.github.andres04.ext4silicon.domain.model.DiskConnectionType
import io.github.andres04.ext4silicon.domain.model.DiskMetadataSnapshot
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.Ext4CandidateStatus
import io.github.andres04.ext4silicon.domain.model.KnownFilesystem
import io.github.andres04.ext4silicon.domain.model.PartitionClassificationReason
import io.github.andres04.ext4silicon.domain.model.PartitionClassificationSpec
import io.github.andres04.ext4silicon.domain.model.SuperblockSignature

/**
 * Pure domain Use Case encapsulating Ext4Silicon's partition eligibility and classification rules.
 * Contains zero hardcoded strings — references typed domain enums and [PartitionClassificationSpec].
 */
class ClassifyPartitionUseCase {

    fun shouldProbeRawHeader(partitionInfo: DiskMetadataSnapshot): Boolean {
        val contentUpper = partitionInfo.contentType.orEmpty().uppercase()
        val fsLower = partitionInfo.filesystemType.orEmpty().lowercase()
        val isKnownNonCandidate = PartitionClassificationSpec.PROBE_EXCLUDED_CONTENT_TOKENS.any { contentUpper.contains(it) } ||
            fsLower in PartitionClassificationSpec.NON_LINUX_HOST_FILESYSTEMS
        return !isKnownNonCandidate && partitionInfo.mountPoint == null
    }

    operator fun invoke(
        diskInfo: DiskMetadataSnapshot,
        partitionInfo: DiskMetadataSnapshot,
        signature: SuperblockSignature,
    ): DiskPartition {
        val connection = resolveConnectionType(diskInfo.busProtocol ?: partitionInfo.busProtocol, partitionInfo.isInternal)
        val contentUpper = partitionInfo.contentType.orEmpty().uppercase()
        val fs = partitionInfo.filesystemType.orEmpty().lowercase()

        val detectedFsOverride: KnownFilesystem? = when (signature) {
            is SuperblockSignature.ConfirmedExt4 -> KnownFilesystem.EXT4
            is SuperblockSignature.ConfirmedExt3 -> KnownFilesystem.EXT3
            is SuperblockSignature.ConfirmedExt2 -> KnownFilesystem.EXT2
            is SuperblockSignature.ConfirmedBtrfs -> KnownFilesystem.BTRFS
            is SuperblockSignature.ConfirmedXfs -> KnownFilesystem.XFS
            is SuperblockSignature.ConfirmedF2fs -> KnownFilesystem.F2FS
            is SuperblockSignature.ConfirmedLvm2 -> KnownFilesystem.LVM2
            is SuperblockSignature.ConfirmedNtfs -> KnownFilesystem.NTFS
            else -> null
        }

        val classification = when (signature) {
            is SuperblockSignature.ConfirmedExt4 -> Classification(
                Ext4CandidateStatus.CONFIRMED_EXT4,
                DetectionMethod.SUPERBLOCK_EXT4,
                PartitionClassificationReason.SUPERBLOCK_VERIFIED,
            )
            is SuperblockSignature.ConfirmedExt3,
            is SuperblockSignature.ConfirmedExt2,
            -> Classification(
                Ext4CandidateStatus.CONFIRMED_LINUX_FS,
                DetectionMethod.SUPERBLOCK_EXT2_EXT3,
                PartitionClassificationReason.SUPERBLOCK_VERIFIED,
            )
            is SuperblockSignature.ConfirmedBtrfs -> Classification(
                Ext4CandidateStatus.CONFIRMED_LINUX_FS,
                DetectionMethod.SUPERBLOCK_BTRFS,
                PartitionClassificationReason.SUPERBLOCK_VERIFIED,
            )
            is SuperblockSignature.ConfirmedXfs -> Classification(
                Ext4CandidateStatus.CONFIRMED_LINUX_FS,
                DetectionMethod.SUPERBLOCK_XFS,
                PartitionClassificationReason.SUPERBLOCK_VERIFIED,
            )
            is SuperblockSignature.ConfirmedF2fs -> Classification(
                Ext4CandidateStatus.CONFIRMED_LINUX_FS,
                DetectionMethod.SUPERBLOCK_F2FS,
                PartitionClassificationReason.SUPERBLOCK_VERIFIED,
            )
            is SuperblockSignature.ConfirmedLvm2 -> Classification(
                Ext4CandidateStatus.CONFIRMED_LINUX_FS,
                DetectionMethod.SUPERBLOCK_LVM2,
                PartitionClassificationReason.SUPERBLOCK_VERIFIED,
            )
            is SuperblockSignature.ConfirmedNtfs -> Classification(
                Ext4CandidateStatus.CONFIRMED_NTFS,
                DetectionMethod.SUPERBLOCK_NTFS,
                PartitionClassificationReason.SUPERBLOCK_VERIFIED,
            )
            is SuperblockSignature.ConfirmedLuks -> Classification(
                Ext4CandidateStatus.POSSIBLE_LUKS,
                DetectionMethod.SUPERBLOCK_LUKS,
                PartitionClassificationReason.SUPERBLOCK_VERIFIED,
            )
            is SuperblockSignature.ConfirmedBitLocker -> Classification(
                Ext4CandidateStatus.POSSIBLE_BITLOCKER,
                DetectionMethod.SUPERBLOCK_BITLOCKER,
                PartitionClassificationReason.SUPERBLOCK_VERIFIED,
            )
            else -> classifyFromMetadata(
                contentUpper = contentUpper,
                fs = fs,
                isInternal = partitionInfo.isInternal,
                mountPoint = partitionInfo.mountPoint,
            )
        }

        return DiskPartition(
            deviceIdentifier = partitionInfo.deviceIdentifier,
            deviceNode = partitionInfo.deviceNode,
            rawDeviceNode = partitionInfo.rawDeviceNode,
            parentDiskIdentifier = diskInfo.deviceIdentifier,
            diskName = diskInfo.mediaName ?: partitionInfo.mediaName ?: diskInfo.deviceIdentifier,
            diskUuid = partitionInfo.diskUuid ?: diskInfo.diskUuid,
            volumeUuid = partitionInfo.volumeUuid,
            volumeName = partitionInfo.volumeName,
            contentType = partitionInfo.contentType,
            filesystemType = detectedFsOverride?.id ?: partitionInfo.filesystemType,
            mountPoint = partitionInfo.mountPoint,
            sizeBytes = partitionInfo.sizeBytes,
            isInternal = partitionInfo.isInternal,
            isRemovable = partitionInfo.isRemovable || diskInfo.isRemovable,
            isEjectable = partitionInfo.isEjectable || diskInfo.isEjectable,
            connectionType = connection,
            status = classification.status,
            detectionMethod = classification.method,
            classificationReason = classification.reason,
        )
    }

    private fun classifyFromMetadata(
        contentUpper: String,
        fs: String,
        isInternal: Boolean,
        mountPoint: String?,
    ): Classification {
        val knownFs = KnownFilesystem.fromId(fs)

        if (knownFs == KnownFilesystem.EXT4) {
            return Classification(
                Ext4CandidateStatus.CONFIRMED_EXT4,
                DetectionMethod.DISKUTIL_FS_HINT,
                PartitionClassificationReason.FILESYSTEM_HINT,
            )
        }

        if (knownFs != null && knownFs != KnownFilesystem.NTFS && knownFs != KnownFilesystem.LVM2) {
            return Classification(
                Ext4CandidateStatus.CONFIRMED_LINUX_FS,
                DetectionMethod.DISKUTIL_FS_HINT,
                PartitionClassificationReason.FILESYSTEM_HINT,
            )
        }

        if (!isInternal && knownFs == KnownFilesystem.NTFS) {
            return Classification(
                Ext4CandidateStatus.CONFIRMED_NTFS,
                DetectionMethod.DISKUTIL_FS_HINT,
                PartitionClassificationReason.EXTERNAL_NTFS_READ_WRITE,
            )
        }

        if (contentUpper == PartitionClassificationSpec.GPT_LINUX_LUKS_GUID) {
            return Classification(
                Ext4CandidateStatus.POSSIBLE_LUKS,
                DetectionMethod.DISKUTIL_LINUX_GPT,
                PartitionClassificationReason.GPT_LINUX_LUKS,
            )
        }

        PartitionClassificationSpec.GPT_LINUX_SPECIFIC_REASONS[contentUpper]?.let { specificReason ->
            return Classification(
                Ext4CandidateStatus.LINUX_PARTITION,
                DetectionMethod.DISKUTIL_LINUX_GPT,
                specificReason,
            )
        }

        if (contentUpper in PartitionClassificationSpec.GPT_LINUX_FILESYSTEM_TYPES) {
            return Classification(
                Ext4CandidateStatus.LINUX_PARTITION,
                DetectionMethod.DISKUTIL_LINUX_GPT,
                PartitionClassificationReason.GPT_LINUX_FILESYSTEM,
            )
        }

        if (contentUpper == PartitionClassificationSpec.GPT_LINUX_LVM_GUID) {
            return Classification(
                Ext4CandidateStatus.LINUX_PARTITION,
                DetectionMethod.DISKUTIL_LINUX_GPT,
                PartitionClassificationReason.GPT_LINUX_LVM,
            )
        }

        if (contentUpper in PartitionClassificationSpec.MBR_LINUX_TYPES) {
            return Classification(
                Ext4CandidateStatus.LINUX_PARTITION,
                DetectionMethod.DISKUTIL_LINUX_MBR,
                PartitionClassificationReason.MBR_LINUX,
            )
        }

        val isExternalUnmountedPotentialEncrypted = !isInternal &&
            mountPoint == null &&
            fs.isBlank() &&
            contentUpper in PartitionClassificationSpec.WINDOWS_DATA_CONTENT_TYPES

        if (isExternalUnmountedPotentialEncrypted) {
            return Classification(
                Ext4CandidateStatus.UNRECOGNIZED_EXTERNAL,
                DetectionMethod.EXTERNAL_UNRECOGNIZED,
                PartitionClassificationReason.EXTERNAL_UNMOUNTED_POTENTIAL_ENCRYPTED,
            )
        }

        val isKnownMacOrWin = PartitionClassificationSpec.EXCLUDED_CONTENT_TOKENS.any { contentUpper.contains(it) } ||
            fs in PartitionClassificationSpec.NON_LINUX_HOST_FILESYSTEMS

        if (!isInternal && mountPoint == null && !isKnownMacOrWin && contentUpper != PartitionClassificationSpec.GPT_SCHEME_TOKEN) {
            return Classification(
                Ext4CandidateStatus.UNRECOGNIZED_EXTERNAL,
                DetectionMethod.EXTERNAL_UNRECOGNIZED,
                PartitionClassificationReason.EXTERNAL_UNMOUNTED_UNKNOWN,
            )
        }

        return Classification(
            Ext4CandidateStatus.NON_LINUX,
            DetectionMethod.OTHER,
            PartitionClassificationReason.NON_LINUX,
        )
    }

    private fun resolveConnectionType(busProtocol: String?, isInternal: Boolean): DiskConnectionType {
        val normalized = busProtocol.orEmpty().lowercase()
        return when {
            normalized.contains(PartitionClassificationSpec.BUS_USB) -> DiskConnectionType.USB
            normalized.contains(PartitionClassificationSpec.BUS_THUNDERBOLT) -> DiskConnectionType.THUNDERBOLT
            normalized.contains(PartitionClassificationSpec.BUS_NVME) -> DiskConnectionType.NVME
            normalized.contains(PartitionClassificationSpec.BUS_SATA) ||
                normalized.contains(PartitionClassificationSpec.BUS_AHCI) -> DiskConnectionType.SATA
            isInternal -> DiskConnectionType.INTERNAL
            else -> DiskConnectionType.UNKNOWN
        }
    }

    private data class Classification(
        val status: Ext4CandidateStatus,
        val method: DetectionMethod,
        val reason: PartitionClassificationReason,
    )
}
