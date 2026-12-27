package io.github.andres04.ext4silicon.presentation.detection.components

import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.andres04.ext4silicon.presentation.theme.Ext4Colors

@Composable
actual fun PlatformVerticalScrollbar(
    scrollState: ScrollState,
    modifier: Modifier,
) {
    if (scrollState.maxValue <= 0) return

    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(scrollState),
        modifier = modifier,
        style = LocalScrollbarStyle.current.copy(
            thickness = 7.dp,
            unhoverColor = Ext4Colors.Border,
            hoverColor = Ext4Colors.TextMuted,
            shape = RoundedCornerShape(4.dp),
        ),
    )
}
