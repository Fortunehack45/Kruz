export const C4_ROWS = 6;
export const C4_COLS = 7;

export interface Connect4State {
  // Flat 42-cell array row-major (row 0 = top, row 5 = bottom)
  grid: (0 | 1 | 2)[];
  turn: 1 | 2;
  winCells?: number[] | null;
  isDraw?: boolean;
}

export function createConnect4State(): Connect4State {
  return { grid: Array(C4_ROWS * C4_COLS).fill(0), turn: 1, winCells: null, isDraw: false };
}

export function applyConnect4Move(state: Connect4State, col: number): {
  next: Connect4State;
  row: number;
  winner: 1 | 2 | null;
  isDraw: boolean;
} | null {
  if (col < 0 || col >= C4_COLS || state.winCells || state.isDraw) return null;
  let targetRow = -1;
  for (let r = C4_ROWS - 1; r >= 0; r--) {
    if (state.grid[r * C4_COLS + col] === 0) {
      targetRow = r;
      break;
    }
  }
  if (targetRow === -1) return null;
  const grid = [...state.grid];
  const player = state.turn;
  grid[targetRow * C4_COLS + col] = player;

  const dirs = [[0, 1], [1, 0], [1, 1], [1, -1]];
  let winCells: number[] | null = null;
  for (const [dr, dc] of dirs) {
    const line = [targetRow * C4_COLS + col];
    for (const sign of [-1, 1]) {
      let r = targetRow + dr * sign;
      let c = col + dc * sign;
      while (r >= 0 && r < C4_ROWS && c >= 0 && c < C4_COLS && grid[r * C4_COLS + c] === player) {
        line.push(r * C4_COLS + c);
        r += dr * sign;
        c += dc * sign;
      }
    }
    if (line.length >= 4) {
      winCells = line;
      break;
    }
  }

  const winner = winCells ? player : null;
  const isDraw = !winner && grid.every((c) => c !== 0);
  return {
    next: { grid, turn: player === 1 ? 2 : 1, winCells, isDraw },
    row: targetRow,
    winner,
    isDraw,
  };
}
