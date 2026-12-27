package io.github.andres04.ext4silicon.presentation.detection.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import io.github.andres04.ext4silicon.presentation.theme.Ext4Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.presentation.detection.PipelineStep
import io.github.andres04.ext4silicon.presentation.detection.PipelineStepStatus
import io.github.andres04.ext4silicon.presentation.detection.formatElapsedMs
import io.github.andres04.ext4silicon.presentation.i18n.LocalStrings
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors
import io.github.andres04.ext4silicon.presentation.theme.Ext4SiliconTheme

@Composable
fun PipelineCard(
    steps: List<PipelineStep>,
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Ext4Icons.LinearScale,
                    contentDescription = null,
                    tint = Ext4Colors.Primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = strings.pipelineTitle,
                    color = Ext4Colors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            steps.forEachIndexed { index, step ->
                PipelineStepRow(step = step)
                if (index < steps.lastIndex) {
                    HorizontalDivider(color = Ext4Colors.Border.copy(alpha = 0.6f))
                }
            }
        }
    }
}

@Composable
private fun PipelineStepRow(step: PipelineStep) {
    val strings = LocalStrings.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (step.status) {
            PipelineStepStatus.PENDING -> Icon(
                imageVector = Ext4Icons.RadioButtonUnchecked,
                contentDescription = strings.stepPending,
                tint = Ext4Colors.TextMuted,
                modifier = Modifier.size(20.dp),
            )
            PipelineStepStatus.RUNNING -> CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Ext4Colors.Primary,
            )
            PipelineStepStatus.COMPLETED -> Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = strings.stepCompleted,
                tint = Ext4Colors.Success,
                modifier = Modifier.size(20.dp),
            )
            PipelineStepStatus.SKIPPED -> Icon(
                imageVector = Ext4Icons.RemoveCircleOutline,
                contentDescription = strings.stepSkipped,
                tint = Ext4Colors.TextSecondary,
                modifier = Modifier.size(20.dp),
            )
            PipelineStepStatus.FAILED -> Icon(
                imageVector = Ext4Icons.Error,
                contentDescription = strings.stepFailed,
                tint = Ext4Colors.Error,
                modifier = Modifier.size(20.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = strings.pipelineStepTitle(step.id),
                color = when (step.status) {
                    PipelineStepStatus.PENDING -> Ext4Colors.TextSecondary
                    PipelineStepStatus.FAILED -> Ext4Colors.Error
                    else -> Ext4Colors.TextPrimary
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = step.detail.ifBlank { strings.pipelineStepDescription(step.id) },
                color = Ext4Colors.TextMuted,
                fontSize = 11.sp,
            )
        }

        val elapsedText = formatElapsedMs(step.elapsedMs)
        if (elapsedText.isNotEmpty()) {
            Text(
                text = elapsedText,
                color = Ext4Colors.TextMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Preview
@Composable
private fun PipelineCardPreview() {
    Ext4SiliconTheme(themeMode = AppThemeMode.DARK) {
        PipelineCard(
            steps = DetectionPreviewData.sampleSteps,
            modifier = Modifier.padding(16.dp),
        )
    }
}
