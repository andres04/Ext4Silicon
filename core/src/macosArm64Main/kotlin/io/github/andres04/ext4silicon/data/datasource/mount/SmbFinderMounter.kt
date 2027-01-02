package io.github.andres04.ext4silicon.data.datasource.mount

import io.github.andres04.ext4silicon.currentEpochMillis
import io.github.andres04.ext4silicon.data.datasource.NativeFs
import io.github.andres04.ext4silicon.data.datasource.NativeProcess
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.time.Duration.Companion.milliseconds

/**
 * Handles macOS host-side SMB mounting in Finder, mDNS resolution, fast unmounting,
 * and System Settings / Finder deep links.
 */
internal object SmbFinderMounter {

    sealed interface UnmountVolumeResult {
        data object Success : UnmountVolumeResult
        data class Busy(val message: String) : UnmountVolumeResult
    }

    suspend fun waitForMdnsResolution(
        mdnsHost: String,
        expectedIp: String,
        timeoutMs: Long,
        isVmAlive: () -> Boolean,
    ): Boolean {
        val deadline = currentEpochMillis() + timeoutMs
        while (currentEpochMillis() < deadline && isVmAlive()) {
            currentCoroutineContext().ensureActive()
            val res = NativeProcess.runCancellable(
                "/usr/bin/dscacheutil",
                listOf("-q", "host", "-a", "name", mdnsHost),
                timeoutSeconds = 2,
            )
            if (res.exitCode == 0 && res.stdout.contains("ip_address: $expectedIp")) return true
            delay(200.milliseconds)
        }
        return false
    }

    suspend fun mountSmbInFinder(
        smbHost: String,
        fallbackIp: String,
        smbUser: String,
        smbPassword: String,
        shareName: String,
        secrets: List<String>,
        isVmAlive: () -> Boolean,
    ): String {
        val encodedShare = shareName.replace(" ", "%20")
        // Try primary host (Ext4Silicon.local) first; if macOS mDNS stalls or fails,
        // fall back immediately to direct VM IP so mounting never hangs.
        val hostTargets = if (smbHost != fallbackIp) {
            listOf(smbHost to 10L, fallbackIp to 15L, fallbackIp to 15L)
        } else {
            listOf(fallbackIp to 15L, fallbackIp to 15L)
        }

        var lastError = "Could not mount SMB volume."
        for ((index, target) in hostTargets.withIndex()) {
            val (host, timeoutSec) = target
            currentCoroutineContext().ensureActive()
            val smbUrl = "smb://$host/$encodedShare"
            val script = "POSIX path of (mount volume \"${NativeProcess.escapeAppleScript(smbUrl)}\" " +
                "as user name \"${NativeProcess.escapeAppleScript(smbUser)}\" " +
                "with password \"${NativeProcess.escapeAppleScript(smbPassword)}\")\n"

            val res = NativeProcess.runCancellable(
                executable = "/usr/bin/osascript",
                arguments = listOf("-"),
                stdinBytes = script.encodeToByteArray(),
                timeoutSeconds = timeoutSec,
            )
            if (res.exitCode == 0) {
                val reported = res.stdout.trim().trimEnd('/')
                val volPath = if (reported.startsWith("/Volumes/")) reported else "/Volumes/$shareName"
                repeat(15) {
                    if (NativeFs.exists(volPath)) return volPath
                    delay(200.milliseconds)
                }
                return volPath
            }
            lastError = NativeProcess.redactSecrets(res.combinedOutput.ifBlank { lastError }, secrets)
            if (index + 1 < hostTargets.size && isVmAlive()) {
                delay(500.milliseconds)
            } else {
                break
            }
        }
        error("Error mounting SMB in Finder: $lastError")
    }

    fun unmountMacVolume(volumePath: String, shareName: String): UnmountVolumeResult {
        if (!NativeFs.exists(volumePath)) return UnmountVolumeResult.Success

        val umountRes = NativeProcess.run("/sbin/umount", listOf(volumePath), timeoutSeconds = 10)
        if (umountRes.exitCode != 0 && NativeFs.exists(volumePath)) {
            val out = umountRes.combinedOutput
            if (out.contains("Resource busy", ignoreCase = true) || out.contains("busy", ignoreCase = true)) {
                return UnmountVolumeResult.Busy("Volume $shareName is busy: $out")
            }
            val diskutilRes = NativeProcess.run("/usr/sbin/diskutil", listOf("unmount", volumePath), timeoutSeconds = 20)
            if (diskutilRes.exitCode != 0 && NativeFs.exists(volumePath)) {
                return UnmountVolumeResult.Busy("Volume $shareName is busy: ${diskutilRes.combinedOutput}")
            }
        }
        return UnmountVolumeResult.Success
    }

    fun openInFinder(volumePath: String): Result<Unit> = runCatching {
        val res = NativeProcess.run("/usr/bin/open", listOf(volumePath), timeoutSeconds = 10)
        if (res.exitCode != 0) error("Failed to open Finder: ${res.combinedOutput}")
        NativeProcess.run("/usr/bin/osascript", listOf("-e", "tell application \"Finder\" to activate"), timeoutSeconds = 5)
    }

    fun openFullDiskAccessSettings(): Result<Unit> = runCatching {
        val res = NativeProcess.run("/usr/bin/open", listOf(MountEngineConstants.FULL_DISK_ACCESS_SETTINGS_URL), timeoutSeconds = 10)
        if (res.exitCode != 0) error("Failed to open System Settings: ${res.combinedOutput}")
    }
}
