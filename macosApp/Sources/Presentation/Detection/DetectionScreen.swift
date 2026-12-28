import SwiftUI

struct DetectionScreen: View {
    @ObservedObject var vm: DetectionViewModel

    private var colors: Ext4Palette { vm.palette }

    var body: some View {
        VStack(spacing: 14) {
            HeaderBarView(vm: vm)

            if let error = vm.errorMessage {
                BannerView(
                    icon: "exclamationmark.circle.fill",
                    text: error,
                    tint: colors.error,
                    background: colors.errorContainer,
                    border: colors.error.opacity(0.45),
                    onDismiss: { vm.errorMessage = nil }
                )
            }

            if let info = vm.userMessage {
                BannerView(
                    icon: "checkmark.circle.fill",
                    text: info,
                    tint: colors.success,
                    background: colors.successContainer,
                    border: colors.success.opacity(0.45),
                    onDismiss: { vm.userMessage = nil }
                )
            }

            HStack(spacing: 14) {
                DiskListCardView(vm: vm)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                ActivityLogCardView(vm: vm)
                    .frame(width: 390)
                    .frame(maxHeight: .infinity)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .padding(16)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(colors.background)
        .onAppear {
            syncSetupWindow(vm.showAlpineSetupDialog)
            syncLuksWindow(vm.luksDialogPartition)
            syncFdaWindow(vm.showFullDiskAccessDialog)
            syncAboutWindow(vm.showAboutDialog)
        }
        .onChange(of: vm.themeMode) { _, mode in
            NativeWindowManager.shared.updateAppearance(themeMode: mode)
        }
        .onChange(of: vm.language) { _, _ in
            NativeWindowManager.shared.updateTitles(strings: vm.strings)
        }
        .onChange(of: vm.showAlpineSetupDialog) { _, show in
            syncSetupWindow(show)
        }
        .onChange(of: vm.luksDialogPartition) { _, partition in
            syncLuksWindow(partition)
        }
        .onChange(of: vm.macAdminPrompt?.id) { _, _ in
            syncMacAdminWindow(vm.macAdminPrompt)
        }
        .onChange(of: vm.showFullDiskAccessDialog) { _, show in
            syncFdaWindow(show)
        }
        .onChange(of: vm.showAboutDialog) { _, show in
            syncAboutWindow(show)
        }
    }

    private func syncSetupWindow(_ show: Bool) {
        if show {
            NativeWindowManager.shared.show(
                id: WindowID.setup,
                title: vm.strings.setupDialogTitle,
                vm: vm,
                preferredWidth: 520,
                minHeight: 360,
                content: AlpineSetupDialogView(vm: vm),
                onClose: { vm.showAlpineSetupDialog = false }
            )
        } else {
            NativeWindowManager.shared.close(id: WindowID.setup)
        }
    }

    private func syncLuksWindow(_ partition: PartitionItem?) {
        if let partition {
            NativeWindowManager.shared.show(
                id: WindowID.luks,
                title: vm.strings.luksDialogTitle,
                vm: vm,
                preferredWidth: 460,
                minHeight: 240,
                content: LuksPassphraseDialogView(vm: vm, partition: partition),
                onClose: {
                    if vm.luksDialogPartition != nil {
                        vm.dismissLuksDialog()
                    }
                }
            )
        } else {
            NativeWindowManager.shared.close(id: WindowID.luks)
        }
    }

    private func syncMacAdminWindow(_ prompt: MacAdminPromptState?) {
        if let prompt {
            NativeWindowManager.shared.show(
                id: WindowID.macAdmin,
                title: vm.strings.macAdminDialogTitle,
                vm: vm,
                preferredWidth: 440,
                minHeight: 240,
                content: MacAdminPasswordDialogView(vm: vm, prompt: prompt),
                onClose: {
                    if vm.macAdminPrompt != nil && vm.macAdminPrompt?.isSubmitting == false {
                        vm.dismissMacAdminDialog()
                    }
                }
            )
        } else {
            NativeWindowManager.shared.close(id: WindowID.macAdmin)
        }
    }

    private func syncFdaWindow(_ show: Bool) {
        if show {
            NativeWindowManager.shared.show(
                id: WindowID.fullDiskAccess,
                title: vm.strings.fdaDialogTitle,
                vm: vm,
                preferredWidth: 540,
                minHeight: 380,
                content: FullDiskAccessDialogView(vm: vm),
                onClose: { vm.showFullDiskAccessDialog = false }
            )
        } else {
            NativeWindowManager.shared.close(id: WindowID.fullDiskAccess)
        }
    }

    private func syncAboutWindow(_ show: Bool) {
        if show {
            NativeWindowManager.shared.show(
                id: WindowID.about,
                title: vm.strings.aboutDialogTitle,
                vm: vm,
                preferredWidth: 420,
                minHeight: 320,
                content: AboutDialogView(vm: vm),
                onClose: { vm.showAboutDialog = false }
            )
        } else {
            NativeWindowManager.shared.close(id: WindowID.about)
        }
    }
}
