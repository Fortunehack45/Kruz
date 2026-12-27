import SwiftUI

public struct KruzCallParticipantItem: Identifiable, Hashable {
    public let id: String
    public let displayName: String
    public let handle: String
    public let avatarUrl: String?
    public let role: String
    public let status: String
}

public struct KruzCallItem: Identifiable, Hashable {
    public let id: String
    public let hostId: String
    public let callType: String // "voice" | "video"
    public let mode: String // "direct" | "group" | "scheduled"
    public let title: String
    public let status: String
    public let inviteCode: String
    public let scheduledFor: String?
    public let myStatus: String
    public let participants: [KruzCallParticipantItem]
}

public struct MutualFriendEntry: Identifiable, Hashable {
    public let id: String
    public let displayName: String
    public let handle: String
    public let avatarUrl: String?
}

/// Native SwiftUI WhatsApp-style Calls Hub with real SwiftUI DatePicker (Date & Time),
/// Missed/Scheduled filters, Mutual-Friends invite enforcement, and Join-by-Code multi-calls.
public struct CallsHubView: View {
    let calls: [KruzCallItem]
    let friends: [MutualFriendEntry]
    let onStartCall: (_ callType: String, _ title: String, _ friendIds: [String], _ scheduledFor: Date?) -> Void
    let onJoinByCode: (_ code: String) -> Void
    let onRejoinCall: (_ call: KruzCallItem) -> Void
    let onBack: () -> Void

    @State private var filter: String = "All"
    @State private var showNewSheet = false
    @State private var isScheduleMode = false
    @State private var showJoinCode = false
    @State private var joinCode = ""
    @State private var callType = "voice"
    @State private var callTitle = ""
    @State private var selectedFriends: Set<String> = []
    @State private var scheduledDate = Date().addingTimeInterval(3600)

    private var filtered: [KruzCallItem] {
        switch filter {
        case "Missed": return calls.filter { $0.myStatus == "missed" || $0.status == "missed" }
        case "Scheduled": return calls.filter { $0.status == "scheduled" }
        default: return calls
        }
    }

    public var body: some View {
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

            // Quick Actions Row
            HStack(spacing: 10) {
                quickAction("New Call", icon: "phone.fill") { isScheduleMode = false; showNewSheet = true }
                quickAction("Schedule", icon: "calendar") { isScheduleMode = true; showNewSheet = true }
                quickAction("Join Code", icon: "link") { showJoinCode = true }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 10)

            // Filter Pills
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
                            let missed = call.myStatus == "missed" || call.status == "missed"
                            Button { onRejoinCall(call) } label: {
                                HStack(spacing: 12) {
                                    Circle()
                                        .fill(Color(white: 0.18))
                                        .frame(width: 44, height: 44)
                                        .overlay(Text(String(call.title.prefix(2)).uppercased()).font(.system(size: 13, weight: .bold)).foregroundColor(.white))
                                    VStack(alignment: .leading, spacing: 3) {
                                        Text(call.title)
                                            .font(.system(size: 14.5, weight: .bold))
                                            .foregroundColor(missed ? Color.red : .white)
                                        Text("\(call.callType.capitalized) · \(call.status == "scheduled" ? "Code \(call.inviteCode)" : call.status.capitalized)")
                                            .font(.system(size: 12))
                                            .foregroundColor(missed ? Color.red : Color(white: 0.55))
                                    }
                                    Spacer()
                                    Image(systemName: call.callType == "video" ? "video.fill" : "phone.fill")
                                        .foregroundColor(Color(red: 1, green: 0.31, blue: 0.02))
                                }
                                .padding(14)
                                .background(Color(white: 0.09))
                                .clipShape(RoundedRectangle(cornerRadius: 18))
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                }
            }
        }
        .background(Color(red: 0.047, green: 0.047, blue: 0.055).ignoresSafeArea())
        .sheet(isPresented: $showNewSheet) {
            NavigationView {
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
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") { showNewSheet = false }
                    }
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

    private func quickAction(_ title: String, icon: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 6) {
                Image(systemName: icon)
                    .font(.system(size: 18, weight: .bold))
                    .foregroundColor(Color(red: 1, green: 0.31, blue: 0.02))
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
