package com.kruz.app.games

/**
 * Shared deterministic multiplayer game rule engines for Kruz Arcade:
 * Chess, Tic-Tac-Toe, Connect 4, and Checkers (matching Web & iOS).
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

    fun initialChessBoard(): List<String> {
        val out = MutableList(64) { "" }
        listOf("r", "n", "b", "q", "k", "b", "n", "r").forEachIndexed { i, p -> out[i] = p }
        for (i in 8..15) out[i] = "p"
        for (i in 48..55) out[i] = "P"
        listOf("R", "N", "B", "Q", "K", "B", "N", "R").forEachIndexed { i, p -> out[56 + i] = p }
        return out
    }
}
