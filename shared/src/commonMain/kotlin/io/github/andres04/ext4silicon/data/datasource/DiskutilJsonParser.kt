package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.DetectionMethod
import io.github.andres04.ext4silicon.domain.model.DiskConnectionType
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.Ext4CandidateStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class RawDiskEntry(
    val deviceIdentifier: String,
    val sizeBytes: Long,
    val contentType: String?,
    val partitionIdentifiers: List<String>,
)

data class DiskInfoMetadata(
    val deviceIdentifier: String,
    val deviceNode: String,
    val parentWholeDisk: String?,
    val mediaName: String?,
    val volumeName: String?,
    val diskUuid: String?,
    val volumeUuid: String?,
    val contentType: String?,
    val filesystemType: String?,
    val mountPoint: String?,
    val sizeBytes: Long,
    val isInternal: Boolean,
    val isRemovable: Boolean,
    val isEjectable: Boolean,
    val busProtocol: String?,
)

sealed interface SuperblockProbeResult {
    data object ConfirmedExt4 : SuperblockProbeResult
    data object ConfirmedLuks : SuperblockProbeResult
    data object NoMatch : SuperblockProbeResult
    data object PermissionDenied : SuperblockProbeResult
    data class Unavailable(val reason: String) : SuperblockProbeResult
}

object SuperblockHeaderProbe {
    private const val LUKS_MAGIC_OFFSET = 0
    private val LUKS_MAGIC = byteArrayOf(0x4C, 0x55, 0x4B, 0x53, 0xBA.toByte(), 0xBE.toByte())
    private const val EXT4_SUPERBLOCK_MAGIC_OFFSET = 1024 + 0x38 // 1080 (0x438)
    private const val EXT4_MAGIC_LOW: Byte = 0x53
    private const val EXT4_MAGIC_HIGH: Byte = 0xEF.toByte()

    const val REQUIRED_BYTES = 2048

    fun inspect(headerBytes: ByteArray): SuperblockProbeResult {
        if (headerBytes.size >= LUKS_MAGIC.size) {
            var luksMatches = true
            for (i in LUKS_MAGIC.indices) {
                if (headerBytes[LUKS_MAGIC_OFFSET + i] != LUKS_MAGIC[i]) {
                    luksMatches = false
                    break
                }
            }
            if (luksMatches) return SuperblockProbeResult.ConfirmedLuks
        }

        if (headerBytes.size > EXT4_SUPERBLOCK_MAGIC_OFFSET + 1) {
            val low = headerBytes[EXT4_SUPERBLOCK_MAGIC_OFFSET]
            val high = headerBytes[EXT4_SUPERBLOCK_MAGIC_OFFSET + 1]
            if (low == EXT4_MAGIC_LOW && high == EXT4_MAGIC_HIGH) {
                return SuperblockProbeResult.ConfirmedExt4
            }
        }

        return SuperblockProbeResult.NoMatch
    }
}

object DiskutilJsonParser {
    private const val GPT_LINUX_FILESYSTEM_GUID = "0FC63DAF-8483-4772-8E79-3D69D8477DE4"
    private const val GPT_LINUX_LUKS_GUID = "CA7D7CCB-63ED-4C53-861C-1742536059CC"
    private const val GPT_LINUX_LVM_GUID = "E6D6D379-F507-44C2-A23C-238F2A3DF928"
    private val GPT_LINUX_SPECIFIC_GUIDS = mapOf(
        "B921B045-1DF0-41C3-AF44-4C6F280D3FAE" to "Linux ARM64 Root (/)",
        "4F68BCE3-E8CD-4DB1-96E7-FBCAF984B709" to "Linux x86-64 Root (/)",
        "933AC7E1-2EB4-4F13-B844-0E14E2AEF915" to "Linux /home",
        "4D21B016-B534-45C2-A9FB-5C16E091FD2D" to "Linux /var",
        "BC13C2FF-59E6-4262-A352-B275FD6F7172" to "Linux /boot (XBOOTLDR)",
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun parsePhysicalDiskList(jsonText: String): List<RawDiskEntry> {
        val root = json.parseToJsonElement(jsonText).jsonObject
        val allDisks = root["AllDisksAndPartitions"] as? JsonArray ?: return emptyList()

        return allDisks.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.stringOrNull("DeviceIdentifier") ?: return@mapNotNull null
            val size = obj.longOrNull("Size") ?: 0L
            val content = obj.stringOrNull("Content")
            val partitions = (obj["Partitions"] as? JsonArray)
                ?.mapNotNull { part ->
                    (part as? JsonObject)?.stringOrNull("DeviceIdentifier")
                }
                .orEmpty()

            RawDiskEntry(
                deviceIdentifier = id,
                sizeBytes = size,
                contentType = content,
                partitionIdentifiers = partitions,
            )
        }
    }

    fun parseDiskInfo(jsonText: String): DiskInfoMetadata {
        val obj = json.parseToJsonElement(jsonText).jsonObject
        val id = obj.stringOrNull("DeviceIdentifier")
            ?: throw IllegalStateException("diskutil info no incluyó DeviceIdentifier")
        val node = obj.stringOrNull("DeviceNode") ?: "/dev/$id"
        val size = obj.longOrNull("TotalSize")
            ?: obj.longOrNull("Size")
            ?: obj.longOrNull("DiskSize")
            ?: 0L

        return DiskInfoMetadata(
            deviceIdentifier = id,
            deviceNode = node,
            parentWholeDisk = obj.stringOrNull("ParentWholeDisk"),
            mediaName = obj.stringOrNull("MediaName") ?: obj.stringOrNull("IORegistryEntryName"),
            volumeName = obj.stringOrNull("VolumeName")?.takeIf { it.isNotBlank() },
            diskUuid = obj.stringOrNull("DiskUUID")?.takeIf { it.isNotBlank() },
            volumeUuid = obj.stringOrNull("VolumeUUID")?.takeIf { it.isNotBlank() },
            contentType = obj.stringOrNull("Content")?.takeIf { it.isNotBlank() },
            filesystemType = obj.stringOrNull("FilesystemType")?.takeIf { it.isNotBlank() }
                ?: obj.stringOrNull("FilesystemName")?.takeIf { it.isNotBlank() },
            mountPoint = obj.stringOrNull("MountPoint")?.takeIf { it.isNotBlank() },
            sizeBytes = size,
            isInternal = obj.booleanOrNull("Internal") ?: false,
            isRemovable = obj.booleanOrNull("Removable") ?: obj.booleanOrNull("RemovableMedia") ?: false,
            isEjectable = obj.booleanOrNull("Ejectable") ?: false,
            busProtocol = obj.stringOrNull("BusProtocol")?.takeIf { it.isNotBlank() },
        )
    }

    fun classifyPartition(
        diskInfo: DiskInfoMetadata,
        partitionInfo: DiskInfoMetadata,
        probeResult: SuperblockProbeResult,
    ): DiskPartition {
        val connection = resolveConnectionType(diskInfo.busProtocol ?: partitionInfo.busProtocol, partitionInfo.isInternal)
        val content = partitionInfo.contentType.orEmpty()
        val contentUpper = content.uppercase()
        val fs = partitionInfo.filesystemType.orEmpty().lowercase()

        val (status, method, reason) = when (probeResult) {
            is SuperblockProbeResult.ConfirmedExt4 -> Triple(
                Ext4CandidateStatus.CONFIRMED_EXT4,
                DetectionMethod.SUPERBLOCK_EXT4,
                "Firma ext4 (0xEF53) verificada en el superbloque.",
            )
            is SuperblockProbeResult.ConfirmedLuks -> Triple(
                Ext4CandidateStatus.POSSIBLE_LUKS,
                DetectionMethod.SUPERBLOCK_LUKS,
                "Cabecera LUKS verificada en el inicio de la partición.",
            )
            else -> classifyFromMetadata(
                content = content,
                contentUpper = contentUpper,
                fs = fs,
                isInternal = partitionInfo.isInternal,
                mountPoint = partitionInfo.mountPoint,
                probeResult = probeResult,
            )
        }

        val rawNode = partitionInfo.deviceNode.replace("/dev/disk", "/dev/rdisk")
        return DiskPartition(
            deviceIdentifier = partitionInfo.deviceIdentifier,
            deviceNode = partitionInfo.deviceNode,
            rawDeviceNode = rawNode,
            parentDiskIdentifier = diskInfo.deviceIdentifier,
            diskName = diskInfo.mediaName ?: partitionInfo.mediaName ?: diskInfo.deviceIdentifier,
            diskUuid = partitionInfo.diskUuid ?: diskInfo.diskUuid,
            volumeUuid = partitionInfo.volumeUuid,
            volumeName = partitionInfo.volumeName,
            contentType = partitionInfo.contentType,
            filesystemType = partitionInfo.filesystemType,
            mountPoint = partitionInfo.mountPoint,
            sizeBytes = partitionInfo.sizeBytes,
            isInternal = partitionInfo.isInternal,
            isRemovable = partitionInfo.isRemovable || diskInfo.isRemovable,
            isEjectable = partitionInfo.isEjectable || diskInfo.isEjectable,
            connectionType = connection,
            status = status,
            detectionMethod = method,
            statusReason = reason,
        )
    }

    private fun classifyFromMetadata(
        content: String,
        contentUpper: String,
        fs: String,
        isInternal: Boolean,
        mountPoint: String?,
        probeResult: SuperblockProbeResult,
    ): Triple<Ext4CandidateStatus, DetectionMethod, String> {
        val rawNote = if (probeResult is SuperblockProbeResult.PermissionDenied) {
            " (Lectura cruda requiere privilegios de root en macOS.)"
        } else {
            ""
        }

        if (fs == "ext4" || fs == "ext3" || fs == "ext2") {
            return Triple(
                Ext4CandidateStatus.CONFIRMED_EXT4,
                DetectionMethod.DISKUTIL_FS_HINT,
                "diskutil reporta sistema de archivos $fs.$rawNote",
            )
        }

        if (contentUpper == GPT_LINUX_LUKS_GUID) {
            return Triple(
                Ext4CandidateStatus.POSSIBLE_LUKS,
                DetectionMethod.DISKUTIL_LINUX_GPT,
                "GUID GPT de contenedor LUKS detectado.$rawNote",
            )
        }

        val specificLinuxLabel = GPT_LINUX_SPECIFIC_GUIDS[contentUpper]
        if (specificLinuxLabel != null) {
            return Triple(
                Ext4CandidateStatus.LINUX_PARTITION,
                DetectionMethod.DISKUTIL_LINUX_GPT,
                "Partición GPT '$specificLinuxLabel' detectada (posible ext4 o LUKS).$rawNote",
            )
        }

        if (contentUpper == GPT_LINUX_FILESYSTEM_GUID ||
            contentUpper == "LINUX FILESYSTEM" ||
            contentUpper == "LINUX_FILESYSTEM" ||
            contentUpper == "LINUX_FILESYSTEM_DATA" ||
            contentUpper == "LINUX NATIVE"
        ) {
            return Triple(
                Ext4CandidateStatus.LINUX_PARTITION,
                DetectionMethod.DISKUTIL_LINUX_GPT,
                "Partición GPT 'Linux Filesystem' detectada (posible ext4 o LUKS).$rawNote",
            )
        }

        if (contentUpper == GPT_LINUX_LVM_GUID) {
            return Triple(
                Ext4CandidateStatus.LINUX_PARTITION,
                DetectionMethod.DISKUTIL_LINUX_GPT,
                "Partición GPT de tipo Linux LVM.$rawNote",
            )
        }

        if (contentUpper == "LINUX" || contentUpper == "0X83") {
            return Triple(
                Ext4CandidateStatus.LINUX_PARTITION,
                DetectionMethod.DISKUTIL_LINUX_MBR,
                "Partición MBR de tipo Linux (0x83).$rawNote",
            )
        }

        val isKnownMacOrWin = contentUpper.contains("APPLE") ||
            contentUpper.contains("APFS") ||
            contentUpper.contains("EFI") ||
            contentUpper.contains("HFS") ||
            contentUpper.contains("NTFS") ||
            contentUpper.contains("EXFAT") ||
            contentUpper.contains("DOS_") ||
            contentUpper.contains("MICROSOFT") ||
            contentUpper.contains("WINDOWS") ||
            contentUpper.contains("LINUX_SWAP") ||
            contentUpper.contains("SWAP") ||
            fs in setOf("apfs", "hfs", "hfs+", "msdos", "exfat", "ntfs", "cd9660")

        if (!isInternal && mountPoint == null && !isKnownMacOrWin && contentUpper != "GUID_PARTITION_SCHEME") {
            val detail = if (content.isBlank()) "sin etiqueta de tipo" else "tipo '$content'"
            return Triple(
                Ext4CandidateStatus.UNRECOGNIZED_EXTERNAL,
                DetectionMethod.EXTERNAL_UNRECOGNIZED,
                "Unidad externa sin montar ($detail); podría contener ext4 o LUKS sin cabecera GPT estándar.$rawNote",
            )
        }

        return Triple(
            Ext4CandidateStatus.NON_LINUX,
            DetectionMethod.OTHER,
            if (fs.isNotBlank()) "Sistema $fs" else content.ifBlank { "No Linux" },
        )
    }

    private fun resolveConnectionType(busProtocol: String?, isInternal: Boolean): DiskConnectionType {
        val normalized = busProtocol.orEmpty().lowercase()
        return when {
            normalized.contains("usb") -> DiskConnectionType.USB
            normalized.contains("thunderbolt") -> DiskConnectionType.THUNDERBOLT
            normalized.contains("nvme") -> DiskConnectionType.NVME
            normalized.contains("sata") || normalized.contains("ahci") -> DiskConnectionType.SATA
            isInternal -> DiskConnectionType.INTERNAL
            else -> DiskConnectionType.UNKNOWN
        }
    }

    private fun JsonObject.stringOrNull(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.longOrNull(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull
    private fun JsonObject.booleanOrNull(key: String): Boolean? = this[key]?.jsonPrimitive?.booleanOrNull
}
