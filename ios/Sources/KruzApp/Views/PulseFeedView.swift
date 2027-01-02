import SwiftUI

private struct PulsePostMutationOverride: Equatable {
    var liked: Bool? = nil
    var likes: Int? = nil
    var reposted: Bool? = nil
    var reposts: Int? = nil
    var bookmarked: Bool? = nil
    var pollSelectedId: String? = nil
    var pollHasOverride: Bool = false
}

struct PulseFeedView: View {
    let palette: KruzPalette
    @Binding var posts: [PulsePostItem]
    @Binding var stories: [StoryUserGroup]
    var selfStory: StoryUserGroup? = nil
    var spaces: [SpaceItem] = []
    var marketAssets: [PostMarketAssetItem] = []
    var viewCountOverrides: [String: Int] = [:]
    let campus: String
    var userHandle: String = ""
    var userAvatarUrl: String? = nil
    var isSelfSquare: Bool = false
    @Binding var openPostId: String?
    var initialFocusedReplyId: String? = nil
    var focusCommentNonce: Int = 0
    var repostedComments: [RepostedCommentItem] = []
    var rankingSignals: KruzRankingSignals = KruzRankingSignals()
    var rankingEpoch: Int = 0
    var onOpenRepostedComment: (RepostedCommentItem) -> Void = { _ in }
    var onOpenQuotedPost: ((QuotedPostSnapshot) -> Void)? = nil

    var onOpenProfile: (String) -> Void = { _ in }
    var onOpenPostMarket: (PulsePostItem) -> Void = { _ in }
    var onOpenPostAnalytics: ((String) -> Void)? = nil
    var onOpenStory: (Int) -> Void = { _ in }
    var onOpenStoryComposer: () -> Void = {}
    var onOpenSpace: (SpaceItem) -> Void = { _ in }
    var onOpenSpaceReplay: (SpaceItem) -> Void = { _ in }
    var onOpenCreateSpace: () -> Void = {}
    var onQuotePost: (PulsePostItem) -> Void = { _ in }
    var onSharePost: (PulsePostItem) -> Void = { _ in }
    var onUnlockSubscriber: (PulsePostItem) -> Void = { _ in }
    var onRefreshFeed: (() -> Void)? = nil
    var onToast: ((String) -> Void)? = nil

    @State private var subTab = 0
    @State private var replyDraft = ""
    @State private var replyAnon = false
    @State private var replySort = "Top"
    @State private var replyTargetId: String? = nil
    @State private var replyTargetHandle: String? = nil
    @State private var tempToRealReplyIds: [String: String] = [:]
    @State private var expandedReplyIds: Set<String> = []
    @State private var highlightedReplyId: String? = nil
    @State private var followingAuthors: Set<String> = []
    @State private var repostTarget: PulsePostItem? = nil
    @State private var editingPost: PulsePostItem? = nil
    @State private var editDraft = ""
    @State private var browserURL: URL? = nil
    @State private var showAppendThread = false
    @State private var appendThreadDraft = ""
    @State private var orderedForYouIds: [String] = []
    @State private var lastRankingSignature: String = ""
    @State private var postOverrides: [String: PulsePostMutationOverride] = [:]
    @State private var lastOpenedPostId: String? = nil

    private var rankingSignature: String {
        let sigFollows = rankingSignals.followingHandles.sorted().joined(separator: ",")
        let localFollows = followingAuthors.sorted().joined(separator: ",")
        let volSig = marketAssets.prefix(20).map { "\($0.id):\($0.volumeKz)" }.joined(separator: ",")
        return "\(subTab)|\(rankingEpoch)|\(campus)|\(sigFollows)|\(localFollows)|\(volSig)|\(posts.map { $0.id }.joined(separator: ","))"
    }

    private func kzVolumeMap() -> [String: Double] {
        var out: [String: Double] = [:]
        for asset in marketAssets {
            let pid = asset.id.hasPrefix("pm-") ? String(asset.id.dropFirst(3)) : asset.id
            out[pid] = asset.volumeKz
        }
        return out
    }

    private func resolvedPost(_ base: PulsePostItem) -> PulsePostItem {
        guard let ov = postOverrides[base.id] else { return base }
        var copy = base
        if let liked = ov.liked { copy.liked = liked }
        if let likes = ov.likes { copy.likes = likes }
        if let reposted = ov.reposted { copy.reposted = reposted }
        if let reposts = ov.reposts { copy.reposts = reposts }
        if let bookmarked = ov.bookmarked { copy.bookmarked = bookmarked }
        if ov.pollHasOverride, var poll = copy.poll {
            let prev = poll.selectedId
            if prev != ov.pollSelectedId {
                if let p = prev, let pi = poll.options.firstIndex(where: { $0.id == p }) {
                    poll.options[pi].votes = max(0, poll.options[pi].votes - 1)
                }
                if let n = ov.pollSelectedId, let ni = poll.options.firstIndex(where: { $0.id == n }) {
                    poll.options[ni].votes += 1
                }
                poll.selectedId = ov.pollSelectedId
            }
            copy.poll = poll
        }
        return copy
    }

    private func recomputeOrderedForYouIds() {
        let base = posts.filter { p in
            switch subTab {
            case 1: return p.campus.caseInsensitiveCompare(campus) == .orderedSame
            case 2:
                let h = p.handle.lowercased()
                return followingAuthors.contains(p.handle) || rankingSignals.followingHandles.contains(h) || p.category == "following"
            default: return true
            }
        }
        guard subTab == 0 else {
            orderedForYouIds = base.map { $0.id }
            lastRankingSignature = rankingSignature
            return
        }
        let fresh = base.filter { $0.timeAgo == "now" }
        let rest = base.filter { $0.timeAgo != "now" }
        let volMap = kzVolumeMap()
        let scores = rest.map { post -> Double in
            let ageH = parseRelativeAgeHours(post.timeAgo)
            let authorKey = post.handle.lowercased()
            let topics = inferPostTopics(topic: post.topic, community: nil, body: post.body)
            let (overlap, tw) = computeTopicAffinityInputs(signals: rankingSignals, topics: topics)
            let aSig = rankingSignals.authorSignals[authorKey]
            let isFollow = followingAuthors.contains(post.handle) || rankingSignals.followingHandles.contains(authorKey)
            let affinity = KruzRustEngine.computeAffinityV16(
                isFollowing: isFollow,
                campusMatch: post.campus.caseInsensitiveCompare(campus) == .orderedSame,
                interestOverlap: overlap,
                authorDwellSecs: Double(aSig?.dwellMs ?? 0) / 1000.0,
                authorSkips: Double(aSig?.skips ?? 0),
                authorEngagements: Double(aSig?.engagements ?? 0),
                topicWeight: tw
            )
            let dwellSecs: Double
            if post.avgDwellMs > 0 {
                dwellSecs = Double(post.avgDwellMs) / 1000.0
            } else if let s = aSig, s.views > 0 {
                dwellSecs = (Double(s.dwellMs) / Double(s.views)) / 1000.0
            } else {
                dwellSecs = 3.0
            }
            let authorReplies = Double(post.replies.filter { $0.handle == post.handle }.count)
            return KruzRustEngine.rankForYouV16(
                ForYouRankInputV16(
                    likes: Double(post.likes),
                    replies: Double(post.replies.count),
                    authorReplies: authorReplies,
                    reposts: Double(post.reposts),
                    quotes: Double(post.quotes),
                    bookmarks: Double(post.bookmarks),
                    views: Double(viewCountOverrides[post.id] ?? post.views),
                    dwellSecs: dwellSecs,
                    kzVolume: volMap[post.id] ?? 0.0,
                    ageHours: ageH,
                    affinity: affinity,
                    negSignals: Double(aSig?.skips ?? 0) * 0.2,
                    skips: Double(post.skips),
                    isFreshExplore: ageH < 6.0 && post.views < 50
                )
            )
        }
        let ranked = KruzRustEngine.applyAuthorDiversity(items: rest, scores: scores) { $0.handle }
        orderedForYouIds = (fresh + ranked).map { $0.id }
        lastRankingSignature = rankingSignature
    }

    private var visiblePosts: [PulsePostItem] {
        if lastRankingSignature == rankingSignature && !orderedForYouIds.isEmpty {
            let byId = Dictionary(uniqueKeysWithValues: posts.map { ($0.id, $0) })
            return orderedForYouIds.compactMap { byId[$0] }
        }
        switch subTab {
        case 1: return posts.filter { $0.campus.caseInsensitiveCompare(campus) == .orderedSame }
        case 2: return posts.filter { followingAuthors.contains($0.handle) || rankingSignals.followingHandles.contains($0.handle.lowercased()) || $0.category == "following" }
        default: return posts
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

    private func totalReplies(_ replies: [PulseReplyItem]) -> Int {
        replies.reduce(0) { $0 + 1 + totalReplies($1.replies) }
    }

    var body: some View {
        let detailIdx: Int? = openPostId.flatMap { activeId in
            posts.firstIndex(where: { $0.id == activeId || $0.threadChildren.contains(where: { $0.id == activeId }) })
        }
        KruzCenteredFeedContainer {
            ZStack {
                feedListView
                    .opacity(detailIdx == nil ? 1 : 0)
                    .allowsHitTesting(detailIdx == nil)
                    .accessibilityHidden(detailIdx != nil)

                if let idx = detailIdx {
                    threadDetailView(post: $posts[idx])
                        .background(palette.bgCanvas)
                }
            }
        }
        .confirmationDialog(
            "Repost",
            isPresented: Binding(get: { repostTarget != nil }, set: { if !$0 { repostTarget = nil } }),
            titleVisibility: .visible
        ) {
            if let target = repostTarget {
                Button(target.reposted ? "Undo repost" : "Repost") {
                    toggleRepost(target)
                    repostTarget = nil
                }
                Button("Quote post") {
                    repostTarget = nil
                    onQuotePost(target)
                }
                Button("Cancel", role: .cancel) { repostTarget = nil }
            }
        }
        .sheet(isPresented: Binding(get: { editingPost != nil }, set: { if !$0 { editingPost = nil } })) {
            if let ep = editingPost {
                NavigationStack {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Edit within 15 minutes of posting.")
                            .font(.system(size: 12.5))
                            .foregroundColor(palette.inkMuted)
                        TextEditor(text: $editDraft)
                            .frame(minHeight: 140)
                            .padding(10)
                            .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                        Spacer()
                    }
                    .padding(16)
                    .background(palette.bgCanvas)
                    .navigationTitle("Edit Post")
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) { Button("Cancel") { editingPost = nil } }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("Save") {
                                let newBody = editDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                                guard !newBody.isEmpty else { return }
                                if let idx = posts.firstIndex(where: { $0.id == ep.id }) {
                                    posts[idx].body = newBody
                                    posts[idx].edited = true
                                }
                                editingPost = nil
                                Task {
                                    let ok = await KruzBackendClient.shared.editOwnPost(postId: ep.id, body: newBody)
                                    await MainActor.run {
                                        onToast?(ok ? "Post updated" : "Edit window expired or unavailable")
                                    }
                                }
                            }
                        }
                    }
                }
                .presentationDetents([.medium, .large])
            }
        }
        #if canImport(UIKit)
        .sheet(isPresented: Binding(get: { browserURL != nil }, set: { if !$0 { browserURL = nil } })) {
            if let u = browserURL { KruzInAppBrowser(url: u, palette: palette) }
        }
        #endif
        .onAppear { recomputeOrderedForYouIds() }
        .onChange(of: rankingSignature) { _ in recomputeOrderedForYouIds() }
        .onChange(of: openPostId) { newId in
            if let oldId = lastOpenedPostId, oldId != newId {
                KruzFeedTelemetry.shared.onDetailClose(postId: oldId)
            }
            if let pid = newId, !pid.isEmpty {
                let target = posts.first(where: { $0.id == pid })
                KruzFeedTelemetry.shared.onDetailOpen(
                    postId: pid,
                    authorHandle: target?.handle ?? "",
                    topics: inferPostTopics(topic: target?.topic, community: nil, body: target?.body)
                )
                Task { await KruzBackendClient.shared.recordPostAnalyticsEvent(postId: pid, kind: "detail_expand") }
            }
            lastOpenedPostId = newId
        }
    }

    private var feedListView: some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                // Underline sub-tabs
                HStack(spacing: 0) {
                    ForEach(["For you", campus, "Following"].indices, id: \.self) { idx in
                        let title = ["For you", campus, "Following"][idx]
                        Button { subTab = idx } label: {
                            VStack(spacing: 8) {
                                Text(title)
                                    .font(.system(size: 14, weight: subTab == idx ? .bold : .medium))
                                    .foregroundColor(subTab == idx ? palette.inkPrimary : palette.inkMuted)
                                Rectangle()
                                    .fill(subTab == idx ? palette.inkPrimary : .clear)
                                    .frame(width: 46, height: 2)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.top, 10)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .background(palette.bgCanvas)
                .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }

                // Stories rail
                KruzStoriesRail(
                    palette: palette,
                    stories: stories,
                    selfStory: selfStory,
                    userAvatarUrl: userAvatarUrl,
                    userInitials: String((userHandle.isEmpty ? "K" : userHandle).prefix(2)).uppercased(),
                    isSelfSquare: isSelfSquare,
                    onOpenStory: onOpenStory,
                    onOpenComposer: onOpenStoryComposer
                )

                // Live Spaces & Replays Strip
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 14) {
                        Button(action: onOpenCreateSpace) {
                            HStack(spacing: 6) {
                                Image(systemName: "dot.radiowaves.left.and.right")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(palette.brand)
                                Text("Start Space")
                                    .font(.system(size: 12.5, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(Capsule().fill(palette.bgSubtle))
                            .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                        }
                        .buttonStyle(.plain)

                        ForEach(spaces) { space in
                            Button {
                                if space.status == "ended" && !(space.audioUrl ?? "").isEmpty {
                                    onOpenSpaceReplay(space)
                                } else {
                                    onOpenSpace(space)
                                }
                            } label: {
                                HStack(spacing: 7) {
                                    Circle()
                                        .fill(space.status == "live" ? palette.coral : (space.status == "scheduled" ? palette.amber : palette.inkMuted))
                                        .frame(width: 6, height: 6)
                                    KruzAvatar(
                                        initials: space.avatarOneInitials,
                                        colorHex: space.avatarOneColor,
                                        avatarUrl: space.hostAvatarUrl,
                                        size: 20,
                                        isSquare: space.hostIsSquare
                                    )
                                    Text(space.title)
                                        .font(.system(size: 13, weight: .semibold))
                                        .foregroundColor(palette.inkPrimary)
                                        .lineLimit(1)
                                    Text(space.status == "ended" ? "Replay" : "\(space.listeners)")
                                        .font(.system(size: 11.5))
                                        .foregroundColor(palette.inkMuted)
                                    Image(systemName: "chevron.right")
                                        .font(.system(size: 10, weight: .bold))
                                        .foregroundColor(palette.inkMuted)
                                }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)
                    .frame(height: 46)
                }
                .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }

                if visiblePosts.isEmpty {
                    VStack(spacing: 10) {
                        Text("No posts in this feed yet")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                        Text("Pull to refresh or tap + to share the first post on \(campus).")
                            .font(.system(size: 13))
                            .foregroundColor(palette.inkMuted)
                            .multilineTextAlignment(.center)
                    }
                    .padding(40)
                } else {
                    ForEach(repostedComments.prefix(6)) { rc in
                        KruzRepostedCommentCard(
                            palette: palette,
                            item: rc,
                            isSelfReposter: !userHandle.isEmpty && rc.reposterHandle.caseInsensitiveCompare(userHandle) == .orderedSame,
                            onOpenTarget: onOpenRepostedComment,
                            onOpenProfile: onOpenProfile
                        )
                    }
                    ForEach(visiblePosts) { item in
                        let cardPost = resolvedPost(item)
                        KruzPulsePostCard(
                            palette: palette,
                            post: cardPost,
                            viewCountOverride: viewCountOverrides[item.id],
                            currentUserHandle: userHandle,
                            onOpenPost: { openPostId = $0 },
                            onOpenQuotedPost: { q in
                                if let cb = onOpenQuotedPost {
                                    cb(q)
                                } else {
                                    openPostId = q.parentPostId ?? q.id
                                }
                            },
                            onOpenProfile: onOpenProfile,
                            onOpenPostMarket: onOpenPostMarket,
                            onOpenRepostMenu: { repostTarget = $0 },
                            onOpenShareSheet: onSharePost,
                            onToggleLike: { target, childId in
                                if let cid = childId, let pIdx = posts.firstIndex(where: { $0.id == target.id }),
                                   let cIdx = posts[pIdx].threadChildren.firstIndex(where: { $0.id == cid }) {
                                    posts[pIdx].threadChildren[cIdx].liked.toggle()
                                    posts[pIdx].threadChildren[cIdx].likes = max(0, posts[pIdx].threadChildren[cIdx].likes + (posts[pIdx].threadChildren[cIdx].liked ? 1 : -1))
                                    let lk = posts[pIdx].threadChildren[cIdx].liked
                                    Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: cid, kind: "like", active: lk) }
                                } else {
                                    var ov = postOverrides[target.id] ?? PulsePostMutationOverride()
                                    let curLiked = ov.liked ?? target.liked
                                    let nextLiked = !curLiked
                                    let nextLikes = max(0, (ov.likes ?? target.likes) + (nextLiked ? 1 : -1))
                                    ov.liked = nextLiked
                                    ov.likes = nextLikes
                                    postOverrides[target.id] = ov
                                    Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: target.id, kind: "like", active: nextLiked) }
                                }
                            },
                            onToggleBookmark: { target in
                                var ov = postOverrides[target.id] ?? PulsePostMutationOverride()
                                let nextBm = !(ov.bookmarked ?? target.bookmarked)
                                ov.bookmarked = nextBm
                                postOverrides[target.id] = ov
                                Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: target.id, kind: "bookmark", active: nextBm) }
                            },
                            onVotePoll: { pid, oid in
                                var ov = postOverrides[pid] ?? PulsePostMutationOverride()
                                let cur = ov.pollHasOverride ? ov.pollSelectedId : item.poll?.selectedId
                                ov.pollHasOverride = true
                                ov.pollSelectedId = (cur == oid) ? nil : oid
                                postOverrides[pid] = ov
                                Task { _ = await KruzBackendClient.shared.togglePollVote(postId: pid, optionId: oid) }
                            },
                            onTogglePin: { target in
                                let nextPin = target.isPinned ? nil : target.id
                                for i in posts.indices {
                                    posts[i].isPinned = (posts[i].id == nextPin)
                                }
                                Task { _ = await KruzBackendClient.shared.setPinnedPost(nextPin) }
                                onToast?(nextPin == nil ? "Unpinned" : "Pinned to profile")
                            },
                            onEditPost: { target in
                                editDraft = target.body
                                editingPost = target
                            },
                            onDeletePost: { target in
                                posts.removeAll { $0.id == target.id }
                                postOverrides.removeValue(forKey: target.id)
                                Task { _ = await KruzBackendClient.shared.deleteOwnPost(target.id) }
                                onToast?("Post deleted")
                            },
                            onUnlockSubscriber: onUnlockSubscriber,
                            onOpenLink: { browserURL = $0 },
                            onOpenPostAnalytics: onOpenPostAnalytics
                        )
                        .equatable()
                        .onAppear {
                            KruzFeedTelemetry.shared.onCardEnter(
                                postId: item.id,
                                authorHandle: item.handle,
                                topics: inferPostTopics(topic: item.topic, community: nil, body: item.body)
                            )
                        }
                        .onDisappear {
                            KruzFeedTelemetry.shared.onCardExit(postId: item.id)
                        }
                    }
                }
            }
            .padding(.bottom, 84)
        }
        .refreshable {
            onRefreshFeed?()
        }
        .background(palette.bgCanvas)
    }

    private func toggleRepost(_ target: PulsePostItem) {
        var ov = postOverrides[target.id] ?? PulsePostMutationOverride()
        let curRep = ov.reposted ?? target.reposted
        let nextRep = !curRep
        ov.reposted = nextRep
        ov.reposts = max(0, (ov.reposts ?? target.reposts) + (nextRep ? 1 : -1))
        postOverrides[target.id] = ov
        if let idx = posts.firstIndex(where: { $0.id == target.id }) {
            posts[idx].reposted = nextRep
            posts[idx].reposts = ov.reposts ?? posts[idx].reposts
        }
        Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: target.id, kind: "repost", active: nextRep) }
    }

    private func threadDetailView(post: Binding<PulsePostItem>) -> some View {
        let p = post.wrappedValue
        let isFollowing = followingAuthors.contains(p.handle)
        let sortedReplies: [PulseReplyItem] = {
            switch replySort {
            case "Recent": return p.replies.reversed()
            case "Likes": return p.replies.sorted { $0.likes > $1.likes }
            default: return p.replies.sorted { $0.likes + $0.replies.count * 12 > $1.likes + $1.replies.count * 12 }
            }
        }()

        return VStack(spacing: 0) {
            HStack(spacing: 10) {
                Button { openPostId = nil; replyTargetId = nil; replyTargetHandle = nil } label: {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 34, height: 34)
                        .background(palette.bgCard)
                        .clipShape(Circle())
                }
                Text((!p.threadChildren.isEmpty || !p.replies.isEmpty) ? "Thread" : "Post")
                    .font(.system(size: 17, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                Text(p.campus)
                    .font(.system(size: 11.5, weight: .semibold))
                    .foregroundColor(palette.inkMuted)
                    .padding(.horizontal, 9)
                    .padding(.vertical, 3)
                    .background(palette.bgSubtle)
                    .clipShape(Capsule())
                Spacer()
                KruzMoreMenu(palette: palette, items: [
                    KruzMenuAction(title: "Open Post Market (KZ)", systemIcon: "chart.line.uptrend.xyaxis") { onOpenPostMarket(p) },
                    KruzMenuAction(title: "Share", systemIcon: "square.and.arrow.up") { onSharePost(p) },
                ])
            }
            .padding(.horizontal, 14)
            .frame(height: 54)

            ScrollViewReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        VStack(alignment: .leading, spacing: 12) {
                        HStack(spacing: 11) {
                            Button { onOpenProfile(p.handle) } label: {
                                KruzAvatar(initials: p.initials, colorHex: p.accentHex, imageName: p.avatarImage, avatarUrl: p.avatarUrl, size: 44, isSquare: p.isSquareAvatar)
                            }
                            .buttonStyle(.plain)
                            VStack(alignment: .leading, spacing: 2) {
                                HStack(spacing: 4) {
                                    Text(p.authorName).font(.system(size: 15.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                    if p.verified { KruzVerifiedBadge(size: 13.5, isOrg: p.isOrg, isGov: p.isGov, palette: palette) }
                                }
                                Text("@\(p.handle) · \(p.campus)").font(.system(size: 13)).foregroundColor(palette.inkMuted)
                            }
                            Spacer()
                            if p.handle != userHandle && !userHandle.isEmpty {
                                Button {
                                    if isFollowing { followingAuthors.remove(p.handle) } else { followingAuthors.insert(p.handle) }
                                    Task { _ = await KruzBackendClient.shared.toggleFollow(handle: p.handle) }
                                } label: {
                                    Text(isFollowing ? "Following" : "Follow")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundColor(isFollowing ? palette.inkPrimary : palette.btnSolidInk)
                                        .padding(.horizontal, 15)
                                        .padding(.vertical, 6)
                                        .background(isFollowing ? palette.bgCard : palette.btnSolidBg)
                                        .clipShape(Capsule())
                                }
                            }
                        }

                        Text(p.body).font(.system(size: 17)).foregroundColor(palette.inkPrimary)
                        ForEach(p.effectiveMedia) { m in
                            KruzMediaFrame(imageName: m.imageName.isEmpty ? nil : m.imageName, urlString: m.url, isVideo: m.isVideo, durationLabel: m.durationLabel)
                        }

                        HStack {
                            Text(p.timestampFull)
                            Spacer()
                            let isSelfFocal = !userHandle.isEmpty && p.handle.caseInsensitiveCompare(userHandle) == .orderedSame
                            if isSelfFocal, let cb = onOpenPostAnalytics {
                                Button { cb(p.id) } label: {
                                    HStack(spacing: 4) {
                                        Image(systemName: "chart.bar")
                                        Text(fmt(viewCountOverrides[p.id] ?? p.views)).fontWeight(.bold).foregroundColor(palette.inkSecondary)
                                        Text("views")
                                    }
                                }
                                .buttonStyle(.plain)
                            } else {
                                HStack(spacing: 3) {
                                    Text(fmt(viewCountOverrides[p.id] ?? p.views)).fontWeight(.bold).foregroundColor(palette.inkSecondary)
                                    Text("views")
                                }
                            }
                        }
                        .font(.system(size: 12.5))
                        .foregroundColor(palette.inkMuted)

                        HStack(spacing: 14) {
                            Text("**\(fmt(p.likes))** Likes")
                            Text("**\(fmt(p.reposts))** Reposts")
                            Text("**\(p.quotes)** Quotes")
                            Text("**\(p.bookmarks + (p.bookmarked ? 1 : 0))** Saved")
                        }
                        .font(.system(size: 13))
                        .foregroundColor(palette.inkMuted)

                        Rectangle().fill(palette.borderHairline).frame(height: 1)

                        HStack {
                            HStack(spacing: 22) {
                                Button { replyTargetId = nil; replyTargetHandle = nil } label: { Image(systemName: "bubble.left") }
                                Button {
                                    post.wrappedValue.liked.toggle()
                                    post.wrappedValue.likes = max(0, post.wrappedValue.likes + (post.wrappedValue.liked ? 1 : -1))
                                    let l = post.wrappedValue.liked
                                    Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: p.id, kind: "like", active: l) }
                                } label: {
                                    Image(systemName: p.liked ? "heart.fill" : "heart")
                                        .foregroundColor(p.liked ? palette.coral : palette.inkSecondary)
                                }
                                Button { repostTarget = p } label: {
                                    Image(systemName: "arrow.2.squarepath")
                                        .foregroundColor(p.reposted ? palette.emerald : palette.inkSecondary)
                                }
                            }
                            Spacer()
                            HStack(spacing: 14) {
                                Button { onOpenPostMarket(p) } label: {
                                    Text("KZ")
                                        .font(.system(size: 12, weight: .heavy))
                                        .foregroundColor(palette.brand)
                                        .padding(.horizontal, 9)
                                        .padding(.vertical, 4)
                                        .background(Capsule().fill(palette.bgCard))
                                }
                                Button {
                                    post.wrappedValue.bookmarked.toggle()
                                    let bm = post.wrappedValue.bookmarked
                                    Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: p.id, kind: "bookmark", active: bm) }
                                } label: {
                                    Image(systemName: p.bookmarked ? "bookmark.fill" : "bookmark")
                                        .foregroundColor(p.bookmarked ? palette.brand : palette.inkSecondary)
                                }
                                Button { onSharePost(p) } label: {
                                    Image(systemName: "square.and.arrow.up")
                                }
                            }
                        }
                        .font(.system(size: 18))
                        .foregroundColor(palette.inkSecondary)
                    }
                    .padding(18)
                    .background(palette.bgSubtle)
                    .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.borderHairline, lineWidth: 1))
                    .clipShape(RoundedRectangle(cornerRadius: 20))
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)

                    // Connected author thread continuation posts (separate from Replies)
                    if !p.threadChildren.isEmpty {
                        let isThreadAuthor = !userHandle.isEmpty && userHandle.caseInsensitiveCompare(p.handle) == .orderedSame
                        VStack(alignment: .leading, spacing: 0) {
                            ForEach(Array(p.threadChildren.enumerated()), id: \.element.id) { cIdx, child in
                                let drawRail = cIdx < p.threadChildren.count - 1 || isThreadAuthor
                                HStack(alignment: .top, spacing: 11) {
                                    VStack(spacing: 0) {
                                        Rectangle().fill(palette.borderStrong).frame(width: 2, height: 10)
                                        KruzAvatar(initials: child.initials, colorHex: child.accentHex, imageName: child.avatarImage, avatarUrl: child.avatarUrl, size: 38, isSquare: child.isSquareAvatar)
                                        if drawRail {
                                            Rectangle().fill(palette.borderStrong).frame(width: 2).frame(maxHeight: .infinity).padding(.top, 4)
                                        }
                                    }
                                    .frame(width: 38)
                                    VStack(alignment: .leading, spacing: 6) {
                                        HStack(spacing: 4) {
                                            Text(child.authorName).font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                            if child.verified { KruzVerifiedBadge(size: 12.5, isOrg: child.isOrg, isGov: child.isGov, palette: palette) }
                                            Text("@\(child.handle) · \(child.timeAgo)").font(.system(size: 12.5)).foregroundColor(palette.inkMuted)
                                        }
                                        if !child.body.isEmpty {
                                            Text(child.body).font(.system(size: 15)).foregroundColor(palette.inkPrimary)
                                        }
                                        ForEach(child.effectiveMedia) { media in
                                            KruzMediaFrame(imageName: media.imageName.isEmpty ? nil : media.imageName, urlString: media.url, isVideo: media.isVideo, durationLabel: media.durationLabel)
                                        }
                                    }
                                    .padding(.top, 10)
                                    .padding(.bottom, drawRail ? 14 : 6)
                                    Spacer(minLength: 0)
                                }
                            }
                            if isThreadAuthor {
                                if showAppendThread {
                                    HStack(alignment: .top, spacing: 11) {
                                        KruzAvatar(initials: p.initials, colorHex: p.accentHex, avatarUrl: userAvatarUrl, size: 24, isSquare: isSelfSquare)
                                            .frame(width: 38)
                                        VStack(alignment: .leading, spacing: 8) {
                                            TextField("Add another post to your thread…", text: $appendThreadDraft, axis: .vertical)
                                                .font(.system(size: 14))
                                                .foregroundColor(palette.inkPrimary)
                                                .padding(10)
                                                .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))
                                            HStack(spacing: 10) {
                                                Button("Post") {
                                                    let clean = appendThreadDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                                                    guard !clean.isEmpty else { return }
                                                    let lastId = p.threadChildren.last?.id ?? p.id
                                                    let nextPos = p.threadChildren.count + 1
                                                    let tempChild = PulsePostItem(
                                                        id: "p-thr-\(UUID().uuidString)",
                                                        authorName: p.authorName,
                                                        handle: p.handle,
                                                        campus: p.campus,
                                                        initials: p.initials,
                                                        avatarUrl: userAvatarUrl,
                                                        accentHex: p.accentHex,
                                                        isSquareAvatar: isSelfSquare,
                                                        verified: p.verified,
                                                        isOrg: p.isOrg,
                                                        isGov: p.isGov,
                                                        affiliatedOrg: p.affiliatedOrg,
                                                        affiliatedOrgAvatarUrl: p.affiliatedOrgAvatarUrl,
                                                        timeAgo: "now",
                                                        timestampFull: "Just now",
                                                        body: clean,
                                                        views: 1,
                                                        likes: 0,
                                                        reposts: 0,
                                                        parentPostId: lastId,
                                                        threadRootId: p.id,
                                                        threadPosition: nextPos
                                                    )
                                                    post.wrappedValue.threadChildren.append(tempChild)
                                                    appendThreadDraft = ""
                                                    showAppendThread = false
                                                    let uid = KruzBackendClient.shared.currentUserId ?? ""
                                                    if !uid.isEmpty {
                                                        Task {
                                                            _ = await KruzBackendClient.shared.insertRow("posts", payload: [
                                                                "author_id": uid,
                                                                "kind": "pulse",
                                                                "campus": p.campus,
                                                                "body": clean,
                                                                "parent_post_id": lastId,
                                                                "thread_root_id": p.id,
                                                                "thread_position": nextPos,
                                                            ])
                                                        }
                                                    }
                                                    onToast?("Added to thread")
                                                }
                                                .font(.system(size: 12.5, weight: .bold))
                                                .foregroundColor(palette.btnSolidInk)
                                                .padding(.horizontal, 14)
                                                .padding(.vertical, 6)
                                                .background(Capsule().fill(palette.btnSolidBg))
                                                Button("Cancel") {
                                                    appendThreadDraft = ""
                                                    showAppendThread = false
                                                }
                                                .font(.system(size: 12.5, weight: .semibold))
                                                .foregroundColor(palette.inkMuted)
                                            }
                                        }
                                    }
                                    .padding(.top, 6)
                                } else {
                                    Button { showAppendThread = true } label: {
                                        HStack(spacing: 11) {
                                            KruzAvatar(initials: p.initials, colorHex: p.accentHex, avatarUrl: userAvatarUrl, size: 24, isSquare: isSelfSquare)
                                                .frame(width: 38)
                                            Text("+ Add another post")
                                                .font(.system(size: 13.5, weight: .semibold))
                                                .foregroundColor(palette.brand)
                                            Spacer()
                                        }
                                        .padding(.top, 8)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            Rectangle().fill(palette.borderHairline).frame(height: 0.5).padding(.top, 10)
                        }
                        .padding(.horizontal, 16)
                    }

                    if !p.replies.isEmpty {
                        HStack {
                            HStack(spacing: 7) {
                                Text("Replies").font(.system(size: 14.5, weight: .heavy)).foregroundColor(palette.inkPrimary)
                                Text("\(totalReplies(p.replies))")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(palette.inkMuted)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 2)
                                    .background(palette.bgCard)
                                    .clipShape(Capsule())
                            }
                            Spacer()
                            HStack(spacing: 2) {
                                ForEach(["Top", "Recent", "Likes"], id: \.self) { m in
                                    Button { replySort = m } label: {
                                        Text(m)
                                            .font(.system(size: 12.5, weight: replySort == m ? .bold : .medium))
                                            .foregroundColor(replySort == m ? palette.inkPrimary : palette.inkMuted)
                                            .padding(.horizontal, 11)
                                            .padding(.vertical, 5)
                                            .background(replySort == m ? palette.bgCard : .clear)
                                            .clipShape(Capsule())
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(3)
                            .background(palette.bgSubtle)
                            .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                            .clipShape(Capsule())
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 6)
                    }

                    ForEach(Array(sortedReplies.enumerated()), id: \.element.id) { idx, reply in
                        replyTreeNode(reply, postBinding: post, rootHandle: p.handle, depth: 0)
                            .id(reply.id)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 12)
                        if idx < sortedReplies.count - 1 {
                            Rectangle().fill(palette.borderHairline).frame(height: 0.5).padding(.horizontal, 16)
                        }
                    }
                }
                .padding(.bottom, 24)
                }
                .onAppear {
                    if let cid = initialFocusedReplyId, !cid.isEmpty {
                        if let ancestors = replyAncestorIds(in: p.replies, targetId: cid) {
                            expandedReplyIds.formUnion(ancestors)
                        }
                        highlightedReplyId = cid
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.16) {
                            withAnimation(.easeInOut(duration: 0.25)) {
                                proxy.scrollTo(cid, anchor: .center)
                            }
                        }
                        DispatchQueue.main.asyncAfter(deadline: .now() + 2.6) {
                            if highlightedReplyId == cid { highlightedReplyId = nil }
                        }
                    }
                }
                .onChange(of: focusCommentNonce) { _ in
                    guard let cid = initialFocusedReplyId, !cid.isEmpty else { return }
                    if let ancestors = replyAncestorIds(in: p.replies, targetId: cid) {
                        expandedReplyIds.formUnion(ancestors)
                    }
                    highlightedReplyId = cid
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.16) {
                        withAnimation(.easeInOut(duration: 0.25)) {
                            proxy.scrollTo(cid, anchor: .center)
                        }
                    }
                    DispatchQueue.main.asyncAfter(deadline: .now() + 2.6) {
                        if highlightedReplyId == cid { highlightedReplyId = nil }
                    }
                }
            }

            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 4) {
                    Text("Replying to").foregroundColor(palette.inkMuted)
                    Text("@\(replyTargetHandle ?? p.handle)").foregroundColor(palette.brand)
                    if replyTargetId != nil {
                        Spacer()
                        Button("Cancel") { replyTargetId = nil; replyTargetHandle = nil }.foregroundColor(palette.inkMuted)
                    }
                }
                .font(.system(size: 12.5))
                .padding(.leading, 44)

                if replyAnon {
                    HStack(spacing: 6) {
                        Label("Replying anonymously", systemImage: "eye.slash.fill")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(palette.brand)
                        Spacer()
                        Button("Turn off") { replyAnon = false }
                            .font(.system(size: 12))
                            .foregroundColor(palette.inkMuted)
                    }
                    .padding(.horizontal, 4)
                }
                HStack(spacing: 9) {
                    Button { replyAnon.toggle() } label: {
                        Image(systemName: replyAnon ? "eye.slash.fill" : "eye.slash")
                            .font(.system(size: 15))
                            .foregroundColor(replyAnon ? palette.brand : palette.inkSecondary)
                            .frame(width: 34, height: 34)
                            .background(replyAnon ? palette.brand.opacity(0.16) : palette.bgCard)
                            .overlay(Circle().stroke(replyAnon ? palette.brand.opacity(0.45) : .clear, lineWidth: 1))
                            .clipShape(Circle())
                    }
                    TextField(replyAnon ? "Add anonymous reply..." : "Reply to @\(p.handle)", text: $replyDraft)
                        .font(.system(size: 14))
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .background(palette.bgCard)
                        .clipShape(Capsule())
                    let canSend = !replyDraft.trimmingCharacters(in: .whitespaces).isEmpty
                    Button {
                        let trimmed = replyDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !trimmed.isEmpty else { return }
                        let useAnon = replyAnon
                        let tempId = UUID().uuidString
                        let newReply = PulseReplyItem(
                            id: tempId,
                            authorId: KruzBackendClient.shared.currentUserId ?? "",
                            authorName: useAnon ? "Anonymous" : "You",
                            handle: useAnon ? "anonymous" : (userHandle.isEmpty ? "you" : userHandle),
                            initials: useAnon ? "?" : String((userHandle.isEmpty ? "K" : userHandle).prefix(2)).uppercased(),
                            avatarUrl: useAnon ? nil : userAvatarUrl,
                            accentHex: useAnon ? 0x2C2C32 : 0x2E323B,
                            verified: false,
                            timeAgo: "now",
                            body: trimmed,
                            likes: 0,
                            anonymousMask: useAnon
                        )
                        if let pid = replyTargetId {
                            expandedReplyIds.insert(pid)
                            if let ancestors = replyAncestorIds(in: post.wrappedValue.replies, targetId: pid) {
                                expandedReplyIds.formUnion(ancestors)
                            }
                            _ = insertReply(into: &post.wrappedValue.replies, parentId: pid, newReply: newReply)
                        } else {
                            post.wrappedValue.replies.append(newReply)
                        }
                        let rawParent = replyTargetId
                        let resolvedParent = rawParent.map { tempToRealReplyIds[$0] ?? $0 }
                        replyDraft = ""
                        replyTargetId = nil
                        replyTargetHandle = nil
                        Task {
                            if let row = await KruzBackendClient.shared.insertComment(postId: p.id, body: trimmed, parentId: resolvedParent, anonymousMask: useAnon),
                               let realId = row["id"] as? String, !realId.isEmpty {
                                await MainActor.run {
                                    tempToRealReplyIds[tempId] = realId
                                    if expandedReplyIds.contains(tempId) {
                                        expandedReplyIds.insert(realId)
                                    }
                                    mutateReply(in: &post.wrappedValue.replies, id: tempId) { r in r.id = realId }
                                }
                            }
                        }
                    } label: {
                        Image(systemName: "arrow.up")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundColor(canSend ? .white : palette.inkMuted)
                            .frame(width: 36, height: 36)
                            .background(canSend ? palette.brand : palette.bgCard)
                            .overlay(Circle().stroke(canSend ? .clear : palette.borderHairline, lineWidth: 1))
                            .clipShape(Circle())
                    }
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(palette.bgCanvas)
            .overlay(alignment: .top) { Rectangle().fill(palette.borderHairline).frame(height: 1) }
        }
        .background(palette.bgCanvas)
        .onChange(of: openPostId) { _ in
            expandedReplyIds = []
            if let cid = initialFocusedReplyId, !cid.isEmpty,
               let ancestors = replyAncestorIds(in: p.replies, targetId: cid) {
                expandedReplyIds.formUnion(ancestors)
            }
        }
        .onChange(of: focusCommentNonce) { _ in
            guard let cid = initialFocusedReplyId, !cid.isEmpty else { return }
            if let ancestors = replyAncestorIds(in: p.replies, targetId: cid) {
                expandedReplyIds.formUnion(ancestors)
            }
            highlightedReplyId = cid
            DispatchQueue.main.asyncAfter(deadline: .now() + 2.6) {
                if highlightedReplyId == cid { highlightedReplyId = nil }
            }
        }
    }

    private func replyRow(
        _ reply: PulseReplyItem,
        postBinding: Binding<PulsePostItem>,
        rootHandle: String,
        hasChild: Bool,
        nestedCount: Int = 0,
        isExpanded: Bool = false,
        onToggleExpand: (() -> Void)? = nil
    ) -> some View {
        let isAnon = reply.anonymousMask
        let isRootAuthor = !isAnon && reply.handle == rootHandle
        return HStack(alignment: .top, spacing: 12) {
            VStack(spacing: 4) {
                if isAnon {
                    Image(systemName: "eye.slash.fill")
                        .font(.system(size: 15))
                        .foregroundColor(Color(hex: 0xA1A1AA))
                        .frame(width: 36, height: 36)
                        .background(Color(hex: 0x2C2C32))
                        .clipShape(Circle())
                } else {
                    KruzAvatar(initials: reply.initials, colorHex: reply.accentHex, imageName: reply.avatarImage, avatarUrl: reply.avatarUrl, size: 36, isSquare: reply.isSquareAvatar)
                }
                if hasChild {
                    ZStack {
                        RoundedRectangle(cornerRadius: 2).fill(palette.borderStrong).frame(width: 2).frame(minHeight: 24)
                    }
                    .frame(width: 24)
                    .contentShape(Rectangle())
                    .onTapGesture {
                        if isExpanded, let toggle = onToggleExpand {
                            withAnimation(.easeInOut(duration: 0.2)) { toggle() }
                        }
                    }
                }
            }
            .frame(width: 38)
            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 5) {
                    Text(isAnon ? "Anonymous" : reply.authorName).font(.system(size: 14, weight: .bold)).foregroundColor(palette.inkPrimary)
                    if !isAnon && reply.verified { KruzVerifiedBadge(size: 11.5, isOrg: reply.isOrg, isGov: reply.isGov, palette: palette) }
                    if isRootAuthor {
                        Text("Author")
                            .font(.system(size: 10.5, weight: .bold))
                            .foregroundColor(palette.brand)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 1.5)
                            .background(palette.brand.opacity(0.14))
                            .clipShape(Capsule())
                    }
                    Text(isAnon ? "· \(reply.timeAgo)" : "@\(reply.handle) · \(reply.timeAgo)").font(.system(size: 12.5)).foregroundColor(palette.inkMuted).lineLimit(1)
                }
                let replyBodyText = reply.linkPreview != nil ? kruzStripPreviewURL(from: reply.body, previewUrl: reply.linkPreview?.url) : reply.body
                if !replyBodyText.isEmpty {
                    KruzRichEmojiText(text: replyBodyText, fontSize: 14.5, color: palette.inkPrimary)
                }
                if !reply.mediaItems.isEmpty {
                    VStack(spacing: 6) {
                        ForEach(reply.mediaItems) { mi in
                            if let u = mi.url, !u.isEmpty {
                                if u.lowercased().contains(".gif") || u.lowercased().contains("giphy") || u.lowercased().contains("klipy") {
                                    #if canImport(UIKit)
                                    KruzAnimatedGifView(urlString: u, contentMode: .scaleAspectFill)
                                        .frame(maxWidth: .infinity, maxHeight: 220)
                                        .clipShape(RoundedRectangle(cornerRadius: 12))
                                    #else
                                    KruzMediaFrame(urlString: u, isVideo: false)
                                    #endif
                                } else {
                                    KruzMediaFrame(urlString: u, isVideo: mi.isVideo)
                                }
                            }
                        }
                    }
                }
                if let rlp = reply.linkPreview {
                    KruzLinkPreviewCard(palette: palette, preview: rlp, compact: true)
                }
                HStack {
                    HStack(spacing: 18) {
                        Button {
                            replyTargetId = reply.id
                            replyTargetHandle = reply.handle
                        } label: {
                            Label("\(countAllReplies(reply.replies))", systemImage: "bubble.left")
                        }
                        Button {
                            mutateReply(in: &postBinding.wrappedValue.replies, id: reply.id) { r in
                                r.liked.toggle()
                                r.likes = max(0, r.likes + (r.liked ? 1 : -1))
                            }
                            Task { _ = await KruzBackendClient.shared.toggleCommentEngagement(commentId: reply.id, kind: "like") }
                        } label: {
                            Label("\(reply.likes)", systemImage: reply.liked ? "heart.fill" : "heart")
                                .foregroundColor(reply.liked ? palette.coral : palette.inkSecondary)
                        }
                        Button {
                            mutateReply(in: &postBinding.wrappedValue.replies, id: reply.id) { r in
                                r.reposted.toggle()
                                r.reposts = max(0, r.reposts + (r.reposted ? 1 : -1))
                            }
                            Task { _ = await KruzBackendClient.shared.toggleCommentEngagement(commentId: reply.id, kind: "repost") }
                        } label: {
                            Label("\(reply.reposts)", systemImage: "arrow.2.squarepath")
                                .foregroundColor(reply.reposted ? palette.emerald : palette.inkSecondary)
                        }
                        if (!reply.authorId.isEmpty && reply.authorId == KruzBackendClient.shared.currentUserId) ||
                            (!reply.anonymousMask && !userHandle.isEmpty && reply.handle.caseInsensitiveCompare(userHandle) == .orderedSame) {
                            Button {
                                let snapshot = postBinding.wrappedValue.replies
                                let targetId = reply.id
                                let targetBody = reply.body
                                let postId = postBinding.wrappedValue.id
                                _ = removeReply(in: &postBinding.wrappedValue.replies, id: targetId)
                                if replyTargetId == targetId {
                                    replyTargetId = nil
                                    replyTargetHandle = nil
                                }
                                let resolvedId = tempToRealReplyIds[targetId] ?? targetId
                                Task {
                                    let ok = await KruzBackendClient.shared.deleteOwnCommentAny(commentId: resolvedId, postId: postId, body: targetBody)
                                    await MainActor.run {
                                        if !ok {
                                            postBinding.wrappedValue.replies = snapshot
                                            onToast?("Could not delete reply")
                                        } else {
                                            onToast?("Reply deleted")
                                        }
                                    }
                                }
                            } label: {
                                Text("Delete").fontWeight(.semibold).foregroundColor(palette.crimson)
                            }
                        }
                    }
                    Spacer()
                    Button {
                        mutateReply(in: &postBinding.wrappedValue.replies, id: reply.id) { r in
                            r.bookmarked.toggle()
                        }
                        Task { _ = await KruzBackendClient.shared.toggleCommentEngagement(commentId: reply.id, kind: "bookmark") }
                    } label: {
                        Image(systemName: reply.bookmarked ? "bookmark.fill" : "bookmark")
                            .foregroundColor(reply.bookmarked ? palette.brand : palette.inkSecondary)
                    }
                }
                .font(.system(size: 12))
                .foregroundColor(palette.inkSecondary)
                .padding(.top, 3)

                if nestedCount > 0, let toggle = onToggleExpand {
                    Button {
                        withAnimation(.easeInOut(duration: 0.2)) { toggle() }
                    } label: {
                        HStack(spacing: 7) {
                            RoundedRectangle(cornerRadius: 1)
                                .fill(palette.borderStrong)
                                .frame(width: 18, height: 1.5)
                            Text(isExpanded ? "Hide replies" : (nestedCount == 1 ? "View 1 reply" : "View \(nestedCount) replies"))
                                .font(.system(size: 12.5, weight: .semibold))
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
        }
        .padding(.bottom, hasChild ? 6 : 0)
        .padding(highlightedReplyId == reply.id ? 8 : 0)
        .background(
            RoundedRectangle(cornerRadius: 12)
                .fill(highlightedReplyId == reply.id ? palette.brand.opacity(0.12) : Color.clear)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 12)
                .stroke(highlightedReplyId == reply.id ? palette.brand.opacity(0.62) : Color.clear, lineWidth: 1)
        )
        .id(reply.id)
    }

    private func insertReply(into list: inout [PulseReplyItem], parentId: String, newReply: PulseReplyItem) -> Bool {
        for i in list.indices {
            if list[i].id == parentId {
                list[i].replies.append(newReply)
                return true
            }
            if !list[i].replies.isEmpty && insertReply(into: &list[i].replies, parentId: parentId, newReply: newReply) {
                return true
            }
        }
        return false
    }

    private func replyTreeNode(
        _ reply: PulseReplyItem,
        postBinding: Binding<PulsePostItem>,
        rootHandle: String,
        depth: Int,
        connectDownToSibling: Bool = false
    ) -> AnyView {
        let hasChildren = !reply.replies.isEmpty
        let totalNested = hasChildren ? countAllReplies(reply.replies) : 0
        let isExpanded = hasChildren && expandedReplyIds.contains(reply.id)
        let drawRail = isExpanded || connectDownToSibling
        return AnyView(
            VStack(alignment: .leading, spacing: 0) {
                replyRow(
                    reply,
                    postBinding: postBinding,
                    rootHandle: rootHandle,
                    hasChild: drawRail,
                    nestedCount: totalNested,
                    isExpanded: isExpanded,
                    onToggleExpand: hasChildren ? {
                        if expandedReplyIds.contains(reply.id) {
                            expandedReplyIds.remove(reply.id)
                        } else {
                            expandedReplyIds.insert(reply.id)
                        }
                    } : nil
                )
                if isExpanded && depth >= 3 {
                    VStack(alignment: .leading, spacing: 0) {
                        Button {
                            withAnimation(.easeInOut(duration: 0.2)) {
                                expandedReplyIds.remove(reply.id)
                            }
                        } label: {
                            HStack(spacing: 10) {
                                VStack(spacing: 3.5) {
                                    Circle().fill(palette.borderStrong).frame(width: 3, height: 3)
                                    Circle().fill(palette.borderStrong).frame(width: 3, height: 3)
                                    Circle().fill(palette.borderStrong).frame(width: 3, height: 3)
                                }
                                .frame(width: 24)
                                Text("Hide \(totalNested) deeper \(totalNested == 1 ? "reply" : "replies")")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundColor(palette.inkMuted)
                            }
                            .padding(.leading, 18)
                            .padding(.vertical, 4)
                        }
                        .buttonStyle(.plain)
                        ForEach(Array(reply.replies.enumerated()), id: \.element.id) { idx, child in
                            replyTreeNode(
                                child,
                                postBinding: postBinding,
                                rootHandle: rootHandle,
                                depth: depth + 1,
                                connectDownToSibling: idx < reply.replies.count - 1
                            )
                            .padding(.leading, 12)
                        }
                    }
                } else if !isExpanded && hasChildren && depth >= 3 {
                    Button {
                        withAnimation(.easeInOut(duration: 0.2)) {
                            expandedReplyIds.insert(reply.id)
                        }
                    } label: {
                        HStack(spacing: 10) {
                            VStack(spacing: 3.5) {
                                Circle().fill(palette.borderStrong).frame(width: 3, height: 3)
                                Circle().fill(palette.borderStrong).frame(width: 3, height: 3)
                                Circle().fill(palette.borderStrong).frame(width: 3, height: 3)
                            }
                            .frame(width: 24)
                            Text("Show \(totalNested) more \(totalNested == 1 ? "reply" : "replies") in thread")
                                .font(.system(size: 12.5, weight: .bold))
                                .foregroundColor(palette.brand)
                        }
                        .padding(.leading, 18)
                        .padding(.vertical, 6)
                    }
                    .buttonStyle(.plain)
                } else if isExpanded {
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(Array(reply.replies.enumerated()), id: \.element.id) { idx, child in
                            replyTreeNode(
                                child,
                                postBinding: postBinding,
                                rootHandle: rootHandle,
                                depth: depth + 1,
                                connectDownToSibling: idx < reply.replies.count - 1
                            )
                            .padding(.leading, depth == 0 ? 0 : (depth < 3 ? 22 : 12))
                        }
                        if reply.replies.count >= 4 {
                            Button {
                                withAnimation(.easeInOut(duration: 0.2)) {
                                    expandedReplyIds.remove(reply.id)
                                }
                            } label: {
                                HStack(spacing: 7) {
                                    RoundedRectangle(cornerRadius: 1).fill(palette.borderStrong).frame(width: 18, height: 1.5)
                                    Text("Hide replies")
                                        .font(.system(size: 12.5, weight: .semibold))
                                        .foregroundColor(palette.inkMuted)
                                    Image(systemName: "chevron.down")
                                        .font(.system(size: 10, weight: .bold))
                                        .foregroundColor(palette.inkMuted)
                                        .rotationEffect(.degrees(180))
                                }
                                .padding(.leading, 50)
                                .padding(.top, 4)
                                .padding(.bottom, 4)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .transition(.opacity.combined(with: .move(edge: .top)))
                }
            }
        )
    }

    private func replyAncestorIds(in list: [PulseReplyItem], targetId: String) -> [String]? {
        for item in list {
            if item.id == targetId { return [] }
            if !item.replies.isEmpty, let sub = replyAncestorIds(in: item.replies, targetId: targetId) {
                return [item.id] + sub
            }
        }
        return nil
    }

    private func mutateReply(in list: inout [PulseReplyItem], id: String, transform: (inout PulseReplyItem) -> Void) {
        for i in list.indices {
            if list[i].id == id {
                transform(&list[i])
                return
            }
            if !list[i].replies.isEmpty {
                mutateReply(in: &list[i].replies, id: id, transform: transform)
            }
        }
    }

    private func countAllReplies(_ list: [PulseReplyItem]) -> Int {
        list.reduce(0) { $0 + 1 + countAllReplies($1.replies) }
    }

    @discardableResult
    private func removeReply(in list: inout [PulseReplyItem], id: String) -> Int {
        var removed = 0
        var next: [PulseReplyItem] = []
        for var item in list {
            if item.id == id {
                removed += 1 + countAllReplies(item.replies)
            } else {
                if !item.replies.isEmpty {
                    removed += removeReply(in: &item.replies, id: id)
                }
                next.append(item)
            }
        }
        list = next
        return removed
    }
}
