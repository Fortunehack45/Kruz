import SwiftUI
import PhotosUI

struct ComposeThreadDraft: Identifiable {
    let id = UUID()
    var text: String = ""
    var photoData: Data? = nil
}

/// Full-Screen Multi-Mode Create Studio — per-thread-item media, aligned 40pt rail, clean header & 280-char ring.
struct ComposeView: View {
    let palette: KruzPalette
    let campus: String
    @State private var mode = "Post"
    @State private var threadItems: [ComposeThreadDraft] = [ComposeThreadDraft()]
    @State private var activeThreadIdx = 0
    @State private var squadBody = ""
    @State private var title = ""
    @State private var anonymousMask = false
    @State private var replyPolicy = "Everyone can reply"
    @State private var showReplyPolicySheet = false
    @State private var addPoll = false
    @State private var pollDays = 1
    @State private var pickerItem: PhotosPickerItem? = nil
    @Environment(\.dismiss) private var dismiss

    private var safeActiveIdx: Int { min(max(activeThreadIdx, 0), max(0, threadItems.count - 1)) }
    private var activeCount: Int { threadItems.isEmpty ? 0 : threadItems[safeActiveIdx].text.count }

    private var canSubmit: Bool {
        if mode == "Squad" { return !title.trimmingCharacters(in: .whitespaces).isEmpty }
        return threadItems.contains { !$0.text.trimmingCharacters(in: .whitespaces).isEmpty || $0.photoData != nil }
    }

    var body: some View {
        VStack(spacing: 0) {
            // Uncluttered native header
            HStack {
                Button("Cancel") { dismiss() }
                    .font(.system(size: 15))
                    .foregroundColor(palette.inkSecondary)
                Spacer()
                Text(mode == "Post" ? "New post" : (mode == "Squad" ? "New thread" : "New reel"))
                    .font(.system(size: 15.5, weight: .bold))
                    .foregroundColor(palette.inkPrimary)
                Spacer()
                HStack(spacing: 12) {
                    if mode == "Post" {
                        Text("Drafts").font(.system(size: 13.5, weight: .semibold)).foregroundColor(palette.brand)
                    }
                    Button("Post") { dismiss() }
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(canSubmit ? palette.btnSolidInk : palette.inkMuted)
                        .padding(.horizontal, 15)
                        .padding(.vertical, 6)
                        .background(canSubmit ? palette.btnSolidBg : palette.bgCard)
                        .clipShape(Capsule())
                }
            }
            .padding(.horizontal, 16)
            .frame(height: 50)

            // 3-column underline strip (Post · Reel · Squad)
            HStack(spacing: 0) {
                ForEach(["Post", "Reel", "Squad"], id: \.self) { m in
                    Button { mode = m } label: {
                        VStack(spacing: 8) {
                            Text(m)
                                .font(.system(size: 13.5, weight: mode == m ? .bold : .medium))
                                .foregroundColor(mode == m ? palette.inkPrimary : palette.inkMuted)
                            Rectangle().fill(mode == m ? palette.inkPrimary : .clear).frame(width: 36, height: 2)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.top, 8)
                    }
                    .buttonStyle(.plain)
                }
            }
            .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }

            if mode == "Reel" {
                ZStack {
                    Color(red: 0.04, green: 0.04, blue: 0.06).ignoresSafeArea()
                    VStack(spacing: 12) {
                        Spacer()
                        Image(systemName: "video.fill").font(.system(size: 30)).foregroundColor(palette.brand)
                        Text("Pick a video from your device").font(.system(size: 16, weight: .bold)).foregroundColor(.white)
                        PhotosPicker(selection: $pickerItem, matching: .videos) {
                            Text("Open Gallery").font(.system(size: 13.5, weight: .bold)).foregroundColor(.black)
                                .padding(.horizontal, 18).padding(.vertical, 9).background(Color.white).clipShape(Capsule())
                        }
                        Spacer()
                        Circle()
                            .stroke(Color.white, lineWidth: 4)
                            .frame(width: 74, height: 74)
                            .overlay(Circle().fill(palette.coral).frame(width: 58, height: 58))
                            .padding(.bottom, 30)
                    }
                }
            } else {
                ScrollView {
                    if mode == "Post" {
                        VStack(alignment: .leading, spacing: 0) {
                            ForEach(Array(threadItems.enumerated()), id: \.element.id) { idx, _ in
                                let isActive = idx == safeActiveIdx
                                HStack(alignment: .top, spacing: 12) {
                                    VStack(spacing: 6) {
                                        KruzAvatar(initials: "K", colorHex: 0x2E323B, imageName: nil, size: idx == 0 ? 40 : 34)
                                        RoundedRectangle(cornerRadius: 2)
                                            .fill(palette.borderStrong)
                                            .frame(width: 2)
                                            .frame(maxHeight: .infinity)
                                            .padding(.bottom, 4)
                                    }
                                    .frame(width: 40)

                                    VStack(alignment: .leading, spacing: 8) {
                                        HStack {
                                            Text("you")
                                                .font(.system(size: 14.5, weight: .bold))
                                                .foregroundColor(palette.inkPrimary)
                                            if threadItems.count > 1 {
                                                Text("\(idx + 1)/\(threadItems.count)")
                                                    .font(.system(size: 11, weight: .semibold))
                                                    .foregroundColor(palette.inkMuted)
                                                    .padding(.horizontal, 7)
                                                    .padding(.vertical, 2)
                                                    .background(palette.bgCard)
                                                    .clipShape(Capsule())
                                            }
                                            Spacer()
                                            if idx > 0 {
                                                Button {
                                                    threadItems.remove(at: idx)
                                                    activeThreadIdx = min(safeActiveIdx, threadItems.count - 1)
                                                } label: {
                                                    Image(systemName: "xmark")
                                                        .font(.system(size: 13, weight: .bold))
                                                        .foregroundColor(palette.inkMuted)
                                                }
                                            }
                                        }

                                        TextField(
                                            idx == 0 ? "What's happening in \(campus)?" : "Add to this thread...",
                                            text: $threadItems[idx].text,
                                            axis: .vertical
                                        )
                                        .font(.system(size: 16))
                                        .foregroundColor(palette.inkPrimary)
                                        .lineLimit(3...10)
                                        .onTapGesture { activeThreadIdx = idx }

                                        if let data = threadItems[idx].photoData, let img = UIImage(data: data) {
                                            ZStack(alignment: .topTrailing) {
                                                Image(uiImage: img).resizable().scaledToFill().frame(maxWidth: .infinity).frame(height: 190).clipShape(RoundedRectangle(cornerRadius: 14))
                                                Button {
                                                    threadItems[idx].photoData = nil
                                                } label: {
                                                    Image(systemName: "xmark")
                                                        .font(.system(size: 12, weight: .bold))
                                                        .foregroundColor(.white)
                                                        .frame(width: 26, height: 26)
                                                        .background(Color.black.opacity(0.76))
                                                        .clipShape(Circle())
                                                }
                                                .padding(8)
                                            }
                                        }
                                    }
                                    .padding(.bottom, idx < threadItems.count - 1 ? 16 : 12)
                                }
                                .opacity(threadItems.count > 1 && !isActive ? 0.58 : 1.0)
                                .contentShape(Rectangle())
                                .onTapGesture { activeThreadIdx = idx }
                            }

                            Button {
                                threadItems.append(ComposeThreadDraft())
                                activeThreadIdx = threadItems.count - 1
                            } label: {
                                HStack(spacing: 12) {
                                    KruzAvatar(initials: "K", colorHex: 0x2E323B, imageName: nil, size: 24)
                                        .opacity(0.45)
                                        .frame(width: 40)
                                    Text("Add to thread")
                                        .font(.system(size: 14, weight: .medium))
                                        .foregroundColor(palette.inkMuted)
                                    Spacer()
                                }
                                .padding(.top, 2)
                            }
                            .buttonStyle(.plain)
                        }
                        .padding(.horizontal, 16)
                        .padding(.top, 14)
                        .padding(.bottom, 24)
                    } else {
                        VStack(alignment: .leading, spacing: 14) {
                            TextField("Title", text: $title)
                                .font(.system(size: 20, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                            Toggle("Post anonymously (Mask Mode)", isOn: $anonymousMask)
                                .tint(palette.brand)
                            TextField("Body text (optional)", text: $squadBody, axis: .vertical)
                                .font(.system(size: 15.5))
                                .foregroundColor(palette.inkPrimary)
                                .lineLimit(5...12)
                        }
                        .padding(16)
                    }
                }

                // Real device PhotosPicker attaches to the ACTIVE thread item
                if mode == "Post" {
                    HStack(spacing: 10) {
                        PhotosPicker(selection: $pickerItem, matching: .any(of: [.images, .videos])) {
                            Label("Choose photo or video", systemImage: "photo.on.rectangle")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundColor(palette.brand)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 8)
                                .background(palette.bgSubtle)
                                .clipShape(Capsule())
                        }
                        Spacer()
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .onChange(of: pickerItem) { item in
                        Task {
                            if let data = try? await item?.loadTransferable(type: Data.self) {
                                await MainActor.run { threadItems[safeActiveIdx].photoData = data }
                            }
                        }
                    }
                }

                // Single X-style borderless "Who can reply?" trigger
                if mode == "Post" {
                    Button { showReplyPolicySheet = true } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "globe")
                            Text(replyPolicy)
                                .font(.system(size: 13.5, weight: .bold))
                            Spacer()
                        }
                        .foregroundColor(palette.brand)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 8)
                    }
                    .buttonStyle(.plain)
                }

                // Bottom toolbar + circular 280-char progress ring (tracks active thread item)
                HStack(spacing: 18) {
                    Image(systemName: "photo").foregroundColor(palette.inkSecondary)
                    Button { addPoll.toggle() } label: {
                        Image(systemName: "chart.bar.xaxis").foregroundColor(addPoll ? palette.brand : palette.inkSecondary)
                    }
                    Image(systemName: "mappin.and.ellipse").foregroundColor(palette.inkSecondary)
                    Image(systemName: "calendar").foregroundColor(palette.inkSecondary)
                    Image(systemName: "at").foregroundColor(palette.inkSecondary)
                    Image(systemName: "number").foregroundColor(palette.inkSecondary)
                    Spacer()
                    let ratio = min(1.0, Double(activeCount) / 280.0)
                    ZStack {
                        Circle().stroke(palette.borderStrong, lineWidth: 2)
                        Circle()
                            .trim(from: 0, to: ratio)
                            .stroke(activeCount > 260 ? palette.coral : palette.brand, lineWidth: 2)
                            .rotationEffect(.degrees(-90))
                    }
                    .frame(width: 22, height: 22)
                }
                .font(.system(size: 18))
                .padding(.horizontal, 16)
                .frame(height: 44)
                .overlay(alignment: .top) { Rectangle().fill(palette.borderHairline).frame(height: 1) }
            }
        }
        .background(palette.bgCanvas)
        .confirmationDialog("Who can reply?", isPresented: $showReplyPolicySheet, titleVisibility: .visible) {
            Button("Everyone") { replyPolicy = "Everyone can reply" }
            Button("Accounts you follow") { replyPolicy = "Accounts you follow can reply" }
            Button("Verified accounts") { replyPolicy = "Only verified accounts can reply" }
            Button("Only accounts you mention") { replyPolicy = "Only accounts you mention can reply" }
            Button("Cancel", role: .cancel) {}
        }
    }
}
