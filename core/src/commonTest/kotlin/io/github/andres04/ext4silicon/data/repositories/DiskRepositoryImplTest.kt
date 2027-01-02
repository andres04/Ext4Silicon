package io.github.andres04.ext4silicon.data.repositories

import io.github.andres04.ext4silicon.data.datasource.DiskDiscoveryDataSource
import io.github.andres04.ext4silicon.data.datasource.PartitionProbeDataSource
import io.github.andres04.ext4silicon.data.datasource.RawPhysicalDisk
import io.github.andres04.ext4silicon.data.datasource.RawSuperblockProbe
import io.github.andres04.ext4silicon.domain.model.DiskMetadataSnapshot
import io.github.andres04.ext4silicon.domain.model.DiskScanNoteKey
import io.github.andres04.ext4silicon.domain.model.Ext4CandidateStatus
import io.github.andres04.ext4silicon.domain.model.SuperblockSignature
import io.github.andres04.ext4silicon.domain.usecase.ClassifyPartitionUseCase
import io.github.andres04.ext4silicon.domain.usecase.DetectExt4DisksUseCase
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DiskRepositoryImplTest {

    @Test
    fun detectUseCaseEnrichesPartitionsWithVolumeLabelsAndExactTypes() = runTest {
        val disk = DiskMetadataSnapshot(
            deviceIdentifier = "disk9",
            deviceNode = "/dev/disk9",
            parentWholeDisk = "disk9",
            mediaName = "Samsung T7",
            volumeName = null,
            diskUuid = "DISK-9",
            volumeUuid = null,
            contentType = "GUID_partition_scheme",
            filesystemType = null,
            mountPoint = null,
            sizeBytes = 500_000_000_000L,
            isInternal = false,
            isRemovable = true,
            isEjectable = true,
            busProtocol = "USB",
        )
        val xfsPart = disk.copy(deviceIdentifier = "disk9s1", deviceNode = "/dev/disk9s1", rawDeviceNode = "/dev/rdisk9s1", contentType = "Linux Filesystem")
        val luksPart = disk.copy(deviceIdentifier = "disk9s2", deviceNode = "/dev/disk9s2", rawDeviceNode = "/dev/rdisk9s2", contentType = "Linux Filesystem")
        val apfsPart = disk.copy(deviceIdentifier = "disk9s3", deviceNode = "/dev/disk9s3", rawDeviceNode = "/dev/rdisk9s3", contentType = "Apple_APFS", filesystemType = "apfs", mountPoint = "/Volumes/Mac")

        val fakeDiscovery = object : DiskDiscoveryDataSource {
            override suspend fun listPhysicalDisks(): Result<List<RawPhysicalDisk>> =
                Result.success(listOf(RawPhysicalDisk(disk, listOf(xfsPart, luksPart, apfsPart))))
        }
        val probedNodes = mutableListOf<String>()
        val fakeProbe = object : PartitionProbeDataSource {
            override suspend fun probeSilentIfAvailable(rawDeviceNode: String): RawSuperblockProbe? {
                probedNodes.add(rawDeviceNode)
                return when (rawDeviceNode) {
                    "/dev/rdisk9s1" -> RawSuperblockProbe(SuperblockSignature.ConfirmedXfs, label = "WORK_XFS")
                    "/dev/rdisk9s2" -> RawSuperblockProbe(SuperblockSignature.ConfirmedLuks, label = "VAULT")
                    else -> null
                }
            }
        }

        val repo = DiskRepositoryImpl(fakeDiscovery, fakeProbe)
        val useCase = DetectExt4DisksUseCase(repo, ClassifyPartitionUseCase())
        val report = useCase().getOrThrow()

        assertEquals(listOf("/dev/rdisk9s1", "/dev/rdisk9s2"), probedNodes)
        assertEquals(2, report.ext4Candidates.size)
        assertEquals("WORK_XFS", report.ext4Candidates[0].volumeName)
        assertEquals("xfs", report.ext4Candidates[0].filesystemType)
        assertEquals(Ext4CandidateStatus.CONFIRMED_LINUX_FS, report.ext4Candidates[0].status)
        assertEquals("VAULT", report.ext4Candidates[1].volumeName)
        assertEquals(Ext4CandidateStatus.POSSIBLE_LUKS, report.ext4Candidates[1].status)
        assertFalse(DiskScanNoteKey.RAW_READ_BLOCKED in report.noteKeys)
    }

    @Test
    fun detectUseCaseFallsBackGracefullyWhenPrivilegedProbeIsUnavailable() = runTest {
        val disk = DiskMetadataSnapshot(
            deviceIdentifier = "disk4",
            deviceNode = "/dev/disk4",
            parentWholeDisk = "disk4",
            mediaName = "USB SSD",
            volumeName = null,
            diskUuid = "D4",
            volumeUuid = null,
            contentType = "GUID_partition_scheme",
            filesystemType = null,
            mountPoint = null,
            sizeBytes = 100_000_000_000L,
            isInternal = false,
            isRemovable = true,
            isEjectable = true,
            busProtocol = "USB",
        )
        val linuxPart = disk.copy(deviceIdentifier = "disk4s1", deviceNode = "/dev/disk4s1", contentType = "Linux Filesystem")

        val fakeDiscovery = object : DiskDiscoveryDataSource {
            override suspend fun listPhysicalDisks() = Result.success(listOf(RawPhysicalDisk(disk, listOf(linuxPart))))
        }
        val fakeProbe = object : PartitionProbeDataSource {
            override suspend fun probeSilentIfAvailable(rawDeviceNode: String): RawSuperblockProbe? = null
        }

        val repo = DiskRepositoryImpl(fakeDiscovery, fakeProbe)
        val useCase = DetectExt4DisksUseCase(repo, ClassifyPartitionUseCase())
        val report = useCase().getOrThrow()

        assertEquals(1, report.ext4Candidates.size)
        assertEquals(Ext4CandidateStatus.LINUX_PARTITION, report.ext4Candidates[0].status)
        assertTrue(DiskScanNoteKey.RAW_READ_BLOCKED in report.noteKeys)
    }
}
