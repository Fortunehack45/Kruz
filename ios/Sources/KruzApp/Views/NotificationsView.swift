import SwiftUI

/// Full-Screen Notifications Page with "Wallet" filter covering all 8 transaction push types,
/// Mark all read, notification settings gear, and iPad 2-pane split support.
struct NotificationsView: View {
    let palette: KruzPalette
    @Binding var notifications: [NotificationItem]
    let onSelectNotification: (NotificationItem) -> Void
    let onOpenSettings: () -> Void
    let onBack: () -> Void

    @Environment(\.kruzLayoutMode) private var layoutMode
    @State private var selectedFilter = "All"
    @State private var selectedNotificationId: String? = nil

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
            if layoutMode.isTabletOrWide {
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

    private var listPane: some View {
        let unread = filtered.filter { !$0.read }
        let earlier = filtered.filter { $0.read }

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
                        if !unread.isEmpty {
                            Text("NEW")
                                .font(.system(size: 11.5, weight: .bold))
                                .foregroundColor(palette.inkMuted)
                                .padding(.horizontal, 16)
                                .padding(.top, 12)
                                .padding(.bottom, 6)
                            ForEach(unread) { n in rowView(n) }
                        }
                        if !earlier.isEmpty {
                            Text("EARLIER")
                                .font(.system(size: 11.5, weight: .bold))
                                .foregroundColor(palette.inkMuted)
                                .padding(.horizontal, 16)
                                .padding(.top, 14)
                                .padding(.bottom, 6)
                            ForEach(earlier) { n in rowView(n) }
                        }
                    }
                }
            }
        }
    }

    private func rowView(_ n: NotificationItem) -> some View {
        Button {
            if let idx = notifications.firstIndex(where: { $0.id == n.id }) {
                notifications[idx].read = true
            }
            Task { _ = await KruzBackendClient.shared.markNotificationsRead(notificationId: n.id) }
            if layoutMode.isTabletOrWide {
                selectedNotificationId = n.id
            } else {
                onSelectNotification(n)
            }
        } label: {
            VStack(spacing: 0) {
                HStack(alignment: .top, spacing: 12) {
                    ZStack(alignment: .bottomTrailing) {
                        KruzAvatar(
                            initials: n.actorInitials,
                            colorHex: n.accentHex,
                            avatarUrl: n.actorAvatarUrl,
                            size: 42,
                            isSquare: n.actorIsSquare
                        )
                        Image(systemName: iconForType(n.type))
                            .font(.system(size: 9, weight: .bold))
                            .foregroundColor(.white)
                            .frame(width: 18, height: 18)
                            .background(Circle().fill(badgeColorForType(n.type)))
                            .overlay(Circle().stroke(palette.bgCanvas, lineWidth: 2))
                            .offset(x: 2, y: 2)
                    }

                    VStack(alignment: .leading, spacing: 3) {
                        HStack(spacing: 4) {
                            Text(n.actorName.isEmpty ? n.title : "\(n.actorName) \(n.title)")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                                .lineLimit(2)
                            if n.actorVerified {
                                KruzVerifiedBadge(size: 12, isOrg: n.actorIsSquare, isGov: n.actorIsGov, palette: palette)
                            }
                        }
                        if !n.body.isEmpty {
                            Text(n.body)
                                .font(.system(size: 13))
                                .foregroundColor(palette.inkSecondary)
                                .lineLimit(2)
                        }
                        Text(n.timeAgo)
                            .font(.system(size: 11.5))
                            .foregroundColor(palette.inkMuted)
                    }
                    Spacer()
                    if !n.read {
                        Circle().fill(palette.brand).frame(width: 8, height: 8).padding(.top, 6)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
                .background(n.read ? palette.bgCanvas : palette.brand.opacity(0.06))
                Rectangle().fill(palette.borderHairline).frame(height: 1)
            }
        }
        .buttonStyle(.plain)
    }

    private func iconForType(_ type: String) -> String {
        switch type.lowercased() {
        case "like", "story_like", "comment_like": return "heart.fill"
        case "reply", "comment", "comment_reply": return "bubble.left.fill"
        case "repost", "quote": return "arrow.2.squarepath"
        case "follow", "profile_visit": return "person.fill"
        case "mention": return "at"
        case "message", "message_reaction", "pinned_message", "group_join": return "bubble.left.and.bubble.right.fill"
        case "vibe", "call": return "video.fill"
        case "space", "live": return "dot.radiowaves.left.and.right"
        case "tip", "transfer", "subscribe", "market_trade", "withdrawal", "kz_reward": return "nairasign"
        case "verification", "affiliate", "account": return "checkmark.shield.fill"
        default: return "bell.fill"
        }
    }

    private func badgeColorForType(_ type: String) -> Color {
        switch type.lowercased() {
        case "tip", "transfer", "subscribe", "market_trade", "withdrawal", "kz_reward", "repost", "quote": return palette.emerald
        case "vibe", "call": return palette.downvote
        case "follow": return Color(hex: 0x3B82F6)
        case "profile_visit": return Color(hex: 0x8B5CF6)
        default: return palette.brand
        }
    }
}
