import { KRUZ_API_BASE } from '../services/kruzApi';

export interface LinkPreviewData {
  url: string;
  siteName?: string;
  title?: string;
  description?: string;
  image?: string;
}

const URL_RE = /\b((?:https?:\/\/|www\.)[^\s<>()"']+)/i;
const KRUZ_SELF_HOST_RE = /(?:^|\.)kruzsocial\.xyz$/i;

export function isSafeHttpUrl(raw?: string | null): boolean {
  if (!raw) return false;
  try {
    const u = new URL(raw);
    return u.protocol === 'http:' || u.protocol === 'https:';
  } catch {
    return false;
  }
}

export function extractFirstUrl(text: string): string | null {
  const m = String(text || '').match(URL_RE);
  if (!m) return null;
  let candidate = m[1].replace(/[.,!?;:)\]]+$/, '');
  if (!/^https?:\/\//i.test(candidate)) {
    candidate = `https://${candidate}`;
  }
  try {
    const u = new URL(candidate);
    if (u.protocol !== 'http:' && u.protocol !== 'https:') return null;
    if (!u.hostname.includes('.')) return null;
    return u.toString();
  } catch {
    return null;
  }
}

export function normalizeLinkPreview(raw: any): LinkPreviewData | null {
  if (!raw || typeof raw !== 'object') return null;
  const url = String(raw.url || '').trim();
  if (!isSafeHttpUrl(url)) return null;
  const image = String(raw.image || '').trim();
  return {
    url,
    siteName: String(raw.siteName || raw.site_name || '').trim() || undefined,
    title: String(raw.title || '').trim() || undefined,
    description: String(raw.description || '').trim() || undefined,
    image: isSafeHttpUrl(image) ? image : undefined,
  };
}

export function shouldAutoFetchPreview(url: string): boolean {
  try {
    const u = new URL(url);
    return !KRUZ_SELF_HOST_RE.test(u.hostname);
  } catch {
    return false;
  }
}

const clientCache = new Map<string, LinkPreviewData | null>();

export async function fetchLinkPreviewClient(url: string, signal?: AbortSignal): Promise<LinkPreviewData | null> {
  const key = url.trim();
  if (!isSafeHttpUrl(key)) return null;
  if (clientCache.has(key)) return clientCache.get(key) ?? null;
  try {
    const endpoint = `${KRUZ_API_BASE.replace(/\/+$/, '')}/v1/link-preview?url=${encodeURIComponent(key)}`;
    const res = await fetch(endpoint, { signal });
    if (!res.ok) {
      clientCache.set(key, null);
      return null;
    }
    const data = await res.json().catch(() => null);
    if (!data || !data.ok) {
      clientCache.set(key, null);
      return null;
    }
    const normalized = normalizeLinkPreview(data);
    clientCache.set(key, normalized);
    return normalized;
  } catch {
    return null;
  }
}
