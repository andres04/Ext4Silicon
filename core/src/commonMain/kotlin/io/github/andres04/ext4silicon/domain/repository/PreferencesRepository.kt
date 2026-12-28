package io.github.andres04.ext4silicon.domain.repository

import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.AppPreferences
import io.github.andres04.ext4silicon.domain.model.AppThemeMode

interface PreferencesRepository {
    fun getPreferences(): AppPreferences
    fun setLanguage(language: AppLanguage)
    fun setThemeMode(themeMode: AppThemeMode)
}
