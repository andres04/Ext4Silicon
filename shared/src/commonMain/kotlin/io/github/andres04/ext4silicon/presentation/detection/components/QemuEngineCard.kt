package io.github.andres04.ext4silicon.presentation.detection.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import io.github.andres04.ext4silicon.presentation.theme.Ext4Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.domain.model.QemuInstallStatus
import io.github.andres04.ext4silicon.presentation.i18n.LocalStrings
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme

@Composable
fun QemuEngineCard(
    status: QemuInstallStatus,
    isBusy: Boolean,
    onInstallClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Ext4Colors.Surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Ext4Colors.Border),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Ext4Icons.Memory,
                    contentDescription = null,
                    tint = Ext4Colors.Primary,
                    modifier = Modifier.size(20.dp),
                )
                Column {
                    Text(
                        text = strings.qemuCardTitle,
                        color = Ext4Colors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = strings.qemuCardSubtitle,
                        color = Ext4Colors.TextMuted,
                        fontSize = 11.sp,
                    )
                }
            }

            when (status) {
                QemuInstallStatus.Checking -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = strings.qemuChecking,
                            color = Ext4Colors.Primary,
                            fontSize = 12.sp,
                        )
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = Ext4Colors.Primary,
                            trackColor = Ext4Colors.SurfaceElevated,
                        )
                    }
                }

                is QemuInstallStatus.NotInstalled -> {
                    QemuStatusBanner(
                        background = Ext4Colors.WarningContainer,
                        border = Ext4Colors.Warning.copy(alpha = 0.45f),
                        icon = Icons.Default.Info,
                        iconTint = Ext4Colors.Warning,
                        title = strings.qemuNotInstalledTitle,
                        subtitle = if (status.homebrewAvailable) {
                            strings.qemuNotInstalledHomebrewSubtitle
                        } else {
                            strings.qemuNotInstalledManualSubtitle
                        },
                    )
                }

                is QemuInstallStatus.Installing -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = status.detail,
                            color = Ext4Colors.Primary,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = Ext4Colors.Primary,
                            trackColor = Ext4Colors.SurfaceElevated,
                        )
                    }
                }

                is QemuInstallStatus.Ready -> {
                    QemuStatusBanner(
                        background = Ext4Colors.SuccessContainer,
                        border = Ext4Colors.Success.copy(alpha = 0.4f),
                        icon = Icons.Default.CheckCircle,
                        iconTint = Ext4Colors.Success,
                        title = status.version,
                        subtitle = status.binaryPath,
                        monospaceSubtitle = true,
                    )
                }

                is QemuInstallStatus.Failed -> {
                    QemuStatusBanner(
                        background = Ext4Colors.ErrorContainer,
                        border = Ext4Colors.Error.copy(alpha = 0.45f),
                        icon = Ext4Icons.ErrorOutline,
                        iconTint = Ext4Colors.Error,
                        title = strings.qemuErrorTitle,
                        subtitle = status.message,
                    )
                }
            }

            if (status !is QemuInstallStatus.Ready) {
                OutlinedButton(
                    onClick = onInstallClicked,
                    enabled = !isBusy,
                    border = BorderStroke(1.dp, Ext4Colors.Primary.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Icon(
                        imageVector = Ext4Icons.Download,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = Ext4Colors.Primary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = strings.actionInstallQemuArch,
                        color = Ext4Colors.Primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun QemuStatusBanner(
    background: Color,
    border: Color,
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    monospaceSubtitle: Boolean = false,
) {
    Surface(
        color = background,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = Ext4Colors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    color = Ext4Colors.TextSecondary,
                    fontSize = 11.sp,
                    fontFamily = if (monospaceSubtitle) FontFamily.Monospace else FontFamily.Default,
                )
            }
        }
    }
}

@Preview
@Composable
private fun QemuEngineCardPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        QemuEngineCard(
            status = QemuInstallStatus.NotInstalled(homebrewAvailable = true),
            isBusy = false,
            onInstallClicked = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
