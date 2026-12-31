import SwiftUI
import PhotosUI

public struct KruzEditTarget: Identifiable {
    public let id: String
    public let kind: String // "pulse", "squad", "reel", "comment"
    public let postId: String?
    public let body: String
    public let title: String?
    public let flair: String?
    public let soundTitle: String?
    public let mediaItems: [PostMediaItem]
    public let editCount: Int

    public init(
        kind: String,
        id: String,
        postId: String? = nil,
        body: String,
        title: String? = nil,
        flair: String? = nil,
        soundTitle: String? = nil,
        mediaItems: [PostMediaItem] = [],
        editCount: Int = 0
    ) {
        self.kind = kind
        self.id = id
        self.postId = postId
        self.body = body
        self.title = title
        self.flair = flair
        self.soundTitle = soundTitle
        self.mediaItems = mediaItems
        self.editCount = editCount
    }
}

public struct KruzEditSavedResult {
    public let kind: String
    public let id: String
    public let postId: String?
    public let body: String
    public let title: String?
    public let flair: String?
    public let soundTitle: String?
    public let mediaItems: [PostMediaItem]
    public let editedAt: String?
    public let editCount: Int
}

/// Premium+ content editor for Pulse posts, Squad posts, Reels, Comments, and Replies (including media).
public struct KruzEditContentSheet: View {
    let palette: KruzPalette
    let target: KruzEditTarget
    let onSaved: (KruzEditSavedResult) -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var bodyText: String
    @State private var titleText: String
    @State private var flairText: String
    @State private var soundTitle: String
    @State private var mediaItems: [PostMediaItem]
    @State private var pendingItem: PhotosPickerItem? = nil
    @State private var saving = false
    @State private var errorMsg: String? = nil

    private let reelSounds = ["Original audio", "Trending Lagos beat", "Campus vibes", "Chill lo-fi"]

    public init(
        palette: KruzPalette,
        target: KruzEditTarget,
        onSaved: @escaping (KruzEditSavedResult) -> Void,
        onToast: @escaping (String) -> Void
    ) {
        self.palette = palette
        self.target = target
        self.onSaved = onSaved
        self.onToast = onToast
        _bodyText = State(initialValue: target.body)
        _titleText = State(initialValue: target.title ?? "")
        _flairText = State(initialValue: target.flair ?? "")
        _soundTitle = State(initialValue: target.soundTitle ?? "Original audio")
        _mediaItems = State(initialValue: target.mediaItems)
    }

    private var isComment: Bool { target.kind == "comment" }
    private var isSquad: Bool { target.kind == "squad" }
    private var isReel: Bool { target.kind == "reel" }
    private var editsRemaining: Int { max(0, 10 - target.editCount) }

    private var canSave: Bool {
        guard !saving else { return false }
        if isReel { return !mediaItems.isEmpty || !bodyText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        if isSquad { return !titleText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || !bodyText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || !mediaItems.isEmpty }
        return !bodyText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || !mediaItems.isEmpty
    }

    public var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let errorMsg, !errorMsg.isEmpty {
                        Text(errorMsg)
                            .font(.system(size: 13))
                            .foregroundColor(palette.crimson)
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(RoundedRectangle(cornerRadius: 12).fill(palette.crimson.opacity(0.12)))
                    }

                    Text("\(editsRemaining) \(editsRemaining == 1 ? "edit" : "edits") remaining")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(palette.inkMuted)

                    if isSquad {
                        TextField("Post title", text: $titleText)
                            .font(.system(size: 16, weight: .bold))
                            .padding(12)
                            .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))

                        TextField("Tag / flair (optional)", text: $flairText)
                            .font(.system(size: 13.5))
                            .padding(10)
                            .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))
                    }

                    TextField(isReel ? "Add a caption (optional)..." : "Update your text...", text: $bodyText, axis: .vertical)
                        .lineLimit(4...12)
                        .font(.system(size: 15.5))
                        .padding(12)
                        .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))

                    HStack(spacing: 8) {
                        Button {
                            let sep = (!bodyText.isEmpty && !bodyText.hasSuffix(" ")) ? " " : ""
                            bodyText += "\(sep)@"
                        } label: {
                            Text("@ Mention")
                                .font(.system(size: 12, weight: .semibold))
                                .padding(.horizontal, 12).padding(.vertical, 6)
                                .background(Capsule().fill(palette.bgCard))
                        }
                        .buttonStyle(.plain)

                        Button {
                            let sep = (!bodyText.isEmpty && !bodyText.hasSuffix(" ")) ? " " : ""
                            bodyText += "\(sep)#"
                        } label: {
                            Text("# Hashtag")
                                .font(.system(size: 12, weight: .semibold))
                                .padding(.horizontal, 12).padding(.vertical, 6)
                                .background(Capsule().fill(palette.bgCard))
                        }
                        .buttonStyle(.plain)

                        PhotosPicker(
                            selection: $pendingItem,
                            matching: isComment ? .images : .any(of: [.images, .videos])
                        ) {
                            Text(isReel ? "Replace media" : "Add media")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(palette.brand)
                                .padding(.horizontal, 12).padding(.vertical, 6)
                                .background(Capsule().fill(palette.brand.opacity(0.14)))
                        }
                        Spacer()
                    }
                    .onChange(of: pendingItem) { _, newItem in
                        guard let newItem else { return }
                        Task {
                            if let data = try? await newItem.loadTransferable(type: Data.self) {
                                let isVid = newItem.supportedContentTypes.contains { $0.conforms(to: .movie) }
                                let ext = isVid ? "mp4" : "jpg"
                                let mime = isVid ? "video/mp4" : "image/jpeg"
                                if let pubUrl = await KruzBackendClient.shared.uploadMedia(
                                    folder: isComment ? "comments" : "posts",
                                    fileName: "edit-\(Int(Date().timeIntervalSince1970)).\(ext)",
                                    data: data,
                                    contentType: mime
                                ) {
                                    await MainActor.run {
                                        let m = PostMediaItem(imageName: "", url: pubUrl, isVideo: isVid)
                                        if isComment || isReel {
                                            mediaItems = [m]
                                        } else if mediaItems.count >= 4 {
                                            mediaItems = Array(mediaItems.dropLast()) + [m]
                                        } else {
                                            mediaItems.append(m)
                                        }
                                    }
                                }
                            }
                            await MainActor.run { pendingItem = nil }
                        }
                    }

                    if isReel {
                        Picker("Sound", selection: $soundTitle) {
                            ForEach(reelSounds, id: \.self) { Text($0).tag($0) }
                        }
                        .pickerStyle(.segmented)
                    }

                    if !mediaItems.isEmpty {
                        ForEach(Array(mediaItems.enumerated()), id: \.offset) { idx, m in
                            ZStack(alignment: .topTrailing) {
                                KruzMediaFrame(imageName: m.imageName.isEmpty ? nil : m.imageName, urlString: m.url, isVideo: m.isVideo)
                                Button {
                                    mediaItems.remove(at: idx)
                                } label: {
                                    Image(systemName: "xmark")
                                        .font(.system(size: 12, weight: .bold))
                                        .foregroundColor(.white)
                                        .frame(width: 28, height: 28)
                                        .background(Circle().fill(Color.black.opacity(0.75)))
                                }
                                .padding(8)
                            }
                        }
                    }
                }
                .padding(16)
            }
            .background(palette.bgCanvas)
            .navigationTitle(isSquad ? "Edit squad post" : isReel ? "Edit reel" : isComment ? "Edit reply" : "Edit post")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button(saving ? "Saving..." : "Save") { save() }
                        .fontWeight(.bold)
                        .disabled(!canSave)
                        .foregroundColor(canSave ? palette.brand : palette.inkMuted)
                }
            }
        }
    }

    private func save() {
        saving = true
        errorMsg = nil
        Task {
            if isComment {
                let hadMedia = !target.mediaItems.isEmpty
                let firstUrl = mediaItems.first?.url
                let res = await KruzBackendClient.shared.editOwnComment(
                    commentId: target.id,
                    body: bodyText.trimmingCharacters(in: .whitespacesAndNewlines),
                    mediaUrl: firstUrl,
                    clearMedia: hadMedia && (firstUrl ?? "").isEmpty
                )
                await MainActor.run {
                    saving = false
                    switch res {
                    case .success(let obj):
                        onSaved(KruzEditSavedResult(
                            kind: target.kind,
                            id: target.id,
                            postId: target.postId,
                            body: (obj["body"] as? String) ?? bodyText.trimmingCharacters(in: .whitespacesAndNewlines),
                            title: nil,
                            flair: nil,
                            soundTitle: nil,
                            mediaItems: mediaItems,
                            editedAt: obj["edited_at"] as? String,
                            editCount: (obj["edit_count"] as? Int) ?? (target.editCount + 1)
                        ))
                        onToast("Updated")
                        dismiss()
                    case .failure(let err):
                        errorMsg = err.localizedDescription
                    }
                }
            } else {
                let mediaJson: [[String: Any]] = mediaItems.compactMap { m in
                    guard let u = m.url, !u.isEmpty else { return nil }
                    return ["url": u, "type": m.isVideo ? "video" : "image"]
                }
                let res = await KruzBackendClient.shared.editOwnPost(
                    postId: target.id,
                    body: bodyText.trimmingCharacters(in: .whitespacesAndNewlines),
                    title: isSquad ? titleText.trimmingCharacters(in: .whitespacesAndNewlines) : nil,
                    mediaJson: mediaJson,
                    flair: isSquad ? flairText.trimmingCharacters(in: .whitespacesAndNewlines) : nil,
                    soundTitle: isReel ? soundTitle : nil
                )
                await MainActor.run {
                    saving = false
                    switch res {
                    case .success(let obj):
                        onSaved(KruzEditSavedResult(
                            kind: target.kind,
                            id: target.id,
                            postId: target.postId,
                            body: (obj["body"] as? String) ?? bodyText.trimmingCharacters(in: .whitespacesAndNewlines),
                            title: isSquad ? ((obj["title"] as? String) ?? titleText.trimmingCharacters(in: .whitespacesAndNewlines)) : nil,
                            flair: isSquad ? (obj["flair"] as? String) : nil,
                            soundTitle: isReel ? soundTitle : nil,
                            mediaItems: mediaItems,
                            editedAt: obj["edited_at"] as? String,
                            editCount: (obj["edit_count"] as? Int) ?? (target.editCount + 1)
                        ))
                        onToast("Updated")
                        dismiss()
                    case .failure(let err):
                        errorMsg = err.localizedDescription
                    }
                }
            }
        }
    }
}

/// X-style public Version History viewer for edited posts, squads, reels, comments, and replies.
public struct KruzEditHistorySheet: View {
    let palette: KruzPalette
    let kind: String
    let id: String
    let title: String
    @Environment(\.dismiss) private var dismiss

    @State private var loading = true
    @State private var errorMsg: String? = nil
    @State private var versions: [KruzEditHistoryVersion] = []

    public init(palette: KruzPalette, kind: String, id: String, title: String = "Edit history") {
        self.palette = palette
        self.kind = kind
        self.id = id
        self.title = title
    }

    public var body: some View {
        NavigationStack {
            Group {
                if loading {
                    ProgressView().tint(palette.brand)
                } else if let errorMsg {
                    Text(errorMsg).font(.system(size: 14)).foregroundColor(palette.inkMuted).padding(24)
                } else if versions.isEmpty {
                    Text("No previous versions recorded.").font(.system(size: 14)).foregroundColor(palette.inkMuted).padding(24)
                } else {
                    ScrollView {
                        VStack(spacing: 12) {
                            ForEach(versions) { v in
                                VStack(alignment: .leading, spacing: 6) {
                                    HStack(spacing: 8) {
                                        Text(v.isLatest ? "Latest version" : "Version \(v.versionNumber)")
                                            .font(.system(size: 12, weight: .bold))
                                            .foregroundColor(v.isLatest ? palette.brand : palette.inkSecondary)
                                        if !v.editedAt.isEmpty {
                                            Text(String(v.editedAt.prefix(16)).replacingOccurrences(of: "T", with: " "))
                                                .font(.system(size: 11.5))
                                                .foregroundColor(palette.inkMuted)
                                        }
                                        Spacer()
                                    }
                                    if let t = v.title, !t.isEmpty {
                                        Text(t).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                                    }
                                    if !v.body.isEmpty {
                                        Text(v.body).font(.system(size: 14)).foregroundColor(palette.inkPrimary)
                                    }
                                }
                                .padding(14)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                                .overlay(RoundedRectangle(cornerRadius: 16).stroke(v.isLatest ? palette.brand.opacity(0.45) : palette.borderHairline, lineWidth: 1))
                            }
                        }
                        .padding(16)
                    }
                }
            }
            .background(palette.bgCanvas)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }.fontWeight(.bold).foregroundColor(palette.brand)
                }
            }
            .task { await load() }
        }
    }

    private func load() async {
        loading = true
        let res = kind == "comment"
            ? await KruzBackendClient.shared.getCommentEditHistory(commentId: id)
            : await KruzBackendClient.shared.getPostEditHistory(postId: id)
        await MainActor.run {
            loading = false
            switch res {
            case .failure(let err):
                errorMsg = err.localizedDescription
            case .success(let obj):
                var parsed: [KruzEditHistoryVersion] = []
                if let latest = obj["latest"] as? [String: Any] {
                    parsed.append(KruzEditHistoryVersion(
                        versionNumber: (latest["version_number"] as? Int) ?? 1,
                        isLatest: true,
                        body: (latest["body"] as? String) ?? "",
                        title: latest["title"] as? String,
                        flair: latest["flair"] as? String,
                        soundTitle: latest["sound_title"] as? String,
                        mediaItems: [],
                        editedAt: (latest["edited_at"] as? String) ?? ""
                    ))
                }
                let arr = (obj["versions"] as? [[String: Any]]) ?? (obj["history"] as? [[String: Any]]) ?? []
                for (idx, row) in arr.enumerated() {
                    parsed.append(KruzEditHistoryVersion(
                        versionNumber: (row["version_number"] as? Int) ?? (idx + 1),
                        isLatest: false,
                        body: (row["body"] as? String) ?? "",
                        title: row["title"] as? String,
                        flair: row["flair"] as? String,
                        soundTitle: row["sound_title"] as? String,
                        mediaItems: [],
                        editedAt: (row["edited_at"] as? String) ?? (row["created_at"] as? String) ?? ""
                    ))
                }
                versions = parsed
            }
        }
    }
}

/// Devices & Active Sessions settings sub-screen (X & Google style).
struct DevicesSessionsSettingsSubView: View {
    let palette: KruzPalette
    let onLogout: () -> Void
    let onToast: (String) -> Void

    @State private var loading = true
    @State private var sessions: [KruzDeviceSessionItem] = []

    var body: some View {
        let currentSess = sessions.first(where: { $0.isCurrent && $0.status == "active" })
        let otherActive = sessions.filter { !$0.isCurrent && $0.status == "active" }
        let recentRevoked = sessions.filter { $0.status == "revoked" }

        Form {
            if loading && sessions.isEmpty {
                Section { ProgressView().tint(palette.brand) }
            } else if sessions.isEmpty {
                Section {
                    Text("No active session records found.")
                        .font(.system(size: 13.5))
                        .foregroundColor(.secondary)
                }
            }
            if let cur = currentSess {
                Section("This Device") {
                    VStack(alignment: .leading, spacing: 3) {
                        HStack {
                            Text(cur.deviceName).font(.system(size: 14.5, weight: .bold))
                            Text("This device")
                                .font(.system(size: 11, weight: .bold))
                                .foregroundColor(palette.emerald)
                                .padding(.horizontal, 8).padding(.vertical, 2)
                                .background(Capsule().fill(palette.emerald.opacity(0.14)))
                        }
                        let sub = ["\(cur.osName) \(cur.osVersion)".trimmingCharacters(in: .whitespaces), cur.appOrBrowser, cur.locationLabel, cur.ipAddress]
                            .filter { !$0.isEmpty }
                            .joined(separator: " · ")
                        if !sub.isEmpty {
                            Text(sub).font(.system(size: 12.5)).foregroundColor(.secondary)
                        }
                    }
                }
            }
            if !otherActive.isEmpty {
                Section("Other Active Devices (\(otherActive.count))") {
                    ForEach(otherActive) { s in
                        VStack(alignment: .leading, spacing: 6) {
                            Text(s.deviceName).font(.system(size: 14, weight: .bold))
                            let sub = ["\(s.osName) \(s.osVersion)".trimmingCharacters(in: .whitespaces), s.appOrBrowser, s.locationLabel, s.ipAddress]
                                .filter { !$0.isEmpty }
                                .joined(separator: " · ")
                            if !sub.isEmpty {
                                Text(sub).font(.system(size: 12)).foregroundColor(.secondary)
                            }
                            HStack(spacing: 10) {
                                if !s.verifiedByUser {
                                    Button("Yes, it was me") {
                                        Task {
                                            _ = await KruzBackendClient.shared.confirmLoginSession(sessionId: s.id)
                                            await refresh()
                                        }
                                    }
                                    .font(.system(size: 12.5, weight: .bold))
                                } else {
                                    Text("Verified").font(.system(size: 12.5, weight: .bold)).foregroundColor(palette.emerald)
                                }
                                Button("Log out", role: .destructive) {
                                    Task {
                                        _ = await KruzBackendClient.shared.revokeDeviceSession(sessionId: s.id)
                                        onToast("Signed out \(s.deviceName)")
                                        await refresh()
                                    }
                                }
                                .font(.system(size: 12.5, weight: .bold))
                            }
                            .buttonStyle(.borderless)
                        }
                    }
                    Button("Log out all other devices", role: .destructive) {
                        Task {
                            _ = await KruzBackendClient.shared.revokeAllOtherDeviceSessions(includeCurrent: false)
                            onToast("Signed out all other devices")
                            await refresh()
                        }
                    }
                }
            }
            Section {
                Button("Log out all devices (including this one)", role: .destructive) {
                    Task {
                        _ = await KruzBackendClient.shared.revokeAllOtherDeviceSessions(includeCurrent: true)
                        await MainActor.run { onLogout() }
                    }
                }
            }
            if !recentRevoked.isEmpty {
                Section("Recently Signed Out") {
                    ForEach(recentRevoked.prefix(8)) { s in
                        HStack {
                            Text(s.deviceName).font(.system(size: 13.5))
                            Spacer()
                            Text("Signed out").font(.system(size: 12)).foregroundColor(.secondary)
                        }
                    }
                }
            }
        }
        .navigationTitle("Devices & Sessions")
        .task { await refresh() }
        .refreshable { await refresh() }
    }

    private func refresh() async {
        loading = true
        let list = await KruzBackendClient.shared.listMyDeviceSessions()
        await MainActor.run {
            sessions = list
            loading = false
        }
    }
}
