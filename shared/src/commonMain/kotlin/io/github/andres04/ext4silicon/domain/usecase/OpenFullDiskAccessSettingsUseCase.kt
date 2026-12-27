package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.repository.MountRepository

class OpenFullDiskAccessSettingsUseCase(
    private val mountRepository: MountRepository,
) {
    suspend operator fun invoke(): Result<Unit> = mountRepository.openFullDiskAccessSettings()
}
