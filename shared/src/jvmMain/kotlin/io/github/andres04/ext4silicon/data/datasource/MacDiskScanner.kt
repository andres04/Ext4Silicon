package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.DiskScanNoteKey
import io.github.andres04.ext4silicon.domain.model.DiskScanReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AccessDeniedException
import java.util.concurrent.TimeUnit

class MacDiskScanner : DiskScanner {

    override suspend fun scanPhysicalDisks(): Result<DiskScanReport> = withContext(Dispatchers.IO) {
        try {
            val osName = System.getProperty("os.name").orEmpty()
            if (!osName.contains("Mac", ignoreCase = true)) {
                return@withContext Result.failure(
                    UnsupportedOperationException("El escaneo de unidades con diskutil solo está disponible en macOS (actual: $osName)."),
                )
            }

            val listPlist = runCommand(listOf("/usr/sbin/diskutil", "list", "-plist", "physical"))
            if (listPlist.exitCode != 0) {
                return@withContext Result.failure(
                    IOException("diskutil list falló (código ${listPlist.exitCode}): ${listPlist.stderr.trim()}"),
                )
            }

            val listJson = convertPlistToJson(listPlist.stdout)
            val physicalDisks = DiskutilJsonParser.parsePhysicalDiskList(listJson)

            val allPartitions = mutableListOf<DiskPartition>()
            var sawPermissionDeniedOnCandidate = false

            for (diskEntry in physicalDisks) {
                currentCoroutineContext().ensureActive()
                val diskInfo = queryDiskInfo(diskEntry.deviceIdentifier) ?: continue

                if (diskEntry.partitionIdentifiers.isEmpty()) {
                    // Whole unpartitioned disk (e.g., raw ext4 or LUKS formatted directly on /dev/diskX)
                    val probeResult = tryProbeSuperblock(diskInfo.deviceNode)
                    val classified = DiskutilJsonParser.classifyPartition(diskInfo, diskInfo, probeResult)
                    if (classified.isExt4Candidate && probeResult is SuperblockProbeResult.PermissionDenied) {
                        sawPermissionDeniedOnCandidate = true
                    }
                    allPartitions.add(classified)
                } else {
                    for (partId in diskEntry.partitionIdentifiers) {
                        currentCoroutineContext().ensureActive()
                        val partInfo = queryDiskInfo(partId) ?: continue
                        val probeResult = shouldProbeSuperblock(partInfo)
                            .let { probe ->
                                if (probe) tryProbeSuperblock(partInfo.deviceNode) else SuperblockProbeResult.NoMatch
                            }
                        val classified = DiskutilJsonParser.classifyPartition(diskInfo, partInfo, probeResult)
                        if (classified.isExt4Candidate && probeResult is SuperblockProbeResult.PermissionDenied) {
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

    private fun shouldProbeSuperblock(info: DiskInfoMetadata): Boolean {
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

    private fun tryProbeSuperblock(deviceNode: String): SuperblockProbeResult {
        val rawNode = deviceNode.replace("/dev/disk", "/dev/rdisk")
        val target = File(rawNode)
        if (!target.exists()) {
            return SuperblockProbeResult.Unavailable("No existe $rawNode")
        }
        return try {
            FileInputStream(target).use { input ->
                val buffer = ByteArray(SuperblockHeaderProbe.REQUIRED_BYTES)
                var totalRead = 0
                while (totalRead < buffer.size) {
                    val read = input.read(buffer, totalRead, buffer.size - totalRead)
                    if (read <= 0) break
                    totalRead += read
                }
                val slice = if (totalRead == buffer.size) buffer else buffer.copyOf(totalRead)
                SuperblockHeaderProbe.inspect(slice)
            }
        } catch (_: AccessDeniedException) {
            SuperblockProbeResult.PermissionDenied
        } catch (_: SecurityException) {
            SuperblockProbeResult.PermissionDenied
        } catch (e: IOException) {
            val msg = e.message.orEmpty().lowercase()
            if (msg.contains("permission denied") || msg.contains("operation not permitted")) {
                SuperblockProbeResult.PermissionDenied
            } else {
                SuperblockProbeResult.Unavailable(e.message ?: "Error de lectura en $rawNode")
            }
        }
    }

    private fun queryDiskInfo(deviceIdentifier: String): DiskInfoMetadata? {
        val result = runCommand(listOf("/usr/sbin/diskutil", "info", "-plist", deviceIdentifier))
        if (result.exitCode != 0 || result.stdout.isBlank()) {
            return null
        }
        return runCatching {
            val json = convertPlistToJson(result.stdout)
            DiskutilJsonParser.parseDiskInfo(json)
        }.getOrNull()
    }

    private fun convertPlistToJson(plistXml: String): String {
        val result = runCommand(
            command = listOf("/usr/bin/plutil", "-convert", "json", "-o", "-", "-"),
            stdin = plistXml,
        )
        if (result.exitCode != 0) {
            throw IOException("plutil no pudo convertir la salida plist: ${result.stderr.trim()}")
        }
        return result.stdout
    }

    private fun runCommand(
        command: List<String>,
        stdin: String? = null,
        timeoutSeconds: Long = 15L,
    ): CommandOutput {
        val pb = ProcessBuilder(command)
        val process = pb.start()

        if (stdin != null) {
            process.outputStream.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
                writer.write(stdin)
                writer.flush()
            }
        } else {
            process.outputStream.close()
        }

        val stdoutBuilder = StringBuilder()
        val stderrBuilder = StringBuilder()

        val stdoutThread = Thread {
            process.inputStream.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                stdoutBuilder.append(reader.readText())
            }
        }.apply { start() }

        val stderrThread = Thread {
            process.errorStream.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                stderrBuilder.append(reader.readText())
            }
        }.apply { start() }

        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            stdoutThread.join(1000)
            stderrThread.join(1000)
            throw IOException("Tiempo de espera agotado al ejecutar: ${command.joinToString(" ")}")
        }

        stdoutThread.join(2000)
        stderrThread.join(2000)

        return CommandOutput(
            exitCode = process.exitValue(),
            stdout = stdoutBuilder.toString(),
            stderr = stderrBuilder.toString(),
        )
    }

    private data class CommandOutput(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
    )
}
