import SwiftUI
import PhotosUI

/// Kruz Breathe Chat & Messaging UI — DMs, Public/Private Groups, Voice Notes,
/// Rich Attachments, Pinned Messages, Seen-by Readers, Mute/Snooze, iPad 2-Pane Split, and Real DM/Group Calls.
struct ChatHubView: View {
    let palette: KruzPalette
    @Binding var threads: [ChatThreadItem]
    let campus: String
    @Binding var openThreadId: String?
    var onOpenProfile: ((String, String) -> Void)? = nil
    var onOpenPost: ((String, String) -> Void)? = nil
    var onStartCallInConversation: ((_ thread: ChatThreadItem, _ callType: String) -> Void)? = nil
    var onThreadOpenChange: ((Bool) -> Void)? = nil
    var typingUsers: [TypingUserInfo] = []
    var onTypingSignal: ((_ conversationId: String, _ isTyping: Bool) -> Void)? = nil
    var onEnterRoom: ((String) -> Void)? = nil
    var onLeaveRoom: ((String) -> Void)? = nil
    var onRefreshChats: (() -> Void)? = nil
    var onToast: ((String) -> Void)? = nil

    @Environment(\.kruzLayoutMode) private var layoutMode
    @State private var filter = "All"
    @State private var pendingRequests: [KruzBackendClient.MessageRequestItem] = []
    @State private var requestBusyId: String? = nil
    @State private var query = ""
    @State private var showRoomInfo = false
    @State private var draft = ""
    @State private var draftLinkPreview: KruzLinkPreviewData? = nil
    @State private var draftDismissedPreviewURLs: Set<String> = []
    @State private var draftPreviewTask: Task<Void, Never>? = nil
    @State private var replyTarget: (id: String, author: String, text: String)? = nil
    @State private var editingMsgId: String? = nil
    @State private var dragOffsets: [String: CGFloat] = [:]

    @State private var showDiscoverGroups = false
    @State private var showCreateGroup = false
    @State private var showSquareManage = false
    @State private var slowModeLeft = 0
    @State private var slowModeTimer: Timer? = nil
    @State private var editingGroup: ChatThreadItem? = nil
    @State private var shareGroupTarget: ChatThreadItem? = nil
    @State private var readersMsgId: String? = nil
    @State private var showNewDmSheet = false
    @State private var dmSearch = ""
    @State private var dmPeople: [(id: String, name: String, handle: String, avatarUrl: String?, isSquare: Bool)] = []
    @State private var photoPickerItem: PhotosPickerItem? = nil
    @State private var recordingVoice = false
    @State private var voiceSeconds = 0
    @State private var voiceTimer: Timer? = nil
    @State private var showGifEmojiPicker = false
    @State private var inspectedStickerMsg: ChatMessageItem? = nil
    @State private var gifEmojiStartTab = "gif"
    @State private var lastTypingEmitAt: TimeInterval = 0
    @State private var lastTypingPushAt: [String: TimeInterval] = [:]
    @State private var typingIdleTask: Task<Void, Never>? = nil

    private let quickReactions = ["❤️", "😂", "🔥", "😮", "😢", "👍"]

    private func setRoom(_ id: String?) {
        let prev = openThreadId
        if let prev, prev != id {
            onLeaveRoom?(prev)
            typingIdleTask?.cancel()
            onTypingSignal?(prev, false)
        }
        openThreadId = id
        showRoomInfo = false
        replyTarget = nil
        editingMsgId = nil
        dragOffsets = [:]
        slowModeLeft = 0
        slowModeTimer?.invalidate()
        slowModeTimer = nil
        onThreadOpenChange?(id != nil)
        if let id {
            onEnterRoom?(id)
            Task {
                _ = await KruzBackendClient.shared.markConversationRead(conversationId: id)
                await syncOpenThreadMessages(id: id)
            }
        }
    }

    private func receiptRank(_ s: String?) -> Int {
        switch (s ?? "").lowercased() {
        case "seen": return 3
        case "delivered": return 2
        default: return 1
        }
    }

    private func syncOpenThreadMessages(id: String) async {
        let rows = await KruzBackendClient.shared.fetchConversationMessages(conversationId: id, limit: 120)
        guard !rows.isEmpty else { return }
        let myUid = KruzBackendClient.shared.currentUserId ?? ""
        let hasUnseenIncoming = rows.contains { r in
            let sid = (r["sender_id"] as? String) ?? ""
            let unsent = (r["unsent_at"] as? String).map { !$0.isEmpty } ?? false
            let st = ((r["status"] as? String) ?? "sent").lowercased()
            return !myUid.isEmpty && sid != myUid && !unsent && st != "seen"
        }
        if hasUnseenIncoming {
            _ = await KruzBackendClient.shared.markConversationRead(conversationId: id)
        }
        await MainActor.run {
            guard let ti = threads.firstIndex(where: { $0.id == id }) else { return }
            var existing = threads[ti].messages
            var changed = false
            for r in rows {
                guard let mid = r["id"] as? String else { continue }
                let sid = (r["sender_id"] as? String) ?? ""
                let isMe = !myUid.isEmpty && sid == myUid
                let rawMt = ((r["media_type"] as? String) ?? "").lowercased()
                let isVn = ((r["is_voice_note"] as? Bool) ?? false) || rawMt == "audio" || rawMt == "voice"
                let unsent = (r["unsent_at"] as? String).map { !$0.isEmpty } ?? false
                let edited = (r["edited_at"] as? String).map { !$0.isEmpty } ?? false
                let bodyText = unsent ? "" : ((r["body"] as? String) ?? "")
                let mediaUrl = r["media_url"] as? String
                let voiceDur = r["voice_duration"] as? String
                let rawStatus = (r["status"] as? String)?.lowercased() ?? "sent"
                let status = ["sent", "delivered", "seen"].contains(rawStatus) ? rawStatus : "sent"
                let createdIso = (r["created_at"] as? String) ?? ""

                if let ei = existing.firstIndex(where: { $0.id == mid }) {
                    let mergedStatus = receiptRank(status) >= receiptRank(existing[ei].status) ? status : existing[ei].status
                    if existing[ei].status != mergedStatus { existing[ei].status = mergedStatus; changed = true }
                    if existing[ei].unsent != unsent { existing[ei].unsent = unsent; changed = true }
                    if existing[ei].edited != edited && edited { existing[ei].edited = true; changed = true }
                    if existing[ei].text != bodyText { existing[ei].text = bodyText; changed = true }
                    if let mUrl = mediaUrl, !mUrl.isEmpty, existing[ei].mediaUrl != mUrl { existing[ei].mediaUrl = mUrl; changed = true }
                    if isVn && !existing[ei].isVoiceNote { existing[ei].isVoiceNote = true; changed = true }
                    if let vd = voiceDur, !vd.isEmpty, existing[ei].voiceDuration != vd { existing[ei].voiceDuration = vd; changed = true }
                    if !createdIso.isEmpty && existing[ei].createdAtIso.isEmpty { existing[ei].createdAtIso = createdIso; changed = true }
                } else {
                    if isMe, let oi = existing.firstIndex(where: {
                        $0.isMe && $0.createdAtIso.isEmpty && $0.isVoiceNote == isVn &&
                            ($0.text == bodyText || (mediaUrl != nil && $0.mediaUrl == mediaUrl))
                    }) {
                        existing[oi].id = mid
                        existing[oi].status = receiptRank(status) >= receiptRank(existing[oi].status) ? status : existing[oi].status
                        existing[oi].createdAtIso = createdIso
                        if let mUrl = mediaUrl, !mUrl.isEmpty { existing[oi].mediaUrl = mUrl }
                        changed = true
                        continue
                    }
                    existing.append(ChatMessageItem(
                        id: mid,
                        sender: isMe ? "me" : "them",
                        senderId: sid,
                        text: bodyText,
                        time: KruzSupabaseDataService.relativeTime(from: r["created_at"] as? String),
                        isMe: isMe,
                        mediaUrl: mediaUrl,
                        mediaType: r["media_type"] as? String,
                        isVoiceNote: isVn,
                        voiceDuration: voiceDur,
                        edited: edited,
                        unsent: unsent,
                        status: status,
                        createdAtIso: createdIso
                    ))
                    changed = true
                }
            }
            var maxOutRank = 1
            for idx in stride(from: existing.count - 1, through: 0, by: -1) {
                if existing[idx].isMe && !existing[idx].unsent {
                    let r = receiptRank(existing[idx].status)
                    if r > maxOutRank {
                        maxOutRank = r
                    } else if r < maxOutRank {
                        existing[idx].status = maxOutRank == 3 ? "seen" : "delivered"
                        changed = true
                    }
                }
            }
            if changed {
                var seen = Set<String>()
                existing = existing.filter { seen.insert($0.id).inserted }
                existing.sort { a, b in
                    let ka = a.createdAtIso.isEmpty ? "9999" : a.createdAtIso
                    let kb = b.createdAtIso.isEmpty ? "9999" : b.createdAtIso
                    return ka < kb
                }
                threads[ti].messages = existing
            }
        }
    }

    var body: some View {
        Group {
            if layoutMode == .expanded {
                HStack(spacing: 0) {
                    inboxView
                        .frame(width: 340)
                        .overlay(alignment: .trailing) { Rectangle().fill(palette.borderHairline).frame(width: 1) }

                    if let activeId = openThreadId, let idx = threads.firstIndex(where: { $0.id == activeId }) {
                        if showRoomInfo {
                            conversationInfoView(thread: $threads[idx])
                        } else {
                            chatRoomView(thread: $threads[idx])
                        }
                    } else {
                        VStack(spacing: 10) {
                            Image(systemName: "bubble.left.and.bubble.right")
                                .font(.system(size: 36))
                                .foregroundColor(palette.brand)
                            Text("Select a conversation")
                                .font(.system(size: 17, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                            Text("Choose a DM or campus group on the left, or start a new chat.")
                                .font(.system(size: 13))
                                .foregroundColor(palette.inkMuted)
                        }
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .background(palette.bgCanvas)
                    }
                }
            } else {
                if let activeId = openThreadId, let idx = threads.firstIndex(where: { $0.id == activeId }) {
                    if showRoomInfo {
                        conversationInfoView(thread: $threads[idx])
                    } else {
                        chatRoomView(thread: $threads[idx])
                    }
                } else {
                    inboxView
                }
            }
        }
        .task(id: openThreadId) {
            guard let cid = openThreadId, cid.count == 36 else { return }
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 5_000_000_000)
                if Task.isCancelled { break }
                await syncOpenThreadMessages(id: cid)
            }
        }
        .sheet(isPresented: $showDiscoverGroups) {
            DiscoverGroupsSheet(
                palette: palette,
                onJoined: { cid in
                    onRefreshChats?()
                    if let cid { setRoom(cid) }
                },
                onToast: { onToast?($0) }
            )
        }
        .sheet(isPresented: $showCreateGroup) {
            EntityEditorView(
                palette: palette,
                campus: campus,
                mode: .createGroup,
                onSaved: { onRefreshChats?() },
                onToast: { onToast?($0) }
            )
        }
        .sheet(isPresented: $showSquareManage) {
            SquareManageSheet(
                palette: palette,
                onUpdated: { onRefreshChats?() },
                onToast: { onToast?($0) }
            )
        }
        .sheet(item: $editingGroup) { grp in
            EntityEditorView(
                palette: palette,
                campus: campus,
                mode: .editGroup(grp),
                onSaved: { onRefreshChats?() },
                onToast: { onToast?($0) }
            )
        }
        .sheet(item: $shareGroupTarget) { grp in
            let codeOrId = grp.inviteCode.flatMap { $0.isEmpty ? nil : $0 } ?? grp.id
            let shareUrl = KruzBackendClient.shared.groupShareURL(codeOrId)
            let desc = grp.description.isEmpty ? "Join \(grp.name) on Kruz" : grp.description
            KruzShareSheet(
                palette: palette,
                title: "Share \(grp.name)",
                previewText: "\(grp.name) — \(desc)",
                shareURL: shareUrl,
                onToast: { onToast?($0) },
                onDismiss: { shareGroupTarget = nil }
            )
        }
        .sheet(isPresented: Binding(get: { readersMsgId != nil }, set: { if !$0 { readersMsgId = nil } })) {
            if let mid = readersMsgId {
                MessageReadersSheet(palette: palette, messageId: mid)
            }
        }
        .sheet(isPresented: $showNewDmSheet) {
            NavigationStack {
                VStack(spacing: 10) {
                    TextField("Search people by @handle...", text: $dmSearch)
                        .padding(10)
                        .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))
                        .padding(.horizontal, 16)
                        .onChange(of: dmSearch) { q in loadPeople(query: q) }
                    List(dmPeople, id: \.id) { person in
                        Button {
                            showNewDmSheet = false
                            Task {
                                if let cid = await KruzBackendClient.shared.startOrGetDm(otherUserId: person.id) {
                                    onRefreshChats?()
                                    await MainActor.run { setRoom(cid) }
                                }
                            }
                        } label: {
                            HStack(spacing: 10) {
                                KruzAvatar(initials: String(person.name.prefix(2)), colorHex: 0x2E323B, avatarUrl: person.avatarUrl, size: 36, isSquare: person.isSquare)
                                VStack(alignment: .leading) {
                                    Text(person.name).font(.system(size: 14.5, weight: .bold))
                                    Text("@\(person.handle)").font(.system(size: 12)).foregroundColor(.secondary)
                                }
                            }
                        }
                    }
                    .listStyle(.plain)
                }
                .navigationTitle("New Message")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { showNewDmSheet = false } } }
                .onAppear { loadPeople(query: "") }
            }
            .presentationDetents([.medium, .large])
        }
    }

    private func loadPeople(query: String) {
        let q = query.trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).lowercased()
        Task {
            let qs: String
            if q.isEmpty {
                qs = "select=id,handle,display_name,avatar_url,account_tier,avatar_shape&order=followers_count.desc&limit=20"
            } else {
                let enc = q.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? q
                qs = "select=id,handle,display_name,avatar_url,account_tier,avatar_shape&or=(handle.ilike.*\(enc)*,display_name.ilike.*\(enc)*)&limit=20"
            }
            let rows = await KruzBackendClient.shared.fetchTable("profiles", query: qs)
            let parsed: [(String, String, String, String?, Bool)] = rows.compactMap { r in
                guard let id = r["id"] as? String, id != KruzBackendClient.shared.currentUserId else { return nil }
                let h = (r["handle"] as? String) ?? "user"
                let n = (r["display_name"] as? String) ?? h
                let tier = SubscriptionTier.parse(r["account_tier"] as? String)
                let shape = ((r["avatar_shape"] as? String) ?? (tier.isOrg ? "square" : "circle")).lowercased()
                return (id, n, h, r["avatar_url"] as? String, tier.isOrg && shape == "square")
            }
            await MainActor.run { dmPeople = parsed }
        }
    }

    private func conversationInfoView(thread: Binding<ChatThreadItem>) -> some View {
        let t = thread.wrappedValue
        let handle = t.peerHandle ?? t.name.lowercased().replacingOccurrences(of: " ", with: "_")
        return VStack(spacing: 0) {
            HStack(spacing: 12) {
                Button { showRoomInfo = false } label: {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(palette.bgCard))
                }
                .buttonStyle(.plain)
                Text(t.type == "group" ? "Group info" : "Conversation info")
                    .font(.system(size: 18, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                Spacer()
                if t.type == "group" && t.isAdmin {
                    Button("Edit") { editingGroup = t }
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(palette.brand)
                }
            }
            .padding(.horizontal, 14)
            .frame(height: 56)

            ScrollView(showsIndicators: false) {
                VStack(spacing: 14) {
                    VStack(spacing: 6) {
                        KruzAvatar(initials: t.initials, colorHex: t.accentHex, imageName: t.avatarImage, avatarUrl: t.avatarUrl, size: 76, isSquare: t.isSquareAvatar)
                        HStack(spacing: 4) {
                            Text(t.name).font(.system(size: 20, weight: .heavy)).foregroundColor(palette.inkPrimary)
                            if t.verified { KruzVerifiedBadge(size: 14, isOrg: t.isOrg, isGov: t.isGov, palette: palette) }
                        }
                        if t.type == "group" {
                            Text("\(t.memberCount) members\(t.inviteCode.map { " · Code \($0)" } ?? "")")
                                .font(.system(size: 13)).foregroundColor(palette.inkMuted)
                        } else {
                            Text("@\(handle)").font(.system(size: 13.5)).foregroundColor(palette.inkMuted)
                        }
                    }
                    .padding(.vertical, 8)

                    HStack(spacing: 10) {
                        if t.type == "dm" {
                            infoButton(icon: "person", label: "Profile") {
                                showRoomInfo = false
                                onOpenProfile?(handle, t.name)
                            }
                        }
                        infoButton(icon: "phone.fill", label: "Voice") {
                            showRoomInfo = false
                            onStartCallInConversation?(t, "voice")
                        }
                        infoButton(icon: "video.fill", label: "Video") {
                            showRoomInfo = false
                            onStartCallInConversation?(t, "video")
                        }
                        Menu {
                            Button(t.muted ? "Unmute" : "Mute always") {
                                thread.wrappedValue.muted.toggle()
                                let m = thread.wrappedValue.muted
                                Task { _ = await KruzBackendClient.shared.setConversationMuted(conversationId: t.id, muted: m) }
                            }
                            Button("Snooze 1 hour") {
                                thread.wrappedValue.muted = true
                                Task { _ = await KruzBackendClient.shared.setConversationMuted(conversationId: t.id, muted: true, snoozeHours: 1) }
                            }
                            Button("Snooze 8 hours") {
                                thread.wrappedValue.muted = true
                                Task { _ = await KruzBackendClient.shared.setConversationMuted(conversationId: t.id, muted: true, snoozeHours: 8) }
                            }
                        } label: {
                            VStack(spacing: 5) {
                                Image(systemName: t.muted ? "bell.slash" : "bell").font(.system(size: 19))
                                Text(t.muted ? "Muted" : "Mute").font(.system(size: 12, weight: .semibold))
                            }
                            .foregroundColor(t.muted ? palette.brand : palette.inkPrimary)
                            .frame(maxWidth: .infinity).frame(height: 68)
                            .background(RoundedRectangle(cornerRadius: 16).fill(t.muted ? palette.brand.opacity(0.14) : palette.bgSubtle))
                        }
                    }

                    VStack(spacing: 0) {
                        Toggle(isOn: Binding(
                            get: { t.pinned },
                            set: { v in
                                thread.wrappedValue.pinned = v
                                Task { _ = await KruzBackendClient.shared.togglePinConversation(conversationId: t.id) }
                            }
                        )) {
                            Label("Pin conversation", systemImage: "pin")
                                .font(.system(size: 14.5, weight: .medium))
                                .foregroundColor(palette.inkPrimary)
                        }
                        .tint(palette.brand)
                        .padding(.horizontal, 16).padding(.vertical, 12)
                    }
                    .background(RoundedRectangle(cornerRadius: 18).fill(palette.bgSubtle))

                    if t.type == "group" && !t.isGlobalSquare {
                        VStack(spacing: 0) {
                            Toggle(isOn: Binding(
                                get: { t.notifyMemberJoins },
                                set: { nextVal in
                                    let prevVal = thread.wrappedValue.notifyMemberJoins
                                    thread.wrappedValue.notifyMemberJoins = nextVal
                                    Task {
                                        let res = await KruzBackendClient.shared.setGroupJoinNotifications(conversationId: t.id, enabled: nextVal)
                                        await MainActor.run {
                                            if case .failure = res {
                                                thread.wrappedValue.notifyMemberJoins = prevVal
                                                onToast?("Could not update member alert setting.")
                                            } else {
                                                onToast?(nextVal ? "New member alerts enabled" : "New member alerts turned off")
                                            }
                                        }
                                    }
                                }
                            )) {
                                Label("New member alerts", systemImage: "person.badge.plus")
                                    .font(.system(size: 14.5, weight: .medium))
                                    .foregroundColor(palette.inkPrimary)
                            }
                            .tint(palette.brand)
                            .padding(.horizontal, 16).padding(.vertical, 12)
                        }
                        .background(RoundedRectangle(cornerRadius: 18).fill(palette.bgSubtle))

                        if t.isAdmin {
                            VStack(alignment: .leading, spacing: 10) {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text("Slow mode").font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                        Text("Cooldown per member between messages (admins exempt)")
                                            .font(.system(size: 11.5)).foregroundColor(palette.inkMuted)
                                    }
                                    Spacer()
                                    Text(formatSlowModeLabel(t.slowModeSeconds))
                                        .font(.system(size: 11.5, weight: .bold))
                                        .foregroundColor(t.slowModeSeconds > 0 ? palette.brand : palette.inkMuted)
                                        .padding(.horizontal, 9).padding(.vertical, 4)
                                        .background(Capsule().fill(t.slowModeSeconds > 0 ? palette.brand.opacity(0.14) : palette.bgCard))
                                }
                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 6) {
                                        ForEach([0, 10, 15, 30, 60, 120, 300], id: \.self) { sec in
                                            let active = t.slowModeSeconds == sec
                                            Button {
                                                let prevVal = thread.wrappedValue.slowModeSeconds
                                                thread.wrappedValue.slowModeSeconds = sec
                                                Task {
                                                    let res = await KruzBackendClient.shared.setGroupSlowMode(conversationId: t.id, seconds: sec)
                                                    await MainActor.run {
                                                        if case .failure = res {
                                                            thread.wrappedValue.slowModeSeconds = prevVal
                                                            onToast?("Could not update slow mode.")
                                                        } else {
                                                            onToast?(sec == 0 ? "Slow mode turned off" : "Slow mode set to \(formatSlowModeLabel(sec))")
                                                        }
                                                    }
                                                }
                                            } label: {
                                                Text(formatSlowModeLabel(sec))
                                                    .font(.system(size: 12, weight: .bold))
                                                    .foregroundColor(active ? palette.btnSolidInk : palette.inkSecondary)
                                                    .padding(.horizontal, 12).padding(.vertical, 6)
                                                    .background(Capsule().fill(active ? palette.btnSolidBg : palette.bgCard))
                                            }
                                            .buttonStyle(.plain)
                                        }
                                    }
                                }
                            }
                            .padding(14)
                            .background(RoundedRectangle(cornerRadius: 18).fill(palette.bgSubtle))
                        }
                    }

                    if !t.description.isEmpty {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("Description").font(.system(size: 12, weight: .bold)).foregroundColor(palette.inkMuted)
                            Text(t.description).font(.system(size: 13.5)).foregroundColor(palette.inkPrimary)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(16)
                        .background(RoundedRectangle(cornerRadius: 18).fill(palette.bgSubtle))
                    }

                    if t.type == "group" {
                        Button {
                            shareGroupTarget = t
                        } label: {
                            Label("Share Group Link", systemImage: "square.and.arrow.up")
                                .font(.system(size: 14.5, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                                .frame(maxWidth: .infinity)
                                .frame(height: 48)
                                .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                        }
                        .buttonStyle(.plain)

                        if !t.isGlobalSquare {
                        Button(role: .destructive) {
                            Task {
                                _ = await KruzBackendClient.shared.leaveGroupChat(conversationId: t.id)
                                await MainActor.run {
                                    threads.removeAll { $0.id == t.id }
                                    setRoom(nil)
                                    onToast?("Left group")
                                }
                            }
                        } label: {
                            Text("Leave Group")
                                .font(.system(size: 14.5, weight: .bold))
                                .foregroundColor(palette.crimson)
                                .frame(maxWidth: .infinity)
                                .frame(height: 48)
                                .background(RoundedRectangle(cornerRadius: 16).fill(palette.crimsonBg))
                        }
                        .buttonStyle(.plain)
                        } else if t.isAdmin {
                            Button {
                                showSquareManage = true
                            } label: {
                                Label("Manage The Square", systemImage: "shield.checkered")
                                    .font(.system(size: 14.5, weight: .bold))
                                    .foregroundColor(.white)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 48)
                                    .background(RoundedRectangle(cornerRadius: 16).fill(palette.brand))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .padding(.horizontal, 16)
            }
        }
        .background(palette.bgCanvas)
    }

    private func infoButton(icon: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 5) {
                Image(systemName: icon).font(.system(size: 19))
                Text(label).font(.system(size: 12, weight: .semibold))
            }
            .foregroundColor(palette.inkPrimary)
            .frame(maxWidth: .infinity).frame(height: 68)
            .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
        }
        .buttonStyle(.plain)
    }

    private var inboxView: some View {
        VStack(spacing: 0) {
            HStack {
                Text("Messages")
                    .font(.system(size: 23, weight: .heavy))
                    .tracking(-0.8)
                    .foregroundColor(palette.inkPrimary)
                Spacer()
                HStack(spacing: 8) {
                    Button { showDiscoverGroups = true } label: {
                        Image(systemName: "person.3")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .frame(width: 34, height: 34)
                            .background(Circle().fill(palette.bgCard))
                    }
                    .buttonStyle(.plain)

                    Menu {
                        Button("New Direct Message") { showNewDmSheet = true }
                        Button("Create Group Chat") { showCreateGroup = true }
                        Button("Join Public / Invite Group") { showDiscoverGroups = true }
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: "plus").font(.system(size: 12, weight: .bold))
                            Text("New").font(.system(size: 13, weight: .bold))
                        }
                        .foregroundColor(palette.inkPrimary)
                        .padding(.horizontal, 13)
                        .frame(height: 34)
                        .background(Capsule().fill(palette.bgCard))
                    }
                }
            }
            .padding(.horizontal, 16)
            .frame(height: 56)

            ScrollView {
                VStack(spacing: 10) {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass").font(.system(size: 14)).foregroundColor(palette.inkMuted)
                        TextField("Search conversations...", text: $query)
                            .font(.system(size: 14))
                            .foregroundColor(palette.inkPrimary)
                    }
                    .padding(.horizontal, 14)
                    .frame(height: 42)
                    .background(Capsule().fill(palette.bgSubtle))

                    let onlinePeers = threads.filter { $0.online }
                    if !onlinePeers.isEmpty {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 14) {
                                ForEach(onlinePeers) { t in
                                    Button { setRoom(t.id) } label: {
                                        VStack(spacing: 5) {
                                            ZStack(alignment: .bottomTrailing) {
                                                KruzAvatar(initials: t.initials, colorHex: t.accentHex, imageName: t.avatarImage, avatarUrl: t.avatarUrl, size: 50, isSquare: t.isSquareAvatar)
                                                Circle()
                                                    .fill(palette.emerald)
                                                    .frame(width: 12, height: 12)
                                                    .overlay(Circle().stroke(palette.bgCanvas, lineWidth: 2))
                                            }
                                            Text(t.name.split(separator: " ").first.map(String.init) ?? t.name)
                                                .font(.system(size: 11.5, weight: .medium))
                                                .foregroundColor(palette.inkSecondary)
                                        }
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(.vertical, 2)
                        }
                    }

                    let unreadChatsCount = threads.filter { $0.unread > 0 }.count
                    let groupsCount = threads.filter { $0.type != "dm" }.count
                    let reqCount = pendingRequests.count
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(["All", "Unread", "Groups", "Requests"], id: \.self) { mode in
                                let active = filter == mode
                                let badgeCount = mode == "Unread" ? unreadChatsCount : (mode == "Groups" ? groupsCount : (mode == "Requests" ? reqCount : 0))
                                Button { filter = mode } label: {
                                    HStack(spacing: 5) {
                                        Text(mode)
                                            .font(.system(size: 12.5, weight: active ? .bold : .semibold))
                                            .foregroundColor(active ? palette.btnSolidInk : palette.inkSecondary)
                                        if badgeCount > 0 {
                                            Text(badgeCount > 99 ? "99+" : "\(badgeCount)")
                                                .font(.system(size: 11.5, weight: .bold))
                                                .foregroundColor(active ? palette.btnSolidInk.opacity(0.85) : palette.inkMuted)
                                        }
                                    }
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 6)
                                    .background(Capsule().fill(active ? palette.btnSolidBg : palette.bgCard))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    .task(id: filter) {
                        let list = await KruzBackendClient.shared.listMessageRequests()
                        await MainActor.run { pendingRequests = list }
                    }

                    let sortedThreads = threads.sorted {
                        if $0.isGlobalSquare != $1.isGlobalSquare { return $0.isGlobalSquare }
                        if $0.pinned != $1.pinned { return $0.pinned }
                        if $0.lastActivityAtMs != $1.lastActivityAtMs { return $0.lastActivityAtMs > $1.lastActivityAtMs }
                        return $0.pinnedAtMs > $1.pinnedAtMs
                    }
                    let visible = sortedThreads.filter { t in
                        let q = query.trimmingCharacters(in: .whitespaces).lowercased()
                        let matchQ = q.isEmpty || t.name.lowercased().contains(q) || t.subtitle.lowercased().contains(q)
                        let matchF = filter == "All" || (filter == "Unread" && t.unread > 0) || (filter == "Groups" && t.type != "dm")
                        return matchQ && matchF
                    }

                    if filter == "Requests" {
                        if pendingRequests.isEmpty {
                            VStack(spacing: 8) {
                                Text("No message requests")
                                    .font(.system(size: 15.5, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                                Text("Messages from people you don't follow appear here for review first.")
                                    .font(.system(size: 13))
                                    .foregroundColor(palette.inkMuted)
                                    .multilineTextAlignment(.center)
                            }
                            .padding(32)
                        } else {
                            ForEach(pendingRequests) { req in
                                let reasonLabel = req.reason == "campus_match"
                                    ? (req.campus.map { "Same campus · \($0)" } ?? "Same campus")
                                    : (req.reason == "verified_sender" ? "Verified account" : (req.reason == "subscriber" ? "Subscriber" : "Not following"))
                                let ageLabel = req.accountAgeDays < 1 ? "New today" : "Joined \(req.accountAgeDays)d ago"
                                let busy = requestBusyId == req.conversationId
                                VStack(alignment: .leading, spacing: 10) {
                                    HStack(spacing: 10) {
                                        KruzAvatar(
                                            initials: String(req.displayName.prefix(1)).uppercased(),
                                            colorHex: 0xFF4F04,
                                            avatarUrl: req.avatarUrl,
                                            size: 44,
                                            isSquare: req.accountTier.hasPrefix("org_")
                                        )
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(req.displayName)
                                                .font(.system(size: 14.5, weight: .bold))
                                                .foregroundColor(palette.inkPrimary)
                                            Text("@\(req.handle) · \(reasonLabel) · \(ageLabel)")
                                                .font(.system(size: 11.5))
                                                .foregroundColor(palette.inkMuted)
                                                .lineLimit(1)
                                        }
                                        Spacer()
                                    }
                                    Text(req.lastMessageBody)
                                        .font(.system(size: 13.5))
                                        .foregroundColor(palette.inkSecondary)
                                        .lineLimit(3)
                                    HStack(spacing: 8) {
                                        Button("Accept") {
                                            requestBusyId = req.conversationId
                                            Task {
                                                let ok = await KruzBackendClient.shared.respondToMessageRequest(conversationId: req.conversationId, action: "accept")
                                                await MainActor.run {
                                                    if ok {
                                                        pendingRequests.removeAll { $0.conversationId == req.conversationId }
                                                        onToast?("Message request accepted")
                                                        onRefreshChats?()
                                                    } else {
                                                        onToast?("Could not accept request")
                                                    }
                                                    requestBusyId = nil
                                                }
                                            }
                                        }
                                        .font(.system(size: 12.5, weight: .bold))
                                        .foregroundColor(palette.btnSolidInk)
                                        .padding(.horizontal, 16)
                                        .padding(.vertical, 7)
                                        .background(Capsule().fill(palette.btnSolidBg))
                                        .disabled(busy)

                                        Button("Delete") {
                                            requestBusyId = req.conversationId
                                            Task {
                                                let ok = await KruzBackendClient.shared.respondToMessageRequest(conversationId: req.conversationId, action: "decline")
                                                await MainActor.run {
                                                    if ok {
                                                        pendingRequests.removeAll { $0.conversationId == req.conversationId }
                                                        onToast?("Request deleted")
                                                    }
                                                    requestBusyId = nil
                                                }
                                            }
                                        }
                                        .font(.system(size: 12.5, weight: .semibold))
                                        .foregroundColor(palette.inkPrimary)
                                        .padding(.horizontal, 16)
                                        .padding(.vertical, 7)
                                        .background(Capsule().fill(palette.bgSubtle))
                                        .disabled(busy)

                                        Button("Block") {
                                            requestBusyId = req.conversationId
                                            Task {
                                                let ok = await KruzBackendClient.shared.respondToMessageRequest(conversationId: req.conversationId, action: "block")
                                                await MainActor.run {
                                                    if ok {
                                                        pendingRequests.removeAll { $0.conversationId == req.conversationId }
                                                        onToast?("Blocked @\(req.handle)")
                                                    }
                                                    requestBusyId = nil
                                                }
                                            }
                                        }
                                        .font(.system(size: 12.5, weight: .semibold))
                                        .foregroundColor(.red)
                                        .padding(.horizontal, 16)
                                        .padding(.vertical, 7)
                                        .background(Capsule().fill(palette.bgSubtle))
                                        .disabled(busy)
                                    }
                                }
                                .padding(14)
                                .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgCard))
                                .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.borderHairline, lineWidth: 1))
                            }
                        }
                    } else if visible.isEmpty {
                        VStack(spacing: 8) {
                            Text("No conversations yet")
                                .font(.system(size: 15.5, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                            Text("Tap + New to start a DM or discover public campus groups.")
                                .font(.system(size: 13))
                                .foregroundColor(palette.inkMuted)
                                .multilineTextAlignment(.center)
                        }
                        .padding(32)
                    } else {
                        ForEach(visible) { item in
                            if let tIdx = threads.firstIndex(where: { $0.id == item.id }) {
                                Button {
                                    threads[tIdx].unread = 0
                                    setRoom(item.id)
                                } label: {
                                    HStack(spacing: 12) {
                                        ZStack(alignment: .bottomTrailing) {
                                            KruzAvatar(
                                                initials: item.initials,
                                                colorHex: item.accentHex,
                                                imageName: item.avatarImage,
                                                avatarUrl: item.avatarUrl,
                                                size: 46,
                                                isSquare: item.isSquareAvatar
                                            )
                                            if item.online {
                                                Circle()
                                                    .fill(palette.emerald)
                                                    .frame(width: 12, height: 12)
                                                    .overlay(Circle().stroke(palette.bgSubtle, lineWidth: 2))
                                            }
                                        }
                                        VStack(alignment: .leading, spacing: 3) {
                                            HStack(spacing: 4) {
                                                Text(item.name)
                                                    .font(.system(size: 14.5, weight: .bold))
                                                    .foregroundColor(palette.inkPrimary)
                                                    .lineLimit(1)
                                                if item.isGlobalSquare {
                                                    Text("Global")
                                                        .font(.system(size: 10, weight: .heavy))
                                                        .foregroundColor(palette.brand)
                                                        .padding(.horizontal, 6)
                                                        .padding(.vertical, 1)
                                                        .background(Capsule().fill(palette.brand.opacity(0.14)))
                                                }
                                                if item.isGlobalSquare && item.isReadOnly {
                                                    Image(systemName: "lock.fill").font(.system(size: 10)).foregroundColor(palette.inkMuted)
                                                }
                                                if item.verified { KruzVerifiedBadge(size: 12, isOrg: item.isOrg, isGov: item.isGov, palette: palette) }
                                                if item.pinned { Image(systemName: "pin.fill").font(.system(size: 10)).foregroundColor(palette.brand) }
                                                if item.muted { Image(systemName: "bell.slash").font(.system(size: 10)).foregroundColor(palette.inkMuted) }
                                            }
                                            KruzRichEmojiText(
                                                text: formatGamePreview(item.subtitle),
                                                fontSize: 13,
                                                color: item.unread > 0 ? palette.inkPrimary : palette.inkSecondary
                                            )
                                            .lineLimit(1)
                                        }
                                        Spacer()
                                        VStack(alignment: .trailing, spacing: 5) {
                                            Text(item.lastTime)
                                                .font(.system(size: 11.5, weight: item.unread > 0 ? .bold : .regular))
                                                .foregroundColor(item.unread > 0 ? palette.brand : palette.inkMuted)
                                            if item.unread > 0 {
                                                Text(item.unread > 99 ? "99+" : "\(item.unread)")
                                                    .font(.system(size: 10.5, weight: .bold))
                                                    .foregroundColor(.white)
                                                    .frame(minWidth: 20, minHeight: 20)
                                                    .padding(.horizontal, 6)
                                                    .background(Capsule().fill(palette.brand))
                                            }
                                        }
                                    }
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 12)
                                    .background(RoundedRectangle(cornerRadius: 18).fill(openThreadId == item.id && layoutMode == .expanded ? palette.bgCard : palette.bgSubtle))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    Spacer().frame(height: 80)
                }
                .padding(.horizontal, 14)
            }
            .refreshable { onRefreshChats?() }
        }
        .background(palette.bgCanvas)
    }

    private func formatGamePreview(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.uppercased().hasPrefix("[KRUZ_GAME:"), trimmed.hasSuffix("]") else { return raw }
        let parts = trimmed.dropFirst().dropLast().split(separator: ":")
        guard parts.count >= 3 else { return "Sent a Campus Game challenge" }
        switch parts[2].trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
        case "chess": return "Challenged you to a 3D Chess match"
        case "checkers": return "Challenged you to Checkers"
        case "connect4": return "Challenged you to Connect 4"
        case "tictactoe": return "Challenged you to Tic-Tac-Toe"
        default: return "Sent a Campus Game challenge"
        }
    }

    private func chatRoomView(thread: Binding<ChatThreadItem>) -> some View {
        let t = thread.wrappedValue
        let pinnedPreview = t.pinnedMessageIds.first.flatMap { pid in t.messages.first(where: { $0.id == pid }) }
        return VStack(spacing: 0) {
            HStack(spacing: 10) {
                if layoutMode != .expanded {
                    Button { setRoom(nil) } label: {
                        Image(systemName: "arrow.left")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .frame(width: 34, height: 34)
                            .background(Circle().fill(palette.bgCard))
                    }
                    .buttonStyle(.plain)
                }
                Button { showRoomInfo = true } label: {
                    HStack(spacing: 10) {
                        KruzAvatar(initials: t.initials, colorHex: t.accentHex, imageName: t.avatarImage, avatarUrl: t.avatarUrl, size: 36, isSquare: t.isSquareAvatar)
                        VStack(alignment: .leading, spacing: 1) {
                            HStack(spacing: 4) {
                                Text(t.name).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary).lineLimit(1)
                                if t.verified { KruzVerifiedBadge(size: 12, isOrg: t.isOrg, isGov: t.isGov, palette: palette) }
                            }
                            let isPeerTyping = !typingUsers.isEmpty
                            Text(
                                isPeerTyping
                                    ? (typingUsers.count == 1 ? "\(typingUsers[0].displayName) is typing..." : "Multiple people typing...")
                                    : (t.isGlobalSquare
                                        ? "\(t.memberCount) members\(t.isReadOnly ? " · Read-only" : (t.slowModeSeconds > 0 ? " · Slow mode \(formatSlowModeLabel(t.slowModeSeconds))" : " · Global public chat"))"
                                        : (t.type == "group" ? "\(t.memberCount) members\(t.slowModeSeconds > 0 ? " · Slow mode \(formatSlowModeLabel(t.slowModeSeconds))" : "")" : (t.online ? "Active now · Encrypted" : "Encrypted · Kruz")))
                            )
                                .font(.system(size: 11.5, weight: isPeerTyping ? .semibold : .regular))
                                .foregroundColor((isPeerTyping || t.online) ? palette.emerald : palette.inkMuted)
                        }
                    }
                }
                .buttonStyle(.plain)
                Spacer()
                HStack(spacing: 8) {
                    if t.isGlobalSquare && t.isAdmin {
                        Button { showSquareManage = true } label: {
                            Image(systemName: "shield.checkered")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundColor(palette.brand)
                                .frame(width: 34, height: 34)
                                .background(Circle().fill(palette.bgCard))
                        }
                    }
                    if !t.isGlobalSquare {
                        Button { onStartCallInConversation?(t, "voice") } label: {
                            Image(systemName: "phone.fill")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundColor(palette.inkPrimary)
                                .frame(width: 34, height: 34)
                                .background(Circle().fill(palette.bgCard))
                        }
                        Button { onStartCallInConversation?(t, "video") } label: {
                            Image(systemName: "video.fill")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundColor(palette.inkPrimary)
                                .frame(width: 34, height: 34)
                                .background(Circle().fill(palette.bgCard))
                        }
                    }
                }
            }
            .padding(.horizontal, 14)
            .frame(height: 56)
            .background(palette.bgCanvas)

            if let pinned = pinnedPreview {
                HStack(spacing: 8) {
                    Image(systemName: "pin.fill").font(.system(size: 12)).foregroundColor(palette.brand)
                    Text("Pinned: \(formatGamePreview(pinned.text))").font(.system(size: 12.5, weight: .medium)).foregroundColor(palette.inkPrimary).lineLimit(1)
                    Spacer()
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(palette.bgSubtle)
                .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }
            }

            ScrollViewReader { proxy in
                ScrollView {
                    VStack(spacing: 8) {
                        Button { showRoomInfo = true } label: {
                            VStack(spacing: 6) {
                                KruzAvatar(initials: t.initials, colorHex: t.accentHex, imageName: t.avatarImage, avatarUrl: t.avatarUrl, size: 56, isSquare: t.isSquareAvatar)
                                Text(t.name).font(.system(size: 19, weight: .heavy)).foregroundColor(palette.inkPrimary)
                                Text(t.type == "group" ? "Group conversation · \(t.memberCount) members" : "Private conversation with \(t.name)")
                                    .font(.system(size: 13)).foregroundColor(palette.inkMuted)
                            }
                            .padding(.vertical, 12)
                        }
                        .buttonStyle(.plain)

                        let hideJoins = t.isGlobalSquare || !t.notifyMemberJoins
                        let displayedMessages = hideJoins
                            ? t.messages.filter { !($0.isSystem && $0.text.localizedCaseInsensitiveContains("joined")) }
                            : t.messages
                        ForEach(displayedMessages) { m in
                            let isMine = m.isMe
                            let isLastMine = isMine && (displayedMessages.last(where: { $0.isMe })?.id == m.id)
                            let offsetX = dragOffsets[m.id] ?? 0
                            if m.isSystem {
                                Text(m.text)
                                    .font(.system(size: 12))
                                    .foregroundColor(palette.inkMuted)
                                    .padding(.vertical, 4)
                            } else if m.unsent {
                                HStack {
                                    if isMine { Spacer(minLength: 48) }
                                    Text(isMine ? "You unsent a message" : "\(m.sender.split(separator: " ").first.map(String.init) ?? "User") unsent a message")
                                        .font(.system(size: 12.5)).italic().foregroundColor(palette.inkMuted)
                                        .padding(.horizontal, 14).padding(.vertical, 7)
                                        .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                                    if !isMine { Spacer(minLength: 48) }
                                }
                            } else {
                                ZStack(alignment: .leading) {
                                    Image(systemName: "arrowshape.turn.up.left.fill")
                                        .font(.system(size: 13)).foregroundColor(palette.brand)
                                        .frame(width: 28, height: 28)
                                        .background(Circle().fill(palette.bgSubtle))
                                        .opacity(min(1, Double(abs(offsetX) / 48.0)))
                                        .padding(.leading, 8)

                                    VStack(alignment: isMine ? .trailing : .leading, spacing: 3) {
                                        if let rep = m.replyTo {
                                            Text("Replying to \(rep.author): \(formatGamePreview(rep.text))")
                                                .font(.system(size: 11.5))
                                                .foregroundColor(palette.inkMuted)
                                                .lineLimit(1)
                                                .padding(.horizontal, 8)
                                        }
                                        HStack {
                                            if isMine { Spacer(minLength: 48) }
                                            let isSticker = (m.mediaType == "sticker" || m.attachment?.kind == "sticker") && !(m.mediaUrl ?? "").isEmpty
                                            Group {
                                                if isSticker, let sUrl = m.mediaUrl {
                                                    KruzStickerMediaView(urlString: sUrl)
                                                        .frame(width: 156, height: 156)
                                                        .onTapGesture { inspectedStickerMsg = m }
                                                } else {
                                                    ChatRichBubbleContent(
                                                        palette: palette,
                                                        message: m,
                                                        isMine: isMine,
                                                        onOpenPost: { kind, pid in onOpenPost?(kind, pid) }
                                                    )
                                                    .padding(.horizontal, 14)
                                                    .padding(.vertical, 10)
                                                    .background(RoundedRectangle(cornerRadius: 18).fill(isMine ? palette.brand : palette.bgSubtle))
                                                }
                                            }
                                            .contextMenu {
                                                ForEach(quickReactions, id: \.self) { em in
                                                    Button(em) {
                                                        if let mi = thread.wrappedValue.messages.firstIndex(where: { $0.id == m.id }) {
                                                            if thread.wrappedValue.messages[mi].reactions.contains(em) {
                                                                thread.wrappedValue.messages[mi].reactions.removeAll { $0 == em }
                                                            } else {
                                                                thread.wrappedValue.messages[mi].reactions.append(em)
                                                            }
                                                        }
                                                    }
                                                }
                                                Button {
                                                    editingMsgId = nil
                                                    replyTarget = (m.id, isMine ? "You" : (m.senderName ?? t.name), m.text)
                                                } label: { Label("Reply", systemImage: "arrowshape.turn.up.left") }
                                                if !t.isGlobalSquare || t.isAdmin {
                                                    Button {
                                                        if t.isGlobalSquare {
                                                            Task {
                                                                let res = await KruzBackendClient.shared.squarePinMessage(messageId: m.id)
                                                                await MainActor.run {
                                                                    if case .success = res {
                                                                        onToast?("Updated pinned message")
                                                                        onRefreshChats?()
                                                                    } else {
                                                                        onToast?("Could not update pin")
                                                                    }
                                                                }
                                                            }
                                                        } else {
                                                            Task { _ = await KruzBackendClient.shared.togglePinMessage(conversationId: t.id, messageId: m.id) }
                                                        }
                                                        if thread.wrappedValue.pinnedMessageIds.contains(m.id) {
                                                            thread.wrappedValue.pinnedMessageIds.removeAll { $0 == m.id }
                                                        } else {
                                                            thread.wrappedValue.pinnedMessageIds.insert(m.id, at: 0)
                                                        }
                                                    } label: {
                                                        Label(t.pinnedMessageIds.contains(m.id) ? "Unpin message" : "Pin message", systemImage: "pin")
                                                    }
                                                }
                                                if t.isGlobalSquare && t.isAdmin && !isMine {
                                                    Button(role: .destructive) {
                                                        Task {
                                                            let res = await KruzBackendClient.shared.squareDeleteMessage(messageId: m.id)
                                                            await MainActor.run {
                                                                if case .success = res {
                                                                    if let mi = thread.wrappedValue.messages.firstIndex(where: { $0.id == m.id }) {
                                                                        thread.wrappedValue.messages[mi].unsent = true
                                                                        thread.wrappedValue.messages[mi].text = ""
                                                                    }
                                                                    onToast?("Message deleted")
                                                                } else {
                                                                    onToast?("Could not delete message")
                                                                }
                                                            }
                                                        }
                                                    } label: { Label("Delete message (Mod)", systemImage: "trash") }
                                                    if let sid = m.senderId, !sid.isEmpty {
                                                        Button {
                                                            Task {
                                                                _ = await KruzBackendClient.shared.manageSquareMember(targetUserId: sid, action: "mute", durationMinutes: 60)
                                                                await MainActor.run { onToast?("Timed out user for 1h") }
                                                            }
                                                        } label: { Label("Timeout 1h", systemImage: "speaker.slash") }
                                                        Button(role: .destructive) {
                                                            Task {
                                                                _ = await KruzBackendClient.shared.manageSquareMember(targetUserId: sid, action: "ban", reason: "Violation of room guidelines")
                                                                await MainActor.run {
                                                                    onToast?("Removed & banned from The Square")
                                                                    onRefreshChats?()
                                                                }
                                                            }
                                                        } label: { Label("Remove & Ban", systemImage: "hand.raised.slash") }
                                                    }
                                                }
                                                Button { readersMsgId = m.id } label: { Label("Seen by", systemImage: "eye") }
                                                if isMine {
                                                    if !m.isVoiceNote && (m.createdAtIso.isEmpty || KruzEditWindow.isEditable(createdAt: m.createdAtIso)) {
                                                        Button {
                                                            replyTarget = nil
                                                            editingMsgId = m.id
                                                            draft = m.text
                                                        } label: { Label("Edit message", systemImage: "pencil") }
                                                    }
                                                    Button(role: .destructive) {
                                                        if let mi = thread.wrappedValue.messages.firstIndex(where: { $0.id == m.id }) {
                                                            thread.wrappedValue.messages[mi].unsent = true
                                                            thread.wrappedValue.messages[mi].text = ""
                                                        }
                                                        Task { _ = await KruzBackendClient.shared.unsendMessage(messageId: m.id) }
                                                    } label: { Label("Unsend", systemImage: "trash") }
                                                }
                                            }
                                            if !isMine { Spacer(minLength: 48) }
                                        }
                                        HStack(spacing: 5) {
                                            ForEach(m.reactions, id: \.self) { em in
                                                KruzRichEmojiText(text: em, fontSize: 12, color: palette.inkPrimary)
                                                    .padding(.horizontal, 6)
                                                    .padding(.vertical, 2)
                                                    .background(Capsule().fill(palette.bgSubtle))
                                            }
                                            if m.edited { Text("Edited").font(.system(size: 10)).foregroundColor(palette.inkMuted) }
                                            if isMine && !m.unsent {
                                                let st = m.status.lowercased()
                                                HStack(spacing: 3) {
                                                    Image(systemName: st == "sent" ? "checkmark" : "checkmark.circle.fill")
                                                        .font(.system(size: 10, weight: .semibold))
                                                        .foregroundColor(st == "seen" ? palette.brand : palette.inkMuted)
                                                    if isLastMine {
                                                        Text(st == "seen" ? "Seen" : (st == "delivered" ? "Delivered" : "Sent"))
                                                            .font(.system(size: 10, weight: st == "seen" ? .semibold : .regular))
                                                            .foregroundColor(st == "seen" ? palette.brand : palette.inkMuted)
                                                    }
                                                }
                                            }
                                        }
                                        .padding(.horizontal, 4)
                                    }
                                    .offset(x: offsetX)
                                    .gesture(
                                        DragGesture(minimumDistance: 12)
                                            .onChanged { val in
                                                if val.translation.width > 0 && abs(val.translation.width) > abs(val.translation.height) {
                                                    dragOffsets[m.id] = min(72, val.translation.width)
                                                }
                                            }
                                            .onEnded { val in
                                                if val.translation.width >= 48 {
                                                    editingMsgId = nil
                                                    replyTarget = (m.id, isMine ? "You" : (m.senderName ?? t.name), m.text)
                                                }
                                                withAnimation(.spring(response: 0.28, dampingFraction: 0.78)) { dragOffsets[m.id] = 0 }
                                            }
                                    )
                                }
                            }
                        }
                        if !typingUsers.isEmpty {
                            KruzTypingIndicatorBubble(senderName: t.type == "group" ? typingUsers.first?.displayName : nil)
                        }
                        Color.clear.frame(height: 1).id("chat-bottom")
                    }
                    .padding(14)
                }
                .onAppear { proxy.scrollTo("chat-bottom", anchor: .bottom) }
                .onChange(of: t.messages.count) { _ in
                    withAnimation(.easeOut(duration: 0.2)) { proxy.scrollTo("chat-bottom", anchor: .bottom) }
                }
            }

            if let editId = editingMsgId, let orig = t.messages.first(where: { $0.id == editId }) {
                bannerBar(icon: "pencil", title: "Editing message", preview: formatGamePreview(orig.text)) { editingMsgId = nil; draft = "" }
            } else if let rt = replyTarget {
                bannerBar(icon: "arrowshape.turn.up.left", title: "Replying to \(rt.author)", preview: formatGamePreview(rt.text)) { replyTarget = nil }
            }

            // Composer Bar with Media, Location, Voice Note & Send
            if let dlp = draftLinkPreview, editingMsgId == nil {
                KruzLinkPreviewCard(
                    palette: palette,
                    preview: dlp,
                    compact: true,
                    onRemove: {
                        if let typed = kruzExtractFirstURL(from: draft) {
                            draftDismissedPreviewURLs.insert(typed)
                        }
                        draftDismissedPreviewURLs.insert(dlp.url)
                        draftLinkPreview = nil
                    }
                )
                .padding(.horizontal, 12)
                .padding(.top, 4)
            }
            if t.isGlobalSquare && !t.isAdmin && t.isReadOnly {
                HStack(spacing: 8) {
                    Image(systemName: "lock.fill").font(.system(size: 13)).foregroundColor(palette.inkMuted)
                    Text("The Square is currently read-only. Only admins can post.")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(palette.inkMuted)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 14)
                .background(palette.bgCanvas)
            } else if t.isGlobalSquare && !t.isAdmin,
                      let mutedIso = t.mutedUntilIso,
                      let mutedDate = ISO8601DateFormatter().date(from: mutedIso),
                      mutedDate > Date() {
                let minsLeft = max(1, Int(ceil(mutedDate.timeIntervalSinceNow / 60)))
                HStack(spacing: 8) {
                    Image(systemName: "speaker.slash.fill").font(.system(size: 13)).foregroundColor(palette.crimson)
                    Text("Timed out in The Square (\(minsLeft)m remaining)")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(palette.crimson)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 14)
                .background(palette.bgCanvas)
            } else {
            HStack(spacing: 8) {
                PhotosPicker(selection: $photoPickerItem, matching: .images) {
                    Image(systemName: "photo")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(palette.inkSecondary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(palette.bgCard))
                }
                .onChange(of: photoPickerItem) { item in
                    Task {
                        if let data = try? await item?.loadTransferable(type: Data.self),
                           let url = await KruzBackendClient.shared.uploadMedia(folder: "chat", fileName: "chat.jpg", data: data, contentType: "image/jpeg") {
                            _ = await KruzBackendClient.shared.sendMessage(conversationId: t.id, body: "", mediaUrl: url, mediaType: "image")
                            await MainActor.run {
                                thread.wrappedValue.messages.append(
                                    ChatMessageItem(id: UUID().uuidString, sender: "me", text: "", time: "now", isMe: true, mediaUrl: url, mediaType: "image", status: "sent")
                                )
                            }
                        }
                    }
                }

                Button {
                    let att: [String: Any] = ["kind": "location", "label": "\(campus) Campus", "address": "Shared location"]
                    let msg = ChatMessageItem(
                        id: UUID().uuidString,
                        sender: "me",
                        text: "",
                        time: "now",
                        isMe: true,
                        attachment: ChatAttachment(kind: "location", label: "\(campus) Campus", address: "Shared location"),
                        status: "sent"
                    )
                    thread.wrappedValue.messages.append(msg)
                    Task { _ = await KruzBackendClient.shared.sendMessage(conversationId: t.id, body: "", attachment: att) }
                } label: {
                    Image(systemName: "mappin.and.ellipse")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundColor(palette.inkSecondary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(palette.bgCard))
                }

                Button {
                    gifEmojiStartTab = "gif"
                    showGifEmojiPicker = true
                } label: {
                    Text("GIF")
                        .font(.system(size: 10, weight: .black))
                        .foregroundColor(palette.inkSecondary)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 5)
                        .background(RoundedRectangle(cornerRadius: 7).stroke(palette.inkSecondary.opacity(0.6), lineWidth: 1))
                }
                .buttonStyle(.plain)

                Button {
                    gifEmojiStartTab = "custom"
                    showGifEmojiPicker = true
                } label: {
                    Image(systemName: "face.smiling")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(palette.inkSecondary)
                        .frame(width: 30, height: 34)
                }
                .buttonStyle(.plain)

                let slowExempt = isSlowModeExempt(isGroupAdmin: t.isAdmin, isGlobalSquare: t.isGlobalSquare, myRole: t.myRole)
                let slowThrottled = t.type == "group" && !slowExempt && slowModeLeft > 0
                #if canImport(UIKit)
                KruzRichEmojiTextInput(
                    text: $draft,
                    placeholder: recordingVoice
                        ? "Recording voice \(voiceSeconds)s..."
                        : (slowThrottled
                            ? "Slow mode: wait \(slowModeLeft)s..."
                            : "Message \(t.isGlobalSquare ? t.name : (t.name.split(separator: " ").first.map(String.init) ?? t.name))"),
                    fontSize: 14.5,
                    textColor: UIColor(palette.inkPrimary),
                    placeholderColor: UIColor(palette.inkMuted)
                )
                .frame(minHeight: 38, maxHeight: 84)
                .padding(.horizontal, 10)
                .background(RoundedRectangle(cornerRadius: 20, style: .continuous).fill(palette.bgCard))
                #else
                TextField(
                    recordingVoice
                        ? "Recording voice \(voiceSeconds)s..."
                        : (slowThrottled
                            ? "Slow mode: wait \(slowModeLeft)s..."
                            : "Message \(t.isGlobalSquare ? t.name : (t.name.split(separator: " ").first.map(String.init) ?? t.name))"),
                    text: $draft
                )
                    .font(.system(size: 14.5))
                    .foregroundColor(palette.inkPrimary)
                    .padding(.horizontal, 14)
                    .frame(height: 40)
                    .background(Capsule().fill(palette.bgCard))
                #endif
                    .onChange(of: draft) { newVal in
                        let trimmedNow = newVal.trimmingCharacters(in: .whitespacesAndNewlines)
                        typingIdleTask?.cancel()
                        if !trimmedNow.isEmpty {
                            let now = Date().timeIntervalSince1970
                            if now - lastTypingEmitAt >= 2.8 {
                                lastTypingEmitAt = now
                                onTypingSignal?(t.id, true)
                            }
                            if t.type != "group" && !t.isGlobalSquare {
                                let lastPush = lastTypingPushAt[t.id] ?? 0
                                if now - lastPush >= 20 {
                                    lastTypingPushAt[t.id] = now
                                    let targetId = t.id
                                    Task {
                                        let ok = await KruzBackendClient.shared.triggerDmTypingPush(conversationId: targetId)
                                        if !ok {
                                            await MainActor.run { lastTypingPushAt.removeValue(forKey: targetId) }
                                        }
                                    }
                                }
                            }
                            typingIdleTask = Task {
                                try? await Task.sleep(nanoseconds: 3_500_000_000)
                                guard !Task.isCancelled else { return }
                                await MainActor.run { onTypingSignal?(t.id, false) }
                            }
                        } else {
                            onTypingSignal?(t.id, false)
                        }
                        draftPreviewTask?.cancel()
                        guard let detected = kruzExtractFirstURL(from: newVal), !draftDismissedPreviewURLs.contains(detected) else {
                            if kruzExtractFirstURL(from: newVal) == nil { draftLinkPreview = nil }
                            return
                        }
                        if draftLinkPreview?.url == detected { return }
                        draftPreviewTask = Task {
                            try? await Task.sleep(nanoseconds: 450_000_000)
                            guard !Task.isCancelled else { return }
                            if let fetched = await kruzFetchLinkPreview(detected) {
                                await MainActor.run {
                                    if kruzExtractFirstURL(from: draft) == detected && !draftDismissedPreviewURLs.contains(detected) {
                                        draftLinkPreview = fetched
                                    }
                                }
                            }
                        }
                    }

                if draft.trimmingCharacters(in: .whitespaces).isEmpty {
                    Button {
                        if recordingVoice {
                            voiceTimer?.invalidate()
                            let dur = max(1, voiceSeconds)
                            recordingVoice = false
                            voiceSeconds = 0
                            let durLabel = String(format: "0:%02d", dur)
                            thread.wrappedValue.messages.append(
                                ChatMessageItem(id: UUID().uuidString, sender: "me", text: "", time: "now", isMe: true, isVoiceNote: true, voiceDuration: durLabel, status: "sent")
                            )
                            Task { _ = await KruzBackendClient.shared.sendMessage(conversationId: t.id, body: "", isVoiceNote: true, voiceDuration: durLabel) }
                        } else {
                            recordingVoice = true
                            voiceSeconds = 0
                            voiceTimer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { _ in voiceSeconds += 1 }
                        }
                    } label: {
                        Image(systemName: recordingVoice ? "stop.fill" : "mic.fill")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundColor(recordingVoice ? .white : palette.inkPrimary)
                            .frame(width: 38, height: 38)
                            .background(Circle().fill(recordingVoice ? palette.crimson : palette.bgCard))
                    }
                    .buttonStyle(.plain)
                } else {
                    let slowThrottledBtn = t.type == "group" && !isSlowModeExempt(isGroupAdmin: t.isAdmin, isGlobalSquare: t.isGlobalSquare, myRole: t.myRole) && slowModeLeft > 0
                    Button {
                        sendTextMessage(thread: thread)
                    } label: {
                        Image(systemName: "paperplane.fill")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundColor(.white)
                            .frame(width: 38, height: 38)
                            .background(Circle().fill(slowThrottledBtn ? palette.inkMuted : palette.brand))
                    }
                    .disabled(slowThrottledBtn)
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(palette.bgCanvas)
            }
        }
        .background(palette.bgCanvas)
        .sheet(isPresented: $showGifEmojiPicker) {
            KruzGifAndEmojiPickerSheet(
                initialTab: gifEmojiStartTab,
                allowGif: true,
                dmPeerUserId: t.type == "dm" ? t.peerUserId : nil,
                dmPeerLabel: t.type == "dm" ? t.name.split(separator: " ").first.map(String.init) : nil,
                onSelectGif: { gif in
                    let localId = UUID().uuidString
                    thread.wrappedValue.messages.append(
                        ChatMessageItem(
                            id: localId,
                            sender: "me",
                            text: "",
                            time: "now",
                            isMe: true,
                            mediaUrl: gif.url,
                            mediaType: "gif",
                            status: "sent"
                        )
                    )
                    thread.wrappedValue.subtitle = "GIF"
                    Task {
                        _ = await KruzBackendClient.shared.sendMessageDetailed(
                            conversationId: t.id,
                            body: "",
                            mediaUrl: gif.url,
                            mediaType: "gif"
                        )
                    }
                },
                onSelectSticker: { st in
                    let localId = UUID().uuidString
                    let att = ChatAttachment(
                        kind: "sticker",
                        label: st.title,
                        postId: st.id,
                        authorHandle: st.creatorHandle,
                        body: st.packName,
                        mediaUrl: st.imageUrl
                    )
                    thread.wrappedValue.messages.append(
                        ChatMessageItem(
                            id: localId,
                            sender: "me",
                            text: "",
                            time: "now",
                            isMe: true,
                            mediaUrl: st.imageUrl,
                            mediaType: "sticker",
                            attachment: att,
                            status: "sent"
                        )
                    )
                    thread.wrappedValue.subtitle = "Sticker"
                    Task {
                        _ = await KruzBackendClient.shared.sendMessageDetailed(
                            conversationId: t.id,
                            body: "",
                            mediaUrl: st.imageUrl,
                            mediaType: "sticker",
                            attachment: [
                                "kind": "sticker",
                                "label": st.title,
                                "body": st.packName,
                                "postId": st.id,
                                "authorHandle": st.creatorHandle ?? "",
                                "mediaUrl": st.imageUrl,
                            ]
                        )
                    }
                },
                onSelectEmoji: { token in
                    draft += token
                }
            )
        }
        .sheet(item: $inspectedStickerMsg) { sm in
            if let sUrl = sm.mediaUrl {
                KruzStickerInfoSheet(
                    stickerId: sm.attachment?.postId,
                    imageUrl: sUrl,
                    title: sm.attachment?.label ?? "",
                    packName: sm.attachment?.body ?? "Kruz Stickers",
                    creatorHandle: sm.attachment?.authorHandle,
                    palette: palette,
                    onToast: onToast
                )
            }
        }
    }

    private func bannerBar(icon: String, title: String, preview: String, onClear: @escaping () -> Void) -> some View {
        HStack {
            Image(systemName: icon).font(.system(size: 13, weight: .bold)).foregroundColor(palette.brand)
            VStack(alignment: .leading, spacing: 1) {
                Text(title).font(.system(size: 11.5, weight: .bold)).foregroundColor(palette.brand)
                KruzRichEmojiText(text: preview, fontSize: 12, color: palette.inkSecondary).lineLimit(1)
            }
            Spacer()
            Button(action: onClear) {
                Image(systemName: "xmark").font(.system(size: 11, weight: .bold)).foregroundColor(palette.inkMuted)
                    .frame(width: 24, height: 24).background(Circle().fill(palette.bgCard))
            }.buttonStyle(.plain)
        }
        .padding(.horizontal, 12).padding(.vertical, 8)
        .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
        .padding(.horizontal, 12)
    }

    private func sendTextMessage(thread: Binding<ChatThreadItem>) {
        let trimmed = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        let t = thread.wrappedValue
        let tid = t.id
        if let editId = editingMsgId, let mi = thread.wrappedValue.messages.firstIndex(where: { $0.id == editId }) {
            let prevText = thread.wrappedValue.messages[mi].text
            let prevEdited = thread.wrappedValue.messages[mi].edited
            thread.wrappedValue.messages[mi].text = trimmed
            thread.wrappedValue.messages[mi].edited = true
            editingMsgId = nil
            draft = ""
            Task {
                let res = await KruzBackendClient.shared.editChatMessageResult(messageId: editId, newBody: trimmed)
                await MainActor.run {
                    if !res.ok {
                        if let idx = thread.wrappedValue.messages.firstIndex(where: { $0.id == editId }) {
                            thread.wrappedValue.messages[idx].text = prevText
                            thread.wrappedValue.messages[idx].edited = prevEdited
                        }
                        onToast?(res.error ?? "Messages can only be edited within 15 minutes")
                    } else {
                        onToast?("Message edited")
                    }
                }
            }
            return
        }
        let slowExempt = isSlowModeExempt(isGroupAdmin: t.isAdmin, isGlobalSquare: t.isGlobalSquare, myRole: t.myRole)
        if t.isGlobalSquare && !slowExempt {
            if t.isReadOnly {
                onToast?("The Square is currently read-only.")
                return
            }
            if let mutedIso = t.mutedUntilIso,
               let mutedDate = ISO8601DateFormatter().date(from: mutedIso),
               mutedDate > Date() {
                onToast?("You are currently timed out in The Square.")
                return
            }
        }
        if t.type == "group" && !slowExempt {
            if slowModeLeft > 0 {
                onToast?("Slow mode active. Wait \(slowModeLeft)s.")
                return
            }
            if t.slowModeSeconds > 0 {
                slowModeLeft = t.slowModeSeconds
                slowModeTimer?.invalidate()
                slowModeTimer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { timer in
                    if slowModeLeft <= 1 {
                        slowModeLeft = 0
                        timer.invalidate()
                    } else {
                        slowModeLeft -= 1
                    }
                }
            }
        }
        let replyId = replyTarget?.id
        let replyObj = replyTarget.map { ReplyRef(author: $0.author, text: $0.text, messageId: $0.id) }
        let lp = draftLinkPreview
        let localMsgId = UUID().uuidString
        thread.wrappedValue.messages.append(
            ChatMessageItem(id: localMsgId, sender: "me", text: trimmed, time: "now", isMe: true, linkPreview: lp, replyTo: replyObj, status: "sent")
        )
        thread.wrappedValue.subtitle = trimmed
        draft = ""
        draftLinkPreview = nil
        draftDismissedPreviewURLs = []
        draftPreviewTask?.cancel()
        replyTarget = nil
        Task {
            let res = await KruzBackendClient.shared.sendMessageDetailed(conversationId: tid, body: trimmed, replyToId: replyId, linkPreview: lp?.jsonDictionary)
            await MainActor.run {
                switch res {
                case .success(let row):
                    if let rid = row["id"] as? String,
                       let idx = thread.wrappedValue.messages.firstIndex(where: { $0.id == localMsgId }) {
                        thread.wrappedValue.messages[idx].id = rid
                    }
                case .failure(let err):
                    thread.wrappedValue.messages.removeAll { $0.id == localMsgId }
                    let raw = err.localizedDescription
                    let msg: String
                    if raw.contains("group_slow_mode") { msg = raw.replacingOccurrences(of: #"^.*group_slow_mode:\s*"#, with: "", options: .regularExpression) }
                    else if raw.contains("square_slow_mode") { msg = raw.replacingOccurrences(of: #"^.*square_slow_mode:\s*"#, with: "", options: .regularExpression) }
                    else if raw.contains("square_muted") { msg = "You are currently timed out in The Square." }
                    else if raw.contains("square_read_only") { msg = "The Square is currently read-only." }
                    else if raw.contains("square_banned") { msg = "You have been removed from The Square." }
                    else { msg = "Message could not be sent." }
                    onToast?(msg)
                }
            }
        }
    }
}
