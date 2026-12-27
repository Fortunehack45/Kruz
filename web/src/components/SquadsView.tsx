import { useState } from 'react';
import {
  ArrowLeft,
  ArrowUp,
  At,
  Bell,
  BookmarkSimple,
  CaretDown,
  ChatCircle,
  Check,
  Clock,
  EyeSlash,
  Flag,
  Flame,
  MagnifyingGlass,
  Minus,
  Plus,
  Repeat,
  ShareFat,
  Sparkle,
  Trash,
  TrendUp,
  X,
} from '@phosphor-icons/react';
import type { CommunityItem, PostMediaItem, SquadComment, SquadPost } from '../types';
import { EntityEditorPage, type EntityEditorResult } from './EntityEditorPage';
import { communityShareUrl, nativeShareUrl } from '../services/shareLinks';
import { KzCoinMark, VoteDownGlyph, VoteUpGlyph } from './Icons';
import { KruzMoreMenu } from './KruzMoreMenu';
import { MediaGrid } from './MediaGrid';
import { activeMentionQuery, insertMentionHandle, MentionSuggestions, RichText } from './RichText';

const SORT_MODES = ['Best', 'Top', 'New', 'Controversial'] as const;
type CommentSort = (typeof SORT_MODES)[number];

const KNOWN_AUTHOR_AVATARS: Record<string, string> = {};

function squadAvatarFor(author: string, anonymousMask?: boolean): string | undefined {
  if (anonymousMask) return undefined;
  return KNOWN_AUTHOR_AVATARS[author.toLowerCase()];
}

const FEED_SORT_OPTIONS = [
  { id: 'hot' as const, label: 'Hot', desc: 'Trending now', icon: Flame },
  { id: 'new' as const, label: 'New', desc: 'Latest threads', icon: Clock },
  { id: 'top' as const, label: 'Top', desc: 'Most upvoted', icon: TrendUp },
  { id: 'rising' as const, label: 'Rising', desc: 'Fastest activity', icon: Sparkle },
];

interface SquadsViewProps {
  posts: SquadPost[];
  communities?: CommunityItem[];
  currentUserHandle?: string;
  showSearch: boolean;
  openPostId: string | null;
  onOpenPost: (postId: string | null) => void;
  onVote: (postId: string, direction: 1 | -1) => void;
  onToggleJoin: (postId: string) => void;
  onAddComment: (postId: string, body: string, anonymousMask: boolean, parentCommentId?: string) => void;
  onToggleBookmarkSquad?: (postId: string) => void;
  onDeletePost?: (postId: string) => void;
  onOpenPostMarket?: (post: SquadPost) => void;
  onOpenRepostMenu?: (post: SquadPost) => void;
  onOpenShareSheet?: (post: SquadPost) => void;
  onOpenMedia?: (items: PostMediaItem[], initialIndex: number, meta: { authorName: string; authorHandle: string; caption: string }) => void;
  onOpenUrl?: (url: string) => void;
  onUncrosspost?: (post: SquadPost) => void;
  onCreateCommunity?: (res: EntityEditorResult) => void;
  onUpdateCommunity?: (slug: string, res: EntityEditorResult) => void;
  onToggleJoinCommunity?: (slug: string) => void;
  onToast: (msg: string) => void;
}

function countTree(c: SquadComment): number {
  return 1 + (c.children ? c.children.reduce((s, ch) => s + countTree(ch), 0) : 0);
}

function CommentNode({
  comment,
  depth = 0,
  votes,
  onVoteComment,
  onReply,
  onToast,
}: {
  comment: SquadComment;
  depth?: number;
  votes: Record<string, 1 | -1 | 0>;
  onVoteComment: (id: string, dir: 1 | -1) => void;
  onReply: (comment: SquadComment) => void;
  onToast: (msg: string) => void;
}) {
  const [collapsed, setCollapsed] = useState(false);
  const curVote = votes[comment.id] ?? comment.userVote ?? 0;
  const displayScore = comment.score + curVote - (comment.userVote ?? 0);
  const hasChildren = Boolean(comment.children?.length);
  const drawRail = hasChildren && depth < 4;
  const avatarSrc = squadAvatarFor(comment.author, comment.anonymousMask);
  const railColor = comment.isOp ? 'rgba(255, 90, 54, 0.42)' : depth === 0 ? 'var(--border-strong)' : 'var(--border-hairline)';

  if (collapsed) {
    return (
      <div className={depth === 0 ? 'r-comment-block' : 'r-comment-nested'}>
        <button className="r-collapsed-card" onClick={() => setCollapsed(false)}>
          <Plus size={11} weight="bold" color="var(--brand)" style={{ flexShrink: 0 }} />
          <span
            style={{
              width: 20,
              height: 20,
              borderRadius: '50%',
              background: comment.anonymousMask ? 'var(--bg-card)' : '#2C2C32',
              border: comment.anonymousMask ? '1px solid var(--border-hairline)' : 'none',
              color: '#FFFFFF',
              fontSize: 8.5,
              fontWeight: 700,
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
              overflow: 'hidden',
              flexShrink: 0,
            }}
          >
            {comment.anonymousMask ? <EyeSlash size={11} weight="bold" color="var(--ink-secondary)" /> : avatarSrc ? <img src={avatarSrc} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} /> : comment.author.slice(0, 2).toUpperCase()}
          </span>
          <strong style={{ color: 'var(--ink-primary)', fontSize: 12.5 }}>{comment.author}</strong>
          {comment.isOp && <span className="k-op-pill">OP</span>}
          <span style={{ color: 'var(--ink-muted)', fontSize: 11.5 }}>· {comment.timeAgo}</span>
          <span className="k-count-pill" style={{ marginLeft: 'auto' }}>+{countTree(comment)}</span>
        </button>
      </div>
    );
  }

  return (
    <div className={depth === 0 ? 'r-comment-block' : 'r-comment-nested'}>
      <button
        onClick={() => setCollapsed(true)}
        style={{ display: 'flex', alignItems: 'center', gap: 8, textAlign: 'left', width: '100%' }}
        aria-label={`Collapse comment by ${comment.author}`}
      >
        <span
          style={{
            width: 24,
            height: 24,
            borderRadius: '50%',
            background: comment.anonymousMask ? 'var(--bg-card)' : '#2C2C32',
            border: comment.anonymousMask ? '1px solid var(--border-hairline)' : 'none',
            color: '#FFFFFF',
            fontSize: 9.5,
            fontWeight: 700,
            display: 'inline-flex',
            alignItems: 'center',
            justifyContent: 'center',
            overflow: 'hidden',
            flexShrink: 0,
          }}
        >
          {comment.anonymousMask ? <EyeSlash size={13} weight="bold" color="var(--ink-primary)" /> : avatarSrc ? <img src={avatarSrc} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} /> : comment.author.slice(0, 2).toUpperCase()}
        </span>
        <strong style={{ fontSize: 13, color: 'var(--ink-primary)' }}>{comment.author}</strong>
        {comment.isOp && <span className="k-op-pill">OP</span>}
        <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>· {comment.timeAgo}</span>
      </button>

      {drawRail ? (
        <div style={{ display: 'grid', gridTemplateColumns: '24px 1fr', columnGap: 8, marginTop: 5 }}>
          <button
            type="button"
            onClick={() => setCollapsed(true)}
            aria-label="Collapse branch"
            style={{ display: 'flex', justifyContent: 'center', padding: 0, cursor: 'pointer' }}
          >
            <span style={{ width: 1.5, height: '100%', borderRadius: 99, background: railColor }} />
          </button>
          <div style={{ minWidth: 0 }}>
            <div style={{ fontSize: 14, color: 'var(--ink-primary)', lineHeight: 1.46 }}>
              <RichText text={comment.body} onHashtagClick={(t) => onToast(`#${t}`)} />
            </div>
            <div className="k-comment-actions-left">
              <div className={`r-comment-vote ${curVote === 1 ? 'up' : curVote === -1 ? 'down' : ''}`}>
                <button type="button" onClick={() => onVoteComment(comment.id, 1)} aria-label="Upvote comment">
                  <VoteUpGlyph size={15} active={curVote === 1} />
                </button>
                <span style={{ fontWeight: 700 }}>{displayScore}</span>
                <button type="button" onClick={() => onVoteComment(comment.id, -1)} aria-label="Downvote comment">
                  <VoteDownGlyph size={15} active={curVote === -1} />
                </button>
              </div>
              <button
                type="button"
                style={{ display: 'inline-flex', alignItems: 'center', gap: 4, color: 'var(--ink-secondary)', fontWeight: 600, fontSize: 12.5 }}
                onClick={() => onReply(comment)}
              >
                <ChatCircle size={14.5} />
                Reply
              </button>
              <button
                type="button"
                style={{ display: 'inline-flex', alignItems: 'center', gap: 3, color: 'var(--ink-muted)', fontWeight: 500, fontSize: 11.5 }}
                onClick={() => setCollapsed(true)}
              >
                <Minus size={11} weight="bold" />
                Hide
              </button>
            </div>
            {comment.children?.map((child) => (
              <CommentNode
                key={child.id}
                comment={child}
                depth={depth + 1}
                votes={votes}
                onVoteComment={onVoteComment}
                onReply={onReply}
                onToast={onToast}
              />
            ))}
          </div>
        </div>
      ) : (
        /* Leaf comment: zero dangling vertical rail */
        <div style={{ paddingLeft: 32, marginTop: 5 }}>
          <div style={{ fontSize: 14, color: 'var(--ink-primary)', lineHeight: 1.46 }}>
            <RichText text={comment.body} onHashtagClick={(t) => onToast(`#${t}`)} />
          </div>
          <div className="k-comment-actions-left">
            <div className={`r-comment-vote ${curVote === 1 ? 'up' : curVote === -1 ? 'down' : ''}`}>
              <button type="button" onClick={() => onVoteComment(comment.id, 1)} aria-label="Upvote comment">
                <VoteUpGlyph size={15} active={curVote === 1} />
              </button>
              <span style={{ fontWeight: 700 }}>{displayScore}</span>
              <button type="button" onClick={() => onVoteComment(comment.id, -1)} aria-label="Downvote comment">
                <VoteDownGlyph size={15} active={curVote === -1} />
              </button>
            </div>
            <button
              type="button"
              style={{ display: 'inline-flex', alignItems: 'center', gap: 4, color: 'var(--ink-secondary)', fontWeight: 600, fontSize: 12.5 }}
              onClick={() => onReply(comment)}
            >
              <ChatCircle size={14.5} />
              Reply
            </button>
          </div>
          {comment.children?.map((child) => (
            <CommentNode
              key={child.id}
              comment={child}
              depth={depth + 1}
              votes={votes}
              onVoteComment={onVoteComment}
              onReply={onReply}
              onToast={onToast}
            />
          ))}
        </div>
      )}
    </div>
  );
}

export function SquadsView({
  posts,
  communities = [],
  currentUserHandle = '',
  showSearch,
  openPostId,
  onOpenPost,
  onVote,
  onToggleJoin,
  onAddComment,
  onToggleBookmarkSquad,
  onDeletePost,
  onOpenPostMarket,
  onOpenRepostMenu,
  onOpenShareSheet,
  onOpenMedia,
  onOpenUrl,
  onUncrosspost,
  onCreateCommunity,
  onUpdateCommunity,
  onToggleJoinCommunity,
  onToast,
}: SquadsViewProps) {
  const [selectedBoard, setSelectedBoard] = useState('Popular');
  const [showCreateCommunity, setShowCreateCommunity] = useState(false);
  const [editingCommunity, setEditingCommunity] = useState<CommunityItem | null>(null);
  const [showRulesExpanded, setShowRulesExpanded] = useState(false);
  const boards = ['Popular', ...Array.from(new Set([...communities.map((c) => c.slug), ...posts.map((p) => p.community)]))];
  const commBySlug = new Map(communities.map((c) => [c.slug, c]));
  const getCommMeta = (slug: string) => {
    const c = commBySlug.get(slug);
    return {
      img: c?.avatarUrl,
      mono: (c?.name || slug.replace(/^k\//, '')).slice(0, 2).toUpperCase(),
      bg: c?.accentColor || '#2C2C32',
    };
  };
  const [sortBy, setSortBy] = useState<'hot' | 'new' | 'top' | 'rising'>('hot');
  const [showFeedSortMenu, setShowFeedSortMenu] = useState(false);
  const [query, setQuery] = useState('');
  const [commentText, setCommentText] = useState('');
  const [useMask, setUseMask] = useState(false);
  const [commentSort, setCommentSort] = useState<CommentSort>('Best');
  const [showSortSheet, setShowSortSheet] = useState(false);
  const [commentVotes, setCommentVotes] = useState<Record<string, 1 | -1 | 0>>({});
  const [replyTarget, setReplyTarget] = useState<SquadComment | null>(null);
  const [hiddenIds, setHiddenIds] = useState<string[]>([]);
  const [mutedCommunities, setMutedCommunities] = useState<string[]>([]);
  const [threadScrolled, setThreadScrolled] = useState(false);

  const buildSquadMenuItems = (post: SquadPost) => [
    ...(post.crosspostedTo || post.crosspostSourceId
      ? [
          {
            label: post.crosspostedTo ? `Uncrosspost from ${post.crosspostedTo}` : 'Uncrosspost',
            icon: <Repeat size={17} weight="bold" />,
            destructive: true,
            onClick: () => {
              onUncrosspost?.(post);
              if (post.crosspostSourceId && openPostId === post.id) onOpenPost(null);
            },
          },
        ]
      : []),
    ...(currentUserHandle && post.author.toLowerCase() === currentUserHandle.toLowerCase() && onDeletePost
      ? [
          {
            label: 'Delete post',
            icon: <Trash size={17} />,
            destructive: true,
            onClick: () => {
              onDeletePost(post.id);
              if (openPostId === post.id) onOpenPost(null);
            },
          },
        ]
      : []),
    {
      label: post.bookmarked ? 'Unsave post' : 'Save post',
      icon: <BookmarkSimple size={17} weight={post.bookmarked ? 'fill' : 'regular'} />,
      onClick: () => onToggleBookmarkSquad?.(post.id),
    },
    {
      label: 'Hide post',
      icon: <EyeSlash size={17} />,
      onClick: () => {
        setHiddenIds((prev) => [...prev, post.id]);
        if (openPostId === post.id) onOpenPost(null);
        onToast('Post hidden');
      },
    },
    {
      label: `Mute ${post.community}`,
      icon: <Bell size={17} />,
      onClick: () => {
        setMutedCommunities((prev) => (prev.includes(post.community) ? prev : [...prev, post.community]));
        if (openPostId === post.id) onOpenPost(null);
        onToast(`Muted ${post.community}`);
      },
    },
    { label: 'Report post', icon: <Flag size={17} weight="fill" />, destructive: true, onClick: () => onToast('Report submitted') },
  ];

  const visible = posts
    .filter((p) => {
      if (hiddenIds.includes(p.id) || mutedCommunities.includes(p.community)) return false;
      const boardOk = selectedBoard === 'Popular' || p.community === selectedBoard;
      const qOk =
        !query.trim() ||
        p.title.toLowerCase().includes(query.toLowerCase()) ||
        p.community.toLowerCase().includes(query.toLowerCase());
      return boardOk && qOk;
    })
    .slice()
    .sort((a, b) => {
      const aNow = a.timeAgo === 'now' ? 1 : 0;
      const bNow = b.timeAgo === 'now' ? 1 : 0;
      if (sortBy === 'top') return b.score - a.score;
      if (sortBy === 'new') {
        if (aNow !== bNow) return bNow - aNow;
        return a.id < b.id ? 1 : -1;
      }
      if (sortBy === 'rising') {
        return (bNow * 10000 + ((b.replyCount ?? b.comments.length) + (b.reposts ?? 0)) * 2 + b.score / 4) -
          (aNow * 10000 + ((a.replyCount ?? a.comments.length) + (a.reposts ?? 0)) * 2 + a.score / 4);
      }
      return (bNow * 10000 + b.score + (b.replyCount ?? b.comments.length) * 10) -
        (aNow * 10000 + a.score + (a.replyCount ?? a.comments.length) * 10);
    });

  const activePost = posts.find((p) => p.id === openPostId) || null;

  const submitComment = () => {
    if (!activePost || !commentText.trim()) return;
    onAddComment(activePost.id, commentText.trim(), useMask, replyTarget?.id);
    setCommentText('');
    setReplyTarget(null);
  };

  const handleVoteComment = (id: string, dir: 1 | -1) => {
    setCommentVotes((prev) => ({ ...prev, [id]: prev[id] === dir ? 0 : dir }));
  };

  if (showCreateCommunity || editingCommunity) {
    const editing = editingCommunity;
    return (
      <EntityEditorPage
        modeTitle={editing ? 'Edit community' : 'Create community'}
        ctaLabel={editing ? 'Save' : 'Create'}
        isCommunity
        isEdit={Boolean(editing)}
        initialName={editing?.name}
        initialSlug={editing?.slug}
        initialDescription={editing?.description}
        initialRules={editing?.rules}
        initialAvatarUrl={editing?.avatarUrl}
        initialBannerUrl={editing?.bannerUrl}
        initialToggleValue={editing?.isPrivate}
        toggleLabel="Private community"
        toggleSubtitle="Only approved members can post"
        onCancel={() => { setShowCreateCommunity(false); setEditingCommunity(null); }}
        onSubmit={(res) => {
          if (editing) {
            onUpdateCommunity?.(editing.slug, res);
            setEditingCommunity(null);
          } else {
            onCreateCommunity?.(res);
            setSelectedBoard(res.slug);
            setShowCreateCommunity(false);
          }
        }}
      />
    );
  }

  // Full-Screen Reddit-Style Post Detail & Collapsible Comment Tree Page
  if (activePost) {
    const voteClass = activePost.userVote === 1 ? 'up' : activePost.userVote === -1 ? 'down' : '';
    const totalCount = (activePost.replyCount ?? 0) + activePost.comments.reduce((s, c) => s + countTree(c), 0);
    const meta = getCommMeta(activePost.community);

    const sortedComments = activePost.comments.slice().sort((a, b) => {
      if (commentSort === 'Top') return b.score - a.score;
      if (commentSort === 'New') return a.id < b.id ? 1 : -1;
      if (commentSort === 'Controversial') return Math.abs(a.score - b.score) * 0.1;
      return b.score + countTree(b) * 15 - (a.score + countTree(a) * 15);
    });

    const isAnonFlair = Boolean(activePost.anonymousMask) || activePost.flair.toLowerCase() === 'anonymous';
    const opAvatarSrc = squadAvatarFor(activePost.author, activePost.anonymousMask);
    const sqMentionQuery = activeMentionQuery(commentText);

    return (
      <div className="thread-page" style={{ background: 'var(--bg-canvas)' }}>
        <header
          className="thread-header"
          style={{
            height: 'calc(54px + var(--safe-top))',
            padding: 'var(--safe-top) 14px 0',
            background: 'var(--bg-canvas)',
            borderBottom: threadScrolled ? '0.5px solid var(--border-hairline)' : 'none',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
            <button
              className="top-circle-btn"
              onClick={() => { onOpenPost(null); setReplyTarget(null); setThreadScrolled(false); }}
              aria-label="Back to squads"
            >
              <ArrowLeft size={18} weight="bold" />
            </button>
            <span className="r-comm-avatar" style={{ width: 28, height: 28, background: meta?.bg || activePost.communityColor }}>
              {meta?.img ? <img src={meta.img} alt="" /> : (meta?.mono || 'k/')}
            </span>
            <div style={{ display: 'flex', flexDirection: 'column', minWidth: 0 }}>
              <strong style={{ fontSize: 15, lineHeight: '17px', fontWeight: 700, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                {activePost.community}
              </strong>
              <span style={{ fontSize: 11.5, lineHeight: '13px', color: 'var(--ink-muted)' }}>{activePost.campus} · Squad</span>
            </div>
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <button
              className={`r-join-btn ${activePost.joined ? 'joined' : ''}`}
              onClick={() => onToggleJoin(activePost.id)}
            >
              {activePost.joined ? 'Joined' : 'Join'}
            </button>
            <KruzMoreMenu items={buildSquadMenuItems(activePost)} iconSize={20} ariaLabel="Post options" />
          </div>
        </header>

        <div
          className="thread-scroll"
          onScroll={(e) => setThreadScrolled((e.currentTarget.scrollTop || 0) > 6)}
          style={{ paddingBottom: 24 }}
        >
          {/* OP Anchor — Kruz Breathe 20px matte editorial card */}
          <article className="k-thread-focal-card" style={{ padding: 16 }}>
            {activePost.crosspostOriginCommunity && (
              <button
                type="button"
                onClick={() => {
                  if (activePost.crosspostSourceId && posts.some((x) => x.id === activePost.crosspostSourceId)) {
                    onOpenPost(activePost.crosspostSourceId);
                  }
                }}
                style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 12, color: 'var(--ink-muted)', marginBottom: 4, textAlign: 'left' }}
              >
                <Repeat size={13} />
                Crossposted from {activePost.crosspostOriginCommunity} · u/{activePost.crosspostOriginAuthor || activePost.author}
              </button>
            )}
            {activePost.crosspostedTo && (
              <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 12.5, color: 'var(--ink-muted)', marginBottom: 4 }}>
                <Repeat size={13} />
                <span>Crossposted to {activePost.crosspostedTo}</span>
                <button
                  type="button"
                  onClick={() => onUncrosspost?.(activePost)}
                  style={{ color: 'var(--brand)', fontWeight: 700, fontSize: 12.5 }}
                >
                  Undo
                </button>
              </div>
            )}
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
                <span
                  style={{
                    width: 24,
                    height: 24,
                    borderRadius: '50%',
                    background: activePost.anonymousMask ? 'var(--bg-card)' : '#2C2C32',
                    border: activePost.anonymousMask ? '1px solid var(--border-hairline)' : 'none',
                    color: '#fff',
                    fontSize: 9.5,
                    fontWeight: 700,
                    display: 'inline-flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    overflow: 'hidden',
                    flexShrink: 0,
                  }}
                >
                  {activePost.anonymousMask ? <EyeSlash size={13} weight="bold" color="var(--ink-primary)" /> : opAvatarSrc ? <img src={opAvatarSrc} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} /> : activePost.author.slice(0, 2).toUpperCase()}
                </span>
                <strong style={{ fontSize: 13, fontWeight: 600, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                  u/{activePost.author}
                </strong>
                <span style={{ fontSize: 12, color: 'var(--ink-muted)', flexShrink: 0 }}>· {activePost.timeAgo}</span>
              </div>
              <span
                className="r-flair-pill"
                style={isAnonFlair ? { background: 'rgba(255, 90, 54, 0.14)', color: 'var(--brand)' } : undefined}
              >
                {activePost.flair}
              </span>
            </div>
            <h1 style={{ margin: 0, fontSize: 19, fontWeight: 700, lineHeight: 1.3, letterSpacing: '-0.02em' }}>
              {activePost.title}
            </h1>
            <p style={{ margin: 0, fontSize: 14.5, lineHeight: 1.48, color: 'var(--ink-secondary)' }}>
              <RichText text={activePost.body} onHashtagClick={(t) => onToast(`#${t}`)} onUrlClick={onOpenUrl} />
            </p>
            {activePost.mediaItems?.length ? (
              <div style={{ margin: '2px 0 0' }}>
                <MediaGrid
                  media={activePost.mediaItems}
                  maxHeight={240}
                  onOpenMedia={(items, idx) =>
                    onOpenMedia?.(items, idx, { authorName: activePost.community, authorHandle: activePost.author, caption: activePost.title })
                  }
                />
              </div>
            ) : activePost.imageUrl ? (
              <div
                className="x-media-frame"
                style={{ margin: '2px 0 0', cursor: 'pointer' }}
                onClick={(e) => {
                  e.stopPropagation();
                  onOpenMedia?.([{ url: activePost.imageUrl!, type: 'image' }], 0, { authorName: activePost.community, authorHandle: activePost.author, caption: activePost.title });
                }}
              >
                <img src={activePost.imageUrl} alt="" />
              </div>
            ) : null}
            <div className="r-actions" style={{ marginTop: 4 }}>
              <div className={`r-vote-pill ${voteClass}`} style={{ height: 34 }}>
                <button className="r-vote-btn" onClick={() => onVote(activePost.id, 1)} aria-label="Upvote">
                  <VoteUpGlyph size={16} active={activePost.userVote === 1} />
                </button>
                <span style={{ fontSize: 12.5, fontWeight: 700, padding: '0 2px' }}>{activePost.score}</span>
                <button className="r-vote-btn" onClick={() => onVote(activePost.id, -1)} aria-label="Downvote">
                  <VoteDownGlyph size={16} active={activePost.userVote === -1} />
                </button>
              </div>
              <button className="r-pill" style={{ height: 34 }} onClick={() => setReplyTarget(null)}>
                <ChatCircle size={15} />
                {totalCount}
              </button>
              <button
                type="button"
                className="r-pill"
                onClick={() => onOpenRepostMenu?.(activePost)}
                style={{
                  height: 34,
                  gap: 4,
                  background: activePost.reposted ? 'rgba(16,185,129,0.14)' : undefined,
                  color: activePost.reposted ? 'var(--emerald)' : undefined,
                }}
                aria-label="Repost or quote"
              >
                <Repeat size={14.5} weight={activePost.reposted ? 'bold' : 'regular'} />
                {activePost.reposts ?? 0}
              </button>
              {onOpenPostMarket && (
                <button
                  type="button"
                  className="r-pill"
                  onClick={() => onOpenPostMarket(activePost)}
                  style={{ height: 34, gap: 5 }}
                  aria-label="Open KZ post market"
                >
                  <KzCoinMark size={13} />
                  KZ
                </button>
              )}
              <button className="r-pill" style={{ height: 34, marginLeft: 'auto' }} onClick={() => onOpenShareSheet?.(activePost)} aria-label="Share">
                <ShareFat size={15} />
              </button>
            </div>
          </article>

          {/* Calm Discussion Header with Segmented Pill Sort */}
          <div className="k-thread-sort-row">
            <div style={{ display: 'inline-flex', alignItems: 'center', gap: 7 }}>
              <strong style={{ fontSize: 14.5, fontWeight: 800, color: 'var(--ink-primary)' }}>Comments</strong>
              <span className="k-count-pill">{totalCount}</span>
            </div>
            <div className="k-seg-sort">
              {(['Best', 'Top', 'New'] as const).map((m) => (
                <button
                  key={m}
                  type="button"
                  className={`k-seg-sort-btn ${commentSort === m ? 'active' : ''}`}
                  onClick={() => setCommentSort(m)}
                >
                  {m}
                </button>
              ))}
            </div>
          </div>

          {/* Collapsible Nested Tree */}
          <div style={{ paddingBottom: 20 }}>
            {sortedComments.length === 0 ? (
              <div style={{ padding: 36, textAlign: 'center', fontSize: 14, color: 'var(--ink-muted)' }}>
                No comments yet. Start the thread.
              </div>
            ) : (
              sortedComments.map((c, idx) => (
                <div key={c.id} style={{ padding: '4px 0' }}>
                  <CommentNode
                    comment={c}
                    depth={0}
                    votes={commentVotes}
                    onVoteComment={handleVoteComment}
                    onReply={(target) => setReplyTarget(target)}
                    onToast={onToast}
                  />
                  {idx < sortedComments.length - 1 && (
                    <div style={{ height: 0.5, background: 'var(--border-hairline)', margin: '0 16px' }} />
                  )}
                </div>
              ))
            )}
          </div>
        </div>

        {/* Sticky Reddit Bottom Comment Input + @mentions + Anonymous indicator */}
        {sqMentionQuery !== null && (
          <MentionSuggestions
            query={sqMentionQuery}
            onSelect={(handle) => setCommentText((prev) => insertMentionHandle(prev, handle))}
          />
        )}
        <div className="thread-footer">
          {useMask && (
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12, padding: '0 4px' }}>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, color: 'var(--brand)', fontWeight: 600 }}>
                <EyeSlash size={13} weight="fill" />
                Commenting anonymously
              </span>
              <button type="button" style={{ color: 'var(--ink-muted)', fontSize: 12 }} onClick={() => setUseMask(false)}>
                Turn off
              </button>
            </div>
          )}
          {replyTarget && (
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12, color: 'var(--ink-muted)', padding: '0 4px' }}>
              <span>Replying to <strong style={{ color: 'var(--brand)', fontWeight: 600 }}>u/{replyTarget.author}</strong></span>
              <button onClick={() => setReplyTarget(null)} aria-label="Cancel reply" style={{ color: 'var(--ink-muted)' }}>
                <X size={13} weight="bold" />
              </button>
            </div>
          )}
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <button
              className="icon-btn"
              style={{
                width: 36,
                height: 36,
                borderRadius: '50%',
                background: useMask ? 'rgba(255, 90, 54, 0.16)' : 'var(--bg-card)',
                color: useMask ? 'var(--brand)' : 'var(--ink-secondary)',
                border: useMask ? '1px solid rgba(255, 90, 54, 0.45)' : 'none',
              }}
              onClick={() => setUseMask((v) => !v)}
              aria-label="Toggle anonymous mode"
              title={useMask ? 'Anonymous ON' : 'Anonymous OFF'}
            >
              <EyeSlash size={17} weight={useMask ? 'fill' : 'regular'} />
            </button>
            <div style={{ flex: 1, minHeight: 38, borderRadius: 22, background: 'var(--bg-card)', display: 'flex', alignItems: 'center', padding: '0 10px 0 14px', gap: 6 }}>
              <input
                style={{ flex: 1, minWidth: 0, background: 'transparent', border: 'none', outline: 'none', fontSize: 14, color: 'var(--ink-primary)' }}
                placeholder={useMask ? 'Add anonymous comment...' : 'Add a comment...'}
                value={commentText}
                onChange={(e) => setCommentText(e.target.value)}
                onKeyDown={(e) => e.key === 'Enter' && submitComment()}
              />
              <button
                type="button"
                onClick={() => setCommentText((prev) => `${prev}${prev && !prev.endsWith(' ') ? ' ' : ''}@`)}
                aria-label="Mention someone"
                style={{ color: 'var(--ink-secondary)', display: 'inline-flex' }}
              >
                <At size={17} />
              </button>
            </div>
            <button
              type="button"
              disabled={!commentText.trim()}
              onClick={submitComment}
              className={`k-send-circle ${commentText.trim() ? 'active' : ''}`}
              aria-label="Post comment"
            >
              <ArrowUp size={16} weight="bold" />
            </button>
          </div>
        </div>

        {showSortSheet && (
          <div className="sheet-backdrop" onClick={() => setShowSortSheet(false)}>
            <div className="sheet-panel" onClick={(e) => e.stopPropagation()}>
              <div className="sheet-handle" />
              <div className="sheet-header">
                <span className="sheet-title">Sort comments by</span>
                <button className="icon-btn" onClick={() => setShowSortSheet(false)}><X size={19} /></button>
              </div>
              <div className="sheet-body" style={{ gap: 6 }}>
                {SORT_MODES.map((m) => (
                  <button
                    key={m}
                    className={commentSort === m ? 'btn-primary' : 'btn-outline'}
                    style={{ justifyContent: 'flex-start', padding: '11px 16px' }}
                    onClick={() => { setCommentSort(m); setShowSortSheet(false); }}
                  >
                    {m}
                  </button>
                ))}
              </div>
            </div>
          </div>
        )}
      </div>
    );
  }

  return (
    <div className="r-shell">
      {showSearch && (
        <div className="chat-search-wrap" style={{ paddingTop: 8, paddingBottom: 2 }}>
          <div className="search-pill" style={{ background: 'var(--bg-card)', border: '1px solid var(--border-hairline)', height: 42 }}>
            <MagnifyingGlass size={16} />
            <input placeholder="Search communities..." value={query} onChange={(e) => setQuery(e.target.value)} />
            {query && (
              <button type="button" onClick={() => setQuery('')} aria-label="Clear search" style={{ color: 'var(--ink-muted)', display: 'inline-flex' }}>
                <X size={13} weight="bold" />
              </button>
            )}
          </div>
        </div>
      )}

      {/* Single authentic Reddit horizontal pill strip: Hot ▾ built-in dropdown + community pills */}
      <div style={{ position: 'relative' }}>
        <div className="r-filter-bar">
          <button
            className="r-chip"
            onClick={() => setShowFeedSortMenu((v) => !v)}
            style={{
              textTransform: 'capitalize',
              border: showFeedSortMenu ? '1px solid var(--border-strong)' : '1px solid transparent',
            }}
            aria-label="Change sort order"
            aria-expanded={showFeedSortMenu}
          >
            {sortBy}
            <CaretDown size={12} weight="bold" style={{ transform: showFeedSortMenu ? 'rotate(180deg)' : 'none', transition: 'transform 0.15s ease' }} />
          </button>

          {boards.map((b) => (
            <button
              key={b}
              className={`r-chip ${selectedBoard === b ? 'active' : ''}`}
              onClick={() => setSelectedBoard(b)}
            >
              {b === 'Popular' ? 'All' : b}
            </button>
          ))}
          <button
            type="button"
            className="r-chip"
            style={{ display: 'inline-flex', alignItems: 'center', gap: 4, border: 'none' }}
            onClick={() => setShowCreateCommunity(true)}
          >
            <Plus size={12} weight="bold" color="var(--brand)" /> Create
          </button>
        </div>

        {showFeedSortMenu && (
          <>
            <div style={{ position: 'fixed', inset: 0, zIndex: 44 }} onClick={() => setShowFeedSortMenu(false)} />
            <div
              role="menu"
              style={{
                position: 'absolute',
                top: 50,
                left: 14,
                zIndex: 45,
                minWidth: 186,
                borderRadius: 16,
                background: 'var(--bg-sheet, var(--bg-subtle))',
                border: 'none',
                boxShadow: '0 12px 28px rgba(0,0,0,0.34)',
                padding: '6px',
                display: 'flex',
                flexDirection: 'column',
                gap: 2,
              }}
            >
              {FEED_SORT_OPTIONS.map((opt) => {
                const IconComp = opt.icon;
                const active = sortBy === opt.id;
                return (
                  <button
                    key={opt.id}
                    type="button"
                    role="menuitem"
                    onClick={() => { setSortBy(opt.id); setShowFeedSortMenu(false); }}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      gap: 10,
                      padding: '9px 10px',
                      borderRadius: 11,
                      background: active ? 'var(--bg-card)' : 'transparent',
                      textAlign: 'left',
                    }}
                  >
                    <span style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                      <IconComp size={16} weight={active ? 'fill' : 'regular'} color={active ? 'var(--brand)' : 'var(--ink-secondary)'} />
                      <span style={{ display: 'flex', flexDirection: 'column' }}>
                        <strong style={{ fontSize: 13.5, color: active ? 'var(--brand)' : 'var(--ink-primary)' }}>{opt.label}</strong>
                        <span style={{ fontSize: 11, color: 'var(--ink-muted)' }}>{opt.desc}</span>
                      </span>
                    </span>
                    {active && <Check size={14} weight="bold" color="var(--brand)" />}
                  </button>
                );
              })}
            </div>
          </>
        )}
      </div>

      {(() => {
        const activeComm = commBySlug.get(selectedBoard);
        if (!activeComm) return null;
        return (
          <div style={{ margin: '10px 14px 4px', borderRadius: 20, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', overflow: 'hidden' }}>
            <div style={{ height: 92, background: `${activeComm.accentColor}40` }}>
              {activeComm.bannerUrl && <img src={activeComm.bannerUrl} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />}
            </div>
            <div style={{ padding: 14, display: 'flex', flexDirection: 'column', gap: 8 }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
                  <span className="r-comm-avatar" style={{ width: 42, height: 42, background: activeComm.accentColor }}>
                    {activeComm.avatarUrl ? <img src={activeComm.avatarUrl} alt="" /> : activeComm.name.slice(0, 2).toUpperCase()}
                  </span>
                  <div style={{ minWidth: 0 }}>
                    <div style={{ fontSize: 16, fontWeight: 800, color: 'var(--ink-primary)' }}>{activeComm.name}</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{activeComm.slug} · {activeComm.membersCount} members</div>
                  </div>
                </div>
                <div style={{ display: 'flex', gap: 6, alignItems: 'center' }}>
                  <button
                    type="button"
                    className="r-join-btn"
                    onClick={() => void nativeShareUrl({
                      title: `${activeComm.name} (${activeComm.slug}) on Kruz`,
                      text: activeComm.description || `Join ${activeComm.slug} on Kruz`,
                      url: communityShareUrl(activeComm.slug),
                      onToast: (m) => onToast?.(m),
                    })}
                    aria-label="Share community"
                    style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}
                  >
                    <ShareFat size={13} weight="bold" /> Share
                  </button>
                  {activeComm.isAdmin && (
                    <button type="button" className="r-join-btn" onClick={() => setEditingCommunity(activeComm)}>Edit</button>
                  )}
                  <button type="button" className={`r-join-btn ${activeComm.joined ? 'joined' : ''}`} onClick={() => onToggleJoinCommunity?.(activeComm.slug)}>
                    {activeComm.joined ? 'Joined' : 'Join'}
                  </button>
                </div>
              </div>
              {activeComm.description && <div style={{ fontSize: 13.5, color: 'var(--ink-secondary)' }}>{activeComm.description}</div>}
              {activeComm.rules.length > 0 && (
                <div>
                  <button type="button" onClick={() => setShowRulesExpanded((v) => !v)} style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--ink-primary)', display: 'flex', alignItems: 'center', gap: 6 }}>
                    Rules ({activeComm.rules.length}) <CaretDown size={12} weight="bold" style={{ transform: showRulesExpanded ? 'rotate(180deg)' : 'none' }} />
                  </button>
                  {showRulesExpanded && (
                    <div style={{ display: 'flex', flexDirection: 'column', gap: 4, marginTop: 6 }}>
                      {activeComm.rules.map((r, i) => (
                        <div key={i} style={{ fontSize: 12.5, color: 'var(--ink-secondary)' }}>{i + 1}. {r}</div>
                      ))}
                    </div>
                  )}
                </div>
              )}
            </div>
          </div>
        );
      })()}

      {visible.length === 0 ? (
        <div style={{ padding: '56px 28px', textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14, display: 'flex', flexDirection: 'column', gap: 8, alignItems: 'center' }}>
          <strong style={{ color: 'var(--ink-primary)', fontSize: 17 }}>{selectedBoard === 'Popular' ? 'No Squads yet' : `No posts in ${selectedBoard} yet`}</strong>
          <span>{selectedBoard === 'Popular' ? 'Create a community for your campus, club, or topic.' : 'Start the first discussion in this community.'}</span>
          {selectedBoard === 'Popular' && (
            <button type="button" className="composer-cta" style={{ marginTop: 6 }} onClick={() => setShowCreateCommunity(true)}>
              Create community
            </button>
          )}
        </div>
      ) : visible.map((post) => {
        const voteClass = post.userVote === 1 ? 'up' : post.userVote === -1 ? 'down' : '';
        const count = (post.replyCount ?? 0) + post.comments.reduce((s, c) => s + countTree(c), 0);
        const meta = getCommMeta(post.community);

        return (
          <article key={post.id} className="r-post" onClick={() => onOpenPost(post.id)}>
            <div className="r-post-meta-row">
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 12.5, color: 'var(--ink-secondary)' }}>
                <span className="r-comm-avatar" style={{ background: meta?.bg || post.communityColor }}>
                  {meta?.img ? <img src={meta.img} alt="" /> : (meta?.mono || 'k/')}
                </span>
                <span>
                  <strong style={{ color: 'var(--ink-primary)', fontWeight: 700 }}>{post.community}</strong> · {post.timeAgo}
                </span>
              </div>
              <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                <button
                  className={`r-join-btn ${post.joined ? 'joined' : ''}`}
                  onClick={(e) => { e.stopPropagation(); onToggleJoin(post.id); }}
                >
                  {post.joined ? 'Joined' : 'Join'}
                </button>
                <KruzMoreMenu items={buildSquadMenuItems(post)} iconSize={18} ariaLabel="Post options" />
              </div>
            </div>

            {post.crosspostOriginCommunity && (
              <button
                type="button"
                onClick={(e) => {
                  e.stopPropagation();
                  if (post.crosspostSourceId && posts.some((x) => x.id === post.crosspostSourceId)) {
                    onOpenPost(post.crosspostSourceId);
                  }
                }}
                style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 12, color: 'var(--ink-muted)', marginBottom: 6, textAlign: 'left' }}
              >
                <Repeat size={13} />
                Crossposted from {post.crosspostOriginCommunity} · u/{post.crosspostOriginAuthor || post.author}
              </button>
            )}
            {post.crosspostedTo && (
              <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 12.5, color: 'var(--ink-muted)', marginBottom: 6 }}>
                <Repeat size={13} />
                <span>Crossposted to {post.crosspostedTo}</span>
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    onUncrosspost?.(post);
                  }}
                  style={{ color: 'var(--brand)', fontWeight: 700, fontSize: 12.5 }}
                >
                  Undo
                </button>
              </div>
            )}
            <h3 className="r-title">{post.title}</h3>
            <span
              className="r-flair-pill"
              style={Boolean(post.anonymousMask) || post.flair.toLowerCase() === 'anonymous' ? { background: 'rgba(255, 90, 54, 0.14)', color: 'var(--brand)' } : undefined}
            >
              {post.flair}
            </span>

            {post.mediaItems?.length ? (
              <div style={{ marginTop: 8, marginBottom: 10 }}>
                <MediaGrid
                  media={post.mediaItems}
                  maxHeight={220}
                  onOpenMedia={(items, idx) =>
                    onOpenMedia?.(items, idx, { authorName: post.community, authorHandle: post.author, caption: post.title })
                  }
                />
              </div>
            ) : post.imageUrl ? (
              <div
                className="x-media-frame"
                style={{ marginTop: 8, marginBottom: 10, cursor: 'pointer' }}
                onClick={(e) => {
                  e.stopPropagation();
                  onOpenMedia?.([{ url: post.imageUrl!, type: 'image' }], 0, { authorName: post.community, authorHandle: post.author, caption: post.title });
                }}
              >
                <img src={post.imageUrl} alt="" loading="lazy" />
              </div>
            ) : (
              <p className="r-body-preview"><RichText text={post.body} onHashtagClick={(t) => onToast(`#${t}`)} onUrlClick={onOpenUrl} /></p>
            )}

            <div className="r-actions" onClick={(e) => e.stopPropagation()}>
              <div className={`r-vote-pill ${voteClass}`}>
                <button className="r-vote-btn" onClick={() => onVote(post.id, 1)} aria-label="Upvote">
                  <VoteUpGlyph size={16} active={post.userVote === 1} />
                </button>
                <span style={{ fontSize: 12.5, fontWeight: 700, padding: '0 2px' }}>{post.score}</span>
                <button className="r-vote-btn" onClick={() => onVote(post.id, -1)} aria-label="Downvote">
                  <VoteDownGlyph size={16} active={post.userVote === -1} />
                </button>
              </div>

              <button className="r-pill" onClick={() => onOpenPost(post.id)}>
                <ChatCircle size={15} weight="regular" />
                {count}
              </button>

              <button
                type="button"
                className="r-pill"
                onClick={() => onOpenRepostMenu?.(post)}
                style={{
                  gap: 4,
                  background: post.reposted ? 'rgba(16,185,129,0.14)' : undefined,
                  color: post.reposted ? 'var(--emerald)' : undefined,
                }}
                aria-label="Repost or quote"
              >
                <Repeat size={14.5} weight={post.reposted ? 'bold' : 'regular'} />
                {post.reposts ?? 0}
              </button>

              {onOpenPostMarket && (
                <button
                  type="button"
                  className="r-pill"
                  onClick={() => onOpenPostMarket(post)}
                  style={{ gap: 5 }}
                  aria-label="Open KZ post market"
                >
                  <KzCoinMark size={13} />
                  KZ
                </button>
              )}

              <button className="r-pill" style={{ marginLeft: 'auto' }} onClick={() => onOpenShareSheet?.(post)} aria-label="Share">
                <ShareFat size={15} weight="regular" />
              </button>
            </div>
          </article>
        );
      })}
    </div>
  );
}
