import SwiftUI

/// Dual Wallet: Real Naira Cash Wallet (Paystack Transfers, Withdrawals, Bank Linking, DVA, PIN, Creator Subs, Receipts)
/// + Non-Cash Kruz Points (KZ Daily Streak & Post Market Positions), with iPad 2-pane adaptive layout.
struct WalletView: View {
    let palette: KruzPalette
    @State var section: String = "cash"
    @Binding var kzBalance: Double
    var lifetimeEarnedKz: Double = 0
    @Binding var streakCount: Int
    @Binding var claimedToday: Bool
    var positions: [PostMarketAssetItem] = []
    var kzTransactions: [WalletTransactionItem] = []
    @Binding var monetizationStatus: MonetizationStatusModel
    var onRefreshMonetization: () -> Void = {}
    var onOpenPostMarket: () -> Void = {}
    var onOpenPremium: () -> Void = {}
    var onOpenAsset: (String) -> Void = { _ in }
    var onToast: (String) -> Void = { _ in }
    @Environment(\.dismiss) private var dismiss
    @Environment(\.kruzLayoutMode) private var layoutMode

    @AppStorage("kruz_wallet_hide_balance") private var hideBalance = false
    @State private var cashFilter = "all"
    @State private var kzFilter = "all"
    @State private var showDepositSheet = false
    @State private var showSendSheet = false
    @State private var showPinSheet = false
    @State private var showBankSheet = false
    @State private var showWithdrawSheet = false
    @State private var activeReceipt: KruzReceiptData? = nil

    @State private var banks: [NigerianBankItem] = []
    @State private var bankQuery = ""
    @State private var selectedBank: NigerianBankItem? = nil
    @State private var accountNumber = ""
    @State private var resolvedAccountName = ""
    @State private var bankBusy = false
    @State private var withdrawNgn = ""
    @State private var withdrawBusy = false

    private func formatNgn(_ kobo: Int64) -> String {
        String(format: "₦%.2f", Double(kobo) / 100.0)
    }

    private func maskBalance(_ visible: String, dots: String = "••••••") -> String {
        hideBalance ? dots : visible
    }

    private func withdrawalFees(_ amountKobo: Int64) -> (fee: Int64, duty: Int64, net: Int64) {
        let amt = max(0, amountKobo)
        let fee: Int64 = amt <= 500_000 ? 1_000 : (amt <= 5_000_000 ? 2_500 : 5_000)
        let duty: Int64 = amt >= 1_000_000 ? 5_000 : 0
        return (fee, duty, max(0, amt - fee - duty))
    }

    @State private var containerWidth: CGFloat = 0

    var body: some View {
        let isWideContainer = containerWidth >= 680
        NavigationStack {
            Group {
                if isWideContainer {
                    HStack(alignment: .top, spacing: 18) {
                        ScrollView {
                            VStack(spacing: 14) {
                                sectionPicker
                                if section == "cash" { cashBalanceCard; payoutAccountCard } else { kzBalanceCard; dailyStreakCard }
                            }
                            .padding(16)
                        }
                        .frame(maxWidth: 420)

                        ScrollView {
                            VStack(spacing: 14) {
                                if section == "cash" {
                                    gatesSection
                                    cashLedgerSection
                                } else {
                                    kzPositionsSection
                                    kzHistorySection
                                }
                            }
                            .padding(16)
                        }
                        .frame(maxWidth: .infinity)
                    }
                } else {
                    ScrollView {
                        VStack(spacing: 14) {
                            sectionPicker
                            if section == "cash" {
                                cashBalanceCard
                                payoutAccountCard
                                gatesSection
                                cashLedgerSection
                            } else {
                                kzBalanceCard
                                dailyStreakCard
                                kzPositionsSection
                                kzHistorySection
                            }
                        }
                        .padding(16)
                    }
                }
            }
            .background(palette.bgCanvas)
            .onGeometryChange(for: CGFloat.self) { proxy in
                proxy.size.width
            } action: { w in
                if abs(containerWidth - w) > 1 { containerWidth = w }
            }
            .navigationTitle("Wallet")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
            .task { onRefreshMonetization() }
        }
        .sheet(isPresented: $showDepositSheet) {
            DepositCashSheet(
                palette: palette,
                virtualAccount: monetizationStatus.virtualAccount,
                onSuccess: { onRefreshMonetization() },
                onToast: onToast
            )
        }
        .sheet(isPresented: $showSendSheet) {
            SendMoneySheet(
                palette: palette,
                availableKobo: monetizationStatus.availableKobo,
                onSuccess: { onRefreshMonetization() },
                onToast: onToast
            )
        }
        .sheet(isPresented: $showPinSheet) {
            SetWalletPinSheet(
                hasPin: monetizationStatus.hasPin,
                onSaved: { onRefreshMonetization() },
                onToast: onToast
            )
        }
        .sheet(item: $activeReceipt) { rec in
            TransactionReceiptSheet(palette: palette, receipt: rec)
        }
        .sheet(isPresented: $showBankSheet) { linkBankSheet }
        .sheet(isPresented: $showWithdrawSheet) { withdrawSheet }
    }

    private var sectionPicker: some View {
        Picker("Wallet section", selection: $section) {
            Text("Cash (₦)").tag("cash")
            Text("KZ Points").tag("kz")
        }
        .pickerStyle(.segmented)
    }

    private var cashBalanceCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 8) {
                Text("AVAILABLE BALANCE")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundColor(palette.inkMuted)
                Button {
                    hideBalance.toggle()
                } label: {
                    Image(systemName: hideBalance ? "eye" : "eye.slash")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(palette.inkSecondary)
                        .frame(width: 26, height: 26)
                        .background(Circle().fill(palette.bgCanvas))
                }
                .accessibilityLabel(hideBalance ? "Show balance" : "Hide balance")
                Spacer()
                Text("Paystack NGN")
                    .font(.system(size: 10.5, weight: .bold))
                    .foregroundColor(palette.emerald)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(palette.emeraldBg)
                    .clipShape(Capsule())
            }
            Text(maskBalance(formatNgn(monetizationStatus.availableKobo)))
                .font(.system(size: 30, weight: .heavy))
                .foregroundColor(palette.inkPrimary)
            HStack(spacing: 14) {
                Text("Pending: \(maskBalance(formatNgn(monetizationStatus.pendingKobo), dots: "••••"))")
                Text("Lifetime: \(maskBalance(formatNgn(monetizationStatus.lifetimeEarnedKobo), dots: "••••"))")
            }
            .font(.system(size: 12))
            .foregroundColor(palette.inkMuted)

            HStack(spacing: 8) {
                Button { showDepositSheet = true } label: {
                    Text("+ Deposit")
                        .font(.system(size: 12.5, weight: .bold))
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 9)
                        .background(palette.brand)
                        .clipShape(Capsule())
                }
                Button {
                    if !monetizationStatus.hasPin { showPinSheet = true } else { showSendSheet = true }
                } label: {
                    Text("Send ₦")
                        .font(.system(size: 12.5, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 9)
                        .background(palette.bgCanvas)
                        .clipShape(Capsule())
                }
                Button {
                    if monetizationStatus.accounts.isEmpty {
                        loadBanksAndShowSheet()
                    } else {
                        showWithdrawSheet = true
                    }
                } label: {
                    Text("Withdraw")
                        .font(.system(size: 12.5, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 9)
                        .background(palette.bgCanvas)
                        .clipShape(Capsule())
                }
                Button { showPinSheet = true } label: {
                    Text(monetizationStatus.hasPin ? "PIN" : "Set PIN")
                        .font(.system(size: 12.5, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 9)
                        .background(palette.bgCanvas)
                        .clipShape(Capsule())
                }
            }
        }
        .padding(16)
        .background(RoundedRectangle(cornerRadius: DesignTokens.radiusLg).fill(palette.bgSubtle))
    }

    private var payoutAccountCard: some View {
        let acc = monetizationStatus.accounts.first(where: { $0.isDefault }) ?? monetizationStatus.accounts.first
        return HStack {
            VStack(alignment: .leading, spacing: 3) {
                Text("Payout Bank Account")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(palette.inkMuted)
                if let acc {
                    Text("\(acc.bankName) · \(acc.accountNumber)")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                    Text(acc.accountName)
                        .font(.system(size: 12))
                        .foregroundColor(palette.inkSecondary)
                } else {
                    Text("No bank account linked")
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundColor(palette.inkSecondary)
                }
            }
            Spacer()
            Button(acc == nil ? "Link Bank" : "Change") { loadBanksAndShowSheet() }
                .font(.system(size: 12.5, weight: .bold))
                .foregroundColor(palette.brand)
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: DesignTokens.radiusLg).fill(palette.bgSubtle))
    }

    private var gatesSection: some View {
        VStack(spacing: 10) {
            if !monetizationStatus.tier1Gates.isEmpty {
                gateCard(title: "Tier 1: Creator Tips", subtitle: "95% yours after 5% fee", gates: monetizationStatus.tier1Gates)
            }
            if !monetizationStatus.tier2Gates.isEmpty {
                gateCard(title: "Tier 2: Content Rewards", subtitle: "Share 40% of net Premium revenue pool", gates: monetizationStatus.tier2Gates)
            }
        }
    }

    private func gateCard(title: String, subtitle: String, gates: [MonetizationGateItem]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
            Text(subtitle).font(.system(size: 11.5)).foregroundColor(palette.inkMuted)
            ForEach(gates) { g in
                HStack {
                    Text(g.label).font(.system(size: 12.5)).foregroundColor(g.met ? palette.inkPrimary : palette.inkMuted)
                    Spacer()
                    Text(g.target == 1 ? (g.met ? "Done" : "Required") : "\(g.current) / \(g.target)")
                        .font(.system(size: 11.5, weight: .bold))
                        .foregroundColor(g.met ? palette.emerald : palette.inkMuted)
                }
            }
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: DesignTokens.radiusLg).fill(palette.bgSubtle))
    }

    private var cashLedgerSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach([("all", "All"), ("deposits", "Deposits"), ("transfers", "Transfers"), ("tips", "Tips"), ("withdrawals", "Withdrawals")], id: \.0) { id, lbl in
                        Button(lbl) { cashFilter = id }
                            .font(.system(size: 12, weight: cashFilter == id ? .bold : .medium))
                            .foregroundColor(cashFilter == id ? palette.btnSolidInk : palette.inkSecondary)
                            .padding(.horizontal, 12).padding(.vertical, 6)
                            .background(Capsule().fill(cashFilter == id ? palette.btnSolidBg : palette.bgCard))
                    }
                }
            }

            let items = monetizationStatus.ledger.filter {
                switch cashFilter {
                case "deposits": return $0.entryType == "wallet_deposit"
                case "transfers": return $0.entryType == "p2p_sent" || $0.entryType == "p2p_received"
                case "tips": return $0.entryType == "creator_tip" || $0.entryType == "tip_sent"
                case "withdrawals": return $0.entryType.hasPrefix("withdrawal")
                default: return true
                }
            }

            if items.isEmpty {
                Text("No cash transactions yet.")
                    .font(.system(size: 13))
                    .foregroundColor(palette.inkMuted)
                    .frame(maxWidth: .infinity)
                    .padding(24)
                    .background(RoundedRectangle(cornerRadius: DesignTokens.radiusLg).fill(palette.bgSubtle))
            } else {
                ForEach(items) { entry in
                    Button {
                        activeReceipt = KruzReceiptData(
                            title: entry.title,
                            subtitle: entry.subtitle,
                            amountFormatted: "\(entry.amountKobo >= 0 ? "+" : "-")\(formatNgn(abs(entry.amountKobo)))",
                            isCredit: entry.amountKobo >= 0,
                            status: entry.status,
                            reference: entry.reference.isEmpty ? entry.id : entry.reference,
                            dateFormatted: entry.createdAt,
                            category: entry.entryType,
                            note: entry.note
                        )
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(entry.title).font(.system(size: 13.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                Text(entry.subtitle).font(.system(size: 11.5)).foregroundColor(palette.inkMuted)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 2) {
                                Text("\(entry.amountKobo >= 0 ? "+" : "-")\(maskBalance(formatNgn(abs(entry.amountKobo)), dots: "••••"))")
                                    .font(.system(size: 13.5, weight: .bold))
                                    .foregroundColor(entry.amountKobo >= 0 && entry.status != "pending" ? palette.emerald : palette.inkPrimary)
                                Text(entry.status.capitalized).font(.system(size: 10.5)).foregroundColor(palette.inkMuted)
                            }
                        }
                        .padding(12)
                        .background(RoundedRectangle(cornerRadius: DesignTokens.radiusLg).fill(palette.bgSubtle))
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private var kzBalanceCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                Text("KRUZ POINTS (NON-CASH)")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundColor(palette.inkMuted)
                Button {
                    hideBalance.toggle()
                } label: {
                    Image(systemName: hideBalance ? "eye" : "eye.slash")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(palette.inkSecondary)
                        .frame(width: 26, height: 26)
                        .background(Circle().fill(palette.bgCanvas))
                }
                .accessibilityLabel(hideBalance ? "Show balance" : "Hide balance")
                Spacer()
                Text("Lifetime: \(maskBalance(String(format: "%.1f KZ", lifetimeEarnedKz), dots: "•••• KZ"))")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundColor(palette.inkMuted)
            }
            Text(maskBalance(String(format: "%.2f KZ", kzBalance), dots: "•••• KZ"))
                .font(.system(size: 30, weight: .heavy))
                .foregroundColor(palette.inkPrimary)
            Text("KZ points power Post Market trading and daily streaks. They cannot be converted directly to cash.")
                .font(.system(size: 12))
                .foregroundColor(palette.inkMuted)
            Button("Explore Post Market") {
                dismiss()
                onOpenPostMarket()
            }
            .font(.system(size: 13, weight: .bold))
            .foregroundColor(.white)
            .padding(.horizontal, 16)
            .padding(.vertical, 9)
            .background(Capsule().fill(palette.brand))
        }
        .padding(16)
        .background(RoundedRectangle(cornerRadius: DesignTokens.radiusLg).fill(palette.bgSubtle))
    }

    private var dailyStreakCard: some View {
        let rewards = KruzConfig.sevenDayKzRewards
        let nextReward = rewards[min(streakCount, rewards.count - 1)]
        return HStack {
            VStack(alignment: .leading, spacing: 3) {
                Text("Daily KZ Streak · Day \(streakCount + 1)")
                    .font(.system(size: 14, weight: .bold))
                    .foregroundColor(palette.inkPrimary)
                Text("Claim +\(nextReward) KZ today")
                    .font(.system(size: 12))
                    .foregroundColor(palette.inkSecondary)
            }
            Spacer()
            Button(claimedToday ? "Claimed" : "Claim +\(nextReward) KZ") {
                guard !claimedToday else { return }
                Task {
                    let res = await KruzBackendClient.shared.claimDailyKzReward()
                    await MainActor.run {
                        switch res {
                        case .success:
                            claimedToday = true
                            streakCount += 1
                            kzBalance += Double(nextReward)
                            onToast("Claimed +\(nextReward) KZ!")
                        case .failure(let err):
                            onToast(KruzErrorFormatter.friendly(error: err))
                        }
                    }
                }
            }
            .disabled(claimedToday)
            .font(.system(size: 12.5, weight: .bold))
            .foregroundColor(claimedToday ? palette.inkMuted : .white)
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .background(Capsule().fill(claimedToday ? palette.bgCard : palette.emerald))
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: DesignTokens.radiusLg).fill(palette.bgSubtle))
    }

    private var kzPositionsSection: some View {
        let held = positions.filter { $0.ownedShares > 0 }
        return VStack(alignment: .leading, spacing: 8) {
            Text("Post Market Positions")
                .font(.system(size: 14.5, weight: .bold))
                .foregroundColor(palette.inkPrimary)
            if held.isEmpty {
                Text("No backed posts yet. Explore Post Market to back viral campus posts with KZ.")
                    .font(.system(size: 12.5))
                    .foregroundColor(palette.inkMuted)
                    .padding(14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: DesignTokens.radiusLg).fill(palette.bgSubtle))
            } else {
                ForEach(held) { asset in
                    Button { onOpenAsset(asset.id) } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(asset.authorName.isEmpty ? "@\(asset.authorHandle)" : asset.authorName).font(.system(size: 14, weight: .bold)).foregroundColor(palette.inkPrimary)
                                Text(String(format: "%.2f shares · @%@", asset.ownedShares, asset.authorHandle))
                                    .font(.system(size: 12)).foregroundColor(palette.inkMuted)
                            }
                            Spacer()
                            Text(maskBalance(String(format: "%.2f KZ", asset.spotPriceKz * asset.ownedShares), dots: "•••• KZ"))
                                .font(.system(size: 14, weight: .heavy))
                                .foregroundColor(palette.emerald)
                        }
                        .padding(12)
                        .background(RoundedRectangle(cornerRadius: DesignTokens.radiusLg).fill(palette.bgSubtle))
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private var kzHistorySection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("KZ Activity")
                .font(.system(size: 14.5, weight: .bold))
                .foregroundColor(palette.inkPrimary)
            if kzTransactions.isEmpty {
                Text("No KZ transactions yet.")
                    .font(.system(size: 12.5))
                    .foregroundColor(palette.inkMuted)
                    .padding(14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: DesignTokens.radiusLg).fill(palette.bgSubtle))
            } else {
                ForEach(kzTransactions) { tx in
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(tx.title).font(.system(size: 13.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                            Text("\(tx.subtitle) · \(tx.timeAgo)").font(.system(size: 11.5)).foregroundColor(palette.inkMuted)
                        }
                        Spacer()
                        Text(hideBalance ? "\(tx.amountKz >= 0 ? "+" : "-")•••• KZ" : String(format: "%+.1f KZ", tx.amountKz))
                            .font(.system(size: 13.5, weight: .bold))
                            .foregroundColor(tx.amountKz >= 0 ? palette.emerald : palette.inkPrimary)
                    }
                    .padding(12)
                    .background(RoundedRectangle(cornerRadius: DesignTokens.radiusLg).fill(palette.bgSubtle))
                }
            }
        }
    }

    private var linkBankSheet: some View {
        NavigationStack {
            Form {
                TextField("Search Nigerian bank...", text: $bankQuery)
                Picker("Bank", selection: $selectedBank) {
                    Text("Select bank").tag(Optional<NigerianBankItem>.none)
                    ForEach(banks.filter { bankQuery.isEmpty || $0.name.localizedCaseInsensitiveContains(bankQuery) }) { b in
                        Text(b.name).tag(Optional(b))
                    }
                }
                TextField("10-digit account number", text: $accountNumber)
                    .keyboardType(.numberPad)
                    .onChange(of: accountNumber) { val in
                        let digits = String(val.filter(\.isNumber).prefix(10))
                        if digits != val { accountNumber = digits; return }
                        if digits.count == 10, let b = selectedBank {
                            bankBusy = true
                            Task {
                                let res = await KruzBackendClient.shared.resolveBankAccount(accountNumber: digits, bankCode: b.code)
                                await MainActor.run {
                                    bankBusy = false
                                    if case .success(let name) = res { resolvedAccountName = name }
                                }
                            }
                        }
                    }
                if !resolvedAccountName.isEmpty {
                    LabeledContent("Account Name", value: resolvedAccountName)
                }
                Button(bankBusy ? "Saving..." : "Save Bank Account") {
                    guard let b = selectedBank, accountNumber.count == 10 else { return }
                    bankBusy = true
                    Task {
                        let res = await KruzBackendClient.shared.saveBankAccount(bankCode: b.code, bankName: b.name, accountNumber: accountNumber)
                        await MainActor.run {
                            bankBusy = false
                            switch res {
                            case .success:
                                showBankSheet = false
                                onRefreshMonetization()
                                onToast("Bank account linked!")
                            case .failure(let err):
                                onToast(KruzErrorFormatter.friendly(error: err))
                            }
                        }
                    }
                }
                .disabled(bankBusy || selectedBank == nil || accountNumber.count != 10)
            }
            .navigationTitle("Link Bank Account")
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Close") { showBankSheet = false } } }
        }
    }

    private var withdrawSheet: some View {
        let amtKobo = (Int64(withdrawNgn.filter(\.isNumber)) ?? 0) * 100
        let fees = withdrawalFees(amtKobo)
        let acc = monetizationStatus.accounts.first(where: { $0.isDefault }) ?? monetizationStatus.accounts.first
        return NavigationStack {
            Form {
                if let acc {
                    Section("Destination") {
                        Text("\(acc.bankName) · \(acc.accountNumber)")
                        Text(acc.accountName).foregroundColor(.secondary)
                    }
                }
                Section("Amount") {
                    TextField("Amount in ₦ (min ₦\(monetizationStatus.minWithdrawalKobo / 100))", text: $withdrawNgn)
                        .keyboardType(.numberPad)
                    if amtKobo > 0 {
                        LabeledContent("Transfer Fee", value: formatNgn(fees.fee))
                        if fees.duty > 0 { LabeledContent("Stamp Duty", value: formatNgn(fees.duty)) }
                        LabeledContent("Net Payout", value: formatNgn(fees.net))
                    }
                }
                Button(withdrawBusy ? "Submitting..." : "Withdraw Funds") {
                    guard let acc else { return }
                    guard amtKobo >= monetizationStatus.minWithdrawalKobo else {
                        onToast("Minimum withdrawal is \(formatNgn(monetizationStatus.minWithdrawalKobo))")
                        return
                    }
                    withdrawBusy = true
                    Task {
                        let res = await KruzBackendClient.shared.submitWithdrawal(payoutAccountId: acc.id, amountKobo: amtKobo)
                        await MainActor.run {
                            withdrawBusy = false
                            switch res {
                            case .success:
                                showWithdrawSheet = false
                                withdrawNgn = ""
                                onRefreshMonetization()
                                onToast("Withdrawal submitted!")
                            case .failure(let err):
                                onToast(KruzErrorFormatter.friendly(error: err))
                            }
                        }
                    }
                }
                .disabled(withdrawBusy || acc == nil || amtKobo <= 0)
            }
            .navigationTitle("Withdraw ₦")
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Close") { showWithdrawSheet = false } } }
        }
        .presentationDetents([.medium, .large])
    }

    private func loadBanksAndShowSheet() {
        showBankSheet = true
        guard banks.isEmpty else { return }
        Task {
            let res = await KruzBackendClient.shared.listNigerianBanks()
            if case .success(let rows) = res {
                let list = rows.compactMap { r -> NigerianBankItem? in
                    guard let code = r["code"] as? String, let name = r["name"] as? String else { return nil }
                    return NigerianBankItem(code: code, name: name)
                }
                await MainActor.run { banks = list }
            }
        }
    }
}
