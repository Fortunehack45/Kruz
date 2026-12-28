import SwiftUI

public struct KruzAccountAppealModel: Identifiable, Hashable {
    public let id: String
    public var appealType: String
    public var message: String
    public var status: String
    public var reviewerNote: String
    public var createdAt: String

    public init(
        id: String = "",
        appealType: String = "suspended",
        message: String = "",
        status: String = "pending",
        reviewerNote: String = "",
        createdAt: String = ""
    ) {
        self.id = id
        self.appealType = appealType
        self.message = message
        self.status = status
        self.reviewerNote = reviewerNote
        self.createdAt = createdAt
    }
}

public struct KruzAccountModerationModel: Hashable {
    public var accountStatus: String
    public var isBanned: Bool
    public var banReason: String
    public var restrictionReason: String
    public var restrictedUntil: String?
    public var restrictedFeatures: [String]
    public var suspendedAt: String?
    public var latestAppeal: KruzAccountAppealModel?

    public var isSuspended: Bool { isBanned || accountStatus.lowercased() == "suspended" }
    public var isRestricted: Bool { !isSuspended && accountStatus.lowercased() == "restricted" }

    public init(
        accountStatus: String = "active",
        isBanned: Bool = false,
        banReason: String = "",
        restrictionReason: String = "",
        restrictedUntil: String? = nil,
        restrictedFeatures: [String] = [],
        suspendedAt: String? = nil,
        latestAppeal: KruzAccountAppealModel? = nil
    ) {
        self.accountStatus = accountStatus
        self.isBanned = isBanned
        self.banReason = banReason
        self.restrictionReason = restrictionReason
        self.restrictedUntil = restrictedUntil
        self.restrictedFeatures = restrictedFeatures
        self.suspendedAt = suspendedAt
        self.latestAppeal = latestAppeal
    }
}

struct KruzRulesSheetView: View {
    let palette: KruzPalette
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Kruz Rules")
                .font(.system(size: 20, weight: .heavy))
                .foregroundColor(palette.inkPrimary)
            Text("Kruz suspends or temporarily restricts accounts that violate community safety rules, including impersonation, scams, harassment, spam, or repeated policy violations.")
                .font(.system(size: 14))
                .foregroundColor(palette.inkSecondary)
                .lineSpacing(4)
            Button { dismiss() } label: {
                Text("Got it")
                    .font(.system(size: 14.5, weight: .bold))
                    .foregroundColor(palette.btnSolidInk)
                    .frame(maxWidth: .infinity)
                    .frame(height: 46)
                    .background(Capsule().fill(palette.btnSolidBg))
            }
            .buttonStyle(.plain)
            Spacer()
        }
        .padding(22)
        .background(palette.sheetBg)
        .presentationDetents([.medium])
        .presentationDragIndicator(.visible)
    }
}

struct KruzSuspendedAccountGateView: View {
    let palette: KruzPalette
    let handle: String
    let moderation: KruzAccountModerationModel
    let onSubmitAppeal: (String, @escaping (Bool, String?) -> Void) -> Void
    let onSignOut: () -> Void

    @State private var showForm = false
    @State private var message = ""
    @State private var busy = false
    @State private var errorText: String? = nil

    var body: some View {
        ZStack {
            palette.bgCanvas.ignoresSafeArea()
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 12) {
                    KruzLogoMark(size: 38)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Your account is suspended")
                            .font(.system(size: 19, weight: .heavy))
                            .foregroundColor(palette.inkPrimary)
                        Text("@\(handle)")
                            .font(.system(size: 13))
                            .foregroundColor(palette.inkMuted)
                    }
                }
                Text(moderation.banReason.isEmpty ? "Your account was suspended for violating the Kruz Rules. While suspended, you cannot post, message, or appear in feeds." : moderation.banReason)
                    .font(.system(size: 14))
                    .foregroundColor(palette.inkSecondary)
                if let appeal = moderation.latestAppeal {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(appeal.status == "rejected" ? "Appeal rejected" : (appeal.status == "under_review" ? "Appeal under review" : "Appeal pending review"))
                            .font(.system(size: 13.5, weight: .bold))
                            .foregroundColor(appeal.status == "rejected" ? palette.crimson : palette.brand)
                        if !appeal.reviewerNote.isEmpty {
                            Text(appeal.reviewerNote).font(.system(size: 12.5)).foregroundColor(palette.inkSecondary)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(12)
                    .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgCanvas))
                }
                if moderation.latestAppeal == nil || moderation.latestAppeal?.status == "rejected" {
                    if showForm {
                        TextEditor(text: $message)
                            .frame(minHeight: 96)
                            .padding(8)
                            .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgCanvas))
                            .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.borderStrong, lineWidth: 1))
                        if let err = errorText, !err.isEmpty {
                            Text(err).font(.system(size: 12.5)).foregroundColor(palette.crimson)
                        }
                        Button {
                            busy = true
                            errorText = nil
                            onSubmitAppeal(message.trimmingCharacters(in: .whitespacesAndNewlines)) { ok, err in
                                busy = false
                                if ok { showForm = false; message = "" } else { errorText = err ?? "Could not submit your appeal right now." }
                            }
                        } label: {
                            Text(busy ? "Submitting..." : "Submit appeal")
                                .font(.system(size: 14.5, weight: .bold))
                                .foregroundColor(.white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 46)
                                .background(Capsule().fill(palette.brand))
                        }
                        .disabled(busy || message.trimmingCharacters(in: .whitespacesAndNewlines).count < 10)
                        .buttonStyle(.plain)
                    } else {
                        Button { showForm = true } label: {
                            Text("Submit an appeal")
                                .font(.system(size: 14.5, weight: .bold))
                                .foregroundColor(.white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 46)
                                .background(Capsule().fill(palette.brand))
                        }
                        .buttonStyle(.plain)
                    }
                }
                Button(action: onSignOut) {
                    Text("Log out")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(maxWidth: .infinity)
                        .frame(height: 42)
                        .overlay(Capsule().stroke(palette.borderStrong, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }
            .padding(24)
            .background(RoundedRectangle(cornerRadius: 24).fill(palette.bgSubtle))
            .overlay(RoundedRectangle(cornerRadius: 24).stroke(palette.borderHairline, lineWidth: 1))
            .padding(24)
        }
    }
}
