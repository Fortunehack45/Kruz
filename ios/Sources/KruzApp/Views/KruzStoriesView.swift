import SwiftUI
import UIKit
import PhotosUI
import AVKit
import AVFoundation
import UniformTypeIdentifiers

private let kruzMaxStoryVideoSeconds: Double = 120.0

private struct KruzPickedStoryVideo: Transferable {
    let url: URL

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .movie) { movie in
            SentTransferredFile(movie.url)
        } importing: { received in
            let copy = FileManager.default.temporaryDirectory
                .appendingPathComponent("kruz_story_pick_\(UUID().uuidString).mp4")
            try? FileManager.default.removeItem(at: copy)
            try FileManager.default.copyItem(at: received.file, to: copy)
            return Self(url: copy)
        }
    }
}

private func formatStorySeconds(_ seconds: Double) -> String {
    let total = max(0, Int(seconds.rounded(.down)))
    return String(format: "%d:%02d", total / 60, total % 60)
}

private func isStoryVideoSlide(_ slide: StorySlideItem) -> Bool {
    if slide.type == "video" { return true }
    guard let raw = slide.mediaUrl?.split(separator: "?").first?.lowercased() else { return false }
    return raw.hasSuffix(".mp4") || raw.hasSuffix(".mov") || raw.hasSuffix(".webm") || raw.hasSuffix(".mkv") || raw.hasSuffix(".m4v")
}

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
    @Environment(\.kruzLayoutMode) private var layoutMode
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
    @State private var videoPlayer: AVPlayer? = nil
    @State private var videoSlideAdvanced = false

    private var safeGroupIdx: Int { min(max(0, groupIndex), max(0, groups.count - 1)) }
    private var group: StoryUserGroup? { groups.indices.contains(safeGroupIdx) ? groups[safeGroupIdx] : nil }
    private var slide: StorySlideItem? {
        guard let g = group, g.slides.indices.contains(slideIndex) else { return nil }
        return g.slides[slideIndex]
    }

    var body: some View {
        GeometryReader { stageGeo in
        ZStack {
            Color.black.ignoresSafeArea()
            if let g = group, let s = slide {
                let stageH = max(360, min(stageGeo.size.height - 32, 800))
                let stageW = min(440, stageH * 9.0 / 16.0)
                ZStack {
                    // Slide background / media
                    if s.type == "text" {
                        LinearGradient(
                            colors: [Color(hex: s.bgHexStart), Color(hex: s.bgHexEnd)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                        .ignoresSafeArea()
                    } else if isStoryVideoSlide(s), let urlStr = s.mediaUrl, !urlStr.isEmpty {
                        ZStack {
                            LinearGradient(
                                colors: [Color(hex: s.bgHexStart), Color(hex: s.bgHexEnd)],
                                startPoint: .topLeading,
                                endPoint: .bottomTrailing
                            )
                            if let player = videoPlayer {
                                VideoPlayer(player: player)
                                    .allowsHitTesting(false)
                            }
                        }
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
                        let pill = max(0, s.textStyle) % 3
                        let fontIdx = (max(0, s.textStyle) / 3) % 5
                        let displayText = fontIdx == 4 ? s.textOverlay.uppercased() : s.textOverlay
                        let fontDesign: Font.Design = fontIdx == 1 ? .serif : (fontIdx == 2 ? .monospaced : .default)
                        let fontWeight: Font.Weight = fontIdx == 4 ? .black : (fontIdx == 0 ? .heavy : .bold)
                        Text(displayText)
                            .font(.system(size: 22, weight: fontWeight, design: fontDesign))
                            .italic(fontIdx == 3)
                            .tracking(fontIdx == 4 ? 1.2 : 0)
                            .foregroundColor(pill == 1 ? .black : .white)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 8)
                            .background(
                                pill == 1 ? Color.white : (pill == 2 ? palette.brand : Color.clear)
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
                .frame(
                    width: layoutMode.isTabletOrWide ? stageW : nil,
                    height: layoutMode.isTabletOrWide ? stageH : nil
                )
                .clipShape(RoundedRectangle(cornerRadius: layoutMode.isTabletOrWide ? 20 : 0))
                .overlay {
                    if layoutMode.isTabletOrWide {
                        RoundedRectangle(cornerRadius: 20).stroke(Color.white.opacity(0.14), lineWidth: 1)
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
                    setupVideoPlayerIfNeeded(for: s)
                }
                .onDisappear {
                    videoPlayer?.pause()
                    videoPlayer = nil
                }
                .onChange(of: slideIndex) { _ in
                    progress = 0
                    videoSlideAdvanced = false
                    if let cur = slide {
                        onRecordView(cur.id)
                        setupVideoPlayerIfNeeded(for: cur)
                    }
                }
                .onChange(of: groupIndex) { _ in
                    progress = 0
                    videoSlideAdvanced = false
                    if let cur = slide {
                        onRecordView(cur.id)
                        setupVideoPlayerIfNeeded(for: cur)
                    }
                }
                .onChange(of: paused) { isPaused in
                    if isPaused { videoPlayer?.pause() } else { videoPlayer?.play() }
                }
                .onReceive(NotificationCenter.default.publisher(for: .kruzPauseBackgroundMedia)) { _ in
                    videoPlayer?.pause()
                }
                .task(id: "\(safeGroupIdx)-\(slideIndex)-\(paused)") {
                    if isStoryVideoSlide(s) {
                        if !paused { videoPlayer?.play() } else { videoPlayer?.pause() }
                        while !paused && !Task.isCancelled {
                            try? await Task.sleep(nanoseconds: 100_000_000)
                            guard let player = videoPlayer, let item = player.currentItem else { continue }
                            let curSec = CMTimeGetSeconds(player.currentTime())
                            let rawDur = CMTimeGetSeconds(item.duration)
                            if rawDur.isFinite && rawDur > 0.2 {
                                let effDur = min(rawDur, kruzMaxStoryVideoSeconds)
                                progress = CGFloat(min(1.0, max(0.0, curSec / effDur)))
                                if !videoSlideAdvanced && curSec >= effDur - 0.15 {
                                    videoSlideAdvanced = true
                                    player.pause()
                                    nextSlide()
                                    break
                                }
                            }
                        }
                    } else {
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
                    .presentationDetents([.medium, .large])
                }
            } else {
                Color.clear.onAppear { onClose() }
            }
        }
        }
    }

    private func setupVideoPlayerIfNeeded(for currentSlide: StorySlideItem) {
        videoPlayer?.pause()
        if isStoryVideoSlide(currentSlide), let urlStr = currentSlide.mediaUrl, let url = URL(string: urlStr) {
            let player = AVPlayer(url: url)
            videoPlayer = player
            if !paused { player.play() }
        } else {
            videoPlayer = nil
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

    @State private var storyType = "text" // "text" | "photo" | "video"
    @State private var caption = ""
    @State private var textOverlay = ""
    @State private var closeFriends = false
    @State private var presetIdx = 0
    @State private var pickerItem: PhotosPickerItem? = nil
    @State private var pickedData: Data? = nil
    @State private var videoPickerItem: PhotosPickerItem? = nil
    @State private var pickedVideoUrl: URL? = nil
    @State private var previewPlayer: AVPlayer? = nil
    @State private var videoDurationSec: Double = 0
    @State private var trimStartSec: Double = 0
    @State private var trimEndSec: Double = 0
    @State private var publishing = false

    private let bgPresets: [(String, UInt32, UInt32)] = [
        ("Obsidian", 0x141720, 0x0A0B0E),
        ("Coral Dusk", 0x3A1811, 0x141118),
        ("Deep Indigo", 0x151C38, 0x0D0F18),
        ("Forest Slate", 0x0E291D, 0x0C1414),
    ]

    var body: some View {
        NavigationStack {
            ScrollView(showsIndicators: false) {
                KruzCenteredFeedContainer(maxWidth: 540) {
                    VStack(spacing: 16) {
                Picker("Type", selection: $storyType) {
                    Text("Text").tag("text")
                    Text("Photo").tag("photo")
                    Text("Video").tag("video")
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
                } else if storyType == "photo" {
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
                } else {
                    VStack(spacing: 10) {
                        if let player = previewPlayer {
                            VideoPlayer(player: player)
                                .frame(height: 240)
                                .clipShape(RoundedRectangle(cornerRadius: 20))
                                .padding(.horizontal, 16)
                            PhotosPicker(selection: $videoPickerItem, matching: .videos) {
                                Text("Choose different video")
                                    .font(.system(size: 12.5, weight: .bold))
                                    .foregroundColor(palette.brand)
                            }
                        } else {
                            PhotosPicker(selection: $videoPickerItem, matching: .videos) {
                                ZStack {
                                    RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle).frame(height: 240)
                                    VStack(spacing: 8) {
                                        Image(systemName: "video.badge.plus").font(.system(size: 28)).foregroundColor(palette.brand)
                                        Text("Select video for story (up to 2:00)").font(.system(size: 14, weight: .bold)).foregroundColor(palette.inkPrimary)
                                        Text("Longer videos can be trimmed to any 2-minute clip").font(.system(size: 12)).foregroundColor(palette.inkMuted)
                                    }
                                }
                                .padding(.horizontal, 16)
                            }
                        }

                        if videoDurationSec > 1.0 {
                            VStack(spacing: 6) {
                                if videoDurationSec > kruzMaxStoryVideoSeconds {
                                    Text("Story videos can be up to 2:00 — drag to pick any 2-minute clip.")
                                        .font(.system(size: 11.5, weight: .semibold))
                                        .foregroundColor(palette.brand)
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                }
                                HStack {
                                    Text(videoDurationSec > kruzMaxStoryVideoSeconds ? "Trim · 2:00 max" : "Trim")
                                        .font(.system(size: 11.5, weight: .bold))
                                        .foregroundColor(palette.inkSecondary)
                                    Spacer()
                                    Text("\(formatStorySeconds(trimStartSec)) - \(formatStorySeconds(trimEndSec)) (\(formatStorySeconds(max(0, trimEndSec - trimStartSec))))")
                                        .font(.system(size: 11.5, weight: .bold))
                                        .foregroundColor(palette.inkPrimary)
                                }
                                HStack(spacing: 10) {
                                    Slider(
                                        value: Binding(
                                            get: { trimStartSec },
                                            set: { newStart in
                                                let maxStart = max(0, videoDurationSec - 1.0)
                                                trimStartSec = min(max(0, newStart), maxStart)
                                                if trimEndSec - trimStartSec < 1.0 {
                                                    trimEndSec = min(videoDurationSec, trimStartSec + 1.0)
                                                }
                                                if trimEndSec - trimStartSec > kruzMaxStoryVideoSeconds {
                                                    trimEndSec = min(videoDurationSec, trimStartSec + kruzMaxStoryVideoSeconds)
                                                }
                                                previewPlayer?.seek(to: CMTime(seconds: trimStartSec, preferredTimescale: 600))
                                            }
                                        ),
                                        in: 0...max(1.0, videoDurationSec)
                                    )
                                    .tint(palette.brand)

                                    Slider(
                                        value: Binding(
                                            get: { trimEndSec },
                                            set: { newEnd in
                                                trimEndSec = min(videoDurationSec, max(1.0, newEnd))
                                                if trimEndSec - trimStartSec < 1.0 {
                                                    trimStartSec = max(0, trimEndSec - 1.0)
                                                }
                                                if trimEndSec - trimStartSec > kruzMaxStoryVideoSeconds {
                                                    trimStartSec = max(0, trimEndSec - kruzMaxStoryVideoSeconds)
                                                }
                                            }
                                        ),
                                        in: 0...max(1.0, videoDurationSec)
                                    )
                                }
                            }
                            .padding(.horizontal, 16)
                        }
                    }
                    .onChange(of: videoPickerItem) { item in
                        Task {
                            guard let picked = try? await item?.loadTransferable(type: KruzPickedStoryVideo.self) else { return }
                            let asset = AVURLAsset(url: picked.url)
                            let dur = (try? await asset.load(.duration)).map { CMTimeGetSeconds($0) } ?? 0
                            await MainActor.run {
                                previewPlayer?.pause()
                                pickedVideoUrl = picked.url
                                videoDurationSec = dur.isFinite && dur > 0 ? dur : 0
                                trimStartSec = 0
                                trimEndSec = min(videoDurationSec, kruzMaxStoryVideoSeconds)
                                let player = AVPlayer(url: picked.url)
                                previewPlayer = player
                                player.play()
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
                }
            }
            .background(palette.bgCanvas)
            .navigationTitle("Add to Story")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarLeading) { Button("Cancel") { previewPlayer?.pause(); dismiss() } } }
            .onDisappear { previewPlayer?.pause() }
            .onReceive(NotificationCenter.default.publisher(for: .kruzPauseBackgroundMedia)) { _ in
                previewPlayer?.pause()
            }
        }
    }

    private func trimStoryVideoIfNeeded(sourceUrl: URL, startSec: Double, endSec: Double, totalDur: Double) async -> URL {
        let clampedStart = max(0, min(startSec, max(0, totalDur - 1.0)))
        let clampedEnd = min(totalDur, min(max(clampedStart + 1.0, endSec), clampedStart + kruzMaxStoryVideoSeconds))
        let needsTrim = totalDur > kruzMaxStoryVideoSeconds || clampedStart > 0.25 || clampedEnd < totalDur - 0.25
        guard needsTrim else { return sourceUrl }
        let asset = AVURLAsset(url: sourceUrl)
        let outUrl = FileManager.default.temporaryDirectory
            .appendingPathComponent("kruz_story_trim_\(UUID().uuidString).mp4")
        try? FileManager.default.removeItem(at: outUrl)
        let session = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetPassthrough)
            ?? AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetHighestQuality)
        guard let exporter = session else { return sourceUrl }
        exporter.outputURL = outUrl
        exporter.outputFileType = .mp4
        exporter.shouldOptimizeForNetworkUse = true
        exporter.timeRange = CMTimeRange(
            start: CMTime(seconds: clampedStart, preferredTimescale: 600),
            duration: CMTime(seconds: max(1.0, clampedEnd - clampedStart), preferredTimescale: 600)
        )
        await withCheckedContinuation { cont in
            exporter.exportAsynchronously { cont.resume() }
        }
        return exporter.status == .completed ? outUrl : sourceUrl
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
        if storyType == "video" && pickedVideoUrl == nil {
            onToast("Pick a video first")
            return
        }
        publishing = true
        previewPlayer?.pause()
        let uploadId = "story-\(UUID().uuidString)"
        KruzLiveActivityManager.shared.startOrUpdateUpload(uploadId: uploadId, mediaKind: "Story", statusLabel: "Publishing story...", progress: 0.25)
        Task {
            var mediaUrl: String? = nil
            if storyType == "photo", let data = pickedData {
                KruzLiveActivityManager.shared.startOrUpdateUpload(uploadId: uploadId, mediaKind: "Story", statusLabel: "Uploading photo...", progress: 0.55)
                mediaUrl = await KruzBackendClient.shared.uploadMedia(folder: "stories", fileName: "story.jpg", data: data, contentType: "image/jpeg")
            } else if storyType == "video", let videoUrl = pickedVideoUrl {
                KruzLiveActivityManager.shared.startOrUpdateUpload(uploadId: uploadId, mediaKind: "Story", statusLabel: "Preparing video...", progress: 0.40)
                let finalUrl = await trimStoryVideoIfNeeded(
                    sourceUrl: videoUrl,
                    startSec: trimStartSec,
                    endSec: trimEndSec,
                    totalDur: videoDurationSec
                )
                if let data = try? Data(contentsOf: finalUrl) {
                    if data.count > 100 * 1024 * 1024 {
                        KruzLiveActivityManager.shared.finishUpload(uploadId: uploadId, label: "Video too large")
                        await MainActor.run {
                            publishing = false
                            onToast("Video exceeds 100 MB. Try trimming a shorter clip.")
                        }
                        return
                    }
                    KruzLiveActivityManager.shared.startOrUpdateUpload(uploadId: uploadId, mediaKind: "Story", statusLabel: "Uploading video...", progress: 0.65)
                    mediaUrl = await KruzBackendClient.shared.uploadMedia(folder: "stories", fileName: "story.mp4", data: data, contentType: "video/mp4")
                }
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
