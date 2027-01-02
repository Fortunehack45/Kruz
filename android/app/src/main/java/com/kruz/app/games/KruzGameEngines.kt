package com.kruz.app.games

import kotlin.math.abs

/**
 * Shared deterministic multiplayer & Solo AI game rule engines for Kruz Arcade:
 * - Chess: Castling (K/Q side), En Passant, Pawn Promotion (Q/R/B/N), pin-safe legality,
 *   Check, Checkmate, Stalemate, Insufficient Material draw, captured material, & 2-ply AI.
 * - Checkers: Mandatory captures, multi-jump chains, king promotion, zero-move win, & AI.
 * - Connect 4: Winning cell indices & tactical AI.
 * - Tic-Tac-Toe: Winning line indices & minimax AI.
 */
object KruzGameEngines {
    private val TTT_LINES = listOf(
        listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
        listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
        listOf(0, 4, 8), listOf(2, 4, 6),
    )

    fun tttWinningLine(cells: List<String>): List<Int> {
        for (line in TTT_LINES) {
            val a = cells.getOrNull(line[0]).orEmpty()
            if (a.isNotEmpty() && a == cells.getOrNull(line[1]) && a == cells.getOrNull(line[2])) return line
        }
        return emptyList()
    }

    fun tttWinner(cells: List<String>): String? {
        val line = tttWinningLine(cells)
        return if (line.isNotEmpty()) cells.getOrNull(line[0]) else null
    }

    private fun tttMinimax(cells: MutableList<String>, turn: String, aiMark: String, depth: Int): Int {
        val w = tttWinner(cells)
        if (w == aiMark) return 10 - depth
        if (w != null) return depth - 10
        if (cells.none { it.isEmpty() }) return 0
        val opp = if (turn == "X") "O" else "X"
        var best = if (turn == aiMark) -100 else 100
        for (i in 0..8) {
            if (cells[i].isNotEmpty()) continue
            cells[i] = turn
            val s = tttMinimax(cells, opp, aiMark, depth + 1)
            cells[i] = ""
            best = if (turn == aiMark) maxOf(best, s) else minOf(best, s)
        }
        return best
    }

    fun pickBestTttAiCell(cells: List<String>, aiMark: String): Int? {
        val copy = cells.toMutableList()
        val opp = if (aiMark == "X") "O" else "X"
        var bestScore = -1000
        val best = mutableListOf<Int>()
        for (i in 0..8) {
            if (copy[i].isNotEmpty()) continue
            copy[i] = aiMark
            val s = tttMinimax(copy, opp, aiMark, 0)
            copy[i] = ""
            if (s > bestScore) {
                bestScore = s
                best.clear()
                best.add(i)
            } else if (s == bestScore) {
                best.add(i)
            }
        }
        return best.randomOrNull()
    }

    fun connect4DropRow(grid: List<Int>, col: Int, rows: Int = 6, cols: Int = 7): Int {
        if (col !in 0 until cols) return -1
        for (r in rows - 1 downTo 0) {
            if (grid.getOrNull(r * cols + col) == 0) return r
        }
        return -1
    }

    fun connect4WinningCells(grid: List<Int>, lastRow: Int, lastCol: Int, rows: Int = 6, cols: Int = 7): List<Int> {
        val p = grid.getOrNull(lastRow * cols + lastCol) ?: return emptyList()
        if (p == 0) return emptyList()
        val dirs = listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)
        for ((dr, dc) in dirs) {
            val line = mutableListOf(lastRow * cols + lastCol)
            for (sign in listOf(-1, 1)) {
                var r = lastRow + dr * sign
                var c = lastCol + dc * sign
                while (r in 0 until rows && c in 0 until cols && grid.getOrNull(r * cols + c) == p) {
                    line.add(r * cols + c)
                    r += dr * sign
                    c += dc * sign
                }
            }
            if (line.size >= 4) return line
        }
        return emptyList()
    }

    fun connect4Winner(grid: List<Int>, lastRow: Int, lastCol: Int, rows: Int = 6, cols: Int = 7): Int {
        return if (connect4WinningCells(grid, lastRow, lastCol, rows, cols).size >= 4) {
            grid.getOrNull(lastRow * cols + lastCol) ?: 0
        } else 0
    }

    fun pickBestConnect4AiCol(grid: List<Int>, aiPlayer: Int): Int? {
        val valid = (0..6).filter { connect4DropRow(grid, it) >= 0 }
        if (valid.isEmpty()) return null
        val opp = if (aiPlayer == 1) 2 else 1
        // Win immediately
        for (c in valid) {
            val r = connect4DropRow(grid, c)
            val copy = grid.toMutableList()
            copy[r * 7 + c] = aiPlayer
            if (connect4Winner(copy, r, c) == aiPlayer) return c
        }
        // Block immediate opponent win
        for (c in valid) {
            val r = connect4DropRow(grid, c)
            val copy = grid.toMutableList()
            copy[r * 7 + c] = opp
            if (connect4Winner(copy, r, c) == opp) return c
        }
        // Prefer center columns that don't hand opponent an immediate winning drop
        val safe = valid.filter { c ->
            val r = connect4DropRow(grid, c)
            val copy = grid.toMutableList()
            copy[r * 7 + c] = aiPlayer
            val r2 = connect4DropRow(copy, c)
            if (r2 < 0) true else {
                copy[r2 * 7 + c] = opp
                connect4Winner(copy, r2, c) != opp
            }
        }
        val pool = if (safe.isNotEmpty()) safe else valid
        return pool.minByOrNull { abs(it - 3) }
    }

    // ─── Checkers Engine (Multi-Jump + Mandatory Captures + AI) ───────────
    data class CheckersMoveOutcome(
        val nextBoard: List<String>,
        val nextTurn: String,
        val mustContinueFrom: Int?,
        val winnerSide: String?,
    )

    fun initialCheckersBoard(): List<String> = MutableList(64) { idx ->
        val r = idx / 8
        val c = idx % 8
        if ((r + c) % 2 == 1) {
            when {
                r < 3 -> "b"
                r > 4 -> "r"
                else -> ""
            }
        } else ""
    }

    private fun checkersPieceCaptures(board: List<String>, idx: Int, turn: String): List<Pair<Int, Int>> {
        val p = board.getOrNull(idx).orEmpty()
        if (p.isEmpty() || p.lowercase() != turn) return emptyList()
        val r = idx / 8
        val c = idx % 8
        val isKing = p.first().isUpperCase()
        val drList = when {
            isKing -> listOf(-1, 1)
            turn == "r" -> listOf(-1)
            else -> listOf(1)
        }
        val jumps = mutableListOf<Pair<Int, Int>>()
        for (dr in drList) {
            for (dc in listOf(-1, 1)) {
                val nr = r + dr
                val nc = c + dc
                val jr = r + dr * 2
                val jc = c + dc * 2
                if (jr !in 0..7 || jc !in 0..7 || nr !in 0..7 || nc !in 0..7) continue
                val mid = board.getOrNull(nr * 8 + nc).orEmpty()
                if (mid.isNotEmpty() && mid.lowercase() != turn && board.getOrNull(jr * 8 + jc).orEmpty().isEmpty()) {
                    jumps.add(idx to (jr * 8 + jc))
                }
            }
        }
        return jumps
    }

    fun getLegalCheckersMoves(board: List<String>, turn: String, mustContinueFrom: Int? = null): List<Pair<Int, Int>> {
        if (mustContinueFrom != null) return checkersPieceCaptures(board, mustContinueFrom, turn)
        val jumps = mutableListOf<Pair<Int, Int>>()
        val steps = mutableListOf<Pair<Int, Int>>()
        for (idx in 0 until 64) {
            val p = board.getOrNull(idx).orEmpty()
            if (p.isEmpty() || p.lowercase() != turn) continue
            jumps.addAll(checkersPieceCaptures(board, idx, turn))
            val r = idx / 8
            val c = idx % 8
            val isKing = p.first().isUpperCase()
            val drList = when {
                isKing -> listOf(-1, 1)
                turn == "r" -> listOf(-1)
                else -> listOf(1)
            }
            for (dr in drList) {
                for (dc in listOf(-1, 1)) {
                    val nr = r + dr
                    val nc = c + dc
                    if (nr !in 0..7 || nc !in 0..7) continue
                    if (board.getOrNull(nr * 8 + nc).orEmpty().isEmpty()) {
                        steps.add(idx to (nr * 8 + nc))
                    }
                }
            }
        }
        return if (jumps.isNotEmpty()) jumps else steps
    }

    fun applyCheckersMove(
        board: List<String>,
        from: Int,
        to: Int,
        turn: String,
        mustContinueFrom: Int? = null,
    ): CheckersMoveOutcome? {
        val legal = getLegalCheckersMoves(board, turn, mustContinueFrom)
        if ((from to to) !in legal) return null
        val sr = from / 8
        val sc = from % 8
        val tr = to / 8
        val tc = to % 8
        val sp = board[from]
        val next = board.toMutableList()
        val isCapture = abs(tr - sr) == 2
        if (isCapture) {
            next[((sr + tr) / 2) * 8 + ((sc + tc) / 2)] = ""
        }
        next[from] = ""
        val promoted = (turn == "r" && sp == "r" && tr == 0) || (turn == "b" && sp == "b" && tr == 7)
        next[to] = if (promoted) sp.uppercase() else sp

        if (isCapture && !promoted) {
            val more = checkersPieceCaptures(next, to, turn)
            if (more.isNotEmpty()) {
                return CheckersMoveOutcome(next, turn, to, null)
            }
        }

        val opp = if (turn == "r") "b" else "r"
        val oppHasPieces = next.any { it.isNotEmpty() && it.lowercase() == opp }
        val oppHasMoves = getLegalCheckersMoves(next, opp, null).isNotEmpty()
        val winner = if (!oppHasPieces || !oppHasMoves) turn else null
        return CheckersMoveOutcome(next, opp, null, winner)
    }

    fun pickBestCheckersAiMove(board: List<String>, turn: String, mustContinueFrom: Int? = null): Pair<Int, Int>? {
        val legal = getLegalCheckersMoves(board, turn, mustContinueFrom)
        if (legal.isEmpty()) return null
        return legal.maxByOrNull { (from, to) ->
            val sr = from / 8
            val tr = to / 8
            val tc = to % 8
            val capBonus = if (abs(tr - sr) == 2) 45 else 0
            val promoBonus = if ((turn == "r" && tr == 0) || (turn == "b" && tr == 7)) 30 else 0
            val centerBonus = (3.5 - abs(tc - 3.5)) * 2.0
            val advance = if (turn == "r") (7 - tr) else tr
            capBonus + promoBonus + centerBonus + advance
        }
    }

    // ─── Full Tournament Chess Engine (Castling, EP, Promotion, AI) ────────
    data class ChessCastling(
        val wK: Boolean = true,
        val wQ: Boolean = true,
        val bK: Boolean = true,
        val bQ: Boolean = true,
    )

    data class ChessMoveOutcome(
        val nextBoard: List<String>,
        val nextTurn: String,
        val castling: ChessCastling,
        val epSquare: Int?,
        val winnerColor: String?,
        val isDraw: Boolean,
        val reason: String?,
    )

    data class CapturedChessInfo(
        val whiteCaptured: List<String>, // black pieces taken by white
        val blackCaptured: List<String>, // white pieces taken by black
        val materialDiff: Int, // positive = white ahead
    )

    private val PIECE_VAL = mapOf("P" to 1, "N" to 3, "B" to 3, "R" to 5, "Q" to 9, "K" to 0)

    fun initialChessBoard(): List<String> {
        val out = MutableList(64) { "" }
        listOf("r", "n", "b", "q", "k", "b", "n", "r").forEachIndexed { i, p -> out[i] = p }
        for (i in 8..15) out[i] = "p"
        for (i in 48..55) out[i] = "P"
        listOf("R", "N", "B", "Q", "K", "B", "N", "R").forEachIndexed { i, p -> out[56 + i] = p }
        return out
    }

    fun chessPieceColor(piece: String): String? = when {
        piece.isEmpty() -> null
        piece.first().isUpperCase() -> "w"
        else -> "b"
    }

    fun isChessPromotionMove(board: List<String>, from: Int, to: Int): Boolean {
        val p = board.getOrNull(from).orEmpty()
        return (p == "P" && to / 8 == 0) || (p == "p" && to / 8 == 7)
    }

    private fun inBounds(r: Int, c: Int): Boolean = r in 0..7 && c in 0..7

    private fun isSquareAttacked(
        board: List<String>,
        sq: Int,
        byColor: String,
        epSquare: Int? = null,
    ): Boolean {
        for (i in 0 until 64) {
            if (chessPieceColor(board.getOrNull(i).orEmpty()) == byColor) {
                if (sq in chessPseudoMoves(board, i, ChessCastling(false, false, false, false), epSquare, includeCastle = false)) {
                    return true
                }
            }
        }
        return false
    }

    private fun chessPseudoMoves(
        board: List<String>,
        from: Int,
        castling: ChessCastling,
        epSquare: Int?,
        includeCastle: Boolean,
    ): List<Int> {
        val piece = board.getOrNull(from).orEmpty()
        val color = chessPieceColor(piece) ?: return emptyList()
        val opp = if (color == "w") "b" else "w"
        val r = from / 8
        val c = from % 8
        val kind = piece.lowercase()
        val out = mutableListOf<Int>()

        fun slide(dirs: List<Pair<Int, Int>>) {
            for ((dr, dc) in dirs) {
                var nr = r + dr
                var nc = c + dc
                while (inBounds(nr, nc)) {
                    val idx = nr * 8 + nc
                    val targetColor = chessPieceColor(board.getOrNull(idx).orEmpty())
                    if (targetColor == null) {
                        out.add(idx)
                    } else {
                        if (targetColor != color) out.add(idx)
                        break
                    }
                    nr += dr
                    nc += dc
                }
            }
        }

        when (kind) {
            "p" -> {
                val dir = if (color == "w") -1 else 1
                val startRow = if (color == "w") 6 else 1
                val r1 = r + dir
                if (inBounds(r1, c) && board.getOrNull(r1 * 8 + c).orEmpty().isEmpty()) {
                    out.add(r1 * 8 + c)
                    val r2 = r + dir * 2
                    if (r == startRow && board.getOrNull(r2 * 8 + c).orEmpty().isEmpty()) {
                        out.add(r2 * 8 + c)
                    }
                }
                for (dc in listOf(-1, 1)) {
                    val nc = c + dc
                    if (inBounds(r1, nc)) {
                        val ti = r1 * 8 + nc
                        val tColor = chessPieceColor(board.getOrNull(ti).orEmpty())
                        if ((tColor != null && tColor != color) || ti == epSquare) out.add(ti)
                    }
                }
            }
            "n" -> {
                val jumps = listOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)
                for ((dr, dc) in jumps) {
                    val nr = r + dr
                    val nc = c + dc
                    if (inBounds(nr, nc)) {
                        val idx = nr * 8 + nc
                        if (chessPieceColor(board.getOrNull(idx).orEmpty()) != color) out.add(idx)
                    }
                }
            }
            "b" -> slide(listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1))
            "r" -> slide(listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1))
            "q" -> slide(listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1, -1 to 0, 1 to 0, 0 to -1, 0 to 1))
            "k" -> {
                for (dr in -1..1) {
                    for (dc in -1..1) {
                        if (dr == 0 && dc == 0) continue
                        val nr = r + dr
                        val nc = c + dc
                        if (inBounds(nr, nc)) {
                            val idx = nr * 8 + nc
                            if (chessPieceColor(board.getOrNull(idx).orEmpty()) != color) out.add(idx)
                        }
                    }
                }
                if (includeCastle && !isSquareAttacked(board, from, opp, epSquare)) {
                    if (color == "w" && r == 7 && c == 4) {
                        if (castling.wK && board[61].isEmpty() && board[62].isEmpty() &&
                            !isSquareAttacked(board, 61, "b", epSquare) && !isSquareAttacked(board, 62, "b", epSquare)
                        ) out.add(62)
                        if (castling.wQ && board[59].isEmpty() && board[58].isEmpty() && board[57].isEmpty() &&
                            !isSquareAttacked(board, 59, "b", epSquare) && !isSquareAttacked(board, 58, "b", epSquare)
                        ) out.add(58)
                    }
                    if (color == "b" && r == 0 && c == 4) {
                        if (castling.bK && board[5].isEmpty() && board[6].isEmpty() &&
                            !isSquareAttacked(board, 5, "w", epSquare) && !isSquareAttacked(board, 6, "w", epSquare)
                        ) out.add(6)
                        if (castling.bQ && board[3].isEmpty() && board[2].isEmpty() && board[1].isEmpty() &&
                            !isSquareAttacked(board, 3, "w", epSquare) && !isSquareAttacked(board, 2, "w", epSquare)
                        ) out.add(2)
                    }
                }
            }
        }
        return out
    }

    private data class RawChessResult(val board: List<String>, val castling: ChessCastling, val epSquare: Int?)

    private fun applyChessRaw(
        board: List<String>,
        from: Int,
        to: Int,
        castling: ChessCastling,
        epSquare: Int?,
        promotionChar: Char,
    ): RawChessResult {
        val next = board.toMutableList()
        val p = next[from]
        var nextEp: Int? = null
        var wK = castling.wK
        var wQ = castling.wQ
        var bK = castling.bK
        var bQ = castling.bQ

        // En passant capture
        if (p.equals("P", ignoreCase = true) && to == epSquare && next[to].isEmpty()) {
            val capSq = if (p == "P") to + 8 else to - 8
            if (capSq in 0..63) next[capSq] = ""
        }

        next[to] = p
        next[from] = ""

        // Double pawn push sets epSquare
        if (p == "P" && from / 8 == 6 && to / 8 == 4) nextEp = from - 8
        if (p == "p" && from / 8 == 1 && to / 8 == 3) nextEp = from + 8

        // Pawn promotion
        val safePromo = promotionChar.uppercaseChar().takeIf { it in listOf('Q', 'R', 'B', 'N') } ?: 'Q'
        if (p == "P" && to / 8 == 0) next[to] = safePromo.toString()
        if (p == "p" && to / 8 == 7) next[to] = safePromo.lowercaseChar().toString()

        // Castling rook shift
        if (p == "K" && from == 60 && to == 62) { next[61] = "R"; next[63] = "" }
        if (p == "K" && from == 60 && to == 58) { next[59] = "R"; next[56] = "" }
        if (p == "k" && from == 4 && to == 6) { next[5] = "r"; next[7] = "" }
        if (p == "k" && from == 4 && to == 2) { next[3] = "r"; next[0] = "" }

        if (p == "K") { wK = false; wQ = false }
        if (p == "k") { bK = false; bQ = false }
        if (from == 63 || to == 63) wK = false
        if (from == 56 || to == 56) wQ = false
        if (from == 7 || to == 7) bK = false
        if (from == 0 || to == 0) bQ = false

        return RawChessResult(next, ChessCastling(wK, wQ, bK, bQ), nextEp)
    }

    fun findKingIndex(board: List<String>, color: String): Int {
        val target = if (color == "w") "K" else "k"
        return board.indexOfFirst { it == target }
    }

    fun isChessKingInCheck(board: List<String>, color: String, epSquare: Int? = null): Boolean {
        val kingIdx = findKingIndex(board, color)
        if (kingIdx < 0) return true
        val opp = if (color == "w") "b" else "w"
        return isSquareAttacked(board, kingIdx, opp, epSquare)
    }

    fun getLegalChessMoves(
        board: List<String>,
        from: Int,
        turn: String,
        castling: ChessCastling = ChessCastling(),
        epSquare: Int? = null,
    ): List<Int> {
        val piece = board.getOrNull(from).orEmpty()
        if (chessPieceColor(piece) != turn) return emptyList()
        return chessPseudoMoves(board, from, castling, epSquare, includeCastle = true).filter { to ->
            val raw = applyChessRaw(board, from, to, castling, epSquare, 'Q')
            !isChessKingInCheck(raw.board, turn, raw.epSquare)
        }
    }

    fun chessHasAnyLegalMove(
        board: List<String>,
        color: String,
        castling: ChessCastling = ChessCastling(),
        epSquare: Int? = null,
    ): Boolean {
        for (i in 0 until 64) {
            if (chessPieceColor(board.getOrNull(i).orEmpty()) == color) {
                if (getLegalChessMoves(board, i, color, castling, epSquare).isNotEmpty()) return true
            }
        }
        return false
    }

    fun isInsufficientMaterial(board: List<String>): Boolean {
        val nonKing = board.filter { it.isNotEmpty() && !it.equals("K", ignoreCase = true) }
        if (nonKing.isEmpty()) return true
        if (nonKing.size == 1 && nonKing[0].uppercase() in listOf("B", "N")) return true
        if (nonKing.size == 2 && nonKing.all { it.equals("B", ignoreCase = true) }) {
            val bIdx = board.indices.filter { board[it].equals("B", ignoreCase = true) }
            if (bIdx.size == 2) {
                val c1 = (bIdx[0] / 8 + bIdx[0] % 8) % 2
                val c2 = (bIdx[1] / 8 + bIdx[1] % 8) % 2
                if (c1 == c2) return true
            }
        }
        return false
    }

    fun getCapturedChessPieces(board: List<String>): CapturedChessInfo {
        val start = mapOf("P" to 8, "N" to 2, "B" to 2, "R" to 2, "Q" to 1, "p" to 8, "n" to 2, "b" to 2, "r" to 2, "q" to 1)
        val live = mutableMapOf<String, Int>()
        for (p in board) if (p.isNotEmpty()) live[p] = (live[p] ?: 0) + 1
        val whiteCap = mutableListOf<String>()
        val blackCap = mutableListOf<String>()
        var wMat = 0
        var bMat = 0
        for (k in listOf("Q", "R", "B", "N", "P")) {
            val wl = live[k] ?: 0
            val bl = live[k.lowercase()] ?: 0
            val valEach = PIECE_VAL[k] ?: 0
            wMat += wl * valEach
            bMat += bl * valEach
            repeat(((start[k.lowercase()] ?: 0) - bl).coerceAtLeast(0)) { whiteCap.add(k.lowercase()) }
            repeat(((start[k] ?: 0) - wl).coerceAtLeast(0)) { blackCap.add(k) }
        }
        return CapturedChessInfo(whiteCap, blackCap, wMat - bMat)
    }

    fun applyChessMove(
        board: List<String>,
        from: Int,
        to: Int,
        turn: String,
        castling: ChessCastling = ChessCastling(),
        epSquare: Int? = null,
        promotionChar: Char = 'Q',
    ): ChessMoveOutcome? {
        if (to !in getLegalChessMoves(board, from, turn, castling, epSquare)) return null
        val raw = applyChessRaw(board, from, to, castling, epSquare, promotionChar)
        val opp = if (turn == "w") "b" else "w"
        val oppInCheck = isChessKingInCheck(raw.board, opp, raw.epSquare)
        val oppHasMoves = chessHasAnyLegalMove(raw.board, opp, raw.castling, raw.epSquare)
        return when {
            !oppHasMoves && oppInCheck -> ChessMoveOutcome(raw.board, opp, raw.castling, raw.epSquare, turn, false, "checkmate")
            !oppHasMoves -> ChessMoveOutcome(raw.board, opp, raw.castling, raw.epSquare, null, true, "stalemate")
            isInsufficientMaterial(raw.board) -> ChessMoveOutcome(raw.board, opp, raw.castling, raw.epSquare, null, true, "insufficient_material")
            else -> ChessMoveOutcome(raw.board, opp, raw.castling, raw.epSquare, null, false, null)
        }
    }

    private fun evaluateChess(board: List<String>): Int {
        var score = 0
        for (i in 0 until 64) {
            val p = board[i]
            if (p.isEmpty()) continue
            val u = p.uppercase()
            val base = (PIECE_VAL[u] ?: 0) * 100
            val r = i / 8
            val c = i % 8
            val center = (3.5 - abs(r - 3.5)) + (3.5 - abs(c - 3.5))
            val adv = if (u == "P") (if (p == "P") (6 - r) * 10 else (r - 1) * 10) else 0
            val s = base + (center * if (u == "P" || u == "N") 5 else 2).toInt() + adv
            score += if (p.first().isUpperCase()) s else -s
        }
        return score
    }

    fun pickBestChessAiMove(
        board: List<String>,
        turn: String,
        castling: ChessCastling = ChessCastling(),
        epSquare: Int? = null,
    ): Pair<Int, Int>? {
        val maximizing = turn == "w"
        val opp = if (maximizing) "b" else "w"
        var bestMove: Pair<Int, Int>? = null
        var bestScore = if (maximizing) Int.MIN_VALUE else Int.MAX_VALUE
        for (from in 0 until 64) {
            if (chessPieceColor(board[from]) != turn) continue
            for (to in getLegalChessMoves(board, from, turn, castling, epSquare)) {
                val raw = applyChessRaw(board, from, to, castling, epSquare, 'Q')
                var replyBest = if (maximizing) Int.MAX_VALUE else Int.MIN_VALUE
                var hasReply = false
                for (rf in 0 until 64) {
                    if (chessPieceColor(raw.board[rf]) != opp) continue
                    for (rt in getLegalChessMoves(raw.board, rf, opp, raw.castling, raw.epSquare)) {
                        hasReply = true
                        val after = applyChessRaw(raw.board, rf, rt, raw.castling, raw.epSquare, 'Q')
                        val ev = evaluateChess(after.board)
                        if (maximizing) {
                            if (ev < replyBest) replyBest = ev
                        } else {
                            if (ev > replyBest) replyBest = ev
                        }
                    }
                }
                val score = if (!hasReply) {
                    if (isChessKingInCheck(raw.board, opp, raw.epSquare)) (if (maximizing) 99999 else -99999) else 0
                } else {
                    replyBest + (if (isChessKingInCheck(raw.board, opp, raw.epSquare)) (if (maximizing) 18 else -18) else 0)
                }
                if (maximizing && score > bestScore) {
                    bestScore = score
                    bestMove = from to to
                } else if (!maximizing && score < bestScore) {
                    bestScore = score
                    bestMove = from to to
                }
            }
        }
        return bestMove
    }
}
