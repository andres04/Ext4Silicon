package io.github.andres04.ext4silicon.data.datasource

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ApkovlBuilderTest {

    @Test
    fun generatesValidGzippedTarReadableByBsdtar() {
        val tempDir = Files.createTempDirectory("apkovl-test-").toFile()
        try {
            val archive = File(tempDir, "ext4silicon.apkovl.tar.gz")
            ApkovlBuilder.buildOverlayArchive(
                targetTarGz = archive,
                guestAgentScript = "#!/bin/sh\necho ok\n",
            )
            assertTrue(archive.exists() && archive.length() > 0L)

            val proc = ProcessBuilder("/usr/bin/bsdtar", "-tzf", archive.absolutePath)
                .redirectErrorStream(true)
                .start()
            val entries = proc.inputStream.bufferedReader().readLines()
            assertEquals(0, proc.waitFor())
            assertTrue("etc/hostname" in entries)
            assertTrue("etc/network/interfaces" in entries)
            assertTrue("etc/apk/repositories" in entries)
            assertTrue("etc/runlevels/sysinit/modloop" in entries)
            assertTrue("etc/runlevels/default/networking" in entries)
            assertTrue("etc/runlevels/default/local" in entries)
            assertTrue("etc/local.d/ext4silicon.start" in entries)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
