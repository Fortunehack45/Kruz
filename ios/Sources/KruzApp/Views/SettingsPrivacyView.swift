import SwiftUI

/// Full-Screen X-Style Settings & Privacy Page matching Android `SettingsPrivacySheet.kt`:
/// Account, Org Affiliates, Privacy & AI Permissions, 16-Key Notification Prefs + Test Push,
/// Display / Theme / Data Saver / Avatar Shape, Account Switcher, and Log out.
struct SettingsPrivacyView: View {
    let palette: KruzPalette
    let campus: String
    let profile: KruzUserProfile
    let userEmail: String
    @Binding var themeMode: KruzThemeMode
    @Binding var dataSaver: Bool
    @Binding var isSquareAvatar: Bool
    @Binding var aiSwitches: [AiAgentSwitchItem]
    @Binding var notifPrefs: NotificationPrefs
    let onOpenPremium: () -> Void
    let onSwitchAccount: (KruzBackendClient.SavedIOSAccount) -> Void
    let onLogout: () -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var query = ""
    @State private var showAccountSwitcher = false
    @State private var affiliateHandle = ""
    @State private var affiliates: [[String: Any]] = []
    @State private var testingPush = false
    @ObservedObject private var pushManager = KruzPushManager.shared

    private struct SettingsSearchItem: Identifiable {
        let id: String
        let sectionTitle: String
        let title: String
        let subtitle: String
        let target: SettingsSearchTarget
        let keywords: [String]
    }

    private enum SettingsSearchTarget {
        case account, switchAccount, orgAffiliates, devices, dmPrivacy, notifications, aiPrivacy, display, premium, about, logout
    }

    private var queryTokens: [String] {
        query.trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
            .split(whereSeparator: { $0.isWhitespace })
            .map(String.init)
    }

    private var isSearching: Bool { !queryTokens.isEmpty }

    private var searchItems: [SettingsSearchItem] {
        var items: [SettingsSearchItem] = [
            // Account
            SettingsSearchItem(id: "acc-name", sectionTitle: "Account", title: "Display Name", subtitle: profile.displayName, target: .account, keywords: ["name", "profile", "identity"]),
            SettingsSearchItem(id: "acc-handle", sectionTitle: "Account", title: "Username", subtitle: "@\(profile.handle)", target: .account, keywords: ["handle", "username", "@"]),
            SettingsSearchItem(id: "acc-email", sectionTitle: "Account", title: "Email", subtitle: userEmail.isEmpty ? "Not set" : userEmail, target: .account, keywords: ["email", "mail", "login"]),
            SettingsSearchItem(id: "acc-campus", sectionTitle: "Account", title: "Campus", subtitle: profile.campus, target: .account, keywords: ["school", "university", "campus"]),
            SettingsSearchItem(id: "acc-reset", sectionTitle: "Account", title: "Send Password Reset Email", subtitle: "Reset your password via email", target: .account, keywords: ["password", "reset", "security", "forgot"]),
            SettingsSearchItem(id: "acc-switch", sectionTitle: "Account", title: "Switch Account", subtitle: "Manage up to \(KruzBackendClient.maxSavedAccounts) saved accounts", target: .switchAccount, keywords: ["switch", "add account", "multi", "accounts"]),
            // Security & Privacy
            SettingsSearchItem(id: "dev-active", sectionTitle: "Devices & Active Sessions", title: "Active Logged-in Devices", subtitle: "Inspect devices & sign out remotely", target: .devices, keywords: ["device", "devices", "session", "sessions", "login", "remote", "revoke", "security", "logout all"]),
            SettingsSearchItem(id: "dm-who", sectionTitle: "Direct Messages", title: "Who can message you", subtitle: "Everyone, verified, campus, following, mutuals, subscribers or no one", target: .dmPrivacy, keywords: ["dm", "dms", "message", "messages", "inbox", "mutuals", "verified", "nobody"]),
            SettingsSearchItem(id: "dm-age", sectionTitle: "Direct Messages", title: "Minimum account age", subtitle: "Block throwaway accounts (Any age, 7+ days, 30+ days)", target: .dmPrivacy, keywords: ["spam", "age", "throwaway", "filter"]),
            SettingsSearchItem(id: "dm-route", sectionTitle: "Direct Messages", title: "Filter non-mutuals to Requests", subtitle: "Route unknown senders to Requests", target: .dmPrivacy, keywords: ["requests", "non-mutual", "filter"]),
            SettingsSearchItem(id: "dm-media", sectionTitle: "Direct Messages", title: "Allow media in requests", subtitle: "Photos, videos & voice notes in pending chats", target: .dmPrivacy, keywords: ["media", "requests", "photos", "videos"]),
            SettingsSearchItem(id: "dm-receipts", sectionTitle: "Direct Messages", title: "Read receipts in requests", subtitle: "Keep pending messages unseen until accepted", target: .dmPrivacy, keywords: ["read", "receipts", "seen"]),
            SettingsSearchItem(id: "dm-groups", sectionTitle: "Direct Messages", title: "Who can add you to groups", subtitle: "Control group chat invites", target: .dmPrivacy, keywords: ["group", "groups", "invite"]),
            // Notifications (all 16 controls + device push + contacts)
            SettingsSearchItem(id: "nt-push", sectionTitle: "Notifications", title: "Push Notifications & Test Push", subtitle: "Master switch, OS status & diagnostics", target: .notifications, keywords: ["push", "alerts", "test", "enable", "mute"]),
            SettingsSearchItem(id: "nt-posts", sectionTitle: "Notifications", title: "Posts from Followed Accounts", subtitle: "New posts, suggested posts & community posts", target: .notifications, keywords: ["posts", "following", "suggested", "community", "squad", "campus", "highlights"]),
            SettingsSearchItem(id: "nt-social", sectionTitle: "Notifications", title: "Mentions, Replies, Likes & Followers", subtitle: "Mentions, replies, likes, reposts, quotes, profile visits", target: .notifications, keywords: ["mentions", "replies", "likes", "reposts", "quotes", "followers", "profile visits", "votes"]),
            SettingsSearchItem(id: "nt-contacts", sectionTitle: "Notifications", title: "Contacts & Discovery", subtitle: "Sync contacts, Contacts Joined Kruz, delete synced contacts", target: .notifications, keywords: ["contacts", "sync", "discovery", "friends", "phonebook", "delete"]),
            SettingsSearchItem(id: "nt-msg", sectionTitle: "Notifications", title: "Direct & Group Messages", subtitle: "Chat, call & VibeMatch alerts", target: .notifications, keywords: ["dm", "messages", "calls", "vibematch", "spaces", "live"]),
            SettingsSearchItem(id: "nt-wallet", sectionTitle: "Notifications", title: "Wallet, Tips & Post Market", subtitle: "Monetization, payouts, verification & draft reminders", target: .notifications, keywords: ["wallet", "tips", "payouts", "market", "kz", "draft", "drafts", "reminder", "verification", "account"]),
            // Display
            SettingsSearchItem(id: "dsp-theme", sectionTitle: "Display & Media", title: "Appearance & Theme", subtitle: "Light, Dim, Black (currently \(themeMode.rawValue))", target: .display, keywords: ["appearance", "theme", "dark", "light", "dim", "black", "oled", "mode"]),
            SettingsSearchItem(id: "dsp-saver", sectionTitle: "Display & Media", title: "Data Saver Mode", subtitle: "Low bandwidth media & voice defaults", target: .display, keywords: ["data", "saver", "bandwidth", "360p", "video"]),
            // Resources
            SettingsSearchItem(id: "res-prem", sectionTitle: "Additional Resources", title: "Manage Kruz Premium", subtitle: "Verification & creator subscription tiers", target: .premium, keywords: ["premium", "pro", "verified", "subscription", "tier", "badge"]),
            SettingsSearchItem(id: "res-ver", sectionTitle: "Additional Resources", title: "Version", subtitle: "Kruz iOS 1.0", target: .about, keywords: ["version", "about", "info", "terms"]),
            SettingsSearchItem(id: "res-logout", sectionTitle: "Account", title: "Log out", subtitle: "Sign out of this account", target: .logout, keywords: ["logout", "log out", "sign out"]),
        ]
        if profile.tier.isOrg {
            items.append(SettingsSearchItem(id: "acc-aff", sectionTitle: "Account", title: "Organization Affiliates", subtitle: "Invite or remove affiliated accounts", target: .orgAffiliates, keywords: ["affiliate", "affiliates", "org", "organization", "invite", "badge"]))
            items.append(SettingsSearchItem(id: "dsp-sq", sectionTitle: "Display & Media", title: "Square Organization Avatar", subtitle: "Toggle square vs circle avatar frame", target: .display, keywords: ["square", "avatar", "shape", "org"]))
        }
        for sw in aiSwitches {
            items.append(SettingsSearchItem(
                id: "ai-\(sw.key)",
                sectionTitle: "Privacy & AI Permissions",
                title: sw.label,
                subtitle: sw.description,
                target: .aiPrivacy,
                keywords: ["ai", "agent", "privacy", "permissions", "data", sw.key]
            ))
        }
        return items
    }

    private var filteredSearchItems: [SettingsSearchItem] {
        let tokens = queryTokens
        guard !tokens.isEmpty else { return [] }
        return searchItems.filter { item in
            let hay = ([item.title, item.subtitle, item.sectionTitle] + item.keywords).joined(separator: " ").lowercased()
            return tokens.allSatisfy { hay.contains($0) }
        }
    }

    @ViewBuilder
    private func searchDestinationRow(_ item: SettingsSearchItem) -> some View {
        let label = VStack(alignment: .leading, spacing: 3) {
            HStack(spacing: 8) {
                Text(item.title)
                    .font(.system(size: 14.5, weight: .bold))
                    .foregroundColor(item.target == .logout ? .red : .primary)
                Text(item.sectionTitle)
                    .font(.system(size: 10.5, weight: .semibold))
                    .foregroundColor(.secondary)
                    .padding(.horizontal, 7).padding(.vertical, 2)
                    .background(Capsule().fill(palette.bgCard))
            }
            Text(item.subtitle)
                .font(.system(size: 12.5))
                .foregroundColor(.secondary)
                .lineLimit(2)
        }
        switch item.target {
        case .account:
            NavigationLink { accountDetailView } label: { label }
        case .orgAffiliates:
            NavigationLink { orgAffiliatesView } label: { label }
        case .devices:
            NavigationLink { devicesSessionsView } label: { label }
        case .dmPrivacy:
            NavigationLink { dmPrivacyView } label: { label }
        case .notifications:
            NavigationLink { notificationsPrefsView } label: { label }
        case .aiPrivacy:
            NavigationLink { aiPrivacyView } label: { label }
        case .display:
            NavigationLink { displaySettingsView } label: { label }
        case .switchAccount:
            Button { showAccountSwitcher = true } label: { label }
        case .premium:
            Button { dismiss(); onOpenPremium() } label: { label }
        case .about:
            label
        case .logout:
            Button(role: .destructive) { dismiss(); onLogout() } label: { label }
        }
    }

    private var displaySettingsView: some View {
        Form {
            Section("Appearance") {
                Picker("Appearance", selection: $themeMode) {
                    ForEach(KruzThemeMode.allCases) { mode in
                        Text(mode.rawValue).tag(mode)
                    }
                }
            }
            Section("Media") {
                Toggle("Data Saver Mode", isOn: $dataSaver)
                    .tint(palette.brand)
                if profile.tier.isOrg {
                    Toggle("Square Organization Avatar", isOn: $isSquareAvatar)
                        .tint(palette.brand)
                        .onChange(of: isSquareAvatar) { sq in
                            Task { _ = await KruzBackendClient.shared.updateProfile(["avatar_shape": sq ? "square" : "circle"]) }
                        }
                }
            }
        }
        .navigationTitle("Display & Media")
    }

    var body: some View {
        NavigationStack {
            List {
                if isSearching {
                    if filteredSearchItems.isEmpty {
                        Section {
                            VStack(spacing: 8) {
                                Text("No settings match \"\(query)\"")
                                    .font(.system(size: 14.5, weight: .bold))
                                Text("Try searching for theme, password, devices, push, DMs, AI, or data saver.")
                                    .font(.system(size: 12.5))
                                    .foregroundColor(.secondary)
                                    .multilineTextAlignment(.center)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 24)
                        }
                    } else {
                        Section("Settings (\(filteredSearchItems.count))") {
                            ForEach(filteredSearchItems) { item in
                                searchDestinationRow(item)
                            }
                        }
                    }
                } else {
                    // Your account
                    Section("Account") {
                        NavigationLink {
                            accountDetailView
                        } label: {
                            HStack(spacing: 12) {
                                KruzAvatar(
                                    initials: KruzSupabaseDataService.initials(from: profile.displayName),
                                    colorHex: 0x2E323B,
                                    avatarUrl: profile.avatarUrl,
                                    size: 42,
                                    isSquare: isSquareAvatar
                                )
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(profile.displayName).font(.system(size: 15, weight: .bold))
                                    Text("@\(profile.handle) · \(userEmail.isEmpty ? campus : userEmail)")
                                        .font(.system(size: 12.5)).foregroundColor(.secondary)
                                }
                            }
                        }

                        Button("Switch Account (\(KruzBackendClient.shared.listSavedAccounts().count)/\(KruzBackendClient.maxSavedAccounts))") {
                            showAccountSwitcher = true
                        }

                        if profile.tier.isOrg {
                            NavigationLink("Organization Affiliates") {
                                orgAffiliatesView
                            }
                        }
                    }

                    // Notifications (16-Key Prefs)
                    Section("Security & Privacy") {
                        NavigationLink("Devices & Active Sessions") {
                            devicesSessionsView
                        }
                        NavigationLink("Direct Messages") {
                            dmPrivacyView
                        }
                        NavigationLink("Notifications (16 controls)") {
                            notificationsPrefsView
                        }
                        NavigationLink("Privacy & AI Permissions") {
                            aiPrivacyView
                        }
                    }

                    // Display & Data Saver
                    Section("Display & Media") {
                        Picker("Appearance", selection: $themeMode) {
                            ForEach(KruzThemeMode.allCases) { mode in
                                Text(mode.rawValue).tag(mode)
                            }
                        }
                        Toggle("Data Saver Mode", isOn: $dataSaver)
                            .tint(palette.brand)
                        if profile.tier.isOrg {
                            Toggle("Square Organization Avatar", isOn: $isSquareAvatar)
                                .tint(palette.brand)
                                .onChange(of: isSquareAvatar) { sq in
                                    Task { _ = await KruzBackendClient.shared.updateProfile(["avatar_shape": sq ? "square" : "circle"]) }
                                }
                        }
                    }

                    // Additional Resources
                    Section("Additional Resources") {
                        Button("Manage Kruz Premium") {
                            dismiss()
                            onOpenPremium()
                        }
                        LabeledContent("Version", value: "Kruz iOS 1.0")
                    }

                    Section {
                        Button("Log out", role: .destructive) {
                            dismiss()
                            onLogout()
                        }
                    }
                }
            }
            .searchable(text: $query, prompt: "Search settings & options")
            .navigationTitle("Settings & Privacy")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
        }
        .sheet(isPresented: $showAccountSwitcher) {
            accountSwitcherSheet
        }
    }

    private var accountDetailView: some View {
        Form {
            Section("Identity") {
                LabeledContent("Display Name", value: profile.displayName)
                LabeledContent("Username", value: "@\(profile.handle)")
                LabeledContent("Email", value: userEmail.isEmpty ? "Not set" : userEmail)
                LabeledContent("Campus", value: profile.campus)
                LabeledContent("Plan", value: profile.tier.label)
            }
            Section("Security") {
                Button("Send Password Reset Email") {
                    guard userEmail.contains("@") else {
                        onToast("No email on file for this account.")
                        return
                    }
                    Task {
                        let ok = await KruzBackendClient.shared.sendPasswordResetEmail(userEmail)
                        await MainActor.run {
                            onToast(ok ? "Password reset email sent" : "Could not send reset email")
                        }
                    }
                }
            }
        }
        .navigationTitle("Your Account")
    }

    private var orgAffiliatesView: some View {
        Form {
            Section {
                TextField("@username to invite", text: $affiliateHandle)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                Button("Send Affiliate Invite") {
                    let h = affiliateHandle.trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
                    guard !h.isEmpty else { return }
                    Task {
                        let ok = await KruzBackendClient.shared.inviteOrgAffiliate(handle: h)
                        let updated = await KruzBackendClient.shared.listOrgAffiliates()
                        await MainActor.run {
                            affiliates = updated
                            affiliateHandle = ""
                            onToast(ok ? "Invited @\(h)" : "Could not invite @\(h). Must be Premium or higher and not affiliated elsewhere.")
                        }
                    }
                }
            } header: {
                Text("Invite Affiliate Account")
            } footer: {
                Text("Only Premium or higher accounts not already affiliated with another organization can receive an affiliate badge. Each user can hold one affiliation at a time.")
            }
            Section("Current Affiliates (\(affiliates.count))") {
                if affiliates.isEmpty {
                    Text("No affiliates yet.").foregroundColor(.secondary)
                } else {
                    ForEach(Array(affiliates.enumerated()), id: \.offset) { _, aff in
                        let h = (aff["handle"] as? String) ?? "user"
                        let dName = (aff["display_name"] as? String) ?? h
                        let st = ((aff["status"] as? String) ?? "pending").lowercased()
                        let isAffiliated = st == "accepted" || st == "verified"
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(dName).font(.system(size: 14, weight: .bold))
                                Text("@\(h) · \(isAffiliated ? "Affiliated" : "Invite pending")")
                                    .font(.system(size: 12))
                                    .foregroundColor(isAffiliated ? palette.emerald : .secondary)
                            }
                            Spacer()
                            Button("Remove", role: .destructive) {
                                Task {
                                    _ = await KruzBackendClient.shared.removeOrgAffiliate(handle: h)
                                    let updated = await KruzBackendClient.shared.listOrgAffiliates()
                                    await MainActor.run { affiliates = updated }
                                }
                            }
                        }
                    }
                }
            }
        }
        .navigationTitle("Org Affiliates")
        .task {
            affiliates = await KruzBackendClient.shared.listOrgAffiliates()
        }
    }

    private var devicesSessionsView: some View {
        DevicesSessionsSettingsSubView(palette: palette, onLogout: {
            dismiss()
            onLogout()
        }, onToast: onToast)
    }

    private var notificationsPrefsView: some View {
        Form {
            Section("Device Push") {
                HStack {
                    Text("OS Notifications")
                    Spacer()
                    Text(pushManager.permissionGranted ? "Enabled" : "Off")
                        .foregroundColor(pushManager.permissionGranted ? palette.emerald : palette.amber)
                }
                if !pushManager.permissionGranted {
                    Button("Enable Push Notifications") {
                        pushManager.requestAuthorizationAndRegister()
                    }
                }
                Button(testingPush ? "Sending..." : "Send Test Push Notification") {
                    testingPush = true
                    Task {
                        let res = await KruzBackendClient.shared.sendTestPushNotification()
                        await MainActor.run {
                            testingPush = false
                            switch res {
                            case .success: onToast("Test push sent!")
                            case .failure(let err): onToast(KruzErrorFormatter.friendly(error: err))
                            }
                        }
                    }
                }
                .disabled(testingPush)
            }

            Section("Master & Feeds (16 Keys)") {
                prefToggle("Push Notifications", $notifPrefs.pushEnabled)
                prefToggle("Posts from Followed Accounts", $notifPrefs.posts)
                prefToggle("Suggested Posts", $notifPrefs.suggestedPosts)
                prefToggle("Community Posts", $notifPrefs.communityPosts)
                prefToggle("Campus Highlights", $notifPrefs.campusHighlights)
                prefToggle("Draft & Scheduled Reminders", $notifPrefs.draftReminders)
            }

            Section("Social & Visits") {
                prefToggle("Mentions & Replies", $notifPrefs.mentionsReplies)
                prefToggle("Likes, Reposts & Quotes", $notifPrefs.likesReposts)
                prefToggle("New Followers", $notifPrefs.newFollowers)
                prefToggle("Contacts Joined Kruz", $notifPrefs.contactJoined)
                prefToggle("Profile Visits", $notifPrefs.profileVisits)
            }

            Section("Contacts & Discovery") {
                Toggle("Sync Contacts", isOn: $contactsSyncEnabled)
                    .tint(palette.brand)
                    .onChange(of: contactsSyncEnabled) { enabled in
                        KruzContactsManager.setContactsSyncEnabled(enabled)
                        if enabled {
                            Task {
                                let res = await KruzContactsManager.requestAccessAndReadContacts()
                                if res.granted {
                                    let synced = await KruzBackendClient.shared.syncUserContacts(res.entries)
                                    if synced.ok { KruzContactsManager.markSyncedNow() }
                                    contactsMsg = synced.ok
                                        ? "Synced \(res.entries.count) contacts · \(synced.matchCount) on Kruz"
                                        : "Could not sync contacts right now."
                                } else {
                                    contactsMsg = "Contacts access was not granted."
                                }
                            }
                        } else {
                            contactsMsg = "Automatic contacts sync turned off."
                        }
                    }
                Button {
                    Task {
                        let res = await KruzContactsManager.requestAccessAndReadContacts()
                        if res.granted {
                            let synced = await KruzBackendClient.shared.syncUserContacts(res.entries)
                            if synced.ok { KruzContactsManager.markSyncedNow() }
                            contactsMsg = synced.ok
                                ? "Synced \(res.entries.count) contacts · \(synced.matchCount) on Kruz"
                                : "Could not sync contacts right now."
                        } else {
                            contactsMsg = "Contacts access was not granted."
                        }
                    }
                } label: {
                    Label("Sync contacts now", systemImage: "person.2.badge.plus")
                        .foregroundColor(palette.brand)
                }
                Button(role: .destructive) {
                    Task {
                        let ok = await KruzBackendClient.shared.deleteSyncedContacts()
                        contactsMsg = ok ? "Synced contacts deleted." : "Could not delete synced contacts."
                    }
                } label: {
                    Label("Delete synced contacts", systemImage: "trash")
                }
                if !contactsMsg.isEmpty {
                    Text(contactsMsg)
                        .font(.system(size: 12.5))
                        .foregroundColor(palette.inkMuted)
                }
            }

            Section("Messaging, Calls & Wallet") {
                prefToggle("Direct & Group Messages", $notifPrefs.directMessages)
                prefToggle("Calls & VibeMatch", $notifPrefs.vibeCalls)
                prefToggle("Live Audio Spaces", $notifPrefs.liveSpaces)
                prefToggle("Wallet, Tips & Post Market", $notifPrefs.walletMonetization)
                prefToggle("Account & Verification Alerts", $notifPrefs.accountAlerts)
            }
        }
        .navigationTitle("Notification Preferences")
    }

    private func prefToggle(_ title: String, _ binding: Binding<Bool>) -> some View {
        Toggle(title, isOn: binding)
            .tint(palette.brand)
            .onChange(of: binding.wrappedValue) { _ in
                Task { _ = await KruzBackendClient.shared.updateNotificationPreferences(notifPrefs) }
            }
    }

    @State private var dmSettings = KruzBackendClient.DmPrivacySettings()
    @State private var dmLoaded = false
    @State private var contactsSyncEnabled = KruzContactsManager.isContactsSyncEnabled
    @State private var contactsMsg = ""

    private var dmPrivacyView: some View {
        let policyOptions: [(String, String, String)] = [
            ("everyone", "Everyone", "Anyone on Kruz can message you"),
            ("verified", "Verified users", "Only verified accounts and people you follow"),
            ("campus", "Same campus", "Only people from your campus and people you follow"),
            ("following", "People you follow", "Only accounts you follow can start a new chat"),
            ("mutuals", "Mutual followers", "Only people who follow you back"),
            ("subscribers", "Subscribers & following", "Active paid subscribers and people you follow"),
            ("nobody", "No one", "Pause all new message requests"),
        ]
        return Form {
            Section("Who can message you") {
                ForEach(policyOptions, id: \.0) { opt in
                    Button {
                        let prev = dmSettings
                        dmSettings.dmPolicy = opt.0
                        let next = dmSettings
                        Task {
                            let ok = await KruzBackendClient.shared.updateDmPrivacySettings(next)
                            if !ok {
                                await MainActor.run { dmSettings = prev }
                            }
                        }
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(opt.1)
                                    .font(.system(size: 14.5, weight: .semibold))
                                    .foregroundColor(.primary)
                                Text(opt.2)
                                    .font(.system(size: 12))
                                    .foregroundColor(.secondary)
                            }
                            Spacer()
                            if dmSettings.dmPolicy == opt.0 {
                                Image(systemName: "checkmark.circle.fill")
                                    .foregroundColor(palette.brand)
                            }
                        }
                    }
                }
            }
            Section("Spam & request filters") {
                Picker("Minimum account age", selection: $dmSettings.minAccountAgeDays) {
                    Text("Any age").tag(0)
                    Text("7+ days").tag(7)
                    Text("30+ days").tag(30)
                }
                .onChange(of: dmSettings.minAccountAgeDays) { _ in
                    let next = dmSettings
                    Task { _ = await KruzBackendClient.shared.updateDmPrivacySettings(next) }
                }
                Toggle("Filter non-mutuals to Requests", isOn: $dmSettings.routeNonMutualsToRequests)
                    .tint(palette.brand)
                    .onChange(of: dmSettings.routeNonMutualsToRequests) { _ in
                        let next = dmSettings
                        Task { _ = await KruzBackendClient.shared.updateDmPrivacySettings(next) }
                    }
                Toggle("Allow media in requests", isOn: $dmSettings.allowMediaInRequests)
                    .tint(palette.brand)
                    .onChange(of: dmSettings.allowMediaInRequests) { _ in
                        let next = dmSettings
                        Task { _ = await KruzBackendClient.shared.updateDmPrivacySettings(next) }
                    }
                Toggle("Read receipts in requests", isOn: $dmSettings.readReceiptsInRequests)
                    .tint(palette.brand)
                    .onChange(of: dmSettings.readReceiptsInRequests) { _ in
                        let next = dmSettings
                        Task { _ = await KruzBackendClient.shared.updateDmPrivacySettings(next) }
                    }
            }
            Section("Who can add you to groups") {
                Picker("Group invites", selection: $dmSettings.allowGroupInvites) {
                    Text("Everyone").tag("everyone")
                    Text("Following").tag("following")
                    Text("Mutuals").tag("mutuals")
                    Text("No one").tag("nobody")
                }
                .onChange(of: dmSettings.allowGroupInvites) { _ in
                    let next = dmSettings
                    Task { _ = await KruzBackendClient.shared.updateDmPrivacySettings(next) }
                }
            }
        }
        .navigationTitle("Direct Messages")
        .task {
            guard !dmLoaded else { return }
            if let loaded = await KruzBackendClient.shared.getDmPrivacySettings() {
                await MainActor.run {
                    dmSettings = loaded
                    dmLoaded = true
                }
            }
        }
    }

    private var aiPrivacyView: some View {
        Form {
            Section("AI Agent Access Controls") {
                ForEach($aiSwitches) { $sw in
                    Toggle(isOn: $sw.enabled) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(sw.label).font(.system(size: 14.5, weight: .semibold))
                            Text(sw.description).font(.system(size: 12)).foregroundColor(.secondary)
                        }
                    }
                    .tint(palette.brand)
                    .onChange(of: sw.enabled) { _ in
                        var dict: [String: Bool] = [:]
                        for item in aiSwitches { dict[item.key] = item.enabled }
                        Task { _ = await KruzBackendClient.shared.updateProfile(["ai_preferences": dict]) }
                    }
                }
            }
        }
        .navigationTitle("Privacy & AI")
    }

    private var accountSwitcherSheet: some View {
        let saved = KruzBackendClient.shared.listSavedAccounts()
        return NavigationStack {
            List {
                if saved.isEmpty {
                    Text("No saved accounts yet. Sign in to save up to \(KruzBackendClient.maxSavedAccounts) accounts.")
                        .foregroundColor(.secondary)
                } else {
                    ForEach(saved) { acc in
                        Button {
                            onSwitchAccount(acc)
                            showAccountSwitcher = false
                            dismiss()
                        } label: {
                            HStack(spacing: 12) {
                                KruzAvatar(initials: String(acc.displayName.prefix(2)), colorHex: 0x2E323B, avatarUrl: acc.avatarUrl, size: 38, isSquare: acc.isSquareAvatar)
                                VStack(alignment: .leading) {
                                    Text(acc.displayName).font(.system(size: 14.5, weight: .bold))
                                    Text("@\(acc.handle)").font(.system(size: 12)).foregroundColor(.secondary)
                                }
                                Spacer()
                                if acc.userId == KruzBackendClient.shared.currentUserId {
                                    Image(systemName: "checkmark.circle.fill").foregroundColor(palette.brand)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Switch Account")
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { showAccountSwitcher = false } } }
        }
        .presentationDetents([.medium, .large])
    }
}
