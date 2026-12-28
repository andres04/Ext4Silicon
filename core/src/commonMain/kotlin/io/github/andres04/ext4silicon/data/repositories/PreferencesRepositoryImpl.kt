package io.github.andres04.ext4silicon.data.repositories

import io.github.andres04.ext4silicon.data.datasource.PreferencesStore
import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.AppPreferences
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import io.github.andres04.ext4silicon.domain.repository.PreferencesRepository

class PreferencesRepositoryImpl(
    private val store: PreferencesStore,
) : PreferencesRepository {
    override fun getPreferences(): AppPreferences = store.load()

    override fun setLanguage(language: AppLanguage) {
        store.saveLanguage(language)
    }

    override fun setThemeMode(themeMode: AppThemeMode) {
        store.saveThemeMode(themeMode)
    }
}
