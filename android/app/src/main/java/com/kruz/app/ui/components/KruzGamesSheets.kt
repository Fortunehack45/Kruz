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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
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

private fun isGameOrgSquare(tier: String?, shape: String?): Boolean {
    return tier.orEmpty().lowercase().startsWith("org_") && shape.orEmpty().lowercase() == "square"
}

private fun gameTierBadgeColor(tier: String?): Color? {
    val t = tier.orEmpty().lowercase()
    return when {
        t.startsWith("org_") -> Color(0xFFEAB308)
        t == "premium" || t == "verified" || t == "student_pro" || t == "pro" || t == "vip" -> Color(0xFFFF4F04)
        else -> null
    }
}

private fun formatGameClockMs(ms: Long): String {
    val safeSec = (ms.coerceAtLeast(0L)) / 1000L
    val m = safeSec / 60L
    val s = safeSec % 60L
    return "$m:${if (s < 10L) "0" else ""}$s"
}

private fun gameTagFor(id: String): String = when (id) {
    "chess" -> "3D"
    "tictactoe" -> "Quick"
    "connect4" -> "Drop"
    else -> "Classic"
}

private fun parseIsoTimeMs(iso: String?): Long {
    if (iso.isNullOrBlank()) return 0L
    return runCatching {
        val clean = iso.trim().substringBefore('.').substringBefore('Z').substringBefore('+')
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
        fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
        fmt.parse(clean)?.time ?: 0L
    }.getOrElse { 0L }
}

private fun mergeGameProfiles(incoming: JSONObject, prev: JSONObject?): JSONObject {
    if (prev == null) return incoming
    val merged = JSONObject(incoming.toString())
    if (!merged.has("host") || merged.isNull("host")) {
        prev.optJSONObject("host")?.let { merged.put("host", it) }
    }
    if (!merged.has("guest") || merged.isNull("guest")) {
        prev.optJSONObject("guest")?.let { merged.put("guest", it) }
    }
    return merged
}

private fun computeChessSan(
    board: List<String>,
    from: Int,
    to: Int,
    epSquare: Int?,
    promoChar: Char,
    nextInCheck: Boolean,
    isCheckmate: Boolean,
): String {
    val files = "abcdefgh"
    val piece = board.getOrNull(from).orEmpty()
    val kind = piece.uppercase()
    val fc = from % 8
    val tc = to % 8
    val tr = to / 8
    val captured = board.getOrNull(to).orEmpty().isNotEmpty() || (kind == "P" && epSquare != null && to == epSquare)
    val base = when {
        kind == "K" && kotlin.math.abs(tc - fc) == 2 -> if (tc > fc) "O-O" else "O-O-O"
        kind == "P" -> {
            val pre = if (captured) "${files[fc]}x" else ""
            val promo = if (tr == 0 || tr == 7) "=$promoChar" else ""
            "$pre${files[tc]}${8 - tr}$promo"
        }
        else -> "$kind${if (captured) "x" else ""}${files[tc]}${8 - tr}"
    }
    return when {
        isCheckmate -> "$base#"
        nextInCheck -> "$base+"
        else -> base
    }
}

private fun appendHistoryJson(prevBoard: JSONObject, san: String): JSONArray {
    val arr = JSONArray()
    val existing = prevBoard.optJSONArray("moveHistory")
    if (existing != null) {
        for (i in 0 until existing.length()) {
            val s = existing.optString(i)
            if (s.isNotBlank()) arr.put(s)
        }
    }
    if (san.isNotBlank()) arr.put(san)
    return arr
}

/**
 * Rich player identity strip placed directly above (opponent) and below (you) each board.
 */
@Composable
private fun KruzPlayerStrip(
    name: String,
    isActive: Boolean,
    swatchColor: Color,
    swatchBorderColor: Color,
    avatarUrl: String? = null,
    isSquareAvatar: Boolean = false,
    isAi: Boolean = false,
    rating: Int? = null,
    captured: List<String> = emptyList(),
    materialAdv: Int = 0,
    showCheckBadge: Boolean = false,
    metaBadge: String? = null,
    clockMs: Long? = null,
) {
    val p = LocalKruzPalette.current
    val lowTime = clockMs != null && clockMs < 30_000L
    val initials = if (isAi) "AI" else name.trim().take(1).uppercase().ifBlank { "K" }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isActive) p.bgSubtle else Color.Transparent)
            .border(1.dp, if (isActive) p.borderHairline else Color.Transparent, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            modifier = Modifier.weight(1f),
        ) {
            Box(modifier = Modifier.size(32.dp)) {
                KruzAvatar(
                    initials = initials,
                    colorHex = if (isAi) 0xFFFF4F04L else 0xFF334155L,
                    avatarUrl = if (isAi) null else avatarUrl,
                    size = 30.dp,
                    isSquare = isSquareAvatar && !isAi,
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(11.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(swatchColor)
                        .border(1.5.dp, swatchBorderColor, RoundedCornerShape(3.dp)),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = name,
                        color = if (isActive) p.inkPrimary else p.inkSecondary,
                        fontSize = 13.5.sp,
                        fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (rating != null) {
                        Text(
                            text = "$rating",
                            color = p.inkMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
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
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFFDC2626))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
                if (captured.isNotEmpty() || materialAdv > 0 || !metaBadge.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        captured.take(10).forEach { cp ->
                            KruzChessPieceCanvas(cp, modifier = Modifier.size(14.dp))
                        }
                        if (materialAdv > 0) {
                            Text(
                                text = " +$materialAdv",
                                color = p.inkSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        if (!metaBadge.isNullOrBlank()) {
                            Text(
                                text = metaBadge,
                                color = p.inkMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        if (clockMs != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        when {
                            isActive && lowTime -> Color(0xFFDC2626)
                            isActive -> p.inkPrimary
                            else -> p.bgSubtle
                        },
                    )
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            ) {
                Text(
                    text = formatGameClockMs(clockMs),
                    color = when {
                        isActive && lowTime -> Color.White
                        isActive -> p.bgCanvas
                        else -> p.inkSecondary
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

/**
 * Full-screen standalone Kruz Arena (Games) page — editorial Kruz design with live rankings.
 */
@Composable
fun KruzGamesHubSheet(
    campus: String,
    currentUserId: String = "",
    conversationId: String? = null,
    opponentId: String? = null,
    onOpenGame: (String) -> Unit,
    onOpenProfile: ((String) -> Unit)? = null,
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val hasCampus = campus.isNotBlank() && campus != "ALL"
    var tab by remember { mutableStateOf("play") }
    var boardGame by remember { mutableStateOf("all") }
    var boardScope by remember { mutableStateOf("global") }
    var openScope by remember { mutableStateOf("all") }
    var busyType by remember { mutableStateOf<String?>(null) }
    var myGames by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var openGames by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var liveGames by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var leaders by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var myStats by remember { mutableStateOf<JSONObject?>(null) }
    var loadingLeaders by remember { mutableStateOf(false) }
    var loadingOpen by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var challengePickerGame by remember { mutableStateOf<String?>(null) }
    var inviteQuery by remember { mutableStateOf("") }
    var inviteResults by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var inviteLoading by remember { mutableStateOf(false) }

    BackHandler(onBack = {
        if (challengePickerGame != null) challengePickerGame = null else onClose()
    })

    fun toList(arr: JSONArray): List<JSONObject> = buildList {
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { add(it) }
    }

    LaunchedEffect(campus, openScope, refreshTick) {
        loadingOpen = true
        val campusFilter = if (openScope == "campus" && hasCampus) campus else null
        myGames = toList(KruzSupabaseClient.listMyGames())
        openGames = toList(KruzSupabaseClient.listOpenCampusGames(campus = campusFilter))
        liveGames = toList(KruzSupabaseClient.listLiveCampusGames(campus = campusFilter))
        myStats = KruzSupabaseClient.getMyGameStats()
        loadingOpen = false
    }

    LaunchedEffect(tab, boardGame, boardScope, campus, refreshTick) {
        if (tab == "board") {
            loadingLeaders = true
            val campusFilter = if (boardScope == "campus" && hasCampus) campus else null
            leaders = toList(KruzSupabaseClient.listGameLeaderboard(boardGame, campusFilter, 50))
            loadingLeaders = false
        }
    }

    LaunchedEffect(challengePickerGame, inviteQuery, currentUserId) {
        if (challengePickerGame == null) return@LaunchedEffect
        inviteLoading = true
        if (inviteQuery.isNotBlank()) delay(200L)
        val rows = toList(KruzSupabaseClient.searchProfiles(inviteQuery, 20))
            .filter { currentUserId.isBlank() || it.optString("id") != currentUserId }
        inviteResults = rows
        inviteLoading = false
    }

    fun launchMatch(gameType: String, guestIdOverride: String?) {
        if (busyType != null) return
        busyType = gameType
        scope.launch {
            val res = KruzSupabaseClient.createGameSession(
                gameType = gameType,
                guestId = guestIdOverride,
                conversationId = conversationId,
                initialBoard = initialBoardJsonFor(gameType),
            )
            busyType = null
            val sid = res?.optJSONObject("session")?.optString("id").orEmpty()
            if (res?.optBoolean("ok", false) == true && sid.isNotBlank()) {
                challengePickerGame = null
                inviteQuery = ""
                onOpenGame(sid)
            } else {
                onToast(res?.optString("error").orEmpty().ifBlank { "Could not start game." })
            }
        }
    }

    val openCountByGame = remember(openGames) {
        openGames.groupingBy { it.optString("game_type") }.eachCount()
    }
    val overall = myStats?.optJSONObject("overall")
    val byGameStats = myStats?.optJSONObject("by_game")
    val rankTabs = remember {
        listOf(
            "all" to "All",
            "chess" to "Chess",
            "checkers" to "Checkers",
            "connect4" to "Connect 4",
            "tictactoe" to "Tic-Tac-Toe",
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .clickable(enabled = false) {}
            .navigationBarsPadding(),
    ) {
        // Editorial header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(54.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Arena", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                    Text(
                        when {
                            conversationId != null -> "Send a live challenge"
                            hasCampus -> "$campus · Live Multiplayer"
                            else -> "Global Campus Multiplayer"
                        },
                        color = p.inkMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable { refreshTick++ },
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.RepeatBold, contentDescription = "Refresh", tint = p.inkSecondary, modifier = Modifier.size(17.dp))
            }
        }

        // Clean Kruz underlined tab strip
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val openTotal = openGames.size + liveGames.size
            listOf(
                "play" to "Play",
                "open" to if (openTotal > 0) "Open ($openTotal)" else "Open",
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
                        modifier = Modifier.height(42.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            lbl,
                            color = if (active) p.inkPrimary else p.inkMuted,
                            fontSize = 13.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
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
                    if (overall != null && overall.optInt("games_played", 0) > 0) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                val gRank = if (overall.isNull("global_rank")) "—" else "#${overall.optInt("global_rank")}"
                                listOf(
                                    Triple("${overall.optInt("rating", 1200)}", "Rating", Color(0xFFFF4F04)),
                                    Triple("${overall.optInt("wins")}-${overall.optInt("losses")}", "W-L", p.inkPrimary),
                                    Triple("${overall.optInt("win_rate")}%", "Win rate", p.inkPrimary),
                                    Triple(gRank, "Rank", p.inkPrimary),
                                ).forEach { (value, label, col) ->
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                        Text(value, color = col, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                        Text(label, color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            "CHOOSE A GAME",
                            color = p.inkMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                        )
                    }

                    items(KRUZ_GAME_LIST) { g ->
                        val isBusy = busyType == g.id
                        val liveOpen = openCountByGame[g.id] ?: 0
                        val myGameStat = byGameStats?.optJSONObject(g.id)
                        Column {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    KruzMiniGamePreview(
                                        gameId = g.id,
                                        modifier = Modifier.size(56.dp),
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                g.label,
                                                color = p.inkPrimary,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                            Text(
                                                gameTagFor(g.id),
                                                color = p.inkSecondary,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(p.bgSubtle)
                                                    .border(1.dp, p.borderHairline, RoundedCornerShape(6.dp))
                                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                            if (liveOpen > 0) {
                                                Text(
                                                    "$liveOpen open",
                                                    color = Color(0xFFFF4F04),
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(Color(0xFFFF4F04).copy(alpha = 0.12f))
                                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            if (isBusy) "Creating match..." else gameSubtitle(g.id),
                                            color = p.inkMuted,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (myGameStat != null) {
                                            Text(
                                                "${myGameStat.optInt("rating", 1200)} ELO · ${myGameStat.optInt("wins")}W ${myGameStat.optInt("losses")}L ${myGameStat.optInt("draws")}D",
                                                color = p.inkSecondary,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(start = 70.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(35.dp)
                                            .clip(CircleShape)
                                            .border(1.dp, p.borderHairline, CircleShape)
                                            .clickable { onOpenGame("ai:${g.id}") }
                                            .padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("Solo vs AI", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1.15f)
                                            .height(35.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFFF4F04))
                                            .clickable(enabled = busyType == null) {
                                                if (conversationId != null) {
                                                    launchMatch(g.id, opponentId)
                                                } else {
                                                    inviteQuery = ""
                                                    challengePickerGame = g.id
                                                }
                                            }
                                            .padding(horizontal = 14.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            if (conversationId != null) "Invite" else "Challenge",
                                            color = Color.White,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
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
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
                            )
                        }
                        items(myGames) { gm ->
                            val sid = gm.optString("id")
                            val gt = gm.optString("game_type")
                            val st = gm.optString("status")
                            val meta = KRUZ_GAME_LIST.firstOrNull { it.id == gt }
                            val isHostGame = currentUserId.isBlank() || gm.optString("host_id") == currentUserId
                            val oppObj = if (isHostGame) gm.optJSONObject("guest") else gm.optJSONObject("host")
                            val oppLabel = oppObj?.optString("display_name").orEmpty().ifBlank {
                                oppObj?.optString("handle").orEmpty().takeIf { it.isNotBlank() }?.let { "@$it" }
                                    ?: if (st == "waiting") "Open lobby" else "Opponent"
                            }
                            val myTurn = st == "active" && currentUserId.isNotBlank() && gm.optString("current_turn_user_id") == currentUserId
                            val won = st == "finished" && currentUserId.isNotBlank() && gm.optString("winner_id") == currentUserId
                            val draw = st == "finished" && gm.optString("winner_id").isBlank()
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenGame(sid) }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        KruzAvatar(
                                            initials = oppLabel.take(1).uppercase(),
                                            colorHex = 0xFF334155L,
                                            avatarUrl = oppObj?.optString("avatar_url")?.takeIf { it.isNotBlank() },
                                            size = 36.dp,
                                            isSquare = isGameOrgSquare(oppObj?.optString("account_tier"), oppObj?.optString("avatar_shape")),
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(1.dp), modifier = Modifier.weight(1f)) {
                                            Text(
                                                "${meta?.label ?: gt.uppercase()} vs $oppLabel",
                                                color = p.inkPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val stateLabel = when {
                                                st == "finished" && won -> "Victory"
                                                st == "finished" && draw -> "Draw"
                                                st == "finished" -> "Defeat"
                                                st == "waiting" -> "Waiting for opponent"
                                                myTurn -> "Your turn"
                                                else -> "Opponent's turn"
                                            }
                                            Text(
                                                "$stateLabel · ${gm.optInt("move_count", 0)} moves",
                                                color = p.inkMuted,
                                                fontSize = 12.sp,
                                            )
                                        }
                                    }
                                    Text(
                                        when {
                                            st == "finished" -> "Review"
                                            myTurn -> "Play"
                                            else -> "View"
                                        },
                                        color = if (myTurn) Color(0xFFFF4F04) else p.inkSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (myTurn) Color(0xFFFF4F04).copy(alpha = 0.12f) else p.bgSubtle)
                                            .padding(horizontal = 11.dp, vertical = 5.dp),
                                    )
                                }
                                HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                            }
                        }
                    }
                }
            }
            "open" -> {
                Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    if (hasCampus) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf("all" to "All Campuses", "campus" to campus).forEach { (id, lbl) ->
                                val active = openScope == id
                                Box(
                                    modifier = Modifier
                                        .height(30.dp)
                                        .clip(CircleShape)
                                        .background(if (active) p.inkPrimary else Color.Transparent)
                                        .border(1.dp, if (active) Color.Transparent else p.borderHairline, CircleShape)
                                        .clickable { openScope = id }
                                        .padding(horizontal = 13.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(lbl, color = if (active) p.bgCanvas else p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                    }
                    when {
                        loadingOpen && openGames.isEmpty() && liveGames.isEmpty() -> {
                            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                Text("Finding open & live matches...", color = p.inkMuted, fontSize = 14.sp)
                            }
                        }
                        else -> {
                            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                item {
                                    Text(
                                        "OPEN LOBBIES",
                                        color = p.inkMuted,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.6.sp,
                                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                                    )
                                }
                                if (openGames.isEmpty()) {
                                    item {
                                        Column {
                                            Text(
                                                "No open matches ${if (openScope == "campus" && hasCampus) "in $campus" else "right now"}.",
                                                color = p.inkMuted,
                                                fontSize = 13.5.sp,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 22.dp),
                                            )
                                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                                        }
                                    }
                                } else {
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
                                                    KruzMiniGamePreview(gameId = gt, modifier = Modifier.size(48.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(meta?.label ?: gt.uppercase(), color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text("@$hostHandle · $hostCampus", color = p.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                Button(
                                                    onClick = {
                                                        scope.launch {
                                                            val res = KruzSupabaseClient.acceptGameSession(sid)
                                                            if (res?.optBoolean("ok", false) == true) {
                                                                onOpenGame(sid)
                                                            } else if (res?.optBoolean("full", false) == true && res.optBoolean("can_spectate", false)) {
                                                                onToast("Room is full — spectating live")
                                                                onOpenGame(sid)
                                                            } else {
                                                                onToast(res?.optString("error").orEmpty().ifBlank { "Could not join match." })
                                                            }
                                                        }
                                                    },
                                                    shape = CircleShape,
                                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF4F04)),
                                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                                    modifier = Modifier.height(33.dp),
                                                ) {
                                                    Text("Join", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                                }
                                            }
                                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                                        }
                                    }
                                }

                                if (liveGames.isNotEmpty()) {
                                    item {
                                        Row(
                                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFEF4444)))
                                            Text(
                                                "LIVE MATCHES · SPECTATE",
                                                color = p.inkMuted,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.6.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        }
                                    }
                                    items(liveGames) { gm ->
                                        val sid = gm.optString("id")
                                        val gt = gm.optString("game_type")
                                        val meta = KRUZ_GAME_LIST.firstOrNull { it.id == gt }
                                        val hostObj = gm.optJSONObject("host")
                                        val guestObj = gm.optJSONObject("guest")
                                        val hostLabel = hostObj?.optString("display_name").orEmpty().ifBlank {
                                            hostObj?.optString("handle").orEmpty().takeIf { it.isNotBlank() }?.let { "@$it" } ?: "Host"
                                        }
                                        val guestLabel = guestObj?.optString("display_name").orEmpty().ifBlank {
                                            guestObj?.optString("handle").orEmpty().takeIf { it.isNotBlank() }?.let { "@$it" } ?: "Guest"
                                        }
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
                                                    KruzMiniGamePreview(gameId = gt, modifier = Modifier.size(48.dp))
                                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            Text(meta?.label ?: gt.uppercase(), color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                                            Text(
                                                                "Full",
                                                                color = p.inkSecondary,
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                maxLines = 1,
                                                                softWrap = false,
                                                                modifier = Modifier
                                                                    .clip(RoundedCornerShape(6.dp))
                                                                    .background(p.bgSubtle)
                                                                    .border(1.dp, p.borderHairline, RoundedCornerShape(6.dp))
                                                                    .padding(horizontal = 6.dp, vertical = 1.5.dp),
                                                            )
                                                        }
                                                        Text(
                                                            "$hostLabel vs $guestLabel · Move ${gm.optInt("move_count", 0)}",
                                                            color = p.inkMuted,
                                                            fontSize = 12.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                Row(
                                                    modifier = Modifier
                                                        .height(33.dp)
                                                        .clip(CircleShape)
                                                        .border(1.dp, p.borderHairline, CircleShape)
                                                        .clickable { onOpenGame(sid) }
                                                        .padding(horizontal = 13.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                ) {
                                                    Icon(KruzIcons.Eye, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                                                    Text("Spectate", color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                                }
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
            else -> {
                // Rankings tab: Global vs Campus toggle + Overall & 4 game tabs + Top-3 Podium
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (hasCampus) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, CircleShape)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            listOf("global" to "Global", "campus" to campus).forEach { (id, lbl) ->
                                val active = boardScope == id
                                Row(
                                    modifier = Modifier
                                        .height(28.dp)
                                        .clip(CircleShape)
                                        .background(if (active) p.bgCanvas else Color.Transparent)
                                        .clickable { boardScope = id }
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (id == "global") {
                                        Icon(KruzIcons.Globe, contentDescription = null, tint = if (active) p.inkPrimary else p.inkMuted, modifier = Modifier.size(13.dp))
                                    }
                                    Text(lbl, color = if (active) p.inkPrimary else p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rankTabs.forEach { (id, lbl) ->
                            val sel = boardGame == id
                            Box(
                                modifier = Modifier
                                    .height(30.dp)
                                    .clip(CircleShape)
                                    .background(if (sel) p.inkPrimary else Color.Transparent)
                                    .border(1.dp, if (sel) Color.Transparent else p.borderHairline, CircleShape)
                                    .clickable { boardGame = id }
                                    .padding(horizontal = 13.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    lbl,
                                    color = if (sel) p.bgCanvas else p.inkSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

                val myRow = leaders.firstOrNull {
                    it.optBoolean("is_me", false) || (currentUserId.isNotBlank() && it.optString("user_id") == currentUserId)
                }
                val hasPodium = leaders.size >= 3
                val restRows = if (hasPodium) leaders.drop(3) else leaders

                when {
                    loadingLeaders -> {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text("Loading rankings...", color = p.inkMuted, fontSize = 14.sp)
                        }
                    }
                    leaders.isEmpty() -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(KruzIcons.CrownFill, contentDescription = null, tint = p.inkMuted.copy(alpha = 0.55f), modifier = Modifier.size(34.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("No ranked matches yet", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (boardScope == "campus" && hasCampus) "No ranked matches recorded in $campus yet." else "Finish a multiplayer match to claim #1.",
                                color = p.inkMuted,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                            )
                            if (boardScope == "campus") {
                                Spacer(Modifier.height(14.dp))
                                Button(
                                    onClick = { boardScope = "global" },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF4F04)),
                                    modifier = Modifier.height(34.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                ) {
                                    Text("View Global Rankings", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    else -> {
                        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            if (hasPodium) {
                                item {
                                    val podiumOrder = listOf(leaders[1] to 2, leaders[0] to 1, leaders[2] to 3)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(p.bgSubtle)
                                            .padding(horizontal = 14.dp, vertical = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Bottom,
                                    ) {
                                        podiumOrder.forEach { (row, rankNum) ->
                                            val accent = when (rankNum) {
                                                1 -> Color(0xFFF59E0B)
                                                2 -> Color(0xFF94A3B8)
                                                else -> Color(0xFFB45309)
                                            }
                                            val disp = row.optString("display_name").ifBlank { row.optString("handle", "Student") }
                                            val hnd = row.optString("handle")
                                            val badgeCol = gameTierBadgeColor(row.optString("account_tier"))
                                            Column(
                                                modifier = Modifier
                                                    .weight(if (rankNum == 1) 1.12f else 1f)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(p.bgCard)
                                                    .border(
                                                        1.dp,
                                                        if (rankNum == 1) Color(0xFFF59E0B).copy(alpha = 0.45f) else p.borderHairline,
                                                        RoundedCornerShape(14.dp),
                                                    )
                                                    .clickable(enabled = onOpenProfile != null && hnd.isNotBlank()) {
                                                        onOpenProfile?.invoke(hnd)
                                                    }
                                                    .padding(horizontal = 6.dp, vertical = if (rankNum == 1) 14.dp else 10.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Text("#$rankNum", color = accent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                                KruzAvatar(
                                                    initials = disp.take(1).uppercase(),
                                                    colorHex = 0xFF334155L,
                                                    avatarUrl = row.optString("avatar_url").takeIf { it.isNotBlank() },
                                                    size = if (rankNum == 1) 50.dp else 40.dp,
                                                    isSquare = isGameOrgSquare(row.optString("account_tier"), row.optString("avatar_shape")),
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                ) {
                                                    Text(disp, color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    if (badgeCol != null) {
                                                        Icon(KruzIcons.SealCheckFill, contentDescription = null, tint = badgeCol, modifier = Modifier.size(12.dp))
                                                    }
                                                }
                                                Text("${row.optInt("rating", 1200)}", color = if (rankNum == 1) Color(0xFFFF4F04) else p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                                Text("${row.optInt("wins")}W · ${row.optInt("losses")}L", color = p.inkMuted, fontSize = 10.5.sp)
                                            }
                                        }
                                    }
                                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                                }
                            }

                            if (myRow != null) {
                                item {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFFFF4F04).copy(alpha = 0.08f))
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Your rank: #${myRow.optInt("rank")}", color = Color(0xFFFF4F04), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        Text("${myRow.optInt("rating", 1200)} ELO · ${myRow.optInt("win_rate")}% win", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                    HorizontalDivider(thickness = 1.dp, color = Color(0xFFFF4F04).copy(alpha = 0.22f))
                                }
                            }

                            items(restRows) { row ->
                                val rNum = row.optInt("rank", 1)
                                val isMe = row.optBoolean("is_me", false) || (currentUserId.isNotBlank() && row.optString("user_id") == currentUserId)
                                val disp = row.optString("display_name").ifBlank { row.optString("handle", "Student") }
                                val hnd = row.optString("handle")
                                val rowCampus = row.optString("campus")
                                val streak = row.optInt("streak", 0)
                                val badgeCol = gameTierBadgeColor(row.optString("account_tier"))
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(if (isMe) Color(0xFFFF4F04).copy(alpha = 0.06f) else Color.Transparent)
                                            .clickable(enabled = onOpenProfile != null && hnd.isNotBlank()) {
                                                onOpenProfile?.invoke(hnd)
                                            }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(11.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text(
                                                "$rNum",
                                                color = if (rNum == 1) Color(0xFFFF4F04) else p.inkMuted,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.width(24.dp),
                                            )
                                            KruzAvatar(
                                                initials = disp.take(1).uppercase(),
                                                colorHex = 0xFF334155L,
                                                avatarUrl = row.optString("avatar_url").takeIf { it.isNotBlank() },
                                                size = 38.dp,
                                                isSquare = isGameOrgSquare(row.optString("account_tier"), row.optString("avatar_shape")),
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    Text(disp, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    if (badgeCol != null) {
                                                        Icon(KruzIcons.SealCheckFill, contentDescription = null, tint = badgeCol, modifier = Modifier.size(13.dp))
                                                    }
                                                    if (isMe) {
                                                        Text(
                                                            "You",
                                                            color = Color(0xFFFF4F04),
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier
                                                                .clip(CircleShape)
                                                                .background(Color(0xFFFF4F04).copy(alpha = 0.14f))
                                                                .padding(horizontal = 6.dp, vertical = 1.dp),
                                                        )
                                                    }
                                                }
                                                val campusSuffix = if (rowCampus.isNotBlank() && rowCampus != "ALL") " · $rowCampus" else ""
                                                val streakSuffix = if (streak >= 2) " · ${streak}W streak" else ""
                                                Text(
                                                    "@$hnd$campusSuffix · ${row.optInt("wins")}W ${row.optInt("losses")}L ${row.optInt("draws")}D (${row.optInt("win_rate")}%)$streakSuffix",
                                                    color = p.inkMuted,
                                                    fontSize = 11.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("${row.optInt("rating", 1200)}", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                            Text("ELO", color = p.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                        }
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

        challengePickerGame?.let { pickType ->
            val pickLabel = KRUZ_GAME_LIST.firstOrNull { it.id == pickType }?.label ?: pickType.uppercase()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x9E08080C))
                    .kruzImeNavPadding()
                    .clickable { challengePickerGame = null }
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 440.dp)
                        .heightIn(max = 560.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(p.bgCanvas)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                        .clickable(enabled = false) {},
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "Challenge · $pickLabel",
                            color = p.inkPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(p.bgSubtle)
                                .clickable { challengePickerGame = null },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(15.dp))
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFFFF4F04).copy(alpha = 0.10f))
                                .border(1.dp, Color(0xFFFF4F04).copy(alpha = 0.30f), RoundedCornerShape(14.dp))
                                .clickable(enabled = busyType == null) { launchMatch(pickType, null) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(11.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier.size(38.dp).clip(CircleShape).background(Color(0xFFFF4F04)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.Users, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Open Lobby", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                    Text("Post an open table anyone can join", color = p.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Text(
                                if (busyType == pickType) "Creating..." else "Create",
                                color = Color(0xFFFF4F04),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, CircleShape)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
                            BasicTextField(
                                value = inviteQuery,
                                onValueChange = { inviteQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                                cursorBrush = SolidColor(Color(0xFFFF4F04)),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (inviteQuery.isEmpty()) {
                                        Text(
                                            "Search anyone on Kruz by name or @handle...",
                                            color = p.inkMuted,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    inner()
                                },
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

                    when {
                        inviteLoading -> {
                            Box(modifier = Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                                Text("Searching players...", color = p.inkMuted, fontSize = 13.5.sp)
                            }
                        }
                        inviteResults.isEmpty() -> {
                            Box(modifier = Modifier.fillMaxWidth().height(160.dp).padding(24.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    "No players found. Try another handle or create an Open Lobby.",
                                    color = p.inkMuted,
                                    fontSize = 13.5.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        else -> {
                            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
                                items(inviteResults, key = { it.optString("id") }) { u ->
                                    val uid = u.optString("id")
                                    val uHandle = u.optString("handle")
                                    val uName = u.optString("display_name").ifBlank { uHandle.ifBlank { "Student" } }
                                    val uCampus = u.optString("campus").takeIf { it.isNotBlank() && it != "ALL" }
                                    Column {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                KruzAvatar(
                                                    initials = uName.take(1).uppercase(),
                                                    colorHex = 0xFF334155L,
                                                    avatarUrl = u.optString("avatar_url").takeIf { it.isNotBlank() },
                                                    size = 38.dp,
                                                    isSquare = isGameOrgSquare(u.optString("account_tier"), u.optString("avatar_shape")),
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(uName, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(
                                                        "@$uHandle${if (uCampus != null) " · $uCampus" else ""}",
                                                        color = p.inkMuted,
                                                        fontSize = 12.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Box(
                                                modifier = Modifier
                                                    .height(32.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFFFF4F04))
                                                    .clickable(enabled = busyType == null) { launchMatch(pickType, uid) }
                                                    .padding(horizontal = 14.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text("Invite", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                            }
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
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var seriesMe by remember(sessionId) { mutableIntStateOf(0) }
    var seriesOpp by remember(sessionId) { mutableIntStateOf(0) }
    var seriesDraw by remember(sessionId) { mutableIntStateOf(0) }
    var countedFinishKey by remember(sessionId) { mutableStateOf("") }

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
                        session = mergeGameProfiles(incoming, session)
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
            val fresh = KruzSupabaseClient.fetchGameSessionDetail(sessionId)
            if (fresh != null) {
                val fMoves = fresh.optInt("move_count", 0)
                if (fMoves >= localSeq || fresh.optString("status") == "finished" || fMoves == 0) {
                    session = mergeGameProfiles(fresh, session)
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
    val timeControlSec = cur?.optInt("time_control_sec", 0) ?: 0
    val drawOfferedBy = cur?.optString("draw_offered_by").orEmpty().takeIf { it != "null" }.orEmpty()
    val boardObj = cur?.optJSONObject("board_state") ?: JSONObject()
    val isHost = hostId.isNotBlank() && hostId == currentUserId
    val isGuest = !isAiMode && guestId.isNotBlank() && guestId == currentUserId
    val isPlayer = isAiMode || isHost || isGuest
    val isRoomFull = !isAiMode && guestId.isNotBlank()
    val isSpectator = !isAiMode && cur != null && !isPlayer && (isRoomFull || status != "waiting")
    val isMyTurn = isPlayer && status == "active" && turnUid == currentUserId
    val bottomTurnActive = if (isSpectator) status == "active" && turnUid == hostId else isMyTurn
    val topTurnActive = if (isSpectator) status == "active" && turnUid == guestId else status == "active" && !isMyTurn
    val opponentId = if (isHost) guestId.ifBlank { null } else hostId.ifBlank { null }
    val meta = KRUZ_GAME_LIST.firstOrNull { it.id == gameType }
    val hostObj = cur?.optJSONObject("host")
    val guestObj = cur?.optJSONObject("guest")
    val myProfObj = if (isSpectator || isHost) hostObj else guestObj
    val oppProfObj = if (isSpectator || isHost) guestObj else hostObj
    val oppName = when {
        isAiMode -> "Kruz AI"
        !oppProfObj?.optString("display_name").isNullOrBlank() -> oppProfObj!!.optString("display_name")
        !oppProfObj?.optString("handle").isNullOrBlank() -> "@${oppProfObj!!.optString("handle")}"
        isHost || isSpectator -> "Guest"
        else -> "Challenger"
    }
    val myName = if (isSpectator) {
        myProfObj?.optString("display_name")?.takeIf { it.isNotBlank() }
            ?: myProfObj?.optString("handle")?.takeIf { it.isNotBlank() }?.let { "@$it" }
            ?: "Host"
    } else {
        myProfObj?.optString("display_name")?.takeIf { it.isNotBlank() } ?: "You"
    }
    val myAvatarUrl = myProfObj?.optString("avatar_url")?.takeIf { it.isNotBlank() }
    val oppAvatarUrl = oppProfObj?.optString("avatar_url")?.takeIf { it.isNotBlank() }
    val myIsSquare = isGameOrgSquare(myProfObj?.optString("account_tier"), myProfObj?.optString("avatar_shape"))
    val oppIsSquare = isGameOrgSquare(oppProfObj?.optString("account_tier"), oppProfObj?.optString("avatar_shape"))
    val myRating = if (!isAiMode && myProfObj != null && myProfObj.has("rating")) myProfObj.optInt("rating", 1200) else null
    val oppRating = if (!isAiMode && oppProfObj != null && oppProfObj.has("rating")) oppProfObj.optInt("rating", 1200) else null

    LaunchedEffect(status, timeControlSec, isAiMode) {
        if (isAiMode || status != "active" || timeControlSec <= 0) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(500L)
        }
    }

    LaunchedEffect(status, winnerId, moveCount, reason, sessionId) {
        if (status != "finished") return@LaunchedEffect
        val key = "$sessionId:$moveCount:${winnerId.ifBlank { "draw" }}:$reason"
        if (countedFinishKey == key) return@LaunchedEffect
        countedFinishKey = key
        when {
            winnerId.isBlank() -> seriesDraw++
            winnerId == currentUserId -> seriesMe++
            else -> seriesOpp++
        }
    }

    val hasClock = !isAiMode && timeControlSec > 0 && cur != null
    val turnStartedMs = if (hasClock && status == "active") parseIsoTimeMs(cur?.optString("turn_started_at")) else 0L
    val elapsedTurnMs = if (turnStartedMs > 0L) (nowMs - turnStartedMs).coerceAtLeast(0L) else 0L
    val hostClockMs = if (hasClock) ((cur?.optLong("host_time_ms", 0L) ?: 0L) - if (turnUid == hostId) elapsedTurnMs else 0L).coerceAtLeast(0L) else null
    val guestClockMs = if (hasClock) ((cur?.optLong("guest_time_ms", 0L) ?: 0L) - if (turnUid == guestId) elapsedTurnMs else 0L).coerceAtLeast(0L) else null
    val myClockMs = if (isSpectator || isHost) hostClockMs else guestClockMs
    val oppClockMs = if (isSpectator || isHost) guestClockMs else hostClockMs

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
                        val nextCheck = KruzGameEngines.isChessKingInCheck(out.nextBoard, out.nextTurn, out.epSquare)
                        val san = computeChessSan(board, mv.first, mv.second, ep, 'Q', nextCheck, out.reason == "checkmate")
                        val nb = JSONObject()
                            .put("board", JSONArray(out.nextBoard))
                            .put("turn", out.nextTurn)
                            .put("castling", castlingToJson(out.castling))
                            .put("epSquare", out.epSquare ?: JSONObject.NULL)
                            .put("lastMove", JSONArray(listOf(mv.first, mv.second)))
                            .put("moveHistory", appendHistoryJson(bObj, san))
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
                            .put("lastMove", JSONArray(listOf(mv.first, mv.second)))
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
        val nextCheck = KruzGameEngines.isChessKingInCheck(outcome.nextBoard, outcome.nextTurn, outcome.epSquare)
        val san = computeChessSan(board, from, to, ep, promoChar, nextCheck, outcome.reason == "checkmate")
        val nb = JSONObject()
            .put("board", JSONArray(outcome.nextBoard))
            .put("turn", outcome.nextTurn)
            .put("castling", castlingToJson(outcome.castling))
            .put("epSquare", outcome.epSquare ?: JSONObject.NULL)
            .put("lastMove", JSONArray(listOf(from, to)))
            .put("moveHistory", appendHistoryJson(boardObj, san))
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

    val didWin = !isSpectator && status == "finished" && winnerId == currentUserId
    val isDrawEnd = status == "finished" && winnerId.isBlank()
    val winnerName = when {
        winnerId.isBlank() -> ""
        winnerId == hostId -> hostObj?.optString("display_name").orEmpty().ifBlank {
            hostObj?.optString("handle").orEmpty().takeIf { it.isNotBlank() }?.let { "@$it" } ?: "Host"
        }
        winnerId == guestId -> guestObj?.optString("display_name").orEmpty().ifBlank {
            guestObj?.optString("handle").orEmpty().takeIf { it.isNotBlank() }?.let { "@$it" } ?: "Guest"
        }
        else -> "Winner"
    }
    val endHeadline = when {
        status != "finished" -> ""
        reason == "checkmate" -> "Checkmate"
        reason == "stalemate" -> "Stalemate"
        reason == "insufficient_material" -> "Draw"
        isDrawEnd -> "Draw"
        isSpectator -> "$winnerName won"
        didWin -> "You won"
        else -> "You lost"
    }
    val endSubline = when {
        status != "finished" -> ""
        reason == "checkmate" -> when {
            isSpectator -> "$winnerName won by checkmate"
            didWin -> "You won by checkmate"
            else -> "Opponent won by checkmate"
        }
        reason == "stalemate" -> "No legal moves left"
        reason == "insufficient_material" -> "Insufficient material"
        isDrawEnd -> "Match ended in a draw"
        else -> "${meta?.label ?: "Match"} · $moveCount moves"
    }
    val contextSubtitle = when {
        cur == null -> "Loading..."
        isSpectator -> if (status == "finished") "Spectating · Final" else "Spectating · Move $moveCount"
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
                            softWrap = false,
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
                    if (!isSpectator) {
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
                    if (status == "waiting" && !isHost && !isRoomFull) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val res = KruzSupabaseClient.acceptGameSession(sessionId)
                                    if (res?.optBoolean("ok", false) == true) {
                                        res.optJSONObject("session")?.let { session = it }
                                    } else if (res?.optBoolean("full", false) == true && res.optBoolean("can_spectate", false)) {
                                        onToast("Room is full — spectating live")
                                        KruzSupabaseClient.fetchGameSessionDetail(sessionId)?.let { session = mergeGameProfiles(it, session) }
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
                                val winLineList = parseIntList(boardObj.optJSONArray("winLine"))
                                val winLine = winLineList.toSet()
                                val winMark = if (winLineList.size == 3) cells.getOrNull(winLineList[0]).orEmpty() else ""
                                val mySymbol = if (isHost) "X" else "O"
                                Column(
                                    modifier = Modifier.fillMaxWidth(0.92f),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    // Live Series Scoreboard
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(p.bgSubtle)
                                            .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("You · $seriesMe", color = Color(0xFFFF4F04), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Text("Draws $seriesDraw", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Text("$seriesOpp · ${if (isAiMode) "AI" else "Opp"}", color = Color(0xFFEAB308), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    KruzPlayerStrip(
                                        name = oppName,
                                        isActive = topTurnActive,
                                        swatchColor = if (isHost) Color(0xFFEAB308) else Color(0xFFFF4F04),
                                        swatchBorderColor = p.borderHairline,
                                        avatarUrl = oppAvatarUrl,
                                        isSquareAvatar = oppIsSquare,
                                        isAi = isAiMode,
                                        rating = oppRating,
                                        metaBadge = "Playing ${if (isHost) "O" else "X"}",
                                        clockMs = oppClockMs,
                                    )
                                    // Framed elevated Kruz 3×3 board with winning strike-through line
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .graphicsLayer {
                                                rotationX = boardTiltDeg * 0.65f
                                                cameraDistance = 12f * density
                                            }
                                            .shadow(if (is3d) 12.dp else 4.dp, RoundedCornerShape(18.dp))
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(p.bgSubtle)
                                            .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                            .padding(14.dp),
                                    ) {
                                        Column(modifier = Modifier.fillMaxSize()) {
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
                                                                .background(
                                                                    if (isWin) {
                                                                        if (winMark == "X") Color(0xFFFF4F04).copy(alpha = 0.14f)
                                                                        else Color(0xFFEAB308).copy(alpha = 0.16f)
                                                                    } else Color.Transparent,
                                                                )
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
                                        if (winLineList.size == 3) {
                                            Canvas(modifier = Modifier.fillMaxSize()) {
                                                val startIdx = winLineList[0]
                                                val endIdx = winLineList[2]
                                                val sx = ((startIdx % 3) + 0.5f) * (size.width / 3f)
                                                val sy = ((startIdx / 3) + 0.5f) * (size.height / 3f)
                                                val ex = ((endIdx % 3) + 0.5f) * (size.width / 3f)
                                                val ey = ((endIdx / 3) + 0.5f) * (size.height / 3f)
                                                drawLine(
                                                    color = if (winMark == "X") Color(0xFFFF4F04) else Color(0xFFEAB308),
                                                    start = Offset(sx, sy),
                                                    end = Offset(ex, ey),
                                                    strokeWidth = 10f,
                                                    cap = StrokeCap.Round,
                                                )
                                            }
                                        }
                                    }
                                    KruzPlayerStrip(
                                        name = myName,
                                        isActive = bottomTurnActive,
                                        swatchColor = if (isHost) Color(0xFFFF4F04) else Color(0xFFEAB308),
                                        swatchBorderColor = p.borderHairline,
                                        avatarUrl = myAvatarUrl,
                                        isSquareAvatar = myIsSquare,
                                        rating = myRating,
                                        metaBadge = "Playing $mySymbol",
                                        clockMs = myClockMs,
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
                                val p1Count = grid.count { it == 1 }
                                val p2Count = grid.count { it == 2 }
                                fun dropInCol(c: Int) {
                                    if (!isMyTurn) return
                                    val dropR = KruzGameEngines.connect4DropRow(grid, c)
                                    if (dropR < 0) return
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
                                }
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    KruzPlayerStrip(
                                        name = oppName,
                                        isActive = topTurnActive,
                                        swatchColor = if (isHost) Color(0xFFF59E0B) else Color(0xFFFF4F04),
                                        swatchBorderColor = p.borderHairline,
                                        avatarUrl = oppAvatarUrl,
                                        isSquareAvatar = oppIsSquare,
                                        isAi = isAiMode,
                                        rating = oppRating,
                                        metaBadge = "${if (isHost) p2Count else p1Count} discs played",
                                        clockMs = oppClockMs,
                                    )
                                    // Interactive top column drop selector bar
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp).height(22.dp),
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        for (c in 0 until 7) {
                                            val colOpen = isMyTurn && grid[c] == 0
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                                    .clickable(enabled = colOpen) { dropInCol(c) },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (colOpen) {
                                                    Box(Modifier.size(11.dp).clip(CircleShape).background(myDiscColor.copy(alpha = 0.78f)))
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
                                            .border(1.dp, Color(0xFF93C5FD).copy(alpha = 0.22f), RoundedCornerShape(14.dp))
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
                                                                if (isWin) 3.5.dp else if (isLast) 2.dp else 1.dp,
                                                                when {
                                                                    isWin -> Color.White
                                                                    isLast -> Color.White.copy(alpha = 0.78f)
                                                                    else -> Color.Black.copy(alpha = 0.28f)
                                                                },
                                                                CircleShape,
                                                            )
                                                            .clickable(enabled = isMyTurn) { dropInCol(c) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    KruzPlayerStrip(
                                        name = myName,
                                        isActive = bottomTurnActive,
                                        swatchColor = myDiscColor,
                                        swatchBorderColor = p.borderHairline,
                                        avatarUrl = myAvatarUrl,
                                        isSquareAvatar = myIsSquare,
                                        rating = myRating,
                                        metaBadge = "${if (isHost) p1Count else p2Count} discs played",
                                        clockMs = myClockMs,
                                    )
                                }
                            }
                            "checkers" -> {
                                val arr = boardObj.optJSONArray("board") ?: JSONArray()
                                val board = List(64) { i -> arr.optString(i, "") }
                                val turnSide = boardObj.optString("turn", "r")
                                val mustFrom = optIntOrNull(boardObj, "mustContinueFrom")
                                val lastArr = boardObj.optJSONArray("lastMove")
                                val lastFrom = lastArr?.optInt(0, -1) ?: -1
                                val lastTo = lastArr?.optInt(1, -1) ?: -1
                                val mySide = if (isHost) "r" else "b"
                                val redCount = board.count { it == "r" || it == "R" }
                                val blackCount = board.count { it == "b" || it == "B" }
                                val redKings = board.count { it == "R" }
                                val blackKings = board.count { it == "B" }
                                val myCount = if (isHost) redCount else blackCount
                                val oppCount = if (isHost) blackCount else redCount
                                val myKings = if (isHost) redKings else blackKings
                                val oppKings = if (isHost) blackKings else redKings
                                val legal = remember(board, turnSide, isMyTurn, mustFrom) {
                                    if (isMyTurn) KruzGameEngines.getLegalCheckersMoves(board, turnSide, mustFrom) else emptyList()
                                }
                                val targets = remember(selectedIdx, legal) {
                                    if (selectedIdx != null) legal.filter { it.first == selectedIdx }.map { it.second }.toSet() else emptySet()
                                }
                                val flip = if (isSpectator || isHost) manualFlip else !manualFlip
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    KruzPlayerStrip(
                                        name = oppName,
                                        isActive = topTurnActive,
                                        swatchColor = if (isHost) Color(0xFF1D2028) else Color(0xFFC83E2B),
                                        swatchBorderColor = if (isHost) Color(0xFFC8B89A) else Color(0xFFFFF7ED),
                                        avatarUrl = oppAvatarUrl,
                                        isSquareAvatar = oppIsSquare,
                                        isAi = isAiMode,
                                        rating = oppRating,
                                        metaBadge = "$oppCount pieces${if (oppKings > 0) " · ${oppKings}K" else ""}",
                                        clockMs = oppClockMs,
                                    )
                                    if (isMyTurn && mustFrom != null) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFFFF4F04).copy(alpha = 0.12f))
                                                .border(1.dp, Color(0xFFFF4F04).copy(alpha = 0.32f), RoundedCornerShape(10.dp))
                                                .padding(horizontal = 12.dp, vertical = 7.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                "Multi-jump available — continue capturing",
                                                color = Color(0xFFFF4F04),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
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
                                                        val isLast = idx == lastFrom || idx == lastTo
                                                        val bg = when {
                                                            isSel -> Color(0xFFE5A93C)
                                                            isLast -> if (dark) Color(0xFF9A893C) else Color(0xFFC9B963)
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
                                                                                .put("lastMove", JSONArray(listOf(sel, idx)))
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
                                                                        .fillMaxSize(0.32f)
                                                                        .aspectRatio(1f)
                                                                        .clip(CircleShape)
                                                                        .background(Color(0x52000000)),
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
                                        name = myName,
                                        isActive = bottomTurnActive,
                                        swatchColor = if (isHost) Color(0xFFC83E2B) else Color(0xFF1D2028),
                                        swatchBorderColor = if (isHost) Color(0xFFFFF7ED) else Color(0xFFC8B89A),
                                        avatarUrl = myAvatarUrl,
                                        isSquareAvatar = myIsSquare,
                                        rating = myRating,
                                        metaBadge = "$myCount pieces${if (myKings > 0) " · ${myKings}K" else ""}",
                                        clockMs = myClockMs,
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
                                val histArr = boardObj.optJSONArray("moveHistory")
                                val histList = remember(histArr) {
                                    buildList {
                                        if (histArr != null) {
                                            for (i in 0 until histArr.length()) {
                                                val s = histArr.optString(i)
                                                if (s.isNotBlank()) add(s)
                                            }
                                        }
                                    }
                                }
                                val histScroll = rememberScrollState()
                                LaunchedEffect(histList.size) {
                                    if (histList.isNotEmpty()) {
                                        histScroll.animateScrollTo(histScroll.maxValue)
                                    }
                                }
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
                                val flip = if (isSpectator || isHost) manualFlip else !manualFlip
                                val files = "abcdefgh"

                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (histList.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(p.bgSubtle)
                                                .border(1.dp, p.borderHairline, RoundedCornerShape(10.dp))
                                                .horizontalScroll(histScroll)
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            val pairCount = (histList.size + 1) / 2
                                            for (i in 0 until pairCount) {
                                                val wMove = histList.getOrNull(i * 2).orEmpty()
                                                val bMove = histList.getOrNull(i * 2 + 1).orEmpty()
                                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text("${i + 1}.", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                                    Text(wMove, color = p.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                                    if (bMove.isNotEmpty()) {
                                                        Text(bMove, color = p.inkSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    KruzPlayerStrip(
                                        name = oppName,
                                        isActive = topTurnActive,
                                        swatchColor = if (isHost) Color(0xFF1A1B23) else Color(0xFFFFFDF8),
                                        swatchBorderColor = if (isHost) Color(0xFFCFC3AE) else Color(0xFF4A2F1C),
                                        avatarUrl = oppAvatarUrl,
                                        isSquareAvatar = oppIsSquare,
                                        isAi = isAiMode,
                                        rating = oppRating,
                                        captured = oppTaken,
                                        materialAdv = if (myAdv < 0) -myAdv else 0,
                                        showCheckBadge = inCheck && topTurnActive,
                                        clockMs = oppClockMs,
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
                                        name = myName,
                                        isActive = bottomTurnActive,
                                        swatchColor = if (isHost) Color(0xFFFFFDF8) else Color(0xFF1A1B23),
                                        swatchBorderColor = if (isHost) Color(0xFF4A2F1C) else Color(0xFFCFC3AE),
                                        avatarUrl = myAvatarUrl,
                                        isSquareAvatar = myIsSquare,
                                        rating = myRating,
                                        captured = myTaken,
                                        materialAdv = if (myAdv > 0) myAdv else 0,
                                        showCheckBadge = inCheck && bottomTurnActive,
                                        clockMs = myClockMs,
                                     )
                                }
                            }
                        }
                    }

                    // Clean minimal bottom controls (with working Draw Accept / Decline + Spectator view)
                    when {
                        isSpectator -> {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, CircleShape)
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (status == "active") Color(0xFFEF4444) else p.inkMuted),
                                )
                                Text(
                                    if (status == "active") "Room full · Spectating live" else "Match ended · Spectator view",
                                    color = p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        status == "active" && !isAiMode -> {
                            val oppOfferedDraw = drawOfferedBy.isNotBlank() && drawOfferedBy != currentUserId
                            val iOfferedDraw = drawOfferedBy.isNotBlank() && drawOfferedBy == currentUserId
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .clip(CircleShape)
                                        .background(if (oppOfferedDraw) Color(0xFFFF4F04) else Color.Transparent)
                                        .border(1.dp, if (oppOfferedDraw) Color.Transparent else p.borderHairline, CircleShape)
                                        .clickable(enabled = !busy && !iOfferedDraw) {
                                            scope.launch {
                                                val action = if (oppOfferedDraw) "accept" else "offer"
                                                val res = KruzSupabaseClient.offerOrRespondDraw(sessionId, action)
                                                if (res?.optBoolean("ok", false) == true) {
                                                    res.optJSONObject("session")?.let { session = mergeGameProfiles(it, session) }
                                                    onToast(if (oppOfferedDraw) "Draw accepted" else "Draw offer sent")
                                                } else {
                                                    onToast("Could not update draw offer")
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        when {
                                            oppOfferedDraw -> "Accept Draw"
                                            iOfferedDraw -> "Draw Offered"
                                            else -> "Offer Draw"
                                        },
                                        color = if (oppOfferedDraw) Color.White else if (iOfferedDraw) p.inkMuted else p.inkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                if (oppOfferedDraw) {
                                    Box(
                                        modifier = Modifier
                                            .height(42.dp)
                                            .clip(CircleShape)
                                            .border(1.dp, p.borderHairline, CircleShape)
                                            .clickable(enabled = !busy) {
                                                scope.launch {
                                                    val res = KruzSupabaseClient.offerOrRespondDraw(sessionId, "decline")
                                                    if (res?.optBoolean("ok", false) == true) {
                                                        res.optJSONObject("session")?.let { session = mergeGameProfiles(it, session) }
                                                        onToast("Draw declined")
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 14.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("Decline", color = p.inkSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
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
                                                    res.optJSONObject("session")?.let { session = mergeGameProfiles(it, session) }
                                                    onToast("You resigned")
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Resign", color = Color(0xFFDC2626), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
                        status == "finished" && hideEndOverlay && !isSpectator -> {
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
        if (!isSpectator) promoPending?.let { (fromSq, toSq) ->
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
                    if (!isSpectator) {
                        Button(
                            onClick = { handleRestart() },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF4F04)),
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                        ) {
                            Text(if (isAiMode) "Play Again" else "Rematch", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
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
