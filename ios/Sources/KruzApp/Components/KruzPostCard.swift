import SwiftUI

/// Full 1:1 Pulse Post Card & Squad Post Card matching Android `KruzPostCards.kt`:
/// Polls, Quote posts, Cashtags -> PostMarket, Link previews, Subscriber-only lock/unlock,
/// Pin badge, Edited badge, KruzMoreMenu (Pin, Edit 15m, Delete, Report/Share), 5-slot action bar.
/// Uses Equatable value semantics + closures to avoid @Binding array-invalidation on scroll.
struct KruzPulsePostCard: View, Equatable {
    let palette: KruzPalette
    let post: PulsePostItem
    var viewCountOverride: Int? = nil
    let currentUserHandle: String
    var onOpenPost: (String) -> Void = { _ in }
    var onOpenQuotedPost: (QuotedPostSnapshot) -> Void = { _ in }
    var onOpenProfile: (String) -> Void = { _ in }
    var onOpenPostMarket: (PulsePostItem) -> Void = { _ in }
    var onOpenRepostMenu: (PulsePostItem) -> Void = { _ in }
    var onOpenShareSheet: (PulsePostItem) -> Void = { _ in }
    var onToggleLike: (PulsePostItem, String?) -> Void = { _, _ in }
    var onToggleBookmark: (PulsePostItem) -> Void = { _ in }
    var onVotePoll: (String, String) -> Void = { _, _ in }
    var onTogglePin: (PulsePostItem) -> Void = { _ in }
    var onEditPost: (PulsePostItem) -> Void = { _ in }
    var onDeletePost: (PulsePostItem) -> Void = { _ in }
    var onUnlockSubscriber: (PulsePostItem) -> Void = { _ in }
    var onOpenLink: (URL) -> Void = { _ in }
    var onOpenPostAnalytics: ((String) -> Void)? = nil

    static func == (lhs: KruzPulsePostCard, rhs: KruzPulsePostCard) -> Bool {
        lhs.post == rhs.post &&
        lhs.viewCountOverride == rhs.viewCountOverride &&
        lhs.currentUserHandle == rhs.currentUserHandle &&
        lhs.palette == rhs.palette
    }

    private var isMine: Bool {
        !currentUserHandle.isEmpty && post.handle.caseInsensitiveCompare(currentUserHandle) == .orderedSame
    }

    private func fmt(_ n: Int) -> String {
        KruzFormat.compactCount(n)
    }

    private func totalReplies(_ replies: [PulseReplyItem]) -> Int {
        replies.reduce(0) { $0 + 1 + totalReplies($1.replies) }
    }

    var body: some View {
        let hasThread = !post.threadChildren.isEmpty
        let inlineParts = hasThread ? [post] + Array(post.threadChildren.prefix(1)) : []
        let hasMoreParts = post.threadChildren.count >= 2

        VStack(alignment: .leading, spacing: 0) {
            if post.isPinned {
                HStack(spacing: 6) {
                    Image(systemName: "pin.fill")
                        .font(.system(size: 11))
                        .foregroundColor(palette.inkMuted)
                    Text("Pinned post")
                        .font(.system(size: 11.5, weight: .bold))
                        .foregroundColor(palette.inkMuted)
                }
                .padding(.horizontal, 16)
                .padding(.top, 10)
            }

            if !hasThread {
            HStack(alignment: .top, spacing: 12) {
                Button { onOpenProfile(post.handle) } label: {
                    KruzAvatar(
                        initials: post.initials,
                        colorHex: post.accentHex,
                        imageName: post.avatarImage,
                        avatarUrl: post.avatarUrl,
                        size: 38,
                        isSquare: post.isSquareAvatar
                    )
                }
                .buttonStyle(.plain)

                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 4) {
                        Button { onOpenProfile(post.handle) } label: {
                            HStack(spacing: 4) {
                                Text(post.authorName)
                                    .font(.system(size: 14.5, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                                    .lineLimit(1)
                                if post.verified {
                                    KruzVerifiedBadge(size: 12.5, isOrg: post.isOrg, isGov: post.isGov, palette: palette)
                                }
                                if let org = post.affiliatedOrg, !org.isEmpty {
                                    KruzAffiliateBadge(orgName: org, avatarUrl: post.affiliatedOrgAvatarUrl, size: 14, palette: palette)
                                }
                            }
                        }
                        .buttonStyle(.plain)

                        Text("@\(post.handle) · \(post.timeAgo)")
                            .font(.system(size: 13))
                            .foregroundColor(palette.inkMuted)
                            .lineLimit(1)

                        if post.edited {
                            Text("· Edited")
                                .font(.system(size: 11.5))
                                .foregroundColor(palette.inkMuted)
                        }

                        Spacer(minLength: 4)

                        KruzMoreMenu(palette: palette, items: buildMenuActions())
                    }

                    if post.isSubscriberOnly && !post.unlockedForViewer {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack(spacing: 6) {
                                Image(systemName: "lock.fill")
                                    .font(.system(size: 13, weight: .bold))
                                    .foregroundColor(palette.brand)
                                Text("Subscriber-only post")
                                    .font(.system(size: 13.5, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                            }
                            Text("Subscribe to @\(post.handle) to unlock this drop and supporter-only replies.")
                                .font(.system(size: 12.5))
                                .foregroundColor(palette.inkSecondary)
                            Button { onUnlockSubscriber(post) } label: {
                                Text("Subscribe to unlock")
                                    .font(.system(size: 12.5, weight: .bold))
                                    .foregroundColor(.white)
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 7)
                                    .background(Capsule().fill(palette.brand))
                            }
                            .buttonStyle(.plain)
                        }
                        .padding(14)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.borderHairline, lineWidth: 1))
                    } else {
                        Button { onOpenPost(post.id) } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                let postDisplayBody = (post.linkPreviewUrl?.isEmpty == false)
                                    ? kruzStripPreviewURL(from: post.body, previewUrl: post.linkPreviewUrl)
                                    : post.body
                                if !postDisplayBody.isEmpty {
                                    Text(postDisplayBody)
                                        .font(.system(size: 15))
                                        .foregroundColor(palette.inkPrimary)
                                        .multilineTextAlignment(.leading)
                                }

                                if !post.effectiveMedia.isEmpty {
                                    KruzPostMediaGridIOS(items: post.effectiveMedia, palette: palette)
                                }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .buttonStyle(.plain)

                        if let poll = post.poll {
                            pollBlock(poll: poll)
                                .padding(.top, 2)
                        }

                        if let quoted = post.quotedPost {
                            if quoted.authorSuspended {
                                KruzInlinePostTombstone(palette: palette, reason: .authorSuspended)
                            } else {
                            Button { onOpenQuotedPost(quoted) } label: {
                                VStack(alignment: .leading, spacing: 0) {
                                    VStack(alignment: .leading, spacing: 6) {
                                        HStack(spacing: 6) {
                                            KruzAvatar(
                                                initials: quoted.initials,
                                                colorHex: quoted.accentHex,
                                                avatarUrl: quoted.avatarUrl,
                                                size: 20,
                                                isSquare: quoted.isSquareAvatar
                                            )
                                            Text(quoted.authorName)
                                                .font(.system(size: 13, weight: .bold))
                                                .foregroundColor(palette.inkPrimary)
                                            if quoted.verified {
                                                KruzVerifiedBadge(size: 11, isOrg: quoted.isOrg, isGov: quoted.isGov, palette: palette)
                                            }
                                            Text("@\(quoted.handle) · \(quoted.timeAgo)")
                                                .font(.system(size: 12))
                                                .foregroundColor(palette.inkMuted)
                                                .lineLimit(1)
                                        }
                                        let hasOuterMedia = !post.effectiveMedia.isEmpty
                                        if hasOuterMedia && !quoted.mediaItems.isEmpty {
                                            let first = quoted.mediaItems[0]
                                            let extra = max(0, quoted.mediaItems.count - 1)
                                            let thumbSrc = first.thumbnailUrl ?? first.url ?? ""
                                            HStack(alignment: .top, spacing: 10) {
                                                Color.black.opacity(0.14)
                                                    .frame(width: 80, height: 80)
                                                    .overlay(
                                                        AsyncImage(url: URL(string: thumbSrc)) { phase in
                                                            if let img = phase.image {
                                                                img.resizable().scaledToFill()
                                                            } else {
                                                                Color.black.opacity(0.14)
                                                            }
                                                        }
                                                    )
                                                    .overlay {
                                                        if extra > 0 {
                                                            ZStack {
                                                                Color.black.opacity(0.52)
                                                                Text("+\(extra)")
                                                                    .font(.system(size: 15, weight: .heavy))
                                                                    .foregroundColor(.white)
                                                            }
                                                        } else if first.isVideo {
                                                            Image(systemName: "play.fill")
                                                                .font(.system(size: 12, weight: .bold))
                                                                .foregroundColor(.white)
                                                                .padding(7)
                                                                .background(Circle().fill(Color.black.opacity(0.65)))
                                                        }
                                                    }
                                                    .clipShape(RoundedRectangle(cornerRadius: 10))
                                                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.borderHairline, lineWidth: 0.5))

                                                Text(quoted.body.isEmpty ? (quoted.mediaItems.count > 1 ? "\(quoted.mediaItems.count) attachments" : (first.isVideo ? "Video" : "Photo")) : quoted.body)
                                                    .font(.system(size: 13.5))
                                                    .foregroundColor(palette.inkPrimary)
                                                    .lineLimit(3)
                                                    .multilineTextAlignment(.leading)
                                                    .frame(maxWidth: .infinity, alignment: .leading)
                                            }
                                        } else if !quoted.body.isEmpty {
                                            Text(quoted.body)
                                                .font(.system(size: 13.5))
                                                .foregroundColor(palette.inkPrimary)
                                                .lineLimit(quoted.mediaItems.isEmpty ? 4 : 3)
                                                .multilineTextAlignment(.leading)
                                        }
                                        if let qSpace = quoted.space {
                                            HStack(spacing: 8) {
                                                Image(systemName: qSpace.status == "live" ? "waveform" : (qSpace.status == "scheduled" ? "calendar" : "play.circle.fill"))
                                                    .foregroundColor(.white)
                                                    .font(.system(size: 13, weight: .bold))
                                                VStack(alignment: .leading, spacing: 2) {
                                                    Text(qSpace.status == "live" ? "LIVE SPACE" : (qSpace.status == "scheduled" ? "SCHEDULED SPACE" : "RECORDED SPACE"))
                                                        .font(.system(size: 10, weight: .heavy))
                                                        .foregroundColor(.white.opacity(0.85))
                                                    Text(qSpace.title)
                                                        .font(.system(size: 13, weight: .bold))
                                                        .foregroundColor(.white)
                                                        .lineLimit(1)
                                                }
                                                Spacer()
                                            }
                                            .padding(10)
                                            .background(RoundedRectangle(cornerRadius: 12).fill(Color(hex: 0x26120B)))
                                        }
                                    }
                                    .padding(12)
                                    .frame(maxWidth: .infinity, alignment: .leading)

                                    if !quoted.mediaItems.isEmpty && post.effectiveMedia.isEmpty {
                                        Divider().background(palette.borderHairline)
                                        KruzQuoteMediaGridIOS(items: quoted.mediaItems, compact: false)
                                    }
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(palette.bgSubtle)
                                .clipShape(RoundedRectangle(cornerRadius: 14))
                                .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.borderHairline, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                            }
                        }

                        if let linkStr = post.linkPreviewUrl, !linkStr.isEmpty {
                            let lp = KruzLinkPreviewData(
                                url: linkStr,
                                siteName: nil,
                                title: post.linkPreviewTitle,
                                description: post.linkPreviewDescription,
                                image: post.linkPreviewImage
                            )
                            KruzLinkPreviewCard(
                                palette: palette,
                                preview: lp,
                                compact: true,
                                onOpen: { url in onOpenLink(url) }
                            )
                        }

                        if let ct = post.cashtag {
                            Button { onOpenPostMarket(post) } label: {
                                cashtagCard(ct)
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    // Exact 5-slot action bar + KZ Market chip
                    HStack(spacing: 10) {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 14) {
                                Button { onOpenPost(post.id) } label: {
                                    HStack(spacing: 4) {
                                        Image(systemName: "bubble.left")
                                        let rc = totalReplies(post.replies)
                                        if rc > 0 {
                                            Text(KruzFormat.compactCount(rc))
                                                .monospacedDigit()
                                                .lineLimit(1)
                                                .fixedSize(horizontal: true, vertical: false)
                                        }
                                    }
                                }
                                .buttonStyle(.plain)

                                Button { onOpenRepostMenu(post) } label: {
                                    HStack(spacing: 4) {
                                        Image(systemName: "arrow.2.squarepath")
                                        Text(KruzFormat.compactCount(post.reposts))
                                            .monospacedDigit()
                                            .lineLimit(1)
                                            .fixedSize(horizontal: true, vertical: false)
                                    }
                                    .foregroundColor(post.reposted ? palette.emerald : palette.inkSecondary)
                                }
                                .buttonStyle(.plain)

                                Button {
                                    onToggleLike(post, nil)
                                } label: {
                                    HStack(spacing: 4) {
                                        Image(systemName: post.liked ? "heart.fill" : "heart")
                                        Text(KruzFormat.compactCount(post.likes))
                                            .monospacedDigit()
                                            .lineLimit(1)
                                            .fixedSize(horizontal: true, vertical: false)
                                    }
                                    .foregroundColor(post.liked ? palette.coral : palette.inkSecondary)
                                }
                                .buttonStyle(.plain)

                                Button {
                                    if isMine, let cb = onOpenPostAnalytics {
                                        cb(post.id)
                                    } else {
                                        onOpenPost(post.id)
                                    }
                                } label: {
                                    HStack(spacing: 4) {
                                        KruzViewsBarsIcon(size: 13.5, color: palette.inkSecondary)
                                        Text(KruzFormat.compactCount(viewCountOverride ?? post.views))
                                            .monospacedDigit()
                                            .lineLimit(1)
                                            .fixedSize(horizontal: true, vertical: false)
                                    }
                                    .foregroundColor(palette.inkSecondary)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)

                        HStack(spacing: 12) {
                            Button { onOpenPostMarket(post) } label: {
                                Text("KZ")
                                    .font(.system(size: 10.5, weight: .heavy))
                                    .foregroundColor(palette.brand)
                            }
                            .buttonStyle(.plain)

                            Button {
                                onToggleBookmark(post)
                            } label: {
                                Image(systemName: post.bookmarked ? "bookmark.fill" : "bookmark")
                                    .foregroundColor(post.bookmarked ? palette.brand : palette.inkSecondary)
                            }
                            .buttonStyle(.plain)

                            Button { onOpenShareSheet(post) } label: {
                                Image(systemName: "square.and.arrow.up")
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .font(.system(size: 12.5))
                    .foregroundColor(palette.inkSecondary)
                    .padding(.top, 4)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 13)
            } else {
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(Array(inlineParts.enumerated()), id: \.element.id) { idx, part in
                        let drawRail = idx < inlineParts.count - 1 || hasMoreParts
                        HStack(alignment: .top, spacing: 11) {
                            VStack(spacing: 0) {
                                Button { onOpenProfile(part.handle) } label: {
                                    KruzAvatar(
                                        initials: part.initials,
                                        colorHex: part.accentHex,
                                        imageName: part.avatarImage,
                                        avatarUrl: part.avatarUrl,
                                        size: 38,
                                        isSquare: part.isSquareAvatar
                                    )
                                }
                                .buttonStyle(.plain)
                                if drawRail {
                                    Rectangle()
                                        .fill(palette.borderStrong)
                                        .frame(width: 2)
                                        .frame(maxHeight: .infinity)
                                        .padding(.top, 4)
                                }
                            }
                            .frame(width: 38)

                            VStack(alignment: .leading, spacing: 6) {
                                HStack(spacing: 4) {
                                    Text(part.authorName)
                                        .font(.system(size: 14.5, weight: .bold))
                                        .foregroundColor(palette.inkPrimary)
                                        .lineLimit(1)
                                    if part.verified {
                                        KruzVerifiedBadge(size: 12.5, isOrg: part.isOrg, isGov: part.isGov, palette: palette)
                                    }
                                    if let org = part.affiliatedOrg, !org.isEmpty {
                                        KruzAffiliateBadge(orgName: org, avatarUrl: part.affiliatedOrgAvatarUrl, size: 14, palette: palette)
                                    }
                                    Text("@\(part.handle) · \(part.timeAgo)")
                                        .font(.system(size: 13))
                                        .foregroundColor(palette.inkMuted)
                                        .lineLimit(1)
                                    Spacer(minLength: 4)
                                    if idx == 0 {
                                        KruzMoreMenu(palette: palette, items: buildMenuActions())
                                    }
                                }
                                Button { onOpenPost(part.id) } label: {
                                    VStack(alignment: .leading, spacing: 6) {
                                        if !part.body.isEmpty {
                                            Text(part.body)
                                                .font(.system(size: 15))
                                                .foregroundColor(palette.inkPrimary)
                                                .multilineTextAlignment(.leading)
                                        }
                                        ForEach(part.effectiveMedia) { media in
                                            KruzMediaFrame(
                                                imageName: media.imageName.isEmpty ? nil : media.imageName,
                                                urlString: media.url,
                                                isVideo: media.isVideo,
                                                durationLabel: media.durationLabel
                                            )
                                        }
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                }
                                .buttonStyle(.plain)

                                HStack {
                                    Button { onOpenPost(part.id) } label: {
                                        HStack(spacing: 4) {
                                            Image(systemName: "bubble.left")
                                            let rc = totalReplies(part.replies)
                                            if rc > 0 { Text("\(rc)") }
                                        }
                                    }
                                    .buttonStyle(.plain)
                                    Spacer()
                                    Button { onOpenRepostMenu(part) } label: {
                                        HStack(spacing: 4) {
                                            Image(systemName: "arrow.2.squarepath")
                                            Text(fmt(part.reposts))
                                        }
                                        .foregroundColor(part.reposted ? palette.emerald : palette.inkSecondary)
                                    }
                                    .buttonStyle(.plain)
                                    Spacer()
                                    HStack(spacing: 4) {
                                        Image(systemName: part.liked ? "heart.fill" : "heart")
                                        Text(fmt(part.likes))
                                    }
                                    .foregroundColor(part.liked ? palette.coral : palette.inkSecondary)
                                    .onTapGesture {
                                        onToggleLike(post, idx == 0 ? nil : part.id)
                                    }
                                    Spacer()
                                    Button { onOpenShareSheet(part) } label: {
                                        Image(systemName: "square.and.arrow.up")
                                    }
                                    .buttonStyle(.plain)
                                }
                                .font(.system(size: 12.5))
                                .foregroundColor(palette.inkSecondary)
                                .padding(.top, 2)
                                .padding(.bottom, drawRail ? 14 : 0)
                            }
                        }
                    }

                    if hasMoreParts {
                        Button { onOpenPost(post.id) } label: {
                            HStack(spacing: 11) {
                                KruzAvatar(
                                    initials: post.initials,
                                    colorHex: post.accentHex,
                                    imageName: post.avatarImage,
                                    avatarUrl: post.avatarUrl,
                                    size: 22,
                                    isSquare: post.isSquareAvatar
                                )
                                .frame(width: 38, alignment: .center)
                                Text("Show this thread")
                                    .font(.system(size: 13.5, weight: .semibold))
                                    .foregroundColor(palette.brand)
                                Spacer()
                            }
                            .padding(.top, 4)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 13)
            }
        }
        .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }
    }

    private func buildMenuActions() -> [KruzMenuAction] {
        var actions: [KruzMenuAction] = [
            KruzMenuAction(title: "Open Post Market (KZ)", systemIcon: "chart.line.uptrend.xyaxis") {
                onOpenPostMarket(post)
            },
            KruzMenuAction(title: "Share post", systemIcon: "square.and.arrow.up") {
                onOpenShareSheet(post)
            },
        ]
        if isMine {
            actions.append(KruzMenuAction(title: post.isPinned ? "Unpin from profile" : "Pin to profile", systemIcon: "pin") {
                onTogglePin(post)
            })
            if KruzEditWindow.isEditable(createdAt: post.createdAtIso) {
                actions.append(KruzMenuAction(title: "Edit post", systemIcon: "pencil") {
                    onEditPost(post)
                })
            }
            actions.append(KruzMenuAction(title: "Delete post", systemIcon: "trash", destructive: true) {
                onDeletePost(post)
            })
        }
        return actions
    }

    private func pollBlock(poll: PulsePoll) -> some View {
        let total = max(1, poll.options.reduce(0) { $0 + $1.votes })
        let hasVoted = poll.selectedId != nil
        return VStack(alignment: .leading, spacing: 7) {
            ForEach(poll.options) { opt in
                let pct = Int(round(Double(opt.votes) * 100.0 / Double(total)))
                let isSelected = poll.selectedId == opt.id
                Button {
                    onVotePoll(post.id, opt.id)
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
}

/// Matte Kruz card for a reposted comment/reply across Home feed and Profile Reposts tab.
struct KruzRepostedCommentCard: View {
    let palette: KruzPalette
    let item: RepostedCommentItem
    var isSelfReposter: Bool = false
    var onOpenTarget: (RepostedCommentItem) -> Void = { _ in }
    var onOpenProfile: (String) -> Void = { _ in }

    private var kindLabel: String {
        switch item.parentPostKind.lowercased() {
        case "reel": return "Reel comment"
        case "squad": return "Squad comment"
        default: return "reply"
        }
    }

    private var parentLabel: String {
        switch item.parentPostKind.lowercased() {
        case "reel": return "reel"
        case "squad": return "Squad post"
        default: return "post"
        }
    }

    private var authorInitials: String {
        let parts = item.authorName.split(separator: " ").compactMap { $0.first }
        let raw = String(parts.prefix(2)).uppercased()
        return raw.isEmpty ? "K" : raw
    }

    var body: some View {
        Button { onOpenTarget(item) } label: {
            VStack(alignment: .leading, spacing: 9) {
                HStack(spacing: 6) {
                    Image(systemName: "arrow.2.squarepath")
                        .font(.system(size: 11.5, weight: .bold))
                        .foregroundColor(palette.emerald)
                    Text(
                        isSelfReposter
                            ? "You reposted a \(kindLabel)"
                            : "\(item.reposterName.isEmpty ? "@\(item.reposterHandle)" : item.reposterName) reposted a \(kindLabel)"
                    )
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(palette.emerald)
                    .lineLimit(1)
                }

                HStack(spacing: 9) {
                    KruzAvatar(
                        initials: authorInitials,
                        colorHex: item.isOrg ? 0x1F2430 : 0x2E323B,
                        avatarUrl: item.avatarUrl,
                        size: 34,
                        isSquare: item.isSquareAvatar
                    )
                    VStack(alignment: .leading, spacing: 1) {
                        HStack(spacing: 4) {
                            Text(item.authorName.isEmpty ? "@\(item.handle)" : item.authorName)
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                                .lineLimit(1)
                            if item.verified {
                                KruzVerifiedBadge(size: 12, isOrg: item.isOrg, isGov: item.isGov, palette: palette)
                            }
                        }
                        Text("@\(item.handle)\(item.timeAgo.isEmpty ? "" : " · \(item.timeAgo)")")
                            .font(.system(size: 12))
                            .foregroundColor(palette.inkMuted)
                            .lineLimit(1)
                    }
                    Spacer()
                }
                .onTapGesture {
                    if !item.handle.isEmpty { onOpenProfile(item.handle) }
                }

                if !item.body.isEmpty {
                    Text(item.body)
                        .font(.system(size: 14.5))
                        .foregroundColor(palette.inkPrimary)
                        .multilineTextAlignment(.leading)
                }

                HStack(spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("View \(kindLabel) on \(item.parentPostAuthorHandle.isEmpty ? "" : "@\(item.parentPostAuthorHandle)'s ")\(parentLabel)")
                            .font(.system(size: 11.5, weight: .bold))
                            .foregroundColor(palette.brand)
                            .lineLimit(1)
                        if !item.parentPostSnippet.isEmpty {
                            Text(item.parentPostSnippet)
                                .font(.system(size: 12))
                                .foregroundColor(palette.inkMuted)
                                .lineLimit(1)
                        }
                    }
                    Spacer()
                    Image(systemName: "chevron.right")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(palette.inkMuted)
                }
                .padding(.horizontal, 11)
                .padding(.vertical, 9)
                .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgCanvas))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.borderHairline, lineWidth: 1))
            }
            .padding(14)
            .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))
            .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.borderHairline, lineWidth: 1))
            .padding(.horizontal, 14)
        }
        .buttonStyle(.plain)
    }
}

/// Minimal X-style 3-bar analytics icon (no outer frame, no baseline axis).
public struct KruzViewsBarsIcon: View {
    public var size: CGFloat = 14
    public var color: Color = .secondary

    public init(size: CGFloat = 14, color: Color = .secondary) {
        self.size = size
        self.color = color
    }

    public var body: some View {
        HStack(alignment: .bottom, spacing: max(1.6, size * 0.16)) {
            Capsule(style: .continuous)
                .fill(color)
                .frame(width: max(1.5, size * 0.15), height: size * 0.48)
            Capsule(style: .continuous)
                .fill(color)
                .frame(width: max(1.5, size * 0.15), height: size * 0.96)
            Capsule(style: .continuous)
                .fill(color)
                .frame(width: max(1.5, size * 0.15), height: size * 0.68)
        }
        .frame(height: size, alignment: .bottom)
        .accessibilityHidden(true)
    }
}

/// Modern X (Twitter)-style feed media renderer:
/// 1 item -> rounded 16pt frame, 2 items -> tall side-by-side cards (4pt gap),
/// 3+ items -> horizontal scrollable carousel with next-card peek and index pill.
public struct KruzPostMediaGridIOS: View {
    public let items: [PostMediaItem]
    let palette: KruzPalette

    public var body: some View {
        if items.count == 1 {
            let media = items[0]
            KruzMediaFrame(
                imageName: media.imageName.isEmpty ? nil : media.imageName,
                urlString: media.url,
                isVideo: media.isVideo,
                durationLabel: media.durationLabel,
                cornerRadius: 16
            )
        } else if items.count == 2 {
            HStack(spacing: 4) {
                tile(items[0]).frame(maxWidth: .infinity, maxHeight: .infinity)
                tile(items[1]).frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .aspectRatio(1.42, contentMode: .fit)
            .clipShape(RoundedRectangle(cornerRadius: 16))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.borderHairline, lineWidth: 1))
        } else if items.count >= 3 {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 4) {
                    ForEach(Array(items.enumerated()), id: \.offset) { idx, item in
                        ZStack(alignment: .topTrailing) {
                            tile(item)
                                .frame(width: 248, height: 288)
                                .clipShape(RoundedRectangle(cornerRadius: 14))
                                .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.borderHairline, lineWidth: 1))
                            Text("\(idx + 1)/\(items.count)")
                                .font(.system(size: 10, weight: .bold))
                                .foregroundColor(.white)
                                .padding(.horizontal, 7)
                                .padding(.vertical, 2)
                                .background(Capsule().fill(Color.black.opacity(0.6)))
                                .padding(8)
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func tile(_ item: PostMediaItem) -> some View {
        let src = item.thumbnailUrl ?? item.url ?? ""
        Color.black.opacity(0.14)
            .overlay(
                KruzBannerImage(
                    name: item.imageName.isEmpty ? nil : item.imageName,
                    urlString: src.isEmpty ? nil : src
                )
            )
            .overlay {
                if item.isVideo {
                    Image(systemName: "play.fill")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(.white)
                        .padding(10)
                        .background(Circle().fill(Color.black.opacity(0.65)))
                }
            }
            .clipped()
    }
}

/// X (Twitter)-style 1 / 2 / 3 / 4+ adaptive media grid for Quote cards and Post Market previews.
public struct KruzQuoteMediaGridIOS: View {
    public let items: [PostMediaItem]
    public var compact: Bool = false

    public init(items: [PostMediaItem], compact: Bool = false) {
        self.items = items
        self.compact = compact
    }

    @ViewBuilder
    private func tile(_ item: PostMediaItem, extraCount: Int = 0) -> some View {
        let src = item.thumbnailUrl ?? item.url ?? ""
        Color.black.opacity(0.14)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .overlay(
                AsyncImage(url: URL(string: src)) { phase in
                    if let img = phase.image {
                        img.resizable().scaledToFill()
                    } else {
                        Color.black.opacity(0.14)
                    }
                }
            )
            .overlay {
                if item.isVideo {
                    Image(systemName: "play.fill")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(.white)
                        .padding(10)
                        .background(Circle().fill(Color.black.opacity(0.65)))
                }
            }
            .overlay {
                if extraCount > 0 {
                    ZStack {
                        Color.black.opacity(0.52)
                        Text("+\(extraCount)")
                            .font(.system(size: 20, weight: .heavy))
                            .foregroundColor(.white)
                    }
                }
            }
            .clipped()
    }

    public var body: some View {
        if items.count == 1 {
            let first = items[0]
            let src = first.thumbnailUrl ?? first.url ?? ""
            let targetH: CGFloat = compact ? 148 : 180
            Color.black.opacity(0.14)
                .frame(maxWidth: .infinity)
                .frame(height: targetH)
                .overlay(
                    AsyncImage(url: URL(string: src)) { phase in
                        if let img = phase.image {
                            img.resizable().scaledToFill()
                        } else {
                            Color.black.opacity(0.14)
                        }
                    }
                )
                .overlay {
                    if first.isVideo {
                        Image(systemName: "play.fill")
                            .font(.system(size: 18, weight: .bold))
                            .foregroundColor(.white)
                            .padding(12)
                            .background(Circle().fill(Color.black.opacity(0.65)))
                    }
                }
                .clipped()
        } else if items.count == 2 {
            HStack(spacing: 2) {
                tile(items[0]).frame(maxWidth: .infinity, maxHeight: .infinity)
                tile(items[1]).frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .frame(height: compact ? 144 : 172)
        } else if items.count == 3 {
            HStack(spacing: 2) {
                tile(items[0]).frame(maxWidth: .infinity, maxHeight: .infinity)
                VStack(spacing: 2) {
                    tile(items[1]).frame(maxWidth: .infinity, maxHeight: .infinity)
                    tile(items[2]).frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .frame(height: compact ? 152 : 180)
        } else if items.count >= 4 {
            VStack(spacing: 2) {
                HStack(spacing: 2) {
                    tile(items[0]).frame(maxWidth: .infinity, maxHeight: .infinity)
                    tile(items[1]).frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                HStack(spacing: 2) {
                    tile(items[2]).frame(maxWidth: .infinity, maxHeight: .infinity)
                    tile(items[3], extraCount: max(0, items.count - 4)).frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
            .frame(height: compact ? 156 : 184)
        }
    }
}
