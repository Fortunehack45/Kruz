import SwiftUI

struct SafetySuiteView: View {
    let palette: KruzPalette
    @Binding var sosActive: Bool
    @Binding var showDiscreetCover: Bool
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Emergency Hold-to-SOS (1.5s)")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                        Text("Long-press for 1.5s to alert emergency contacts with live GPS.")
                            .font(.system(size: 12.5))
                            .foregroundColor(palette.inkSecondary)

                        Button {
                            if sosActive { sosActive = false }
                        } label: {
                            Label(sosActive ? "SOS ACTIVE — Tap to Resolve" : "Hold 1.5s to Trigger SOS", systemImage: "exclamationmark.triangle.fill")
                                .font(.system(size: 14.5, weight: .heavy))
                                .foregroundColor(sosActive ? .white : palette.crimson)
                                .frame(maxWidth: .infinity)
                                .frame(height: 52)
                                .background(sosActive ? palette.crimson : palette.crimsonBg)
                                .cornerRadius(DesignTokens.radiusLg)
                        }
                        .simultaneousGesture(
                            LongPressGesture(minimumDuration: 1.5).onEnded { _ in
                                sosActive = true
                            }
                        )
                    }
                    .padding(14)
                    .background(palette.bgSubtle)
                    .cornerRadius(DesignTokens.radiusLg)

                    Button {
                        dismiss()
                        showDiscreetCover = true
                    } label: {
                        HStack {
                            Label("Quick Hide (CGPA Discreet Cover)", systemImage: "eye.slash")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                            Spacer()
                            Text("Activate")
                                .font(.system(size: 12.5, weight: .bold))
                                .foregroundColor(palette.emerald)
                        }
                        .padding(14)
                        .background(palette.bgSubtle)
                        .cornerRadius(DesignTokens.radiusLg)
                    }

                    VStack(alignment: .leading, spacing: 4) {
                        Text("NIN & .edu.ng KYC Status • Verified")
                            .font(.system(size: 13.5, weight: .bold))
                            .foregroundColor(palette.emerald)
                        Text("Salted HMAC-SHA256 only — raw ID numbers are never persisted.")
                            .font(.system(size: 12))
                            .foregroundColor(palette.inkSecondary)
                    }
                    .padding(14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.bgSubtle)
                    .cornerRadius(DesignTokens.radiusLg)
                }
                .padding(16)
            }
            .background(palette.bgCanvas)
            .navigationTitle("Safety Suite")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}
