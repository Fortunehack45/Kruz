import SwiftUI

#if canImport(UIKit)
import UIKit
#endif

struct DepositCashSheet: View {
    let palette: KruzPalette
    let virtualAccount: VirtualAccountModel?
    let onSuccess: () -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    @State private var amountNgn = "2000"
    @State private var method = "paystack" // "paystack" | "ussd" | "dva"
    @State private var ussdBank = "737"
    @State private var firstName = ""
    @State private var lastName = ""
    @State private var phone = ""
    @State private var busy = false
    @State private var ussdCodeDisplay: String? = nil

    var body: some View {
        NavigationStack {
            Form {
                Picker("Method", selection: $method) {
                    Text("Card / Bank").tag("paystack")
                    Text("USSD").tag("ussd")
                    Text("DVA Account").tag("dva")
                }
                .pickerStyle(.segmented)

                if method == "dva" {
                    if let va = virtualAccount {
                        Section("Your Dedicated Virtual Account") {
                            LabeledContent("Bank", value: va.bankName)
                            LabeledContent("Account Number", value: va.accountNumber)
                            LabeledContent("Account Name", value: va.accountName)
                            Button("Copy Account Number") {
                                #if canImport(UIKit)
                                UIPasteboard.general.string = va.accountNumber
                                #endif
                                onToast("Account number copied")
                            }
                        }
                    } else {
                        Section("Request Dedicated Virtual Account") {
                            TextField("First name", text: $firstName)
                            TextField("Last name", text: $lastName)
                            TextField("Phone number", text: $phone).keyboardType(.phonePad)
                            Button(busy ? "Creating..." : "Create Bank Account") {
                                requestDva()
                            }
                            .disabled(busy || firstName.isEmpty || lastName.isEmpty || phone.isEmpty)
                        }
                    }
                } else {
                    Section("Amount (₦)") {
                        TextField("Amount in ₦ (min 100)", text: $amountNgn)
                            .keyboardType(.numberPad)
                        if method == "ussd" {
                            Picker("Bank USSD", selection: $ussdBank) {
                                Text("GTBank (*737#)").tag("737")
                                Text("Zenith (*966#)").tag("966")
                                Text("UBA (*919#)").tag("919")
                                Text("Access (*901#)").tag("901")
                            }
                        }
                    }

                    if let code = ussdCodeDisplay {
                        Section("Dial USSD Code") {
                            Text(code).font(.system(size: 18, weight: .heavy)).foregroundColor(palette.brand)
                            Button("Copy USSD") {
                                #if canImport(UIKit)
                                UIPasteboard.general.string = code
                                #endif
                                onToast("USSD code copied")
                            }
                        }
                    }

                    Section {
                        Button(busy ? "Starting..." : (method == "ussd" ? "Generate USSD Code" : "Continue to Paystack")) {
                            startDeposit()
                        }
                        .disabled(busy)
                    }
                }
            }
            .navigationTitle("Deposit ₦")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Close") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
    }

    private func startDeposit() {
        let ngn = Int64(amountNgn.filter(\.isNumber)) ?? 0
        guard ngn >= 100 else { onToast("Minimum deposit is ₦100"); return }
        busy = true
        Task {
            if method == "ussd" {
                let res = await KruzBackendClient.shared.chargeWalletDeposit(amountKobo: ngn * 100, channel: "ussd", ussdType: ussdBank)
                await MainActor.run {
                    busy = false
                    switch res {
                    case .success(let obj):
                        ussdCodeDisplay = (obj["ussd_code"] as? String) ?? (obj["display_text"] as? String) ?? "*\(ussdBank)*000#"
                        onSuccess()
                    case .failure(let err):
                        onToast(KruzErrorFormatter.friendly(error: err))
                    }
                }
            } else {
                let res = await KruzBackendClient.shared.initializeWalletDeposit(amountKobo: ngn * 100)
                await MainActor.run {
                    busy = false
                    switch res {
                    case .success(let obj):
                        if let urlStr = obj["authorization_url"] as? String, let url = URL(string: urlStr) {
                            dismiss()
                            openURL(url)
                        } else {
                            onToast("Could not open checkout. Please try again.")
                        }
                    case .failure(let err):
                        onToast(KruzErrorFormatter.friendly(error: err))
                    }
                }
            }
        }
    }

    private func requestDva() {
        busy = true
        Task {
            let res = await KruzBackendClient.shared.requestVirtualAccount(firstName: firstName, lastName: lastName, phone: phone)
            await MainActor.run {
                busy = false
                switch res {
                case .success:
                    onToast("Virtual bank account created!")
                    onSuccess()
                case .failure(let err):
                    onToast(KruzErrorFormatter.friendly(error: err))
                }
            }
        }
    }
}

struct SendMoneySheet: View {
    let palette: KruzPalette
    let availableKobo: Int64
    let onSuccess: () -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var recipientHandle = ""
    @State private var amountNgn = "1000"
    @State private var note = ""
    @State private var pin = ""
    @State private var busy = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Available: ₦\(String(format: "%,.2f", Double(availableKobo) / 100.0))") {
                    TextField("Recipient @username", text: $recipientHandle)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    TextField("Amount in ₦ (min 100)", text: $amountNgn).keyboardType(.numberPad)
                    TextField("Note (optional)", text: $note)
                    SecureField("4-digit Wallet PIN", text: $pin).keyboardType(.numberPad)
                }
                Section {
                    Button(busy ? "Sending..." : "Send ₦ (₦0 Fee)") { send() }
                        .disabled(busy)
                }
            }
            .navigationTitle("Send Money")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Close") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
    }

    private func send() {
        let clean = recipientHandle.trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
        let ngn = Int64(amountNgn.filter(\.isNumber)) ?? 0
        let pinVal = String(pin.filter(\.isNumber).prefix(4))
        guard !clean.isEmpty else { onToast("Enter recipient @username"); return }
        guard ngn >= 100 else { onToast("Minimum transfer is ₦100"); return }
        guard pinVal.count == 4 else { onToast("Enter your 4-digit PIN"); return }
        busy = true
        Task {
            let res = await KruzBackendClient.shared.sendWalletP2P(
                recipientHandle: clean,
                amountKobo: ngn * 100,
                note: note.trimmingCharacters(in: .whitespacesAndNewlines),
                pin: pinVal
            )
            await MainActor.run {
                busy = false
                switch res {
                case .success:
                    onToast("Sent ₦\(ngn) to @\(clean)")
                    onSuccess()
                    dismiss()
                case .failure(let err):
                    onToast(KruzErrorFormatter.friendly(error: err))
                }
            }
        }
    }
}

struct SetWalletPinSheet: View {
    let hasPin: Bool
    let onSaved: () -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var currentPin = ""
    @State private var newPin = ""
    @State private var confirmPin = ""
    @State private var busy = false

    var body: some View {
        NavigationStack {
            Form {
                if hasPin {
                    SecureField("Current 4-digit PIN", text: $currentPin).keyboardType(.numberPad)
                }
                SecureField("New 4-digit PIN", text: $newPin).keyboardType(.numberPad)
                SecureField("Confirm 4-digit PIN", text: $confirmPin).keyboardType(.numberPad)
                Button(busy ? "Saving..." : (hasPin ? "Update PIN" : "Save Wallet PIN")) { savePin() }
                    .disabled(busy)
            }
            .navigationTitle(hasPin ? "Change Wallet PIN" : "Set Wallet PIN")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Close") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
    }

    private func savePin() {
        let pA = String(newPin.filter(\.isNumber).prefix(4))
        let pB = String(confirmPin.filter(\.isNumber).prefix(4))
        let oldP = String(currentPin.filter(\.isNumber).prefix(4))
        guard pA.count == 4 else { onToast("Enter a 4-digit PIN"); return }
        guard pA == pB else { onToast("PINs do not match"); return }
        if hasPin && oldP.count != 4 { onToast("Enter your current PIN"); return }
        busy = true
        Task {
            let res = await KruzBackendClient.shared.setWalletPin(pin: pA, currentPin: hasPin ? oldP : nil)
            await MainActor.run {
                busy = false
                switch res {
                case .success:
                    onToast("Wallet PIN saved")
                    onSaved()
                    dismiss()
                case .failure(let err):
                    onToast(KruzErrorFormatter.friendly(error: err))
                }
            }
        }
    }
}

struct TipCreatorSheet: View {
    let palette: KruzPalette
    let creatorId: String
    let creatorHandle: String
    let postId: String?
    let onSuccess: () -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var amountNgn = "500"
    @State private var note = ""
    @State private var pin = ""
    @State private var busy = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Tip @\(creatorHandle)") {
                    HStack(spacing: 8) {
                        ForEach(["200", "500", "1000", "2500"], id: \.self) { amt in
                            Button("₦\(amt)") { amountNgn = amt }
                                .buttonStyle(.bordered)
                        }
                    }
                    TextField("Custom amount (₦)", text: $amountNgn).keyboardType(.numberPad)
                    TextField("Encouragement note (optional)", text: $note)
                    SecureField("4-digit Wallet PIN", text: $pin).keyboardType(.numberPad)
                }
                Button(busy ? "Sending tip..." : "Send Tip") { sendTip() }
                    .disabled(busy)
            }
            .navigationTitle("Creator Tip")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Close") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
    }

    private func sendTip() {
        let ngn = Int64(amountNgn.filter(\.isNumber)) ?? 0
        let pinVal = String(pin.filter(\.isNumber).prefix(4))
        guard ngn >= 100 else { onToast("Minimum tip is ₦100"); return }
        guard pinVal.count == 4 else { onToast("Enter your 4-digit PIN"); return }
        busy = true
        Task {
            let res = await KruzBackendClient.shared.tipCreatorFromWallet(
                creatorId: creatorId,
                amountKobo: ngn * 100,
                note: note,
                postId: postId,
                pin: pinVal
            )
            await MainActor.run {
                busy = false
                switch res {
                case .success:
                    onToast("Tipped ₦\(ngn) to @\(creatorHandle)!")
                    onSuccess()
                    dismiss()
                case .failure(let err):
                    onToast(KruzErrorFormatter.friendly(error: err))
                }
            }
        }
    }
}

struct TransactionReceiptSheet: View {
    let palette: KruzPalette
    let receipt: KruzReceiptData
    @Environment(\.dismiss) private var dismiss
    @State private var showShare = false

    private var receiptText: String {
        """
        KRUZ TRANSACTION RECEIPT
        \(receipt.title)
        Amount: \(receipt.amountFormatted)
        Status: \(receipt.status)
        Category: \(receipt.category)
        Reference: \(receipt.reference)
        Date: \(receipt.dateFormatted)
        \(receipt.note.isEmpty ? "" : "Note: \(receipt.note)")
        """
    }

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 14) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(receipt.title).font(.system(size: 18, weight: .heavy)).foregroundColor(palette.inkPrimary)
                    Text(receipt.amountFormatted)
                        .font(.system(size: 28, weight: .heavy))
                        .foregroundColor(receipt.isCredit ? palette.emerald : palette.inkPrimary)
                }
                Divider().overlay(palette.borderHairline)
                LabeledContent("Status", value: receipt.status.capitalized)
                LabeledContent("Reference", value: receipt.reference)
                LabeledContent("Category", value: receipt.category)
                if !receipt.dateFormatted.isEmpty { LabeledContent("Date", value: receipt.dateFormatted) }
                if !receipt.note.isEmpty { LabeledContent("Note", value: receipt.note) }
                Spacer()
                Button { showShare = true } label: {
                    Label("Export / Share Receipt", systemImage: "square.and.arrow.up")
                        .font(.system(size: 14.5, weight: .bold))
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 48)
                        .background(Capsule().fill(palette.brand))
                }
            }
            .padding(20)
            .background(palette.bgCanvas)
            .navigationTitle("Receipt")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
            #if canImport(UIKit)
            .sheet(isPresented: $showShare) {
                SystemActivityShareSheet(items: [receiptText])
            }
            #endif
        }
        .presentationDetents([.medium, .large])
    }
}
