import SwiftUI

struct AboutDialogView: View {
    @ObservedObject var vm: DetectionViewModel
    private var colors: Ext4Palette { vm.palette }
    private var strings: AppStrings { vm.strings }

    var body: some View {
        VStack(spacing: 0) {
            VStack(spacing: 12) {
                ZStack {
                    RoundedRectangle(cornerRadius: 18)
                        .fill(colors.surfaceElevated)
                        .overlay(RoundedRectangle(cornerRadius: 18).stroke(colors.border, lineWidth: 1))
                    Ext4SiliconLogoView(color: colors.textPrimary)
                        .frame(width: 48, height: 48)
                }
                .frame(width: 72, height: 72)

                HStack(spacing: 8) {
                    Text(AppInfo.name)
                        .font(.system(size: 20, weight: .bold))
                        .foregroundColor(colors.textPrimary)
                    Text("v\(AppInfo.version)")
                        .font(.system(size: 11, weight: .semibold, design: .monospaced))
                        .foregroundColor(colors.textSecondary)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 2)
                        .background(colors.surfaceElevated)
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                }

                Text(strings.aboutDescription)
                    .font(.system(size: 12))
                    .foregroundColor(colors.textSecondary)
                    .multilineTextAlignment(.center)

                VStack(spacing: 8) {
                    HStack {
                        Text(strings.aboutAuthorLabel)
                            .font(.system(size: 12))
                            .foregroundColor(colors.textMuted)
                        Spacer()
                        Text(AppInfo.author)
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(colors.textPrimary)
                    }
                    Divider().overlay(colors.border)
                    HStack {
                        Text("GitHub")
                            .font(.system(size: 12))
                            .foregroundColor(colors.textMuted)
                        Spacer()
                        if let url = URL(string: AppInfo.githubURL) {
                            Link(AppInfo.githubURL, destination: url)
                                .font(.system(size: 12, weight: .medium))
                                .foregroundColor(colors.primary)
                        }
                    }
                    Divider().overlay(colors.border)
                    HStack {
                        Text("UI Engine")
                            .font(.system(size: 12))
                            .foregroundColor(colors.textMuted)
                        Spacer()
                        Text("SwiftUI + Kotlin/Native Core")
                            .font(.system(size: 11, design: .monospaced))
                            .foregroundColor(colors.textSecondary)
                    }
                }
                .padding(12)
                .background(colors.surface)
                .clipShape(RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(colors.border, lineWidth: 1))
            }
            .padding(22)

            Divider().overlay(colors.border)

            HStack {
                Spacer()
                Button(action: {
                    vm.showAboutDialog = false
                }) {
                    Text(strings.close)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(.white)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 7)
                        .background(colors.primary)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
                .keyboardShortcut(.cancelAction)
            }
            .padding(14)
            .background(colors.surface)
        }
        .frame(width: 420)
        .background(colors.background)
    }
}
