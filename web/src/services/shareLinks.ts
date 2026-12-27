export const PUBLIC_APP_URL = 'https://app.kruzsocial.xyz';

export function postShareUrl(id: string): string {
  return `${PUBLIC_APP_URL}/post/${encodeURIComponent(id)}`;
}

export function profileShareUrl(handle: string): string {
  const clean = handle.trim().replace(/^@+/, '');
  return `${PUBLIC_APP_URL}/u/${encodeURIComponent(clean)}`;
}

export function communityShareUrl(slug: string): string {
  const clean = slug.trim().replace(/^k\//i, '');
  return `${PUBLIC_APP_URL}/k/${encodeURIComponent(clean)}`;
}

export function groupShareUrl(codeOrId: string): string {
  return `${PUBLIC_APP_URL}/g/${encodeURIComponent(codeOrId.trim())}`;
}

export async function copyShareUrl(url: string, label: string, onToast: (msg: string) => void): Promise<void> {
  try {
    await navigator.clipboard.writeText(url);
    onToast(label);
  } catch {
    onToast(url);
  }
}

export async function nativeShareUrl(params: {
  title: string;
  text?: string;
  url: string;
  onToast: (msg: string) => void;
}): Promise<void> {
  const { title, text, url, onToast } = params;
  if (typeof navigator !== 'undefined' && typeof navigator.share === 'function') {
    try {
      await navigator.share({ title, text: text || undefined, url });
      return;
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') return;
    }
  }
  await copyShareUrl(url, 'Link copied', onToast);
}
