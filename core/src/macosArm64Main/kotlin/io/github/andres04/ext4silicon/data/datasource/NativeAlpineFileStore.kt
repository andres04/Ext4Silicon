@file:OptIn(ExperimentalForeignApi::class)

package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.model.AlpineRelease
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import platform.CoreCrypto.CC_SHA256_CTX
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreCrypto.CC_SHA256_Final
import platform.CoreCrypto.CC_SHA256_Init
import platform.CoreCrypto.CC_SHA256_Update
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.fileHandleForWritingAtPath

class NativeAlpineFileStore(
    private val storageDir: String = "${NativeFs.homeDir}/.ext4silicon/alpine",
) : AlpineFileStore {

    private val metadataPath: String get() = "$storageDir/alpine-metadata.properties"

    override fun storageDirectoryPath(): String = storageDir

    override suspend fun getLocalStatus(): AlpineDownloadStatus = withContext(Dispatchers.IO) {
        if (!NativeFs.exists(storageDir)) return@withContext AlpineDownloadStatus.NotDownloaded

        if (NativeFs.exists(metadataPath)) {
            val props = NativeFs.readProperties(metadataPath)
            val fileName = props["fileName"].orEmpty()
            val flavor = props["flavor"].orEmpty()
            val version = props["version"]?.takeIf { it.isNotBlank() }
            val expectedSize = props["sizeBytes"]?.toLongOrNull() ?: 0L
            val sha256Verified = props["sha256Verified"]?.toBooleanStrictOrNull() ?: false
            val isoPath = "$storageDir/$fileName"
            val actualSize = NativeFs.fileSize(isoPath)

            if (flavor == AlpineRelease.TARGET_FLAVOR &&
                fileName.isNotBlank() &&
                NativeFs.exists(isoPath) &&
                actualSize > 0L &&
                (expectedSize == 0L || actualSize == expectedSize)
            ) {
                return@withContext AlpineDownloadStatus.Ready(
                    fileName = fileName,
                    localPath = isoPath,
                    sizeBytes = actualSize,
                    flavor = flavor,
                    version = version,
                    sha256Verified = sha256Verified,
                    fromCache = true,
                )
            }
        }

        val match = NativeFs.listNames(storageDir).firstOrNull { name ->
            name.startsWith("${AlpineRelease.TARGET_FLAVOR}-") &&
                name.endsWith("-${AlpineRelease.TARGET_ARCH}.iso") &&
                NativeFs.fileSize("$storageDir/$name") > 0L
        } ?: return@withContext AlpineDownloadStatus.NotDownloaded

        val fullPath = "$storageDir/$match"
        val version = match
            .removePrefix("${AlpineRelease.TARGET_FLAVOR}-")
            .removeSuffix("-${AlpineRelease.TARGET_ARCH}.iso")
            .takeIf { it.isNotBlank() }

        AlpineDownloadStatus.Ready(
            fileName = match,
            localPath = fullPath,
            sizeBytes = NativeFs.fileSize(fullPath),
            flavor = AlpineRelease.TARGET_FLAVOR,
            version = version,
            sha256Verified = false,
            fromCache = true,
        )
    }

    override suspend fun saveWithVerification(
        release: AlpineRelease,
        writer: suspend (onChunk: suspend (ByteArray, Int, Long) -> Unit) -> Unit,
        onProgress: suspend (bytesDownloaded: Long, totalBytes: Long) -> Unit,
        onVerifying: suspend () -> Unit,
    ): AlpineDownloadStatus.Ready = withContext(Dispatchers.IO) {
        NativeFs.mkdirs(storageDir)
        val targetPath = "$storageDir/${release.fileName}"
        val partPath = "$storageDir/${release.fileName}.part"
        NativeFs.remove(partPath)
        NSFileManager.defaultManager.createFileAtPath(partPath, contents = null, attributes = null)

        val handle = NSFileHandle.fileHandleForWritingAtPath(partPath)
            ?: throw IllegalStateException("Cannot open $partPath for writing")

        var totalWritten = 0L
        var lastReported = 0L
        var shaHex = ""

        try {
            memScoped {
                val shaCtx = alloc<CC_SHA256_CTX>()
                CC_SHA256_Init(shaCtx.ptr)

                writer { buffer, length, totalBytes ->
                    currentCoroutineContext().ensureActive()
                    if (length > 0) {
                        val slice = if (length == buffer.size) buffer else buffer.copyOf(length)
                        handle.writeData(slice.toNSData(), error = null)
                        slice.usePinned { pinned ->
                            CC_SHA256_Update(shaCtx.ptr, pinned.addressOf(0), length.toUInt())
                        }
                        totalWritten += length
                        val reportedTotal = if (totalBytes > 0L) totalBytes else release.sizeBytes
                        if (totalWritten - lastReported >= 262_144L || totalWritten == reportedTotal) {
                            lastReported = totalWritten
                            onProgress(totalWritten, reportedTotal)
                        }
                    }
                }

                handle.closeAndReturnError(null)
                onVerifying()

                val digest = UByteArray(CC_SHA256_DIGEST_LENGTH)
                digest.usePinned { pinned ->
                    CC_SHA256_Final(pinned.addressOf(0).reinterpret(), shaCtx.ptr)
                }
                shaHex = digest.joinToString("") { byte ->
                    byte.toInt().toString(16).padStart(2, '0')
                }
            }
        } catch (e: CancellationException) {
            runCatching { handle.closeAndReturnError(null) }
            NativeFs.remove(partPath)
            throw e
        } catch (e: Exception) {
            runCatching { handle.closeAndReturnError(null) }
            NativeFs.remove(partPath)
            throw e
        }

        val shaVerified = if (release.sha256.isNotBlank()) {
            if (!shaHex.equals(release.sha256, ignoreCase = true)) {
                NativeFs.remove(partPath)
                throw IllegalStateException("SHA-256 mismatch for ${release.fileName}")
            }
            true
        } else {
            false
        }

        if (!NativeFs.move(partPath, targetPath)) {
            NativeFs.remove(partPath)
            throw IllegalStateException("Failed to move downloaded ISO to $targetPath")
        }

        NativeFs.listNames(storageDir)
            .filter { it.endsWith(".iso") && it != release.fileName }
            .forEach { NativeFs.remove("$storageDir/$it") }

        NativeFs.writeProperties(
            path = metadataPath,
            props = mapOf(
                "fileName" to release.fileName,
                "flavor" to release.flavor,
                "arch" to release.arch,
                "version" to release.version,
                "sizeBytes" to totalWritten.toString(),
                "sha256Verified" to shaVerified.toString(),
            ),
            header = "Ext4Silicon Alpine metadata",
        )

        AlpineDownloadStatus.Ready(
            fileName = release.fileName,
            localPath = targetPath,
            sizeBytes = totalWritten,
            flavor = release.flavor,
            version = release.version,
            sha256Verified = shaVerified,
            fromCache = false,
        )
    }

    override suspend fun removeLocalImage(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (NativeFs.exists(storageDir)) {
                NativeFs.listNames(storageDir).forEach { NativeFs.remove("$storageDir/$it") }
            }
        }
    }
}
