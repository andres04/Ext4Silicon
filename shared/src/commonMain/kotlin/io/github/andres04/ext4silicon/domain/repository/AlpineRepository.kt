package io.github.andres04.ext4silicon.domain.repository

import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.model.AlpineRelease
import kotlinx.coroutines.flow.Flow

interface AlpineRepository {
    suspend fun getLocalStatus(): AlpineDownloadStatus

    suspend fun fetchLatestRelease(): Result<AlpineRelease>

    fun downloadRelease(release: AlpineRelease): Flow<AlpineDownloadStatus>

    suspend fun removeLocalImage(): Result<Unit>

    fun storageDirectoryPath(): String
}
