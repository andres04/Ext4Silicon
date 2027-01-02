package io.github.andres04.ext4silicon.domain.model

/**
 * Single source of truth for GPT/MBR partition type GUIDs, bus protocol identifiers,
 * and filesystem classification tokens shared between domain and data layers.
 */
object PartitionClassificationSpec {
    const val BUS_USB = "usb"
    const val BUS_THUNDERBOLT = "thunderbolt"
    const val BUS_NVME = "nvme"
    const val BUS_SATA = "sata"
    const val BUS_AHCI = "ahci"

    const val GPT_SCHEME_TOKEN = "GUID_PARTITION_SCHEME"
    const val GPT_LINUX_LUKS_GUID = "CA7D7CCB-63ED-4C53-861C-1742536059CC"
    const val GPT_LINUX_LVM_GUID = "E6D6D379-F507-44C2-A23C-238F2A3DF928"

    val GPT_LINUX_FILESYSTEM_TYPES = setOf(
        "0FC63DAF-8483-4772-8E79-3D69D8477DE4",
        "LINUX FILESYSTEM",
        "LINUX_FILESYSTEM",
        "LINUX_FILESYSTEM_DATA",
        "LINUX NATIVE",
    )

    val MBR_LINUX_TYPES = setOf("LINUX", "0X83", "0X8E", "LINUX_LVM")

    val WINDOWS_DATA_CONTENT_TYPES = setOf(
        "MICROSOFT BASIC DATA",
        "EBD0A0A2-B9E5-4433-87C0-68B6B72699C7",
        "WINDOWS_NTFS",
    )

    val PROBE_EXCLUDED_CONTENT_TOKENS = setOf("APPLE", "APFS", "EFI", "HFS", "DOS_", "SWAP")

    val EXCLUDED_CONTENT_TOKENS = setOf(
        "APPLE", "APFS", "EFI", "HFS", "NTFS", "EXFAT", "DOS_", "MICROSOFT", "WINDOWS", "LINUX_SWAP", "SWAP",
    )

    val NON_LINUX_HOST_FILESYSTEMS = setOf("apfs", "hfs", "hfs+", "msdos", "exfat", KnownFilesystem.NTFS.id, "cd9660")

    val GPT_LINUX_SPECIFIC_REASONS = mapOf(
        "B921B045-1DF0-41C3-AF44-4C6F280D3FAE" to PartitionClassificationReason.GPT_LINUX_ROOT_ARM64,
        "4F68BCE3-E8CD-4DB1-96E7-FBCAF984B709" to PartitionClassificationReason.GPT_LINUX_ROOT_X64,
        "933AC7E1-2EB4-4F13-B844-0E14E2AEF915" to PartitionClassificationReason.GPT_LINUX_HOME,
        "4D21B016-B534-45C2-A9FB-5C16E091FD2D" to PartitionClassificationReason.GPT_LINUX_VAR,
        "BC13C2FF-59E6-4262-A352-B275FD6F7172" to PartitionClassificationReason.GPT_LINUX_BOOT,
    )
}
