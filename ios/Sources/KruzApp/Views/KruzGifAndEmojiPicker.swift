import Foundation
import SwiftUI
import ImageIO
import UniformTypeIdentifiers
#if canImport(UIKit)
import UIKit
#endif

// MARK: - Custom Emoji Token Helpers

public enum KruzEmojiTokens {
    public static let pattern = "<(a?):([a-z0-9_]{2,32}):([0-9a-fA-F-]{36})>"
    public static let regex = try? NSRegularExpression(pattern: pattern)
    public static let trailingShortcodeRegex = try? NSRegularExpression(pattern: "(?:^|\\s):([a-z0-9_]*)$")

    public static func format(_ emoji: CustomEmojiItem) -> String {
        let prefix = emoji.isAnimated ? "a" : ""
        return "<\(prefix):\(emoji.shortcode):\(emoji.id)>"
    }

    public static func activeShortcodeQuery(in text: String) -> String? {
        guard let regex = trailingShortcodeRegex else { return nil }
        let ns = text as NSString
        let range = NSRange(location: 0, length: ns.length)
        guard let match = regex.firstMatch(in: text, range: range), match.numberOfRanges > 1 else { return nil }
        let r = match.range(at: 1)
        guard r.location != NSNotFound else { return nil }
        return ns.substring(with: r)
    }

    public static func insertShortcodeAtTail(_ text: String, emoji: CustomEmojiItem) -> String {
        let token = format(emoji)
        guard let regex = trailingShortcodeRegex else { return text + token + " " }
        let ns = text as NSString
        let range = NSRange(location: 0, length: ns.length)
        guard let match = regex.firstMatch(in: text, range: range) else { return text + token + " " }
        let full = ns.substring(with: match.range)
        let prefix = full.first?.isWhitespace == true ? String(full.first!) : ""
        return ns.replacingCharacters(in: match.range, with: "\(prefix)\(token) ")
    }

    public static func isEmojiOnlyShort(_ text: String) -> Bool {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.count <= 160 else { return false }
        var customCount = 0
        var leftover = trimmed
        if let regex = regex {
            let matches = regex.matches(in: trimmed, range: NSRange(location: 0, length: (trimmed as NSString).length))
            customCount = matches.count
            leftover = regex.stringByReplacingMatches(in: trimmed, range: NSRange(location: 0, length: (trimmed as NSString).length), withTemplate: " ")
        }
        let parts = leftover.split(whereSeparator: { $0.isWhitespace })
        var unicodeCount = 0
        for p in parts {
            for ch in p {
                if ch.unicodeScalars.allSatisfy({ $0.properties.isEmojiPresentation || $0.properties.isEmoji }) {
                    unicodeCount += 1
                } else {
                    return false
                }
            }
        }
        let total = customCount + unicodeCount
        return total >= 1 && total <= 3
    }
}

// MARK: - Custom Emoji Registry

@MainActor
public final class KruzCustomEmojiStore: ObservableObject {
    public static let shared = KruzCustomEmojiStore()

    @Published public var mine: [CustomEmojiItem] = []
    @Published public var saved: [CustomEmojiItem] = []
    @Published public var community: [CustomEmojiItem] = []
    @Published public var byId: [String: CustomEmojiItem] = [:]

    private var hydrated = false
    private var requestedMissing: Set<String> = []

    private init() {}

    public func ensureHydrated() async {
        guard !hydrated else { return }
        await refresh()
    }

    public func refresh() async {
        let res = await KruzBackendClient.shared.listCustomEmojis()
        mine = res.mine
        saved = res.saved
        community = res.community
        var map = byId
        for e in (res.mine + res.saved + res.community) {
            map[e.id.lowercased()] = e
        }
        byId = map
        hydrated = true
    }

    public func register(_ emoji: CustomEmojiItem) {
        byId[emoji.id.lowercased()] = emoji
        if !mine.contains(where: { $0.id == emoji.id }) {
            mine.insert(emoji, at: 0)
        }
    }

    public func requestMissing(id: String) {
        let key = id.lowercased()
        guard byId[key] == nil, !requestedMissing.contains(key) else { return }
        requestedMissing.insert(key)
        Task {
            let fetched = await KruzBackendClient.shared.getCustomEmojisByIds([id])
            for e in fetched {
                byId[e.id.lowercased()] = e
            }
        }
    }
}

// MARK: - Animated GIF View (ImageIO)

#if canImport(UIKit)
public struct KruzAnimatedGifView: UIViewRepresentable {
    public let urlString: String
    public var contentMode: UIView.ContentMode = .scaleAspectFit

    public init(urlString: String, contentMode: UIView.ContentMode = .scaleAspectFit) {
        self.urlString = urlString
        self.contentMode = contentMode
    }

    public func makeUIView(context: Context) -> UIImageView {
        let iv = UIImageView()
        iv.contentMode = contentMode
        iv.clipsToBounds = true
        iv.backgroundColor = .clear
        return iv
    }

    public func updateUIView(_ uiView: UIImageView, context: Context) {
        uiView.contentMode = contentMode
        guard context.coordinator.loadedUrl != urlString else { return }
        context.coordinator.loadedUrl = urlString
        uiView.image = nil
        guard let url = URL(string: urlString) else { return }
        Task.detached(priority: .userInitiated) {
            guard let (data, _) = try? await URLSession.shared.data(from: url),
                  let image = Self.decodeAnimatedImage(from: data) else { return }
            await MainActor.run {
                if context.coordinator.loadedUrl == urlString {
                    uiView.image = image
                }
            }
        }
    }

    public func makeCoordinator() -> Coordinator { Coordinator() }
    public final class Coordinator { var loadedUrl: String = "" }

    public static func decodeAnimatedImage(from data: Data) -> UIImage? {
        guard let src = CGImageSourceCreateWithData(data as CFData, nil) else {
            return UIImage(data: data)
        }
        let count = CGImageSourceGetCount(src)
        guard count > 1 else {
            return UIImage(data: data)
        }
        var images: [UIImage] = []
        var totalDuration: Double = 0
        for i in 0..<count {
            guard let cg = CGImageSourceCreateImageAtIndex(src, i, nil) else { continue }
            var frameDuration = 0.08
            if let props = CGImageSourceCopyPropertiesAtIndex(src, i, nil) as? [CFString: Any],
               let gifProps = props[kCGImagePropertyGIFDictionary] as? [CFString: Any] {
                let raw = (gifProps[kCGImagePropertyGIFUnclampedDelayTime] as? Double)
                    ?? (gifProps[kCGImagePropertyGIFDelayTime] as? Double)
                    ?? 0.08
                frameDuration = max(0.02, raw)
            }
            totalDuration += frameDuration
            images.append(UIImage(cgImage: cg))
        }
        guard !images.isEmpty else { return UIImage(data: data) }
        return UIImage.animatedImage(with: images, duration: max(0.1, totalDuration))
    }
}

// MARK: - Looping Motion Emoji GIF89a Encoder (128x128)

public enum KruzMotionEmojiEncoder {
    public static func encodeMotionGif(from image: UIImage, effect: String, size: Int = 128) -> Data? {
        let frames = effect == "static" ? 1 : 12
        let delay: Double = 0.06
        let out = NSMutableData()
        guard let dest = CGImageDestinationCreateWithData(out, UTType.gif.identifier as CFString, frames, nil) else {
            return nil
        }
        let fileProps: [CFString: Any] = [
            kCGImagePropertyGIFDictionary: [kCGImagePropertyGIFLoopCount: 0]
        ]
        CGImageDestinationSetProperties(dest, fileProps as CFDictionary)
        let canvasSize = CGSize(width: size, height: size)
        let renderer = UIGraphicsImageRenderer(size: canvasSize)

        for i in 0..<frames {
            let t = Double(i) / Double(max(1, frames))
            let rad = t * 2.0 * Double.pi
            let frameImg = renderer.image { ctx in
                let cg = ctx.cgContext
                cg.clear(CGRect(origin: .zero, size: canvasSize))
                cg.saveGState()
                cg.translateBy(x: canvasSize.width / 2, y: canvasSize.height / 2)

                var tx: CGFloat = 0
                var ty: CGFloat = 0
                var rot: CGFloat = 0
                var sx: CGFloat = 1
                var sy: CGFloat = 1

                switch effect {
                case "bounce":
                    ty = CGFloat(-abs(sin(rad)) * Double(size) * 0.14)
                case "spin":
                    rot = CGFloat(rad)
                case "shake":
                    tx = CGFloat(sin(rad * 2.0) * Double(size) * 0.09)
                case "wiggle":
                    rot = CGFloat(sin(rad) * 0.28)
                case "pulse":
                    let s = CGFloat(1.0 + 0.16 * sin(rad))
                    sx = s; sy = s
                case "party":
                    tx = CGFloat(cos(rad) * Double(size) * 0.06)
                    ty = CGFloat(sin(rad) * Double(size) * 0.06)
                    rot = CGFloat(sin(rad) * 0.18)
                default:
                    break
                }

                cg.translateBy(x: tx, y: ty)
                cg.rotate(by: rot)
                cg.scaleBy(x: sx, y: sy)

                let drawDim = CGFloat(size) * 0.78
                image.draw(in: CGRect(x: -drawDim / 2, y: -drawDim / 2, width: drawDim, height: drawDim))
                cg.restoreGState()
            }
            if let cgFrame = frameImg.cgImage {
                let frameProps: [CFString: Any] = [
                    kCGImagePropertyGIFDictionary: [kCGImagePropertyGIFDelayTime: delay]
                ]
                CGImageDestinationAddImage(dest, cgFrame, frameProps as CFDictionary)
            }
        }
        guard CGImageDestinationFinalize(dest) else { return nil }
        return out as Data
    }
}
#endif

// MARK: - WhatsApp-style 3-Dot Wave Typing Indicator Bubble

public struct KruzTypingIndicatorBubble: View {
    public var senderName: String? = nil
    @State private var phase: Double = 0

    public init(senderName: String? = nil) {
        self.senderName = senderName
    }

    public var body: some View {
        HStack(alignment: .center, spacing: 6) {
            if let name = senderName, !name.isEmpty {
                Text(name)
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundColor(.white.opacity(0.55))
            }
            TimelineView(.animation(minimumInterval: 0.04)) { ctx in
                let t = ctx.date.timeIntervalSinceReferenceDate * 4.5
                HStack(spacing: 4) {
                    ForEach(0..<3, id: \.self) { i in
                        let wave = max(0, sin(t - Double(i) * 0.65))
                        Circle()
                            .fill(Color.white.opacity(0.45 + 0.55 * wave))
                            .frame(width: 7, height: 7)
                            .offset(y: CGFloat(-4.0 * wave))
                    }
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(Color.white.opacity(0.09))
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            Spacer(minLength: 40)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 4)
    }
}

// MARK: - Inline & Jumbo Custom Emoji Text

public struct KruzRichEmojiText: View {
    public let text: String
    public var fontSize: CGFloat = 15
    public var color: Color = .white
    public var jumboIfEmojiOnly: Bool = false

    @ObservedObject private var store = KruzCustomEmojiStore.shared
    @State private var inspected: CustomEmojiItem? = nil

    public init(text: String, fontSize: CGFloat = 15, color: Color = .white, jumboIfEmojiOnly: Bool = false) {
        self.text = text
        self.fontSize = fontSize
        self.color = color
        self.jumboIfEmojiOnly = jumboIfEmojiOnly
    }

    private enum Segment: Identifiable {
        case text(Int, String)
        case emoji(Int, String, String)
        var id: Int {
            switch self {
            case .text(let i, _): return i
            case .emoji(let i, _, _): return i
            }
        }
    }

    private func parseSegments() -> [Segment] {
        guard let regex = KruzEmojiTokens.regex else { return [.text(0, text)] }
        let ns = text as NSString
        let matches = regex.matches(in: text, range: NSRange(location: 0, length: ns.length))
        if matches.isEmpty { return [.text(0, text)] }
        var out: [Segment] = []
        var cursor = 0
        var seq = 0
        for m in matches {
            if m.range.location > cursor {
                let s = ns.substring(with: NSRange(location: cursor, length: m.range.location - cursor))
                if !s.isEmpty { out.append(.text(seq, s)); seq += 1 }
            }
            let sc = ns.substring(with: m.range(at: 2))
            let id = ns.substring(with: m.range(at: 3))
            out.append(.emoji(seq, sc, id))
            seq += 1
            cursor = m.range.location + m.range.length
        }
        if cursor < ns.length {
            let tail = ns.substring(from: cursor)
            if !tail.isEmpty { out.append(.text(seq, tail)) }
        }
        return out
    }

    public var body: some View {
        let segments = parseSegments()
        let isJumbo = jumboIfEmojiOnly && KruzEmojiTokens.isEmojiOnlyShort(text)
        let hasCustom = segments.contains { if case .emoji = $0 { return true }; return false }

        if !hasCustom && !isJumbo {
            Text(text)
                .font(.system(size: fontSize))
                .foregroundColor(color)
        } else if isJumbo {
            HStack(spacing: 4) {
                ForEach(segments) { seg in
                    switch seg {
                    case .emoji(_, let sc, let id):
                        if let item = store.byId[id.lowercased()] {
                            emojiImage(item: item, size: 44)
                                .onTapGesture { inspected = item }
                        } else {
                            RoundedRectangle(cornerRadius: 8)
                                .fill(Color.white.opacity(0.1))
                                .frame(width: 44, height: 44)
                                .overlay(Text(":\(sc):").font(.system(size: 8)).foregroundColor(.white.opacity(0.4)))
                                .onAppear { store.requestMissing(id: id) }
                        }
                    case .text(_, let s):
                        let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
                        if !t.isEmpty {
                            Text(t).font(.system(size: 42))
                        }
                    }
                }
            }
            .sheet(item: $inspected) { item in
                KruzEmojiInspectorSheet(emoji: item)
            }
        } else {
            HStack(spacing: 2) {
                ForEach(segments) { seg in
                    switch seg {
                    case .emoji(_, let sc, let id):
                        if let item = store.byId[id.lowercased()] {
                            emojiImage(item: item, size: max(20, fontSize + 6))
                                .onTapGesture { inspected = item }
                        } else {
                            Text(":\(sc):")
                                .font(.system(size: fontSize * 0.85))
                                .foregroundColor(.white.opacity(0.5))
                                .onAppear { store.requestMissing(id: id) }
                        }
                    case .text(_, let s):
                        Text(s)
                            .font(.system(size: fontSize))
                            .foregroundColor(color)
                    }
                }
            }
            .sheet(item: $inspected) { item in
                KruzEmojiInspectorSheet(emoji: item)
            }
        }
    }

    @ViewBuilder
    private func emojiImage(item: CustomEmojiItem, size: CGFloat) -> some View {
        #if canImport(UIKit)
        KruzAnimatedGifView(urlString: item.imageUrl, contentMode: .scaleAspectFit)
            .frame(width: size, height: size)
        #else
        AsyncImage(url: URL(string: item.imageUrl)) { img in
            img.resizable().scaledToFit()
        } placeholder: { Color.clear }
            .frame(width: size, height: size)
        #endif
    }
}

public struct KruzEmojiInspectorSheet: View {
    public let emoji: CustomEmojiItem
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var store = KruzCustomEmojiStore.shared
    @State private var busy = false

    public var body: some View {
        let isSaved = store.saved.contains { $0.id == emoji.id }
        VStack(spacing: 16) {
            #if canImport(UIKit)
            KruzAnimatedGifView(urlString: emoji.imageUrl, contentMode: .scaleAspectFit)
                .frame(width: 96, height: 96)
            #else
            AsyncImage(url: URL(string: emoji.imageUrl)) { $0.resizable().scaledToFit() } placeholder: { ProgressView() }
                .frame(width: 96, height: 96)
            #endif
            Text(":\(emoji.shortcode):")
                .font(.system(size: 18, weight: .bold))
                .foregroundColor(.white)
            Text(emoji.isAnimated ? "Animated Custom Emoji" : "Custom Emoji")
                .font(.system(size: 12))
                .foregroundColor(.white.opacity(0.6))
            HStack(spacing: 12) {
                Button {
                    guard !busy else { return }
                    busy = true
                    Task {
                        _ = await KruzBackendClient.shared.toggleSaveCustomEmoji(emojiId: emoji.id)
                        await store.refresh()
                        busy = false
                    }
                } label: {
                    Text(isSaved ? "Saved" : "Save Emoji")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(.white)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 10)
                        .background(Color(hex: 0xFF4F04))
                        .clipShape(Capsule())
                }
                Button("Close") { dismiss() }
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(.white.opacity(0.75))
                    .padding(.horizontal, 18)
                    .padding(.vertical, 10)
                    .background(Color.white.opacity(0.1))
                    .clipShape(Capsule())
            }
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color(hex: 0x0E1015).ignoresSafeArea())
        .presentationDetents([.height(320), .medium])
    }
}

// MARK: - Unified 3-Tab Picker: GIFs | Custom | Emoji

public struct KruzGifAndEmojiPickerSheet: View {
    public var initialTab: String = "gif"
    public var allowGif: Bool = true
    public let onSelectGif: (KruzGifItem) -> Void
    public let onSelectEmoji: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var activeTab: String = "gif"
    @State private var searchQuery: String = ""
    @State private var gifs: [KruzGifItem] = []
    @State private var loadingGifs = false
    @State private var giphyEmojis: [KruzGifItem] = []
    @State private var showStudio = false
    @ObservedObject private var store = KruzCustomEmojiStore.shared

    private let standardEmojis: [String] = [
        "😂", "🔥", "❤️", "😭", "💀", "👏", "😍", "🙏", "✨", "🎉",
        "😎", "🤔", "💯", "🙌", "🤝", "🫶", "🥺", "😤", "🤩", "👀",
        "🚀", "⚡", "💎", "👑", "🎯", "🧠", "🎵", "📸", "⚽", "🎮",
        "☕", "🍕", "🌙", "☀️", "🌈", "🥳", "🤗", "😴", "🤯", "🫡",
    ]

    public init(
        initialTab: String = "gif",
        allowGif: Bool = true,
        onSelectGif: @escaping (KruzGifItem) -> Void,
        onSelectEmoji: @escaping (String) -> Void
    ) {
        self.initialTab = initialTab
        self.allowGif = allowGif
        self.onSelectGif = onSelectGif
        self.onSelectEmoji = onSelectEmoji
        _activeTab = State(initialValue: (!allowGif && initialTab == "gif") ? "custom" : initialTab)
    }

    public var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                HStack(spacing: 6) {
                    if allowGif { tabButton("gif", "GIFs") }
                    tabButton("custom", "Custom")
                    tabButton("emoji", "Emoji")
                }
                .padding(4)
                .background(Color.white.opacity(0.06))
                .clipShape(RoundedRectangle(cornerRadius: 12))
                .padding(.horizontal, 16)
                .padding(.top, 12)

                TextField(
                    activeTab == "gif" ? "Search GIFs..." : (activeTab == "custom" ? "Search custom emojis..." : "Search all emojis..."),
                    text: $searchQuery
                )
                    .textFieldStyle(.plain)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(Color.white.opacity(0.07))
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                    .foregroundColor(.white)
                    .padding(.horizontal, 16)
                    .padding(.top, 10)
                    .onChange(of: searchQuery) { newQ in
                        if activeTab == "gif" {
                            Task { await loadGifs(query: newQ) }
                        }
                    }

                ScrollView {
                    if activeTab == "gif" {
                        if loadingGifs {
                            ProgressView().padding(32)
                        } else {
                            LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 8) {
                                ForEach(gifs) { gif in
                                    Button {
                                        onSelectGif(gif)
                                        dismiss()
                                    } label: {
                                        ZStack(alignment: .bottomLeading) {
                                            #if canImport(UIKit)
                                            KruzAnimatedGifView(urlString: gif.previewUrl ?? gif.url, contentMode: .scaleAspectFill)
                                                .frame(height: 112)
                                                .clipShape(RoundedRectangle(cornerRadius: 10))
                                            #else
                                            AsyncImage(url: URL(string: gif.previewUrl ?? gif.url)) { $0.resizable().scaledToFill() } placeholder: { Color.white.opacity(0.06) }
                                                .frame(height: 112)
                                                .clipShape(RoundedRectangle(cornerRadius: 10))
                                            #endif
                                            Text("GIF")
                                                .font(.system(size: 9, weight: .black))
                                                .foregroundColor(.white)
                                                .padding(.horizontal, 5)
                                                .padding(.vertical, 2)
                                                .background(Color.black.opacity(0.6))
                                                .clipShape(RoundedRectangle(cornerRadius: 4))
                                                .padding(6)
                                        }
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(16)
                        }
                    } else if activeTab == "custom" {
                        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                        let all = (store.mine + store.saved + store.community)
                            .reduce(into: [CustomEmojiItem]()) { acc, e in
                                if !acc.contains(where: { $0.id == e.id }) { acc.append(e) }
                            }
                            .filter { q.isEmpty || $0.shortcode.lowercased().contains(q) }
                        VStack(alignment: .leading, spacing: 14) {
                            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 5), spacing: 12) {
                                ForEach(all) { em in
                                    Button {
                                        onSelectEmoji(KruzEmojiTokens.format(em))
                                        Task { _ = await KruzBackendClient.shared.incrementCustomEmojiUsage(emojiId: em.id) }
                                        dismiss()
                                    } label: {
                                        VStack(spacing: 4) {
                                            #if canImport(UIKit)
                                            KruzAnimatedGifView(urlString: em.imageUrl, contentMode: .scaleAspectFit)
                                                .frame(width: 40, height: 40)
                                            #else
                                            AsyncImage(url: URL(string: em.imageUrl)) { $0.resizable().scaledToFit() } placeholder: { Color.white.opacity(0.06) }
                                                .frame(width: 40, height: 40)
                                            #endif
                                            Text(":\(em.shortcode):")
                                                .font(.system(size: 9))
                                                .foregroundColor(.white.opacity(0.55))
                                                .lineLimit(1)
                                        }
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            if !giphyEmojis.isEmpty {
                                Text("ANIMATED EMOJI · GIPHY")
                                    .font(.system(size: 11, weight: .bold))
                                    .foregroundColor(.white.opacity(0.55))
                                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 5), spacing: 10) {
                                    ForEach(giphyEmojis) { g in
                                        Button {
                                            if allowGif {
                                                onSelectGif(g)
                                                dismiss()
                                            }
                                        } label: {
                                            #if canImport(UIKit)
                                            KruzAnimatedGifView(urlString: g.previewUrl ?? g.url, contentMode: .scaleAspectFit)
                                                .frame(width: 44, height: 44)
                                            #else
                                            AsyncImage(url: URL(string: g.previewUrl ?? g.url)) { $0.resizable().scaledToFit() } placeholder: { Color.white.opacity(0.06) }
                                                .frame(width: 44, height: 44)
                                            #endif
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                            }
                        }
                        .padding(16)
                    } else {
                        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                        let cats = KruzEmojiCatalogIOS.shared.categories.compactMap { cat -> KruzEmojiCatalogIOS.Category? in
                            let filtered = q.isEmpty ? cat.items : cat.items.filter { $0.name.contains(q) || $0.emoji == q }
                            return filtered.isEmpty ? nil : KruzEmojiCatalogIOS.Category(id: cat.id, label: cat.label, items: filtered)
                        }
                        if cats.isEmpty {
                            LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 7), spacing: 14) {
                                ForEach(standardEmojis, id: \.self) { em in
                                    Button {
                                        onSelectEmoji(em)
                                        dismiss()
                                    } label: {
                                        Text(em).font(.system(size: 28))
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(16)
                        } else {
                            VStack(alignment: .leading, spacing: 14) {
                                ForEach(cats) { cat in
                                    VStack(alignment: .leading, spacing: 8) {
                                        Text(cat.label.uppercased())
                                            .font(.system(size: 11, weight: .bold))
                                            .foregroundColor(.white.opacity(0.55))
                                        LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 8), spacing: 10) {
                                            ForEach(cat.items, id: \.emoji) { entry in
                                                Button {
                                                    onSelectEmoji(entry.emoji)
                                                    dismiss()
                                                } label: {
                                                    Text(entry.emoji).font(.system(size: 26))
                                                }
                                                .buttonStyle(.plain)
                                            }
                                        }
                                    }
                                }
                            }
                            .padding(16)
                        }
                    }
                }
            }
            .background(Color(hex: 0x0E1015).ignoresSafeArea())
            .navigationTitle("GIFs & Emoji")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
            .task {
                await store.ensureHydrated()
                if activeTab == "gif" { await loadGifs(query: "") }
                if giphyEmojis.isEmpty {
                    giphyEmojis = await KruzBackendClient.shared.fetchGiphyEmojis()
                }
            }
            .onChange(of: activeTab) { tab in
                if tab == "gif" && gifs.isEmpty {
                    Task { await loadGifs(query: searchQuery) }
                } else if tab == "custom" && giphyEmojis.isEmpty {
                    Task { giphyEmojis = await KruzBackendClient.shared.fetchGiphyEmojis(query: searchQuery) }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    @ViewBuilder
    private func tabButton(_ id: String, _ title: String) -> some View {
        let active = activeTab == id
        Button {
            activeTab = id
        } label: {
            Text(title)
                .font(.system(size: 13, weight: .bold))
                .foregroundColor(active ? .white : .white.opacity(0.6))
                .frame(maxWidth: .infinity)
                .padding(.vertical, 8)
                .background(active ? Color(hex: 0xFF4F04) : Color.clear)
                .clipShape(RoundedRectangle(cornerRadius: 9))
        }
        .buttonStyle(.plain)
    }

    private func loadGifs(query: String) async {
        loadingGifs = true
        gifs = await KruzBackendClient.shared.fetchGifs(query: query)
        loadingGifs = false
    }
}

private final class KruzEmojiCatalogIOS {
    struct Entry {
        let emoji: String
        let name: String
    }
    struct Category: Identifiable {
        let id: String
        let label: String
        let items: [Entry]
    }

    static let shared = KruzEmojiCatalogIOS()
    let categories: [Category]

    private init() {
        var loaded: [Category] = []
        if let url = Bundle.module.url(forResource: "kruz_emojis", withExtension: "json"),
           let data = try? Data(contentsOf: url),
           let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let rawCats = root["c"] as? [[String: Any]] {
            for rc in rawCats {
                guard let id = rc["id"] as? String,
                      let label = rc["label"] as? String,
                      let rows = rc["i"] as? [[Any]] else { continue }
                let entries = rows.compactMap { arr -> Entry? in
                    guard arr.count >= 2, let em = arr[0] as? String, let name = arr[1] as? String else { return nil }
                    return Entry(emoji: em, name: name)
                }
                if !entries.isEmpty {
                    loaded.append(Category(id: id, label: label, items: entries))
                }
            }
        }
        self.categories = loaded
    }
}
