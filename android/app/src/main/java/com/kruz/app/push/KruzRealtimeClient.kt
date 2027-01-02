package com.kruz.app.push

import android.os.Handler
import android.os.Looper
import com.kruz.app.data.KruzSupabaseClient
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Low-latency Supabase Realtime (Phoenix Channels) WebSocket client for Android.
 * Delivers notifications, chat messages, call alerts, and profile updates in real time (<100ms)
 * while the app is open or running in memory, with heartbeat and automatic reconnect backoff.
 */
class KruzRealtimeClient(
    private val userId: String,
    private val accessToken: String,
    private val onNotificationInsert: (JSONObject) -> Unit,
    private val onMessageInsert: (JSONObject) -> Unit,
    private val onCallChange: (JSONObject) -> Unit,
    private val onProfileChange: (JSONObject) -> Unit,
    private val onVibeSessionChange: (JSONObject) -> Unit = {},
    private val onVibeMessageInsert: (JSONObject) -> Unit = {},
    private val onMessageUpdate: (JSONObject) -> Unit = {},
    private val onTypingEvent: (JSONObject) -> Unit = {},
    private val onReconnected: () -> Unit = {},
) {
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    private val handler = Handler(Looper.getMainLooper())
    private val closed = AtomicBoolean(false)
    private val refSeq = AtomicInteger(1)
    private var socket: WebSocket? = null
    private var backoffMs = 1_500L
    private val topic = "realtime:kruz-mobile-$userId"
    @Volatile private var hasOpenedOnce = false
    @Volatile private var lastSentToken: String = accessToken

    private fun currentToken(): String =
        KruzSupabaseClient.accessToken?.takeIf { it.isNotBlank() } ?: accessToken

    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            if (closed.get()) return
            val fresh = currentToken()
            if (fresh != lastSentToken && fresh.isNotBlank()) {
                lastSentToken = fresh
                sendJson(
                    JSONObject()
                        .put("topic", topic)
                        .put("event", "access_token")
                        .put("payload", JSONObject().put("access_token", fresh))
                        .put("ref", refSeq.getAndIncrement().toString()),
                )
                activeTypingConversationId?.takeIf { it.isNotBlank() }?.let { cid ->
                    sendJson(
                        JSONObject()
                            .put("topic", "realtime:kruz-typing-$cid")
                            .put("event", "access_token")
                            .put("payload", JSONObject().put("access_token", fresh))
                            .put("ref", refSeq.getAndIncrement().toString()),
                    )
                }
            }
            sendJson(
                JSONObject()
                    .put("topic", "phoenix")
                    .put("event", "heartbeat")
                    .put("payload", JSONObject())
                    .put("ref", refSeq.getAndIncrement().toString()),
            )
            handler.postDelayed(this, 25_000L)
        }
    }

    private val reconnectRunnable = Runnable {
        if (!closed.get()) connectInternal()
    }

    @Volatile private var allowedConversationIds: Set<String> = emptySet()
    @Volatile private var conversationFilterActive: Boolean = false
    @Volatile private var activeVibeSessionId: String? = null
    @Volatile private var activeTypingConversationId: String? = null

    fun updateActiveFilters(conversationIds: Set<String>, vibeSessionId: String? = activeVibeSessionId) {
        allowedConversationIds = conversationIds.toSet()
        conversationFilterActive = true
        activeVibeSessionId = vibeSessionId?.takeIf { it.isNotBlank() }
    }

    fun addConversationFilter(conversationId: String) {
        val cid = conversationId.trim()
        if (cid.isEmpty()) return
        allowedConversationIds = allowedConversationIds + cid
        conversationFilterActive = true
    }

    fun joinTypingChannel(conversationId: String) {
        val cid = conversationId.trim()
        if (cid.isEmpty()) return
        val prev = activeTypingConversationId
        if (prev == cid) return
        if (!prev.isNullOrBlank()) leaveTypingChannel(prev)
        activeTypingConversationId = cid
        sendJoinTypingTopic(cid)
    }

    fun leaveTypingChannel(conversationId: String) {
        val cid = conversationId.trim()
        if (cid.isEmpty()) return
        if (activeTypingConversationId == cid) activeTypingConversationId = null
        sendJson(
            JSONObject()
                .put("topic", "realtime:kruz-typing-$cid")
                .put("event", "phx_leave")
                .put("payload", JSONObject())
                .put("ref", refSeq.getAndIncrement().toString()),
        )
    }

    fun sendTypingBroadcast(
        conversationId: String,
        name: String,
        handle: String,
        avatarUrl: String?,
        isTyping: Boolean,
    ) {
        val cid = conversationId.trim()
        if (cid.isEmpty()) return
        val inner = JSONObject()
            .put("conversation_id", cid)
            .put("user_id", userId)
            .put("name", name)
            .put("handle", handle)
            .put("avatar_url", avatarUrl.orEmpty())
            .put("is_typing", isTyping)
            .put("ts", System.currentTimeMillis())
        val payload = JSONObject()
            .put("type", "broadcast")
            .put("event", "typing")
            .put("payload", inner)
        sendJson(
            JSONObject()
                .put("topic", "realtime:kruz-typing-$cid")
                .put("event", "broadcast")
                .put("payload", payload)
                .put("ref", refSeq.getAndIncrement().toString()),
        )
    }

    private fun sendJoinTypingTopic(conversationId: String) {
        val tok = currentToken()
        lastSentToken = tok
        val config = JSONObject()
            .put("broadcast", JSONObject().put("self", false))
            .put("presence", JSONObject().put("key", ""))
        val joinPayload = JSONObject()
            .put("config", config)
            .put("access_token", tok)
        sendJson(
            JSONObject()
                .put("topic", "realtime:kruz-typing-$conversationId")
                .put("event", "phx_join")
                .put("payload", joinPayload)
                .put("ref", refSeq.getAndIncrement().toString()),
        )
    }

    fun start() {
        closed.set(false)
        connectInternal()
    }

    fun stop() {
        closed.set(true)
        handler.removeCallbacks(heartbeatRunnable)
        handler.removeCallbacks(reconnectRunnable)
        runCatching { socket?.close(1000, "closed") }
        socket = null
        runCatching { client.dispatcher.executorService.shutdown() }
    }

    private fun connectInternal() {
        val wsBase = KruzSupabaseClient.SUPABASE_URL
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
        val url = "$wsBase/realtime/v1/websocket?apikey=${KruzSupabaseClient.PUBLISHABLE_KEY}&vsn=1.0.0"
        val req = Request.Builder().url(url).build()
        socket = client.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    backoffMs = 1_500L
                    val tok = currentToken()
                    lastSentToken = tok
                    val isReconnect = hasOpenedOnce
                    hasOpenedOnce = true
                    val pgChanges = JSONArray()
                        .put(
                            JSONObject()
                                .put("event", "INSERT")
                                .put("schema", "public")
                                .put("table", "notifications")
                                .put("filter", "user_id=eq.$userId"),
                        )
                        .put(
                            JSONObject()
                                .put("event", "*")
                                .put("schema", "public")
                                .put("table", "messages"),
                        )
                        .put(
                            JSONObject()
                                .put("event", "*")
                                .put("schema", "public")
                                .put("table", "call_participants")
                                .put("filter", "user_id=eq.$userId"),
                        )
                        .put(
                            JSONObject()
                                .put("event", "UPDATE")
                                .put("schema", "public")
                                .put("table", "profiles")
                                .put("filter", "id=eq.$userId"),
                        )
                        .put(
                            JSONObject()
                                .put("event", "*")
                                .put("schema", "public")
                                .put("table", "vibe_sessions"),
                        )
                        .put(
                            JSONObject()
                                .put("event", "INSERT")
                                .put("schema", "public")
                                .put("table", "vibe_messages"),
                        )
                    val config = JSONObject()
                        .put("broadcast", JSONObject().put("self", false))
                        .put("presence", JSONObject().put("key", ""))
                        .put("postgres_changes", pgChanges)
                    val joinPayload = JSONObject()
                        .put("config", config)
                        .put("access_token", tok)
                    sendJson(
                        JSONObject()
                            .put("topic", topic)
                            .put("event", "phx_join")
                            .put("payload", joinPayload)
                            .put("ref", refSeq.getAndIncrement().toString()),
                    )
                    activeTypingConversationId?.takeIf { it.isNotBlank() }?.let { cid ->
                        sendJoinTypingTopic(cid)
                    }
                    handler.removeCallbacks(heartbeatRunnable)
                    handler.postDelayed(heartbeatRunnable, 25_000L)
                    if (isReconnect) {
                        handler.post { onReconnected() }
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching {
                        val msg = JSONObject(text)
                        val evt = msg.optString("event")
                        if (evt == "broadcast") {
                            val bPayload = msg.optJSONObject("payload") ?: return
                            if (bPayload.optString("event") == "typing") {
                                val inner = bPayload.optJSONObject("payload") ?: return
                                handler.post { onTypingEvent(inner) }
                            }
                            return
                        }
                        if (evt != "postgres_changes") return
                        val data = msg.optJSONObject("payload")?.optJSONObject("data") ?: return
                        val table = data.optString("table")
                        val changeType = data.optString("type").uppercase()
                        val record = data.optJSONObject("record") ?: return
                        when (table) {
                            "notifications" -> handler.post { onNotificationInsert(record) }
                            "messages" -> {
                                val cid = record.optString("conversation_id")
                                if (cid.isNotBlank()) {
                                    // RLS on public.messages already scopes Realtime delivery to authorized members.
                                    // Do NOT drop unknown conversation_ids locally — new DMs & voice notes must arrive.
                                    if (changeType == "UPDATE") {
                                        handler.post { onMessageUpdate(record) }
                                    } else {
                                        handler.post { onMessageInsert(record) }
                                    }
                                }
                            }
                            "call_participants" -> handler.post { onCallChange(record) }
                            "profiles" -> handler.post { onProfileChange(record) }
                            "vibe_sessions" -> {
                                val sid = record.optString("id")
                                val userA = record.optString("user_a")
                                val userB = record.optString("user_b")
                                val activeVibe = activeVibeSessionId
                                val relevant = userA == userId || userB == userId ||
                                    (!activeVibe.isNullOrBlank() && sid == activeVibe)
                                if (relevant) handler.post { onVibeSessionChange(record) }
                            }
                            "vibe_messages" -> {
                                val sid = record.optString("session_id")
                                val senderId = record.optString("sender_id")
                                val activeVibe = activeVibeSessionId
                                val relevant = (!activeVibe.isNullOrBlank() && sid == activeVibe) || senderId == userId
                                if (relevant) handler.post { onVibeMessageInsert(record) }
                            }
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    scheduleReconnect()
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (!closed.get()) scheduleReconnect()
                }
            },
        )
    }

    private fun scheduleReconnect() {
        handler.removeCallbacks(heartbeatRunnable)
        if (closed.get()) return
        val delay = backoffMs
        backoffMs = (backoffMs * 2L).coerceAtMost(12_000L)
        handler.removeCallbacks(reconnectRunnable)
        handler.postDelayed(reconnectRunnable, delay)
    }

    private fun sendJson(obj: JSONObject) {
        runCatching { socket?.send(obj.toString()) }
    }
}
