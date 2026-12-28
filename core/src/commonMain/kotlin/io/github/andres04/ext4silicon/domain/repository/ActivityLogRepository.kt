package io.github.andres04.ext4silicon.domain.repository

interface ActivityLogRepository {
    fun append(timestamp: String, level: String, message: String)
    fun logFilePath(): String
}
