/**
 * Kruz Web client integration for the standalone Kruz Supabase project + Railway Rust WASM backend.
 * Uses publishable/anon key ONLY — never embed service_role secrets in client bundles.
 * Falls back gracefully to local on-device WASM engine when env vars are unset.
 */
import type { ForYouRankInput, KzQuoteBundle } from '../engine/rustCore';

const env = (import.meta as ImportMeta & { env?: Record<string, string | undefined> }).env ?? {};
const SUPABASE_URL = (env.VITE_SUPABASE_URL || 'https://zdtajtdueppkadhjqvgb.supabase.co').replace(/\/+$/, '');
const SUPABASE_PUBLISHABLE_KEY = env.VITE_SUPABASE_PUBLISHABLE_KEY || 'sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy';
const KRUZ_API_URL = (env.VITE_KRUZ_API_URL || 'https://kruz-production.up.railway.app').replace(/\/+$/, '');

export function isRemoteBackendConfigured(): boolean {
  return Boolean(KRUZ_API_URL && SUPABASE_URL && SUPABASE_PUBLISHABLE_KEY);
}

export async function fetchBackendHealth(): Promise<{ ok: boolean; engineVersion?: number; wasmLoaded?: boolean }> {
  if (!KRUZ_API_URL) return { ok: false };
  try {
    const res = await fetch(`${KRUZ_API_URL}/health`);
    if (!res.ok) return { ok: false };
    return res.json();
  } catch {
    return { ok: false };
  }
}

export async function rankForYouRemote(items: ForYouRankInput[]): Promise<Array<{ item: ForYouRankInput; score: number }> | null> {
  if (!KRUZ_API_URL) return null;
  try {
    const res = await fetch(`${KRUZ_API_URL}/v1/feed/for-you`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ items }),
    });
    if (!res.ok) return null;
    const data = await res.json();
    return Array.isArray(data.ranked) ? data.ranked : null;
  } catch {
    return null;
  }
}

export async function quoteMarketRemote(params: {
  supply: number;
  buyBudgetKz?: number;
  sellShares?: number;
  holdShares?: number;
  avgEntryKz?: number;
}): Promise<KzQuoteBundle | null> {
  if (!KRUZ_API_URL) return null;
  try {
    const res = await fetch(`${KRUZ_API_URL}/v1/market/quote`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(params),
    });
    if (!res.ok) return null;
    const data = await res.json();
    return data.quote || null;
  } catch {
    return null;
  }
}

export async function syncProfileRemote(
  accessToken: string,
  profile: { handle: string; displayName: string; campus: string },
): Promise<boolean> {
  if (!KRUZ_API_URL || !accessToken) return false;
  try {
    const res = await fetch(`${KRUZ_API_URL}/v1/auth/sync-profile`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${accessToken}`,
      },
      body: JSON.stringify(profile),
    });
    return res.ok;
  } catch {
    return false;
  }
}
