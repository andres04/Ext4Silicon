package io.github.andres04.ext4silicon.data.datasource

import io.github.andres04.ext4silicon.domain.model.SuperblockSignature

/**
 * Low-level binary parser for filesystem and encryption magic headers within the first 68 KiB.
 */
object SuperblockHeaderParser {
    private const val LUKS_MAGIC_OFFSET = 0
    private val LUKS_MAGIC = byteArrayOf(0x4C, 0x55, 0x4B, 0x53, 0xBA.toByte(), 0xBE.toByte())
    private const val BITLOCKER_MAGIC_OFFSET = 3
    private val BITLOCKER_MAGIC = byteArrayOf(0x2D, 0x46, 0x56, 0x45, 0x2D, 0x46, 0x53, 0x2D)
    private const val NTFS_MAGIC_OFFSET = 3
    private val NTFS_MAGIC = byteArrayOf(0x4E, 0x54, 0x46, 0x53, 0x20, 0x20, 0x20, 0x20)
    private val LVM2_MAGIC = byteArrayOf(0x4C, 0x56, 0x4D, 0x32, 0x20, 0x30, 0x30, 0x31)
    private val LVM2_OFFSETS = intArrayOf(536, 24, 1560, 2072)
    private val XFS_MAGIC = byteArrayOf(0x58, 0x46, 0x53, 0x42)
    private const val F2FS_SUPERBLOCK_OFFSET = 1024
    private val F2FS_MAGIC = byteArrayOf(0x10, 0x20, 0xF5.toByte(), 0xF2.toByte())
    private const val BTRFS_MAGIC_OFFSET = 65_600
    private val BTRFS_MAGIC = byteArrayOf(0x5F, 0x42, 0x48, 0x52, 0x66, 0x53, 0x5F, 0x4D)
    private const val EXT_SUPERBLOCK_OFFSET = 1024
    private const val EXT4_SUPERBLOCK_MAGIC_OFFSET = 1024 + 0x38
    private const val EXT4_MAGIC_LOW: Byte = 0x53
    private const val EXT4_MAGIC_HIGH: Byte = 0xEF.toByte()

    const val REQUIRED_BYTES = 69_632

    fun inspect(headerBytes: ByteArray): SuperblockSignature {
        if (matchesAt(headerBytes, LUKS_MAGIC_OFFSET, LUKS_MAGIC)) return SuperblockSignature.ConfirmedLuks
        if (matchesAt(headerBytes, BITLOCKER_MAGIC_OFFSET, BITLOCKER_MAGIC)) return SuperblockSignature.ConfirmedBitLocker
        if (matchesAt(headerBytes, NTFS_MAGIC_OFFSET, NTFS_MAGIC)) return SuperblockSignature.ConfirmedNtfs

        for (offset in LVM2_OFFSETS) {
            if (matchesAt(headerBytes, offset, LVM2_MAGIC)) return SuperblockSignature.ConfirmedLvm2
        }

        if (matchesAt(headerBytes, 0, XFS_MAGIC)) return SuperblockSignature.ConfirmedXfs
        if (matchesAt(headerBytes, BTRFS_MAGIC_OFFSET, BTRFS_MAGIC)) return SuperblockSignature.ConfirmedBtrfs
        if (matchesAt(headerBytes, F2FS_SUPERBLOCK_OFFSET, F2FS_MAGIC)) return SuperblockSignature.ConfirmedF2fs

        if (headerBytes.size > EXT4_SUPERBLOCK_MAGIC_OFFSET + 1) {
            val low = headerBytes[EXT4_SUPERBLOCK_MAGIC_OFFSET]
            val high = headerBytes[EXT4_SUPERBLOCK_MAGIC_OFFSET + 1]
            if (low == EXT4_MAGIC_LOW && high == EXT4_MAGIC_HIGH) {
                val inodesCount = readUInt32LE(headerBytes, EXT_SUPERBLOCK_OFFSET)
                if (inodesCount == 0L) return SuperblockSignature.ConfirmedExt4
                val compat = readUInt32LE(headerBytes, EXT_SUPERBLOCK_OFFSET + 0x5C)
                val incompat = readUInt32LE(headerBytes, EXT_SUPERBLOCK_OFFSET + 0x60)
                val roCompat = readUInt32LE(headerBytes, EXT_SUPERBLOCK_OFFSET + 0x64)
                val hasExt4Features = (incompat and 0x02C0L) != 0L || (roCompat and 0x0078L) != 0L
                return when {
                    hasExt4Features -> SuperblockSignature.ConfirmedExt4
                    (compat and 0x0004L) != 0L -> SuperblockSignature.ConfirmedExt3
                    else -> SuperblockSignature.ConfirmedExt2
                }
            }
        }

        return SuperblockSignature.NoMatch
    }

    private fun matchesAt(data: ByteArray, offset: Int, magic: ByteArray): Boolean {
        if (offset < 0 || data.size < offset + magic.size) return false
        for (i in magic.indices) {
            if (data[offset + i] != magic[i]) return false
        }
        return true
    }

    private fun readUInt32LE(data: ByteArray, offset: Int): Long {
        if (offset < 0 || data.size < offset + 4) return 0L
        return (data[offset].toLong() and 0xFFL) or
            ((data[offset + 1].toLong() and 0xFFL) shl 8) or
            ((data[offset + 2].toLong() and 0xFFL) shl 16) or
            ((data[offset + 3].toLong() and 0xFFL) shl 24)
    }
}
