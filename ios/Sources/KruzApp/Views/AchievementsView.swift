import SwiftUI

struct AchievementsView: View {
    let palette: KruzPalette
    let handle: String
    let items: [KruzAchievementItem]
    let isOwner: Bool
    var initialSlug: String? = nil
    let onTogglePin: (String) -> Void
    let onShareBadge: (KruzAchievementItem) -> Void
    let onBack: () -> Void

    @State private var activeDiff: String = "all"
    @State private var selectedSlug: String = ""
    @State private var rotationY: Double = 0
    @State private var dragBaseRot: Double? = nil
    @State private var isFlipped: Bool = false
    @State private var tierOverride: Int? = nil

    private let difficultyTabs: [(key: String, label: String, sub: String)] = [
        ("all", "All", ""),
        ("starter", "Starter", "First steps"),
        ("easy", "Easy", "Everyday campus"),
        ("medium", "Medium", "Regular momentum"),
        ("hard", "Hard", "Rare milestones"),
        ("legendary", "Legendary", "Signature feats"),
    ]

    private var filtered: [KruzAchievementItem] {
        if activeDiff == "all" { return items }
        return items.filter { $0.difficulty.lowercased() == activeDiff }
    }

    private var activeIndex: Int {
        filtered.firstIndex(where: { $0.slug == selectedSlug }) ?? 0
    }

    private var activeItem: KruzAchievementItem? {
        if filtered.indices.contains(activeIndex) { return filtered[activeIndex] }
        return items.first
    }

    private var unlockedCount: Int {
        items.filter { $0.unlocked }.count
    }

    private func navigateTo(_ target: KruzAchievementItem, direction: Int) {
        guard target.slug != selectedSlug else { return }
        tierOverride = nil
        isFlipped = false
        selectedSlug = target.slug
        withAnimation(.timingCurve(0.22, 1, 0.36, 1, duration: 0.52)) {
            rotationY += direction >= 0 ? 360 : -360
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Button(action: onBack) {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(palette.bgCard))
                }
                .buttonStyle(.plain)
                VStack(alignment: .leading, spacing: 1) {
                    Text("Achievements")
                        .font(.system(size: 18, weight: .heavy))
                        .foregroundColor(palette.inkPrimary)
                    Text("@\(handle.replacingOccurrences(of: "@", with: "")) · \(unlockedCount) of \(items.count) unlocked")
                        .font(.system(size: 12))
                        .foregroundColor(palette.inkMuted)
                }
                Spacer()
                if activeItem != nil {
                    Button {
                        isFlipped.toggle()
                        let base = (rotationY / 360.0).rounded() * 360.0
                        withAnimation(.timingCurve(0.22, 1, 0.36, 1, duration: 0.42)) {
                            rotationY = base + (isFlipped ? 180 : 0)
                        }
                    } label: {
                        Text("Flip")
                            .font(.system(size: 12.5, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 7)
                            .background(Capsule().fill(palette.bgCard))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .frame(height: 56)
            Rectangle().fill(palette.borderHairline).frame(height: 1)

            if let active = activeItem {
                ScrollView {
                    VStack(spacing: 0) {
                        inspectorStage(active: active)
                        Rectangle().fill(palette.borderHairline).frame(height: 1)
                        difficultyBar
                        Rectangle().fill(palette.borderHairline).frame(height: 1)
                        groupedShelf(active: active)
                    }
                    .padding(.bottom, 32)
                }
            } else {
                Spacer()
                Text("No achievements available yet.")
                    .font(.system(size: 14))
                    .foregroundColor(palette.inkMuted)
                Spacer()
            }
        }
        .background(palette.bgCanvas)
        .onAppear {
            if let initSlug = initialSlug, items.contains(where: { $0.slug == initSlug }) {
                selectedSlug = initSlug
            } else {
                selectedSlug = items.first(where: { $0.unlocked })?.slug ?? items.first?.slug ?? ""
            }
        }
        .onChange(of: items) { _ in
            if selectedSlug.isEmpty || !items.contains(where: { $0.slug == selectedSlug }) {
                if let initSlug = initialSlug, items.contains(where: { $0.slug == initSlug }) {
                    selectedSlug = initSlug
                } else {
                    selectedSlug = items.first(where: { $0.unlocked })?.slug ?? items.first?.slug ?? ""
                }
            }
        }
    }

    @ViewBuilder
    private func inspectorStage(active: KruzAchievementItem) -> some View {
        let overrideTier = tierOverride.flatMap { level in active.tiers.first(where: { $0.tier == level }) }
        let activeTier = overrideTier ?? (active.unlocked ? active.tiers.first(where: { $0.tier == active.tierLevel }) : nil)
        let displayRim = activeTier?.rim ?? active.rim
        let rimPal = KruzRimPalette.forRim(displayRim)
        let earnedDate = KruzAchievementParser.formatDayMonthYear(active.unlockedAt)
        let normAngle = ((rotationY.truncatingRemainder(dividingBy: 360)) + 360).truncatingRemainder(dividingBy: 360)
        let showBack = normAngle > 90 && normAngle < 270

        VStack(spacing: 12) {
            HStack(spacing: 24) {
                Button {
                    guard filtered.count > 1 else { return }
                    let idx = (activeIndex - 1 + filtered.count) % filtered.count
                    navigateTo(filtered[idx], direction: -1)
                } label: {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 36, height: 36)
                        .background(Circle().fill(palette.bgCard))
                }
                .buttonStyle(.plain)
                .opacity(filtered.count > 1 ? 1 : 0.35)

                ZStack {
                    if showBack {
                        KruzAchievementMedalBack(name: active.name, earnedDate: earnedDate, rim: displayRim, size: 164)
                            .rotation3DEffect(.degrees(180), axis: (x: 0, y: 1, z: 0))
                    } else {
                        KruzAchievementMedal(
                            emblemKey: active.emblemKey,
                            enamelTopHex: active.enamelTopHex,
                            enamelBottomHex: active.enamelBottomHex,
                            rim: displayRim,
                            size: 164,
                            unlocked: active.unlocked || tierOverride != nil,
                            tierLabel: activeTier?.label ?? active.tierLabel,
                            ringBg: palette.bgCanvas
                        )
                    }
                }
                .rotation3DEffect(.degrees(rotationY), axis: (x: 0, y: 1, z: 0), perspective: 0.45)
                .gesture(
                    DragGesture(minimumDistance: 6)
                        .onChanged { value in
                            if dragBaseRot == nil { dragBaseRot = rotationY }
                            rotationY = (dragBaseRot ?? rotationY) + Double(value.translation.width) * 0.9
                        }
                        .onEnded { _ in
                            dragBaseRot = nil
                            let snapped = (rotationY / 180.0).rounded() * 180.0
                            withAnimation(.timingCurve(0.22, 1, 0.36, 1, duration: 0.42)) {
                                rotationY = snapped
                            }
                            isFlipped = abs(Int((snapped / 180.0).rounded())) % 2 == 1
                        }
                )
                .onTapGesture {
                    isFlipped.toggle()
                    let base = (rotationY / 360.0).rounded() * 360.0
                    withAnimation(.timingCurve(0.22, 1, 0.36, 1, duration: 0.42)) {
                        rotationY = base + (isFlipped ? 180 : 0)
                    }
                }

                Button {
                    guard filtered.count > 1 else { return }
                    let idx = (activeIndex + 1) % filtered.count
                    navigateTo(filtered[idx], direction: 1)
                } label: {
                    Image(systemName: "arrow.right")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 36, height: 36)
                        .background(Circle().fill(palette.bgCard))
                }
                .buttonStyle(.plain)
                .opacity(filtered.count > 1 ? 1 : 0.35)
            }

            HStack(spacing: 6) {
                Text(active.difficulty.uppercased())
                    .foregroundColor(rimPal.accent)
                Text("·").foregroundColor(palette.inkMuted)
                Text(rimPal.label.uppercased()).foregroundColor(rimPal.accent)
                if active.unlocked && !earnedDate.isEmpty {
                    Text("·").foregroundColor(palette.inkMuted)
                    Text("Earned \(earnedDate)").foregroundColor(palette.inkMuted)
                }
            }
            .font(.system(size: 11.5, weight: .bold))

            Text(active.name)
                .font(.system(size: 22, weight: .heavy))
                .foregroundColor(palette.inkPrimary)
                .multilineTextAlignment(.center)

            Text(active.description)
                .font(.system(size: 13.5))
                .foregroundColor(palette.inkSecondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 28)

            if isOwner && !active.unlocked {
                VStack(spacing: 5) {
                    HStack {
                        Text("Progress")
                        Spacer()
                        Text("\(min(active.progress, active.target)) / \(active.target)")
                    }
                    .font(.system(size: 11.5))
                    .foregroundColor(palette.inkMuted)
                    GeometryReader { geo in
                        let pct = min(1.0, Double(min(active.progress, active.target)) / Double(max(1, active.target)))
                        ZStack(alignment: .leading) {
                            Capsule().fill(palette.bgCard)
                            Capsule().fill(palette.brand).frame(width: geo.size.width * pct)
                        }
                    }
                    .frame(height: 6)
                }
                .frame(maxWidth: 280)
                .padding(.top, 4)
            }

            if active.isStacked && !active.tiers.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(active.tiers) { tier in
                            let sel = (tierOverride ?? active.tierLevel) == tier.tier
                            Button {
                                tierOverride = tier.tier
                            } label: {
                                Text("\(tier.label) · \(tier.title)")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(sel ? palette.brand : palette.inkSecondary)
                                    .padding(.horizontal, 11)
                                    .padding(.vertical, 6)
                                    .background(Capsule().fill(sel ? palette.brand.opacity(0.12) : palette.bgCard))
                                    .overlay(Capsule().stroke(sel ? palette.brand : palette.borderHairline, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)
                }
            }

            HStack(spacing: 10) {
                if isOwner && active.unlocked {
                    Button {
                        onTogglePin(active.slug)
                    } label: {
                        Label(active.isPinned ? "Pinned" : "Pin", systemImage: active.isPinned ? "pin.fill" : "pin")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundColor(active.isPinned ? palette.bgCanvas : palette.inkPrimary)
                            .padding(.horizontal, 16)
                            .frame(height: 36)
                            .background(Capsule().fill(active.isPinned ? palette.inkPrimary : Color.clear))
                            .overlay(Capsule().stroke(active.isPinned ? Color.clear : palette.borderStrong, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
                Button {
                    onShareBadge(active)
                } label: {
                    Label("Share", systemImage: "square.and.arrow.up")
                        .font(.system(size: 13, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .padding(.horizontal, 16)
                        .frame(height: 36)
                        .overlay(Capsule().stroke(palette.borderStrong, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }
            .padding(.top, 4)
        }
        .padding(.vertical, 24)
        .frame(maxWidth: .infinity)
    }

    private var difficultyBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                ForEach(difficultyTabs, id: \.key) { tab in
                    let sel = activeDiff == tab.key
                    Button {
                        activeDiff = tab.key
                    } label: {
                        Text(tab.label)
                            .font(.system(size: 12.5, weight: .bold))
                            .foregroundColor(sel ? palette.bgCanvas : palette.inkSecondary)
                            .padding(.horizontal, 13)
                            .frame(height: 30)
                            .background(Capsule().fill(sel ? palette.inkPrimary : palette.bgCard))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
        }
    }

    @ViewBuilder
    private func groupedShelf(active: KruzAchievementItem) -> some View {
        let sections = difficultyTabs.filter { $0.key != "all" }
        let cols = [GridItem(.flexible()), GridItem(.flexible()), GridItem(.flexible()), GridItem(.flexible())]
        VStack(alignment: .leading, spacing: 14) {
            ForEach(sections, id: \.key) { sec in
                let group = filtered.filter { $0.difficulty.lowercased() == sec.key }
                if !group.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            HStack(spacing: 8) {
                                Text(sec.label.uppercased())
                                    .font(.system(size: 11.5, weight: .heavy))
                                    .foregroundColor(palette.inkPrimary)
                                Text(sec.sub)
                                    .font(.system(size: 11.5))
                                    .foregroundColor(palette.inkMuted)
                            }
                            Spacer()
                            Text("\(group.filter { $0.unlocked }.count)/\(group.count)")
                                .font(.system(size: 11.5, weight: .bold))
                                .foregroundColor(palette.inkMuted)
                        }
                        .padding(.horizontal, 16)

                        LazyVGrid(columns: cols, spacing: 6) {
                            ForEach(group) { item in
                                let isSel = item.slug == active.slug
                                let targetIdx = filtered.firstIndex(where: { $0.slug == item.slug }) ?? 0
                                Button {
                                    navigateTo(item, direction: targetIdx >= activeIndex ? 1 : -1)
                                } label: {
                                    VStack(spacing: 6) {
                                        KruzAchievementMedal(
                                            emblemKey: item.emblemKey,
                                            enamelTopHex: item.enamelTopHex,
                                            enamelBottomHex: item.enamelBottomHex,
                                            rim: item.rim,
                                            size: 50,
                                            unlocked: item.unlocked,
                                            tierLabel: item.tierLabel,
                                            ringBg: isSel ? palette.bgCard : palette.bgCanvas
                                        )
                                        Text(item.name)
                                            .font(.system(size: 10.5, weight: .semibold))
                                            .foregroundColor(item.unlocked ? palette.inkPrimary : palette.inkMuted)
                                            .lineLimit(1)
                                    }
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 10)
                                    .padding(.horizontal, 4)
                                    .background(RoundedRectangle(cornerRadius: 16).fill(isSel ? palette.bgCard : Color.clear))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.horizontal, 12)
                    }
                }
            }
        }
        .padding(.top, 14)
    }
}
