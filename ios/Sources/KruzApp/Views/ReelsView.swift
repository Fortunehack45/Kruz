import SwiftUI

struct ReelsView: View {
    let palette: KruzPalette
    @Binding var reels: [ReelCardItem]
    let dataSaver: Bool
    @State private var commentReelIndex: Int? = nil
    @State private var expandedReplies: Set<String> = []
    @State private var likedComments: Set<String> = []
    @State private var repostedNotes: [String: String] = [:]
    @State private var noteSheetReelId: String? = nil
    @State private var shareReelId: String? = nil
    @State private var noteDraft = ""
    @State private var commentDraft = ""
    @State private var feedTab = 1
    @State private var followedReels: Set<String> = []
    @State private var followStage: [String: String] = [:]

    private let quickEmojis = ["😂", "❤️", "🔥", "😭", "💀", "👏", "😍"]

    private func fmt(_ n: Int) -> String {
        if n >= 1000 {
            let v = Double(n) / 1000.0
            let s = String(format: "%.1f", v)
            return s.hasSuffix(".0") ? "\(Int(v))K" : "\(s)K"
        }
        return "\(n)"
    }

    var body: some View {
        ZStack {
            TabView {
                ForEach($reels.indices, id: \.self) { idx in
                    let reel = reels[idx]
                    ZStack(alignment: .bottomLeading) {
                        if reel.isLivePk {
                            VStack(spacing: 0) {
                                HStack(spacing: 2) {
                                    Group {
                                        if let pImg = reel.posterImage { KruzBannerImage(name: pImg) } else { Color(red: 0.08, green: 0.08, blue: 0.10) }
                                    }
                                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                                        .clipped()
                                    Group {
                                        if let oImg = reel.opponentPosterImage { KruzBannerImage(name: oImg) } else { Color(red: 0.11, green: 0.11, blue: 0.14) }
                                    }
                                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                                        .clipped()
                                }
                            }
                            .ignoresSafeArea()
                        } else if let poster = reel.posterImage {
                            KruzBannerImage(name: poster)
                                .ignoresSafeArea()
                        } else {
                            Color(hex: reel.backdropHex)
                        }

                        LinearGradient(
                            colors: [.black.opacity(0.42), .clear, .black.opacity(0.78)],
                            startPoint: .top, endPoint: .bottom
                        )
                        .ignoresSafeArea()

                        if reel.isLivePk {
                            VStack {
                                let total = max(1, reel.hostScore + reel.opponentScore)
                                let ratio = CGFloat(reel.hostScore) / CGFloat(total)
                                GeometryReader { geo in
                                    HStack(spacing: 0) {
                                        Rectangle().fill(palette.coral).frame(width: geo.size.width * ratio)
                                        Rectangle().fill(palette.brand)
                                    }
                                }
                                .frame(height: 6)
                                .clipShape(Capsule())
                                .padding(.horizontal, 16)
                                .padding(.top, 56)
                                HStack {
                                    Text("\(reel.campus) · \(fmt(reel.hostScore))")
                                        .font(.system(size: 11.5, weight: .bold)).foregroundColor(.white)
                                    Spacer()
                                    Text("\(reel.opponentCampus) · \(fmt(reel.opponentScore))")
                                        .font(.system(size: 11.5, weight: .bold)).foregroundColor(.white)
                                }
                                .padding(.horizontal, 16)
                                Spacer()
                            }
                        }

                        // Bottom info
                        VStack(alignment: .leading, spacing: 6) {
                            if let myNote = repostedNotes[reel.id] {
                                Button {
                                    noteDraft = myNote
                                    noteSheetReelId = reel.id
                                } label: {
                                    HStack(spacing: 6) {
                                        Image(systemName: "arrow.2.squarepath")
                                            .font(.system(size: 10, weight: .bold))
                                            .foregroundColor(Color(hex: 0x0C0C0E))
                                            .frame(width: 17, height: 17)
                                            .background(Circle().fill(Color(hex: 0xF5B82E)))
                                        if myNote.isEmpty {
                                            Text("You reposted")
                                                .font(.system(size: 11.5, weight: .semibold))
                                                .foregroundColor(.white)
                                            Text("· Add a thought")
                                                .font(.system(size: 11.5, weight: .bold))
                                                .foregroundColor(Color(hex: 0xF5B82E))
                                        } else {
                                            Text(myNote)
                                                .font(.system(size: 12.5, weight: .semibold))
                                                .foregroundColor(.white)
                                                .lineLimit(2)
                                            Image(systemName: "pencil")
                                                .font(.system(size: 10, weight: .bold))
                                                .foregroundColor(Color(hex: 0xF5B82E).opacity(0.8))
                                        }
                                    }
                                    .padding(.horizontal, 9)
                                    .padding(.vertical, 5)
                                    .background(RoundedRectangle(cornerRadius: 18).fill(Color(hex: 0x121216).opacity(0.84)))
                                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(myNote.isEmpty ? Color.white.opacity(0.2) : Color(hex: 0xF5B82E).opacity(0.35), lineWidth: 1))
                                }
                                .buttonStyle(.plain)
                            }
                            Text("@\(reel.creatorHandle)")
                                .font(.system(size: 15, weight: .bold))
                                .foregroundColor(.white)
                            Text(reel.caption)
                                .font(.system(size: 13.5))
                                .foregroundColor(.white.opacity(0.94))
                            Label(reel.soundTitle, systemImage: "music.note")
                                .font(.system(size: 12))
                                .foregroundColor(.white.opacity(0.88))
                        }
                        .padding(.leading, 16)
                        .padding(.trailing, 78)
                        .padding(.bottom, 26)

                        // Solid white right action rail with creator photo avatar + follow badge
                        VStack(spacing: 16) {
                            Button {
                                if followedReels.contains(reel.id) {
                                    followedReels.remove(reel.id)
                                    followStage[reel.id] = "plus"
                                } else {
                                    followedReels.insert(reel.id)
                                    withAnimation(.easeInOut(duration: 0.26)) {
                                        followStage[reel.id] = "confirming"
                                    }
                                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.88) {
                                        withAnimation(.easeInOut(duration: 0.22)) {
                                            followStage[reel.id] = "gone"
                                        }
                                    }
                                }
                            } label: {
                                ZStack(alignment: .bottom) {
                                    KruzAvatar(
                                        initials: String(reel.creatorHandle.prefix(2)).uppercased(),
                                        colorHex: 0x3730A3,
                                        imageName: reel.avatarImage,
                                        size: 44
                                    )
                                    .overlay(Circle().stroke(Color.white, lineWidth: 1.5))
                                    let st = followStage[reel.id] ?? "plus"
                                    if st != "gone" {
                                        let isConfirming = st == "confirming"
                                        Image(systemName: isConfirming ? "checkmark" : "plus")
                                            .font(.system(size: 9.5, weight: .bold))
                                            .foregroundColor(isConfirming ? palette.brand : .white)
                                            .frame(width: 19, height: 19)
                                            .background(isConfirming ? Color.white : palette.brand)
                                            .clipShape(Circle())
                                            .overlay(Circle().stroke(Color.black, lineWidth: 1.5))
                                            .rotationEffect(.degrees(isConfirming ? 360 : 0))
                                            .scaleEffect(isConfirming ? 1.08 : 1.0)
                                            .offset(y: 7)
                                    }
                                }
                            }
                            .buttonStyle(.plain)
                            .padding(.bottom, 6)

                            Button {
                                reels[idx].liked.toggle()
                                reels[idx].likes += reels[idx].liked ? 1 : -1
                            } label: {
                                VStack(spacing: 3) {
                                    Image(systemName: "heart.fill")
                                        .font(.system(size: 28))
                                        .foregroundColor(reel.liked ? palette.coral : .white)
                                    Text(fmt(reel.likes)).font(.system(size: 11.5, weight: .semibold)).foregroundColor(.white)
                                }
                            }
                            Button { commentReelIndex = idx } label: {
                                VStack(spacing: 3) {
                                    Image(systemName: "ellipsis.bubble.fill")
                                        .font(.system(size: 26))
                                        .foregroundColor(.white)
                                    Text(fmt(reel.commentCount > 0 ? reel.commentCount : reel.comments.count))
                                        .font(.system(size: 11.5, weight: .semibold)).foregroundColor(.white)
                                }
                            }
                            VStack(spacing: 3) {
                                Image(systemName: "gift.fill").font(.system(size: 25)).foregroundColor(.white)
                                Text("Gift").font(.system(size: 11.5, weight: .semibold)).foregroundColor(.white)
                            }
                            Button { shareReelId = reel.id } label: {
                                VStack(spacing: 3) {
                                    Image(systemName: "arrowshape.turn.up.right.fill")
                                        .font(.system(size: 24))
                                        .foregroundColor(repostedNotes[reel.id] != nil ? Color(hex: 0xF5B82E) : .white)
                                    Text(fmt(reel.shares + (repostedNotes[reel.id] != nil ? 1 : 0)))
                                        .font(.system(size: 11.5, weight: .semibold))
                                        .foregroundColor(.white)
                                }
                            }
                            .buttonStyle(.plain)
                        }
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                        .padding(.trailing, 14)
                        .padding(.bottom, 26)

                        // Progress bar track
                        VStack {
                            Spacer()
                            GeometryReader { geo in
                                ZStack(alignment: .leading) {
                                    Rectangle().fill(Color.white.opacity(0.25))
                                    Rectangle().fill(Color.white).frame(width: geo.size.width * 0.42)
                                }
                            }
                            .frame(height: 2)
                        }
                    }
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))

            // Top floating tabs
            VStack {
                HStack(spacing: 22) {
                    ForEach(["Following", "For You", "Live"].indices, id: \.self) { i in
                        Button { feedTab = i } label: {
                            VStack(spacing: 4) {
                                Text(["Following", "For You", "Live"][i])
                                    .font(.system(size: 15, weight: feedTab == i ? .bold : .semibold))
                                    .foregroundColor(feedTab == i ? .white : .white.opacity(0.68))
                                Rectangle().fill(feedTab == i ? .white : .clear).frame(width: 22, height: 2)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.top, 14)
                Spacer()
            }

            // Solid Opaque 68% TikTok Comment Bottom Sheet
            if let rIdx = commentReelIndex {
                GeometryReader { geo in
                    ZStack(alignment: .bottom) {
                        Color.black.opacity(0.38)
                            .onTapGesture { commentReelIndex = nil }

                        VStack(spacing: 0) {
                            ZStack {
                                Text("\(max(reels[rIdx].commentCount, reels[rIdx].comments.count)) comments")
                                    .font(.system(size: 13.5, weight: .bold))
                                    .foregroundColor(palette.inkPrimary)
                                HStack {
                                    Spacer()
                                    Button { commentReelIndex = nil } label: {
                                        Image(systemName: "xmark")
                                            .font(.system(size: 15, weight: .bold))
                                            .foregroundColor(palette.inkPrimary)
                                            .frame(width: 32, height: 32)
                                    }
                                }
                            }
                            .padding(.horizontal, 10)
                            .frame(height: 44)
                            .overlay(alignment: .bottom) { Rectangle().fill(palette.borderHairline).frame(height: 1) }

                            ScrollView {
                                LazyVStack(alignment: .leading, spacing: 14) {
                                    ForEach(reels[rIdx].comments) { c in
                                        commentRow(c, isReply: false)
                                        if expandedReplies.contains(c.id) {
                                            ForEach(c.replies) { r in
                                                commentRow(r, isReply: true)
                                                    .padding(.leading, 44)
                                            }
                                        }
                                    }
                                }
                                .padding(14)
                            }

                            VStack(spacing: 8) {
                                HStack {
                                    ForEach(quickEmojis, id: \.self) { em in
                                        Button { commentDraft.append(em) } label: {
                                            Text(em).font(.system(size: 20))
                                        }
                                        .frame(maxWidth: .infinity)
                                    }
                                }
                                HStack(spacing: 8) {
                                    KruzAvatar(initials: "K", colorHex: 0x2E323B, imageName: nil, size: 30)
                                    HStack {
                                        TextField("Add comment...", text: $commentDraft)
                                            .font(.system(size: 13.5))
                                        Button {
                                            let trimmed = commentDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                                            guard !trimmed.isEmpty else { return }
                                            reels[rIdx].comments.append(
                                                ReelCommentItem(id: UUID().uuidString, user: "you", initials: "K", avatarImage: nil, accentHex: 0x2E323B, text: trimmed, timeAgo: "now", likes: 0)
                                            )
                                            reels[rIdx].commentCount += 1
                                            commentDraft = ""
                                        } label: {
                                            let isEmpty = commentDraft.trimmingCharacters(in: .whitespaces).isEmpty
                                            Image(systemName: "arrow.up")
                                                .font(.system(size: 14, weight: .bold))
                                                .foregroundColor(isEmpty ? palette.inkMuted : .white)
                                                .frame(width: 30, height: 30)
                                                .background(isEmpty ? palette.borderStrong : palette.coral)
                                                .clipShape(Circle())
                                        }
                                    }
                                    .padding(.leading, 14)
                                    .padding(.trailing, 4)
                                    .frame(height: 38)
                                    .background(palette.bgSubtle)
                                    .clipShape(Capsule())
                                }
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 10)
                            .overlay(alignment: .top) { Rectangle().fill(palette.borderHairline).frame(height: 1) }
                        }
                        .frame(height: geo.size.height * 0.68)
                        .background(palette.sheetBg)
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                    }
                }
            }
        }
        .confirmationDialog("Share reel", isPresented: Binding(
            get: { shareReelId != nil },
            set: { if !$0 { shareReelId = nil } }
        )) {
            if let sid = shareReelId {
                let isRep = repostedNotes[sid] != nil
                Button(isRep ? "Remove repost" : "Repost & add thought") {
                    if isRep {
                        repostedNotes.removeValue(forKey: sid)
                    } else {
                        repostedNotes[sid] = ""
                        noteDraft = ""
                        noteSheetReelId = sid
                    }
                }
                Button("Copy link") {}
                Button("Add to Story") {}
                Button("Save") {}
                Button("Cancel", role: .cancel) {}
            }
        }
        .sheet(isPresented: Binding(
            get: { noteSheetReelId != nil },
            set: { if !$0 { noteSheetReelId = nil } }
        )) {
            if let nid = noteSheetReelId {
                VStack(alignment: .leading, spacing: 14) {
                    Text(repostedNotes[nid]?.isEmpty == false ? "Edit thought" : "Add a thought")
                        .font(.system(size: 17, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                    TextField("Say something about this reel...", text: $noteDraft)
                        .padding(12)
                        .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgCard))
                        .foregroundColor(palette.inkPrimary)
                    HStack {
                        Button("Remove repost", role: .destructive) {
                            repostedNotes.removeValue(forKey: nid)
                            noteSheetReelId = nil
                        }
                        Spacer()
                        Button("Post note") {
                            repostedNotes[nid] = String(noteDraft.trimmingCharacters(in: .whitespaces).prefix(80))
                            noteSheetReelId = nil
                        }
                        .fontWeight(.bold)
                        .foregroundColor(.white)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 9)
                        .background(Capsule().fill(palette.brand))
                    }
                    Spacer()
                }
                .padding(20)
                .background(palette.sheetBg.ignoresSafeArea())
                .presentationDetents([.height(230)])
            }
        }
    }

    private func commentRow(_ c: ReelCommentItem, isReply: Bool) -> some View {
        let isLiked = likedComments.contains(c.id)
        return HStack(alignment: .top, spacing: 10) {
            KruzAvatar(initials: c.initials, colorHex: c.accentHex, imageName: c.avatarImage, size: isReply ? 26 : 34)

            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 4) {
                    Text(c.user).font(.system(size: 12.5, weight: .semibold)).foregroundColor(palette.inkSecondary)
                    if c.verified {
                        Image(systemName: "checkmark.seal.fill")
                            .font(.system(size: 11.5))
                            .foregroundColor(c.isOrg ? Color(hex: 0xFF4F04) : c.isGov ? Color(hex: 0x9E8278) : palette.brand)
                    }
                    if let org = c.affiliatedOrg, !org.isEmpty {
                        KruzAffiliateBadge(orgName: org, avatarUrl: c.affiliatedOrgAvatarUrl, size: 12, palette: palette)
                    }
                    if c.isCreator {
                        Text("· Creator").font(.system(size: 11, weight: .semibold)).foregroundColor(palette.coral)
                    }
                }
                Text(c.text).font(.system(size: 14)).foregroundColor(palette.inkPrimary)
                HStack(spacing: 12) {
                    Text(c.timeAgo).foregroundColor(palette.inkMuted)
                    Text("Reply").fontWeight(.semibold).foregroundColor(palette.inkSecondary)
                    if c.likedByCreator {
                        Text("Liked by creator").fontWeight(.semibold).foregroundColor(palette.coral)
                    }
                    Button("Delete") {
                        Task {
                            _ = await KruzBackendClient.shared.deleteOwnCommentAny(commentId: c.id)
                        }
                    }
                    .fontWeight(.semibold)
                    .foregroundColor(palette.inkMuted)
                    .opacity(KruzBackendClient.shared.isSignedIn ? 1 : 0)
                    .disabled(!KruzBackendClient.shared.isSignedIn)
                }
                .font(.system(size: 12))

                if !isReply && !c.replies.isEmpty {
                    Button {
                        if expandedReplies.contains(c.id) { expandedReplies.remove(c.id) } else { expandedReplies.insert(c.id) }
                    } label: {
                        HStack(spacing: 6) {
                            Rectangle().fill(palette.borderStrong).frame(width: 18, height: 1)
                            Text(expandedReplies.contains(c.id) ? "Hide replies" : "View \(c.replies.count) replies")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(palette.inkSecondary)
                        }
                        .padding(.top, 4)
                    }
                    .buttonStyle(.plain)
                }
            }
            Spacer()
            Button {
                if isLiked { likedComments.remove(c.id) } else { likedComments.insert(c.id) }
            } label: {
                VStack(spacing: 2) {
                    Image(systemName: isLiked ? "heart.fill" : "heart")
                        .font(.system(size: isReply ? 14 : 16))
                        .foregroundColor(isLiked ? palette.coral : palette.inkMuted)
                    Text(fmt(c.likes + (isLiked ? 1 : 0)))
                        .font(.system(size: 11.5))
                        .foregroundColor(isLiked ? palette.coral : palette.inkMuted)
                }
            }
            .buttonStyle(.plain)
        }
    }
}
