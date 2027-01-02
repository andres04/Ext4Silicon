package io.github.andres04.ext4silicon.domain.repository

import io.github.andres04.ext4silicon.domain.model.DiscoveredDisk
import io.github.andres04.ext4silicon.domain.model.SuperblockProbe

interface DiskRepository {
    suspend fun listPhysicalDisks(): Result<List<DiscoveredDisk>>

    suspend fun probeSuperblockSilent(rawDeviceNode: String): SuperblockProbe?
}
