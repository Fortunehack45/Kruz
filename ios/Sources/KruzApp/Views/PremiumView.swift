import SwiftUI

/// Clean 3-tab Subscriptions & Verification screen (Individual | Orgs | Government).
/// Organization badge uses Shining Kruz Orange (#FF4F04). Gov/SUG uses Orange-Gray.
struct PremiumView: View {
    let palette: KruzPalette
    @Binding var currentTier: SubscriptionTier
    var availableWalletKobo: Int64 = 0
    var hasWalletPin: Bool = false
    let campus: String
    var onNeedPin: () -> Void = {}
    var onRefreshMonetization: () -> Void = {}
    var onToast: (String) -> Void = { _ in }
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @Environment(\.kruzLayoutMode) private var layoutMode

    @State private var tab = "individual" // "individual" | "organizations" | "government"
    @State private var containerWidth: CGFloat = 0
    @State private var annual = false
    @State private var selectedTier: SubscriptionTier = .premium
    @State private var payMethod = "paystack" // "paystack" | "wallet"
    @State private var walletPin = ""
    @State private var paying = false

    @State private var showApplyForm = false
    @State private var orgName = ""
    @State private var category = "Business / Brand"
    @State private var officialEmail = ""
    @State private var websiteUrl = ""
    @State private var proofUrl = ""
    @State private var notes = ""
    @State private var myRequests: [[String: Any]] = []

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("Category", selection: $tab) {
                    Text("Individual").tag("individual")
                    Text("Orgs").tag("organizations")
                    Text("Government").tag("government")
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .onChange(of: tab) { next in
                    showApplyForm = false
                    switch next {
                    case "government":
                        selectedTier = .govSchool
                        category = "SUG / Student Union"
                    case "organizations":
                        selectedTier = currentTier.isOrg ? currentTier : .orgStarter
                        category = "Business / Brand"
                    default:
                        selectedTier = (currentTier == .premiumPro) ? .premiumPro : .premium
                    }
                }

                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        if tab != "government" {
                            Toggle("Annual billing (Save 16%)", isOn: $annual)
                                .tint(palette.brand)
                                .padding(14)
                                .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                        }

                        let plans = plansForTab()
                        if plans.count > 1 && containerWidth >= 560 {
                            LazyVGrid(columns: [GridItem(.adaptive(minimum: 250), spacing: 12)], spacing: 12) {
                                ForEach(plans, id: \.tier) { plan in
                                    planCard(plan)
                                }
                            }
                        } else {
                            ForEach(plans, id: \.tier) { plan in
                                planCard(plan)
                            }
                        }

                        if selectedTier.isOrg || selectedTier.isGov {
                            verificationSection
                        } else if selectedTier != .free {
                            individualCheckoutSection
                        }
                    }
                    .padding(16)
                }
            }
            .background(palette.bgCanvas)
            .onGeometryChange(for: CGFloat.self) { proxy in
                proxy.size.width
            } action: { w in
                if abs(containerWidth - w) > 1 { containerWidth = w }
            }
            .navigationTitle("Premium & Verification")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
            .task {
                myRequests = await KruzBackendClient.shared.fetchMyVerificationRequests()
            }
        }
    }

    private struct PlanSpec {
        let tier: SubscriptionTier
        let name: String
        let subtitle: String
        let monthlyNgn: Int?
        let annualNgn: Int?
        let perks: [String]
    }

    private func plansForTab() -> [PlanSpec] {
        switch tab {
        case "government":
            return [
                PlanSpec(
                    tier: .govSchool,
                    name: "Campus & SUG Official",
                    subtitle: "Universities, SUG, faculties & student bodies",
                    monthlyNgn: 0,
                    annualNgn: 0,
                    perks: [
                        "Official campus & SUG badge (Free)",
                        "Verified authority for recognized unions & schools",
                        "Affiliate badges for executive team",
                    ]
                )
            ]
        case "organizations":
            return [
                PlanSpec(tier: .orgStarter, name: "Starter Org", subtitle: "Campus clubs & student startups", monthlyNgn: 28_000, annualNgn: 23_500, perks: ["Shining Kruz orange seal + square avatar", "3 affiliate badges & 2 team seats"]),
                PlanSpec(tier: .orgGrowth, name: "Growth Business", subtitle: "SMEs, collectives & brands", monthlyNgn: 75_000, annualNgn: 63_000, perks: ["Shining Kruz orange seal + 15 affiliate badges", "Impersonation shield & analytics"]),
                PlanSpec(tier: .orgScale, name: "Scale Enterprise", subtitle: "Telcos, fintechs & media networks", monthlyNgn: 195_000, annualNgn: 163_800, perks: ["50 affiliate badges", "Priority search & impersonation shield"]),
            ]
        default:
            return [
                PlanSpec(tier: .premium, name: "Premium", subtitle: "For everyday creators", monthlyNgn: 4_500, annualNgn: 3_780, perks: ["Verified Kruz coral checkmark", "15-min post edits & 4,000-char threads", "Creator Studio & Analytics"]),
                PlanSpec(tier: .premiumPro, name: "Premium Pro", subtitle: "Maximum reach & royalties", monthlyNgn: 12_500, annualNgn: 10_500, perks: ["Everything in Premium", "Ad-free Pulse, Squads & Reels", "Higher Post Market KZ royalty rate"]),
            ]
        }
    }

    private func planCard(_ plan: PlanSpec) -> some View {
        let selected = selectedTier == plan.tier
        let price = annual ? plan.annualNgn : plan.monthlyNgn
        return Button { selectedTier = plan.tier } label: {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    HStack(spacing: 6) {
                        Text(plan.name).font(.system(size: 16.5, weight: .heavy)).foregroundColor(palette.inkPrimary)
                        if plan.tier.isVerified {
                            KruzVerifiedBadge(size: 14, isOrg: plan.tier.isOrg, isGov: plan.tier.isGov, palette: palette)
                        }
                    }
                    Spacer()
                    if let p = price {
                        Text(p == 0 ? "Free" : "₦\(p.formatted())/mo")
                            .font(.system(size: 14, weight: .heavy))
                            .foregroundColor(palette.brand)
                    }
                }
                Text(plan.subtitle).font(.system(size: 12.5)).foregroundColor(palette.inkMuted)
                ForEach(plan.perks, id: \.self) { perk in
                    HStack(spacing: 6) {
                        Image(systemName: "checkmark.circle.fill").font(.system(size: 12)).foregroundColor(palette.emerald)
                        Text(perk).font(.system(size: 12.5)).foregroundColor(palette.inkPrimary)
                    }
                }
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(selected ? palette.brand : palette.borderHairline, lineWidth: selected ? 2 : 1))
        }
        .buttonStyle(.plain)
    }

    private var individualCheckoutSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            Picker("Pay with", selection: $payMethod) {
                Text("Paystack").tag("paystack")
                Text("Wallet (₦\(availableWalletKobo / 100))").tag("wallet")
            }
            .pickerStyle(.segmented)

            if payMethod == "wallet" {
                SecureField("4-digit Wallet PIN", text: $walletPin)
                    .keyboardType(.numberPad)
                    .padding(12)
                    .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))
            }

            Button { subscribeIndividual() } label: {
                Text(paying ? "Processing..." : (currentTier == selectedTier ? "Current Plan" : "Subscribe to \(selectedTier.label)"))
                    .font(.system(size: 15, weight: .heavy))
                    .foregroundColor(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 48)
                    .background(Capsule().fill(currentTier == selectedTier ? palette.bgCard : palette.brand))
            }
            .disabled(paying || currentTier == selectedTier)
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
    }

    private var verificationSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            if !myRequests.isEmpty {
                Text("Recent Verification Requests")
                    .font(.system(size: 13.5, weight: .bold))
                    .foregroundColor(palette.inkPrimary)
                ForEach(Array(myRequests.enumerated()), id: \.offset) { _, req in
                    HStack {
                        Text((req["org_name"] as? String) ?? "Application")
                            .font(.system(size: 13.5, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                        Spacer()
                        Text(((req["status"] as? String) ?? "pending").capitalized)
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(palette.brand)
                    }
                    .padding(10)
                    .background(RoundedRectangle(cornerRadius: 12).fill(palette.bgSubtle))
                }
            }

            VStack(alignment: .leading, spacing: 10) {
                Text("Apply for \(selectedTier.label)")
                    .font(.system(size: 15, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                TextField("Organization / Union Name", text: $orgName)
                    .padding(11).background(RoundedRectangle(cornerRadius: 12).fill(palette.bgCanvas))
                TextField("Official Email (e.g. info@org.ng)", text: $officialEmail)
                    .textInputAutocapitalization(.never)
                    .padding(11).background(RoundedRectangle(cornerRadius: 12).fill(palette.bgCanvas))
                TextField("Website or Social URL", text: $websiteUrl)
                    .textInputAutocapitalization(.never)
                    .padding(11).background(RoundedRectangle(cornerRadius: 12).fill(palette.bgCanvas))
                TextField("Document / Proof URL (optional)", text: $proofUrl)
                    .textInputAutocapitalization(.never)
                    .padding(11).background(RoundedRectangle(cornerRadius: 12).fill(palette.bgCanvas))
                TextField("Notes for reviewers", text: $notes, axis: .vertical)
                    .padding(11).background(RoundedRectangle(cornerRadius: 12).fill(palette.bgCanvas))

                Button { submitApplication() } label: {
                    Text(paying ? "Submitting..." : "Submit Verification Application")
                        .font(.system(size: 14.5, weight: .heavy))
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .background(Capsule().fill(palette.brand))
                }
                .disabled(paying || orgName.trimmingCharacters(in: .whitespaces).isEmpty || officialEmail.trimmingCharacters(in: .whitespaces).isEmpty)
            }
            .padding(14)
            .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
        }
    }

    private func subscribeIndividual() {
        guard !paying else { return }
        let planId = selectedTier.rawValue
        let cycle = annual ? "annual" : "monthly"
        if payMethod == "wallet" {
            if !hasWalletPin { onNeedPin(); return }
            let pin = String(walletPin.filter(\.isNumber).prefix(4))
            guard pin.count == 4 else { onToast("Enter your 4-digit wallet PIN"); return }
            paying = true
            Task {
                let res = await KruzBackendClient.shared.payKruzPremiumFromWallet(planId: planId, billingCycle: cycle, pin: pin)
                await MainActor.run {
                    paying = false
                    switch res {
                    case .success:
                        currentTier = selectedTier
                        onRefreshMonetization()
                        onToast("Subscribed to \(selectedTier.label)!")
                    case .failure(let err):
                        onToast(KruzErrorFormatter.friendly(error: err))
                    }
                }
            }
        } else {
            paying = true
            Task {
                let res = await KruzBackendClient.shared.initializePaystackCheckout(kind: planId, billingCycle: cycle)
                await MainActor.run {
                    paying = false
                    switch res {
                    case .success(let obj):
                        if let u = obj["authorization_url"] as? String, let url = URL(string: u) {
                            openURL(url)
                        } else {
                            onToast("Could not open Paystack checkout")
                        }
                    case .failure(let err):
                        onToast(KruzErrorFormatter.friendly(error: err))
                    }
                }
            }
        }
    }

    private func submitApplication() {
        guard !paying else { return }
        paying = true
        Task {
            let res = await KruzBackendClient.shared.submitVerificationRequest(
                requestedTier: selectedTier.rawValue,
                orgName: orgName.trimmingCharacters(in: .whitespacesAndNewlines),
                category: category,
                officialEmail: officialEmail.trimmingCharacters(in: .whitespacesAndNewlines),
                websiteUrl: websiteUrl.trimmingCharacters(in: .whitespacesAndNewlines),
                campus: campus,
                proofUrl: proofUrl.trimmingCharacters(in: .whitespacesAndNewlines),
                notes: notes.trimmingCharacters(in: .whitespacesAndNewlines),
                billingCycle: annual ? "annual" : "monthly"
            )
            await MainActor.run {
                paying = false
                switch res {
                case .success:
                    onToast("Verification request submitted!")
                    Task { myRequests = await KruzBackendClient.shared.fetchMyVerificationRequests() }
                case .failure(let err):
                    onToast(KruzErrorFormatter.friendly(error: err))
                }
            }
        }
    }
}
