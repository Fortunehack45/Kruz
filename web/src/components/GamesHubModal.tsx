import { useCallback, useEffect, useMemo, useState } from 'react';
import { ArrowClockwise, ArrowLeft, CheckCircle, Eye, Fire, Globe, MagnifyingGlass, Medal, Trophy, Users, X } from '@phosphor-icons/react';
import {
  acceptGameSession,
  createGameSession,
  fetchGameLeaderboard,
  fetchLiveCampusGames,
  fetchMyGames,
  fetchMyGameStats,
  fetchOpenCampusGames,
  searchProfiles,
} from '../services/kruzApi';
import type { UserProfile } from '../types';
import { createCheckersState } from '../games/checkersEngine';
import { createChessState } from '../games/chessEngine';
import { createConnect4State } from '../games/connect4Engine';
import { createTicTacToeState } from '../games/ticTacToeEngine';
import { KRUZ_GAMES, type KruzGameType } from '../games/types';

function initialBoardFor(type: KruzGameType): Record<string, any> {
  switch (type) {
    case 'chess': return createChessState();
    case 'checkers': return createCheckersState();
    case 'connect4': return createConnect4State();
    default: return createTicTacToeState();
  }
}

const GAME_SUBTITLES: Record<KruzGameType, string> = {
  chess: '8×8 · Full tournament rules & clocks',
  tictactoe: '3×3 · Fast best-of series',
  connect4: '7×6 · Drop four in a row',
  checkers: '8×8 · Forced jumps & kings',
};

const GAME_TAGS: Record<KruzGameType, string> = {
  chess: '3D',
  tictactoe: 'Quick',
  connect4: 'Drop',
  checkers: 'Classic',
};

function isOrgSquare(tier?: string, shape?: string): boolean {
  return String(tier || '').toLowerCase().startsWith('org_') && String(shape || '').toLowerCase() === 'square';
}

function tierBadgeColor(tier?: string): string | null {
  const t = String(tier || '').toLowerCase();
  if (t.startsWith('org_')) return '#EAB308';
  if (t === 'premium' || t === 'verified' || t === 'student_pro' || t === 'pro' || t === 'vip') return '#FF4F04';
  return null;
}

function PlayerAvatar({
  url,
  name,
  tier,
  shape,
  size = 36,
}: {
  url?: string;
  name: string;
  tier?: string;
  shape?: string;
  size?: number;
}) {
  const [err, setErr] = useState(false);
  useEffect(() => { setErr(false); }, [url]);
  const sq = isOrgSquare(tier, shape);
  const initial = (name || 'K').trim().charAt(0).toUpperCase();
  const radius = sq ? Math.round(size * 0.24) : '50%';
  return (
    <span
      style={{
        width: size,
        height: size,
        borderRadius: radius,
        overflow: 'hidden',
        background: 'var(--bg-subtle)',
        border: '1px solid var(--border-hairline)',
        color: 'var(--ink-primary)',
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        fontSize: Math.round(size * 0.38),
        fontWeight: 800,
        flexShrink: 0,
      }}
    >
      {url && !err ? (
        <img
          src={url}
          alt={name}
          onError={() => setErr(true)}
          style={{ width: '100%', height: '100%', objectFit: 'cover' }}
        />
      ) : (
        initial
      )}
    </span>
  );
}

/** Crisp 56×56 inline SVG miniature board preview. */
function MiniGamePreview({ gameId }: { gameId: KruzGameType }) {
  if (gameId === 'chess') {
    return (
      <svg width="56" height="56" viewBox="0 0 56 56" style={{ borderRadius: 12, display: 'block', flexShrink: 0, border: '1px solid rgba(78,49,30,0.5)' }}>
        {[0, 1, 2, 3].map((r) =>
          [0, 1, 2, 3].map((c) => (
            <rect key={`${r}-${c}`} x={c * 14} y={r * 14} width="14" height="14" fill={(r + c) % 2 === 1 ? '#8B5E3C' : '#F0E4CE'} />
          )),
        )}
        <rect x="14" y="28" width="14" height="14" fill="#C9B963" fillOpacity="0.58" />
        <circle cx="21" cy="35.5" r="4.5" fill="#FFFDF7" stroke="#1E1610" strokeWidth="1.25" />
        <path d="M21 29.6 V32 M19.8 30.7 H22.2" stroke="#1E1610" strokeWidth="1.2" strokeLinecap="round" />
        <circle cx="35" cy="21" r="4.5" fill="#181920" stroke="#F0E4CE" strokeWidth="1.15" />
        <circle cx="7" cy="7" r="2.9" fill="#181920" stroke="#F0E4CE" strokeWidth="0.95" />
      </svg>
    );
  }
  if (gameId === 'checkers') {
    return (
      <svg width="56" height="56" viewBox="0 0 56 56" style={{ borderRadius: 12, display: 'block', flexShrink: 0, border: '1px solid rgba(78,49,30,0.5)' }}>
        {[0, 1, 2, 3].map((r) =>
          [0, 1, 2, 3].map((c) => (
            <rect key={`${r}-${c}`} x={c * 14} y={r * 14} width="14" height="14" fill={(r + c) % 2 === 1 ? '#8B5E3C' : '#F0E4CE'} />
          )),
        )}
        <circle cx="21" cy="7" r="4.8" fill="#1D2028" stroke="#E7DCC8" strokeWidth="1.15" />
        <circle cx="49" cy="7" r="4.8" fill="#1D2028" stroke="#E7DCC8" strokeWidth="1.15" />
        <circle cx="7" cy="49" r="4.8" fill="#C83E2B" stroke="#FFF7ED" strokeWidth="1.15" />
        <circle cx="35" cy="49" r="4.8" fill="#C83E2B" stroke="#FFF7ED" strokeWidth="1.15" />
        <circle cx="21" cy="35" r="4.8" fill="#C83E2B" stroke="#FACC15" strokeWidth="1.5" />
      </svg>
    );
  }
  if (gameId === 'connect4') {
    const discs: Record<string, string> = {
      '3-1': '#FF4F04',
      '3-2': '#F59E0B',
      '3-3': '#FF4F04',
      '2-2': '#FF4F04',
      '2-3': '#F59E0B',
      '1-2': '#F59E0B',
    };
    return (
      <svg width="56" height="56" viewBox="0 0 56 56" style={{ borderRadius: 12, display: 'block', flexShrink: 0, background: 'linear-gradient(180deg,#1A365D,#0F2340)', border: '1px solid rgba(147,197,253,0.22)' }}>
        {[0, 1, 2, 3].map((r) =>
          [0, 1, 2, 3, 4].map((c) => (
            <circle key={`${r}-${c}`} cx={7.8 + c * 10.1} cy={12 + r * 10.7} r="3.7" fill={discs[`${r}-${c}`] || '#091426'} />
          )),
        )}
      </svg>
    );
  }
  return (
    <svg width="56" height="56" viewBox="0 0 56 56" style={{ borderRadius: 12, display: 'block', flexShrink: 0, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}>
      <path d="M20.5 9 V47 M35.5 9 V47 M9 20.5 H47 M9 35.5 H47" stroke="var(--ink-muted)" strokeOpacity="0.45" strokeWidth="1.8" strokeLinecap="round" />
      <path d="M11.5 11.5 L17.5 17.5 M17.5 11.5 L11.5 17.5" stroke="#FF4F04" strokeWidth="2.6" strokeLinecap="round" />
      <path d="M25 25 L31 31 M31 25 L25 31" stroke="#FF4F04" strokeWidth="2.6" strokeLinecap="round" />
      <circle cx="41.5" cy="14.2" r="3.6" fill="none" stroke="#EAB308" strokeWidth="2.3" />
      <circle cx="14.2" cy="41.5" r="3.6" fill="none" stroke="#EAB308" strokeWidth="2.3" />
    </svg>
  );
}

interface GamesHubModalProps {
  campus: string;
  currentUserId?: string;
  conversationId?: string | null;
  opponentId?: string | null;
  onOpenGame: (sessionId: string) => void;
  onOpenProfile?: (handle: string) => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}

const RANK_TABS: Array<{ id: 'all' | KruzGameType; label: string }> = [
  { id: 'all', label: 'All' },
  { id: 'chess', label: 'Chess' },
  { id: 'checkers', label: 'Checkers' },
  { id: 'connect4', label: 'Connect 4' },
  { id: 'tictactoe', label: 'Tic-Tac-Toe' },
];

export function GamesHubModal({
  campus,
  currentUserId,
  conversationId,
  opponentId,
  onOpenGame,
  onOpenProfile,
  onClose,
  onToast,
}: GamesHubModalProps) {
  const hasCampus = Boolean(campus && campus !== 'ALL');
  const [tab, setTab] = useState<'play' | 'open' | 'board'>('play');
  const [boardGame, setBoardGame] = useState<'all' | KruzGameType>('all');
  const [boardScope, setBoardScope] = useState<'global' | 'campus'>('global');
  const [openScope, setOpenScope] = useState<'all' | 'campus'>(hasCampus ? 'all' : 'all');
  const [myGames, setMyGames] = useState<Record<string, any>[]>([]);
  const [openGames, setOpenGames] = useState<Record<string, any>[]>([]);
  const [liveGames, setLiveGames] = useState<Record<string, any>[]>([]);
  const [leaders, setLeaders] = useState<Record<string, any>[]>([]);
  const [myStats, setMyStats] = useState<Record<string, any> | null>(null);
  const [loadingLeaders, setLoadingLeaders] = useState(false);
  const [loadingOpen, setLoadingOpen] = useState(false);
  const [busyType, setBusyType] = useState<string | null>(null);
  const [refreshTick, setRefreshTick] = useState(0);
  const [challengePickerGame, setChallengePickerGame] = useState<KruzGameType | null>(null);
  const [inviteQuery, setInviteQuery] = useState('');
  const [inviteResults, setInviteResults] = useState<Array<UserProfile & { isFollowing?: boolean }>>([]);
  const [inviteLoading, setInviteLoading] = useState(false);

  const loadHubData = useCallback(async () => {
    setLoadingOpen(true);
    const scopeCampus = openScope === 'campus' && hasCampus ? campus : undefined;
    const [mg, og, lg, st] = await Promise.all([
      fetchMyGames(),
      fetchOpenCampusGames(undefined, scopeCampus),
      fetchLiveCampusGames(undefined, scopeCampus),
      fetchMyGameStats(),
    ]);
    setMyGames(mg);
    setOpenGames(og);
    setLiveGames(lg);
    setMyStats(st);
    setLoadingOpen(false);
  }, [campus, hasCampus, openScope]);

  const loadLeaderboard = useCallback(async () => {
    setLoadingLeaders(true);
    const campusParam = boardScope === 'campus' && hasCampus ? campus : null;
    const rows = await fetchGameLeaderboard(boardGame, campusParam, 50);
    setLeaders(rows);
    setLoadingLeaders(false);
  }, [boardGame, boardScope, campus, hasCampus]);

  useEffect(() => {
    void loadHubData();
  }, [loadHubData, refreshTick]);

  useEffect(() => {
    if (tab === 'board') {
      void loadLeaderboard();
    }
  }, [tab, loadLeaderboard, refreshTick]);

  useEffect(() => {
    if (!challengePickerGame) return;
    let cancelled = false;
    setInviteLoading(true);
    const t = window.setTimeout(() => {
      void searchProfiles(inviteQuery, 20).then((rows) => {
        if (cancelled) return;
        setInviteResults(rows.filter((u) => !currentUserId || u.id !== currentUserId));
        setInviteLoading(false);
      });
    }, inviteQuery.trim() ? 200 : 0);
    return () => {
      cancelled = true;
      window.clearTimeout(t);
    };
  }, [challengePickerGame, inviteQuery, currentUserId]);

  const openCountByGame = useMemo(() => {
    const map: Record<string, number> = {};
    for (const gm of openGames) {
      const k = String(gm.game_type || '');
      if (k) map[k] = (map[k] || 0) + 1;
    }
    return map;
  }, [openGames]);

  const overall = myStats?.overall || null;

  const handleCreate = async (type: KruzGameType, guestIdOverride?: string | null) => {
    if (busyType) return;
    setBusyType(type);
    const targetGuest = guestIdOverride !== undefined ? guestIdOverride : (opponentId ?? null);
    const res = await createGameSession({
      gameType: type,
      conversationId: conversationId ?? null,
      guestId: targetGuest,
      initialBoard: initialBoardFor(type),
    });
    setBusyType(null);
    if (!res.ok || !res.session?.id) {
      onToast(res.error || 'Could not start game.');
      return;
    }
    setChallengePickerGame(null);
    setInviteQuery('');
    onOpenGame(String(res.session.id));
  };

  const handleJoinOpenGame = async (sessionId: string) => {
    const res = await acceptGameSession(sessionId);
    if (res.ok) {
      onOpenGame(sessionId);
      return;
    }
    if (res.full && res.can_spectate) {
      onToast('Room is full — spectating live');
      onOpenGame(sessionId);
      return;
    }
    onToast(res.error || 'Could not join match.');
  };

  const handleOpenPlayer = (handle?: string) => {
    const clean = String(handle || '').trim();
    if (!clean || !onOpenProfile) return;
    onOpenProfile(clean);
  };

  const podium = leaders.length >= 3 ? [leaders[1], leaders[0], leaders[2]] : [];
  const restLeaders = leaders.length >= 3 ? leaders.slice(3) : leaders;
  const myRow = leaders.find((r) => Boolean(r.is_me) || (currentUserId && String(r.user_id) === currentUserId));

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 270, background: 'var(--bg-canvas)', color: 'var(--ink-primary)', display: 'flex', flexDirection: 'column', overflowY: 'auto' }}>
      <header style={{ position: 'sticky', top: 0, zIndex: 10, background: 'var(--bg-canvas)', borderBottom: '1px solid var(--border-hairline)', paddingTop: 'var(--safe-top)' }}>
        <div style={{ maxWidth: 640, margin: '0 auto', height: 54, padding: '0 10px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
            <button
              type="button"
              onClick={onClose}
              aria-label="Back"
              style={{ width: 38, height: 38, borderRadius: '50%', background: 'transparent', color: 'var(--ink-primary)', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer', flexShrink: 0 }}
            >
              <ArrowLeft size={20} weight="bold" />
            </button>
            <div style={{ minWidth: 0 }}>
              <div style={{ fontSize: 18, fontWeight: 850, letterSpacing: '-0.02em', lineHeight: 1.15 }}>Arena</div>
              <div style={{ fontSize: 12, color: 'var(--ink-muted)', lineHeight: 1.2 }}>
                {conversationId ? 'Send a live challenge' : hasCampus ? `${campus} · Live Multiplayer` : 'Global Campus Multiplayer'}
              </div>
            </div>
          </div>
          <button
            type="button"
            onClick={() => setRefreshTick((t) => t + 1)}
            aria-label="Refresh"
            style={{ width: 36, height: 36, borderRadius: '50%', background: 'transparent', color: 'var(--ink-secondary)', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer', flexShrink: 0 }}
          >
            <ArrowClockwise size={18} weight="bold" />
          </button>
        </div>

        <div style={{ maxWidth: 640, margin: '0 auto', display: 'flex', padding: '0 16px' }}>
          {([
            ['play', 'Play'],
            ['open', openGames.length + liveGames.length > 0 ? `Open (${openGames.length + liveGames.length})` : 'Open'],
            ['board', 'Rankings'],
          ] as const).map(([id, label]) => {
            const active = tab === id;
            return (
              <button
                key={id}
                type="button"
                onClick={() => setTab(id)}
                style={{
                  flex: 1,
                  height: 42,
                  background: 'transparent',
                  border: 'none',
                  borderBottom: active ? '2px solid #FF4F04' : '2px solid transparent',
                  color: active ? 'var(--ink-primary)' : 'var(--ink-muted)',
                  fontSize: 13.5,
                  fontWeight: active ? 750 : 600,
                  whiteSpace: 'nowrap',
                  cursor: 'pointer',
                }}
              >
                {label}
              </button>
            );
          })}
        </div>
      </header>

      <main style={{ flex: 1, width: '100%', maxWidth: 640, margin: '0 auto', paddingBottom: 'calc(44px + var(--safe-bottom))' }}>
        {tab === 'play' && (
          <>
            {overall && Number(overall.games_played || 0) > 0 && (
              <div style={{ padding: '14px 16px 6px' }}>
                <div
                  style={{
                    borderRadius: 14,
                    background: 'var(--bg-subtle)',
                    border: '1px solid var(--border-hairline)',
                    padding: '12px 14px',
                    display: 'grid',
                    gridTemplateColumns: 'repeat(4, minmax(0, 1fr))',
                    gap: 8,
                    textAlign: 'center',
                  }}
                >
                  <div>
                    <div style={{ fontSize: 17, fontWeight: 850, fontVariantNumeric: 'tabular-nums', color: '#FF4F04' }}>
                      {overall.rating ?? 1200}
                    </div>
                    <div style={{ fontSize: 11, color: 'var(--ink-muted)', fontWeight: 600, whiteSpace: 'nowrap' }}>Rating</div>
                  </div>
                  <div>
                    <div style={{ fontSize: 17, fontWeight: 850, fontVariantNumeric: 'tabular-nums' }}>
                      {overall.wins ?? 0}-{overall.losses ?? 0}
                    </div>
                    <div style={{ fontSize: 11, color: 'var(--ink-muted)', fontWeight: 600, whiteSpace: 'nowrap' }}>W-L</div>
                  </div>
                  <div>
                    <div style={{ fontSize: 17, fontWeight: 850, fontVariantNumeric: 'tabular-nums' }}>
                      {overall.win_rate ?? 0}%
                    </div>
                    <div style={{ fontSize: 11, color: 'var(--ink-muted)', fontWeight: 600, whiteSpace: 'nowrap' }}>Win rate</div>
                  </div>
                  <div>
                    <div style={{ fontSize: 17, fontWeight: 850, fontVariantNumeric: 'tabular-nums' }}>
                      {overall.global_rank ? `#${overall.global_rank}` : '—'}
                    </div>
                    <div style={{ fontSize: 11, color: 'var(--ink-muted)', fontWeight: 600, whiteSpace: 'nowrap' }}>Rank</div>
                  </div>
                </div>
              </div>
            )}

            <div style={{ padding: '10px 16px 6px', fontSize: 11.5, fontWeight: 700, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: '0.05em' }}>
              Choose a game
            </div>
            <div>
              {KRUZ_GAMES.map((g) => {
                const liveOpen = openCountByGame[g.id] || 0;
                const myGameStat = myStats?.by_game?.[g.id];
                return (
                  <div
                    key={g.id}
                    style={{
                      display: 'flex',
                      flexDirection: 'column',
                      gap: 12,
                      padding: '14px 16px',
                      borderBottom: '1px solid var(--border-hairline)',
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: 14, minWidth: 0 }}>
                      <MiniGamePreview gameId={g.id} />
                      <div style={{ flex: 1, minWidth: 0 }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'nowrap', minWidth: 0 }}>
                          <span style={{ fontSize: 16, fontWeight: 800, letterSpacing: '-0.015em', color: 'var(--ink-primary)', whiteSpace: 'nowrap' }}>
                            {g.label}
                          </span>
                          <span style={{ fontSize: 10.5, fontWeight: 750, padding: '2px 7px', borderRadius: 6, background: 'var(--bg-subtle)', color: 'var(--ink-secondary)', border: '1px solid var(--border-hairline)', whiteSpace: 'nowrap', flexShrink: 0 }}>
                            {GAME_TAGS[g.id]}
                          </span>
                          {liveOpen > 0 && (
                            <span style={{ fontSize: 10.5, fontWeight: 750, padding: '2px 7px', borderRadius: 6, background: 'rgba(255,79,4,0.12)', color: '#FF4F04', whiteSpace: 'nowrap', flexShrink: 0 }}>
                              {liveOpen} open
                            </span>
                          )}
                        </div>
                        <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', marginTop: 3, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                          {busyType === g.id ? 'Creating match…' : GAME_SUBTITLES[g.id]}
                        </div>
                        {myGameStat && (
                          <div style={{ fontSize: 11.5, color: 'var(--ink-secondary)', marginTop: 3, fontVariantNumeric: 'tabular-nums', whiteSpace: 'nowrap' }}>
                            {myGameStat.rating} ELO · {myGameStat.wins}W {myGameStat.losses}L {myGameStat.draws}D
                          </div>
                        )}
                      </div>
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8, paddingLeft: 70 }}>
                      <button
                        type="button"
                        onClick={() => onOpenGame(`ai:${g.id}`)}
                        style={{
                          flex: 1,
                          height: 35,
                          padding: '0 14px',
                          borderRadius: 999,
                          background: 'transparent',
                          color: 'var(--ink-primary)',
                          fontSize: 12.5,
                          fontWeight: 650,
                          whiteSpace: 'nowrap',
                          border: '1px solid var(--border-hairline)',
                          cursor: 'pointer',
                        }}
                      >
                        Solo vs AI
                      </button>
                      <button
                        type="button"
                        disabled={Boolean(busyType)}
                        onClick={() => {
                          if (conversationId) {
                            void handleCreate(g.id);
                          } else {
                            setInviteQuery('');
                            setChallengePickerGame(g.id);
                          }
                        }}
                        style={{
                          flex: 1.15,
                          height: 35,
                          padding: '0 16px',
                          borderRadius: 999,
                          background: '#FF4F04',
                          color: '#FFFFFF',
                          fontSize: 12.5,
                          fontWeight: 750,
                          whiteSpace: 'nowrap',
                          border: 'none',
                          cursor: busyType ? 'wait' : 'pointer',
                        }}
                      >
                        {conversationId ? 'Invite' : 'Challenge'}
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>

            {myGames.length > 0 && (
              <section style={{ marginTop: 10 }}>
                <div style={{ padding: '14px 16px 6px', fontSize: 11.5, fontWeight: 700, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                  Your matches
                </div>
                {myGames.slice(0, 15).map((gm) => {
                  const gt = String(gm.game_type) as KruzGameType;
                  const meta = KRUZ_GAMES.find((x) => x.id === gt);
                  const isHost = currentUserId ? String(gm.host_id) === currentUserId : true;
                  const opp = isHost ? gm.guest : gm.host;
                  const oppLabel = opp?.display_name || (opp?.handle ? `@${opp.handle}` : gm.status === 'waiting' ? 'Open lobby' : 'Opponent');
                  const myTurn = gm.status === 'active' && currentUserId && String(gm.current_turn_user_id) === currentUserId;
                  const won = gm.status === 'finished' && currentUserId && String(gm.winner_id) === currentUserId;
                  const draw = gm.status === 'finished' && !gm.winner_id;
                  return (
                    <button
                      key={String(gm.id)}
                      type="button"
                      onClick={() => onOpenGame(String(gm.id))}
                      style={{
                        width: '100%',
                        display: 'flex',
                        justifyContent: 'space-between',
                        alignItems: 'center',
                        gap: 12,
                        padding: '12px 16px',
                        background: 'transparent',
                        border: 'none',
                        borderBottom: '1px solid var(--border-hairline)',
                        color: 'var(--ink-primary)',
                        cursor: 'pointer',
                        textAlign: 'left',
                      }}
                    >
                      <div style={{ display: 'flex', alignItems: 'center', gap: 11, minWidth: 0 }}>
                        <PlayerAvatar url={opp?.avatar_url} name={oppLabel} tier={opp?.account_tier} shape={opp?.avatar_shape} size={36} />
                        <div style={{ minWidth: 0 }}>
                          <div style={{ fontSize: 14.5, fontWeight: 750, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                            {meta?.label || gt.toUpperCase()} vs {oppLabel}
                          </div>
                          <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 1 }}>
                            {gm.status === 'finished'
                              ? won ? 'Victory' : draw ? 'Draw' : 'Defeat'
                              : gm.status === 'waiting'
                                ? 'Waiting for opponent'
                                : myTurn ? 'Your turn' : 'Opponent’s turn'}{' '}
                            · {gm.move_count ?? 0} moves
                          </div>
                        </div>
                      </div>
                      <span
                        style={{
                          fontSize: 12,
                          fontWeight: 750,
                          padding: '5px 11px',
                          borderRadius: 999,
                          flexShrink: 0,
                          background: myTurn ? 'rgba(255,79,4,0.12)' : 'var(--bg-subtle)',
                          color: myTurn ? '#FF4F04' : 'var(--ink-secondary)',
                        }}
                      >
                        {gm.status === 'finished' ? 'Review' : myTurn ? 'Play' : 'View'}
                      </span>
                    </button>
                  );
                })}
              </section>
            )}
          </>
        )}

        {tab === 'open' && (
          <div>
            {hasCampus && (
              <div style={{ display: 'flex', gap: 8, padding: '12px 16px', borderBottom: '1px solid var(--border-hairline)' }}>
                {([
                  ['all', 'All Campuses'],
                  ['campus', campus],
                ] as const).map(([id, label]) => {
                  const active = openScope === id;
                  return (
                    <button
                      key={id}
                      type="button"
                      onClick={() => setOpenScope(id)}
                      style={{
                        height: 30,
                        padding: '0 13px',
                        borderRadius: 999,
                        fontSize: 12.5,
                        fontWeight: active ? 700 : 600,
                        background: active ? 'var(--ink-primary)' : 'transparent',
                        color: active ? 'var(--bg-canvas)' : 'var(--ink-secondary)',
                        border: active ? '1px solid transparent' : '1px solid var(--border-hairline)',
                        cursor: 'pointer',
                      }}
                    >
                      {label}
                    </button>
                  );
                })}
              </div>
            )}
            {loadingOpen && openGames.length === 0 && liveGames.length === 0 ? (
              <div style={{ textAlign: 'center', padding: '56px 24px', color: 'var(--ink-muted)', fontSize: 14 }}>
                Finding open & live matches…
              </div>
            ) : (
              <>
                <div style={{ padding: '12px 16px 6px', fontSize: 11.5, fontWeight: 700, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                  Open lobbies
                </div>
                {openGames.length === 0 ? (
                  <div style={{ textAlign: 'center', padding: '26px 24px', color: 'var(--ink-muted)', fontSize: 13.5, borderBottom: '1px solid var(--border-hairline)' }}>
                    No open matches {openScope === 'campus' && hasCampus ? `in ${campus}` : 'right now'}. Start one from Play!
                  </div>
                ) : (
                  openGames.map((gm) => {
                    const gt = String(gm.game_type) as KruzGameType;
                    const meta = KRUZ_GAMES.find((x) => x.id === gt);
                    return (
                      <div
                        key={String(gm.id)}
                        style={{
                          display: 'flex',
                          justifyContent: 'space-between',
                          alignItems: 'center',
                          gap: 12,
                          padding: '14px 16px',
                          borderBottom: '1px solid var(--border-hairline)',
                        }}
                      >
                        <div style={{ display: 'flex', alignItems: 'center', gap: 12, minWidth: 0 }}>
                          <MiniGamePreview gameId={gt} />
                          <div style={{ minWidth: 0 }}>
                            <div style={{ fontSize: 14.5, fontWeight: 750, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                              {meta?.label || gt.toUpperCase()}
                            </div>
                            <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', marginTop: 1, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                              @{gm.host?.handle || 'student'} · {gm.host?.campus || campus}
                            </div>
                          </div>
                        </div>
                        <button
                          type="button"
                          onClick={() => void handleJoinOpenGame(String(gm.id))}
                          style={{ height: 33, padding: '0 16px', borderRadius: 999, background: '#FF4F04', color: '#FFFFFF', fontSize: 12.5, fontWeight: 750, whiteSpace: 'nowrap', border: 'none', cursor: 'pointer', flexShrink: 0 }}
                        >
                          Join
                        </button>
                      </div>
                    );
                  })
                )}

                {liveGames.length > 0 && (
                  <>
                    <div style={{ padding: '18px 16px 6px', fontSize: 11.5, fontWeight: 700, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: '0.05em', display: 'flex', alignItems: 'center', gap: 6 }}>
                      <span style={{ width: 7, height: 7, borderRadius: '50%', background: '#EF4444' }} />
                      Live matches · Spectate
                    </div>
                    {liveGames.map((gm) => {
                      const gt = String(gm.game_type) as KruzGameType;
                      const meta = KRUZ_GAMES.find((x) => x.id === gt);
                      const hostLabel = gm.host?.display_name || (gm.host?.handle ? `@${gm.host.handle}` : 'Host');
                      const guestLabel = gm.guest?.display_name || (gm.guest?.handle ? `@${gm.guest.handle}` : 'Guest');
                      return (
                        <div
                          key={`live-${String(gm.id)}`}
                          style={{
                            display: 'flex',
                            justifyContent: 'space-between',
                            alignItems: 'center',
                            gap: 12,
                            padding: '14px 16px',
                            borderBottom: '1px solid var(--border-hairline)',
                          }}
                        >
                          <div style={{ display: 'flex', alignItems: 'center', gap: 12, minWidth: 0 }}>
                            <MiniGamePreview gameId={gt} />
                            <div style={{ minWidth: 0 }}>
                              <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                                <span style={{ fontSize: 14.5, fontWeight: 750, whiteSpace: 'nowrap' }}>{meta?.label || gt.toUpperCase()}</span>
                                <span style={{ fontSize: 10, fontWeight: 750, padding: '2px 6px', borderRadius: 6, background: 'var(--bg-subtle)', color: 'var(--ink-secondary)', border: '1px solid var(--border-hairline)', whiteSpace: 'nowrap' }}>
                                  Full
                                </span>
                              </div>
                              <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                                {hostLabel} vs {guestLabel} · Move {gm.move_count ?? 0}
                              </div>
                            </div>
                          </div>
                          <button
                            type="button"
                            onClick={() => onOpenGame(String(gm.id))}
                            style={{ height: 33, padding: '0 13px', borderRadius: 999, background: 'transparent', color: 'var(--ink-primary)', fontSize: 12.5, fontWeight: 700, whiteSpace: 'nowrap', border: '1px solid var(--border-hairline)', display: 'inline-flex', alignItems: 'center', gap: 5, cursor: 'pointer', flexShrink: 0 }}
                          >
                            <Eye size={14} weight="bold" />
                            Spectate
                          </button>
                        </div>
                      );
                    })}
                  </>
                )}
              </>
            )}
          </div>
        )}

        {tab === 'board' && (
          <div>
            {/* Scope + game selectors */}
            <div style={{ padding: '12px 16px 10px', borderBottom: '1px solid var(--border-hairline)', display: 'flex', flexDirection: 'column', gap: 10 }}>
              {hasCampus && (
                <div style={{ display: 'inline-flex', padding: 3, borderRadius: 999, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', alignSelf: 'flex-start' }}>
                  <button
                    type="button"
                    onClick={() => setBoardScope('global')}
                    style={{
                      height: 28,
                      padding: '0 13px',
                      borderRadius: 999,
                      border: 'none',
                      display: 'inline-flex',
                      alignItems: 'center',
                      gap: 5,
                      fontSize: 12,
                      fontWeight: 700,
                      background: boardScope === 'global' ? 'var(--bg-canvas)' : 'transparent',
                      color: boardScope === 'global' ? 'var(--ink-primary)' : 'var(--ink-muted)',
                      cursor: 'pointer',
                    }}
                  >
                    <Globe size={13} weight="bold" /> Global
                  </button>
                  <button
                    type="button"
                    onClick={() => setBoardScope('campus')}
                    style={{
                      height: 28,
                      padding: '0 13px',
                      borderRadius: 999,
                      border: 'none',
                      fontSize: 12,
                      fontWeight: 700,
                      background: boardScope === 'campus' ? 'var(--bg-canvas)' : 'transparent',
                      color: boardScope === 'campus' ? 'var(--ink-primary)' : 'var(--ink-muted)',
                      cursor: 'pointer',
                    }}
                  >
                    {campus}
                  </button>
                </div>
              )}

              <div style={{ display: 'flex', gap: 6, overflowX: 'auto', paddingBottom: 2 }}>
                {RANK_TABS.map((g) => {
                  const active = boardGame === g.id;
                  return (
                    <button
                      key={g.id}
                      type="button"
                      onClick={() => setBoardGame(g.id)}
                      style={{
                        flexShrink: 0,
                        height: 30,
                        padding: '0 13px',
                        borderRadius: 999,
                        fontSize: 12.5,
                        fontWeight: active ? 750 : 600,
                        background: active ? 'var(--ink-primary)' : 'transparent',
                        color: active ? 'var(--bg-canvas)' : 'var(--ink-secondary)',
                        border: active ? '1px solid transparent' : '1px solid var(--border-hairline)',
                        cursor: 'pointer',
                      }}
                    >
                      {g.label}
                    </button>
                  );
                })}
              </div>
            </div>

            {loadingLeaders ? (
              <div style={{ textAlign: 'center', padding: '56px 24px', color: 'var(--ink-muted)', fontSize: 14 }}>
                Loading rankings…
              </div>
            ) : leaders.length === 0 ? (
              <div style={{ textAlign: 'center', padding: '56px 24px', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 10 }}>
                <Trophy size={32} color="var(--ink-muted)" weight="duotone" />
                <div style={{ fontSize: 15, fontWeight: 750 }}>No ranked matches yet</div>
                <div style={{ fontSize: 13, color: 'var(--ink-muted)', maxWidth: 260 }}>
                  {boardScope === 'campus' && hasCampus
                    ? `No ${boardGame === 'all' ? 'arena' : boardGame} matches recorded in ${campus} yet.`
                    : 'Finish a multiplayer match to claim the top spot.'}
                </div>
                {boardScope === 'campus' && (
                  <button
                    type="button"
                    onClick={() => setBoardScope('global')}
                    style={{ marginTop: 4, height: 32, padding: '0 16px', borderRadius: 999, background: '#FF4F04', color: '#FFFFFF', border: 'none', fontSize: 12.5, fontWeight: 700, cursor: 'pointer' }}
                  >
                    View Global Rankings
                  </button>
                )}
              </div>
            ) : (
              <div>
                {/* Clean Editorial Top-3 Podium */}
                {podium.length === 3 && (
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1.12fr 1fr', alignItems: 'end', gap: 8, padding: '18px 14px 16px', borderBottom: '1px solid var(--border-hairline)', background: 'var(--bg-subtle)' }}>
                    {podium.map((row, idx) => {
                      const rank = idx === 1 ? 1 : idx === 0 ? 2 : 3;
                      const accent = rank === 1 ? '#F59E0B' : rank === 2 ? '#94A3B8' : '#B45309';
                      const badgeCol = tierBadgeColor(row.account_tier);
                      return (
                        <button
                          key={String(row.user_id)}
                          type="button"
                          onClick={() => handleOpenPlayer(row.handle)}
                          style={{
                            border: rank === 1 ? '1px solid rgba(245,158,11,0.45)' : '1px solid var(--border-hairline)',
                            background: 'var(--bg-card)',
                            borderRadius: 14,
                            padding: rank === 1 ? '14px 8px' : '11px 6px',
                            display: 'flex',
                            flexDirection: 'column',
                            alignItems: 'center',
                            gap: 5,
                            cursor: onOpenProfile ? 'pointer' : 'default',
                            color: 'var(--ink-primary)',
                          }}
                        >
                          <span style={{ display: 'inline-flex', alignItems: 'center', gap: 3, fontSize: 11, fontWeight: 850, color: accent }}>
                            <Medal size={13} weight="fill" /> #{rank}
                          </span>
                          <PlayerAvatar url={row.avatar_url} name={row.display_name || row.handle} tier={row.account_tier} shape={row.avatar_shape} size={rank === 1 ? 52 : 42} />
                          <div style={{ display: 'flex', alignItems: 'center', gap: 3, maxWidth: '100%' }}>
                            <span style={{ fontSize: 12.5, fontWeight: 800, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                              {row.display_name || row.handle}
                            </span>
                            {badgeCol && <CheckCircle size={12} weight="fill" color={badgeCol} style={{ flexShrink: 0 }} />}
                          </div>
                          <div style={{ fontSize: 15, fontWeight: 850, fontVariantNumeric: 'tabular-nums', color: rank === 1 ? '#FF4F04' : 'var(--ink-primary)' }}>
                            {row.rating ?? 1200}
                          </div>
                          <div style={{ fontSize: 10.5, color: 'var(--ink-muted)', fontVariantNumeric: 'tabular-nums' }}>
                            {row.wins}W · {row.losses}L
                          </div>
                        </button>
                      );
                    })}
                  </div>
                )}

                {/* Highlighted "Your Rank" banner */}
                {myRow && (
                  <div style={{ padding: '10px 16px', background: 'rgba(255,79,4,0.08)', borderBottom: '1px solid rgba(255,79,4,0.22)', display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12.5 }}>
                    <span style={{ fontWeight: 750, color: '#FF4F04' }}>Your rank: #{myRow.rank}</span>
                    <span style={{ fontWeight: 750, fontVariantNumeric: 'tabular-nums' }}>{myRow.rating} ELO · {myRow.win_rate}% win</span>
                  </div>
                )}

                {/* Full Ranked List */}
                {restLeaders.map((row) => {
                  const isMe = Boolean(row.is_me) || (currentUserId && String(row.user_id) === currentUserId);
                  const badgeCol = tierBadgeColor(row.account_tier);
                  const rNum = Number(row.rank || 0);
                  const streak = Number(row.streak || 0);
                  return (
                    <button
                      key={String(row.user_id)}
                      type="button"
                      onClick={() => handleOpenPlayer(row.handle)}
                      style={{
                        width: '100%',
                        display: 'flex',
                        justifyContent: 'space-between',
                        alignItems: 'center',
                        gap: 10,
                        padding: '12px 16px',
                        background: isMe ? 'rgba(255,79,4,0.06)' : 'transparent',
                        border: 'none',
                        borderBottom: '1px solid var(--border-hairline)',
                        color: 'var(--ink-primary)',
                        cursor: onOpenProfile ? 'pointer' : 'default',
                        textAlign: 'left',
                      }}
                    >
                      <div style={{ display: 'flex', alignItems: 'center', gap: 11, minWidth: 0, flex: 1 }}>
                        <span style={{ width: 24, fontSize: 13.5, fontWeight: 800, fontVariantNumeric: 'tabular-nums', color: rNum === 1 ? '#FF4F04' : 'var(--ink-muted)', flexShrink: 0 }}>
                          {rNum}
                        </span>
                        <PlayerAvatar url={row.avatar_url} name={row.display_name || row.handle} tier={row.account_tier} shape={row.avatar_shape} size={38} />
                        <div style={{ minWidth: 0, flex: 1 }}>
                          <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                            <span style={{ fontSize: 14.5, fontWeight: 750, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                              {row.display_name || row.handle}
                            </span>
                            {badgeCol && <CheckCircle size={13} weight="fill" color={badgeCol} style={{ flexShrink: 0 }} />}
                            {isMe && (
                              <span style={{ fontSize: 10, fontWeight: 750, padding: '1px 6px', borderRadius: 999, background: 'rgba(255,79,4,0.14)', color: '#FF4F04' }}>
                                You
                              </span>
                            )}
                          </div>
                          <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 1, display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
                            <span>@{row.handle}</span>
                            {row.campus && row.campus !== 'ALL' && <span>· {row.campus}</span>}
                            <span>· {row.wins}W {row.losses}L {row.draws}D ({row.win_rate}%)</span>
                            {streak >= 2 && (
                              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 2, color: '#FF4F04', fontWeight: 750 }}>
                                <Fire size={11} weight="fill" /> {streak}
                              </span>
                            )}
                          </div>
                        </div>
                      </div>
                      <div style={{ textAlign: 'right', flexShrink: 0 }}>
                        <div style={{ fontSize: 15, fontWeight: 850, fontVariantNumeric: 'tabular-nums', color: 'var(--ink-primary)' }}>
                          {row.rating ?? 1200}
                        </div>
                        <div style={{ fontSize: 10.5, color: 'var(--ink-muted)', fontWeight: 600 }}>ELO</div>
                      </div>
                    </button>
                  );
                })}
              </div>
            )}
          </div>
        )}
      </main>

      {challengePickerGame && (
        <div
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 290,
            background: 'rgba(8,8,12,0.62)',
            backdropFilter: 'blur(4px)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            padding: 16,
          }}
          onClick={() => setChallengePickerGame(null)}
        >
          <div
            onClick={(e) => e.stopPropagation()}
            style={{
              width: '100%',
              maxWidth: 440,
              maxHeight: '82vh',
              background: 'var(--bg-canvas)',
              border: '1px solid var(--border-hairline)',
              borderRadius: 20,
              display: 'flex',
              flexDirection: 'column',
              overflow: 'hidden',
              boxShadow: '0 24px 60px rgba(0,0,0,0.48)',
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '14px 16px', borderBottom: '1px solid var(--border-hairline)' }}>
              <div style={{ fontSize: 16, fontWeight: 800 }}>
                Challenge · {KRUZ_GAMES.find((x) => x.id === challengePickerGame)?.label || 'Game'}
              </div>
              <button
                type="button"
                aria-label="Close"
                onClick={() => setChallengePickerGame(null)}
                style={{ width: 32, height: 32, borderRadius: '50%', background: 'var(--bg-subtle)', border: 'none', color: 'var(--ink-primary)', display: 'flex', alignItems: 'center', justifyContent: 'center', cursor: 'pointer' }}
              >
                <X size={16} weight="bold" />
              </button>
            </div>

            <div style={{ padding: 14, borderBottom: '1px solid var(--border-hairline)', display: 'flex', flexDirection: 'column', gap: 12 }}>
              <button
                type="button"
                disabled={Boolean(busyType)}
                onClick={() => void handleCreate(challengePickerGame, null)}
                style={{
                  width: '100%',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  gap: 12,
                  padding: '12px 14px',
                  borderRadius: 14,
                  background: 'rgba(255,79,4,0.1)',
                  border: '1px solid rgba(255,79,4,0.3)',
                  color: 'var(--ink-primary)',
                  cursor: busyType ? 'wait' : 'pointer',
                  textAlign: 'left',
                }}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 11, minWidth: 0 }}>
                  <span style={{ width: 38, height: 38, borderRadius: '50%', background: '#FF4F04', color: '#FFFFFF', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                    <Users size={18} weight="bold" />
                  </span>
                  <div style={{ minWidth: 0 }}>
                    <div style={{ fontSize: 14, fontWeight: 800 }}>Open Lobby</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Post an open table anyone can join</div>
                  </div>
                </div>
                <span style={{ fontSize: 12, fontWeight: 750, color: '#FF4F04', whiteSpace: 'nowrap', flexShrink: 0 }}>
                  {busyType === challengePickerGame ? 'Creating…' : 'Create'}
                </span>
              </button>

              <div style={{ display: 'flex', alignItems: 'center', gap: 8, height: 42, padding: '0 14px', borderRadius: 999, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}>
                <MagnifyingGlass size={16} color="var(--ink-muted)" />
                <input
                  type="text"
                  value={inviteQuery}
                  onChange={(e) => setInviteQuery(e.target.value)}
                  placeholder="Search anyone on Kruz by name or @handle…"
                  autoFocus
                  style={{ flex: 1, background: 'transparent', border: 'none', outline: 'none', color: 'var(--ink-primary)', fontSize: 13.5 }}
                />
              </div>
            </div>

            <div style={{ flex: 1, overflowY: 'auto', padding: '6px 0' }}>
              {inviteLoading ? (
                <div style={{ textAlign: 'center', padding: '32px 16px', color: 'var(--ink-muted)', fontSize: 13.5 }}>
                  Searching players…
                </div>
              ) : inviteResults.length === 0 ? (
                <div style={{ textAlign: 'center', padding: '32px 16px', color: 'var(--ink-muted)', fontSize: 13.5 }}>
                  No players found. Try another handle or create an Open Lobby.
                </div>
              ) : (
                inviteResults.map((u) => (
                  <div
                    key={u.id}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      gap: 10,
                      padding: '10px 16px',
                      borderBottom: '1px solid var(--border-hairline)',
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
                      <PlayerAvatar url={u.avatarUrl} name={u.name || u.handle} tier={u.subscriptionTier} shape={u.avatarShape} size={38} />
                      <div style={{ minWidth: 0 }}>
                        <div style={{ fontSize: 14, fontWeight: 750, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                          {u.name || u.handle}
                        </div>
                        <div style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                          @{u.handle}{u.campus && u.campus !== 'ALL' ? ` · ${u.campus}` : ''}
                        </div>
                      </div>
                    </div>
                    <button
                      type="button"
                      disabled={Boolean(busyType)}
                      onClick={() => void handleCreate(challengePickerGame, u.id)}
                      style={{ height: 32, padding: '0 14px', borderRadius: 999, background: '#FF4F04', color: '#FFFFFF', fontSize: 12, fontWeight: 750, whiteSpace: 'nowrap', border: 'none', cursor: busyType ? 'wait' : 'pointer', flexShrink: 0 }}
                    >
                      Invite
                    </button>
                  </div>
                ))
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
