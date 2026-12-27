package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.model.AlpineRelease
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties

class MacAlpineFileStore(
    private val storageDir: File = defaultStorageDir(),
) : AlpineFileStore {

    private val metadataFile: File
        get() = File(storageDir, "alpine-metadata.properties")

    override fun storageDirectoryPath(): String = storageDir.absolutePath

    override suspend fun getLocalStatus(): AlpineDownloadStatus = withContext(Dispatchers.IO) {
        if (!storageDir.exists()) return@withContext AlpineDownloadStatus.NotDownloaded

        if (metadataFile.exists()) {
            val props = Properties()
            runCatching {
                FileInputStream(metadataFile).use { props.load(it) }
            }
            val fileName = props.getProperty("fileName").orEmpty()
            val flavor = props.getProperty("flavor").orEmpty()
            val version = props.getProperty("version")?.takeIf { it.isNotBlank() }
            val expectedSize = props.getProperty("sizeBytes")?.toLongOrNull() ?: 0L
            val sha256Verified = props.getProperty("sha256Verified")?.toBooleanStrictOrNull() ?: false
            val isoFile = File(storageDir, fileName)

            if (flavor == AlpineRelease.TARGET_FLAVOR &&
                fileName.isNotBlank() &&
                isoFile.exists() &&
                isoFile.length() > 0L &&
                (expectedSize == 0L || isoFile.length() == expectedSize)
            ) {
                return@withContext AlpineDownloadStatus.Ready(
                    fileName = fileName,
                    localPath = isoFile.absolutePath,
                    sizeBytes = isoFile.length(),
                    flavor = flavor,
                    version = version,
                    sha256Verified = sha256Verified,
                    fromCache = true,
                )
            }
        }

        val matchingIso = storageDir.listFiles { file ->
            file.isFile &&
                file.name.startsWith("${AlpineRelease.TARGET_FLAVOR}-") &&
                file.name.endsWith("-${AlpineRelease.TARGET_ARCH}.iso") &&
                file.length() > 0L
        }?.firstOrNull() ?: return@withContext AlpineDownloadStatus.NotDownloaded

        AlpineDownloadStatus.Ready(
            fileName = matchingIso.name,
            localPath = matchingIso.absolutePath,
            sizeBytes = matchingIso.length(),
            flavor = AlpineRelease.TARGET_FLAVOR,
            version = extractVersionFromFileName(matchingIso.name),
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
        if (!storageDir.exists() && !storageDir.mkdirs()) {
            throw IllegalStateException("No se pudo crear el directorio ${storageDir.absolutePath}")
        }

        val targetFile = File(storageDir, release.fileName)
        val partFile = File(storageDir, "${release.fileName}.part")
        if (partFile.exists()) {
            partFile.delete()
        }

        var downloaded = 0L
        try {
            BufferedOutputStream(FileOutputStream(partFile), 64 * 1024).use { output ->
                writer { buffer, length, totalBytes ->
                    currentCoroutineContext().ensureActive()
                    output.write(buffer, 0, length)
                    downloaded += length
                    onProgress(downloaded, totalBytes)
                }
                output.flush()
            }

            onVerifying()
            val actualSha256 = computeSha256(partFile)
            if (!actualSha256.equals(release.sha256, ignoreCase = true)) {
                throw IllegalStateException(
                    "Verificación SHA-256 fallida para ${release.fileName}. Esperado: ${release.sha256.take(12)}..., obtenido: ${actualSha256.take(12)}...",
                )
            }

            Files.move(
                partFile.toPath(),
                targetFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )

            saveMetadata(release, targetFile.length())

            AlpineDownloadStatus.Ready(
                fileName = targetFile.name,
                localPath = targetFile.absolutePath,
                sizeBytes = targetFile.length(),
                flavor = release.flavor,
                version = release.version,
                sha256Verified = true,
                fromCache = false,
            )
        } catch (e: CancellationException) {
            partFile.delete()
            throw e
        } catch (e: Exception) {
            partFile.delete()
            throw e
        }
    }

    override suspend fun removeLocalImage(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (storageDir.exists()) {
                storageDir.listFiles { file ->
                    file.isFile && (file.name.endsWith(".iso") || file.name.endsWith(".part") || file == metadataFile)
                }.orEmpty().forEach { file ->
                    file.delete()
                }
            }
        }
    }

    private fun saveMetadata(release: AlpineRelease, actualSize: Long) {
        val props = Properties().apply {
            setProperty("fileName", release.fileName)
            setProperty("flavor", release.flavor)
            setProperty("version", release.version)
            setProperty("branch", release.branch)
            setProperty("arch", release.arch)
            setProperty("sizeBytes", actualSize.toString())
            setProperty("sha256", release.sha256)
            setProperty("sha256Verified", "true")
        }
        FileOutputStream(metadataFile).use { output ->
            props.store(output, "Ext4Silicon Alpine Linux metadata")
        }
    }

    private suspend fun computeSha256(file: File): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        BufferedInputStream(FileInputStream(file), buffer.size).use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }

    private fun extractVersionFromFileName(name: String): String? {
        val regex = Regex("""alpine-[a-z]+-(\d+\.\d+\.\d+)-""")
        return regex.find(name)?.groupValues?.getOrNull(1)
    }

    companion object {
        fun defaultStorageDir(): File {
            val userHome = System.getProperty("user.home")
            return File(userHome, ".ext4silicon/alpine")
        }
    }
}
