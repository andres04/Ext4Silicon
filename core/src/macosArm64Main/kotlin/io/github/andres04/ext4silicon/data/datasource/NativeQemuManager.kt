package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.QemuInstallStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

class NativeQemuManager : QemuManager {

    override suspend fun getStatus(): QemuInstallStatus = withContext(Dispatchers.IO) {
        val binary = QEMU_CANDIDATES.firstOrNull { NativeFs.isExecutable(it) }
        if (binary != null) {
            val res = NativeProcess.run(binary, listOf("--version"), timeoutSeconds = 5)
            val version = res.stdout.lineSequence().firstOrNull()?.trim().orEmpty().ifBlank { "qemu-system-aarch64" }
            return@withContext QemuInstallStatus.Ready(binaryPath = binary, version = version)
        }
        val brew = BREW_CANDIDATES.firstOrNull { NativeFs.isExecutable(it) }
        QemuInstallStatus.NotInstalled(homebrewAvailable = brew != null)
    }

    override suspend fun installQemu(onProgress: suspend (QemuInstallStatus) -> Unit) = withContext(Dispatchers.IO) {
        val current = getStatus()
        if (current is QemuInstallStatus.Ready) {
            onProgress(current)
            return@withContext
        }
        val brew = BREW_CANDIDATES.firstOrNull { NativeFs.isExecutable(it) }
        if (brew == null) {
            onProgress(QemuInstallStatus.Failed("Homebrew is not installed. Install Homebrew first (https://brew.sh) and run: brew install qemu"))
            return@withContext
        }
        onProgress(QemuInstallStatus.Installing("Running brew install qemu..."))
        val res = NativeProcess.run(brew, listOf("install", "qemu"), timeoutSeconds = 600)
        if (res.exitCode != 0) {
            onProgress(QemuInstallStatus.Failed("brew install qemu failed: ${res.combinedOutput.takeLast(300)}"))
            return@withContext
        }
        onProgress(getStatus())
    }

    companion object {
        private val QEMU_CANDIDATES = listOf(
            "/opt/homebrew/bin/qemu-system-aarch64",
            "/usr/local/bin/qemu-system-aarch64",
        )
        private val BREW_CANDIDATES = listOf(
            "/opt/homebrew/bin/brew",
            "/usr/local/bin/brew",
        )
    }
}
