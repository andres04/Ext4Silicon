package io.github.andres04.ext4silicon.presentation.detection

import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.model.AlpineRelease
import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.AppPreferences
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.domain.model.DetectionMethod
import io.github.andres04.ext4silicon.domain.model.DiskConnectionType
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.DiskScanReport
import io.github.andres04.ext4silicon.domain.model.Ext4CandidateStatus
import io.github.andres04.ext4silicon.domain.model.FullDiskAccessRequiredException
import io.github.andres04.ext4silicon.domain.model.InvalidMacAdminPasswordException
import io.github.andres04.ext4silicon.domain.model.MacAdminPasswordRequiredException
import io.github.andres04.ext4silicon.domain.model.MountProgress
import io.github.andres04.ext4silicon.domain.model.MountSession
import io.github.andres04.ext4silicon.domain.model.PartitionEncryptionProbe
import io.github.andres04.ext4silicon.domain.model.QemuInstallStatus
import io.github.andres04.ext4silicon.domain.repository.ActivityLogRepository
import io.github.andres04.ext4silicon.domain.repository.AlpineRepository
import io.github.andres04.ext4silicon.domain.repository.DiskRepository
import io.github.andres04.ext4silicon.domain.repository.MountRepository
import io.github.andres04.ext4silicon.domain.repository.PreferencesRepository
import io.github.andres04.ext4silicon.domain.repository.QemuRepository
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DetectionViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        alpineRepo: AlpineRepository = FakeAlpineRepository(),
        qemuRepo: QemuRepository = FakeQemuRepository(initialStatus = readyQemuStatus()),
        diskRepo: DiskRepository = FakeDiskRepository(),
        logRepo: ActivityLogRepository = FakeActivityLogRepository(),
        mountRepo: MountRepository = FakeMountRepository(),
        prefsRepo: PreferencesRepository = FakePreferencesRepository(),
        autoInitialize: Boolean = false,
    ): DetectionViewModel = DetectionViewModel(
        getAlpineStatusUseCase = GetAlpineStatusUseCase(alpineRepo),
        downloadAlpineImageUseCase = DownloadAlpineImageUseCase(alpineRepo),
        removeAlpineImageUseCase = RemoveAlpineImageUseCase(alpineRepo),
        getQemuStatusUseCase = GetQemuStatusUseCase(qemuRepo),
        installQemuUseCase = InstallQemuUseCase(qemuRepo),
        detectExt4DisksUseCase = DetectExt4DisksUseCase(diskRepo),
        appendLogUseCase = AppendLogUseCase(logRepo),
        getActiveMountSessionsUseCase = GetActiveMountSessionsUseCase(mountRepo),
        probePartitionEncryptionUseCase = ProbePartitionEncryptionUseCase(mountRepo),
        mountPartitionUseCase = MountPartitionUseCase(mountRepo),
        unmountPartitionUseCase = UnmountPartitionUseCase(mountRepo),
        openMountedVolumeUseCase = OpenMountedVolumeUseCase(mountRepo),
        openFullDiskAccessSettingsUseCase = OpenFullDiskAccessSettingsUseCase(mountRepo),
        getAppPreferencesUseCase = GetAppPreferencesUseCase(prefsRepo),
        setAppLanguageUseCase = SetAppLanguageUseCase(prefsRepo),
        setAppThemeModeUseCase = SetAppThemeModeUseCase(prefsRepo),
        autoInitialize = autoInitialize,
    )

    @Test
    fun selectingLanguageAndTogglingThemeUpdatesStateAndPersists() = runTest(testDispatcher) {
        val prefsRepo = FakePreferencesRepository(
            AppPreferences(language = AppLanguage.ENGLISH, themeMode = AppThemeMode.DARK),
        )
        val viewModel = createViewModel(prefsRepo = prefsRepo)

        assertEquals(AppLanguage.ENGLISH, viewModel.uiState.value.language)
        assertEquals(AppThemeMode.DARK, viewModel.uiState.value.themeMode)

        viewModel.onEvent(DetectionEvents.OnSelectLanguage(AppLanguage.JAPANESE))
        assertEquals(AppLanguage.JAPANESE, viewModel.uiState.value.language)
        assertEquals(AppLanguage.JAPANESE, prefsRepo.getPreferences().language)

        viewModel.onEvent(DetectionEvents.OnToggleThemeMode)
        assertEquals(AppThemeMode.LIGHT, viewModel.uiState.value.themeMode)
        assertEquals(AppThemeMode.LIGHT, prefsRepo.getPreferences().themeMode)

        viewModel.onEvent(DetectionEvents.OnToggleThemeMode)
        assertEquals(AppThemeMode.DARK, viewModel.uiState.value.themeMode)
        assertEquals(AppThemeMode.DARK, prefsRepo.getPreferences().themeMode)
    }

    @Test
    fun runFullPhase1DownloadsAlpineInstallsQemuAndScansDrives() = runTest(testDispatcher) {
        val fakeLogRepo = FakeActivityLogRepository()
        val vm = createViewModel(
            qemuRepo = FakeQemuRepository(initialStatus = QemuInstallStatus.NotInstalled(homebrewAvailable = true)),
            logRepo = fakeLogRepo,
            autoInitialize = false,
        )

        vm.onEvent(DetectionEvents.OnRunFullPhase1Clicked)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isBusy)
        assertIs<AlpineDownloadStatus.Ready>(state.alpineStatus)
        assertIs<QemuInstallStatus.Ready>(state.qemuStatus)
        assertTrue(state.isEnvironmentReady)
        assertEquals(1, state.scanReport?.ext4Candidates?.size)
        assertEquals(1, state.displayedPartitions.size)
        assertTrue(fakeLogRepo.entries.isNotEmpty())
        assertEquals("/tmp/ext4silicon.log", state.logFilePath)

        vm.onEvent(DetectionEvents.OnToggleShowAllPartitions)
        assertTrue(vm.uiState.value.showAllPartitions)
        assertEquals(2, vm.uiState.value.displayedPartitions.size)

        vm.onEvent(DetectionEvents.OnClearLogsClicked)
        assertTrue(vm.uiState.value.logs.isEmpty())
    }

    @Test
    fun startupOpensSetupPopupWhenQemuOrAlpineMissing() = runTest(testDispatcher) {
        val vm = createViewModel(
            alpineRepo = FakeAlpineRepository(initialStatus = readyAlpineStatus()),
            qemuRepo = FakeQemuRepository(initialStatus = QemuInstallStatus.NotInstalled(homebrewAvailable = true)),
            autoInitialize = true,
        )
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.showAlpineSetupDialog)
        assertFalse(state.isEnvironmentReady)
        assertEquals(1, state.scanReport?.ext4Candidates?.size)

        vm.onEvent(DetectionEvents.OnInstallQemuClicked)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isEnvironmentReady)
    }

    @Test
    fun startupKeepsSetupPopupClosedWhenBothAlpineAndQemuReady() = runTest(testDispatcher) {
        val vm = createViewModel(
            alpineRepo = FakeAlpineRepository(initialStatus = readyAlpineStatus()),
            qemuRepo = FakeQemuRepository(initialStatus = readyQemuStatus()),
            autoInitialize = true,
        )
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.showAlpineSetupDialog)
        assertTrue(state.isEnvironmentReady)
        assertEquals(1, state.scanReport?.ext4Candidates?.size)
    }

    @Test
    fun mountUnencryptedPartitionMountsDirectlyWithoutLuksPopup() = runTest(testDispatcher) {
        val mountRepo = FakeMountRepository(probeResult = PartitionEncryptionProbe.PLAIN_EXT4)
        val vm = createViewModel(
            alpineRepo = FakeAlpineRepository(initialStatus = readyAlpineStatus()),
            mountRepo = mountRepo,
            autoInitialize = true,
        )
        advanceUntilIdle()

        val candidate = vm.uiState.value.displayedPartitions.first()
        vm.onEvent(DetectionEvents.OnMountPartitionClicked(candidate))
        advanceUntilIdle()

        val state = vm.uiState.value
        assertNull(state.luksDialogPartition)
        val session = state.mountedSessions[candidate.deviceIdentifier]
        assertNotNull(session)
        assertFalse(session.isEncrypted)
        assertEquals(Ext4CandidateStatus.CONFIRMED_EXT4, state.displayedPartitions.first().status)

        vm.onEvent(DetectionEvents.OnUnmountPartitionClicked(session))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.mountedSessions.isEmpty())
    }

    @Test
    fun mountEncryptedPartitionPromptsMacAdminThenLuksPassphrase() = runTest(testDispatcher) {
        val mountRepo = FakeMountRepository(
            probeResult = PartitionEncryptionProbe.LUKS_ENCRYPTED,
            requiredMacAdminPassword = "mac-password",
            expectedPassphrase = "secret-pass",
        )
        val vm = createViewModel(
            alpineRepo = FakeAlpineRepository(initialStatus = readyAlpineStatus()),
            mountRepo = mountRepo,
            autoInitialize = true,
        )
        advanceUntilIdle()

        val candidate = vm.uiState.value.displayedPartitions.first()
        vm.onEvent(DetectionEvents.OnMountPartitionClicked(candidate))
        advanceUntilIdle()

        // First prompts macOS admin password dialog with non-empty username
        val adminDialog = vm.uiState.value.macAdminDialog
        assertNotNull(adminDialog)
        assertTrue(adminDialog.username.isNotBlank())

        // Wrong macOS password keeps dialog open with inline error
        vm.onEvent(DetectionEvents.OnSubmitMacAdminPassword("wrong-mac".toCharArray()))
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.macAdminDialog?.errorMessage)

        // Correct macOS password completes probe -> opens LUKS popup
        vm.onEvent(DetectionEvents.OnSubmitMacAdminPassword("mac-password".toCharArray()))
        advanceUntilIdle()
        assertNull(vm.uiState.value.macAdminDialog)
        assertNotNull(vm.uiState.value.luksDialogPartition)
        assertEquals(Ext4CandidateStatus.POSSIBLE_LUKS, vm.uiState.value.displayedPartitions.first().status)

        // Wrong LUKS passphrase keeps LUKS popup open
        vm.onEvent(DetectionEvents.OnSubmitLuksPassphrase("wrong".toCharArray()))
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.luksDialogPartition)
        assertNotNull(vm.uiState.value.luksDialogError)

        // Correct LUKS passphrase closes popup and mounts
        vm.onEvent(DetectionEvents.OnSubmitLuksPassphrase("secret-pass".toCharArray()))
        advanceUntilIdle()
        assertNull(vm.uiState.value.luksDialogPartition)
        val session = vm.uiState.value.mountedSessions[candidate.deviceIdentifier]
        assertNotNull(session)
        assertTrue(session.isEncrypted)
    }

    @Test
    fun fullDiskAccessDenialAutomaticallyOpensPrivacySettingsAndDialog() = runTest(testDispatcher) {
        val mountRepo = FakeMountRepository(
            probeFailure = FullDiskAccessRequiredException("/dev/rdisk4s2", "Operation not permitted"),
        )
        val vm = createViewModel(
            alpineRepo = FakeAlpineRepository(initialStatus = readyAlpineStatus()),
            mountRepo = mountRepo,
            autoInitialize = true,
        )
        advanceUntilIdle()

        val candidate = vm.uiState.value.displayedPartitions.first()
        vm.onEvent(DetectionEvents.OnMountPartitionClicked(candidate))
        advanceUntilIdle()

        assertTrue(vm.uiState.value.showFullDiskAccessDialog)
        assertEquals(1, mountRepo.settingsOpenedCount)

        vm.onEvent(DetectionEvents.OnDismissFullDiskAccessDialog)
        assertFalse(vm.uiState.value.showFullDiskAccessDialog)
    }

    @Test
    fun startupRecoversAlreadyRunningMountSessionsWithoutRestartingVm() = runTest(testDispatcher) {
        val existingSession = MountSession(
            deviceIdentifier = "disk4s1",
            rawDeviceNode = "/dev/rdisk4s1",
            shareName = "NVMe_USB",
            volumePath = "/Volumes/NVMe_USB",
            smbPort = 445,
            isEncrypted = true,
            isReadOnly = false,
        )
        val mountRepo = FakeMountRepository(initialActiveSessions = listOf(existingSession))
        val vm = createViewModel(
            alpineRepo = FakeAlpineRepository(initialStatus = readyAlpineStatus()),
            mountRepo = mountRepo,
            autoInitialize = true,
        )
        advanceUntilIdle()

        val recovered = vm.uiState.value.mountedSessions["disk4s1"]
        assertNotNull(recovered)
        assertEquals("/Volumes/NVMe_USB", recovered.volumePath)
    }

    private fun readyAlpineStatus(): AlpineDownloadStatus.Ready = AlpineDownloadStatus.Ready(
        fileName = "alpine-virt-3.25.1-aarch64.iso",
        localPath = "/tmp/alpine-virt-3.25.1-aarch64.iso",
        sizeBytes = 1000L,
        flavor = "alpine-virt",
        version = "3.25.1",
        sha256Verified = true,
        fromCache = true,
    )

    private fun readyQemuStatus(): QemuInstallStatus.Ready = QemuInstallStatus.Ready(
        binaryPath = "/opt/homebrew/bin/qemu-system-aarch64",
        version = "QEMU emulator version 10.2.0",
    )

    private class FakeActivityLogRepository : ActivityLogRepository {
        val entries = mutableListOf<String>()
        override fun append(timestamp: String, level: String, message: String) {
            entries.add("[$timestamp] [$level] $message")
        }
        override fun logFilePath(): String = "/tmp/ext4silicon.log"
    }

    private class FakeQemuRepository(
        initialStatus: QemuInstallStatus = QemuInstallStatus.NotInstalled(homebrewAvailable = true),
    ) : QemuRepository {
        private var currentStatus: QemuInstallStatus = initialStatus

        override suspend fun getStatus(): QemuInstallStatus = currentStatus

        override fun installQemu(): Flow<QemuInstallStatus> = flow {
            emit(QemuInstallStatus.Installing("Pouring qemu..."))
            val ready = QemuInstallStatus.Ready(
                binaryPath = "/opt/homebrew/bin/qemu-system-aarch64",
                version = "QEMU emulator version 10.2.0",
            )
            currentStatus = ready
            emit(ready)
        }
    }

    private class FakeAlpineRepository(
        initialStatus: AlpineDownloadStatus = AlpineDownloadStatus.NotDownloaded,
    ) : AlpineRepository {
        private var currentStatus: AlpineDownloadStatus = initialStatus

        override suspend fun getLocalStatus(): AlpineDownloadStatus = currentStatus

        override suspend fun fetchLatestRelease(): Result<AlpineRelease> {
            return Result.success(
                AlpineRelease(
                    flavor = "alpine-virt",
                    arch = "aarch64",
                    branch = "v3.25",
                    version = "3.25.1",
                    fileName = "alpine-virt-3.25.1-aarch64.iso",
                    downloadUrl = "https://example.invalid/alpine-virt.iso",
                    sizeBytes = 1000L,
                    sha256 = "abc",
                    releaseDate = "2026-12-15",
                ),
            )
        }

        override fun downloadRelease(release: AlpineRelease): Flow<AlpineDownloadStatus> = flow {
            emit(AlpineDownloadStatus.Downloading(release, 500L, 1000L))
            emit(AlpineDownloadStatus.Verifying(release))
            val ready = AlpineDownloadStatus.Ready(
                fileName = release.fileName,
                localPath = "/tmp/${release.fileName}",
                sizeBytes = 1000L,
                flavor = release.flavor,
                version = release.version,
                sha256Verified = true,
                fromCache = false,
            )
            currentStatus = ready
            emit(ready)
        }

        override suspend fun removeLocalImage(): Result<Unit> {
            currentStatus = AlpineDownloadStatus.NotDownloaded
            return Result.success(Unit)
        }

        override fun storageDirectoryPath(): String = "/tmp/alpine"
    }

    private class FakeDiskRepository : DiskRepository {
        override suspend fun detectExt4Disks(): Result<DiskScanReport> {
            val ext4 = DiskPartition(
                deviceIdentifier = "disk4s1",
                deviceNode = "/dev/disk4s1",
                rawDeviceNode = "/dev/rdisk4s1",
                parentDiskIdentifier = "disk4",
                diskName = "NVMe USB",
                diskUuid = "UUID-EXT4",
                volumeUuid = null,
                volumeName = null,
                contentType = "Linux Filesystem",
                filesystemType = null,
                mountPoint = null,
                sizeBytes = 1_000_000L,
                isInternal = false,
                isRemovable = true,
                isEjectable = true,
                connectionType = DiskConnectionType.USB,
                status = Ext4CandidateStatus.LINUX_PARTITION,
                detectionMethod = DetectionMethod.DISKUTIL_LINUX_GPT,
                statusReason = "Partición GPT Linux",
            )
            val apfs = ext4.copy(
                deviceIdentifier = "disk0s1",
                deviceNode = "/dev/disk0s1",
                rawDeviceNode = "/dev/rdisk0s1",
                isInternal = true,
                connectionType = DiskConnectionType.INTERNAL,
                status = Ext4CandidateStatus.NON_LINUX,
            )
            return Result.success(
                DiskScanReport(
                    totalPhysicalDisks = 2,
                    totalScannedPartitions = 2,
                    allPartitions = listOf(ext4, apfs),
                    ext4Candidates = listOf(ext4),
                    notes = emptyList(),
                ),
            )
        }
    }

    private class FakeMountRepository(
        private val initialActiveSessions: List<MountSession> = emptyList(),
        private val probeResult: PartitionEncryptionProbe = PartitionEncryptionProbe.PLAIN_EXT4,
        private val probeFailure: Throwable? = null,
        private val requiredMacAdminPassword: String? = null,
        private val expectedPassphrase: String? = null,
    ) : MountRepository {
        var settingsOpenedCount: Int = 0
            private set

        override suspend fun getActiveSessions(): List<MountSession> = initialActiveSessions

        override suspend fun probeEncryption(
            partition: DiskPartition,
            macAdminPassword: CharArray?,
        ): Result<PartitionEncryptionProbe> {
            probeFailure?.let { return Result.failure(it) }
            if (requiredMacAdminPassword != null) {
                if (macAdminPassword == null) {
                    return Result.failure(MacAdminPasswordRequiredException("Contraseña requerida"))
                }
                if (macAdminPassword.concatToString() != requiredMacAdminPassword) {
                    return Result.failure(InvalidMacAdminPasswordException())
                }
            }
            return Result.success(probeResult)
        }

        override fun mountPartition(
            partition: DiskPartition,
            alpineIsoPath: String,
            luksPassphrase: CharArray?,
            macAdminPassword: CharArray?,
        ): Flow<MountProgress> = flow {
            emit(MountProgress.Step("Iniciando microVM..."))
            if (expectedPassphrase != null) {
                val provided = luksPassphrase?.concatToString().orEmpty()
                if (provided != expectedPassphrase) {
                    emit(MountProgress.WrongPassphrase("Clave LUKS incorrecta."))
                    return@flow
                }
            }
            emit(
                MountProgress.Mounted(
                    MountSession(
                        deviceIdentifier = partition.deviceIdentifier,
                        rawDeviceNode = partition.rawDeviceNode,
                        shareName = "NVMe_USB",
                        volumePath = "/Volumes/NVMe_USB",
                        smbPort = 4445,
                        isEncrypted = luksPassphrase != null,
                        isReadOnly = partition.isInternal,
                    ),
                ),
            )
        }

        override fun unmountPartition(session: MountSession): Flow<MountProgress> = flow {
            emit(MountProgress.Unmounting("Desmontando..."))
            emit(MountProgress.Unmounted)
        }

        override suspend fun openInFinder(volumePath: String): Result<Unit> = Result.success(Unit)

        override suspend fun openFullDiskAccessSettings(): Result<Unit> {
            settingsOpenedCount++
            return Result.success(Unit)
        }
    }

    private class FakePreferencesRepository(
        private var current: AppPreferences = AppPreferences(),
    ) : PreferencesRepository {
        override fun getPreferences(): AppPreferences = current

        override fun setLanguage(language: AppLanguage) {
            current = current.copy(language = language)
        }

        override fun setThemeMode(themeMode: AppThemeMode) {
            current = current.copy(themeMode = themeMode)
        }
    }
}
