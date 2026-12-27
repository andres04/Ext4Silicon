package io.github.andres04.ext4silicon.data.datasource

import java.io.File
import java.io.FileWriter
import java.nio.charset.StandardCharsets
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class MacActivityLogStore(
    private val logDir: File = defaultLogDir(),
) : ActivityLogStore {

    private val lock = Any()
    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val sessionFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val logFile: File
        get() = File(logDir, "ext4silicon.log")

    init {
        writeSessionHeader()
    }

    override fun logFilePath(): String = logFile.absolutePath

    override fun append(timestamp: String, level: String, message: String) {
        synchronized(lock) {
            runCatching {
                ensureDirectory()
                rotateIfNeeded()
                val date = LocalDateTime.now().format(dateFormatter)
                val singleLine = message.replace('\r', ' ').replace('\n', ' ')
                val line = "[$date $timestamp] [$level] $singleLine\n"
                FileWriter(logFile, StandardCharsets.UTF_8, true).use { writer ->
                    writer.write(line)
                }
            }
        }
    }

    private fun writeSessionHeader() {
        synchronized(lock) {
            runCatching {
                ensureDirectory()
                rotateIfNeeded()
                val startedAt = LocalDateTime.now().format(sessionFormatter)
                val header = "\n=== Ext4Silicon session started at $startedAt ===\n"
                FileWriter(logFile, StandardCharsets.UTF_8, true).use { writer ->
                    writer.write(header)
                }
            }
        }
    }

    private fun ensureDirectory() {
        if (!logDir.exists()) {
            logDir.mkdirs()
        }
    }

    private fun rotateIfNeeded() {
        if (logFile.exists() && logFile.length() > MAX_LOG_SIZE_BYTES) {
            val backup = File(logDir, "ext4silicon.log.old")
            if (backup.exists()) backup.delete()
            logFile.renameTo(backup)
        }
    }

    companion object {
        private const val MAX_LOG_SIZE_BYTES = 5L * 1024L * 1024L

        fun defaultLogDir(): File {
            val userHome = System.getProperty("user.home")
            return File(userHome, ".ext4silicon/logs")
        }
    }
}
