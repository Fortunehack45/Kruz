import { useEffect, useState } from 'react';
import { Pause, Play, SpeakerHigh, SpeakerSimpleHigh, X } from '@phosphor-icons/react';
import type { PostMediaItem } from '../types';

interface MediaGridProps {
  media: PostMediaItem[];
  maxHeight?: number;
  onRemoveAt?: (idx: number) => void;
  onOpenMedia?: (items: PostMediaItem[], initialIndex: number) => void;
}

/** Adaptive X-style 1-video / 1-4 photo grid matching Android KruzMediaGrid 1:1. */
export function MediaGrid({
  media,
  maxHeight = 236,
  onRemoveAt,
  onOpenMedia,
}: MediaGridProps) {
  const [playing, setPlaying] = useState(false);
  const [muted, setMuted] = useState(true);
  const [progress, setProgress] = useState(28);

  useEffect(() => {
    if (!playing) return;
    const t = window.setInterval(() => {
      setProgress((p) => (p >= 100 ? 0 : p + 2.5));
    }, 120);
    return () => window.clearInterval(t);
  }, [playing]);

  if (!media.length) return null;

  if (media.length === 1 && media[0].type === 'video') {
    const clip = media[0];
    return (
      <div
        onClick={(e) => {
          e.stopPropagation();
          setPlaying((v) => !v);
        }}
        style={{
          position: 'relative',
          width: '100%',
          maxHeight,
          aspectRatio: '16 / 10',
          borderRadius: 14,
          overflow: 'hidden',
          background: '#000',
          border: '1px solid var(--border-hairline)',
          cursor: 'pointer',
        }}
      >
        <img src={clip.url} alt={clip.alt || 'Video attachment'} style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
        <div style={{ position: 'absolute', inset: 0, background: playing ? 'rgba(0,0,0,0.10)' : 'rgba(0,0,0,0.24)' }} />
        <div
          style={{
            position: 'absolute',
            top: '50%',
            left: '50%',
            transform: 'translate(-50%, -50%)',
            width: 46,
            height: 46,
            borderRadius: '50%',
            background: 'rgba(0,0,0,0.74)',
            border: '1px solid rgba(255,255,255,0.28)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            color: '#fff',
          }}
        >
          {playing ? <Pause size={20} weight="fill" /> : <Play size={20} weight="fill" />}
        </div>
        {clip.durationLabel && (
          <span
            style={{
              position: 'absolute',
              left: 10,
              bottom: 10,
              borderRadius: 6,
              background: 'rgba(0,0,0,0.8)',
              color: '#fff',
              padding: '3px 7px',
              fontSize: 11,
              fontWeight: 700,
            }}
          >
            {playing ? `Playing · ${clip.durationLabel}` : clip.durationLabel}
          </span>
        )}
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            setMuted((m) => !m);
          }}
          style={{
            position: 'absolute',
            right: 10,
            bottom: 10,
            width: 28,
            height: 28,
            borderRadius: '50%',
            background: 'rgba(0,0,0,0.8)',
            color: '#fff',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
          }}
          aria-label={muted ? 'Unmute' : 'Mute'}
        >
          {muted ? <SpeakerSimpleHigh size={14} weight="fill" /> : <SpeakerHigh size={14} weight="fill" />}
        </button>
        {playing && (
          <div style={{ position: 'absolute', left: 0, right: 0, bottom: 0, height: 3, background: 'rgba(255,255,255,0.28)' }}>
            <div style={{ width: `${progress}%`, height: '100%', background: 'var(--brand)' }} />
          </div>
        )}
        {onRemoveAt && (
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              onRemoveAt(0);
            }}
            style={removeBtnStyle}
            aria-label="Remove video"
          >
            <X size={12} weight="bold" />
          </button>
        )}
      </div>
    );
  }

  const renderTile = (item: PostMediaItem, idx: number, style?: React.CSSProperties) => (
    <div
      key={`${item.url}-${idx}`}
      onClick={
        onOpenMedia && !onRemoveAt
          ? (e) => {
              e.stopPropagation();
              onOpenMedia(media, idx);
            }
          : undefined
      }
      style={{
        position: 'relative',
        overflow: 'hidden',
        background: 'var(--bg-subtle)',
        cursor: onOpenMedia && !onRemoveAt ? 'pointer' : undefined,
        ...style,
      }}
    >
      <img src={item.url} alt={item.alt || `Photo ${idx + 1}`} style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }} />
      {item.type === 'video' && item.durationLabel && (
        <span style={{ position: 'absolute', left: 6, bottom: 6, borderRadius: 5, background: 'rgba(0,0,0,0.8)', color: '#fff', padding: '2px 6px', fontSize: 10, fontWeight: 700 }}>
          {item.durationLabel}
        </span>
      )}
      {onRemoveAt && (
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            onRemoveAt(idx);
          }}
          style={removeBtnStyle}
          aria-label="Remove media"
        >
          <X size={12} weight="bold" />
        </button>
      )}
    </div>
  );

  const shell: React.CSSProperties = {
    borderRadius: 14,
    overflow: 'hidden',
    border: '1px solid var(--border-hairline)',
    gap: 2,
    display: 'grid',
    width: '100%',
  };

  if (media.length === 1) {
    return (
      <div style={{ ...shell, maxHeight, aspectRatio: '16 / 10' }}>
        {renderTile(media[0], 0, { width: '100%', height: '100%' })}
      </div>
    );
  }
  if (media.length === 2) {
    return (
      <div style={{ ...shell, gridTemplateColumns: '1fr 1fr', height: Math.min(maxHeight, 192) }}>
        {renderTile(media[0], 0)}
        {renderTile(media[1], 1)}
      </div>
    );
  }
  if (media.length === 3) {
    return (
      <div style={{ ...shell, gridTemplateColumns: '1fr 1fr', height: Math.min(maxHeight, 212) }}>
        {renderTile(media[0], 0, { gridRow: 'span 2' })}
        <div style={{ display: 'grid', gridTemplateRows: '1fr 1fr', gap: 2 }}>
          {renderTile(media[1], 1)}
          {renderTile(media[2], 2)}
        </div>
      </div>
    );
  }
  return (
    <div style={{ ...shell, gridTemplateColumns: '1fr 1fr', gridTemplateRows: '1fr 1fr', height: Math.min(maxHeight, 224) }}>
      {media.slice(0, 4).map((m, i) => renderTile(m, i))}
    </div>
  );
}

const removeBtnStyle: React.CSSProperties = {
  position: 'absolute',
  top: 6,
  right: 6,
  width: 24,
  height: 24,
  borderRadius: '50%',
  background: 'rgba(0,0,0,0.78)',
  color: '#FFFFFF',
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
};
