import SwiftUI

struct SquadsView: View {
    let palette: KruzPalette
    @Binding var threads: [SquadThreadItem]
    @Binding var openPostId: String?
    private var communities: [String] {
        var list = ["Popular"]
        for t in threads {
            if !list.contains(t.community) { list.append(t.community) }
        }
        return list
    }
    @State private var selected = "Popular"
    @State private var feedSort = "Hot"
    @State private var query = ""
    @State private var sortMode = "Best"
    @State private var showSortSheet = false
    @State private var collapsedIds: Set<String> = []
    @State private var commentVotes: [String: Int] = [:]
    @State private var commentDraft = ""
    @State private var useMask = false
    @State private var crosspostTarget: SquadThreadItem? = nil
    @State private var showCrosspostDialog = false

    private var crosspostCommunities: [String] {
        Array(Set(threads.map { $0.community })).sorted()
    }

    private let railColors: [Color] = [
        Color(hex: 0x1D9BF0),
        Color(hex: 0x8B5CF6),
        Color(hex: 0x00BA7C),
        Color(hex: 0xFF9F0A)
    ]

    private func countTree(_ c: SquadCommentItem) -> Int {
        1 + c.children.reduce(0) { $0 + countTree($1) }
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

    var body: some View {
        if let activeId = openPostId, let idx = threads.firstIndex(where: { $0.id == activeId }) {
            detailView(item: $threads[idx])
        } else {
            listView
        }
    }

    private var listView: some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                // Search communities bar
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass").font(.system(size: 14)).foregroundColor(palette.inkMuted)
                    TextField("Search communities", text: $query)
                        .font(.system(size: 13.5))
                        .foregroundColor(palette.inkPrimary)
                }
                .padding(.horizontal, 12)
                .frame(height: 36)
                .background(palette.bgSubtle)
                .clipShape(Capsule())
                .padding(.horizontal, 14)
                .padding(.top, 10)
                .padding(.bottom, 4)

                // Underline community tabs
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 18) {
                        ForEach(communities, id: \.self) { c in
                            Button { selected = c } label: {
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

                // Built-in Hot / New / Top / Rising sort menu
                HStack(spacing: 12) {
                    Menu {
                        ForEach(["Hot", "New", "Top", "Rising"], id: \.self) { s in
                            Button {
                                feedSort = s
                            } label: {
                                Label(s, systemImage: feedSort == s ? "checkmark" : (s == "Hot" ? "flame" : s == "New" ? "clock" : s == "Top" ? "chart.line.uptrend.xyaxis" : "sparkles"))
                            }
                        }
                    } label: {
                        HStack(spacing: 4) {
                            Text(feedSort)
                                .font(.system(size: 13, weight: .semibold))
                            Image(systemName: "chevron.down")
                                .font(.system(size: 10, weight: .bold))
                        }
                        .foregroundColor(palette.inkPrimary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(Capsule().fill(palette.bgCard))
                    }
                    Spacer()
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
                .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }

                ForEach($threads) { $item in
                    let matchTab = selected == "Popular" || item.community == selected
                    let q = query.trimmingCharacters(in: .whitespaces).lowercased()
                    let matchQ = q.isEmpty || item.title.lowercased().contains(q) || item.community.lowercased().contains(q)
                    if matchTab && matchQ {
                        Button { openPostId = item.id } label: {
                            VStack(alignment: .leading, spacing: 8) {
                                HStack {
                                    HStack(spacing: 7) {
                                        KruzAvatar(
                                            initials: String(item.community.dropFirst(2).prefix(2)).uppercased(),
                                            colorHex: item.anonymousMask ? 0x2C2C32 : 0x1E293B,
                                            imageName: item.avatarImage,
                                            size: 22
                                        )
                                        Text("\(item.community) · \(item.timeAgo)")
                                            .font(.system(size: 12.5, weight: .semibold))
                                            .foregroundColor(palette.inkPrimary)
                                    }
                                    Spacer()
                                    Button { item.joined.toggle() } label: {
                                        Text(item.joined ? "Joined" : "Join")
                                            .font(.system(size: 12, weight: .semibold))
                                            .foregroundColor(item.joined ? palette.inkMuted : palette.inkPrimary)
                                            .padding(.horizontal, 12)
                                            .padding(.vertical, 4)
                                            .overlay(Capsule().stroke(item.joined ? .clear : palette.borderStrong, lineWidth: 1))
                                    }
                                }

                                if let origin = item.crosspostOriginCommunity {
                                    HStack(spacing: 4) {
                                        Image(systemName: "arrow.2.squarepath")
                                        Text("Crossposted from \(origin) · u/\(item.crosspostOriginAuthor ?? item.author)")
                                    }
                                    .font(.system(size: 11.5))
                                    .foregroundColor(palette.inkMuted)
                                }
                                if let target = item.crosspostedTo {
                                    HStack(spacing: 6) {
                                        Image(systemName: "arrow.2.squarepath")
                                        Text("Crossposted to \(target)")
                                        Button("Undo") {
                                            uncrosspostThread(item)
                                        }
                                        .fontWeight(.bold)
                                        .foregroundColor(palette.brand)
                                    }
                                    .font(.system(size: 12))
                                    .foregroundColor(palette.inkMuted)
                                }

                                Text(item.title)
                                    .font(.system(size: 16, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                                    .multilineTextAlignment(.leading)

                                Text(item.body)
                                    .font(.system(size: 14))
                                    .foregroundColor(palette.inkSecondary)
                                    .lineLimit(2)

                                if let img = item.imageName {
                                    KruzMediaFrame(imageName: img)
                                }

                                HStack(spacing: 8) {
                                    HStack(spacing: 6) {
                                        Button {
                                            let next = item.userVote == 1 ? 0 : 1
                                            item.score += (next - item.userVote)
                                            item.userVote = next
                                        } label: {
                                            Image(systemName: item.userVote == 1 ? "arrowshape.up.fill" : "arrowshape.up")
                                                .foregroundColor(item.userVote == 1 ? palette.upvote : palette.inkSecondary)
                                        }
                                        Text("\(item.score)")
                                            .font(.system(size: 12.5, weight: .semibold))
                                            .foregroundColor(item.userVote == 1 ? palette.upvote : (item.userVote == -1 ? palette.downvote : palette.inkSecondary))
                                        Button {
                                            let next = item.userVote == -1 ? 0 : -1
                                            item.score += (next - item.userVote)
                                            item.userVote = next
                                        } label: {
                                            Image(systemName: item.userVote == -1 ? "arrowshape.down.fill" : "arrowshape.down")
                                                .foregroundColor(item.userVote == -1 ? palette.downvote : palette.inkSecondary)
                                        }
                                    }
                                    .padding(.horizontal, 10)
                                    .frame(height: 30)
                                    .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))

                                    HStack(spacing: 5) {
                                        Image(systemName: "bubble.left")
                                        Text("\(item.commentCount + item.comments.reduce(0) { $0 + countTree($1) })")
                                    }
                                    .font(.system(size: 12.5, weight: .semibold))
                                    .foregroundColor(palette.inkSecondary)
                                    .padding(.horizontal, 11)
                                    .frame(height: 30)
                                    .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))

                                    Spacer()

                                    Button {
                                        if item.crosspostedTo != nil || item.crosspostSourceId != nil {
                                            uncrosspostThread(item)
                                        } else {
                                            crosspostTarget = item
                                            showCrosspostDialog = true
                                        }
                                    } label: {
                                        HStack(spacing: 4) {
                                            Image(systemName: item.crosspostedTo != nil || item.crosspostSourceId != nil ? "arrow.uturn.backward" : "arrowshape.turn.up.right")
                                            if item.crosspostedTo != nil || item.crosspostSourceId != nil {
                                                Text("Uncrosspost")
                                            }
                                        }
                                        .font(.system(size: 12.5, weight: .semibold))
                                        .foregroundColor(item.crosspostedTo != nil || item.crosspostSourceId != nil ? palette.brand : palette.inkSecondary)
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
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .background(palette.bgCanvas)
        .confirmationDialog(
            "Crosspost to Squad",
            isPresented: $showCrosspostDialog,
            titleVisibility: .visible
        ) {
            if let source = crosspostTarget {
                ForEach(crosspostCommunities.filter { $0 != source.community }, id: \.self) { target in
                    Button(target) {
                        crosspostThread(source, to: target)
                        crosspostTarget = nil
                    }
                }
            }
            Button("Cancel", role: .cancel) { crosspostTarget = nil }
        }
    }

    private func avatarName(for author: String, anonymousMask: Bool) -> String? {
        return nil
    }

    private func detailView(item: Binding<SquadThreadItem>) -> some View {
        let p = item.wrappedValue
        let totalCount = p.commentCount + p.comments.reduce(0) { $0 + countTree($1) }
        let isAnonFlair = p.anonymousMask || p.flair.lowercased() == "anonymous"

        return VStack(spacing: 0) {
            HStack(spacing: 10) {
                Button { openPostId = nil } label: {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 34, height: 34)
                        .background(palette.bgCard)
                        .clipShape(Circle())
                }
                KruzAvatar(
                    initials: String(p.community.dropFirst(2).prefix(2)).uppercased(),
                    colorHex: p.anonymousMask ? 0x2C2C32 : 0x1E293B,
                    imageName: p.avatarImage,
                    size: 28
                )
                VStack(alignment: .leading, spacing: 1) {
                    Text(p.community).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                    Text("\(p.campus) · Squad").font(.system(size: 11.5)).foregroundColor(palette.inkMuted)
                }
                Spacer()
                Button { item.wrappedValue.joined.toggle() } label: {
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

            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    // Kruz Breathe 20pt matte OP card
                    VStack(alignment: .leading, spacing: 11) {
                        if let origin = p.crosspostOriginCommunity {
                            HStack(spacing: 4) {
                                Image(systemName: "arrow.2.squarepath")
                                Text("Crossposted from \(origin) · u/\(p.crosspostOriginAuthor ?? p.author)")
                            }
                            .font(.system(size: 12))
                            .foregroundColor(palette.inkMuted)
                        }
                        if let target = p.crosspostedTo {
                            HStack(spacing: 6) {
                                Image(systemName: "arrow.2.squarepath")
                                Text("Crossposted to \(target)")
                                Button("Undo") {
                                    uncrosspostThread(p)
                                }
                                .fontWeight(.bold)
                                .foregroundColor(palette.brand)
                            }
                            .font(.system(size: 12))
                            .foregroundColor(palette.inkMuted)
                        }
                        HStack {
                            HStack(spacing: 8) {
                                if p.anonymousMask {
                                    Image(systemName: "eye.slash")
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundColor(palette.inkPrimary)
                                        .frame(width: 24, height: 24)
                                        .background(palette.bgCard)
                                        .overlay(Circle().stroke(palette.borderHairline, lineWidth: 1))
                                        .clipShape(Circle())
                                } else {
                                    KruzAvatar(initials: String(p.author.prefix(2)).uppercased(), colorHex: 0x2C2C32, imageName: avatarName(for: p.author, anonymousMask: false), size: 24)
                                }
                                Text("u/\(p.author)").font(.system(size: 13, weight: .semibold)).foregroundColor(palette.inkPrimary)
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
                        Text(p.title)
                            .font(.system(size: 19, weight: .bold)).foregroundColor(palette.inkPrimary)
                        Text(p.body)
                            .font(.system(size: 14.5)).foregroundColor(palette.inkSecondary)
                        if let img = p.imageName { KruzMediaFrame(imageName: img) }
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
                            Button {
                                if p.crosspostedTo != nil || p.crosspostSourceId != nil {
                                    uncrosspostThread(p)
                                } else {
                                    crosspostTarget = p
                                    showCrosspostDialog = true
                                }
                            } label: {
                                HStack(spacing: 4) {
                                    Image(systemName: p.crosspostedTo != nil || p.crosspostSourceId != nil ? "arrow.uturn.backward" : "arrowshape.turn.up.right")
                                    if p.crosspostedTo != nil || p.crosspostSourceId != nil {
                                        Text("Uncrosspost")
                                    }
                                }
                                .font(.system(size: 12.5, weight: .semibold))
                                .foregroundColor(p.crosspostedTo != nil || p.crosspostSourceId != nil ? palette.brand : palette.inkPrimary)
                                .padding(.horizontal, 11).frame(height: 34)
                                .background(palette.bgCard).clipShape(Capsule())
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

                    // Calm Discussion Header + Segmented Pill Sort
                    HStack {
                        HStack(spacing: 7) {
                            Text("Comments").font(.system(size: 14.5, weight: .heavy)).foregroundColor(palette.inkPrimary)
                            Text("\(totalCount)")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(palette.inkMuted)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 2)
                                .background(palette.bgCard)
                                .clipShape(Capsule())
                        }
                        Spacer()
                        HStack(spacing: 2) {
                            ForEach(["Best", "Top", "New"], id: \.self) { m in
                                Button { sortMode = m } label: {
                                    Text(m)
                                        .font(.system(size: 12.5, weight: sortMode == m ? .bold : .medium))
                                        .foregroundColor(sortMode == m ? palette.inkPrimary : palette.inkMuted)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 5)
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
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                        if idx < p.comments.count - 1 {
                            Rectangle()
                                .fill(palette.borderHairline)
                                .frame(height: 0.5)
                                .padding(.horizontal, 16)
                        }
                    }
                }
                .padding(.bottom, 24)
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
                            .overlay(Circle().stroke(useMask ? palette.brand.opacity(0.45) : .clear, lineWidth: 1))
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
                        item.wrappedValue.comments.append(
                            SquadCommentItem(
                                id: UUID().uuidString,
                                author: useMask ? "Anonymous" : "you",
                                campus: "UNILAG", timeAgo: "now", body: t, score: 1, isOp: false, anonymousMask: useMask
                            )
                        )
                        commentDraft = ""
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
        .confirmationDialog(
            "Crosspost to Squad",
            isPresented: $showCrosspostDialog,
            titleVisibility: .visible
        ) {
            if let source = crosspostTarget {
                ForEach(crosspostCommunities.filter { $0 != source.community }, id: \.self) { target in
                    Button(target) {
                        crosspostThread(source, to: target)
                        crosspostTarget = nil
                    }
                }
            }
            Button("Cancel", role: .cancel) { crosspostTarget = nil }
        }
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
                            Text("OP")
                                .font(.system(size: 10, weight: .heavy))
                                .foregroundColor(palette.brand)
                                .padding(.horizontal, 6).padding(.vertical, 1)
                                .background(palette.brand.opacity(0.16)).clipShape(Capsule())
                        }
                        Text("· \(comment.timeAgo)").foregroundColor(palette.inkMuted)
                        Spacer()
                        Text("+\(countTree(comment))")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundColor(palette.inkSecondary)
                            .padding(.horizontal, 7).padding(.vertical, 2)
                            .background(palette.bgCard).clipShape(Capsule())
                    }
                    .font(.system(size: 12.5))
                    .padding(.horizontal, 12).padding(.vertical, 8)
                    .background(palette.bgSubtle)
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.borderHairline, lineWidth: 1))
                    .clipShape(RoundedRectangle(cornerRadius: 12))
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
                                .font(.system(size: 11, weight: .semibold))
                                .foregroundColor(palette.inkPrimary)
                                .frame(width: 24, height: 24)
                                .background(palette.bgCard)
                                .overlay(Circle().stroke(palette.borderHairline, lineWidth: 1))
                                .clipShape(Circle())
                        } else {
                            KruzAvatar(
                                initials: String(comment.author.prefix(2)).uppercased(),
                                colorHex: 0x2C2C32,
                                imageName: avatarName(for: comment.author, anonymousMask: false),
                                size: 24
                            )
                        }
                        Text(comment.author).font(.system(size: 13, weight: .bold)).foregroundColor(palette.inkPrimary)
                        if comment.isOp {
                            Text("OP")
                                .font(.system(size: 10, weight: .heavy))
                                .foregroundColor(palette.brand)
                                .padding(.horizontal, 6).padding(.vertical, 1.5)
                                .background(palette.brand.opacity(0.16)).clipShape(Capsule())
                        }
                        Text("· \(comment.timeAgo)").font(.system(size: 12)).foregroundColor(palette.inkMuted)
                        Spacer()
                    }
                }
                .buttonStyle(.plain)

                if drawRail {
                    HStack(alignment: .top, spacing: 8) {
                        RoundedRectangle(cornerRadius: 2)
                            .fill(railColor)
                            .frame(width: 1.5)
                            .frame(maxHeight: .infinity)
                            .padding(.horizontal, 11.25)
                        VStack(alignment: .leading, spacing: 6) {
                            Text(comment.body).font(.system(size: 14)).foregroundColor(palette.inkPrimary)
                            HStack(spacing: 16) {
                                HStack(spacing: 5) {
                                    Button { commentVotes[comment.id] = (vote == 1 ? 0 : 1) } label: {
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
                                Label("Reply", systemImage: "bubble.left")
                                    .font(.system(size: 12.5, weight: .semibold))
                                    .foregroundColor(palette.inkSecondary)
                                Button { collapsedIds.insert(comment.id) } label: {
                                    Label("Hide", systemImage: "minus")
                                        .font(.system(size: 11.5))
                                        .foregroundColor(palette.inkMuted)
                                }
                                .buttonStyle(.plain)
                                Spacer()
                            }
                            ForEach(comment.children) { child in
                                commentBranch(child, depth: depth + 1)
                            }
                        }
                    }
                } else {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(comment.body).font(.system(size: 14)).foregroundColor(palette.inkPrimary)
                        HStack(spacing: 16) {
                            HStack(spacing: 5) {
                                Button { commentVotes[comment.id] = (vote == 1 ? 0 : 1) } label: {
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
                            Label("Reply", systemImage: "bubble.left")
                                .font(.system(size: 12.5, weight: .semibold))
                                .foregroundColor(palette.inkSecondary)
                            Spacer()
                        }
                        ForEach(comment.children) { child in
                            commentBranch(child, depth: depth + 1)
                        }
                    }
                    .padding(.leading, 32)
                }
            }
            .padding(.top, depth > 0 ? 10 : 0)
        )
    }
}
