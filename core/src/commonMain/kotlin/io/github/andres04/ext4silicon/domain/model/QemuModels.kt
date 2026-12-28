package io.github.andres04.ext4silicon.domain.model

sealed interface QemuInstallStatus {
    data object Checking : QemuInstallStatus
    data class NotInstalled(val homebrewAvailable: Boolean) : QemuInstallStatus
    data class Installing(val detail: String) : QemuInstallStatus
    data class Ready(
        val binaryPath: String,
        val version: String,
    ) : QemuInstallStatus

    data class Failed(val message: String) : QemuInstallStatus
}
