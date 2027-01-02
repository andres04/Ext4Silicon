package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.PartitionEncryptionProbe
import io.github.andres04.ext4silicon.domain.model.SuperblockSignature

/**
 * Atomic macOS adapter translating silent privileged-helper probes into domain [SuperblockSignature]s.
 */
class NativePartitionProbeDataSource(
    private val helper: NativePrivilegedHelperClient,
) : PartitionProbeDataSource {

    override suspend fun probeSilentIfAvailable(rawDeviceNode: String): RawSuperblockProbe? {
        val info = helper.probePartitionSilentIfInstalled(rawDeviceNode) ?: return null
        val signature = when (info.probe) {
            PartitionEncryptionProbe.PLAIN_EXT4 -> SuperblockSignature.ConfirmedExt4
            PartitionEncryptionProbe.PLAIN_EXT3 -> SuperblockSignature.ConfirmedExt3
            PartitionEncryptionProbe.PLAIN_EXT2 -> SuperblockSignature.ConfirmedExt2
            PartitionEncryptionProbe.PLAIN_BTRFS -> SuperblockSignature.ConfirmedBtrfs
            PartitionEncryptionProbe.PLAIN_XFS -> SuperblockSignature.ConfirmedXfs
            PartitionEncryptionProbe.PLAIN_F2FS -> SuperblockSignature.ConfirmedF2fs
            PartitionEncryptionProbe.PLAIN_LVM2 -> SuperblockSignature.ConfirmedLvm2
            PartitionEncryptionProbe.PLAIN_NTFS -> SuperblockSignature.ConfirmedNtfs
            PartitionEncryptionProbe.LUKS_ENCRYPTED -> SuperblockSignature.ConfirmedLuks
            PartitionEncryptionProbe.BITLOCKER_ENCRYPTED -> SuperblockSignature.ConfirmedBitLocker
            PartitionEncryptionProbe.UNKNOWN -> SuperblockSignature.NoMatch
        }
        return RawSuperblockProbe(signature = signature, label = info.label)
    }
}
