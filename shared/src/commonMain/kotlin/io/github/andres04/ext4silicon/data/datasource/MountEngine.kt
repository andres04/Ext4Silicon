package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.MountProgress
import io.github.andres04.ext4silicon.domain.model.MountSession
import io.github.andres04.ext4silicon.domain.model.PartitionEncryptionProbe

interface MountEngine {
    suspend fun getActiveSessions(): List<MountSession>

    suspend fun probeEncryption(
        partition: DiskPartition,
        macAdminPassword: CharArray? = null,
    ): Result<PartitionEncryptionProbe>

    suspend fun mountPartition(
        partition: DiskPartition,
        alpineIsoPath: String,
        luksPassphrase: CharArray?,
        macAdminPassword: CharArray? = null,
        onProgress: suspend (MountProgress) -> Unit,
    )

    suspend fun unmountPartition(
        session: MountSession,
        onProgress: suspend (MountProgress) -> Unit,
    )

    suspend fun openInFinder(volumePath: String): Result<Unit>

    suspend fun openFullDiskAccessSettings(): Result<Unit>
}
