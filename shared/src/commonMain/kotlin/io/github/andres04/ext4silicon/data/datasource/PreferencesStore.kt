package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.AppPreferences
import io.github.andres04.ext4silicon.domain.model.AppThemeMode

interface PreferencesStore {
    fun load(): AppPreferences
    fun saveLanguage(language: AppLanguage)
    fun saveThemeMode(themeMode: AppThemeMode)
}
