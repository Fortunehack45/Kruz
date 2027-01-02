import SwiftUI

/// Kruz Creator Studio: Account Analytics (`fetch_my_analytics`), Post Market explorer,
/// Creator Academy, and Content Rewards / Subscriptions status.
struct CreatorStudioView: View {
    let palette: KruzPalette
    let currentTier: SubscriptionTier
    var currentProfile: KruzUserProfile? = nil
    let posts: [PulsePostItem]
    var squads: [SquadThreadItem] = []
    var communities: [CommunityItem] = []
    var reels: [ReelCardItem] = []
    let followersCount: Int
    @Binding var marketAssets: [PostMarketAssetItem]
    @Binding var kzBalance: Double
    @Binding var drafts: [PostDraftItem]
    @Binding var scheduledPosts: [ScheduledPostItem]
    var draftRemindersEnabled: Bool = true
    let monetizationStatus: MonetizationStatusModel
    let onOpenWallet: () -> Void
    let onOpenPremium: () -> Void
    let onOpenMarketAsset: (PostMarketAssetItem) -> Void
    var onEditDraft: (PostDraftItem) -> Void = { _ in }
    var onEditScheduled: (ScheduledPostItem) -> Void = { _ in }
    var onOpenPostAnalytics: ((String) -> Void)? = nil
    var onRefreshHydration: () -> Void = {}
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @Environment(\.kruzLayoutMode) private var layoutMode

    @State private var section = "analytics" // "analytics" | "drafts" | "market" | "academy" | "payouts"
    @State private var containerWidth: CGFloat = 0
    @State private var range = "28D"
    @State private var analyticsMetric = "impressions"
    @State private var remoteTotals: [String: Any]? = nil
    @State private var remoteDeltas: [String: Any]? = nil
    @State private var remoteBreakdown: [String: Any]? = nil
    @State private var topPosts: [TopPostAnalyticsItem] = []
    @State private var seriesPoints: [Double] = []
    @State private var seriesLabels: [String] = []
    @State private var seriesRows: [[String: Any]] = []
    @State private var loading = false
    @State private var analyticsError: String? = nil

    init(
        palette: KruzPalette,
        currentTier: SubscriptionTier,
        currentProfile: KruzUserProfile? = nil,
        posts: [PulsePostItem],
        squads: [SquadThreadItem] = [],
        communities: [CommunityItem] = [],
        reels: [ReelCardItem] = [],
        followersCount: Int,
        marketAssets: Binding<[PostMarketAssetItem]>,
        kzBalance: Binding<Double>,
        drafts: Binding<[PostDraftItem]> = .constant([]),
        scheduledPosts: Binding<[ScheduledPostItem]> = .constant([]),
        draftRemindersEnabled: Bool = true,
        monetizationStatus: MonetizationStatusModel,
        onOpenWallet: @escaping () -> Void,
        onOpenPremium: @escaping () -> Void,
        onOpenMarketAsset: @escaping (PostMarketAssetItem) -> Void,
        onEditDraft: @escaping (PostDraftItem) -> Void = { _ in },
        onEditScheduled: @escaping (ScheduledPostItem) -> Void = { _ in },
        onOpenPostAnalytics: ((String) -> Void)? = nil,
        onRefreshHydration: @escaping () -> Void = {},
        onToast: @escaping (String) -> Void
    ) {
        self.palette = palette
        self.currentTier = currentTier
        self.currentProfile = currentProfile
        self.posts = posts
        self.squads = squads
        self.communities = communities
        self.reels = reels
        self.followersCount = followersCount
        self._marketAssets = marketAssets
        self._kzBalance = kzBalance
        self._drafts = drafts
        self._scheduledPosts = scheduledPosts
        self.draftRemindersEnabled = draftRemindersEnabled
        self.monetizationStatus = monetizationStatus
        self.onOpenWallet = onOpenWallet
        self.onOpenPremium = onOpenPremium
        self.onOpenMarketAsset = onOpenMarketAsset
        self.onEditDraft = onEditDraft
        self.onEditScheduled = onEditScheduled
        self.onOpenPostAnalytics = onOpenPostAnalytics
        self.onRefreshHydration = onRefreshHydration
        self.onToast = onToast
    }

    private func intVal(_ dict: [String: Any]?, _ key: String, fallback: Int = 0) -> Int {
        guard let v = dict?[key] else { return fallback }
        if let i = v as? Int { return i }
        if let d = v as? Double { return Int(d) }
        if let n = v as? NSNumber { return n.intValue }
        if let s = v as? String, let i = Int(s) { return i }
        return fallback
    }

    private func doubleVal(_ dict: [String: Any]?, _ key: String, fallback: Double = 0) -> Double {
        guard let v = dict?[key] else { return fallback }
        if let d = v as? Double { return d }
        if let i = v as? Int { return Double(i) }
        if let n = v as? NSNumber { return n.doubleValue }
        if let s = v as? String, let d = Double(s) { return d }
        return fallback
    }

    private var selfHandleClean: String {
        (currentProfile?.handle ?? "").trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).lowercased()
    }
    private var myPosts: [PulsePostItem] {
        guard !selfHandleClean.isEmpty else { return [] }
        return posts.filter { $0.handle.lowercased() == selfHandleClean }
    }
    private var mySquads: [SquadThreadItem] {
        guard !selfHandleClean.isEmpty else { return [] }
        return squads.filter { $0.author.lowercased() == selfHandleClean }
    }
    private var myReels: [ReelCardItem] {
        guard !selfHandleClean.isEmpty else { return [] }
        return reels.filter { $0.creatorHandle.lowercased() == selfHandleClean }
    }

    private var viewsCount: Int {
        if let rt = remoteTotals {
            return intVal(rt, "impressions", fallback: intVal(rt, "views"))
        }
        return myPosts.reduce(0) { $0 + $1.views } + mySquads.reduce(0) { $0 + $1.views } + myReels.reduce(0) { $0 + $1.views }
    }
    private var likesCount: Int {
        remoteTotals != nil ? intVal(remoteTotals, "likes")
            : myPosts.reduce(0) { $0 + $1.likes } + mySquads.reduce(0) { $0 + max(0, $1.score) } + myReels.reduce(0) { $0 + $1.likes }
    }
    private var repliesCount: Int {
        remoteTotals != nil ? intVal(remoteTotals, "replies")
            : myPosts.reduce(0) { $0 + $1.replies.count } + mySquads.reduce(0) { $0 + $1.commentCount } + myReels.reduce(0) { $0 + $1.commentCount }
    }
    private var repostsCount: Int {
        remoteTotals != nil ? intVal(remoteTotals, "reposts")
            : myPosts.reduce(0) { $0 + $1.reposts } + mySquads.reduce(0) { $0 + $1.reposts } + myReels.reduce(0) { $0 + $1.shares }
    }
    private var bookmarksCount: Int { remoteTotals != nil ? intVal(remoteTotals, "bookmarks") : myPosts.reduce(0) { $0 + $1.bookmarks } }
    private var profileVisitsCount: Int { intVal(remoteTotals, "profile_visits") }
    private var newFollowersCount: Int { intVal(remoteTotals, "new_followers") }
    private var detailExpandsCount: Int { intVal(remoteTotals, "detail_expands") }
    private var linkClicksCount: Int { intVal(remoteTotals, "link_clicks") }
    private var engagementsTotal: Int {
        let fallback = likesCount + repliesCount + repostsCount + bookmarksCount + detailExpandsCount + linkClicksCount
        return remoteTotals != nil ? intVal(remoteTotals, "engagements", fallback: fallback) : fallback
    }
    private var engagementRate: Double {
        if let rt = remoteTotals, rt["engagement_rate"] != nil {
            return doubleVal(rt, "engagement_rate")
        }
        guard viewsCount > 0 else { return 0 }
        return Double(engagementsTotal) * 100.0 / Double(viewsCount)
    }

    private var activeSeriesValues: [Double] {
        guard !seriesRows.isEmpty else { return seriesPoints }
        switch analyticsMetric {
        case "engagements": return seriesRows.map { doubleVal($0, "engagements") }
        case "visits": return seriesRows.map { doubleVal($0, "profile_visits") }
        case "followers": return seriesRows.map { doubleVal($0, "new_followers") }
        case "likes": return seriesRows.map { doubleVal($0, "likes") }
        case "replies": return seriesRows.map { doubleVal($0, "replies") }
        case "reposts": return seriesRows.map { doubleVal($0, "reposts") }
        case "bookmarks": return seriesRows.map { doubleVal($0, "bookmarks") }
        default: return seriesRows.map { doubleVal($0, "impressions", fallback: doubleVal($0, "views")) }
        }
    }

    private var activeSeriesLabel: String {
        switch analyticsMetric {
        case "engagements": return "Engagements"
        case "visits": return "Profile visits"
        case "followers": return "New followers"
        case "likes": return "Likes & upvotes"
        case "replies": return "Replies"
        case "reposts": return "Reposts"
        case "bookmarks": return "Saves"
        default: return "Impressions"
        }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("Studio section", selection: $section) {
                    Text("Analytics").tag("analytics")
                    Text("Drafts").tag("drafts")
                    Text("Market").tag("market")
                    Text("Payouts").tag("payouts")
                    Text("Academy").tag("academy")
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)

                if section == "drafts" {
                    DraftsScheduledView(
                        palette: palette,
                        drafts: $drafts,
                        scheduledPosts: $scheduledPosts,
                        draftRemindersEnabled: draftRemindersEnabled,
                        currentProfile: currentProfile,
                        communities: communities,
                        onEditDraft: { draft in
                            dismiss()
                            onEditDraft(draft)
                        },
                        onEditScheduled: { sched in
                            dismiss()
                            onEditScheduled(sched)
                        },
                        onRefresh: onRefreshHydration,
                        onToast: onToast
                    )
                } else {
                    ScrollView {
                        if section == "analytics" {
                            analyticsSection
                        } else if section == "market" {
                            marketSection
                        } else if section == "payouts" {
                            payoutsSection
                        } else {
                            academySection
                        }
                    }
                }
            }
            .background(palette.bgCanvas)
            .onGeometryChange(for: CGFloat.self) { proxy in
                proxy.size.width
            } action: { w in
                if abs(containerWidth - w) > 1 { containerWidth = w }
            }
            .navigationTitle("Creator Studio")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
            .task(id: range) { await loadAnalytics() }
        }
    }

    private var analyticsSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("Performance (\(range))")
                    .font(.system(size: 16, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                Spacer()
                ForEach(["7D", "28D", "90D", "1Y"], id: \.self) { r in
                    Button(r) { range = r }
                        .font(.system(size: 12, weight: range == r ? .bold : .medium))
                        .foregroundColor(range == r ? palette.btnSolidInk : palette.inkSecondary)
                        .padding(.horizontal, 10).padding(.vertical, 5)
                        .background(Capsule().fill(range == r ? palette.btnSolidBg : palette.bgCard))
                }
            }

            if let err = analyticsError, remoteTotals == nil {
                HStack {
                    Text(err).font(.system(size: 12.5)).foregroundColor(palette.inkSecondary)
                    Spacer()
                    Button("Retry") { Task { await loadAnalytics() } }
                        .font(.system(size: 12.5, weight: .bold))
                        .foregroundColor(palette.brand)
                }
                .padding(12)
                .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))
            }

            LazyVGrid(columns: [GridItem(.adaptive(minimum: containerWidth >= 560 ? 180 : 145), spacing: 10)], spacing: 10) {
                metricCard("Impressions", "\(viewsCount)", deltaKey: "views_pct")
                metricCard("Engagement", String(format: "%.1f%%", engagementRate), deltaKey: "engagements_pct")
                metricCard("Profile visits", "\(profileVisitsCount)", deltaKey: "profile_visits_pct")
                metricCard("New followers", "\(newFollowersCount)", deltaKey: "new_followers_pct")
                metricCard("Detail expands", "\(detailExpandsCount)")
                metricCard("Link clicks", "\(linkClicksCount)")
            }

            if activeSeriesValues.count >= 2 {
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("\(activeSeriesLabel) trend")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundColor(palette.inkMuted)
                        Spacer()
                        if loading { ProgressView().scaleEffect(0.7).tint(palette.brand) }
                    }
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach([
                                ("impressions", "Impressions"),
                                ("engagements", "Engagements"),
                                ("visits", "Visits"),
                                ("followers", "Followers"),
                                ("likes", "Likes"),
                                ("replies", "Replies"),
                                ("reposts", "Reposts"),
                                ("bookmarks", "Saves"),
                            ], id: \.0) { id, lbl in
                                Button(lbl) { analyticsMetric = id }
                                    .font(.system(size: 11, weight: analyticsMetric == id ? .bold : .medium))
                                    .foregroundColor(analyticsMetric == id ? palette.inkPrimary : palette.inkMuted)
                                    .padding(.horizontal, 9).padding(.vertical, 4)
                                    .background(Capsule().fill(analyticsMetric == id ? palette.bgCard : Color.clear))
                            }
                        }
                    }
                    GeometryReader { geo in
                        let rawMax = activeSeriesValues.max() ?? 0
                        let hasPos = rawMax > 0
                        let maxV = hasPos ? rawMax : 1
                        HStack(alignment: .bottom, spacing: 6) {
                            ForEach(Array(activeSeriesValues.enumerated()), id: \.offset) { _, val in
                                RoundedRectangle(cornerRadius: 4)
                                    .fill(!hasPos || val <= 0 ? palette.bgCard : (val == rawMax ? palette.brand : palette.emerald.opacity(0.78)))
                                    .frame(maxWidth: .infinity)
                                    .frame(height: !hasPos || val <= 0 ? 4 : max(4, geo.size.height * CGFloat(val / maxV)))
                            }
                        }
                    }
                    .frame(height: 110)
                    if let first = seriesLabels.first, let last = seriesLabels.last {
                        HStack {
                            Text(first).font(.system(size: 10.5)).foregroundColor(palette.inkMuted)
                            Spacer()
                            if seriesLabels.count >= 3 {
                                Text(seriesLabels[seriesLabels.count / 2]).font(.system(size: 10.5)).foregroundColor(palette.inkMuted)
                                Spacer()
                            }
                            Text(last).font(.system(size: 10.5)).foregroundColor(palette.inkMuted)
                        }
                    }
                }
                .padding(14)
                .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
            }

            VStack(alignment: .leading, spacing: 10) {
                Text("Engagement breakdown")
                    .font(.system(size: 13.5, weight: .bold))
                    .foregroundColor(palette.inkPrimary)
                let maxBar = max(1, max(likesCount, max(repliesCount, max(repostsCount, max(bookmarksCount, detailExpandsCount)))))
                breakdownRow("Likes & upvotes", likesCount, maxBar)
                breakdownRow("Replies", repliesCount, maxBar)
                breakdownRow("Reposts", repostsCount, maxBar)
                breakdownRow("Bookmarks", bookmarksCount, maxBar)
                breakdownRow("Detail expands", detailExpandsCount, maxBar)
            }
            .padding(14)
            .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))

            if let bd = remoteBreakdown {
                HStack(spacing: 10) {
                    mixChip("Pulse", intVal(bd, "total_pulse_count", fallback: intVal(bd, "pulse_count")))
                    mixChip("Squads", intVal(bd, "total_squad_count", fallback: intVal(bd, "squad_count")))
                    mixChip("Reels", intVal(bd, "total_reel_count", fallback: intVal(bd, "reel_count")))
                }
            }

            VStack(alignment: .leading, spacing: 12) {
                Text("Top performing posts")
                    .font(.system(size: 15, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                if topPosts.isEmpty {
                    Text("No posts in this period yet.")
                        .font(.system(size: 13))
                        .foregroundColor(palette.inkMuted)
                        .padding(.vertical, 8)
                } else {
                    ForEach(topPosts) { tp in
                        let selfName = (currentProfile?.displayName.isEmpty == false ? currentProfile?.displayName : nil) ?? (currentProfile?.handle.isEmpty == false ? currentProfile?.handle : nil) ?? "You"
                        let selfHandle = currentProfile?.handle ?? ""
                        let selfInit = String(selfName.prefix(2)).uppercased()
                        VStack(spacing: 6) {
                            if tp.kind.lowercased() == "squad" {
                                let found = squads.first(where: { $0.id == tp.id })
                                let slug = found?.community ?? tp.communitySlug ?? "k/general"
                                let commAvatar = found?.communityAvatarUrl ?? tp.communityIconUrl ?? communities.first(where: { $0.slug.caseInsensitiveCompare(slug) == .orderedSame })?.avatarUrl
                                let titleVal = found?.title ?? (tp.title ?? "")
                                let bodyVal = found?.body ?? tp.body
                                let flairVal = found?.flair ?? (tp.flair ?? "")
                                let isAnon = found?.anonymousMask ?? tp.anonymousMask
                                let coverUrl = found?.effectiveMedia.first?.url ?? tp.mediaUrl
                                Button {
                                    dismiss()
                                    onOpenPostAnalytics?(tp.id)
                                } label: {
                                    VStack(alignment: .leading, spacing: 8) {
                                        HStack(spacing: 8) {
                                            KruzAvatar(initials: String(slug.replacingOccurrences(of: "k/", with: "").prefix(2)).uppercased(), colorHex: 0x2C2C32, avatarUrl: commAvatar, size: 24)
                                            Text("\(slug) · \(found?.timeAgo ?? String(tp.createdAt.prefix(10)))")
                                                .font(.system(size: 12.5, weight: .bold))
                                                .foregroundColor(palette.inkPrimary)
                                            Spacer()
                                        }
                                        HStack(spacing: 6) {
                                            if !isAnon {
                                                KruzAvatar(initials: selfInit, colorHex: 0x2E323B, avatarUrl: currentProfile?.avatarUrl, size: 18, isSquare: currentProfile?.isSquareAvatar ?? false)
                                            }
                                            Text("u/\(isAnon ? "Anonymous" : selfHandle)")
                                                .font(.system(size: 12.5, weight: .semibold))
                                                .foregroundColor(palette.inkSecondary)
                                            if !isAnon && currentTier != .free {
                                                KruzVerifiedBadge(size: 12, isOrg: currentTier.isOrg, isGov: currentTier.isGov, palette: palette)
                                            }
                                            if !flairVal.isEmpty {
                                                Text(flairVal)
                                                    .font(.system(size: 10.5, weight: .bold))
                                                    .foregroundColor(palette.inkSecondary)
                                                    .padding(.horizontal, 8).padding(.vertical, 2)
                                                    .background(Capsule().fill(palette.bgCard))
                                            }
                                        }
                                        if !titleVal.isEmpty {
                                            Text(titleVal)
                                                .font(.system(size: 16, weight: .bold))
                                                .foregroundColor(palette.inkPrimary)
                                                .multilineTextAlignment(.leading)
                                        }
                                        if !bodyVal.isEmpty {
                                            Text(bodyVal)
                                                .font(.system(size: 13.5))
                                                .foregroundColor(palette.inkSecondary)
                                                .lineLimit(3)
                                                .multilineTextAlignment(.leading)
                                        }
                                        if let coverUrl, !coverUrl.isEmpty {
                                            KruzMediaFrame(imageName: nil, urlString: coverUrl, isVideo: false)
                                        }
                                        HStack(spacing: 6) {
                                            Text("↑ \(KruzFormat.compactCount(found?.score ?? (tp.upvotes - tp.downvotes))) ↓")
                                                .font(.system(size: 12, weight: .bold)).monospacedDigit()
                                                .padding(.horizontal, 10).frame(height: 30)
                                                .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                                            HStack(spacing: 4) {
                                                Image(systemName: "bubble.left")
                                                Text(KruzFormat.compactCount(found?.commentCount ?? tp.replies)).monospacedDigit()
                                            }
                                            .font(.system(size: 12, weight: .semibold))
                                            .padding(.horizontal, 10).frame(height: 30)
                                            .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                                            HStack(spacing: 4) {
                                                KruzViewsBarsIcon(size: 12.5, color: palette.inkSecondary)
                                                Text(KruzFormat.compactCount(tp.views)).monospacedDigit()
                                            }
                                            .font(.system(size: 12, weight: .semibold))
                                            .padding(.horizontal, 9).frame(height: 30)
                                            .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                                            Spacer()
                                        }
                                        .foregroundColor(palette.inkSecondary)
                                    }
                                    .padding(14)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))
                                    .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.borderHairline, lineWidth: 1))
                                }
                                .buttonStyle(.plain)
                            } else if tp.kind.lowercased() == "reel" {
                                let found = reels.first(where: { $0.id == tp.id })
                                let cover = found?.thumbnailUrl ?? found?.posterUrl ?? tp.mediaUrl
                                let cap = found?.caption ?? tp.body
                                let snd = found?.soundTitle ?? tp.soundTitle ?? "Original audio"
                                Button {
                                    dismiss()
                                    onOpenPostAnalytics?(tp.id)
                                } label: {
                                    ZStack(alignment: .bottomLeading) {
                                        Color(hex: 0x141418)
                                        if let cover, !cover.isEmpty, let u = URL(string: cover) {
                                            AsyncImage(url: u) { img in
                                                img.resizable().scaledToFill()
                                            } placeholder: { Color(hex: 0x141418) }
                                        }
                                        LinearGradient(colors: [.black.opacity(0.28), .clear, .black.opacity(0.84)], startPoint: .top, endPoint: .bottom)
                                        VStack {
                                            HStack {
                                                Text(found?.badge ?? "REEL")
                                                    .font(.system(size: 10, weight: .heavy))
                                                    .foregroundColor(.white)
                                                    .padding(.horizontal, 8).padding(.vertical, 3)
                                                    .background(Capsule().fill(Color.black.opacity(0.68)))
                                                Spacer()
                                            }
                                            Spacer()
                                        }
                                        .padding(12)
                                        VStack(alignment: .leading, spacing: 6) {
                                            HStack(spacing: 7) {
                                                KruzAvatar(initials: selfInit, colorHex: 0x2E323B, avatarUrl: currentProfile?.avatarUrl, size: 28, isSquare: currentProfile?.isSquareAvatar ?? false)
                                                Text(selfName).font(.system(size: 13.5, weight: .bold)).foregroundColor(.white)
                                                if currentTier != .free {
                                                    KruzVerifiedBadge(size: 12, isOrg: currentTier.isOrg, isGov: currentTier.isGov, palette: palette)
                                                }
                                                Text("@\(selfHandle)").font(.system(size: 11.5)).foregroundColor(.white.opacity(0.78))
                                            }
                                            if !cap.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                                                Text(cap).font(.system(size: 13)).foregroundColor(.white.opacity(0.95)).lineLimit(2).multilineTextAlignment(.leading)
                                            }
                                            Label(snd, systemImage: "music.note")
                                                .font(.system(size: 11, weight: .semibold)).foregroundColor(.white)
                                                .padding(.horizontal, 9).padding(.vertical, 4)
                                                .background(Capsule().fill(Color.black.opacity(0.6)))
                                        }
                                        .padding(.leading, 14).padding(.trailing, 64).padding(.bottom, 14)
                                        VStack(spacing: 10) {
                                            VStack(spacing: 2) {
                                                Image(systemName: "heart.fill").font(.system(size: 20)).foregroundColor(.white)
                                                Text(KruzFormat.compactCount(found?.likes ?? tp.likes)).font(.system(size: 10.5, weight: .bold)).monospacedDigit().foregroundColor(.white)
                                            }
                                            VStack(spacing: 2) {
                                                Image(systemName: "ellipsis.bubble.fill").font(.system(size: 19)).foregroundColor(.white)
                                                Text(KruzFormat.compactCount(found?.commentCount ?? tp.replies)).font(.system(size: 10.5, weight: .bold)).monospacedDigit().foregroundColor(.white)
                                            }
                                            VStack(spacing: 2) {
                                                KruzViewsBarsIcon(size: 15, color: .white.opacity(0.92))
                                                Text(KruzFormat.compactCount(tp.views)).font(.system(size: 10.5, weight: .bold)).monospacedDigit().foregroundColor(.white.opacity(0.92))
                                            }
                                        }
                                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                                        .padding(.trailing, 12).padding(.bottom, 14)
                                    }
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 270)
                                    .clipShape(RoundedRectangle(cornerRadius: 20))
                                    .overlay(RoundedRectangle(cornerRadius: 20).stroke(Color.white.opacity(0.08), lineWidth: 1))
                                }
                                .buttonStyle(.plain)
                            } else {
                                let found = posts.first(where: { $0.id == tp.id })
                                let pulse = found ?? PulsePostItem(
                                    id: tp.id,
                                    authorId: currentProfile?.id ?? "",
                                    authorName: selfName,
                                    handle: selfHandle,
                                    campus: tp.campus ?? (currentProfile?.campus ?? "ALL"),
                                    initials: selfInit,
                                    avatarUrl: currentProfile?.avatarUrl,
                                    isSquareAvatar: currentProfile?.isSquareAvatar ?? false,
                                    accentHex: 0x2E323B,
                                    verified: currentTier != .free,
                                    isOrg: currentTier.isOrg,
                                    isGov: currentTier.isGov,
                                    affiliatedOrg: currentProfile?.affiliatedOrg,
                                    affiliatedOrgAvatarUrl: currentProfile?.affiliatedOrgAvatarUrl,
                                    timeAgo: String(tp.createdAt.prefix(10)),
                                    timestampFull: tp.createdAt,
                                    createdAtIso: tp.createdAt,
                                    category: "for-you",
                                    body: tp.body,
                                    mediaItems: tp.mediaItems,
                                    edited: tp.editedAt != nil,
                                    views: tp.views,
                                    likes: tp.likes,
                                    reposts: tp.reposts,
                                    bookmarks: tp.bookmarks,
                                    editedAt: tp.editedAt,
                                    editCount: tp.editCount
                                )
                                KruzPulsePostCard(
                                    palette: palette,
                                    post: pulse,
                                    viewCountOverride: tp.views,
                                    currentUserHandle: selfHandle,
                                    onOpenPost: { _ in dismiss(); onOpenPostAnalytics?(tp.id) },
                                    onOpenPostAnalytics: { pid in dismiss(); onOpenPostAnalytics?(pid) }
                                )
                                .padding(.horizontal, -14)
                            }

                            Button {
                                dismiss()
                                onOpenPostAnalytics?(tp.id)
                            } label: {
                                HStack {
                                    Text("\(KruzFormat.compactCount(tp.views)) views · \(KruzFormat.compactCount(tp.engagements)) eng (\(String(format: "%.1f%%", tp.engagementRate)))")
                                        .font(.system(size: 12, weight: .semibold))
                                        .monospacedDigit()
                                        .foregroundColor(palette.inkMuted)
                                    Spacer()
                                    HStack(spacing: 4) {
                                        KruzViewsBarsIcon(size: 12, color: palette.brand)
                                        Text("View stats")
                                            .font(.system(size: 11.5, weight: .bold))
                                            .foregroundColor(palette.brand)
                                    }
                                    .padding(.horizontal, 10).padding(.vertical, 4)
                                    .background(Capsule().fill(palette.brand.opacity(0.12)))
                                }
                                .padding(.horizontal, 12).padding(.vertical, 8)
                                .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))
                                .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.borderHairline, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }
        .padding(16)
    }

    private var marketSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            if marketAssets.isEmpty {
                Text("No live Post Market assets yet.")
                    .font(.system(size: 13.5))
                    .foregroundColor(palette.inkMuted)
                    .padding(24)
            } else {
                ForEach(marketAssets) { asset in
                    Button { onOpenMarketAsset(asset) } label: {
                        HStack(spacing: 12) {
                            KruzAvatar(initials: asset.authorInitials, colorHex: asset.authorColorHex, avatarUrl: asset.authorAvatarUrl, size: 40, isSquare: asset.authorIsSquare)
                            VStack(alignment: .leading, spacing: 2) {
                                HStack(spacing: 4) {
                                    Text(asset.authorName.isEmpty ? asset.authorHandle : asset.authorName)
                                        .font(.system(size: 14, weight: .bold))
                                        .foregroundColor(palette.inkPrimary)
                                    if asset.authorTier.isVerified {
                                        KruzVerifiedBadge(size: 12, isOrg: asset.authorTier.isOrg, isGov: asset.authorTier.isGov, palette: palette)
                                    }
                                    Text("@\(asset.authorHandle)")
                                        .font(.system(size: 12))
                                        .foregroundColor(palette.inkMuted)
                                        .lineLimit(1)
                                }
                                Text(asset.postSnippet.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "Media post" : asset.postSnippet)
                                    .font(.system(size: 12.5))
                                    .foregroundColor(palette.inkSecondary)
                                    .lineLimit(1)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 2) {
                                Text(String(format: "%.2f KZ", 1.0 + 0.04 * max(0, asset.sharesSupply)))
                                    .font(.system(size: 13.5, weight: .heavy))
                                    .foregroundColor(palette.inkPrimary)
                                Text("\(asset.holders) holders")
                                    .font(.system(size: 11))
                                    .foregroundColor(palette.inkMuted)
                            }
                        }
                        .padding(12)
                        .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .padding(16)
    }

    private var payoutsSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 6) {
                Text("Content Rewards & Creator Tips")
                    .font(.system(size: 16, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                Text("Quality score: \(monetizationStatus.currentCycleQualityScore) · Estimated pool share: ₦\(String(format: "%.2f", Double(monetizationStatus.estimatedCycleKobo) / 100.0))")
                    .font(.system(size: 13))
                    .foregroundColor(palette.inkSecondary)
                HStack(spacing: 10) {
                    Button("Open Wallet") {
                        dismiss()
                        onOpenWallet()
                    }
                    .font(.system(size: 13, weight: .bold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 9)
                    .background(Capsule().fill(palette.brand))

                    if !currentTier.isVerified {
                        Button("Get Verified") {
                            dismiss()
                            onOpenPremium()
                        }
                        .font(.system(size: 13, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 9)
                        .background(Capsule().fill(palette.bgCard))
                    }
                }
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
        }
        .padding(16)
    }

    private var academySection: some View {
        VStack(alignment: .leading, spacing: 12) {
            academyCard("Hook, Story & Payoff", "Lead with one sharp campus claim, keep spacing airy, and end with a question.")
            academyCard("Post Market KZ Curve", "Every post runs on an Exes-style bonding curve with a 0.10 KZ floor.")
            academyCard("Verified Creator Tiers", "Unlock 95% creator tips, subscriber-only drops, and bi-weekly content rewards.")
        }
        .padding(16)
    }

    private func metricCard(_ label: String, _ value: String, deltaKey: String? = nil) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(label).font(.system(size: 12)).foregroundColor(palette.inkMuted).lineLimit(1)
                Spacer()
                if let deltaKey, let rawDelta = remoteDeltas?[deltaKey], !(rawDelta is NSNull) {
                    let pct: Double? = (rawDelta as? Double) ?? (rawDelta as? NSNumber)?.doubleValue
                    if let pct {
                        let pos = pct >= 0
                        Text(String(format: "%+.0f%%", pct))
                            .font(.system(size: 10.5, weight: .bold))
                            .foregroundColor(pos ? palette.emerald : palette.crimson)
                    }
                }
            }
            Text(value).font(.system(size: 22, weight: .heavy)).foregroundColor(palette.inkPrimary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
    }

    private func breakdownRow(_ label: String, _ count: Int, _ maxCount: Int) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(label).font(.system(size: 12.5)).foregroundColor(palette.inkSecondary)
                Spacer()
                Text("\(count)").font(.system(size: 12.5, weight: .bold)).foregroundColor(palette.inkPrimary)
            }
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Capsule().fill(palette.bgCard)
                    Capsule()
                        .fill(palette.brand)
                        .frame(width: max(0, geo.size.width * CGFloat(count) / CGFloat(max(1, maxCount))))
                }
            }
            .frame(height: 6)
        }
    }

    private func mixChip(_ label: String, _ count: Int) -> some View {
        VStack(spacing: 2) {
            Text("\(count)").font(.system(size: 16, weight: .heavy)).foregroundColor(palette.inkPrimary)
            Text(label).font(.system(size: 11)).foregroundColor(palette.inkMuted)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 10)
        .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))
    }

    private func academyCard(_ title: String, _ body: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
            Text(body).font(.system(size: 13)).foregroundColor(palette.inkSecondary)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
    }

    private func loadAnalytics() async {
        guard KruzBackendClient.shared.isSignedIn else { return }
        loading = true
        analyticsError = nil
        defer { loading = false }
        if let res = await KruzBackendClient.shared.fetchMyAnalytics(range: range) {
            remoteTotals = (res["totals"] as? [String: Any]) ?? res
            remoteDeltas = res["deltas"] as? [String: Any]
            remoteBreakdown = res["content_breakdown"] as? [String: Any]
            if let arr = res["series"] as? [[String: Any]] {
                seriesRows = arr
                seriesLabels = arr.map { ($0["label"] as? String) ?? "" }
                seriesPoints = arr.map { doubleVal($0, "impressions", fallback: doubleVal($0, "views")) }
            } else {
                seriesRows = []
                seriesLabels = []
                seriesPoints = []
            }
            if let tpArr = res["top_posts"] as? [[String: Any]] {
                topPosts = tpArr.compactMap { row in
                    guard let id = row["id"] as? String else { return nil }
                    let mArr = row["media_json"] as? [[String: Any]] ?? []
                    let parsedMedia: [PostMediaItem] = mArr.compactMap { mo in
                        guard let u = (mo["url"] as? String) ?? (mo["thumbnail_url"] as? String), !u.isEmpty else { return nil }
                        let t = ((mo["type"] as? String) ?? "").lowercased()
                        return PostMediaItem(imageName: "", url: u, isVideo: t == "video")
                    }
                    let fallbackUrl = row["media_url"] as? String
                    return TopPostAnalyticsItem(
                        id: id,
                        kind: ((row["kind"] as? String) ?? "pulse").lowercased(),
                        title: row["title"] as? String,
                        body: (row["body"] as? String) ?? "",
                        views: intVal(row, "views", fallback: intVal(row, "impressions")),
                        likes: intVal(row, "likes"),
                        replies: intVal(row, "replies"),
                        reposts: intVal(row, "reposts"),
                        bookmarks: intVal(row, "bookmarks"),
                        engagements: intVal(row, "engagements"),
                        engagementRate: doubleVal(row, "engagement_rate"),
                        createdAt: (row["created_at"] as? String) ?? "",
                        communitySlug: row["community_slug"] as? String,
                        communityIconUrl: row["community_icon_url"] as? String,
                        flair: row["flair"] as? String,
                        flairColor: row["flair_color"] as? String,
                        flairTextColor: row["flair_text_color"] as? String,
                        soundTitle: row["sound_title"] as? String,
                        campus: row["campus"] as? String,
                        anonymousMask: (row["anonymous_mask"] as? Bool) ?? false,
                        upvotes: intVal(row, "upvotes_count"),
                        downvotes: intVal(row, "downvotes_count"),
                        mediaUrl: fallbackUrl,
                        mediaItems: parsedMedia.isEmpty ? (fallbackUrl.map { [PostMediaItem(imageName: "", url: $0, isVideo: false)] } ?? []) : parsedMedia,
                        editedAt: row["edited_at"] as? String,
                        editCount: intVal(row, "edit_count")
                    )
                }
            } else {
                topPosts = []
            }
        } else if remoteTotals == nil {
            analyticsError = "Could not load analytics right now."
        }
    }
}
