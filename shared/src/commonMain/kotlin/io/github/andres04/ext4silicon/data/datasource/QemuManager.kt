package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.QemuInstallStatus

interface QemuManager {
    suspend fun getStatus(): QemuInstallStatus
    suspend fun installQemu(onProgress: suspend (QemuInstallStatus) -> Unit)
}
