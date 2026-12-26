import { useEffect, useState } from 'react';
import {
  ArrowBendUpLeft,
  BookmarkSimple,
  CaretLeft,
  CaretRight,
  Export,
  Heart,
  Play,
  Repeat,
  X,
} from '@phosphor-icons/react';
import type { PostMediaItem } from '../types';

export interface MediaLightboxPayload {
  items: PostMediaItem[];
  initialIndex: number;
  authorName?: string;
  authorHandle?: string;
  caption?: string;
  likes?: number;
  reposts?: number;
  replies?: number;
}

export function MediaLightbox({
  payload,
  onClose,
  onToast,
}: {
  payload: MediaLightboxPayload;
  onClose: () => void;
  onToast: (msg: string) => void;
}) {
  const [idx, setIdx] = useState(Math.max(0, Math.min(payload.items.length - 1, payload.initialIndex)));
  const [showChrome, setShowChrome] = useState(true);
  const [zoom, setZoom] = useState(1);
  const [liked, setLiked] = useState(false);
  const [reposted, setReposted] = useState(false);
  const [bookmarked, setBookmarked] = useState(false);
  const [dragY, setDragY] = useState(0);
  const [startDrag, setStartDrag] = useState<{ x: number; y: number } | null>(null);

  const cur = payload.items[idx];
  const total = payload.items.length;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
      if (e.key === 'ArrowRight' && idx < total - 1) { setIdx((v) => v + 1); setZoom(1); }
      if (e.key === 'ArrowLeft' && idx > 0) { setIdx((v) => v - 1); setZoom(1); }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [idx, total, onClose]);

  const scrimOpacity = Math.max(0.25, 1 - Math.abs(dragY) / 400);

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 120,
        background: `rgba(0,0,0,${scrimOpacity.toFixed(2)})`,
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'center',
        alignItems: 'center',
        touchAction: 'none',
      }}
      onPointerDown={(e) => setStartDrag({ x: e.clientX, y: e.clientY })}
      onPointerMove={(e) => {
        if (!startDrag || zoom > 1.05) return;
        const dy = e.clientY - startDrag.y;
        const dx = e.clientX - startDrag.x;
        if (Math.abs(dy) > Math.abs(dx) && Math.abs(dy) > 6) setDragY(dy);
      }}
      onPointerUp={(e) => {
        if (startDrag && zoom <= 1.05) {
          const dx = e.clientX - startDrag.x;
          const dy = e.clientY - startDrag.y;
          if (Math.abs(dy) > 120 && Math.abs(dy) > Math.abs(dx)) {
            onClose();
          } else if (dx <= -52 && idx < total - 1) {
            setIdx((v) => v + 1);
          } else if (dx >= 52 && idx > 0) {
            setIdx((v) => v - 1);
          }
        }
        setStartDrag(null);
        setDragY(0);
      }}
    >
      {/* Top chrome */}
      {showChrome && (
        <div
          style={{
            position: 'absolute',
            top: 0,
            left: 0,
            right: 0,
            zIndex: 5,
            background: 'rgba(0,0,0,0.62)',
            padding: '12px 14px',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
          }}
        >
          <button type="button" onClick={onClose} style={iconCircleStyle} aria-label="Close">
            <X size={18} weight="bold" />
          </button>
          {total > 1 ? (
            <span style={{ color: '#fff', fontSize: 13, fontWeight: 700, padding: '5px 12px', borderRadius: 99, background: 'rgba(32,34,40,0.85)' }}>
              {idx + 1} / {total}
            </span>
          ) : <span />}
          <div style={{ display: 'flex', gap: 8 }}>
            <button
              type="button"
              style={iconCircleStyle}
              onClick={() => { navigator.clipboard?.writeText(cur.url).catch(() => {}); onToast('Link copied'); }}
              aria-label="Save link"
            >
              <BookmarkSimple size={17} />
            </button>
            <button
              type="button"
              style={iconCircleStyle}
              onClick={() => {
                if (navigator.share) navigator.share({ url: cur.url, text: payload.caption || 'Kruz media' }).catch(() => {});
                else { navigator.clipboard?.writeText(cur.url).catch(() => {}); onToast('Copied media link'); }
              }}
              aria-label="Share"
            >
              <Export size={17} />
            </button>
          </div>
        </div>
      )}

      {/* Main slide */}
      <div
        style={{
          position: 'relative',
          width: '100%',
          height: '100%',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          transform: `translateY(${dragY}px) scale(${zoom})`,
          transition: startDrag ? 'none' : 'transform 180ms ease-out',
        }}
        onClick={() => setShowChrome((v) => !v)}
        onDoubleClick={(e) => {
          e.stopPropagation();
          setZoom((z) => (z > 1.2 ? 1 : 2.25));
        }}
      >
        <img
          src={cur.url}
          alt={cur.alt || `Media ${idx + 1}`}
          style={{ maxWidth: '100%', maxHeight: '100%', objectFit: 'contain', userSelect: 'none' }}
          draggable={false}
        />
        {cur.type === 'video' && (
          <div style={{ position: 'absolute', width: 58, height: 58, borderRadius: '50%', background: 'rgba(0,0,0,0.68)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            <Play size={26} weight="fill" />
          </div>
        )}
      </div>

      {total > 1 && idx > 0 && showChrome && (
        <button type="button" onClick={() => { setIdx((v) => v - 1); setZoom(1); }} style={{ ...iconCircleStyle, position: 'absolute', left: 12, top: '50%', transform: 'translateY(-50%)', zIndex: 4 }} aria-label="Previous">
          <CaretLeft size={20} weight="bold" />
        </button>
      )}
      {total > 1 && idx < total - 1 && showChrome && (
        <button type="button" onClick={() => { setIdx((v) => v + 1); setZoom(1); }} style={{ ...iconCircleStyle, position: 'absolute', right: 12, top: '50%', transform: 'translateY(-50%)', zIndex: 4 }} aria-label="Next">
          <CaretRight size={20} weight="bold" />
        </button>
      )}

      {/* Bottom chrome */}
      {showChrome && (
        <div
          style={{
            position: 'absolute',
            bottom: 0,
            left: 0,
            right: 0,
            zIndex: 5,
            background: 'rgba(0,0,0,0.72)',
            padding: '12px 16px calc(12px + var(--safe-bottom))',
            display: 'flex',
            flexDirection: 'column',
            gap: 10,
          }}
        >
          {total > 1 && (
            <div style={{ display: 'flex', justifyContent: 'center', gap: 6 }}>
              {payload.items.map((_, i) => (
                <span key={i} style={{ width: i === idx ? 18 : 6, height: 6, borderRadius: 99, background: i === idx ? '#FF4F04' : 'rgba(255,255,255,0.4)' }} />
              ))}
            </div>
          )}
          {(payload.authorName || payload.caption) && (
            <div>
              {payload.authorName && (
                <div style={{ display: 'flex', gap: 6, alignItems: 'center', color: '#fff', fontSize: 13.5, fontWeight: 700 }}>
                  <span>{payload.authorName}</span>
                  {payload.authorHandle && <span style={{ color: 'rgba(255,255,255,0.65)', fontWeight: 500 }}>@{payload.authorHandle}</span>}
                </div>
              )}
              {payload.caption && (
                <div style={{ color: 'rgba(255,255,255,0.88)', fontSize: 13, marginTop: 2 }}>{payload.caption}</div>
              )}
            </div>
          )}
          <div style={{ display: 'flex', justifyContent: 'space-around', alignItems: 'center', color: '#fff' }}>
            <button type="button" onClick={onClose} style={actStyle}><ArrowBendUpLeft size={19} /></button>
            <button type="button" onClick={() => setLiked((v) => !v)} style={{ ...actStyle, color: liked ? '#FF3040' : '#fff' }}>
              <Heart size={19} weight={liked ? 'fill' : 'regular'} />
            </button>
            <button type="button" onClick={() => setReposted((v) => !v)} style={{ ...actStyle, color: reposted ? '#10B981' : '#fff' }}>
              <Repeat size={19} weight={reposted ? 'bold' : 'regular'} />
            </button>
            <button type="button" onClick={() => setBookmarked((v) => !v)} style={{ ...actStyle, color: bookmarked ? '#FF4F04' : '#fff' }}>
              <BookmarkSimple size={19} weight={bookmarked ? 'fill' : 'regular'} />
            </button>
          </div>
        </div>
      )}
    </div>
  );
}

const iconCircleStyle: React.CSSProperties = {
  width: 36,
  height: 36,
  borderRadius: '50%',
  background: 'rgba(32,34,40,0.82)',
  color: '#FFFFFF',
  display: 'inline-flex',
  alignItems: 'center',
  justifyContent: 'center',
};

const actStyle: React.CSSProperties = {
  display: 'inline-flex',
  alignItems: 'center',
  gap: 5,
  color: '#FFFFFF',
  padding: 6,
};
