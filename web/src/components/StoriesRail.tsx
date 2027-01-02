import { useEffect, useRef, useState } from 'react';
import {
  ArrowsClockwise,
  BookmarkSimple,
  Camera,
  Check,
  Export,
  Heart,
  MagnifyingGlass,
  MapPin,
  MusicNotes,
  PaperPlaneRight,
  Plus,
  Sparkle,
  Sticker,
  Users,
  X,
} from '@phosphor-icons/react';
import { KruzCameraModal } from './KruzCameraModal';
import {
  createOrAddStoryHighlight,
  fetchStoryStickerSummary,
  submitStoryStickerResponse,
} from '../services/kruzApi';

const MAX_STORY_VIDEO_SECONDS = 120;
const MAX_STORY_VIDEO_BYTES = 100 * 1024 * 1024;

function formatStorySecs(sec: number): string {
  const s = Math.max(0, Math.floor(sec || 0));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
}

const STORY_LOCATIONS = [
  'FUTA, Akure',
  'UNILAG, Akoka',
  'OAU, Ile-Ife',
  'UI, Ibadan',
  'UNIBEN, Benin City',
  'UNN, Nsukka',
  'ABU, Zaria',
  'Victoria Island, Lagos',
  'Lekki Phase 1, Lagos',
  'Yaba Tech Hub, Lagos',
  'Wuse II, Abuja',
  'Gwarinpa, Abuja',
  'Port Harcourt, Rivers',
  'Kano City',
];

const STORY_FONTS: { id: number; label: string; family: string; weight: number; fontStyle?: 'italic' | 'normal' }[] = [
  { id: 0, label: 'Modern', family: 'inherit', weight: 800 },
  { id: 1, label: 'Classic', family: 'Georgia, serif', weight: 700 },
  { id: 2, label: 'Mono', family: 'ui-monospace, SFMono-Regular, Menlo, monospace', weight: 700 },
  { id: 3, label: 'Script', family: '"Brush Script MT", "Segoe Script", cursive', weight: 700, fontStyle: 'italic' },
  { id: 4, label: 'Strong', family: 'Impact, "Arial Black", sans-serif', weight: 900 },
];

async function searchGlobalPlaces(query: string): Promise<string[]> {
  const clean = query.trim();
  if (clean.length < 2) return [];
  try {
    const res = await fetch(`https://nominatim.openstreetmap.org/search?format=jsonv2&limit=10&q=${encodeURIComponent(clean)}`);
    if (!res.ok) return [];
    const data = await res.json();
    if (!Array.isArray(data)) return [];
    const out: string[] = [];
    for (const row of data) {
      const dn = String(row?.display_name || '').trim();
      if (!dn) continue;
      const label = dn.split(',').map((s: string) => s.trim()).filter(Boolean).slice(0, 3).join(', ');
      if (label && !out.includes(label)) out.push(label);
    }
    return out;
  } catch {
    return [];
  }
}

const STORY_MUSIC_TRACKS = [
  'Original audio',
  'Ambient Lo-Fi',
  'Afro Instrumental',
  'Late Night Synth',
  'Acoustic Live',
];
import type { StoryGroup, StorySharedPost, StorySlide, StoryViewerRow, UserProfile } from '../types';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';
import { StorySharedPostCard } from './StorySharedPostCard';

const STORY_BG_PRESETS = [
  { label: 'Obsidian', start: '#141720', end: '#0A0B0E' },
  { label: 'Coral Dusk', start: '#3A1811', end: '#141118' },
  { label: 'Deep Indigo', start: '#151C38', end: '#0D0F18' },
  { label: 'Forest Slate', start: '#0E291D', end: '#0C1414' },
  { label: 'Espresso', start: '#2D2112', end: '#110F0E' },
];

export function StoriesRail({
  stories,
  selfStory,
  currentUser,
  onOpenStory,
  onOpenComposer,
}: {
  stories: StoryGroup[];
  selfStory: StoryGroup | null;
  currentUser: UserProfile;
  onOpenStory: (idx: number) => void;
  onOpenComposer: () => void;
}) {
  const hasSelf = Boolean(selfStory && selfStory.slides.length > 0);
  const selfIsSquare = (selfStory?.avatarShape === 'square') || currentUser.avatarShape === 'square';
  const selfAvatar = selfStory?.avatarUrl || currentUser.avatarUrl;
  const selfRadius = selfIsSquare ? '28%' : '50%';
  return (
    <div
      style={{
        display: 'flex',
        gap: 12,
        overflowX: 'auto',
        padding: '4px 14px 2px',
        scrollbarWidth: 'none',
      }}
    >
      <div style={{ width: hasSelf ? 78 : 66, flexShrink: 0, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 5 }}>
        {hasSelf ? (
          <div style={{ position: 'relative', width: 76, height: 60, display: 'flex', alignItems: 'flex-start', justifyContent: 'flex-start' }}>
            <button
              type="button"
              onClick={() => onOpenStory(-1)}
              style={{
                width: 54,
                height: 54,
                borderRadius: selfRadius,
                padding: 2.5,
                background: 'linear-gradient(135deg, #FF5A36, #FF8A50)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
              }}
              aria-label="Your story"
            >
              <div style={{ width: '100%', height: '100%', borderRadius: selfIsSquare ? '25%' : '50%', padding: 2, background: 'var(--bg-canvas)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                <Avatar initials={currentUser.initials} color={currentUser.accentColor} src={selfAvatar} shape={selfIsSquare ? 'square' : 'circle'} size={46} />
              </div>
            </button>
            <button
              type="button"
              onClick={onOpenComposer}
              aria-label="Add story"
              style={{
                position: 'absolute',
                right: 0,
                bottom: 2,
                width: 20,
                height: 20,
                borderRadius: '50%',
                background: 'var(--brand)',
                border: '2px solid var(--bg-canvas)',
                color: '#fff',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              <Plus size={11} weight="bold" />
            </button>
          </div>
        ) : (
          <button
            type="button"
            onClick={onOpenComposer}
            aria-label="Add story"
            style={{
              position: 'relative',
              width: 64,
              height: 64,
              borderRadius: selfRadius,
              padding: 0,
              background: 'transparent',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
            }}
          >
            <div style={{ width: '100%', height: '100%', borderRadius: selfIsSquare ? '25%' : '50%', background: 'var(--bg-canvas)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <Avatar initials={currentUser.initials} color={currentUser.accentColor} src={selfAvatar} shape={selfIsSquare ? 'square' : 'circle'} size={58} />
            </div>
            <span
              aria-hidden="true"
              style={{
                position: 'absolute',
                right: -1,
                bottom: -1,
                width: 21,
                height: 21,
                borderRadius: '50%',
                background: 'var(--brand)',
                border: '2px solid var(--bg-canvas)',
                color: '#fff',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              <Plus size={11} weight="bold" />
            </span>
          </button>
        )}
        <span style={{ fontSize: 11.5, color: 'var(--ink-secondary)', fontWeight: 500, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis', maxWidth: hasSelf ? 78 : 66 }}>
          Your story
        </span>
      </div>

      {stories.map((g, idx) => {
        const ring = g.seen
          ? 'var(--border-strong)'
          : g.isCloseFriends
            ? 'linear-gradient(135deg, #22C55E, #4ADE80)'
            : 'linear-gradient(135deg, #FF5A36, #FF8A50)';
        const isSq = g.avatarShape === 'square';
        const shortName = g.handle.split('_')[0];
        return (
          <button
            key={g.id}
            type="button"
            onClick={() => onOpenStory(idx)}
            style={{ width: 66, flexShrink: 0, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 5 }}
          >
            <div style={{ width: 64, height: 64, borderRadius: isSq ? '28%' : '50%', padding: g.seen ? 1.5 : 2.2, background: ring }}>
              <div style={{ width: '100%', height: '100%', borderRadius: isSq ? '25%' : '50%', padding: 2.5, background: 'var(--bg-canvas)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                <Avatar initials={g.initials} color={g.accentColor} src={g.avatarUrl} shape={isSq ? 'square' : 'circle'} size={55} />
              </div>
            </div>
            <span
              style={{
                fontSize: 11.5,
                color: g.seen ? 'var(--ink-muted)' : 'var(--ink-primary)',
                fontWeight: g.seen ? 400 : 600,
                textTransform: 'capitalize',
                whiteSpace: 'nowrap',
                overflow: 'hidden',
                textOverflow: 'ellipsis',
                maxWidth: 66,
              }}
            >
              {shortName}
            </span>
          </button>
        );
      })}
    </div>
  );
}

export function StoryViewerModal({
  groups,
  initialGroupIdx,
  initialSlideId,
  onMarkSeen,
  onViewSlide,
  onLoadViewers,
  onToggleSlideLike,
  onSendReply,
  onOpenComposer,
  onDeleteSlide,
  onOpenSharedPost,
  onToast,
  onClose,
}: {
  groups: StoryGroup[];
  initialGroupIdx: number;
  initialSlideId?: string | null;
  onMarkSeen: (gid: string) => void;
  onViewSlide?: (gid: string, sid: string) => void;
  onLoadViewers?: (sid: string) => Promise<StoryViewerRow[]>;
  onToggleSlideLike: (gid: string, sid: string) => void;
  onSendReply: (group: StoryGroup, slide: StorySlide, text: string) => void;
  onOpenComposer: () => void;
  onDeleteSlide: (gid: string, sid: string) => void;
  onOpenSharedPost?: (postKind: string, postId: string) => void;
  onToast: (msg: string) => void;
  onClose: () => void;
}) {
  const safeInitGroup = Math.max(0, Math.min(initialGroupIdx, groups.length - 1));
  const [groupIdx, setGroupIdx] = useState(safeInitGroup);
  const [slideIdx, setSlideIdx] = useState(() => {
    if (!initialSlideId) return 0;
    const found = groups[safeInitGroup]?.slides.findIndex((s) => s.id === initialSlideId) ?? -1;
    return found >= 0 ? found : 0;
  });
  const [progress, setProgress] = useState(0);
  const [paused, setPaused] = useState(false);
  const [replyText, setReplyText] = useState('');
  const [replyFocused, setReplyFocused] = useState(false);
  const [showViewers, setShowViewers] = useState(false);
  const [showPostPrompt, setShowPostPrompt] = useState(false);
  const [liveViewers, setLiveViewers] = useState<StoryViewerRow[]>([]);
  const [viewersLoading, setViewersLoading] = useState(false);
  const [stickerTotals, setStickerTotals] = useState<Record<string, Record<string, any>>>({});
  const [stickerDrafts, setStickerDrafts] = useState<Record<string, string>>({});
  const [sliderDrafts, setSliderDrafts] = useState<Record<string, number>>({});
  const [answeredStickers, setAnsweredStickers] = useState<Record<string, any>>({});
  const [savingHighlight, setSavingHighlight] = useState(false);
  const viewerVideoRef = useRef<HTMLVideoElement | null>(null);
  const videoAdvancedRef = useRef(false);

  const activeGroup = groups[groupIdx];
  const slide = activeGroup?.slides[Math.min(slideIdx, Math.max(0, (activeGroup?.slides.length || 1) - 1))];
  const isUuidSlide = Boolean(slide?.id && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(slide.id));
  const isVideoSlide = !!(
    slide &&
    slide.mediaUrl &&
    (slide.type === 'video' || /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(slide.mediaUrl))
  );

  useEffect(() => {
    videoAdvancedRef.current = false;
    if (activeGroup) onMarkSeen(activeGroup.id);
    if (activeGroup && slide && !activeGroup.isSelf && onViewSlide) {
      onViewSlide(activeGroup.id, slide.id);
    }
    setLiveViewers(slide?.viewerItems || []);
    setShowPostPrompt(false);
    setProgress(0);
    if (isUuidSlide && slide?.stickers?.length) {
      slide.stickers.forEach((st) => {
        void fetchStoryStickerSummary(slide.id, st.id).then((sum) => {
          if (sum) setStickerTotals((prev) => ({ ...prev, [`${slide.id}:${st.id}`]: sum }));
        });
      });
    }
  }, [groupIdx, slideIdx]);

  useEffect(() => {
    const v = viewerVideoRef.current;
    if (!v || !isVideoSlide) return;
    if (paused || replyFocused || showViewers || showPostPrompt) {
      v.pause();
    } else {
      v.play().catch(() => {});
    }
  }, [paused, replyFocused, showViewers, showPostPrompt, isVideoSlide, groupIdx, slideIdx]);

  useEffect(() => {
    if (!showViewers || !activeGroup?.isSelf || !slide || !onLoadViewers) return;
    let alive = true;
    setViewersLoading(true);
    onLoadViewers(slide.id)
      .then((rows) => { if (alive) setLiveViewers(rows); })
      .catch(() => {})
      .finally(() => { if (alive) setViewersLoading(false); });
    return () => { alive = false; };
  }, [showViewers, slide?.id, activeGroup?.isSelf]);

  const goNext = () => {
    if (!activeGroup) return onClose();
    if (slideIdx < activeGroup.slides.length - 1) {
      setSlideIdx((s) => s + 1);
    } else if (groupIdx < groups.length - 1) {
      onMarkSeen(activeGroup.id);
      setGroupIdx((g) => g + 1);
      setSlideIdx(0);
    } else {
      onMarkSeen(activeGroup.id);
      onClose();
    }
  };

  const goPrev = () => {
    if (slideIdx > 0) setSlideIdx((s) => s - 1);
    else if (groupIdx > 0) {
      setGroupIdx((g) => g - 1);
      setSlideIdx(0);
    }
  };

  useEffect(() => {
    if (!slide || isVideoSlide || paused || replyFocused || showViewers || showPostPrompt) return;
    const t = window.setInterval(() => {
      setProgress((p) => {
        if (p >= 100) {
          goNext();
          return 0;
        }
        return p + 1.8;
      });
    }, 100);
    return () => window.clearInterval(t);
  }, [groupIdx, slideIdx, isVideoSlide, paused, replyFocused, showViewers, showPostPrompt]);

  if (!activeGroup || !slide) return null;

  // Warm browser cache for next story slide so advancing feels instant
  const nextSlide = activeGroup.slides[slideIdx + 1] ?? groups[groupIdx + 1]?.slides[0];
  if (nextSlide?.mediaUrl && nextSlide.type !== 'video' && typeof Image !== 'undefined') {
    const pre = new Image();
    pre.src = nextSlide.mediaUrl;
  }

  return (
    <div
      className="k-story-modal"
      style={{ position: 'absolute', inset: 0, zIndex: 90, background: '#000', color: '#fff', display: 'flex', flexDirection: 'column' }}
      onClick={(e) => e.stopPropagation()}
      onPointerDown={() => setPaused(true)}
      onPointerUp={() => setPaused(false)}
    >
      {slide.type === 'post' && slide.sharedPost ? (
        <div
          style={{
            position: 'absolute',
            inset: 0,
            background: `linear-gradient(180deg, ${slide.bgStart || '#141720'}, ${slide.bgEnd || '#0A0B0E'})`,
          }}
        >
          {slide.caption && (
            <div style={{ position: 'absolute', left: 18, right: 18, bottom: 84, fontSize: 15.5, fontWeight: 600, lineHeight: 1.35 }}>
              {slide.caption}
            </div>
          )}
        </div>
      ) : slide.type === 'text' || !slide.mediaUrl ? (
        <div
          style={{
            position: 'absolute',
            inset: 0,
            background: `linear-gradient(180deg, ${slide.bgStart || '#141720'}, ${slide.bgEnd || '#0A0B0E'})`,
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            justifyContent: 'center',
            padding: '0 28px',
            gap: 16,
            textAlign: 'center',
          }}
        >
          {(() => {
            const packed = slide.textStyle || 0;
            const fSpec = STORY_FONTS[Math.floor(packed / 3) % STORY_FONTS.length];
            return (
              <div style={{ fontSize: 25, lineHeight: 1.32, fontFamily: fSpec.family, fontWeight: fSpec.weight, fontStyle: fSpec.fontStyle, letterSpacing: fSpec.id === 4 ? '0.04em' : undefined, textTransform: fSpec.id === 4 ? 'uppercase' : undefined }}>
                {slide.caption}
              </div>
            );
          })()}
          {slide.campusSticker && (
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5, background: '#fff', color: '#121216', borderRadius: 10, padding: '6px 12px', fontSize: 12, fontWeight: 700 }}>
              <MapPin size={13} color="#FF5A36" weight="fill" /> {slide.campusSticker}
            </span>
          )}
        </div>
      ) : (
        <>
          <div
            style={{
              position: 'absolute',
              inset: 0,
              background: `linear-gradient(180deg, ${slide.bgStart || '#141720'}, ${slide.bgEnd || '#0A0B0E'})`,
            }}
          />
          {isVideoSlide ? (
            <video
              ref={viewerVideoRef}
              src={slide.mediaUrl}
              autoPlay
              playsInline
              onTimeUpdate={(e) => {
                const v = e.currentTarget;
                const dur = Number.isFinite(v.duration) && v.duration > 0 ? Math.min(v.duration, MAX_STORY_VIDEO_SECONDS) : MAX_STORY_VIDEO_SECONDS;
                setProgress(Math.min(100, (v.currentTime / dur) * 100));
                if (!videoAdvancedRef.current && v.currentTime >= MAX_STORY_VIDEO_SECONDS) {
                  videoAdvancedRef.current = true;
                  v.pause();
                  goNext();
                }
              }}
              onEnded={() => {
                if (!videoAdvancedRef.current) {
                  videoAdvancedRef.current = true;
                  goNext();
                }
              }}
              style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', objectFit: slide.mediaFit === 'fill' ? 'cover' : 'contain', background: 'transparent' }}
            />
          ) : (
            <img src={slide.mediaUrl} alt={slide.caption} style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', objectFit: slide.mediaFit === 'fill' ? 'cover' : 'contain' }} />
          )}
          <div style={{ position: 'absolute', top: 0, left: 0, right: 0, height: 156, background: 'linear-gradient(180deg, rgba(0,0,0,0.78), rgba(0,0,0,0.28) 55%, transparent)' }} />
          <div style={{ position: 'absolute', bottom: 0, left: 0, right: 0, height: 220, background: 'linear-gradient(0deg, rgba(0,0,0,0.82), transparent)' }} />
          {slide.caption && (
            <div style={{ position: 'absolute', left: 18, right: 18, bottom: 84, fontSize: 15.5, fontWeight: 600, lineHeight: 1.35 }}>
              {slide.caption}
            </div>
          )}
          {slide.textOverlay && (() => {
            const packed = slide.textStyle || 0;
            const pill = packed % 3;
            const fontSpec = STORY_FONTS[Math.floor(packed / 3) % STORY_FONTS.length];
            return (
              <div
                style={{
                  position: 'absolute',
                  left: `${50 + (slide.textOffsetX || 0) * 100}%`,
                  top: `${50 + (slide.textOffsetY || 0) * 100}%`,
                  transform: 'translate(-50%, -50%)',
                  fontSize: 22,
                  fontFamily: fontSpec.family,
                  fontWeight: fontSpec.weight,
                  fontStyle: fontSpec.fontStyle,
                  letterSpacing: fontSpec.id === 4 ? '0.04em' : undefined,
                  textTransform: fontSpec.id === 4 ? 'uppercase' : undefined,
                  textAlign: 'center',
                  padding: pill ? '7px 14px' : '0 20px',
                  borderRadius: 12,
                  background: pill === 1 ? '#FFFFFF' : pill === 2 ? '#FF4F04' : 'transparent',
                  color: pill === 1 ? '#121216' : '#FFFFFF',
                  zIndex: 3,
                }}
            >
              {slide.textOverlay}
            </div>
            );
          })()}
          {slide.campusSticker && (
            <span
              style={{
                position: 'absolute',
                left: `${50 + (slide.locationOffsetX ?? 0) * 100}%`,
                top: `${50 + (slide.locationOffsetY ?? 0) * 100}%`,
                transform: 'translate(-50%, -50%)',
                display: 'inline-flex',
                alignItems: 'center',
                gap: 5,
                background: slide.locationStyle === 1 ? 'rgba(18,20,26,0.85)' : slide.locationStyle === 2 ? '#FF4F04' : '#FFFFFF',
                color: slide.locationStyle === 0 || slide.locationStyle === undefined ? '#121216' : '#FFFFFF',
                border: slide.locationStyle === 1 ? '1px solid rgba(255,255,255,0.16)' : 'none',
                borderRadius: 10,
                padding: '6px 12px',
                fontSize: 12,
                fontWeight: 700,
                zIndex: 3,
              }}
            >
              <MapPin size={13} color={slide.locationStyle === 2 ? '#FFFFFF' : '#FF4F04'} weight="fill" /> {slide.campusSticker}
            </span>
          )}
        </>
      )}

      {/* Invisible tap zones */}
      <div style={{ position: 'absolute', inset: '108px 0 110px', display: 'flex', zIndex: 4 }}>
        <button type="button" style={{ width: '32%', height: '100%' }} aria-label="Previous slide" onClick={(e) => { e.stopPropagation(); goPrev(); }} />
        <button type="button" style={{ width: '68%', height: '100%' }} aria-label="Next slide" onClick={(e) => { e.stopPropagation(); if (showPostPrompt) setShowPostPrompt(false); else goNext(); }} />
      </div>

      {slide.type === 'post' && slide.sharedPost && (
        <div
          style={{
            position: 'absolute',
            left: `${50 + (slide.sharedPost.offsetX ?? 0) * 100}%`,
            top: `${50 + (slide.sharedPost.offsetY ?? 0) * 100}%`,
            transform: `translate(-50%, -50%) scale(${Math.max(0.75, Math.min(1.25, slide.sharedPost.scale ?? 1))})`,
            zIndex: 5,
          }}
        >
          <StorySharedPostCard
            post={slide.sharedPost}
            showTapPrompt={showPostPrompt}
            onCardClick={() => {
              if (showPostPrompt) {
                onClose();
                onOpenSharedPost?.(slide.sharedPost!.postKind, slide.sharedPost!.postId);
              } else {
                setShowPostPrompt(true);
              }
            }}
            onOpenClick={() => {
              onClose();
              onOpenSharedPost?.(slide.sharedPost!.postKind, slide.sharedPost!.postId);
            }}
          />
        </div>
      )}

      {/* Top segmented bars + author header */}
      <div style={{ position: 'relative', zIndex: 6, padding: 'calc(10px + var(--safe-top)) 12px 0', opacity: paused ? 0 : 1, transition: 'opacity 0.14s' }}>
        <div style={{ display: 'flex', gap: 4, marginBottom: 10 }}>
          {activeGroup.slides.map((s, i) => (
            <div key={s.id} style={{ flex: 1, height: 2.5, borderRadius: 99, background: 'rgba(255,255,255,0.28)', overflow: 'hidden' }}>
              <div style={{ width: `${i < slideIdx ? 100 : i === slideIdx ? progress : 0}%`, height: '100%', background: '#fff' }} />
            </div>
          ))}
        </div>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
            <Avatar initials={activeGroup.initials} color={activeGroup.accentColor} src={activeGroup.avatarUrl} shape={activeGroup.avatarShape === 'square' ? 'square' : 'circle'} size={34} />
            <div style={{ minWidth: 0 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                <strong style={{ fontSize: 13.5, whiteSpace: 'nowrap' }}>{activeGroup.authorName}</strong>
                {activeGroup.verified && (
                  <VerifiedSeal
                    size={12.5}
                    variant={activeGroup.isGov ? 'gov' : activeGroup.avatarShape === 'square' ? 'org' : 'premium'}
                  />
                )}
                {activeGroup.affiliatedOrg && <AffiliateBadge orgName={activeGroup.affiliatedOrg} avatarUrl={activeGroup.affiliatedOrgAvatarUrl} size={13} />}
                <span style={{ fontSize: 12, opacity: 0.72 }}>{slide.timeAgo}</span>
                {activeGroup.isCloseFriends && (
                  <span style={{ fontSize: 10, fontWeight: 700, background: '#22C55E', color: '#fff', borderRadius: 99, padding: '1px 6px' }}>Close</span>
                )}
              </div>
              {slide.musicTag && (
                <div style={{ display: 'flex', alignItems: 'center', gap: 4, fontSize: 11, opacity: 0.8 }}>
                  <MusicNotes size={11} weight="fill" /> {slide.musicTag}
                </div>
              )}
            </div>
          </div>
          <button type="button" onClick={onClose} aria-label="Close story" style={{ width: 34, height: 34, borderRadius: '50%', background: 'rgba(0,0,0,0.45)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            <X size={16} weight="bold" />
          </button>
        </div>
      </div>

      {/* Bottom reply / reactions / viewers */}
      <div
        style={{ position: 'relative', zIndex: 6, marginTop: 'auto', padding: '0 14px calc(14px + var(--safe-bottom))', display: 'flex', flexDirection: 'column', gap: 10, opacity: paused ? 0 : 1 }}
        onPointerDown={(e) => e.stopPropagation()}
        onClick={(e) => e.stopPropagation()}
      >
        {Array.isArray(slide.stickers) && slide.stickers.length > 0 && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 8, alignItems: 'center' }}>
            {slide.stickers.map((st) => {
              const skey = `${slide.id}:${st.id}`;
              const sum = stickerTotals[skey] || {};
              const myAns = answeredStickers[skey];
              const totalVotes = Number(sum.total || 0);
              const counts = (sum.counts || {}) as Record<string, number>;
              if (st.type === 'poll' && Array.isArray(st.options) && st.options.length >= 2) {
                return (
                  <div key={st.id} style={{ width: '100%', maxWidth: 320, borderRadius: 16, background: 'rgba(18,20,26,0.9)', border: '1px solid rgba(255,255,255,0.16)', padding: '12px 14px', display: 'flex', flexDirection: 'column', gap: 8, backdropFilter: 'blur(12px)' }}>
                    <div style={{ fontSize: 13.5, fontWeight: 800, color: '#fff', textAlign: 'center' }}>{st.prompt}</div>
                    {st.options.slice(0, 4).map((opt, oi) => {
                      const optKey = String(oi);
                      const count = Number(counts[optKey] || 0) + (myAns === optKey ? 1 : 0);
                      const denom = totalVotes + (myAns !== undefined ? 1 : 0);
                      const pct = denom > 0 ? Math.round((count / denom) * 100) : 0;
                      const picked = myAns === optKey;
                      return (
                        <button
                          key={optKey}
                          type="button"
                          onClick={() => {
                            setAnsweredStickers((prev) => ({ ...prev, [skey]: optKey }));
                            if (isUuidSlide) {
                              void submitStoryStickerResponse(slide.id, st.id, { choice: optKey, label: opt }).then(() => {
                                void fetchStoryStickerSummary(slide.id, st.id).then((res) => {
                                  if (res) setStickerTotals((prev) => ({ ...prev, [skey]: res }));
                                });
                              });
                            }
                          }}
                          style={{ position: 'relative', overflow: 'hidden', borderRadius: 10, padding: '8px 12px', background: 'rgba(255,255,255,0.1)', border: picked ? '1.5px solid #FF4F04' : '1px solid rgba(255,255,255,0.12)', color: '#fff', display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12.5, fontWeight: 700, cursor: 'pointer' }}
                        >
                          {myAns !== undefined && (
                            <span style={{ position: 'absolute', left: 0, top: 0, bottom: 0, width: `${pct}%`, background: picked ? 'rgba(255,79,4,0.45)' : 'rgba(255,255,255,0.16)', pointerEvents: 'none' }} />
                          )}
                          <span style={{ position: 'relative', zIndex: 1 }}>{opt}</span>
                          {myAns !== undefined && <span style={{ position: 'relative', zIndex: 1, fontSize: 11.5 }}>{pct}%</span>}
                        </button>
                      );
                    })}
                  </div>
                );
              }
              if (st.type === 'slider') {
                const emoji = st.emoji || '🔥';
                const val = sliderDrafts[skey] ?? 50;
                return (
                  <div key={st.id} style={{ width: '100%', maxWidth: 320, borderRadius: 16, background: 'rgba(18,20,26,0.9)', border: '1px solid rgba(255,255,255,0.16)', padding: '12px 14px', display: 'flex', flexDirection: 'column', gap: 8, backdropFilter: 'blur(12px)' }}>
                    <div style={{ fontSize: 13.5, fontWeight: 800, color: '#fff', textAlign: 'center' }}>{st.prompt} {emoji}</div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                      <input
                        type="range"
                        min={0}
                        max={100}
                        value={val}
                        onChange={(e) => setSliderDrafts((prev) => ({ ...prev, [skey]: Number(e.target.value) }))}
                        onMouseUp={() => {
                          setAnsweredStickers((prev) => ({ ...prev, [skey]: val }));
                          if (isUuidSlide) void submitStoryStickerResponse(slide.id, st.id, { value: val, emoji });
                        }}
                        onTouchEnd={() => {
                          setAnsweredStickers((prev) => ({ ...prev, [skey]: val }));
                          if (isUuidSlide) void submitStoryStickerResponse(slide.id, st.id, { value: val, emoji });
                        }}
                        style={{ flex: 1, accentColor: '#FF4F04' }}
                      />
                      <span style={{ fontSize: 12, fontWeight: 800, color: '#FF4F04', minWidth: 34, textAlign: 'right' }}>{val}%</span>
                    </div>
                  </div>
                );
              }
              return (
                <div key={st.id} style={{ width: '100%', maxWidth: 320, borderRadius: 16, background: 'rgba(18,20,26,0.9)', border: '1px solid rgba(255,255,255,0.16)', padding: '12px 14px', display: 'flex', flexDirection: 'column', gap: 8, backdropFilter: 'blur(12px)' }}>
                  <div style={{ fontSize: 13.5, fontWeight: 800, color: '#fff', textAlign: 'center' }}>{st.prompt}</div>
                  {myAns ? (
                    <div style={{ fontSize: 12.5, color: '#FF8A50', fontWeight: 700, textAlign: 'center' }}>Response sent!</div>
                  ) : (
                    <div style={{ display: 'flex', gap: 6 }}>
                      <input
                        value={stickerDrafts[skey] || ''}
                        onFocus={() => setReplyFocused(true)}
                        onBlur={() => setReplyFocused(false)}
                        onChange={(e) => setStickerDrafts((prev) => ({ ...prev, [skey]: e.target.value }))}
                        placeholder="Type your answer..."
                        style={{ flex: 1, height: 36, borderRadius: 999, border: '1px solid rgba(255,255,255,0.16)', background: 'rgba(255,255,255,0.08)', color: '#fff', padding: '0 12px', fontSize: 12.5, outline: 'none' }}
                      />
                      <button
                        type="button"
                        onClick={() => {
                          const txt = (stickerDrafts[skey] || '').trim();
                          if (!txt) return;
                          setAnsweredStickers((prev) => ({ ...prev, [skey]: txt }));
                          if (isUuidSlide) void submitStoryStickerResponse(slide.id, st.id, { text: txt });
                          onToast('Reply sent');
                        }}
                        style={{ height: 36, padding: '0 14px', borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 12.5, fontWeight: 800, border: 'none', cursor: 'pointer' }}
                      >
                        Send
                      </button>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        )}
        {replyFocused && !activeGroup.isSelf && (
          <div style={{ display: 'flex', justifyContent: 'space-evenly' }}>
            {['🔥', '😂', '👏', '❤️'].map((emoji) => (
              <button
                key={emoji}
                type="button"
                onClick={() => { onSendReply(activeGroup, slide, emoji); setReplyFocused(false); }}
                style={{ fontSize: 22, padding: '6px 12px', borderRadius: 99, background: 'var(--sheet-bg, var(--bg-subtle))', border: '1px solid var(--border-hairline)' }}
              >
                {emoji}
              </button>
            ))}
          </div>
        )}
        {activeGroup.isSelf ? (
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
            <button type="button" onClick={() => setShowViewers(true)} style={{ display: 'inline-flex', alignItems: 'center', gap: 6, padding: '9px 14px', borderRadius: 99, background: 'var(--sheet-bg, var(--bg-subtle))', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 13, fontWeight: 700 }}>
              <Users size={15} /> Seen by {Math.max(slide.viewsCount || 0, liveViewers.length, slide.viewers?.length || 0)}
            </button>
            <div style={{ display: 'flex', gap: 6 }}>
              <button
                type="button"
                disabled={savingHighlight}
                onClick={() => {
                  setSavingHighlight(true);
                  void createOrAddStoryHighlight({
                    title: 'Highlights',
                    storyId: isUuidSlide ? slide.id : null,
                    slideType: slide.type,
                    mediaUrl: slide.mediaUrl ?? null,
                    caption: slide.caption,
                    textOverlay: slide.textOverlay ?? null,
                    bgHexStart: slide.bgStart ?? null,
                    bgHexEnd: slide.bgEnd ?? null,
                    stickersJson: slide.stickers ?? [],
                    filterId: slide.filterId ?? null,
                  }).then((res) => {
                    setSavingHighlight(false);
                    onToast(res?.ok !== false ? 'Saved to Highlights' : 'Could not save highlight');
                  });
                }}
                style={{ display: 'inline-flex', alignItems: 'center', gap: 5, padding: '9px 12px', borderRadius: 99, background: 'var(--sheet-bg, var(--bg-subtle))', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 12.5, fontWeight: 700 }}
              >
                <BookmarkSimple size={14} weight="fill" color="#FF4F04" /> Highlight
              </button>
              <button type="button" onClick={() => { onDeleteSlide(activeGroup.id, slide.id); onToast('Story slide deleted'); }} style={{ padding: '9px 12px', borderRadius: 99, background: 'var(--sheet-bg, var(--bg-subtle))', border: '1px solid var(--border-hairline)', color: 'var(--crimson, #EF4444)', fontSize: 12.5, fontWeight: 700 }}>Delete</button>
              <button type="button" onClick={onOpenComposer} style={{ padding: '9px 12px', borderRadius: 99, background: 'var(--btn-solid-bg)', color: 'var(--btn-solid-ink)', fontSize: 12.5, fontWeight: 700 }}>+ Add</button>
            </div>
          </div>
        ) : (
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <div style={{ flex: 1, height: 44, borderRadius: 99, background: 'var(--sheet-bg, var(--bg-subtle))', border: '1px solid var(--border-hairline)', display: 'flex', alignItems: 'center', padding: '0 16px', gap: 8 }}>
              <input
                value={replyText}
                onFocus={() => setReplyFocused(true)}
                onBlur={() => setTimeout(() => setReplyFocused(false), 160)}
                onChange={(e) => setReplyText(e.target.value)}
                placeholder={`Reply to ${activeGroup.authorName.split(' ')[0]}...`}
                style={{ flex: 1, background: 'transparent', border: 'none', outline: 'none', color: 'var(--ink-primary)', fontSize: 14, caretColor: 'var(--brand)' }}
              />
              {replyText.trim() && (
                <button type="button" onClick={() => { onSendReply(activeGroup, slide, replyText.trim()); setReplyText(''); setReplyFocused(false); }}>
                  <PaperPlaneRight size={18} weight="fill" color="var(--brand)" />
                </button>
              )}
            </div>
            <button type="button" onClick={() => onToggleSlideLike(activeGroup.id, slide.id)} style={{ width: 44, height: 44, borderRadius: '50%', background: 'var(--sheet-bg, var(--bg-subtle))', border: '1px solid var(--border-hairline)', color: slide.liked ? 'var(--brand)' : 'var(--ink-primary)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <Heart size={20} weight={slide.liked ? 'fill' : 'regular'} />
            </button>
            <button type="button" onClick={() => onToast('Story link copied')} style={{ width: 44, height: 44, borderRadius: '50%', background: 'var(--sheet-bg, var(--bg-subtle))', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <Export size={19} />
            </button>
          </div>
        )}
      </div>

      {showViewers && (
        <div className="sheet-backdrop" onClick={() => setShowViewers(false)}>
          <div className="sheet-panel" onClick={(e) => e.stopPropagation()} style={{ padding: '14px 20px 26px', display: 'flex', flexDirection: 'column', gap: 12 }}>
            <strong style={{ fontSize: 17 }}>Viewers ({Math.max(slide.viewsCount || 0, liveViewers.length, slide.viewers?.length || 0)})</strong>
            {viewersLoading && liveViewers.length === 0 ? (
              <span style={{ color: 'var(--ink-muted)', fontSize: 13.5 }}>Loading viewers...</span>
            ) : liveViewers.length > 0 ? (
              liveViewers.map((v) => (
                <div key={v.id} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
                    <Avatar
                      initials={(v.displayName || v.handle).slice(0, 2)}
                      color="#2E323B"
                      src={v.avatarUrl}
                      shape={v.avatarShape === 'square' ? 'square' : 'circle'}
                      size={36}
                    />
                    <div style={{ minWidth: 0 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                        <span style={{ fontWeight: 600, fontSize: 14, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                          {v.displayName || `@${v.handle}`}
                        </span>
                        {v.verified && <VerifiedSeal size={12} variant={v.isGov ? 'gov' : v.isOrg ? 'org' : 'premium'} />}
                        {v.affiliatedOrg && <AffiliateBadge orgName={v.affiliatedOrg} avatarUrl={v.affiliatedOrgAvatarUrl} size={12.5} />}
                      </div>
                      <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
                        @{v.handle}{v.viewedAt ? ` · ${v.viewedAt}` : ''}
                      </span>
                    </div>
                  </div>
                  {v.liked && <Heart size={16} weight="fill" color="#FF5A36" />}
                </div>
              ))
            ) : (slide.viewers || []).length === 0 ? (
              <span style={{ color: 'var(--ink-muted)', fontSize: 13.5 }}>No views yet.</span>
            ) : (
              (slide.viewers || []).map((v) => (
                <div key={v} style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                  <Avatar initials={v.slice(0, 2)} color="#2E323B" size={34} />
                  <span style={{ fontWeight: 600, fontSize: 14 }}>{v}</span>
                </div>
              ))
            )}
          </div>
        </div>
      )}
    </div>
  );
}

const STORY_FILTER_CSS: Record<string, string> = {
  Original: 'none',
  Warm: 'sepia(0.22) saturate(1.22) brightness(1.04)',
  Vivid: 'saturate(1.42) contrast(1.06)',
  Cinema: 'contrast(1.12) saturate(0.88) hue-rotate(-6deg)',
  Fade: 'contrast(0.86) brightness(1.08) saturate(0.85)',
  Noir: 'grayscale(1) contrast(1.12)',
};

export function StoryComposerModal({
  campus,
  initialSharedPost,
  onPublish,
  onPostToFeed,
  onClose,
}: {
  campus: string;
  initialSharedPost?: StorySharedPost | null;
  onPublish: (slide: StorySlide, closeFriends: boolean) => void;
  onPostToFeed?: (mediaUrl: string, isVideo: boolean, caption: string) => void;
  onClose: () => void;
}) {
  const [mode, setMode] = useState<'photo' | 'video' | 'text' | 'post'>(initialSharedPost ? 'post' : 'photo');
  const [mediaFit, setMediaFit] = useState<'fit' | 'fill'>('fit');
  const [cardOffset, setCardOffset] = useState<{ x: number; y: number }>({ x: initialSharedPost?.offsetX ?? 0, y: initialSharedPost?.offsetY ?? 0 });
  const [cardScale, setCardScale] = useState<number>(initialSharedPost?.scale ?? 1);
  const [mediaUrl, setMediaUrl] = useState('');
  const [mediaIsVideo, setMediaIsVideo] = useState(false);
  const [facingMode, setFacingMode] = useState<'environment' | 'user'>('environment');
  const [cameraReady, setCameraReady] = useState(false);
  const [cameraError, setCameraError] = useState(false);
  const [isRecording, setIsRecording] = useState(false);
  const [recSecs, setRecSecs] = useState(0);
  const [showEditor, setShowEditor] = useState(false);
  const [filterName, setFilterName] = useState('Original');
  const [muteVideo, setMuteVideo] = useState(false);
  const [videoSpeed, setVideoSpeed] = useState(1);
  const [trimStart, setTrimStart] = useState(0);
  const [trimEnd, setTrimEnd] = useState(100);
  const [videoDurationSec, setVideoDurationSec] = useState(0);
  const [videoSizeBytes, setVideoSizeBytes] = useState(0);
  const mediaRecorderRef = useRef<MediaRecorder | null>(null);
  const recChunksRef = useRef<Blob[]>([]);
  const previewPlayerRef = useRef<HTMLVideoElement | null>(null);
  const [shutterFlash, setShutterFlash] = useState(false);
  const [presetIdx, setPresetIdx] = useState(1);
  const [caption, setCaption] = useState('');
  const [locationLabel, setLocationLabel] = useState<string | null>(null);
  const [locationStyle, setLocationStyle] = useState(0);
  const [locOffset, setLocOffset] = useState<{ x: number; y: number }>({ x: 0, y: 0 });
  const [dragging, setDragging] = useState(false);
  const [overTrash, setOverTrash] = useState(false);
  const [selectedMusic, setSelectedMusic] = useState<string | null>(null);
  const [textOverlay, setTextOverlay] = useState('');
  const [textStyle, setTextStyle] = useState(0);
  const [editingOverlay, setEditingOverlay] = useState(false);
  const [showLocationSheet, setShowLocationSheet] = useState(false);
  const [locationQuery, setLocationQuery] = useState('');
  const [remotePlaces, setRemotePlaces] = useState<string[]>([]);
  const [searchingPlaces, setSearchingPlaces] = useState(false);

  useEffect(() => {
    if (!showLocationSheet) return;
    const q = locationQuery.trim();
    if (q.length < 2) {
      setRemotePlaces([]);
      setSearchingPlaces(false);
      return;
    }
    let cancelled = false;
    setSearchingPlaces(true);
    const t = window.setTimeout(() => {
      void searchGlobalPlaces(q).then((res) => {
        if (!cancelled) {
          setRemotePlaces(res);
          setSearchingPlaces(false);
        }
      });
    }, 300);
    return () => {
      cancelled = true;
      window.clearTimeout(t);
    };
  }, [locationQuery, showLocationSheet]);
  const [showMusicSheet, setShowMusicSheet] = useState(false);
  const [showArLens, setShowArLens] = useState(false);
  const [filterId, setFilterId] = useState<string>('none');
  const [stickers, setStickers] = useState<Array<{ id: string; type: 'poll' | 'question' | 'slider'; prompt: string; options?: string[]; emoji?: string }>>([]);
  const [showStickerSheet, setShowStickerSheet] = useState(false);
  const [stickerTab, setStickerTab] = useState<'poll' | 'question' | 'slider'>('poll');
  const [stkPrompt, setStkPrompt] = useState('');
  const [stkOptA, setStkOptA] = useState('');
  const [stkOptB, setStkOptB] = useState('');
  const [stkEmoji, setStkEmoji] = useState('🔥');
  const [closeFriends, setCloseFriends] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);
  const videoPreviewRef = useRef<HTMLVideoElement>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const stageRef = useRef<HTMLDivElement>(null);
  const dragStartRef = useRef<{ px: number; py: number; ox: number; oy: number } | null>(null);
  const preset = STORY_BG_PRESETS[presetIdx];

  useEffect(() => {
    const shouldRun = (mode === 'photo' || mode === 'video') && !mediaUrl;
    if (!shouldRun || !navigator.mediaDevices?.getUserMedia) {
      if (streamRef.current) {
        streamRef.current.getTracks().forEach((t) => t.stop());
        streamRef.current = null;
      }
      setCameraReady(false);
      if (shouldRun) setCameraError(true);
      return;
    }
    let cancelled = false;
    setCameraError(false);
    navigator.mediaDevices
      .getUserMedia({ video: { facingMode }, audio: mode === 'video' })
      .then((stream) => {
        if (cancelled) {
          stream.getTracks().forEach((t) => t.stop());
          return;
        }
        streamRef.current = stream;
        if (videoPreviewRef.current) {
          videoPreviewRef.current.srcObject = stream;
          videoPreviewRef.current.play().catch(() => {});
        }
        setCameraReady(true);
      })
      .catch(() => {
        if (!cancelled) {
          setCameraReady(false);
          setCameraError(true);
        }
      });
    return () => {
      cancelled = true;
      if (mediaRecorderRef.current && mediaRecorderRef.current.state !== 'inactive') {
        try { mediaRecorderRef.current.stop(); } catch {}
      }
      if (streamRef.current) {
        streamRef.current.getTracks().forEach((t) => t.stop());
        streamRef.current = null;
      }
      setCameraReady(false);
    };
  }, [mode, mediaUrl, facingMode]);

  useEffect(() => {
    if (!isRecording) {
      setRecSecs(0);
      return;
    }
    const timer = window.setInterval(() => {
      setRecSecs((s) => {
        const next = s + 1;
        if (next >= MAX_STORY_VIDEO_SECONDS) {
          try {
            if (mediaRecorderRef.current && mediaRecorderRef.current.state !== 'inactive') {
              mediaRecorderRef.current.stop();
            }
          } catch {}
          setIsRecording(false);
          return MAX_STORY_VIDEO_SECONDS;
        }
        return next;
      });
    }, 1000);
    return () => window.clearInterval(timer);
  }, [isRecording]);

  useEffect(() => {
    if (previewPlayerRef.current) {
      previewPlayerRef.current.playbackRate = videoSpeed;
    }
  }, [videoSpeed, mediaUrl]);

  const toggleVideoRecording = () => {
    if (isRecording) {
      try { mediaRecorderRef.current?.stop(); } catch {}
      setIsRecording(false);
      return;
    }
    const stream = streamRef.current;
    if (!stream || typeof MediaRecorder === 'undefined') {
      fileRef.current?.click();
      return;
    }
    try {
      recChunksRef.current = [];
      let mr: MediaRecorder;
      try {
        mr = new MediaRecorder(stream, { videoBitsPerSecond: 4_500_000 });
      } catch {
        mr = new MediaRecorder(stream);
      }
      mr.ondataavailable = (ev) => {
        if (ev.data && ev.data.size > 0) recChunksRef.current.push(ev.data);
      };
      mr.onstop = () => {
        const blob = new Blob(recChunksRef.current, { type: mr.mimeType || 'video/webm' });
        if (blob.size > 0) {
          setMediaIsVideo(true);
          setVideoSizeBytes(blob.size);
          setVideoDurationSec(0);
          setMediaUrl(URL.createObjectURL(blob));
          setFilterName('Original');
          setTrimStart(0);
          setTrimEnd(100);
        }
      };
      mr.start();
      mediaRecorderRef.current = mr;
      setIsRecording(true);
    } catch {
      fileRef.current?.click();
    }
  };

  const capturePhoto = () => {
    const v = videoPreviewRef.current;
    if (!v || !v.videoWidth || !v.videoHeight) return;
    const canvas = document.createElement('canvas');
    canvas.width = v.videoWidth;
    canvas.height = v.videoHeight;
    const c2d = canvas.getContext('2d');
    if (!c2d) return;
    if (facingMode === 'user') {
      c2d.translate(canvas.width, 0);
      c2d.scale(-1, 1);
    }
    c2d.drawImage(v, 0, 0, canvas.width, canvas.height);
    const dataUrl = canvas.toDataURL('image/jpeg', 0.9);
    setShutterFlash(true);
    setTimeout(() => setShutterFlash(false), 160);
    setMediaIsVideo(false);
    setMediaUrl(dataUrl);
  };

  const handleFile = (file?: File | null) => {
    if (!file) return;
    const isVid = file.type.startsWith('video/') || /\.(mp4|mov|webm|mkv|m4v)$/i.test(file.name);
    setMediaIsVideo(isVid);
    setMode(isVid ? 'video' : 'photo');
    setVideoDurationSec(0);
    setVideoSizeBytes(file.size || 0);
    setTrimStart(0);
    setTrimEnd(100);
    if (isVid) {
      setMediaUrl(URL.createObjectURL(file));
    } else {
      const reader = new FileReader();
      reader.onload = () => {
        if (typeof reader.result === 'string') setMediaUrl(reader.result);
      };
      reader.readAsDataURL(file);
    }
  };

  return (
    <div
      ref={stageRef}
      className="k-story-modal"
      style={{ position: 'absolute', inset: 0, zIndex: 92, background: '#000', color: '#fff', display: 'flex', flexDirection: 'column', touchAction: 'none' }}
      onClick={(e) => e.stopPropagation()}
      onPointerMove={(e) => {
        if (!dragging || !dragStartRef.current || !stageRef.current) return;
        const rect = stageRef.current.getBoundingClientRect();
        const nx = Math.max(-0.35, Math.min(0.35, dragStartRef.current.ox + (e.clientX - dragStartRef.current.px) / rect.width));
        const ny = Math.max(-0.35, Math.min(0.35, dragStartRef.current.oy + (e.clientY - dragStartRef.current.py) / rect.height));
        setLocOffset({ x: nx, y: ny });
        setOverTrash(ny > 0.24);
      }}
      onPointerUp={() => {
        if (!dragging) return;
        if (overTrash) {
          setLocationLabel(null);
          setLocOffset({ x: 0, y: 0 });
        }
        setDragging(false);
        setOverTrash(false);
        dragStartRef.current = null;
      }}
    >
      <input
        ref={fileRef}
        type="file"
        accept={mode === 'video' ? 'video/*' : 'image/*,video/*'}
        style={{ display: 'none' }}
        onChange={(e) => handleFile(e.target.files?.[0])}
      />
      {mode === 'post' && initialSharedPost ? (
        <div style={{ position: 'absolute', inset: 0, background: `linear-gradient(180deg, ${preset.start}, ${preset.end})`, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
          <div style={{ transform: `translate(${cardOffset.x * 100}%, ${cardOffset.y * 100}%) scale(${cardScale})` }}>
            <StorySharedPostCard
              post={initialSharedPost}
              onCardClick={() => setCardScale((s) => (s < 0.9 ? 1 : s < 1.1 ? 1.15 : 0.85))}
            />
          </div>
        </div>
      ) : mode === 'photo' || mode === 'video' ? (
        mediaUrl ? (
          <>
            <div style={{ position: 'absolute', inset: 0, background: `linear-gradient(180deg, ${preset.start}, ${preset.end})` }} />
            {mediaIsVideo ? (
              <video
                ref={previewPlayerRef}
                src={mediaUrl}
                autoPlay
                loop
                muted={muteVideo}
                playsInline
                onLoadedMetadata={(e) => {
                  const dur = e.currentTarget.duration;
                  if (Number.isFinite(dur) && dur > 0) {
                    setVideoDurationSec(dur);
                    if (dur > MAX_STORY_VIDEO_SECONDS) {
                      const maxPct = Math.min(100, (MAX_STORY_VIDEO_SECONDS / dur) * 100);
                      setTrimStart(0);
                      setTrimEnd(maxPct);
                      setShowEditor(true);
                    }
                  }
                }}
                onTimeUpdate={(e) => {
                  const v = e.currentTarget;
                  if (v.duration > 1 && trimEnd < 99.5 && v.currentTime >= (v.duration * trimEnd) / 100) {
                    v.currentTime = (v.duration * trimStart) / 100;
                  }
                }}
                style={{
                  position: 'absolute',
                  inset: 0,
                  width: '100%',
                  height: '100%',
                  objectFit: mediaFit === 'fill' ? 'cover' : 'contain',
                  filter: STORY_FILTER_CSS[filterName] || 'none',
                }}
              />
            ) : (
              <img
                src={mediaUrl}
                alt=""
                style={{
                  position: 'absolute',
                  inset: 0,
                  width: '100%',
                  height: '100%',
                  objectFit: mediaFit === 'fill' ? 'cover' : 'contain',
                  filter: STORY_FILTER_CSS[filterName] || 'none',
                }}
              />
            )}
            <div style={{ position: 'absolute', top: 0, left: 0, right: 0, height: 130, background: 'linear-gradient(180deg, rgba(0,0,0,0.72), transparent)' }} />
            <div style={{ position: 'absolute', bottom: 0, left: 0, right: 0, height: 240, background: 'linear-gradient(0deg, rgba(0,0,0,0.85), transparent)' }} />
          </>
        ) : (
          <>
            <video
              ref={videoPreviewRef}
              autoPlay
              playsInline
              muted
              style={{
                position: 'absolute',
                inset: 0,
                width: '100%',
                height: '100%',
                objectFit: 'cover',
                transform: facingMode === 'user' ? 'scaleX(-1)' : 'none',
                display: cameraReady ? 'block' : 'none',
              }}
            />
            {(!cameraReady || cameraError) && (
              <div style={{ position: 'absolute', inset: 0, background: '#0A0B0E', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 12, padding: 32, textAlign: 'center' }}>
                <Camera size={32} color="rgba(255,255,255,0.65)" />
                <div style={{ fontSize: 17, fontWeight: 800, color: '#fff' }}>Pick a photo or video</div>
                <div style={{ fontSize: 13, color: 'rgba(255,255,255,0.62)' }}>Allow camera access or choose from your device.</div>
                <button type="button" onClick={() => fileRef.current?.click()} style={{ marginTop: 4, borderRadius: 999, padding: '9px 18px', background: '#fff', color: '#0A0B0E', fontSize: 13, fontWeight: 700, border: 'none', cursor: 'pointer' }}>
                  Open Gallery
                </button>
              </div>
            )}
            <div style={{ position: 'absolute', top: 0, left: 0, right: 0, height: 130, background: 'linear-gradient(180deg, rgba(0,0,0,0.65), transparent)' }} />
            <div style={{ position: 'absolute', bottom: 0, left: 0, right: 0, height: 240, background: 'linear-gradient(0deg, rgba(0,0,0,0.78), transparent)' }} />
          </>
        )
      ) : (
        <div style={{ position: 'absolute', inset: 0, background: `linear-gradient(180deg, ${preset.start}, ${preset.end})` }} />
      )}
      {shutterFlash && (
        <div style={{ position: 'absolute', inset: 0, zIndex: 20, background: 'rgba(255,255,255,0.85)', pointerEvents: 'none' }} />
      )}

      <div style={{ position: 'relative', zIndex: 6, padding: 'calc(12px + var(--safe-top)) 14px 0', display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <button type="button" onClick={onClose} style={{ width: 36, height: 36, borderRadius: '50%', background: 'rgba(0,0,0,0.55)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
          <X size={16} weight="bold" />
        </button>
        {mode === 'post' ? <div /> : (
        <div style={{ display: 'flex', background: 'rgba(18,20,26,0.72)', border: '1px solid rgba(255,255,255,0.14)', borderRadius: 99, padding: 3 }}>
          {(['photo', 'video', 'text'] as const).map((m) => (
            <button
              key={m}
              type="button"
              disabled={isRecording}
              onClick={() => setMode(m)}
              style={{ padding: '6px 13px', borderRadius: 99, fontSize: 12.5, fontWeight: 700, textTransform: 'capitalize', background: mode === m ? '#fff' : 'transparent', color: mode === m ? '#0A0B0E' : '#fff' }}
            >
              {m}
            </button>
          ))}
        </div>
        )}
        <div style={{ display: 'flex', gap: 7 }}>
          <button type="button" onClick={() => setShowArLens(true)} aria-label="AR Lenses" title="AR Lenses & Filters" style={{ width: 36, height: 36, borderRadius: '50%', background: filterId !== 'none' ? '#FF4F04' : 'rgba(0,0,0,0.55)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            <Sparkle size={16} weight="fill" />
          </button>
          <button type="button" onClick={() => setShowStickerSheet(true)} aria-label="Interactive Sticker" title="Poll / Q&A / Slider" style={{ width: 36, height: 36, borderRadius: '50%', background: stickers.length ? '#FF4F04' : 'rgba(0,0,0,0.55)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            <Sticker size={16} weight="fill" />
          </button>
          <button type="button" onClick={() => setEditingOverlay((v) => !v)} style={{ width: 36, height: 36, borderRadius: '50%', background: editingOverlay || textOverlay ? '#FF4F04' : 'rgba(0,0,0,0.55)', color: '#fff', fontSize: 13.5, fontWeight: 800 }}>
            Aa
          </button>
          <button type="button" onClick={() => setShowLocationSheet(true)} style={{ width: 36, height: 36, borderRadius: '50%', background: locationLabel ? '#FF4F04' : 'rgba(0,0,0,0.55)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            <MapPin size={16} weight="fill" />
          </button>
          <button type="button" onClick={() => setShowMusicSheet(true)} style={{ width: 36, height: 36, borderRadius: '50%', background: selectedMusic ? '#FF4F04' : 'rgba(0,0,0,0.55)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            <MusicNotes size={16} weight="fill" />
          </button>
        </div>
      </div>

      <div style={{ position: 'relative', zIndex: 5, flex: 1, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', padding: '0 26px', gap: 12, marginTop: -44 }}>
        {mode === 'text' ? (() => {
          const fSpec = STORY_FONTS[Math.floor(textStyle / 3) % STORY_FONTS.length];
          return (
            <textarea
              value={caption}
              maxLength={160}
              rows={3}
              onChange={(e) => setCaption(e.target.value)}
              placeholder={fSpec.id === 4 ? 'SHARE A MOMENT...' : 'Share a moment...'}
              style={{
                width: '100%',
                background: 'transparent',
                border: 'none',
                outline: 'none',
                color: '#fff',
                fontSize: 25,
                lineHeight: 1.32,
                fontFamily: fSpec.family,
                fontWeight: fSpec.weight,
                fontStyle: fSpec.fontStyle,
                letterSpacing: fSpec.id === 4 ? '0.04em' : undefined,
                textTransform: fSpec.id === 4 ? 'uppercase' : undefined,
                textAlign: 'center',
                resize: 'none',
                caretColor: '#FF4F04',
              }}
            />
          );
        })() : editingOverlay ? (() => {
          const fSpec = STORY_FONTS[Math.floor(textStyle / 3) % STORY_FONTS.length];
          const pill = textStyle % 3;
          return (
            <input
              value={textOverlay}
              maxLength={80}
              onChange={(e) => setTextOverlay(e.target.value)}
              placeholder={fSpec.id === 4 ? 'TYPE OVERLAY TEXT...' : 'Type overlay text...'}
              style={{
                borderRadius: 12,
                background: pill === 1 ? '#FFFFFF' : pill === 2 ? '#FF4F04' : 'rgba(10,11,14,0.72)',
                border: 'none',
                outline: 'none',
                color: pill === 1 ? '#121216' : '#fff',
                fontSize: 22,
                fontFamily: fSpec.family,
                fontWeight: fSpec.weight,
                fontStyle: fSpec.fontStyle,
                letterSpacing: fSpec.id === 4 ? '0.04em' : undefined,
                textTransform: fSpec.id === 4 ? 'uppercase' : undefined,
                textAlign: 'center',
                padding: '8px 14px',
                caretColor: '#FF4F04',
              }}
            />
          );
        })() : textOverlay ? (() => {
          const pill = textStyle % 3;
          const fSpec = STORY_FONTS[Math.floor(textStyle / 3) % STORY_FONTS.length];
          return (
            <button
              type="button"
              onClick={() => setTextStyle(fSpec.id * 3 + ((pill + 1) % 3))}
              style={{
                borderRadius: 12,
                padding: '7px 14px',
                fontSize: 22,
                fontFamily: fSpec.family,
                fontWeight: fSpec.weight,
                fontStyle: fSpec.fontStyle,
                letterSpacing: fSpec.id === 4 ? '0.04em' : undefined,
                textTransform: fSpec.id === 4 ? 'uppercase' : undefined,
                background: pill === 1 ? '#FFFFFF' : pill === 2 ? '#FF4F04' : 'transparent',
                color: pill === 1 ? '#121216' : '#FFFFFF',
              }}
            >
              {textOverlay}
            </button>
          );
        })() : null}
        {selectedMusic && (
          <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6, background: 'rgba(21,24,33,0.82)', border: '1px solid rgba(255,255,255,0.16)', color: '#fff', borderRadius: 99, padding: '6px 8px 6px 12px', fontSize: 12, fontWeight: 600 }}>
            <button type="button" onClick={() => setShowMusicSheet(true)} style={{ display: 'inline-flex', alignItems: 'center', gap: 5, color: '#fff' }}>
              <MusicNotes size={13} color="#FF4F04" weight="fill" /> {selectedMusic}
            </button>
            <button type="button" onClick={() => setSelectedMusic(null)} aria-label="Remove music" style={{ width: 18, height: 18, borderRadius: '50%', background: 'rgba(255,255,255,0.18)', color: '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
              <X size={10} weight="bold" />
            </button>
          </div>
        )}
      </div>

      {locationLabel && (
        <div
          onPointerDown={(e) => {
            dragStartRef.current = { px: e.clientX, py: e.clientY, ox: locOffset.x, oy: locOffset.y };
            setDragging(true);
          }}
          onClick={() => { if (!dragging) setLocationStyle((s) => (s + 1) % 3); }}
          style={{
            position: 'absolute',
            left: `${50 + locOffset.x * 100}%`,
            top: `${50 + locOffset.y * 100}%`,
            transform: 'translate(-50%, -50%)',
            zIndex: 8,
            display: 'inline-flex',
            alignItems: 'center',
            gap: 5,
            background: locationStyle === 1 ? 'rgba(18,20,26,0.86)' : locationStyle === 2 ? '#FF4F04' : '#FFFFFF',
            color: locationStyle === 0 ? '#121216' : '#FFFFFF',
            border: locationStyle === 1 ? '1px solid rgba(255,255,255,0.16)' : 'none',
            borderRadius: 10,
            padding: '6px 6px 6px 11px',
            fontSize: 12,
            fontWeight: 700,
            cursor: 'grab',
            userSelect: 'none',
          }}
        >
          <MapPin size={13} color={locationStyle === 2 ? '#FFFFFF' : '#FF4F04'} weight="fill" />
          <span>{locationLabel}</span>
          <button
            type="button"
            aria-label="Remove location"
            onPointerDown={(e) => e.stopPropagation()}
            onClick={(e) => {
              e.stopPropagation();
              setLocationLabel(null);
              setLocOffset({ x: 0, y: 0 });
            }}
            style={{ width: 18, height: 18, borderRadius: '50%', background: locationStyle === 0 ? 'rgba(0,0,0,0.10)' : 'rgba(255,255,255,0.22)', color: locationStyle === 0 ? '#121216' : '#FFFFFF', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}
          >
            <X size={10} weight="bold" />
          </button>
        </div>
      )}

      {dragging && (
        <div style={{ position: 'absolute', left: '50%', bottom: 140, transform: 'translateX(-50%)', zIndex: 9, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 6 }}>
          <div style={{ width: overTrash ? 62 : 50, height: overTrash ? 62 : 50, borderRadius: '50%', background: overTrash ? '#EF4444' : 'rgba(21,24,33,0.86)', border: `1.5px solid ${overTrash ? '#FFFFFF' : 'rgba(255,255,255,0.45)'}`, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            <X size={20} weight="bold" color="#fff" />
          </div>
          <span style={{ fontSize: 11.5, fontWeight: 600 }}>Drop to remove</span>
        </div>
      )}

      <div style={{ position: 'relative', zIndex: 6, padding: '0 16px calc(14px + var(--safe-bottom))', display: 'flex', flexDirection: 'column', gap: 12, opacity: dragging ? 0.25 : 1 }}>
        {mode === 'photo' || mode === 'video' ? (
          <>
            {isRecording && (
              <div style={{ alignSelf: 'center', display: 'inline-flex', alignItems: 'center', gap: 6, padding: '5px 12px', borderRadius: 99, background: 'rgba(10,11,14,0.85)', fontSize: 12.5, fontWeight: 800 }}>
                <span style={{ width: 8, height: 8, borderRadius: '50%', background: '#FF4F04' }} />
                {formatStorySecs(recSecs)} / 2:00
              </div>
            )}
            {mediaIsVideo && mediaUrl && (videoDurationSec > MAX_STORY_VIDEO_SECONDS + 0.5 || videoSizeBytes > MAX_STORY_VIDEO_BYTES) && (
              <div style={{ borderRadius: 12, background: 'rgba(26,18,14,0.92)', border: '1px solid rgba(255,79,4,0.55)', padding: '9px 12px', fontSize: 12, lineHeight: 1.4, color: '#fff', fontWeight: 600 }}>
                {videoDurationSec > MAX_STORY_VIDEO_SECONDS + 0.5
                  ? `This video is ${formatStorySecs(videoDurationSec)}. Story videos can be up to 2:00 at once — pick a clip 2:00 or shorter here, or use the Kruz mobile app to trim longer videos automatically.`
                  : 'This video is larger than 100 MB. Please choose a smaller video (up to 2:00) for your Story.'}
              </div>
            )}
            {showEditor && mediaUrl && (
              <div style={{ borderRadius: 16, background: 'rgba(18,20,26,0.88)', border: '1px solid rgba(255,255,255,0.14)', padding: '10px 12px', display: 'flex', flexDirection: 'column', gap: 9 }}>
                <div style={{ display: 'flex', gap: 6, overflowX: 'auto' }}>
                  {Object.keys(STORY_FILTER_CSS).map((f) => (
                    <button
                      key={f}
                      type="button"
                      onClick={() => setFilterName(f)}
                      style={{ flexShrink: 0, padding: '5px 11px', borderRadius: 99, fontSize: 11.5, fontWeight: filterName === f ? 800 : 600, background: filterName === f ? '#FF4F04' : 'rgba(255,255,255,0.16)', color: '#fff' }}
                    >
                      {f}
                    </button>
                  ))}
                </div>
                {mediaIsVideo && (
                  <>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                      <button
                        type="button"
                        onClick={() => setMuteVideo((v) => !v)}
                        style={{ padding: '5px 11px', borderRadius: 99, fontSize: 11.5, fontWeight: 700, background: muteVideo ? '#FF4F04' : 'rgba(255,255,255,0.16)', color: '#fff' }}
                      >
                        {muteVideo ? 'Muted' : 'Sound on'}
                      </button>
                      <div style={{ display: 'flex', gap: 5 }}>
                        {[0.5, 1, 1.5, 2].map((sp) => (
                          <button
                            key={sp}
                            type="button"
                            onClick={() => setVideoSpeed(sp)}
                            style={{ padding: '4px 9px', borderRadius: 99, fontSize: 11, fontWeight: 700, background: videoSpeed === sp ? '#fff' : 'rgba(255,255,255,0.14)', color: videoSpeed === sp ? '#000' : '#fff' }}
                          >
                            {sp}x
                          </button>
                        ))}
                      </div>
                    </div>
                    <div style={{ display: 'flex', flexDirection: 'column', gap: 4, fontSize: 11, color: 'rgba(255,255,255,0.75)' }}>
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                        <span style={{ color: videoDurationSec > MAX_STORY_VIDEO_SECONDS ? '#FF4F04' : undefined, fontWeight: 700 }}>
                          {videoDurationSec > MAX_STORY_VIDEO_SECONDS ? 'Trim · 2:00 max' : 'Trim'}
                        </span>
                        {videoDurationSec > 0 && (
                          <span style={{ color: '#fff', fontWeight: 700 }}>
                            {formatStorySecs((videoDurationSec * trimStart) / 100)} - {formatStorySecs((videoDurationSec * trimEnd) / 100)} ({formatStorySecs((videoDurationSec * (trimEnd - trimStart)) / 100)})
                          </span>
                        )}
                      </div>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                        <input
                          type="range"
                          min={0}
                          max={Math.max(0, trimEnd - 2)}
                          step={0.5}
                          value={trimStart}
                          onChange={(e) => {
                            const nextStart = Number(e.target.value);
                            const maxPct = videoDurationSec > MAX_STORY_VIDEO_SECONDS ? (MAX_STORY_VIDEO_SECONDS / videoDurationSec) * 100 : 100;
                            setTrimStart(nextStart);
                            if (trimEnd - nextStart > maxPct) setTrimEnd(Math.min(100, nextStart + maxPct));
                            if (previewPlayerRef.current && videoDurationSec > 0) {
                              previewPlayerRef.current.currentTime = (videoDurationSec * nextStart) / 100;
                            }
                          }}
                          style={{ flex: 1 }}
                        />
                        <input
                          type="range"
                          min={Math.min(100, trimStart + 2)}
                          max={100}
                          step={0.5}
                          value={trimEnd}
                          onChange={(e) => {
                            const nextEnd = Number(e.target.value);
                            const maxPct = videoDurationSec > MAX_STORY_VIDEO_SECONDS ? (MAX_STORY_VIDEO_SECONDS / videoDurationSec) * 100 : 100;
                            setTrimEnd(nextEnd);
                            if (nextEnd - trimStart > maxPct) setTrimStart(Math.max(0, nextEnd - maxPct));
                          }}
                          style={{ flex: 1 }}
                        />
                      </div>
                    </div>
                  </>
                )}
              </div>
            )}
            <input
              value={caption}
              maxLength={120}
              onChange={(e) => setCaption(e.target.value)}
              placeholder="Add a caption..."
              style={{ width: '100%', height: 42, borderRadius: 99, background: 'rgba(21,24,33,0.82)', border: '1px solid rgba(255,255,255,0.16)', color: '#fff', padding: '0 16px', fontSize: 14, outline: 'none', caretColor: '#FF4F04' }}
            />
            <div style={{ display: 'flex', gap: 10, alignItems: 'center', justifyContent: 'space-between' }}>
              <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                <button
                  type="button"
                  onClick={() => fileRef.current?.click()}
                  style={{ width: 52, height: 66, borderRadius: 10, flexShrink: 0, background: 'rgba(21,24,33,0.86)', border: '1px solid rgba(255,255,255,0.28)', color: '#fff', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 2, fontSize: 9.5, fontWeight: 600 }}
                >
                  <Plus size={16} weight="bold" />
                  Gallery
                </button>
                {mediaUrl && (
                  <>
                    <button
                      type="button"
                      onClick={() => { setMediaUrl(''); setMediaIsVideo(false); setShowEditor(false); }}
                      style={{ width: 52, height: 66, borderRadius: 10, overflow: 'hidden', flexShrink: 0, border: '2.2px solid #FF4F04', padding: 0, background: '#000' }}
                      aria-label="Clear captured media"
                    >
                      {mediaIsVideo ? (
                        <video src={mediaUrl} muted playsInline style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                      ) : (
                        <img src={mediaUrl} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                      )}
                    </button>
                    <button
                      type="button"
                      onClick={() => { setMediaUrl(''); setMediaIsVideo(false); setShowEditor(false); }}
                      style={{ height: 34, borderRadius: 99, padding: '0 13px', background: 'rgba(21,24,33,0.86)', border: '1px solid rgba(255,255,255,0.22)', color: '#fff', fontSize: 12.5, fontWeight: 700 }}
                    >
                      Retake
                    </button>
                    <button
                      type="button"
                      onClick={() => setShowEditor((v) => !v)}
                      style={{ height: 34, borderRadius: 99, padding: '0 13px', background: showEditor ? '#FF4F04' : 'rgba(21,24,33,0.86)', border: '1px solid rgba(255,255,255,0.22)', color: '#fff', fontSize: 12.5, fontWeight: 700 }}
                    >
                      Edit
                    </button>
                    <button
                      type="button"
                      onClick={() => setMediaFit((f) => (f === 'fit' ? 'fill' : 'fit'))}
                      style={{ height: 34, borderRadius: 99, padding: '0 12px', background: mediaFit === 'fit' ? '#FFFFFF' : 'rgba(21,24,33,0.86)', border: '1px solid rgba(255,255,255,0.22)', color: mediaFit === 'fit' ? '#0A0B0E' : '#fff', fontSize: 12, fontWeight: 800 }}
                    >
                      {mediaFit === 'fit' ? 'Fit' : 'Fill'}
                    </button>
                  </>
                )}
              </div>
              {!mediaUrl && cameraReady && (
                <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
                  <button
                    type="button"
                    onClick={mode === 'video' ? toggleVideoRecording : capturePhoto}
                    aria-label={mode === 'video' ? 'Record video' : 'Capture photo'}
                    style={{
                      width: 68,
                      height: 68,
                      borderRadius: '50%',
                      border: `3.5px solid ${isRecording ? '#FF4F04' : '#fff'}`,
                      background: 'transparent',
                      padding: isRecording ? 16 : 4,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      cursor: 'pointer',
                    }}
                  >
                    <span style={{ width: '100%', height: '100%', borderRadius: isRecording ? 7 : '50%', background: mode === 'video' || isRecording ? '#FF4F04' : '#fff' }} />
                  </button>
                  <button
                    type="button"
                    disabled={isRecording}
                    onClick={() => setFacingMode((m) => (m === 'environment' ? 'user' : 'environment'))}
                    aria-label="Flip camera"
                    style={{ width: 42, height: 42, borderRadius: '50%', background: 'rgba(21,24,33,0.86)', border: '1px solid rgba(255,255,255,0.22)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                  >
                    <ArrowsClockwise size={18} weight="bold" />
                  </button>
                </div>
              )}
            </div>
          </>
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', gap: 7, overflowX: 'auto' }}>
              {STORY_FONTS.map((f) => {
                const activeF = Math.floor(textStyle / 3) % STORY_FONTS.length === f.id;
                return (
                  <button
                    key={f.id}
                    type="button"
                    onClick={() => setTextStyle(f.id * 3 + (textStyle % 3))}
                    style={{
                      padding: '5px 12px',
                      borderRadius: 99,
                      fontSize: 12,
                      fontFamily: f.family,
                      fontWeight: f.weight,
                      background: activeF ? '#FFFFFF' : 'rgba(18,20,26,0.75)',
                      color: activeF ? '#0A0B0E' : '#FFFFFF',
                      flexShrink: 0,
                    }}
                  >
                    {f.label}
                  </button>
                );
              })}
            </div>
            <div style={{ display: 'flex', gap: 10 }}>
              {STORY_BG_PRESETS.map((p, idx) => (
                <button
                  key={p.label}
                  type="button"
                  onClick={() => setPresetIdx(idx)}
                  style={{ width: 38, height: 38, borderRadius: '50%', background: `linear-gradient(180deg, ${p.start}, ${p.end})`, border: presetIdx === idx ? '2.5px solid #fff' : '1px solid rgba(255,255,255,0.25)', display: 'flex', alignItems: 'center', justifyContent: 'center', color: '#fff' }}
                >
                  {presetIdx === idx && <Check size={14} weight="bold" />}
                </button>
              ))}
            </div>
          </div>
        )}

        <div style={{ display: 'flex', gap: 8 }}>
          <button
            type="button"
            onClick={() => setCloseFriends((v) => !v)}
            style={{ height: 48, borderRadius: 99, background: 'rgba(21,24,33,0.86)', border: `1px solid ${closeFriends ? '#22C55E' : 'rgba(255,255,255,0.16)'}`, color: '#fff', padding: '0 14px', display: 'inline-flex', alignItems: 'center', gap: 7, fontSize: 12.5, fontWeight: 700, flexShrink: 0 }}
          >
            <span style={{ width: 8, height: 8, borderRadius: '50%', background: closeFriends ? '#22C55E' : '#FF4F04' }} />
            {closeFriends ? 'Close Friends' : 'Your Story'}
          </button>
          {(mode === 'photo' || mode === 'video') && mediaUrl && onPostToFeed && (
            <button
              type="button"
              onClick={() => onPostToFeed(mediaUrl, mediaIsVideo, caption.trim())}
              style={{ height: 48, borderRadius: 99, padding: '0 16px', background: 'rgba(255,79,4,0.18)', border: '1px solid #FF4F04', color: '#fff', fontSize: 13.5, fontWeight: 800, flexShrink: 0 }}
            >
              Post
            </button>
          )}
          {(() => {
            const videoTooLong = mediaIsVideo && videoDurationSec > MAX_STORY_VIDEO_SECONDS + 0.5;
            const videoTooLarge = mediaIsVideo && videoSizeBytes > MAX_STORY_VIDEO_BYTES;
            const shareDisabled = (mode !== 'text' && mode !== 'post' && !mediaUrl) || videoTooLong || videoTooLarge;
            return (
          <button
            type="button"
            disabled={shareDisabled}
            onClick={() =>
              onPublish(
                {
                  id: `st-self-${Date.now()}`,
                  type: mode === 'post' && initialSharedPost ? 'post' : mode !== 'text' ? (mediaIsVideo ? 'video' : 'photo') : 'text',
                  mediaUrl: mode !== 'text' && mode !== 'post' ? mediaUrl : undefined,
                  mediaFit,
                  sharedPost: mode === 'post' && initialSharedPost ? { ...initialSharedPost, offsetX: cardOffset.x, offsetY: cardOffset.y, scale: cardScale } : undefined,
                  caption: caption.trim() || (mode === 'text' ? 'Good energy today' : ''),
                  bgStart: preset.start,
                  bgEnd: preset.end,
                  musicTag: selectedMusic || undefined,
                  campusSticker: locationLabel || undefined,
                  locationStyle,
                  locationOffsetX: locOffset.x,
                  locationOffsetY: locOffset.y,
                  textOverlay: textOverlay.trim() || undefined,
                  textStyle,
                  stickers: stickers.length ? stickers : undefined,
                  filterId: filterId !== 'none' ? filterId : undefined,
                  timeAgo: 'now',
                  viewers: [],
                },
                closeFriends,
              )
            }
            style={{ flex: 1, height: 48, borderRadius: 99, opacity: shareDisabled ? 0.45 : 1, background: closeFriends ? '#22C55E' : '#fff', color: closeFriends ? '#fff' : '#0A0B0E', fontSize: 14, fontWeight: 800 }}
          >
            Share Story
          </button>
            );
          })()}
        </div>
        {stickers.length > 0 && (
          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
            {stickers.map((st) => (
              <span key={st.id} style={{ display: 'inline-flex', alignItems: 'center', gap: 6, padding: '4px 10px', borderRadius: 999, background: 'rgba(255,79,4,0.2)', border: '1px solid rgba(255,79,4,0.45)', fontSize: 11.5, fontWeight: 700, color: '#fff' }}>
                {st.type === 'poll' ? 'Poll' : st.type === 'slider' ? st.emoji || '🔥' : 'Q&A'}: {st.prompt}
                <button type="button" onClick={() => setStickers((prev) => prev.filter((x) => x.id !== st.id))} style={{ color: '#fff', display: 'inline-flex' }} aria-label="Remove sticker">
                  <X size={11} weight="bold" />
                </button>
              </span>
            ))}
          </div>
        )}
      </div>

      {showLocationSheet && (
        <div className="sheet-backdrop" onClick={() => setShowLocationSheet(false)} style={{ zIndex: 265 }}>
          <div className="sheet-panel" onClick={(e) => e.stopPropagation()} style={{ padding: '16px 20px 26px', display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <strong style={{ fontSize: 17 }}>Location sticker</strong>
              {locationLabel && (
                <button type="button" onClick={() => { setLocationLabel(null); setLocOffset({ x: 0, y: 0 }); setShowLocationSheet(false); }} style={{ fontSize: 13, fontWeight: 700, color: 'var(--crimson)' }}>
                  Remove location
                </button>
              )}
            </div>
            <div className="kchat-search" style={{ height: 42 }}>
              <MagnifyingGlass size={15} weight="bold" color="var(--ink-muted)" />
              <input value={locationQuery} onChange={(e) => setLocationQuery(e.target.value)} placeholder="Search any city, campus, or place..." />
            </div>
            {locationQuery.trim() && (
              <button
                type="button"
                onClick={() => { setLocationLabel(locationQuery.trim()); setLocationQuery(''); setShowLocationSheet(false); }}
                style={{ padding: '11px 14px', borderRadius: 12, background: 'rgba(255,79,4,0.12)', color: 'var(--ink-primary)', fontWeight: 700, fontSize: 13.5, display: 'flex', alignItems: 'center', gap: 8, textAlign: 'left' }}
              >
                <MapPin size={15} color="#FF4F04" weight="fill" /> Use "{locationQuery.trim()}"
              </button>
            )}
            {searchingPlaces && (
              <div style={{ fontSize: 12, color: 'var(--ink-muted)', padding: '0 4px' }}>Searching places...</div>
            )}
            <div style={{ overflowY: 'auto', maxHeight: 300, display: 'flex', flexDirection: 'column', gap: 6 }}>
              {Array.from(new Set([
                ...(locationQuery.trim().length >= 2 ? remotePlaces : []),
                ...STORY_LOCATIONS.filter((l) => !locationQuery.trim() || l.toLowerCase().includes(locationQuery.toLowerCase())),
              ])).map((loc) => (
                <button
                  key={loc}
                  type="button"
                  onClick={() => { setLocationLabel(loc); setShowLocationSheet(false); }}
                  style={{ padding: '11px 14px', borderRadius: 12, background: locationLabel === loc ? 'rgba(255,79,4,0.12)' : 'var(--bg-subtle)', color: 'var(--ink-primary)', fontWeight: 600, fontSize: 13.5, display: 'flex', alignItems: 'center', gap: 10, textAlign: 'left' }}
                >
                  <MapPin size={15} color="#FF4F04" weight="fill" /> {loc}
                </button>
              ))}
            </div>
          </div>
        </div>
      )}

      {showMusicSheet && (
        <div className="sheet-backdrop" onClick={() => setShowMusicSheet(false)} style={{ zIndex: 265 }}>
          <div className="sheet-panel" onClick={(e) => e.stopPropagation()} style={{ padding: '16px 20px 26px', display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <strong style={{ fontSize: 17 }}>Add music</strong>
              {selectedMusic && (
                <button type="button" onClick={() => { setSelectedMusic(null); setShowMusicSheet(false); }} style={{ fontSize: 13, fontWeight: 700, color: 'var(--crimson)' }}>
                  Remove music
                </button>
              )}
            </div>
            {STORY_MUSIC_TRACKS.map((track) => (
              <button
                key={track}
                type="button"
                onClick={() => { setSelectedMusic(track); setShowMusicSheet(false); }}
                style={{ padding: '12px 14px', borderRadius: 12, background: selectedMusic === track ? 'rgba(255,79,4,0.14)' : 'var(--bg-subtle)', color: 'var(--ink-primary)', fontWeight: 600, fontSize: 14, display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}
              >
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 10 }}><MusicNotes size={16} color="#FF4F04" weight="fill" /> {track}</span>
                {selectedMusic === track && <Check size={14} color="#FF4F04" weight="bold" />}
              </button>
            ))}
          </div>
        </div>
      )}

      {showStickerSheet && (
        <div className="sheet-backdrop" onClick={() => setShowStickerSheet(false)} style={{ zIndex: 265 }}>
          <div className="sheet-panel" onClick={(e) => e.stopPropagation()} style={{ padding: '16px 20px 26px', display: 'flex', flexDirection: 'column', gap: 12 }}>
            <strong style={{ fontSize: 17 }}>Interactive sticker</strong>
            <div style={{ display: 'flex', gap: 6 }}>
              {(['poll', 'question', 'slider'] as const).map((t) => (
                <button
                  key={t}
                  type="button"
                  onClick={() => setStickerTab(t)}
                  style={{ flex: 1, height: 34, borderRadius: 999, border: 'none', fontSize: 12.5, fontWeight: 800, background: stickerTab === t ? '#FF4F04' : 'var(--bg-subtle)', color: stickerTab === t ? '#fff' : 'var(--ink-primary)', cursor: 'pointer', textTransform: 'capitalize' }}
                >
                  {t === 'question' ? 'Q&A' : t}
                </button>
              ))}
            </div>
            <input
              value={stkPrompt}
              onChange={(e) => setStkPrompt(e.target.value)}
              maxLength={80}
              placeholder={stickerTab === 'poll' ? 'Ask a campus poll...' : stickerTab === 'slider' ? 'Rate the vibe...' : 'Ask me anything...'}
              style={{ height: 42, borderRadius: 12, border: '1px solid var(--border-hairline)', background: 'var(--bg-subtle)', color: 'var(--ink-primary)', padding: '0 12px', fontSize: 13.5, outline: 'none' }}
            />
            {stickerTab === 'poll' && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <input value={stkOptA} onChange={(e) => setStkOptA(e.target.value)} maxLength={32} placeholder="Option A (e.g. Yes)" style={{ height: 40, borderRadius: 12, border: '1px solid var(--border-hairline)', background: 'var(--bg-subtle)', color: 'var(--ink-primary)', padding: '0 12px', fontSize: 13, outline: 'none' }} />
                <input value={stkOptB} onChange={(e) => setStkOptB(e.target.value)} maxLength={32} placeholder="Option B (e.g. No)" style={{ height: 40, borderRadius: 12, border: '1px solid var(--border-hairline)', background: 'var(--bg-subtle)', color: 'var(--ink-primary)', padding: '0 12px', fontSize: 13, outline: 'none' }} />
              </div>
            )}
            {stickerTab === 'slider' && (
              <div style={{ display: 'flex', gap: 8, justifyContent: 'center' }}>
                {['🔥', '❤️', '😂', '🎓'].map((em) => (
                  <button key={em} type="button" onClick={() => setStkEmoji(em)} style={{ fontSize: 22, padding: '6px 14px', borderRadius: 12, background: stkEmoji === em ? 'rgba(255,79,4,0.2)' : 'var(--bg-subtle)', border: stkEmoji === em ? '1.5px solid #FF4F04' : '1px solid transparent', cursor: 'pointer' }}>
                    {em}
                  </button>
                ))}
              </div>
            )}
            <button
              type="button"
              onClick={() => {
                const prompt = stkPrompt.trim() || (stickerTab === 'poll' ? 'Quick poll' : stickerTab === 'slider' ? 'Vibe check' : 'Ask me anything');
                const nextSticker =
                  stickerTab === 'poll'
                    ? { id: `stk-${Date.now()}`, type: 'poll' as const, prompt, options: [stkOptA.trim() || 'Yes', stkOptB.trim() || 'No'] }
                    : stickerTab === 'slider'
                      ? { id: `stk-${Date.now()}`, type: 'slider' as const, prompt, emoji: stkEmoji }
                      : { id: `stk-${Date.now()}`, type: 'question' as const, prompt };
                setStickers((prev) => [...prev.filter((x) => x.type !== stickerTab), nextSticker]);
                setStkPrompt('');
                setStkOptA('');
                setStkOptB('');
                setShowStickerSheet(false);
              }}
              style={{ height: 44, borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 14, fontWeight: 800, border: 'none', cursor: 'pointer' }}
            >
              Add sticker
            </button>
          </div>
        </div>
      )}

      {showArLens && (
        <KruzCameraModal
          onClose={() => setShowArLens(false)}
          onCapture={({ previewUrl, type, filterId: capturedFilter }) => {
            setShowArLens(false);
            setMediaUrl(previewUrl);
            setMediaIsVideo(type === 'video');
            setMode(type === 'video' ? 'video' : 'photo');
            setFilterId(capturedFilter || 'none');
          }}
        />
      )}
    </div>
  );
}
