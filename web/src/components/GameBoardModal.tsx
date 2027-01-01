import { useEffect, useMemo, useState } from 'react';
import { ArrowLeft, Flag, Handshake, Trophy } from '@phosphor-icons/react';
import { supabase } from '../services/supabase';
import {
  acceptGameSession,
  offerOrRespondDraw,
  resignGameSession,
  submitGameMove,
} from '../services/kruzApi';
import { applyCheckersMove, getLegalCheckersMoves, type CheckersState } from '../games/checkersEngine';
import { applyChessMove, CHESS_GLYPHS, getLegalChessMoves, isKingInCheck, type ChessState } from '../games/chessEngine';
import { applyConnect4Move, C4_COLS, C4_ROWS, type Connect4State } from '../games/connect4Engine';
import { applyTicTacToeMove, type TicTacToeState } from '../games/ticTacToeEngine';
import { KRUZ_GAMES, type GameSessionRecord } from '../games/types';

interface GameBoardModalProps {
  sessionId: string;
  currentUserId: string;
  onClose: () => void;
  onToast: (msg: string) => void;
}

const FILES = 'abcdefgh';

/**
 * Full-screen standalone Game Board page (NOT a floating modal or dialog).
 * Uses strict `minmax(0, 1fr)` columns & rows inside an `aspect-ratio: 1 / 1` board
 * so every single square is guaranteed mathematically identical in size.
 */
export function GameBoardModal({ sessionId, currentUserId, onClose, onToast }: GameBoardModalProps) {
  const [session, setSession] = useState<GameSessionRecord | null>(null);
  const [loading, setLoading] = useState(true);
  const [selected, setSelected] = useState<number | null>(null);
  const [busy, setBusy] = useState(false);

  const loadSession = async () => {
    const { data } = await supabase.from('game_sessions').select('*').eq('id', sessionId).single();
    if (data) setSession(data as GameSessionRecord);
    setLoading(false);
  };

  useEffect(() => {
    void loadSession();
    const channel = supabase
      .channel(`kruz-game-${sessionId}`)
      .on(
        'postgres_changes',
        { event: 'UPDATE', schema: 'public', table: 'game_sessions', filter: `id=eq.${sessionId}` },
        (payload: { new?: Record<string, unknown> }) => {
          if (payload.new) {
            setSession(payload.new as unknown as GameSessionRecord);
            setSelected(null);
          }
        },
      )
      .subscribe();
    return () => {
      void supabase.removeChannel(channel);
    };
  }, [sessionId]);

  const isHost = Boolean(session && session.host_id === currentUserId);
  const isGuest = Boolean(session && session.guest_id === currentUserId);
  const isMyTurn = Boolean(session && session.status === 'active' && session.current_turn_user_id === currentUserId);
  const opponentId = session ? (isHost ? session.guest_id : session.host_id) : null;
  const gameMeta = useMemo(() => KRUZ_GAMES.find((g) => g.id === session?.game_type), [session?.game_type]);

  const commitMove = async (
    moveJson: Record<string, any>,
    nextBoard: Record<string, any>,
    winnerId: string | null,
    resultReason: string | null,
    isDraw: boolean,
    keepTurn = false,
  ) => {
    if (!session || busy) return;
    setBusy(true);
    const nextTurn = winnerId || isDraw ? null : keepTurn ? currentUserId : opponentId || null;
    const res = await submitGameMove({
      sessionId: session.id,
      moveJson,
      nextBoard,
      nextTurnUserId: nextTurn,
      winnerId,
      resultReason,
      isDraw,
    });
    setBusy(false);
    if (!res.ok) {
      onToast(res.error || 'Move rejected.');
      return;
    }
    if (res.session) setSession(res.session as GameSessionRecord);
    setSelected(null);
  };

  const renderTicTacToe = () => {
    const st = session!.board_state as TicTacToeState;
    const mySymbol = isHost ? 'X' : 'O';
    return (
      <div
        style={{
          display: 'grid',
          gridTemplateColumns: 'repeat(3, minmax(0, 1fr))',
          gridTemplateRows: 'repeat(3, minmax(0, 1fr))',
          gap: 10,
          width: '100%',
          maxWidth: 340,
          aspectRatio: '1 / 1',
          margin: '0 auto',
        }}
      >
        {st.cells.map((cell, idx) => {
          const isWin = st.winLine?.includes(idx);
          return (
            <button
              key={idx}
              type="button"
              disabled={!isMyTurn || Boolean(cell) || busy}
              onClick={() => {
                const res = applyTicTacToeMove(st, idx);
                if (!res) return;
                const wId = res.winner ? (res.winner === mySymbol ? currentUserId : opponentId || null) : null;
                void commitMove({ idx }, res.next, wId, res.winner ? 'three_in_row' : res.isDraw ? 'draw' : null, res.isDraw);
              }}
              style={{
                width: '100%',
                height: '100%',
                minWidth: 0,
                minHeight: 0,
                padding: 0,
                borderRadius: 18,
                background: isWin ? 'rgba(255,79,4,0.28)' : 'var(--bg-card)',
                border: `1.5px solid ${isWin ? '#FF4F04' : 'var(--border-hairline)'}`,
                fontSize: 'clamp(34px, 11vw, 52px)',
                fontWeight: 900,
                color: cell === 'X' ? '#FF4F04' : 'var(--ink-primary)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                cursor: isMyTurn && !cell ? 'pointer' : 'default',
              }}
            >
              {cell}
            </button>
          );
        })}
      </div>
    );
  };

  const renderConnect4 = () => {
    const st = session!.board_state as Connect4State;
    const myNum: 1 | 2 = isHost ? 1 : 2;
    return (
      <div style={{ width: '100%', maxWidth: 420, margin: '0 auto', background: 'var(--bg-card)', padding: 10, borderRadius: 20, border: '1.5px solid var(--border-hairline)' }}>
        <div
          style={{
            display: 'grid',
            gridTemplateColumns: `repeat(${C4_COLS}, minmax(0, 1fr))`,
            gridTemplateRows: `repeat(${C4_ROWS}, minmax(0, 1fr))`,
            aspectRatio: `${C4_COLS} / ${C4_ROWS}`,
            gap: 6,
            width: '100%',
          }}
        >
          {Array.from({ length: C4_ROWS * C4_COLS }).map((_, idx) => {
            const col = idx % C4_COLS;
            const v = st.grid[idx];
            const isWin = st.winCells?.includes(idx);
            return (
              <button
                key={idx}
                type="button"
                disabled={!isMyTurn || busy}
                onClick={() => {
                  const res = applyConnect4Move(st, col);
                  if (!res) return;
                  const wId = res.winner ? (res.winner === myNum ? currentUserId : opponentId || null) : null;
                  void commitMove({ col }, res.next, wId, res.winner ? 'four_in_row' : res.isDraw ? 'draw' : null, res.isDraw);
                }}
                style={{
                  width: '100%',
                  height: '100%',
                  minWidth: 0,
                  minHeight: 0,
                  padding: 0,
                  borderRadius: '50%',
                  background: v === 1 ? '#FF4F04' : v === 2 ? '#FACC15' : 'var(--bg-canvas)',
                  border: isWin ? '3px solid #FFFFFF' : '1px solid var(--border-hairline)',
                  cursor: isMyTurn ? 'pointer' : 'default',
                }}
              />
            );
          })}
        </div>
      </div>
    );
  };

  const renderCheckers = () => {
    const st = session!.board_state as CheckersState;
    const mySide: 'r' | 'b' = isHost ? 'r' : 'b';
    const flip = !isHost;
    const legal = isMyTurn ? getLegalCheckersMoves(st) : [];
    const targetSet = new Set(selected !== null ? legal.filter((m) => m.from === selected).map((m) => m.to) : []);
    return (
      <div
        style={{
          display: 'grid',
          gridTemplateColumns: 'repeat(8, minmax(0, 1fr))',
          gridTemplateRows: 'repeat(8, minmax(0, 1fr))',
          width: '100%',
          maxWidth: 420,
          aspectRatio: '1 / 1',
          margin: '0 auto',
          borderRadius: 12,
          overflow: 'hidden',
          border: '2px solid var(--border-hairline)',
        }}
      >
        {Array.from({ length: 64 }).map((_, visualIdx) => {
          const dr = Math.floor(visualIdx / 8);
          const dc = visualIdx % 8;
          const r = flip ? 7 - dr : dr;
          const c = flip ? 7 - dc : dc;
          const idx = r * 8 + c;
          const piece = st.board[idx];
          const dark = (r + c) % 2 === 1;
          const isSel = selected === idx;
          const isTarget = targetSet.has(idx);
          const isMine = mySide === 'r' ? piece === 'r' || piece === 'R' : piece === 'b' || piece === 'B';
          const isKing = piece === 'R' || piece === 'B';
          return (
            <button
              key={visualIdx}
              type="button"
              onClick={() => {
                if (!isMyTurn || busy) return;
                if (selected !== null && isTarget) {
                  const res = applyCheckersMove(st, selected, idx);
                  if (!res) return;
                  const keepTurn = res.next.turn === st.turn && !res.winner;
                  const wId = res.winner ? (res.winner === mySide ? currentUserId : opponentId || null) : null;
                  void commitMove({ from: selected, to: idx }, res.next, wId, res.winner ? 'capture_all' : null, false, keepTurn);
                } else if (isMine && legal.some((m) => m.from === idx)) {
                  setSelected(idx);
                }
              }}
              style={{
                width: '100%',
                height: '100%',
                minWidth: 0,
                minHeight: 0,
                padding: 0,
                margin: 0,
                overflow: 'hidden',
                background: isSel ? '#FF4F04' : dark ? '#7B573C' : '#EBDDC6',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                border: 'none',
                position: 'relative',
                cursor: isMyTurn ? 'pointer' : 'default',
              }}
            >
              {isTarget && <span style={{ width: '28%', height: '28%', borderRadius: '50%', background: 'rgba(255,79,4,0.88)' }} />}
              {piece && (
                <span
                  style={{
                    width: '74%',
                    height: '74%',
                    borderRadius: '50%',
                    background: piece === 'r' || piece === 'R' ? '#FF4F04' : '#18181D',
                    border: `2px solid ${isKing ? '#FACC15' : 'rgba(255,255,255,0.45)'}`,
                    display: 'inline-flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    fontSize: 12,
                    fontWeight: 900,
                    color: '#fff',
                  }}
                >
                  {isKing ? '★' : ''}
                </span>
              )}
            </button>
          );
        })}
      </div>
    );
  };

  const renderChess = () => {
    const st = session!.board_state as ChessState;
    const myColor: 'w' | 'b' = isHost ? 'w' : 'b';
    const flip = !isHost;
    const legalTargets = new Set(isMyTurn && selected !== null ? getLegalChessMoves(st, selected) : []);
    const inCheck = isKingInCheck(st, st.turn);
    const checkedKingPiece = st.turn === 'w' ? 'K' : 'k';
    const checkedKingIdx = inCheck ? st.board.findIndex((p) => p === checkedKingPiece) : -1;

    return (
      <div
        style={{
          display: 'grid',
          gridTemplateColumns: 'repeat(8, minmax(0, 1fr))',
          gridTemplateRows: 'repeat(8, minmax(0, 1fr))',
          width: '100%',
          maxWidth: 440,
          aspectRatio: '1 / 1',
          margin: '0 auto',
          borderRadius: 12,
          overflow: 'hidden',
          border: `2px solid ${inCheck ? '#EF4444' : 'var(--border-hairline)'}`,
          boxShadow: '0 8px 28px rgba(0,0,0,0.2)',
        }}
      >
        {Array.from({ length: 64 }).map((_, visualIdx) => {
          const dr = Math.floor(visualIdx / 8);
          const dc = visualIdx % 8;
          const r = flip ? 7 - dr : dr;
          const c = flip ? 7 - dc : dc;
          const idx = r * 8 + c;
          const piece = st.board[idx];
          const dark = (r + c) % 2 === 1;
          const isSel = selected === idx;
          const isTarget = legalTargets.has(idx);
          const isLast = Boolean(st.lastMove && (st.lastMove[0] === idx || st.lastMove[1] === idx));
          const isCheckedKing = idx === checkedKingIdx;
          const isPieceMine = piece !== '' && (myColor === 'w' ? piece === piece.toUpperCase() : piece !== piece.toUpperCase());
          const bg = isCheckedKing
            ? '#DC2626'
            : isSel
              ? '#FF4F04'
              : isLast
                ? dark
                  ? '#9C7248'
                  : '#CBB182'
                : dark
                  ? '#7B573C'
                  : '#EBDDC6';
          const coordColor = dark ? 'rgba(235,221,198,0.82)' : 'rgba(123,87,60,0.82)';

          return (
            <button
              key={visualIdx}
              type="button"
              onClick={() => {
                if (!isMyTurn || busy) return;
                if (selected !== null && isTarget) {
                  const res = applyChessMove(st, selected, idx);
                  if (!res) return;
                  const wId = res.winner ? (res.winner === myColor ? currentUserId : opponentId || null) : null;
                  void commitMove({ from: selected, to: idx }, res.next, wId, res.reason, res.isDraw);
                } else if (selected === idx) {
                  setSelected(null);
                } else if (isPieceMine) {
                  setSelected(idx);
                } else {
                  setSelected(null);
                }
              }}
              style={{
                width: '100%',
                height: '100%',
                minWidth: 0,
                minHeight: 0,
                padding: 0,
                margin: 0,
                overflow: 'hidden',
                boxSizing: 'border-box',
                background: bg,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                border: 'none',
                position: 'relative',
                fontSize: 'clamp(22px, 6.8vw, 36px)',
                lineHeight: 1,
                userSelect: 'none',
                color: piece && piece === piece.toUpperCase() ? '#FFFFFF' : '#121216',
                textShadow: piece && piece === piece.toUpperCase() ? '0 1px 2px rgba(0,0,0,0.7)' : 'none',
                cursor: isMyTurn ? 'pointer' : 'default',
              }}
            >
              {dc === 0 && (
                <span style={{ position: 'absolute', top: 2, left: 3, fontSize: 9, fontWeight: 800, color: coordColor, pointerEvents: 'none', lineHeight: 1 }}>
                  {8 - r}
                </span>
              )}
              {dr === 7 && (
                <span style={{ position: 'absolute', bottom: 2, right: 3, fontSize: 9, fontWeight: 800, color: coordColor, pointerEvents: 'none', lineHeight: 1 }}>
                  {FILES[c]}
                </span>
              )}
              {piece ? <span style={{ pointerEvents: 'none', lineHeight: 1 }}>{CHESS_GLYPHS[piece]}</span> : null}
              {isTarget && (
                <span
                  style={{
                    position: 'absolute',
                    width: piece ? '86%' : '28%',
                    height: piece ? '86%' : '28%',
                    borderRadius: '50%',
                    border: piece ? '3px solid rgba(255,79,4,0.92)' : 'none',
                    background: piece ? 'transparent' : 'rgba(0,0,0,0.38)',
                    pointerEvents: 'none',
                  }}
                />
              )}
            </button>
          );
        })}
      </div>
    );
  };

  const statusText = !session
    ? 'Loading...'
    : session.status === 'waiting'
      ? isHost
        ? 'Waiting for opponent to join...'
        : 'Ready to play?'
      : session.status === 'finished'
        ? session.winner_id === currentUserId
          ? `You won! (${session.result_reason || 'gg'})`
          : session.winner_id
            ? `You lost (${session.result_reason || 'gg'})`
            : `Draw (${session.result_reason || 'gg'})`
        : isMyTurn
          ? 'Your turn'
          : "Opponent's turn";

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 280, background: 'var(--bg-canvas)', color: 'var(--ink-primary)', display: 'flex', flexDirection: 'column', overflowY: 'auto' }}>
      {/* Standalone sticky top app bar */}
      <header style={{ position: 'sticky', top: 0, zIndex: 10, background: 'var(--bg-canvas)', borderBottom: '1px solid var(--border-hairline)', paddingTop: 'var(--safe-top)' }}>
        <div style={{ maxWidth: 640, margin: '0 auto', height: 56, padding: '0 14px', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <button type="button" onClick={onClose} aria-label="Back" style={{ width: 38, height: 38, borderRadius: '50%', background: 'transparent', color: 'var(--ink-primary)', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}>
              <ArrowLeft size={20} weight="bold" />
            </button>
            <div>
              <div style={{ fontSize: 18, fontWeight: 900, letterSpacing: '-0.02em', lineHeight: 1.1 }}>{gameMeta?.label || 'Campus Game'}</div>
              <div style={{ fontSize: 12, color: isMyTurn ? '#FF4F04' : 'var(--ink-muted)', fontWeight: 700 }}>{statusText}</div>
            </div>
          </div>
          {session?.game_type === 'chess' && (
            <span style={{ padding: '4px 12px', borderRadius: 999, background: 'var(--bg-subtle)', color: 'var(--ink-primary)', fontSize: 12, fontWeight: 800 }}>
              {isHost ? 'White' : 'Black'}
            </span>
          )}
        </div>
      </header>

      <main style={{ flex: 1, width: '100%', maxWidth: 520, margin: '0 auto', padding: '18px 14px calc(32px + var(--safe-bottom))', display: 'flex', flexDirection: 'column', justifyContent: 'space-between', gap: 18 }}>
        {loading || !session ? (
          <div style={{ flex: 1, display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>
            Loading board...
          </div>
        ) : session.status === 'waiting' && !isHost && !isGuest ? (
          <div style={{ flex: 1, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 14, textAlign: 'center', padding: 24 }}>
            <Trophy size={42} weight="fill" color="#FF4F04" />
            <div style={{ fontSize: 18, fontWeight: 900 }}>Join this {gameMeta?.label} match?</div>
            <button
              type="button"
              onClick={async () => {
                const res = await acceptGameSession(session.id);
                if (res.ok && res.session) setSession(res.session as GameSessionRecord);
                else onToast(res.error || 'Could not join game.');
              }}
              style={{ height: 48, padding: '0 32px', borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 15, fontWeight: 800, border: 'none', cursor: 'pointer' }}
            >
              Accept &amp; Play
            </button>
          </div>
        ) : (
          <>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '10px 14px', borderRadius: 14, background: 'var(--bg-card)', border: '1px solid var(--border-hairline)' }}>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8, fontSize: 13.5, fontWeight: 700 }}>
                <span style={{ width: 9, height: 9, borderRadius: '50%', background: isMyTurn ? '#FF4F04' : 'var(--ink-muted)' }} />
                {statusText}
              </span>
              <span style={{ fontSize: 12, color: 'var(--ink-muted)', fontWeight: 600 }}>Moves: {session.move_count ?? 0}</span>
            </div>

            <div style={{ flex: 1, display: 'flex', alignItems: 'center', justifyContent: 'center', width: '100%' }}>
              {session.game_type === 'tictactoe' && renderTicTacToe()}
              {session.game_type === 'connect4' && renderConnect4()}
              {session.game_type === 'checkers' && renderCheckers()}
              {session.game_type === 'chess' && renderChess()}
            </div>

            {session.status === 'active' ? (
              <div style={{ display: 'flex', gap: 10 }}>
                <button
                  type="button"
                  onClick={async () => {
                    const res = await offerOrRespondDraw(
                      session.id,
                      session.draw_offered_by && session.draw_offered_by !== currentUserId ? 'accept' : 'offer',
                    );
                    if (res.ok && res.session) setSession(res.session as GameSessionRecord);
                    onToast(session.draw_offered_by && session.draw_offered_by !== currentUserId ? 'Draw accepted.' : 'Draw offered.');
                  }}
                  style={{ flex: 1, height: 44, borderRadius: 999, background: 'var(--bg-card)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 13, fontWeight: 700, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 6, cursor: 'pointer' }}
                >
                  <Handshake size={16} weight="bold" /> {session.draw_offered_by && session.draw_offered_by !== currentUserId ? 'Accept Draw' : 'Offer Draw'}
                </button>
                <button
                  type="button"
                  onClick={async () => {
                    const res = await resignGameSession(session.id);
                    if (res.ok && res.session) setSession(res.session as GameSessionRecord);
                  }}
                  style={{ flex: 1, height: 44, borderRadius: 999, background: 'rgba(239,68,68,0.14)', border: '1px solid rgba(239,68,68,0.45)', color: '#EF4444', fontSize: 13, fontWeight: 700, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 6, cursor: 'pointer' }}
                >
                  <Flag size={16} weight="bold" /> Resign
                </button>
              </div>
            ) : (
              <div style={{ height: 44 }} />
            )}
          </>
        )}
      </main>
    </div>
  );
}
