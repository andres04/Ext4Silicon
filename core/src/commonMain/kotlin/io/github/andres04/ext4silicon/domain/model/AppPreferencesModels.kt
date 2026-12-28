package io.github.andres04.ext4silicon.domain.model

enum class AppLanguage(
    val code: String,
    val nativeName: String,
    val shortCode: String,
) {
    ENGLISH("en", "English", "EN"),
    SPANISH("es", "Español", "ES"),
    FRENCH("fr", "Français", "FR"),
    GERMAN("de", "Deutsch", "DE"),
    PORTUGUESE("pt", "Português", "PT"),
    ITALIAN("it", "Italiano", "IT"),
    JAPANESE("ja", "日本語", "JA"),
    KOREAN("ko", "한국어", "KO"),
    MANDARIN("zh", "中文 (简体)", "ZH");

    companion object {
        fun fromLanguageTag(tag: String?): AppLanguage {
            val normalized = tag?.trim()?.lowercase()?.replace('_', '-') ?: return ENGLISH
            if (normalized.isEmpty()) return ENGLISH
            val primary = normalized.substringBefore('-')
            return entries.firstOrNull { it.code == primary } ?: ENGLISH
        }
    }
}

enum class AppThemeMode(val code: String) {
    DARK("dark"),
    LIGHT("light");

    fun toggled(): AppThemeMode = if (this == DARK) LIGHT else DARK

    companion object {
        fun fromCode(code: String?): AppThemeMode =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: DARK
    }
}

data class AppPreferences(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
)
