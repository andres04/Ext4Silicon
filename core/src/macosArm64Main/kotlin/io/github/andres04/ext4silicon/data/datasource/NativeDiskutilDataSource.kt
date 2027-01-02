@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.DiskMetadataSnapshot
import kotlinx.cinterop.toKString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import platform.posix.getenv

/**
 * Atomic macOS adapter wrapping `diskutil` + `plutil` without any domain classification rules.
 */
class NativeDiskutilDataSource : DiskDiscoveryDataSource {

    override suspend fun listPhysicalDisks(): Result<List<RawPhysicalDisk>> = withContext(Dispatchers.IO) {
        try {
            // Internal QA hook (invisible in normal production UI): include hdiutil virtual disk images
            val includeVirtual = getenv("EXT4SILICON_INCLUDE_VIRTUAL_DISKS")?.toKString() == "1"
            val listArgs = if (includeVirtual) listOf("list", "-plist") else listOf("list", "-plist", "physical")
            val listPlist = NativeProcess.run("/usr/sbin/diskutil", listArgs, timeoutSeconds = 15)
            if (listPlist.exitCode != 0) {
                return@withContext Result.failure(
                    IllegalStateException("diskutil list failed (code ${listPlist.exitCode}): ${listPlist.stderr.trim()}"),
                )
            }

            val listJson = convertPlistToJson(listPlist.stdoutBytes)
            val entries = DiskutilJsonParser.parsePhysicalDiskList(listJson).filterNot { entry ->
                includeVirtual && entry.contentType.orEmpty().contains("APFS", ignoreCase = true)
            }

            val disks = mutableListOf<RawPhysicalDisk>()
            for (diskEntry in entries) {
                currentCoroutineContext().ensureActive()
                val diskInfo = queryDiskInfo(diskEntry.deviceIdentifier) ?: continue
                val partitions = diskEntry.partitionIdentifiers.mapNotNull { partId ->
                    currentCoroutineContext().ensureActive()
                    queryDiskInfo(partId)
                }
                disks.add(RawPhysicalDisk(diskInfo = diskInfo, partitions = partitions))
            }
            Result.success(disks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun queryDiskInfo(deviceIdentifier: String): DiskMetadataSnapshot? {
        val res = NativeProcess.run("/usr/sbin/diskutil", listOf("info", "-plist", deviceIdentifier), timeoutSeconds = 10)
        if (res.exitCode != 0 || res.stdoutBytes.isEmpty()) return null
        return runCatching {
            DiskutilJsonParser.parseDiskInfo(convertPlistToJson(res.stdoutBytes))
        }.getOrNull()
    }

    private fun convertPlistToJson(plistBytes: ByteArray): String {
        val res = NativeProcess.run(
            executable = "/usr/bin/plutil",
            arguments = listOf("-convert", "json", "-o", "-", "-"),
            stdinBytes = plistBytes,
            timeoutSeconds = 10,
        )
        if (res.exitCode != 0) {
            throw IllegalStateException("plutil failed: ${res.stderr.trim()}")
        }
        return res.stdout
    }
}
