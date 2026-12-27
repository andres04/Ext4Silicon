package io.github.andres04.ext4silicon.data.network

import io.github.andres04.ext4silicon.domain.model.AlpineRelease
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException

class AlpineApi(
    private val httpClient: HttpClient,
) {
    private val baseDirectoryUrl: String = "$CDN_ROOT/${AlpineRelease.TARGET_ARCH}/"
    private val manifestUrl: String = "${baseDirectoryUrl}latest-releases.yaml"

    suspend fun fetchLatestRelease(): Result<AlpineRelease> {
        return try {
            val response = httpClient.get(manifestUrl)
            if (!response.status.isSuccess()) {
                return Result.failure(
                    IllegalStateException(
                        "Error HTTP ${response.status.value} al consultar $manifestUrl",
                    ),
                )
            }
            val yaml = response.bodyAsText()
            AlpineReleaseParser.parseReleaseManifest(
                yaml = yaml,
                baseDirectoryUrl = baseDirectoryUrl,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    "No se pudo conectar con Alpine Linux CDN: ${e.message ?: "error desconocido"}",
                    e,
                ),
            )
        }
    }

    suspend fun downloadIsoStream(
        release: AlpineRelease,
        onChunk: suspend (buffer: ByteArray, length: Int, totalBytes: Long) -> Unit,
    ) {
        httpClient.prepareGet(release.downloadUrl).execute { response ->
            if (!response.status.isSuccess()) {
                throw IllegalStateException(
                    "Error HTTP ${response.status.value} al descargar ${release.fileName}",
                )
            }
            val totalBytes = response.contentLength() ?: release.sizeBytes
            val channel: ByteReadChannel = response.bodyAsChannel()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)

            while (!channel.isClosedForRead) {
                val read = channel.readAvailable(buffer, 0, buffer.size)
                if (read > 0) {
                    onChunk(buffer, read, totalBytes)
                } else if (read < 0) {
                    break
                }
            }
        }
    }

    companion object {
        const val CDN_ROOT = "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases"
        private const val DEFAULT_BUFFER_SIZE = 64 * 1024
    }
}
