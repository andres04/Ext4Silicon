import SwiftUI

struct AboutDialogView: View {
    @ObservedObject var vm: DetectionViewModel
    private var colors: Ext4Palette { vm.palette }
    private var strings: AppStrings { vm.strings }

    private static let supportedFilesystems: [(label: String, isWindows: Bool)] = [
        ("ext2", false),
        ("ext3", false),
        ("ext4", false),
        ("Btrfs", false),
        ("XFS", false),
        ("F2FS", false),
        ("LVM2", false),
        ("NTFS (R/W)", true)
    ]

    private static let supportedEncryptions: [String] = [
        "LUKS v1/v2",
        "BitLocker",
        "VeraCrypt"
    ]

    var body: some View {
        VStack(spacing: 0) {
            VStack(spacing: 14) {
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
                        .foregroundColor(colors.primary)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(colors.primaryContainer)
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                }

                Text(strings.aboutDescription)
                    .font(.system(size: 12))
                    .foregroundColor(colors.textSecondary)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)

                VStack(alignment: .leading, spacing: 10) {
                    VStack(alignment: .leading, spacing: 7) {
                        Text(strings.aboutFilesystemsLabel)
                            .font(.system(size: 12))
                            .foregroundColor(colors.textMuted)
                        AboutChipFlowLayout(horizontalSpacing: 6, verticalSpacing: 6) {
                            ForEach(Self.supportedFilesystems, id: \.label) { item in
                                AboutChip(
                                    text: item.label,
                                    foreground: item.isWindows ? colors.warning : colors.textPrimary,
                                    background: item.isWindows ? colors.warningContainer : colors.surfaceElevated,
                                    border: item.isWindows ? colors.warning.opacity(0.35) : colors.border
                                )
                            }
                        }
                    }

                    Divider().overlay(colors.border)

                    VStack(alignment: .leading, spacing: 7) {
                        Text(strings.aboutEncryptionLabel)
                            .font(.system(size: 12))
                            .foregroundColor(colors.textMuted)
                        AboutChipFlowLayout(horizontalSpacing: 6, verticalSpacing: 6) {
                            ForEach(Self.supportedEncryptions, id: \.self) { label in
                                AboutChip(
                                    text: label,
                                    foreground: colors.primary,
                                    background: colors.primaryContainer,
                                    border: colors.primary.opacity(0.35)
                                )
                            }
                        }
                    }

                    Divider().overlay(colors.border)

                    AboutInfoRow(
                        label: strings.aboutEngineLabel,
                        value: "Alpine Linux microVM + QEMU HVF (virtio-scsi)",
                        colors: colors,
                        monospaced: true
                    )
                    Divider().overlay(colors.border)
                    AboutInfoRow(
                        label: strings.aboutArchitectureLabel,
                        value: "SwiftUI + Kotlin/Native (arm64)",
                        colors: colors,
                        monospaced: true
                    )
                    Divider().overlay(colors.border)
                    AboutInfoRow(
                        label: strings.aboutLicenseLabel,
                        value: AppInfo.license,
                        colors: colors,
                        monospaced: false
                    )
                    Divider().overlay(colors.border)
                    AboutInfoRow(
                        label: strings.aboutAuthorLabel,
                        value: AppInfo.author,
                        colors: colors,
                        monospaced: false,
                        emphasized: true
                    )
                    Divider().overlay(colors.border)
                    HStack {
                        Text("GitHub")
                            .font(.system(size: 12))
                            .foregroundColor(colors.textMuted)
                        Spacer()
                        if let url = URL(string: AppInfo.githubURL) {
                            Link("github.com/andres04/Ext4Silicon", destination: url)
                                .font(.system(size: 12, weight: .medium))
                                .foregroundColor(colors.primary)
                        }
                    }
                }
                .padding(12)
                .background(colors.surface)
                .clipShape(RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(colors.border, lineWidth: 1))

                VStack(spacing: 8) {
                    Text(strings.aboutSupportLabel)
                        .font(.system(size: 11, weight: .medium))
                        .foregroundColor(colors.textMuted)

                    HStack(spacing: 8) {
                        if let sponsorURL = URL(string: AppInfo.sponsorURL) {
                            AboutSupportChip(
                                title: "GitHub Sponsors",
                                icon: "heart.fill",
                                iconColor: Color(hex: 0xEC4899),
                                url: sponsorURL,
                                tooltip: strings.aboutSponsorAction,
                                colors: colors
                            )
                        }
                        if let kofiURL = URL(string: AppInfo.kofiURL) {
                            AboutSupportChip(
                                title: "Ko-fi",
                                icon: "cup.and.saucer.fill",
                                iconColor: Color(hex: 0xFF5E5B),
                                url: kofiURL,
                                tooltip: "ko-fi.com/andres04",
                                colors: colors
                            )
                        }
                        if let paypalURL = URL(string: AppInfo.paypalURL) {
                            AboutSupportChip(
                                title: "PayPal",
                                icon: "creditcard.fill",
                                iconColor: Color(hex: 0x0070BA),
                                url: paypalURL,
                                tooltip: "paypal.me/andresdev04",
                                colors: colors
                            )
                        }
                    }
                }
                .padding(.top, 2)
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
        .frame(width: 480)
        .background(colors.background)
    }
}

private struct AboutSupportChip: View {
    let title: String
    let icon: String
    let iconColor: Color
    let url: URL
    let tooltip: String
    let colors: Ext4Palette

    var body: some View {
        Link(destination: url) {
            HStack(spacing: 6) {
                Image(systemName: icon)
                    .font(.system(size: 11))
                    .foregroundColor(iconColor)
                Text(title)
                    .font(.system(size: 12, weight: .medium))
                    .foregroundColor(colors.textPrimary)
                    .lineLimit(1)
            }
            .padding(.horizontal, 11)
            .padding(.vertical, 6)
            .background(colors.surfaceElevated)
            .clipShape(Capsule())
            .overlay(Capsule().stroke(colors.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .help(tooltip)
    }
}

private struct AboutChip: View {
    let text: String
    let foreground: Color
    let background: Color
    let border: Color

    var body: some View {
        Text(text)
            .font(.system(size: 11, weight: .medium, design: .monospaced))
            .foregroundColor(foreground)
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(background)
            .clipShape(RoundedRectangle(cornerRadius: 6))
            .overlay(RoundedRectangle(cornerRadius: 6).stroke(border, lineWidth: 1))
    }
}

private struct AboutChipFlowLayout: Layout {
    var horizontalSpacing: CGFloat = 6
    var verticalSpacing: CGFloat = 6

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        var currentX: CGFloat = 0
        var currentY: CGFloat = 0
        var rowHeight: CGFloat = 0
        var usedWidth: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if currentX > 0 && currentX + size.width > maxWidth {
                currentX = 0
                currentY += rowHeight + verticalSpacing
                rowHeight = 0
            }
            usedWidth = max(usedWidth, currentX + size.width)
            currentX += size.width + horizontalSpacing
            rowHeight = max(rowHeight, size.height)
        }

        return CGSize(
            width: proposal.width ?? usedWidth,
            height: currentY + rowHeight
        )
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var currentX = bounds.minX
        var currentY = bounds.minY
        var rowHeight: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if currentX > bounds.minX && currentX + size.width > bounds.maxX {
                currentX = bounds.minX
                currentY += rowHeight + verticalSpacing
                rowHeight = 0
            }
            subview.place(
                at: CGPoint(x: currentX, y: currentY),
                proposal: ProposedViewSize(size)
            )
            currentX += size.width + horizontalSpacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}

private struct AboutInfoRow: View {
    let label: String
    let value: String
    let colors: Ext4Palette
    let monospaced: Bool
    var emphasized: Bool = false

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(label)
                .font(.system(size: 12))
                .foregroundColor(colors.textMuted)
                .lineLimit(1)
            Spacer()
            Text(value)
                .font(monospaced ? .system(size: 11, design: .monospaced) : .system(size: 12, weight: emphasized ? .semibold : .regular))
                .foregroundColor(emphasized ? colors.textPrimary : colors.textSecondary)
                .multilineTextAlignment(.trailing)
                .lineLimit(2)
        }
    }
}
