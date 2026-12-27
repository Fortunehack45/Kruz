import { useEffect, useState } from 'react';
import { applyAuthorDiversity, rankForYouBatch } from '../engine/rustCore';
import {
  ArrowLeft,
  ArrowUp,
  At,
  Check,
  CheckCircle,
  EyeSlash,
  Flag,
  Globe,
  Image as ImageIcon,
  MapPin,
  PencilSimpleLine,
  SpeakerSimpleHigh,
  User,
  X,
} from '@phosphor-icons/react';
import type { AudioSpace, PostReply, PulsePost, StoryGroup, UserProfile } from '../types';
import { Avatar } from './Avatar';
import { KruzMoreMenu } from './KruzMoreMenu';
import { MediaGrid } from './MediaGrid';
import { PulsePostSkeleton } from './KruzSkeleton';
import { activeMentionQuery, insertMentionHandle, MentionSuggestions, RichText } from './RichText';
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
} from './Icons';

interface PulseFeedViewProps {
  posts: PulsePost[];
  isLoading?: boolean;
  spaces: AudioSpace[];
  stories?: StoryGroup[];
  selfStory?: StoryGroup | null;
  campus: string;
  currentUser: UserProfile;
  openPostId: string | null;
  expandSpacesNonce?: number;
  onOpenPost: (postId: string | null) => void;
  onOpenStory?: (idx: number) => void;
  onOpenStoryComposer?: () => void;
  onJoinSpace: (space: AudioSpace) => void;
  onOpenProfile: (user: UserProfile) => void;
  onToggleLike: (postId: string) => void;
  onToggleRepost: (postId: string) => void;
  onToggleBookmark: (postId: string) => void;
  onToggleReplyLike: (postId: string, replyId: string) => void;
  onToggleReplyRepost: (postId: string, replyId: string) => void;
  onToggleReplyBookmark: (postId: string, replyId: string) => void;
  onQuoteReply?: (post: PulsePost, reply: PostReply) => void;
  onVotePoll: (postId: string, optionId: string) => void;
  onAddReply: (postId: string, body: string, parentReplyId?: string, imageUrl?: string) => void;
  onOpenPostMarket?: (post: PulsePost) => void;
  onOpenRepostMenu?: (post: PulsePost) => void;
  onOpenShareSheet?: (post: PulsePost) => void;
  onQuotePost?: (post: PulsePost) => void;
  onDeletePost?: (postId: string) => void;
  pinnedPostId?: string | null;
  onTogglePinPost?: (postId: string) => void;
  onOpenPremium?: () => void;
  onOpenMedia?: (
    items: import('../types').PostMediaItem[],
    initialIndex: number,
    meta?: {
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
    },
  ) => void;
  onOpenUrl?: (url: string) => void;
  onToast: (msg: string) => void;
}

function fmt(n: number) {
  if (n >= 1000) return `${(n / 1000).toFixed(1).replace(/\.0$/, '')}K`;
  return String(n);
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
  isLoading = false,
  spaces,
  stories = [],
  selfStory = null,
  campus,
  currentUser,
  openPostId,
  expandSpacesNonce = 0,
  onOpenPost,
  onOpenStory,
  onOpenStoryComposer,
  onJoinSpace,
  onOpenProfile,
  onToggleLike,
  onToggleRepost,
  onToggleBookmark,
  onToggleReplyLike,
  onToggleReplyRepost,
  onToggleReplyBookmark,
  onQuoteReply,
  onVotePoll,
  onAddReply,
  onOpenPostMarket,
  onOpenRepostMenu,
  onOpenShareSheet,
  onQuotePost,
  onDeletePost,
  pinnedPostId = null,
  onTogglePinPost,
  onOpenPremium,
  onOpenMedia,
  onOpenUrl,
  onToast,
}: PulseFeedViewProps) {
  const [subTab, setSubTab] = useState<'for-you' | 'campus' | 'following'>('for-you');
  const [showSpaces, setShowSpaces] = useState(false);
  const [replyText, setReplyText] = useState('');
  const [replyImage, setReplyImage] = useState<string | null>(null);
  const [replyTarget, setReplyTarget] = useState<{ id: string; handle: string } | null>(null);
  const [focusedReplyId, setFocusedReplyId] = useState<string | null>(null);
  const [replySort, setReplySort] = useState<ReplySort>('relevant');
  const [followingAuthor, setFollowingAuthor] = useState<Record<string, boolean>>({});
  const [hiddenPostIds, setHiddenPostIds] = useState<string[]>([]);
  const [mutedHandles, setMutedHandles] = useState<string[]>([]);
  const [hiddenReplyIds, setHiddenReplyIds] = useState<string[]>([]);
  const [replyPermMap, setReplyPermMap] = useState<Record<string, string>>({});
  const [showVerifiedSheet, setShowVerifiedSheet] = useState(false);
  const [threadScrolled, setThreadScrolled] = useState(false);

  const buildPostMenuItems = (post: PulsePost) => {
    const isSelf = post.author.handle === currentUser.handle;
    if (isSelf) {
      const isPinned = pinnedPostId === post.id;
      const curPerm = replyPermMap[post.id] || 'Everyone';
      return [
        {
          label: isPinned ? 'Unpin from profile' : 'Pin to profile',
          icon: <MapPin size={17} weight={isPinned ? 'fill' : 'regular'} />,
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

    const isFollowed = Boolean(followingAuthor[post.author.handle]);
    return [
      {
        label: isFollowed ? `Unfollow @${post.author.handle}` : `Follow @${post.author.handle}`,
        icon: isFollowed ? <Check size={17} weight="bold" /> : <User size={17} />,
        onClick: () => {
          setFollowingAuthor((prev) => ({ ...prev, [post.author.handle]: !isFollowed }));
          onToast(isFollowed ? `Unfollowed @${post.author.handle}` : `Following @${post.author.handle}`);
        },
      },
      {
        label: 'Not interested',
        icon: <EyeSlash size={17} />,
        onClick: () => {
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

  const buildReplyMenuItems = (replyId: string, handle: string) => [
    {
      label: 'Hide reply',
      icon: <EyeSlash size={17} />,
      onClick: () => {
        setHiddenReplyIds((prev) => [...prev, replyId]);
        onToast('Reply hidden');
      },
    },
    {
      label: `Mute @${handle}`,
      icon: <User size={17} />,
      onClick: () => {
        setMutedHandles((prev) => (prev.includes(handle) ? prev : [...prev, handle]));
        onToast(`Muted @${handle}`);
      },
    },
    { label: 'Report reply', icon: <Flag size={17} weight="fill" />, destructive: true, onClick: () => onToast('Report submitted') },
  ];

  const renderQuotedCard = (qp: NonNullable<PulsePost['quotedPost']>) => (
    <button
      type="button"
      onClick={(e) => {
        e.stopPropagation();
        const targetId = qp.parentPostId || qp.id;
        if (targetId && posts.some((x) => x.id === targetId)) onOpenPost(targetId);
      }}
      style={{
        width: '100%',
        textAlign: 'left',
        marginTop: 8,
        padding: 12,
        borderRadius: 14,
        border: '1px solid var(--border-hairline)',
        background: 'var(--bg-canvas)',
        display: 'flex',
        flexDirection: 'column',
        gap: 6,
      }}
    >
      <div style={{ display: 'flex', alignItems: 'center', gap: 5, minWidth: 0 }}>
        <Avatar
          initials={qp.initials}
          color={qp.accentColor}
          src={qp.avatarUrl}
          shape={qp.avatarShape === 'square' ? 'square' : 'circle'}
          size={18}
        />
        <strong style={{ fontSize: 13, color: 'var(--ink-primary)' }}>{qp.authorName}</strong>
        {qp.verified && (
          <VerifiedSeal
            size={12}
            variant={qp.isGov ? 'gov' : qp.avatarShape === 'square' ? 'org' : 'premium'}
          />
        )}
        {qp.affiliatedOrg && <AffiliateBadge orgName={qp.affiliatedOrg} avatarUrl={qp.affiliatedOrgAvatarUrl} size={12.5} />}
        {qp.isComment && (
          <span style={{ fontSize: 10, fontWeight: 700, color: 'var(--brand)', background: 'rgba(255,90,54,0.14)', borderRadius: 99, padding: '1px 6px' }}>
            Comment
          </span>
        )}
        <span style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
          @{qp.handle}{qp.timeAgo ? ` · ${qp.timeAgo}` : ''}
        </span>
      </div>
      <div style={{ fontSize: 13.5, lineHeight: 1.4, color: 'var(--ink-secondary)' }}>
        {qp.body}
      </div>
      {qp.mediaItems?.length ? (
        <MediaGrid media={qp.mediaItems} maxHeight={170} />
      ) : qp.imageUrl ? (
        <img src={qp.imageUrl} alt="" style={{ width: '100%', maxHeight: 170, objectFit: 'cover', borderRadius: 10 }} />
      ) : null}
    </button>
  );

  useEffect(() => {
    if (expandSpacesNonce > 0) {
      setShowSpaces(true);
    }
  }, [expandSpacesNonce]);

  useEffect(() => {
    setFocusedReplyId(null);
    setReplyTarget(null);
    setReplyImage(null);
    setThreadScrolled(false);
  }, [openPostId]);

  const baseFilteredPosts = posts.filter((p) => {
    if (hiddenPostIds.includes(p.id) || mutedHandles.includes(p.author.handle)) return false;
    if (subTab === 'for-you') return true;
    if (subTab === 'campus') return p.category === 'campus' || p.author.campus === campus;
    return p.category === 'following' || p.author.verified;
  });

  const filteredPosts = (() => {
    if (subTab !== 'for-you') return baseFilteredPosts;
    const fresh = baseFilteredPosts.filter((p) => p.timeAgo === 'now');
    const rest = baseFilteredPosts.filter((p) => p.timeAgo !== 'now');
    const scores = rankForYouBatch(
      rest.map((post) => {
        const ageHours = post.timeAgo.endsWith('m')
          ? (parseFloat(post.timeAgo) || 15) / 60
          : post.timeAgo.endsWith('h')
            ? parseFloat(post.timeAgo) || 2
            : post.timeAgo.endsWith('d')
              ? (parseFloat(post.timeAgo) || 1) * 24
              : 2;
        return {
          likes: post.likes,
          replies: post.replies.length,
          authorReplies: post.replies.filter((r) => r.author.handle === post.author.handle).length,
          reposts: post.reposts,
          quotes: post.quotes ?? 0,
          bookmarks: post.bookmarks ?? 0,
          views: post.views,
          ageHours,
          affinity: post.author.campus === campus ? 1.25 : 1.0,
        };
      }),
    );
    return [...fresh, ...applyAuthorDiversity(rest, scores, (p) => p.author.handle)];
  })();

  const activePost = posts.find((p) => p.id === openPostId) || null;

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
    const focalViews = focalReply ? (focalReply.views ?? 120) : activePost.views;
    const focalRepliesRaw = focalReply ? (focalReply.replies ?? []) : activePost.replies;

    const sortedReplies = focalRepliesRaw.slice().sort((a, b) => {
      if (replySort === 'recent') return a.id < b.id ? 1 : -1;
      if (replySort === 'likes') return b.likes - a.likes;
      return (b.likes + (b.replies?.length ?? 0) * 12) - (a.likes + (a.replies?.length ?? 0) * 12);
    });

    const isSelf = focalAuthor.handle === currentUser.handle;
    const isFollowing = Boolean(followingAuthor[focalAuthor.handle]);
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
      onAddReply(activePost.id, replyText.trim(), parentId, replyImage || undefined);
      setReplyText('');
      setReplyImage(null);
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
    ) => (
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
          <p className="t-body" style={{ marginBottom: imageUrl ? 8 : 6 }}>
            <RichText text={body} onHashtagClick={(t) => onToast(`#${t}`)} />
          </p>
          {imageUrl && (
            <div className="x-media-frame" style={{ marginTop: 4, marginBottom: 8 }}>
              <img src={imageUrl} alt="" />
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

    const renderReplyBlock = (reply: PostReply, connectDown: boolean, isNestedChild = false) => {
      const childCount = totalRepliesCount(reply.replies ?? []);
      const isRootAuthor = reply.author.handle === activePost.author.handle;
      return (
        <div
          key={reply.id}
          className="t-post-grid"
          style={{
            gridTemplateColumns: '38px 1fr',
            padding: isNestedChild ? '0 0 12px' : '14px 16px 6px',
            cursor: 'pointer',
          }}
          onClick={() => { setFocusedReplyId(reply.id); setReplyTarget(null); }}
        >
          <div className="t-avatar-col" style={{ width: 38 }}>
            <Avatar
              initials={reply.author.initials}
              color={reply.author.accentColor}
              src={reply.author.avatarUrl}
              shape={reply.author.avatarShape}
              size={36}
            />
            {connectDown && <div className="t-connector" style={{ marginTop: 4, marginBottom: 4 }} />}
          </div>
          <div style={{ minWidth: 0, paddingBottom: connectDown ? 10 : 4 }}>
            <div className="t-header">
              <span className="t-author-line">
                <span className="t-author" style={{ fontSize: 14 }}>{reply.author.name}</span>
                {reply.author.verified && (
                  <VerifiedSeal
                    size={13}
                    variant={reply.author.isGov ? 'gov' : reply.author.avatarShape === 'square' ? 'org' : 'premium'}
                  />
                )}
                {reply.author.affiliatedOrg && <AffiliateBadge orgName={reply.author.affiliatedOrg} avatarUrl={reply.author.affiliatedOrgAvatarUrl} size={13} />}
                {isRootAuthor && <span className="k-author-pill">Author</span>}
                <span className="t-topic">@{reply.author.handle}</span>
                <span className="t-time">· {reply.timeAgo}</span>
              </span>
              <KruzMoreMenu items={buildReplyMenuItems(reply.id, reply.author.handle)} iconSize={18} ariaLabel="Reply options" />
            </div>
            <p className="t-body" style={{ fontSize: 14.5, lineHeight: 1.44, marginBottom: reply.imageUrl ? 8 : 6 }}>
              <RichText text={reply.body} onHashtagClick={(t) => onToast(`#${t}`)} />
            </p>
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
                  onClick={() => onToggleReplyRepost(activePost.id, reply.id)}
                  aria-label="Repost"
                >
                  <RepostGlyph active={Boolean(reply.reposted)} size={16} />
                  {(reply.reposts ?? 0) > 0 && <span>{reply.reposts}</span>}
                </button>
                {onQuoteReply && (
                  <button
                    className="x-action"
                    onClick={() => onQuoteReply(activePost, reply)}
                    aria-label="Quote comment"
                  >
                    <PencilSimpleLine size={15} />
                    {(reply.quotes ?? 0) > 0 && <span>{reply.quotes}</span>}
                  </button>
                )}
              </div>
              <button
                className={`x-action ${reply.bookmarked ? 'bookmarked' : ''}`}
                onClick={() => onToggleReplyBookmark(activePost.id, reply.id)}
                aria-label="Bookmark reply"
              >
                <BookmarkGlyph active={Boolean(reply.bookmarked)} size={15.5} />
              </button>
            </div>
          </div>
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
              {focalReply ? 'Reply' : activePost.replies.length > 0 ? 'Thread' : 'Post'}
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
            items={focalReply ? buildReplyMenuItems(focalReply.id, focalAuthor.handle) : buildPostMenuItems(activePost)}
            iconSize={21}
            ariaLabel="Thread options"
          />
        </header>

        <div
          className="thread-scroll"
          onScroll={(e) => setThreadScrolled((e.currentTarget.scrollTop || 0) > 6)}
          style={{ paddingBottom: 24 }}
        >
          {/* Ancestor chain with continuous vertical connecting rails when drilled into a reply */}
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
                ),
              )}
            </>
          )}

          {/* Focus Post — Kruz Breathe 20px matte editorial card */}
          <article className="k-thread-focal-card">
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
                    {!focalReply && activePost.author.affiliatedOrg && (
                      <AffiliateBadge
                        orgName={activePost.author.affiliatedOrg}
                        avatarUrl={activePost.author.affiliatedOrgAvatarUrl}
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
                  onClick={() => setFollowingAuthor((prev) => ({ ...prev, [focalAuthor.handle]: !isFollowing }))}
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

            <p style={{ margin: 0, fontSize: 17, lineHeight: 1.48, color: 'var(--ink-primary)', wordBreak: 'break-word' }}>
              <RichText text={focalBody} onHashtagClick={(t) => onToast(`#${t}`)} onUrlClick={onOpenUrl} />
            </p>

            {!focalReply && activePost.mediaItems?.length ? (
              <div style={{ margin: '2px 0' }}>
                <MediaGrid
                  media={activePost.mediaItems}
                  maxHeight={260}
                  onOpenMedia={(items, idx) =>
                    onOpenMedia?.(items, idx, {
                      postId: activePost.id,
                      authorName: activePost.author.name,
                      authorHandle: activePost.author.handle,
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
              <div className="x-media-frame" style={{ margin: '2px 0' }}>
                <img src={focalImage} alt="" />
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

            {!focalReply && activePost.quotedPost && renderQuotedCard(activePost.quotedPost)}

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12.5, color: 'var(--ink-muted)', paddingTop: 2 }}>
              <span>{focalTime}</span>
              <span>
                <strong style={{ color: 'var(--ink-secondary)' }}>{fmt(focalViews)}</strong> views
              </span>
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
                  onClick={() => (focalReply ? onToggleReplyRepost(activePost.id, focalReply.id) : onOpenRepostMenu ? onOpenRepostMenu(activePost) : onToggleRepost(activePost.id))}
                  aria-label="Repost"
                >
                  <RepostGlyph active={focalReposted} size={20} />
                </button>
                {focalReply && onQuoteReply && (
                  <button
                    className="x-action"
                    onClick={() => onQuoteReply(activePost, focalReply)}
                    aria-label="Quote comment"
                  >
                    <PencilSimpleLine size={19} />
                  </button>
                )}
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
            visibleRootReplies.map((reply, rIdx) => {
              const children = reply.replies ?? [];
              const divider = rIdx < visibleRootReplies.length - 1 ? (
                <div style={{ height: 0.5, background: 'var(--border-hairline)', margin: '0 16px' }} />
              ) : null;
              if (children.length === 0) {
                return (
                  <div key={reply.id}>
                    {renderReplyBlock(reply, false, false)}
                    {divider}
                  </div>
                );
              }
              return (
                <div key={reply.id}>
                  <div style={{ padding: '14px 16px 6px' }}>
                    {renderReplyBlock(reply, true, true)}
                    {children.map((child, idx) => (
                      <div key={child.id}>
                        {renderReplyBlock(child, idx < children.length - 1, true)}
                        {(child.replies?.length ?? 0) > 0 && (
                          <button
                            type="button"
                            onClick={() => { setFocusedReplyId(child.id); setReplyTarget(null); }}
                            style={{ marginLeft: 50, marginBottom: 4, fontSize: 12.5, fontWeight: 600, color: 'var(--brand)' }}
                          >
                            View {totalRepliesCount(child.replies!)} more replies
                          </button>
                        )}
                      </div>
                    ))}
                  </div>
                  {divider}
                </div>
              );
            })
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
          <div style={{ display: 'flex', alignItems: 'center', gap: 9 }}>
            <Avatar
              initials={currentUser.initials}
              color={currentUser.accentColor}
              src={currentUser.avatarUrl}
              shape={currentUser.avatarShape}
              size={34}
            />
            <div style={{ flex: 1, minHeight: 38, borderRadius: 20, background: 'var(--bg-input)', display: 'flex', alignItems: 'center', padding: '0 8px 0 14px', gap: 6 }}>
              <input
                style={{ flex: 1, minWidth: 0, background: 'transparent', border: 'none', outline: 'none', fontSize: 14, color: 'var(--ink-primary)' }}
                placeholder={`Reply to @${replyTarget?.handle || focalAuthor.handle}`}
                value={replyText}
                onChange={(e) => setReplyText(e.target.value)}
                onKeyDown={(e) => e.key === 'Enter' && submitReply()}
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
              onClick={submitReply}
              aria-label="Send reply"
              className={`k-send-circle ${replyText.trim() || replyImage ? 'active' : ''}`}
            >
              <ArrowUp size={16} weight="bold" />
            </button>
          </div>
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
      </div>
    );
  }

  return (
    <div style={{ paddingBottom: 14 }}>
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
          Live ({spaces.length})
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

      {showSpaces && (
        <section className="k-spaces-drawer" aria-label="Live Audio Spaces">
          {spaces.map((sp) => (
            <button key={sp.id} className="k-space-card" onClick={() => onJoinSpace(sp)}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', width: '100%' }}>
                <div style={{ display: 'inline-flex', alignItems: 'center' }}>
                  {sp.speakers.slice(0, 2).map((s, idx) => (
                    <span key={s.name} style={{ marginLeft: idx === 0 ? 0 : -8, border: '1.5px solid var(--bg-subtle)', borderRadius: '50%' }}>
                      <Avatar initials={s.initials} color={s.color} src={s.avatarUrl} size={24} />
                    </span>
                  ))}
                </div>
                <span style={{ fontSize: 11.5, color: 'var(--brand)', fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                  <span className="live-dot" style={{ width: 6, height: 6 }} />
                  {sp.listeners}
                </span>
              </div>
              <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)' }}>{sp.title}</strong>
              <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{sp.campus} · {sp.topic}</span>
            </button>
          ))}
        </section>
      )}

      {/* Airy Kruz Matte Post Cards */}
      {filteredPosts.length === 0 ? (
        <div style={{ padding: '48px 24px', textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 8 }}>
          <strong style={{ fontSize: 16, color: 'var(--ink-primary)' }}>No posts yet</strong>
          <span style={{ fontSize: 13.5, color: 'var(--ink-muted)', maxWidth: 260 }}>
            Be the first to share something with your crowd on Kruz.
          </span>
        </div>
      ) : filteredPosts.map((post) => {
        const replyCount = totalRepliesCount(post.replies);
        const maxVotes = post.poll ? Math.max(...post.poll.options.map((o) => o.votes), 0) : 0;

        return (
          <article key={post.id} className="k-card" onClick={() => onOpenPost(post.id)}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 11, marginBottom: 8 }}>
              <button
                onClick={(e) => { e.stopPropagation(); onOpenProfile(post.author); }}
                aria-label={`View ${post.author.name}'s profile`}
              >
                <Avatar
                  initials={post.author.initials}
                  color={post.author.accentColor}
                  src={post.author.avatarUrl}
                  shape={post.author.avatarShape}
                  size={38}
                />
              </button>
              <button
                onClick={(e) => { e.stopPropagation(); onOpenProfile(post.author); }}
                style={{ textAlign: 'left', minWidth: 0, flex: 1 }}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                  <span className="t-author" style={{ fontSize: 14.5 }}>{post.author.name}</span>
                  {post.author.verified && <VerifiedSeal size={13.5} />}
                  {post.author.affiliatedOrg && <AffiliateBadge orgName={post.author.affiliatedOrg} avatarUrl={post.author.affiliatedOrgAvatarUrl} size={14} />}
                </div>
                <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>
                  @{post.author.handle} · {post.timeAgo}
                </div>
              </button>
              <KruzMoreMenu items={buildPostMenuItems(post)} iconSize={19} ariaLabel="Post options" />
            </div>

            <p className="t-body">
              <RichText text={post.body} onHashtagClick={(t) => onToast(`#${t}`)} onUrlClick={onOpenUrl} />
            </p>

            {post.mediaItems?.length ? (
              <div style={{ marginTop: 6 }}>
                <MediaGrid
                  media={post.mediaItems}
                  maxHeight={236}
                  onOpenMedia={(items, idx) =>
                    onOpenMedia?.(items, idx, {
                      postId: post.id,
                      authorName: post.author.name,
                      authorHandle: post.author.handle,
                      caption: post.body,
                      likes: post.likes,
                      reposts: post.reposts,
                      replies: totalRepliesCount(post.replies),
                      liked: Boolean(post.liked),
                      reposted: Boolean(post.reposted),
                      bookmarked: Boolean(post.bookmarked),
                    })
                  }
                />
              </div>
            ) : post.imageUrl ? (
              <div className="x-media-frame">
                <img src={post.imageUrl} alt={post.imageAlt || ''} loading="lazy" />
              </div>
            ) : null}

            {!post.imageUrl && !post.mediaItems?.length && post.poll && (
              <div className="x-poll" onClick={(e) => e.stopPropagation()}>
                {post.poll.options.map((opt) => {
                  const voted = Boolean(post.poll!.userVotedId);
                  const isChoice = post.poll!.userVotedId === opt.id;
                  const pct = post.poll!.totalVotes ? Math.round((opt.votes / post.poll!.totalVotes) * 100) : 0;
                  const isWinner = voted && opt.votes === maxVotes;
                  return (
                    <button
                      key={opt.id}
                      className={`x-poll-row ${voted ? 'voted' : ''} ${isWinner ? 'winner' : ''}`}
                      onClick={() => onVotePoll(post.id, opt.id)}
                    >
                      {voted && <div className="x-poll-bar" style={{ width: `${pct}%` }} />}
                      <span>
                        {opt.label}
                        {isChoice && <CheckCircle size={15} weight="fill" color="var(--brand)" />}
                      </span>
                      {voted && (
                        <span style={{ fontWeight: 700, color: isWinner ? 'var(--ink-primary)' : 'var(--ink-muted)' }}>
                          {pct}%
                        </span>
                      )}
                    </button>
                  );
                })}
                <span style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2 }}>
                  {post.poll.totalVotes.toLocaleString()} votes · {post.poll.endsIn}
                </span>
              </div>
            )}

            {post.quotedPost && renderQuotedCard(post.quotedPost)}

            {(() => {
              const selfParts = post.replies.filter((r) => r.author.handle === post.author.handle).length;
              return selfParts > 0 ? (
                <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginTop: 10 }}>
                  <span style={{ width: 2, height: 14, borderRadius: 99, background: 'var(--brand)' }} />
                  <span style={{ fontSize: 12.5, fontWeight: 600, color: 'var(--brand)' }}>
                    Show this thread · {selfParts + 1} posts
                  </span>
                </div>
              ) : null;
            })()}

            {/* Minimal 4-action spacious footer row */}
            <div className="k-card-footer" onClick={(e) => e.stopPropagation()}>
              <div className="k-footer-left">
                <button className="x-action" onClick={() => onOpenPost(post.id)} aria-label="Reply">
                  <ReplyGlyph size={18} />
                  {replyCount > 0 && <span>{replyCount}</span>}
                </button>
                <button
                  className={`x-action ${post.liked ? 'liked' : ''}`}
                  onClick={() => onToggleLike(post.id)}
                  aria-label="Like"
                >
                  <HeartGlyph active={post.liked} size={18} color="var(--brand)" />
                  <span>{fmt(post.likes)}</span>
                </button>
                <button
                  className={`x-action ${post.reposted ? 'reposted' : ''}`}
                  onClick={() => (onOpenRepostMenu ? onOpenRepostMenu(post) : onToggleRepost(post.id))}
                  aria-label="Repost"
                >
                  <RepostGlyph active={post.reposted} size={18} />
                  <span>{fmt(post.reposts)}</span>
                </button>
              </div>
              <div className="k-footer-right">
                {onOpenPostMarket && (
                  <button
                    type="button"
                    className="k-kz-pill"
                    onClick={() => onOpenPostMarket(post)}
                    aria-label="Open KZ post market"
                  >
                    <KzCoinMark size={11} />
                    KZ
                  </button>
                )}
                <button
                  className={`x-action ${post.bookmarked ? 'bookmarked' : ''}`}
                  onClick={() => onToggleBookmark(post.id)}
                  aria-label="Bookmark"
                >
                  <BookmarkGlyph active={post.bookmarked} size={17} />
                </button>
                <button className="x-action" onClick={() => onOpenShareSheet?.(post)} aria-label="Share">
                  <ShareUpGlyph size={17} />
                </button>
              </div>
            </div>
          </article>
        );
      })}
    </div>
  );
}
