import SwiftUI
import UIKit
import PhotosUI

struct ComposeThreadDraft: Identifiable {
    let id = UUID()
    var text: String = ""
    var photoData: Data? = nil
    var remoteMediaUrl: String? = nil
    var altText: String = ""
}

/// Full-Screen Multi-Mode Create Studio — 1:1 parity with Android `ComposeScreen.kt`:
/// Multi-item threads, real Supabase `posts` insert, `kruz-media` upload, poll options,
/// quote post, community picker, anonymous mask, reply policy, `@mention` autocomplete,
/// scheduled posts (`posts.status = 'scheduled'`), Supabase `post_drafts` sync + local reminders,
/// two-tab Drafts | Scheduled manager, and Reels video upload.
struct ComposeView: View {
    let palette: KruzPalette
    let campus: String
    var initialMode: String = "Post"
    var communities: [CommunityItem] = []
    var quotedPost: PulsePostItem? = nil
    var userHandle: String = ""
    var userAvatarUrl: String? = nil
    var isSelfSquare: Bool = false
    @Binding var drafts: [PostDraftItem]
    @Binding var scheduledPosts: [ScheduledPostItem]
    var editingDraft: PostDraftItem? = nil
    var editingScheduledPost: ScheduledPostItem? = nil
    var draftRemindersEnabled: Bool = true
    var onPublished: (() -> Void)? = nil
    var onOpenCreateSpace: (() -> Void)? = nil
    var onToast: ((String) -> Void)? = nil

    @Environment(\.dismiss) private var dismiss

    @State private var mode: String
    @State private var threadItems: [ComposeThreadDraft] = [ComposeThreadDraft()]
    @State private var activeThreadIdx = 0
    @State private var squadBody = ""
    @State private var title = ""
    @State private var selectedCommunitySlug = "k/general"
    @State private var commFlairs: [CommunityFlairItem] = []
    @State private var commRequireFlair = false
    @State private var commIsMod = false
    @State private var selectedFlairId: String? = nil
    @State private var selectedFlairName = ""
    @State private var showFlairPicker = false
    @State private var showManageFlairs = false
    @State private var anonymousMask = false
    @State private var squadPhotoData: Data? = nil
    @State private var squadRemoteMediaUrl: String? = nil

    @State private var replyPolicyKey = "everyone"
    @State private var showReplyPolicySheet = false
    @State private var addPoll = false
    @State private var pollOptions: [String] = ["", ""]
    @State private var pollDays = 1

    @State private var subscriberOnly = false
    @State private var showScheduleSheet = false
    @State private var scheduledDate: Date? = nil
    @State private var draftDate = Date().addingTimeInterval(3600)
    @State private var reminderDate: Date? = nil
    @State private var showReminderSheet = false
    @State private var reminderPickerDate = Date().addingTimeInterval(3600)
    @State private var activeDraftId: String? = nil
    @State private var activeScheduledPostId: String? = nil
    @State private var scheduledLinkPreview: KruzLinkPreviewData? = nil
    @State private var hadInitialScheduledLinkPreview = false
    @State private var showDraftsSheet = false
    @State private var savingDraft = false

    @State private var pickerItem: PhotosPickerItem? = nil
    @State private var reelPickerItem: PhotosPickerItem? = nil
    @State private var reelVideoData: Data? = nil
    @State private var reelRemoteVideoUrl: String? = nil
    @State private var reelCaption = ""
    @State private var reelSound = "Original audio"

    @State private var mentionSuggestions: [(handle: String, name: String, avatarUrl: String?, isSquare: Bool)] = []
    @State private var editingMediaIdx: Int? = nil
    @State private var publishing = false
    @State private var showUnsavedDialog = false
    @State private var initialSnapshot: String? = nil

    private let reelSounds = ["Original audio", "Ambient Lo-Fi", "Afro Instrumental"]

    init(
        palette: KruzPalette,
        campus: String,
        initialMode: String = "Post",
        communities: [CommunityItem] = [],
        quotedPost: PulsePostItem? = nil,
        userHandle: String = "",
        userAvatarUrl: String? = nil,
        isSelfSquare: Bool = false,
        drafts: Binding<[PostDraftItem]> = .constant([]),
        scheduledPosts: Binding<[ScheduledPostItem]> = .constant([]),
        editingDraft: PostDraftItem? = nil,
        editingScheduledPost: ScheduledPostItem? = nil,
        draftRemindersEnabled: Bool = true,
        onPublished: (() -> Void)? = nil,
        onOpenCreateSpace: (() -> Void)? = nil,
        onToast: ((String) -> Void)? = nil
    ) {
        self.palette = palette
        self.campus = campus
        self.initialMode = initialMode
        self.communities = communities
        self.quotedPost = quotedPost
        self.userHandle = userHandle
        self.userAvatarUrl = userAvatarUrl
        self.isSelfSquare = isSelfSquare
        self._drafts = drafts
        self._scheduledPosts = scheduledPosts
        self.editingDraft = editingDraft
        self.editingScheduledPost = editingScheduledPost
        self.draftRemindersEnabled = draftRemindersEnabled
        self.onPublished = onPublished
        self.onOpenCreateSpace = onOpenCreateSpace
        self.onToast = onToast
        let resolvedMode: String = {
            if let d = editingDraft {
                return d.kind == "squad" ? "Squad" : (d.kind == "reel" ? "Reel" : "Post")
            }
            if let s = editingScheduledPost {
                return s.kind == "squad" ? "Squad" : (s.kind == "reel" ? "Reel" : "Post")
            }
            return quotedPost != nil ? "Post" : initialMode
        }()
        _mode = State(initialValue: resolvedMode)
        _selectedCommunitySlug = State(initialValue: editingDraft?.communitySlug ?? editingScheduledPost?.communitySlug ?? communities.first?.slug ?? "k/general")
    }

    private var safeActiveIdx: Int { min(max(activeThreadIdx, 0), max(0, threadItems.count - 1)) }
    private var activeCount: Int { threadItems.isEmpty ? 0 : threadItems[safeActiveIdx].text.count }

    private var replyPolicyLabel: String {
        switch replyPolicyKey {
        case "following": return "Accounts you follow can reply"
        case "verified": return "Only verified accounts can reply"
        case "mentioned": return "Only accounts you mention can reply"
        default: return "Everyone can reply"
        }
    }

    private var selectedFlairObj: CommunityFlairItem? {
        if let fid = selectedFlairId, let found = commFlairs.first(where: { $0.id == fid }) {
            return found
        }
        let clean = selectedFlairName.trimmingCharacters(in: .whitespacesAndNewlines)
        if !clean.isEmpty {
            return commFlairs.first(where: { $0.name.caseInsensitiveCompare(clean) == .orderedSame })
        }
        return nil
    }

    private var needsRequiredFlair: Bool {
        mode == "Squad" && commRequireFlair && !anonymousMask && selectedFlairId == nil && selectedFlairName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private var canSubmit: Bool {
        if publishing || savingDraft { return false }
        if mode == "Squad" {
            return !title.trimmingCharacters(in: .whitespaces).isEmpty && !needsRequiredFlair
        }
        if mode == "Reel" {
            return reelVideoData != nil || !(reelRemoteVideoUrl ?? "").isEmpty || !reelCaption.trimmingCharacters(in: .whitespaces).isEmpty
        }
        let hasContent = threadItems.contains { !$0.text.trimmingCharacters(in: .whitespaces).isEmpty || $0.photoData != nil || !($0.remoteMediaUrl ?? "").isEmpty }
        return hasContent || quotedPost != nil
    }

    private var canSaveDraft: Bool {
        if savingDraft || publishing { return false }
        if mode == "Squad" {
            return !title.trimmingCharacters(in: .whitespaces).isEmpty || !squadBody.trimmingCharacters(in: .whitespaces).isEmpty || squadPhotoData != nil || !(squadRemoteMediaUrl ?? "").isEmpty
        }
        if mode == "Reel" {
            return reelVideoData != nil || !(reelRemoteVideoUrl ?? "").isEmpty || !reelCaption.trimmingCharacters(in: .whitespaces).isEmpty
        }
        return threadItems.contains { !$0.text.trimmingCharacters(in: .whitespaces).isEmpty || $0.photoData != nil || !($0.remoteMediaUrl ?? "").isEmpty }
    }

    var body: some View {
        KruzAdaptiveModalContainer(palette: palette, maxWidth: 620) {
            VStack(spacing: 0) {
                // Header
                HStack {
                    Button("Cancel") { requestClose() }
                        .font(.system(size: 15))
                        .foregroundColor(palette.inkSecondary)
                    Spacer()
                    Text(mode == "Post" ? (quotedPost != nil ? "Quote post" : "New post") : (mode == "Squad" ? "New thread" : "New reel"))
                        .font(.system(size: 15.5, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                    Spacer()
                    HStack(spacing: 10) {
                        Button("Drafts (\(drafts.count + scheduledPosts.count))") { showDraftsSheet = true }
                            .font(.system(size: 12.5, weight: .semibold))
                            .foregroundColor(palette.brand)
                        let submitLabel: String = {
                            if publishing { return "Saving..." }
                            if activeScheduledPostId != nil {
                                return scheduledDate != nil ? "Update" : "Publish"
                            }
                            return scheduledDate != nil ? "Schedule" : "Post"
                        }()
                        Button(submitLabel) {
                            publishContent()
                        }
                        .disabled(!canSubmit)
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(canSubmit ? palette.btnSolidInk : palette.inkMuted)
                        .padding(.horizontal, 15)
                        .padding(.vertical, 6)
                        .background(canSubmit ? palette.btnSolidBg : palette.bgCard)
                        .clipShape(Capsule())
                    }
                }
                .padding(.horizontal, 16)
                .frame(height: 50)

                // Mode Tabs (Post · Reel · Squad · Space)
                HStack(spacing: 0) {
                    ForEach(["Post", "Reel", "Squad"], id: \.self) { m in
                        Button { mode = m } label: {
                            VStack(spacing: 8) {
                                Text(m)
                                    .font(.system(size: 13.5, weight: mode == m ? .bold : .medium))
                                    .foregroundColor(mode == m ? palette.inkPrimary : palette.inkMuted)
                                Rectangle().fill(mode == m ? palette.inkPrimary : .clear).frame(width: 36, height: 2)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.top, 8)
                        }
                        .buttonStyle(.plain)
                    }
                    if let onOpenCreateSpace {
                        Button {
                            dismiss()
                            onOpenCreateSpace()
                        } label: {
                            VStack(spacing: 8) {
                                Text("Space")
                                    .font(.system(size: 13.5, weight: .medium))
                                    .foregroundColor(palette.brand)
                                Rectangle().fill(Color.clear).frame(width: 36, height: 2)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.top, 8)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }

                if mode == "Reel" {
                    reelComposerView
                } else {
                    ScrollView {
                        if mode == "Post" {
                            postThreadComposerView
                        } else {
                            squadComposerView
                        }
                    }

                    // @mention autocomplete bar
                    if !mentionSuggestions.isEmpty {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(mentionSuggestions, id: \.handle) { m in
                                    Button {
                                        insertMention(m.handle)
                                    } label: {
                                        HStack(spacing: 6) {
                                            KruzAvatar(initials: String(m.name.prefix(2)), colorHex: 0x2E323B, avatarUrl: m.avatarUrl, size: 22, isSquare: m.isSquare)
                                            Text("@\(m.handle)")
                                                .font(.system(size: 12.5, weight: .bold))
                                                .foregroundColor(palette.inkPrimary)
                                        }
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 6)
                                        .background(Capsule().fill(palette.bgSubtle))
                                        .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(.horizontal, 16)
                            .padding(.vertical, 6)
                        }
                        .background(palette.bgCanvas)
                    }

                    // Reply Policy, Schedule & Reminder indicators
                    if mode == "Post" || scheduledDate != nil || reminderDate != nil {
                        HStack(spacing: 10) {
                            if mode == "Post" {
                                Button { showReplyPolicySheet = true } label: {
                                    HStack(spacing: 6) {
                                        Image(systemName: "globe")
                                        Text(replyPolicyLabel)
                                            .font(.system(size: 13, weight: .bold))
                                    }
                                    .foregroundColor(palette.brand)
                                }
                                .buttonStyle(.plain)
                            }
                            Spacer()
                            if let rem = reminderDate {
                                HStack(spacing: 4) {
                                    Image(systemName: "bell.fill")
                                    Text(rem.formatted(date: .abbreviated, time: .shortened))
                                    Button { reminderDate = nil } label: {
                                        Image(systemName: "xmark.circle.fill")
                                    }
                                }
                                .font(.system(size: 11.5, weight: .semibold))
                                .foregroundColor(palette.brand)
                            }
                            if let sched = scheduledDate {
                                HStack(spacing: 5) {
                                    Image(systemName: "calendar")
                                    Text(sched.formatted(date: .abbreviated, time: .shortened))
                                    Button { scheduledDate = nil } label: {
                                        Image(systemName: "xmark.circle.fill")
                                    }
                                }
                                .font(.system(size: 11.5, weight: .semibold))
                                .foregroundColor(palette.emerald)
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 8)
                    }

                    // Bottom toolbar + 280-char progress ring
                    HStack(spacing: 16) {
                        PhotosPicker(selection: $pickerItem, matching: .images) {
                            Image(systemName: "photo").foregroundColor(palette.brand)
                        }
                        if mode == "Post" {
                            Button {
                                addPoll.toggle()
                                if addPoll && pollOptions.count < 2 { pollOptions = ["", ""] }
                            } label: {
                                Image(systemName: "chart.bar.xaxis").foregroundColor(addPoll ? palette.brand : palette.inkSecondary)
                            }
                            Button { subscriberOnly.toggle() } label: {
                                Image(systemName: subscriberOnly ? "lock.fill" : "lock.open")
                                    .foregroundColor(subscriberOnly ? palette.brand : palette.inkSecondary)
                            }
                        }
                        Button { showScheduleSheet = true } label: {
                            Image(systemName: "calendar").foregroundColor(scheduledDate != nil ? palette.emerald : palette.inkSecondary)
                        }
                        if activeScheduledPostId == nil {
                            Button {
                                reminderPickerDate = reminderDate ?? Date().addingTimeInterval(3600)
                                showReminderSheet = true
                            } label: {
                                Image(systemName: reminderDate != nil ? "bell.badge.fill" : "bell")
                                    .foregroundColor(reminderDate != nil ? palette.brand : palette.inkSecondary)
                            }
                            Button {
                                saveCurrentDraft()
                            } label: {
                                Image(systemName: "square.and.arrow.down")
                                    .foregroundColor(canSaveDraft ? palette.brand : palette.inkMuted)
                            }
                            .disabled(!canSaveDraft)
                        }
                        Spacer()
                        if mode == "Post" {
                            let ratio = min(1.0, Double(activeCount) / 280.0)
                            ZStack {
                                Circle().stroke(palette.borderStrong, lineWidth: 2)
                                Circle()
                                    .trim(from: 0, to: ratio)
                                    .stroke(activeCount > 260 ? palette.coral : palette.brand, lineWidth: 2)
                                    .rotationEffect(.degrees(-90))
                            }
                            .frame(width: 22, height: 22)
                        }
                    }
                    .font(.system(size: 18))
                    .padding(.horizontal, 16)
                    .frame(height: 46)
                    .overlay(alignment: .top) { Rectangle().fill(palette.borderHairline).frame(height: 1) }
                }
            }
            .background(palette.bgCanvas)
        }
        .onChange(of: pickerItem) { item in
            Task {
                if let data = try? await item?.loadTransferable(type: Data.self) {
                    await MainActor.run {
                        if mode == "Squad" {
                            squadPhotoData = data
                        } else {
                            threadItems[safeActiveIdx].photoData = data
                        }
                    }
                }
            }
        }
        .confirmationDialog("Who can reply?", isPresented: $showReplyPolicySheet, titleVisibility: .visible) {
            Button("Everyone") { replyPolicyKey = "everyone" }
            Button("Accounts you follow") { replyPolicyKey = "following" }
            Button("Verified accounts") { replyPolicyKey = "verified" }
            Button("Only accounts you mention") { replyPolicyKey = "mentioned" }
            Button("Cancel", role: .cancel) {}
        }
        .sheet(isPresented: $showScheduleSheet) {
            NavigationStack {
                Form {
                    DatePicker("Publish date & time", selection: $draftDate, in: Date().addingTimeInterval(300)..., displayedComponents: [.date, .hourAndMinute])
                    if scheduledDate != nil {
                        Button("Clear schedule", role: .destructive) {
                            scheduledDate = nil
                            showScheduleSheet = false
                        }
                    }
                }
                .navigationTitle("Schedule Post")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Cancel") { showScheduleSheet = false } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Set") {
                            scheduledDate = draftDate
                            showScheduleSheet = false
                        }
                    }
                }
            }
            .presentationDetents([.medium, .large])
        }
        .sheet(isPresented: $showReminderSheet) {
            NavigationStack {
                Form {
                    DatePicker("Draft reminder", selection: $reminderPickerDate, in: Date().addingTimeInterval(60)..., displayedComponents: [.date, .hourAndMinute])
                    if reminderDate != nil {
                        Button("Clear reminder", role: .destructive) {
                            reminderDate = nil
                            showReminderSheet = false
                        }
                    }
                }
                .navigationTitle("Set Draft Reminder")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Cancel") { showReminderSheet = false } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Set") {
                            reminderDate = reminderPickerDate
                            showReminderSheet = false
                        }
                    }
                }
            }
            .presentationDetents([.medium, .large])
        }
        .fullScreenCover(isPresented: $showDraftsSheet) {
            NavigationStack {
                DraftsScheduledView(
                    palette: palette,
                    drafts: $drafts,
                    scheduledPosts: $scheduledPosts,
                    draftRemindersEnabled: draftRemindersEnabled,
                    fallbackAuthorHandle: userHandle,
                    fallbackAuthorAvatarUrl: userAvatarUrl,
                    fallbackIsSquare: isSelfSquare,
                    communities: communities,
                    onEditDraft: { draft in
                        loadDraftIntoComposer(draft)
                        showDraftsSheet = false
                    },
                    onEditScheduled: { sched in
                        loadScheduledIntoComposer(sched)
                        showDraftsSheet = false
                    },
                    onRefresh: { onPublished?() },
                    onToast: onToast
                )
                .navigationTitle("Drafts & Scheduled")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { showDraftsSheet = false } } }
            }
        }
        .interactiveDismissDisabled(isDirty)
        .confirmationDialog(
            activeScheduledPostId != nil ? "Save changes?" : (activeDraftId != nil ? "Update draft?" : "Save draft?"),
            isPresented: $showUnsavedDialog,
            titleVisibility: .visible
        ) {
            if activeScheduledPostId != nil {
                Button("Save changes") { publishContent() }
                    .disabled(!canSubmit)
            } else if canSaveDraft {
                Button(activeDraftId != nil ? "Update draft" : "Save draft") {
                    saveCurrentDraft()
                    dismiss()
                }
            }
            Button(activeScheduledPostId != nil || activeDraftId != nil ? "Discard changes" : "Discard", role: .destructive) {
                dismiss()
            }
            Button("Keep editing", role: .cancel) {}
        } message: {
            Text(
                activeScheduledPostId != nil
                    ? "You have unsaved edits to this scheduled post."
                    : (activeDraftId != nil ? "You have unsaved changes to this draft." : "Save this post as a draft to finish it later.")
            )
        }
        .onAppear {
            if let d = editingDraft, activeDraftId == nil {
                loadDraftIntoComposer(d)
            } else if let s = editingScheduledPost, activeScheduledPostId == nil {
                loadScheduledIntoComposer(s)
            }
            if initialSnapshot == nil {
                initialSnapshot = currentSnapshot
            }
            Task {
                async let dList = KruzBackendClient.shared.fetchMyDrafts()
                async let sList = KruzBackendClient.shared.fetchMyScheduledPosts()
                let (nextD, nextS) = await (dList, sList)
                await MainActor.run {
                    if !nextD.isEmpty || drafts.isEmpty { drafts = nextD }
                    if !nextS.isEmpty || scheduledPosts.isEmpty { scheduledPosts = nextS }
                }
            }
        }
        .task(id: "\(mode)-\(selectedCommunitySlug)") {
            guard mode == "Squad", !selectedCommunitySlug.isEmpty else { return }
            let res = await KruzBackendClient.shared.listCommunityFlairs(communitySlug: selectedCommunitySlug)
            await MainActor.run {
                if res.ok {
                    commFlairs = res.flairs
                    commRequireFlair = res.requirePostFlair
                    commIsMod = res.isAdmin
                } else {
                    commFlairs = []
                    let match = communities.first(where: { $0.slug.caseInsensitiveCompare(selectedCommunitySlug) == .orderedSame })
                    commRequireFlair = match?.requirePostFlair ?? false
                    commIsMod = match?.isAdmin ?? false
                }
            }
        }
        .sheet(isPresented: $showFlairPicker) {
            KruzFlairPickerSheet(
                palette: palette,
                communitySlug: selectedCommunitySlug,
                flairs: commFlairs,
                selectedFlairId: selectedFlairObj?.id ?? selectedFlairId,
                requirePostFlair: commRequireFlair && !anonymousMask,
                isAdmin: commIsMod || (communities.first(where: { $0.slug.caseInsensitiveCompare(selectedCommunitySlug) == .orderedSame })?.isAdmin ?? false),
                onSelect: { f in
                    if let f {
                        selectedFlairId = f.id
                        selectedFlairName = f.name
                    } else {
                        selectedFlairId = nil
                        selectedFlairName = ""
                    }
                },
                onOpenManage: { showManageFlairs = true }
            )
        }
        .sheet(isPresented: $showManageFlairs) {
            KruzManageFlairsSheet(
                palette: palette,
                communitySlug: selectedCommunitySlug,
                initialFlairs: commFlairs,
                initialRequirePostFlair: commRequireFlair,
                onUpdated: { nextFlairs, nextReq in
                    commFlairs = nextFlairs
                    commRequireFlair = nextReq
                    if let fid = selectedFlairId, !nextFlairs.contains(where: { $0.id == fid }) {
                        selectedFlairId = nil
                        selectedFlairName = ""
                    }
                },
                onToast: { onToast?($0) }
            )
        }
        .fullScreenCover(isPresented: Binding(
            get: { editingMediaIdx != nil },
            set: { if !$0 { editingMediaIdx = nil } }
        )) {
            if let idx = editingMediaIdx, threadItems.indices.contains(idx), let data = threadItems[idx].photoData {
                KruzMediaEditor(
                    palette: palette,
                    imageData: data,
                    onCancel: { editingMediaIdx = nil },
                    onApply: { edited, alt in
                        threadItems[idx].photoData = edited
                        threadItems[idx].altText = alt
                        editingMediaIdx = nil
                    }
                )
            }
        }
    }

    private var postThreadComposerView: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(threadItems.enumerated()), id: \.element.id) { idx, _ in
                let isActive = idx == safeActiveIdx
                HStack(alignment: .top, spacing: 12) {
                    VStack(spacing: 6) {
                        KruzAvatar(
                            initials: String((userHandle.isEmpty ? "K" : userHandle).prefix(2)).uppercased(),
                            colorHex: 0x2E323B,
                            avatarUrl: userAvatarUrl,
                            size: idx == 0 ? 40 : 34,
                            isSquare: isSelfSquare
                        )
                        if idx < threadItems.count - 1 {
                            RoundedRectangle(cornerRadius: 2)
                                .fill(palette.borderStrong)
                                .frame(width: 2)
                                .frame(maxHeight: .infinity)
                                .padding(.bottom, 4)
                        }
                    }
                    .frame(width: 40)

                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Text(userHandle.isEmpty ? "you" : "@\(userHandle)")
                                .font(.system(size: 14.5, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                            if threadItems.count > 1 {
                                Text("\(idx + 1)/\(threadItems.count)")
                                    .font(.system(size: 11, weight: .semibold))
                                    .foregroundColor(palette.inkMuted)
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 2)
                                    .background(palette.bgCard)
                                    .clipShape(Capsule())
                            }
                            Spacer()
                            if idx > 0 {
                                Button {
                                    threadItems.remove(at: idx)
                                    activeThreadIdx = min(safeActiveIdx, threadItems.count - 1)
                                } label: {
                                    Image(systemName: "xmark")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundColor(palette.inkMuted)
                                }
                            }
                        }

                        TextField(
                            idx == 0 ? "What's happening in \(campus)?" : "Add to this thread...",
                            text: $threadItems[idx].text,
                            axis: .vertical
                        )
                        .font(.system(size: 16))
                        .foregroundColor(palette.inkPrimary)
                        .lineLimit(3...12)
                        .onChange(of: threadItems[idx].text) { val in
                            activeThreadIdx = idx
                            refreshMentions(from: val)
                        }

                        #if canImport(UIKit)
                        if let data = threadItems[idx].photoData, let img = UIImage(data: data) {
                            ZStack(alignment: .topTrailing) {
                                Image(uiImage: img)
                                    .resizable()
                                    .scaledToFill()
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 190)
                                    .clipShape(RoundedRectangle(cornerRadius: 14))
                                HStack(spacing: 6) {
                                    Button {
                                        editingMediaIdx = idx
                                    } label: {
                                        Text("Edit")
                                            .font(.system(size: 11.5, weight: .bold))
                                            .foregroundColor(.white)
                                            .padding(.horizontal, 10)
                                            .padding(.vertical, 5)
                                            .background(Capsule().fill(Color.black.opacity(0.76)))
                                    }
                                    Button {
                                        threadItems[idx].photoData = nil
                                    } label: {
                                        Image(systemName: "xmark")
                                            .font(.system(size: 12, weight: .bold))
                                            .foregroundColor(.white)
                                            .frame(width: 26, height: 26)
                                            .background(Color.black.opacity(0.76))
                                            .clipShape(Circle())
                                    }
                                }
                                .padding(8)
                            }
                        } else if let remoteUrl = threadItems[idx].remoteMediaUrl, !remoteUrl.isEmpty {
                            ZStack(alignment: .topTrailing) {
                                KruzMediaFrame(imageName: nil, urlString: remoteUrl, isVideo: false, durationLabel: nil)
                                Button {
                                    threadItems[idx].remoteMediaUrl = nil
                                } label: {
                                    Image(systemName: "xmark")
                                        .font(.system(size: 12, weight: .bold))
                                        .foregroundColor(.white)
                                        .frame(width: 26, height: 26)
                                        .background(Color.black.opacity(0.76))
                                        .clipShape(Circle())
                                }
                                .padding(8)
                            }
                        }
                        #endif

                        if idx == 0 && addPoll {
                            VStack(alignment: .leading, spacing: 8) {
                                ForEach(pollOptions.indices, id: \.self) { pi in
                                    HStack {
                                        TextField("Choice \(pi + 1)", text: $pollOptions[pi])
                                            .font(.system(size: 14))
                                            .padding(.horizontal, 12)
                                            .frame(height: 38)
                                            .background(RoundedRectangle(cornerRadius: 10).fill(palette.bgSubtle))
                                        if pollOptions.count > 2 {
                                            Button { pollOptions.remove(at: pi) } label: {
                                                Image(systemName: "minus.circle").foregroundColor(palette.inkMuted)
                                            }
                                        }
                                    }
                                }
                                HStack {
                                    if pollOptions.count < 4 {
                                        Button("+ Add choice") { pollOptions.append("") }
                                            .font(.system(size: 12.5, weight: .bold))
                                            .foregroundColor(palette.brand)
                                    }
                                    Spacer()
                                    Menu {
                                        ForEach([1, 3, 7], id: \.self) { d in
                                            Button("\(d) day\(d > 1 ? "s" : "")") { pollDays = d }
                                        }
                                    } label: {
                                        Text("Poll length: \(pollDays)d")
                                            .font(.system(size: 12.5, weight: .semibold))
                                            .foregroundColor(palette.inkSecondary)
                                    }
                                }
                            }
                            .padding(12)
                            .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                            .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.borderHairline, lineWidth: 1))
                        }

                        if idx == 0, let q = quotedPost {
                            VStack(alignment: .leading, spacing: 4) {
                                Text("\(q.authorName) · @\(q.handle)")
                                    .font(.system(size: 12.5, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                                Text(q.body)
                                    .font(.system(size: 13))
                                    .foregroundColor(palette.inkSecondary)
                                    .lineLimit(3)
                            }
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                            .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.borderHairline, lineWidth: 1))
                        }
                    }
                    .padding(.bottom, idx < threadItems.count - 1 ? 16 : 12)
                }
                .opacity(threadItems.count > 1 && !isActive ? 0.60 : 1.0)
                .contentShape(Rectangle())
                .onTapGesture { activeThreadIdx = idx }
            }

            Button {
                threadItems.append(ComposeThreadDraft())
                activeThreadIdx = threadItems.count - 1
            } label: {
                HStack(spacing: 12) {
                    KruzAvatar(initials: "K", colorHex: 0x2E323B, avatarUrl: userAvatarUrl, size: 24, isSquare: isSelfSquare)
                        .opacity(0.45)
                        .frame(width: 40)
                    Text("Add to thread")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundColor(palette.inkMuted)
                    Spacer()
                }
                .padding(.top, 2)
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 16)
        .padding(.top, 14)
        .padding(.bottom, 24)
    }

    private var squadComposerView: some View {
        VStack(alignment: .leading, spacing: 14) {
            if !communities.isEmpty {
                Menu {
                    ForEach(communities) { c in
                        Button(c.slug) {
                            selectedCommunitySlug = c.slug
                            selectedFlairId = nil
                            selectedFlairName = ""
                        }
                    }
                } label: {
                    HStack(spacing: 6) {
                        Text(selectedCommunitySlug)
                            .font(.system(size: 13.5, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                        Image(systemName: "chevron.down")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundColor(palette.inkMuted)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(Capsule().fill(palette.bgSubtle))
                }
            }

            TextField("Thread title", text: $title)
                .font(.system(size: 20, weight: .bold))
                .foregroundColor(palette.inkPrimary)

            HStack(spacing: 8) {
                if let sf = selectedFlairObj {
                    KruzFlairPill(
                        palette: palette,
                        name: sf.name,
                        bgColorHex: sf.bgColor,
                        textColorHex: sf.textColor,
                        emoji: sf.emoji,
                        modOnly: sf.modOnly,
                        onTap: { showFlairPicker = true }
                    )
                    Button {
                        selectedFlairId = nil
                        selectedFlairName = ""
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 15))
                            .foregroundColor(palette.inkMuted)
                    }
                    .buttonStyle(.plain)
                } else if !selectedFlairName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    KruzFlairPill(palette: palette, name: selectedFlairName, onTap: { showFlairPicker = true })
                    Button {
                        selectedFlairId = nil
                        selectedFlairName = ""
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 15))
                            .foregroundColor(palette.inkMuted)
                    }
                    .buttonStyle(.plain)
                } else {
                    Button { showFlairPicker = true } label: {
                        Text("+ Add flair & tag\(commRequireFlair && !anonymousMask ? " (required)" : "")")
                            .font(.system(size: 12.5, weight: .bold))
                            .foregroundColor(needsRequiredFlair ? palette.brand : palette.inkSecondary)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(Capsule().fill(palette.bgSubtle))
                            .overlay(Capsule().stroke(needsRequiredFlair ? palette.brand : palette.borderHairline, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }

                if commIsMod || (communities.first(where: { $0.slug.caseInsensitiveCompare(selectedCommunitySlug) == .orderedSame })?.isAdmin ?? false) {
                    Button("Manage tags") { showManageFlairs = true }
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(palette.brand)
                }
                Spacer()
            }

            Toggle("Post anonymously (Mask Mode)", isOn: $anonymousMask)
                .tint(palette.brand)

            TextField("Body text (optional)", text: $squadBody, axis: .vertical)
                .font(.system(size: 15.5))
                .foregroundColor(palette.inkPrimary)
                .lineLimit(5...12)

            #if canImport(UIKit)
            if let data = squadPhotoData, let img = UIImage(data: data) {
                ZStack(alignment: .topTrailing) {
                    Image(uiImage: img).resizable().scaledToFill().frame(maxWidth: .infinity).frame(height: 190).clipShape(RoundedRectangle(cornerRadius: 14))
                    Button { squadPhotoData = nil } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(.white)
                            .frame(width: 26, height: 26)
                            .background(Circle().fill(Color.black.opacity(0.76)))
                    }
                    .padding(8)
                }
            } else if let remoteUrl = squadRemoteMediaUrl, !remoteUrl.isEmpty {
                ZStack(alignment: .topTrailing) {
                    KruzMediaFrame(imageName: nil, urlString: remoteUrl, isVideo: false, durationLabel: nil)
                    Button { squadRemoteMediaUrl = nil } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(.white)
                            .frame(width: 26, height: 26)
                            .background(Circle().fill(Color.black.opacity(0.76)))
                    }
                    .padding(8)
                }
            }
            #endif
        }
        .padding(16)
    }

    private var reelComposerView: some View {
        ScrollView {
            VStack(spacing: 16) {
                ZStack {
                    KruzLiveCameraView(frontCamera: false)
                        .frame(height: 300)
                        .clipShape(RoundedRectangle(cornerRadius: 20))
                    VStack(spacing: 10) {
                        Image(systemName: reelVideoData != nil ? "checkmark.circle.fill" : "video.fill")
                            .font(.system(size: 32))
                            .foregroundColor(reelVideoData != nil ? palette.emerald : palette.brand)
                        if let data = reelVideoData {
                            Text("Video selected (\(data.count / 1024) KB)")
                                .font(.system(size: 15, weight: .bold))
                                .foregroundColor(.white)
                        } else if !(reelRemoteVideoUrl ?? "").isEmpty {
                            Text("Saved reel video attached")
                                .font(.system(size: 15, weight: .bold))
                                .foregroundColor(.white)
                        } else {
                            Text("Pick a video for your Reel")
                                .font(.system(size: 15, weight: .bold))
                                .foregroundColor(.white)
                        }
                        PhotosPicker(selection: $reelPickerItem, matching: .videos) {
                            Text((reelVideoData != nil || !(reelRemoteVideoUrl ?? "").isEmpty) ? "Change video" : "Open Gallery")
                                .font(.system(size: 13.5, weight: .bold))
                                .foregroundColor(.black)
                                .padding(.horizontal, 18)
                                .padding(.vertical, 9)
                                .background(Color.white)
                                .clipShape(Capsule())
                        }
                    }
                    .padding(16)
                    .background(RoundedRectangle(cornerRadius: 16).fill(Color.black.opacity(0.65)))
                }
                .onChange(of: reelPickerItem) { item in
                    Task {
                        if let data = try? await item?.loadTransferable(type: Data.self) {
                            await MainActor.run {
                                reelVideoData = data
                                reelRemoteVideoUrl = nil
                            }
                        }
                    }
                }

                TextField("Write a caption for your reel...", text: $reelCaption, axis: .vertical)
                    .padding(12)
                    .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                    .onChange(of: reelCaption) { _, newVal in refreshMentions(from: newVal) }

                if !mentionSuggestions.isEmpty {
                    VStack(spacing: 0) {
                        ForEach(mentionSuggestions, id: \.handle) { m in
                            Button {
                                insertMention(m.handle)
                            } label: {
                                HStack(spacing: 10) {
                                    KruzAvatar(
                                        initials: String(m.name.prefix(2)).uppercased(),
                                        colorHex: 0x2E323B,
                                        avatarUrl: m.avatarUrl,
                                        size: 30,
                                        isSquare: m.isSquare
                                    )
                                    VStack(alignment: .leading, spacing: 1) {
                                        Text(m.name).font(.system(size: 13.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                        Text("@\(m.handle)").font(.system(size: 12)).foregroundColor(palette.inkMuted)
                                    }
                                    Spacer()
                                }
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))
                }

                HStack(spacing: 8) {
                    Button {
                        let sep = (!reelCaption.isEmpty && !reelCaption.hasSuffix(" ")) ? " " : ""
                        reelCaption += "\(sep)@"
                    } label: {
                        Text("@ Mention")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(palette.inkPrimary)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(Capsule().fill(palette.bgSubtle))
                    }
                    .buttonStyle(.plain)
                    Button {
                        let sep = (!reelCaption.isEmpty && !reelCaption.hasSuffix(" ")) ? " " : ""
                        reelCaption += "\(sep)#"
                    } label: {
                        Text("# Hashtag")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(palette.inkPrimary)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(Capsule().fill(palette.bgSubtle))
                    }
                    .buttonStyle(.plain)
                    Spacer()
                }

                Picker("Sound", selection: $reelSound) {
                    ForEach(reelSounds, id: \.self) { s in Text(s).tag(s) }
                }
                .pickerStyle(.segmented)

                HStack(spacing: 12) {
                    Button { showScheduleSheet = true } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "calendar")
                            Text(scheduledDate != nil ? "Scheduled" : "Schedule")
                        }
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(scheduledDate != nil ? palette.emerald : palette.inkPrimary)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .background(Capsule().fill(palette.bgSubtle))
                    }
                    .buttonStyle(.plain)

                    if activeScheduledPostId == nil {
                        Button {
                            reminderPickerDate = reminderDate ?? Date().addingTimeInterval(3600)
                            showReminderSheet = true
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: reminderDate != nil ? "bell.badge.fill" : "bell")
                                Text(reminderDate != nil ? "Reminder set" : "Remind me")
                            }
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(reminderDate != nil ? palette.brand : palette.inkPrimary)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .background(Capsule().fill(palette.bgSubtle))
                        }
                        .buttonStyle(.plain)

                        Spacer()

                        Button { saveCurrentDraft() } label: {
                            Text(savingDraft ? "Saving..." : "Save Draft")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(canSaveDraft ? palette.brand : palette.inkMuted)
                        }
                        .disabled(!canSaveDraft)
                    }
                }
            }
            .padding(16)
        }
        .background(palette.bgCanvas)
    }

    private func refreshMentions(from text: String) {
        let parts = text.split(separator: " ", omittingEmptySubsequences: false)
        guard let last = parts.last, last.hasPrefix("@"), last.count >= 2 else {
            mentionSuggestions = []
            return
        }
        let q = String(last.dropFirst()).lowercased()
        Task {
            let enc = q.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? q
            let rows = await KruzBackendClient.shared.fetchTable(
                "profiles",
                query: "select=handle,display_name,avatar_url,account_tier,avatar_shape&handle=ilike.*\(enc)*&limit=6"
            )
            let parsed: [(String, String, String?, Bool)] = rows.compactMap { r in
                guard let h = r["handle"] as? String else { return nil }
                let n = (r["display_name"] as? String) ?? h
                let av = r["avatar_url"] as? String
                let tier = SubscriptionTier.parse(r["account_tier"] as? String)
                let shape = ((r["avatar_shape"] as? String) ?? (tier.isOrg ? "square" : "circle")).lowercased()
                return (h, n, av, tier.isOrg && shape == "square")
            }
            await MainActor.run { mentionSuggestions = parsed }
        }
    }

    private func insertMention(_ handle: String) {
        if mode == "Reel" {
            if let atIdx = reelCaption.lastIndex(of: "@") {
                reelCaption = String(reelCaption[..<atIdx]) + "@\(handle) "
            }
        } else if mode == "Squad" {
            if let atIdx = squadBody.lastIndex(of: "@") {
                squadBody = String(squadBody[..<atIdx]) + "@\(handle) "
            }
        } else {
            var text = threadItems[safeActiveIdx].text
            if let atIdx = text.lastIndex(of: "@") {
                text = String(text[..<atIdx]) + "@\(handle) "
                threadItems[safeActiveIdx].text = text
            }
        }
        mentionSuggestions = []
    }

    private func parseIso(_ iso: String?) -> Date? {
        guard let iso = iso?.trimmingCharacters(in: .whitespacesAndNewlines), !iso.isEmpty else { return nil }
        let f1 = ISO8601DateFormatter()
        f1.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let f2 = ISO8601DateFormatter()
        f2.formatOptions = [.withInternetDateTime]
        return f1.date(from: iso) ?? f2.date(from: iso)
    }

    private func loadDraftIntoComposer(_ draft: PostDraftItem) {
        activeDraftId = draft.id
        activeScheduledPostId = nil
        scheduledLinkPreview = draft.linkPreview
        subscriberOnly = draft.subscriberOnly
        replyPolicyKey = draft.replyPolicy == "mentions" ? "mentioned" : draft.replyPolicy
        scheduledDate = parseIso(draft.scheduledForIso)
        reminderDate = parseIso(draft.reminderAtIso)
        if !draft.pollOptions.isEmpty {
            addPoll = true
            pollOptions = draft.pollOptions.count >= 2 ? draft.pollOptions : (draft.pollOptions + ["", ""]).prefix(2).map { $0 }
            pollDays = max(1, draft.pollDays)
        } else {
            addPoll = false
            pollOptions = ["", ""]
        }
        if draft.kind == "squad" {
            mode = "Squad"
            title = draft.title ?? ""
            squadBody = draft.threadItems.first?.text ?? ""
            selectedCommunitySlug = draft.communitySlug ?? (communities.first?.slug ?? "k/general")
            anonymousMask = draft.anonymousMask
            squadPhotoData = nil
            squadRemoteMediaUrl = draft.mediaItems.first?.url ?? draft.threadItems.first?.mediaItems.first?.url
        } else if draft.kind == "reel" {
            mode = "Reel"
            reelCaption = draft.threadItems.first?.text ?? ""
            reelSound = draft.soundTitle ?? "Original audio"
            reelVideoData = nil
            reelRemoteVideoUrl = draft.mediaItems.first?.url ?? draft.threadItems.first?.mediaItems.first?.url
        } else {
            mode = "Post"
            if draft.threadItems.isEmpty {
                threadItems = [ComposeThreadDraft()]
            } else {
                threadItems = draft.threadItems.map { item in
                    ComposeThreadDraft(
                        text: item.text,
                        photoData: nil,
                        remoteMediaUrl: item.mediaItems.first?.url,
                        altText: item.mediaItems.first?.altText ?? ""
                    )
                }
            }
            activeThreadIdx = 0
        }
    }

    private var currentSnapshot: String {
        let thr = threadItems.map { "\($0.text):\($0.remoteMediaUrl ?? ""):\($0.photoData?.count ?? 0)" }.joined(separator: ";")
        let sched = scheduledDate.map { ISO8601DateFormatter().string(from: $0) } ?? ""
        return "\(mode)|\(title)|\(squadBody)|\(selectedCommunitySlug)|\(selectedFlairName)|\(anonymousMask)|\(reelCaption)|\(reelRemoteVideoUrl ?? "")|\(replyPolicyKey)|\(sched)|\(scheduledLinkPreview?.url ?? "")|\(thr)"
    }

    private var isDirty: Bool {
        guard let initialSnapshot else { return false }
        return currentSnapshot != initialSnapshot
    }

    private func requestClose() {
        if !isDirty {
            dismiss()
        } else {
            showUnsavedDialog = true
        }
    }

    private func loadScheduledIntoComposer(_ item: ScheduledPostItem) {
        activeScheduledPostId = item.id
        activeDraftId = nil
        reminderDate = nil
        scheduledLinkPreview = item.linkPreview
        hadInitialScheduledLinkPreview = (item.linkPreview != nil)
        scheduledDate = parseIso(item.scheduledForIso) ?? Date().addingTimeInterval(3600)
        subscriberOnly = item.subscriberOnly
        replyPolicyKey = item.replyPolicy == "mentions" ? "mentioned" : item.replyPolicy
        if !item.pollOptions.isEmpty {
            addPoll = true
            pollOptions = item.pollOptions.count >= 2 ? item.pollOptions : ["", ""]
            pollDays = max(1, item.pollDays)
        } else {
            addPoll = false
            pollOptions = ["", ""]
        }
        if item.kind == "squad" {
            mode = "Squad"
            title = item.title ?? ""
            squadBody = item.body
            selectedCommunitySlug = item.communitySlug ?? (communities.first?.slug ?? "k/general")
            selectedFlairId = item.flairId
            selectedFlairName = item.flair ?? ""
            anonymousMask = item.anonymousMask
            squadPhotoData = nil
            squadRemoteMediaUrl = item.mediaItems.first?.url
        } else if item.kind == "reel" {
            mode = "Reel"
            reelCaption = item.body
            reelSound = item.soundTitle ?? "Original audio"
            reelVideoData = nil
            reelRemoteVideoUrl = item.mediaItems.first(where: { $0.isVideo })?.url ?? item.mediaItems.first?.url
        } else {
            mode = "Post"
            if !item.threadItems.isEmpty {
                threadItems = item.threadItems.map { part in
                    ComposeThreadDraft(
                        text: part.text,
                        photoData: nil,
                        remoteMediaUrl: part.mediaItems.first?.url,
                        altText: part.mediaItems.first?.altText ?? ""
                    )
                }
            } else {
                threadItems = [ComposeThreadDraft(
                    text: item.body,
                    photoData: nil,
                    remoteMediaUrl: item.mediaItems.first?.url,
                    altText: item.mediaItems.first?.altText ?? ""
                )]
            }
            activeThreadIdx = 0
        }
    }

    private func saveCurrentDraft() {
        guard canSaveDraft, let uid = KruzBackendClient.shared.currentUserId, !uid.isEmpty else {
            onToast?("Sign in to save drafts")
            return
        }
        savingDraft = true
        let currentKind = mode == "Squad" ? "squad" : (mode == "Reel" ? "reel" : "pulse")
        let schedIso = scheduledDate.map { ISO8601DateFormatter().string(from: $0) }
        let remIso = reminderDate.map { ISO8601DateFormatter().string(from: $0) }
        let cleanPoll = addPoll ? pollOptions.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty } : []

        Task {
            var draftThreads: [DraftThreadItem] = []
            var topMedia: [DraftMediaRef] = []

            if currentKind == "squad" {
                if let data = squadPhotoData,
                   let url = await KruzBackendClient.shared.uploadMedia(folder: "drafts", fileName: "squad_draft.jpg", data: data, contentType: "image/jpeg") {
                    topMedia.append(DraftMediaRef(url: url, type: "image"))
                } else if let remote = squadRemoteMediaUrl, !remote.isEmpty {
                    topMedia.append(DraftMediaRef(url: remote, type: "image"))
                }
                draftThreads = [DraftThreadItem(text: squadBody.trimmingCharacters(in: .whitespacesAndNewlines), mediaItems: topMedia)]
            } else if currentKind == "reel" {
                if let vData = reelVideoData,
                   let url = await KruzBackendClient.shared.uploadMedia(folder: "drafts", fileName: "reel_draft.mp4", data: vData, contentType: "video/mp4") {
                    topMedia.append(DraftMediaRef(url: url, type: "video"))
                } else if let remote = reelRemoteVideoUrl, !remote.isEmpty {
                    topMedia.append(DraftMediaRef(url: remote, type: "video"))
                }
                draftThreads = [DraftThreadItem(text: reelCaption.trimmingCharacters(in: .whitespacesAndNewlines), mediaItems: topMedia)]
            } else {
                for (idx, item) in threadItems.enumerated() {
                    var refs: [DraftMediaRef] = []
                    if let data = item.photoData,
                       let url = await KruzBackendClient.shared.uploadMedia(folder: "drafts", fileName: "draft_\(idx).jpg", data: data, contentType: "image/jpeg") {
                        refs.append(DraftMediaRef(url: url, type: "image", altText: item.altText))
                    } else if let remote = item.remoteMediaUrl, !remote.isEmpty {
                        refs.append(DraftMediaRef(url: remote, type: "image", altText: item.altText))
                    }
                    if idx == 0 { topMedia = refs }
                    draftThreads.append(DraftThreadItem(text: item.text.trimmingCharacters(in: .whitespacesAndNewlines), mediaItems: refs))
                }
            }

            let draftModel = PostDraftItem(
                id: activeDraftId ?? "",
                userId: uid,
                kind: currentKind,
                threadItems: draftThreads,
                title: currentKind == "squad" ? title.trimmingCharacters(in: .whitespacesAndNewlines) : nil,
                communitySlug: currentKind == "squad" ? selectedCommunitySlug : nil,
                flair: currentKind == "squad" ? (anonymousMask ? "Anonymous" : (selectedFlairObj?.name ?? (selectedFlairName.isEmpty ? nil : selectedFlairName))) : nil,
                flairId: currentKind == "squad" && !anonymousMask ? (selectedFlairObj?.id ?? selectedFlairId) : nil,
                anonymousMask: currentKind == "squad" ? anonymousMask : false,
                pollOptions: cleanPoll,
                pollDays: pollDays,
                replyPolicy: replyPolicyKey == "mentioned" ? "mentions" : replyPolicyKey,
                quotedPostId: quotedPost?.id,
                subscriberOnly: subscriberOnly,
                soundTitle: currentKind == "reel" ? reelSound : nil,
                mediaItems: topMedia,
                linkPreview: currentKind != "reel" ? scheduledLinkPreview : nil,
                scheduledForIso: schedIso,
                reminderAtIso: remIso
            )

            let saved = await KruzBackendClient.shared.upsertDraft(draftModel)
            await MainActor.run {
                savingDraft = false
                if let saved {
                    activeDraftId = saved.id
                    if let idx = drafts.firstIndex(where: { $0.id == saved.id }) {
                        drafts[idx] = saved
                    } else {
                        drafts.insert(saved, at: 0)
                    }
                    if let rem = reminderDate {
                        KruzPushManager.shared.scheduleDraftReminder(
                            draftId: saved.id,
                            body: saved.previewText,
                            fireDate: rem,
                            enabled: draftRemindersEnabled
                        )
                    } else {
                        KruzPushManager.shared.cancelDraftReminder(draftId: saved.id)
                    }
                    onToast?(reminderDate != nil ? "Draft & reminder saved" : "Saved to drafts")
                } else {
                    onToast?("Could not save draft right now.")
                }
            }
        }
    }

    private func publishContent() {
        guard canSubmit, let uid = KruzBackendClient.shared.currentUserId else {
            onToast?("Sign in to publish")
            return
        }
        publishing = true
        let uploadId = "post-\(UUID().uuidString)"
        let isScheduled = scheduledDate != nil
        let schedIso = scheduledDate.map { ISO8601DateFormatter().string(from: $0) }
        KruzLiveActivityManager.shared.startOrUpdateUpload(uploadId: uploadId, mediaKind: mode, statusLabel: isScheduled ? "Scheduling \(mode.lowercased())..." : "Publishing \(mode.lowercased())...", progress: 0.25)

        Task {
            var success = false
            if let existingSchedId = activeScheduledPostId {
                let normPolicy = replyPolicyKey == "mentioned" ? "mentions" : replyPolicyKey
                if let schedIso {
                    let nextBody = mode == "Squad"
                        ? squadBody.trimmingCharacters(in: .whitespacesAndNewlines)
                        : (mode == "Reel" ? reelCaption.trimmingCharacters(in: .whitespacesAndNewlines) : (threadItems.first?.text.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""))
                    var threadPayload: [[String: Any]]? = nil
                    if mode == "Post" {
                        var arr: [[String: Any]] = []
                        for (idx, it) in threadItems.enumerated() {
                            let txt = it.text.trimmingCharacters(in: .whitespacesAndNewlines)
                            if idx > 0 && txt.isEmpty && it.photoData == nil && (it.remoteMediaUrl ?? "").isEmpty { continue }
                            var mArr: [[String: Any]] = []
                            if let data = it.photoData,
                               let u = await KruzBackendClient.shared.uploadMedia(folder: "posts", fileName: "post_\(idx).jpg", data: data, contentType: "image/jpeg") {
                                mArr.append(["url": u, "type": "image", "is_video": false, "alt_text": it.altText])
                            } else if let remote = it.remoteMediaUrl, !remote.isEmpty {
                                mArr.append(["url": remote, "type": "image", "is_video": false, "alt_text": it.altText])
                            }
                            arr.append(["text": txt, "media_items": mArr])
                        }
                        threadPayload = arr
                    }
                    let res = await KruzBackendClient.shared.updateOwnScheduledPost(
                        postId: existingSchedId,
                        body: nextBody,
                        title: mode == "Squad" ? title.trimmingCharacters(in: .whitespacesAndNewlines) : nil,
                        scheduledForIso: schedIso,
                        replyPolicy: normPolicy,
                        communitySlug: mode == "Squad" ? selectedCommunitySlug : nil,
                        flair: mode == "Squad" ? (anonymousMask ? "Anonymous" : (selectedFlairObj?.name ?? selectedFlairName)) : nil,
                        linkPreviewJson: mode != "Reel" ? scheduledLinkPreview?.jsonDictionary : nil,
                        clearLinkPreview: mode != "Reel" && scheduledLinkPreview == nil && hadInitialScheduledLinkPreview,
                        threadItemsJson: threadPayload
                    )
                    if case .success = res { success = true }
                } else {
                    let res = await KruzBackendClient.shared.publishScheduledPostNow(postId: existingSchedId)
                    if case .success = res { success = true }
                }
            } else if mode == "Squad" {
                var mediaItems: [[String: Any]] = []
                if let data = squadPhotoData,
                   let url = await KruzBackendClient.shared.uploadMedia(folder: "squads", fileName: "squad.jpg", data: data, contentType: "image/jpeg") {
                    mediaItems.append(["url": url, "type": "image", "is_video": false])
                } else if let remote = squadRemoteMediaUrl, !remote.isEmpty {
                    mediaItems.append(["url": remote, "type": "image", "is_video": false])
                }
                var payload: [String: Any] = [
                    "author_id": uid,
                    "kind": "squad",
                    "status": isScheduled ? "scheduled" : "published",
                    "community_slug": selectedCommunitySlug,
                    "title": title.trimmingCharacters(in: .whitespacesAndNewlines),
                    "body": squadBody.trimmingCharacters(in: .whitespacesAndNewlines),
                    "campus": campus,
                    "anonymous_mask": anonymousMask,
                    "flair": anonymousMask ? "Anonymous" : (selectedFlairObj?.name ?? selectedFlairName),
                    "media_json": mediaItems,
                ]
                if !anonymousMask, let fid = selectedFlairObj?.id ?? selectedFlairId, !fid.isEmpty {
                    payload["flair_id"] = fid
                }
                if let schedIso { payload["scheduled_for"] = schedIso }
                success = await KruzBackendClient.shared.insertRow("posts", payload: payload) != nil
            } else if mode == "Reel" {
                var vidUrl: String? = reelRemoteVideoUrl
                if let vData = reelVideoData {
                    KruzLiveActivityManager.shared.startOrUpdateUpload(uploadId: uploadId, mediaKind: "Reel", statusLabel: "Uploading reel video...", progress: 0.55)
                    vidUrl = await KruzBackendClient.shared.uploadMedia(folder: "reels", fileName: "reel.mp4", data: vData, contentType: "video/mp4")
                }
                var payload: [String: Any] = [
                    "author_id": uid,
                    "kind": "reel",
                    "status": isScheduled ? "scheduled" : "published",
                    "body": reelCaption.trimmingCharacters(in: .whitespacesAndNewlines),
                    "sound_title": reelSound,
                    "campus": campus,
                    "media_json": vidUrl.map { [["url": $0, "type": "video", "is_video": true]] } ?? [],
                ]
                if let schedIso { payload["scheduled_for"] = schedIso }
                success = await KruzBackendClient.shared.insertRow("posts", payload: payload) != nil
            } else {
                // Pulse Post (or real X-style multi-post thread saved as linked `posts` rows)
                var rootPostId: String? = nil
                var prevPostId: String? = nil
                for (idx, item) in threadItems.enumerated() {
                    let cleanBody = item.text.trimmingCharacters(in: .whitespacesAndNewlines)
                    if cleanBody.isEmpty && item.photoData == nil && (item.remoteMediaUrl ?? "").isEmpty && quotedPost == nil { continue }
                    var mediaItems: [[String: Any]] = []
                    if let data = item.photoData {
                        KruzLiveActivityManager.shared.startOrUpdateUpload(uploadId: uploadId, mediaKind: "Post", statusLabel: "Uploading photo...", progress: 0.55)
                        if let url = await KruzBackendClient.shared.uploadMedia(folder: "posts", fileName: "post_\(idx).jpg", data: data, contentType: "image/jpeg") {
                            mediaItems.append(["url": url, "type": "image", "is_video": false, "alt_text": item.altText])
                        }
                    } else if let remote = item.remoteMediaUrl, !remote.isEmpty {
                        mediaItems.append(["url": remote, "type": "image", "is_video": false, "alt_text": item.altText])
                    }
                    if idx == 0 {
                        var payload: [String: Any] = [
                            "author_id": uid,
                            "kind": "pulse",
                            "status": isScheduled ? "scheduled" : "published",
                            "body": cleanBody,
                            "campus": campus,
                            "reply_policy": replyPolicyKey == "mentioned" ? "mentions" : replyPolicyKey,
                            "subscriber_only": subscriberOnly,
                            "media_json": mediaItems,
                            "thread_position": 0,
                        ]
                        if let q = quotedPost {
                            payload["quoted_post_id"] = q.id
                        }
                        if let schedIso {
                            payload["scheduled_for"] = schedIso
                        }
                        let cleanPoll = pollOptions.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
                        if addPoll && cleanPoll.count >= 2 {
                            let builtOpts = cleanPoll.enumerated().map {
                                ["id": "opt_\($0.offset)", "label": $0.element, "votes": 0] as [String: Any]
                            }
                            payload["poll_json"] = [
                                "total_votes": 0,
                                "ends_in": "\(pollDays)d left",
                                "options": builtOpts,
                            ]
                        }
                        if let inserted = await KruzBackendClient.shared.insertRow("posts", payload: payload),
                           let pid = inserted["id"] as? String {
                            rootPostId = pid
                            prevPostId = pid
                            success = true
                        }
                    } else if let rId = rootPostId, let pId = prevPostId {
                        var childPayload: [String: Any] = [
                            "author_id": uid,
                            "kind": "pulse",
                            "status": isScheduled ? "scheduled" : "published",
                            "body": cleanBody,
                            "campus": campus,
                            "reply_policy": replyPolicyKey == "mentioned" ? "mentions" : replyPolicyKey,
                            "subscriber_only": subscriberOnly,
                            "media_json": mediaItems,
                            "parent_post_id": pId,
                            "thread_root_id": rId,
                            "thread_position": idx,
                        ]
                        if let schedIso {
                            childPayload["scheduled_for"] = schedIso
                        }
                        if let inserted = await KruzBackendClient.shared.insertRow("posts", payload: childPayload),
                           let childPid = inserted["id"] as? String {
                            prevPostId = childPid
                        }
                    }
                }
            }

            if success, let did = activeDraftId, !did.isEmpty {
                _ = await KruzBackendClient.shared.deleteDraft(did)
                await MainActor.run {
                    drafts.removeAll { $0.id == did }
                }
            }

            KruzLiveActivityManager.shared.finishUpload(uploadId: uploadId, label: success ? (isScheduled ? "Scheduled" : "Published") : "Failed")
            await MainActor.run {
                publishing = false
                if success {
                    onToast?(activeScheduledPostId != nil ? (isScheduled ? "Schedule updated!" : "Published now!") : (isScheduled ? "Post scheduled!" : "Published!"))
                    onPublished?()
                    dismiss()
                } else {
                    onToast?("Could not publish right now. Please try again.")
                }
            }
        }
    }
}
