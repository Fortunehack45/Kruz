import SwiftUI

#if canImport(UIKit)
import UIKit
import CoreImage

private struct SystemDocumentExportSheet: UIViewControllerRepresentable {
    let urls: [URL]

    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        UIDocumentPickerViewController(forExporting: urls, asCopy: true)
    }

    func updateUIViewController(_ uiViewController: UIDocumentPickerViewController, context: Context) {}
}
#endif

private enum KruzPassFinish: String, CaseIterable, Identifiable {
    case flame
    case obsidian
    case chalk

    var id: String { rawValue }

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

    var inkHex: UInt32 {
        switch self {
        case .obsidian: return 0xF5F5F7
        default: return 0x0C0C0E
        }
    }

    var mutedOpacity: Double {
        switch self {
        case .flame: return 0.66
        case .obsidian: return 0.56
        case .chalk: return 0.58
        }
    }

    var outlineOpacity: Double {
        switch self {
        case .flame: return 0.22
        case .obsidian: return 0.18
        case .chalk: return 0.20
        }
    }

    var lowerBorderColor: Color {
        switch self {
        case .obsidian: return Color.white.opacity(0.11)
        default: return Color(hex: 0x0C0C0E).opacity(0.08)
        }
    }

    var primaryBtnBgHex: UInt32 {
        switch self {
        case .obsidian: return 0xFF4F04
        default: return 0x0C0C0E
        }
    }

    var lensHex: UInt32 {
        switch self {
        case .chalk: return 0x0C0C0E
        default: return 0xFF4F04
        }
    }

    var ink: Color { Color(hex: inkHex) }
    var muted: Color { Color(hex: inkHex).opacity(mutedOpacity) }
    var outline: Color { Color(hex: inkHex).opacity(outlineOpacity) }
    var swatch: Color { Color(hex: swatchHex) }
    var lowerBg: Color { Color(hex: lowerBgHex) }
    var primaryBtnBg: Color { Color(hex: primaryBtnBgHex) }
    var lensColor: Color { Color(hex: lensHex) }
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
        let basic = ISO8601DateFormatter()
        parsed = basic.date(from: trimmed)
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

#if canImport(UIKit)
private func uiColor(hex: UInt32, alpha: CGFloat = 1.0) -> UIColor {
    let r = CGFloat((hex >> 16) & 0xFF) / 255.0
    let g = CGFloat((hex >> 8) & 0xFF) / 255.0
    let b = CGFloat(hex & 0xFF) / 255.0
    return UIColor(red: r, green: g, blue: b, alpha: alpha)
}

private func makeKruzQRCodeImage(payload: String, inkHex: UInt32, targetSize: CGFloat = 320) -> UIImage? {
    guard let data = payload.data(using: .utf8),
          let qrFilter = CIFilter(name: "CIQRCodeGenerator"),
          let colorFilter = CIFilter(name: "CIFalseColor") else {
        return nil
    }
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
    let context = CIContext()
    guard let cgImage = context.createCGImage(scaled, from: scaled.extent) else { return nil }
    return UIImage(cgImage: cgImage)
}

private func drawKruzMark(in ctx: CGContext, left: CGFloat, top: CGFloat, size: CGFloat, fill: UIColor, eyeFill: UIColor) {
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
    let leftEye = UIBezierPath(roundedRect: CGRect(x: -2.8, y: -6.4, width: 5.6, height: 12.8), cornerRadius: 2.8)
    ctx.addPath(leftEye.cgPath)
    ctx.fillPath()
    ctx.restore()

    ctx.saveGState()
    ctx.translateBy(x: 57.8, y: 43.2)
    ctx.rotate(by: -23.0 * .pi / 180.0)
    let rightEye = UIBezierPath(roundedRect: CGRect(x: -2.8, y: -6.4, width: 5.6, height: 12.8), cornerRadius: 2.8)
    ctx.addPath(rightEye.cgPath)
    ctx.fillPath()
    ctx.restore()

    ctx.restore()
}

private func loadAvatarUIImage(urlString: String?) async -> UIImage? {
    guard let raw = urlString?.trimmingCharacters(in: .whitespacesAndNewlines),
          !raw.isEmpty,
          raw.lowercased() != "null",
          let url = URL(string: raw) else {
        return nil
    }
    do {
        let (data, _) = try await URLSession.shared.data(from: url)
        return UIImage(data: data)
    } catch {
        return nil
    }
}

private func drawKruzPass(
    in ctx: CGContext,
    firstNameLine: String,
    secondNameLine: String,
    initials: String,
    cleanHandle: String,
    shareUrl: String,
    passId: String,
    campusLabel: String,
    joinedLabel: String,
    identityLabel: String,
    clusterLabel: String,
    verified: Bool,
    isOrg: Bool,
    isGov: Bool,
    isSquareAvatar: Bool,
    followersCount: Int,
    followingCount: Int,
    karmaCount: Int,
    finish: KruzPassFinish,
    avatarImage: UIImage?
) {
    let W: CGFloat = 1080
    let H: CGFloat = 1480

    // Matte obsidian backdrop
    uiColor(hex: 0x0B0B0E).setFill()
    ctx.fill(CGRect(x: 0, y: 0, width: W, height: H))

    // Top wordmark
    let topAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 44, weight: .heavy),
        .foregroundColor: uiColor(hex: 0xF5F5F7),
    ]
    let topTitle = "Kruz Pass" as NSString
    let topSize = topTitle.size(withAttributes: topAttrs)
    topTitle.draw(at: CGPoint(x: (W - topSize.width) / 2.0, y: 74), withAttributes: topAttrs)

    let cardLeft: CGFloat = 72
    let cardRight: CGFloat = W - 72
    let cardW = cardRight - cardLeft
    let upperTop: CGFloat = 166
    let upperBottom: CGFloat = 640

    // Upper warm alabaster plate (#F6F6F4)
    let upperRect = CGRect(x: cardLeft, y: upperTop, width: cardW, height: upperBottom - upperTop)
    let upperPath = UIBezierPath(
        roundedRect: upperRect,
        byRoundingCorners: [.topLeft, .topRight],
        cornerRadii: CGSize(width: 72, height: 72)
    )
    uiColor(hex: 0xF6F6F4).setFill()
    upperPath.fill()

    // Name stack
    let nameX = cardLeft + 52
    let nameAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 54, weight: .heavy),
        .foregroundColor: uiColor(hex: 0x0C0C0E),
    ]
    let l1 = firstNameLine as NSString
    let l1Size = l1.size(withAttributes: nameAttrs)
    l1.draw(at: CGPoint(x: nameX, y: upperTop + 56), withAttributes: nameAttrs)
    var nameEndX = nameX + l1Size.width
    var badgeY = upperTop + 88

    if !secondNameLine.isEmpty {
        let l2 = secondNameLine as NSString
        let l2Size = l2.size(withAttributes: nameAttrs)
        l2.draw(at: CGPoint(x: nameX, y: upperTop + 118), withAttributes: nameAttrs)
        nameEndX = nameX + l2Size.width
        badgeY = upperTop + 150
    }

    if verified || isOrg || isGov {
        let badgeColor = isGov ? uiColor(hex: 0x9E8278) : uiColor(hex: 0xFF4F04)
        badgeColor.setFill()
        UIBezierPath(ovalIn: CGRect(x: nameEndX + 12, y: badgeY - 17, width: 34, height: 34)).fill()
        ctx.saveGState()
        ctx.setStrokeColor(UIColor.white.cgColor)
        ctx.setLineWidth(4.5)
        ctx.setLineCap(.round)
        ctx.setLineJoin(.round)
        let ck = UIBezierPath()
        ck.move(to: CGPoint(x: nameEndX + 21, y: badgeY + 1))
        ck.addLine(to: CGPoint(x: nameEndX + 27, y: badgeY + 7))
        ck.addLine(to: CGPoint(x: nameEndX + 38, y: badgeY - 6))
        ctx.addPath(ck.cgPath)
        ctx.strokePath()
        ctx.restore()
    }

    let joinedAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 26, weight: .semibold),
        .foregroundColor: uiColor(hex: 0x5E5E66),
    ]
    (joinedLabel as NSString).draw(
        at: CGPoint(x: nameX, y: secondNameLine.isEmpty ? upperTop + 132 : upperTop + 190),
        withAttributes: joinedAttrs
    )

    // Venn emblem (right)
    let vr: CGFloat = 36
    let vcy = upperTop + 88
    let vcx2 = cardRight - 52 - vr
    let vcx1 = vcx2 - 42
    let rightClip = UIBezierPath(ovalIn: CGRect(x: vcx2 - vr, y: vcy - vr, width: vr * 2, height: vr * 2))
    ctx.saveGState()
    ctx.addPath(rightClip.cgPath)
    ctx.clip()
    uiColor(hex: finish.lensHex).setFill()
    UIBezierPath(ovalIn: CGRect(x: vcx1 - vr, y: vcy - vr, width: vr * 2, height: vr * 2)).fill()
    ctx.restore()

    ctx.setStrokeColor(uiColor(hex: 0x141418).cgColor)
    ctx.setLineWidth(2.4)
    ctx.strokeEllipse(in: CGRect(x: vcx1 - vr, y: vcy - vr, width: vr * 2, height: vr * 2))
    ctx.strokeEllipse(in: CGRect(x: vcx2 - vr, y: vcy - vr, width: vr * 2, height: vr * 2))

    let campusCapAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 24, weight: .semibold),
        .foregroundColor: uiColor(hex: 0x5E5E66),
    ]
    let campusCap = campusLabel as NSString
    let campusCapSize = campusCap.size(withAttributes: campusCapAttrs)
    campusCap.draw(at: CGPoint(x: cardRight - 52 - campusCapSize.width, y: upperTop + 140), withAttributes: campusCapAttrs)

    // Lower accent plate drawn BEFORE portrait so portrait sits cleanly over BOTH plates
    let lowerTop: CGFloat = 602
    let lowerBottom: CGFloat = 1138
    let lowerRect = CGRect(x: cardLeft, y: lowerTop, width: cardW, height: lowerBottom - lowerTop)
    let lowerPath = UIBezierPath(roundedRect: lowerRect, cornerRadius: 66)
    uiColor(hex: finish.lowerBgHex).setFill()
    lowerPath.fill()
    let borderAlpha: CGFloat = finish == .obsidian ? 0.11 : 0.08
    let borderHex: UInt32 = finish == .obsidian ? 0xFFFFFF : 0x0C0C0E
    uiColor(hex: borderHex, alpha: borderAlpha).setStroke()
    lowerPath.lineWidth = 2
    lowerPath.stroke()

    // Centered portrait resting cleanly across seam
    let avatarSize: CGFloat = 270
    let avatarLeft = (W - avatarSize) / 2.0
    let avatarTop: CGFloat = 360
    let collarPad: CGFloat = 10
    let collarRect = CGRect(x: avatarLeft - collarPad, y: avatarTop - collarPad, width: avatarSize + collarPad * 2, height: avatarSize + collarPad * 2)
    let avatarRect = CGRect(x: avatarLeft, y: avatarTop, width: avatarSize, height: avatarSize)

    uiColor(hex: 0xF6F6F4).setFill()
    if isSquareAvatar {
        UIBezierPath(roundedRect: collarRect, cornerRadius: 66).fill()
    } else {
        UIBezierPath(ovalIn: collarRect).fill()
    }

    let avatarClip = isSquareAvatar
        ? UIBezierPath(roundedRect: avatarRect, cornerRadius: 56)
        : UIBezierPath(ovalIn: avatarRect)
    ctx.saveGState()
    ctx.addPath(avatarClip.cgPath)
    ctx.clip()
    if let img = avatarImage, img.size.width > 0, img.size.height > 0 {
        let scale = max(avatarSize / img.size.width, avatarSize / img.size.height)
        let drawW = img.size.width * scale
        let drawH = img.size.height * scale
        let drawX = avatarLeft + (avatarSize - drawW) / 2.0
        let drawY = avatarTop + (avatarSize - drawH) / 2.0
        img.draw(in: CGRect(x: drawX, y: drawY, width: drawW, height: drawH))
    } else {
        uiColor(hex: 0x16161B).setFill()
        ctx.fill(avatarRect)
        let initAttrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: 78, weight: .heavy),
            .foregroundColor: uiColor(hex: 0xF5F5F7),
        ]
        let initStr = initials as NSString
        let initSize = initStr.size(withAttributes: initAttrs)
        initStr.draw(
            at: CGPoint(x: avatarRect.midX - initSize.width / 2.0, y: avatarRect.midY - initSize.height / 2.0),
            withAttributes: initAttrs
        )
    }
    ctx.restore()

    // Seam-right cluster pill (dark Kruz disc + alabaster badge pill)
    let pillAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 26, weight: .heavy),
        .foregroundColor: uiColor(hex: 0x0C0C0E),
    ]
    let pillText = clusterLabel as NSString
    let pillTextSize = pillText.size(withAttributes: pillAttrs)
    let pillW = pillTextSize.width + 96
    let pillH: CGFloat = 68
    let pillRight = cardRight - 52
    let pillLeft = pillRight - pillW
    let pillTop: CGFloat = 516
    let pillRect = CGRect(x: pillLeft + 26, y: pillTop, width: pillW - 26, height: pillH)
    let pillPath = UIBezierPath(roundedRect: pillRect, cornerRadius: pillH / 2.0)
    uiColor(hex: 0xF6F6F4).setFill()
    pillPath.fill()
    uiColor(hex: 0x0C0C0E, alpha: 0.10).setStroke()
    pillPath.lineWidth = 2
    pillPath.stroke()
    pillText.draw(at: CGPoint(x: pillLeft + 76, y: pillRect.midY - pillTextSize.height / 2.0), withAttributes: pillAttrs)

    let discRect = CGRect(x: pillLeft, y: pillTop, width: 68, height: 68)
    let discPath = UIBezierPath(ovalIn: discRect)
    uiColor(hex: 0x0C0C0E).setFill()
    discPath.fill()
    uiColor(hex: 0xF6F6F4).setStroke()
    discPath.lineWidth = 4
    discPath.stroke()
    drawKruzMark(in: ctx, left: discRect.midX - 16, top: discRect.midY - 17, size: 32, fill: uiColor(hex: 0xFF4F04), eyeFill: UIColor.white)

    // Lower plate header
    let idLblAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 26, weight: .semibold),
        .foregroundColor: uiColor(hex: finish.inkHex, alpha: CGFloat(finish.mutedOpacity)),
    ]
    (identityLabel as NSString).draw(at: CGPoint(x: cardLeft + 56, y: lowerTop + 86), withAttributes: idLblAttrs)
    let passTitleAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 50, weight: .heavy),
        .foregroundColor: uiColor(hex: finish.inkHex),
    ]
    ("Profile Pass" as NSString).draw(at: CGPoint(x: cardLeft + 56, y: lowerTop + 120), withAttributes: passTitleAttrs)

    // Decorative primary mark badge
    uiColor(hex: finish.primaryBtnBgHex).setFill()
    UIBezierPath(ovalIn: CGRect(x: cardRight - 138, y: lowerTop + 98, width: 80, height: 80)).fill()
    drawKruzMark(
        in: ctx,
        left: cardRight - 116,
        top: lowerTop + 119,
        size: 36,
        fill: UIColor.white,
        eyeFill: uiColor(hex: finish.primaryBtnBgHex)
    )

    // QR directly on accent plate (no white box)
    let qrSize: CGFloat = 290
    let qrLeft = cardLeft + 56
    let qrTop = lowerTop + 212
    if let qrImg = makeKruzQRCodeImage(payload: shareUrl, inkHex: finish.inkHex, targetSize: 320) {
        ctx.saveGState()
        ctx.interpolationQuality = .none
        qrImg.draw(in: CGRect(x: qrLeft, y: qrTop, width: qrSize, height: qrSize))
        ctx.restore()
    }

    // 3-row spec stack beside QR
    let specX = qrLeft + qrSize + 56
    let specs: [(String, String)] = [
        ("Username", "@\(cleanHandle)"),
        ("Campus", campusLabel),
        ("Kruz ID", passId),
    ]
    let specLblAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 24, weight: .semibold),
        .foregroundColor: uiColor(hex: finish.inkHex, alpha: CGFloat(finish.mutedOpacity)),
    ]
    let specValAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.monospacedDigitSystemFont(ofSize: 35, weight: .heavy),
        .foregroundColor: uiColor(hex: finish.inkHex),
    ]
    for (idx, row) in specs.enumerated() {
        let y = qrTop + 18 + CGFloat(idx) * 98
        (row.0 as NSString).draw(at: CGPoint(x: specX, y: y), withAttributes: specLblAttrs)
        let val = row.1.count > 20 ? String(row.1.prefix(19)) + "…" : row.1
        (val as NSString).draw(at: CGPoint(x: specX, y: y + 32), withAttributes: specValAttrs)
    }

    // Lower matte snapshot strip
    let snapAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 27, weight: .semibold),
        .foregroundColor: uiColor(hex: 0xF5F5F7, alpha: 0.52),
    ]
    ("Profile Snapshot" as NSString).draw(at: CGPoint(x: cardLeft + 8, y: 1178), withAttributes: snapAttrs)

    let tileGap: CGFloat = 24
    let tileW = (cardW - tileGap * 2.0) / 3.0
    let tileTop: CGFloat = 1236
    let tileH: CGFloat = 148
    let stats: [(String, String)] = [
        (compactPassCount(followersCount), "Followers"),
        (compactPassCount(followingCount), "Following"),
        (compactPassCount(karmaCount), "Karma"),
    ]
    for (idx, pair) in stats.enumerated() {
        let tx = cardLeft + CGFloat(idx) * (tileW + tileGap)
        let rect = CGRect(x: tx, y: tileTop, width: tileW, height: tileH)
        let path = UIBezierPath(roundedRect: rect, cornerRadius: 34)
        uiColor(hex: idx == 0 ? 0x18181D : 0x131317).setFill()
        path.fill()
        uiColor(hex: 0xFFFFFF, alpha: 0.07).setStroke()
        path.lineWidth = 2
        path.stroke()

        let valAttrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.monospacedDigitSystemFont(ofSize: 48, weight: .heavy),
            .foregroundColor: uiColor(hex: 0xF5F5F7),
        ]
        let lblAttrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: 25, weight: .semibold),
            .foregroundColor: uiColor(hex: 0xF5F5F7, alpha: 0.48),
        ]
        (pair.0 as NSString).draw(at: CGPoint(x: tx + 32, y: tileTop + 28), withAttributes: valAttrs)
        (pair.1 as NSString).draw(at: CGPoint(x: tx + 32, y: tileTop + 92), withAttributes: lblAttrs)
    }

    // Footer URL
    let footerText = shareUrl
        .replacingOccurrences(of: "https://", with: "")
        .replacingOccurrences(of: "http://", with: "") as NSString
    let footerAttrs: [NSAttributedString.Key: Any] = [
        .font: UIFont.systemFont(ofSize: 23, weight: .semibold),
        .foregroundColor: uiColor(hex: 0xF5F5F7, alpha: 0.40),
    ]
    let footerSize = footerText.size(withAttributes: footerAttrs)
    footerText.draw(at: CGPoint(x: (W - footerSize.width) / 2.0, y: H - 72), withAttributes: footerAttrs)
}

private func renderKruzPassPNG(
    firstNameLine: String,
    secondNameLine: String,
    initials: String,
    cleanHandle: String,
    shareUrl: String,
    passId: String,
    campusLabel: String,
    joinedLabel: String,
    identityLabel: String,
    clusterLabel: String,
    verified: Bool,
    isOrg: Bool,
    isGov: Bool,
    isSquareAvatar: Bool,
    followersCount: Int,
    followingCount: Int,
    karmaCount: Int,
    finish: KruzPassFinish,
    avatarImage: UIImage?
) -> UIImage {
    let format = UIGraphicsImageRendererFormat.default()
    format.scale = 1.0
    format.opaque = true
    let renderer = UIGraphicsImageRenderer(size: CGSize(width: 1080, height: 1480), format: format)
    return renderer.image { rendererCtx in
        drawKruzPass(
            in: rendererCtx.cgContext,
            firstNameLine: firstNameLine,
            secondNameLine: secondNameLine,
            initials: initials,
            cleanHandle: cleanHandle,
            shareUrl: shareUrl,
            passId: passId,
            campusLabel: campusLabel,
            joinedLabel: joinedLabel,
            identityLabel: identityLabel,
            clusterLabel: clusterLabel,
            verified: verified,
            isOrg: isOrg,
            isGov: isGov,
            isSquareAvatar: isSquareAvatar,
            followersCount: followersCount,
            followingCount: followingCount,
            karmaCount: karmaCount,
            finish: finish,
            avatarImage: avatarImage
        )
    }
}

private func renderKruzPassPDF(
    firstNameLine: String,
    secondNameLine: String,
    initials: String,
    cleanHandle: String,
    shareUrl: String,
    passId: String,
    campusLabel: String,
    joinedLabel: String,
    identityLabel: String,
    clusterLabel: String,
    verified: Bool,
    isOrg: Bool,
    isGov: Bool,
    isSquareAvatar: Bool,
    followersCount: Int,
    followingCount: Int,
    karmaCount: Int,
    finish: KruzPassFinish,
    avatarImage: UIImage?
) -> Data {
    let bounds = CGRect(x: 0, y: 0, width: 540, height: 740)
    let renderer = UIGraphicsPDFRenderer(bounds: bounds)
    return renderer.pdfData { pdfCtx in
        pdfCtx.beginPage()
        let cg = pdfCtx.cgContext
        cg.saveGState()
        cg.scaleBy(x: 0.5, y: 0.5)
        drawKruzPass(
            in: cg,
            firstNameLine: firstNameLine,
            secondNameLine: secondNameLine,
            initials: initials,
            cleanHandle: cleanHandle,
            shareUrl: shareUrl,
            passId: passId,
            campusLabel: campusLabel,
            joinedLabel: joinedLabel,
            identityLabel: identityLabel,
            clusterLabel: clusterLabel,
            verified: verified,
            isOrg: isOrg,
            isGov: isGov,
            isSquareAvatar: isSquareAvatar,
            followersCount: followersCount,
            followingCount: followingCount,
            karmaCount: karmaCount,
            finish: finish,
            avatarImage: avatarImage
        )
        cg.restoreGState()
    }
}

private func writeTempPdfFile(data: Data, cleanHandle: String) -> URL? {
    let safe = cleanHandle.filter { $0.isLetter || $0.isNumber || $0 == "_" || $0 == "-" }
    let name = safe.isEmpty ? "user" : safe
    let url = FileManager.default.temporaryDirectory.appendingPathComponent("kruz-pass-\(name).pdf")
    do {
        try data.write(to: url, options: .atomic)
        return url
    } catch {
        return nil
    }
}
#endif

private struct PassKruzMarkShape: View {
    var fill: Color
    var eyeFill: Color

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

            var leftCtx = context
            leftCtx.translateBy(x: 42.2, y: 43.2)
            leftCtx.rotate(by: .degrees(23))
            leftCtx.fill(
                Path(roundedRect: CGRect(x: -2.8, y: -6.4, width: 5.6, height: 12.8), cornerRadius: 2.8),
                with: .color(eyeFill)
            )

            var rightCtx = context
            rightCtx.translateBy(x: 57.8, y: 43.2)
            rightCtx.rotate(by: .degrees(-23))
            rightCtx.fill(
                Path(roundedRect: CGRect(x: -2.8, y: -6.4, width: 5.6, height: 12.8), cornerRadius: 2.8),
                with: .color(eyeFill)
            )
        }
    }
}

private struct PassVennEmblemView: View {
    let lensColor: Color

    var body: some View {
        Canvas { context, size in
            let r: CGFloat = 18
            let cy = size.height / 2.0
            let cx1: CGFloat = 23
            let cx2: CGFloat = 41

            let leftCircle = Path(ellipseIn: CGRect(x: cx1 - r, y: cy - r, width: r * 2, height: r * 2))
            let rightCircle = Path(ellipseIn: CGRect(x: cx2 - r, y: cy - r, width: r * 2, height: r * 2))

            var clipped = context
            clipped.clip(to: rightCircle)
            clipped.fill(leftCircle, with: .color(lensColor))

            let strokeColor = Color(hex: 0x141418)
            context.stroke(leftCircle, with: .color(strokeColor), lineWidth: 1.2)
            context.stroke(rightCircle, with: .color(strokeColor), lineWidth: 1.2)
        }
        .frame(width: 64, height: 42)
    }
}

/// Matte two-tone Kruz Pass profile share card (1:1 parity with Web & Android, PNG + PDF export).
struct ProfileShareCardView: View {
    let palette: KruzPalette
    let profile: KruzUserProfile
    var achievementsCount: Int = 0
    var onToast: ((String) -> Void)? = nil

    @Environment(\.dismiss) private var dismiss
    @State private var finish: KruzPassFinish = .flame
    @State private var copied = false
    @State private var busyAction: String? = nil
    @State private var exportMenu: String? = nil
    @State private var shareItems: [Any] = []
    @State private var showOsShare = false
    @State private var exportPdfURLs: [URL] = []
    @State private var showPdfExporter = false

    private var cleanHandle: String {
        let raw = profile.handle.trimmingCharacters(in: .whitespacesAndNewlines)
        let stripped = raw.hasPrefix("@") ? String(raw.dropFirst()) : raw
        return stripped.isEmpty ? "kruz" : stripped
    }

    private var shareUrl: String {
        KruzBackendClient.shared.profileShareURL(cleanHandle)
    }

    private var passId: String {
        formatKruzPassId(profile.id.isEmpty ? cleanHandle : profile.id)
    }

    private var isOrg: Bool { profile.tier.isOrg }
    private var isGov: Bool { profile.tier.isGov }
    private var isVerified: Bool { profile.tier.isVerified }
    private var isSquareAvatar: Bool { isOrg || profile.isSquareAvatar }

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
        return t.isEmpty ? cleanHandle : t
    }

    private var nameLines: (String, String) {
        let parts = safeDisplayName.split(whereSeparator: { $0.isWhitespace }).map(String.init)
        if parts.count >= 2 && safeDisplayName.count > 11 {
            let mid = (parts.count + 1) / 2
            return (parts.prefix(mid).joined(separator: " "), parts.dropFirst(mid).joined(separator: " "))
        }
        return (safeDisplayName, "")
    }

    private var clusterLabel: String {
        achievementsCount > 0 ? compactPassCount(achievementsCount) : compactPassCount(profile.followersCount)
    }

    var body: some View {
        ZStack {
            Color(hex: 0x0B0B0E).ignoresSafeArea()

            ScrollView(showsIndicators: false) {
                VStack(spacing: 18) {
                    // Top Bar
                    HStack {
                        Button { dismiss() } label: {
                            Image(systemName: "xmark")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(Color(hex: 0xF5F5F7))
                                .frame(width: 38, height: 38)
                                .background(Circle().fill(Color(hex: 0x1B1B20)))
                                .overlay(Circle().stroke(Color.white.opacity(0.08), lineWidth: 1))
                        }
                        Spacer()
                        Text("Kruz Pass")
                            .font(.system(size: 17, weight: .heavy))
                            .foregroundColor(Color(hex: 0xF5F5F7))
                        Spacer()
                        Color.clear.frame(width: 38, height: 38)
                    }

                    // Two-tone Physical Pass Stack with portrait cleanly above BOTH plates
                    VStack(spacing: 0) {
                        // Upper Warm Alabaster Plate (#F6F6F4)
                        HStack(alignment: .top, spacing: 12) {
                            VStack(alignment: .leading, spacing: 2) {
                                HStack(spacing: 5) {
                                    Text(nameLines.0)
                                        .font(.system(size: 24, weight: .heavy))
                                        .foregroundColor(Color(hex: 0x0C0C0E))
                                        .lineLimit(1)
                                    if nameLines.1.isEmpty && (isVerified || isOrg || isGov) {
                                        KruzVerifiedBadge(size: 15, isOrg: isOrg, isGov: isGov, palette: palette)
                                    }
                                }
                                if !nameLines.1.isEmpty {
                                    HStack(spacing: 5) {
                                        Text(nameLines.1)
                                            .font(.system(size: 24, weight: .heavy))
                                            .foregroundColor(Color(hex: 0x0C0C0E))
                                            .lineLimit(1)
                                        if isVerified || isOrg || isGov {
                                            KruzVerifiedBadge(size: 15, isOrg: isOrg, isGov: isGov, palette: palette)
                                        }
                                    }
                                }
                                Text(joinedLabel)
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundColor(Color(hex: 0x5E5E66))
                                    .padding(.top, 5)
                                    .lineLimit(1)
                            }
                            Spacer(minLength: 8)
                            VStack(alignment: .center, spacing: 4) {
                                PassVennEmblemView(lensColor: finish.lensColor)
                                Text(campusLabel)
                                    .font(.system(size: 10.5, weight: .semibold))
                                    .foregroundColor(Color(hex: 0x5E5E66))
                                    .lineLimit(1)
                            }
                        }
                        .padding(.horizontal, 24)
                        .padding(.top, 24)
                        .padding(.bottom, 64)
                        .background(
                            UnevenRoundedRectangle(
                                topLeadingRadius: 30,
                                bottomLeadingRadius: 0,
                                bottomTrailingRadius: 0,
                                topTrailingRadius: 30
                            )
                            .fill(Color(hex: 0xF6F6F4))
                        )
                        .zIndex(0)

                        // Focal Portrait + Seam-Right Cluster Pill (strictly ABOVE both plates)
                        ZStack(alignment: .bottom) {
                            portraitView

                            HStack {
                                Spacer()
                                HStack(spacing: 0) {
                                    ZStack {
                                        Circle()
                                            .fill(Color(hex: 0x0C0C0E))
                                            .frame(width: 30, height: 30)
                                            .overlay(Circle().stroke(Color(hex: 0xF6F6F4), lineWidth: 2))
                                        PassKruzMarkShape(fill: Color(hex: 0xFF4F04), eyeFill: .white)
                                            .frame(width: 14, height: 14)
                                    }
                                    .zIndex(2)

                                    Text(clusterLabel)
                                        .font(.system(size: 11, weight: .heavy).monospacedDigit())
                                        .foregroundColor(Color(hex: 0x0C0C0E))
                                        .padding(.leading, 14)
                                        .padding(.trailing, 10)
                                        .frame(height: 30)
                                        .background(Capsule().fill(Color(hex: 0xF6F6F4)))
                                        .overlay(Capsule().stroke(Color(hex: 0x0C0C0E).opacity(0.10), lineWidth: 1))
                                        .padding(.leading, -8)
                                }
                                .padding(.bottom, 24)
                            }
                        }
                        .padding(.horizontal, 22)
                        .padding(.top, -66)
                        .padding(.bottom, -40)
                        .zIndex(2)

                        // Lower Accent Plate
                        VStack(alignment: .leading, spacing: 22) {
                            HStack(alignment: .center, spacing: 10) {
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(identityLabel)
                                        .font(.system(size: 11.5, weight: .semibold))
                                        .foregroundColor(finish.muted)
                                        .lineLimit(1)
                                    Text("Profile Pass")
                                        .font(.system(size: 19, weight: .heavy))
                                        .foregroundColor(finish.ink)
                                        .lineLimit(1)
                                }
                                Spacer(minLength: 6)
                                HStack(spacing: 8) {
                                    Button {
                                        #if canImport(UIKit)
                                        UIPasteboard.general.string = shareUrl
                                        #endif
                                        copied = true
                                        onToast?("Profile link copied")
                                        DispatchQueue.main.asyncAfter(deadline: .now() + 1.8) {
                                            copied = false
                                        }
                                    } label: {
                                        Image(systemName: copied ? "checkmark" : "link")
                                            .font(.system(size: 14, weight: .bold))
                                            .foregroundColor(finish.ink)
                                            .frame(width: 38, height: 38)
                                            .overlay(Circle().stroke(finish.outline, lineWidth: 1))
                                    }
                                    .accessibilityLabel("Copy link")

                                    Button {
                                        exportMenu = "share"
                                    } label: {
                                        Image(systemName: "square.and.arrow.up")
                                            .font(.system(size: 15, weight: .bold))
                                            .foregroundColor(.white)
                                            .frame(width: 42, height: 42)
                                            .background(Circle().fill(finish.primaryBtnBg))
                                    }
                                    .opacity(busyAction == "share-png" || busyAction == "share-pdf" ? 0.72 : 1.0)
                                    .disabled(busyAction != nil)
                                    .accessibilityLabel("Share Kruz Pass")

                                    Button {
                                        exportMenu = "download"
                                    } label: {
                                        Image(systemName: "arrow.down.to.line")
                                            .font(.system(size: 14, weight: .bold))
                                            .foregroundColor(finish.ink)
                                            .frame(width: 38, height: 38)
                                            .overlay(Circle().stroke(finish.outline, lineWidth: 1))
                                    }
                                    .opacity(busyAction == "save-png" || busyAction == "save-pdf" ? 0.72 : 1.0)
                                    .disabled(busyAction != nil)
                                    .accessibilityLabel("Download Kruz Pass")
                                }
                            }

                            HStack(alignment: .center, spacing: 22) {
                                qrPreview
                                    .frame(width: 128, height: 128)

                                VStack(alignment: .leading, spacing: 11) {
                                    specRow(label: "Username", value: "@\(cleanHandle)")
                                    specRow(label: "Campus", value: campusLabel)
                                    specRow(label: "Kruz ID", value: passId, monospacedDigits: true)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                            }
                        }
                        .padding(.horizontal, 24)
                        .padding(.top, 54)
                        .padding(.bottom, 26)
                        .background(
                            RoundedRectangle(cornerRadius: 28)
                                .fill(finish.lowerBg)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 28)
                                .stroke(finish.lowerBorderColor, lineWidth: 1)
                        )
                        .zIndex(1)
                    }

                    // Lower Matte Snapshot Strip
                    VStack(spacing: 12) {
                        HStack {
                            Text("Profile Snapshot")
                                .font(.system(size: 12.5, weight: .semibold))
                                .foregroundColor(Color(hex: 0xF5F5F7).opacity(0.52))
                            Spacer()
                            HStack(spacing: 8) {
                                ForEach(KruzPassFinish.allCases) { item in
                                    Button {
                                        finish = item
                                    } label: {
                                        Circle()
                                            .fill(item.swatch)
                                            .frame(width: 22, height: 22)
                                            .overlay(
                                                Circle().stroke(
                                                    item == finish ? Color.white : Color.white.opacity(0.28),
                                                    lineWidth: item == finish ? 2 : 1
                                                )
                                            )
                                    }
                                    .accessibilityLabel("\(item.label) finish")
                                }
                            }
                        }
                        .padding(.horizontal, 4)

                        HStack(spacing: 10) {
                            snapshotTile(value: compactPassCount(profile.followersCount), label: "Followers", primary: true)
                            snapshotTile(value: compactPassCount(profile.followingCount), label: "Following", primary: false)
                            snapshotTile(value: compactPassCount(profile.karmaCount), label: "Karma", primary: false)
                        }

                        Text(
                            shareUrl
                                .replacingOccurrences(of: "https://", with: "")
                                .replacingOccurrences(of: "http://", with: "")
                        )
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundColor(Color(hex: 0xF5F5F7).opacity(0.36))
                        .padding(.top, 2)
                    }
                }
                .padding(.horizontal, 18)
                .padding(.vertical, 16)
                .frame(maxWidth: 420)
                .frame(maxWidth: .infinity)
            }

            if let mode = exportMenu {
                ZStack(alignment: .bottom) {
                    Color.black.opacity(0.62)
                        .ignoresSafeArea()
                        .onTapGesture { exportMenu = nil }

                    VStack(spacing: 8) {
                        HStack {
                            Text(mode == "download" ? "Download Kruz Pass" : "Share Kruz Pass")
                                .font(.system(size: 15, weight: .heavy))
                                .foregroundColor(Color(hex: 0xF5F5F7))
                            Spacer()
                            Button { exportMenu = nil } label: {
                                Image(systemName: "xmark")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(Color(hex: 0xF5F5F7))
                                    .frame(width: 30, height: 30)
                                    .background(Circle().fill(Color.white.opacity(0.08)))
                            }
                        }
                        .padding(.horizontal, 6)
                        .padding(.bottom, 2)

                        if mode == "download" {
                            exportOptionRow(
                                icon: "photo",
                                title: "Download Image (PNG)",
                                subtitle: "1080 × 1480 high-res card",
                                accent: true
                            ) { exportImage(saveOnly: true) }

                            exportOptionRow(
                                icon: "doc.richtext",
                                title: "Download PDF",
                                subtitle: "Print & share-ready PDF",
                                accent: false
                            ) { exportPdf(saveOnly: true) }
                        } else {
                            exportOptionRow(
                                icon: "photo",
                                title: "Share as Image (PNG)",
                                subtitle: "Best for socials & chats",
                                accent: true
                            ) { exportImage(saveOnly: false) }

                            exportOptionRow(
                                icon: "doc.richtext",
                                title: "Share as PDF",
                                subtitle: "Send as printable document",
                                accent: false
                            ) { exportPdf(saveOnly: false) }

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
                    .background(RoundedRectangle(cornerRadius: 22).fill(Color(hex: 0x141418)))
                    .overlay(RoundedRectangle(cornerRadius: 22).stroke(Color.white.opacity(0.10), lineWidth: 1))
                    .padding(.horizontal, 16)
                    .padding(.bottom, 22)
                }
            }
        }
        #if canImport(UIKit)
        .sheet(isPresented: $showOsShare) {
            SystemActivityShareSheet(items: shareItems)
        }
        .sheet(isPresented: $showPdfExporter) {
            SystemDocumentExportSheet(urls: exportPdfURLs)
        }
        #endif
    }

    private func exportOptionRow(icon: String, title: String, subtitle: String, accent: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: icon)
                    .font(.system(size: 16, weight: .bold))
                    .foregroundColor(accent ? Color(hex: 0xFF4F04) : Color(hex: 0xF5F5F7))
                    .frame(width: 38, height: 38)
                    .background(
                        RoundedRectangle(cornerRadius: 11)
                            .fill(accent ? Color(hex: 0xFF4F04).opacity(0.14) : Color.white.opacity(0.08))
                    )
                VStack(alignment: .leading, spacing: 1) {
                    Text(title)
                        .font(.system(size: 14.5, weight: .bold))
                        .foregroundColor(Color(hex: 0xF5F5F7))
                    Text(subtitle)
                        .font(.system(size: 12))
                        .foregroundColor(Color(hex: 0xF5F5F7).opacity(0.52))
                        .lineLimit(1)
                }
                Spacer()
            }
            .padding(12)
            .background(RoundedRectangle(cornerRadius: 14).fill(Color(hex: 0x1B1B21)))
            .overlay(RoundedRectangle(cornerRadius: 14).stroke(Color.white.opacity(0.06), lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder
    private var portraitView: some View {
        let cornerRadius: CGFloat = isSquareAvatar ? 26 : 54
        let innerCorner: CGFloat = isSquareAvatar ? 22 : 50
        ZStack {
            RoundedRectangle(cornerRadius: cornerRadius)
                .fill(Color(hex: 0xF6F6F4))
                .frame(width: 108, height: 108)

            Group {
                if let urlStr = profile.avatarUrl?.trimmingCharacters(in: .whitespacesAndNewlines),
                   !urlStr.isEmpty,
                   urlStr.lowercased() != "null",
                   let url = URL(string: urlStr) {
                    AsyncImage(url: url) { phase in
                        if let img = phase.image {
                            img.resizable().scaledToFill()
                        } else {
                            monogramPortrait
                        }
                    }
                } else {
                    monogramPortrait
                }
            }
            .frame(width: 100, height: 100)
            .clipShape(RoundedRectangle(cornerRadius: innerCorner))
        }
    }

    private var monogramPortrait: some View {
        ZStack {
            Color(hex: 0x16161B)
            Text(passInitials(name: safeDisplayName, handle: cleanHandle))
                .font(.system(size: 34, weight: .heavy))
                .foregroundColor(Color(hex: 0xF6F6F4))
        }
    }

    @ViewBuilder
    private var qrPreview: some View {
        #if canImport(UIKit)
        if let qrImage = makeKruzQRCodeImage(payload: shareUrl, inkHex: finish.inkHex, targetSize: 280) {
            Image(uiImage: qrImage)
                .interpolation(.none)
                .resizable()
                .scaledToFit()
        } else {
            RoundedRectangle(cornerRadius: 8)
                .stroke(finish.outline, lineWidth: 1)
        }
        #else
        RoundedRectangle(cornerRadius: 8)
            .stroke(finish.outline, lineWidth: 1)
        #endif
    }

    private func specRow(label: String, value: String, monospacedDigits: Bool = false) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(label)
                .font(.system(size: 11, weight: .semibold))
                .foregroundColor(finish.muted)
            Text(value)
                .font(monospacedDigits ? .system(size: 14.5, weight: .heavy).monospacedDigit() : .system(size: 14.5, weight: .heavy))
                .foregroundColor(finish.ink)
                .lineLimit(1)
        }
    }

    private func snapshotTile(value: String, label: String, primary: Bool) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(value)
                .font(.system(size: 20, weight: .heavy).monospacedDigit())
                .foregroundColor(Color(hex: 0xF5F5F7))
                .lineLimit(1)
            Text(label)
                .font(.system(size: 11.5, weight: .semibold))
                .foregroundColor(Color(hex: 0xF5F5F7).opacity(0.48))
                .lineLimit(1)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 13)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16).fill(Color(hex: primary ? 0x18181D : 0x131317)))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.white.opacity(0.07), lineWidth: 1))
    }

    private func exportImage(saveOnly: Bool) {
        exportMenu = nil
        #if canImport(UIKit)
        if busyAction != nil { return }
        busyAction = saveOnly ? "save-png" : "share-png"
        Task {
            let avatarImg = await loadAvatarUIImage(urlString: profile.avatarUrl)
            let rendered = renderKruzPassPNG(
                firstNameLine: nameLines.0,
                secondNameLine: nameLines.1,
                initials: passInitials(name: safeDisplayName, handle: cleanHandle),
                cleanHandle: cleanHandle,
                shareUrl: shareUrl,
                passId: passId,
                campusLabel: campusLabel,
                joinedLabel: joinedLabel,
                identityLabel: identityLabel,
                clusterLabel: clusterLabel,
                verified: isVerified,
                isOrg: isOrg,
                isGov: isGov,
                isSquareAvatar: isSquareAvatar,
                followersCount: profile.followersCount,
                followingCount: profile.followingCount,
                karmaCount: profile.karmaCount,
                finish: finish,
                avatarImage: avatarImg
            )
            await MainActor.run {
                if saveOnly {
                    let hasPhotoKey = Bundle.main.object(forInfoDictionaryKey: "NSPhotoLibraryAddUsageDescription") != nil
                    if hasPhotoKey {
                        UIImageWriteToSavedPhotosAlbum(rendered, nil, nil, nil)
                        onToast?("Kruz Pass saved to Photos")
                    } else {
                        shareItems = [rendered]
                        showOsShare = true
                        onToast?("Tap Save Image to keep Kruz Pass")
                    }
                } else {
                    shareItems = [rendered, shareUrl]
                    showOsShare = true
                }
                busyAction = nil
            }
        }
        #else
        onToast?("Share link ready: \(shareUrl)")
        #endif
    }

    private func exportPdf(saveOnly: Bool) {
        exportMenu = nil
        #if canImport(UIKit)
        if busyAction != nil { return }
        busyAction = saveOnly ? "save-pdf" : "share-pdf"
        Task {
            let avatarImg = await loadAvatarUIImage(urlString: profile.avatarUrl)
            let pdfData = renderKruzPassPDF(
                firstNameLine: nameLines.0,
                secondNameLine: nameLines.1,
                initials: passInitials(name: safeDisplayName, handle: cleanHandle),
                cleanHandle: cleanHandle,
                shareUrl: shareUrl,
                passId: passId,
                campusLabel: campusLabel,
                joinedLabel: joinedLabel,
                identityLabel: identityLabel,
                clusterLabel: clusterLabel,
                verified: isVerified,
                isOrg: isOrg,
                isGov: isGov,
                isSquareAvatar: isSquareAvatar,
                followersCount: profile.followersCount,
                followingCount: profile.followingCount,
                karmaCount: profile.karmaCount,
                finish: finish,
                avatarImage: avatarImg
            )
            let pdfUrl = writeTempPdfFile(data: pdfData, cleanHandle: cleanHandle)
            await MainActor.run {
                if let pdfUrl {
                    if saveOnly {
                        exportPdfURLs = [pdfUrl]
                        showPdfExporter = true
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
