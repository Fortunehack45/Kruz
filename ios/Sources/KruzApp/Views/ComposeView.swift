import SwiftUI
import UIKit
import PhotosUI

struct ComposeThreadDraft: Identifiable {
    let id = UUID()
    var text: String = ""
    var photoData: Data? = nil
    var altText: String = ""
}

/// Full-Screen Multi-Mode Create Studio — 1:1 parity with Android `ComposeScreen.kt`:
/// Multi-item threads, real Supabase `posts` insert, `kruz-media` upload, poll options,
/// quote post, community picker, anonymous mask, reply policy, `@mention` autocomplete,
/// scheduled posts, drafts, and Reels video upload.
struct ComposeView: View {
    let palette: KruzPalette
    let campus: String
    var initialMode: String = "Post"
    var communities: [CommunityItem] = []
    var quotedPost: PulsePostItem? = nil
    var userHandle: String = ""
    var userAvatarUrl: String? = nil
    var isSelfSquare: Bool = false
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
    @State private var anonymousMask = false
    @State private var squadPhotoData: Data? = nil

    @State private var replyPolicyKey = "everyone"
    @State private var showReplyPolicySheet = false
    @State private var addPoll = false
    @State private var pollOptions: [String] = ["", ""]
    @State private var pollDays = 1

    @State private var subscriberOnly = false
    @State private var showScheduleSheet = false
    @State private var scheduledDate: Date? = nil
    @State private var draftDate = Date().addingTimeInterval(3600)
    @State private var drafts: [String] = UserDefaults.standard.stringArray(forKey: "kruz_compose_drafts_v1") ?? []
    @State private var showDraftsSheet = false

    @State private var pickerItem: PhotosPickerItem? = nil
    @State private var reelPickerItem: PhotosPickerItem? = nil
    @State private var reelVideoData: Data? = nil
    @State private var reelCaption = ""
    @State private var reelSound = "Original audio"

    @State private var mentionSuggestions: [(handle: String, name: String, avatarUrl: String?, isSquare: Bool)] = []
    @State private var editingMediaIdx: Int? = nil
    @State private var publishing = false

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
        self.onPublished = onPublished
        self.onOpenCreateSpace = onOpenCreateSpace
        self.onToast = onToast
        _mode = State(initialValue: quotedPost != nil ? "Post" : initialMode)
        _selectedCommunitySlug = State(initialValue: communities.first?.slug ?? "k/general")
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

    private var canSubmit: Bool {
        if publishing { return false }
        if mode == "Squad" {
            return !title.trimmingCharacters(in: .whitespaces).isEmpty
        }
        if mode == "Reel" {
            return reelVideoData != nil || !reelCaption.trimmingCharacters(in: .whitespaces).isEmpty
        }
        let hasContent = threadItems.contains { !$0.text.trimmingCharacters(in: .whitespaces).isEmpty || $0.photoData != nil }
        return hasContent || quotedPost != nil
    }

    var body: some View {
        KruzAdaptiveModalContainer(palette: palette, maxWidth: 620) {
            VStack(spacing: 0) {
                // Header
                HStack {
                    Button("Cancel") { dismiss() }
                        .font(.system(size: 15))
                        .foregroundColor(palette.inkSecondary)
                    Spacer()
                    Text(mode == "Post" ? (quotedPost != nil ? "Quote post" : "New post") : (mode == "Squad" ? "New thread" : "New reel"))
                        .font(.system(size: 15.5, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                    Spacer()
                    HStack(spacing: 10) {
                        if mode == "Post" && !drafts.isEmpty {
                            Button("Drafts (\(drafts.count))") { showDraftsSheet = true }
                                .font(.system(size: 12.5, weight: .semibold))
                                .foregroundColor(palette.brand)
                        }
                        Button(publishing ? "Posting..." : (scheduledDate != nil ? "Schedule" : "Post")) {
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

                    // Reply Policy & Schedule indicators
                    if mode == "Post" {
                        HStack {
                            Button { showReplyPolicySheet = true } label: {
                                HStack(spacing: 6) {
                                    Image(systemName: "globe")
                                    Text(replyPolicyLabel)
                                        .font(.system(size: 13, weight: .bold))
                                }
                                .foregroundColor(palette.brand)
                            }
                            .buttonStyle(.plain)
                            Spacer()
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
                            Button { showScheduleSheet = true } label: {
                                Image(systemName: "calendar").foregroundColor(scheduledDate != nil ? palette.emerald : palette.inkSecondary)
                            }
                            Button { subscriberOnly.toggle() } label: {
                                Image(systemName: subscriberOnly ? "lock.fill" : "lock.open")
                                    .foregroundColor(subscriberOnly ? palette.brand : palette.inkSecondary)
                            }
                            Button {
                                saveCurrentDraft()
                            } label: {
                                Image(systemName: "square.and.arrow.down").foregroundColor(palette.inkSecondary)
                            }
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
            .presentationDetents([.medium])
        }
        .sheet(isPresented: $showDraftsSheet) {
            NavigationStack {
                List {
                    ForEach(Array(drafts.enumerated()), id: \.offset) { idx, text in
                        Button {
                            threadItems[safeActiveIdx].text = text
                            showDraftsSheet = false
                        } label: {
                            Text(text).lineLimit(2).foregroundColor(palette.inkPrimary)
                        }
                        .swipeActions {
                            Button("Delete", role: .destructive) {
                                drafts.remove(at: idx)
                                UserDefaults.standard.set(drafts, forKey: "kruz_compose_drafts_v1")
                            }
                        }
                    }
                }
                .navigationTitle("Drafts")
                .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { showDraftsSheet = false } } }
            }
            .presentationDetents([.medium])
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
                        Button(c.slug) { selectedCommunitySlug = c.slug }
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
                        } else {
                            Text("Pick a video for your Reel")
                                .font(.system(size: 15, weight: .bold))
                                .foregroundColor(.white)
                        }
                        PhotosPicker(selection: $reelPickerItem, matching: .videos) {
                            Text(reelVideoData != nil ? "Change video" : "Open Gallery")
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
                            await MainActor.run { reelVideoData = data }
                        }
                    }
                }

                TextField("Write a caption for your reel...", text: $reelCaption, axis: .vertical)
                    .padding(12)
                    .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))

                Picker("Sound", selection: $reelSound) {
                    ForEach(reelSounds, id: \.self) { s in Text(s).tag(s) }
                }
                .pickerStyle(.segmented)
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
        var text = threadItems[safeActiveIdx].text
        if let atIdx = text.lastIndex(of: "@") {
            text = String(text[..<atIdx]) + "@\(handle) "
            threadItems[safeActiveIdx].text = text
        }
        mentionSuggestions = []
    }

    private func saveCurrentDraft() {
        let text = threadItems[safeActiveIdx].text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        drafts.insert(text, at: 0)
        drafts = Array(drafts.prefix(15))
        UserDefaults.standard.set(drafts, forKey: "kruz_compose_drafts_v1")
        onToast?("Saved to drafts")
    }

    private func publishContent() {
        guard canSubmit, let uid = KruzBackendClient.shared.currentUserId else {
            onToast?("Sign in to publish")
            return
        }
        publishing = true
        let uploadId = "post-\(UUID().uuidString)"
        KruzLiveActivityManager.shared.startOrUpdateUpload(uploadId: uploadId, mediaKind: mode, statusLabel: "Publishing \(mode.lowercased())...", progress: 0.25)

        Task {
            var success = false
            if mode == "Squad" {
                var mediaItems: [[String: Any]] = []
                if let data = squadPhotoData,
                   let url = await KruzBackendClient.shared.uploadMedia(folder: "squads", fileName: "squad.jpg", data: data, contentType: "image/jpeg") {
                    mediaItems.append(["url": url, "type": "image", "is_video": false])
                }
                let payload: [String: Any] = [
                    "author_id": uid,
                    "kind": "squad",
                    "community_slug": selectedCommunitySlug,
                    "title": title.trimmingCharacters(in: .whitespacesAndNewlines),
                    "body": squadBody.trimmingCharacters(in: .whitespacesAndNewlines),
                    "campus": campus,
                    "anonymous_mask": anonymousMask,
                    "flair": anonymousMask ? "Anonymous" : "Discussion",
                    "media_items": mediaItems,
                ]
                success = await KruzBackendClient.shared.insertRow("posts", payload: payload) != nil
            } else if mode == "Reel" {
                var vidUrl: String? = nil
                if let vData = reelVideoData {
                    KruzLiveActivityManager.shared.startOrUpdateUpload(uploadId: uploadId, mediaKind: "Reel", statusLabel: "Uploading reel video...", progress: 0.55)
                    vidUrl = await KruzBackendClient.shared.uploadMedia(folder: "reels", fileName: "reel.mp4", data: vData, contentType: "video/mp4")
                }
                let payload: [String: Any] = [
                    "author_id": uid,
                    "kind": "reel",
                    "body": reelCaption.trimmingCharacters(in: .whitespacesAndNewlines),
                    "sound_title": reelSound,
                    "campus": campus,
                    "video_url": vidUrl ?? NSNull(),
                    "media_items": vidUrl.map { [["url": $0, "type": "video", "is_video": true]] } ?? [],
                ]
                success = await KruzBackendClient.shared.insertRow("posts", payload: payload) != nil
            } else {
                // Pulse Post (or real X-style multi-post thread saved as linked `posts` rows)
                var rootPostId: String? = nil
                var prevPostId: String? = nil
                for (idx, item) in threadItems.enumerated() {
                    let cleanBody = item.text.trimmingCharacters(in: .whitespacesAndNewlines)
                    if cleanBody.isEmpty && item.photoData == nil && quotedPost == nil { continue }
                    var mediaItems: [[String: Any]] = []
                    if let data = item.photoData {
                        KruzLiveActivityManager.shared.startOrUpdateUpload(uploadId: uploadId, mediaKind: "Post", statusLabel: "Uploading photo...", progress: 0.55)
                        if let url = await KruzBackendClient.shared.uploadMedia(folder: "posts", fileName: "post_\(idx).jpg", data: data, contentType: "image/jpeg") {
                            mediaItems.append(["url": url, "type": "image", "is_video": false, "alt_text": item.altText])
                        }
                    }
                    if idx == 0 {
                        var payload: [String: Any] = [
                            "author_id": uid,
                            "kind": "pulse",
                            "body": cleanBody,
                            "campus": campus,
                            "reply_policy": replyPolicyKey,
                            "subscriber_only": subscriberOnly,
                            "media_items": mediaItems,
                            "thread_position": 0,
                        ]
                        if let q = quotedPost {
                            payload["quoted_post_id"] = q.id
                        }
                        if let sched = scheduledDate {
                            payload["scheduled_for"] = ISO8601DateFormatter().string(from: sched)
                        }
                        let cleanPoll = pollOptions.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
                        if addPoll && cleanPoll.count >= 2 {
                            payload["poll_options"] = cleanPoll.enumerated().map { ["id": "opt_\($0.offset)", "label": $0.element, "votes": 0] }
                            payload["poll_ends_in"] = "\(pollDays)d left"
                        }
                        if let inserted = await KruzBackendClient.shared.insertRow("posts", payload: payload),
                           let pid = inserted["id"] as? String {
                            rootPostId = pid
                            prevPostId = pid
                            success = true
                        }
                    } else if let rId = rootPostId, let pId = prevPostId {
                        let childPayload: [String: Any] = [
                            "author_id": uid,
                            "kind": "pulse",
                            "body": cleanBody,
                            "campus": campus,
                            "reply_policy": replyPolicyKey,
                            "subscriber_only": subscriberOnly,
                            "media_items": mediaItems,
                            "parent_post_id": pId,
                            "thread_root_id": rId,
                            "thread_position": idx,
                        ]
                        if let inserted = await KruzBackendClient.shared.insertRow("posts", payload: childPayload),
                           let childPid = inserted["id"] as? String {
                            prevPostId = childPid
                        }
                    }
                }
            }

            KruzLiveActivityManager.shared.finishUpload(uploadId: uploadId, label: success ? "Published" : "Failed")
            await MainActor.run {
                publishing = false
                if success {
                    onToast?(scheduledDate != nil ? "Post scheduled!" : "Published!")
                    onPublished?()
                    dismiss()
                } else {
                    onToast?("Could not publish right now. Please try again.")
                }
            }
        }
    }
}
