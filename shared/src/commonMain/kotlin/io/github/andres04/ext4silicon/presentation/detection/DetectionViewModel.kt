package io.github.andres04.ext4silicon.presentation.detection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andres04.ext4silicon.currentEpochMillis
import io.github.andres04.ext4silicon.currentFormattedTime
import io.github.andres04.ext4silicon.currentSystemUsername
import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.DetectionMethod
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.Ext4CandidateStatus
import io.github.andres04.ext4silicon.domain.model.FullDiskAccessRequiredException
import io.github.andres04.ext4silicon.domain.model.InvalidMacAdminPasswordException
import io.github.andres04.ext4silicon.domain.model.MacAdminPasswordRequiredException
import io.github.andres04.ext4silicon.domain.model.MountProgress
import io.github.andres04.ext4silicon.domain.model.MountSession
import io.github.andres04.ext4silicon.domain.model.PartitionEncryptionProbe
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
import io.github.andres04.ext4silicon.presentation.i18n.AppStrings
import io.github.andres04.ext4silicon.presentation.i18n.stringsFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DetectionViewModel(
    private val getAlpineStatusUseCase: GetAlpineStatusUseCase,
    private val downloadAlpineImageUseCase: DownloadAlpineImageUseCase,
    private val removeAlpineImageUseCase: RemoveAlpineImageUseCase,
    private val getQemuStatusUseCase: GetQemuStatusUseCase,
    private val installQemuUseCase: InstallQemuUseCase,
    private val detectExt4DisksUseCase: DetectExt4DisksUseCase,
    private val appendLogUseCase: AppendLogUseCase,
    private val getActiveMountSessionsUseCase: GetActiveMountSessionsUseCase,
    private val probePartitionEncryptionUseCase: ProbePartitionEncryptionUseCase,
    private val mountPartitionUseCase: MountPartitionUseCase,
    private val unmountPartitionUseCase: UnmountPartitionUseCase,
    private val openMountedVolumeUseCase: OpenMountedVolumeUseCase,
    private val openFullDiskAccessSettingsUseCase: OpenFullDiskAccessSettingsUseCase,
    getAppPreferencesUseCase: GetAppPreferencesUseCase,
    private val setAppLanguageUseCase: SetAppLanguageUseCase,
    private val setAppThemeModeUseCase: SetAppThemeModeUseCase,
    autoInitialize: Boolean = true,
) : ViewModel() {

    private sealed interface PendingAdminAction {
        data class ProbePartition(val partition: DiskPartition) : PendingAdminAction
        class MountPartition(
            val partition: DiskPartition,
            val alpineIsoPath: String,
            val luksPassphrase: CharArray?,
        ) : PendingAdminAction {
            fun clearSecrets() {
                luksPassphrase?.fill('\u0000')
            }
        }
    }

    private val initialPreferences = getAppPreferencesUseCase()

    private val _uiState = MutableStateFlow(
        DetectionState(
            language = initialPreferences.language,
            themeMode = initialPreferences.themeMode,
            alpineStoragePath = getAlpineStatusUseCase.storageDirectoryPath(),
            logFilePath = appendLogUseCase.logFilePath(),
        ),
    )
    val uiState: StateFlow<DetectionState> = _uiState.asStateFlow()

    private val strings: AppStrings
        get() = stringsFor(_uiState.value.language)

    private var activeJob: Job? = null
    private var pendingAdminAction: PendingAdminAction? = null

    init {
        if (autoInitialize) {
            appendLog(LogLevel.INFO, strings.logAppStarted)
            initializeOnStartup()
        }
    }

    override fun onCleared() {
        clearPendingAdminAction()
        super.onCleared()
    }

    fun onEvent(event: DetectionEvents) {
        when (event) {
            is DetectionEvents.OnSelectLanguage -> handleSelectLanguage(event.language)
            is DetectionEvents.OnToggleThemeMode -> handleToggleThemeMode()
            is DetectionEvents.OnOpenAboutDialogClicked -> {
                _uiState.update { it.copy(showAboutDialog = true) }
            }
            is DetectionEvents.OnDismissAboutDialog -> {
                _uiState.update { it.copy(showAboutDialog = false) }
            }
            is DetectionEvents.OnOpenAlpineDialogClicked -> {
                _uiState.update { it.copy(showAlpineSetupDialog = true) }
            }
            is DetectionEvents.OnDismissAlpineDialog -> {
                if (!_uiState.value.isDownloadingAlpine && !_uiState.value.isInstallingQemu) {
                    _uiState.update { it.copy(showAlpineSetupDialog = false) }
                }
            }
            is DetectionEvents.OnPrepareAlpineClicked -> startAlpineDownload(forceRedownload = false)
            is DetectionEvents.OnForceRedownloadAlpineClicked -> startAlpineDownload(forceRedownload = true)
            is DetectionEvents.OnRemoveAlpineClicked -> removeAlpineImage()
            is DetectionEvents.OnInstallQemuClicked -> startQemuInstall()
            is DetectionEvents.OnScanDisksClicked -> startDiskScan()
            is DetectionEvents.OnRunFullPhase1Clicked -> runFullPhase1()
            is DetectionEvents.OnCancelOperationClicked -> cancelActiveOperation()
            is DetectionEvents.OnToggleShowAllPartitions -> {
                _uiState.update { it.copy(showAllPartitions = !it.showAllPartitions) }
            }
            is DetectionEvents.OnClearLogsClicked -> {
                _uiState.update { it.copy(logs = emptyList()) }
            }
            is DetectionEvents.OnLogsCopied -> {
                _uiState.update { it.copy(userMessage = strings.msgLogsCopied) }
            }
            is DetectionEvents.OnDismissError -> {
                _uiState.update { it.copy(errorMessage = null) }
            }
            is DetectionEvents.OnUserMessageConsumed -> {
                _uiState.update { it.copy(userMessage = null) }
            }
            is DetectionEvents.OnMountPartitionClicked -> handleMountClicked(event.partition)
            is DetectionEvents.OnSubmitLuksPassphrase -> handleSubmitLuksPassphrase(event.passphrase)
            is DetectionEvents.OnDismissLuksDialog -> {
                if (_uiState.value.mountingDeviceId == null) {
                    _uiState.update { it.copy(luksDialogPartition = null, luksDialogError = null) }
                }
            }
            is DetectionEvents.OnSubmitMacAdminPassword -> handleSubmitMacAdminPassword(event.password)
            is DetectionEvents.OnDismissMacAdminDialog -> {
                if (_uiState.value.macAdminDialog?.isSubmitting != true) {
                    clearPendingAdminAction()
                    _uiState.update { it.copy(macAdminDialog = null) }
                }
            }
            is DetectionEvents.OnUnmountPartitionClicked -> handleUnmountClicked(event.session)
            is DetectionEvents.OnOpenMountedVolumeClicked -> handleOpenMountedVolume(event.volumePath)
            is DetectionEvents.OnOpenFullDiskAccessSettingsClicked -> openFullDiskAccessSettings()
            is DetectionEvents.OnDismissFullDiskAccessDialog -> {
                _uiState.update { it.copy(showFullDiskAccessDialog = false, fullDiskAccessDetail = null) }
            }
        }
    }

    private fun handleSelectLanguage(language: AppLanguage) {
        if (_uiState.value.language == language) return
        setAppLanguageUseCase(language)
        _uiState.update { it.copy(language = language) }
    }

    private fun handleToggleThemeMode() {
        val nextTheme = _uiState.value.themeMode.toggled()
        setAppThemeModeUseCase(nextTheme)
        _uiState.update { it.copy(themeMode = nextTheme) }
    }

    private fun handleMountClicked(partition: DiskPartition) {
        if (_uiState.value.isBusy) return

        val readyAlpine = _uiState.value.alpineStatus as? AlpineDownloadStatus.Ready
        val readyQemu = _uiState.value.qemuStatus as? QemuInstallStatus.Ready
        if (readyAlpine == null || readyQemu == null) {
            val missing = buildList {
                if (readyAlpine == null) add("Alpine Linux")
                if (readyQemu == null) add("QEMU (aarch64)")
            }.joinToString(strings.andJoiner)
            val msg = strings.msgSetupMissing(missing)
            appendLog(LogLevel.WARNING, msg)
            _uiState.update {
                it.copy(
                    showAlpineSetupDialog = true,
                    userMessage = msg,
                )
            }
            return
        }

        if (partition.status == Ext4CandidateStatus.POSSIBLE_LUKS) {
            appendLog(LogLevel.INFO, "Partición ${partition.deviceIdentifier} detectada como LUKS — solicitando clave.")
            _uiState.update {
                it.copy(
                    luksDialogPartition = partition,
                    luksDialogError = null,
                    errorMessage = null,
                )
            }
            return
        }

        if (partition.status == Ext4CandidateStatus.CONFIRMED_EXT4) {
            activeJob = viewModelScope.launch {
                executeMount(
                    partition = partition,
                    alpineIsoPath = readyAlpine.localPath,
                    luksPassphrase = null,
                    macAdminPassword = null,
                )
            }
            return
        }

        activeJob = viewModelScope.launch {
            executeProbe(partition = partition, macAdminPassword = null)
        }
    }

    private suspend fun executeProbe(
        partition: DiskPartition,
        macAdminPassword: CharArray?,
    ) {
        val readyAlpine = _uiState.value.alpineStatus as? AlpineDownloadStatus.Ready
        _uiState.update {
            it.copy(
                probingDeviceId = partition.deviceIdentifier,
                mountStatusDetail = strings.msgProbingPartition(partition.deviceIdentifier),
                macAdminDialog = it.macAdminDialog?.copy(isSubmitting = true, errorMessage = null),
                errorMessage = null,
            )
        }
        appendLog(LogLevel.INFO, strings.msgProbingPartition(partition.rawDeviceNode))

        try {
            val probeResult = probePartitionEncryptionUseCase(partition, macAdminPassword)
            probeResult.fold(
                onSuccess = { probe ->
                    clearPendingAdminAction()
                    _uiState.update {
                        it.copy(
                            probingDeviceId = null,
                            mountStatusDetail = null,
                            macAdminDialog = null,
                        )
                    }
                    when (probe) {
                        PartitionEncryptionProbe.LUKS_ENCRYPTED -> {
                            val updated = partition.copy(
                                status = Ext4CandidateStatus.POSSIBLE_LUKS,
                                detectionMethod = DetectionMethod.SUPERBLOCK_LUKS,
                                statusReason = strings.reasonConfirmedLuks,
                            )
                            updatePartitionInReport(updated)
                            appendLog(LogLevel.INFO, "${partition.deviceIdentifier} está encriptada con LUKS — solicitando clave.")
                            _uiState.update {
                                it.copy(
                                    luksDialogPartition = updated,
                                    luksDialogError = null,
                                )
                            }
                        }

                        PartitionEncryptionProbe.PLAIN_EXT4 -> {
                            val updated = partition.copy(
                                status = Ext4CandidateStatus.CONFIRMED_EXT4,
                                detectionMethod = DetectionMethod.SUPERBLOCK_EXT4,
                                statusReason = strings.reasonConfirmedExt4,
                            )
                            updatePartitionInReport(updated)
                            appendLog(LogLevel.SUCCESS, "${partition.deviceIdentifier} es ext4 sin encriptar — iniciando montaje...")
                            if (readyAlpine != null) {
                                executeMount(
                                    partition = updated,
                                    alpineIsoPath = readyAlpine.localPath,
                                    luksPassphrase = null,
                                    macAdminPassword = null,
                                )
                            }
                        }

                        PartitionEncryptionProbe.UNKNOWN -> {
                            val msg = "No se encontró firma ext4 ni cabecera LUKS en ${partition.rawDeviceNode}."
                            appendLog(LogLevel.WARNING, msg)
                            _uiState.update { it.copy(errorMessage = msg) }
                        }
                    }
                },
                onFailure = { error ->
                    when (error) {
                        is MacAdminPasswordRequiredException -> {
                            pendingAdminAction = PendingAdminAction.ProbePartition(partition)
                            _uiState.update {
                                it.copy(
                                    probingDeviceId = null,
                                    mountStatusDetail = null,
                                    macAdminDialog = MacAdminDialogState(
                                        username = currentSystemUsername(),
                                        reason = strings.msgEnterMacPasswordToProbe(partition.deviceIdentifier),
                                    ),
                                )
                            }
                        }

                        is InvalidMacAdminPasswordException -> {
                            appendLog(LogLevel.WARNING, strings.msgInvalidMacAdminPassword)
                            _uiState.update { state ->
                                state.copy(
                                    probingDeviceId = null,
                                    mountStatusDetail = null,
                                    macAdminDialog = (state.macAdminDialog ?: MacAdminDialogState(
                                        username = currentSystemUsername(),
                                        reason = strings.msgEnterMacPasswordToProbe(partition.deviceIdentifier),
                                    )).copy(
                                        isSubmitting = false,
                                        errorMessage = strings.msgInvalidMacAdminPassword,
                                    ),
                                )
                            }
                        }

                        is FullDiskAccessRequiredException -> {
                            clearPendingAdminAction()
                            appendLog(LogLevel.ERROR, error.message ?: "Acceso total al disco requerido.")
                            _uiState.update {
                                it.copy(
                                    probingDeviceId = null,
                                    mountStatusDetail = null,
                                    macAdminDialog = null,
                                    showFullDiskAccessDialog = true,
                                    fullDiskAccessDetail = error.rawDetails,
                                    errorMessage = null,
                                )
                            }
                            openFullDiskAccessSettings()
                        }

                        else -> {
                            clearPendingAdminAction()
                            val msg = error.message ?: strings.msgProbeUnexpectedError
                            appendLog(LogLevel.ERROR, msg)
                            _uiState.update {
                                it.copy(
                                    probingDeviceId = null,
                                    mountStatusDetail = null,
                                    macAdminDialog = null,
                                    errorMessage = msg,
                                )
                            }
                        }
                    }
                },
            )
        } catch (e: CancellationException) {
            _uiState.update {
                it.copy(
                    probingDeviceId = null,
                    mountStatusDetail = null,
                    macAdminDialog = it.macAdminDialog?.copy(isSubmitting = false),
                )
            }
            throw e
        }
    }

    private fun handleSubmitMacAdminPassword(password: CharArray) {
        val action = pendingAdminAction ?: run {
            password.fill('\u0000')
            _uiState.update { it.copy(macAdminDialog = null) }
            return
        }
        if (password.isEmpty()) {
            _uiState.update {
                it.copy(
                    macAdminDialog = it.macAdminDialog?.copy(
                        errorMessage = strings.macAdminPasswordPlaceholder,
                    ),
                )
            }
            return
        }

        activeJob = viewModelScope.launch {
            when (action) {
                is PendingAdminAction.ProbePartition -> {
                    executeProbe(partition = action.partition, macAdminPassword = password)
                }
                is PendingAdminAction.MountPartition -> {
                    executeMount(
                        partition = action.partition,
                        alpineIsoPath = action.alpineIsoPath,
                        luksPassphrase = action.luksPassphrase?.copyOf(),
                        macAdminPassword = password,
                    )
                }
            }
        }
    }

    private fun handleSubmitLuksPassphrase(passphrase: CharArray) {
        val partition = _uiState.value.luksDialogPartition ?: run {
            passphrase.fill('\u0000')
            return
        }
        val readyAlpine = _uiState.value.alpineStatus as? AlpineDownloadStatus.Ready
        if (readyAlpine == null) {
            passphrase.fill('\u0000')
            _uiState.update {
                it.copy(
                    luksDialogPartition = null,
                    showAlpineSetupDialog = true,
                    errorMessage = strings.msgDownloadAlpineFirst,
                )
            }
            return
        }
        if (passphrase.isEmpty()) {
            _uiState.update { it.copy(luksDialogError = strings.msgEnterLuksPassphrase) }
            return
        }

        _uiState.update { it.copy(luksDialogError = null, errorMessage = null) }
        activeJob = viewModelScope.launch {
            executeMount(
                partition = partition,
                alpineIsoPath = readyAlpine.localPath,
                luksPassphrase = passphrase,
                macAdminPassword = null,
            )
        }
    }

    private suspend fun executeMount(
        partition: DiskPartition,
        alpineIsoPath: String,
        luksPassphrase: CharArray?,
        macAdminPassword: CharArray?,
    ) {
        val luksBackupForAdminRetry = luksPassphrase?.copyOf()
        _uiState.update {
            it.copy(
                mountingDeviceId = partition.deviceIdentifier,
                mountStatusDetail = strings.msgStartingMount(partition.deviceIdentifier),
                macAdminDialog = it.macAdminDialog?.copy(isSubmitting = true, errorMessage = null),
                errorMessage = null,
            )
        }
        appendLog(LogLevel.INFO, strings.msgStartingMount(partition.rawDeviceNode))

        var keepBackupForPendingAdmin = false
        try {
            mountPartitionUseCase(partition, alpineIsoPath, luksPassphrase, macAdminPassword).collect { progress ->
                when (progress) {
                    is MountProgress.Step -> {
                        val base = strings.mountStepText(progress.key, progress.arg, progress.detail)
                        val localized = formatStepCounter(progress.stepNumber, progress.totalSteps, base)
                        _uiState.update {
                            it.copy(
                                mountStatusDetail = localized,
                                macAdminDialog = null,
                            )
                        }
                        clearPendingAdminAction()
                        appendLog(LogLevel.INFO, localized)
                    }

                    is MountProgress.Mounted -> {
                        clearPendingAdminAction()
                        val session = progress.session
                        _uiState.update { state ->
                            state.copy(
                                mountingDeviceId = null,
                                mountStatusDetail = null,
                                luksDialogPartition = null,
                                luksDialogError = null,
                                macAdminDialog = null,
                                mountedSessions = state.mountedSessions + (session.deviceIdentifier to session),
                                userMessage = strings.msgMountedFinderOpened(session.volumePath),
                            )
                        }
                        appendLog(LogLevel.SUCCESS, strings.logMountedSuccess(session.volumePath, session.smbPort))
                    }

                    is MountProgress.WrongPassphrase -> {
                        clearPendingAdminAction()
                        _uiState.update {
                            it.copy(
                                mountingDeviceId = null,
                                mountStatusDetail = null,
                                macAdminDialog = null,
                                luksDialogPartition = partition,
                                luksDialogError = strings.msgWrongLuksPassphrase,
                            )
                        }
                        appendLog(LogLevel.WARNING, strings.msgWrongLuksPassphrase)
                    }

                    is MountProgress.MacAdminPasswordRequired -> {
                        keepBackupForPendingAdmin = true
                        clearPendingAdminAction()
                        pendingAdminAction = PendingAdminAction.MountPartition(
                            partition = partition,
                            alpineIsoPath = alpineIsoPath,
                            luksPassphrase = luksBackupForAdminRetry,
                        )
                        _uiState.update {
                            it.copy(
                                mountingDeviceId = null,
                                mountStatusDetail = null,
                                luksDialogPartition = null,
                                macAdminDialog = MacAdminDialogState(
                                    username = currentSystemUsername(),
                                    reason = strings.msgEnterMacPasswordToMount(partition.deviceIdentifier),
                                ),
                            )
                        }
                    }

                    is MountProgress.InvalidMacAdminPassword -> {
                        keepBackupForPendingAdmin = true
                        appendLog(LogLevel.WARNING, strings.msgInvalidMacAdminPassword)
                        _uiState.update { state ->
                            state.copy(
                                mountingDeviceId = null,
                                mountStatusDetail = null,
                                macAdminDialog = (state.macAdminDialog ?: MacAdminDialogState(
                                    username = currentSystemUsername(),
                                    reason = strings.msgEnterMacPasswordToMount(partition.deviceIdentifier),
                                )).copy(
                                    isSubmitting = false,
                                    errorMessage = strings.msgInvalidMacAdminPassword,
                                ),
                            )
                        }
                    }

                    is MountProgress.Failed -> {
                        clearPendingAdminAction()
                        appendLog(LogLevel.ERROR, progress.message)
                        when {
                            progress.requiresFullDiskAccess -> {
                                _uiState.update {
                                    it.copy(
                                        mountingDeviceId = null,
                                        mountStatusDetail = null,
                                        luksDialogPartition = null,
                                        luksDialogError = null,
                                        macAdminDialog = null,
                                        showFullDiskAccessDialog = true,
                                        fullDiskAccessDetail = progress.message,
                                        errorMessage = null,
                                    )
                                }
                                openFullDiskAccessSettings()
                            }
                            progress.requiresQemuInstall -> {
                                _uiState.update {
                                    it.copy(
                                        mountingDeviceId = null,
                                        mountStatusDetail = null,
                                        luksDialogPartition = null,
                                        luksDialogError = null,
                                        macAdminDialog = null,
                                        showAlpineSetupDialog = true,
                                        userMessage = strings.msgInstallQemuToMount,
                                    )
                                }
                            }
                            else -> {
                                _uiState.update {
                                    it.copy(
                                        mountingDeviceId = null,
                                        mountStatusDetail = null,
                                        luksDialogPartition = null,
                                        luksDialogError = null,
                                        macAdminDialog = null,
                                        errorMessage = progress.message,
                                    )
                                }
                            }
                        }
                    }

                    is MountProgress.Unmounting, MountProgress.Unmounted -> Unit
                }
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            luksPassphrase?.fill('\u0000')
            macAdminPassword?.fill('\u0000')
            if (!keepBackupForPendingAdmin) {
                luksBackupForAdminRetry?.fill('\u0000')
            }
            _uiState.update { it.copy(mountingDeviceId = null, mountStatusDetail = null) }
        }
    }

    private fun handleUnmountClicked(session: MountSession) {
        if (_uiState.value.isBusy) return
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    mountingDeviceId = session.deviceIdentifier,
                    mountStatusDetail = strings.msgUnmounting(session.volumePath),
                    errorMessage = null,
                )
            }
            appendLog(LogLevel.INFO, strings.msgUnmounting(session.volumePath))

            try {
                unmountPartitionUseCase(session).collect { progress ->
                    when (progress) {
                        is MountProgress.Unmounting -> {
                            val base = strings.mountStepText(progress.key, progress.arg, progress.detail)
                            val localized = formatStepCounter(progress.stepNumber, progress.totalSteps, base)
                            _uiState.update { it.copy(mountStatusDetail = localized) }
                            appendLog(LogLevel.INFO, localized)
                        }
                        MountProgress.Unmounted -> {
                            _uiState.update { state ->
                                state.copy(
                                    mountingDeviceId = null,
                                    mountStatusDetail = null,
                                    mountedSessions = state.mountedSessions - session.deviceIdentifier,
                                    userMessage = strings.msgUnmountedSafely(session.shareName),
                                )
                            }
                            appendLog(LogLevel.SUCCESS, strings.logUnmountedSuccess(session.volumePath))
                        }
                        is MountProgress.Failed -> {
                            val displayMessage = if (progress.isVolumeBusy) {
                                strings.msgUnmountBusy(session.shareName)
                            } else {
                                progress.message
                            }
                            _uiState.update {
                                it.copy(
                                    mountingDeviceId = null,
                                    mountStatusDetail = null,
                                    errorMessage = displayMessage,
                                )
                            }
                            appendLog(LogLevel.ERROR, displayMessage)
                        }
                        else -> Unit
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _uiState.update { it.copy(mountingDeviceId = null, mountStatusDetail = null) }
            }
        }
    }

    private fun handleOpenMountedVolume(volumePath: String) {
        viewModelScope.launch {
            openMountedVolumeUseCase(volumePath).onFailure { error ->
                val msg = error.message ?: strings.msgCannotOpenFinder
                appendLog(LogLevel.ERROR, msg)
                _uiState.update { it.copy(errorMessage = msg) }
            }
        }
    }

    private fun openFullDiskAccessSettings() {
        viewModelScope.launch {
            appendLog(LogLevel.INFO, "Abriendo Ajustes del Sistema → Privacidad y seguridad → Acceso total al disco...")
            openFullDiskAccessSettingsUseCase().onFailure { error ->
                val msg = error.message ?: strings.msgCannotOpenSettings
                appendLog(LogLevel.ERROR, msg)
                _uiState.update { it.copy(errorMessage = msg) }
            }
        }
    }

    private fun clearPendingAdminAction() {
        (pendingAdminAction as? PendingAdminAction.MountPartition)?.clearSecrets()
        pendingAdminAction = null
    }

    private fun updatePartitionInReport(updated: DiskPartition) {
        _uiState.update { state ->
            val report = state.scanReport ?: return@update state
            val newAll = report.allPartitions.map {
                if (it.deviceIdentifier == updated.deviceIdentifier) updated else it
            }
            val newCandidates = newAll.filter { it.isExt4Candidate }
            state.copy(
                scanReport = report.copy(
                    allPartitions = newAll,
                    ext4Candidates = newCandidates,
                ),
            )
        }
    }

    private fun initializeOnStartup() {
        activeJob = viewModelScope.launch {
            val checkStart = currentEpochMillis()
            val alpineStatus = getAlpineStatusUseCase()
            val checkElapsed = currentEpochMillis() - checkStart

            val qemuStart = currentEpochMillis()
            val qemuStatus = getQemuStatusUseCase()
            val qemuElapsed = currentEpochMillis() - qemuStart

            val alpineReady = alpineStatus is AlpineDownloadStatus.Ready
            val qemuReady = qemuStatus is QemuInstallStatus.Ready

            _uiState.update {
                it.copy(
                    alpineStatus = alpineStatus,
                    qemuStatus = qemuStatus,
                    showAlpineSetupDialog = !alpineReady || !qemuReady,
                )
            }

            if (alpineReady) {
                updateStep(
                    PipelineStepId.CHECK_ALPINE,
                    PipelineStepStatus.COMPLETED,
                    strings.stepDetailCached(alpineStatus.fileName),
                    elapsedMs = checkElapsed,
                )
                updateStep(
                    PipelineStepId.DOWNLOAD_ALPINE,
                    PipelineStepStatus.SKIPPED,
                    strings.stepDetailAlreadyDownloaded(formatBytes(alpineStatus.sizeBytes)),
                    elapsedMs = 0L,
                )
                appendLog(
                    LogLevel.SUCCESS,
                    strings.logAlpineCached(alpineStatus.fileName, formatBytes(alpineStatus.sizeBytes)),
                )
            } else {
                appendLog(LogLevel.INFO, strings.logAlpineNotDownloaded)
            }

            if (qemuReady) {
                updateStep(
                    PipelineStepId.CHECK_QEMU,
                    PipelineStepStatus.COMPLETED,
                    qemuStatus.version,
                    elapsedMs = qemuElapsed,
                )
                appendLog(LogLevel.SUCCESS, strings.logQemuDetected(qemuStatus.version, qemuStatus.binaryPath))
            } else {
                updateStep(
                    PipelineStepId.CHECK_QEMU,
                    PipelineStepStatus.PENDING,
                    strings.stepDetailQemuPending,
                    elapsedMs = qemuElapsed,
                )
                appendLog(LogLevel.INFO, strings.logQemuNotInstalled)
            }

            val activeSessions = getActiveMountSessionsUseCase()
            if (activeSessions.isNotEmpty()) {
                _uiState.update { state ->
                    state.copy(
                        mountedSessions = state.mountedSessions + activeSessions.associateBy { it.deviceIdentifier },
                    )
                }
                activeSessions.forEach { session ->
                    appendLog(
                        LogLevel.SUCCESS,
                        strings.logSessionRestored(session.volumePath, session.deviceIdentifier),
                    )
                }
            }

            executeDiskScan()
        }
    }

    private fun runFullPhase1() {
        if (_uiState.value.isBusy) return
        activeJob = viewModelScope.launch {
            resetPipeline()
            _uiState.update { it.copy(errorMessage = null, showAlpineSetupDialog = true) }
            val alpineOk = executeAlpineFlow(forceRedownload = false)
            val qemuOk = executeQemuInstallFlow()
            if (alpineOk && qemuOk) {
                executeDiskScan()
            }
        }
    }

    private fun startAlpineDownload(forceRedownload: Boolean) {
        if (_uiState.value.isBusy) return
        activeJob = viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, showAlpineSetupDialog = true) }
            val ok = executeAlpineFlow(forceRedownload = forceRedownload)
            if (ok && _uiState.value.scanReport == null) {
                executeDiskScan()
            }
        }
    }

    private fun startQemuInstall() {
        if (_uiState.value.isBusy) return
        activeJob = viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, showAlpineSetupDialog = true) }
            executeQemuInstallFlow()
        }
    }

    private suspend fun executeQemuInstallFlow(): Boolean {
        val startedAt = currentEpochMillis()
        var succeeded = false
        _uiState.update { it.copy(isInstallingQemu = true) }
        updateStep(PipelineStepId.CHECK_QEMU, PipelineStepStatus.RUNNING, strings.stepDetailInstallingQemu)
        appendLog(LogLevel.INFO, strings.stepDetailInstallingQemu)

        try {
            installQemuUseCase().collect { status ->
                _uiState.update { it.copy(qemuStatus = status) }
                when (status) {
                    QemuInstallStatus.Checking, is QemuInstallStatus.NotInstalled -> Unit
                    is QemuInstallStatus.Installing -> {
                        updateStep(PipelineStepId.CHECK_QEMU, PipelineStepStatus.RUNNING, status.detail)
                        appendLog(LogLevel.INFO, "QEMU: ${status.detail}")
                    }
                    is QemuInstallStatus.Ready -> {
                        succeeded = true
                        updateStep(
                            PipelineStepId.CHECK_QEMU,
                            PipelineStepStatus.COMPLETED,
                            status.version,
                            elapsedMs = currentEpochMillis() - startedAt,
                        )
                        appendLog(LogLevel.SUCCESS, "QEMU listo: ${status.version} (${status.binaryPath}).")
                    }
                    is QemuInstallStatus.Failed -> {
                        succeeded = false
                        updateStep(
                            PipelineStepId.CHECK_QEMU,
                            PipelineStepStatus.FAILED,
                            status.message,
                            elapsedMs = currentEpochMillis() - startedAt,
                        )
                        _uiState.update { it.copy(errorMessage = status.message) }
                        appendLog(LogLevel.ERROR, status.message)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            _uiState.update { it.copy(isInstallingQemu = false) }
        }
        return succeeded
    }

    private fun startDiskScan() {
        if (_uiState.value.isBusy) return
        activeJob = viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null) }
            val activeSessions = getActiveMountSessionsUseCase()
            if (activeSessions.isNotEmpty()) {
                _uiState.update { state ->
                    state.copy(
                        mountedSessions = state.mountedSessions + activeSessions.associateBy { it.deviceIdentifier },
                    )
                }
                activeSessions.forEach { session ->
                    appendLog(
                        LogLevel.SUCCESS,
                        strings.logSessionRestored(session.volumePath, session.deviceIdentifier),
                    )
                }
            }

            executeDiskScan()
        }
    }

    private fun removeAlpineImage() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            val result = removeAlpineImageUseCase()
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            alpineStatus = AlpineDownloadStatus.NotDownloaded,
                            userMessage = strings.msgAlpineCacheRemoved,
                        )
                    }
                    updateStep(PipelineStepId.CHECK_ALPINE, PipelineStepStatus.PENDING, "")
                    updateStep(PipelineStepId.DOWNLOAD_ALPINE, PipelineStepStatus.PENDING, "")
                    appendLog(LogLevel.INFO, strings.msgAlpineCacheRemoved)
                },
                onFailure = { error ->
                    val msg = error.message ?: strings.msgAlpineUnexpectedError
                    _uiState.update { it.copy(errorMessage = msg) }
                    appendLog(LogLevel.ERROR, msg)
                },
            )
        }
    }

    private fun cancelActiveOperation() {
        val job = activeJob
        if (job != null && job.isActive) {
            job.cancel()
            activeJob = null
            _uiState.update { state ->
                val resetAlpine = if (state.alpineStatus is AlpineDownloadStatus.Downloading ||
                    state.alpineStatus is AlpineDownloadStatus.Checking ||
                    state.alpineStatus is AlpineDownloadStatus.Verifying
                ) {
                    AlpineDownloadStatus.NotDownloaded
                } else {
                    state.alpineStatus
                }
                val resetQemu = if (state.qemuStatus is QemuInstallStatus.Installing) {
                    QemuInstallStatus.NotInstalled(homebrewAvailable = true)
                } else {
                    state.qemuStatus
                }
                state.copy(
                    isDownloadingAlpine = false,
                    isInstallingQemu = false,
                    isScanningDisks = false,
                    probingDeviceId = null,
                    mountingDeviceId = null,
                    mountStatusDetail = null,
                    alpineStatus = resetAlpine,
                    qemuStatus = resetQemu,
                    userMessage = strings.msgOperationCanceled,
                )
            }
            appendLog(LogLevel.WARNING, strings.logOperationCanceled)
        }
    }

    private suspend fun executeAlpineFlow(forceRedownload: Boolean): Boolean {
        val checkStartedAt = currentEpochMillis()
        var downloadStartedAt = 0L
        var lastLoggedPercent = -1
        var succeeded = false

        _uiState.update { it.copy(isDownloadingAlpine = true) }
        updateStep(PipelineStepId.CHECK_ALPINE, PipelineStepStatus.RUNNING, strings.stepDetailCheckingCacheAndManifest)
        appendLog(LogLevel.INFO, strings.stepDetailCheckingCacheAndManifest)

        try {
            downloadAlpineImageUseCase(forceRedownload).collect { status ->
                _uiState.update { it.copy(alpineStatus = status) }
                when (status) {
                    AlpineDownloadStatus.NotDownloaded -> Unit
                    AlpineDownloadStatus.Checking -> Unit
                    is AlpineDownloadStatus.Downloading -> {
                        if (downloadStartedAt == 0L) {
                            downloadStartedAt = currentEpochMillis()
                            updateStep(
                                PipelineStepId.CHECK_ALPINE,
                                PipelineStepStatus.COMPLETED,
                                "Versión ${status.release.version} (${status.release.flavor})",
                                elapsedMs = currentEpochMillis() - checkStartedAt,
                            )
                            appendLog(
                                LogLevel.INFO,
                                "Descargando ${status.release.fileName} (${formatBytes(status.totalBytes)})...",
                            )
                        }
                        val pct = (status.progress * 100f).toInt()
                        updateStep(
                            PipelineStepId.DOWNLOAD_ALPINE,
                            PipelineStepStatus.RUNNING,
                            "$pct% — ${formatBytes(status.bytesDownloaded)} / ${formatBytes(status.totalBytes)}",
                        )
                        if (pct >= lastLoggedPercent + 20 || (pct == 100 && lastLoggedPercent != 100)) {
                            lastLoggedPercent = pct
                            appendLog(LogLevel.INFO, "Descarga Alpine: $pct% (${formatBytes(status.bytesDownloaded)}).")
                        }
                    }

                    is AlpineDownloadStatus.Verifying -> {
                        updateStep(
                            PipelineStepId.DOWNLOAD_ALPINE,
                            PipelineStepStatus.RUNNING,
                            strings.stepDetailVerifyingSha256,
                        )
                        appendLog(LogLevel.INFO, strings.alpineVerifying(status.release.fileName))
                    }

                    is AlpineDownloadStatus.Ready -> {
                        succeeded = true
                        if (status.fromCache) {
                            updateStep(
                                PipelineStepId.CHECK_ALPINE,
                                PipelineStepStatus.COMPLETED,
                                strings.stepDetailCached(status.fileName),
                                elapsedMs = currentEpochMillis() - checkStartedAt,
                            )
                            updateStep(
                                PipelineStepId.DOWNLOAD_ALPINE,
                                PipelineStepStatus.SKIPPED,
                                strings.stepDetailAlreadyDownloaded(formatBytes(status.sizeBytes)),
                                elapsedMs = 0L,
                            )
                            appendLog(LogLevel.SUCCESS, "Imagen Alpine lista desde caché: ${status.fileName}.")
                        } else {
                            updateStep(
                                PipelineStepId.DOWNLOAD_ALPINE,
                                PipelineStepStatus.COMPLETED,
                                "${status.fileName} verificado (SHA-256 OK)",
                                elapsedMs = if (downloadStartedAt > 0L) currentEpochMillis() - downloadStartedAt else null,
                            )
                            appendLog(
                                LogLevel.SUCCESS,
                                "Alpine ${status.fileName} descargado y verificado con SHA-256.",
                            )
                        }
                    }

                    is AlpineDownloadStatus.Failed -> {
                        succeeded = false
                        val targetStep = if (downloadStartedAt == 0L) {
                            PipelineStepId.CHECK_ALPINE
                        } else {
                            PipelineStepId.DOWNLOAD_ALPINE
                        }
                        updateStep(
                            targetStep,
                            PipelineStepStatus.FAILED,
                            status.message,
                            elapsedMs = currentEpochMillis() - (if (downloadStartedAt == 0L) checkStartedAt else downloadStartedAt),
                        )
                        _uiState.update { it.copy(errorMessage = status.message) }
                        appendLog(LogLevel.ERROR, status.message)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: strings.msgAlpineUnexpectedError
            _uiState.update { it.copy(alpineStatus = AlpineDownloadStatus.Failed(msg), errorMessage = msg) }
            updateStep(PipelineStepId.DOWNLOAD_ALPINE, PipelineStepStatus.FAILED, msg)
            appendLog(LogLevel.ERROR, msg)
        } finally {
            _uiState.update { it.copy(isDownloadingAlpine = false) }
        }
        return succeeded
    }

    private suspend fun executeDiskScan() {
        val startedAt = currentEpochMillis()
        _uiState.update { it.copy(isScanningDisks = true) }
        updateStep(PipelineStepId.SCAN_DISKS, PipelineStepStatus.RUNNING, strings.stepDetailQueryingDiskutil)
        updateStep(PipelineStepId.CLASSIFY_EXT4, PipelineStepStatus.PENDING, "")
        appendLog(LogLevel.INFO, strings.logScanningDisks)

        try {
            val result = detectExt4DisksUseCase()
            result.fold(
                onSuccess = { report ->
                    val elapsed = currentEpochMillis() - startedAt
                    _uiState.update { it.copy(scanReport = report, errorMessage = null) }
                    updateStep(
                        PipelineStepId.SCAN_DISKS,
                        PipelineStepStatus.COMPLETED,
                        strings.stepDetailDisksFound(report.totalPhysicalDisks, report.totalScannedPartitions),
                        elapsedMs = elapsed,
                    )
                    val candidateCount = report.ext4Candidates.size
                    updateStep(
                        PipelineStepId.CLASSIFY_EXT4,
                        if (candidateCount > 0) PipelineStepStatus.COMPLETED else PipelineStepStatus.SKIPPED,
                        if (candidateCount > 0) {
                            strings.stepDetailCandidatesFound(candidateCount)
                        } else {
                            strings.stepDetailNoCandidates
                        },
                        elapsedMs = 0L,
                    )
                    appendLog(
                        if (candidateCount > 0) LogLevel.SUCCESS else LogLevel.INFO,
                        strings.logScanCompleted(candidateCount, report.totalPhysicalDisks),
                    )
                    report.noteKeys.forEach { noteKey ->
                        appendLog(LogLevel.WARNING, strings.scanNoteText(noteKey))
                    }
                    report.notes.forEach { note ->
                        appendLog(LogLevel.WARNING, note)
                    }
                },
                onFailure = { error ->
                    val msg = error.message ?: strings.msgScanError
                    _uiState.update { it.copy(errorMessage = msg) }
                    updateStep(
                        PipelineStepId.SCAN_DISKS,
                        PipelineStepStatus.FAILED,
                        msg,
                        elapsedMs = currentEpochMillis() - startedAt,
                    )
                    appendLog(LogLevel.ERROR, msg)
                },
            )
        } catch (e: CancellationException) {
            throw e
        } finally {
            _uiState.update { it.copy(isScanningDisks = false) }
        }
    }

    private fun resetPipeline() {
        _uiState.update { it.copy(steps = DetectionState.defaultSteps()) }
    }

    private fun updateStep(
        stepId: PipelineStepId,
        status: PipelineStepStatus,
        detail: String,
        elapsedMs: Long? = null,
    ) {
        _uiState.update { state ->
            state.copy(
                steps = state.steps.map { step ->
                    if (step.id == stepId) {
                        step.copy(status = status, detail = detail, elapsedMs = elapsedMs ?: step.elapsedMs)
                    } else {
                        step
                    }
                },
            )
        }
    }

    private fun formatStepCounter(stepNumber: Int, totalSteps: Int, message: String): String =
        if (stepNumber > 0 && totalSteps > 0) "($stepNumber/$totalSteps) $message" else message

    private fun appendLog(level: LogLevel, message: String) {
        val timestamp = currentFormattedTime()
        val entry = LogEntry(
            timestamp = timestamp,
            level = level,
            message = message,
        )
        appendLogUseCase(timestamp, level.name, message)
        _uiState.update { state ->
            state.copy(logs = (state.logs + entry).takeLast(MAX_LOG_ENTRIES))
        }
    }

    companion object {
        private const val MAX_LOG_ENTRIES = 250
    }
}
