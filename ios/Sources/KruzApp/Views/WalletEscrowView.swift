import SwiftUI

struct WalletEscrowView: View {
    let palette: KruzPalette
    @Binding var balanceNgn: Int
    @Binding var deals: [EscrowDealItem]
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("NGN BALANCE")
                                .font(.system(size: 11, weight: .bold))
                                .foregroundColor(palette.inkMuted)
                            Text("₦\(balanceNgn.formatted())")
                                .font(.system(size: 24, weight: .heavy))
                                .foregroundColor(palette.inkPrimary)
                        }
                        Spacer()
                        Button("+ ₦25k Demo") {
                            balanceNgn += 25000
                        }
                        .font(.system(size: 12.5, weight: .bold))
                        .foregroundColor(.white)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(palette.emerald)
                        .cornerRadius(DesignTokens.radiusLg)
                    }
                    .padding(14)
                    .background(palette.bgSubtle)
                    .cornerRadius(DesignTokens.radiusLg)

                    ForEach($deals) { $deal in
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(deal.title)
                                        .font(.system(size: 14, weight: .bold))
                                        .foregroundColor(palette.inkPrimary)
                                    Text("@\(deal.counterparty) · \(deal.campus)")
                                        .font(.system(size: 12))
                                        .foregroundColor(palette.inkMuted)
                                }
                                Spacer()
                                Text(deal.status.capitalized)
                                    .font(.system(size: 11, weight: .bold))
                                    .foregroundColor(palette.emerald)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 4)
                                    .background(palette.emeraldBg)
                                    .clipShape(Capsule())
                            }
                            Text("₦\(deal.amountNgn.formatted())")
                                .font(.system(size: 15, weight: .heavy))
                                .foregroundColor(palette.emerald)
                        }
                        .padding(14)
                        .background(palette.bgSubtle)
                        .cornerRadius(DesignTokens.radiusLg)
                    }
                }
                .padding(16)
            }
            .background(palette.bgCanvas)
            .navigationTitle("Wallet & Escrow")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}
