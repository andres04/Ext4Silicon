package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.DiskMetadataSnapshot

data class RawPhysicalDisk(
    val diskInfo: DiskMetadataSnapshot,
    val partitions: List<DiskMetadataSnapshot>,
)

/**
 * Atomic DataSource responsible ONLY for querying raw physical disk & partition metadata from the OS.
 */
interface DiskDiscoveryDataSource {
    suspend fun listPhysicalDisks(): Result<List<RawPhysicalDisk>>
}
