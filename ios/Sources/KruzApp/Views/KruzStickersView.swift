import Foundation
import SwiftUI
import PhotosUI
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
                            Text("Turn any photo into a sticker — free for everyone")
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
                                AsyncImage(url: URL(string: st.imageUrl)) { phase in
                                    if let img = phase.image {
                                        img.resizable().scaledToFit()
                                    } else {
                                        Color.clear
                                    }
                                }
                                .frame(height: 76)
                                .frame(maxWidth: .infinity)
                                .padding(6)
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
                                AsyncImage(url: URL(string: st.imageUrl)) { phase in
                                    if let img = phase.image {
                                        img.resizable().scaledToFit()
                                    } else {
                                        Color.clear
                                    }
                                }
                                .frame(height: 76)
                                .frame(maxWidth: .infinity)
                                .padding(6)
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
    @State private var shape: String = "rounded"
    @State private var whiteBorder: Bool = true
    @State private var caption: String = ""
    @State private var saving: Bool = false

    public var body: some View {
        NavigationStack {
            VStack(spacing: 14) {
                PhotosPicker(selection: $pickedItem, matching: .images) {
                    ZStack {
                        RoundedRectangle(cornerRadius: 18)
                            .fill(palette.bgCard)
                            .frame(width: 176, height: 176)
                        #if canImport(UIKit)
                        if let data = sourceData, let uiImg = renderStickerImage(data: data, shape: shape, whiteBorder: whiteBorder, caption: caption) {
                            Image(uiImage: uiImg)
                                .resizable()
                                .scaledToFit()
                                .frame(width: 164, height: 164)
                        } else {
                            VStack(spacing: 8) {
                                Image(systemName: "photo.badge.plus")
                                    .font(.system(size: 28))
                                    .foregroundColor(palette.brand)
                                Text("Tap to pick photo")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundColor(palette.inkSecondary)
                            }
                        }
                        #endif
                    }
                }
                .onChange(of: pickedItem) { item in
                    Task {
                        if let d = try? await item?.loadTransferable(type: Data.self) {
                            await MainActor.run { sourceData = d }
                        }
                    }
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
                    guard let data = sourceData, !saving else { return }
                    saving = true
                    Task {
                        var uploadBytes = data
                        #if canImport(UIKit)
                        if let img = renderStickerImage(data: data, shape: shape, whiteBorder: whiteBorder, caption: caption),
                           let png = img.pngData() {
                            uploadBytes = png
                        }
                        #endif
                        if let url = await KruzBackendClient.shared.uploadMedia(
                            folder: "stickers",
                            fileName: "sticker_\(Int(Date().timeIntervalSince1970)).png",
                            data: uploadBytes,
                            contentType: "image/png"
                        ),
                           let created = await KruzBackendClient.shared.createSticker(
                            imageUrl: url,
                            title: String(caption.trimmingCharacters(in: .whitespacesAndNewlines).prefix(40)),
                            packName: "My Stickers"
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
                        .background(Capsule().fill(sourceData != nil && !saving ? palette.brand : palette.bgCard))
                }
                .disabled(sourceData == nil || saving)
                Spacer()
            }
            .padding(18)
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
    private func renderStickerImage(data: Data, shape: String, whiteBorder: Bool, caption: String) -> UIImage? {
        guard let src = UIImage(data: data) else { return nil }
        let size = CGSize(width: 512, height: 512)
        let margin: CGFloat = 20
        let stroke: CGFloat = whiteBorder ? 14 : 0
        let inset = margin + stroke
        let format = UIGraphicsImageRendererFormat()
        format.opaque = false
        format.scale = 1
        return UIGraphicsImageRenderer(size: size, format: format).image { ctx in
            let borderRect = CGRect(x: margin, y: margin, width: 512 - margin * 2, height: 512 - margin * 2)
            let clipRect = CGRect(x: inset, y: inset, width: 512 - inset * 2, height: 512 - inset * 2)
            let pathFor: (CGRect) -> UIBezierPath = { r in
                if shape == "circle" { return UIBezierPath(ovalIn: r) }
                if shape == "square" { return UIBezierPath(roundedRect: r, cornerRadius: 18) }
                return UIBezierPath(roundedRect: r, cornerRadius: 76)
            }
            if whiteBorder {
                UIColor.white.setFill()
                pathFor(borderRect).fill()
            }
            ctx.cgContext.saveGState()
            pathFor(clipRect).addClip()
            let scale = max(clipRect.width / src.size.width, clipRect.height / src.size.height)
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
                    .font: UIFont.systemFont(ofSize: 48, weight: .heavy),
                    .foregroundColor: UIColor.white,
                    .strokeColor: UIColor.black,
                    .strokeWidth: -4.0,
                ]
                let str = NSAttributedString(string: clean, attributes: attrs)
                let sz = str.size()
                str.draw(at: CGPoint(x: (512 - sz.width) / 2, y: 512 - margin - sz.height - 16))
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
            AsyncImage(url: URL(string: imageUrl)) { phase in
                if let img = phase.image { img.resizable().scaledToFit() }
                else { ProgressView() }
            }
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
