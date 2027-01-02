import { useEffect, useRef, useState } from 'react';
import { Image as ImageIcon, X } from '@phosphor-icons/react';
import {
  createStickerFromFile,
  removeStickerFromCollection,
  saveStickerToCollection,
  useStickers,
  type KruzStickerItem,
} from '../services/stickerStore';
import { encodeAnimatedGif } from '../utils/gifEncoder';

type StickerShape = 'rounded' | 'circle' | 'square';

function drawStickerFrame(
  ctx: CanvasRenderingContext2D,
  source: CanvasImageSource,
  srcW: number,
  srcH: number,
  outSize: number,
  shape: StickerShape,
  whiteBorder: boolean,
  caption: string,
) {
  const s = outSize / 512;
  const margin = 20 * s;
  const border = whiteBorder ? 14 * s : 0;
  const inset = margin + border;

  ctx.clearRect(0, 0, outSize, outSize);

  const drawShape = (x: number, y: number, w: number, h: number) => {
    ctx.beginPath();
    if (shape === 'circle') {
      ctx.arc(x + w / 2, y + h / 2, w / 2, 0, Math.PI * 2);
    } else {
      const r = (shape === 'square' ? 18 : 76) * s;
      ctx.roundRect(x, y, w, h, r);
    }
    ctx.closePath();
  };

  if (whiteBorder) {
    ctx.save();
    ctx.shadowColor = 'rgba(0,0,0,0.35)';
    ctx.shadowBlur = 12 * s;
    ctx.shadowOffsetY = 4 * s;
    ctx.fillStyle = '#FFFFFF';
    drawShape(margin, margin, outSize - margin * 2, outSize - margin * 2);
    ctx.fill();
    ctx.restore();
  }

  const minSide = Math.min(srcW, srcH);
  const sx = (srcW - minSide) / 2;
  const sy = (srcH - minSide) / 2;

  ctx.save();
  drawShape(inset, inset, outSize - inset * 2, outSize - inset * 2);
  ctx.clip();
  ctx.drawImage(source, sx, sy, minSide, minSide, inset, inset, outSize - inset * 2, outSize - inset * 2);
  ctx.restore();

  const clean = caption.trim().slice(0, 26);
  if (clean) {
    const fontSize = Math.round(outSize * 0.105);
    ctx.font = `800 ${fontSize}px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'bottom';
    ctx.lineJoin = 'round';
    ctx.lineWidth = Math.max(2, Math.round(outSize * 0.02));
    ctx.strokeStyle = '#000000';
    ctx.strokeText(clean, outSize / 2, outSize - margin - 20 * s);
    ctx.fillStyle = '#FFFFFF';
    ctx.fillText(clean, outSize / 2, outSize - margin - 20 * s);
  }
}

async function renderPhotoStickerBlob(
  imgEl: HTMLImageElement,
  shape: StickerShape,
  whiteBorder: boolean,
  caption: string,
  outSize = 512,
): Promise<Blob | null> {
  const canvas = document.createElement('canvas');
  canvas.width = outSize;
  canvas.height = outSize;
  const ctx = canvas.getContext('2d');
  if (!ctx) return null;
  drawStickerFrame(ctx, imgEl, imgEl.naturalWidth, imgEl.naturalHeight, outSize, shape, whiteBorder, caption);
  return new Promise((resolve) => canvas.toBlob((b) => resolve(b), 'image/png', 0.94));
}

async function encodeVideoStickerGif(
  videoUrl: string,
  startSec: number,
  clipSec: number,
  shape: StickerShape,
  whiteBorder: boolean,
  caption: string,
  onProgress: (pct: number) => void,
): Promise<Blob | null> {
  const safeClip = Math.max(0.5, Math.min(10, clipSec));
  const frameCount = Math.max(8, Math.min(48, Math.round(safeClip * 6)));
  const delayCs = Math.max(6, Math.min(25, Math.round((safeClip / frameCount) * 100)));
  const outSize = 240;

  const video = document.createElement('video');
  video.muted = true;
  video.playsInline = true;
  video.crossOrigin = 'anonymous';
  video.preload = 'auto';
  video.src = videoUrl;

  await new Promise<void>((resolve, reject) => {
    const onLoaded = () => resolve();
    const onErr = () => reject(new Error('Could not load video'));
    video.addEventListener('loadedmetadata', onLoaded, { once: true });
    video.addEventListener('error', onErr, { once: true });
  });

  const srcW = video.videoWidth || 240;
  const srcH = video.videoHeight || 240;
  const canvas = document.createElement('canvas');
  canvas.width = outSize;
  canvas.height = outSize;
  const ctx = canvas.getContext('2d', { willReadFrequently: true });
  if (!ctx) return null;

  const frames: ImageData[] = [];
  for (let i = 0; i < frameCount; i++) {
    const targetTime = Math.min(
      Math.max(0, video.duration - 0.05),
      Math.max(0, startSec) + (i / frameCount) * safeClip,
    );
    await new Promise<void>((resolve) => {
      const done = () => resolve();
      video.addEventListener('seeked', done, { once: true });
      video.currentTime = targetTime;
      window.setTimeout(done, 450);
    });
    drawStickerFrame(ctx, video, srcW, srcH, outSize, shape, whiteBorder, caption);
    frames.push(ctx.getImageData(0, 0, outSize, outSize));
    onProgress(Math.round(((i + 1) / frameCount) * 100));
  }

  return encodeAnimatedGif(frames, delayCs);
}

export function StickerCreatorModal({
  onCreated,
  onClose,
  onToast,
}: {
  onCreated: (item: KruzStickerItem) => void;
  onClose: () => void;
  onToast?: (msg: string) => void;
}) {
  const fileRef = useRef<HTMLInputElement | null>(null);
  const loadedImgRef = useRef<HTMLImageElement | null>(null);

  const [sourceUrl, setSourceUrl] = useState<string | null>(null);
  const [isVideo, setIsVideo] = useState(false);
  const [videoDuration, setVideoDuration] = useState(0);
  const [trimStart, setTrimStart] = useState(0);
  const [clipSec, setClipSec] = useState(10);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [shape, setShape] = useState<StickerShape>('rounded');
  const [whiteBorder, setWhiteBorder] = useState(true);
  const [caption, setCaption] = useState('');
  const [saving, setSaving] = useState(false);
  const [progressPct, setProgressPct] = useState(0);

  // Clean up object URLs on unmount / replace
  useEffect(() => {
    return () => {
      if (sourceUrl) URL.revokeObjectURL(sourceUrl);
    };
  }, [sourceUrl]);

  // Cache photo HTMLImageElement once per file (never re-decodes on caption typing)
  useEffect(() => {
    if (!sourceUrl || isVideo) {
      loadedImgRef.current = null;
      setPreviewUrl(null);
      return;
    }
    let cancelled = false;
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.onload = () => {
      if (cancelled) return;
      loadedImgRef.current = img;
      void renderPhotoStickerBlob(img, shape, whiteBorder, caption, 384).then((blob) => {
        if (cancelled || !blob) return;
        const nextUrl = URL.createObjectURL(blob);
        setPreviewUrl((prev) => {
          if (prev) URL.revokeObjectURL(prev);
          return nextUrl;
        });
      });
    };
    img.src = sourceUrl;
    return () => {
      cancelled = true;
    };
  }, [sourceUrl, isVideo]);

  // Re-render debounced photo preview on shape/border/caption edits using cached HTMLImageElement
  useEffect(() => {
    const img = loadedImgRef.current;
    if (!img || isVideo) return;
    let cancelled = false;
    const timer = window.setTimeout(() => {
      void renderPhotoStickerBlob(img, shape, whiteBorder, caption, 384).then((blob) => {
        if (cancelled || !blob) return;
        const nextUrl = URL.createObjectURL(blob);
        setPreviewUrl((prev) => {
          if (prev) URL.revokeObjectURL(prev);
          return nextUrl;
        });
      });
    }, 90);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [shape, whiteBorder, caption, isVideo]);

  const handleSave = async () => {
    if (!sourceUrl || saving) return;
    setSaving(true);
    setProgressPct(0);
    try {
      let blob: Blob | null = null;
      if (isVideo) {
        blob = await encodeVideoStickerGif(sourceUrl, trimStart, clipSec, shape, whiteBorder, caption, setProgressPct);
      } else if (loadedImgRef.current) {
        blob = await renderPhotoStickerBlob(loadedImgRef.current, shape, whiteBorder, caption, 512);
      }
      if (!blob) {
        onToast?.('Could not render sticker');
        setSaving(false);
        return;
      }
      const { item, error } = await createStickerFromFile(blob, {
        title: caption.trim(),
        packName: 'My Stickers',
        isAnimated: isVideo,
      });
      if (error || !item) {
        onToast?.(error || 'Could not save sticker');
      } else {
        onToast?.('Sticker added to My Stickers');
        onCreated(item);
      }
    } catch {
      onToast?.('Could not create sticker');
    } finally {
      setSaving(false);
      setProgressPct(0);
    }
  };

  const shapeBorderRadius = shape === 'circle' ? '50%' : shape === 'square' ? 8 : 26;

  return (
    <div
      className="sheet-backdrop"
      style={{ zIndex: 290, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }}
      onClick={() => !saving && onClose()}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        style={{
          width: '100%',
          maxWidth: 380,
          maxHeight: '90vh',
          overflowY: 'auto',
          borderRadius: 22,
          background: 'var(--bg-subtle)',
          border: '1px solid var(--border-hairline)',
          padding: 18,
          display: 'flex',
          flexDirection: 'column',
          gap: 12,
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <strong style={{ fontSize: 17, color: 'var(--ink-primary)' }}>Create Sticker</strong>
          <button type="button" onClick={() => !saving && onClose()} aria-label="Close" style={{ color: 'var(--ink-secondary)' }}>
            <X size={18} weight="bold" />
          </button>
        </div>

        <input
          ref={fileRef}
          type="file"
          accept="image/*,video/*"
          style={{ display: 'none' }}
          onChange={(e) => {
            const f = e.target.files?.[0];
            if (!f) return;
            const nextIsVid = f.type.startsWith('video/') || /\.(mp4|mov|webm|m4v|mkv)$/i.test(f.name);
            const u = URL.createObjectURL(f);
            setIsVideo(nextIsVid);
            setTrimStart(0);
            setVideoDuration(0);
            setClipSec(10);
            setSourceUrl((prev) => {
              if (prev) URL.revokeObjectURL(prev);
              return u;
            });
          }}
        />

        <button
          type="button"
          onClick={() => !saving && fileRef.current?.click()}
          style={{
            position: 'relative',
            width: 176,
            height: 176,
            alignSelf: 'center',
            borderRadius: 18,
            background: 'var(--bg-card)',
            border: '1px solid var(--border-hairline)',
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            justifyContent: 'center',
            gap: 6,
            overflow: 'hidden',
            cursor: 'pointer',
            padding: 8,
          }}
        >
          {isVideo && sourceUrl ? (
            <>
              <div
                style={{
                  position: 'relative',
                  width: '100%',
                  height: '100%',
                  borderRadius: shapeBorderRadius,
                  overflow: 'hidden',
                  border: whiteBorder ? '5px solid #FFFFFF' : 'none',
                  boxShadow: whiteBorder ? '0 3px 10px rgba(0,0,0,0.35)' : 'none',
                }}
              >
                <video
                  src={sourceUrl}
                  autoPlay
                  loop
                  muted
                  playsInline
                  onLoadedMetadata={(e) => {
                    const dur = e.currentTarget.duration || 0;
                    setVideoDuration(dur);
                    setClipSec(Math.max(0.5, Math.min(dur || 10, 10)));
                  }}
                  style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }}
                />
                {caption.trim() && (
                  <div
                    style={{
                      position: 'absolute',
                      left: 6,
                      right: 6,
                      bottom: 8,
                      fontSize: 15,
                      fontWeight: 900,
                      color: '#FFFFFF',
                      textAlign: 'center',
                      textShadow: '0 0 3px #000, 0 1px 4px #000',
                      overflow: 'hidden',
                      whiteSpace: 'nowrap',
                      textOverflow: 'ellipsis',
                    }}
                  >
                    {caption.trim().slice(0, 26)}
                  </div>
                )}
              </div>
              <span
                style={{
                  position: 'absolute',
                  top: 8,
                  left: '50%',
                  transform: 'translateX(-50%)',
                  background: 'rgba(0,0,0,0.78)',
                  color: '#FFFFFF',
                  fontSize: 9.5,
                  fontWeight: 800,
                  borderRadius: 99,
                  padding: '2px 8px',
                  whiteSpace: 'nowrap',
                }}
              >
                ANIMATED · {clipSec.toFixed(1)}s
              </span>
            </>
          ) : previewUrl ? (
            <img src={previewUrl} alt="Sticker preview" style={{ width: '100%', height: '100%', objectFit: 'contain' }} />
          ) : (
            <>
              <ImageIcon size={28} color="var(--brand)" />
              <span style={{ fontSize: 12.5, fontWeight: 600, color: 'var(--ink-secondary)', textAlign: 'center' }}>
                Tap to pick photo or video
              </span>
              <span style={{ fontSize: 11, color: 'var(--ink-muted)' }}>Videos up to 10s</span>
            </>
          )}
        </button>

        {isVideo && sourceUrl && videoDuration > 10 && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 6, padding: '10px 12px', borderRadius: 12, background: 'var(--bg-card)' }}>
            <strong style={{ fontSize: 12, color: 'var(--ink-primary)' }}>Short video sticker (trim up to 10s)</strong>
            <label style={{ fontSize: 11.5, color: 'var(--ink-muted)', display: 'flex', flexDirection: 'column', gap: 3 }}>
              Start: {trimStart.toFixed(1)}s
              <input
                type="range"
                min={0}
                max={Math.max(0.1, videoDuration - clipSec)}
                step={0.1}
                value={trimStart}
                disabled={saving}
                onChange={(e) => setTrimStart(Number(e.target.value))}
              />
            </label>
            <label style={{ fontSize: 11.5, color: 'var(--ink-muted)', display: 'flex', flexDirection: 'column', gap: 3 }}>
              Length: {clipSec.toFixed(1)}s
              <input
                type="range"
                min={1}
                max={10}
                step={0.1}
                value={clipSec}
                disabled={saving}
                onChange={(e) => {
                  const nextLen = Number(e.target.value);
                  setClipSec(nextLen);
                  if (trimStart > videoDuration - nextLen) setTrimStart(Math.max(0, videoDuration - nextLen));
                }}
              />
            </label>
          </div>
        )}

        <div style={{ display: 'flex', gap: 8 }}>
          {(['rounded', 'circle', 'square'] as StickerShape[]).map((s) => (
            <button
              key={s}
              type="button"
              disabled={saving}
              onClick={() => setShape(s)}
              style={{
                flex: 1,
                padding: '8px 0',
                borderRadius: 10,
                background: shape === s ? 'var(--brand)' : 'var(--bg-card)',
                color: shape === s ? '#FFFFFF' : 'var(--ink-secondary)',
                fontSize: 12,
                fontWeight: 700,
                textTransform: 'capitalize',
              }}
            >
              {s}
            </button>
          ))}
        </div>

        <button
          type="button"
          disabled={saving}
          onClick={() => setWhiteBorder((v) => !v)}
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '9px 12px',
            borderRadius: 10,
            background: 'var(--bg-card)',
            color: 'var(--ink-primary)',
            fontSize: 13,
            fontWeight: 600,
          }}
        >
          <span>White sticker outline</span>
          <strong style={{ color: whiteBorder ? 'var(--brand)' : 'var(--ink-muted)', fontSize: 12 }}>
            {whiteBorder ? 'ON' : 'OFF'}
          </strong>
        </button>

        <input
          type="text"
          value={caption}
          maxLength={26}
          disabled={saving}
          onChange={(e) => setCaption(e.target.value)}
          placeholder="Optional sticker text (e.g. LMAO)"
          style={{
            width: '100%',
            padding: '10px 12px',
            borderRadius: 12,
            background: 'var(--bg-card)',
            border: '1px solid var(--border-hairline)',
            color: 'var(--ink-primary)',
            fontSize: 13.5,
          }}
        />

        <button
          type="button"
          disabled={!sourceUrl || saving}
          onClick={() => void handleSave()}
          style={{
            width: '100%',
            padding: '11px 0',
            borderRadius: 99,
            background: sourceUrl && !saving ? 'var(--brand)' : 'var(--bg-card)',
            color: sourceUrl && !saving ? '#FFFFFF' : 'var(--ink-muted)',
            fontSize: 14,
            fontWeight: 800,
            cursor: sourceUrl && !saving ? 'pointer' : 'not-allowed',
          }}
        >
          {saving
            ? isVideo && progressPct > 0 && progressPct < 100
              ? `Creating sticker... ${progressPct}%`
              : 'Saving...'
            : 'Save to My Stickers'}
        </button>
      </div>
    </div>
  );
}

export function StickerInfoModal({
  stickerId,
  imageUrl,
  title = '',
  packName = 'Kruz Stickers',
  creatorHandle,
  onClose,
  onToast,
}: {
  stickerId?: string | null;
  imageUrl: string;
  title?: string;
  packName?: string;
  creatorHandle?: string;
  onClose: () => void;
  onToast?: (msg: string) => void;
}) {
  const { myStickers } = useStickers();
  const existing = myStickers.find((s) => (stickerId && s.id === stickerId) || s.imageUrl === imageUrl);
  const [busy, setBusy] = useState(false);

  const toggleSave = async () => {
    if (busy) return;
    setBusy(true);
    if (existing) {
      const res = await removeStickerFromCollection(existing.id);
      if (res.ok) {
        onToast?.('Removed from My Stickers');
        onClose();
      } else {
        onToast?.(res.error || 'Could not remove sticker');
      }
    } else {
      const res = await saveStickerToCollection({ stickerId, imageUrl, title, packName });
      if (res.item) {
        onToast?.('Added to My Stickers');
        onClose();
      } else {
        onToast?.(res.error || 'Could not save sticker');
      }
    }
    setBusy(false);
  };

  return (
    <div
      className="sheet-backdrop"
      style={{ zIndex: 285, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }}
      onClick={onClose}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        style={{
          width: '100%',
          maxWidth: 340,
          borderRadius: 22,
          background: 'var(--bg-subtle)',
          border: '1px solid var(--border-hairline)',
          padding: 20,
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          gap: 12,
          textAlign: 'center',
        }}
      >
        <img src={imageUrl} alt={title || 'Sticker'} style={{ width: 156, height: 156, objectFit: 'contain' }} />
        <strong style={{ fontSize: 16, color: 'var(--ink-primary)' }}>{title || packName || 'Sticker'}</strong>
        {creatorHandle && <span style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>Created by @{creatorHandle}</span>}
        <button
          type="button"
          disabled={busy}
          onClick={() => void toggleSave()}
          style={{
            width: '100%',
            padding: '12px 0',
            borderRadius: 99,
            background: existing ? 'var(--bg-card)' : 'var(--brand)',
            border: existing ? '1px solid var(--border-hairline)' : 'none',
            color: existing ? '#EF4444' : '#FFFFFF',
            fontSize: 14,
            fontWeight: 800,
          }}
        >
          {busy ? 'Please wait...' : existing ? 'Remove from My Stickers' : 'Add to My Stickers'}
        </button>
      </div>
    </div>
  );
}
