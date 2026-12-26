import SwiftUI

struct PulseFeedView: View {
    let palette: KruzPalette
    @Binding var posts: [PulsePostItem]
    let campus: String
    var userHandle: String = ""
    @Binding var openPostId: String?
    @State private var subTab = 0
    @State private var replyDraft = ""
    @State private var replySort = "Top"
    @State private var followingAuthors: Set<String> = []
    @State private var likedReplies: Set<String> = []

    private func fmt(_ n: Int) -> String {
        if n >= 1000 {
            let v = Double(n) / 1000.0
            let s = String(format: "%.1f", v)
            return s.hasSuffix(".0") ? "\(Int(v))K" : "\(s)K"
        }
        return "\(n)"
    }

    private func totalReplies(_ replies: [PulseReplyItem]) -> Int {
        replies.reduce(0) { $0 + 1 + totalReplies($1.replies) }
    }

    var body: some View {
        if let activeId = openPostId, let idx = posts.firstIndex(where: { $0.id == activeId }) {
            threadDetailView(post: $posts[idx])
        } else {
            feedListView
        }
    }

    private var feedListView: some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                // Underline sub-tabs
                HStack(spacing: 0) {
                    ForEach(["For you", campus, "Following"].indices, id: \.self) { idx in
                        let title = ["For you", campus, "Following"][idx]
                        Button { subTab = idx } label: {
                            VStack(spacing: 8) {
                                Text(title)
                                    .font(.system(size: 14, weight: subTab == idx ? .bold : .medium))
                                    .foregroundColor(subTab == idx ? palette.inkPrimary : palette.inkMuted)
                                Rectangle()
                                    .fill(subTab == idx ? palette.inkPrimary : .clear)
                                    .frame(width: 46, height: 2)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.top, 10)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .background(palette.bgCanvas)
                .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }

                // Stories rail directly under sub-tabs
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 12) {
                        VStack(spacing: 5) {
                            ZStack(alignment: .bottomTrailing) {
                                KruzAvatar(initials: "K", colorHex: 0x2E323B, imageName: nil, size: 58)
                                Image(systemName: "plus")
                                    .font(.system(size: 10, weight: .bold))
                                    .foregroundColor(.white)
                                    .frame(width: 20, height: 20)
                                    .background(palette.brand)
                                    .overlay(Circle().stroke(palette.bgCanvas, lineWidth: 2))
                                    .clipShape(Circle())
                            }
                            Text("Your story").font(.system(size: 11.5)).foregroundColor(palette.inkSecondary)
                        }
                        .frame(width: 64)
                        ForEach(KruzConfig.stories) { st in
                            VStack(spacing: 5) {
                                KruzAvatar(initials: st.initials, colorHex: st.accentHex, imageName: st.avatarImage, size: 56)
                                    .padding(3)
                                    .overlay(
                                        Circle().stroke(
                                            st.isCloseFriends ? Color.green : (st.seen ? palette.borderStrong : palette.brand),
                                            lineWidth: 2.2
                                        )
                                    )
                                Text(st.handle.components(separatedBy: "_").first ?? st.handle)
                                    .font(.system(size: 11.5)).foregroundColor(palette.inkSecondary).lineLimit(1)
                            }
                            .frame(width: 64)
                        }
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                }

                // Sleek single-row Live Spaces bar with real photo avatars
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 18) {
                        ForEach(KruzConfig.spaces, id: \.0) { space in
                            HStack(spacing: 7) {
                                Circle().fill(palette.coral).frame(width: 6, height: 6)
                                HStack(spacing: -6) {
                                    KruzAvatar(initials: String(space.2.prefix(2)), colorHex: 0x3730A3, imageName: space.4, size: 20)
                                        .overlay(Circle().stroke(palette.bgCanvas, lineWidth: 1.5))
                                    KruzAvatar(initials: "K", colorHex: 0x2E323B, imageName: nil, size: 20)
                                        .overlay(Circle().stroke(palette.bgCanvas, lineWidth: 1.5))
                                }
                                Text(space.0)
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundColor(palette.inkPrimary)
                                Text("\(space.3)")
                                    .font(.system(size: 12))
                                    .foregroundColor(palette.inkMuted)
                                Image(systemName: "chevron.right")
                                    .font(.system(size: 10, weight: .bold))
                                    .foregroundColor(palette.inkMuted)
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .frame(height: 46)
                }
                .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }

                // X-Style Timeline Posts with real photos, poll, cashtag & exact 5-slot action bar
                ForEach($posts) { $post in
                    Button { openPostId = post.id } label: {
                        HStack(alignment: .top, spacing: 12) {
                            KruzAvatar(initials: post.initials, colorHex: post.accentHex, imageName: post.avatarImage, size: 38, isSquare: post.isSquareAvatar)

                            VStack(alignment: .leading, spacing: 6) {
                                HStack(spacing: 4) {
                                    Text(post.authorName)
                                        .font(.system(size: 14.5, weight: .bold))
                                        .foregroundColor(palette.inkPrimary)
                                    if post.verified {
                                        Image(systemName: "checkmark.seal.fill")
                                            .font(.system(size: 12.5))
                                            .foregroundColor(palette.brand)
                                    }
                                    if let org = post.affiliatedOrg, !org.isEmpty {
                                        Text(String(org.prefix(2)).uppercased())
                                            .font(.system(size: 7, weight: .heavy))
                                            .foregroundColor(palette.brand)
                                            .frame(width: 14, height: 14)
                                            .background(palette.bgCard)
                                            .overlay(RoundedRectangle(cornerRadius: 3.5).stroke(palette.borderStrong, lineWidth: 0.8))
                                            .clipShape(RoundedRectangle(cornerRadius: 3.5))
                                    }
                                    Text("@\(post.handle) · \(post.timeAgo)")
                                        .font(.system(size: 13))
                                        .foregroundColor(palette.inkMuted)
                                        .lineLimit(1)
                                }

                                Text(post.body)
                                    .font(.system(size: 15))
                                    .foregroundColor(palette.inkPrimary)
                                    .multilineTextAlignment(.leading)

                                if let imgName = post.imageName {
                                    KruzMediaFrame(imageName: imgName)
                                        .padding(.top, 2)
                                }

                                if let poll = post.poll {
                                    pollBlock(poll: poll, postBinding: $post)
                                        .padding(.top, 2)
                                }

                                if let ct = post.cashtag {
                                    cashtagCard(ct)
                                        .padding(.top, 2)
                                }

                                // Exact X 5-slot action bar (Reply · Repost · Like · Views · Bookmark + Share)
                                HStack {
                                    HStack(spacing: 4) {
                                        Image(systemName: "bubble.left")
                                        let rc = totalReplies(post.replies)
                                        if rc > 0 { Text("\(rc)") }
                                    }
                                    Spacer()
                                    Button {
                                        post.reposted.toggle()
                                        post.reposts += post.reposted ? 1 : -1
                                    } label: {
                                        HStack(spacing: 4) {
                                            Image(systemName: "arrow.2.squarepath")
                                            Text(fmt(post.reposts))
                                        }
                                        .foregroundColor(post.reposted ? palette.emerald : palette.inkSecondary)
                                    }
                                    Spacer()
                                    Button {
                                        post.liked.toggle()
                                        post.likes += post.liked ? 1 : -1
                                    } label: {
                                        HStack(spacing: 4) {
                                            Image(systemName: post.liked ? "heart.fill" : "heart")
                                            Text(fmt(post.likes))
                                        }
                                        .foregroundColor(post.liked ? palette.coral : palette.inkSecondary)
                                    }
                                    Spacer()
                                    HStack(spacing: 4) {
                                        Image(systemName: "chart.bar")
                                        Text(fmt(post.views))
                                    }
                                    Spacer()
                                    HStack(spacing: 12) {
                                        Button { post.bookmarked.toggle() } label: {
                                            Image(systemName: post.bookmarked ? "bookmark.fill" : "bookmark")
                                                .foregroundColor(post.bookmarked ? palette.brand : palette.inkSecondary)
                                        }
                                        Image(systemName: "square.and.arrow.up")
                                    }
                                }
                                .font(.system(size: 12.5))
                                .foregroundColor(palette.inkSecondary)
                                .padding(.top, 4)
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 13)
                        .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .background(palette.bgCanvas)
    }

    private func pollBlock(poll: PulsePoll, postBinding: Binding<PulsePostItem>) -> some View {
        let total = max(1, poll.options.reduce(0) { $0 + $1.votes })
        let hasVoted = poll.selectedId != nil
        return VStack(alignment: .leading, spacing: 7) {
            ForEach(poll.options) { opt in
                let pct = Int(round(Double(opt.votes) * 100.0 / Double(total)))
                let isSelected = poll.selectedId == opt.id
                Button {
                    withAnimation(.easeOut(duration: 0.22)) {
                        if var p = postBinding.wrappedValue.poll {
                            let prevId = p.selectedId
                            if prevId == opt.id {
                                if let oi = p.options.firstIndex(where: { $0.id == opt.id }) {
                                    p.options[oi].votes = max(0, p.options[oi].votes - 1)
                                }
                                p.selectedId = nil
                            } else {
                                if let pid = prevId, let pi = p.options.firstIndex(where: { $0.id == pid }) {
                                    p.options[pi].votes = max(0, p.options[pi].votes - 1)
                                }
                                if let oi = p.options.firstIndex(where: { $0.id == opt.id }) {
                                    p.options[oi].votes += 1
                                }
                                p.selectedId = opt.id
                            }
                            postBinding.wrappedValue.poll = p
                        }
                    }
                } label: {
                    ZStack(alignment: .leading) {
                        RoundedRectangle(cornerRadius: 8)
                            .fill(palette.bgSubtle)
                        if hasVoted {
                            GeometryReader { geo in
                                RoundedRectangle(cornerRadius: 8)
                                    .fill(isSelected ? palette.brand.opacity(0.28) : palette.borderStrong.opacity(0.5))
                                    .frame(width: geo.size.width * CGFloat(pct) / 100.0)
                            }
                        }
                        HStack {
                            HStack(spacing: 6) {
                                Text(opt.label)
                                    .font(.system(size: 13.5, weight: isSelected ? .bold : .medium))
                                    .foregroundColor(palette.inkPrimary)
                                if isSelected {
                                    Image(systemName: "checkmark.circle.fill")
                                        .font(.system(size: 13))
                                        .foregroundColor(palette.brand)
                                }
                            }
                            Spacer()
                            if hasVoted {
                                Text("\(pct)%")
                                    .font(.system(size: 13, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                            }
                        }
                        .padding(.horizontal, 12)
                    }
                    .frame(height: 36)
                }
                .buttonStyle(.plain)
            }
            Text("\(total.formatted()) votes · \(poll.endsIn)")
                .font(.system(size: 12))
                .foregroundColor(palette.inkMuted)
        }
    }

    private func cashtagCard(_ ct: PulseCashtag) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(ct.symbol).font(.system(size: 14, weight: .bold)).foregroundColor(palette.inkPrimary)
                HStack(spacing: 6) {
                    Text(ct.price).font(.system(size: 13, weight: .semibold)).foregroundColor(palette.inkPrimary)
                    Text(ct.change).font(.system(size: 12, weight: .bold)).foregroundColor(ct.positive ? palette.emerald : palette.coral)
                }
            }
            Spacer()
            GeometryReader { geo in
                Path { path in
                    guard ct.points.count > 1 else { return }
                    let step = geo.size.width / CGFloat(ct.points.count - 1)
                    for (i, v) in ct.points.enumerated() {
                        let pt = CGPoint(x: CGFloat(i) * step, y: geo.size.height * (1 - v))
                        if i == 0 { path.move(to: pt) } else { path.addLine(to: pt) }
                    }
                }
                .stroke(ct.positive ? palette.emerald : palette.coral, style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
            }
            .frame(width: 84, height: 28)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(palette.bgSubtle)
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.borderHairline, lineWidth: 1))
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }

    private func threadDetailView(post: Binding<PulsePostItem>) -> some View {
        let p = post.wrappedValue
        let isFollowing = followingAuthors.contains(p.handle)
        let sortedReplies: [PulseReplyItem] = {
            switch replySort {
            case "Recent": return p.replies.reversed()
            case "Likes": return p.replies.sorted { $0.likes > $1.likes }
            default: return p.replies.sorted { $0.likes + $0.replies.count * 12 > $1.likes + $1.replies.count * 12 }
            }
        }()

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
                Text(p.replies.isEmpty ? "Post" : "Thread")
                    .font(.system(size: 17, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                Text(campus)
                    .font(.system(size: 11.5, weight: .semibold))
                    .foregroundColor(palette.inkMuted)
                    .padding(.horizontal, 9)
                    .padding(.vertical, 3)
                    .background(palette.bgSubtle)
                    .clipShape(Capsule())
                Spacer()
                Image(systemName: "ellipsis")
                    .foregroundColor(palette.inkSecondary)
                    .frame(width: 34, height: 34)
            }
            .padding(.horizontal, 14)
            .frame(height: 54)

            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    // Kruz Breathe 20pt matte focal card
                    VStack(alignment: .leading, spacing: 12) {
                        HStack(spacing: 11) {
                            KruzAvatar(initials: p.initials, colorHex: p.accentHex, imageName: p.avatarImage, size: 44, isSquare: p.isSquareAvatar)
                            VStack(alignment: .leading, spacing: 2) {
                                HStack(spacing: 4) {
                                    Text(p.authorName).font(.system(size: 15.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                    if p.verified {
                                        Image(systemName: "checkmark.seal.fill").font(.system(size: 13.5)).foregroundColor(palette.brand)
                                    }
                                }
                                Text("@\(p.handle) · \(campus)").font(.system(size: 13)).foregroundColor(palette.inkMuted)
                            }
                            Spacer()
                            if p.handle != userHandle && !userHandle.isEmpty {
                                Button {
                                    if isFollowing { followingAuthors.remove(p.handle) } else { followingAuthors.insert(p.handle) }
                                } label: {
                                    Text(isFollowing ? "Following" : "Follow")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundColor(isFollowing ? palette.inkPrimary : palette.btnSolidInk)
                                        .padding(.horizontal, 15)
                                        .padding(.vertical, 6)
                                        .background(isFollowing ? palette.bgCard : palette.btnSolidBg)
                                        .clipShape(Capsule())
                                }
                            }
                        }

                        Text(p.body).font(.system(size: 17)).foregroundColor(palette.inkPrimary)
                        if let imgName = p.imageName { KruzMediaFrame(imageName: imgName) }

                        HStack {
                            Text(p.timestampFull)
                            Spacer()
                            HStack(spacing: 3) {
                                Text(fmt(p.views)).fontWeight(.bold).foregroundColor(palette.inkSecondary)
                                Text("views")
                            }
                        }
                        .font(.system(size: 12.5))
                        .foregroundColor(palette.inkMuted)

                        HStack(spacing: 14) {
                            Text("**\(fmt(p.likes))** Likes")
                            Text("**\(fmt(p.reposts))** Reposts")
                            Text("**\(p.quotes)** Quotes")
                            Text("**\(p.bookmarks + (p.bookmarked ? 1 : 0))** Saved")
                        }
                        .font(.system(size: 13))
                        .foregroundColor(palette.inkMuted)

                        Rectangle().fill(palette.borderHairline).frame(height: 1)

                        // Reply-before-Like action order matching feed
                        HStack {
                            HStack(spacing: 22) {
                                Image(systemName: "bubble.left")
                                Button {
                                    post.wrappedValue.liked.toggle()
                                    post.wrappedValue.likes += post.wrappedValue.liked ? 1 : -1
                                } label: {
                                    Image(systemName: p.liked ? "heart.fill" : "heart")
                                        .foregroundColor(p.liked ? palette.coral : palette.inkSecondary)
                                }
                                Button {
                                    post.wrappedValue.reposted.toggle()
                                    post.wrappedValue.reposts += post.wrappedValue.reposted ? 1 : -1
                                } label: {
                                    Image(systemName: "arrow.2.squarepath")
                                        .foregroundColor(p.reposted ? palette.emerald : palette.inkSecondary)
                                }
                            }
                            Spacer()
                            HStack(spacing: 14) {
                                Button { post.wrappedValue.bookmarked.toggle() } label: {
                                    Image(systemName: p.bookmarked ? "bookmark.fill" : "bookmark")
                                        .foregroundColor(p.bookmarked ? palette.brand : palette.inkSecondary)
                                }
                                Image(systemName: "square.and.arrow.up")
                            }
                        }
                        .font(.system(size: 18))
                        .foregroundColor(palette.inkSecondary)
                    }
                    .padding(18)
                    .background(palette.bgSubtle)
                    .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.borderHairline, lineWidth: 1))
                    .clipShape(RoundedRectangle(cornerRadius: 20))
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)

                    // Calm Replies Header + Segmented Pill Sort
                    if !p.replies.isEmpty {
                        HStack {
                            HStack(spacing: 7) {
                                Text("Replies").font(.system(size: 14.5, weight: .heavy)).foregroundColor(palette.inkPrimary)
                                Text("\(totalReplies(p.replies))")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(palette.inkMuted)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 2)
                                    .background(palette.bgCard)
                                    .clipShape(Capsule())
                            }
                            Spacer()
                            HStack(spacing: 2) {
                                ForEach(["Top", "Recent", "Likes"], id: \.self) { m in
                                    Button { replySort = m } label: {
                                        Text(m)
                                            .font(.system(size: 12.5, weight: replySort == m ? .bold : .medium))
                                            .foregroundColor(replySort == m ? palette.inkPrimary : palette.inkMuted)
                                            .padding(.horizontal, 11)
                                            .padding(.vertical, 5)
                                            .background(replySort == m ? palette.bgCard : .clear)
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
                    }

                    ForEach(Array(sortedReplies.enumerated()), id: \.element.id) { idx, reply in
                        VStack(alignment: .leading, spacing: 0) {
                            replyRow(reply, rootHandle: p.handle, hasChild: !reply.replies.isEmpty)
                            ForEach(reply.replies) { child in
                                replyRow(child, rootHandle: p.handle, hasChild: false)
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                        if idx < sortedReplies.count - 1 {
                            Rectangle()
                                .fill(palette.borderHairline)
                                .frame(height: 0.5)
                                .padding(.horizontal, 16)
                        }
                    }
                }
                .padding(.bottom, 24)
            }

            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 4) {
                    Text("Replying to").foregroundColor(palette.inkMuted)
                    Text("@\(p.handle)").foregroundColor(palette.brand)
                }
                .font(.system(size: 12.5))
                .padding(.leading, 44)

                HStack(spacing: 9) {
                    KruzAvatar(initials: "K", colorHex: 0x2E323B, imageName: nil, size: 34)
                    TextField("Reply to @\(p.handle)", text: $replyDraft)
                        .font(.system(size: 14))
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .background(palette.bgCard)
                        .clipShape(Capsule())
                    let canSend = !replyDraft.trimmingCharacters(in: .whitespaces).isEmpty
                    Button {
                        let trimmed = replyDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !trimmed.isEmpty else { return }
                        post.wrappedValue.replies.append(
                            PulseReplyItem(
                                id: UUID().uuidString, authorName: "You", handle: userHandle.isEmpty ? "you" : userHandle,
                                initials: "K", avatarImage: nil, accentHex: 0x2E323B, verified: false, timeAgo: "now",
                                body: trimmed, likes: 0
                            )
                        )
                        replyDraft = ""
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
    }

    private func replyRow(_ reply: PulseReplyItem, rootHandle: String, hasChild: Bool) -> some View {
        let isLiked = likedReplies.contains(reply.id)
        let isRootAuthor = reply.handle == rootHandle
        return HStack(alignment: .top, spacing: 12) {
            VStack(spacing: 4) {
                KruzAvatar(initials: reply.initials, colorHex: reply.accentHex, imageName: reply.avatarImage, size: 36)
                if hasChild {
                    RoundedRectangle(cornerRadius: 2).fill(palette.borderStrong).frame(width: 2).frame(minHeight: 24)
                }
            }
            .frame(width: 38)
            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 5) {
                    Text(reply.authorName).font(.system(size: 14, weight: .bold)).foregroundColor(palette.inkPrimary)
                    if reply.verified {
                        Image(systemName: "checkmark.seal.fill").font(.system(size: 11.5)).foregroundColor(palette.brand)
                    }
                    if isRootAuthor {
                        Text("Author")
                            .font(.system(size: 10.5, weight: .bold))
                            .foregroundColor(palette.brand)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 1.5)
                            .background(palette.brand.opacity(0.14))
                            .clipShape(Capsule())
                    }
                    Text("@\(reply.handle) · \(reply.timeAgo)").font(.system(size: 12.5)).foregroundColor(palette.inkMuted).lineLimit(1)
                }
                Text(reply.body).font(.system(size: 14.5)).foregroundColor(palette.inkPrimary)
                HStack {
                    HStack(spacing: 18) {
                        Label("\(reply.replies.count)", systemImage: "bubble.left")
                        Button {
                            if isLiked { likedReplies.remove(reply.id) } else { likedReplies.insert(reply.id) }
                        } label: {
                            Label("\(reply.likes + (isLiked ? 1 : 0))", systemImage: isLiked ? "heart.fill" : "heart")
                                .foregroundColor(isLiked ? palette.coral : palette.inkSecondary)
                        }
                        Label("\(reply.reposts)", systemImage: "arrow.2.squarepath")
                    }
                    Spacer()
                    Image(systemName: "bookmark")
                }
                .font(.system(size: 12))
                .foregroundColor(palette.inkSecondary)
                .padding(.top, 3)
            }
        }
        .padding(.bottom, hasChild ? 6 : 0)
    }
}
