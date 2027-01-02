export type KruzGameType = 'chess' | 'tictactoe' | 'connect4' | 'checkers';

export interface KruzGameMeta {
  id: KruzGameType;
  label: string;
  tagline: string;
  accent: string;
}

export const KRUZ_GAMES: KruzGameMeta[] = [
  { id: 'chess', label: 'Chess', tagline: 'Full rules · clocks · ELO', accent: '#FF4F04' },
  { id: 'tictactoe', label: 'Tic-Tac-Toe', tagline: 'Fast 3×3 campus duel', accent: '#A855F7' },
  { id: 'connect4', label: 'Connect 4', tagline: 'Drop 4 in a row to win', accent: '#22C55E' },
  { id: 'checkers', label: 'Checkers', tagline: 'Captures, multi-jump & kings', accent: '#F59E0B' },
];

export interface GameSessionRecord {
  id: string;
  game_type: KruzGameType;
  conversation_id?: string | null;
  host_id: string;
  guest_id?: string | null;
  campus: string;
  status: 'waiting' | 'active' | 'finished' | 'declined' | 'abandoned';
  board_state: Record<string, any>;
  current_turn_user_id?: string | null;
  winner_id?: string | null;
  result_reason?: string | null;
  move_count: number;
  time_control_sec: number;
  host_time_ms: number;
  guest_time_ms: number;
  turn_started_at?: string | null;
  draw_offered_by?: string | null;
  host?: { id: string; handle: string; display_name: string; avatar_url?: string; avatar_shape?: string; account_tier?: string; campus?: string; rating?: number };
  guest?: { id: string; handle: string; display_name: string; avatar_url?: string; avatar_shape?: string; account_tier?: string; campus?: string; rating?: number };
}

export function parseGameInviteMarker(text: string): { sessionId: string; gameType: KruzGameType } | null {
  const m = String(text || '').trim().match(/^\[KRUZ_GAME:([0-9a-fA-F-]{36}):(chess|tictactoe|connect4|checkers)\]$/);
  if (!m) return null;
  return { sessionId: m[1], gameType: m[2] as KruzGameType };
}
