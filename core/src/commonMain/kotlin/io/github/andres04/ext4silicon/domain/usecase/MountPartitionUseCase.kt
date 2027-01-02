package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.EncryptionMode
import io.github.andres04.ext4silicon.domain.model.MountErrorCode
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
        encryptionMode: EncryptionMode = if (luksPassphrase != null) EncryptionMode.LUKS else EncryptionMode.NONE,
    ): Flow<MountProgress> {
        if (alpineIsoPath.isBlank()) {
            luksPassphrase?.fill('\u0000')
            return flowOf(
                MountProgress.Failed(
                    message = "",
                    errorCode = MountErrorCode.ALPINE_IMAGE_MISSING,
                ),
            )
        }
        if (encryptionMode != EncryptionMode.NONE && (luksPassphrase == null || luksPassphrase.isEmpty())) {
            return flowOf(
                MountProgress.WrongPassphrase(
                    message = "",
                    errorCode = MountErrorCode.EMPTY_PASSPHRASE,
                ),
            )
        }
        return mountRepository.mountPartition(
            partition = partition,
            alpineIsoPath = alpineIsoPath,
            luksPassphrase = luksPassphrase,
            encryptionMode = encryptionMode,
        )
    }
}
