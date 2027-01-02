@file:OptIn(ExperimentalForeignApi::class)

package io.github.andres04.ext4silicon.data.datasource.mount

import io.github.andres04.ext4silicon.currentEpochMillis
import io.github.andres04.ext4silicon.data.datasource.NativeFs
import io.github.andres04.ext4silicon.data.datasource.NativeProcess
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import platform.posix.POLLIN
import platform.posix.close
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.read
import platform.posix.write
import kotlin.time.Duration.Companion.milliseconds

/**
 * Low-level Unix domain socket I/O for QEMU's `virtio-serial` control channel (`ctrl.sock`).
 */
internal object VirtioControlChannel {

    class LineBuffer {
        private var buf = ByteArray(0)

        fun append(bytes: ByteArray, length: Int) {
            val next = ByteArray(buf.size + length)
            buf.copyInto(next, 0)
            bytes.copyInto(next, buf.size, 0, length)
            buf = next
        }

        fun extractLine(): String? {
            val idx = buf.indexOf('\n'.code.toByte())
            if (idx < 0) return null
            val line = buf.copyOfRange(0, idx).decodeToString()
            buf = if (idx + 1 < buf.size) buf.copyOfRange(idx + 1, buf.size) else ByteArray(0)
            return line
        }
    }

    suspend fun connect(
        sockPath: String,
        timeoutSeconds: Int,
        isVmAlive: () -> Boolean,
    ): Int {
        val deadline = currentEpochMillis() + timeoutSeconds * 1000L
        while (currentEpochMillis() < deadline) {
            currentCoroutineContext().ensureActive()
            if (!isVmAlive()) return -1
            if (NativeFs.exists(sockPath)) {
                val fd = connectOnce(sockPath)
                if (fd >= 0) return fd
            }
            delay(200.milliseconds)
        }
        return -1
    }

    fun connectOnce(sockPath: String): Int =
        NativeProcess.connectUnixDomainSocket(sockPath)

    fun writeLine(fd: Int, text: String): Boolean {
        val bytes = (text + "\n").encodeToByteArray()
        return try {
            bytes.usePinned { pinned ->
                var sent = 0
                while (sent < bytes.size) {
                    val n = write(fd, pinned.addressOf(sent), (bytes.size - sent).convert()).toInt()
                    if (n <= 0) return false
                    sent += n
                }
                true
            }
        } finally {
            bytes.fill(0)
        }
    }

    fun readLine(fd: Int, buffer: LineBuffer, timeoutMs: Int): String? {
        buffer.extractLine()?.let { return it }
        val ready = memScoped {
            val pfd = alloc<pollfd>()
            pfd.fd = fd
            pfd.events = POLLIN.convert()
            pfd.revents = 0
            poll(pfd.ptr, 1u, timeoutMs) > 0 && (pfd.revents.toInt() and POLLIN) != 0
        }
        if (!ready) return null
        val tmp = ByteArray(1024)
        val n = tmp.usePinned { pinned -> read(fd, pinned.addressOf(0), tmp.size.convert()).toInt() }
        if (n > 0) {
            buffer.append(tmp, n)
            return buffer.extractLine()
        }
        return null
    }

    fun ping(fd: Int, timeoutMs: Long, isVmAlive: () -> Boolean): Boolean {
        val buf = LineBuffer()
        val deadline = currentEpochMillis() + timeoutMs
        var lastPing = 0L
        while (currentEpochMillis() < deadline && isVmAlive()) {
            val now = currentEpochMillis()
            if (now - lastPing >= 300L) {
                if (!writeLine(fd, "PING")) return false
                lastPing = now
            }
            val line = readLine(fd, buf, timeoutMs = 100)
            if (line != null && line.trim() == "PONG") return true
        }
        return false
    }

    fun closeFd(fd: Int) {
        if (fd >= 0) close(fd)
    }
}
