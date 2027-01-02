package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.DiskMetadataSnapshot
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.DiskScanNoteKey
import io.github.andres04.ext4silicon.domain.model.DiskScanReport
import io.github.andres04.ext4silicon.domain.model.SuperblockSignature
import io.github.andres04.ext4silicon.domain.repository.DiskRepository

/**
 * Application Use Case: fetches physical disks & optional superblock probes from [DiskRepository],
 * then classifies every partition using [ClassifyPartitionUseCase] to build a [DiskScanReport].
 */
class DetectExt4DisksUseCase(
    private val diskRepository: DiskRepository,
    private val classifyPartition: ClassifyPartitionUseCase,
) {
    suspend operator fun invoke(): Result<DiskScanReport> {
        val disks = diskRepository.listPhysicalDisks().getOrElse { return Result.failure(it) }
        val allPartitions = mutableListOf<DiskPartition>()
        var sawPermissionDeniedOnCandidate = false

        for (disk in disks) {
            val targets = disk.partitions.ifEmpty { listOf(disk.diskInfo) }
            for (partInfo in targets) {
                val (enrichedInfo, signature) = if (disk.partitions.isEmpty() || classifyPartition.shouldProbeRawHeader(partInfo)) {
                    probeOrFallback(partInfo)
                } else {
                    partInfo to SuperblockSignature.NoMatch
                }

                val classified = classifyPartition(disk.diskInfo, enrichedInfo, signature)
                if (classified.isExt4Candidate && signature is SuperblockSignature.PermissionDenied) {
                    sawPermissionDeniedOnCandidate = true
                }
                allPartitions.add(classified)
            }
        }

        val candidates = allPartitions.filter { it.isExt4Candidate }
        val noteKeys = buildList {
            add(DiskScanNoteKey.UNPRIVILEGED_SCAN)
            if (sawPermissionDeniedOnCandidate) {
                add(DiskScanNoteKey.RAW_READ_BLOCKED)
            } else if (candidates.isEmpty()) {
                add(DiskScanNoteKey.NO_EXT4_FOUND)
            }
        }

        return Result.success(
            DiskScanReport(
                totalPhysicalDisks = disks.size,
                totalScannedPartitions = allPartitions.size,
                allPartitions = allPartitions,
                ext4Candidates = candidates,
                notes = emptyList(),
                noteKeys = noteKeys,
            ),
        )
    }

    private suspend fun probeOrFallback(
        partInfo: DiskMetadataSnapshot,
    ): Pair<DiskMetadataSnapshot, SuperblockSignature> {
        val probed = diskRepository.probeSuperblockSilent(partInfo.rawDeviceNode)
            ?: return partInfo to SuperblockSignature.PermissionDenied

        val enriched = if (partInfo.volumeName.isNullOrBlank() && !probed.volumeLabel.isNullOrBlank()) {
            partInfo.copy(volumeName = probed.volumeLabel)
        } else {
            partInfo
        }
        return enriched to probed.signature
    }
}
