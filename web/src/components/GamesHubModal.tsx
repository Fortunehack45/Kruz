import { useEffect, useState } from 'react';
import { GameController, Trophy, X } from '@phosphor-icons/react';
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
    <div style={{ position: 'fixed', inset: 0, zIndex: 270, background: 'rgba(12,12,14,0.88)', backdropFilter: 'blur(10px)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }}>
      <div style={{ width: '100%', maxWidth: 440, maxHeight: '86vh', overflowY: 'auto', background: '#141418', borderRadius: 28, border: '1px solid rgba(255,255,255,0.1)', padding: 20, color: '#F5F5F7' }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 14 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <span style={{ width: 36, height: 36, borderRadius: 12, background: 'rgba(255,79,4,0.18)', color: '#FF4F04', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
              <GameController size={20} weight="fill" />
            </span>
            <div>
              <div style={{ fontSize: 18, fontWeight: 900 }}>Kruz Arcade</div>
              <div style={{ fontSize: 12, color: 'rgba(255,255,255,0.56)' }}>
                {conversationId ? 'Send a live game invite to chat' : `Multiplayer · ${campus}`}
              </div>
            </div>
          </div>
          <button type="button" onClick={onClose} aria-label="Close" style={{ width: 34, height: 34, borderRadius: '50%', background: 'rgba(255,255,255,0.08)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}>
            <X size={18} weight="bold" />
          </button>
        </div>

        <div style={{ display: 'flex', gap: 6, background: 'rgba(255,255,255,0.06)', padding: 4, borderRadius: 999, marginBottom: 16 }}>
          {(['play', 'open', 'board'] as const).map((id) => (
            <button
              key={id}
              type="button"
              onClick={() => setTab(id)}
              style={{ flex: 1, height: 32, borderRadius: 999, fontSize: 12.5, fontWeight: 800, background: tab === id ? '#FF4F04' : 'transparent', color: '#fff', border: 'none', cursor: 'pointer' }}
            >
              {id === 'play' ? 'Play' : id === 'open' ? `Open (${openGames.length})` : 'Leaderboard'}
            </button>
          ))}
        </div>

        {tab === 'play' && (
          <>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
              {KRUZ_GAMES.map((g) => (
                <button
                  key={g.id}
                  type="button"
                  disabled={Boolean(busyType)}
                  onClick={() => void handleCreate(g.id)}
                  style={{
                    textAlign: 'left',
                    padding: 14,
                    borderRadius: 18,
                    background: '#1C1C23',
                    border: '1px solid rgba(255,255,255,0.08)',
                    color: '#fff',
                    cursor: busyType ? 'wait' : 'pointer',
                  }}
                >
                  <span style={{ display: 'inline-block', width: 10, height: 10, borderRadius: '50%', background: g.accent, marginBottom: 10 }} />
                  <div style={{ fontSize: 15, fontWeight: 800 }}>{g.label}</div>
                  <div style={{ fontSize: 11.5, color: 'rgba(255,255,255,0.58)', marginTop: 2 }}>{g.tagline}</div>
                </button>
              ))}
            </div>
            {myGames.length > 0 && (
              <div style={{ marginTop: 18 }}>
                <div style={{ fontSize: 11.5, fontWeight: 800, color: 'rgba(255,255,255,0.5)', textTransform: 'uppercase', marginBottom: 8 }}>Recent Matches</div>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  {myGames.slice(0, 6).map((mg) => (
                    <button
                      key={String(mg.id)}
                      type="button"
                      onClick={() => onOpenGame(String(mg.id))}
                      style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '10px 14px', borderRadius: 14, background: 'rgba(255,255,255,0.05)', color: '#fff', border: 'none', cursor: 'pointer' }}
                    >
                      <span style={{ fontSize: 13.5, fontWeight: 700, textTransform: 'capitalize' }}>{String(mg.game_type)} · {String(mg.status)}</span>
                      <span style={{ fontSize: 12, color: '#FF7A45', fontWeight: 700 }}>Open</span>
                    </button>
                  ))}
                </div>
              </div>
            )}
          </>
        )}

        {tab === 'open' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            {openGames.length === 0 ? (
              <div style={{ padding: '40px 12px', textAlign: 'center', color: 'rgba(255,255,255,0.55)', fontSize: 13.5 }}>No open campus lobbies right now. Start one from the Play tab!</div>
            ) : openGames.map((og) => (
              <div key={String(og.id)} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: 12, borderRadius: 16, background: '#1C1C23' }}>
                <div>
                  <div style={{ fontSize: 14, fontWeight: 800, textTransform: 'capitalize' }}>{String(og.game_type)}</div>
                  <div style={{ fontSize: 12, color: 'rgba(255,255,255,0.6)' }}>@{String(og.host?.handle || 'player')} · {String(og.campus || 'ALL')}</div>
                </div>
                <button
                  type="button"
                  onClick={() => onOpenGame(String(og.id))}
                  style={{ height: 34, padding: '0 14px', borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 12, fontWeight: 800, border: 'none', cursor: 'pointer' }}
                >
                  Join
                </button>
              </div>
            ))}
          </div>
        )}

        {tab === 'board' && (
          <div>
            <div style={{ display: 'flex', gap: 6, marginBottom: 12, overflowX: 'auto' }}>
              {KRUZ_GAMES.map((g) => (
                <button key={g.id} type="button" onClick={() => setBoardGame(g.id)} style={{ padding: '5px 12px', borderRadius: 999, fontSize: 12, fontWeight: 700, background: boardGame === g.id ? '#fff' : 'rgba(255,255,255,0.08)', color: boardGame === g.id ? '#0C0C0E' : '#fff', border: 'none', cursor: 'pointer', flexShrink: 0 }}>
                  {g.label}
                </button>
              ))}
            </div>
            {leaders.length === 0 ? (
              <div style={{ padding: '32px 12px', textAlign: 'center', color: 'rgba(255,255,255,0.55)', fontSize: 13.5 }}>No ranked matches yet — play to claim #1!</div>
            ) : leaders.map((l, idx) => (
              <div key={String(l.user_id)} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '10px 12px', borderRadius: 14, background: idx === 0 ? 'rgba(255,79,4,0.14)' : 'rgba(255,255,255,0.04)', marginBottom: 6 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                  <span style={{ width: 22, fontSize: 13, fontWeight: 900, color: idx === 0 ? '#FF4F04' : 'rgba(255,255,255,0.5)' }}>#{idx + 1}</span>
                  <div>
                    <div style={{ fontSize: 13.5, fontWeight: 800 }}>{String(l.display_name || l.handle)}</div>
                    <div style={{ fontSize: 11.5, color: 'rgba(255,255,255,0.56)' }}>{String(l.wins)}W · {String(l.losses)}L · {String(l.campus)}</div>
                  </div>
                </div>
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 13, fontWeight: 900, color: '#FF7A45' }}>
                  <Trophy size={13} weight="fill" /> {String(l.rating)}
                </span>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
