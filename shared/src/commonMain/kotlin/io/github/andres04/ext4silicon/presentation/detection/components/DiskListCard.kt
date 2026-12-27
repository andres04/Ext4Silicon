package io.github.andres04.ext4silicon.presentation.detection.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import io.github.andres04.ext4silicon.presentation.theme.Ext4Icons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.domain.model.DiskConnectionType
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.DiskScanReport
import io.github.andres04.ext4silicon.domain.model.Ext4CandidateStatus
import io.github.andres04.ext4silicon.domain.model.MountSession
import io.github.andres04.ext4silicon.presentation.detection.formatBytes
import io.github.andres04.ext4silicon.presentation.i18n.LocalStrings
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme

@Composable
fun DiskListCard(
    scanReport: DiskScanReport?,
    displayedPartitions: List<DiskPartition>,
    showAllPartitions: Boolean,
    isBusy: Boolean = false,
    probingDeviceId: String? = null,
    mountingDeviceId: String? = null,
    mountStatusDetail: String? = null,
    mountedSessions: Map<String, MountSession> = emptyMap(),
    fillHeight: Boolean = false,
    onToggleShowAll: () -> Unit,
    onMountClicked: (DiskPartition) -> Unit = {},
    onUnmountClicked: (MountSession) -> Unit = {},
    onOpenFinderClicked: (String) -> Unit = {},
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
            modifier = Modifier
                .let { if (fillHeight) it.fillMaxSize() else it.fillMaxWidth() }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                        imageVector = Ext4Icons.Storage,
                        contentDescription = null,
                        tint = Ext4Colors.Primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = if (showAllPartitions) strings.diskListTitleAll else strings.diskListTitleCandidates,
                            color = Ext4Colors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (scanReport != null) {
                            Text(
                                text = strings.diskListSummary(
                                    disks = scanReport.totalPhysicalDisks,
                                    partitions = scanReport.totalScannedPartitions,
                                ),
                                color = Ext4Colors.TextMuted,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }

                FilterChip(
                    selected = showAllPartitions,
                    onClick = onToggleShowAll,
                    label = {
                        Text(
                            text = if (showAllPartitions) strings.filterExt4Only else strings.filterShowAll,
                            fontSize = 11.sp,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Ext4Colors.PrimaryContainer,
                        selectedLabelColor = Ext4Colors.Primary,
                        containerColor = Ext4Colors.SurfaceElevated,
                        labelColor = Ext4Colors.TextSecondary,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = showAllPartitions,
                        borderColor = Ext4Colors.Border,
                        selectedBorderColor = Ext4Colors.Primary.copy(alpha = 0.6f),
                    ),
                )
            }

            when {
                scanReport == null -> {
                    EmptyDiskState(
                        title = strings.emptyNoScanTitle,
                        subtitle = strings.emptyNoScanSubtitle,
                    )
                }

                displayedPartitions.isEmpty() -> {
                    EmptyDiskState(
                        title = strings.emptyNoExt4Title,
                        subtitle = strings.emptyNoExt4Subtitle,
                    )
                }

                else -> {
                    val listScroll = rememberScrollState()
                    val containerModifier = if (fillHeight) {
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    } else {
                        Modifier.fillMaxWidth()
                    }
                    val listModifier = if (fillHeight) {
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(listScroll)
                            .padding(end = if (listScroll.maxValue > 0) 12.dp else 0.dp)
                    } else {
                        Modifier.fillMaxWidth()
                    }

                    Box(modifier = containerModifier) {
                        Column(
                            modifier = listModifier,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            displayedPartitions.forEach { partition ->
                                val session = mountedSessions[partition.deviceIdentifier]
                                val isPartitionBusy = probingDeviceId == partition.deviceIdentifier ||
                                    mountingDeviceId == partition.deviceIdentifier
                                DiskPartitionItem(
                                    partition = partition,
                                    mountedSession = session,
                                    isPartitionBusy = isPartitionBusy,
                                    anyOperationBusy = isBusy,
                                    activeStatusDetail = if (isPartitionBusy) mountStatusDetail else null,
                                    onMountClicked = { onMountClicked(partition) },
                                    onUnmountClicked = { session?.let(onUnmountClicked) },
                                    onOpenFinderClicked = { session?.let { onOpenFinderClicked(it.volumePath) } },
                                )
                            }
                        }

                        if (fillHeight) {
                            PlatformVerticalScrollbar(
                                scrollState = listScroll,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiskPartitionItem(
    partition: DiskPartition,
    mountedSession: MountSession?,
    isPartitionBusy: Boolean,
    anyOperationBusy: Boolean,
    activeStatusDetail: String?,
    onMountClicked: () -> Unit,
    onUnmountClicked: () -> Unit,
    onOpenFinderClicked: () -> Unit,
) {
    val strings = LocalStrings.current
    val isMounted = mountedSession != null
    val accent = when {
        isMounted -> Ext4Colors.Success
        partition.status == Ext4CandidateStatus.CONFIRMED_EXT4 -> Ext4Colors.Success
        partition.status == Ext4CandidateStatus.POSSIBLE_LUKS -> Ext4Colors.Warning
        partition.status == Ext4CandidateStatus.LINUX_PARTITION -> Ext4Colors.Primary
        partition.status == Ext4CandidateStatus.UNRECOGNIZED_EXTERNAL -> Ext4Colors.Warning
        else -> Ext4Colors.TextMuted
    }
    val badgeBg = when {
        isMounted -> Ext4Colors.SuccessContainer
        partition.status == Ext4CandidateStatus.CONFIRMED_EXT4 -> Ext4Colors.SuccessContainer
        partition.status == Ext4CandidateStatus.POSSIBLE_LUKS -> Ext4Colors.WarningContainer
        partition.status == Ext4CandidateStatus.LINUX_PARTITION -> Ext4Colors.PrimaryContainer
        partition.status == Ext4CandidateStatus.UNRECOGNIZED_EXTERNAL -> Ext4Colors.WarningContainer
        else -> Ext4Colors.Background
    }

    val leadingIcon = when {
        partition.status == Ext4CandidateStatus.POSSIBLE_LUKS -> Icons.Default.Lock
        partition.connectionType == DiskConnectionType.USB -> Ext4Icons.Usb
        partition.isInternal -> Ext4Icons.Computer
        else -> Ext4Icons.Storage
    }

    Surface(
        color = Ext4Colors.SurfaceElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (partition.isExt4Candidate || isMounted) accent.copy(alpha = 0.45f) else Ext4Colors.Border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(badgeBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column {
                        Text(
                            text = partition.volumeName ?: partition.diskName,
                            color = Ext4Colors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "${partition.rawDeviceNode} • ${formatBytes(partition.sizeBytes)}",
                            color = Ext4Colors.TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }

                StatusPill(
                    label = if (isMounted) strings.statusMounted else strings.candidateStatusLabel(partition.status),
                    color = accent,
                    bg = badgeBg,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MetadataChip(
                    text = if (partition.isInternal) strings.chipLocal else strings.chipExternal(partition.connectionType),
                )
                MetadataChip(text = strings.detectionMethodLabel(partition.detectionMethod))
                partition.contentType?.let { MetadataChip(text = it) }
                val activeMountPath = mountedSession?.volumePath ?: partition.mountPoint
                activeMountPath?.let { MetadataChip(text = strings.chipMounted(it)) }
            }

            Text(
                text = strings.localizedPartitionReason(partition),
                color = Ext4Colors.TextMuted,
                fontSize = 11.sp,
            )

            val uuid = partition.diskUuid ?: partition.volumeUuid
            if (uuid != null) {
                Text(
                    text = "UUID: $uuid",
                    color = Ext4Colors.TextMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }

            if (partition.isExt4Candidate) {
                HorizontalDivider(color = Ext4Colors.Border.copy(alpha = 0.6f))

                if (isPartitionBusy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 4.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Ext4Colors.Primary,
                        )
                        Text(
                            text = activeStatusDetail ?: strings.processing,
                            color = Ext4Colors.Primary,
                            fontSize = 12.sp,
                        )
                    }
                } else if (isMounted) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onOpenFinderClicked,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Ext4Colors.Success,
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Ext4Icons.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(strings.actionOpenFinder, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }

                        OutlinedButton(
                            onClick = onUnmountClicked,
                            enabled = !anyOperationBusy,
                            border = BorderStroke(1.dp, Ext4Colors.Error.copy(alpha = 0.65f)),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Ext4Icons.Eject,
                                contentDescription = null,
                                tint = Ext4Colors.Error,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(strings.actionUnmount, color = Ext4Colors.Error, fontSize = 12.sp)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Button(
                            onClick = onMountClicked,
                            enabled = !anyOperationBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (partition.status == Ext4CandidateStatus.POSSIBLE_LUKS) {
                                    Ext4Colors.Warning
                                } else {
                                    Ext4Colors.Primary
                                },
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = if (partition.status == Ext4CandidateStatus.POSSIBLE_LUKS) {
                                    Ext4Icons.LockOpen
                                } else {
                                    Icons.Default.PlayArrow
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(strings.actionMount, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(label: String, color: Color, bg: Color) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun MetadataChip(text: String) {
    Surface(
        color = Ext4Colors.Background,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, Ext4Colors.Border),
    ) {
        Text(
            text = text,
            color = Ext4Colors.TextSecondary,
            fontSize = 10.sp,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun EmptyDiskState(title: String, subtitle: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Ext4Colors.SurfaceElevated)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Ext4Icons.SearchOff,
            contentDescription = null,
            tint = Ext4Colors.TextMuted,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = Ext4Colors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = Ext4Colors.TextSecondary,
                fontSize = 11.sp,
            )
        }
    }
}

@Preview
@Composable
private fun DiskListCardDarkPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        DiskListCard(
            scanReport = DetectionPreviewData.sampleScanReport,
            displayedPartitions = DetectionPreviewData.sampleScanReport.ext4Candidates,
            showAllPartitions = false,
            onToggleShowAll = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview
@Composable
private fun DiskListCardLightPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.LIGHT) {
        DiskListCard(
            scanReport = DetectionPreviewData.sampleScanReport,
            displayedPartitions = DetectionPreviewData.sampleScanReport.ext4Candidates,
            showAllPartitions = false,
            onToggleShowAll = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
