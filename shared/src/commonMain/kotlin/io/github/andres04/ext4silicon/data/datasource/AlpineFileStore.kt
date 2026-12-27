package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.model.AlpineRelease

interface AlpineFileStore {
    fun storageDirectoryPath(): String

    suspend fun getLocalStatus(): AlpineDownloadStatus

    suspend fun saveWithVerification(
        release: AlpineRelease,
        writer: suspend (onChunk: suspend (ByteArray, Int, Long) -> Unit) -> Unit,
        onProgress: suspend (bytesDownloaded: Long, totalBytes: Long) -> Unit,
        onVerifying: suspend () -> Unit,
    ): AlpineDownloadStatus.Ready

    suspend fun removeLocalImage(): Result<Unit>
}
