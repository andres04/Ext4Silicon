package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.Ext4CandidateStatus
import io.github.andres04.ext4silicon.domain.model.PartitionEncryptionProbe
import io.github.andres04.ext4silicon.domain.repository.MountRepository

class ProbePartitionEncryptionUseCase(
    private val mountRepository: MountRepository,
) {
    suspend operator fun invoke(
        partition: DiskPartition,
        macAdminPassword: CharArray? = null,
    ): Result<PartitionEncryptionProbe> {
        return when (partition.status) {
            Ext4CandidateStatus.CONFIRMED_EXT4 -> {
                macAdminPassword?.fill('\u0000')
                Result.success(PartitionEncryptionProbe.PLAIN_EXT4)
            }
            Ext4CandidateStatus.POSSIBLE_LUKS -> {
                macAdminPassword?.fill('\u0000')
                Result.success(PartitionEncryptionProbe.LUKS_ENCRYPTED)
            }
            else -> mountRepository.probeEncryption(partition, macAdminPassword)
        }
    }
}
