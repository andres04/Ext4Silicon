package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.currentEpochMillis

internal object NativeApkovlBuilder {

    fun buildOverlayArchive(targetTarGzPath: String, guestAgentScript: String) {
        val parent = targetTarGzPath.substringBeforeLast("/", "")
        if (parent.isNotEmpty()) NativeFs.mkdirs(parent)

        val chunks = mutableListOf<ByteArray>()
        appendRegularFile(chunks, "etc/hostname", "Ext4Silicon\n", 0b110_100_100)
        appendRegularFile(
            chunks,
            "etc/network/interfaces",
            "auto lo\niface lo inet loopback\n\nauto eth0\niface eth0 inet dhcp\n",
            0b110_100_100,
        )
        appendRegularFile(
            chunks,
            "etc/apk/repositories",
            "https://dl-cdn.alpinelinux.org/alpine/latest-stable/main\nhttps://dl-cdn.alpinelinux.org/alpine/latest-stable/community\n",
            0b110_100_100,
        )
        appendSymlink(chunks, "etc/runlevels/sysinit/modloop", "/etc/init.d/modloop")
        appendSymlink(chunks, "etc/runlevels/default/networking", "/etc/init.d/networking")
        appendSymlink(chunks, "etc/runlevels/default/local", "/etc/init.d/local")
        appendRegularFile(chunks, "etc/local.d/ext4silicon.start", guestAgentScript, 0b111_101_101)
        chunks.add(ByteArray(1024))

        val totalLen = chunks.sumOf { it.size }
        val tarBytes = ByteArray(totalLen)
        var offset = 0
        for (c in chunks) {
            c.copyInto(tarBytes, offset)
            offset += c.size
        }

        val rawTarPath = "$targetTarGzPath.raw.tar"
        NativeFs.writeBytes(rawTarPath, tarBytes)
        try {
            val res = NativeProcess.run("/usr/bin/gzip", listOf("-c", rawTarPath), timeoutSeconds = 10)
            if (res.exitCode != 0) {
                throw IllegalStateException("gzip failed building apkovl: ${res.stderr.trim()}")
            }
            NativeFs.writeBytes(targetTarGzPath, res.stdoutBytes)
        } finally {
            NativeFs.remove(rawTarPath)
        }
    }

    private fun appendRegularFile(chunks: MutableList<ByteArray>, path: String, content: String, mode: Int) {
        val bytes = content.encodeToByteArray()
        chunks.add(createHeader(path, mode, bytes.size.toLong(), '0'.code.toByte(), ""))
        chunks.add(bytes)
        val rem = bytes.size % 512
        if (rem != 0) chunks.add(ByteArray(512 - rem))
    }

    private fun appendSymlink(chunks: MutableList<ByteArray>, path: String, target: String) {
        chunks.add(createHeader(path, 0b111_111_111, 0L, '2'.code.toByte(), target))
    }

    private fun createHeader(name: String, mode: Int, size: Long, typeFlag: Byte, linkName: String): ByteArray {
        val h = ByteArray(512)
        putAscii(h, 0, 100, name)
        putOctal(h, 100, 8, mode.toLong())
        putOctal(h, 108, 8, 0L)
        putOctal(h, 116, 8, 0L)
        putOctal(h, 124, 12, size)
        putOctal(h, 136, 12, currentEpochMillis() / 1000L)
        for (i in 148 until 156) h[i] = ' '.code.toByte()
        h[156] = typeFlag
        if (linkName.isNotEmpty()) putAscii(h, 157, 100, linkName)
        putAscii(h, 257, 6, "ustar")
        h[262] = 0
        h[263] = '0'.code.toByte()
        h[264] = '0'.code.toByte()
        putAscii(h, 265, 32, "root")
        putAscii(h, 297, 32, "root")
        var checksum = 0L
        for (b in h) checksum += (b.toInt() and 0xFF)
        putOctal(h, 148, 7, checksum)
        h[155] = ' '.code.toByte()
        return h
    }

    private fun putAscii(dest: ByteArray, offset: Int, maxLen: Int, text: String) {
        val bytes = text.encodeToByteArray()
        val count = minOf(bytes.size, maxLen - 1)
        bytes.copyInto(dest, offset, 0, count)
    }

    private fun putOctal(dest: ByteArray, offset: Int, length: Int, value: Long) {
        val octal = value.toString(8).padStart(length - 1, '0').encodeToByteArray()
        val count = minOf(octal.size, length - 1)
        val start = offset + (length - 1 - count).coerceAtLeast(0)
        octal.copyInto(dest, start, octal.size - count, octal.size)
        dest[offset + length - 1] = 0
    }
}
