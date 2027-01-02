import { useEffect, useState } from 'react';
import { supabase } from './supabase';

const API_BASE = String((import.meta as any)?.env?.VITE_KRUZ_API_URL || 'https://kruz-production.up.railway.app').replace(/\/+$/, '');
const CACHE_KEY = 'kruz_custom_emojis_v1';
const RECENT_GIFS_KEY = 'kruz_recent_gifs_v1';
const RECENT_EMOJIS_KEY = 'kruz_recent_std_emojis_v1';

export interface CustomEmojiItem {
  id: string;
  creatorId: string;
  creatorHandle: string;
  creatorName: string;
  creatorAvatarUrl?: string;
  shortcode: string;
  imageUrl: string;
  format: 'png' | 'webp' | 'gif';
  isAnimated: boolean;
  visibility: 'public' | 'private';
  communitySlug?: string;
  usageCount: number;
  createdAt?: string;
  isMine: boolean;
  isSaved: boolean;
}

export interface KruzGifItem {
  id: string;
  title: string;
  url: string;
  previewUrl: string;
  width: number;
  height: number;
  category: string;
  tags: string[];
}

export const CUSTOM_EMOJI_TOKEN_RE = /<(a?):([a-z0-9_]{2,32}):([0-9a-f-]{36})>/gi;

export function formatCustomEmojiToken(emoji: Pick<CustomEmojiItem, 'id' | 'shortcode' | 'isAnimated'>): string {
  return `<${emoji.isAnimated ? 'a' : ''}:${emoji.shortcode}:${emoji.id}>`;
}

export function extractCustomEmojiIds(text: string): string[] {
  const ids = new Set<string>();
  const re = new RegExp(CUSTOM_EMOJI_TOKEN_RE.source, 'gi');
  let m: RegExpExecArray | null;
  while ((m = re.exec(text || '')) !== null) {
    if (m[3]) ids.add(m[3].toLowerCase());
  }
  return Array.from(ids);
}

/** Discord-style jumbo emoji check: 1..3 custom or standard emojis with no other text. */
export function isEmojiOnlyText(text: string): boolean {
  const trimmed = (text || '').trim();
  if (!trimmed) return false;
  const withoutCustom = trimmed.replace(new RegExp(CUSTOM_EMOJI_TOKEN_RE.source, 'gi'), ' ').trim();
  const customMatches = trimmed.match(new RegExp(CUSTOM_EMOJI_TOKEN_RE.source, 'gi')) || [];
  if (customMatches.length > 0 && withoutCustom === '') {
    return customMatches.length <= 3;
  }
  return false;
}

export function activeEmojiShortcodeQuery(text: string): string | null {
  const m = (text || '').match(/(?:^|\s):([a-zA-Z0-9_]{1,24})$/);
  return m ? m[1].toLowerCase() : null;
}

export function insertEmojiToken(text: string, emoji: CustomEmojiItem): string {
  const token = formatCustomEmojiToken(emoji);
  return text.replace(/(^|\s):[a-zA-Z0-9_]{1,24}$/, `$1${token} `);
}

export function isAnimatedMediaUrl(url?: string | null): boolean {
  if (!url) return false;
  const clean = url.split('?')[0].split('#')[0].toLowerCase();
  return clean.endsWith('.gif');
}

function mapEmojiRow(r: any): CustomEmojiItem | null {
  if (!r?.id || !r?.image_url) return null;
  return {
    id: String(r.id),
    creatorId: String(r.creator_id || ''),
    creatorHandle: String(r.creator_handle || 'user'),
    creatorName: String(r.creator_name || r.creator_handle || 'Creator'),
    creatorAvatarUrl: r.creator_avatar_url ? String(r.creator_avatar_url) : undefined,
    shortcode: String(r.shortcode || 'emoji'),
    imageUrl: String(r.image_url),
    format: (['png', 'webp', 'gif'].includes(String(r.format)) ? r.format : 'png') as 'png' | 'webp' | 'gif',
    isAnimated: Boolean(r.is_animated),
    visibility: r.visibility === 'private' ? 'private' : 'public',
    communitySlug: r.community_slug ? String(r.community_slug) : undefined,
    usageCount: Number(r.usage_count || 0),
    createdAt: r.created_at ? String(r.created_at) : undefined,
    isMine: Boolean(r.is_mine),
    isSaved: Boolean(r.is_saved),
  };
}

// ─── Global Custom Emoji Registry ───────────────────────────────────────────
const byId = new Map<string, CustomEmojiItem>();
const pendingIds = new Set<string>();
let isPremiumFlag = false;
let mineList: CustomEmojiItem[] = [];
let savedList: CustomEmojiItem[] = [];
const dmPeerMap = new Map<string, CustomEmojiItem[]>();
let hydratedOnce = false;
let hydratePromise: Promise<void> | null = null;
const listeners = new Set<() => void>();

function notify() {
  for (const fn of listeners) fn();
}

function persistCache() {
  try {
    const payload = { isPremium: isPremiumFlag, mine: mineList, saved: savedList };
    localStorage.setItem(CACHE_KEY, JSON.stringify(payload));
  } catch {}
}

function loadCache() {
  if (byId.size > 0) return;
  try {
    const raw = localStorage.getItem(CACHE_KEY);
    if (!raw) return;
    const parsed = JSON.parse(raw);
    isPremiumFlag = Boolean(parsed.isPremium);
    mineList = Array.isArray(parsed.mine) ? parsed.mine : [];
    savedList = Array.isArray(parsed.saved) ? parsed.saved : [];
    for (const e of [...mineList, ...savedList]) {
      if (e?.id) byId.set(e.id.toLowerCase(), e);
    }
  } catch {}
}
loadCache();

export function getCachedEmojiById(id: string): CustomEmojiItem | undefined {
  return byId.get((id || '').toLowerCase());
}

export function getAllKnownEmojis(dmPeerUserId?: string): CustomEmojiItem[] {
  const seen = new Set<string>();
  const out: CustomEmojiItem[] = [];
  const peerList = dmPeerUserId ? (dmPeerMap.get(dmPeerUserId.toLowerCase()) || []) : [];
  for (const e of [...mineList, ...peerList, ...savedList]) {
    const k = e.id.toLowerCase();
    if (!seen.has(k)) {
      seen.add(k);
      out.push(e);
    }
  }
  return out;
}

export async function refreshCustomEmojis(
  query = '',
  dmPeerUserId?: string,
): Promise<{ isPremium: boolean; mine: CustomEmojiItem[]; saved: CustomEmojiItem[]; dmPeer: CustomEmojiItem[]; community: CustomEmojiItem[] }> {
  const cleanPeer = (dmPeerUserId || '').trim();
  const isUuid = cleanPeer.length === 36;
  const { data, error } = await supabase.rpc('list_custom_emojis', {
    p_query: query.trim() || null,
    p_limit: 120,
    p_dm_peer_id: isUuid ? cleanPeer : null,
  });
  if (error || !data) {
    const fallbackPeer = isUuid ? (dmPeerMap.get(cleanPeer.toLowerCase()) || []) : [];
    return { isPremium: isPremiumFlag, mine: mineList, saved: savedList, dmPeer: fallbackPeer, community: [] };
  }
  isPremiumFlag = Boolean(data.is_premium);
  const mine = Array.isArray(data.mine) ? data.mine.map(mapEmojiRow).filter(Boolean) as CustomEmojiItem[] : [];
  const saved = Array.isArray(data.saved) ? data.saved.map(mapEmojiRow).filter(Boolean) as CustomEmojiItem[] : [];
  const dmPeer = Array.isArray(data.dm_peer) ? data.dm_peer.map(mapEmojiRow).filter(Boolean) as CustomEmojiItem[] : [];
  if (!query.trim()) {
    mineList = mine;
    savedList = saved;
    if (isUuid) dmPeerMap.set(cleanPeer.toLowerCase(), dmPeer);
    hydratedOnce = true;
    for (const e of [...mine, ...saved, ...dmPeer]) byId.set(e.id.toLowerCase(), e);
    persistCache();
    notify();
  }
  return { isPremium: isPremiumFlag, mine, saved, dmPeer, community: [] };
}

export function ensureCustomEmojisHydrated(dmPeerUserId?: string) {
  const key = (dmPeerUserId || '').toLowerCase();
  if (hydratedOnce && (!key || dmPeerMap.has(key))) return;
  if (hydratePromise) return;
  hydratePromise = refreshCustomEmojis('', dmPeerUserId).then(() => undefined).finally(() => {
    hydratePromise = null;
  });
}

let missingFetchTimer: number | null = null;
export function requestEmojiById(id: string) {
  const key = (id || '').toLowerCase();
  if (!key || byId.has(key) || pendingIds.has(key)) return;
  pendingIds.add(key);
  if (missingFetchTimer !== null) return;
  missingFetchTimer = window.setTimeout(async () => {
    missingFetchTimer = null;
    const batch = Array.from(pendingIds).slice(0, 40);
    pendingIds.clear();
    try {
      const { data } = await supabase.rpc('get_custom_emojis_by_ids', { p_ids: batch });
      if (Array.isArray(data)) {
        let added = false;
        for (const r of data) {
          const item = mapEmojiRow(r);
          if (item) {
            byId.set(item.id.toLowerCase(), item);
            added = true;
          }
        }
        if (added) notify();
      }
    } catch {}
  }, 80);
}

export function useCustomEmojis(dmPeerUserId?: string) {
  const [, setTick] = useState(0);
  useEffect(() => {
    ensureCustomEmojisHydrated(dmPeerUserId);
    const fn = () => setTick((t) => t + 1);
    listeners.add(fn);
    return () => { listeners.delete(fn); };
  }, [dmPeerUserId]);
  const peerKey = (dmPeerUserId || '').toLowerCase();
  return {
    isPremium: isPremiumFlag,
    mine: mineList,
    saved: savedList,
    dmPeer: peerKey ? (dmPeerMap.get(peerKey) || []) : [],
    community: [] as CustomEmojiItem[],
    all: getAllKnownEmojis(dmPeerUserId),
    byId: (id: string) => getCachedEmojiById(id),
    refresh: (q = '', peer?: string) => refreshCustomEmojis(q, peer ?? dmPeerUserId),
  };
}

export async function renameCustomEmoji(emojiId: string, newShortcode: string): Promise<{ ok: boolean; emoji?: CustomEmojiItem; error?: string }> {
  const cleanCode = newShortcode.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 32);
  if (cleanCode.length < 2) return { ok: false, error: 'Name must be at least 2 characters.' };
  const { data, error } = await supabase.rpc('rename_custom_emoji', {
    p_emoji_id: emojiId,
    p_shortcode: cleanCode,
  });
  if (error || !data) return { ok: false, error: error?.message || 'Could not rename emoji.' };
  const mapped = mapEmojiRow(data);
  if (!mapped) return { ok: false, error: 'Could not rename emoji.' };
  byId.set(mapped.id.toLowerCase(), mapped);
  mineList = mineList.map((e) => (e.id === mapped.id ? mapped : e));
  savedList = savedList.map((e) => (e.id === mapped.id ? mapped : e));
  for (const [k, list] of dmPeerMap.entries()) {
    dmPeerMap.set(k, list.map((e) => (e.id === mapped.id ? mapped : e)));
  }
  persistCache();
  notify();
  return { ok: true, emoji: mapped };
}

export async function uploadCustomEmoji({
  blob,
  shortcode,
  format,
  isAnimated,
  visibility = 'public',
}: {
  blob: Blob;
  shortcode: string;
  format: 'png' | 'webp' | 'gif';
  isAnimated: boolean;
  visibility?: 'public' | 'private';
}): Promise<{ ok: boolean; emoji?: CustomEmojiItem; error?: string }> {
  const { data: sess } = await supabase.auth.getSession();
  const token = sess?.session?.access_token;
  const uid = sess?.session?.user?.id;
  if (!token || !uid) return { ok: false, error: 'Please sign in first.' };

  const cleanCode = shortcode.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 32);
  if (cleanCode.length < 2) return { ok: false, error: 'Name must be at least 2 characters.' };
  const emojiId = crypto.randomUUID();
  const contentType = format === 'gif' ? 'image/gif' : format === 'webp' ? 'image/webp' : 'image/png';

  // Primary path: upload directly to Supabase Storage kruz-media + create_custom_emoji RPC
  try {
    const objectPath = `${uid}/custom-emojis/${emojiId}.${format}`;
    const up = await supabase.storage.from('kruz-media').upload(objectPath, blob, {
      contentType,
      cacheControl: '31536000',
      upsert: true,
    });
    if (!up.error) {
      const { data: pub } = supabase.storage.from('kruz-media').getPublicUrl(objectPath);
      const { data: created, error: rpcErr } = await supabase.rpc('create_custom_emoji', {
        p_id: emojiId,
        p_shortcode: cleanCode,
        p_image_url: pub.publicUrl,
        p_format: format,
        p_is_animated: isAnimated,
        p_visibility: 'private',
        p_community_slug: null,
      });
      if (!rpcErr && created) {
        const mapped = mapEmojiRow(created);
        if (mapped) {
          byId.set(mapped.id.toLowerCase(), mapped);
          mineList = [mapped, ...mineList.filter((e) => e.id !== mapped.id)];
          persistCache();
          notify();
          return { ok: true, emoji: mapped };
        }
      }
      if (rpcErr) return { ok: false, error: rpcErr.message };
    }
  } catch {}

  // Fallback path: Railway backend /v1/emojis/upload
  try {
    const dataUrl = await new Promise<string>((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(String(reader.result || ''));
      reader.onerror = () => reject(new Error('Could not read file'));
      reader.readAsDataURL(blob);
    });
    const res = await fetch(`${API_BASE}/v1/emojis/upload`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${token}`,
      },
      body: JSON.stringify({ dataUrl, emojiId, shortcode: cleanCode, isAnimated, visibility: 'private' }),
    });
    const json = await res.json();
    if (!res.ok || !json?.ok || !json?.emoji) {
      return { ok: false, error: json?.error || 'Could not publish emoji.' };
    }
    const mapped = mapEmojiRow(json.emoji);
    if (mapped) {
      byId.set(mapped.id.toLowerCase(), mapped);
      mineList = [mapped, ...mineList.filter((e) => e.id !== mapped.id)];
      persistCache();
      notify();
      return { ok: true, emoji: mapped };
    }
  } catch {}

  return { ok: false, error: 'Could not upload emoji right now.' };
}

export async function deleteCustomEmoji(emojiId: string): Promise<boolean> {
  const { error } = await supabase.rpc('delete_custom_emoji', { p_emoji_id: emojiId });
  if (error) return false;
  byId.delete(emojiId.toLowerCase());
  mineList = mineList.filter((e) => e.id !== emojiId);
  savedList = savedList.filter((e) => e.id !== emojiId);
  for (const [k, list] of dmPeerMap.entries()) {
    dmPeerMap.set(k, list.filter((e) => e.id !== emojiId));
  }
  persistCache();
  notify();
  return true;
}

export async function toggleSaveCustomEmoji(emoji: CustomEmojiItem): Promise<boolean | null> {
  const { data, error } = await supabase.rpc('toggle_save_custom_emoji', { p_emoji_id: emoji.id });
  if (error || !data) return null;
  const saved = Boolean(data.saved);
  const updated = { ...emoji, isSaved: saved };
  byId.set(emoji.id.toLowerCase(), updated);
  mineList = mineList.map((e) => (e.id === emoji.id ? updated : e));
  for (const [k, list] of dmPeerMap.entries()) {
    dmPeerMap.set(k, list.map((e) => (e.id === emoji.id ? updated : e)));
  }
  savedList = saved ? [updated, ...savedList.filter((e) => e.id !== emoji.id)] : savedList.filter((e) => e.id !== emoji.id);
  persistCache();
  notify();
  return saved;
}

export function trackEmojiUsageInText(text: string) {
  const ids = extractCustomEmojiIds(text);
  if (!ids.length) return;
  void supabase.rpc('increment_custom_emoji_usage', { p_emoji_ids: ids }).then(() => null, () => null);
}

// ─── GIF Search, Pagination, Categories, Autocomplete & Recents ──────────────
export interface KruzGifPage {
  items: KruzGifItem[];
  nextPos?: string | null;
  provider?: string;
  needsGiphyKey?: boolean;
}

export interface KruzGifCategory {
  id: string;
  label: string;
  query?: string;
}

const gifMemCache = new Map<string, { ts: number; page: KruzGifPage }>();
const gifCatCache: { ts: number; items: KruzGifCategory[] } = { ts: 0, items: [] };

export async function fetchGifsPage(q = '', category = 'trending', limit = 24, pos = ''): Promise<KruzGifPage> {
  const cleanQ = q.trim();
  const cleanCat = category.trim().toLowerCase() || 'trending';
  const cleanPos = pos.trim();
  const key = `${cleanQ.toLowerCase()}:${cleanCat}:${limit}:${cleanPos}`;
  const hit = gifMemCache.get(key);
  if (hit && Date.now() - hit.ts < 120_000) return hit.page;
  try {
    const posParam = cleanPos ? `&pos=${encodeURIComponent(cleanPos)}` : '';
    const url = cleanQ
      ? `${API_BASE}/v1/gifs/search?q=${encodeURIComponent(cleanQ)}&limit=${limit}${posParam}`
      : `${API_BASE}/v1/gifs/trending?category=${encodeURIComponent(cleanCat)}&limit=${limit}${posParam}`;
    const r = await fetch(url);
    if (r.ok) {
      const json = await r.json();
      const page: KruzGifPage = {
        items: Array.isArray(json?.items) ? (json.items as KruzGifItem[]) : [],
        nextPos: typeof json?.nextPos === 'string' && json.nextPos ? json.nextPos : null,
        provider: typeof json?.provider === 'string' ? json.provider : undefined,
        needsGiphyKey: Boolean(json?.needsGiphyKey),
      };
      gifMemCache.set(key, { ts: Date.now(), page });
      return page;
    }
  } catch {}
  return { items: [], nextPos: null };
}

export async function fetchGifs(q = '', category = 'trending', limit = 24): Promise<KruzGifItem[]> {
  const page = await fetchGifsPage(q, category, limit);
  return page.items;
}

export async function fetchGiphyEmojis(q = '', limit = 30, pos = ''): Promise<KruzGifPage> {
  try {
    const params = new URLSearchParams({ limit: String(limit) });
    if (q.trim()) params.set('q', q.trim());
    if (pos.trim()) params.set('pos', pos.trim());
    const r = await fetch(`${API_BASE}/v1/gifs/emoji?${params.toString()}`);
    if (r.ok) {
      const json = await r.json();
      return {
        items: Array.isArray(json?.items) ? (json.items as KruzGifItem[]) : [],
        nextPos: typeof json?.nextPos === 'string' && json.nextPos ? json.nextPos : null,
        provider: typeof json?.provider === 'string' ? json.provider : undefined,
        needsGiphyKey: Boolean(json?.needsGiphyKey),
      };
    }
  } catch {}
  return { items: [], nextPos: null };
}

export async function fetchGifCategories(): Promise<KruzGifCategory[]> {
  if (gifCatCache.items.length && Date.now() - gifCatCache.ts < 6 * 3600_000) {
    return gifCatCache.items;
  }
  try {
    const r = await fetch(`${API_BASE}/v1/gifs/categories`);
    if (r.ok) {
      const json = await r.json();
      const raw = Array.isArray(json?.categories) ? json.categories : Array.isArray(json?.items) ? json.items : [];
      const items: KruzGifCategory[] = raw
        .map((c: unknown) => {
          if (typeof c === 'string') return { id: c.toLowerCase(), label: c };
          const obj = c as Record<string, unknown>;
          const id = String(obj.id || obj.slug || obj.name || '').toLowerCase();
          const label = String(obj.label || obj.name || id);
          return id ? { id, label, query: typeof obj.query === 'string' ? obj.query : undefined } : null;
        })
        .filter(Boolean) as KruzGifCategory[];
      if (items.length) {
        gifCatCache.ts = Date.now();
        gifCatCache.items = items;
        return items;
      }
    }
  } catch {}
  return [
    { id: 'trending', label: 'Trending' },
    { id: 'reactions', label: 'Reactions' },
    { id: 'memes', label: 'Memes' },
    { id: 'campus', label: 'Campus' },
    { id: 'celebrate', label: 'Celebrate' },
    { id: 'laugh', label: 'Laugh' },
    { id: 'love', label: 'Love' },
    { id: 'anime', label: 'Anime' },
    { id: 'gaming', label: 'Gaming' },
    { id: 'sports', label: 'Sports' },
    { id: 'music', label: 'Music' },
    { id: 'greetings', label: 'Greetings' },
    { id: 'animals', label: 'Animals' },
  ];
}

export async function fetchGifAutocomplete(q: string): Promise<string[]> {
  const clean = q.trim();
  if (!clean) return [];
  try {
    const r = await fetch(`${API_BASE}/v1/gifs/autocomplete?q=${encodeURIComponent(clean)}`);
    if (r.ok) {
      const json = await r.json();
      const arr = Array.isArray(json?.suggestions) ? json.suggestions : Array.isArray(json?.items) ? json.items : [];
      return arr.map((x: unknown) => String(x)).filter(Boolean).slice(0, 8);
    }
  } catch {}
  return [];
}

export function getRecentGifs(): KruzGifItem[] {
  try {
    const parsed = JSON.parse(localStorage.getItem(RECENT_GIFS_KEY) || '[]');
    return Array.isArray(parsed) ? parsed.slice(0, 12) : [];
  } catch {
    return [];
  }
}

export function saveRecentGif(gif: KruzGifItem) {
  try {
    const prev = getRecentGifs().filter((g) => g.url !== gif.url);
    localStorage.setItem(RECENT_GIFS_KEY, JSON.stringify([gif, ...prev].slice(0, 12)));
  } catch {}
}

export function getRecentStandardEmojis(): string[] {
  try {
    const parsed = JSON.parse(localStorage.getItem(RECENT_EMOJIS_KEY) || '[]');
    return Array.isArray(parsed) ? parsed.slice(0, 16) : [];
  } catch {
    return [];
  }
}

export function saveRecentStandardEmoji(em: string) {
  try {
    const prev = getRecentStandardEmojis().filter((x) => x !== em);
    localStorage.setItem(RECENT_EMOJIS_KEY, JSON.stringify([em, ...prev].slice(0, 16)));
  } catch {}
}
