import SwiftUI
import PhotosUI

struct CommunityMemberEntry: Identifiable {
    let id: String
    let handle: String
    let displayName: String
    let avatarUrl: String?
    var isSquareAvatar: Bool = false
    var role: String // "admin" | "moderator" | "member"
}

/// Community Detail Page with Join/Leave, Member Roles, Rules, Filtered Threads, and Edit option.
struct CommunityDetailView: View {
    let palette: KruzPalette
    @Binding var community: CommunityItem
    @Binding var threads: [SquadThreadItem]
    var initialFlairFilter: String? = nil
    let onOpenThread: (String) -> Void
    let onEditCommunity: () -> Void
    let onBack: () -> Void
    let onToast: (String) -> Void

    @State private var tab = "Posts"
    @State private var members: [CommunityMemberEntry] = []
    @State private var loadingMembers = false
    @State private var commFlairs: [CommunityFlairItem] = []
    @State private var commRequireFlair = false
    @State private var commIsMod = false
    @State private var selectedFlairFilter: String? = nil
    @State private var showManageFlairs = false
    @State private var showShareSheet = false

    private var allCommunityThreads: [SquadThreadItem] {
        threads.filter { $0.community.caseInsensitiveCompare(community.slug) == .orderedSame }
    }

    private var communityThreads: [SquadThreadItem] {
        guard let filter = selectedFlairFilter?.trimmingCharacters(in: .whitespacesAndNewlines), !filter.isEmpty else {
            return allCommunityThreads
        }
        return allCommunityThreads.filter { $0.flair.caseInsensitiveCompare(filter) == .orderedSame }
    }

    var body: some View {
        KruzCenteredFeedContainer(maxWidth: 700) {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Button(action: onBack) {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(palette.bgCard))
                }
                Text(community.slug)
                    .font(.system(size: 16.5, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                Spacer()
                Button { showShareSheet = true } label: {
                    Image(systemName: "square.and.arrow.up")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(palette.bgCard))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Share community")
                if community.isAdmin || commIsMod {
                    Button { showManageFlairs = true } label: {
                        Label("Tags", systemImage: "tag.fill")
                            .font(.system(size: 12.5, weight: .bold))
                            .foregroundColor(palette.brand)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(Capsule().fill(palette.brand.opacity(0.12)))
                    }
                    .buttonStyle(.plain)
                    Button("Edit", action: onEditCommunity)
                        .font(.system(size: 13, weight: .bold))
                        .foregroundColor(palette.brand)
                }
            }
            .padding(.horizontal, 14)
            .frame(height: 54)

            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    // Banner + Header
                    ZStack(alignment: .bottomLeading) {
                        if let bUrl = community.bannerUrl, !bUrl.isEmpty {
                            KruzBannerImage(urlString: bUrl).frame(height: 110).clipped()
                        } else {
                            Color(hex: community.accentHex).opacity(0.35).frame(height: 110)
                        }
                        KruzAvatar(
                            initials: String(community.slug.dropFirst(2).prefix(2)).uppercased(),
                            colorHex: community.accentHex,
                            avatarUrl: community.avatarUrl,
                            size: 56,
                            isSquare: true
                        )
                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.bgCanvas, lineWidth: 3))
                        .offset(x: 16, y: 24)
                    }
                    .padding(.bottom, 22)

                    HStack(alignment: .top) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(community.name)
                                .font(.system(size: 20, weight: .heavy))
                                .foregroundColor(palette.inkPrimary)
                            Text("\(community.membersCount) members · \(community.campus)")
                                .font(.system(size: 12.5))
                                .foregroundColor(palette.inkMuted)
                        }
                        Spacer()
                        HStack(spacing: 8) {
                            Button { showShareSheet = true } label: {
                                HStack(spacing: 4) {
                                    Image(systemName: "square.and.arrow.up")
                                        .font(.system(size: 12.5, weight: .bold))
                                    Text("Share")
                                        .font(.system(size: 12.5, weight: .bold))
                                }
                                .foregroundColor(palette.inkPrimary)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(Capsule().fill(palette.bgCard))
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("Share community link")

                            Button {
                                let joining = !community.joined
                                community.joined = joining
                                community.membersCount = max(0, community.membersCount + (joining ? 1 : -1))
                                Task {
                                    _ = joining
                                        ? await KruzBackendClient.shared.joinCommunity(slug: community.slug)
                                        : await KruzBackendClient.shared.leaveCommunity(slug: community.slug)
                                }
                                onToast(joining ? "Joined \(community.slug)" : "Left \(community.slug)")
                            } label: {
                                Text(community.joined ? "Joined" : "Join")
                                    .font(.system(size: 13, weight: .bold))
                                    .foregroundColor(community.joined ? palette.inkPrimary : palette.btnSolidInk)
                                    .padding(.horizontal, 16)
                                    .padding(.vertical, 8)
                                    .background(Capsule().fill(community.joined ? palette.bgCard : palette.btnSolidBg))
                            }
                        }
                    }
                    .padding(.horizontal, 16)

                    if !community.description.isEmpty {
                        Text(community.description)
                            .font(.system(size: 14))
                            .foregroundColor(palette.inkSecondary)
                            .padding(.horizontal, 16)
                    }

                    // Sub-tabs: Posts | Members | Rules
                    HStack(spacing: 8) {
                        ForEach(["Posts", "Members", "Rules"], id: \.self) { t in
                            Button {
                                tab = t
                                if t == "Members" && members.isEmpty { loadMembers() }
                            } label: {
                                Text(t)
                                    .font(.system(size: 13, weight: tab == t ? .bold : .semibold))
                                    .foregroundColor(tab == t ? palette.btnSolidInk : palette.inkSecondary)
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 7)
                                    .background(Capsule().fill(tab == t ? palette.btnSolidBg : palette.bgCard))
                            }
                            .buttonStyle(.plain)
                        }
                        Spacer()
                    }
                    .padding(.horizontal, 16)

                    if tab == "Posts" {
                        if !commFlairs.isEmpty {
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 8) {
                                    Button { selectedFlairFilter = nil } label: {
                                        Text("All")
                                            .font(.system(size: 12, weight: .bold))
                                            .foregroundColor(selectedFlairFilter == nil ? palette.btnSolidInk : palette.inkSecondary)
                                            .padding(.horizontal, 12)
                                            .padding(.vertical, 5)
                                            .background(Capsule().fill(selectedFlairFilter == nil ? palette.btnSolidBg : palette.bgCard))
                                    }
                                    .buttonStyle(.plain)

                                    ForEach(commFlairs) { fl in
                                        let active = selectedFlairFilter?.caseInsensitiveCompare(fl.name) == .orderedSame
                                        KruzFlairPill(
                                            palette: palette,
                                            name: fl.name,
                                            bgColorHex: fl.bgColor,
                                            textColorHex: fl.textColor,
                                            emoji: fl.emoji,
                                            modOnly: fl.modOnly,
                                            outlined: !active,
                                            onTap: {
                                                selectedFlairFilter = active ? nil : fl.name
                                            }
                                        )
                                    }
                                }
                                .padding(.horizontal, 16)
                            }
                        }

                        if communityThreads.isEmpty {
                            Text(selectedFlairFilter != nil ? "No threads tagged \"\(selectedFlairFilter ?? "")\" yet." : "No threads in \(community.slug) yet.")
                                .font(.system(size: 13.5))
                                .foregroundColor(palette.inkMuted)
                                .padding(24)
                        } else {
                            ForEach(communityThreads) { t in
                                Button { onOpenThread(t.id) } label: {
                                    VStack(alignment: .leading, spacing: 6) {
                                        Text("u/\(t.author) · \(t.timeAgo)")
                                            .font(.system(size: 12))
                                            .foregroundColor(palette.inkMuted)
                                        Text(t.title)
                                            .font(.system(size: 15.5, weight: .bold))
                                            .foregroundColor(palette.inkPrimary)
                                        if !t.flair.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && t.flair.lowercased() != "null" {
                                            KruzFlairPill(
                                                palette: palette,
                                                name: t.flair,
                                                bgColorHex: t.anonymousMask ? "#FF4F04" : t.flairColor,
                                                textColorHex: t.anonymousMask ? "#FFFFFF" : t.flairTextColor
                                            )
                                        }
                                        Text(t.body)
                                            .font(.system(size: 13.5))
                                            .foregroundColor(palette.inkSecondary)
                                            .lineLimit(2)
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(14)
                                    .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                                    .padding(.horizontal, 14)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    } else if tab == "Members" {
                        if loadingMembers {
                            ProgressView().padding(24)
                        } else {
                            ForEach(members) { m in
                                HStack(spacing: 10) {
                                    KruzAvatar(initials: String(m.displayName.prefix(2)), colorHex: 0x2E323B, avatarUrl: m.avatarUrl, size: 36, isSquare: m.isSquareAvatar)
                                    VStack(alignment: .leading, spacing: 1) {
                                        Text(m.displayName).font(.system(size: 14, weight: .bold)).foregroundColor(palette.inkPrimary)
                                        Text("@\(m.handle) · \(m.role.capitalized)").font(.system(size: 12)).foregroundColor(palette.inkMuted)
                                    }
                                    Spacer()
                                    if community.isAdmin && m.role != "admin" {
                                        Menu("Role") {
                                            Button("Make Moderator") { setRole(m.id, "moderator") }
                                            Button("Make Member") { setRole(m.id, "member") }
                                        }
                                        .font(.system(size: 12, weight: .bold))
                                    }
                                }
                                .padding(.horizontal, 16)
                                .padding(.vertical, 6)
                            }
                        }
                    } else {
                        VStack(alignment: .leading, spacing: 8) {
                            if community.rules.isEmpty {
                                Text("Be respectful, stay relevant to \(community.campus), and follow Kruz community guidelines.")
                                    .font(.system(size: 13.5))
                                    .foregroundColor(palette.inkSecondary)
                            } else {
                                ForEach(Array(community.rules.enumerated()), id: \.offset) { idx, rule in
                                    Text("\(idx + 1). \(rule)")
                                        .font(.system(size: 13.5))
                                        .foregroundColor(palette.inkPrimary)
                                }
                            }
                        }
                        .padding(16)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                        .padding(.horizontal, 16)
                    }
                }
                .padding(.bottom, 80)
            }
        }
        }
        .background(palette.bgCanvas)
        .onAppear {
            if selectedFlairFilter == nil { selectedFlairFilter = initialFlairFilter }
        }
        .task(id: community.slug) {
            let res = await KruzBackendClient.shared.listCommunityFlairs(communitySlug: community.slug)
            await MainActor.run {
                if res.ok {
                    commFlairs = res.flairs
                    commRequireFlair = res.requirePostFlair
                    commIsMod = res.isAdmin
                    community.requirePostFlair = res.requirePostFlair
                }
            }
        }
        .sheet(isPresented: $showManageFlairs) {
            KruzManageFlairsSheet(
                palette: palette,
                communitySlug: community.slug,
                initialFlairs: commFlairs,
                initialRequirePostFlair: commRequireFlair,
                onUpdated: { nextFlairs, nextReq in
                    commFlairs = nextFlairs
                    commRequireFlair = nextReq
                    community.requirePostFlair = nextReq
                },
                onToast: onToast
            )
        }
        .sheet(isPresented: $showShareSheet) {
            let shareUrl = KruzBackendClient.shared.communityShareURL(community.slug)
            let desc = community.description.isEmpty ? "Join \(community.slug) on Kruz" : community.description
            KruzShareSheet(
                palette: palette,
                title: "Share \(community.name)",
                previewText: "\(community.name) (\(community.slug)) — \(desc)",
                shareURL: shareUrl,
                onToast: onToast,
                onDismiss: { showShareSheet = false }
            )
        }
    }

    private func loadMembers() {
        loadingMembers = true
        Task {
            let rows = await KruzBackendClient.shared.listCommunityMembers(slug: community.slug)
            let parsed = rows.compactMap { r -> CommunityMemberEntry? in
                guard let uid = r["user_id"] as? String else { return nil }
                let tier = SubscriptionTier.parse(r["account_tier"] as? String)
                let shape = ((r["avatar_shape"] as? String) ?? (tier.isOrg ? "square" : "circle")).lowercased()
                return CommunityMemberEntry(
                    id: uid,
                    handle: (r["handle"] as? String) ?? "user",
                    displayName: (r["display_name"] as? String) ?? "Member",
                    avatarUrl: r["avatar_url"] as? String,
                    isSquareAvatar: tier.isOrg && shape == "square",
                    role: ((r["role"] as? String) ?? "member").lowercased()
                )
            }
            await MainActor.run {
                members = parsed
                loadingMembers = false
            }
        }
    }

    private func setRole(_ userId: String, _ role: String) {
        if let idx = members.firstIndex(where: { $0.id == userId }) {
            members[idx].role = role
        }
        Task {
            _ = await KruzBackendClient.shared.setCommunityMemberRole(slug: community.slug, targetUserId: userId, role: role)
        }
        onToast("Updated member role to \(role)")
    }
}

/// Reusable Entity Editor for creating or editing a Community (Squad) or Public/Private Group Chat.
struct EntityEditorView: View {
    enum Mode {
        case createCommunity
        case editCommunity(CommunityItem)
        case createGroup
        case editGroup(ChatThreadItem)
    }

    let palette: KruzPalette
    let campus: String
    let mode: Mode
    let onSaved: () -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var slug = ""
    @State private var name = ""
    @State private var description = ""
    @State private var rulesText = ""
    @State private var isPrivate = false
    @State private var isPublic = true
    @State private var saving = false

    private var titleText: String {
        switch mode {
        case .createCommunity: return "Create Community"
        case .editCommunity: return "Edit Community"
        case .createGroup: return "Create Group Chat"
        case .editGroup: return "Edit Group Chat"
        }
    }

    var body: some View {
        NavigationStack {
            Form {
                if case .createCommunity = mode {
                    Section("Slug (k/name)") {
                        TextField("e.g. unilag_tech", text: $slug)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    }
                }
                Section("Details") {
                    TextField("Name", text: $name)
                    TextField("Description", text: $description, axis: .vertical).lineLimit(3...6)
                    TextField("Rules (one per line)", text: $rulesText, axis: .vertical).lineLimit(3...6)
                }
                Section("Visibility") {
                    switch mode {
                    case .createCommunity, .editCommunity:
                        Toggle("Private Community", isOn: $isPrivate).tint(palette.brand)
                    case .createGroup, .editGroup:
                        Toggle("Public Discoverable Group", isOn: $isPublic).tint(palette.brand)
                    }
                }
            }
            .navigationTitle(titleText)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(saving ? "Saving..." : "Save") { saveEntity() }
                        .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty || saving)
                }
            }
            .onAppear {
                switch mode {
                case .editCommunity(let c):
                    slug = c.slug
                    name = c.name
                    description = c.description
                    rulesText = c.rules.joined(separator: "\n")
                    isPrivate = c.isPrivate
                case .editGroup(let g):
                    name = g.name
                    description = g.description
                    rulesText = g.rules.joined(separator: "\n")
                    isPublic = g.isPublic
                default: break
                }
            }
        }
    }

    private func saveEntity() {
        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanName.isEmpty, !saving else { return }
        let rules = rulesText.split(separator: "\n").map { String($0).trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        saving = true
        Task {
            let res: Result<[String: Any], Error>
            switch mode {
            case .createCommunity:
                let cleanSlug = slug.trimmingCharacters(in: .whitespacesAndNewlines).lowercased().replacingOccurrences(of: "k/", with: "")
                res = await KruzBackendClient.shared.createCommunity(
                    slug: "k/\(cleanSlug.isEmpty ? cleanName.lowercased().replacingOccurrences(of: " ", with: "_") : cleanSlug)",
                    name: cleanName,
                    description: description,
                    campus: campus,
                    accentColor: "#FF4F04",
                    iconUrl: nil,
                    bannerUrl: nil,
                    rules: rules,
                    isPrivate: isPrivate
                )
            case .editCommunity(let c):
                res = await KruzBackendClient.shared.updateCommunity(
                    slug: c.slug,
                    name: cleanName,
                    description: description,
                    iconUrl: c.avatarUrl,
                    bannerUrl: c.bannerUrl,
                    rules: rules,
                    isPrivate: isPrivate
                )
            case .createGroup:
                res = await KruzBackendClient.shared.createGroupChat(
                    title: cleanName,
                    description: description,
                    rules: rules,
                    avatarUrl: nil,
                    bannerUrl: nil,
                    accentColor: "#FF4F04",
                    isPublic: isPublic
                )
            case .editGroup(let g):
                res = await KruzBackendClient.shared.updateGroupChat(
                    conversationId: g.id,
                    title: cleanName,
                    description: description,
                    rules: rules,
                    avatarUrl: g.avatarUrl,
                    bannerUrl: g.bannerUrl,
                    isPublic: isPublic
                )
            }
            await MainActor.run {
                saving = false
                switch res {
                case .success:
                    onToast("Saved!")
                    onSaved()
                    dismiss()
                case .failure(let err):
                    onToast(KruzErrorFormatter.friendly(error: err))
                }
            }
        }
    }
}

struct CrosspostPickerSheet: View {
    let palette: KruzPalette
    let source: SquadThreadItem
    let communities: [String]
    let onSelectCommunity: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                ForEach(communities.filter { $0 != source.community }, id: \.self) { slug in
                    Button {
                        onSelectCommunity(slug)
                        dismiss()
                    } label: {
                        HStack {
                            Text(slug).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                            Spacer()
                            Image(systemName: "arrowshape.turn.up.right").foregroundColor(palette.brand)
                        }
                    }
                }
            }
            .navigationTitle("Crosspost to Squad")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Cancel") { dismiss() } } }
        }
        .presentationDetents([.medium])
    }
}
