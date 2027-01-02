import SwiftUI

public struct KruzRootView: View {
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @Environment(\.scenePhase) private var scenePhase

    @State private var activeTab: KruzTab = .pulse
    @State private var themeMode: KruzThemeMode = .dark
    @State private var campus = DesignTokens.defaultCampus
    @State private var dataSaver = false
    @State private var isSquareAvatar = false

    @State private var showDrawer = false
    @State private var showProfile = false
    @State private var viewingProfileHandle: String? = nil
    @State private var showSettings = false
    @State private var showCompose = false
    @State private var composeInitialMode = "Post"
    @State private var quotedPostTarget: PulsePostItem? = nil
    @State private var showSearch = false
    @State private var searchInitialTab = 0
    @State private var showPremium = false
    @State private var showWallet = false
    @State private var walletInitialSection = "cash"
    @State private var showCreatorStudio = false
    @State private var showDraftsManager = false
    @State private var composeDraftTarget: PostDraftItem? = nil
    @State private var composeScheduledTarget: ScheduledPostItem? = nil
    @State private var showBookmarks = false
    @State private var showNotifications = false
    @State private var showCallsHub = false
    @State private var showCampusPicker = false
    @State private var campusQuery = ""
    @State private var campusCategory = "All"

    @State private var authStage: String? = KruzBackendClient.shared.isSignedIn ? nil : "welcome"
    @State private var oauthOnboardingSeed: KruzOAuthOnboardingSeed? = nil
    @State private var showSplash = false
    @State private var showColdLaunchSplash = true
    @State private var navBarHidden = false
    @State private var toastMsg: String? = nil
    @State private var toastTask: Task<Void, Never>? = nil

    // Hydrated Live State
    @State private var profile: KruzUserProfile = KruzUserProfile()
    @State private var posts: [PulsePostItem] = []
    @State private var threads: [SquadThreadItem] = []
    @State private var reels: [ReelCardItem] = []
    @State private var rankingSignals: KruzRankingSignals = KruzRankingSignals()
    @State private var rankingEpoch: Int = 0
    @State private var stories: [StoryUserGroup] = []
    @State private var selfStory: StoryUserGroup? = nil
    @State private var spaces: [SpaceItem] = []
    @State private var communities: [CommunityItem] = []
    @State private var chats: [ChatThreadItem] = []
    @State private var notifications: [NotificationItem] = []
    @State private var calls: [KruzCallItem] = []
    @State private var mutuals: [MutualFriendEntry] = []
    @State private var walletTxs: [WalletTransactionItem] = []
    @State private var monetizationStatus: MonetizationStatusModel = MonetizationStatusModel()
    @State private var marketAssets: [PostMarketAssetItem] = []
    @State private var bookmarkedComments: [BookmarkedCommentItem] = []
    @State private var notifPrefs: NotificationPrefs = NotificationPrefs()
    @State private var aiSwitches: [AiAgentSwitchItem] = KruzConfig.defaultAiSwitches
    @State private var drafts: [PostDraftItem] = []
    @State private var scheduledPosts: [ScheduledPostItem] = []
    @State private var postViewCounts: [String: Int] = [:]
    @State private var rootSize: CGSize = .zero

    @State private var kzBalance: Double = 0.0
    @State private var streakCount: Int = 0
    @State private var claimedToday: Bool = false
    @State private var ownerModeration: KruzAccountModerationModel? = nil
    @State private var showAchievements = false
    @State private var achievementsHandle = ""
    @State private var achievementsInitialSlug: String? = nil
    @State private var achievementsItems: [KruzAchievementItem] = []
    @State private var achievementsIsOwner = false

    // Active Overlays
    @State private var openPulsePostId: String? = nil
    @State private var openSquadPostId: String? = nil
    @State private var openPulseCommentId: String? = nil
    @State private var openSquadCommentId: String? = nil
    @State private var openReelId: String? = nil
    @State private var openReelComments: Bool = false
    @State private var openReelCommentId: String? = nil
    @State private var commentFocusNonce: Int = 0
    @State private var feedRepostedComments: [RepostedCommentItem] = []
    @State private var openChatThreadId: String? = nil
    @State private var chatRoomOpen = false

    @State private var storyViewerGroupIndex: Int? = nil
    @State private var showStoryComposer = false

    @State private var showCreateSpace = false
    @State private var activeSpace: SpaceItem? = nil
    @State private var showSpaceRoom = false
    @State private var replaySpace: SpaceItem? = nil
    @State private var spacePlaying = true
    @State private var spaceMuted = false

    @State private var activeMarketAsset: PostMarketAssetItem? = nil
    @State private var activePostAnalyticsId: String? = nil
    @State private var shareTarget: (title: String, url: String, preview: String, mediaItems: [(url: String, isVideo: Bool)])? = nil
    @State private var tipTarget: (creatorId: String, handle: String, postId: String?)? = nil
    @State private var repostedReelNotes: [String: String] = [:]

    @State private var activeCall: KruzCallItem? = nil
    @State private var activeCallMuted: Bool = false
    @State private var incomingCall: KruzCallItem? = nil
    @State private var activeVibeSession: VibeSessionModel? = nil
    @State private var activeVibeWhispers: [VibeMessageItem] = []

    @State private var realtimeService: KruzRealtimeService? = nil
    @State private var typingByConversation: [String: [TypingUserInfo]] = [:]
    @State private var lastTypingPushAt: [String: TimeInterval] = [:]

    public init() {}

    private var palette: KruzPalette { DesignTokens.palette(for: themeMode) }
    private var unreadChats: Int { chats.reduce(0) { $0 + $1.unread } }
    private var unreadNotifs: Int { notifications.filter { !$0.read }.count }
    private var isFullBleed: Bool { !showProfile && (activeTab == .vibe || activeTab == .reels) }
    private var isThreadOpen: Bool {
        !showProfile && (
            (activeTab == .pulse && openPulsePostId != nil) ||
            (activeTab == .squads && openSquadPostId != nil)
        )
    }
    private var drawerAllowed: Bool {
        authStage == nil &&
        !showProfile &&
        !isThreadOpen &&
        !showSearch &&
        !showCompose &&
        !showSettings &&
        (activeTab == .pulse || activeTab == .squads || (activeTab == .chat && !chatRoomOpen))
    }
    private var showTopBar: Bool { !showProfile && !isFullBleed && !isThreadOpen && activeTab != .chat }
    private var showBottomBar: Bool { !isThreadOpen && !(activeTab == .chat && chatRoomOpen) }

    private func setReelRepostState(reelId: String, active: Bool, note: String? = nil) {
        let wasActive = repostedReelNotes[reelId] != nil
        let prevNote = repostedReelNotes[reelId]
        let idxOpt = reels.firstIndex(where: { $0.id == reelId })
        let prevShares = idxOpt.map { reels[$0].shares } ?? 0

        if active {
            repostedReelNotes[reelId] = note ?? prevNote ?? ""
        } else {
            repostedReelNotes.removeValue(forKey: reelId)
        }
        if let idx = idxOpt {
            if active && !wasActive {
                reels[idx].shares = prevShares + 1
            } else if !active && wasActive {
                reels[idx].shares = max(0, prevShares - 1)
            }
        }

        guard reelId.count == 36 else { return }
        Task {
            let res = await KruzBackendClient.shared.setPostRepost(postId: reelId, active: active, note: note)
            await MainActor.run {
                if res.ok {
                    if res.active {
                        repostedReelNotes[reelId] = res.note
                    } else {
                        repostedReelNotes.removeValue(forKey: reelId)
                    }
                    if res.repostsCount >= 0, let i = reels.firstIndex(where: { $0.id == reelId }) {
                        reels[i].shares = max(0, res.repostsCount)
                    }
                } else {
                    if wasActive {
                        repostedReelNotes[reelId] = prevNote ?? ""
                    } else {
                        repostedReelNotes.removeValue(forKey: reelId)
                    }
                    if let i = reels.firstIndex(where: { $0.id == reelId }) {
                        reels[i].shares = prevShares
                    }
                    showToast("Could not update repost")
                }
            }
        }
    }

    private func showToast(_ msg: String) {
        let trimmed = msg.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        let clean = KruzErrorFormatter.friendly(trimmed, fallback: trimmed).trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return }
        toastTask?.cancel()
        withAnimation(.spring(response: 0.28, dampingFraction: 0.85)) {
            toastMsg = clean
        }
        toastTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            guard !Task.isCancelled else { return }
            withAnimation(.easeOut(duration: 0.18)) {
                toastMsg = nil
            }
        }
    }

    public var body: some View {
        let layoutMode = resolveKruzLayoutMode(
            width: rootSize.width,
            horizontalSizeClass: horizontalSizeClass,
            verticalSizeClass: verticalSizeClass
        )
        rootContent(layoutMode: layoutMode)
            .environment(\.kruzLayoutMode, layoutMode)
            .onGeometryChange(for: CGSize.self) { proxy in
                proxy.size
            } action: { newSize in
                if abs(rootSize.width - newSize.width) > 1 || abs(rootSize.height - newSize.height) > 1 {
                    rootSize = newSize
                }
            }
            .onOpenURL { url in
                handleIncomingURL(url)
            }
            .onChange(of: scenePhase) { _, newPhase in
                if newPhase == .background {
                    NotificationCenter.default.post(name: .kruzPauseBackgroundMedia, object: nil)
                }
            }
            .task {
                KruzMemoryManager.shared.configure()
                KruzPushManager.shared.configure()
                KruzPushManager.shared.onDeepLink = { target in
                    applyDeepLink(target)
                }
                KruzPushManager.shared.onSilentCallDismiss = { callId, _ in
                    if incomingCall?.id == callId { incomingCall = nil }
                    if activeCall?.id == callId { activeCall = nil }
                }
                KruzLiveActivityManager.shared.cleanupStaleActivities()
                if KruzBackendClient.shared.isSignedIn {
                    if let uid = KruzBackendClient.shared.currentUserId,
                       let snap = KruzFastCache.shared.loadSnapshotJSON(for: uid),
                       let handle = snap["handle"] as? String, !handle.isEmpty {
                        profile = KruzUserProfile(
                            id: uid,
                            handle: handle,
                            displayName: (snap["displayName"] as? String) ?? handle,
                            campus: (snap["campus"] as? String) ?? campus,
                            avatarUrl: snap["avatarUrl"] as? String
                        )
                    }
                    // Non-blocking boot: validate session, fetch fast initial feed page, and hydrate concurrently
                    async let validTask = KruzBackendClient.shared.validateSession()
                    async let feedPageTask = KruzBackendClient.shared.fetchFeedPage(kind: "pulse", tab: "for-you", campus: campus, limit: 30)
                    async let hydrateTask: Void = hydrateAndConnect()

                    let page = await feedPageTask
                    if !page.items.isEmpty && posts.isEmpty {
                        let parsed = page.items.map {
                            KruzSupabaseDataService.parsePulsePost($0, comments: [])
                        }
                        posts = KruzSupabaseDataService.assemblePulseThreads(parsed)
                        applySafetyFilters()
                    }
                    _ = await hydrateTask
                    let valid = await validTask
                    if !valid {
                        oauthOnboardingSeed = nil
                        authStage = "welcome"
                    } else if let st = await KruzBackendClient.shared.fetchMyOnboardingState(), !st.onboardingCompleted {
                        oauthOnboardingSeed = KruzOAuthOnboardingSeed(
                            provider: st.provider,
                            email: st.email,
                            fullName: st.displayName,
                            avatarUrl: st.avatarUrl,
                            handle: st.handle
                        )
                        authStage = "signup_1"
                    }
                }
            }
    }

    @ViewBuilder
    private func rootContent(layoutMode: KruzLayoutMode) -> some View {
        Group {
            if let curAuthStage = authStage {
                KruzOnboardingAuthView(
                    palette: palette,
                    stage: curAuthStage,
                    initialHub: campus,
                    oauthSeed: oauthOnboardingSeed,
                    onOAuthCallbackURL: { cbURL in
                        handleIncomingURL(cbURL)
                    },
                    onCancelOAuth: {
                        KruzBackendClient.shared.signOut()
                        oauthOnboardingSeed = nil
                        authStage = "welcome"
                    },
                    onComplete: { _, _, chosenHub, _, isNew in
                        oauthOnboardingSeed = nil
                        campus = chosenHub
                        openPulsePostId = nil
                        openSquadPostId = nil
                        showProfile = false
                        showSearch = false
                        showCompose = false
                        showSettings = false
                        showDrawer = false
                        activeTab = .pulse
                        if isNew { showSplash = true }
                        authStage = nil
                        Task {
                            _ = await KruzBackendClient.shared.registerLoginSession(isNewLogin: true)
                            await hydrateAndConnect()
                            if isNew, let sig = await KruzBackendClient.shared.fetchMyRankingSignals() {
                                if !sig.interests.isEmpty {
                                    _ = await KruzBackendClient.shared.seedOnboardingInterestSignals(sig.interests)
                                }
                                await MainActor.run {
                                    rankingSignals = sig
                                    rankingEpoch += 1
                                }
                            }
                        }
                    }
                )
            } else {
                HStack(spacing: 0) {
                    if layoutMode.isTabletOrWide {
                        let activeDestination: String = showProfile ? "profile"
                            : showSearch ? "explore"
                            : showNotifications ? "notifications"
                            : showCallsHub ? "calls"
                            : showSpaceRoom ? "spaces"
                            : showWallet ? "wallet"
                            : showCreatorStudio ? "creator_studio"
                            : activeMarketAsset != nil ? "post_market"
                            : showDraftsManager ? "drafts"
                            : showBookmarks ? "bookmarks"
                            : showPremium ? "premium"
                            : showSettings ? "settings"
                            : ""
                        KruzAdaptiveNavigationRail(
                            palette: palette,
                            mode: layoutMode,
                            activeTab: $activeTab,
                            userName: profile.displayName,
                            userHandle: profile.handle,
                            userAvatarUrl: profile.avatarUrl,
                            isSquareAvatar: isSquareAvatar,
                            campus: campus,
                            unreadChats: unreadChats,
                            unreadNotifs: unreadNotifs,
                            draftsCount: drafts.count + scheduledPosts.count,
                            kzBalance: kzBalance,
                            activeDestination: activeDestination,
                            onOpenSpaces: {
                                showProfile = false
                                viewingProfileHandle = nil
                                activeTab = .pulse
                                if let live = spaces.first(where: { $0.status == "live" }) {
                                    activeSpace = live
                                    showSpaceRoom = true
                                } else {
                                    showCreateSpace = true
                                }
                            },
                            onSelectTab: { tab in
                                showProfile = false
                                viewingProfileHandle = nil
                                openPulsePostId = nil
                                openSquadPostId = nil
                                chatRoomOpen = false
                                activeTab = tab
                            },
                            onCompose: {
                                composeDraftTarget = nil
                                composeScheduledTarget = nil
                                composeInitialMode = activeTab == .squads ? "Squad" : (activeTab == .reels ? "Reel" : "Post")
                                showCompose = true
                            },
                            onOpenSearch: { searchInitialTab = 0; showSearch = true },
                            onOpenNotifications: { showNotifications = true },
                            onOpenCalls: { showCallsHub = true },
                            onOpenWallet: { walletInitialSection = "cash"; showWallet = true },
                            onOpenBookmarks: { showBookmarks = true },
                            onOpenDraftsScheduled: { showDraftsManager = true },
                            onOpenCreatorStudio: { showCreatorStudio = true },
                            onOpenPremium: { showPremium = true },
                            onOpenPostMarket: {
                                if let first = marketAssets.first { activeMarketAsset = first }
                                else { showCreatorStudio = true }
                            },
                            onOpenProfile: {
                                viewingProfileHandle = nil
                                showProfile = true
                            },
                            onOpenSettings: { showSettings = true },
                            onOpenCampusPicker: { showCampusPicker = true }
                        )
                    }

                    ZStack(alignment: .leading) {
                        ZStack(alignment: .bottom) {
                            VStack(spacing: 0) {
                                if showTopBar && !layoutMode.isTabletOrWide {
                                    TopHeaderBar(
                                        palette: palette,
                                        activeTab: activeTab,
                                        userName: profile.displayName,
                                        userAvatarUrl: profile.avatarUrl,
                                        isSquareAvatar: isSquareAvatar,
                                        unreadNotifs: unreadNotifs,
                                        onOpenDrawer: { withAnimation(.easeOut(duration: 0.18)) { showDrawer = true } },
                                        onCompose: {
                                            composeInitialMode = activeTab == .squads ? "Squad" : "Post"
                                            showCompose = true
                                        },
                                        onSearch: { searchInitialTab = 0; showSearch = true },
                                        onRightAction: {
                                            if activeTab == .pulse {
                                                showNotifications = true
                                            } else if activeTab == .squads {
                                                searchInitialTab = 3
                                                showSearch = true
                                            }
                                        }
                                    )
                                }
                                mainTabCanvas
                                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                            }
                            .background(palette.bgCanvas)

                            if let space = activeSpace, !showSpaceRoom, !isThreadOpen, !chatRoomOpen {
                                SpaceMiniPlayer(
                                    palette: palette,
                                    space: space,
                                    isPlaying: spacePlaying,
                                    onTogglePlay: { spacePlaying.toggle() },
                                    onOpen: { showSpaceRoom = true },
                                    onClose: {
                                        KruzLiveActivityManager.shared.endSpace(spaceId: space.id)
                                        activeSpace = nil
                                    }
                                )
                                .frame(maxWidth: layoutMode.isTabletOrWide ? 660 : .infinity)
                                .padding(.bottom, (!layoutMode.isTabletOrWide && showBottomBar && !navBarHidden) ? (DesignTokens.bottomBarHeight + 8) : 12)
                            }

                            if !layoutMode.isTabletOrWide && showBottomBar {
                                BottomTabBar(
                                    palette: palette,
                                    activeTab: $activeTab,
                                    unreadMessages: unreadChats,
                                    onSelectTab: { tab in
                                        showProfile = false
                                        viewingProfileHandle = nil
                                        openPulsePostId = nil
                                        openSquadPostId = nil
                                        chatRoomOpen = false
                                        withAnimation(.easeOut(duration: 0.2)) { navBarHidden = false }
                                        activeTab = tab
                                        if !drawerAllowed { showDrawer = false }
                                    }
                                )
                                .offset(y: navBarHidden ? 110 : 0)
                            }
                        }
                        .simultaneousGesture(
                            DragGesture(minimumDistance: 20, coordinateSpace: .local)
                                .onEnded { value in
                                    if !layoutMode.isTabletOrWide && drawerAllowed && !showDrawer &&
                                        value.startLocation.x <= 28 &&
                                        value.translation.width >= 56 &&
                                        abs(value.translation.height) < 40 {
                                        withAnimation(.easeOut(duration: 0.18)) { showDrawer = true }
                                    }
                                }
                        )

                        if !layoutMode.isTabletOrWide && showDrawer && drawerAllowed {
                            drawerOverlay
                        }
                    }
                }
                .overlay {
                    if let gIdx = storyViewerGroupIndex {
                        storyViewerOverlay(groupIndex: gIdx)
                    }
                }
                .overlay {
                    if let inc = incomingCall {
                        IncomingCallOverlay(
                            call: inc,
                            currentUserId: KruzBackendClient.shared.currentUserId ?? "",
                            onAccept: {
                                incomingCall = nil
                                activeCallMuted = false
                                activeCall = inc
                                Task { _ = await KruzBackendClient.shared.respondToCall(callId: inc.id, action: "join") }
                            },
                            onDecline: {
                                incomingCall = nil
                                Task { _ = await KruzBackendClient.shared.respondToCall(callId: inc.id, action: "decline") }
                            }
                        )
                    }
                }
                .overlay {
                    if let call = activeCall {
                        ActiveCallOverlay(
                            call: call,
                            friends: mutuals,
                            currentUserId: KruzBackendClient.shared.currentUserId ?? "",
                            displayName: profile.displayName,
                            muted: $activeCallMuted,
                            onInviteFriend: { fid in
                                Task { _ = await KruzBackendClient.shared.inviteToCall(callId: call.id, inviteeId: fid) }
                            },
                            onEndOrLeave: {
                                activeCall = nil
                                activeCallMuted = false
                                Task { _ = await KruzBackendClient.shared.respondToCall(callId: call.id, action: "end") }
                            },
                            onToast: showToast
                        )
                    }
                }
                .fullScreenCover(isPresented: $showSearch) {
                    SearchView(
                        palette: palette,
                        posts: posts,
                        reels: reels,
                        squads: threads,
                        initialTab: searchInitialTab,
                        onOpenPost: { id in showSearch = false; activeTab = .pulse; openPulsePostId = id },
                        onOpenReel: { showSearch = false; activeTab = .reels },
                        onOpenSquad: { id in showSearch = false; activeTab = .squads; openSquadPostId = id },
                        onOpenProfile: { h in showSearch = false; openProfileFor(handle: h) },
                        onClose: { showSearch = false }
                    )
                }
                .fullScreenCover(isPresented: $showCompose) {
                    ComposeView(
                        palette: palette,
                        campus: campus,
                        initialMode: composeInitialMode,
                        communities: communities,
                        quotedPost: quotedPostTarget,
                        userHandle: profile.handle,
                        userAvatarUrl: profile.avatarUrl,
                        isSelfSquare: isSquareAvatar,
                        drafts: $drafts,
                        scheduledPosts: $scheduledPosts,
                        editingDraft: composeDraftTarget,
                        editingScheduledPost: composeScheduledTarget,
                        draftRemindersEnabled: notifPrefs.draftReminders,
                        onPublished: {
                            quotedPostTarget = nil
                            composeDraftTarget = nil
                            composeScheduledTarget = nil
                            Task { await refreshHydration() }
                        },
                        onOpenCreateSpace: { showCreateSpace = true },
                        onToast: showToast
                    )
                }
                .fullScreenCover(isPresented: $showNotifications) {
                    NotificationsView(
                        palette: palette,
                        notifications: $notifications,
                        onSelectNotification: { item in
                            showNotifications = false
                            handleNotificationSelection(item)
                        },
                        onOpenProfile: { handle in
                            showNotifications = false
                            openProfileFor(handle: handle)
                        },
                        onConfirmLoginSession: { sid in
                            Task {
                                let ok = await KruzBackendClient.shared.confirmLoginSession(sessionId: sid)
                                if ok {
                                    await MainActor.run {
                                        for i in notifications.indices where notifications[i].loginSessionId == sid {
                                            notifications[i].loginVerifiedByUser = true
                                            notifications[i].loginResolvedStatus = "verified"
                                        }
                                        showToast("Marked as you")
                                    }
                                }
                            }
                        },
                        onRevokeLoginSession: { sid in
                            Task {
                                let ok = await KruzBackendClient.shared.revokeDeviceSession(sessionId: sid)
                                if ok {
                                    await MainActor.run {
                                        for i in notifications.indices where notifications[i].loginSessionId == sid {
                                            notifications[i].loginResolvedStatus = "revoked"
                                        }
                                        showToast("Device signed out")
                                    }
                                }
                            }
                        },
                        onOpenDevicesSettings: {
                            showNotifications = false
                            showSettings = true
                        },
                        onOpenSettings: {
                            showNotifications = false
                            showSettings = true
                        },
                        onBack: { showNotifications = false }
                    )
                }
                .fullScreenCover(isPresented: $showAchievements) {
                    AchievementsView(
                        palette: palette,
                        handle: achievementsHandle.isEmpty ? profile.handle : achievementsHandle,
                        items: achievementsItems,
                        isOwner: achievementsIsOwner,
                        initialSlug: achievementsInitialSlug,
                        onTogglePin: { slug in
                            guard let idx = achievementsItems.firstIndex(where: { $0.slug == slug }),
                                  achievementsItems[idx].unlocked else { return }
                            let pinnedCount = achievementsItems.filter { $0.isPinned }.count
                            if !achievementsItems[idx].isPinned && pinnedCount >= 4 {
                                showToast("You can pin up to 4 achievements on your profile.")
                                return
                            }
                            let nextPin = !achievementsItems[idx].isPinned
                            achievementsItems[idx].isPinned = nextPin
                            Task {
                                let res = await KruzBackendClient.shared.togglePinAchievement(slug: slug)
                                await MainActor.run {
                                    if !res.ok {
                                        if let rIdx = achievementsItems.firstIndex(where: { $0.slug == slug }) {
                                            achievementsItems[rIdx].isPinned = !nextPin
                                        }
                                        showToast(res.error ?? "Could not update pinned achievement.")
                                    }
                                }
                                if res.ok, let sum = await KruzBackendClient.shared.fetchAchievementsSummary(handle: achievementsHandle) {
                                    KruzFastCache.shared.store(achievementsSummary: sum, for: achievementsHandle)
                                }
                            }
                        },
                        onShareBadge: { badge in
                            let clean = achievementsHandle.replacingOccurrences(of: "@", with: "")
                            let url = "https://app.kruzsocial.xyz/u/\(clean)/achievements/\(badge.slug)"
                            let text = badge.unlocked
                                ? "Earned \"\(badge.name)\" on Kruz! \(url)"
                                : "Check out the \"\(badge.name)\" achievement on Kruz: \(url)"
                            shareTarget = (badge.name, url, text, [])
                        },
                        onBack: { showAchievements = false }
                    )
                }
                .fullScreenCover(isPresented: $showBookmarks) {
                    BookmarksView(
                        palette: palette,
                        posts: $posts,
                        squads: $threads,
                        reels: $reels,
                        savedComments: $bookmarkedComments,
                        userHandle: profile.handle,
                        onOpenPulsePost: { id in showBookmarks = false; activeTab = .pulse; openPulseCommentId = nil; openPulsePostId = id },
                        onOpenSquadPost: { id in showBookmarks = false; activeTab = .squads; openSquadCommentId = nil; openSquadPostId = id },
                        onOpenReels: { showBookmarks = false; activeTab = .reels },
                        onOpenCommentPost: { kind, postId, commentId in
                            showBookmarks = false
                            openContentTarget(postId: postId, commentId: commentId, postKind: kind, communitySlug: nil)
                        },
                        onOpenProfile: { h in showBookmarks = false; openProfileFor(handle: h) },
                        onBack: { showBookmarks = false },
                        onToast: showToast
                    )
                }
                .fullScreenCover(isPresented: $showCallsHub) {
                    CallsHubView(
                        palette: palette,
                        calls: calls,
                        friends: mutuals,
                        onStartCall: { type, title, friendIds, schedDate in
                            startCall(type: type, title: title, inviteeIds: friendIds, scheduledFor: schedDate, conversationId: nil)
                        },
                        onJoinByCode: { code in joinCallByCode(code) },
                        onRejoinCall: { c in
                            showCallsHub = false
                            activeCallMuted = false
                            activeCall = c
                            Task { _ = await KruzBackendClient.shared.respondToCall(callId: c.id, action: "join") }
                        },
                        onCancelScheduledCall: { c in
                            let uid = KruzBackendClient.shared.currentUserId ?? ""
                            guard !uid.isEmpty && c.hostId == uid else {
                                showToast("Only the host can cancel a scheduled call")
                                return
                            }
                            calls.removeAll { $0.id == c.id }
                            Task { _ = await KruzBackendClient.shared.respondToCall(callId: c.id, action: "end") }
                            showToast("Scheduled call cancelled")
                        },
                        onBack: { showCallsHub = false }
                    )
                }
                .sheet(isPresented: $showPremium) {
                    PremiumView(
                        palette: palette,
                        currentTier: $profile.tier,
                        availableWalletKobo: monetizationStatus.availableKobo,
                        hasWalletPin: monetizationStatus.hasPin,
                        campus: campus,
                        onNeedPin: {
                            showPremium = false
                            walletInitialSection = "cash"
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                                showWallet = true
                            }
                        },
                        onRefreshMonetization: { Task { await refreshHydration() } },
                        onToast: showToast
                    )
                }
                .sheet(isPresented: $showWallet) {
                    WalletView(
                        palette: palette,
                        section: walletInitialSection,
                        kzBalance: $kzBalance,
                        lifetimeEarnedKz: profile.lifetimeEarnedKz,
                        streakCount: $streakCount,
                        claimedToday: $claimedToday,
                        positions: marketAssets,
                        kzTransactions: walletTxs,
                        monetizationStatus: $monetizationStatus,
                        onRefreshMonetization: { Task { await refreshHydration() } },
                        onOpenPostMarket: {
                            showWallet = false
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                                if let first = marketAssets.first { activeMarketAsset = first }
                                else { showCreatorStudio = true }
                            }
                        },
                        onOpenPremium: {
                            showWallet = false
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                                showPremium = true
                            }
                        },
                        onOpenAsset: { aid in
                            if let found = marketAssets.first(where: { $0.id == aid }) {
                                showWallet = false
                                DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                                    activeMarketAsset = found
                                }
                            }
                        },
                        onToast: showToast
                    )
                }
                .sheet(isPresented: $showCreatorStudio) {
                    CreatorStudioView(
                        palette: palette,
                        currentTier: profile.tier,
                        currentProfile: profile,
                        posts: posts.filter { $0.handle == profile.handle },
                        squads: threads,
                        communities: communities,
                        reels: reels,
                        followersCount: profile.followersCount,
                        marketAssets: $marketAssets,
                        kzBalance: $kzBalance,
                        drafts: $drafts,
                        scheduledPosts: $scheduledPosts,
                        draftRemindersEnabled: notifPrefs.draftReminders,
                        monetizationStatus: monetizationStatus,
                        onOpenWallet: {
                            showCreatorStudio = false
                            walletInitialSection = "cash"
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                                showWallet = true
                            }
                        },
                        onOpenPremium: {
                            showCreatorStudio = false
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                                showPremium = true
                            }
                        },
                        onOpenMarketAsset: { asset in
                            showCreatorStudio = false
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                                activeMarketAsset = asset
                            }
                        },
                        onEditDraft: { draft in
                            composeDraftTarget = draft
                            composeScheduledTarget = nil
                            showCompose = true
                        },
                        onEditScheduled: { sched in
                            composeScheduledTarget = sched
                            composeDraftTarget = nil
                            showCompose = true
                        },
                        onOpenPostAnalytics: { pid in
                            showCreatorStudio = false
                            activePostAnalyticsId = pid
                        },
                        onRefreshHydration: { Task { await refreshHydration() } },
                        onToast: showToast
                    )
                }
                .fullScreenCover(isPresented: $showDraftsManager) {
                    NavigationStack {
                        DraftsScheduledView(
                            palette: palette,
                            drafts: $drafts,
                            scheduledPosts: $scheduledPosts,
                            draftRemindersEnabled: notifPrefs.draftReminders,
                            currentProfile: profile,
                            communities: communities,
                            onEditDraft: { draft in
                                showDraftsManager = false
                                composeDraftTarget = draft
                                composeScheduledTarget = nil
                                showCompose = true
                            },
                            onEditScheduled: { sched in
                                showDraftsManager = false
                                composeScheduledTarget = sched
                                composeDraftTarget = nil
                                showCompose = true
                            },
                            onRefresh: { Task { await refreshHydration() } },
                            onToast: showToast
                        )
                        .navigationTitle("Drafts & Scheduled")
                        .navigationBarTitleDisplayMode(.inline)
                        .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { showDraftsManager = false } } }
                    }
                }
                .fullScreenCover(item: $activeMarketAsset) { asset in
                    let rawPid = asset.id.replacingOccurrences(of: "pm-", with: "")
                    let pPost = posts.first(where: { $0.id == rawPid })
                    let sPost = threads.first(where: { $0.id == rawPid })
                    let rItem = reels.first(where: { $0.id == rawPid })
                    PostMarketSheet(
                        palette: palette,
                        asset: asset,
                        kzBalance: $kzBalance,
                        pulsePost: pPost,
                        squadPost: sPost,
                        reelItem: rItem,
                        currentUserHandle: profile.handle,
                        onOpenPost: { pid, kind in
                            activeMarketAsset = nil
                            if kind == "squad" {
                                activeTab = .squads
                                openSquadPostId = pid
                            } else if kind == "reel" {
                                activeTab = .reels
                            } else {
                                activeTab = .pulse
                                openPulsePostId = pid
                            }
                        },
                        onTradeSuccess: { sup, owned, newBal in
                            kzBalance = newBal
                            if let idx = marketAssets.firstIndex(where: { $0.id == asset.id }) {
                                marketAssets[idx].sharesSupply = sup
                                marketAssets[idx].ownedShares = owned
                            }
                        },
                        onToast: showToast
                    )
                }
                .sheet(isPresented: Binding(
                    get: { activePostAnalyticsId != nil },
                    set: { if !$0 { activePostAnalyticsId = nil } }
                )) {
                    if let pid = activePostAnalyticsId {
                        PostAnalyticsView(
                            palette: palette,
                            postId: pid,
                            onOpenPost: { targetId, kind in
                                activePostAnalyticsId = nil
                                showProfile = false
                                if kind == "squad" {
                                    activeTab = .squads
                                    openSquadPostId = targetId
                                } else if kind == "reel" {
                                    openReelId = targetId
                                    activeTab = .reels
                                } else {
                                    activeTab = .pulse
                                    openPulsePostId = targetId
                                }
                            }
                        )
                    }
                }
                .sheet(isPresented: $showStoryComposer) {
                    KruzStoryComposerView(
                        palette: palette,
                        campus: campus,
                        onPublished: { Task { await refreshHydration() } },
                        onToast: showToast
                    )
                }
                .sheet(isPresented: $showCreateSpace) {
                    KruzCreateSpaceSheet(
                        palette: palette,
                        campus: campus,
                        onCreated: { sp in
                            if let sp {
                                spaces.insert(sp, at: 0)
                                if sp.status == "live" {
                                    activeSpace = sp
                                    showSpaceRoom = true
                                }
                            }
                            Task { await refreshHydration() }
                        },
                        onToast: showToast
                    )
                }
                .sheet(isPresented: $showSpaceRoom) {
                    if let sp = activeSpace {
                        KruzSpaceRoomSheet(
                            palette: palette,
                            space: Binding(
                                get: { activeSpace ?? sp },
                                set: { activeSpace = $0 }
                            ),
                            muted: $spaceMuted,
                            currentUserId: KruzBackendClient.shared.currentUserId ?? "",
                            displayName: profile.displayName,
                            onEndOrLeave: {
                                activeSpace = nil
                                showSpaceRoom = false
                                spaceMuted = false
                                Task { await refreshHydration() }
                            },
                            onToast: showToast
                        )
                    }
                }
                .sheet(item: $replaySpace) { sp in
                    KruzSpaceReplaySheet(palette: palette, space: sp)
                }
                .sheet(isPresented: $showCampusPicker) {
                    campusPickerSheet
                }
                .sheet(isPresented: $showSettings) {
                    SettingsPrivacyView(
                        palette: palette,
                        campus: campus,
                        profile: profile,
                        userEmail: KruzBackendClient.shared.currentEmail ?? "",
                        themeMode: $themeMode,
                        dataSaver: $dataSaver,
                        isSquareAvatar: $isSquareAvatar,
                        aiSwitches: $aiSwitches,
                        notifPrefs: $notifPrefs,
                        onOpenPremium: { showPremium = true },
                        onSwitchAccount: { acc in
                            if KruzBackendClient.shared.switchAccount(userId: acc.userId) {
                                Task { await hydrateAndConnect() }
                                showToast("Switched to @\(acc.handle)")
                            }
                        },
                        onLogout: {
                            Task { await KruzBackendClient.shared.unregisterPushTokenForCurrentUser() }
                            realtimeService?.stop()
                            realtimeService = nil
                            ownerModeration = nil
                            KruzBackendClient.shared.signOut()
                            showProfile = false
                            showDrawer = false
                            authStage = "welcome"
                        },
                        onToast: showToast
                    )
                }
                .sheet(isPresented: Binding(get: { shareTarget != nil }, set: { if !$0 { shareTarget = nil } })) {
                    if let st = shareTarget {
                        let dlLabel: String? = st.mediaItems.isEmpty
                            ? nil
                            : (st.mediaItems.count > 1
                                ? "Save all (\(st.mediaItems.count))"
                                : (st.mediaItems[0].isVideo ? "Save video" : "Save photo"))
                        KruzShareSheet(
                            palette: palette,
                            title: st.title,
                            shareURL: st.url,
                            previewText: st.preview,
                            chats: chats,
                            onSendToChat: { cid in
                                Task { _ = await KruzBackendClient.shared.sendMessage(conversationId: cid, body: "\(st.preview)\n\(st.url)") }
                            },
                            downloadLabel: dlLabel,
                            onDownloadMedia: st.mediaItems.isEmpty ? nil : {
                                let items = st.mediaItems
                                showToast(items.count > 1 ? "Saving \(items.count) items..." : (items[0].isVideo ? "Saving video..." : "Saving photo..."))
                                Task {
                                    let res = await KruzMediaDownloader.saveMediaBatch(items)
                                    await MainActor.run { showToast(res.message) }
                                }
                            },
                            onToast: showToast
                        )
                    }
                }
                .sheet(isPresented: Binding(get: { tipTarget != nil }, set: { if !$0 { tipTarget = nil } })) {
                    if let tt = tipTarget {
                        TipCreatorSheet(
                            palette: palette,
                            creatorId: tt.creatorId,
                            creatorHandle: tt.handle,
                            postId: tt.postId,
                            onSuccess: { Task { await refreshHydration() } },
                            onToast: showToast
                        )
                    }
                }
                .overlay {
                    if showSplash {
                        KruzSplashOverlayView(palette: palette) { showSplash = false }
                    }
                }
                .overlay {
                    if KruzBackendClient.shared.isSignedIn, let mod = ownerModeration, mod.isSuspended {
                        KruzSuspendedAccountGateView(
                            palette: palette,
                            handle: profile.handle.isEmpty ? "kruz_user" : profile.handle,
                            moderation: mod,
                            onSubmitAppeal: { msg, cb in
                                Task {
                                    let res = await KruzBackendClient.shared.submitAccountAppeal(message: msg)
                                    await MainActor.run {
                                        if res.ok, let app = res.appeal {
                                            ownerModeration?.latestAppeal = app
                                            showToast("Appeal submitted")
                                        }
                                        cb(res.ok, res.error)
                                    }
                                }
                            },
                            onSignOut: {
                                realtimeService?.stop()
                                realtimeService = nil
                                ownerModeration = nil
                                KruzBackendClient.shared.signOut()
                                showProfile = false
                                showDrawer = false
                                authStage = "welcome"
                            }
                        )
                    }
                }
            }
        }
        .overlay(alignment: .bottom) {
            if let msg = toastMsg, !msg.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                toastBanner(msg: msg, layoutMode: layoutMode, isAuthVisible: authStage != nil)
            }
        }
        .overlay {
            if showColdLaunchSplash {
                KruzSplashOverlay(palette: palette) { showColdLaunchSplash = false }
            }
        }
    }

    @ViewBuilder
    private var mainTabCanvas: some View {
        if showProfile {
            let target = viewingProfileHandle ?? profile.handle
            ProfileView(
                palette: palette,
                campus: campus,
                userProfile: profile,
                targetHandle: viewingProfileHandle,
                isSelf: viewingProfileHandle == nil || viewingProfileHandle?.caseInsensitiveCompare(profile.handle) == .orderedSame,
                posts: posts.filter { !target.isEmpty && $0.handle.caseInsensitiveCompare(target) == .orderedSame },
                reels: reels.filter { !target.isEmpty && $0.creatorHandle.caseInsensitiveCompare(target) == .orderedSame },
                allReels: reels,
                repostedReelNotes: repostedReelNotes,
                marketAssets: marketAssets,
                onBack: {
                    navBarHidden = false
                    showProfile = false
                    viewingProfileHandle = nil
                },
                onOpenPremium: { showPremium = true },
                onOpenAchievements: { h, slug in
                    let clean = h.replacingOccurrences(of: "@", with: "")
                    achievementsHandle = clean.isEmpty ? profile.handle : clean
                    achievementsInitialSlug = slug
                    achievementsIsOwner = !profile.handle.isEmpty && achievementsHandle.caseInsensitiveCompare(profile.handle) == .orderedSame
                    showAchievements = true
                    Task {
                        let res = await KruzBackendClient.shared.fetchProfileAchievements(handle: achievementsHandle)
                        await MainActor.run {
                            achievementsIsOwner = res.isOwner || achievementsIsOwner
                            achievementsItems = res.items
                        }
                    }
                },
                onOpenBookmarks: { showBookmarks = true },
                onOpenCommentTarget: { postId, commentId, postKind, commSlug in
                    showProfile = false
                    openContentTarget(postId: postId, commentId: commentId, postKind: postKind, communitySlug: commSlug)
                },
                onOpenReel: { rid in
                    showProfile = false
                    openReelId = rid
                    activeTab = .reels
                },
                onOpenPostAnalytics: { pid in
                    activePostAnalyticsId = pid
                },
                onOpenMarketAsset: { activeMarketAsset = $0 },
                onOpenDmWithUser: { cid in
                    showProfile = false
                    activeTab = .chat
                    openChatThreadId = cid
                },
                onProfileUpdated: { Task { await refreshHydration() } },
                onNavScroll: { hidden in
                    withAnimation(.timingCurve(0.22, 1, 0.36, 1, duration: 0.24)) { navBarHidden = hidden }
                },
                ownerModeration: (viewingProfileHandle == nil || viewingProfileHandle?.caseInsensitiveCompare(profile.handle) == .orderedSame) ? ownerModeration : nil,
                onToast: showToast
            )
        } else {
            switch activeTab {
            case .pulse:
                PulseFeedView(
                    palette: palette,
                    posts: $posts,
                    stories: $stories,
                    selfStory: selfStory,
                    spaces: spaces,
                    marketAssets: marketAssets,
                    viewCountOverrides: postViewCounts,
                    campus: campus,
                    userHandle: profile.handle,
                    userAvatarUrl: profile.avatarUrl,
                    isSelfSquare: isSquareAvatar,
                    openPostId: $openPulsePostId,
                    initialFocusedReplyId: openPulseCommentId,
                    focusCommentNonce: commentFocusNonce,
                    repostedComments: feedRepostedComments,
                    rankingSignals: rankingSignals,
                    rankingEpoch: rankingEpoch,
                    onOpenRepostedComment: { rc in
                        openContentTarget(postId: rc.parentPostId, commentId: rc.id, postKind: rc.parentPostKind, communitySlug: rc.parentCommunitySlug)
                    },
                    onOpenQuotedPost: { q in
                        let pid = (q.parentPostId?.isEmpty == false ? q.parentPostId : nil) ?? q.id
                        let cid = (q.isComment && q.parentPostId?.isEmpty == false) ? q.id : nil
                        openContentTarget(postId: pid, commentId: cid, postKind: q.parentPostKind, communitySlug: q.parentCommunitySlug)
                    },
                    onOpenProfile: { openProfileFor(handle: $0) },
                    onOpenPostAnalytics: { activePostAnalyticsId = $0 },
                    onOpenPostMarket: { p in
                        let resolvedTier: SubscriptionTier = p.isGov ? .govSchool : p.isOrg ? .orgStarter : p.verified ? .premium : .free
                        let media = p.effectiveMedia
                        if let existing = marketAssets.first(where: { $0.id == "pm-\(p.id)" }) {
                            var refreshed = existing
                            refreshed.mediaItems = media
                            refreshed.mediaUrl = media.first?.url
                            refreshed.thumbnailUrl = media.first?.thumbnailUrl
                            refreshed.mediaCount = media.count
                            refreshed.isVideo = media.first?.isVideo ?? false
                            refreshed.affiliatedOrg = p.affiliatedOrg
                            refreshed.affiliatedOrgAvatarUrl = p.affiliatedOrgAvatarUrl
                            refreshed.postKind = "pulse"
                            activeMarketAsset = refreshed
                        } else {
                            let newAsset = PostMarketAssetItem(
                                id: "pm-\(p.id)",
                                ticker: p.cashtag?.symbol.replacingOccurrences(of: "$", with: "") ?? "\(p.handle.prefix(6).uppercased())",
                                postSnippet: p.body,
                                authorName: p.authorName,
                                authorHandle: p.handle,
                                authorInitials: p.initials,
                                authorAvatarUrl: p.avatarUrl,
                                authorIsSquare: p.isSquareAvatar,
                                authorColorHex: p.accentHex,
                                authorTier: resolvedTier,
                                affiliatedOrg: p.affiliatedOrg,
                                affiliatedOrgAvatarUrl: p.affiliatedOrgAvatarUrl,
                                campus: p.campus,
                                sharesSupply: 1,
                                heatScore: p.likes + p.reposts,
                                ageHours: 1,
                                change24hPct: 0,
                                volumeKz: 0,
                                holders: 1,
                                ownedShares: 0,
                                avgEntryKz: 0,
                                sparkline: [0.4, 0.5, 0.6],
                                views: p.views,
                                category: "early",
                                mediaUrl: media.first?.url,
                                mediaItems: media,
                                thumbnailUrl: media.first?.thumbnailUrl,
                                mediaCount: media.count,
                                isVideo: media.first?.isVideo ?? false,
                                postKind: "pulse"
                            )
                            activeMarketAsset = newAsset
                        }
                    },
                    onOpenStory: { idx in storyViewerGroupIndex = idx },
                    onOpenStoryComposer: { showStoryComposer = true },
                    onOpenSpace: { sp in
                        activeSpace = sp
                        showSpaceRoom = true
                    },
                    onOpenSpaceReplay: { sp in replaySpace = sp },
                    onOpenCreateSpace: { showCreateSpace = true },
                    onQuotePost: { p in
                        quotedPostTarget = p
                        composeInitialMode = "Post"
                        showCompose = true
                    },
                    onSharePost: { p in
                        let dlItems = p.effectiveMedia.compactMap { m -> (url: String, isVideo: Bool)? in
                            guard let u = m.url, !u.isEmpty else { return nil }
                            return (u, m.isVideo)
                        }
                        shareTarget = ("Share Post", KruzBackendClient.shared.postShareURL(p.id), "\(p.authorName): \(p.body)", dlItems)
                    },
                    onUnlockSubscriber: { p in openProfileFor(handle: p.handle) },
                    onRefreshFeed: { Task { await refreshHydration() } },
                    onToast: showToast
                )
            case .squads:
                SquadsView(
                    palette: palette,
                    threads: $threads,
                    communitiesList: $communities,
                    openPostId: $openSquadPostId,
                    initialFocusCommentId: openSquadCommentId,
                    focusCommentNonce: commentFocusNonce,
                    rankingSignals: rankingSignals,
                    rankingEpoch: rankingEpoch,
                    campus: campus,
                    onOpenProfile: { openProfileFor(handle: $0) },
                    onOpenPostMarket: { sq in
                        let resolvedTier: SubscriptionTier = sq.anonymousMask ? .free : (sq.authorIsGov ? .govSchool : sq.authorIsOrg ? .orgStarter : sq.authorVerified ? .premium : .free)
                        let cleanHandle = sq.author.replacingOccurrences(of: "u/", with: "").replacingOccurrences(of: "@", with: "")
                        let media = sq.effectiveMedia
                        let snippet = sq.body.isEmpty ? sq.title : "\(sq.title)\n\(sq.body)"
                        if let existing = marketAssets.first(where: { $0.id == "pm-\(sq.id)" }) {
                            var refreshed = existing
                            refreshed.mediaItems = media
                            refreshed.mediaUrl = media.first?.url
                            refreshed.thumbnailUrl = media.first?.thumbnailUrl
                            refreshed.mediaCount = media.count
                            refreshed.isVideo = media.first?.isVideo ?? false
                            refreshed.postKind = "squad"
                            activeMarketAsset = refreshed
                        } else {
                            activeMarketAsset = PostMarketAssetItem(
                                id: "pm-\(sq.id)",
                                ticker: String(cleanHandle.prefix(6)).uppercased(),
                                postSnippet: snippet,
                                authorName: sq.anonymousMask ? "Anonymous" : cleanHandle,
                                authorHandle: sq.anonymousMask ? "anonymous" : cleanHandle,
                                authorInitials: sq.anonymousMask ? "AN" : String(cleanHandle.prefix(2)).uppercased(),
                                authorAvatarUrl: sq.anonymousMask ? nil : sq.authorAvatarUrl,
                                authorIsSquare: !sq.anonymousMask && sq.authorIsOrg,
                                authorColorHex: 0x2E323B,
                                authorTier: resolvedTier,
                                affiliatedOrg: sq.anonymousMask ? nil : sq.affiliatedOrg,
                                affiliatedOrgAvatarUrl: sq.anonymousMask ? nil : sq.affiliatedOrgAvatarUrl,
                                campus: sq.campus,
                                sharesSupply: 1,
                                heatScore: sq.votes,
                                ageHours: 1,
                                change24hPct: 0,
                                volumeKz: 0,
                                holders: 1,
                                ownedShares: 0,
                                avgEntryKz: 0,
                                sparkline: [0.4, 0.5, 0.6],
                                views: 0,
                                category: "campus",
                                mediaUrl: media.first?.url,
                                mediaItems: media,
                                thumbnailUrl: media.first?.thumbnailUrl,
                                mediaCount: media.count,
                                isVideo: media.first?.isVideo ?? false,
                                postKind: "squad"
                            )
                        }
                    },
                    onOpenPostAnalytics: { activePostAnalyticsId = $0 },
                    currentUserHandle: profile.handle,
                    onShareThread: { sq in
                        let dlItems = sq.effectiveMedia.compactMap { m -> (url: String, isVideo: Bool)? in
                            guard let u = m.url, !u.isEmpty else { return nil }
                            return (u, m.isVideo)
                        }
                        shareTarget = ("Share Thread", KruzBackendClient.shared.postShareURL(sq.id), sq.title, dlItems)
                    },
                    onRefresh: { Task { await refreshHydration() } },
                    onToast: showToast
                )
            case .vibe:
                VibeMatchView(
                    palette: palette,
                    campus: campus,
                    currentUserId: KruzBackendClient.shared.currentUserId ?? "",
                    displayName: profile.displayName,
                    userHandle: profile.handle,
                    userAvatarUrl: profile.avatarUrl,
                    isSelfSquare: isSquareAvatar,
                    userVerified: profile.tier.isVerified,
                    userIsOrg: profile.tier.isOrg,
                    userIsGov: profile.tier.isGov,
                    userAffiliatedOrg: profile.affiliatedOrg,
                    userAffiliatedOrgAvatarUrl: profile.affiliatedOrgAvatarUrl,
                    externalSession: $activeVibeSession,
                    externalWhispers: $activeVibeWhispers,
                    onAddFriend: { peer in
                        Task {
                            _ = await KruzBackendClient.shared.toggleFollow(handle: peer.handle)
                            _ = await KruzBackendClient.shared.startOrGetDm(otherUserId: peer.id)
                            await MainActor.run { showToast("Added @\(peer.handle)!") }
                        }
                    },
                    onToast: showToast
                )
            case .reels:
                ReelsView(
                    palette: palette,
                    reels: $reels,
                    repostedNotes: $repostedReelNotes,
                    dataSaver: dataSaver,
                    initialReelId: openReelId,
                    initialOpenComments: openReelComments,
                    initialCommentId: openReelCommentId,
                    focusCommentNonce: commentFocusNonce,
                    userAvatarUrl: profile.avatarUrl,
                    userHandle: profile.handle,
                    isSelfSquare: isSquareAvatar,
                    rankingSignals: rankingSignals,
                    rankingEpoch: rankingEpoch,
                    onOpenProfile: { openProfileFor(handle: $0) },
                    onSetReelRepost: { id, active, note in
                        setReelRepostState(reelId: id, active: active, note: note)
                    },
                    onOpenPostAnalytics: { activePostAnalyticsId = $0 },
                    onOpenPostMarket: { r in
                        let resolvedTier: SubscriptionTier = r.creatorIsGov ? .govSchool : r.creatorIsOrg ? .orgStarter : r.creatorVerified ? .premium : .free
                        if let existing = marketAssets.first(where: { $0.id == "pm-\(r.id)" }) {
                            var refreshed = existing
                            refreshed.mediaUrl = r.videoUrl ?? r.posterUrl ?? r.thumbnailUrl
                            refreshed.thumbnailUrl = r.thumbnailUrl ?? r.posterUrl
                            refreshed.isVideo = true
                            refreshed.postKind = "reel"
                            activeMarketAsset = refreshed
                        } else {
                            activeMarketAsset = PostMarketAssetItem(
                                id: "pm-\(r.id)",
                                ticker: String(r.creatorHandle.prefix(6)).uppercased(),
                                postSnippet: r.caption,
                                authorName: r.creatorName.isEmpty ? r.creatorHandle : r.creatorName,
                                authorHandle: r.creatorHandle,
                                authorInitials: r.creatorInitials,
                                authorAvatarUrl: r.creatorAvatarUrl,
                                authorIsSquare: r.creatorIsSquare,
                                authorColorHex: 0x2E323B,
                                authorTier: resolvedTier,
                                affiliatedOrg: r.affiliatedOrg,
                                affiliatedOrgAvatarUrl: r.affiliatedOrgAvatarUrl,
                                campus: r.campus,
                                sharesSupply: 1,
                                heatScore: r.likes,
                                ageHours: 1,
                                change24hPct: 0,
                                volumeKz: 0,
                                holders: 1,
                                ownedShares: 0,
                                avgEntryKz: 0,
                                sparkline: [0.4, 0.5, 0.6],
                                views: r.views,
                                category: "trending",
                                mediaUrl: r.videoUrl ?? r.posterUrl ?? r.thumbnailUrl,
                                thumbnailUrl: r.thumbnailUrl ?? r.posterUrl,
                                mediaCount: 1,
                                isVideo: true,
                                postKind: "reel"
                            )
                        }
                    },
                    onTipCreator: { r in
                        if !r.creatorId.isEmpty {
                            tipTarget = (r.creatorId, r.creatorHandle, r.id)
                        } else {
                            showToast("Tipping available on verified creators")
                        }
                    },
                    onShareReel: { r in
                        let dlItems: [(url: String, isVideo: Bool)] = {
                            if let v = r.videoUrl, !v.isEmpty { return [(v, true)] }
                            if let p = r.posterUrl ?? r.thumbnailUrl, !p.isEmpty { return [(p, false)] }
                            return []
                        }()
                        shareTarget = ("Share Reel", KruzBackendClient.shared.postShareURL(r.id), "@\(r.creatorHandle): \(r.caption)", dlItems)
                    },
                    onToast: showToast
                )
            case .chat:
                ChatHubView(
                    palette: palette,
                    threads: $chats,
                    campus: campus,
                    openThreadId: $openChatThreadId,
                    onOpenProfile: { handle, _ in openProfileFor(handle: handle) },
                    onOpenPost: { kind, pid in
                        activeTab = kind == "squad" ? .squads : .pulse
                        if kind == "squad" { openSquadPostId = pid } else { openPulsePostId = pid }
                    },
                    onStartCallInConversation: { thread, callType in
                        let ids = thread.peerUserId.map { [$0] } ?? []
                        startCall(type: callType, title: thread.name, inviteeIds: ids, scheduledFor: nil, conversationId: thread.id)
                    },
                    onThreadOpenChange: { open in
                        chatRoomOpen = open
                        if open { showDrawer = false }
                    },
                    typingUsers: openChatThreadId.flatMap { typingByConversation[$0] } ?? [],
                    onTypingSignal: { convId, isTyping in
                        realtimeService?.sendTypingBroadcast(conversationId: convId, senderName: userName, isTyping: isTyping)
                        if isTyping,
                           let thread = chats.first(where: { $0.id == convId }),
                           thread.type == "dm",
                           !thread.isGlobalSquare {
                            let now = Date().timeIntervalSince1970
                            if now - (lastTypingPushAt[convId] ?? 0) >= 30 {
                                lastTypingPushAt[convId] = now
                                Task { await KruzBackendClient.shared.triggerDmTypingPush(conversationId: convId) }
                            }
                        }
                    },
                    onEnterRoom: { convId in
                        KruzPushManager.shared.activeConversationId = convId
                        KruzPushManager.shared.cancelTypingNotification(conversationId: convId)
                        realtimeService?.joinTypingChannel(conversationId: convId)
                    },
                    onLeaveRoom: { convId in
                        if KruzPushManager.shared.activeConversationId == convId {
                            KruzPushManager.shared.activeConversationId = nil
                        }
                        realtimeService?.leaveTypingChannel(conversationId: convId)
                    },
                    onRefreshChats: { Task { await refreshHydration() } },
                    onToast: showToast
                )
            }
        }
    }

    private var drawerOverlay: some View {
        ZStack(alignment: .leading) {
            Color.black.opacity(0.6)
                .ignoresSafeArea()
                .onTapGesture { withAnimation(.easeOut(duration: 0.16)) { showDrawer = false } }

            VStack(alignment: .leading, spacing: 0) {
                Button {
                    showDrawer = false
                    navBarHidden = false
                    viewingProfileHandle = nil
                    showProfile = true
                } label: {
                    VStack(alignment: .leading, spacing: 4) {
                        KruzAvatar(
                            initials: KruzSupabaseDataService.initials(from: profile.displayName),
                            colorHex: 0x2E323B,
                            avatarUrl: profile.avatarUrl,
                            size: 46,
                            isSquare: isSquareAvatar
                        )
                        HStack(spacing: 4) {
                            Text(profile.displayName.isEmpty ? "Kruz User" : profile.displayName)
                                .font(.system(size: 17, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                            if profile.tier.isVerified {
                                KruzVerifiedBadge(size: 13, isOrg: profile.tier.isOrg, isGov: profile.tier.isGov, palette: palette)
                            }
                        }
                        .padding(.top, 8)
                        Text(profile.handle.isEmpty ? campus : "@\(profile.handle) · \(campus)")
                            .font(.system(size: 13))
                            .foregroundColor(palette.inkMuted)
                        HStack(spacing: 12) {
                            (Text("\(profile.followingCount) ").fontWeight(.bold).foregroundColor(palette.inkPrimary) + Text("Following").foregroundColor(palette.inkMuted))
                            (Text("\(profile.followersCount) ").fontWeight(.bold).foregroundColor(palette.inkPrimary) + Text("Followers").foregroundColor(palette.inkMuted))
                        }
                        .font(.system(size: 13))
                        .padding(.top, 4)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(22)
                }
                .buttonStyle(.plain)

                Divider().overlay(palette.borderHairline)

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 14) {
                        drawerRow(icon: "person", title: "Profile") { showDrawer = false; viewingProfileHandle = nil; showProfile = true }
                        drawerRow(icon: "checkmark.seal", title: "Premium") {
                            showDrawer = false; showPremium = true
                        }
                        drawerRow(icon: "chart.line.uptrend.xyaxis", title: "Creator Studio") {
                            showDrawer = false; showCreatorStudio = true
                        }
                        drawerRow(icon: "doc.text", title: "Drafts & Scheduled", trailing: (drafts.count + scheduledPosts.count) > 0 ? "\(drafts.count + scheduledPosts.count)" : nil, trailingColor: palette.brand) {
                            showDrawer = false; showDraftsManager = true
                        }
                        drawerRow(icon: "chart.bar", title: "Post Market") {
                            showDrawer = false
                            if let first = marketAssets.first { activeMarketAsset = first } else { showCreatorStudio = true }
                        }
                        drawerRow(icon: "wallet.pass", title: "Wallet") {
                            showDrawer = false; walletInitialSection = "cash"; showWallet = true
                        }
                        drawerRow(icon: "phone", title: "Calls") {
                            showDrawer = false; showCallsHub = true
                        }
                        drawerRow(icon: "dot.radiowaves.left.and.right", title: "Live Spaces") {
                            showDrawer = false; showCreateSpace = true
                        }
                        drawerRow(icon: "bookmark", title: "Bookmarks") {
                            showDrawer = false; showBookmarks = true
                        }
                        drawerRow(icon: "person.3", title: "Squads") {
                            showDrawer = false; showProfile = false; activeTab = .squads
                        }
                        drawerRow(icon: "mappin.and.ellipse", title: "Campus") {
                            showDrawer = false; showCampusPicker = true
                        }
                    }
                    .padding(.horizontal, 22)
                    .padding(.vertical, 14)
                }

                Divider().overlay(palette.borderHairline)
                HStack {
                    HStack(spacing: 10) {
                        Button {
                            let all = KruzThemeMode.allCases
                            let idx = (all.firstIndex(of: themeMode) ?? 0) + 1
                            withAnimation(.easeInOut(duration: 0.15)) { themeMode = all[idx % all.count] }
                            showToast("Theme: \(themeMode.rawValue)")
                        } label: {
                            Image(systemName: themeMode == .light ? "sun.max" : "moon")
                                .font(.system(size: 16))
                                .foregroundColor(palette.inkPrimary)
                                .frame(width: 36, height: 36)
                                .background(Circle().fill(palette.bgCard))
                        }
                        .buttonStyle(.plain)

                        Button {
                            showDrawer = false
                            showSettings = true
                        } label: {
                            Image(systemName: "gearshape")
                                .font(.system(size: 16))
                                .foregroundColor(palette.inkPrimary)
                                .frame(width: 36, height: 36)
                                .background(Circle().fill(palette.bgCard))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Settings and Privacy")
                    }

                    Spacer()
                    HStack(spacing: 8) {
                        Text("Data Saver")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(palette.inkSecondary)
                        Toggle("Data Saver", isOn: $dataSaver)
                            .labelsHidden()
                            .tint(palette.brand)
                    }
                }
                .padding(.horizontal, 18)
                .padding(.vertical, 12)
            }
            .foregroundColor(palette.inkPrimary)
            .frame(width: 288)
            .frame(maxHeight: .infinity)
            .background(palette.bgCanvas)
        }
    }

    @ViewBuilder
    private func storyViewerOverlay(groupIndex: Int) -> some View {
        let allGroups: [StoryUserGroup] = (groupIndex == -1)
            ? ([selfStory].compactMap { $0 } + stories)
            : stories
        let startIdx = groupIndex == -1 ? 0 : min(max(0, groupIndex), max(0, allGroups.count - 1))
        KruzStoryViewerOverlay(
            palette: palette,
            groups: Binding(
                get: { allGroups },
                set: { updated in
                    if groupIndex == -1 {
                        selfStory = updated.first
                        stories = Array(updated.dropFirst())
                    } else {
                        stories = updated
                    }
                }
            ),
            groupIndex: startIdx,
            currentUserHandle: profile.handle,
            onRecordView: { sid in
                Task { _ = await KruzBackendClient.shared.recordStoryView(storyId: sid) }
            },
            onToggleLike: { _, sid in
                Task { _ = await KruzBackendClient.shared.toggleStoryLike(storyId: sid) }
            },
            onSendReply: { group, slide, txt in
                Task {
                    if let cid = await KruzBackendClient.shared.startOrGetDm(otherUserId: group.id) {
                        let sr = StoryReplyAttachment(
                            storyId: slide.id,
                            authorName: group.authorName,
                            authorHandle: group.handle,
                            slideType: slide.type,
                            mediaUrl: slide.mediaUrl,
                            caption: slide.caption,
                            textOverlay: slide.textOverlay
                        )
                        _ = await KruzBackendClient.shared.sendMessage(conversationId: cid, body: txt, storyReply: sr)
                        await MainActor.run { showToast("Replied to \(group.authorName)") }
                    }
                }
            },
            onDeleteSlide: { _, sid in
                Task {
                    _ = await KruzBackendClient.shared.deleteOwnStory(storyId: sid)
                    await refreshHydration()
                }
            },
            onOpenSharedPost: { kind, pid in
                storyViewerGroupIndex = nil
                activeTab = kind == "squad" ? .squads : .pulse
                if kind == "squad" { openSquadPostId = pid } else { openPulsePostId = pid }
            },
            onClose: { storyViewerGroupIndex = nil }
        )
    }

    private var campusPickerSheet: some View {
        NavigationStack {
            let allCount = NIGERIAN_UNIVERSITIES.filter { $0.code.uppercased() != "ALL" }.count
            let fedCount = NIGERIAN_UNIVERSITIES.filter { $0.category == "Federal" }.count
            let stateCount = NIGERIAN_UNIVERSITIES.filter { $0.category == "State" }.count
            let privCount = NIGERIAN_UNIVERSITIES.filter { $0.category == "Private" }.count
            let q = campusQuery.trimmingCharacters(in: .whitespaces).lowercased()
            let filtered = NIGERIAN_UNIVERSITIES.filter { item in
                let catOk = campusCategory == "All" || item.category == campusCategory
                let qOk = q.isEmpty ||
                    item.code.lowercased().contains(q) ||
                    item.fullName.lowercased().contains(q) ||
                    item.city.lowercased().contains(q)
                return catOk && qOk
            }
            VStack(spacing: 10) {
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass").font(.system(size: 14, weight: .bold)).foregroundColor(palette.inkMuted)
                    TextField("Search university, acronym, or state...", text: $campusQuery)
                        .font(.system(size: 14)).foregroundColor(palette.inkPrimary)
                }
                .padding(.horizontal, 14).frame(height: 40)
                .background(Capsule().fill(palette.bgSubtle))
                .padding(.horizontal, 16)

                HStack(spacing: 6) {
                    ForEach([("All", allCount), ("Federal", fedCount), ("State", stateCount), ("Private", privCount)], id: \.0) { pair in
                        let active = campusCategory == pair.0
                        Button { campusCategory = pair.0 } label: {
                            Text("\(pair.0) (\(pair.1))")
                                .font(.system(size: 11, weight: active ? .bold : .semibold))
                                .foregroundColor(active ? palette.btnSolidInk : palette.inkSecondary)
                                .padding(.horizontal, 10).padding(.vertical, 6)
                                .background(Capsule().fill(active ? palette.btnSolidBg : palette.bgSubtle))
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 16)

                ScrollView {
                    LazyVStack(spacing: 0) {
                        ForEach(filtered) { item in
                            Button {
                                campus = item.code
                                showCampusPicker = false
                                Task { _ = await KruzBackendClient.shared.updateProfile(["campus": item.code]) }
                                showToast("Switched campus to \(item.code)")
                            } label: {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(item.code).font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                        Text("\(item.fullName) · \(item.city)").font(.system(size: 12.5)).foregroundColor(palette.inkSecondary).lineLimit(1)
                                    }
                                    Spacer()
                                    if campus.caseInsensitiveCompare(item.code) == .orderedSame {
                                        Image(systemName: "checkmark").foregroundColor(palette.brand)
                                    }
                                }
                                .padding(.horizontal, 18).padding(.vertical, 11)
                            }
                            .buttonStyle(.plain)
                            Divider().overlay(palette.borderHairline)
                        }
                    }
                }
            }
            .padding(.top, 8)
            .background(palette.bgCanvas)
            .navigationTitle("Switch campus (\(allCount))")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { showCampusPicker = false } } }
        }
    }

    private func toastBanner(msg: String, layoutMode: KruzLayoutMode, isAuthVisible: Bool = false) -> some View {
        HStack(spacing: 10) {
            Image(systemName: "checkmark.circle.fill")
                .font(.system(size: 17))
                .foregroundColor(palette.brand)
            Text(msg)
                .font(.system(size: 13.5, weight: .semibold))
                .foregroundColor(.white)
                .lineLimit(2)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(
            RoundedRectangle(cornerRadius: 14)
                .fill(Color(hex: 0x1A1B20))
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(Color.white.opacity(0.14), lineWidth: 1))
        )
        .frame(maxWidth: layoutMode.isTabletOrWide ? 420 : .infinity)
        .padding(.horizontal, 16)
        .padding(.bottom, (!isAuthVisible && !layoutMode.isTabletOrWide && showBottomBar && !navBarHidden) ? (DesignTokens.bottomBarHeight + 12) : 14)
        .onTapGesture {
            toastTask?.cancel()
            withAnimation(.easeOut(duration: 0.16)) { toastMsg = nil }
        }
    }

    private func drawerRow(icon: String, title: String, trailing: String? = nil, trailingColor: Color? = nil, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image(systemName: icon).font(.system(size: 18)).foregroundColor(palette.inkPrimary).frame(width: 24)
                Text(title).font(.system(size: 15.5, weight: .semibold)).foregroundColor(palette.inkPrimary)
                Spacer()
                if let trailing {
                    Text(trailing).font(.system(size: 12.5, weight: .semibold)).foregroundColor(trailingColor ?? palette.inkMuted)
                }
            }
        }
        .buttonStyle(.plain)
    }

    // MARK: - Hydration, Realtime, Calls & Deep Links

    private func hydrateAndConnect() async {
        await MainActor.run {
            KruzFeedTelemetry.shared.configure(
                flush: { events in await KruzBackendClient.shared.batchRecordPostViews(events) },
                onView: { postId, confirmed in
                    guard let serverCount = confirmed else { return }
                    func nextCount(_ cur: Int) -> Int {
                        return serverCount
                    }
                    let curView = postViewCounts[postId] ?? posts.first(where: { $0.id == postId })?.views ?? 0
                    let nextV = nextCount(curView)
                    if postViewCounts[postId] != nextV {
                        postViewCounts[postId] = nextV
                    }
                    if let idx = threads.firstIndex(where: { $0.id == postId }) {
                        let nv = nextCount(threads[idx].views)
                        if nv != threads[idx].views { threads[idx].views = nv }
                    }
                    if let idx = reels.firstIndex(where: { $0.id == postId }) {
                        let nv = nextCount(reels[idx].views)
                        if nv != reels[idx].views { reels[idx].views = nv }
                    }
                },
                onLearn: { authorHandle, topics, dwellMs, skipped, engaged in
                    let delta: Double
                    if engaged || dwellMs >= 6000 {
                        delta = min(0.65, 0.14 + Double(dwellMs) / 25_000.0 + (engaged ? 0.2 : 0.0))
                    } else if skipped && dwellMs < 1500 {
                        delta = -0.16
                    } else {
                        delta = 0.0
                    }
                    guard delta != 0 || dwellMs >= 1500 else { return }
                    var nextTopics = rankingSignals.topicWeights
                    for raw in topics {
                        let k = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                        if !k.isEmpty { nextTopics[k] = min(4.0, max(-1.5, (nextTopics[k] ?? 1.0) + delta)) }
                    }
                    var nextAuthors = rankingSignals.authorSignals
                    let ah = authorHandle.lowercased()
                    if !ah.isEmpty {
                        var cur = nextAuthors[ah] ?? AuthorAffinitySignal()
                        cur.score = min(4.0, max(-1.5, cur.score + delta))
                        cur.dwellMs += dwellMs
                        cur.views += 1
                        if skipped { cur.skips += 1 }
                        if engaged { cur.engagements += 1 }
                        nextAuthors[ah] = cur
                    }
                    rankingSignals.topicWeights = nextTopics
                    rankingSignals.authorSignals = nextAuthors
                }
            )
        }
        await refreshHydration()
        if let sig = await KruzBackendClient.shared.fetchMyRankingSignals() {
            await MainActor.run {
                rankingSignals = sig
                applySafetyFilters()
                rankingEpoch += 1
            }
        }
        await MainActor.run {
            startRealtime()
            KruzPushManager.shared.requestAuthorizationAndRegister()
        }
    }

    private func refreshHydration() async {
        let bundle = await KruzSupabaseDataService.hydrateAll()
        await MainActor.run {
            if let p = bundle.profile {
                profile = p
                if !p.campus.isEmpty && p.campus != "ALL" { campus = p.campus }
                isSquareAvatar = p.isSquareAvatar
                kzBalance = p.kzBalance
                streakCount = p.streakCount
                let todayStr = String(ISO8601DateFormatter().string(from: Date()).prefix(10))
                claimedToday = p.lastKzClaimDate == todayStr
                KruzFastCache.shared.saveSnapshotJSON([
                    "handle": p.handle,
                    "displayName": p.displayName,
                    "campus": p.campus,
                    "avatarUrl": p.avatarUrl ?? "",
                ], for: p.id)
            }
            ownerModeration = bundle.moderationStatus
            posts = bundle.posts
            threads = bundle.threads
            reels = bundle.reels
            repostedReelNotes = bundle.repostedReelNotes
            stories = bundle.stories
            selfStory = bundle.selfStory
            spaces = bundle.spaces
            communities = bundle.communities
            chats = bundle.chats
            notifications = bundle.notifications
            calls = bundle.calls
            mutuals = bundle.mutuals
            walletTxs = bundle.walletTransactions
            monetizationStatus = bundle.monetizationStatus
            marketAssets = bundle.marketAssets
            notifPrefs = bundle.notifPrefs
            aiSwitches = bundle.aiSwitches
            bookmarkedComments = bundle.bookmarkedComments
            drafts = bundle.drafts
            scheduledPosts = bundle.scheduledPosts
            applySafetyFilters()
            realtimeService?.updateSubscriptions(conversationIds: Set(bundle.chats.map(\.id)), vibeSessionId: activeVibeSession?.id)
            let rcRows = await KruzBackendClient.shared.listFeedRepostedComments(limit: 20)
            feedRepostedComments = rcRows.compactMap { KruzSupabaseDataService.parseRepostedComment($0) }
            let uid = KruzBackendClient.shared.currentUserId ?? ""
            if incomingCall == nil && activeCall == nil && !uid.isEmpty {
                if let pendingInc = bundle.calls.first(where: {
                    $0.hostId != uid &&
                    ($0.status == "ringing" || $0.status == "invited" || $0.status == "active") &&
                    ($0.myStatus == "ringing" || $0.myStatus == "invited")
                }) {
                    incomingCall = pendingInc
                }
            }
        }
    }

    @MainActor
    private func applySafetyFilters() {
        let blocked = rankingSignals.blockedUserIds
        let hidden = rankingSignals.hiddenPostIds
        guard !blocked.isEmpty || !hidden.isEmpty else { return }
        posts = posts.filter { !blocked.contains($0.authorId) && !hidden.contains($0.id) }
        threads = threads.filter { !blocked.contains($0.authorId) && !hidden.contains($0.id) }
        reels = reels.filter { !blocked.contains($0.creatorId) && !hidden.contains($0.id) }
        if !blocked.isEmpty {
            stories = stories.filter { !blocked.contains($0.id) }
        }
        if !hidden.isEmpty {
            marketAssets = marketAssets.filter { asset in
                let pid = asset.id.hasPrefix("pm-") ? String(asset.id.dropFirst(3)) : asset.id
                return !hidden.contains(pid)
            }
        }
    }

    private func startRealtime() {
        guard let uid = KruzBackendClient.shared.currentUserId,
              let token = KruzBackendClient.shared.accessToken else { return }
        realtimeService?.stop()
        let rt = KruzRealtimeService(
            userId: uid,
            accessToken: token,
            onNotificationInsert: { _ in Task { await refreshHydration() } },
            onMessageInsert: { record in
                let convId = (record["conversation_id"] as? String) ?? ""
                let senderId = (record["sender_id"] as? String) ?? ""
                if !convId.isEmpty {
                    KruzPushManager.shared.cancelTypingNotification(conversationId: convId)
                    if !senderId.isEmpty {
                        typingByConversation[convId]?.removeAll { $0.userId == senderId }
                    }
                    if openChatThreadId == convId {
                        Task { _ = await KruzBackendClient.shared.markConversationRead(conversationId: convId) }
                    }
                }
                Task {
                    let updatedChats = await KruzSupabaseDataService.hydrateChats(uid: uid)
                    await MainActor.run {
                        chats = updatedChats
                        realtimeService?.updateSubscriptions(conversationIds: Set(updatedChats.map(\.id)), vibeSessionId: activeVibeSession?.id)
                    }
                }
            },
            onMessageUpdate: { record in
                guard let convId = record["conversation_id"] as? String,
                      let mid = record["id"] as? String,
                      let newStatus = record["status"] as? String, !newStatus.isEmpty,
                      let ti = chats.firstIndex(where: { $0.id == convId }),
                      let mi = chats[ti].messages.firstIndex(where: { $0.id == mid }) else { return }
                chats[ti].messages[mi].status = newStatus
            },
            onCallChange: { record in
                let cid = (record["call_id"] as? String) ?? ""
                let status = ((record["status"] as? String) ?? "").lowercased()
                if (status == "ringing" || status == "invited") && activeCall == nil && !cid.isEmpty {
                    Task {
                        let rows = await KruzBackendClient.shared.listMyCalls()
                        let parsed = KruzSupabaseDataService.parseCalls(rows)
                        await MainActor.run {
                            calls = parsed
                            if let inc = parsed.first(where: { $0.id == cid && ($0.status == "ringing" || $0.status == "invited" || $0.status == "active") }) {
                                incomingCall = inc
                            }
                        }
                    }
                } else if status == "ended" || status == "declined" || status == "missed" || status == "left" {
                    if incomingCall?.id == cid { incomingCall = nil }
                    if activeCall?.id == cid {
                        activeCall = nil
                        activeCallMuted = false
                        KruzLiveActivityManager.shared.endCall(callId: cid)
                    }
                }
            },
            onProfileChange: { _ in Task { await refreshHydration() } },
            onVibeSessionChange: { record in
                let status = ((record["status"] as? String) ?? "").lowercased()
                let sid = (record["id"] as? String) ?? ""
                let userA = (record["user_a"] as? String) ?? ""
                let userB = (record["user_b"] as? String) ?? ""
                guard userA == uid || userB == uid else { return }
                if status == "ended" || status == "skipped" || status == "reported" {
                    if activeVibeSession?.id == sid {
                        KruzLiveActivityManager.shared.endCall(callId: sid)
                        activeVibeSession = nil
                        activeVibeWhispers = []
                    }
                } else if status == "active" && activeVibeSession == nil {
                    let partnerId = (userA == uid) ? userB : userA
                    Task {
                        if let pRow = await KruzBackendClient.shared.fetchTable("profiles", query: "select=*&id=eq.\(partnerId)&limit=1").first {
                            let prof = KruzSupabaseDataService.parseProfile(pRow)
                            let peer = VibePeerItem(
                                id: prof.id,
                                name: prof.displayName,
                                handle: prof.handle,
                                campus: prof.campus,
                                course: prof.department,
                                level: prof.academicLevel,
                                initials: KruzSupabaseDataService.initials(from: prof.displayName),
                                avatarUrl: prof.avatarUrl,
                                verified: prof.tier.isVerified,
                                isOrg: prof.tier.isOrg,
                                isGov: prof.tier.isGov,
                                affiliatedOrg: prof.affiliatedOrg,
                                affiliatedOrgAvatarUrl: prof.affiliatedOrgAvatarUrl
                            )
                            await MainActor.run {
                                activeVibeSession = VibeSessionModel(
                                    id: sid,
                                    roomKey: (record["room_key"] as? String) ?? "vibe:\(sid)",
                                    mode: (record["mode"] as? String) ?? "video",
                                    campus: (record["campus"] as? String) ?? "ALL",
                                    topic: (record["topic"] as? String) ?? "Any",
                                    status: "active",
                                    peer: peer
                                )
                            }
                        }
                    }
                }
            },
            onVibeMessageInsert: { record in
                guard let sess = activeVibeSession,
                      (record["session_id"] as? String) == sess.id,
                      (record["sender_id"] as? String) != uid else { return }
                let msg = VibeMessageItem(
                    id: (record["id"] as? String) ?? UUID().uuidString,
                    sessionId: sess.id,
                    senderId: (record["sender_id"] as? String) ?? "",
                    isMe: false,
                    body: (record["body"] as? String) ?? "",
                    createdAt: "now"
                )
                activeVibeWhispers.append(msg)
            },
            onTypingEvent: { convId, senderId, senderName, isTyping in
                var list = typingByConversation[convId] ?? []
                list.removeAll { $0.userId == senderId }
                if isTyping {
                    let entry = TypingUserInfo(
                        id: "\(convId):\(senderId)",
                        userId: senderId,
                        displayName: senderName,
                        startedAt: Date().timeIntervalSince1970
                    )
                    list.append(entry)
                    typingByConversation[convId] = list
                    let capturedTs = entry.startedAt
                    DispatchQueue.main.asyncAfter(deadline: .now() + 5.5) {
                        typingByConversation[convId]?.removeAll { $0.userId == senderId && $0.startedAt == capturedTs }
                    }
                } else {
                    typingByConversation[convId] = list
                }
            }
        )
        rt.updateSubscriptions(conversationIds: Set(chats.map(\.id)), vibeSessionId: activeVibeSession?.id)
        rt.start()
        realtimeService = rt
    }

    private func openProfileFor(handle: String) {
        let clean = handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
        viewingProfileHandle = clean.caseInsensitiveCompare(profile.handle) == .orderedSame ? nil : clean
        showProfile = true
    }

    private func startCall(type: String, title: String, inviteeIds: [String], scheduledFor: Date?, conversationId: String?) {
        let schedIso = scheduledFor.map { ISO8601DateFormatter().string(from: $0) }
        Task {
            let res = await KruzBackendClient.shared.createCall(
                callType: type,
                title: title.isEmpty ? "Kruz \(type.capitalized) Call" : title,
                inviteeIds: inviteeIds,
                scheduledForIso: schedIso,
                conversationId: conversationId
            )
            await MainActor.run {
                switch res {
                case .success(let obj):
                    let rows = KruzSupabaseDataService.parseCalls([obj])
                    if let call = rows.first {
                        calls.insert(call, at: 0)
                        if scheduledFor == nil {
                            showCallsHub = false
                            activeCallMuted = false
                            activeCall = call
                        } else {
                            showToast("Call scheduled")
                        }
                    }
                case .failure(let err):
                    showToast(KruzErrorFormatter.friendly(error: err))
                }
            }
        }
    }

    private func joinCallByCode(_ code: String) {
        Task {
            let res = await KruzBackendClient.shared.joinCallByCode(code)
            let refreshedRows = await KruzBackendClient.shared.listMyCalls()
            let parsedCalls = KruzSupabaseDataService.parseCalls(refreshedRows)
            await MainActor.run {
                if !parsedCalls.isEmpty {
                    calls = parsedCalls
                }
                switch res {
                case .success(let obj):
                    if let call = KruzSupabaseDataService.parseCalls([obj]).first {
                        showCallsHub = false
                        activeCallMuted = false
                        activeCall = call
                    }
                case .failure(let err):
                    showToast(KruzErrorFormatter.friendly(error: err))
                }
            }
        }
    }

    private func handleIncomingURL(_ url: URL) {
        let target = KruzPushManager.parseDeepLinkURL(url)
        if let code = target.oauthCode {
            Task {
                let res = await KruzBackendClient.shared.exchangeOAuthCode(code)
                switch res {
                case .success:
                    let st = await KruzBackendClient.shared.fetchMyOnboardingState()
                    await MainActor.run {
                        if let st, !st.onboardingCompleted {
                            oauthOnboardingSeed = KruzOAuthOnboardingSeed(
                                provider: st.provider,
                                email: st.email,
                                fullName: st.displayName,
                                avatarUrl: st.avatarUrl,
                                handle: st.handle
                            )
                            authStage = "signup_1"
                            showToast("Signed in with Google. Finish setting up your account.")
                        } else {
                            oauthOnboardingSeed = nil
                            authStage = nil
                            Task { await hydrateAndConnect() }
                        }
                    }
                case .failure(let err):
                    await MainActor.run {
                        showToast(KruzErrorFormatter.friendly(error: err))
                    }
                }
            }
            return
        }
        if let token = target.oauthAccessToken {
            Task {
                let res = await KruzBackendClient.shared.completeOAuthImplicit(token: token, refresh: target.oauthRefreshToken)
                switch res {
                case .success:
                    let st = await KruzBackendClient.shared.fetchMyOnboardingState()
                    await MainActor.run {
                        if let st, !st.onboardingCompleted {
                            oauthOnboardingSeed = KruzOAuthOnboardingSeed(
                                provider: st.provider,
                                email: st.email,
                                fullName: st.displayName,
                                avatarUrl: st.avatarUrl,
                                handle: st.handle
                            )
                            authStage = "signup_1"
                            showToast("Signed in with Google. Finish setting up your account.")
                        } else {
                            oauthOnboardingSeed = nil
                            authStage = nil
                            Task { await hydrateAndConnect() }
                        }
                    }
                case .failure(let err):
                    await MainActor.run {
                        showToast(KruzErrorFormatter.friendly(error: err))
                    }
                }
            }
            return
        }
        if let ref = target.paystackReference {
            Task {
                let res = await KruzBackendClient.shared.verifyPaystackPayment(reference: ref)
                await refreshHydration()
                await MainActor.run {
                    let ok = (res?["ok"] as? Bool) ?? false
                    showToast(ok ? "Payment confirmed!" : "Checking payment status...")
                }
            }
        }
        let segs = url.pathComponents.filter { $0 != "/" }
        if segs.count >= 3, segs[0].lowercased() == "u", segs[2].lowercased() == "achievements" {
            let cleanHandle = segs[1].replacingOccurrences(of: "@", with: "")
            let slug = segs.count >= 4 ? segs[3] : nil
            achievementsHandle = cleanHandle
            achievementsInitialSlug = slug
            achievementsIsOwner = !profile.handle.isEmpty && cleanHandle.caseInsensitiveCompare(profile.handle) == .orderedSame
            showAchievements = true
            Task {
                let res = await KruzBackendClient.shared.fetchProfileAchievements(handle: cleanHandle)
                await MainActor.run {
                    achievementsIsOwner = res.isOwner || achievementsIsOwner
                    achievementsItems = res.items
                }
            }
            return
        }
        applyDeepLink(target)
    }

    private func openContentTarget(
        postId rawPostId: String,
        commentId rawCommentId: String? = nil,
        postKind rawKind: String? = nil,
        communitySlug rawSlug: String? = nil
    ) {
        let postId = rawPostId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !postId.isEmpty else { return }
        let commentId = rawCommentId?.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanCommentId = (commentId?.isEmpty == false) ? commentId : nil
        showProfile = false
        showSearch = false
        showBookmarks = false

        func routeLocal(kind: String) {
            commentFocusNonce += 1
            switch kind.lowercased() {
            case "reel":
                activeTab = .reels
                openReelId = postId
                openReelComments = cleanCommentId != nil
                openReelCommentId = cleanCommentId
            case "squad":
                activeTab = .squads
                openSquadPostId = postId
                openSquadCommentId = cleanCommentId
            default:
                activeTab = .pulse
                openPulsePostId = postId
                openPulseCommentId = cleanCommentId
            }
        }

        if let reel = reels.first(where: { $0.id == postId }) {
            let missing = cleanCommentId.map { cid in
                !reel.comments.contains(where: { $0.id == cid || $0.replies.contains(where: { $0.id == cid }) })
            } ?? false
            if !missing { routeLocal(kind: "reel"); return }
        } else if threads.contains(where: { $0.id == postId }) {
            routeLocal(kind: "squad"); return
        } else if posts.contains(where: { $0.id == postId || $0.threadChildren.contains(where: { $0.id == postId }) }) {
            routeLocal(kind: "pulse"); return
        }

        Task {
            let (row, cRows) = await KruzBackendClient.shared.fetchSinglePostRowWithComments(postId: postId)
            await MainActor.run {
                guard let row else {
                    showToast("This post is no longer available.")
                    return
                }
                let kind = (KruzSupabaseDataService.optStr(row, "kind") ?? rawKind ?? "pulse").lowercased()
                if kind == "reel" {
                    let parsed = KruzSupabaseDataService.parseReel(row, comments: cRows, likedIds: [], bookmarkedIds: [])
                    if let idx = reels.firstIndex(where: { $0.id == postId }) { reels[idx] = parsed }
                    else { reels.insert(parsed, at: 0) }
                } else if kind == "squad" {
                    let parsed = KruzSupabaseDataService.parseSquadThread(row, comments: cRows, squadVotes: [:], bookmarkedIds: [], repostedIds: [], joinedSlugs: [])
                    if let idx = threads.firstIndex(where: { $0.id == postId }) { threads[idx] = parsed }
                    else { threads.insert(parsed, at: 0) }
                } else {
                    let parsed = KruzSupabaseDataService.parsePulsePost(row, comments: cRows, likedIds: [], repostedIds: [], bookmarkedIds: [], pollVotes: [:], pinnedPostId: nil, linkedSpace: nil)
                    if let idx = posts.firstIndex(where: { $0.id == postId }) { posts[idx] = parsed }
                    else { posts.append(parsed) }
                }
                routeLocal(kind: kind)
            }
        }
    }

    private func handleNotificationSelection(_ item: NotificationItem) {
        switch item.type.lowercased() {
        case "market_trade":
            activeTab = .pulse
            openPulsePostId = item.targetPostId
        case "kz_reward":
            walletInitialSection = "kz"
            showWallet = true
        case "tip", "transfer", "withdrawal":
            walletInitialSection = "cash"
            showWallet = true
        case "subscribe":
            if item.txType == "org_verification" { showPremium = true }
            else { walletInitialSection = "cash"; showWallet = true }
        case "message", "message_reaction", "pinned_message", "group_join":
            activeTab = .chat
            openChatThreadId = item.targetConversationId
        case "call", "missed_call":
            showCallsHub = true
        case "profile_visit", "follow", "contact_joined":
            if !item.actorHandle.isEmpty { openProfileFor(handle: item.actorHandle) }
        case "draft_reminder":
            openDraftInComposer(draftId: item.targetDraftId)
        case "scheduled_published":
            if let pid = item.targetPostId {
                openContentTarget(
                    postId: pid,
                    commentId: item.targetCommentId,
                    postKind: item.targetTab,
                    communitySlug: item.targetCommunitySlug
                )
            }
        case "achievement":
            if !profile.handle.isEmpty {
                achievementsHandle = profile.handle
                achievementsInitialSlug = nil
                achievementsIsOwner = true
                showAchievements = true
                Task {
                    let res = await KruzBackendClient.shared.fetchProfileAchievements(handle: profile.handle)
                    await MainActor.run {
                        achievementsIsOwner = res.isOwner || true
                        achievementsItems = res.items
                    }
                }
            }
        default:
            if let pid = item.targetPostId {
                openContentTarget(
                    postId: pid,
                    commentId: item.targetCommentId,
                    postKind: item.targetTab,
                    communitySlug: item.targetCommunitySlug
                )
            }
        }
    }

    private func applyDeepLink(_ target: KruzDeepLinkTarget) {
        if let targetUid = target.recipientUserId, !targetUid.isEmpty, targetUid != KruzBackendClient.shared.currentUserId {
            let saved = KruzBackendClient.shared.listSavedAccounts()
            guard let match = saved.first(where: { $0.userId == targetUid }) else {
                let handleHint = target.recipientHandle.map { "@\($0)" } ?? "that account"
                showToast("Sign in to \(handleHint) to view this notification")
                return
            }
            if KruzBackendClient.shared.switchAccount(userId: targetUid) {
                showProfile = false
                showSettings = false
                showDrawer = false
                openPulsePostId = nil
                openSquadPostId = nil
                openReelId = nil
                openChatThreadId = nil
                Task {
                    let valid = await KruzBackendClient.shared.validateSession()
                    guard valid else {
                        await MainActor.run { showToast("Please sign in to @\(match.handle) again") }
                        return
                    }
                    await hydrateAndConnect()
                    await MainActor.run {
                        showToast("Switched to @\(match.handle)")
                        var routed = target
                        routed.recipientUserId = KruzBackendClient.shared.currentUserId
                        applyDeepLink(routed)
                    }
                }
            }
            return
        }
        if let callId = target.callId {
            if target.callAction == "end" {
                KruzLiveActivityManager.shared.endCall(callId: callId)
                if activeCall?.id == callId {
                    activeCall = nil
                    activeCallMuted = false
                }
                Task { _ = await KruzBackendClient.shared.respondToCall(callId: callId, action: "end") }
                return
            } else if target.callAction == "mute" {
                if activeCall?.id == callId || activeCall != nil {
                    activeCallMuted.toggle()
                    showToast(activeCallMuted ? "Call muted" : "Call unmuted")
                }
                return
            }
            if let found = calls.first(where: { $0.id == callId }) {
                activeCallMuted = false
                activeCall = found
            } else {
                showCallsHub = true
            }
            return
        }
        if let spaceId = target.spaceId {
            if target.spaceAction == "stop" {
                KruzLiveActivityManager.shared.endSpace(spaceId: spaceId)
                activeSpace = nil
                showSpaceRoom = false
                spaceMuted = false
                return
            } else if target.spaceAction == "mute" {
                spaceMuted.toggle()
                let nextMuted = spaceMuted
                Task { _ = await KruzBackendClient.shared.setSpaceMute(spaceId: spaceId, muted: nextMuted) }
                if let sp = activeSpace, sp.id == spaceId {
                    let isHost = !(KruzBackendClient.shared.currentUserId ?? "").isEmpty && sp.hostId == KruzBackendClient.shared.currentUserId
                    KruzLiveActivityManager.shared.startOrUpdateSpace(
                        spaceId: sp.id,
                        title: sp.title,
                        hostName: sp.hostName,
                        listenersCount: sp.listeners,
                        isPlaying: true,
                        isReplay: false,
                        speakerLabel: isHost ? "Hosting" : "Listening",
                        isMuted: nextMuted,
                        isHost: isHost
                    )
                }
                showToast(nextMuted ? "Space muted" : "Space mic on")
                return
            } else if target.spaceAction == "toggle" {
                spacePlaying.toggle()
                return
            } else if let sp = spaces.first(where: { $0.id == spaceId }) {
                activeSpace = sp
                showSpaceRoom = true
            }
            return
        }
        if let did = target.draftId, !did.isEmpty {
            openDraftInComposer(draftId: did)
            return
        }
        if target.openWallet {
            walletInitialSection = target.walletSection ?? "cash"
            showWallet = true
            return
        }
        if target.openNotifications { showNotifications = true; return }
        if target.openCallsHub { showCallsHub = true; return }
        if target.openPremium { showPremium = true; return }
        if let handle = target.profileHandle { openProfileFor(handle: handle); return }
        if let pid = target.postId, !pid.isEmpty {
            openContentTarget(
                postId: pid,
                commentId: target.commentId,
                postKind: target.postKind ?? (target.tab == .squads ? "squad" : (target.tab == .reels ? "reel" : "pulse")),
                communitySlug: target.communitySlug
            )
            return
        }
        if let tab = target.tab {
            showProfile = false
            activeTab = tab
            if let pid = target.postId {
                if tab == .squads { openSquadPostId = pid } else { openPulsePostId = pid }
            }
            if let cid = target.conversationId {
                openChatThreadId = cid
            }
        }
    }

    private func openDraftInComposer(draftId: String?) {
        let cleanId = draftId?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if cleanId.isEmpty {
            showDraftsManager = true
            return
        }
        if let local = drafts.first(where: { $0.id == cleanId }) {
            composeDraftTarget = local
            composeScheduledTarget = nil
            showCompose = true
            return
        }
        Task {
            let fetched = await KruzBackendClient.shared.fetchDraftById(cleanId)
            await MainActor.run {
                if let fetched {
                    if !drafts.contains(where: { $0.id == fetched.id }) {
                        drafts.insert(fetched, at: 0)
                    }
                    composeDraftTarget = fetched
                    composeScheduledTarget = nil
                    showCompose = true
                } else {
                    showDraftsManager = true
                    showToast("Draft opened")
                }
            }
        }
    }
}

public extension Notification.Name {
    static let kruzPauseBackgroundMedia = Notification.Name("kruz.pauseBackgroundMedia")
}
