package io.github.andres04.ext4silicon.presentation.detection.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import io.github.andres04.ext4silicon.presentation.theme.Ext4Icons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.domain.model.QemuInstallStatus
import io.github.andres04.ext4silicon.presentation.detection.PipelineStep
import io.github.andres04.ext4silicon.presentation.i18n.LocalStrings
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme

@Composable
fun AlpineSetupDialog(
    alpineStatus: AlpineDownloadStatus,
    qemuStatus: QemuInstallStatus,
    storagePath: String,
    steps: List<PipelineStep>,
    isWorking: Boolean,
    isBusy: Boolean,
    onPrepareAllClicked: () -> Unit,
    onDownloadAlpineClicked: () -> Unit,
    onForceRedownloadAlpineClicked: () -> Unit,
    onRemoveAlpineClicked: () -> Unit,
    onInstallQemuClicked: () -> Unit,
    onCancelClicked: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = {
            if (!isWorking) onDismiss()
        },
        properties = DialogProperties(
            dismissOnBackPress = !isWorking,
            dismissOnClickOutside = !isWorking,
            usePlatformDefaultWidth = false,
        ),
    ) {
        AlpineSetupDialogContent(
            alpineStatus = alpineStatus,
            qemuStatus = qemuStatus,
            storagePath = storagePath,
            steps = steps,
            isWorking = isWorking,
            isBusy = isBusy,
            onPrepareAllClicked = onPrepareAllClicked,
            onDownloadAlpineClicked = onDownloadAlpineClicked,
            onForceRedownloadAlpineClicked = onForceRedownloadAlpineClicked,
            onRemoveAlpineClicked = onRemoveAlpineClicked,
            onInstallQemuClicked = onInstallQemuClicked,
            onCancelClicked = onCancelClicked,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun AlpineSetupDialogContent(
    alpineStatus: AlpineDownloadStatus,
    qemuStatus: QemuInstallStatus,
    storagePath: String,
    steps: List<PipelineStep>,
    isWorking: Boolean,
    isBusy: Boolean,
    onPrepareAllClicked: () -> Unit,
    onDownloadAlpineClicked: () -> Unit,
    onForceRedownloadAlpineClicked: () -> Unit,
    onRemoveAlpineClicked: () -> Unit,
    onInstallQemuClicked: () -> Unit,
    onCancelClicked: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val isAlpineReady = alpineStatus is AlpineDownloadStatus.Ready
    val isQemuReady = qemuStatus is QemuInstallStatus.Ready
    val isAllReady = isAlpineReady && isQemuReady
    val bodyScroll = rememberScrollState()

    Surface(
        modifier = modifier
            .padding(24.dp)
            .widthIn(min = 340.dp, max = 620.dp)
            .heightIn(max = 780.dp),
        color = Ext4Colors.Background,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Ext4Colors.Border),
        shadowElevation = 24.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Wizard header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ext4Colors.Surface)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Ext4Colors.PrimaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Ext4Icons.SettingsApplications,
                            contentDescription = null,
                            tint = Ext4Colors.Primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column {
                        Text(
                            text = strings.setupDialogTitle,
                            color = Ext4Colors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (isAllReady) {
                                strings.setupDialogSubtitleReady
                            } else {
                                strings.setupDialogSubtitleNeeded
                            },
                            color = Ext4Colors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    enabled = !isWorking,
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = strings.close,
                        tint = if (isWorking) Ext4Colors.TextMuted else Ext4Colors.TextSecondary,
                    )
                }
            }

            HorizontalDivider(color = Ext4Colors.Border)

            // Scrollable body: Alpine + QEMU + Pipeline
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(bodyScroll)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AlpineImageCard(
                    status = alpineStatus,
                    storagePath = storagePath,
                    isBusy = isBusy,
                    onDownloadClicked = onDownloadAlpineClicked,
                    onForceRedownloadClicked = onForceRedownloadAlpineClicked,
                    onRemoveClicked = onRemoveAlpineClicked,
                )

                QemuEngineCard(
                    status = qemuStatus,
                    isBusy = isBusy,
                    onInstallClicked = onInstallQemuClicked,
                )

                PipelineCard(steps = steps)
            }

            HorizontalDivider(color = Ext4Colors.Border)

            // Wizard footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ext4Colors.Surface)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isWorking) {
                    OutlinedButton(
                        onClick = onCancelClicked,
                        border = BorderStroke(1.dp, Ext4Colors.Error.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            tint = Ext4Colors.Error,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(strings.actionCancel, color = Ext4Colors.Error)
                    }
                } else if (isAllReady) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Ext4Colors.Success,
                            contentColor = Color.White,
                        ),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(strings.actionContinue, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    TextButton(onClick = onDismiss) {
                        Text(strings.actionLater, color = Ext4Colors.TextSecondary)
                    }
                    Spacer(Modifier.width(8.dp))
                    val primaryActionLabel = when {
                        !isAlpineReady && !isQemuReady -> strings.actionDownloadAlpineAndQemu
                        !isAlpineReady -> strings.actionDownloadAlpine
                        else -> strings.actionInstallQemu
                    }
                    Button(
                        onClick = {
                            when {
                                !isAlpineReady && !isQemuReady -> onPrepareAllClicked()
                                !isAlpineReady -> onDownloadAlpineClicked()
                                else -> onInstallQemuClicked()
                            }
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Ext4Colors.Primary,
                            contentColor = Color.White,
                        ),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            imageVector = Ext4Icons.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(primaryActionLabel, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Preview(widthDp = 640, heightDp = 780)
@Composable
private fun AlpineSetupDialogContentDarkPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        AlpineSetupDialogContent(
            alpineStatus = DetectionPreviewData.sampleReadyState.alpineStatus,
            qemuStatus = DetectionPreviewData.sampleReadyState.qemuStatus,
            storagePath = DetectionPreviewData.sampleReadyState.alpineStoragePath,
            steps = DetectionPreviewData.sampleSteps,
            isWorking = false,
            isBusy = false,
            onPrepareAllClicked = {},
            onDownloadAlpineClicked = {},
            onForceRedownloadAlpineClicked = {},
            onRemoveAlpineClicked = {},
            onInstallQemuClicked = {},
            onCancelClicked = {},
            onDismiss = {},
        )
    }
}

@Preview(widthDp = 640, heightDp = 780)
@Composable
private fun AlpineSetupDialogContentLightPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.LIGHT) {
        AlpineSetupDialogContent(
            alpineStatus = DetectionPreviewData.sampleReadyState.alpineStatus,
            qemuStatus = DetectionPreviewData.sampleReadyState.qemuStatus,
            storagePath = DetectionPreviewData.sampleReadyState.alpineStoragePath,
            steps = DetectionPreviewData.sampleSteps,
            isWorking = false,
            isBusy = false,
            onPrepareAllClicked = {},
            onDownloadAlpineClicked = {},
            onForceRedownloadAlpineClicked = {},
            onRemoveAlpineClicked = {},
            onInstallQemuClicked = {},
            onCancelClicked = {},
            onDismiss = {},
        )
    }
}
