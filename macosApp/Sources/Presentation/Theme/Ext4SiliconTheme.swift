import SwiftUI

struct Ext4Palette {
    let background: Color
    let surface: Color
    let surfaceElevated: Color
    let logBackground: Color
    let border: Color
    let primary: Color
    let primaryContainer: Color
    let success: Color
    let successContainer: Color
    let warning: Color
    let warningContainer: Color
    let error: Color
    let errorContainer: Color
    let textPrimary: Color
    let textSecondary: Color
    let textMuted: Color

    static let dark = Ext4Palette(
        background: Color(hex: 0x0E1117),
        surface: Color(hex: 0x161B25),
        surfaceElevated: Color(hex: 0x1D2330),
        logBackground: Color(hex: 0x0A0D12),
        border: Color(hex: 0x283042),
        primary: Color(hex: 0x3B82F6),
        primaryContainer: Color(hex: 0x132645),
        success: Color(hex: 0x22C55E),
        successContainer: Color(hex: 0x102A1B),
        warning: Color(hex: 0xF59E0B),
        warningContainer: Color(hex: 0x2B2110),
        error: Color(hex: 0xEF4444),
        errorContainer: Color(hex: 0x2C1416),
        textPrimary: Color(hex: 0xF1F5F9),
        textSecondary: Color(hex: 0x94A3B8),
        textMuted: Color(hex: 0x64748B)
    )

    static let light = Ext4Palette(
        background: Color(hex: 0xF3F6FA),
        surface: Color(hex: 0xFFFFFF),
        surfaceElevated: Color(hex: 0xF1F5F9),
        logBackground: Color(hex: 0xF8FAFC),
        border: Color(hex: 0xD8E0EC),
        primary: Color(hex: 0x2563EB),
        primaryContainer: Color(hex: 0xDBEAFE),
        success: Color(hex: 0x15803D),
        successContainer: Color(hex: 0xDCFCE7),
        warning: Color(hex: 0xD97706),
        warningContainer: Color(hex: 0xFEF3C7),
        error: Color(hex: 0xDC2626),
        errorContainer: Color(hex: 0xFEE2E2),
        textPrimary: Color(hex: 0x0F172A),
        textSecondary: Color(hex: 0x475569),
        textMuted: Color(hex: 0x64748B)
    )

    static func forMode(_ mode: AppThemeMode) -> Ext4Palette {
        mode == .dark ? .dark : .light
    }
}

extension Color {
    init(hex: UInt32) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(red: r, green: g, blue: b)
    }
}
