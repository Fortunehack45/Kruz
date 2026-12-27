import SwiftUI

public struct KruzRootView: View {
    @State private var activeTab: KruzTab = .pulse
    @State private var themeMode: KruzThemeMode = .dark
    @State private var campus = DesignTokens.defaultCampus
    @State private var dataSaver = true
    @State private var showDrawer = false
    @State private var showProfile = false
    @State private var showSettings = false
    @State private var showCompose = false
    @State private var showSearch = false
    @State private var searchInitialTab = 0
    @State private var showPremium = false
    @State private var showKzWallet = false
    @State private var showCampusPicker = false
    @State private var campusQuery = ""
    @State private var campusCategory = "All"
    @State private var authStage: String? = "welcome"
    @State private var showSplash = false
    @State private var showColdLaunchSplash = true
    @State private var navBarHidden = false
    @State private var kzBalance: Double = 0.0
    @State private var toastMsg: String? = nil

    @State private var userName: String = ""
    @State private var userHandle: String = ""
    @State private var posts: [PulsePostItem] = []
    @State private var threads: [SquadThreadItem] = []
    @State private var reels: [ReelCardItem] = []
    @State private var chats: [ChatThreadItem] = []

    @State private var openPulsePostId: String? = nil
    @State private var openSquadPostId: String? = nil
    @State private var chatRoomOpen = false

    public init() {}

    private var palette: KruzPalette { DesignTokens.palette(for: themeMode) }
    private var unreadChats: Int { chats.reduce(0) { $0 + $1.unread } }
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

    private func showToast(_ msg: String) {
        withAnimation(.spring(response: 0.28, dampingFraction: 0.85)) {
            toastMsg = msg
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.2) {
            if toastMsg == msg {
                withAnimation(.easeOut(duration: 0.18)) { toastMsg = nil }
            }
        }
    }

    public var body: some View {
        Group {
            if let curAuthStage = authStage {
                KruzOnboardingAuthView(
                    palette: palette,
                    stage: curAuthStage,
                    initialHub: campus,
                    onComplete: { _, _, chosenHub, _, isNew in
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
                    }
                )
            } else {
        ZStack(alignment: .leading) {
            ZStack(alignment: .bottom) {
                VStack(spacing: 0) {
                    if showTopBar {
                        TopHeaderBar(
                            palette: palette,
                            activeTab: activeTab,
                            onOpenDrawer: { withAnimation(.easeOut(duration: 0.18)) { showDrawer = true } },
                            onCompose: { showCompose = true },
                            onSearch: {
                                searchInitialTab = 0
                                showSearch = true
                            },
                            onRightAction: {
                                if activeTab == .pulse {
                                    showToast("Notifications opened")
                                } else if activeTab == .squads {
                                    searchInitialTab = 3
                                    showSearch = true
                                }
                            }
                        )
                    }

                    Group {
                        if showProfile {
                            ProfileView(
                                palette: palette,
                                campus: campus,
                                userName: userName,
                                userHandle: userHandle,
                                posts: posts.filter { !userHandle.isEmpty && $0.handle == userHandle },
                                onBack: {
                                    navBarHidden = false
                                    showProfile = false
                                },
                                onOpenPremium: { showPremium = true },
                                onNavScroll: { hidden in
                                    withAnimation(.timingCurve(0.22, 1, 0.36, 1, duration: 0.24)) {
                                        navBarHidden = hidden
                                    }
                                },
                                onToast: showToast
                            )
                        } else {
                            switch activeTab {
                            case .pulse: PulseFeedView(palette: palette, posts: $posts, campus: campus, userHandle: userHandle, openPostId: $openPulsePostId)
                            case .squads: SquadsView(palette: palette, threads: $threads, openPostId: $openSquadPostId)
                            case .vibe: VibeMatchView(palette: palette, campus: campus)
                            case .reels: ReelsView(palette: palette, reels: $reels, dataSaver: dataSaver)
                            case .chat:
                                ChatHubView(
                                    palette: palette,
                                    threads: $chats,
                                    onOpenProfile: { _, _ in showProfile = true },
                                    onThreadOpenChange: { open in
                                        chatRoomOpen = open
                                        if open { showDrawer = false }
                                    }
                                )
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                .background(palette.bgCanvas)

                // Floating borderless BottomTabBar (slides out on Profile scroll)
                if showBottomBar {
                    BottomTabBar(
                        palette: palette,
                        activeTab: $activeTab,
                        unreadMessages: unreadChats,
                        onSelectTab: { tab in
                            showProfile = false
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

                // Bottom snackbar toast anchored cleanly above BottomTabBar
                if let msg = toastMsg {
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
                    .padding(.horizontal, 16)
                    .padding(.bottom, (showBottomBar && !navBarHidden) ? (DesignTokens.bottomBarHeight + 12) : 14)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .onTapGesture { withAnimation(.easeOut(duration: 0.16)) { toastMsg = nil } }
                }
            }
            .simultaneousGesture(
                DragGesture(minimumDistance: 20, coordinateSpace: .local)
                    .onEnded { value in
                        if drawerAllowed && !showDrawer && value.startLocation.x <= 28 &&
                            value.translation.width >= 56 && abs(value.translation.height) < 40 {
                            withAnimation(.easeOut(duration: 0.18)) { showDrawer = true }
                        }
                    }
            )
            .onChange(of: activeTab) { _ in
                if !drawerAllowed && showDrawer { showDrawer = false }
            }
            .onChange(of: showProfile) { _ in
                if showProfile && showDrawer { showDrawer = false }
            }

            // X-Style Slide-Out Left Drawer (v18.1 menu, zero Escrow/SOS/Quick Hide)
            if showDrawer && drawerAllowed {
                Color.black.opacity(0.6)
                    .ignoresSafeArea()
                    .onTapGesture { withAnimation(.easeOut(duration: 0.16)) { showDrawer = false } }

                VStack(alignment: .leading, spacing: 0) {
                    Button {
                        showDrawer = false
                        navBarHidden = false
                        showProfile = true
                    } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            KruzAvatar(initials: String((userName.isEmpty ? "K" : userName).prefix(2)).uppercased(), colorHex: 0x2E323B, imageName: nil, size: 46)
                            HStack(spacing: 4) {
                                Text(userName.isEmpty ? "Kruz User" : userName)
                                    .font(.system(size: 17, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                                Image(systemName: "checkmark.seal.fill")
                                    .font(.system(size: 13))
                                    .foregroundColor(palette.brand)
                            }
                            .padding(.top, 8)
                            Text(userHandle.isEmpty ? campus : "@\(userHandle) · \(campus)")
                                .font(.system(size: 13))
                                .foregroundColor(palette.inkMuted)
                            HStack(spacing: 12) {
                                (Text("0 ").fontWeight(.bold).foregroundColor(palette.inkPrimary) + Text("Following").foregroundColor(palette.inkMuted))
                                (Text("0 ").fontWeight(.bold).foregroundColor(palette.inkPrimary) + Text("Followers").foregroundColor(palette.inkMuted))
                            }
                            .font(.system(size: 13))
                            .padding(.top, 4)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(22)
                    }
                    .buttonStyle(.plain)

                    Divider().overlay(palette.borderHairline)

                    VStack(alignment: .leading, spacing: 0) {
                        Spacer(minLength: 4)
                        drawerRow(icon: "person", title: "Profile") { showDrawer = false; navBarHidden = false; showProfile = true }
                        Spacer(minLength: 4)
                        drawerRow(icon: "checkmark.seal", title: "Premium", trailing: "Active", trailingColor: palette.brand) {
                            showDrawer = false; showPremium = true
                        }
                        Spacer(minLength: 4)
                        drawerRow(icon: "chart.line.uptrend.xyaxis", title: "Creator Studio") {
                            showDrawer = false; showToast("Creator Studio opened")
                        }
                        Spacer(minLength: 4)
                        drawerRow(icon: "chart.bar", title: "Post Market") {
                            showDrawer = false; showToast("Post Market (KZ) opened")
                        }
                        Spacer(minLength: 4)
                        drawerRow(icon: "wallet.pass", title: "Wallet", trailing: String(format: "%.0f KZ", kzBalance)) {
                            showDrawer = false; showKzWallet = true
                        }
                        Spacer(minLength: 4)
                        drawerRow(icon: "bookmark", title: "Bookmarks") {
                            showDrawer = false; showProfile = true
                        }
                        Spacer(minLength: 4)
                        drawerRow(icon: "person.3", title: "Squads") {
                            showDrawer = false; showProfile = false; activeTab = .squads
                        }
                        Spacer(minLength: 4)
                        drawerRow(icon: "mappin.and.ellipse", title: "Campus", trailing: "\(campus) ›") {
                            showDrawer = false
                            showCampusPicker = true
                        }
                        Spacer(minLength: 4)
                        Divider().overlay(palette.borderHairline)
                        Spacer(minLength: 4)
                        drawerRow(icon: "gearshape", title: "Settings & Privacy") { showDrawer = false; showSettings = true }
                        Spacer(minLength: 4)
                    }
                    .padding(.horizontal, 22)
                    .frame(maxHeight: .infinity)

                    Divider().overlay(palette.borderHairline)
                    HStack {
                        // Clean icon-only monochrome 3-mode theme switcher (Black -> Dim -> Light)
                        Button {
                            let all = KruzThemeMode.allCases
                            let idx = (all.firstIndex(of: themeMode) ?? 0) + 1
                            withAnimation(.easeInOut(duration: 0.15)) {
                                themeMode = all[idx % all.count]
                            }
                            showToast("Theme: \(themeMode.rawValue)")
                        } label: {
                            Image(systemName: themeMode == .light ? "sun.max" : "moon")
                                .font(.system(size: 16, weight: .regular))
                                .foregroundColor(themeMode == .oled ? palette.inkSecondary : palette.inkPrimary)
                                .frame(width: 36, height: 36)
                                .background(Circle().fill(palette.bgCard))
                        }
                        .accessibilityLabel("Switch theme (\(themeMode.rawValue))")
                        .buttonStyle(.plain)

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
        .fullScreenCover(isPresented: $showSearch) {
            SearchView(
                palette: palette,
                posts: posts,
                reels: reels,
                squads: threads,
                initialTab: searchInitialTab,
                onOpenPost: { id in
                    showSearch = false
                    activeTab = .pulse
                    openPulsePostId = id
                },
                onOpenReel: {
                    showSearch = false
                    activeTab = .reels
                },
                onOpenSquad: { id in
                    showSearch = false
                    activeTab = .squads
                    openSquadPostId = id
                },
                onClose: { showSearch = false }
            )
        }
        .fullScreenCover(isPresented: $showCompose) {
            ComposeView(palette: palette, campus: campus)
        }
        .sheet(isPresented: $showPremium) {
            NavigationStack {
                VStack(alignment: .leading, spacing: 14) {
                    Text("Kruz Premium")
                        .font(.system(size: 24, weight: .heavy))
                        .foregroundColor(palette.inkPrimary)
                    Text("Verified coral seal, creator monetization tools, and priority campus discovery.")
                        .font(.system(size: 14.5))
                        .foregroundColor(palette.inkSecondary)
                    Spacer()
                }
                .padding(20)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.bgCanvas)
                .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { showPremium = false } } }
            }
        }
        .sheet(isPresented: $showKzWallet) {
            NavigationStack {
                VStack(alignment: .leading, spacing: 12) {
                    Text("Kruz Points (KZ)")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(palette.inkMuted)
                    Text(String(format: "%.2f KZ", kzBalance))
                        .font(.system(size: 32, weight: .heavy))
                        .foregroundColor(palette.inkPrimary)
                    Text("Non-cash in-app points · No cash conversion yet")
                        .font(.system(size: 13))
                        .foregroundColor(palette.inkMuted)
                    Spacer()
                }
                .padding(20)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.bgCanvas)
                .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { showKzWallet = false } } }
            }
        }
        .sheet(isPresented: $showCampusPicker) {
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
                        item.city.lowercased().contains(q) ||
                        item.category.lowercased().contains(q)
                    return catOk && qOk
                }
                VStack(spacing: 10) {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(palette.inkMuted)
                        TextField("Search university, acronym, or state...", text: $campusQuery)
                            .font(.system(size: 14))
                            .foregroundColor(palette.inkPrimary)
                        if !campusQuery.isEmpty {
                            Button { campusQuery = "" } label: {
                                Image(systemName: "xmark")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(palette.inkMuted)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 14)
                    .frame(height: 40)
                    .background(Capsule().fill(palette.bgSubtle))
                    .padding(.horizontal, 16)

                    HStack(spacing: 6) {
                        ForEach([("All", allCount), ("Federal", fedCount), ("State", stateCount), ("Private", privCount)], id: \.0) { pair in
                            let active = campusCategory == pair.0
                            Button { campusCategory = pair.0 } label: {
                                Text("\(pair.0) (\(pair.1))")
                                    .font(.system(size: 11, weight: active ? .bold : .semibold))
                                    .foregroundColor(active ? palette.btnSolidInk : palette.inkSecondary)
                                    .lineLimit(1)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(Capsule().fill(active ? palette.btnSolidBg : palette.bgSubtle))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)

                    ScrollView(showsIndicators: false) {
                        LazyVStack(spacing: 0) {
                            ForEach(filtered) { item in
                                let selected = campus.caseInsensitiveCompare(item.code) == .orderedSame
                                Button {
                                    campus = item.code
                                    showCampusPicker = false
                                    showToast("Switched campus to \(item.code)")
                                } label: {
                                    HStack(spacing: 12) {
                                        VStack(alignment: .leading, spacing: 2) {
                                            HStack(spacing: 6) {
                                                Text(item.code)
                                                    .font(.system(size: 14.5, weight: .bold))
                                                    .foregroundColor(palette.inkPrimary)
                                                if !item.studentsCount.isEmpty {
                                                    Text(item.studentsCount)
                                                        .font(.system(size: 11.5))
                                                        .foregroundColor(palette.inkMuted)
                                                }
                                                if item.category != "All" {
                                                    Text(item.category)
                                                        .font(.system(size: 10, weight: .semibold))
                                                        .foregroundColor(palette.inkSecondary)
                                                        .padding(.horizontal, 6)
                                                        .padding(.vertical, 2)
                                                        .background(Capsule().fill(palette.bgSubtle))
                                                }
                                            }
                                            Text("\(item.fullName) · \(item.city)")
                                                .font(.system(size: 12.5))
                                                .foregroundColor(palette.inkSecondary)
                                                .lineLimit(1)
                                        }
                                        Spacer()
                                        if selected {
                                            Image(systemName: "checkmark")
                                                .font(.system(size: 13, weight: .bold))
                                                .foregroundColor(palette.brand)
                                        }
                                    }
                                    .padding(.horizontal, 18)
                                    .padding(.vertical, 11)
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
                .toolbar {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button("Done") { showCampusPicker = false }
                    }
                }
            }
        }
        .sheet(isPresented: $showSettings) {
            NavigationStack {
                Form {
                    Picker("Appearance", selection: $themeMode) {
                        ForEach(KruzThemeMode.allCases) { mode in Text(mode.rawValue).tag(mode) }
                    }
                    Toggle("Data Saver Mode", isOn: $dataSaver)
                    Button("Log out", role: .destructive) {
                        showSettings = false
                        showProfile = false
                        showDrawer = false
                        authStage = "welcome"
                    }
                }
                .navigationTitle("Settings")
                .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { showSettings = false } } }
            }
        }
        .overlay {
            if showSplash {
                KruzSplashOverlayView(palette: palette) {
                    showSplash = false
                }
            }
        }
            }
        }
        .overlay {
            if showColdLaunchSplash {
                KruzSplashOverlay(palette: palette) {
                    showColdLaunchSplash = false
                }
            }
        }
    }

    private func drawerRow(icon: String, title: String, trailing: String? = nil, trailingColor: Color? = nil, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image(systemName: icon)
                    .font(.system(size: 18))
                    .foregroundColor(palette.inkPrimary)
                    .frame(width: 24)
                Text(title)
                    .font(.system(size: 15.5, weight: .semibold))
                    .foregroundColor(palette.inkPrimary)
                Spacer()
                if let trailing = trailing {
                    Text(trailing)
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundColor(trailingColor ?? palette.inkMuted)
                }
            }
        }
        .buttonStyle(.plain)
    }
}
