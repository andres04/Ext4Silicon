package io.github.andres04.ext4silicon.domain.model

/**
 * Platform-neutral metadata snapshot of a physical disk or partition returned by the data layer.
 */
data class DiskMetadataSnapshot(
    val deviceIdentifier: String,
    val deviceNode: String,
    val rawDeviceNode: String = deviceNode,
    val parentWholeDisk: String?,
    val mediaName: String?,
    val volumeName: String?,
    val diskUuid: String?,
    val volumeUuid: String?,
    val contentType: String?,
    val filesystemType: String?,
    val mountPoint: String?,
    val sizeBytes: Long,
    val isInternal: Boolean,
    val isRemovable: Boolean,
    val isEjectable: Boolean,
    val busProtocol: String?,
)

data class DiscoveredDisk(
    val diskInfo: DiskMetadataSnapshot,
    val partitions: List<DiskMetadataSnapshot>,
)

sealed interface SuperblockSignature {
    data object ConfirmedExt4 : SuperblockSignature
    data object ConfirmedExt3 : SuperblockSignature
    data object ConfirmedExt2 : SuperblockSignature
    data object ConfirmedBtrfs : SuperblockSignature
    data object ConfirmedXfs : SuperblockSignature
    data object ConfirmedF2fs : SuperblockSignature
    data object ConfirmedLvm2 : SuperblockSignature
    data object ConfirmedNtfs : SuperblockSignature
    data object ConfirmedLuks : SuperblockSignature
    data object ConfirmedBitLocker : SuperblockSignature
    data object NoMatch : SuperblockSignature
    data object PermissionDenied : SuperblockSignature
    data class Unavailable(val reason: String) : SuperblockSignature
}

data class SuperblockProbe(
    val signature: SuperblockSignature,
    val volumeLabel: String? = null,
)
