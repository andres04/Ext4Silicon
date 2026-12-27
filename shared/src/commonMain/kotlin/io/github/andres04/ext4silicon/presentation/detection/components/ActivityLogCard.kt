package io.github.andres04.ext4silicon.presentation.detection.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import io.github.andres04.ext4silicon.presentation.theme.Ext4Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.presentation.detection.LogEntry
import io.github.andres04.ext4silicon.presentation.detection.LogLevel
import io.github.andres04.ext4silicon.presentation.i18n.LocalStrings
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme

@Composable
fun ActivityLogCard(
    logs: List<LogEntry>,
    logFilePath: String = "",
    fillHeight: Boolean = false,
    onCopyConfirmed: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val logScroll = rememberScrollState()

    // Always keep the latest log line visible at the bottom
    LaunchedEffect(logs.size, logScroll.maxValue) {
        if (logs.isNotEmpty() && logScroll.maxValue > 0) {
            logScroll.scrollTo(logScroll.maxValue)
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Ext4Colors.Surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Ext4Colors.Border),
    ) {
        Column(
            modifier = Modifier
                .let { if (fillHeight) it.fillMaxSize() else it.fillMaxWidth() }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Ext4Icons.Terminal,
                        contentDescription = null,
                        tint = Ext4Colors.Primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = strings.activityLogTitle,
                        color = Ext4Colors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Row {
                    TextButton(
                        enabled = logs.isNotEmpty(),
                        onClick = {
                            val text = logs.joinToString("\n") { "[${it.timestamp}] [${it.level}] ${it.message}" }
                            clipboard.setText(AnnotatedString(text))
                            onCopyConfirmed()
                        },
                    ) {
                        Icon(
                            imageVector = Ext4Icons.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(strings.actionCopy, fontSize = 11.sp)
                    }
                    TextButton(
                        enabled = logs.isNotEmpty(),
                        onClick = onClearLogs,
                    ) {
                        Icon(
                            imageVector = Ext4Icons.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(strings.actionClear, fontSize = 11.sp)
                    }
                }
            }

            val logContainerModifier = if (fillHeight) {
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
            } else {
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 260.dp)
            }

            Box(
                modifier = logContainerModifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Ext4Colors.LogBackground)
                    .border(1.dp, Ext4Colors.Border.copy(alpha = 0.65f), RoundedCornerShape(10.dp)),
            ) {
                Column(
                    modifier = Modifier
                        .let { if (fillHeight) it.fillMaxSize() else it.fillMaxWidth() }
                        .verticalScroll(logScroll)
                        .padding(
                            start = 12.dp,
                            top = 12.dp,
                            bottom = 12.dp,
                            end = if (logScroll.maxValue > 0) 20.dp else 12.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (logs.isEmpty()) {
                        Text(
                            text = strings.activityLogEmpty,
                            color = Ext4Colors.TextMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    } else {
                        logs.forEach { entry ->
                            val color = when (entry.level) {
                                LogLevel.INFO -> Ext4Colors.TextSecondary
                                LogLevel.SUCCESS -> Ext4Colors.Success
                                LogLevel.WARNING -> Ext4Colors.Warning
                                LogLevel.ERROR -> Ext4Colors.Error
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = entry.timestamp,
                                    color = Ext4Colors.TextMuted,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                                Text(
                                    text = entry.message,
                                    color = color,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                }

                PlatformVerticalScrollbar(
                    scrollState = logScroll,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                )
            }

            if (logFilePath.isNotBlank()) {
                Text(
                    text = strings.activityLogFile(logFilePath),
                    color = Ext4Colors.TextMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Preview
@Composable
private fun ActivityLogCardDarkPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        ActivityLogCard(
            logs = DetectionPreviewData.sampleLogs,
            logFilePath = "/Users/andres/.ext4silicon/logs/ext4silicon.log",
            onCopyConfirmed = {},
            onClearLogs = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview
@Composable
private fun ActivityLogCardLightPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.LIGHT) {
        ActivityLogCard(
            logs = DetectionPreviewData.sampleLogs,
            logFilePath = "/Users/andres/.ext4silicon/logs/ext4silicon.log",
            onCopyConfirmed = {},
            onClearLogs = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
