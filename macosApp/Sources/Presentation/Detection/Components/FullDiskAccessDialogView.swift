import AppKit
import SwiftUI

struct FullDiskAccessDialogView: View {
    @ObservedObject var vm: DetectionViewModel
    private var colors: Ext4Palette { vm.palette }
    private var strings: AppStrings { vm.strings }

    private var fdaImage: NSImage? {
        guard let url = Bundle.main.url(forResource: "macos_fda_permission", withExtension: "png") else {
            return nil
        }
        return NSImage(contentsOf: url)
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                Image(systemName: "shield.lefthalf.filled")
                    .foregroundColor(colors.warning)
                    .font(.system(size: 20))
                VStack(alignment: .leading, spacing: 2) {
                    Text(strings.fdaDialogTitle)
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(colors.textPrimary)
                    Text(strings.fdaDialogSubtitle)
                        .font(.system(size: 12))
                        .foregroundColor(colors.textSecondary)
                }
                Spacer()
            }
            .padding(18)
            .background(colors.surface)

            Divider().overlay(colors.border)

            VStack(alignment: .leading, spacing: 14) {
                Text(strings.fdaIntro)
                    .font(.system(size: 13))
                    .foregroundColor(colors.textPrimary)

                if let nsImg = fdaImage {
                    Image(nsImage: nsImg)
                        .resizable()
                        .aspectRatio(contentMode: .fit)
                        .frame(maxWidth: .infinity, maxHeight: 56)
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(colors.border, lineWidth: 1))
                }

                VStack(alignment: .leading, spacing: 6) {
                    Text(strings.fdaStep1Title)
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(colors.textPrimary)
                    Text(strings.fdaStep1Bullet)
                        .font(.system(size: 12))
                        .foregroundColor(colors.textSecondary)
                    Text(strings.fdaStep2)
                        .font(.system(size: 12))
                        .foregroundColor(colors.textSecondary)
                }
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(colors.surface)
                .clipShape(RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(colors.border, lineWidth: 1))

                if let detail = vm.fullDiskAccessDetail, !detail.isEmpty {
                    Text(detail)
                        .font(.system(size: 10, design: .monospaced))
                        .foregroundColor(colors.textMuted)
                }
            }
            .padding(18)

            Divider().overlay(colors.border)

            HStack {
                Spacer()
                Button(strings.actionGotIt) {
                    vm.showFullDiskAccessDialog = false
                }
                .buttonStyle(.plain)
                .keyboardShortcut(.cancelAction)
                .foregroundColor(colors.textSecondary)
                .padding(.trailing, 8)

                Button(action: { vm.openFullDiskAccessSettings() }) {
                    HStack(spacing: 6) {
                        Image(systemName: "arrow.up.right.square")
                        Text(strings.actionOpenPrivacySettings)
                            .font(.system(size: 13, weight: .semibold))
                    }
                    .foregroundColor(.white)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(colors.primary)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
            }
            .padding(14)
            .background(colors.surface)
        }
        .frame(width: 540)
        .background(colors.background)
    }
}
