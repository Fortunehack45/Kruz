import { useEffect, useRef, useState } from 'react';
import { Image as ImageIcon, X } from '@phosphor-icons/react';
import { createStickerFromFile, removeStickerFromCollection, saveStickerToCollection, useStickers, type KruzStickerItem } from '../services/stickerStore';

type StickerShape = 'rounded' | 'circle' | 'square';

async function renderStickerBlob(
  imgEl: HTMLImageElement,
  shape: StickerShape,
  whiteBorder: boolean,
  caption: string,
): Promise<Blob | null> {
  const size = 512;
  const margin = 20;
  const border = whiteBorder ? 14 : 0;
  const inset = margin + border;

  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d');
  if (!ctx) return null;

  const drawShape = (x: number, y: number, w: number, h: number) => {
    ctx.beginPath();
    if (shape === 'circle') {
      ctx.arc(x + w / 2, y + h / 2, w / 2, 0, Math.PI * 2);
    } else {
      const r = shape === 'square' ? 18 : 76;
      ctx.roundRect(x, y, w, h, r);
    }
    ctx.closePath();
  };

  if (whiteBorder) {
    ctx.save();
    ctx.shadowColor = 'rgba(0,0,0,0.35)';
    ctx.shadowBlur = 12;
    ctx.shadowOffsetY = 4;
    ctx.fillStyle = '#FFFFFF';
    drawShape(margin, margin, size - margin * 2, size - margin * 2);
    ctx.fill();
    ctx.restore();
  }

  const minSide = Math.min(imgEl.naturalWidth, imgEl.naturalHeight);
  const sx = (imgEl.naturalWidth - minSide) / 2;
  const sy = (imgEl.naturalHeight - minSide) / 2;

  ctx.save();
  drawShape(inset, inset, size - inset * 2, size - inset * 2);
  ctx.clip();
  ctx.drawImage(imgEl, sx, sy, minSide, minSide, inset, inset, size - inset * 2, size - inset * 2);
  ctx.restore();

  const clean = caption.trim().slice(0, 26);
  if (clean) {
    ctx.font = '800 52px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'bottom';
    ctx.lineJoin = 'round';
    ctx.lineWidth = 10;
    ctx.strokeStyle = '#000000';
    ctx.strokeText(clean, size / 2, size - margin - 20);
    ctx.fillStyle = '#FFFFFF';
    ctx.fillText(clean, size / 2, size - margin - 20);
  }

  return new Promise((resolve) => canvas.toBlob((b) => resolve(b), 'image/png', 0.95));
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
  const [sourceUrl, setSourceUrl] = useState<string | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [shape, setShape] = useState<StickerShape>('rounded');
  const [whiteBorder, setWhiteBorder] = useState(true);
  const [caption, setCaption] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!sourceUrl) {
      setPreviewUrl(null);
      return;
    }
    let cancelled = false;
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.onload = () => {
      void renderStickerBlob(img, shape, whiteBorder, caption).then((blob) => {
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
  }, [sourceUrl, shape, whiteBorder, caption]);

  const handleSave = async () => {
    if (!sourceUrl || saving) return;
    setSaving(true);
    try {
      const img = new Image();
      img.crossOrigin = 'anonymous';
      await new Promise<void>((res, rej) => {
        img.onload = () => res();
        img.onerror = () => rej(new Error('load failed'));
        img.src = sourceUrl;
      });
      const blob = await renderStickerBlob(img, shape, whiteBorder, caption);
      if (!blob) {
        onToast?.('Could not render sticker');
        setSaving(false);
        return;
      }
      const { item, error } = await createStickerFromFile(blob, { title: caption.trim(), packName: 'My Stickers' });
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
    }
  };

  return (
    <div className="sheet-backdrop" style={{ zIndex: 290, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }} onClick={() => !saving && onClose()}>
      <div
        onClick={(e) => e.stopPropagation()}
        style={{
          width: '100%',
          maxWidth: 380,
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
          accept="image/*"
          style={{ display: 'none' }}
          onChange={(e) => {
            const f = e.target.files?.[0];
            if (!f) return;
            const u = URL.createObjectURL(f);
            setSourceUrl((prev) => {
              if (prev) URL.revokeObjectURL(prev);
              return u;
            });
          }}
        />

        <button
          type="button"
          onClick={() => fileRef.current?.click()}
          style={{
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
            gap: 8,
            overflow: 'hidden',
            cursor: 'pointer',
          }}
        >
          {previewUrl ? (
            <img src={previewUrl} alt="Sticker preview" style={{ width: '100%', height: '100%', objectFit: 'contain', padding: 8 }} />
          ) : (
            <>
              <ImageIcon size={28} color="var(--brand)" />
              <span style={{ fontSize: 13, fontWeight: 600, color: 'var(--ink-secondary)' }}>Tap to pick photo</span>
            </>
          )}
        </button>

        <div style={{ display: 'flex', gap: 8 }}>
          {(['rounded', 'circle', 'square'] as StickerShape[]).map((s) => (
            <button
              key={s}
              type="button"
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
          {saving ? 'Saving...' : 'Save to My Stickers'}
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
    <div className="sheet-backdrop" style={{ zIndex: 285, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }} onClick={onClose}>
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
