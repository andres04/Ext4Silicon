package io.github.andres04.ext4silicon.presentation.detection

import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.DiskScanReport
import io.github.andres04.ext4silicon.domain.model.MountSession
import io.github.andres04.ext4silicon.domain.model.QemuInstallStatus

enum class PipelineStepId {
    CHECK_ALPINE,
    DOWNLOAD_ALPINE,
    CHECK_QEMU,
    SCAN_DISKS,
    CLASSIFY_EXT4,
}

enum class PipelineStepStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    SKIPPED,
    FAILED,
}

data class PipelineStep(
    val id: PipelineStepId,
    val status: PipelineStepStatus = PipelineStepStatus.PENDING,
    val detail: String = "",
    val elapsedMs: Long? = null,
)

enum class LogLevel {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

data class LogEntry(
    val timestamp: String,
    val level: LogLevel,
    val message: String,
)

data class MacAdminDialogState(
    val username: String,
    val reason: String,
    val errorMessage: String? = null,
    val isSubmitting: Boolean = false,
)

data class DetectionState(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val alpineStatus: AlpineDownloadStatus = AlpineDownloadStatus.NotDownloaded,
    val alpineStoragePath: String = "",
    val qemuStatus: QemuInstallStatus = QemuInstallStatus.Checking,
    val scanReport: DiskScanReport? = null,
    val showAllPartitions: Boolean = false,
    val steps: List<PipelineStep> = defaultSteps(),
    val logs: List<LogEntry> = emptyList(),
    val logFilePath: String = "",
    val isDownloadingAlpine: Boolean = false,
    val isInstallingQemu: Boolean = false,
    val isScanningDisks: Boolean = false,
    val showAlpineSetupDialog: Boolean = false,
    val showAboutDialog: Boolean = false,
    val probingDeviceId: String? = null,
    val mountingDeviceId: String? = null,
    val mountStatusDetail: String? = null,
    val mountedSessions: Map<String, MountSession> = emptyMap(),
    val luksDialogPartition: DiskPartition? = null,
    val luksDialogError: String? = null,
    val macAdminDialog: MacAdminDialogState? = null,
    val showFullDiskAccessDialog: Boolean = false,
    val fullDiskAccessDetail: String? = null,
    val errorMessage: String? = null,
    val userMessage: String? = null,
) {
    val isEnvironmentReady: Boolean
        get() = alpineStatus is AlpineDownloadStatus.Ready && qemuStatus is QemuInstallStatus.Ready

    val isBusy: Boolean
        get() = isDownloadingAlpine ||
            isInstallingQemu ||
            isScanningDisks ||
            probingDeviceId != null ||
            mountingDeviceId != null

    val displayedPartitions: List<DiskPartition>
        get() = when {
            scanReport == null -> emptyList()
            showAllPartitions -> scanReport.allPartitions
            else -> scanReport.ext4Candidates
        }

    companion object {
        fun defaultSteps(): List<PipelineStep> =
            PipelineStepId.entries.map { PipelineStep(id = it) }
    }
}
