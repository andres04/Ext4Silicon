package io.github.andres04.ext4silicon.data.repositories

import io.github.andres04.ext4silicon.data.datasource.AlpineFileStore
import io.github.andres04.ext4silicon.data.ioDispatcher
import io.github.andres04.ext4silicon.data.network.AlpineApi
import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.model.AlpineRelease
import io.github.andres04.ext4silicon.domain.repository.AlpineRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn

class AlpineRepositoryImpl(
    private val alpineApi: AlpineApi,
    private val fileStore: AlpineFileStore,
) : AlpineRepository {

    override suspend fun getLocalStatus(): AlpineDownloadStatus = fileStore.getLocalStatus()

    override suspend fun fetchLatestRelease(): Result<AlpineRelease> = alpineApi.fetchLatestRelease()

    override fun downloadRelease(release: AlpineRelease): Flow<AlpineDownloadStatus> = channelFlow {
        send(
            AlpineDownloadStatus.Downloading(
                release = release,
                bytesDownloaded = 0L,
                totalBytes = release.sizeBytes,
            ),
        )

        var lastEmittedPercent = -1
        val ready = fileStore.saveWithVerification(
            release = release,
            writer = { onChunk ->
                alpineApi.downloadIsoStream(release, onChunk)
            },
            onProgress = { downloaded, total ->
                val pct = if (total > 0L) ((downloaded * 100L) / total).toInt() else 0
                if (pct != lastEmittedPercent || downloaded == total) {
                    lastEmittedPercent = pct
                    send(
                        AlpineDownloadStatus.Downloading(
                            release = release,
                            bytesDownloaded = downloaded,
                            totalBytes = total,
                        ),
                    )
                }
            },
            onVerifying = {
                send(AlpineDownloadStatus.Verifying(release))
            },
        )
        send(ready)
    }.catch { error ->
        if (error is CancellationException) throw error
        emit(
            AlpineDownloadStatus.Failed(
                message = error.message ?: "Error inesperado durante la descarga de Alpine Linux.",
            ),
        )
    }.flowOn(ioDispatcher)

    override suspend fun removeLocalImage(): Result<Unit> = fileStore.removeLocalImage()

    override fun storageDirectoryPath(): String = fileStore.storageDirectoryPath()
}
