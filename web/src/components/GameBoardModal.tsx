import { useEffect, useMemo, useRef, useState } from 'react';
import { ArrowCounterClockwise, ArrowLeft, ArrowsLeftRight, Cube, Crown, Flag, Handshake } from '@phosphor-icons/react';
import { supabase } from '../services/supabase';
import {
  acceptGameSession,
  fetchGameSessionDetail,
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

function formatClock(ms: number): string {
  const safe = Math.max(0, Math.floor(ms / 1000));
  const m = Math.floor(safe / 60);
  const s = safe % 60;
  return `${m}:${s < 10 ? '0' : ''}${s}`;
}

function BoardAvatar({
  profile,
  isAi,
  fallback,
}: {
  profile?: { display_name?: string; handle?: string; avatar_url?: string; avatar_shape?: string; account_tier?: string };
  isAi?: boolean;
  fallback: string;
}) {
  const [err, setErr] = useState(false);
  useEffect(() => { setErr(false); }, [profile?.avatar_url]);
  const sq = String(profile?.account_tier || '').toLowerCase().startsWith('org_')
    && String(profile?.avatar_shape || '').toLowerCase() === 'square';
  const label = isAi ? 'AI' : (profile?.display_name || profile?.handle || fallback).trim().charAt(0).toUpperCase();
  return (
    <span
      style={{
        width: 30,
        height: 30,
        borderRadius: sq ? 7 : '50%',
        overflow: 'hidden',
        background: isAi ? '#FF4F04' : 'var(--bg-subtle)',
        color: isAi ? '#FFFFFF' : 'var(--ink-primary)',
        border: isAi ? 'none' : '1px solid var(--border-hairline)',
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        fontSize: isAi ? 10 : 12,
        fontWeight: 850,
        flexShrink: 0,
      }}
    >
      {!isAi && profile?.avatar_url && !err ? (
        <img src={profile.avatar_url} alt={fallback} onError={() => setErr(true)} style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
      ) : (
        label
      )}
    </span>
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
  const [hoverCol, setHoverCol] = useState<number | null>(null);
  const [is3d, setIs3d] = useState(true);
  const [manualFlip, setManualFlip] = useState(false);
  const [promoPending, setPromoPending] = useState<{ from: number; to: number } | null>(null);
  const [hideEndOverlay, setHideEndOverlay] = useState(false);
  const [busy, setBusy] = useState(false);
  const [nowMs, setNowMs] = useState(() => Date.now());
  const [series, setSeries] = useState({ me: 0, opp: 0, draw: 0 });
  const countedFinishRef = useRef<string>('');
  const pendingLocalSeqRef = useRef(0);
  const historyScrollRef = useRef<HTMLDivElement | null>(null);

  const mergeProfiles = (incoming: GameSessionRecord, prev: GameSessionRecord | null): GameSessionRecord => ({
    ...incoming,
    host: incoming.host || prev?.host,
    guest: incoming.guest || prev?.guest,
  });

  const loadSession = async () => {
    const data = await fetchGameSessionDetail(sessionId);
    if (data) setSession((prev) => mergeProfiles(data as GameSessionRecord, prev));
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
              setSession((prev) => mergeProfiles(incoming, prev));
              setSelected(null);
              pendingLocalSeqRef.current = incoming.move_count ?? 0;
              if (incoming.guest_id && !incoming.guest) {
                void loadSession();
              }
            }
          }
        },
      )
      .subscribe();
    return () => {
      void supabase.removeChannel(channel);
    };
  }, [sessionId, isAiMode, aiGameType, currentUserId]);

  useEffect(() => {
    if (!session || session.status !== 'active' || (session.time_control_sec || 0) <= 0 || isAiMode) return;
    const t = window.setInterval(() => setNowMs(Date.now()), 500);
    return () => window.clearInterval(t);
  }, [session?.status, session?.time_control_sec, isAiMode]);

  useEffect(() => {
    if (!session || session.status !== 'finished') return;
    const key = `${session.id}:${session.move_count}:${session.winner_id || 'draw'}:${session.result_reason || ''}`;
    if (countedFinishRef.current === key) return;
    countedFinishRef.current = key;
    setSeries((s) => {
      if (!session.winner_id) return { ...s, draw: s.draw + 1 };
      return session.winner_id === currentUserId ? { ...s, me: s.me + 1 } : { ...s, opp: s.opp + 1 };
    });
  }, [session?.status, session?.winner_id, session?.move_count, session?.id, session?.result_reason, currentUserId]);

  useEffect(() => {
    const el = historyScrollRef.current;
    if (el) el.scrollLeft = el.scrollWidth;
  }, [session?.move_count]);

  const isHost = Boolean(session && session.host_id === currentUserId);
  const isGuest = Boolean(!isAiMode && session && session.guest_id && session.guest_id === currentUserId);
  const isPlayer = Boolean(isAiMode || isHost || isGuest);
  const isRoomFull = Boolean(!isAiMode && session && session.guest_id);
  const isSpectator = Boolean(!isAiMode && session && !isPlayer && (isRoomFull || session.status !== 'waiting'));
  const isMyTurn = Boolean(isPlayer && session && session.status === 'active' && session.current_turn_user_id === currentUserId);
  const bottomTurnActive = isSpectator
    ? Boolean(session?.status === 'active' && session.current_turn_user_id === session.host_id)
    : isMyTurn;
  const topTurnActive = isSpectator
    ? Boolean(session?.status === 'active' && session.current_turn_user_id === session.guest_id)
    : Boolean(session?.status === 'active' && !isMyTurn);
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

  const hostProf = session?.host;
  const guestProf = session?.guest;
  const myProfile = isSpectator ? hostProf : isHost ? hostProf : guestProf;
  const oppProfile = isSpectator ? guestProf : isHost ? guestProf : hostProf;
  const oppName = isAiMode
    ? 'Kruz AI'
    : oppProfile?.display_name || (oppProfile?.handle ? `@${oppProfile.handle}` : isHost || isSpectator ? 'Guest' : 'Challenger');
  const myName = isSpectator
    ? (myProfile?.display_name || (myProfile?.handle ? `@${myProfile.handle}` : 'Host'))
    : (myProfile?.display_name || 'You');
  const myRating = !isAiMode && typeof myProfile?.rating === 'number' ? myProfile.rating : undefined;
  const oppRating = !isAiMode && typeof oppProfile?.rating === 'number' ? oppProfile.rating : undefined;

  const hasClock = Boolean(session && !isAiMode && (session.time_control_sec || 0) > 0);
  const elapsedTurnMs = session?.status === 'active' && session.turn_started_at
    ? Math.max(0, nowMs - Date.parse(session.turn_started_at))
    : 0;
  const hostClockMs = session ? Math.max(0, (session.host_time_ms || 0) - (session.current_turn_user_id === session.host_id ? elapsedTurnMs : 0)) : 0;
  const guestClockMs = session ? Math.max(0, (session.guest_time_ms || 0) - (session.current_turn_user_id === session.guest_id ? elapsedTurnMs : 0)) : 0;
  const myClockMs = isSpectator ? hostClockMs : isHost ? hostClockMs : guestClockMs;
  const oppClockMs = isSpectator ? guestClockMs : isHost ? guestClockMs : hostClockMs;

  const renderPlayerStrip = ({
    name,
    profile,
    isAi,
    rating,
    isActive,
    swatchColor,
    swatchBorder,
    captured,
    materialAdv,
    inCheckBadge,
    metaBadge,
    clockMs,
  }: {
    name: string;
    profile?: GameSessionRecord['host'];
    isAi?: boolean;
    rating?: number;
    isActive: boolean;
    swatchColor: string;
    swatchBorder?: string;
    captured?: ChessPiece[];
    materialAdv?: number;
    inCheckBadge?: boolean;
    metaBadge?: string;
    clockMs?: number;
  }) => {
    const lowTime = typeof clockMs === 'number' && clockMs < 30_000;
    return (
      <div
        style={{
          width: '100%',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: 10,
          padding: '6px 8px',
          borderRadius: 12,
          background: isActive ? 'var(--bg-subtle)' : 'transparent',
          border: isActive ? '1px solid var(--border-hairline)' : '1px solid transparent',
          minHeight: 44,
          transition: 'background 140ms ease, border-color 140ms ease',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: 9, minWidth: 0, flex: 1 }}>
          <div style={{ position: 'relative', flexShrink: 0 }}>
            <BoardAvatar profile={profile} isAi={isAi} fallback={name} />
            <span
              style={{
                position: 'absolute',
                right: -2,
                bottom: -2,
                width: 11,
                height: 11,
                borderRadius: 3,
                background: swatchColor,
                border: swatchBorder || '1.5px solid var(--bg-canvas)',
              }}
            />
          </div>
          <div style={{ minWidth: 0 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
              <span style={{ fontSize: 13.5, fontWeight: isActive ? 800 : 700, color: isActive ? 'var(--ink-primary)' : 'var(--ink-secondary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                {name}
              </span>
              {typeof rating === 'number' && (
                <span style={{ fontSize: 11, fontWeight: 700, color: 'var(--ink-muted)', fontVariantNumeric: 'tabular-nums' }}>
                  {rating}
                </span>
              )}
              {isActive && (
                <span style={{ width: 6, height: 6, borderRadius: '50%', background: '#FF4F04', flexShrink: 0 }} />
              )}
              {inCheckBadge && (
                <span style={{ fontSize: 10, fontWeight: 850, padding: '2px 6px', borderRadius: 4, background: '#DC2626', color: '#FFFFFF', letterSpacing: '0.04em' }}>
                  CHECK
                </span>
              )}
            </div>
            {(captured?.length || (typeof materialAdv === 'number' && materialAdv > 0) || metaBadge) ? (
              <div style={{ display: 'flex', alignItems: 'center', gap: 2, marginTop: 1 }}>
                {captured && captured.slice(0, 11).map((cp, i) => (
                  <ChessPiece3D key={`${cp}-${i}`} piece={cp} size={14} />
                ))}
                {typeof materialAdv === 'number' && materialAdv > 0 && (
                  <span style={{ fontSize: 11, fontWeight: 750, color: 'var(--ink-secondary)', marginLeft: 3, fontVariantNumeric: 'tabular-nums' }}>
                    +{materialAdv}
                  </span>
                )}
                {metaBadge && (
                  <span style={{ fontSize: 11, fontWeight: 650, color: 'var(--ink-muted)', fontVariantNumeric: 'tabular-nums' }}>
                    {metaBadge}
                  </span>
                )}
              </div>
            ) : null}
          </div>
        </div>
        {hasClock && typeof clockMs === 'number' && (
          <div
            style={{
              padding: '5px 10px',
              borderRadius: 8,
              background: isActive ? (lowTime ? '#DC2626' : 'var(--ink-primary)') : 'var(--bg-subtle)',
              color: isActive ? (lowTime ? '#FFFFFF' : 'var(--bg-canvas)') : 'var(--ink-secondary)',
              fontSize: 13.5,
              fontWeight: 800,
              fontVariantNumeric: 'tabular-nums',
              letterSpacing: '0.02em',
              flexShrink: 0,
            }}
          >
            {formatClock(clockMs)}
          </div>
        )}
      </div>
    );
  };

  const renderTicTacToe = () => {
    const st = session!.board_state as TicTacToeState;
    const mySymbol = isHost ? 'X' : 'O';
    const hasWinLine = Array.isArray(st.winLine) && st.winLine.length === 3;
    const cellCenter = (idx: number) => ({
      x: ((idx % 3) + 0.5) * (100 / 3),
      y: (Math.floor(idx / 3) + 0.5) * (100 / 3),
    });
    const lineStart = hasWinLine ? cellCenter(st.winLine![0]) : null;
    const lineEnd = hasWinLine ? cellCenter(st.winLine![2]) : null;
    const winMark = hasWinLine ? st.cells[st.winLine![0]] : null;

    return (
      <div style={{ width: '100%', maxWidth: 372, margin: '0 auto', display: 'flex', flexDirection: 'column', gap: 12 }}>
        {/* Live Series Scoreboard */}
        <div style={{ display: 'grid', gridTemplateColumns: '1fr auto 1fr', alignItems: 'center', gap: 10, padding: '8px 14px', borderRadius: 12, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', fontSize: 12, fontWeight: 750 }}>
          <span style={{ color: '#FF4F04', fontVariantNumeric: 'tabular-nums' }}>You · {series.me}</span>
          <span style={{ color: 'var(--ink-muted)', fontVariantNumeric: 'tabular-nums' }}>Draws {series.draw}</span>
          <span style={{ textAlign: 'right', color: '#EAB308', fontVariantNumeric: 'tabular-nums' }}>{series.opp} · {isAiMode ? 'AI' : 'Opp'}</span>
        </div>

        {renderPlayerStrip({
          name: oppName,
          profile: oppProfile,
          isAi: isAiMode,
          rating: oppRating,
          isActive: topTurnActive,
          swatchColor: isHost ? '#EAB308' : '#FF4F04',
          metaBadge: `Playing ${isHost ? 'O' : 'X'}`,
          clockMs: oppClockMs,
        })}

        <div style={{ perspective: 860 }}>
          <div
            style={{
              position: 'relative',
              background: 'var(--bg-subtle)',
              borderRadius: 18,
              border: '1px solid var(--border-hairline)',
              boxShadow: is3d ? '0 10px 0 rgba(0,0,0,0.16), 0 22px 36px rgba(0,0,0,0.28)' : '0 8px 24px rgba(0,0,0,0.18)',
              padding: 14,
              transform: is3d ? 'rotateX(11deg)' : 'none',
              transition: 'transform 220ms cubic-bezier(0.22, 1, 0.36, 1)',
            }}
          >
            <div
              style={{
                position: 'relative',
                display: 'grid',
                gridTemplateColumns: 'repeat(3, minmax(0, 1fr))',
                gridTemplateRows: 'repeat(3, minmax(0, 1fr))',
                width: '100%',
                aspectRatio: '1 / 1',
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
                      background: isWin ? (winMark === 'X' ? 'rgba(255,79,4,0.14)' : 'rgba(234,179,8,0.16)') : 'transparent',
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

              {lineStart && lineEnd && (
                <svg
                  viewBox="0 0 100 100"
                  style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', pointerEvents: 'none' }}
                >
                  <line
                    x1={lineStart.x}
                    y1={lineStart.y}
                    x2={lineEnd.x}
                    y2={lineEnd.y}
                    stroke={winMark === 'X' ? '#FF4F04' : '#EAB308'}
                    strokeWidth="3.6"
                    strokeLinecap="round"
                  />
                </svg>
              )}
            </div>
          </div>
        </div>

        {renderPlayerStrip({
          name: myName,
          profile: myProfile,
          rating: myRating,
          isActive: bottomTurnActive,
          swatchColor: isHost ? '#FF4F04' : '#EAB308',
          metaBadge: `Playing ${mySymbol}`,
          clockMs: myClockMs,
        })}
      </div>
    );
  };

  const renderConnect4 = () => {
    const st = session!.board_state as Connect4State;
    const myNum: 1 | 2 = isHost ? 1 : 2;
    const p1Count = st.grid.filter((x) => x === 1).length;
    const p2Count = st.grid.filter((x) => x === 2).length;
    const myDiscColor = myNum === 1 ? '#FF4F04' : '#F59E0B';
    const dropDisc = (col: number) => {
      if (!isMyTurn) return;
      const res = applyConnect4Move(st, col);
      if (!res) return;
      const wId = res.winner ? (res.winner === myNum ? currentUserId : opponentId || null) : null;
      void commitMove({ col }, res.next, wId, res.winner ? 'four_in_row' : res.isDraw ? 'draw' : null, res.isDraw);
    };

    return (
      <div style={{ width: '100%', maxWidth: 428, margin: '0 auto', display: 'flex', flexDirection: 'column', gap: 10 }}>
        {renderPlayerStrip({
          name: oppName,
          profile: oppProfile,
          isAi: isAiMode,
          rating: oppRating,
          isActive: topTurnActive,
          swatchColor: isHost ? '#F59E0B' : '#FF4F04',
          metaBadge: `${isHost ? p2Count : p1Count} discs played`,
          clockMs: oppClockMs,
        })}

        {/* Interactive Column Drop Selector Bar */}
        <div
          style={{
            display: 'grid',
            gridTemplateColumns: `repeat(${C4_COLS}, minmax(0, 1fr))`,
            gap: 8,
            padding: '0 12px',
            height: 22,
            alignItems: 'center',
          }}
        >
          {Array.from({ length: C4_COLS }).map((_, c) => {
            const colOpen = isMyTurn && st.grid[c] === 0;
            const active = hoverCol === c && colOpen;
            return (
              <button
                key={c}
                type="button"
                disabled={!colOpen}
                onMouseEnter={() => setHoverCol(c)}
                onMouseLeave={() => setHoverCol(null)}
                onClick={() => dropDisc(c)}
                aria-label={`Drop in column ${c + 1}`}
                style={{
                  height: '100%',
                  background: 'transparent',
                  border: 'none',
                  padding: 0,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  cursor: colOpen ? 'pointer' : 'default',
                }}
              >
                {colOpen && (
                  <span
                    style={{
                      width: active ? 18 : 7,
                      height: active ? 18 : 7,
                      borderRadius: '50%',
                      background: myDiscColor,
                      opacity: active ? 0.95 : 0.45,
                      boxShadow: active ? '0 2px 6px rgba(0,0,0,0.35)' : 'none',
                      transition: 'all 120ms ease',
                    }}
                  />
                )}
              </button>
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
              border: '1px solid rgba(147,197,253,0.22)',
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
                const isColHover = isMyTurn && hoverCol === col && v === 0;
                const discBg =
                  v === 1
                    ? 'radial-gradient(circle at 32% 28%, #FF8A50 0%, #FF4F04 56%, #B83400 100%)'
                    : v === 2
                      ? 'radial-gradient(circle at 32% 28%, #FDE68A 0%, #F59E0B 56%, #B45309 100%)'
                      : isColHover
                        ? 'radial-gradient(circle at 50% 60%, #152D52 0%, #1E3E6E 100%)'
                        : 'radial-gradient(circle at 50% 60%, #071020 0%, #0E1D34 100%)';
                return (
                  <button
                    key={idx}
                    type="button"
                    disabled={!isMyTurn}
                    onMouseEnter={() => setHoverCol(col)}
                    onMouseLeave={() => setHoverCol(null)}
                    onClick={() => dropDisc(col)}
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
                          ? '2px solid rgba(255,255,255,0.78)'
                          : '1px solid rgba(0,0,0,0.28)',
                      boxShadow: isWin
                        ? '0 0 0 2px rgba(255,255,255,0.45), 0 3px 10px rgba(0,0,0,0.4)'
                        : v === 0 ? 'inset 0 2px 4px rgba(0,0,0,0.5)' : '0 2px 4px rgba(0,0,0,0.3)',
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
          profile: myProfile,
          rating: myRating,
          isActive: bottomTurnActive,
          swatchColor: myDiscColor,
          metaBadge: `${isHost ? p1Count : p2Count} discs played`,
          clockMs: myClockMs,
        })}
      </div>
    );
  };

  const renderCheckers = () => {
    const st = session!.board_state as CheckersState;
    const mySide: 'r' | 'b' = isHost ? 'r' : 'b';
    const flip = isSpectator || isHost ? manualFlip : !manualFlip;
    const legal = isMyTurn ? getLegalCheckersMoves(st) : [];
    const targetSet = new Set(selected !== null ? legal.filter((m) => m.from === selected).map((m) => m.to) : []);
    const redCount = st.board.filter((x) => x === 'r' || x === 'R').length;
    const blackCount = st.board.filter((x) => x === 'b' || x === 'B').length;
    const redKings = st.board.filter((x) => x === 'R').length;
    const blackKings = st.board.filter((x) => x === 'B').length;
    const myCount = isHost ? redCount : blackCount;
    const oppCount = isHost ? blackCount : redCount;
    const myKings = isHost ? redKings : blackKings;
    const oppKings = isHost ? blackKings : redKings;
    const mustJump = Boolean(isMyTurn && st.mustContinueFrom !== null && st.mustContinueFrom !== undefined);

    return (
      <div style={{ width: '100%', maxWidth: 448, margin: '0 auto', display: 'flex', flexDirection: 'column', gap: 10 }}>
        {renderPlayerStrip({
          name: oppName,
          profile: oppProfile,
          isAi: isAiMode,
          rating: oppRating,
          isActive: topTurnActive,
          swatchColor: isHost ? '#1D2028' : '#C83E2B',
          swatchBorder: isHost ? '1.5px solid #C8B89A' : '1.5px solid #FFF7ED',
          metaBadge: `${oppCount} pieces${oppKings > 0 ? ` · ${oppKings}K` : ''}`,
          clockMs: oppClockMs,
        })}
        {mustJump && (
          <div style={{ padding: '7px 12px', borderRadius: 10, background: 'rgba(255,79,4,0.12)', border: '1px solid rgba(255,79,4,0.32)', color: '#FF4F04', fontSize: 12.5, fontWeight: 750, textAlign: 'center' }}>
            Multi-jump available — continue capturing
          </div>
        )}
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
                const isLast = st.lastMove && (st.lastMove[0] === idx || st.lastMove[1] === idx);
                const isMine = mySide === 'r' ? piece === 'r' || piece === 'R' : piece === 'b' || piece === 'B';
                const isKing = piece === 'R' || piece === 'B';
                const bg = isSel ? '#E5A93C' : isLast ? (dark ? '#9A893C' : '#C9B963') : dark ? '#8B5E3C' : '#F0E4CE';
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
                      background: bg,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      cursor: isMyTurn && (isTarget || isMine) ? 'pointer' : 'default',
                    }}
                  >
                    {isTarget && (
                      <span style={{ width: '32%', height: '32%', borderRadius: '50%', background: 'rgba(0,0,0,0.32)' }} />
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
          profile: myProfile,
          rating: myRating,
          isActive: bottomTurnActive,
          swatchColor: isHost ? '#C83E2B' : '#1D2028',
          swatchBorder: isHost ? '1.5px solid #FFF7ED' : '1.5px solid #C8B89A',
          metaBadge: `${myCount} pieces${myKings > 0 ? ` · ${myKings}K` : ''}`,
          clockMs: myClockMs,
        })}
      </div>
    );
  };

  const renderChess = () => {
    const st = session!.board_state as ChessState;
    const myColor: 'w' | 'b' = isHost ? 'w' : 'b';
    const flip = isSpectator || isHost ? manualFlip : !manualFlip;
    const legal = isMyTurn && selected !== null ? getLegalChessMoves(st, selected) : [];
    const checkedKing = chessInCheck ? st.board.indexOf(st.turn === 'w' ? 'K' : 'k') : -1;
    const myTaken = isHost ? capturedInfo?.whiteCaptured || [] : capturedInfo?.blackCaptured || [];
    const oppTaken = isHost ? capturedInfo?.blackCaptured || [] : capturedInfo?.whiteCaptured || [];
    const myAdv = capturedInfo ? (isHost ? capturedInfo.materialDiff : -capturedInfo.materialDiff) : 0;
    const hist = Array.isArray(st.moveHistory) ? st.moveHistory : [];
    const histPairs: Array<[number, string, string?]> = [];
    for (let i = 0; i < hist.length; i += 2) {
      histPairs.push([Math.floor(i / 2) + 1, hist[i], hist[i + 1]]);
    }

    return (
      <div style={{ width: '100%', maxWidth: 448, margin: '0 auto', display: 'flex', flexDirection: 'column', gap: 10 }}>
        {histPairs.length > 0 && (
          <div
            ref={historyScrollRef}
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: 10,
              overflowX: 'auto',
              padding: '6px 10px',
              borderRadius: 10,
              background: 'var(--bg-subtle)',
              border: '1px solid var(--border-hairline)',
              fontSize: 12,
              whiteSpace: 'nowrap',
              fontVariantNumeric: 'tabular-nums',
            }}
          >
            {histPairs.map(([num, wMove, bMove]) => (
              <span key={num} style={{ display: 'inline-flex', alignItems: 'center', gap: 5, flexShrink: 0 }}>
                <span style={{ color: 'var(--ink-muted)', fontWeight: 600 }}>{num}.</span>
                <span style={{ color: 'var(--ink-primary)', fontWeight: 700 }}>{wMove}</span>
                {bMove && <span style={{ color: 'var(--ink-secondary)', fontWeight: 650 }}>{bMove}</span>}
              </span>
            ))}
          </div>
        )}

        {renderPlayerStrip({
          name: oppName,
          profile: oppProfile,
          isAi: isAiMode,
          rating: oppRating,
          isActive: topTurnActive,
          swatchColor: isHost ? '#1A1B23' : '#FFFDF8',
          swatchBorder: isHost ? '1.5px solid #CFC3AE' : '1.5px solid #4A2F1C',
          captured: oppTaken,
          materialAdv: myAdv < 0 ? Math.abs(myAdv) : 0,
          inCheckBadge: Boolean(chessInCheck && topTurnActive),
          clockMs: oppClockMs,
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
          profile: myProfile,
          rating: myRating,
          isActive: bottomTurnActive,
          swatchColor: isHost ? '#FFFDF8' : '#1A1B23',
          swatchBorder: isHost ? '1.5px solid #4A2F1C' : '1.5px solid #CFC3AE',
          captured: myTaken,
          materialAdv: myAdv > 0 ? myAdv : 0,
          inCheckBadge: Boolean(chessInCheck && bottomTurnActive),
          clockMs: myClockMs,
        })}
      </div>
    );
  };

  const didWin = !isSpectator && session?.status === 'finished' && session.winner_id === currentUserId;
  const isDraw = session?.status === 'finished' && !session.winner_id;
  const winnerName = (() => {
    if (!session || !session.winner_id) return '';
    if (session.winner_id === session.host_id) return hostProf?.display_name || (hostProf?.handle ? `@${hostProf.handle}` : 'Host');
    if (session.winner_id === session.guest_id) return guestProf?.display_name || (guestProf?.handle ? `@${guestProf.handle}` : 'Guest');
    return 'Winner';
  })();
  const endHeadline = (() => {
    if (!session || session.status !== 'finished') return '';
    if (session.result_reason === 'checkmate') return 'Checkmate';
    if (session.result_reason === 'stalemate') return 'Stalemate';
    if (session.result_reason === 'insufficient_material') return 'Draw';
    if (isDraw) return 'Draw';
    if (isSpectator) return `${winnerName} won`;
    return didWin ? 'You won' : 'You lost';
  })();
  const endSubline = (() => {
    if (!session || session.status !== 'finished') return '';
    if (session.result_reason === 'checkmate') {
      if (isSpectator) return `${winnerName} won by checkmate`;
      return didWin ? 'You won by checkmate' : 'Opponent won by checkmate';
    }
    if (session.result_reason === 'stalemate') return 'No legal moves left';
    if (session.result_reason === 'insufficient_material') return 'Insufficient material';
    if (isDraw) return 'Match ended in a draw';
    return `${gameMeta?.label || 'Match'} · ${session.move_count || 0} moves`;
  })();

  const contextSubtitle = (() => {
    if (!session) return 'Loading…';
    if (isSpectator) return session.status === 'finished' ? 'Spectating · Final' : `Spectating · Move ${session.move_count || 0}`;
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
              <div style={{ fontSize: 11.5, fontWeight: 550, color: 'var(--ink-muted)', whiteSpace: 'nowrap' }}>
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
            {!isSpectator && (
              <button
                type="button"
                onClick={() => void handleRestart()}
                aria-label="Restart game"
                title="New game"
                style={{ width: 32, height: 32, borderRadius: 8, background: 'transparent', color: 'var(--ink-secondary)', border: 'none', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', cursor: 'pointer' }}
              >
                <ArrowCounterClockwise size={16} weight="bold" />
              </button>
            )}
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
            {session.status === 'waiting' && !isHost && !isRoomFull && (
              <button
                type="button"
                onClick={async () => {
                  const res = await acceptGameSession(session.id);
                  if (res.ok && res.session) setSession(res.session as GameSessionRecord);
                  else if (res.full && res.can_spectate) {
                    onToast('Room is full — spectating live');
                    void loadSession();
                  } else onToast(res.error || 'Could not join.');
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

            {isSpectator && (
              <div style={{ display: 'flex', justifyContent: 'center' }}>
                <div style={{ display: 'inline-flex', alignItems: 'center', gap: 7, padding: '8px 16px', borderRadius: 999, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', fontSize: 12.5, fontWeight: 700, color: 'var(--ink-secondary)' }}>
                  <span style={{ width: 7, height: 7, borderRadius: '50%', background: session.status === 'active' ? '#EF4444' : 'var(--ink-muted)' }} />
                  {session.status === 'active' ? 'Room full · Spectating live' : 'Match ended · Spectator view'}
                </div>
              </div>
            )}

            {session.status === 'active' && !isAiMode && !isSpectator && (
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

            {session.status === 'finished' && hideEndOverlay && !isSpectator && (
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
      {promoPending && session?.game_type === 'chess' && !isSpectator && (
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
              {!isSpectator && (
                <button
                  type="button"
                  onClick={() => void handleRestart()}
                  style={{ width: '100%', height: 44, borderRadius: 999, background: '#FF4F04', color: '#FFFFFF', fontSize: 14, fontWeight: 750, border: 'none', cursor: 'pointer' }}
                >
                  {isAiMode ? 'Play Again' : 'Rematch'}
                </button>
              )}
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
