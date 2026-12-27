package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.repository.AlpineRepository

class RemoveAlpineImageUseCase(
    private val alpineRepository: AlpineRepository,
) {
    suspend operator fun invoke(): Result<Unit> = alpineRepository.removeLocalImage()
}
