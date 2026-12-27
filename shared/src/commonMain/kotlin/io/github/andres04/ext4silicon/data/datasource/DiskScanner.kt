package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.DiskScanReport

interface DiskScanner {
    suspend fun scanPhysicalDisks(): Result<DiskScanReport>
}
