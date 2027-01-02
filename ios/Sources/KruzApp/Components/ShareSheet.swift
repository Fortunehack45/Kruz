import SwiftUI

#if canImport(UIKit)
import UIKit

struct SystemActivityShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
#endif

/// Kruz Share Sheet: Copy Link, Send via Kruz DM, Share to Story, and Native OS Share Sheet.
struct KruzShareSheet: View {
    let palette: KruzPalette
    let title: String
    let shareURL: String
    let previewText: String
    var chats: [ChatThreadItem] = []
    var onSendToChat: ((String) -> Void)? = nil
    var onShareToStory: (() -> Void)? = nil
    var downloadLabel: String? = nil
    var onDownloadMedia: (() -> Void)? = nil
    var onToast: ((String) -> Void)? = nil
    @Environment(\.dismiss) private var dismiss
    @State private var showOsSheet = false

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(title)
                        .font(.system(size: 16, weight: .heavy))
                        .foregroundColor(palette.inkPrimary)
                    Text(previewText)
                        .font(.system(size: 13))
                        .foregroundColor(palette.inkSecondary)
                        .lineLimit(2)
                }
                .padding(14)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))

                if !chats.isEmpty, let onSendToChat {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Send in Kruz Chat")
                            .font(.system(size: 12.5, weight: .bold))
                            .foregroundColor(palette.inkMuted)
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 12) {
                                ForEach(chats.prefix(12)) { ch in
                                    Button {
                                        onSendToChat(ch.id)
                                        onToast?("Sent to \(ch.name)")
                                        dismiss()
                                    } label: {
                                        VStack(spacing: 5) {
                                            KruzAvatar(
                                                initials: ch.initials,
                                                colorHex: ch.accentHex,
                                                avatarUrl: ch.avatarUrl,
                                                size: 48,
                                                isSquare: ch.isSquareAvatar
                                            )
                                            Text(ch.name)
                                                .font(.system(size: 11.5, weight: .medium))
                                                .foregroundColor(palette.inkPrimary)
                                                .lineLimit(1)
                                        }
                                        .frame(width: 62)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                }

                VStack(spacing: 8) {
                    actionRow(icon: "link", label: "Copy link") {
                        #if canImport(UIKit)
                        UIPasteboard.general.string = shareURL
                        #endif
                        onToast?("Link copied")
                        dismiss()
                    }
                    if let onShareToStory {
                        actionRow(icon: "plus.circle", label: "Add to Story") {
                            dismiss()
                            onShareToStory()
                        }
                    }
                    if let dlLabel = downloadLabel, let onDownloadMedia {
                        actionRow(icon: "arrow.down.to.line", label: dlLabel) {
                            dismiss()
                            onDownloadMedia()
                        }
                    }
                    actionRow(icon: "square.and.arrow.up", label: "Share via...") {
                        showOsSheet = true
                    }
                }
                Spacer()
            }
            .padding(16)
            .background(palette.bgCanvas)
            .navigationTitle("Share")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
            #if canImport(UIKit)
            .sheet(isPresented: $showOsSheet) {
                SystemActivityShareSheet(items: [previewText, URL(string: shareURL) ?? shareURL])
            }
            #endif
        }
        .presentationDetents([.medium])
    }

    private func actionRow(icon: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: icon)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundColor(palette.inkPrimary)
                    .frame(width: 34, height: 34)
                    .background(Circle().fill(palette.bgCard))
                Text(label)
                    .font(.system(size: 14.5, weight: .semibold))
                    .foregroundColor(palette.inkPrimary)
                Spacer()
                Image(systemName: "chevron.right")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(palette.inkMuted)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
        }
        .buttonStyle(.plain)
    }
}
