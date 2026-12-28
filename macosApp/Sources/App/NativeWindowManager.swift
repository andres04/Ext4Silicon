import AppKit
import SwiftUI

/// Custom NSWindow subclass that supports standard ⌘C/⌘V/⌘X/⌘A text editing shortcuts
/// even when the top-level "Edit" menu is hidden from the macOS menu bar, plus Esc / ⌘W to close.
final class NativeDialogWindow: NSWindow {
    override func performKeyEquivalent(with event: NSEvent) -> Bool {
        let flags = event.modifierFlags.intersection(.deviceIndependentFlagsMask)
        if flags == .command, let chars = event.charactersIgnoringModifiers?.lowercased() {
            switch chars {
            case "v": if NSApp.sendAction(#selector(NSText.paste(_:)), to: nil, from: self) { return true }
            case "c": if NSApp.sendAction(#selector(NSText.copy(_:)), to: nil, from: self) { return true }
            case "x": if NSApp.sendAction(#selector(NSText.cut(_:)), to: nil, from: self) { return true }
            case "a": if NSApp.sendAction(#selector(NSText.selectAll(_:)), to: nil, from: self) { return true }
            case "w":
                performClose(nil)
                return true
            default: break
            }
        }
        return super.performKeyEquivalent(with: event)
    }

    override func cancelOperation(_ sender: Any?) {
        performClose(nil)
    }
}

/// Observes `DetectionViewModel` inside each secondary native window so theme switching updates
/// SwiftUI's `preferredColorScheme` live while the dialog window is open.
private struct NativeDialogHostRoot<Content: View>: View {
    @ObservedObject var vm: DetectionViewModel
    let content: Content

    var body: some View {
        content
            .preferredColorScheme(vm.themeMode == .dark ? .dark : .light)
    }
}

@MainActor
final class NativeWindowManager: NSObject, NSWindowDelegate {
    static let shared = NativeWindowManager()

    private var windows: [String: NSWindow] = [:]
    private var closeHandlers: [String: () -> Void] = [:]

    func show<Content: View>(
        id: String,
        title: String,
        vm: DetectionViewModel,
        preferredWidth: CGFloat = 480,
        minHeight: CGFloat = 240,
        content: Content,
        onClose: @escaping () -> Void
    ) {
        // Defer outside SwiftUI's active AttributeGraph transaction to prevent
        // re-entrant layout lockups when opening an NSHostingController window.
        DispatchQueue.main.async { [weak self] in
            self?.presentWindow(
                id: id,
                title: title,
                vm: vm,
                preferredWidth: preferredWidth,
                minHeight: minHeight,
                content: content,
                onClose: onClose
            )
        }
    }

    @discardableResult
    func bringToFrontIfOpen(id: String) -> Bool {
        guard let existing = windows[id] else { return false }
        DispatchQueue.main.async {
            existing.makeKeyAndOrderFront(nil)
            NSApp.activate(ignoringOtherApps: true)
        }
        return true
    }

    private func presentWindow<Content: View>(
        id: String,
        title: String,
        vm: DetectionViewModel,
        preferredWidth: CGFloat,
        minHeight: CGFloat,
        content: Content,
        onClose: @escaping () -> Void
    ) {
        let appearance = NSAppearance(named: vm.themeMode == .dark ? .darkAqua : .aqua)

        if let existing = windows[id] {
            existing.title = title
            existing.appearance = appearance
            existing.makeKeyAndOrderFront(nil)
            NSApp.activate(ignoringOtherApps: true)
            return
        }

        let host = NSHostingController(rootView: NativeDialogHostRoot(vm: vm, content: content))
        // CRITICAL: Disable automatic preferredContentSize/intrinsicContentSize constraints!
        // On macOS, `sizingOptions = .preferredContentSize` causes an infinite Auto Layout
        // `updateViewConstraints` feedback loop -> NSGenericException / SIGTRAP crash when
        // hosting views with resizable images or multiline wrapped text.
        host.sizingOptions = []

        let measured = host.sizeThatFits(in: CGSize(width: preferredWidth, height: 760))
        let contentSize = NSSize(
            width: max(preferredWidth, min(ceil(measured.width), 640)),
            height: max(minHeight, min(ceil(measured.height), 720))
        )

        let window = NativeDialogWindow(
            contentRect: NSRect(origin: .zero, size: contentSize),
            styleMask: [.titled, .closable],
            backing: .buffered,
            defer: false
        )
        window.title = title
        window.contentViewController = host
        window.setContentSize(contentSize)
        window.isReleasedWhenClosed = false
        window.isExcludedFromWindowsMenu = true
        window.appearance = appearance
        window.delegate = self
        window.center()

        windows[id] = window
        closeHandlers[id] = onClose

        window.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)
    }

    func close(id: String) {
        DispatchQueue.main.async { [weak self] in
            guard let self, let window = self.windows.removeValue(forKey: id) else { return }
            self.closeHandlers.removeValue(forKey: id)
            window.delegate = nil
            window.close()
        }
    }

    func updateAppearance(themeMode: AppThemeMode) {
        let appearance = NSAppearance(named: themeMode == .dark ? .darkAqua : .aqua)
        for window in windows.values {
            window.appearance = appearance
        }
    }

    func updateTitles(strings: AppStrings) {
        windows[WindowID.setup]?.title = strings.setupDialogTitle
        windows[WindowID.luks]?.title = strings.luksDialogTitle
        windows[WindowID.macAdmin]?.title = strings.macAdminDialogTitle
        windows[WindowID.fullDiskAccess]?.title = strings.fdaDialogTitle
        windows[WindowID.about]?.title = strings.aboutDialogTitle
    }

    func windowWillClose(_ notification: Notification) {
        guard let closing = notification.object as? NSWindow else { return }
        guard let entry = windows.first(where: { $0.value === closing }) else { return }
        let id = entry.key
        windows.removeValue(forKey: id)
        let handler = closeHandlers.removeValue(forKey: id)
        DispatchQueue.main.async {
            handler?()
        }
    }
}

/// AppDelegate that hides unused macOS menus (Edit, Window, Help, Services) safely using `isHidden = true`.
/// CRITICAL: Never call `NSMenu.removeItem(...)` on SwiftUI's `NSApp.mainMenu` — SwiftUI caches item
/// indices internally and throws `NSInternalInconsistencyException` in `-[NSMenu insertItem:atIndex:]`
/// during `GraphHost.flushTransactions()` whenever the item count changes.
final class Ext4SiliconAppDelegate: NSObject, NSApplicationDelegate {
    private var menuObserver: NSObjectProtocol?
    private var scheduledHide = false

    func applicationDidFinishLaunching(_ notification: Notification) {
        scheduleHideUnusedMenus()
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.15) { [weak self] in
            self?.scheduleHideUnusedMenus()
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in
            self?.scheduleHideUnusedMenus()
        }
        if let mainMenu = NSApp.mainMenu {
            menuObserver = NotificationCenter.default.addObserver(
                forName: NSMenu.didAddItemNotification,
                object: mainMenu,
                queue: .main
            ) { [weak self] _ in
                self?.scheduleHideUnusedMenus()
            }
        }
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool {
        true
    }

    private func scheduleHideUnusedMenus() {
        guard !scheduledHide else { return }
        scheduledHide = true
        DispatchQueue.main.async { [weak self] in
            self?.scheduledHide = false
            self?.hideUnusedMenus()
        }
    }

    private func hideUnusedMenus() {
        guard let mainMenu = NSApp.mainMenu else { return }

        // 1. Hide Edit, Window, and Help top-level menus WITHOUT removing them from mainMenu.items
        let titlesToHide: Set<String> = [
            "Edit", "Edición", "Édition", "Bearbeiten", "Editar", "Modifica", "編集", "편집", "编辑",
            "Window", "Ventana", "Fenêtre", "Fenster", "Janela", "Finestra", "ウインドウ", "윈도우", "窗口",
            "Help", "Ayuda", "Aide", "Hilfe", "Ajuda", "Aiuto", "ヘルプ", "도움말", "帮助",
        ]
        for item in mainMenu.items {
            if titlesToHide.contains(item.title) || titlesToHide.contains(item.submenu?.title ?? "") {
                if !item.isHidden {
                    item.isHidden = true
                }
            }
        }

        // 2. Hide the macOS "Services" submenu inside the Ext4Silicon app menu WITHOUT removing it
        if let appSubmenu = mainMenu.items.first?.submenu {
            let serviceTitles: Set<String> = [
                "Services", "Servicios", "Dienste", "Serviços", "Servizi", "サービス", "서비스", "服务",
            ]
            for item in appSubmenu.items {
                if item.submenu === NSApp.servicesMenu || serviceTitles.contains(item.title) {
                    if !item.isHidden {
                        item.isHidden = true
                    }
                }
            }
            // Hide consecutive separators left adjacent to the hidden Services item
            var lastVisibleWasSeparator = false
            for item in appSubmenu.items where !item.isHidden {
                if item.isSeparatorItem {
                    if lastVisibleWasSeparator {
                        item.isHidden = true
                    }
                    lastVisibleWasSeparator = true
                } else {
                    lastVisibleWasSeparator = false
                }
            }
        }
    }
}
