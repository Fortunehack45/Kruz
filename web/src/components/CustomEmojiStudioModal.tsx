import { useEffect, useRef, useState } from 'react';
import { BookmarkSimple, Sparkle, Trash, UploadSimple, X } from '@phosphor-icons/react';
import {
  deleteCustomEmoji,
  renameCustomEmoji,
  toggleSaveCustomEmoji,
  uploadCustomEmoji,
  useCustomEmojis,
  type CustomEmojiItem,
} from '../services/customEmojiStore';
import {
  drawMotionFrame,
  EMOJI_MOTION_PRESETS,
  renderMotionEmojiBlob,
  type EmojiMotionPreset,
} from '../utils/gifEncoder';

interface CustomEmojiStudioModalProps {
  onClose: () => void;
  onCreated: (emoji: CustomEmojiItem) => void;
  onToast: (msg: string) => void;
}

export function CustomEmojiStudioModal({ onClose, onCreated, onToast }: CustomEmojiStudioModalProps) {
  const fileRef = useRef<HTMLInputElement | null>(null);
  const darkPreviewRef = useRef<HTMLCanvasElement | null>(null);
  const lightPreviewRef = useRef<HTMLCanvasElement | null>(null);

  const [rawFile, setRawFile] = useState<File | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string>('');
  const [imgEl, setImgEl] = useState<HTMLImageElement | null>(null);
  const [isSourceAnimated, setIsSourceAnimated] = useState(false);
  const [motion, setMotion] = useState<EmojiMotionPreset>('static');
  const [shortcode, setShortcode] = useState('');
  const [visibility] = useState<'public' | 'private'>('private');
  const [publishing, setPublishing] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');

  useEffect(() => {
    return () => {
      if (previewUrl) URL.revokeObjectURL(previewUrl);
    };
  }, [previewUrl]);

  // Live animated canvas preview for static images with motion presets
  useEffect(() => {
    if (!imgEl || isSourceAnimated) return;
    let raf = 0;
    const start = performance.now();
    const durationMs = motion === 'shake' ? 600 : motion === 'spin' ? 1100 : 900;

    const tick = (now: number) => {
      const t = motion === 'static' ? 0 : ((now - start) % durationMs) / durationMs;
      const srcW = imgEl.naturalWidth || imgEl.width || 128;
      const srcH = imgEl.naturalHeight || imgEl.height || 128;
      if (darkPreviewRef.current) {
        const ctx = darkPreviewRef.current.getContext('2d');
        if (ctx) drawMotionFrame(ctx, imgEl, srcW, srcH, motion, t, 64);
      }
      if (lightPreviewRef.current) {
        const ctx = lightPreviewRef.current.getContext('2d');
        if (ctx) drawMotionFrame(ctx, imgEl, srcW, srcH, motion, t, 64);
      }
      if (motion !== 'static') raf = requestAnimationFrame(tick);
    };
    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, [imgEl, motion, isSourceAnimated]);

  const handlePickFile = async (file?: File) => {
    if (!file) return;
    setErrorMsg('');
    if (!file.type.startsWith('image/')) {
      setErrorMsg('Pick a PNG, JPG, WebP, or animated GIF.');
      return;
    }
    if (file.size > 4 * 1024 * 1024) {
      setErrorMsg('File is too large (max 4 MB).');
      return;
    }
    const url = URL.createObjectURL(file);
    if (previewUrl) URL.revokeObjectURL(previewUrl);
    setRawFile(file);
    setPreviewUrl(url);

    // Suggest clean shortcode from filename
    if (!shortcode) {
      const stem = file.name.replace(/\.[^.]+$/, '').toLowerCase().replace(/[^a-z0-9_]+/g, '_').replace(/^_+|_+$/g, '').slice(0, 24);
      if (stem.length >= 2) setShortcode(stem);
    }

    const isGif = file.type === 'image/gif' || file.name.toLowerCase().endsWith('.gif');
    let animated = isGif;
    if (!animated && file.type === 'image/webp') {
      try {
        const buf = new Uint8Array(await file.slice(0, 512).arrayBuffer());
        const head = new TextDecoder().decode(buf);
        if (head.includes('ANIM')) animated = true;
      } catch {}
    }
    setIsSourceAnimated(animated);
    if (animated) setMotion('static');

    const im = new Image();
    im.onload = () => setImgEl(im);
    im.src = url;
  };

  const handlePublish = async () => {
    if (!rawFile || publishing) return;
    const clean = shortcode.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 32);
    if (clean.length < 2) {
      setErrorMsg('Name your emoji (2 to 32 letters, numbers, or _).');
      return;
    }
    setPublishing(true);
    setErrorMsg('');
    try {
      let blob: Blob = rawFile;
      let format: 'png' | 'webp' | 'gif' = rawFile.type === 'image/gif' ? 'gif' : rawFile.type === 'image/webp' ? 'webp' : 'png';
      let isAnimated = isSourceAnimated;

      if (!isSourceAnimated && imgEl) {
        const rendered = await renderMotionEmojiBlob(imgEl, motion, 128);
        blob = rendered.blob;
        format = rendered.format;
        isAnimated = rendered.isAnimated;
      }

      if (blob.size > 2 * 1024 * 1024) {
        setErrorMsg('Encoded emoji exceeds 2 MB. Try a simpler image or shorter GIF.');
        setPublishing(false);
        return;
      }

      const res = await uploadCustomEmoji({ blob, shortcode: clean, format, isAnimated, visibility });
      if (!res.ok || !res.emoji) {
        setErrorMsg(res.error || 'Could not publish emoji.');
        setPublishing(false);
        return;
      }
      onToast(`Published :${res.emoji.shortcode}:`);
      onCreated(res.emoji);
      onClose();
    } catch (e: any) {
      setErrorMsg(e?.message || 'Could not create emoji.');
    } finally {
      setPublishing(false);
    }
  };

  return (
    <div className="sheet-backdrop" style={{ zIndex: 280 }} onClick={onClose}>
      <div className="sheet-panel" style={{ maxWidth: 500, margin: '0 auto' }} onClick={(e) => e.stopPropagation()}>
        <div className="sheet-handle" />
        <div className="sheet-header">
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <Sparkle size={18} weight="fill" color="var(--brand)" />
            <span className="sheet-title">Create custom emoji</span>
          </div>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="Close">
            <X size={18} weight="bold" />
          </button>
        </div>

        <div className="sheet-body">
          <input
            ref={fileRef}
            type="file"
            accept="image/png,image/jpeg,image/webp,image/gif"
            style={{ display: 'none' }}
            onChange={(e) => void handlePickFile(e.target.files?.[0])}
          />

          {!previewUrl ? (
            <button
              type="button"
              onClick={() => fileRef.current?.click()}
              style={{
                width: '100%',
                minHeight: 150,
                borderRadius: 16,
                background: 'var(--bg-subtle)',
                border: '1.5px dashed var(--border-strong)',
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'center',
                justifyContent: 'center',
                gap: 8,
                padding: 20,
                color: 'var(--ink-primary)',
              }}
            >
              <UploadSimple size={26} weight="bold" color="var(--brand)" />
              <strong style={{ fontSize: 14.5 }}>Upload image or animated GIF</strong>
              <span style={{ fontSize: 12, color: 'var(--ink-muted)', textAlign: 'center' }}>
                PNG, JPG, WebP, or GIF. Static images can be animated with motion presets.
              </span>
            </button>
          ) : (
            <>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
                <div style={{ borderRadius: 14, background: '#0F1116', padding: 14, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 8 }}>
                  {isSourceAnimated ? (
                    <img src={previewUrl} alt="" style={{ width: 56, height: 56, objectFit: 'contain' }} />
                  ) : (
                    <canvas ref={darkPreviewRef} width={64} height={64} style={{ width: 56, height: 56 }} />
                  )}
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6, color: '#FFFFFF', fontSize: 12 }}>
                    <img src={previewUrl} alt="" style={{ width: 18, height: 18, objectFit: 'contain', display: isSourceAnimated ? 'block' : 'none' }} />
                    <span>Dark preview</span>
                  </div>
                </div>
                <div style={{ borderRadius: 14, background: '#F4F5F7', padding: 14, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 8 }}>
                  {isSourceAnimated ? (
                    <img src={previewUrl} alt="" style={{ width: 56, height: 56, objectFit: 'contain' }} />
                  ) : (
                    <canvas ref={lightPreviewRef} width={64} height={64} style={{ width: 56, height: 56 }} />
                  )}
                  <span style={{ color: '#111827', fontSize: 12 }}>Light preview</span>
                </div>
              </div>

              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <span style={{ fontSize: 12, color: 'var(--ink-muted)', fontWeight: 600 }}>
                  {isSourceAnimated ? 'Animated GIF/WebP preserved' : 'Motion preset'}
                </span>
                <button
                  type="button"
                  onClick={() => fileRef.current?.click()}
                  style={{ fontSize: 12, fontWeight: 700, color: 'var(--brand)' }}
                >
                  Change image
                </button>
              </div>

              {!isSourceAnimated && (
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                  {EMOJI_MOTION_PRESETS.map((pr) => {
                    const active = motion === pr.id;
                    return (
                      <button
                        key={pr.id}
                        type="button"
                        className={`chip ${active ? 'active' : ''}`}
                        onClick={() => setMotion(pr.id)}
                      >
                        {pr.label}
                      </button>
                    );
                  })}
                </div>
              )}
            </>
          )}

          <div>
            <label style={{ fontSize: 12, fontWeight: 700, color: 'var(--ink-secondary)', display: 'block', marginBottom: 6 }}>
              Shortcode
            </label>
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: 4,
                height: 44,
                borderRadius: 12,
                background: 'var(--bg-subtle)',
                border: '1px solid var(--border-hairline)',
                padding: '0 12px',
              }}
            >
              <span style={{ color: 'var(--ink-muted)', fontWeight: 700 }}>:</span>
              <input
                value={shortcode}
                onChange={(e) => setShortcode(e.target.value.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 32))}
                placeholder="campus_hype"
                style={{ flex: 1, background: 'transparent', border: 'none', outline: 'none', color: 'var(--ink-primary)', fontSize: 14, fontWeight: 600 }}
              />
              <span style={{ color: 'var(--ink-muted)', fontWeight: 700 }}>:</span>
            </div>
          </div>

          <div style={{ fontSize: 12, color: 'var(--ink-muted)', lineHeight: 1.45 }}>
            Owned by you. Automatically opened to Premium+ peers in your 1:1 DMs; other Premium+ users can copy it from posts.
          </div>

          {errorMsg && (
            <div style={{ fontSize: 12.5, color: 'var(--crimson)', fontWeight: 600 }}>{errorMsg}</div>
          )}

          <button
            type="button"
            className="btn-primary"
            disabled={!rawFile || publishing || shortcode.length < 2}
            onClick={() => void handlePublish()}
            style={{ width: '100%', height: 46, borderRadius: 999, fontSize: 14.5 }}
          >
            {publishing ? 'Publishing…' : isSourceAnimated || motion !== 'static' ? 'Publish animated emoji' : 'Publish emoji'}
          </button>
        </div>
      </div>
    </div>
  );
}

export function EmojiInspectorModal({
  emoji,
  onClose,
  onToast,
}: {
  emoji: CustomEmojiItem;
  onClose: () => void;
  onToast?: (msg: string) => void;
}) {
  const { isPremium } = useCustomEmojis();
  const [saved, setSaved] = useState(emoji.isSaved);
  const [currentName, setCurrentName] = useState(emoji.shortcode);
  const [editingName, setEditingName] = useState(false);
  const [nameDraft, setNameDraft] = useState(emoji.shortcode);
  const [busy, setBusy] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');

  return (
    <div className="sheet-backdrop" style={{ zIndex: 285 }} onClick={onClose}>
      <div className="sheet-panel" style={{ maxWidth: 420, margin: '0 auto' }} onClick={(e) => e.stopPropagation()}>
        <div className="sheet-handle" />
        <div className="sheet-body" style={{ alignItems: 'center', textAlign: 'center', gap: 12 }}>
          <img src={emoji.imageUrl} alt={currentName} style={{ width: 88, height: 88, objectFit: 'contain' }} />
          {editingName ? (
            <div style={{ display: 'flex', gap: 8, width: '100%', alignItems: 'center' }}>
              <input
                value={nameDraft}
                onChange={(e) => setNameDraft(e.target.value.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 32))}
                placeholder="emoji_name"
                style={{
                  flex: 1,
                  height: 40,
                  borderRadius: 10,
                  border: '1px solid var(--brand)',
                  background: 'var(--bg-subtle)',
                  color: 'var(--ink-primary)',
                  padding: '0 12px',
                  fontSize: 14,
                  fontWeight: 700,
                }}
              />
              <button
                type="button"
                className="btn-primary"
                disabled={busy || nameDraft.length < 2}
                onClick={async () => {
                  setBusy(true);
                  setErrorMsg('');
                  const res = await renameCustomEmoji(emoji.id, nameDraft);
                  setBusy(false);
                  if (res.ok && res.emoji) {
                    setCurrentName(res.emoji.shortcode);
                    setEditingName(false);
                    onToast?.(`Renamed to ${res.emoji.shortcode}`);
                  } else {
                    setErrorMsg(res.error || 'Could not rename emoji.');
                  }
                }}
                style={{ height: 40, padding: '0 14px', borderRadius: 10, fontSize: 13 }}
              >
                Save
              </button>
            </div>
          ) : (
            <div>
              <strong style={{ fontSize: 18, fontWeight: 800 }}>{currentName}</strong>
              <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', marginTop: 3 }}>
                {emoji.isAnimated ? 'Animated emoji' : 'Custom emoji'} · by @{emoji.creatorHandle}
              </div>
            </div>
          )}
          {errorMsg && <div style={{ fontSize: 12, color: 'var(--crimson)', fontWeight: 600 }}>{errorMsg}</div>}
          {!emoji.isMine && !isPremium && (
            <div style={{ fontSize: 12.5, color: 'var(--brand)', fontWeight: 600 }}>
              Kruz Premium required to copy and use custom emojis
            </div>
          )}
          <div style={{ display: 'flex', gap: 10, width: '100%' }}>
            {emoji.isMine ? (
              <>
                <button
                  type="button"
                  className="r-chip"
                  disabled={busy}
                  onClick={() => {
                    setEditingName((v) => !v);
                    setNameDraft(currentName);
                    setErrorMsg('');
                  }}
                  style={{ flex: 1, height: 42, borderRadius: 999, fontWeight: 700 }}
                >
                  {editingName ? 'Cancel' : 'Rename'}
                </button>
                <button
                  type="button"
                  className="btn-danger"
                  disabled={busy}
                  onClick={async () => {
                    setBusy(true);
                    const ok = await deleteCustomEmoji(emoji.id);
                    setBusy(false);
                    if (ok) {
                      onToast?.(`Deleted ${currentName}`);
                      onClose();
                    }
                  }}
                  style={{ width: 42, height: 42, borderRadius: 999, display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                  aria-label="Delete emoji"
                >
                  <Trash size={16} weight="bold" />
                </button>
              </>
            ) : isPremium ? (
              <button
                type="button"
                className="btn-primary"
                disabled={busy}
                onClick={async () => {
                  setBusy(true);
                  const next = await toggleSaveCustomEmoji(emoji);
                  setBusy(false);
                  if (next !== null) {
                    setSaved(next);
                    onToast?.(next ? `Copied ${currentName}` : `Removed ${currentName}`);
                  } else {
                    setErrorMsg('Kruz Premium required to copy custom emojis.');
                  }
                }}
                style={{ flex: 1, height: 42, borderRadius: 999, display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 6 }}
              >
                <BookmarkSimple size={16} weight={saved ? 'fill' : 'regular'} />
                {saved ? 'Saved' : 'Copy & Save'}
              </button>
            ) : (
              <button type="button" className="r-chip" onClick={onClose} style={{ flex: 1, height: 42, borderRadius: 999, fontWeight: 700 }}>
                Close
              </button>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
