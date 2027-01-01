import Foundation

public enum KruzGameEngines {
    private static let tttLines = [
        [0, 1, 2], [3, 4, 5], [6, 7, 8],
        [0, 3, 6], [1, 4, 7], [2, 5, 8],
        [0, 4, 8], [2, 4, 6],
    ]

    public static func tttWinner(cells: [String]) -> String? {
        for line in tttLines {
            let a = cells[line[0]]
            if !a.isEmpty && a == cells[line[1]] && a == cells[line[2]] { return a }
        }
        return nil
    }

    public static func connect4DropRow(grid: [Int], col: Int, rows: Int = 6, cols: Int = 7) -> Int {
        guard col >= 0 && col < cols else { return -1 }
        for r in stride(from: rows - 1, through: 0, by: -1) {
            if grid[r * cols + col] == 0 { return r }
        }
        return -1
    }

    public static func connect4Winner(grid: [Int], lastRow: Int, lastCol: Int, rows: Int = 6, cols: Int = 7) -> Int {
        let p = grid[lastRow * cols + lastCol]
        guard p != 0 else { return 0 }
        let dirs = [(0, 1), (1, 0), (1, 1), (1, -1)]
        for (dr, dc) in dirs {
            var count = 1
            for sign in [-1, 1] {
                var r = lastRow + dr * sign
                var c = lastCol + dc * sign
                while r >= 0 && r < rows && c >= 0 && c < cols && grid[r * cols + c] == p {
                    count += 1
                    r += dr * sign
                    c += dc * sign
                }
            }
            if count >= 4 { return p }
        }
        return 0
    }

    public static func initialChessBoard() -> [String] {
        var b = Array(repeating: "", count: 64)
        let back = ["r", "n", "b", "q", "k", "b", "n", "r"]
        for i in 0..<8 { b[i] = back[i]; b[8 + i] = "p"; b[48 + i] = "P"; b[56 + i] = back[i].uppercased() }
        return b
    }

    public static func initialCheckersBoard() -> [String] {
        var b = Array(repeating: "", count: 64)
        for r in 0..<8 {
            for c in 0..<8 where (r + c) % 2 == 1 {
                if r < 3 { b[r * 8 + c] = "b" }
                else if r > 4 { b[r * 8 + c] = "r" }
            }
        }
        return b
    }
}
