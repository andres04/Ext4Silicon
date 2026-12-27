package io.github.andres04.ext4silicon.presentation.detection.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme
import kotlin.math.min

/**
 * Monochrome wireframe logo combining Tux (Linux) seated atop a macOS Finder-style drive icon.
 * Automatically renders light strokes in dark mode and dark strokes in light mode.
 */
@Composable
fun Ext4SiliconLogo(
    modifier: Modifier = Modifier,
    color: Color = Ext4Colors.TextPrimary,
) {
    Canvas(modifier = modifier) {
        val side = min(size.width, size.height)
        val u = side / 48f
        val ox = (size.width - side) / 2f
        val oy = (size.height - side) / 2f

        fun pt(x: Float, y: Float) = Offset(ox + x * u, oy + y * u)

        val mainStroke = Stroke(
            width = 2.1f * u,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        val detailStroke = Stroke(
            width = 1.55f * u,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )

        // --- 1. macOS-style external drive wireframe (bottom half) ---
        // Front rounded bezel
        drawRoundRect(
            color = color,
            topLeft = pt(6f, 33.5f),
            size = Size(36f * u, 10f * u),
            cornerRadius = CornerRadius(4.6f * u, 4.6f * u),
            style = mainStroke,
        )

        // Drive LED indicator dot on the right side of the bezel (like macOS Finder drive icon)
        drawCircle(
            color = color,
            radius = 1.55f * u,
            center = pt(36.2f, 38.5f),
        )

        // Perspective top shell slopes (split cleanly around Tux's feet)
        val leftShell = Path().apply {
            moveTo(ox + 6.7f * u, oy + 35.8f * u)
            lineTo(ox + 11.4f * u, oy + 26.8f * u)
            quadraticTo(ox + 12.3f * u, oy + 25.0f * u, ox + 14.3f * u, oy + 25.0f * u)
            lineTo(ox + 16.0f * u, oy + 25.0f * u)
        }
        drawPath(path = leftShell, color = color, style = mainStroke)

        val rightShell = Path().apply {
            moveTo(ox + 41.3f * u, oy + 35.8f * u)
            lineTo(ox + 36.6f * u, oy + 26.8f * u)
            quadraticTo(ox + 35.7f * u, oy + 25.0f * u, ox + 33.7f * u, oy + 25.0f * u)
            lineTo(ox + 32.0f * u, oy + 25.0f * u)
        }
        drawPath(path = rightShell, color = color, style = mainStroke)

        // --- 2. Tux silhouette wireframe (top half, resting on the drive) ---
        val tuxOutline = Path().apply {
            // Left flipper / shoulder curving up into rounded head
            moveTo(ox + 15.8f * u, oy + 25.2f * u)
            cubicTo(
                ox + 12.2f * u, oy + 22.8f * u,
                ox + 13.0f * u, oy + 17.5f * u,
                ox + 16.6f * u, oy + 14.4f * u,
            )
            cubicTo(
                ox + 16.1f * u, oy + 7.8f * u,
                ox + 19.3f * u, oy + 4.2f * u,
                ox + 24.0f * u, oy + 4.2f * u,
            )
            cubicTo(
                ox + 28.7f * u, oy + 4.2f * u,
                ox + 31.9f * u, oy + 7.8f * u,
                ox + 31.4f * u, oy + 14.4f * u,
            )
            // Right flipper symmetrical
            cubicTo(
                ox + 35.0f * u, oy + 17.5f * u,
                ox + 35.8f * u, oy + 22.8f * u,
                ox + 32.2f * u, oy + 25.2f * u,
            )
        }
        drawPath(path = tuxOutline, color = color, style = mainStroke)

        // Tux belly arch wireframe
        val tuxBelly = Path().apply {
            moveTo(ox + 18.6f * u, oy + 25.6f * u)
            cubicTo(
                ox + 18.4f * u, oy + 20.0f * u,
                ox + 20.8f * u, oy + 18.0f * u,
                ox + 24.0f * u, oy + 18.0f * u,
            )
            cubicTo(
                ox + 27.2f * u, oy + 18.0f * u,
                ox + 29.6f * u, oy + 20.0f * u,
                ox + 29.4f * u, oy + 25.6f * u,
            )
        }
        drawPath(path = tuxBelly, color = color, style = detailStroke)

        // Tux eyes
        drawCircle(
            color = color,
            radius = 1.35f * u,
            center = pt(21.1f, 10.7f),
        )
        drawCircle(
            color = color,
            radius = 1.35f * u,
            center = pt(26.9f, 10.7f),
        )

        // Tux beak (wireframe rounded diamond / smiling beak)
        val tuxBeak = Path().apply {
            moveTo(ox + 21.0f * u, oy + 13.8f * u)
            quadraticTo(ox + 24.0f * u, oy + 12.1f * u, ox + 27.0f * u, oy + 13.8f * u)
            quadraticTo(ox + 24.0f * u, oy + 16.6f * u, ox + 21.0f * u, oy + 13.8f * u)
            close()
        }
        drawPath(path = tuxBeak, color = color, style = detailStroke)

        // Tux webbed feet perched on the top rim of the macOS drive
        drawRoundRect(
            color = color,
            topLeft = pt(15.6f, 25.4f),
            size = Size(6.2f * u, 3.2f * u),
            cornerRadius = CornerRadius(1.6f * u, 1.6f * u),
            style = detailStroke,
        )
        drawRoundRect(
            color = color,
            topLeft = pt(26.2f, 25.4f),
            size = Size(6.2f * u, 3.2f * u),
            cornerRadius = CornerRadius(1.6f * u, 1.6f * u),
            style = detailStroke,
        )

        // Subtle connecting rim between feet
        drawLine(
            color = color,
            start = pt(22.0f, 26.8f),
            end = pt(26.0f, 26.8f),
            strokeWidth = 1.6f * u,
            cap = StrokeCap.Round,
        )
    }
}

@Preview
@Composable
private fun Ext4SiliconLogoDarkPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        Box(modifier = Modifier.padding(16.dp)) {
            Ext4SiliconLogo(modifier = Modifier.size(64.dp))
        }
    }
}

@Preview
@Composable
private fun Ext4SiliconLogoLightPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.LIGHT) {
        Box(modifier = Modifier.padding(16.dp)) {
            Ext4SiliconLogo(modifier = Modifier.size(64.dp))
        }
    }
}
