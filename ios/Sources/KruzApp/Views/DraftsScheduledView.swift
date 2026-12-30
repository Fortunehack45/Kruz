import SwiftUI

/// Two-tab Drafts | Scheduled manager backed by Supabase `post_drafts` + `posts(status='scheduled')`
/// and local `UNCalendarNotificationTrigger` reminders via `KruzPushManager`.
struct DraftsScheduledView: View {
    let palette: KruzPalette
    @Binding var drafts: [PostDraftItem]
    @Binding var scheduledPosts: [ScheduledPostItem]
    var draftRemindersEnabled: Bool = true
    var initialTab: Int = 0 // 0 = Drafts, 1 = Scheduled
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

    init(
        palette: KruzPalette,
        drafts: Binding<[PostDraftItem]>,
        scheduledPosts: Binding<[ScheduledPostItem]>,
        draftRemindersEnabled: Bool = true,
        initialTab: Int = 0,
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
        self.onEditDraft = onEditDraft
        self.onEditScheduled = onEditScheduled
        self.onRefresh = onRefresh
        self.onToast = onToast
        _activeTab = State(initialValue: initialTab)
    }

    var body: some View {
        VStack(spacing: 0) {
            Picker("Manager tab", selection: $activeTab) {
                Text("Drafts (\(drafts.count))").tag(0)
                Text("Scheduled (\(scheduledPosts.count))").tag(1)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)

            ScrollView {
                LazyVStack(spacing: 12) {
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
            .presentationDetents([.medium])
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
            .presentationDetents([.medium])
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

            Text(draft.previewText)
                .font(.system(size: 14.5, weight: .medium))
                .foregroundColor(palette.inkPrimary)
                .lineLimit(3)
                .multilineTextAlignment(.leading)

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
        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                modeBadge(item.kind)
                if let slug = item.communitySlug, !slug.isEmpty {
                    Text(slug)
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundColor(palette.inkMuted)
                }
                Spacer()
                HStack(spacing: 4) {
                    Image(systemName: "calendar")
                    Text(formatIsoDisplay(item.scheduledForIso))
                }
                .font(.system(size: 11.5, weight: .semibold))
                .foregroundColor(palette.emerald)
            }

            Text(item.previewText)
                .font(.system(size: 14.5, weight: .medium))
                .foregroundColor(palette.inkPrimary)
                .lineLimit(3)
                .multilineTextAlignment(.leading)

            HStack(spacing: 8) {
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
                    Text(isBusy ? "Publishing..." : "Publish now")
                        .font(.system(size: 12.5, weight: .bold))
                        .foregroundColor(.white)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(Capsule().fill(palette.brand))
                }
                .disabled(isBusy)
                .buttonStyle(.plain)

                Button {
                    onEditScheduled(item)
                } label: {
                    Text("Edit")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(palette.inkPrimary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(Capsule().fill(palette.bgCard))
                }
                .buttonStyle(.plain)

                Button {
                    rescheduleDate = parseIsoDate(item.scheduledForIso) ?? Date().addingTimeInterval(3600)
                    rescheduleTarget = item
                } label: {
                    Text("Reschedule")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(palette.inkPrimary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(Capsule().fill(palette.bgCard))
                }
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

    private func modeBadge(_ kind: String) -> some View {
        let label: String = {
            switch kind.lowercased() {
            case "squad": return "Squad"
            case "reel": return "Reel"
            default: return "Pulse"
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
}
