package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.QemuInstallStatus
import io.github.andres04.ext4silicon.domain.repository.QemuRepository

class GetQemuStatusUseCase(
    private val qemuRepository: QemuRepository,
) {
    suspend operator fun invoke(): QemuInstallStatus = qemuRepository.getStatus()
}
