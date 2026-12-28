import SwiftUI

struct MacAdminPasswordDialogView: View {
    @ObservedObject var vm: DetectionViewModel
    let prompt: MacAdminPromptState

    @FocusState private var isFieldFocused: Bool

    private var colors: Ext4Palette { vm.palette }
    private var strings: AppStrings { vm.strings }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                Image(systemName: "person.badge.key.fill")
                    .foregroundColor(colors.primary)
                    .font(.system(size: 20))
                VStack(alignment: .leading, spacing: 2) {
                    Text(strings.macAdminDialogTitle)
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(colors.textPrimary)
                    Text(prompt.reason)
                        .font(.system(size: 12))
                        .foregroundColor(colors.textSecondary)
                }
                Spacer()
            }
            .padding(18)
            .background(colors.surface)

            Divider().overlay(colors.border)

            VStack(alignment: .leading, spacing: 10) {
                TextField(strings.macAdminUsernameLabel, text: .constant(prompt.username))
                    .textFieldStyle(.roundedBorder)
                    .disabled(true)

                SecureField(strings.macAdminPasswordPlaceholder, text: $vm.macAdminPasswordInput)
                    .textFieldStyle(.roundedBorder)
                    .focused($isFieldFocused)
                    .onSubmit { submit() }

                if let err = prompt.errorMessage {
                    Text(err)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundColor(colors.error)
                }
            }
            .padding(18)

            Divider().overlay(colors.border)

            HStack {
                Spacer()
                Button(strings.actionCancel) {
                    vm.dismissMacAdminDialog()
                }
                .buttonStyle(.plain)
                .keyboardShortcut(.cancelAction)
                .foregroundColor(colors.textSecondary)
                .padding(.trailing, 8)

                Button(action: submit) {
                    Text(strings.actionAuthorize)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(.white)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 8)
                        .background(colors.primary)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
                .keyboardShortcut(.defaultAction)
                .disabled(vm.macAdminPasswordInput.isEmpty || prompt.isSubmitting)
            }
            .padding(14)
            .background(colors.surface)
        }
        .frame(width: 440)
        .background(colors.background)
        .onAppear {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) {
                isFieldFocused = true
            }
        }
    }

    private func submit() {
        guard !vm.macAdminPasswordInput.isEmpty else { return }
        let secret = vm.macAdminPasswordInput
        vm.macAdminPasswordInput = ""
        vm.submitMacAdminPassword(secret)
    }
}
