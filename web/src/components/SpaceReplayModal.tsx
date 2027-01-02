import { useEffect, useRef, useState } from 'react';
import { Broadcast, CaretDown, Export, Pause, Play, ShareFat, X } from '@phosphor-icons/react';
import type { AudioSpace } from '../types';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';
import { clearWebMediaSession, updateWebMediaSession } from '../services/mediaSession';

const SPEEDS = [1, 1.25, 1.5, 2];

function fmtSec(sec: number): string {
  if (!Number.isFinite(sec) || sec <= 0) return '0:00';
  const s = Math.floor(sec);
  return `${Math.floor(s / 60)}:${(s % 60).toString().padStart(2, '0')}`;
}

export function SpaceReplayModal({
  space,
  expanded,
  onToggleExpand,
  onOpenHost,
  onShare,
  onClose,
}: {
  space: AudioSpace;
  expanded: boolean;
  onToggleExpand: (next: boolean) => void;
  onOpenHost?: (handle: string) => void;
  onShare?: (sp: AudioSpace) => void;
  onClose: () => void;
}) {
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const [isPlaying, setIsPlaying] = useState(false);
  const [posSec, setPosSec] = useState(0);
  const [durSec, setDurSec] = useState(space.durationSec || 0);
  const [speed, setSpeed] = useState(1);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [isScrubbing, setIsScrubbing] = useState(false);
  const [scrubVal, setScrubVal] = useState(0);

  useEffect(() => {
    const a = audioRef.current;
    if (!a || !space.audioUrl) return;
    setErrorMsg(null);
    setIsScrubbing(false);
    setScrubVal(0);
    a.src = space.audioUrl;
    a.playbackRate = 1;
    setSpeed(1);
    setPosSec(0);
    setDurSec(space.durationSec || 0);
    a.play().then(() => setIsPlaying(true)).catch(() => setIsPlaying(false));
    return () => {
      a.pause();
      clearWebMediaSession();
    };
  }, [space.id, space.audioUrl]);

  const togglePlay = () => {
    const a = audioRef.current;
    if (!a) return;
    if (a.paused) {
      setErrorMsg(null);
      a.play().then(() => setIsPlaying(true)).catch(() => {
        setIsPlaying(false);
        setErrorMsg('Tap play to start the recording');
      });
    } else {
      a.pause();
      setIsPlaying(false);
    }
  };

  const seekTo = (target: number) => {
    const a = audioRef.current;
    if (!a) return;
    const clamped = Math.max(0, durSec > 0 ? Math.min(durSec, target) : target);
    a.currentTime = clamped;
    setPosSec(clamped);
  };

  const cycleSpeed = () => {
    const next = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.length];
    setSpeed(next);
    if (audioRef.current) audioRef.current.playbackRate = next;
  };

  useEffect(() => {
    updateWebMediaSession({
      title: space.title,
      artist: `${space.hostName || 'Host'} · Space Replay`,
      artworkUrl: space.hostAvatarUrl,
      isPlaying,
      positionSec: posSec,
      durationSec: durSec,
      playbackRate: speed,
      canSeek: true,
      onPlayPause: togglePlay,
      onSeekTo: seekTo,
      onSkipBy: (d) => seekTo(posSec + d),
      onStop: onClose,
    });
  }, [space.id, space.title, space.hostName, isPlaying, Math.floor(posSec), Math.floor(durSec), speed]);

  const shownPos = isScrubbing ? scrubVal : posSec;
  const pct = durSec > 0 ? Math.min(100, (shownPos / durSec) * 100) : 0;

  return (
    <>
      <audio
        ref={audioRef}
        playsInline
        preload="auto"
        style={{ display: 'none' }}
        onLoadedMetadata={(e) => {
          const d = e.currentTarget.duration;
          if (Number.isFinite(d) && d > 0) setDurSec(Math.max(d, space.durationSec || 0));
        }}
        onDurationChange={(e) => {
          const d = e.currentTarget.duration;
          if (Number.isFinite(d) && d > 0) setDurSec(Math.max(d, space.durationSec || 0));
        }}
        onTimeUpdate={(e) => {
          if (!isScrubbing) setPosSec(e.currentTarget.currentTime);
        }}
        onEnded={() => setIsPlaying(false)}
        onPlay={() => { setErrorMsg(null); setIsPlaying(true); }}
        onPause={() => setIsPlaying(false)}
        onError={() => {
          setIsPlaying(false);
          setErrorMsg('Could not play this Space recording');
        }}
      />

      {expanded ? (
        <div
          className="sheet-backdrop"
          style={{ zIndex: 98 }}
          onClick={() => onToggleExpand(false)}
        >
          <div
            className="sheet-panel"
            onClick={(e) => e.stopPropagation()}
            style={{ padding: '16px 20px 28px', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 18 }}
          >
            <div style={{ width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
              <button type="button" onClick={() => onToggleExpand(false)} style={roundBtn} aria-label="Minimize">
                <CaretDown size={16} weight="bold" />
              </button>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, padding: '5px 11px', borderRadius: 99, background: 'rgba(255,90,54,0.14)', color: '#FF5A36', fontSize: 11, fontWeight: 800, letterSpacing: '0.05em' }}>
                <Broadcast size={13} weight="bold" /> SPACE REPLAY
              </span>
              <div style={{ display: 'flex', gap: 8 }}>
                {onShare && (
                  <button type="button" onClick={() => onShare(space)} style={roundBtn} aria-label="Share">
                    <Export size={16} />
                  </button>
                )}
                <button type="button" onClick={onClose} style={roundBtn} aria-label="Close">
                  <X size={15} weight="bold" />
                </button>
              </div>
            </div>

            <div style={{ textAlign: 'center', display: 'flex', flexDirection: 'column', gap: 6 }}>
              <strong style={{ fontSize: 20, color: 'var(--ink-primary)', lineHeight: 1.25 }}>{space.title}</strong>
              <span style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>
                {space.topic || 'General'} · {Math.max(space.peakListeners || 0, space.listeners || 0)} tuned in{durSec > 0 ? ` · ${fmtSec(durSec)}` : ''}
              </span>
            </div>

            <button
              type="button"
              onClick={() => space.hostHandle && onOpenHost?.(space.hostHandle)}
              style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 10, background: 'transparent', border: 'none', cursor: space.hostHandle ? 'pointer' : 'default' }}
            >
              <div style={{
                padding: 5,
                borderRadius: space.hostIsSquare ? 24 : '50%',
                border: isPlaying ? '2.5px solid rgba(255,90,54,0.62)' : '2.5px solid transparent',
                transition: 'border-color 0.25s',
              }}>
                <Avatar
                  initials={space.hostInitials || 'H'}
                  color={space.hostColor || '#2E323B'}
                  src={space.hostAvatarUrl}
                  shape={space.hostIsSquare ? 'square' : 'circle'}
                  size={76}
                />
              </div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                <strong style={{ fontSize: 15.5, color: 'var(--ink-primary)' }}>{space.hostName}</strong>
                {space.hostVerified && <VerifiedSeal size={13} variant={space.hostIsGov ? 'gov' : space.hostIsSquare ? 'org' : 'premium'} />}
                {space.hostAffiliatedOrg && <AffiliateBadge orgName={space.hostAffiliatedOrg} avatarUrl={space.hostAffiliatedOrgAvatarUrl} size={13} />}
              </div>
              <span style={{ fontSize: 12.5, color: 'var(--ink-secondary)' }}>Host{space.hostHandle ? ` · @${space.hostHandle}` : ''}</span>
            </button>

            <div style={{ width: '100%' }}>
              <input
                type="range"
                min={0}
                max={Math.max(1, durSec)}
                step={0.2}
                value={Math.min(shownPos, Math.max(1, durSec))}
                onPointerDown={() => {
                  setIsScrubbing(true);
                  setScrubVal(posSec);
                }}
                onTouchStart={() => {
                  setIsScrubbing(true);
                  setScrubVal(posSec);
                }}
                onChange={(e) => {
                  const v = Number(e.target.value);
                  setScrubVal(v);
                  if (!isScrubbing) seekTo(v);
                }}
                onPointerUp={(e) => {
                  const v = Number(e.currentTarget.value);
                  setIsScrubbing(false);
                  seekTo(v);
                }}
                onTouchEnd={(e) => {
                  const v = Number(e.currentTarget.value);
                  setIsScrubbing(false);
                  seekTo(v);
                }}
                style={{ width: '100%', accentColor: '#FF5A36', cursor: 'pointer' }}
              />
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12, fontWeight: 600, color: 'var(--ink-muted)' }}>
                <span>{fmtSec(shownPos)}</span>
                <span>{durSec > 0 ? fmtSec(durSec) : '--:--'}</span>
              </div>
            </div>

            <div style={{ width: '100%', display: 'flex', alignItems: 'center', justifyContent: 'space-evenly' }}>
              <button type="button" onClick={cycleSpeed} style={{ ...roundBtn, width: 'auto', padding: '0 14px', fontSize: 13, fontWeight: 800 }}>
                {speed}x
              </button>
              <button type="button" onClick={() => seekTo(posSec - 15)} style={{ ...roundBtn, width: 46, height: 46, fontSize: 12, fontWeight: 700 }}>
                -15s
              </button>
              <button
                type="button"
                onClick={togglePlay}
                style={{ width: 62, height: 62, borderRadius: '50%', background: 'linear-gradient(135deg, #FF5A36, #FF7A4A)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}
                aria-label={isPlaying ? 'Pause' : 'Play'}
              >
                {isPlaying ? <Pause size={26} weight="fill" /> : <Play size={26} weight="fill" />}
              </button>
              <button type="button" onClick={() => seekTo(posSec + 15)} style={{ ...roundBtn, width: 46, height: 46, fontSize: 12, fontWeight: 700 }}>
                +15s
              </button>
              {onShare ? (
                <button type="button" onClick={() => onShare(space)} style={roundBtn} aria-label="Share">
                  <ShareFat size={16} weight="fill" />
                </button>
              ) : <span style={{ width: 38 }} />}
            </div>
            {errorMsg && (
              <div style={{ fontSize: 12.5, fontWeight: 600, color: '#FF5A36', textAlign: 'center' }}>{errorMsg}</div>
            )}
          </div>
        </div>
      ) : (
        <div
          style={{
            position: 'fixed',
            left: 0,
            right: 0,
            bottom: 'calc(var(--bottom-bar-h, 60px) + var(--safe-bottom, 0px))',
            zIndex: 45,
            background: 'var(--glass-bg)',
            backdropFilter: 'saturate(185%) blur(24px)',
            WebkitBackdropFilter: 'saturate(185%) blur(24px)',
            borderTop: '0.5px solid var(--glass-edge)',
          }}
        >
          <div style={{ height: 2, background: 'var(--glass-edge)' }}>
            <div style={{ height: '100%', width: `${pct}%`, background: '#FF5A36' }} />
          </div>
          <div
            onClick={() => onToggleExpand(true)}
            style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '8px 14px', cursor: 'pointer' }}
          >
            <Avatar initials={space.hostInitials || 'H'} color={space.hostColor || '#2E323B'} src={space.hostAvatarUrl} shape={space.hostIsSquare ? 'square' : 'circle'} size={34} />
            <div style={{ flex: 1, minWidth: 0 }}>
              <div style={{ fontSize: 13, fontWeight: 700, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{space.title}</div>
              <div style={{ fontSize: 11.5, color: errorMsg ? '#FF5A36' : 'var(--ink-muted)' }}>{errorMsg || `Replay · ${fmtSec(posSec)}${durSec > 0 ? ` / ${fmtSec(durSec)}` : ''}`}</div>
            </div>
            <button
              type="button"
              onClick={(e) => { e.stopPropagation(); togglePlay(); }}
              style={{ width: 32, height: 32, borderRadius: '50%', background: '#FF5A36', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none' }}
            >
              {isPlaying ? <Pause size={14} weight="fill" /> : <Play size={14} weight="fill" />}
            </button>
            <button
              type="button"
              onClick={(e) => { e.stopPropagation(); onClose(); }}
              style={{ width: 30, height: 30, borderRadius: '50%', background: 'transparent', color: 'var(--ink-secondary)', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none' }}
            >
              <X size={14} weight="bold" />
            </button>
          </div>
        </div>
      )}
    </>
  );
}

const roundBtn: React.CSSProperties = {
  width: 38,
  height: 38,
  borderRadius: '50%',
  background: 'var(--bg-card)',
  color: 'var(--ink-primary)',
  display: 'inline-flex',
  alignItems: 'center',
  justifyContent: 'center',
  border: 'none',
  cursor: 'pointer',
};
