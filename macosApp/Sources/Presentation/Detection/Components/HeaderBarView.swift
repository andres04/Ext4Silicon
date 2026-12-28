import SwiftUI

struct HeaderBarView: View {
    @ObservedObject var vm: DetectionViewModel

    private var colors: Ext4Palette { vm.palette }
    private var strings: AppStrings { vm.strings }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .center, spacing: 12) {
                ZStack {
                    RoundedRectangle(cornerRadius: 12)
                        .fill(colors.surfaceElevated)
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(colors.border, lineWidth: 1))
                    Ext4SiliconLogoView(color: colors.textPrimary)
                        .frame(width: 30, height: 30)
                }
                .frame(width: 44, height: 44)

                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 8) {
                        Text(AppInfo.name)
                            .font(.system(size: 19, weight: .bold))
                            .foregroundColor(colors.textPrimary)
                        Text("v\(AppInfo.version)")
                            .font(.system(size: 11, weight: .semibold, design: .monospaced))
                            .foregroundColor(colors.textSecondary)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(colors.surfaceElevated)
                            .clipShape(RoundedRectangle(cornerRadius: 6))
                            .overlay(RoundedRectangle(cornerRadius: 6).stroke(colors.border, lineWidth: 1))
                    }
                    Text(strings.appSubtitle)
                        .font(.system(size: 12))
                        .foregroundColor(colors.textSecondary)
                        .lineLimit(1)
                }

                Spacer()

                let count = vm.scanReport?.ext4Candidates.count ?? 0
                Text(strings.candidateCountBadge(count))
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(count > 0 ? colors.success : colors.textSecondary)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(count > 0 ? colors.successContainer : colors.surfaceElevated)
                    .clipShape(Capsule())
                    .overlay(Capsule().stroke(count > 0 ? colors.success.opacity(0.4) : colors.border, lineWidth: 1))

                Button(action: { vm.toggleThemeMode() }) {
                    Image(systemName: vm.themeMode == .dark ? "sun.max.fill" : "moon.fill")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundColor(vm.themeMode == .dark ? colors.warning : colors.primary)
                        .frame(width: 34, height: 34)
                        .background(colors.surfaceElevated)
                        .clipShape(RoundedRectangle(cornerRadius: 9))
                        .overlay(RoundedRectangle(cornerRadius: 9).stroke(colors.border, lineWidth: 1))
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .help(vm.themeMode == .dark ? strings.tooltipSwitchToLightTheme : strings.tooltipSwitchToDarkTheme)

                Menu {
                    ForEach(AppLanguage.allCases) { lang in
                        Button {
                            vm.selectLanguage(lang)
                        } label: {
                            HStack {
                                Text("\(lang.shortCode) — \(lang.nativeName)")
                                if lang == vm.language {
                                    Image(systemName: "checkmark")
                                }
                            }
                        }
                    }
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "globe")
                            .font(.system(size: 13))
                        Text(vm.language.shortCode)
                            .font(.system(size: 12, weight: .semibold))
                        Image(systemName: "chevron.down")
                            .font(.system(size: 9, weight: .semibold))
                    }
                    .foregroundColor(colors.textPrimary)
                    .padding(.horizontal, 10)
                    .frame(height: 34)
                    .background(colors.surfaceElevated)
                    .clipShape(RoundedRectangle(cornerRadius: 9))
                    .overlay(RoundedRectangle(cornerRadius: 9).stroke(colors.border, lineWidth: 1))
                }
                .menuStyle(.borderlessButton)
                .fixedSize()

                Button(action: { vm.openAboutDialog() }) {
                    Image(systemName: "info.circle.fill")
                        .font(.system(size: 14))
                        .foregroundColor(colors.textSecondary)
                        .frame(width: 34, height: 34)
                        .background(colors.surfaceElevated)
                        .clipShape(RoundedRectangle(cornerRadius: 9))
                        .overlay(RoundedRectangle(cornerRadius: 9).stroke(colors.border, lineWidth: 1))
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .help(strings.tooltipAbout)
            }

            HStack(spacing: 10) {
                Button(action: { vm.scanDisks() }) {
                    HStack(spacing: 6) {
                        if vm.isScanningDisks {
                            ProgressView()
                                .controlSize(.small)
                                .tint(.white)
                        } else {
                            Image(systemName: "magnifyingglass")
                        }
                        Text(strings.actionScanDisks)
                            .font(.system(size: 13, weight: .semibold))
                    }
                    .foregroundColor(.white)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(colors.primary)
                    .clipShape(RoundedRectangle(cornerRadius: 9))
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(vm.isScanningDisks)

                Button(action: { vm.openAlpineSetupDialog() }) {
                    HStack(spacing: 6) {
                        Image(systemName: vm.isEnvironmentReady ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                            .foregroundColor(vm.isEnvironmentReady ? colors.success : colors.warning)
                        Text(vm.isEnvironmentReady ? strings.actionEnvironmentReady : strings.actionSetupEnvironment)
                            .font(.system(size: 13, weight: .medium))
                            .foregroundColor(colors.textPrimary)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(colors.surfaceElevated)
                    .clipShape(RoundedRectangle(cornerRadius: 9))
                    .overlay(
                        RoundedRectangle(cornerRadius: 9)
                            .stroke(vm.isEnvironmentReady ? colors.success.opacity(0.45) : colors.warning.opacity(0.55), lineWidth: 1)
                    )
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                if vm.isBusy {
                    Button(action: { vm.cancelCurrentOperation() }) {
                        HStack(spacing: 5) {
                            Image(systemName: "xmark.circle")
                            Text(strings.actionCancel)
                                .font(.system(size: 12, weight: .semibold))
                        }
                        .foregroundColor(colors.error)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(colors.errorContainer)
                        .clipShape(RoundedRectangle(cornerRadius: 9))
                        .overlay(RoundedRectangle(cornerRadius: 9).stroke(colors.error.opacity(0.4), lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }

                Spacer()
            }
        }
        .padding(16)
        .background(colors.surface)
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(colors.border, lineWidth: 1))
    }
}
