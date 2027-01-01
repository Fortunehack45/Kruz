export interface TicTacToeState {
  cells: ('' | 'X' | 'O')[];
  turn: 'X' | 'O';
  winLine?: number[] | null;
  isDraw?: boolean;
}

export function createTicTacToeState(): TicTacToeState {
  return { cells: Array(9).fill(''), turn: 'X', winLine: null, isDraw: false };
}

const WIN_LINES = [
  [0, 1, 2], [3, 4, 5], [6, 7, 8],
  [0, 3, 6], [1, 4, 7], [2, 5, 8],
  [0, 4, 8], [2, 4, 6],
];

export function applyTicTacToeMove(state: TicTacToeState, index: number): {
  next: TicTacToeState;
  winner: 'X' | 'O' | null;
  isDraw: boolean;
} | null {
  if (index < 0 || index > 8 || state.cells[index] !== '' || state.winLine || state.isDraw) return null;
  const cells = [...state.cells];
  cells[index] = state.turn;
  let winner: 'X' | 'O' | null = null;
  let winLine: number[] | null = null;
  for (const line of WIN_LINES) {
    const [a, b, c] = line;
    if (cells[a] && cells[a] === cells[b] && cells[a] === cells[c]) {
      winner = cells[a] as 'X' | 'O';
      winLine = line;
      break;
    }
  }
  const isDraw = !winner && cells.every((c) => c !== '');
  return {
    next: { cells, turn: state.turn === 'X' ? 'O' : 'X', winLine, isDraw },
    winner,
    isDraw,
  };
}
