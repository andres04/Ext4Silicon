package io.github.andres04.ext4silicon.presentation.detection.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import io.github.andres04.ext4silicon.presentation.theme.Ext4Icons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andres04.ext4silicon.AppInfo
import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.presentation.i18n.LocalStrings
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeaderBar(
    isBusy: Boolean,
    isEnvironmentReady: Boolean,
    candidateCount: Int?,
    selectedLanguage: AppLanguage,
    themeMode: AppThemeMode,
    onSelectLanguage: (AppLanguage) -> Unit,
    onToggleThemeMode: () -> Unit,
    onOpenAbout: () -> Unit,
    onScanDisks: () -> Unit,
    onOpenAlpineSetup: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding(),
        color = Ext4Colors.Surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Ext4Colors.Border),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(46.dp),
                        color = Ext4Colors.SurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Ext4Colors.Border),
                    ) {
                        Box(
                            modifier = Modifier.padding(6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Ext4SiliconLogo(modifier = Modifier.size(34.dp))
                        }
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = AppInfo.NAME,
                                color = Ext4Colors.TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Surface(
                                color = Ext4Colors.SurfaceElevated,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, Ext4Colors.Border),
                            ) {
                                Text(
                                    text = "v${AppInfo.VERSION}",
                                    color = Ext4Colors.TextMuted,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = strings.appSubtitle,
                            color = Ext4Colors.TextSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                // Top-right controls: candidate badge + theme toggle + language dropdown
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (candidateCount != null) {
                        val badgeColor = if (candidateCount > 0) Ext4Colors.Success else Ext4Colors.TextMuted
                        val badgeBg = if (candidateCount > 0) Ext4Colors.SuccessContainer else Ext4Colors.SurfaceElevated
                        Surface(
                            color = badgeBg,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                text = strings.candidateBadge(candidateCount),
                                color = badgeColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }

                    ThemeToggleButton(
                        themeMode = themeMode,
                        onToggle = onToggleThemeMode,
                    )

                    LanguageSelectorDropdown(
                        selectedLanguage = selectedLanguage,
                        onSelectLanguage = onSelectLanguage,
                    )

                    AboutButton(onClick = onOpenAbout)
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onScanDisks,
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Ext4Colors.Primary,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(
                        imageVector = Ext4Icons.Radar,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(strings.actionScanDisks, fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = onOpenAlpineSetup,
                    border = BorderStroke(
                        1.dp,
                        if (isEnvironmentReady) Ext4Colors.Success.copy(alpha = 0.5f) else Ext4Colors.Warning.copy(alpha = 0.7f),
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(
                        imageVector = if (isEnvironmentReady) Icons.Default.CheckCircle else Ext4Icons.CloudDownload,
                        contentDescription = null,
                        tint = if (isEnvironmentReady) Ext4Colors.Success else Ext4Colors.Warning,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isEnvironmentReady) strings.actionEnvironmentReady else strings.actionSetupEnvironment,
                        color = if (isEnvironmentReady) Ext4Colors.TextPrimary else Ext4Colors.Warning,
                    )
                }

                if (isBusy) {
                    OutlinedButton(
                        onClick = onCancel,
                        border = BorderStroke(1.dp, Ext4Colors.Error.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            tint = Ext4Colors.Error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(strings.actionCancel, color = Ext4Colors.Error)
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeToggleButton(
    themeMode: AppThemeMode,
    onToggle: () -> Unit,
) {
    val strings = LocalStrings.current
    val isDark = themeMode == AppThemeMode.DARK
    val icon = if (isDark) Ext4Icons.LightMode else Ext4Icons.DarkMode
    val contentDesc = if (isDark) strings.tooltipSwitchToLightTheme else strings.tooltipSwitchToDarkTheme

    Surface(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggle),
        color = Ext4Colors.SurfaceElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Ext4Colors.Border),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = if (isDark) Ext4Colors.Warning else Ext4Colors.Primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun LanguageSelectorDropdown(
    selectedLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
) {
    val strings = LocalStrings.current
    var expanded by remember { mutableStateOf(false) }

    Box {
        Surface(
            modifier = Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable { expanded = true },
            color = Ext4Colors.SurfaceElevated,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, Ext4Colors.Border),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Ext4Icons.Language,
                    contentDescription = strings.tooltipSelectLanguage,
                    tint = Ext4Colors.TextSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = selectedLanguage.shortCode,
                    color = Ext4Colors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Ext4Colors.TextSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = Ext4Colors.Surface,
            border = BorderStroke(1.dp, Ext4Colors.Border),
            shape = RoundedCornerShape(12.dp),
        ) {
            AppLanguage.entries.forEach { language ->
                val isSelected = language == selectedLanguage
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = language.shortCode,
                                color = if (isSelected) Ext4Colors.Primary else Ext4Colors.TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = language.nativeName,
                                color = if (isSelected) Ext4Colors.Primary else Ext4Colors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    },
                    trailingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = Ext4Colors.Primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelectLanguage(language)
                    },
                )
            }
        }
    }
}

@Composable
private fun AboutButton(
    onClick: () -> Unit,
) {
    val strings = LocalStrings.current

    Surface(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        color = Ext4Colors.SurfaceElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Ext4Colors.Border),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = strings.tooltipAbout,
                tint = Ext4Colors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Preview
@Composable
private fun HeaderBarDarkPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        HeaderBar(
            isBusy = false,
            isEnvironmentReady = true,
            candidateCount = 1,
            selectedLanguage = AppLanguage.ENGLISH,
            themeMode = AppThemeMode.DARK,
            onSelectLanguage = {},
            onToggleThemeMode = {},
            onOpenAbout = {},
            onScanDisks = {},
            onOpenAlpineSetup = {},
            onCancel = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview
@Composable
private fun HeaderBarLightPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.LIGHT) {
        HeaderBar(
            isBusy = false,
            isEnvironmentReady = true,
            candidateCount = 1,
            selectedLanguage = AppLanguage.SPANISH,
            themeMode = AppThemeMode.LIGHT,
            onSelectLanguage = {},
            onToggleThemeMode = {},
            onOpenAbout = {},
            onScanDisks = {},
            onOpenAlpineSetup = {},
            onCancel = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
