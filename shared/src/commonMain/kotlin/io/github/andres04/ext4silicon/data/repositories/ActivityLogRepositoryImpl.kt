package io.github.andres04.ext4silicon.data.repositories

import io.github.andres04.ext4silicon.data.datasource.ActivityLogStore
import io.github.andres04.ext4silicon.domain.repository.ActivityLogRepository

class ActivityLogRepositoryImpl(
    private val logStore: ActivityLogStore,
) : ActivityLogRepository {
    override fun append(timestamp: String, level: String, message: String) {
        logStore.append(timestamp, level, message)
    }

    override fun logFilePath(): String = logStore.logFilePath()
}
