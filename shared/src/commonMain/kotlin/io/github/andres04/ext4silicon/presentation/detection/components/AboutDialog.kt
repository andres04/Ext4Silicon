package io.github.andres04.ext4silicon.presentation.detection.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import io.github.andres04.ext4silicon.presentation.theme.Ext4Icons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.presentation.i18n.LocalStrings
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme

private const val AUTHOR_NAME = "Andrés Escobar"
private const val AUTHOR_GITHUB_URL = "https://github.com/andres04"

@Composable
fun AboutDialog(
    onDismiss: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        AboutDialogContent(
            onOpenGithub = {
                runCatching { uriHandler.openUri(AUTHOR_GITHUB_URL) }
            },
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun AboutDialogContent(
    onOpenGithub: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current

    Surface(
        modifier = modifier
            .padding(24.dp)
            .widthIn(min = 320.dp, max = 440.dp),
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
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = strings.aboutDialogTitle,
                    color = Ext4Colors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = strings.close,
                        tint = Ext4Colors.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            HorizontalDivider(color = Ext4Colors.Border)

            // Body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    color = Ext4Colors.Surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Ext4Colors.Border),
                ) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .padding(12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Ext4SiliconLogo(modifier = Modifier.size(60.dp))
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Ext4Silicon",
                        color = Ext4Colors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "macOS • Apple Silicon (aarch64)",
                        color = Ext4Colors.TextMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                Text(
                    text = strings.aboutDescription,
                    color = Ext4Colors.TextSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp,
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Ext4Colors.Surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Ext4Colors.Border),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = Ext4Colors.Primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = strings.aboutAuthorLabel,
                                color = Ext4Colors.TextMuted,
                                fontSize = 11.sp,
                            )
                            Text(
                                text = AUTHOR_NAME,
                                color = Ext4Colors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenGithub)
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Ext4Icons.OpenInNew,
                                contentDescription = strings.aboutOpenGithub,
                                tint = Ext4Colors.Primary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = AUTHOR_GITHUB_URL,
                                color = Ext4Colors.Primary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                textDecoration = TextDecoration.Underline,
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
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Ext4Colors.Primary,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Spacer(Modifier.width(4.dp))
                    Text(strings.close, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(4.dp))
                }
            }
        }
    }
}

@Preview(widthDp = 460, heightDp = 460)
@Composable
private fun AboutDialogDarkPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        AboutDialogContent(
            onOpenGithub = {},
            onDismiss = {},
        )
    }
}

@Preview(widthDp = 460, heightDp = 460)
@Composable
private fun AboutDialogLightPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.LIGHT) {
        AboutDialogContent(
            onOpenGithub = {},
            onDismiss = {},
        )
    }
}
