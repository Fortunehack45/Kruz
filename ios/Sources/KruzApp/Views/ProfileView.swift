import SwiftUI
import PhotosUI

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
                    title: "Verified since \(verifiedSince.isEmpty ? "2026" : verifiedSince)",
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
        .presentationDetents([.medium, .large])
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
                Text(title).font(.system(size: 14.5, weight: .medium)).foregroundColor(palette.inkPrimary)
                Text(subtitle).font(.system(size: 12.5)).foregroundColor(palette.inkMuted)
            }
        }
    }
}

/// Kruz v18.1 ProfileView — X-style collapsing scroll, Tip/Subscribe/DM actions,
/// Post Market positions tab, Media grid, Edit Profile sheet, and iPad adaptive layout.
struct ProfileView: View {
    let palette: KruzPalette
    let campus: String
    var userProfile: KruzUserProfile = KruzUserProfile()
    var targetHandle: String? = nil // nil means self profile
    var isSelf: Bool = true
    let posts: [PulsePostItem]
    var reels: [ReelCardItem] = []
    var allReels: [ReelCardItem] = []
    var repostedReelNotes: [String: String] = [:]
    var marketAssets: [PostMarketAssetItem] = []
    var onBack: (() -> Void)? = nil
    var onOpenPremium: () -> Void = {}
    var onOpenAchievements: ((String, String?) -> Void)? = nil
    var onOpenBookmarks: () -> Void = {}
    var onOpenCommentTarget: ((_ postId: String, _ commentId: String, _ postKind: String, _ communitySlug: String?) -> Void)? = nil
    var onOpenReel: ((String) -> Void)? = nil
    var onOpenPostAnalytics: ((String) -> Void)? = nil
    var onOpenMarketAsset: (PostMarketAssetItem) -> Void = { _ in }
    var onOpenDmWithUser: (_ userId: String) -> Void = { _ in }
    var onProfileUpdated: () -> Void = {}
    var onNavScroll: ((Bool) -> Void)? = nil
    var ownerModeration: KruzAccountModerationModel? = nil
    var onOpenAppeal: (() -> Void)? = nil
    var onToast: ((String) -> Void)? = nil

    @Environment(\.kruzLayoutMode) private var layoutMode
    @State private var remoteProfile: KruzUserProfile? = nil
    @State private var achievementsSummary: KruzProfileAchievementsSummary? = nil
    @State private var profileRepostedComments: [RepostedCommentItem] = []
    @State private var profileRepostedReels: [[String: Any]] = []
    @State private var profileReplies: [ProfileReplyThreadItem] = []
    @State private var repliesLoading = false
    @State private var showRulesSheet = false
    @State private var revealedRestricted = false
    @State private var selectedTab = 0
    @State private var scrollY: CGFloat = 0
    @State private var lastScrollY: CGFloat = 0
    @State private var showVerifiedSheet = false
    @State private var showAboutAccount = false
    @State private var showNotifSheet = false
    @State private var showEditProfile = false
    @State private var showTipSheet = false
    @State private var showShareSheet = false
    @State private var creatorMon: CreatorPublicMonetization? = nil
    @State private var subscribeBusy = false
    @State private var subPin = ""
    @State private var showSubscribeAlert = false
    @State private var postNotifMode: String = "off"
    @State private var dmAccess: String = "direct"
    @State private var dmReasonCode: String = ""
    @State private var isFollowing = false
    @State private var connectionsTab: String? = nil
    @State private var followedHandles: Set<String> = []
    @State private var liveOrgAffiliates: [KruzOrgAffiliateItem] = []
    @Environment(\.dismiss) private var dismiss

    private var tabs: [String] {
        var list = ["Posts", "Replies", "Reels", "Reposts", "Media", "KZ", "Saved"]
        if activeProfile.tier.isOrg && !liveOrgAffiliates.isEmpty {
            list.insert("Affiliates", at: 1)
        }
        return list
    }

    private var activeProfile: KruzUserProfile {
        remoteProfile ?? userProfile
    }

    private var collapseProgress: CGFloat { min(1, max(0, scrollY / 100)) }
    private var headerAlpha: CGFloat { min(1, max(0, (collapseProgress - 0.15) / 0.7)) }
    private var titleAlpha: CGFloat { min(1, max(0, (collapseProgress - 0.45) / 0.45)) }
    private var avatarScale: CGFloat { 1 - 0.42 * collapseProgress }
    private var avatarAlpha: CGFloat { max(0, 1 - max(0, collapseProgress - 0.72) / 0.28) }

    private var mediaPosts: [PulsePostItem] {
        posts.filter { !$0.effectiveMedia.isEmpty }
    }

    private var heldAssets: [PostMarketAssetItem] {
        marketAssets.filter { $0.ownedShares > 0 }
    }

    var body: some View {
        let prof = activeProfile
        if !isSelf && prof.isSuspended {
            let isOrgShape = prof.tier.isOrg && prof.isSquareAvatar
            let outerRadius: CGFloat = isOrgShape ? (80 * 0.24 + 4) : 44
            let innerRadius: CGFloat = isOrgShape ? (80 * 0.24) : 40
            VStack(spacing: 0) {
                ZStack(alignment: .topLeading) {
                    Rectangle().fill(palette.bgSubtle).frame(height: 152)
                    if let banner = prof.bannerUrl, let url = URL(string: banner), !banner.isEmpty {
                        AsyncImage(url: url) { phase in
                            if case .success(let img) = phase {
                                img.resizable().scaledToFill()
                            } else {
                                Color.clear
                            }
                        }
                        .frame(height: 152)
                        .clipped()
                        Color.black.opacity(0.22).frame(height: 152)
                    }
                    Button { if let onBack { onBack() } else { dismiss() } } label: {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(.white)
                            .frame(width: 34, height: 34)
                            .background(Circle().fill(Color.black.opacity(0.46)))
                    }
                    .buttonStyle(.plain)
                    .padding(.leading, 16)
                    .padding(.top, 10)
                }
                .frame(height: 152)
                .clipped()

                HStack {
                    ZStack {
                        RoundedRectangle(cornerRadius: outerRadius, style: .continuous)
                            .fill(palette.bgCanvas)
                            .frame(width: 88, height: 88)
                        RoundedRectangle(cornerRadius: innerRadius, style: .continuous)
                            .fill(palette.bgCard)
                            .frame(width: 80, height: 80)
                            .overlay(
                                Image(systemName: "person.fill")
                                    .font(.system(size: 32, weight: .semibold))
                                    .foregroundColor(palette.inkMuted)
                            )
                    }
                    .offset(y: -40)
                    Spacer()
                }
                .padding(.horizontal, 16)
                .frame(height: 52, alignment: .top)

                VStack(alignment: .leading, spacing: 2) {
                    if !prof.displayName.isEmpty && prof.displayName != "@\(prof.handle)" {
                        Text(prof.displayName)
                            .font(.system(size: 20, weight: .heavy))
                            .foregroundColor(palette.inkPrimary)
                    }
                    Text("@\(prof.handle)")
                        .font(.system(size: 13.5))
                        .foregroundColor(palette.inkMuted)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 16)
                .padding(.top, 4)

                VStack(spacing: 10) {
                    Text("Account suspended")
                        .font(.system(size: 22, weight: .heavy))
                        .foregroundColor(palette.inkPrimary)
                    Text("Kruz suspends accounts that violate the Kruz Rules.")
                        .font(.system(size: 14))
                        .foregroundColor(palette.inkMuted)
                        .multilineTextAlignment(.center)
                    Button("Learn more") { showRulesSheet = true }
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 9)
                        .background(Capsule().fill(palette.bgSubtle))
                        .overlay(Capsule().stroke(palette.borderStrong, lineWidth: 1))
                        .buttonStyle(.plain)
                        .padding(.top, 6)
                }
                .padding(32)
                Spacer()
            }
            .background(palette.bgCanvas)
            .sheet(isPresented: $showRulesSheet) { KruzRulesSheetView(palette: palette) }
        } else if !isSelf && prof.isRestricted && !revealedRestricted {
            let isOrgShape = prof.tier.isOrg && prof.isSquareAvatar
            let outerRadius: CGFloat = isOrgShape ? (80 * 0.24 + 4) : 44
            let innerRadius: CGFloat = isOrgShape ? (80 * 0.24) : 40
            VStack(spacing: 0) {
                ZStack(alignment: .topLeading) {
                    Rectangle().fill(palette.bgSubtle).frame(height: 152)
                    if let banner = prof.bannerUrl, let url = URL(string: banner), !banner.isEmpty {
                        AsyncImage(url: url) { phase in
                            if case .success(let img) = phase {
                                img.resizable().scaledToFill()
                            } else {
                                Color.clear
                            }
                        }
                        .frame(height: 152)
                        .clipped()
                        Color.black.opacity(0.22).frame(height: 152)
                    }
                    Button { if let onBack { onBack() } else { dismiss() } } label: {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(.white)
                            .frame(width: 34, height: 34)
                            .background(Circle().fill(Color.black.opacity(0.46)))
                    }
                    .buttonStyle(.plain)
                    .padding(.leading, 16)
                    .padding(.top, 10)
                }
                .frame(height: 152)
                .clipped()

                HStack {
                    ZStack {
                        RoundedRectangle(cornerRadius: outerRadius, style: .continuous)
                            .fill(palette.bgCanvas)
                            .frame(width: 88, height: 88)
                        RoundedRectangle(cornerRadius: innerRadius, style: .continuous)
                            .fill(palette.bgCard)
                            .frame(width: 80, height: 80)
                            .overlay(
                                Image(systemName: "person.fill")
                                    .font(.system(size: 32, weight: .semibold))
                                    .foregroundColor(palette.inkMuted)
                            )
                    }
                    .offset(y: -40)
                    Spacer()
                }
                .padding(.horizontal, 16)
                .frame(height: 52, alignment: .top)

                VStack(alignment: .leading, spacing: 2) {
                    if !prof.displayName.isEmpty && prof.displayName != "@\(prof.handle)" {
                        Text(prof.displayName)
                            .font(.system(size: 20, weight: .heavy))
                            .foregroundColor(palette.inkPrimary)
                    }
                    Text("@\(prof.handle)")
                        .font(.system(size: 13.5))
                        .foregroundColor(palette.inkMuted)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 16)
                .padding(.top, 4)

                VStack(spacing: 12) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .font(.system(size: 28))
                        .foregroundColor(palette.brand)
                    Text("Caution: This account is temporarily restricted")
                        .font(.system(size: 20, weight: .heavy))
                        .foregroundColor(palette.inkPrimary)
                        .multilineTextAlignment(.center)
                    Text("You're seeing this warning because there has been some unusual activity from this account. Do you still want to view it?")
                        .font(.system(size: 14))
                        .foregroundColor(palette.inkMuted)
                        .multilineTextAlignment(.center)
                    Button("Yes, view profile") { revealedRestricted = true }
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(palette.btnSolidInk)
                        .padding(.horizontal, 22)
                        .padding(.vertical, 10)
                        .background(Capsule().fill(palette.btnSolidBg))
                        .buttonStyle(.plain)
                    Button("Go back") { if let onBack { onBack() } else { dismiss() } }
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundColor(palette.inkMuted)
                        .buttonStyle(.plain)
                }
                .padding(32)
                Spacer()
            }
            .background(palette.bgCanvas)
        } else {
        KruzCenteredFeedContainer(maxWidth: layoutMode.isTabletOrWide ? 740 : 660) {
            ZStack(alignment: .top) {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 0, pinnedViews: [.sectionHeaders]) {
                        GeometryReader { geo in
                            Color.clear
                                .preference(
                                    key: ProfileScrollOffsetKey.self,
                                    value: max(0, -geo.frame(in: .named("profileScroll")).minY)
                                )
                        }
                        .frame(height: 0)

                        // Parallax Cover Banner
                        KruzBannerImage(urlString: prof.bannerUrl)
                            .frame(height: 156)
                            .offset(y: scrollY * 0.42)
                            .overlay(Color.black.opacity(0.14 + collapseProgress * 0.46))
                            .clipped()

                        // Avatar + Action Buttons
                        ZStack(alignment: .top) {
                            HStack {
                                KruzAvatar(
                                    initials: KruzSupabaseDataService.initials(from: prof.displayName),
                                    colorHex: 0x2E323B,
                                    avatarUrl: prof.avatarUrl,
                                    size: 80,
                                    isSquare: prof.isSquareAvatar
                                )
                                .padding(4)
                                .background(
                                    Group {
                                        if prof.isSquareAvatar {
                                            RoundedRectangle(cornerRadius: 80 * 0.24 + 4).fill(palette.bgCanvas)
                                        } else {
                                            Circle().fill(palette.bgCanvas)
                                        }
                                    }
                                )
                                .scaleEffect(avatarScale, anchor: .bottomLeading)
                                .opacity(avatarAlpha)
                                .offset(y: -40)
                                Spacer()
                            }

                            HStack(spacing: 8) {
                                Spacer()
                                if isSelf {
                                    Button("Edit profile") { showEditProfile = true }
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundColor(palette.inkPrimary)
                                        .padding(.horizontal, 16)
                                        .padding(.vertical, 8)
                                        .background(Capsule().fill(palette.bgCard))
                                        .padding(.top, 12)
                                } else {
                                    Button {
                                        if dmAccess == "restricted" {
                                            onToast?(KruzErrorFormatter.friendly(dmReasonCode, fallback: "This account isn't accepting new messages right now."))
                                            return
                                        }
                                        if !prof.id.isEmpty {
                                            Task {
                                                if let cid = await KruzBackendClient.shared.startOrGetDm(otherUserId: prof.id) {
                                                    await MainActor.run { onOpenDmWithUser(cid) }
                                                } else {
                                                    await MainActor.run {
                                                        onToast?(KruzErrorFormatter.friendly(dmReasonCode, fallback: "Could not start this conversation."))
                                                    }
                                                }
                                            }
                                        }
                                    } label: {
                                        Image(systemName: "envelope")
                                            .font(.system(size: 14, weight: .semibold))
                                            .foregroundColor(dmAccess == "restricted" ? palette.inkMuted : palette.inkPrimary)
                                            .frame(width: 34, height: 34)
                                            .background(Circle().fill(palette.bgCard))
                                    }
                                    .buttonStyle(.plain)
                                    .padding(.top, 12)

                                    if creatorMon?.tipsEnabled == true {
                                        Button { showTipSheet = true } label: {
                                            Image(systemName: "gift.fill")
                                                .font(.system(size: 14, weight: .semibold))
                                                .foregroundColor(palette.brand)
                                                .frame(width: 34, height: 34)
                                                .background(Circle().fill(palette.bgCard))
                                        }
                                        .buttonStyle(.plain)
                                        .padding(.top, 12)
                                    }

                                    Button { showNotifSheet = true } label: {
                                        Image(systemName: postNotifMode == "off" ? "bell.slash" : "bell.fill")
                                            .font(.system(size: 14, weight: .semibold))
                                            .foregroundColor(postNotifMode == "off" ? palette.inkPrimary : palette.brand)
                                            .frame(width: 34, height: 34)
                                            .background(Circle().fill(postNotifMode == "off" ? palette.bgCard : palette.brand.opacity(0.14)))
                                    }
                                    .buttonStyle(.plain)
                                    .padding(.top, 12)

                                    if let plan = creatorMon?.subscriptionPlan, plan.enabled {
                                        Button {
                                            if creatorMon?.isSubscribed == true {
                                                onToast?("Subscribed to @\(prof.handle)")
                                            } else {
                                                showSubscribeAlert = true
                                            }
                                        } label: {
                                            Text(creatorMon?.isSubscribed == true ? "Subscribed" : "Subscribe")
                                                .font(.system(size: 12.5, weight: .bold))
                                                .foregroundColor(creatorMon?.isSubscribed == true ? palette.emerald : .white)
                                                .padding(.horizontal, 12)
                                                .padding(.vertical, 8)
                                                .background(Capsule().fill(creatorMon?.isSubscribed == true ? palette.emeraldBg : palette.brand))
                                        }
                                        .buttonStyle(.plain)
                                        .padding(.top, 12)
                                    }

                                    Button(isFollowing ? "Following" : "Follow") {
                                        let prev = isFollowing
                                        isFollowing.toggle()
                                        Task {
                                            if let res = await KruzBackendClient.shared.toggleFollow(handle: prof.handle),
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
                                    Text(prof.displayName.isEmpty ? "Kruz User" : prof.displayName)
                                        .font(.system(size: 21, weight: .heavy))
                                        .foregroundColor(palette.inkPrimary)
                                    if prof.tier.isVerified {
                                        Button { showVerifiedSheet = true } label: {
                                            KruzVerifiedBadge(size: 16, isOrg: prof.tier.isOrg, isGov: prof.tier.isGov, palette: palette)
                                        }
                                        .buttonStyle(.plain)
                                    }
                                    if prof.tier.isVerified, let org = prof.affiliatedOrg, !org.isEmpty {
                                        Button { showVerifiedSheet = true } label: {
                                            KruzAffiliateBadge(orgName: org, avatarUrl: prof.affiliatedOrgAvatarUrl, size: 16, palette: palette)
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                                Text(prof.handle.isEmpty ? prof.campus : "@\(prof.handle) · \(prof.campus)")
                                    .font(.system(size: 13.5))
                                    .foregroundColor(palette.inkMuted)
                            }

                            if !prof.bio.isEmpty {
                                Text(prof.bio)
                                    .font(.system(size: 14.5))
                                    .foregroundColor(palette.inkPrimary)
                            }

                            HStack(spacing: 12) {
                                if !prof.location.isEmpty {
                                    Label(prof.location, systemImage: "mappin.and.ellipse")
                                }
                                if !prof.department.isEmpty || !prof.academicLevel.isEmpty {
                                    Label("\(prof.department)\(prof.academicLevel.isEmpty ? "" : " · \(prof.academicLevel)")", systemImage: "graduationcap")
                                }
                                if !prof.joinedAt.isEmpty {
                                    Button { showAboutAccount = true } label: {
                                        Label("Joined \(KruzAchievementParser.formatDayMonthYear(prof.joinedAt))", systemImage: "calendar")
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .font(.system(size: 12.5))
                            .foregroundColor(palette.inkMuted)

                            HStack(spacing: 16) {
                                Button { connectionsTab = "Following" } label: { statLabel(value: "\(prof.followingCount)", label: "Following") }
                                    .buttonStyle(.plain)
                                Button { connectionsTab = "Followers" } label: { statLabel(value: "\(prof.followersCount)", label: "Followers") }
                                    .buttonStyle(.plain)
                                Button { connectionsTab = "Karma" } label: { statLabel(value: "\(prof.karmaCount)", label: "Karma") }
                                    .buttonStyle(.plain)
                            }
                            .padding(.top, 6)

                            if let onOpenAchievements, let summary = achievementsSummary, isSelf || summary.unlockedCount > 0 {
                                ProfileAchievementsMinimalRow(palette: palette, summary: summary) {
                                    onOpenAchievements(prof.handle, nil)
                                }
                                .padding(.top, 4)
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.bottom, 12)
                        .task(id: prof.handle) {
                            guard !prof.handle.isEmpty else { return }
                            if let cached = KruzFastCache.shared.achievementsSummary(for: prof.handle) {
                                achievementsSummary = cached
                            }
                            if let fetched = await KruzBackendClient.shared.fetchAchievementsSummary(handle: prof.handle) {
                                KruzFastCache.shared.store(achievementsSummary: fetched, for: prof.handle)
                                achievementsSummary = fetched
                            }
                            let rcRows = await KruzBackendClient.shared.listProfileRepostedComments(handle: prof.handle, limit: 40)
                            profileRepostedComments = rcRows.compactMap { KruzSupabaseDataService.parseRepostedComment($0) }
                            profileRepostedReels = await KruzBackendClient.shared.listProfileRepostedReels(handle: prof.handle, limit: 40)
                            if prof.tier.isOrg {
                                let affRows = await KruzBackendClient.shared.listProfileOrgAffiliates(orgHandle: prof.handle)
                                liveOrgAffiliates = affRows.compactMap { row in
                                    guard let h = row["handle"] as? String, !h.isEmpty else { return nil }
                                    let dName = (row["display_name"] as? String) ?? h
                                    let tierRaw = ((row["account_tier"] as? String) ?? "free").lowercased()
                                    let shape = ((row["avatar_shape"] as? String) ?? "").lowercased()
                                    return KruzOrgAffiliateItem(
                                        handle: h,
                                        displayName: dName,
                                        status: "verified",
                                        avatarUrl: row["avatar_url"] as? String,
                                        isSquare: shape == "square" || tierRaw.hasPrefix("org_"),
                                        isVerified: tierRaw != "free",
                                        isGov: tierRaw == "gov_school"
                                    )
                                }
                            } else {
                                liveOrgAffiliates = []
                            }
                        }

                        Section {
                            let activeLabel = tabs.indices.contains(selectedTab) ? tabs[selectedTab] : "Posts"
                            if activeLabel == "Affiliates" {
                                LazyVStack(spacing: 10) {
                                    ForEach(liveOrgAffiliates) { aff in
                                        Button {
                                            onOpenProfile(aff.handle)
                                        } label: {
                                            HStack(spacing: 12) {
                                                KruzAvatar(
                                                    initials: String(aff.displayName.prefix(2)).uppercased(),
                                                    colorHex: 0x2E323B,
                                                    avatarUrl: aff.avatarUrl,
                                                    size: 42,
                                                    isSquare: aff.isSquare
                                                )
                                                VStack(alignment: .leading, spacing: 2) {
                                                    HStack(spacing: 4) {
                                                        Text(aff.displayName)
                                                            .font(.system(size: 14.5, weight: .bold))
                                                            .foregroundColor(palette.inkPrimary)
                                                        if aff.isVerified {
                                                            KruzVerifiedBadge(size: 12.5, isOrg: aff.isSquare, isGov: aff.isGov, palette: palette)
                                                        }
                                                    }
                                                    Text("@\(aff.handle)")
                                                        .font(.system(size: 12.5))
                                                        .foregroundColor(palette.inkMuted)
                                                }
                                                Spacer()
                                            }
                                            .padding(14)
                                            .background(RoundedRectangle(cornerRadius: 18).fill(palette.bgSubtle))
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                                .padding(.horizontal, 14)
                            } else if activeLabel == "Replies" {
                                repliesTab(prof: prof)
                            } else if activeLabel == "Reels" {
                                reelsGridTab
                            } else if activeLabel == "Reposts" {
                                repostsTab(prof: prof)
                            } else if activeLabel == "Media" {
                                mediaGridTab
                            } else if activeLabel == "KZ" {
                                kzPositionsTab(prof: prof)
                            } else if activeLabel == "Saved" {
                                savedTab
                            } else {
                                postsTab
                            }
                            Spacer().frame(height: 84)
                        } header: {
                            VStack(spacing: 0) {
                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 8) {
                                        ForEach(tabs.indices, id: \.self) { i in
                                            let active = selectedTab == i
                                            Button {
                                                if tabs[i] == "Saved" && isSelf { onOpenBookmarks() } else { selectedTab = i }
                                            } label: {
                                                Text(tabs[i])
                                                    .font(.system(size: 13, weight: active ? .bold : .semibold))
                                                    .foregroundColor(active ? palette.btnSolidInk : palette.inkSecondary)
                                                    .padding(.horizontal, 15)
                                                    .frame(height: 34)
                                                    .background(Capsule().fill(active ? palette.btnSolidBg : palette.bgCard))
                                            }
                                            .buttonStyle(.plain)
                                        }
                                    }
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 8)
                                }
                                .background(palette.bgCanvas)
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
                        if next <= 28 { onNavScroll(false) }
                        else if delta > 14 && next > 56 { onNavScroll(true) }
                        else if delta < -10 { onNavScroll(false) }
                    }
                    lastScrollY = next
                }
                .background(palette.bgCanvas)

                // Sticky collapsing 56pt top header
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
                    VStack(alignment: .leading, spacing: 1) {
                        HStack(spacing: 4) {
                            Text(prof.displayName.isEmpty ? "Kruz User" : prof.displayName)
                                .font(.system(size: 16, weight: .heavy))
                                .foregroundColor(palette.inkPrimary)
                            if prof.tier.isVerified {
                                KruzVerifiedBadge(size: 13, isOrg: prof.tier.isOrg, isGov: prof.tier.isGov, palette: palette)
                            }
                        }
                        Text("\(posts.count) posts").font(.system(size: 11.5)).foregroundColor(palette.inkMuted)
                    }
                    .opacity(titleAlpha)
                    Spacer()
                    Button { showShareSheet = true } label: {
                        Image(systemName: "square.and.arrow.up")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundColor(headerAlpha > 0.55 ? palette.inkPrimary : .white)
                            .frame(width: 34, height: 34)
                            .background(Circle().fill(headerAlpha > 0.55 ? palette.bgCard : Color.black.opacity(0.54)))
                    }
                }
                .padding(.horizontal, 12)
                .frame(height: 56)
                .background(palette.bgCanvas.opacity(headerAlpha))
            }
        }
        .background(palette.bgCanvas)
        .task(id: targetHandle ?? userProfile.handle) {
            await hydrateProfileAndRelations()
        }
        .task(id: "\(selectedTab)-\(prof.handle)") {
            guard selectedTab == 1, !prof.handle.isEmpty else { return }
            repliesLoading = true
            let rows = await KruzBackendClient.shared.listProfileReplies(handle: prof.handle, limit: 40)
            let parsed = rows.compactMap { KruzSupabaseDataService.parseProfileReplyThread($0) }
            await MainActor.run {
                profileReplies = parsed
                repliesLoading = false
            }
        }
        .sheet(isPresented: $showVerifiedSheet) {
            VerifiedAccountSheet(
                palette: palette,
                accountName: prof.displayName,
                handle: prof.handle,
                tierLabel: prof.tier.label,
                isOrg: prof.tier.isOrg,
                isGov: prof.tier.isGov,
                isSelf: isSelf,
                affiliatedOrg: prof.affiliatedOrg,
                affiliatedOrgAvatarUrl: prof.affiliatedOrgAvatarUrl,
                verifiedSince: prof.verifiedSince,
                onOpenPremium: onOpenPremium
            )
        }
        .sheet(isPresented: $showEditProfile) {
            EditProfileSheet(
                palette: palette,
                profile: prof,
                onSaved: {
                    onProfileUpdated()
                    onToast?("Profile updated!")
                },
                onToast: { onToast?($0) }
            )
        }
        .sheet(isPresented: $showTipSheet) {
            TipCreatorSheet(
                palette: palette,
                creatorId: prof.id,
                creatorHandle: prof.handle,
                postId: nil,
                onSuccess: {},
                onToast: { onToast?($0) }
            )
        }
        .sheet(isPresented: $showShareSheet) {
            ProfileShareCardView(
                palette: palette,
                profile: prof,
                achievementsCount: achievementsSummary?.unlockedCount ?? 0,
                isSelf: isSelf,
                onFinishChange: { nextFinish in
                    guard isSelf else { return }
                    Task {
                        _ = await KruzBackendClient.shared.updateProfile(["pass_finish": nextFinish])
                    }
                },
                onToast: onToast
            )
        }
        .alert("Subscribe to @\(prof.handle)", isPresented: $showSubscribeAlert) {
            SecureField("4-digit Wallet PIN", text: $subPin)
            Button("Cancel", role: .cancel) { subPin = "" }
            Button("Subscribe") {
                let pin = String(subPin.filter(\.isNumber).prefix(4))
                subPin = ""
                guard pin.count == 4 else { onToast?("Enter your 4-digit PIN"); return }
                Task {
                    let res = await KruzBackendClient.shared.subscribeToCreatorFromWallet(creatorId: prof.id, pin: pin)
                    await MainActor.run {
                        switch res {
                        case .success:
                            creatorMon?.isSubscribed = true
                            onToast?("Subscribed to @\(prof.handle)!")
                        case .failure(let err):
                            onToast?(KruzErrorFormatter.friendly(error: err))
                        }
                    }
                }
            }
        } message: {
            let price = (creatorMon?.subscriptionPlan?.monthlyPriceKobo ?? 150_000) / 100
            Text("₦\(price)/month for subscriber-only posts and supporter badge.")
        }
        .sheet(isPresented: $showNotifSheet) {
            VStack(alignment: .leading, spacing: 14) {
                Text("Don't miss a thing").font(.system(size: 20, weight: .heavy)).foregroundColor(palette.inkPrimary)
                Text("Get notified when @\(prof.handle) posts.").font(.system(size: 13.5)).foregroundColor(palette.inkMuted)
                Divider().overlay(palette.borderHairline)
                ForEach([
                    ("all_posts", "All Posts"),
                    ("all_posts_and_replies", "All Posts & Replies"),
                    ("live_only", "Only live video"),
                    ("off", "Off"),
                ], id: \.0) { mode, label in
                    Button {
                        postNotifMode = mode
                        showNotifSheet = false
                        Task { _ = await KruzBackendClient.shared.setPostNotificationMode(handle: prof.handle, mode: mode) }
                    } label: {
                        HStack {
                            Text(label).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                            Spacer()
                            if postNotifMode == mode { Image(systemName: "checkmark").foregroundColor(palette.brand) }
                        }
                        .padding(12)
                        .background(RoundedRectangle(cornerRadius: 12).fill(postNotifMode == mode ? palette.bgCard : Color.clear))
                    }
                    .buttonStyle(.plain)
                }
                Spacer()
            }
            .padding(20)
            .background(palette.sheetBg.ignoresSafeArea())
            .presentationDetents([.medium, .large])
        }
        .fullScreenCover(isPresented: $showAboutAccount) {
            AboutAccountView(
                palette: palette,
                profile: prof,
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
                handle: prof.handle,
                karmaCount: prof.karmaCount,
                initialTab: connectionsTab ?? "Followers",
                followedHandles: $followedHandles,
                onToast: onToast
            )
        }
        }
    }

    private var postsTab: some View {
        Group {
            if posts.isEmpty {
                Text("No posts yet.")
                    .font(.system(size: 13.5))
                    .foregroundColor(palette.inkMuted)
                    .frame(maxWidth: .infinity)
                    .padding(32)
            } else {
                ForEach(posts) { post in
                    VStack(alignment: .leading, spacing: 8) {
                        HStack(spacing: 10) {
                            KruzAvatar(initials: post.initials, colorHex: post.accentHex, avatarUrl: post.avatarUrl, size: 36, isSquare: post.isSquareAvatar)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(post.authorName).font(.system(size: 14, weight: .bold)).foregroundColor(palette.inkPrimary)
                                Text("@\(post.handle) · \(post.timeAgo)").font(.system(size: 12)).foregroundColor(palette.inkMuted)
                            }
                            Spacer()
                        }
                        Text(post.body).font(.system(size: 14.5)).foregroundColor(palette.inkPrimary)
                    }
                    .padding(16)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))
                    .padding(.horizontal, 14)
                    .padding(.bottom, 12)
                }
            }
        }
    }

    private func repliesTab(prof: KruzUserProfile) -> some View {
        Group {
            if repliesLoading && profileReplies.isEmpty {
                ProgressView()
                    .tint(palette.brand)
                    .frame(maxWidth: .infinity)
                    .padding(32)
            } else if profileReplies.isEmpty {
                Text("Replies appear here as you join threads.")
                    .font(.system(size: 13.5))
                    .foregroundColor(palette.inkMuted)
                    .frame(maxWidth: .infinity)
                    .padding(32)
            } else {
                LazyVStack(spacing: 0) {
                    ForEach(profileReplies) { item in
                        VStack(alignment: .leading, spacing: 0) {
                            // Parent post row with vertical connector rail
                            HStack(alignment: .top, spacing: 11) {
                                VStack(spacing: 4) {
                                    if item.parentDeleted {
                                        Circle()
                                            .fill(palette.bgCard)
                                            .frame(width: 36, height: 36)
                                            .overlay(Text("—").foregroundColor(palette.inkMuted))
                                    } else {
                                        let pName = item.parentAuthor?.displayName ?? item.parentAuthor?.handle ?? "K"
                                        KruzAvatar(
                                            initials: KruzSupabaseDataService.initials(from: pName),
                                            colorHex: 0x2C2C32,
                                            avatarUrl: item.parentAuthor?.avatarUrl,
                                            size: 36,
                                            isSquare: item.parentAuthor?.isSquare ?? false
                                        )
                                    }
                                    Rectangle()
                                        .fill(palette.borderStrong)
                                        .frame(width: 2)
                                        .frame(maxHeight: .infinity)
                                        .frame(minHeight: 16)
                                }
                                .frame(width: 36)

                                VStack(alignment: .leading, spacing: 4) {
                                    if item.parentDeleted {
                                        Text("This post is unavailable.")
                                            .font(.system(size: 13.5))
                                            .italic()
                                            .foregroundColor(palette.inkMuted)
                                            .padding(.vertical, 6)
                                    } else {
                                        HStack(spacing: 4) {
                                            Text(item.parentAuthor?.displayName ?? item.parentAuthor?.handle ?? "Kruz User")
                                                .font(.system(size: 13.5, weight: .bold))
                                                .foregroundColor(palette.inkPrimary)
                                                .lineLimit(1)
                                            if item.parentAuthor?.isVerified == true {
                                                KruzVerifiedBadge(
                                                    size: 12,
                                                    isOrg: item.parentAuthor?.isOrg ?? false,
                                                    isGov: item.parentAuthor?.isGov ?? false,
                                                    palette: palette
                                                )
                                            }
                                            Text("@\(item.parentAuthor?.handle ?? "kruz")")
                                                .font(.system(size: 12))
                                                .foregroundColor(palette.inkMuted)
                                                .lineLimit(1)
                                            if let slug = item.parentCommunitySlug, !slug.isEmpty {
                                                Text(slug)
                                                    .font(.system(size: 10.5, weight: .bold))
                                                    .foregroundColor(palette.brand)
                                                    .padding(.horizontal, 6)
                                                    .padding(.vertical, 1.5)
                                                    .background(Capsule().fill(palette.brand.opacity(0.12)))
                                            }
                                        }
                                        if let title = item.parentPostTitle, !title.isEmpty {
                                            Text(title)
                                                .font(.system(size: 14, weight: .bold))
                                                .foregroundColor(palette.inkPrimary)
                                        }
                                        if !item.parentPostBody.isEmpty {
                                            Text(item.parentPostBody)
                                                .font(.system(size: 13.5))
                                                .foregroundColor(palette.inkSecondary)
                                                .lineLimit(3)
                                        }
                                    }
                                }
                                .padding(.bottom, 12)
                            }

                            // X-style dotted thread gap indicator when replies sit between parent post and parent comment
                            if item.hiddenRepliesCount > 0 {
                                Button {
                                    onOpenCommentTarget?(item.postId, item.replyId, item.parentPostKind, item.parentCommunitySlug)
                                } label: {
                                    HStack(spacing: 11) {
                                        VStack(spacing: 4) {
                                            Circle().fill(palette.borderStrong).frame(width: 3.5, height: 3.5)
                                            Circle().fill(palette.borderStrong).frame(width: 3.5, height: 3.5)
                                            Circle().fill(palette.borderStrong).frame(width: 3.5, height: 3.5)
                                        }
                                        .frame(width: 36)

                                        HStack(spacing: 7) {
                                            if !item.hiddenReplyAuthors.isEmpty {
                                                HStack(spacing: -6) {
                                                    ForEach(Array(item.hiddenReplyAuthors.prefix(3).enumerated()), id: \.offset) { _, ha in
                                                        KruzAvatar(
                                                            initials: KruzSupabaseDataService.initials(from: ha.displayName),
                                                            colorHex: 0x3B3B44,
                                                            avatarUrl: ha.avatarUrl,
                                                            size: 18,
                                                            isSquare: ha.isSquare
                                                        )
                                                        .overlay(
                                                            ha.isSquare
                                                                ? AnyView(RoundedRectangle(cornerRadius: 4.5).stroke(palette.bgCanvas, lineWidth: 1.5))
                                                                : AnyView(Circle().stroke(palette.bgCanvas, lineWidth: 1.5))
                                                        )
                                                    }
                                                }
                                            }
                                            Text(item.hiddenRepliesCount == 1 ? "1 more reply" : "\(item.hiddenRepliesCount) more replies")
                                                .font(.system(size: 12.5, weight: .bold))
                                                .foregroundColor(palette.brand)
                                            Image(systemName: "chevron.right")
                                                .font(.system(size: 10, weight: .bold))
                                                .foregroundColor(palette.brand)
                                        }
                                        Spacer()
                                    }
                                    .padding(.vertical, 4)
                                }
                                .buttonStyle(.plain)
                            }

                            // Optional intermediate parent comment row (incl. deleted placeholder)
                            if item.parentCommentDeleted || !(item.parentCommentBody ?? "").isEmpty {
                                HStack(alignment: .top, spacing: 11) {
                                    VStack(spacing: 4) {
                                        if item.parentCommentDeleted {
                                            Circle()
                                                .fill(palette.bgCard)
                                                .frame(width: 28, height: 28)
                                        } else {
                                            let cName = item.parentCommentAuthor?.displayName ?? item.parentCommentAuthor?.handle ?? "U"
                                            KruzAvatar(
                                                initials: KruzSupabaseDataService.initials(from: cName),
                                                colorHex: 0x3B3B44,
                                                avatarUrl: item.parentCommentAuthor?.avatarUrl,
                                                size: 28,
                                                isSquare: item.parentCommentAuthor?.isSquare ?? false
                                            )
                                        }
                                        Rectangle()
                                            .fill(palette.borderStrong)
                                            .frame(width: 2)
                                            .frame(maxHeight: .infinity)
                                            .frame(minHeight: 12)
                                    }
                                    .frame(width: 36)

                                    VStack(alignment: .leading, spacing: 2) {
                                        if item.parentCommentDeleted {
                                            Text("This reply was deleted.")
                                                .font(.system(size: 12.5))
                                                .italic()
                                                .foregroundColor(palette.inkMuted)
                                        } else {
                                            Text("@\(item.parentCommentAuthor?.handle ?? "user")")
                                                .font(.system(size: 12, weight: .semibold))
                                                .foregroundColor(palette.inkMuted)
                                            if let rth = item.parentCommentReplyToHandle, !rth.isEmpty {
                                                Text("Replying to @\(rth)")
                                                    .font(.system(size: 11.5))
                                                    .foregroundColor(palette.inkMuted)
                                            }
                                            Text(item.parentCommentBody ?? "")
                                                .font(.system(size: 13))
                                                .foregroundColor(palette.inkSecondary)
                                                .lineLimit(2)
                                        }
                                    }
                                    .padding(.bottom, 10)
                                }
                            }

                            // User's reply row
                            Button {
                                onOpenCommentTarget?(item.postId, item.replyId, item.parentPostKind, item.parentCommunitySlug)
                            } label: {
                                HStack(alignment: .top, spacing: 11) {
                                    KruzAvatar(
                                        initials: KruzSupabaseDataService.initials(from: item.author.displayName),
                                        colorHex: 0xFF4F04,
                                        avatarUrl: item.author.avatarUrl,
                                        size: 36,
                                        isSquare: item.author.isSquare
                                    )
                                    VStack(alignment: .leading, spacing: 3) {
                                        HStack(spacing: 4) {
                                            Text(item.author.displayName)
                                                .font(.system(size: 13.5, weight: .bold))
                                                .foregroundColor(palette.inkPrimary)
                                            if item.author.isVerified {
                                                KruzVerifiedBadge(size: 12, isOrg: item.author.isOrg, isGov: item.author.isGov, palette: palette)
                                            }
                                            Text("@\(item.author.handle)")
                                                .font(.system(size: 12))
                                                .foregroundColor(palette.inkMuted)
                                        }
                                        if !item.parentDeleted {
                                            Text("Replying to @\(item.parentCommentAuthor?.handle ?? item.parentAuthor?.handle ?? "user")")
                                                .font(.system(size: 11.5))
                                                .foregroundColor(palette.brand)
                                        }
                                        Text(item.body)
                                            .font(.system(size: 14.5))
                                            .foregroundColor(palette.inkPrimary)
                                            .multilineTextAlignment(.leading)
                                        HStack(spacing: 16) {
                                            Label("\(item.repostsCount)", systemImage: "arrow.2.squarepath")
                                            Label("\(item.likesCount)", systemImage: "heart")
                                        }
                                        .font(.system(size: 11.5))
                                        .foregroundColor(palette.inkMuted)
                                        .padding(.top, 4)
                                    }
                                    Spacer()
                                }
                            }
                            .buttonStyle(.plain)
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                        .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }
                    }
                }
            }
        }
    }

    private var reelsGridTab: some View {
        let cols = layoutMode.isTabletOrWide
            ? [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)]
            : [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)]
        return Group {
            if reels.isEmpty {
                Text("No Reels yet.")
                    .font(.system(size: 13.5))
                    .foregroundColor(palette.inkMuted)
                    .frame(maxWidth: .infinity)
                    .padding(32)
            } else {
                LazyVGrid(columns: cols, spacing: 10) {
                    ForEach(reels) { rl in
                        Button { onOpenReel?(rl.id) } label: {
                            ZStack(alignment: .bottomLeading) {
                                RoundedRectangle(cornerRadius: 16)
                                    .fill(Color(hex: 0x141418))
                                    .aspectRatio(9.0 / 13.0, contentMode: .fit)
                                    .overlay(
                                        Group {
                                            if let cover = rl.thumbnailUrl ?? rl.posterUrl, !cover.isEmpty {
                                                KruzBannerImage(urlString: cover)
                                            }
                                        }
                                    )
                                    .clipShape(RoundedRectangle(cornerRadius: 16))
                                LinearGradient(colors: [.black.opacity(0.85), .clear], startPoint: .bottom, endPoint: .center)
                                    .clipShape(RoundedRectangle(cornerRadius: 16))
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(rl.caption.isEmpty ? "Reel" : rl.caption)
                                        .font(.system(size: 12, weight: .bold))
                                        .foregroundColor(.white)
                                        .lineLimit(2)
                                    if isSelf, let cb = onOpenPostAnalytics {
                                        Button { cb(rl.id) } label: {
                                            Label(fmtReelCount(rl.views), systemImage: "play.fill")
                                                .font(.system(size: 10.5, weight: .bold))
                                                .foregroundColor(.white.opacity(0.95))
                                        }
                                        .buttonStyle(.plain)
                                    } else {
                                        Label(fmtReelCount(rl.views), systemImage: "play.fill")
                                            .font(.system(size: 10.5, weight: .bold))
                                            .foregroundColor(.white.opacity(0.9))
                                    }
                                }
                                .padding(9)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 14)
            }
        }
    }

    private func fmtReelCount(_ n: Int) -> String {
        let v = max(0, n)
        if v >= 1_000_000 { return String(format: "%.1fM", Double(v) / 1_000_000.0) }
        if v >= 1_000 { return String(format: "%.1fK", Double(v) / 1_000.0) }
        return "\(v)"
    }

    private func repostsTab(prof: KruzUserProfile) -> some View {
        struct RepostedReelTile: Identifiable {
            let id: String
            let thumbUrl: String?
            let note: String
            let views: Int
        }
        var seenReelIds = Set<String>()
        var reelTiles: [RepostedReelTile] = []
        let sourceReels = allReels.isEmpty ? reels : allReels
        for row in profileRepostedReels {
            guard let pid = row["post_id"] as? String, !pid.isEmpty, !seenReelIds.contains(pid) else { continue }
            if isSelf && !repostedReelNotes.isEmpty && repostedReelNotes[pid] == nil && sourceReels.contains(where: { $0.id == pid }) {
                continue
            }
            seenReelIds.insert(pid)
            var thumb: String? = nil
            if let mediaArr = row["media_json"] as? [[String: Any]] {
                let vid = mediaArr.first { ($0["type"] as? String) == "video" }
                let first = vid ?? mediaArr.first
                thumb = (first?["thumbnail_url"] as? String) ?? (first?["poster_url"] as? String) ?? (first?["cover_url"] as? String) ?? (first?["url"] as? String)
            }
            let serverNote = (row["repost_note"] as? String) ?? ""
            let note = (isSelf ? repostedReelNotes[pid] : nil) ?? serverNote
            let views: Int
            if let n = row["views_count"] as? Int { views = n }
            else if let n = row["views_count"] as? Int64 { views = Int(n) }
            else if let n = row["views_count"] as? Double { views = Int(n) }
            else { views = 0 }
            reelTiles.append(RepostedReelTile(id: pid, thumbUrl: thumb, note: note, views: views))
        }
        if isSelf {
            for rl in sourceReels {
                if let myNote = repostedReelNotes[rl.id], !seenReelIds.contains(rl.id) {
                    seenReelIds.insert(rl.id)
                    reelTiles.insert(
                        RepostedReelTile(id: rl.id, thumbUrl: rl.thumbnailUrl ?? rl.posterUrl ?? rl.videoUrl, note: myNote, views: rl.views),
                        at: 0
                    )
                }
            }
        }
        let quotedPosts = posts.filter { $0.quotedPost != nil }
        let gridCols = [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)]
        return Group {
            if reelTiles.isEmpty && profileRepostedComments.isEmpty && quotedPosts.isEmpty {
                Text("Reposts & quotes appear here.")
                    .font(.system(size: 13.5))
                    .foregroundColor(palette.inkMuted)
                    .frame(maxWidth: .infinity)
                    .padding(32)
            } else {
                VStack(spacing: 12) {
                    if !reelTiles.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack(spacing: 6) {
                                Image(systemName: "arrow.2.squarepath")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(Color(hex: 0xF5B82E))
                                Text("Reposted reels")
                                    .font(.system(size: 12.5, weight: .bold))
                                    .foregroundColor(palette.inkSecondary)
                            }
                            .padding(.horizontal, 14)

                            LazyVGrid(columns: gridCols, spacing: 8) {
                                ForEach(reelTiles) { tile in
                                    Button {
                                        onOpenReel?(tile.id)
                                    } label: {
                                        GeometryReader { geo in
                                            ZStack(alignment: .bottomLeading) {
                                                Color(hex: 0x141418)
                                                if let tUrl = tile.thumbUrl, !tUrl.isEmpty {
                                                    KruzBannerImage(name: nil, urlString: tUrl)
                                                        .frame(width: geo.size.width, height: geo.size.height)
                                                        .clipped()
                                                }
                                                LinearGradient(
                                                    colors: [.black.opacity(0.26), .clear, .black.opacity(0.84)],
                                                    startPoint: .top, endPoint: .bottom
                                                )
                                                VStack {
                                                    HStack {
                                                        Image(systemName: "arrow.2.squarepath")
                                                            .font(.system(size: 9.5, weight: .bold))
                                                            .foregroundColor(Color(hex: 0x0C0C0E))
                                                            .frame(width: 20, height: 20)
                                                            .background(Circle().fill(Color(hex: 0xF5B82E)))
                                                        Spacer()
                                                    }
                                                    Spacer()
                                                }
                                                .padding(6)

                                                VStack(alignment: .leading, spacing: 3) {
                                                    if !tile.note.isEmpty {
                                                        Text(tile.note)
                                                            .font(.system(size: 10, weight: .semibold))
                                                            .foregroundColor(.white)
                                                            .lineLimit(2)
                                                            .padding(.horizontal, 5)
                                                            .padding(.vertical, 2)
                                                            .background(RoundedRectangle(cornerRadius: 6).fill(Color(hex: 0x121216).opacity(0.82)))
                                                    }
                                                    HStack(spacing: 3) {
                                                        Image(systemName: "play.fill")
                                                            .font(.system(size: 9))
                                                        Text(fmtReelCount(tile.views))
                                                            .font(.system(size: 10.5, weight: .bold))
                                                    }
                                                    .foregroundColor(.white)
                                                }
                                                .padding(6)
                                            }
                                            .frame(width: geo.size.width, height: geo.size.height)
                                            .clipShape(RoundedRectangle(cornerRadius: 12))
                                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.borderHairline, lineWidth: 1))
                                        }
                                        .aspectRatio(9.0 / 16.0, contentMode: .fit)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(.horizontal, 14)
                        }
                        .padding(.bottom, 6)
                        Divider().overlay(palette.borderHairline)
                    }
                    ForEach(profileRepostedComments) { rc in
                        KruzRepostedCommentCard(
                            palette: palette,
                            item: rc,
                            isSelfReposter: isSelf,
                            onOpenTarget: { item in
                                onOpenCommentTarget?(item.parentPostId, item.id, item.parentPostKind, item.parentCommunitySlug)
                            }
                        )
                    }
                    ForEach(quotedPosts) { post in
                        VStack(alignment: .leading, spacing: 8) {
                            HStack(spacing: 10) {
                                KruzAvatar(initials: post.initials, colorHex: post.accentHex, avatarUrl: post.avatarUrl, size: 36, isSquare: post.isSquareAvatar)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(post.authorName).font(.system(size: 14, weight: .bold)).foregroundColor(palette.inkPrimary)
                                    Text("@\(post.handle) · \(post.timeAgo)").font(.system(size: 12)).foregroundColor(palette.inkMuted)
                                }
                                Spacer()
                            }
                            Text(post.body).font(.system(size: 14.5)).foregroundColor(palette.inkPrimary)
                        }
                        .padding(16)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))
                        .padding(.horizontal, 14)
                    }
                }
            }
        }
    }

    private var mediaGridTab: some View {
        let cols = layoutMode.isTabletOrWide ? [GridItem(.flexible()), GridItem(.flexible()), GridItem(.flexible())] : [GridItem(.flexible()), GridItem(.flexible())]
        return Group {
            if mediaPosts.isEmpty {
                Text("No photos or videos yet.")
                    .font(.system(size: 13.5))
                    .foregroundColor(palette.inkMuted)
                    .frame(maxWidth: .infinity)
                    .padding(32)
            } else {
                LazyVGrid(columns: cols, spacing: 8) {
                    ForEach(mediaPosts) { p in
                        if let m = p.effectiveMedia.first {
                            KruzMediaFrame(imageName: m.imageName.isEmpty ? nil : m.imageName, urlString: m.url, isVideo: m.isVideo)
                        }
                    }
                }
                .padding(14)
            }
        }
    }

    private func kzPositionsTab(prof: KruzUserProfile) -> some View {
        VStack(spacing: 12) {
            let invested = heldAssets.reduce(0.0) { $0 + ($1.avgEntryKz * $1.ownedShares) }
            let currentVal = heldAssets.reduce(0.0) { $0 + ($1.spotPriceKz * $1.ownedShares) }
            let pnl = currentVal - invested
            HStack(spacing: 0) {
                kzMetric("Balance", String(format: "%.1f KZ", prof.kzBalance), palette.inkPrimary)
                Divider().frame(height: 32).overlay(palette.borderHairline)
                kzMetric("Invested", String(format: "%.1f KZ", invested), palette.inkPrimary)
                Divider().frame(height: 32).overlay(palette.borderHairline)
                kzMetric("P/L", String(format: "%+.1f KZ", pnl), pnl >= 0 ? palette.emerald : palette.crimson)
            }
            .padding(.vertical, 14)
            .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))

            if heldAssets.isEmpty {
                Text("No backed posts yet.")
                    .font(.system(size: 13.5))
                    .foregroundColor(palette.inkMuted)
                    .padding(.vertical, 24)
            } else {
                ForEach(heldAssets) { asset in
                    Button { onOpenMarketAsset(asset) } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(asset.authorName.isEmpty ? "@\(asset.authorHandle)" : asset.authorName).font(.system(size: 14, weight: .bold)).foregroundColor(palette.inkPrimary)
                                Text(asset.postSnippet).font(.system(size: 12.5)).foregroundColor(palette.inkSecondary).lineLimit(1)
                            }
                            Spacer()
                            Text(String(format: "%.2f sh", asset.ownedShares))
                                .font(.system(size: 13, weight: .heavy))
                                .foregroundColor(palette.brand)
                        }
                        .padding(14)
                        .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .padding(.horizontal, 14)
    }

    private var savedTab: some View {
        let saved = posts.filter { $0.bookmarked }
        return Group {
            if saved.isEmpty {
                Text("No saved posts yet.")
                    .font(.system(size: 13.5))
                    .foregroundColor(palette.inkMuted)
                    .frame(maxWidth: .infinity)
                    .padding(32)
            } else {
                ForEach(saved) { p in
                    VStack(alignment: .leading, spacing: 6) {
                        Text("\(p.authorName) · @\(p.handle)").font(.system(size: 13.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                        Text(p.body).font(.system(size: 14)).foregroundColor(palette.inkSecondary)
                    }
                    .padding(14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                    .padding(.horizontal, 14)
                }
            }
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

    private func hydrateProfileAndRelations() async {
        let h = (targetHandle ?? userProfile.handle).trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
        guard !h.isEmpty else { return }
        if !isSelf {
            if let cached = KruzFastCache.shared.profile(for: h) {
                await MainActor.run { remoteProfile = cached }
            }
            if let cachedRel = KruzFastCache.shared.relationship(for: h) {
                await MainActor.run {
                    isFollowing = (cachedRel["following"] as? Bool) ?? false
                    postNotifMode = (cachedRel["post_notification_mode"] as? String) ?? "off"
                    dmAccess = (cachedRel["dm_access"] as? String) ?? "direct"
                    dmReasonCode = (cachedRel["dm_reason_code"] as? String) ?? ""
                }
            }
            let enc = h.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? h
            if let row = await KruzBackendClient.shared.fetchTable("profiles", query: "select=*&handle=ilike.\(enc)&limit=1").first {
                let parsed = KruzSupabaseDataService.parseProfile(row)
                KruzFastCache.shared.store(profile: parsed)
                await MainActor.run { remoteProfile = parsed }
            }
            if let rel = await KruzBackendClient.shared.getProfileRelationship(handle: h) {
                await MainActor.run {
                    isFollowing = (rel["following"] as? Bool) ?? false
                    postNotifMode = (rel["post_notification_mode"] as? String) ?? "off"
                    dmAccess = (rel["dm_access"] as? String) ?? "direct"
                    dmReasonCode = (rel["dm_reason_code"] as? String) ?? ""
                }
            }
            if let mon = await KruzBackendClient.shared.getCreatorMonetizationPublic(handle: h) {
                await MainActor.run {
                    var cm = CreatorPublicMonetization(
                        creatorId: (mon["creator_id"] as? String) ?? activeProfile.id,
                        handle: h,
                        tipsEnabled: (mon["tips_enabled"] as? Bool) ?? true,
                        isSubscribed: (mon["is_subscribed"] as? Bool) ?? false
                    )
                    if let sp = mon["subscription_plan"] as? [String: Any] {
                        cm.subscriptionPlan = CreatorSubPlanModel(
                            enabled: (sp["enabled"] as? Bool) ?? false,
                            title: (sp["title"] as? String) ?? "Supporter Tier",
                            description: (sp["description"] as? String) ?? "",
                            monthlyPriceKobo: (sp["monthly_price_kobo"] as? Int64) ?? 150_000
                        )
                    }
                    creatorMon = cm
                }
            }
        }
    }
}

struct EditProfileSheet: View {
    let palette: KruzPalette
    let profile: KruzUserProfile
    let onSaved: () -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var displayName = ""
    @State private var bio = ""
    @State private var department = ""
    @State private var academicLevel = ""
    @State private var location = ""
    @State private var website = ""
    @State private var editSquare = false
    @State private var avatarPicker: PhotosPickerItem? = nil
    @State private var avatarData: Data? = nil
    @State private var saving = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Photo") {
                    PhotosPicker("Change profile photo", selection: $avatarPicker, matching: .images)
                        .onChange(of: avatarPicker) { item in
                            Task {
                                if let data = try? await item?.loadTransferable(type: Data.self) {
                                    await MainActor.run { avatarData = data }
                                }
                            }
                        }
                    if profile.tier.isOrg {
                        Picker("Profile frame", selection: $editSquare) {
                            Text("Circle").tag(false)
                            Text("Square").tag(true)
                        }
                        .pickerStyle(.segmented)
                    }
                }
                Section("Profile Info") {
                    TextField("Display name", text: $displayName)
                    TextField("Bio", text: $bio, axis: .vertical).lineLimit(3...5)
                    TextField("Department", text: $department)
                    TextField("Level (e.g. 400L)", text: $academicLevel)
                    TextField("Location", text: $location)
                    TextField("Website", text: $website).textInputAutocapitalization(.never)
                }
            }
            .navigationTitle("Edit Profile")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(saving ? "Saving..." : "Save") { save() }.disabled(saving)
                }
            }
            .onAppear {
                displayName = profile.displayName
                bio = profile.bio
                department = profile.department
                academicLevel = profile.academicLevel
                location = profile.location
                website = profile.website
                editSquare = profile.tier.isOrg && profile.isSquareAvatar
            }
        }
    }

    private func save() {
        saving = true
        Task {
            var fields: [String: Any] = [
                "display_name": String(displayName.trimmingCharacters(in: .whitespacesAndNewlines).prefix(16)),
                "bio": String(bio.prefix(160)),
                "department": department,
                "academic_level": academicLevel,
                "location": location,
                "website": website,
                "avatar_shape": (profile.tier.isOrg && editSquare) ? "square" : "circle",
            ]
            if let avatarData,
               let url = await KruzBackendClient.shared.uploadMedia(folder: "avatars", fileName: "avatar.jpg", data: avatarData, contentType: "image/jpeg") {
                fields["avatar_url"] = url
            }
            let ok = await KruzBackendClient.shared.updateProfile(fields)
            await MainActor.run {
                saving = false
                if ok {
                    onSaved()
                    dismiss()
                } else {
                    onToast("Could not update profile.")
                }
            }
        }
    }
}

struct AboutAccountView: View {
    let palette: KruzPalette
    let profile: KruzUserProfile
    let campus: String
    var onOpenPremium: () -> Void = {}
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        KruzCenteredFeedContainer(maxWidth: 700) {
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
                        KruzAvatar(initials: KruzSupabaseDataService.initials(from: profile.displayName), colorHex: 0x2E323B, avatarUrl: profile.avatarUrl, size: 52, isSquare: profile.isSquareAvatar)
                        VStack(alignment: .leading, spacing: 2) {
                            HStack(spacing: 4) {
                                Text(profile.displayName).font(.system(size: 16.5, weight: .heavy)).foregroundColor(palette.inkPrimary)
                                if profile.tier.isVerified { KruzVerifiedBadge(size: 14, isOrg: profile.tier.isOrg, isGov: profile.tier.isGov, palette: palette) }
                            }
                            Text("@\(profile.handle) · \(campus)").font(.system(size: 13.5)).foregroundColor(palette.inkMuted)
                        }
                        Spacer()
                    }
                    .padding(16)
                    .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))

                    VStack(spacing: 0) {
                        aboutRow(icon: "calendar", label: "Date joined", value: KruzAchievementParser.formatDayMonthYear(profile.joinedAt))
                        Divider().overlay(palette.borderHairline)
                        aboutRow(icon: "mappin.and.ellipse", label: "Home hub", value: profile.homeHub.isEmpty ? campus : profile.homeHub)
                        Divider().overlay(palette.borderHairline)
                        aboutRow(icon: "iphone", label: "Connected via", value: "Kruz for iOS")
                        Divider().overlay(palette.borderHairline)
                        Button { onOpenPremium() } label: {
                            HStack(spacing: 14) {
                                Image(systemName: "checkmark.shield.fill")
                                    .font(.system(size: 17))
                                    .foregroundColor(palette.brand)
                                    .frame(width: 36, height: 36)
                                    .background(Circle().fill(palette.bgCard))
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("Subscription & Verification").font(.system(size: 12)).foregroundColor(palette.inkMuted)
                                    Text(profile.tier.label).font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                }
                                Spacer()
                                Image(systemName: "chevron.right").font(.system(size: 13, weight: .bold)).foregroundColor(palette.inkMuted)
                            }
                            .padding(.vertical, 14)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.horizontal, 16)
                    .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
            }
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

struct ConnectionsView: View {
    let palette: KruzPalette
    let campus: String
    let handle: String
    let karmaCount: Int
    @State var activeTab: String
    @Binding var followedHandles: Set<String>
    var onToast: ((String) -> Void)? = nil
    @Environment(\.dismiss) private var dismiss

    @State private var people: [(name: String, handle: String, avatarUrl: String?, verified: Bool, isOrg: Bool, isGov: Bool, isSquare: Bool)] = []
    @State private var loading = false

    init(palette: KruzPalette, campus: String, handle: String, karmaCount: Int, initialTab: String, followedHandles: Binding<Set<String>>, onToast: ((String) -> Void)? = nil) {
        self.palette = palette
        self.campus = campus
        self.handle = handle
        self.karmaCount = karmaCount
        self._activeTab = State(initialValue: initialTab)
        self._followedHandles = followedHandles
        self.onToast = onToast
    }

    private let tabs = ["Followers", "Following", "Verified", "Karma"]

    var body: some View {
        KruzCenteredFeedContainer(maxWidth: 700) {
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
                            Text("\(karmaCount)").font(.system(size: 32, weight: .heavy)).foregroundColor(palette.inkPrimary)
                            Text("Earned from Squads discussions & upvotes at \(campus)").font(.system(size: 13, weight: .semibold)).foregroundColor(palette.brand)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(18)
                        .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))
                    } else if loading {
                        ProgressView().padding(32)
                    } else if people.isEmpty {
                        Text("No \(activeTab.lowercased()) yet.")
                            .font(.system(size: 14))
                            .foregroundColor(palette.inkMuted)
                            .padding(32)
                    } else {
                        ForEach(people, id: \.handle) { person in
                            let isFol = followedHandles.contains(person.handle.lowercased()) || KruzFastCache.shared.isFollowing(person.handle)
                            HStack(spacing: 12) {
                                KruzAvatar(initials: String(person.name.prefix(2)), colorHex: 0x2E323B, avatarUrl: person.avatarUrl, size: 42, isSquare: person.isSquare)
                                VStack(alignment: .leading, spacing: 2) {
                                    HStack(spacing: 4) {
                                        Text(person.name).font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                        if person.verified { KruzVerifiedBadge(size: 12, isOrg: person.isOrg, isGov: person.isGov, palette: palette) }
                                    }
                                    Text("@\(person.handle)").font(.system(size: 12.5)).foregroundColor(palette.inkMuted)
                                }
                                Spacer()
                                Button {
                                    let norm = person.handle.lowercased()
                                    if isFol { followedHandles.remove(norm) } else { followedHandles.insert(norm) }
                                    KruzFastCache.shared.setFollowState(handle: norm, following: !isFol)
                                    Task { _ = await KruzBackendClient.shared.toggleFollow(handle: person.handle) }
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
        }
        .background(palette.bgCanvas)
        .task(id: activeTab) {
            guard activeTab != "Karma" && !handle.isEmpty else { return }
            loading = true
            let rows = await KruzBackendClient.shared.callRPCArray("list_profile_connections", body: [
                "p_handle": handle,
                "p_kind": activeTab.lowercased() == "following" ? "following" : "followers",
                "p_limit": 60,
            ])
            let parsed = rows.compactMap { r -> (String, String, String?, Bool, Bool, Bool, Bool)? in
                guard let h = r["handle"] as? String else { return nil }
                let n = (r["display_name"] as? String) ?? h
                let tier = SubscriptionTier.parse(r["account_tier"] as? String)
                if activeTab == "Verified" && !tier.isVerified { return nil }
                let shape = ((r["avatar_shape"] as? String) ?? (tier.isOrg ? "square" : "circle")).lowercased()
                return (n, h, r["avatar_url"] as? String, tier.isVerified, tier.isOrg, tier.isGov, tier.isOrg && shape == "square")
            }
            await MainActor.run {
                people = parsed
                loading = false
            }
        }
    }
}
