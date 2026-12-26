import SwiftUI

/// Kruz Breathe Chat & Messaging UI — primarily Kruz's rounded card-based style
/// with subtle Discord touches (hub pill switcher, reaction pills, reply quotes).
struct ChatHubView: View {
    let palette: KruzPalette
    @Binding var threads: [ChatThreadItem]
    var onOpenProfile: ((String, String) -> Void)? = nil
    var onThreadOpenChange: ((Bool) -> Void)? = nil
    @State private var selectedHub = "dm"
    @State private var filter = "All"
    @State private var query = ""
    @State private var openThreadId: String? = nil
    @State private var showRoomInfo = false
    @State private var mutedIds: Set<String> = []
    @State private var pinnedIds: Set<String> = []
    @State private var draft = ""
    @State private var replyTarget: (author: String, text: String)? = nil
    @State private var editingMsgId: String? = nil
    @State private var dragOffsets: [String: CGFloat] = [:]

    private let hubs = [("dm", "Direct")]
    private let quickReactions = ["❤️", "😂", "🔥", "😮", "😢", "👍"]

    private func setRoom(_ id: String?) {
        openThreadId = id
        showRoomInfo = false
        replyTarget = nil
        editingMsgId = nil
        dragOffsets = [:]
        onThreadOpenChange?(id != nil)
    }

    var body: some View {
        if let activeId = openThreadId, let idx = threads.firstIndex(where: { $0.id == activeId }) {
            if showRoomInfo {
                conversationInfoView(thread: threads[idx])
            } else {
                chatRoomView(thread: $threads[idx])
            }
        } else {
            inboxView
        }
    }

    private func resolveHandle(_ name: String) -> String {
        let cleaned = name.lowercased().replacingOccurrences(of: " ", with: "_")
        return cleaned.isEmpty ? "kruz_user" : cleaned
    }

    private func conversationInfoView(thread t: ChatThreadItem) -> some View {
        let handle = resolveHandle(t.name)
        let isMuted = mutedIds.contains(t.id)
        let isPinned = pinnedIds.contains(t.id)
        return VStack(spacing: 0) {
            HStack(spacing: 12) {
                Button { showRoomInfo = false } label: {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(palette.bgCard))
                }
                .buttonStyle(.plain)
                Text("Conversation info")
                    .font(.system(size: 18, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                Spacer()
            }
            .padding(.horizontal, 14)
            .frame(height: 56)

            ScrollView(showsIndicators: false) {
                VStack(spacing: 14) {
                    VStack(spacing: 6) {
                        KruzAvatar(initials: t.initials, colorHex: t.accentHex, imageName: t.avatarImage, size: 76, isSquare: t.isSquareAvatar)
                        HStack(spacing: 4) {
                            Text(t.name).font(.system(size: 20, weight: .heavy)).foregroundColor(palette.inkPrimary)
                            if t.verified {
                                Image(systemName: "checkmark.seal.fill").font(.system(size: 14)).foregroundColor(palette.brand)
                            }
                        }
                        Text("@\(handle)").font(.system(size: 13.5)).foregroundColor(palette.inkMuted)
                    }
                    .padding(.vertical, 8)

                    HStack(spacing: 10) {
                        Button {
                            showRoomInfo = false
                            onOpenProfile?(handle, t.name)
                        } label: {
                            VStack(spacing: 5) {
                                Image(systemName: "person").font(.system(size: 19))
                                Text("Profile").font(.system(size: 12, weight: .semibold))
                            }
                            .foregroundColor(palette.inkPrimary)
                            .frame(maxWidth: .infinity).frame(height: 68)
                            .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                        }
                        .buttonStyle(.plain)

                        Button {
                            if isMuted { mutedIds.remove(t.id) } else { mutedIds.insert(t.id) }
                        } label: {
                            VStack(spacing: 5) {
                                Image(systemName: isMuted ? "bell.slash" : "bell").font(.system(size: 19))
                                Text(isMuted ? "Muted" : "Mute").font(.system(size: 12, weight: .semibold))
                            }
                            .foregroundColor(isMuted ? palette.brand : palette.inkPrimary)
                            .frame(maxWidth: .infinity).frame(height: 68)
                            .background(RoundedRectangle(cornerRadius: 16).fill(isMuted ? palette.brand.opacity(0.14) : palette.bgSubtle))
                        }
                        .buttonStyle(.plain)
                    }

                    VStack(spacing: 0) {
                        Toggle(isOn: Binding(
                            get: { isPinned },
                            set: { v in if v { pinnedIds.insert(t.id) } else { pinnedIds.remove(t.id) } }
                        )) {
                            Label("Pin conversation", systemImage: "pin")
                                .font(.system(size: 14.5, weight: .medium))
                                .foregroundColor(palette.inkPrimary)
                        }
                        .tint(palette.brand)
                        .padding(.horizontal, 16).padding(.vertical, 12)
                    }
                    .background(RoundedRectangle(cornerRadius: 18).fill(palette.bgSubtle))

                    VStack(alignment: .leading, spacing: 10) {
                        Label("End-to-end encrypted", systemImage: "lock.fill")
                            .font(.system(size: 14.5, weight: .semibold))
                            .foregroundColor(palette.emerald)
                        Text("Secured between you and \(t.name)")
                            .font(.system(size: 12))
                            .foregroundColor(palette.inkMuted)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(16)
                    .background(RoundedRectangle(cornerRadius: 18).fill(palette.bgSubtle))
                }
                .padding(.horizontal, 16)
            }
        }
        .background(palette.bgCanvas)
    }

    private var inboxView: some View {
        VStack(spacing: 0) {
            // Borderless Kruz Header
            HStack {
                Text("Messages")
                    .font(.system(size: 23, weight: .heavy))
                    .tracking(-0.8)
                    .foregroundColor(palette.inkPrimary)
                Spacer()
                Button {
                    if let first = threads.first {
                        setRoom(first.id)
                    }
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "plus").font(.system(size: 12, weight: .bold))
                        Text("New").font(.system(size: 13, weight: .bold))
                    }
                    .foregroundColor(palette.inkPrimary)
                    .padding(.horizontal, 13)
                    .frame(height: 34)
                    .background(Capsule().fill(palette.bgCard))
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 16)
            .frame(height: 56)

            // Horizontal Kruz Hub Switcher Pills (subtle Discord touch)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(hubs, id: \.0) { hub in
                        let active = selectedHub == hub.0
                        Button { selectedHub = hub.0 } label: {
                            Text(hub.1)
                                .font(.system(size: 13, weight: active ? .bold : .semibold))
                                .foregroundColor(active ? palette.btnSolidInk : palette.inkSecondary)
                                .padding(.horizontal, 14)
                                .frame(height: 36)
                                .background(Capsule().fill(active ? palette.btnSolidBg : palette.bgCard))
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 14)
            }
            .padding(.bottom, 10)

            ScrollView {
                VStack(spacing: 10) {
                    // Rounded search capsule
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass").font(.system(size: 14)).foregroundColor(palette.inkMuted)
                        TextField("Search conversations...", text: $query)
                            .font(.system(size: 14))
                            .foregroundColor(palette.inkPrimary)
                    }
                    .padding(.horizontal, 14)
                    .frame(height: 42)
                    .background(Capsule().fill(palette.bgSubtle))

                    // Active Now strip
                    let onlinePeers = threads.filter { $0.online }
                    if !onlinePeers.isEmpty {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 14) {
                                ForEach(onlinePeers) { t in
                                    Button { setRoom(t.id) } label: {
                                        VStack(spacing: 5) {
                                            ZStack(alignment: .bottomTrailing) {
                                                KruzAvatar(initials: t.initials, colorHex: t.accentHex, imageName: t.avatarImage, size: 50)
                                                Circle()
                                                    .fill(palette.emerald)
                                                    .frame(width: 12, height: 12)
                                                    .overlay(Circle().stroke(palette.bgCanvas, lineWidth: 2))
                                            }
                                            Text(t.name.split(separator: " ").first.map(String.init) ?? t.name)
                                                .font(.system(size: 11.5, weight: .medium))
                                                .foregroundColor(palette.inkSecondary)
                                        }
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(.vertical, 2)
                        }
                    }

                    // Filter Pills
                    HStack(spacing: 8) {
                        ForEach(["All", "Unread", "Groups"], id: \.self) { mode in
                            let active = filter == mode
                            Button { filter = mode } label: {
                                Text(mode)
                                    .font(.system(size: 12.5, weight: active ? .bold : .semibold))
                                    .foregroundColor(active ? palette.btnSolidInk : palette.inkSecondary)
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 6)
                                    .background(Capsule().fill(active ? palette.btnSolidBg : palette.bgCard))
                            }
                            .buttonStyle(.plain)
                        }
                        Spacer()
                    }

                    // Kruz Breathe Rounded Conversation Cards
                    ForEach($threads) { $thread in
                        let q = query.trimmingCharacters(in: .whitespaces).lowercased()
                        let matchQ = q.isEmpty || thread.name.lowercased().contains(q) || thread.subtitle.lowercased().contains(q)
                        let matchF = filter == "All" || (filter == "Unread" && thread.unread > 0) || (filter == "Groups" && thread.type != "dm")
                        if matchQ && matchF {
                            Button {
                                thread.unread = 0
                                setRoom(thread.id)
                            } label: {
                                HStack(spacing: 12) {
                                    ZStack(alignment: .bottomTrailing) {
                                        KruzAvatar(
                                            initials: thread.initials,
                                            colorHex: thread.accentHex,
                                            imageName: thread.avatarImage,
                                            size: 46,
                                            isSquare: thread.isSquareAvatar
                                        )
                                        if thread.online {
                                            Circle()
                                                .fill(palette.emerald)
                                                .frame(width: 12, height: 12)
                                                .overlay(Circle().stroke(palette.bgSubtle, lineWidth: 2))
                                        }
                                    }
                                    VStack(alignment: .leading, spacing: 3) {
                                        HStack(spacing: 4) {
                                            Text(thread.name)
                                                .font(.system(size: 14.5, weight: .bold))
                                                .foregroundColor(palette.inkPrimary)
                                                .lineLimit(1)
                                            if thread.verified {
                                                Image(systemName: "checkmark.seal.fill")
                                                    .font(.system(size: 12))
                                                    .foregroundColor(palette.brand)
                                            }
                                            if thread.encrypted {
                                                Image(systemName: "lock.fill")
                                                    .font(.system(size: 10))
                                                    .foregroundColor(palette.inkMuted)
                                            }
                                        }
                                        Text(thread.subtitle)
                                            .font(.system(size: 13))
                                            .foregroundColor(thread.unread > 0 ? palette.inkPrimary : palette.inkSecondary)
                                            .lineLimit(1)
                                    }
                                    Spacer()
                                    VStack(alignment: .trailing, spacing: 5) {
                                        Text(thread.lastTime)
                                            .font(.system(size: 11.5, weight: thread.unread > 0 ? .bold : .regular))
                                            .foregroundColor(thread.unread > 0 ? palette.brand : palette.inkMuted)
                                        if thread.unread > 0 {
                                            Text("\(thread.unread)")
                                                .font(.system(size: 10.5, weight: .bold))
                                                .foregroundColor(.white)
                                                .padding(.horizontal, 6)
                                                .padding(.vertical, 2)
                                                .background(Capsule().fill(palette.brand))
                                        }
                                    }
                                }
                                .padding(.horizontal, 14)
                                .padding(.vertical, 12)
                                .background(RoundedRectangle(cornerRadius: 18).fill(palette.bgSubtle))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    Spacer().frame(height: 80)
                }
                .padding(.horizontal, 14)
            }
        }
        .background(palette.bgCanvas)
    }

    private func chatRoomView(thread: Binding<ChatThreadItem>) -> some View {
        let t = thread.wrappedValue
        return VStack(spacing: 0) {
            // Borderless Kruz Room Header
            HStack(spacing: 10) {
                Button { setRoom(nil) } label: {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(palette.bgCard))
                }
                .buttonStyle(.plain)
                Button { showRoomInfo = true } label: {
                    HStack(spacing: 10) {
                        KruzAvatar(initials: t.initials, colorHex: t.accentHex, imageName: t.avatarImage, size: 36, isSquare: t.isSquareAvatar)
                        VStack(alignment: .leading, spacing: 1) {
                            HStack(spacing: 4) {
                                Text(t.name).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                                if t.verified {
                                    Image(systemName: "checkmark.seal.fill").font(.system(size: 12)).foregroundColor(palette.brand)
                                }
                            }
                            Text(t.online ? "Active now · Encrypted" : "Encrypted · Kruz")
                                .font(.system(size: 11.5))
                                .foregroundColor(t.online ? palette.emerald : palette.inkMuted)
                        }
                    }
                }
                .buttonStyle(.plain)
                Spacer()
            }
            .padding(.horizontal, 14)
            .frame(height: 56)
            .background(palette.bgCanvas)

            ZStack(alignment: .bottomTrailing) {
                ScrollViewReader { proxy in
                    ScrollView {
                        VStack(spacing: 8) {
                            Button { showRoomInfo = true } label: {
                                VStack(spacing: 6) {
                                    KruzAvatar(initials: t.initials, colorHex: t.accentHex, imageName: t.avatarImage, size: 56, isSquare: t.isSquareAvatar)
                                    Text(t.name).font(.system(size: 19, weight: .heavy)).foregroundColor(palette.inkPrimary)
                                    Text("Private conversation with \(t.name)").font(.system(size: 13)).foregroundColor(palette.inkMuted)
                                }
                                .padding(.vertical, 12)
                            }
                            .buttonStyle(.plain)

                            ForEach(t.messages) { m in
                                let isMine = m.isMe
                                let isLastMine = isMine && (t.messages.last(where: { $0.isMe })?.id == m.id)
                                let offsetX = dragOffsets[m.id] ?? 0
                                if m.unsent {
                                    HStack {
                                        if isMine { Spacer(minLength: 48) }
                                        Text(isMine ? "You unsent a message" : "\(m.sender.split(separator: " ").first.map(String.init) ?? "User") unsent a message")
                                            .font(.system(size: 12.5))
                                            .italic()
                                            .foregroundColor(palette.inkMuted)
                                            .padding(.horizontal, 14)
                                            .padding(.vertical, 7)
                                            .overlay(Capsule().stroke(palette.borderHairline, lineWidth: 1))
                                        if !isMine { Spacer(minLength: 48) }
                                    }
                                } else {
                                    ZStack(alignment: .leading) {
                                        Image(systemName: "arrowshape.turn.up.left.fill")
                                            .font(.system(size: 13))
                                            .foregroundColor(palette.brand)
                                            .frame(width: 28, height: 28)
                                            .background(Circle().fill(palette.bgSubtle))
                                            .opacity(min(1, Double(abs(offsetX) / 48.0)))
                                            .padding(.leading, 8)
                                        VStack(alignment: isMine ? .trailing : .leading, spacing: 3) {
                                            HStack {
                                                if isMine { Spacer(minLength: 48) }
                                                Text(m.text)
                                                    .font(.system(size: 14.5))
                                                    .foregroundColor(isMine ? .white : palette.inkPrimary)
                                                    .padding(.horizontal, 14)
                                                    .padding(.vertical, 10)
                                                    .background(
                                                        RoundedRectangle(cornerRadius: 18)
                                                            .fill(isMine ? palette.brand : palette.bgSubtle)
                                                    )
                                                    .contextMenu {
                                                        ForEach(quickReactions, id: \.self) { em in
                                                            Button(em) {
                                                                if let mi = thread.wrappedValue.messages.firstIndex(where: { $0.id == m.id }) {
                                                                    if thread.wrappedValue.messages[mi].reactions.contains(em) {
                                                                        thread.wrappedValue.messages[mi].reactions.removeAll { $0 == em }
                                                                    } else {
                                                                        thread.wrappedValue.messages[mi].reactions.append(em)
                                                                    }
                                                                }
                                                            }
                                                        }
                                                        Button {
                                                            editingMsgId = nil
                                                            replyTarget = (isMine ? "You" : t.name, m.text)
                                                        } label: {
                                                            Label("Reply", systemImage: "arrowshape.turn.up.left")
                                                        }
                                                        if isMine {
                                                            Button {
                                                                replyTarget = nil
                                                                editingMsgId = m.id
                                                                draft = m.text
                                                            } label: {
                                                                Label("Edit message", systemImage: "pencil")
                                                            }
                                                            Button(role: .destructive) {
                                                                if let mi = thread.wrappedValue.messages.firstIndex(where: { $0.id == m.id }) {
                                                                    thread.wrappedValue.messages[mi].unsent = true
                                                                    thread.wrappedValue.messages[mi].text = ""
                                                                    thread.wrappedValue.messages[mi].reactions = []
                                                                }
                                                            } label: {
                                                                Label("Unsend", systemImage: "trash")
                                                            }
                                                        }
                                                    }
                                                if !isMine { Spacer(minLength: 48) }
                                            }
                                            HStack(spacing: 5) {
                                                if !m.reactions.isEmpty {
                                                    ForEach(m.reactions, id: \.self) { em in
                                                        Text(em)
                                                            .font(.system(size: 11))
                                                            .padding(.horizontal, 6)
                                                            .padding(.vertical, 2)
                                                            .background(Capsule().fill(palette.bgSubtle))
                                                    }
                                                }
                                                if m.edited {
                                                    Text("Edited")
                                                        .font(.system(size: 10))
                                                        .foregroundColor(palette.inkMuted)
                                                }
                                                if isLastMine {
                                                    if m.status == "sent" {
                                                        Image(systemName: "checkmark")
                                                            .font(.system(size: 10, weight: .bold))
                                                            .foregroundColor(palette.inkMuted)
                                                    } else {
                                                        HStack(spacing: -5) {
                                                            Image(systemName: "checkmark").font(.system(size: 9.5, weight: .bold))
                                                            Image(systemName: "checkmark").font(.system(size: 9.5, weight: .bold))
                                                        }
                                                        .foregroundColor(m.status == "seen" ? palette.brand : palette.inkMuted)
                                                        if m.status == "seen" {
                                                            KruzAvatar(initials: t.initials, colorHex: t.accentHex, imageName: t.avatarImage, size: 13)
                                                        }
                                                    }
                                                }
                                            }
                                            .padding(.horizontal, 4)
                                        }
                                        .offset(x: offsetX)
                                        .gesture(
                                            DragGesture(minimumDistance: 12)
                                                .onChanged { val in
                                                    if val.translation.width > 0 && abs(val.translation.width) > abs(val.translation.height) {
                                                        dragOffsets[m.id] = min(72, val.translation.width)
                                                    }
                                                }
                                                .onEnded { val in
                                                    if val.translation.width >= 48 {
                                                        editingMsgId = nil
                                                        replyTarget = (isMine ? "You" : t.name, m.text)
                                                    }
                                                    withAnimation(.spring(response: 0.28, dampingFraction: 0.78)) {
                                                        dragOffsets[m.id] = 0
                                                    }
                                                }
                                        )
                                    }
                                }
                            }
                            Color.clear.frame(height: 1).id("chat-bottom")
                        }
                        .padding(14)
                        .padding(.bottom, 10)
                    }
                    .onAppear { proxy.scrollTo("chat-bottom", anchor: .bottom) }
                    .onChange(of: t.messages.count) { _ in
                        withAnimation(.easeOut(duration: 0.2)) {
                            proxy.scrollTo("chat-bottom", anchor: .bottom)
                        }
                    }
                    .overlay(alignment: .bottomTrailing) {
                        Button {
                            withAnimation(.easeOut(duration: 0.22)) {
                                proxy.scrollTo("chat-bottom", anchor: .bottom)
                            }
                        } label: {
                            Image(systemName: "chevron.down")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                                .frame(width: 38, height: 38)
                                .background(Circle().fill(palette.sheetBg))
                                .overlay(Circle().stroke(palette.borderStrong, lineWidth: 1))
                                .shadow(color: .black.opacity(0.25), radius: 6, y: 2)
                        }
                        .buttonStyle(.plain)
                        .padding(.trailing, 14)
                        .padding(.bottom, 12)
                    }
                }
            }

            // Inline Edit or Reply banner
            if let editId = editingMsgId, let orig = t.messages.first(where: { $0.id == editId }) {
                HStack {
                    Image(systemName: "pencil").font(.system(size: 13, weight: .bold)).foregroundColor(palette.brand)
                    VStack(alignment: .leading, spacing: 1) {
                        Text("Editing message").font(.system(size: 11.5, weight: .bold)).foregroundColor(palette.brand)
                        Text(orig.text).font(.system(size: 12)).foregroundColor(palette.inkSecondary).lineLimit(1)
                    }
                    Spacer()
                    Button { editingMsgId = nil; draft = "" } label: {
                        Image(systemName: "xmark").font(.system(size: 11, weight: .bold)).foregroundColor(palette.inkMuted)
                            .frame(width: 24, height: 24).background(Circle().fill(palette.bgCard))
                    }.buttonStyle(.plain)
                }
                .padding(.horizontal, 12).padding(.vertical, 8)
                .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                .padding(.horizontal, 12)
            } else if let rt = replyTarget {
                HStack {
                    RoundedRectangle(cornerRadius: 2).fill(palette.brand).frame(width: 3, height: 26)
                    VStack(alignment: .leading, spacing: 1) {
                        Text("Replying to \(rt.author)").font(.system(size: 11.5, weight: .bold)).foregroundColor(palette.brand)
                        Text(rt.text).font(.system(size: 12)).foregroundColor(palette.inkSecondary).lineLimit(1)
                    }
                    Spacer()
                    Button { replyTarget = nil } label: {
                        Image(systemName: "xmark").font(.system(size: 11, weight: .bold)).foregroundColor(palette.inkMuted)
                            .frame(width: 24, height: 24).background(Circle().fill(palette.bgCard))
                    }.buttonStyle(.plain)
                }
                .padding(.horizontal, 12).padding(.vertical, 8)
                .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                .padding(.horizontal, 12)
            }

            // Floating Kruz Capsule Composer
            HStack(spacing: 8) {
                TextField("Message \(t.name.split(separator: " ").first.map(String.init) ?? t.name)", text: $draft)
                    .font(.system(size: 14.5))
                    .foregroundColor(palette.inkPrimary)
                    .padding(.horizontal, 14)
                    .frame(height: 40)
                    .background(Capsule().fill(palette.bgCard))
                Button {
                    let trimmed = draft.trimmingCharacters(in: .whitespacesAndNewlines)
                    guard !trimmed.isEmpty else { return }
                    if let editId = editingMsgId, let mi = thread.wrappedValue.messages.firstIndex(where: { $0.id == editId }) {
                        thread.wrappedValue.messages[mi].text = trimmed
                        thread.wrappedValue.messages[mi].edited = true
                        editingMsgId = nil
                        draft = ""
                        return
                    }
                    let msgId = "m-\(Date().timeIntervalSince1970)"
                    let isOnline = thread.wrappedValue.online
                    let targetThreadId = thread.wrappedValue.id
                    thread.wrappedValue.messages.append(
                        ChatMessageItem(id: msgId, sender: "me", text: trimmed, time: "now", isMe: true, status: "sent")
                    )
                    draft = ""
                    replyTarget = nil
                    if isOnline {
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.85) {
                            if let ti = threads.firstIndex(where: { $0.id == targetThreadId }),
                               let mi = threads[ti].messages.firstIndex(where: { $0.id == msgId }),
                               !threads[ti].messages[mi].unsent {
                                threads[ti].messages[mi].status = "delivered"
                            }
                        }
                        DispatchQueue.main.asyncAfter(deadline: .now() + 2.6) {
                            if let ti = threads.firstIndex(where: { $0.id == targetThreadId }),
                               let mi = threads[ti].messages.firstIndex(where: { $0.id == msgId }),
                               !threads[ti].messages[mi].unsent {
                                threads[ti].messages[mi].status = "seen"
                            }
                        }
                    }
                } label: {
                    Image(systemName: draft.trimmingCharacters(in: .whitespaces).isEmpty ? "mic.fill" : "paperplane.fill")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(draft.trimmingCharacters(in: .whitespaces).isEmpty ? palette.inkPrimary : .white)
                        .frame(width: 38, height: 38)
                        .background(Circle().fill(draft.trimmingCharacters(in: .whitespaces).isEmpty ? palette.bgCard : palette.brand))
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(palette.bgCanvas)
        }
        .background(palette.bgCanvas)
    }
}
