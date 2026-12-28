package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.DiskScanNoteKey
import io.github.andres04.ext4silicon.domain.model.DiskScanReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class NativeDiskScanner : DiskScanner {

    override suspend fun scanPhysicalDisks(): Result<DiskScanReport> = withContext(Dispatchers.IO) {
        try {
            val listPlist = NativeProcess.run("/usr/sbin/diskutil", listOf("list", "-plist", "physical"), timeoutSeconds = 15)
            if (listPlist.exitCode != 0) {
                return@withContext Result.failure(
                    IllegalStateException("diskutil list failed (code ${listPlist.exitCode}): ${listPlist.stderr.trim()}"),
                )
            }

            val listJson = convertPlistToJson(listPlist.stdoutBytes)
            val physicalDisks = DiskutilJsonParser.parsePhysicalDiskList(listJson)

            val allPartitions = mutableListOf<DiskPartition>()
            var sawPermissionDeniedOnCandidate = false

            for (diskEntry in physicalDisks) {
                currentCoroutineContext().ensureActive()
                val diskInfo = queryDiskInfo(diskEntry.deviceIdentifier) ?: continue

                if (diskEntry.partitionIdentifiers.isEmpty()) {
                    val classified = DiskutilJsonParser.classifyPartition(diskInfo, diskInfo, SuperblockProbeResult.PermissionDenied)
                    if (classified.isExt4Candidate) sawPermissionDeniedOnCandidate = true
                    allPartitions.add(classified)
                } else {
                    for (partId in diskEntry.partitionIdentifiers) {
                        currentCoroutineContext().ensureActive()
                        val partInfo = queryDiskInfo(partId) ?: continue
                        val probe = if (shouldProbe(partInfo)) SuperblockProbeResult.PermissionDenied else SuperblockProbeResult.NoMatch
                        val classified = DiskutilJsonParser.classifyPartition(diskInfo, partInfo, probe)
                        if (classified.isExt4Candidate && probe is SuperblockProbeResult.PermissionDenied) {
                            sawPermissionDeniedOnCandidate = true
                        }
                        allPartitions.add(classified)
                    }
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

            Result.success(
                DiskScanReport(
                    totalPhysicalDisks = physicalDisks.size,
                    totalScannedPartitions = allPartitions.size,
                    allPartitions = allPartitions,
                    ext4Candidates = candidates,
                    notes = emptyList(),
                    noteKeys = noteKeys,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun shouldProbe(info: DiskInfoMetadata): Boolean {
        val contentUpper = info.contentType.orEmpty().uppercase()
        val fsLower = info.filesystemType.orEmpty().lowercase()
        val isKnownNonLinux = contentUpper.contains("APPLE") ||
            contentUpper.contains("APFS") ||
            contentUpper.contains("EFI") ||
            contentUpper.contains("HFS") ||
            contentUpper.contains("DOS_") ||
            contentUpper.contains("MICROSOFT") ||
            contentUpper.contains("SWAP") ||
            fsLower in setOf("apfs", "hfs", "hfs+", "msdos", "exfat", "ntfs", "cd9660")
        return !isKnownNonLinux && info.mountPoint == null
    }

    private fun queryDiskInfo(deviceIdentifier: String): DiskInfoMetadata? {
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
