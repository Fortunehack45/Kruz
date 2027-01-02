import SwiftUI

struct GroupedNotification: Identifiable {
    let key: String
    let type: String
    let items: [NotificationItem]
    let uniqueActors: [NotificationItem]
    let latest: NotificationItem
    let headline: String
    let preview: String
    let unread: Bool
    let isSingleTarget: Bool

    var id: String { key }
}

func groupNotifications(_ items: [NotificationItem]) -> [GroupedNotification] {
    var order: [String] = []
    var buckets: [String: [NotificationItem]] = [:]

    for item in items {
        let t = item.type.lowercased()
        let key: String
        switch t {
        case "post":
            key = "post"
        case "like", "comment_like", "story_like":
            let target = (item.targetPostId?.isEmpty == false ? item.targetPostId : nil) ?? String(item.body.trimmingCharacters(in: .whitespacesAndNewlines).prefix(40)).lowercased()
            key = "like:\(t):\(target)"
        case "repost":
            let target = (item.targetPostId?.isEmpty == false ? item.targetPostId : nil) ?? String(item.body.trimmingCharacters(in: .whitespacesAndNewlines).prefix(40)).lowercased()
            key = "repost:\(target)"
        case "follow":
            key = "follow"
        case "contact_joined":
            key = "contact_joined"
        case "profile_visit":
            key = "profile_visit"
        case "community_post":
            let slug = (item.targetCommunitySlug?.isEmpty == false ? item.targetCommunitySlug : nil) ?? item.title.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            key = "community_post:\(slug)"
        default:
            key = "single:\(item.id)"
        }
        if buckets[key] == nil { order.append(key) }
        buckets[key, default: []].append(item)
    }

    return order.compactMap { key in
        guard let list = buckets[key], let latest = list.first else { return nil }
        var seen = Set<String>()
        var uniqueActors: [NotificationItem] = []
        for n in list {
            let aid = n.actorHandle.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            let fallback = n.actorName.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            let idKey = aid.isEmpty ? (fallback.isEmpty ? n.id : fallback) : aid
            if seen.insert(idKey).inserted { uniqueActors.append(n) }
        }
        let t = latest.type.lowercased()
        let dedupItems = (t == "follow" || t == "profile_visit") ? uniqueActors : list
        let isSingleTarget = ["like", "comment_like", "story_like", "repost"].contains(t) && (latest.targetPostId?.isEmpty == false)
        let headline = dedupItems.count >= 2 ? buildNotificationGroupHeadline(type: t, items: dedupItems, uniqueActors: uniqueActors) : latest.title
        return GroupedNotification(
            key: key,
            type: t,
            items: dedupItems,
            uniqueActors: uniqueActors,
            latest: latest,
            headline: headline,
            preview: latest.body,
            unread: list.contains(where: { !$0.read }),
            isSingleTarget: isSingleTarget
        )
    }
}

private func buildNotificationGroupHeadline(type: String, items: [NotificationItem], uniqueActors: [NotificationItem]) -> String {
    let first = uniqueActors.first ?? items[0]
    let primary = first.actorName.isEmpty ? (first.actorHandle.isEmpty ? "Someone" : first.actorHandle) : first.actorName
    let secondName: String? = uniqueActors.count > 1
        ? (uniqueActors[1].actorName.isEmpty ? uniqueActors[1].actorHandle : uniqueActors[1].actorName)
        : nil
    let actorCount = uniqueActors.count
    let totalCount = items.count

    switch type {
    case "post":
        if actorCount <= 1 { return "\(totalCount) new posts from \(primary)" }
        if actorCount == 2, let s = secondName { return "New post notifications for \(primary) and \(s)" }
        return "New post notifications for \(primary) and \(actorCount - 1) others"
    case "like", "comment_like", "story_like":
        let noun = type == "comment_like" ? "reply" : (type == "story_like" ? "story" : "post")
        if actorCount <= 1 { return "\(primary) liked \(totalCount) of your \(noun == "reply" ? "replies" : "\(noun)s")" }
        if actorCount == 2, let s = secondName { return "\(primary) and \(s) liked your \(noun)" }
        return "\(primary) and \(actorCount - 1) others liked your \(noun)"
    case "repost":
        if actorCount <= 1 { return "\(primary) reposted \(totalCount) times" }
        if actorCount == 2, let s = secondName { return "\(primary) and \(s) reposted your post" }
        return "\(primary) and \(actorCount - 1) others reposted your post"
    case "follow":
        if actorCount == 2, let s = secondName { return "\(primary) and \(s) followed you" }
        if actorCount > 2 { return "\(primary) and \(actorCount - 1) others followed you" }
        return "\(primary) followed you"
    case "contact_joined":
        if actorCount == 2, let s = secondName { return "\(primary) and \(s) joined Kruz" }
        if actorCount > 2 { return "\(primary) and \(actorCount - 1) other contacts joined Kruz" }
        return items[0].title.isEmpty ? "\(primary) just joined Kruz!" : items[0].title
    case "profile_visit":
        if actorCount == 2, let s = secondName { return "\(primary) and \(s) viewed your profile" }
        if actorCount > 2 { return "\(primary) and \(actorCount - 1) others viewed your profile" }
        return "\(primary) viewed your profile"
    case "community_post":
        let latest = items[0]
        let comm = (latest.targetCommunitySlug?.isEmpty == false ? latest.targetCommunitySlug : nil) ?? latest.title.replacingOccurrences(of: "New post in ", with: "")
        if actorCount <= 1 { return "\(totalCount) new posts in \(comm)" }
        if actorCount == 2, let s = secondName { return "New posts in \(comm) from \(primary) and \(s)" }
        return "New posts in \(comm) from \(primary) and \(actorCount - 1) others"
    default:
        return items[0].title
    }
}

/// Full-Screen Notifications Page — X-style grouped stacks with "Wallet" filter,
/// Mark all read, notification settings gear, and iPad 2-pane split support.
struct NotificationsView: View {
    let palette: KruzPalette
    @Binding var notifications: [NotificationItem]
    let onSelectNotification: (NotificationItem) -> Void
    var onOpenProfile: ((String) -> Void)? = nil
    var onConfirmLoginSession: ((String) -> Void)? = nil
    var onRevokeLoginSession: ((String) -> Void)? = nil
    var onOpenDevicesSettings: (() -> Void)? = nil
    let onOpenSettings: () -> Void
    let onBack: () -> Void

    @Environment(\.kruzLayoutMode) private var layoutMode
    @State private var selectedFilter = "All"
    @State private var selectedNotificationId: String? = nil
    @State private var expandedGroups: Set<String> = []

    private let filters = ["All", "Visits", "Mentions", "Replies", "Follows", "Wallet", "Campus"]

    private var filtered: [NotificationItem] {
        notifications.filter { n in
            switch selectedFilter {
            case "Visits": return n.category == "visit" || n.type == "profile_visit"
            case "Mentions": return n.category == "mention" || n.type == "mention" || n.type == "quote"
            case "Replies": return n.category == "reply" || ["reply", "comment", "comment_reply"].contains(n.type)
            case "Follows": return n.category == "follow" || n.type == "follow"
            case "Wallet": return n.category == "wallet" || ["tip", "transfer", "subscribe", "market_trade", "withdrawal", "kz_reward"].contains(n.type)
            case "Campus": return n.category == "campus" || n.category == "space" || ["post", "suggested_post", "suggested", "community_post", "live", "space", "community_join"].contains(n.type)
            default: return true
            }
        }
    }

    var body: some View {
        Group {
            if layoutMode == .expanded {
                HStack(spacing: 0) {
                    listPane
                        .frame(width: 400)
                        .overlay(alignment: .trailing) { Rectangle().fill(palette.borderHairline).frame(width: 1) }

                    if let sid = selectedNotificationId, let item = notifications.first(where: { $0.id == sid }) {
                        VStack(alignment: .leading, spacing: 14) {
                            Text(item.title)
                                .font(.system(size: 20, weight: .heavy))
                                .foregroundColor(palette.inkPrimary)
                            if !item.body.isEmpty {
                                Text(item.body)
                                    .font(.system(size: 15))
                                    .foregroundColor(palette.inkSecondary)
                            }
                            Text("@\(item.actorHandle) · \(item.timeAgo)")
                                .font(.system(size: 13))
                                .foregroundColor(palette.inkMuted)
                            Button("Open") { onSelectNotification(item) }
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(.white)
                                .padding(.horizontal, 20)
                                .frame(height: 42)
                                .background(Capsule().fill(palette.brand))
                            Spacer()
                        }
                        .padding(24)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    } else {
                        VStack(spacing: 10) {
                            Image(systemName: "bell.fill")
                                .font(.system(size: 32))
                                .foregroundColor(palette.brand)
                            Text("Select a notification")
                                .font(.system(size: 17, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                        }
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                    }
                }
            } else {
                listPane
            }
        }
        .background(palette.bgCanvas)
    }

    private func markGroupRead(_ group: GroupedNotification) {
        let unreadIds = Set(group.items.filter { !$0.read }.map(\.id))
        guard !unreadIds.isEmpty else { return }
        for i in notifications.indices where unreadIds.contains(notifications[i].id) {
            notifications[i].read = true
        }
        Task {
            for id in unreadIds {
                _ = await KruzBackendClient.shared.markNotificationsRead(notificationId: id)
            }
        }
    }

    private var listPane: some View {
        let unreadGroups = groupNotifications(filtered.filter { !$0.read })
        let earlierGroups = groupNotifications(filtered.filter { $0.read })

        return VStack(spacing: 0) {
            HStack {
                HStack(spacing: 10) {
                    Button(action: onBack) {
                        Image(systemName: "arrow.left")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .frame(width: 34, height: 34)
                            .background(Circle().fill(palette.bgCard))
                    }
                    Text("Notifications")
                        .font(.system(size: 18, weight: .heavy))
                        .foregroundColor(palette.inkPrimary)
                }
                Spacer()
                HStack(spacing: 10) {
                    if notifications.contains(where: { !$0.read }) {
                        Button("Mark all read") {
                            for i in notifications.indices { notifications[i].read = true }
                            Task { _ = await KruzBackendClient.shared.markNotificationsRead(notificationId: nil) }
                        }
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundColor(palette.brand)
                    }
                    Button(action: onOpenSettings) {
                        Image(systemName: "gearshape")
                            .font(.system(size: 16))
                            .foregroundColor(palette.inkPrimary)
                            .frame(width: 34, height: 34)
                            .background(Circle().fill(palette.bgCard))
                    }
                }
            }
            .padding(.horizontal, 16)
            .frame(height: 56)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(filters, id: \.self) { label in
                        let active = selectedFilter == label
                        Button { selectedFilter = label } label: {
                            Text(label)
                                .font(.system(size: 12.5, weight: active ? .bold : .semibold))
                                .foregroundColor(active ? palette.btnSolidInk : palette.inkSecondary)
                                .padding(.horizontal, 15)
                                .frame(height: 32)
                                .background(Capsule().fill(active ? palette.btnSolidBg : palette.bgCard))
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 6)
            }

            if filtered.isEmpty {
                Spacer()
                VStack(spacing: 8) {
                    Image(systemName: "bell").font(.system(size: 28)).foregroundColor(palette.inkMuted)
                    Text("No notifications yet").font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                    Text("Likes, replies, mentions, follows, wallet alerts, and messages will show up here.")
                        .font(.system(size: 13))
                        .foregroundColor(palette.inkMuted)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 32)
                }
                Spacer()
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 0) {
                        if !unreadGroups.isEmpty {
                            Text("NEW")
                                .font(.system(size: 11.5, weight: .bold))
                                .foregroundColor(palette.inkMuted)
                                .padding(.horizontal, 16)
                                .padding(.top, 12)
                                .padding(.bottom, 6)
                            ForEach(unreadGroups) { group in
                                if group.items.count >= 2 {
                                    groupedRowView(group)
                                } else {
                                    rowView(group.latest)
                                }
                            }
                        }
                        if !earlierGroups.isEmpty {
                            Text("EARLIER")
                                .font(.system(size: 11.5, weight: .bold))
                                .foregroundColor(palette.inkMuted)
                                .padding(.horizontal, 16)
                                .padding(.top, 14)
                                .padding(.bottom, 6)
                            ForEach(earlierGroups) { group in
                                if group.items.count >= 2 {
                                    groupedRowView(group)
                                } else {
                                    rowView(group.latest)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private func groupedRowView(_ group: GroupedNotification) -> some View {
        let primary = group.uniqueActors.first ?? group.latest
        let shown = Array(group.uniqueActors.prefix(6))
        let overflow = max(0, group.uniqueActors.count - shown.count)
        let isExpanded = expandedGroups.contains(group.key)

        return VStack(spacing: 0) {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: iconForType(group.type))
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundColor(badgeColorForType(group.type))
                    .frame(width: 32, alignment: .center)
                    .padding(.top, 4)

                VStack(alignment: .leading, spacing: 6) {
                    let overlapStack = shown.count > 4
                    let showExpandLink = !group.isSingleTarget && (!["follow", "profile_visit"].contains(group.type) || group.uniqueActors.count > 2)
                    HStack(spacing: overlapStack ? -6 : 5) {
                        ForEach(shown) { actor in
                            let cleanHandle = actor.actorHandle.trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
                            Button {
                                if !cleanHandle.isEmpty {
                                    onOpenProfile?(cleanHandle)
                                } else {
                                    onSelectNotification(actor)
                                }
                            } label: {
                                if overlapStack {
                                    KruzAvatar(
                                        initials: actor.actorInitials,
                                        colorHex: actor.accentHex,
                                        avatarUrl: actor.actorAvatarUrl,
                                        size: 32,
                                        isSquare: actor.actorIsSquare
                                    )
                                    .padding(1.5)
                                    .background(
                                        actor.actorIsSquare
                                            ? AnyView(RoundedRectangle(cornerRadius: max(6, 32 * 0.24) + 1.5).fill(palette.bgCanvas))
                                            : AnyView(Circle().fill(palette.bgCanvas))
                                    )
                                } else {
                                    KruzAvatar(
                                        initials: actor.actorInitials,
                                        colorHex: actor.accentHex,
                                        avatarUrl: actor.actorAvatarUrl,
                                        size: 32,
                                        isSquare: actor.actorIsSquare
                                    )
                                }
                            }
                            .buttonStyle(.plain)
                        }
                        if overflow > 0 {
                            Text("+\(overflow)")
                                .font(.system(size: 11, weight: .bold))
                                .foregroundColor(palette.inkSecondary)
                                .padding(.horizontal, 7)
                                .frame(height: 22)
                                .background(Capsule().fill(palette.bgCard))
                                .padding(.leading, 6)
                        }
                    }

                    HStack(spacing: 4) {
                        Text("\(group.headline) ·\u{00A0}\(group.latest.timeAgo)")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .lineLimit(2)
                        if primary.actorVerified {
                            KruzVerifiedBadge(size: 12, isOrg: primary.actorIsSquare, isGov: primary.actorIsGov, palette: palette)
                        }
                    }

                    if !group.preview.isEmpty && ["like", "comment_like", "story_like", "repost", "community_post"].contains(group.type) {
                        Text(group.preview)
                            .font(.system(size: 13))
                            .foregroundColor(palette.inkMuted)
                            .lineLimit(2)
                    }

                    if showExpandLink {
                        Text(isExpanded ? "Hide details" : "Show all \(group.items.count)")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(palette.brand)
                    }
                }
                Spacer()
                if group.isSingleTarget, let mediaUrlStr = group.latest.postMediaUrl, !mediaUrlStr.isEmpty, let mediaUrl = URL(string: mediaUrlStr) {
                    ZStack {
                        AsyncImage(url: mediaUrl) { phase in
                            if let img = phase.image {
                                img.resizable().scaledToFill()
                            } else {
                                palette.bgSubtle
                            }
                        }
                        .frame(width: 46, height: 46)
                        .clipped()
                        if group.latest.postMediaIsVideo {
                            Circle()
                                .fill(Color.black.opacity(0.6))
                                .frame(width: 20, height: 20)
                                .overlay(
                                    Image(systemName: "play.fill")
                                        .font(.system(size: 9))
                                        .foregroundColor(.white)
                                )
                        }
                        if group.latest.postMediaCount > 1 {
                            VStack {
                                Spacer()
                                HStack {
                                    Spacer()
                                    Text("+\(group.latest.postMediaCount - 1)")
                                        .font(.system(size: 9, weight: .heavy))
                                        .foregroundColor(.white)
                                        .padding(.horizontal, 3.5)
                                        .padding(.vertical, 1)
                                        .background(RoundedRectangle(cornerRadius: 4).fill(Color.black.opacity(0.72)))
                                        .padding(2)
                                }
                            }
                        }
                    }
                    .frame(width: 46, height: 46)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.borderHairline, lineWidth: 0.5))
                }
                if group.unread {
                    Circle().fill(palette.brand).frame(width: 8, height: 8).padding(.top, 6)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(group.unread ? palette.brand.opacity(0.06) : palette.bgCanvas)
            .contentShape(Rectangle())
            .onTapGesture {
                markGroupRead(group)
                if group.isSingleTarget {
                    if layoutMode == .expanded { selectedNotificationId = group.latest.id }
                    else { onSelectNotification(group.latest) }
                } else {
                    if isExpanded { expandedGroups.remove(group.key) }
                    else { expandedGroups.insert(group.key) }
                }
            }

            if isExpanded && !group.isSingleTarget {
                VStack(spacing: 0) {
                    ForEach(group.items) { child in
                        rowView(child, compact: true)
                    }
                }
                .padding(.leading, 40)
                .background(palette.bgSubtle.opacity(0.5))
            }
            Rectangle().fill(palette.borderHairline).frame(height: 1)
        }
    }

    @ViewBuilder
    private func rowView(_ n: NotificationItem, compact: Bool = false) -> some View {
        if n.type.lowercased() == "login_alert" {
            let sid = n.loginSessionId ?? ""
            let devName = n.loginDeviceName ?? "Unknown device"
            let details = [n.loginOsLabel, n.loginAppBrowser, n.loginLocation, n.loginIp]
                .compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
                .joined(separator: " · ")
            VStack(alignment: .leading, spacing: 9) {
                HStack(spacing: 10) {
                    Image(systemName: "shield.lefthalf.filled")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundColor(palette.brand)
                        .frame(width: 36, height: 36)
                        .background(Circle().fill(palette.brand.opacity(0.14)))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(n.title.isEmpty ? "New login detected" : n.title)
                            .font(.system(size: 14.5, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                        Text(n.timeAgo)
                            .font(.system(size: 12))
                            .foregroundColor(palette.inkMuted)
                    }
                    Spacer()
                }
                VStack(alignment: .leading, spacing: 3) {
                    Text(devName)
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                    if !details.isEmpty {
                        Text(details)
                            .font(.system(size: 12.5))
                            .foregroundColor(palette.inkSecondary)
                    } else if !n.body.isEmpty {
                        Text(n.body)
                            .font(.system(size: 12.5))
                            .foregroundColor(palette.inkSecondary)
                    }
                }
                .padding(11)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.borderHairline, lineWidth: 1))

                if n.loginResolvedStatus == "revoked" {
                    Text("Device signed out")
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundColor(palette.crimson)
                } else if n.loginVerifiedByUser || n.loginResolvedStatus == "verified" {
                    Text("Confirmed as you")
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundColor(palette.emerald)
                } else if !sid.isEmpty {
                    HStack(spacing: 8) {
                        Button("Yes, it was me") { onConfirmLoginSession?(sid) }
                            .font(.system(size: 12.5, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(Capsule().fill(palette.bgCard))
                        Button("Log out device") { onRevokeLoginSession?(sid) }
                            .font(.system(size: 12.5, weight: .bold))
                            .foregroundColor(palette.crimson)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(Capsule().fill(palette.crimson.opacity(0.14)))
                        Spacer()
                        Button("Manage") { onOpenDevicesSettings?() }
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(palette.brand)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(n.read ? palette.bgCanvas : palette.brand.opacity(0.06))
            .contentShape(Rectangle())
            .onTapGesture { onOpenDevicesSettings?() }
            Rectangle().fill(palette.borderHairline).frame(height: 1)
        } else {
        let useGutter = !compact && ["suggested_post", "suggested", "post", "like", "comment_like", "story_like", "follow"].contains(n.type.lowercased())
        let cleanActorHandle = n.actorHandle.trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
        let isMarketSelf = n.type.lowercased() == "market_trade" && (cleanActorHandle.isEmpty || n.title.lowercased().hasPrefix("you "))
        let safeTitle = n.title.replacingOccurrences(of: #"\$([A-Z0-9]{2,10})"#, with: "$1", options: .regularExpression)
        let safeBody: String = {
            let trimmed = n.body.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.hasPrefix("[KRUZ_GAME:") && trimmed.hasSuffix("]") {
                let inner = String(trimmed.dropFirst().dropLast())
                let parts = inner.split(separator: ":")
                if parts.count >= 3 {
                    switch parts[2].lowercased() {
                    case "chess": return "Challenged you to a 3D Chess match"
                    case "checkers": return "Challenged you to Checkers"
                    case "connect4": return "Challenged you to Connect 4"
                    case "tictactoe": return "Challenged you to Tic-Tac-Toe"
                    default: return "Sent a Campus Game challenge"
                    }
                }
            }
            return n.body.replacingOccurrences(of: #"\$([A-Z0-9]{2,10})"#, with: "$1", options: .regularExpression)
        }()
        VStack(spacing: 0) {
            HStack(alignment: .top, spacing: useGutter ? 10 : 12) {
                if useGutter {
                    Image(systemName: iconForType(n.type))
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(badgeColorForType(n.type))
                        .frame(width: 32, alignment: .center)
                        .padding(.top, 5)
                }
                Button {
                    if !isMarketSelf && !cleanActorHandle.isEmpty {
                        onOpenProfile?(cleanActorHandle)
                    } else {
                        onSelectNotification(n)
                    }
                } label: {
                    ZStack(alignment: .bottomTrailing) {
                        KruzAvatar(
                            initials: isMarketSelf ? "KZ" : n.actorInitials,
                            colorHex: isMarketSelf ? 0x22C55E : n.accentHex,
                            avatarUrl: isMarketSelf ? nil : n.actorAvatarUrl,
                            size: compact ? 34 : (useGutter ? 36 : 42),
                            isSquare: isMarketSelf ? false : n.actorIsSquare
                        )
                        if !useGutter {
                            Image(systemName: iconForType(n.type))
                                .font(.system(size: 9, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 18, height: 18)
                                .background(Circle().fill(badgeColorForType(n.type)))
                                .overlay(Circle().stroke(palette.bgCanvas, lineWidth: 2))
                                .offset(x: 2, y: 2)
                        }
                    }
                }
                .buttonStyle(.plain)

                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 4) {
                        Text(isMarketSelf || n.actorName.isEmpty ? safeTitle : "\(n.actorName) \(safeTitle)")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .lineLimit(2)
                        if !isMarketSelf && n.actorVerified {
                            KruzVerifiedBadge(size: 12, isOrg: n.actorIsSquare, isGov: n.actorIsGov, palette: palette)
                        }
                    }
                    if let stickerUrl = n.stickerUrl, !stickerUrl.isEmpty, let url = URL(string: stickerUrl) {
                        AsyncImage(url: url) { phase in
                            if let img = phase.image {
                                img.resizable().scaledToFit()
                            } else {
                                Color.clear
                            }
                        }
                        .frame(width: 48, height: 48)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                    } else if (n.mediaType ?? "").lowercased() == "sticker" {
                        Text("Sticker")
                            .font(.system(size: 13))
                            .foregroundColor(palette.inkSecondary)
                    } else if !safeBody.isEmpty {
                        if let ceUrl = n.customEmojiUrl, !ceUrl.isEmpty, safeBody.contains("<"), let url = URL(string: ceUrl) {
                            let stripped = safeBody
                                .replacingOccurrences(of: #"<a?:[a-zA-Z0-9_]{2,32}:[0-9a-fA-F-]{36}>"#, with: "", options: .regularExpression)
                                .trimmingCharacters(in: .whitespacesAndNewlines)
                            HStack(spacing: 4) {
                                if !stripped.isEmpty {
                                    Text(stripped)
                                        .font(.system(size: 13))
                                        .foregroundColor(palette.inkSecondary)
                                        .lineLimit(2)
                                }
                                AsyncImage(url: url) { phase in
                                    if let img = phase.image {
                                        img.resizable().scaledToFit()
                                    } else {
                                        Color.clear
                                    }
                                }
                                .frame(width: stripped.isEmpty ? 26 : 18, height: stripped.isEmpty ? 26 : 18)
                            }
                        } else {
                            let cleanText = safeBody
                                .replacingOccurrences(of: #"<a?:[a-zA-Z0-9_]{2,32}:[0-9a-fA-F-]{36}>"#, with: "", options: .regularExpression)
                                .trimmingCharacters(in: .whitespacesAndNewlines)
                            Text(cleanText.isEmpty ? "Emoji" : cleanText)
                                .font(.system(size: 13))
                                .foregroundColor(palette.inkSecondary)
                                .lineLimit(2)
                        }
                    }
                    Text(n.timeAgo)
                        .font(.system(size: 11.5))
                        .foregroundColor(palette.inkMuted)
                }
                Spacer()
                if let mediaUrlStr = n.postMediaUrl, !mediaUrlStr.isEmpty, let mediaUrl = URL(string: mediaUrlStr) {
                    let sz: CGFloat = compact ? 40 : 46
                    ZStack {
                        AsyncImage(url: mediaUrl) { phase in
                            if let img = phase.image {
                                img.resizable().scaledToFill()
                            } else {
                                palette.bgSubtle
                            }
                        }
                        .frame(width: sz, height: sz)
                        .clipped()
                        if n.postMediaIsVideo {
                            Circle()
                                .fill(Color.black.opacity(0.6))
                                .frame(width: 20, height: 20)
                                .overlay(
                                    Image(systemName: "play.fill")
                                        .font(.system(size: 9))
                                        .foregroundColor(.white)
                                )
                        }
                        if n.postMediaCount > 1 {
                            VStack {
                                Spacer()
                                HStack {
                                    Spacer()
                                    Text("+\(n.postMediaCount - 1)")
                                        .font(.system(size: 9, weight: .heavy))
                                        .foregroundColor(.white)
                                        .padding(.horizontal, 3.5)
                                        .padding(.vertical, 1)
                                        .background(RoundedRectangle(cornerRadius: 4).fill(Color.black.opacity(0.72)))
                                        .padding(2)
                                }
                            }
                        }
                    }
                    .frame(width: sz, height: sz)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.borderHairline, lineWidth: 0.5))
                }
                if !compact && !n.read {
                    Circle().fill(palette.brand).frame(width: 8, height: 8).padding(.top, 6)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, compact ? 10 : 12)
            .background(compact ? Color.clear : (n.read ? palette.bgCanvas : palette.brand.opacity(0.06)))
            .contentShape(Rectangle())
            .onTapGesture {
                if let idx = notifications.firstIndex(where: { $0.id == n.id }) {
                    notifications[idx].read = true
                }
                Task { _ = await KruzBackendClient.shared.markNotificationsRead(notificationId: n.id) }
                if layoutMode == .expanded {
                    selectedNotificationId = n.id
                } else {
                    onSelectNotification(n)
                }
            }
            if !compact {
                Rectangle().fill(palette.borderHairline).frame(height: 1)
            }
        }
        }
    }

    private func iconForType(_ type: String) -> String {
        switch type.lowercased() {
        case "like", "story_like", "comment_like": return "heart.fill"
        case "reply", "comment", "comment_reply": return "bubble.left.fill"
        case "repost", "quote": return "arrow.2.squarepath"
        case "follow", "contact_joined", "profile_visit": return "person.fill"
        case "mention": return "at"
        case "message", "message_reaction", "pinned_message", "group_join": return "bubble.left.and.bubble.right.fill"
        case "vibe", "call": return "video.fill"
        case "missed_call": return "phone.down.fill"
        case "game": return "gamecontroller.fill"
        case "space", "live": return "dot.radiowaves.left.and.right"
        case "suggested_post", "suggested": return "sparkles"
        case "community_post": return "person.3.fill"
        case "tip", "transfer", "subscribe", "market_trade", "withdrawal", "kz_reward": return "nairasign"
        case "verification", "affiliate", "account": return "checkmark.shield.fill"
        case "achievement": return "trophy.fill"
        case "draft_reminder": return "doc.text.fill"
        case "scheduled_published": return "calendar.badge.checkmark"
        default: return "bell.fill"
        }
    }

    private func badgeColorForType(_ type: String) -> Color {
        switch type.lowercased() {
        case "like", "story_like", "comment_like": return Color(hex: 0xF91880)
        case "tip", "transfer", "subscribe", "market_trade", "withdrawal", "kz_reward", "repost", "quote", "scheduled_published": return palette.emerald
        case "vibe", "call": return palette.downvote
        case "missed_call": return Color(hex: 0xEF4444)
        case "game": return palette.brand
        case "follow": return Color(hex: 0x1D9BF0)
        case "contact_joined": return Color(hex: 0x10B981)
        case "profile_visit": return Color(hex: 0x8B5CF6)
        case "suggested_post", "suggested", "achievement": return palette.amber
        case "draft_reminder": return palette.brand
        default: return palette.brand
        }
    }
}
