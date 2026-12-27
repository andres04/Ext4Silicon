package io.github.andres04.ext4silicon.presentation.i18n

import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppPreferencesAndI18nTest {

    @Test
    fun languageTagDetectionMapsAllNineLanguagesAndDefaultsToEnglish() {
        assertEquals(9, AppLanguage.entries.size)
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("en-US"))
        assertEquals(AppLanguage.SPANISH, AppLanguage.fromLanguageTag("es-PE"))
        assertEquals(AppLanguage.FRENCH, AppLanguage.fromLanguageTag("fr_CA"))
        assertEquals(AppLanguage.GERMAN, AppLanguage.fromLanguageTag("de-DE"))
        assertEquals(AppLanguage.PORTUGUESE, AppLanguage.fromLanguageTag("pt-BR"))
        assertEquals(AppLanguage.ITALIAN, AppLanguage.fromLanguageTag("it-IT"))
        assertEquals(AppLanguage.JAPANESE, AppLanguage.fromLanguageTag("ja-JP"))
        assertEquals(AppLanguage.KOREAN, AppLanguage.fromLanguageTag("ko-KR"))
        assertEquals(AppLanguage.MANDARIN, AppLanguage.fromLanguageTag("zh-Hans-CN"))

        // Unsupported or blank defaults to English
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("ru-RU"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("ar-SA"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag(""))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag(null))
    }

    @Test
    fun allNineLanguagePacksHaveValidNonBlankStringsAndFormattedTemplates() {
        AppLanguage.entries.forEach { lang ->
            val strings = stringsFor(lang)
            assertTrue(strings.windowTitle.isNotBlank(), "windowTitle blank for $lang")
            assertTrue(strings.appSubtitle.isNotBlank(), "appSubtitle blank for $lang")
            assertTrue(strings.actionMount.isNotBlank(), "actionMount blank for $lang")
            assertTrue(strings.actionUnmount.isNotBlank(), "actionUnmount blank for $lang")
            assertTrue(strings.luksDialogTitle.isNotBlank(), "luksDialogTitle blank for $lang")
            assertTrue(strings.macAdminDialogTitle.isNotBlank(), "macAdminDialogTitle blank for $lang")
            assertTrue(strings.fdaDialogTitle.isNotBlank(), "fdaDialogTitle blank for $lang")

            val pluralBadge = strings.candidateBadge(3)
            assertTrue(pluralBadge.contains("3"), "candidateBadge missing count for $lang: $pluralBadge")
            assertFalse(pluralBadge.contains("{count}"), "unreplaced placeholder in $lang")

            val summary = strings.diskListSummary(2, 5)
            assertTrue(summary.contains("2") && summary.contains("5"), "diskListSummary missing counts for $lang")
            assertFalse(summary.contains("{disks}") || summary.contains("{partitions}"), "unreplaced summary placeholder in $lang")

            val device = strings.luksDevice("/dev/rdisk4s2", "900.9 GB")
            assertTrue(device.contains("/dev/rdisk4s2") && device.contains("900.9 GB"), "luksDevice missing args for $lang")
        }
    }

    @Test
    fun themeModeParsesAndTogglesCleanly() {
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromCode(null))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromCode("unknown"))
        assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromCode("light"))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromCode("DARK"))
        assertEquals(AppThemeMode.LIGHT, AppThemeMode.DARK.toggled())
        assertEquals(AppThemeMode.DARK, AppThemeMode.LIGHT.toggled())
    }
}
