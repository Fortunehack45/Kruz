import SwiftUI
import AVFoundation

/// Public Groups Discover & Join-by-Invite-Code Sheet + Seen-By Readers + Rich Attachment Bubbles.
struct DiscoverGroupsSheet: View {
    let palette: KruzPalette
    let onJoined: (String?) -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var query = ""
    @State private var inviteCode = ""
    @State private var groups: [[String: Any]] = []
    @State private var loading = true

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                HStack(spacing: 8) {
                    TextField("Enter group invite code...", text: $inviteCode)
                        .textInputAutocapitalization(.characters)
                        .padding(.horizontal, 12)
                        .frame(height: 40)
                        .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))
                    Button("Join") {
                        let code = inviteCode.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !code.isEmpty else { return }
                        Task {
                            let res = await KruzBackendClient.shared.joinGroupChat(inviteCode: code)
                            await MainActor.run {
                                switch res {
                                case .success(let obj):
                                    onToast("Joined group!")
                                    onJoined(obj["conversation_id"] as? String)
                                    dismiss()
                                case .failure(let err):
                                    onToast(KruzErrorFormatter.friendly(error: err))
                                }
                            }
                        }
                    }
                    .font(.system(size: 13.5, weight: .bold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 16)
                    .frame(height: 40)
                    .background(Capsule().fill(palette.brand))
                }
                .padding(.horizontal, 16)

                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass").foregroundColor(palette.inkMuted)
                    TextField("Search public groups...", text: $query)
                }
                .padding(.horizontal, 12)
                .frame(height: 38)
                .background(Capsule().fill(palette.bgSubtle))
                .padding(.horizontal, 16)

                if loading {
                    Spacer()
                    ProgressView("Loading public groups...")
                    Spacer()
                } else {
                    List {
                        let q = query.trimmingCharacters(in: .whitespaces).lowercased()
                        let filtered = groups.filter { g in
                            let t = (g["title"] as? String ?? "").lowercased()
                            let d = (g["description"] as? String ?? "").lowercased()
                            return q.isEmpty || t.contains(q) || d.contains(q)
                        }
                        ForEach(Array(filtered.enumerated()), id: \.offset) { _, g in
                            let cid = (g["id"] as? String) ?? ""
                            let title = (g["title"] as? String) ?? "Group"
                            let desc = (g["description"] as? String) ?? ""
                            let count = (g["members_count"] as? Int) ?? 0
                            HStack(spacing: 12) {
                                KruzAvatar(initials: String(title.prefix(2)).uppercased(), colorHex: 0x2E323B, avatarUrl: g["avatar_url"] as? String, size: 42, isSquare: true)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(title).font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                    Text("\(count) members\(desc.isEmpty ? "" : " · \(desc)")")
                                        .font(.system(size: 12)).foregroundColor(palette.inkMuted).lineLimit(1)
                                }
                                Spacer()
                                Button("Join") {
                                    Task {
                                        let res = await KruzBackendClient.shared.joinGroupChat(conversationId: cid)
                                        await MainActor.run {
                                            switch res {
                                            case .success:
                                                onToast("Joined \(title)")
                                                onJoined(cid)
                                                dismiss()
                                            case .failure(let err):
                                                onToast(KruzErrorFormatter.friendly(error: err))
                                            }
                                        }
                                    }
                                }
                                .font(.system(size: 12.5, weight: .bold))
                                .foregroundColor(.white)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 6)
                                .background(Capsule().fill(palette.brand))
                            }
                        }
                    }
                    .listStyle(.plain)
                }
            }
            .padding(.top, 10)
            .background(palette.bgCanvas)
            .navigationTitle("Discover Groups")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
            .task {
                groups = await KruzBackendClient.shared.fetchTable(
                    "conversations",
                    query: "select=id,title,description,avatar_url,members_count,invite_code&kind=eq.group&is_public=eq.true&order=members_count.desc&limit=40"
                )
                loading = false
            }
        }
        .presentationDetents([.medium, .large])
    }
}

struct MessageReadersSheet: View {
    let palette: KruzPalette
    let messageId: String
    @Environment(\.dismiss) private var dismiss
    @State private var readers: [MessageReaderItem] = []
    @State private var loading = true

    var body: some View {
        NavigationStack {
            List {
                if loading {
                    ProgressView("Loading readers...")
                } else if readers.isEmpty {
                    Text("No read receipts yet.").foregroundColor(.secondary)
                } else {
                    ForEach(readers) { r in
                        HStack(spacing: 10) {
                            KruzAvatar(initials: String(r.displayName.prefix(2)), colorHex: 0x2E323B, avatarUrl: r.avatarUrl, size: 36, isSquare: r.isSquareAvatar)
                            VStack(alignment: .leading) {
                                Text(r.displayName).font(.system(size: 14, weight: .bold))
                                Text("@\(r.handle) · \(r.readAt)").font(.system(size: 12)).foregroundColor(.secondary)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Seen by")
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
            .task {
                if let res = await KruzBackendClient.shared.listMessageReaders(messageId: messageId),
                   let arr = res["readers"] as? [[String: Any]] {
                    readers = arr.compactMap { r in
                        guard let uid = r["user_id"] as? String else { return nil }
                        let tier = SubscriptionTier.parse(r["account_tier"] as? String)
                        let shape = ((r["avatar_shape"] as? String) ?? (tier.isOrg ? "square" : "circle")).lowercased()
                        return MessageReaderItem(
                            userId: uid,
                            handle: (r["handle"] as? String) ?? "user",
                            displayName: (r["display_name"] as? String) ?? "Member",
                            avatarUrl: r["avatar_url"] as? String,
                            isSquareAvatar: tier.isOrg && shape == "square",
                            readAt: KruzSupabaseDataService.relativeTime(from: r["read_at"] as? String)
                        )
                    }
                }
                loading = false
            }
        }
        .presentationDetents([.medium])
    }
}

struct ChatRichBubbleContent: View {
    let palette: KruzPalette
    let message: ChatMessageItem
    let isMine: Bool
    var onOpenPost: (String, String) -> Void = { _, _ -> Void in }
    var onOpenMedia: (String) -> Void = { _ in }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let sr = message.storyReply {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Replied to \(sr.authorName)'s story")
                        .font(.system(size: 10.5, weight: .bold))
                        .foregroundColor(isMine ? .white.opacity(0.8) : palette.brand)
                    if !sr.caption.isEmpty || !sr.textOverlay.isEmpty {
                        Text(sr.textOverlay.isEmpty ? sr.caption : sr.textOverlay)
                            .font(.system(size: 11.5))
                            .foregroundColor(isMine ? .white.opacity(0.85) : palette.inkSecondary)
                            .lineLimit(2)
                    }
                }
                .padding(8)
                .background(RoundedRectangle(cornerRadius: 10).fill(Color.black.opacity(0.18)))
            }

            if message.isVoiceNote {
                HStack(spacing: 8) {
                    Image(systemName: "waveform")
                        .font(.system(size: 16, weight: .bold))
                    Text("Voice note · \(message.voiceDuration ?? "0:08")")
                        .font(.system(size: 13.5, weight: .semibold))
                }
                .foregroundColor(isMine ? .white : palette.inkPrimary)
            }

            if let mUrl = message.mediaUrl, !mUrl.isEmpty, !message.isVoiceNote {
                Button { onOpenMedia(mUrl) } label: {
                    KruzMediaFrame(urlString: mUrl, isVideo: message.mediaType == "video")
                        .frame(maxWidth: 220)
                }
                .buttonStyle(.plain)
            }

            if let att = message.attachment {
                if att.kind == "wallet_transfer" {
                    HStack(spacing: 8) {
                        Image(systemName: "nairasign.circle.fill")
                            .font(.system(size: 20))
                            .foregroundColor(palette.emerald)
                        VStack(alignment: .leading, spacing: 1) {
                            Text("₦\(String(format: "%.2f", Double(att.amountKobo) / 100.0))")
                                .font(.system(size: 15, weight: .heavy))
                                .foregroundColor(isMine ? .white : palette.inkPrimary)
                            Text(att.note ?? "Wallet transfer")
                                .font(.system(size: 11.5))
                                .foregroundColor(isMine ? .white.opacity(0.8) : palette.inkMuted)
                        }
                    }
                    .padding(10)
                    .background(RoundedRectangle(cornerRadius: 12).fill(Color.black.opacity(0.18)))
                } else if att.kind == "location" {
                    HStack(spacing: 8) {
                        Image(systemName: "mappin.and.ellipse").foregroundColor(palette.brand)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(att.label ?? "Campus Location")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(isMine ? .white : palette.inkPrimary)
                            if let addr = att.address, !addr.isEmpty {
                                Text(addr).font(.system(size: 11)).foregroundColor(isMine ? .white.opacity(0.8) : palette.inkMuted)
                            }
                        }
                    }
                    .padding(10)
                    .background(RoundedRectangle(cornerRadius: 12).fill(Color.black.opacity(0.18)))
                } else if att.kind == "post", let pid = att.postId {
                    Button { onOpenPost(att.postKind ?? "pulse", pid) } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("@\(att.authorHandle ?? "kruz")")
                                .font(.system(size: 11.5, weight: .bold))
                                .foregroundColor(isMine ? .white : palette.brand)
                            Text(att.body ?? "Shared post")
                                .font(.system(size: 12.5))
                                .foregroundColor(isMine ? .white.opacity(0.92) : palette.inkPrimary)
                                .lineLimit(3)
                        }
                        .padding(10)
                        .background(RoundedRectangle(cornerRadius: 12).fill(Color.black.opacity(0.18)))
                    }
                    .buttonStyle(.plain)
                }
            }

            let cleanText = message.linkPreview != nil
                ? kruzStripPreviewURL(from: message.text, previewUrl: message.linkPreview?.url)
                : message.text
            if !cleanText.isEmpty {
                Text(cleanText)
                    .font(.system(size: 14.5))
                    .foregroundColor(isMine ? .white : palette.inkPrimary)
            }
            if let lp = message.linkPreview {
                KruzLinkPreviewCard(palette: palette, preview: lp, compact: true)
                    .frame(maxWidth: 250)
            }
        }
    }
}

struct SquareManageSheet: View {
    let palette: KruzPalette
    var onUpdated: (() -> Void)? = nil
    var onToast: ((String) -> Void)? = nil
    @Environment(\.dismiss) private var dismiss

    @State private var tab = 0
    @State private var loading = true
    @State private var saving = false
    @State private var canAdmin = false
    @State private var title = "The Square"
    @State private var description = ""
    @State private var avatarUrl = ""
    @State private var slowMode = 0
    @State private var readOnly = false
    @State private var members: [[String: Any]] = []
    @State private var bans: [[String: Any]] = []
    @State private var memberQuery = ""

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                Picker("Tab", selection: $tab) {
                    if canAdmin { Text("Settings").tag(0) }
                    Text("Members (\(members.count))").tag(1)
                    Text("Banned (\(bans.count))").tag(2)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)

                if loading {
                    ProgressView().padding(32)
                    Spacer()
                } else if tab == 0 && canAdmin {
                    Form {
                        Section("Room Details") {
                            TextField("Room name", text: $title)
                            TextField("Description", text: $description)
                            TextField("Profile image URL", text: $avatarUrl)
                                .textInputAutocapitalization(.never)
                        }
                        Section("Slow Mode") {
                            Picker("Slow mode", selection: $slowMode) {
                                Text("Off").tag(0)
                                Text("5s").tag(5)
                                Text("15s").tag(15)
                                Text("30s").tag(30)
                                Text("60s").tag(60)
                            }
                            .pickerStyle(.segmented)
                        }
                        Section {
                            Toggle("Read-only lock", isOn: $readOnly)
                        } footer: {
                            Text("When enabled, only admins and moderators can send messages.")
                        }
                        Section {
                            Button {
                                saveSettings()
                            } label: {
                                Text(saving ? "Saving..." : "Save changes")
                                    .frame(maxWidth: .infinity)
                                    .font(.system(size: 15, weight: .bold))
                            }
                            .disabled(saving)
                        }
                    }
                } else if tab == 1 {
                    HStack(spacing: 8) {
                        TextField("Search @handle...", text: $memberQuery)
                            .textFieldStyle(.roundedBorder)
                            .textInputAutocapitalization(.never)
                        Button("Find") { loadOverview(query: memberQuery) }
                    }
                    .padding(.horizontal, 16)

                    List(Array(members.enumerated()), id: \.offset) { _, m in
                        let uid = (m["user_id"] as? String) ?? ""
                        let handle = (m["handle"] as? String) ?? ""
                        let name = (m["display_name"] as? String) ?? handle
                        let role = (m["role"] as? String) ?? "member"
                        let isAdminRole = (role == "admin" || role == "owner")
                        VStack(alignment: .leading, spacing: 6) {
                            Text("\(name) (@\(handle)) · \(role)")
                                .font(.system(size: 14, weight: .bold))
                            if !isAdminRole && !uid.isEmpty {
                                HStack(spacing: 12) {
                                    if canAdmin {
                                        Button(role == "mod" ? "Demote" : "Make Mod") {
                                            act(userId: uid, handle: handle, action: role == "mod" ? "demote_mod" : "promote_mod")
                                        }
                                        .font(.system(size: 12, weight: .bold))
                                    }
                                    Button("Timeout 1h") {
                                        act(userId: uid, handle: handle, action: "mute", durationMinutes: 60)
                                    }
                                    .font(.system(size: 12, weight: .semibold))
                                    Button("Remove & Ban", role: .destructive) {
                                        act(userId: uid, handle: handle, action: "ban", reason: "Violation of room guidelines")
                                    }
                                    .font(.system(size: 12, weight: .bold))
                                }
                                .buttonStyle(.borderless)
                            }
                        }
                    }
                } else {
                    if bans.isEmpty {
                        Text("No banned accounts.")
                            .foregroundColor(palette.inkMuted)
                            .padding(32)
                        Spacer()
                    } else {
                        List(Array(bans.enumerated()), id: \.offset) { _, b in
                            let uid = (b["user_id"] as? String) ?? ""
                            let handle = (b["handle"] as? String) ?? ""
                            let reason = (b["reason"] as? String) ?? "Banned"
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("@\(handle)").font(.system(size: 14, weight: .bold))
                                    Text(reason).font(.system(size: 12)).foregroundColor(palette.inkMuted)
                                }
                                Spacer()
                                Button("Unban") {
                                    act(userId: uid, handle: handle, action: "unban")
                                }
                                .font(.system(size: 12.5, weight: .bold))
                            }
                        }
                    }
                }
            }
            .padding(.top, 10)
            .navigationTitle("Manage The Square")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
            .onAppear { loadOverview(query: "") }
        }
    }

    private func loadOverview(query: String) {
        loading = true
        Task {
            let res = await KruzBackendClient.shared.getTheSquareOverview(msgLimit: 20, memberQuery: query, memberLimit: 80)
            await MainActor.run {
                loading = false
                if case .success(let obj) = res {
                    canAdmin = (obj["can_admin"] as? Bool) ?? false
                    if let sq = obj["square"] as? [String: Any] {
                        title = (sq["title"] as? String) ?? "The Square"
                        description = (sq["description"] as? String) ?? ""
                        avatarUrl = (sq["avatar_url"] as? String) ?? ""
                        slowMode = (sq["slow_mode_seconds"] as? Int) ?? 0
                        readOnly = (sq["is_read_only"] as? Bool) ?? false
                    }
                    members = (obj["members"] as? [[String: Any]]) ?? []
                    bans = (obj["bans"] as? [[String: Any]]) ?? []
                    if !canAdmin && tab == 0 { tab = 1 }
                }
            }
        }
    }

    private func saveSettings() {
        saving = true
        Task {
            let res = await KruzBackendClient.shared.updateTheSquareSettings(
                title: title.trimmingCharacters(in: .whitespacesAndNewlines),
                description: description.trimmingCharacters(in: .whitespacesAndNewlines),
                avatarUrl: avatarUrl.trimmingCharacters(in: .whitespacesAndNewlines),
                slowModeSeconds: slowMode,
                isReadOnly: readOnly
            )
            await MainActor.run {
                saving = false
                switch res {
                case .success:
                    onToast?("The Square updated")
                    onUpdated?()
                case .failure(let err):
                    onToast?(err.localizedDescription)
                }
            }
        }
    }

    private func act(userId: String, handle: String, action: String, durationMinutes: Int? = nil, reason: String = "") {
        Task {
            let res = await KruzBackendClient.shared.manageSquareMember(
                targetUserId: userId,
                action: action,
                durationMinutes: durationMinutes,
                reason: reason
            )
            await MainActor.run {
                switch res {
                case .success:
                    onToast?("Updated @\(handle)")
                    onUpdated?()
                    loadOverview(query: memberQuery)
                case .failure(let err):
                    onToast?(err.localizedDescription)
                }
            }
        }
    }
}
