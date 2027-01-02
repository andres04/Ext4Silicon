package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.repository.MountRepository

class EmptyVolumePathException : IllegalArgumentException()

class OpenMountedVolumeUseCase(
    private val mountRepository: MountRepository,
) {
    suspend operator fun invoke(volumePath: String): Result<Unit> {
        if (volumePath.isBlank()) {
            return Result.failure(EmptyVolumePathException())
        }
        return mountRepository.openInFinder(volumePath)
    }
}
