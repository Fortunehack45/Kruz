import SwiftUI

/// Minimalist borderless Kruz Post Market sheet backed by live Supabase holders & `execute_kz_trade_v2`.
struct PostMarketSheet: View {
    let palette: KruzPalette
    @State var asset: PostMarketAssetItem
    @Binding var kzBalance: Double
    var pulsePost: PulsePostItem? = nil
    var squadPost: SquadThreadItem? = nil
    var reelItem: ReelCardItem? = nil
    var currentUserHandle: String = ""
    var onOpenPost: ((_ postId: String, _ kind: String) -> Void)? = nil
    let onTradeSuccess: (_ updatedSupply: Double, _ ownedShares: Double, _ newBalance: Double) -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var sheetTab = "overview" // "overview" | "holders" | "activity"
    @State private var tradeMode = "buy"     // "buy" | "sell"
    @State private var amountKz: Double = 25
    @State private var sellPct: Double = 50
    @State private var trading = false
    @State private var holders: [(name: String, handle: String, shares: Double, pct: Double)] = []
    @State private var trades: [(trader: String, side: String, shares: Double, kz: Double, time: String)] = []
    @State private var pricePoints: [CGFloat] = []
    @State private var liveSpotPriceKz: Double? = nil
    @State private var liveAvgEntryKz: Double = 0
    @State private var liveCreatorRoyaltiesKz: Double = 0
    @State private var liveProtocolFeesKz: Double = 0
    @State private var liveTicker: String? = nil

    private var rawPostId: String {
        asset.id.replacingOccurrences(of: "pm-", with: "")
    }

    private var displayMarketName: String {
        asset.authorName.isEmpty ? "@\(asset.authorHandle)" : asset.authorName
    }
    private var currentSpot: Double { liveSpotPriceKz ?? (1.0 + 0.04 * max(0, asset.sharesSupply)) }
    private var estBuyShares: Double {
        let net = max(0, amountKz) * 0.97
        let b = 1.0 + 0.04 * max(0, asset.sharesSupply)
        return net > 0 ? max(0, (-b + sqrt(b * b + 0.08 * net)) / 0.04) : 0
    }
    private var estSellNet: Double {
        let d = max(0, min(asset.sharesSupply, asset.ownedShares * sellPct / 100.0))
        let nextS = max(0, asset.sharesSupply - d)
        let gross = d > 0 ? d * (1.0 + 0.04 * nextS) + 0.02 * d * d : 0
        return gross * 0.97
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    // Header
                    HStack(spacing: 12) {
                        KruzAvatar(initials: asset.authorInitials, colorHex: asset.authorColorHex, avatarUrl: asset.authorAvatarUrl, size: 44, isSquare: asset.authorIsSquare)
                        VStack(alignment: .leading, spacing: 2) {
                            HStack(spacing: 4) {
                                Text(displayMarketName).font(.system(size: 18, weight: .heavy)).foregroundColor(palette.inkPrimary)
                                if asset.authorTier.isVerified {
                                    KruzVerifiedBadge(size: 13, isOrg: asset.authorTier.isOrg, isGov: asset.authorTier.isGov, palette: palette)
                                }
                            }
                            Text("@\(asset.authorHandle) · \(asset.campus)").font(.system(size: 12.5)).foregroundColor(palette.inkMuted)
                        }
                        Spacer()
                        VStack(alignment: .trailing, spacing: 2) {
                            Text(String(format: "%.2f KZ", liveSpotPriceKz ?? asset.spotPriceKz))
                                .font(.system(size: 18, weight: .heavy))
                                .foregroundColor(palette.inkPrimary)
                            Text(String(format: "%+.1f%%", asset.change24hPct))
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(asset.change24hPct >= 0 ? palette.emerald : palette.crimson)
                        }
                    }

                    // Compact Exes-style Post Market preview card — avatar + text + right square thumbnail, tap to open
                    let resolvedKind: String = pulsePost != nil ? "pulse" : squadPost != nil ? "squad" : reelItem != nil ? "reel" : asset.postKind
                    let openTarget: () -> Void = {
                        if !rawPostId.isEmpty, let cb = onOpenPost {
                            dismiss()
                            cb(rawPostId, resolvedKind)
                        }
                    }
                    let previewMedia: [PostMediaItem] = {
                        if let pp = pulsePost, !pp.effectiveMedia.isEmpty { return pp.effectiveMedia }
                        if let sq = squadPost, !sq.effectiveMedia.isEmpty { return sq.effectiveMedia }
                        if let r = reelItem {
                            return [PostMediaItem(url: r.thumbnailUrl ?? r.posterUrl ?? r.videoUrl, thumbnailUrl: r.thumbnailUrl ?? r.posterUrl, type: "video")]
                        }
                        if !asset.mediaItems.isEmpty { return asset.mediaItems }
                        if asset.mediaUrl != nil || asset.thumbnailUrl != nil {
                            return [PostMediaItem(url: asset.mediaUrl ?? asset.thumbnailUrl, thumbnailUrl: asset.thumbnailUrl, type: asset.isVideo ? "video" : "image", durationLabel: asset.videoDurationLabel)]
                        }
                        return []
                    }()
                    let cardName = pulsePost?.authorName ?? squadPost.map { $0.anonymousMask ? "Anonymous" : $0.author.replacingOccurrences(of: "u/", with: "") } ?? reelItem?.creatorHandle ?? displayMarketName
                    let cardHandle = pulsePost.map { "@\($0.handle)" } ?? squadPost?.community ?? reelItem.map { "@\($0.creatorHandle)" } ?? "@\(asset.authorHandle)"
                    let cardInitials = pulsePost?.initials ?? squadPost?.communityMono ?? reelItem?.creatorInitials ?? asset.authorInitials
                    let cardColor = pulsePost?.accentHex ?? squadPost?.communityBg ?? 0x2E323B
                    let cardAvatarUrl = pulsePost?.avatarUrl ?? squadPost.flatMap { $0.anonymousMask ? nil : $0.authorAvatarUrl } ?? reelItem?.creatorAvatarUrl ?? asset.authorAvatarUrl
                    let cardIsSquare = pulsePost?.isSquareAvatar ?? (squadPost != nil ? true : nil) ?? reelItem?.creatorIsSquare ?? asset.authorIsSquare
                    let cardVerified = pulsePost?.verified ?? squadPost.map { !$0.anonymousMask && $0.authorVerified } ?? reelItem?.creatorVerified ?? asset.authorTier.isVerified
                    let cardIsOrg = pulsePost?.isOrg ?? squadPost.map { !$0.anonymousMask && $0.authorIsOrg } ?? reelItem?.creatorIsOrg ?? asset.authorTier.isOrg
                    let cardIsGov = pulsePost?.isGov ?? squadPost.map { !$0.anonymousMask && $0.authorIsGov } ?? reelItem?.creatorIsGov ?? asset.authorTier.isGov
                    let cardAffOrg = (pulsePost?.affiliatedOrg ?? squadPost.flatMap { $0.anonymousMask ? nil : $0.affiliatedOrg } ?? reelItem?.affiliatedOrg ?? asset.affiliatedOrg).flatMap { ($0.isEmpty || $0.lowercased() == "null") ? nil : $0 }
                    let cardAffUrl = pulsePost?.affiliatedOrgAvatarUrl ?? squadPost.flatMap { $0.anonymousMask ? nil : $0.affiliatedOrgAvatarUrl } ?? reelItem?.affiliatedOrgAvatarUrl ?? asset.affiliatedOrgAvatarUrl
                    let rawSnippet = (pulsePost?.body ?? squadPost.map { $0.title.isEmpty ? $0.body : $0.title } ?? reelItem?.caption ?? asset.postSnippet).trimmingCharacters(in: .whitespacesAndNewlines)
                    let cardSnippet = rawSnippet == "Media post" ? "" : rawSnippet

                    HStack(alignment: .center, spacing: 10) {
                        KruzAvatar(initials: cardInitials, colorHex: cardColor, avatarUrl: cardAvatarUrl, size: 36, isSquare: cardIsSquare)
                            .frame(maxHeight: .infinity, alignment: .top)
                            .padding(.top, 1)

                        VStack(alignment: .leading, spacing: 3) {
                            HStack(spacing: 4) {
                                Text(cardName)
                                    .font(.system(size: 13.5, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                                    .lineLimit(1)
                                if cardVerified {
                                    KruzVerifiedBadge(size: 11.5, isOrg: cardIsOrg, isGov: cardIsGov, palette: palette)
                                }
                                if let org = cardAffOrg {
                                    KruzAffiliateBadge(orgName: org, avatarUrl: cardAffUrl, size: 12, palette: palette)
                                }
                                Text(cardHandle)
                                    .font(.system(size: 12))
                                    .foregroundColor(palette.inkMuted)
                                    .lineLimit(1)
                                if resolvedKind == "squad" || resolvedKind == "reel" {
                                    Text(resolvedKind.uppercased())
                                        .font(.system(size: 8.5, weight: .heavy))
                                        .foregroundColor(palette.brand)
                                        .padding(.horizontal, 5)
                                        .padding(.vertical, 1.5)
                                        .background(Capsule().fill(palette.brand.opacity(0.14)))
                                }
                            }
                            if !cardSnippet.isEmpty {
                                Text(cardSnippet)
                                    .font(.system(size: 13))
                                    .foregroundColor(palette.inkSecondary)
                                    .lineLimit(2)
                                    .multilineTextAlignment(.leading)
                            } else if let first = previewMedia.first {
                                Text(resolvedKind == "reel" ? "Reel" : (previewMedia.count > 1 ? "\(previewMedia.count) attachments" : (first.isVideo ? "Video" : "Photo")))
                                    .font(.system(size: 12.5))
                                    .foregroundColor(palette.inkMuted)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)

                        if let first = previewMedia.first {
                            let thumb = first.thumbnailUrl ?? first.url ?? ""
                            let extra = max(0, previewMedia.count - 1)
                            Color.black.opacity(0.14)
                                .frame(width: 56, height: 56)
                                .overlay(
                                    AsyncImage(url: URL(string: thumb)) { phase in
                                        if let img = phase.image { img.resizable().scaledToFill() }
                                        else { Color.black.opacity(first.isVideo ? 0.45 : 0.14) }
                                    }
                                )
                                .overlay {
                                    if extra > 0 {
                                        ZStack {
                                            Color.black.opacity(0.54)
                                            Text("+\(extra)")
                                                .font(.system(size: 13, weight: .heavy))
                                                .foregroundColor(.white)
                                        }
                                    } else if first.isVideo || resolvedKind == "reel" {
                                        Image(systemName: "play.fill")
                                            .font(.system(size: 10, weight: .bold))
                                            .foregroundColor(.white)
                                            .padding(6)
                                            .background(Circle().fill(Color.black.opacity(0.72)))
                                    }
                                }
                                .clipShape(RoundedRectangle(cornerRadius: 10))
                                .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.borderHairline, lineWidth: 0.5))
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.borderHairline, lineWidth: 1))
                    .clipShape(RoundedRectangle(cornerRadius: 16))
                    .contentShape(Rectangle())
                    .onTapGesture { openTarget() }

                    // Bonding curve chart
                    let pts = pricePoints.count >= 2 ? pricePoints : asset.sparkline
                    GeometryReader { geo in
                        let minV = pts.min() ?? 0
                        let maxV = max(minV + 0.01, pts.max() ?? 1)
                        Path { path in
                            for (i, v) in pts.enumerated() {
                                let x = geo.size.width * CGFloat(i) / CGFloat(max(1, pts.count - 1))
                                let y = geo.size.height * (1 - ((v - minV) / (maxV - minV)))
                                if i == 0 { path.move(to: CGPoint(x: x, y: y)) } else { path.addLine(to: CGPoint(x: x, y: y)) }
                            }
                        }
                        .stroke(asset.change24hPct >= 0 ? palette.emerald : palette.coral, style: StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
                    }
                    .frame(height: 110)
                    .padding(14)
                    .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))

                    // Stats Grid
                    HStack(spacing: 0) {
                        statCol("Your Shares", String(format: "%.2f", asset.ownedShares))
                        statCol("Holders", "\(max(asset.holders, holders.count))")
                        statCol("Volume", String(format: "%.1f KZ", asset.volumeKz))
                        statCol("Balance", String(format: "%.1f KZ", kzBalance))
                    }
                    .padding(.vertical, 12)
                    .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))

                    if asset.ownedShares > 0.0001 && liveAvgEntryKz > 0 {
                        let pnlKz = (currentSpot - liveAvgEntryKz) * asset.ownedShares
                        let pnlPct = ((currentSpot - liveAvgEntryKz) / liveAvgEntryKz) * 100.0
                        let breakEven = liveAvgEntryKz / 0.97
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(String(format: "Your position · %.2f sh", asset.ownedShares))
                                    .font(.system(size: 12.5, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                                Text(String(format: "Avg %.2f · Break-even %.2f KZ", liveAvgEntryKz, breakEven))
                                    .font(.system(size: 11))
                                    .foregroundColor(palette.inkMuted)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 2) {
                                Text(String(format: "%+.2f KZ", pnlKz))
                                    .font(.system(size: 13, weight: .heavy))
                                    .foregroundColor(pnlKz >= 0 ? palette.emerald : palette.crimson)
                                Text(String(format: "%+.1f%%", pnlPct))
                                    .font(.system(size: 11, weight: .bold))
                                    .foregroundColor(pnlPct >= 0 ? palette.emerald : palette.crimson)
                            }
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                    }

                    // Trade Controls
                    VStack(alignment: .leading, spacing: 12) {
                        Picker("Side", selection: $tradeMode) {
                            Text("Buy").tag("buy")
                            Text("Sell").tag("sell")
                        }
                        .pickerStyle(.segmented)

                        if tradeMode == "buy" {
                            let maxAmt = floor(kzBalance * 100.0) / 100.0
                            HStack(spacing: 6) {
                                ForEach([1.0, 5.0, 10.0, 25.0], id: \.self) { amt in
                                    Button("\(Int(amt))") { amountKz = amt }
                                        .font(.system(size: 12.5, weight: amountKz == amt ? .bold : .medium))
                                        .foregroundColor(amountKz == amt ? palette.btnSolidInk : palette.inkPrimary)
                                        .frame(maxWidth: .infinity)
                                        .padding(.vertical, 8)
                                        .background(Capsule().fill(amountKz == amt ? palette.btnSolidBg : palette.bgCard))
                                }
                                let isMax = maxAmt > 0 && abs(amountKz - maxAmt) < 0.005
                                Button("MAX") { amountKz = maxAmt }
                                    .font(.system(size: 11.5, weight: .heavy))
                                    .foregroundColor(isMax ? palette.btnSolidInk : palette.inkPrimary)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 8)
                                    .background(Capsule().fill(isMax ? palette.btnSolidBg : palette.bgCard))
                            }
                        } else {
                            HStack(spacing: 8) {
                                ForEach([25.0, 50.0, 75.0, 100.0], id: \.self) { pct in
                                    Button("\(Int(pct))%") { sellPct = pct }
                                        .font(.system(size: 12.5, weight: sellPct == pct ? .bold : .medium))
                                        .foregroundColor(sellPct == pct ? palette.btnSolidInk : palette.inkPrimary)
                                        .frame(maxWidth: .infinity)
                                        .padding(.vertical, 8)
                                        .background(Capsule().fill(sellPct == pct ? palette.btnSolidBg : palette.bgCard))
                                }
                            }
                        }

                        Button { executeTrade() } label: {
                            let label = tradeMode == "buy"
                                ? String(format: "Buy %@ · %.2f KZ (~%.2f sh)", displayMarketName, amountKz, estBuyShares)
                                : String(format: "Sell %.0f%% (~%.2f KZ)", sellPct, estSellNet)
                            Text(trading ? "Executing..." : label)
                                .font(.system(size: 14.5, weight: .heavy))
                                .foregroundColor(.white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 46)
                                .background(Capsule().fill(tradeMode == "buy" ? palette.emerald : palette.coral))
                        }
                        .disabled(trading || (tradeMode == "buy" ? (amountKz < 0.10 || kzBalance < amountKz) : asset.ownedShares <= 0.0001))
                        Text(
                            liveCreatorRoyaltiesKz > 0
                                ? String(format: "Fee 3%% (1%% creator · 2%% platform) · Creator earned %.2f KZ", liveCreatorRoyaltiesKz)
                                : "Fee 3% (1% creator royalty · 2% platform)"
                        )
                        .font(.system(size: 11))
                        .foregroundColor(palette.inkMuted)
                    }
                    .padding(14)
                    .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))

                    // Sub-tabs: Overview | Holders | Activity
                    Picker("Section", selection: $sheetTab) {
                        Text("Holders").tag("holders")
                        Text("Activity").tag("activity")
                    }
                    .pickerStyle(.segmented)

                    if sheetTab == "holders" {
                        if holders.isEmpty {
                            Text("No holders loaded yet.").font(.system(size: 13)).foregroundColor(palette.inkMuted)
                        } else {
                            ForEach(Array(holders.enumerated()), id: \.offset) { _, h in
                                HStack {
                                    Text("@\(h.handle)").font(.system(size: 13.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                    Spacer()
                                    Text(String(format: "%.2f shares (%.1f%%)", h.shares, h.pct))
                                        .font(.system(size: 12.5)).foregroundColor(palette.inkMuted)
                                }
                                .padding(12)
                                .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))
                            }
                        }
                    } else {
                        if trades.isEmpty {
                            Text("No recent trades yet.").font(.system(size: 13)).foregroundColor(palette.inkMuted)
                        } else {
                            ForEach(Array(trades.enumerated()), id: \.offset) { _, t in
                                HStack {
                                    Text("@\(t.trader) \(t.side.uppercased())")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundColor(t.side == "buy" ? palette.emerald : palette.coral)
                                    Spacer()
                                    Text(String(format: "%.2f sh · %.1f KZ · %@", t.shares, t.kz, t.time))
                                        .font(.system(size: 12)).foregroundColor(palette.inkMuted)
                                }
                                .padding(12)
                                .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))
                            }
                        }
                    }
                }
                .padding(16)
            }
            .background(palette.bgCanvas)
            .navigationTitle("Post Market")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button { dismiss() } label: {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundColor(palette.inkPrimary)
                    }
                }
            }
            .task { await loadMarketData() }
        }
    }

    private func statCol(_ label: String, _ value: String) -> some View {
        VStack(spacing: 2) {
            Text(label).font(.system(size: 11)).foregroundColor(palette.inkMuted)
            Text(value).font(.system(size: 13.5, weight: .heavy)).foregroundColor(palette.inkPrimary)
        }
        .frame(maxWidth: .infinity)
    }

    private func loadMarketData() async {
        async let mRes = KruzBackendClient.shared.fetchPostMarket(postId: rawPostId)
        async let aRes = KruzBackendClient.shared.getPostMarketActivity(postId: rawPostId)
        let (m, a) = await (mRes, aRes)
        await MainActor.run {
            if case .success(let obj) = m {
                if let tk = obj["ticker"] as? String, !tk.isEmpty { liveTicker = tk }
                if let sup = obj["shares_supply"] as? Double { asset.sharesSupply = sup }
                if let owned = obj["owned_shares"] as? Double { asset.ownedShares = owned }
                if let avg = obj["avg_entry_kz"] as? Double { liveAvgEntryKz = avg }
                if let vol = obj["volume_kz"] as? Double { asset.volumeKz = vol }
                if let cr = obj["creator_royalties_kz"] as? Double { liveCreatorRoyaltiesKz = cr }
                if let pf = obj["protocol_fees_kz"] as? Double { liveProtocolFeesKz = pf }
                if let hc = obj["holders_count"] as? Int { asset.holders = hc }
                if let sp = (obj["spot_kz"] as? Double) ?? (obj["spot_price_kz"] as? Double) { liveSpotPriceKz = sp }
            }
            if case .success(let act) = a {
                if let tk = act["ticker"] as? String, !tk.isEmpty { liveTicker = tk }
                if let cr = act["creator_royalties_kz"] as? Double { liveCreatorRoyaltiesKz = cr }
                if let pf = act["protocol_fees_kz"] as? Double { liveProtocolFeesKz = pf }
                if let ph = act["price_history"] as? [[String: Any]] {
                    let parsed = ph.compactMap { ($0["p"] as? Double).map { CGFloat($0) } }
                    if parsed.count >= 2 { pricePoints = parsed }
                }
                if let hArr = act["holders"] as? [[String: Any]] {
                    holders = hArr.map {
                        (
                            ($0["name"] as? String) ?? ($0["display_name"] as? String) ?? "User",
                            ($0["handle"] as? String) ?? "user",
                            ($0["shares"] as? Double) ?? ($0["shares_owned"] as? Double) ?? 0,
                            ($0["pct"] as? Double) ?? 0
                        )
                    }
                }
                if let tArr = (act["recent_trades"] as? [[String: Any]]) ?? (act["trades"] as? [[String: Any]]) {
                    trades = tArr.map {
                        (
                            ($0["trader_handle"] as? String) ?? ($0["handle"] as? String) ?? "trader",
                            ($0["side"] as? String) ?? "buy",
                            ($0["shares"] as? Double) ?? ($0["shares_delta"] as? Double) ?? 0,
                            ($0["kz_amount"] as? Double) ?? 0,
                            KruzSupabaseDataService.relativeTime(from: $0["created_at"] as? String)
                        )
                    }
                }
            }
        }
    }

    private func executeTrade() {
        guard !trading else { return }
        trading = true
        let key = UUID().uuidString
        let buyAmt: Double? = tradeMode == "buy" ? amountKz : nil
        let sellSh: Double? = tradeMode == "sell" ? max(0.0001, asset.ownedShares * sellPct / 100.0) : nil
        Task {
            let res = await KruzBackendClient.shared.executeKzTradeV2(
                postId: rawPostId,
                side: tradeMode,
                amountKz: buyAmt,
                sharesToSell: sellSh,
                idempotencyKey: key
            )
            await MainActor.run {
                trading = false
                switch res {
                case .success(let obj):
                    let newBal = (obj["new_balance_kz"] as? Double) ?? (obj["kz_balance"] as? Double) ?? kzBalance
                    let newSup = (obj["shares_supply"] as? Double) ?? asset.sharesSupply
                    let newOwned = (obj["owned_shares"] as? Double) ?? asset.ownedShares
                    if let spotAfter = obj["spot_after_kz"] as? Double { liveSpotPriceKz = spotAfter }
                    kzBalance = newBal
                    asset.sharesSupply = newSup
                    asset.ownedShares = newOwned
                    onTradeSuccess(newSup, newOwned, newBal)
                    onToast(tradeMode == "buy" ? "Backed \(displayMarketName)!" : "Sold \(displayMarketName) shares!")
                    Task { await loadMarketData() }
                case .failure(let err):
                    onToast(KruzErrorFormatter.friendly(error: err))
                }
            }
        }
    }
}
