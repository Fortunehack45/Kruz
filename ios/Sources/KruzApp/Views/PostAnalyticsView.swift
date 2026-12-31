import SwiftUI

/// X-style owner-only Post activity sheet backed by `fetch_post_analytics`.
struct PostAnalyticsView: View {
    let palette: KruzPalette
    let postId: String
    var onOpenPost: ((String, String) -> Void)? = nil
    @Environment(\.dismiss) private var dismiss

    @State private var loading = true
    @State private var errorMessage: String? = nil
    @State private var data: PostAnalyticsModel? = nil
    @State private var activeInfoTitle: String? = nil
    @State private var activeInfoText: String? = nil

    var body: some View {
        NavigationStack {
            ScrollView {
                if loading {
                    VStack(spacing: 14) {
                        ProgressView()
                            .tint(palette.brand)
                        Text("Loading post activity…")
                            .font(.system(size: 13.5))
                            .foregroundColor(palette.inkMuted)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.top, 80)
                } else if let model = data {
                    analyticsBody(model)
                } else {
                    VStack(spacing: 12) {
                        KruzViewsBarsIcon(size: 30, color: palette.inkMuted)
                        Text("Post activity unavailable")
                            .font(.system(size: 17, weight: .heavy))
                            .foregroundColor(palette.inkPrimary)
                        Text(errorMessage ?? "Post activity is only available to the author of this post.")
                            .font(.system(size: 13.5))
                            .foregroundColor(palette.inkSecondary)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 28)
                        Button("Retry") { Task { await load() } }
                            .font(.system(size: 13.5, weight: .bold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 20)
                            .padding(.vertical, 9)
                            .background(Capsule().fill(palette.brand))
                            .padding(.top, 4)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.top, 70)
                }
            }
            .background(palette.bgCanvas)
            .navigationTitle("Post activity")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                        .fontWeight(.bold)
                        .foregroundColor(palette.brand)
                }
            }
            .alert(activeInfoTitle ?? "", isPresented: Binding(
                get: { activeInfoTitle != nil },
                set: { if !$0 { activeInfoTitle = nil; activeInfoText = nil } }
            )) {
                Button("Got it", role: .cancel) { activeInfoTitle = nil; activeInfoText = nil }
            } message: {
                Text(activeInfoText ?? "")
            }
            .task(id: postId) {
                await load()
            }
        }
    }

    private func analyticsBody(_ model: PostAnalyticsModel) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            if model.kind.lowercased() == "reel" {
                ZStack(alignment: .bottomLeading) {
                    Color(hex: 0x141418)
                    if let mUrl = model.mediaUrl, !mUrl.isEmpty, let u = URL(string: mUrl) {
                        AsyncImage(url: u) { img in
                            img.resizable().scaledToFill()
                        } placeholder: { Color(hex: 0x141418) }
                    }
                    LinearGradient(colors: [.black.opacity(0.28), .clear, .black.opacity(0.84)], startPoint: .top, endPoint: .bottom)
                    VStack {
                        HStack {
                            Text("REEL")
                                .font(.system(size: 10, weight: .heavy))
                                .foregroundColor(.white)
                                .padding(.horizontal, 8).padding(.vertical, 3)
                                .background(Capsule().fill(Color.black.opacity(0.68)))
                            Spacer()
                        }
                        Spacer()
                    }
                    .padding(12)
                    VStack(alignment: .leading, spacing: 6) {
                        HStack(spacing: 7) {
                            KruzAvatar(
                                initials: KruzSupabaseDataService.initials(from: model.author.displayName),
                                colorHex: 0x2E323B,
                                avatarUrl: model.author.avatarUrl,
                                size: 28,
                                isSquare: model.author.isSquare
                            )
                            Text(model.author.displayName.isEmpty ? model.author.handle : model.author.displayName)
                                .font(.system(size: 13.5, weight: .bold)).foregroundColor(.white)
                            if model.author.isVerified {
                                KruzVerifiedBadge(size: 12, isOrg: model.author.isOrg, isGov: model.author.isGov, palette: palette)
                            }
                            Text("@\(model.author.handle)").font(.system(size: 11.5)).foregroundColor(.white.opacity(0.78))
                        }
                        if !model.body.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                            Text(model.body).font(.system(size: 13)).foregroundColor(.white.opacity(0.95)).lineLimit(2)
                        }
                        Label(model.soundTitle ?? "Original audio", systemImage: "music.note")
                            .font(.system(size: 11, weight: .semibold)).foregroundColor(.white)
                            .padding(.horizontal, 9).padding(.vertical, 4)
                            .background(Capsule().fill(Color.black.opacity(0.6)))
                    }
                    .padding(14)
                }
                .frame(maxWidth: .infinity)
                .frame(height: 220)
                .clipShape(RoundedRectangle(cornerRadius: 18))
                .overlay(RoundedRectangle(cornerRadius: 18).stroke(Color.white.opacity(0.08), lineWidth: 1))
            } else if model.kind.lowercased() == "squad" {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(spacing: 8) {
                        let slug = model.communitySlug ?? "k/general"
                        KruzAvatar(initials: String(slug.replacingOccurrences(of: "k/", with: "").prefix(2)).uppercased(), colorHex: 0x2C2C32, avatarUrl: model.communityIconUrl, size: 24)
                        Text("\(slug)\(shortDate(model.publishedAt.isEmpty ? model.createdAt : model.publishedAt))")
                            .font(.system(size: 12.5, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                        Spacer()
                    }
                    HStack(spacing: 6) {
                        if !model.anonymousMask {
                            KruzAvatar(
                                initials: KruzSupabaseDataService.initials(from: model.author.displayName),
                                colorHex: 0x2E323B,
                                avatarUrl: model.author.avatarUrl,
                                size: 18,
                                isSquare: model.author.isSquare
                            )
                        }
                        Text("u/\(model.anonymousMask ? "Anonymous" : model.author.handle)")
                            .font(.system(size: 12.5, weight: .semibold))
                            .foregroundColor(palette.inkSecondary)
                        if !model.anonymousMask && model.author.isVerified {
                            KruzVerifiedBadge(size: 12, isOrg: model.author.isOrg, isGov: model.author.isGov, palette: palette)
                        }
                        if let flair = model.flair, !flair.isEmpty {
                            Text(flair)
                                .font(.system(size: 10.5, weight: .bold))
                                .foregroundColor(palette.inkSecondary)
                                .padding(.horizontal, 8).padding(.vertical, 2)
                                .background(Capsule().fill(palette.bgCard))
                        }
                    }
                    if let title = model.title, !title.isEmpty {
                        Text(title).font(.system(size: 16, weight: .bold)).foregroundColor(palette.inkPrimary)
                    }
                    if !model.body.isEmpty {
                        Text(model.body).font(.system(size: 13.5)).foregroundColor(palette.inkSecondary).lineLimit(3)
                    }
                    if let mUrl = model.mediaUrl, !mUrl.isEmpty {
                        KruzMediaFrame(imageName: nil, urlString: mUrl, isVideo: false)
                    }
                }
                .padding(14)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(RoundedRectangle(cornerRadius: 18).fill(palette.bgSubtle))
                .overlay(RoundedRectangle(cornerRadius: 18).stroke(palette.borderHairline, lineWidth: 1))
            } else {
                VStack(alignment: .leading, spacing: 10) {
                    HStack(spacing: 10) {
                        KruzAvatar(
                            initials: KruzSupabaseDataService.initials(from: model.author.displayName),
                            colorHex: 0x2E323B,
                            avatarUrl: model.author.avatarUrl,
                            size: 38,
                            isSquare: model.author.isSquare
                        )
                        VStack(alignment: .leading, spacing: 1) {
                            HStack(spacing: 4) {
                                Text(model.author.displayName.isEmpty ? model.author.handle : model.author.displayName)
                                    .font(.system(size: 14.5, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                                if model.author.isVerified {
                                    KruzVerifiedBadge(size: 13, isOrg: model.author.isOrg, isGov: model.author.isGov, palette: palette)
                                }
                            }
                            Text("@\(model.author.handle)\(shortDate(model.publishedAt.isEmpty ? model.createdAt : model.publishedAt))")
                                .font(.system(size: 12.5))
                                .foregroundColor(palette.inkMuted)
                        }
                        Spacer()
                    }
                    if !model.body.isEmpty {
                        Text(model.body)
                            .font(.system(size: 14.5))
                            .foregroundColor(palette.inkPrimary)
                            .lineLimit(4)
                    }
                    if let mUrl = model.mediaUrl, !mUrl.isEmpty {
                        KruzMediaFrame(imageName: nil, urlString: mUrl, isVideo: false)
                    }
                }
                .padding(16)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(RoundedRectangle(cornerRadius: 20).fill(palette.bgSubtle))
                .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.borderHairline, lineWidth: 1))
            }

            HStack(spacing: 0) {
                summaryChip(icon: model.kind == "squad" ? "arrowshape.up.fill" : "heart", value: model.kind == "squad" ? model.score : model.likes, label: model.kind == "squad" ? "Score" : "Likes")
                Divider().frame(height: 28).overlay(palette.borderHairline)
                summaryChip(icon: "arrow.2.squarepath", value: model.reposts + model.quotes, label: "Reposts")
                Divider().frame(height: 28).overlay(palette.borderHairline)
                summaryChip(icon: "bubble.left", value: model.replies, label: "Replies")
                Divider().frame(height: 28).overlay(palette.borderHairline)
                summaryChip(icon: "bookmark", value: model.bookmarks, label: "Saved")
            }
            .padding(.vertical, 12)
            .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.borderHairline, lineWidth: 1))

            // Hero Impressions card
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 6) {
                    Text("Impressions")
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(palette.inkSecondary)
                    Button {
                        activeInfoTitle = "Impressions"
                        activeInfoText = "Unique non-author accounts who viewed this post on Kruz. Matches the views counter shown on the post card."
                    } label: {
                        Image(systemName: "info.circle")
                            .font(.system(size: 13))
                            .foregroundColor(palette.inkMuted)
                    }
                    .buttonStyle(.plain)
                }
                Text(fmtNum(model.impressions))
                    .font(.system(size: 36, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.borderHairline, lineWidth: 1))

            LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
                kpiTile("Engagements", fmtNum(model.engagements), info: "Total interactions including likes, replies, reposts, quotes, bookmarks, detail expands, profile visits, and link clicks.")
                kpiTile("Engagement rate", String(format: "%.1f%%", model.engagementRate), info: "Engagements divided by unique impressions.")
                kpiTile("Detail expands", fmtNum(model.detailExpands), info: "Times people opened this post to view the full thread.")
                kpiTile("Profile visits", fmtNum(model.profileVisits), info: "Times people tapped your profile directly from this post.")
                kpiTile("Link clicks", fmtNum(model.linkClicks), info: "Times people opened an external link inside this post.")
                kpiTile("New followers", fmtNum(model.newFollowers), info: "Accounts that followed you directly after viewing this post.")
            }

            if model.series.count >= 2 {
                VStack(alignment: .leading, spacing: 10) {
                    Text("7-day views")
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                    let maxV = max(1, model.series.map { max($0.views, $0.impressions) }.max() ?? 1)
                    HStack(alignment: .bottom, spacing: 8) {
                        ForEach(model.series) { pt in
                            let val = max(pt.views, pt.impressions)
                            VStack(spacing: 4) {
                                RoundedRectangle(cornerRadius: 4)
                                    .fill(val > 0 ? palette.brand : palette.bgCard)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: max(4, CGFloat(val) / CGFloat(maxV) * 86))
                                Text(pt.label)
                                    .font(.system(size: 10))
                                    .foregroundColor(palette.inkMuted)
                                    .lineLimit(1)
                            }
                        }
                    }
                    .frame(height: 112, alignment: .bottom)
                }
                .padding(14)
                .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.borderHairline, lineWidth: 1))
            }

            if let onOpenPost {
                Button {
                    dismiss()
                    onOpenPost(model.postId, model.kind)
                } label: {
                    Text("Open post")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(palette.btnSolidInk)
                        .frame(maxWidth: .infinity)
                        .frame(height: 44)
                        .background(Capsule().fill(palette.btnSolidBg))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(16)
    }

    private func summaryChip(icon: String, value: Int, label: String) -> some View {
        VStack(spacing: 4) {
            Image(systemName: icon)
                .font(.system(size: 14, weight: .semibold))
                .foregroundColor(palette.inkSecondary)
            Text(fmtNum(value))
                .font(.system(size: 14.5, weight: .heavy))
                .foregroundColor(palette.inkPrimary)
            Text(label)
                .font(.system(size: 10.5))
                .foregroundColor(palette.inkMuted)
        }
        .frame(maxWidth: .infinity)
    }

    private func kpiTile(_ title: String, _ value: String, info: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 4) {
                Text(title)
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(palette.inkSecondary)
                    .lineLimit(1)
                Button {
                    activeInfoTitle = title
                    activeInfoText = info
                } label: {
                    Image(systemName: "info.circle")
                        .font(.system(size: 11.5))
                        .foregroundColor(palette.inkMuted)
                }
                .buttonStyle(.plain)
            }
            Text(value)
                .font(.system(size: 22, weight: .heavy))
                .foregroundColor(palette.inkPrimary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.borderHairline, lineWidth: 1))
    }

    private func fmtNum(_ n: Int) -> String {
        let clamped = max(0, n)
        let nf = NumberFormatter()
        nf.numberStyle = .decimal
        return nf.string(from: NSNumber(value: clamped)) ?? "\(clamped)"
    }

    private func shortDate(_ iso: String) -> String {
        guard !iso.isEmpty else { return "" }
        let df = ISO8601DateFormatter()
        df.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let parsed = df.date(from: iso) ?? ISO8601DateFormatter().date(from: iso)
        guard let date = parsed else { return "" }
        let out = DateFormatter()
        out.dateFormat = "MMM d"
        return " · \(out.string(from: date))"
    }

    private func load() async {
        loading = true
        defer { loading = false }
        guard let raw = await KruzBackendClient.shared.fetchPostAnalytics(postId: postId) else {
            errorMessage = "Post activity is only available to the author of this post."
            return
        }
        if let parsed = KruzSupabaseDataService.parsePostAnalytics(raw) {
            data = parsed
        } else {
            errorMessage = (raw["error"] as? String) ?? "Could not load analytics for this post."
        }
    }
}
