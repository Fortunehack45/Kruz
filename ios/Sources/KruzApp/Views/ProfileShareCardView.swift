import SwiftUI

#if canImport(UIKit)
import UIKit
import CoreImage
import AVFoundation
import CoreVideo

private struct SystemDocumentExportSheet: UIViewControllerRepresentable {
    let urls: [URL]

    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        UIDocumentPickerViewController(forExporting: urls, asCopy: true)
    }

    func updateUIViewController(_ uiViewController: UIDocumentPickerViewController, context: Context) {}
}
#endif

private let passStageW: CGFloat = 780
private let passStageH: CGFloat = 1068
private let passPngW: CGFloat = 2340
private let passPngH: CGFloat = 3204
private let passVideoW: Int = 1088
private let passVideoH: Int = 1488
private let passVideoFPS: Int = 30
private let passVideoSeconds: Int = 5
private let passVideoBitrate: Int = 10_000_000

private let exesSealPathData =
    "M20.396 11c-.018-.646-.215-1.275-.57-1.816-.354-.54-.852-.972-1.438-1.246.223-.607.27-1.264.14-1.897-.131-.634-.437-1.218-.882-1.687-.47-.445-1.053-.75-1.687-.882-.633-.13-1.29-.083-1.897.14-.273-.587-.704-1.086-1.245-1.44S11.647 1.62 11 1.604c-.646.017-1.273.213-1.813.568s-.969.854-1.24 1.44c-.608-.223-1.267-.272-1.902-.14-.635.13-1.22.436-1.69.882-.445.47-.749 1.055-.878 1.688-.13.633-.08 1.29.144 1.896-.587.274-1.087.705-1.443 1.245-.356.54-.555 1.17-.574 1.817.02.647.218 1.276.574 1.817.356.54.856.972 1.443 1.245-.224.606-.274 1.263-.144 1.896.13.634.433 1.218.877 1.688.47.443 1.054.747 1.687.878.633.132 1.29.084 1.897-.136.274.586.705 1.084 1.246 1.439.54.354 1.17.551 1.816.569.647-.016 1.276-.213 1.817-.567s.972-.854 1.245-1.44c.604.239 1.266.296 1.903.164.636-.132 1.22-.447 1.68-.907.46-.46.776-1.044.908-1.681s.075-1.299-.165-1.903c.586-.274 1.084-.705 1.439-1.246.354-.54.551-1.17.569-1.816z"
private let exesCheckPathData = "M9.662 14.85l-3.429-3.428 1.293-1.302 2.072 2.072 4.4-4.794 1.347 1.246z"
private let glintPathData = "M6.2 3.8 L6.8 5.4 L8.4 6.0 L6.8 6.6 L6.2 8.2 L5.6 6.6 L4.0 6.0 L5.6 5.4 Z"

// Standard ISO/IEC 15417 Code 128 module-width table (indices 0..106)
private let code128Patterns: [String] = [
    "212222","222122","222221","121223","121322","131222","122213","122312","132212","221213",
    "221312","231212","112232","122132","122231","113222","123122","123221","223211","221132",
    "221231","213212","223112","312131","311222","321122","321221","312212","322112","322211",
    "212123","212321","232121","111323","131123","131321","112313","132113","132311","211313",
    "231113","231311","112133","112331","132131","113123","113321","133121","313121","211331",
    "231131","213113","213311","213131","311123","311321","331121","312113","312311","332111",
    "314111","221411","431111","111224","111422","121124","121421","141122","141221","112214",
    "112412","122114","122411","142112","142211","241211","221114","413111","241112","134111",
    "111242","121142","121241","114212","124112","124211","411212","421112","421211","212141",
    "214121","412121","111143","111341","131141","114113","114311","411113","411311","113141",
    "114131","311141","411131","211412","211214","211232","2331112",
]

private struct EncodedCode128 {
    let totalModules: Int
    let bars: [(x: Int, width: Int)]
}

private func encodeCode128B(_ text: String) -> EncodedCode128 {
    let safe = text.isEmpty ? "KRZ-00000000" : text
    var codes: [Int] = [104]
    var checksum = 104
    for (idx, scalar) in safe.unicodeScalars.enumerated() {
        let cc = Int(scalar.value)
        let val = (cc >= 32 && cc <= 126) ? (cc - 32) : 0
        codes.append(val)
        checksum += val * (idx + 1)
    }
    codes.append(checksum % 103)
    codes.append(106)

    var bars: [(x: Int, width: Int)] = []
    var x = 0
    for code in codes {
        let pat = code128Patterns[code]
        for (i, ch) in pat.enumerated() {
            let w = Int(String(ch)) ?? 1
            if i % 2 == 0 {
                bars.append((x: x, width: w))
            }
            x += w
        }
    }
    return EncodedCode128(totalModules: x, bars: bars)
}

private enum KruzPassFinish: String, CaseIterable, Identifiable {
    case flame
    case obsidian
    case chalk

    var id: String { rawValue }

    static func parse(_ raw: String?) -> KruzPassFinish {
        switch (raw ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
        case "obsidian": return .obsidian
        case "chalk": return .chalk
        default: return .flame
        }
    }

    var label: String {
        switch self {
        case .flame: return "Flame"
        case .obsidian: return "Obsidian"
        case .chalk: return "Chalk"
        }
    }

    var swatchHex: UInt32 {
        switch self {
        case .flame: return 0xFF4F04
        case .obsidian: return 0x1A1A20
        case .chalk: return 0xECEBE6
        }
    }

    var lowerBgHex: UInt32 {
        switch self {
        case .flame: return 0xFF4F04
        case .obsidian: return 0x141418
        case .chalk: return 0xECEBE6
        }
    }

    var inkHex: UInt32 { self == .obsidian ? 0xF5F5F7 : 0x0C0C0E }

    var mutedOpacity: Double {
        switch self {
        case .flame: return 0.66
        case .obsidian: return 0.58
        case .chalk: return 0.58
        }
    }

    var outlineOpacity: Double {
        switch self {
        case .flame: return 0.22
        case .obsidian: return 0.20
        case .chalk: return 0.20
        }
    }

    var dividerOpacity: Double {
        switch self {
        case .flame: return 0.13
        default: return 0.12
        }
    }

    var seamOpacity: Double {
        switch self {
        case .flame: return 0.18
        default: return 0.16
        }
    }

    var primaryBtnBgHex: UInt32 { self == .obsidian ? 0xFF4F04 : 0x0C0C0E }
    var logoFillHex: UInt32 {
        switch self {
        case .flame: return 0xFF4F04
        case .obsidian: return 0x141418
        case .chalk: return 0xD2D0C7
        }
    }
    var logoEyeHex: UInt32 { self == .chalk ? 0x0C0C0E : 0xFFFFFF }
    var specularPeak: CGFloat {
        switch self {
        case .flame: return 0.16
        case .obsidian: return 0.08
        case .chalk: return 0.34
        }
    }

    var ink: Color { Color(hex: inkHex) }
    var muted: Color { Color(hex: inkHex).opacity(mutedOpacity) }
    var outline: Color { Color(hex: inkHex).opacity(outlineOpacity) }
    var divider: Color { Color(hex: inkHex).opacity(dividerOpacity) }
    var seamDash: Color { Color(hex: inkHex).opacity(seamOpacity) }
    var swatch: Color { Color(hex: swatchHex) }
    var lowerBg: Color { Color(hex: lowerBgHex) }
    var primaryBtnBg: Color { Color(hex: primaryBtnBgHex) }
    var logoFill: Color { Color(hex: logoFillHex) }
    var logoEye: Color { Color(hex: logoEyeHex) }
}

private func formatKruzPassId(_ idOrHandle: String) -> String {
    let trimmed = idOrHandle.trimmingCharacters(in: .whitespacesAndNewlines)
    let raw = trimmed.isEmpty ? "kruz" : trimmed
    let clean = raw.hasPrefix("@") ? String(raw.dropFirst()) : raw
    let hexChars = clean.filter { $0.isHexDigit }
    if clean.contains("-") && hexChars.count >= 8 {
        return "KRZ-\(String(hexChars.prefix(8)).uppercased())"
    }
    var h: UInt32 = 2_166_136_261
    for scalar in clean.lowercased().unicodeScalars {
        h = (h ^ scalar.value) &* 16_777_619
    }
    let hex = String(h, radix: 16, uppercase: true)
    let padded = String(repeating: "0", count: max(0, 8 - hex.count)) + hex
    return "KRZ-\(String(padded.prefix(8)))"
}

private func compactPassCount(_ n: Int) -> String {
    let safe = max(0, n)
    if safe >= 1_000_000 {
        let v = Double(safe) / 1_000_000.0
        let raw = safe >= 10_000_000 ? String(format: "%.0f", v) : String(format: "%.1f", v)
        return (raw.hasSuffix(".0") ? String(raw.dropLast(2)) : raw) + "M"
    }
    if safe >= 1_000 {
        let v = Double(safe) / 1_000.0
        let raw = safe >= 10_000 ? String(format: "%.0f", v) : String(format: "%.1f", v)
        return (raw.hasSuffix(".0") ? String(raw.dropLast(2)) : raw) + "K"
    }
    return String(safe)
}

private func formatPassJoinedDate(_ raw: String) -> String {
    let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
    if trimmed.isEmpty { return "" }
    if !trimmed.contains("T") && trimmed.count <= 12 { return trimmed }
    let iso = ISO8601DateFormatter()
    iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    var parsed = iso.date(from: trimmed)
    if parsed == nil {
        parsed = ISO8601DateFormatter().date(from: trimmed)
    }
    if let date = parsed {
        let out = DateFormatter()
        out.locale = Locale(identifier: "en_US_POSIX")
        out.dateFormat = "d MMM yyyy"
        return out.string(from: date)
    }
    return trimmed
}

private func passInitials(name: String, handle: String) -> String {
    let parts = name.split(whereSeparator: { $0.isWhitespace }).map(String.init)
    if parts.count >= 2, let f = parts.first?.first, let l = parts.last?.first {
        return "\(f)\(l)".uppercased()
    }
    let cleanHandle = handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
    let seed = parts.first ?? (cleanHandle.isEmpty ? "K" : cleanHandle)
    return String(seed.prefix(2)).uppercased()
}

private func affiliateMonogram(_ orgName: String) -> String {
    let parts = orgName.trimmingCharacters(in: .whitespacesAndNewlines).split(whereSeparator: { $0.isWhitespace })
    let mono = parts.compactMap { $0.first.map(String.init) }.joined().prefix(2).uppercased()
    return mono.isEmpty ? "KZ" : mono
}

private struct PassKruzMarkView: View {
    let fill: Color
    let eyeFill: Color

    var body: some View {
        Canvas { context, size in
            let sx = size.width / 100.0
            let sy = size.height / 100.0
            context.scaleBy(x: sx, y: sy)

            var tri = Path()
            tri.move(to: CGPoint(x: 44.8, y: 18.8))
            tri.addQuadCurve(to: CGPoint(x: 55.2, y: 18.8), control: CGPoint(x: 50.0, y: 10.0))
            tri.addLine(to: CGPoint(x: 89.2, y: 78.6))
            tri.addQuadCurve(to: CGPoint(x: 84.2, y: 87.3), control: CGPoint(x: 94.2, y: 87.3))
            tri.addLine(to: CGPoint(x: 15.8, y: 87.3))
            tri.addQuadCurve(to: CGPoint(x: 10.8, y: 78.6), control: CGPoint(x: 5.8, y: 87.3))
            tri.closeSubpath()
            context.fill(tri, with: .color(fill))

            var left = context
            left.translateBy(x: 42.2, y: 43.2)
            left.rotate(by: .degrees(23))
            left.fill(Path(roundedRect: CGRect(x: -2.8, y: -6.4, width: 5.6, height: 12.8), cornerRadius: 2.8), with: .color(eyeFill))

            var right = context
            right.translateBy(x: 57.8, y: 43.2)
            right.rotate(by: .degrees(-23))
            right.fill(Path(roundedRect: CGRect(x: -2.8, y: -6.4, width: 5.6, height: 12.8), cornerRadius: 2.8), with: .color(eyeFill))
        }
    }
}

#if canImport(UIKit)
private func uiColor(hex: UInt32, alpha: CGFloat = 1.0) -> UIColor {
    let r = CGFloat((hex >> 16) & 0xFF) / 255.0
    let g = CGFloat((hex >> 8) & 0xFF) / 255.0
    let b = CGFloat(hex & 0xFF) / 255.0
    return UIColor(red: r, green: g, blue: b, alpha: alpha)
}

private func parseSvgPathData(_ data: String) -> CGPath {
    let path = CGMutablePath()
    var tokens: [String] = []
    let chars = Array(data)
    var i = 0
    while i < chars.count {
        let ch = chars[i]
        if ch.isWhitespace || ch == "," {
            i += 1
            continue
        }
        if "MmLlCcSsZz".contains(ch) {
            tokens.append(String(ch))
            i += 1
            continue
        }
        var num = ""
        if ch == "-" { num.append(ch); i += 1 }
        var seenDot = false
        while i < chars.count {
            let c = chars[i]
            if c.isNumber {
                num.append(c); i += 1
            } else if c == "." && !seenDot {
                seenDot = true; num.append(c); i += 1
            } else {
                break
            }
        }
        if !num.isEmpty { tokens.append(num) } else { i += 1 }
    }

    var idx = 0
    var cmd: Character = "M"
    var cur = CGPoint.zero
    var start = CGPoint.zero
    var lastCtrl = CGPoint.zero
    var prevCmd: Character = " "

    func nextNum() -> CGFloat {
        guard idx < tokens.count, let v = Double(tokens[idx]) else { return 0 }
        idx += 1
        return CGFloat(v)
    }

    while idx < tokens.count {
        let tok = tokens[idx]
        if tok.count == 1, let c = tok.first, "MmLlCcSsZz".contains(c) {
            cmd = c
            idx += 1
        }
        switch cmd {
        case "M", "m":
            let x = nextNum(), y = nextNum()
            cur = cmd == "m" ? CGPoint(x: cur.x + x, y: cur.y + y) : CGPoint(x: x, y: y)
            path.move(to: cur)
            start = cur
            prevCmd = cmd
            cmd = cmd == "m" ? "l" : "L"
        case "L", "l":
            let x = nextNum(), y = nextNum()
            cur = cmd == "l" ? CGPoint(x: cur.x + x, y: cur.y + y) : CGPoint(x: x, y: y)
            path.addLine(to: cur)
            prevCmd = cmd
        case "C", "c":
            let x1 = nextNum(), y1 = nextNum(), x2 = nextNum(), y2 = nextNum(), x = nextNum(), y = nextNum()
            let c1 = cmd == "c" ? CGPoint(x: cur.x + x1, y: cur.y + y1) : CGPoint(x: x1, y: y1)
            let c2 = cmd == "c" ? CGPoint(x: cur.x + x2, y: cur.y + y2) : CGPoint(x: x2, y: y2)
            let end = cmd == "c" ? CGPoint(x: cur.x + x, y: cur.y + y) : CGPoint(x: x, y: y)
            path.addCurve(to: end, control1: c1, control2: c2)
            lastCtrl = c2
            cur = end
            prevCmd = cmd
        case "S", "s":
            let x2 = nextNum(), y2 = nextNum(), x = nextNum(), y = nextNum()
            let c1: CGPoint = "CcSs".contains(prevCmd)
                ? CGPoint(x: cur.x * 2 - lastCtrl.x, y: cur.y * 2 - lastCtrl.y)
                : cur
            let c2 = cmd == "s" ? CGPoint(x: cur.x + x2, y: cur.y + y2) : CGPoint(x: x2, y: y2)
            let end = cmd == "s" ? CGPoint(x: cur.x + x, y: cur.y + y) : CGPoint(x: x, y: y)
            path.addCurve(to: end, control1: c1, control2: c2)
            lastCtrl = c2
            cur = end
            prevCmd = cmd
        case "Z", "z":
            path.closeSubpath()
            cur = start
            prevCmd = cmd
        default:
            idx += 1
        }
    }
    return path
}

private let cachedSealCGPath: CGPath = parseSvgPathData(exesSealPathData)
private let cachedCheckCGPath: CGPath = parseSvgPathData(exesCheckPathData)
private let cachedGlintCGPath: CGPath = parseSvgPathData(glintPathData)

private func makeKruzQRCodeImage(payload: String, inkHex: UInt32, targetSize: CGFloat = 720) -> UIImage? {
    guard let data = payload.data(using: .utf8),
          let qrFilter = CIFilter(name: "CIQRCodeGenerator"),
          let colorFilter = CIFilter(name: "CIFalseColor") else { return nil }
    qrFilter.setValue(data, forKey: "inputMessage")
    qrFilter.setValue("M", forKey: "inputCorrectionLevel")
    guard let rawOutput = qrFilter.outputImage else { return nil }
    colorFilter.setValue(rawOutput, forKey: "inputImage")
    colorFilter.setValue(CIColor(color: uiColor(hex: inkHex)), forKey: "inputColor0")
    colorFilter.setValue(CIColor(red: 0, green: 0, blue: 0, alpha: 0), forKey: "inputColor1")
    guard let tinted = colorFilter.outputImage else { return nil }
    let extent = tinted.extent
    guard extent.width > 0, extent.height > 0 else { return nil }
    let scale = max(1, floor(targetSize / extent.width))
    let scaled = tinted.transformed(by: CGAffineTransform(scaleX: scale, y: scale))
    guard let cgImage = CIContext().createCGImage(scaled, from: scaled.extent) else { return nil }
    return UIImage(cgImage: cgImage)
}

private func drawKruzMarkCG(in ctx: CGContext, left: CGFloat, top: CGFloat, size: CGFloat, fill: UIColor, eyeFill: UIColor) {
    let s = size / 100.0
    ctx.saveGState()
    ctx.translateBy(x: left, y: top)
    ctx.scaleBy(x: s, y: s)

    let tri = UIBezierPath()
    tri.move(to: CGPoint(x: 44.8, y: 18.8))
    tri.addQuadCurve(to: CGPoint(x: 55.2, y: 18.8), controlPoint: CGPoint(x: 50.0, y: 10.0))
    tri.addLine(to: CGPoint(x: 89.2, y: 78.6))
    tri.addQuadCurve(to: CGPoint(x: 84.2, y: 87.3), controlPoint: CGPoint(x: 94.2, y: 87.3))
    tri.addLine(to: CGPoint(x: 15.8, y: 87.3))
    tri.addQuadCurve(to: CGPoint(x: 10.8, y: 78.6), controlPoint: CGPoint(x: 5.8, y: 87.3))
    tri.close()
    ctx.setFillColor(fill.cgColor)
    ctx.addPath(tri.cgPath)
    ctx.fillPath()

    ctx.setFillColor(eyeFill.cgColor)
    ctx.saveGState()
    ctx.translateBy(x: 42.2, y: 43.2)
    ctx.rotate(by: 23.0 * .pi / 180.0)
    ctx.addPath(UIBezierPath(roundedRect: CGRect(x: -2.8, y: -6.4, width: 5.6, height: 12.8), cornerRadius: 2.8).cgPath)
    ctx.fillPath()
    ctx.restore()

    ctx.saveGState()
    ctx.translateBy(x: 57.8, y: 43.2)
    ctx.rotate(by: -23.0 * .pi / 180.0)
    ctx.addPath(UIBezierPath(roundedRect: CGRect(x: -2.8, y: -6.4, width: 5.6, height: 12.8), cornerRadius: 2.8).cgPath)
    ctx.fillPath()
    ctx.restore()

    ctx.restore()
}

private func drawVerifiedSealCG(
    in ctx: CGContext,
    x: CGFloat,
    y: CGFloat,
    size: CGFloat,
    isOrg: Bool,
    isGov: Bool,
    phase: CGFloat,
    animated: Bool
) {
    let s = size / 22.0
    ctx.saveGState()
    ctx.translateBy(x: x, y: y)
    ctx.scaleBy(x: s, y: s)

    let cs = CGColorSpaceCreateDeviceRGB()
    if isOrg {
        let colors = [
            uiColor(hex: 0xFFD1B3).cgColor,
            uiColor(hex: 0xFF7A45).cgColor,
            uiColor(hex: 0xFF4F04).cgColor,
            uiColor(hex: 0xC93300).cgColor,
        ] as CFArray
        ctx.saveGState()
        ctx.addPath(cachedSealCGPath)
        ctx.clip()
        if let grad = CGGradient(colorsSpace: cs, colors: colors, locations: [0, 0.30, 0.68, 1]) {
            ctx.drawLinearGradient(grad, start: CGPoint(x: 2.5, y: 2), end: CGPoint(x: 19.5, y: 20), options: [])
        }
        ctx.setFillColor(UIColor.white.withAlphaComponent(0.22).cgColor)
        ctx.beginPath()
        ctx.move(to: CGPoint(x: 15, y: 0)); ctx.addLine(to: CGPoint(x: 20, y: 0))
        ctx.addLine(to: CGPoint(x: 8, y: 22)); ctx.addLine(to: CGPoint(x: 3, y: 22)); ctx.closePath()
        ctx.fillPath()

        let cycle = animated ? (phase * CGFloat(passVideoSeconds) / 1.9).truncatingRemainder(dividingBy: 1.0) : 0.48
        let shift = cycle * 38.0
        ctx.saveGState()
        ctx.translateBy(x: shift, y: 0)
        let fColors = [
            UIColor.white.withAlphaComponent(0).cgColor,
            UIColor.white.withAlphaComponent(0.28).cgColor,
            UIColor.white.withAlphaComponent(0.96).cgColor,
            uiColor(hex: 0xFFE1CE, alpha: 0.38).cgColor,
            UIColor.white.withAlphaComponent(0).cgColor,
        ] as CFArray
        ctx.beginPath()
        ctx.move(to: CGPoint(x: -8, y: 0)); ctx.addLine(to: CGPoint(x: -1, y: 0))
        ctx.addLine(to: CGPoint(x: -10, y: 22)); ctx.addLine(to: CGPoint(x: -17, y: 22)); ctx.closePath()
        ctx.clip()
        if let fg = CGGradient(colorsSpace: cs, colors: fColors, locations: [0, 0.38, 0.50, 0.62, 1]) {
            ctx.drawLinearGradient(fg, start: CGPoint(x: -17, y: 0), end: CGPoint(x: -1, y: 7), options: [])
        }
        ctx.restore()

        let glintAlpha = animated
            ? (cycle < 0.5 ? 0.18 + cycle * 2.0 * 0.82 : 1.0 - (cycle - 0.5) * 2.0 * 0.82)
            : 0.92
        ctx.setFillColor(UIColor.white.withAlphaComponent(glintAlpha).cgColor)
        ctx.addPath(cachedGlintCGPath)
        ctx.fillPath()
        ctx.restore()
    } else if isGov {
        ctx.saveGState()
        ctx.addPath(cachedSealCGPath)
        ctx.clip()
        let colors = [uiColor(hex: 0xE89A72).cgColor, uiColor(hex: 0x9E8278).cgColor, uiColor(hex: 0x6B7280).cgColor] as CFArray
        if let grad = CGGradient(colorsSpace: cs, colors: colors, locations: [0, 0.48, 1]) {
            ctx.drawLinearGradient(grad, start: .zero, end: CGPoint(x: 22, y: 22), options: [])
        }
        ctx.setFillColor(UIColor.white.withAlphaComponent(0.14).cgColor)
        ctx.beginPath()
        ctx.move(to: .zero); ctx.addLine(to: CGPoint(x: 12, y: 0))
        ctx.addLine(to: CGPoint(x: 2, y: 16)); ctx.addLine(to: CGPoint(x: 0, y: 16)); ctx.closePath()
        ctx.fillPath()
        ctx.restore()
    } else {
        ctx.setFillColor(uiColor(hex: 0xFF4F04).cgColor)
        ctx.addPath(cachedSealCGPath)
        ctx.fillPath()
    }

    ctx.setFillColor(UIColor.white.cgColor)
    ctx.addPath(cachedCheckCGPath)
    ctx.fillPath()
    ctx.restore()
}

private func drawAffiliateBadgeCG(in ctx: CGContext, x: CGFloat, y: CGFloat, size: CGFloat, orgName: String, image: UIImage?) {
    let r = max(4, size * 0.24)
    let rect = CGRect(x: x, y: y, width: size, height: size)
    let clip = UIBezierPath(roundedRect: rect, cornerRadius: r)
    ctx.saveGState()
    ctx.addPath(clip.cgPath)
    ctx.clip()
    if let img = image {
        let sc = max(size / max(img.size.width, 1), size / max(img.size.height, 1))
        let dw = img.size.width * sc, dh = img.size.height * sc
        img.draw(in: CGRect(x: x + (size - dw) / 2, y: y + (size - dh) / 2, width: dw, height: dh))
    } else {
        ctx.setFillColor(uiColor(hex: 0x22252E).cgColor)
        ctx.fill(rect)
        let attrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: size * 0.44, weight: .heavy),
            .foregroundColor: uiColor(hex: 0xF4F5F7),
        ]
        let txt = affiliateMonogram(orgName) as NSString
        let sz = txt.size(withAttributes: attrs)
        txt.draw(at: CGPoint(x: rect.midX - sz.width / 2, y: rect.midY - sz.height / 2), withAttributes: attrs)
    }
    ctx.restore()
    ctx.setStrokeColor(uiColor(hex: 0x0C0C0E, alpha: 0.20).cgColor)
    ctx.setLineWidth(max(1, size * 0.04))
    ctx.addPath(clip.cgPath)
    ctx.strokePath()
}

private func loadRemoteUIImage(_ urlString: String?) async -> UIImage? {
    guard let raw = urlString?.trimmingCharacters(in: .whitespacesAndNewlines),
          !raw.isEmpty,
          raw.lowercased() != "null",
          let url = URL(string: raw) else { return nil }
    do {
        let (data, _) = try await URLSession.shared.data(from: url)
        return UIImage(data: data)
    } catch {
        return nil
    }
}

private struct PassStageTheme {
    let isDark: Bool
    let backdrop: UIColor
    let headerInk: UIColor
    let snapLabel: UIColor
    let tilePrimaryBg: UIColor
    let tileSecondaryBg: UIColor
    let tileBorder: UIColor
    let tileValue: UIColor
    let tileLabel: UIColor
    let footerUrl: UIColor
    let cardBorder: UIColor

    init(palette: KruzPalette) {
        self.isDark = palette.isDark
        self.backdrop = UIColor(palette.bgCanvas)
        self.headerInk = UIColor(palette.inkPrimary)
        self.snapLabel = UIColor(palette.inkSecondary)
        self.tilePrimaryBg = UIColor(palette.isDark ? palette.bgCard : palette.bgSubtle)
        self.tileSecondaryBg = UIColor(palette.bgSubtle)
        self.tileBorder = UIColor(palette.borderHairline)
        self.tileValue = UIColor(palette.inkPrimary)
        self.tileLabel = UIColor(palette.inkSecondary)
        self.footerUrl = UIColor(palette.inkMuted)
        self.cardBorder = palette.isDark ? .clear : uiColor(hex: 0x0C0C0E, alpha: 0.12)
    }
}

private struct PassRenderParams {
    let displayName: String
    let initials: String
    let cleanHandle: String
    let shareUrl: String
    let passId: String
    let campusLabel: String
    let joinedLabel: String
    let identityLabel: String
    let clusterLabel: String
    let hasSeal: Bool
    let isOrg: Bool
    let isGov: Bool
    let isSquareFrame: Bool
    let affiliatedOrg: String?
    let followersCount: Int
    let followingCount: Int
    let karmaCount: Int
    let finish: KruzPassFinish
    let stageTheme: PassStageTheme
    let avatarImage: UIImage?
    let affiliateImage: UIImage?
    let qrImage: UIImage?
    let barcode: EncodedCode128
}

private func drawKruzPassFrame(in ctx: CGContext, params: PassRenderParams, phase: CGFloat, animated: Bool) {
    let f = params.finish
    let t = params.stageTheme
    let W = passStageW
    let H = passStageH

    ctx.setFillColor(t.backdrop.cgColor)
    ctx.fill(CGRect(x: 0, y: 0, width: W, height: H))

    // Top wordmark
    drawKruzMarkCG(in: ctx, left: W / 2 - 84, top: 38, size: 28, fill: uiColor(hex: 0xFF4F04), eyeFill: .white)
    let hdrAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 28, weight: .heavy),
        .foregroundColor: t.headerInk,
    ]
    let hdrStr = "Kruz Pass" as NSString
    let hdrSz = hdrStr.size(withAttributes: hdrAttrs)
    hdrStr.draw(at: CGPoint(x: W / 2 - 46, y: 52 - hdrSz.height / 2), withAttributes: hdrAttrs)

    let cardX: CGFloat = 52
    let cardW: CGFloat = W - cardX * 2
    let cardY: CGFloat = 92
    let upperH: CGFloat = 250
    let lowerY: CGFloat = cardY + upperH
    let lowerH: CGFloat = 482
    let cardH: CGFloat = upperH + lowerH
    let cardRect = CGRect(x: cardX, y: cardY, width: cardW, height: cardH)
    let shellPath = UIBezierPath(roundedRect: cardRect, cornerRadius: 52)

    ctx.saveGState()
    ctx.addPath(shellPath.cgPath)
    ctx.clip()

    ctx.setFillColor(uiColor(hex: 0xF6F6F4).cgColor)
    ctx.fill(CGRect(x: cardX, y: cardY, width: cardW, height: upperH))
    ctx.setFillColor(uiColor(hex: f.lowerBgHex).cgColor)
    ctx.fill(CGRect(x: cardX, y: lowerY, width: cardW, height: lowerH))

    if animated {
        ctx.saveGState()
        ctx.translateBy(x: cardX + cardW / 2, y: cardY + cardH / 2)
        ctx.rotate(by: -30.0 * .pi / 180.0)
        let u = -760.0 + phase * 1520.0
        let halfW: CGFloat = 130
        let peak = f.specularPeak
        let colors = [
            UIColor.white.withAlphaComponent(0).cgColor,
            UIColor.white.withAlphaComponent(peak * 0.15).cgColor,
            UIColor.white.withAlphaComponent(peak * 0.65).cgColor,
            UIColor.white.withAlphaComponent(peak).cgColor,
            UIColor.white.withAlphaComponent(peak * 0.65).cgColor,
            UIColor.white.withAlphaComponent(peak * 0.15).cgColor,
            UIColor.white.withAlphaComponent(0).cgColor,
        ] as CFArray
        let sheenRect = CGRect(x: u - halfW, y: -600, width: halfW * 2, height: 1200)
        ctx.saveGState()
        ctx.clip(to: sheenRect)
        if let g = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: colors, locations: [0, 0.20, 0.38, 0.50, 0.62, 0.80, 1]) {
            ctx.drawLinearGradient(g, start: CGPoint(x: u - halfW, y: 0), end: CGPoint(x: u + halfW, y: 0), options: [])
        }
        ctx.restore()
        ctx.restore()
    }

    // Upper plate dot grid
    ctx.setFillColor(uiColor(hex: 0x0C0C0E, alpha: 0.055).cgColor)
    var gx = cardX + 18
    while gx < cardX + cardW {
        var gy = cardY + 18
        while gy < lowerY {
            ctx.fillEllipse(in: CGRect(x: gx - 1.35, y: gy - 1.35, width: 2.7, height: 2.7))
            gy += 22
        }
        gx += 22
    }

    // Name + verified rosette + SINGLE affiliate badge (Premium+ only)
    let nameAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 43, weight: .heavy),
        .foregroundColor: uiColor(hex: 0x0C0C0E),
    ]
    let nameStr = params.displayName as NSString
    nameStr.draw(at: CGPoint(x: cardX + 40, y: cardY + 42), withAttributes: nameAttrs)
    var cursorX = cardX + 40 + nameStr.size(withAttributes: nameAttrs).width + 10
    if params.hasSeal {
        drawVerifiedSealCG(in: ctx, x: cursorX, y: cardY + 48, size: 32, isOrg: params.isOrg, isGov: params.isGov, phase: phase, animated: animated)
        cursorX += 40
    }
    if let org = params.affiliatedOrg {
        drawAffiliateBadgeCG(in: ctx, x: cursorX, y: cardY + 49, size: 30, orgName: org, image: params.affiliateImage)
    }

    let joinedAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 19, weight: .semibold),
        .foregroundColor: uiColor(hex: 0x5E5E66),
    ]
    (params.joinedLabel as NSString).draw(at: CGPoint(x: cardX + 40, y: cardY + 98), withAttributes: joinedAttrs)

    // Top-right borderless finish-adaptive Kruz logo
    let logoCx = cardX + cardW - 74
    let logoCy = cardY + 66
    drawKruzMarkCG(in: ctx, left: logoCx - 33, top: logoCy - 33, size: 66, fill: uiColor(hex: f.logoFillHex), eyeFill: uiColor(hex: f.logoEyeHex))
    let campAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 16, weight: .bold),
        .foregroundColor: uiColor(hex: 0x5E5E66),
    ]
    let campStr = params.campusLabel.prefix(10).uppercased().map(String.init).joined(separator: " ") as NSString
    campStr.draw(at: CGPoint(x: logoCx - campStr.size(withAttributes: campAttrs).width / 2, y: logoCy + 36), withAttributes: campAttrs)

    // Dashed perforation seam
    ctx.saveGState()
    ctx.setStrokeColor(uiColor(hex: f.inkHex, alpha: f.seamOpacity).cgColor)
    ctx.setLineWidth(2)
    ctx.setLineDash(phase: 0, lengths: [8, 8])
    ctx.move(to: CGPoint(x: cardX + 26, y: lowerY + 1))
    ctx.addLine(to: CGPoint(x: cardX + cardW - 26, y: lowerY + 1))
    ctx.strokePath()
    ctx.restoreGState()

    // Lower header (no bullet dot, NO embossed circular Kruz disc)
    let eyeAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 15, weight: .bold),
        .foregroundColor: uiColor(hex: f.inkHex, alpha: f.mutedOpacity),
    ]
    (params.identityLabel.uppercased() as NSString).draw(at: CGPoint(x: cardX + 40, y: lowerY + 112), withAttributes: eyeAttrs)
    let titleAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 35, weight: .heavy),
        .foregroundColor: uiColor(hex: f.inkHex),
    ]
    ("Profile Pass" as NSString).draw(at: CGPoint(x: cardX + 40, y: lowerY + 132), withAttributes: titleAttrs)

    // Corner-bracketed QR code
    let qrBox: CGFloat = 216
    let qrPad: CGFloat = 14
    let qrX = cardX + 40
    let qrY = lowerY + 190
    let bLen: CGFloat = 18
    ctx.setStrokeColor(uiColor(hex: f.inkHex, alpha: f.mutedOpacity).cgColor)
    ctx.setLineWidth(3)
    ctx.beginPath()
    ctx.move(to: CGPoint(x: qrX, y: qrY + bLen)); ctx.addLine(to: CGPoint(x: qrX, y: qrY)); ctx.addLine(to: CGPoint(x: qrX + bLen, y: qrY))
    ctx.move(to: CGPoint(x: qrX + qrBox - bLen, y: qrY)); ctx.addLine(to: CGPoint(x: qrX + qrBox, y: qrY)); ctx.addLine(to: CGPoint(x: qrX + qrBox, y: qrY + bLen))
    ctx.move(to: CGPoint(x: qrX, y: qrY + qrBox - bLen)); ctx.addLine(to: CGPoint(x: qrX, y: qrY + qrBox)); ctx.addLine(to: CGPoint(x: qrX + bLen, y: qrY + qrBox))
    ctx.move(to: CGPoint(x: qrX + qrBox - bLen, y: qrY + qrBox)); ctx.addLine(to: CGPoint(x: qrX + qrBox, y: qrY + qrBox)); ctx.addLine(to: CGPoint(x: qrX + qrBox, y: qrY + qrBox - bLen))
    ctx.strokePath()
    if let qrImg = params.qrImage {
        ctx.interpolationQuality = .none
        qrImg.draw(in: CGRect(x: qrX + qrPad, y: qrY + qrPad, width: qrBox - qrPad * 2, height: qrBox - qrPad * 2))
        ctx.interpolationQuality = .default
    }

    // 3-row spec stack
    let specX = qrX + qrBox + 34
    let specRight = cardX + cardW - 40
    let specLblAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 15, weight: .bold),
        .foregroundColor: uiColor(hex: f.inkHex, alpha: f.mutedOpacity),
    ]
    let specValAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 24, weight: .heavy),
        .foregroundColor: uiColor(hex: f.inkHex),
    ]
    let specs: [(String, String)] = [
        ("USERNAME", "@\(params.cleanHandle)"),
        ("CAMPUS", params.campusLabel),
        ("KRUZ ID", params.passId),
    ]
    for (idx, item) in specs.enumerated() {
        let sy = qrY + 8 + CGFloat(idx) * 70
        (item.0 as NSString).draw(at: CGPoint(x: specX, y: sy), withAttributes: specLblAttrs)
        (String(item.1.prefix(18)) as NSString).draw(at: CGPoint(x: specX, y: sy + 21), withAttributes: specValAttrs)
        if idx < 2 {
            ctx.setStrokeColor(uiColor(hex: f.inkHex, alpha: f.dividerOpacity).cgColor)
            ctx.setLineWidth(1.5)
            ctx.move(to: CGPoint(x: specX, y: sy + 54))
            ctx.addLine(to: CGPoint(x: specRight, y: sy + 54))
            ctx.strokePath()
        }
    }

    // Footer bar: plain affiliation text (no duplicate badge icon) + borderless Code 128B barcode
    let stripLineY = lowerY + 424
    let stripMidY = lowerY + 453
    ctx.setStrokeColor(uiColor(hex: f.inkHex, alpha: f.dividerOpacity).cgColor)
    ctx.setLineWidth(1.5)
    ctx.move(to: CGPoint(x: cardX + 40, y: stripLineY))
    ctx.addLine(to: CGPoint(x: cardX + cardW - 40, y: stripLineY))
    ctx.strokePath()

    if let org = params.affiliatedOrg {
        let prefAttrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: 17, weight: .semibold),
            .foregroundColor: uiColor(hex: f.inkHex, alpha: f.mutedOpacity),
        ]
        let orgAttrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: 17, weight: .heavy),
            .foregroundColor: uiColor(hex: f.inkHex),
        ]
        let pref = "Affiliated with " as NSString
        let pSz = pref.size(withAttributes: prefAttrs)
        pref.draw(at: CGPoint(x: cardX + 40, y: stripMidY - pSz.height / 2), withAttributes: prefAttrs)
        (String(org.prefix(22)) as NSString).draw(at: CGPoint(x: cardX + 40 + pSz.width, y: stripMidY - pSz.height / 2), withAttributes: orgAttrs)
    } else {
        let serAttrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: 13.5, weight: .heavy),
            .foregroundColor: uiColor(hex: f.inkHex, alpha: f.mutedOpacity),
        ]
        let ser = "K R U Z   P A S S   ·   E S T .   2 0 2 6" as NSString
        let sSz = ser.size(withAttributes: serAttrs)
        ser.draw(at: CGPoint(x: cardX + 40, y: stripMidY - sSz.height / 2), withAttributes: serAttrs)
    }

    // Borderless Code 128B barcode
    let barAreaW: CGFloat = 226
    let barH: CGFloat = 24
    let barStartX = cardX + cardW - 40 - barAreaW
    let barTop = stripMidY - barH / 2
    let modW = barAreaW / CGFloat(params.barcode.totalModules)
    ctx.setFillColor(uiColor(hex: f.inkHex).cgColor)
    for bar in params.barcode.bars {
        ctx.fill(CGRect(x: barStartX + CGFloat(bar.x) * modW, y: barTop, width: CGFloat(bar.width) * modW, height: barH))
    }

    ctx.restoreGState()

    if !t.isDark {
        ctx.saveGState()
        ctx.setStrokeColor(t.cardBorder.cgColor)
        ctx.setLineWidth(2)
        ctx.addPath(shellPath.cgPath)
        ctx.strokePath()
        ctx.restore()
    }

    // Punch notches (r=12)
    ctx.setFillColor(t.backdrop.cgColor)
    ctx.fillEllipse(in: CGRect(x: cardX - 12, y: lowerY - 12, width: 24, height: 24))
    ctx.fillEllipse(in: CGRect(x: cardX + cardW - 12, y: lowerY - 12, width: 24, height: 24))
    if !t.isDark {
        ctx.saveGState()
        ctx.addPath(shellPath.cgPath)
        ctx.clip()
        ctx.setStrokeColor(t.cardBorder.cgColor)
        ctx.setLineWidth(2)
        ctx.strokeEllipse(in: CGRect(x: cardX - 12, y: lowerY - 12, width: 24, height: 24))
        ctx.strokeEllipse(in: CGRect(x: cardX + cardW - 12, y: lowerY - 12, width: 24, height: 24))
        ctx.restore()
    }

    // Elevated portrait (strictly org-only square frame)
    let avSize: CGFloat = 176
    let avX = W / 2 - avSize / 2
    let avY = lowerY - avSize * 0.52
    let avR: CGFloat = params.isSquareFrame ? round(avSize * 0.24) : avSize / 2
    let collarRect = CGRect(x: avX - 7, y: avY - 7, width: avSize + 14, height: avSize + 14)
    let collarR: CGFloat = params.isSquareFrame ? avR + 7 : (avSize + 14) / 2
    ctx.setFillColor(uiColor(hex: 0xF6F6F4).cgColor)
    ctx.addPath(UIBezierPath(roundedRect: collarRect, cornerRadius: collarR).cgPath)
    ctx.fillPath()

    let avRect = CGRect(x: avX, y: avY, width: avSize, height: avSize)
    ctx.saveGState()
    ctx.addPath(UIBezierPath(roundedRect: avRect, cornerRadius: avR).cgPath)
    ctx.clip()
    if let img = params.avatarImage {
        let sc = max(avSize / max(img.size.width, 1), avSize / max(img.size.height, 1))
        let dw = img.size.width * sc, dh = img.size.height * sc
        img.draw(in: CGRect(x: avX + (avSize - dw) / 2, y: avY + (avSize - dh) / 2, width: dw, height: dh))
    } else {
        ctx.setFillColor(uiColor(hex: 0x16161B).cgColor)
        ctx.fill(avRect)
        let initAttrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: 64, weight: .heavy),
            .foregroundColor: uiColor(hex: 0xF6F6F4),
        ]
        let iStr = params.initials as NSString
        let iSz = iStr.size(withAttributes: initAttrs)
        iStr.draw(at: CGPoint(x: avRect.midX - iSz.width / 2, y: avRect.midY - iSz.height / 2), withAttributes: initAttrs)
    }
    ctx.restoreGState()

    // Single unified white badge count pill inside upper plate
    let countAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 18, weight: .heavy),
        .foregroundColor: uiColor(hex: 0x0C0C0E),
    ]
    let cStr = params.clusterLabel as NSString
    let cSz = cStr.size(withAttributes: countAttrs)
    let pillH: CGFloat = 40
    let discD: CGFloat = 28
    let pillW = 6 + discD + 9 + cSz.width + 14
    let pillRight = cardX + cardW - 40
    let pillLeft = pillRight - pillW
    let pillY = lowerY - 62
    let pillPath = UIBezierPath(roundedRect: CGRect(x: pillLeft, y: pillY, width: pillW, height: pillH), cornerRadius: pillH / 2)
    ctx.setFillColor(UIColor.white.cgColor)
    ctx.addPath(pillPath.cgPath)
    ctx.fillPath()
    ctx.setStrokeColor(uiColor(hex: 0x0C0C0E, alpha: 0.10).cgColor)
    ctx.setLineWidth(1.5)
    ctx.addPath(pillPath.cgPath)
    ctx.strokePath()

    let discCx = pillLeft + 6 + discD / 2
    let discCy = pillY + pillH / 2
    ctx.setFillColor(uiColor(hex: 0x0C0C0E).cgColor)
    ctx.fillEllipse(in: CGRect(x: discCx - discD / 2, y: discCy - discD / 2, width: discD, height: discD))
    drawKruzMarkCG(in: ctx, left: discCx - 7, top: discCy - 7, size: 14, fill: uiColor(hex: 0xFF4F04), eyeFill: .white)
    cStr.draw(at: CGPoint(x: pillLeft + 6 + discD + 9, y: discCy - cSz.height / 2), withAttributes: countAttrs)

    // Profile Snapshot strip
    let snapY: CGFloat = 858
    let snapAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 20, weight: .semibold),
        .foregroundColor: t.snapLabel,
    ]
    ("Profile Snapshot" as NSString).draw(at: CGPoint(x: cardX + 4, y: snapY), withAttributes: snapAttrs)

    let tileGap: CGFloat = 16
    let tileW = (cardW - tileGap * 2) / 3
    let tileH: CGFloat = 104
    let tileY = snapY + 36
    let tiles = [
        (compactPassCount(params.followersCount), "Followers"),
        (compactPassCount(params.followingCount), "Following"),
        (compactPassCount(params.karmaCount), "Karma"),
    ]
    for (idx, tile) in tiles.enumerated() {
        let tx = cardX + CGFloat(idx) * (tileW + tileGap)
        let tPath = UIBezierPath(roundedRect: CGRect(x: tx, y: tileY, width: tileW, height: tileH), cornerRadius: 24)
        ctx.setFillColor((idx == 0 ? t.tilePrimaryBg : t.tileSecondaryBg).cgColor)
        ctx.addPath(tPath.cgPath); ctx.fillPath()
        ctx.setStrokeColor(t.tileBorder.cgColor)
        ctx.setLineWidth(1.5)
        ctx.addPath(tPath.cgPath); ctx.strokePath()

        let valAttrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: 34, weight: .heavy),
            .foregroundColor: t.tileValue,
        ]
        let lblAttrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: 18, weight: .semibold),
            .foregroundColor: t.tileLabel,
        ]
        (tile.0 as NSString).draw(at: CGPoint(x: tx + 22, y: tileY + 20), withAttributes: valAttrs)
        (tile.1 as NSString).draw(at: CGPoint(x: tx + 22, y: tileY + 64), withAttributes: lblAttrs)
    }

    // Quiet footer URL
    let urlAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 18, weight: .semibold),
        .foregroundColor: t.footerUrl,
    ]
    let cleanUrl = params.shareUrl.replacingOccurrences(of: "https://", with: "").replacingOccurrences(of: "http://", with: "") as NSString
    cleanUrl.draw(at: CGPoint(x: W / 2 - cleanUrl.size(withAttributes: urlAttrs).width / 2, y: H - 46), withAttributes: urlAttrs)
}

private func renderKruzPassPNG(params: PassRenderParams) -> UIImage {
    let fmt = UIGraphicsImageRendererFormat()
    fmt.scale = 1.0
    fmt.opaque = true
    let renderer = UIGraphicsImageRenderer(size: CGSize(width: passPngW, height: passPngH), format: fmt)
    return renderer.image { rc in
        rc.cgContext.interpolationQuality = .high
        rc.cgContext.scaleBy(x: passPngW / passStageW, y: passPngH / passStageH)
        drawKruzPassFrame(in: rc.cgContext, params: params, phase: 0, animated: false)
    }
}

private func renderKruzPassPDF(params: PassRenderParams) -> Data {
    let renderer = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 540, height: 740))
    return renderer.pdfData { pdf in
        pdf.beginPage()
        pdf.cgContext.scaleBy(x: 540.0 / passStageW, y: 740.0 / passStageH)
        drawKruzPassFrame(in: pdf.cgContext, params: params, phase: 0, animated: false)
    }
}

private func renderKruzPassMP4(params: PassRenderParams, cleanHandle: String) async -> URL? {
    let safeName = cleanHandle.filter { $0.isLetter || $0.isNumber || $0 == "_" || $0 == "-" }
    let outURL = FileManager.default.temporaryDirectory
        .appendingPathComponent("kruz-pass-\(safeName.isEmpty ? "user" : safeName).mp4")
    try? FileManager.default.removeItem(at: outURL)

    let width = passVideoW
    let height = passVideoH
    guard let writer = try? AVAssetWriter(outputURL: outURL, fileType: .mp4) else { return nil }
    let settings: [String: Any] = [
        AVVideoCodecKey: AVVideoCodecType.h264,
        AVVideoWidthKey: width,
        AVVideoHeightKey: height,
        AVVideoCompressionPropertiesKey: [
            AVVideoAverageBitRateKey: passVideoBitrate,
            AVVideoMaxKeyFrameIntervalKey: passVideoFPS,
            AVVideoProfileLevelKey: AVVideoProfileLevelH264HighAutoLevel,
        ],
    ]
    let input = AVAssetWriterInput(mediaType: .video, outputSettings: settings)
    input.expectsMediaDataInRealTime = false
    let attrs: [String: Any] = [
        kCVPixelBufferPixelFormatTypeKey as String: Int(kCVPixelFormatType_32ARGB),
        kCVPixelBufferWidthKey as String: width,
        kCVPixelBufferHeightKey as String: height,
    ]
    let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: input, sourcePixelBufferAttributes: attrs)
    guard writer.canAdd(input) else { return nil }
    writer.add(input)
    guard writer.startWriting() else { return nil }
    writer.startSession(atSourceTime: .zero)

    let totalFrames = passVideoFPS * passVideoSeconds
    for i in 0..<totalFrames {
        while !input.isReadyForMoreMediaData {
            try? await Task.sleep(nanoseconds: 5_000_000)
        }
        guard let pool = adaptor.pixelBufferPool else { continue }
        var pbOpt: CVPixelBuffer?
        guard CVPixelBufferPoolCreatePixelBuffer(nil, pool, &pbOpt) == kCVReturnSuccess,
              let pb = pbOpt else { continue }

        CVPixelBufferLockBaseAddress(pb, [])
        if let base = CVPixelBufferGetBaseAddress(pb) {
            let bpr = CVPixelBufferGetBytesPerRow(pb)
            if let ctx = CGContext(
                data: base,
                width: width,
                height: height,
                bitsPerComponent: 8,
                bytesPerRow: bpr,
                space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGImageAlphaInfo.noneSkipFirst.rawValue
            ) {
                ctx.translateBy(x: 0, y: CGFloat(height))
                ctx.scaleBy(x: 1, y: -1)
                ctx.scaleBy(x: CGFloat(width) / passStageW, y: CGFloat(height) / passStageH)
                ctx.interpolationQuality = .high
                let phase = CGFloat(i) / CGFloat(totalFrames)
                UIGraphicsPushContext(ctx)
                drawKruzPassFrame(in: ctx, params: params, phase: phase, animated: true)
                UIGraphicsPopContext()
            }
        }
        CVPixelBufferUnlockBaseAddress(pb, [])
        let pts = CMTime(value: Int64(i), timescale: Int32(passVideoFPS))
        adaptor.append(pb, withPresentationTime: pts)
    }

    input.markAsFinished()
    await withCheckedContinuation { (cont: CheckedContinuation<Void, Never>) in
        writer.finishWriting { cont.resume() }
    }
    return writer.status == .completed ? outURL : nil
}

private func writeTempPngFile(image: UIImage, cleanHandle: String) -> URL? {
    guard let data = image.pngData() else { return nil }
    let safeName = cleanHandle.filter { $0.isLetter || $0.isNumber || $0 == "_" || $0 == "-" }
    let url = FileManager.default.temporaryDirectory
        .appendingPathComponent("kruz-pass-\(safeName.isEmpty ? "user" : safeName).png")
    do {
        try data.write(to: url, options: .atomic)
        return url
    } catch {
        return nil
    }
}

private func writeTempPdfFile(data: Data, cleanHandle: String) -> URL? {
    let safeName = cleanHandle.filter { $0.isLetter || $0.isNumber || $0 == "_" || $0 == "-" }
    let url = FileManager.default.temporaryDirectory
        .appendingPathComponent("kruz-pass-\(safeName.isEmpty ? "user" : safeName).pdf")
    do {
        try data.write(to: url, options: .atomic)
        return url
    } catch {
        return nil
    }
}
#endif

/// Unified 27:37 Kruz Pass profile share card (Web/Android/iOS parity, Image, Video, PDF, Link).
struct ProfileShareCardView: View {
    let palette: KruzPalette
    let profile: KruzUserProfile
    var achievementsCount: Int = 0
    var isSelf: Bool = false
    var onFinishChange: ((String) -> Void)? = nil
    var onToast: ((String) -> Void)? = nil

    @Environment(\.dismiss) private var dismiss
    @State private var finish: KruzPassFinish = .flame
    @State private var viewMode: String = "card"
    @State private var isPlaying: Bool = true
    @State private var copied = false
    @State private var busyAction: String? = nil
    @State private var exportMenu: String? = nil
    @State private var shareItems: [Any] = []
    @State private var showOsShare = false
    @State private var exportFileURLs: [URL] = []
    @State private var showFileExporter = false
    #if canImport(UIKit)
    @State private var cachedAvatarImg: UIImage? = nil
    @State private var cachedAffImg: UIImage? = nil
    #endif

    private var cleanHandle: String {
        let raw = profile.handle.trimmingCharacters(in: .whitespacesAndNewlines)
        let stripped = raw.hasPrefix("@") ? String(raw.dropFirst()) : raw
        return stripped.isEmpty ? "kruz" : stripped
    }

    private var shareUrl: String { KruzBackendClient.shared.profileShareURL(cleanHandle) }
    private var passId: String { formatKruzPassId(profile.id.isEmpty ? cleanHandle : profile.id) }
    private var encodedBarcode: EncodedCode128 { encodeCode128B(passId) }

    // Strict org-only square profile frame & Premium+ single affiliate badge
    private var isOrg: Bool { profile.tier.isOrg }
    private var isGov: Bool { profile.tier.isGov }
    private var isVerified: Bool { profile.tier.isVerified }
    private var hasSeal: Bool { isVerified || isOrg || isGov }
    private var isSquareAvatar: Bool { isOrg && profile.isSquareAvatar }
    private var cleanAffOrg: String? {
        let t = (profile.affiliatedOrg ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return (t.isEmpty || t.lowercased() == "null") ? nil : t
    }
    private var canShowAffiliate: Bool { hasSeal && cleanAffOrg != nil }

    private var campusLabel: String {
        let c = profile.campus.trimmingCharacters(in: .whitespacesAndNewlines)
        if !c.isEmpty && c.uppercased() != "ALL" { return c }
        let loc = profile.location.trimmingCharacters(in: .whitespacesAndNewlines)
        return loc.isEmpty ? "Kruz" : loc
    }

    private var joinedLabel: String {
        let fmt = formatPassJoinedDate(profile.joinedAt)
        return fmt.isEmpty ? "@\(cleanHandle)" : "Joined \(fmt)"
    }

    private var identityLabel: String {
        if isGov { return "Campus & SUG Official" }
        if isOrg { return "Verified Organization" }
        if isVerified { return "Verified Member" }
        return "Kruz Identity"
    }

    private var safeDisplayName: String {
        let t = profile.displayName.trimmingCharacters(in: .whitespacesAndNewlines)
        return String((t.isEmpty ? cleanHandle : t).prefix(16))
    }

    private var clusterLabel: String {
        achievementsCount > 0 ? compactPassCount(achievementsCount) : compactPassCount(profile.followersCount)
    }

    private func selectFinish(_ next: KruzPassFinish) {
        finish = next
        if isSelf { onFinishChange?(next.rawValue) }
    }

    var body: some View {
        ZStack {
            palette.bgCanvas.ignoresSafeArea()

            ScrollView(showsIndicators: false) {
                VStack(spacing: 12) {
                    // Top studio bar: Close + Card/Video switch + Download
                    HStack {
                        Button { dismiss() } label: {
                            Image(systemName: "xmark")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                                .frame(width: 36, height: 36)
                                .background(Circle().fill(palette.bgSubtle))
                                .overlay(Circle().stroke(palette.borderHairline, lineWidth: 1))
                        }
                        Spacer()
                        HStack(spacing: 2) {
                            ForEach([("card", "Card"), ("video", "Video")], id: \.0) { id, label in
                                Button { viewMode = id } label: {
                                    Text(label)
                                        .font(.system(size: 12, weight: .bold))
                                        .foregroundColor(viewMode == id ? .white : palette.inkSecondary)
                                        .padding(.horizontal, 14)
                                        .padding(.vertical, 5)
                                        .background(Capsule().fill(viewMode == id ? Color(hex: 0xFF4F04) : .clear))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(3)
                        .background(Capsule().fill(palette.bgSubtle))
                        .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                        Spacer()
                        Button { exportMenu = "download" } label: {
                            Image(systemName: "arrow.down.to.line")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                                .frame(width: 36, height: 36)
                                .background(Circle().fill(palette.bgSubtle))
                                .overlay(Circle().stroke(palette.borderHairline, lineWidth: 1))
                        }
                        .disabled(busyAction != nil)
                    }

                    // Exact unified 27:37 Pass Frame
                    GeometryReader { geo in
                        let s = geo.size.width / passStageW
                        if viewMode == "card" {
                            cardStage(scale: s)
                        } else {
                            videoStage(scale: s)
                        }
                    }
                    .aspectRatio(passStageW / passStageH, contentMode: .fit)
                    .clipShape(RoundedRectangle(cornerRadius: 22))
                    .overlay(RoundedRectangle(cornerRadius: 22).stroke(palette.borderHairline, lineWidth: 1))
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
                .frame(maxWidth: 420)
                .frame(maxWidth: .infinity)
            }

            if let mode = exportMenu {
                ZStack(alignment: .bottom) {
                    Color.black.opacity(palette.isDark ? 0.62 : 0.42).ignoresSafeArea().onTapGesture { exportMenu = nil }
                    VStack(spacing: 8) {
                        HStack {
                            Text(mode == "download" ? "Download Kruz Pass" : "Share Kruz Pass")
                                .font(.system(size: 15, weight: .heavy))
                                .foregroundColor(palette.inkPrimary)
                            Spacer()
                            Button { exportMenu = nil } label: {
                                Image(systemName: "xmark")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                                    .frame(width: 30, height: 30)
                                    .background(Circle().fill(palette.bgCard))
                            }
                        }
                        .padding(.horizontal, 6)
                        .padding(.bottom, 2)

                        if mode == "download" {
                            exportOptionRow(icon: "photo", title: "Image (PNG)", subtitle: "Save pass as image", accent: true) { exportImage(saveOnly: true) }
                            exportOptionRow(icon: "video", title: "Video", subtitle: "Animated motion pass", accent: false) { exportVideo(saveOnly: true) }
                            exportOptionRow(icon: "doc.richtext", title: "PDF Document", subtitle: "Print & share-ready PDF", accent: false) { exportPdf(saveOnly: true) }
                        } else {
                            exportOptionRow(icon: "photo", title: "Share as Image (PNG)", subtitle: "Best for socials & chats", accent: true) { exportImage(saveOnly: false) }
                            exportOptionRow(icon: "video", title: "Share as Video", subtitle: "Smooth looping card video", accent: false) { exportVideo(saveOnly: false) }
                            exportOptionRow(icon: "doc.richtext", title: "Share as PDF", subtitle: "Send as printable document", accent: false) { exportPdf(saveOnly: false) }
                            exportOptionRow(
                                icon: "link",
                                title: "Share Profile Link",
                                subtitle: shareUrl.replacingOccurrences(of: "https://", with: "").replacingOccurrences(of: "http://", with: ""),
                                accent: false
                            ) {
                                exportMenu = nil
                                shareItems = [shareUrl]
                                showOsShare = true
                            }
                        }
                    }
                    .padding(14)
                    .frame(maxWidth: 400)
                    .background(RoundedRectangle(cornerRadius: 22).fill(palette.sheetBg))
                    .overlay(RoundedRectangle(cornerRadius: 22).stroke(palette.borderHairline, lineWidth: 1))
                    .padding(.horizontal, 16)
                    .padding(.bottom, 22)
                }
            }
        }
        .onAppear { finish = KruzPassFinish.parse(profile.passFinish) }
        #if canImport(UIKit)
        .task(id: "\(profile.avatarUrl ?? "")|\(profile.affiliatedOrgAvatarUrl ?? "")") {
            async let av = loadRemoteUIImage(profile.avatarUrl)
            async let af = loadRemoteUIImage(profile.affiliatedOrgAvatarUrl)
            cachedAvatarImg = await av
            cachedAffImg = await af
        }
        .sheet(isPresented: $showOsShare) {
            SystemActivityShareSheet(items: shareItems)
        }
        .sheet(isPresented: $showFileExporter) {
            SystemDocumentExportSheet(urls: exportFileURLs)
        }
        #endif
    }

    @ViewBuilder
    private func cardStage(scale s: CGFloat) -> some View {
        ZStack(alignment: .topLeading) {
            palette.bgCanvas

            // Header wordmark
            HStack(spacing: 10 * s) {
                PassKruzMarkView(fill: Color(hex: 0xFF4F04), eyeFill: .white)
                    .frame(width: 28 * s, height: 28 * s)
                Text("Kruz Pass")
                    .font(.system(size: 28 * s, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
            }
            .frame(width: passStageW * s)
            .offset(y: 38 * s)

            // Unified clipped shell
            ZStack(alignment: .topLeading) {
                // Upper warm alabaster plate with dot grid
                ZStack(alignment: .topLeading) {
                    Color(hex: 0xF6F6F4)
                    Canvas { ctx, size in
                        let step = 22 * s
                        var gx = 18 * s
                        while gx < size.width {
                            var gy = 18 * s
                            while gy < size.height {
                                ctx.fill(Path(ellipseIn: CGRect(x: gx - 1.35 * s, y: gy - 1.35 * s, width: 2.7 * s, height: 2.7 * s)), with: .color(Color(hex: 0x0C0C0E).opacity(0.055)))
                                gy += step
                            }
                            gx += step
                        }
                    }

                    // Name + verified rosette + SINGLE affiliate badge
                    HStack(spacing: 8 * s) {
                        Text(safeDisplayName)
                            .font(.system(size: 43 * s, weight: .heavy))
                            .foregroundColor(Color(hex: 0x0C0C0E))
                            .lineLimit(1)
                        if hasSeal {
                            KruzVerifiedBadge(size: 32 * s, isOrg: isOrg, isGov: isGov, palette: palette)
                        }
                        if canShowAffiliate, let org = cleanAffOrg {
                            KruzAffiliateBadge(orgName: org, avatarUrl: profile.affiliatedOrgAvatarUrl, size: 30 * s, palette: palette)
                        }
                    }
                    .frame(maxWidth: 460 * s, alignment: .leading)
                    .offset(x: 40 * s, y: 42 * s)

                    Text(joinedLabel)
                        .font(.system(size: 19 * s, weight: .semibold).monospacedDigit())
                        .foregroundColor(Color(hex: 0x5E5E66))
                        .offset(x: 40 * s, y: 98 * s)

                    // Top-right borderless finish-adaptive Kruz logo
                    VStack(spacing: 6 * s) {
                        PassKruzMarkView(fill: finish.logoFill, eyeFill: finish.logoEye)
                            .frame(width: 64 * s, height: 56 * s)
                        Text(campusLabel.prefix(10).uppercased())
                            .font(.system(size: 15 * s, weight: .bold))
                            .tracking(2 * s)
                            .foregroundColor(Color(hex: 0x5E5E66))
                            .lineLimit(1)
                    }
                    .frame(width: 66 * s)
                    .offset(x: (676 - 41 - 66) * s, y: 33 * s)

                    // Single unified white badge count pill inside upper plate
                    HStack(spacing: 9 * s) {
                        ZStack {
                            Circle().fill(Color(hex: 0x0C0C0E)).frame(width: 28 * s, height: 28 * s)
                            PassKruzMarkView(fill: Color(hex: 0xFF4F04), eyeFill: .white)
                                .frame(width: 14 * s, height: 14 * s)
                        }
                        Text(clusterLabel)
                            .font(.system(size: 18 * s, weight: .heavy).monospacedDigit())
                            .foregroundColor(Color(hex: 0x0C0C0E))
                    }
                    .padding(.leading, 6 * s)
                    .padding(.trailing, 14 * s)
                    .frame(height: 40 * s)
                    .background(Capsule().fill(Color.white))
                    .overlay(Capsule().stroke(Color(hex: 0x0C0C0E).opacity(0.10), lineWidth: 1.5 * s))
                    .frame(width: 636 * s, height: 228 * s, alignment: .bottomTrailing)
                }
                .frame(width: 676 * s, height: 250 * s)

                // Lower solid matte accent plate
                ZStack(alignment: .topLeading) {
                    finish.lowerBg

                    // Dashed seam
                    Path { p in
                        p.move(to: CGPoint(x: 26 * s, y: s))
                        p.addLine(to: CGPoint(x: 650 * s, y: s))
                    }
                    .stroke(finish.seamDash, style: StrokeStyle(lineWidth: 2 * s, dash: [8 * s, 8 * s]))

                    VStack(alignment: .leading, spacing: 2 * s) {
                        Text(identityLabel.uppercased())
                            .font(.system(size: 15 * s, weight: .bold))
                            .foregroundColor(finish.muted)
                        Text("Profile Pass")
                            .font(.system(size: 35 * s, weight: .heavy))
                            .foregroundColor(finish.ink)
                    }
                    .offset(x: 40 * s, y: 108 * s)

                    // Interactive Copy / Share / Download buttons
                    HStack(spacing: 12 * s) {
                        Button {
                            #if canImport(UIKit)
                            UIPasteboard.general.string = shareUrl
                            #endif
                            copied = true
                            onToast?("Profile link copied")
                            DispatchQueue.main.asyncAfter(deadline: .now() + 1.8) { copied = false }
                        } label: {
                            Image(systemName: copied ? "checkmark" : "link")
                                .font(.system(size: 19 * s, weight: .bold))
                                .foregroundColor(finish.ink)
                                .frame(width: 52 * s, height: 52 * s)
                                .overlay(Circle().stroke(finish.outline, lineWidth: 2 * s))
                        }
                        Button { exportMenu = "share" } label: {
                            Image(systemName: "square.and.arrow.up")
                                .font(.system(size: 20 * s, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 58 * s, height: 58 * s)
                                .background(Circle().fill(finish.primaryBtnBg))
                        }
                        .disabled(busyAction != nil)
                        Button { exportMenu = "download" } label: {
                            Image(systemName: "arrow.down.to.line")
                                .font(.system(size: 19 * s, weight: .bold))
                                .foregroundColor(finish.ink)
                                .frame(width: 52 * s, height: 52 * s)
                                .overlay(Circle().stroke(finish.outline, lineWidth: 2 * s))
                        }
                        .disabled(busyAction != nil)
                    }
                    .frame(width: 636 * s, alignment: .trailing)
                    .offset(y: 110 * s)

                    // Corner-bracketed QR code
                    ZStack {
                        Canvas { ctx, size in
                            let b = 18 * s
                            var bp = Path()
                            bp.move(to: CGPoint(x: 0, y: b)); bp.addLine(to: .zero); bp.addLine(to: CGPoint(x: b, y: 0))
                            bp.move(to: CGPoint(x: size.width - b, y: 0)); bp.addLine(to: CGPoint(x: size.width, y: 0)); bp.addLine(to: CGPoint(x: size.width, y: b))
                            bp.move(to: CGPoint(x: 0, y: size.height - b)); bp.addLine(to: CGPoint(x: 0, y: size.height)); bp.addLine(to: CGPoint(x: b, y: size.height))
                            bp.move(to: CGPoint(x: size.width - b, y: size.height)); bp.addLine(to: CGPoint(x: size.width, y: size.height)); bp.addLine(to: CGPoint(x: size.width, y: size.height - b))
                            ctx.stroke(bp, with: .color(finish.muted), lineWidth: 3 * s)
                        }
                        qrPreview
                            .padding(14 * s)
                    }
                    .frame(width: 216 * s, height: 216 * s)
                    .offset(x: 40 * s, y: 190 * s)

                    // 3-row hairline-divided spec stack
                    VStack(alignment: .leading, spacing: 0) {
                        specRow(label: "USERNAME", value: "@\(cleanHandle)", scale: s, showDivider: true)
                        specRow(label: "CAMPUS", value: campusLabel, scale: s, showDivider: true)
                        specRow(label: "KRUZ ID", value: passId, scale: s, showDivider: false)
                    }
                    .frame(width: 346 * s)
                    .offset(x: 290 * s, y: 198 * s)

                    // Footer bar: plain affiliation text (NO duplicate badge icon) + borderless Code 128B barcode
                    VStack(spacing: 0) {
                        Rectangle().fill(finish.divider).frame(height: 1.5 * s)
                        HStack(spacing: 12 * s) {
                            if canShowAffiliate, let org = cleanAffOrg {
                                (Text("Affiliated with ").foregroundColor(finish.muted).fontWeight(.semibold)
                                    + Text(org).foregroundColor(finish.ink).fontWeight(.heavy))
                                    .font(.system(size: 17 * s))
                                    .lineLimit(1)
                            } else {
                                Text("KRUZ PASS · EST. 2026")
                                    .font(.system(size: 13.5 * s, weight: .heavy))
                                    .tracking(2 * s)
                                    .foregroundColor(finish.muted)
                                    .lineLimit(1)
                            }
                            Spacer(minLength: 4 * s)
                            Canvas { ctx, size in
                                let modW = size.width / CGFloat(encodedBarcode.totalModules)
                                for bar in encodedBarcode.bars {
                                    ctx.fill(Path(CGRect(x: CGFloat(bar.x) * modW, y: 0, width: CGFloat(bar.width) * modW, height: size.height)), with: .color(finish.ink))
                                }
                            }
                            .frame(width: 226 * s, height: 24 * s)
                        }
                        .frame(maxHeight: .infinity)
                    }
                    .frame(width: 596 * s, height: 58 * s)
                    .offset(x: 40 * s, y: 424 * s)
                }
                .frame(width: 676 * s, height: 482 * s)
                .offset(y: 250 * s)

                // Semicircular punch notches (r=12)
                Circle()
                    .fill(palette.bgCanvas)
                    .overlay(Circle().stroke(palette.isDark ? Color.clear : Color.black.opacity(0.12), lineWidth: 1.5 * s))
                    .frame(width: 24 * s, height: 24 * s)
                    .offset(x: -12 * s, y: 238 * s)
                Circle()
                    .fill(palette.bgCanvas)
                    .overlay(Circle().stroke(palette.isDark ? Color.clear : Color.black.opacity(0.12), lineWidth: 1.5 * s))
                    .frame(width: 24 * s, height: 24 * s)
                    .offset(x: (676 - 12) * s, y: 238 * s)
            }
            .frame(width: 676 * s, height: 732 * s)
            .clipShape(RoundedRectangle(cornerRadius: 52 * s))
            .overlay(RoundedRectangle(cornerRadius: 52 * s).stroke(palette.isDark ? Color.clear : Color.black.opacity(0.12), lineWidth: 1.5 * s))
            .offset(x: 52 * s, y: 92 * s)

            // Elevated portrait (strictly org-only square frame)
            portraitView(scale: s)
                .offset(x: 295 * s, y: 243 * s)

            // Snapshot strip + finish selector dots
            VStack(alignment: .leading, spacing: 16 * s) {
                HStack {
                    Text("Profile Snapshot")
                        .font(.system(size: 20 * s, weight: .semibold))
                        .foregroundColor(palette.inkSecondary)
                    Spacer()
                    HStack(spacing: 12 * s) {
                        ForEach(KruzPassFinish.allCases) { item in
                            Button { selectFinish(item) } label: {
                                Circle()
                                    .fill(item.swatch)
                                    .frame(width: 28 * s, height: 28 * s)
                                    .overlay(Circle().stroke(item == finish ? palette.inkPrimary : palette.borderStrong, lineWidth: (item == finish ? 3.5 : 2) * s))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .padding(.horizontal, 4 * s)

                HStack(spacing: 16 * s) {
                    snapshotTile(value: compactPassCount(profile.followersCount), label: "Followers", primary: true, scale: s)
                    snapshotTile(value: compactPassCount(profile.followingCount), label: "Following", primary: false, scale: s)
                    snapshotTile(value: compactPassCount(profile.karmaCount), label: "Karma", primary: false, scale: s)
                }
            }
            .frame(width: 676 * s)
            .offset(x: 52 * s, y: 858 * s)

            Text(shareUrl.replacingOccurrences(of: "https://", with: "").replacingOccurrences(of: "http://", with: ""))
                .font(.system(size: 18 * s, weight: .semibold))
                .foregroundColor(palette.inkMuted)
                .frame(width: passStageW * s)
                .offset(y: 1020 * s)
        }
    }

    @ViewBuilder
    private func videoStage(scale s: CGFloat) -> some View {
        #if canImport(UIKit)
        TimelineView(.animation(paused: !isPlaying)) { timeline in
            let elapsed = timeline.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: Double(passVideoSeconds))
            let phase = CGFloat(elapsed / Double(passVideoSeconds))
            let params = makeRenderParams()
            let frameImg: UIImage = {
                let fmt = UIGraphicsImageRendererFormat()
                fmt.scale = 1.0
                fmt.opaque = true
                return UIGraphicsImageRenderer(size: CGSize(width: passStageW, height: passStageH), format: fmt).image { rc in
                    drawKruzPassFrame(in: rc.cgContext, params: params, phase: phase, animated: true)
                }
            }()
            Image(uiImage: frameImg)
                .resizable()
                .scaledToFit()
                .onTapGesture { isPlaying.toggle() }
        }
        #else
        cardStage(scale: s)
        #endif
    }

    #if canImport(UIKit)
    private func makeRenderParams() -> PassRenderParams {
        PassRenderParams(
            displayName: safeDisplayName,
            initials: passInitials(name: safeDisplayName, handle: cleanHandle),
            cleanHandle: cleanHandle,
            shareUrl: shareUrl,
            passId: passId,
            campusLabel: campusLabel,
            joinedLabel: joinedLabel,
            identityLabel: identityLabel,
            clusterLabel: clusterLabel,
            hasSeal: hasSeal,
            isOrg: isOrg,
            isGov: isGov,
            isSquareFrame: isSquareAvatar,
            affiliatedOrg: canShowAffiliate ? cleanAffOrg : nil,
            followersCount: profile.followersCount,
            followingCount: profile.followingCount,
            karmaCount: profile.karmaCount,
            finish: finish,
            stageTheme: PassStageTheme(palette: palette),
            avatarImage: cachedAvatarImg,
            affiliateImage: cachedAffImg,
            qrImage: makeKruzQRCodeImage(payload: shareUrl, inkHex: finish.inkHex, targetSize: 720),
            barcode: encodedBarcode
        )
    }
    #endif

    @ViewBuilder
    private func portraitView(scale s: CGFloat) -> some View {
        let outerR: CGFloat = isSquareAvatar ? 49 * s : 95 * s
        let innerR: CGFloat = isSquareAvatar ? 42 * s : 88 * s
        ZStack {
            RoundedRectangle(cornerRadius: outerR).fill(Color(hex: 0xF6F6F4)).frame(width: 190 * s, height: 190 * s)
            Group {
                if let urlStr = profile.avatarUrl?.trimmingCharacters(in: .whitespacesAndNewlines),
                   !urlStr.isEmpty, urlStr.lowercased() != "null", let url = URL(string: urlStr) {
                    AsyncImage(url: url) { phase in
                        if let img = phase.image { img.resizable().scaledToFill() } else { monogramPortrait(scale: s) }
                    }
                } else {
                    monogramPortrait(scale: s)
                }
            }
            .frame(width: 176 * s, height: 176 * s)
            .clipShape(RoundedRectangle(cornerRadius: innerR))
        }
    }

    private func monogramPortrait(scale s: CGFloat) -> some View {
        ZStack {
            Color(hex: 0x16161B)
            Text(passInitials(name: safeDisplayName, handle: cleanHandle))
                .font(.system(size: 64 * s, weight: .heavy))
                .foregroundColor(Color(hex: 0xF6F6F4))
        }
    }

    @ViewBuilder
    private var qrPreview: some View {
        #if canImport(UIKit)
        if let qrImage = makeKruzQRCodeImage(payload: shareUrl, inkHex: finish.inkHex, targetSize: 280) {
            Image(uiImage: qrImage).interpolation(.none).resizable().scaledToFit()
        } else {
            RoundedRectangle(cornerRadius: 6).stroke(finish.outline, lineWidth: 1)
        }
        #else
        RoundedRectangle(cornerRadius: 6).stroke(finish.outline, lineWidth: 1)
        #endif
    }

    private func specRow(label: String, value: String, scale s: CGFloat, showDivider: Bool) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(label).font(.system(size: 15 * s, weight: .bold)).foregroundColor(finish.muted)
            Text(value).font(.system(size: 24 * s, weight: .heavy)).foregroundColor(finish.ink).lineLimit(1).padding(.top, 3 * s)
            Spacer(minLength: 0)
            if showDivider {
                Rectangle().fill(finish.divider).frame(height: 1.5 * s)
            }
        }
        .frame(height: 70 * s)
        .padding(.top, 6 * s)
    }

    private func snapshotTile(value: String, label: String, primary: Bool, scale s: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 8 * s) {
            Text(value).font(.system(size: 34 * s, weight: .heavy).monospacedDigit()).foregroundColor(palette.inkPrimary).lineLimit(1)
            Text(label).font(.system(size: 18 * s, weight: .semibold)).foregroundColor(palette.inkSecondary).lineLimit(1)
        }
        .padding(.horizontal, 22 * s)
        .frame(maxWidth: .infinity, alignment: .leading)
        .frame(height: 104 * s)
        .background(RoundedRectangle(cornerRadius: 24 * s).fill((primary && palette.isDark) ? palette.bgCard : palette.bgSubtle))
        .overlay(RoundedRectangle(cornerRadius: 24 * s).stroke(palette.borderHairline, lineWidth: 1.5 * s))
    }

    private func exportOptionRow(icon: String, title: String, subtitle: String, accent: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: icon)
                    .font(.system(size: 16, weight: .bold))
                    .foregroundColor(accent ? Color(hex: 0xFF4F04) : palette.inkPrimary)
                    .frame(width: 38, height: 38)
                    .background(RoundedRectangle(cornerRadius: 11).fill(accent ? Color(hex: 0xFF4F04).opacity(0.14) : (palette.isDark ? Color.white.opacity(0.08) : palette.bgCard)))
                VStack(alignment: .leading, spacing: 1) {
                    Text(title).font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                    Text(subtitle).font(.system(size: 12)).foregroundColor(palette.inkSecondary).lineLimit(1)
                }
                Spacer()
            }
            .padding(12)
            .background(RoundedRectangle(cornerRadius: 14).fill(palette.isDark ? palette.bgCard : palette.bgCanvas))
            .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.borderHairline, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private func exportImage(saveOnly: Bool) {
        exportMenu = nil
        #if canImport(UIKit)
        guard busyAction == nil else { return }
        busyAction = saveOnly ? "save-png" : "share-png"
        Task {
            let rendered = renderKruzPassPNG(params: makeRenderParams())
            await MainActor.run {
                if saveOnly {
                    if Bundle.main.object(forInfoDictionaryKey: "NSPhotoLibraryAddUsageDescription") != nil {
                        UIImageWriteToSavedPhotosAlbum(rendered, nil, nil, nil)
                        onToast?("Kruz Pass saved to Photos")
                    } else {
                        shareItems = [rendered]
                        showOsShare = true
                        onToast?("Tap Save Image to keep Kruz Pass")
                    }
                } else {
                    if let pngUrl = writeTempPngFile(image: rendered, cleanHandle: cleanHandle) {
                        shareItems = [pngUrl, shareUrl]
                    } else {
                        shareItems = [rendered, shareUrl]
                    }
                    showOsShare = true
                }
                busyAction = nil
            }
        }
        #else
        onToast?("Share link ready: \(shareUrl)")
        #endif
    }

    private func exportVideo(saveOnly: Bool) {
        exportMenu = nil
        #if canImport(UIKit)
        guard busyAction == nil else { return }
        busyAction = saveOnly ? "save-video" : "share-video"
        onToast?("Creating Kruz Pass video…")
        Task {
            let mp4Url = await renderKruzPassMP4(params: makeRenderParams(), cleanHandle: cleanHandle)
            await MainActor.run {
                if let mp4Url {
                    if saveOnly {
                        exportFileURLs = [mp4Url]
                        showFileExporter = true
                    } else {
                        shareItems = [mp4Url]
                        showOsShare = true
                    }
                } else {
                    onToast?("Could not create Kruz Pass video")
                }
                busyAction = nil
            }
        }
        #else
        onToast?("Video export available on iOS")
        #endif
    }

    private func exportPdf(saveOnly: Bool) {
        exportMenu = nil
        #if canImport(UIKit)
        guard busyAction == nil else { return }
        busyAction = saveOnly ? "save-pdf" : "share-pdf"
        Task {
            let data = renderKruzPassPDF(params: makeRenderParams())
            let pdfUrl = writeTempPdfFile(data: data, cleanHandle: cleanHandle)
            await MainActor.run {
                if let pdfUrl {
                    if saveOnly {
                        exportFileURLs = [pdfUrl]
                        showFileExporter = true
                    } else {
                        shareItems = [pdfUrl]
                        showOsShare = true
                    }
                } else {
                    onToast?("Could not export Kruz Pass PDF")
                }
                busyAction = nil
            }
        }
        #else
        onToast?("PDF export available on iOS")
        #endif
    }
}
