import SwiftUI
import UIKit
import PhotosUI

/// Clean borderless Stories rail directly under the Pulse filter pills.
struct KruzStoriesRail: View {
    let palette: KruzPalette
    let stories: [StoryUserGroup]
    let selfStory: StoryUserGroup?
    let userAvatarUrl: String?
    let userInitials: String
    var isSelfSquare: Bool = false
    let onOpenStory: (Int) -> Void // -1 for selfStory
    let onOpenComposer: () -> Void

    var body: some View {
        let hasSelfSlides = !(selfStory?.slides.isEmpty ?? true)
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 12) {
                // Slot 0: Your Story
                VStack(spacing: 5) {
                    Button {
                        if hasSelfSlides { onOpenStory(-1) } else { onOpenComposer() }
                    } label: {
                        ZStack(alignment: .bottomTrailing) {
                            let selfUrl = selfStory?.avatarUrl ?? userAvatarUrl
                            KruzAvatar(
                                initials: userInitials.isEmpty ? "K" : userInitials,
                                colorHex: 0x2E323B,
                                avatarUrl: selfUrl,
                                size: hasSelfSlides ? 56 : 58,
                                isSquare: isSelfSquare
                            )
                            .padding(hasSelfSlides ? 3 : 0)
                            .overlay(
                                Group {
                                    if hasSelfSlides {
                                        if isSelfSquare {
                                            RoundedRectangle(cornerRadius: 18).stroke(palette.brand, lineWidth: 2.2)
                                        } else {
                                            Circle().stroke(palette.brand, lineWidth: 2.2)
                                        }
                                    }
                                }
                            )
                            Button(action: onOpenComposer) {
                                Image(systemName: "plus")
                                    .font(.system(size: 10, weight: .bold))
                                    .foregroundColor(.white)
                                    .frame(width: 21, height: 21)
                                    .background(palette.brand)
                                    .overlay(Circle().stroke(palette.bgCanvas, lineWidth: 2))
                                    .clipShape(Circle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .buttonStyle(.plain)

                    Text("Your story")
                        .font(.system(size: 11.5, weight: .medium))
                        .foregroundColor(palette.inkSecondary)
                        .lineLimit(1)
                }
                .frame(width: 66)

                ForEach(Array(stories.enumerated()), id: \.element.id) { idx, group in
                    Button { onOpenStory(idx) } label: {
                        VStack(spacing: 5) {
                            KruzAvatar(
                                initials: group.initials,
                                colorHex: group.accentHex,
                                imageName: group.avatarImage,
                                avatarUrl: group.avatarUrl,
                                size: 56,
                                isSquare: group.isSquareAvatar
                            )
                            .padding(3)
                            .overlay(
                                Group {
                                    let strokeColor = group.seen ? palette.borderStrong : (group.isCloseFriends ? palette.emerald : palette.brand)
                                    if group.isSquareAvatar {
                                        RoundedRectangle(cornerRadius: 18).stroke(strokeColor, lineWidth: group.seen ? 1.5 : 2.2)
                                    } else {
                                        Circle().stroke(strokeColor, lineWidth: group.seen ? 1.5 : 2.2)
                                    }
                                }
                            )
                            Text(group.handle.components(separatedBy: "_").first ?? group.handle)
                                .font(.system(size: 11.5, weight: group.seen ? .regular : .semibold))
                                .foregroundColor(group.seen ? palette.inkMuted : palette.inkPrimary)
                                .lineLimit(1)
                        }
                        .frame(width: 66)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
        }
    }
}

/// Fullscreen Story Viewer with segmented progress, pause, likes, viewers list, DM reply, and shared post card.
struct KruzStoryViewerOverlay: View {
    let palette: KruzPalette
    @Binding var groups: [StoryUserGroup]
    @State var groupIndex: Int
    @State var slideIndex: Int = 0
    let currentUserHandle: String
    let onRecordView: (String) -> Void
    let onToggleLike: (String, String) -> Void
    let onSendReply: (StoryUserGroup, StorySlideItem, String) -> Void
    let onDeleteSlide: (String, String) -> Void
    let onOpenSharedPost: (String, String) -> Void
    let onClose: () -> Void

    @State private var progress: CGFloat = 0
    @State private var paused = false
    @State private var replyText = ""
    @State private var showViewers = false
    @State private var viewers: [StoryViewerItem] = []
    @State private var loadingViewers = false
    @State private var dragY: CGFloat = 0

    private var safeGroupIdx: Int { min(max(0, groupIndex), max(0, groups.count - 1)) }
    private var group: StoryUserGroup? { groups.indices.contains(safeGroupIdx) ? groups[safeGroupIdx] : nil }
    private var slide: StorySlideItem? {
        guard let g = group, g.slides.indices.contains(slideIndex) else { return nil }
        return g.slides[slideIndex]
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if let g = group, let s = slide {
                ZStack {
                    // Slide background / media
                    if s.type == "text" {
                        LinearGradient(
                            colors: [Color(hex: s.bgHexStart), Color(hex: s.bgHexEnd)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                        .ignoresSafeArea()
                    } else if let url = s.mediaUrl, !url.isEmpty {
                        KruzBannerImage(urlString: url)
                            .ignoresSafeArea()
                    } else if let img = s.imageName {
                        KruzBannerImage(name: img)
                            .ignoresSafeArea()
                    } else {
                        Color(hex: s.bgHexStart).ignoresSafeArea()
                    }

                    // Shared Post Sticker Card
                    if let sp = s.sharedPost {
                        Button { onOpenSharedPost(sp.postKind, sp.postId) } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                HStack(spacing: 6) {
                                    KruzAvatar(initials: String(sp.authorName.prefix(2)), colorHex: 0x2E323B, avatarUrl: sp.authorAvatarUrl, size: 22, isSquare: sp.authorIsSquare)
                                    Text(sp.authorName).font(.system(size: 13, weight: .bold)).foregroundColor(.white)
                                    Text("@\(sp.authorHandle)").font(.system(size: 12)).foregroundColor(.white.opacity(0.75))
                                }
                                Text(sp.body).font(.system(size: 13.5)).foregroundColor(.white).lineLimit(4).multilineTextAlignment(.leading)
                            }
                            .padding(14)
                            .frame(maxWidth: 300, alignment: .leading)
                            .background(RoundedRectangle(cornerRadius: 16).fill(Color(hex: 0x151518).opacity(0.92)))
                            .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.white.opacity(0.16), lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }

                    // Text Overlay
                    if !s.textOverlay.isEmpty {
                        Text(s.textOverlay)
                            .font(.system(size: 22, weight: .heavy))
                            .foregroundColor(s.textStyle == 1 ? .black : .white)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 8)
                            .background(
                                s.textStyle == 1 ? Color.white : (s.textStyle == 2 ? palette.brand : Color.clear)
                            )
                            .clipShape(RoundedRectangle(cornerRadius: 12))
                            .padding(.horizontal, 24)
                    }

                    // Tap zones
                    HStack(spacing: 0) {
                        Color.clear.contentShape(Rectangle()).onTapGesture { prevSlide() }
                        Color.clear.contentShape(Rectangle()).onTapGesture { nextSlide() }
                    }

                    VStack {
                        // Segmented Progress + Header
                        VStack(spacing: 10) {
                            HStack(spacing: 4) {
                                ForEach(g.slides.indices, id: \.self) { idx in
                                    GeometryReader { geo in
                                        ZStack(alignment: .leading) {
                                            Capsule().fill(Color.white.opacity(0.30))
                                            let fillFrac: CGFloat = idx < slideIndex ? 1 : (idx == slideIndex ? progress : 0)
                                            Capsule().fill(Color.white).frame(width: geo.size.width * fillFrac)
                                        }
                                    }
                                    .frame(height: 2.5)
                                }
                            }
                            .padding(.horizontal, 12)
                            .padding(.top, 10)

                            HStack(spacing: 10) {
                                KruzAvatar(initials: g.initials, colorHex: g.accentHex, avatarUrl: g.avatarUrl, size: 34, isSquare: g.isSquareAvatar)
                                VStack(alignment: .leading, spacing: 1) {
                                    HStack(spacing: 4) {
                                        Text(g.authorName).font(.system(size: 14, weight: .bold)).foregroundColor(.white)
                                        if g.verified { KruzVerifiedBadge(size: 12, isGov: g.isGov, palette: palette) }
                                        if g.isCloseFriends {
                                            Text("Close Friends")
                                                .font(.system(size: 10, weight: .bold))
                                                .foregroundColor(.white)
                                                .padding(.horizontal, 6)
                                                .padding(.vertical, 2)
                                                .background(Capsule().fill(palette.emerald))
                                        }
                                    }
                                    Text("\(g.campus) · \(s.timeAgo)")
                                        .font(.system(size: 11.5))
                                        .foregroundColor(.white.opacity(0.75))
                                }
                                Spacer()
                                if g.isSelf || (!currentUserHandle.isEmpty && g.handle == currentUserHandle) {
                                    Button {
                                        onDeleteSlide(g.id, s.id)
                                        if g.slides.count <= 1 { onClose() } else { nextSlide() }
                                    } label: {
                                        Image(systemName: "trash")
                                            .font(.system(size: 14, weight: .bold))
                                            .foregroundColor(.white)
                                            .frame(width: 32, height: 32)
                                            .background(Circle().fill(Color.black.opacity(0.5)))
                                    }
                                }
                                Button(action: onClose) {
                                    Image(systemName: "xmark")
                                        .font(.system(size: 15, weight: .bold))
                                        .foregroundColor(.white)
                                        .frame(width: 32, height: 32)
                                        .background(Circle().fill(Color.black.opacity(0.5)))
                                }
                            }
                            .padding(.horizontal, 14)
                        }
                        .background(LinearGradient(colors: [.black.opacity(0.65), .clear], startPoint: .top, endPoint: .bottom))

                        Spacer()

                        // Caption & Bottom Bar
                        VStack(spacing: 10) {
                            if !s.caption.isEmpty {
                                Text(s.caption)
                                    .font(.system(size: 14))
                                    .foregroundColor(.white)
                                    .multilineTextAlignment(.center)
                                    .padding(.horizontal, 18)
                            }

                            HStack(spacing: 10) {
                                if g.isSelf || (!currentUserHandle.isEmpty && g.handle == currentUserHandle) {
                                    Button {
                                        paused = true
                                        showViewers = true
                                        loadingViewers = true
                                        Task {
                                            let rows = await KruzBackendClient.shared.listStoryViewers(storyId: s.id)
                                            let parsed = rows.map { r in
                                                let tier = SubscriptionTier.parse(r["account_tier"] as? String)
                                                let shape = ((r["avatar_shape"] as? String) ?? (tier.isOrg ? "square" : "circle")).lowercased()
                                                return StoryViewerItem(
                                                    id: (r["id"] as? String) ?? (r["viewer_id"] as? String) ?? UUID().uuidString,
                                                    handle: (r["handle"] as? String) ?? "user",
                                                    displayName: (r["display_name"] as? String) ?? "Kruz User",
                                                    avatarUrl: r["avatar_url"] as? String,
                                                    isSquareAvatar: tier.isOrg && shape == "square",
                                                    verified: tier.isVerified,
                                                    isOrg: tier.isOrg,
                                                    isGov: tier.isGov,
                                                    affiliatedOrg: r["affiliated_org"] as? String,
                                                    affiliatedOrgAvatarUrl: r["affiliated_org_avatar_url"] as? String,
                                                    liked: (r["liked"] as? Bool) ?? false,
                                                    viewedAt: KruzSupabaseDataService.relativeTime(from: r["viewed_at"] as? String)
                                                )
                                            }
                                            await MainActor.run {
                                                viewers = parsed
                                                loadingViewers = false
                                            }
                                        }
                                    } label: {
                                        HStack(spacing: 6) {
                                            Image(systemName: "eye.fill")
                                            Text("\(max(s.viewsCount, viewers.count)) views")
                                        }
                                        .font(.system(size: 13.5, weight: .bold))
                                        .foregroundColor(.white)
                                        .padding(.horizontal, 16)
                                        .frame(height: 42)
                                        .background(Capsule().fill(Color.white.opacity(0.16)))
                                    }
                                    Spacer()
                                } else {
                                    HStack {
                                        TextField("Reply to \(g.authorName)...", text: $replyText)
                                            .font(.system(size: 14))
                                            .foregroundColor(.white)
                                            .onTapGesture { paused = true }
                                        if !replyText.trimmingCharacters(in: .whitespaces).isEmpty {
                                            Button {
                                                let txt = replyText.trimmingCharacters(in: .whitespacesAndNewlines)
                                                replyText = ""
                                                paused = false
                                                onSendReply(g, s, txt)
                                            } label: {
                                                Image(systemName: "paperplane.fill")
                                                    .foregroundColor(palette.brand)
                                            }
                                        }
                                    }
                                    .padding(.horizontal, 14)
                                    .frame(height: 42)
                                    .background(Capsule().fill(Color.white.opacity(0.14)))
                                    .overlay(Capsule().stroke(Color.white.opacity(0.22), lineWidth: 1))

                                    Button {
                                        onToggleLike(g.id, s.id)
                                    } label: {
                                        Image(systemName: s.liked ? "heart.fill" : "heart")
                                            .font(.system(size: 20, weight: .semibold))
                                            .foregroundColor(s.liked ? palette.coral : .white)
                                            .frame(width: 42, height: 42)
                                            .background(Circle().fill(Color.white.opacity(0.14)))
                                    }
                                }
                            }
                            .padding(.horizontal, 14)
                            .padding(.bottom, 18)
                        }
                        .background(LinearGradient(colors: [.clear, .black.opacity(0.72)], startPoint: .top, endPoint: .bottom))
                    }
                }
                .offset(y: dragY)
                .gesture(
                    DragGesture(minimumDistance: 14)
                        .onChanged { val in
                            if val.translation.height > 0 { dragY = val.translation.height }
                            paused = true
                        }
                        .onEnded { val in
                            if val.translation.height > 110 {
                                onClose()
                            } else {
                                withAnimation(.spring()) { dragY = 0 }
                                paused = false
                            }
                        }
                )
                .onAppear {
                    onRecordView(s.id)
                }
                .onChange(of: slideIndex) { _ in
                    progress = 0
                    if let cur = slide { onRecordView(cur.id) }
                }
                .task(id: "\(safeGroupIdx)-\(slideIndex)-\(paused)") {
                    while !paused && !Task.isCancelled {
                        try? await Task.sleep(nanoseconds: 50_000_000)
                        let step = CGFloat(50.0 / Double(max(2000, s.durationMs)))
                        progress = min(1.0, progress + step)
                        if progress >= 1.0 {
                            nextSlide()
                            break
                        }
                    }
                }
                .sheet(isPresented: $showViewers, onDismiss: { paused = false }) {
                    NavigationStack {
                        List {
                            if loadingViewers {
                                ProgressView("Loading viewers...")
                            } else if viewers.isEmpty {
                                Text("No views yet.").foregroundColor(.secondary)
                            } else {
                                ForEach(viewers) { v in
                                    HStack(spacing: 10) {
                                        KruzAvatar(initials: String(v.displayName.prefix(2)), colorHex: 0x2E323B, avatarUrl: v.avatarUrl, size: 36, isSquare: v.isSquareAvatar)
                                        VStack(alignment: .leading) {
                                            Text(v.displayName).font(.system(size: 14, weight: .bold))
                                            Text("@\(v.handle) · \(v.viewedAt)").font(.system(size: 12)).foregroundColor(.secondary)
                                        }
                                        Spacer()
                                        if v.liked {
                                            Image(systemName: "heart.fill").foregroundColor(palette.coral)
                                        }
                                    }
                                }
                            }
                        }
                        .navigationTitle("Story Viewers")
                        .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { showViewers = false } } }
                    }
                    .presentationDetents([.medium])
                }
            } else {
                Color.clear.onAppear { onClose() }
            }
        }
    }

    private func nextSlide() {
        guard let g = group else { onClose(); return }
        if slideIndex + 1 < g.slides.count {
            slideIndex += 1
            progress = 0
        } else if safeGroupIdx + 1 < groups.count {
            groupIndex = safeGroupIdx + 1
            slideIndex = 0
            progress = 0
        } else {
            onClose()
        }
    }

    private func prevSlide() {
        if slideIndex > 0 {
            slideIndex -= 1
            progress = 0
        } else if safeGroupIdx > 0 {
            groupIndex = safeGroupIdx - 1
            slideIndex = max(0, (groups[safeGroupIdx - 1].slides.count) - 1)
            progress = 0
        } else {
            progress = 0
        }
    }
}

/// Story Composer (Text, Photo/Video upload to `kruz-media`, Close Friends toggle).
struct KruzStoryComposerView: View {
    let palette: KruzPalette
    let campus: String
    let onPublished: () -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var storyType = "text" // "text" | "photo"
    @State private var caption = ""
    @State private var textOverlay = ""
    @State private var closeFriends = false
    @State private var presetIdx = 0
    @State private var pickerItem: PhotosPickerItem? = nil
    @State private var pickedData: Data? = nil
    @State private var publishing = false

    private let bgPresets: [(String, UInt32, UInt32)] = [
        ("Obsidian", 0x141720, 0x0A0B0E),
        ("Coral Dusk", 0x3A1811, 0x141118),
        ("Deep Indigo", 0x151C38, 0x0D0F18),
        ("Forest Slate", 0x0E291D, 0x0C1414),
    ]

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                Picker("Type", selection: $storyType) {
                    Text("Text").tag("text")
                    Text("Photo").tag("photo")
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)

                if storyType == "text" {
                    ZStack {
                        let preset = bgPresets[presetIdx]
                        RoundedRectangle(cornerRadius: 20)
                            .fill(LinearGradient(colors: [Color(hex: preset.1), Color(hex: preset.2)], startPoint: .topLeading, endPoint: .bottomTrailing))
                            .frame(height: 280)
                        TextField("Share a moment...", text: $textOverlay, axis: .vertical)
                            .font(.system(size: 22, weight: .heavy))
                            .foregroundColor(.white)
                            .multilineTextAlignment(.center)
                            .padding(24)
                    }
                    .padding(.horizontal, 16)

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(bgPresets.indices, id: \.self) { i in
                                Button { presetIdx = i } label: {
                                    Text(bgPresets[i].0)
                                        .font(.system(size: 12.5, weight: presetIdx == i ? .bold : .medium))
                                        .foregroundColor(presetIdx == i ? palette.btnSolidInk : palette.inkPrimary)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 7)
                                        .background(Capsule().fill(presetIdx == i ? palette.btnSolidBg : palette.bgCard))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.horizontal, 16)
                    }
                } else {
                    PhotosPicker(selection: $pickerItem, matching: .images) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle).frame(height: 280)
                            #if canImport(UIKit)
                            if let data = pickedData, let ui = UIImage(data: data) {
                                Image(uiImage: ui).resizable().scaledToFill().frame(height: 280).clipShape(RoundedRectangle(cornerRadius: 20))
                            } else {
                                VStack(spacing: 8) {
                                    Image(systemName: "photo.on.rectangle.angled").font(.system(size: 28)).foregroundColor(palette.brand)
                                    Text("Select photo for story").font(.system(size: 14, weight: .bold)).foregroundColor(palette.inkPrimary)
                                }
                            }
                            #else
                            Text("Select photo").foregroundColor(palette.inkPrimary)
                            #endif
                        }
                        .padding(.horizontal, 16)
                    }
                    .onChange(of: pickerItem) { item in
                        Task {
                            if let data = try? await item?.loadTransferable(type: Data.self) {
                                await MainActor.run { pickedData = data }
                            }
                        }
                    }
                }

                TextField("Add a caption...", text: $caption)
                    .padding(12)
                    .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                    .padding(.horizontal, 16)

                Toggle("Close Friends only", isOn: $closeFriends)
                    .tint(palette.emerald)
                    .padding(.horizontal, 18)

                Spacer()

                Button {
                    publishStory()
                } label: {
                    Text(publishing ? "Publishing..." : "Share to Story")
                        .font(.system(size: 15, weight: .heavy))
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 50)
                        .background(Capsule().fill(palette.brand))
                        .padding(.horizontal, 16)
                }
                .disabled(publishing)
            }
            .padding(.vertical, 12)
            .background(palette.bgCanvas)
            .navigationTitle("Add to Story")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarLeading) { Button("Cancel") { dismiss() } } }
        }
    }

    private func publishStory() {
        guard !publishing, let uid = KruzBackendClient.shared.currentUserId else { return }
        if storyType == "text" && textOverlay.trimmingCharacters(in: .whitespaces).isEmpty {
            onToast("Write something for your story")
            return
        }
        if storyType == "photo" && pickedData == nil {
            onToast("Pick a photo first")
            return
        }
        publishing = true
        let uploadId = "story-\(UUID().uuidString)"
        KruzLiveActivityManager.shared.startOrUpdateUpload(uploadId: uploadId, mediaKind: "Story", statusLabel: "Publishing story...", progress: 0.25)
        Task {
            var mediaUrl: String? = nil
            if let data = pickedData {
                KruzLiveActivityManager.shared.startOrUpdateUpload(uploadId: uploadId, mediaKind: "Story", statusLabel: "Uploading photo...", progress: 0.55)
                mediaUrl = await KruzBackendClient.shared.uploadMedia(folder: "stories", fileName: "story.jpg", data: data, contentType: "image/jpeg")
            }
            let preset = bgPresets[presetIdx]
            let expires = ISO8601DateFormatter().string(from: Date().addingTimeInterval(24 * 3600))
            let payload: [String: Any] = [
                "author_id": uid,
                "slide_type": storyType,
                "media_url": mediaUrl ?? NSNull(),
                "caption": caption.trimmingCharacters(in: .whitespacesAndNewlines),
                "text_overlay": textOverlay.trimmingCharacters(in: .whitespacesAndNewlines),
                "bg_hex_start": String(format: "#%06X", preset.1),
                "bg_hex_end": String(format: "#%06X", preset.2),
                "campus": campus,
                "close_friends": closeFriends,
                "expires_at": expires,
            ]
            let inserted = await KruzBackendClient.shared.insertRow("stories", payload: payload)
            KruzLiveActivityManager.shared.finishUpload(uploadId: uploadId, label: inserted != nil ? "Story live" : "Upload failed")
            await MainActor.run {
                publishing = false
                if inserted != nil {
                    onToast("Story shared!")
                    onPublished()
                    dismiss()
                } else {
                    onToast("Could not share story. Please try again.")
                }
            }
        }
    }
}
