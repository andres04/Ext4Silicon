package io.github.andres04.ext4silicon.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import io.github.andres04.ext4silicon.domain.model.AppThemeMode

@Immutable
data class Ext4ColorPalette(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val logBackground: Color,
    val border: Color,
    val primary: Color,
    val primaryContainer: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
)

val Ext4DarkPalette = Ext4ColorPalette(
    background = Color(0xFF0E1117),
    surface = Color(0xFF161B25),
    surfaceElevated = Color(0xFF1D2330),
    logBackground = Color(0xFF0A0D12),
    border = Color(0xFF283042),
    primary = Color(0xFF3B82F6),
    primaryContainer = Color(0xFF132645),
    success = Color(0xFF22C55E),
    successContainer = Color(0xFF102A1B),
    warning = Color(0xFFF59E0B),
    warningContainer = Color(0xFF2B2110),
    error = Color(0xFFEF4444),
    errorContainer = Color(0xFF2C1416),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF94A3B8),
    textMuted = Color(0xFF64748B),
)

val Ext4LightPalette = Ext4ColorPalette(
    background = Color(0xFFF3F6FA),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF1F5F9),
    logBackground = Color(0xFFF8FAFC),
    border = Color(0xFFD8E0EC),
    primary = Color(0xFF2563EB),
    primaryContainer = Color(0xFFDBEAFE),
    success = Color(0xFF15803D),
    successContainer = Color(0xFFDCFCE7),
    warning = Color(0xFFD97706),
    warningContainer = Color(0xFFFEF3C7),
    error = Color(0xFFDC2626),
    errorContainer = Color(0xFFFEE2E2),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
)

val LocalExt4Colors = staticCompositionLocalOf { Ext4DarkPalette }

object Ext4Colors {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.background
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.surface
    val SurfaceElevated: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.surfaceElevated
    val LogBackground: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.logBackground
    val Border: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.border
    val Primary: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.primary
    val PrimaryContainer: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.primaryContainer
    val Success: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.success
    val SuccessContainer: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.successContainer
    val Warning: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.warning
    val WarningContainer: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.warningContainer
    val Error: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.error
    val ErrorContainer: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.errorContainer
    val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.textSecondary
    val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalExt4Colors.current.textMuted
}

private val Ext4DarkColorScheme = darkColorScheme(
    primary = Ext4DarkPalette.primary,
    onPrimary = Color.White,
    primaryContainer = Ext4DarkPalette.primaryContainer,
    onPrimaryContainer = Ext4DarkPalette.textPrimary,
    background = Ext4DarkPalette.background,
    onBackground = Ext4DarkPalette.textPrimary,
    surface = Ext4DarkPalette.surface,
    onSurface = Ext4DarkPalette.textPrimary,
    surfaceVariant = Ext4DarkPalette.surfaceElevated,
    onSurfaceVariant = Ext4DarkPalette.textSecondary,
    surfaceContainer = Ext4DarkPalette.surface,
    surfaceContainerHigh = Ext4DarkPalette.surfaceElevated,
    outline = Ext4DarkPalette.border,
    error = Ext4DarkPalette.error,
    errorContainer = Ext4DarkPalette.errorContainer,
)

private val Ext4LightColorScheme = lightColorScheme(
    primary = Ext4LightPalette.primary,
    onPrimary = Color.White,
    primaryContainer = Ext4LightPalette.primaryContainer,
    onPrimaryContainer = Ext4LightPalette.textPrimary,
    background = Ext4LightPalette.background,
    onBackground = Ext4LightPalette.textPrimary,
    surface = Ext4LightPalette.surface,
    onSurface = Ext4LightPalette.textPrimary,
    surfaceVariant = Ext4LightPalette.surfaceElevated,
    onSurfaceVariant = Ext4LightPalette.textSecondary,
    surfaceContainer = Ext4LightPalette.surface,
    surfaceContainerHigh = Ext4LightPalette.surfaceElevated,
    outline = Ext4LightPalette.border,
    error = Ext4LightPalette.error,
    errorContainer = Ext4LightPalette.errorContainer,
)

@Composable
fun Ext4SiliconTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val palette = if (themeMode == AppThemeMode.DARK) Ext4DarkPalette else Ext4LightPalette
    val colorScheme = if (themeMode == AppThemeMode.DARK) Ext4DarkColorScheme else Ext4LightColorScheme

    CompositionLocalProvider(LocalExt4Colors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
