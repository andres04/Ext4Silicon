package io.github.andres04.ext4silicon.data.datasource.mount

import io.github.andres04.ext4silicon.data.datasource.NativeFs
import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager

/**
 * Loads the external POSIX shell script `alpine-guest-agent.sh` from the macOS app bundle
 * (`Contents/Resources/alpine-guest-agent.sh`), with a workspace fallback for unit tests.
 */
internal object AlpineGuestScriptLoader {

    private const val SCRIPT_RESOURCE_NAME = "alpine-guest-agent"
    private const val SCRIPT_RESOURCE_EXT = "sh"
    private const val PKG_CACHE_PLACEHOLDER = "@@PKG_CACHE_VERSION@@"

    fun load(pkgCacheVersion: String = MountEngineConstants.PKG_CACHE_VERSION): String {
        val path = resolveScriptPath()
            ?: error("Bundled guest script '$SCRIPT_RESOURCE_NAME.$SCRIPT_RESOURCE_EXT' not found in app Resources.")
        val raw = NativeFs.readText(path)
            ?: error("Failed to read guest script at $path")
        return raw.replace(PKG_CACHE_PLACEHOLDER, pkgCacheVersion)
    }

    fun resolveScriptPath(): String? {
        val bundled = NSBundle.mainBundle.pathForResource(SCRIPT_RESOURCE_NAME, ofType = SCRIPT_RESOURCE_EXT)
        if (!bundled.isNullOrBlank() && NativeFs.exists(bundled)) return bundled

        val cwd = NSFileManager.defaultManager.currentDirectoryPath
        val devCandidates = listOf(
            "$cwd/macosApp/Resources/guest/$SCRIPT_RESOURCE_NAME.$SCRIPT_RESOURCE_EXT",
            "$cwd/../macosApp/Resources/guest/$SCRIPT_RESOURCE_NAME.$SCRIPT_RESOURCE_EXT",
        )
        return devCandidates.firstOrNull { NativeFs.exists(it) }
    }
}
