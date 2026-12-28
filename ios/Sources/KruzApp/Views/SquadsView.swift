import SwiftUI

struct SquadsView: View {
    let palette: KruzPalette
    @Binding var threads: [SquadThreadItem]
    @Binding var communitiesList: [CommunityItem]
    @Binding var openPostId: String?
    var initialFocusCommentId: String? = nil
    var focusCommentNonce: Int = 0
    let campus: String
    var onOpenProfile: (String) -> Void = { _ in }
    var onOpenPostMarket: (SquadThreadItem) -> Void = { _ in }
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
    @State private var highlightedCommentId: String? = nil
    @State private var useMask = false
    @State private var crosspostTarget: SquadThreadItem? = nil
    @State private var openCommunitySlug: String? = nil
    @State private var showCreateCommunity = false
    @State private var editingCommunity: CommunityItem? = nil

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
        Group {
            if let slug = openCommunitySlug,
               let cIdx = communitiesList.firstIndex(where: { $0.slug.caseInsensitiveCompare(slug) == .orderedSame }) {
                CommunityDetailView(
                    palette: palette,
                    community: $communitiesList[cIdx],
                    threads: $threads,
                    onOpenThread: { tid in
                        openCommunitySlug = nil
                        openPostId = tid
                    },
                    onEditCommunity: { editingCommunity = communitiesList[cIdx] },
                    onBack: { openCommunitySlug = nil },
                    onToast: { onToast?($0) }
                )
            } else if let activeId = openPostId, let idx = threads.firstIndex(where: { $0.id == activeId }) {
                KruzCenteredFeedContainer {
                    detailView(item: $threads[idx])
                }
            } else {
                listView
            }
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

                let filtered = threads.filter { item in
                    let matchTab = selected == "Popular" || item.community.caseInsensitiveCompare(selected) == .orderedSame
                    let q = query.trimmingCharacters(in: .whitespaces).lowercased()
                    let matchQ = q.isEmpty || item.title.lowercased().contains(q) || item.community.lowercased().contains(q) || item.body.lowercased().contains(q)
                    return matchTab && matchQ
                }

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
                            if let idx = threads.firstIndex(where: { $0.id == item.id }) {
                                squadCard(item: $threads[idx])
                                    .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                            }
                        }
                    }
                    .padding(14)
                } else {
                    ForEach(filtered) { item in
                        if let idx = threads.firstIndex(where: { $0.id == item.id }) {
                            squadCard(item: $threads[idx])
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

            HStack(spacing: 8) {
                HStack(spacing: 6) {
                    Button {
                        let next = val.userVote == 1 ? 0 : 1
                        item.wrappedValue.score += (next - val.userVote)
                        item.wrappedValue.userVote = next
                        Task { _ = await KruzBackendClient.shared.setSquadVote(postId: val.id, direction: next) }
                    } label: {
                        Image(systemName: val.userVote == 1 ? "arrowshape.up.fill" : "arrowshape.up")
                            .foregroundColor(val.userVote == 1 ? palette.upvote : palette.inkSecondary)
                    }
                    Text("\(val.score)")
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundColor(val.userVote == 1 ? palette.upvote : (val.userVote == -1 ? palette.downvote : palette.inkSecondary))
                    Button {
                        let next = val.userVote == -1 ? 0 : -1
                        item.wrappedValue.score += (next - val.userVote)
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
                        Text("\(max(val.commentCount, val.comments.reduce(0) { $0 + countTree($1) }))")
                    }
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundColor(palette.inkSecondary)
                    .padding(.horizontal, 11)
                    .frame(height: 30)
                    .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                }
                .buttonStyle(.plain)

                Spacer()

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
                        .padding(.horizontal, 11)
                        .frame(height: 30)
                        .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                }
                .buttonStyle(.plain)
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
                                    KruzAvatar(initials: String(p.author.prefix(2)).uppercased(), colorHex: 0x2C2C32, avatarUrl: p.authorAvatarUrl, size: 24)
                                }
                                Button { if !p.anonymousMask { onOpenProfile(p.author) } } label: {
                                    Text("u/\(p.author)").font(.system(size: 13, weight: .semibold)).foregroundColor(palette.inkPrimary)
                                }
                                .buttonStyle(.plain)
                                Text("· \(p.timeAgo)").font(.system(size: 12)).foregroundColor(palette.inkMuted)
                            }
                            Spacer()
                            Text(p.flair)
                                .font(.system(size: 11.5, weight: .semibold))
                                .foregroundColor(isAnonFlair ? palette.brand : palette.inkSecondary)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 3.5)
                                .background(isAnonFlair ? palette.brand.opacity(0.14) : palette.bgCard)
                                .clipShape(Capsule())
                        }
                        Text(p.title).font(.system(size: 19, weight: .bold)).foregroundColor(palette.inkPrimary)
                        if !p.body.isEmpty {
                            Text(p.body).font(.system(size: 14.5)).foregroundColor(palette.inkSecondary)
                        }
                        ForEach(p.effectiveMedia) { m in
                            KruzMediaFrame(imageName: m.imageName.isEmpty ? nil : m.imageName, urlString: m.url, isVideo: m.isVideo)
                        }
                        HStack(spacing: 8) {
                            Text("↑ \(p.score) ↓")
                                .font(.system(size: 12.5, weight: .bold))
                                .padding(.horizontal, 11).frame(height: 34)
                                .background(palette.bgCard).clipShape(Capsule())
                            Label("\(totalCount)", systemImage: "bubble.left")
                                .font(.system(size: 12.5, weight: .semibold))
                                .padding(.horizontal, 11).frame(height: 34)
                                .background(palette.bgCard).clipShape(Capsule())
                            Spacer()
                            Button { onShareThread(p) } label: {
                                Image(systemName: "square.and.arrow.up")
                                    .font(.system(size: 13, weight: .semibold))
                                    .frame(width: 34, height: 34)
                                    .background(palette.bgCard).clipShape(Circle())
                            }
                            .buttonStyle(.plain)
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
                        commentBranch(c, depth: 0)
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
                        let newC = SquadCommentItem(
                            id: UUID().uuidString,
                            authorId: KruzBackendClient.shared.currentUserId ?? "",
                            author: useMask ? "Anonymous" : "you",
                            campus: campus,
                            timeAgo: "now",
                            body: t,
                            score: 1,
                            isOp: false,
                            anonymousMask: useMask
                        )
                        item.wrappedValue.comments.append(newC)
                        item.wrappedValue.commentCount += 1
                        let parent = replyToCommentId
                        let mask = useMask
                        commentDraft = ""
                        replyToCommentId = nil
                        Task { _ = await KruzBackendClient.shared.insertComment(postId: p.id, body: t, parentId: parent, anonymousMask: mask) }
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

    private func commentBranch(_ comment: SquadCommentItem, depth: Int) -> AnyView {
        let isCollapsed = collapsedIds.contains(comment.id)
        let vote = commentVotes[comment.id] ?? comment.userVote
        let score = comment.score + vote - comment.userVote
        let hasChildren = !comment.children.isEmpty
        let drawRail = hasChildren && depth < 4
        let railColor = comment.isOp ? palette.brand.opacity(0.42) : (depth == 0 ? palette.borderStrong : palette.borderHairline)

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
                        Text(comment.body).font(.system(size: 14)).foregroundColor(palette.inkPrimary)
                        HStack(spacing: 16) {
                            HStack(spacing: 5) {
                                Button {
                                    commentVotes[comment.id] = (vote == 1 ? 0 : 1)
                                    Task { _ = await KruzBackendClient.shared.toggleCommentEngagement(commentId: comment.id, kind: "like") }
                                } label: {
                                    Image(systemName: vote == 1 ? "arrowshape.up.fill" : "arrowshape.up")
                                        .foregroundColor(vote == 1 ? palette.upvote : palette.inkSecondary)
                                }
                                Text("\(score)").font(.system(size: 12, weight: .bold))
                                    .foregroundColor(vote == 1 ? palette.upvote : (vote == -1 ? palette.downvote : palette.inkSecondary))
                                Button { commentVotes[comment.id] = (vote == -1 ? 0 : -1) } label: {
                                    Image(systemName: vote == -1 ? "arrowshape.down.fill" : "arrowshape.down")
                                        .foregroundColor(vote == -1 ? palette.downvote : palette.inkSecondary)
                                }
                            }
                            Button { replyToCommentId = comment.id } label: {
                                Label("Reply", systemImage: "bubble.left")
                                    .font(.system(size: 12.5, weight: .semibold))
                                    .foregroundColor(palette.inkSecondary)
                            }
                            Button { collapsedIds.insert(comment.id) } label: {
                                Label("Hide", systemImage: "minus").font(.system(size: 11.5)).foregroundColor(palette.inkMuted)
                            }
                            Spacer()
                        }
                        ForEach(comment.children) { child in
                            commentBranch(child, depth: depth + 1)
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
}
