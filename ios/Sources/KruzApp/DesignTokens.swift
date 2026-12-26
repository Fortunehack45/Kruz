import SwiftUI

enum KruzThemeMode: String, CaseIterable, Identifiable {
    case dark = "Black"
    case oled = "Dim"
    case light = "Light"
    var id: String { rawValue }
}

struct KruzPalette {
    let bgOuter: Color
    let bgCanvas: Color
    let bgSubtle: Color
    let bgHover: Color
    let bgCard: Color
    let inkPrimary: Color
    let inkSecondary: Color
    let inkMuted: Color
    let borderHairline: Color
    let borderStrong: Color
    let brand: Color
    let btnSolidBg: Color
    let btnSolidInk: Color
    let emerald: Color
    let emeraldBg: Color
    let coral: Color
    let amber: Color
    let amberBg: Color
    let crimson: Color
    let crimsonBg: Color
    let upvote: Color
    let upvoteBg: Color
    let downvote: Color
    let downvoteBg: Color
    let vibePurple: Color
    let vibePurpleBg: Color
    let bubbleMine: Color
    let bubbleMineInk: Color
    let sheetBg: Color
    let railBg: Color
    let chatSheetBg: Color
    let chatInputBg: Color
    let chatCardBg: Color
}

enum DesignTokens {
    static let brandName = "Kruz"
    static let wordmark = "kruz"
    static let defaultCampus = "UNILAG"
    static let currencySymbol = "KZ"
    static let campuses = ["UNILAG", "UI", "OAU", "UNN", "ABU", "FUTA", "Covenant", "LASU", "UNIBEN", "Babcock"]

    static let topBarHeight: CGFloat = 56
    static let bottomBarHeight: CGFloat = 60
    static let radiusSm: CGFloat = 8
    static let radiusMd: CGFloat = 10
    static let radiusLg: CGFloat = 14
    static let radiusXl: CGFloat = 20

    static let dark = KruzPalette(
        bgOuter: Color(hex: 0x050507),
        bgCanvas: Color(hex: 0x0C0C0E),
        bgSubtle: Color(hex: 0x151518),
        bgHover: Color(hex: 0x1A1A1F),
        bgCard: Color(hex: 0x1E1E23),
        inkPrimary: Color(hex: 0xF4F4F6),
        inkSecondary: Color(hex: 0x9A9AA3),
        inkMuted: Color(hex: 0x6E6E78),
        borderHairline: Color.white.opacity(0.065),
        borderStrong: Color.white.opacity(0.13),
        brand: Color(hex: 0xFF5A36),
        btnSolidBg: Color(hex: 0xF4F4F6),
        btnSolidInk: Color(hex: 0x0C0C0E),
        emerald: Color(hex: 0x22C55E),
        emeraldBg: Color(hex: 0x22C55E).opacity(0.12),
        coral: Color(hex: 0xFF5A36),
        amber: Color(hex: 0xFF9F0A),
        amberBg: Color(hex: 0xFF9F0A).opacity(0.12),
        crimson: Color(hex: 0xFF453A),
        crimsonBg: Color(hex: 0xFF453A).opacity(0.12),
        upvote: Color(hex: 0xFF5A36),
        upvoteBg: Color(hex: 0xFF5A36).opacity(0.15),
        downvote: Color(hex: 0x818CF8),
        downvoteBg: Color(hex: 0x818CF8).opacity(0.15),
        vibePurple: Color(hex: 0x818CF8),
        vibePurpleBg: Color(hex: 0x161E36),
        bubbleMine: Color(hex: 0xFF5A36),
        bubbleMineInk: .white,
        sheetBg: Color(hex: 0x151518),
        railBg: Color(hex: 0x08080A),
        chatSheetBg: Color(hex: 0x121216),
        chatInputBg: Color(hex: 0x1B1B22),
        chatCardBg: Color(hex: 0x18181E)
    )

    static let oled = KruzPalette(
        bgOuter: Color(hex: 0x0A0D12),
        bgCanvas: Color(hex: 0x12151C),
        bgSubtle: Color(hex: 0x1A1E28),
        bgHover: Color(hex: 0x1E222E),
        bgCard: Color(hex: 0x232836),
        inkPrimary: Color(hex: 0xF4F4F6),
        inkSecondary: Color(hex: 0x98A0B0),
        inkMuted: Color(hex: 0x6C7485),
        borderHairline: Color.white.opacity(0.065),
        borderStrong: Color.white.opacity(0.13),
        brand: Color(hex: 0xFF5A36),
        btnSolidBg: Color(hex: 0xF4F4F6),
        btnSolidInk: Color(hex: 0x12151C),
        emerald: Color(hex: 0x22C55E),
        emeraldBg: Color(hex: 0x22C55E).opacity(0.14),
        coral: Color(hex: 0xFF5A36),
        amber: Color(hex: 0xFF9F0A),
        amberBg: Color(hex: 0xFF9F0A).opacity(0.14),
        crimson: Color(hex: 0xFF453A),
        crimsonBg: Color(hex: 0xFF453A).opacity(0.14),
        upvote: Color(hex: 0xFF5A36),
        upvoteBg: Color(hex: 0xFF5A36).opacity(0.15),
        downvote: Color(hex: 0x818CF8),
        downvoteBg: Color(hex: 0x818CF8).opacity(0.15),
        vibePurple: Color(hex: 0x818CF8),
        vibePurpleBg: Color(hex: 0x1A2636),
        bubbleMine: Color(hex: 0xFF5A36),
        bubbleMineInk: .white,
        sheetBg: Color(hex: 0x1A1E28),
        railBg: Color(hex: 0x0D1016),
        chatSheetBg: Color(hex: 0x171B24),
        chatInputBg: Color(hex: 0x212633),
        chatCardBg: Color(hex: 0x1F2430)
    )

    static let light = KruzPalette(
        bgOuter: Color(hex: 0xE8E8EC),
        bgCanvas: Color(hex: 0xF5F5F7),
        bgSubtle: .white,
        bgHover: Color(hex: 0xF0F0F3),
        bgCard: Color(hex: 0xECECEF),
        inkPrimary: Color(hex: 0x111114),
        inkSecondary: Color(hex: 0x5C5C66),
        inkMuted: Color(hex: 0x7C7C86),
        borderHairline: Color(hex: 0x0F1419).opacity(0.07),
        borderStrong: Color(hex: 0x0F1419).opacity(0.14),
        brand: Color(hex: 0xFF5A36),
        btnSolidBg: Color(hex: 0x111114),
        btnSolidInk: .white,
        emerald: Color(hex: 0x22C55E),
        emeraldBg: Color(hex: 0x22C55E).opacity(0.12),
        coral: Color(hex: 0xFF5A36),
        amber: Color(hex: 0xFF9F0A),
        amberBg: Color(hex: 0xFF9F0A).opacity(0.12),
        crimson: Color(hex: 0xFF453A),
        crimsonBg: Color(hex: 0xFF453A).opacity(0.12),
        upvote: Color(hex: 0xFF5A36),
        upvoteBg: Color(hex: 0xFF5A36).opacity(0.15),
        downvote: Color(hex: 0x818CF8),
        downvoteBg: Color(hex: 0x818CF8).opacity(0.15),
        vibePurple: Color(hex: 0x4F6EF7),
        vibePurpleBg: Color(hex: 0xEEF2FF),
        bubbleMine: Color(hex: 0xFF5A36),
        bubbleMineInk: .white,
        sheetBg: .white,
        railBg: Color(hex: 0xE8E9EF),
        chatSheetBg: .white,
        chatInputBg: Color(hex: 0xF1F2F6),
        chatCardBg: Color(hex: 0xF4F5F8)
    )

    static func palette(for mode: KruzThemeMode) -> KruzPalette {
        switch mode {
        case .dark: return dark
        case .oled: return oled
        case .light: return light
        }
    }
}

extension Color {
    init(hex: UInt32) {
        let r = Double((hex >> 16) & 0xFF) / 255
        let g = Double((hex >> 8) & 0xFF) / 255
        let b = Double(hex & 0xFF) / 255
        self.init(red: r, green: g, blue: b)
    }
}
