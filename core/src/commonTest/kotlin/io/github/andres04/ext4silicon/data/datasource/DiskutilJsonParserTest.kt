package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.DetectionMethod
import io.github.andres04.ext4silicon.domain.model.DiskConnectionType
import io.github.andres04.ext4silicon.domain.model.DiskMetadataSnapshot
import io.github.andres04.ext4silicon.domain.model.Ext4CandidateStatus
import io.github.andres04.ext4silicon.domain.model.PartitionClassificationReason
import io.github.andres04.ext4silicon.domain.model.SuperblockSignature
import io.github.andres04.ext4silicon.domain.usecase.ClassifyPartitionUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DiskutilJsonParserTest {

    private val classifyPartition = ClassifyPartitionUseCase()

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
        val bytes = ByteArray(SuperblockHeaderParser.REQUIRED_BYTES)
        bytes[1024 + 0x38] = 0x53
        bytes[1024 + 0x39] = 0xEF.toByte()
        assertEquals(SuperblockSignature.ConfirmedExt4, SuperblockHeaderParser.inspect(bytes))
    }

    @Test
    fun distinguishesExt2Ext3AndExt4SuperblockFeatures() {
        fun makeExt(compat: Int, incompat: Int, roCompat: Int): ByteArray {
            val bytes = ByteArray(SuperblockHeaderParser.REQUIRED_BYTES)
            bytes[1024] = 1
            bytes[1024 + 0x38] = 0x53
            bytes[1024 + 0x39] = 0xEF.toByte()
            bytes[1024 + 0x5C] = (compat and 0xFF).toByte()
            bytes[1024 + 0x5D] = ((compat ushr 8) and 0xFF).toByte()
            bytes[1024 + 0x60] = (incompat and 0xFF).toByte()
            bytes[1024 + 0x61] = ((incompat ushr 8) and 0xFF).toByte()
            bytes[1024 + 0x64] = (roCompat and 0xFF).toByte()
            bytes[1024 + 0x65] = ((roCompat ushr 8) and 0xFF).toByte()
            return bytes
        }

        assertEquals(SuperblockSignature.ConfirmedExt2, SuperblockHeaderParser.inspect(makeExt(0, 0, 0)))
        assertEquals(SuperblockSignature.ConfirmedExt3, SuperblockHeaderParser.inspect(makeExt(0x0004, 0, 0)))
        assertEquals(SuperblockSignature.ConfirmedExt4, SuperblockHeaderParser.inspect(makeExt(0x0004, 0x0040, 0)))
    }

    @Test
    fun detectsBtrfsXfsF2fsLvm2BitLockerAndNtfsMagics() {
        val btrfs = ByteArray(SuperblockHeaderParser.REQUIRED_BYTES)
        "_BHRfS_M".encodeToByteArray().copyInto(btrfs, destinationOffset = 65_600)
        assertEquals(SuperblockSignature.ConfirmedBtrfs, SuperblockHeaderParser.inspect(btrfs))

        val xfs = ByteArray(SuperblockHeaderParser.REQUIRED_BYTES)
        "XFSB".encodeToByteArray().copyInto(xfs, destinationOffset = 0)
        assertEquals(SuperblockSignature.ConfirmedXfs, SuperblockHeaderParser.inspect(xfs))

        val f2fs = ByteArray(SuperblockHeaderParser.REQUIRED_BYTES)
        byteArrayOf(0x10, 0x20, 0xF5.toByte(), 0xF2.toByte()).copyInto(f2fs, destinationOffset = 1024)
        assertEquals(SuperblockSignature.ConfirmedF2fs, SuperblockHeaderParser.inspect(f2fs))

        val lvm2 = ByteArray(SuperblockHeaderParser.REQUIRED_BYTES)
        "LVM2 001".encodeToByteArray().copyInto(lvm2, destinationOffset = 536)
        assertEquals(SuperblockSignature.ConfirmedLvm2, SuperblockHeaderParser.inspect(lvm2))

        val bitlocker = ByteArray(SuperblockHeaderParser.REQUIRED_BYTES)
        "-FVE-FS-".encodeToByteArray().copyInto(bitlocker, destinationOffset = 3)
        assertEquals(SuperblockSignature.ConfirmedBitLocker, SuperblockHeaderParser.inspect(bitlocker))

        val ntfs = ByteArray(SuperblockHeaderParser.REQUIRED_BYTES)
        "NTFS    ".encodeToByteArray().copyInto(ntfs, destinationOffset = 3)
        assertEquals(SuperblockSignature.ConfirmedNtfs, SuperblockHeaderParser.inspect(ntfs))
    }

    @Test
    fun classifiesExternalNtfsAsReadWriteCandidateAndIgnoresInternalNtfs() {
        val extDisk = DiskMetadataSnapshot(
            deviceIdentifier = "disk6",
            deviceNode = "/dev/disk6",
            parentWholeDisk = "disk6",
            mediaName = "WD Passport NTFS",
            volumeName = "WIN_DATA",
            diskUuid = "USB-NTFS-1",
            volumeUuid = "VOL-NTFS-1",
            contentType = "Windows_NTFS",
            filesystemType = "ntfs",
            mountPoint = "/Volumes/WIN_DATA",
            sizeBytes = 1_000_000_000_000L,
            isInternal = false,
            isRemovable = true,
            isEjectable = true,
            busProtocol = "USB",
        )
        val internalNtfs = extDisk.copy(
            deviceIdentifier = "disk0s8",
            deviceNode = "/dev/disk0s8",
            isInternal = true,
            isRemovable = false,
            isEjectable = false,
            busProtocol = "Apple Fabric",
        )

        val classifiedExt = classifyPartition(extDisk, extDisk, SuperblockSignature.PermissionDenied)
        val classifiedInt = classifyPartition(internalNtfs, internalNtfs, SuperblockSignature.PermissionDenied)

        assertTrue(classifiedExt.isExt4Candidate)
        assertEquals(Ext4CandidateStatus.CONFIRMED_NTFS, classifiedExt.status)
        assertEquals("ntfs", classifiedExt.filesystemType)
        assertFalse(classifiedInt.isExt4Candidate)
        assertEquals(Ext4CandidateStatus.NON_LINUX, classifiedInt.status)
    }

    @Test
    fun detectsExternalUnmountedMicrosoftBasicDataAsPotentialBitLockerOrVeraCrypt() {
        val disk = DiskMetadataSnapshot(
            deviceIdentifier = "disk5",
            deviceNode = "/dev/disk5",
            parentWholeDisk = "disk5",
            mediaName = "External USB SSD",
            volumeName = null,
            diskUuid = "USB-BITLK-1",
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
        val unmountedBitlocker = disk.copy(
            deviceIdentifier = "disk5s1",
            deviceNode = "/dev/disk5s1",
            contentType = "Microsoft Basic Data",
            filesystemType = null,
            mountPoint = null,
        )
        val mountedExfat = disk.copy(
            deviceIdentifier = "disk5s2",
            deviceNode = "/dev/disk5s2",
            contentType = "Microsoft Basic Data",
            filesystemType = "exfat",
            mountPoint = "/Volumes/SHARED",
        )

        val classifiedUnmounted = classifyPartition(disk, unmountedBitlocker, SuperblockSignature.PermissionDenied)
        val classifiedMounted = classifyPartition(disk, mountedExfat, SuperblockSignature.PermissionDenied)

        assertTrue(classifiedUnmounted.isExt4Candidate)
        assertEquals(Ext4CandidateStatus.UNRECOGNIZED_EXTERNAL, classifiedUnmounted.status)
        assertFalse(classifiedMounted.isExt4Candidate)
        assertEquals(Ext4CandidateStatus.NON_LINUX, classifiedMounted.status)
    }

    @Test
    fun detectsLuksHeaderMagic() {
        val bytes = ByteArray(SuperblockHeaderParser.REQUIRED_BYTES)
        bytes[0] = 'L'.code.toByte()
        bytes[1] = 'U'.code.toByte()
        bytes[2] = 'K'.code.toByte()
        bytes[3] = 'S'.code.toByte()
        bytes[4] = 0xBA.toByte()
        bytes[5] = 0xBE.toByte()
        assertEquals(SuperblockSignature.ConfirmedLuks, SuperblockHeaderParser.inspect(bytes))
    }

    @Test
    fun classifiesUsbLinuxGptPartitionEvenWithoutPrivilegedProbe() {
        val disk = DiskMetadataSnapshot(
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
            rawDeviceNode = "/dev/rdisk4s1",
            contentType = "Linux Filesystem",
        )

        val classified = classifyPartition(disk, partition, SuperblockSignature.PermissionDenied)

        assertTrue(classified.isExt4Candidate)
        assertEquals(Ext4CandidateStatus.LINUX_PARTITION, classified.status)
        assertEquals(DetectionMethod.DISKUTIL_LINUX_GPT, classified.detectionMethod)
        assertEquals(DiskConnectionType.USB, classified.connectionType)
        assertEquals("/dev/rdisk4s1", classified.rawDeviceNode)
        assertEquals(PartitionClassificationReason.GPT_LINUX_FILESYSTEM, classified.classificationReason)
    }

    @Test
    fun ignoresInternalApfsPartition() {
        val disk = DiskMetadataSnapshot(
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

        val classified = classifyPartition(disk, disk, SuperblockSignature.NoMatch)

        assertFalse(classified.isExt4Candidate)
        assertEquals(Ext4CandidateStatus.NON_LINUX, classified.status)
    }

    @Test
    fun detectsInternalAsahiDualBootPartitionsWithoutAppleFalsePositives() {
        val internalDisk = DiskMetadataSnapshot(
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
            internalDisk.copy(deviceIdentifier = "disk0s4", deviceNode = "/dev/disk0s4", rawDeviceNode = "/dev/rdisk0s4", contentType = "Linux Filesystem", diskUuid = "ASAHI-BOOT-UUID"),
            internalDisk.copy(deviceIdentifier = "disk0s5", deviceNode = "/dev/disk0s5", rawDeviceNode = "/dev/rdisk0s5", contentType = "B921B045-1DF0-41C3-AF44-4C6F280D3FAE", diskUuid = "ASAHI-ROOT-UUID"),
            internalDisk.copy(deviceIdentifier = "disk0s6", deviceNode = "/dev/disk0s6", rawDeviceNode = "/dev/rdisk0s6", contentType = "933AC7E1-2EB4-4F13-B844-0E14E2AEF915", diskUuid = "ASAHI-HOME-UUID"),
            internalDisk.copy(deviceIdentifier = "disk0s7", deviceNode = "/dev/disk0s7", rawDeviceNode = "/dev/rdisk0s7", contentType = "Apple_APFS_Recovery"),
        )

        val classified = partitions.map { part ->
            classifyPartition(internalDisk, part, SuperblockSignature.PermissionDenied)
        }

        val candidates = classified.filter { it.isExt4Candidate }
        assertEquals(listOf("disk0s4", "disk0s5", "disk0s6"), candidates.map { it.deviceIdentifier })
        assertTrue(candidates.all { it.isInternal && it.connectionType == DiskConnectionType.INTERNAL })
        assertTrue(candidates.all { it.detectionMethod == DetectionMethod.DISKUTIL_LINUX_GPT })
        assertEquals("/dev/rdisk0s5", candidates[1].rawDeviceNode)
        assertEquals(PartitionClassificationReason.GPT_LINUX_ROOT_ARM64, candidates[1].classificationReason)
        assertEquals(PartitionClassificationReason.GPT_LINUX_HOME, candidates[2].classificationReason)
    }
}
