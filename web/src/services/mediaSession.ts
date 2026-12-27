export interface WebMediaSessionPayload {
  title: string;
  artist: string;
  album?: string;
  artworkUrl?: string;
  isPlaying: boolean;
  positionSec?: number;
  durationSec?: number;
  playbackRate?: number;
  canSeek?: boolean;
  onPlayPause?: () => void;
  onSeekTo?: (sec: number) => void;
  onSkipBy?: (deltaSec: number) => void;
  onStop?: () => void;
}

export function updateWebMediaSession(payload: WebMediaSessionPayload): void {
  if (typeof navigator === 'undefined' || !('mediaSession' in navigator)) return;
  const ms = navigator.mediaSession;
  try {
    if (typeof MediaMetadata !== 'undefined') {
      ms.metadata = new MediaMetadata({
        title: payload.title || 'Kruz Media',
        artist: payload.artist || 'Kruz',
        album: payload.album || 'Kruz',
        artwork: payload.artworkUrl
          ? [{ src: payload.artworkUrl, sizes: '256x256', type: 'image/png' }]
          : [],
      });
    }
    ms.playbackState = payload.isPlaying ? 'playing' : 'paused';
    if (payload.canSeek && typeof ms.setPositionState === 'function' && payload.durationSec && payload.durationSec > 0) {
      try {
        ms.setPositionState({
          duration: payload.durationSec,
          position: Math.max(0, Math.min(payload.durationSec, payload.positionSec || 0)),
          playbackRate: payload.playbackRate || 1,
        });
      } catch { /* ignore invalid duration */ }
    }
    ms.setActionHandler('play', () => {
      if (!payload.isPlaying) payload.onPlayPause?.();
    });
    ms.setActionHandler('pause', () => {
      if (payload.isPlaying) payload.onPlayPause?.();
    });
    ms.setActionHandler('stop', payload.onStop ? () => payload.onStop?.() : null);
    if (payload.canSeek) {
      ms.setActionHandler('seekto', (details) => {
        if (typeof details.seekTime === 'number') payload.onSeekTo?.(details.seekTime);
      });
      ms.setActionHandler('seekbackward', (details) => {
        payload.onSkipBy?.(-(details.seekOffset || 15));
      });
      ms.setActionHandler('seekforward', (details) => {
        payload.onSkipBy?.(details.seekOffset || 15);
      });
    } else {
      ms.setActionHandler('seekto', null);
      ms.setActionHandler('seekbackward', null);
      ms.setActionHandler('seekforward', null);
    }
  } catch { /* ignore browsers with partial MediaSession support */ }
}

export function clearWebMediaSession(): void {
  if (typeof navigator === 'undefined' || !('mediaSession' in navigator)) return;
  try {
    navigator.mediaSession.metadata = null;
    navigator.mediaSession.playbackState = 'none';
    navigator.mediaSession.setActionHandler('play', null);
    navigator.mediaSession.setActionHandler('pause', null);
    navigator.mediaSession.setActionHandler('stop', null);
    navigator.mediaSession.setActionHandler('seekto', null);
    navigator.mediaSession.setActionHandler('seekbackward', null);
    navigator.mediaSession.setActionHandler('seekforward', null);
  } catch { /* ignore */ }
}

export async function toggleElementPip(videoEl: HTMLVideoElement | null): Promise<boolean> {
  if (!videoEl || typeof document === 'undefined') return false;
  try {
    if (document.pictureInPictureElement === videoEl) {
      await document.exitPictureInPicture();
      return false;
    }
    if (document.pictureInPictureEnabled && typeof videoEl.requestPictureInPicture === 'function') {
      await videoEl.requestPictureInPicture();
      return true;
    }
  } catch { /* ignore */ }
  return false;
}
