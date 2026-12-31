const KRUZ_LINK_PREVIEW_API_BASE = String(
  ((import.meta as any)?.env?.VITE_KRUZ_API_URL) || 'https://kruz-production.up.railway.app',
).replace(/\/+$/, '');

export interface LinkPreviewData {
  url: string;
  siteName?: string;
  title?: string;
  description?: string;
  image?: string;
}

const URL_RE = /\b((?:https?:\/\/|www\.)[^\s<>()"']+)/i;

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
  const siteName = String(raw.siteName || raw.site_name || '').trim() || undefined;
  const title = String(raw.title || '').trim() || undefined;
  const description = String(raw.description || '').trim() || undefined;
  const imageRaw = String(raw.image || '').trim();
  const image = isSafeHttpUrl(imageRaw) ? imageRaw : undefined;
  if (!title && !description && !image) return null;
  return { url, siteName, title, description, image };
}

function normalizeUrlForCompare(raw: string): string {
  try {
    const withProto = /^https?:\/\//i.test(raw) ? raw : `https://${raw}`;
    const u = new URL(withProto);
    const host = u.hostname.toLowerCase().replace(/^www\./, '');
    const path = u.pathname.replace(/\/+$/, '');
    return `${host}${path}${u.search}`.toLowerCase();
  } catch {
    return raw.trim().toLowerCase().replace(/\/+$/, '');
  }
}

const URL_GLOBAL_RE = /\b((?:https?:\/\/|www\.)[^\s<>()"']+)/gi;

/**
 * Removes the previewed URL from displayed text ONLY when a preview card is rendered.
 * Returns original text unchanged if preview is null/missing.
 */
export function stripPreviewUrlFromText(text: string, preview?: LinkPreviewData | null): string {
  if (!text || !preview?.url) return text;
  const target = normalizeUrlForCompare(preview.url);
  if (!target) return text;
  let removed = false;
  const stripped = text.replace(URL_GLOBAL_RE, (match) => {
    const trimmed = match.replace(/[.,!?;:)\]]+$/, '');
    const suffix = match.slice(trimmed.length);
    if (!removed && normalizeUrlForCompare(trimmed) === target) {
      removed = true;
      return suffix === '.' || suffix === ',' ? '' : suffix;
    }
    return match;
  });
  if (!removed) return text;
  return stripped
    .replace(/[ \t]{2,}/g, ' ')
    .replace(/[ \t]+\n/g, '\n')
    .replace(/\n[ \t]+/g, '\n')
    .replace(/\n{3,}/g, '\n\n')
    .trim();
}

export function shouldAutoFetchPreview(url: string): boolean {
  return isSafeHttpUrl(url);
}

const clientCache = new Map<string, LinkPreviewData | null>();

export async function fetchLinkPreviewClient(url: string, signal?: AbortSignal): Promise<LinkPreviewData | null> {
  const key = url.trim();
  if (!isSafeHttpUrl(key)) return null;
  if (clientCache.has(key)) return clientCache.get(key) ?? null;
  try {
    const endpoint = `${KRUZ_LINK_PREVIEW_API_BASE}/v1/link-preview?url=${encodeURIComponent(key)}`;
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
