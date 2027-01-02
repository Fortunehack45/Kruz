// Uppercase = white (host, moves up from row 6), lowercase = black (guest, moves down from row 1)
export type ChessPiece = '' | 'P' | 'N' | 'B' | 'R' | 'Q' | 'K' | 'p' | 'n' | 'b' | 'r' | 'q' | 'k';

export interface ChessState {
  board: ChessPiece[]; // 64 cells row-major (row 0 = rank 8)
  turn: 'w' | 'b';
  castling: { wK: boolean; wQ: boolean; bK: boolean; bQ: boolean };
  epSquare: number | null;
  lastMove?: [number, number] | null;
  moveHistory?: string[];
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

export function isChessPromotionMove(state: ChessState, from: number, to: number): boolean {
  const p = state.board[from];
  if (p === 'P' && Math.floor(to / 8) === 0) return true;
  if (p === 'p' && Math.floor(to / 8) === 7) return true;
  return false;
}

function applyRaw(state: ChessState, from: number, to: number, promotion: 'Q' | 'R' | 'B' | 'N' = 'Q'): ChessState {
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

  // Promotion (selectable Q/R/B/N)
  if (p === 'P' && Math.floor(to / 8) === 0) board[to] = promotion;
  if (p === 'p' && Math.floor(to / 8) === 7) board[to] = promotion.toLowerCase() as ChessPiece;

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

export function isInsufficientMaterial(board: ChessPiece[]): boolean {
  const nonKing = board.filter((p) => p !== '' && p.toUpperCase() !== 'K');
  if (nonKing.length === 0) return true;
  if (nonKing.length === 1 && (nonKing[0].toUpperCase() === 'B' || nonKing[0].toUpperCase() === 'N')) return true;
  if (nonKing.length === 2 && nonKing.every((p) => p.toUpperCase() === 'B')) {
    const bIdx: number[] = [];
    board.forEach((p, idx) => { if (p.toUpperCase() === 'B') bIdx.push(idx); });
    if (bIdx.length === 2) {
      const c1 = (Math.floor(bIdx[0] / 8) + (bIdx[0] % 8)) % 2;
      const c2 = (Math.floor(bIdx[1] / 8) + (bIdx[1] % 8)) % 2;
      if (c1 === c2) return true;
    }
  }
  return false;
}

const PIECE_VALUES: Record<string, number> = { P: 1, N: 3, B: 3, R: 5, Q: 9, K: 0 };

export function getCapturedChessPieces(board: ChessPiece[]): {
  whiteCaptured: ChessPiece[]; // black pieces captured by white
  blackCaptured: ChessPiece[]; // white pieces captured by black
  materialDiff: number; // positive = white advantage
} {
  const startCounts: Record<string, number> = {
    P: 8, N: 2, B: 2, R: 2, Q: 1,
    p: 8, n: 2, b: 2, r: 2, q: 1,
  };
  const live: Record<string, number> = {};
  for (const p of board) {
    if (p) live[p] = (live[p] || 0) + 1;
  }
  const order = ['Q', 'R', 'B', 'N', 'P'];
  const whiteCaptured: ChessPiece[] = [];
  const blackCaptured: ChessPiece[] = [];
  let whiteMat = 0;
  let blackMat = 0;
  for (const k of order) {
    const wLive = live[k] || 0;
    const bLive = live[k.toLowerCase()] || 0;
    whiteMat += wLive * PIECE_VALUES[k];
    blackMat += bLive * PIECE_VALUES[k];
    const missW = Math.max(0, startCounts[k] - wLive);
    const missB = Math.max(0, startCounts[k.toLowerCase()] - bLive);
    for (let i = 0; i < missB; i++) whiteCaptured.push(k.toLowerCase() as ChessPiece);
    for (let i = 0; i < missW; i++) blackCaptured.push(k as ChessPiece);
  }
  return { whiteCaptured, blackCaptured, materialDiff: whiteMat - blackMat };
}

export function applyChessMove(
  state: ChessState,
  from: number,
  to: number,
  promotion: 'Q' | 'R' | 'B' | 'N' = 'Q',
): {
  next: ChessState;
  winner: 'w' | 'b' | null;
  isDraw: boolean;
  reason: string | null;
} | null {
  const legal = getLegalChessMoves(state, from);
  if (!legal.includes(to)) return null;
  const next = applyRaw(state, from, to, promotion);
  const files = 'abcdefgh';
  const movedPiece = state.board[from];
  const captured = state.board[to] !== '' || (movedPiece.toUpperCase() === 'P' && to === state.epSquare);
  const fc = from % 8;
  const tc = to % 8;
  const tr = Math.floor(to / 8);
  const isCastle = movedPiece.toUpperCase() === 'K' && Math.abs(tc - fc) === 2;
  const promoted = movedPiece.toUpperCase() === 'P' && (tr === 0 || tr === 7);
  let san = isCastle
    ? tc > fc ? 'O-O' : 'O-O-O'
    : `${movedPiece.toUpperCase() === 'P' ? (captured ? files[fc] : '') : movedPiece.toUpperCase()}${captured ? 'x' : ''}${files[tc]}${8 - tr}${promoted ? `=${promotion}` : ''}`;

  const hasMoves = hasAnyLegalChessMove(next);
  const inCheck = isKingInCheck(next, next.turn);
  if (!hasMoves && inCheck) san += '#';
  else if (inCheck) san += '+';
  next.moveHistory = [...(state.moveHistory || []), san];

  if (!hasMoves) {
    if (inCheck) {
      return { next, winner: state.turn, isDraw: false, reason: 'checkmate' };
    }
    return { next, winner: null, isDraw: true, reason: 'stalemate' };
  }
  if (isInsufficientMaterial(next.board)) {
    return { next, winner: null, isDraw: true, reason: 'insufficient_material' };
  }
  return { next, winner: null, isDraw: false, reason: null };
}

function evaluateChessBoard(state: ChessState): number {
  let score = 0;
  for (let i = 0; i < 64; i++) {
    const p = state.board[i];
    if (!p) continue;
    const upper = p.toUpperCase();
    const base = PIECE_VALUES[upper] * 100;
    const r = Math.floor(i / 8);
    const c = i % 8;
    const centerBonus = (3.5 - Math.abs(r - 3.5)) + (3.5 - Math.abs(c - 3.5));
    const pawnAdv = upper === 'P' ? (isWhite(p) ? (6 - r) * 10 : (r - 1) * 10) : 0;
    const pieceScore = base + centerBonus * (upper === 'P' || upper === 'N' ? 5 : 2) + pawnAdv;
    score += isWhite(p) ? pieceScore : -pieceScore;
  }
  return score;
}

export function pickBestChessAiMove(state: ChessState): { from: number; to: number; promotion: 'Q' } | null {
  const maximizing = state.turn === 'w';
  const allMoves: { from: number; to: number; next: ChessState; score: number }[] = [];
  for (let from = 0; from < 64; from++) {
    if (!isColor(state.board[from], state.turn)) continue;
    for (const to of getLegalChessMoves(state, from)) {
      const next = applyRaw(state, from, to, 'Q');
      let score = evaluateChessBoard(next);
      // 1-ply reply lookahead (2-ply total, fast <25ms)
      let bestReply = maximizing ? Infinity : -Infinity;
      let hasReply = false;
      for (let rf = 0; rf < 64; rf++) {
        if (!isColor(next.board[rf], next.turn)) continue;
        const rMoves = getLegalChessMoves(next, rf);
        for (const rt of rMoves) {
          hasReply = true;
          const after = applyRaw(next, rf, rt, 'Q');
          const ev = evaluateChessBoard(after);
          if (maximizing ? ev < bestReply : ev > bestReply) bestReply = ev;
        }
      }
      if (!hasReply) {
        score = isKingInCheck(next, next.turn)
          ? (maximizing ? 99999 : -99999)
          : 0;
      } else {
        score = bestReply;
      }
      if (isKingInCheck(next, next.turn)) score += maximizing ? 18 : -18;
      allMoves.push({ from, to, next, score: score + (Math.random() - 0.5) * 8 });
    }
  }
  if (allMoves.length === 0) return null;
  allMoves.sort((a, b) => (maximizing ? b.score - a.score : a.score - b.score));
  return { from: allMoves[0].from, to: allMoves[0].to, promotion: 'Q' };
}
