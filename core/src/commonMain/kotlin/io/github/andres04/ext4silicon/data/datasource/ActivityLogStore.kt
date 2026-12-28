package io.github.andres04.ext4silicon.data.datasource

interface ActivityLogStore {
    fun append(timestamp: String, level: String, message: String)
    fun logFilePath(): String
}
