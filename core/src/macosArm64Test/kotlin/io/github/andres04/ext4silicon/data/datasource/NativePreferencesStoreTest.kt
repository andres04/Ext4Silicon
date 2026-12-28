package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.currentEpochMillis
import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import kotlin.test.Test
import kotlin.test.assertEquals

class NativePreferencesStoreTest {

    @Test
    fun detectsSystemLanguageOnFirstLaunchAndFallsBackToEnglish() {
        val tempDir = "/tmp/ext4silicon-prefs-test-${currentEpochMillis()}"
        NativeFs.mkdirs(tempDir)
        try {
            val file = "$tempDir/settings.properties"
            val japaneseStore = NativePreferencesStore(
                settingsPath = file,
                systemLanguageTagProvider = { "ja-JP" },
            )
            val prefsJa = japaneseStore.load()
            assertEquals(AppLanguage.JAPANESE, prefsJa.language)
            assertEquals(AppThemeMode.DARK, prefsJa.themeMode)

            val unsupportedStore = NativePreferencesStore(
                settingsPath = file,
                systemLanguageTagProvider = { "nl-NL" },
            )
            val prefsFallback = unsupportedStore.load()
            assertEquals(AppLanguage.ENGLISH, prefsFallback.language)
        } finally {
            NativeFs.remove(tempDir)
        }
    }

    @Test
    fun persistsAndReloadsSelectedLanguageAndThemeMode() {
        val tempDir = "/tmp/ext4silicon-prefs-save-${currentEpochMillis()}"
        NativeFs.mkdirs(tempDir)
        try {
            val file = "$tempDir/settings.properties"
            val store = NativePreferencesStore(
                settingsPath = file,
                systemLanguageTagProvider = { "en-US" },
            )
            store.saveLanguage(AppLanguage.FRENCH)
            store.saveThemeMode(AppThemeMode.LIGHT)

            val reloaded = NativePreferencesStore(
                settingsPath = file,
                systemLanguageTagProvider = { "de-DE" },
            ).load()
            assertEquals(AppLanguage.FRENCH, reloaded.language)
            assertEquals(AppThemeMode.LIGHT, reloaded.themeMode)
        } finally {
            NativeFs.remove(tempDir)
        }
    }
}
