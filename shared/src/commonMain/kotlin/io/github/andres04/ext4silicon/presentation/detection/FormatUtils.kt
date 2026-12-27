package io.github.andres04.ext4silicon.presentation.detection

import kotlin.math.roundToLong

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unitIndex = 0
    while (value >= 1000.0 && unitIndex < units.lastIndex) {
        value /= 1000.0
        unitIndex++
    }
    return if (unitIndex == 0) {
        "$bytes B"
    } else {
        val rounded = (value * 10.0).roundToLong() / 10.0
        "$rounded ${units[unitIndex]}"
    }
}

fun formatElapsedMs(elapsedMs: Long?): String {
    if (elapsedMs == null) return ""
    return if (elapsedMs < 1000L) {
        "${elapsedMs} ms"
    } else {
        val seconds = (elapsedMs / 100.0).roundToLong() / 10.0
        "$seconds s"
    }
}
