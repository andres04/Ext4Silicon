package io.github.andres04.ext4silicon.presentation.detection

import org.koin.dsl.module

val detectionModule = module {
    factory {
        DetectionViewModel(
            getAlpineStatusUseCase = get(),
            downloadAlpineImageUseCase = get(),
            removeAlpineImageUseCase = get(),
            getQemuStatusUseCase = get(),
            installQemuUseCase = get(),
            detectExt4DisksUseCase = get(),
            appendLogUseCase = get(),
            getActiveMountSessionsUseCase = get(),
            probePartitionEncryptionUseCase = get(),
            mountPartitionUseCase = get(),
            unmountPartitionUseCase = get(),
            openMountedVolumeUseCase = get(),
            openFullDiskAccessSettingsUseCase = get(),
            getAppPreferencesUseCase = get(),
            setAppLanguageUseCase = get(),
            setAppThemeModeUseCase = get(),
        )
    }
}
