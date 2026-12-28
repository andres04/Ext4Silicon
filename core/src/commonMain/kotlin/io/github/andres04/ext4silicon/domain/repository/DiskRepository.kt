package io.github.andres04.ext4silicon.domain.repository

import io.github.andres04.ext4silicon.domain.model.DiskScanReport

interface DiskRepository {
    suspend fun detectExt4Disks(): Result<DiskScanReport>
}
