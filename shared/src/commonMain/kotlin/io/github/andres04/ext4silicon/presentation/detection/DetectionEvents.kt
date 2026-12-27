package io.github.andres04.ext4silicon.presentation.detection

import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.MountSession

sealed interface DetectionEvents {
    data class OnSelectLanguage(val language: AppLanguage) : DetectionEvents
    data object OnToggleThemeMode : DetectionEvents
    data object OnOpenAboutDialogClicked : DetectionEvents
    data object OnDismissAboutDialog : DetectionEvents
    data object OnOpenAlpineDialogClicked : DetectionEvents
    data object OnDismissAlpineDialog : DetectionEvents
    data object OnPrepareAlpineClicked : DetectionEvents
    data object OnForceRedownloadAlpineClicked : DetectionEvents
    data object OnRemoveAlpineClicked : DetectionEvents
    data object OnInstallQemuClicked : DetectionEvents
    data object OnScanDisksClicked : DetectionEvents
    data object OnRunFullPhase1Clicked : DetectionEvents
    data object OnCancelOperationClicked : DetectionEvents
    data object OnToggleShowAllPartitions : DetectionEvents
    data object OnClearLogsClicked : DetectionEvents
    data object OnLogsCopied : DetectionEvents
    data object OnDismissError : DetectionEvents
    data object OnUserMessageConsumed : DetectionEvents

    // Mount, LUKS & macOS Admin events
    data class OnMountPartitionClicked(val partition: DiskPartition) : DetectionEvents
    class OnSubmitLuksPassphrase(val passphrase: CharArray) : DetectionEvents
    data object OnDismissLuksDialog : DetectionEvents
    class OnSubmitMacAdminPassword(val password: CharArray) : DetectionEvents
    data object OnDismissMacAdminDialog : DetectionEvents
    data class OnUnmountPartitionClicked(val session: MountSession) : DetectionEvents
    data class OnOpenMountedVolumeClicked(val volumePath: String) : DetectionEvents
    data object OnOpenFullDiskAccessSettingsClicked : DetectionEvents
    data object OnDismissFullDiskAccessDialog : DetectionEvents
}
