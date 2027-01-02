package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.DiskMetadataSnapshot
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

/**
 * Pure macOS `diskutil` JSON DTO parser (no business classification rules).
 */
object DiskutilJsonParser {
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

    fun parseDiskInfo(jsonText: String): DiskMetadataSnapshot {
        val obj = json.parseToJsonElement(jsonText).jsonObject
        val id = obj.stringOrNull("DeviceIdentifier")
            ?: throw IllegalStateException("diskutil info did not include DeviceIdentifier")
        val node = obj.stringOrNull("DeviceNode") ?: "/dev/$id"
        val size = obj.longOrNull("TotalSize")
            ?: obj.longOrNull("Size")
            ?: obj.longOrNull("DiskSize")
            ?: 0L

        val rawNode = node.replace("/dev/disk", "/dev/rdisk")
        return DiskMetadataSnapshot(
            deviceIdentifier = id,
            deviceNode = node,
            rawDeviceNode = rawNode,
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

    private fun JsonObject.stringOrNull(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.longOrNull(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull
    private fun JsonObject.booleanOrNull(key: String): Boolean? = this[key]?.jsonPrimitive?.booleanOrNull
}
