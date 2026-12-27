package io.github.andres04.ext4silicon.data.datasource

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream

/**
 * Builds a minimal Alpine Linux `.apkovl.tar.gz` overlay archive using standard USTAR TAR format.
 * Alpine's initramfs (`nlplug-findfs`) automatically discovers and unpacks this overlay at boot.
 */
internal object ApkovlBuilder {

    fun buildOverlayArchive(
        targetTarGz: File,
        guestAgentScript: String,
    ) {
        targetTarGz.parentFile?.mkdirs()
        GZIPOutputStream(BufferedOutputStream(FileOutputStream(targetTarGz))).use { gz ->
            writeRegularFile(gz, "etc/hostname", "ext4silicon\n", mode = 0b110_100_100) // 0644
            writeRegularFile(
                gz,
                "etc/network/interfaces",
                """
                auto lo
                iface lo inet loopback

                auto eth0
                iface eth0 inet dhcp
                """.trimIndent() + "\n",
                mode = 0b110_100_100, // 0644
            )
            writeRegularFile(
                gz,
                "etc/apk/repositories",
                """
                https://dl-cdn.alpinelinux.org/alpine/latest-stable/main
                https://dl-cdn.alpinelinux.org/alpine/latest-stable/community
                """.trimIndent() + "\n",
                mode = 0b110_100_100, // 0644
            )
            writeSymlink(gz, "etc/runlevels/sysinit/modloop", "/etc/init.d/modloop")
            writeSymlink(gz, "etc/runlevels/default/networking", "/etc/init.d/networking")
            writeSymlink(gz, "etc/runlevels/default/local", "/etc/init.d/local")
            writeRegularFile(
                gz,
                "etc/local.d/ext4silicon.start",
                guestAgentScript,
                mode = 0b111_101_101, // 0755
            )

            // End-of-archive marker: two 512-byte zero blocks
            gz.write(ByteArray(1024))
            gz.finish()
        }
    }

    private fun writeRegularFile(
        out: OutputStream,
        path: String,
        content: String,
        mode: Int,
    ) {
        val bytes = content.toByteArray(StandardCharsets.UTF_8)
        val header = createHeader(
            name = path,
            mode = mode,
            size = bytes.size.toLong(),
            typeFlag = '0'.code.toByte(),
            linkName = "",
        )
        out.write(header)
        out.write(bytes)
        val remainder = bytes.size % 512
        if (remainder != 0) {
            out.write(ByteArray(512 - remainder))
        }
    }

    private fun writeSymlink(
        out: OutputStream,
        path: String,
        target: String,
    ) {
        val header = createHeader(
            name = path,
            mode = 0b111_111_111, // 0777
            size = 0L,
            typeFlag = '2'.code.toByte(),
            linkName = target,
        )
        out.write(header)
    }

    private fun createHeader(
        name: String,
        mode: Int,
        size: Long,
        typeFlag: Byte,
        linkName: String,
    ): ByteArray {
        val header = ByteArray(512)
        putAscii(header, 0, 100, name)
        putOctal(header, 100, 8, mode.toLong())
        putOctal(header, 108, 8, 0L) // uid = root
        putOctal(header, 116, 8, 0L) // gid = root
        putOctal(header, 124, 12, size)
        putOctal(header, 136, 12, System.currentTimeMillis() / 1000L)
        // Checksum field filled with spaces before computing checksum
        for (i in 148 until 156) header[i] = ' '.code.toByte()
        header[156] = typeFlag
        if (linkName.isNotEmpty()) {
            putAscii(header, 157, 100, linkName)
        }
        putAscii(header, 257, 6, "ustar")
        header[262] = 0
        header[263] = '0'.code.toByte()
        header[264] = '0'.code.toByte()
        putAscii(header, 265, 32, "root")
        putAscii(header, 297, 32, "root")

        var checksum = 0L
        for (b in header) {
            checksum += (b.toInt() and 0xFF)
        }
        putOctal(header, 148, 7, checksum)
        header[155] = ' '.code.toByte()
        return header
    }

    private fun putAscii(dest: ByteArray, offset: Int, maxLen: Int, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        val count = minOf(bytes.size, maxLen - 1)
        System.arraycopy(bytes, 0, dest, offset, count)
    }

    private fun putOctal(dest: ByteArray, offset: Int, length: Int, value: Long) {
        val octal = value.toString(8).padStart(length - 1, '0')
        val bytes = octal.toByteArray(StandardCharsets.US_ASCII)
        val start = offset + (length - 1 - bytes.size).coerceAtLeast(0)
        val count = minOf(bytes.size, length - 1)
        System.arraycopy(bytes, bytes.size - count, dest, start, count)
        dest[offset + length - 1] = 0
    }
}
