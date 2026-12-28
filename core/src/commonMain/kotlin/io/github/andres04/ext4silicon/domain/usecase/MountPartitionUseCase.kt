package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.MountProgress
import io.github.andres04.ext4silicon.domain.repository.MountRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class MountPartitionUseCase(
    private val mountRepository: MountRepository,
) {
    operator fun invoke(
        partition: DiskPartition,
        alpineIsoPath: String,
        luksPassphrase: CharArray?,
        macAdminPassword: CharArray? = null,
    ): Flow<MountProgress> {
        if (alpineIsoPath.isBlank()) {
            luksPassphrase?.fill('\u0000')
            macAdminPassword?.fill('\u0000')
            return flowOf(
                MountProgress.Failed("Primero descarga la imagen Alpine Linux (aarch64) para poder montar."),
            )
        }
        if (luksPassphrase != null && luksPassphrase.isEmpty()) {
            macAdminPassword?.fill('\u0000')
            return flowOf(
                MountProgress.WrongPassphrase("Ingresa la clave LUKS para desbloquear la partición."),
            )
        }
        return mountRepository.mountPartition(
            partition = partition,
            alpineIsoPath = alpineIsoPath,
            luksPassphrase = luksPassphrase,
            macAdminPassword = macAdminPassword,
        )
    }
}
