@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package io.github.andres04.ext4silicon.data.datasource

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import platform.posix.AF_UNIX
import platform.posix.SIGKILL
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_RCVTIMEO
import platform.posix.SO_SNDTIMEO
import platform.posix.close
import platform.posix.connect
import platform.posix.kill
import platform.posix.setsockopt
import platform.posix.sockaddr
import platform.posix.socket
import platform.posix.timeval
import platform.Foundation.NSData
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSNumber
import platform.Foundation.NSPipe
import platform.Foundation.NSString
import platform.Foundation.NSTask
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.fileHandleWithNullDevice
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_group_create
import platform.darwin.dispatch_group_enter
import platform.darwin.dispatch_group_leave
import platform.darwin.dispatch_group_wait
import platform.darwin.dispatch_time
import platform.darwin.DISPATCH_TIME_NOW
import platform.posix.memcpy
import platform.posix.usleep
import kotlin.time.Duration.Companion.milliseconds

internal data class NativeCommandResult(
    val exitCode: Int,
    val stdoutBytes: ByteArray,
    val stderrBytes: ByteArray,
) {
    val stdout: String get() = stdoutBytes.decodeToString()
    val stderr: String get() = stderrBytes.decodeToString()
    val combinedOutput: String
        get() = listOf(stdout.trim(), stderr.trim()).filter { it.isNotEmpty() }.joinToString("\n")
}

internal object NativeFs {
    val homeDir: String get() = NSHomeDirectory()

    fun exists(path: String): Boolean = NSFileManager.defaultManager.fileExistsAtPath(path)

    fun isExecutable(path: String): Boolean = NSFileManager.defaultManager.isExecutableFileAtPath(path)

    fun fileSize(path: String): Long {
        val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(path, error = null) ?: return 0L
        return (attrs[NSFileSize] as? NSNumber)?.longLongValue ?: 0L
    }

    fun mkdirs(path: String) {
        NSFileManager.defaultManager.createDirectoryAtPath(
            path = path,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
    }

    fun remove(path: String) {
        NSFileManager.defaultManager.removeItemAtPath(path, error = null)
    }

    fun move(from: String, to: String): Boolean {
        remove(to)
        return NSFileManager.defaultManager.moveItemAtPath(from, toPath = to, error = null)
    }

    fun listNames(dir: String): List<String> {
        val raw = NSFileManager.defaultManager.contentsOfDirectoryAtPath(dir, error = null) ?: return emptyList()
        return raw.mapNotNull { it as? String }
    }

    fun readText(path: String): String? =
        NSString.stringWithContentsOfFile(path, encoding = NSUTF8StringEncoding, error = null)

    fun writeText(path: String, text: String): Boolean {
        val parent = path.substringBeforeLast("/", "")
        if (parent.isNotEmpty()) mkdirs(parent)
        val ns = NSString.create(string = text)
        return ns.writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
    }

    fun writeBytes(path: String, bytes: ByteArray): Boolean {
        val parent = path.substringBeforeLast("/", "")
        if (parent.isNotEmpty()) mkdirs(parent)
        return bytes.toNSData().writeToFile(path, atomically = true)
    }

    fun readBytes(path: String): ByteArray? =
        NSData.dataWithContentsOfFile(path)?.toByteArray()

    fun readProperties(path: String): MutableMap<String, String> {
        val text = readText(path) ?: return mutableMapOf()
        val map = mutableMapOf<String, String>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")) continue
            val eq = line.indexOf('=')
            if (eq > 0) {
                val key = line.substring(0, eq).trim()
                val value = line.substring(eq + 1).trim()
                map[key] = value
            }
        }
        return map
    }

    fun writeProperties(path: String, props: Map<String, String>, header: String) {
        val lines = buildList {
            add("#$header")
            props.entries.sortedBy { it.key }.forEach { (k, v) -> add("$k=$v") }
        }
        writeText(path, lines.joinToString("\n") + "\n")
    }
}

internal fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData()
    return usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
    }
}

internal fun NSData.toByteArray(): ByteArray {
    val len = length.toInt()
    if (len <= 0) return ByteArray(0)
    val result = ByteArray(len)
    val src = bytes ?: return ByteArray(0)
    result.usePinned { pinned ->
        memcpy(pinned.addressOf(0), src, length)
    }
    return result
}

internal object NativeProcess {
    fun run(
        executable: String,
        arguments: List<String>,
        stdinBytes: ByteArray? = null,
        timeoutSeconds: Long = 30L,
    ): NativeCommandResult {
        val task = NSTask()
        task.executableURL = NSURL.fileURLWithPath(executable)
        task.arguments = arguments

        val outPipe = NSPipe()
        val errPipe = NSPipe()
        task.standardOutput = outPipe
        task.standardError = errPipe

        val inPipe = if (stdinBytes != null) {
            NSPipe().also { task.standardInput = it }
        } else {
            task.standardInput = NSFileHandle.fileHandleWithNullDevice()
            null
        }

        val launched = runCatching {
            task.launchAndReturnError(null)
        }.getOrDefault(false)
        if (!launched) {
            return NativeCommandResult(-1, ByteArray(0), "Failed to launch $executable".encodeToByteArray())
        }

        if (inPipe != null && stdinBytes != null) {
            inPipe.fileHandleForWriting.writeData(stdinBytes.toNSData(), error = null)
            inPipe.fileHandleForWriting.closeAndReturnError(null)
        }

        var outData: ByteArray = ByteArray(0)
        var errData: ByteArray = ByteArray(0)
        val group = dispatch_group_create()
        val queue = dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)

        dispatch_group_enter(group)
        dispatch_async(queue) {
            outData = outPipe.fileHandleForReading.readDataToEndOfFileAndReturnError(null)?.toByteArray() ?: ByteArray(0)
            dispatch_group_leave(group)
        }
        dispatch_group_enter(group)
        dispatch_async(queue) {
            errData = errPipe.fileHandleForReading.readDataToEndOfFileAndReturnError(null)?.toByteArray() ?: ByteArray(0)
            dispatch_group_leave(group)
        }

        val maxPolls = (timeoutSeconds * 20L).coerceAtLeast(1L)
        var polls = 0L
        while (task.running && polls < maxPolls) {
            usleep(50_000u)
            polls++
        }
        val timedOut = task.running
        if (timedOut) {
            task.terminate()
            usleep(200_000u)
        }

        dispatch_group_wait(group, dispatch_time(DISPATCH_TIME_NOW, 2_000_000_000L))
        return NativeCommandResult(
            exitCode = if (timedOut) -2 else task.terminationStatus,
            stdoutBytes = outData,
            stderrBytes = if (timedOut) "Timed out running $executable".encodeToByteArray() else errData,
        )
    }

    /**
     * Coroutine-friendly process runner that terminates the child process immediately on
     * coroutine cancellation (never blocks `Mutex` or hangs after the user clicks Cancel).
     */
    suspend fun runCancellable(
        executable: String,
        arguments: List<String>,
        stdinBytes: ByteArray? = null,
        timeoutSeconds: Long = 15L,
    ): NativeCommandResult {
        val task = NSTask()
        task.executableURL = NSURL.fileURLWithPath(executable)
        task.arguments = arguments

        val outPipe = NSPipe()
        val errPipe = NSPipe()
        task.standardOutput = outPipe
        task.standardError = errPipe

        val inPipe = if (stdinBytes != null) {
            NSPipe().also { task.standardInput = it }
        } else {
            task.standardInput = NSFileHandle.fileHandleWithNullDevice()
            null
        }

        val launched = runCatching {
            task.launchAndReturnError(null)
        }.getOrDefault(false)
        if (!launched) {
            return NativeCommandResult(-1, ByteArray(0), "Failed to launch $executable".encodeToByteArray())
        }

        if (inPipe != null && stdinBytes != null) {
            inPipe.fileHandleForWriting.writeData(stdinBytes.toNSData(), error = null)
            inPipe.fileHandleForWriting.closeAndReturnError(null)
        }

        var outData: ByteArray = ByteArray(0)
        var errData: ByteArray = ByteArray(0)
        val group = dispatch_group_create()
        val queue = dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)

        dispatch_group_enter(group)
        dispatch_async(queue) {
            outData = outPipe.fileHandleForReading.readDataToEndOfFileAndReturnError(null)?.toByteArray() ?: ByteArray(0)
            dispatch_group_leave(group)
        }
        dispatch_group_enter(group)
        dispatch_async(queue) {
            errData = errPipe.fileHandleForReading.readDataToEndOfFileAndReturnError(null)?.toByteArray() ?: ByteArray(0)
            dispatch_group_leave(group)
        }

        var timedOut = false
        try {
            val maxPolls = (timeoutSeconds * 20L).coerceAtLeast(1L)
            var polls = 0L
            while (task.running && polls < maxPolls) {
                delay(50.milliseconds)
                polls++
            }
            timedOut = task.running
        } catch (e: CancellationException) {
            if (task.running) {
                task.terminate()
                val pid = task.processIdentifier
                if (pid > 1) kill(pid, SIGKILL)
            }
            throw e
        }

        if (timedOut && task.running) {
            task.terminate()
            delay(150.milliseconds)
            if (task.running) {
                val pid = task.processIdentifier
                if (pid > 1) kill(pid, SIGKILL)
            }
        }

        dispatch_group_wait(group, dispatch_time(DISPATCH_TIME_NOW, 1_000_000_000L))
        return NativeCommandResult(
            exitCode = if (timedOut) -2 else task.terminationStatus,
            stdoutBytes = outData,
            stderrBytes = if (timedOut) "Timed out running $executable".encodeToByteArray() else errData,
        )
    }

    fun redactSecrets(text: String, secrets: List<String>): String {
        var result = text
        for (s in secrets) {
            if (s.length >= 2) result = result.replace(s, "***")
        }
        return result
    }

    fun escapeAppleScript(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    /**
     * Connects to a macOS Unix domain socket using the standard BSD `sockaddr_un` layout
     * (byte 0: sun_len = 106, byte 1: sun_family = AF_UNIX, bytes 2..105: NUL-terminated path).
     */
    fun connectUnixDomainSocket(path: String, timeoutSec: Long = 0L): Int {
        val fd = socket(AF_UNIX, SOCK_STREAM, 0)
        if (fd < 0) return -1
        if (timeoutSec > 0L) {
            memScoped {
                val tv = alloc<timeval>()
                tv.tv_sec = timeoutSec
                tv.tv_usec = 0
                setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, tv.ptr, sizeOf<timeval>().convert())
                setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, tv.ptr, sizeOf<timeval>().convert())
            }
        }
        val pathBytes = path.encodeToByteArray()
        if (pathBytes.size >= 104) {
            close(fd)
            return -1
        }
        val addrBytes = ByteArray(106)
        addrBytes[0] = 106.toByte()
        addrBytes[1] = AF_UNIX.toByte()
        pathBytes.copyInto(addrBytes, destinationOffset = 2)
        val rc = addrBytes.usePinned { pinned ->
            connect(fd, pinned.addressOf(0).reinterpret<sockaddr>(), 106u)
        }
        if (rc != 0) {
            close(fd)
            return -1
        }
        return fd
    }
}
