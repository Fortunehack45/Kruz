import SwiftUI

/// Native SwiftUI WhatsApp-style Calls Hub with real SwiftUI DatePicker (Date & Time),
/// Missed/Scheduled filters, Mutual-Friends invite enforcement, Group/Multi avatars,
/// Scheduled Cancel/Start-Now, Join-by-Code, and iPad 2-pane adaptive layout.
public struct CallsHubView: View {
    let calls: [KruzCallItem]
    let friends: [MutualFriendEntry]
    let onStartCall: (_ callType: String, _ title: String, _ friendIds: [String], _ scheduledFor: Date?) -> Void
    let onJoinByCode: (_ code: String) -> Void
    let onRejoinCall: (_ call: KruzCallItem) -> Void
    var onCancelScheduledCall: ((_ call: KruzCallItem) -> Void)? = nil
    let onBack: () -> Void

    @Environment(\.kruzLayoutMode) private var layoutMode
    @State private var filter: String = "All"
    @State private var showNewSheet = false
    @State private var isScheduleMode = false
    @State private var showJoinCode = false
    @State private var joinCode = ""
    @State private var callType = "voice"
    @State private var callTitle = ""
    @State private var selectedFriends: Set<String> = []
    @State private var scheduledDate = Date().addingTimeInterval(3600)
    @State private var selectedCallId: String? = nil

    public init(
        calls: [KruzCallItem],
        friends: [MutualFriendEntry],
        onStartCall: @escaping (_ callType: String, _ title: String, _ friendIds: [String], _ scheduledFor: Date?) -> Void,
        onJoinByCode: @escaping (_ code: String) -> Void,
        onRejoinCall: @escaping (_ call: KruzCallItem) -> Void,
        onCancelScheduledCall: ((_ call: KruzCallItem) -> Void)? = nil,
        onBack: @escaping () -> Void
    ) {
        self.calls = calls
        self.friends = friends
        self.onStartCall = onStartCall
        self.onJoinByCode = onJoinByCode
        self.onRejoinCall = onRejoinCall
        self.onCancelScheduledCall = onCancelScheduledCall
        self.onBack = onBack
    }

    private var filtered: [KruzCallItem] {
        switch filter {
        case "Missed": return calls.filter { $0.myStatus == "missed" || $0.status == "missed" }
        case "Scheduled": return calls.filter { $0.status == "scheduled" }
        default: return calls
        }
    }

    public var body: some View {
        Group {
            if layoutMode.isTabletOrWide {
                HStack(spacing: 0) {
                    callsListPane
                        .frame(width: 360)
                        .overlay(alignment: .trailing) { Rectangle().fill(Color.white.opacity(0.08)).frame(width: 1) }

                    if let sid = selectedCallId, let call = calls.first(where: { $0.id == sid }) {
                        callDetailPane(call)
                    } else {
                        VStack(spacing: 12) {
                            Image(systemName: "phone.fill")
                                .font(.system(size: 32))
                                .foregroundColor(Color(hex: 0xFF5A36))
                            Text("Start or select a call")
                                .font(.system(size: 17, weight: .bold))
                                .foregroundColor(.white)
                            Text("Pick a call from the list to view participants or rejoin.")
                                .font(.system(size: 13))
                                .foregroundColor(Color(white: 0.6))
                        }
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .background(Color(hex: 0x0C0C0E))
                    }
                }
            } else {
                callsListPane
            }
        }
        .background(Color(hex: 0x0C0C0E).ignoresSafeArea())
        .sheet(isPresented: $showNewSheet) {
            NavigationStack {
                Form {
                    Picker("Type", selection: $callType) {
                        Text("Voice Call").tag("voice")
                        Text("Video Call").tag("video")
                    }
                    .pickerStyle(.segmented)

                    TextField("Call title (optional)", text: $callTitle)

                    if isScheduleMode {
                        DatePicker("Date & Time", selection: $scheduledDate, in: Date()..., displayedComponents: [.date, .hourAndMinute])
                    }

                    Section("Invite Friends (Mutual Followers)") {
                        if friends.isEmpty {
                            Text("Follow each other to become friends and invite them directly, or create a call code to share.")
                                .font(.footnote)
                                .foregroundColor(.secondary)
                        } else {
                            ForEach(friends) { fr in
                                Button {
                                    if selectedFriends.contains(fr.id) { selectedFriends.remove(fr.id) }
                                    else { selectedFriends.insert(fr.id) }
                                } label: {
                                    HStack {
                                        Text("\(fr.displayName) (@\(fr.handle))")
                                        Spacer()
                                        if selectedFriends.contains(fr.id) {
                                            Image(systemName: "checkmark").foregroundColor(.orange)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                .navigationTitle(isScheduleMode ? "Schedule a Call" : "Start a Call")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Cancel") { showNewSheet = false } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button(isScheduleMode ? "Schedule" : "Start") {
                            onStartCall(callType, callTitle.trimmingCharacters(in: .whitespaces), Array(selectedFriends), isScheduleMode ? scheduledDate : nil)
                            showNewSheet = false
                            callTitle = ""
                            selectedFriends.removeAll()
                        }
                    }
                }
            }
        }
        .alert("Join Call by Code", isPresented: $showJoinCode) {
            TextField("8-character code", text: $joinCode)
            Button("Cancel", role: .cancel) {}
            Button("Join") {
                onJoinByCode(joinCode.trimmingCharacters(in: .whitespaces).uppercased())
                joinCode = ""
            }
        }
    }

    private var callsListPane: some View {
        VStack(spacing: 0) {
            HStack {
                Button(action: onBack) {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(.white)
                        .frame(width: 34, height: 34)
                        .background(Color(white: 0.14))
                        .clipShape(Circle())
                }
                Text("Calls")
                    .font(.system(size: 20, weight: .heavy))
                    .foregroundColor(.white)
                Spacer()
                Button {
                    isScheduleMode = false
                    showNewSheet = true
                } label: {
                    Image(systemName: "plus")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(.white)
                        .frame(width: 34, height: 34)
                        .background(Color(white: 0.14))
                        .clipShape(Circle())
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)

            HStack(spacing: 10) {
                quickAction("New Call", icon: "phone.fill") { isScheduleMode = false; showNewSheet = true }
                quickAction("Schedule", icon: "calendar") { isScheduleMode = true; showNewSheet = true }
                quickAction("Join Code", icon: "link") { showJoinCode = true }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 10)

            HStack(spacing: 8) {
                ForEach(["All", "Missed", "Scheduled"], id: \.self) { tab in
                    Button(tab) { filter = tab }
                        .font(.system(size: 13, weight: filter == tab ? .bold : .semibold))
                        .foregroundColor(filter == tab ? .black : Color(white: 0.65))
                        .padding(.horizontal, 15)
                        .padding(.vertical, 7)
                        .background(filter == tab ? Color.white : Color(white: 0.14))
                        .clipShape(Capsule())
                }
                Spacer()
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 10)

            if filtered.isEmpty {
                Spacer()
                VStack(spacing: 8) {
                    Text(filter == "Missed" ? "No missed calls" : filter == "Scheduled" ? "No scheduled calls" : "No calls yet")
                        .font(.system(size: 16, weight: .heavy))
                        .foregroundColor(.white)
                    Text("Start a voice, video, or group call with mutual friends, or schedule one for any date and time.")
                        .font(.system(size: 13))
                        .foregroundColor(Color(white: 0.55))
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 32)
                }
                Spacer()
            } else {
                ScrollView {
                    LazyVStack(spacing: 10) {
                        ForEach(filtered) { call in
                            callRow(call)
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.bottom, 24)
                }
            }
        }
    }

    private func callRow(_ call: KruzCallItem) -> some View {
        let missed = call.myStatus == "missed" || call.status == "missed"
        let displayTitle = call.groupName?.isEmpty == false ? (call.groupName ?? call.title) : call.title
        let kind = call.visualKind
        return Button {
            if layoutMode.isTabletOrWide {
                selectedCallId = call.id
            } else {
                onRejoinCall(call)
            }
        } label: {
            HStack(spacing: 12) {
                if kind == .multi && call.participants.count >= 2 {
                    ZStack(alignment: .leading) {
                        KruzAvatar(initials: String(call.participants[0].displayName.prefix(2)), colorHex: 0x2E323B, avatarUrl: call.participants[0].avatarUrl, size: 32, isSquare: call.participants[0].isSquareAvatar)
                        KruzAvatar(initials: String(call.participants[1].displayName.prefix(2)), colorHex: 0x3F4450, avatarUrl: call.participants[1].avatarUrl, size: 32, isSquare: call.participants[1].isSquareAvatar)
                            .overlay(
                                Group {
                                    if call.participants[1].isSquareAvatar {
                                        RoundedRectangle(cornerRadius: 8).stroke(Color(white: 0.09), lineWidth: 1.5)
                                    } else {
                                        Circle().stroke(Color(white: 0.09), lineWidth: 1.5)
                                    }
                                }
                            )
                            .offset(x: 16)
                    }
                    .frame(width: 48, height: 36, alignment: .leading)
                } else {
                    KruzAvatar(
                        initials: String(displayTitle.prefix(2)).uppercased(),
                        colorHex: 0x2E323B,
                        avatarUrl: call.groupAvatarUrl ?? call.participants.first?.avatarUrl,
                        size: 44,
                        isSquare: kind == .group || (call.participants.first?.isSquareAvatar ?? false)
                    )
                }
                VStack(alignment: .leading, spacing: 3) {
                    Text(displayTitle)
                        .font(.system(size: 14.5, weight: .bold))
                        .foregroundColor(missed ? Color.red : .white)
                        .lineLimit(1)
                    Text("\(call.callType.capitalized)\(kind == .group ? " · Group" : kind == .multi ? " · Multi" : "") · \(call.status == "scheduled" ? "Code \(call.inviteCode)" : call.status.capitalized)")
                        .font(.system(size: 12))
                        .foregroundColor(missed ? Color.red : Color(white: 0.55))
                }
                Spacer()
                if call.status == "scheduled", let onCancel = onCancelScheduledCall {
                    Button { onCancel(call) } label: {
                        Image(systemName: "xmark.circle")
                            .foregroundColor(Color(white: 0.55))
                    }
                    .buttonStyle(.plain)
                }
                Image(systemName: call.callType == "video" ? "video.fill" : "phone.fill")
                    .foregroundColor(Color(hex: 0xFF5A36))
            }
            .padding(14)
            .background(Color(white: 0.09))
            .clipShape(RoundedRectangle(cornerRadius: 18))
        }
        .buttonStyle(.plain)
    }

    private func callDetailPane(_ call: KruzCallItem) -> some View {
        VStack(alignment: .leading, spacing: 18) {
            Text(call.groupName ?? call.title)
                .font(.system(size: 24, weight: .heavy))
                .foregroundColor(.white)
            Text("\(call.callType.capitalized) Call · Status: \(call.status.capitalized)")
                .font(.system(size: 14))
                .foregroundColor(Color(white: 0.65))
            if !call.inviteCode.isEmpty {
                Text("Invite Code: \(call.inviteCode)")
                    .font(.system(size: 13.5, weight: .bold))
                    .foregroundColor(Color(hex: 0xFF5A36))
            }
            Text("Participants (\(call.participants.count))")
                .font(.system(size: 14, weight: .bold))
                .foregroundColor(.white)
            ForEach(call.participants) { p in
                HStack(spacing: 10) {
                    KruzAvatar(initials: String(p.displayName.prefix(2)), colorHex: 0x2E323B, avatarUrl: p.avatarUrl, size: 36, isSquare: p.isSquareAvatar)
                    VStack(alignment: .leading) {
                        Text(p.displayName).font(.system(size: 14, weight: .bold)).foregroundColor(.white)
                        Text("@\(p.handle) · \(p.status)").font(.system(size: 12)).foregroundColor(Color(white: 0.6))
                    }
                }
            }
            HStack(spacing: 12) {
                Button { onRejoinCall(call) } label: {
                    Text(call.status == "scheduled" ? "Start / Join Call" : "Call Again / Rejoin")
                        .font(.system(size: 14.5, weight: .bold))
                        .foregroundColor(.white)
                        .padding(.horizontal, 22)
                        .frame(height: 44)
                        .background(Capsule().fill(Color(hex: 0xFF5A36)))
                }
                if call.status == "scheduled", let onCancel = onCancelScheduledCall {
                    Button { onCancel(call) } label: {
                        Text("Cancel Scheduled")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundColor(.red)
                            .padding(.horizontal, 18)
                            .frame(height: 44)
                            .background(Capsule().fill(Color(white: 0.14)))
                    }
                }
            }
            Spacer()
        }
        .padding(28)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(Color(hex: 0x0C0C0E))
    }

    private func quickAction(_ title: String, icon: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 6) {
                Image(systemName: icon)
                    .font(.system(size: 18, weight: .bold))
                    .foregroundColor(Color(hex: 0xFF5A36))
                Text(title)
                    .font(.system(size: 12.5, weight: .bold))
                    .foregroundColor(.white)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 13)
            .background(Color(white: 0.09))
            .clipShape(RoundedRectangle(cornerRadius: 16))
        }
    }
}
