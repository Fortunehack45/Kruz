import SwiftUI
import AVFoundation

#if canImport(UIKit)
import UIKit

private final class KruzPlayerView: UIView {
    override static var layerClass: AnyClass { AVPlayerLayer.self }
    var playerLayer: AVPlayerLayer? { layer as? AVPlayerLayer }
}

struct KruzVideoSurface: UIViewRepresentable {
    let url: URL
    @Binding var isPlaying: Bool
    @Binding var isMuted: Bool
    @Binding var progress: Double

    func makeCoordinator() -> Coordinator { Coordinator(parent: self) }

    func makeUIView(context: Context) -> KruzPlayerView {
        let view = KruzPlayerView()
        view.backgroundColor = .black
        let item = AVPlayerItem(url: url)
        item.preferredForwardBufferDuration = KruzMemoryManager.shared.config.videoForwardBufferSeconds
        let player = AVPlayer(playerItem: item)
        player.automaticallyWaitsToMinimizeStalling = true
        player.isMuted = isMuted
        view.playerLayer?.player = player
        view.playerLayer?.videoGravity = .resizeAspectFill
        context.coordinator.player = player
        context.coordinator.observe(player: player)
        if isPlaying { player.play() }
        return view
    }

    func updateUIView(_ uiView: KruzPlayerView, context: Context) {
        guard let player = context.coordinator.player else { return }
        player.isMuted = isMuted
        if isPlaying {
            if player.timeControlStatus != .playing { player.play() }
        } else {
            player.pause()
        }
    }

    static func dismantleUIView(_ uiView: KruzPlayerView, coordinator: Coordinator) {
        coordinator.cleanup()
        uiView.playerLayer?.player = nil
    }

    final class Coordinator: NSObject {
        var parent: KruzVideoSurface
        var player: AVPlayer?
        private var timeObserver: Any?
        private var endObserver: NSObjectProtocol?

        init(parent: KruzVideoSurface) {
            self.parent = parent
        }

        func observe(player: AVPlayer) {
            let interval = CMTime(seconds: 0.25, preferredTimescale: 600)
            timeObserver = player.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] time in
                guard let self, let item = player.currentItem else { return }
                let dur = item.duration.seconds
                if dur.isFinite && dur > 0 {
                    self.parent.progress = min(1, max(0, time.seconds / dur))
                }
            }
            endObserver = NotificationCenter.default.addObserver(
                forName: .AVPlayerItemDidPlayToEndTime,
                object: player.currentItem,
                queue: .main
            ) { [weak self, weak player] _ in
                guard let self, let player else { return }
                player.seek(to: .zero)
                if self.parent.isPlaying { player.play() }
            }
        }

        func cleanup() {
            if let obs = timeObserver {
                player?.removeTimeObserver(obs)
                timeObserver = nil
            }
            if let endObs = endObserver {
                NotificationCenter.default.removeObserver(endObs)
                endObserver = nil
            }
            player?.pause()
            player?.replaceCurrentItem(with: nil)
            player = nil
        }
    }
}
#else
struct KruzVideoSurface: View {
    let url: URL
    @Binding var isPlaying: Bool
    @Binding var isMuted: Bool
    @Binding var progress: Double
    var body: some View { Color.black }
}
#endif

struct ReelsView: View {
    let palette: KruzPalette
    @Binding var reels: [ReelCardItem]
    let dataSaver: Bool
    var initialReelId: String? = nil
    var initialOpenComments: Bool = false
    var initialCommentId: String? = nil
    var focusCommentNonce: Int = 0
    var onOpenProfile: (String) -> Void = { _ in }
    var onOpenPostMarket: (ReelCardItem) -> Void = { _ in }
    var onTipCreator: (ReelCardItem) -> Void = { _ in }
    var onShareReel: (ReelCardItem) -> Void = { _ in }
    var onToast: ((String) -> Void)? = nil

    @Environment(\.kruzLayoutMode) private var layoutMode
    @State private var activeIndex = 0
    @State private var commentReelIndex: Int? = nil
    @State private var highlightedCommentId: String? = nil
    @State private var expandedReplies: Set<String> = []
    @State private var likedComments: Set<String> = []
    @State private var repostedNotes: [String: String] = [:]
    @State private var noteSheetReelId: String? = nil
    @State private var shareReelId: String? = nil
    @State private var noteDraft = ""
    @State private var commentDraft = ""
    @State private var replyToCommentId: String? = nil
    @State private var feedTab = 1
    @State private var followedReels: Set<String> = []
    @State private var followStage: [String: String] = [:]
    @State private var isPlaying = true
    @State private var isMuted = false
    @State private var videoProgress: Double = 0

    private let quickEmojis = ["😂", "❤️", "🔥", "😭", "💀", "👏", "😍"]

    private var filteredReels: [ReelCardItem] {
        switch feedTab {
        case 0: return reels.filter { followedReels.contains($0.id) || $0.badge == "Following" }
        case 2: return reels.filter { $0.isLivePk }
        default: return reels
        }
    }

    private func fmt(_ n: Int) -> String {
        if n >= 1000 {
            let v = Double(n) / 1000.0
            let s = String(format: "%.1f", v)
            return s.hasSuffix(".0") ? "\(Int(v))K" : "\(s)K"
        }
        return "\(n)"
    }

    var body: some View {
        let displayList = filteredReels.isEmpty ? reels : filteredReels
        ZStack {
            Color.black.ignoresSafeArea()

            if displayList.isEmpty {
                VStack(spacing: 10) {
                    Image(systemName: "play.rectangle.fill")
                        .font(.system(size: 36))
                        .foregroundColor(palette.brand)
                    Text("No Reels yet")
                        .font(.system(size: 17, weight: .bold))
                        .foregroundColor(.white)
                    Text("Short campus videos and Live PK battles will appear here.")
                        .font(.system(size: 13))
                        .foregroundColor(.white.opacity(0.68))
                }
            } else {
                TabView(selection: $activeIndex) {
                    ForEach(Array(displayList.enumerated()), id: \.element.id) { idx, reel in
                        if let boundIdx = reels.firstIndex(where: { $0.id == reel.id }) {
                            reelStage(reel: reel, boundIdx: boundIdx, isCurrent: idx == activeIndex)
                                .tag(idx)
                        }
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: .never))
            }

            // Top floating tabs
            VStack {
                HStack(spacing: 22) {
                    ForEach(["Following", "For You", "Live"].indices, id: \.self) { i in
                        Button { feedTab = i } label: {
                            VStack(spacing: 4) {
                                Text(["Following", "For You", "Live"][i])
                                    .font(.system(size: 15, weight: feedTab == i ? .bold : .semibold))
                                    .foregroundColor(feedTab == i ? .white : .white.opacity(0.68))
                                Rectangle().fill(feedTab == i ? .white : .clear).frame(width: 22, height: 2)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.top, 14)
                Spacer()
            }

            // Comments Bottom Sheet / iPad Side Sheet
            if let rIdx = commentReelIndex, reels.indices.contains(rIdx) {
                commentsOverlay(rIdx: rIdx)
            }
        }
        .onChange(of: focusCommentNonce) { _ in
            guard let targetId = initialReelId, !targetId.isEmpty else { return }
            if let idx = reels.firstIndex(where: { $0.id == targetId }) {
                activeIndex = idx
                if initialOpenComments || !(initialCommentId ?? "").isEmpty {
                    commentReelIndex = idx
                    if let cid = initialCommentId, !cid.isEmpty {
                        if let parent = reels[idx].comments.first(where: { $0.replies.contains(where: { $0.id == cid }) }) {
                            expandedReplies.insert(parent.id)
                        }
                        highlightedCommentId = cid
                        Task {
                            try? await Task.sleep(nanoseconds: 2_600_000_000)
                            await MainActor.run {
                                if highlightedCommentId == cid { highlightedCommentId = nil }
                            }
                        }
                    }
                }
            }
        }
        .confirmationDialog("Share reel", isPresented: Binding(
            get: { shareReelId != nil },
            set: { if !$0 { shareReelId = nil } }
        )) {
            if let sid = shareReelId, let reel = reels.first(where: { $0.id == sid }) {
                let isRep = repostedNotes[sid] != nil
                Button(isRep ? "Remove repost" : "Repost & add thought") {
                    if isRep {
                        repostedNotes.removeValue(forKey: sid)
                        Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: sid, kind: "repost", active: false) }
                    } else {
                        repostedNotes[sid] = ""
                        noteDraft = ""
                        noteSheetReelId = sid
                    }
                }
                Button("Share externally") { onShareReel(reel) }
                Button(reel.bookmarked ? "Remove bookmark" : "Save") {
                    if let idx = reels.firstIndex(where: { $0.id == sid }) {
                        reels[idx].bookmarked.toggle()
                        let bm = reels[idx].bookmarked
                        Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: sid, kind: "bookmark", active: bm) }
                    }
                }
                Button("Cancel", role: .cancel) {}
            }
        }
        .sheet(isPresented: Binding(
            get: { noteSheetReelId != nil },
            set: { if !$0 { noteSheetReelId = nil } }
        )) {
            if let nid = noteSheetReelId {
                VStack(alignment: .leading, spacing: 14) {
                    Text(repostedNotes[nid]?.isEmpty == false ? "Edit thought" : "Add a thought")
                        .font(.system(size: 17, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                    TextField("Say something about this reel...", text: $noteDraft)
                        .padding(12)
                        .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgCard))
                        .foregroundColor(palette.inkPrimary)
                    HStack {
                        Button("Remove repost", role: .destructive) {
                            repostedNotes.removeValue(forKey: nid)
                            noteSheetReelId = nil
                            Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: nid, kind: "repost", active: false) }
                        }
                        Spacer()
                        Button("Post note") {
                            let note = String(noteDraft.trimmingCharacters(in: .whitespaces).prefix(80))
                            repostedNotes[nid] = note
                            noteSheetReelId = nil
                            Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: nid, kind: "repost", active: true, note: note) }
                        }
                        .fontWeight(.bold)
                        .foregroundColor(.white)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 9)
                        .background(Capsule().fill(palette.brand))
                    }
                    Spacer()
                }
                .padding(20)
                .background(palette.sheetBg.ignoresSafeArea())
                .presentationDetents([.height(230)])
            }
        }
    }

    private func reelStage(reel: ReelCardItem, boundIdx: Int, isCurrent: Bool) -> some View {
        ZStack(alignment: .bottomLeading) {
            if reel.isLivePk {
                HStack(spacing: 2) {
                    KruzBannerImage(name: reel.posterImage, urlString: reel.posterUrl)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .clipped()
                    KruzBannerImage(name: reel.opponentPosterImage, urlString: reel.opponentPosterUrl)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .clipped()
                }
                .ignoresSafeArea()
            } else if !dataSaver, isCurrent, let vStr = reel.videoUrl, let vUrl = URL(string: vStr) {
                KruzVideoSurface(
                    url: vUrl,
                    isPlaying: $isPlaying,
                    isMuted: $isMuted,
                    progress: $videoProgress
                )
                .ignoresSafeArea()
                .onTapGesture { isPlaying.toggle() }
            } else if (reel.posterImage != nil || reel.posterUrl != nil) {
                KruzBannerImage(name: reel.posterImage, urlString: reel.posterUrl ?? reel.thumbnailUrl)
                    .ignoresSafeArea()
            } else {
                Color(hex: reel.backdropHex)
            }

            LinearGradient(
                colors: [.black.opacity(0.42), .clear, .black.opacity(0.78)],
                startPoint: .top, endPoint: .bottom
            )
            .ignoresSafeArea()
            .allowsHitTesting(false)

            if reel.isLivePk {
                VStack {
                    let total = max(1, reel.hostScore + reel.opponentScore)
                    let ratio = CGFloat(reel.hostScore) / CGFloat(total)
                    GeometryReader { geo in
                        HStack(spacing: 0) {
                            Rectangle().fill(palette.coral).frame(width: geo.size.width * ratio)
                            Rectangle().fill(palette.brand)
                        }
                    }
                    .frame(height: 6)
                    .clipShape(Capsule())
                    .padding(.horizontal, 16)
                    .padding(.top, 56)
                    HStack {
                        Text("\(reel.campus) · \(fmt(reel.hostScore))")
                            .font(.system(size: 11.5, weight: .bold)).foregroundColor(.white)
                        Spacer()
                        Text("\(reel.opponentCampus) · \(fmt(reel.opponentScore))")
                            .font(.system(size: 11.5, weight: .bold)).foregroundColor(.white)
                    }
                    .padding(.horizontal, 16)
                    Spacer()
                }
            }

            // Bottom info + Post Market chip
            VStack(alignment: .leading, spacing: 6) {
                if let myNote = repostedNotes[reel.id] {
                    Button {
                        noteDraft = myNote
                        noteSheetReelId = reel.id
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "arrow.2.squarepath")
                                .font(.system(size: 10, weight: .bold))
                                .foregroundColor(Color(hex: 0x0C0C0E))
                                .frame(width: 17, height: 17)
                                .background(Circle().fill(Color(hex: 0xF5B82E)))
                            Text(myNote.isEmpty ? "You reposted · Add thought" : myNote)
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(.white)
                                .lineLimit(2)
                        }
                        .padding(.horizontal, 9).padding(.vertical, 5)
                        .background(RoundedRectangle(cornerRadius: 18).fill(Color(hex: 0x121216).opacity(0.84)))
                    }
                    .buttonStyle(.plain)
                }

                HStack(spacing: 8) {
                    Button { onOpenProfile(reel.creatorHandle) } label: {
                        HStack(spacing: 4) {
                            Text("@\(reel.creatorHandle)")
                                .font(.system(size: 15, weight: .bold))
                                .foregroundColor(.white)
                            if reel.creatorVerified {
                                KruzVerifiedBadge(size: 13, isOrg: reel.creatorIsOrg, isGov: reel.creatorIsGov, palette: palette)
                            }
                        }
                    }
                    .buttonStyle(.plain)

                    Button { onOpenPostMarket(reel) } label: {
                        Text("KZ Market")
                            .font(.system(size: 11, weight: .heavy))
                            .foregroundColor(.white)
                            .padding(.horizontal, 9)
                            .padding(.vertical, 4)
                            .background(Capsule().fill(palette.brand))
                    }
                    .buttonStyle(.plain)
                }

                Text(reel.caption)
                    .font(.system(size: 13.5))
                    .foregroundColor(.white.opacity(0.94))
                HStack(spacing: 12) {
                    Label(reel.soundTitle, systemImage: "music.note")
                        .font(.system(size: 12))
                        .foregroundColor(.white.opacity(0.88))
                    Button { isMuted.toggle() } label: {
                        Image(systemName: isMuted ? "speaker.slash.fill" : "speaker.wave.2.fill")
                            .font(.system(size: 12))
                            .foregroundColor(.white.opacity(0.85))
                    }
                }
            }
            .padding(.leading, 16)
            .padding(.trailing, 78)
            .padding(.bottom, 26)

            // Right Action Rail
            VStack(spacing: 16) {
                Button {
                    if followedReels.contains(reel.id) {
                        followedReels.remove(reel.id)
                        followStage[reel.id] = "plus"
                    } else {
                        followedReels.insert(reel.id)
                        followStage[reel.id] = "confirming"
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.85) {
                            followStage[reel.id] = "gone"
                        }
                    }
                    Task { _ = await KruzBackendClient.shared.toggleFollow(handle: reel.creatorHandle) }
                } label: {
                    ZStack(alignment: .bottom) {
                        KruzAvatar(
                            initials: reel.creatorInitials.isEmpty ? String(reel.creatorHandle.prefix(2)).uppercased() : reel.creatorInitials,
                            colorHex: 0x3730A3,
                            imageName: reel.avatarImage,
                            avatarUrl: reel.creatorAvatarUrl,
                            size: 44,
                            isSquare: reel.creatorIsSquare
                        )
                        .overlay(Circle().stroke(Color.white, lineWidth: 1.5))
                        let st = followStage[reel.id] ?? "plus"
                        if st != "gone" {
                            let isConfirming = st == "confirming"
                            Image(systemName: isConfirming ? "checkmark" : "plus")
                                .font(.system(size: 9.5, weight: .bold))
                                .foregroundColor(isConfirming ? palette.brand : .white)
                                .frame(width: 19, height: 19)
                                .background(isConfirming ? Color.white : palette.brand)
                                .clipShape(Circle())
                                .overlay(Circle().stroke(Color.black, lineWidth: 1.5))
                                .offset(y: 7)
                        }
                    }
                }
                .buttonStyle(.plain)
                .padding(.bottom, 6)

                Button {
                    reels[boundIdx].liked.toggle()
                    reels[boundIdx].likes = max(0, reels[boundIdx].likes + (reels[boundIdx].liked ? 1 : -1))
                    let liked = reels[boundIdx].liked
                    Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: reel.id, kind: "like", active: liked) }
                } label: {
                    VStack(spacing: 3) {
                        Image(systemName: "heart.fill")
                            .font(.system(size: 28))
                            .foregroundColor(reel.liked ? palette.coral : .white)
                        Text(fmt(reel.likes)).font(.system(size: 11.5, weight: .semibold)).foregroundColor(.white)
                    }
                }

                Button { commentReelIndex = boundIdx } label: {
                    VStack(spacing: 3) {
                        Image(systemName: "ellipsis.bubble.fill")
                            .font(.system(size: 26))
                            .foregroundColor(.white)
                        Text(fmt(max(reel.commentCount, reel.comments.count)))
                            .font(.system(size: 11.5, weight: .semibold)).foregroundColor(.white)
                    }
                }

                Button { onTipCreator(reel) } label: {
                    VStack(spacing: 3) {
                        Image(systemName: "gift.fill").font(.system(size: 25)).foregroundColor(.white)
                        Text("Tip").font(.system(size: 11.5, weight: .semibold)).foregroundColor(.white)
                    }
                }

                Button { shareReelId = reel.id } label: {
                    VStack(spacing: 3) {
                        Image(systemName: "arrowshape.turn.up.right.fill")
                            .font(.system(size: 24))
                            .foregroundColor(repostedNotes[reel.id] != nil ? Color(hex: 0xF5B82E) : .white)
                        Text(fmt(reel.shares + (repostedNotes[reel.id] != nil ? 1 : 0)))
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundColor(.white)
                    }
                }
                .buttonStyle(.plain)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
            .padding(.trailing, 14)
            .padding(.bottom, 26)

            // Live Scrub / Progress bar track
            VStack {
                Spacer()
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Rectangle().fill(Color.white.opacity(0.25))
                        Rectangle().fill(Color.white).frame(width: geo.size.width * CGFloat(isCurrent ? max(0.04, videoProgress) : 0.04))
                    }
                }
                .frame(height: 2.5)
            }
        }
    }

    private func commentsOverlay(rIdx: Int) -> some View {
        GeometryReader { geo in
            ZStack(alignment: layoutMode == .expanded ? .trailing : .bottom) {
                Color.black.opacity(0.38)
                    .onTapGesture { commentReelIndex = nil }

                VStack(spacing: 0) {
                    ZStack {
                        Text("\(max(reels[rIdx].commentCount, reels[rIdx].comments.count)) comments")
                            .font(.system(size: 13.5, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                        HStack {
                            Spacer()
                            Button { commentReelIndex = nil; replyToCommentId = nil } label: {
                                Image(systemName: "xmark")
                                    .font(.system(size: 15, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                                    .frame(width: 32, height: 32)
                            }
                        }
                    }
                    .padding(.horizontal, 10)
                    .frame(height: 44)
                    .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }

                    ScrollViewReader { proxy in
                        ScrollView {
                            LazyVStack(alignment: .leading, spacing: 14) {
                                ForEach(reels[rIdx].comments) { c in
                                    commentRow(c, rIdx: rIdx, isReply: false)
                                        .id(c.id)
                                    if expandedReplies.contains(c.id) {
                                        ForEach(c.replies) { r in
                                            commentRow(r, rIdx: rIdx, isReply: true)
                                                .padding(.leading, 44)
                                                .id(r.id)
                                        }
                                    }
                                }
                            }
                            .padding(14)
                        }
                        .onAppear {
                            if let cid = highlightedCommentId, !cid.isEmpty {
                                DispatchQueue.main.asyncAfter(deadline: .now() + 0.16) {
                                    withAnimation(.easeInOut(duration: 0.25)) {
                                        proxy.scrollTo(cid, anchor: .center)
                                    }
                                }
                            }
                        }
                        .onChange(of: highlightedCommentId) { nextId in
                            if let cid = nextId, !cid.isEmpty {
                                withAnimation(.easeInOut(duration: 0.25)) {
                                    proxy.scrollTo(cid, anchor: .center)
                                }
                            }
                        }
                    }

                    VStack(spacing: 8) {
                        HStack {
                            ForEach(quickEmojis, id: \.self) { em in
                                Button { commentDraft.append(em) } label: {
                                    Text(em).font(.system(size: 20))
                                }
                                .frame(maxWidth: .infinity)
                            }
                        }
                        HStack(spacing: 8) {
                            KruzAvatar(initials: "K", colorHex: 0x2E323B, size: 30)
                            HStack {
                                TextField(replyToCommentId == nil ? "Add comment..." : "Reply to comment...", text: $commentDraft)
                                    .font(.system(size: 13.5))
                                Button {
                                    let trimmed = commentDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                                    guard !trimmed.isEmpty else { return }
                                    let newC = ReelCommentItem(
                                        id: UUID().uuidString,
                                        user: "you",
                                        initials: "K",
                                        accentHex: 0x2E323B,
                                        text: trimmed,
                                        timeAgo: "now",
                                        likes: 0
                                    )
                                    if let pid = replyToCommentId, let ci = reels[rIdx].comments.firstIndex(where: { $0.id == pid }) {
                                        reels[rIdx].comments[ci].replies.append(newC)
                                        expandedReplies.insert(pid)
                                    } else {
                                        reels[rIdx].comments.append(newC)
                                    }
                                    reels[rIdx].commentCount += 1
                                    let parent = replyToCommentId
                                    let postId = reels[rIdx].id
                                    commentDraft = ""
                                    replyToCommentId = nil
                                    Task { _ = await KruzBackendClient.shared.insertComment(postId: postId, body: trimmed, parentId: parent) }
                                } label: {
                                    let isEmpty = commentDraft.trimmingCharacters(in: .whitespaces).isEmpty
                                    Image(systemName: "arrow.up")
                                        .font(.system(size: 14, weight: .bold))
                                        .foregroundColor(isEmpty ? palette.inkMuted : .white)
                                        .frame(width: 30, height: 30)
                                        .background(isEmpty ? palette.borderStrong : palette.coral)
                                        .clipShape(Circle())
                                }
                            }
                            .padding(.leading, 14)
                            .padding(.trailing, 4)
                            .frame(height: 38)
                            .background(palette.bgSubtle)
                            .clipShape(Capsule())
                        }
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .overlay(alignment: .top) { Rectangle().fill(palette.borderHairline).frame(height: 1) }
                }
                .frame(
                    width: layoutMode == .expanded ? 360 : nil,
                    height: layoutMode == .expanded ? geo.size.height : geo.size.height * 0.68
                )
                .background(palette.sheetBg)
                .clipShape(RoundedRectangle(cornerRadius: 16))
            }
        }
    }

    private func commentRow(_ c: ReelCommentItem, rIdx: Int, isReply: Bool) -> some View {
        let isLiked = likedComments.contains(c.id) || c.liked
        return HStack(alignment: .top, spacing: 10) {
            KruzAvatar(initials: c.initials, colorHex: c.accentHex, imageName: c.avatarImage, avatarUrl: c.avatarUrl, size: isReply ? 26 : 34)

            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 4) {
                    Text(c.user).font(.system(size: 12.5, weight: .semibold)).foregroundColor(palette.inkSecondary)
                    if c.verified {
                        KruzVerifiedBadge(size: 11.5, isOrg: c.isOrg, isGov: c.isGov, palette: palette)
                    }
                    if let org = c.affiliatedOrg, !org.isEmpty {
                        KruzAffiliateBadge(orgName: org, avatarUrl: c.affiliatedOrgAvatarUrl, size: 12, palette: palette)
                    }
                    if c.isCreator {
                        Text("· Creator").font(.system(size: 11, weight: .semibold)).foregroundColor(palette.coral)
                    }
                }
                Text(c.text).font(.system(size: 14)).foregroundColor(palette.inkPrimary)
                HStack(spacing: 12) {
                    Text(c.timeAgo).foregroundColor(palette.inkMuted)
                    Button("Reply") { replyToCommentId = c.id }
                        .fontWeight(.semibold)
                        .foregroundColor(palette.inkSecondary)
                    if c.likedByCreator {
                        Text("Liked by creator").fontWeight(.semibold).foregroundColor(palette.coral)
                    }
                }
                .font(.system(size: 12))

                if !isReply && !c.replies.isEmpty {
                    Button {
                        if expandedReplies.contains(c.id) { expandedReplies.remove(c.id) } else { expandedReplies.insert(c.id) }
                    } label: {
                        HStack(spacing: 6) {
                            Rectangle().fill(palette.borderStrong).frame(width: 18, height: 1)
                            Text(expandedReplies.contains(c.id) ? "Hide replies" : "View \(c.replies.count) replies")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(palette.inkSecondary)
                        }
                        .padding(.top, 4)
                    }
                    .buttonStyle(.plain)
                }
            }
            Spacer()
            Button {
                if likedComments.contains(c.id) { likedComments.remove(c.id) } else { likedComments.insert(c.id) }
                Task { _ = await KruzBackendClient.shared.toggleCommentEngagement(commentId: c.id, kind: "like") }
            } label: {
                VStack(spacing: 2) {
                    Image(systemName: isLiked ? "heart.fill" : "heart")
                        .font(.system(size: isReply ? 14 : 16))
                        .foregroundColor(isLiked ? palette.coral : palette.inkMuted)
                    Text(fmt(c.likes + (likedComments.contains(c.id) ? 1 : 0)))
                        .font(.system(size: 11.5))
                        .foregroundColor(isLiked ? palette.coral : palette.inkMuted)
                }
            }
            .buttonStyle(.plain)
        }
        .padding(highlightedCommentId == c.id ? 8 : 0)
        .background(
            RoundedRectangle(cornerRadius: 12)
                .fill(highlightedCommentId == c.id ? palette.brand.opacity(0.14) : Color.clear)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 12)
                .stroke(highlightedCommentId == c.id ? palette.brand.opacity(0.65) : Color.clear, lineWidth: 1)
        )
    }
}
