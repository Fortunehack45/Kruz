import SwiftUI

/// Two-tab Drafts | Scheduled manager backed by Supabase `post_drafts` + `posts(status='scheduled')`
/// and local `UNCalendarNotificationTrigger` reminders via `KruzPushManager`.
/// Scheduled posts render as native Pulse, Squad, or 9:16 Reel preview cards.
struct DraftsScheduledView: View {
    let palette: KruzPalette
    @Binding var drafts: [PostDraftItem]
    @Binding var scheduledPosts: [ScheduledPostItem]
    var draftRemindersEnabled: Bool = true
    var initialTab: Int = 0 // 0 = Drafts, 1 = Scheduled
    var currentProfile: KruzUserProfile? = nil
    var fallbackAuthorHandle: String = ""
    var fallbackAuthorAvatarUrl: String? = nil
    var fallbackIsSquare: Bool = false
    var communities: [CommunityItem] = []
    let onEditDraft: (PostDraftItem) -> Void
    let onEditScheduled: (ScheduledPostItem) -> Void
    var onRefresh: (() -> Void)? = nil
    var onToast: ((String) -> Void)? = nil

    @State private var activeTab: Int
    @State private var rescheduleTarget: ScheduledPostItem? = nil
    @State private var rescheduleDate: Date = Date().addingTimeInterval(3600)
    @State private var reminderDraftTarget: PostDraftItem? = nil
    @State private var reminderDate: Date = Date().addingTimeInterval(3600)
    @State private var busyIds: Set<String> = []
    @State private var expandedThreadIds: Set<String> = []

    init(
        palette: KruzPalette,
        drafts: Binding<[PostDraftItem]>,
        scheduledPosts: Binding<[ScheduledPostItem]>,
        draftRemindersEnabled: Bool = true,
        initialTab: Int = 0,
        currentProfile: KruzUserProfile? = nil,
        fallbackAuthorHandle: String = "",
        fallbackAuthorAvatarUrl: String? = nil,
        fallbackIsSquare: Bool = false,
        communities: [CommunityItem] = [],
        onEditDraft: @escaping (PostDraftItem) -> Void,
        onEditScheduled: @escaping (ScheduledPostItem) -> Void,
        onRefresh: (() -> Void)? = nil,
        onToast: ((String) -> Void)? = nil
    ) {
        self.palette = palette
        self._drafts = drafts
        self._scheduledPosts = scheduledPosts
        self.draftRemindersEnabled = draftRemindersEnabled
        self.initialTab = initialTab
        self.currentProfile = currentProfile
        self.fallbackAuthorHandle = fallbackAuthorHandle
        self.fallbackAuthorAvatarUrl = fallbackAuthorAvatarUrl
        self.fallbackIsSquare = fallbackIsSquare
        self.communities = communities
        self.onEditDraft = onEditDraft
        self.onEditScheduled = onEditScheduled
        self.onRefresh = onRefresh
        self.onToast = onToast
        _activeTab = State(initialValue: initialTab)
    }

    private var authorHandle: String {
        let raw = (currentProfile?.handle ?? fallbackAuthorHandle).trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
        return raw.isEmpty ? "you" : raw
    }

    private var authorName: String {
        let raw = (currentProfile?.displayName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return raw.isEmpty ? authorHandle : raw
    }

    private var authorAvatarUrl: String? {
        currentProfile?.avatarUrl ?? fallbackAuthorAvatarUrl
    }

    private var authorIsSquare: Bool {
        currentProfile?.isSquareAvatar ?? fallbackIsSquare
    }

    private var authorTier: SubscriptionTier {
        currentProfile?.tier ?? .free
    }

    private var authorInitials: String {
        KruzSupabaseDataService.initials(from: authorName)
    }

    var body: some View {
        KruzCenteredFeedContainer(maxWidth: 700) {
        VStack(spacing: 0) {
            Picker("Manager tab", selection: $activeTab) {
                Text("Drafts (\(drafts.count))").tag(0)
                Text("Scheduled (\(scheduledPosts.count))").tag(1)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)

            ScrollView {
                LazyVStack(spacing: 14) {
                    if activeTab == 0 {
                        if drafts.isEmpty {
                            emptyState(
                                icon: "doc.text",
                                title: "No saved drafts",
                                subtitle: "Save Pulse threads, Squad posts, or Reels as drafts and set reminders to finish them later."
                            )
                        } else {
                            ForEach(drafts) { draft in
                                draftCard(draft)
                            }
                        }
                    } else {
                        if scheduledPosts.isEmpty {
                            emptyState(
                                icon: "calendar.badge.clock",
                                title: "No scheduled posts",
                                subtitle: "Schedule a post in the composer to publish it automatically at the right time."
                            )
                        } else {
                            ForEach(scheduledPosts) { item in
                                scheduledCard(item)
                            }
                        }
                    }
                }
                .padding(16)
            }
            .refreshable {
                await reloadLists()
                onRefresh?()
            }
        }
        }
        .background(palette.bgCanvas)
        .sheet(item: $rescheduleTarget) { target in
            NavigationStack {
                Form {
                    DatePicker(
                        "New publish time",
                        selection: $rescheduleDate,
                        in: Date().addingTimeInterval(120)...,
                        displayedComponents: [.date, .hourAndMinute]
                    )
                }
                .navigationTitle("Reschedule Post")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") { rescheduleTarget = nil }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Save") {
                            let nextIso = ISO8601DateFormatter().string(from: rescheduleDate)
                            let targetId = target.id
                            rescheduleTarget = nil
                            busyIds.insert(targetId)
                            Task {
                                let res = await KruzBackendClient.shared.updateOwnScheduledPost(
                                    postId: targetId,
                                    scheduledForIso: nextIso
                                )
                                await MainActor.run {
                                    busyIds.remove(targetId)
                                    switch res {
                                    case .success:
                                        if let idx = scheduledPosts.firstIndex(where: { $0.id == targetId }) {
                                            scheduledPosts[idx].scheduledForIso = nextIso
                                        }
                                        onToast?("Rescheduled!")
                                    case .failure(let err):
                                        onToast?(KruzErrorFormatter.friendly(error: err))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .presentationDetents([.medium, .large])
        }
        .sheet(item: $reminderDraftTarget) { target in
            NavigationStack {
                Form {
                    DatePicker(
                        "Remind me at",
                        selection: $reminderDate,
                        in: Date().addingTimeInterval(60)...,
                        displayedComponents: [.date, .hourAndMinute]
                    )
                    if target.reminderAtIso != nil {
                        Button("Turn off reminder", role: .destructive) {
                            updateDraftReminder(target, newDate: nil)
                            reminderDraftTarget = nil
                        }
                    }
                }
                .navigationTitle("Draft Reminder")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") { reminderDraftTarget = nil }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Set Reminder") {
                            let chosen = reminderDate
                            reminderDraftTarget = nil
                            updateDraftReminder(target, newDate: chosen)
                        }
                    }
                }
            }
            .presentationDetents([.medium, .large])
        }
    }

    private func emptyState(icon: String, title: String, subtitle: String) -> some View {
        VStack(spacing: 10) {
            Image(systemName: icon)
                .font(.system(size: 30))
                .foregroundColor(palette.inkMuted)
            Text(title)
                .font(.system(size: 16, weight: .bold))
                .foregroundColor(palette.inkPrimary)
            Text(subtitle)
                .font(.system(size: 13))
                .foregroundColor(palette.inkMuted)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 48)
        .padding(.horizontal, 24)
    }

    private func draftCard(_ draft: PostDraftItem) -> some View {
        let isBusy = busyIds.contains(draft.id)
        let hasReminder = (draft.reminderAtIso ?? "").isEmpty == false
        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                modeBadge(draft.kind)
                if draft.threadItems.count > 1 {
                    Text("\(draft.threadItems.count) posts")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(palette.inkMuted)
                }
                Spacer()
                Text(KruzSupabaseDataService.relativeTime(from: draft.updatedAtIso))
                    .font(.system(size: 11.5))
                    .foregroundColor(palette.inkMuted)
            }

            if draft.kind.lowercased() == "pulse" {
                let railItems = draft.threadItems.isEmpty
                    ? [DraftThreadItem(id: draft.id, text: "", mediaItems: draft.mediaItems)]
                    : draft.threadItems
                threadPreviewRail(
                    cardId: "d-\(draft.id)",
                    items: railItems,
                    statusLabel: "Draft",
                    pollOptions: draft.pollOptions,
                    linkPreview: draft.linkPreview,
                    showActionRow: false
                )
            } else {
                Text(draft.previewText)
                    .font(.system(size: 14.5, weight: .medium))
                    .foregroundColor(palette.inkPrimary)
                    .lineLimit(3)
                    .multilineTextAlignment(.leading)
            }

            if let remIso = draft.reminderAtIso, !remIso.isEmpty {
                HStack(spacing: 5) {
                    Image(systemName: "bell.badge.fill")
                        .font(.system(size: 11))
                        .foregroundColor(palette.brand)
                    Text("Reminder: \(formatIsoDisplay(remIso))")
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundColor(palette.brand)
                }
            }

            HStack(spacing: 8) {
                Button {
                    onEditDraft(draft)
                } label: {
                    Text("Edit")
                        .font(.system(size: 12.5, weight: .bold))
                        .foregroundColor(palette.btnSolidInk)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 6)
                        .background(Capsule().fill(palette.btnSolidBg))
                }
                .buttonStyle(.plain)

                Button {
                    if let remIso = draft.reminderAtIso, let d = parseIsoDate(remIso), d > Date() {
                        reminderDate = d
                    } else {
                        reminderDate = Date().addingTimeInterval(3600)
                    }
                    reminderDraftTarget = draft
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: hasReminder ? "bell.fill" : "bell")
                        Text(hasReminder ? "Reminder on" : "Remind me")
                    }
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(hasReminder ? palette.brand : palette.inkSecondary)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(Capsule().fill(palette.bgCard))
                }
                .buttonStyle(.plain)

                Spacer()

                Button {
                    busyIds.insert(draft.id)
                    let targetId = draft.id
                    Task {
                        let ok = await KruzBackendClient.shared.deleteDraft(targetId)
                        await MainActor.run {
                            busyIds.remove(targetId)
                            if ok {
                                drafts.removeAll { $0.id == targetId }
                                onToast?("Draft deleted")
                            } else {
                                onToast?("Could not delete draft")
                            }
                        }
                    }
                } label: {
                    Image(systemName: "trash")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(palette.crimson)
                        .frame(width: 32, height: 32)
                        .background(Circle().fill(palette.bgCard))
                }
                .disabled(isBusy)
                .buttonStyle(.plain)
            }
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.borderHairline, lineWidth: 1))
    }

    private func scheduledCard(_ item: ScheduledPostItem) -> some View {
        let isBusy = busyIds.contains(item.id)
        let countdown = relativeCountdown(item.scheduledForIso)
        let kindNorm = item.kind.lowercased()
        let displayBody = item.linkPreview != nil
            ? kruzStripPreviewURL(from: item.body, previewUrl: item.linkPreview?.url)
            : item.body

        return VStack(alignment: .leading, spacing: 0) {
            // Top Schedule Metadata Strip
            HStack(spacing: 8) {
                HStack(spacing: 5) {
                    Image(systemName: "clock")
                        .font(.system(size: 11.5, weight: .bold))
                        .foregroundColor(palette.brand)
                    Text(formatIsoDisplay(item.scheduledForIso))
                        .font(.system(size: 12.5, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .lineLimit(1)
                    if !countdown.isEmpty {
                        Text("· \(countdown)")
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundColor(palette.inkMuted)
                    }
                }
                Spacer()
                Text(kindNorm == "squad" ? "Squad" : (kindNorm == "reel" ? "Reel" : "Post"))
                    .font(.system(size: 11, weight: .bold))
                    .foregroundColor(palette.inkSecondary)
                    .padding(.horizontal, 9)
                    .padding(.vertical, 3)
                    .background(Capsule().fill(palette.bgCanvas))
                    .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 9)
            .background(palette.bgCard)

            Divider().background(palette.borderHairline)

            // Native Preview Body
            Group {
                if kindNorm == "squad" {
                    scheduledSquadPreview(item, displayBody: displayBody)
                } else if kindNorm == "reel" {
                    scheduledReelPreview(item)
                } else {
                    scheduledPulsePreview(item, displayBody: displayBody)
                }
            }
            .padding(14)

            Divider().background(palette.borderHairline)

            // Bottom Action Bar
            HStack(spacing: 8) {
                Button {
                    onEditScheduled(item)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "pencil")
                        Text("Edit")
                    }
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(palette.btnSolidInk)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(Capsule().fill(palette.btnSolidBg))
                }
                .buttonStyle(.plain)

                Button {
                    rescheduleDate = parseIsoDate(item.scheduledForIso) ?? Date().addingTimeInterval(3600)
                    rescheduleTarget = item
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "calendar")
                        Text("Reschedule")
                    }
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(palette.inkPrimary)
                    .padding(.horizontal, 11)
                    .padding(.vertical, 7)
                    .background(Capsule().fill(palette.bgCard))
                    .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                }
                .buttonStyle(.plain)

                Button {
                    busyIds.insert(item.id)
                    let targetId = item.id
                    Task {
                        let res = await KruzBackendClient.shared.publishScheduledPostNow(postId: targetId)
                        await MainActor.run {
                            busyIds.remove(targetId)
                            switch res {
                            case .success:
                                scheduledPosts.removeAll { $0.id == targetId }
                                onToast?("Published now!")
                                onRefresh?()
                            case .failure(let err):
                                onToast?(KruzErrorFormatter.friendly(error: err))
                            }
                        }
                    }
                } label: {
                    Text(isBusy ? "..." : "Publish")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(palette.emerald)
                        .padding(.horizontal, 11)
                        .padding(.vertical, 7)
                        .background(Capsule().fill(palette.emerald.opacity(0.14)))
                }
                .disabled(isBusy)
                .buttonStyle(.plain)

                Spacer()

                Button {
                    busyIds.insert(item.id)
                    let targetId = item.id
                    Task {
                        let ok = await KruzBackendClient.shared.deleteOwnPost(targetId)
                        await MainActor.run {
                            busyIds.remove(targetId)
                            if ok {
                                scheduledPosts.removeAll { $0.id == targetId }
                                onToast?("Scheduled post deleted")
                            } else {
                                onToast?("Could not delete scheduled post")
                            }
                        }
                    }
                } label: {
                    Image(systemName: "trash")
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundColor(palette.crimson)
                        .frame(width: 32, height: 32)
                        .background(Circle().fill(palette.bgCard))
                }
                .disabled(isBusy)
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 9)
        }
        .background(RoundedRectangle(cornerRadius: 18).fill(palette.bgSubtle))
        .overlay(RoundedRectangle(cornerRadius: 18).stroke(palette.borderHairline, lineWidth: 1))
        .clipShape(RoundedRectangle(cornerRadius: 18))
    }

    private func threadPreviewRail(
        cardId: String,
        items: [DraftThreadItem],
        statusLabel: String,
        pollOptions: [String],
        linkPreview: KruzLinkPreviewData?,
        showActionRow: Bool
    ) -> some View {
        let safeItems = items.isEmpty ? [DraftThreadItem(id: cardId, text: "", mediaItems: [])] : items
        let isExpanded = expandedThreadIds.contains(cardId)
        let visibleCount = (isExpanded || safeItems.count <= 3) ? safeItems.count : 2
        let visible = Array(safeItems.prefix(visibleCount))
        let hiddenCount = max(0, safeItems.count - visible.count)

        return VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(visible.enumerated()), id: \.offset) { idx, part in
                let hasLineBelow = idx < visible.count - 1 || hiddenCount > 0
                let partText = (idx == 0 && linkPreview != nil)
                    ? kruzStripPreviewURL(from: part.text, previewUrl: linkPreview?.url)
                    : part.text
                HStack(alignment: .top, spacing: 10) {
                    VStack(spacing: 4) {
                        KruzAvatar(
                            initials: authorInitials,
                            colorHex: 0x2E323B,
                            avatarUrl: authorAvatarUrl,
                            size: idx == 0 ? 38 : 30,
                            isSquare: authorIsSquare
                        )
                        if hasLineBelow {
                            Capsule()
                                .fill(palette.borderStrong)
                                .frame(width: 2)
                                .frame(minHeight: 16, maxHeight: .infinity)
                        }
                    }
                    .frame(width: 38)

                    VStack(alignment: .leading, spacing: 5) {
                        HStack(spacing: 4) {
                            Text(authorName)
                                .font(.system(size: idx == 0 ? 14.5 : 13.5, weight: .heavy))
                                .foregroundColor(palette.inkPrimary)
                                .lineLimit(1)
                            if authorTier.isVerified {
                                KruzVerifiedBadge(size: idx == 0 ? 12.5 : 11, isOrg: authorTier.isOrg, isGov: authorTier.isGov, palette: palette)
                            }
                            if let org = currentProfile?.affiliatedOrg, !org.isEmpty {
                                KruzAffiliateBadge(orgName: org, avatarUrl: currentProfile?.affiliatedOrgAvatarUrl, size: idx == 0 ? 13 : 11.5, palette: palette)
                            }
                            Text("@\(authorHandle) · \(idx == 0 ? statusLabel : "\(idx + 1)/\(safeItems.count)")")
                                .font(.system(size: 12))
                                .foregroundColor(palette.inkMuted)
                                .lineLimit(1)
                        }

                        if !partText.isEmpty {
                            Text(partText)
                                .font(.system(size: 14.25))
                                .foregroundColor(palette.inkPrimary)
                                .lineLimit(5)
                                .multilineTextAlignment(.leading)
                        }

                        if let first = part.mediaItems.first, let url = URL(string: first.url) {
                            AsyncImage(url: url) { phase in
                                if case .success(let image) = phase {
                                    image
                                        .resizable()
                                        .aspectRatio(contentMode: .fill)
                                        .frame(maxWidth: .infinity)
                                        .frame(height: idx == 0 ? 170 : 128)
                                        .clipped()
                                        .clipShape(RoundedRectangle(cornerRadius: 12))
                                } else {
                                    RoundedRectangle(cornerRadius: 12)
                                        .fill(palette.bgCard)
                                        .frame(height: 110)
                                }
                            }
                            .padding(.top, 2)
                        }

                        if idx == 0 && pollOptions.count >= 2 {
                            VStack(alignment: .leading, spacing: 6) {
                                ForEach(Array(pollOptions.prefix(4).enumerated()), id: \.offset) { _, opt in
                                    Text(opt)
                                        .font(.system(size: 12.5, weight: .semibold))
                                        .foregroundColor(palette.inkPrimary)
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                        .padding(.horizontal, 12)
                                        .frame(height: 34)
                                        .background(RoundedRectangle(cornerRadius: 10).fill(palette.bgCard))
                                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.borderHairline, lineWidth: 1))
                                }
                            }
                        }

                        if idx == 0, let lp = linkPreview {
                            KruzLinkPreviewCard(preview: lp, palette: palette, compact: true)
                        }

                        if idx == 0 && showActionRow && safeItems.count == 1 {
                            HStack {
                                Image(systemName: "bubble.right")
                                Spacer()
                                Image(systemName: "heart")
                                Spacer()
                                Image(systemName: "arrow.2.squarepath")
                                Spacer()
                                Text("KZ").font(.system(size: 11, weight: .heavy))
                                Spacer()
                                Image(systemName: "bookmark")
                                Spacer()
                                Image(systemName: "square.and.arrow.up")
                            }
                            .font(.system(size: 13))
                            .foregroundColor(palette.inkMuted)
                            .opacity(0.42)
                            .padding(.top, 4)
                        }
                    }
                    .padding(.bottom, hasLineBelow ? 12 : 0)
                }
                .fixedSize(horizontal: false, vertical: true)
            }

            if hiddenCount > 0 {
                Button {
                    expandedThreadIds.insert(cardId)
                } label: {
                    HStack(spacing: 10) {
                        Text("•••")
                            .font(.system(size: 11))
                            .foregroundColor(palette.inkMuted)
                            .frame(width: 38)
                        Text("Show \(hiddenCount) more \(hiddenCount == 1 ? "post" : "posts")")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundColor(palette.brand)
                    }
                    .padding(.top, 4)
                }
                .buttonStyle(.plain)
            } else if isExpanded && safeItems.count > 3 {
                Button {
                    expandedThreadIds.remove(cardId)
                } label: {
                    Text("Show less")
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundColor(palette.inkMuted)
                        .padding(.leading, 48)
                        .padding(.top, 6)
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func scheduledPulsePreview(_ item: ScheduledPostItem, displayBody: String) -> some View {
        let fallbackMediaRefs = item.mediaItems.compactMap { m -> DraftMediaRef? in
            guard let u = m.url, !u.isEmpty else { return nil }
            return DraftMediaRef(url: u, type: m.isVideo ? "video" : "image")
        }
        let railItems = item.threadItems.isEmpty
            ? [DraftThreadItem(id: item.id, text: item.body, mediaItems: fallbackMediaRefs)]
            : item.threadItems
        return threadPreviewRail(
            cardId: "s-\(item.id)",
            items: railItems,
            statusLabel: "Scheduled",
            pollOptions: item.pollOptions,
            linkPreview: item.linkPreview,
            showActionRow: true
        )
    }

    private func scheduledSquadPreview(_ item: ScheduledPostItem, displayBody: String) -> some View {
        let slug = (item.communitySlug?.isEmpty == false ? item.communitySlug! : "k/general")
        let comm = communities.first(where: { $0.slug.caseInsensitiveCompare(slug) == .orderedSame })
        let mono = String(slug.replacingOccurrences(of: "k/", with: "", options: .caseInsensitive).prefix(2)).uppercased()
        let isAnon = item.anonymousMask || (item.flair ?? "").caseInsensitiveCompare("Anonymous") == .orderedSame

        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                KruzAvatar(
                    initials: mono.isEmpty ? "K/" : mono,
                    colorHex: comm?.accentHex ?? 0x2C2C32,
                    avatarUrl: comm?.avatarUrl,
                    size: 28,
                    isSquare: false
                )
                VStack(alignment: .leading, spacing: 1) {
                    Text(slug)
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                    HStack(spacing: 3) {
                        Text(isAnon ? "Anonymous" : "u/\(authorHandle)")
                            .font(.system(size: 11.5))
                            .foregroundColor(palette.inkMuted)
                        if !isAnon && authorTier.isVerified {
                            KruzVerifiedBadge(size: 11, isOrg: authorTier.isOrg, isGov: authorTier.isGov, palette: palette)
                        }
                        if !isAnon, let org = currentProfile?.affiliatedOrg, !org.isEmpty {
                            KruzAffiliateBadge(orgName: org, avatarUrl: currentProfile?.affiliatedOrgAvatarUrl, size: 11.5, palette: palette)
                        }
                        Text("· Scheduled")
                            .font(.system(size: 11.5))
                            .foregroundColor(palette.inkMuted)
                    }
                }
                Spacer()
                if let fl = item.flair, !fl.isEmpty {
                    Text(fl)
                        .font(.system(size: 11, weight: .bold))
                        .foregroundColor(palette.inkSecondary)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 3)
                        .background(Capsule().fill(palette.bgCard))
                        .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                }
            }

            if let t = item.title, !t.isEmpty {
                Text(t)
                    .font(.system(size: 15.5, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                    .lineLimit(2)
            }

            if !displayBody.isEmpty {
                Text(displayBody)
                    .font(.system(size: 14))
                    .foregroundColor(palette.inkSecondary)
                    .lineLimit(4)
            }

            if let first = item.mediaItems.first, let urlStr = first.url, let url = URL(string: urlStr) {
                AsyncImage(url: url) { phase in
                    if case .success(let image) = phase {
                        image
                            .resizable()
                            .aspectRatio(contentMode: .fill)
                            .frame(maxWidth: .infinity)
                            .frame(height: 165)
                            .clipped()
                            .clipShape(RoundedRectangle(cornerRadius: 12))
                    } else {
                        RoundedRectangle(cornerRadius: 12)
                            .fill(palette.bgCard)
                            .frame(height: 110)
                    }
                }
            }

            if let lp = item.linkPreview {
                KruzLinkPreviewCard(palette: palette, preview: lp, compact: true)
            }

            HStack(spacing: 12) {
                HStack(spacing: 5) {
                    Image(systemName: "arrow.up")
                    Text("0")
                    Image(systemName: "arrow.down")
                }
                .font(.system(size: 11.5, weight: .bold))
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(Capsule().fill(palette.bgCard))

                HStack(spacing: 4) {
                    Image(systemName: "bubble.left")
                    Text("0")
                }
                .font(.system(size: 11.5))
                Spacer()
                Image(systemName: "arrowshape.turn.up.right")
                    .font(.system(size: 12))
            }
            .foregroundColor(palette.inkMuted.opacity(0.48))
        }
    }

    private func scheduledReelPreview(_ item: ScheduledPostItem) -> some View {
        let first = item.mediaItems.first
        return HStack(alignment: .top, spacing: 14) {
            ZStack {
                RoundedRectangle(cornerRadius: 14).fill(Color(hex: 0x0C0D12))
                if let urlStr = first?.url, let url = URL(string: urlStr) {
                    AsyncImage(url: url) { phase in
                        if case .success(let image) = phase {
                            image.resizable().aspectRatio(contentMode: .fill)
                        } else {
                            Color(hex: 0x151822)
                        }
                    }
                }
                LinearGradient(
                    colors: [.black.opacity(0.25), .clear, .black.opacity(0.84)],
                    startPoint: .top,
                    endPoint: .bottom
                )
                VStack {
                    HStack {
                        Spacer()
                        Image(systemName: "play.fill")
                            .font(.system(size: 10))
                            .foregroundColor(.white)
                            .frame(width: 24, height: 24)
                            .background(Circle().fill(Color.black.opacity(0.52)))
                    }
                    Spacer()
                    HStack(alignment: .bottom) {
                        VStack(alignment: .leading, spacing: 3) {
                            HStack(spacing: 4) {
                                KruzAvatar(
                                    initials: authorInitials,
                                    colorHex: 0x2E323B,
                                    avatarUrl: authorAvatarUrl,
                                    size: 18,
                                    isSquare: authorIsSquare
                                )
                                Text("@\(authorHandle)")
                                    .font(.system(size: 10.5, weight: .bold))
                                    .foregroundColor(.white)
                                    .lineLimit(1)
                                if authorTier.isVerified {
                                    KruzVerifiedBadge(size: 9.5, isOrg: authorTier.isOrg, isGov: authorTier.isGov, palette: palette)
                                }
                                if let org = currentProfile?.affiliatedOrg, !org.isEmpty {
                                    KruzAffiliateBadge(orgName: org, avatarUrl: currentProfile?.affiliatedOrgAvatarUrl, size: 10, palette: palette)
                                }
                            }
                            if !item.body.isEmpty {
                                Text(item.body)
                                    .font(.system(size: 10.5))
                                    .foregroundColor(.white.opacity(0.92))
                                    .lineLimit(2)
                            }
                            HStack(spacing: 3) {
                                Image(systemName: "music.note")
                                    .font(.system(size: 9))
                                Text((item.soundTitle?.isEmpty == false) ? item.soundTitle! : "Original audio")
                                    .font(.system(size: 9.5))
                                    .lineLimit(1)
                            }
                            .foregroundColor(.white.opacity(0.78))
                        }
                        Spacer(minLength: 4)
                    }
                }
                .padding(8)
            }
            .frame(width: 128, height: 226)
            .clipShape(RoundedRectangle(cornerRadius: 14))
            .overlay(RoundedRectangle(cornerRadius: 14).stroke(Color.white.opacity(0.08), lineWidth: 1))

            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 4) {
                    Text(authorName)
                        .font(.system(size: 14.5, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .lineLimit(1)
                    if authorTier.isVerified {
                        KruzVerifiedBadge(size: 12, isOrg: authorTier.isOrg, isGov: authorTier.isGov, palette: palette)
                    }
                    if let org = currentProfile?.affiliatedOrg, !org.isEmpty {
                        KruzAffiliateBadge(orgName: org, avatarUrl: currentProfile?.affiliatedOrgAvatarUrl, size: 12.5, palette: palette)
                    }
                }
                Text("Reel preview")
                    .font(.system(size: 12))
                    .foregroundColor(palette.inkMuted)
                Text(item.body.isEmpty ? "No caption added yet" : item.body)
                    .font(.system(size: 13.5))
                    .foregroundColor(item.body.isEmpty ? palette.inkMuted : palette.inkPrimary)
                    .lineLimit(4)
                HStack(spacing: 5) {
                    Image(systemName: "music.note")
                        .font(.system(size: 11.5))
                        .foregroundColor(palette.brand)
                    Text((item.soundTitle?.isEmpty == false) ? item.soundTitle! : "Original audio")
                        .font(.system(size: 12))
                        .foregroundColor(palette.inkSecondary)
                        .lineLimit(1)
                }
            }
            .padding(.top, 2)
        }
    }

    private func modeBadge(_ kind: String) -> some View {
        let label: String = {
            switch kind.lowercased() {
            case "squad": return "Squad"
            case "reel": return "Reel"
            default: return "Post"
            }
        }()
        return Text(label)
            .font(.system(size: 11, weight: .bold))
            .foregroundColor(palette.brand)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(Capsule().fill(palette.brand.opacity(0.14)))
    }

    private func updateDraftReminder(_ draft: PostDraftItem, newDate: Date?) {
        var updated = draft
        updated.reminderAtIso = newDate.map { ISO8601DateFormatter().string(from: $0) }
        busyIds.insert(draft.id)
        Task {
            let saved = await KruzBackendClient.shared.upsertDraft(updated)
            await MainActor.run {
                busyIds.remove(draft.id)
                let finalDraft = saved ?? updated
                if let idx = drafts.firstIndex(where: { $0.id == draft.id }) {
                    drafts[idx] = finalDraft
                }
                if let fire = newDate {
                    KruzPushManager.shared.scheduleDraftReminder(
                        draftId: finalDraft.id,
                        body: finalDraft.previewText,
                        fireDate: fire,
                        enabled: draftRemindersEnabled
                    )
                    onToast?("Reminder set")
                } else {
                    KruzPushManager.shared.cancelDraftReminder(draftId: finalDraft.id)
                    onToast?("Reminder cleared")
                }
            }
        }
    }

    private func reloadLists() async {
        async let d = KruzBackendClient.shared.fetchMyDrafts()
        async let s = KruzBackendClient.shared.fetchMyScheduledPosts()
        let (nextDrafts, nextScheduled) = await (d, s)
        await MainActor.run {
            drafts = nextDrafts
            scheduledPosts = nextScheduled
        }
    }

    private func parseIsoDate(_ iso: String) -> Date? {
        let f1 = ISO8601DateFormatter()
        f1.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let f2 = ISO8601DateFormatter()
        f2.formatOptions = [.withInternetDateTime]
        return f1.date(from: iso) ?? f2.date(from: iso)
    }

    private func formatIsoDisplay(_ iso: String) -> String {
        guard let d = parseIsoDate(iso) else { return iso }
        return d.formatted(date: .abbreviated, time: .shortened)
    }

    private func relativeCountdown(_ iso: String) -> String {
        guard let d = parseIsoDate(iso) else { return "" }
        let mins = Int((d.timeIntervalSinceNow / 60.0).rounded())
        if mins <= 0 { return "due soon" }
        if mins < 60 { return "in \(mins)m" }
        let hrs = Int((Double(mins) / 60.0).rounded())
        if hrs < 24 { return "in \(hrs)h" }
        let days = Int((Double(hrs) / 24.0).rounded())
        return "in \(days)d"
    }
}
