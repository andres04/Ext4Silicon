package io.github.andres04.ext4silicon

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension

fun main() = application {
    val windowState = rememberWindowState(
        width = 1080.dp,
        height = 800.dp,
        position = WindowPosition(Alignment.Center),
    )
    var windowTitle by remember { mutableStateOf("Ext4Silicon") }

    Window(
        onCloseRequest = ::exitApplication,
        title = windowTitle,
        state = windowState,
    ) {
        window.minimumSize = Dimension(520, 620)
        App(onWindowTitleChange = { windowTitle = it })
    }
}
