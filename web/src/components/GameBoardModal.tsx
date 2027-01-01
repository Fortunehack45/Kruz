import { useEffect, useMemo, useState } from 'react';
import { Flag, Handshake, Trophy, X } from '@phosphor-icons/react';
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

  const commitMove = async (moveJson: Record<string, any>, nextBoard: Record<string, any>, winnerId: string | null, resultReason: string | null, isDraw: boolean, keepTurn = false) => {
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
    const st = (session!.board_state as TicTacToeState);
    const mySymbol = isHost ? 'X' : 'O';
    return (
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 10, width: '100%', maxWidth: 320, aspectRatio: '1', margin: '0 auto' }}>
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
                borderRadius: 18,
                background: isWin ? 'rgba(255,79,4,0.28)' : '#1C1C23',
                border: `1.5px solid ${isWin ? '#FF4F04' : 'rgba(255,255,255,0.1)'}`,
                fontSize: 44,
                fontWeight: 900,
                color: cell === 'X' ? '#FF4F04' : '#F5F5F7',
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
    const st = (session!.board_state as Connect4State);
    const myNum: 1 | 2 = isHost ? 1 : 2;
    return (
      <div style={{ width: '100%', maxWidth: 364, margin: '0 auto', background: '#17171E', padding: 10, borderRadius: 20, border: '1px solid rgba(255,255,255,0.1)' }}>
        <div style={{ display: 'grid', gridTemplateColumns: `repeat(${C4_COLS}, 1fr)`, gap: 6 }}>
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
                  aspectRatio: '1',
                  borderRadius: '50%',
                  background: v === 1 ? '#FF4F04' : v === 2 ? '#FACC15' : '#0C0C0E',
                  border: isWin ? '3px solid #FFFFFF' : '1px solid rgba(255,255,255,0.08)',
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
    const st = (session!.board_state as CheckersState);
    const mySide: 'r' | 'b' = isHost ? 'r' : 'b';
    const legal = isMyTurn ? getLegalCheckersMoves(st) : [];
    const targetSet = new Set(selected !== null ? legal.filter((m) => m.from === selected).map((m) => m.to) : []);
    return (
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(8, 1fr)', width: '100%', maxWidth: 360, aspectRatio: '1', margin: '0 auto', borderRadius: 16, overflow: 'hidden', border: '2px solid rgba(255,255,255,0.12)' }}>
        {st.board.map((piece, idx) => {
          const r = Math.floor(idx / 8);
          const c = idx % 8;
          const dark = (r + c) % 2 === 1;
          const isSel = selected === idx;
          const isTarget = targetSet.has(idx);
          const isMine = mySide === 'r' ? piece === 'r' || piece === 'R' : piece === 'b' || piece === 'B';
          const isKing = piece === 'R' || piece === 'B';
          return (
            <button
              key={idx}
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
                background: isSel ? '#FF4F04' : dark ? '#24242D' : '#363643',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                border: 'none',
                position: 'relative',
                cursor: isMyTurn ? 'pointer' : 'default',
              }}
            >
              {isTarget && <span style={{ width: 12, height: 12, borderRadius: '50%', background: 'rgba(255,79,4,0.85)' }} />}
              {piece && (
                <span
                  style={{
                    width: '74%',
                    height: '74%',
                    borderRadius: '50%',
                    background: piece === 'r' || piece === 'R' ? '#FF4F04' : '#F5F5F7',
                    border: `2px solid ${isKing ? '#FACC15' : 'rgba(0,0,0,0.35)'}`,
                    display: 'inline-flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    fontSize: 12,
                    fontWeight: 900,
                    color: piece === 'r' || piece === 'R' ? '#fff' : '#0C0C0E',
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
    const st = (session!.board_state as ChessState);
    const myColor: 'w' | 'b' = isHost ? 'w' : 'b';
    const legalTargets = new Set(isMyTurn && selected !== null ? getLegalChessMoves(st, selected) : []);
    const inCheck = isKingInCheck(st, st.turn);
    return (
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(8, 1fr)', width: '100%', maxWidth: 368, aspectRatio: '1', margin: '0 auto', borderRadius: 14, overflow: 'hidden', border: `2px solid ${inCheck ? '#EF4444' : 'rgba(255,255,255,0.14)'}` }}>
        {st.board.map((piece, idx) => {
          const r = Math.floor(idx / 8);
          const c = idx % 8;
          const dark = (r + c) % 2 === 1;
          const isSel = selected === idx;
          const isTarget = legalTargets.has(idx);
          const isLast = st.lastMove && (st.lastMove[0] === idx || st.lastMove[1] === idx);
          const isPieceMine = piece !== '' && (myColor === 'w' ? piece === piece.toUpperCase() : piece !== piece.toUpperCase());
          return (
            <button
              key={idx}
              type="button"
              onClick={() => {
                if (!isMyTurn || busy) return;
                if (selected !== null && isTarget) {
                  const res = applyChessMove(st, selected, idx);
                  if (!res) return;
                  const wId = res.winner ? (res.winner === myColor ? currentUserId : opponentId || null) : null;
                  void commitMove({ from: selected, to: idx }, res.next, wId, res.reason, res.isDraw);
                } else if (isPieceMine) {
                  setSelected(idx);
                } else {
                  setSelected(null);
                }
              }}
              style={{
                background: isSel ? '#FF4F04' : isLast ? (dark ? '#5A3A28' : '#7C5338') : dark ? '#2A2A35' : '#474758',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                border: 'none',
                position: 'relative',
                fontSize: 28,
                lineHeight: 1,
                color: piece && piece === piece.toUpperCase() ? '#FFFFFF' : '#0C0C0E',
                textShadow: piece && piece === piece.toUpperCase() ? '0 1px 3px rgba(0,0,0,0.65)' : '0 1px 2px rgba(255,255,255,0.28)',
                cursor: isMyTurn ? 'pointer' : 'default',
              }}
            >
              {piece ? CHESS_GLYPHS[piece] : null}
              {isTarget && (
                <span
                  style={{
                    position: 'absolute',
                    width: piece ? '86%' : 12,
                    height: piece ? '86%' : 12,
                    borderRadius: '50%',
                    border: piece ? '3px solid rgba(255,79,4,0.9)' : 'none',
                    background: piece ? 'transparent' : 'rgba(255,79,4,0.85)',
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

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 280, background: 'rgba(12,12,14,0.92)', backdropFilter: 'blur(12px)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }}>
      <div style={{ width: '100%', maxWidth: 420, background: '#141418', borderRadius: 28, border: '1px solid rgba(255,255,255,0.1)', padding: 18, color: '#F5F5F7' }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 14 }}>
          <div>
            <div style={{ fontSize: 18, fontWeight: 900, letterSpacing: '-0.02em' }}>{gameMeta?.label || 'Kruz Game'}</div>
            <div style={{ fontSize: 12, color: isMyTurn ? '#FF7A45' : 'rgba(255,255,255,0.58)', fontWeight: 700 }}>
              {!session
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
                      : "Opponent's turn"}
            </div>
          </div>
          <button type="button" onClick={onClose} aria-label="Close game" style={{ width: 34, height: 34, borderRadius: '50%', background: 'rgba(255,255,255,0.08)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}>
            <X size={18} weight="bold" />
          </button>
        </div>

        {loading || !session ? (
          <div style={{ padding: '60px 0', textAlign: 'center', color: 'rgba(255,255,255,0.6)' }}>Loading board...</div>
        ) : session.status === 'waiting' && !isHost && !isGuest ? (
          <div style={{ textAlign: 'center', padding: '40px 16px' }}>
            <Trophy size={38} weight="fill" color="#FF4F04" style={{ marginBottom: 10 }} />
            <div style={{ fontSize: 16, fontWeight: 800, marginBottom: 16 }}>Join this {gameMeta?.label} match?</div>
            <button
              type="button"
              onClick={async () => {
                const res = await acceptGameSession(session.id);
                if (res.ok && res.session) setSession(res.session as GameSessionRecord);
                else onToast(res.error || 'Could not join game.');
              }}
              style={{ height: 46, padding: '0 28px', borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 14.5, fontWeight: 800, border: 'none', cursor: 'pointer' }}
            >
              Accept &amp; Play
            </button>
          </div>
        ) : (
          <>
            {session.game_type === 'tictactoe' && renderTicTacToe()}
            {session.game_type === 'connect4' && renderConnect4()}
            {session.game_type === 'checkers' && renderCheckers()}
            {session.game_type === 'chess' && renderChess()}
          </>
        )}

        {session && session.status === 'active' && (
          <div style={{ display: 'flex', gap: 10, marginTop: 16 }}>
            <button
              type="button"
              onClick={async () => {
                const res = await offerOrRespondDraw(session.id, session.draw_offered_by && session.draw_offered_by !== currentUserId ? 'accept' : 'offer');
                if (res.ok && res.session) setSession(res.session as GameSessionRecord);
                onToast(session.draw_offered_by && session.draw_offered_by !== currentUserId ? 'Draw accepted.' : 'Draw offered.');
              }}
              style={{ flex: 1, height: 40, borderRadius: 999, background: 'rgba(255,255,255,0.08)', color: '#fff', fontSize: 12.5, fontWeight: 700, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 6, border: 'none', cursor: 'pointer' }}
            >
              <Handshake size={16} weight="bold" /> {session.draw_offered_by && session.draw_offered_by !== currentUserId ? 'Accept Draw' : 'Offer Draw'}
            </button>
            <button
              type="button"
              onClick={async () => {
                const res = await resignGameSession(session.id);
                if (res.ok && res.session) setSession(res.session as GameSessionRecord);
              }}
              style={{ flex: 1, height: 40, borderRadius: 999, background: 'rgba(239,68,68,0.14)', color: '#F87171', fontSize: 12.5, fontWeight: 700, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 6, border: 'none', cursor: 'pointer' }}
            >
              <Flag size={16} weight="bold" /> Resign
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
