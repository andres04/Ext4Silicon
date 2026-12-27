package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class MacPreferencesStoreTest {

    @Test
    fun detectsSystemLanguageOnFirstLaunchAndFallsBackToEnglish() {
        val tempDir = createTempDirectory("ext4silicon-prefs-test").toFile()
        try {
            val file = File(tempDir, "settings.properties")
            val japaneseStore = MacPreferencesStore(
                settingsFile = file,
                systemLanguageTagProvider = { "ja-JP" },
            )
            val prefsJa = japaneseStore.load()
            assertEquals(AppLanguage.JAPANESE, prefsJa.language)
            assertEquals(AppThemeMode.DARK, prefsJa.themeMode)

            val unsupportedStore = MacPreferencesStore(
                settingsFile = file,
                systemLanguageTagProvider = { "nl-NL" },
            )
            val prefsFallback = unsupportedStore.load()
            assertEquals(AppLanguage.ENGLISH, prefsFallback.language)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun persistsAndReloadsSelectedLanguageAndThemeMode() {
        val tempDir = createTempDirectory("ext4silicon-prefs-save").toFile()
        try {
            val file = File(tempDir, "settings.properties")
            val store = MacPreferencesStore(
                settingsFile = file,
                systemLanguageTagProvider = { "en-US" },
            )
            store.saveLanguage(AppLanguage.FRENCH)
            store.saveThemeMode(AppThemeMode.LIGHT)

            val reloaded = MacPreferencesStore(
                settingsFile = file,
                systemLanguageTagProvider = { "de-DE" },
            ).load()
            assertEquals(AppLanguage.FRENCH, reloaded.language)
            assertEquals(AppThemeMode.LIGHT, reloaded.themeMode)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
