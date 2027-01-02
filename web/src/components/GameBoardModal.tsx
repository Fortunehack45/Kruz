import { useEffect, useMemo, useRef, useState } from 'react';
import { ArrowCounterClockwise, ArrowLeft, ArrowsLeftRight, Cube, Crown, Flag, Handshake, Trophy } from '@phosphor-icons/react';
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

/** 60-particle Canvas confetti burst for Victory / Checkmate celebrations. */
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

    const palette = ['#FF4F04', '#FACC15', '#22C55E', '#38BDF8', '#FFFFFF', '#FB7185'];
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
 * Full-screen standalone 3D Game Board page.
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

  // Zero-lag optimistic commitMove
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

    // 0ms immediate local state update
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

  const renderTicTacToe = () => {
    const st = session!.board_state as TicTacToeState;
    const mySymbol = isHost ? 'X' : 'O';
    return (
      <div
        style={{
          display: 'grid',
          gridTemplateColumns: 'repeat(3, minmax(0, 1fr))',
          gridTemplateRows: 'repeat(3, minmax(0, 1fr))',
          gap: 12,
          width: '100%',
          maxWidth: 340,
          aspectRatio: '1 / 1',
          margin: '0 auto',
          transform: is3d ? 'perspective(760px) rotateX(12deg)' : 'none',
          transition: 'transform 220ms ease',
        }}
      >
        {st.cells.map((cell, idx) => {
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
                borderRadius: 20,
                background: isWin
                  ? 'linear-gradient(145deg, rgba(255,79,4,0.34), rgba(255,79,4,0.16))'
                  : 'linear-gradient(160deg, var(--bg-card), var(--bg-subtle))',
                border: `1.5px solid ${isWin ? '#FF4F04' : 'var(--border-hairline)'}`,
                boxShadow: isWin
                  ? '0 0 22px rgba(255,79,4,0.5), inset 0 1px 0 rgba(255,255,255,0.2)'
                  : '0 6px 0 rgba(0,0,0,0.28), inset 0 1px 0 rgba(255,255,255,0.08)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                cursor: isMyTurn && !cell ? 'pointer' : 'default',
                transition: 'transform 120ms ease, box-shadow 140ms ease',
              }}
            >
              {cell === 'X' && (
                <svg viewBox="0 0 64 64" width="58%" height="58%">
                  <path d="M14 14 L50 50 M50 14 L14 50" stroke="#FF4F04" strokeWidth="10" strokeLinecap="round" />
                  <path d="M14 14 L50 50 M50 14 L14 50" stroke="#FF9B6B" strokeWidth="2.5" strokeLinecap="round" opacity="0.6" />
                </svg>
              )}
              {cell === 'O' && (
                <svg viewBox="0 0 64 64" width="58%" height="58%">
                  <circle cx="32" cy="32" r="20" fill="none" stroke="#FACC15" strokeWidth="9.5" />
                  <circle cx="32" cy="32" r="20" fill="none" stroke="#FEF9C3" strokeWidth="2" opacity="0.65" />
                </svg>
              )}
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
      <div
        style={{
          width: '100%',
          maxWidth: 420,
          margin: '0 auto',
          background: 'linear-gradient(180deg, #1E3A8A 0%, #14213D 65%, #0B132B 100%)',
          padding: 12,
          borderRadius: 24,
          border: '2px solid rgba(147,197,253,0.28)',
          boxShadow: '0 14px 0 #070D1F, 0 26px 40px rgba(0,0,0,0.45)',
          transform: is3d ? 'perspective(900px) rotateX(10deg)' : 'none',
          transition: 'transform 220ms ease',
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
                ? 'radial-gradient(circle at 32% 28%, #FF9666 0%, #FF4F04 48%, #9A2B00 100%)'
                : v === 2
                  ? 'radial-gradient(circle at 32% 28%, #FEF08A 0%, #FACC15 52%, #A16207 100%)'
                  : 'radial-gradient(circle at 50% 60%, #060913 0%, #0F172A 75%, #1E293B 100%)';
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
                  border: isWin ? '3px solid #FFFFFF' : v === 0 ? '1px solid rgba(255,255,255,0.08)' : '1.5px solid rgba(255,255,255,0.28)',
                  boxShadow: isWin
                    ? '0 0 18px rgba(255,255,255,0.9), inset 0 2px 4px rgba(255,255,255,0.45)'
                    : isLast
                      ? '0 0 12px rgba(255,255,255,0.5), inset 0 -3px 6px rgba(0,0,0,0.35)'
                      : v === 0
                        ? 'inset 0 4px 8px rgba(0,0,0,0.65)'
                        : 'inset 0 -3px 5px rgba(0,0,0,0.32), 0 2px 4px rgba(0,0,0,0.35)',
                  cursor: isMyTurn ? 'pointer' : 'default',
                  transform: isLast ? 'scale(1.04)' : 'scale(1)',
                  transition: 'transform 160ms cubic-bezier(0.2, 0.9, 0.3, 1.3)',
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
    const flip = isHost ? manualFlip : !manualFlip;
    const legal = isMyTurn ? getLegalCheckersMoves(st) : [];
    const targetSet = new Set(selected !== null ? legal.filter((m) => m.from === selected).map((m) => m.to) : []);
    return (
      <div style={{ width: '100%', maxWidth: 420, margin: '0 auto', perspective: 960 }}>
        <div
          style={{
            transform: is3d ? 'rotateX(19deg)' : 'none',
            transformStyle: 'preserve-3d',
            transition: 'transform 260ms cubic-bezier(0.22, 1, 0.36, 1)',
            borderRadius: 16,
            boxShadow: is3d ? '0 14px 0 #3E2718, 0 26px 42px rgba(0,0,0,0.48)' : '0 8px 24px rgba(0,0,0,0.3)',
            border: '4px solid #5B3A24',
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
                    background: isSel ? '#FF4F04' : dark ? '#7C5338' : '#EDE2CE',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    cursor: isMyTurn && (isTarget || isMine) ? 'pointer' : 'default',
                  }}
                >
                  {isTarget && <span style={{ width: '32%', height: '32%', borderRadius: '50%', background: 'rgba(255,79,4,0.88)', boxShadow: '0 0 8px rgba(255,79,4,0.7)' }} />}
                  {piece && (
                    <span
                      style={{
                        width: '76%',
                        height: '76%',
                        borderRadius: '50%',
                        background:
                          piece === 'r' || piece === 'R'
                            ? 'radial-gradient(circle at 32% 28%, #FF9666 0%, #FF4F04 52%, #8C2300 100%)'
                            : 'radial-gradient(circle at 32% 28%, #475569 0%, #1C1D24 55%, #09090D 100%)',
                        border: isKing ? '2.5px solid #FACC15' : piece === 'r' ? '2px solid #FFF7ED' : '2px solid #E7DCC8',
                        boxShadow: '0 4px 0 rgba(0,0,0,0.45), inset 0 2px 3px rgba(255,255,255,0.28)',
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
      <div style={{ width: '100%', maxWidth: 440, margin: '0 auto', display: 'flex', flexDirection: 'column', gap: 10 }}>
        {/* Opponent captured bar */}
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', minHeight: 24, padding: '0 4px' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 1 }}>
            {oppTaken.slice(0, 12).map((cp, i) => (
              <ChessPiece3D key={`${cp}-${i}`} piece={cp} size={18} />
            ))}
          </div>
          {myAdv < 0 && <span style={{ fontSize: 12, fontWeight: 800, color: 'var(--ink-secondary)' }}>+{Math.abs(myAdv)}</span>}
          {chessInCheck && session?.status === 'active' && (
            <span style={{ fontSize: 11, fontWeight: 900, padding: '3px 9px', borderRadius: 999, background: '#EF4444', color: '#FFFFFF', letterSpacing: 0.4 }}>
              CHECK!
            </span>
          )}
        </div>

        {/* 3D Perspective Tournament Slab */}
        <div style={{ width: '100%', perspective: 960 }}>
          <div
            style={{
              transform: is3d ? 'rotateX(20deg)' : 'none',
              transformStyle: 'preserve-3d',
              transition: 'transform 260ms cubic-bezier(0.22, 1, 0.36, 1)',
              borderRadius: 16,
              border: `4px solid ${chessInCheck ? '#EF4444' : '#4E311E'}`,
              boxShadow: is3d
                ? '0 14px 0 #311E11, 0 28px 46px rgba(0,0,0,0.52)'
                : '0 10px 26px rgba(0,0,0,0.34)',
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
                const isTarget = legal.includes(idx);
                const isLast = st.lastMove && (st.lastMove[0] === idx || st.lastMove[1] === idx);
                const isMine = piece !== '' && (myColor === 'w' ? piece === piece.toUpperCase() : piece === piece.toLowerCase());
                const isChecked = idx === checkedKing;
                const bg = isChecked
                  ? 'radial-gradient(circle, #EF4444 0%, #991B1B 100%)'
                  : isSel
                    ? '#FF4F04'
                    : isLast
                      ? dark ? '#9B7542' : '#D5B87A'
                      : dark ? '#7C5338' : '#EDE2CE';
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
                      background: bg,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      cursor: isMyTurn && (isMine || isTarget) ? 'pointer' : 'default',
                    }}
                  >
                    {dc === 0 && (
                      <span style={{ position: 'absolute', top: 2, left: 3, fontSize: 9, fontWeight: 800, color: dark ? '#EDE2CE' : '#7C5338', opacity: 0.78, pointerEvents: 'none' }}>
                        {8 - r}
                      </span>
                    )}
                    {dr === 7 && (
                      <span style={{ position: 'absolute', bottom: 1, right: 3, fontSize: 9, fontWeight: 800, color: dark ? '#EDE2CE' : '#7C5338', opacity: 0.78, pointerEvents: 'none' }}>
                        {FILES[c]}
                      </span>
                    )}
                    {isTarget && !piece && (
                      <span style={{ position: 'absolute', width: '28%', height: '28%', borderRadius: '50%', background: 'rgba(15,23,42,0.42)', pointerEvents: 'none' }} />
                    )}
                    {isTarget && piece && (
                      <span style={{ position: 'absolute', inset: 2, borderRadius: '50%', border: '3px solid rgba(255,79,4,0.92)', pointerEvents: 'none' }} />
                    )}
                    {piece && <ChessPiece3D piece={piece} size="86%" selected={isSel} />}
                  </button>
                );
              })}
            </div>
          </div>
        </div>

        {/* My captured bar */}
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', minHeight: 24, padding: '0 4px' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 1 }}>
            {myTaken.slice(0, 12).map((cp, i) => (
              <ChessPiece3D key={`${cp}-${i}`} piece={cp} size={18} />
            ))}
          </div>
          {myAdv > 0 && <span style={{ fontSize: 12, fontWeight: 800, color: '#FF4F04' }}>+{myAdv}</span>}
        </div>
      </div>
    );
  };

  const didWin = session?.status === 'finished' && session.winner_id === currentUserId;
  const isDraw = session?.status === 'finished' && !session.winner_id;
  const endHeadline = (() => {
    if (!session || session.status !== 'finished') return '';
    if (session.result_reason === 'checkmate') return didWin ? 'Checkmate — You Won!' : 'Checkmate';
    if (session.result_reason === 'stalemate') return 'Stalemate — Draw';
    if (session.result_reason === 'insufficient_material') return 'Draw — Insufficient Material';
    if (isDraw) return 'It’s a Draw!';
    return didWin ? 'Victory!' : 'Game Over';
  })();

  const statusText = (() => {
    if (!session) return 'Loading…';
    if (session.status === 'waiting') return 'Waiting for opponent…';
    if (session.status === 'finished') return endHeadline;
    if (isAiMode && session.current_turn_user_id === 'kruz-ai') return 'Kruz AI is thinking…';
    return isMyTurn ? 'Your turn' : 'Opponent’s turn';
  })();

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 280, background: 'var(--bg-canvas)', color: 'var(--ink-primary)', display: 'flex', flexDirection: 'column', overflowY: 'auto' }}>
      <ConfettiBurst active={Boolean(didWin && !hideEndOverlay)} />

      {/* Standalone Top App Bar */}
      <header style={{ position: 'sticky', top: 0, zIndex: 10, background: 'var(--bg-canvas)', borderBottom: '1px solid var(--border-hairline)', paddingTop: 'var(--safe-top)' }}>
        <div style={{ maxWidth: 640, margin: '0 auto', height: 58, padding: '0 10px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 6 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
            <button type="button" onClick={onClose} aria-label="Back" style={{ width: 38, height: 38, borderRadius: '50%', background: 'transparent', color: 'var(--ink-primary)', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer', flexShrink: 0 }}>
              <ArrowLeft size={20} weight="bold" />
            </button>
            <div style={{ minWidth: 0 }}>
              <div style={{ fontSize: 16.5, fontWeight: 900, lineHeight: 1.15, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                {gameMeta?.label || 'Campus Game'}{isAiMode ? ' · AI' : ''}
              </div>
              <div style={{ fontSize: 11.5, fontWeight: 700, color: isMyTurn || didWin ? '#FF4F04' : 'var(--ink-muted)' }}>
                {statusText}
              </div>
            </div>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: 5, flexShrink: 0 }}>
            <button
              type="button"
              onClick={() => setIs3d((v) => !v)}
              title="Toggle 3D / 2D"
              style={{ height: 32, padding: '0 9px', borderRadius: 999, background: is3d ? '#FF4F04' : 'var(--bg-subtle)', color: is3d ? '#FFF' : 'var(--ink-primary)', border: '1px solid var(--border-hairline)', fontSize: 11, fontWeight: 800, display: 'inline-flex', alignItems: 'center', gap: 4, cursor: 'pointer' }}
            >
              <Cube size={13} weight="fill" /> {is3d ? '3D' : '2D'}
            </button>
            {(session?.game_type === 'chess' || session?.game_type === 'checkers') && (
              <button
                type="button"
                onClick={() => setManualFlip((v) => !v)}
                aria-label="Flip board"
                style={{ width: 32, height: 32, borderRadius: '50%', background: 'var(--bg-subtle)', color: 'var(--ink-primary)', border: '1px solid var(--border-hairline)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', cursor: 'pointer' }}
              >
                <ArrowsLeftRight size={14} weight="bold" />
              </button>
            )}
            <button
              type="button"
              onClick={() => void handleRestart()}
              aria-label="Restart game"
              title="Restart match"
              style={{ width: 32, height: 32, borderRadius: '50%', background: 'var(--bg-subtle)', color: 'var(--ink-primary)', border: '1px solid var(--border-hairline)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', cursor: 'pointer' }}
            >
              <ArrowCounterClockwise size={14} weight="bold" />
            </button>
          </div>
        </div>
      </header>

      <main style={{ flex: 1, width: '100%', maxWidth: 640, margin: '0 auto', padding: '14px 14px calc(28px + var(--safe-bottom))', display: 'flex', flexDirection: 'column', justifyContent: 'space-between', gap: 14 }}>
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
                style={{ width: '100%', height: 48, borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 15, fontWeight: 800, border: 'none', cursor: 'pointer' }}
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
                  style={{ flex: 1, height: 46, borderRadius: 999, background: 'var(--bg-card)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 13.5, fontWeight: 700, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 6, cursor: 'pointer' }}
                >
                  <Handshake size={16} weight="bold" />
                  {session.draw_offered_by && session.draw_offered_by !== currentUserId ? 'Accept Draw' : 'Offer Draw'}
                </button>
                <button
                  type="button"
                  disabled={busy}
                  onClick={async () => {
                    const res = await resignGameSession(session.id);
                    if (res.ok && res.session) setSession(res.session as GameSessionRecord);
                    onToast('You resigned.');
                  }}
                  style={{ flex: 1, height: 46, borderRadius: 999, background: 'rgba(239,68,68,0.14)', border: '1px solid rgba(239,68,68,0.38)', color: '#EF4444', fontSize: 13.5, fontWeight: 700, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 6, cursor: 'pointer' }}
                >
                  <Flag size={16} weight="fill" />
                  Resign
                </button>
              </div>
            )}

            {session.status === 'active' && isAiMode && (
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '10px 14px', borderRadius: 14, background: 'var(--bg-card)', border: '1px solid var(--border-hairline)', fontSize: 12.5, color: 'var(--ink-muted)' }}>
                <span>Playing Solo vs Kruz AI</span>
                <strong style={{ color: 'var(--ink-primary)' }}>{session.move_count || 0} moves</strong>
              </div>
            )}

            {session.status === 'finished' && hideEndOverlay && (
              <button
                type="button"
                onClick={() => void handleRestart()}
                style={{ width: '100%', height: 48, borderRadius: 999, background: '#FF4F04', color: '#FFFFFF', fontSize: 14.5, fontWeight: 800, border: 'none', cursor: 'pointer' }}
              >
                Play Again
              </button>
            )}
          </>
        )}
      </main>

      {/* Pawn Promotion Picker */}
      {promoPending && session?.game_type === 'chess' && (
        <div style={{ position: 'fixed', inset: 0, zIndex: 300, background: 'rgba(0,0,0,0.68)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20 }}>
          <div style={{ background: 'var(--bg-card)', border: '1px solid var(--border-hairline)', borderRadius: 22, padding: 20, width: '100%', maxWidth: 320, textAlign: 'center' }}>
            <div style={{ fontSize: 16, fontWeight: 900, marginBottom: 14 }}>Promote Pawn</div>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 8 }}>
              {(['Q', 'R', 'B', 'N'] as const).map((pk) => {
                const pieceChar = (isHost ? pk : pk.toLowerCase()) as ChessPiece;
                return (
                  <button
                    key={pk}
                    type="button"
                    onClick={() => executeChessMove(promoPending.from, promoPending.to, pk)}
                    style={{ aspectRatio: '1 / 1', borderRadius: 14, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', display: 'flex', alignItems: 'center', justifyContent: 'center', cursor: 'pointer' }}
                  >
                    <ChessPiece3D piece={pieceChar} size={42} />
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {/* Victory / Checkmate / Draw Celebration Overlay */}
      {session?.status === 'finished' && !hideEndOverlay && (
        <div style={{ position: 'fixed', inset: 0, zIndex: 295, background: 'rgba(8,8,12,0.62)', backdropFilter: 'blur(6px)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20 }}>
          <div style={{ width: '100%', maxWidth: 340, background: 'var(--bg-card)', border: `1.5px solid ${didWin ? '#FF4F04' : 'var(--border-hairline)'}`, borderRadius: 24, padding: '26px 22px', textAlign: 'center', boxShadow: '0 24px 60px rgba(0,0,0,0.55)' }}>
            <div style={{ width: 62, height: 62, borderRadius: '50%', margin: '0 auto 12px', background: didWin ? 'rgba(255,79,4,0.16)' : isDraw ? 'rgba(250,204,21,0.14)' : 'rgba(148,163,184,0.14)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <Trophy size={32} weight="fill" color={didWin ? '#FF4F04' : isDraw ? '#FACC15' : '#94A3B8'} />
            </div>
            <div style={{ fontSize: 22, fontWeight: 900, lineHeight: 1.15 }}>{endHeadline}</div>
            <div style={{ fontSize: 13, color: 'var(--ink-muted)', marginTop: 6 }}>
              {gameMeta?.label || 'Match'} · {session.move_count || 0} moves
            </div>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 9, marginTop: 20 }}>
              <button
                type="button"
                onClick={() => void handleRestart()}
                style={{ width: '100%', height: 46, borderRadius: 999, background: '#FF4F04', color: '#FFFFFF', fontSize: 14.5, fontWeight: 800, border: 'none', cursor: 'pointer' }}
              >
                {isAiMode ? 'Play Again' : 'Rematch'}
              </button>
              <button
                type="button"
                onClick={() => setHideEndOverlay(true)}
                style={{ width: '100%', height: 42, borderRadius: 999, background: 'var(--bg-subtle)', color: 'var(--ink-primary)', fontSize: 13.5, fontWeight: 700, border: '1px solid var(--border-hairline)', cursor: 'pointer' }}
              >
                View Final Board
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
