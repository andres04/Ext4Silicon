package io.github.andres04.ext4silicon.data.datasource.mount

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AlpineGuestScriptLoaderTest {

    @Test
    fun loadsExternalAlpineGuestScriptAndSubstitutesCacheVersion() {
        val path = AlpineGuestScriptLoader.resolveScriptPath()
        assertNotNull(path, "alpine-guest-agent.sh should be resolvable from workspace resources")

        val script = AlpineGuestScriptLoader.load(pkgCacheVersion = "v99")
        assertTrue(script.startsWith("#!/bin/sh\n"), "Script must start with POSIX sh shebang")
        assertTrue(script.contains("PKG_CACHE_VERSION=\"v99\""), "Cache version placeholder must be substituted")
        assertFalse(script.contains("@@PKG_CACHE_VERSION@@"), "No unsubstituted placeholders may remain")
        assertTrue(script.contains("handle_mount()"), "Must contain multi-slot hot-plug mount handler")
        assertTrue(script.contains("cleanup_slot()"), "Must contain per-slot cleanup handler")
        assertTrue(script.contains("STATE:VM_READY"), "Must emit VM_READY handshake")
    }
}
