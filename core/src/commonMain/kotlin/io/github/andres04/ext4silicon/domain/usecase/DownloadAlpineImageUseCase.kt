package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.repository.AlpineRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

class DownloadAlpineImageUseCase(
    private val alpineRepository: AlpineRepository,
) {
    operator fun invoke(forceRedownload: Boolean = false): Flow<AlpineDownloadStatus> = flow {
        emit(AlpineDownloadStatus.Checking)

        if (!forceRedownload) {
            val localStatus = alpineRepository.getLocalStatus()
            if (localStatus is AlpineDownloadStatus.Ready) {
                emit(localStatus)
                return@flow
            }
        }

        val release = alpineRepository.fetchLatestRelease().getOrElse { error ->
            emit(
                AlpineDownloadStatus.Failed(
                    message = error.message ?: "No se pudo consultar la última versión de Alpine Linux.",
                ),
            )
            return@flow
        }

        emitAll(alpineRepository.downloadRelease(release))
    }
}
