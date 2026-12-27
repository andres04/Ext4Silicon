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
import androidx.compose.material.icons.filled.Person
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
import io.github.andres04.ext4silicon.presentation.detection.MacAdminDialogState
import io.github.andres04.ext4silicon.presentation.i18n.LocalStrings
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme

@Composable
fun MacAdminPasswordDialog(
    state: MacAdminDialogState,
    onSubmit: (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = {
            if (!state.isSubmitting) onDismiss()
        },
        properties = DialogProperties(
            dismissOnBackPress = !state.isSubmitting,
            dismissOnClickOutside = !state.isSubmitting,
            usePlatformDefaultWidth = false,
        ),
    ) {
        MacAdminPasswordDialogContent(
            state = state,
            onSubmit = onSubmit,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun MacAdminPasswordDialogContent(
    state: MacAdminDialogState,
    onSubmit: (CharArray) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    var password by remember(state.reason) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val passwordFocusRequester = remember { FocusRequester() }

    LaunchedEffect(state.reason, state.errorMessage) {
        runCatching { passwordFocusRequester.requestFocus() }
    }

    fun submitPassword() {
        if (state.isSubmitting || password.isEmpty()) return
        val chars = password.toCharArray()
        password = ""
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
                            .background(Ext4Colors.PrimaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Ext4Icons.AdminPanelSettings,
                            contentDescription = null,
                            tint = Ext4Colors.Primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column {
                        Text(
                            text = strings.macAdminDialogTitle,
                            color = Ext4Colors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = strings.macAdminDialogSubtitle,
                            color = Ext4Colors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }

                IconButton(
                    onClick = {
                        password = ""
                        onDismiss()
                    },
                    enabled = !state.isSubmitting,
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = strings.close,
                        tint = if (state.isSubmitting) Ext4Colors.TextMuted else Ext4Colors.TextSecondary,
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
                Text(
                    text = state.reason,
                    color = Ext4Colors.TextPrimary,
                    fontSize = 13.sp,
                )

                // Read-only macOS username field
                OutlinedTextField(
                    value = state.username,
                    onValueChange = {},
                    readOnly = true,
                    enabled = false,
                    singleLine = true,
                    label = { Text(strings.macAdminUsernameLabel) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = Ext4Colors.TextSecondary,
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        disabledBorderColor = Ext4Colors.Border,
                        disabledTextColor = Ext4Colors.TextPrimary,
                        disabledLabelColor = Ext4Colors.TextSecondary,
                        disabledLeadingIconColor = Ext4Colors.TextSecondary,
                        disabledContainerColor = Ext4Colors.Surface,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                // Auto-focused password field
                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    enabled = !state.isSubmitting,
                    singleLine = true,
                    label = { Text(strings.macAdminPasswordLabel) },
                    placeholder = { Text(strings.macAdminPasswordPlaceholder) },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { submitPassword() },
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
                        .focusRequester(passwordFocusRequester),
                )

                Text(
                    text = strings.macAdminSecurityNote,
                    color = Ext4Colors.TextMuted,
                    fontSize = 11.sp,
                )

                if (state.isSubmitting) {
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
                            text = strings.macAdminVerifying,
                            color = Ext4Colors.Primary,
                            fontSize = 12.sp,
                        )
                    }
                }

                if (state.errorMessage != null) {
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
                                text = state.errorMessage,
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
                    enabled = !state.isSubmitting,
                    onClick = {
                        password = ""
                        onDismiss()
                    },
                ) {
                    Text(strings.actionCancel, color = Ext4Colors.TextSecondary)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { submitPassword() },
                    enabled = !state.isSubmitting && password.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Ext4Colors.Primary,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(
                        imageVector = Ext4Icons.Key,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(strings.actionAuthorize, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Preview(widthDp = 540, heightDp = 520)
@Composable
private fun MacAdminPasswordDialogDarkPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        MacAdminPasswordDialogContent(
            state = MacAdminDialogState(
                username = "andres",
                reason = "Enter your macOS password to check whether disk4s2 is LUKS-encrypted or ext4.",
            ),
            onSubmit = {},
            onDismiss = {},
        )
    }
}

@Preview(widthDp = 540, heightDp = 520)
@Composable
private fun MacAdminPasswordDialogLightPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.LIGHT) {
        MacAdminPasswordDialogContent(
            state = MacAdminDialogState(
                username = "andres",
                reason = "Enter your macOS password to check whether disk4s2 is LUKS-encrypted or ext4.",
            ),
            onSubmit = {},
            onDismiss = {},
        )
    }
}
