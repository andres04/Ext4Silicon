package io.github.andres04.ext4silicon.presentation.detection.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import io.github.andres04.ext4silicon.presentation.theme.Ext4Icons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.presentation.i18n.LocalStrings
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme

@Composable
fun FullDiskAccessDialog(
    detail: String?,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        FullDiskAccessDialogContent(
            detail = detail,
            onOpenSettings = onOpenSettings,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun FullDiskAccessDialogContent(
    detail: String?,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val bodyScroll = rememberScrollState()

    Surface(
        modifier = modifier
            .padding(24.dp)
            .widthIn(min = 360.dp, max = 560.dp),
        color = Ext4Colors.Background,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Ext4Colors.Border),
        shadowElevation = 24.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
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
                            imageVector = Ext4Icons.AdminPanelSettings,
                            contentDescription = null,
                            tint = Ext4Colors.Warning,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column {
                        Text(
                            text = strings.fdaDialogTitle,
                            color = Ext4Colors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = strings.fdaDialogSubtitle,
                            color = Ext4Colors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = strings.close,
                        tint = Ext4Colors.TextSecondary,
                    )
                }
            }

            HorizontalDivider(color = Ext4Colors.Border)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(bodyScroll)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = strings.fdaIntro,
                    color = Ext4Colors.TextPrimary,
                    fontSize = 13.sp,
                )

                // Visual macOS System Settings reference showing the 2 permissions enabled
                MacPermissionsVisualGuide(
                    headerLabel = strings.fdaDialogSubtitle,
                )

                Surface(
                    color = Ext4Colors.Surface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Ext4Colors.Border),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = strings.fdaStep1Title,
                            color = Ext4Colors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = strings.fdaStep1Bullet,
                            color = Ext4Colors.TextSecondary,
                            fontSize = 12.sp,
                        )
                        Text(
                            text = strings.fdaStep2,
                            color = Ext4Colors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }

                if (!detail.isNullOrBlank()) {
                    Text(
                        text = detail,
                        color = Ext4Colors.TextMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            HorizontalDivider(color = Ext4Colors.Border)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ext4Colors.Surface)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(strings.actionGotIt, color = Ext4Colors.TextSecondary)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Ext4Colors.Primary,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(
                        imageVector = Ext4Icons.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(strings.actionOpenPrivacySettings, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun MacPermissionsVisualGuide(
    headerLabel: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Ext4Colors.Surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Ext4Colors.Border),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // macOS mini titlebar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ext4Colors.SurfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFFFF5F57)))
                Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFFFEBC2E)))
                Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFF28C840)))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = headerLabel,
                    color = Ext4Colors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            HorizontalDivider(color = Ext4Colors.Border)

            // Row 1: Ext4Silicon app
            MacPermissionRow(
                label = "Ext4Silicon",
                leadingIcon = {
                    Surface(
                        modifier = Modifier.size(28.dp),
                        color = Ext4Colors.SurfaceElevated,
                        shape = RoundedCornerShape(7.dp),
                        border = BorderStroke(1.dp, Ext4Colors.Border),
                    ) {
                        Box(
                            modifier = Modifier.padding(3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Ext4SiliconLogo(modifier = Modifier.size(20.dp))
                        }
                    }
                },
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 14.dp),
                color = Ext4Colors.Border.copy(alpha = 0.65f),
            )

            // Row 2: Privileged Helper Daemon binary
            MacPermissionRow(
                label = "io.github.andres04.ext4silicon.helper",
                monospace = true,
                leadingIcon = {
                    Surface(
                        modifier = Modifier.size(28.dp),
                        color = Ext4Colors.SurfaceElevated,
                        shape = RoundedCornerShape(7.dp),
                        border = BorderStroke(1.dp, Ext4Colors.Border),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Ext4Icons.Description,
                                contentDescription = null,
                                tint = Ext4Colors.TextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun MacPermissionRow(
    label: String,
    monospace: Boolean = false,
    leadingIcon: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        leadingIcon()
        Text(
            text = label,
            color = Ext4Colors.TextPrimary,
            fontSize = if (monospace) 12.sp else 13.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        MacToggleOnPill()
    }
}

@Composable
private fun MacToggleOnPill() {
    Box(
        modifier = Modifier
            .width(36.dp)
            .height(20.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Ext4Colors.Primary)
            .padding(2.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

@Preview(widthDp = 560, heightDp = 600)
@Composable
private fun FullDiskAccessDialogDarkPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        FullDiskAccessDialogContent(
            detail = "Operation not permitted reading /dev/rdisk4s2",
            onOpenSettings = {},
            onDismiss = {},
        )
    }
}

@Preview(widthDp = 560, heightDp = 600)
@Composable
private fun FullDiskAccessDialogLightPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.LIGHT) {
        FullDiskAccessDialogContent(
            detail = "Operation not permitted reading /dev/rdisk4s2",
            onOpenSettings = {},
            onDismiss = {},
        )
    }
}
