import SwiftUI

public struct KruzLinkPreviewData: Equatable, Hashable, Codable {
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
        let siteName = ((dict["siteName"] as? String) ?? (dict["site_name"] as? String))?.trimmingCharacters(in: .whitespacesAndNewlines)
        let title = (dict["title"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
        let desc = (dict["description"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
        let rawImg = (dict["image"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
        let validImg = rawImg.flatMap { ($0.lowercased().hasPrefix("http://") || $0.lowercased().hasPrefix("https://")) ? $0 : nil }
        let hasContent = (title?.isEmpty == false) || (desc?.isEmpty == false) || (validImg?.isEmpty == false)
        guard hasContent else { return nil }
        return KruzLinkPreviewData(
            url: rawUrl,
            siteName: siteName?.isEmpty == false ? siteName : nil,
            title: title?.isEmpty == false ? title : nil,
            description: desc?.isEmpty == false ? desc : nil,
            image: validImg
        )
    }
}

private func kruzNormalizeURLForCompare(_ raw: String) -> String {
    let withProto = (raw.lowercased().hasPrefix("http://") || raw.lowercased().hasPrefix("https://")) ? raw : "https://\(raw)"
    guard let u = URL(string: withProto) else {
        return raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased().trimmingCharacters(in: CharacterSet(charactersIn: "/"))
    }
    let host = (u.host ?? "").lowercased().replacingOccurrences(of: "^www\\.", with: "", options: .regularExpression)
    let path = u.path.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
    let q = u.query.map { "?\($0)" } ?? ""
    return "\(host)\(path)\(q)".lowercased()
}

/// Strips the previewed URL from displayed text ONLY when a preview card is shown.
func kruzStripPreviewURL(from text: String, previewUrl: String?) -> String {
    guard !text.isEmpty, let pUrl = previewUrl, !pUrl.isEmpty else { return text }
    let target = kruzNormalizeURLForCompare(pUrl)
    guard !target.isEmpty else { return text }
    let pattern = #"\b((?:https?://|www\.)[^\s<>()"']+)"#
    guard let regex = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive) else { return text }
    let ns = text as NSString
    let matches = regex.matches(in: text, range: NSRange(location: 0, length: ns.length))
    guard !matches.isEmpty else { return text }
    var removed = false
    let result = NSMutableString(string: text)
    for m in matches {
        let raw = ns.substring(with: m.range(at: 1))
        let trimmed = raw.trimmingCharacters(in: CharacterSet(charactersIn: ".,!?;:)]"))
        if !removed && kruzNormalizeURLForCompare(trimmed) == target {
            removed = true
            let suffix = String(raw.dropFirst(trimmed.count))
            let replacement = (suffix == "." || suffix == ",") ? "" : suffix
            result.replaceCharacters(in: m.range(at: 1), with: replacement)
            break
        }
    }
    guard removed else { return text }
    return (result as String)
        .replacingOccurrences(of: #"[ \t]{2,}"#, with: " ", options: .regularExpression)
        .replacingOccurrences(of: #"[ \t]+\n"#, with: "\n", options: .regularExpression)
        .replacingOccurrences(of: #"\n[ \t]+"#, with: "\n", options: .regularExpression)
        .replacingOccurrences(of: #"\n{3,}"#, with: "\n\n", options: .regularExpression)
        .trimmingCharacters(in: .whitespacesAndNewlines)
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

func kruzFetchLinkPreview(_ urlString: String) async -> KruzLinkPreviewData? {
    let trimmed = urlString.trimmingCharacters(in: .whitespacesAndNewlines)
    guard let encoded = trimmed.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed),
          let endpoint = URL(string: "https://kruz-production.up.railway.app/v1/link-preview?url=\(encoded)") else {
        return nil
    }
    do {
        let (data, response) = try await URLSession.shared.data(from: endpoint)
        guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode),
              let json = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              (json["ok"] as? Bool) == true else {
            return nil
        }
        return KruzLinkPreviewData.fromJSON(json)
    } catch {
        return nil
    }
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
