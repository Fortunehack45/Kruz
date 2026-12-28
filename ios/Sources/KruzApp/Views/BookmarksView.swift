import SwiftUI

/// Full-screen Bookmarks hub across saved Pulse posts, Squad threads, Reels & Replies.
struct BookmarksView: View {
    let palette: KruzPalette
    @Binding var posts: [PulsePostItem]
    @Binding var squads: [SquadThreadItem]
    @Binding var reels: [ReelCardItem]
    @Binding var savedComments: [BookmarkedCommentItem]
    let userHandle: String
    let onOpenPulsePost: (String) -> Void
    let onOpenSquadPost: (String) -> Void
    let onOpenReels: () -> Void
    var onOpenCommentPost: ((_ postKind: String, _ postId: String, _ commentId: String) -> Void)? = nil
    let onOpenProfile: (String) -> Void
    let onBack: () -> Void
    let onToast: (String) -> Void

    @State private var tab = "all"
    @State private var query = ""

    private var q: String { query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }

    private var savedPosts: [PulsePostItem] {
        posts.filter { $0.bookmarked && (q.isEmpty || $0.body.lowercased().contains(q) || $0.authorName.lowercased().contains(q)) }
    }
    private var savedSquads: [SquadThreadItem] {
        squads.filter { $0.bookmarked && (q.isEmpty || $0.title.lowercased().contains(q) || $0.community.lowercased().contains(q)) }
    }
    private var savedReels: [ReelCardItem] {
        reels.filter { $0.bookmarked && (q.isEmpty || $0.caption.lowercased().contains(q) || $0.creatorHandle.lowercased().contains(q)) }
    }
    private var filteredComments: [BookmarkedCommentItem] {
        savedComments.filter { q.isEmpty || $0.body.lowercased().contains(q) || $0.handle.lowercased().contains(q) }
    }

    private var totalCount: Int {
        savedPosts.count + savedSquads.count + savedReels.count + filteredComments.count
    }

    var body: some View {
        KruzCenteredFeedContainer {
            VStack(spacing: 0) {
                HStack {
                    HStack(spacing: 12) {
                        Button(action: onBack) {
                            Image(systemName: "arrow.left")
                                .font(.system(size: 16, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                                .frame(width: 34, height: 34)
                                .background(Circle().fill(palette.bgCard))
                        }
                        VStack(alignment: .leading, spacing: 1) {
                            Text("Bookmarks").font(.system(size: 18, weight: .heavy)).foregroundColor(palette.inkPrimary)
                            Text(userHandle.isEmpty ? "\(totalCount) saved" : "@\(userHandle) · \(totalCount) saved")
                                .font(.system(size: 12)).foregroundColor(palette.inkMuted)
                        }
                    }
                    Spacer()
                    KruzMoreMenu(palette: palette, items: [
                        KruzMenuAction(title: "Clear all bookmarks", systemIcon: "trash", destructive: true) {
                            for i in posts.indices where posts[i].bookmarked {
                                posts[i].bookmarked = false
                                let pid = posts[i].id
                                Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: pid, kind: "bookmark", active: false) }
                            }
                            for i in squads.indices where squads[i].bookmarked {
                                squads[i].bookmarked = false
                                let sid = squads[i].id
                                Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: sid, kind: "bookmark", active: false) }
                            }
                            for i in reels.indices where reels[i].bookmarked {
                                reels[i].bookmarked = false
                                let rid = reels[i].id
                                Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: rid, kind: "bookmark", active: false) }
                            }
                            savedComments.removeAll()
                            onToast("Cleared bookmarks")
                        }
                    ])
                }
                .padding(.horizontal, 16)
                .frame(height: 56)

                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass").font(.system(size: 14)).foregroundColor(palette.inkMuted)
                    TextField("Search Bookmarks", text: $query).font(.system(size: 13.5))
                }
                .padding(.horizontal, 14)
                .frame(height: 38)
                .background(Capsule().fill(palette.bgSubtle))
                .padding(.horizontal, 16)
                .padding(.bottom, 8)

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach([
                            ("all", "All (\(totalCount))"),
                            ("posts", "Posts (\(savedPosts.count))"),
                            ("squads", "Squads (\(savedSquads.count))"),
                            ("reels", "Reels (\(savedReels.count))"),
                            ("comments", "Replies (\(filteredComments.count))"),
                        ], id: \.0) { id, label in
                            Button { tab = id } label: {
                                Text(label)
                                    .font(.system(size: 12.5, weight: tab == id ? .bold : .medium))
                                    .foregroundColor(tab == id ? palette.btnSolidInk : palette.inkSecondary)
                                    .padding(.horizontal, 12).padding(.vertical, 6)
                                    .background(Capsule().fill(tab == id ? palette.btnSolidBg : palette.bgCard))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)
                }
                .padding(.bottom, 8)

                if totalCount == 0 {
                    Spacer()
                    VStack(spacing: 8) {
                        Image(systemName: "bookmark").font(.system(size: 32)).foregroundColor(palette.inkMuted)
                        Text("Save posts, Squads, Reels & replies for later")
                            .font(.system(size: 15.5, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                        Text("Bookmark anything you want to revisit. Only you can see what you save.")
                            .font(.system(size: 13))
                            .foregroundColor(palette.inkMuted)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 32)
                    }
                    Spacer()
                } else {
                    ScrollView {
                        LazyVStack(spacing: 10) {
                            if tab == "all" || tab == "posts" {
                                ForEach(savedPosts) { p in
                                    Button { onOpenPulsePost(p.id) } label: {
                                        VStack(alignment: .leading, spacing: 6) {
                                            HStack {
                                                Text("\(p.authorName) · @\(p.handle)").font(.system(size: 13.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                                Spacer()
                                                Button {
                                                    if let idx = posts.firstIndex(where: { $0.id == p.id }) { posts[idx].bookmarked = false }
                                                    Task { _ = await KruzBackendClient.shared.togglePostEngagement(postId: p.id, kind: "bookmark", active: false) }
                                                } label: {
                                                    Image(systemName: "bookmark.fill").foregroundColor(palette.brand)
                                                }
                                            }
                                            Text(p.body).font(.system(size: 14)).foregroundColor(palette.inkSecondary).multilineTextAlignment(.leading)
                                        }
                                        .padding(14)
                                        .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            if tab == "all" || tab == "squads" {
                                ForEach(savedSquads) { sq in
                                    Button { onOpenSquadPost(sq.id) } label: {
                                        VStack(alignment: .leading, spacing: 5) {
                                            Text("\(sq.community) · u/\(sq.author)").font(.system(size: 12, weight: .bold)).foregroundColor(palette.brand)
                                            Text(sq.title).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                                        }
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                        .padding(14)
                                        .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            if tab == "all" || tab == "reels" {
                                ForEach(savedReels) { r in
                                    Button(action: onOpenReels) {
                                        HStack(spacing: 12) {
                                            KruzBannerImage(name: r.posterImage, urlString: r.posterUrl ?? r.thumbnailUrl)
                                                .frame(width: 54, height: 72)
                                                .clipShape(RoundedRectangle(cornerRadius: 10))
                                            VStack(alignment: .leading, spacing: 3) {
                                                Text("@\(r.creatorHandle)").font(.system(size: 13.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                                Text(r.caption).font(.system(size: 13)).foregroundColor(palette.inkSecondary).lineLimit(2)
                                            }
                                            Spacer()
                                        }
                                        .padding(10)
                                        .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            if tab == "all" || tab == "comments" {
                                ForEach(filteredComments) { c in
                                    Button {
                                        if let cb = onOpenCommentPost {
                                            cb(c.postKind, c.postId, c.id)
                                        } else {
                                            onOpenPulsePost(c.postId)
                                        }
                                    } label: {
                                        VStack(alignment: .leading, spacing: 5) {
                                            Text("@\(c.handle) · Reply").font(.system(size: 12.5, weight: .bold)).foregroundColor(palette.brand)
                                            Text(c.body).font(.system(size: 14)).foregroundColor(palette.inkPrimary)
                                        }
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                        .padding(14)
                                        .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                        .padding(14)
                    }
                }
            }
            .background(palette.bgCanvas)
        }
    }
}
