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
    @State private var canonicalTarget: Double = 0
    @State private var dragBaseRot: Double? = nil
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

    private func animateToExact(_ target: Double, duration: Double = 0.46) {
        canonicalTarget = target
        withAnimation(.timingCurve(0.22, 1, 0.36, 1, duration: duration)) {
            rotationY = target
        }
    }

    private func flipCoin() {
        animateToExact(canonicalTarget + 180.0, duration: 0.46)
    }

    private func navigateTo(_ target: KruzAchievementItem, direction: Int) {
        guard target.slug != selectedSlug else { return }
        tierOverride = nil
        selectedSlug = target.slug
        let base = (canonicalTarget / 360.0).rounded() * 360.0
        animateToExact(base + (direction >= 0 ? 360.0 : -360.0), duration: 0.52)
    }

    var body: some View {
        KruzCenteredFeedContainer(maxWidth: 700) {
        VStack(spacing: 0) {
            // Borderless matte header
            HStack(spacing: 12) {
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
                        .lineLimit(1)
                    Text("@\(handle.replacingOccurrences(of: "@", with: "")) · \(unlockedCount) of \(items.count) unlocked")
                        .font(.system(size: 12))
                        .foregroundColor(palette.inkMuted)
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                if activeItem != nil {
                    Button(action: flipCoin) {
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
            .frame(height: 58)

            if let active = activeItem {
                ScrollView {
                    VStack(spacing: 0) {
                        inspectorStage(active: active)
                        difficultyBar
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
        }
        .background(palette.bgCanvas)
        .onAppear {
            if let initSlug = initialSlug, items.contains(where: { $0.slug == initSlug }) {
                selectedSlug = initSlug
            } else {
                selectedSlug = items.first(where: { $0.unlocked })?.slug ?? items.first?.slug ?? ""
            }
        }
        .onChange(of: activeItem?.slug) { _ in
            tierOverride = nil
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
        let hasStackedTiers = active.isStacked && active.tiers.count > 1
        let defaultTierNum = (active.unlocked && active.tierLevel > 0) ? active.tierLevel : active.tiers.first?.tier
        let selectedTierNum = hasStackedTiers ? (tierOverride ?? defaultTierNum) : nil
        let shownTierObj = selectedTierNum.flatMap { level in active.tiers.first(where: { $0.tier == level }) }
        let isShownTierUnlocked = shownTierObj != nil
            ? (active.unlocked && (shownTierObj?.tier ?? Int.max) <= active.tierLevel)
            : active.unlocked
        let displayRim = isShownTierUnlocked ? (shownTierObj?.rim ?? active.rim) : "locked"
        let shownTierLabel = isShownTierUnlocked ? (shownTierObj?.label ?? active.tierLabel) : nil
        let rimPal = KruzRimPalette.forRim(displayRim)
        let earnedDate = KruzAchievementParser.formatDayMonthYear(active.unlockedAt)

        VStack(spacing: 0) {
            // Fixed Slot 1: 3D Coin Stage (192pt — zero shift)
            HStack(spacing: 12) {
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

                Spacer()

                KruzAchievementMedal3D(
                    emblemKey: active.emblemKey,
                    enamelTopHex: active.enamelTopHex,
                    enamelBottomHex: active.enamelBottomHex,
                    rim: displayRim,
                    size: 164,
                    rotationY: rotationY,
                    unlocked: isShownTierUnlocked,
                    tierLabel: shownTierLabel,
                    ringBg: palette.bgCanvas,
                    backTitle: active.name,
                    backSubtitle: isShownTierUnlocked ? (earnedDate.isEmpty ? "Unlocked" : earnedDate) : "Locked"
                )
                .gesture(
                    DragGesture(minimumDistance: 6)
                        .onChanged { value in
                            if dragBaseRot == nil { dragBaseRot = rotationY }
                            rotationY = (dragBaseRot ?? rotationY) + Double(value.translation.width) * 0.9
                        }
                        .onEnded { value in
                            let base = dragBaseRot ?? rotationY
                            dragBaseRot = nil
                            let projected = base + Double(value.predictedEndTranslation.width) * 0.7
                            let snapped = (projected / 180.0).rounded() * 180.0
                            animateToExact(snapped, duration: 0.36)
                        }
                )
                .onTapGesture(perform: flipCoin)

                Spacer()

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
            .padding(.horizontal, 16)
            .frame(height: 192)

            // Fixed Slot 2: Eyebrow + Title + 2-Line Description (104pt — zero shift)
            VStack(spacing: 5) {
                HStack(spacing: 6) {
                    Text(
                        isShownTierUnlocked
                            ? "\(rimPal.label.uppercased())\(shownTierLabel.map { " · \($0)" } ?? "")"
                            : (shownTierObj.map { "LOCKED · \($0.label)" } ?? active.difficulty.uppercased())
                    )
                    .foregroundColor(isShownTierUnlocked ? rimPal.accent : palette.inkMuted)
                    Text("·").foregroundColor(palette.inkMuted)
                    Text(
                        isShownTierUnlocked
                            ? (earnedDate.isEmpty ? "Unlocked" : "Earned \(earnedDate)")
                            : (shownTierObj.map { isOwner ? "\(min(active.progress, $0.threshold)) / \($0.threshold)" : "Need \($0.threshold)" } ?? "Locked")
                    )
                    .foregroundColor(palette.inkMuted)
                }
                .font(.system(size: 11, weight: .heavy))
                .frame(height: 22)

                Text(active.name)
                    .font(.system(size: 20, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                    .lineLimit(1)

                Text(active.description)
                    .font(.system(size: 13.5))
                    .foregroundColor(palette.inkSecondary)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                    .frame(maxWidth: 340, minHeight: 40, maxHeight: 40, alignment: .top)
            }
            .padding(.horizontal, 20)
            .frame(height: 104, alignment: .top)

            // Fixed Slot 3: Unified Footer (76pt — zero shift)
            VStack(spacing: hasStackedTiers && !isShownTierUnlocked ? 6 : 8) {
                if hasStackedTiers {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(active.tiers) { tier in
                                let isTierEarned = active.unlocked && tier.tier <= active.tierLevel
                                let sel = selectedTierNum == tier.tier
                                Button {
                                    tierOverride = tier.tier
                                    let base = (canonicalTarget / 360.0).rounded() * 360.0
                                    animateToExact(base + 360.0, duration: 0.46)
                                } label: {
                                    HStack(spacing: 3) {
                                        if !isTierEarned {
                                            Image(systemName: "lock.fill")
                                                .font(.system(size: 8.5, weight: .bold))
                                        }
                                        Text("\(tier.label) · \(tier.threshold)")
                                            .font(.system(size: 11, weight: .bold))
                                    }
                                    .foregroundColor(
                                        sel && isTierEarned
                                            ? palette.bgCanvas
                                            : sel
                                                ? palette.inkPrimary
                                                : isTierEarned
                                                    ? palette.inkSecondary
                                                    : palette.inkMuted
                                    )
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 4)
                                    .background(
                                        Capsule()
                                            .fill(sel && isTierEarned ? palette.inkPrimary : palette.bgCard.opacity(isTierEarned || sel ? 1.0 : 0.58))
                                    )
                                    .overlay(
                                        Capsule()
                                            .stroke(sel && !isTierEarned ? palette.inkMuted.opacity(0.55) : Color.clear, lineWidth: 1)
                                    )
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.horizontal, 16)
                    }
                }

                if isShownTierUnlocked {
                    HStack(spacing: 8) {
                        if isOwner {
                            Button {
                                onTogglePin(active.slug)
                            } label: {
                                Text(active.isPinned ? "Pinned" : "Pin")
                                    .font(.system(size: 13, weight: .bold))
                                    .foregroundColor(active.isPinned ? palette.bgCanvas : palette.inkPrimary)
                                    .padding(.horizontal, 18)
                                    .frame(height: 32)
                                    .background(Capsule().fill(active.isPinned ? palette.inkPrimary : palette.bgCard))
                            }
                            .buttonStyle(.plain)
                        }
                        Button {
                            onShareBadge(active)
                        } label: {
                            Text("Share")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor((isOwner && !active.isPinned) ? palette.bgCanvas : palette.inkPrimary)
                                .padding(.horizontal, 18)
                                .frame(height: 32)
                                .background(Capsule().fill((isOwner && !active.isPinned) ? palette.inkPrimary : palette.bgCard))
                        }
                        .buttonStyle(.plain)
                    }
                } else if isOwner {
                    let tierTarget = max(1, shownTierObj?.threshold ?? active.target)
                    let clamped = min(max(0, active.progress), tierTarget)
                    let pct = min(1.0, Double(clamped) / Double(tierTarget))
                    VStack(spacing: hasStackedTiers ? 4 : 6) {
                        GeometryReader { geo in
                            ZStack(alignment: .leading) {
                                Capsule().fill(palette.bgCard)
                                Capsule().fill(palette.brand).frame(width: geo.size.width * pct)
                            }
                        }
                        .frame(height: 6)
                        Text("\(clamped) / \(tierTarget) (\(Int((pct * 100).rounded()))%)")
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundColor(palette.inkMuted)
                    }
                    .frame(maxWidth: 260)
                } else {
                    Text(
                        shownTierObj.map { "Locked · Need \($0.threshold)" }
                            ?? "Locked · \(active.difficulty.capitalized) tier"
                    )
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(palette.inkMuted)
                }
            }
            .frame(height: 76, alignment: .center)
        }
        .padding(.top, 8)
        .frame(maxWidth: .infinity)
    }

    private var difficultyBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(difficultyTabs, id: \.key) { tab in
                    let sel = activeDiff == tab.key
                    Button {
                        activeDiff = tab.key
                        tierOverride = nil
                    } label: {
                        Text(tab.label)
                            .font(.system(size: 12.5, weight: .bold))
                            .foregroundColor(sel ? palette.bgCanvas : palette.inkSecondary)
                            .padding(.horizontal, 14)
                            .frame(height: 32)
                            .background(Capsule().fill(sel ? palette.inkPrimary : palette.bgCard))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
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
                                            .multilineTextAlignment(.center)
                                            .lineLimit(2)
                                            .frame(maxWidth: .infinity, minHeight: 28, alignment: .top)
                                    }
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 10)
                                    .padding(.horizontal, 3)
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
        .padding(.top, 12)
    }
}
