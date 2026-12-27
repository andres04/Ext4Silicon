package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.repository.MountRepository

class OpenMountedVolumeUseCase(
    private val mountRepository: MountRepository,
) {
    suspend operator fun invoke(volumePath: String): Result<Unit> {
        if (volumePath.isBlank()) {
            return Result.failure(IllegalArgumentException("La ruta del volumen montado está vacía."))
        }
        return mountRepository.openInFinder(volumePath)
    }
}
