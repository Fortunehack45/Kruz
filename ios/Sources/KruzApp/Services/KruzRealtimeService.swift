import Foundation

/// Low-latency Supabase Realtime (Phoenix Channels) WebSocket client for iOS & iPadOS.
/// Subscribes to `notifications`, `messages`, `call_participants`, `profiles`, `vibe_sessions`, and `vibe_messages`.
public final class KruzRealtimeService: NSObject {
    private let userId: String
    private let accessToken: String
    private let onNotificationInsert: ([String: Any]) -> Void
    private let onMessageInsert: ([String: Any]) -> Void
    private let onMessageUpdate: ([String: Any]) -> Void
    private let onCallChange: ([String: Any]) -> Void
    private let onProfileChange: ([String: Any]) -> Void
    private let onVibeSessionChange: ([String: Any]) -> Void
    private let onVibeMessageInsert: ([String: Any]) -> Void
    private let onTypingEvent: (_ conversationId: String, _ senderId: String, _ senderName: String, _ isTyping: Bool) -> Void

    private var session: URLSession?
    private var wsTask: URLSessionWebSocketTask?
    private var heartbeatTimer: Timer?
    private var reconnectWorkItem: DispatchWorkItem?
    private var isStopped = false
    private var refSeq = 1
    private let refLock = NSLock()
    private let stateLock = NSLock()
    private var allowedConversationIds: Set<String> = []
    private var activeVibeSessionId: String? = nil
    private var activeTypingConversationId: String? = nil
    private var backoffSec: TimeInterval = 1.5

    public init(
        userId: String,
        accessToken: String,
        onNotificationInsert: @escaping ([String: Any]) -> Void = { _ in },
        onMessageInsert: @escaping ([String: Any]) -> Void = { _ in },
        onMessageUpdate: @escaping ([String: Any]) -> Void = { _ in },
        onCallChange: @escaping ([String: Any]) -> Void = { _ in },
        onProfileChange: @escaping ([String: Any]) -> Void = { _ in },
        onVibeSessionChange: @escaping ([String: Any]) -> Void = { _ in },
        onVibeMessageInsert: @escaping ([String: Any]) -> Void = { _ in },
        onTypingEvent: @escaping (_ conversationId: String, _ senderId: String, _ senderName: String, _ isTyping: Bool) -> Void = { _, _, _, _ in }
    ) {
        self.userId = userId
        self.accessToken = accessToken
        self.onNotificationInsert = onNotificationInsert
        self.onMessageInsert = onMessageInsert
        self.onMessageUpdate = onMessageUpdate
        self.onCallChange = onCallChange
        self.onProfileChange = onProfileChange
        self.onVibeSessionChange = onVibeSessionChange
        self.onVibeMessageInsert = onVibeMessageInsert
        self.onTypingEvent = onTypingEvent
        super.init()
    }

    public func updateSubscriptions(conversationIds: Set<String>, vibeSessionId: String? = nil) {
        stateLock.lock()
        allowedConversationIds = conversationIds
        activeVibeSessionId = vibeSessionId
        stateLock.unlock()
    }

    public func joinTypingChannel(conversationId: String) {
        guard !conversationId.isEmpty else { return }
        stateLock.lock()
        let prev = activeTypingConversationId
        activeTypingConversationId = conversationId
        stateLock.unlock()
        if let prev, prev != conversationId {
            sendJSON([
                "topic": "realtime:kruz-typing-\(prev)",
                "event": "phx_leave",
                "payload": [:],
                "ref": "\(nextRef())",
            ])
        }
        sendJSON([
            "topic": "realtime:kruz-typing-\(conversationId)",
            "event": "phx_join",
            "payload": [
                "config": [
                    "broadcast": ["self": false, "ack": false],
                    "presence": ["key": ""],
                ],
                "access_token": accessToken,
            ],
            "ref": "\(nextRef())",
        ])
    }

    public func leaveTypingChannel(conversationId: String? = nil) {
        stateLock.lock()
        let target = conversationId ?? activeTypingConversationId
        if conversationId == nil || activeTypingConversationId == conversationId {
            activeTypingConversationId = nil
        }
        stateLock.unlock()
        guard let target, !target.isEmpty else { return }
        sendJSON([
            "topic": "realtime:kruz-typing-\(target)",
            "event": "phx_leave",
            "payload": [:],
            "ref": "\(nextRef())",
        ])
    }

    public func sendTypingBroadcast(conversationId: String, senderName: String, isTyping: Bool) {
        guard !conversationId.isEmpty else { return }
        sendJSON([
            "topic": "realtime:kruz-typing-\(conversationId)",
            "event": "broadcast",
            "payload": [
                "type": "broadcast",
                "event": "typing",
                "payload": [
                    "sender_id": userId,
                    "sender_name": senderName,
                    "conversation_id": conversationId,
                    "is_typing": isTyping,
                    "ts": Int(Date().timeIntervalSince1970 * 1000),
                ],
            ],
            "ref": "\(nextRef())",
        ])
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
        stateLock.lock()
        let resumeTyping = activeTypingConversationId
        stateLock.unlock()
        if let resumeTyping, !resumeTyping.isEmpty {
            joinTypingChannel(conversationId: resumeTyping)
        }
        receiveLoop(task)
        startHeartbeat()
    }

    private func joinChannel() {
        let pgChanges: [[String: Any]] = [
            ["event": "INSERT", "schema": "public", "table": "notifications", "filter": "user_id=eq.\(userId)"],
            ["event": "*", "schema": "public", "table": "messages"],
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
              let eventName = msg["event"] as? String else { return }

        if eventName == "broadcast",
           let payload = msg["payload"] as? [String: Any],
           (payload["event"] as? String) == "typing",
           let inner = payload["payload"] as? [String: Any] {
            let senderId = (inner["sender_id"] as? String) ?? ""
            let convId = (inner["conversation_id"] as? String) ?? ""
            guard !senderId.isEmpty, senderId != userId, !convId.isEmpty else { return }
            let senderName = (inner["sender_name"] as? String) ?? "Someone"
            let isTyping = (inner["is_typing"] as? Bool) ?? true
            DispatchQueue.main.async { [weak self] in
                self?.onTypingEvent(convId, senderId, senderName, isTyping)
            }
            return
        }

        guard eventName == "postgres_changes",
              let payload = msg["payload"] as? [String: Any],
              let changeData = payload["data"] as? [String: Any],
              let table = changeData["table"] as? String,
              let record = changeData["record"] as? [String: Any] else { return }
        let changeType = ((changeData["type"] as? String) ?? "INSERT").uppercased()

        stateLock.lock()
        let vibeSessFilter = activeVibeSessionId
        stateLock.unlock()

        switch table {
        case "notifications":
            if let targetUid = record["user_id"] as? String, !targetUid.isEmpty, targetUid != userId { return }
        case "messages":
            if changeType == "INSERT" {
                let senderId = (record["sender_id"] as? String) ?? ""
                if senderId == userId { return }
            }
        case "call_participants":
            if let targetUid = record["user_id"] as? String, !targetUid.isEmpty, targetUid != userId { return }
        case "profiles":
            if let pid = record["id"] as? String, !pid.isEmpty, pid != userId { return }
        case "vibe_sessions":
            let userA = (record["user_a"] as? String) ?? ""
            let userB = (record["user_b"] as? String) ?? ""
            guard userA == userId || userB == userId else { return }
        case "vibe_messages":
            let senderId = (record["sender_id"] as? String) ?? ""
            if senderId == userId { return }
            if let activeSid = vibeSessFilter, !activeSid.isEmpty,
               let sid = record["session_id"] as? String, sid != activeSid {
                return
            }
        default:
            return
        }

        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            switch table {
            case "notifications":
                self.onNotificationInsert(record)
            case "messages":
                if changeType == "UPDATE" {
                    self.onMessageUpdate(record)
                } else {
                    self.onMessageInsert(record)
                }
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
        refLock.lock()
        defer { refLock.unlock() }
        let cur = refSeq
        refSeq += 1
        return cur
    }
}
