import { useEffect, useState } from 'react';
import { ArrowLeft } from '@phosphor-icons/react';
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

const GAME_SUBTITLES: Record<KruzGameType, string> = {
  chess: '8×8 · Full tournament rules',
  tictactoe: '3×3 · Quick rounds',
  connect4: '7×6 · Drop four in a row',
  checkers: '8×8 · Forced jumps & kings',
};

/** Crisp 52×52 inline SVG miniature board preview (replaces raw Unicode glyphs). */
function MiniGamePreview({ gameId }: { gameId: KruzGameType }) {
  if (gameId === 'chess') {
    return (
      <svg width="52" height="52" viewBox="0 0 52 52" style={{ borderRadius: 10, display: 'block', flexShrink: 0, border: '1px solid rgba(78,49,30,0.45)' }}>
        {[0, 1, 2, 3].map((r) =>
          [0, 1, 2, 3].map((c) => (
            <rect
              key={`${r}-${c}`}
              x={c * 13}
              y={r * 13}
              width="13"
              height="13"
              fill={(r + c) % 2 === 1 ? '#8B5E3C' : '#F0E4CE'}
            />
          )),
        )}
        <rect x="13" y="26" width="13" height="13" fill="#C9B963" fillOpacity="0.55" />
        {/* White king silhouette */}
        <circle cx="19.5" cy="33" r="4.1" fill="#FFFDF7" stroke="#1E1610" strokeWidth="1.2" />
        <path d="M19.5 27.6 V29.8 M18.3 28.6 H20.7" stroke="#1E1610" strokeWidth="1.15" strokeLinecap="round" />
        {/* Black knight/pawn silhouette */}
        <circle cx="32.5" cy="19.5" r="4.1" fill="#181920" stroke="#F0E4CE" strokeWidth="1.1" />
        <circle cx="6.5" cy="6.5" r="2.6" fill="#181920" stroke="#F0E4CE" strokeWidth="0.9" />
      </svg>
    );
  }
  if (gameId === 'checkers') {
    return (
      <svg width="52" height="52" viewBox="0 0 52 52" style={{ borderRadius: 10, display: 'block', flexShrink: 0, border: '1px solid rgba(78,49,30,0.45)' }}>
        {[0, 1, 2, 3].map((r) =>
          [0, 1, 2, 3].map((c) => (
            <rect
              key={`${r}-${c}`}
              x={c * 13}
              y={r * 13}
              width="13"
              height="13"
              fill={(r + c) % 2 === 1 ? '#8B5E3C' : '#F0E4CE'}
            />
          )),
        )}
        <circle cx="19.5" cy="6.5" r="4.4" fill="#1D2028" stroke="#E7DCC8" strokeWidth="1.1" />
        <circle cx="45.5" cy="6.5" r="4.4" fill="#1D2028" stroke="#E7DCC8" strokeWidth="1.1" />
        <circle cx="6.5" cy="45.5" r="4.4" fill="#C83E2B" stroke="#FFF7ED" strokeWidth="1.1" />
        <circle cx="32.5" cy="45.5" r="4.4" fill="#C83E2B" stroke="#FFF7ED" strokeWidth="1.1" />
        <circle cx="19.5" cy="32.5" r="4.4" fill="#C83E2B" stroke="#FACC15" strokeWidth="1.4" />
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
      <svg width="52" height="52" viewBox="0 0 52 52" style={{ borderRadius: 10, display: 'block', flexShrink: 0, background: '#142B4D', border: '1px solid rgba(147,197,253,0.18)' }}>
        {[0, 1, 2, 3].map((r) =>
          [0, 1, 2, 3, 4].map((c) => {
            const fill = discs[`${r}-${c}`] || '#091426';
            return <circle key={`${r}-${c}`} cx={7.2 + c * 9.4} cy={11 + r * 10} r="3.45" fill={fill} />;
          }),
        )}
      </svg>
    );
  }
  return (
    <svg width="52" height="52" viewBox="0 0 52 52" style={{ borderRadius: 10, display: 'block', flexShrink: 0, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}>
      <path d="M19 8 V44 M33 8 V44 M8 19 H44 M8 33 H44" stroke="var(--ink-muted)" strokeOpacity="0.45" strokeWidth="1.6" strokeLinecap="round" />
      <path d="M10.5 10.5 L16 16 M16 10.5 L10.5 16" stroke="#FF4F04" strokeWidth="2.4" strokeLinecap="round" />
      <path d="M23.5 23.5 L28.5 28.5 M28.5 23.5 L23.5 28.5" stroke="#FF4F04" strokeWidth="2.4" strokeLinecap="round" />
      <circle cx="38.5" cy="13.2" r="3.4" fill="none" stroke="#EAB308" strokeWidth="2.2" />
      <circle cx="13.2" cy="38.5" r="3.4" fill="none" stroke="#EAB308" strokeWidth="2.2" />
    </svg>
  );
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
 * Full-screen standalone Kruz Games page — clean editorial Kruz × Lichess aesthetic.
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
      {/* Clean editorial header */}
      <header style={{ position: 'sticky', top: 0, zIndex: 10, background: 'var(--bg-canvas)', borderBottom: '1px solid var(--border-hairline)', paddingTop: 'var(--safe-top)' }}>
        <div style={{ maxWidth: 640, margin: '0 auto', height: 52, padding: '0 10px', display: 'flex', alignItems: 'center', gap: 8 }}>
          <button
            type="button"
            onClick={onClose}
            aria-label="Back"
            style={{ width: 38, height: 38, borderRadius: '50%', background: 'transparent', color: 'var(--ink-primary)', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}
          >
            <ArrowLeft size={20} weight="bold" />
          </button>
          <div style={{ minWidth: 0 }}>
            <div style={{ fontSize: 18, fontWeight: 800, letterSpacing: '-0.02em', lineHeight: 1.15 }}>Games</div>
            <div style={{ fontSize: 12, color: 'var(--ink-muted)', lineHeight: 1.2 }}>
              {conversationId ? 'Send a live challenge' : campus}
            </div>
          </div>
        </div>

        {/* Clean Kruz underlined tab bar */}
        <div style={{ maxWidth: 640, margin: '0 auto', display: 'flex', borderTop: 'none', padding: '0 16px' }}>
          {([
            ['play', 'Play'],
            ['open', openGames.length > 0 ? `Open (${openGames.length})` : 'Open'],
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
                  fontWeight: active ? 700 : 600,
                  cursor: 'pointer',
                  transition: 'color 120ms ease',
                }}
              >
                {label}
              </button>
            );
          })}
        </div>
      </header>

      <main style={{ flex: 1, width: '100%', maxWidth: 640, margin: '0 auto', paddingBottom: 'calc(40px + var(--safe-bottom))' }}>
        {tab === 'play' && (
          <>
            <div>
              {KRUZ_GAMES.map((g) => (
                <div
                  key={g.id}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 14,
                    padding: '14px 16px',
                    borderBottom: '1px solid var(--border-hairline)',
                  }}
                >
                  <MiniGamePreview gameId={g.id} />
                  <div style={{ flex: 1, minWidth: 0 }}>
                    <div style={{ fontSize: 15.5, fontWeight: 750, letterSpacing: '-0.01em', color: 'var(--ink-primary)' }}>{g.label}</div>
                    <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', marginTop: 2 }}>
                      {busyType === g.id ? 'Creating match…' : GAME_SUBTITLES[g.id]}
                    </div>
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexShrink: 0 }}>
                    <button
                      type="button"
                      onClick={() => onOpenGame(`ai:${g.id}`)}
                      style={{
                        height: 32,
                        padding: '0 12px',
                        borderRadius: 999,
                        background: 'transparent',
                        color: 'var(--ink-primary)',
                        fontSize: 12.5,
                        fontWeight: 650,
                        border: '1px solid var(--border-hairline)',
                        cursor: 'pointer',
                      }}
                    >
                      Solo
                    </button>
                    <button
                      type="button"
                      disabled={Boolean(busyType)}
                      onClick={() => void handleCreate(g.id)}
                      style={{
                        height: 32,
                        padding: '0 14px',
                        borderRadius: 999,
                        background: '#FF4F04',
                        color: '#FFFFFF',
                        fontSize: 12.5,
                        fontWeight: 700,
                        border: 'none',
                        cursor: busyType ? 'wait' : 'pointer',
                      }}
                    >
                      {conversationId ? 'Invite' : 'Challenge'}
                    </button>
                  </div>
                </div>
              ))}
            </div>

            {myGames.length > 0 && (
              <section style={{ marginTop: 8 }}>
                <div style={{ padding: '14px 16px 6px', fontSize: 12, fontWeight: 700, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: '0.04em' }}>
                  Your matches
                </div>
                {myGames.slice(0, 12).map((gm) => {
                  const gt = String(gm.game_type) as KruzGameType;
                  const meta = KRUZ_GAMES.find((x) => x.id === gt);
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
                        padding: '12px 16px',
                        background: 'transparent',
                        border: 'none',
                        borderBottom: '1px solid var(--border-hairline)',
                        color: 'var(--ink-primary)',
                        cursor: 'pointer',
                        textAlign: 'left',
                      }}
                    >
                      <div>
                        <div style={{ fontSize: 14.5, fontWeight: 700 }}>{meta?.label || gt.toUpperCase()}</div>
                        <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 1 }}>
                          {String(gm.status)} · {gm.move_count ?? 0} moves
                        </div>
                      </div>
                      <span style={{ fontSize: 13, fontWeight: 700, color: '#FF4F04' }}>Resume</span>
                    </button>
                  );
                })}
              </section>
            )}
          </>
        )}

        {tab === 'open' && (
          <div>
            {openGames.length === 0 ? (
              <div style={{ textAlign: 'center', padding: '56px 24px', color: 'var(--ink-muted)', fontSize: 14 }}>
                No open matches in {campus} yet.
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
                        <div style={{ fontSize: 14.5, fontWeight: 750 }}>{meta?.label || gt.toUpperCase()}</div>
                        <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', marginTop: 1 }}>
                          @{gm.host?.handle || 'student'} · {gm.host?.campus || campus}
                        </div>
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() => onOpenGame(String(gm.id))}
                      style={{ height: 32, padding: '0 16px', borderRadius: 999, background: '#FF4F04', color: '#FFFFFF', fontSize: 12.5, fontWeight: 700, border: 'none', cursor: 'pointer', flexShrink: 0 }}
                    >
                      Join
                    </button>
                  </div>
                );
              })
            )}
          </div>
        )}

        {tab === 'board' && (
          <div>
            <div style={{ display: 'flex', gap: 6, overflowX: 'auto', padding: '12px 16px', borderBottom: '1px solid var(--border-hairline)' }}>
              {KRUZ_GAMES.map((g) => {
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
                      fontWeight: active ? 700 : 600,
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
            {leaders.length === 0 ? (
              <div style={{ textAlign: 'center', padding: '52px 24px', color: 'var(--ink-muted)', fontSize: 14 }}>
                No ranked matches yet.
              </div>
            ) : (
              <div>
                {leaders.map((row, idx) => (
                  <div
                    key={String(row.user_id)}
                    style={{
                      display: 'flex',
                      justifyContent: 'space-between',
                      alignItems: 'center',
                      padding: '13px 16px',
                      borderBottom: '1px solid var(--border-hairline)',
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
                      <span style={{ width: 22, fontSize: 13.5, fontWeight: 700, fontVariantNumeric: 'tabular-nums', color: idx === 0 ? '#FF4F04' : 'var(--ink-muted)' }}>
                        {idx + 1}
                      </span>
                      <div>
                        <div style={{ fontSize: 14.5, fontWeight: 700 }}>{row.display_name || row.handle}</div>
                        <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{row.wins}W · {row.losses}L · {row.draws}D</div>
                      </div>
                    </div>
                    <span style={{ fontSize: 14, fontWeight: 750, fontVariantNumeric: 'tabular-nums', color: 'var(--ink-primary)' }}>
                      {row.rating ?? 1200}
                    </span>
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
