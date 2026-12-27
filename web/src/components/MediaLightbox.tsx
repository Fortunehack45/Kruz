import { useEffect, useState } from 'react';
import {
  ArrowBendUpLeft,
  BookmarkSimple,
  CaretLeft,
  CaretRight,
  Export,
  Heart,
  Repeat,
  X,
} from '@phosphor-icons/react';
import type { PostMediaItem } from '../types';
import { nativeShareUrl, postShareUrl } from '../services/shareLinks';

export interface MediaLightboxPayload {
  items: PostMediaItem[];
  initialIndex: number;
  postId?: string;
  authorName?: string;
  authorHandle?: string;
  caption?: string;
  likes?: number;
  reposts?: number;
  replies?: number;
  liked?: boolean;
  reposted?: boolean;
  bookmarked?: boolean;
}

export function MediaLightbox({
  payload,
  onToggleLike,
  onToggleRepost,
  onToggleBookmark,
  onOpenProfile,
  onClose,
  onToast,
}: {
  payload: MediaLightboxPayload;
  onToggleLike?: (postId: string) => void;
  onToggleRepost?: (postId: string) => void;
  onToggleBookmark?: (postId: string) => void;
  onOpenProfile?: (handle: string) => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}) {
  const [idx, setIdx] = useState(Math.max(0, Math.min(payload.items.length - 1, payload.initialIndex)));
  const [showChrome, setShowChrome] = useState(true);
  const [zoom, setZoom] = useState(1);
  const [liked, setLiked] = useState(Boolean(payload.liked));
  const [reposted, setReposted] = useState(Boolean(payload.reposted));
  const [bookmarked, setBookmarked] = useState(Boolean(payload.bookmarked));
  const [dragY, setDragY] = useState(0);
  const [startDrag, setStartDrag] = useState<{ x: number; y: number } | null>(null);

  useEffect(() => {
    setLiked(Boolean(payload.liked));
    setReposted(Boolean(payload.reposted));
    setBookmarked(Boolean(payload.bookmarked));
  }, [payload.postId, payload.liked, payload.reposted, payload.bookmarked]);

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
  const liveLikes = Math.max(0, (payload.likes ?? 0) + (liked && !payload.liked ? 1 : !liked && payload.liked ? -1 : 0));
  const liveReposts = Math.max(0, (payload.reposts ?? 0) + (reposted && !payload.reposted ? 1 : !reposted && payload.reposted ? -1 : 0));
  const liveReplies = Math.max(0, payload.replies ?? 0);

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
              style={{ ...iconCircleStyle, color: bookmarked ? '#FF4F04' : '#FFFFFF' }}
              onClick={() => {
                setBookmarked((v) => !v);
                if (payload.postId) onToggleBookmark?.(payload.postId);
              }}
              aria-label="Save"
            >
              <BookmarkSimple size={17} weight={bookmarked ? 'fill' : 'regular'} />
            </button>
            <button
              type="button"
              style={iconCircleStyle}
              onClick={() => {
                const shareUrl = payload.postId ? postShareUrl(payload.postId) : cur.url;
                void nativeShareUrl({
                  title: payload.authorName || 'Kruz',
                  text: payload.caption || '',
                  url: shareUrl,
                  onToast,
                });
              }}
              aria-label="Share"
            >
              <Export size={17} />
            </button>
          </div>
        </div>
      )}

      {/* Main slide — preserves ANY video or image aspect ratio cleanly without cropping */}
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
        onClick={() => { if (cur.type !== 'video') setShowChrome((v) => !v); }}
        onDoubleClick={(e) => {
          if (cur.type === 'video') return;
          e.stopPropagation();
          setZoom((z) => (z > 1.2 ? 1 : 2.25));
        }}
      >
        {cur.type === 'video' ? (
          <video
            src={cur.url}
            controls
            autoPlay
            playsInline
            loop
            style={{ maxWidth: '100%', maxHeight: '82vh', width: 'auto', height: 'auto', objectFit: 'contain', background: '#000' }}
            onClick={(e) => e.stopPropagation()}
          />
        ) : (
          <img
            src={cur.url}
            alt={cur.alt || `Media ${idx + 1}`}
            style={{ maxWidth: '100%', maxHeight: '100%', objectFit: 'contain', userSelect: 'none' }}
            draggable={false}
          />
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

      {/* Bottom chrome with live synced state & engagement counts */}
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
                <button
                  type="button"
                  onClick={() => {
                    if (payload.authorHandle && onOpenProfile) {
                      onClose();
                      onOpenProfile(payload.authorHandle.replace(/^@/, ''));
                    }
                  }}
                  style={{ display: 'flex', gap: 6, alignItems: 'center', color: '#fff', fontSize: 13.5, fontWeight: 700, cursor: payload.authorHandle ? 'pointer' : 'default', background: 'transparent', border: 'none', padding: 0, textAlign: 'left' }}
                >
                  <span>{payload.authorName}</span>
                  {payload.authorHandle && <span style={{ color: 'rgba(255,255,255,0.65)', fontWeight: 500 }}>@{payload.authorHandle}</span>}
                </button>
              )}
              {payload.caption && (
                <div style={{ color: 'rgba(255,255,255,0.88)', fontSize: 13, marginTop: 2 }}>{payload.caption}</div>
              )}
            </div>
          )}
          <div style={{ display: 'flex', justifyContent: 'space-around', alignItems: 'center', color: '#fff' }}>
            <button type="button" onClick={onClose} style={actStyle}>
              <ArrowBendUpLeft size={19} />
              <span style={{ fontSize: 12.5, fontWeight: 600 }}>{liveReplies}</span>
            </button>
            <button
              type="button"
              onClick={() => {
                setLiked((v) => !v);
                if (payload.postId) onToggleLike?.(payload.postId);
              }}
              style={{ ...actStyle, color: liked ? '#FF4F04' : '#fff' }}
            >
              <Heart size={19} weight={liked ? 'fill' : 'regular'} />
              <span style={{ fontSize: 12.5, fontWeight: 600 }}>{liveLikes}</span>
            </button>
            <button
              type="button"
              onClick={() => {
                setReposted((v) => !v);
                if (payload.postId) onToggleRepost?.(payload.postId);
              }}
              style={{ ...actStyle, color: reposted ? '#10B981' : '#fff' }}
            >
              <Repeat size={19} weight={reposted ? 'bold' : 'regular'} />
              <span style={{ fontSize: 12.5, fontWeight: 600 }}>{liveReposts}</span>
            </button>
            <button
              type="button"
              onClick={() => {
                setBookmarked((v) => !v);
                if (payload.postId) onToggleBookmark?.(payload.postId);
              }}
              style={{ ...actStyle, color: bookmarked ? '#FF4F04' : '#fff' }}
            >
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
