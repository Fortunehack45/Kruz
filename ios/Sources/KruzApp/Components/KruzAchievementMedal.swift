import SwiftUI

public struct KruzRimPalette {
    public let stops: [Color]
    public let edgeDark: Color
    public let edgeLight: Color
    public let label: String
    public let accent: Color

    public static func forRim(_ rim: String) -> KruzRimPalette {
        switch rim.lowercased() {
        case "steel":
            return KruzRimPalette(
                stops: [Color(hex: 0xC2CAD6), Color(hex: 0x697282), Color(hex: 0xE0E6F0), Color(hex: 0x464E5B), Color(hex: 0x8E97A8), Color(hex: 0xC2CAD6)],
                edgeDark: Color(hex: 0x3D4552),
                edgeLight: Color(hex: 0xE2E8F2),
                label: "Common",
                accent: Color(hex: 0x94A3B8)
            )
        case "bronze":
            return KruzRimPalette(
                stops: [Color(hex: 0xF3CA9F), Color(hex: 0x9E5B2D), Color(hex: 0xFCE0C0), Color(hex: 0x623414), Color(hex: 0xC8834B), Color(hex: 0xF3CA9F)],
                edgeDark: Color(hex: 0x5A2F13),
                edgeLight: Color(hex: 0xF7D5B1),
                label: "Bronze",
                accent: Color(hex: 0xD49A6A)
            )
        case "silver":
            return KruzRimPalette(
                stops: [Color(hex: 0xF6F9FC), Color(hex: 0x8892A0), Color(hex: 0xFFFFFF), Color(hex: 0x535C69), Color(hex: 0xC9D2DC), Color(hex: 0xF6F9FC)],
                edgeDark: Color(hex: 0x47505C),
                edgeLight: Color(hex: 0xFFFFFF),
                label: "Silver",
                accent: Color(hex: 0xCBD5E1)
            )
        case "gold":
            return KruzRimPalette(
                stops: [Color(hex: 0xFFF3BC), Color(hex: 0xC48617), Color(hex: 0xFFF9DC), Color(hex: 0x7A4B05), Color(hex: 0xE7B644), Color(hex: 0xFFF3BC)],
                edgeDark: Color(hex: 0x6D4204),
                edgeLight: Color(hex: 0xFFF1B8),
                label: "Gold",
                accent: Color(hex: 0xF2C14E)
            )
        case "obsidian":
            return KruzRimPalette(
                stops: [Color(hex: 0xFFE4A3), Color(hex: 0xC87B2C), Color(hex: 0xFFF2C8), Color(hex: 0x5C360D), Color(hex: 0xE5AC4E), Color(hex: 0xFFE4A3)],
                edgeDark: Color(hex: 0x4B2B0A),
                edgeLight: Color(hex: 0xFFE9B2),
                label: "Legendary",
                accent: Color(hex: 0xF5B82E)
            )
        default:
            return KruzRimPalette(
                stops: [Color(hex: 0x434752), Color(hex: 0x23262E), Color(hex: 0x4F5461), Color(hex: 0x181A20), Color(hex: 0x343842), Color(hex: 0x434752)],
                edgeDark: Color(hex: 0x15171C),
                edgeLight: Color(hex: 0x5A606E),
                label: "Locked",
                accent: Color(hex: 0x64748B)
            )
        }
    }

    public static func symbolName(for key: String) -> String {
        switch key.lowercased() {
        case "flame", "streak": return "flame.fill"
        case "spark", "star", "viral": return "star.fill"
        case "crown": return "crown.fill"
        case "pen": return "pencil.line"
        case "chat": return "bubble.left.fill"
        case "users", "squad", "users_plus": return "person.2.fill"
        case "freshman": return "person.fill"
        case "camera", "reel": return "camera.fill"
        case "mic": return "mic.fill"
        case "bolt", "rocket": return "bolt.fill"
        case "heart": return "heart.fill"
        case "coin": return "nairasign.circle.fill"
        case "trophy": return "trophy.fill"
        case "shield", "check", "verified", "shield_check": return "checkmark.shield.fill"
        case "trend", "chart": return "chart.line.uptrend.xyaxis"
        case "compass", "campus": return "location.north.circle.fill"
        case "repeat": return "arrow.2.squarepath"
        case "globe", "eye": return "eye.fill"
        default: return "star.fill"
        }
    }
}

private func blendHex(_ a: UInt32, _ b: UInt32, ratioB: Double) -> Color {
    let t = max(0, min(1, ratioB))
    let inv = 1.0 - t
    let ar = Double((a >> 16) & 0xFF) / 255.0
    let ag = Double((a >> 8) & 0xFF) / 255.0
    let ab = Double(a & 0xFF) / 255.0
    let br = Double((b >> 16) & 0xFF) / 255.0
    let bg = Double((b >> 8) & 0xFF) / 255.0
    let bb = Double(b & 0xFF) / 255.0
    return Color(red: ar * inv + br * t, green: ag * inv + bg * t, blue: ab * inv + bb * t)
}

/// Sculpted 3D milled-edge bullion coin driven by `rotationY` (degrees).
/// Includes grounded contact shadow, 32-groove reeded side edge, conical brushed metallic rim,
/// domed hard-enamel dish, embossed 3D emblem, and official color-matched Kruz logo reverse.
public struct KruzAchievementMedal3D: View {
    public let emblemKey: String
    public let enamelTopHex: UInt32
    public let enamelBottomHex: UInt32
    public let rim: String
    public var size: CGFloat = 164
    public var rotationY: Double = 0
    public var unlocked: Bool = true
    public var tierLabel: String? = nil
    public var ringBg: Color = .black
    public var backTitle: String = ""
    public var backSubtitle: String = ""

    public var body: some View {
        let effRim = unlocked ? rim : "locked"
        let pal = KruzRimPalette.forRim(effRim)
        let normMod = ((rotationY.truncatingRemainder(dividingBy: 360)) + 360).truncatingRemainder(dividingBy: 360)
        let rad = normMod * .pi / 180.0
        let cosA = cos(rad)
        let sinA = sin(rad)
        let absCos = max(0.004, abs(cosA))
        let showBack = normMod > 90 && normMod < 270
        let faceSign = cosA >= 0 ? 1.0 : -1.0
        let radius = size * 0.46
        let thickness = radius * 0.175
        let halfOffset = thickness * 0.5 * sinA * faceSign
        let canvasW = size + 16
        let canvasH = size + 18
        let cx = canvasW * 0.5
        let cy = radius + 4

        ZStack {
            Canvas { context, _ in
                let rx = radius * absCos
                let frontCx = cx + halfOffset
                let backCx = cx - halfOffset

                // 1. Grounded elliptical contact shadow
                let shadowRx = radius * (0.40 + 0.46 * absCos)
                let shadowRy = radius * 0.115
                let shadowRect = CGRect(x: cx - shadowRx, y: cy + radius + 9 - shadowRy, width: shadowRx * 2, height: shadowRy * 2)
                context.fill(
                    Ellipse().path(in: shadowRect),
                    with: .radialGradient(
                        Gradient(colors: [.black.opacity(0.28), .black.opacity(0.10), .clear]),
                        center: CGPoint(x: cx, y: cy + radius + 9),
                        startRadius: 2,
                        endRadius: shadowRx
                    )
                )

                // 2. Extruded 3D milled/reeded coin edge
                if abs(frontCx - backCx) > 0.6 {
                    let edgeDir = backCx >= frontCx ? 1.0 : -1.0
                    let backRect = CGRect(x: backCx - rx, y: cy - radius, width: rx * 2, height: radius * 2)
                    context.fill(
                        Ellipse().path(in: backRect),
                        with: .linearGradient(
                            Gradient(colors: [pal.edgeLight, pal.stops[1], pal.edgeDark, pal.stops[3]]),
                            startPoint: CGPoint(x: backCx, y: cy - radius),
                            endPoint: CGPoint(x: backCx, y: cy + radius)
                        )
                    )

                    var band = Path()
                    band.move(to: CGPoint(x: backCx, y: cy - radius))
                    band.addLine(to: CGPoint(x: frontCx, y: cy - radius))
                    band.addLine(to: CGPoint(x: frontCx, y: cy + radius))
                    band.addLine(to: CGPoint(x: backCx, y: cy + radius))
                    band.closeSubpath()
                    context.fill(
                        band,
                        with: .linearGradient(
                            Gradient(colors: [pal.edgeLight, pal.stops[1], pal.stops[2], pal.edgeDark, pal.stops[4]]),
                            startPoint: CGPoint(x: cx, y: cy - radius),
                            endPoint: CGPoint(x: cx, y: cy + radius)
                        )
                    )

                    let steps = 28
                    for i in 0...steps {
                        let phi = (-82.0 + 164.0 * Double(i) / Double(steps)) * .pi / 180.0
                        let y = cy + radius * sin(phi)
                        let x0 = frontCx + edgeDir * rx * cos(phi)
                        let x1 = backCx + edgeDir * rx * cos(phi)
                        var groove = Path()
                        groove.move(to: CGPoint(x: x0, y: y))
                        groove.addLine(to: CGPoint(x: x1, y: y))
                        let light = max(0, min(1, cos(phi) * 0.55 + 0.45))
                        if i % 2 == 0 {
                            context.stroke(groove, with: .color(.black.opacity(0.28 * light)), lineWidth: 1.0)
                        } else {
                            context.stroke(groove, with: .color(pal.edgeLight.opacity(0.50 * light)), lineWidth: 0.9)
                        }
                    }
                }
            }
            .frame(width: canvasW, height: canvasH)

            // 3. Facing sculpted disc (zero dashed borders)
            Group {
                if showBack {
                    KruzAchievementMedalBack(
                        name: backTitle,
                        earnedDate: backSubtitle,
                        enamelTopHex: enamelTopHex,
                        enamelBottomHex: enamelBottomHex,
                        rim: effRim,
                        unlocked: unlocked,
                        size: radius * 2
                    )
                } else {
                    KruzAchievementMedal(
                        emblemKey: emblemKey,
                        enamelTopHex: enamelTopHex,
                        enamelBottomHex: enamelBottomHex,
                        rim: rim,
                        size: radius * 2,
                        unlocked: unlocked,
                        tierLabel: tierLabel,
                        ringBg: ringBg,
                        showShadow: false,
                        glintShift: sinA
                    )
                }
            }
            .scaleEffect(x: absCos, y: 1.0)
            .offset(x: halfOffset, y: -(canvasH * 0.5 - cy))
        }
        .frame(width: canvasW, height: canvasH)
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
    public var showShadow: Bool = true
    public var glintShift: Double = 0

    public var body: some View {
        let pal = unlocked ? KruzRimPalette.forRim(rim) : KruzRimPalette.forRim("locked")
        let topColor = unlocked ? Color(hex: enamelTopHex) : blendHex(0x282B34, enamelTopHex, ratioB: 0.14)
        let botColor = unlocked ? Color(hex: enamelBottomHex) : blendHex(0x17191F, enamelBottomHex, ratioB: 0.12)
        let innerRatio: CGFloat = 0.805
        let bevelRatio: CGFloat = 0.875

        ZStack(alignment: .bottomTrailing) {
            ZStack {
                if showShadow && size >= 40 {
                    Circle()
                        .fill(Color.black.opacity(0.24))
                        .frame(width: size * 0.96, height: size * 0.96)
                        .offset(y: size * 0.03)
                }

                // Sculpted brushed metallic rim (conical sheen + top-left lip)
                Circle()
                    .fill(AngularGradient(colors: pal.stops, center: .center))
                    .frame(width: size, height: size)

                Circle()
                    .fill(
                        LinearGradient(
                            colors: [Color.white.opacity(unlocked ? 0.34 : 0.12), .clear, .black.opacity(0.28)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                    .frame(width: size, height: size)

                Circle()
                    .stroke(
                        LinearGradient(
                            colors: [Color.white.opacity(unlocked ? 0.56 : 0.18), .clear, .black.opacity(0.36)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        ),
                        lineWidth: max(1.0, size * 0.018)
                    )
                    .frame(width: size * bevelRatio, height: size * bevelRatio)

                // Deep domed hard-enamel dish (zero dashed rings!)
                Circle()
                    .fill(
                        RadialGradient(
                            colors: [topColor, botColor],
                            center: UnitPoint(x: 0.40 + glintShift * 0.12, y: 0.30),
                            startRadius: 1,
                            endRadius: size * 0.50
                        )
                    )
                    .frame(width: size * innerRatio, height: size * innerRatio)

                Circle()
                    .stroke(Color.black.opacity(0.50), lineWidth: max(1.2, size * 0.02))
                    .frame(width: size * innerRatio, height: size * innerRatio)

                // Dynamic glass dome sheen
                Ellipse()
                    .fill(
                        LinearGradient(
                            colors: [Color.white.opacity(unlocked ? 0.24 : 0.06), Color.clear],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
                    .frame(width: size * 0.58, height: size * 0.28)
                    .offset(x: CGFloat(glintShift) * size * 0.10, y: -size * 0.17)

                // 3-pass embossed 3D emblem
                if emblemKey.lowercased() == "og" {
                    KruzLogoMark(
                        size: size * 0.42,
                        color: unlocked ? .white : Color(hex: 0x6E7685),
                        eyeColor: Color(hex: 0x16161A)
                    )
                } else {
                    ZStack {
                        Image(systemName: KruzRimPalette.symbolName(for: emblemKey))
                            .font(.system(size: size * 0.34, weight: .bold))
                            .foregroundColor(.black.opacity(unlocked ? 0.42 : 0.24))
                            .offset(x: size * 0.01, y: size * 0.018)
                        Image(systemName: KruzRimPalette.symbolName(for: emblemKey))
                            .font(.system(size: size * 0.34, weight: .bold))
                            .foregroundColor(.white.opacity(unlocked ? 0.42 : 0.14))
                            .offset(x: -size * 0.006, y: -size * 0.007)
                        Image(systemName: KruzRimPalette.symbolName(for: emblemKey))
                            .font(.system(size: size * 0.34, weight: .bold))
                            .foregroundColor(unlocked ? .white : Color(hex: 0x7A8291))
                            .opacity(unlocked ? 1.0 : 0.54)
                    }
                }
            }
            .frame(width: size, height: size)

            if let tierLabel, unlocked, size >= 34 {
                Text(tierLabel)
                    .font(.system(size: max(9, size * 0.16), weight: .heavy))
                    .foregroundColor(pal.accent == Color(hex: 0xF2C14E) ? Color(hex: 0x1A1303) : .white)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(Capsule().fill(pal.accent))
                    .offset(x: 2, y: 1)
            }
        }
    }
}

/// Sculpted reverse coin plate with the official color-matched Kruz logo mark
/// and guaranteed non-overlapping full 2-line title + date + KRUZ hallmark.
public struct KruzAchievementMedalBack: View {
    public let name: String
    public let earnedDate: String
    public var enamelTopHex: UInt32 = 0xFF4F04
    public var enamelBottomHex: UInt32 = 0xB52E10
    public let rim: String
    public var unlocked: Bool = true
    public var size: CGFloat = 152

    public var body: some View {
        let pal = KruzRimPalette.forRim(rim)
        let logoTop = unlocked ? Color(hex: enamelTopHex) : blendHex(enamelTopHex, 0x6B7280, ratioB: 0.52)
        let stampColor = unlocked ? blendHex(enamelTopHex, 0xFFFFFF, ratioB: 0.25) : blendHex(enamelTopHex, 0x9CA3AF, ratioB: 0.45)
        let titleFontSize: CGFloat = name.count <= 12 ? size * 0.062 : (name.count <= 18 ? size * 0.056 : size * 0.050)

        ZStack {
            Circle()
                .fill(AngularGradient(colors: pal.stops, center: .center))
                .frame(width: size, height: size)
            Circle()
                .fill(
                    RadialGradient(
                        colors: [blendHex(0x1F232C, enamelTopHex, ratioB: unlocked ? 0.24 : 0.10), blendHex(0x0E1015, enamelBottomHex, ratioB: unlocked ? 0.18 : 0.08)],
                        center: UnitPoint(x: 0.42, y: 0.36),
                        startRadius: 2,
                        endRadius: size * 0.52
                    )
                )
                .frame(width: size * 0.805, height: size * 0.805)
            Circle()
                .stroke(pal.edgeLight.opacity(unlocked ? 0.22 : 0.10), lineWidth: 0.9)
                .frame(width: size * 0.72, height: size * 0.72)

            VStack(spacing: 0) {
                // Top Zone: Official color-matched Kruz logo mark
                KruzLogoMark(size: size * 0.175, color: logoTop, eyeColor: .white)
                    .shadow(color: .black.opacity(0.45), radius: 2, y: 1.5)
                    .frame(height: size * 0.20, alignment: .center)

                // Middle Zone: Full multi-line title (strictly inside inner thin ring)
                Text(name.uppercased())
                    .font(.system(size: max(8.0, titleFontSize), weight: .heavy))
                    .foregroundColor(Color(hex: 0xF4F5F8))
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                    .minimumScaleFactor(0.75)
                    .frame(width: size * 0.52, height: size * 0.18, alignment: .center)

                // Bottom Zone: Date / Status + KRUZ hallmark
                VStack(spacing: 1.5) {
                    Text((earnedDate.isEmpty ? "Locked" : earnedDate).uppercased())
                        .font(.system(size: max(7.0, size * 0.048), weight: .semibold))
                        .foregroundColor(Color(hex: 0xB1B6C2))
                        .lineLimit(1)
                    Text("KRUZ")
                        .font(.system(size: max(6.5, size * 0.045), weight: .heavy))
                        .tracking(1.4)
                        .foregroundColor(stampColor)
                }
                .frame(width: size * 0.44, height: size * 0.15, alignment: .top)
            }
            .frame(width: size * 0.52, height: size * 0.53)
            .offset(y: -size * 0.01)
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
                            ringBg: palette.bgCanvas,
                            showShadow: false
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
                                ringBg: palette.bgCanvas,
                                showShadow: false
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
