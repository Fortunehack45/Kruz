import SwiftUI

struct WalletEscrowView: View {
    let palette: KruzPalette
    @Binding var balanceNgn: Int
    @Binding var deals: [EscrowDealItem]
    var kzBalance: Double = 0
    @Environment(\.dismiss) private var dismiss

    @State private var section: String = "cash"
    @State private var availableKobo: Int = 0
    @State private var pendingKobo: Int = 0
    @State private var lifetimeKobo: Int = 0
    @State private var qualityScore: Int = 0
    @State private var estimatedCycleKobo: Int = 0
    @State private var tier1Gates: [[String: Any]] = []
    @State private var tier2Gates: [[String: Any]] = []
    @State private var ledgerItems: [[String: Any]] = []
    @State private var isLoading: Bool = false

    private func formatNgn(kobo: Int) -> String {
        let ngn = Double(kobo) / 100.0
        return String(format: "₦%.2f", ngn)
    }

    private func loadStatus() async {
        guard KruzBackendClient.shared.isSignedIn else { return }
        isLoading = true
        defer { isLoading = false }
        guard let status = await KruzBackendClient.shared.fetchMonetizationStatus() else { return }
        if let bal = status["balances"] as? [String: Any] {
            availableKobo = (bal["available_kobo"] as? Int) ?? 0
            pendingKobo = (bal["pending_kobo"] as? Int) ?? 0
            lifetimeKobo = (bal["lifetime_earned_kobo"] as? Int) ?? 0
            estimatedCycleKobo = (bal["estimated_cycle_kobo"] as? Int) ?? 0
            qualityScore = (bal["current_cycle_quality_score"] as? Int) ?? 0
            balanceNgn = availableKobo / 100
        }
        tier1Gates = (status["tier1_gates"] as? [[String: Any]]) ?? []
        tier2Gates = (status["tier2_gates"] as? [[String: Any]]) ?? []
        ledgerItems = (status["ledger"] as? [[String: Any]]) ?? []
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Picker("Wallet section", selection: $section) {
                        Text("Cash (₦)").tag("cash")
                        Text("KZ Points").tag("kz")
                    }
                    .pickerStyle(.segmented)

                    if section == "cash" {
                        VStack(alignment: .leading, spacing: 10) {
                            HStack {
                                Text("AVAILABLE BALANCE")
                                    .font(.system(size: 11, weight: .bold))
                                    .foregroundColor(palette.inkMuted)
                                Spacer()
                                Text("Paystack NGN")
                                    .font(.system(size: 10.5, weight: .bold))
                                    .foregroundColor(palette.emerald)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 3)
                                    .background(palette.emeraldBg)
                                    .clipShape(Capsule())
                            }
                            Text(formatNgn(kobo: availableKobo))
                                .font(.system(size: 28, weight: .heavy))
                                .foregroundColor(palette.inkPrimary)
                            HStack(spacing: 14) {
                                Text("Pending: \(formatNgn(kobo: pendingKobo))")
                                Text("Lifetime: \(formatNgn(kobo: lifetimeKobo))")
                            }
                            .font(.system(size: 12))
                            .foregroundColor(palette.inkMuted)
                        }
                        .padding(14)
                        .background(palette.bgSubtle)
                        .cornerRadius(DesignTokens.radiusLg)

                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Estimated bi-weekly pool share")
                                    .font(.system(size: 11.5))
                                    .foregroundColor(palette.inkMuted)
                                Text(formatNgn(kobo: estimatedCycleKobo))
                                    .font(.system(size: 16, weight: .heavy))
                                    .foregroundColor(palette.inkPrimary)
                            }
                            Spacer()
                            Text("Score \(qualityScore)")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(palette.brand)
                        }
                        .padding(14)
                        .background(palette.bgSubtle)
                        .cornerRadius(DesignTokens.radiusLg)

                        if !tier1Gates.isEmpty {
                            gateCard(title: "Tier 1: Creator Tips", subtitle: "95% yours after 5% fee", gates: tier1Gates)
                        }
                        if !tier2Gates.isEmpty {
                            gateCard(title: "Tier 2: Content Rewards", subtitle: "Share 40% of net Premium revenue pool", gates: tier2Gates)
                        }

                        if ledgerItems.isEmpty {
                            Text(isLoading ? "Loading cash activity..." : "No cash transactions yet. Complete milestones to start earning Naira.")
                                .font(.system(size: 13))
                                .foregroundColor(palette.inkMuted)
                                .frame(maxWidth: .infinity, alignment: .center)
                                .padding(18)
                                .background(palette.bgSubtle)
                                .cornerRadius(DesignTokens.radiusLg)
                        } else {
                            ForEach(Array(ledgerItems.enumerated()), id: \.offset) { _, entry in
                                let amt = (entry["amount_kobo"] as? Int) ?? 0
                                let title = (entry["title"] as? String) ?? "Entry"
                                let subtitle = (entry["subtitle"] as? String) ?? ""
                                let status = (entry["status"] as? String) ?? "available"
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(title)
                                            .font(.system(size: 13.5, weight: .bold))
                                            .foregroundColor(palette.inkPrimary)
                                        Text(subtitle)
                                            .font(.system(size: 11.5))
                                            .foregroundColor(palette.inkMuted)
                                    }
                                    Spacer()
                                    VStack(alignment: .trailing, spacing: 2) {
                                        Text("\(amt >= 0 ? "+" : "-")\(formatNgn(kobo: abs(amt)))")
                                            .font(.system(size: 13.5, weight: .bold))
                                            .foregroundColor(amt >= 0 && status != "pending" ? palette.emerald : palette.inkPrimary)
                                        Text(status.capitalized)
                                            .font(.system(size: 10.5))
                                            .foregroundColor(palette.inkMuted)
                                    }
                                }
                                .padding(12)
                                .background(palette.bgSubtle)
                                .cornerRadius(DesignTokens.radiusLg)
                            }
                        }
                    } else {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                Text("KRUZ POINTS (NON-CASH)")
                                    .font(.system(size: 11, weight: .bold))
                                    .foregroundColor(palette.inkMuted)
                                Spacer()
                                Text("Non-cash")
                                    .font(.system(size: 10.5, weight: .bold))
                                    .foregroundColor(palette.inkMuted)
                            }
                            Text(String(format: "%.2f KZ", kzBalance))
                                .font(.system(size: 28, weight: .heavy))
                                .foregroundColor(palette.inkPrimary)
                            Text("KZ points power Post Market trading and daily streaks. They cannot be converted directly to cash.")
                                .font(.system(size: 12))
                                .foregroundColor(palette.inkMuted)
                        }
                        .padding(14)
                        .background(palette.bgSubtle)
                        .cornerRadius(DesignTokens.radiusLg)
                    }
                }
                .padding(16)
            }
            .background(palette.bgCanvas)
            .navigationTitle("Wallet")
            .navigationBarTitleDisplayMode(.inline)
            .task { await loadStatus() }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }

    @ViewBuilder
    private func gateCard(title: String, subtitle: String, gates: [[String: Any]]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.system(size: 14.5, weight: .bold))
                .foregroundColor(palette.inkPrimary)
            Text(subtitle)
                .font(.system(size: 11.5))
                .foregroundColor(palette.inkMuted)
            ForEach(Array(gates.enumerated()), id: \.offset) { _, g in
                let label = (g["label"] as? String) ?? ""
                let current = (g["current"] as? Int) ?? 0
                let target = (g["target"] as? Int) ?? 1
                let met = (g["met"] as? Bool) ?? false
                HStack {
                    Text(label)
                        .font(.system(size: 12.5))
                        .foregroundColor(met ? palette.inkPrimary : palette.inkMuted)
                    Spacer()
                    Text(target == 1 ? (met ? "Done" : "Required") : "\(current) / \(target)")
                        .font(.system(size: 11.5, weight: .bold))
                        .foregroundColor(met ? palette.emerald : palette.inkMuted)
                }
            }
        }
        .padding(14)
        .background(palette.bgSubtle)
        .cornerRadius(DesignTokens.radiusLg)
    }
}
