package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.repository.AlpineRepository

class GetAlpineStatusUseCase(
    private val alpineRepository: AlpineRepository,
) {
    suspend operator fun invoke(): AlpineDownloadStatus = alpineRepository.getLocalStatus()

    fun storageDirectoryPath(): String = alpineRepository.storageDirectoryPath()
}
