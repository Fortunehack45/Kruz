import SwiftUI

enum KruzFlairPalette {
    static let swatches: [String] = [
        "#FF4F04",
        "#E11D48",
        "#2563EB",
        "#16A34A",
        "#7C3AED",
        "#D97706",
        "#0D9488",
        "#475569",
        "#FACC15",
        "#18181B",
    ]

    static func color(from hex: String?, fallback: Color) -> Color {
        guard let raw = hex?.trimmingCharacters(in: .whitespacesAndNewlines),
              raw.hasPrefix("#"), raw.count == 7,
              let val = UInt32(raw.dropFirst(), radix: 16) else {
            return fallback
        }
        return Color(hex: val)
    }
}

/// Reddit-style colored pill badge for Squad post tags/flairs.
struct KruzFlairPill: View {
    let palette: KruzPalette
    let name: String
    var bgColorHex: String? = nil
    var textColorHex: String? = nil
    var emoji: String? = nil
    var modOnly: Bool = false
    var outlined: Bool = false
    var onTap: (() -> Void)? = nil

    var body: some View {
        let hasValidHex = (bgColorHex?.trimmingCharacters(in: .whitespacesAndNewlines).count ?? 0) == 7
        let bg = outlined
            ? palette.bgSubtle
            : (hasValidHex ? KruzFlairPalette.color(from: bgColorHex, fallback: palette.bgCard) : palette.bgCard)
        let fg = outlined
            ? palette.inkSecondary
            : (hasValidHex ? KruzFlairPalette.color(from: textColorHex, fallback: .white) : palette.inkSecondary)
        let strokeColor = outlined
            ? (hasValidHex ? KruzFlairPalette.color(from: bgColorHex, fallback: palette.borderHairline).opacity(0.6) : palette.borderHairline)
            : Color.clear

        let label = HStack(spacing: 4) {
            if let emoji, !emoji.isEmpty {
                Text(emoji).font(.system(size: 11))
            }
            Text(name)
                .font(.system(size: 11.5, weight: .bold))
                .lineLimit(1)
            if modOnly {
                Image(systemName: "lock.fill")
                    .font(.system(size: 9.5, weight: .bold))
                    .opacity(0.85)
            }
        }
        .foregroundColor(fg)
        .padding(.horizontal, 10)
        .padding(.vertical, 3.5)
        .background(Capsule().fill(bg))
        .overlay(Capsule().stroke(strokeColor, lineWidth: outlined ? 1 : 0))

        if let onTap {
            Button(action: onTap) { label }
                .buttonStyle(.plain)
        } else {
            label
        }
    }
}

/// Picker sheet for choosing a community tag when composing a Squad thread.
struct KruzFlairPickerSheet: View {
    let palette: KruzPalette
    let communitySlug: String
    let flairs: [CommunityFlairItem]
    let selectedFlairId: String?
    let requirePostFlair: Bool
    let isAdmin: Bool
    let onSelect: (CommunityFlairItem?) -> Void
    let onOpenManage: () -> Void
    @Environment(\.dismiss) private var dismiss

    private var selectableFlairs: [CommunityFlairItem] {
        flairs.filter { !$0.modOnly || isAdmin }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    if requirePostFlair {
                        Text("A post tag is required in \(communitySlug).")
                            .font(.system(size: 12.5, weight: .semibold))
                            .foregroundColor(palette.brand)
                            .padding(.horizontal, 4)
                    }

                    if !requirePostFlair {
                        Button {
                            onSelect(nil)
                            dismiss()
                        } label: {
                            HStack {
                                Text("No tag")
                                    .font(.system(size: 14, weight: .semibold))
                                    .foregroundColor(palette.inkPrimary)
                                Spacer()
                                if selectedFlairId == nil {
                                    Image(systemName: "checkmark")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundColor(palette.brand)
                                }
                            }
                            .padding(14)
                            .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                        }
                        .buttonStyle(.plain)
                    }

                    if selectableFlairs.isEmpty {
                        Text("No tags configured for \(communitySlug) yet.")
                            .font(.system(size: 13.5))
                            .foregroundColor(palette.inkMuted)
                            .padding(.vertical, 24)
                            .frame(maxWidth: .infinity)
                    } else {
                        ForEach(selectableFlairs) { item in
                            Button {
                                onSelect(item)
                                dismiss()
                            } label: {
                                HStack {
                                    KruzFlairPill(
                                        palette: palette,
                                        name: item.name,
                                        bgColorHex: item.bgColor,
                                        textColorHex: item.textColor,
                                        emoji: item.emoji,
                                        modOnly: item.modOnly
                                    )
                                    Spacer()
                                    if selectedFlairId == item.id {
                                        Image(systemName: "checkmark")
                                            .font(.system(size: 13, weight: .bold))
                                            .foregroundColor(palette.brand)
                                    }
                                }
                                .padding(14)
                                .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    if isAdmin {
                        Button {
                            dismiss()
                            onOpenManage()
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: "tag.fill")
                                Text("Manage community tags")
                            }
                            .font(.system(size: 13.5, weight: .bold))
                            .foregroundColor(palette.brand)
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                            .background(RoundedRectangle(cornerRadius: 14).fill(palette.brand.opacity(0.12)))
                        }
                        .buttonStyle(.plain)
                        .padding(.top, 6)
                    }
                }
                .padding(16)
            }
            .background(palette.bgCanvas)
            .navigationTitle("Add flair & tag")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Close") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

/// Reddit-style community admin UI for creating, editing, deleting, and requiring post tags.
struct KruzManageFlairsSheet: View {
    let palette: KruzPalette
    let communitySlug: String
    let initialFlairs: [CommunityFlairItem]
    let initialRequirePostFlair: Bool
    let onUpdated: ([CommunityFlairItem], Bool) -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var flairs: [CommunityFlairItem] = []
    @State private var requireFlair = false
    @State private var editingId: String? = nil
    @State private var nameInput = ""
    @State private var bgHex = KruzFlairPalette.swatches[0]
    @State private var darkText = false
    @State private var modOnly = false
    @State private var saving = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Toggle(isOn: Binding(
                        get: { requireFlair },
                        set: { next in toggleRequire(next) }
                    )) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Require post tag")
                                .font(.system(size: 14.5, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                            Text("Members must pick a tag before posting in \(communitySlug).")
                                .font(.system(size: 12))
                                .foregroundColor(palette.inkMuted)
                        }
                    }
                    .tint(palette.brand)
                    .padding(14)
                    .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))

                    VStack(alignment: .leading, spacing: 10) {
                        HStack {
                            Text(editingId == nil ? "New tag" : "Edit tag")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                            Spacer()
                            let preview = nameInput.trimmingCharacters(in: .whitespacesAndNewlines)
                            KruzFlairPill(
                                palette: palette,
                                name: preview.isEmpty ? "Tag preview" : preview,
                                bgColorHex: bgHex,
                                textColorHex: darkText ? "#111827" : "#FFFFFF",
                                modOnly: modOnly
                            )
                        }

                        TextField("Tag name (e.g. Showcase, Help)", text: $nameInput)
                            .font(.system(size: 14))
                            .padding(.horizontal, 12)
                            .frame(height: 40)
                            .background(RoundedRectangle(cornerRadius: 10).fill(palette.bgCanvas))
                            .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.borderHairline, lineWidth: 1))

                        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 10), spacing: 8) {
                            ForEach(KruzFlairPalette.swatches, id: \.self) { hex in
                                let active = bgHex.caseInsensitiveCompare(hex) == .orderedSame
                                Button {
                                    bgHex = hex
                                    darkText = hex.uppercased() == "#FACC15"
                                } label: {
                                    Circle()
                                        .fill(KruzFlairPalette.color(from: hex, fallback: palette.brand))
                                        .frame(width: 24, height: 24)
                                        .overlay(Circle().stroke(active ? palette.inkPrimary : palette.borderStrong, lineWidth: active ? 2.5 : 1))
                                }
                                .buttonStyle(.plain)
                            }
                        }

                        HStack(spacing: 8) {
                            Button(darkText ? "Dark text" : "Light text") { darkText.toggle() }
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(palette.inkSecondary)
                                .padding(.horizontal, 11)
                                .padding(.vertical, 6)
                                .background(Capsule().fill(palette.bgCard))
                                .buttonStyle(.plain)

                            Button(modOnly ? "Mods only: ON" : "Mods only: OFF") { modOnly.toggle() }
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(modOnly ? palette.brand : palette.inkSecondary)
                                .padding(.horizontal, 11)
                                .padding(.vertical, 6)
                                .background(Capsule().fill(modOnly ? palette.brand.opacity(0.14) : palette.bgCard))
                                .buttonStyle(.plain)

                            Spacer()

                            if editingId != nil {
                                Button("Cancel") { resetForm() }
                                    .font(.system(size: 12.5, weight: .bold))
                                    .foregroundColor(palette.inkMuted)
                            }

                            Button(saving ? "Saving…" : (editingId == nil ? "Add tag" : "Save")) {
                                saveTag()
                            }
                            .disabled(nameInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || saving)
                            .font(.system(size: 12.5, weight: .bold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 7)
                            .background(Capsule().fill(nameInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? palette.bgCard : palette.brand))
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(14)
                    .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))

                    Text("CURRENT TAGS (\(flairs.count)/30)")
                        .font(.system(size: 11, weight: .heavy))
                        .foregroundColor(palette.inkMuted)
                        .padding(.horizontal, 2)

                    ForEach(flairs) { item in
                        HStack {
                            KruzFlairPill(
                                palette: palette,
                                name: item.name,
                                bgColorHex: item.bgColor,
                                textColorHex: item.textColor,
                                emoji: item.emoji,
                                modOnly: item.modOnly
                            )
                            Spacer()
                            Button("Edit") {
                                editingId = item.id
                                nameInput = item.name
                                bgHex = item.bgColor
                                let tc = item.textColor.uppercased()
                                darkText = tc == "#111827" || tc == "#000000"
                                modOnly = item.modOnly
                            }
                            .font(.system(size: 12.5, weight: .bold))
                            .foregroundColor(palette.brand)
                            .padding(.trailing, 10)
                            Button("Delete") { deleteTag(item.id) }
                                .font(.system(size: 12.5, weight: .bold))
                                .foregroundColor(palette.crimson)
                        }
                        .padding(12)
                        .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                    }
                }
                .padding(16)
            }
            .background(palette.bgCanvas)
            .navigationTitle("Manage post tags")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
            .onAppear {
                flairs = initialFlairs
                requireFlair = initialRequirePostFlair
            }
        }
    }

    private func resetForm() {
        editingId = nil
        nameInput = ""
        bgHex = KruzFlairPalette.swatches[0]
        darkText = false
        modOnly = false
    }

    private func toggleRequire(_ next: Bool) {
        requireFlair = next
        Task {
            let ok = await KruzBackendClient.shared.setCommunityFlairSettings(communitySlug: communitySlug, requirePostFlair: next)
            await MainActor.run {
                if ok {
                    onUpdated(flairs, next)
                    onToast(next ? "Post tags are now required" : "Post tags are now optional")
                } else {
                    requireFlair = !next
                    onToast("Could not update tag setting")
                }
            }
        }
    }

    private func saveTag() {
        let clean = nameInput.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty, !saving else { return }
        saving = true
        let textHex = darkText ? "#111827" : "#FFFFFF"
        let currentEdit = editingId
        let currentModOnly = modOnly
        Task {
            if let editId = currentEdit {
                let res = await KruzBackendClient.shared.updateCommunityFlair(
                    flairId: editId,
                    name: clean,
                    bgColor: bgHex,
                    textColor: textHex,
                    emoji: nil,
                    modOnly: currentModOnly
                )
                await MainActor.run {
                    saving = false
                    switch res {
                    case .success(let updated):
                        flairs = flairs.map { $0.id == updated.id ? updated : $0 }
                        onUpdated(flairs, requireFlair)
                        resetForm()
                        onToast("Tag updated")
                    case .failure(let err):
                        onToast(err.localizedDescription)
                    }
                }
            } else {
                let res = await KruzBackendClient.shared.createCommunityFlair(
                    communitySlug: communitySlug,
                    name: clean,
                    bgColor: bgHex,
                    textColor: textHex,
                    emoji: nil,
                    modOnly: currentModOnly
                )
                await MainActor.run {
                    saving = false
                    switch res {
                    case .success(let created):
                        flairs.append(created)
                        onUpdated(flairs, requireFlair)
                        resetForm()
                        onToast("Tag created")
                    case .failure(let err):
                        onToast(err.localizedDescription)
                    }
                }
            }
        }
    }

    private func deleteTag(_ id: String) {
        Task {
            let ok = await KruzBackendClient.shared.deleteCommunityFlair(flairId: id)
            await MainActor.run {
                if ok {
                    flairs.removeAll { $0.id == id }
                    if editingId == id { resetForm() }
                    onUpdated(flairs, requireFlair)
                    onToast("Tag deleted")
                } else {
                    onToast("Could not delete tag")
                }
            }
        }
    }
}
