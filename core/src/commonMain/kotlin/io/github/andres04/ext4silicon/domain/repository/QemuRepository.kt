package io.github.andres04.ext4silicon.domain.repository

import io.github.andres04.ext4silicon.domain.model.QemuInstallStatus
import kotlinx.coroutines.flow.Flow

interface QemuRepository {
    suspend fun getStatus(): QemuInstallStatus
    fun installQemu(): Flow<QemuInstallStatus>
}
