import SwiftUI

public struct CampusSparkView: View {
    let campus: String
    var onToast: ((String) -> Void)? = nil
    var onOpenChat: ((String) -> Void)? = nil

    @State private var loading = true
    @State private var enabled = false
    @State private var viewMode = "deck"
    @State private var cards: [[String: Any]] = []
    @State private var matches: [[String: Any]] = []
    @State private var intent = "vibing"
    @State private var campusOnly = false
    @State private var hideFollowing = true
    @State private var bioSpark = ""
    @State private var matchName: String? = nil
    @State private var matchConvId: String? = nil

    private let intents: [(String, String)] = [
        ("vibing", "Just vibing"),
        ("study_date", "Study date"),
        ("dating", "Dating"),
        ("friends", "New friends"),
    ]

    public var body: some View {
        ZStack {
            Color(red: 0.043, green: 0.047, blue: 0.059).ignoresSafeArea()
            if loading {
                ProgressView("Loading Campus Spark...").tint(.white).foregroundColor(.white.opacity(0.7))
            } else if !enabled || viewMode == "setup" {
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        Text("18+ OPT-IN · LOW-KEY")
                            .font(.system(size: 11.5, weight: .heavy))
                            .foregroundColor(Color(red: 1, green: 0.48, blue: 0.27))
                        Text("Campus Spark")
                            .font(.system(size: 28, weight: .black))
                            .foregroundColor(.white)
                        Text("Meet students across \(campus == "ALL" ? "Nigerian campuses" : campus). Hidden unless you opt in — crushes stay silent unless mutual.")
                            .font(.system(size: 14))
                            .foregroundColor(.white.opacity(0.72))

                        LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 8) {
                            ForEach(intents, id: \.0) { id, label in
                                Button { intent = id } label: {
                                    Text(label)
                                        .font(.system(size: 13, weight: .bold))
                                        .frame(maxWidth: .infinity)
                                        .padding(.vertical, 10)
                                        .background(intent == id ? Color(red: 1, green: 0.31, blue: 0.016) : Color.white.opacity(0.1))
                                        .foregroundColor(.white)
                                        .clipShape(Capsule())
                                }
                            }
                        }

                        TextField("Spark line (optional)", text: $bioSpark)
                            .padding(12)
                            .background(Color.white.opacity(0.08))
                            .cornerRadius(12)
                            .foregroundColor(.white)

                        Toggle("Only show my campus (\(campus))", isOn: $campusOnly).foregroundColor(.white)
                        Toggle("Hide people I already follow", isOn: $hideFollowing).foregroundColor(.white)

                        Button {
                            Task {
                                let res = await KruzBackendClient.shared.upsertDatingProfile(
                                    enabled: true, intent: intent, gender: "prefer_not_to_say",
                                    interestedIn: "everyone", campusOnly: campusOnly,
                                    hideFollowing: hideFollowing, bioSpark: bioSpark
                                )
                                await MainActor.run {
                                    if (res?["ok"] as? Bool) == true {
                                        onToast?("Campus Spark is live!")
                                        viewMode = "deck"
                                        Task { await reload() }
                                    } else {
                                        onToast?((res?["error"] as? String) ?? "Could not save Spark preferences.")
                                    }
                                }
                            }
                        } label: {
                            Text(enabled ? "Save Preferences" : "Turn On Campus Spark")
                                .font(.system(size: 15, weight: .heavy))
                                .frame(maxWidth: .infinity)
                                .frame(height: 50)
                                .background(Color(red: 1, green: 0.31, blue: 0.016))
                                .foregroundColor(.white)
                                .clipShape(Capsule())
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.top, 72)
                    .padding(.bottom, 32)
                }
            } else {
                VStack(spacing: 14) {
                    HStack {
                        HStack(spacing: 4) {
                            Button { viewMode = "deck" } label: {
                                Text("Discover").font(.system(size: 12.5, weight: .heavy))
                                    .padding(.horizontal, 14).padding(.vertical, 7)
                                    .background(viewMode == "deck" ? Color(red: 1, green: 0.31, blue: 0.016) : .clear)
                                    .foregroundColor(.white).clipShape(Capsule())
                            }
                            Button { viewMode = "matches" } label: {
                                Text("Matches (\(matches.count))").font(.system(size: 12.5, weight: .heavy))
                                    .padding(.horizontal, 14).padding(.vertical, 7)
                                    .background(viewMode == "matches" ? Color(red: 1, green: 0.31, blue: 0.016) : .clear)
                                    .foregroundColor(.white).clipShape(Capsule())
                            }
                        }
                        .padding(4)
                        .background(Color.white.opacity(0.08))
                        .clipShape(Capsule())
                        Spacer()
                        Button { viewMode = "setup" } label: {
                            Image(systemName: "slider.horizontal.3")
                                .foregroundColor(.white)
                                .frame(width: 36, height: 36)
                                .background(Color.white.opacity(0.09))
                                .clipShape(Circle())
                        }
                    }

                    if viewMode == "matches" {
                        if matches.isEmpty {
                            Spacer()
                            Text("No matches yet. Send a Spark or Secret Crush.").foregroundColor(.white.opacity(0.6))
                            Spacer()
                        } else {
                            ScrollView {
                                VStack(spacing: 10) {
                                    ForEach(Array(matches.enumerated()), id: \.offset) { _, m in
                                        let peer = (m["peer"] as? [String: Any]) ?? [:]
                                        let convId = m["conversation_id"] as? String
                                        HStack {
                                            VStack(alignment: .leading) {
                                                Text((peer["display_name"] as? String) ?? "Student").font(.system(size: 15, weight: .bold)).foregroundColor(.white)
                                                Text("@\((peer["handle"] as? String) ?? "") · \((peer["campus"] as? String) ?? "ALL")").font(.system(size: 12)).foregroundColor(.white.opacity(0.6))
                                            }
                                            Spacer()
                                            if let convId, let onOpenChat {
                                                Button("Say hi") { onOpenChat(convId) }
                                                    .font(.system(size: 12, weight: .bold))
                                                    .padding(.horizontal, 14).padding(.vertical, 7)
                                                    .background(Color(red: 1, green: 0.31, blue: 0.016))
                                                    .foregroundColor(.white).clipShape(Capsule())
                                            }
                                        }
                                        .padding(12)
                                        .background(Color(red: 0.078, green: 0.078, blue: 0.094))
                                        .cornerRadius(16)
                                    }
                                }
                            }
                        }
                    } else if let top = cards.first {
                        let uid = (top["user_id"] as? String) ?? ""
                        let dname = (top["display_name"] as? String) ?? "Student"
                        let handle = (top["handle"] as? String) ?? ""
                        let camp = (top["campus"] as? String) ?? "ALL"
                        let bio = (top["bio"] as? String) ?? ""
                        let av = top["avatar_url"] as? String

                        ZStack(alignment: .bottomLeading) {
                            if let av, let url = URL(string: av) {
                                AsyncImage(url: url) { img in img.resizable().scaledToFill() } placeholder: { Color(red: 0.1, green: 0.1, blue: 0.13) }
                            } else {
                                Color(red: 0.1, green: 0.1, blue: 0.13)
                            }
                            LinearGradient(colors: [.clear, Color.black.opacity(0.88)], startPoint: .center, endPoint: .bottom)
                            VStack(alignment: .leading, spacing: 4) {
                                Text(dname).font(.system(size: 24, weight: .black)).foregroundColor(.white)
                                Text("@\(handle) · \(camp)").font(.system(size: 13)).foregroundColor(.white.opacity(0.76))
                                if !bio.isEmpty { Text(bio).font(.system(size: 13.5)).foregroundColor(.white.opacity(0.92)).padding(.top, 4) }
                            }.padding(18)
                        }
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .cornerRadius(28)
                        .clipped()

                        HStack(spacing: 22) {
                            Button {
                                cards.removeFirst()
                                Task { _ = await KruzBackendClient.shared.submitSparkAction(targetId: uid, action: "pass") }
                            } label: {
                                Image(systemName: "xmark").font(.system(size: 20, weight: .bold)).foregroundColor(.white)
                                    .frame(width: 56, height: 56).background(Color(red: 0.1, green: 0.1, blue: 0.13)).clipShape(Circle())
                            }
                            Button {
                                cards.removeFirst()
                                Task {
                                    let res = await KruzBackendClient.shared.submitSparkAction(targetId: uid, action: "like")
                                    if (res?["matched"] as? Bool) == true {
                                        await MainActor.run {
                                            matchName = dname
                                            matchConvId = res?["conversation_id"] as? String
                                        }
                                    }
                                }
                            } label: {
                                Image(systemName: "heart.fill").font(.system(size: 24)).foregroundColor(.white)
                                    .frame(width: 64, height: 64).background(Color(red: 1, green: 0.31, blue: 0.016)).clipShape(Circle())
                            }
                        }
                    } else {
                        Spacer()
                        Text("You're all caught up on Campus Spark.").foregroundColor(.white.opacity(0.65))
                        Spacer()
                    }
                }
                .padding(.top, 64)
                .padding(.horizontal, 16)
                .padding(.bottom, 22)
            }
        }
        .task { await reload() }
        .alert("It's a Spark!", isPresented: Binding(get: { matchName != nil }, set: { if !$0 { matchName = nil } })) {
            if let convId = matchConvId, let onOpenChat {
                Button("Say hi") { onOpenChat(convId); matchName = nil }
            }
            Button("Keep exploring", role: .cancel) { matchName = nil }
        } message: {
            Text("You and \(matchName ?? "someone") sparked each other.")
        }
    }

    private func reload() async {
        loading = true
        let deck = await KruzBackendClient.shared.fetchSparkDeck(limit: 20)
        let m = await KruzBackendClient.shared.listSparkMatches()
        await MainActor.run {
            enabled = (deck?["enabled"] as? Bool) ?? false
            cards = (deck?["cards"] as? [[String: Any]]) ?? []
            matches = m
            loading = false
        }
    }
}
