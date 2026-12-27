package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.QemuInstallStatus
import io.github.andres04.ext4silicon.domain.repository.QemuRepository
import kotlinx.coroutines.flow.Flow

class InstallQemuUseCase(
    private val qemuRepository: QemuRepository,
) {
    operator fun invoke(): Flow<QemuInstallStatus> = qemuRepository.installQemu()
}
