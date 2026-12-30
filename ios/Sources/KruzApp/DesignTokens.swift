import SwiftUI

enum KruzThemeMode: String, CaseIterable, Identifiable {
    case dark = "Black"
    case oled = "Dim"
    case light = "Light"
    var id: String { rawValue }
}

struct KruzPalette: Equatable {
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
    let tiktokRed: Color
    let tiktokGold: Color
    let spacesPurple: Color
    let amber: Color
    let amberBg: Color
    let crimson: Color
    let crimsonBg: Color
    let redditCanvas: Color
    let redditPill: Color
    let redditBorder: Color
    let redditJoin: Color
    let redditRail: Color
    let upvote: Color
    let upvoteBg: Color
    let downvote: Color
    let downvoteBg: Color
    let vibePurple: Color
    let vibePurpleBg: Color
    let bubbleMine: Color
    let bubbleMineInk: Color
    let sheetBg: Color
    let isDark: Bool
    let railBg: Color
    let chatSheetBg: Color
    let chatInputBg: Color
    let chatCardBg: Color
}

enum DesignTokens {
    static let brandName = "Kruz"
    static let wordmark = "kruz"
    static let defaultCampus = "UNILAG"
    static let currencySymbol = "₦"
    static let campuses = ["UNILAG", "UI", "OAU", "UNN", "ABU", "FUTA", "Covenant", "LASU", "UNIBEN", "Babcock"]

    static let topBarHeight: CGFloat = 56
    static let bottomBarHeight: CGFloat = 60
    static let radiusSm: CGFloat = 8
    static let radiusMd: CGFloat = 12
    static let radiusLg: CGFloat = 16
    static let radiusXl: CGFloat = 20

    static let dark = KruzPalette(
        bgOuter: Color(hex: 0x0C0C0E),
        bgCanvas: Color(hex: 0x0C0C0E),
        bgSubtle: Color(hex: 0x151518),
        bgHover: Color(hex: 0x19191D),
        bgCard: Color(hex: 0x1E1E23),
        inkPrimary: Color(hex: 0xF4F4F6),
        inkSecondary: Color(hex: 0xA0A0AB),
        inkMuted: Color(hex: 0x72727E),
        borderHairline: Color.white.opacity(0.08),
        borderStrong: Color.white.opacity(0.14),
        brand: Color(hex: 0xFF5A36),
        btnSolidBg: Color(hex: 0xF4F4F6),
        btnSolidInk: Color(hex: 0x0C0C0E),
        emerald: Color(hex: 0x22C55E),
        emeraldBg: Color(hex: 0x22C55E).opacity(0.13),
        coral: Color(hex: 0xFF5A36),
        tiktokRed: Color(hex: 0xFF5A36),
        tiktokGold: Color(hex: 0xFBBF24),
        spacesPurple: Color(hex: 0xFF5A36),
        amber: Color(hex: 0xF59E0B),
        amberBg: Color(hex: 0xF59E0B).opacity(0.13),
        crimson: Color(hex: 0xEF4444),
        crimsonBg: Color(hex: 0xEF4444).opacity(0.13),
        redditCanvas: Color(hex: 0x0C0C0E),
        redditPill: Color(hex: 0x1E1E23),
        redditBorder: Color.white.opacity(0.08),
        redditJoin: Color(hex: 0x1E1E23),
        redditRail: Color.white.opacity(0.16),
        upvote: Color(hex: 0xFF5A36),
        upvoteBg: Color(hex: 0xFF5A36).opacity(0.16),
        downvote: Color(hex: 0x818CF8),
        downvoteBg: Color(hex: 0x818CF8).opacity(0.16),
        vibePurple: Color(hex: 0x818CF8),
        vibePurpleBg: Color(hex: 0x1C1C28),
        bubbleMine: Color(hex: 0xFF5A36),
        bubbleMineInk: .white,
        sheetBg: Color(hex: 0x151518),
        isDark: true,
        railBg: Color(hex: 0x08080A),
        chatSheetBg: Color(hex: 0x121216),
        chatInputBg: Color(hex: 0x1B1B22),
        chatCardBg: Color(hex: 0x18181E)
    )

    static let oled = KruzPalette(
        bgOuter: Color(hex: 0x12151C),
        bgCanvas: Color(hex: 0x12151C),
        bgSubtle: Color(hex: 0x1A1E28),
        bgHover: Color(hex: 0x1F2430),
        bgCard: Color(hex: 0x232836),
        inkPrimary: Color(hex: 0xF4F6FA),
        inkSecondary: Color(hex: 0x9AA3B5),
        inkMuted: Color(hex: 0x6F7A90),
        borderHairline: Color.white.opacity(0.08),
        borderStrong: Color.white.opacity(0.14),
        brand: Color(hex: 0xFF5A36),
        btnSolidBg: Color(hex: 0xF4F6FA),
        btnSolidInk: Color(hex: 0x12151C),
        emerald: Color(hex: 0x22C55E),
        emeraldBg: Color(hex: 0x22C55E).opacity(0.14),
        coral: Color(hex: 0xFF5A36),
        tiktokRed: Color(hex: 0xFF5A36),
        tiktokGold: Color(hex: 0xFBBF24),
        spacesPurple: Color(hex: 0xFF5A36),
        amber: Color(hex: 0xF59E0B),
        amberBg: Color(hex: 0xF59E0B).opacity(0.14),
        crimson: Color(hex: 0xEF4444),
        crimsonBg: Color(hex: 0xEF4444).opacity(0.14),
        redditCanvas: Color(hex: 0x12151C),
        redditPill: Color(hex: 0x232836),
        redditBorder: Color.white.opacity(0.08),
        redditJoin: Color(hex: 0x232836),
        redditRail: Color.white.opacity(0.16),
        upvote: Color(hex: 0xFF5A36),
        upvoteBg: Color(hex: 0xFF5A36).opacity(0.16),
        downvote: Color(hex: 0x818CF8),
        downvoteBg: Color(hex: 0x818CF8).opacity(0.16),
        vibePurple: Color(hex: 0x818CF8),
        vibePurpleBg: Color(hex: 0x1F2434),
        bubbleMine: Color(hex: 0xFF5A36),
        bubbleMineInk: .white,
        sheetBg: Color(hex: 0x1A1E28),
        isDark: true,
        railBg: Color(hex: 0x0D1016),
        chatSheetBg: Color(hex: 0x171B24),
        chatInputBg: Color(hex: 0x212633),
        chatCardBg: Color(hex: 0x1F2430)
    )

    static let light = KruzPalette(
        bgOuter: Color(hex: 0xF5F5F7),
        bgCanvas: Color(hex: 0xF5F5F7),
        bgSubtle: .white,
        bgHover: Color(hex: 0xF0F0F3),
        bgCard: Color(hex: 0xECECEF),
        inkPrimary: Color(hex: 0x121216),
        inkSecondary: Color(hex: 0x5A5A66),
        inkMuted: Color(hex: 0x7B7B88),
        borderHairline: Color.black.opacity(0.07),
        borderStrong: Color.black.opacity(0.13),
        brand: Color(hex: 0xFF5A36),
        btnSolidBg: Color(hex: 0x121216),
        btnSolidInk: .white,
        emerald: Color(hex: 0x16A34A),
        emeraldBg: Color(hex: 0x16A34A).opacity(0.12),
        coral: Color(hex: 0xFF5A36),
        tiktokRed: Color(hex: 0xFF5A36),
        tiktokGold: Color(hex: 0xD97706),
        spacesPurple: Color(hex: 0xFF5A36),
        amber: Color(hex: 0xD97706),
        amberBg: Color(hex: 0xD97706).opacity(0.12),
        crimson: Color(hex: 0xDC2626),
        crimsonBg: Color(hex: 0xDC2626).opacity(0.12),
        redditCanvas: Color(hex: 0xF5F5F7),
        redditPill: Color(hex: 0xECECEF),
        redditBorder: Color.black.opacity(0.07),
        redditJoin: Color(hex: 0xECECEF),
        redditRail: Color(hex: 0x0F1419).opacity(0.14),
        upvote: Color(hex: 0xFF5A36),
        upvoteBg: Color(hex: 0xFF5A36).opacity(0.14),
        downvote: Color(hex: 0x6366F1),
        downvoteBg: Color(hex: 0x6366F1).opacity(0.14),
        vibePurple: Color(hex: 0x6366F1),
        vibePurpleBg: Color(hex: 0xEEF2FF),
        bubbleMine: Color(hex: 0xFF5A36),
        bubbleMineInk: .white,
        sheetBg: .white,
        isDark: false,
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

    init?(hexString: String?) {
        guard let raw = hexString?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else { return nil }
        let cleaned = raw.hasPrefix("#") ? String(raw.dropFirst()) : raw
        guard let val = UInt32(cleaned, radix: 16), cleaned.count == 6 || cleaned.count == 8 else { return nil }
        if cleaned.count == 8 {
            let a = Double((val >> 24) & 0xFF) / 255
            let r = Double((val >> 16) & 0xFF) / 255
            let g = Double((val >> 8) & 0xFF) / 255
            let b = Double(val & 0xFF) / 255
            self.init(red: r, green: g, blue: b, opacity: a)
        } else {
            self.init(hex: val)
        }
    }
}
