import SwiftUI

/// Kruz Creator Studio: Account Analytics (`fetch_my_analytics`), Post Market explorer,
/// Creator Academy, and Content Rewards / Subscriptions status.
struct CreatorStudioView: View {
    let palette: KruzPalette
    let currentTier: SubscriptionTier
    let posts: [PulsePostItem]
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
    @State private var range = "28D"
    @State private var remoteTotals: [String: Any]? = nil
    @State private var remoteDeltas: [String: Any]? = nil
    @State private var remoteBreakdown: [String: Any]? = nil
    @State private var topPosts: [TopPostAnalyticsItem] = []
    @State private var seriesPoints: [Double] = []
    @State private var loading = false

    init(
        palette: KruzPalette,
        currentTier: SubscriptionTier,
        posts: [PulsePostItem],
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
        self.posts = posts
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

    private var viewsCount: Int {
        if let rt = remoteTotals {
            return intVal(rt, "impressions", fallback: intVal(rt, "views"))
        }
        return posts.reduce(0) { $0 + $1.views }
    }
    private var likesCount: Int { remoteTotals != nil ? intVal(remoteTotals, "likes") : posts.reduce(0) { $0 + $1.likes } }
    private var repliesCount: Int { remoteTotals != nil ? intVal(remoteTotals, "replies") : posts.reduce(0) { $0 + $1.replies.count } }
    private var repostsCount: Int { remoteTotals != nil ? intVal(remoteTotals, "reposts") : posts.reduce(0) { $0 + $1.reposts } }
    private var bookmarksCount: Int { remoteTotals != nil ? intVal(remoteTotals, "bookmarks") : posts.reduce(0) { $0 + $1.bookmarks } }
    private var profileVisitsCount: Int { intVal(remoteTotals, "profile_visits") }
    private var newFollowersCount: Int { intVal(remoteTotals, "new_followers") }
    private var detailExpandsCount: Int { intVal(remoteTotals, "detail_expands") }
    private var linkClicksCount: Int { intVal(remoteTotals, "link_clicks") }
    private var engagementsTotal: Int {
        let fallback = likesCount + repliesCount + repostsCount + bookmarksCount + detailExpandsCount + profileVisitsCount + linkClicksCount
        return remoteTotals != nil ? intVal(remoteTotals, "engagements", fallback: fallback) : fallback
    }
    private var engagementRate: Double {
        guard viewsCount > 0 else { return 0 }
        return Double(engagementsTotal) * 100.0 / Double(viewsCount)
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
                ForEach(["7D", "28D", "90D"], id: \.self) { r in
                    Button(r) { range = r }
                        .font(.system(size: 12, weight: range == r ? .bold : .medium))
                        .foregroundColor(range == r ? palette.btnSolidInk : palette.inkSecondary)
                        .padding(.horizontal, 10).padding(.vertical, 5)
                        .background(Capsule().fill(range == r ? palette.btnSolidBg : palette.bgCard))
                }
            }

            LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 10)], spacing: 10) {
                metricCard("Impressions", "\(viewsCount)", deltaKey: "impressions")
                metricCard("Engagement", String(format: "%.1f%%", engagementRate), deltaKey: "engagement_rate")
                metricCard("Profile visits", "\(profileVisitsCount)", deltaKey: "profile_visits")
                metricCard("New followers", "\(newFollowersCount)", deltaKey: "new_followers")
                metricCard("Detail expands", "\(detailExpandsCount)", deltaKey: "detail_expands")
                metricCard("Link clicks", "\(linkClicksCount)", deltaKey: "link_clicks")
            }

            if seriesPoints.count >= 2 {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Impressions trend")
                        .font(.system(size: 13, weight: .bold))
                        .foregroundColor(palette.inkMuted)
                    GeometryReader { geo in
                        let maxV = max(1, seriesPoints.max() ?? 1)
                        HStack(alignment: .bottom, spacing: 6) {
                            ForEach(Array(seriesPoints.enumerated()), id: \.offset) { _, val in
                                RoundedRectangle(cornerRadius: 4)
                                    .fill(val > 0 ? palette.brand : palette.bgCard)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: max(4, geo.size.height * CGFloat(val / maxV)))
                            }
                        }
                    }
                    .frame(height: 110)
                }
                .padding(14)
                .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
            }

            VStack(alignment: .leading, spacing: 10) {
                Text("Engagement breakdown")
                    .font(.system(size: 13.5, weight: .bold))
                    .foregroundColor(palette.inkPrimary)
                let maxBar = max(1, max(likesCount, max(repliesCount, max(repostsCount, max(bookmarksCount, detailExpandsCount)))))
                breakdownRow("Likes", likesCount, maxBar)
                breakdownRow("Replies", repliesCount, maxBar)
                breakdownRow("Reposts", repostsCount, maxBar)
                breakdownRow("Bookmarks", bookmarksCount, maxBar)
                breakdownRow("Detail expands", detailExpandsCount, maxBar)
            }
            .padding(14)
            .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))

            if let bd = remoteBreakdown {
                HStack(spacing: 10) {
                    mixChip("Pulse", intVal(bd, "pulse"))
                    mixChip("Squads", intVal(bd, "squad"))
                    mixChip("Reels", intVal(bd, "reel"))
                }
            }

            VStack(alignment: .leading, spacing: 10) {
                Text("Top posts")
                    .font(.system(size: 14, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                if topPosts.isEmpty {
                    Text("No posts in this period yet.")
                        .font(.system(size: 13))
                        .foregroundColor(palette.inkMuted)
                        .padding(.vertical, 8)
                } else {
                    ForEach(topPosts) { tp in
                        Button {
                            dismiss()
                            onOpenPostAnalytics?(tp.id)
                        } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    Text(tp.kind.uppercased())
                                        .font(.system(size: 10, weight: .heavy))
                                        .foregroundColor(palette.brand)
                                        .padding(.horizontal, 7)
                                        .padding(.vertical, 2)
                                        .background(Capsule().fill(palette.brand.opacity(0.12)))
                                    Spacer()
                                    Text("\(tp.views) views")
                                        .font(.system(size: 12, weight: .bold))
                                        .foregroundColor(palette.inkPrimary)
                                }
                                Text((tp.title?.isEmpty == false ? tp.title : nil) ?? (tp.body.isEmpty ? "Post" : tp.body))
                                    .font(.system(size: 13.5, weight: .semibold))
                                    .foregroundColor(palette.inkPrimary)
                                    .lineLimit(2)
                                    .multilineTextAlignment(.leading)
                                HStack(spacing: 14) {
                                    Text("\(tp.likes) likes")
                                    Text("\(tp.replies) replies")
                                    Text("\(tp.reposts) reposts")
                                    Text("\(tp.bookmarks) saved")
                                }
                                .font(.system(size: 11.5))
                                .foregroundColor(palette.inkMuted)
                            }
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                        }
                        .buttonStyle(.plain)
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
                                Text("\(asset.ticker) · @\(asset.authorHandle)")
                                    .font(.system(size: 14, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                                Text(asset.postSnippet)
                                    .font(.system(size: 12.5))
                                    .foregroundColor(palette.inkSecondary)
                                    .lineLimit(1)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 2) {
                                Text(String(format: "%.2f KZ", asset.spotPriceKz))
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
                if let deltaKey, let rawDelta = remoteDeltas?[deltaKey] {
                    let pct: Double = (rawDelta as? Double) ?? ((rawDelta as? NSNumber)?.doubleValue ?? 0)
                    let pos = pct >= 0
                    Text(String(format: "%+.0f%%", pct))
                        .font(.system(size: 10.5, weight: .bold))
                        .foregroundColor(pos ? palette.emerald : palette.crimson)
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
        defer { loading = false }
        if let res = await KruzBackendClient.shared.fetchMyAnalytics(range: range) {
            remoteTotals = (res["totals"] as? [String: Any]) ?? res
            remoteDeltas = res["deltas"] as? [String: Any]
            remoteBreakdown = res["content_breakdown"] as? [String: Any]
            if let arr = res["series"] as? [[String: Any]] {
                seriesPoints = arr.map {
                    let imp = doubleVal($0, "impressions", fallback: doubleVal($0, "views"))
                    return imp
                }
            } else {
                seriesPoints = []
            }
            if let tpArr = res["top_posts"] as? [[String: Any]] {
                topPosts = tpArr.compactMap { row in
                    guard let id = row["id"] as? String else { return nil }
                    return TopPostAnalyticsItem(
                        id: id,
                        kind: (row["kind"] as? String) ?? "pulse",
                        title: row["title"] as? String,
                        body: (row["body"] as? String) ?? "",
                        views: intVal(row, "views", fallback: intVal(row, "impressions")),
                        likes: intVal(row, "likes"),
                        replies: intVal(row, "replies"),
                        reposts: intVal(row, "reposts"),
                        bookmarks: intVal(row, "bookmarks"),
                        engagements: intVal(row, "engagements"),
                        createdAt: (row["created_at"] as? String) ?? ""
                    )
                }
            } else {
                topPosts = []
            }
        }
    }
}
