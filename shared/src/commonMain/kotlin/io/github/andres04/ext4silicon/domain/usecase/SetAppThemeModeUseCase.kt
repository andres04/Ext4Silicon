package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.domain.repository.PreferencesRepository

class SetAppThemeModeUseCase(
    private val preferencesRepository: PreferencesRepository,
) {
    operator fun invoke(themeMode: AppThemeMode) {
        preferencesRepository.setThemeMode(themeMode)
    }
}
