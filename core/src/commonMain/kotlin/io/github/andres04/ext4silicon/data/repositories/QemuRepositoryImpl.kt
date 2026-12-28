package io.github.andres04.ext4silicon.data.repositories

import io.github.andres04.ext4silicon.data.datasource.QemuManager
import io.github.andres04.ext4silicon.data.ioDispatcher
import io.github.andres04.ext4silicon.domain.model.QemuInstallStatus
import io.github.andres04.ext4silicon.domain.repository.QemuRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn

class QemuRepositoryImpl(
    private val qemuManager: QemuManager,
) : QemuRepository {

    override suspend fun getStatus(): QemuInstallStatus = qemuManager.getStatus()

    override fun installQemu(): Flow<QemuInstallStatus> = channelFlow {
        qemuManager.installQemu { status -> send(status) }
    }.catch { error ->
        if (error is CancellationException) throw error
        emit(
            QemuInstallStatus.Failed(
                message = error.message ?: "Error inesperado instalando QEMU.",
            ),
        )
    }.flowOn(ioDispatcher)
}
