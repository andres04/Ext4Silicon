import SwiftUI

struct ActivityLogCardView: View {
    @ObservedObject var vm: DetectionViewModel

    private var colors: Ext4Palette { vm.palette }
    private var strings: AppStrings { vm.strings }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Image(systemName: "terminal.fill")
                    .foregroundColor(colors.primary)
                    .font(.system(size: 14))
                Text(strings.activityLogTitle)
                    .font(.system(size: 15, weight: .bold))
                    .foregroundColor(colors.textPrimary)
                Spacer()
                Button(action: { vm.copyLogsToClipboard() }) {
                    HStack(spacing: 4) {
                        Image(systemName: "doc.on.doc")
                        Text(strings.actionCopy)
                    }
                    .font(.system(size: 11, weight: .medium))
                    .foregroundColor(colors.primary)
                }
                .buttonStyle(.plain)

                Button(action: { vm.clearLogs() }) {
                    HStack(spacing: 4) {
                        Image(systemName: "trash")
                        Text(strings.actionClear)
                    }
                    .font(.system(size: 11, weight: .medium))
                    .foregroundColor(colors.textSecondary)
                }
                .buttonStyle(.plain)
            }

            ScrollViewReader { proxy in
                ScrollView(.vertical, showsIndicators: true) {
                    LazyVStack(alignment: .leading, spacing: 5) {
                        ForEach(vm.logs) { entry in
                            HStack(alignment: .top, spacing: 6) {
                                Text(entry.timestamp)
                                    .font(.system(size: 11, design: .monospaced))
                                    .foregroundColor(colors.textMuted)
                                Text(entry.message)
                                    .font(.system(size: 11, design: .monospaced))
                                    .foregroundColor(logColor(entry.level))
                                    .textSelection(.enabled)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                            .id(entry.id)
                        }
                    }
                    .padding(10)
                }
                .background(colors.logBackground)
                .clipShape(RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(colors.border, lineWidth: 1))
                .onChange(of: vm.logs.count) { _, _ in
                    if let last = vm.logs.last {
                        withAnimation(.easeOut(duration: 0.15)) {
                            proxy.scrollTo(last.id, anchor: .bottom)
                        }
                    }
                }
            }
        }
        .padding(16)
        .background(colors.surface)
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(colors.border, lineWidth: 1))
    }

    private func logColor(_ level: LogLevel) -> Color {
        switch level {
        case .info: colors.textSecondary
        case .success: colors.success
        case .warning: colors.warning
        case .error: colors.error
        }
    }
}
