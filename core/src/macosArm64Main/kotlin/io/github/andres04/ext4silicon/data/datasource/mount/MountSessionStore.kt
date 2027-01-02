@file:OptIn(ExperimentalForeignApi::class)

package io.github.andres04.ext4silicon.data.datasource.mount

import io.github.andres04.ext4silicon.data.datasource.NativeFs
import io.github.andres04.ext4silicon.domain.model.KnownFilesystem
import io.github.andres04.ext4silicon.domain.model.MountSession
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.posix.chmod

/**
 * Persists shared microVM metadata, per-partition mount slot state, and Desktop symlinks.
 * Security rule: passphrases, BitLocker keys, and SMB passwords are NEVER persisted to disk.
 */
internal class MountSessionStore(
    val vmWorkDir: String,
) {
    val sharedVmDir: String get() = "$vmWorkDir/shared"
    val sharedVmMetaPath: String get() = "$sharedVmDir/${MountEngineConstants.VM_METADATA_FILE}"
    val sharedMountsDir: String get() = "$sharedVmDir/mounts"
    private val legacySessionsDir: String get() = "$vmWorkDir/sessions"

    fun buildSlotId(deviceIdentifier: String): String =
        deviceIdentifier.replace(Regex("[^A-Za-z0-9_]"), "_").ifBlank { "slot" }

    fun prepareFreshSharedVmDir() {
        NativeFs.remove(sharedVmDir)
        NativeFs.mkdirs(sharedVmDir)
        NativeFs.mkdirs(sharedMountsDir)
        chmod(sharedVmDir, 0b111_000_000u)
    }

    fun removeSharedVmDir(dir: String = sharedVmDir) {
        NativeFs.remove(dir)
    }

    fun removeDir(dir: String) {
        NativeFs.remove(dir)
    }

    fun saveSharedVm(vm: SharedVmState) {
        val props = mapOf(
            "qemuPid" to vm.qemuPid.toString(),
            "vmIp" to vm.vmIp,
            "vmHostName" to vm.vmHostName,
            "ctrlSockPath" to vm.ctrlSockPath,
            "qmpSockPath" to vm.qmpSockPath,
        )
        NativeFs.writeProperties(sharedVmMetaPath, props, "Ext4Silicon shared Alpine microVM")
    }

    fun loadSharedVm(): SharedVmState? {
        if (!NativeFs.exists(sharedVmMetaPath)) return null
        val props = NativeFs.readProperties(sharedVmMetaPath)
        val pid = props["qemuPid"]?.toLongOrNull() ?: return null
        val ip = props["vmIp"]?.takeIf { it.isNotBlank() } ?: return null
        val hostName = props["vmHostName"]?.takeIf { it.isNotBlank() } ?: MountEngineConstants.DEFAULT_VM_HOSTNAME
        val ctrlSock = props["ctrlSockPath"]?.takeIf { it.isNotBlank() } ?: "$sharedVmDir/ctrl.sock"
        val qmpSock = props["qmpSockPath"]?.takeIf { it.isNotBlank() } ?: "$sharedVmDir/qmp.sock"
        return SharedVmState(
            qemuPid = pid,
            vmIp = ip,
            vmHostName = hostName,
            ctrlSockPath = ctrlSock,
            qmpSockPath = qmpSock,
            vmDir = sharedVmDir,
        )
    }

    fun saveMountedSlot(slot: MountedSlot) {
        NativeFs.mkdirs(sharedMountsDir)
        val props = mutableMapOf(
            "deviceIdentifier" to slot.session.deviceIdentifier,
            "rawDeviceNode" to slot.session.rawDeviceNode,
            "shareName" to slot.session.shareName,
            "volumePath" to slot.session.volumePath,
            "smbPort" to slot.session.smbPort.toString(),
            "isEncrypted" to slot.session.isEncrypted.toString(),
            "isReadOnly" to slot.session.isReadOnly.toString(),
            "filesystemType" to slot.session.filesystemType,
            "slotId" to slot.slotId,
            "lun" to slot.lun.toString(),
        )
        slot.desktopShortcut?.let { props["desktopShortcutPath"] = it }
        NativeFs.writeProperties(
            "$sharedMountsDir/${slot.session.deviceIdentifier}.properties",
            props,
            "Ext4Silicon mounted partition slot",
        )
    }

    fun removeMountedSlotFile(deviceIdentifier: String) {
        NativeFs.remove("$sharedMountsDir/$deviceIdentifier.properties")
    }

    fun listPersistedMountedSlots(): List<Pair<String, MountedSlot>> {
        if (!NativeFs.exists(sharedMountsDir)) return emptyList()
        val result = mutableListOf<Pair<String, MountedSlot>>()
        for (fileName in NativeFs.listNames(sharedMountsDir)) {
            if (!fileName.endsWith(".properties")) continue
            val path = "$sharedMountsDir/$fileName"
            val slot = loadMountedSlot(path) ?: continue
            result.add(path to slot)
        }
        return result
    }

    fun listPersistedLegacySessions(): List<LegacyVmSession> {
        if (!NativeFs.exists(legacySessionsDir)) return emptyList()
        val result = mutableListOf<LegacyVmSession>()
        for (name in NativeFs.listNames(legacySessionsDir)) {
            val dir = "$legacySessionsDir/$name"
            val legacy = loadLegacySession("$dir/${MountEngineConstants.LEGACY_SESSION_METADATA_FILE}", dir) ?: continue
            result.add(legacy)
        }
        return result
    }

    fun createDesktopShortcut(shareName: String, volumePath: String): String? {
        val desktop = "${NativeFs.homeDir}/Desktop"
        if (!NativeFs.exists(desktop)) return null
        val link = "$desktop/$shareName (Linux)"
        NativeFs.remove(link)
        val ok = NSFileManager.defaultManager.createSymbolicLinkAtPath(link, withDestinationPath = volumePath, error = null)
        return if (ok) link else null
    }

    fun removeDesktopShortcut(path: String?) {
        if (!path.isNullOrBlank()) NativeFs.remove(path)
    }

    private fun loadMountedSlot(path: String): MountedSlot? {
        if (!NativeFs.exists(path)) return null
        val props = NativeFs.readProperties(path)
        val devId = props["deviceIdentifier"]?.takeIf { it.isNotBlank() } ?: return null
        val rawNode = props["rawDeviceNode"]?.takeIf { it.isNotBlank() } ?: return null
        val shareName = props["shareName"]?.takeIf { it.isNotBlank() } ?: return null
        val volumePath = props["volumePath"]?.takeIf { it.isNotBlank() } ?: return null
        val slotId = props["slotId"]?.takeIf { it.isNotBlank() } ?: buildSlotId(devId)
        val lun = props["lun"]?.toIntOrNull() ?: return null
        val shortcut = props["desktopShortcutPath"]?.takeIf { it.isNotBlank() }
        return MountedSlot(
            session = MountSession(
                deviceIdentifier = devId,
                rawDeviceNode = rawNode,
                shareName = shareName,
                volumePath = volumePath,
                smbPort = props["smbPort"]?.toIntOrNull() ?: MountEngineConstants.STANDARD_SMB_PORT,
                isEncrypted = props["isEncrypted"]?.toBooleanStrictOrNull() ?: false,
                isReadOnly = props["isReadOnly"]?.toBooleanStrictOrNull() ?: false,
                filesystemType = props["filesystemType"]?.takeIf { it.isNotBlank() } ?: KnownFilesystem.EXT4.id,
            ),
            slotId = slotId,
            lun = lun,
            desktopShortcut = shortcut,
        )
    }

    private fun loadLegacySession(metaPath: String, sessionDir: String): LegacyVmSession? {
        if (!NativeFs.exists(metaPath)) return null
        val props = NativeFs.readProperties(metaPath)
        val devId = props["deviceIdentifier"]?.takeIf { it.isNotBlank() } ?: return null
        val rawNode = props["rawDeviceNode"]?.takeIf { it.isNotBlank() } ?: return null
        val shareName = props["shareName"]?.takeIf { it.isNotBlank() } ?: return null
        val volumePath = props["volumePath"]?.takeIf { it.isNotBlank() } ?: return null
        val pid = props["qemuPid"]?.toLongOrNull() ?: return null
        val ctrlSock = props["ctrlSockPath"] ?: "$sessionDir/ctrl.sock"
        val shortcut = props["desktopShortcutPath"]?.takeIf { it.isNotBlank() }
        return LegacyVmSession(
            session = MountSession(
                deviceIdentifier = devId,
                rawDeviceNode = rawNode,
                shareName = shareName,
                volumePath = volumePath,
                smbPort = props["smbPort"]?.toIntOrNull() ?: MountEngineConstants.STANDARD_SMB_PORT,
                isEncrypted = props["isEncrypted"]?.toBooleanStrictOrNull() ?: false,
                isReadOnly = props["isReadOnly"]?.toBooleanStrictOrNull() ?: false,
                filesystemType = props["filesystemType"]?.takeIf { it.isNotBlank() } ?: KnownFilesystem.EXT4.id,
            ),
            qemuPid = pid,
            ctrlSockPath = ctrlSock,
            sessionDir = sessionDir,
            desktopShortcut = shortcut,
        )
    }
}
