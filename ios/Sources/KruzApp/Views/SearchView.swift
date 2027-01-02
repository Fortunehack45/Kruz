import SwiftUI

/// Account ID registered with fortunedomination@gmail.com — always pinned #1 in Who to Follow.
let KRUZ_PINNED_WHO_TO_FOLLOW_ID = "b388ea86-562a-4059-93e1-a396942860a1"
let MAX_WHO_TO_FOLLOW = 10

func orderWhoToFollow<T>(
    _ items: [T],
    maxCount: Int = MAX_WHO_TO_FOLLOW,
    idOf: (T) -> String? = { _ in nil },
    handleOf: (T) -> String,
    isFeatured: (T) -> Bool = { _ in false }
) -> [T] {
    var seen = Set<String>()
    var unique: [T] = []
    for item in items {
        let h = handleOf(item).trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).lowercased()
        guard !h.isEmpty, seen.insert(h).inserted else { continue }
        unique.append(item)
    }
    let pinnedIdx = unique.firstIndex { item in
        idOf(item) == KRUZ_PINNED_WHO_TO_FOLLOW_ID ||
        isFeatured(item) ||
        handleOf(item).trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).caseInsensitiveCompare("fortune") == .orderedSame
    }
    let pinned = pinnedIdx.map { unique[$0] }
    var others: [T] = unique.enumerated().compactMap { idx, item in
        idx == pinnedIdx ? nil : item
    }
    if unique.sizeOrCount > maxCount {
        others.shuffle()
    }
    let restLimit = max(0, maxCount - (pinned != nil ? 1 : 0))
    if let p = pinned {
        return [p] + Array(others.prefix(restLimit))
    }
    return Array(others.prefix(maxCount))
}

private extension Array {
    var sizeOrCount: Int { count }
}

/// Full-screen Unified Multi-Vertical Search: Top · Posts · Reels · Squads · People (with live Supabase People search).
struct SearchView: View {
    let palette: KruzPalette
    let posts: [PulsePostItem]
    let reels: [ReelCardItem]
    let squads: [SquadThreadItem]
    var initialTab: Int = 0
    let onOpenPost: (String) -> Void
    let onOpenReel: () -> Void
    let onOpenSquad: (String) -> Void
    var onOpenProfile: (String) -> Void = { _ in }
    let onClose: () -> Void

    @Environment(\.kruzLayoutMode) private var layoutMode
    @State private var query = ""
    @State private var activeTab = 0
    @State private var historyItems: [(id: String, query: String, resultType: String, targetHandle: String?, targetLabel: String?, targetAvatarUrl: String?)] = []
    @State private var peopleResults: [(id: String, name: String, handle: String, campus: String, avatarUrl: String?, verified: Bool, isOrg: Bool, isGov: Bool, isSquare: Bool, isFeatured: Bool)] = []
    @State private var followedHandles: Set<String> = []
    private let tabs = ["Top", "Posts", "Reels", "Squads", "People"]

    init(
        palette: KruzPalette,
        posts: [PulsePostItem],
        reels: [ReelCardItem],
        squads: [SquadThreadItem],
        initialTab: Int = 0,
        onOpenPost: @escaping (String) -> Void,
        onOpenReel: @escaping () -> Void,
        onOpenSquad: @escaping (String) -> Void,
        onOpenProfile: @escaping (String) -> Void = { _ in },
        onClose: @escaping () -> Void
    ) {
        self.palette = palette
        self.posts = posts
        self.reels = reels
        self.squads = squads
        self.initialTab = initialTab
        self.onOpenPost = onOpenPost
        self.onOpenReel = onOpenReel
        self.onOpenSquad = onOpenSquad
        self.onOpenProfile = onOpenProfile
        self.onClose = onClose
        _activeTab = State(initialValue: initialTab)
    }

    var body: some View {
        let q = query.trimmingCharacters(in: .whitespaces).lowercased()
        KruzCenteredFeedContainer(maxWidth: layoutMode.isTabletOrWide ? 820 : 660) {
            VStack(spacing: 0) {
                HStack(spacing: 10) {
                    Button(action: onClose) {
                        Image(systemName: "arrow.left")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .frame(width: 36, height: 36)
                            .background(Circle().fill(palette.bgCard))
                    }
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundColor(palette.inkMuted)
                        TextField("Search posts, reels, k/squads, people...", text: $query)
                            .font(.system(size: 14.5))
                            .foregroundColor(palette.inkPrimary)
                            .onChange(of: query) { val in searchPeople(val) }
                            .onSubmit {
                                let clean = query.trimmingCharacters(in: .whitespacesAndNewlines)
                                if !clean.isEmpty { recordSearch(query: clean, resultType: "query") }
                            }
                        if !query.isEmpty {
                            Button { query = "" } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .foregroundColor(palette.inkMuted)
                            }
                        }
                    }
                    .padding(.horizontal, 12)
                    .frame(height: 38)
                    .background(palette.bgCard)
                    .clipShape(Capsule())
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(tabs.indices, id: \.self) { idx in
                            Button { activeTab = idx } label: {
                                Text(tabs[idx])
                                    .font(.system(size: 13, weight: activeTab == idx ? .bold : .medium))
                                    .foregroundColor(activeTab == idx ? palette.btnSolidInk : palette.inkSecondary)
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 7)
                                    .background(activeTab == idx ? palette.btnSolidBg : palette.bgCard)
                                    .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 14)
                    .padding(.bottom, 10)
                }

                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 12) {
                        if q.isEmpty && activeTab == 0 {
                            if !historyItems.isEmpty {
                                VStack(alignment: .leading, spacing: 6) {
                                    HStack {
                                        Text("Recent")
                                            .font(.system(size: 14.5, weight: .bold))
                                            .foregroundColor(palette.inkPrimary)
                                        Spacer()
                                        Button("Clear all") {
                                            historyItems = []
                                            Task { _ = await KruzBackendClient.shared.clearUserSearchHistory(scope: "global") }
                                        }
                                        .font(.system(size: 12.5, weight: .semibold))
                                        .foregroundColor(palette.brand)
                                    }
                                    .padding(.horizontal, 16)
                                    ForEach(historyItems, id: \.id) { item in
                                        let isProfile = item.resultType == "profile" && (item.targetHandle?.isEmpty == false)
                                        let primary = isProfile ? (item.targetLabel ?? item.query) : item.query
                                        HStack(spacing: 11) {
                                            Button {
                                                if isProfile, let h = item.targetHandle {
                                                    recordSearch(query: primary, resultType: "profile", targetHandle: h, targetLabel: primary, targetAvatarUrl: item.targetAvatarUrl)
                                                    onOpenProfile(h)
                                                } else {
                                                    query = item.query
                                                    recordSearch(query: item.query, resultType: "query")
                                                }
                                            } label: {
                                                HStack(spacing: 11) {
                                                    if isProfile {
                                                        KruzAvatar(initials: String(primary.prefix(2)), colorHex: 0xFF4F04, avatarUrl: item.targetAvatarUrl, size: 38, isSquare: false)
                                                    } else {
                                                        Image(systemName: "clock")
                                                            .font(.system(size: 14, weight: .semibold))
                                                            .foregroundColor(palette.inkMuted)
                                                            .frame(width: 38, height: 38)
                                                            .background(Circle().fill(palette.bgSubtle))
                                                    }
                                                    VStack(alignment: .leading, spacing: 2) {
                                                        Text(primary)
                                                            .font(.system(size: 14, weight: isProfile ? .bold : .medium))
                                                            .foregroundColor(palette.inkPrimary)
                                                            .lineLimit(1)
                                                        if isProfile, let h = item.targetHandle {
                                                            Text("@\(h)")
                                                                .font(.system(size: 12))
                                                                .foregroundColor(palette.inkMuted)
                                                                .lineLimit(1)
                                                        }
                                                    }
                                                    Spacer()
                                                }
                                            }
                                            .buttonStyle(.plain)
                                            Button {
                                                historyItems.removeAll { $0.id == item.id }
                                                Task { _ = await KruzBackendClient.shared.deleteUserSearchItem(id: item.id) }
                                            } label: {
                                                Image(systemName: "xmark")
                                                    .font(.system(size: 11, weight: .bold))
                                                    .foregroundColor(palette.inkMuted)
                                                    .frame(width: 28, height: 28)
                                            }
                                            .buttonStyle(.plain)
                                        }
                                        .padding(.horizontal, 16)
                                    }
                                }
                                .padding(.top, 4)
                            }
                            Text("Explore Campus")
                                .font(.system(size: 15, weight: .heavy))
                                .foregroundColor(palette.inkPrimary)
                                .padding(.horizontal, 16)
                                .padding(.top, 6)
                        }

                        if activeTab == 0 || activeTab == 4 {
                            if q.isEmpty && !peopleResults.isEmpty {
                                Text("Who to follow")
                                    .font(.system(size: 15, weight: .heavy))
                                    .foregroundColor(palette.inkPrimary)
                                    .padding(.horizontal, 16)
                                    .padding(.top, 2)
                            }
                            let shownPeople = Array(peopleResults.prefix(q.isEmpty ? MAX_WHO_TO_FOLLOW : 20))
                            ForEach(shownPeople, id: \.id) { person in
                                let key = person.handle.lowercased()
                                let isFol = followedHandles.contains(key)
                                HStack(spacing: 12) {
                                    Button {
                                        recordSearch(query: person.name, resultType: "profile", targetHandle: person.handle, targetLabel: person.name, targetAvatarUrl: person.avatarUrl)
                                        onOpenProfile(person.handle)
                                    } label: {
                                        HStack(spacing: 12) {
                                            KruzAvatar(initials: String(person.name.prefix(2)), colorHex: 0x2E323B, avatarUrl: person.avatarUrl, size: 42, isSquare: person.isSquare)
                                            VStack(alignment: .leading, spacing: 2) {
                                                HStack(spacing: 4) {
                                                    Text(person.name).font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                                    if person.verified { KruzVerifiedBadge(size: 12, isOrg: person.isOrg, isGov: person.isGov, palette: palette) }
                                                }
                                                Text("@\(person.handle) · \(person.campus)").font(.system(size: 12.5)).foregroundColor(palette.inkMuted)
                                            }
                                            Spacer()
                                        }
                                    }
                                    .buttonStyle(.plain)
                                    Button {
                                        if isFol { followedHandles.remove(key) } else { followedHandles.insert(key) }
                                        Task {
                                            if let res = await KruzBackendClient.shared.toggleFollow(handle: person.handle) {
                                                let nowFol = (res["following"] as? Bool) ?? !isFol
                                                await MainActor.run {
                                                    if nowFol { followedHandles.insert(key) } else { followedHandles.remove(key) }
                                                }
                                            } else {
                                                await MainActor.run {
                                                    if isFol { followedHandles.insert(key) } else { followedHandles.remove(key) }
                                                }
                                            }
                                        }
                                    } label: {
                                        Text(isFol ? "Following" : "Follow")
                                            .font(.system(size: 12.5, weight: .bold))
                                            .foregroundColor(isFol ? palette.inkSecondary : palette.btnSolidInk)
                                            .padding(.horizontal, 14)
                                            .padding(.vertical, 6)
                                            .background(Capsule().fill(isFol ? palette.bgCard : palette.btnSolidBg))
                                    }
                                    .buttonStyle(.plain)
                                }
                                .padding(12)
                                .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                                .padding(.horizontal, 14)
                            }
                        }

                        if !q.isEmpty && (activeTab == 0 || activeTab == 1) {
                            ForEach(posts.filter { $0.body.lowercased().contains(q) || $0.authorName.lowercased().contains(q) }) { p in
                                Button { onOpenPost(p.id) } label: {
                                    VStack(alignment: .leading, spacing: 6) {
                                        Text("\(p.authorName) · @\(p.handle)").font(.system(size: 13.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                        Text(p.body).font(.system(size: 14)).foregroundColor(palette.inkSecondary).multilineTextAlignment(.leading)
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(14)
                                    .background(palette.bgSubtle)
                                    .clipShape(RoundedRectangle(cornerRadius: 16))
                                    .padding(.horizontal, 14)
                                }
                                .buttonStyle(.plain)
                            }
                        }

                        if !q.isEmpty && (activeTab == 0 || activeTab == 2) {
                            ForEach(reels.filter { $0.caption.lowercased().contains(q) || $0.creatorHandle.lowercased().contains(q) }) { r in
                                Button(action: onOpenReel) {
                                    HStack(spacing: 12) {
                                        KruzBannerImage(name: r.posterImage, urlString: r.posterUrl ?? r.thumbnailUrl)
                                            .frame(width: 58, height: 82)
                                            .clipShape(RoundedRectangle(cornerRadius: 10))
                                        VStack(alignment: .leading, spacing: 4) {
                                            Text("@\(r.creatorHandle)").font(.system(size: 13.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                            Text(r.caption).font(.system(size: 13)).foregroundColor(palette.inkSecondary).lineLimit(2)
                                        }
                                        Spacer()
                                    }
                                    .padding(10)
                                    .background(palette.bgSubtle)
                                    .clipShape(RoundedRectangle(cornerRadius: 16))
                                    .padding(.horizontal, 14)
                                }
                                .buttonStyle(.plain)
                            }
                        }

                        if !q.isEmpty && (activeTab == 0 || activeTab == 3) {
                            ForEach(squads.filter { $0.title.lowercased().contains(q) || $0.community.lowercased().contains(q) }) { s in
                                Button { onOpenSquad(s.id) } label: {
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text("\(s.community) · \(s.flair)").font(.system(size: 12, weight: .semibold)).foregroundColor(palette.brand)
                                        Text(s.title).font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(14)
                                    .background(palette.bgSubtle)
                                    .clipShape(RoundedRectangle(cornerRadius: 16))
                                    .padding(.horizontal, 14)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    .padding(.bottom, 28)
                }
            }
            .background(palette.bgCanvas.ignoresSafeArea())
            .onAppear {
                searchPeople("")
                loadSearchHistory()
            }
        }
    }

    private func loadSearchHistory() {
        Task {
            let rows = await KruzBackendClient.shared.getUserSearchHistory(scope: "global", limit: 20)
            let parsed = rows.compactMap { r -> (id: String, query: String, resultType: String, targetHandle: String?, targetLabel: String?, targetAvatarUrl: String?)? in
                guard let id = r["id"] as? String, let q = r["query"] as? String, !q.isEmpty else { return nil }
                return (
                    id: id,
                    query: q,
                    resultType: (r["result_type"] as? String) ?? "query",
                    targetHandle: r["target_handle"] as? String,
                    targetLabel: r["target_label"] as? String,
                    targetAvatarUrl: r["target_avatar_url"] as? String
                )
            }
            await MainActor.run { historyItems = parsed }
        }
    }

    private func recordSearch(
        query: String,
        resultType: String = "query",
        targetHandle: String? = nil,
        targetLabel: String? = nil,
        targetAvatarUrl: String? = nil
    ) {
        let clean = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return }
        let tempId = "tmp-\(UUID().uuidString)"
        let normQ = clean.lowercased()
        let normH = (targetHandle ?? "").lowercased()
        historyItems.removeAll { item in
            if resultType == "profile" && item.resultType == "profile" {
                return (item.targetHandle ?? "").lowercased() == normH
            }
            return item.resultType == resultType && item.query.lowercased() == normQ
        }
        historyItems.insert((tempId, clean, resultType, targetHandle, targetLabel, targetAvatarUrl), at: 0)
        if historyItems.count > 20 { historyItems = Array(historyItems.prefix(20)) }
        Task {
            if let res = await KruzBackendClient.shared.recordUserSearch(
                scope: "global",
                query: clean,
                resultType: resultType,
                targetHandle: targetHandle,
                targetLabel: targetLabel,
                targetAvatarUrl: targetAvatarUrl
            ), let realId = res["id"] as? String {
                await MainActor.run {
                    if let idx = historyItems.firstIndex(where: { $0.id == tempId }) {
                        let old = historyItems[idx]
                        historyItems[idx] = (realId, old.query, old.resultType, old.targetHandle, old.targetLabel, old.targetAvatarUrl)
                    }
                }
            }
        }
    }

    private func searchPeople(_ raw: String) {
        let q = raw.trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).lowercased()
        Task {
            let rows: [[String: Any]]
            if q.isEmpty {
                rows = await KruzBackendClient.shared.fetchSuggestedCreators(limit: 10)
            } else {
                rows = await KruzBackendClient.shared.callRPCArray(
                    "search_profiles_with_follow_state",
                    body: ["p_query": q, "p_limit": 20]
                )
            }
            var preFollowed: Set<String> = []
            let parsed = rows.compactMap { r -> (id: String, name: String, handle: String, campus: String, avatarUrl: String?, verified: Bool, isOrg: Bool, isGov: Bool, isSquare: Bool, isFeatured: Bool)? in
                guard let id = r["id"] as? String else { return nil }
                let h = (r["handle"] as? String) ?? "user"
                let n = (r["display_name"] as? String) ?? h
                let c = (r["campus"] as? String) ?? "ALL"
                let av = r["avatar_url"] as? String
                let tier = SubscriptionTier.parse(r["account_tier"] as? String)
                let shape = ((r["avatar_shape"] as? String) ?? (tier.isOrg ? "square" : "circle")).lowercased()
                let feat = (r["is_featured"] as? Bool) ?? false
                if (r["is_following"] as? Bool) == true { preFollowed.insert(h.lowercased()) }
                return (id, n, h, c, av, tier.isVerified, tier.isOrg, tier.isGov, tier.isOrg && shape == "square", feat)
            }
            let ordered = q.isEmpty
                ? orderWhoToFollow(parsed, maxCount: MAX_WHO_TO_FOLLOW, idOf: { $0.id }, handleOf: { $0.handle }, isFeatured: { $0.isFeatured })
                : parsed
            await MainActor.run {
                peopleResults = ordered
                if !preFollowed.isEmpty { followedHandles.formUnion(preFollowed) }
            }
        }
    }
}
