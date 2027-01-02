@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.currentEpochMillis
import io.github.andres04.ext4silicon.data.datasource.mount.AlpineVmLifecycleManager
import io.github.andres04.ext4silicon.data.datasource.mount.LegacyVmSession
import io.github.andres04.ext4silicon.data.datasource.mount.MountEngineConstants
import io.github.andres04.ext4silicon.data.datasource.mount.MountSessionStore
import io.github.andres04.ext4silicon.data.datasource.mount.MountedSlot
import io.github.andres04.ext4silicon.data.datasource.mount.SharedVmState
import io.github.andres04.ext4silicon.data.datasource.mount.SmbFinderMounter
import io.github.andres04.ext4silicon.data.datasource.mount.VirtioControlChannel
import io.github.andres04.ext4silicon.domain.model.DetectionMethod
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.EncryptionMode
import io.github.andres04.ext4silicon.domain.model.Ext4CandidateStatus
import io.github.andres04.ext4silicon.domain.model.KnownFilesystem
import io.github.andres04.ext4silicon.domain.model.MountErrorCode
import io.github.andres04.ext4silicon.domain.model.MountProgress
import io.github.andres04.ext4silicon.domain.model.MountSession
import io.github.andres04.ext4silicon.domain.model.MountStepKey
import io.github.andres04.ext4silicon.domain.model.PartitionEncryptionProbe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.Foundation.NSLock
import kotlin.io.encoding.Base64

/**
 * High-level orchestrator for Ext4Silicon's single shared Alpine Linux microVM with QMP hot-plug.
 *
 * Responsibilities are delegated to focused components in `datasource/mount/`:
 * - [AlpineVmLifecycleManager]: shared microVM boot, package cache, health, unmount, and shutdown
 * - [VirtioControlChannel]: `virtio-serial` control socket I/O
 * - [MountSessionStore]: metadata persistence and Desktop shortcuts (zero secret persistence)
 * - [SmbFinderMounter]: macOS mDNS resolution, Finder SMB mounting, and fast `/sbin/umount`
 */
class NativeMountEngine(
    private val helper: NativePrivilegedHelperClient,
    vmWorkDir: String = "${NativeFs.homeDir}/.ext4silicon/vm",
) : MountEngine {

    private val store = MountSessionStore(vmWorkDir)
    private val vmManager = AlpineVmLifecycleManager(helper, store)

    private val lock = NSLock()
    private val vmMutex = Mutex()
    private var sharedVm: SharedVmState? = null
    private val activeMounts = mutableMapOf<String, MountedSlot>()
    private val legacyVms = mutableMapOf<String, LegacyVmSession>()

    override suspend fun getActiveSessions(): List<MountSession> = withContext(Dispatchers.IO) {
        refreshStateFromDisk()
    }

    override suspend fun probeEncryption(partition: DiskPartition): Result<PartitionEncryptionProbe> =
        withContext(Dispatchers.IO) {
            val rawNode = partition.rawDeviceNode
            if (!MountEngineConstants.RAW_DEVICE_REGEX.matches(rawNode)) {
                return@withContext Result.failure(IllegalArgumentException("Invalid device node: $rawNode"))
            }
            helper.ensureInstalled().onFailure { return@withContext Result.failure(it) }
            helper.authenticateUser("authorize Ext4Silicon to inspect $rawNode").onFailure { return@withContext Result.failure(it) }
            helper.probePartition(rawNode)
        }

    override suspend fun mountPartition(
        partition: DiskPartition,
        alpineIsoPath: String,
        luksPassphrase: CharArray?,
        encryptionMode: EncryptionMode,
        onProgress: suspend (MountProgress) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val passphraseCopy = luksPassphrase?.copyOf()
        val secrets = mutableListOf<String>()
        passphraseCopy?.concatToString()?.takeIf { it.isNotEmpty() }?.let { secrets.add(it) }

        vmMutex.withLock {
            var attachedSlotId: String? = null
            var activeVmRef: SharedVmState? = null
            var guestMountedSlot = false
            var mountSucceeded = false

            try {
                val rawNode = partition.rawDeviceNode
                if (!MountEngineConstants.RAW_DEVICE_REGEX.matches(rawNode)) {
                    onProgress(
                        MountProgress.Failed(
                            message = "Invalid raw device node: $rawNode",
                            errorCode = MountErrorCode.INVALID_DEVICE_NODE,
                        ),
                    )
                    return@withLock
                }
                if (!NativeFs.exists(alpineIsoPath)) {
                    onProgress(
                        MountProgress.Failed(
                            message = "Alpine ISO not found at $alpineIsoPath",
                            errorCode = MountErrorCode.ALPINE_IMAGE_MISSING,
                        ),
                    )
                    return@withLock
                }
                val qemuBinary = MountEngineConstants.QEMU_CANDIDATES.firstOrNull { NativeFs.isExecutable(it) }
                if (qemuBinary == null) {
                    onProgress(
                        MountProgress.Failed(
                            message = "qemu-system-aarch64 not found. Install QEMU with Homebrew.",
                            errorCode = MountErrorCode.QEMU_NOT_INSTALLED,
                            requiresQemuInstall = true,
                        ),
                    )
                    return@withLock
                }

                refreshStateFromDisk()

                lock.lock()
                val existingMount = activeMounts[partition.deviceIdentifier]
                lock.unlock()
                if (existingMount != null && NativeFs.exists(existingMount.session.volumePath)) {
                    SmbFinderMounter.openInFinder(existingMount.session.volumePath)
                    onProgress(MountProgress.Mounted(existingMount.session))
                    mountSucceeded = true
                    return@withLock
                }

                helper.ensureInstalled().onFailure { err ->
                    onProgress(MountProgress.Failed(err.message ?: "Could not install privileged helper."))
                    return@withLock
                }
                helper.authenticateUser("authorize Ext4Silicon to mount $rawNode").onFailure { err ->
                    onProgress(MountProgress.Failed(err.message ?: "macOS authentication cancelled."))
                    return@withLock
                }

                val isEncrypted = encryptionMode != EncryptionMode.NONE
                val isReadOnly = false
                val guestModeToken = when (encryptionMode) {
                    EncryptionMode.NONE -> "PLAIN"
                    EncryptionMode.LUKS -> "LUKS"
                    EncryptionMode.BITLOCKER -> "BITLOCKER"
                    EncryptionMode.VERACRYPT -> "VERACRYPT"
                }

                // Reuse the running shared microVM if healthy; never wipe a live VM that has active mounts
                lock.lock()
                val existingVm = sharedVm
                val hasOtherActiveMounts = activeMounts.isNotEmpty()
                lock.unlock()

                var vm = getHealthySharedVm()
                if (vm == null && existingVm != null && vmManager.isQemuPidAlive(existingVm.qemuPid) && hasOtherActiveMounts) {
                    onProgress(
                        MountProgress.Failed(
                            message = "The running Alpine microVM control channel did not respond after reconnecting. " +
                                "Please unmount active partitions first so Ext4Silicon can restart the microVM cleanly.",
                            errorCode = MountErrorCode.VM_CONTROL_UNREACHABLE,
                        ),
                    )
                    return@withLock
                }
                val warmHotPlug = vm != null

                val totalSteps = when {
                    warmHotPlug && isEncrypted -> 6
                    warmHotPlug -> 4
                    isEncrypted -> 10
                    else -> 9
                }

                suspend fun emitStep(step: Int, detail: String, key: MountStepKey, arg: String? = null) {
                    onProgress(MountProgress.Step(detail, key, arg.orEmpty(), step, totalSteps))
                }

                if (vm == null) {
                    vm = vmManager.bootSharedVm(
                        qemuBinary = qemuBinary,
                        alpineIsoPath = alpineIsoPath,
                        secrets = secrets,
                        emitStep = { step, detail, key, arg -> emitStep(step, detail, key, arg) },
                    ) ?: run {
                        onProgress(MountProgress.Failed("Alpine microVM did not complete startup in time."))
                        return@withLock
                    }
                    lock.lock()
                    try {
                        sharedVm = vm
                    } finally {
                        lock.unlock()
                    }
                } else {
                    emitStep(
                        1,
                        "Attaching ${partition.deviceIdentifier} to running Alpine microVM...",
                        MountStepKey.MOUNTING_EXT4,
                    )
                }
                activeVmRef = vm

                val slotId = store.buildSlotId(partition.deviceIdentifier)
                val lun = allocateFreeLun()
                val shareName = buildShareName(partition)

                val attachRes = helper.attachDisk(
                    qmpSockPath = vm.qmpSockPath,
                    deviceNode = rawNode,
                    readOnly = isReadOnly,
                    slotId = slotId,
                    lun = lun,
                )
                if (!attachRes.ok) {
                    onProgress(
                        MountProgress.Failed(
                            message = attachRes.error ?: "Failed to attach partition to Alpine microVM.",
                            errorCode = if (attachRes.requiresFullDiskAccess) {
                                MountErrorCode.FULL_DISK_ACCESS_REQUIRED
                            } else {
                                MountErrorCode.CUSTOM
                            },
                            requiresFullDiskAccess = attachRes.requiresFullDiskAccess,
                        ),
                    )
                    return@withLock
                }
                attachedSlotId = slotId

                val smbUser = vm.smbUser ?: "ext4_${vmManager.generateSessionToken(6)}".also { vm.smbUser = it }
                val smbPassword = vm.smbPassword ?: vmManager.generateSessionToken(20).also { vm.smbPassword = it }
                secrets.add(smbPassword)

                VirtioControlChannel.writeLine(vm.ctrlFd, "MOUNT_BEGIN")
                VirtioControlChannel.writeLine(vm.ctrlFd, "SLOT=$slotId")
                VirtioControlChannel.writeLine(vm.ctrlFd, "LUN=$lun")
                VirtioControlChannel.writeLine(vm.ctrlFd, "MODE=$guestModeToken")
                VirtioControlChannel.writeLine(vm.ctrlFd, "RO=${if (isReadOnly) "1" else "0"}")
                VirtioControlChannel.writeLine(vm.ctrlFd, "SHARE=$shareName")
                VirtioControlChannel.writeLine(vm.ctrlFd, "SMB_USER=$smbUser")
                VirtioControlChannel.writeLine(vm.ctrlFd, "SMB_PASS=$smbPassword")
                VirtioControlChannel.writeLine(vm.ctrlFd, "MOUNT_END")

                var detectedFsType = partition.initialFilesystemLabel()
                var smbReady = false
                val buffer = VirtioControlChannel.LineBuffer()
                val deadline = currentEpochMillis() + 90_000L

                while (currentEpochMillis() < deadline) {
                    currentCoroutineContext().ensureActive()
                    if (!vmManager.isQemuPidAlive(vm.qemuPid)) {
                        val logTail = vmManager.tailLogFile("${vm.vmDir}/qemu.log")
                        onProgress(MountProgress.Failed("Alpine microVM stopped unexpectedly. $logTail"))
                        return@withLock
                    }
                    val line = VirtioControlChannel.readLine(vm.ctrlFd, buffer, timeoutMs = 250) ?: continue
                    val msg = line.trim()
                    when {
                        msg == "NEED_LUKS:$slotId" -> {
                            val stepNum = if (warmHotPlug) 2 else 6
                            val unlockDetail = when (encryptionMode) {
                                EncryptionMode.BITLOCKER -> "Sending BitLocker password/recovery key to unlock volume..."
                                EncryptionMode.VERACRYPT -> "Sending VeraCrypt password to unlock volume..."
                                else -> "Sending passphrase to unlock LUKS volume..."
                            }
                            emitStep(stepNum, unlockDetail, MountStepKey.OPENING_LUKS)
                            val passChars = passphraseCopy
                            if (passChars == null || passChars.isEmpty()) {
                                VirtioControlChannel.writeLine(vm.ctrlFd, "LUKS_ABORT")
                                onProgress(
                                    MountProgress.WrongPassphrase(
                                        message = "Passphrase cannot be empty.",
                                        errorCode = MountErrorCode.EMPTY_PASSPHRASE,
                                    ),
                                )
                                return@withLock
                            }
                            val passBytes = passChars.concatToString().encodeToByteArray()
                            val b64 = Base64.encode(passBytes)
                            passBytes.fill(0)
                            VirtioControlChannel.writeLine(vm.ctrlFd, "LUKS_B64=$b64")
                        }
                        msg == "WRONG_PASSPHRASE:$slotId" -> {
                            onProgress(
                                MountProgress.WrongPassphrase(
                                    message = "Incorrect passphrase or recovery key. Please try again.",
                                    errorCode = MountErrorCode.INVALID_PASSPHRASE,
                                ),
                            )
                            return@withLock
                        }
                        msg == "STATE:LUKS_OPEN:$slotId" -> {
                            val stepNum = if (warmHotPlug) 3 else 7
                            emitStep(stepNum, "Drive unlocked — mounting filesystem...", MountStepKey.LUKS_UNLOCKED_MOUNTING_EXT4)
                        }
                        msg.startsWith("STATE:FS_DETECTED:$slotId:") -> {
                            val fs = msg.removePrefix("STATE:FS_DETECTED:$slotId:").trim().lowercase()
                            if (fs.isNotBlank() && fs != "auto") detectedFsType = fs
                        }
                        msg == "STATE:FS_MOUNTED:$slotId" -> {
                            guestMountedSlot = true
                            val stepNum = when {
                                warmHotPlug && isEncrypted -> 4
                                warmHotPlug -> 2
                                isEncrypted -> 8
                                else -> 7
                            }
                            emitStep(
                                stepNum,
                                "$detectedFsType mounted — updating local SMB server...",
                                MountStepKey.EXT4_MOUNTED_STARTING_SMB,
                                detectedFsType,
                            )
                        }
                        msg == "STATE:SMB_READY:$slotId" -> {
                            val stepNum = when {
                                warmHotPlug && isEncrypted -> 5
                                warmHotPlug -> 3
                                isEncrypted -> 9
                                else -> 8
                            }
                            emitStep(
                                stepNum,
                                "SMB ready at ${vm.vmIp}:${MountEngineConstants.STANDARD_SMB_PORT} — connecting Finder...",
                                MountStepKey.SMB_READY_CONNECTING_FINDER,
                                "${vm.vmIp}:${MountEngineConstants.STANDARD_SMB_PORT}",
                            )
                            smbReady = true
                            break
                        }
                        msg.startsWith("ERROR:$slotId:") -> {
                            val err = NativeProcess.redactSecrets(msg.removePrefix("ERROR:$slotId:").trim(), secrets)
                            onProgress(MountProgress.Failed("Alpine error: $err"))
                            return@withLock
                        }
                    }
                }

                if (!smbReady) {
                    onProgress(MountProgress.Failed("Alpine microVM did not publish SMB share in time."))
                    return@withLock
                }

                val mdnsHost = "${vm.vmHostName}.local"
                val isVmAlive = { vmManager.isQemuPidAlive(vm.qemuPid) }
                val mountHost = if (SmbFinderMounter.waitForMdnsResolution(mdnsHost, vm.vmIp, 2_500L, isVmAlive)) {
                    vm.mdnsResolved = true
                    mdnsHost
                } else {
                    vm.mdnsResolved = false
                    vm.vmIp
                }

                emitStep(
                    totalSteps,
                    "Mounting smb://$mountHost/$shareName in macOS...",
                    MountStepKey.MOUNTING_SMB_IN_MACOS,
                    "smb://$mountHost/$shareName",
                )
                val volumePath = SmbFinderMounter.mountSmbInFinder(
                    smbHost = mountHost,
                    fallbackIp = vm.vmIp,
                    smbUser = smbUser,
                    smbPassword = smbPassword,
                    shareName = shareName,
                    secrets = secrets,
                    isVmAlive = isVmAlive,
                )

                val session = MountSession(
                    deviceIdentifier = partition.deviceIdentifier,
                    rawDeviceNode = rawNode,
                    shareName = shareName,
                    volumePath = volumePath,
                    smbPort = MountEngineConstants.STANDARD_SMB_PORT,
                    isEncrypted = isEncrypted,
                    isReadOnly = isReadOnly,
                    filesystemType = detectedFsType,
                )
                val shortcut = store.createDesktopShortcut(shareName, volumePath)
                val mountedSlot = MountedSlot(
                    session = session,
                    slotId = slotId,
                    lun = lun,
                    desktopShortcut = shortcut,
                )
                store.saveMountedSlot(mountedSlot)

                lock.lock()
                try {
                    activeMounts[partition.deviceIdentifier] = mountedSlot
                } finally {
                    lock.unlock()
                }
                mountSucceeded = true

                SmbFinderMounter.openInFinder(volumePath)
                onProgress(MountProgress.Mounted(session))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val safe = NativeProcess.redactSecrets(e.message ?: "Mount failed.", secrets)
                val fda = safe.contains("Operation not permitted", ignoreCase = true)
                onProgress(
                    MountProgress.Failed(
                        message = safe,
                        errorCode = if (fda) MountErrorCode.FULL_DISK_ACCESS_REQUIRED else MountErrorCode.CUSTOM,
                        requiresFullDiskAccess = fda,
                    ),
                )
            } finally {
                passphraseCopy?.fill('\u0000')
                luksPassphrase?.fill('\u0000')

                if (!mountSucceeded) {
                    withContext(NonCancellable) {
                        val vm = activeVmRef
                        val slot = attachedSlotId
                        if (vm != null && slot != null && vmManager.isQemuPidAlive(vm.qemuPid)) {
                            if (guestMountedSlot) {
                                vmManager.sendGuestUnmountAndWait(vm, slot)
                            }
                            helper.detachDisk(vm.qmpSockPath, slot)
                        }
                        lock.lock()
                        val noRemainingMounts = activeMounts.isEmpty()
                        lock.unlock()
                        if (noRemainingMounts && vm != null) {
                            shutdownAndClearSharedVm(vm)
                        }
                    }
                }
            }
        }
    }

    override suspend fun unmountPartition(
        session: MountSession,
        onProgress: suspend (MountProgress) -> Unit,
    ) = withContext(Dispatchers.IO) {
        vmMutex.withLock {
            // Refresh state BEFORE unmounting /Volumes/... so activeMounts still contains this slot.
            refreshStateFromDisk()

            onProgress(
                MountProgress.Unmounting(
                    detail = "Unmounting ${session.volumePath} in macOS...",
                    key = MountStepKey.UNMOUNTING_MACOS_VOLUME,
                    arg = session.volumePath,
                    stepNumber = 1,
                    totalSteps = 2,
                ),
            )
            when (val res = SmbFinderMounter.unmountMacVolume(session.volumePath, session.shareName)) {
                is SmbFinderMounter.UnmountVolumeResult.Busy -> {
                    onProgress(
                        MountProgress.Failed(
                            message = res.message,
                            errorCode = MountErrorCode.VOLUME_BUSY,
                            isVolumeBusy = true,
                        ),
                    )
                    return@withLock
                }
                SmbFinderMounter.UnmountVolumeResult.Success -> Unit
            }

            lock.lock()
            val slot = activeMounts.remove(session.deviceIdentifier)
            val remainingCount = activeMounts.size
            val vm = sharedVm
            val legacy = if (slot == null) legacyVms.remove(session.deviceIdentifier) else null
            lock.unlock()

            if (slot != null) {
                onProgress(
                    MountProgress.Unmounting(
                        detail = if (remainingCount == 0) {
                            "Unmounting filesystem, closing volume, and shutting down Alpine..."
                        } else {
                            "Unmounting ${session.shareName} and detaching partition from Alpine..."
                        },
                        key = MountStepKey.UNMOUNTING_EXT4_AND_SHUTTING_DOWN,
                        stepNumber = 2,
                        totalSteps = 2,
                    ),
                )

                if (vm != null && vmManager.isQemuPidAlive(vm.qemuPid)) {
                    vmManager.sendGuestUnmountAndWait(vm, slot.slotId)
                    helper.detachDisk(vm.qmpSockPath, slot.slotId)
                }

                store.removeDesktopShortcut(slot.desktopShortcut)
                store.removeMountedSlotFile(session.deviceIdentifier)

                if (remainingCount == 0 && vm != null) {
                    shutdownAndClearSharedVm(vm)
                }
            } else if (legacy != null) {
                onProgress(
                    MountProgress.Unmounting(
                        detail = "Unmounting ext4, closing encrypted volume, and shutting down Alpine...",
                        key = MountStepKey.UNMOUNTING_EXT4_AND_SHUTTING_DOWN,
                        stepNumber = 2,
                        totalSteps = 2,
                    ),
                )
                vmManager.unmountLegacySession(legacy)
            }

            onProgress(MountProgress.Unmounted)
        }
    }

    override suspend fun openInFinder(volumePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        SmbFinderMounter.openInFinder(volumePath)
    }

    override suspend fun openFullDiskAccessSettings(): Result<Unit> = withContext(Dispatchers.IO) {
        SmbFinderMounter.openFullDiskAccessSettings()
    }

    // MARK: - Internal State Coordination

    private fun refreshStateFromDisk(): List<MountSession> {
        val loadedVm = store.loadSharedVm()
        val discoveredMounts = mutableMapOf<String, MountedSlot>()

        if (loadedVm != null && vmManager.isQemuPidAlive(loadedVm.qemuPid)) {
            for ((path, slot) in store.listPersistedMountedSlots()) {
                if (NativeFs.exists(slot.session.volumePath)) {
                    discoveredMounts[slot.session.deviceIdentifier] = slot
                } else {
                    store.removeDesktopShortcut(slot.desktopShortcut)
                    NativeFs.remove(path)
                }
            }
        } else if (loadedVm != null) {
            for ((_, slot) in store.listPersistedMountedSlots()) {
                store.removeDesktopShortcut(slot.desktopShortcut)
            }
            store.removeSharedVmDir()
        }

        val discoveredLegacy = mutableMapOf<String, LegacyVmSession>()
        for (legacy in store.listPersistedLegacySessions()) {
            val alive = vmManager.isQemuPidAlive(legacy.qemuPid)
            if (alive && NativeFs.exists(legacy.session.volumePath)) {
                discoveredLegacy[legacy.session.deviceIdentifier] = legacy
            } else if (!alive) {
                store.removeDesktopShortcut(legacy.desktopShortcut)
                store.removeDir(legacy.sessionDir)
            }
        }

        lock.lock()
        try {
            if (loadedVm != null && vmManager.isQemuPidAlive(loadedVm.qemuPid)) {
                val current = sharedVm
                if (current == null || current.qemuPid != loadedVm.qemuPid) {
                    current?.let { VirtioControlChannel.closeFd(it.ctrlFd) }
                    sharedVm = loadedVm
                }
            } else {
                sharedVm?.let { VirtioControlChannel.closeFd(it.ctrlFd) }
                sharedVm = null
            }

            activeMounts.clear()
            activeMounts.putAll(discoveredMounts)

            legacyVms.clear()
            legacyVms.putAll(discoveredLegacy)

            return discoveredMounts.values.map { it.session } + discoveredLegacy.values.map { it.session }
        } finally {
            lock.unlock()
        }
    }

    private suspend fun getHealthySharedVm(): SharedVmState? {
        lock.lock()
        val vm = sharedVm
        val empty = activeMounts.isEmpty()
        lock.unlock()
        if (vm == null) return null

        // If no partition is mounted (e.g. volumes were ejected directly in Finder or a prior mount
        // was interrupted), shut down the idle VM so the next mount starts completely clean.
        if (empty || !vmManager.isQemuPidAlive(vm.qemuPid)) {
            shutdownAndClearSharedVm(vm)
            return null
        }
        if (vmManager.ensureCtrlConnected(vm)) {
            return vm
        }
        return null
    }

    private suspend fun shutdownAndClearSharedVm(vm: SharedVmState) {
        vmManager.shutdownSharedVm(vm)
        lock.lock()
        try {
            if (sharedVm?.qemuPid == vm.qemuPid) {
                sharedVm = null
            }
        } finally {
            lock.unlock()
        }
    }

    private fun allocateFreeLun(): Int {
        lock.lock()
        val used = activeMounts.values.map { it.lun }.toSet()
        lock.unlock()
        for (lun in 1..250) {
            if (lun !in used) return lun
        }
        error("Maximum number of simultaneous mounted partitions reached.")
    }

    private fun buildShareName(partition: DiskPartition): String {
        val raw = (partition.volumeName?.takeIf { it.isNotBlank() } ?: partition.diskName)
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('_')
        val base = raw.ifBlank { "Ext4_${partition.deviceIdentifier}" }
        lock.lock()
        val inUse = activeMounts.values.any { it.session.shareName.equals(base, ignoreCase = true) } ||
            legacyVms.values.any { it.session.shareName.equals(base, ignoreCase = true) }
        lock.unlock()
        val occupiedByOtherVolume = NativeFs.exists("/Volumes/$base") &&
            !partition.mountPoint.equals("/Volumes/$base", ignoreCase = true)
        return if (inUse || occupiedByOtherVolume) "${base}_${partition.deviceIdentifier}" else base
    }

    private fun DiskPartition.initialFilesystemLabel(): String {
        val hint = filesystemType?.trim()?.lowercase()
        if (!hint.isNullOrBlank()) return hint
        return when (detectionMethod) {
            DetectionMethod.SUPERBLOCK_EXT4 -> KnownFilesystem.EXT4.id
            DetectionMethod.SUPERBLOCK_EXT2_EXT3 -> "${KnownFilesystem.EXT2.id}/${KnownFilesystem.EXT3.id}"
            DetectionMethod.SUPERBLOCK_BTRFS -> KnownFilesystem.BTRFS.id
            DetectionMethod.SUPERBLOCK_XFS -> KnownFilesystem.XFS.id
            DetectionMethod.SUPERBLOCK_F2FS -> KnownFilesystem.F2FS.id
            DetectionMethod.SUPERBLOCK_LVM2 -> KnownFilesystem.LVM2.id
            DetectionMethod.SUPERBLOCK_NTFS -> KnownFilesystem.NTFS.id
            else -> if (status == Ext4CandidateStatus.CONFIRMED_NTFS) KnownFilesystem.NTFS.id else "linux"
        }
    }
}
