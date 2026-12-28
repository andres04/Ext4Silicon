package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.currentEpochMillis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NativeApkovlBuilderTest {

    @Test
    fun generatesValidGzippedTarReadableByBsdtar() {
        val tempDir = "/tmp/ext4silicon-apkovl-test-${currentEpochMillis()}"
        NativeFs.mkdirs(tempDir)
        try {
            val archive = "$tempDir/ext4silicon.apkovl.tar.gz"
            NativeApkovlBuilder.buildOverlayArchive(
                targetTarGzPath = archive,
                guestAgentScript = "#!/bin/sh\necho ok\n",
            )
            assertTrue(NativeFs.exists(archive) && NativeFs.fileSize(archive) > 0L)

            val res = NativeProcess.run("/usr/bin/bsdtar", listOf("-tzf", archive), timeoutSeconds = 10)
            assertEquals(0, res.exitCode)
            val entries = res.stdout.lines().map { it.trim() }.filter { it.isNotEmpty() }
            assertTrue("etc/hostname" in entries)
            assertTrue("etc/network/interfaces" in entries)
            assertTrue("etc/apk/repositories" in entries)
            assertTrue("etc/runlevels/sysinit/modloop" in entries)
            assertTrue("etc/runlevels/default/networking" in entries)
            assertTrue("etc/runlevels/default/local" in entries)
            assertTrue("etc/local.d/ext4silicon.start" in entries)
        } finally {
            NativeFs.remove(tempDir)
        }
    }
}
