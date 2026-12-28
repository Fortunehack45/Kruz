import Foundation

/// Low-latency Supabase Realtime (Phoenix Channels) WebSocket client for iOS & iPadOS.
/// Subscribes to `notifications`, `messages`, `call_participants`, `profiles`, `vibe_sessions`, and `vibe_messages`.
public final class KruzRealtimeService: NSObject {
    private let userId: String
    private let accessToken: String
    private let onNotificationInsert: ([String: Any]) -> Void
    private let onMessageInsert: ([String: Any]) -> Void
    private let onCallChange: ([String: Any]) -> Void
    private let onProfileChange: ([String: Any]) -> Void
    private let onVibeSessionChange: ([String: Any]) -> Void
    private let onVibeMessageInsert: ([String: Any]) -> Void

    private var session: URLSession?
    private var wsTask: URLSessionWebSocketTask?
    private var heartbeatTimer: Timer?
    private var reconnectWorkItem: DispatchWorkItem?
    private var isStopped = false
    private var refSeq = 1
    private var backoffSec: TimeInterval = 1.5

    public init(
        userId: String,
        accessToken: String,
        onNotificationInsert: @escaping ([String: Any]) -> Void = { _ in },
        onMessageInsert: @escaping ([String: Any]) -> Void = { _ in },
        onCallChange: @escaping ([String: Any]) -> Void = { _ in },
        onProfileChange: @escaping ([String: Any]) -> Void = { _ in },
        onVibeSessionChange: @escaping ([String: Any]) -> Void = { _ in },
        onVibeMessageInsert: @escaping ([String: Any]) -> Void = { _ in }
    ) {
        self.userId = userId
        self.accessToken = accessToken
        self.onNotificationInsert = onNotificationInsert
        self.onMessageInsert = onMessageInsert
        self.onCallChange = onCallChange
        self.onProfileChange = onProfileChange
        self.onVibeSessionChange = onVibeSessionChange
        self.onVibeMessageInsert = onVibeMessageInsert
        super.init()
    }

    public func start() {
        isStopped = false
        connect()
    }

    public func stop() {
        isStopped = true
        heartbeatTimer?.invalidate()
        heartbeatTimer = nil
        reconnectWorkItem?.cancel()
        reconnectWorkItem = nil
        wsTask?.cancel(with: .normalClosure, reason: nil)
        wsTask = nil
        session?.invalidateAndCancel()
        session = nil
    }

    private func connect() {
        guard !isStopped, !userId.isEmpty, !accessToken.isEmpty else { return }
        let wsBase = KruzBackendClient.shared.supabaseURL
            .replacingOccurrences(of: "https://", with: "wss://")
            .replacingOccurrences(of: "http://", with: "ws://")
        let key = KruzBackendClient.shared.supabasePublishableKey
        guard let url = URL(string: "\(wsBase)/realtime/v1/websocket?apikey=\(key)&vsn=1.0.0") else { return }

        let cfg = URLSessionConfiguration.default
        let s = URLSession(configuration: cfg)
        session = s
        let task = s.webSocketTask(with: url)
        wsTask = task
        task.resume()
        joinChannel()
        receiveLoop(task)
        startHeartbeat()
    }

    private func joinChannel() {
        let pgChanges: [[String: Any]] = [
            ["event": "INSERT", "schema": "public", "table": "notifications", "filter": "user_id=eq.\(userId)"],
            ["event": "INSERT", "schema": "public", "table": "messages"],
            ["event": "*", "schema": "public", "table": "call_participants", "filter": "user_id=eq.\(userId)"],
            ["event": "UPDATE", "schema": "public", "table": "profiles", "filter": "id=eq.\(userId)"],
            ["event": "*", "schema": "public", "table": "vibe_sessions"],
            ["event": "INSERT", "schema": "public", "table": "vibe_messages"],
        ]
        let payload: [String: Any] = [
            "config": [
                "broadcast": ["self": false],
                "presence": ["key": ""],
                "postgres_changes": pgChanges,
            ],
            "access_token": accessToken,
        ]
        sendJSON([
            "topic": "realtime:kruz-ios-\(userId)",
            "event": "phx_join",
            "payload": payload,
            "ref": "\(nextRef())",
        ])
    }

    private func startHeartbeat() {
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            self.heartbeatTimer?.invalidate()
            self.heartbeatTimer = Timer.scheduledTimer(withTimeInterval: 25, repeats: true) { [weak self] _ in
                guard let self, !self.isStopped else { return }
                self.sendJSON([
                    "topic": "phoenix",
                    "event": "heartbeat",
                    "payload": [:],
                    "ref": "\(self.nextRef())",
                ])
            }
        }
    }

    private func receiveLoop(_ task: URLSessionWebSocketTask) {
        task.receive { [weak self] result in
            guard let self, !self.isStopped else { return }
            switch result {
            case .success(let message):
                self.backoffSec = 1.5
                if case .string(let text) = message {
                    self.handleIncoming(text)
                }
                self.receiveLoop(task)
            case .failure:
                self.scheduleReconnect()
            }
        }
    }

    private func handleIncoming(_ text: String) {
        guard let data = text.data(using: .utf8),
              let msg = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              (msg["event"] as? String) == "postgres_changes",
              let payload = msg["payload"] as? [String: Any],
              let changeData = payload["data"] as? [String: Any],
              let table = changeData["table"] as? String,
              let record = changeData["record"] as? [String: Any] else { return }

        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            switch table {
            case "notifications":
                self.onNotificationInsert(record)
            case "messages":
                self.onMessageInsert(record)
            case "call_participants":
                self.onCallChange(record)
            case "profiles":
                self.onProfileChange(record)
            case "vibe_sessions":
                self.onVibeSessionChange(record)
            case "vibe_messages":
                self.onVibeMessageInsert(record)
            default:
                break
            }
        }
    }

    private func scheduleReconnect() {
        guard !isStopped else { return }
        let delay = backoffSec
        backoffSec = min(12.0, backoffSec * 2.0)
        reconnectWorkItem?.cancel()
        let item = DispatchWorkItem { [weak self] in
            guard let self, !self.isStopped else { return }
            self.wsTask?.cancel()
            self.wsTask = nil
            self.connect()
        }
        reconnectWorkItem = item
        DispatchQueue.main.asyncAfter(deadline: .now() + delay, execute: item)
    }

    private func sendJSON(_ obj: [String: Any]) {
        guard let data = try? JSONSerialization.data(withJSONObject: obj),
              let str = String(data: data, encoding: .utf8) else { return }
        wsTask?.send(.string(str)) { _ in }
    }

    private func nextRef() -> Int {
        let cur = refSeq
        refSeq += 1
        return cur
    }
}
