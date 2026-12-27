package io.github.andres04.ext4silicon.presentation.detection.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import io.github.andres04.ext4silicon.presentation.theme.Ext4Icons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.presentation.detection.formatBytes
import io.github.andres04.ext4silicon.presentation.i18n.LocalStrings
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme

@Composable
fun LuksPassphraseDialog(
    partition: DiskPartition,
    isUnlocking: Boolean,
    statusDetail: String?,
    errorMessage: String?,
    onSubmit: (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = {
            if (!isUnlocking) onDismiss()
        },
        properties = DialogProperties(
            dismissOnBackPress = !isUnlocking,
            dismissOnClickOutside = !isUnlocking,
            usePlatformDefaultWidth = false,
        ),
    ) {
        LuksPassphraseDialogContent(
            partition = partition,
            isUnlocking = isUnlocking,
            statusDetail = statusDetail,
            errorMessage = errorMessage,
            onSubmit = onSubmit,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun LuksPassphraseDialogContent(
    partition: DiskPartition,
    isUnlocking: Boolean,
    statusDetail: String?,
    errorMessage: String?,
    onSubmit: (CharArray) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    var passphrase by remember(partition.deviceIdentifier) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val passphraseFocusRequester = remember { FocusRequester() }

    LaunchedEffect(partition.deviceIdentifier, errorMessage) {
        runCatching { passphraseFocusRequester.requestFocus() }
    }

    fun submitPassphrase() {
        if (isUnlocking || passphrase.isEmpty()) return
        val chars = passphrase.toCharArray()
        passphrase = ""
        onSubmit(chars)
    }

    Surface(
        modifier = modifier
            .padding(24.dp)
            .widthIn(min = 340.dp, max = 500.dp),
        color = Ext4Colors.Background,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Ext4Colors.Border),
        shadowElevation = 24.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header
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
                            .background(Ext4Colors.WarningContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Ext4Colors.Warning,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = strings.luksDialogTitle,
                            color = Ext4Colors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${partition.volumeName ?: partition.diskName} (${partition.rawDeviceNode})",
                            color = Ext4Colors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }

                IconButton(
                    onClick = {
                        passphrase = ""
                        onDismiss()
                    },
                    enabled = !isUnlocking,
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = strings.close,
                        tint = if (isUnlocking) Ext4Colors.TextMuted else Ext4Colors.TextSecondary,
                    )
                }
            }

            HorizontalDivider(color = Ext4Colors.Border)

            // Body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    color = Ext4Colors.Surface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Ext4Colors.Border),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = strings.luksDevice(partition.rawDeviceNode, formatBytes(partition.sizeBytes)),
                            color = Ext4Colors.TextPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        partition.diskUuid?.let { uuid ->
                            Text(
                                text = "UUID: $uuid",
                                color = Ext4Colors.TextMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        if (partition.isInternal) {
                            Text(
                                text = strings.luksInternalReadOnlyWarning,
                                color = Ext4Colors.Warning,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }

                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    enabled = !isUnlocking,
                    singleLine = true,
                    label = { Text(strings.luksPassphraseLabel) },
                    placeholder = { Text(strings.luksPassphrasePlaceholder) },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { submitPassphrase() },
                    ),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Ext4Icons.VisibilityOff else Ext4Icons.Visibility,
                                contentDescription = if (showPassword) strings.luksHidePassword else strings.luksShowPassword,
                                tint = Ext4Colors.TextSecondary,
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Ext4Colors.Primary,
                        unfocusedBorderColor = Ext4Colors.Border,
                        focusedLabelColor = Ext4Colors.Primary,
                        unfocusedLabelColor = Ext4Colors.TextSecondary,
                        focusedTextColor = Ext4Colors.TextPrimary,
                        unfocusedTextColor = Ext4Colors.TextPrimary,
                        cursorColor = Ext4Colors.Primary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(passphraseFocusRequester),
                )

                Text(
                    text = strings.luksSecurityNote,
                    color = Ext4Colors.TextMuted,
                    fontSize = 11.sp,
                )

                if (isUnlocking && statusDetail != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Ext4Colors.Primary,
                        )
                        Text(
                            text = statusDetail,
                            color = Ext4Colors.Primary,
                            fontSize = 12.sp,
                        )
                    }
                }

                if (errorMessage != null) {
                    Surface(
                        color = Ext4Colors.ErrorContainer,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Ext4Colors.Error.copy(alpha = 0.5f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Ext4Icons.ErrorOutline,
                                contentDescription = null,
                                tint = Ext4Colors.Error,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = errorMessage,
                                color = Ext4Colors.TextPrimary,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = Ext4Colors.Border)

            // Footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ext4Colors.Surface)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    enabled = !isUnlocking,
                    onClick = {
                        passphrase = ""
                        onDismiss()
                    },
                ) {
                    Text(strings.actionCancel, color = Ext4Colors.TextSecondary)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { submitPassphrase() },
                    enabled = !isUnlocking && passphrase.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Ext4Colors.Primary,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(
                        imageVector = Ext4Icons.LockOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(strings.actionUnlockAndMount, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Preview(widthDp = 540, heightDp = 520)
@Composable
private fun LuksPassphraseDialogDarkPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        LuksPassphraseDialogContent(
            partition = DetectionPreviewData.sampleExt4Partition,
            isUnlocking = false,
            statusDetail = null,
            errorMessage = null,
            onSubmit = {},
            onDismiss = {},
        )
    }
}

@Preview(widthDp = 540, heightDp = 520)
@Composable
private fun LuksPassphraseDialogLightPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.LIGHT) {
        LuksPassphraseDialogContent(
            partition = DetectionPreviewData.sampleExt4Partition,
            isUnlocking = false,
            statusDetail = null,
            errorMessage = null,
            onSubmit = {},
            onDismiss = {},
        )
    }
}
