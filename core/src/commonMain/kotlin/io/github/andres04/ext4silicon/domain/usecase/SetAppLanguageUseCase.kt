package io.github.andres04.ext4silicon.domain.usecase

import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.repository.PreferencesRepository

class SetAppLanguageUseCase(
    private val preferencesRepository: PreferencesRepository,
) {
    operator fun invoke(language: AppLanguage) {
        preferencesRepository.setLanguage(language)
    }
}
