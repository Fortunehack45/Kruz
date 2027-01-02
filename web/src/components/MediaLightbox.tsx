import { useEffect, useRef, useState } from 'react';
import {
  ArrowBendUpLeft,
  BookmarkSimple,
  CaretLeft,
  CaretRight,
  DownloadSimple,
  Export,
  Heart,
  Pause,
  Play,
  Repeat,
  SpeakerHigh,
  SpeakerSimpleHigh,
  X,
} from '@phosphor-icons/react';
import type { AvatarShape, PostMediaItem } from '../types';
import { nativeShareUrl, postShareUrl } from '../services/shareLinks';
import { downloadMediaItem } from '../services/mediaDownload';
import { clearWebMediaSession, toggleElementPip, updateWebMediaSession } from '../services/mediaSession';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';

const PLAYBACK_SPEEDS = [1, 1.25, 1.5, 2, 0.5];

function fmtMediaTime(sec: number): string {
  if (!Number.isFinite(sec) || sec <= 0) return '0:00';
  const total = Math.floor(sec);
  const mins = Math.floor(total / 60);
  const rem = total % 60;
  return `${mins}:${rem.toString().padStart(2, '0')}`;
}

export interface MediaLightboxPayload {
  items: PostMediaItem[];
  initialIndex: number;
  postId?: string;
  authorName?: string;
  authorHandle?: string;
  authorAvatarUrl?: string;
  authorAvatarShape?: AvatarShape;
  authorVerified?: boolean;
  authorIsOrg?: boolean;
  authorIsGov?: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  caption?: string;
  likes?: number;
  reposts?: number;
  replies?: number;
  liked?: boolean;
  reposted?: boolean;
  bookmarked?: boolean;
  isChatMedia?: boolean;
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

  const videoRef = useRef<HTMLVideoElement | null>(null);
  const [videoPlaying, setVideoPlaying] = useState(true);
  const [videoMuted, setVideoMuted] = useState(false);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [speed, setSpeed] = useState(1);
  const [scrubbing, setScrubbing] = useState(false);
  const [seekBadge, setSeekBadge] = useState<string | null>(null);
  const [downloading, setDownloading] = useState(false);

  useEffect(() => {
    setLiked(Boolean(payload.liked));
    setReposted(Boolean(payload.reposted));
    setBookmarked(Boolean(payload.bookmarked));
  }, [payload.postId, payload.liked, payload.reposted, payload.bookmarked]);

  const cur = payload.items[idx];
  const total = payload.items.length;
  const isVideo = cur.type === 'video';

  useEffect(() => {
    setCurrentTime(0);
    setDuration(0);
    setVideoPlaying(true);
    setShowChrome(true);
  }, [idx]);

  useEffect(() => {
    if (!isVideo || !showChrome || !videoPlaying || scrubbing) return;
    const t = window.setTimeout(() => setShowChrome(false), 3200);
    return () => window.clearTimeout(t);
  }, [isVideo, showChrome, videoPlaying, scrubbing, currentTime]);

  useEffect(() => {
    if (!seekBadge) return;
    const t = window.setTimeout(() => setSeekBadge(null), 650);
    return () => window.clearTimeout(t);
  }, [seekBadge]);

  useEffect(() => {
    if (videoRef.current) videoRef.current.playbackRate = speed;
  }, [speed, idx]);

  useEffect(() => {
    if (!isVideo) return;
    updateWebMediaSession({
      title: payload.caption || 'Kruz Video',
      artist: payload.authorName || (payload.authorHandle ? `@${payload.authorHandle}` : 'Kruz'),
      artworkUrl: cur.thumbnailUrl || payload.authorAvatarUrl,
      isPlaying: videoPlaying,
      positionSec: currentTime,
      durationSec: duration,
      playbackRate: speed,
      canSeek: true,
      onPlayPause: togglePlay,
      onSeekTo: (sec) => {
        if (videoRef.current) {
          videoRef.current.currentTime = sec;
          setCurrentTime(sec);
        }
      },
      onSkipBy: seekBy,
      onStop: onClose,
    });
    return () => { clearWebMediaSession(); };
  }, [isVideo, videoPlaying, Math.floor(currentTime), Math.floor(duration), speed, idx]);

  const togglePlay = () => {
    const v = videoRef.current;
    if (!v) return;
    if (v.paused) {
      v.play().then(() => setVideoPlaying(true)).catch(() => {});
    } else {
      v.pause();
      setVideoPlaying(false);
    }
    setShowChrome(true);
  };

  const seekBy = (deltaSec: number) => {
    const v = videoRef.current;
    if (!v) return;
    const dur = Number.isFinite(v.duration) ? v.duration : 0;
    const next = Math.max(0, dur > 0 ? Math.min(dur, v.currentTime + deltaSec) : v.currentTime + deltaSec);
    v.currentTime = next;
    setCurrentTime(next);
    setSeekBadge(deltaSec < 0 ? '-10s' : '+10s');
    setShowChrome(true);
  };

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
      if (e.key === 'ArrowRight' && idx < total - 1) { setIdx((v) => v + 1); setZoom(1); }
      if (e.key === 'ArrowLeft' && idx > 0) { setIdx((v) => v - 1); setZoom(1); }
      if (isVideo && e.key === ' ') {
        e.preventDefault();
        togglePlay();
      }
      if (isVideo && (e.key === 'm' || e.key === 'M')) {
        setVideoMuted((m) => !m);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [idx, total, onClose, isVideo]);

  const scrimOpacity = Math.max(0.25, 1 - Math.abs(dragY) / 400);
  const liveLikes = Math.max(0, (payload.likes ?? 0) + (liked && !payload.liked ? 1 : !liked && payload.liked ? -1 : 0));
  const liveReposts = Math.max(0, (payload.reposts ?? 0) + (reposted && !payload.reposted ? 1 : !reposted && payload.reposted ? -1 : 0));
  const liveReplies = Math.max(0, payload.replies ?? 0);
  const progressPct = duration > 0 ? Math.min(100, Math.max(0, (currentTime / duration) * 100)) : 0;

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
      onPointerDown={(e) => {
        if ((e.target as HTMLElement).closest('input[type="range"], button')) return;
        setStartDrag({ x: e.clientX, y: e.clientY });
      }}
      onPointerMove={(e) => {
        if (!startDrag || zoom > 1.05 || scrubbing) return;
        const dy = e.clientY - startDrag.y;
        const dx = e.clientX - startDrag.x;
        if (Math.abs(dy) > Math.abs(dx) && Math.abs(dy) > 6) setDragY(dy);
      }}
      onPointerUp={(e) => {
        if (startDrag && zoom <= 1.05 && !scrubbing) {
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
      {(showChrome || (isVideo && !videoPlaying)) && (
        <div
          style={{
            position: 'absolute',
            top: 0,
            left: 0,
            right: 0,
            zIndex: 5,
            background: 'rgba(0,0,0,0.64)',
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
            {cur?.url && /^https?:\/\//i.test(cur.url) && (
              <button
                type="button"
                style={{ ...iconCircleStyle, opacity: downloading ? 0.65 : 1 }}
                disabled={downloading}
                onClick={async () => {
                  setDownloading(true);
                  onToast(isVideo ? 'Saving video...' : 'Saving photo...');
                  const r = await downloadMediaItem(cur.url!, {
                    isVideo,
                    creatorHandle: payload.authorHandle || 'kruz',
                  });
                  setDownloading(false);
                  onToast(r.message);
                }}
                aria-label={isVideo ? 'Save video' : 'Save photo'}
                title={isVideo ? 'Save video' : 'Save photo'}
              >
                <DownloadSimple size={17} weight="bold" />
              </button>
            )}
            {!payload.isChatMedia && (
              <>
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
              </>
            )}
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
        onClick={() => setShowChrome((v) => !v)}
        onDoubleClick={(e) => {
          if (isVideo) {
            e.stopPropagation();
            const w = window.innerWidth || 1;
            if (e.clientX < w * 0.4) seekBy(-10);
            else if (e.clientX > w * 0.6) seekBy(10);
            else togglePlay();
            return;
          }
          e.stopPropagation();
          setZoom((z) => (z > 1.2 ? 1 : 2.25));
        }}
      >
        {isVideo ? (
          <>
            <video
              ref={videoRef}
              src={cur.url}
              autoPlay
              playsInline
              loop
              muted={videoMuted}
              onPlay={() => setVideoPlaying(true)}
              onPause={() => setVideoPlaying(false)}
              onLoadedMetadata={(e) => {
                const v = e.currentTarget;
                setDuration(Number.isFinite(v.duration) ? v.duration : 0);
                v.playbackRate = speed;
              }}
              onTimeUpdate={(e) => {
                if (!scrubbing) setCurrentTime(e.currentTarget.currentTime);
              }}
              style={{ maxWidth: '100%', maxHeight: 'calc(100dvh - 150px)', width: 'auto', height: 'auto', objectFit: 'contain', background: '#000' }}
            />
            {(showChrome || !videoPlaying) && (
              <div
                style={{
                  position: 'absolute',
                  display: 'flex',
                  alignItems: 'center',
                  gap: 24,
                  zIndex: 4,
                }}
                onClick={(e) => e.stopPropagation()}
              >
                <button
                  type="button"
                  onClick={() => seekBy(-10)}
                  style={{ width: 44, height: 44, borderRadius: '50%', background: 'rgba(20,22,27,0.78)', color: '#fff', fontSize: 12.5, fontWeight: 700, border: 'none', cursor: 'pointer' }}
                  aria-label="Rewind 10 seconds"
                >
                  -10
                </button>
                <button
                  type="button"
                  onClick={togglePlay}
                  style={{ width: 58, height: 58, borderRadius: '50%', background: 'rgba(20,22,27,0.86)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}
                  aria-label={videoPlaying ? 'Pause' : 'Play'}
                >
                  {videoPlaying ? <Pause size={26} weight="fill" /> : <Play size={26} weight="fill" />}
                </button>
                <button
                  type="button"
                  onClick={() => seekBy(10)}
                  style={{ width: 44, height: 44, borderRadius: '50%', background: 'rgba(20,22,27,0.78)', color: '#fff', fontSize: 12.5, fontWeight: 700, border: 'none', cursor: 'pointer' }}
                  aria-label="Forward 10 seconds"
                >
                  +10
                </button>
              </div>
            )}
            {seekBadge && (
              <span
                style={{
                  position: 'absolute',
                  top: '50%',
                  transform: 'translateY(-50%)',
                  [seekBadge.startsWith('-') ? 'left' : 'right']: 42,
                  background: 'rgba(0,0,0,0.82)',
                  color: '#fff',
                  fontSize: 14,
                  fontWeight: 800,
                  padding: '7px 14px',
                  borderRadius: 99,
                  zIndex: 5,
                }}
              >
                {seekBadge}
              </span>
            )}
          </>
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

      {/* Bottom chrome with video scrubber + author badges + live engagement counts */}
      {(showChrome || (isVideo && !videoPlaying)) && (
        <div
          style={{
            position: 'absolute',
            bottom: 0,
            left: 0,
            right: 0,
            zIndex: 5,
            background: 'rgba(0,0,0,0.78)',
            padding: '12px 16px calc(12px + var(--safe-bottom))',
            display: 'flex',
            flexDirection: 'column',
            gap: 10,
          }}
          onClick={(e) => e.stopPropagation()}
        >
          {isVideo && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              <input
                type="range"
                min={0}
                max={duration > 0 ? duration : 100}
                step={0.1}
                value={duration > 0 ? currentTime : 0}
                onPointerDown={() => setScrubbing(true)}
                onPointerUp={() => setScrubbing(false)}
                onChange={(e) => {
                  const next = Number(e.target.value);
                  setCurrentTime(next);
                  if (videoRef.current && duration > 0) videoRef.current.currentTime = next;
                }}
                aria-label="Seek video"
                style={{
                  width: '100%',
                  accentColor: '#FF4F04',
                  cursor: 'pointer',
                  background: `linear-gradient(to right, #FF4F04 ${progressPct}%, rgba(255,255,255,0.28) ${progressPct}%)`,
                  height: 4,
                  borderRadius: 99,
                }}
              />
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                <span style={{ color: 'rgba(255,255,255,0.9)', fontSize: 12, fontWeight: 600 }}>
                  {fmtMediaTime(currentTime)} / {fmtMediaTime(duration)}
                </span>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <button
                    type="button"
                    onClick={() => setSpeed((s) => PLAYBACK_SPEEDS[(PLAYBACK_SPEEDS.indexOf(s) + 1) % PLAYBACK_SPEEDS.length])}
                    style={{
                      background: '#20222A',
                      color: '#fff',
                      fontSize: 11.5,
                      fontWeight: 700,
                      border: 'none',
                      borderRadius: 99,
                      padding: '4px 10px',
                      cursor: 'pointer',
                    }}
                  >
                    {speed}x
                  </button>
                  {typeof document !== 'undefined' && document.pictureInPictureEnabled && (
                    <button
                      type="button"
                      onClick={() => { void toggleElementPip(videoRef.current); }}
                      style={{
                        background: '#20222A',
                        color: '#fff',
                        fontSize: 11,
                        fontWeight: 700,
                        border: 'none',
                        borderRadius: 99,
                        padding: '4px 9px',
                        cursor: 'pointer',
                      }}
                      aria-label="Picture in Picture"
                    >
                      PiP
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => setVideoMuted((m) => !m)}
                    style={{
                      width: 30,
                      height: 30,
                      borderRadius: '50%',
                      background: '#20222A',
                      color: '#fff',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      border: 'none',
                      cursor: 'pointer',
                    }}
                    aria-label={videoMuted ? 'Unmute' : 'Mute'}
                  >
                    {videoMuted ? <SpeakerSimpleHigh size={15} weight="fill" /> : <SpeakerHigh size={15} weight="fill" />}
                  </button>
                </div>
              </div>
            </div>
          )}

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
                  style={{ display: 'flex', gap: 9, alignItems: 'center', color: '#fff', fontSize: 13.5, fontWeight: 700, cursor: payload.authorHandle ? 'pointer' : 'default', background: 'transparent', border: 'none', padding: 0, textAlign: 'left' }}
                >
                  <Avatar
                    initials={payload.authorName.slice(0, 2).toUpperCase()}
                    color="#2E323B"
                    src={payload.authorAvatarUrl}
                    shape={payload.authorAvatarShape === 'square' ? 'square' : 'circle'}
                    size={30}
                  />
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 1 }}>
                    <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, minWidth: 0 }}>
                      <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{payload.authorName}</span>
                      {payload.authorVerified && (
                        <VerifiedSeal size={13} variant={payload.authorIsGov ? 'gov' : payload.authorIsOrg ? 'org' : 'premium'} />
                      )}
                      {payload.affiliatedOrg && (
                        <AffiliateBadge orgName={payload.affiliatedOrg} avatarUrl={payload.affiliatedOrgAvatarUrl} size={13} />
                      )}
                    </span>
                    {payload.authorHandle && <span style={{ color: 'rgba(255,255,255,0.65)', fontSize: 12, fontWeight: 500 }}>@{payload.authorHandle}</span>}
                  </div>
                </button>
              )}
              {payload.caption && (
                <div style={{ color: 'rgba(255,255,255,0.88)', fontSize: 13, marginTop: 4 }}>{payload.caption}</div>
              )}
            </div>
          )}
          {!payload.isChatMedia && (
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
              <Repeat size={19} weight="bold" />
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
          )}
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
  border: 'none',
  display: 'inline-flex',
  alignItems: 'center',
  justifyContent: 'center',
  cursor: 'pointer',
};

const actStyle: React.CSSProperties = {
  display: 'inline-flex',
  alignItems: 'center',
  gap: 6,
  background: 'transparent',
  border: 'none',
  color: '#FFFFFF',
  padding: '6px 10px',
  cursor: 'pointer',
};
