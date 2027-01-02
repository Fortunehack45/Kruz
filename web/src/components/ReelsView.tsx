import { useEffect, useMemo, useRef, useState } from 'react';
import { isWithinEditWindow } from '../utils/editWindow';
import { rankReelsV18FusedBatch } from '../engine/rustCore';
import {
  computeTopicAffinityInputs,
  inferPostTopics,
  kruzFeedTelemetry,
  parseRelativeAgeHours,
  type RankingSignals,
} from '../services/feedTelemetry';
import {
  ArrowUp,
  At,
  BookmarkSimple,
  CaretDown,
  Check,
  Coins,
  Export,
  EyeSlash,
  Heart,
  MusicNotes,
  PencilSimple,
  PencilSimpleLine,
  Play,
  Plus,
  Repeat,
  Smiley,
  SpeakerHigh,
  SpeakerSlash,
  X,
} from '@phosphor-icons/react';
import type { ReelItem, UserProfile } from '../types';
import { fmtCompactCount } from '../utils/formatCount';
import { Avatar } from './Avatar';
import { AffiliateBadge, CommentFillGlyph, KzCoinMark, ShareFatFillGlyph, VerifiedSeal, ViewsGlyph } from './Icons';
import { activeMentionQuery, insertMentionHandle, MentionSuggestions, RichText } from './RichText';
import { RichEmojiInput } from './RichEmojiInput';
import { EmojiShortcodeSuggestions, GifAndEmojiPicker } from './GifAndEmojiPicker';
import { activeEmojiShortcodeQuery, insertEmojiToken, trackEmojiUsageInText } from '../services/customEmojiStore';
import { useDraggableSheet } from './useDraggableSheet';
import { getCreatorMonetizationPublic } from '../services/monetizationApi';
import { updateWebMediaSession } from '../services/mediaSession';

const QUICK_EMOJIS = ['😂', '❤️', '🔥', '😭', '💀', '👏', '😍'];

interface ReelsViewProps {
  reels: ReelItem[];
  currentUser: UserProfile;
  dataSaver: boolean;
  initialCommentReelId?: string | null;
  initialReelId?: string | null;
  initialOpenComments?: boolean;
  initialCommentId?: string | null;
  focusCommentNonce?: number;
  repostedReelNotes?: Record<string, string>;
  currentUserId?: string;
  rankingSignals?: RankingSignals;
  rankingEpoch?: number;
  onToggleLike: (id: string) => void;
  onToggleBookmark: (id: string) => void;
  onToggleFollow: (id: string) => void;
  onAddComment: (id: string, text: string, parentCommentId?: string, anonymousMask?: boolean, mediaUrl?: string | null) => void;
  onDeleteComment?: (reelId: string, commentId: string, body?: string) => void;
  onToggleCommentLike?: (reelId: string, commentId: string) => void;
  onToggleCommentRepost?: (reelId: string, commentId: string) => void;
  onToggleCommentBookmark?: (reelId: string, commentId: string) => void;
  onQuoteComment?: (reel: ReelItem, comment: import('../types').ReelComment) => void;
  onShareComment?: (reel: ReelItem, comment: import('../types').ReelComment) => void;
  onOpenPostMarket?: (reel: ReelItem) => void;
  onOpenPostAnalytics?: (postId: string) => void;
  onTipCreator?: (reel: ReelItem) => void;
  onOpenShareSheet?: (reel: ReelItem) => void;
  onToggleReelRepost?: (reel: ReelItem) => void;
  onOpenRepostNote?: (reel: ReelItem) => void;
  onOpenProfile?: (handle: string) => void;
  onSearchHashtag?: (tag: string) => void;
  onOpenCommunity?: (slug: string) => void;
  onEditReel?: (reel: ReelItem) => void;
  onEditComment?: (reelId: string, comment: import('../types').ReelComment) => void;
  onOpenEditHistory?: (reel: ReelItem) => void;
  onOpenCommentEditHistory?: (comment: import('../types').ReelComment) => void;
  onDeleteReel?: (id: string) => void;
  onToast: (msg: string) => void;
}

function fmt(n: number) {
  return fmtCompactCount(n);
}

export function ReelsView({
  reels,
  currentUser,
  initialCommentReelId = null,
  initialReelId = null,
  initialOpenComments = false,
  initialCommentId = null,
  focusCommentNonce = 0,
  repostedReelNotes = {},
  currentUserId,
  rankingSignals,
  rankingEpoch = 0,
  onToggleLike,
  onToggleBookmark,
  onToggleFollow,
  onAddComment,
  onDeleteComment,
  onToggleCommentLike,
  onToggleCommentRepost,
  onToggleCommentBookmark,
  onQuoteComment,
  onShareComment,
  onOpenPostMarket,
  onOpenPostAnalytics,
  onTipCreator,
  onOpenShareSheet,
  onToggleReelRepost,
  onOpenRepostNote,
  onOpenProfile,
  onSearchHashtag,
  onOpenCommunity,
  onEditReel,
  onEditComment,
  onOpenEditHistory,
  onOpenCommentEditHistory,
  onDeleteReel,
  onToast,
}: ReelsViewProps) {
  const [feedTab, setFeedTab] = useState<'following' | 'for-you' | 'live'>('for-you');
  const [pausedIds, setPausedIds] = useState<string[]>([]);
  const [isMuted, setIsMuted] = useState(false);
  const [autoplayBlocked, setAutoplayBlocked] = useState(false);
  const videoRefs = useRef<Record<string, HTMLVideoElement | null>>({});
  const [heartBursts, setHeartBursts] = useState<{ id: number; reelId: string; x: number; y: number; tilt: number }[]>([]);
  const singleTapTimerRef = useRef<number | null>(null);
  const [commentReelId, setCommentReelId] = useState<string | null>(initialCommentReelId);
  const [focusedReelId, setFocusedReelId] = useState<string | null>(initialReelId || initialCommentReelId);
  const [isDesktopReels, setIsDesktopReels] = useState<boolean>(() =>
    typeof window !== 'undefined' ? window.innerWidth >= 1024 : false,
  );
  const scrollerRef = useRef<HTMLDivElement | null>(null);
  const [commentDraft, setCommentDraft] = useState('');
  const [commentMediaUrl, setCommentMediaUrl] = useState<string | null>(null);
  const [commentGifEmojiTab, setCommentGifEmojiTab] = useState<'gif' | 'custom' | 'emoji' | null>(null);
  const [commentAnon, setCommentAnon] = useState(false);
  const [replyTo, setReplyTo] = useState<{ id: string; user: string } | null>(null);
  const [expandedReplies, setExpandedReplies] = useState<Record<string, boolean>>({});
  const [highlightedCommentId, setHighlightedCommentId] = useState<string | null>(null);
  const [likedComments, setLikedComments] = useState<Record<string, boolean>>({});
  const [followStage, setFollowStage] = useState<Record<string, 'plus' | 'confirming' | 'gone'>>({});
  const [tipsEnabledByHandle, setTipsEnabledByHandle] = useState<Record<string, boolean>>({});
  const requestedTipHandlesRef = useRef<Set<string>>(new Set());
  const [repostCommentTarget, setRepostCommentTarget] = useState<import('../types').ReelComment | null>(null);
  const lastTapRef = useRef<number>(0);
  const commentSheet = useDraggableSheet({
    allowExpand: true,
    defaultHeight: '62%',
    expandedHeight: '82%',
    onDismiss: () => { setCommentReelId(null); setReplyTo(null); },
  });

  const reelIdsKey = useMemo(() => reels.map((r) => r.id).join(','), [reels]);
  const orderedReelIds = useMemo(() => {
    const base = feedTab === 'for-you' ? reels : reels.filter((r) => (feedTab === 'live' ? r.isLivePk : Boolean(r.followingCreator || rankingSignals?.followingHandles.has(r.creator.handle.toLowerCase()))));
    if (feedTab !== 'for-you') return base.map((r) => r.id);
    const scores = rankReelsV18FusedBatch(
      base.map((r) => {
        const ageHours = parseRelativeAgeHours(r.timeAgo);
        const authorKey = r.creator.handle.replace(/^@/, '').toLowerCase();
        const topics = inferPostTopics(undefined, undefined, `${r.caption} ${r.soundTitle}`);
        const { interestOverlap, topicWeight } = rankingSignals
          ? computeTopicAffinityInputs(rankingSignals, topics)
          : { interestOverlap: 0, topicWeight: 0 };
        const aSig = rankingSignals?.authorSignals[authorKey];
        const avgWatchSecs = r.avgDwellMs && r.avgDwellMs > 0 ? r.avgDwellMs / 1000 : Math.min(r.durationSec || 15, 6);
        const watchRatio = Math.min(3, avgWatchSecs / Math.max(3, r.durationSec || 15));
        return {
          watchRatio,
          rewatches: r.rewatches ?? 0,
          avgWatchSecs,
          likes: r.likes,
          comments: (r.commentCount ?? 0) || r.comments.length,
          shares: r.shares,
          saves: r.bookmarked ? 1 : 0,
          skips: r.skips ?? 0,
          ageHours,
          isFollowing: Boolean(r.followingCreator || rankingSignals?.followingHandles.has(authorKey)),
          campusMatch: rankingSignals?.campus ? r.creator.campus === rankingSignals.campus : false,
          interestOverlap,
          authorDwellSecs: (aSig?.dwellMs ?? 0) / 1000,
          authorSkips: aSig?.skips ?? 0,
          authorEngagements: aSig?.engagements ?? 0,
          topicWeight,
        };
      }),
    );
    return base
      .map((r, i) => ({ id: r.id, score: scores[i] ?? 0, idx: i }))
      .sort((a, b) => b.score - a.score || a.idx - b.idx)
      .map((x) => x.id);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [reelIdsKey, feedTab, rankingEpoch]);

  const visible = useMemo(() => {
    const byId = new Map(reels.map((r) => [r.id, r]));
    const list = orderedReelIds.map((id) => byId.get(id)).filter((x): x is ReelItem => Boolean(x));
    return list.length > 0 ? list : reels;
  }, [orderedReelIds, reels]);

  const visibleByIdRef = useRef<Map<string, ReelItem>>(new Map());
  useEffect(() => {
    visibleByIdRef.current = new Map(visible.map((r) => [r.id, r]));
  }, [visible]);

  // Single IntersectionObserver for TikTok-style Reel view, completion & fast-skip telemetry
  useEffect(() => {
    if (typeof IntersectionObserver === 'undefined') return undefined;
    const nodes = document.querySelectorAll('[data-reel-id]');
    if (!nodes.length) return undefined;
    const obs = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          const rid = (entry.target as HTMLElement).dataset.reelId;
          if (!rid) continue;
          if (entry.isIntersecting && entry.intersectionRatio >= 0.6) {
            const r = visibleByIdRef.current.get(rid);
            if (r) {
              setFocusedReelId(rid);
              kruzFeedTelemetry.onReelEnter(rid, r.durationSec || 15, r.creator.handle, inferPostTopics(undefined, undefined, `${r.caption} ${r.soundTitle}`));
            }
          } else {
            kruzFeedTelemetry.onReelExit(rid);
          }
        }
      },
      { threshold: [0.6] },
    );
    nodes.forEach((n) => obs.observe(n));
    return () => {
      nodes.forEach((n) => {
        const rid = (n as HTMLElement).dataset.reelId;
        if (rid) kruzFeedTelemetry.onReelExit(rid);
      });
      obs.disconnect();
    };
  }, [orderedReelIds]);

  useEffect(() => {
    if (typeof window === 'undefined' || !window.matchMedia) return;
    const mq = window.matchMedia('(min-width: 1024px)');
    const sync = () => setIsDesktopReels(mq.matches);
    sync();
    mq.addEventListener('change', sync);
    return () => mq.removeEventListener('change', sync);
  }, []);

  useEffect(() => {
    if (!focusedReelId || !visible.some((r) => r.id === focusedReelId)) {
      if (visible[0]?.id) setFocusedReelId(visible[0].id);
    }
  }, [visible, focusedReelId]);

  useEffect(() => {
    const handles = Array.from(
      new Set(
        visible
          .map((r) => r.creator.handle.replace(/^@+/, '').toLowerCase())
          .filter((h) => h && h !== currentUser.handle.toLowerCase()),
      ),
    );
    handles.forEach((h) => {
      if (requestedTipHandlesRef.current.has(h)) return;
      requestedTipHandlesRef.current.add(h);
      void getCreatorMonetizationPublic(h).then((info) => {
        setTipsEnabledByHandle((prev) => ({ ...prev, [h]: Boolean(info?.tips_enabled) }));
      });
    });
  }, [visible, currentUser.handle]);

  const activeReel = reels.find((r) => r.id === commentReelId) || null;
  const desktopPanelReel =
    reels.find((r) => r.id === (commentReelId || focusedReelId)) || visible[0] || null;

  useEffect(() => {
    if (!initialReelId) return undefined;
    const el = document.querySelector(`[data-reel-id="${initialReelId}"]`);
    if (el) el.scrollIntoView({ behavior: 'smooth', block: 'center' });
    const targetReel = reels.find((r) => r.id === initialReelId);
    if (targetReel && (initialOpenComments || initialCommentId)) {
      setFocusedReelId(initialReelId);
      setCommentReelId(initialReelId);
      if (initialCommentId) {
        const parent = targetReel.comments.find((c) => c.replies?.some((rep) => rep.id === initialCommentId));
        if (parent) {
          setExpandedReplies((prev) => ({ ...prev, [parent.id]: true }));
        }
        setHighlightedCommentId(initialCommentId);
        const scrollT = window.setTimeout(() => {
          const cEl = document.querySelector(`[data-reel-comment-id="${initialCommentId}"]`);
          if (cEl) cEl.scrollIntoView({ behavior: 'smooth', block: 'center' });
        }, 160);
        const clearT = window.setTimeout(() => {
          setHighlightedCommentId((cur) => (cur === initialCommentId ? null : cur));
        }, 2700);
        return () => {
          window.clearTimeout(scrollT);
          window.clearTimeout(clearT);
        };
      }
    }
    return undefined;
  }, [initialReelId, initialOpenComments, initialCommentId, focusCommentNonce, reels]);

  const handleStageTap = (reel: ReelItem, e: React.MouseEvent<HTMLElement>) => {
    const now = Date.now();
    const rect = e.currentTarget.getBoundingClientRect();
    const x = e.clientX - rect.left;
    const y = e.clientY - rect.top;
    if (now - lastTapRef.current < 260) {
      if (singleTapTimerRef.current) {
        window.clearTimeout(singleTapTimerRef.current);
        singleTapTimerRef.current = null;
      }
      if (!reel.liked) onToggleLike(reel.id);
      const bId = Date.now() + Math.random();
      const tilt = Math.random() * 24 - 12;
      setHeartBursts((prev) => [...prev.slice(-5), { id: bId, reelId: reel.id, x, y, tilt }]);
      window.setTimeout(() => setHeartBursts((prev) => prev.filter((b) => b.id !== bId)), 700);
    } else {
      singleTapTimerRef.current = window.setTimeout(() => {
        setPausedIds((prev) =>
          prev.includes(reel.id) ? prev.filter((r) => r !== reel.id) : [...prev, reel.id],
        );
        singleTapTimerRef.current = null;
      }, 220);
    }
    lastTapRef.current = now;
  };

  useEffect(() => {
    const active = visible.find((r) => r.id === focusedReelId) || visible[0];
    if (!active) return;
    const isPaused = pausedIds.includes(active.id);
    updateWebMediaSession({
      title: active.caption || `@${active.creator.handle}`,
      artist: `${active.creator.name || active.creator.handle} · Reel`,
      artworkUrl: active.thumbnailUrl || active.creator.avatarUrl,
      isPlaying: !isPaused,
      canSeek: false,
      onPlayPause: () => setPausedIds((prev) => (prev.includes(active.id) ? prev.filter((x) => x !== active.id) : [...prev, active.id])),
    });
  }, [focusedReelId, visible[0]?.id, pausedIds]);

  // Observe which reel slide is in view (threshold 0.65)
  useEffect(() => {
    const scroller = scrollerRef.current;
    if (!scroller || typeof IntersectionObserver === 'undefined') return undefined;
    const observer = new IntersectionObserver(
      (entries) => {
        let bestId: string | null = null;
        let bestRatio = 0;
        entries.forEach((entry) => {
          if (entry.isIntersecting && entry.intersectionRatio >= 0.65 && entry.intersectionRatio > bestRatio) {
            bestRatio = entry.intersectionRatio;
            bestId = (entry.target as HTMLElement).getAttribute('data-reel-id');
          }
        });
        if (bestId) setFocusedReelId(bestId);
      },
      { root: scroller, threshold: [0.25, 0.65, 0.9] },
    );
    const slides = scroller.querySelectorAll('.reel-slide');
    slides.forEach((s) => observer.observe(s));
    return () => observer.disconnect();
  }, [visible.length, feedTab]);

  // Centralized single-active-video playback controller with autoplay fallback
  useEffect(() => {
    const activeId = (focusedReelId && visible.some((r) => r.id === focusedReelId))
      ? focusedReelId
      : visible[0]?.id || null;
    Object.entries(videoRefs.current).forEach(([id, el]) => {
      if (!el) return;
      if (id !== activeId) {
        if (!el.paused) el.pause();
        if (el.currentTime > 0) {
          try { el.currentTime = 0; } catch {}
        }
        return;
      }
      el.muted = isMuted;
      if (pausedIds.includes(id)) {
        if (!el.paused) el.pause();
        return;
      }
      if (document.hidden) return;
      const playPromise = el.play();
      if (playPromise && typeof playPromise.catch === 'function') {
        playPromise.catch((err: unknown) => {
          const name = (err as { name?: string })?.name;
          if (name === 'NotAllowedError' && !el.muted) {
            el.muted = true;
            setIsMuted(true);
            setAutoplayBlocked(true);
            el.play().catch(() => {});
          }
        });
      }
    });
  }, [focusedReelId, pausedIds, isMuted, visible]);

  // Pause when browser tab becomes hidden & clean up all videos on unmount
  useEffect(() => {
    const onVisibility = () => {
      if (document.hidden) {
        Object.values(videoRefs.current).forEach((el) => {
          if (el && !el.paused) el.pause();
        });
      }
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      document.removeEventListener('visibilitychange', onVisibility);
      Object.values(videoRefs.current).forEach((el) => {
        if (el) {
          el.pause();
          el.removeAttribute('src');
          el.load();
        }
      });
      videoRefs.current = {};
    };
  }, []);

  const submitCommentFor = (target: ReelItem | null) => {
    if (!target || (!commentDraft.trim() && !commentMediaUrl)) return;
    if (commentDraft.trim()) trackEmojiUsageInText(commentDraft);
    onAddComment(target.id, commentDraft.trim(), replyTo?.id, commentAnon, commentMediaUrl);
    if (replyTo) {
      setExpandedReplies((prev) => ({ ...prev, [replyTo.id]: true }));
    }
    setCommentDraft('');
    setCommentMediaUrl(null);
    setReplyTo(null);
  };

  const submitComment = () => submitCommentFor(activeReel || (isDesktopReels ? desktopPanelReel : null));

  const toggleCommentLike = (id: string) => {
    setLikedComments((prev) => ({ ...prev, [id]: !prev[id] }));
  };

  const renderCommentItemsAndComposer = (targetReel: ReelItem) => (
    <>
      <div className="tt-comment-list">
        {targetReel.comments.length === 0 ? (
          <div style={{ padding: '28px 12px', textAlign: 'center', color: 'var(--ink-muted)', fontSize: 13 }}>
            No comments yet. Be the first to reply.
          </div>
        ) : targetReel.comments.map((c) => {
          const cLiked = Boolean(c.liked || likedComments[c.id]);
          const cLikes = c.likes;
          const replies = c.replies ?? [];
          const isExpanded = Boolean(expandedReplies[c.id]);
          const isAnonC = Boolean(c.anonymousMask);
          const isSelfComment = Boolean(
            (currentUserId && c.authorId && c.authorId === currentUserId) ||
              (!isAnonC && currentUser.handle && c.user.toLowerCase() === currentUser.handle.toLowerCase()),
          );
          const showVerified = !isAnonC && (isSelfComment ? Boolean(currentUser.verified) : Boolean(c.verified));
          const cBadgeIsOrg = !isAnonC && (isSelfComment ? currentUser.avatarShape === 'square' : Boolean(c.isOrg));
          const cBadgeIsGov = !isAnonC && (isSelfComment ? Boolean(currentUser.isGov) : Boolean(c.isGov));

          return (
            <div key={c.id}>
              <div
                data-reel-comment-id={c.id}
                className="tt-comment-row"
                style={
                  highlightedCommentId === c.id
                    ? {
                        background: 'rgba(255,79,4,0.14)',
                        border: '1px solid rgba(255,79,4,0.62)',
                        borderRadius: 12,
                        padding: '6px 8px',
                      }
                    : undefined
                }
              >
                {isAnonC ? (
                  <div style={{ width: 34, height: 34, borderRadius: '50%', background: '#2C2C32', display: 'flex', alignItems: 'center', justifyContent: 'center', color: '#A1A1AA', flexShrink: 0 }}>
                    <EyeSlash size={16} weight="fill" />
                  </div>
                ) : (
                  <Avatar initials={c.initials} color={c.color} src={c.avatarUrl} shape={c.avatarShape || (cBadgeIsOrg ? 'square' : 'circle')} size={34} />
                )}
                <div style={{ minWidth: 0 }}>
                  <div className="tt-comment-user" style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                    <span>{isAnonC ? 'Anonymous' : c.user}</span>
                    {showVerified && (
                      <VerifiedSeal size={12} variant={cBadgeIsGov ? 'gov' : cBadgeIsOrg ? 'org' : 'premium'} />
                    )}
                    {!isAnonC && c.affiliatedOrg && (
                      <AffiliateBadge orgName={c.affiliatedOrg} avatarUrl={c.affiliatedOrgAvatarUrl} size={12.5} />
                    )}
                    {!isAnonC && c.isCreator && <span className="tt-creator-tag">· Creator</span>}
                  </div>
                  <div className="tt-comment-text">
                    <RichText text={c.text} onHashtagClick={(t) => onToast(`#${t}`)} />
                  </div>
                  {c.mediaUrl && (
                    <div style={{ marginTop: 6, marginBottom: 4, maxWidth: 220 }}>
                      <img src={c.mediaUrl} alt="" style={{ width: '100%', maxHeight: 180, objectFit: 'cover', borderRadius: 10, display: 'block' }} loading="lazy" />
                    </div>
                  )}
                  <div className="tt-comment-meta" style={{ flexWrap: 'wrap', gap: 10 }}>
                    <span>{c.timeAgo}</span>
                    {(c.editedAt || (c.editCount ?? 0) > 0) && onOpenCommentEditHistory && (
                      <button
                        type="button"
                        className="tt-comment-reply-btn"
                        style={{ textDecoration: 'underline', textUnderlineOffset: 2 }}
                        onClick={() => onOpenCommentEditHistory(c)}
                      >
                        Edited
                      </button>
                    )}
                    <button
                      className="tt-comment-reply-btn"
                      onClick={() => setReplyTo({ id: c.id, user: c.user })}
                    >
                      Reply
                    </button>
                    <button
                      className="tt-comment-reply-btn"
                      style={{ display: 'inline-flex', alignItems: 'center', gap: 3, color: c.reposted ? '#22C55E' : undefined }}
                      onClick={() => {
                        if (onQuoteComment) {
                          setCommentReelId(targetReel.id);
                          setRepostCommentTarget(c);
                        } else {
                          onToggleCommentRepost?.(targetReel.id, c.id);
                        }
                      }}
                      aria-label="Repost or quote comment"
                    >
                      <Repeat size={13} weight={c.reposted ? 'bold' : 'regular'} />
                      {(c.reposts ?? 0) + (c.quotes ?? 0) > 0 && <span>{fmt((c.reposts ?? 0) + (c.quotes ?? 0))}</span>}
                    </button>
                    <button
                      className="tt-comment-reply-btn"
                      style={{ display: 'inline-flex', alignItems: 'center', color: c.bookmarked ? 'var(--brand)' : undefined }}
                      onClick={() => onToggleCommentBookmark?.(targetReel.id, c.id)}
                      aria-label="Bookmark comment"
                    >
                      <BookmarkSimple size={13} weight={c.bookmarked ? 'fill' : 'regular'} />
                    </button>
                    {onShareComment && (
                      <button
                        className="tt-comment-reply-btn"
                        style={{ display: 'inline-flex', alignItems: 'center' }}
                        onClick={() => onShareComment(targetReel, c)}
                        aria-label="Share comment"
                      >
                        <Export size={13} />
                      </button>
                    )}
                    {isSelfComment && onEditComment && (
                      <button
                        type="button"
                        className="tt-comment-reply-btn"
                        onClick={() => onEditComment(targetReel.id, c)}
                      >
                        Edit
                      </button>
                    )}
                    {isSelfComment && onDeleteComment && (
                      <button
                        className="tt-comment-reply-btn"
                        style={{ color: '#EF4444' }}
                        onClick={() => {
                          if (replyTo?.id === c.id) setReplyTo(null);
                          onDeleteComment(targetReel.id, c.id, c.text);
                        }}
                      >
                        Delete
                      </button>
                    )}
                    {c.likedByCreator && (
                      <span className="tt-liked-pill">Liked by creator</span>
                    )}
                  </div>

                  {replies.length > 0 && (
                    <button
                      className="tt-view-replies"
                      onClick={() => setExpandedReplies((prev) => ({ ...prev, [c.id]: !isExpanded }))}
                    >
                      <span className="tt-view-replies-dash" />
                      <span>
                        {isExpanded ? 'Hide replies' : `View ${replies.length} ${replies.length === 1 ? 'reply' : 'replies'}`}
                      </span>
                      <CaretDown
                        size={12}
                        weight="bold"
                        style={{ transform: isExpanded ? 'rotate(180deg)' : 'none', transition: 'transform 0.15s ease' }}
                      />
                    </button>
                  )}
                </div>

                <button
                  className={`tt-comment-like ${cLiked ? 'liked' : ''}`}
                  onClick={() => {
                    if (onToggleCommentLike) onToggleCommentLike(targetReel.id, c.id);
                    else toggleCommentLike(c.id);
                  }}
                  aria-label="Like comment"
                >
                  <Heart size={17} weight={cLiked ? 'fill' : 'regular'} />
                  <span>{fmt(cLikes)}</span>
                </button>
              </div>

              {isExpanded && replies.length > 0 && (
                <div className="tt-reply-indent">
                  {replies.map((r) => {
                    const rLiked = Boolean(r.liked || likedComments[r.id]);
                    const rLikes = r.likes;
                    return (
                      <div
                        key={r.id}
                        data-reel-comment-id={r.id}
                        className="tt-comment-row"
                        style={
                          highlightedCommentId === r.id
                            ? {
                                gridTemplateColumns: '26px 1fr 38px',
                                background: 'rgba(255,79,4,0.14)',
                                border: '1px solid rgba(255,79,4,0.62)',
                                borderRadius: 12,
                                padding: '6px 8px',
                              }
                            : { gridTemplateColumns: '26px 1fr 38px' }
                        }
                      >
                        <Avatar initials={r.initials} color={r.color} src={r.avatarUrl} shape={r.avatarShape || (r.isOrg ? 'square' : 'circle')} size={26} />
                        <div style={{ minWidth: 0 }}>
                          <div className="tt-comment-user">
                            <span>{r.user}</span>
                            {r.isCreator && <span className="tt-creator-tag">· Creator</span>}
                          </div>
                          <div className="tt-comment-text">
                            <RichText text={r.text} onHashtagClick={(t) => onToast(`#${t}`)} />
                          </div>
                          {r.mediaUrl && (
                            <div style={{ marginTop: 6, marginBottom: 4, maxWidth: 200 }}>
                              <img src={r.mediaUrl} alt="" style={{ width: '100%', maxHeight: 160, objectFit: 'cover', borderRadius: 10, display: 'block' }} loading="lazy" />
                            </div>
                          )}
                          <div className="tt-comment-meta" style={{ gap: 10 }}>
                            <span>{r.timeAgo}</span>
                            <button
                              className="tt-comment-reply-btn"
                              onClick={() => setReplyTo({ id: c.id, user: r.user })}
                            >
                              Reply
                            </button>
                            <button
                              className="tt-comment-reply-btn"
                              style={{ display: 'inline-flex', alignItems: 'center', color: r.reposted ? '#22C55E' : undefined }}
                              onClick={() => {
                                if (onQuoteComment) {
                                  setCommentReelId(targetReel.id);
                                  setRepostCommentTarget(r);
                                } else {
                                  onToggleCommentRepost?.(targetReel.id, r.id);
                                }
                              }}
                              aria-label="Repost or quote reply"
                            >
                              <Repeat size={12.5} weight={r.reposted ? 'bold' : 'regular'} />
                            </button>
                            <button
                              className="tt-comment-reply-btn"
                              style={{ display: 'inline-flex', alignItems: 'center', color: r.bookmarked ? 'var(--brand)' : undefined }}
                              onClick={() => onToggleCommentBookmark?.(targetReel.id, r.id)}
                              aria-label="Bookmark reply"
                            >
                              <BookmarkSimple size={12.5} weight={r.bookmarked ? 'fill' : 'regular'} />
                            </button>
                            {onShareComment && (
                              <button
                                className="tt-comment-reply-btn"
                                style={{ display: 'inline-flex', alignItems: 'center' }}
                                onClick={() => onShareComment(targetReel, r)}
                                aria-label="Share reply"
                              >
                                <Export size={12.5} />
                              </button>
                            )}
                            {Boolean(
                              (currentUserId && r.authorId && r.authorId === currentUserId) ||
                                (!r.anonymousMask && currentUser.handle && r.user.toLowerCase() === currentUser.handle.toLowerCase()),
                            ) && onEditComment && (
                              <button
                                className="tt-comment-reply-btn"
                                onClick={() => onEditComment(targetReel.id, r)}
                              >
                                Edit
                              </button>
                            )}
                            {Boolean(
                              (currentUserId && r.authorId && r.authorId === currentUserId) ||
                                (!r.anonymousMask && currentUser.handle && r.user.toLowerCase() === currentUser.handle.toLowerCase()),
                            ) && onDeleteComment && (
                              <button
                                className="tt-comment-reply-btn"
                                style={{ color: '#EF4444' }}
                                onClick={() => onDeleteComment(targetReel.id, r.id, r.text)}
                              >
                                Delete
                              </button>
                            )}
                          </div>
                        </div>
                        <button
                          className={`tt-comment-like ${rLiked ? 'liked' : ''}`}
                          onClick={() => {
                            if (onToggleCommentLike) onToggleCommentLike(targetReel.id, r.id);
                            else toggleCommentLike(r.id);
                          }}
                          aria-label="Like reply"
                        >
                          <Heart size={15} weight={rLiked ? 'fill' : 'regular'} />
                          <span>{fmt(rLikes)}</span>
                        </button>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          );
        })}
      </div>

      {(() => {
        const mq = activeMentionQuery(commentDraft);
        return mq !== null ? (
          <MentionSuggestions
            query={mq}
            onSelect={(handle) => setCommentDraft((prev) => insertMentionHandle(prev, handle))}
          />
        ) : null;
      })()}
      <div className="tt-comment-bottom">
        {replyTo && (
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', fontSize: 12, color: 'var(--ink-muted)', paddingBottom: 6 }}>
            <span>
              Replying to <strong style={{ color: 'var(--brand)' }}>@{replyTo.user}</strong>
            </span>
            <button onClick={() => setReplyTo(null)} aria-label="Cancel reply" style={{ color: 'var(--ink-muted)' }}>
              <X size={13} weight="bold" />
            </button>
          </div>
        )}
        <div className="tt-emoji-strip">
          {QUICK_EMOJIS.map((em) => (
            <button
              key={em}
              className="tt-emoji-btn"
              onClick={() => setCommentDraft((d) => `${d}${em}`)}
              aria-label={`Insert ${em}`}
            >
              {em}
            </button>
          ))}
        </div>

        {commentAnon && (
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12, paddingBottom: 6 }}>
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, color: 'var(--brand)', fontWeight: 600 }}>
              <EyeSlash size={13} weight="fill" />
              Commenting anonymously
            </span>
            <button type="button" style={{ color: 'var(--ink-muted)', fontSize: 12 }} onClick={() => setCommentAnon(false)}>
              Turn off
            </button>
          </div>
        )}
        {commentMediaUrl && (
          <div style={{ position: 'relative', display: 'inline-flex', width: 'fit-content', marginBottom: 6 }}>
            <img src={commentMediaUrl} alt="" style={{ height: 54, borderRadius: 10, objectFit: 'cover' }} />
            <button
              type="button"
              onClick={() => setCommentMediaUrl(null)}
              style={{ position: 'absolute', top: 3, right: 3, width: 19, height: 19, borderRadius: '50%', background: 'rgba(0,0,0,0.76)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
              aria-label="Remove GIF"
            >
              <X size={11} weight="bold" />
            </button>
          </div>
        )}
        <div className="tt-comment-input-row">
          <button
            type="button"
            className="icon-btn"
            style={{
              width: 30,
              height: 30,
              borderRadius: '50%',
              background: commentAnon ? 'rgba(255, 90, 54, 0.16)' : 'var(--bg-card)',
              color: commentAnon ? 'var(--brand)' : 'var(--ink-secondary)',
              border: commentAnon ? '1px solid rgba(255, 90, 54, 0.45)' : 'none',
              flexShrink: 0,
            }}
            onClick={() => setCommentAnon((v) => !v)}
            aria-label="Toggle anonymous comment"
            title={commentAnon ? 'Anonymous ON' : 'Anonymous OFF'}
          >
            <EyeSlash size={16} weight={commentAnon ? 'fill' : 'regular'} />
          </button>
          <div className="tt-input-pill">
            <RichEmojiInput
              singleLine
              style={{ flex: 1, minWidth: 0, background: 'transparent', border: 'none', outline: 'none', fontSize: 14, color: 'var(--ink-primary)' }}
              placeholder={commentAnon ? 'Add anonymous comment...' : (replyTo ? `Reply to @${replyTo.user}...` : 'Add comment...')}
              value={commentDraft}
              onChange={(next) => setCommentDraft(next)}
              onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); submitCommentFor(targetReel); } }}
            />
            <button
              className="icon-btn"
              style={{ width: 28, height: 28, color: 'var(--ink-secondary)' }}
              onClick={() => setCommentDraft((d) => `${d}@`)}
              aria-label="Mention someone"
            >
              <At size={17} />
            </button>
            <button
              type="button"
              onClick={() => setCommentGifEmojiTab((v) => (v === 'gif' ? null : 'gif'))}
              aria-label="Send GIF"
              style={{ color: commentGifEmojiTab === 'gif' ? 'var(--brand)' : 'var(--ink-secondary)', display: 'inline-flex', alignItems: 'center', fontSize: 9.5, fontWeight: 800, padding: '2px 4px', borderRadius: 4, border: '1px solid currentColor', lineHeight: 1 }}
            >
              GIF
            </button>
            <button
              type="button"
              className="icon-btn"
              style={{ width: 26, height: 26, color: commentGifEmojiTab === 'custom' || commentGifEmojiTab === 'emoji' ? 'var(--brand)' : 'var(--ink-secondary)' }}
              onClick={() => setCommentGifEmojiTab((v) => (v === 'custom' ? null : 'custom'))}
              aria-label="Custom emojis"
            >
              <Smiley size={16} weight={commentGifEmojiTab === 'custom' || commentGifEmojiTab === 'emoji' ? 'fill' : 'regular'} />
            </button>
            <button
              className="tt-send-circle"
              disabled={!commentDraft.trim() && !commentMediaUrl}
              onClick={() => submitCommentFor(targetReel)}
              aria-label="Send comment"
            >
              <ArrowUp size={16} weight="bold" />
            </button>
          </div>
        </div>
        {(() => {
          const scq = activeEmojiShortcodeQuery(commentDraft);
          return scq ? (
            <EmojiShortcodeSuggestions
              query={scq}
              onSelect={(em) => setCommentDraft((d) => insertEmojiToken(d, em))}
            />
          ) : null;
        })()}
        {commentGifEmojiTab && (
          <GifAndEmojiPicker
            initialTab={commentGifEmojiTab}
            allowGif={true}
            onSelectGif={(gif) => {
              setCommentMediaUrl(gif.url);
              setCommentGifEmojiTab(null);
            }}
            onSelectEmoji={(emText) => {
              setCommentDraft((d) => d + emText);
              setCommentGifEmojiTab(null);
            }}
            onClose={() => setCommentGifEmojiTab(null)}
          />
        )}
      </div>
    </>
  );

  return (
    <div className="reels-desktop-stage">
    <div className="reels-root">
      <div className="reels-top-pill">
        <button className={`reels-pill-tab ${feedTab === 'following' ? 'active' : ''}`} onClick={() => setFeedTab('following')}>
          Following
        </button>
        <button className={`reels-pill-tab ${feedTab === 'for-you' ? 'active' : ''}`} onClick={() => setFeedTab('for-you')}>
          For You
        </button>
        <button className={`reels-pill-tab ${feedTab === 'live' ? 'active' : ''}`} onClick={() => setFeedTab('live')}>
          Live
        </button>
      </div>

      <div
        ref={scrollerRef}
        className="reels-scroller"
        onScroll={(e) => {
          const el = e.currentTarget;
          if (!el.clientHeight || visible.length === 0) return;
          const idx = Math.max(0, Math.min(visible.length - 1, Math.round(el.scrollTop / el.clientHeight)));
          const cur = visible[idx];
          if (cur && cur.id !== focusedReelId) {
            setFocusedReelId(cur.id);
          }
        }}
      >
        {visible.length === 0 ? (
          <div style={{ height: '100%', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 8, padding: '0 32px', textAlign: 'center', color: 'rgba(255,255,255,0.68)' }}>
            <Play size={34} weight="fill" color="#FF4F04" />
            <strong style={{ fontSize: 17, color: '#FFFFFF' }}>No reels yet</strong>
            <span style={{ fontSize: 13.5 }}>Share the first short clip to light up this feed.</span>
          </div>
        ) : (() => {
          const activeIdx = Math.max(0, visible.findIndex((r) => r.id === focusedReelId));
          return visible.map((reel, idx) => {
          const mountVideo = Math.abs(idx - activeIdx) <= 1;
          const paused = pausedIds.includes(reel.id);
          const totalPk = (reel.pkHostScore ?? 0) + (reel.pkOpponent?.score ?? 0);
          const hostPct = totalPk ? Math.round(((reel.pkHostScore ?? 0) / totalPk) * 100) : 50;
          const totalComments = (reel.commentCount ?? 0) || reel.comments.length;
          const isSelfReel = Boolean(currentUser.handle && reel.creator.handle.toLowerCase() === currentUser.handle.toLowerCase());
          const isOrgCreator = Boolean(reel.creator.subscriptionTier?.startsWith('org_'));
          const isGovCreator = Boolean(reel.creator.isGov || reel.creator.subscriptionTier === 'gov_school');
          const creatorShape = isOrgCreator ? 'square' : 'circle';

          return (
            <section key={reel.id} data-reel-id={reel.id} className="reel-slide" onClick={(e) => handleStageTap(reel, e)} style={{ background: '#000' }}>
              {reel.isLivePk && reel.pkOpponent ? (
                <div className="pk-split-grid">
                  {mountVideo && reel.videoUrl ? (
                    <video
                      ref={(el) => { videoRefs.current[reel.id] = el; }}
                      src={reel.videoUrl}
                      poster={reel.thumbnailUrl || reel.videoPosterUrl || undefined}
                      loop
                      muted={isMuted}
                      playsInline
                      preload="auto"
                      style={{ width: '100%', height: '100%', objectFit: 'contain', background: '#000' }}
                    />
                  ) : (reel.thumbnailUrl || reel.videoPosterUrl) ? (
                    <img src={reel.thumbnailUrl || reel.videoPosterUrl} alt="" style={{ width: '100%', height: '100%', objectFit: 'contain', background: '#000' }} />
                  ) : (
                    <div style={{ width: '100%', height: '100%', background: '#000' }} />
                  )}
                  {reel.pkOpponent.avatarUrl ? <img src={reel.pkOpponent.avatarUrl} alt={reel.pkOpponent.name} style={{ objectFit: 'contain', background: '#000' }} /> : <span>{reel.pkOpponent.name.slice(0, 2).toUpperCase()}</span>}
                </div>
              ) : mountVideo && reel.videoUrl ? (
                <video
                  ref={(el) => { videoRefs.current[reel.id] = el; }}
                  src={reel.videoUrl}
                  poster={reel.thumbnailUrl || reel.videoPosterUrl || undefined}
                  loop
                  muted={isMuted}
                  playsInline
                  preload={Math.abs(idx - activeIdx) <= 1 ? 'auto' : 'metadata'}
                  onTimeUpdate={(e) => {
                    const v = e.currentTarget;
                    if (!v || paused || idx !== activeIdx) return;
                    kruzFeedTelemetry.onReelProgress(
                      reel.id,
                      v.currentTime * 1000,
                      Number.isFinite(v.duration) && v.duration > 0 ? v.duration * 1000 : (reel.durationSec || 15) * 1000,
                    );
                  }}
                  style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', objectFit: 'contain', background: '#000' }}
                />
              ) : (reel.thumbnailUrl || reel.videoPosterUrl) ? (
                <img
                  src={reel.thumbnailUrl || reel.videoPosterUrl}
                  alt=""
                  loading="lazy"
                  decoding="async"
                  style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', objectFit: 'contain', background: '#000' }}
                />
              ) : (
                <div style={{ position: 'absolute', inset: 0, background: '#000' }} />
              )}

              {(isMuted || autoplayBlocked) && idx === activeIdx && reel.videoUrl && (
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    const nextMuted = !isMuted;
                    setIsMuted(nextMuted);
                    if (!nextMuted) setAutoplayBlocked(false);
                    const el = videoRefs.current[reel.id];
                    if (el) {
                      el.muted = nextMuted;
                      if (!paused) el.play().catch(() => {});
                    }
                  }}
                  aria-label={isMuted ? 'Unmute reel' : 'Mute reel'}
                  style={{
                    position: 'absolute',
                    top: 64,
                    right: 14,
                    zIndex: 14,
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: 6,
                    padding: '6px 11px',
                    borderRadius: 999,
                    border: '1px solid rgba(255,255,255,0.2)',
                    background: 'rgba(0,0,0,0.62)',
                    backdropFilter: 'blur(12px)',
                    color: '#FFFFFF',
                    fontSize: 12,
                    fontWeight: 700,
                  }}
                >
                  {isMuted ? <SpeakerSlash size={15} weight="bold" /> : <SpeakerHigh size={15} weight="bold" />}
                  {isMuted ? 'Tap for sound' : 'Sound on'}
                </button>
              )}

              <div className="reel-scrim-top" />
              <div className="reel-scrim-right" />
              <div className="reel-scrim-bottom" />

              {reel.isLivePk && reel.pkOpponent && (
                <div className="pk-score-bar-wrap" onClick={(e) => e.stopPropagation()}>
                  <div className="pk-score-bar">
                    <div className="pk-score-fill" style={{ width: `${hostPct}%` }} />
                    <div style={{ position: 'absolute', inset: 0, display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '0 10px', fontSize: 10.5, fontWeight: 700, color: '#FFFFFF' }}>
                      <span>{reel.creator.campus} · {(reel.pkHostScore ?? 0).toLocaleString()}</span>
                      <span>{reel.pkOpponent.score.toLocaleString()} · {reel.pkOpponent.campus}</span>
                    </div>
                  </div>
                </div>
              )}

              {paused && (
                <div style={{ position: 'absolute', top: '46%', left: '50%', transform: 'translate(-50%,-50%)', zIndex: 10, opacity: 0.9 }}>
                  <Play size={56} weight="fill" color="#FFFFFF" />
                </div>
              )}

              {heartBursts.filter((b) => b.reelId === reel.id).map((b) => (
                <div
                  key={b.id}
                  className="heart-burst"
                  style={{
                    left: b.x - 42,
                    top: b.y - 42,
                    transform: `rotate(${b.tilt}deg)`,
                    pointerEvents: 'none',
                  }}
                >
                  <Heart size={84} weight="fill" color="#FF5A36" />
                </div>
              ))}

              <div className="tk-rail" onClick={(e) => e.stopPropagation()} style={{ gap: 20 }}>
                <button
                  className="tk-avatar-wrap"
                  onClick={() => {
                    if (isSelfReel) return;
                    const willFollow = !reel.followingCreator;
                    onToggleFollow(reel.id);
                    if (willFollow) {
                      setFollowStage((prev) => ({ ...prev, [reel.id]: 'confirming' }));
                      window.setTimeout(() => {
                        setFollowStage((prev) => ({ ...prev, [reel.id]: 'gone' }));
                      }, 1100);
                    } else {
                      setFollowStage((prev) => ({ ...prev, [reel.id]: 'plus' }));
                    }
                  }}
                  aria-label={isSelfReel ? 'Your profile' : 'Follow creator'}
                >
                  <div style={{ border: '2px solid #FFFFFF', borderRadius: creatorShape === 'square' ? 12 : '50%' }}>
                    <Avatar
                      initials={reel.creator.initials}
                      color={reel.creator.accentColor}
                      src={reel.creator.avatarUrl || (isSelfReel ? currentUser.avatarUrl : undefined)}
                      shape={creatorShape}
                      size={44}
                    />
                  </div>
                  {!isSelfReel && (() => {
                    const st = followStage[reel.id] ?? (reel.followingCreator ? 'gone' : 'plus');
                    if (st === 'gone') return null;
                    return (
                      <span className={`tk-follow-plus ${st === 'confirming' ? 'confirming' : ''}`}>
                        {st === 'confirming' ? <Check size={11} weight="bold" /> : <Plus size={12} weight="bold" />}
                      </span>
                    );
                  })()}
                </button>

                <button className="tk-rail-btn" onClick={() => onToggleLike(reel.id)} aria-label="Like reel">
                  <Heart size={30} weight="fill" color={reel.liked ? '#FF5A36' : '#FFFFFF'} />
                  {fmt(reel.likes)}
                </button>

                <button className="tk-rail-btn" onClick={() => { setFocusedReelId(reel.id); if (!isDesktopReels) setCommentReelId(reel.id); }} aria-label="Comments">
                  <CommentFillGlyph size={28} color="#FFFFFF" />
                  {fmt(totalComments)}
                </button>

                <button className="tk-rail-btn" onClick={() => onToggleBookmark(reel.id)} aria-label="Bookmark reel">
                  <BookmarkSimple size={27} weight="fill" color={reel.bookmarked ? '#FF5A36' : '#FFFFFF'} />
                  {reel.bookmarked ? 'Saved' : 'Save'}
                </button>

                {onTipCreator && !isSelfReel && tipsEnabledByHandle[reel.creator.handle.replace(/^@+/, '').toLowerCase()] === true && (
                  <button
                    className="tk-rail-btn"
                    onClick={() => onTipCreator(reel)}
                    aria-label="Tip creator"
                  >
                    <Coins size={26} weight="fill" color="#FF5A36" />
                    Tip
                  </button>
                )}

                {onOpenPostMarket && (
                  <button
                    className="tk-rail-btn"
                    onClick={() => onOpenPostMarket(reel)}
                    aria-label="Open KZ post market"
                  >
                    <KzCoinMark size={26} />
                    KZ
                  </button>
                )}

                <button
                  type="button"
                  className="tk-rail-btn"
                  onClick={() => onToggleReelRepost?.(reel)}
                  aria-label={Object.prototype.hasOwnProperty.call(repostedReelNotes, reel.id) ? 'Remove repost' : 'Repost reel'}
                  style={{ color: Object.prototype.hasOwnProperty.call(repostedReelNotes, reel.id) ? '#F5B82E' : '#FFFFFF' }}
                >
                  <Repeat size={26} weight="bold" color={Object.prototype.hasOwnProperty.call(repostedReelNotes, reel.id) ? '#F5B82E' : '#FFFFFF'} />
                  {reel.reposts > 0 ? fmt(reel.reposts) : 'Repost'}
                </button>

                <button className="tk-rail-btn" onClick={() => onOpenShareSheet?.(reel)} aria-label="Share reel">
                  <ShareFatFillGlyph size={26} color="#FFFFFF" />
                  Share
                </button>
                {isSelfReel && onEditReel && isWithinEditWindow(reel.createdAt) && (
                  <button
                    type="button"
                    className="tk-rail-btn"
                    onClick={() => onEditReel(reel)}
                    aria-label="Edit reel"
                  >
                    <PencilSimple size={24} weight="fill" color="#FFFFFF" />
                    Edit
                  </button>
                )}
                {((reel.views ?? 0) > 0 || isSelfReel) && (
                  isSelfReel && onOpenPostAnalytics ? (
                    <button
                      type="button"
                      className="tk-rail-btn"
                      onClick={() => onOpenPostAnalytics(reel.id)}
                      aria-label={`View reel analytics (${reel.views ?? 0} views)`}
                    >
                      <ViewsGlyph size={20} color="#FFFFFF" />
                      {fmt(reel.views ?? 0)}
                    </button>
                  ) : (
                    <div className="tk-rail-btn" style={{ pointerEvents: 'none', opacity: 0.88 }} aria-label={`${reel.views} views`}>
                      <ViewsGlyph size={20} color="#FFFFFF" />
                      {fmt(reel.views ?? 0)}
                    </div>
                  )
                )}
                <button
                  type="button"
                  onClick={() => onToast(`Sound: ${reel.soundTitle}`)}
                  aria-label="Audio track"
                  style={{
                    width: 42,
                    height: 42,
                    borderRadius: '50%',
                    background: 'conic-gradient(#14151A, #2D2F38, #121318, #2A2C34, #14151A)',
                    border: '1px solid rgba(255,255,255,0.22)',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    padding: 0,
                    animation: 'kruzSpin 5.2s linear infinite',
                    animationPlayState: paused ? 'paused' : 'running',
                  }}
                >
                  <Avatar
                    initials={reel.creator.initials}
                    color={reel.creator.accentColor}
                    src={reel.creator.avatarUrl || (isSelfReel ? currentUser.avatarUrl : undefined)}
                    shape="circle"
                    size={24}
                  />
                </button>
              </div>

              <div className="reel-info">
                {Object.prototype.hasOwnProperty.call(repostedReelNotes, reel.id) ? (
                  <button
                    type="button"
                    onClick={(e) => { e.stopPropagation(); onOpenRepostNote?.(reel); }}
                    style={{
                      display: 'inline-flex',
                      alignItems: 'center',
                      gap: 7,
                      padding: '4px 10px 4px 4px',
                      marginBottom: 7,
                      borderRadius: 18,
                      background: 'rgba(18,18,22,0.84)',
                      border: repostedReelNotes[reel.id] ? '1px solid rgba(245,184,46,0.45)' : '1px solid rgba(255,255,255,0.2)',
                      fontSize: repostedReelNotes[reel.id] ? 12.5 : 11.5,
                      fontWeight: 600,
                      color: '#FFFFFF',
                      textAlign: 'left',
                      maxWidth: '100%',
                    }}
                  >
                    <span style={{ position: 'relative', display: 'inline-flex', flexShrink: 0 }}>
                      <Avatar initials={currentUser.initials} color={currentUser.accentColor} src={currentUser.avatarUrl} shape={currentUser.avatarShape} size={20} />
                      <span style={{ position: 'absolute', right: -1, bottom: -1, width: 10, height: 10, borderRadius: '50%', background: '#F5B82E', color: '#0C0C0E', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
                        <Repeat size={6.5} weight="bold" />
                      </span>
                    </span>
                    {repostedReelNotes[reel.id] ? (
                      <>
                        <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical' }}>{repostedReelNotes[reel.id]}</span>
                        <PencilSimpleLine size={11} color="rgba(245,184,46,0.9)" style={{ flexShrink: 0 }} />
                      </>
                    ) : (
                      <>
                        <span>You reposted</span>
                        <span style={{ opacity: 0.55 }}>·</span>
                        <span style={{ color: '#F5B82E', fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 3 }}>
                          Add a thought <PencilSimpleLine size={11} />
                        </span>
                      </>
                    )}
                  </button>
                ) : reel.friendRepost ? (
                  <button
                    type="button"
                    onClick={(e) => { e.stopPropagation(); onToast(`${reel.friendRepost?.author} reposted this reel`); }}
                    style={{
                      display: 'inline-flex',
                      alignItems: 'center',
                      gap: 7,
                      padding: '4px 10px 4px 4px',
                      marginBottom: 7,
                      borderRadius: 18,
                      background: 'rgba(18,18,22,0.84)',
                      border: '1px solid rgba(255,255,255,0.18)',
                      fontSize: reel.friendRepost.note ? 12.5 : 11.5,
                      fontWeight: 600,
                      color: '#FFFFFF',
                      textAlign: 'left',
                      maxWidth: '100%',
                    }}
                  >
                    <span style={{ position: 'relative', display: 'inline-flex', flexShrink: 0 }}>
                      <Avatar initials={reel.friendRepost.initials} color={reel.friendRepost.color} src={reel.friendRepost.avatarUrl} shape={reel.friendRepost.avatarShape} size={20} />
                      <span style={{ position: 'absolute', right: -1, bottom: -1, width: 10, height: 10, borderRadius: '50%', background: '#F5B82E', color: '#0C0C0E', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
                        <Repeat size={6.5} weight="bold" />
                      </span>
                    </span>
                    <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical' }}>
                      {reel.friendRepost.note || `${reel.friendRepost.author} reposted`}
                    </span>
                  </button>
                ) : null}
                <div style={{ display: 'flex', alignItems: 'center', gap: 5, marginBottom: 4, flexWrap: 'wrap' }}>
                  <span style={{ fontSize: 15, fontWeight: 700 }}>{reel.creator.name || `@${reel.creator.handle}`}</span>
                  {reel.creator.name && <span style={{ fontSize: 12.5, color: 'rgba(255,255,255,0.72)' }}>@{reel.creator.handle}</span>}
                  {(reel.creator.verified || isOrgCreator || isGovCreator) && (
                    <VerifiedSeal size={13.5} variant={isOrgCreator ? 'org' : isGovCreator ? 'gov' : 'premium'} />
                  )}
                  {reel.creator.affiliatedOrg && reel.creator.affiliatedOrg.toLowerCase() !== 'null' && (
                    <AffiliateBadge orgName={reel.creator.affiliatedOrg} avatarUrl={reel.creator.affiliatedOrgAvatarUrl} size={14} />
                  )}
                  <span style={{ fontSize: 11, fontWeight: 700, padding: '2px 8px', borderRadius: 99, background: 'rgba(12,12,14,0.62)', color: '#FFFFFF' }}>
                    {reel.creator.campus}
                  </span>
                  {(reel.editedAt || (reel.editCount ?? 0) > 0) && (
                    <button
                      type="button"
                      onClick={(e) => { e.stopPropagation(); onOpenEditHistory?.(reel); }}
                      style={{ fontSize: 11, fontWeight: 700, color: 'rgba(255,255,255,0.78)', textDecoration: 'underline', textDecorationStyle: 'dotted', background: 'none', border: 'none', padding: 0, cursor: 'pointer' }}
                    >
                      Edited
                    </button>
                  )}
                </div>
                {reel.caption.trim().length > 0 && (
                  <p style={{ margin: '0 0 9px', fontSize: 13.5, lineHeight: 1.4 }} onClick={(e) => e.stopPropagation()}>
                    <RichText
                      text={reel.caption}
                      onMentionClick={(h) => (onOpenProfile ? onOpenProfile(h) : onToast(`@${h}`))}
                      onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast(`#${t}`))}
                      onCommunityClick={(s) => (onOpenCommunity ? onOpenCommunity(s) : onToast(s))}
                    />
                  </p>
                )}
                <div className="reel-sound-pill">
                  <MusicNotes size={13} weight="fill" />
                  <span>{reel.soundTitle}</span>
                </div>
              </div>

              <div className="reel-progress-track">
                <div className={`reel-progress-fill ${paused ? 'paused' : ''}`} />
              </div>
            </section>
          );
        });
        })()}
      </div>

      {/* Authentic TikTok Draggable Comment Bottom Sheet (mobile/tablet < 1024px) */}
      {!isDesktopReels && activeReel && (
        <div
          className="sheet-backdrop"
          style={{ ...commentSheet.backdropStyle, zIndex: 120 }}
          onClick={() => { setCommentReelId(null); setReplyTo(null); setRepostCommentTarget(null); }}
        >
          <div
            className="tt-comment-sheet"
            style={{ ...commentSheet.panelStyle, display: 'flex', flexDirection: 'column', overflow: 'hidden' }}
            onClick={(e) => e.stopPropagation()}
          >
            <div {...commentSheet.handleProps} style={{ flexShrink: 0 }}>
              <div className="sheet-handle" />
              <div className="tt-comment-header">
                <span className="tt-comment-title">
                  {(activeReel.commentCount ?? activeReel.comments.length).toLocaleString()} comments
                </span>
                <button
                  className="icon-btn tt-comment-close"
                  style={{ width: 32, height: 32 }}
                  onClick={() => { setCommentReelId(null); setReplyTo(null); setRepostCommentTarget(null); }}
                  aria-label="Close comments"
                >
                  <X size={18} weight="bold" />
                </button>
              </div>
            </div>
            {renderCommentItemsAndComposer(activeReel)}
          </div>
        </div>
      )}

      {activeReel && repostCommentTarget && (
        <div
          className="sheet-backdrop"
          style={{ zIndex: 130 }}
          onClick={() => setRepostCommentTarget(null)}
        >
          <div
            className="sheet-panel"
            style={{ paddingBottom: 'calc(18px + var(--safe-bottom))' }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="sheet-handle" />
            <div style={{ padding: '10px 8px 0', display: 'flex', flexDirection: 'column' }}>
              <button
                type="button"
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  gap: 14,
                  padding: '14px 16px',
                  fontSize: 15.5,
                  fontWeight: 600,
                  color: repostCommentTarget.reposted ? 'var(--emerald)' : 'var(--ink-primary)',
                  textAlign: 'left',
                }}
                onClick={() => {
                  onToggleCommentRepost?.(activeReel.id, repostCommentTarget.id);
                  setRepostCommentTarget(null);
                }}
              >
                <Repeat size={21} weight={repostCommentTarget.reposted ? 'bold' : 'regular'} />
                <span>{repostCommentTarget.reposted ? 'Undo repost' : 'Repost'}</span>
              </button>
              {onQuoteComment && (
                <button
                  type="button"
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 14,
                    padding: '14px 16px',
                    fontSize: 15.5,
                    fontWeight: 600,
                    color: 'var(--ink-primary)',
                    textAlign: 'left',
                  }}
                  onClick={() => {
                    const target = repostCommentTarget;
                    setRepostCommentTarget(null);
                    setCommentReelId(null);
                    onQuoteComment(activeReel, target);
                  }}
                >
                  <PencilSimpleLine size={21} />
                  <span>Quote</span>
                </button>
              )}
            </div>
          </div>
        </div>
      )}

    </div>

    {isDesktopReels && desktopPanelReel && (
      <aside className="reels-desktop-comments-panel" aria-label="Reel details and comments">
        <div style={{ padding: '14px 16px', borderBottom: '1px solid var(--border-hairline)', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
            <Avatar
              initials={desktopPanelReel.creator.initials}
              color={desktopPanelReel.creator.accentColor}
              src={desktopPanelReel.creator.avatarUrl}
              shape={desktopPanelReel.creator.subscriptionTier?.startsWith('org_') ? 'square' : 'circle'}
              size={36}
            />
            <div style={{ minWidth: 0 }}>
              <div style={{ fontWeight: 700, fontSize: 14, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                {desktopPanelReel.creator.name || `@${desktopPanelReel.creator.handle}`}
              </div>
              <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
                @{desktopPanelReel.creator.handle} · {desktopPanelReel.creator.campus}
              </div>
            </div>
          </div>
          <span style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--ink-secondary)' }}>
            {(desktopPanelReel.commentCount ?? desktopPanelReel.comments.length).toLocaleString()} comments
          </span>
        </div>
        {desktopPanelReel.caption.trim().length > 0 && (
          <div style={{ padding: '10px 16px', fontSize: 13.5, lineHeight: 1.42, color: 'var(--ink-secondary)', borderBottom: '1px solid var(--border-hairline)' }}>
            <RichText
              text={desktopPanelReel.caption}
              onMentionClick={(h) => (onOpenProfile ? onOpenProfile(h) : onToast(`@${h}`))}
              onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast(`#${t}`))}
              onCommunityClick={(s) => (onOpenCommunity ? onOpenCommunity(s) : onToast(s))}
            />
          </div>
        )}
        {renderCommentItemsAndComposer(desktopPanelReel)}
      </aside>
    )}
    </div>
  );
}
