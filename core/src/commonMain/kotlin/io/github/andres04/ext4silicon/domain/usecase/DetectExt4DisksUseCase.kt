package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.DiskScanReport
import io.github.andres04.ext4silicon.domain.repository.DiskRepository

class DetectExt4DisksUseCase(
    private val diskRepository: DiskRepository,
) {
    suspend operator fun invoke(): Result<DiskScanReport> {
        return diskRepository.detectExt4Disks()
    }
}
