package io.github.andres04.ext4silicon.data.repositories

import io.github.andres04.ext4silicon.data.datasource.DiskDiscoveryDataSource
import io.github.andres04.ext4silicon.data.datasource.PartitionProbeDataSource
import io.github.andres04.ext4silicon.domain.model.DiscoveredDisk
import io.github.andres04.ext4silicon.domain.model.SuperblockProbe
import io.github.andres04.ext4silicon.domain.repository.DiskRepository

/**
 * Pure data-access repository delegating to OS disk discovery and silent superblock probe DataSources.
 * Business classification lives strictly in the domain Use Cases.
 */
class DiskRepositoryImpl(
    private val diskDiscovery: DiskDiscoveryDataSource,
    private val partitionProbe: PartitionProbeDataSource,
) : DiskRepository {

    override suspend fun listPhysicalDisks(): Result<List<DiscoveredDisk>> {
        return diskDiscovery.listPhysicalDisks().map { rawDisks ->
            rawDisks.map { raw ->
                DiscoveredDisk(
                    diskInfo = raw.diskInfo,
                    partitions = raw.partitions,
                )
            }
        }
    }

    override suspend fun probeSuperblockSilent(rawDeviceNode: String): SuperblockProbe? {
        val raw = partitionProbe.probeSilentIfAvailable(rawDeviceNode) ?: return null
        return SuperblockProbe(
            signature = raw.signature,
            volumeLabel = raw.label,
        )
    }
}
