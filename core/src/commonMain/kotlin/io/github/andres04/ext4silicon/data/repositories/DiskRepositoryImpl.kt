package io.github.andres04.ext4silicon.data.repositories

import io.github.andres04.ext4silicon.data.datasource.DiskScanner
import io.github.andres04.ext4silicon.domain.model.DiskScanReport
import io.github.andres04.ext4silicon.domain.repository.DiskRepository

class DiskRepositoryImpl(
    private val diskScanner: DiskScanner,
) : DiskRepository {
    override suspend fun detectExt4Disks(): Result<DiskScanReport> {
        return diskScanner.scanPhysicalDisks()
    }
}
