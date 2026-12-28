package io.github.andres04.ext4silicon.data.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AlpineReleaseParserTest {

    // Exact format served by https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/aarch64/latest-releases.yaml
    private val realAarch64Manifest = """
        ---
        -
          title: "Raspberry Pi"
          desc: |
            First generation Pis including Zero/W (armhf).
            Pi 3 to Pi 5 generations (aarch64).
          branch: v3.25
          arch: aarch64
          version: 3.25.1
          flavor: alpine-rpi
          file: alpine-rpi-3.25.1-aarch64.tar.gz
          iso: alpine-rpi-3.25.1-aarch64.tar.gz
          date: 2026-12-15
          size: 88518422
          sha256: cadf5b1ceae665537c3daac0b3e822af6849387c351d6fb6167e28719978ba32
        -
          title: "Standard"
          desc: |
            Alpine as it was intended.
            Network connection is required.
          branch: v3.25
          arch: aarch64
          version: 3.25.1
          flavor: alpine-standard
          file: alpine-standard-3.25.1-aarch64.iso
          iso: alpine-standard-3.25.1-aarch64.iso
          date: 2026-12-15
          size: 432574464
          sha256: 81f50cab6bf7737a24e5fcac660d70fac1109f713d00856997177f8d3e37cd45
        -
          title: "Virtual"
          desc: |
            Similar to standard. Slimmed down kernel.
            Optimized for virtual systems.
          branch: v3.25
          arch: aarch64
          version: 3.25.1
          flavor: alpine-virt
          file: alpine-virt-3.25.1-aarch64.iso
          iso: alpine-virt-3.25.1-aarch64.iso
          date: 2026-12-15
          size: 106985472
          sha256: cf1d3e11b10a910f56c09f5c72209f895ad568cc1bf05518958c3d1675bd4ebd
    """.trimIndent()

    @Test
    fun selectsAlpineVirtAarch64FromRealManifest() {
        val result = AlpineReleaseParser.parseReleaseManifest(
            yaml = realAarch64Manifest,
            baseDirectoryUrl = "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/aarch64",
        )

        assertTrue(result.isSuccess)
        val release = result.getOrThrow()
        assertEquals("alpine-virt", release.flavor)
        assertEquals("aarch64", release.arch)
        assertEquals("3.25.1", release.version)
        assertEquals("alpine-virt-3.25.1-aarch64.iso", release.fileName)
        assertEquals(106985472L, release.sizeBytes)
        assertEquals(
            "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/aarch64/alpine-virt-3.25.1-aarch64.iso",
            release.downloadUrl,
        )
    }

    @Test
    fun emptyManifestReturnsFailure() {
        val result = AlpineReleaseParser.parseReleaseManifest(
            yaml = "",
            baseDirectoryUrl = "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/aarch64/",
        )
        assertTrue(result.isFailure)
    }
}
