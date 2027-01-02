package io.github.andres04.ext4silicon.data.repositories

import io.github.andres04.ext4silicon.data.datasource.MountEngine
import io.github.andres04.ext4silicon.data.ioDispatcher
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.EncryptionMode
import io.github.andres04.ext4silicon.domain.model.MountErrorCode
import io.github.andres04.ext4silicon.domain.model.MountProgress
import io.github.andres04.ext4silicon.domain.model.MountSession
import io.github.andres04.ext4silicon.domain.model.PartitionEncryptionProbe
import io.github.andres04.ext4silicon.domain.repository.MountRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn

class MountRepositoryImpl(
    private val mountEngine: MountEngine,
) : MountRepository {

    override suspend fun getActiveSessions(): List<MountSession> = mountEngine.getActiveSessions()

    override suspend fun probeEncryption(partition: DiskPartition): Result<PartitionEncryptionProbe> {
        return mountEngine.probeEncryption(partition)
    }

    override fun mountPartition(
        partition: DiskPartition,
        alpineIsoPath: String,
        luksPassphrase: CharArray?,
        encryptionMode: EncryptionMode,
    ): Flow<MountProgress> = channelFlow {
        mountEngine.mountPartition(
            partition = partition,
            alpineIsoPath = alpineIsoPath,
            luksPassphrase = luksPassphrase,
            encryptionMode = encryptionMode,
            onProgress = { progress -> send(progress) },
        )
    }.catch { error ->
        if (error is CancellationException) throw error
        emit(
            MountProgress.Failed(
                message = error.message ?: "Unexpected error while mounting partition.",
                errorCode = MountErrorCode.UNEXPECTED_MOUNT_ERROR,
            ),
        )
    }.flowOn(ioDispatcher)

    override fun unmountPartition(session: MountSession): Flow<MountProgress> = channelFlow {
        mountEngine.unmountPartition(
            session = session,
            onProgress = { progress -> send(progress) },
        )
    }.catch { error ->
        if (error is CancellationException) throw error
        emit(
            MountProgress.Failed(
                message = error.message ?: "Unexpected error while unmounting volume.",
                errorCode = MountErrorCode.UNEXPECTED_UNMOUNT_ERROR,
            ),
        )
    }.flowOn(ioDispatcher)

    override suspend fun openInFinder(volumePath: String): Result<Unit> {
        return mountEngine.openInFinder(volumePath)
    }

    override suspend fun openFullDiskAccessSettings(): Result<Unit> {
        return mountEngine.openFullDiskAccessSettings()
    }
}
