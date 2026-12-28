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
    let monetizationStatus: MonetizationStatusModel
    let onOpenWallet: () -> Void
    let onOpenPremium: () -> Void
    let onOpenMarketAsset: (PostMarketAssetItem) -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @Environment(\.kruzLayoutMode) private var layoutMode

    @State private var section = "analytics" // "analytics" | "market" | "academy" | "payouts"
    @State private var range = "28D"
    @State private var remoteTotals: [String: Any]? = nil
    @State private var seriesPoints: [Double] = []
    @State private var loading = false

    private var viewsCount: Int { (remoteTotals?["views"] as? Int) ?? posts.reduce(0) { $0 + $1.views } }
    private var likesCount: Int { (remoteTotals?["likes"] as? Int) ?? posts.reduce(0) { $0 + $1.likes } }
    private var repliesCount: Int { (remoteTotals?["replies"] as? Int) ?? posts.reduce(0) { $0 + $1.replies.count } }
    private var repostsCount: Int { (remoteTotals?["reposts"] as? Int) ?? posts.reduce(0) { $0 + $1.reposts } }
    private var engagementRate: Double {
        guard viewsCount > 0 else { return 0 }
        return Double(likesCount + repliesCount + repostsCount) * 100.0 / Double(viewsCount)
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("Studio section", selection: $section) {
                    Text("Analytics").tag("analytics")
                    Text("Post Market").tag("market")
                    Text("Payouts").tag("payouts")
                    Text("Academy").tag("academy")
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)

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
                metricCard("Impressions", "\(viewsCount)")
                metricCard("Engagement", String(format: "%.1f%%", engagementRate))
                metricCard("Likes", "\(likesCount)")
                metricCard("Followers", "\(followersCount)")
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
                                    .fill(palette.brand)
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

    private func metricCard(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label).font(.system(size: 12)).foregroundColor(palette.inkMuted)
            Text(value).font(.system(size: 22, weight: .heavy)).foregroundColor(palette.inkPrimary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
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
            remoteTotals = res["totals"] as? [String: Any]
            if let arr = res["series"] as? [[String: Any]] {
                seriesPoints = arr.map { ($0["views"] as? Double) ?? Double(($0["views"] as? Int) ?? 0) }
            }
        }
    }
}
