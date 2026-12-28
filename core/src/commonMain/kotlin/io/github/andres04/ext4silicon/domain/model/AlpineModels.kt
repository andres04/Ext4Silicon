package io.github.andres04.ext4silicon.domain.model

data class AlpineRelease(
    val flavor: String,
    val arch: String,
    val branch: String,
    val version: String,
    val fileName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String,
    val releaseDate: String,
) {
    companion object {
        const val TARGET_ARCH = "aarch64"
        const val TARGET_FLAVOR = "alpine-virt"
    }
}

sealed interface AlpineDownloadStatus {
    data object NotDownloaded : AlpineDownloadStatus
    data object Checking : AlpineDownloadStatus
    data class Downloading(
        val release: AlpineRelease,
        val bytesDownloaded: Long,
        val totalBytes: Long,
    ) : AlpineDownloadStatus {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }

    data class Verifying(
        val release: AlpineRelease,
    ) : AlpineDownloadStatus

    data class Ready(
        val fileName: String,
        val localPath: String,
        val sizeBytes: Long,
        val flavor: String,
        val version: String?,
        val sha256Verified: Boolean,
        val fromCache: Boolean,
    ) : AlpineDownloadStatus

    data class Failed(
        val message: String,
    ) : AlpineDownloadStatus
}
