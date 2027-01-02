@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.andres04.ext4silicon.data.datasource.mount

import io.github.andres04.ext4silicon.currentEpochMillis
import io.github.andres04.ext4silicon.data.datasource.NativeApkovlBuilder
import io.github.andres04.ext4silicon.data.datasource.NativeFs
import io.github.andres04.ext4silicon.data.datasource.NativePrivilegedHelperClient
import io.github.andres04.ext4silicon.data.datasource.NativeProcess
import io.github.andres04.ext4silicon.domain.model.MountStepKey
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.fileHandleForWritingAtPath
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

/**
 * Manages the lifecycle of the single shared Alpine Linux microVM:
 * boot file extraction, package cache preparation, overlay creation, QEMU launch,
 * control-channel health/reconnection, slot unmount commands, and clean shutdown.
 */
internal class AlpineVmLifecycleManager(
    private val helper: NativePrivilegedHelperClient,
    private val store: MountSessionStore,
) {
    fun isQemuPidAlive(pid: Long): Boolean {
        if (pid <= 1L) return false
        val res = NativeProcess.run("/bin/ps", listOf("-p", pid.toString(), "-o", "comm="), timeoutSeconds = 4)
        return res.exitCode == 0 && res.stdout.contains("qemu", ignoreCase = true)
    }

    fun tailLogFile(logPath: String): String {
        val text = NativeFs.readText(logPath) ?: return ""
        return text.lines().filter { it.isNotBlank() }.takeLast(4).joinToString(" | ")
    }

    fun generateSessionToken(length: Int): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
        return buildString(length) {
            repeat(length) { append(alphabet[Random.nextInt(alphabet.length)]) }
        }
    }

    fun ensureCtrlConnected(vm: SharedVmState): Boolean {
        val aliveCheck = { isQemuPidAlive(vm.qemuPid) }
        if (vm.ctrlFd >= 0 && VirtioControlChannel.ping(vm.ctrlFd, timeoutMs = 1_200L, isVmAlive = aliveCheck)) {
            return true
        }
        if (vm.ctrlFd >= 0) {
            VirtioControlChannel.closeFd(vm.ctrlFd)
            vm.ctrlFd = -1
        }
        val fd = VirtioControlChannel.connectOnce(vm.ctrlSockPath)
        if (fd < 0) return false
        if (VirtioControlChannel.ping(fd, timeoutMs = 3_000L, isVmAlive = aliveCheck)) {
            vm.ctrlFd = fd
            return true
        }
        VirtioControlChannel.closeFd(fd)
        return false
    }

    suspend fun bootSharedVm(
        qemuBinary: String,
        alpineIsoPath: String,
        secrets: List<String>,
        emitStep: suspend (Int, String, MountStepKey, String?) -> Unit,
    ): SharedVmState? {
        emitStep(1, "Extracting Alpine kernel and initramfs from ISO...", MountStepKey.PREPARING_KERNEL, null)
        val (kernelPath, initramfsPath) = extractAlpineBootFiles(alpineIsoPath)

        store.prepareFreshSharedVmDir()

        val vmDir = store.sharedVmDir
        val ovlDir = "$vmDir/ovl"
        val ctrlSockPath = "$vmDir/ctrl.sock"
        val qmpSockPath = "$vmDir/qmp.sock"
        val pidFilePath = "$vmDir/qemu.pid"
        val logFilePath = "$vmDir/qemu.log"

        emitStep(2, "Preparing Alpine configuration overlay (apkovl)...", MountStepKey.BUILDING_OVERLAY, null)
        NativeFs.mkdirs(ovlDir)
        val guestScript = AlpineGuestScriptLoader.load(MountEngineConstants.PKG_CACHE_VERSION)
        NativeApkovlBuilder.buildOverlayArchive("$ovlDir/localhost.apkovl.tar.gz", guestScript)
        val pkgCache = preparePackageCache(alpineIsoPath)

        emitStep(3, "Launching shared Alpine Linux microVM...", MountStepKey.STARTING_VM, null)
        val launchRes = helper.launchQemu(
            qemuBinary = qemuBinary,
            kernelPath = kernelPath,
            initramfsPath = initramfsPath,
            isoPath = alpineIsoPath,
            ovlDir = ovlDir,
            ctrlSockPath = ctrlSockPath,
            qmpSockPath = qmpSockPath,
            pidFilePath = pidFilePath,
            logFilePath = logFilePath,
            pkgCachePath = pkgCache.imagePath,
            pkgCacheReadOnly = pkgCache.readOnly,
        )
        val qemuPid = launchRes.pid ?: error(launchRes.error ?: "Failed to start QEMU microVM.")

        val ctrlFd = VirtioControlChannel.connect(ctrlSockPath, timeoutSeconds = 45) { isQemuPidAlive(qemuPid) }
        if (ctrlFd < 0) {
            helper.killQemu(qemuPid)
            val logTail = tailLogFile(logFilePath)
            error("Could not connect to Alpine microVM control channel. $logTail")
        }

        var vmHostIp: String? = null
        var vmReady = false
        var initSent = false
        val buffer = VirtioControlChannel.LineBuffer()
        val deadline = currentEpochMillis() + 180_000L

        try {
            while (currentEpochMillis() < deadline) {
                currentCoroutineContext().ensureActive()
                if (!isQemuPidAlive(qemuPid)) {
                    val logTail = tailLogFile(logFilePath)
                    error("Alpine microVM exited unexpectedly during startup. $logTail")
                }
                val line = VirtioControlChannel.readLine(ctrlFd, buffer, timeoutMs = 250) ?: continue
                val msg = line.trim()
                when {
                    msg == "STATE:BOOTED" -> {
                        if (!initSent) {
                            VirtioControlChannel.writeLine(ctrlFd, "HOST_NAME=${MountEngineConstants.DEFAULT_VM_HOSTNAME}")
                            VirtioControlChannel.writeLine(ctrlFd, "INIT_END")
                            initSent = true
                        }
                    }
                    msg.startsWith("STATE:VM_IP=") -> {
                        val ip = msg.removePrefix("STATE:VM_IP=").trim()
                        if (ip.isNotBlank()) vmHostIp = ip
                    }
                    msg == "STATE:INSTALLING_PACKAGES_CACHED" -> {
                        emitStep(
                            4,
                            "Alpine booted — installing packages from local cache...",
                            MountStepKey.LOADING_CACHED_ALPINE_TOOLS,
                            null,
                        )
                    }
                    msg == "STATE:INSTALLING_PACKAGES" -> {
                        emitStep(
                            4,
                            "Alpine booted — installing packages (first run caches them)...",
                            MountStepKey.INSTALLING_ALPINE_TOOLS,
                            null,
                        )
                    }
                    msg == "STATE:CACHE_SAVED" -> {
                        NativeFs.writeText(pkgCache.readyMarkerPath, "${MountEngineConstants.PKG_CACHE_VERSION}\n")
                    }
                    msg == "STATE:CACHE_INVALID" -> {
                        NativeFs.remove(pkgCache.readyMarkerPath)
                    }
                    msg == "STATE:PACKAGES_OK" -> {
                        emitStep(
                            5,
                            "Alpine ready — starting SMB service and attaching partition...",
                            MountStepKey.VM_STARTED_SENDING_CONFIG,
                            null,
                        )
                    }
                    msg == "STATE:VM_READY" -> {
                        vmReady = true
                        break
                    }
                    msg.startsWith("ERROR:") -> {
                        val err = NativeProcess.redactSecrets(msg.removePrefix("ERROR:").trim(), secrets)
                        error("Alpine startup error: $err")
                    }
                }
            }
        } catch (e: Exception) {
            VirtioControlChannel.closeFd(ctrlFd)
            helper.killQemu(qemuPid)
            store.removeSharedVmDir(vmDir)
            throw e
        }

        if (!vmReady || vmHostIp == null) {
            VirtioControlChannel.closeFd(ctrlFd)
            helper.killQemu(qemuPid)
            store.removeSharedVmDir(vmDir)
            return null
        }

        val state = SharedVmState(
            qemuPid = qemuPid,
            vmIp = vmHostIp,
            vmHostName = MountEngineConstants.DEFAULT_VM_HOSTNAME,
            ctrlSockPath = ctrlSockPath,
            qmpSockPath = qmpSockPath,
            vmDir = vmDir,
            ctrlFd = ctrlFd,
            smbUser = "ext4_${generateSessionToken(6)}",
            smbPassword = generateSessionToken(20),
        )
        store.saveSharedVm(state)
        return state
    }

    fun sendGuestUnmountAndWait(vm: SharedVmState, slotId: String) {
        if (!ensureCtrlConnected(vm)) return
        VirtioControlChannel.writeLine(vm.ctrlFd, "UNMOUNT:$slotId")
        val buf = VirtioControlChannel.LineBuffer()
        val deadline = currentEpochMillis() + 5_000L
        var lastSent = currentEpochMillis()
        while (currentEpochMillis() < deadline && isQemuPidAlive(vm.qemuPid)) {
            val line = VirtioControlChannel.readLine(vm.ctrlFd, buf, timeoutMs = 100)
            if (line != null && line.trim() == "STATE:UNMOUNTED:$slotId") break
            val now = currentEpochMillis()
            if (now - lastSent >= 600L) {
                VirtioControlChannel.writeLine(vm.ctrlFd, "UNMOUNT:$slotId")
                lastSent = now
            }
        }
    }

    suspend fun shutdownSharedVm(vm: SharedVmState) {
        if (isQemuPidAlive(vm.qemuPid)) {
            if (ensureCtrlConnected(vm)) {
                VirtioControlChannel.writeLine(vm.ctrlFd, "SHUTDOWN")
                val buf = VirtioControlChannel.LineBuffer()
                val deadline = currentEpochMillis() + 2_000L
                while (currentEpochMillis() < deadline && isQemuPidAlive(vm.qemuPid)) {
                    val line = VirtioControlChannel.readLine(vm.ctrlFd, buf, timeoutMs = 100)
                    if (line != null && line.trim() == "STATE:SHUTTING_DOWN") break
                }
            }
            repeat(20) {
                if (!isQemuPidAlive(vm.qemuPid)) return@repeat
                delay(100.milliseconds)
            }
            if (isQemuPidAlive(vm.qemuPid)) {
                helper.killQemu(vm.qemuPid)
            }
        }
        VirtioControlChannel.closeFd(vm.ctrlFd)
        vm.ctrlFd = -1
        vm.smbPassword = null
        store.removeSharedVmDir(vm.vmDir)
    }

    suspend fun unmountLegacySession(legacy: LegacyVmSession) {
        if (isQemuPidAlive(legacy.qemuPid)) {
            val fd = VirtioControlChannel.connectOnce(legacy.ctrlSockPath)
            if (fd >= 0) {
                try {
                    VirtioControlChannel.writeLine(fd, "UNMOUNT")
                    val buf = VirtioControlChannel.LineBuffer()
                    val deadline = currentEpochMillis() + 4_000L
                    var lastSent = currentEpochMillis()
                    while (currentEpochMillis() < deadline && isQemuPidAlive(legacy.qemuPid)) {
                        val line = VirtioControlChannel.readLine(fd, buf, timeoutMs = 100)
                        if (line != null && line.trim() == "STATE:UNMOUNTED") break
                        val now = currentEpochMillis()
                        if (now - lastSent >= 400L) {
                            VirtioControlChannel.writeLine(fd, "UNMOUNT")
                            lastSent = now
                        }
                    }
                } finally {
                    VirtioControlChannel.closeFd(fd)
                }
            }
            repeat(20) {
                if (!isQemuPidAlive(legacy.qemuPid)) return@repeat
                delay(100.milliseconds)
            }
            if (isQemuPidAlive(legacy.qemuPid)) {
                helper.killQemu(legacy.qemuPid)
            }
        }
        store.removeDesktopShortcut(legacy.desktopShortcut)
        store.removeDir(legacy.sessionDir)
    }

    private fun extractAlpineBootFiles(isoPath: String): Pair<String, String> {
        val fileName = isoPath.substringAfterLast("/")
        val base = fileName.substringBeforeLast(".")
        val bootDir = "${store.vmWorkDir}/boot/$base"
        val kernel = "$bootDir/boot/vmlinuz-virt"
        val initrd = "$bootDir/boot/initramfs-virt"
        if (NativeFs.exists(kernel) && NativeFs.fileSize(kernel) > 0L && NativeFs.exists(initrd) && NativeFs.fileSize(initrd) > 0L) {
            return kernel to initrd
        }
        NativeFs.mkdirs(bootDir)
        val res = NativeProcess.run("/usr/bin/bsdtar", listOf("-xf", isoPath, "-C", bootDir, "boot/vmlinuz-virt", "boot/initramfs-virt"), timeoutSeconds = 30)
        if (res.exitCode != 0 || !NativeFs.exists(kernel) || !NativeFs.exists(initrd)) {
            error("Failed to extract Alpine boot files: ${res.combinedOutput}")
        }
        return kernel to initrd
    }

    private fun preparePackageCache(isoPath: String): PackageCacheTarget {
        val cacheDir = "${store.vmWorkDir}/cache"
        NativeFs.mkdirs(cacheDir)
        val base = isoPath.substringAfterLast("/").substringBeforeLast(".").replace(Regex("[^A-Za-z0-9._-]"), "_")
        val imgPath = "$cacheDir/$base-pkgcache.img"
        val readyPath = "$cacheDir/$base-pkgcache.ready"
        val readyVer = NativeFs.readText(readyPath)?.trim()
        val isWarm = readyVer == MountEngineConstants.PKG_CACHE_VERSION &&
            NativeFs.exists(imgPath) &&
            NativeFs.fileSize(imgPath) >= 16L * 1024L * 1024L
        if (isWarm) {
            return PackageCacheTarget(imgPath, readyPath, readOnly = true)
        }
        NativeFs.remove(readyPath)
        if (!NativeFs.exists(imgPath) || NativeFs.fileSize(imgPath) < MountEngineConstants.PKG_CACHE_IMAGE_BYTES) {
            NSFileManager.defaultManager.createFileAtPath(imgPath, contents = null, attributes = null)
            val h = NSFileHandle.fileHandleForWritingAtPath(imgPath)
            if (h != null) {
                h.truncateAtOffset(MountEngineConstants.PKG_CACHE_IMAGE_BYTES.toULong(), error = null)
                h.closeAndReturnError(null)
            }
        }
        return PackageCacheTarget(imgPath, readyPath, readOnly = false)
    }
}
