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
        if isPlaying && !isMuted {
            try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback, options: [])
            try? AVAudioSession.sharedInstance().setActive(true)
        }
        view.playerLayer?.player = player
        view.playerLayer?.videoGravity = .resizeAspectFill
        context.coordinator.currentURL = url
        context.coordinator.wasPlaying = isPlaying
        context.coordinator.player = player
        context.coordinator.observe(player: player, item: item)
        if isPlaying { player.play() }
        return view
    }

    func updateUIView(_ uiView: KruzPlayerView, context: Context) {
        context.coordinator.parent = self
        guard let player = context.coordinator.player else { return }

        if context.coordinator.currentURL != url {
            context.coordinator.currentURL = url
            let nextItem = AVPlayerItem(url: url)
            nextItem.preferredForwardBufferDuration = KruzMemoryManager.shared.config.videoForwardBufferSeconds
            context.coordinator.replaceItemObservers(for: nextItem)
            player.replaceCurrentItem(with: nextItem)
            progress = 0
        }

        player.isMuted = isMuted
        let becameActive = isPlaying && !context.coordinator.wasPlaying
        context.coordinator.wasPlaying = isPlaying

        if isPlaying {
            if !isMuted {
                try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback, options: [])
                try? AVAudioSession.sharedInstance().setActive(true)
            }
            if becameActive {
                if let dur = player.currentItem?.duration.seconds, dur.isFinite, dur > 0,
                   player.currentTime().seconds >= dur - 0.3 {
                    player.seek(to: .zero)
                }
            }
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
        var currentURL: URL?
        var wasPlaying: Bool = false
        private var timeObserver: Any?
        private var endObserver: NSObjectProtocol?
        private var failObserver: NSObjectProtocol?
        private var bgPauseObserver: NSObjectProtocol?
        private var statusObservation: NSKeyValueObservation?
        private var retriedAfterFail: Bool = false

        init(parent: KruzVideoSurface) {
            self.parent = parent
        }

        func observe(player: AVPlayer, item: AVPlayerItem?) {
            let interval = CMTime(seconds: 0.25, preferredTimescale: 600)
            timeObserver = player.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self, weak player] time in
                guard let self, let item = player?.currentItem else { return }
                let dur = item.duration.seconds
                if dur.isFinite && dur > 0 {
                    self.parent.progress = min(1, max(0, time.seconds / dur))
                }
            }
            replaceItemObservers(for: item)
            bgPauseObserver = NotificationCenter.default.addObserver(
                forName: .kruzPauseBackgroundMedia,
                object: nil,
                queue: .main
            ) { [weak player] _ in
                player?.pause()
            }
        }

        func replaceItemObservers(for item: AVPlayerItem?) {
            if let endObs = endObserver {
                NotificationCenter.default.removeObserver(endObs)
                endObserver = nil
            }
            if let failObs = failObserver {
                NotificationCenter.default.removeObserver(failObs)
                failObserver = nil
            }
            statusObservation?.invalidate()
            statusObservation = nil
            retriedAfterFail = false
            guard let item else { return }

            endObserver = NotificationCenter.default.addObserver(
                forName: .AVPlayerItemDidPlayToEndTime,
                object: item,
                queue: .main
            ) { [weak self] _ in
                guard let self, let player = self.player else { return }
                player.seek(to: .zero)
                if self.parent.isPlaying { player.play() }
            }
            failObserver = NotificationCenter.default.addObserver(
                forName: .AVPlayerItemFailedToPlayToEndTime,
                object: item,
                queue: .main
            ) { [weak self] _ in
                self?.retryOnceIfNeeded()
            }
            statusObservation = item.observe(\.status, options: [.new]) { [weak self] observed, _ in
                if observed.status == .failed {
                    DispatchQueue.main.async { self?.retryOnceIfNeeded() }
                }
            }
        }

        private func retryOnceIfNeeded() {
            guard !retriedAfterFail, let url = currentURL, let player else { return }
            retriedAfterFail = true
            let retryItem = AVPlayerItem(url: url)
            retryItem.preferredForwardBufferDuration = KruzMemoryManager.shared.config.videoForwardBufferSeconds
            player.replaceCurrentItem(with: retryItem)
            if parent.isPlaying { player.play() }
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
            if let failObs = failObserver {
                NotificationCenter.default.removeObserver(failObs)
                failObserver = nil
            }
            if let bgObs = bgPauseObserver {
                NotificationCenter.default.removeObserver(bgObs)
                bgPauseObserver = nil
            }
            statusObservation?.invalidate()
            statusObservation = nil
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
    @Binding var repostedNotes: [String: String]
    let dataSaver: Bool
    var initialReelId: String? = nil
    var initialOpenComments: Bool = false
    var initialCommentId: String? = nil
    var focusCommentNonce: Int = 0
    var userAvatarUrl: String? = nil
    var userHandle: String = ""
    var isSelfSquare: Bool = false
    var rankingSignals: KruzRankingSignals = KruzRankingSignals()
    var rankingEpoch: Int = 0
    var onOpenProfile: (String) -> Void = { _ in }
    var onSetReelRepost: ((String, Bool, String?) -> Void)? = nil
    var onOpenPostMarket: (ReelCardItem) -> Void = { _ in }
    var onOpenPostAnalytics: ((String) -> Void)? = nil
    var onTipCreator: (ReelCardItem) -> Void = { _ in }
    var onShareReel: (ReelCardItem) -> Void = { _ in }
    var onToast: ((String) -> Void)? = nil

    @Environment(\.kruzLayoutMode) private var layoutMode
    @State private var activeIndex = 0
    @State private var scrolledReelId: String? = nil
    @State private var lastTrackedReelId: String? = nil
    @State private var commentReelIndex: Int? = nil
    @State private var highlightedCommentId: String? = nil
    @State private var expandedReplies: Set<String> = []
    @State private var likedComments: Set<String> = []
    @State private var noteSheetReelId: String? = nil
    @State private var shareReelId: String? = nil
    @State private var noteDraft = ""
    @State private var commentDraft = ""
    @State private var commentAnon = false
    @State private var replyToCommentId: String? = nil
    @State private var replyToHandle: String? = nil
    @State private var tempToRealCommentIds: [String: String] = [:]
    @State private var feedTab = 1
    @State private var followedReels: Set<String> = []
    @State private var followStage: [String: String] = [:]
    @State private var isPlaying = true
    @State private var isMuted = false
    @State private var videoProgress: Double = 0

    private let quickEmojis = ["😂", "❤️", "🔥", "😭", "💀", "👏", "😍"]

    private var filteredReels: [ReelCardItem] {
        switch feedTab {
        case 0: return reels.filter { followedReels.contains($0.id) || rankingSignals.followingHandles.contains($0.creatorHandle.lowercased()) || $0.badge == "Following" }
        case 2: return reels.filter { $0.isLivePk }
        default:
            let scored = reels.map { r -> (ReelCardItem, Double) in
                let aKey = r.creatorHandle.lowercased()
                let topics = inferPostTopics(topic: nil, community: nil, body: "\(r.caption) \(r.soundTitle)")
                let (overlap, tw) = computeTopicAffinityInputs(signals: rankingSignals, topics: topics)
                let aSig = rankingSignals.authorSignals[aKey]
                let aff = KruzRustEngine.computeAffinityV16(
                    isFollowing: followedReels.contains(r.id) || rankingSignals.followingHandles.contains(aKey),
                    campusMatch: !rankingSignals.campus.isEmpty && r.campus.caseInsensitiveCompare(rankingSignals.campus) == .orderedSame,
                    interestOverlap: overlap,
                    authorDwellSecs: Double(aSig?.dwellMs ?? 0) / 1000.0,
                    authorSkips: Double(aSig?.skips ?? 0),
                    authorEngagements: Double(aSig?.engagements ?? 0),
                    topicWeight: tw
                )
                let avgWatchSecs = r.avgDwellMs > 0 ? Double(r.avgDwellMs) / 1000.0 : 6.0
                let s = KruzRustEngine.rankReelV16(
                    ReelRankInputV16(
                        watchRatio: min(3.0, avgWatchSecs / 15.0),
                        rewatches: Double(r.rewatches),
                        avgWatchSecs: avgWatchSecs,
                        likes: Double(r.likes),
                        comments: Double(max(r.commentCount, r.comments.count)),
                        shares: Double(r.shares),
                        saves: r.bookmarked ? 1.0 : 0.0,
                        skips: Double(r.skips),
                        affinity: aff,
                        ageHours: parseRelativeAgeHours(r.timeAgo)
                    )
                )
                return (r, s)
            }
            return scored.sorted { $0.1 > $1.1 }.map { $0.0 }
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
                GeometryReader { stageGeo in
                    ScrollView(.vertical) {
                        LazyVStack(spacing: 0) {
                            ForEach(Array(displayList.enumerated()), id: \.element.id) { idx, reel in
                                if let boundIdx = reels.firstIndex(where: { $0.id == reel.id }) {
                                    Group {
                                        if layoutMode.isTabletOrWide {
                                            let stageH = max(360, min(stageGeo.size.height - 24, 820))
                                            let stageW = min(440, stageH * 9.0 / 16.0)
                                            ZStack {
                                                Color.black
                                                reelStage(reel: reel, boundIdx: boundIdx, isCurrent: idx == activeIndex)
                                                    .frame(width: stageW, height: stageH)
                                                    .clipShape(RoundedRectangle(cornerRadius: 18))
                                                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(Color.white.opacity(0.12), lineWidth: 1))
                                            }
                                        } else {
                                            reelStage(reel: reel, boundIdx: boundIdx, isCurrent: idx == activeIndex)
                                        }
                                    }
                                    .frame(width: stageGeo.size.width, height: stageGeo.size.height)
                                    .id(reel.id)
                                }
                            }
                        }
                        .scrollTargetLayout()
                    }
                    .scrollTargetBehavior(.paging)
                    .scrollIndicators(.hidden)
                    .scrollPosition(id: $scrolledReelId)
                    .ignoresSafeArea()
                    .onAppear {
                        if scrolledReelId == nil, let first = displayList.first {
                            scrolledReelId = first.id
                            activeIndex = 0
                            lastTrackedReelId = first.id
                            KruzFeedTelemetry.shared.onReelEnter(
                                reelId: first.id,
                                durationMs: 15_000,
                                authorHandle: first.creatorHandle,
                                topics: inferPostTopics(topic: nil, community: nil, body: "\(first.caption) \(first.soundTitle)")
                            )
                        }
                    }
                    .onChange(of: scrolledReelId) { nextId in
                        guard let rid = nextId,
                              let newIdx = displayList.firstIndex(where: { $0.id == rid }) else { return }
                        if activeIndex != newIdx {
                            activeIndex = newIdx
                            videoProgress = 0
                            isPlaying = true
                        }
                    }
                }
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
        .onChange(of: activeIndex) { newIdx in
            let list = filteredReels.isEmpty ? reels : filteredReels
            if let prevId = lastTrackedReelId, !list.indices.contains(newIdx) || list[newIdx].id != prevId {
                KruzFeedTelemetry.shared.onReelExit(reelId: prevId)
            }
            if list.indices.contains(newIdx) {
                let r = list[newIdx]
                lastTrackedReelId = r.id
                if scrolledReelId != r.id { scrolledReelId = r.id }
                KruzFeedTelemetry.shared.onReelEnter(
                    reelId: r.id,
                    durationMs: 15_000,
                    authorHandle: r.creatorHandle,
                    topics: inferPostTopics(topic: nil, community: nil, body: "\(r.caption) \(r.soundTitle)")
                )
            }
        }
        .onChange(of: videoProgress) { prog in
            let list = filteredReels.isEmpty ? reels : filteredReels
            if list.indices.contains(activeIndex) {
                KruzFeedTelemetry.shared.onReelProgress(reelId: list[activeIndex].id, currentMs: prog * 15_000, durationMs: 15_000)
            }
        }
        .onDisappear {
            let list = filteredReels.isEmpty ? reels : filteredReels
            if list.indices.contains(activeIndex) {
                KruzFeedTelemetry.shared.onReelExit(reelId: list[activeIndex].id)
            }
        }
        .onChange(of: focusCommentNonce) { _ in
            guard let targetId = initialReelId, !targetId.isEmpty else { return }
            let list = filteredReels.isEmpty ? reels : filteredReels
            if let dispIdx = list.firstIndex(where: { $0.id == targetId }) {
                activeIndex = dispIdx
                scrolledReelId = targetId
            }
            if let idx = reels.firstIndex(where: { $0.id == targetId }) {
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
                        if let onSetReelRepost {
                            onSetReelRepost(sid, false, nil)
                        } else {
                            repostedNotes.removeValue(forKey: sid)
                            Task { _ = await KruzBackendClient.shared.setPostRepost(postId: sid, active: false) }
                        }
                        onToast?("Removed repost")
                    } else {
                        if let onSetReelRepost {
                            onSetReelRepost(sid, true, nil)
                        } else {
                            repostedNotes[sid] = ""
                            Task { _ = await KruzBackendClient.shared.setPostRepost(postId: sid, active: true) }
                        }
                        noteDraft = ""
                        noteSheetReelId = sid
                    }
                }
                if let dlUrl = reel.videoUrl ?? reel.posterUrl ?? reel.thumbnailUrl, !dlUrl.isEmpty {
                    let isVid = reel.videoUrl != nil && !reel.videoUrl!.isEmpty
                    Button(isVid ? "Save video" : "Save photo") {
                        onToast?(isVid ? "Saving video..." : "Saving photo...")
                        Task {
                            let res = await KruzMediaDownloader.saveMediaToPhotos(urlString: dlUrl, isVideo: isVid)
                            await MainActor.run { onToast?(res.message) }
                        }
                    }
                }
                Button("Share externally") { onShareReel(reel) }
                Button(reel.bookmarked ? "Remove bookmark" : "Bookmark") {
                    if let idx = reels.firstIndex(where: { $0.id == sid }) {
                        reels[idx].bookmarked.toggle()
                        let bm = reels[idx].bookmarked
                        Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: sid, kind: "bookmark", active: bm) }
                        onToast?(bm ? "Added to Bookmarks" : "Removed from Bookmarks")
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
                            if let onSetReelRepost {
                                onSetReelRepost(nid, false, nil)
                            } else {
                                repostedNotes.removeValue(forKey: nid)
                                Task { _ = await KruzBackendClient.shared.setPostRepost(postId: nid, active: false) }
                            }
                            noteSheetReelId = nil
                            onToast?("Removed repost")
                        }
                        Spacer()
                        Button("Post note") {
                            let note = String(noteDraft.trimmingCharacters(in: .whitespaces).prefix(80))
                            if let onSetReelRepost {
                                onSetReelRepost(nid, true, note)
                            } else {
                                repostedNotes[nid] = note
                                Task { _ = await KruzBackendClient.shared.setPostRepost(postId: nid, active: true, note: note) }
                            }
                            noteSheetReelId = nil
                            onToast?(note.isEmpty ? "Reposted to followers" : "Repost note saved")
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
                .presentationDetents([.height(260), .medium])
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
                } else if let fAuthor = reel.friendRepostAuthor, !fAuthor.isEmpty {
                    let fNote = (reel.friendRepostNote ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                    HStack(spacing: 6) {
                        Image(systemName: "arrow.2.squarepath")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundColor(Color(hex: 0x0C0C0E))
                            .frame(width: 17, height: 17)
                            .background(Circle().fill(Color(hex: 0xF5B82E)))
                        Text(fNote.isEmpty ? "\(fAuthor) reposted" : "\(fAuthor): \(fNote)")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(.white)
                            .lineLimit(2)
                    }
                    .padding(.horizontal, 9).padding(.vertical, 5)
                    .background(RoundedRectangle(cornerRadius: 18).fill(Color(hex: 0x121216).opacity(0.84)))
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

                if !reel.caption.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    Text(reel.caption)
                        .font(.system(size: 13.5))
                        .foregroundColor(.white.opacity(0.94))
                }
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
                        .overlay(
                            Group {
                                if reel.creatorIsSquare {
                                    RoundedRectangle(cornerRadius: 11).stroke(Color.white, lineWidth: 1.5)
                                } else {
                                    Circle().stroke(Color.white, lineWidth: 1.5)
                                }
                            }
                        )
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

                Button {
                    let isRep = repostedNotes[reel.id] != nil
                    if let onSetReelRepost {
                        onSetReelRepost(reel.id, !isRep, nil)
                    } else {
                        if isRep {
                            repostedNotes.removeValue(forKey: reel.id)
                        } else {
                            repostedNotes[reel.id] = ""
                        }
                        Task { _ = await KruzBackendClient.shared.setPostRepost(postId: reel.id, active: !isRep) }
                    }
                    onToast?(isRep ? "Removed repost" : "Reposted · Tap pill to add a thought")
                } label: {
                    let isRep = repostedNotes[reel.id] != nil
                    VStack(spacing: 3) {
                        Image(systemName: "arrow.2.squarepath")
                            .font(.system(size: 24, weight: .bold))
                            .foregroundColor(isRep ? Color(hex: 0xF5B82E) : .white)
                        Text(reel.shares > 0 ? fmt(reel.shares) : "Repost")
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundColor(isRep ? Color(hex: 0xF5B82E) : .white)
                    }
                }
                .buttonStyle(.plain)

                Button { shareReelId = reel.id } label: {
                    VStack(spacing: 3) {
                        Image(systemName: "arrowshape.turn.up.right.fill")
                            .font(.system(size: 24))
                            .foregroundColor(.white)
                        Text("Share")
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundColor(.white)
                    }
                }
                .buttonStyle(.plain)

                if reel.views > 0 {
                    let isSelfReel = !userHandle.isEmpty && reel.creatorHandle.caseInsensitiveCompare(userHandle) == .orderedSame
                    if isSelfReel, let cb = onOpenPostAnalytics {
                        Button { cb(reel.id) } label: {
                            VStack(spacing: 3) {
                                KruzViewsBarsIcon(size: 17, color: .white.opacity(0.92))
                                Text(KruzFormat.compactCount(reel.views))
                                    .font(.system(size: 11, weight: .semibold))
                                    .monospacedDigit()
                                    .foregroundColor(.white.opacity(0.92))
                            }
                        }
                        .buttonStyle(.plain)
                    } else {
                        VStack(spacing: 3) {
                            KruzViewsBarsIcon(size: 17, color: .white.opacity(0.92))
                            Text(KruzFormat.compactCount(reel.views))
                                .font(.system(size: 11, weight: .semibold))
                                .monospacedDigit()
                                .foregroundColor(.white.opacity(0.92))
                        }
                    }
                }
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
                            Button { commentReelIndex = nil; replyToCommentId = nil; replyToHandle = nil } label: {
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
                                    commentRow(c, parentTopId: nil, rIdx: rIdx, isReply: false)
                                        .id(c.id)
                                    if expandedReplies.contains(c.id) {
                                        ForEach(c.replies) { r in
                                            commentRow(r, parentTopId: c.id, rIdx: rIdx, isReply: true)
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
                        if let handle = replyToHandle, replyToCommentId != nil {
                            HStack {
                                Text("Replying to @\(handle)")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundColor(palette.inkSecondary)
                                Spacer()
                                Button {
                                    replyToCommentId = nil
                                    replyToHandle = nil
                                } label: {
                                    Image(systemName: "xmark")
                                        .font(.system(size: 11, weight: .bold))
                                        .foregroundColor(palette.inkMuted)
                                }
                            }
                            .padding(.horizontal, 2)
                        }
                        HStack {
                            ForEach(quickEmojis, id: \.self) { em in
                                Button { commentDraft.append(em) } label: {
                                    Text(em).font(.system(size: 20))
                                }
                                .frame(maxWidth: .infinity)
                            }
                        }
                        if commentAnon {
                            HStack(spacing: 6) {
                                Label("Commenting anonymously", systemImage: "eye.slash.fill")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundColor(palette.brand)
                                Spacer()
                                Button("Turn off") { commentAnon = false }
                                    .font(.system(size: 12))
                                    .foregroundColor(palette.inkMuted)
                            }
                            .padding(.horizontal, 4)
                        }
                        HStack(spacing: 8) {
                            Button { commentAnon.toggle() } label: {
                                Image(systemName: commentAnon ? "eye.slash.fill" : "eye.slash")
                                    .font(.system(size: 14))
                                    .foregroundColor(commentAnon ? palette.brand : palette.inkSecondary)
                                    .frame(width: 30, height: 30)
                                    .background(commentAnon ? palette.brand.opacity(0.16) : palette.bgCard)
                                    .overlay(Circle().stroke(commentAnon ? palette.brand.opacity(0.45) : .clear, lineWidth: 1))
                                    .clipShape(Circle())
                            }
                            HStack {
                                TextField(commentAnon ? "Add anonymous comment..." : (replyToCommentId == nil ? "Add comment..." : "Reply to comment..."), text: $commentDraft)
                                    .font(.system(size: 13.5))
                                Button {
                                    let trimmed = commentDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                                    guard !trimmed.isEmpty else { return }
                                    let useAnon = commentAnon
                                    let tempId = UUID().uuidString
                                    let newC = ReelCommentItem(
                                        id: tempId,
                                        authorId: KruzBackendClient.shared.currentUserId ?? "",
                                        user: useAnon ? "Anonymous" : (userHandle.isEmpty ? "you" : userHandle),
                                        initials: useAnon ? "?" : String((userHandle.isEmpty ? "K" : userHandle).prefix(2)).uppercased(),
                                        avatarUrl: useAnon ? nil : userAvatarUrl,
                                        isSquareAvatar: !useAnon && isSelfSquare,
                                        accentHex: useAnon ? 0x2C2C32 : 0x2E323B,
                                        text: trimmed,
                                        timeAgo: "now",
                                        likes: 0,
                                        anonymousMask: useAnon
                                    )
                                    var normalizedParent: String? = replyToCommentId
                                    if let pid = replyToCommentId,
                                       let ci = reels[rIdx].comments.firstIndex(where: { $0.id == pid || $0.replies.contains(where: { $0.id == pid }) }) {
                                        normalizedParent = reels[rIdx].comments[ci].id
                                        reels[rIdx].comments[ci].replies.append(newC)
                                        expandedReplies.insert(reels[rIdx].comments[ci].id)
                                    } else {
                                        reels[rIdx].comments.append(newC)
                                    }
                                    reels[rIdx].commentCount += 1
                                    let resolvedParent = normalizedParent.map { tempToRealCommentIds[$0] ?? $0 }
                                    let postId = reels[rIdx].id
                                    commentDraft = ""
                                    replyToCommentId = nil
                                    replyToHandle = nil
                                    Task {
                                        if let row = await KruzBackendClient.shared.insertComment(postId: postId, body: trimmed, parentId: resolvedParent, anonymousMask: useAnon),
                                           let realId = row["id"] as? String, !realId.isEmpty {
                                            await MainActor.run {
                                                tempToRealCommentIds[tempId] = realId
                                                for ci in reels[rIdx].comments.indices {
                                                    if reels[rIdx].comments[ci].id == tempId {
                                                        reels[rIdx].comments[ci].id = realId
                                                    }
                                                    for ri in reels[rIdx].comments[ci].replies.indices {
                                                        if reels[rIdx].comments[ci].replies[ri].id == tempId {
                                                            reels[rIdx].comments[ci].replies[ri].id = realId
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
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
                .frame(maxWidth: layoutMode == .expanded ? 360 : (layoutMode == .medium ? 520 : .infinity))
                .frame(height: layoutMode == .expanded ? geo.size.height : geo.size.height * 0.68)
                .background(palette.sheetBg)
                .clipShape(RoundedRectangle(cornerRadius: 16))
            }
        }
    }

    private func commentRow(_ c: ReelCommentItem, parentTopId: String?, rIdx: Int, isReply: Bool) -> some View {
        let isLiked = likedComments.contains(c.id) || c.liked
        let isAnonC = c.anonymousMask
        let isSelfComment = !c.authorId.isEmpty && c.authorId == KruzBackendClient.shared.currentUserId
        return HStack(alignment: .top, spacing: 10) {
            if isAnonC {
                Image(systemName: "eye.slash.fill")
                    .font(.system(size: isReply ? 12 : 14))
                    .foregroundColor(Color(hex: 0xA1A1AA))
                    .frame(width: isReply ? 26 : 34, height: isReply ? 26 : 34)
                    .background(Color(hex: 0x2C2C32))
                    .clipShape(Circle())
            } else {
                KruzAvatar(initials: c.initials, colorHex: c.accentHex, imageName: c.avatarImage, avatarUrl: c.avatarUrl, size: isReply ? 26 : 34, isSquare: c.isSquareAvatar)
            }

            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 4) {
                    Text(isAnonC ? "Anonymous" : c.user).font(.system(size: 12.5, weight: .semibold)).foregroundColor(palette.inkSecondary)
                    if !isAnonC && c.verified {
                        KruzVerifiedBadge(size: 11.5, isOrg: c.isOrg, isGov: c.isGov, palette: palette)
                    }
                    if !isAnonC, let org = c.affiliatedOrg, !org.isEmpty {
                        KruzAffiliateBadge(orgName: org, avatarUrl: c.affiliatedOrgAvatarUrl, size: 12, palette: palette)
                    }
                    if !isAnonC && c.isCreator {
                        Text("· Creator").font(.system(size: 11, weight: .semibold)).foregroundColor(palette.coral)
                    }
                }
                if !c.text.isEmpty {
                    KruzRichEmojiText(text: c.text, fontSize: 14, color: palette.inkPrimary)
                }
                if let mUrl = c.mediaUrl, !mUrl.isEmpty {
                    #if canImport(UIKit)
                    KruzAnimatedGifView(urlString: mUrl, contentMode: .scaleAspectFill)
                        .frame(maxWidth: 210, maxHeight: 160)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                    #else
                    AsyncImage(url: URL(string: mUrl)) { $0.resizable().scaledToFill() } placeholder: { Color.white.opacity(0.06) }
                        .frame(maxWidth: 210, maxHeight: 160)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                    #endif
                }
                HStack(spacing: 12) {
                    Text(c.timeAgo).foregroundColor(palette.inkMuted)
                    Button("Reply") {
                        replyToCommentId = parentTopId ?? c.id
                        replyToHandle = c.user
                    }
                        .fontWeight(.semibold)
                        .foregroundColor(palette.inkSecondary)
                    if isSelfComment {
                        Button("Delete") {
                            let prevComments = reels[rIdx].comments
                            let prevCount = reels[rIdx].commentCount
                            let targetId = c.id
                            let targetText = c.text
                            let postId = reels[rIdx].id
                            var removed = 0
                            reels[rIdx].comments = reels[rIdx].comments.compactMap { top in
                                if top.id == targetId {
                                    removed += 1 + top.replies.count
                                    return nil
                                }
                                var copy = top
                                let before = copy.replies.count
                                copy.replies.removeAll { $0.id == targetId }
                                removed += before - copy.replies.count
                                return copy
                            }
                            reels[rIdx].commentCount = max(0, prevCount - removed)
                            if replyToCommentId == targetId {
                                replyToCommentId = nil
                                replyToHandle = nil
                            }
                            let resolvedId = tempToRealCommentIds[targetId] ?? targetId
                            Task {
                                let ok = await KruzBackendClient.shared.deleteOwnCommentAny(commentId: resolvedId, postId: postId, body: targetText)
                                await MainActor.run {
                                    if !ok {
                                        reels[rIdx].comments = prevComments
                                        reels[rIdx].commentCount = prevCount
                                    }
                                }
                            }
                        }
                        .fontWeight(.semibold)
                        .foregroundColor(palette.crimson)
                    }
                    if c.likedByCreator {
                        Text("Liked by creator").fontWeight(.semibold).foregroundColor(palette.coral)
                    }
                }
                .font(.system(size: 12))

                if !isReply && !c.replies.isEmpty {
                    let isExpanded = expandedReplies.contains(c.id)
                    Button {
                        withAnimation(.easeInOut(duration: 0.2)) {
                            if isExpanded { expandedReplies.remove(c.id) } else { expandedReplies.insert(c.id) }
                        }
                    } label: {
                        HStack(spacing: 6) {
                            Rectangle().fill(palette.borderStrong).frame(width: 18, height: 1)
                            Text(isExpanded ? "Hide replies" : (c.replies.count == 1 ? "View 1 reply" : "View \(c.replies.count) replies"))
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(isExpanded ? palette.inkMuted : palette.inkSecondary)
                            Image(systemName: "chevron.down")
                                .font(.system(size: 10, weight: .bold))
                                .foregroundColor(isExpanded ? palette.inkMuted : palette.inkSecondary)
                                .rotationEffect(.degrees(isExpanded ? 180 : 0))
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
