@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package io.github.andres04.ext4silicon.core

import io.github.andres04.ext4silicon.currentSystemUsername
import io.github.andres04.ext4silicon.data.dataModule
import io.github.andres04.ext4silicon.data.platformModule
import io.github.andres04.ext4silicon.domain.di.domainModule
import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.DiskScanReport
import io.github.andres04.ext4silicon.domain.model.FullDiskAccessRequiredException
import io.github.andres04.ext4silicon.domain.model.InvalidMacAdminPasswordException
import io.github.andres04.ext4silicon.domain.model.MacAdminPasswordRequiredException
import io.github.andres04.ext4silicon.domain.model.MountProgress
import io.github.andres04.ext4silicon.domain.model.MountSession
import io.github.andres04.ext4silicon.domain.model.QemuInstallStatus
import io.github.andres04.ext4silicon.domain.usecase.AppendLogUseCase
import io.github.andres04.ext4silicon.domain.usecase.DetectExt4DisksUseCase
import io.github.andres04.ext4silicon.domain.usecase.DownloadAlpineImageUseCase
import io.github.andres04.ext4silicon.domain.usecase.GetActiveMountSessionsUseCase
import io.github.andres04.ext4silicon.domain.usecase.GetAlpineStatusUseCase
import io.github.andres04.ext4silicon.domain.usecase.GetAppPreferencesUseCase
import io.github.andres04.ext4silicon.domain.usecase.GetQemuStatusUseCase
import io.github.andres04.ext4silicon.domain.usecase.InstallQemuUseCase
import io.github.andres04.ext4silicon.domain.usecase.MountPartitionUseCase
import io.github.andres04.ext4silicon.domain.usecase.OpenFullDiskAccessSettingsUseCase
import io.github.andres04.ext4silicon.domain.usecase.OpenMountedVolumeUseCase
import io.github.andres04.ext4silicon.domain.usecase.ProbePartitionEncryptionUseCase
import io.github.andres04.ext4silicon.domain.usecase.RemoveAlpineImageUseCase
import io.github.andres04.ext4silicon.domain.usecase.SetAppLanguageUseCase
import io.github.andres04.ext4silicon.domain.usecase.SetAppThemeModeUseCase
import io.github.andres04.ext4silicon.domain.usecase.UnmountPartitionUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import platform.Foundation.NSLock
import kotlin.io.encoding.Base64

/**
 * In-process Kotlin/Native bridge exported inside `Ext4SiliconCore.framework` for SwiftUI.
 * Runs 100% natively on Apple Silicon using Koin `domainModule` + `dataModule` + `platformModule`.
 */
class CoreSwiftBridge(
    private val onEventJson: (String) -> Unit,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    @Serializable
    private data class CommandRequest(
        val id: String? = null,
        val action: String,
        val forceRedownload: Boolean = false,
        val deviceIdentifier: String? = null,
        val alpineIsoPath: String? = null,
        val luksPassphraseBase64: String? = null,
        val macAdminPasswordBase64: String? = null,
        val volumePath: String? = null,
        val code: String? = null,
        val timestamp: String? = null,
        val level: String? = null,
        val message: String? = null,
    )

    @Serializable
    private data class PartitionDto(
        val deviceIdentifier: String,
        val deviceNode: String,
        val rawDeviceNode: String,
        val parentDiskIdentifier: String,
        val diskName: String,
        val diskUuid: String? = null,
        val volumeUuid: String? = null,
        val volumeName: String? = null,
        val contentType: String? = null,
        val filesystemType: String? = null,
        val mountPoint: String? = null,
        val sizeBytes: Long,
        val isInternal: Boolean,
        val connectionType: String,
        val status: String,
        val detectionMethod: String,
        val statusReason: String,
        val isExt4Candidate: Boolean,
    )

    @Serializable
    private data class ScanReportDto(
        val totalPhysicalDisks: Int,
        val totalScannedPartitions: Int,
        val allPartitions: List<PartitionDto>,
        val ext4Candidates: List<PartitionDto>,
        val noteKeys: List<String>,
    )

    @Serializable
    private data class SessionDto(
        val deviceIdentifier: String,
        val rawDeviceNode: String,
        val shareName: String,
        val volumePath: String,
        val smbPort: Int,
        val isEncrypted: Boolean,
        val isReadOnly: Boolean,
    )

    @Serializable
    private data class AlpineStatusDto(
        val kind: String,
        val fileName: String? = null,
        val localPath: String? = null,
        val sizeBytes: Long? = null,
        val bytesDownloaded: Long? = null,
        val totalBytes: Long? = null,
        val flavor: String? = null,
        val version: String? = null,
        val sha256Verified: Boolean? = null,
        val fromCache: Boolean? = null,
        val message: String? = null,
    )

    @Serializable
    private data class QemuStatusDto(
        val kind: String,
        val homebrewAvailable: Boolean? = null,
        val detail: String? = null,
        val binaryPath: String? = null,
        val version: String? = null,
        val message: String? = null,
    )

    @Serializable
    private data class BridgeEvent(
        val id: String? = null,
        val event: String,
        val languageCode: String? = null,
        val themeCode: String? = null,
        val systemUsername: String? = null,
        val alpineStoragePath: String? = null,
        val logFilePath: String? = null,
        val alpineStatus: AlpineStatusDto? = null,
        val qemuStatus: QemuStatusDto? = null,
        val activeSessions: List<SessionDto>? = null,
        val scanReport: ScanReportDto? = null,
        val probeResult: String? = null,
        val deviceIdentifier: String? = null,
        val progressKind: String? = null,
        val detail: String? = null,
        val stepKey: String? = null,
        val stepArg: String? = null,
        val stepNumber: Int? = null,
        val totalSteps: Int? = null,
        val session: SessionDto? = null,
        val requiresFullDiskAccess: Boolean? = null,
        val requiresQemuInstall: Boolean? = null,
        val isVolumeBusy: Boolean? = null,
        val reason: String? = null,
        val rawDetails: String? = null,
        val error: String? = null,
    )

    private val koinApp: KoinApplication = startKoin {
        modules(platformModule, dataModule, domainModule)
    }
    private val koin = koinApp.koin
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateLock = NSLock()
    private val cachedPartitions = mutableMapOf<String, DiskPartition>()
    private val cachedSessions = mutableMapOf<String, MountSession>()
    private var activeOpJob: Job? = null

    private val getAppPrefs: GetAppPreferencesUseCase = koin.get()
    private val setAppLanguage: SetAppLanguageUseCase = koin.get()
    private val setAppTheme: SetAppThemeModeUseCase = koin.get()
    private val getAlpineStatus: GetAlpineStatusUseCase = koin.get()
    private val downloadAlpine: DownloadAlpineImageUseCase = koin.get()
    private val removeAlpine: RemoveAlpineImageUseCase = koin.get()
    private val getQemuStatus: GetQemuStatusUseCase = koin.get()
    private val installQemu: InstallQemuUseCase = koin.get()
    private val detectDisks: DetectExt4DisksUseCase = koin.get()
    private val appendLog: AppendLogUseCase = koin.get()
    private val getActiveSessions: GetActiveMountSessionsUseCase = koin.get()
    private val probePartition: ProbePartitionEncryptionUseCase = koin.get()
    private val mountPartition: MountPartitionUseCase = koin.get()
    private val unmountPartition: UnmountPartitionUseCase = koin.get()
    private val openVolume: OpenMountedVolumeUseCase = koin.get()
    private val openFdaSettings: OpenFullDiskAccessSettingsUseCase = koin.get()

    fun start() {
        emit(BridgeEvent(event = "bridge_ready"))
    }

    fun shutdown() {
        scope.cancel()
        koinApp.close()
    }

    fun dispatchCommand(commandJson: String) {
        val req = runCatching { json.decodeFromString<CommandRequest>(commandJson) }.getOrNull()
        if (req == null) {
            emit(BridgeEvent(event = "error", error = "Malformed command JSON"))
            return
        }

        when (req.action) {
            "quit" -> shutdown()

            "cancel" -> {
                activeOpJob?.cancel()
                activeOpJob = null
                emit(BridgeEvent(id = req.id, event = "canceled"))
            }

            "set_language" -> {
                setAppLanguage(AppLanguage.fromLanguageTag(req.code))
                emit(BridgeEvent(id = req.id, event = "ack"))
            }

            "set_theme" -> {
                setAppTheme(AppThemeMode.fromCode(req.code))
                emit(BridgeEvent(id = req.id, event = "ack"))
            }

            "append_log" -> {
                appendLog(req.timestamp.orEmpty(), req.level ?: "INFO", req.message.orEmpty())
            }

            "init" -> {
                scope.launch {
                    val prefs = getAppPrefs()
                    val alpine = getAlpineStatus()
                    val qemu = getQemuStatus()
                    val sessions = getActiveSessions()
                    stateLock.lock()
                    try {
                        cachedSessions.clear()
                        sessions.forEach { cachedSessions[it.deviceIdentifier] = it }
                    } finally {
                        stateLock.unlock()
                    }
                    emit(
                        BridgeEvent(
                            id = req.id,
                            event = "init_result",
                            languageCode = prefs.language.code,
                            themeCode = prefs.themeMode.code,
                            systemUsername = currentSystemUsername(),
                            alpineStoragePath = getAlpineStatus.storageDirectoryPath(),
                            logFilePath = appendLog.logFilePath(),
                            alpineStatus = alpine.toDto(),
                            qemuStatus = qemu.toDto(),
                            activeSessions = sessions.map { it.toDto() },
                        ),
                    )
                }
            }

            "scan_disks" -> {
                activeOpJob = scope.launch {
                    val res = detectDisks()
                    res.onSuccess { report ->
                        stateLock.lock()
                        try {
                            cachedPartitions.clear()
                            report.allPartitions.forEach { cachedPartitions[it.deviceIdentifier] = it }
                        } finally {
                            stateLock.unlock()
                        }
                        emit(BridgeEvent(id = req.id, event = "scan_result", scanReport = report.toDto()))
                    }.onFailure { err ->
                        if (err !is CancellationException) {
                            emit(BridgeEvent(id = req.id, event = "scan_error", error = err.message ?: "Disk scan failed"))
                        }
                    }
                }
            }

            "download_alpine" -> {
                activeOpJob?.cancel()
                activeOpJob = scope.launch {
                    try {
                        downloadAlpine(forceRedownload = req.forceRedownload).collect { status ->
                            emit(BridgeEvent(id = req.id, event = "alpine_status", alpineStatus = status.toDto()))
                        }
                    } catch (_: CancellationException) {
                        emit(BridgeEvent(id = req.id, event = "canceled"))
                    } catch (e: Exception) {
                        emit(BridgeEvent(id = req.id, event = "alpine_status", alpineStatus = AlpineStatusDto(kind = "FAILED", message = e.message ?: "Download failed")))
                    }
                }
            }

            "remove_alpine" -> {
                scope.launch {
                    val res = removeAlpine()
                    val status = getAlpineStatus()
                    emit(BridgeEvent(id = req.id, event = "alpine_status", alpineStatus = status.toDto(), error = res.exceptionOrNull()?.message))
                }
            }

            "install_qemu" -> {
                activeOpJob?.cancel()
                activeOpJob = scope.launch {
                    try {
                        installQemu().collect { status ->
                            emit(BridgeEvent(id = req.id, event = "qemu_status", qemuStatus = status.toDto()))
                        }
                    } catch (_: CancellationException) {
                        emit(BridgeEvent(id = req.id, event = "canceled"))
                    } catch (e: Exception) {
                        emit(BridgeEvent(id = req.id, event = "qemu_status", qemuStatus = QemuStatusDto(kind = "FAILED", message = e.message ?: "QEMU install failed")))
                    }
                }
            }

            "probe_partition" -> {
                activeOpJob?.cancel()
                val devId = req.deviceIdentifier.orEmpty()
                val partition = getCachedPartition(devId)
                if (partition == null) {
                    emit(BridgeEvent(id = req.id, event = "probe_error", deviceIdentifier = devId, error = "Partition not found: $devId"))
                    return
                }
                val adminPass = decodeSecret(req.macAdminPasswordBase64)
                activeOpJob = scope.launch {
                    try {
                        probePartition(partition, adminPass).onSuccess { probe ->
                            emit(BridgeEvent(id = req.id, event = "probe_result", deviceIdentifier = devId, probeResult = probe.name))
                        }.onFailure { err ->
                            when (err) {
                                is CancellationException -> emit(BridgeEvent(id = req.id, event = "canceled"))
                                is FullDiskAccessRequiredException -> emit(
                                    BridgeEvent(
                                        id = req.id,
                                        event = "probe_error",
                                        deviceIdentifier = devId,
                                        requiresFullDiskAccess = true,
                                        rawDetails = err.rawDetails,
                                        error = err.message,
                                    ),
                                )
                                is MacAdminPasswordRequiredException -> emit(
                                    BridgeEvent(id = req.id, event = "probe_need_admin", deviceIdentifier = devId, reason = err.reason),
                                )
                                is InvalidMacAdminPasswordException -> emit(
                                    BridgeEvent(id = req.id, event = "probe_invalid_admin", deviceIdentifier = devId, error = err.message),
                                )
                                else -> emit(BridgeEvent(id = req.id, event = "probe_error", deviceIdentifier = devId, error = err.message ?: "Probe failed"))
                            }
                        }
                    } finally {
                        adminPass?.fill('\u0000')
                    }
                }
            }

            "mount_partition" -> {
                activeOpJob?.cancel()
                val devId = req.deviceIdentifier.orEmpty()
                val partition = getCachedPartition(devId)
                if (partition == null) {
                    emit(BridgeEvent(id = req.id, event = "mount_progress", deviceIdentifier = devId, progressKind = "FAILED", error = "Partition not found: $devId"))
                    return
                }
                val luksPass = decodeSecret(req.luksPassphraseBase64)
                val adminPass = decodeSecret(req.macAdminPasswordBase64)
                val isoPath = req.alpineIsoPath.orEmpty()
                activeOpJob = scope.launch {
                    try {
                        mountPartition(partition, isoPath, luksPass, adminPass).collect { progress ->
                            when (progress) {
                                is MountProgress.Step -> emit(
                                    BridgeEvent(
                                        id = req.id,
                                        event = "mount_progress",
                                        deviceIdentifier = devId,
                                        progressKind = "STEP",
                                        detail = progress.detail,
                                        stepKey = progress.key.name,
                                        stepArg = progress.arg,
                                        stepNumber = progress.stepNumber,
                                        totalSteps = progress.totalSteps,
                                    ),
                                )
                                is MountProgress.Mounted -> {
                                    putCachedSession(progress.session)
                                    emit(BridgeEvent(id = req.id, event = "mount_progress", deviceIdentifier = devId, progressKind = "MOUNTED", session = progress.session.toDto()))
                                }
                                is MountProgress.WrongPassphrase -> emit(
                                    BridgeEvent(id = req.id, event = "mount_progress", deviceIdentifier = devId, progressKind = "WRONG_PASSPHRASE", error = progress.message),
                                )
                                is MountProgress.MacAdminPasswordRequired -> emit(
                                    BridgeEvent(id = req.id, event = "mount_progress", deviceIdentifier = devId, progressKind = "NEED_ADMIN", reason = progress.reason),
                                )
                                is MountProgress.InvalidMacAdminPassword -> emit(
                                    BridgeEvent(id = req.id, event = "mount_progress", deviceIdentifier = devId, progressKind = "INVALID_ADMIN", error = progress.message),
                                )
                                is MountProgress.Failed -> emit(
                                    BridgeEvent(
                                        id = req.id,
                                        event = "mount_progress",
                                        deviceIdentifier = devId,
                                        progressKind = "FAILED",
                                        error = progress.message,
                                        requiresFullDiskAccess = progress.requiresFullDiskAccess,
                                        requiresQemuInstall = progress.requiresQemuInstall,
                                        isVolumeBusy = progress.isVolumeBusy,
                                    ),
                                )
                                else -> Unit
                            }
                        }
                    } catch (_: CancellationException) {
                        emit(BridgeEvent(id = req.id, event = "canceled"))
                    } finally {
                        luksPass?.fill('\u0000')
                        adminPass?.fill('\u0000')
                    }
                }
            }

            "unmount_partition" -> {
                activeOpJob?.cancel()
                val devId = req.deviceIdentifier.orEmpty()
                val session = getCachedSession(devId)
                if (session == null) {
                    emit(BridgeEvent(id = req.id, event = "unmount_progress", deviceIdentifier = devId, progressKind = "UNMOUNTED"))
                    return
                }
                activeOpJob = scope.launch {
                    try {
                        unmountPartition(session).collect { progress ->
                            when (progress) {
                                is MountProgress.Unmounting -> emit(
                                    BridgeEvent(
                                        id = req.id,
                                        event = "unmount_progress",
                                        deviceIdentifier = devId,
                                        progressKind = "UNMOUNTING",
                                        detail = progress.detail,
                                        stepKey = progress.key.name,
                                        stepArg = progress.arg,
                                        stepNumber = progress.stepNumber,
                                        totalSteps = progress.totalSteps,
                                    ),
                                )
                                MountProgress.Unmounted -> {
                                    removeCachedSession(devId)
                                    emit(BridgeEvent(id = req.id, event = "unmount_progress", deviceIdentifier = devId, progressKind = "UNMOUNTED"))
                                }
                                is MountProgress.Failed -> emit(
                                    BridgeEvent(
                                        id = req.id,
                                        event = "unmount_progress",
                                        deviceIdentifier = devId,
                                        progressKind = "FAILED",
                                        error = progress.message,
                                        isVolumeBusy = progress.isVolumeBusy,
                                    ),
                                )
                                else -> Unit
                            }
                        }
                    } catch (_: CancellationException) {
                        emit(BridgeEvent(id = req.id, event = "canceled"))
                    }
                }
            }

            "open_volume" -> {
                scope.launch {
                    val res = openVolume(req.volumePath.orEmpty())
                    emit(BridgeEvent(id = req.id, event = "ack", error = res.exceptionOrNull()?.message))
                }
            }

            "open_fda_settings" -> {
                scope.launch {
                    openFdaSettings()
                    emit(BridgeEvent(id = req.id, event = "ack"))
                }
            }
        }
    }

    private fun emit(event: BridgeEvent) {
        onEventJson(json.encodeToString(event))
    }

    private fun decodeSecret(base64: String?): CharArray? {
        if (base64.isNullOrEmpty()) return null
        val bytes = Base64.decode(base64)
        return try {
            bytes.decodeToString().toCharArray()
        } finally {
            bytes.fill(0)
        }
    }

    private fun getCachedPartition(id: String): DiskPartition? {
        stateLock.lock()
        return try { cachedPartitions[id] } finally { stateLock.unlock() }
    }

    private fun getCachedSession(id: String): MountSession? {
        stateLock.lock()
        return try { cachedSessions[id] } finally { stateLock.unlock() }
    }

    private fun putCachedSession(session: MountSession) {
        stateLock.lock()
        try { cachedSessions[session.deviceIdentifier] = session } finally { stateLock.unlock() }
    }

    private fun removeCachedSession(id: String) {
        stateLock.lock()
        try { cachedSessions.remove(id) } finally { stateLock.unlock() }
    }

    private fun DiskPartition.toDto() = PartitionDto(
        deviceIdentifier = deviceIdentifier,
        deviceNode = deviceNode,
        rawDeviceNode = rawDeviceNode,
        parentDiskIdentifier = parentDiskIdentifier,
        diskName = diskName,
        diskUuid = diskUuid,
        volumeUuid = volumeUuid,
        volumeName = volumeName,
        contentType = contentType,
        filesystemType = filesystemType,
        mountPoint = mountPoint,
        sizeBytes = sizeBytes,
        isInternal = isInternal,
        connectionType = connectionType.name,
        status = status.name,
        detectionMethod = detectionMethod.name,
        statusReason = statusReason,
        isExt4Candidate = isExt4Candidate,
    )

    private fun DiskScanReport.toDto() = ScanReportDto(
        totalPhysicalDisks = totalPhysicalDisks,
        totalScannedPartitions = totalScannedPartitions,
        allPartitions = allPartitions.map { it.toDto() },
        ext4Candidates = ext4Candidates.map { it.toDto() },
        noteKeys = noteKeys.map { it.name },
    )

    private fun MountSession.toDto() = SessionDto(
        deviceIdentifier = deviceIdentifier,
        rawDeviceNode = rawDeviceNode,
        shareName = shareName,
        volumePath = volumePath,
        smbPort = smbPort,
        isEncrypted = isEncrypted,
        isReadOnly = isReadOnly,
    )

    private fun AlpineDownloadStatus.toDto(): AlpineStatusDto = when (this) {
        AlpineDownloadStatus.NotDownloaded -> AlpineStatusDto(kind = "NOT_DOWNLOADED")
        AlpineDownloadStatus.Checking -> AlpineStatusDto(kind = "CHECKING")
        is AlpineDownloadStatus.Downloading -> AlpineStatusDto(kind = "DOWNLOADING", fileName = release.fileName, bytesDownloaded = bytesDownloaded, totalBytes = totalBytes, version = release.version)
        is AlpineDownloadStatus.Verifying -> AlpineStatusDto(kind = "VERIFYING", fileName = release.fileName, version = release.version)
        is AlpineDownloadStatus.Ready -> AlpineStatusDto(kind = "READY", fileName = fileName, localPath = localPath, sizeBytes = sizeBytes, flavor = flavor, version = version, sha256Verified = sha256Verified, fromCache = fromCache)
        is AlpineDownloadStatus.Failed -> AlpineStatusDto(kind = "FAILED", message = message)
    }

    private fun QemuInstallStatus.toDto(): QemuStatusDto = when (this) {
        QemuInstallStatus.Checking -> QemuStatusDto(kind = "CHECKING")
        is QemuInstallStatus.NotInstalled -> QemuStatusDto(kind = "NOT_INSTALLED", homebrewAvailable = homebrewAvailable)
        is QemuInstallStatus.Installing -> QemuStatusDto(kind = "INSTALLING", detail = detail)
        is QemuInstallStatus.Ready -> QemuStatusDto(kind = "READY", binaryPath = binaryPath, version = version)
        is QemuInstallStatus.Failed -> QemuStatusDto(kind = "FAILED", message = message)
    }
}
