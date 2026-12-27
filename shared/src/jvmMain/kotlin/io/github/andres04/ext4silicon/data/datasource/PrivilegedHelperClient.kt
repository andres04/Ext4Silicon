package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.FullDiskAccessRequiredException
import io.github.andres04.ext4silicon.domain.model.PartitionEncryptionProbe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.SocketChannel
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

/**
 * Client for Ext4Silicon's macOS Privileged Helper Daemon (`io.github.andres04.ext4silicon.helper`)
 * and native macOS Touch ID / password authorization (`ext4silicon-auth`).
 *
 * Active ONLY when running from a packaged `/Applications/Ext4Silicon.app` bundle that ships
 * the compiled Swift helper binaries under `compose.application.resources.dir`.
 * Development runs (`./gradlew :desktopApp:run` / IDE) continue using the `sudo -S` flow.
 */
class PrivilegedHelperClient {

    @Serializable
    private data class HelperRequest(
        val action: String,
        val deviceNode: String? = null,
        val qemuBinary: String? = null,
        val kernelPath: String? = null,
        val initramfsPath: String? = null,
        val isoPath: String? = null,
        val ovlDir: String? = null,
        val readOnly: Boolean? = null,
        val ctrlSockPath: String? = null,
        val pidFilePath: String? = null,
        val logFilePath: String? = null,
        val pid: Long? = null,
    )

    @Serializable
    private data class HelperResponse(
        val ok: Boolean = false,
        val version: String? = null,
        val probe: String? = null,
        val pid: Long? = null,
        val code: String? = null,
        val error: String? = null,
    )

    data class LaunchQemuResult(
        val pid: Long? = null,
        val error: String? = null,
        val requiresFullDiskAccess: Boolean = false,
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    @Volatile
    private var lastNativeAuthTimestampMs: Long = 0L

    private fun bundledResourcesDir(): File? {
        val raw = System.getProperty("compose.application.resources.dir")?.takeIf { it.isNotBlank() } ?: return null
        return File(raw).takeIf { it.isDirectory }
    }

    private fun bundledHelperBinary(): File? {
        val dir = bundledResourcesDir() ?: return null
        return File(dir, "ext4silicon-helper").takeIf { it.isFile }
    }

    private fun bundledAuthBinary(): File? {
        val dir = bundledResourcesDir() ?: return null
        return File(dir, "ext4silicon-auth").takeIf { it.isFile }
    }

    private fun resolveExecutableAuthBinary(): File {
        val bundled = bundledAuthBinary()
            ?: throw IllegalStateException("Bundled ext4silicon-auth binary not found.")
        if (bundled.canExecute()) return bundled
        if (bundled.setExecutable(true, false) && bundled.canExecute()) return bundled

        // Fallback if .app bundle is read-only: stage executable copy in ~/.ext4silicon/bin/
        val home = System.getProperty("user.home").orEmpty().ifBlank { "." }
        val stagedDir = File(File(home, ".ext4silicon"), "bin").apply { mkdirs() }
        val staged = File(stagedDir, "ext4silicon-auth")
        if (!staged.exists() || staged.length() != bundled.length()) {
            bundled.copyTo(staged, overwrite = true)
        }
        staged.setExecutable(true, true)
        return staged
    }

    fun isPackagedAppMode(): Boolean =
        bundledHelperBinary() != null && bundledAuthBinary() != null

    fun isDaemonReachable(): Boolean {
        val response = runCatching { sendRequest(HelperRequest(action = "ping")) }.getOrNull()
        return response?.ok == true && response.version == EXPECTED_HELPER_VERSION
    }

    /**
     * Ensures the Privileged Helper LaunchDaemon is installed and running.
     * On first launch (or version upgrade), triggers macOS's native administrator authorization sheet
     * (Touch ID / system password) once to install `/Library/PrivilegedHelperTools/io.github.andres04.ext4silicon.helper`
     * and bootstrap its LaunchDaemon plist.
     */
    suspend fun ensureInstalledAndRunning(): Unit = withContext(Dispatchers.IO) {
        if (isDaemonReachable()) return@withContext

        val bundledHelper = bundledHelperBinary()
            ?: throw IllegalStateException("Bundled ext4silicon-helper binary not found in app resources.")

        val plistContent = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
                <key>Label</key>
                <string>$HELPER_LABEL</string>
                <key>ProgramArguments</key>
                <array>
                    <string>$INSTALLED_HELPER_PATH</string>
                </array>
                <key>RunAtLoad</key>
                <true/>
                <key>KeepAlive</key>
                <true/>
            </dict>
            </plist>
        """.trimIndent()

        val tempPlist = File.createTempFile("ext4silicon-helper-", ".plist")
        try {
            tempPlist.writeText(plistContent, StandardCharsets.UTF_8)
            val installShell = buildString {
                append("/bin/mkdir -p /Library/PrivilegedHelperTools /Library/LaunchDaemons")
                append(" && /bin/cp -f ")
                append(shellQuote(bundledHelper.absolutePath))
                append(" ")
                append(shellQuote(INSTALLED_HELPER_PATH))
                append(" && /usr/sbin/chown root:wheel ")
                append(shellQuote(INSTALLED_HELPER_PATH))
                append(" && /bin/chmod 755 ")
                append(shellQuote(INSTALLED_HELPER_PATH))
                append(" && /bin/cp -f ")
                append(shellQuote(tempPlist.absolutePath))
                append(" ")
                append(shellQuote(INSTALLED_PLIST_PATH))
                append(" && /usr/sbin/chown root:wheel ")
                append(shellQuote(INSTALLED_PLIST_PATH))
                append(" && /bin/chmod 644 ")
                append(shellQuote(INSTALLED_PLIST_PATH))
                append(" && (/bin/launchctl bootout system ")
                append(shellQuote(INSTALLED_PLIST_PATH))
                append(" >/dev/null 2>&1 || true)")
                append(" && (/usr/bin/killall -TERM io.github.andres04.ext4silicon.helper >/dev/null 2>&1 || true)")
                append(" && /bin/launchctl bootstrap system ")
                append(shellQuote(INSTALLED_PLIST_PATH))
            }

            val appleScript = "do shell script \"${escapeAppleScript(installShell)}\" with administrator privileges"
            val proc = ProcessBuilder("/usr/bin/osascript", "-e", appleScript)
                .redirectErrorStream(true)
                .start()
            val finished = proc.waitFor(120, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                throw IOException("Timed out waiting for macOS authorization to install privileged helper.")
            }
            val output = proc.inputStream.bufferedReader(StandardCharsets.UTF_8).readText().trim()
            if (proc.exitCode() != 0) {
                if (output.contains("User canceled", ignoreCase = true) || output.contains("(-128)")) {
                    throw CancellationException("User canceled macOS authorization.")
                }
                throw IOException("Failed to install privileged helper: $output")
            }

            // Wait for launchd to start the helper and bind the socket
            repeat(30) {
                if (isDaemonReachable()) {
                    // User just authenticated via native macOS admin sheet!
                    lastNativeAuthTimestampMs = System.currentTimeMillis()
                    return@withContext
                }
                delay(150.milliseconds)
            }
            throw IOException("Privileged helper was installed but did not respond on $HELPER_SOCKET_PATH.")
        } finally {
            tempPlist.delete()
        }
    }

    /**
     * Prompts the user with macOS's native Touch ID / system password sheet via LocalAuthentication
     * unless recently authorized within the grace window.
     */
    suspend fun authenticateNative(reason: String): Unit = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (now - lastNativeAuthTimestampMs < AUTH_CACHE_MILLIS) return@withContext

        val authBin = resolveExecutableAuthBinary()

        val proc = ProcessBuilder(authBin.absolutePath, reason)
            .redirectErrorStream(true)
            .start()
        val finished = proc.waitFor(120, TimeUnit.SECONDS)
        if (!finished) {
            proc.destroyForcibly()
            throw IOException("Timed out waiting for macOS Touch ID / password authentication.")
        }
        val output = proc.inputStream.bufferedReader(StandardCharsets.UTF_8).readText().trim()
        when (proc.exitCode()) {
            0 -> lastNativeAuthTimestampMs = System.currentTimeMillis()
            2 -> throw CancellationException("Authentication canceled by user.")
            else -> throw IOException(output.ifBlank { "macOS authentication failed." })
        }
    }

    suspend fun probePartition(rawDeviceNode: String): Result<PartitionEncryptionProbe> = withContext(Dispatchers.IO) {
        runCatching {
            val response = sendRequest(
                HelperRequest(
                    action = "probe",
                    deviceNode = rawDeviceNode,
                ),
            )
            if (!response.ok) {
                if (response.code == "FDA_REQUIRED") {
                    throw FullDiskAccessRequiredException(
                        deviceNode = rawDeviceNode,
                        rawDetails = response.error ?: "Operation not permitted in ext4silicon-helper",
                    )
                }
                throw IOException(response.error ?: "Privileged helper probe failed.")
            }
            when (response.probe) {
                "LUKS_ENCRYPTED" -> PartitionEncryptionProbe.LUKS_ENCRYPTED
                "PLAIN_EXT4" -> PartitionEncryptionProbe.PLAIN_EXT4
                else -> PartitionEncryptionProbe.UNKNOWN
            }
        }
    }

    suspend fun launchQemu(
        qemuBinary: String,
        kernelPath: String,
        initramfsPath: String,
        isoPath: String,
        ovlDir: String,
        deviceNode: String,
        readOnly: Boolean,
        ctrlSockPath: String,
        pidFilePath: String,
        logFilePath: String,
    ): LaunchQemuResult = withContext(Dispatchers.IO) {
        val response = runCatching {
            sendRequest(
                HelperRequest(
                    action = "launch_qemu",
                    qemuBinary = qemuBinary,
                    kernelPath = kernelPath,
                    initramfsPath = initramfsPath,
                    isoPath = isoPath,
                    ovlDir = ovlDir,
                    deviceNode = deviceNode,
                    readOnly = readOnly,
                    ctrlSockPath = ctrlSockPath,
                    pidFilePath = pidFilePath,
                    logFilePath = logFilePath,
                ),
            )
        }.getOrElse { error ->
            return@withContext LaunchQemuResult(
                error = error.message ?: "Failed to contact privileged helper.",
            )
        }

        if (response.ok && response.pid != null) {
            LaunchQemuResult(pid = response.pid)
        } else {
            LaunchQemuResult(
                error = response.error ?: "Privileged helper failed to start QEMU.",
                requiresFullDiskAccess = response.code == "FDA_REQUIRED" ||
                    response.error.orEmpty().contains("Operation not permitted", ignoreCase = true),
            )
        }
    }

    suspend fun cleanupOrphan(deviceNode: String): Unit = withContext(Dispatchers.IO) {
        runCatching {
            sendRequest(HelperRequest(action = "cleanup_orphan", deviceNode = deviceNode))
        }
    }

    suspend fun killQemu(pid: Long): Unit = withContext(Dispatchers.IO) {
        runCatching {
            sendRequest(HelperRequest(action = "kill_qemu", pid = pid))
        }
    }

    private fun sendRequest(request: HelperRequest): HelperResponse {
        val sockFile = File(HELPER_SOCKET_PATH)
        if (!sockFile.exists()) {
            throw IOException("Privileged helper socket not found at $HELPER_SOCKET_PATH")
        }
        val payload = (json.encodeToString(request) + "\n").toByteArray(StandardCharsets.UTF_8)
        SocketChannel.open(StandardProtocolFamily.UNIX).use { channel ->
            channel.connect(UnixDomainSocketAddress.of(sockFile.toPath()))
            val outBuf = ByteBuffer.wrap(payload)
            while (outBuf.hasRemaining()) {
                channel.write(outBuf)
            }

            val inBuf = ByteBuffer.allocate(8192)
            val responseBytes = StringBuilder()
            while (true) {
                inBuf.clear()
                val read = channel.read(inBuf)
                if (read <= 0) break
                inBuf.flip()
                val chunk = ByteArray(inBuf.remaining())
                inBuf.get(chunk)
                responseBytes.append(String(chunk, StandardCharsets.UTF_8))
                if (responseBytes.contains('\n')) break
            }
            val line = responseBytes.toString().lineSequence().firstOrNull()?.trim().orEmpty()
            if (line.isEmpty()) {
                throw IOException("Empty response from privileged helper.")
            }
            return json.decodeFromString(HelperResponse.serializer(), line)
        }
    }

    private fun Process.exitCode(): Int = exitValue()

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

    private fun escapeAppleScript(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    companion object {
        const val EXPECTED_HELPER_VERSION = "1.0.2"
        const val HELPER_LABEL = "io.github.andres04.ext4silicon.helper"
        const val INSTALLED_HELPER_PATH = "/Library/PrivilegedHelperTools/io.github.andres04.ext4silicon.helper"
        const val INSTALLED_PLIST_PATH = "/Library/LaunchDaemons/io.github.andres04.ext4silicon.helper.plist"
        const val HELPER_SOCKET_PATH = "/var/run/ext4silicon-helper.sock"
        private const val AUTH_CACHE_MILLIS = 3 * 60 * 1000L
    }
}
