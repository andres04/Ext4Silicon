package io.github.andres04.ext4silicon

import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

actual fun currentEpochMillis(): Long = System.currentTimeMillis()

actual fun currentFormattedTime(): String = LocalTime.now().format(timeFormatter)

actual fun currentSystemUsername(): String = System.getProperty("user.name").orEmpty().ifBlank { "usuario" }
