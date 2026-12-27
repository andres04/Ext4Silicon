package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.QemuInstallStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

class MacQemuManager : QemuManager {

    override suspend fun getStatus(): QemuInstallStatus = withContext(Dispatchers.IO) {
        val binary = findQemuBinary()
        if (binary != null) {
            val version = readQemuVersion(binary)
            QemuInstallStatus.Ready(
                binaryPath = binary.absolutePath,
                version = version,
            )
        } else {
            QemuInstallStatus.NotInstalled(
                homebrewAvailable = findBrewBinary() != null,
            )
        }
    }

    override suspend fun installQemu(
        onProgress: suspend (QemuInstallStatus) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val existing = findQemuBinary()
        if (existing != null) {
            onProgress(
                QemuInstallStatus.Ready(
                    binaryPath = existing.absolutePath,
                    version = readQemuVersion(existing),
                ),
            )
            return@withContext
        }

        val brew = findBrewBinary()
        if (brew == null) {
            onProgress(
                QemuInstallStatus.Failed(
                    "No se encontró Homebrew en /opt/homebrew/bin/brew ni en /usr/local/bin/brew. " +
                        "Instala Homebrew (https://brew.sh) o instala qemu-system-aarch64 manualmente.",
                ),
            )
            return@withContext
        }

        onProgress(QemuInstallStatus.Installing("Ejecutando '${brew.name} install qemu' (descargando paquetes precompilados para Apple Silicon)..."))

        val pb = ProcessBuilder(brew.absolutePath, "install", "qemu")
            .redirectErrorStream(true)
        pb.environment()["HOMEBREW_NO_AUTO_UPDATE"] = "1"
        pb.environment()["HOMEBREW_NO_ENV_HINTS"] = "1"

        val process = pb.start()
        val lastLines = ArrayDeque<String>()

        try {
            BufferedReader(InputStreamReader(process.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    val clean = line.trim()
                    if (clean.isEmpty()) continue
                    if (lastLines.size >= 10) lastLines.removeFirst()
                    lastLines.addLast(clean)

                    if (clean.startsWith("==>") ||
                        clean.startsWith("Downloading") ||
                        clean.startsWith("Pouring") ||
                        clean.startsWith("Fetching") ||
                        clean.contains("qemu", ignoreCase = true)
                    ) {
                        onProgress(QemuInstallStatus.Installing(clean.take(120)))
                    }
                }
            }

            val finished = process.waitFor(15, TimeUnit.MINUTES)
            if (!finished) {
                process.destroyForcibly()
                onProgress(QemuInstallStatus.Failed("La instalación de QEMU superó el tiempo límite."))
                return@withContext
            }

            if (process.exitValue() != 0) {
                val tail = lastLines.joinToString(" | ").ifBlank { "código ${process.exitValue()}" }
                onProgress(QemuInstallStatus.Failed("brew install qemu falló: $tail"))
                return@withContext
            }

            val installed = findQemuBinary()
            if (installed == null) {
                onProgress(
                    QemuInstallStatus.Failed(
                        "brew install qemu terminó, pero no se encontró qemu-system-aarch64 en el PATH.",
                    ),
                )
                return@withContext
            }

            onProgress(
                QemuInstallStatus.Ready(
                    binaryPath = installed.absolutePath,
                    version = readQemuVersion(installed),
                ),
            )
        } catch (e: CancellationException) {
            process.destroyForcibly()
            throw e
        }
    }

    private fun readQemuVersion(binary: File): String {
        return runCatching {
            val proc = ProcessBuilder(binary.absolutePath, "--version")
                .redirectErrorStream(true)
                .start()
            val firstLine = proc.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readLine() }.orEmpty()
            proc.waitFor(5, TimeUnit.SECONDS)
            firstLine.trim().ifBlank { "QEMU aarch64" }
        }.getOrDefault("QEMU aarch64")
    }

    companion object {
        fun findQemuBinary(): File? {
            val userHome = System.getProperty("user.home")
            val candidates = buildList {
                System.getProperty("ext4silicon.qemu.path")?.takeIf { it.isNotBlank() }?.let { add(File(it)) }
                add(File(userHome, ".ext4silicon/qemu/bin/qemu-system-aarch64"))
                add(File("/opt/homebrew/bin/qemu-system-aarch64"))
                add(File("/usr/local/bin/qemu-system-aarch64"))
                System.getenv("PATH").orEmpty().split(File.pathSeparator).forEach { dir ->
                    if (dir.isNotBlank()) add(File(dir, "qemu-system-aarch64"))
                }
            }
            return candidates.firstOrNull { it.exists() && it.canExecute() }
        }

        fun findBrewBinary(): File? {
            val candidates = listOf(
                File("/opt/homebrew/bin/brew"),
                File("/usr/local/bin/brew"),
            )
            return candidates.firstOrNull { it.exists() && it.canExecute() }
        }
    }
}
