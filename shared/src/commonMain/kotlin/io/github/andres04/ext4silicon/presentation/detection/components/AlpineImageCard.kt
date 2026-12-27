package io.github.andres04.ext4silicon.presentation.detection.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Refresh
import io.github.andres04.ext4silicon.presentation.theme.Ext4Icons
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.presentation.detection.formatBytes
import io.github.andres04.ext4silicon.presentation.i18n.LocalStrings
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlpineImageCard(
    status: AlpineDownloadStatus,
    storagePath: String,
    isBusy: Boolean,
    onDownloadClicked: () -> Unit,
    onForceRedownloadClicked: () -> Unit,
    onRemoveClicked: () -> Unit,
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
                    imageVector = Ext4Icons.CloudDownload,
                    contentDescription = null,
                    tint = Ext4Colors.Primary,
                    modifier = Modifier.size(20.dp),
                )
                Column {
                    Text(
                        text = strings.alpineCardTitle,
                        color = Ext4Colors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = strings.alpineCardSubtitle,
                        color = Ext4Colors.TextMuted,
                        fontSize = 11.sp,
                    )
                }
            }

            AlpineStatusSection(status = status)

            if (storagePath.isNotBlank()) {
                Text(
                    text = strings.alpineCache(storagePath),
                    color = Ext4Colors.TextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (status is AlpineDownloadStatus.Ready) {
                    OutlinedButton(
                        onClick = onForceRedownloadClicked,
                        enabled = !isBusy,
                        border = BorderStroke(1.dp, Ext4Colors.Border),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = Ext4Colors.TextPrimary)
                        Spacer(Modifier.width(6.dp))
                        Text(strings.actionRedownload, color = Ext4Colors.TextPrimary, fontSize = 12.sp)
                    }
                    TextButton(
                        onClick = onRemoveClicked,
                        enabled = !isBusy,
                        colors = ButtonDefaults.textButtonColors(contentColor = Ext4Colors.Error),
                    ) {
                        Icon(Ext4Icons.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.actionRemoveCache, fontSize = 12.sp)
                    }
                } else {
                    OutlinedButton(
                        onClick = onDownloadClicked,
                        enabled = !isBusy,
                        border = BorderStroke(1.dp, Ext4Colors.Primary.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Icon(Ext4Icons.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp), tint = Ext4Colors.Primary)
                        Spacer(Modifier.width(6.dp))
                        Text(strings.actionDownloadAlpine, color = Ext4Colors.Primary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun AlpineStatusSection(status: AlpineDownloadStatus) {
    val strings = LocalStrings.current

    when (status) {
        AlpineDownloadStatus.NotDownloaded -> {
            StatusBanner(
                background = Ext4Colors.SurfaceElevated,
                border = Ext4Colors.Border,
                icon = Icons.Default.Info,
                iconTint = Ext4Colors.TextSecondary,
                title = strings.alpineNotDownloadedTitle,
                subtitle = strings.alpineNotDownloadedSubtitle,
            )
        }

        AlpineDownloadStatus.Checking -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = strings.alpineCheckingManifest,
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

        is AlpineDownloadStatus.Downloading -> {
            val pct = (status.progress * 100f).toInt()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = status.release.fileName,
                        color = Ext4Colors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "$pct%",
                        color = Ext4Colors.Primary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }
                LinearProgressIndicator(
                    progress = { status.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = Ext4Colors.Primary,
                    trackColor = Ext4Colors.SurfaceElevated,
                )
                Text(
                    text = "${formatBytes(status.bytesDownloaded)} / ${formatBytes(status.totalBytes)}",
                    color = Ext4Colors.TextSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }

        is AlpineDownloadStatus.Verifying -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Ext4Icons.VerifiedUser, contentDescription = null, tint = Ext4Colors.Warning, modifier = Modifier.size(16.dp))
                    Text(
                        text = strings.alpineVerifying(status.release.fileName),
                        color = Ext4Colors.Warning,
                        fontSize = 12.sp,
                    )
                }
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = Ext4Colors.Warning,
                    trackColor = Ext4Colors.SurfaceElevated,
                )
            }
        }

        is AlpineDownloadStatus.Ready -> {
            val badge = if (status.sha256Verified) strings.alpineBadgeSha256 else strings.alpineBadgeCached
            StatusBanner(
                background = Ext4Colors.SuccessContainer,
                border = Ext4Colors.Success.copy(alpha = 0.4f),
                icon = Icons.Default.CheckCircle,
                iconTint = Ext4Colors.Success,
                title = status.fileName,
                subtitle = "${status.flavor} • ${formatBytes(status.sizeBytes)} • $badge",
            )
        }

        is AlpineDownloadStatus.Failed -> {
            StatusBanner(
                background = Ext4Colors.ErrorContainer,
                border = Ext4Colors.Error.copy(alpha = 0.45f),
                icon = Ext4Icons.ErrorOutline,
                iconTint = Ext4Colors.Error,
                title = strings.alpineErrorTitle,
                subtitle = status.message,
            )
        }
    }
}

@Composable
private fun StatusBanner(
    background: Color,
    border: Color,
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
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
                )
            }
        }
    }
}

@Preview
@Composable
private fun AlpineImageCardPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        AlpineImageCard(
            status = DetectionPreviewData.sampleReadyState.alpineStatus,
            storagePath = DetectionPreviewData.sampleReadyState.alpineStoragePath,
            isBusy = false,
            onDownloadClicked = {},
            onForceRedownloadClicked = {},
            onRemoveClicked = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
