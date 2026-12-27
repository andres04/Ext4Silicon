package io.github.andres04.ext4silicon.presentation.i18n

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.DetectionMethod
import io.github.andres04.ext4silicon.domain.model.DiskConnectionType
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.DiskScanNoteKey
import io.github.andres04.ext4silicon.domain.model.Ext4CandidateStatus
import io.github.andres04.ext4silicon.domain.model.MountStepKey
import io.github.andres04.ext4silicon.presentation.detection.PipelineStepId

@Immutable
data class AppStrings(
    // Window & Header
    val windowTitle: String,
    val appSubtitle: String,
    val candidateBadgeSingular: String,
    val candidateBadgePluralTemplate: String,
    val actionScanDisks: String,
    val actionEnvironmentReady: String,
    val actionSetupEnvironment: String,
    val actionCancel: String,
    val tooltipSwitchToLightTheme: String,
    val tooltipSwitchToDarkTheme: String,
    val tooltipSelectLanguage: String,
    val tooltipAbout: String,

    // About Dialog
    val aboutDialogTitle: String,
    val aboutDescription: String,
    val aboutAuthorLabel: String,
    val aboutOpenGithub: String,

    // General
    val close: String,
    val closeError: String,
    val processing: String,
    val andJoiner: String,

    // Disk List Card
    val diskListTitleAll: String,
    val diskListTitleCandidates: String,
    val diskListSummaryTemplate: String,
    val filterExt4Only: String,
    val filterShowAll: String,
    val emptyNoScanTitle: String,
    val emptyNoScanSubtitle: String,
    val emptyNoExt4Title: String,
    val emptyNoExt4Subtitle: String,
    val statusMounted: String,
    val chipLocal: String,
    val chipExternalTemplate: String,
    val chipMountedTemplate: String,
    val actionOpenFinder: String,
    val actionUnmount: String,
    val actionMount: String,

    // Domain Enum Labels & Partition Reasons
    val connectionInternal: String,
    val connectionUnknown: String,
    val methodSuperblockExt4: String,
    val methodSuperblockLuks: String,
    val methodGptLinux: String,
    val methodMbrLinux: String,
    val methodDiskutilHint: String,
    val methodExternalUnrecognized: String,
    val methodPermissionRequired: String,
    val methodOther: String,
    val statusConfirmedExt4: String,
    val statusPossibleLuks: String,
    val statusLinuxPartition: String,
    val statusUnrecognizedExternal: String,
    val statusNonLinux: String,
    val reasonConfirmedExt4: String,
    val reasonConfirmedLuks: String,
    val reasonLinuxGptTemplate: String,
    val reasonLinuxMbrTemplate: String,
    val reasonDiskutilFsTemplate: String,
    val reasonExternalUnrecognized: String,
    val reasonNonLinuxTemplate: String,

    // Activity Log Card
    val activityLogTitle: String,
    val actionCopy: String,
    val actionClear: String,
    val activityLogEmpty: String,
    val activityLogFileTemplate: String,

    // Alpine Setup Dialog
    val setupDialogTitle: String,
    val setupDialogSubtitleReady: String,
    val setupDialogSubtitleNeeded: String,
    val actionContinue: String,
    val actionLater: String,
    val actionDownloadAlpineAndQemu: String,
    val actionDownloadAlpine: String,
    val actionInstallQemu: String,

    // Alpine Image Card
    val alpineCardTitle: String,
    val alpineCardSubtitle: String,
    val alpineCacheTemplate: String,
    val actionRedownload: String,
    val actionRemoveCache: String,
    val alpineNotDownloadedTitle: String,
    val alpineNotDownloadedSubtitle: String,
    val alpineCheckingManifest: String,
    val alpineVerifyingTemplate: String,
    val alpineBadgeSha256: String,
    val alpineBadgeCached: String,
    val alpineErrorTitle: String,

    // QEMU Engine Card
    val qemuCardTitle: String,
    val qemuCardSubtitle: String,
    val qemuChecking: String,
    val qemuNotInstalledTitle: String,
    val qemuNotInstalledHomebrewSubtitle: String,
    val qemuNotInstalledManualSubtitle: String,
    val qemuErrorTitle: String,
    val actionInstallQemuArch: String,

    // Pipeline Card & Steps
    val pipelineTitle: String,
    val stepPending: String,
    val stepCompleted: String,
    val stepSkipped: String,
    val stepFailed: String,
    val stepCheckAlpineTitle: String,
    val stepCheckAlpineDesc: String,
    val stepDownloadAlpineTitle: String,
    val stepDownloadAlpineDesc: String,
    val stepCheckQemuTitle: String,
    val stepCheckQemuDesc: String,
    val stepScanDisksTitle: String,
    val stepScanDisksDesc: String,
    val stepClassifyExt4Title: String,
    val stepClassifyExt4Desc: String,

    // LUKS Passphrase Dialog
    val luksDialogTitle: String,
    val luksDeviceTemplate: String,
    val luksInternalReadOnlyWarning: String,
    val luksPassphraseLabel: String,
    val luksPassphrasePlaceholder: String,
    val luksHidePassword: String,
    val luksShowPassword: String,
    val luksSecurityNote: String,
    val actionUnlockAndMount: String,

    // macOS Admin Password Dialog
    val macAdminDialogTitle: String,
    val macAdminDialogSubtitle: String,
    val macAdminUsernameLabel: String,
    val macAdminPasswordLabel: String,
    val macAdminPasswordPlaceholder: String,
    val macAdminSecurityNote: String,
    val macAdminVerifying: String,
    val actionAuthorize: String,

    // Full Disk Access Dialog
    val fdaDialogTitle: String,
    val fdaDialogSubtitle: String,
    val fdaIntro: String,
    val fdaStep1Title: String,
    val fdaStep1Bullet: String,
    val fdaStep2: String,
    val actionGotIt: String,
    val actionOpenPrivacySettings: String,

    // ViewModel Messages, Status & Logs
    val msgLogsCopied: String,
    val msgOperationCanceled: String,
    val msgSetupMissingTemplate: String,
    val msgDownloadAlpineFirst: String,
    val msgEnterLuksPassphrase: String,
    val msgInstallQemuToMount: String,
    val msgMountedFinderOpenedTemplate: String,
    val msgUnmountedSafelyTemplate: String,
    val msgAlpineCacheRemoved: String,
    val msgEnterMacPasswordToMountTemplate: String,
    val msgEnterMacPasswordToProbeTemplate: String,
    val msgProbingPartitionTemplate: String,
    val msgStartingMountTemplate: String,
    val msgUnmountingTemplate: String,
    val msgCannotOpenFinder: String,
    val msgCannotOpenSettings: String,
    val msgScanError: String,
    val msgAlpineUnexpectedError: String,
    val msgQemuUnexpectedError: String,
    val msgProbeUnexpectedError: String,
    val logAppStarted: String,
    val logAlpineCachedTemplate: String,
    val logAlpineNotDownloaded: String,
    val logQemuDetectedTemplate: String,
    val logQemuNotInstalled: String,
    val logSessionRestoredTemplate: String,
    val logScanningDisks: String,
    val logScanCompletedTemplate: String,
    val logOperationCanceled: String,
    val logUnmountedSuccessTemplate: String,
    val logMountedSuccessTemplate: String,
    val stepDetailCachedTemplate: String,
    val stepDetailAlreadyDownloadedTemplate: String,
    val stepDetailQemuPending: String,
    val stepDetailQueryingDiskutil: String,
    val stepDetailDisksFoundTemplate: String,
    val stepDetailCandidatesFoundTemplate: String,
    val stepDetailNoCandidates: String,
    val stepDetailCheckingCacheAndManifest: String,
    val stepDetailVerifyingSha256: String,
    val stepDetailInstallingQemu: String,

    // Scan notes & Mount/Unmount engine steps
    val scanNoteUnprivileged: String,
    val scanNoteRawReadBlocked: String,
    val scanNoteNoExt4Found: String,
    val msgWrongLuksPassphrase: String,
    val msgInvalidMacAdminPassword: String,
    val mountStepPreparingKernel: String,
    val mountStepBuildingOverlay: String,
    val mountStepCleaningOrphanTemplate: String,
    val mountStepStartingVm: String,
    val mountStepVmStartedSendingConfig: String,
    val mountStepInstallingAlpineTools: String,
    val mountStepOpeningLuks: String,
    val mountStepMountingExt4: String,
    val mountStepLuksUnlockedMountingExt4: String,
    val mountStepExt4MountedStartingSmb: String,
    val mountStepSmbReadyConnectingFinderTemplate: String,
    val mountStepMountingSmbInMacOsTemplate: String,
    val mountStepUnmountingMacOsVolumeTemplate: String,
    val mountStepUnmountingExt4AndShuttingDown: String,
    val msgUnmountBusyTemplate: String,
) {
    fun candidateBadge(count: Int): String =
        if (count == 1) candidateBadgeSingular else candidateBadgePluralTemplate.replace("{count}", count.toString())

    fun diskListSummary(disks: Int, partitions: Int): String =
        diskListSummaryTemplate
            .replace("{disks}", disks.toString())
            .replace("{partitions}", partitions.toString())

    fun chipExternal(connectionType: DiskConnectionType): String =
        chipExternalTemplate.replace("{bus}", connectionLabel(connectionType))

    fun chipMounted(path: String): String =
        chipMountedTemplate.replace("{path}", path)

    fun activityLogFile(path: String): String =
        activityLogFileTemplate.replace("{path}", path)

    fun alpineCache(path: String): String =
        alpineCacheTemplate.replace("{path}", path)

    fun alpineVerifying(fileName: String): String =
        alpineVerifyingTemplate.replace("{fileName}", fileName)

    fun luksDevice(device: String, size: String): String =
        luksDeviceTemplate
            .replace("{device}", device)
            .replace("{size}", size)

    fun connectionLabel(type: DiskConnectionType): String = when (type) {
        DiskConnectionType.USB -> "USB"
        DiskConnectionType.THUNDERBOLT -> "Thunderbolt"
        DiskConnectionType.NVME -> "NVMe"
        DiskConnectionType.SATA -> "SATA"
        DiskConnectionType.INTERNAL -> connectionInternal
        DiskConnectionType.UNKNOWN -> connectionUnknown
    }

    fun detectionMethodLabel(method: DetectionMethod): String = when (method) {
        DetectionMethod.SUPERBLOCK_EXT4 -> methodSuperblockExt4
        DetectionMethod.SUPERBLOCK_LUKS -> methodSuperblockLuks
        DetectionMethod.DISKUTIL_LINUX_GPT -> methodGptLinux
        DetectionMethod.DISKUTIL_LINUX_MBR -> methodMbrLinux
        DetectionMethod.DISKUTIL_FS_HINT -> methodDiskutilHint
        DetectionMethod.EXTERNAL_UNRECOGNIZED -> methodExternalUnrecognized
        DetectionMethod.PERMISSION_REQUIRED -> methodPermissionRequired
        DetectionMethod.OTHER -> methodOther
    }

    fun candidateStatusLabel(status: Ext4CandidateStatus): String = when (status) {
        Ext4CandidateStatus.CONFIRMED_EXT4 -> statusConfirmedExt4
        Ext4CandidateStatus.POSSIBLE_LUKS -> statusPossibleLuks
        Ext4CandidateStatus.LINUX_PARTITION -> statusLinuxPartition
        Ext4CandidateStatus.UNRECOGNIZED_EXTERNAL -> statusUnrecognizedExternal
        Ext4CandidateStatus.NON_LINUX -> statusNonLinux
    }

    fun localizedPartitionReason(partition: DiskPartition): String = when (partition.detectionMethod) {
        DetectionMethod.SUPERBLOCK_EXT4 -> reasonConfirmedExt4
        DetectionMethod.SUPERBLOCK_LUKS -> reasonConfirmedLuks
        DetectionMethod.DISKUTIL_LINUX_GPT -> reasonLinuxGptTemplate.replace(
            "{content}",
            partition.contentType ?: "Linux",
        )
        DetectionMethod.DISKUTIL_LINUX_MBR -> reasonLinuxMbrTemplate.replace(
            "{content}",
            partition.contentType ?: "Linux",
        )
        DetectionMethod.DISKUTIL_FS_HINT -> reasonDiskutilFsTemplate.replace(
            "{fs}",
            partition.filesystemType ?: partition.contentType ?: "ext4",
        )
        DetectionMethod.EXTERNAL_UNRECOGNIZED -> reasonExternalUnrecognized
        DetectionMethod.OTHER -> reasonNonLinuxTemplate.replace(
            "{fs}",
            partition.filesystemType ?: partition.contentType ?: connectionUnknown,
        )
        DetectionMethod.PERMISSION_REQUIRED -> partition.statusReason
    }

    fun pipelineStepTitle(id: PipelineStepId): String = when (id) {
        PipelineStepId.CHECK_ALPINE -> stepCheckAlpineTitle
        PipelineStepId.DOWNLOAD_ALPINE -> stepDownloadAlpineTitle
        PipelineStepId.CHECK_QEMU -> stepCheckQemuTitle
        PipelineStepId.SCAN_DISKS -> stepScanDisksTitle
        PipelineStepId.CLASSIFY_EXT4 -> stepClassifyExt4Title
    }

    fun pipelineStepDescription(id: PipelineStepId): String = when (id) {
        PipelineStepId.CHECK_ALPINE -> stepCheckAlpineDesc
        PipelineStepId.DOWNLOAD_ALPINE -> stepDownloadAlpineDesc
        PipelineStepId.CHECK_QEMU -> stepCheckQemuDesc
        PipelineStepId.SCAN_DISKS -> stepScanDisksDesc
        PipelineStepId.CLASSIFY_EXT4 -> stepClassifyExt4Desc
    }

    fun msgSetupMissing(missing: String): String =
        msgSetupMissingTemplate.replace("{missing}", missing)

    fun msgMountedFinderOpened(path: String): String =
        msgMountedFinderOpenedTemplate.replace("{path}", path)

    fun msgUnmountedSafely(name: String): String =
        msgUnmountedSafelyTemplate.replace("{name}", name)

    fun msgUnmountBusy(name: String): String =
        msgUnmountBusyTemplate.replace("{name}", name)

    fun msgEnterMacPasswordToMount(device: String): String =
        msgEnterMacPasswordToMountTemplate.replace("{device}", device)

    fun msgEnterMacPasswordToProbe(device: String): String =
        msgEnterMacPasswordToProbeTemplate.replace("{device}", device)

    fun msgProbingPartition(device: String): String =
        msgProbingPartitionTemplate.replace("{device}", device)

    fun msgStartingMount(device: String): String =
        msgStartingMountTemplate.replace("{device}", device)

    fun msgUnmounting(path: String): String =
        msgUnmountingTemplate.replace("{path}", path)

    fun logAlpineCached(fileName: String, size: String): String =
        logAlpineCachedTemplate.replace("{fileName}", fileName).replace("{size}", size)

    fun logQemuDetected(version: String, path: String): String =
        logQemuDetectedTemplate.replace("{version}", version).replace("{path}", path)

    fun logSessionRestored(path: String, device: String): String =
        logSessionRestoredTemplate.replace("{path}", path).replace("{device}", device)

    fun logScanCompleted(candidates: Int, disks: Int): String =
        logScanCompletedTemplate
            .replace("{candidates}", candidates.toString())
            .replace("{disks}", disks.toString())

    fun logUnmountedSuccess(path: String): String =
        logUnmountedSuccessTemplate.replace("{path}", path)

    fun logMountedSuccess(path: String, port: Int): String =
        logMountedSuccessTemplate.replace("{path}", path).replace("{port}", port.toString())

    fun stepDetailCached(fileName: String): String =
        stepDetailCachedTemplate.replace("{fileName}", fileName)

    fun stepDetailAlreadyDownloaded(size: String): String =
        stepDetailAlreadyDownloadedTemplate.replace("{size}", size)

    fun stepDetailDisksFound(disks: Int, partitions: Int): String =
        stepDetailDisksFoundTemplate
            .replace("{disks}", disks.toString())
            .replace("{partitions}", partitions.toString())

    fun stepDetailCandidatesFound(count: Int): String =
        stepDetailCandidatesFoundTemplate.replace("{count}", count.toString())

    fun scanNoteText(key: DiskScanNoteKey): String = when (key) {
        DiskScanNoteKey.UNPRIVILEGED_SCAN -> scanNoteUnprivileged
        DiskScanNoteKey.RAW_READ_BLOCKED -> scanNoteRawReadBlocked
        DiskScanNoteKey.NO_EXT4_FOUND -> scanNoteNoExt4Found
    }

    fun mountStepText(key: MountStepKey, arg: String = "", fallback: String = ""): String = when (key) {
        MountStepKey.PREPARING_KERNEL -> mountStepPreparingKernel
        MountStepKey.BUILDING_OVERLAY -> mountStepBuildingOverlay
        MountStepKey.CLEANING_ORPHAN_SESSION -> mountStepCleaningOrphanTemplate.replace("{device}", arg)
        MountStepKey.STARTING_VM -> mountStepStartingVm
        MountStepKey.VM_STARTED_SENDING_CONFIG -> mountStepVmStartedSendingConfig
        MountStepKey.INSTALLING_ALPINE_TOOLS -> mountStepInstallingAlpineTools
        MountStepKey.OPENING_LUKS -> mountStepOpeningLuks
        MountStepKey.MOUNTING_EXT4 -> mountStepMountingExt4
        MountStepKey.LUKS_UNLOCKED_MOUNTING_EXT4 -> mountStepLuksUnlockedMountingExt4
        MountStepKey.EXT4_MOUNTED_STARTING_SMB -> mountStepExt4MountedStartingSmb
        MountStepKey.SMB_READY_CONNECTING_FINDER -> mountStepSmbReadyConnectingFinderTemplate.replace("{endpoint}", arg)
        MountStepKey.MOUNTING_SMB_IN_MACOS -> mountStepMountingSmbInMacOsTemplate.replace("{url}", arg)
        MountStepKey.UNMOUNTING_MACOS_VOLUME -> mountStepUnmountingMacOsVolumeTemplate.replace("{path}", arg)
        MountStepKey.UNMOUNTING_EXT4_AND_SHUTTING_DOWN -> mountStepUnmountingExt4AndShuttingDown
        MountStepKey.CUSTOM -> fallback
    }
}

fun stringsFor(language: AppLanguage): AppStrings = when (language) {
    AppLanguage.ENGLISH -> StringsEn
    AppLanguage.SPANISH -> StringsEs
    AppLanguage.FRENCH -> StringsFr
    AppLanguage.GERMAN -> StringsDe
    AppLanguage.PORTUGUESE -> StringsPt
    AppLanguage.ITALIAN -> StringsIt
    AppLanguage.JAPANESE -> StringsJa
    AppLanguage.KOREAN -> StringsKo
    AppLanguage.MANDARIN -> StringsZh
}

val LocalStrings = staticCompositionLocalOf<AppStrings> { StringsEn }
