package io.github.andres04.ext4silicon.data.repositories

import io.github.andres04.ext4silicon.data.createPlatformHttpClient
import io.github.andres04.ext4silicon.data.datasource.AlpineFileStore
import io.github.andres04.ext4silicon.data.ioDispatcher
import io.github.andres04.ext4silicon.data.network.AlpineApi
import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.model.AlpineRelease
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class AlpineRepositoryFlowTest {

    private val release = AlpineRelease(
        flavor = "alpine-virt",
        arch = "aarch64",
        branch = "v3.25",
        version = "3.25.1",
        fileName = "alpine-virt-3.25.1-aarch64.iso",
        downloadUrl = "https://example.invalid/alpine-virt.iso",
        sizeBytes = 100L,
        sha256 = "abc",
        releaseDate = "2026-12-15",
    )

    @Test
    fun downloadReleaseSafelyEmitsFromDifferentDispatcher() = runTest {
        val client = createPlatformHttpClient()
        try {
            val repo = AlpineRepositoryImpl(
                alpineApi = AlpineApi(client),
                fileStore = CrossDispatcherFileStore(),
            )

            val emissions = repo.downloadRelease(release).toList()

            assertIs<AlpineDownloadStatus.Downloading>(emissions.first())
            assertEquals(true, emissions.any { it is AlpineDownloadStatus.Verifying })
            assertIs<AlpineDownloadStatus.Ready>(emissions.last())
        } finally {
            client.close()
        }
    }

    @Test
    fun downloadReleaseConvertsErrorsIntoFailedEmissionWithoutTransparencyViolation() = runTest {
        val client = createPlatformHttpClient()
        try {
            val repo = AlpineRepositoryImpl(
                alpineApi = AlpineApi(client),
                fileStore = FailingFileStore(),
            )

            val emissions = repo.downloadRelease(release).toList()

            val failed = assertIs<AlpineDownloadStatus.Failed>(emissions.last())
            assertEquals("Checksum mismatch", failed.message)
        } finally {
            client.close()
        }
    }

    private class CrossDispatcherFileStore : AlpineFileStore {
        override fun storageDirectoryPath(): String = "/tmp/alpine"
        override suspend fun getLocalStatus(): AlpineDownloadStatus = AlpineDownloadStatus.NotDownloaded
        override suspend fun removeLocalImage(): Result<Unit> = Result.success(Unit)
        override suspend fun saveWithVerification(
            release: AlpineRelease,
            writer: suspend (onChunk: suspend (ByteArray, Int, Long) -> Unit) -> Unit,
            onProgress: suspend (bytesDownloaded: Long, totalBytes: Long) -> Unit,
            onVerifying: suspend () -> Unit,
        ): AlpineDownloadStatus.Ready = withContext(ioDispatcher) {
            onProgress(50L, 100L)
            onProgress(100L, 100L)
            onVerifying()
            AlpineDownloadStatus.Ready(
                fileName = release.fileName,
                localPath = "/tmp/${release.fileName}",
                sizeBytes = 100L,
                flavor = release.flavor,
                version = release.version,
                sha256Verified = true,
                fromCache = false,
            )
        }
    }

    private class FailingFileStore : AlpineFileStore {
        override fun storageDirectoryPath(): String = "/tmp/alpine"
        override suspend fun getLocalStatus(): AlpineDownloadStatus = AlpineDownloadStatus.NotDownloaded
        override suspend fun removeLocalImage(): Result<Unit> = Result.success(Unit)
        override suspend fun saveWithVerification(
            release: AlpineRelease,
            writer: suspend (onChunk: suspend (ByteArray, Int, Long) -> Unit) -> Unit,
            onProgress: suspend (bytesDownloaded: Long, totalBytes: Long) -> Unit,
            onVerifying: suspend () -> Unit,
        ): AlpineDownloadStatus.Ready = withContext(ioDispatcher) {
            throw IllegalStateException("Checksum mismatch")
        }
    }
}
