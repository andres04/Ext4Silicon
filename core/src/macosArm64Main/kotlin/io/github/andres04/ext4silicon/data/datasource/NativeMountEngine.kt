@file:OptIn(ExperimentalForeignApi::class, kotlin.io.encoding.ExperimentalEncodingApi::class)

package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.currentEpochMillis
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.MountProgress
import io.github.andres04.ext4silicon.domain.model.MountSession
import io.github.andres04.ext4silicon.domain.model.MountStepKey
import io.github.andres04.ext4silicon.domain.model.PartitionEncryptionProbe
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSLock
import platform.Foundation.fileHandleForWritingAtPath
import platform.posix.POLLIN
import platform.posix.chmod
import platform.posix.close
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.read
import platform.posix.write
import kotlin.io.encoding.Base64
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

class NativeMountEngine(
    private val helper: NativePrivilegedHelperClient,
    private val vmWorkDir: String = "${NativeFs.homeDir}/.ext4silicon/vm",
) : MountEngine {

    private data class PersistedVmSession(
        val session: MountSession,
        val qemuPid: Long,
        val ctrlSockPath: String,
        val sessionDir: String,
        val desktopShortcut: String?,
        val ctrlFd: Int = -1,
    )

    private data class PackageCacheTarget(
        val imagePath: String,
        val readyMarkerPath: String,
        val readOnly: Boolean,
    )

    private val lock = NSLock()
    private val activeVms = mutableMapOf<String, PersistedVmSession>()

    override suspend fun getActiveSessions(): List<MountSession> = withContext(Dispatchers.IO) {
        val sessionsRoot = "$vmWorkDir/sessions"
        val discovered = mutableMapOf<String, PersistedVmSession>()
        if (NativeFs.exists(sessionsRoot)) {
            for (name in NativeFs.listNames(sessionsRoot)) {
                val dir = "$sessionsRoot/$name"
                val metaPath = "$dir/$SESSION_METADATA_FILE"
                val persisted = loadSessionMetadata(metaPath, dir) ?: continue
                val alive = isQemuPidAlive(persisted.qemuPid)
                val volExists = NativeFs.exists(persisted.session.volumePath)
                if (alive && volExists) {
                    discovered[persisted.session.deviceIdentifier] = persisted
                } else if (!alive) {
                    removeDesktopShortcut(persisted.desktopShortcut)
                    NativeFs.remove(dir)
                }
            }
        }
        lock.lock()
        try {
            val previousFds = activeVms.mapValues { it.value.ctrlFd }
            activeVms.clear()
            discovered.forEach { (id, item) ->
                activeVms[id] = item.copy(ctrlFd = previousFds[id] ?: -1)
            }
            discovered.values.map { it.session }
        } finally {
            lock.unlock()
        }
    }

    override suspend fun probeEncryption(
        partition: DiskPartition,
        macAdminPassword: CharArray?,
    ): Result<PartitionEncryptionProbe> = withContext(Dispatchers.IO) {
        try {
            val rawNode = partition.rawDeviceNode
            if (!RAW_DEVICE_REGEX.matches(rawNode)) {
                return@withContext Result.failure(IllegalArgumentException("Invalid device node: $rawNode"))
            }
            helper.ensureInstalled().onFailure { return@withContext Result.failure(it) }
            helper.authenticateUser("authorize Ext4Silicon to inspect $rawNode").onFailure { return@withContext Result.failure(it) }
            helper.probePartition(rawNode)
        } finally {
            macAdminPassword?.fill('\u0000')
        }
    }

    override suspend fun mountPartition(
        partition: DiskPartition,
        alpineIsoPath: String,
        luksPassphrase: CharArray?,
        macAdminPassword: CharArray?,
        onProgress: suspend (MountProgress) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val passphraseCopy = luksPassphrase?.copyOf()
        val smbPassword = generateSessionToken(20)
        val secrets = listOfNotNull(passphraseCopy?.concatToString()?.takeIf { it.isNotEmpty() }, smbPassword)
        var sessionDir: String? = null
        var pidFilePath: String? = null
        var keepVmRunning = false
        var ctrlFd = -1

        try {
            val rawNode = partition.rawDeviceNode
            if (!RAW_DEVICE_REGEX.matches(rawNode)) {
                onProgress(MountProgress.Failed("Invalid device node: $rawNode"))
                return@withContext
            }
            if (!NativeFs.exists(alpineIsoPath)) {
                onProgress(MountProgress.Failed("Alpine Linux ISO not found. Download it first."))
                return@withContext
            }
            val qemuBinary = QEMU_CANDIDATES.firstOrNull { NativeFs.isExecutable(it) }
            if (qemuBinary == null) {
                onProgress(MountProgress.Failed("qemu-system-aarch64 not found.", requiresQemuInstall = true))
                return@withContext
            }

            val isEncrypted = passphraseCopy != null
            if (isEncrypted && passphraseCopy!!.isEmpty()) {
                onProgress(MountProgress.WrongPassphrase("Enter the password to unlock the encrypted drive."))
                return@withContext
            }
            val isReadOnly = partition.isInternal

            helper.ensureInstalled().onFailure { err ->
                if (err is CancellationException) throw err
                onProgress(MountProgress.Failed(err.message ?: "Failed to install privileged helper."))
                return@withContext
            }
            helper.authenticateUser("authorize Ext4Silicon to mount $rawNode").onFailure { err ->
                if (err is CancellationException) throw err
                onProgress(MountProgress.Failed(err.message ?: "macOS authorization failed."))
                return@withContext
            }

            val totalSteps = if (isEncrypted) 10 else 9
            suspend fun emitStep(stepNumber: Int, detail: String, key: MountStepKey, arg: String = "") {
                onProgress(
                    MountProgress.Step(
                        detail = detail,
                        key = key,
                        arg = arg,
                        stepNumber = stepNumber.coerceIn(1, totalSteps),
                        totalSteps = totalSteps,
                    ),
                )
            }

            helper.cleanupOrphan(rawNode)

            emitStep(1, "Preparing Alpine kernel and initramfs (aarch64)...", MountStepKey.PREPARING_KERNEL)
            val (kernelPath, initramfsPath) = extractAlpineBootFiles(alpineIsoPath)

            val shareName = buildShareName(partition)
            val vmHostName = chooseVmHostName()
            val smbUser = "ext4_${generateSessionToken(6)}"

            emitStep(2, "Building Alpine overlay and secure virtio-serial channel...", MountStepKey.BUILDING_OVERLAY)
            val sDir = createPrivateSessionDir(partition.deviceIdentifier)
            sessionDir = sDir
            val ovlDir = "$sDir/ovl"
            NativeFs.mkdirs(ovlDir)
            val apkovlPath = "$ovlDir/ext4silicon.apkovl.tar.gz"
            val pFilePath = "$sDir/qemu.pid"
            pidFilePath = pFilePath
            val logFilePath = "$sDir/qemu.log"
            val ctrlSockPath = "$sDir/ctrl.sock"

            NativeApkovlBuilder.buildOverlayArchive(apkovlPath, buildGuestAgentScript())
            val pkgCache = preparePackageCache(alpineIsoPath)

            emitStep(3, "Starting persistent Alpine microVM (QEMU HVF)...", MountStepKey.STARTING_VM)
            val launch = helper.launchQemu(
                qemuBinary = qemuBinary,
                kernelPath = kernelPath,
                initramfsPath = initramfsPath,
                isoPath = alpineIsoPath,
                ovlDir = ovlDir,
                deviceNode = rawNode,
                readOnly = isReadOnly,
                ctrlSockPath = ctrlSockPath,
                pidFilePath = pFilePath,
                logFilePath = logFilePath,
                pkgCachePath = pkgCache.imagePath,
                pkgCacheReadOnly = pkgCache.readOnly,
            )
            val qemuPid = launch.pid
            if (qemuPid == null || qemuPid <= 1L || !isQemuPidAlive(qemuPid)) {
                val err = NativeProcess.redactSecrets(launch.error ?: "Alpine microVM stopped on startup.", secrets)
                onProgress(MountProgress.Failed(err, requiresFullDiskAccess = launch.requiresFullDiskAccess))
                return@withContext
            }

            ctrlFd = connectControlSocket(ctrlSockPath, qemuPid, timeoutSeconds = 15)
            if (ctrlFd < 0) {
                onProgress(MountProgress.Failed("Could not connect to Alpine control channel."))
                return@withContext
            }

            var smbReady = false
            var vmHostIp: String? = null
            val lineBuf = ByteArrayBuilder()
            val deadline = currentEpochMillis() + 90_000L

            while (currentEpochMillis() < deadline) {
                currentCoroutineContext().ensureActive()
                if (!isQemuPidAlive(qemuPid)) break

                val rawLine = readSocketLine(ctrlFd, lineBuf, timeoutMs = 500) ?: continue
                val msg = rawLine.trim()
                if (msg.isEmpty()) continue

                when {
                    msg == "STATE:BOOTED" -> {
                        emitStep(4, "Alpine started — sending session configuration...", MountStepKey.VM_STARTED_SENDING_CONFIG)
                        writeSocketLine(ctrlFd, "MODE=${if (isEncrypted) "LUKS" else "PLAIN"}")
                        writeSocketLine(ctrlFd, "RO=${if (isReadOnly) "1" else "0"}")
                        writeSocketLine(ctrlFd, "SHARE=$shareName")
                        writeSocketLine(ctrlFd, "HOST_NAME=$vmHostName")
                        writeSocketLine(ctrlFd, "SMB_USER=$smbUser")
                        writeSocketLine(ctrlFd, "SMB_PASS=$smbPassword")
                        writeSocketLine(ctrlFd, "CONFIG_END")
                    }
                    msg.startsWith("STATE:VM_IP=") -> {
                        vmHostIp = msg.removePrefix("STATE:VM_IP=").trim().takeIf { it.isNotBlank() }
                    }
                    msg == "STATE:INSTALLING_PACKAGES_CACHED" -> {
                        emitStep(5, "Loading cached tools (cryptsetup, e2fsprogs, samba) offline...", MountStepKey.LOADING_CACHED_ALPINE_TOOLS)
                    }
                    msg == "STATE:INSTALLING_PACKAGES" -> {
                        emitStep(5, "Installing cryptsetup, e2fsprogs, and samba in Alpine...", MountStepKey.INSTALLING_ALPINE_TOOLS)
                    }
                    msg == "STATE:CACHE_SAVED" || msg == "STATE:CACHE_HIT" -> {
                        NativeFs.writeText(pkgCache.readyMarkerPath, "$PKG_CACHE_VERSION\n")
                    }
                    msg == "STATE:CACHE_INVALID" -> {
                        NativeFs.remove(pkgCache.readyMarkerPath)
                    }
                    msg == "STATE:PACKAGES_OK" -> {
                        if (isEncrypted) {
                            emitStep(6, "Tools ready — unlocking encrypted drive...", MountStepKey.OPENING_LUKS)
                        } else {
                            emitStep(6, "Tools ready — mounting ext4...", MountStepKey.MOUNTING_EXT4)
                        }
                    }
                    msg == "NEED_LUKS" -> {
                        val passBytes = passphraseCopy?.concatToString()?.encodeToByteArray() ?: ByteArray(0)
                        try {
                            writeSocketLine(ctrlFd, "LUKS_B64=${Base64.encode(passBytes)}")
                        } finally {
                            passBytes.fill(0)
                            passphraseCopy?.fill('\u0000')
                        }
                    }
                    msg == "WRONG_PASSPHRASE" -> {
                        onProgress(MountProgress.WrongPassphrase("Incorrect password. Please try again."))
                        return@withContext
                    }
                    msg == "STATE:LUKS_OPEN" -> {
                        emitStep(7, "Drive unlocked — mounting ext4 filesystem...", MountStepKey.LUKS_UNLOCKED_MOUNTING_EXT4)
                    }
                    msg == "STATE:EXT4_MOUNTED" -> {
                        emitStep(if (isEncrypted) 8 else 7, "ext4 mounted — starting local SMB server...", MountStepKey.EXT4_MOUNTED_STARTING_SMB)
                    }
                    msg == "STATE:SMB_READY" -> {
                        val target = vmHostIp ?: "192.168.2.2"
                        emitStep(if (isEncrypted) 9 else 8, "SMB ready at $target:$STANDARD_SMB_PORT — connecting Finder...", MountStepKey.SMB_READY_CONNECTING_FINDER, "$target:$STANDARD_SMB_PORT")
                        smbReady = true
                        break
                    }
                    msg.startsWith("ERROR:") -> {
                        val err = NativeProcess.redactSecrets(msg.removePrefix("ERROR:").trim(), secrets)
                        onProgress(MountProgress.Failed("Alpine error: $err"))
                        return@withContext
                    }
                }
            }

            if (!smbReady || vmHostIp == null) {
                onProgress(MountProgress.Failed("Alpine microVM did not complete SMB startup in time."))
                return@withContext
            }

            val mdnsHost = "$vmHostName.local"
            val mountHost = if (waitForMdnsResolution(mdnsHost, vmHostIp!!, 2_500L, qemuPid)) mdnsHost else vmHostIp!!

            emitStep(totalSteps, "Mounting smb://$mountHost/$shareName in macOS...", MountStepKey.MOUNTING_SMB_IN_MACOS, "smb://$mountHost/$shareName")
            val volumePath = mountSmbInFinder(mountHost, smbUser, smbPassword, shareName, secrets, qemuPid)

            // Keep ctrlFd open while the app stays running so Unmount delivers "UNMOUNT"
            // immediately without reconnecting QEMU's virtio-serial socket.
            val retainedCtrlFd = ctrlFd
            ctrlFd = -1

            val session = MountSession(
                deviceIdentifier = partition.deviceIdentifier,
                rawDeviceNode = rawNode,
                shareName = shareName,
                volumePath = volumePath,
                smbPort = STANDARD_SMB_PORT,
                isEncrypted = isEncrypted,
                isReadOnly = isReadOnly,
            )
            val shortcut = createDesktopShortcut(shareName, volumePath)
            val persisted = PersistedVmSession(session, qemuPid, ctrlSockPath, sDir, shortcut, ctrlFd = retainedCtrlFd)
            saveSessionMetadata(persisted)

            lock.lock()
            try {
                activeVms[partition.deviceIdentifier] = persisted
            } finally {
                lock.unlock()
            }
            keepVmRunning = true

            openInFinder(volumePath)
            onProgress(MountProgress.Mounted(session))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val safe = NativeProcess.redactSecrets(e.message ?: "Mount failed.", secrets)
            onProgress(MountProgress.Failed(safe, requiresFullDiskAccess = safe.contains("Operation not permitted", ignoreCase = true)))
        } finally {
            passphraseCopy?.fill('\u0000')
            luksPassphrase?.fill('\u0000')
            macAdminPassword?.fill('\u0000')
            if (ctrlFd >= 0) close(ctrlFd)
            if (!keepVmRunning) {
                val pid = pidFilePath?.let { readPidFile(it) }
                if (pid != null && isQemuPidAlive(pid)) {
                    helper.killQemu(pid)
                }
                sessionDir?.let { NativeFs.remove(it) }
            }
        }
    }

    override suspend fun unmountPartition(
        session: MountSession,
        onProgress: suspend (MountProgress) -> Unit,
    ) = withContext(Dispatchers.IO) {
        onProgress(
            MountProgress.Unmounting(
                detail = "Unmounting ${session.volumePath} in macOS...",
                key = MountStepKey.UNMOUNTING_MACOS_VOLUME,
                arg = session.volumePath,
                stepNumber = 1,
                totalSteps = 2,
            ),
        )
        if (NativeFs.exists(session.volumePath)) {
            // Try `/sbin/umount` first: detaches SMB mounts directly without waiting ~10s on diskarbitrationd.
            val umountRes = NativeProcess.run("/sbin/umount", listOf(session.volumePath), timeoutSeconds = 10)
            if (umountRes.exitCode != 0 && NativeFs.exists(session.volumePath)) {
                val out = umountRes.combinedOutput
                if (out.contains("Resource busy", ignoreCase = true) || out.contains("busy", ignoreCase = true)) {
                    onProgress(
                        MountProgress.Failed(
                            message = "Volume ${session.shareName} is busy: $out",
                            isVolumeBusy = true,
                        ),
                    )
                    return@withContext
                }
                val res = NativeProcess.run("/usr/sbin/diskutil", listOf("unmount", session.volumePath), timeoutSeconds = 20)
                if (res.exitCode != 0 && NativeFs.exists(session.volumePath)) {
                    onProgress(
                        MountProgress.Failed(
                            message = "Volume ${session.shareName} is busy: ${res.combinedOutput}",
                            isVolumeBusy = true,
                        ),
                    )
                    return@withContext
                }
            }
        }

        lock.lock()
        var persisted = activeVms.remove(session.deviceIdentifier)
        lock.unlock()
        if (persisted == null) persisted = findPersistedSession(session.deviceIdentifier)

        if (persisted != null) {
            onProgress(
                MountProgress.Unmounting(
                    detail = "Unmounting ext4, closing encrypted volume, and shutting down Alpine...",
                    key = MountStepKey.UNMOUNTING_EXT4_AND_SHUTTING_DOWN,
                    stepNumber = 2,
                    totalSteps = 2,
                ),
            )
            if (isQemuPidAlive(persisted.qemuPid)) {
                val fd = if (persisted.ctrlFd >= 0) {
                    persisted.ctrlFd
                } else {
                    connectUnixSocketOnce(persisted.ctrlSockPath)
                }
                if (fd >= 0) {
                    try {
                        writeSocketLine(fd, "UNMOUNT")
                        val buf = ByteArrayBuilder()
                        val deadline = currentEpochMillis() + 4_000L
                        var lastSent = currentEpochMillis()
                        while (currentEpochMillis() < deadline && isQemuPidAlive(persisted.qemuPid)) {
                            val line = readSocketLine(fd, buf, timeoutMs = 100)
                            if (line != null && line.trim() == "STATE:UNMOUNTED") break
                            val now = currentEpochMillis()
                            if (now - lastSent >= 400L) {
                                writeSocketLine(fd, "UNMOUNT")
                                lastSent = now
                            }
                        }
                    } finally {
                        close(fd)
                    }
                }
                repeat(20) {
                    if (!isQemuPidAlive(persisted.qemuPid)) return@repeat
                    delay(100.milliseconds)
                }
                if (isQemuPidAlive(persisted.qemuPid)) {
                    helper.killQemu(persisted.qemuPid)
                }
            } else if (persisted.ctrlFd >= 0) {
                close(persisted.ctrlFd)
            }
            removeDesktopShortcut(persisted.desktopShortcut)
            NativeFs.remove(persisted.sessionDir)
        }
        onProgress(MountProgress.Unmounted)
    }

    override suspend fun openInFinder(volumePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val res = NativeProcess.run("/usr/bin/open", listOf(volumePath), timeoutSeconds = 10)
            if (res.exitCode != 0) error("Failed to open Finder: ${res.combinedOutput}")
            NativeProcess.run("/usr/bin/osascript", listOf("-e", "tell application \"Finder\" to activate"), timeoutSeconds = 5)
            Unit
        }
    }

    override suspend fun openFullDiskAccessSettings(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val res = NativeProcess.run("/usr/bin/open", listOf(FULL_DISK_ACCESS_SETTINGS_URL), timeoutSeconds = 10)
            if (res.exitCode != 0) error("Failed to open System Settings: ${res.combinedOutput}")
            Unit
        }
    }

    // MARK: - Helpers

    private fun extractAlpineBootFiles(isoPath: String): Pair<String, String> {
        val fileName = isoPath.substringAfterLast("/")
        val base = fileName.substringBeforeLast(".")
        val bootDir = "$vmWorkDir/boot/$base"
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
        val cacheDir = "$vmWorkDir/cache"
        NativeFs.mkdirs(cacheDir)
        val base = isoPath.substringAfterLast("/").substringBeforeLast(".").replace(Regex("[^A-Za-z0-9._-]"), "_")
        val imgPath = "$cacheDir/$base-pkgcache.img"
        val readyPath = "$cacheDir/$base-pkgcache.ready"
        val readyVer = NativeFs.readText(readyPath)?.trim()
        val isWarm = readyVer == PKG_CACHE_VERSION && NativeFs.exists(imgPath) && NativeFs.fileSize(imgPath) >= 16L * 1024L * 1024L
        if (!isWarm) {
            NativeFs.remove(readyPath)
            if (!NativeFs.exists(imgPath) || NativeFs.fileSize(imgPath) < PKG_CACHE_IMAGE_BYTES) {
                NSFileManager.defaultManager.createFileAtPath(imgPath, contents = null, attributes = null)
                val h = NSFileHandle.fileHandleForWritingAtPath(imgPath)
                if (h != null) {
                    h.truncateAtOffset(PKG_CACHE_IMAGE_BYTES.toULong(), error = null)
                    h.closeAndReturnError(null)
                }
            }
        }
        return PackageCacheTarget(imgPath, readyPath, isWarm)
    }

    private fun chooseVmHostName(): String {
        lock.lock()
        val count = activeVms.size
        lock.unlock()
        return if (count == 0) DEFAULT_VM_HOSTNAME else "$DEFAULT_VM_HOSTNAME-${count + 1}"
    }

    private fun buildShareName(partition: DiskPartition): String {
        val raw = (partition.volumeName?.takeIf { it.isNotBlank() } ?: partition.diskName)
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('_')
        return raw.ifBlank { "Ext4_${partition.deviceIdentifier}" }
    }

    private fun createPrivateSessionDir(deviceId: String): String {
        val root = "$vmWorkDir/sessions"
        NativeFs.mkdirs(root)
        val dir = "$root/ext4-$deviceId-${Random.nextLong(100_000L, Long.MAX_VALUE)}"
        NativeFs.mkdirs(dir)
        chmod(dir, 0b111_000_000u)
        return dir
    }

    private suspend fun waitForMdnsResolution(mdnsHost: String, expectedIp: String, timeoutMs: Long, qemuPid: Long): Boolean {
        val deadline = currentEpochMillis() + timeoutMs
        while (currentEpochMillis() < deadline && isQemuPidAlive(qemuPid)) {
            val res = NativeProcess.run("/usr/bin/dscacheutil", listOf("-q", "host", "-a", "name", mdnsHost), timeoutSeconds = 2)
            if (res.exitCode == 0 && res.stdout.contains("ip_address: $expectedIp")) return true
            delay(200.milliseconds)
        }
        return false
    }

    private suspend fun mountSmbInFinder(
        smbHost: String,
        smbUser: String,
        smbPassword: String,
        shareName: String,
        secrets: List<String>,
        qemuPid: Long,
    ): String {
        val encodedShare = shareName.replace(" ", "%20")
        val smbUrl = "smb://$smbHost/$encodedShare"
        val script = "mount volume \"${NativeProcess.escapeAppleScript(smbUrl)}\" " +
            "as user name \"${NativeProcess.escapeAppleScript(smbUser)}\" " +
            "with password \"${NativeProcess.escapeAppleScript(smbPassword)}\"\n"

        var lastError = "Could not mount SMB volume."
        for (attempt in 1..3) {
            currentCoroutineContext().ensureActive()
            val res = NativeProcess.run("/usr/bin/osascript", listOf("-"), stdinBytes = script.encodeToByteArray(), timeoutSeconds = 45)
            if (res.exitCode == 0) {
                val volPath = "/Volumes/$shareName"
                repeat(15) {
                    if (NativeFs.exists(volPath)) return volPath
                    delay(250.milliseconds)
                }
                return volPath
            }
            lastError = NativeProcess.redactSecrets(res.combinedOutput.ifBlank { lastError }, secrets)
            if (attempt < 3 && isQemuPidAlive(qemuPid)) {
                delay(900.milliseconds)
            } else {
                break
            }
        }
        error("Error mounting SMB in Finder: $lastError")
    }

    private suspend fun connectControlSocket(sockPath: String, qemuPid: Long, timeoutSeconds: Int): Int {
        val deadline = currentEpochMillis() + timeoutSeconds * 1000L
        while (currentEpochMillis() < deadline) {
            currentCoroutineContext().ensureActive()
            if (!isQemuPidAlive(qemuPid)) return -1
            if (NativeFs.exists(sockPath)) {
                val fd = connectUnixSocketOnce(sockPath)
                if (fd >= 0) return fd
            }
            delay(200.milliseconds)
        }
        return -1
    }

    private fun connectUnixSocketOnce(sockPath: String): Int =
        NativeProcess.connectUnixDomainSocket(sockPath)

    private fun writeSocketLine(fd: Int, text: String) {
        val bytes = (text + "\n").encodeToByteArray()
        try {
            bytes.usePinned { pinned ->
                var sent = 0
                while (sent < bytes.size) {
                    val n = write(fd, pinned.addressOf(sent), (bytes.size - sent).convert()).toInt()
                    if (n <= 0) break
                    sent += n
                }
            }
        } finally {
            bytes.fill(0)
        }
    }

    private class ByteArrayBuilder {
        private var buf = ByteArray(0)
        fun append(bytes: ByteArray, length: Int) {
            val next = ByteArray(buf.size + length)
            buf.copyInto(next, 0)
            bytes.copyInto(next, buf.size, 0, length)
            buf = next
        }
        fun extractLine(): String? {
            val idx = buf.indexOf('\n'.code.toByte())
            if (idx < 0) return null
            val line = buf.copyOfRange(0, idx).decodeToString()
            buf = if (idx + 1 < buf.size) buf.copyOfRange(idx + 1, buf.size) else ByteArray(0)
            return line
        }
    }

    private fun readSocketLine(fd: Int, buffer: ByteArrayBuilder, timeoutMs: Int): String? {
        buffer.extractLine()?.let { return it }
        val ready = memScoped {
            val pfd = alloc<pollfd>()
            pfd.fd = fd
            pfd.events = POLLIN.convert()
            pfd.revents = 0
            poll(pfd.ptr, 1u, timeoutMs) > 0 && (pfd.revents.toInt() and POLLIN) != 0
        }
        if (!ready) return null
        val tmp = ByteArray(1024)
        val n = tmp.usePinned { pinned -> read(fd, pinned.addressOf(0), tmp.size.convert()).toInt() }
        if (n > 0) {
            buffer.append(tmp, n)
            return buffer.extractLine()
        }
        return null
    }

    private fun isQemuPidAlive(pid: Long): Boolean {
        if (pid <= 1L) return false
        val res = NativeProcess.run("/bin/ps", listOf("-p", pid.toString(), "-o", "comm="), timeoutSeconds = 4)
        return res.exitCode == 0 && res.stdout.contains("qemu", ignoreCase = true)
    }

    private fun readPidFile(path: String): Long? =
        NativeFs.readText(path)?.trim()?.toLongOrNull()

    private fun createDesktopShortcut(shareName: String, volumePath: String): String? {
        val desktop = "${NativeFs.homeDir}/Desktop"
        if (!NativeFs.exists(desktop)) return null
        val link = "$desktop/$shareName (Linux)"
        NativeFs.remove(link)
        val ok = NSFileManager.defaultManager.createSymbolicLinkAtPath(link, withDestinationPath = volumePath, error = null)
        return if (ok) link else null
    }

    private fun removeDesktopShortcut(path: String?) {
        if (!path.isNullOrBlank()) NativeFs.remove(path)
    }

    private fun saveSessionMetadata(p: PersistedVmSession) {
        val props = mutableMapOf(
            "deviceIdentifier" to p.session.deviceIdentifier,
            "rawDeviceNode" to p.session.rawDeviceNode,
            "shareName" to p.session.shareName,
            "volumePath" to p.session.volumePath,
            "smbPort" to p.session.smbPort.toString(),
            "isEncrypted" to p.session.isEncrypted.toString(),
            "isReadOnly" to p.session.isReadOnly.toString(),
            "qemuPid" to p.qemuPid.toString(),
            "ctrlSockPath" to p.ctrlSockPath,
        )
        p.desktopShortcut?.let { props["desktopShortcutPath"] = it }
        NativeFs.writeProperties("${p.sessionDir}/$SESSION_METADATA_FILE", props, "Ext4Silicon active VM session")
    }

    private fun loadSessionMetadata(metaPath: String, sessionDir: String): PersistedVmSession? {
        if (!NativeFs.exists(metaPath)) return null
        val props = NativeFs.readProperties(metaPath)
        val devId = props["deviceIdentifier"]?.takeIf { it.isNotBlank() } ?: return null
        val rawNode = props["rawDeviceNode"]?.takeIf { it.isNotBlank() } ?: return null
        val shareName = props["shareName"]?.takeIf { it.isNotBlank() } ?: return null
        val volumePath = props["volumePath"]?.takeIf { it.isNotBlank() } ?: return null
        val pid = props["qemuPid"]?.toLongOrNull() ?: return null
        val ctrlSock = props["ctrlSockPath"] ?: "$sessionDir/ctrl.sock"
        val shortcut = props["desktopShortcutPath"]?.takeIf { it.isNotBlank() }
        return PersistedVmSession(
            session = MountSession(
                deviceIdentifier = devId,
                rawDeviceNode = rawNode,
                shareName = shareName,
                volumePath = volumePath,
                smbPort = props["smbPort"]?.toIntOrNull() ?: STANDARD_SMB_PORT,
                isEncrypted = props["isEncrypted"]?.toBooleanStrictOrNull() ?: false,
                isReadOnly = props["isReadOnly"]?.toBooleanStrictOrNull() ?: false,
            ),
            qemuPid = pid,
            ctrlSockPath = ctrlSock,
            sessionDir = sessionDir,
            desktopShortcut = shortcut,
        )
    }

    private fun findPersistedSession(deviceId: String): PersistedVmSession? {
        val root = "$vmWorkDir/sessions"
        if (!NativeFs.exists(root)) return null
        for (name in NativeFs.listNames(root)) {
            val dir = "$root/$name"
            val p = loadSessionMetadata("$dir/$SESSION_METADATA_FILE", dir)
            if (p != null && p.session.deviceIdentifier == deviceId) return p
        }
        return null
    }

    private fun generateSessionToken(length: Int): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
        return buildString(length) {
            repeat(length) { append(alphabet[Random.nextInt(alphabet.length)]) }
        }
    }

    private fun buildGuestAgentScript(): String = """
        #!/bin/sh
        set -u
        modprobe virtio_console 2>/dev/null || true
        modprobe ext4 2>/dev/null || true
        modprobe dm-crypt 2>/dev/null || true
        mdev -s

        PORT=""
        for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
          for p in /sys/class/virtio-ports/vport*; do
            if [ -f "${'$'}p/name" ] && [ "${'$'}(cat "${'$'}p/name" 2>/dev/null)" = "ext4silicon.ctrl" ]; then
              CAND="/dev/${'$'}(basename "${'$'}p")"
              if [ -c "${'$'}CAND" ]; then
                PORT="${'$'}CAND"
                break 2
              fi
            fi
          done
          sleep 0.2
        done

        if [ -z "${'$'}PORT" ]; then
          poweroff -f
          exit 1
        fi

        exec 3<>"${'$'}PORT"
        send() { printf '%s\n' "${'$'}1" >&3; }

        send "STATE:BOOTED"

        VM_IP=""
        for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
          VM_IP="${'$'}(ip -4 -o addr show dev eth0 2>/dev/null | awk '{print ${'$'}4}' | cut -d/ -f1 | head -n 1)"
          [ -n "${'$'}VM_IP" ] && break
          sleep 0.3
        done
        [ -n "${'$'}VM_IP" ] && send "STATE:VM_IP=${'$'}VM_IP"

        MODE="PLAIN"
        RO="0"
        SHARE="Ext4"
        HOST_NAME="Ext4Silicon"
        SMB_USER="ext4user"
        SMB_PASS=""

        while IFS= read -r line <&3; do
          line="${'$'}(printf '%s' "${'$'}line" | tr -d '\r')"
          case "${'$'}line" in
            CONFIG_END) break ;;
            MODE=*) MODE="${'$'}{line#MODE=}" ;;
            RO=*) RO="${'$'}{line#RO=}" ;;
            SHARE=*) SHARE="${'$'}{line#SHARE=}" ;;
            HOST_NAME=*) HOST_NAME="${'$'}{line#HOST_NAME=}" ;;
            SMB_USER=*) SMB_USER="${'$'}{line#SMB_USER=}" ;;
            SMB_PASS=*) SMB_PASS="${'$'}{line#SMB_PASS=}" ;;
          esac
        done

        hostname "${'$'}HOST_NAME" 2>/dev/null || true

        ALL_PKGS="cryptsetup samba-server samba-common-tools e2fsprogs avahi"
        CACHE_DEV="/dev/vdd"
        CACHE_MNT="/mnt/pkgcache"
        CACHE_INSTALLED=0

        for i in 1 2 3 4 5; do
          [ -b "${'$'}CACHE_DEV" ] && break
          mdev -s
          sleep 0.1
        done

        if [ -b "${'$'}CACHE_DEV" ]; then
          mkdir -p "${'$'}CACHE_MNT"
          if mount -t ext4 -o ro "${'$'}CACHE_DEV" "${'$'}CACHE_MNT" >/dev/null 2>&1; then
            if [ "${'$'}(cat "${'$'}CACHE_MNT/.ready" 2>/dev/null || true)" = "$PKG_CACHE_VERSION" ] && ls "${'$'}CACHE_MNT/apks/"*.apk >/dev/null 2>&1; then
              send "STATE:INSTALLING_PACKAGES_CACHED"
              if apk add --no-network --cache-dir "${'$'}CACHE_MNT/apks" ${'$'}ALL_PKGS >/tmp/apk.log 2>&1 || \
                 apk add --no-network --no-cache --allow-untrusted "${'$'}CACHE_MNT/apks/"*.apk >/tmp/apk.log 2>&1; then
                CACHE_INSTALLED=1
                send "STATE:CACHE_HIT"
              else
                send "STATE:CACHE_INVALID"
              fi
            fi
            umount "${'$'}CACHE_MNT" >/dev/null 2>&1 || true
          fi
        fi

        if [ "${'$'}CACHE_INSTALLED" != "1" ]; then
          send "STATE:INSTALLING_PACKAGES"
          mkdir -p /tmp/apkcache
          rm -rf /etc/apk/cache
          ln -s /tmp/apkcache /etc/apk/cache
          if ! apk add --cache-dir /tmp/apkcache ${'$'}ALL_PKGS >/tmp/apk.log 2>&1; then
            send "ERROR:apk add failed: ${'$'}(tail -n 2 /tmp/apk.log | tr '\n' ' ')"
            poweroff -f
            exit 1
          fi

          if [ -b "${'$'}CACHE_DEV" ] && [ "${'$'}(cat /sys/block/vdd/ro 2>/dev/null || echo 1)" != "1" ]; then
            if ! ls /tmp/apkcache/*.apk >/dev/null 2>&1; then
              apk fetch --recursive -o /tmp/apkcache ${'$'}ALL_PKGS >/dev/null 2>&1 || true
            fi
            if ls /tmp/apkcache/*.apk >/dev/null 2>&1; then
              if mkfs.ext4 -F -q -L EXT4SILICON_PKGS "${'$'}CACHE_DEV" >/dev/null 2>&1 && \
                 mount -t ext4 "${'$'}CACHE_DEV" "${'$'}CACHE_MNT" >/dev/null 2>&1; then
                mkdir -p "${'$'}CACHE_MNT/apks"
                cp /tmp/apkcache/* "${'$'}CACHE_MNT/apks/" 2>/dev/null || true
                printf '%s\n' "$PKG_CACHE_VERSION" > "${'$'}CACHE_MNT/.ready"
                sync
                umount "${'$'}CACHE_MNT" >/dev/null 2>&1 || true
                send "STATE:CACHE_SAVED"
              fi
            fi
          fi
          rm -rf /tmp/apkcache
        fi
        send "STATE:PACKAGES_OK"

        TARGET_DEV="/dev/vdc"
        for i in 1 2 3 4 5 6 7 8 9 10; do
          [ -b "${'$'}TARGET_DEV" ] && break
          mdev -s
          sleep 0.2
        done
        if [ ! -b "${'$'}TARGET_DEV" ]; then
          send "ERROR:Block device /dev/vdc not found inside Alpine."
          poweroff -f
          exit 1
        fi

        MOUNT_DEV="${'$'}TARGET_DEV"
        if [ "${'$'}MODE" = "LUKS" ]; then
          modprobe dm-crypt 2>/dev/null || true
          modprobe xts 2>/dev/null || true
          modprobe aes_ce_blk 2>/dev/null || true
          modprobe sha256 2>/dev/null || true
          send "NEED_LUKS"
          LUKS_B64=""
          while IFS= read -r line <&3; do
            line="${'$'}(printf '%s' "${'$'}line" | tr -d '\r')"
            case "${'$'}line" in
              LUKS_B64=*) LUKS_B64="${'$'}{line#LUKS_B64=}"; break ;;
            esac
          done
          LUKS_FLAGS=""
          [ "${'$'}RO" = "1" ] && LUKS_FLAGS="--readonly"
          if ! printf '%s' "${'$'}LUKS_B64" | base64 -d | cryptsetup luksOpen ${'$'}LUKS_FLAGS --key-file=- "${'$'}TARGET_DEV" ext4_vol >/tmp/luks.log 2>&1; then
            LUKS_B64=""
            ERR_TXT="${'$'}(cat /tmp/luks.log | tr '\n' ' ' | sed 's/  */ /g')"
            case "${'$'}ERR_TXT" in
              *"No key available with this passphrase"*) send "WRONG_PASSPHRASE" ;;
              *) send "ERROR:cryptsetup luksOpen failed: ${'$'}ERR_TXT" ;;
            esac
            poweroff -f
            exit 2
          fi
          LUKS_B64=""
          MOUNT_DEV="/dev/mapper/ext4_vol"
          send "STATE:LUKS_OPEN"
        fi

        mkdir -p /mnt/share
        MOUNT_OPTS=""
        [ "${'$'}RO" = "1" ] && MOUNT_OPTS="-o ro"
        if ! mount -t ext4 ${'$'}MOUNT_OPTS "${'$'}MOUNT_DEV" /mnt/share >/tmp/mount.log 2>&1; then
          ERR_TXT="${'$'}(tail -n 2 /tmp/mount.log | tr '\n' ' ')"
          send "ERROR:mount ext4 failed: ${'$'}ERR_TXT"
          [ "${'$'}MODE" = "LUKS" ] && cryptsetup luksClose ext4_vol 2>/dev/null || true
          poweroff -f
          exit 3
        fi
        send "STATE:EXT4_MOUNTED"

        mkdir -p /etc/samba /var/log/samba /run/samba /var/lib/samba/private
        cat <<EOF > /etc/samba/smb.conf
        [global]
          workgroup = WORKGROUP
          netbios name = ${'$'}HOST_NAME
          server string = ${'$'}HOST_NAME
          server min protocol = SMB2
          map to guest = never
          vfs objects = fruit streams_xattr
          fruit:metadata = stream
          fruit:posix_rename = yes
          fruit:model = MacPro
          load printers = no
          disable spoolss = yes

        [${'$'}SHARE]
          path = /mnt/share
          valid users = ${'$'}SMB_USER
          force user = root
          read only = ${'$'}( [ "${'$'}RO" = "1" ] && echo yes || echo no )
          browseable = yes
          create mask = 0664
          directory mask = 0775
        EOF

        mkdir -p /etc/avahi/services /run/avahi-daemon
        cat <<EOF > /etc/avahi/avahi-daemon.conf
        [server]
        host-name=${'$'}HOST_NAME
        domain-name=local
        use-ipv4=yes
        use-ipv6=no
        allow-interfaces=eth0
        enable-dbus=no
        ratelimit-interval-usec=1000000
        ratelimit-burst=1000

        [publish]
        publish-addresses=yes
        publish-hinfo=no
        publish-workstation=no
        publish-domain=yes
        EOF
        cat <<EOF > /etc/avahi/services/smb.service
        <?xml version="1.0" standalone='no'?>
        <!DOCTYPE service-group SYSTEM "avahi-service.dtd">
        <service-group>
          <name>${'$'}HOST_NAME</name>
          <service>
            <type>_smb._tcp</type>
            <port>445</port>
          </service>
          <service>
            <type>_device-info._tcp</type>
            <port>0</port>
            <txt-record>model=MacPro7,1@ECOLOR=226,226,224</txt-record>
          </service>
        </service-group>
        EOF
        avahi-daemon --no-drop-root -D 3>&- >/tmp/avahi.log 2>&1 || true

        adduser -D -H -s /sbin/nologin "${'$'}SMB_USER" 2>/dev/null || true
        if ! printf '%s\n%s\n' "${'$'}SMB_PASS" "${'$'}SMB_PASS" | smbpasswd -s -a "${'$'}SMB_USER" >/tmp/smbpasswd.log 2>&1; then
          SMB_PASS=""
          send "ERROR:smbpasswd failed: ${'$'}(cat /tmp/smbpasswd.log | tr '\n' ' ')"
          umount /mnt/share 2>/dev/null || true
          [ "${'$'}MODE" = "LUKS" ] && cryptsetup luksClose ext4_vol 2>/dev/null || true
          poweroff -f
          exit 4
        fi
        smbpasswd -e "${'$'}SMB_USER" >/dev/null 2>&1 || true
        SMB_PASS=""

        smbd --foreground --no-process-group 3>&- >/tmp/smbd.log 2>&1 &
        SMBD_PID=${'$'}!
        SMB_UP=0
        for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
          if ! kill -0 "${'$'}SMBD_PID" 2>/dev/null; then break; fi
          if nc -z 127.0.0.1 445 >/dev/null 2>&1; then SMB_UP=1; break; fi
          sleep 0.25
        done
        if [ "${'$'}SMB_UP" != "1" ]; then
          send "ERROR:smbd failed to start: ${'$'}(tail -n 3 /tmp/smbd.log | tr '\n' ' ')"
          umount /mnt/share 2>/dev/null || true
          [ "${'$'}MODE" = "LUKS" ] && cryptsetup luksClose ext4_vol 2>/dev/null || true
          poweroff -f
          exit 4
        fi
        sleep 0.3

        modprobe virtio_balloon 2>/dev/null || true
        sync
        echo 3 > /proc/sys/vm/drop_caches 2>/dev/null || true
        send "STATE:SMB_READY"

        # Keep fd 3 open so an active app delivers UNMOUNT in <1ms.
        # If the app closes and later reconnects, probe in a subshell before re-opening fd 3
        # so BusyBox ash never exits on ENXIO/EBUSY.
        while true; do
          cmd=""
          if IFS= read -r cmd <&3 2>/dev/null; then
            cmd="${'$'}(printf '%s' "${'$'}cmd" | tr -d '\r')"
            if [ "${'$'}cmd" = "UNMOUNT" ]; then
              killall -9 smbd avahi-daemon 2>/dev/null || kill -9 "${'$'}SMBD_PID" 2>/dev/null || true
              sleep 0.1
              sync
              umount /mnt/share 2>/dev/null || umount -l /mnt/share 2>/dev/null || true
              [ "${'$'}MODE" = "LUKS" ] && DM_UDEV_DISABLE_SYNC=1 cryptsetup luksClose ext4_vol 2>/dev/null || true
              sync
              send "STATE:UNMOUNTED" 2>/dev/null || true
              sleep 0.1
              poweroff -f
              exit 0
            fi
          else
            exec 3<&- 2>/dev/null || true
            sleep 0.2
            if ( : <>"${'$'}PORT" ) 2>/dev/null; then
              exec 3<>"${'$'}PORT"
            fi
          fi
        done
    """.trimIndent() + "\n"

    companion object {
        private val RAW_DEVICE_REGEX = Regex("^/dev/rdisk[0-9]+(s[0-9]+)?$")
        private val QEMU_CANDIDATES = listOf(
            "/opt/homebrew/bin/qemu-system-aarch64",
            "/usr/local/bin/qemu-system-aarch64",
        )
        private const val STANDARD_SMB_PORT = 445
        private const val DEFAULT_VM_HOSTNAME = "Ext4Silicon"
        private const val PKG_CACHE_VERSION = "v2"
        private const val PKG_CACHE_IMAGE_BYTES = 192L * 1024L * 1024L
        private const val SESSION_METADATA_FILE = "session.properties"
        private const val FULL_DISK_ACCESS_SETTINGS_URL =
            "x-apple.systempreferences:com.apple.preference.security?Privacy_AllFiles"
    }
}
