package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.MountProgress
import io.github.andres04.ext4silicon.domain.model.MountSession
import io.github.andres04.ext4silicon.domain.repository.MountRepository
import kotlinx.coroutines.flow.Flow

class UnmountPartitionUseCase(
    private val mountRepository: MountRepository,
) {
    operator fun invoke(session: MountSession): Flow<MountProgress> {
        return mountRepository.unmountPartition(session)
    }
}
