import SwiftUI

struct LuksPassphraseDialogView: View {
    @ObservedObject var vm: DetectionViewModel
    let partition: PartitionItem

    @FocusState private var isFieldFocused: Bool

    private var colors: Ext4Palette { vm.palette }
    private var strings: AppStrings { vm.strings }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                Image(systemName: "lock.shield.fill")
                    .foregroundColor(colors.primary)
                    .font(.system(size: 20))
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 8) {
                        Text(strings.luksDialogTitle)
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(colors.textPrimary)
                        if !vm.luksDialogMode.badgeLabel.isEmpty {
                            Text(vm.luksDialogMode.badgeLabel)
                                .font(.system(size: 10, weight: .semibold, design: .monospaced))
                                .foregroundColor(colors.primary)
                                .padding(.horizontal, 7)
                                .padding(.vertical, 2)
                                .background(colors.primaryContainer)
                                .clipShape(Capsule())
                        }
                    }
                    Text("\(partition.displayTitle) (\(partition.rawDeviceNode))")
                        .font(.system(size: 11, design: .monospaced))
                        .foregroundColor(colors.textSecondary)
                }
                Spacer()
            }
            .padding(18)
            .background(colors.surface)

            Divider().overlay(colors.border)

            VStack(alignment: .leading, spacing: 12) {
                Text(strings.luksSecurityNote)
                    .font(.system(size: 13))
                    .foregroundColor(colors.textPrimary)

                if vm.luksDialogMode == .bitlocker {
                    Text(strings.bitlockerHint)
                        .font(.system(size: 11))
                        .foregroundColor(colors.textSecondary)
                } else if vm.luksDialogMode == .veracrypt {
                    Text(strings.veracryptHint)
                        .font(.system(size: 11))
                        .foregroundColor(colors.textSecondary)
                }

                HStack(spacing: 8) {
                    Group {
                        if vm.luksShowPassword {
                            TextField(strings.luksPassphrasePlaceholder, text: $vm.luksPassphraseInput)
                        } else {
                            SecureField(strings.luksPassphrasePlaceholder, text: $vm.luksPassphraseInput)
                        }
                    }
                    .textFieldStyle(.roundedBorder)
                    .focused($isFieldFocused)
                    .onSubmit { submitIfValid() }

                    Button(action: { vm.luksShowPassword.toggle() }) {
                        Image(systemName: vm.luksShowPassword ? "eye.slash.fill" : "eye.fill")
                            .foregroundColor(colors.textSecondary)
                    }
                    .buttonStyle(.plain)
                }

                if let err = vm.luksDialogError {
                    Text(err)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundColor(colors.error)
                }

                if partition.isInternal {
                    Text(strings.luksInternalReadOnlyWarning)
                        .font(.system(size: 11))
                        .foregroundColor(colors.warning)
                }
            }
            .padding(18)

            Divider().overlay(colors.border)

            HStack {
                if vm.luksDialogMode == .veracrypt {
                    Button(action: {
                        vm.mountWithoutPassphraseFromDialog()
                    }) {
                        Text(strings.actionMountWithoutPassword)
                            .font(.system(size: 11, weight: .medium))
                            .foregroundColor(colors.textSecondary)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
                Spacer()
                Button(action: {
                    vm.dismissLuksDialog()
                }) {
                    Text(strings.actionCancel)
                        .font(.system(size: 13))
                        .foregroundColor(colors.textSecondary)
                }
                .buttonStyle(.plain)
                .keyboardShortcut(.cancelAction)
                .padding(.trailing, 8)

                Button(action: submitIfValid) {
                    Text(strings.actionUnlockAndMount)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(.white)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 8)
                        .background(vm.luksPassphraseInput.isEmpty ? colors.primary.opacity(0.45) : colors.primary)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
                .keyboardShortcut(.defaultAction)
                .disabled(vm.luksPassphraseInput.isEmpty)
            }
            .padding(14)
            .background(colors.surface)
        }
        .frame(width: 460)
        .background(colors.background)
        .onAppear {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) {
                isFieldFocused = true
            }
        }
    }

    private func submitIfValid() {
        guard !vm.luksPassphraseInput.isEmpty else { return }
        let secret = vm.luksPassphraseInput
        vm.luksPassphraseInput = ""
        vm.luksShowPassword = false
        vm.submitLuksPassphrase(secret)
    }
}
