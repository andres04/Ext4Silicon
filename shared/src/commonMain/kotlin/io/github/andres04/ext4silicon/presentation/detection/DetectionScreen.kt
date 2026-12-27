package io.github.andres04.ext4silicon.presentation.detection

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import io.github.andres04.ext4silicon.presentation.theme.Ext4Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.presentation.detection.components.AboutDialog
import io.github.andres04.ext4silicon.presentation.detection.components.AlpineSetupDialog
import io.github.andres04.ext4silicon.presentation.detection.components.DetectionPreviewData
import io.github.andres04.ext4silicon.presentation.detection.components.FullDiskAccessDialog
import io.github.andres04.ext4silicon.presentation.detection.components.LuksPassphraseDialog
import io.github.andres04.ext4silicon.presentation.detection.components.MacAdminPasswordDialog
import io.github.andres04.ext4silicon.presentation.i18n.LocalStrings
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme

private val COMPACT_BREAKPOINT = 600.dp

@Composable
fun DetectionScreen(
    state: DetectionState,
    onEvent: (DetectionEvents) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.userMessage) {
        val message = state.userMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        onEvent(DetectionEvents.OnUserMessageConsumed)
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(Ext4Colors.Background),
        containerColor = Ext4Colors.Background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                if (maxWidth < COMPACT_BREAKPOINT) {
                    DetectionMobileContent(
                        state = state,
                        onEvent = onEvent,
                    )
                } else {
                    DetectionDesktopContent(
                        state = state,
                        onEvent = onEvent,
                    )
                }
            }

            AnimatedVisibility(
                visible = state.errorMessage != null,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp),
            ) {
                state.errorMessage?.let { error ->
                    Surface(
                        color = Ext4Colors.ErrorContainer,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Ext4Colors.Error.copy(alpha = 0.6f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Ext4Icons.ErrorOutline,
                                contentDescription = null,
                                tint = Ext4Colors.Error,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = error,
                                color = Ext4Colors.TextPrimary,
                                fontSize = 12.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onEvent(DetectionEvents.OnDismissError) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = strings.closeError,
                                    tint = Ext4Colors.TextSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.showAlpineSetupDialog) {
        AlpineSetupDialog(
            alpineStatus = state.alpineStatus,
            qemuStatus = state.qemuStatus,
            storagePath = state.alpineStoragePath,
            steps = state.steps,
            isWorking = state.isDownloadingAlpine || state.isInstallingQemu,
            isBusy = state.isBusy,
            onPrepareAllClicked = { onEvent(DetectionEvents.OnRunFullPhase1Clicked) },
            onDownloadAlpineClicked = { onEvent(DetectionEvents.OnPrepareAlpineClicked) },
            onForceRedownloadAlpineClicked = { onEvent(DetectionEvents.OnForceRedownloadAlpineClicked) },
            onRemoveAlpineClicked = { onEvent(DetectionEvents.OnRemoveAlpineClicked) },
            onInstallQemuClicked = { onEvent(DetectionEvents.OnInstallQemuClicked) },
            onCancelClicked = { onEvent(DetectionEvents.OnCancelOperationClicked) },
            onDismiss = { onEvent(DetectionEvents.OnDismissAlpineDialog) },
        )
    }

    state.macAdminDialog?.let { adminState ->
        MacAdminPasswordDialog(
            state = adminState,
            onSubmit = { chars -> onEvent(DetectionEvents.OnSubmitMacAdminPassword(chars)) },
            onDismiss = { onEvent(DetectionEvents.OnDismissMacAdminDialog) },
        )
    }

    state.luksDialogPartition?.let { luksPartition ->
        LuksPassphraseDialog(
            partition = luksPartition,
            isUnlocking = state.mountingDeviceId == luksPartition.deviceIdentifier,
            statusDetail = state.mountStatusDetail,
            errorMessage = state.luksDialogError,
            onSubmit = { chars -> onEvent(DetectionEvents.OnSubmitLuksPassphrase(chars)) },
            onDismiss = { onEvent(DetectionEvents.OnDismissLuksDialog) },
        )
    }

    if (state.showFullDiskAccessDialog) {
        FullDiskAccessDialog(
            detail = state.fullDiskAccessDetail,
            onOpenSettings = { onEvent(DetectionEvents.OnOpenFullDiskAccessSettingsClicked) },
            onDismiss = { onEvent(DetectionEvents.OnDismissFullDiskAccessDialog) },
        )
    }

    if (state.showAboutDialog) {
        AboutDialog(
            onDismiss = { onEvent(DetectionEvents.OnDismissAboutDialog) },
        )
    }
}

@Preview(widthDp = 1040, heightDp = 760)
@Composable
private fun DetectionScreenDesktopDarkPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        DetectionScreen(
            state = DetectionPreviewData.sampleReadyState,
            onEvent = {},
        )
    }
}

@Preview(widthDp = 1040, heightDp = 760)
@Composable
private fun DetectionScreenDesktopLightPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.LIGHT) {
        DetectionScreen(
            state = DetectionPreviewData.sampleReadyState.copy(themeMode = AppThemeMode.LIGHT),
            onEvent = {},
        )
    }
}

@Preview(widthDp = 420, heightDp = 860)
@Composable
private fun DetectionScreenMobilePreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        DetectionScreen(
            state = DetectionPreviewData.sampleReadyState,
            onEvent = {},
        )
    }
}
