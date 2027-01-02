package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.SuperblockSignature

data class RawSuperblockProbe(
    val signature: SuperblockSignature,
    val label: String? = null,
)

/**
 * Atomic DataSource responsible ONLY for read-only superblock & label inspection via the privileged helper.
 */
interface PartitionProbeDataSource {
    suspend fun probeSilentIfAvailable(rawDeviceNode: String): RawSuperblockProbe?
}
