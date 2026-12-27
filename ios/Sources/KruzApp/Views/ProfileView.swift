import SwiftUI

private struct ProfileScrollOffsetKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = nextValue()
    }
}

/// X-style Verification Info Sheet triggered by tapping a Verified seal.
struct VerifiedAccountSheet: View {
    let palette: KruzPalette
    let accountName: String
    let handle: String
    var tierLabel: String = "Kruz Premium Pro"
    var isOrg: Bool = false
    var isGov: Bool = false
    var isSelf: Bool = true
    var affiliatedOrg: String? = nil
    var affiliatedOrgAvatarUrl: String? = nil
    var verifiedSince: String = "March 2026"
    var onOpenPremium: () -> Void
    @Environment(\.dismiss) private var dismiss

    private var sealColor: Color {
        if isOrg { return Color(hex: 0xFF4F04) }
        if isGov { return Color(hex: 0x9E8278) }
        return palette.brand
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack(spacing: 12) {
                Image(systemName: "checkmark.seal.fill")
                    .font(.system(size: 28))
                    .foregroundColor(sealColor)
                VStack(alignment: .leading, spacing: 2) {
                    Text(isGov ? "Official campus & SUG" : isOrg ? "Verified organization" : "Verified account")
                        .font(.system(size: 19, weight: .heavy))
                        .foregroundColor(palette.inkPrimary)
                    Text("\(accountName) · @\(handle)")
                        .font(.system(size: 13))
                        .foregroundColor(palette.inkMuted)
                }
            }

            Divider().overlay(palette.borderHairline)

            VStack(alignment: .leading, spacing: 15) {
                infoRow(
                    icon: "checkmark.seal.fill",
                    tint: sealColor,
                    title: isGov
                        ? "This account is verified as an official Nigerian university, faculty, or SUG organization on Kruz."
                        : isOrg
                            ? "This account is verified as an official organization on Kruz (\(tierLabel))."
                            : "This account is verified because it's subscribed to \(tierLabel).",
                    subtitle: isGov
                        ? "Verified campus authority accounts are free for recognized unions and institutions."
                        : "Verified accounts receive priority visibility and creator tools across Kruz."
                )
                infoRow(
                    icon: "calendar",
                    tint: palette.inkSecondary,
                    title: "Verified since \(verifiedSince)",
                    subtitle: "Identity confirmed · Active campus verification"
                )
                if let org = affiliatedOrg, !org.isEmpty {
                    HStack(alignment: .top, spacing: 14) {
                        KruzAffiliateBadge(orgName: org, avatarUrl: affiliatedOrgAvatarUrl, size: 22, palette: palette)
                            .padding(.top, 1)
                        VStack(alignment: .leading, spacing: 3) {
                            Text("Affiliated with \(org)")
                                .font(.system(size: 14.5, weight: .medium))
                                .foregroundColor(palette.inkPrimary)
                            Text("Official campus community badge")
                                .font(.system(size: 12.5))
                                .foregroundColor(palette.inkMuted)
                        }
                    }
                }
            }

            VStack(spacing: 10) {
                Button {
                    dismiss()
                    onOpenPremium()
                } label: {
                    Text(isSelf ? "Manage Kruz Premium" : "Subscribe to get verified")
                        .font(.system(size: 14.5, weight: .bold))
                        .foregroundColor(palette.btnSolidInk)
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .background(Capsule().fill(palette.btnSolidBg))
                }
                .buttonStyle(.plain)

                Button { dismiss() } label: {
                    Text("Got it")
                        .font(.system(size: 14.5, weight: .semibold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(maxWidth: .infinity)
                        .frame(height: 44)
                        .background(Capsule().fill(palette.bgCard))
                }
                .buttonStyle(.plain)
            }
            .padding(.top, 2)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.sheetBg)
        .presentationDetents([.medium])
        .presentationDragIndicator(.visible)
    }

    private func infoRow(icon: String, tint: Color, title: String, subtitle: String) -> some View {
        HStack(alignment: .top, spacing: 14) {
            Image(systemName: icon)
                .font(.system(size: 18))
                .foregroundColor(tint)
                .frame(width: 22)
                .padding(.top, 2)
            VStack(alignment: .leading, spacing: 3) {
                Text(title)
                    .font(.system(size: 14.5, weight: .medium))
                    .foregroundColor(palette.inkPrimary)
                Text(subtitle)
                    .font(.system(size: 12.5))
                    .foregroundColor(palette.inkMuted)
            }
        }
    }
}

/// Kruz v18.1 ProfileView — X-style collapsing scroll, borderless soft top fade,
/// sticky Kruz rounded pill tabs, clickable Verified seal & bottom-nav-only auto-hide callback.
struct ProfileView: View {
    let palette: KruzPalette
    let campus: String
    var userName: String = ""
    var userHandle: String = ""
    var isSelf: Bool = true
    var verified: Bool = false
    var affiliatedOrg: String? = nil
    var affiliatedOrgAvatarUrl: String? = nil
    let posts: [PulsePostItem]
    var onBack: (() -> Void)? = nil
    var onOpenPremium: () -> Void = {}
    var onNavScroll: ((Bool) -> Void)? = nil
    var onToast: ((String) -> Void)? = nil

    @State private var selectedTab = 0
    @State private var scrollY: CGFloat = 0
    @State private var lastScrollY: CGFloat = 0
    @State private var showVerifiedSheet = false
    @State private var showAboutAccount = false
    @State private var showNotifSheet = false
    @State private var postNotifMode: String = "off"
    @State private var isFollowing = false
    @State private var connectionsTab: String? = nil
    @State private var followedHandles: Set<String> = []
    @Environment(\.dismiss) private var dismiss

    private let tabs = ["Posts", "Replies", "KZ", "Saved"]

    private var collapseProgress: CGFloat {
        min(1, max(0, scrollY / 100))
    }

    private var headerAlpha: CGFloat {
        min(1, max(0, (collapseProgress - 0.15) / 0.7))
    }

    private var titleAlpha: CGFloat {
        min(1, max(0, (collapseProgress - 0.45) / 0.45))
    }

    private var avatarScale: CGFloat {
        1 - 0.42 * collapseProgress
    }

    private var avatarAlpha: CGFloat {
        max(0, 1 - max(0, collapseProgress - 0.72) / 0.28)
    }

    var body: some View {
        ZStack(alignment: .top) {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0, pinnedViews: [.sectionHeaders]) {
                    // Scroll tracker
                    GeometryReader { geo in
                        Color.clear
                            .preference(
                                key: ProfileScrollOffsetKey.self,
                                value: max(0, -geo.frame(in: .named("profileScroll")).minY)
                            )
                    }
                    .frame(height: 0)

                    // Parallax Cover Banner
                    Color(red: 0.08, green: 0.08, blue: 0.10)
                        .frame(height: 156)
                        .offset(y: scrollY * 0.42)
                        .overlay(Color.black.opacity(0.14 + collapseProgress * 0.46))
                        .clipped()

                    // Decoupled circular avatar + borderless action button (clean 12pt gap below banner)
                    ZStack(alignment: .top) {
                        HStack {
                            KruzAvatar(initials: "K", colorHex: 0x2E323B, imageName: nil, size: 80)
                                .padding(4)
                                .background(Circle().fill(palette.bgCanvas))
                                .scaleEffect(avatarScale, anchor: .bottomLeading)
                                .opacity(avatarAlpha)
                                .offset(y: -40)
                            Spacer()
                        }

                        HStack(spacing: 8) {
                            Spacer()
                            if isSelf {
                                Button("Edit profile") {
                                    onToast?("Edit profile")
                                }
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                                .padding(.horizontal, 16)
                                .padding(.vertical, 8)
                                .background(Capsule().fill(palette.bgCard))
                                .padding(.top, 12)
                            } else {
                                Button {
                                    showNotifSheet = true
                                } label: {
                                    Image(systemName: postNotifMode == "off" ? "bell.slash" : "bell.fill")
                                        .font(.system(size: 14, weight: .semibold))
                                        .foregroundColor(postNotifMode == "off" ? palette.inkPrimary : palette.brand)
                                        .frame(width: 34, height: 34)
                                        .background(Circle().fill(postNotifMode == "off" ? palette.bgCard : palette.brand.opacity(0.14)))
                                }
                                .buttonStyle(.plain)
                                .padding(.top, 12)
                                Button(isFollowing ? "Following" : "Follow") {
                                    let prev = isFollowing
                                    isFollowing.toggle()
                                    Task {
                                        if let res = await KruzBackendClient.shared.toggleFollow(handle: userHandle),
                                           let nowFol = res["following"] as? Bool {
                                            await MainActor.run { isFollowing = nowFol }
                                        } else {
                                            await MainActor.run { isFollowing = prev }
                                        }
                                    }
                                }
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(isFollowing ? palette.inkPrimary : palette.btnSolidInk)
                                .padding(.horizontal, 16)
                                .padding(.vertical, 8)
                                .background(Capsule().fill(isFollowing ? palette.bgCard : palette.btnSolidBg))
                                .padding(.top, 12)
                            }
                        }
                    }
                    .frame(height: 56)
                    .padding(.horizontal, 16)

                    // Identity & bio
                    VStack(alignment: .leading, spacing: 8) {
                        VStack(alignment: .leading, spacing: 3) {
                            HStack(spacing: 5) {
                                Text(userName.isEmpty ? "Kruz User" : userName)
                                    .font(.system(size: 21, weight: .heavy))
                                    .foregroundColor(palette.inkPrimary)
                                if verified {
                                    Button { showVerifiedSheet = true } label: {
                                        Image(systemName: "checkmark.seal.fill")
                                            .font(.system(size: 16))
                                            .foregroundColor(palette.brand)
                                    }
                                    .buttonStyle(.plain)
                                    .accessibilityLabel("About this verified account")
                                }
                                if let org = affiliatedOrg, !org.isEmpty {
                                    Button { showVerifiedSheet = true } label: {
                                        KruzAffiliateBadge(orgName: org, avatarUrl: affiliatedOrgAvatarUrl, size: 16, palette: palette)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            Text(userHandle.isEmpty ? campus : "@\(userHandle)")
                                .font(.system(size: 13.5))
                                .foregroundColor(palette.inkMuted)
                        }

                        if !campus.isEmpty {
                            Text(campus)
                                .font(.system(size: 14.5))
                                .foregroundColor(palette.inkSecondary)
                        }

                        HStack(spacing: 12) {
                            Label("Lagos, Nigeria", systemImage: "mappin.and.ellipse")
                            Label("Computer Science · 400L", systemImage: "graduationcap")
                        }
                        .font(.system(size: 12.5))
                        .foregroundColor(palette.inkMuted)

                        HStack(spacing: 12) {
                            Button { showAboutAccount = true } label: {
                                Label("Joined 2026", systemImage: "calendar")
                                    .foregroundColor(palette.inkMuted)
                            }
                            .buttonStyle(.plain)
                        }
                        .font(.system(size: 12.5))

                        HStack(spacing: 16) {
                            Button { connectionsTab = "Following" } label: { statLabel(value: "0", label: "Following") }
                                .buttonStyle(.plain)
                            Button { connectionsTab = "Followers" } label: { statLabel(value: "0", label: "Followers") }
                                .buttonStyle(.plain)
                            Button { connectionsTab = "Karma" } label: { statLabel(value: "0", label: "Karma") }
                                .buttonStyle(.plain)
                        }
                        .padding(.top, 2)
                    }
                    .padding(.horizontal, 16)
                    .padding(.bottom, 12)

                    // Sticky Kruz rounded pill tabs + soft borderless 26pt vertical top fade
                    Section {
                        if selectedTab == 2 {
                            VStack(spacing: 12) {
                                HStack(spacing: 0) {
                                    kzMetric("Balance", "0.0 KZ", palette.inkPrimary)
                                    Divider().frame(height: 32).overlay(palette.borderHairline)
                                    kzMetric("Invested", "0.0 KZ", palette.inkPrimary)
                                    Divider().frame(height: 32).overlay(palette.borderHairline)
                                    kzMetric("Profit / Loss", "0.0 KZ", palette.inkSecondary)
                                }
                                .padding(.vertical, 14)
                                .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))

                                Text("No backed posts yet.")
                                    .font(.system(size: 13.5))
                                    .foregroundColor(palette.inkMuted)
                                    .padding(.vertical, 24)
                            }
                            .padding(.horizontal, 14)
                        } else {
                            ForEach(posts) { post in
                                VStack(alignment: .leading, spacing: 8) {
                                    HStack(spacing: 10) {
                                        KruzAvatar(initials: post.initials, colorHex: post.accentHex, imageName: post.avatarImage, size: 36)
                                        VStack(alignment: .leading, spacing: 1) {
                                            Text(post.authorName)
                                                .font(.system(size: 14, weight: .bold))
                                                .foregroundColor(palette.inkPrimary)
                                            Text("@\(post.handle) · \(post.timeAgo)")
                                                .font(.system(size: 12))
                                                .foregroundColor(palette.inkMuted)
                                        }
                                        Spacer()
                                    }
                                    Text(post.body)
                                        .font(.system(size: 14.5))
                                        .foregroundColor(palette.inkPrimary)
                                }
                                .padding(16)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))
                                .padding(.horizontal, 14)
                                .padding(.bottom, 12)
                            }
                        }
                        Spacer().frame(height: 84)
                    } header: {
                        VStack(spacing: 0) {
                            HStack(spacing: 8) {
                                ForEach(tabs.indices, id: \.self) { i in
                                    let active = selectedTab == i
                                    Button { selectedTab = i } label: {
                                        Text(tabs[i])
                                            .font(.system(size: 13, weight: active ? .bold : .semibold))
                                            .foregroundColor(active ? palette.btnSolidInk : palette.inkSecondary)
                                            .frame(maxWidth: .infinity)
                                            .frame(height: 34)
                                            .background(Capsule().fill(active ? palette.btnSolidBg : palette.bgCard))
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .background(palette.bgCanvas)

                            if scrollY > 240 {
                                LinearGradient(
                                    stops: [
                                        .init(color: palette.bgCanvas.opacity(0.94), location: 0.00),
                                        .init(color: palette.bgCanvas.opacity(0.69), location: 0.18),
                                        .init(color: palette.bgCanvas.opacity(0.50), location: 0.34),
                                        .init(color: palette.bgCanvas.opacity(0.35), location: 0.48),
                                        .init(color: palette.bgCanvas.opacity(0.23), location: 0.60),
                                        .init(color: palette.bgCanvas.opacity(0.14), location: 0.71),
                                        .init(color: palette.bgCanvas.opacity(0.075), location: 0.80),
                                        .init(color: palette.bgCanvas.opacity(0.036), location: 0.88),
                                        .init(color: palette.bgCanvas.opacity(0.012), location: 0.95),
                                        .init(color: .clear, location: 1.00),
                                    ],
                                    startPoint: .top,
                                    endPoint: .bottom
                                )
                                .frame(height: 22)
                                .allowsHitTesting(false)
                            }
                        }
                        .padding(.top, scrollY > 90 ? 56 : 0)
                    }
                }
            }
            .coordinateSpace(name: "profileScroll")
            .onPreferenceChange(ProfileScrollOffsetKey.self) { next in
                let delta = next - lastScrollY
                scrollY = next
                if let onNavScroll {
                    if next <= 28 {
                        onNavScroll(false)
                    } else if delta > 14 && next > 56 {
                        onNavScroll(true)
                    } else if delta < -10 {
                        onNavScroll(false)
                    }
                }
                lastScrollY = next
            }
            .background(palette.bgCanvas)

            // Sticky collapsing 56pt top header (borderless)
            HStack(spacing: 12) {
                Button {
                    if let onBack { onBack() } else { dismiss() }
                } label: {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(headerAlpha > 0.55 ? palette.inkPrimary : .white)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(headerAlpha > 0.55 ? palette.bgCard : Color.black.opacity(0.54)))
                }
                .accessibilityLabel("Back")

                VStack(alignment: .leading, spacing: 1) {
                    HStack(spacing: 4) {
                        Text(userName.isEmpty ? "Kruz User" : userName)
                            .font(.system(size: 16, weight: .heavy))
                            .foregroundColor(palette.inkPrimary)
                        Button { showVerifiedSheet = true } label: {
                            Image(systemName: "checkmark.seal.fill")
                                .font(.system(size: 13))
                                .foregroundColor(palette.brand)
                        }
                        .buttonStyle(.plain)
                        .disabled(titleAlpha < 0.5)
                    }
                    Text("\(posts.count) posts")
                        .font(.system(size: 11.5))
                        .foregroundColor(palette.inkMuted)
                }
                .opacity(titleAlpha)
                .offset(y: (1 - titleAlpha) * 14)

                Spacer()

                Button { onToast?("Profile link copied") } label: {
                    Image(systemName: "square.and.arrow.up")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(headerAlpha > 0.55 ? palette.inkPrimary : .white)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(headerAlpha > 0.55 ? palette.bgCard : Color.black.opacity(0.54)))
                }
                .accessibilityLabel("Share profile")
            }
            .padding(.horizontal, 12)
            .frame(height: 56)
            .background(palette.bgCanvas.opacity(headerAlpha))
        }
        .background(palette.bgCanvas)
        .sheet(isPresented: $showVerifiedSheet) {
            VerifiedAccountSheet(
                palette: palette,
                accountName: userName.isEmpty ? "Kruz User" : userName,
                handle: userHandle,
                tierLabel: "Kruz Premium Pro",
                isOrg: false,
                isSelf: isSelf,
                affiliatedOrg: affiliatedOrg,
                affiliatedOrgAvatarUrl: affiliatedOrgAvatarUrl,
                onOpenPremium: onOpenPremium
            )
        }
        .sheet(isPresented: $showNotifSheet) {
            VStack(alignment: .leading, spacing: 14) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Don't miss a thing")
                        .font(.system(size: 20, weight: .heavy))
                        .foregroundColor(palette.inkPrimary)
                    Text("Get notified when @\(userHandle) posts.")
                        .font(.system(size: 13.5))
                        .foregroundColor(palette.inkMuted)
                }
                Divider().overlay(palette.borderHairline)
                ForEach([
                    ("all_posts", "All Posts", "Receive notifications for all new posts"),
                    ("all_posts_and_replies", "All Posts & Replies", "Receive notifications for posts and replies"),
                    ("live_only", "Only live video", "Receive notifications only when going live"),
                    ("off", "Off", "Turn off post notifications"),
                ], id: \.0) { mode, label, desc in
                    let selected = postNotifMode == mode
                    Button {
                        let prev = postNotifMode
                        postNotifMode = mode
                        showNotifSheet = false
                        Task {
                            let ok = await KruzBackendClient.shared.setPostNotificationMode(handle: userHandle, mode: mode)
                            if !ok {
                                await MainActor.run { postNotifMode = prev }
                            }
                        }
                    } label: {
                        HStack(spacing: 12) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(label).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                                Text(desc).font(.system(size: 12.5)).foregroundColor(palette.inkMuted)
                            }
                            Spacer()
                            ZStack {
                                Circle()
                                    .fill(selected ? palette.brand : Color.clear)
                                    .frame(width: 22, height: 22)
                                    .overlay(Circle().stroke(selected ? palette.brand : palette.borderStrong, lineWidth: 2))
                                if selected {
                                    Image(systemName: "checkmark").font(.system(size: 11, weight: .bold)).foregroundColor(.white)
                                }
                            }
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 10)
                        .background(RoundedRectangle(cornerRadius: 14).fill(selected ? palette.bgCard : Color.clear))
                    }
                    .buttonStyle(.plain)
                }
                Spacer()
            }
            .padding(20)
            .background(palette.sheetBg.ignoresSafeArea())
            .presentationDetents([.medium])
            .presentationDragIndicator(.visible)
        }
        .fullScreenCover(isPresented: $showAboutAccount) {
            AboutAccountView(
                palette: palette,
                campus: campus,
                onOpenPremium: {
                    showAboutAccount = false
                    onOpenPremium()
                }
            )
        }
        .fullScreenCover(isPresented: Binding(
            get: { connectionsTab != nil },
            set: { if !$0 { connectionsTab = nil } }
        )) {
            ConnectionsView(
                palette: palette,
                campus: campus,
                initialTab: connectionsTab ?? "Followers",
                followedHandles: $followedHandles,
                onToast: onToast
            )
        }
    }

    private func statLabel(value: String, label: String) -> some View {
        HStack(spacing: 4) {
            Text(value).font(.system(size: 13.5, weight: .bold)).foregroundColor(palette.inkPrimary)
            Text(label).font(.system(size: 13.5)).foregroundColor(palette.inkMuted)
        }
    }

    private func kzMetric(_ label: String, _ value: String, _ color: Color) -> some View {
        VStack(spacing: 3) {
            Text(label).font(.system(size: 11.5, weight: .medium)).foregroundColor(palette.inkMuted)
            Text(value).font(.system(size: 14, weight: .heavy)).foregroundColor(color)
        }
        .frame(maxWidth: .infinity)
    }

    private func kzBackedCard(code: String, author: String, handle: String, snippet: String, shares: String, value: String, pnl: String) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("\(author) · @\(handle)").font(.system(size: 13, weight: .bold)).foregroundColor(palette.inkPrimary)
                Spacer()
                Text(code)
                    .font(.system(size: 11, weight: .heavy))
                    .foregroundColor(palette.brand)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(Capsule().fill(palette.bgCard))
            }
            Text(snippet).font(.system(size: 13.5)).foregroundColor(palette.inkSecondary).lineLimit(2)
            HStack {
                Text(shares).font(.system(size: 12)).foregroundColor(palette.inkMuted)
                Spacer()
                Text(value).font(.system(size: 13.5, weight: .heavy)).foregroundColor(palette.inkPrimary)
                Text(pnl)
                    .font(.system(size: 11.5, weight: .bold))
                    .foregroundColor(palette.emerald)
                    .padding(.horizontal, 7)
                    .padding(.vertical, 2)
                    .background(Capsule().fill(palette.emerald.opacity(0.14)))
            }
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))
    }
}

/// Full-Screen X-style "About this account" transparency page (Kruz style, iOS).
struct AboutAccountView: View {
    let palette: KruzPalette
    let campus: String
    var onOpenPremium: () -> Void = {}
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                Button { dismiss() } label: {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(palette.bgCard))
                }
                Text("About this account")
                    .font(.system(size: 17, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                Spacer()
            }
            .padding(.horizontal, 14)
            .frame(height: 54)

            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    HStack(spacing: 12) {
                        KruzAvatar(initials: "K", colorHex: 0x2E323B, imageName: nil, size: 52)
                        VStack(alignment: .leading, spacing: 2) {
                            HStack(spacing: 4) {
                                Text("Kruz User")
                                    .font(.system(size: 16.5, weight: .heavy))
                                    .foregroundColor(palette.inkPrimary)
                                Image(systemName: "checkmark.seal.fill")
                                    .font(.system(size: 14))
                                    .foregroundColor(palette.brand)
                            }
                            Text(campus)
                                .font(.system(size: 13.5))
                                .foregroundColor(palette.inkMuted)
                        }
                        Spacer()
                    }
                    .padding(16)
                    .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))

                    VStack(spacing: 0) {
                        aboutRow(icon: "calendar", label: "Date joined", value: "March 2026")
                        Divider().overlay(palette.borderHairline)
                        aboutRow(icon: "mappin.and.ellipse", label: "Account based in", value: "Lagos, Nigeria")
                        Divider().overlay(palette.borderHairline)
                        aboutRow(icon: "iphone", label: "Connected via", value: "Kruz for iOS")
                        Divider().overlay(palette.borderHairline)
                        aboutRow(icon: "clock", label: "Username changes", value: "0 changes · Never renamed")
                        Divider().overlay(palette.borderHairline)
                        aboutRow(icon: "graduationcap", label: "Campus verification", value: "\(campus) · Computer Science · 400L")
                        Divider().overlay(palette.borderHairline)
                        Button { onOpenPremium() } label: {
                            HStack(spacing: 14) {
                                Image(systemName: "checkmark.shield.fill")
                                    .font(.system(size: 17))
                                    .foregroundColor(palette.brand)
                                    .frame(width: 36, height: 36)
                                    .background(Circle().fill(palette.bgCard))
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("Subscription & Verification")
                                        .font(.system(size: 12))
                                        .foregroundColor(palette.inkMuted)
                                    Text("Kruz Premium Pro")
                                        .font(.system(size: 14.5, weight: .bold))
                                        .foregroundColor(palette.inkPrimary)
                                }
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.system(size: 13, weight: .bold))
                                    .foregroundColor(palette.inkMuted)
                            }
                            .padding(.vertical, 14)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.horizontal, 16)
                    .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))

                    Text("To help keep Kruz transparent, account details such as join date, region, and app platform are shown based on recent verified campus activity and account settings.")
                        .font(.system(size: 12.5))
                        .foregroundColor(palette.inkMuted)
                        .padding(.horizontal, 4)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
            }
        }
        .background(palette.bgCanvas)
    }

    private func aboutRow(icon: String, label: String, value: String) -> some View {
        HStack(spacing: 14) {
            Image(systemName: icon)
                .font(.system(size: 16))
                .foregroundColor(palette.inkSecondary)
                .frame(width: 36, height: 36)
                .background(Circle().fill(palette.bgCard))
            VStack(alignment: .leading, spacing: 2) {
                Text(label).font(.system(size: 12)).foregroundColor(palette.inkMuted)
                Text(value).font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
            }
            Spacer()
        }
        .padding(.vertical, 14)
    }
}

/// Full-Screen X-style Connections Page (Followers / Following / Verified / Karma, iOS).
struct ConnectionsView: View {
    let palette: KruzPalette
    let campus: String
    @State var activeTab: String
    @Binding var followedHandles: Set<String>
    var onToast: ((String) -> Void)? = nil
    @Environment(\.dismiss) private var dismiss

    init(palette: KruzPalette, campus: String, initialTab: String, followedHandles: Binding<Set<String>>, onToast: ((String) -> Void)? = nil) {
        self.palette = palette
        self.campus = campus
        self._activeTab = State(initialValue: initialTab)
        self._followedHandles = followedHandles
        self.onToast = onToast
    }

    private let tabs = ["Followers", "Following", "Verified", "Karma"]
    private let directory: [(name: String, handle: String, initials: String, color: UInt32, img: String?, bio: String, verified: Bool, isOrg: Bool)] = []

    var body: some View {
        let people = activeTab == "Following"
            ? directory.filter { followedHandles.contains($0.handle) }
            : activeTab == "Verified"
                ? directory.filter { $0.verified }
                : directory

        VStack(spacing: 0) {
            HStack(spacing: 12) {
                Button { dismiss() } label: {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(palette.bgCard))
                }
                VStack(alignment: .leading, spacing: 1) {
                    Text("Connections").font(.system(size: 16, weight: .heavy)).foregroundColor(palette.inkPrimary)
                    Text(campus).font(.system(size: 12)).foregroundColor(palette.inkMuted)
                }
                Spacer()
            }
            .padding(.horizontal, 14)
            .frame(height: 54)

            HStack(spacing: 8) {
                ForEach(tabs, id: \.self) { label in
                    let active = activeTab == label
                    Button { activeTab = label } label: {
                        Text(label)
                            .font(.system(size: 12.5, weight: active ? .bold : .semibold))
                            .foregroundColor(active ? palette.btnSolidInk : palette.inkSecondary)
                            .frame(maxWidth: .infinity)
                            .frame(height: 34)
                            .background(Capsule().fill(active ? palette.btnSolidBg : palette.bgCard))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 6)

            ScrollView {
                VStack(spacing: 10) {
                    if activeTab == "Karma" {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("Total Karma").font(.system(size: 13)).foregroundColor(palette.inkMuted)
                            Text("1,920").font(.system(size: 32, weight: .heavy)).foregroundColor(palette.inkPrimary)
                            Text("Top 6% of contributors at \(campus)").font(.system(size: 13, weight: .semibold)).foregroundColor(palette.brand)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(18)
                        .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))
                    } else {
                        ForEach(people, id: \.handle) { person in
                            let isFol = followedHandles.contains(person.handle)
                            HStack(alignment: .top, spacing: 12) {
                                KruzAvatar(initials: person.initials, colorHex: person.color, imageName: person.img, size: 44, isSquare: person.isOrg)
                                VStack(alignment: .leading, spacing: 3) {
                                    HStack(spacing: 4) {
                                        Text(person.name).font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                        if person.verified {
                                            Image(systemName: "checkmark.seal.fill")
                                                .font(.system(size: 12.5))
                                                .foregroundColor(palette.brand)
                                        }
                                    }
                                    Text("@\(person.handle)").font(.system(size: 12.5)).foregroundColor(palette.inkMuted)
                                    Text(person.bio).font(.system(size: 13)).foregroundColor(palette.inkSecondary).lineLimit(2)
                                }
                                Spacer()
                                Button {
                                    if isFol { followedHandles.remove(person.handle) } else { followedHandles.insert(person.handle) }
                                    onToast?(isFol ? "Unfollowed @\(person.handle)" : "Following @\(person.handle)")
                                } label: {
                                    Text(isFol ? "Following" : "Follow")
                                        .font(.system(size: 12.5, weight: .bold))
                                        .foregroundColor(isFol ? palette.inkPrimary : palette.btnSolidInk)
                                        .padding(.horizontal, 14)
                                        .padding(.vertical, 7)
                                        .background(Capsule().fill(isFol ? palette.bgCard : palette.btnSolidBg))
                                }
                                .buttonStyle(.plain)
                            }
                            .padding(14)
                            .background(RoundedRectangle(cornerRadius: 18).fill(palette.bgSubtle))
                        }
                    }
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
            }
        }
        .background(palette.bgCanvas)
    }
}
