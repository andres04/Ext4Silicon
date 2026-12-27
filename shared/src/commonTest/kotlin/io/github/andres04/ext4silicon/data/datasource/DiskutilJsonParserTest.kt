package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.DetectionMethod
import io.github.andres04.ext4silicon.domain.model.DiskConnectionType
import io.github.andres04.ext4silicon.domain.model.Ext4CandidateStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DiskutilJsonParserTest {

    @Test
    fun parsesPhysicalDiskListJson() {
        val json = """
            {
              "AllDisksAndPartitions": [
                {
                  "DeviceIdentifier": "disk0",
                  "Size": 1000204886016,
                  "Content": "GUID_partition_scheme",
                  "Partitions": [
                    { "DeviceIdentifier": "disk0s1", "Size": 524288000 },
                    { "DeviceIdentifier": "disk0s2", "Size": 994662584320 }
                  ]
                },
                {
                  "DeviceIdentifier": "disk4",
                  "Size": 2000398934016,
                  "Content": "GUID_partition_scheme",
                  "Partitions": [
                    { "DeviceIdentifier": "disk4s1", "Size": 2000397795328 }
                  ]
                }
              ]
            }
        """.trimIndent()

        val result = DiskutilJsonParser.parsePhysicalDiskList(json)
        assertEquals(2, result.size)
        assertEquals("disk4", result[1].deviceIdentifier)
        assertEquals(listOf("disk4s1"), result[1].partitionIdentifiers)
    }

    @Test
    fun detectsExt4SuperblockMagic() {
        val bytes = ByteArray(SuperblockHeaderProbe.REQUIRED_BYTES)
        bytes[1024 + 0x38] = 0x53
        bytes[1024 + 0x39] = 0xEF.toByte()
        assertEquals(SuperblockProbeResult.ConfirmedExt4, SuperblockHeaderProbe.inspect(bytes))
    }

    @Test
    fun detectsLuksHeaderMagic() {
        val bytes = ByteArray(SuperblockHeaderProbe.REQUIRED_BYTES)
        bytes[0] = 'L'.code.toByte()
        bytes[1] = 'U'.code.toByte()
        bytes[2] = 'K'.code.toByte()
        bytes[3] = 'S'.code.toByte()
        bytes[4] = 0xBA.toByte()
        bytes[5] = 0xBE.toByte()
        assertEquals(SuperblockProbeResult.ConfirmedLuks, SuperblockHeaderProbe.inspect(bytes))
    }

    @Test
    fun classifiesUsbLinuxGptPartitionEvenWithoutRootRead() {
        val disk = DiskInfoMetadata(
            deviceIdentifier = "disk4",
            deviceNode = "/dev/disk4",
            parentWholeDisk = "disk4",
            mediaName = "Samsung NVMe USB",
            volumeName = null,
            diskUuid = "DISK-UUID-1",
            volumeUuid = null,
            contentType = "GUID_partition_scheme",
            filesystemType = null,
            mountPoint = null,
            sizeBytes = 1_000_000_000_000L,
            isInternal = false,
            isRemovable = true,
            isEjectable = true,
            busProtocol = "USB",
        )
        val partition = disk.copy(
            deviceIdentifier = "disk4s1",
            deviceNode = "/dev/disk4s1",
            contentType = "Linux Filesystem",
        )

        val classified = DiskutilJsonParser.classifyPartition(
            diskInfo = disk,
            partitionInfo = partition,
            probeResult = SuperblockProbeResult.PermissionDenied,
        )

        assertTrue(classified.isExt4Candidate)
        assertEquals(Ext4CandidateStatus.LINUX_PARTITION, classified.status)
        assertEquals(DetectionMethod.DISKUTIL_LINUX_GPT, classified.detectionMethod)
        assertEquals(DiskConnectionType.USB, classified.connectionType)
        assertEquals("/dev/rdisk4s1", classified.rawDeviceNode)
        assertTrue(classified.statusReason.contains("root"))
    }

    @Test
    fun ignoresInternalApfsPartition() {
        val disk = DiskInfoMetadata(
            deviceIdentifier = "disk0",
            deviceNode = "/dev/disk0",
            parentWholeDisk = "disk0",
            mediaName = "APPLE SSD",
            volumeName = "Macintosh HD",
            diskUuid = "INT-1",
            volumeUuid = "VOL-1",
            contentType = "Apple_APFS",
            filesystemType = "apfs",
            mountPoint = "/",
            sizeBytes = 500_000_000_000L,
            isInternal = true,
            isRemovable = false,
            isEjectable = false,
            busProtocol = "Apple Fabric",
        )

        val classified = DiskutilJsonParser.classifyPartition(
            diskInfo = disk,
            partitionInfo = disk,
            probeResult = SuperblockProbeResult.NoMatch,
        )

        assertFalse(classified.isExt4Candidate)
        assertEquals(Ext4CandidateStatus.NON_LINUX, classified.status)
    }

    @Test
    fun detectsInternalAsahiDualBootPartitionsWithoutAppleFalsePositives() {
        val internalDisk = DiskInfoMetadata(
            deviceIdentifier = "disk0",
            deviceNode = "/dev/disk0",
            parentWholeDisk = "disk0",
            mediaName = "APPLE SSD AP1024Z",
            volumeName = null,
            diskUuid = "APPLE-DISK0-UUID",
            volumeUuid = null,
            contentType = "GUID_partition_scheme",
            filesystemType = null,
            mountPoint = null,
            sizeBytes = 1_000_555_581_440L,
            isInternal = true,
            isRemovable = false,
            isEjectable = false,
            busProtocol = "Apple Fabric",
        )

        val partitions = listOf(
            internalDisk.copy(deviceIdentifier = "disk0s1", deviceNode = "/dev/disk0s1", contentType = "Apple_APFS_ISC"),
            internalDisk.copy(deviceIdentifier = "disk0s2", deviceNode = "/dev/disk0s2", contentType = "Apple_APFS", filesystemType = "apfs", mountPoint = "/"),
            internalDisk.copy(deviceIdentifier = "disk0s3", deviceNode = "/dev/disk0s3", contentType = "EFI"),
            internalDisk.copy(deviceIdentifier = "disk0s4", deviceNode = "/dev/disk0s4", contentType = "Linux Filesystem", diskUuid = "ASAHI-BOOT-UUID"),
            internalDisk.copy(deviceIdentifier = "disk0s5", deviceNode = "/dev/disk0s5", contentType = "B921B045-1DF0-41C3-AF44-4C6F280D3FAE", diskUuid = "ASAHI-ROOT-UUID"),
            internalDisk.copy(deviceIdentifier = "disk0s6", deviceNode = "/dev/disk0s6", contentType = "933AC7E1-2EB4-4F13-B844-0E14E2AEF915", diskUuid = "ASAHI-HOME-UUID"),
            internalDisk.copy(deviceIdentifier = "disk0s7", deviceNode = "/dev/disk0s7", contentType = "Apple_APFS_Recovery"),
        )

        val classified = partitions.map { part ->
            DiskutilJsonParser.classifyPartition(
                diskInfo = internalDisk,
                partitionInfo = part,
                probeResult = SuperblockProbeResult.PermissionDenied,
            )
        }

        val candidates = classified.filter { it.isExt4Candidate }
        assertEquals(listOf("disk0s4", "disk0s5", "disk0s6"), candidates.map { it.deviceIdentifier })
        assertTrue(candidates.all { it.isInternal && it.connectionType == DiskConnectionType.INTERNAL })
        assertTrue(candidates.all { it.detectionMethod == DetectionMethod.DISKUTIL_LINUX_GPT })
        assertEquals("/dev/rdisk0s5", candidates[1].rawDeviceNode)
        assertTrue(candidates[1].statusReason.contains("Linux ARM64 Root"))
        assertTrue(candidates[2].statusReason.contains("Linux /home"))
    }
}
