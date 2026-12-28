@file:OptIn(ExperimentalForeignApi::class)

package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.AppLanguage
import io.github.andres04.ext4silicon.domain.model.AppPreferences
import io.github.andres04.ext4silicon.domain.model.AppThemeMode
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSLocale
import platform.Foundation.NSLock
import platform.Foundation.currentLocale
import platform.Foundation.fileHandleForWritingAtPath
import platform.Foundation.localeIdentifier
import platform.Foundation.preferredLanguages

class NativePreferencesStore(
    private val settingsPath: String = "${NativeFs.homeDir}/.ext4silicon/settings.properties",
    private val systemLanguageTagProvider: () -> String = {
        (NSLocale.preferredLanguages.firstOrNull() as? String)
            ?: NSLocale.currentLocale.localeIdentifier
    },
) : PreferencesStore {
    private val lock = NSLock()

    override fun load(): AppPreferences {
        lock.lock()
        return try {
            val props = NativeFs.readProperties(settingsPath)
            val savedLang = props["language"]
            val language = if (!savedLang.isNullOrBlank()) {
                AppLanguage.fromLanguageTag(savedLang)
            } else {
                AppLanguage.fromLanguageTag(systemLanguageTagProvider())
            }
            val theme = AppThemeMode.fromCode(props["theme"])
            AppPreferences(language = language, themeMode = theme)
        } finally {
            lock.unlock()
        }
    }

    override fun saveLanguage(language: AppLanguage) {
        lock.lock()
        try {
            val props = NativeFs.readProperties(settingsPath)
            props["language"] = language.code
            NativeFs.writeProperties(settingsPath, props, "Ext4Silicon non-sensitive user preferences")
        } finally {
            lock.unlock()
        }
    }

    override fun saveThemeMode(themeMode: AppThemeMode) {
        lock.lock()
        try {
            val props = NativeFs.readProperties(settingsPath)
            props["theme"] = themeMode.code
            NativeFs.writeProperties(settingsPath, props, "Ext4Silicon non-sensitive user preferences")
        } finally {
            lock.unlock()
        }
    }
}

class NativeActivityLogStore : ActivityLogStore {
    private val lock = NSLock()
    private val filePath: String

    init {
        val dir = "${NativeFs.homeDir}/.ext4silicon/logs"
        NativeFs.mkdirs(dir)
        val fmt = NSDateFormatter()
        fmt.dateFormat = "yyyyMMdd-HHmmss"
        filePath = "$dir/ext4silicon-${fmt.stringFromDate(NSDate())}.log"
    }

    override fun logFilePath(): String = filePath

    override fun append(timestamp: String, level: String, message: String) {
        lock.lock()
        try {
            val line = "[$timestamp] [$level] $message\n".encodeToByteArray().toNSData()
            if (!NativeFs.exists(filePath)) {
                NSFileManager.defaultManager.createFileAtPath(filePath, contents = line, attributes = null)
            } else {
                val handle = NSFileHandle.fileHandleForWritingAtPath(filePath)
                if (handle != null) {
                    handle.seekToEndReturningOffset(null, error = null)
                    handle.writeData(line, error = null)
                    handle.closeAndReturnError(null)
                }
            }
        } finally {
            lock.unlock()
        }
    }
}
