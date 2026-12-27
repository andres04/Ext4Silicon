package io.github.andres04.ext4silicon.presentation.detection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.presentation.detection.components.ActivityLogCard
import io.github.andres04.ext4silicon.presentation.detection.components.DetectionPreviewData
import io.github.andres04.ext4silicon.presentation.detection.components.DiskListCard
import io.github.andres04.ext4silicon.presentation.detection.components.HeaderBar
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme

@Composable
fun DetectionMobileContent(
    state: DetectionState,
    onEvent: (DetectionEvents) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HeaderBar(
            isBusy = state.isBusy,
            isEnvironmentReady = state.isEnvironmentReady,
            candidateCount = state.scanReport?.ext4Candidates?.size,
            selectedLanguage = state.language,
            themeMode = state.themeMode,
            onSelectLanguage = { onEvent(DetectionEvents.OnSelectLanguage(it)) },
            onToggleThemeMode = { onEvent(DetectionEvents.OnToggleThemeMode) },
            onOpenAbout = { onEvent(DetectionEvents.OnOpenAboutDialogClicked) },
            onScanDisks = { onEvent(DetectionEvents.OnScanDisksClicked) },
            onOpenAlpineSetup = { onEvent(DetectionEvents.OnOpenAlpineDialogClicked) },
            onCancel = { onEvent(DetectionEvents.OnCancelOperationClicked) },
        )

        DiskListCard(
            scanReport = state.scanReport,
            displayedPartitions = state.displayedPartitions,
            showAllPartitions = state.showAllPartitions,
            isBusy = state.isBusy,
            probingDeviceId = state.probingDeviceId,
            mountingDeviceId = state.mountingDeviceId,
            mountStatusDetail = state.mountStatusDetail,
            mountedSessions = state.mountedSessions,
            onToggleShowAll = { onEvent(DetectionEvents.OnToggleShowAllPartitions) },
            onMountClicked = { onEvent(DetectionEvents.OnMountPartitionClicked(it)) },
            onUnmountClicked = { onEvent(DetectionEvents.OnUnmountPartitionClicked(it)) },
            onOpenFinderClicked = { onEvent(DetectionEvents.OnOpenMountedVolumeClicked(it)) },
        )

        ActivityLogCard(
            logs = state.logs,
            logFilePath = state.logFilePath,
            onCopyConfirmed = { onEvent(DetectionEvents.OnLogsCopied) },
            onClearLogs = { onEvent(DetectionEvents.OnClearLogsClicked) },
        )
    }
}

@Preview(widthDp = 420, heightDp = 900)
@Composable
private fun DetectionMobileContentPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        DetectionMobileContent(
            state = DetectionPreviewData.sampleReadyState,
            onEvent = {},
        )
    }
}
