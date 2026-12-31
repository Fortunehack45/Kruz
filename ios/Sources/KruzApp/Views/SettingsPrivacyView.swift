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

    var body: some View {
        NavigationStack {
            List {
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
            .searchable(text: $query, prompt: "Search settings")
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
        .presentationDetents([.medium])
    }
}
