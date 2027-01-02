package com.kruz.app.ui.components

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.games.KruzGameEngines
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class GameMeta(val id: String, val label: String, val tag: String, val glyph: String)

private val KRUZ_GAME_LIST = listOf(
    GameMeta("chess", "Chess", "3D 8×8", "♔"),
    GameMeta("tictactoe", "Tic-Tac-Toe", "Quick 3×3", "✕○"),
    GameMeta("connect4", "Connect 4", "6×7 Drop", "●●"),
    GameMeta("checkers", "Checkers", "8×8 Jump", "⛃"),
)

private fun initialBoardJsonFor(gameType: String): JSONObject {
    val obj = JSONObject()
    when (gameType) {
        "chess" -> {
            obj.put("board", JSONArray(KruzGameEngines.initialChessBoard()))
            obj.put("turn", "w")
            obj.put(
                "castling",
                JSONObject().put("wK", true).put("wQ", true).put("bK", true).put("bQ", true),
            )
            obj.put("epSquare", JSONObject.NULL)
            obj.put("lastMove", JSONObject.NULL)
        }
        "checkers" -> {
            obj.put("board", JSONArray(KruzGameEngines.initialCheckersBoard()))
            obj.put("turn", "r")
            obj.put("mustContinueFrom", JSONObject.NULL)
        }
        "connect4" -> {
            obj.put("grid", JSONArray(List(42) { 0 }))
            obj.put("turn", 1)
            obj.put("winCells", JSONObject.NULL)
            obj.put("lastDrop", JSONObject.NULL)
        }
        else -> {
            obj.put("cells", JSONArray(List(9) { "" }))
            obj.put("turn", "X")
            obj.put("winLine", JSONObject.NULL)
        }
    }
    return obj
}

private fun makeLocalAiSession(gameType: String, userId: String): JSONObject =
    JSONObject()
        .put("id", "ai:$gameType")
        .put("game_type", gameType)
        .put("host_id", userId)
        .put("guest_id", "kruz-ai")
        .put("status", "active")
        .put("current_turn_user_id", userId)
        .put("move_count", 0)
        .put("board_state", initialBoardJsonFor(gameType))

private fun parseCastling(boardObj: JSONObject): KruzGameEngines.ChessCastling {
    val c = boardObj.optJSONObject("castling") ?: return KruzGameEngines.ChessCastling()
    return KruzGameEngines.ChessCastling(
        wK = c.optBoolean("wK", true),
        wQ = c.optBoolean("wQ", true),
        bK = c.optBoolean("bK", true),
        bQ = c.optBoolean("bQ", true),
    )
}

private fun castlingToJson(c: KruzGameEngines.ChessCastling): JSONObject =
    JSONObject().put("wK", c.wK).put("wQ", c.wQ).put("bK", c.bK).put("bQ", c.bQ)

private fun optIntOrNull(obj: JSONObject, key: String): Int? =
    if (!obj.has(key) || obj.isNull(key)) null else obj.optInt(key)

private fun parseIntList(arr: JSONArray?): List<Int> = buildList {
    if (arr != null) {
        for (i in 0 until arr.length()) add(arr.optInt(i))
    }
}

/**
 * Dedicated low-latency Supabase Realtime WebSocket listener for a single game session.
 * Delivers opponent moves & rematch restarts in <100ms.
 */
private class KruzGameRealtimeListener(
    private val sessionId: String,
    private val accessToken: String,
    private val onSessionUpdate: (JSONObject) -> Unit,
) {
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val closed = AtomicBoolean(false)
    private val refSeq = AtomicInteger(1)
    private var socket: WebSocket? = null
    private val topic = "realtime:kruz-game-$sessionId"

    private val heartbeat = object : Runnable {
        override fun run() {
            if (closed.get()) return
            runCatching {
                socket?.send(
                    JSONObject()
                        .put("topic", "phoenix")
                        .put("event", "heartbeat")
                        .put("payload", JSONObject())
                        .put("ref", refSeq.getAndIncrement().toString())
                        .toString(),
                )
            }
            mainHandler.postDelayed(this, 22_000L)
        }
    }

    fun start() {
        closed.set(false)
        val wsBase = KruzSupabaseClient.SUPABASE_URL
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
        val url = "$wsBase/realtime/v1/websocket?apikey=${KruzSupabaseClient.PUBLISHABLE_KEY}&vsn=1.0.0"
        socket = client.newWebSocket(
            Request.Builder().url(url).build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val pgChanges = JSONArray().put(
                        JSONObject()
                            .put("event", "UPDATE")
                            .put("schema", "public")
                            .put("table", "game_sessions")
                            .put("filter", "id=eq.$sessionId"),
                    )
                    val payload = JSONObject()
                        .put(
                            "config",
                            JSONObject()
                                .put("broadcast", JSONObject().put("self", false))
                                .put("presence", JSONObject().put("key", ""))
                                .put("postgres_changes", pgChanges),
                        )
                        .put("access_token", accessToken)
                    runCatching {
                        webSocket.send(
                            JSONObject()
                                .put("topic", topic)
                                .put("event", "phx_join")
                                .put("payload", payload)
                                .put("ref", refSeq.getAndIncrement().toString())
                                .toString(),
                        )
                    }
                    mainHandler.removeCallbacks(heartbeat)
                    mainHandler.postDelayed(heartbeat, 22_000L)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching {
                        val msg = JSONObject(text)
                        if (msg.optString("event") != "postgres_changes") return
                        val rec = msg.optJSONObject("payload")?.optJSONObject("data")?.optJSONObject("record") ?: return
                        mainHandler.post { onSessionUpdate(rec) }
                    }
                }
            },
        )
    }

    fun stop() {
        closed.set(true)
        mainHandler.removeCallbacks(heartbeat)
        runCatching { socket?.close(1000, "closed") }
        socket = null
        runCatching { client.dispatcher.executorService.shutdown() }
    }
}

/**
 * High-contrast sculpted 3D Staunton chess pieces rendered on Canvas.
 * White pieces: warm ivory gradient (#FFFDF7 -> #C8BBA6) + crisp dark espresso outline (#1A1410).
 * Black pieces: deep obsidian slate gradient (#3B3D4C -> #09090D) + champagne-ivory rim (#F3E7D3).
 * Eliminates every light-on-bright and dark-on-dark contrast defect.
 */
@Composable
private fun KruzChessPieceCanvas(
    piece: String,
    modifier: Modifier = Modifier,
) {
    if (piece.isEmpty()) return
    val isWhite = piece.first().isUpperCase()
    val kind = piece.uppercase()
    val fillBrush = remember(isWhite) {
        if (isWhite) {
            Brush.verticalGradient(listOf(Color(0xFFFFFDF8), Color(0xFFF0E6D5), Color(0xFFC5B7A1)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFF404254), Color(0xFF1A1B24), Color(0xFF09090E)))
        }
    }
    val strokeColor = if (isWhite) Color(0xFF1A1410) else Color(0xFFF3E7D3)
    val detailColor = if (isWhite) Color(0xFF6B5342) else Color(0xFFC9B79B)
    val highlightColor = if (isWhite) Color.White.copy(alpha = 0.72f) else Color(0xFF94A3B8).copy(alpha = 0.42f)

    Canvas(modifier = modifier) {
        val sx = size.width / 45f
        val sy = size.height / 45f
        val sw = (if (isWhite) 1.9f else 1.6f) * minOf(sx, sy)
        val thinSw = 1.25f * minOf(sx, sy)
        scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero) {
            // Ground contact shadow
            drawOval(
                color = Color.Black.copy(alpha = 0.34f),
                topLeft = Offset(9f, 37.5f),
                size = Size(27f, 5.5f),
            )
            when (kind) {
                "P" -> {
                    val p = Path().apply {
                        moveTo(12.5f, 39f)
                        lineTo(32.5f, 39f)
                        cubicTo(32.5f, 34.5f, 29f, 31.8f, 27f, 29.5f)
                        cubicTo(29.5f, 27.2f, 29.8f, 23.5f, 26.8f, 21f)
                        cubicTo(28.8f, 19.6f, 29.8f, 17f, 29.8f, 14.8f)
                        cubicTo(29.8f, 10.6f, 26.5f, 7.4f, 22.5f, 7.4f)
                        cubicTo(18.5f, 7.4f, 15.2f, 10.6f, 15.2f, 14.8f)
                        cubicTo(15.2f, 17f, 16.2f, 19.6f, 18.2f, 21f)
                        cubicTo(15.2f, 23.5f, 15.5f, 27.2f, 18f, 29.5f)
                        cubicTo(16f, 31.8f, 12.5f, 34.5f, 12.5f, 39f)
                        close()
                    }
                    drawPath(p, brush = fillBrush)
                    drawPath(p, color = strokeColor, style = Stroke(width = sw / minOf(sx, sy), join = StrokeJoin.Round))
                    drawOval(color = highlightColor, topLeft = Offset(17.8f, 10.4f), size = Size(4.8f, 3.2f))
                }
                "R" -> {
                    val p = Path().apply {
                        moveTo(10f, 39f)
                        lineTo(35f, 39f)
                        lineTo(35f, 35.4f)
                        lineTo(31.2f, 32.4f)
                        lineTo(31.2f, 18f)
                        lineTo(34.2f, 15f)
                        lineTo(34.2f, 9f)
                        lineTo(29.5f, 9f)
                        lineTo(29.5f, 12.5f)
                        lineTo(25.2f, 12.5f)
                        lineTo(25.2f, 9f)
                        lineTo(19.8f, 9f)
                        lineTo(19.8f, 12.5f)
                        lineTo(15.5f, 12.5f)
                        lineTo(15.5f, 9f)
                        lineTo(10.8f, 9f)
                        lineTo(10.8f, 15f)
                        lineTo(13.8f, 18f)
                        lineTo(13.8f, 32.4f)
                        lineTo(10f, 35.4f)
                        close()
                    }
                    drawPath(p, brush = fillBrush)
                    drawPath(p, color = strokeColor, style = Stroke(width = sw / minOf(sx, sy), join = StrokeJoin.Round))
                    drawLine(detailColor, Offset(13.8f, 18f), Offset(31.2f, 18f), strokeWidth = thinSw / minOf(sx, sy))
                    drawLine(detailColor, Offset(13.8f, 32.4f), Offset(31.2f, 32.4f), strokeWidth = thinSw / minOf(sx, sy))
                    drawRoundRect(highlightColor, Offset(16.5f, 19.6f), Size(4f, 11f), CornerRadius(2f, 2f))
                }
                "N" -> {
                    val p = Path().apply {
                        moveTo(11.5f, 39f)
                        lineTo(34.5f, 39f)
                        cubicTo(34.5f, 34.5f, 31.5f, 32.2f, 31.5f, 28f)
                        cubicTo(31.5f, 20.5f, 32.5f, 12.5f, 24f, 8.5f)
                        lineTo(20.5f, 6.5f)
                        lineTo(19.2f, 10.2f)
                        cubicTo(16f, 11.2f, 13f, 13.8f, 10.8f, 18.8f)
                        cubicTo(9.8f, 21.1f, 10.2f, 23.6f, 12.8f, 24.1f)
                        cubicTo(15f, 24.5f, 16.5f, 22.8f, 18f, 21.8f)
                        lineTo(19.8f, 21.2f)
                        cubicTo(18.5f, 26f, 14f, 29.8f, 11.5f, 35.5f)
                        close()
                    }
                    drawPath(p, brush = fillBrush)
                    drawPath(p, color = strokeColor, style = Stroke(width = sw / minOf(sx, sy), join = StrokeJoin.Round))
                    drawCircle(strokeColor, radius = 1.6f, center = Offset(17.8f, 14.5f))
                    drawLine(detailColor, Offset(12.2f, 36.2f), Offset(33.8f, 36.2f), strokeWidth = thinSw / minOf(sx, sy))
                }
                "B" -> {
                    val p = Path().apply {
                        moveTo(11.8f, 39f)
                        lineTo(33.2f, 39f)
                        lineTo(32.2f, 35.4f)
                        cubicTo(29f, 33.4f, 27f, 31f, 26.8f, 28.5f)
                        cubicTo(30f, 24.5f, 31f, 19f, 27.2f, 13.8f)
                        cubicTo(25.8f, 11.9f, 24.2f, 10.4f, 22.5f, 9.6f)
                        cubicTo(20.8f, 10.4f, 19.2f, 11.9f, 17.8f, 13.8f)
                        cubicTo(14f, 19f, 15f, 24.5f, 18.2f, 28.5f)
                        cubicTo(18f, 31f, 16f, 33.4f, 12.8f, 35.4f)
                        close()
                    }
                    drawPath(p, brush = fillBrush)
                    drawPath(p, color = strokeColor, style = Stroke(width = sw / minOf(sx, sy), join = StrokeJoin.Round))
                    drawCircle(brush = fillBrush, radius = 2.6f, center = Offset(22.5f, 7.4f))
                    drawCircle(color = strokeColor, radius = 2.6f, center = Offset(22.5f, 7.4f), style = Stroke(width = thinSw / minOf(sx, sy)))
                    drawLine(detailColor, Offset(22.5f, 16.5f), Offset(22.5f, 25.5f), strokeWidth = thinSw / minOf(sx, sy))
                    drawLine(detailColor, Offset(19f, 21f), Offset(26f, 21f), strokeWidth = thinSw / minOf(sx, sy))
                    drawOval(highlightColor, topLeft = Offset(17.5f, 13.5f), size = Size(3.6f, 6.4f))
                }
                "Q" -> {
                    val p = Path().apply {
                        moveTo(10f, 39f)
                        lineTo(35f, 39f)
                        lineTo(33.2f, 34f)
                        cubicTo(32f, 30.8f, 31f, 28.8f, 30.8f, 26.8f)
                        lineTo(35.5f, 14f)
                        lineTo(27.8f, 22.2f)
                        lineTo(22.5f, 11.2f)
                        lineTo(17.2f, 22.2f)
                        lineTo(9.5f, 14f)
                        lineTo(14.2f, 26.8f)
                        cubicTo(14f, 28.8f, 13f, 30.8f, 11.8f, 34f)
                        close()
                    }
                    drawPath(p, brush = fillBrush)
                    drawPath(p, color = strokeColor, style = Stroke(width = sw / minOf(sx, sy), join = StrokeJoin.Round))
                    listOf(Offset(8.6f, 12.2f) to 2.2f, Offset(22.5f, 8.4f) to 2.5f, Offset(36.4f, 12.2f) to 2.2f).forEach { (pt, r) ->
                        drawCircle(brush = fillBrush, radius = r, center = pt)
                        drawCircle(color = strokeColor, radius = r, center = pt, style = Stroke(width = thinSw / minOf(sx, sy)))
                    }
                    drawLine(detailColor, Offset(13.2f, 31.8f), Offset(31.8f, 31.8f), strokeWidth = thinSw / minOf(sx, sy))
                    drawLine(detailColor, Offset(11.6f, 35.6f), Offset(33.4f, 35.6f), strokeWidth = thinSw / minOf(sx, sy))
                }
                "K" -> {
                    val p = Path().apply {
                        moveTo(10.5f, 39f)
                        lineTo(34.5f, 39f)
                        lineTo(33f, 34f)
                        cubicTo(32.2f, 31.5f, 31.5f, 29.5f, 31.5f, 27.8f)
                        cubicTo(35.5f, 24f, 37.5f, 17f, 33f, 13f)
                        cubicTo(29.5f, 10f, 25f, 12f, 22.5f, 16.5f)
                        cubicTo(20f, 12f, 15.5f, 10f, 12f, 13f)
                        cubicTo(7.5f, 17f, 9.5f, 24f, 13.5f, 27.8f)
                        cubicTo(13.5f, 29.5f, 12.8f, 31.5f, 12f, 34f)
                        close()
                    }
                    drawLine(strokeColor, Offset(22.5f, 4.2f), Offset(22.5f, 11.2f), strokeWidth = 2.6f, cap = StrokeCap.Round)
                    drawLine(strokeColor, Offset(19f, 7.3f), Offset(26f, 7.3f), strokeWidth = 2.6f, cap = StrokeCap.Round)
                    drawPath(p, brush = fillBrush)
                    drawPath(p, color = strokeColor, style = Stroke(width = sw / minOf(sx, sy), join = StrokeJoin.Round))
                    drawLine(detailColor, Offset(13.5f, 28f), Offset(31.5f, 28f), strokeWidth = thinSw / minOf(sx, sy))
                    drawLine(detailColor, Offset(12f, 34.4f), Offset(33f, 34.4f), strokeWidth = thinSw / minOf(sx, sy))
                    drawOval(highlightColor, topLeft = Offset(13.5f, 15f), size = Size(4.2f, 6.8f))
                }
            }
        }
    }
}

private data class ConfettiParticle(
    val x0: Float,
    val y0: Float,
    val vx: Float,
    val vy: Float,
    val size: Float,
    val rot0: Float,
    val vrot: Float,
    val color: Color,
)

@Composable
private fun VictoryConfettiOverlay(active: Boolean) {
    if (!active) return
    val particles = remember {
        val colors = listOf(Color(0xFFFF4F04), Color(0xFFFACC15), Color(0xFF22C55E), Color(0xFF38BDF8), Color.White, Color(0xFFFB7185))
        List(56) {
            ConfettiParticle(
                x0 = 0.25f + Random.nextFloat() * 0.5f,
                y0 = 0.32f,
                vx = (Random.nextFloat() - 0.5f) * 0.9f,
                vy = -0.35f - Random.nextFloat() * 0.55f,
                size = 8f + Random.nextFloat() * 10f,
                rot0 = Random.nextFloat() * 360f,
                vrot = (Random.nextFloat() - 0.5f) * 320f,
                color = colors[it % colors.size],
            )
        }
    }
    var tSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) {
        tSec = 0f
        while (tSec < 2.6f) {
            delay(16L)
            tSec += 0.016f
        }
    }
    val alpha = (1f - tSec / 2.6f).coerceIn(0f, 1f)
    if (alpha <= 0.01f) return
    Canvas(modifier = Modifier.fillMaxSize()) {
        for (pt in particles) {
            val px = (pt.x0 + pt.vx * tSec) * size.width
            val py = (pt.y0 + pt.vy * tSec + 0.55f * tSec * tSec) * size.height
            rotate(degrees = pt.rot0 + pt.vrot * tSec, pivot = Offset(px, py)) {
                drawRect(
                    color = pt.color.copy(alpha = alpha),
                    topLeft = Offset(px - pt.size * 0.5f, py - pt.size * 0.3f),
                    size = Size(pt.size, pt.size * 0.6f),
                )
            }
        }
    }
}

private fun gameSubtitle(id: String): String = when (id) {
    "chess" -> "8×8 · Full tournament rules"
    "tictactoe" -> "3×3 · Quick rounds"
    "connect4" -> "7×6 · Drop four in a row"
    "checkers" -> "8×8 · Forced jumps & kings"
    else -> "Campus match"
}

/**
 * Crisp 52dp Canvas miniature board preview replacing raw Unicode glyphs.
 */
@Composable
private fun KruzMiniGamePreview(
    gameId: String,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .border(
                1.dp,
                when (gameId) {
                    "chess", "checkers" -> Color(0xFF4A2F1C).copy(alpha = 0.55f)
                    "connect4" -> Color(0xFF93C5FD).copy(alpha = 0.22f)
                    else -> p.borderHairline
                },
                RoundedCornerShape(10.dp),
            ),
    ) {
        val w = size.width
        val h = size.height
        when (gameId) {
            "chess" -> {
                val cell = w / 4f
                for (r in 0 until 4) {
                    for (c in 0 until 4) {
                        val dark = (r + c) % 2 == 1
                        drawRect(
                            color = if (dark) Color(0xFF8B5E3C) else Color(0xFFF0E4CE),
                            topLeft = Offset(c * cell, r * cell),
                            size = Size(cell, cell),
                        )
                    }
                }
                drawRect(
                    color = Color(0xFFC9B963).copy(alpha = 0.58f),
                    topLeft = Offset(cell, cell * 2f),
                    size = Size(cell, cell),
                )
                // White piece silhouette
                val wc = Offset(cell * 1.5f, cell * 2.5f)
                drawCircle(Color(0xFFFFFDF7), radius = cell * 0.30f, center = wc)
                drawCircle(Color(0xFF1E1610), radius = cell * 0.30f, center = wc, style = Stroke(width = 1.6f))
                // Black piece silhouette
                val bc = Offset(cell * 2.5f, cell * 1.5f)
                drawCircle(Color(0xFF181920), radius = cell * 0.30f, center = bc)
                drawCircle(Color(0xFFF0E4CE), radius = cell * 0.30f, center = bc, style = Stroke(width = 1.4f))
                // Corner pawn
                val pc = Offset(cell * 0.5f, cell * 0.5f)
                drawCircle(Color(0xFF181920), radius = cell * 0.20f, center = pc)
                drawCircle(Color(0xFFF0E4CE), radius = cell * 0.20f, center = pc, style = Stroke(width = 1.1f))
            }
            "checkers" -> {
                val cell = w / 4f
                for (r in 0 until 4) {
                    for (c in 0 until 4) {
                        val dark = (r + c) % 2 == 1
                        drawRect(
                            color = if (dark) Color(0xFF8B5E3C) else Color(0xFFF0E4CE),
                            topLeft = Offset(c * cell, r * cell),
                            size = Size(cell, cell),
                        )
                    }
                }
                listOf(Offset(1.5f, 0.5f), Offset(3.5f, 0.5f)).forEach { pt ->
                    val c = Offset(pt.x * cell, pt.y * cell)
                    drawCircle(Color(0xFF1D2028), radius = cell * 0.33f, center = c)
                    drawCircle(Color(0xFFE7DCC8), radius = cell * 0.33f, center = c, style = Stroke(width = 1.5f))
                }
                listOf(Offset(0.5f, 3.5f), Offset(2.5f, 3.5f)).forEach { pt ->
                    val c = Offset(pt.x * cell, pt.y * cell)
                    drawCircle(Color(0xFFC83E2B), radius = cell * 0.33f, center = c)
                    drawCircle(Color(0xFFFFF7ED), radius = cell * 0.33f, center = c, style = Stroke(width = 1.5f))
                }
                val kc = Offset(1.5f * cell, 2.5f * cell)
                drawCircle(Color(0xFFC83E2B), radius = cell * 0.33f, center = kc)
                drawCircle(Color(0xFFFACC15), radius = cell * 0.33f, center = kc, style = Stroke(width = 1.9f))
            }
            "connect4" -> {
                drawRect(color = Color(0xFF142B4D), size = size)
                val cols = 5
                val rows = 4
                val dx = w / (cols + 0.5f)
                val dy = h / (rows + 0.7f)
                val rad = minOf(dx, dy) * 0.36f
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val color = when {
                            (r == 3 && c == 1) || (r == 3 && c == 3) || (r == 2 && c == 2) -> Color(0xFFFF4F04)
                            (r == 3 && c == 2) || (r == 2 && c == 3) || (r == 1 && c == 2) -> Color(0xFFF59E0B)
                            else -> Color(0xFF091426)
                        }
                        drawCircle(
                            color = color,
                            radius = rad,
                            center = Offset((c + 0.75f) * dx, (r + 0.85f) * dy),
                        )
                    }
                }
            }
            else -> {
                drawRect(color = p.bgSubtle, size = size)
                val lineColor = p.inkMuted.copy(alpha = 0.45f)
                val sw = w * 0.032f
                drawLine(lineColor, Offset(w * 0.36f, h * 0.14f), Offset(w * 0.36f, h * 0.86f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(lineColor, Offset(w * 0.64f, h * 0.14f), Offset(w * 0.64f, h * 0.86f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(lineColor, Offset(w * 0.14f, h * 0.36f), Offset(w * 0.86f, h * 0.36f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(lineColor, Offset(w * 0.14f, h * 0.64f), Offset(w * 0.86f, h * 0.64f), strokeWidth = sw, cap = StrokeCap.Round)
                val msw = w * 0.048f
                drawLine(Color(0xFFFF4F04), Offset(w * 0.19f, h * 0.19f), Offset(w * 0.29f, h * 0.29f), strokeWidth = msw, cap = StrokeCap.Round)
                drawLine(Color(0xFFFF4F04), Offset(w * 0.29f, h * 0.19f), Offset(w * 0.19f, h * 0.29f), strokeWidth = msw, cap = StrokeCap.Round)
                drawLine(Color(0xFFFF4F04), Offset(w * 0.45f, h * 0.45f), Offset(w * 0.55f, h * 0.55f), strokeWidth = msw, cap = StrokeCap.Round)
                drawLine(Color(0xFFFF4F04), Offset(w * 0.55f, h * 0.45f), Offset(w * 0.45f, h * 0.55f), strokeWidth = msw, cap = StrokeCap.Round)
                drawCircle(Color(0xFFEAB308), radius = w * 0.068f, center = Offset(w * 0.75f, h * 0.24f), style = Stroke(width = msw))
                drawCircle(Color(0xFFEAB308), radius = w * 0.068f, center = Offset(w * 0.24f, h * 0.75f), style = Stroke(width = msw))
            }
        }
    }
}

/**
 * Flush player identity strip placed directly above (opponent) and below (you) each board.
 */
@Composable
private fun KruzPlayerStrip(
    name: String,
    isActive: Boolean,
    swatchColor: Color,
    swatchBorderColor: Color,
    captured: List<String> = emptyList(),
    materialAdv: Int = 0,
    showCheckBadge: Boolean = false,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 28.dp)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f, fill = false),
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(swatchColor)
                    .border(1.dp, swatchBorderColor, RoundedCornerShape(3.dp)),
            )
            Text(
                text = name,
                color = if (isActive) p.inkPrimary else p.inkSecondary,
                fontSize = 13.5.sp,
                fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isActive) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF4F04)),
                )
            }
            if (showCheckBadge) {
                Text(
                    text = "CHECK",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFFDC2626))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            captured.take(10).forEach { cp ->
                KruzChessPieceCanvas(cp, modifier = Modifier.size(17.dp))
            }
            if (materialAdv > 0) {
                Text(
                    text = " +$materialAdv",
                    color = p.inkSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/**
 * Full-screen standalone Kruz Games page — clean editorial Kruz × Lichess aesthetic.
 */
@Composable
fun KruzGamesHubSheet(
    campus: String,
    conversationId: String? = null,
    opponentId: String? = null,
    onOpenGame: (String) -> Unit,
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf("play") }
    var boardGame by remember { mutableStateOf("chess") }
    var busyType by remember { mutableStateOf<String?>(null) }
    var myGames by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var openGames by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var leaders by remember { mutableStateOf<List<JSONObject>>(emptyList()) }

    BackHandler(onBack = onClose)

    fun toList(arr: JSONArray): List<JSONObject> = buildList {
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { add(it) }
    }

    LaunchedEffect(campus) {
        myGames = toList(KruzSupabaseClient.listMyGames())
        openGames = toList(KruzSupabaseClient.listOpenCampusGames(campus = campus))
    }

    LaunchedEffect(tab, boardGame, campus) {
        if (tab == "board") {
            leaders = toList(KruzSupabaseClient.listGameLeaderboard(boardGame, campus))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .clickable(enabled = false) {}
            .navigationBarsPadding(),
    ) {
        // Editorial header (no random crown icon)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(52.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Games", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    if (conversationId != null) "Send a live challenge" else campus,
                    color = p.inkMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Clean Kruz underlined tab strip
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            listOf(
                "play" to "Play",
                "open" to if (openGames.isNotEmpty()) "Open (${openGames.size})" else "Open",
                "board" to "Rankings",
            ).forEach { (id, lbl) ->
                val active = tab == id
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { tab = id },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.height(40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            lbl,
                            color = if (active) p.inkPrimary else p.inkMuted,
                            fontSize = 13.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(if (active) Color(0xFFFF4F04) else Color.Transparent),
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

        when (tab) {
            "play" -> {
                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    items(KRUZ_GAME_LIST) { g ->
                        val isBusy = busyType == g.id
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                KruzMiniGamePreview(
                                    gameId = g.id,
                                    modifier = Modifier.size(52.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        g.label,
                                        color = p.inkPrimary,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                    Text(
                                        if (isBusy) "Creating match..." else gameSubtitle(g.id),
                                        color = p.inkMuted,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .height(32.dp)
                                            .clip(CircleShape)
                                            .border(1.dp, p.borderHairline, CircleShape)
                                            .clickable { onOpenGame("ai:${g.id}") }
                                            .padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("Solo", color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .height(32.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFFF4F04))
                                            .clickable(enabled = busyType == null) {
                                                busyType = g.id
                                                scope.launch {
                                                    val res = KruzSupabaseClient.createGameSession(
                                                        gameType = g.id,
                                                        guestId = opponentId,
                                                        conversationId = conversationId,
                                                        initialBoard = initialBoardJsonFor(g.id),
                                                    )
                                                    busyType = null
                                                    val sid = res?.optJSONObject("session")?.optString("id").orEmpty()
                                                    if (res?.optBoolean("ok", false) == true && sid.isNotBlank()) {
                                                        onOpenGame(sid)
                                                    } else {
                                                        onToast(res?.optString("error").orEmpty().ifBlank { "Could not start game." })
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 14.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            if (conversationId != null) "Invite" else "Challenge",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        }
                    }

                    if (myGames.isNotEmpty()) {
                        item {
                            Text(
                                "YOUR MATCHES",
                                color = p.inkMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
                            )
                        }
                        items(myGames) { gm ->
                            val sid = gm.optString("id")
                            val gt = gm.optString("game_type")
                            val st = gm.optString("status")
                            val meta = KRUZ_GAME_LIST.firstOrNull { it.id == gt }
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenGame(sid) }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            meta?.label ?: gt.uppercase(),
                                            color = p.inkPrimary,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            "${st.replaceFirstChar { it.uppercase() }} · ${gm.optInt("move_count", 0)} moves",
                                            color = p.inkMuted,
                                            fontSize = 12.sp,
                                        )
                                    }
                                    Text("Resume", color = Color(0xFFFF4F04), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                                HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                            }
                        }
                    }
                }
            }
            "open" -> {
                if (openGames.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text("No open matches in $campus yet.", color = p.inkMuted, fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        items(openGames) { gm ->
                            val sid = gm.optString("id")
                            val gt = gm.optString("game_type")
                            val meta = KRUZ_GAME_LIST.firstOrNull { it.id == gt }
                            val hostObj = gm.optJSONObject("host")
                            val hostHandle = hostObj?.optString("handle").orEmpty().ifBlank { "student" }
                            val hostCampus = hostObj?.optString("campus").orEmpty().ifBlank { campus }
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        KruzMiniGamePreview(gameId = gt, modifier = Modifier.size(46.dp))
                                        Column {
                                            Text(meta?.label ?: gt.uppercase(), color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                            Text("@$hostHandle · $hostCampus", color = p.inkMuted, fontSize = 12.sp)
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                val res = KruzSupabaseClient.acceptGameSession(sid)
                                                if (res?.optBoolean("ok", false) == true) {
                                                    onOpenGame(sid)
                                                } else {
                                                    onToast(res?.optString("error").orEmpty().ifBlank { "Could not join match." })
                                                }
                                            }
                                        },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF4F04)),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                        modifier = Modifier.height(32.dp),
                                    ) {
                                        Text("Join", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                            }
                        }
                    }
                }
            }
            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    KRUZ_GAME_LIST.forEach { g ->
                        val sel = boardGame == g.id
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                                .clip(CircleShape)
                                .background(if (sel) p.inkPrimary else Color.Transparent)
                                .border(1.dp, if (sel) Color.Transparent else p.borderHairline, CircleShape)
                                .clickable { boardGame = g.id },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                g.label.split(" ").first(),
                                color = if (sel) p.bgCanvas else p.inkSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                if (leaders.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text("No ranked matches yet.", color = p.inkMuted, fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        items(leaders.indices.toList()) { idx ->
                            val row = leaders[idx]
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 13.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        Text(
                                            "${idx + 1}",
                                            color = if (idx == 0) Color(0xFFFF4F04) else p.inkMuted,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.width(22.dp),
                                        )
                                        Column {
                                            Text(row.optString("display_name", row.optString("handle", "Student")), color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                            Text("${row.optInt("wins")}W · ${row.optInt("losses")}L · ${row.optInt("draws")}D", color = p.inkMuted, fontSize = 12.sp)
                                        }
                                    }
                                    Text("${row.optInt("rating", 1200)}", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                                HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Full-screen standalone 3D Game Board page — Kruz × Lichess editorial design.
 * Supports instant optimistic moves, Supabase Realtime WS sync (<100ms),
 * Solo vs Kruz AI, Pawn Promotion, Restart/Rematch, and victory confetti.
 */
@Composable
fun KruzGameBoardSheet(
    sessionId: String,
    currentUserId: String,
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val isAiMode = remember(sessionId) { sessionId.startsWith("ai:") }
    val aiGameType = remember(sessionId) { sessionId.removePrefix("ai:").ifBlank { "chess" } }

    var session by remember(sessionId) {
        mutableStateOf<JSONObject?>(if (isAiMode) makeLocalAiSession(aiGameType, currentUserId) else null)
    }
    var selectedIdx by remember(sessionId) { mutableStateOf<Int?>(null) }
    var is3d by remember { mutableStateOf(true) }
    var manualFlip by remember { mutableStateOf(false) }
    var promoPending by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var hideEndOverlay by remember(sessionId) { mutableStateOf(false) }
    var localSeq by remember(sessionId) { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    BackHandler(onBack = onClose)

    // Real-time WebSocket subscription for multiplayer (<100ms) + quiet fallback sync
    DisposableEffect(sessionId, isAiMode) {
        val tok = KruzSupabaseClient.accessToken
        if (isAiMode || tok.isNullOrBlank()) {
            onDispose { }
        } else {
            val listener = KruzGameRealtimeListener(
                sessionId = sessionId,
                accessToken = tok,
                onSessionUpdate = { incoming ->
                    val incMoves = incoming.optInt("move_count", 0)
                    val incStatus = incoming.optString("status")
                    if (incStatus == "active" && incMoves == 0) {
                        hideEndOverlay = false
                    }
                    if (incMoves >= localSeq || incStatus == "finished" || incMoves == 0) {
                        session = incoming
                        localSeq = incMoves
                        selectedIdx = null
                    }
                },
            )
            listener.start()
            onDispose { listener.stop() }
        }
    }

    LaunchedEffect(sessionId, isAiMode) {
        if (isAiMode) {
            session = makeLocalAiSession(aiGameType, currentUserId)
            localSeq = 0
            hideEndOverlay = false
            return@LaunchedEffect
        }
        while (true) {
            val fresh = KruzSupabaseClient.fetchGameSession(sessionId)
            if (fresh != null) {
                val fMoves = fresh.optInt("move_count", 0)
                if (fMoves >= localSeq || fresh.optString("status") == "finished" || fMoves == 0) {
                    session = fresh
                    localSeq = fMoves
                }
            }
            if (fresh?.optString("status") in listOf("finished", "declined", "abandoned")) break
            delay(5000L)
        }
    }

    val cur = session
    val gameType = cur?.optString("game_type").orEmpty()
    val status = cur?.optString("status").orEmpty()
    val hostId = cur?.optString("host_id").orEmpty()
    val guestId = cur?.optString("guest_id").orEmpty()
    val turnUid = cur?.optString("current_turn_user_id").orEmpty()
    val winnerId = cur?.optString("winner_id").orEmpty()
    val reason = cur?.optString("result_reason").orEmpty()
    val moveCount = cur?.optInt("move_count", 0) ?: 0
    val boardObj = cur?.optJSONObject("board_state") ?: JSONObject()
    val isHost = hostId.isNotBlank() && hostId == currentUserId
    val isMyTurn = status == "active" && turnUid == currentUserId
    val opponentId = if (isHost) guestId.ifBlank { null } else hostId.ifBlank { null }
    val meta = KRUZ_GAME_LIST.firstOrNull { it.id == gameType }
    val oppName = if (isAiMode) "Kruz AI" else if (isHost) "Opponent" else "Challenger"

    // Instant local AI response
    LaunchedEffect(isAiMode, status, turnUid, moveCount) {
        if (!isAiMode || status != "active" || turnUid != "kruz-ai" || cur == null) return@LaunchedEffect
        delay(260L)
        val bObj = cur.optJSONObject("board_state") ?: return@LaunchedEffect
        val nextMoveObj: JSONObject? = when (gameType) {
            "chess" -> {
                val arr = bObj.optJSONArray("board") ?: JSONArray()
                val board = List(64) { i -> arr.optString(i, "") }
                val turnC = bObj.optString("turn", "b")
                val cast = parseCastling(bObj)
                val ep = optIntOrNull(bObj, "epSquare")
                val mv = KruzGameEngines.pickBestChessAiMove(board, turnC, cast, ep)
                if (mv != null) {
                    val out = KruzGameEngines.applyChessMove(board, mv.first, mv.second, turnC, cast, ep, 'Q')
                    if (out != null) {
                        val nb = JSONObject()
                            .put("board", JSONArray(out.nextBoard))
                            .put("turn", out.nextTurn)
                            .put("castling", castlingToJson(out.castling))
                            .put("epSquare", out.epSquare ?: JSONObject.NULL)
                            .put("lastMove", JSONArray(listOf(mv.first, mv.second)))
                        JSONObject()
                            .put("board_state", nb)
                            .put("status", if (out.winnerColor != null || out.isDraw) "finished" else "active")
                            .put("current_turn_user_id", if (out.winnerColor != null || out.isDraw) JSONObject.NULL else currentUserId)
                            .put("winner_id", if (out.winnerColor != null) "kruz-ai" else JSONObject.NULL)
                            .put("result_reason", out.reason ?: JSONObject.NULL)
                    } else null
                } else null
            }
            "checkers" -> {
                val arr = bObj.optJSONArray("board") ?: JSONArray()
                val board = List(64) { i -> arr.optString(i, "") }
                val turnS = bObj.optString("turn", "b")
                val mustFrom = optIntOrNull(bObj, "mustContinueFrom")
                val mv = KruzGameEngines.pickBestCheckersAiMove(board, turnS, mustFrom)
                if (mv != null) {
                    val out = KruzGameEngines.applyCheckersMove(board, mv.first, mv.second, turnS, mustFrom)
                    if (out != null) {
                        val keepAi = out.mustContinueFrom != null && out.winnerSide == null
                        val nb = JSONObject()
                            .put("board", JSONArray(out.nextBoard))
                            .put("turn", out.nextTurn)
                            .put("mustContinueFrom", out.mustContinueFrom ?: JSONObject.NULL)
                        JSONObject()
                            .put("board_state", nb)
                            .put("status", if (out.winnerSide != null) "finished" else "active")
                            .put("current_turn_user_id", if (out.winnerSide != null) JSONObject.NULL else if (keepAi) "kruz-ai" else currentUserId)
                            .put("winner_id", if (out.winnerSide != null) "kruz-ai" else JSONObject.NULL)
                            .put("result_reason", if (out.winnerSide != null) "capture_all" else JSONObject.NULL)
                    } else null
                } else null
            }
            "connect4" -> {
                val arr = bObj.optJSONArray("grid") ?: JSONArray()
                val grid = List(42) { i -> arr.optInt(i, 0) }
                val turnP = bObj.optInt("turn", 2)
                val col = KruzGameEngines.pickBestConnect4AiCol(grid, turnP)
                if (col != null) {
                    val r = KruzGameEngines.connect4DropRow(grid, col)
                    if (r >= 0) {
                        val next = grid.toMutableList()
                        next[r * 7 + col] = turnP
                        val winCells = KruzGameEngines.connect4WinningCells(next, r, col)
                        val won = winCells.size >= 4
                        val full = next.none { it == 0 }
                        val nb = JSONObject()
                            .put("grid", JSONArray(next))
                            .put("turn", if (turnP == 1) 2 else 1)
                            .put("winCells", if (won) JSONArray(winCells) else JSONObject.NULL)
                            .put("lastDrop", JSONArray(listOf(r, col)))
                        JSONObject()
                            .put("board_state", nb)
                            .put("status", if (won || full) "finished" else "active")
                            .put("current_turn_user_id", if (won || full) JSONObject.NULL else currentUserId)
                            .put("winner_id", if (won) "kruz-ai" else JSONObject.NULL)
                            .put("result_reason", if (won) "connect4" else if (full) "draw" else JSONObject.NULL)
                    } else null
                } else null
            }
            else -> {
                val arr = bObj.optJSONArray("cells") ?: JSONArray()
                val cells = List(9) { i -> arr.optString(i, "") }
                val turnM = bObj.optString("turn", "O")
                val idx = KruzGameEngines.pickBestTttAiCell(cells, turnM)
                if (idx != null) {
                    val next = cells.toMutableList()
                    next[idx] = turnM
                    val winLine = KruzGameEngines.tttWinningLine(next)
                    val won = winLine.isNotEmpty()
                    val full = next.none { it.isEmpty() }
                    val nb = JSONObject()
                        .put("cells", JSONArray(next))
                        .put("turn", if (turnM == "X") "O" else "X")
                        .put("winLine", if (won) JSONArray(winLine) else JSONObject.NULL)
                    JSONObject()
                        .put("board_state", nb)
                        .put("status", if (won || full) "finished" else "active")
                        .put("current_turn_user_id", if (won || full) JSONObject.NULL else currentUserId)
                        .put("winner_id", if (won) "kruz-ai" else JSONObject.NULL)
                        .put("result_reason", if (won) "three_in_a_row" else if (full) "draw" else JSONObject.NULL)
                } else null
            }
        }
        if (nextMoveObj != null) {
            val updated = JSONObject(cur.toString())
                .put("board_state", nextMoveObj.optJSONObject("board_state"))
                .put("status", nextMoveObj.optString("status", "active"))
                .put("current_turn_user_id", nextMoveObj.opt("current_turn_user_id"))
                .put("winner_id", nextMoveObj.opt("winner_id"))
                .put("result_reason", nextMoveObj.opt("result_reason"))
                .put("move_count", moveCount + 1)
            session = updated
            localSeq = moveCount + 1
            if (updated.optString("status") == "finished") hideEndOverlay = false
        }
    }

    // 0ms optimistic move commit
    fun sendMove(
        nextBoard: JSONObject,
        moveJson: JSONObject,
        nextTurn: String?,
        winner: String?,
        moveReason: String?,
        isDraw: Boolean,
    ) {
        if (!isMyTurn || cur == null) return
        val prevSnapshot = JSONObject(cur.toString())
        val prevSeq = localSeq
        val nextCount = moveCount + 1
        val ended = winner != null || isDraw

        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        selectedIdx = null
        promoPending = null
        localSeq = nextCount

        val optimistic = JSONObject(cur.toString())
            .put("board_state", nextBoard)
            .put("status", if (ended) "finished" else "active")
            .put("current_turn_user_id", nextTurn ?: JSONObject.NULL)
            .put("winner_id", winner ?: JSONObject.NULL)
            .put("result_reason", moveReason ?: JSONObject.NULL)
            .put("move_count", nextCount)
        session = optimistic
        if (ended) hideEndOverlay = false

        if (isAiMode) return
        busy = true
        scope.launch {
            val res = KruzSupabaseClient.submitGameMove(sessionId, moveJson, nextBoard, nextTurn, winner, moveReason, isDraw)
            busy = false
            if (res?.optBoolean("ok", false) == true) {
                res.optJSONObject("session")?.let { session = it }
            } else {
                session = prevSnapshot
                localSeq = prevSeq
                onToast(res?.optString("error").orEmpty().ifBlank { "Move failed." })
            }
        }
    }

    fun handleRestart() {
        selectedIdx = null
        promoPending = null
        hideEndOverlay = false
        if (isAiMode) {
            session = makeLocalAiSession(aiGameType, currentUserId)
            localSeq = 0
            onToast("New game started")
            return
        }
        if (guestId.isBlank()) {
            onToast("Waiting for opponent to join first.")
            return
        }
        scope.launch {
            val res = KruzSupabaseClient.restartGameSession(sessionId, initialBoardJsonFor(gameType))
            if (res?.optBoolean("ok", false) == true) {
                res.optJSONObject("session")?.let { session = it }
                localSeq = 0
                onToast("Match restarted!")
            } else {
                onToast(res?.optString("error").orEmpty().ifBlank { "Could not restart match." })
            }
        }
    }

    fun commitChessMove(from: Int, to: Int, promoChar: Char = 'Q') {
        val arr = boardObj.optJSONArray("board") ?: JSONArray()
        val board = List(64) { i -> arr.optString(i, "") }
        val turnColor = boardObj.optString("turn", "w")
        val myColor = if (isHost) "w" else "b"
        val cast = parseCastling(boardObj)
        val ep = optIntOrNull(boardObj, "epSquare")
        val outcome = KruzGameEngines.applyChessMove(board, from, to, turnColor, cast, ep, promoChar) ?: return
        val nb = JSONObject()
            .put("board", JSONArray(outcome.nextBoard))
            .put("turn", outcome.nextTurn)
            .put("castling", castlingToJson(outcome.castling))
            .put("epSquare", outcome.epSquare ?: JSONObject.NULL)
            .put("lastMove", JSONArray(listOf(from, to)))
        val winUid = outcome.winnerColor?.let { if (it == myColor) currentUserId else opponentId }
        sendMove(
            nextBoard = nb,
            moveJson = JSONObject().put("from", from).put("to", to).put("promotion", promoChar.toString()),
            nextTurn = if (outcome.winnerColor != null || outcome.isDraw) null else opponentId,
            winner = winUid,
            moveReason = outcome.reason,
            isDraw = outcome.isDraw,
        )
    }

    val didWin = status == "finished" && winnerId == currentUserId
    val isDrawEnd = status == "finished" && winnerId.isBlank()
    val endHeadline = when {
        status != "finished" -> ""
        reason == "checkmate" -> "Checkmate"
        reason == "stalemate" -> "Stalemate"
        reason == "insufficient_material" -> "Draw"
        isDrawEnd -> "Draw"
        didWin -> "You won"
        else -> "You lost"
    }
    val endSubline = when {
        status != "finished" -> ""
        reason == "checkmate" -> if (didWin) "You won by checkmate" else "Opponent won by checkmate"
        reason == "stalemate" -> "No legal moves left"
        reason == "insufficient_material" -> "Insufficient material"
        isDrawEnd -> "Match ended in a draw"
        else -> "${meta?.label ?: "Match"} · $moveCount moves"
    }
    val contextSubtitle = when {
        cur == null -> "Loading..."
        status == "waiting" -> "Waiting for opponent"
        status == "finished" -> "$endHeadline · $moveCount moves"
        isAiMode && turnUid == "kruz-ai" -> "AI thinking..."
        isAiMode -> "vs Kruz AI · Move $moveCount"
        else -> "Move $moveCount"
    }

    val boardTiltDeg by animateFloatAsState(
        targetValue = if (is3d) 17f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 260f),
        label = "boardTilt",
    )

    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas).clickable(enabled = false) {}) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            // Minimalist 52dp top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(52.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onClose),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text(
                            meta?.label ?: "Game",
                            color = p.inkPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            contextSubtitle,
                            color = p.inkMuted,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (is3d) p.bgSubtle else Color.Transparent)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(8.dp))
                            .clickable { is3d = !is3d }
                            .padding(horizontal = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (is3d) "3D" else "2D", color = p.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                    if (gameType == "chess" || gameType == "checkers") {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { manualFlip = !manualFlip },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.ArrowsLeftRightBold, contentDescription = "Flip", tint = p.inkSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { handleRestart() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.RepeatBold, contentDescription = "New game", tint = p.inkSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

            if (cur == null) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("Loading board...", color = p.inkMuted, fontSize = 14.sp)
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 14.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (status == "waiting" && !isHost) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val res = KruzSupabaseClient.acceptGameSession(sessionId)
                                    if (res?.optBoolean("ok", false) == true) {
                                        res.optJSONObject("session")?.let { session = it }
                                    } else {
                                        onToast(res?.optString("error").orEmpty().ifBlank { "Could not join game." })
                                    }
                                }
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF4F04)),
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                        ) {
                            Text("Accept Challenge", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Spacer(Modifier.height(1.dp))
                    }

                    // Centered Board with flush opponent / player strips (no redundant status card)
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (gameType) {
                            "tictactoe" -> {
                                val arr = boardObj.optJSONArray("cells") ?: JSONArray()
                                val cells = List(9) { i -> arr.optString(i, "") }
                                val turnMark = boardObj.optString("turn", "X")
                                val winLine = parseIntList(boardObj.optJSONArray("winLine")).toSet()
                                Column(
                                    modifier = Modifier.fillMaxWidth(0.88f),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    KruzPlayerStrip(
                                        name = oppName,
                                        isActive = status == "active" && !isMyTurn,
                                        swatchColor = if (isHost) Color(0xFFEAB308) else Color(0xFFFF4F04),
                                        swatchBorderColor = p.borderHairline,
                                    )
                                    // Minimalist architectural hairline 3×3 grid
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .graphicsLayer {
                                                rotationX = boardTiltDeg * 0.65f
                                                cameraDistance = 12f * density
                                            },
                                    ) {
                                        for (r in 0 until 3) {
                                            Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                                for (c in 0 until 3) {
                                                    val idx = r * 3 + c
                                                    val mark = cells[idx]
                                                    val isWin = idx in winLine
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .fillMaxHeight()
                                                            .background(if (isWin) Color(0xFFFF4F04).copy(alpha = 0.12f) else Color.Transparent)
                                                            .clickable(enabled = isMyTurn && mark.isEmpty()) {
                                                                val next = cells.toMutableList()
                                                                next[idx] = turnMark
                                                                val wl = KruzGameEngines.tttWinningLine(next)
                                                                val won = wl.isNotEmpty()
                                                                val full = next.none { it.isEmpty() }
                                                                val nb = JSONObject()
                                                                    .put("cells", JSONArray(next))
                                                                    .put("turn", if (turnMark == "X") "O" else "X")
                                                                    .put("winLine", if (won) JSONArray(wl) else JSONObject.NULL)
                                                                sendMove(
                                                                    nextBoard = nb,
                                                                    moveJson = JSONObject().put("cell", idx).put("mark", turnMark),
                                                                    nextTurn = if (won || full) null else opponentId,
                                                                    winner = if (won) currentUserId else null,
                                                                    moveReason = if (won) "three_in_a_row" else if (full) "draw" else null,
                                                                    isDraw = !won && full,
                                                                )
                                                            },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        if (c < 2) {
                                                            Box(
                                                                Modifier
                                                                    .align(Alignment.CenterEnd)
                                                                    .fillMaxHeight()
                                                                    .width(2.dp)
                                                                    .background(p.borderHairline),
                                                            )
                                                        }
                                                        if (r < 2) {
                                                            Box(
                                                                Modifier
                                                                    .align(Alignment.BottomCenter)
                                                                    .fillMaxWidth()
                                                                    .height(2.dp)
                                                                    .background(p.borderHairline),
                                                            )
                                                        }
                                                        if (mark == "X") {
                                                            Canvas(modifier = Modifier.fillMaxSize(0.5f)) {
                                                                drawLine(Color(0xFFFF4F04), Offset(0f, 0f), Offset(size.width, size.height), strokeWidth = 14f, cap = StrokeCap.Round)
                                                                drawLine(Color(0xFFFF4F04), Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = 14f, cap = StrokeCap.Round)
                                                            }
                                                        } else if (mark == "O") {
                                                            Canvas(modifier = Modifier.fillMaxSize(0.5f)) {
                                                                drawCircle(Color(0xFFEAB308), style = Stroke(width = 14f))
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    KruzPlayerStrip(
                                        name = "You",
                                        isActive = isMyTurn,
                                        swatchColor = if (isHost) Color(0xFFFF4F04) else Color(0xFFEAB308),
                                        swatchBorderColor = p.borderHairline,
                                    )
                                }
                            }
                            "connect4" -> {
                                val arr = boardObj.optJSONArray("grid") ?: JSONArray()
                                val grid = List(42) { i -> arr.optInt(i, 0) }
                                val turnP = boardObj.optInt("turn", 1)
                                val winCells = parseIntList(boardObj.optJSONArray("winCells")).toSet()
                                val lastDrop = boardObj.optJSONArray("lastDrop")?.let { it.optInt(0, -1) to it.optInt(1, -1) }
                                val myDiscColor = if (isHost) Color(0xFFFF4F04) else Color(0xFFF59E0B)
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    KruzPlayerStrip(
                                        name = oppName,
                                        isActive = status == "active" && !isMyTurn,
                                        swatchColor = if (isHost) Color(0xFFF59E0B) else Color(0xFFFF4F04),
                                        swatchBorderColor = p.borderHairline,
                                    )
                                    // Top column indicator dots
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp).height(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        for (c in 0 until 7) {
                                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                                if (isMyTurn && grid[c] == 0) {
                                                    Box(Modifier.size(6.dp).clip(CircleShape).background(myDiscColor.copy(alpha = 0.72f)))
                                                }
                                            }
                                        }
                                    }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(7f / 6f)
                                            .graphicsLayer {
                                                rotationX = boardTiltDeg * 0.55f
                                                cameraDistance = 12f * density
                                            }
                                            .shadow(if (is3d) 14.dp else 8.dp, RoundedCornerShape(16.dp))
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(Color(0xFF0B192E))
                                            .padding(bottom = if (is3d) 6.dp else 0.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Brush.verticalGradient(listOf(Color(0xFF1A365D), Color(0xFF102442))))
                                            .border(1.dp, Color(0xFF93C5FD).copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        for (r in 0 until 6) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().weight(1f),
                                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            ) {
                                                for (c in 0 until 7) {
                                                    val idx = r * 7 + c
                                                    val v = grid[idx]
                                                    val isWin = idx in winCells
                                                    val isLast = lastDrop != null && lastDrop.first == r && lastDrop.second == c
                                                    val discBrush = when (v) {
                                                        1 -> Brush.radialGradient(listOf(Color(0xFFFF8A50), Color(0xFFFF4F04), Color(0xFFB83400)))
                                                        2 -> Brush.radialGradient(listOf(Color(0xFFFDE68A), Color(0xFFF59E0B), Color(0xFFB45309)))
                                                        else -> Brush.verticalGradient(listOf(Color(0xFF071020), Color(0xFF0E1D34)))
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .fillMaxHeight()
                                                            .aspectRatio(1f)
                                                            .clip(CircleShape)
                                                            .background(discBrush)
                                                            .border(
                                                                if (isWin) 3.dp else if (isLast) 2.dp else 1.dp,
                                                                when {
                                                                    isWin -> Color.White
                                                                    isLast -> Color.White.copy(alpha = 0.72f)
                                                                    else -> Color.Black.copy(alpha = 0.28f)
                                                                },
                                                                CircleShape,
                                                            )
                                                            .clickable(enabled = isMyTurn) {
                                                                val dropR = KruzGameEngines.connect4DropRow(grid, c)
                                                                if (dropR < 0) return@clickable
                                                                val next = grid.toMutableList()
                                                                next[dropR * 7 + c] = turnP
                                                                val wCells = KruzGameEngines.connect4WinningCells(next, dropR, c)
                                                                val won = wCells.size >= 4
                                                                val full = next.none { it == 0 }
                                                                val nb = JSONObject()
                                                                    .put("grid", JSONArray(next))
                                                                    .put("turn", if (turnP == 1) 2 else 1)
                                                                    .put("winCells", if (won) JSONArray(wCells) else JSONObject.NULL)
                                                                    .put("lastDrop", JSONArray(listOf(dropR, c)))
                                                                sendMove(
                                                                    nextBoard = nb,
                                                                    moveJson = JSONObject().put("col", c).put("row", dropR),
                                                                    nextTurn = if (won || full) null else opponentId,
                                                                    winner = if (won) currentUserId else null,
                                                                    moveReason = if (won) "connect4" else if (full) "draw" else null,
                                                                    isDraw = !won && full,
                                                                )
                                                            },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    KruzPlayerStrip(
                                        name = "You",
                                        isActive = isMyTurn,
                                        swatchColor = myDiscColor,
                                        swatchBorderColor = p.borderHairline,
                                    )
                                }
                            }
                            "checkers" -> {
                                val arr = boardObj.optJSONArray("board") ?: JSONArray()
                                val board = List(64) { i -> arr.optString(i, "") }
                                val turnSide = boardObj.optString("turn", "r")
                                val mustFrom = optIntOrNull(boardObj, "mustContinueFrom")
                                val mySide = if (isHost) "r" else "b"
                                val legal = remember(board, turnSide, isMyTurn, mustFrom) {
                                    if (isMyTurn) KruzGameEngines.getLegalCheckersMoves(board, turnSide, mustFrom) else emptyList()
                                }
                                val targets = remember(selectedIdx, legal) {
                                    if (selectedIdx != null) legal.filter { it.first == selectedIdx }.map { it.second }.toSet() else emptySet()
                                }
                                val flip = if (isHost) manualFlip else !manualFlip
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    KruzPlayerStrip(
                                        name = oppName,
                                        isActive = status == "active" && !isMyTurn,
                                        swatchColor = if (isHost) Color(0xFF1D2028) else Color(0xFFC83E2B),
                                        swatchBorderColor = if (isHost) Color(0xFFC8B89A) else Color(0xFFFFF7ED),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .graphicsLayer {
                                                rotationX = boardTiltDeg
                                                cameraDistance = 14f * density
                                            }
                                            .shadow(if (is3d) 16.dp else 8.dp, RoundedCornerShape(10.dp))
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF311E11))
                                            .padding(bottom = if (is3d) 6.dp else 0.dp)
                                            .border(3.dp, Color(0xFF4A2F1C), RoundedCornerShape(10.dp)),
                                    ) {
                                        Column(modifier = Modifier.fillMaxSize()) {
                                            for (dr in 0 until 8) {
                                                Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                                    for (dc in 0 until 8) {
                                                        val r = if (flip) 7 - dr else dr
                                                        val c = if (flip) 7 - dc else dc
                                                        val idx = r * 8 + c
                                                        val dark = (r + c) % 2 == 1
                                                        val piece = board[idx]
                                                        val isSel = selectedIdx == idx
                                                        val isTarget = idx in targets
                                                        val bg = when {
                                                            isSel -> Color(0xFFE5A93C)
                                                            dark -> Color(0xFF8B5E3C)
                                                            else -> Color(0xFFF0E4CE)
                                                        }
                                                        Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .fillMaxHeight()
                                                                .background(bg)
                                                                .clickable(enabled = isMyTurn) {
                                                                    val sel = selectedIdx
                                                                    if (sel != null && isTarget) {
                                                                        val out = KruzGameEngines.applyCheckersMove(board, sel, idx, turnSide, mustFrom)
                                                                        if (out != null) {
                                                                            val keepMe = out.mustContinueFrom != null && out.winnerSide == null
                                                                            val nb = JSONObject()
                                                                                .put("board", JSONArray(out.nextBoard))
                                                                                .put("turn", out.nextTurn)
                                                                                .put("mustContinueFrom", out.mustContinueFrom ?: JSONObject.NULL)
                                                                            sendMove(
                                                                                nextBoard = nb,
                                                                                moveJson = JSONObject().put("from", sel).put("to", idx),
                                                                                nextTurn = if (out.winnerSide != null) null else if (keepMe) currentUserId else opponentId,
                                                                                winner = if (out.winnerSide != null) currentUserId else null,
                                                                                moveReason = if (out.winnerSide != null) "capture_all" else null,
                                                                                isDraw = false,
                                                                            )
                                                                        }
                                                                    } else if (piece.lowercase() == mySide && legal.any { it.first == idx }) {
                                                                        selectedIdx = idx
                                                                    } else {
                                                                        selectedIdx = null
                                                                    }
                                                                },
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            if (isTarget) {
                                                                Box(
                                                                    Modifier
                                                                        .fillMaxSize(0.3f)
                                                                        .aspectRatio(1f)
                                                                        .clip(CircleShape)
                                                                        .background(Color(0x48000000)),
                                                                )
                                                            }
                                                            if (piece.isNotEmpty()) {
                                                                val isRed = piece.lowercase() == "r"
                                                                val isKing = piece.first().isUpperCase()
                                                                Box(
                                                                    modifier = Modifier
                                                                        .fillMaxSize(0.78f)
                                                                        .aspectRatio(1f)
                                                                        .shadow(3.dp, CircleShape)
                                                                        .clip(CircleShape)
                                                                        .background(
                                                                            if (isRed) Brush.radialGradient(listOf(Color(0xFFDF5A47), Color(0xFFC83E2B), Color(0xFF8F2516)))
                                                                            else Brush.radialGradient(listOf(Color(0xFF3A3F4B), Color(0xFF1D2028), Color(0xFF0E1014))),
                                                                        )
                                                                        .border(
                                                                            if (isKing) 2.4.dp else 1.8.dp,
                                                                            if (isKing) Color(0xFFFACC15) else if (isRed) Color(0xFFFCE8E4) else Color(0xFFCFC3AE),
                                                                            CircleShape,
                                                                        )
                                                                        .padding(4.dp)
                                                                        .border(1.dp, Color.Black.copy(alpha = 0.25f), CircleShape),
                                                                    contentAlignment = Alignment.Center,
                                                                ) {
                                                                    if (isKing) {
                                                                        Icon(KruzIcons.CrownFill, contentDescription = "King", tint = Color(0xFFFACC15), modifier = Modifier.size(13.dp))
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    KruzPlayerStrip(
                                        name = "You",
                                        isActive = isMyTurn,
                                        swatchColor = if (isHost) Color(0xFFC83E2B) else Color(0xFF1D2028),
                                        swatchBorderColor = if (isHost) Color(0xFFFFF7ED) else Color(0xFFC8B89A),
                                    )
                                }
                            }
                            else -> {
                                // Matte walnut & parchment 3D Tournament Chess Board
                                val arr = boardObj.optJSONArray("board") ?: JSONArray()
                                val board = List(64) { i -> arr.optString(i, "") }
                                val turnColor = boardObj.optString("turn", "w")
                                val cast = parseCastling(boardObj)
                                val ep = optIntOrNull(boardObj, "epSquare")
                                val myColor = if (isHost) "w" else "b"
                                val lastArr = boardObj.optJSONArray("lastMove")
                                val lastFrom = lastArr?.optInt(0, -1) ?: -1
                                val lastTo = lastArr?.optInt(1, -1) ?: -1
                                val inCheck = remember(board, turnColor, ep) { KruzGameEngines.isChessKingInCheck(board, turnColor, ep) }
                                val checkedKingIdx = if (inCheck) KruzGameEngines.findKingIndex(board, turnColor) else -1
                                val legalTargets = remember(board, selectedIdx, turnColor, isMyTurn, cast, ep) {
                                    if (isMyTurn && selectedIdx != null) {
                                        KruzGameEngines.getLegalChessMoves(board, selectedIdx!!, turnColor, cast, ep).toSet()
                                    } else emptySet()
                                }
                                val captured = remember(board) { KruzGameEngines.getCapturedChessPieces(board) }
                                val myTaken = if (isHost) captured.whiteCaptured else captured.blackCaptured
                                val oppTaken = if (isHost) captured.blackCaptured else captured.whiteCaptured
                                val myAdv = if (isHost) captured.materialDiff else -captured.materialDiff
                                val flip = if (isHost) manualFlip else !manualFlip
                                val files = "abcdefgh"

                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    KruzPlayerStrip(
                                        name = oppName,
                                        isActive = status == "active" && !isMyTurn,
                                        swatchColor = if (isHost) Color(0xFF1A1B23) else Color(0xFFFFFDF8),
                                        swatchBorderColor = if (isHost) Color(0xFFCFC3AE) else Color(0xFF4A2F1C),
                                        captured = oppTaken,
                                        materialAdv = if (myAdv < 0) -myAdv else 0,
                                        showCheckBadge = inCheck && status == "active" && !isMyTurn,
                                    )

                                    // 3D Extruded Tournament Slab
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .graphicsLayer {
                                                rotationX = boardTiltDeg
                                                cameraDistance = 14f * density
                                            }
                                            .shadow(if (is3d) 16.dp else 8.dp, RoundedCornerShape(10.dp))
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF311E11))
                                            .padding(bottom = if (is3d) 7.dp else 0.dp)
                                            .border(
                                                3.dp,
                                                if (inCheck) Color(0xFFDC2626) else Color(0xFF4A2F1C),
                                                RoundedCornerShape(10.dp),
                                            ),
                                    ) {
                                        Column(modifier = Modifier.fillMaxSize()) {
                                            for (dr in 0 until 8) {
                                                Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                                    for (dc in 0 until 8) {
                                                        val r = if (flip) 7 - dr else dr
                                                        val c = if (flip) 7 - dc else dc
                                                        val idx = r * 8 + c
                                                        val isDark = (r + c) % 2 == 1
                                                        val piece = board[idx]
                                                        val isSel = selectedIdx == idx
                                                        val isTarget = idx in legalTargets
                                                        val isLast = idx == lastFrom || idx == lastTo
                                                        val isCheckedKing = idx == checkedKingIdx
                                                        val isOwn = KruzGameEngines.chessPieceColor(piece) == myColor
                                                        val sqBg = when {
                                                            isCheckedKing -> Color(0xFFDC2626)
                                                            isSel -> Color(0xFFE5A93C)
                                                            isLast -> if (isDark) Color(0xFF9A893C) else Color(0xFFC9B963)
                                                            isDark -> Color(0xFF8B5E3C)
                                                            else -> Color(0xFFF0E4CE)
                                                        }
                                                        val coordColor = if (isDark) Color(0xFFF0E4CE).copy(alpha = 0.78f) else Color(0xFF8B5E3C).copy(alpha = 0.78f)

                                                        Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .fillMaxHeight()
                                                                .background(sqBg)
                                                                .clickable(enabled = isMyTurn) {
                                                                    val sel = selectedIdx
                                                                    if (sel != null && isTarget) {
                                                                        if (KruzGameEngines.isChessPromotionMove(board, sel, idx)) {
                                                                            promoPending = sel to idx
                                                                        } else {
                                                                            commitChessMove(sel, idx, 'Q')
                                                                        }
                                                                    } else if (sel == idx) {
                                                                        selectedIdx = null
                                                                    } else if (isOwn) {
                                                                        selectedIdx = idx
                                                                    } else {
                                                                        selectedIdx = null
                                                                    }
                                                                },
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            if (dc == 0) {
                                                                Text(
                                                                    text = "${8 - r}",
                                                                    color = coordColor,
                                                                    fontSize = 8.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    modifier = Modifier.align(Alignment.TopStart).padding(start = 2.dp, top = 1.dp),
                                                                )
                                                            }
                                                            if (dr == 7) {
                                                                Text(
                                                                    text = files[c].toString(),
                                                                    color = coordColor,
                                                                    fontSize = 8.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 2.dp, bottom = 1.dp),
                                                                )
                                                            }
                                                            if (isTarget) {
                                                                if (piece.isEmpty()) {
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .fillMaxSize(0.28f)
                                                                            .aspectRatio(1f)
                                                                            .clip(CircleShape)
                                                                            .background(Color(0x38000000)),
                                                                    )
                                                                } else {
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .fillMaxSize(0.92f)
                                                                            .aspectRatio(1f)
                                                                            .border(3.dp, Color(0x42000000), CircleShape),
                                                                    )
                                                                }
                                                            }
                                                            if (piece.isNotEmpty()) {
                                                                KruzChessPieceCanvas(
                                                                    piece = piece,
                                                                    modifier = Modifier.fillMaxSize(0.86f),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    KruzPlayerStrip(
                                        name = "You",
                                        isActive = isMyTurn,
                                        swatchColor = if (isHost) Color(0xFFFFFDF8) else Color(0xFF1A1B23),
                                        swatchBorderColor = if (isHost) Color(0xFF4A2F1C) else Color(0xFFCFC3AE),
                                        captured = myTaken,
                                        materialAdv = if (myAdv > 0) myAdv else 0,
                                        showCheckBadge = inCheck && status == "active" && isMyTurn,
                                    )
                                }
                            }
                        }
                    }

                    // Clean minimal bottom controls
                    when {
                        status == "active" && !isAiMode -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, p.borderHairline, CircleShape)
                                        .clickable(enabled = !busy) {
                                            scope.launch {
                                                val res = KruzSupabaseClient.offerOrRespondDraw(sessionId, "offer")
                                                onToast(if (res?.optBoolean("ok", false) == true) "Draw offer sent" else "Could not offer draw")
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Draw", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, Color(0xFFDC2626).copy(alpha = 0.36f), CircleShape)
                                        .clickable(enabled = !busy) {
                                            scope.launch {
                                                val res = KruzSupabaseClient.resignGameSession(sessionId)
                                                if (res?.optBoolean("ok", false) == true) {
                                                    res.optJSONObject("session")?.let { session = it }
                                                    onToast("You resigned")
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Resign", color = Color(0xFFDC2626), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        status == "active" && isAiMode -> {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "New game",
                                    color = p.inkMuted,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { handleRestart() }
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                )
                            }
                        }
                        status == "finished" && hideEndOverlay -> {
                            Button(
                                onClick = { handleRestart() },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF4F04)),
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                            ) {
                                Text(if (isAiMode) "Play Again" else "Rematch", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                        else -> Spacer(Modifier.height(42.dp))
                    }
                }
            }
        }

        // Pawn Promotion Picker
        promoPending?.let { (fromSq, toSq) ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable(enabled = false) {},
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .padding(24.dp)
                        .widthIn(max = 310.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(p.bgCard)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Promote pawn", color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf('Q', 'R', 'B', 'N').forEach { pk ->
                            val pieceStr = if (isHost) pk.toString() else pk.lowercaseChar().toString()
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(10.dp))
                                    .clickable { commitChessMove(fromSq, toSq, pk) },
                                contentAlignment = Alignment.Center,
                            ) {
                                KruzChessPieceCanvas(pieceStr, modifier = Modifier.fillMaxSize(0.76f))
                            }
                        }
                    }
                }
            }
        }

        // Clean editorial match-result overlay (no giant glowing trophy cliché)
        if (status == "finished" && !hideEndOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x9408080C)),
                contentAlignment = Alignment.Center,
            ) {
                VictoryConfettiOverlay(active = didWin)
                Column(
                    modifier = Modifier
                        .padding(horizontal = 24.dp)
                        .widthIn(max = 320.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(p.bgCard)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(32.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    didWin -> Color(0xFFFF4F04)
                                    isDrawEnd -> Color(0xFFEAB308)
                                    else -> p.inkMuted
                                },
                            ),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(endHeadline, color = p.inkPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                    Text(endSubline, color = p.inkMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { handleRestart() },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF4F04)),
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                    ) {
                        Text(if (isAiMode) "Play Again" else "Rematch", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(CircleShape)
                            .border(1.dp, p.borderHairline, CircleShape)
                            .clickable { hideEndOverlay = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Review board", color = p.inkSecondary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
