package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.MountSession
import io.github.andres04.ext4silicon.domain.repository.MountRepository

class GetActiveMountSessionsUseCase(
    private val mountRepository: MountRepository,
) {
    suspend operator fun invoke(): List<MountSession> = mountRepository.getActiveSessions()
}
