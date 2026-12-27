import { useEffect, useState } from 'react';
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
  Heart,
  MagnifyingGlass,
  Minus,
  PencilSimpleLine,
  Plus,
  Repeat,
  ShareFat,
  Sparkle,
  Trash,
  TrendUp,
  X,
} from '@phosphor-icons/react';
import type { CommunityItem, PostMediaItem, SquadComment, SquadPost } from '../types';
import { listCommunityMembers } from '../services/kruzApi';
import { Avatar } from './Avatar';
import { EntityEditorPage, type EntityEditorResult } from './EntityEditorPage';
import { communityShareUrl, nativeShareUrl } from '../services/shareLinks';
import { AffiliateBadge, KzCoinMark, VerifiedSeal, VoteDownGlyph, VoteUpGlyph } from './Icons';
import { KruzMoreMenu } from './KruzMoreMenu';
import { MediaGrid } from './MediaGrid';
import { activeMentionQuery, insertMentionHandle, MentionSuggestions, RichText } from './RichText';

type CommunityMemberRow = Awaited<ReturnType<typeof listCommunityMembers>>[number];

function formatMembers(n: number) {
  return `${n} ${n === 1 ? 'member' : 'members'}`;
}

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
  initialOpenCommunityPage?: string | null;
  onClearInitialCommunityPage?: () => void;
  onOpenPost: (postId: string | null) => void;
  onOpenProfile?: (handle: string) => void;
  onSearchHashtag?: (tag: string) => void;
  onComposeInCommunity?: (slug: string) => void;
  onVote: (postId: string, direction: 1 | -1) => void;
  onToggleJoin: (postId: string) => void;
  onAddComment: (postId: string, body: string, anonymousMask: boolean, parentCommentId?: string) => void;
  onToggleCommentLike?: (postId: string, commentId: string) => void;
  onToggleCommentRepost?: (postId: string, commentId: string) => void;
  onToggleCommentBookmark?: (postId: string, commentId: string) => void;
  onQuoteComment?: (post: SquadPost, comment: SquadComment) => void;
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
  onLikeComment,
  onRepostComment,
  onBookmarkComment,
  onQuoteComment,
  onOpenProfile,
  onSearchHashtag,
  onOpenCommunity,
  onOpenUrl,
  onToast,
}: {
  comment: SquadComment;
  depth?: number;
  votes: Record<string, 1 | -1 | 0>;
  onVoteComment: (id: string, dir: 1 | -1) => void;
  onReply: (comment: SquadComment) => void;
  onLikeComment?: (id: string) => void;
  onRepostComment?: (id: string) => void;
  onBookmarkComment?: (id: string) => void;
  onQuoteComment?: (comment: SquadComment) => void;
  onOpenProfile?: (handle: string) => void;
  onSearchHashtag?: (tag: string) => void;
  onOpenCommunity?: (slug: string) => void;
  onOpenUrl?: (url: string) => void;
  onToast: (msg: string) => void;
}) {
  const [collapsed, setCollapsed] = useState(false);
  const curVote = votes[comment.id] ?? comment.userVote ?? 0;
  const displayScore = comment.score + curVote - (comment.userVote ?? 0);
  const hasChildren = Boolean(comment.children?.length);
  const drawRail = hasChildren && depth < 4;
  const avatarSrc = comment.anonymousMask ? undefined : (comment.authorAvatarUrl || squadAvatarFor(comment.author, comment.anonymousMask));
  const isAnon = Boolean(comment.anonymousMask);
  const cShape = !isAnon && (comment.authorAvatarShape === 'square' || comment.authorIsOrg) ? 'square' : 'circle';
  const railColor = comment.isOp ? 'rgba(255, 90, 54, 0.42)' : depth === 0 ? 'var(--border-strong)' : 'var(--border-hairline)';

  if (collapsed) {
    return (
      <div className={depth === 0 ? 'r-comment-block' : 'r-comment-nested'}>
        <button className="r-collapsed-card" onClick={() => setCollapsed(false)}>
          <Plus size={11} weight="bold" color="var(--brand)" style={{ flexShrink: 0 }} />
          {isAnon ? (
            <span
              style={{
                width: 20,
                height: 20,
                borderRadius: '50%',
                background: 'var(--bg-card)',
                border: '1px solid var(--border-hairline)',
                display: 'inline-flex',
                alignItems: 'center',
                justifyContent: 'center',
                flexShrink: 0,
              }}
            >
              <EyeSlash size={11} weight="bold" color="var(--ink-secondary)" />
            </span>
          ) : (
            <Avatar initials={comment.author.slice(0, 2).toUpperCase()} color="#2C2C32" src={avatarSrc} shape={cShape} size={20} />
          )}
          <strong style={{ color: 'var(--ink-primary)', fontSize: 12.5 }}>{comment.author}</strong>
          {!isAnon && comment.authorVerified && (
            <VerifiedSeal size={12} variant={comment.authorIsOrg ? 'org' : comment.authorIsGov ? 'gov' : 'premium'} />
          )}
          {!isAnon && comment.affiliatedOrg && (
            <AffiliateBadge orgName={comment.affiliatedOrg} avatarUrl={comment.affiliatedOrgAvatarUrl} size={11.5} />
          )}
          {comment.isOp && <span className="k-op-pill">OP</span>}
          <span style={{ color: 'var(--ink-muted)', fontSize: 11.5 }}>· {comment.timeAgo}</span>
          <span className="k-count-pill" style={{ marginLeft: 'auto' }}>+{countTree(comment)}</span>
        </button>
      </div>
    );
  }

  return (
    <div className={depth === 0 ? 'r-comment-block' : 'r-comment-nested'}>
      <div style={{ display: 'flex', alignItems: 'center', gap: 6, textAlign: 'left', width: '100%' }}>
        <button
          type="button"
          onClick={() => {
            if (!isAnon && onOpenProfile) onOpenProfile(comment.author);
            else setCollapsed(true);
          }}
          style={{ display: 'inline-flex', alignItems: 'center', gap: 7, textAlign: 'left', padding: 0, minWidth: 0 }}
          aria-label={isAnon ? 'Anonymous comment' : `Open profile @${comment.author}`}
        >
          {isAnon ? (
            <span
              style={{
                width: 24,
                height: 24,
                borderRadius: '50%',
                background: 'var(--bg-card)',
                border: '1px solid var(--border-hairline)',
                display: 'inline-flex',
                alignItems: 'center',
                justifyContent: 'center',
                flexShrink: 0,
              }}
            >
              <EyeSlash size={13} weight="bold" color="var(--ink-primary)" />
            </span>
          ) : (
            <Avatar initials={comment.author.slice(0, 2).toUpperCase()} color="#2C2C32" src={avatarSrc} shape={cShape} size={24} />
          )}
          <strong style={{ fontSize: 13, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
            {comment.author}
          </strong>
          {!isAnon && comment.authorVerified && (
            <VerifiedSeal size={12.5} variant={comment.authorIsOrg ? 'org' : comment.authorIsGov ? 'gov' : 'premium'} />
          )}
          {!isAnon && comment.affiliatedOrg && (
            <AffiliateBadge orgName={comment.affiliatedOrg} avatarUrl={comment.affiliatedOrgAvatarUrl} size={12} />
          )}
        </button>
        {comment.isOp && <span className="k-op-pill">OP</span>}
        <button
          type="button"
          onClick={() => setCollapsed(true)}
          aria-label={`Collapse comment by ${comment.author}`}
          style={{ fontSize: 12, color: 'var(--ink-muted)', padding: 0, flexShrink: 0 }}
        >
          · {comment.timeAgo}
        </button>
      </div>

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
              <RichText
                text={comment.body}
                onMentionClick={(h) => (onOpenProfile ? onOpenProfile(h) : onToast(`@${h}`))}
                onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast(`#${t}`))}
                onCommunityClick={(s) => (onOpenCommunity ? onOpenCommunity(s) : onToast(s))}
                onUrlClick={onOpenUrl}
              />
            </div>
            <div className="k-comment-actions-left" style={{ flexWrap: 'wrap', gap: 12 }}>
              <div className={`r-comment-vote ${curVote === 1 ? 'up' : curVote === -1 ? 'down' : ''}`}>
                <button type="button" onClick={() => onVoteComment(comment.id, 1)} aria-label="Upvote comment">
                  <VoteUpGlyph size={15} active={curVote === 1} />
                </button>
                <span style={{ fontWeight: 700 }}>{displayScore}</span>
                <button type="button" onClick={() => onVoteComment(comment.id, -1)} aria-label="Downvote comment">
                  <VoteDownGlyph size={15} active={curVote === -1} />
                </button>
              </div>
              <button type="button" onClick={() => onLikeComment?.(comment.id)} aria-label="Like comment" style={{ display: 'inline-flex', alignItems: 'center', gap: 3, color: comment.liked ? 'var(--brand)' : 'var(--ink-secondary)' }}>
                <Heart size={14.5} weight={comment.liked ? 'fill' : 'regular'} />
              </button>
              <button type="button" onClick={() => onRepostComment?.(comment.id)} aria-label="Repost comment" style={{ display: 'inline-flex', alignItems: 'center', gap: 3, color: comment.reposted ? '#22C55E' : 'var(--ink-secondary)', fontSize: 11.5 }}>
                <Repeat size={14.5} weight={comment.reposted ? 'bold' : 'regular'} />
                {(comment.reposts ?? 0) > 0 && <span>{comment.reposts}</span>}
              </button>
              {onQuoteComment && (
                <button type="button" onClick={() => onQuoteComment(comment)} aria-label="Quote comment" style={{ display: 'inline-flex', alignItems: 'center', gap: 3, color: 'var(--ink-secondary)', fontSize: 11.5 }}>
                  <PencilSimpleLine size={13.5} />
                  {(comment.quotes ?? 0) > 0 && <span>{comment.quotes}</span>}
                </button>
              )}
              <button type="button" onClick={() => onBookmarkComment?.(comment.id)} aria-label="Bookmark comment" style={{ display: 'inline-flex', alignItems: 'center', color: comment.bookmarked ? 'var(--brand)' : 'var(--ink-secondary)' }}>
                <BookmarkSimple size={14} weight={comment.bookmarked ? 'fill' : 'regular'} />
              </button>
              <button
                type="button"
                style={{ display: 'inline-flex', alignItems: 'center', gap: 4, color: 'var(--ink-secondary)', fontWeight: 600, fontSize: 12.5 }}
                onClick={() => onReply(comment)}
              >
                <ChatCircle size={14.5} />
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
                onLikeComment={onLikeComment}
                onRepostComment={onRepostComment}
                onBookmarkComment={onBookmarkComment}
                onQuoteComment={onQuoteComment}
                onOpenProfile={onOpenProfile}
                onSearchHashtag={onSearchHashtag}
                onOpenCommunity={onOpenCommunity}
                onOpenUrl={onOpenUrl}
                onToast={onToast}
              />
            ))}
          </div>
        </div>
      ) : (
        /* Leaf comment: zero dangling vertical rail */
        <div style={{ paddingLeft: 32, marginTop: 5 }}>
          <div style={{ fontSize: 14, color: 'var(--ink-primary)', lineHeight: 1.46 }}>
            <RichText
              text={comment.body}
              onMentionClick={(h) => (onOpenProfile ? onOpenProfile(h) : onToast(`@${h}`))}
              onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast(`#${t}`))}
              onCommunityClick={(s) => (onOpenCommunity ? onOpenCommunity(s) : onToast(s))}
              onUrlClick={onOpenUrl}
            />
          </div>
          <div className="k-comment-actions-left" style={{ flexWrap: 'wrap', gap: 12 }}>
            <div className={`r-comment-vote ${curVote === 1 ? 'up' : curVote === -1 ? 'down' : ''}`}>
              <button type="button" onClick={() => onVoteComment(comment.id, 1)} aria-label="Upvote comment">
                <VoteUpGlyph size={15} active={curVote === 1} />
              </button>
              <span style={{ fontWeight: 700 }}>{displayScore}</span>
              <button type="button" onClick={() => onVoteComment(comment.id, -1)} aria-label="Downvote comment">
                <VoteDownGlyph size={15} active={curVote === -1} />
              </button>
            </div>
            <button type="button" onClick={() => onLikeComment?.(comment.id)} aria-label="Like comment" style={{ display: 'inline-flex', alignItems: 'center', gap: 3, color: comment.liked ? 'var(--brand)' : 'var(--ink-secondary)' }}>
              <Heart size={14.5} weight={comment.liked ? 'fill' : 'regular'} />
            </button>
            <button type="button" onClick={() => onRepostComment?.(comment.id)} aria-label="Repost comment" style={{ display: 'inline-flex', alignItems: 'center', gap: 3, color: comment.reposted ? '#22C55E' : 'var(--ink-secondary)', fontSize: 11.5 }}>
              <Repeat size={14.5} weight={comment.reposted ? 'bold' : 'regular'} />
              {(comment.reposts ?? 0) > 0 && <span>{comment.reposts}</span>}
            </button>
            {onQuoteComment && (
              <button type="button" onClick={() => onQuoteComment(comment)} aria-label="Quote comment" style={{ display: 'inline-flex', alignItems: 'center', gap: 3, color: 'var(--ink-secondary)', fontSize: 11.5 }}>
                <PencilSimpleLine size={13.5} />
                {(comment.quotes ?? 0) > 0 && <span>{comment.quotes}</span>}
              </button>
            )}
            <button type="button" onClick={() => onBookmarkComment?.(comment.id)} aria-label="Bookmark comment" style={{ display: 'inline-flex', alignItems: 'center', color: comment.bookmarked ? 'var(--brand)' : 'var(--ink-secondary)' }}>
              <BookmarkSimple size={14} weight={comment.bookmarked ? 'fill' : 'regular'} />
            </button>
            <button
              type="button"
              style={{ display: 'inline-flex', alignItems: 'center', gap: 4, color: 'var(--ink-secondary)', fontWeight: 600, fontSize: 12.5 }}
              onClick={() => onReply(comment)}
            >
              <ChatCircle size={14.5} />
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
              onLikeComment={onLikeComment}
              onRepostComment={onRepostComment}
              onBookmarkComment={onBookmarkComment}
              onQuoteComment={onQuoteComment}
              onOpenProfile={onOpenProfile}
              onSearchHashtag={onSearchHashtag}
              onOpenCommunity={onOpenCommunity}
              onOpenUrl={onOpenUrl}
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
  initialOpenCommunityPage = null,
  onClearInitialCommunityPage,
  onOpenPost,
  onOpenProfile,
  onSearchHashtag,
  onComposeInCommunity,
  onVote,
  onToggleJoin,
  onAddComment,
  onToggleCommentLike,
  onToggleCommentRepost,
  onToggleCommentBookmark,
  onQuoteComment,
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
  const [openCommunitySlug, setOpenCommunitySlug] = useState<string | null>(initialOpenCommunityPage || null);
  const [communityTab, setCommunityTab] = useState<'posts' | 'members'>('posts');
  const [communityMembers, setCommunityMembers] = useState<CommunityMemberRow[]>([]);
  const [loadingMembers, setLoadingMembers] = useState(false);

  const openCommunityPage = (slug: string) => {
    const clean = slug.trim().toLowerCase();
    const norm = clean.startsWith('k/') ? clean : `k/${clean}`;
    setOpenCommunitySlug(norm);
    setCommunityTab('posts');
    setShowRulesExpanded(false);
  };

  useEffect(() => {
    if (!initialOpenCommunityPage) return;
    openCommunityPage(initialOpenCommunityPage);
    onClearInitialCommunityPage?.();
  }, [initialOpenCommunityPage]);

  useEffect(() => {
    if (!openCommunitySlug || communityTab !== 'members') return;
    let active = true;
    setLoadingMembers(true);
    listCommunityMembers(openCommunitySlug)
      .then((rows) => {
        if (!active) return;
        setCommunityMembers(rows);
        setLoadingMembers(false);
      })
      .catch(() => {
        if (!active) return;
        setCommunityMembers([]);
        setLoadingMembers(false);
      });
    return () => { active = false; };
  }, [openCommunitySlug, communityTab]);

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
    const opIsAnon = Boolean(activePost.anonymousMask);
    const opAvatarSrc = opIsAnon ? undefined : (activePost.authorAvatarUrl || squadAvatarFor(activePost.author, activePost.anonymousMask));
    const opShape = !opIsAnon && (activePost.authorAvatarShape === 'square' || activePost.authorIsOrg) ? 'square' : 'circle';
    const threadCommImg = activePost.communityAvatarUrl || meta?.img;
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
            <button
              type="button"
              onClick={() => {
                onOpenPost(null);
                setReplyTarget(null);
                setThreadScrolled(false);
                openCommunityPage(activePost.community);
              }}
              style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0, textAlign: 'left', padding: 0 }}
            >
              <span className="r-comm-avatar" style={{ width: 28, height: 28, background: meta?.bg || activePost.communityColor }}>
                {threadCommImg ? <img src={threadCommImg} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} /> : (meta?.mono || 'k/')}
              </span>
              <div style={{ display: 'flex', flexDirection: 'column', minWidth: 0 }}>
                <strong style={{ fontSize: 15, lineHeight: '17px', fontWeight: 700, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis', color: 'var(--ink-primary)' }}>
                  {activePost.community}
                </strong>
                <span style={{ fontSize: 11.5, lineHeight: '13px', color: 'var(--ink-muted)' }}>{activePost.campus} · Squad</span>
              </div>
            </button>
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
              <button
                type="button"
                onClick={() => {
                  if (!opIsAnon && onOpenProfile) onOpenProfile(activePost.author);
                }}
                style={{ display: 'flex', alignItems: 'center', gap: 7, minWidth: 0, textAlign: 'left', padding: 0 }}
              >
                {opIsAnon ? (
                  <span
                    style={{
                      width: 24,
                      height: 24,
                      borderRadius: '50%',
                      background: 'var(--bg-card)',
                      border: '1px solid var(--border-hairline)',
                      display: 'inline-flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      flexShrink: 0,
                    }}
                  >
                    <EyeSlash size={13} weight="bold" color="var(--ink-primary)" />
                  </span>
                ) : (
                  <Avatar initials={activePost.author.slice(0, 2).toUpperCase()} color="#2C2C32" src={opAvatarSrc} shape={opShape} size={24} />
                )}
                <strong style={{ fontSize: 13, fontWeight: 600, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                  u/{activePost.author}
                </strong>
                {!opIsAnon && activePost.authorVerified && (
                  <VerifiedSeal size={13} variant={activePost.authorIsOrg ? 'org' : activePost.authorIsGov ? 'gov' : 'premium'} />
                )}
                {!opIsAnon && activePost.affiliatedOrg && (
                  <AffiliateBadge orgName={activePost.affiliatedOrg} avatarUrl={activePost.affiliatedOrgAvatarUrl} size={12.5} />
                )}
                <span style={{ fontSize: 12, color: 'var(--ink-muted)', flexShrink: 0 }}>· {activePost.timeAgo}</span>
              </button>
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
              <RichText
                text={activePost.body}
                onMentionClick={(h) => (onOpenProfile ? onOpenProfile(h) : onToast(`@${h}`))}
                onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast(`#${t}`))}
                onCommunityClick={(s) => { onOpenPost(null); openCommunityPage(s); }}
                onUrlClick={onOpenUrl}
              />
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
                    onLikeComment={(cid) => onToggleCommentLike?.(activePost.id, cid)}
                    onRepostComment={(cid) => onToggleCommentRepost?.(activePost.id, cid)}
                    onBookmarkComment={(cid) => onToggleCommentBookmark?.(activePost.id, cid)}
                    onQuoteComment={onQuoteComment ? (target) => onQuoteComment(activePost, target) : undefined}
                    onOpenProfile={onOpenProfile}
                    onSearchHashtag={onSearchHashtag}
                    onOpenCommunity={(s) => { onOpenPost(null); openCommunityPage(s); }}
                    onOpenUrl={onOpenUrl}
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

  // Full-Screen Community Page (Banner, info, rules, Posts & live Members tabs)
  if (openCommunitySlug) {
    const comm = commBySlug.get(openCommunitySlug) || communities.find((c) => c.slug.toLowerCase() === openCommunitySlug.toLowerCase()) || null;
    const commPosts = posts.filter((p) => p.community.toLowerCase() === openCommunitySlug.toLowerCase());
    const commName = comm?.name || openCommunitySlug.replace(/^k\//, '');
    const commAccent = comm?.accentColor || '#2C2C32';
    const commCount = comm?.membersCount ?? 0;

    return (
      <div className="thread-page" style={{ background: 'var(--bg-canvas)' }}>
        <header
          className="thread-header"
          style={{
            height: 'calc(54px + var(--safe-top))',
            padding: 'var(--safe-top) 14px 0',
            background: 'var(--bg-canvas)',
            borderBottom: '1px solid var(--border-hairline)',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
            <button
              type="button"
              className="top-circle-btn"
              onClick={() => setOpenCommunitySlug(null)}
              aria-label="Back to squads"
            >
              <ArrowLeft size={18} weight="bold" />
            </button>
            <div style={{ display: 'flex', flexDirection: 'column', minWidth: 0 }}>
              <strong style={{ fontSize: 15.5, fontWeight: 800, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                {commName}
              </strong>
              <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{openCommunitySlug}</span>
            </div>
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <button
              type="button"
              className="r-join-btn"
              aria-label="Share community"
              onClick={() => void nativeShareUrl({
                title: `${commName} (${openCommunitySlug}) on Kruz`,
                text: comm?.description || `Join ${openCommunitySlug} on Kruz`,
                url: communityShareUrl(openCommunitySlug),
                onToast,
              })}
              style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}
            >
              <ShareFat size={13} weight="bold" /> Share
            </button>
            {comm?.isAdmin && (
              <button type="button" className="r-join-btn" onClick={() => setEditingCommunity(comm)}>
                Edit
              </button>
            )}
            <button
              type="button"
              className={`r-join-btn ${comm?.joined ? 'joined' : ''}`}
              onClick={() => onToggleJoinCommunity?.(comm?.slug || openCommunitySlug)}
            >
              {comm?.joined ? 'Joined' : 'Join'}
            </button>
          </div>
        </header>

        <div className="thread-scroll" style={{ paddingBottom: 36 }}>
          <div style={{ height: 112, background: `${commAccent}40`, overflow: 'hidden' }}>
            {comm?.bannerUrl && (
              <img src={comm.bannerUrl} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
            )}
          </div>
          <div style={{ padding: '0 16px 14px', borderBottom: '1px solid var(--border-hairline)' }}>
            <div style={{ display: 'flex', alignItems: 'flex-end', justifyContent: 'space-between', marginTop: -28, marginBottom: 10 }}>
              <span
                className="r-comm-avatar"
                style={{ width: 64, height: 64, borderRadius: 18, background: commAccent, border: '3px solid var(--bg-canvas)', fontSize: 22 }}
              >
                {comm?.avatarUrl ? <img src={comm.avatarUrl} alt="" /> : commName.slice(0, 2).toUpperCase()}
              </span>
              {onComposeInCommunity && (
                <button
                  type="button"
                  className="btn-primary"
                  style={{ height: 34, padding: '0 14px', fontSize: 12.5, fontWeight: 700 }}
                  onClick={() => onComposeInCommunity(comm?.slug || openCommunitySlug)}
                >
                  Post in {openCommunitySlug}
                </button>
              )}
            </div>
            <div style={{ fontSize: 20, fontWeight: 800, color: 'var(--ink-primary)' }}>{commName}</div>
            <div style={{ fontSize: 13, color: 'var(--ink-muted)', marginTop: 2 }}>
              {openCommunitySlug}{comm?.campus ? ` · ${comm.campus}` : ''} · {formatMembers(commCount)}
            </div>
            {comm?.description && (
              <div style={{ fontSize: 14, color: 'var(--ink-secondary)', marginTop: 8, lineHeight: 1.45 }}>
                <RichText
                  text={comm.description}
                  onMentionClick={(h) => (onOpenProfile ? onOpenProfile(h) : onToast(`@${h}`))}
                  onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast(`#${t}`))}
                  onCommunityClick={openCommunityPage}
                  onUrlClick={onOpenUrl}
                />
              </div>
            )}
            {comm && comm.rules.length > 0 && (
              <div style={{ marginTop: 10 }}>
                <button
                  type="button"
                  onClick={() => setShowRulesExpanded((v) => !v)}
                  style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--ink-primary)', display: 'inline-flex', alignItems: 'center', gap: 6, padding: 0 }}
                >
                  Rules ({comm.rules.length}) <CaretDown size={12} weight="bold" style={{ transform: showRulesExpanded ? 'rotate(180deg)' : 'none' }} />
                </button>
                {showRulesExpanded && (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 4, marginTop: 6 }}>
                    {comm.rules.map((r, i) => (
                      <div key={i} style={{ fontSize: 12.5, color: 'var(--ink-secondary)' }}>{i + 1}. {r}</div>
                    ))}
                  </div>
                )}
              </div>
            )}
          </div>

          <div style={{ display: 'flex', gap: 8, padding: '10px 16px' }}>
            <button
              type="button"
              className={`profile-pill-tab ${communityTab === 'posts' ? 'active' : ''}`}
              onClick={() => setCommunityTab('posts')}
            >
              Posts ({commPosts.length})
            </button>
            <button
              type="button"
              className={`profile-pill-tab ${communityTab === 'members' ? 'active' : ''}`}
              onClick={() => setCommunityTab('members')}
            >
              Members ({commCount})
            </button>
          </div>

          {communityTab === 'posts' ? (
            commPosts.length === 0 ? (
              <div style={{ padding: 36, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>
                No posts in {openCommunitySlug} yet.
              </div>
            ) : (
              commPosts.map((post) => {
                const voteClass = post.userVote === 1 ? 'up' : post.userVote === -1 ? 'down' : '';
                const count = (post.replyCount ?? 0) + post.comments.reduce((s, c) => s + countTree(c), 0);
                const pAnon = Boolean(post.anonymousMask);
                const pAvatar = pAnon ? undefined : (post.authorAvatarUrl || squadAvatarFor(post.author, post.anonymousMask));
                const pShape = !pAnon && (post.authorAvatarShape === 'square' || post.authorIsOrg) ? 'square' : 'circle';
                return (
                  <article key={post.id} className="r-post" onClick={() => onOpenPost(post.id)}>
                    <div className="r-post-meta-row">
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          if (!pAnon && onOpenProfile) onOpenProfile(post.author);
                        }}
                        style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 12.5, color: 'var(--ink-secondary)', padding: 0, minWidth: 0 }}
                      >
                        {pAnon ? (
                          <span style={{ width: 20, height: 20, borderRadius: '50%', background: 'var(--bg-card)', border: '1px solid var(--border-hairline)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                            <EyeSlash size={11} weight="bold" color="var(--ink-secondary)" />
                          </span>
                        ) : (
                          <Avatar initials={post.author.slice(0, 2).toUpperCase()} color="#2C2C32" src={pAvatar} shape={pShape} size={20} />
                        )}
                        <strong style={{ color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>u/{post.author}</strong>
                        {!pAnon && post.authorVerified && (
                          <VerifiedSeal size={12.5} variant={post.authorIsOrg ? 'org' : post.authorIsGov ? 'gov' : 'premium'} />
                        )}
                        {!pAnon && post.affiliatedOrg && (
                          <AffiliateBadge orgName={post.affiliatedOrg} avatarUrl={post.affiliatedOrgAvatarUrl} size={12} />
                        )}
                        <span style={{ flexShrink: 0 }}>· {post.timeAgo}</span>
                      </button>
                      <span className="r-flair-pill">{post.flair}</span>
                    </div>
                    <h3 className="r-title">{post.title}</h3>
                    {post.body && (
                      <p className="r-body-preview">
                        <RichText
                          text={post.body}
                          onMentionClick={(h) => (onOpenProfile ? onOpenProfile(h) : onToast(`@${h}`))}
                          onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast(`#${t}`))}
                          onCommunityClick={openCommunityPage}
                          onUrlClick={onOpenUrl}
                        />
                      </p>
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
                        <ChatCircle size={15} /> {count}
                      </button>
                      <button className="r-pill" onClick={() => onOpenRepostMenu?.(post)}>
                        <Repeat size={14.5} /> {post.reposts ?? 0}
                      </button>
                      {onOpenPostMarket && (
                        <button className="r-pill" onClick={() => onOpenPostMarket(post)} style={{ gap: 5 }}>
                          <KzCoinMark size={13} /> KZ
                        </button>
                      )}
                      <button className="r-pill" style={{ marginLeft: 'auto' }} onClick={() => onOpenShareSheet?.(post)} aria-label="Share">
                        <ShareFat size={15} />
                      </button>
                    </div>
                  </article>
                );
              })
            )
          ) : loadingMembers ? (
            <div style={{ padding: 36, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>Loading members...</div>
          ) : communityMembers.length === 0 ? (
            <div style={{ padding: 36, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>No members listed yet.</div>
          ) : (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 10, padding: '4px 14px 0' }}>
              {communityMembers.map((m) => (
                <button
                  key={m.userId || m.handle}
                  type="button"
                  onClick={() => onOpenProfile?.(m.handle)}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 12,
                    padding: 12,
                    borderRadius: 16,
                    background: 'var(--bg-subtle)',
                    border: '1px solid var(--border-hairline)',
                    textAlign: 'left',
                    width: '100%',
                  }}
                >
                  <Avatar
                    initials={m.displayName.slice(0, 2).toUpperCase()}
                    color="#2C2C32"
                    src={m.avatarUrl}
                    shape={m.isOrg ? 'square' : 'circle'}
                    size={42}
                  />
                  <div style={{ flex: 1, minWidth: 0 }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                      <strong style={{ fontSize: 14.5, color: 'var(--ink-primary)' }}>{m.displayName}</strong>
                      {m.verified && <VerifiedSeal size={13.5} variant={m.isOrg ? 'org' : m.isGov ? 'gov' : 'premium'} />}
                      {m.affiliatedOrg && (
                        <AffiliateBadge orgName={m.affiliatedOrg} avatarUrl={m.affiliatedOrgAvatarUrl} size={13} />
                      )}
                    </div>
                    <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>@{m.handle}</div>
                  </div>
                  {m.role && m.role !== 'member' && (
                    <span
                      style={{
                        fontSize: 11,
                        fontWeight: 700,
                        textTransform: 'capitalize',
                        color: 'var(--brand)',
                        background: 'rgba(255,79,4,0.12)',
                        padding: '3px 9px',
                        borderRadius: 99,
                      }}
                    >
                      {m.role}
                    </span>
                  )}
                </button>
              ))}
            </div>
          )}
        </div>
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
                <button
                  type="button"
                  onClick={() => openCommunityPage(activeComm.slug)}
                  style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0, textAlign: 'left', padding: 0 }}
                >
                  <span className="r-comm-avatar" style={{ width: 42, height: 42, background: activeComm.accentColor }}>
                    {activeComm.avatarUrl ? <img src={activeComm.avatarUrl} alt="" /> : activeComm.name.slice(0, 2).toUpperCase()}
                  </span>
                  <div style={{ minWidth: 0 }}>
                    <div style={{ fontSize: 16, fontWeight: 800, color: 'var(--ink-primary)' }}>{activeComm.name}</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{activeComm.slug} · {formatMembers(activeComm.membersCount)}</div>
                  </div>
                </button>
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
        const feedCommImg = post.communityAvatarUrl || meta?.img;
        const pAnon = Boolean(post.anonymousMask);
        const pAvatar = pAnon ? undefined : (post.authorAvatarUrl || squadAvatarFor(post.author, post.anonymousMask));
        const pShape = !pAnon && (post.authorAvatarShape === 'square' || post.authorIsOrg) ? 'square' : 'circle';

        return (
          <article key={post.id} className="r-post" onClick={() => onOpenPost(post.id)}>
            <div className="r-post-meta-row">
              <button
                type="button"
                onClick={(e) => { e.stopPropagation(); openCommunityPage(post.community); }}
                style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 12.5, color: 'var(--ink-secondary)', padding: 0, textAlign: 'left', minWidth: 0 }}
              >
                <span className="r-comm-avatar" style={{ background: meta?.bg || post.communityColor }}>
                  {feedCommImg ? <img src={feedCommImg} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} /> : (meta?.mono || 'k/')}
                </span>
                <span style={{ whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                  <strong style={{ color: 'var(--ink-primary)', fontWeight: 700 }}>{post.community}</strong> · {post.timeAgo}
                </span>
              </button>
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
            <button
              type="button"
              onClick={(e) => {
                e.stopPropagation();
                if (!pAnon && onOpenProfile) onOpenProfile(post.author);
              }}
              style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 12, color: 'var(--ink-muted)', marginTop: 2, marginBottom: 4, padding: 0, alignSelf: 'flex-start' }}
            >
              {pAnon ? (
                <span style={{ width: 18, height: 18, borderRadius: '50%', background: 'var(--bg-card)', border: '1px solid var(--border-hairline)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                  <EyeSlash size={10} weight="bold" color="var(--ink-secondary)" />
                </span>
              ) : (
                <Avatar initials={post.author.slice(0, 2).toUpperCase()} color="#2C2C32" src={pAvatar} shape={pShape} size={18} />
              )}
              <span style={{ color: 'var(--ink-secondary)', fontWeight: 600 }}>u/{post.author}</span>
              {!pAnon && post.authorVerified && (
                <VerifiedSeal size={12} variant={post.authorIsOrg ? 'org' : post.authorIsGov ? 'gov' : 'premium'} />
              )}
              {!pAnon && post.affiliatedOrg && (
                <AffiliateBadge orgName={post.affiliatedOrg} avatarUrl={post.affiliatedOrgAvatarUrl} size={11.5} />
              )}
            </button>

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
              <p className="r-body-preview">
                <RichText
                  text={post.body}
                  onMentionClick={(h) => (onOpenProfile ? onOpenProfile(h) : onToast(`@${h}`))}
                  onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast(`#${t}`))}
                  onCommunityClick={openCommunityPage}
                  onUrlClick={onOpenUrl}
                />
              </p>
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
