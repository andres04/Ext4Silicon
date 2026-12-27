package io.github.andres04.ext4silicon.domain.model

enum class DiskConnectionType(val label: String) {
    USB("USB"),
    THUNDERBOLT("Thunderbolt"),
    NVME("NVMe"),
    SATA("SATA"),
    INTERNAL("Local"),
    UNKNOWN("Desconocido"),
}

enum class DetectionMethod(val label: String) {
    SUPERBLOCK_EXT4("Superbloque ext4 (0xEF53)"),
    SUPERBLOCK_LUKS("Cabecera LUKS"),
    DISKUTIL_LINUX_GPT("Tabla GPT (Linux)"),
    DISKUTIL_LINUX_MBR("Tabla MBR (Linux)"),
    DISKUTIL_FS_HINT("Tipo reportado por diskutil"),
    EXTERNAL_UNRECOGNIZED("Partición externa sin montar"),
    PERMISSION_REQUIRED("Requiere permiso de lectura cruda"),
    OTHER("Otro sistema"),
}

enum class Ext4CandidateStatus(val label: String) {
    CONFIRMED_EXT4("ext4 confirmado"),
    POSSIBLE_LUKS("Disco cifrado (LUKS)"),
    LINUX_PARTITION("Partición Linux (ext4/cifrado)"),
    UNRECOGNIZED_EXTERNAL("Candidato externo sin formato macOS"),
    NON_LINUX("No Linux"),
}

data class DiskPartition(
    val deviceIdentifier: String,
    val deviceNode: String,
    val rawDeviceNode: String,
    val parentDiskIdentifier: String,
    val diskName: String,
    val diskUuid: String?,
    val volumeUuid: String?,
    val volumeName: String?,
    val contentType: String?,
    val filesystemType: String?,
    val mountPoint: String?,
    val sizeBytes: Long,
    val isInternal: Boolean,
    val isRemovable: Boolean,
    val isEjectable: Boolean,
    val connectionType: DiskConnectionType,
    val status: Ext4CandidateStatus,
    val detectionMethod: DetectionMethod,
    val statusReason: String,
) {
    val isExt4Candidate: Boolean
        get() = status != Ext4CandidateStatus.NON_LINUX

    val uniqueKey: String
        get() = diskUuid ?: volumeUuid ?: deviceNode
}

enum class DiskScanNoteKey {
    UNPRIVILEGED_SCAN,
    RAW_READ_BLOCKED,
    NO_EXT4_FOUND,
}

data class DiskScanReport(
    val totalPhysicalDisks: Int,
    val totalScannedPartitions: Int,
    val allPartitions: List<DiskPartition>,
    val ext4Candidates: List<DiskPartition>,
    val notes: List<String>,
    val noteKeys: List<DiskScanNoteKey> = emptyList(),
)
