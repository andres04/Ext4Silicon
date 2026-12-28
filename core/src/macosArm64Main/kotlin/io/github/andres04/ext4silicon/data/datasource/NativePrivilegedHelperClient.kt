@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class, kotlin.io.encoding.ExperimentalEncodingApi::class)

package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.currentEpochMillis
import io.github.andres04.ext4silicon.domain.model.FullDiskAccessRequiredException
import io.github.andres04.ext4silicon.domain.model.PartitionEncryptionProbe
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.Foundation.NSBundle
import platform.Foundation.NSLock
import platform.posix.close
import platform.posix.errno
import platform.posix.read
import platform.posix.strerror
import platform.posix.write
import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.milliseconds

class NativePrivilegedHelperClient {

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
        val pkgCachePath: String? = null,
        val pkgCacheReadOnly: Boolean? = null,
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
        explicitNulls = false
    }

    private val authLock = NSLock()
    private var lastAuthEpochMs: Long = 0L

    private fun bundledResourcePath(name: String): String? {
        val resDir = NSBundle.mainBundle.resourcePath ?: return null
        val candidate = "$resDir/$name"
        return candidate.takeIf { NativeFs.exists(it) }
    }

    fun isInstalledAndHealthy(): Boolean {
        if (!NativeFs.exists(HELPER_SOCKET_PATH)) return false
        val expectedHelperPath = bundledResourcePath("ext4silicon-helper")
        if (expectedHelperPath != null) {
            val plistText = NativeFs.readText(INSTALLED_PLIST_PATH).orEmpty()
            if (!plistText.contains(expectedHelperPath)) return false
        }
        return runCatching {
            val resp = sendRequest(HelperRequest(action = "ping"))
            resp.ok && resp.version == EXPECTED_HELPER_VERSION
        }.getOrDefault(false)
    }

    fun isDaemonReachable(): Boolean {
        if (!NativeFs.exists(HELPER_SOCKET_PATH)) return false
        return runCatching { sendRequest(HelperRequest(action = "ping")).ok }.getOrDefault(false)
    }

    suspend fun ensureInstalled(): Result<Unit> = withContext(Dispatchers.IO) {
        if (isInstalledAndHealthy()) return@withContext Result.success(Unit)

        val helperPath = bundledResourcePath("ext4silicon-helper")
            ?: return@withContext Result.failure(IllegalStateException("Bundled ext4silicon-helper not found inside app bundle."))

        val plistContent = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
                <key>Label</key>
                <string>$HELPER_LABEL</string>
                <key>AssociatedBundleIdentifiers</key>
                <array>
                    <string>$APP_BUNDLE_ID</string>
                </array>
                <key>ProgramArguments</key>
                <array>
                    <string>$helperPath</string>
                </array>
                <key>RunAtLoad</key>
                <true/>
                <key>KeepAlive</key>
                <true/>
            </dict>
            </plist>
        """.trimIndent() + "\n"

        val plistB64 = Base64.encode(plistContent.encodeToByteArray())
        val quotedHelper = "'${helperPath.replace("'", "'\\''")}'"

        val shellCmd = listOf(
            "/bin/mkdir -p /Library/LaunchDaemons",
            "/bin/chmod 755 $quotedHelper",
            "/bin/rm -f $LEGACY_INSTALLED_HELPER_PATH",
            "/bin/echo '$plistB64' | /usr/bin/base64 -d > $INSTALLED_PLIST_PATH",
            "/usr/sbin/chown root:wheel $INSTALLED_PLIST_PATH",
            "/bin/chmod 644 $INSTALLED_PLIST_PATH",
            "/bin/launchctl bootout system/$HELPER_LABEL 2>/dev/null || true",
            "/bin/launchctl bootstrap system $INSTALLED_PLIST_PATH",
        ).joinToString(" && ")

        val appleScript = "do shell script \"${NativeProcess.escapeAppleScript(shellCmd)}\" with administrator privileges"
        val res = NativeProcess.run("/usr/bin/osascript", listOf("-e", appleScript), timeoutSeconds = 120)
        if (res.exitCode != 0) {
            val err = res.combinedOutput
            if (err.contains("User canceled", ignoreCase = true) || err.contains("-128")) {
                return@withContext Result.failure(CancellationException("Authorization canceled by user."))
            }
            return@withContext Result.failure(IllegalStateException(err.ifBlank { "Failed to install privileged helper." }))
        }

        repeat(40) {
            if (isInstalledAndHealthy()) {
                markAuthFresh()
                return@withContext Result.success(Unit)
            }
            delay(100.milliseconds)
        }
        Result.failure(IllegalStateException("Privileged helper installed but did not respond on $HELPER_SOCKET_PATH."))
    }

    suspend fun authenticateUser(reason: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (isAuthFresh()) return@withContext Result.success(Unit)

        val authPath = bundledResourcePath("ext4silicon-auth")
            ?: return@withContext Result.failure(IllegalStateException("Bundled ext4silicon-auth not found."))

        val res = NativeProcess.run(authPath, listOf(reason), timeoutSeconds = 120)
        when (res.exitCode) {
            0 -> {
                markAuthFresh()
                Result.success(Unit)
            }
            2 -> Result.failure(CancellationException("Authentication canceled by user."))
            else -> Result.failure(IllegalStateException(res.combinedOutput.ifBlank { "macOS authentication failed." }))
        }
    }

    suspend fun probePartition(rawDeviceNode: String): Result<PartitionEncryptionProbe> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = sendRequest(HelperRequest(action = "probe", deviceNode = rawDeviceNode))
            if (!resp.ok) {
                if (resp.code == "FDA_REQUIRED") {
                    throw FullDiskAccessRequiredException(
                        deviceNode = rawDeviceNode,
                        rawDetails = resp.error ?: "Operation not permitted in ext4silicon-helper",
                    )
                }
                throw IllegalStateException(resp.error ?: "Privileged helper probe failed.")
            }
            when (resp.probe) {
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
        pkgCachePath: String?,
        pkgCacheReadOnly: Boolean,
    ): LaunchQemuResult = withContext(Dispatchers.IO) {
        val resp = runCatching {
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
                    pkgCachePath = pkgCachePath,
                    pkgCacheReadOnly = pkgCacheReadOnly,
                ),
            )
        }.getOrElse { err ->
            return@withContext LaunchQemuResult(error = err.message ?: "Failed to contact privileged helper.")
        }

        if (resp.ok && resp.pid != null) {
            LaunchQemuResult(pid = resp.pid)
        } else {
            LaunchQemuResult(
                error = resp.error ?: "Privileged helper failed to start QEMU.",
                requiresFullDiskAccess = resp.code == "FDA_REQUIRED" ||
                    resp.error.orEmpty().contains("Operation not permitted", ignoreCase = true),
            )
        }
    }

    suspend fun cleanupOrphan(deviceNode: String) = withContext(Dispatchers.IO) {
        runCatching { sendRequest(HelperRequest(action = "cleanup_orphan", deviceNode = deviceNode)) }
        Unit
    }

    suspend fun killQemu(pid: Long) = withContext(Dispatchers.IO) {
        runCatching { sendRequest(HelperRequest(action = "kill_qemu", pid = pid)) }
        Unit
    }

    private fun isAuthFresh(): Boolean {
        authLock.lock()
        return try {
            currentEpochMillis() - lastAuthEpochMs < AUTH_CACHE_MILLIS
        } finally {
            authLock.unlock()
        }
    }

    private fun markAuthFresh() {
        authLock.lock()
        try {
            lastAuthEpochMs = currentEpochMillis()
        } finally {
            authLock.unlock()
        }
    }

    private fun sendRequest(request: HelperRequest): HelperResponse {
        val fd = NativeProcess.connectUnixDomainSocket(HELPER_SOCKET_PATH, timeoutSec = 30L)
        if (fd < 0) error("Cannot connect to privileged helper: ${strerror(errno)?.toKString()}")
        try {

            val wireBytes = (json.encodeToString(request) + "\n").encodeToByteArray()
            wireBytes.usePinned { pinned ->
                var sent = 0
                while (sent < wireBytes.size) {
                    val n = write(fd, pinned.addressOf(sent), (wireBytes.size - sent).convert()).toInt()
                    if (n <= 0) error("Write to helper socket failed")
                    sent += n
                }
            }

            val chunks = mutableListOf<ByteArray>()
            val buf = ByteArray(4096)
            var foundNewline = false
            while (!foundNewline) {
                val n = buf.usePinned { pinned ->
                    read(fd, pinned.addressOf(0), buf.size.convert()).toInt()
                }
                if (n <= 0) break
                val slice = buf.copyOf(n)
                chunks.add(slice)
                if (slice.any { it == '\n'.code.toByte() }) foundNewline = true
            }

            val total = chunks.sumOf { it.size }
            val respBytes = ByteArray(total)
            var off = 0
            for (c in chunks) {
                c.copyInto(respBytes, off)
                off += c.size
            }
            val line = respBytes.decodeToString().trim()
            if (line.isEmpty()) error("Empty response from privileged helper")
            return json.decodeFromString(line)
        } finally {
            close(fd)
        }
    }

    companion object {
        const val EXPECTED_HELPER_VERSION = "1.0.4"
        const val APP_BUNDLE_ID = "io.github.andres04.ext4silicon"
        const val HELPER_LABEL = "io.github.andres04.ext4silicon.helper"
        const val LEGACY_INSTALLED_HELPER_PATH = "/Library/PrivilegedHelperTools/io.github.andres04.ext4silicon.helper"
        const val INSTALLED_PLIST_PATH = "/Library/LaunchDaemons/io.github.andres04.ext4silicon.helper.plist"
        const val HELPER_SOCKET_PATH = "/var/run/ext4silicon-helper.sock"
        private const val AUTH_CACHE_MILLIS = 3 * 60 * 1000L
    }
}
