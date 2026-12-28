package io.github.andres04.ext4silicon.domain.repository

import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.MountProgress
import io.github.andres04.ext4silicon.domain.model.MountSession
import io.github.andres04.ext4silicon.domain.model.PartitionEncryptionProbe
import kotlinx.coroutines.flow.Flow

interface MountRepository {
    suspend fun getActiveSessions(): List<MountSession>

    suspend fun probeEncryption(
        partition: DiskPartition,
        macAdminPassword: CharArray? = null,
    ): Result<PartitionEncryptionProbe>

    fun mountPartition(
        partition: DiskPartition,
        alpineIsoPath: String,
        luksPassphrase: CharArray?,
        macAdminPassword: CharArray? = null,
    ): Flow<MountProgress>

    fun unmountPartition(session: MountSession): Flow<MountProgress>

    suspend fun openInFinder(volumePath: String): Result<Unit>

    suspend fun openFullDiskAccessSettings(): Result<Unit>
}
