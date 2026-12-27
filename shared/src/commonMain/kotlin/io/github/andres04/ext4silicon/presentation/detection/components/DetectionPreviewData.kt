package io.github.andres04.ext4silicon.presentation.detection.components

import io.github.andres04.ext4silicon.domain.model.AlpineDownloadStatus
import io.github.andres04.ext4silicon.domain.model.DetectionMethod
import io.github.andres04.ext4silicon.domain.model.DiskConnectionType
import io.github.andres04.ext4silicon.domain.model.DiskPartition
import io.github.andres04.ext4silicon.domain.model.DiskScanReport
import io.github.andres04.ext4silicon.domain.model.Ext4CandidateStatus
import io.github.andres04.ext4silicon.presentation.detection.DetectionState
import io.github.andres04.ext4silicon.presentation.detection.LogEntry
import io.github.andres04.ext4silicon.presentation.detection.LogLevel
import io.github.andres04.ext4silicon.presentation.detection.PipelineStep
import io.github.andres04.ext4silicon.presentation.detection.PipelineStepId
import io.github.andres04.ext4silicon.presentation.detection.PipelineStepStatus

internal object DetectionPreviewData {
    val sampleExt4Partition = DiskPartition(
        deviceIdentifier = "disk4s1",
        deviceNode = "/dev/disk4s1",
        rawDeviceNode = "/dev/rdisk4s1",
        parentDiskIdentifier = "disk4",
        diskName = "Samsung SSD 990 PRO USB",
        diskUuid = "9B1F4E2A-63C1-4D88-8A91-1234567890AB",
        volumeUuid = null,
        volumeName = null,
        contentType = "Linux Filesystem",
        filesystemType = null,
        mountPoint = null,
        sizeBytes = 1_000_204_886_016L,
        isInternal = false,
        isRemovable = true,
        isEjectable = true,
        connectionType = DiskConnectionType.USB,
        status = Ext4CandidateStatus.LINUX_PARTITION,
        detectionMethod = DetectionMethod.DISKUTIL_LINUX_GPT,
        statusReason = "Partición GPT 'Linux Filesystem' detectada (posible ext4 o LUKS).",
    )

    val sampleApfsPartition = DiskPartition(
        deviceIdentifier = "disk0s1",
        deviceNode = "/dev/disk0s1",
        rawDeviceNode = "/dev/rdisk0s1",
        parentDiskIdentifier = "disk0",
        diskName = "APPLE SSD AP1024Z",
        diskUuid = "AAAA-BBBB-CCCC",
        volumeUuid = "DDDD-EEEE-FFFF",
        volumeName = "Macintosh HD",
        contentType = "Apple_APFS",
        filesystemType = "apfs",
        mountPoint = "/",
        sizeBytes = 994_662_584_320L,
        isInternal = true,
        isRemovable = false,
        isEjectable = false,
        connectionType = DiskConnectionType.INTERNAL,
        status = Ext4CandidateStatus.NON_LINUX,
        detectionMethod = DetectionMethod.OTHER,
        statusReason = "Sistema apfs",
    )

    val sampleScanReport = DiskScanReport(
        totalPhysicalDisks = 2,
        totalScannedPartitions = 2,
        allPartitions = listOf(sampleExt4Partition, sampleApfsPartition),
        ext4Candidates = listOf(sampleExt4Partition),
        notes = listOf(
            "Escaneo sin privilegios ejecutado con diskutil + plutil (discos USB/externos y locales).",
        ),
    )

    val sampleSteps = listOf(
        PipelineStep(
            id = PipelineStepId.CHECK_ALPINE,
            status = PipelineStepStatus.COMPLETED,
            detail = "En caché: alpine-virt-3.25.1-aarch64.iso",
            elapsedMs = 142L,
        ),
        PipelineStep(
            id = PipelineStepId.DOWNLOAD_ALPINE,
            status = PipelineStepStatus.SKIPPED,
            detail = "Ya descargada (107 MB)",
            elapsedMs = 0L,
        ),
        PipelineStep(
            id = PipelineStepId.SCAN_DISKS,
            status = PipelineStepStatus.COMPLETED,
            detail = "2 disco(s), 2 partición(es)",
            elapsedMs = 684L,
        ),
        PipelineStep(
            id = PipelineStepId.CLASSIFY_EXT4,
            status = PipelineStepStatus.COMPLETED,
            detail = "1 candidato(s) ext4 / LUKS detectado(s)",
            elapsedMs = 4L,
        ),
    )

    val sampleLogs = listOf(
        LogEntry("14:22:01", LogLevel.INFO, "Ext4Silicon iniciado — Fase 1: alpine-virt (aarch64) y detección ext4."),
        LogEntry("14:22:04", LogLevel.SUCCESS, "Imagen Alpine lista desde caché: alpine-virt-3.25.1-aarch64.iso."),
        LogEntry("14:22:05", LogLevel.SUCCESS, "Escaneo completado: 1 candidato(s) ext4/LUKS en 2 disco(s) físico(s)."),
    )

    val sampleReadyState = DetectionState(
        alpineStatus = AlpineDownloadStatus.Ready(
            fileName = "alpine-virt-3.25.1-aarch64.iso",
            localPath = "/Users/andres/.ext4silicon/alpine/alpine-virt-3.25.1-aarch64.iso",
            sizeBytes = 106_985_472L,
            flavor = "alpine-virt",
            version = "3.25.1",
            sha256Verified = true,
            fromCache = true,
        ),
        alpineStoragePath = "/Users/andres/.ext4silicon/alpine",
        qemuStatus = io.github.andres04.ext4silicon.domain.model.QemuInstallStatus.Ready(
            binaryPath = "/opt/homebrew/bin/qemu-system-aarch64",
            version = "QEMU emulator version 10.2.0",
        ),
        scanReport = sampleScanReport,
        steps = sampleSteps,
        logs = sampleLogs,
    )
}
