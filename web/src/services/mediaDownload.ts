/**
 * Browser media downloader for saving Pulse/Squad post photos & videos, chat media, and Reels.
 * Uses CORS blob fetch + `<a download>` for clean filenames, falling back to opening the URL if CORS blocks blob read.
 */
function resolveExtension(url: string, contentType: string | null, isVideoHint: boolean): string {
  const cleanPath = url.split('?')[0].split('#')[0].toLowerCase();
  const ct = (contentType || '').split(';')[0].trim().toLowerCase();
  if (ct === 'video/mp4' || cleanPath.endsWith('.mp4')) return 'mp4';
  if (ct === 'video/quicktime' || cleanPath.endsWith('.mov')) return 'mov';
  if (ct === 'video/webm' || cleanPath.endsWith('.webm')) return 'webm';
  if (ct === 'image/png' || cleanPath.endsWith('.png')) return 'png';
  if (ct === 'image/webp' || cleanPath.endsWith('.webp')) return 'webp';
  if (ct === 'image/gif' || cleanPath.endsWith('.gif')) return 'gif';
  if (ct === 'image/jpeg' || ct === 'image/jpg' || cleanPath.endsWith('.jpeg') || cleanPath.endsWith('.jpg')) return 'jpg';
  return isVideoHint ? 'mp4' : 'jpg';
}

function buildDownloadFilename(creatorHandle: string, ext: string, index?: number): string {
  const safeHandle = (creatorHandle || 'kruz')
    .trim()
    .replace(/^@+/, '')
    .replace(/[^a-zA-Z0-9_-]/g, '')
    .slice(0, 28) || 'kruz';
  const suffix = index && index > 0 ? `_${index}` : '';
  return `Kruz_${safeHandle}_${Date.now()}${suffix}.${ext}`;
}

export async function downloadMediaItem(
  url: string,
  opts: { isVideo?: boolean; creatorHandle?: string; index?: number } = {},
): Promise<{ ok: boolean; fallbackOpened?: boolean; message: string }> {
  const cleanUrl = String(url || '').trim();
  if (!/^https?:\/\//i.test(cleanUrl)) {
    return { ok: false, message: 'Unsupported media URL' };
  }
  const isVideoHint = Boolean(opts.isVideo) || /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(cleanUrl);
  try {
    const res = await fetch(cleanUrl, { mode: 'cors' });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const blob = await res.blob();
    const ext = resolveExtension(cleanUrl, res.headers.get('content-type') || blob.type, isVideoHint);
    const filename = buildDownloadFilename(opts.creatorHandle || 'kruz', ext, opts.index);
    const objectUrl = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = objectUrl;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    window.setTimeout(() => URL.revokeObjectURL(objectUrl), 10000);
    return { ok: true, message: isVideoHint ? 'Video download started' : 'Photo download started' };
  } catch {
    try {
      const a = document.createElement('a');
      a.href = cleanUrl;
      a.target = '_blank';
      a.rel = 'noopener noreferrer';
      a.download = buildDownloadFilename(
        opts.creatorHandle || 'kruz',
        resolveExtension(cleanUrl, null, isVideoHint),
        opts.index,
      );
      document.body.appendChild(a);
      a.click();
      a.remove();
      return { ok: true, fallbackOpened: true, message: 'Opened media to save' };
    } catch {
      return { ok: false, message: 'Could not download media' };
    }
  }
}

export async function downloadMediaBatch(
  items: Array<{ url: string; isVideo?: boolean }>,
  creatorHandle: string,
  onToast?: (msg: string) => void,
): Promise<void> {
  const valid = items.filter((it) => /^https?:\/\//i.test(String(it.url || '').trim()));
  if (valid.length === 0) {
    onToast?.('No downloadable media found');
    return;
  }
  if (valid.length === 1) {
    const one = valid[0];
    onToast?.(one.isVideo ? 'Saving video...' : 'Saving photo...');
    const r = await downloadMediaItem(one.url, { isVideo: one.isVideo, creatorHandle });
    onToast?.(r.message);
    return;
  }
  onToast?.(`Saving ${valid.length} items...`);
  let okCount = 0;
  for (let i = 0; i < valid.length; i += 1) {
    const r = await downloadMediaItem(valid[i].url, {
      isVideo: valid[i].isVideo,
      creatorHandle,
      index: i + 1,
    });
    if (r.ok) okCount += 1;
  }
  onToast?.(okCount > 0 ? `Downloaded ${okCount} of ${valid.length} items` : 'Could not download media');
}
