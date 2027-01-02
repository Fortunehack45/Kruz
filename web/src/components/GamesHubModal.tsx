import { useEffect, useState } from 'react';
import { ArrowLeft, GameController, Trophy } from '@phosphor-icons/react';
import { createGameSession, fetchGameLeaderboard, fetchMyGames, fetchOpenCampusGames } from '../services/kruzApi';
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

interface GamesHubModalProps {
  campus: string;
  conversationId?: string | null;
  opponentId?: string | null;
  onOpenGame: (sessionId: string) => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}

/**
 * Full-screen standalone Kruz Games Hub page (NOT a floating modal/sheet).
 */
export function GamesHubModal({ campus, conversationId, opponentId, onOpenGame, onClose, onToast }: GamesHubModalProps) {
  const [tab, setTab] = useState<'play' | 'open' | 'board'>('play');
  const [boardGame, setBoardGame] = useState<KruzGameType>('chess');
  const [myGames, setMyGames] = useState<Record<string, any>[]>([]);
  const [openGames, setOpenGames] = useState<Record<string, any>[]>([]);
  const [leaders, setLeaders] = useState<Record<string, any>[]>([]);
  const [busyType, setBusyType] = useState<string | null>(null);

  useEffect(() => {
    void fetchMyGames().then(setMyGames);
    void fetchOpenCampusGames(undefined, campus).then(setOpenGames);
  }, [campus]);

  useEffect(() => {
    if (tab === 'board') {
      void fetchGameLeaderboard(boardGame, campus).then(setLeaders);
    }
  }, [tab, boardGame, campus]);

  const handleCreate = async (type: KruzGameType) => {
    if (busyType) return;
    setBusyType(type);
    const res = await createGameSession({
      gameType: type,
      conversationId: conversationId ?? null,
      guestId: opponentId ?? null,
      initialBoard: initialBoardFor(type),
    });
    setBusyType(null);
    if (!res.ok || !res.session?.id) {
      onToast(res.error || 'Could not start game.');
      return;
    }
    onOpenGame(String(res.session.id));
  };

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 270, background: 'var(--bg-canvas)', color: 'var(--ink-primary)', display: 'flex', flexDirection: 'column', overflowY: 'auto' }}>
      {/* Standalone sticky top bar */}
      <header style={{ position: 'sticky', top: 0, zIndex: 10, background: 'var(--bg-canvas)', borderBottom: '1px solid var(--border-hairline)', paddingTop: 'var(--safe-top)' }}>
        <div style={{ maxWidth: 640, margin: '0 auto', height: 56, padding: '0 14px', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <button type="button" onClick={onClose} aria-label="Back" style={{ width: 38, height: 38, borderRadius: '50%', background: 'transparent', color: 'var(--ink-primary)', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}>
              <ArrowLeft size={20} weight="bold" />
            </button>
            <div>
              <div style={{ fontSize: 18, fontWeight: 900, lineHeight: 1.1 }}>Campus Games</div>
              <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>
                {conversationId ? 'Send a live invite to chat' : `Multiplayer · ${campus}`}
              </div>
            </div>
          </div>
          <GameController size={22} weight="fill" color="#FF4F04" />
        </div>
      </header>

      <main style={{ flex: 1, width: '100%', maxWidth: 640, margin: '0 auto', padding: '16px 16px calc(36px + var(--safe-bottom))' }}>
        <div style={{ display: 'flex', gap: 6, background: 'var(--bg-subtle)', padding: 4, borderRadius: 999, marginBottom: 18 }}>
          {(['play', 'open', 'board'] as const).map((id) => (
            <button
              key={id}
              type="button"
              onClick={() => setTab(id)}
              style={{ flex: 1, height: 34, borderRadius: 999, fontSize: 12.5, fontWeight: 800, background: tab === id ? '#FF4F04' : 'transparent', color: tab === id ? '#FFFFFF' : 'var(--ink-secondary)', border: 'none', cursor: 'pointer' }}
            >
              {id === 'play' ? 'Play' : id === 'open' ? `Open (${openGames.length})` : 'Leaderboard'}
            </button>
          ))}
        </div>

        {tab === 'play' && (
          <>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              {KRUZ_GAMES.map((g) => (
                <div
                  key={g.id}
                  style={{
                    textAlign: 'left',
                    padding: 16,
                    borderRadius: 18,
                    background: 'var(--bg-card)',
                    border: '1px solid var(--border-hairline)',
                    color: 'var(--ink-primary)',
                    display: 'flex',
                    flexDirection: 'column',
                    gap: 10,
                  }}
                >
                  <div>
                    <span style={{ display: 'inline-block', width: 10, height: 10, borderRadius: '50%', background: g.accent, marginBottom: 8 }} />
                    <div style={{ fontSize: 16, fontWeight: 800 }}>{g.label}</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2 }}>{busyType === g.id ? 'Starting…' : g.tagline}</div>
                  </div>
                  <div style={{ display: 'flex', gap: 6, marginTop: 'auto' }}>
                    <button
                      type="button"
                      disabled={Boolean(busyType)}
                      onClick={() => void handleCreate(g.id)}
                      style={{ flex: 1, height: 32, borderRadius: 999, background: '#FF4F04', color: '#FFFFFF', fontSize: 11.5, fontWeight: 800, border: 'none', cursor: busyType ? 'wait' : 'pointer' }}
                    >
                      Play Live
                    </button>
                    <button
                      type="button"
                      onClick={() => onOpenGame(`ai:${g.id}`)}
                      style={{ height: 32, padding: '0 10px', borderRadius: 999, background: 'var(--bg-subtle)', color: 'var(--ink-primary)', fontSize: 11.5, fontWeight: 800, border: '1px solid var(--border-hairline)', cursor: 'pointer' }}
                    >
                      vs AI
                    </button>
                  </div>
                </div>
              ))}
            </div>

            {myGames.length > 0 && (
              <div style={{ marginTop: 22 }}>
                <div style={{ fontSize: 12.5, fontWeight: 800, color: 'var(--ink-muted)', marginBottom: 10 }}>YOUR GAMES</div>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  {myGames.slice(0, 12).map((gm) => (
                    <button
                      key={String(gm.id)}
                      type="button"
                      onClick={() => onOpenGame(String(gm.id))}
                      style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '12px 14px', borderRadius: 14, background: 'var(--bg-card)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', cursor: 'pointer', textAlign: 'left' }}
                    >
                      <div>
                        <div style={{ fontSize: 14, fontWeight: 700 }}>{String(gm.game_type).toUpperCase()} · {String(gm.status)}</div>
                        <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{gm.move_count ?? 0} moves</div>
                      </div>
                      <span style={{ fontSize: 12, fontWeight: 800, color: '#FF4F04' }}>Open</span>
                    </button>
                  ))}
                </div>
              </div>
            )}
          </>
        )}

        {tab === 'open' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            {openGames.length === 0 ? (
              <div style={{ textAlign: 'center', padding: '48px 16px', color: 'var(--ink-muted)', fontSize: 14 }}>
                No open games right now. Start one from Play!
              </div>
            ) : (
              openGames.map((gm) => (
                <div key={String(gm.id)} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '14px 16px', borderRadius: 14, background: 'var(--bg-card)', border: '1px solid var(--border-hairline)' }}>
                  <div>
                    <div style={{ fontSize: 14.5, fontWeight: 800 }}>{String(gm.game_type).toUpperCase()}</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>@{gm.host?.handle || 'student'} · {gm.host?.campus || campus}</div>
                  </div>
                  <button
                    type="button"
                    onClick={() => onOpenGame(String(gm.id))}
                    style={{ height: 34, padding: '0 16px', borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 12.5, fontWeight: 800, border: 'none', cursor: 'pointer' }}
                  >
                    Join
                  </button>
                </div>
              ))
            )}
          </div>
        )}

        {tab === 'board' && (
          <div>
            <div style={{ display: 'flex', gap: 6, overflowX: 'auto', marginBottom: 14 }}>
              {KRUZ_GAMES.map((g) => (
                <button
                  key={g.id}
                  type="button"
                  onClick={() => setBoardGame(g.id)}
                  style={{ flexShrink: 0, height: 32, padding: '0 14px', borderRadius: 999, fontSize: 12, fontWeight: 800, background: boardGame === g.id ? '#FF4F04' : 'var(--bg-subtle)', color: boardGame === g.id ? '#fff' : 'var(--ink-secondary)', border: 'none', cursor: 'pointer' }}
                >
                  {g.label}
                </button>
              ))}
            </div>
            {leaders.length === 0 ? (
              <div style={{ textAlign: 'center', padding: '42px 16px', color: 'var(--ink-muted)', fontSize: 14 }}>
                No ranked games yet. Play a match to claim #1!
              </div>
            ) : (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                {leaders.map((row, idx) => (
                  <div key={String(row.user_id)} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '12px 14px', borderRadius: 14, background: 'var(--bg-card)', border: '1px solid var(--border-hairline)' }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                      <span style={{ width: 24, fontSize: 13.5, fontWeight: 900, color: idx < 3 ? '#FF4F04' : 'var(--ink-muted)' }}>
                        {idx === 0 ? <Trophy size={16} weight="fill" color="#FACC15" /> : `#${idx + 1}`}
                      </span>
                      <div>
                        <div style={{ fontSize: 14, fontWeight: 800 }}>{row.display_name || row.handle}</div>
                        <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{row.wins}W · {row.losses}L · {row.draws}D</div>
                      </div>
                    </div>
                    <span style={{ fontSize: 13.5, fontWeight: 900, color: '#FF4F04' }}>{row.rating ?? 1200}</span>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}
      </main>
    </div>
  );
}
