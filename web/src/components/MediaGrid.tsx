import { useRef, useState } from 'react';
import { ArrowsOutSimple, Pause, Play, SpeakerHigh, SpeakerSimpleHigh, X } from '@phosphor-icons/react';
import type { PostMediaItem } from '../types';

interface MediaGridProps {
  media: PostMediaItem[];
  maxHeight?: number;
  flush?: boolean;
  onRemoveAt?: (idx: number) => void;
  onOpenMedia?: (items: PostMediaItem[], initialIndex: number) => void;
}

/** Adaptive X (Twitter)-style 1-video / 1-4+ photo grid. */
export function MediaGrid({
  media,
  maxHeight = 460,
  flush = false,
  onRemoveAt,
  onOpenMedia,
}: MediaGridProps) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const [playing, setPlaying] = useState(false);
  const [muted, setMuted] = useState(true);
  const [progress, setProgress] = useState(0);

  if (!media.length) return null;

  if (media.length === 1 && media[0].type === 'video') {
    const clip = media[0];
    const togglePlay = () => {
      const v = videoRef.current;
      if (!v) return;
      if (v.paused) {
        v.play().then(() => setPlaying(true)).catch(() => {});
      } else {
        v.pause();
        setPlaying(false);
      }
    };
    return (
      <div
        onClick={(e) => {
          e.stopPropagation();
          if (onOpenMedia && !onRemoveAt) {
            videoRef.current?.pause();
            onOpenMedia(media, 0);
          } else {
            togglePlay();
          }
        }}
        style={{
          position: 'relative',
          width: '100%',
          maxHeight,
          minHeight: flush ? Math.min(130, maxHeight) : 180,
          borderRadius: flush ? 0 : 14,
          overflow: 'hidden',
          background: '#000',
          border: flush ? 'none' : '1px solid var(--border-hairline)',
          borderTop: flush ? '1px solid var(--border-hairline)' : undefined,
          cursor: 'pointer',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
        }}
      >
        <video
          ref={videoRef}
          src={clip.url}
          playsInline
          loop
          muted={muted}
          preload="metadata"
          onPlay={() => setPlaying(true)}
          onPause={() => setPlaying(false)}
          onTimeUpdate={(e) => {
            const v = e.currentTarget;
            if (v.duration > 0) setProgress((v.currentTime / v.duration) * 100);
          }}
          style={{
            width: '100%',
            maxHeight,
            height: flush ? maxHeight : 'auto',
            objectFit: flush ? 'cover' : 'contain',
            display: 'block',
            background: '#000',
          }}
        />
        {!playing && (
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              togglePlay();
            }}
            aria-label="Play inline"
            style={{
              position: 'absolute',
              top: '50%',
              left: '50%',
              transform: 'translate(-50%, -50%)',
              width: 48,
              height: 48,
              borderRadius: '50%',
              background: 'rgba(0,0,0,0.74)',
              border: '1px solid rgba(255,255,255,0.28)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              color: '#fff',
              cursor: 'pointer',
            }}
          >
            <Play size={20} weight="fill" />
          </button>
        )}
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
            {clip.durationLabel}
          </span>
        )}
        <div style={{ position: 'absolute', right: 10, bottom: 10, display: 'flex', gap: 6 }}>
          {onOpenMedia && !onRemoveAt && (
            <button
              type="button"
              onClick={(e) => {
                e.stopPropagation();
                videoRef.current?.pause();
                onOpenMedia(media, 0);
              }}
              style={{
                width: 28,
                height: 28,
                borderRadius: '50%',
                background: 'rgba(0,0,0,0.8)',
                color: '#fff',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
              }}
              aria-label="Expand video"
            >
              <ArrowsOutSimple size={14} weight="bold" />
            </button>
          )}
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              setMuted((m) => !m);
            }}
            style={{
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
        </div>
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

  const renderTile = (item: PostMediaItem, idx: number, style?: React.CSSProperties, extraCount = 0) => (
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
      {item.type === 'video' ? (
        <video src={item.url} poster={item.thumbnailUrl} muted playsInline preload="metadata" style={{ width: '100%', height: '100%', objectFit: 'cover', background: '#000', display: 'block' }} />
      ) : (
        <img src={item.url} alt={item.alt || `Photo ${idx + 1}`} loading="lazy" decoding="async" style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }} />
      )}
      {item.type === 'video' && (
        <span style={{ position: 'absolute', left: 6, bottom: 6, borderRadius: 5, background: 'rgba(0,0,0,0.8)', color: '#fff', padding: '2px 6px', fontSize: 10, fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 3 }}>
          <Pause size={9} weight="fill" /> {item.durationLabel || 'Video'}
        </span>
      )}
      {extraCount > 0 && (
        <div
          style={{
            position: 'absolute',
            inset: 0,
            background: 'rgba(0,0,0,0.52)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            color: '#FFFFFF',
            fontSize: 22,
            fontWeight: 800,
          }}
        >
          +{extraCount}
        </div>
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
    borderRadius: flush ? 0 : 16,
    overflow: 'hidden',
    border: flush ? 'none' : '1px solid var(--border-hairline)',
    borderTop: flush ? '1px solid var(--border-hairline)' : undefined,
    gap: 4,
    display: 'grid',
    width: '100%',
  };

  if (media.length === 1) {
    const single = media[0];
    return (
      <div
        onClick={
          onOpenMedia && !onRemoveAt
            ? (e) => {
                e.stopPropagation();
                onOpenMedia(media, 0);
              }
            : undefined
        }
        style={{
          position: 'relative',
          width: '100%',
          borderRadius: flush ? 0 : 16,
          overflow: 'hidden',
          border: flush ? 'none' : '1px solid var(--border-hairline)',
          borderTop: flush ? '1px solid var(--border-hairline)' : undefined,
          background: 'var(--bg-subtle)',
          cursor: onOpenMedia && !onRemoveAt ? 'pointer' : undefined,
        }}
      >
        <img
          src={single.url}
          alt={single.alt || 'Photo'}
          loading="lazy"
          decoding="async"
          style={{
            width: '100%',
            height: 'auto',
            maxHeight: flush ? Math.min(maxHeight, 190) : Math.min(maxHeight, 512),
            minHeight: flush ? 110 : 150,
            objectFit: 'cover',
            objectPosition: 'center',
            display: 'block',
          }}
        />
        {onRemoveAt && (
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              onRemoveAt(0);
            }}
            style={removeBtnStyle}
            aria-label="Remove media"
          >
            <X size={12} weight="bold" />
          </button>
        )}
      </div>
    );
  }
  if (media.length === 2) {
    return (
      <div
        style={{
          ...shell,
          gridTemplateColumns: '1fr 1fr',
          ...(flush ? { height: Math.min(maxHeight, 185) } : { aspectRatio: '3 / 2', maxHeight: Math.min(maxHeight, 380) }),
        }}
      >
        {renderTile(media[0], 0)}
        {renderTile(media[1], 1)}
      </div>
    );
  }
  if (!flush) {
    // Modern X-style horizontal scrollable multi-media carousel (3+ items) with peek of next card
    return (
      <div
        onClick={(e) => e.stopPropagation()}
        style={{
          display: 'flex',
          gap: 4,
          overflowX: 'auto',
          scrollSnapType: 'x mandatory',
          WebkitOverflowScrolling: 'touch',
          width: '100%',
          scrollbarWidth: 'none',
        }}
      >
        {media.map((m, i) => (
          <div
            key={`${m.url}-${i}`}
            style={{
              flex: '0 0 72%',
              maxWidth: 340,
              aspectRatio: '4 / 5',
              maxHeight: Math.min(maxHeight, 360),
              borderRadius: 14,
              overflow: 'hidden',
              border: '1px solid var(--border-hairline)',
              scrollSnapAlign: 'start',
              position: 'relative',
            }}
          >
            {renderTile(m, i, { width: '100%', height: '100%' })}
            <span
              style={{
                position: 'absolute',
                top: 8,
                right: 8,
                borderRadius: 999,
                background: 'rgba(0,0,0,0.6)',
                color: '#fff',
                fontSize: 10,
                fontWeight: 700,
                padding: '2px 7px',
                pointerEvents: 'none',
              }}
            >
              {i + 1}/{media.length}
            </span>
          </div>
        ))}
      </div>
    );
  }
  if (media.length === 3) {
    return (
      <div
        style={{
          ...shell,
          gridTemplateColumns: '1fr 1fr',
          height: Math.min(maxHeight, 185),
        }}
      >
        {renderTile(media[0], 0, { gridRow: 'span 2', height: '100%' })}
        <div style={{ display: 'grid', gridTemplateRows: '1fr 1fr', gap: 4, height: '100%' }}>
          {renderTile(media[1], 1)}
          {renderTile(media[2], 2)}
        </div>
      </div>
    );
  }
  return (
    <div
      style={{
        ...shell,
        gridTemplateColumns: '1fr 1fr',
        gridTemplateRows: '1fr 1fr',
        height: Math.min(maxHeight, 185),
      }}
    >
      {media.slice(0, 4).map((m, i) => renderTile(m, i, undefined, i === 3 && media.length > 4 ? media.length - 4 : 0))}
    </div>
  );
}

const removeBtnStyle: React.CSSProperties = {
  position: 'absolute',
  top: 7,
  right: 7,
  width: 24,
  height: 24,
  borderRadius: '50%',
  background: 'rgba(12,12,14,0.82)',
  color: '#FFFFFF',
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
};
