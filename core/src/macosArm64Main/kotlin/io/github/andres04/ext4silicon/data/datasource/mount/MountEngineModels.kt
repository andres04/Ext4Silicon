package io.github.andres04.ext4silicon.data.datasource.mount

import io.github.andres04.ext4silicon.domain.model.MountSession

internal object MountEngineConstants {
    val RAW_DEVICE_REGEX = Regex("^/dev/rdisk[0-9]+(s[0-9]+)?$")
    val QEMU_CANDIDATES = listOf(
        "/opt/homebrew/bin/qemu-system-aarch64",
        "/usr/local/bin/qemu-system-aarch64",
    )
    const val STANDARD_SMB_PORT = 445
    const val DEFAULT_VM_HOSTNAME = "Ext4Silicon"
    const val PKG_CACHE_VERSION = "v5"
    const val PKG_CACHE_IMAGE_BYTES = 192L * 1024L * 1024L
    const val VM_METADATA_FILE = "vm.properties"
    const val LEGACY_SESSION_METADATA_FILE = "session.properties"
    const val FULL_DISK_ACCESS_SETTINGS_URL =
        "x-apple.systempreferences:com.apple.preference.security?Privacy_AllFiles"
}

internal data class SharedVmState(
    val qemuPid: Long,
    val vmIp: String,
    val vmHostName: String,
    val ctrlSockPath: String,
    val qmpSockPath: String,
    val vmDir: String,
    var ctrlFd: Int = -1,
    var smbUser: String? = null,
    var smbPassword: String? = null,
    var mdnsResolved: Boolean = false,
)

internal data class MountedSlot(
    val session: MountSession,
    val slotId: String,
    val lun: Int,
    val desktopShortcut: String?,
)

/** Backward-compatibility record for any pre-v2.0 per-partition VM still running during upgrade. */
internal data class LegacyVmSession(
    val session: MountSession,
    val qemuPid: Long,
    val ctrlSockPath: String,
    val sessionDir: String,
    val desktopShortcut: String?,
)

internal data class PackageCacheTarget(
    val imagePath: String?,
    val readyMarkerPath: String,
    val readOnly: Boolean,
)
