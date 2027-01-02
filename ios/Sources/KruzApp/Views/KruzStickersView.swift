import Foundation
import SwiftUI
import PhotosUI
import AVFoundation
import ImageIO
import UniformTypeIdentifiers
#if canImport(UIKit)
import UIKit
#endif

public struct KruzStickerItem: Identifiable, Hashable {
    public let id: String
    public var title: String = ""
    public var packName: String = "My Stickers"
    public let imageUrl: String
    public var isAnimated: Bool = false
    public var creatorId: String? = nil
    public var creatorHandle: String? = nil
    public var creatorName: String? = nil
    public var usageCount: Int = 0
    public var isSaved: Bool = false
    public var isMine: Bool = false
}

public struct KruzPickedStickerVideo: Transferable {
    public let url: URL

    public static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .movie) { movie in
            SentTransferredFile(movie.url)
        } importing: { received in
            let ext = received.file.pathExtension.isEmpty ? "mp4" : received.file.pathExtension
            let dest = FileManager.default.temporaryDirectory
                .appendingPathComponent("kruz_stk_\(UUID().uuidString).\(ext)")
            try? FileManager.default.removeItem(at: dest)
            try FileManager.default.copyItem(at: received.file, to: dest)
            return Self(url: dest)
        }
    }
}

public struct KruzStickerMediaView: View {
    public let urlString: String
    public var isAnimated: Bool = false

    public init(urlString: String, isAnimated: Bool = false) {
        self.urlString = urlString
        self.isAnimated = isAnimated
    }

    private var looksAnimated: Bool {
        if isAnimated { return true }
        let clean = urlString.components(separatedBy: "?").first?.lowercased() ?? ""
        return clean.hasSuffix(".gif")
    }

    public var body: some View {
        #if canImport(UIKit)
        if looksAnimated {
            KruzAnimatedGifView(urlString: urlString, contentMode: .scaleAspectFit)
        } else {
            AsyncImage(url: URL(string: urlString)) { phase in
                if let img = phase.image {
                    img.resizable().scaledToFit()
                } else {
                    Color.clear
                }
            }
        }
        #else
        AsyncImage(url: URL(string: urlString)) { phase in
            if let img = phase.image {
                img.resizable().scaledToFit()
            } else {
                Color.clear
            }
        }
        #endif
    }
}

@MainActor
public final class KruzStickerStore: ObservableObject {
    public static let shared = KruzStickerStore()
    @Published public var myStickers: [KruzStickerItem] = []
    @Published public var discoverStickers: [KruzStickerItem] = []
    @Published public var loading: Bool = false

    private init() {}

    public func refresh() async {
        loading = true
        let res = await KruzBackendClient.shared.listMyStickers()
        myStickers = res.mine
        discoverStickers = res.discover
        loading = false
    }

    public func addLocal(_ item: KruzStickerItem) {
        var s = item
        s.isSaved = true
        myStickers.removeAll { $0.id == s.id || $0.imageUrl == s.imageUrl }
        myStickers.insert(s, at: 0)
        discoverStickers = discoverStickers.map {
            if $0.id == s.id || $0.imageUrl == s.imageUrl {
                var c = $0; c.isSaved = true; return c
            }
            return $0
        }
    }

    public func removeLocal(_ stickerId: String) {
        myStickers.removeAll { $0.id == stickerId }
        discoverStickers = discoverStickers.map {
            if $0.id == stickerId { var c = $0; c.isSaved = false; return c }
            return $0
        }
    }
}

public struct KruzStickerTabContent: View {
    let searchQuery: String
    let palette: KruzPalette
    let onSelectSticker: (KruzStickerItem) -> Void
    @ObservedObject private var store = KruzStickerStore.shared
    @State private var showCreator = false

    public init(searchQuery: String, palette: KruzPalette, onSelectSticker: @escaping (KruzStickerItem) -> Void) {
        self.searchQuery = searchQuery
        self.palette = palette
        self.onSelectSticker = onSelectSticker
    }

    private var filteredMine: [KruzStickerItem] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if q.isEmpty { return store.myStickers }
        return store.myStickers.filter { $0.title.lowercased().contains(q) || $0.packName.lowercased().contains(q) }
    }

    private var filteredDiscover: [KruzStickerItem] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let myIds = Set(store.myStickers.map { $0.id })
        return store.discoverStickers.filter { !myIds.contains($0.id) }.filter {
            q.isEmpty || $0.title.lowercased().contains(q) || $0.packName.lowercased().contains(q)
        }
    }

    public var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Button { showCreator = true } label: {
                    HStack(spacing: 10) {
                        Image(systemName: "plus")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(.white)
                            .frame(width: 34, height: 34)
                            .background(Circle().fill(palette.brand))
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Create sticker")
                                .font(.system(size: 14, weight: .heavy))
                                .foregroundColor(palette.inkPrimary)
                            Text("Turn any photo or short video (up to 10s) into a sticker — free for everyone")
                                .font(.system(size: 11.5))
                                .foregroundColor(palette.inkMuted)
                        }
                        Spacer()
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .background(RoundedRectangle(cornerRadius: 14).fill(palette.brand.opacity(0.14)))
                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.brand.opacity(0.35), lineWidth: 1))
                }
                .buttonStyle(.plain)

                Text("My Stickers (\(filteredMine.count))")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(palette.inkSecondary)

                if filteredMine.isEmpty {
                    Text("No stickers yet. Tap Create sticker above or tap any sticker in chat to save it here.")
                        .font(.system(size: 12.5))
                        .foregroundColor(palette.inkMuted)
                } else {
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 4), spacing: 10) {
                        ForEach(filteredMine) { st in
                            Button { onSelectSticker(st) } label: {
                                ZStack(alignment: .bottomTrailing) {
                                    KruzStickerMediaView(urlString: st.imageUrl, isAnimated: st.isAnimated)
                                        .frame(height: 76)
                                        .frame(maxWidth: .infinity)
                                        .padding(6)
                                    if st.isAnimated {
                                        Text("GIF")
                                            .font(.system(size: 8, weight: .heavy))
                                            .foregroundColor(.white)
                                            .padding(.horizontal, 4)
                                            .padding(.vertical, 1)
                                            .background(RoundedRectangle(cornerRadius: 4).fill(Color.black.opacity(0.7)))
                                            .padding(4)
                                    }
                                }
                                .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgCard))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                if !filteredDiscover.isEmpty {
                    Text("Community Stickers")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(palette.inkSecondary)
                        .padding(.top, 6)
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 4), spacing: 10) {
                        ForEach(filteredDiscover) { st in
                            Button {
                                onSelectSticker(st)
                                Task {
                                    if let saved = await KruzBackendClient.shared.saveStickerToCollection(stickerId: st.id) {
                                        await MainActor.run { store.addLocal(saved) }
                                    }
                                }
                            } label: {
                                ZStack(alignment: .bottomTrailing) {
                                    KruzStickerMediaView(urlString: st.imageUrl, isAnimated: st.isAnimated)
                                        .frame(height: 76)
                                        .frame(maxWidth: .infinity)
                                        .padding(6)
                                    if st.isAnimated {
                                        Text("GIF")
                                            .font(.system(size: 8, weight: .heavy))
                                            .foregroundColor(.white)
                                            .padding(.horizontal, 4)
                                            .padding(.vertical, 1)
                                            .background(RoundedRectangle(cornerRadius: 4).fill(Color.black.opacity(0.7)))
                                            .padding(4)
                                    }
                                }
                                .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgCard))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
        }
        .task { await store.refresh() }
        .sheet(isPresented: $showCreator) {
            KruzStickerCreatorSheet(palette: palette) { created in
                store.addLocal(created)
                showCreator = false
            }
        }
    }
}

public struct KruzStickerCreatorSheet: View {
    let palette: KruzPalette
    let onCreated: (KruzStickerItem) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var pickedItem: PhotosPickerItem? = nil
    @State private var sourceData: Data? = nil
    @State private var pickedVideoUrl: URL? = nil
    @State private var isVideo: Bool = false
    @State private var videoDurationSec: Double = 0
    @State private var trimStartSec: Double = 0
    @State private var clipDurationSec: Double = 10
    @State private var videoPreviewFrame: Data? = nil
    @State private var shape: String = "rounded"
    @State private var whiteBorder: Bool = true
    @State private var caption: String = ""
    @State private var saving: Bool = false

    public var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    PhotosPicker(selection: $pickedItem, matching: .any(of: [.images, .videos])) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 18)
                                .fill(palette.bgCard)
                                .frame(width: 176, height: 176)
                            #if canImport(UIKit)
                            if let data = isVideo ? videoPreviewFrame : sourceData,
                               let uiImg = renderStickerImage(data: data, sizePx: 384, shape: shape, whiteBorder: whiteBorder, caption: caption) {
                                Image(uiImage: uiImg)
                                    .resizable()
                                    .scaledToFit()
                                    .frame(width: 164, height: 164)
                                if isVideo {
                                    VStack {
                                        Text(String(format: "ANIMATED · %.1fs", clipDurationSec))
                                            .font(.system(size: 9.5, weight: .heavy))
                                            .foregroundColor(.white)
                                            .padding(.horizontal, 8)
                                            .padding(.vertical, 3)
                                            .background(Capsule().fill(Color.black.opacity(0.75)))
                                            .padding(.top, 8)
                                        Spacer()
                                    }
                                    .frame(width: 176, height: 176)
                                }
                            } else {
                                VStack(spacing: 6) {
                                    Image(systemName: "photo.badge.plus")
                                        .font(.system(size: 28))
                                        .foregroundColor(palette.brand)
                                    Text("Tap to pick photo or video")
                                        .font(.system(size: 12.5, weight: .semibold))
                                        .foregroundColor(palette.inkSecondary)
                                        .multilineTextAlignment(.center)
                                    Text("Videos up to 10s")
                                        .font(.system(size: 11))
                                        .foregroundColor(palette.inkMuted)
                                }
                                .padding(12)
                            }
                            #endif
                        }
                    }
                    .onChange(of: pickedItem) { item in
                        Task {
                            guard let item else { return }
                            if let movie = try? await item.loadTransferable(type: KruzPickedStickerVideo.self) {
                                let asset = AVURLAsset(url: movie.url)
                                let dur = (try? await asset.load(.duration)).map { CMTimeGetSeconds($0) } ?? 0
                                let safeClip = min(max(0.5, dur > 0 ? dur : 10), 10.0)
                                let frameBytes = await extractVideoPreviewFrame(url: movie.url, atSec: 0)
                                await MainActor.run {
                                    pickedVideoUrl = movie.url
                                    sourceData = nil
                                    isVideo = true
                                    videoDurationSec = max(0, dur)
                                    trimStartSec = 0
                                    clipDurationSec = safeClip
                                    videoPreviewFrame = frameBytes
                                }
                            } else if let d = try? await item.loadTransferable(type: Data.self) {
                                await MainActor.run {
                                    pickedVideoUrl = nil
                                    isVideo = false
                                    videoPreviewFrame = nil
                                    sourceData = d
                                }
                            }
                        }
                    }

                    if isVideo && videoDurationSec > 10.0 {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("Short video sticker (trim up to 10s)")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                            Text(String(format: "Start: %.1fs", trimStartSec))
                                .font(.system(size: 11))
                                .foregroundColor(palette.inkMuted)
                            Slider(value: $trimStartSec, in: 0...max(0.1, videoDurationSec - clipDurationSec))
                                .tint(palette.brand)
                                .onChange(of: trimStartSec) { val in
                                    if let u = pickedVideoUrl {
                                        Task {
                                            let f = await extractVideoPreviewFrame(url: u, atSec: val)
                                            await MainActor.run { videoPreviewFrame = f }
                                        }
                                    }
                                }
                            Text(String(format: "Length: %.1fs", clipDurationSec))
                                .font(.system(size: 11))
                                .foregroundColor(palette.inkMuted)
                            Slider(value: $clipDurationSec, in: 1.0...10.0)
                                .tint(palette.brand)
                        }
                        .padding(12)
                        .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgCard))
                    }

                    Picker("Shape", selection: $shape) {
                        Text("Rounded").tag("rounded")
                        Text("Circle").tag("circle")
                        Text("Square").tag("square")
                    }
                    .pickerStyle(.segmented)

                    Toggle("White sticker outline", isOn: $whiteBorder)
                        .tint(palette.brand)

                    TextField("Optional sticker text (e.g. LMAO)", text: $caption)
                        .padding(12)
                        .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgCard))

                    Button {
                        guard (isVideo ? pickedVideoUrl != nil : sourceData != nil), !saving else { return }
                        saving = true
                        Task {
                            var uploadBytes: Data? = nil
                            var fileExt = "png"
                            var mimeType = "image/png"
                            var animatedFlag = false

                            #if canImport(UIKit)
                            if isVideo, let vUrl = pickedVideoUrl {
                                uploadBytes = await encodeVideoStickerGif(
                                    url: vUrl,
                                    startSec: trimStartSec,
                                    clipSec: clipDurationSec,
                                    shape: shape,
                                    whiteBorder: whiteBorder,
                                    caption: caption
                                )
                                fileExt = "gif"
                                mimeType = "image/gif"
                                animatedFlag = true
                            } else if let data = sourceData,
                                      let img = renderStickerImage(data: data, sizePx: 512, shape: shape, whiteBorder: whiteBorder, caption: caption),
                                      let png = img.pngData() {
                                uploadBytes = png
                            }
                            #endif

                            if let bytes = uploadBytes,
                               let url = await KruzBackendClient.shared.uploadMedia(
                                folder: "stickers",
                                fileName: "sticker_\(Int(Date().timeIntervalSince1970)).\(fileExt)",
                                data: bytes,
                                contentType: mimeType
                               ),
                               let created = await KruzBackendClient.shared.createSticker(
                                imageUrl: url,
                                title: String(caption.trimmingCharacters(in: .whitespacesAndNewlines).prefix(40)),
                                packName: "My Stickers",
                                isAnimated: animatedFlag
                               ) {
                                await MainActor.run {
                                    saving = false
                                    onCreated(created)
                                }
                            } else {
                                await MainActor.run { saving = false }
                            }
                        }
                    } label: {
                        Text(saving ? "Saving..." : "Save to My Stickers")
                            .font(.system(size: 14, weight: .heavy))
                            .foregroundColor(.white)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .background(Capsule().fill(((isVideo ? pickedVideoUrl != nil : sourceData != nil) && !saving) ? palette.brand : palette.bgCard))
                    }
                    .disabled((isVideo ? pickedVideoUrl == nil : sourceData == nil) || saving)
                }
                .padding(18)
            }
            .background(palette.bgCanvas)
            .navigationTitle("Create Sticker")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
        }
        .presentationDetents([.medium, .large])
    }

    #if canImport(UIKit)
    private func extractVideoPreviewFrame(url: URL, atSec: Double) async -> Data? {
        let asset = AVURLAsset(url: url)
        let gen = AVAssetImageGenerator(asset: asset)
        gen.appliesPreferredTrackTransform = true
        gen.maximumSize = CGSize(width: 512, height: 512)
        let cm = CMTime(seconds: max(0, atSec), preferredTimescale: 600)
        guard let cg = try? gen.copyCGImage(at: cm, actualTime: nil) else { return nil }
        return UIImage(cgImage: cg).jpegData(compressionQuality: 0.85)
    }

    private func encodeVideoStickerGif(
        url: URL,
        startSec: Double,
        clipSec: Double,
        shape: String,
        whiteBorder: Bool,
        caption: String
    ) async -> Data? {
        let safeClip = min(max(0.5, clipSec), 10.0)
        let frameCount = max(8, min(48, Int(round(safeClip * 6.0))))
        let delay = max(0.06, min(0.25, safeClip / Double(frameCount)))
        let asset = AVURLAsset(url: url)
        let gen = AVAssetImageGenerator(asset: asset)
        gen.appliesPreferredTrackTransform = true
        gen.maximumSize = CGSize(width: 320, height: 320)
        gen.requestedTimeToleranceBefore = CMTime(seconds: 0.08, preferredTimescale: 600)
        gen.requestedTimeToleranceAfter = CMTime(seconds: 0.08, preferredTimescale: 600)

        let out = NSMutableData()
        guard let dest = CGImageDestinationCreateWithData(out, UTType.gif.identifier as CFString, frameCount, nil) else {
            return nil
        }
        let fileProps: [CFString: Any] = [
            kCGImagePropertyGIFDictionary: [kCGImagePropertyGIFLoopCount: 0]
        ]
        CGImageDestinationSetProperties(dest, fileProps as CFDictionary)
        var written = 0
        for i in 0..<frameCount {
            let t = max(0, startSec) + (Double(i) / Double(frameCount)) * safeClip
            let cm = CMTime(seconds: t, preferredTimescale: 600)
            guard let cg = try? gen.copyCGImage(at: cm, actualTime: nil),
                  let jpeg = UIImage(cgImage: cg).jpegData(compressionQuality: 0.8),
                  let styled = renderStickerImage(data: jpeg, sizePx: 240, shape: shape, whiteBorder: whiteBorder, caption: caption),
                  let frameCg = styled.cgImage else { continue }
            let frameProps: [CFString: Any] = [
                kCGImagePropertyGIFDictionary: [kCGImagePropertyGIFDelayTime: delay]
            ]
            CGImageDestinationAddImage(dest, frameCg, frameProps as CFDictionary)
            written += 1
        }
        guard written > 0, CGImageDestinationFinalize(dest) else { return nil }
        return out as Data
    }

    private func renderStickerImage(data: Data, sizePx: CGFloat, shape: String, whiteBorder: Bool, caption: String) -> UIImage? {
        guard let src = UIImage(data: data) else { return nil }
        let s = sizePx / 512.0
        let size = CGSize(width: sizePx, height: sizePx)
        let margin: CGFloat = 20.0 * s
        let stroke: CGFloat = whiteBorder ? (14.0 * s) : 0
        let inset = margin + stroke
        let format = UIGraphicsImageRendererFormat()
        format.opaque = false
        format.scale = 1
        return UIGraphicsImageRenderer(size: size, format: format).image { ctx in
            let borderRect = CGRect(x: margin, y: margin, width: sizePx - margin * 2, height: sizePx - margin * 2)
            let clipRect = CGRect(x: inset, y: inset, width: sizePx - inset * 2, height: sizePx - inset * 2)
            let pathFor: (CGRect) -> UIBezierPath = { r in
                if shape == "circle" { return UIBezierPath(ovalIn: r) }
                if shape == "square" { return UIBezierPath(roundedRect: r, cornerRadius: 18 * s) }
                return UIBezierPath(roundedRect: r, cornerRadius: 76 * s)
            }
            if whiteBorder {
                UIColor.white.setFill()
                pathFor(borderRect).fill()
            }
            ctx.cgContext.saveGState()
            pathFor(clipRect).addClip()
            let scale = max(clipRect.width / max(1, src.size.width), clipRect.height / max(1, src.size.height))
            let drawW = src.size.width * scale
            let drawH = src.size.height * scale
            let drawRect = CGRect(
                x: clipRect.midX - drawW / 2,
                y: clipRect.midY - drawH / 2,
                width: drawW,
                height: drawH
            )
            src.draw(in: drawRect)
            ctx.cgContext.restoreGState()

            let clean = String(caption.trimmingCharacters(in: .whitespacesAndNewlines).prefix(26))
            if !clean.isEmpty {
                let attrs: [NSAttributedString.Key: Any] = [
                    .font: UIFont.systemFont(ofSize: 48 * s, weight: .heavy),
                    .foregroundColor: UIColor.white,
                    .strokeColor: UIColor.black,
                    .strokeWidth: -4.0,
                ]
                let str = NSAttributedString(string: clean, attributes: attrs)
                let sz = str.size()
                str.draw(at: CGPoint(x: (sizePx - sz.width) / 2, y: sizePx - margin - sz.height - (16 * s)))
            }
        }
    }
    #endif
}

public struct KruzStickerInfoSheet: View {
    let stickerId: String?
    let imageUrl: String
    let title: String
    let packName: String
    let creatorHandle: String?
    let palette: KruzPalette
    let onToast: ((String) -> Void)?
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var store = KruzStickerStore.shared
    @State private var busy = false

    private var existing: KruzStickerItem? {
        store.myStickers.first {
            (stickerId != nil && !stickerId!.isEmpty && $0.id == stickerId) || $0.imageUrl == imageUrl
        }
    }

    public var body: some View {
        VStack(spacing: 14) {
            KruzStickerMediaView(urlString: imageUrl)
                .frame(width: 156, height: 156)

            Text(title.isEmpty ? (packName.isEmpty ? "Sticker" : packName) : title)
                .font(.system(size: 16, weight: .heavy))
                .foregroundColor(palette.inkPrimary)

            if let h = creatorHandle, !h.isEmpty {
                Text("Created by @\(h)")
                    .font(.system(size: 12.5))
                    .foregroundColor(palette.inkMuted)
            }

            Button {
                guard !busy else { return }
                busy = true
                Task {
                    if let ex = existing {
                        let ok = await KruzBackendClient.shared.removeStickerFromCollection(stickerId: ex.id)
                        await MainActor.run {
                            if ok {
                                store.removeLocal(ex.id)
                                onToast?("Removed from My Stickers")
                                dismiss()
                            }
                            busy = false
                        }
                    } else {
                        let saved = await KruzBackendClient.shared.saveStickerToCollection(
                            stickerId: stickerId,
                            imageUrl: imageUrl,
                            title: title,
                            packName: packName
                        )
                        await MainActor.run {
                            if let s = saved {
                                store.addLocal(s)
                                onToast?("Added to My Stickers")
                                dismiss()
                            }
                            busy = false
                        }
                    }
                }
            } label: {
                Text(busy ? "Please wait..." : (existing != nil ? "Remove from My Stickers" : "Add to My Stickers"))
                    .font(.system(size: 14, weight: .heavy))
                    .foregroundColor(existing != nil ? palette.crimson : .white)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 13)
                    .background(Capsule().fill(existing != nil ? palette.bgCard : palette.brand))
            }
            .disabled(busy)
        }
        .padding(20)
        .background(palette.bgCanvas)
        .presentationDetents([.medium])
    }
}
