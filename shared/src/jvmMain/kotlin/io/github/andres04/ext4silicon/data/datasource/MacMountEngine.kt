package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.FullDiskAccessRequiredException
import io.github.andres04.ext4silicon.domain.model.InvalidMacAdminPasswordException
import io.github.andres04.ext4silicon.domain.model.MacAdminPasswordRequiredException
import io.github.andres04.ext4silicon.domain.model.MountProgress
import io.github.andres04.ext4silicon.domain.model.MountSession
import io.github.andres04.ext4silicon.domain.model.MountStepKey
import io.github.andres04.ext4silicon.domain.model.PartitionEncryptionProbe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.StandardProtocolFamily
import java.net.URLEncoder
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.SocketChannel
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.util.Base64
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

class MacMountEngine(
    private val vmWorkDir: File = defaultVmWorkDir(),
    private val helperClient: PrivilegedHelperClient = PrivilegedHelperClient(),
) : MountEngine {

    private data class PersistedVmSession(
        val session: MountSession,
        val qemuPid: Long,
        val ctrlSockFile: File,
        val sessionDir: File,
        val desktopShortcut: File?,
    )

    private val activeVms = ConcurrentHashMap<String, PersistedVmSession>()
    private val secureRandom = SecureRandom()

    override suspend fun getActiveSessions(): List<MountSession> = withContext(Dispatchers.IO) {
        val sessionsRoot = File(vmWorkDir, "sessions")
        if (!sessionsRoot.isDirectory) return@withContext emptyList()

        val recovered = mutableListOf<MountSession>()
        val dirs = sessionsRoot.listFiles { f -> f.isDirectory }.orEmpty()
        for (dir in dirs) {
            val metaFile = File(dir, SESSION_METADATA_FILE)
            if (!metaFile.exists()) continue

            val persisted = loadSessionMetadata(metaFile, dir)
            if (persisted == null) {
                dir.deleteRecursively()
                continue
            }

            if (isQemuPidAlive(persisted.qemuPid)) {
                activeVms[persisted.session.deviceIdentifier] = persisted
                recovered.add(persisted.session)
            } else {
                // Clean up stale directory & shortcut left after a reboot or external shutdown
                removeDesktopShortcut(persisted.desktopShortcut)
                dir.deleteRecursively()
            }
        }
        recovered
    }

    override suspend fun probeEncryption(
        partition: DiskPartition,
        macAdminPassword: CharArray?,
    ): Result<PartitionEncryptionProbe> = withContext(Dispatchers.IO) {
        val adminCopy = macAdminPassword?.copyOf()
        try {
            val rawNode = partition.rawDeviceNode
            if (!RAW_DEVICE_REGEX.matches(rawNode)) {
                return@withContext Result.failure(
                    IllegalArgumentException("Ruta de dispositivo no válida: $rawNode"),
                )
            }

            val blockNode = rawNode.replace("/dev/rdisk", "/dev/disk")

            // 1. Try direct unprivileged read first (4096-byte aligned for 4K NVMe enclosures)
            val unprivileged = tryReadRawHeaderDirect(rawNode) ?: tryReadRawHeaderDirect(blockNode)
            if (unprivileged != null) {
                return@withContext Result.success(mapProbeResult(SuperblockHeaderProbe.inspect(unprivileged)))
            }

            // 1b. Packaged /Applications/Ext4Silicon.app mode: use Privileged Helper Daemon + native Touch ID / macOS auth
            if (helperClient.isPackagedAppMode()) {
                helperClient.ensureInstalledAndRunning()
                helperClient.authenticateNative("Inspect ${partition.deviceIdentifier} with Ext4Silicon")
                return@withContext helperClient.probePartition(rawNode)
            }

            // 2. Dev mode fallback: if no password provided yet, try non-interactive sudo (-n) in case a ticket is already cached
            if (adminCopy == null && !hasCachedSudoTicket()) {
                return@withContext Result.failure(
                    MacAdminPasswordRequiredException(
                        "Ingresa tu contraseña de macOS para verificar si ${partition.deviceIdentifier} está encriptada con LUKS o es ext4.",
                    ),
                )
            }

            // 3. Read first 4096 bytes using `sudo -S -p ""` (direct child process inherits Full Disk Access)
            val firstTry = runSudoReadBytes(
                command = listOf("/bin/dd", "if=$rawNode", "bs=4096", "count=1"),
                macAdminPassword = adminCopy,
            )

            val readResult = if (firstTry.exitCode == 0 && firstTry.stdoutBytes.size >= SuperblockHeaderProbe.REQUIRED_BYTES) {
                firstTry
            } else if (isSudoWrongPassword(firstTry.stderr) || isSudoPasswordRequired(firstTry.stderr)) {
                firstTry
            } else {
                val secondTry = runSudoReadBytes(
                    command = listOf("/bin/dd", "if=$blockNode", "bs=4096", "count=1"),
                    macAdminPassword = null,
                )
                if (secondTry.exitCode == 0 && secondTry.stdoutBytes.size >= SuperblockHeaderProbe.REQUIRED_BYTES) {
                    secondTry
                } else {
                    BinaryCommandResult(
                        exitCode = secondTry.exitCode,
                        stdoutBytes = secondTry.stdoutBytes,
                        stderr = "rdisk: ${firstTry.stderr.trim()} | disk: ${secondTry.stderr.trim()}",
                    )
                }
            }

            if (readResult.exitCode != 0) {
                val err = readResult.stderr.trim()
                if (isSudoWrongPassword(err)) {
                    return@withContext Result.failure(InvalidMacAdminPasswordException())
                }
                if (isSudoPasswordRequired(err)) {
                    return@withContext Result.failure(
                        MacAdminPasswordRequiredException(
                            "Ingresa tu contraseña de macOS para verificar ${partition.deviceIdentifier}.",
                        ),
                    )
                }
                if (err.contains("Operation not permitted", ignoreCase = true)) {
                    return@withContext Result.failure(
                        FullDiskAccessRequiredException(deviceNode = rawNode, rawDetails = err),
                    )
                }
                return@withContext Result.failure(
                    IOException("No se pudo leer la cabecera de $rawNode: ${err.ifBlank { "error de permisos" }}"),
                )
            }

            val bytes = readResult.stdoutBytes
            if (bytes.size < SuperblockHeaderProbe.REQUIRED_BYTES) {
                return@withContext Result.failure(
                    IOException(
                        "Lectura incompleta de $rawNode (solo ${bytes.size} bytes recibidos). " +
                            "Verifica si otra partición del disco bloquea el acceso o si macOS requiere Acceso total al disco.",
                    ),
                )
            }
            val probe = SuperblockHeaderProbe.inspect(bytes)
            if (probe is SuperblockProbeResult.NoMatch) {
                val headHex = bytes.take(8).joinToString("") { "%02x".format(it) }
                val ext4Hex = "%02x%02x".format(bytes[1080], bytes[1081])
                return@withContext Result.failure(
                    IllegalStateException(
                        "No se encontró firma ext4 (0x53ef) ni cabecera LUKS en $rawNode " +
                            "(leídos ${bytes.size} B; inicio=0x$headHex, offset 0x438=0x$ext4Hex).",
                    ),
                )
            }
            Result.success(mapProbeResult(probe))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            adminCopy?.fill('\u0000')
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
        val adminCopy = macAdminPassword?.copyOf()
        val smbPassword = generateSessionPassword()
        val secrets = buildList {
            if (passphraseCopy != null && passphraseCopy.isNotEmpty()) add(String(passphraseCopy))
            if (adminCopy != null && adminCopy.isNotEmpty()) add(String(adminCopy))
            add(smbPassword)
        }

        var controlChannel: SocketChannel? = null
        var sessionDir: File? = null
        var pidFile: File? = null
        var keepVmRunning = false

        try {
            // If this partition already has a live mounted session, re-open Finder immediately
            val existing = activeVms[partition.deviceIdentifier]
            if (existing != null && isQemuPidAlive(existing.qemuPid) && File(existing.session.volumePath).exists()) {
                openInFinder(existing.session.volumePath)
                onProgress(MountProgress.Mounted(existing.session))
                return@withContext
            }

            val rawNode = partition.rawDeviceNode
            if (!RAW_DEVICE_REGEX.matches(rawNode)) {
                onProgress(MountProgress.Failed("Ruta de dispositivo no válida: $rawNode"))
                return@withContext
            }

            val isoFile = File(alpineIsoPath)
            if (!isoFile.exists() || isoFile.length() == 0L) {
                onProgress(MountProgress.Failed("No se encontró la imagen Alpine ISO en $alpineIsoPath"))
                return@withContext
            }

            val qemuBinary = MacQemuManager.findQemuBinary()
            if (qemuBinary == null) {
                onProgress(
                    MountProgress.Failed(
                        message = "QEMU (qemu-system-aarch64) aún no está instalado. Instálalo desde el asistente de entorno.",
                        requiresQemuInstall = true,
                    ),
                )
                return@withContext
            }

            val usePrivilegedHelper = helperClient.isPackagedAppMode()
            if (usePrivilegedHelper) {
                helperClient.ensureInstalledAndRunning()
                helperClient.authenticateNative("Mount ${partition.deviceIdentifier} with Ext4Silicon")
            } else {
                // Dev mode: ensure sudo credentials are ready before launching QEMU
                if (adminCopy == null && !hasCachedSudoTicket()) {
                    onProgress(
                        MountProgress.MacAdminPasswordRequired(
                            "Ingresa tu contraseña de macOS para iniciar la microVM con acceso a ${partition.deviceIdentifier}.",
                        ),
                    )
                    return@withContext
                }
                if (adminCopy != null) {
                    val authError = primeSudoTicket(adminCopy)
                    if (authError != null) {
                        onProgress(MountProgress.InvalidMacAdminPassword(authError))
                        return@withContext
                    }
                }
            }

            val isEncrypted = passphraseCopy != null
            val isReadOnly = partition.isInternal
            val totalMountSteps = if (isEncrypted) 10 else 9
            var currentMountStep = 0
            suspend fun emitMountStep(detail: String, key: MountStepKey, arg: String = "") {
                currentMountStep += 1
                onProgress(
                    MountProgress.Step(
                        detail = detail,
                        key = key,
                        arg = arg,
                        stepNumber = currentMountStep,
                        totalSteps = totalMountSteps,
                    ),
                )
            }

            // Only clean up truly orphaned VMs that aren't tracked as an active mounted session
            if (usePrivilegedHelper) {
                helperClient.cleanupOrphan(rawNode)
            } else {
                cleanupUntrackedOrphanQemu(rawNode, onProgress)
            }

            emitMountStep("Preparing Alpine kernel and initramfs (aarch64)...", MountStepKey.PREPARING_KERNEL)
            val (kernelFile, initramfsFile) = extractAlpineBootFiles(isoFile)

            val shareName = buildShareName(partition)
            val smbPort = STANDARD_SMB_PORT
            // Use a fresh ephemeral username per mount session so macOS NetFS never collides
            // with cached SMB credentials/sessions from an earlier VM on the same vmnet IP.
            val smbUser = "ext4_${generateSessionToken(6)}"

            emitMountStep("Building Alpine overlay and virtio-serial channel...", MountStepKey.BUILDING_OVERLAY)
            sessionDir = createPrivateSessionDir(partition.deviceIdentifier)
            val ovlDir = File(sessionDir, "ovl").apply { mkdirs() }
            val apkovlFile = File(ovlDir, "ext4silicon.apkovl.tar.gz")
            pidFile = File(sessionDir, "qemu.pid")
            val qemuLogFile = File(sessionDir, "qemu.log")
            val ctrlSockFile = File(sessionDir, "ctrl.sock")
            ApkovlBuilder.buildOverlayArchive(
                targetTarGz = apkovlFile,
                guestAgentScript = buildGuestAgentScript(),
            )

            val targetDriveSpec = buildString {
                append("file=$rawNode,format=raw,if=virtio,cache=none")
                if (isReadOnly) append(",readonly=on")
            }

            // Launch QEMU detached (-daemonize) as the server on ctrl.sock (server=on,wait=off)
            // so closing Ext4Silicon NEVER kills the running Alpine VM or unmounts Finder,
            // and reopening Ext4Silicon can cleanly re-attach and send UNMOUNT over ctrl.sock!
            val qemuArgs = listOf(
                qemuBinary.absolutePath,
                "-daemonize",
                "-pidfile", pidFile.absolutePath,
                "-M", "virt,highmem=on",
                "-accel", "hvf",
                "-cpu", "host",
                "-smp", "2",
                "-m", "2048",
                "-display", "none",
                "-serial", "file:${qemuLogFile.absolutePath}",
                "-kernel", kernelFile.absolutePath,
                "-initrd", initramfsFile.absolutePath,
                "-append",
                "console=ttyAMA0 alpine_dev=vda:iso9660 modloop=/boot/modloop-virt modules=loop,squashfs,iso9660,virtio_blk,virtio_net,virtio_console,virtio_balloon,af_packet,ext4,dm_crypt",
                "-drive", "file=${isoFile.absolutePath},format=raw,readonly=on,if=virtio",
                "-drive", "file=fat:ro:${ovlDir.absolutePath},format=raw,if=virtio,readonly=on",
                "-drive", targetDriveSpec,
                "-netdev", "vmnet-shared,id=net0",
                "-device", "virtio-net-pci,netdev=net0",
                "-device", "virtio-balloon-pci,free-page-reporting=on",
                "-device", "virtio-serial-pci",
                "-chardev", "socket,id=ctrl,path=${ctrlSockFile.absolutePath},server=on,wait=off",
                "-device", "virtserialport,chardev=ctrl,name=ext4silicon.ctrl",
            )

            val currentUser = System.getProperty("user.name").orEmpty()
            val launchShell = buildString {
                append(qemuArgs.joinToString(" ") { shellQuote(it) })
                append(" && /usr/sbin/chown ")
                append(shellQuote(currentUser))
                append(" ")
                append(shellQuote(ctrlSockFile.absolutePath))
                append(" ")
                append(shellQuote(pidFile.absolutePath))
                append(" && /bin/chmod 600 ")
                append(shellQuote(ctrlSockFile.absolutePath))
            }

            emitMountStep("Starting persistent Alpine microVM (QEMU HVF)...", MountStepKey.STARTING_VM)
            val qemuPid: Long = if (usePrivilegedHelper) {
                val helperLaunch = helperClient.launchQemu(
                    qemuBinary = qemuBinary.absolutePath,
                    kernelPath = kernelFile.absolutePath,
                    initramfsPath = initramfsFile.absolutePath,
                    isoPath = isoFile.absolutePath,
                    ovlDir = ovlDir.absolutePath,
                    deviceNode = rawNode,
                    readOnly = isReadOnly,
                    ctrlSockPath = ctrlSockFile.absolutePath,
                    pidFilePath = pidFile.absolutePath,
                    logFilePath = qemuLogFile.absolutePath,
                )
                if (helperLaunch.pid == null) {
                    val safeErr = redactSecrets(helperLaunch.error ?: "Privileged helper failed to launch QEMU", secrets)
                    onProgress(
                        MountProgress.Failed(
                            message = "Error starting Alpine microVM: $safeErr",
                            requiresFullDiskAccess = helperLaunch.requiresFullDiskAccess,
                        ),
                    )
                    return@withContext
                }
                helperLaunch.pid
            } else {
                val launchResult = runCommand(
                    command = listOf("/usr/bin/sudo", "-n", "/bin/sh", "-c", launchShell),
                    timeoutSeconds = 20,
                )
                if (launchResult.exitCode != 0) {
                    val safeErr = redactSecrets(launchResult.combinedOutput.ifBlank { "code ${launchResult.exitCode}" }, secrets)
                    onProgress(
                        MountProgress.Failed(
                            message = "Error starting Alpine microVM: $safeErr",
                            requiresFullDiskAccess = safeErr.contains("Operation not permitted", ignoreCase = true),
                        ),
                    )
                    return@withContext
                }
                readPidFile(pidFile) ?: -1L
            }

            if (qemuPid <= 1L || !isQemuPidAlive(qemuPid)) {
                val logTail = readLogTail(qemuLogFile, secrets)
                onProgress(
                    MountProgress.Failed(
                        "Alpine microVM stopped on startup.${if (logTail.isNotBlank()) " ($logTail)" else ""}",
                    ),
                )
                return@withContext
            }

            // Connect to QEMU's ctrl.sock
            val channel = connectControlSocket(ctrlSockFile, qemuPid, timeoutSeconds = 15)
            if (channel == null) {
                val logTail = readLogTail(qemuLogFile, secrets)
                onProgress(
                    MountProgress.Failed(
                        "No se pudo conectar al canal de control de Alpine.${if (logTail.isNotBlank()) " ($logTail)" else ""}",
                    ),
                )
                return@withContext
            }
            controlChannel = channel
            channel.configureBlocking(false)
            val ctrlLineReader = NonBlockingLineReader(channel)

            // Drive the guest agent handshake over virtio-serial
            var smbReady = false
            var vmHostIp: String? = null
            val handshakeDeadline = System.currentTimeMillis() + 90_000L
            while (System.currentTimeMillis() < handshakeDeadline) {
                currentCoroutineContext().ensureActive()
                if (!isQemuPidAlive(qemuPid)) break

                val line = ctrlLineReader.readLine(timeoutMs = 500) ?: continue
                val msg = line.trim()
                if (msg.isEmpty()) continue

                when {
                    msg == "STATE:BOOTED" -> {
                        emitMountStep("Alpine booted — sending session configuration...", MountStepKey.VM_STARTED_SENDING_CONFIG)
                        writeChannelLine(channel, "MODE=${if (isEncrypted) "LUKS" else "PLAIN"}")
                        writeChannelLine(channel, "RO=${if (isReadOnly) "1" else "0"}")
                        writeChannelLine(channel, "SHARE=$shareName")
                        writeChannelLine(channel, "SMB_USER=$smbUser")
                        writeChannelLine(channel, "SMB_PASS=$smbPassword")
                        writeChannelLine(channel, "CONFIG_END")
                    }

                    msg.startsWith("STATE:VM_IP=") -> {
                        vmHostIp = msg.removePrefix("STATE:VM_IP=").trim().takeIf { it.isNotBlank() }
                    }

                    msg == "STATE:INSTALLING_PACKAGES" -> {
                        emitMountStep("Installing cryptsetup, e2fsprogs, and samba in Alpine...", MountStepKey.INSTALLING_ALPINE_TOOLS)
                    }

                    msg == "STATE:PACKAGES_OK" -> {
                        if (isEncrypted) {
                            emitMountStep("Tools ready — unlocking encrypted drive...", MountStepKey.OPENING_LUKS)
                        } else {
                            emitMountStep("Tools ready — mounting ext4...", MountStepKey.MOUNTING_EXT4)
                        }
                    }

                    msg == "NEED_LUKS" -> {
                        val passBytes = passphraseCopy?.let { String(it).toByteArray(StandardCharsets.UTF_8) } ?: ByteArray(0)
                        try {
                            val b64 = Base64.getEncoder().encodeToString(passBytes)
                            writeChannelLine(channel, "LUKS_B64=$b64")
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
                        emitMountStep("Drive unlocked — mounting ext4 filesystem...", MountStepKey.LUKS_UNLOCKED_MOUNTING_EXT4)
                    }

                    msg == "STATE:EXT4_MOUNTED" -> {
                        emitMountStep("ext4 mounted — starting local SMB server...", MountStepKey.EXT4_MOUNTED_STARTING_SMB)
                    }

                    msg == "STATE:SMB_READY" -> {
                        val targetHost = vmHostIp ?: "192.168.64.2"
                        emitMountStep("SMB ready at $targetHost:$smbPort — connecting Finder...", MountStepKey.SMB_READY_CONNECTING_FINDER, "$targetHost:$smbPort")
                        smbReady = true
                        break
                    }

                    msg.startsWith("ERROR:") -> {
                        val err = redactSecrets(msg.removePrefix("ERROR:").trim(), secrets)
                        onProgress(MountProgress.Failed("Error en Alpine: $err"))
                        return@withContext
                    }
                }
            }

            if (!smbReady) {
                val logTail = readLogTail(qemuLogFile, secrets)
                onProgress(
                    MountProgress.Failed(
                        "La microVM Alpine no completó el montaje SMB a tiempo.${if (logTail.isNotBlank()) " ($logTail)" else ""}",
                    ),
                )
                return@withContext
            }

            val resolvedHost = vmHostIp
            if (resolvedHost == null) {
                onProgress(MountProgress.Failed("Alpine microVM did not obtain an IP address on vmnet-shared."))
                return@withContext
            }

            // Best-effort quick TCP probe: packaged macOS .app bundles may have direct JVM sockets
            // to 192.168.x.x blocked by macOS Local Network Privacy even while Finder/NetFS can
            // connect freely and Alpine already verified `nc -z 127.0.0.1 445` before STATE:SMB_READY.
            waitForTcpPort(resolvedHost, smbPort, timeoutSeconds = 2) { isQemuPidAlive(qemuPid) }

            emitMountStep("Mounting smb://$resolvedHost/$shareName in macOS...", MountStepKey.MOUNTING_SMB_IN_MACOS, "smb://$resolvedHost/$shareName")
            val volumePath = mountSmbInFinder(
                smbHost = resolvedHost,
                smbUser = smbUser,
                smbPassword = smbPassword,
                smbPort = smbPort,
                shareName = shareName,
                secrets = secrets,
                isQemuAlive = { isQemuPidAlive(qemuPid) },
            )

            // Disconnect our setup socket cleanly; QEMU keeps listening on ctrl.sock for future UNMOUNT!
            runCatching { channel.close() }
            controlChannel = null

            val session = MountSession(
                deviceIdentifier = partition.deviceIdentifier,
                rawDeviceNode = rawNode,
                shareName = shareName,
                volumePath = volumePath,
                smbPort = smbPort,
                isEncrypted = isEncrypted,
                isReadOnly = isReadOnly,
            )
            val desktopShortcut = createDesktopShortcut(shareName, volumePath)
            val persisted = PersistedVmSession(
                session = session,
                qemuPid = qemuPid,
                ctrlSockFile = ctrlSockFile,
                sessionDir = sessionDir,
                desktopShortcut = desktopShortcut,
            )
            saveSessionMetadata(persisted)
            activeVms[partition.deviceIdentifier] = persisted
            keepVmRunning = true

            openInFinder(volumePath)
            onProgress(MountProgress.Mounted(session))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onProgress(
                MountProgress.Failed(
                    message = redactSecrets(e.message ?: "No se pudo montar la partición.", secrets),
                    requiresFullDiskAccess = e.message.orEmpty().contains("Operation not permitted", ignoreCase = true),
                ),
            )
        } finally {
            passphraseCopy?.fill('\u0000')
            luksPassphrase?.fill('\u0000')
            adminCopy?.fill('\u0000')
            macAdminPassword?.fill('\u0000')
            runCatching { controlChannel?.close() }
            if (!keepVmRunning) {
                val qemuPid = readPidFile(pidFile)
                if (qemuPid != null && isQemuPidAlive(qemuPid)) {
                    terminateQemuByPid(qemuPid)
                }
                sessionDir?.deleteRecursively()
            }
        }
    }

    override suspend fun unmountPartition(
        session: MountSession,
        onProgress: suspend (MountProgress) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val totalUnmountSteps = 2
        onProgress(
            MountProgress.Unmounting(
                detail = "Unmounting ${session.volumePath} in macOS...",
                key = MountStepKey.UNMOUNTING_MACOS_VOLUME,
                arg = session.volumePath,
                stepNumber = 1,
                totalSteps = totalUnmountSteps,
            ),
        )
        val volumeDir = File(session.volumePath)
        if (volumeDir.exists()) {
            val unmountResult = runCommand(
                command = listOf("/usr/sbin/diskutil", "unmount", session.volumePath),
                timeoutSeconds = 20,
            )
            if (unmountResult.exitCode != 0) {
                onProgress(
                    MountProgress.Failed(
                        message = "Volume ${session.shareName} is busy: ${unmountResult.combinedOutput.trim()}",
                        isVolumeBusy = true,
                    ),
                )
                return@withContext
            }
        }

        // Ensure we find the persisted session even if Ext4Silicon was restarted since mounting
        val persisted = activeVms.remove(session.deviceIdentifier)
            ?: findPersistedSessionByDevice(session.deviceIdentifier)

        if (persisted != null) {
            onProgress(
                MountProgress.Unmounting(
                    detail = "Unmounting ext4, closing encrypted volume, and shutting down Alpine...",
                    key = MountStepKey.UNMOUNTING_EXT4_AND_SHUTTING_DOWN,
                    stepNumber = 2,
                    totalSteps = totalUnmountSteps,
                ),
            )
            if (isQemuPidAlive(persisted.qemuPid)) {
                // Reconnect cleanly to QEMU's ctrl.sock (no sudo needed — owned by user!)
                runCatching {
                    SocketChannel.open(StandardProtocolFamily.UNIX).use { channel ->
                        channel.connect(UnixDomainSocketAddress.of(persisted.ctrlSockFile.toPath()))
                        channel.configureBlocking(false)
                        val reader = NonBlockingLineReader(channel)
                        writeChannelLine(channel, "UNMOUNT")
                        val deadline = System.currentTimeMillis() + 12_000L
                        while (System.currentTimeMillis() < deadline && isQemuPidAlive(persisted.qemuPid)) {
                            val line = reader.readLine(timeoutMs = 300) ?: continue
                            if (line.trim() == "STATE:UNMOUNTED") break
                        }
                    }
                }

                // Wait briefly for Alpine's poweroff -f to terminate QEMU
                repeat(20) {
                    if (!isQemuPidAlive(persisted.qemuPid)) return@repeat
                    delay(250.milliseconds)
                }

                if (isQemuPidAlive(persisted.qemuPid)) {
                    terminateQemuByPid(persisted.qemuPid)
                }
            }
            removeDesktopShortcut(persisted.desktopShortcut)
            persisted.sessionDir.deleteRecursively()
        }

        onProgress(MountProgress.Unmounted)
    }

    override suspend fun openInFinder(volumePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val openResult = runCommand(listOf("/usr/bin/open", volumePath), timeoutSeconds = 10)
            if (openResult.exitCode != 0) {
                throw IOException("No se pudo abrir Finder en $volumePath: ${openResult.combinedOutput.trim()}")
            }
            runCommand(
                listOf("/usr/bin/osascript", "-e", "tell application \"Finder\" to activate"),
                timeoutSeconds = 5,
            )
            Unit
        }
    }

    override suspend fun openFullDiskAccessSettings(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val result = runCommand(
                listOf("/usr/bin/open", FULL_DISK_ACCESS_SETTINGS_URL),
                timeoutSeconds = 10,
            )
            if (result.exitCode != 0) {
                throw IOException("No se pudo abrir Ajustes del Sistema: ${result.combinedOutput.trim()}")
            }
            Unit
        }
    }

    private fun saveSessionMetadata(persisted: PersistedVmSession) {
        val props = Properties().apply {
            setProperty("deviceIdentifier", persisted.session.deviceIdentifier)
            setProperty("rawDeviceNode", persisted.session.rawDeviceNode)
            setProperty("shareName", persisted.session.shareName)
            setProperty("volumePath", persisted.session.volumePath)
            setProperty("smbPort", persisted.session.smbPort.toString())
            setProperty("isEncrypted", persisted.session.isEncrypted.toString())
            setProperty("isReadOnly", persisted.session.isReadOnly.toString())
            setProperty("qemuPid", persisted.qemuPid.toString())
            setProperty("ctrlSockPath", persisted.ctrlSockFile.absolutePath)
            persisted.desktopShortcut?.let { setProperty("desktopShortcutPath", it.absolutePath) }
        }
        val metaFile = File(persisted.sessionDir, SESSION_METADATA_FILE)
        FileOutputStream(metaFile).use { out ->
            props.store(out, "Ext4Silicon active VM session (non-sensitive metadata)")
        }
    }

    private fun loadSessionMetadata(metaFile: File, sessionDir: File): PersistedVmSession? {
        return runCatching {
            val props = Properties()
            FileInputStream(metaFile).use { props.load(it) }
            val deviceId = props.getProperty("deviceIdentifier")?.takeIf { it.isNotBlank() } ?: return null
            val rawNode = props.getProperty("rawDeviceNode")?.takeIf { it.isNotBlank() } ?: return null
            val shareName = props.getProperty("shareName")?.takeIf { it.isNotBlank() } ?: return null
            val volumePath = props.getProperty("volumePath")?.takeIf { it.isNotBlank() } ?: return null
            val smbPort = props.getProperty("smbPort")?.toIntOrNull() ?: STANDARD_SMB_PORT
            val isEncrypted = props.getProperty("isEncrypted")?.toBooleanStrictOrNull() ?: false
            val isReadOnly = props.getProperty("isReadOnly")?.toBooleanStrictOrNull() ?: false
            val qemuPid = props.getProperty("qemuPid")?.toLongOrNull() ?: return null
            val ctrlSock = File(props.getProperty("ctrlSockPath") ?: File(sessionDir, "ctrl.sock").absolutePath)
            val shortcut = props.getProperty("desktopShortcutPath")?.takeIf { it.isNotBlank() }?.let { File(it) }

            PersistedVmSession(
                session = MountSession(
                    deviceIdentifier = deviceId,
                    rawDeviceNode = rawNode,
                    shareName = shareName,
                    volumePath = volumePath,
                    smbPort = smbPort,
                    isEncrypted = isEncrypted,
                    isReadOnly = isReadOnly,
                ),
                qemuPid = qemuPid,
                ctrlSockFile = ctrlSock,
                sessionDir = sessionDir,
                desktopShortcut = shortcut,
            )
        }.getOrNull()
    }

    private fun findPersistedSessionByDevice(deviceId: String): PersistedVmSession? {
        val sessionsRoot = File(vmWorkDir, "sessions")
        if (!sessionsRoot.isDirectory) return null
        return sessionsRoot.listFiles { f -> f.isDirectory }.orEmpty().firstNotNullOfOrNull { dir ->
            val metaFile = File(dir, SESSION_METADATA_FILE)
            if (!metaFile.exists()) return@firstNotNullOfOrNull null
            loadSessionMetadata(metaFile, dir)?.takeIf { it.session.deviceIdentifier == deviceId }
        }
    }

    private fun isQemuPidAlive(pid: Long): Boolean {
        val result = runCatching {
            runCommand(listOf("/bin/ps", "-p", pid.toString(), "-o", "comm="), timeoutSeconds = 4)
        }.getOrNull() ?: return false
        return result.exitCode == 0 && result.stdout.contains("qemu", ignoreCase = true)
    }

    private fun readPidFile(pidFile: File?): Long? {
        return pidFile?.takeIf { it.exists() }?.runCatching {
            readText(StandardCharsets.UTF_8).trim().toLongOrNull()
        }?.getOrNull()
    }

    private fun readLogTail(logFile: File, secrets: List<String>): String {
        if (!logFile.exists()) return ""
        return runCatching {
            val lines = logFile.readLines(StandardCharsets.UTF_8)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .takeLast(6)
            redactSecrets(lines.joinToString(" | "), secrets)
        }.getOrDefault("")
    }

    private suspend fun connectControlSocket(
        ctrlSockFile: File,
        qemuPid: Long,
        timeoutSeconds: Int,
    ): SocketChannel? = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + timeoutSeconds * 1000L
        while (System.currentTimeMillis() < deadline) {
            currentCoroutineContext().ensureActive()
            if (!isQemuPidAlive(qemuPid)) return@withContext null
            if (ctrlSockFile.exists()) {
                val connected = runCatching {
                    val ch = SocketChannel.open(StandardProtocolFamily.UNIX)
                    ch.connect(UnixDomainSocketAddress.of(ctrlSockFile.toPath()))
                    ch
                }.getOrNull()
                if (connected != null) return@withContext connected
            }
            delay(150.milliseconds)
        }
        null
    }

    private suspend fun cleanupUntrackedOrphanQemu(
        rawNode: String,
        onProgress: suspend (MountProgress) -> Unit,
    ) {
        val trackedPids = activeVms.values.map { it.qemuPid }.toSet()
        val psResult = runCatching {
            runCommand(listOf("/bin/ps", "-eo", "pid=,args="), timeoutSeconds = 10)
        }.getOrNull() ?: return

        val orphanPids = psResult.stdout.lineSequence()
            .map { it.trim() }
            .filter { line ->
                line.contains("qemu-system-aarch64") &&
                    line.contains(".ext4silicon/vm/") &&
                    line.contains("file=$rawNode")
            }
            .mapNotNull { line -> line.substringBefore(' ').toLongOrNull() }
            .filter { it !in trackedPids }
            .toList()

        if (orphanPids.isEmpty()) return

        onProgress(MountProgress.Step("Closing orphan session holding $rawNode...", MountStepKey.CLEANING_ORPHAN_SESSION, rawNode))
        for (pid in orphanPids) {
            terminateQemuByPid(pid)
        }
    }

    private suspend fun terminateQemuByPid(qemuPid: Long) {
        if (helperClient.isPackagedAppMode() && helperClient.isDaemonReachable()) {
            helperClient.killQemu(qemuPid)
            return
        }
        runCatching {
            runCommand(listOf("/usr/bin/sudo", "-n", "/bin/kill", "-TERM", qemuPid.toString()), timeoutSeconds = 5)
        }
        repeat(12) {
            if (!isQemuPidAlive(qemuPid)) return
            delay(250.milliseconds)
        }
        runCatching {
            runCommand(listOf("/usr/bin/sudo", "-n", "/bin/kill", "-KILL", qemuPid.toString()), timeoutSeconds = 5)
        }
    }

    private suspend fun writeChannelLine(channel: SocketChannel, text: String) {
        val bytes = (text + "\n").toByteArray(StandardCharsets.UTF_8)
        val buffer = ByteBuffer.wrap(bytes)
        try {
            val deadline = System.currentTimeMillis() + 5_000L
            while (buffer.hasRemaining() && System.currentTimeMillis() < deadline) {
                currentCoroutineContext().ensureActive()
                val written = channel.write(buffer)
                if (written == 0) {
                    delay(25.milliseconds)
                }
            }
        } finally {
            bytes.fill(0)
        }
    }

    private class NonBlockingLineReader(
        private val channel: SocketChannel,
    ) {
        private val pending = ByteArrayOutputStream()
        private val readBuf = ByteBuffer.allocate(1024)

        suspend fun readLine(timeoutMs: Long): String? {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                extractNextLine()?.let { return it }
                currentCoroutineContext().ensureActive()
                readBuf.clear()
                val n = channel.read(readBuf)
                if (n > 0) {
                    pending.write(readBuf.array(), 0, n)
                    extractNextLine()?.let { return it }
                } else if (n < 0) {
                    return null
                } else {
                    delay(40.milliseconds)
                }
            }
            return extractNextLine()
        }

        private fun extractNextLine(): String? {
            val raw = pending.toByteArray()
            val nlIndex = raw.indexOf('\n'.code.toByte())
            if (nlIndex < 0) return null
            val line = String(raw, 0, nlIndex, StandardCharsets.UTF_8)
            pending.reset()
            if (nlIndex + 1 < raw.size) {
                pending.write(raw, nlIndex + 1, raw.size - nlIndex - 1)
            }
            return line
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
          echo "No virtio-serial control port found" > /dev/ttyAMA0
          poweroff -f
          exit 1
        fi

        exec 3<>"${'$'}PORT"
        send() {
          printf '%s\n' "${'$'}1" >&3
        }

        send "STATE:BOOTED"

        VM_IP=""
        for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
          VM_IP="${'$'}(ip -4 -o addr show dev eth0 2>/dev/null | awk '{print ${'$'}4}' | cut -d/ -f1 | head -n 1)"
          [ -n "${'$'}VM_IP" ] && break
          sleep 0.3
        done
        if [ -n "${'$'}VM_IP" ]; then
          send "STATE:VM_IP=${'$'}VM_IP"
        fi

        MODE="PLAIN"
        RO="0"
        SHARE="Ext4"
        SMB_USER="ext4user"
        SMB_PASS=""

        while IFS= read -r line <&3; do
          line="${'$'}(printf '%s' "${'$'}line" | tr -d '\r')"
          case "${'$'}line" in
            CONFIG_END) break ;;
            MODE=*) MODE="${'$'}{line#MODE=}" ;;
            RO=*) RO="${'$'}{line#RO=}" ;;
            SHARE=*) SHARE="${'$'}{line#SHARE=}" ;;
            SMB_USER=*) SMB_USER="${'$'}{line#SMB_USER=}" ;;
            SMB_PASS=*) SMB_PASS="${'$'}{line#SMB_PASS=}" ;;
          esac
        done

        send "STATE:INSTALLING_PACKAGES"
        PKGS="samba-server samba-common-tools e2fsprogs"
        [ "${'$'}MODE" = "LUKS" ] && PKGS="cryptsetup ${'$'}PKGS"
        if ! apk add --no-cache ${'$'}PKGS >/tmp/apk.log 2>&1; then
          send "ERROR:apk add fallo: ${'$'}(tail -n 2 /tmp/apk.log | tr '\n' ' ')"
          poweroff -f
          exit 1
        fi
        send "STATE:PACKAGES_OK"

        TARGET_DEV="/dev/vdc"
        for i in 1 2 3 4 5 6 7 8 9 10; do
          [ -b "${'$'}TARGET_DEV" ] && break
          mdev -s
          sleep 0.2
        done
        if [ ! -b "${'$'}TARGET_DEV" ]; then
          send "ERROR:No se encontro el dispositivo de bloque /dev/vdc dentro de Alpine."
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
              LUKS_B64=*)
                LUKS_B64="${'$'}{line#LUKS_B64=}"
                break
                ;;
            esac
          done
          LUKS_FLAGS=""
          [ "${'$'}RO" = "1" ] && LUKS_FLAGS="--readonly"
          if ! printf '%s' "${'$'}LUKS_B64" | base64 -d | cryptsetup luksOpen ${'$'}LUKS_FLAGS --key-file=- "${'$'}TARGET_DEV" ext4_vol >/tmp/luks.log 2>&1; then
            LUKS_B64=""
            ERR_TXT="${'$'}(cat /tmp/luks.log | tr '\n' ' ' | sed 's/  */ /g')"
            case "${'$'}ERR_TXT" in
              *"No key available with this passphrase"*)
                send "WRONG_PASSPHRASE"
                ;;
              *)
                send "ERROR:cryptsetup luksOpen fallo: ${'$'}ERR_TXT"
                ;;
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
          send "ERROR:mount ext4 fallo: ${'$'}ERR_TXT"
          [ "${'$'}MODE" = "LUKS" ] && cryptsetup luksClose ext4_vol 2>/dev/null || true
          poweroff -f
          exit 3
        fi
        send "STATE:EXT4_MOUNTED"

        mkdir -p /etc/samba /var/log/samba /run/samba /var/lib/samba/private
        cat <<EOF > /etc/samba/smb.conf
        [global]
          workgroup = WORKGROUP
          server min protocol = SMB2
          map to guest = never
          vfs objects = fruit streams_xattr
          fruit:metadata = stream
          fruit:posix_rename = yes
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

        adduser -D -H -s /sbin/nologin "${'$'}SMB_USER" 2>/dev/null || true
        if ! printf '%s\n%s\n' "${'$'}SMB_PASS" "${'$'}SMB_PASS" | smbpasswd -s -a "${'$'}SMB_USER" >/tmp/smbpasswd.log 2>&1; then
          SMB_PASS=""
          send "ERROR:smbpasswd fallo: ${'$'}(cat /tmp/smbpasswd.log | tr '\n' ' ')"
          umount /mnt/share 2>/dev/null || true
          [ "${'$'}MODE" = "LUKS" ] && cryptsetup luksClose ext4_vol 2>/dev/null || true
          poweroff -f
          exit 4
        fi
        smbpasswd -e "${'$'}SMB_USER" >/dev/null 2>&1 || true
        SMB_PASS=""

        smbd --foreground --no-process-group >/tmp/smbd.log 2>&1 &
        SMBD_PID=${'$'}!
        SMB_UP=0
        for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
          if ! kill -0 "${'$'}SMBD_PID" 2>/dev/null; then
            break
          fi
          if nc -z 127.0.0.1 445 >/dev/null 2>&1; then
            SMB_UP=1
            break
          fi
          sleep 0.25
        done
        if [ "${'$'}SMB_UP" != "1" ]; then
          send "ERROR:smbd no pudo iniciar: ${'$'}(tail -n 3 /tmp/smbd.log | tr '\n' ' ')"
          umount /mnt/share 2>/dev/null || true
          [ "${'$'}MODE" = "LUKS" ] && cryptsetup luksClose ext4_vol 2>/dev/null || true
          poweroff -f
          exit 4
        fi
        sleep 0.3

        # Reclaim Argon2id & apk temporary RAM back to macOS via virtio-balloon free-page-reporting
        modprobe virtio_balloon 2>/dev/null || true
        sync
        echo 3 > /proc/sys/vm/drop_caches 2>/dev/null || true

        send "STATE:SMB_READY"

        # Stay alive even when Ext4Silicon closes/reopens the host socket,
        # waiting for a future UNMOUNT command from a re-attached app instance.
        while true; do
          while IFS= read -r cmd <&3; do
            cmd="${'$'}(printf '%s' "${'$'}cmd" | tr -d '\r')"
            if [ "${'$'}cmd" = "UNMOUNT" ]; then
              kill "${'$'}SMBD_PID" 2>/dev/null || true
              sleep 0.3
              sync
              umount /mnt/share 2>/dev/null || umount -l /mnt/share 2>/dev/null || true
              [ "${'$'}MODE" = "LUKS" ] && cryptsetup luksClose ext4_vol 2>/dev/null || true
              send "STATE:UNMOUNTED"
              sleep 0.2
              poweroff -f
              exit 0
            fi
          done
          sleep 0.5
        done
    """.trimIndent() + "\n"

    private fun hasCachedSudoTicket(): Boolean {
        return runCatching {
            val proc = ProcessBuilder("/usr/bin/sudo", "-n", "true")
                .redirectErrorStream(true)
                .start()
            proc.outputStream.close()
            proc.waitFor(5, TimeUnit.SECONDS) && proc.exitValue() == 0
        }.getOrDefault(false)
    }

    private fun primeSudoTicket(password: CharArray): String? {
        val result = runSudoReadBytes(
            command = listOf("/usr/bin/true"),
            macAdminPassword = password,
            timeoutSeconds = 15L,
        )
        return if (result.exitCode == 0) {
            null
        } else if (isSudoWrongPassword(result.stderr)) {
            "Contraseña de administrador de macOS incorrecta."
        } else {
            result.stderr.trim().ifBlank { "No se pudo validar la contraseña de administrador." }
        }
    }

    private fun runSudoReadBytes(
        command: List<String>,
        macAdminPassword: CharArray?,
        timeoutSeconds: Long = 30L,
    ): BinaryCommandResult {
        val sudoCmd = if (macAdminPassword != null) {
            listOf("/usr/bin/sudo", "-S", "-p", "") + command
        } else {
            listOf("/usr/bin/sudo", "-n") + command
        }
        val process = ProcessBuilder(sudoCmd).start()
        if (macAdminPassword != null) {
            val bytes = String(macAdminPassword).toByteArray(StandardCharsets.UTF_8)
            try {
                process.outputStream.use { out ->
                    out.write(bytes)
                    out.write('\n'.code)
                    out.flush()
                }
            } finally {
                bytes.fill(0)
            }
        } else {
            process.outputStream.close()
        }

        var stdoutBytes = ByteArray(0)
        val stderrBuilder = StringBuilder()

        val tOut = Thread {
            stdoutBytes = process.inputStream.use { it.readBytes() }
        }.apply { start() }
        val tErr = Thread {
            process.errorStream.bufferedReader(StandardCharsets.UTF_8).use { stderrBuilder.append(it.readText()) }
        }.apply { start() }

        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            tOut.join(1000)
            tErr.join(1000)
            throw IOException("Tiempo de espera agotado ejecutando sudo.")
        }
        tOut.join(2000)
        tErr.join(2000)

        return BinaryCommandResult(
            exitCode = process.exitValue(),
            stdoutBytes = stdoutBytes,
            stderr = stderrBuilder.toString(),
        )
    }

    private fun tryReadRawHeaderDirect(rawNode: String): ByteArray? {
        val file = File(rawNode)
        if (!file.exists()) return null
        return try {
            FileInputStream(file).use { input ->
                val buffer = ByteArray(4096)
                var total = 0
                while (total < buffer.size) {
                    val read = input.read(buffer, total, buffer.size - total)
                    if (read <= 0) break
                    total += read
                }
                if (total >= SuperblockHeaderProbe.REQUIRED_BYTES) buffer else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun mapProbeResult(result: SuperblockProbeResult): PartitionEncryptionProbe = when (result) {
        SuperblockProbeResult.ConfirmedExt4 -> PartitionEncryptionProbe.PLAIN_EXT4
        SuperblockProbeResult.ConfirmedLuks -> PartitionEncryptionProbe.LUKS_ENCRYPTED
        else -> PartitionEncryptionProbe.UNKNOWN
    }

    private fun extractAlpineBootFiles(isoFile: File): Pair<File, File> {
        val bootDir = File(vmWorkDir, "boot/${isoFile.nameWithoutExtension}")
        val kernel = File(bootDir, "boot/vmlinuz-virt")
        val initramfs = File(bootDir, "boot/initramfs-virt")
        if (kernel.exists() && kernel.length() > 0L && initramfs.exists() && initramfs.length() > 0L) {
            return kernel to initramfs
        }
        bootDir.mkdirs()
        val result = runCommand(
            command = listOf(
                "/usr/bin/bsdtar",
                "-xf", isoFile.absolutePath,
                "-C", bootDir.absolutePath,
                "boot/vmlinuz-virt",
                "boot/initramfs-virt",
            ),
            timeoutSeconds = 30,
        )
        if (result.exitCode != 0 || !kernel.exists() || !initramfs.exists()) {
            throw IOException("No se pudo extraer vmlinuz-virt/initramfs-virt desde ${isoFile.name}: ${result.combinedOutput.trim()}")
        }
        return kernel to initramfs
    }

    private suspend fun mountSmbInFinder(
        smbHost: String,
        smbUser: String,
        smbPassword: String,
        smbPort: Int,
        shareName: String,
        secrets: List<String>,
        isQemuAlive: () -> Boolean,
    ): String {
        val encodedShare = URLEncoder.encode(shareName, StandardCharsets.UTF_8).replace("+", "%20")
        val smbUrl = if (smbPort == STANDARD_SMB_PORT) {
            "smb://$smbHost/$encodedShare"
        } else {
            "smb://$smbHost:$smbPort/$encodedShare"
        }

        val script = "mount volume \"${escapeAppleScript(smbUrl)}\" " +
            "as user name \"${escapeAppleScript(smbUser)}\" " +
            "with password \"${escapeAppleScript(smbPassword)}\"\n"

        var lastError = "Could not mount SMB volume."
        val maxAttempts = 3
        for (attempt in 1..maxAttempts) {
            currentCoroutineContext().ensureActive()
            val result = runCommandWithStdin(
                command = listOf("/usr/bin/osascript", "-"),
                stdinContent = script,
                timeoutSeconds = 45,
            )
            if (result.exitCode == 0) {
                val volumePath = "/Volumes/$shareName"
                repeat(15) {
                    if (File(volumePath).exists()) return volumePath
                    delay(250.milliseconds)
                }
                return volumePath
            }
            lastError = redactSecrets(result.combinedOutput.ifBlank { lastError }, secrets)
            if (attempt < maxAttempts && isQemuAlive()) {
                delay(900.milliseconds)
            } else {
                break
            }
        }
        throw IOException("Error mounting SMB in Finder: $lastError")
    }

    private suspend fun waitForTcpPort(
        host: String,
        port: Int,
        timeoutSeconds: Int,
        isStillRunning: () -> Boolean,
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutSeconds * 1000L
        while (System.currentTimeMillis() < deadline) {
            currentCoroutineContext().ensureActive()
            if (!isStillRunning()) return false
            val reachable = runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), 400)
                }
                true
            }.getOrDefault(false)
            if (reachable) return true
            delay(350.milliseconds)
        }
        return false
    }

    private fun createPrivateSessionDir(deviceId: String): File {
        val base = File(vmWorkDir, "sessions")
        base.mkdirs()
        val perms = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
        return Files.createTempDirectory(base.toPath(), "ext4-$deviceId-", perms).toFile()
    }

    private fun buildShareName(partition: DiskPartition): String {
        val raw = (partition.volumeName ?: partition.diskName).trim()
        val sanitized = raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_')
        return sanitized.ifBlank { "Ext4_${partition.deviceIdentifier}" }.take(32)
    }

    private fun createDesktopShortcut(shareName: String, volumePath: String): File? {
        return runCatching {
            val desktopDir = File(System.getProperty("user.home"), "Desktop")
            if (!desktopDir.isDirectory) return null
            val linkFile = File(desktopDir, shareName)
            val linkPath = linkFile.toPath()
            if (Files.isSymbolicLink(linkPath)) {
                Files.deleteIfExists(linkPath)
            } else if (Files.exists(linkPath)) {
                return null
            }
            Files.createSymbolicLink(linkPath, File(volumePath).toPath())
            linkFile
        }.getOrNull()
    }

    private fun removeDesktopShortcut(shortcut: File?) {
        val path = shortcut?.toPath() ?: return
        runCatching {
            if (Files.isSymbolicLink(path)) {
                Files.deleteIfExists(path)
            }
        }
    }

    private fun generateSessionToken(length: Int): String {
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        return buildString(length) {
            repeat(length) {
                append(alphabet[secureRandom.nextInt(alphabet.length)])
            }
        }
    }

    private fun generateSessionPassword(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
        return buildString(24) {
            repeat(24) {
                append(alphabet[secureRandom.nextInt(alphabet.length)])
            }
        }
    }

    private fun redactSecrets(text: String, secrets: List<String>): String {
        var result = text
        for (secret in secrets) {
            if (secret.isNotEmpty()) {
                result = result.replace(secret, "***")
            }
        }
        return result
    }

    private fun escapeAppleScript(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun shellQuote(value: String): String =
        "'" + value.replace("'", "'\"'\"'") + "'"

    private fun runCommand(
        command: List<String>,
        timeoutSeconds: Long = 15L,
    ): CommandResult = runCommandWithStdin(command, stdinContent = null, timeoutSeconds = timeoutSeconds)

    private fun runCommandWithStdin(
        command: List<String>,
        stdinContent: String?,
        timeoutSeconds: Long = 30L,
    ): CommandResult {
        val process = ProcessBuilder(command).start()
        if (stdinContent != null) {
            process.outputStream.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
                writer.write(stdinContent)
                writer.flush()
            }
        } else {
            process.outputStream.close()
        }

        val stdoutBuilder = StringBuilder()
        val stderrBuilder = StringBuilder()
        val tOut = Thread {
            process.inputStream.bufferedReader(StandardCharsets.UTF_8).use { stdoutBuilder.append(it.readText()) }
        }.apply { start() }
        val tErr = Thread {
            process.errorStream.bufferedReader(StandardCharsets.UTF_8).use { stderrBuilder.append(it.readText()) }
        }.apply { start() }

        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            tOut.join(1000)
            tErr.join(1000)
            throw IOException("Tiempo de espera agotado: ${command.first()}")
        }
        tOut.join(2000)
        tErr.join(2000)
        return CommandResult(
            exitCode = process.exitValue(),
            stdout = stdoutBuilder.toString(),
            stderr = stderrBuilder.toString(),
        )
    }

    private fun isSudoPasswordRequired(stderr: String): Boolean {
        return stderr.contains("a password is required", ignoreCase = true) ||
            stderr.contains("no password was provided", ignoreCase = true)
    }

    private fun isSudoWrongPassword(stderr: String): Boolean {
        return stderr.contains("incorrect password", ignoreCase = true) ||
            stderr.contains("Sorry, try again", ignoreCase = true)
    }

    private class BinaryCommandResult(
        val exitCode: Int,
        val stdoutBytes: ByteArray,
        val stderr: String,
    )

    private data class CommandResult(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
    ) {
        val combinedOutput: String
            get() = listOf(stdout.trim(), stderr.trim()).filter { it.isNotEmpty() }.joinToString("\n")
    }

    companion object {
        private val RAW_DEVICE_REGEX = Regex("^/dev/rdisk[0-9]+(s[0-9]+)?$")
        private const val STANDARD_SMB_PORT = 445
        private const val SESSION_METADATA_FILE = "session.properties"
        private const val FULL_DISK_ACCESS_SETTINGS_URL =
            "x-apple.systempreferences:com.apple.preference.security?Privacy_AllFiles"

        fun defaultVmWorkDir(): File {
            val userHome = System.getProperty("user.home")
            return File(userHome, ".ext4silicon/vm")
        }
    }
}
