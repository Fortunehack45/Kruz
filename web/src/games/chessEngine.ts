// Uppercase = white (host, moves up from row 6), lowercase = black (guest, moves down from row 1)
export type ChessPiece = '' | 'P' | 'N' | 'B' | 'R' | 'Q' | 'K' | 'p' | 'n' | 'b' | 'r' | 'q' | 'k';

export interface ChessState {
  board: ChessPiece[]; // 64 cells row-major (row 0 = rank 8)
  turn: 'w' | 'b';
  castling: { wK: boolean; wQ: boolean; bK: boolean; bQ: boolean };
  epSquare: number | null;
  lastMove?: [number, number] | null;
}

export const CHESS_GLYPHS: Record<string, string> = {
  K: '♔', Q: '♕', R: '♖', B: '♗', N: '♘', P: '♙',
  k: '♚', q: '♛', r: '♜', b: '♝', n: '♞', p: '♟',
};

export function createChessState(): ChessState {
  const row0: ChessPiece[] = ['r', 'n', 'b', 'q', 'k', 'b', 'n', 'r'];
  const row1: ChessPiece[] = Array(8).fill('p');
  const row6: ChessPiece[] = Array(8).fill('P');
  const row7: ChessPiece[] = ['R', 'N', 'B', 'Q', 'K', 'B', 'N', 'R'];
  const empty: ChessPiece[] = Array(32).fill('');
  return {
    board: [...row0, ...row1, ...empty, ...row6, ...row7],
    turn: 'w',
    castling: { wK: true, wQ: true, bK: true, bQ: true },
    epSquare: null,
    lastMove: null,
  };
}

const isWhite = (p: ChessPiece) => p !== '' && p === p.toUpperCase();
const isColor = (p: ChessPiece, c: 'w' | 'b') => p !== '' && (c === 'w' ? isWhite(p) : !isWhite(p));
const inBounds = (r: number, c: number) => r >= 0 && r < 8 && c >= 0 && c < 8;

function pseudoMovesFrom(state: ChessState, idx: number, includeCastle = true): number[] {
  const b = state.board;
  const p = b[idx];
  if (!p) return [];
  const color: 'w' | 'b' = isWhite(p) ? 'w' : 'b';
  const opp: 'w' | 'b' = color === 'w' ? 'b' : 'w';
  const r = Math.floor(idx / 8);
  const c = idx % 8;
  const kind = p.toUpperCase();
  const out: number[] = [];

  const slide = (dirs: [number, number][]) => {
    for (const [dr, dc] of dirs) {
      let nr = r + dr, nc = c + dc;
      while (inBounds(nr, nc)) {
        const ti = nr * 8 + nc;
        if (!b[ti]) out.push(ti);
        else {
          if (isColor(b[ti], opp)) out.push(ti);
          break;
        }
        nr += dr; nc += dc;
      }
    }
  };

  if (kind === 'P') {
    const dir = color === 'w' ? -1 : 1;
    const startRow = color === 'w' ? 6 : 1;
    if (inBounds(r + dir, c) && !b[(r + dir) * 8 + c]) {
      out.push((r + dir) * 8 + c);
      if (r === startRow && !b[(r + dir * 2) * 8 + c]) out.push((r + dir * 2) * 8 + c);
    }
    for (const dc of [-1, 1]) {
      if (inBounds(r + dir, c + dc)) {
        const ti = (r + dir) * 8 + (c + dc);
        if (isColor(b[ti], opp) || ti === state.epSquare) out.push(ti);
      }
    }
  } else if (kind === 'N') {
    for (const [dr, dc] of [[-2, -1], [-2, 1], [-1, -2], [-1, 2], [1, -2], [1, 2], [2, -1], [2, 1]]) {
      const nr = r + dr, nc = c + dc;
      if (inBounds(nr, nc) && !isColor(b[nr * 8 + nc], color)) out.push(nr * 8 + nc);
    }
  } else if (kind === 'B') {
    slide([[-1, -1], [-1, 1], [1, -1], [1, 1]]);
  } else if (kind === 'R') {
    slide([[-1, 0], [1, 0], [0, -1], [0, 1]]);
  } else if (kind === 'Q') {
    slide([[-1, -1], [-1, 1], [1, -1], [1, 1], [-1, 0], [1, 0], [0, -1], [0, 1]]);
  } else if (kind === 'K') {
    for (const [dr, dc] of [[-1, -1], [-1, 0], [-1, 1], [0, -1], [0, 1], [1, -1], [1, 0], [1, 1]]) {
      const nr = r + dr, nc = c + dc;
      if (inBounds(nr, nc) && !isColor(b[nr * 8 + nc], color)) out.push(nr * 8 + nc);
    }
    if (includeCastle && !isKingInCheck(state, color)) {
      if (color === 'w' && r === 7 && c === 4) {
        if (state.castling.wK && !b[61] && !b[62] && !isSquareAttacked(state, 61, 'b') && !isSquareAttacked(state, 62, 'b')) out.push(62);
        if (state.castling.wQ && !b[59] && !b[58] && !b[57] && !isSquareAttacked(state, 59, 'b') && !isSquareAttacked(state, 58, 'b')) out.push(58);
      }
      if (color === 'b' && r === 0 && c === 4) {
        if (state.castling.bK && !b[5] && !b[6] && !isSquareAttacked(state, 5, 'w') && !isSquareAttacked(state, 6, 'w')) out.push(6);
        if (state.castling.bQ && !b[3] && !b[2] && !b[1] && !isSquareAttacked(state, 3, 'w') && !isSquareAttacked(state, 2, 'w')) out.push(2);
      }
    }
  }
  return out;
}

function isSquareAttacked(state: ChessState, sq: number, byColor: 'w' | 'b'): boolean {
  for (let i = 0; i < 64; i++) {
    if (!isColor(state.board[i], byColor)) continue;
    const moves = pseudoMovesFrom(state, i, false);
    if (moves.includes(sq)) return true;
  }
  return false;
}

export function isKingInCheck(state: ChessState, color: 'w' | 'b'): boolean {
  const k: ChessPiece = color === 'w' ? 'K' : 'k';
  const kIdx = state.board.indexOf(k);
  if (kIdx === -1) return true;
  return isSquareAttacked(state, kIdx, color === 'w' ? 'b' : 'w');
}

function applyRaw(state: ChessState, from: number, to: number): ChessState {
  const board = [...state.board];
  const p = board[from];
  const castling = { ...state.castling };
  let epSquare: number | null = null;

  // En passant capture
  if (p.toUpperCase() === 'P' && to === state.epSquare && !board[to]) {
    const capSq = isWhite(p) ? to + 8 : to - 8;
    board[capSq] = '';
  }

  board[to] = p;
  board[from] = '';

  // Double pawn push
  if (p === 'P' && Math.floor(from / 8) === 6 && Math.floor(to / 8) === 4) epSquare = from - 8;
  if (p === 'p' && Math.floor(from / 8) === 1 && Math.floor(to / 8) === 3) epSquare = from + 8;

  // Promotion (auto-queen for crisp mobile play)
  if (p === 'P' && Math.floor(to / 8) === 0) board[to] = 'Q';
  if (p === 'p' && Math.floor(to / 8) === 7) board[to] = 'q';

  // Castling rook shift
  if (p === 'K' && from === 60 && to === 62) { board[61] = 'R'; board[63] = ''; }
  if (p === 'K' && from === 60 && to === 58) { board[59] = 'R'; board[56] = ''; }
  if (p === 'k' && from === 4 && to === 6) { board[5] = 'r'; board[7] = ''; }
  if (p === 'k' && from === 4 && to === 2) { board[3] = 'r'; board[0] = ''; }

  if (p === 'K') { castling.wK = false; castling.wQ = false; }
  if (p === 'k') { castling.bK = false; castling.bQ = false; }
  if (from === 63 || to === 63) castling.wK = false;
  if (from === 56 || to === 56) castling.wQ = false;
  if (from === 7 || to === 7) castling.bK = false;
  if (from === 0 || to === 0) castling.bQ = false;

  return { board, turn: state.turn === 'w' ? 'b' : 'w', castling, epSquare, lastMove: [from, to] };
}

export function getLegalChessMoves(state: ChessState, from: number): number[] {
  const p = state.board[from];
  if (!isColor(p, state.turn)) return [];
  return pseudoMovesFrom(state, from, true).filter((to) => {
    const next = applyRaw(state, from, to);
    return !isKingInCheck(next, state.turn);
  });
}

export function hasAnyLegalChessMove(state: ChessState): boolean {
  for (let i = 0; i < 64; i++) {
    if (isColor(state.board[i], state.turn) && getLegalChessMoves(state, i).length > 0) return true;
  }
  return false;
}

export function applyChessMove(state: ChessState, from: number, to: number): {
  next: ChessState;
  winner: 'w' | 'b' | null;
  isDraw: boolean;
  reason: string | null;
} | null {
  const legal = getLegalChessMoves(state, from);
  if (!legal.includes(to)) return null;
  const next = applyRaw(state, from, to);
  const hasMoves = hasAnyLegalChessMove(next);
  if (!hasMoves) {
    if (isKingInCheck(next, next.turn)) {
      return { next, winner: state.turn, isDraw: false, reason: 'checkmate' };
    }
    return { next, winner: null, isDraw: true, reason: 'stalemate' };
  }
  return { next, winner: null, isDraw: false, reason: null };
}
