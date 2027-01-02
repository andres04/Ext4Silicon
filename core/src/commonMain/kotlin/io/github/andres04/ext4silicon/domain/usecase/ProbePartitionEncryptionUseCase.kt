package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.Ext4CandidateStatus
import io.github.andres04.ext4silicon.domain.model.KnownFilesystem
import io.github.andres04.ext4silicon.domain.model.PartitionEncryptionProbe
import io.github.andres04.ext4silicon.domain.repository.MountRepository

class ProbePartitionEncryptionUseCase(
    private val mountRepository: MountRepository,
) {
    suspend operator fun invoke(partition: DiskPartition): Result<PartitionEncryptionProbe> {
        return when (partition.status) {
            Ext4CandidateStatus.CONFIRMED_EXT4,
            Ext4CandidateStatus.CONFIRMED_LINUX_FS,
            -> {
                val probe = when (KnownFilesystem.fromId(partition.filesystemType)) {
                    KnownFilesystem.EXT2 -> PartitionEncryptionProbe.PLAIN_EXT2
                    KnownFilesystem.EXT3 -> PartitionEncryptionProbe.PLAIN_EXT3
                    KnownFilesystem.BTRFS -> PartitionEncryptionProbe.PLAIN_BTRFS
                    KnownFilesystem.XFS -> PartitionEncryptionProbe.PLAIN_XFS
                    KnownFilesystem.F2FS -> PartitionEncryptionProbe.PLAIN_F2FS
                    KnownFilesystem.LVM2 -> PartitionEncryptionProbe.PLAIN_LVM2
                    KnownFilesystem.NTFS -> PartitionEncryptionProbe.PLAIN_NTFS
                    KnownFilesystem.EXT4, null -> PartitionEncryptionProbe.PLAIN_EXT4
                }
                Result.success(probe)
            }
            Ext4CandidateStatus.CONFIRMED_NTFS -> Result.success(PartitionEncryptionProbe.PLAIN_NTFS)
            Ext4CandidateStatus.POSSIBLE_LUKS -> Result.success(PartitionEncryptionProbe.LUKS_ENCRYPTED)
            Ext4CandidateStatus.POSSIBLE_BITLOCKER -> Result.success(PartitionEncryptionProbe.BITLOCKER_ENCRYPTED)
            else -> mountRepository.probeEncryption(partition)
        }
    }
}
