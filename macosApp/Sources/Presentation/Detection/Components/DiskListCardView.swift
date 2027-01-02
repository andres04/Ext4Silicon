import SwiftUI

struct DiskListCardView: View {
    @ObservedObject var vm: DetectionViewModel

    private var colors: Ext4Palette { vm.palette }
    private var strings: AppStrings { vm.strings }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Image(systemName: "externaldrive.fill")
                    .foregroundColor(colors.primary)
                    .font(.system(size: 15))
                VStack(alignment: .leading, spacing: 2) {
                    let candidates = vm.scanReport?.ext4Candidates ?? []
                    let hasNtfs = candidates.contains { $0.status == "CONFIRMED_NTFS" }
                    let baseTitle = hasNtfs ? strings.diskListTitleCandidatesWithNtfs : strings.diskListTitleCandidates
                    let titleText = vm.showAllPartitions
                        ? strings.diskListTitleAll
                        : (vm.scanReport != nil ? "\(baseTitle): \(candidates.count)" : baseTitle)
                    Text(titleText)
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(colors.textPrimary)
                    if let report = vm.scanReport {
                        Text(strings.disksSummary(disks: report.totalPhysicalDisks, partitions: report.totalScannedPartitions))
                            .font(.system(size: 11))
                            .foregroundColor(colors.textMuted)
                    }
                }
                Spacer()
                Button(action: { vm.showAllPartitions.toggle() }) {
                    Text(vm.showAllPartitions ? strings.filterExt4Only : strings.filterShowAll)
                        .font(.system(size: 11, weight: .medium))
                        .foregroundColor(colors.textSecondary)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(colors.surfaceElevated)
                        .clipShape(RoundedRectangle(cornerRadius: 7))
                        .overlay(RoundedRectangle(cornerRadius: 7).stroke(colors.border, lineWidth: 1))
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }

            if vm.isScanningDisks && vm.scanReport == nil {
                VStack(spacing: 10) {
                    Spacer()
                    ProgressView()
                    Text(strings.processing)
                        .font(.system(size: 12))
                        .foregroundColor(colors.textSecondary)
                    Spacer()
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if vm.displayedPartitions.isEmpty {
                VStack(spacing: 8) {
                    Spacer()
                    Image(systemName: "externaldrive.badge.questionmark")
                        .font(.system(size: 28))
                        .foregroundColor(colors.textMuted)
                    Text(vm.scanReport == nil ? strings.emptyNoScanTitle : strings.emptyNoExt4Title)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(colors.textPrimary)
                    Text(vm.scanReport == nil ? strings.emptyNoScanSubtitle : strings.emptyNoExt4Subtitle)
                        .font(.system(size: 12))
                        .foregroundColor(colors.textSecondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                    Spacer()
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollView(.vertical, showsIndicators: true) {
                    LazyVStack(spacing: 10) {
                        ForEach(vm.displayedPartitions) { partition in
                            PartitionRowCardView(vm: vm, partition: partition)
                        }
                    }
                    .padding(.trailing, 4)
                }
            }
        }
        .padding(16)
        .background(colors.surface)
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(colors.border, lineWidth: 1))
    }
}

private struct PartitionRowCardView: View {
    @ObservedObject var vm: DetectionViewModel
    let partition: PartitionItem

    private var colors: Ext4Palette { vm.palette }
    private var strings: AppStrings { vm.strings }

    var body: some View {
        let session = vm.mountedSessions[partition.deviceIdentifier]
        let isProbing = vm.probingDeviceId == partition.deviceIdentifier
        let isMounting = vm.mountingDeviceId == partition.deviceIdentifier

        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .center, spacing: 10) {
                ZStack {
                    RoundedRectangle(cornerRadius: 9)
                        .fill(session != nil ? colors.successContainer : colors.surfaceElevated)
                    Image(systemName: partition.isInternal ? "internaldrive.fill" : "externaldrive.connected.to.line.below.fill")
                        .font(.system(size: 15))
                        .foregroundColor(session != nil ? colors.success : (partition.isExt4Candidate ? colors.primary : colors.textMuted))
                }
                .frame(width: 36, height: 36)

                VStack(alignment: .leading, spacing: 2) {
                    Text(partition.displayTitle)
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(colors.textPrimary)
                        .lineLimit(1)
                    Text("\(partition.rawDeviceNode)  •  \(FormatUtils.formatBytes(partition.sizeBytes))")
                        .font(.system(size: 11, design: .monospaced))
                        .foregroundColor(colors.textSecondary)
                }

                Spacer()

                if session != nil {
                    Text(strings.statusMounted)
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(colors.success)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 4)
                        .background(colors.successContainer)
                        .clipShape(Capsule())
                        .overlay(Capsule().stroke(colors.success.opacity(0.45), lineWidth: 1))
                } else if partition.status == "CONFIRMED_NTFS" {
                    Text(strings.statusNtfsReadWrite)
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(colors.warning)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 4)
                        .background(colors.warningContainer)
                        .clipShape(Capsule())
                        .overlay(Capsule().stroke(colors.warning.opacity(0.45), lineWidth: 1))
                } else if partition.status == "POSSIBLE_LUKS" || partition.status == "POSSIBLE_BITLOCKER" {
                    HStack(spacing: 4) {
                        Image(systemName: "lock.fill")
                            .font(.system(size: 9.5))
                        Text(partition.status == "POSSIBLE_BITLOCKER" ? "BitLocker" : "LUKS")
                            .font(.system(size: 11, weight: .semibold))
                    }
                    .foregroundColor(colors.warning)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(colors.warningContainer)
                    .clipShape(Capsule())
                    .overlay(Capsule().stroke(colors.warning.opacity(0.45), lineWidth: 1))
                } else if partition.status == "CONFIRMED_EXT4" || partition.status == "CONFIRMED_LINUX_FS",
                          let fs = partition.filesystemType, !fs.isEmpty
                {
                    Text(fs.uppercased())
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(colors.primary)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 4)
                        .background(colors.primaryContainer)
                        .clipShape(Capsule())
                        .overlay(Capsule().stroke(colors.primary.opacity(0.35), lineWidth: 1))
                } else if partition.isExt4Candidate {
                    Text(strings.statusLinuxPartition)
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(colors.primary)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 4)
                        .background(colors.primaryContainer)
                        .clipShape(Capsule())
                }
            }

            HStack(spacing: 6) {
                ChipBadge(text: partition.isInternal ? strings.chipLocal : strings.externalChip(partition.connectionType), colors: colors)
                if let fs = (session?.filesystemType ?? partition.filesystemType), !fs.isEmpty {
                    ChipBadge(text: fs.uppercased(), colors: colors)
                }
                if let content = readableContentType(partition.contentType), !content.isEmpty {
                    ChipBadge(text: content, colors: colors)
                }
                if let session {
                    ChipBadge(text: strings.mountedAt(session.volumePath), colors: colors)
                }
            }

            if let uuid = partition.displayUuid, !uuid.isEmpty {
                Text("UUID: \(uuid)")
                    .font(.system(size: 10, design: .monospaced))
                    .foregroundColor(colors.textMuted)
                    .lineLimit(1)
            }

            if isMounting, let detail = vm.mountStatusDetail {
                HStack(spacing: 8) {
                    ProgressView().controlSize(.small)
                    Text(detail)
                        .font(.system(size: 11, weight: .medium))
                        .foregroundColor(colors.primary)
                        .lineLimit(2)
                }
                .padding(8)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(colors.primaryContainer.opacity(0.6))
                .clipShape(RoundedRectangle(cornerRadius: 8))
            }

            if partition.isExt4Candidate {
                HStack(spacing: 8) {
                    if let session {
                        Button(action: { vm.openMountedVolume(session.volumePath) }) {
                            HStack(spacing: 6) {
                                Image(systemName: "folder.fill")
                                Text(strings.actionOpenFinder)
                                    .font(.system(size: 12, weight: .semibold))
                            }
                            .foregroundColor(.white)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(colors.success)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(isMounting)

                        Button(action: { vm.onUnmountPartitionClicked(session) }) {
                            HStack(spacing: 6) {
                                Image(systemName: "eject.fill")
                                Text(strings.actionUnmount)
                                    .font(.system(size: 12, weight: .semibold))
                            }
                            .foregroundColor(colors.error)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(colors.errorContainer)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                            .overlay(RoundedRectangle(cornerRadius: 8).stroke(colors.error.opacity(0.45), lineWidth: 1))
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(vm.isBusy)
                    } else {
                        Button(action: { vm.onMountPartitionClicked(partition) }) {
                            HStack(spacing: 6) {
                                if isProbing || isMounting {
                                    ProgressView().controlSize(.small).tint(.white)
                                } else {
                                    Image(systemName: "play.fill")
                                }
                                Text(isProbing || isMounting ? strings.processing : strings.actionMount)
                                    .font(.system(size: 12, weight: .semibold))
                            }
                            .foregroundColor(.white)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 7)
                            .background(colors.primary)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(vm.isBusy)
                    }
                }
            }
        }
        .padding(14)
        .background(colors.background.opacity(0.55))
        .clipShape(RoundedRectangle(cornerRadius: 11))
        .overlay(
            RoundedRectangle(cornerRadius: 11)
                .stroke(session != nil ? colors.success.opacity(0.55) : colors.border, lineWidth: 1)
        )
    }
}

private func readableContentType(_ raw: String?) -> String? {
    guard let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmed.isEmpty else {
        return nil
    }
    switch trimmed.uppercased() {
    case "CA7D7CCB-63ED-4C53-861C-1742536059CC":
        return "Linux LUKS"
    case "E6D6D379-F507-44C2-A23C-238F2A3DF928":
        return "Linux LVM"
    case "0FC63DAF-8483-4772-8E79-3D69D8477DE4":
        return "Linux Filesystem"
    default:
        return trimmed
    }
}

private struct ChipBadge: View {
    let text: String
    let colors: Ext4Palette

    var body: some View {
        Text(text)
            .font(.system(size: 10, weight: .medium))
            .foregroundColor(colors.textSecondary)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(colors.surfaceElevated)
            .clipShape(RoundedRectangle(cornerRadius: 6))
            .overlay(RoundedRectangle(cornerRadius: 6).stroke(colors.border, lineWidth: 1))
            .lineLimit(1)
    }
}
