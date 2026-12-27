package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.AppPreferences
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import java.io.File
import java.util.Locale
import java.util.Properties

class MacPreferencesStore(
    private val settingsFile: File = defaultSettingsFile(),
    private val systemLanguageTagProvider: () -> String = { Locale.getDefault().toLanguageTag() },
) : PreferencesStore {

    @Synchronized
    override fun load(): AppPreferences {
        val props = readProperties()
        val savedLanguageCode = props.getProperty(KEY_LANGUAGE)
        val language = if (!savedLanguageCode.isNullOrBlank()) {
            AppLanguage.fromLanguageTag(savedLanguageCode)
        } else {
            AppLanguage.fromLanguageTag(systemLanguageTagProvider())
        }
        val themeMode = AppThemeMode.fromCode(props.getProperty(KEY_THEME))
        return AppPreferences(
            language = language,
            themeMode = themeMode,
        )
    }

    @Synchronized
    override fun saveLanguage(language: AppLanguage) {
        val props = readProperties()
        props.setProperty(KEY_LANGUAGE, language.code)
        writeProperties(props)
    }

    @Synchronized
    override fun saveThemeMode(themeMode: AppThemeMode) {
        val props = readProperties()
        props.setProperty(KEY_THEME, themeMode.code)
        writeProperties(props)
    }

    private fun readProperties(): Properties {
        val props = Properties()
        if (settingsFile.isFile) {
            runCatching {
                settingsFile.inputStream().use { props.load(it) }
            }
        }
        return props
    }

    private fun writeProperties(props: Properties) {
        runCatching {
            settingsFile.parentFile?.mkdirs()
            settingsFile.outputStream().use {
                props.store(it, "Ext4Silicon non-sensitive user preferences")
            }
        }
    }

    companion object {
        private const val KEY_LANGUAGE = "language"
        private const val KEY_THEME = "theme"

        fun defaultSettingsFile(): File {
            val home = System.getProperty("user.home").orEmpty().ifBlank { "." }
            return File(File(home, ".ext4silicon"), "settings.properties")
        }
    }
}
