package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.repository.ActivityLogRepository

class AppendLogUseCase(
    private val activityLogRepository: ActivityLogRepository,
) {
    operator fun invoke(timestamp: String, level: String, message: String) {
        activityLogRepository.append(timestamp, level, message)
    }

    fun logFilePath(): String = activityLogRepository.logFilePath()
}
