import { useEffect, useMemo, useRef, useState } from 'react';
import { ArrowCounterClockwise, ArrowLeft, ArrowsLeftRight, Cube, Crown, Flag, Handshake } from '@phosphor-icons/react';
import { supabase } from '../services/supabase';
import {
  acceptGameSession,
  offerOrRespondDraw,
  resignGameSession,
  restartGameSession,
  submitGameMove,
} from '../services/kruzApi';
import {
  applyCheckersMove,
  createCheckersState,
  getLegalCheckersMoves,
  pickBestCheckersAiMove,
  type CheckersState,
} from '../games/checkersEngine';
import {
  applyChessMove,
  createChessState,
  getCapturedChessPieces,
  getLegalChessMoves,
  isChessPromotionMove,
  isKingInCheck,
  pickBestChessAiMove,
  type ChessPiece,
  type ChessState,
} from '../games/chessEngine';
import {
  applyConnect4Move,
  C4_COLS,
  C4_ROWS,
  createConnect4State,
  pickBestConnect4AiCol,
  type Connect4State,
} from '../games/connect4Engine';
import {
  applyTicTacToeMove,
  createTicTacToeState,
  pickBestTicTacToeAiCell,
  type TicTacToeState,
} from '../games/ticTacToeEngine';
import { KRUZ_GAMES, type GameSessionRecord, type KruzGameType } from '../games/types';
import { ChessPiece3D } from './ChessPiece3D';

interface GameBoardModalProps {
  sessionId: string;
  currentUserId: string;
  onClose: () => void;
  onToast: (msg: string) => void;
}

const FILES = 'abcdefgh';

function initialBoardFor(gameType: string): Record<string, any> {
  switch (gameType) {
    case 'chess': return createChessState();
    case 'checkers': return createCheckersState();
    case 'connect4': return createConnect4State();
    default: return createTicTacToeState();
  }
}

function makeAiSession(gameType: KruzGameType, userId: string): GameSessionRecord {
  const now = new Date().toISOString();
  return {
    id: `ai:${gameType}`,
    game_type: gameType,
    host_id: userId,
    guest_id: 'kruz-ai',
    campus: 'AI',
    status: 'active',
    board_state: initialBoardFor(gameType),
    current_turn_user_id: userId,
    winner_id: null,
    result_reason: null,
    move_count: 0,
    time_control_sec: 0,
    host_time_ms: 0,
    guest_time_ms: 0,
    turn_started_at: now,
    draw_offered_by: null,
  };
}

/** Subtle 60-particle Canvas confetti burst for wins. */
function ConfettiBurst({ active }: { active: boolean }) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  useEffect(() => {
    if (!active) return;
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const w = window.innerWidth;
    const h = window.innerHeight;
    canvas.width = w * dpr;
    canvas.height = h * dpr;
    ctx.scale(dpr, dpr);

    const palette = ['#FF4F04', '#EAB308', '#F0E4CE', '#38BDF8', '#FFFFFF', '#FB7185'];
    const particles = Array.from({ length: 64 }).map(() => ({
      x: w * (0.25 + Math.random() * 0.5),
      y: h * 0.34,
      vx: (Math.random() - 0.5) * 11,
      vy: -5 - Math.random() * 9,
      size: 5 + Math.random() * 6,
      rot: Math.random() * Math.PI * 2,
      vrot: (Math.random() - 0.5) * 0.25,
      color: palette[Math.floor(Math.random() * palette.length)],
      life: 1,
    }));

    let raf = 0;
    const tick = () => {
      ctx.clearRect(0, 0, w, h);
      let alive = false;
      for (const pt of particles) {
        pt.x += pt.vx;
        pt.y += pt.vy;
        pt.vy += 0.26;
        pt.vx *= 0.99;
        pt.rot += pt.vrot;
        pt.life -= 0.0085;
        if (pt.life <= 0) continue;
        alive = true;
        ctx.save();
        ctx.globalAlpha = Math.max(0, pt.life);
        ctx.translate(pt.x, pt.y);
        ctx.rotate(pt.rot);
        ctx.fillStyle = pt.color;
        ctx.fillRect(-pt.size / 2, -pt.size * 0.32, pt.size, pt.size * 0.64);
        ctx.restore();
      }
      if (alive) raf = requestAnimationFrame(tick);
    };
    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, [active]);

  if (!active) return null;
  return (
    <canvas
      ref={canvasRef}
      style={{
        position: 'fixed',
        inset: 0,
        width: '100vw',
        height: '100vh',
        pointerEvents: 'none',
        zIndex: 310,
      }}
    />
  );
}

/**
 * Full-screen standalone 3D Game Board page — Kruz × Lichess editorial design.
 * Supports instant optimistic multiplayer (Supabase Realtime) AND zero-lag Solo vs Kruz AI.
 */
export function GameBoardModal({ sessionId, currentUserId, onClose, onToast }: GameBoardModalProps) {
  const isAiMode = sessionId.startsWith('ai:');
  const aiGameType = (isAiMode ? sessionId.slice(3) : 'chess') as KruzGameType;

  const [session, setSession] = useState<GameSessionRecord | null>(() =>
    isAiMode ? makeAiSession(aiGameType, currentUserId) : null,
  );
  const [loading, setLoading] = useState(!isAiMode);
  const [selected, setSelected] = useState<number | null>(null);
  const [is3d, setIs3d] = useState(true);
  const [manualFlip, setManualFlip] = useState(false);
  const [promoPending, setPromoPending] = useState<{ from: number; to: number } | null>(null);
  const [hideEndOverlay, setHideEndOverlay] = useState(false);
  const [busy, setBusy] = useState(false);
  const pendingLocalSeqRef = useRef(0);

  const loadSession = async () => {
    const { data } = await supabase.from('game_sessions').select('*').eq('id', sessionId).single();
    if (data) setSession(data as GameSessionRecord);
    setLoading(false);
  };

  useEffect(() => {
    if (isAiMode) {
      setSession(makeAiSession(aiGameType, currentUserId));
      setLoading(false);
      setHideEndOverlay(false);
      return;
    }
    void loadSession();
    const channel = supabase
      .channel(`kruz-game-${sessionId}`)
      .on(
        'postgres_changes',
        { event: 'UPDATE', schema: 'public', table: 'game_sessions', filter: `id=eq.${sessionId}` },
        (payload: { new?: Record<string, unknown> }) => {
          if (payload.new) {
            const incoming = payload.new as unknown as GameSessionRecord;
            if (incoming.status === 'active' && incoming.move_count === 0) {
              setHideEndOverlay(false);
            }
            if ((incoming.move_count ?? 0) >= pendingLocalSeqRef.current || incoming.status === 'finished' || incoming.move_count === 0) {
              setSession(incoming);
              setSelected(null);
              pendingLocalSeqRef.current = incoming.move_count ?? 0;
            }
          }
        },
      )
      .subscribe();
    return () => {
      void supabase.removeChannel(channel);
    };
  }, [sessionId, isAiMode, aiGameType, currentUserId]);

  const isHost = Boolean(session && session.host_id === currentUserId);
  const isMyTurn = Boolean(session && session.status === 'active' && session.current_turn_user_id === currentUserId);
  const opponentId = session ? (isHost ? session.guest_id : session.host_id) : null;
  const gameMeta = useMemo(() => KRUZ_GAMES.find((g) => g.id === session?.game_type), [session?.game_type]);

  // Fast natural AI turn handler
  useEffect(() => {
    if (!isAiMode || !session || session.status !== 'active' || session.current_turn_user_id !== 'kruz-ai') return;
    const timer = window.setTimeout(() => {
      setSession((prev) => {
        if (!prev || prev.status !== 'active' || prev.current_turn_user_id !== 'kruz-ai') return prev;
        if (prev.game_type === 'chess') {
          const st = prev.board_state as ChessState;
          const mv = pickBestChessAiMove(st);
          if (!mv) return prev;
          const res = applyChessMove(st, mv.from, mv.to, mv.promotion);
          if (!res) return prev;
          return {
            ...prev,
            board_state: res.next,
            current_turn_user_id: res.winner || res.isDraw ? null : currentUserId,
            status: res.winner || res.isDraw ? 'finished' : 'active',
            winner_id: res.winner ? 'kruz-ai' : null,
            result_reason: res.reason,
            move_count: (prev.move_count || 0) + 1,
          };
        }
        if (prev.game_type === 'checkers') {
          const st = prev.board_state as CheckersState;
          const mv = pickBestCheckersAiMove(st);
          if (!mv) return prev;
          const res = applyCheckersMove(st, mv.from, mv.to);
          if (!res) return prev;
          const keepAiTurn = res.next.turn === st.turn && !res.winner;
          return {
            ...prev,
            board_state: res.next,
            current_turn_user_id: res.winner ? null : keepAiTurn ? 'kruz-ai' : currentUserId,
            status: res.winner ? 'finished' : 'active',
            winner_id: res.winner ? 'kruz-ai' : null,
            result_reason: res.winner ? 'capture_all' : null,
            move_count: (prev.move_count || 0) + 1,
          };
        }
        if (prev.game_type === 'connect4') {
          const st = prev.board_state as Connect4State;
          const col = pickBestConnect4AiCol(st);
          if (col === null) return prev;
          const res = applyConnect4Move(st, col);
          if (!res) return prev;
          return {
            ...prev,
            board_state: res.next,
            current_turn_user_id: res.winner || res.isDraw ? null : currentUserId,
            status: res.winner || res.isDraw ? 'finished' : 'active',
            winner_id: res.winner ? 'kruz-ai' : null,
            result_reason: res.winner ? 'four_in_row' : res.isDraw ? 'draw' : null,
            move_count: (prev.move_count || 0) + 1,
          };
        }
        const st = prev.board_state as TicTacToeState;
        const cell = pickBestTicTacToeAiCell(st);
        if (cell === null) return prev;
        const res = applyTicTacToeMove(st, cell);
        if (!res) return prev;
        return {
          ...prev,
          board_state: res.next,
          current_turn_user_id: res.winner || res.isDraw ? null : currentUserId,
          status: res.winner || res.isDraw ? 'finished' : 'active',
          winner_id: res.winner ? 'kruz-ai' : null,
          result_reason: res.winner ? 'three_in_row' : res.isDraw ? 'draw' : null,
          move_count: (prev.move_count || 0) + 1,
        };
      });
    }, 260);
    return () => window.clearTimeout(timer);
  }, [isAiMode, session?.current_turn_user_id, session?.move_count, session?.status, currentUserId]);

  const commitMove = async (
    moveJson: Record<string, any>,
    nextBoard: Record<string, any>,
    winnerId: string | null,
    resultReason: string | null,
    isDraw: boolean,
    keepTurn = false,
  ) => {
    if (!session || !isMyTurn) return;
    const prevSnapshot = session;
    const nextTurn = winnerId || isDraw ? null : keepTurn ? currentUserId : opponentId || null;
    const nextCount = (session.move_count || 0) + 1;
    pendingLocalSeqRef.current = nextCount;
    setSelected(null);
    setPromoPending(null);

    setSession({
      ...session,
      board_state: nextBoard,
      current_turn_user_id: nextTurn,
      status: winnerId || isDraw ? 'finished' : 'active',
      winner_id: winnerId,
      result_reason: resultReason,
      move_count: nextCount,
      draw_offered_by: null,
    });
    if (winnerId || isDraw) setHideEndOverlay(false);

    if (isAiMode) return;
    setBusy(true);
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
      setSession(prevSnapshot);
      pendingLocalSeqRef.current = prevSnapshot.move_count || 0;
      onToast(res.error || 'Move rejected.');
      return;
    }
    if (res.session) {
      setSession(res.session as GameSessionRecord);
    }
  };

  const handleRestart = async () => {
    if (!session) return;
    setSelected(null);
    setPromoPending(null);
    setHideEndOverlay(false);
    const freshBoard = initialBoardFor(session.game_type);
    if (isAiMode) {
      setSession(makeAiSession(session.game_type as KruzGameType, currentUserId));
      onToast('New game started');
      return;
    }
    if (!session.guest_id) {
      onToast('Waiting for opponent to join first.');
      return;
    }
    const res = await restartGameSession(session.id, freshBoard);
    if (!res.ok) {
      onToast(res.error || 'Could not restart game.');
      return;
    }
    if (res.session) {
      setSession(res.session as GameSessionRecord);
      pendingLocalSeqRef.current = 0;
    }
    onToast('Match restarted!');
  };

  const executeChessMove = (from: number, to: number, promotion: 'Q' | 'R' | 'B' | 'N' = 'Q') => {
    if (!session) return;
    const st = session.board_state as ChessState;
    const myColor: 'w' | 'b' = isHost ? 'w' : 'b';
    const res = applyChessMove(st, from, to, promotion);
    if (!res) return;
    const wId = res.winner ? (res.winner === myColor ? currentUserId : opponentId || null) : null;
    void commitMove({ from, to, promotion }, res.next, wId, res.reason, res.isDraw);
  };

  const chessState = session?.game_type === 'chess' ? (session.board_state as ChessState) : null;
  const chessInCheck = chessState ? isKingInCheck(chessState, chessState.turn) : false;
  const capturedInfo = useMemo(
    () => (chessState ? getCapturedChessPieces(chessState.board) : null),
    [chessState?.board],
  );

  const renderPlayerStrip = ({
    name,
    isActive,
    swatchColor,
    swatchBorder,
    captured,
    materialAdv,
    inCheckBadge,
  }: {
    name: string;
    isActive: boolean;
    swatchColor: string;
    swatchBorder?: string;
    captured?: ChessPiece[];
    materialAdv?: number;
    inCheckBadge?: boolean;
  }) => (
    <div
      style={{
        width: '100%',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'space-between',
        gap: 10,
        padding: '2px 2px',
        minHeight: 28,
      }}
    >
      <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
        <span
          style={{
            width: 12,
            height: 12,
            borderRadius: 3,
            background: swatchColor,
            border: swatchBorder || '1px solid var(--border-hairline)',
            flexShrink: 0,
          }}
        />
        <span style={{ fontSize: 13.5, fontWeight: isActive ? 800 : 650, color: isActive ? 'var(--ink-primary)' : 'var(--ink-secondary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
          {name}
        </span>
        {isActive && (
          <span style={{ width: 6, height: 6, borderRadius: '50%', background: '#FF4F04', flexShrink: 0 }} />
        )}
        {inCheckBadge && (
          <span style={{ fontSize: 10.5, fontWeight: 800, padding: '2px 7px', borderRadius: 4, background: '#DC2626', color: '#FFFFFF', letterSpacing: '0.04em' }}>
            CHECK
          </span>
        )}
      </div>
      <div style={{ display: 'flex', alignItems: 'center', gap: 2, flexShrink: 0 }}>
        {captured && captured.slice(0, 10).map((cp, i) => (
          <ChessPiece3D key={`${cp}-${i}`} piece={cp} size={17} />
        ))}
        {typeof materialAdv === 'number' && materialAdv > 0 && (
          <span style={{ fontSize: 12, fontWeight: 750, color: 'var(--ink-secondary)', marginLeft: 3, fontVariantNumeric: 'tabular-nums' }}>
            +{materialAdv}
          </span>
        )}
      </div>
    </div>
  );

  const oppName = isAiMode ? 'Kruz AI' : isHost ? 'Opponent' : 'Challenger';
  const myName = 'You';

  const renderTicTacToe = () => {
    const st = session!.board_state as TicTacToeState;
    const mySymbol = isHost ? 'X' : 'O';
    return (
      <div style={{ width: '100%', maxWidth: 360, margin: '0 auto', display: 'flex', flexDirection: 'column', gap: 14 }}>
        {renderPlayerStrip({
          name: oppName,
          isActive: session?.status === 'active' && !isMyTurn,
          swatchColor: isHost ? '#EAB308' : '#FF4F04',
        })}
        <div style={{ perspective: 820 }}>
          <div
            style={{
              display: 'grid',
              gridTemplateColumns: 'repeat(3, minmax(0, 1fr))',
              gridTemplateRows: 'repeat(3, minmax(0, 1fr))',
              width: '100%',
              aspectRatio: '1 / 1',
              transform: is3d ? 'rotateX(12deg)' : 'none',
              transition: 'transform 220ms cubic-bezier(0.22, 1, 0.36, 1)',
            }}
          >
            {st.cells.map((cell, idx) => {
              const r = Math.floor(idx / 3);
              const c = idx % 3;
              const isWin = st.winLine?.includes(idx);
              return (
                <button
                  key={idx}
                  type="button"
                  disabled={!isMyTurn || Boolean(cell)}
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
                    border: 'none',
                    borderRight: c < 2 ? '2px solid var(--border-hairline)' : 'none',
                    borderBottom: r < 2 ? '2px solid var(--border-hairline)' : 'none',
                    background: isWin ? 'rgba(255,79,4,0.12)' : 'transparent',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    cursor: isMyTurn && !cell ? 'pointer' : 'default',
                    transition: 'background 140ms ease',
                  }}
                >
                  {cell === 'X' && (
                    <svg viewBox="0 0 64 64" width="52%" height="52%">
                      <path d="M16 16 L48 48 M48 16 L16 48" stroke="#FF4F04" strokeWidth="7.5" strokeLinecap="round" />
                    </svg>
                  )}
                  {cell === 'O' && (
                    <svg viewBox="0 0 64 64" width="52%" height="52%">
                      <circle cx="32" cy="32" r="17.5" fill="none" stroke="#EAB308" strokeWidth="7.5" />
                    </svg>
                  )}
                </button>
              );
            })}
          </div>
        </div>
        {renderPlayerStrip({
          name: myName,
          isActive: isMyTurn,
          swatchColor: isHost ? '#FF4F04' : '#EAB308',
        })}
      </div>
    );
  };

  const renderConnect4 = () => {
    const st = session!.board_state as Connect4State;
    const myNum: 1 | 2 = isHost ? 1 : 2;
    return (
      <div style={{ width: '100%', maxWidth: 420, margin: '0 auto', display: 'flex', flexDirection: 'column', gap: 10 }}>
        {renderPlayerStrip({
          name: oppName,
          isActive: session?.status === 'active' && !isMyTurn,
          swatchColor: isHost ? '#F59E0B' : '#FF4F04',
        })}

        <div
          style={{
            display: 'grid',
            gridTemplateColumns: `repeat(${C4_COLS}, minmax(0, 1fr))`,
            gap: 8,
            padding: '0 12px',
            height: 10,
            alignItems: 'center',
          }}
        >
          {Array.from({ length: C4_COLS }).map((_, c) => {
            const colOpen = isMyTurn && st.grid[c] === 0;
            return (
              <div key={c} style={{ display: 'flex', justifyContent: 'center' }}>
                {colOpen && <span style={{ width: 6, height: 6, borderRadius: '50%', background: myNum === 1 ? '#FF4F04' : '#F59E0B', opacity: 0.72 }} />}
              </div>
            );
          })}
        </div>

        <div style={{ perspective: 900 }}>
          <div
            style={{
              width: '100%',
              background: 'linear-gradient(180deg, #1A365D 0%, #102442 100%)',
              padding: 11,
              borderRadius: 16,
              border: '1px solid rgba(147,197,253,0.18)',
              boxShadow: is3d ? '0 10px 0 #0B192E, 0 22px 38px rgba(0,0,0,0.42)' : '0 10px 24px rgba(0,0,0,0.28)',
              transform: is3d ? 'rotateX(10deg)' : 'none',
              transition: 'transform 220ms cubic-bezier(0.22, 1, 0.36, 1)',
            }}
          >
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: `repeat(${C4_COLS}, minmax(0, 1fr))`,
                gridTemplateRows: `repeat(${C4_ROWS}, minmax(0, 1fr))`,
                aspectRatio: `${C4_COLS} / ${C4_ROWS}`,
                gap: 8,
                width: '100%',
              }}
            >
              {Array.from({ length: C4_ROWS * C4_COLS }).map((_, idx) => {
                const r = Math.floor(idx / C4_COLS);
                const col = idx % C4_COLS;
                const v = st.grid[idx];
                const isWin = st.winCells?.includes(idx);
                const isLast = st.lastDrop && st.lastDrop[0] === r && st.lastDrop[1] === col;
                const discBg =
                  v === 1
                    ? 'radial-gradient(circle at 32% 28%, #FF8A50 0%, #FF4F04 56%, #B83400 100%)'
                    : v === 2
                      ? 'radial-gradient(circle at 32% 28%, #FDE68A 0%, #F59E0B 56%, #B45309 100%)'
                      : 'radial-gradient(circle at 50% 60%, #071020 0%, #0E1D34 100%)';
                return (
                  <button
                    key={idx}
                    type="button"
                    disabled={!isMyTurn}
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
                      background: discBg,
                      border: isWin
                        ? '3px solid #FFFFFF'
                        : isLast
                          ? '2px solid rgba(255,255,255,0.72)'
                          : '1px solid rgba(0,0,0,0.28)',
                      boxShadow: v === 0 ? 'inset 0 2px 4px rgba(0,0,0,0.5)' : '0 2px 4px rgba(0,0,0,0.3)',
                      cursor: isMyTurn ? 'pointer' : 'default',
                    }}
                  />
                );
              })}
            </div>
          </div>
        </div>

        {renderPlayerStrip({
          name: myName,
          isActive: isMyTurn,
          swatchColor: isHost ? '#FF4F04' : '#F59E0B',
        })}
      </div>
    );
  };

  const renderCheckers = () => {
    const st = session!.board_state as CheckersState;
    const mySide: 'r' | 'b' = isHost ? 'r' : 'b';
    const flip = isHost ? manualFlip : !manualFlip;
    const legal = isMyTurn ? getLegalCheckersMoves(st) : [];
    const targetSet = new Set(selected !== null ? legal.filter((m) => m.from === selected).map((m) => m.to) : []);

    return (
      <div style={{ width: '100%', maxWidth: 440, margin: '0 auto', display: 'flex', flexDirection: 'column', gap: 10 }}>
        {renderPlayerStrip({
          name: oppName,
          isActive: session?.status === 'active' && !isMyTurn,
          swatchColor: isHost ? '#1D2028' : '#C83E2B',
          swatchBorder: isHost ? '1px solid #C8B89A' : '1px solid #FFF7ED',
        })}
        <div style={{ perspective: 960 }}>
          <div
            style={{
              transform: is3d ? 'rotateX(16deg)' : 'none',
              transition: 'transform 240ms cubic-bezier(0.22, 1, 0.36, 1)',
              borderRadius: 10,
              border: '3px solid #4A2F1C',
              boxShadow: is3d
                ? '0 10px 0 #311E11, 0 22px 40px rgba(0,0,0,0.48)'
                : '0 10px 24px rgba(0,0,0,0.3)',
              overflow: 'hidden',
            }}
          >
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: 'repeat(8, minmax(0, 1fr))',
                gridTemplateRows: 'repeat(8, minmax(0, 1fr))',
                width: '100%',
                aspectRatio: '1 / 1',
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
                      if (!isMyTurn) return;
                      if (selected !== null && isTarget) {
                        const res = applyCheckersMove(st, selected, idx);
                        if (!res) return;
                        const keepTurn = res.next.turn === st.turn && !res.winner;
                        const wId = res.winner ? (res.winner === mySide ? currentUserId : opponentId || null) : null;
                        void commitMove({ from: selected, to: idx }, res.next, wId, res.winner ? 'capture_all' : null, false, keepTurn);
                      } else if (isMine && legal.some((m) => m.from === idx)) {
                        setSelected(idx);
                      } else {
                        setSelected(null);
                      }
                    }}
                    style={{
                      position: 'relative',
                      width: '100%',
                      height: '100%',
                      minWidth: 0,
                      minHeight: 0,
                      padding: 0,
                      border: 'none',
                      background: isSel ? '#E5A93C' : dark ? '#8B5E3C' : '#F0E4CE',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      cursor: isMyTurn && (isTarget || isMine) ? 'pointer' : 'default',
                    }}
                  >
                    {isTarget && (
                      <span style={{ width: '30%', height: '30%', borderRadius: '50%', background: 'rgba(0,0,0,0.28)' }} />
                    )}
                    {piece && (
                      <span
                        style={{
                          width: '78%',
                          height: '78%',
                          borderRadius: '50%',
                          background:
                            piece === 'r' || piece === 'R'
                              ? 'radial-gradient(circle at 35% 30%, #DF5A47 0%, #C83E2B 58%, #8F2516 100%)'
                              : 'radial-gradient(circle at 35% 30%, #3A3F4B 0%, #1D2028 60%, #0E1014 100%)',
                          border: isKing ? '2.5px solid #FACC15' : piece === 'r' ? '1.8px solid #FCE8E4' : '1.8px solid #CFC3AE',
                          boxShadow: '0 3px 0 rgba(0,0,0,0.4), inset 0 0 0 3px rgba(0,0,0,0.22)',
                          display: 'flex',
                          alignItems: 'center',
                          justifyContent: 'center',
                          color: '#FACC15',
                        }}
                      >
                        {isKing && <Crown size={14} weight="fill" />}
                      </span>
                    )}
                  </button>
                );
              })}
            </div>
          </div>
        </div>
        {renderPlayerStrip({
          name: myName,
          isActive: isMyTurn,
          swatchColor: isHost ? '#C83E2B' : '#1D2028',
          swatchBorder: isHost ? '1px solid #FFF7ED' : '1px solid #C8B89A',
        })}
      </div>
    );
  };

  const renderChess = () => {
    const st = session!.board_state as ChessState;
    const myColor: 'w' | 'b' = isHost ? 'w' : 'b';
    const flip = isHost ? manualFlip : !manualFlip;
    const legal = isMyTurn && selected !== null ? getLegalChessMoves(st, selected) : [];
    const checkedKing = chessInCheck ? st.board.indexOf(st.turn === 'w' ? 'K' : 'k') : -1;
    const myTaken = isHost ? capturedInfo?.whiteCaptured || [] : capturedInfo?.blackCaptured || [];
    const oppTaken = isHost ? capturedInfo?.blackCaptured || [] : capturedInfo?.whiteCaptured || [];
    const myAdv = capturedInfo ? (isHost ? capturedInfo.materialDiff : -capturedInfo.materialDiff) : 0;

    return (
      <div style={{ width: '100%', maxWidth: 448, margin: '0 auto', display: 'flex', flexDirection: 'column', gap: 10 }}>
        {renderPlayerStrip({
          name: oppName,
          isActive: session?.status === 'active' && !isMyTurn,
          swatchColor: isHost ? '#1A1B23' : '#FFFDF8',
          swatchBorder: isHost ? '1px solid #CFC3AE' : '1px solid #4A2F1C',
          captured: oppTaken,
          materialAdv: myAdv < 0 ? Math.abs(myAdv) : 0,
          inCheckBadge: Boolean(chessInCheck && session?.status === 'active' && !isMyTurn),
        })}

        {/* 3D Perspective Tournament Slab — matte walnut & parchment */}
        <div style={{ width: '100%', perspective: 980 }}>
          <div
            style={{
              transform: is3d ? 'rotateX(18deg)' : 'none',
              transformStyle: 'preserve-3d',
              transition: 'transform 260ms cubic-bezier(0.22, 1, 0.36, 1)',
              borderRadius: 10,
              border: `3px solid ${chessInCheck ? '#DC2626' : '#4A2F1C'}`,
              boxShadow: is3d
                ? '0 10px 0 #311E11, 0 24px 44px rgba(0,0,0,0.48)'
                : '0 8px 24px rgba(0,0,0,0.28)',
              overflow: 'visible',
              background: '#311E11',
            }}
          >
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: 'repeat(8, minmax(0, 1fr))',
                gridTemplateRows: 'repeat(8, minmax(0, 1fr))',
                width: '100%',
                aspectRatio: '1 / 1',
                borderRadius: 7,
                overflow: 'visible',
                transformStyle: 'preserve-3d',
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
                const isTarget = legal.includes(idx);
                const isLast = st.lastMove && (st.lastMove[0] === idx || st.lastMove[1] === idx);
                const isMine = piece !== '' && (myColor === 'w' ? piece === piece.toUpperCase() : piece === piece.toLowerCase());
                const isChecked = idx === checkedKing;
                const bg = isChecked
                  ? 'radial-gradient(circle, #DC2626 0%, #991B1B 100%)'
                  : isSel
                    ? '#E5A93C'
                    : isLast
                      ? dark ? '#9A893C' : '#C9B963'
                      : dark ? '#8B5E3C' : '#F0E4CE';
                return (
                  <button
                    key={visualIdx}
                    type="button"
                    onClick={() => {
                      if (!isMyTurn) return;
                      if (selected !== null && isTarget) {
                        if (isChessPromotionMove(st, selected, idx)) {
                          setPromoPending({ from: selected, to: idx });
                        } else {
                          executeChessMove(selected, idx, 'Q');
                        }
                      } else if (isMine) {
                        setSelected(selected === idx ? null : idx);
                      } else {
                        setSelected(null);
                      }
                    }}
                    style={{
                      position: 'relative',
                      width: '100%',
                      height: '100%',
                      minWidth: 0,
                      minHeight: 0,
                      padding: 0,
                      border: 'none',
                      borderTopLeftRadius: visualIdx === 0 ? 6 : 0,
                      borderTopRightRadius: visualIdx === 7 ? 6 : 0,
                      borderBottomLeftRadius: visualIdx === 56 ? 6 : 0,
                      borderBottomRightRadius: visualIdx === 63 ? 6 : 0,
                      background: bg,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      cursor: isMyTurn && (isMine || isTarget) ? 'pointer' : 'default',
                      transformStyle: 'preserve-3d',
                    }}
                  >
                    {dc === 0 && (
                      <span style={{ position: 'absolute', top: 2, left: 3, fontSize: 9, fontWeight: 700, color: dark ? '#F0E4CE' : '#8B5E3C', opacity: 0.78, pointerEvents: 'none' }}>
                        {8 - r}
                      </span>
                    )}
                    {dr === 7 && (
                      <span style={{ position: 'absolute', bottom: 1, right: 3, fontSize: 9, fontWeight: 700, color: dark ? '#F0E4CE' : '#8B5E3C', opacity: 0.78, pointerEvents: 'none' }}>
                        {FILES[c]}
                      </span>
                    )}
                    {isTarget && !piece && (
                      <span style={{ position: 'absolute', width: '28%', height: '28%', borderRadius: '50%', background: 'rgba(0,0,0,0.22)', pointerEvents: 'none' }} />
                    )}
                    {isTarget && piece && (
                      <span style={{ position: 'absolute', inset: 2, borderRadius: '50%', border: '3px solid rgba(0,0,0,0.26)', pointerEvents: 'none' }} />
                    )}
                    {piece && <ChessPiece3D piece={piece} size="86%" selected={isSel} upright3d={is3d} />}
                  </button>
                );
              })}
            </div>
          </div>
        </div>

        {renderPlayerStrip({
          name: myName,
          isActive: isMyTurn,
          swatchColor: isHost ? '#FFFDF8' : '#1A1B23',
          swatchBorder: isHost ? '1px solid #4A2F1C' : '1px solid #CFC3AE',
          captured: myTaken,
          materialAdv: myAdv > 0 ? myAdv : 0,
          inCheckBadge: Boolean(chessInCheck && session?.status === 'active' && isMyTurn),
        })}
      </div>
    );
  };

  const didWin = session?.status === 'finished' && session.winner_id === currentUserId;
  const isDraw = session?.status === 'finished' && !session.winner_id;
  const endHeadline = (() => {
    if (!session || session.status !== 'finished') return '';
    if (session.result_reason === 'checkmate') return 'Checkmate';
    if (session.result_reason === 'stalemate') return 'Stalemate';
    if (session.result_reason === 'insufficient_material') return 'Draw';
    if (isDraw) return 'Draw';
    return didWin ? 'You won' : 'You lost';
  })();
  const endSubline = (() => {
    if (!session || session.status !== 'finished') return '';
    if (session.result_reason === 'checkmate') return didWin ? 'You won by checkmate' : 'Opponent won by checkmate';
    if (session.result_reason === 'stalemate') return 'No legal moves left';
    if (session.result_reason === 'insufficient_material') return 'Insufficient material';
    if (isDraw) return 'Match ended in a draw';
    return `${gameMeta?.label || 'Match'} · ${session.move_count || 0} moves`;
  })();

  const contextSubtitle = (() => {
    if (!session) return 'Loading…';
    if (session.status === 'waiting') return 'Waiting for opponent';
    if (session.status === 'finished') return `${endHeadline} · ${session.move_count || 0} moves`;
    if (isAiMode) return session.current_turn_user_id === 'kruz-ai' ? 'AI thinking…' : `vs Kruz AI · Move ${session.move_count || 0}`;
    return `Move ${session.move_count || 0}`;
  })();

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 280, background: 'var(--bg-canvas)', color: 'var(--ink-primary)', display: 'flex', flexDirection: 'column', overflowY: 'auto' }}>
      <ConfettiBurst active={Boolean(didWin && !hideEndOverlay)} />

      {/* Minimalist sticky 52px top bar */}
      <header style={{ position: 'sticky', top: 0, zIndex: 10, background: 'var(--bg-canvas)', borderBottom: '1px solid var(--border-hairline)', paddingTop: 'var(--safe-top)' }}>
        <div style={{ maxWidth: 640, margin: '0 auto', height: 52, padding: '0 8px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 6 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6, minWidth: 0 }}>
            <button type="button" onClick={onClose} aria-label="Back" style={{ width: 38, height: 38, borderRadius: '50%', background: 'transparent', color: 'var(--ink-primary)', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer', flexShrink: 0 }}>
              <ArrowLeft size={20} weight="bold" />
            </button>
            <div style={{ minWidth: 0 }}>
              <div style={{ fontSize: 16, fontWeight: 800, letterSpacing: '-0.015em', lineHeight: 1.15, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                {gameMeta?.label || 'Game'}
              </div>
              <div style={{ fontSize: 11.5, fontWeight: 550, color: 'var(--ink-muted)' }}>
                {contextSubtitle}
              </div>
            </div>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: 4, flexShrink: 0 }}>
            <button
              type="button"
              onClick={() => setIs3d((v) => !v)}
              title="Toggle 3D / 2D"
              style={{ height: 30, padding: '0 9px', borderRadius: 8, background: is3d ? 'var(--bg-subtle)' : 'transparent', color: 'var(--ink-primary)', border: '1px solid var(--border-hairline)', fontSize: 11.5, fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 4, cursor: 'pointer' }}
            >
              <Cube size={13} weight={is3d ? 'fill' : 'regular'} /> {is3d ? '3D' : '2D'}
            </button>
            {(session?.game_type === 'chess' || session?.game_type === 'checkers') && (
              <button
                type="button"
                onClick={() => setManualFlip((v) => !v)}
                aria-label="Flip board"
                style={{ width: 32, height: 32, borderRadius: 8, background: 'transparent', color: 'var(--ink-secondary)', border: 'none', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', cursor: 'pointer' }}
              >
                <ArrowsLeftRight size={16} weight="bold" />
              </button>
            )}
            <button
              type="button"
              onClick={() => void handleRestart()}
              aria-label="Restart game"
              title="New game"
              style={{ width: 32, height: 32, borderRadius: 8, background: 'transparent', color: 'var(--ink-secondary)', border: 'none', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', cursor: 'pointer' }}
            >
              <ArrowCounterClockwise size={16} weight="bold" />
            </button>
          </div>
        </div>
      </header>

      <main style={{ flex: 1, width: '100%', maxWidth: 640, margin: '0 auto', padding: '16px 14px calc(28px + var(--safe-bottom))', display: 'flex', flexDirection: 'column', justifyContent: 'space-between', gap: 16 }}>
        {loading || !session ? (
          <div style={{ flex: 1, display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>
            Loading board…
          </div>
        ) : (
          <>
            {session.status === 'waiting' && !isHost && (
              <button
                type="button"
                onClick={async () => {
                  const res = await acceptGameSession(session.id);
                  if (res.ok && res.session) setSession(res.session as GameSessionRecord);
                  else onToast(res.error || 'Could not join.');
                }}
                style={{ width: '100%', height: 46, borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 14.5, fontWeight: 750, border: 'none', cursor: 'pointer' }}
              >
                Accept Challenge
              </button>
            )}

            <div style={{ flex: 1, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              {session.game_type === 'tictactoe' && renderTicTacToe()}
              {session.game_type === 'connect4' && renderConnect4()}
              {session.game_type === 'checkers' && renderCheckers()}
              {session.game_type === 'chess' && renderChess()}
            </div>

            {session.status === 'active' && !isAiMode && (
              <div style={{ display: 'flex', gap: 10 }}>
                <button
                  type="button"
                  disabled={busy}
                  onClick={async () => {
                    const res = await offerOrRespondDraw(session.id, session.draw_offered_by && session.draw_offered_by !== currentUserId ? 'accept' : 'offer');
                    if (res.ok && res.session) setSession(res.session as GameSessionRecord);
                    onToast(session.draw_offered_by && session.draw_offered_by !== currentUserId ? 'Draw accepted' : 'Draw offer sent');
                  }}
                  style={{ flex: 1, height: 42, borderRadius: 999, background: 'transparent', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 13.5, fontWeight: 650, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 6, cursor: 'pointer' }}
                >
                  <Handshake size={16} weight="bold" />
                  {session.draw_offered_by && session.draw_offered_by !== currentUserId ? 'Accept Draw' : 'Draw'}
                </button>
                <button
                  type="button"
                  disabled={busy}
                  onClick={async () => {
                    const res = await resignGameSession(session.id);
                    if (res.ok && res.session) setSession(res.session as GameSessionRecord);
                    onToast('You resigned.');
                  }}
                  style={{ flex: 1, height: 42, borderRadius: 999, background: 'transparent', border: '1px solid rgba(220,38,38,0.36)', color: '#DC2626', fontSize: 13.5, fontWeight: 650, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 6, cursor: 'pointer' }}
                >
                  <Flag size={15} weight="bold" />
                  Resign
                </button>
              </div>
            )}

            {session.status === 'active' && isAiMode && (
              <div style={{ display: 'flex', justifyContent: 'center' }}>
                <button
                  type="button"
                  onClick={() => void handleRestart()}
                  style={{ background: 'transparent', border: 'none', color: 'var(--ink-muted)', fontSize: 13, fontWeight: 650, cursor: 'pointer', padding: '6px 12px' }}
                >
                  New game
                </button>
              </div>
            )}

            {session.status === 'finished' && hideEndOverlay && (
              <button
                type="button"
                onClick={() => void handleRestart()}
                style={{ width: '100%', height: 46, borderRadius: 999, background: '#FF4F04', color: '#FFFFFF', fontSize: 14.5, fontWeight: 750, border: 'none', cursor: 'pointer' }}
              >
                {isAiMode ? 'Play Again' : 'Rematch'}
              </button>
            )}
          </>
        )}
      </main>

      {/* Pawn Promotion Picker */}
      {promoPending && session?.game_type === 'chess' && (
        <div style={{ position: 'fixed', inset: 0, zIndex: 300, background: 'rgba(0,0,0,0.6)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20 }}>
          <div style={{ background: 'var(--bg-card)', border: '1px solid var(--border-hairline)', borderRadius: 16, padding: 18, width: '100%', maxWidth: 310, textAlign: 'center' }}>
            <div style={{ fontSize: 15, fontWeight: 800, marginBottom: 12 }}>Promote pawn</div>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 8 }}>
              {(['Q', 'R', 'B', 'N'] as const).map((pk) => {
                const pieceChar = (isHost ? pk : pk.toLowerCase()) as ChessPiece;
                return (
                  <button
                    key={pk}
                    type="button"
                    onClick={() => executeChessMove(promoPending.from, promoPending.to, pk)}
                    style={{ aspectRatio: '1 / 1', borderRadius: 10, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', display: 'flex', alignItems: 'center', justifyContent: 'center', cursor: 'pointer' }}
                  >
                    <ChessPiece3D piece={pieceChar} size={40} />
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {/* Clean editorial match-result overlay (no giant glowing trophy cliché) */}
      {session?.status === 'finished' && !hideEndOverlay && (
        <div style={{ position: 'fixed', inset: 0, zIndex: 295, background: 'rgba(8,8,12,0.58)', backdropFilter: 'blur(4px)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20 }}>
          <div style={{ width: '100%', maxWidth: 320, background: 'var(--bg-card)', border: '1px solid var(--border-hairline)', borderRadius: 18, padding: '24px 20px', textAlign: 'center', boxShadow: '0 20px 50px rgba(0,0,0,0.45)' }}>
            <div style={{ width: 32, height: 3, borderRadius: 999, margin: '0 auto 14px', background: didWin ? '#FF4F04' : isDraw ? '#EAB308' : 'var(--ink-muted)' }} />
            <div style={{ fontSize: 22, fontWeight: 850, letterSpacing: '-0.02em', lineHeight: 1.15 }}>{endHeadline}</div>
            <div style={{ fontSize: 13, color: 'var(--ink-muted)', marginTop: 6 }}>
              {endSubline}
            </div>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginTop: 20 }}>
              <button
                type="button"
                onClick={() => void handleRestart()}
                style={{ width: '100%', height: 44, borderRadius: 999, background: '#FF4F04', color: '#FFFFFF', fontSize: 14, fontWeight: 750, border: 'none', cursor: 'pointer' }}
              >
                {isAiMode ? 'Play Again' : 'Rematch'}
              </button>
              <button
                type="button"
                onClick={() => setHideEndOverlay(true)}
                style={{ width: '100%', height: 40, borderRadius: 999, background: 'transparent', color: 'var(--ink-secondary)', fontSize: 13.5, fontWeight: 650, border: '1px solid var(--border-hairline)', cursor: 'pointer' }}
              >
                Review board
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
