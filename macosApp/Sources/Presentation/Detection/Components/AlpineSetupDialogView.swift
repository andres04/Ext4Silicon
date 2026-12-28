import SwiftUI

struct AlpineSetupDialogView: View {
    @ObservedObject var vm: DetectionViewModel
    private var colors: Ext4Palette { vm.palette }
    private var strings: AppStrings { vm.strings }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Image(systemName: "shippingbox.fill")
                    .foregroundColor(colors.primary)
                    .font(.system(size: 18))
                VStack(alignment: .leading, spacing: 2) {
                    Text(strings.setupDialogTitle)
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(colors.textPrimary)
                    Text(vm.isEnvironmentReady ? strings.setupDialogSubtitleReady : strings.setupDialogSubtitleNeeded)
                        .font(.system(size: 12))
                        .foregroundColor(colors.textSecondary)
                }
                Spacer()
            }
            .padding(18)
            .background(colors.surface)

            Divider().overlay(colors.border)

            VStack(spacing: 14) {
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        Text(strings.alpineCardTitle)
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(colors.textPrimary)
                        Spacer()
                        Text(vm.alpineStatus.isReady ? strings.stepCompleted : strings.stepPending)
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundColor(vm.alpineStatus.isReady ? colors.success : colors.warning)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(vm.alpineStatus.isReady ? colors.successContainer : colors.warningContainer)
                            .clipShape(Capsule())
                    }

                    if vm.alpineStatus.kind == "DOWNLOADING" {
                        ProgressView(value: vm.alpineStatus.downloadFraction)
                            .tint(colors.primary)
                        Text("\(FormatUtils.formatBytes(vm.alpineStatus.bytesDownloaded ?? 0)) / \(FormatUtils.formatBytes(vm.alpineStatus.totalBytes ?? 0))")
                            .font(.system(size: 11, design: .monospaced))
                            .foregroundColor(colors.textSecondary)
                    } else if vm.alpineStatus.kind == "VERIFYING" || vm.alpineStatus.kind == "CHECKING" {
                        HStack(spacing: 8) {
                            ProgressView().controlSize(.small)
                            Text(vm.alpineStatus.kind == "VERIFYING" ? strings.verifyingText(vm.alpineStatus.fileName ?? "alpine-virt") : strings.alpineCheckingManifest)
                                .font(.system(size: 12))
                                .foregroundColor(colors.textSecondary)
                        }
                    } else if vm.alpineStatus.isReady {
                        Text("\(vm.alpineStatus.fileName ?? "alpine-virt") • \(FormatUtils.formatBytes(vm.alpineStatus.sizeBytes ?? 0))")
                            .font(.system(size: 12, design: .monospaced))
                            .foregroundColor(colors.textSecondary)
                    } else {
                        Text(strings.alpineNotDownloadedSubtitle)
                            .font(.system(size: 12))
                            .foregroundColor(colors.textSecondary)
                    }

                    HStack(spacing: 8) {
                        Button(action: { vm.downloadAlpine(forceRedownload: vm.alpineStatus.isReady) }) {
                            Text(vm.alpineStatus.isReady ? strings.actionRedownload : strings.actionDownloadAlpine)
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(.white)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 7)
                                .background(colors.primary)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                        }
                        .buttonStyle(.plain)
                        .disabled(vm.isDownloadingAlpine)

                        if vm.alpineStatus.isReady {
                            Button(action: { vm.removeAlpine() }) {
                                Text(strings.actionRemoveCache)
                                    .font(.system(size: 12, weight: .medium))
                                    .foregroundColor(colors.error)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 7)
                                    .background(colors.errorContainer)
                                    .clipShape(RoundedRectangle(cornerRadius: 8))
                            }
                            .buttonStyle(.plain)
                            .disabled(vm.isDownloadingAlpine)
                        }
                    }
                }
                .padding(14)
                .background(colors.surface)
                .clipShape(RoundedRectangle(cornerRadius: 11))
                .overlay(RoundedRectangle(cornerRadius: 11).stroke(colors.border, lineWidth: 1))

                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        Text(strings.qemuCardTitle)
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(colors.textPrimary)
                        Spacer()
                        Text(vm.qemuStatus.isReady ? strings.stepCompleted : strings.stepPending)
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundColor(vm.qemuStatus.isReady ? colors.success : colors.warning)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(vm.qemuStatus.isReady ? colors.successContainer : colors.warningContainer)
                            .clipShape(Capsule())
                    }

                    if vm.qemuStatus.isReady {
                        Text("\(vm.qemuStatus.version ?? "QEMU") (\(vm.qemuStatus.binaryPath ?? ""))")
                            .font(.system(size: 11, design: .monospaced))
                            .foregroundColor(colors.textSecondary)
                    } else if vm.isInstallingQemu {
                        HStack(spacing: 8) {
                            ProgressView().controlSize(.small)
                            Text(vm.qemuStatus.detail ?? strings.stepDetailInstallingQemu)
                                .font(.system(size: 12))
                                .foregroundColor(colors.textSecondary)
                        }
                    } else {
                        Text(vm.qemuStatus.homebrewAvailable == true ? strings.qemuNotInstalledHomebrewSubtitle : strings.qemuNotInstalledManualSubtitle)
                            .font(.system(size: 12))
                            .foregroundColor(colors.textSecondary)
                        Button(action: { vm.installQemu() }) {
                            Text(strings.actionInstallQemu)
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(.white)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 7)
                                .background(colors.primary)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(14)
                .background(colors.surface)
                .clipShape(RoundedRectangle(cornerRadius: 11))
                .overlay(RoundedRectangle(cornerRadius: 11).stroke(colors.border, lineWidth: 1))
            }
            .padding(18)

            Divider().overlay(colors.border)

            HStack {
                Spacer()
                Button(action: {
                    vm.showAlpineSetupDialog = false
                }) {
                    Text(strings.close)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(colors.textPrimary)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 7)
                        .background(colors.surfaceElevated)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
                .keyboardShortcut(.cancelAction)
            }
            .padding(14)
            .background(colors.surface)
        }
        .frame(width: 520)
        .background(colors.background)
    }
}
