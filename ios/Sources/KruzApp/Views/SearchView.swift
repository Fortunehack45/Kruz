import SwiftUI

/// Full-screen Unified Multi-Vertical Search: Top · Posts · Reels · Squads · People (iOS 1:1 parity).
struct SearchView: View {
    let palette: KruzPalette
    let posts: [PulsePostItem]
    let reels: [ReelCardItem]
    let squads: [SquadThreadItem]
    var initialTab: Int = 0
    let onOpenPost: (String) -> Void
    let onOpenReel: () -> Void
    let onOpenSquad: (String) -> Void
    let onClose: () -> Void

    @State private var query = ""
    @State private var activeTab = 0
    private let tabs = ["Top", "Posts", "Reels", "Squads", "People"]
    private let trends: [(String, String, String)] = []

    init(
        palette: KruzPalette,
        posts: [PulsePostItem],
        reels: [ReelCardItem],
        squads: [SquadThreadItem],
        initialTab: Int = 0,
        onOpenPost: @escaping (String) -> Void,
        onOpenReel: @escaping () -> Void,
        onOpenSquad: @escaping (String) -> Void,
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
        self.onClose = onClose
        _activeTab = State(initialValue: initialTab)
    }

    var body: some View {
        let q = query.trimmingCharacters(in: .whitespaces).lowercased()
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

            if !q.isEmpty {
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
            }

            ScrollView {
                LazyVStack(alignment: .leading, spacing: 12) {
                    if q.isEmpty {
                        Text("Trending on Campus")
                            .font(.system(size: 15, weight: .heavy))
                            .foregroundColor(palette.inkPrimary)
                            .padding(.horizontal, 16)
                            .padding(.top, 6)
                        ForEach(trends, id: \.0) { t in
                            Button { query = t.0 } label: {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(t.1).font(.system(size: 11.5)).foregroundColor(palette.inkMuted)
                                        Text(t.0).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                                        Text(t.2).font(.system(size: 12)).foregroundColor(palette.inkSecondary)
                                    }
                                    Spacer()
                                    Image(systemName: "arrow.up.right").font(.system(size: 14, weight: .semibold)).foregroundColor(palette.inkMuted)
                                }
                                .padding(.horizontal, 16)
                                .padding(.vertical, 8)
                            }
                            .buttonStyle(.plain)
                        }
                    } else {
                        if activeTab == 0 || activeTab == 1 {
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
                        if activeTab == 0 || activeTab == 2 {
                            ForEach(reels.filter { $0.caption.lowercased().contains(q) || $0.creatorHandle.lowercased().contains(q) }) { r in
                                Button(action: onOpenReel) {
                                    HStack(spacing: 12) {
                                        if let poster = r.posterImage {
                                            KruzBannerImage(name: poster)
                                                .frame(width: 58, height: 82)
                                                .clipShape(RoundedRectangle(cornerRadius: 10))
                                        } else {
                                            RoundedRectangle(cornerRadius: 10)
                                                .fill(palette.bgCard)
                                                .frame(width: 58, height: 82)
                                        }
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
                        if activeTab == 0 || activeTab == 3 {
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
                }
                .padding(.bottom, 28)
            }
        }
        .background(palette.bgCanvas.ignoresSafeArea())
    }
}
