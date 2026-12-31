import SwiftUI

struct KruzLinkPreviewData: Equatable, Codable {
    var url: String
    var siteName: String?
    var title: String?
    var description: String?
    var image: String?

    var displayHost: String {
        if let u = URL(string: url), let h = u.host {
            return h.hasPrefix("www.") ? String(h.dropFirst(4)) : h
        }
        return siteName ?? url
    }

    var jsonDictionary: [String: Any] {
        var d: [String: Any] = ["url": url]
        if let s = siteName, !s.isEmpty { d["siteName"] = s }
        if let t = title, !t.isEmpty { d["title"] = t }
        if let desc = description, !desc.isEmpty { d["description"] = desc }
        if let img = image, !img.isEmpty { d["image"] = img }
        return d
    }

    static func fromJSON(_ dict: [String: Any]?) -> KruzLinkPreviewData? {
        guard let dict, let rawUrl = (dict["url"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines),
              rawUrl.lowercased().hasPrefix("http://") || rawUrl.lowercased().hasPrefix("https://") else {
            return nil
        }
        let rawImg = (dict["image"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
        let validImg = rawImg.flatMap { ($0.lowercased().hasPrefix("http://") || $0.lowercased().hasPrefix("https://")) ? $0 : nil }
        return KruzLinkPreviewData(
            url: rawUrl,
            siteName: (dict["siteName"] as? String) ?? (dict["site_name"] as? String),
            title: dict["title"] as? String,
            description: dict["description"] as? String,
            image: validImg
        )
    }
}

func kruzExtractFirstURL(from text: String) -> String? {
    let pattern = #"\b((?:https?://|www\.)[^\s<>()"']+)"#
    guard let regex = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive) else { return nil }
    let range = NSRange(text.startIndex..., in: text)
    guard let match = regex.firstMatch(in: text, range: range),
          let r = Range(match.range(at: 1), in: text) else { return nil }
    var raw = String(text[r]).trimmingCharacters(in: CharacterSet(charactersIn: ".,!?;:)]"))
    if !raw.lowercased().hasPrefix("http://") && !raw.lowercased().hasPrefix("https://") {
        raw = "https://\(raw)"
    }
    guard let u = URL(string: raw),
          let scheme = u.scheme?.lowercased(), (scheme == "http" || scheme == "https"),
          let host = u.host, host.contains(".") else { return nil }
    return raw
}

struct KruzLinkPreviewCard: View {
    let palette: KruzPalette
    let preview: KruzLinkPreviewData
    var compact: Bool = false
    var onRemove: (() -> Void)? = nil
    var onOpen: ((URL) -> Void)? = nil

    var body: some View {
        ZStack(alignment: .topTrailing) {
            VStack(alignment: .leading, spacing: 0) {
                if let imgStr = preview.image, let imgURL = URL(string: imgStr) {
                    AsyncImage(url: imgURL) { phase in
                        if case .success(let image) = phase {
                            image
                                .resizable()
                                .aspectRatio(contentMode: .fill)
                                .frame(maxWidth: .infinity)
                                .frame(height: compact ? 132 : 180)
                                .clipped()
                        } else {
                            Color.clear.frame(height: 0)
                        }
                    }
                }
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 4) {
                        Image(systemName: "globe")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundColor(palette.inkMuted)
                        Text(preview.siteName?.isEmpty == false ? preview.siteName! : preview.displayHost)
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundColor(palette.inkMuted)
                            .lineLimit(1)
                    }
                    if let title = preview.title, !title.isEmpty {
                        Text(title)
                            .font(.system(size: compact ? 13.5 : 14.5, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .lineLimit(2)
                    }
                    if !compact, let desc = preview.description, !desc.isEmpty {
                        Text(desc)
                            .font(.system(size: 12.5))
                            .foregroundColor(palette.inkSecondary)
                            .lineLimit(2)
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, compact ? 8 : 10)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(palette.bgSubtle)
            .clipShape(RoundedRectangle(cornerRadius: 14))
            .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.borderHairline, lineWidth: 1))
            .contentShape(RoundedRectangle(cornerRadius: 14))
            .onTapGesture {
                guard onRemove == nil, let u = URL(string: preview.url) else { return }
                onOpen?(u)
            }

            if let onRemove {
                Button(action: onRemove) {
                    Image(systemName: "xmark")
                        .font(.system(size: 11, weight: .bold))
                        .foregroundColor(.white)
                        .frame(width: 26, height: 26)
                        .background(Circle().fill(Color.black.opacity(0.76)))
                        .overlay(Circle().stroke(Color.white.opacity(0.18), lineWidth: 1))
                }
                .buttonStyle(.plain)
                .padding(8)
                .accessibilityLabel("Remove link preview")
            }
        }
    }
}
