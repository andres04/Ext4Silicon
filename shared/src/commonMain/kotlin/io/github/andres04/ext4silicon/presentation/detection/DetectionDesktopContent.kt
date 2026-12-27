package io.github.andres04.ext4silicon.presentation.detection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
fun DetectionDesktopContent(
    state: DetectionState,
    onEvent: (DetectionEvents) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DiskListCard(
                scanReport = state.scanReport,
                displayedPartitions = state.displayedPartitions,
                showAllPartitions = state.showAllPartitions,
                isBusy = state.isBusy,
                probingDeviceId = state.probingDeviceId,
                mountingDeviceId = state.mountingDeviceId,
                mountStatusDetail = state.mountStatusDetail,
                mountedSessions = state.mountedSessions,
                fillHeight = true,
                onToggleShowAll = { onEvent(DetectionEvents.OnToggleShowAllPartitions) },
                onMountClicked = { onEvent(DetectionEvents.OnMountPartitionClicked(it)) },
                onUnmountClicked = { onEvent(DetectionEvents.OnUnmountPartitionClicked(it)) },
                onOpenFinderClicked = { onEvent(DetectionEvents.OnOpenMountedVolumeClicked(it)) },
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxHeight(),
            )

            ActivityLogCard(
                logs = state.logs,
                logFilePath = state.logFilePath,
                fillHeight = true,
                onCopyConfirmed = { onEvent(DetectionEvents.OnLogsCopied) },
                onClearLogs = { onEvent(DetectionEvents.OnClearLogsClicked) },
                modifier = Modifier
                    .weight(0.42f)
                    .fillMaxHeight(),
            )
        }
    }
}

@Preview(widthDp = 1040, heightDp = 760)
@Composable
private fun DetectionDesktopContentDarkPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        DetectionDesktopContent(
            state = DetectionPreviewData.sampleReadyState,
            onEvent = {},
        )
    }
}

@Preview(widthDp = 1040, heightDp = 760)
@Composable
private fun DetectionDesktopContentLightPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.LIGHT) {
        DetectionDesktopContent(
            state = DetectionPreviewData.sampleReadyState.copy(themeMode = AppThemeMode.LIGHT),
            onEvent = {},
        )
    }
}
