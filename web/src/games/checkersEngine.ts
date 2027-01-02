// 0 empty, 'r'/'R' host red/flame (moves UP: dr=-1), 'b'/'B' guest dark/white (moves DOWN: dr=+1)
export type CheckerPiece = '' | 'r' | 'R' | 'b' | 'B';

export interface CheckersState {
  board: CheckerPiece[]; // 64 cells row-major
  turn: 'r' | 'b';
  mustContinueFrom?: number | null;
  lastMove?: [number, number] | null;
}

export interface CheckersMove {
  from: number;
  to: number;
  captured?: number;
}

export function createCheckersState(): CheckersState {
  const board: CheckerPiece[] = Array(64).fill('');
  for (let r = 0; r < 8; r++) {
    for (let c = 0; c < 8; c++) {
      if ((r + c) % 2 === 1) {
        if (r < 3) board[r * 8 + c] = 'b';
        else if (r > 4) board[r * 8 + c] = 'r';
      }
    }
  }
  return { board, turn: 'r', mustContinueFrom: null };
}

function belongsTo(piece: CheckerPiece, side: 'r' | 'b'): boolean {
  return side === 'r' ? piece === 'r' || piece === 'R' : piece === 'b' || piece === 'B';
}

function dirsFor(piece: CheckerPiece): [number, number][] {
  if (piece === 'R' || piece === 'B') return [[-1, -1], [-1, 1], [1, -1], [1, 1]];
  if (piece === 'r') return [[-1, -1], [-1, 1]];
  if (piece === 'b') return [[1, -1], [1, 1]];
  return [];
}

function pieceCaptures(board: CheckerPiece[], idx: number, side: 'r' | 'b'): CheckersMove[] {
  const p = board[idx];
  const r = Math.floor(idx / 8);
  const c = idx % 8;
  const opp = side === 'r' ? 'b' : 'r';
  const moves: CheckersMove[] = [];
  for (const [dr, dc] of dirsFor(p)) {
    const mr = r + dr;
    const mc = c + dc;
    const lr = r + dr * 2;
    const lc = c + dc * 2;
    if (lr >= 0 && lr < 8 && lc >= 0 && lc < 8 && belongsTo(board[mr * 8 + mc], opp) && board[lr * 8 + lc] === '') {
      moves.push({ from: idx, to: lr * 8 + lc, captured: mr * 8 + mc });
    }
  }
  return moves;
}

export function getLegalCheckersMoves(state: CheckersState): CheckersMove[] {
  if (state.mustContinueFrom !== null && state.mustContinueFrom !== undefined) {
    return pieceCaptures(state.board, state.mustContinueFrom, state.turn);
  }
  const caps: CheckersMove[] = [];
  const steps: CheckersMove[] = [];
  for (let i = 0; i < 64; i++) {
    const p = state.board[i];
    if (!belongsTo(p, state.turn)) continue;
    caps.push(...pieceCaptures(state.board, i, state.turn));
    const r = Math.floor(i / 8);
    const c = i % 8;
    for (const [dr, dc] of dirsFor(p)) {
      const nr = r + dr;
      const nc = c + dc;
      if (nr >= 0 && nr < 8 && nc >= 0 && nc < 8 && state.board[nr * 8 + nc] === '') {
        steps.push({ from: i, to: nr * 8 + nc });
      }
    }
  }
  return caps.length > 0 ? caps : steps;
}

export function applyCheckersMove(state: CheckersState, from: number, to: number): {
  next: CheckersState;
  winner: 'r' | 'b' | null;
} | null {
  const legal = getLegalCheckersMoves(state);
  const mv = legal.find((m) => m.from === from && m.to === to);
  if (!mv) return null;
  const board = [...state.board];
  let piece = board[from];
  board[from] = '';
  if (mv.captured !== undefined) board[mv.captured] = '';
  const tr = Math.floor(to / 8);
  let promoted = false;
  if (piece === 'r' && tr === 0) { piece = 'R'; promoted = true; }
  if (piece === 'b' && tr === 7) { piece = 'B'; promoted = true; }
  board[to] = piece;

  // Multi-jump chain check
  if (mv.captured !== undefined && !promoted) {
    const more = pieceCaptures(board, to, state.turn);
    if (more.length > 0) {
      return { next: { board, turn: state.turn, mustContinueFrom: to, lastMove: [from, to] }, winner: null };
    }
  }

  const nextTurn = state.turn === 'r' ? 'b' : 'r';
  const nextState: CheckersState = { board, turn: nextTurn, mustContinueFrom: null, lastMove: [from, to] };
  const oppMoves = getLegalCheckersMoves(nextState);
  const oppHasPieces = board.some((p) => belongsTo(p, nextTurn));
  const winner = !oppHasPieces || oppMoves.length === 0 ? state.turn : null;
  return { next: nextState, winner };
}

export function pickBestCheckersAiMove(state: CheckersState): { from: number; to: number } | null {
  const legal = getLegalCheckersMoves(state);
  if (legal.length === 0) return null;
  const scored = legal.map((m) => {
    const tr = Math.floor(m.to / 8);
    const tc = m.to % 8;
    const isCap = m.captured !== undefined ? 40 : 0;
    const promotes = (state.turn === 'r' && tr === 0) || (state.turn === 'b' && tr === 7) ? 30 : 0;
    const center = (3.5 - Math.abs(tc - 3.5)) * 2;
    const advance = state.turn === 'r' ? (7 - tr) : tr;
    return { m, s: isCap + promotes + center + advance + Math.random() * 4 };
  });
  scored.sort((a, b) => b.s - a.s);
  return { from: scored[0].m.from, to: scored[0].m.to };
}
