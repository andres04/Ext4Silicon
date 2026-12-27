package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.AppPreferences
import io.github.andres04.ext4silicon.domain.repository.PreferencesRepository

class GetAppPreferencesUseCase(
    private val preferencesRepository: PreferencesRepository,
) {
    operator fun invoke(): AppPreferences = preferencesRepository.getPreferences()
}
