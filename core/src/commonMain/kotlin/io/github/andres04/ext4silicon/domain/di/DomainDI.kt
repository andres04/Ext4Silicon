package io.github.andres04.ext4silicon.domain.di

import io.github.andres04.ext4silicon.domain.repository.ActivityLogRepository
import io.github.andres04.ext4silicon.domain.repository.AlpineRepository
import io.github.andres04.ext4silicon.domain.repository.DiskRepository
import io.github.andres04.ext4silicon.domain.repository.MountRepository
import io.github.andres04.ext4silicon.domain.repository.PreferencesRepository
import io.github.andres04.ext4silicon.domain.repository.QemuRepository
import io.github.andres04.ext4silicon.domain.usecase.AppendLogUseCase
import io.github.andres04.ext4silicon.domain.usecase.ClassifyPartitionUseCase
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
import org.koin.dsl.module

object DomainDI {
    fun provideGetAlpineStatusUseCase(alpineRepository: AlpineRepository): GetAlpineStatusUseCase =
        GetAlpineStatusUseCase(alpineRepository)

    fun provideDownloadAlpineImageUseCase(alpineRepository: AlpineRepository): DownloadAlpineImageUseCase =
        DownloadAlpineImageUseCase(alpineRepository)

    fun provideRemoveAlpineImageUseCase(alpineRepository: AlpineRepository): RemoveAlpineImageUseCase =
        RemoveAlpineImageUseCase(alpineRepository)

    fun provideGetQemuStatusUseCase(qemuRepository: QemuRepository): GetQemuStatusUseCase =
        GetQemuStatusUseCase(qemuRepository)

    fun provideInstallQemuUseCase(qemuRepository: QemuRepository): InstallQemuUseCase =
        InstallQemuUseCase(qemuRepository)

    fun provideClassifyPartitionUseCase(): ClassifyPartitionUseCase =
        ClassifyPartitionUseCase()

    fun provideDetectExt4DisksUseCase(
        diskRepository: DiskRepository,
        classifyPartitionUseCase: ClassifyPartitionUseCase,
    ): DetectExt4DisksUseCase =
        DetectExt4DisksUseCase(diskRepository, classifyPartitionUseCase)

    fun provideAppendLogUseCase(activityLogRepository: ActivityLogRepository): AppendLogUseCase =
        AppendLogUseCase(activityLogRepository)

    fun provideProbePartitionEncryptionUseCase(mountRepository: MountRepository): ProbePartitionEncryptionUseCase =
        ProbePartitionEncryptionUseCase(mountRepository)

    fun provideMountPartitionUseCase(mountRepository: MountRepository): MountPartitionUseCase =
        MountPartitionUseCase(mountRepository)

    fun provideUnmountPartitionUseCase(mountRepository: MountRepository): UnmountPartitionUseCase =
        UnmountPartitionUseCase(mountRepository)

    fun provideOpenMountedVolumeUseCase(mountRepository: MountRepository): OpenMountedVolumeUseCase =
        OpenMountedVolumeUseCase(mountRepository)

    fun provideGetActiveMountSessionsUseCase(mountRepository: MountRepository): GetActiveMountSessionsUseCase =
        GetActiveMountSessionsUseCase(mountRepository)

    fun provideOpenFullDiskAccessSettingsUseCase(mountRepository: MountRepository): OpenFullDiskAccessSettingsUseCase =
        OpenFullDiskAccessSettingsUseCase(mountRepository)

    fun provideGetAppPreferencesUseCase(preferencesRepository: PreferencesRepository): GetAppPreferencesUseCase =
        GetAppPreferencesUseCase(preferencesRepository)

    fun provideSetAppLanguageUseCase(preferencesRepository: PreferencesRepository): SetAppLanguageUseCase =
        SetAppLanguageUseCase(preferencesRepository)

    fun provideSetAppThemeModeUseCase(preferencesRepository: PreferencesRepository): SetAppThemeModeUseCase =
        SetAppThemeModeUseCase(preferencesRepository)
}

val domainModule = module {
    factory { DomainDI.provideGetAlpineStatusUseCase(get()) }
    factory { DomainDI.provideDownloadAlpineImageUseCase(get()) }
    factory { DomainDI.provideRemoveAlpineImageUseCase(get()) }
    factory { DomainDI.provideGetQemuStatusUseCase(get()) }
    factory { DomainDI.provideInstallQemuUseCase(get()) }
    factory { DomainDI.provideClassifyPartitionUseCase() }
    factory { DomainDI.provideDetectExt4DisksUseCase(get(), get()) }
    factory { DomainDI.provideAppendLogUseCase(get()) }
    factory { DomainDI.provideGetActiveMountSessionsUseCase(get()) }
    factory { DomainDI.provideProbePartitionEncryptionUseCase(get()) }
    factory { DomainDI.provideMountPartitionUseCase(get()) }
    factory { DomainDI.provideUnmountPartitionUseCase(get()) }
    factory { DomainDI.provideOpenMountedVolumeUseCase(get()) }
    factory { DomainDI.provideOpenFullDiskAccessSettingsUseCase(get()) }
    factory { DomainDI.provideGetAppPreferencesUseCase(get()) }
    factory { DomainDI.provideSetAppLanguageUseCase(get()) }
    factory { DomainDI.provideSetAppThemeModeUseCase(get()) }
}
