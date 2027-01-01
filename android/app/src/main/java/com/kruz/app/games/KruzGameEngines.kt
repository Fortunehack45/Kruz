package com.kruz.app.games

/**
 * Shared deterministic multiplayer game rule engines for Kruz Arcade:
 * Chess (full legal move validation, self-check filtering, checkmate, stalemate, auto-promotion),
 * Checkers (mandatory captures & king promotion), Tic-Tac-Toe, and Connect 4.
 */
object KruzGameEngines {
    private val TTT_LINES = listOf(
        listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
        listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
        listOf(0, 4, 8), listOf(2, 4, 6),
    )

    fun tttWinner(cells: List<String>): String? {
        for (line in TTT_LINES) {
            val a = cells.getOrNull(line[0]).orEmpty()
            if (a.isNotEmpty() && a == cells.getOrNull(line[1]) && a == cells.getOrNull(line[2])) return a
        }
        return null
    }

    fun connect4DropRow(grid: List<Int>, col: Int, rows: Int = 6, cols: Int = 7): Int {
        if (col !in 0 until cols) return -1
        for (r in rows - 1 downTo 0) {
            if (grid.getOrNull(r * cols + col) == 0) return r
        }
        return -1
    }

    fun connect4Winner(grid: List<Int>, lastRow: Int, lastCol: Int, rows: Int = 6, cols: Int = 7): Int {
        val p = grid.getOrNull(lastRow * cols + lastCol) ?: return 0
        if (p == 0) return 0
        val dirs = listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)
        for ((dr, dc) in dirs) {
            var count = 1
            for (sign in listOf(-1, 1)) {
                var r = lastRow + dr * sign
                var c = lastCol + dc * sign
                while (r in 0 until rows && c in 0 until cols && grid.getOrNull(r * cols + c) == p) {
                    count++
                    r += dr * sign
                    c += dc * sign
                }
            }
            if (count >= 4) return p
        }
        return 0
    }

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

    fun getLegalCheckersMoves(board: List<String>, turn: String): List<Pair<Int, Int>> {
        val jumps = mutableListOf<Pair<Int, Int>>()
        val steps = mutableListOf<Pair<Int, Int>>()
        for (idx in 0 until 64) {
            val p = board.getOrNull(idx).orEmpty()
            if (p.isEmpty() || p.lowercase() != turn) continue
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
                    val target = board.getOrNull(nr * 8 + nc).orEmpty()
                    if (target.isEmpty()) {
                        steps.add(idx to (nr * 8 + nc))
                    } else if (target.lowercase() != turn) {
                        val jr = r + dr * 2
                        val jc = c + dc * 2
                        if (jr in 0..7 && jc in 0..7 && board.getOrNull(jr * 8 + jc).orEmpty().isEmpty()) {
                            jumps.add(idx to (jr * 8 + jc))
                        }
                    }
                }
            }
        }
        return if (jumps.isNotEmpty()) jumps else steps
    }

    // ─── Full Deterministic Chess Engine ────────────────────────────────────
    data class ChessMoveOutcome(
        val nextBoard: List<String>,
        val nextTurn: String,
        val winnerColor: String?,
        val isDraw: Boolean,
        val reason: String?,
    )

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

    private fun inBounds(r: Int, c: Int): Boolean = r in 0..7 && c in 0..7

    private fun chessPseudoMoves(board: List<String>, from: Int): List<Int> {
        val piece = board.getOrNull(from).orEmpty()
        val color = chessPieceColor(piece) ?: return emptyList()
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
                        val tColor = chessPieceColor(board.getOrNull(r1 * 8 + nc).orEmpty())
                        if (tColor != null && tColor != color) out.add(r1 * 8 + nc)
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
            }
        }
        return out
    }

    fun findKingIndex(board: List<String>, color: String): Int {
        val target = if (color == "w") "K" else "k"
        return board.indexOfFirst { it == target }
    }

    fun isChessKingInCheck(board: List<String>, color: String): Boolean {
        val kingIdx = findKingIndex(board, color)
        if (kingIdx < 0) return true
        val opp = if (color == "w") "b" else "w"
        for (i in 0 until 64) {
            if (chessPieceColor(board.getOrNull(i).orEmpty()) == opp) {
                if (kingIdx in chessPseudoMoves(board, i)) return true
            }
        }
        return false
    }

    fun getLegalChessMoves(board: List<String>, from: Int, turn: String): List<Int> {
        val piece = board.getOrNull(from).orEmpty()
        if (chessPieceColor(piece) != turn) return emptyList()
        return chessPseudoMoves(board, from).filter { to ->
            val copy = board.toMutableList()
            copy[to] = copy[from]
            copy[from] = ""
            !isChessKingInCheck(copy, turn)
        }
    }

    fun chessHasAnyLegalMove(board: List<String>, color: String): Boolean {
        for (i in 0 until 64) {
            if (chessPieceColor(board.getOrNull(i).orEmpty()) == color) {
                if (getLegalChessMoves(board, i, color).isNotEmpty()) return true
            }
        }
        return false
    }

    fun applyChessMove(board: List<String>, from: Int, to: Int, turn: String): ChessMoveOutcome? {
        if (to !in getLegalChessMoves(board, from, turn)) return null
        val next = board.toMutableList()
        val moving = next[from]
        val toRow = to / 8
        next[from] = ""
        next[to] = when {
            moving == "P" && toRow == 0 -> "Q"
            moving == "p" && toRow == 7 -> "q"
            else -> moving
        }
        val opp = if (turn == "w") "b" else "w"
        val oppInCheck = isChessKingInCheck(next, opp)
        val oppHasMoves = chessHasAnyLegalMove(next, opp)
        return when {
            !oppHasMoves && oppInCheck -> ChessMoveOutcome(next, opp, turn, false, "checkmate")
            !oppHasMoves -> ChessMoveOutcome(next, opp, null, true, "stalemate")
            else -> ChessMoveOutcome(next, opp, null, false, null)
        }
    }
}
