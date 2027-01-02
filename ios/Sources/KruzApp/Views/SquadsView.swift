import SwiftUI

struct SquadsView: View {
    let palette: KruzPalette
    @Binding var threads: [SquadThreadItem]
    @Binding var communitiesList: [CommunityItem]
    @Binding var openPostId: String?
    var initialFocusCommentId: String? = nil
    var focusCommentNonce: Int = 0
    var rankingSignals: KruzRankingSignals = KruzRankingSignals()
    var rankingEpoch: Int = 0
    let campus: String
    var onOpenProfile: (String) -> Void = { _ in }
    var onOpenPostMarket: (SquadThreadItem) -> Void = { _ in }
    var onOpenPostAnalytics: ((String) -> Void)? = nil
    var currentUserHandle: String = ""
    var onShareThread: (SquadThreadItem) -> Void = { _ in }
    var onRefresh: (() -> Void)? = nil
    var onToast: ((String) -> Void)? = nil

    @Environment(\.kruzLayoutMode) private var layoutMode
    @State private var selected = "Popular"
    @State private var feedSort = "Hot"
    @State private var query = ""
    @State private var sortMode = "Best"
    @State private var collapsedIds: Set<String> = []
    @State private var commentVotes: [String: Int] = [:]
    @State private var commentDraft = ""
    @State private var replyToCommentId: String? = nil
    @State private var replyToAuthor: String? = nil
    @State private var tempToRealCommentIds: [String: String] = [:]
    @State private var highlightedCommentId: String? = nil
    @State private var useMask = false
    @State private var crosspostTarget: SquadThreadItem? = nil
    @State private var openCommunitySlug: String? = nil
    @State private var initialCommunityFlairFilter: String? = nil
    @State private var showCreateCommunity = false
    @State private var editingCommunity: CommunityItem? = nil
    @State private var lastOpenedPostId: String? = nil

    private var communitySlugs: [String] {
        var list = ["Popular"]
        for c in communitiesList where !list.contains(c.slug) {
            list.append(c.slug)
        }
        for t in threads where !list.contains(t.community) {
            list.append(t.community)
        }
        return list
    }

    private var crosspostCommunities: [String] {
        Array(Set(communitiesList.map { $0.slug } + threads.map { $0.community })).sorted()
    }

    private func countTree(_ c: SquadCommentItem) -> Int {
        1 + c.children.reduce(0) { $0 + countTree($1) }
    }

    var body: some View {
        let commIdx: Int? = openCommunitySlug.flatMap { slug in
            communitiesList.firstIndex(where: { $0.slug.caseInsensitiveCompare(slug) == .orderedSame })
        }
        let detailIdx: Int? = openPostId.flatMap { activeId in
            threads.firstIndex(where: { $0.id == activeId })
        }
        let hasOverlay = commIdx != nil || detailIdx != nil
        ZStack {
            listView
                .opacity(hasOverlay ? 0 : 1)
                .allowsHitTesting(!hasOverlay)
                .accessibilityHidden(hasOverlay)

            if let cIdx = commIdx {
                CommunityDetailView(
                    palette: palette,
                    community: $communitiesList[cIdx],
                    threads: $threads,
                    initialFlairFilter: initialCommunityFlairFilter,
                    onOpenThread: { tid in
                        openCommunitySlug = nil
                        initialCommunityFlairFilter = nil
                        openPostId = tid
                    },
                    onEditCommunity: { editingCommunity = communitiesList[cIdx] },
                    onBack: {
                        openCommunitySlug = nil
                        initialCommunityFlairFilter = nil
                    },
                    onToast: { onToast?($0) }
                )
                .background(palette.bgCanvas)
            } else if let idx = detailIdx {
                KruzCenteredFeedContainer {
                    detailView(item: $threads[idx])
                        .background(palette.bgCanvas)
                }
            }
        }
        .onChange(of: openPostId) { newId in
            if let oldId = lastOpenedPostId, oldId != newId {
                KruzFeedTelemetry.shared.onDetailClose(postId: oldId)
            }
            if let pid = newId, !pid.isEmpty {
                let target = threads.first(where: { $0.id == pid })
                KruzFeedTelemetry.shared.onDetailOpen(
                    postId: pid,
                    authorHandle: target?.author ?? "",
                    topics: inferPostTopics(topic: target?.flair, community: target?.community, body: "\(target?.title ?? "") \(target?.body ?? "")")
                )
                Task { await KruzBackendClient.shared.recordPostAnalyticsEvent(postId: pid, kind: "detail_expand") }
            }
            lastOpenedPostId = newId
        }
        .sheet(item: $crosspostTarget) { source in
            CrosspostPickerSheet(
                palette: palette,
                source: source,
                communities: crosspostCommunities
            ) { target in
                crosspostThread(source, to: target)
            }
        }
        .sheet(isPresented: $showCreateCommunity) {
            EntityEditorView(
                palette: palette,
                campus: campus,
                mode: .createCommunity,
                onSaved: { onRefresh?() },
                onToast: { onToast?($0) }
            )
        }
        .sheet(item: $editingCommunity) { comm in
            EntityEditorView(
                palette: palette,
                campus: campus,
                mode: .editCommunity(comm),
                onSaved: { onRefresh?() },
                onToast: { onToast?($0) }
            )
        }
    }

    private var listView: some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                HStack(spacing: 8) {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass").font(.system(size: 14)).foregroundColor(palette.inkMuted)
                        TextField("Search communities & threads", text: $query)
                            .font(.system(size: 13.5))
                            .foregroundColor(palette.inkPrimary)
                    }
                    .padding(.horizontal, 12)
                    .frame(height: 36)
                    .background(palette.bgSubtle)
                    .clipShape(Capsule())

                    Button { showCreateCommunity = true } label: {
                        Image(systemName: "plus")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .frame(width: 36, height: 36)
                            .background(Circle().fill(palette.bgCard))
                    }
                    .accessibilityLabel("Create Community")
                }
                .padding(.horizontal, 14)
                .padding(.top, 10)
                .padding(.bottom, 4)

                // Underline community tabs
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 18) {
                        ForEach(communitySlugs, id: \.self) { c in
                            Button {
                                if selected == c && c != "Popular" {
                                    openCommunitySlug = c
                                } else {
                                    selected = c
                                }
                            } label: {
                                VStack(spacing: 9) {
                                    Text(c)
                                        .font(.system(size: 13.5, weight: selected == c ? .bold : .medium))
                                        .foregroundColor(selected == c ? palette.inkPrimary : palette.inkMuted)
                                    Rectangle()
                                        .fill(selected == c ? palette.inkPrimary : .clear)
                                        .frame(height: 2)
                                }
                                .padding(.top, 10)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)
                }
                .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }

                // Sort bar + open community info button
                HStack(spacing: 12) {
                    Menu {
                        ForEach(["Hot", "New", "Top", "Rising"], id: \.self) { s in
                            Button(s) { feedSort = s }
                        }
                    } label: {
                        HStack(spacing: 4) {
                            Text(feedSort).font(.system(size: 13, weight: .semibold))
                            Image(systemName: "chevron.down").font(.system(size: 10, weight: .bold))
                        }
                        .foregroundColor(palette.inkPrimary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(Capsule().fill(palette.bgCard))
                    }
                    Spacer()
                    if selected != "Popular" && communitiesList.contains(where: { $0.slug.caseInsensitiveCompare(selected) == .orderedSame }) {
                        Button("Community Info ›") { openCommunitySlug = selected }
                            .font(.system(size: 12.5, weight: .bold))
                            .foregroundColor(palette.brand)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
                .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }

                let baseFiltered = threads.filter { item in
                    let matchTab = selected == "Popular" || item.community.caseInsensitiveCompare(selected) == .orderedSame
                    let q = query.trimmingCharacters(in: .whitespaces).lowercased()
                    let matchQ = q.isEmpty || item.title.lowercased().contains(q) || item.community.lowercased().contains(q) || item.body.lowercased().contains(q)
                    return matchTab && matchQ
                }
                let filtered: [SquadThreadItem] = {
                    switch feedSort {
                    case "Top": return baseFiltered.sorted { ($0.score - $0.downvotes) > ($1.score - $1.downvotes) }
                    case "New": return baseFiltered.sorted { ($0.timeAgo == "now" ? 1 : 0) > ($1.timeAgo == "now" ? 1 : 0) }
                    case "Rising":
                        return baseFiltered.sorted {
                            (($0.timeAgo == "now" ? 10_000 : 0) + ($0.commentCount + $0.reposts) * 2 + ($0.score - $0.downvotes) / 4) >
                            (($1.timeAgo == "now" ? 10_000 : 0) + ($1.commentCount + $1.reposts) * 2 + ($1.score - $1.downvotes) / 4)
                        }
                    default:
                        let scored = baseFiltered.map { sq -> (SquadThreadItem, Double) in
                            if sq.timeAgo == "now" { return (sq, 1_000_000) }
                            let topics = inferPostTopics(topic: sq.flair, community: sq.community, body: "\(sq.title) \(sq.body)")
                            let (overlap, tw) = computeTopicAffinityInputs(signals: rankingSignals, topics: topics)
                            let joinedBoost = (sq.joined || rankingSignals.joinedSquads.contains(sq.community.lowercased())) ? 0.65 : 0.0
                            let s = KruzRustEngine.rankSquadHotV16(
                                SquadRankInputV16(
                                    upvotes: Double(max(0, sq.score)),
                                    downvotes: Double(max(0, sq.downvotes)),
                                    comments: Double(sq.commentCount),
                                    dwellSecs: Double(sq.avgDwellMs) / 1000.0,
                                    interestMatch: overlap * 0.5 + tw * 0.5 + joinedBoost,
                                    ageHours: parseRelativeAgeHours(sq.timeAgo)
                                )
                            )
                            return (sq, s)
                        }
                        return scored.sorted { $0.1 > $1.1 }.map { $0.0 }
                    }
                }()
                let indexById = Dictionary(uniqueKeysWithValues: threads.enumerated().map { ($1.id, $0) })

                if filtered.isEmpty {
                    VStack(spacing: 8) {
                        Text("No Squad threads yet")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                        Text("Tap + to start a discussion or create a new community.")
                            .font(.system(size: 13))
                            .foregroundColor(palette.inkMuted)
                    }
                    .padding(40)
                } else if layoutMode.isTabletOrWide {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 320), spacing: 12)], spacing: 12) {
                        ForEach(filtered) { item in
                            if let idx = indexById[item.id] {
                                squadCard(item: $threads[idx])
                                    .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                                    .onAppear {
                                        KruzFeedTelemetry.shared.onCardEnter(
                                            postId: item.id,
                                            authorHandle: item.author,
                                            topics: inferPostTopics(topic: item.flair, community: item.community, body: "\(item.title) \(item.body)")
                                        )
                                    }
                                    .onDisappear {
                                        KruzFeedTelemetry.shared.onCardExit(postId: item.id)
                                    }
                            }
                        }
                    }
                    .padding(14)
                } else {
                    ForEach(filtered) { item in
                        if let idx = indexById[item.id] {
                            squadCard(item: $threads[idx])
                                .onAppear {
                                    KruzFeedTelemetry.shared.onCardEnter(
                                        postId: item.id,
                                        authorHandle: item.author,
                                        topics: inferPostTopics(topic: item.flair, community: item.community, body: "\(item.title) \(item.body)")
                                    )
                                }
                                .onDisappear {
                                    KruzFeedTelemetry.shared.onCardExit(postId: item.id)
                                }
                        }
                    }
                }
            }
            .padding(.bottom, 84)
        }
        .refreshable { onRefresh?() }
        .background(palette.bgCanvas)
    }

    private func squadCard(item: Binding<SquadThreadItem>) -> some View {
        let val = item.wrappedValue
        return VStack(alignment: .leading, spacing: 8) {
            HStack {
                Button { openCommunitySlug = val.community } label: {
                    HStack(spacing: 7) {
                        KruzAvatar(
                            initials: String(val.community.dropFirst(2).prefix(2)).uppercased(),
                            colorHex: val.anonymousMask ? 0x2C2C32 : 0x1E293B,
                            imageName: val.avatarImage,
                            avatarUrl: val.communityAvatarUrl,
                            size: 22
                        )
                        Text("\(val.community) · \(val.timeAgo)")
                            .font(.system(size: 12.5, weight: .semibold))
                            .foregroundColor(palette.inkPrimary)
                    }
                }
                .buttonStyle(.plain)
                Spacer()
                Button {
                    item.wrappedValue.joined.toggle()
                    let joining = item.wrappedValue.joined
                    Task {
                        _ = joining
                            ? await KruzBackendClient.shared.joinCommunity(slug: val.community)
                            : await KruzBackendClient.shared.leaveCommunity(slug: val.community)
                    }
                } label: {
                    Text(val.joined ? "Joined" : "Join")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(val.joined ? palette.inkMuted : palette.inkPrimary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 4)
                        .overlay(Capsule().stroke(val.joined ? .clear : palette.borderStrong, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }

            if let origin = val.crosspostOriginCommunity {
                HStack(spacing: 4) {
                    Image(systemName: "arrow.2.squarepath")
                    Text("Crossposted from \(origin) · u/\(val.crosspostOriginAuthor ?? val.author)")
                }
                .font(.system(size: 11.5))
                .foregroundColor(palette.inkMuted)
            }

            Button { openPostId = val.id } label: {
                VStack(alignment: .leading, spacing: 6) {
                    Text(val.title)
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .multilineTextAlignment(.leading)

                    if !val.flair.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && val.flair.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() != "null" {
                        let isAnonFlair = val.anonymousMask || val.flair.lowercased() == "anonymous"
                        KruzFlairPill(
                            palette: palette,
                            name: val.flair,
                            bgColorHex: isAnonFlair ? "#FF4F04" : val.flairColor,
                            textColorHex: isAnonFlair ? "#FFFFFF" : val.flairTextColor,
                            onTap: {
                                initialCommunityFlairFilter = val.flair
                                openCommunitySlug = val.community
                            }
                        )
                    }

                    if !val.body.isEmpty {
                        Text(val.body)
                            .font(.system(size: 14))
                            .foregroundColor(palette.inkSecondary)
                            .lineLimit(3)
                            .multilineTextAlignment(.leading)
                    }

                    ForEach(val.effectiveMedia) { m in
                        KruzMediaFrame(imageName: m.imageName.isEmpty ? nil : m.imageName, urlString: m.url, isVideo: m.isVideo)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .buttonStyle(.plain)

            HStack(spacing: 6) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        HStack(spacing: 6) {
                            Button {
                                let prev = val.userVote
                                let next = nextSquadVote(current: prev, direction: 1)
                                let upDelta = (next == 1 ? 1 : 0) - (prev == 1 ? 1 : 0)
                                let downDelta = (next == -1 ? 1 : 0) - (prev == -1 ? 1 : 0)
                                item.wrappedValue.score = max(0, val.score + upDelta)
                                item.wrappedValue.downvotes = max(0, val.downvotes + downDelta)
                                item.wrappedValue.userVote = next
                                Task { _ = await KruzBackendClient.shared.setSquadVote(postId: val.id, direction: next) }
                            } label: {
                                Image(systemName: val.userVote == 1 ? "arrowshape.up.fill" : "arrowshape.up")
                                    .foregroundColor(val.userVote == 1 ? palette.upvote : palette.inkSecondary)
                            }
                            Text(KruzFormat.compactCount(val.score))
                                .font(.system(size: 12.5, weight: .semibold))
                                .monospacedDigit()
                                .foregroundColor(val.userVote == 1 ? palette.upvote : (val.userVote == -1 ? palette.downvote : palette.inkSecondary))
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                            Button {
                                let prev = val.userVote
                                let next = nextSquadVote(current: prev, direction: -1)
                                let upDelta = (next == 1 ? 1 : 0) - (prev == 1 ? 1 : 0)
                                let downDelta = (next == -1 ? 1 : 0) - (prev == -1 ? 1 : 0)
                                item.wrappedValue.score = max(0, val.score + upDelta)
                                item.wrappedValue.downvotes = max(0, val.downvotes + downDelta)
                                item.wrappedValue.userVote = next
                                Task { _ = await KruzBackendClient.shared.setSquadVote(postId: val.id, direction: next) }
                            } label: {
                                Image(systemName: val.userVote == -1 ? "arrowshape.down.fill" : "arrowshape.down")
                                    .foregroundColor(val.userVote == -1 ? palette.downvote : palette.inkSecondary)
                            }
                        }
                        .padding(.horizontal, 10)
                        .frame(height: 30)
                        .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))

                        Button { openPostId = val.id } label: {
                            HStack(spacing: 5) {
                                Image(systemName: "bubble.left")
                                Text(KruzFormat.compactCount(max(val.commentCount, val.comments.reduce(0) { $0 + countTree($1) })))
                                    .monospacedDigit()
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                            }
                            .font(.system(size: 12.5, weight: .semibold))
                            .foregroundColor(palette.inkSecondary)
                            .padding(.horizontal, 10)
                            .frame(height: 30)
                            .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                        }
                        .buttonStyle(.plain)

                        if !val.anonymousMask && !currentUserHandle.isEmpty && val.author.caseInsensitiveCompare(currentUserHandle) == .orderedSame,
                           let cb = onOpenPostAnalytics {
                            Button { cb(val.id) } label: {
                                HStack(spacing: 4) {
                                    KruzViewsBarsIcon(size: 13, color: palette.inkSecondary)
                                    Text(KruzFormat.compactCount(val.views))
                                        .monospacedDigit()
                                        .lineLimit(1)
                                        .fixedSize(horizontal: true, vertical: false)
                                }
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(palette.inkSecondary)
                                .padding(.horizontal, 9)
                                .frame(height: 30)
                                .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                Button {
                    item.wrappedValue.bookmarked.toggle()
                    let bm = item.wrappedValue.bookmarked
                    Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: val.id, kind: "bookmark", active: bm) }
                } label: {
                    Image(systemName: val.bookmarked ? "bookmark.fill" : "bookmark")
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundColor(val.bookmarked ? palette.brand : palette.inkSecondary)
                        .frame(width: 30, height: 30)
                        .overlay(Circle().stroke(palette.borderHairline, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .fixedSize()

                Button {
                    if val.crosspostedTo != nil || val.crosspostSourceId != nil {
                        uncrosspostThread(val)
                    } else {
                        crosspostTarget = val
                    }
                } label: {
                    Image(systemName: val.crosspostedTo != nil || val.crosspostSourceId != nil ? "arrow.uturn.backward" : "arrowshape.turn.up.right")
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundColor(val.crosspostedTo != nil || val.crosspostSourceId != nil ? palette.brand : palette.inkSecondary)
                        .frame(width: 34, height: 30)
                        .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .fixedSize()
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }
    }

    private func crosspostThread(_ source: SquadThreadItem, to targetCommunity: String) {
        let copy = SquadThreadItem(
            id: "sq-xp-\(UUID().uuidString)",
            community: targetCommunity,
            author: "you",
            campus: source.campus,
            timeAgo: "now",
            flair: source.flair,
            anonymousMask: false,
            title: source.title,
            body: source.body,
            avatarImage: source.avatarImage,
            imageName: source.imageName,
            mediaItems: source.mediaItems,
            score: 1,
            userVote: 1,
            joined: true,
            commentCount: 0,
            comments: [],
            crosspostSourceId: source.id,
            crosspostOriginCommunity: source.community,
            crosspostOriginAuthor: source.author
        )
        if let idx = threads.firstIndex(where: { $0.id == source.id }) {
            threads[idx].crosspostedTo = targetCommunity
        }
        threads.insert(copy, at: 0)
        if let uid = KruzBackendClient.shared.currentUserId {
            Task {
                _ = await KruzBackendClient.shared.insertRow("posts", payload: [
                    "author_id": uid,
                    "kind": "squad",
                    "community_slug": targetCommunity,
                    "title": source.title,
                    "body": source.body,
                    "campus": source.campus,
                    "crosspost_source_id": source.id,
                    "crosspost_origin_community": source.community,
                    "crosspost_origin_author": source.author,
                ])
            }
        }
        onToast?("Crossposted to \(targetCommunity)")
    }

    private func uncrosspostThread(_ item: SquadThreadItem) {
        let sourceId = item.crosspostSourceId ?? item.id
        let removedIds = Set(
            threads
                .filter { $0.crosspostSourceId == sourceId || (item.crosspostSourceId != nil && $0.id == item.id) }
                .map { $0.id }
        )
        threads.removeAll { removedIds.contains($0.id) }
        if let idx = threads.firstIndex(where: { $0.id == sourceId }) {
            threads[idx].crosspostedTo = nil
        }
        if let openId = openPostId, removedIds.contains(openId) {
            openPostId = nil
        }
    }

    private func detailView(item: Binding<SquadThreadItem>) -> some View {
        let p = item.wrappedValue
        let totalCount = max(p.commentCount, p.comments.reduce(0) { $0 + countTree($1) })
        let isAnonFlair = p.anonymousMask || p.flair.lowercased() == "anonymous"

        return VStack(spacing: 0) {
            HStack(spacing: 10) {
                Button { openPostId = nil; replyToCommentId = nil } label: {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 34, height: 34)
                        .background(palette.bgCard)
                        .clipShape(Circle())
                }
                Button { openCommunitySlug = p.community } label: {
                    HStack(spacing: 8) {
                        KruzAvatar(
                            initials: String(p.community.dropFirst(2).prefix(2)).uppercased(),
                            colorHex: p.anonymousMask ? 0x2C2C32 : 0x1E293B,
                            imageName: p.avatarImage,
                            avatarUrl: p.communityAvatarUrl,
                            size: 28
                        )
                        VStack(alignment: .leading, spacing: 1) {
                            Text(p.community).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                            Text("\(p.campus) · Squad").font(.system(size: 11.5)).foregroundColor(palette.inkMuted)
                        }
                    }
                }
                .buttonStyle(.plain)
                Spacer()
                Button {
                    item.wrappedValue.joined.toggle()
                    let joining = item.wrappedValue.joined
                    Task {
                        _ = joining
                            ? await KruzBackendClient.shared.joinCommunity(slug: p.community)
                            : await KruzBackendClient.shared.leaveCommunity(slug: p.community)
                    }
                } label: {
                    Text(p.joined ? "Joined" : "Join")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(p.joined ? palette.inkSecondary : palette.btnSolidInk)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 6)
                        .background(p.joined ? palette.bgCard : palette.btnSolidBg)
                        .clipShape(Capsule())
                }
            }
            .padding(.horizontal, 14)
            .frame(height: 54)

            ScrollViewReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        VStack(alignment: .leading, spacing: 11) {
                        HStack {
                            HStack(spacing: 8) {
                                if p.anonymousMask {
                                    Image(systemName: "eye.slash")
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundColor(palette.inkPrimary)
                                        .frame(width: 24, height: 24)
                                        .background(palette.bgCard)
                                        .clipShape(Circle())
                                } else {
                                    KruzAvatar(initials: String(p.author.prefix(2)).uppercased(), colorHex: 0x2C2C32, avatarUrl: p.authorAvatarUrl, size: 24, isSquare: p.authorIsSquare)
                                }
                                Button { if !p.anonymousMask { onOpenProfile(p.author) } } label: {
                                    Text("u/\(p.author)").font(.system(size: 13, weight: .semibold)).foregroundColor(palette.inkPrimary)
                                }
                                .buttonStyle(.plain)
                                Text("· \(p.timeAgo)").font(.system(size: 12)).foregroundColor(palette.inkMuted)
                            }
                            Spacer()
                            if !p.flair.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && p.flair.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() != "null" {
                                KruzFlairPill(
                                    palette: palette,
                                    name: p.flair,
                                    bgColorHex: isAnonFlair ? "#FF4F04" : p.flairColor,
                                    textColorHex: isAnonFlair ? "#FFFFFF" : p.flairTextColor,
                                    onTap: {
                                        initialCommunityFlairFilter = p.flair
                                        openCommunitySlug = p.community
                                    }
                                )
                            }
                        }
                        Text(p.title).font(.system(size: 19, weight: .bold)).foregroundColor(palette.inkPrimary)
                        if !p.body.isEmpty {
                            Text(p.body).font(.system(size: 14.5)).foregroundColor(palette.inkSecondary)
                        }
                        ForEach(p.effectiveMedia) { m in
                            KruzMediaFrame(imageName: m.imageName.isEmpty ? nil : m.imageName, urlString: m.url, isVideo: m.isVideo)
                        }
                        HStack(spacing: 6) {
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 6) {
                                    Text("↑ \(KruzFormat.compactCount(p.score)) ↓")
                                        .font(.system(size: 12.5, weight: .bold))
                                        .monospacedDigit()
                                        .lineLimit(1)
                                        .fixedSize(horizontal: true, vertical: false)
                                        .padding(.horizontal, 10).frame(height: 34)
                                        .background(palette.bgCard).clipShape(Capsule())
                                    Label(KruzFormat.compactCount(totalCount), systemImage: "bubble.left")
                                        .font(.system(size: 12.5, weight: .semibold))
                                        .monospacedDigit()
                                        .lineLimit(1)
                                        .fixedSize(horizontal: true, vertical: false)
                                        .padding(.horizontal, 10).frame(height: 34)
                                        .background(palette.bgCard).clipShape(Capsule())
                                    if !p.anonymousMask && !currentUserHandle.isEmpty && p.author.caseInsensitiveCompare(currentUserHandle) == .orderedSame,
                                       let cb = onOpenPostAnalytics {
                                        Button { cb(p.id) } label: {
                                            HStack(spacing: 4) {
                                                KruzViewsBarsIcon(size: 13, color: palette.inkSecondary)
                                                Text(KruzFormat.compactCount(p.views))
                                                    .monospacedDigit()
                                                    .lineLimit(1)
                                                    .fixedSize(horizontal: true, vertical: false)
                                            }
                                            .font(.system(size: 12.5, weight: .semibold))
                                            .padding(.horizontal, 10).frame(height: 34)
                                            .background(palette.bgCard).clipShape(Capsule())
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            Button { onShareThread(p) } label: {
                                Image(systemName: "square.and.arrow.up")
                                    .font(.system(size: 13, weight: .semibold))
                                    .frame(width: 34, height: 34)
                                    .background(palette.bgCard).clipShape(Circle())
                            }
                            .buttonStyle(.plain)
                            .fixedSize()
                        }
                        .foregroundColor(palette.inkPrimary)
                        .padding(.top, 4)
                    }
                    .padding(16)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.bgSubtle)
                    .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.borderHairline, lineWidth: 1))
                    .clipShape(RoundedRectangle(cornerRadius: 20))
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)

                    HStack {
                        HStack(spacing: 7) {
                            Text("Comments").font(.system(size: 14.5, weight: .heavy)).foregroundColor(palette.inkPrimary)
                            Text("\(totalCount)")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(palette.inkMuted)
                                .padding(.horizontal, 8).padding(.vertical, 2)
                                .background(palette.bgCard).clipShape(Capsule())
                        }
                        Spacer()
                        HStack(spacing: 2) {
                            ForEach(["Best", "Top", "New"], id: \.self) { m in
                                Button { sortMode = m } label: {
                                    Text(m)
                                        .font(.system(size: 12.5, weight: sortMode == m ? .bold : .medium))
                                        .foregroundColor(sortMode == m ? palette.inkPrimary : palette.inkMuted)
                                        .padding(.horizontal, 12).padding(.vertical, 5)
                                        .background(sortMode == m ? palette.bgCard : .clear)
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

                    ForEach(Array(p.comments.enumerated()), id: \.element.id) { idx, c in
                        commentBranch(c, depth: 0, threadBinding: item)
                            .id(c.id)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                        if idx < p.comments.count - 1 {
                            Rectangle().fill(palette.borderHairline).frame(height: 0.5).padding(.horizontal, 16)
                        }
                    }
                }
                .padding(.bottom, 24)
                }
                .onAppear {
                    if let cid = initialFocusCommentId, !cid.isEmpty {
                        highlightedCommentId = cid
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.16) {
                            withAnimation(.easeInOut(duration: 0.25)) {
                                proxy.scrollTo(cid, anchor: .center)
                            }
                        }
                        DispatchQueue.main.asyncAfter(deadline: .now() + 2.6) {
                            if highlightedCommentId == cid { highlightedCommentId = nil }
                        }
                    }
                }
                .onChange(of: focusCommentNonce) { _ in
                    guard let cid = initialFocusCommentId, !cid.isEmpty else { return }
                    highlightedCommentId = cid
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.16) {
                        withAnimation(.easeInOut(duration: 0.25)) {
                            proxy.scrollTo(cid, anchor: .center)
                        }
                    }
                    DispatchQueue.main.asyncAfter(deadline: .now() + 2.6) {
                        if highlightedCommentId == cid { highlightedCommentId = nil }
                    }
                }
            }

            VStack(spacing: 6) {
                if useMask {
                    HStack {
                        Label("Commenting anonymously", systemImage: "eye.slash.fill")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(palette.brand)
                        Spacer()
                        Button("Turn off") { useMask = false }
                            .font(.system(size: 12))
                            .foregroundColor(palette.inkMuted)
                    }
                    .padding(.horizontal, 4)
                }
                if let author = replyToAuthor, replyToCommentId != nil {
                    HStack {
                        Text("Replying to u/\(author)")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(palette.brand)
                        Spacer()
                        Button("Cancel") {
                            replyToCommentId = nil
                            replyToAuthor = nil
                        }
                        .font(.system(size: 12))
                        .foregroundColor(palette.inkMuted)
                    }
                    .padding(.horizontal, 4)
                }
                HStack(spacing: 8) {
                    Button { useMask.toggle() } label: {
                        Image(systemName: useMask ? "eye.slash.fill" : "eye.slash")
                            .foregroundColor(useMask ? palette.brand : palette.inkSecondary)
                            .frame(width: 36, height: 36)
                            .background(useMask ? palette.brand.opacity(0.16) : palette.bgCard)
                            .clipShape(Circle())
                    }
                    TextField(useMask ? "Add anonymous comment..." : "Add a comment...", text: $commentDraft)
                        .font(.system(size: 14))
                        .padding(.horizontal, 14).padding(.vertical, 8)
                        .background(palette.bgCard).clipShape(Capsule())
                    let canSend = !commentDraft.trimmingCharacters(in: .whitespaces).isEmpty
                    Button {
                        let t = commentDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !t.isEmpty else { return }
                        let tempId = UUID().uuidString
                        let newC = SquadCommentItem(
                            id: tempId,
                            authorId: KruzBackendClient.shared.currentUserId ?? "",
                            author: useMask ? "Anonymous" : "you",
                            campus: campus,
                            timeAgo: "now",
                            body: t,
                            score: 1,
                            isOp: false,
                            anonymousMask: useMask
                        )
                        if let pid = replyToCommentId,
                           insertSquadComment(into: &item.wrappedValue.comments, parentId: pid, newComment: newC) {
                            // nested under target comment
                        } else {
                            item.wrappedValue.comments.append(newC)
                        }
                        item.wrappedValue.commentCount += 1
                        let rawParent = replyToCommentId
                        let resolvedParent = rawParent.map { tempToRealCommentIds[$0] ?? $0 }
                        let mask = useMask
                        commentDraft = ""
                        replyToCommentId = nil
                        replyToAuthor = nil
                        Task {
                            if let row = await KruzBackendClient.shared.insertComment(postId: p.id, body: t, parentId: resolvedParent, anonymousMask: mask),
                               let realId = row["id"] as? String, !realId.isEmpty {
                                await MainActor.run {
                                    tempToRealCommentIds[tempId] = realId
                                    mutateSquadComment(in: &item.wrappedValue.comments, id: tempId) { c in c.id = realId }
                                }
                            }
                        }
                    } label: {
                        Image(systemName: "arrow.up")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundColor(canSend ? .white : palette.inkMuted)
                            .frame(width: 36, height: 36)
                            .background(canSend ? palette.brand : palette.bgCard)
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
    }

    private func nextSquadVote(current: Int, direction: Int) -> Int {
        current == direction ? 0 : direction
    }

    private func commentBranch(_ comment: SquadCommentItem, depth: Int, threadBinding: Binding<SquadThreadItem>) -> AnyView {
        let isCollapsed = collapsedIds.contains(comment.id)
        let vote = commentVotes[comment.id] ?? comment.userVote
        let score = max(0, comment.score + (vote == 1 ? 1 : 0) - (comment.userVote == 1 ? 1 : 0))
        let hasChildren = !comment.children.isEmpty
        let drawRail = hasChildren && depth < 4
        let railColor = comment.isOp ? palette.brand.opacity(0.42) : (depth == 0 ? palette.borderStrong : palette.borderHairline)
        let isSelfComment = !comment.authorId.isEmpty && comment.authorId == KruzBackendClient.shared.currentUserId

        if isCollapsed {
            return AnyView(
                Button { collapsedIds.remove(comment.id) } label: {
                    HStack(spacing: 7) {
                        Image(systemName: "plus").font(.system(size: 11, weight: .bold)).foregroundColor(palette.brand)
                        Text(comment.author).fontWeight(.bold).foregroundColor(palette.inkPrimary)
                        if comment.isOp {
                            Text("OP").font(.system(size: 10, weight: .heavy)).foregroundColor(palette.brand)
                                .padding(.horizontal, 6).padding(.vertical, 1).background(palette.brand.opacity(0.16)).clipShape(Capsule())
                        }
                        Text("· \(comment.timeAgo)").foregroundColor(palette.inkMuted)
                        Spacer()
                        Text("+\(countTree(comment))").font(.system(size: 11, weight: .bold)).foregroundColor(palette.inkSecondary)
                            .padding(.horizontal, 7).padding(.vertical, 2).background(palette.bgCard).clipShape(Capsule())
                    }
                    .font(.system(size: 12.5))
                    .padding(.horizontal, 12).padding(.vertical, 8)
                    .background(palette.bgSubtle).clipShape(RoundedRectangle(cornerRadius: 12))
                }
                .buttonStyle(.plain)
            )
        }

        return AnyView(
            VStack(alignment: .leading, spacing: 5) {
                Button { collapsedIds.insert(comment.id) } label: {
                    HStack(spacing: 8) {
                        if comment.anonymousMask {
                            Image(systemName: "eye.slash")
                                .font(.system(size: 11, weight: .semibold)).foregroundColor(palette.inkPrimary)
                                .frame(width: 24, height: 24).background(palette.bgCard).clipShape(Circle())
                        } else {
                            KruzAvatar(initials: String(comment.author.prefix(2)).uppercased(), colorHex: 0x2C2C32, avatarUrl: comment.authorAvatarUrl, size: 24, isSquare: comment.authorIsSquare)
                        }
                        Text(comment.author).font(.system(size: 13, weight: .bold)).foregroundColor(palette.inkPrimary)
                        if comment.isOp {
                            Text("OP").font(.system(size: 10, weight: .heavy)).foregroundColor(palette.brand)
                                .padding(.horizontal, 6).padding(.vertical, 1.5).background(palette.brand.opacity(0.16)).clipShape(Capsule())
                        }
                        Text("· \(comment.timeAgo)").font(.system(size: 12)).foregroundColor(palette.inkMuted)
                        Spacer()
                    }
                }
                .buttonStyle(.plain)

                HStack(alignment: .top, spacing: 8) {
                    if drawRail {
                        RoundedRectangle(cornerRadius: 2).fill(railColor).frame(width: 1.5).frame(maxHeight: .infinity).padding(.horizontal, 11.25)
                    } else {
                        Spacer().frame(width: 24)
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        let commentBodyText = comment.linkPreview != nil ? kruzStripPreviewURL(from: comment.body, previewUrl: comment.linkPreview?.url) : comment.body
                        if !commentBodyText.isEmpty {
                            KruzRichEmojiText(text: commentBodyText, fontSize: 14, color: palette.inkPrimary)
                        }
                        if let mUrl = comment.mediaUrl, !mUrl.isEmpty {
                            #if canImport(UIKit)
                            KruzAnimatedGifView(urlString: mUrl, contentMode: .scaleAspectFill)
                                .frame(maxWidth: 220, maxHeight: 170)
                                .clipShape(RoundedRectangle(cornerRadius: 12))
                            #else
                            AsyncImage(url: URL(string: mUrl)) { $0.resizable().scaledToFill() } placeholder: { Color.white.opacity(0.06) }
                                .frame(maxWidth: 220, maxHeight: 170)
                                .clipShape(RoundedRectangle(cornerRadius: 12))
                            #endif
                        }
                        if let clp = comment.linkPreview {
                            KruzLinkPreviewCard(palette: palette, preview: clp, compact: true)
                        }
                        HStack(spacing: 16) {
                            HStack(spacing: 5) {
                                Button {
                                    commentVotes[comment.id] = nextSquadVote(current: vote, direction: 1)
                                    Task { _ = await KruzBackendClient.shared.toggleCommentEngagement(commentId: comment.id, kind: "like") }
                                } label: {
                                    Image(systemName: vote == 1 ? "arrowshape.up.fill" : "arrowshape.up")
                                        .foregroundColor(vote == 1 ? palette.upvote : palette.inkSecondary)
                                }
                                Text("\(score)").font(.system(size: 12, weight: .bold))
                                    .foregroundColor(vote == 1 ? palette.upvote : (vote == -1 ? palette.downvote : palette.inkSecondary))
                                Button { commentVotes[comment.id] = nextSquadVote(current: vote, direction: -1) } label: {
                                    Image(systemName: vote == -1 ? "arrowshape.down.fill" : "arrowshape.down")
                                        .foregroundColor(vote == -1 ? palette.downvote : palette.inkSecondary)
                                }
                            }
                            Button {
                                replyToCommentId = comment.id
                                replyToAuthor = comment.author
                            } label: {
                                Label("Reply", systemImage: "bubble.left")
                                    .font(.system(size: 12.5, weight: .semibold))
                                    .foregroundColor(palette.inkSecondary)
                            }
                            if isSelfComment {
                                Button {
                                    let prevComments = threadBinding.wrappedValue.comments
                                    let prevCount = threadBinding.wrappedValue.commentCount
                                    let targetId = comment.id
                                    let targetBody = comment.body
                                    let postId = threadBinding.wrappedValue.id
                                    let removed = removeSquadComment(in: &threadBinding.wrappedValue.comments, id: targetId)
                                    threadBinding.wrappedValue.commentCount = max(0, prevCount - removed)
                                    if replyToCommentId == targetId {
                                        replyToCommentId = nil
                                        replyToAuthor = nil
                                    }
                                    let resolvedId = tempToRealCommentIds[targetId] ?? targetId
                                    Task {
                                        let ok = await KruzBackendClient.shared.deleteOwnCommentAny(commentId: resolvedId, postId: postId, body: targetBody)
                                        await MainActor.run {
                                            if !ok {
                                                threadBinding.wrappedValue.comments = prevComments
                                                threadBinding.wrappedValue.commentCount = prevCount
                                            }
                                        }
                                    }
                                } label: {
                                    Text("Delete")
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundColor(palette.crimson)
                                }
                            }
                            Button { collapsedIds.insert(comment.id) } label: {
                                Label("Hide", systemImage: "minus").font(.system(size: 11.5)).foregroundColor(palette.inkMuted)
                            }
                            Spacer()
                        }
                        ForEach(comment.children) { child in
                            commentBranch(child, depth: depth + 1, threadBinding: threadBinding)
                        }
                    }
                }
            }
            .padding(.top, depth > 0 ? 10 : 0)
            .padding(highlightedCommentId == comment.id ? 8 : 0)
            .background(
                RoundedRectangle(cornerRadius: 12)
                    .fill(highlightedCommentId == comment.id ? palette.brand.opacity(0.12) : Color.clear)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 12)
                    .stroke(highlightedCommentId == comment.id ? palette.brand.opacity(0.62) : Color.clear, lineWidth: 1)
            )
            .id(comment.id)
        )
    }

    private func insertSquadComment(into list: inout [SquadCommentItem], parentId: String, newComment: SquadCommentItem) -> Bool {
        for i in list.indices {
            if list[i].id == parentId {
                list[i].children.append(newComment)
                return true
            }
            if !list[i].children.isEmpty && insertSquadComment(into: &list[i].children, parentId: parentId, newComment: newComment) {
                return true
            }
        }
        return false
    }

    private func mutateSquadComment(in list: inout [SquadCommentItem], id: String, transform: (inout SquadCommentItem) -> Void) {
        for i in list.indices {
            if list[i].id == id {
                transform(&list[i])
                return
            }
            if !list[i].children.isEmpty {
                mutateSquadComment(in: &list[i].children, id: id, transform: transform)
            }
        }
    }

    @discardableResult
    private func removeSquadComment(in list: inout [SquadCommentItem], id: String) -> Int {
        var removed = 0
        var next: [SquadCommentItem] = []
        for var item in list {
            if item.id == id {
                removed += countTree(item)
            } else {
                if !item.children.isEmpty {
                    removed += removeSquadComment(in: &item.children, id: id)
                }
                next.append(item)
            }
        }
        list = next
        return removed
    }
}
