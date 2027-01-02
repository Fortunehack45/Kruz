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

function tttCheckWinner(cells: ('' | 'X' | 'O')[]): 'X' | 'O' | null {
  for (const [a, b, c] of WIN_LINES) {
    if (cells[a] && cells[a] === cells[b] && cells[a] === cells[c]) return cells[a] as 'X' | 'O';
  }
  return null;
}

function tttMinimax(cells: ('' | 'X' | 'O')[], turn: 'X' | 'O', ai: 'X' | 'O', depth: number): number {
  const w = tttCheckWinner(cells);
  if (w === ai) return 10 - depth;
  if (w) return depth - 10;
  if (cells.every((c) => c !== '')) return 0;
  const opp: 'X' | 'O' = turn === 'X' ? 'O' : 'X';
  let best = turn === ai ? -100 : 100;
  for (let i = 0; i < 9; i++) {
    if (cells[i] !== '') continue;
    cells[i] = turn;
    const score = tttMinimax(cells, opp, ai, depth + 1);
    cells[i] = '';
    best = turn === ai ? Math.max(best, score) : Math.min(best, score);
  }
  return best;
}

export function pickBestTicTacToeAiCell(state: TicTacToeState): number | null {
  const ai = state.turn;
  const opp: 'X' | 'O' = ai === 'X' ? 'O' : 'X';
  const copy = [...state.cells];
  let bestScore = -1000;
  const candidates: number[] = [];
  for (let i = 0; i < 9; i++) {
    if (copy[i] !== '') continue;
    copy[i] = ai;
    const s = tttMinimax(copy, opp, ai, 0);
    copy[i] = '';
    if (s > bestScore) {
      bestScore = s;
      candidates.length = 0;
      candidates.push(i);
    } else if (s === bestScore) {
      candidates.push(i);
    }
  }
  if (candidates.length === 0) return null;
  return candidates[Math.floor(Math.random() * candidates.length)];
}
