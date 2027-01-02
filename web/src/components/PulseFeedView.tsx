import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { isWithinEditWindow } from '../utils/editWindow';
import { useVirtualList } from '../hooks/useVirtualList';
import { applyAuthorDiversityFast, computeAffinityV16, rankForYouV16Batch } from '../engine/rustCore';
import {
  computeTopicAffinityInputs,
  inferPostTopics,
  kruzFeedTelemetry,
  parseRelativeAgeHours,
  type RankingSignals,
} from '../services/feedTelemetry';
import { fetchMyFollowingHandles, toggleFollow } from '../services/kruzApi';
import {
  ArrowLeft,
  ArrowUp,
  At,
  CalendarBlank,
  CaretDown,
  ChartBar,
  Check,
  CheckCircle,
  Export,
  EyeSlash,
  Flag,
  Globe,
  Image as ImageIcon,
  MapPin,
  NotePencil,
  PushPin,
  PencilSimpleLine,
  Repeat,
  Smiley,
  SpeakerSimpleHigh,
  User,
  X,
} from '@phosphor-icons/react';
import type { AudioSpace, PostMarketAsset, PostMediaItem, PostReply, PulsePost, StoryGroup, UserProfile } from '../types';
import { Avatar } from './Avatar';
import { KruzMoreMenu } from './KruzMoreMenu';
import { MediaGrid } from './MediaGrid';
import { LinkPreviewCard } from './LinkPreviewCard';
import { extractFirstUrl, fetchLinkPreviewClient, shouldAutoFetchPreview, stripPreviewUrlFromText, type LinkPreviewData } from '../utils/linkPreview';
import { EmbeddedQuoteCard, PulsePostCard, RepostedCommentCard } from './PulsePostCard';
import { PulsePostSkeleton } from './KruzSkeleton';
import { activeMentionQuery, insertMentionHandle, MentionSuggestions, RichText } from './RichText';
import { RichEmojiInput } from './RichEmojiInput';
import { EmojiShortcodeSuggestions, GifAndEmojiPicker } from './GifAndEmojiPicker';
import { activeEmojiShortcodeQuery, insertEmojiToken, trackEmojiUsageInText } from '../services/customEmojiStore';
import { StoriesRail } from './StoriesRail';
import { VerifiedAccountSheet } from './VerifiedAccountSheet';
import {
  AffiliateBadge,
  BookmarkGlyph,
  HeartGlyph,
  KzCoinMark,
  ReplyGlyph,
  RepostGlyph,
  ShareUpGlyph,
  VerifiedSeal,
  ViewsGlyph,
} from './Icons';
import { fmtCompactCount } from '../utils/formatCount';
import { EmbeddedSpaceCard } from './CreateSpaceModal';

interface PulseFeedViewProps {
  posts: PulsePost[];
  marketAssets?: PostMarketAsset[];
  isLoading?: boolean;
  hasMore?: boolean;
  loadingMore?: boolean;
  onLoadMore?: () => void;
  draftsCount?: number;
  scheduledCount?: number;
  onOpenDraftsManager?: () => void;
  onOpenFullComposerWithOptions?: (opts: { text?: string; openSchedule?: boolean; openPoll?: boolean; location?: string }) => void;
  spaces: AudioSpace[];
  stories?: StoryGroup[];
  selfStory?: StoryGroup | null;
  campus: string;
  currentUser: UserProfile;
  openPostId: string | null;
  initialFocusedReplyId?: string | null;
  focusCommentNonce?: number;
  expandSpacesNonce?: number;
  repostedComments?: import('../types').RepostedCommentItem[];
  rankingSignals?: RankingSignals;
  rankingEpoch?: number;
  onOpenRepostedComment?: (item: import('../types').RepostedCommentItem) => void;
  onOpenPost: (postId: string | null) => void;
  onOpenQuotedPost?: (quoted: NonNullable<PulsePost['quotedPost']>) => void;
  onOpenStory?: (idx: number) => void;
  onOpenStoryComposer?: () => void;
  onJoinSpace: (space: AudioSpace) => void;
  onOpenCreateSpace?: () => void;
  onStartScheduledSpace?: (space: AudioSpace) => void;
  onToggleSpaceReminder?: (space: AudioSpace) => void;
  onPlaySpaceReplay?: (space: AudioSpace) => void;
  currentUserId?: string | null;
  activeSpaceId?: string | null;
  onOpenProfile: (user: UserProfile) => void;
  onToggleLike: (postId: string) => void;
  onToggleRepost: (postId: string) => void;
  onToggleBookmark: (postId: string) => void;
  onToggleReplyLike: (postId: string, replyId: string) => void;
  onToggleReplyRepost: (postId: string, replyId: string) => void;
  onToggleReplyBookmark: (postId: string, replyId: string) => void;
  onQuoteReply?: (post: PulsePost, reply: PostReply) => void;
  onShareReply?: (post: PulsePost, reply: PostReply) => void;
  onVotePoll: (postId: string, optionId: string) => void;
  onAddReply: (postId: string, body: string, parentReplyId?: string, imageUrl?: string, linkPreview?: LinkPreviewData | null, anonymousMask?: boolean) => void;
  onDeleteReply?: (postId: string, replyId: string, body: string) => void;
  onAppendToThread?: (rootPostId: string, lastPostId: string, nextPosition: number, body: string) => void;
  onOpenPostMarket?: (post: PulsePost) => void;
  onOpenPostAnalytics?: (postId: string) => void;
  onOpenRepostMenu?: (post: PulsePost) => void;
  onOpenShareSheet?: (post: PulsePost) => void;
  onQuotePost?: (post: PulsePost) => void;
  onDeletePost?: (postId: string) => void;
  onEditPost?: (post: PulsePost) => void;
  onEditReply?: (postId: string, reply: PostReply) => void;
  onOpenEditHistory?: (kind: 'post' | 'comment', id: string, title?: string) => void;
  onQuickCreatePost?: (body: string) => void;
  onOpenFullComposer?: () => void;
  pinnedPostId?: string | null;
  onTogglePinPost?: (postId: string) => void;
  onOpenPremium?: () => void;
  onOpenMedia?: (
    items: import('../types').PostMediaItem[],
    initialIndex: number,
    meta?: Omit<import('./MediaLightbox').MediaLightboxPayload, 'items' | 'initialIndex'>,
  ) => void;
  onOpenUrl?: (url: string) => void;
  onToast: (msg: string) => void;
}

function fmt(n: number) {
  return fmtCompactCount(n);
}

function totalRepliesCount(replies: PostReply[]): number {
  return replies.reduce((acc, r) => acc + 1 + (r.replies ? totalRepliesCount(r.replies) : 0), 0);
}

function findReplyChain(replies: PostReply[], targetId: string): PostReply[] | null {
  for (const r of replies) {
    if (r.id === targetId) return [r];
    if (r.replies?.length) {
      const sub = findReplyChain(r.replies, targetId);
      if (sub) return [r, ...sub];
    }
  }
  return null;
}

type ReplySort = 'relevant' | 'recent' | 'likes';

export function PulseFeedView({
  posts,
  marketAssets = [],
  isLoading = false,
  hasMore = false,
  loadingMore = false,
  onLoadMore,
  draftsCount = 0,
  scheduledCount = 0,
  onOpenDraftsManager,
  onOpenFullComposerWithOptions,
  spaces,
  stories = [],
  selfStory = null,
  campus,
  currentUser,
  openPostId,
  initialFocusedReplyId = null,
  focusCommentNonce = 0,
  expandSpacesNonce = 0,
  repostedComments = [],
  rankingSignals,
  rankingEpoch = 0,
  onOpenRepostedComment,
  onOpenPost,
  onOpenQuotedPost,
  onOpenStory,
  onOpenStoryComposer,
  onJoinSpace,
  onOpenCreateSpace,
  onStartScheduledSpace,
  onToggleSpaceReminder,
  onPlaySpaceReplay,
  currentUserId,
  activeSpaceId,
  onOpenProfile,
  onToggleLike,
  onToggleRepost,
  onToggleBookmark,
  onToggleReplyLike,
  onToggleReplyRepost,
  onToggleReplyBookmark,
  onQuoteReply,
  onShareReply,
  onVotePoll,
  onAddReply,
  onDeleteReply,
  onAppendToThread,
  onOpenPostMarket,
  onOpenPostAnalytics,
  onOpenRepostMenu,
  onOpenShareSheet,
  onQuotePost,
  onDeletePost,
  onEditPost,
  onEditReply,
  onOpenEditHistory,
  pinnedPostId = null,
  onTogglePinPost,
  onOpenPremium,
  onOpenMedia,
  onOpenUrl,
  onToast,
  onQuickCreatePost,
  onOpenFullComposer,
}: PulseFeedViewProps) {
  const [subTab, setSubTab] = useState<'for-you' | 'campus' | 'following'>('for-you');
  const [showSpaces, setShowSpaces] = useState(false);
  const [quickDraft, setQuickDraft] = useState('');
  const [replyText, setReplyText] = useState('');
  const [replyImage, setReplyImage] = useState<string | null>(null);
  const [replyGifEmojiTab, setReplyGifEmojiTab] = useState<'gif' | 'custom' | 'emoji' | null>(null);
  const [replyAnon, setReplyAnon] = useState(false);
  const [replyLinkPreview, setReplyLinkPreview] = useState<LinkPreviewData | null>(null);
  const [replyFetchingPreview, setReplyFetchingPreview] = useState(false);
  const [replyDismissedUrls, setReplyDismissedUrls] = useState<Set<string>>(() => new Set());
  const [replyTarget, setReplyTarget] = useState<{ id: string; handle: string } | null>(null);
  useEffect(() => {
    const detected = extractFirstUrl(replyText);
    if (!detected || !shouldAutoFetchPreview(detected) || replyDismissedUrls.has(detected)) {
      if (!detected) setReplyLinkPreview(null);
      return;
    }
    if (replyLinkPreview?.url === detected) return;
    const ctrl = new AbortController();
    const timer = window.setTimeout(() => {
      setReplyFetchingPreview(true);
      void fetchLinkPreviewClient(detected, ctrl.signal)
        .then((res) => { if (res) setReplyLinkPreview(res); })
        .finally(() => setReplyFetchingPreview(false));
    }, 450);
    return () => {
      window.clearTimeout(timer);
      ctrl.abort();
    };
  }, [replyDismissedUrls, replyLinkPreview?.url, replyText]);
  const [focusedReplyId, setFocusedReplyId] = useState<string | null>(initialFocusedReplyId);
  const [expandedAncestorsForId, setExpandedAncestorsForId] = useState<string | null>(null);
  const [expandedReplyIds, setExpandedReplyIds] = useState<Record<string, boolean>>({});
  const [highlightedReplyId, setHighlightedReplyId] = useState<string | null>(null);
  const [replySort, setReplySort] = useState<ReplySort>('relevant');
  const [followingAuthor, setFollowingAuthor] = useState<Record<string, boolean>>({});
  const normHandle = (h: string) => h.trim().replace(/^@/, '').toLowerCase();

  useEffect(() => {
    let active = true;
    void fetchMyFollowingHandles().then((handles) => {
      if (!active || !handles.length) return;
      setFollowingAuthor((prev) => {
        const next = { ...prev };
        for (const h of handles) {
          const k = normHandle(h);
          if (k) next[k] = true;
        }
        return next;
      });
    });
    return () => {
      active = false;
    };
  }, []);

  const handleToggleFollowAuthor = (handle: string) => {
    const clean = handle.trim().replace(/^@/, '');
    const key = clean.toLowerCase();
    if (!key) return;
    const wasFollowed = Boolean(followingAuthor[key]);
    const nextFollowed = !wasFollowed;
    setFollowingAuthor((prev) => ({ ...prev, [key]: nextFollowed }));
    onToast(nextFollowed ? `Following @${clean}` : `Unfollowed @${clean}`);
    void toggleFollow(clean).then((res) => {
      if (!res) {
        setFollowingAuthor((prev) => ({ ...prev, [key]: wasFollowed }));
        onToast("Couldn't update follow right now");
        return;
      }
      setFollowingAuthor((prev) => ({ ...prev, [key]: res.following }));
    });
  };
  const [hiddenPostIds, setHiddenPostIds] = useState<string[]>([]);
  const [mutedHandles, setMutedHandles] = useState<string[]>([]);
  const [hiddenReplyIds, setHiddenReplyIds] = useState<string[]>([]);
  const [replyPermMap, setReplyPermMap] = useState<Record<string, string>>({});
  const [showVerifiedSheet, setShowVerifiedSheet] = useState(false);
  const [repostReplyTarget, setRepostReplyTarget] = useState<PostReply | null>(null);
  const [threadScrolled, setThreadScrolled] = useState(false);
  const [showAppendThread, setShowAppendThread] = useState(false);
  const [appendThreadDraft, setAppendThreadDraft] = useState('');

  const buildPostMenuItems = (post: PulsePost) => {
    const isSelf = normHandle(post.author.handle) === normHandle(currentUser.handle);
    if (isSelf) {
      const isPinned = pinnedPostId === post.id;
      const curPerm = replyPermMap[post.id] || 'Everyone';
      return [
        ...(onEditPost && isWithinEditWindow(post.createdAt)
          ? [
              {
                label: 'Edit post',
                icon: <PencilSimpleLine size={17} />,
                onClick: () => onEditPost(post),
              },
            ]
          : []),
        {
          label: isPinned ? 'Unpin from profile' : 'Pin to profile',
          icon: <PushPin size={17} weight={isPinned ? 'fill' : 'regular'} />,
          onClick: () => {
            onTogglePinPost?.(post.id);
            onToast(isPinned ? 'Unpinned from profile' : 'Pinned to profile');
          },
        },
        {
          label: `Change who can reply`,
          icon: <Globe size={17} />,
          onClick: () => {
            const next = curPerm === 'Everyone' ? 'Campus only' : curPerm === 'Campus only' ? 'Followers' : 'Everyone';
            setReplyPermMap((prev) => ({ ...prev, [post.id]: next }));
            onToast(`Who can reply: ${next}`);
          },
        },
        {
          label: 'Delete post',
          icon: <X size={17} weight="bold" />,
          destructive: true,
          onClick: () => {
            onDeletePost?.(post.id);
            if (openPostId === post.id) onOpenPost(null);
            onToast('Post deleted');
          },
        },
      ];
    }

    const isFollowed = Boolean(followingAuthor[normHandle(post.author.handle)]);
    return [
      {
        label: isFollowed ? `Unfollow @${post.author.handle}` : `Follow @${post.author.handle}`,
        icon: isFollowed ? <Check size={17} weight="bold" /> : <User size={17} />,
        onClick: () => handleToggleFollowAuthor(post.author.handle),
      },
      {
        label: 'Not interested',
        icon: <EyeSlash size={17} />,
        onClick: () => {
          kruzFeedTelemetry.onLearn(post.author.handle, inferPostTopics(post.topic, undefined, post.body), 400, true, false);
          setHiddenPostIds((prev) => [...prev, post.id]);
          if (openPostId === post.id) onOpenPost(null);
          onToast('Showing less like this');
        },
      },
      {
        label: `Mute @${post.author.handle}`,
        icon: <SpeakerSimpleHigh size={17} />,
        onClick: () => {
          setMutedHandles((prev) => (prev.includes(post.author.handle) ? prev : [...prev, post.author.handle]));
          if (openPostId === post.id) onOpenPost(null);
          onToast(`Muted @${post.author.handle}`);
        },
      },
      {
        label: 'Report post',
        icon: <Flag size={17} weight="fill" />,
        destructive: true,
        onClick: () => onToast('Report submitted'),
      },
    ];
  };

  const buildReplyMenuItems = (reply: PostReply, postId: string, parentReplyId?: string | null) => {
    const isSelf = Boolean(
      (currentUser.id && reply.authorId && reply.authorId === currentUser.id) ||
        (!reply.anonymousMask && currentUser.handle && normHandle(reply.author.handle) === normHandle(currentUser.handle)),
    );
    return [
      ...(isSelf && onEditReply && isWithinEditWindow(reply.createdAt)
        ? [
            {
              label: 'Edit reply',
              icon: <PencilSimpleLine size={17} />,
              onClick: () => onEditReply(postId, reply),
            },
          ]
        : []),
      ...(isSelf && onDeleteReply
        ? [
            {
              label: 'Delete reply',
              icon: <X size={17} weight="bold" />,
              destructive: true,
              onClick: () => {
                onDeleteReply(postId, reply.id, reply.body);
                if (focusedReplyId === reply.id) setFocusedReplyId(parentReplyId || null);
                if (replyTarget?.id === reply.id) setReplyTarget(null);
              },
            },
          ]
        : []),
      {
        label: 'Hide reply',
        icon: <EyeSlash size={17} />,
        onClick: () => {
          setHiddenReplyIds((prev) => [...prev, reply.id]);
          onToast('Reply hidden');
        },
      },
      ...(!isSelf
        ? [
            ...(!reply.anonymousMask
              ? [
                  {
                    label: `Mute @${reply.author.handle}`,
                    icon: <User size={17} />,
                    onClick: () => {
                      setMutedHandles((prev) => (prev.includes(reply.author.handle) ? prev : [...prev, reply.author.handle]));
                      onToast(`Muted @${reply.author.handle}`);
                    },
                  },
                ]
              : []),
            { label: 'Report reply', icon: <Flag size={17} weight="fill" />, destructive: true, onClick: () => onToast('Report submitted') },
          ]
        : []),
    ];
  };

  const renderQuotedCard = (qp: NonNullable<PulsePost['quotedPost']>, compactMedia = false) => (
    <EmbeddedQuoteCard
      quoted={qp}
      currentUserId={currentUserId}
      activeSpaceId={activeSpaceId}
      compactMedia={compactMedia}
      onJoinSpace={onJoinSpace}
      onStartScheduledSpace={onStartScheduledSpace}
      onToggleSpaceReminder={onToggleSpaceReminder}
      onOpenHost={onOpenProfile}
      onClick={() => {
        if (onOpenQuotedPost) {
          onOpenQuotedPost(qp);
        } else {
          const targetId = qp.parentPostId || qp.id;
          if (targetId) handleOpenPost(targetId);
        }
      }}
    />
  );

  useEffect(() => {
    if (expandSpacesNonce > 0) {
      setShowSpaces(true);
    }
  }, [expandSpacesNonce]);

  useEffect(() => {
    setFocusedReplyId(initialFocusedReplyId || null);
    setExpandedReplyIds({});
    setReplyTarget(null);
    setReplyImage(null);
    setThreadScrolled(false);
    if (openPostId && initialFocusedReplyId) {
      setHighlightedReplyId(initialFocusedReplyId);
      const t = window.setTimeout(() => setHighlightedReplyId((cur) => (cur === initialFocusedReplyId ? null : cur)), 2600);
      return () => window.clearTimeout(t);
    }
    setHighlightedReplyId(null);
    return undefined;
  }, [openPostId, initialFocusedReplyId, focusCommentNonce]);

  useEffect(() => {
    setExpandedReplyIds({});
  }, [focusedReplyId]);

  const postByIdRef = useRef<Map<string, PulsePost>>(new Map());
  useEffect(() => {
    const m = new Map<string, PulsePost>();
    for (const p of posts) m.set(p.id, p);
    postByIdRef.current = m;
  }, [posts]);

  const feedContainerRef = useRef<HTMLDivElement | null>(null);
  const savedDesktopScrollYRef = useRef<number>(0);
  const wasPostOpenRef = useRef<boolean>(false);
  const postIdsKey = useMemo(() => posts.map((p) => p.id).join(','), [posts]);
  const followingKey = useMemo(
    () => Object.keys(followingAuthor).filter((k) => followingAuthor[k]).sort().join(','),
    [followingAuthor],
  );
  const marketVolumeByPostId = useMemo(() => {
    const m = new Map<string, number>();
    for (const a of marketAssets) {
      const pid = a.id.startsWith('pm-') ? a.id.slice(3) : a.id;
      m.set(pid, a.volumeKz || 0);
    }
    return m;
  }, [marketAssets]);

  const handleOpenPost = (id: string | null) => {
    if (id && !openPostId && typeof window !== 'undefined' && window.innerWidth >= 768) {
      savedDesktopScrollYRef.current = window.scrollY || 0;
    }
    onOpenPost(id);
  };

  // Preserve window.scrollY on desktop when opening and closing a post detail view.
  useEffect(() => {
    if (typeof window === 'undefined' || window.innerWidth < 768) return;
    if (openPostId && !wasPostOpenRef.current) {
      if (savedDesktopScrollYRef.current === 0 && window.scrollY > 0) {
        savedDesktopScrollYRef.current = window.scrollY;
      }
      wasPostOpenRef.current = true;
      window.scrollTo({ top: 0, behavior: 'auto' });
    } else if (!openPostId && wasPostOpenRef.current) {
      wasPostOpenRef.current = false;
      const y = savedDesktopScrollYRef.current;
      savedDesktopScrollYRef.current = 0;
      window.scrollTo({ top: y, behavior: 'auto' });
      window.requestAnimationFrame(() => {
        window.requestAnimationFrame(() => {
          window.scrollTo({ top: y, behavior: 'auto' });
        });
      });
    }
  }, [openPostId]);

  // Keep card order stable while scrolling so optimistic view/like updates never reorder mid-read.
  const orderedIds = useMemo(() => {
    const base = posts.filter((p) => {
      if (p.author.accountStatus === 'suspended' || p.author.isBanned) return false;
      if (hiddenPostIds.includes(p.id) || mutedHandles.includes(p.author.handle)) return false;
      if (rankingSignals?.hiddenPostIds?.has(p.id)) return false;
      if (p.author.id && rankingSignals?.blockedUserIds?.has(p.author.id)) return false;
      if (subTab === 'for-you') return true;
      if (subTab === 'campus') return p.category === 'campus' || p.author.campus === campus;
      const authorKey = p.author.handle.replace(/^@/, '').toLowerCase();
      return p.category === 'following' || Boolean(followingAuthor[authorKey]) || Boolean(rankingSignals?.followingHandles.has(authorKey));
    });
    if (subTab !== 'for-you') return base.map((p) => p.id);

    const fresh = base.filter((p) => p.timeAgo === 'now');
    const rest = base.filter((p) => p.timeAgo !== 'now');
    const scores = rankForYouV16Batch(
      rest.map((post) => {
        const ageHours = parseRelativeAgeHours(post.timeAgo);
        const authorKey = post.author.handle.replace(/^@/, '').toLowerCase();
        const topics = inferPostTopics(post.topic, undefined, post.body);
        const { interestOverlap, topicWeight } = rankingSignals
          ? computeTopicAffinityInputs(rankingSignals, topics)
          : { interestOverlap: 0, topicWeight: 0 };
        const aSig = rankingSignals?.authorSignals[authorKey];
        const isFollowing = Boolean(followingAuthor[authorKey] || rankingSignals?.followingHandles.has(authorKey));
        const campusMatch = post.author.campus === campus;
        const affinity = computeAffinityV16(
          isFollowing,
          campusMatch,
          interestOverlap,
          (aSig?.dwellMs ?? 0) / 1000,
          aSig?.skips ?? 0,
          aSig?.engagements ?? 0,
          topicWeight,
        );
        const dwellSecs = post.avgDwellMs && post.avgDwellMs > 0
          ? post.avgDwellMs / 1000
          : aSig && aSig.views > 0
            ? (aSig.dwellMs / aSig.views) / 1000
            : 3.0;
        const negSignals = (aSig?.skips ?? 0) * 0.2;
        const replyList = Array.isArray(post.replies) ? post.replies : [];
        return {
          likes: post.likes,
          replies: replyList.length,
          authorReplies: replyList.filter((r) => r?.author?.handle === post.author.handle).length,
          reposts: post.reposts,
          quotes: post.quotes ?? 0,
          bookmarks: post.bookmarks ?? 0,
          views: post.views,
          dwellSecs,
          kzVolume: marketVolumeByPostId.get(post.id) ?? 0,
          ageHours,
          affinity,
          negSignals,
          skips: post.skips ?? 0,
          isFreshExplore: ageHours < 6 && post.views < 50,
        };
      }),
    );
    return [...fresh, ...applyAuthorDiversityFast(rest, scores, (p) => p.author.handle)].map((p) => p.id);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [postIdsKey, hiddenPostIds, mutedHandles, subTab, campus, rankingEpoch, followingKey, marketVolumeByPostId]);

  const filteredPosts = useMemo(() => {
    const byId = new Map(posts.map((p) => [p.id, p]));
    const out: PulsePost[] = [];
    for (const id of orderedIds) {
      const p = byId.get(id);
      if (p) out.push(p);
    }
    return out;
  }, [orderedIds, posts]);

  const pulseVirtual = useVirtualList({
    count: filteredPosts.length,
    estimateSize: 250,
    overscan: 6,
    enabled: !openPostId,
  });

  // Track thread detail open/close dwell for qualified views & positive affinity.
  useEffect(() => {
    if (!openPostId) return undefined;
    const p = postByIdRef.current.get(openPostId);
    kruzFeedTelemetry.onDetailOpen(openPostId, p?.author.handle, p ? inferPostTopics(p.topic, undefined, p.body) : []);
    return () => {
      kruzFeedTelemetry.onDetailClose(openPostId);
    };
  }, [openPostId]);

  // Single shared IntersectionObserver for all Pulse cards (zero per-card observer cost).
  useEffect(() => {
    if (openPostId || typeof IntersectionObserver === 'undefined') return undefined;
    const root = feedContainerRef.current;
    if (!root) return undefined;
    const obs = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          const postId = (entry.target as HTMLElement).dataset.postId;
          if (!postId) continue;
          if (entry.isIntersecting && entry.intersectionRatio >= 0.5) {
            const p = postByIdRef.current.get(postId);
            kruzFeedTelemetry.onCardEnter(postId, p?.author.handle, p ? inferPostTopics(p.topic, undefined, p.body) : []);
          } else {
            kruzFeedTelemetry.onCardExit(postId);
          }
        }
      },
      { threshold: [0.5] },
    );
    const nodes = root.querySelectorAll('[data-post-id]');
    nodes.forEach((n) => obs.observe(n));
    return () => {
      nodes.forEach((n) => {
        const id = (n as HTMLElement).dataset.postId;
        if (id) kruzFeedTelemetry.onCardExit(id);
      });
      obs.disconnect();
    };
  }, [orderedIds, openPostId, pulseVirtual.startIndex, pulseVirtual.endIndex]);

  const activePost = openPostId
    ? posts.find((p) => p.id === openPostId || p.threadChildren?.some((c) => c.id === openPostId)) || null
    : null;

  // Full Working X-Style Thread Expansion Page (drill-in ancestor chains, continuous rails, sort, inline photo reply)
  if (activePost) {
    const chain = focusedReplyId ? findReplyChain(activePost.replies, focusedReplyId) || [] : [];
    const focalReply = chain.length > 0 ? chain[chain.length - 1] : null;
    const ancestorReplies = chain.length > 1 ? chain.slice(0, -1) : [];

    const focalAuthor = focalReply ? focalReply.author : activePost.author;
    const focalBody = focalReply ? focalReply.body : activePost.body;
    const focalImage = focalReply ? focalReply.imageUrl : activePost.imageUrl;
    const focalTime = focalReply ? focalReply.timeAgo : (activePost.timestampFull || activePost.timeAgo);
    const focalLikes = focalReply ? focalReply.likes : activePost.likes;
    const focalLiked = focalReply ? Boolean(focalReply.liked) : Boolean(activePost.liked);
    const focalReposts = focalReply ? (focalReply.reposts ?? 0) : activePost.reposts;
    const focalReposted = focalReply ? Boolean(focalReply.reposted) : Boolean(activePost.reposted);
    const focalBookmarked = focalReply ? Boolean(focalReply.bookmarked) : Boolean(activePost.bookmarked);
    const focalViews = focalReply ? (focalReply.views ?? 0) : activePost.views;
    const focalRepliesRaw = focalReply ? (focalReply.replies ?? []) : activePost.replies;

    const sortedReplies = focalRepliesRaw.slice().sort((a, b) => {
      if (replySort === 'recent') return a.id < b.id ? 1 : -1;
      if (replySort === 'likes') return b.likes - a.likes;
      return (b.likes + (b.replies?.length ?? 0) * 12) - (a.likes + (a.replies?.length ?? 0) * 12);
    });

    const isSelf = normHandle(focalAuthor.handle) === normHandle(currentUser.handle);
    const isFollowing = Boolean(followingAuthor[normHandle(focalAuthor.handle)]);
    const maxVotes = activePost.poll ? Math.max(...activePost.poll.options.map((o) => o.votes), 0) : 0;

    const handleBack = () => {
      if (focusedReplyId) {
        if (chain.length > 1) {
          setFocusedReplyId(chain[chain.length - 2].id);
        } else {
          setFocusedReplyId(null);
        }
        setReplyTarget(null);
      } else {
        onOpenPost(null);
        setReplyTarget(null);
      }
    };

    const submitReply = () => {
      if (!replyText.trim() && !replyImage) return;
      const parentId = replyTarget?.id || focalReply?.id;
      if (replyTarget?.id) {
        const chainIds = (findReplyChain(activePost.replies, replyTarget.id) || []).map((r) => r.id);
        setExpandedReplyIds((prev) => {
          const next = { ...prev, [replyTarget.id]: true };
          for (const id of chainIds) next[id] = true;
          return next;
        });
      }
      onAddReply(activePost.id, replyText.trim(), parentId, replyImage || undefined, replyLinkPreview, replyAnon);
      setReplyText('');
      setReplyImage(null);
      setReplyLinkPreview(null);
      setReplyDismissedUrls(new Set());
      setReplyTarget(null);
    };

    const renderAncestor = (
      key: string,
      author: { name: string; handle: string; initials: string; accentColor: string; avatarUrl?: string; avatarShape: 'circle' | 'square'; verified: boolean },
      timeAgo: string,
      body: string,
      imageUrl: string | undefined,
      likes: number,
      liked: boolean,
      reposts: number,
      reposted: boolean,
      replyCount: number,
      onClickPost: () => void,
      onLike: () => void,
      onRepost: () => void,
      onReplyClick: () => void,
      extras?: {
        mediaItems?: PostMediaItem[];
        linkPreview?: LinkPreviewData | null;
        poll?: PulsePost['poll'];
        space?: AudioSpace | null;
        quotedPost?: PulsePost['quotedPost'];
      },
    ) => {
      const displayBody = extras?.linkPreview && !extras?.quotedPost
        ? stripPreviewUrlFromText(body, extras.linkPreview)
        : body;
      const hasMedia = Boolean(extras?.mediaItems?.length || imageUrl);
      return (
      <div key={key} className="x-ancestor-row" onClick={onClickPost}>
        <div className="t-avatar-col" style={{ width: 40 }}>
          <Avatar initials={author.initials} color={author.accentColor} src={author.avatarUrl} shape={author.avatarShape} size={38} />
          <div className="t-connector" style={{ marginBottom: 4 }} />
        </div>
        <div style={{ minWidth: 0, paddingBottom: 14 }}>
          <div className="t-header">
            <span className="t-author-line">
              <span className="t-author" style={{ fontSize: 14.5 }}>{author.name}</span>
              {author.verified && <VerifiedSeal size={13} />}
              <span className="t-topic">@{author.handle}</span>
              <span className="t-time">· {timeAgo}</span>
            </span>
          </div>
          {displayBody ? (
            <p className="t-body" style={{ marginBottom: hasMedia || extras?.linkPreview || extras?.poll || extras?.space || extras?.quotedPost ? 8 : 6 }}>
              <RichText text={displayBody} onHashtagClick={(t) => onToast(`#${t}`)} onUrlClick={onOpenUrl} />
            </p>
          ) : null}
          {extras?.linkPreview && !extras?.quotedPost && (
            <div style={{ marginBottom: 8 }} onClick={(e) => e.stopPropagation()}>
              <LinkPreviewCard preview={extras.linkPreview} onOpen={onOpenUrl} compact />
            </div>
          )}
          {extras?.mediaItems?.length ? (
            <div style={{ marginTop: 6, marginBottom: 8, overflow: 'hidden', borderRadius: 14 }} onClick={(e) => e.stopPropagation()}>
              <MediaGrid
                media={extras.mediaItems}
                maxHeight={220}
                onOpenMedia={(items, idx) =>
                  onOpenMedia?.(items, idx, {
                    postId: key,
                    authorName: author.name,
                    authorHandle: author.handle,
                    authorAvatarUrl: author.avatarUrl,
                    authorAvatarShape: author.avatarShape,
                    authorVerified: author.verified,
                    caption: body,
                    likes,
                    reposts,
                    replies: replyCount,
                    liked,
                    reposted,
                    bookmarked: false,
                  })
                }
              />
            </div>
          ) : imageUrl ? (
            <div className="x-media-frame" style={{ marginTop: 6, marginBottom: 8, overflow: 'hidden' }}>
              <img src={imageUrl} alt="" style={{ display: 'block', width: '100%', maxHeight: 240, objectFit: 'cover' }} />
            </div>
          ) : null}
          {!hasMedia && extras?.poll && (
            <div className="x-poll" style={{ marginTop: 2, marginBottom: 8 }} onClick={(e) => e.stopPropagation()}>
              {extras.poll.options.map((opt) => {
                const voted = Boolean(extras.poll!.userVotedId);
                const isChoice = extras.poll!.userVotedId === opt.id;
                const pct = extras.poll!.totalVotes ? Math.round((opt.votes / extras.poll!.totalVotes) * 100) : 0;
                return (
                  <button
                    key={opt.id}
                    type="button"
                    className={`x-poll-opt ${voted ? 'voted' : ''} ${isChoice ? 'choice' : ''}`}
                    onClick={() => onVotePoll(key, opt.id)}
                  >
                    {voted && <span className="x-poll-fill" style={{ width: `${pct}%` }} />}
                    <span className="x-poll-label">{opt.label}</span>
                    {voted && <span className="x-poll-pct">{pct}%</span>}
                  </button>
                );
              })}
              <span className="x-poll-meta">{fmt(extras.poll.totalVotes)} votes</span>
            </div>
          )}
          {extras?.space && (
            <div style={{ marginTop: 2, marginBottom: 8 }} onClick={(e) => e.stopPropagation()}>
              <button
                type="button"
                className="k-space-embed"
                onClick={() => onJoinSpace?.(extras.space!)}
              >
                <SpeakerSimpleHigh size={15} weight="fill" color="var(--brand)" />
                <span style={{ fontWeight: 700, color: 'var(--ink-primary)', fontSize: 13.5 }}>{extras.space.title}</span>
              </button>
            </div>
          )}
          {extras?.quotedPost && (
            <div style={{ marginTop: 2, marginBottom: 8 }} onClick={(e) => e.stopPropagation()}>
              <div onClick={() => onOpenQuotedPost?.(extras.quotedPost!)} style={{ cursor: 'pointer' }}>
                <EmbeddedQuoteCard quoted={extras.quotedPost} compactMedia={Boolean(extras?.mediaItems?.length)} />
              </div>
            </div>
          )}
          <div className="k-footer-left" style={{ marginTop: 4 }} onClick={(e) => e.stopPropagation()}>
            <button className="x-action" onClick={onReplyClick} aria-label="Reply">
              <ReplyGlyph size={15.5} />
              {replyCount > 0 && <span>{replyCount}</span>}
            </button>
            <button className={`x-action ${liked ? 'liked' : ''}`} onClick={onLike} aria-label="Like">
              <HeartGlyph active={liked} size={15.5} color="var(--brand)" />
              {likes > 0 && <span>{fmt(likes)}</span>}
            </button>
            <button className={`x-action ${reposted ? 'reposted' : ''}`} onClick={onRepost} aria-label="Repost">
              <RepostGlyph active={reposted} size={15.5} />
              {reposts > 0 && <span>{fmt(reposts)}</span>}
            </button>
          </div>
        </div>
      </div>
      );
    };

    const toggleExpandReply = (id: string) => {
      setExpandedReplyIds((prev) => ({ ...prev, [id]: !prev[id] }));
    };

    const renderReplyBlock = (
      reply: PostReply,
      connectDown: boolean,
      isNestedChild = false,
      expandOpts?: { isExpanded: boolean; onToggleExpand: () => void },
    ) => {
      const childCount = totalRepliesCount(reply.replies ?? []);
      const isAnonReply = Boolean(reply.anonymousMask);
      const isRootAuthor = !isAnonReply && reply.author.handle === activePost.author.handle;
      return (
        <div
          key={reply.id}
          className="t-post-grid"
          style={{
            gridTemplateColumns: '38px 1fr',
            padding: isNestedChild ? '0 0 8px' : '14px 16px 6px',
            cursor: 'pointer',
          }}
          onClick={() => { setFocusedReplyId(reply.id); setReplyTarget(null); }}
        >
          <div className="t-avatar-col" style={{ width: 38 }}>
            {isAnonReply ? (
              <div style={{ width: 36, height: 36, borderRadius: '50%', background: '#2C2C32', display: 'flex', alignItems: 'center', justifyContent: 'center', color: '#A1A1AA', flexShrink: 0 }}>
                <EyeSlash size={17} weight="fill" />
              </div>
            ) : (
              <Avatar
                initials={reply.author.initials}
                color={reply.author.accentColor}
                src={reply.author.avatarUrl}
                shape={reply.author.avatarShape}
                size={36}
              />
            )}
            {connectDown && (
              expandOpts?.isExpanded ? (
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    expandOpts.onToggleExpand();
                  }}
                  title="Collapse replies"
                  aria-label="Collapse replies"
                  style={{
                    width: 24,
                    flex: 1,
                    minHeight: 16,
                    display: 'flex',
                    justifyContent: 'center',
                    alignItems: 'stretch',
                    background: 'transparent',
                    border: 'none',
                    padding: '4px 0',
                    cursor: 'pointer',
                  }}
                >
                  <span className="t-connector" style={{ margin: 0, height: '100%' }} />
                </button>
              ) : (
                <div className="t-connector" style={{ marginTop: 4, marginBottom: 4 }} />
              )
            )}
          </div>
          <div style={{ minWidth: 0, paddingBottom: connectDown ? 10 : 4 }}>
            <div className="t-header">
              <span className="t-author-line">
                <span className="t-author" style={{ fontSize: 14 }}>{isAnonReply ? 'Anonymous' : reply.author.name}</span>
                {!isAnonReply && reply.author.verified && (
                  <VerifiedSeal
                    size={13}
                    variant={reply.author.isGov ? 'gov' : reply.author.avatarShape === 'square' ? 'org' : 'premium'}
                  />
                )}
                {!isAnonReply && reply.author.affiliatedOrg && <AffiliateBadge orgName={reply.author.affiliatedOrg} avatarUrl={reply.author.affiliatedOrgAvatarUrl} size={13} />}
                {isRootAuthor && <span className="k-author-pill">Author</span>}
                {!isAnonReply && <span className="t-topic">@{reply.author.handle}</span>}
                <span className="t-time">· {reply.timeAgo}</span>
                {(reply.editedAt || (reply.editCount ?? 0) > 0) && (
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      onOpenEditHistory?.('comment', reply.id, 'Reply edit history');
                    }}
                    style={{ fontSize: 11.5, color: 'var(--ink-muted)', textDecoration: 'underline', textUnderlineOffset: 2, padding: 0, background: 'transparent', border: 'none', cursor: 'pointer' }}
                  >
                    Edited
                  </button>
                )}
              </span>
              <KruzMoreMenu
                items={buildReplyMenuItems(reply, activePost.id, focalReply?.id ?? null)}
                iconSize={18}
                ariaLabel="Reply options"
              />
            </div>
            {(() => {
              const rBody = reply.linkPreview ? stripPreviewUrlFromText(reply.body, reply.linkPreview) : reply.body;
              return rBody ? (
                <p className="t-body" style={{ fontSize: 14.5, lineHeight: 1.44, marginBottom: reply.imageUrl || reply.linkPreview ? 6 : 6 }}>
                  <RichText text={rBody} onHashtagClick={(t) => onToast(`#${t}`)} onUrlClick={onOpenUrl} />
                </p>
              ) : null;
            })()}
            {reply.linkPreview && (
              <div style={{ marginBottom: 8 }} onClick={(e) => e.stopPropagation()}>
                <LinkPreviewCard preview={reply.linkPreview} onOpen={onOpenUrl} compact />
              </div>
            )}
            {reply.imageUrl && (
              <div className="x-media-frame" style={{ marginTop: 2, marginBottom: 8 }}>
                <img src={reply.imageUrl} alt="" />
              </div>
            )}
            {/* Kruz reply actions: Reply -> Like -> Repost -> Quote | Bookmark */}
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginTop: 4 }} onClick={(e) => e.stopPropagation()}>
              <div className="k-footer-left" style={{ gap: 18 }}>
                <button
                  className="x-action"
                  onClick={() => setReplyTarget({ id: reply.id, handle: reply.author.handle })}
                  aria-label="Reply to comment"
                >
                  <ReplyGlyph size={16} />
                  {childCount > 0 && <span>{childCount}</span>}
                </button>
                <button
                  className={`x-action ${reply.liked ? 'liked' : ''}`}
                  onClick={() => onToggleReplyLike(activePost.id, reply.id)}
                  aria-label="Like reply"
                >
                  <HeartGlyph active={Boolean(reply.liked)} size={16} color="var(--brand)" />
                  {reply.likes > 0 && <span>{fmt(reply.likes)}</span>}
                </button>
                <button
                  className={`x-action ${reply.reposted ? 'reposted' : ''}`}
                  onClick={() => (onQuoteReply ? setRepostReplyTarget(reply) : onToggleReplyRepost(activePost.id, reply.id))}
                  aria-label="Repost or quote"
                >
                  <RepostGlyph active={Boolean(reply.reposted)} size={16} />
                  {(reply.reposts ?? 0) + (reply.quotes ?? 0) > 0 && <span>{(reply.reposts ?? 0) + (reply.quotes ?? 0)}</span>}
                </button>
              </div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
                <button
                  className={`x-action ${reply.bookmarked ? 'bookmarked' : ''}`}
                  onClick={() => onToggleReplyBookmark(activePost.id, reply.id)}
                  aria-label="Bookmark reply"
                >
                  <BookmarkGlyph active={Boolean(reply.bookmarked)} size={15.5} />
                </button>
                {onShareReply && (
                  <button
                    className="x-action"
                    onClick={() => onShareReply(activePost, reply)}
                    aria-label="Share reply"
                  >
                    <Export size={15.5} />
                  </button>
                )}
              </div>
            </div>
            {childCount > 0 && expandOpts && (
              <button
                type="button"
                onClick={(e) => {
                  e.stopPropagation();
                  expandOpts.onToggleExpand();
                }}
                aria-expanded={expandOpts.isExpanded}
                style={{
                  marginTop: 6,
                  padding: '3px 2px',
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 7,
                  fontSize: 12.5,
                  fontWeight: 600,
                  color: expandOpts.isExpanded ? 'var(--ink-muted)' : 'var(--ink-secondary)',
                  background: 'transparent',
                  border: 'none',
                  cursor: 'pointer',
                }}
              >
                <span
                  style={{
                    width: 18,
                    height: 1.5,
                    borderRadius: 99,
                    background: 'var(--border-strong)',
                    display: 'inline-block',
                  }}
                />
                <span>
                  {expandOpts.isExpanded
                    ? 'Hide replies'
                    : childCount === 1
                      ? 'View 1 reply'
                      : `View ${childCount} replies`}
                </span>
                <CaretDown
                  size={11}
                  weight="bold"
                  style={{
                    transform: expandOpts.isExpanded ? 'rotate(180deg)' : 'none',
                    transition: 'transform 0.16s ease',
                  }}
                />
              </button>
            )}
          </div>
        </div>
      );
    };

    const renderReplyTree = (reply: PostReply, depth: number, connectDownToSibling: boolean): ReactNode => {
      const children = reply.replies ?? [];
      const hasChildren = children.length > 0;
      const canInlineExpand = hasChildren && depth < 4;
      const isExpanded = canInlineExpand && Boolean(expandedReplyIds[reply.id]);
      const drawConnectDown = isExpanded || connectDownToSibling;
      const totalNested = hasChildren ? totalRepliesCount(children) : 0;

      return (
        <div key={reply.id}>
          {renderReplyBlock(
            reply,
            drawConnectDown,
            true,
            canInlineExpand ? { isExpanded, onToggleExpand: () => toggleExpandReply(reply.id) } : undefined,
          )}
          {hasChildren && depth >= 4 && (
            <button
              type="button"
              onClick={() => {
                setFocusedReplyId(reply.id);
                setReplyTarget(null);
              }}
              style={{ marginLeft: 50, marginBottom: 6, fontSize: 12.5, fontWeight: 600, color: 'var(--brand)' }}
            >
              View {totalNested} more {totalNested === 1 ? 'reply' : 'replies'}
            </button>
          )}
          {isExpanded && (
            <div style={{ marginLeft: depth >= 1 ? 24 : 0 }}>
              {children.map((child, idx) => renderReplyTree(child, depth + 1, idx < children.length - 1))}
              {children.length >= 4 && (
                <button
                  type="button"
                  onClick={() => toggleExpandReply(reply.id)}
                  style={{
                    marginLeft: 50,
                    marginTop: 2,
                    marginBottom: 6,
                    padding: '3px 2px',
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: 7,
                    fontSize: 12.5,
                    fontWeight: 600,
                    color: 'var(--ink-muted)',
                    background: 'transparent',
                    border: 'none',
                    cursor: 'pointer',
                  }}
                >
                  <span style={{ width: 18, height: 1.5, borderRadius: 99, background: 'var(--border-strong)', display: 'inline-block' }} />
                  <span>Hide replies</span>
                  <CaretDown size={11} weight="bold" style={{ transform: 'rotate(180deg)' }} />
                </button>
              )}
            </div>
          )}
        </div>
      );
    };

    const visibleRootReplies = sortedReplies.filter((r) => !hiddenReplyIds.includes(r.id) && !mutedHandles.includes(r.author.handle));

    return (
      <div className="thread-page">
        <header
          className="thread-header"
          style={{
            height: 'calc(54px + var(--safe-top))',
            padding: 'var(--safe-top) 14px 0',
            borderBottom: threadScrolled ? '0.5px solid var(--border-hairline)' : 'none',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <button className="top-circle-btn" onClick={handleBack} aria-label="Back">
              <ArrowLeft size={18} weight="bold" />
            </button>
            <span style={{ fontSize: 17, fontWeight: 800, letterSpacing: '-0.025em' }}>
              {focalReply ? 'Reply' : (activePost.threadChildren?.length || activePost.replies.length) > 0 ? 'Thread' : 'Post'}
            </span>
            {!focalReply && (
              <span
                style={{
                  fontSize: 11.5,
                  fontWeight: 600,
                  color: 'var(--ink-muted)',
                  background: 'var(--bg-subtle)',
                  borderRadius: 999,
                  padding: '3px 9px',
                }}
              >
                {activePost.author.campus}
              </span>
            )}
          </div>
          <KruzMoreMenu
            items={focalReply ? buildReplyMenuItems(focalReply, activePost.id, ancestorReplies[ancestorReplies.length - 1]?.id ?? null) : buildPostMenuItems(activePost)}
            iconSize={21}
            ariaLabel="Thread options"
          />
        </header>

        <div
          className="thread-scroll"
          onScroll={(e) => setThreadScrolled((e.currentTarget.scrollTop || 0) > 6)}
          style={{ paddingBottom: 24 }}
        >
          {/* Ancestor chain with continuous rails + X-style collapsed gap when 2+ replies sit above */}
          {focalReply && (
            <>
              {renderAncestor(
                activePost.id,
                activePost.author,
                activePost.timeAgo,
                activePost.body,
                activePost.imageUrl,
                activePost.likes,
                Boolean(activePost.liked),
                activePost.reposts,
                Boolean(activePost.reposted),
                totalRepliesCount(activePost.replies),
                () => setFocusedReplyId(null),
                () => onToggleLike(activePost.id),
                () => onToggleRepost(activePost.id),
                () => setReplyTarget(null),
                {
                  mediaItems: activePost.mediaItems,
                  linkPreview: activePost.linkPreview,
                  poll: activePost.poll,
                  space: activePost.space,
                  quotedPost: activePost.quotedPost,
                },
              )}
              {(() => {
                const shouldCollapse = ancestorReplies.length >= 2 && expandedAncestorsForId !== focalReply.id;
                if (shouldCollapse) {
                  const hiddenAncestors = ancestorReplies.slice(0, -1);
                  const immediateParent = ancestorReplies[ancestorReplies.length - 1];
                  const uniqueAuthors = Array.from(new Map(hiddenAncestors.map((a) => [a.author.handle.toLowerCase(), a.author])).values()).slice(0, 3);
                  return (
                    <>
                      <button
                        type="button"
                        onClick={() => setExpandedAncestorsForId(focalReply.id)}
                        style={{
                          display: 'flex',
                          alignItems: 'center',
                          gap: 11,
                          padding: '4px 16px 10px',
                          width: '100%',
                          background: 'transparent',
                          border: 'none',
                          cursor: 'pointer',
                          textAlign: 'left',
                        }}
                      >
                        <div
                          style={{
                            width: 38,
                            flexShrink: 0,
                            display: 'flex',
                            flexDirection: 'column',
                            alignItems: 'center',
                            gap: 4,
                          }}
                          aria-hidden="true"
                        >
                          <span style={{ width: 3.5, height: 3.5, borderRadius: '50%', background: 'var(--border-strong)' }} />
                          <span style={{ width: 3.5, height: 3.5, borderRadius: '50%', background: 'var(--border-strong)' }} />
                          <span style={{ width: 3.5, height: 3.5, borderRadius: '50%', background: 'var(--border-strong)' }} />
                        </div>
                        <div style={{ display: 'inline-flex', alignItems: 'center', gap: 7 }}>
                          <div style={{ display: 'inline-flex', alignItems: 'center' }}>
                            {uniqueAuthors.map((u, ui) => (
                              <span
                                key={u.handle || ui}
                                style={{
                                  marginLeft: ui === 0 ? 0 : -6,
                                  borderRadius: u.avatarShape === 'square' ? 5 : '50%',
                                  border: '1.5px solid var(--bg-canvas)',
                                  display: 'inline-flex',
                                }}
                              >
                                <Avatar initials={u.initials} color={u.accentColor} src={u.avatarUrl} shape={u.avatarShape} size={18} />
                              </span>
                            ))}
                          </div>
                          <span style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--brand)' }}>
                            Show {hiddenAncestors.length} earlier {hiddenAncestors.length === 1 ? 'reply' : 'replies'}
                          </span>
                        </div>
                      </button>
                      {renderAncestor(
                        immediateParent.id,
                        immediateParent.author,
                        immediateParent.timeAgo,
                        immediateParent.body,
                        immediateParent.imageUrl,
                        immediateParent.likes,
                        Boolean(immediateParent.liked),
                        immediateParent.reposts ?? 0,
                        Boolean(immediateParent.reposted),
                        totalRepliesCount(immediateParent.replies ?? []),
                        () => setFocusedReplyId(immediateParent.id),
                        () => onToggleReplyLike(activePost.id, immediateParent.id),
                        () => onToggleReplyRepost(activePost.id, immediateParent.id),
                        () => setReplyTarget({ id: immediateParent.id, handle: immediateParent.author.handle }),
                        {
                          mediaItems: immediateParent.imageUrl ? [{ url: immediateParent.imageUrl, type: 'image' }] : undefined,
                          linkPreview: immediateParent.linkPreview,
                        },
                      )}
                    </>
                  );
                }
                return (
                  <>
                    {ancestorReplies.length >= 2 && (
                      <button
                        type="button"
                        onClick={() => setExpandedAncestorsForId(null)}
                        style={{
                          padding: '0 16px 6px 65px',
                          background: 'transparent',
                          border: 'none',
                          cursor: 'pointer',
                          fontSize: 12,
                          fontWeight: 600,
                          color: 'var(--ink-muted)',
                          textAlign: 'left',
                        }}
                      >
                        Hide earlier replies
                      </button>
                    )}
                    {ancestorReplies.map((anc) =>
                      renderAncestor(
                        anc.id,
                        anc.author,
                        anc.timeAgo,
                        anc.body,
                        anc.imageUrl,
                        anc.likes,
                        Boolean(anc.liked),
                        anc.reposts ?? 0,
                        Boolean(anc.reposted),
                        totalRepliesCount(anc.replies ?? []),
                        () => setFocusedReplyId(anc.id),
                        () => onToggleReplyLike(activePost.id, anc.id),
                        () => onToggleReplyRepost(activePost.id, anc.id),
                        () => setReplyTarget({ id: anc.id, handle: anc.author.handle }),
                        {
                          mediaItems: anc.imageUrl ? [{ url: anc.imageUrl, type: 'image' }] : undefined,
                          linkPreview: anc.linkPreview,
                        },
                      ),
                    )}
                  </>
                );
              })()}
            </>
          )}

          {/* Focus Post — Kruz Breathe 20px matte editorial card */}
          <article
            className="k-thread-focal-card"
            style={
              focalReply && highlightedReplyId === focalReply.id
                ? {
                    background: 'rgba(255,79,4,0.09)',
                    border: '1.5px solid rgba(255,79,4,0.65)',
                  }
                : undefined
            }
          >
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
              <button
                style={{ display: 'flex', alignItems: 'center', gap: 11, textAlign: 'left', minWidth: 0, flex: 1 }}
                onClick={() => {
                  if (!focalReply) {
                    onOpenPost(null);
                    onOpenProfile(activePost.author);
                  }
                }}
              >
                <Avatar
                  initials={focalAuthor.initials}
                  color={focalAuthor.accentColor}
                  src={focalAuthor.avatarUrl}
                  shape={focalAuthor.avatarShape}
                  size={44}
                />
                <div style={{ minWidth: 0 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                    <strong style={{ fontSize: 15.5, fontWeight: 700 }}>{focalAuthor.name}</strong>
                    {focalAuthor.verified && (
                      <span
                        role="button"
                        tabIndex={0}
                        className="verified-badge-btn"
                        onClick={(e) => {
                          e.stopPropagation();
                          setShowVerifiedSheet(true);
                        }}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter' || e.key === ' ') {
                            e.preventDefault();
                            e.stopPropagation();
                            setShowVerifiedSheet(true);
                          }
                        }}
                        aria-label="About this verified account"
                      >
                        <VerifiedSeal size={14.5} variant={focalAuthor.avatarShape === 'square' ? 'org' : 'premium'} />
                      </span>
                    )}
                    {focalAuthor.affiliatedOrg && (
                      <AffiliateBadge
                        orgName={focalAuthor.affiliatedOrg}
                        avatarUrl={focalAuthor.affiliatedOrgAvatarUrl}
                        size={15}
                        onClick={() => setShowVerifiedSheet(true)}
                      />
                    )}
                  </div>
                  <div style={{ fontSize: 13, color: 'var(--ink-muted)' }}>
                    @{focalAuthor.handle} · {activePost.author.campus}
                  </div>
                </div>
              </button>

              {!isSelf && (
                <button
                  className={isFollowing ? 'r-chip' : 'btn-primary'}
                  style={{ padding: '6px 15px', fontSize: 13 }}
                  onClick={() => handleToggleFollowAuthor(focalAuthor.handle)}
                >
                  {isFollowing ? 'Following' : 'Follow'}
                </button>
              )}
            </div>

            {focalReply && (
              <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>
                Replying to{' '}
                <strong style={{ color: 'var(--brand)', fontWeight: 600 }}>
                  @{ancestorReplies[ancestorReplies.length - 1]?.author.handle || activePost.author.handle}
                </strong>
              </div>
            )}

            {(() => {
              const showFocalPreview = !focalReply && Boolean(activePost.linkPreview) && !activePost.quotedPost;
              const activePreview = focalReply ? focalReply.linkPreview : (showFocalPreview ? activePost.linkPreview : null);
              const displayFocalBody = activePreview ? stripPreviewUrlFromText(focalBody, activePreview) : focalBody;
              return (
                <>
                  {displayFocalBody ? (
                    <p style={{ margin: 0, fontSize: 17, lineHeight: 1.48, color: 'var(--ink-primary)', wordBreak: 'break-word' }}>
                      <RichText text={displayFocalBody} onHashtagClick={(t) => onToast(`#${t}`)} onUrlClick={onOpenUrl} />
                    </p>
                  ) : null}
                  {activePreview && (
                    <LinkPreviewCard preview={activePreview} onOpen={onOpenUrl} />
                  )}
                </>
              );
            })()}

            {!focalReply && activePost.mediaItems?.length ? (
              <div style={{ margin: '2px 0', overflow: 'hidden', borderRadius: 14 }}>
                <MediaGrid
                  media={activePost.mediaItems}
                  maxHeight={260}
                  onOpenMedia={(items, idx) =>
                    onOpenMedia?.(items, idx, {
                      postId: activePost.id,
                      authorName: activePost.author.name,
                      authorHandle: activePost.author.handle,
                      authorAvatarUrl: activePost.author.avatarUrl,
                      authorAvatarShape: activePost.author.avatarShape,
                      authorVerified: activePost.author.verified,
                      authorIsOrg: Boolean(activePost.author.subscriptionTier?.startsWith('org_') || activePost.author.avatarShape === 'square'),
                      authorIsGov: activePost.author.isGov,
                      affiliatedOrg: activePost.author.affiliatedOrg,
                      affiliatedOrgAvatarUrl: activePost.author.affiliatedOrgAvatarUrl,
                      caption: activePost.body,
                      likes: activePost.likes,
                      reposts: activePost.reposts,
                      replies: totalRepliesCount(activePost.replies),
                      liked: Boolean(activePost.liked),
                      reposted: Boolean(activePost.reposted),
                      bookmarked: Boolean(activePost.bookmarked),
                    })
                  }
                />
              </div>
            ) : focalImage ? (
              <div className="x-media-frame" style={{ margin: '4px 0', overflow: 'hidden' }}>
                <img src={focalImage} alt="" style={{ display: 'block', width: '100%', maxHeight: 320, objectFit: 'cover' }} />
              </div>
            ) : null}

            {!focalReply && !activePost.imageUrl && !activePost.mediaItems?.length && activePost.poll && (
              <div className="x-poll" style={{ margin: '2px 0' }}>
                {activePost.poll.options.map((opt) => {
                  const voted = Boolean(activePost.poll!.userVotedId);
                  const isChoice = activePost.poll!.userVotedId === opt.id;
                  const pct = activePost.poll!.totalVotes ? Math.round((opt.votes / activePost.poll!.totalVotes) * 100) : 0;
                  const isWinner = voted && opt.votes === maxVotes;
                  return (
                    <button
                      key={opt.id}
                      className={`x-poll-row ${voted ? 'voted' : ''} ${isWinner ? 'winner' : ''}`}
                      onClick={() => onVotePoll(activePost.id, opt.id)}
                    >
                      {voted && <div className="x-poll-bar" style={{ width: `${pct}%` }} />}
                      <span>
                        {opt.label}
                        {isChoice && <CheckCircle size={15} weight="fill" color="var(--brand)" />}
                      </span>
                      {voted && <span style={{ fontWeight: 700 }}>{pct}%</span>}
                    </button>
                  );
                })}
                <span style={{ fontSize: 12.5, color: 'var(--ink-secondary)' }}>
                  {activePost.poll.totalVotes.toLocaleString()} votes · {activePost.poll.endsIn}
                </span>
              </div>
            )}

            {!focalReply && activePost.space && (
              <EmbeddedSpaceCard
                space={activePost.space}
                currentUserId={currentUserId}
                activeSpaceId={activeSpaceId}
                onJoin={onJoinSpace}
                onStartScheduled={onStartScheduledSpace}
                onToggleReminder={onToggleSpaceReminder}
                onPlayReplay={onPlaySpaceReplay}
                onOpenHost={(h) => onOpenProfile({
                  id: '',
                  name: activePost.space?.hostName || h,
                  handle: h,
                  campus: activePost.space?.campus || 'ALL',
                  department: '',
                  level: '',
                  initials: activePost.space?.hostInitials || h.slice(0, 2).toUpperCase(),
                  avatarUrl: activePost.space?.hostAvatarUrl,
                  accentColor: activePost.space?.hostColor || '#2E323B',
                  avatarShape: activePost.space?.hostIsSquare ? 'square' : 'circle',
                  verified: Boolean(activePost.space?.hostVerified),
                  isGov: activePost.space?.hostIsGov,
                  kycVerified: false,
                  bio: '',
                  followers: 0,
                  following: 0,
                })}
              />
            )}

            {!focalReply && activePost.quotedPost && renderQuotedCard(activePost.quotedPost, Boolean(activePost.mediaItems?.length || activePost.imageUrl))}

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12.5, color: 'var(--ink-muted)', paddingTop: 2 }}>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                <span>{focalTime}</span>
                {((focalReply ? (focalReply.editedAt || (focalReply.editCount ?? 0) > 0) : (activePost.editedAt || (activePost.editCount ?? 0) > 0))) && (
                  <button
                    type="button"
                    onClick={() =>
                      onOpenEditHistory?.(
                        focalReply ? 'comment' : 'post',
                        focalReply ? focalReply.id : activePost.id,
                        focalReply ? 'Reply edit history' : 'Post edit history',
                      )
                    }
                    style={{ fontSize: 12, color: 'var(--ink-muted)', textDecoration: 'underline', textUnderlineOffset: 2, padding: 0, background: 'transparent', border: 'none', cursor: 'pointer' }}
                  >
                    · Edited
                  </button>
                )}
              </span>
              {(!focalReply || focalViews > 0) && (() => {
                const isSelfFocal = !focalReply && Boolean(currentUser.handle) && activePost.author.handle.toLowerCase() === currentUser.handle.replace(/^@+/, '').toLowerCase();
                if (isSelfFocal && onOpenPostAnalytics) {
                  return (
                    <button
                      type="button"
                      onClick={() => onOpenPostAnalytics(activePost.id)}
                      style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 12.5, color: 'var(--ink-muted)', padding: '2px 6px', borderRadius: 8, fontVariantNumeric: 'tabular-nums' }}
                    >
                      <ViewsGlyph size={14} color="var(--ink-secondary)" />
                      <span><strong style={{ color: 'var(--ink-secondary)' }}>{fmt(focalViews)}</strong> {focalViews === 1 ? 'view' : 'views'}</span>
                    </button>
                  );
                }
                return (
                  <span style={{ fontVariantNumeric: 'tabular-nums' }}>
                    <strong style={{ color: 'var(--ink-secondary)' }}>{fmt(focalViews)}</strong> {focalViews === 1 ? 'view' : 'views'}
                  </span>
                );
              })()}
            </div>

            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 14, fontSize: 13, color: 'var(--ink-muted)' }}>
              <span><strong style={{ color: 'var(--ink-primary)' }}>{fmt(focalLikes)}</strong> Likes</span>
              <span><strong style={{ color: 'var(--ink-primary)' }}>{fmt(focalReposts)}</strong> Reposts</span>
              {!focalReply && <span><strong style={{ color: 'var(--ink-primary)' }}>{activePost.quotes ?? 0}</strong> Quotes</span>}
              <span><strong style={{ color: 'var(--ink-primary)' }}>{focalReply ? (focalBookmarked ? 1 : 0) : ((activePost.bookmarks ?? 0) + (focalBookmarked ? 1 : 0))}</strong> Saved</span>
            </div>

            <div style={{ height: 1, background: 'var(--border-hairline)' }} />

            {/* Kruz action order matches feed 100%: Reply -> Like -> Repost | KZ · Bookmark · Share */}
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', paddingTop: 2 }}>
              <div className="k-footer-left" style={{ gap: 22 }}>
                <button
                  className="x-action"
                  onClick={() => setReplyTarget(focalReply ? { id: focalReply.id, handle: focalReply.author.handle } : null)}
                  aria-label="Reply"
                >
                  <ReplyGlyph size={20} />
                </button>
                <button
                  className={`x-action ${focalLiked ? 'liked' : ''}`}
                  onClick={() => (focalReply ? onToggleReplyLike(activePost.id, focalReply.id) : onToggleLike(activePost.id))}
                  aria-label="Like"
                >
                  <HeartGlyph active={focalLiked} size={20} color="var(--brand)" />
                </button>
                <button
                  className={`x-action ${focalReposted ? 'reposted' : ''}`}
                  onClick={() =>
                    focalReply
                      ? onQuoteReply
                        ? setRepostReplyTarget(focalReply)
                        : onToggleReplyRepost(activePost.id, focalReply.id)
                      : onOpenRepostMenu
                        ? onOpenRepostMenu(activePost)
                        : onToggleRepost(activePost.id)
                  }
                  aria-label="Repost or quote"
                >
                  <RepostGlyph active={focalReposted} size={20} />
                </button>
              </div>
              <div className="k-footer-right" style={{ gap: 14 }}>
                {!focalReply && onOpenPostMarket && (
                  <button
                    type="button"
                    className="k-kz-pill"
                    onClick={(e) => {
                      e.stopPropagation();
                      onOpenPostMarket(activePost);
                    }}
                    aria-label="Open KZ post market"
                  >
                    <KzCoinMark size={11} />
                    KZ
                  </button>
                )}
                <button
                  className={`x-action ${focalBookmarked ? 'bookmarked' : ''}`}
                  onClick={() => (focalReply ? onToggleReplyBookmark(activePost.id, focalReply.id) : onToggleBookmark(activePost.id))}
                  aria-label="Bookmark"
                >
                  <BookmarkGlyph active={focalBookmarked} size={19} />
                </button>
                <button className="x-action" onClick={() => onOpenShareSheet?.(activePost)} aria-label="Share">
                  <ShareUpGlyph size={19} />
                </button>
              </div>
            </div>
          </article>

          {/* Connected author thread continuation posts (separate from Replies) */}
          {!focalReply && (activePost.threadChildren?.length ?? 0) > 0 && (
            <div style={{ padding: '4px 14px 8px' }}>
              {(activePost.threadChildren || []).map((child, idx, arr) => {
                const isThreadAuthor = Boolean(currentUser.handle) && currentUser.handle.toLowerCase() === activePost.author.handle.toLowerCase();
                const drawRail = idx < arr.length - 1 || (isThreadAuthor && Boolean(onAppendToThread));
                return (
                  <div key={child.id} className="k-thread-part" style={{ cursor: 'default' }}>
                    <div className="k-thread-avatar-col">
                      <span style={{ width: 2, height: 10, background: 'var(--border-strong)', borderRadius: 99 }} />
                      <button type="button" onClick={() => onOpenProfile(child.author)} aria-label={`View ${child.author.name}'s profile`}>
                        <Avatar
                          initials={child.author.initials}
                          color={child.author.accentColor}
                          src={child.author.avatarUrl}
                          shape={child.author.avatarShape}
                          size={38}
                        />
                      </button>
                      {drawRail && <span className="k-thread-rail" />}
                    </div>
                    <div className="k-thread-body-col" style={{ paddingTop: 10, paddingBottom: drawRail ? 14 : 6 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 4, flexWrap: 'wrap' }}>
                        <strong style={{ fontSize: 14.5, color: 'var(--ink-primary)' }}>{child.author.name}</strong>
                        {child.author.verified && (
                          <VerifiedSeal size={13} variant={child.author.isGov ? 'gov' : child.author.avatarShape === 'square' ? 'org' : 'premium'} />
                        )}
                        {child.author.affiliatedOrg && (
                          <AffiliateBadge orgName={child.author.affiliatedOrg} avatarUrl={child.author.affiliatedOrgAvatarUrl} size={13.5} />
                        )}
                        <span style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>@{child.author.handle} · {child.timeAgo}</span>
                      </div>
                      {(() => {
                        const childBody = child.linkPreview && !child.quotedPost
                          ? stripPreviewUrlFromText(child.body, child.linkPreview)
                          : child.body;
                        return childBody ? (
                          <p className="t-body" style={{ marginTop: 4 }}>
                            <RichText text={childBody} onHashtagClick={(t) => onToast(`#${t}`)} onUrlClick={onOpenUrl} />
                          </p>
                        ) : null;
                      })()}
                      {child.linkPreview && !child.quotedPost && (
                        <LinkPreviewCard preview={child.linkPreview} onOpen={onOpenUrl} compact />
                      )}
                      {child.mediaItems?.length ? (
                        <div style={{ marginTop: 8 }}>
                          <MediaGrid media={child.mediaItems} maxHeight={260} />
                        </div>
                      ) : child.imageUrl ? (
                        <div className="x-media-frame" style={{ marginTop: 8 }}>
                          <img src={child.imageUrl} alt="" loading="lazy" />
                        </div>
                      ) : null}
                      <div className="k-card-footer" style={{ marginTop: 8 }}>
                        <div className="k-footer-left">
                          <button type="button" className={`x-action ${child.liked ? 'liked' : ''}`} onClick={() => onToggleLike(child.id)}>
                            <HeartGlyph active={Boolean(child.liked)} size={18} color="var(--brand)" />
                            <span>{fmt(child.likes)}</span>
                          </button>
                          <button type="button" className={`x-action ${child.reposted ? 'reposted' : ''}`} onClick={() => (onOpenRepostMenu ? onOpenRepostMenu(child) : onToggleRepost(child.id))}>
                            <RepostGlyph active={Boolean(child.reposted)} size={18} />
                            <span>{fmt(child.reposts + (child.quotes ?? 0))}</span>
                          </button>
                        </div>
                        <div className="k-footer-right">
                          <button type="button" className={`x-action ${child.bookmarked ? 'bookmarked' : ''}`} onClick={() => onToggleBookmark(child.id)}>
                            <BookmarkGlyph active={Boolean(child.bookmarked)} size={17} />
                          </button>
                          <button type="button" className="x-action" onClick={() => onOpenShareSheet?.(child)}>
                            <ShareUpGlyph size={17} />
                          </button>
                        </div>
                      </div>
                    </div>
                  </div>
                );
              })}

              {onAppendToThread && currentUser.handle && currentUser.handle.toLowerCase() === activePost.author.handle.toLowerCase() && (
                showAppendThread ? (
                  <div className="k-thread-part" style={{ paddingTop: 6, cursor: 'default' }}>
                    <div className="k-thread-avatar-col" style={{ paddingTop: 4 }}>
                      <Avatar initials={currentUser.initials} color={currentUser.accentColor} src={currentUser.avatarUrl} shape={currentUser.avatarShape} size={24} />
                    </div>
                    <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                      <RichEmojiInput
                        value={appendThreadDraft}
                        maxLength={280}
                        onChange={(next) => setAppendThreadDraft(next)}
                        placeholder="Add another post to your thread…"
                        style={{
                          width: '100%',
                          minHeight: 54,
                          borderRadius: 14,
                          border: '1px solid var(--border-hairline)',
                          background: 'var(--bg-subtle)',
                          color: 'var(--ink-primary)',
                          padding: '10px 12px',
                          fontSize: 14,
                          outline: 'none',
                        }}
                      />
                      <div style={{ display: 'flex', gap: 8 }}>
                        <button
                          type="button"
                          className="btn-primary"
                          disabled={!appendThreadDraft.trim()}
                          style={{ padding: '6px 14px', fontSize: 12.5 }}
                          onClick={() => {
                            const lastChild = activePost.threadChildren?.[activePost.threadChildren.length - 1] || activePost;
                            const nextPos = (activePost.threadChildren?.length ?? 0) + 1;
                            onAppendToThread(activePost.id, lastChild.id, nextPos, appendThreadDraft.trim());
                            setAppendThreadDraft('');
                            setShowAppendThread(false);
                          }}
                        >
                          Post
                        </button>
                        <button
                          type="button"
                          className="r-chip"
                          style={{ padding: '6px 12px', fontSize: 12.5 }}
                          onClick={() => {
                            setAppendThreadDraft('');
                            setShowAppendThread(false);
                          }}
                        >
                          Cancel
                        </button>
                      </div>
                    </div>
                  </div>
                ) : (
                  <button
                    type="button"
                    className="k-thread-add-row"
                    style={{ paddingLeft: 0, paddingRight: 0 }}
                    onClick={() => setShowAppendThread(true)}
                  >
                    <span className="k-thread-avatar-col">
                      <Avatar initials={currentUser.initials} color={currentUser.accentColor} src={currentUser.avatarUrl} shape={currentUser.avatarShape} size={24} />
                    </span>
                    <span className="k-show-thread-label">+ Add another post</span>
                  </button>
                )
              )}
              <div style={{ height: 0.5, background: 'var(--border-hairline)', marginTop: 10 }} />
            </div>
          )}

          {/* Calm Replies Section Header with Segmented Pill Sort */}
          {sortedReplies.length > 0 && (
            <div className="k-thread-sort-row">
              <div style={{ display: 'inline-flex', alignItems: 'center', gap: 7 }}>
                <strong style={{ fontSize: 14.5, fontWeight: 800, color: 'var(--ink-primary)' }}>Replies</strong>
                <span className="k-count-pill">{totalRepliesCount(focalRepliesRaw)}</span>
              </div>
              <div className="k-seg-sort">
                {([
                  { id: 'relevant', label: 'Top' },
                  { id: 'recent', label: 'Recent' },
                  { id: 'likes', label: 'Likes' },
                ] as const).map((mode) => (
                  <button
                    key={mode.id}
                    type="button"
                    className={`k-seg-sort-btn ${replySort === mode.id ? 'active' : ''}`}
                    onClick={() => setReplySort(mode.id)}
                  >
                    {mode.label}
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* Replies with continuous thread connector rails */}
          {visibleRootReplies.length === 0 ? (
            <div style={{ padding: 36, textAlign: 'center', fontSize: 14, color: 'var(--ink-muted)' }}>
              No replies yet. Start the conversation.
            </div>
          ) : (
            visibleRootReplies.map((reply, rIdx) => (
              <div key={reply.id}>
                <div style={{ padding: '14px 16px 6px' }}>
                  {renderReplyTree(reply, 0, false)}
                </div>
                {rIdx < visibleRootReplies.length - 1 && (
                  <div style={{ height: 0.5, background: 'var(--border-hairline)', margin: '0 16px' }} />
                )}
              </div>
            ))
          )}
        </div>

        {/* Upgraded X-style Unified Bottom Reply Composer + Live @mention autocomplete */}
        {(() => {
          const mq = activeMentionQuery(replyText);
          return mq !== null ? (
            <MentionSuggestions
              query={mq}
              onSelect={(handle) => setReplyText((prev) => insertMentionHandle(prev, handle))}
            />
          ) : null;
        })()}
        <div className="thread-footer">
          {replyTarget && (
            <div style={{ fontSize: 12, color: 'var(--ink-muted)', paddingLeft: 44, display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span>
                Replying to{' '}
                <span style={{ color: 'var(--brand)', fontWeight: 600 }}>@{replyTarget.handle}</span>
              </span>
              <button onClick={() => setReplyTarget(null)} style={{ color: 'var(--ink-muted)', display: 'inline-flex', alignItems: 'center' }} aria-label="Reset reply target">
                <X size={13} weight="bold" />
              </button>
            </div>
          )}
          {replyFetchingPreview && !replyLinkPreview && (
            <div style={{ paddingLeft: 44, fontSize: 11.5, color: 'var(--ink-muted)' }}>Loading link preview...</div>
          )}
          {replyLinkPreview && (
            <div style={{ paddingLeft: 44 }}>
              <LinkPreviewCard
                preview={replyLinkPreview}
                compact
                onRemove={() => {
                  const typed = extractFirstUrl(replyText);
                  setReplyDismissedUrls((prev) => {
                    const next = new Set(prev);
                    next.add(replyLinkPreview.url);
                    if (typed) next.add(typed);
                    return next;
                  });
                  setReplyLinkPreview(null);
                }}
              />
            </div>
          )}
          {replyImage && (
            <div style={{ paddingLeft: 44, position: 'relative', display: 'inline-flex', width: 'fit-content' }}>
              <img src={replyImage} alt="" style={{ height: 56, borderRadius: 10, objectFit: 'cover' }} />
              <button
                onClick={() => setReplyImage(null)}
                style={{ position: 'absolute', top: 4, right: 4, width: 20, height: 20, borderRadius: '50%', background: 'rgba(0,0,0,0.76)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
              >
                <X size={12} weight="bold" />
              </button>
            </div>
          )}
          {replyAnon && (
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12, padding: '0 4px 4px' }}>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, color: 'var(--brand)', fontWeight: 600 }}>
                <EyeSlash size={13} weight="fill" />
                Replying anonymously
              </span>
              <button type="button" style={{ color: 'var(--ink-muted)', fontSize: 12 }} onClick={() => setReplyAnon(false)}>
                Turn off
              </button>
            </div>
          )}
          <div style={{ display: 'flex', alignItems: 'center', gap: 9 }}>
            <button
              type="button"
              className="icon-btn"
              style={{
                width: 34,
                height: 34,
                borderRadius: '50%',
                background: replyAnon ? 'rgba(255, 90, 54, 0.16)' : 'var(--bg-card)',
                color: replyAnon ? 'var(--brand)' : 'var(--ink-secondary)',
                border: replyAnon ? '1px solid rgba(255, 90, 54, 0.45)' : 'none',
                flexShrink: 0,
              }}
              onClick={() => setReplyAnon((v) => !v)}
              aria-label="Toggle anonymous reply"
              title={replyAnon ? 'Anonymous ON' : 'Anonymous OFF'}
            >
              <EyeSlash size={17} weight={replyAnon ? 'fill' : 'regular'} />
            </button>
            <div style={{ flex: 1, minHeight: 38, borderRadius: 20, background: 'var(--bg-input)', display: 'flex', alignItems: 'center', padding: '0 8px 0 14px', gap: 6 }}>
              <RichEmojiInput
                singleLine
                style={{ flex: 1, minWidth: 0, background: 'transparent', border: 'none', outline: 'none', fontSize: 14, color: 'var(--ink-primary)' }}
                placeholder={replyAnon ? 'Add anonymous reply...' : `Reply to @${replyTarget?.handle || focalAuthor.handle}`}
                value={replyText}
                onChange={(next) => setReplyText(next)}
                onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); submitReply(); } }}
              />
              <button
                type="button"
                style={{ color: 'var(--ink-secondary)', display: 'inline-flex', padding: 2 }}
                onClick={() => setReplyText((prev) => `${prev}${prev && !prev.endsWith(' ') ? ' ' : ''}@`)}
                aria-label="Mention someone"
              >
                <At size={17} />
              </button>
              <button
                type="button"
                style={{ color: replyGifEmojiTab === 'gif' ? 'var(--brand)' : 'var(--ink-secondary)', display: 'inline-flex', alignItems: 'center', fontSize: 10.5, fontWeight: 800, padding: '2px 4px', borderRadius: 5, border: '1px solid currentColor', lineHeight: 1 }}
                onClick={() => setReplyGifEmojiTab((v) => (v === 'gif' ? null : 'gif'))}
                aria-label="Send GIF"
              >
                GIF
              </button>
              <button
                type="button"
                style={{ color: replyGifEmojiTab === 'custom' || replyGifEmojiTab === 'emoji' ? 'var(--brand)' : 'var(--ink-secondary)', display: 'inline-flex', padding: 2 }}
                onClick={() => setReplyGifEmojiTab((v) => (v === 'custom' ? null : 'custom'))}
                aria-label="Custom emojis"
              >
                <Smiley size={18} weight={replyGifEmojiTab === 'custom' || replyGifEmojiTab === 'emoji' ? 'fill' : 'regular'} />
              </button>
              <button
                type="button"
                style={{ color: replyImage ? 'var(--brand)' : 'var(--ink-secondary)', display: 'inline-flex', padding: 2 }}
                onClick={() => {
                  if (replyImage) {
                    setReplyImage(null);
                    return;
                  }
                  const input = document.createElement('input');
                  input.type = 'file';
                  input.accept = 'image/*';
                  input.onchange = () => {
                    const file = input.files?.[0];
                    if (!file) return;
                    const reader = new FileReader();
                    reader.onload = () => {
                      if (typeof reader.result === 'string') setReplyImage(reader.result);
                    };
                    reader.readAsDataURL(file);
                  };
                  input.click();
                }}
                aria-label="Attach photo"
              >
                <ImageIcon size={18} weight={replyImage ? 'fill' : 'regular'} />
              </button>
            </div>
            <button
              type="button"
              disabled={!replyText.trim() && !replyImage}
              onClick={() => {
                if (replyText.trim()) trackEmojiUsageInText(replyText);
                submitReply();
              }}
              aria-label="Send reply"
              className={`k-send-circle ${replyText.trim() || replyImage ? 'active' : ''}`}
            >
              <ArrowUp size={16} weight="bold" />
            </button>
          </div>
          {(() => {
            const scq = activeEmojiShortcodeQuery(replyText);
            return scq ? (
              <EmojiShortcodeSuggestions
                query={scq}
                onSelect={(em) => setReplyText((t) => insertEmojiToken(t, em))}
              />
            ) : null;
          })()}
          {replyGifEmojiTab && (
            <GifAndEmojiPicker
              initialTab={replyGifEmojiTab}
              allowGif={true}
              onSelectGif={(gif) => {
                setReplyImage(gif.url);
                setReplyGifEmojiTab(null);
              }}
              onSelectEmoji={(emText) => {
                setReplyText((t) => t + emText);
                setReplyGifEmojiTab(null);
              }}
              onClose={() => setReplyGifEmojiTab(null)}
            />
          )}
        </div>
        {showVerifiedSheet && (
          <VerifiedAccountSheet
            accountName={focalAuthor.name}
            handle={focalAuthor.handle}
            tier={focalAuthor.avatarShape === 'square' ? 'org_starter' : 'premium_pro'}
            isSelf={focalAuthor.handle === currentUser.handle}
            affiliatedOrg={!focalReply ? activePost.author.affiliatedOrg : undefined}
            onOpenPremium={() => onOpenPremium?.()}
            onDismiss={() => setShowVerifiedSheet(false)}
          />
        )}
        {repostReplyTarget && (
          <div
            className="sheet-backdrop"
            style={{ zIndex: 260 }}
            onClick={() => setRepostReplyTarget(null)}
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
                    color: repostReplyTarget.reposted ? 'var(--emerald)' : 'var(--ink-primary)',
                    textAlign: 'left',
                  }}
                  onClick={() => {
                    onToggleReplyRepost(activePost.id, repostReplyTarget.id);
                    setRepostReplyTarget(null);
                  }}
                >
                  <Repeat size={21} weight={repostReplyTarget.reposted ? 'bold' : 'regular'} />
                  {repostReplyTarget.reposted ? 'Undo repost' : 'Repost'}
                </button>
                {onQuoteReply && (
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
                      const target = repostReplyTarget;
                      setRepostReplyTarget(null);
                      onQuoteReply(activePost, target);
                    }}
                  >
                    <PencilSimpleLine size={21} />
                    Quote
                  </button>
                )}
              </div>
            </div>
          </div>
        )}
      </div>
    );
  }

  return (
    <div ref={feedContainerRef} style={{ paddingBottom: 14 }}>
      {/* Single Breathable Filter Pill Row — Live Spaces collapsed by default */}
      <div className="k-filter-row">
        <button className={`k-filter-pill ${subTab === 'for-you' ? 'active' : ''}`} onClick={() => setSubTab('for-you')}>
          For You
        </button>
        <button className={`k-filter-pill ${subTab === 'campus' ? 'active' : ''}`} onClick={() => setSubTab('campus')}>
          {campus}
        </button>
        <button className={`k-filter-pill ${subTab === 'following' ? 'active' : ''}`} onClick={() => setSubTab('following')}>
          Following
        </button>
        <button
          className={`k-filter-pill ${showSpaces ? 'active' : ''}`}
          onClick={() => setShowSpaces((v) => !v)}
          aria-expanded={showSpaces}
        >
          <span className="live-dot" />
          Live ({spaces.filter((sp) => (sp.status || (sp.isLive ? 'live' : 'ended')) === 'live').length})
        </button>
      </div>

      {onOpenStory && onOpenStoryComposer && (
        <div style={{ marginTop: 4, marginBottom: 8 }}>
          <StoriesRail
            stories={stories}
            selfStory={selfStory}
            currentUser={currentUser}
            onOpenStory={onOpenStory}
            onOpenComposer={onOpenStoryComposer}
          />
        </div>
      )}

      {/* X-style Inline Desktop Quick Composer (hidden on <768px mobile) */}
      {(onQuickCreatePost || onOpenFullComposer) && (
        <div className="desktop-inline-composer">
          <Avatar
            initials={currentUser.initials}
            color={currentUser.accentColor}
            src={currentUser.avatarUrl}
            shape={currentUser.avatarShape}
            size={40}
          />
          <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <input
              type="text"
              value={quickDraft}
              onChange={(e) => setQuickDraft(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.shiftKey && quickDraft.trim()) {
                  e.preventDefault();
                  if (onQuickCreatePost) {
                    onQuickCreatePost(quickDraft.trim());
                    setQuickDraft('');
                  } else {
                    onOpenFullComposer?.();
                  }
                }
              }}
              placeholder="What's happening on campus?"
              style={{
                width: '100%',
                background: 'transparent',
                border: 'none',
                outline: 'none',
                fontSize: 18,
                color: 'var(--ink-primary)',
                padding: '6px 0',
              }}
            />
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', borderTop: '1px solid var(--border-hairline)', paddingTop: 10, gap: 8 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                <button
                  type="button"
                  onClick={() => (onOpenFullComposerWithOptions ? onOpenFullComposerWithOptions({ text: quickDraft }) : onOpenFullComposer?.())}
                  aria-label="Image"
                  title="Add image or video"
                  style={{ width: 32, height: 32, borderRadius: '50%', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: 'var(--brand)' }}
                >
                  <ImageIcon size={19} weight="bold" />
                </button>
                <button
                  type="button"
                  onClick={() => (onOpenFullComposerWithOptions ? onOpenFullComposerWithOptions({ text: quickDraft, openPoll: true }) : onOpenFullComposer?.())}
                  aria-label="Poll"
                  title="Create poll"
                  style={{ width: 32, height: 32, borderRadius: '50%', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: 'var(--brand)' }}
                >
                  <ChartBar size={19} weight="bold" />
                </button>
                <button
                  type="button"
                  onClick={() => (onOpenFullComposerWithOptions ? onOpenFullComposerWithOptions({ text: quickDraft, openSchedule: true }) : onOpenFullComposer?.())}
                  aria-label="Schedule"
                  title="Schedule post"
                  style={{ width: 32, height: 32, borderRadius: '50%', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: 'var(--brand)' }}
                >
                  <CalendarBlank size={18} weight="bold" />
                </button>
                <button
                  type="button"
                  onClick={() => (onOpenFullComposerWithOptions ? onOpenFullComposerWithOptions({ text: quickDraft, location: campus }) : onOpenFullComposer?.())}
                  aria-label="Location"
                  title="Tag campus location"
                  style={{ width: 32, height: 32, borderRadius: '50%', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: 'var(--brand)' }}
                >
                  <MapPin size={18} weight="bold" />
                </button>
                {onOpenDraftsManager && (
                  <button
                    type="button"
                    onClick={onOpenDraftsManager}
                    style={{
                      height: 28,
                      padding: '0 10px',
                      borderRadius: 999,
                      display: 'inline-flex',
                      alignItems: 'center',
                      gap: 5,
                      fontSize: 12,
                      fontWeight: 700,
                      color: 'var(--ink-secondary)',
                      background: 'var(--bg-subtle)',
                      border: '1px solid var(--border-hairline)',
                    }}
                  >
                    <NotePencil size={13} weight="bold" color="var(--brand)" />
                    <span>Drafts ({draftsCount + scheduledCount})</span>
                  </button>
                )}
              </div>
              <button
                type="button"
                disabled={!quickDraft.trim() && Boolean(onQuickCreatePost)}
                onClick={() => {
                  const text = quickDraft.trim();
                  if (text && onQuickCreatePost) {
                    onQuickCreatePost(text);
                    setQuickDraft('');
                  } else {
                    onOpenFullComposer?.();
                  }
                }}
                style={{
                  height: 36,
                  padding: '0 20px',
                  borderRadius: 999,
                  background: quickDraft.trim() || !onQuickCreatePost ? '#FF4F04' : 'rgba(255,79,4,0.42)',
                  color: '#FFFFFF',
                  fontSize: 14,
                  fontWeight: 800,
                  flexShrink: 0,
                }}
              >
                Post
              </button>
            </div>
          </div>
        </div>
      )}

      {showSpaces && (
        <section className="k-spaces-drawer" aria-label="Live Audio Spaces">
          {onOpenCreateSpace && (
            <button
              type="button"
              className="k-space-card"
              onClick={onOpenCreateSpace}
              style={{
                background: 'rgba(255,79,4,0.12)',
                borderColor: 'rgba(255,79,4,0.38)',
                justifyContent: 'space-between',
                minWidth: 168,
              }}
            >
              <strong style={{ fontSize: 13.5, color: 'var(--brand)' }}>+ Start / Schedule</strong>
              <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>Go live or set a time</span>
            </button>
          )}
          {spaces
            .filter((sp) => {
              const st = sp.status || (sp.isLive ? 'live' : sp.endedAt ? 'ended' : 'scheduled');
              return st === 'live' || st === 'scheduled';
            })
            .map((sp) => {
              const st = sp.status || (sp.isLive ? 'live' : 'scheduled');
              const isHost = Boolean(currentUserId && sp.hostId && sp.hostId === currentUserId);
              return (
                <button
                  key={sp.id}
                  className="k-space-card"
                  onClick={() => {
                    if (st === 'scheduled') {
                      if (isHost) onStartScheduledSpace?.(sp);
                      else onToggleSpaceReminder?.(sp);
                    } else {
                      onJoinSpace(sp);
                    }
                  }}
                >
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', width: '100%' }}>
                    <Avatar initials={sp.hostInitials || 'H'} color={sp.hostColor || '#2E323B'} src={sp.hostAvatarUrl} shape={sp.hostIsSquare ? 'square' : 'circle'} size={24} />
                    <span style={{ fontSize: 11, color: st === 'scheduled' ? '#9EB0FF' : 'var(--brand)', fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                      <span className="live-dot" style={{ width: 6, height: 6, background: st === 'scheduled' ? '#7B93FF' : undefined }} />
                      {st === 'scheduled' ? `${sp.remindersCount || 0} going` : `${sp.listeners}`}
                    </span>
                  </div>
                  <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)' }}>{sp.title}</strong>
                  <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{sp.hostName} · {sp.topic}</span>
                </button>
              );
            })}
        </section>
      )}

      {/* Airy Kruz Matte Post Cards */}
      {subTab !== 'campus' && repostedComments.length > 0 && onOpenRepostedComment && repostedComments.slice(0, 6).map((rc) => (
        <RepostedCommentCard
          key={`rcfeed-${rc.repostKey}`}
          item={rc}
          isSelfReposter={Boolean(currentUser.handle) && rc.reposterHandle.toLowerCase() === currentUser.handle.toLowerCase()}
          onOpenTarget={onOpenRepostedComment}
          onOpenProfile={(h) => onOpenProfile({ ...currentUser, id: '', handle: h, name: h })}
        />
      ))}
      {filteredPosts.length === 0 ? (
        <div style={{ padding: '48px 24px', textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 8 }}>
          <strong style={{ fontSize: 16, color: 'var(--ink-primary)' }}>No posts yet</strong>
          <span style={{ fontSize: 13.5, color: 'var(--ink-muted)', maxWidth: 260 }}>
            Be the first to share something with your crowd on Kruz.
          </span>
        </div>
      ) : (
        <div ref={pulseVirtual.containerRef}>
          {pulseVirtual.paddingTop > 0 && <div style={{ height: pulseVirtual.paddingTop }} aria-hidden="true" />}
          {filteredPosts.slice(pulseVirtual.startIndex, pulseVirtual.endIndex).map((post, sliceIdx) => {
            const realIdx = pulseVirtual.startIndex + sliceIdx;
            return (
              <div key={post.id} ref={pulseVirtual.measureElement(realIdx)}>
                <PulsePostCard
                  post={post}
                  allPosts={posts}
                  currentUserHandle={currentUser.handle}
                  isPinned={post.id === pinnedPostId}
                  menuItems={buildPostMenuItems(post)}
                  onOpenPost={(id) => handleOpenPost(id)}
                  onOpenQuotedPost={onOpenQuotedPost}
                  onOpenProfile={onOpenProfile}
                  onSearchHashtag={(t) => onToast(t)}
                  onOpenUrl={onOpenUrl}
                  onToggleLike={(id) => {
                    kruzFeedTelemetry.onLearn(post.author.handle, inferPostTopics(post.topic, undefined, post.body), 5000, false, true);
                    onToggleLike(id);
                  }}
                  onToggleRepost={(id) => {
                    kruzFeedTelemetry.onLearn(post.author.handle, inferPostTopics(post.topic, undefined, post.body), 6000, false, true);
                    onToggleRepost(id);
                  }}
                  onOpenRepostMenu={onOpenRepostMenu}
                  onToggleBookmark={(id) => {
                    kruzFeedTelemetry.onLearn(post.author.handle, inferPostTopics(post.topic, undefined, post.body), 6000, false, true);
                    onToggleBookmark(id);
                  }}
                  onOpenPostMarket={onOpenPostMarket}
                  onOpenPostAnalytics={onOpenPostAnalytics}
                  onEditPost={onEditPost}
                  onOpenEditHistory={onOpenEditHistory ? (p) => onOpenEditHistory('post', p.id, 'Post edit history') : undefined}
                  onOpenShareSheet={onOpenShareSheet}
                  onVotePoll={onVotePoll}
                  currentUserId={currentUserId}
                  activeSpaceId={activeSpaceId}
                  onJoinSpace={onJoinSpace}
                  onStartScheduledSpace={onStartScheduledSpace}
                  onToggleSpaceReminder={onToggleSpaceReminder}
                  onPlaySpaceReplay={onPlaySpaceReplay}
                  onOpenMedia={onOpenMedia}
                  onToast={onToast}
                />
              </div>
            );
          })}
          {pulseVirtual.paddingBottom > 0 && <div style={{ height: pulseVirtual.paddingBottom }} aria-hidden="true" />}
          {hasMore && onLoadMore && (
            <div style={{ display: 'flex', justifyContent: 'center', padding: '14px 16px 24px' }}>
              <button
                type="button"
                className="r-chip"
                disabled={loadingMore}
                onClick={onLoadMore}
                style={{ height: 36, padding: '0 20px', fontSize: 13.5, fontWeight: 700 }}
              >
                {loadingMore ? 'Loading…' : 'Load more posts'}
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  );
}
