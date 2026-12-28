import SwiftUI

public struct KruzRimPalette {
    public let stops: [Color]
    public let label: String
    public let accent: Color

    public static func forRim(_ rim: String) -> KruzRimPalette {
        switch rim.lowercased() {
        case "steel":
            return KruzRimPalette(
                stops: [Color(hex: 0x6B7280), Color(hex: 0xD1D5DB), Color(hex: 0x4B5563), Color(hex: 0x9CA3AF), Color(hex: 0x374151)],
                label: "Steel",
                accent: Color(hex: 0x94A3B8)
            )
        case "bronze":
            return KruzRimPalette(
                stops: [Color(hex: 0x8C5A32), Color(hex: 0xE2B487), Color(hex: 0x633C1D), Color(hex: 0xC9925F), Color(hex: 0x4A2C14)],
                label: "Bronze",
                accent: Color(hex: 0xD49A6A)
            )
        case "silver":
            return KruzRimPalette(
                stops: [Color(hex: 0x8A94A6), Color(hex: 0xF1F5F9), Color(hex: 0x64748B), Color(hex: 0xCBD5E1), Color(hex: 0x475569)],
                label: "Silver",
                accent: Color(hex: 0xCBD5E1)
            )
        case "gold":
            return KruzRimPalette(
                stops: [Color(hex: 0xB57E1A), Color(hex: 0xFCE493), Color(hex: 0x8C5B0B), Color(hex: 0xF0C04E), Color(hex: 0x6B4306)],
                label: "Gold",
                accent: Color(hex: 0xF2C14E)
            )
        case "obsidian":
            return KruzRimPalette(
                stops: [Color(hex: 0x181B22), Color(hex: 0x475569), Color(hex: 0x0B0D12), Color(hex: 0xFF6A2B), Color(hex: 0x14171D)],
                label: "Obsidian",
                accent: Color(hex: 0xFF6A2B)
            )
        default:
            return KruzRimPalette(
                stops: [Color(hex: 0x2B2F38), Color(hex: 0x434956), Color(hex: 0x21252C), Color(hex: 0x383E4A), Color(hex: 0x1B1E24)],
                label: "Locked",
                accent: Color(hex: 0x64748B)
            )
        }
    }

    public static func symbolName(for key: String) -> String {
        switch key.lowercased() {
        case "flame": return "flame.fill"
        case "spark", "star": return "sparkle"
        case "crown": return "crown.fill"
        case "pen": return "pencil.line"
        case "chat": return "bubble.left.fill"
        case "users": return "person.2.fill"
        case "camera", "reel": return "play.rectangle.fill"
        case "mic": return "mic.fill"
        case "bolt", "rocket": return "bolt.fill"
        case "heart": return "heart.fill"
        case "coin": return "nairasign.circle.fill"
        case "trophy": return "trophy.fill"
        case "shield", "check": return "checkmark.shield.fill"
        case "trend", "chart": return "chart.line.uptrend.xyaxis"
        case "compass", "campus": return "location.north.circle.fill"
        case "repeat": return "arrow.2.squarepath"
        case "globe", "eye": return "eye.fill"
        default: return "rosette"
        }
    }
}

public struct KruzAchievementMedal: View {
    public let emblemKey: String
    public let enamelTopHex: UInt32
    public let enamelBottomHex: UInt32
    public let rim: String
    public var size: CGFloat = 52
    public var unlocked: Bool = true
    public var tierLabel: String? = nil
    public var ringBg: Color = .black

    public var body: some View {
        let pal = unlocked ? KruzRimPalette.forRim(rim) : KruzRimPalette.forRim("locked")
        let topColor = unlocked ? Color(hex: enamelTopHex) : Color(hex: 0x242830)
        let botColor = unlocked ? Color(hex: enamelBottomHex) : Color(hex: 0x14171D)
        let innerRatio: CGFloat = 0.76
        let grooveRatio: CGFloat = 0.83

        ZStack(alignment: .bottomTrailing) {
            ZStack {
                Circle()
                    .fill(LinearGradient(colors: pal.stops, startPoint: .topLeading, endPoint: .bottomTrailing))
                    .frame(width: size, height: size)

                Circle()
                    .fill(Color.black.opacity(0.58))
                    .frame(width: size * grooveRatio, height: size * grooveRatio)

                Circle()
                    .fill(RadialGradient(colors: [topColor, botColor], center: UnitPoint(x: 0.5, y: 0.34), startRadius: 1, endRadius: size * 0.45))
                    .frame(width: size * innerRatio, height: size * innerRatio)

                Circle()
                    .stroke(Color.white.opacity(unlocked ? 0.28 : 0.08), style: StrokeStyle(lineWidth: max(0.8, size * 0.01), dash: [max(1.5, size * 0.022), max(2.8, size * 0.042)]))
                    .frame(width: size * 0.68, height: size * 0.68)

                Ellipse()
                    .fill(LinearGradient(colors: [Color.white.opacity(unlocked ? 0.22 : 0.06), Color.clear], startPoint: .top, endPoint: .bottom))
                    .frame(width: size * 0.56, height: size * 0.28)
                    .offset(y: -size * 0.16)

                Image(systemName: KruzRimPalette.symbolName(for: emblemKey))
                    .font(.system(size: size * 0.33, weight: .bold))
                    .foregroundColor(unlocked ? .white : Color(hex: 0x64748B))
                    .opacity(unlocked ? 1.0 : 0.52)
            }
            .frame(width: size, height: size)

            if let tierLabel, unlocked, size >= 34 {
                Text(tierLabel)
                    .font(.system(size: max(9, size * 0.17), weight: .heavy))
                    .foregroundColor(.white)
                    .padding(.horizontal, 5)
                    .padding(.vertical, 1)
                    .background(Capsule().fill(Color(hex: 0x111318)))
                    .overlay(Capsule().stroke(ringBg, lineWidth: 2))
                    .offset(x: 2, y: 1)
            }
        }
    }
}

public struct KruzAchievementMedalBack: View {
    public let name: String
    public let earnedDate: String
    public let rim: String
    public var size: CGFloat = 164

    public var body: some View {
        let pal = KruzRimPalette.forRim(rim)
        ZStack {
            Circle()
                .fill(LinearGradient(colors: pal.stops, startPoint: .topLeading, endPoint: .bottomTrailing))
                .frame(width: size, height: size)
            Circle()
                .fill(Color(hex: 0x111318))
                .frame(width: size * 0.83, height: size * 0.83)
            Circle()
                .stroke(Color.white.opacity(0.16), style: StrokeStyle(lineWidth: 1.1, dash: [2, 4]))
                .frame(width: size * 0.72, height: size * 0.72)
            VStack(spacing: 4) {
                Text("KRUZ")
                    .font(.system(size: max(9, size * 0.068), weight: .heavy))
                    .tracking(1.6)
                    .foregroundColor(pal.accent)
                Text(name)
                    .font(.system(size: max(10, size * 0.08), weight: .heavy))
                    .foregroundColor(.white)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                    .frame(maxWidth: size * 0.6)
                Text(earnedDate.isEmpty ? "Locked" : earnedDate)
                    .font(.system(size: max(9, size * 0.065), weight: .semibold))
                    .foregroundColor(Color.white.opacity(0.62))
            }
        }
        .frame(width: size, height: size)
    }
}

public struct ProfileAchievementsMinimalRow: View {
    public let palette: KruzPalette
    public let summary: KruzProfileAchievementsSummary
    public let onTap: () -> Void

    public var body: some View {
        let shown = Array(summary.pinned.prefix(4))
        Button(action: onTap) {
            HStack(spacing: 10) {
                HStack(spacing: -8) {
                    if shown.isEmpty {
                        KruzAchievementMedal(
                            emblemKey: "star",
                            enamelTopHex: 0x475569,
                            enamelBottomHex: 0x1E293B,
                            rim: "locked",
                            size: 24,
                            unlocked: false,
                            ringBg: palette.bgCanvas
                        )
                    } else {
                        ForEach(Array(shown.enumerated()), id: \.element.id) { idx, badge in
                            KruzAchievementMedal(
                                emblemKey: badge.emblemKey,
                                enamelTopHex: badge.enamelTopHex,
                                enamelBottomHex: badge.enamelBottomHex,
                                rim: badge.rim,
                                size: 24,
                                unlocked: true,
                                ringBg: palette.bgCanvas
                            )
                            .overlay(Circle().stroke(palette.bgCanvas, lineWidth: 2))
                            .zIndex(Double(shown.count - idx))
                        }
                    }
                }
                Text(summary.unlockedCount == 1 ? "1 achievement" : "\(summary.unlockedCount) achievements")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(palette.inkSecondary)
                    .lineLimit(1)
                Spacer()
                Image(systemName: "chevron.right")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(palette.inkMuted)
            }
            .frame(minHeight: 36)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
