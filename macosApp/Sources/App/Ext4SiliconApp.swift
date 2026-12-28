import AppKit
import SwiftUI

enum WindowID {
    static let main = "main"
    static let setup = "setup"
    static let luks = "luks"
    static let macAdmin = "mac-admin"
    static let fullDiskAccess = "full-disk-access"
    static let about = "about"
}

@main
struct Ext4SiliconSwiftUIApp: App {
    @NSApplicationDelegateAdaptor(Ext4SiliconAppDelegate.self) private var appDelegate
    @StateObject private var vm = DetectionViewModel()

    var body: some Scene {
        Window(AppInfo.name, id: WindowID.main) {
            DetectionScreen(vm: vm)
                .preferredColorScheme(vm.themeMode == .dark ? .dark : .light)
                .frame(minWidth: 920, minHeight: 620)
        }
        .defaultSize(width: 1100, height: 700)
        .defaultPosition(.center)
        .commands {
            Ext4SiliconMenuCommands(vm: vm)
        }
    }
}

private struct Ext4SiliconMenuCommands: Commands {
    @ObservedObject var vm: DetectionViewModel

    var body: some Commands {
        // Native macOS "About Ext4Silicon" under the Ext4Silicon app menu
        CommandGroup(replacing: .appInfo) {
            Button(vm.strings.aboutDialogTitle) {
                vm.openAboutDialog()
            }
        }

        // Environment setup shortcut under Ext4Silicon menu (⌘,)
        CommandGroup(replacing: .appSettings) {
            Button(vm.strings.setupDialogTitle + "…") {
                vm.openAlpineSetupDialog()
            }
            .keyboardShortcut(",", modifiers: .command)
        }

        // Remove the macOS "Services" submenu
        CommandGroup(replacing: .systemServices) {}

        // Clean File menu: Scan Disks (⌘R)
        CommandGroup(replacing: .newItem) {
            Button(vm.strings.actionScanDisks) {
                vm.scanDisks()
            }
            .keyboardShortcut("r", modifiers: .command)
            .disabled(vm.isScanningDisks)
        }

        // View menu: Toggle Light/Dark Theme (⌘⇧T)
        CommandGroup(replacing: .toolbar) {
            Button(vm.themeMode == .dark ? vm.strings.tooltipSwitchToLightTheme : vm.strings.tooltipSwitchToDarkTheme) {
                vm.toggleThemeMode()
            }
            .keyboardShortcut("t", modifiers: [.command, .shift])
        }

        // Native Language Selector Menu in macOS Menu Bar
        CommandMenu(vm.strings.tooltipSelectLanguage) {
            ForEach(AppLanguage.allCases) { lang in
                Button {
                    vm.selectLanguage(lang)
                } label: {
                    if lang == vm.language {
                        Label("\(lang.shortCode) — \(lang.nativeName)", systemImage: "checkmark")
                    } else {
                        Text("\(lang.shortCode) — \(lang.nativeName)")
                    }
                }
            }
        }
    }
}
