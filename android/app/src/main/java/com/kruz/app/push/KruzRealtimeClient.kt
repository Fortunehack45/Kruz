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

    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            if (closed.get()) return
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
                                .put("event", "INSERT")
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
                        .put("access_token", accessToken)
                    sendJson(
                        JSONObject()
                            .put("topic", topic)
                            .put("event", "phx_join")
                            .put("payload", joinPayload)
                            .put("ref", refSeq.getAndIncrement().toString()),
                    )
                    handler.removeCallbacks(heartbeatRunnable)
                    handler.postDelayed(heartbeatRunnable, 25_000L)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching {
                        val msg = JSONObject(text)
                        if (msg.optString("event") != "postgres_changes") return
                        val data = msg.optJSONObject("payload")?.optJSONObject("data") ?: return
                        val table = data.optString("table")
                        val record = data.optJSONObject("record") ?: return
                        when (table) {
                            "notifications" -> handler.post { onNotificationInsert(record) }
                            "messages" -> handler.post { onMessageInsert(record) }
                            "call_participants" -> handler.post { onCallChange(record) }
                            "profiles" -> handler.post { onProfileChange(record) }
                            "vibe_sessions" -> handler.post { onVibeSessionChange(record) }
                            "vibe_messages" -> handler.post { onVibeMessageInsert(record) }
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
