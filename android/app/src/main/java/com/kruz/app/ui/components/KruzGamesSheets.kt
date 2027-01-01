package com.kruz.app.ui.components

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.games.KruzGameEngines
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private data class GameMeta(val id: String, val label: String, val tag: String, val glyph: String)

private val KRUZ_GAME_LIST = listOf(
    GameMeta("chess", "Chess", "Classic 8×8", "♔"),
    GameMeta("tictactoe", "Tic-Tac-Toe", "Quick 3×3", "✕○"),
    GameMeta("connect4", "Connect 4", "6×7 Drop", "●●"),
    GameMeta("checkers", "Checkers", "8×8 Jump", "⛃"),
)

private val CHESS_GLYPHS = mapOf(
    "K" to "♔", "Q" to "♕", "R" to "♖", "B" to "♗", "N" to "♘", "P" to "♙",
    "k" to "♚", "q" to "♛", "r" to "♜", "b" to "♝", "n" to "♞", "p" to "♟",
)

private fun initialBoardJsonFor(gameType: String): JSONObject {
    val obj = JSONObject()
    when (gameType) {
        "chess" -> {
            obj.put("board", JSONArray(KruzGameEngines.initialChessBoard()))
            obj.put("turn", "w")
        }
        "checkers" -> {
            obj.put("board", JSONArray(KruzGameEngines.initialCheckersBoard()))
            obj.put("turn", "r")
        }
        "connect4" -> {
            obj.put("grid", JSONArray(List(42) { 0 }))
            obj.put("turn", 1)
        }
        else -> {
            obj.put("cells", JSONArray(List(9) { "" }))
            obj.put("turn", "X")
        }
    }
    return obj
}

/**
 * Full-screen standalone Campus Games Hub page (NOT a floating modal or sheet).
 * Matches live Supabase v103 schema (`board_state`, `status = "waiting"`, `rating`).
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
        // Standalone full-bleed top app bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Campus Games", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    if (conversationId != null) "Invite a friend in chat" else "Multiplayer · $campus",
                    color = p.inkMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(KruzIcons.CrownFill, contentDescription = null, tint = Color(0xFFFF4F04), modifier = Modifier.size(20.dp))
        }
        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(p.bgSubtle)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf("play" to "Play", "open" to "Open (${openGames.size})", "board" to "Leaderboard").forEach { (id, lbl) ->
                    val active = tab == id
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (active) Color(0xFFFF4F04) else Color.Transparent)
                            .clickable { tab = id }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(lbl, color = if (active) Color.White else p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }

            when (tab) {
                "play" -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                KRUZ_GAME_LIST.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        pair.forEach { g ->
                                            val isBusy = busyType == g.id
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(p.bgCard)
                                                    .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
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
                                                    .padding(16.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(g.glyph, color = Color(0xFFFF4F04), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                                                Text(g.label, color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold)
                                                Text(if (isBusy) "Starting..." else g.tag, color = p.inkMuted, fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (myGames.isNotEmpty()) {
                            item {
                                Text(
                                    "Your Active & Recent Games",
                                    color = p.inkSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                            items(myGames) { gm ->
                                val sid = gm.optString("id")
                                val gt = gm.optString("game_type")
                                val st = gm.optString("status")
                                val meta = KRUZ_GAME_LIST.firstOrNull { it.id == gt }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(p.bgCard)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                        .clickable { if (sid.isNotBlank()) onOpenGame(sid) }
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text("${meta?.label ?: gt} · ${st.replaceFirstChar { it.uppercase() }}", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                        Text("Tap to open board", color = p.inkMuted, fontSize = 12.sp)
                                    }
                                    Text("Play", color = Color(0xFFFF4F04), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }
                "open" -> {
                    if (openGames.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text("No open campus challenges yet. Start one from Play!", color = p.inkMuted, fontSize = 14.sp)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(openGames) { gm ->
                                val sid = gm.optString("id")
                                val gt = gm.optString("game_type")
                                val host = gm.optJSONObject("host")
                                val meta = KRUZ_GAME_LIST.firstOrNull { it.id == gt }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(p.bgCard)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(meta?.label ?: gt, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
                                        Text(host?.optString("display_name").orEmpty().ifBlank { "Campus player" }, color = p.inkMuted, fontSize = 12.sp)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color(0xFFFF4F04))
                                            .clickable {
                                                scope.launch {
                                                    val res = KruzSupabaseClient.acceptGameSession(sid)
                                                    if (res?.optBoolean("ok", false) == true) onOpenGame(sid)
                                                    else onToast(res?.optString("error").orEmpty().ifBlank { "Could not join game." })
                                                }
                                            }
                                            .padding(horizontal = 18.dp, vertical = 8.dp),
                                    ) {
                                        Text("Join", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    Column(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            KRUZ_GAME_LIST.forEach { g ->
                                val active = boardGame == g.id
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) Color(0xFFFF4F04) else p.bgSubtle)
                                        .clickable { boardGame = g.id }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                ) {
                                    Text(g.label, color = if (active) Color.White else p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        if (leaders.isEmpty()) {
                            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                Text("No ranked matches yet on $campus.", color = p.inkMuted, fontSize = 14.sp)
                            }
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(leaders) { row ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(p.bgCard)
                                            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column {
                                            Text(row.optString("display_name").ifBlank { "@${row.optString("handle")}" }, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                            Text("${row.optInt("wins", 0)}W · ${row.optInt("losses", 0)}L · ${row.optInt("draws", 0)}D", color = p.inkMuted, fontSize = 12.sp)
                                        }
                                        Text("${row.optInt("rating", 1200)} ELO", color = Color(0xFFFF4F04), fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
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
 * Full-screen standalone Game Board page (NOT a floating modal or sheet).
 * Guarantees mathematically uniform 1:1 squares for Chess, Checkers, Connect 4, and Tic-Tac-Toe.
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
    var session by remember(sessionId) { mutableStateOf<JSONObject?>(null) }
    var selectedIdx by remember(sessionId) { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }

    BackHandler(onBack = onClose)

    LaunchedEffect(sessionId) {
        while (true) {
            val fresh = KruzSupabaseClient.fetchGameSession(sessionId)
            if (fresh != null) session = fresh
            if (fresh?.optString("status") in listOf("finished", "declined", "abandoned")) break
            delay(2500L)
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
    val boardObj = cur?.optJSONObject("board_state") ?: JSONObject()
    val isHost = hostId.isNotBlank() && hostId == currentUserId
    val isMyTurn = status == "active" && turnUid == currentUserId
    val opponentId = if (isHost) guestId.ifBlank { null } else hostId.ifBlank { null }
    val meta = KRUZ_GAME_LIST.firstOrNull { it.id == gameType }

    fun sendMove(nextBoard: JSONObject, moveJson: JSONObject, nextTurn: String?, winner: String?, moveReason: String?, isDraw: Boolean) {
        if (busy || !isMyTurn) return
        busy = true
        scope.launch {
            val res = KruzSupabaseClient.submitGameMove(sessionId, moveJson, nextBoard, nextTurn, winner, moveReason, isDraw)
            busy = false
            selectedIdx = null
            if (res?.optBoolean("ok", false) == true) {
                res.optJSONObject("session")?.let { session = it }
            } else {
                onToast(res?.optString("error").orEmpty().ifBlank { "Move failed." })
            }
        }
    }

    val statusLabel = when {
        status == "waiting" -> "Waiting for opponent..."
        status == "finished" && winnerId == currentUserId -> "You won${if (reason.isNotBlank()) " · $reason" else ""}!"
        status == "finished" && winnerId.isBlank() -> "Draw${if (reason.isNotBlank()) " · $reason" else ""}"
        status == "finished" -> "Game over${if (reason.isNotBlank()) " · $reason" else ""}"
        isMyTurn -> "Your turn"
        else -> "Opponent's turn"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .clickable(enabled = false) {}
            .navigationBarsPadding(),
    ) {
        // Standalone full-bleed top app bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(20.dp))
                }
                Column {
                    Text(meta?.label ?: "Campus Game", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        statusLabel,
                        color = if (isMyTurn || (status == "finished" && winnerId == currentUserId)) Color(0xFFFF4F04) else p.inkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (gameType == "chess") {
                Text(
                    if (isHost) "White" else "Black",
                    color = p.inkPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.bgSubtle)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

        if (cur == null) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text("Loading game...", color = p.inkMuted, fontSize = 14.sp)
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
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Text("Accept Challenge", color = Color.White, fontWeight = FontWeight.ExtraBold)
                    }
                } else {
                    // Turn indicator strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(p.bgCard)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (isMyTurn) Color(0xFFFF4F04) else p.inkMuted),
                            )
                            Text(statusLabel, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("Moves: ${cur.optInt("move_count", 0)}", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                // Perfectly even centered board container
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    when (gameType) {
                        "tictactoe" -> {
                            val arr = boardObj.optJSONArray("cells") ?: JSONArray()
                            val cells = List(9) { i -> arr.optString(i, "") }
                            val turnMark = boardObj.optString("turn", "X")
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth(0.86f)
                                    .aspectRatio(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                for (r in 0 until 3) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        for (c in 0 until 3) {
                                            val idx = r * 3 + c
                                            val mark = cells[idx]
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(p.bgCard)
                                                    .border(1.5.dp, if (mark == "X") Color(0xFFFF4F04) else p.borderHairline, RoundedCornerShape(18.dp))
                                                    .clickable(enabled = isMyTurn && mark.isEmpty()) {
                                                        val next = cells.toMutableList()
                                                        next[idx] = turnMark
                                                        val wMark = KruzGameEngines.tttWinner(next)
                                                        val full = next.none { it.isEmpty() }
                                                        val nextTurn = if (turnMark == "X") "O" else "X"
                                                        val nb = JSONObject().put("cells", JSONArray(next)).put("turn", nextTurn)
                                                        sendMove(
                                                            nextBoard = nb,
                                                            moveJson = JSONObject().put("cell", idx).put("mark", turnMark),
                                                            nextTurn = if (wMark != null || full) null else opponentId,
                                                            winner = if (wMark != null) currentUserId else null,
                                                            moveReason = if (wMark != null) "three_in_a_row" else if (full) "draw" else null,
                                                            isDraw = wMark == null && full,
                                                        )
                                                    },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    mark,
                                                    color = if (mark == "X") Color(0xFFFF4F04) else p.inkPrimary,
                                                    fontSize = 44.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        "connect4" -> {
                            val arr = boardObj.optJSONArray("grid") ?: JSONArray()
                            val grid = List(42) { i -> arr.optInt(i, 0) }
                            val turnP = boardObj.optInt("turn", 1)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(7f / 6f)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgCard)
                                    .border(1.5.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (r in 0 until 6) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        for (c in 0 until 7) {
                                            val v = grid[r * 7 + c]
                                            val discColor = when (v) {
                                                1 -> Color(0xFFFF4F04)
                                                2 -> Color(0xFFFBBF24)
                                                else -> p.bgCanvas
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                                    .aspectRatio(1f)
                                                    .clip(CircleShape)
                                                    .background(discColor)
                                                    .border(1.dp, p.borderHairline, CircleShape)
                                                    .clickable(enabled = isMyTurn) {
                                                        val dropR = KruzGameEngines.connect4DropRow(grid, c)
                                                        if (dropR < 0) return@clickable
                                                        val next = grid.toMutableList()
                                                        next[dropR * 7 + c] = turnP
                                                        val winP = KruzGameEngines.connect4Winner(next, dropR, c)
                                                        val full = next.none { it == 0 }
                                                        val nb = JSONObject().put("grid", JSONArray(next)).put("turn", if (turnP == 1) 2 else 1)
                                                        sendMove(
                                                            nextBoard = nb,
                                                            moveJson = JSONObject().put("col", c).put("row", dropR),
                                                            nextTurn = if (winP != 0 || full) null else opponentId,
                                                            winner = if (winP != 0) currentUserId else null,
                                                            moveReason = if (winP != 0) "connect4" else if (full) "draw" else null,
                                                            isDraw = winP == 0 && full,
                                                        )
                                                    },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        "checkers" -> {
                            val arr = boardObj.optJSONArray("board") ?: JSONArray()
                            val board = List(64) { i -> arr.optString(i, "") }
                            val turnSide = boardObj.optString("turn", "r")
                            val mySide = if (isHost) "r" else "b"
                            val legal = remember(board, turnSide, isMyTurn) {
                                if (isMyTurn) KruzGameEngines.getLegalCheckersMoves(board, turnSide) else emptyList()
                            }
                            val targets = remember(selectedIdx, legal) {
                                if (selectedIdx != null) legal.filter { it.first == selectedIdx }.map { it.second }.toSet() else emptySet()
                            }
                            val flip = !isHost
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(2.dp, p.borderHairline, RoundedCornerShape(10.dp)),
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
                                                    isSel -> Color(0xFFFF4F04)
                                                    dark -> Color(0xFF8B5E3C)
                                                    else -> Color(0xFFE9DFCE)
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .fillMaxHeight()
                                                        .background(bg)
                                                        .clickable(enabled = isMyTurn) {
                                                            val sel = selectedIdx
                                                            if (sel != null && isTarget) {
                                                                val sr = sel / 8
                                                                val sc = sel % 8
                                                                val sp = board[sel]
                                                                val next = board.toMutableList()
                                                                if (kotlin.math.abs(r - sr) == 2) {
                                                                    next[((sr + r) / 2) * 8 + ((sc + c) / 2)] = ""
                                                                }
                                                                next[sel] = ""
                                                                next[idx] = if ((turnSide == "r" && r == 0) || (turnSide == "b" && r == 7)) sp.uppercase() else sp
                                                                val oppSide = if (turnSide == "r") "b" else "r"
                                                                val oppLeft = next.any { it.lowercase() == oppSide }
                                                                val nb = JSONObject().put("board", JSONArray(next)).put("turn", oppSide)
                                                                sendMove(
                                                                    nextBoard = nb,
                                                                    moveJson = JSONObject().put("from", sel).put("to", idx),
                                                                    nextTurn = if (!oppLeft) null else opponentId,
                                                                    winner = if (!oppLeft) currentUserId else null,
                                                                    moveReason = if (!oppLeft) "capture_all" else null,
                                                                    isDraw = false,
                                                                )
                                                            } else if (piece.lowercase() == mySide && legal.any { it.first == idx }) {
                                                                selectedIdx = idx
                                                            } else {
                                                                selectedIdx = null
                                                            }
                                                        },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    if (isTarget) {
                                                        Box(Modifier.size(12.dp).clip(CircleShape).background(Color(0xCCFF4F04)))
                                                    }
                                                    if (piece.isNotEmpty()) {
                                                        val isRed = piece.lowercase() == "r"
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxSize(0.74f)
                                                                .aspectRatio(1f)
                                                                .clip(CircleShape)
                                                                .background(if (isRed) Color(0xFFFF4F04) else Color(0xFF1E1F26))
                                                                .border(2.dp, if (piece.first().isUpperCase()) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.45f), CircleShape),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            // PERFECT 8x8 CHESS BOARD — mathematically uniform 1:1 cells, zero unevenness
                            val arr = boardObj.optJSONArray("board") ?: JSONArray()
                            val board = List(64) { i -> arr.optString(i, "") }
                            val turnColor = boardObj.optString("turn", "w")
                            val myColor = if (isHost) "w" else "b"
                            val lastArr = boardObj.optJSONArray("lastMove")
                            val lastFrom = lastArr?.optInt(0, -1) ?: -1
                            val lastTo = lastArr?.optInt(1, -1) ?: -1
                            val inCheck = remember(board, turnColor) { KruzGameEngines.isChessKingInCheck(board, turnColor) }
                            val checkedKingIdx = if (inCheck) KruzGameEngines.findKingIndex(board, turnColor) else -1
                            val legalTargets = remember(board, selectedIdx, turnColor, isMyTurn) {
                                if (isMyTurn && selectedIdx != null) {
                                    KruzGameEngines.getLegalChessMoves(board, selectedIdx!!, turnColor).toSet()
                                } else emptySet()
                            }
                            val flip = !isHost
                            val files = "abcdefgh"
                            val pieceTextStyle = TextStyle(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                lineHeight = 28.sp,
                                fontSize = 27.sp,
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        2.dp,
                                        if (inCheck) Color(0xFFEF4444) else p.borderHairline,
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
                                                    isCheckedKing -> Color(0xFFEF4444).copy(alpha = 0.72f)
                                                    isSel -> Color(0xFFFF4F04)
                                                    isLast -> if (isDark) Color(0xFF9C7248) else Color(0xFFCBB182)
                                                    isDark -> Color(0xFF7B573C)
                                                    else -> Color(0xFFEBDDC6)
                                                }
                                                val coordColor = if (isDark) Color(0xFFEBDDC6).copy(alpha = 0.78f) else Color(0xFF7B573C).copy(alpha = 0.78f)
                                                val glyph = CHESS_GLYPHS[piece].orEmpty()

                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .fillMaxHeight()
                                                        .background(sqBg)
                                                        .clickable(enabled = isMyTurn) {
                                                            val sel = selectedIdx
                                                            if (sel != null && isTarget) {
                                                                val outcome = KruzGameEngines.applyChessMove(board, sel, idx, turnColor)
                                                                if (outcome != null) {
                                                                    val nb = JSONObject()
                                                                        .put("board", JSONArray(outcome.nextBoard))
                                                                        .put("turn", outcome.nextTurn)
                                                                        .put("lastMove", JSONArray(listOf(sel, idx)))
                                                                    val winUid = outcome.winnerColor?.let {
                                                                        if (it == myColor) currentUserId else opponentId
                                                                    }
                                                                    sendMove(
                                                                        nextBoard = nb,
                                                                        moveJson = JSONObject().put("from", sel).put("to", idx),
                                                                        nextTurn = if (outcome.winnerColor != null || outcome.isDraw) null else opponentId,
                                                                        winner = winUid,
                                                                        moveReason = outcome.reason,
                                                                        isDraw = outcome.isDraw,
                                                                    )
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
                                                                    .fillMaxSize(0.3f)
                                                                    .aspectRatio(1f)
                                                                    .clip(CircleShape)
                                                                    .background(Color(0x99000000)),
                                                            )
                                                        } else {
                                                            Box(
                                                                modifier = Modifier
                                                                    .fillMaxSize(0.92f)
                                                                    .aspectRatio(1f)
                                                                    .border(3.dp, Color(0xCCFF4F04), CircleShape),
                                                            )
                                                        }
                                                    }
                                                    if (glyph.isNotEmpty()) {
                                                        val isWhitePiece = piece.first().isUpperCase()
                                                        Text(
                                                            text = glyph,
                                                            style = pieceTextStyle,
                                                            color = if (isWhitePiece) Color.White else Color(0xFF121216),
                                                        )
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

                // Bottom action row
                if (status == "active") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .border(1.dp, p.borderHairline, CircleShape)
                                .clickable {
                                    scope.launch {
                                        val res = KruzSupabaseClient.offerOrRespondDraw(sessionId, "offer")
                                        onToast(if (res?.optBoolean("ok", false) == true) "Draw offer sent" else "Could not offer draw")
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Offer Draw", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444).copy(alpha = 0.14f))
                                .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f), CircleShape)
                                .clickable {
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
                            Text("Resign", color = Color(0xFFEF4444), fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Spacer(Modifier.height(46.dp))
                }
            }
        }
    }
}
