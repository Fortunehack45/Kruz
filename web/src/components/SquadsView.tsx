import { useEffect, useMemo, useRef, useState } from 'react';
import { isWithinEditWindow } from '../utils/editWindow';
import { useVirtualList } from '../hooks/useVirtualList';
import { rankSquadsV16Batch } from '../engine/rustCore';
import {
  computeTopicAffinityInputs,
  inferPostTopics,
  kruzFeedTelemetry,
  parseRelativeAgeHours,
  type RankingSignals,
} from '../services/feedTelemetry';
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
  Export,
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
  Smiley,
  Sparkle,
  Tag,
  Trash,
  TrendUp,
  X,
} from '@phosphor-icons/react';
import type { CommunityFlair, CommunityItem, PostMediaItem, SquadComment, SquadPost } from '../types';
import { listCommunityFlairs, listCommunityMembers, nextSquadVote, setCommunityMemberRole } from '../services/kruzApi';
import { Avatar } from './Avatar';
import { FlairPill, ManageCommunityFlairsModal } from './CommunityFlairModals';
import { EntityEditorPage, type EntityEditorResult } from './EntityEditorPage';
import { EmojiShortcodeSuggestions, GifAndEmojiPicker } from './GifAndEmojiPicker';
import { RichEmojiInput } from './RichEmojiInput';
import { activeEmojiShortcodeQuery, insertEmojiToken, trackEmojiUsageInText } from '../services/customEmojiStore';
import { communityShareUrl, nativeShareUrl } from '../services/shareLinks';
import { AffiliateBadge, KzCoinMark, VerifiedSeal, ViewsGlyph, VoteDownGlyph, VoteUpGlyph } from './Icons';
import { fmtCompactCount } from '../utils/formatCount';
import { KruzMoreMenu } from './KruzMoreMenu';
import { SquadCommunityChipsSkeleton, SquadThreadSkeleton } from './KruzSkeleton';
import { MediaGrid } from './MediaGrid';
import { LinkPreviewCard } from './LinkPreviewCard';
import { extractFirstUrl, fetchLinkPreviewClient, shouldAutoFetchPreview, stripPreviewUrlFromText, type LinkPreviewData } from '../utils/linkPreview';
import { formatVoteScore, SquadPostCard } from './SquadPostCard';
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
  isLoading?: boolean;
  currentUserId?: string;
  currentUserHandle?: string;
  showSearch: boolean;
  openPostId: string | null;
  initialFocusCommentId?: string | null;
  focusCommentNonce?: number;
  initialOpenCommunityPage?: string | null;
  rankingSignals?: RankingSignals;
  rankingEpoch?: number;
  onClearInitialCommunityPage?: () => void;
  onOpenPost: (postId: string | null) => void;
  onOpenPostAnalytics?: (postId: string) => void;
  onOpenProfile?: (handle: string) => void;
  onSearchHashtag?: (tag: string) => void;
  onComposeInCommunity?: (slug: string) => void;
  onVote: (postId: string, direction: 1 | -1) => void;
  onToggleJoin: (postId: string) => void;
  onAddComment: (postId: string, body: string, anonymousMask: boolean, parentCommentId?: string, linkPreview?: LinkPreviewData | null, mediaUrl?: string | null) => void;
  onDeleteComment?: (postId: string, commentId: string, body: string) => void;
  onToggleCommentLike?: (postId: string, commentId: string) => void;
  onToggleCommentRepost?: (postId: string, commentId: string) => void;
  onToggleCommentBookmark?: (postId: string, commentId: string) => void;
  onQuoteComment?: (post: SquadPost, comment: SquadComment) => void;
  onShareComment?: (post: SquadPost, comment: SquadComment) => void;
  onToggleBookmarkSquad?: (postId: string) => void;
  onDeletePost?: (postId: string) => void;
  onEditPost?: (post: SquadPost) => void;
  onEditComment?: (postId: string, comment: SquadComment) => void;
  onOpenEditHistory?: (kind: 'post' | 'comment', id: string, title?: string) => void;
  onOpenPostMarket?: (post: SquadPost) => void;
  onOpenRepostMenu?: (post: SquadPost) => void;
  onOpenShareSheet?: (post: SquadPost) => void;
  onOpenMedia?: (items: PostMediaItem[], initialIndex: number, meta?: Omit<import('./MediaLightbox').MediaLightboxPayload, 'items' | 'initialIndex'>) => void;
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
  currentUserId,
  currentUserHandle,
  votes,
  onVoteComment,
  onReply,
  onEditComment,
  onOpenEditHistory,
  onDeleteComment,
  onLikeComment,
  onRepostComment,
  onBookmarkComment,
  onQuoteComment,
  onShareComment,
  onOpenProfile,
  onSearchHashtag,
  onOpenCommunity,
  onOpenUrl,
  onToast,
  highlightedCommentId = null,
}: {
  comment: SquadComment;
  depth?: number;
  currentUserId?: string;
  currentUserHandle?: string;
  highlightedCommentId?: string | null;
  votes: Record<string, 1 | -1 | 0>;
  onVoteComment: (id: string, dir: 1 | -1) => void;
  onReply: (comment: SquadComment) => void;
  onEditComment?: (comment: SquadComment) => void;
  onOpenEditHistory?: (comment: SquadComment) => void;
  onDeleteComment?: (comment: SquadComment) => void;
  onLikeComment?: (id: string) => void;
  onRepostComment?: (id: string) => void;
  onBookmarkComment?: (id: string) => void;
  onQuoteComment?: (comment: SquadComment) => void;
  onShareComment?: (comment: SquadComment) => void;
  onOpenProfile?: (handle: string) => void;
  onSearchHashtag?: (tag: string) => void;
  onOpenCommunity?: (slug: string) => void;
  onOpenUrl?: (url: string) => void;
  onToast: (msg: string) => void;
}) {
  const [collapsed, setCollapsed] = useState(false);
  const curVote = votes[comment.id] ?? comment.userVote ?? 0;
  const displayScore = Math.max(0, comment.score + (curVote === 1 ? 1 : 0) - ((comment.userVote ?? 0) === 1 ? 1 : 0));
  const hasChildren = Boolean(comment.children?.length);
  const drawRail = hasChildren && depth < 4;
  const avatarSrc = comment.anonymousMask ? undefined : (comment.authorAvatarUrl || squadAvatarFor(comment.author, comment.anonymousMask));
  const isAnon = Boolean(comment.anonymousMask);
  const isSelfComment = Boolean(
    (currentUserId && comment.authorId && comment.authorId === currentUserId) ||
      (!isAnon && currentUserHandle && comment.author.replace(/^@/, '').toLowerCase() === currentUserHandle.replace(/^@/, '').toLowerCase()),
  );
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

  const isHighlighted = Boolean(highlightedCommentId && highlightedCommentId === comment.id);
  return (
    <div
      data-squad-comment-id={comment.id}
      className={depth === 0 ? 'r-comment-block' : 'r-comment-nested'}
      style={
        isHighlighted
          ? {
              background: 'rgba(255,79,4,0.10)',
              border: '1px solid rgba(255,79,4,0.58)',
              borderRadius: 14,
              padding: '8px 10px',
            }
          : undefined
      }
    >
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
        {(comment.editedAt || (comment.editCount ?? 0) > 0) && onOpenEditHistory && (
          <button
            type="button"
            onClick={() => onOpenEditHistory(comment)}
            style={{ fontSize: 11.5, color: 'var(--ink-muted)', textDecoration: 'underline', textUnderlineOffset: 2, padding: 0, background: 'transparent', border: 'none', cursor: 'pointer', flexShrink: 0 }}
          >
            Edited
          </button>
        )}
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
            {(() => {
              const cBody = comment.linkPreview ? stripPreviewUrlFromText(comment.body, comment.linkPreview) : comment.body;
              return cBody ? (
                <div style={{ fontSize: 14, color: 'var(--ink-primary)', lineHeight: 1.46 }}>
                  <RichText
                    text={cBody}
                    onMentionClick={(h) => (onOpenProfile ? onOpenProfile(h) : onToast(`@${h}`))}
                    onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast(`#${t}`))}
                    onCommunityClick={(s) => (onOpenCommunity ? onOpenCommunity(s) : onToast(s))}
                    onUrlClick={onOpenUrl}
                  />
                </div>
              ) : null;
            })()}
            {comment.linkPreview && (
              <div style={{ marginTop: 4, marginBottom: 4 }} onClick={(e) => e.stopPropagation()}>
                <LinkPreviewCard preview={comment.linkPreview} onOpen={onOpenUrl} compact />
              </div>
            )}
            {comment.mediaUrl && (
              <div className="x-media-frame" style={{ marginTop: 6, marginBottom: 6, maxWidth: 260 }} onClick={(e) => e.stopPropagation()}>
                <img src={comment.mediaUrl} alt="" style={{ width: '100%', maxHeight: 220, objectFit: 'cover', borderRadius: 12, display: 'block' }} loading="lazy" />
              </div>
            )}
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
              <button
                type="button"
                onClick={() => (onQuoteComment ? onQuoteComment(comment) : onRepostComment?.(comment.id))}
                aria-label="Repost or quote comment"
                style={{ display: 'inline-flex', alignItems: 'center', gap: 3, color: comment.reposted ? '#22C55E' : 'var(--ink-secondary)', fontSize: 11.5 }}
              >
                <Repeat size={14.5} weight={comment.reposted ? 'bold' : 'regular'} />
                {(comment.reposts ?? 0) + (comment.quotes ?? 0) > 0 && <span>{(comment.reposts ?? 0) + (comment.quotes ?? 0)}</span>}
              </button>
              <button type="button" onClick={() => onBookmarkComment?.(comment.id)} aria-label="Bookmark comment" style={{ display: 'inline-flex', alignItems: 'center', color: comment.bookmarked ? 'var(--brand)' : 'var(--ink-secondary)' }}>
                <BookmarkSimple size={14} weight={comment.bookmarked ? 'fill' : 'regular'} />
              </button>
              {onShareComment && (
                <button type="button" onClick={() => onShareComment(comment)} aria-label="Share comment" style={{ display: 'inline-flex', alignItems: 'center', color: 'var(--ink-secondary)' }}>
                  <Export size={14} />
                </button>
              )}
              <button
                type="button"
                style={{ display: 'inline-flex', alignItems: 'center', gap: 4, color: 'var(--ink-secondary)', fontWeight: 600, fontSize: 12.5 }}
                onClick={() => onReply(comment)}
              >
                <ChatCircle size={14.5} />
              </button>
              {isSelfComment && onEditComment && (
                <button
                  type="button"
                  style={{ color: 'var(--ink-secondary)', fontWeight: 600, fontSize: 12 }}
                  onClick={() => onEditComment(comment)}
                >
                  Edit
                </button>
              )}
              {isSelfComment && onDeleteComment && (
                <button
                  type="button"
                  style={{ color: '#EF4444', fontWeight: 600, fontSize: 12 }}
                  onClick={() => onDeleteComment(comment)}
                >
                  Delete
                </button>
              )}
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
                currentUserId={currentUserId}
                currentUserHandle={currentUserHandle}
                votes={votes}
                onVoteComment={onVoteComment}
                onReply={onReply}
                onEditComment={onEditComment}
                onOpenEditHistory={onOpenEditHistory}
                onDeleteComment={onDeleteComment}
                onLikeComment={onLikeComment}
                onRepostComment={onRepostComment}
                onBookmarkComment={onBookmarkComment}
                onQuoteComment={onQuoteComment}
                onShareComment={onShareComment}
                onOpenProfile={onOpenProfile}
                onSearchHashtag={onSearchHashtag}
                onOpenCommunity={onOpenCommunity}
                onOpenUrl={onOpenUrl}
                onToast={onToast}
                highlightedCommentId={highlightedCommentId}
              />
            ))}
          </div>
        </div>
      ) : (
        /* Leaf comment: zero dangling vertical rail */
        <div style={{ paddingLeft: 32, marginTop: 5 }}>
          {(() => {
            const cBody = comment.linkPreview ? stripPreviewUrlFromText(comment.body, comment.linkPreview) : comment.body;
            return cBody ? (
              <div style={{ fontSize: 14, color: 'var(--ink-primary)', lineHeight: 1.46 }}>
                <RichText
                  text={cBody}
                  onMentionClick={(h) => (onOpenProfile ? onOpenProfile(h) : onToast(`@${h}`))}
                  onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast(`#${t}`))}
                  onCommunityClick={(s) => (onOpenCommunity ? onOpenCommunity(s) : onToast(s))}
                  onUrlClick={onOpenUrl}
                />
              </div>
            ) : null;
          })()}
          {comment.linkPreview && (
            <div style={{ marginTop: 4, marginBottom: 4 }} onClick={(e) => e.stopPropagation()}>
              <LinkPreviewCard preview={comment.linkPreview} onOpen={onOpenUrl} compact />
            </div>
          )}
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
            <button
              type="button"
              onClick={() => (onQuoteComment ? onQuoteComment(comment) : onRepostComment?.(comment.id))}
              aria-label="Repost or quote comment"
              style={{ display: 'inline-flex', alignItems: 'center', gap: 3, color: comment.reposted ? '#22C55E' : 'var(--ink-secondary)', fontSize: 11.5 }}
            >
              <Repeat size={14.5} weight={comment.reposted ? 'bold' : 'regular'} />
              {(comment.reposts ?? 0) + (comment.quotes ?? 0) > 0 && <span>{(comment.reposts ?? 0) + (comment.quotes ?? 0)}</span>}
            </button>
            <button type="button" onClick={() => onBookmarkComment?.(comment.id)} aria-label="Bookmark comment" style={{ display: 'inline-flex', alignItems: 'center', color: comment.bookmarked ? 'var(--brand)' : 'var(--ink-secondary)' }}>
              <BookmarkSimple size={14} weight={comment.bookmarked ? 'fill' : 'regular'} />
            </button>
            {onShareComment && (
              <button type="button" onClick={() => onShareComment(comment)} aria-label="Share comment" style={{ display: 'inline-flex', alignItems: 'center', color: 'var(--ink-secondary)' }}>
                <Export size={14} />
              </button>
            )}
            <button
              type="button"
              style={{ display: 'inline-flex', alignItems: 'center', gap: 4, color: 'var(--ink-secondary)', fontWeight: 600, fontSize: 12.5 }}
              onClick={() => onReply(comment)}
            >
              <ChatCircle size={14.5} />
            </button>
            {isSelfComment && onEditComment && (
              <button
                type="button"
                style={{ color: 'var(--ink-secondary)', fontWeight: 600, fontSize: 12 }}
                onClick={() => onEditComment(comment)}
              >
                Edit
              </button>
            )}
            {isSelfComment && onDeleteComment && (
              <button
                type="button"
                style={{ color: '#EF4444', fontWeight: 600, fontSize: 12 }}
                onClick={() => onDeleteComment(comment)}
              >
                Delete
              </button>
            )}
          </div>
          {comment.children?.map((child) => (
            <CommentNode
              key={child.id}
              comment={child}
              depth={depth + 1}
              currentUserId={currentUserId}
              currentUserHandle={currentUserHandle}
              votes={votes}
              onVoteComment={onVoteComment}
              onReply={onReply}
              onEditComment={onEditComment}
              onOpenEditHistory={onOpenEditHistory}
              onDeleteComment={onDeleteComment}
              onLikeComment={onLikeComment}
              onRepostComment={onRepostComment}
              onBookmarkComment={onBookmarkComment}
              onQuoteComment={onQuoteComment}
              onShareComment={onShareComment}
              onOpenProfile={onOpenProfile}
              onSearchHashtag={onSearchHashtag}
              onOpenCommunity={onOpenCommunity}
              onOpenUrl={onOpenUrl}
              onToast={onToast}
              highlightedCommentId={highlightedCommentId}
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
  isLoading = false,
  currentUserId,
  currentUserHandle = '',
  showSearch,
  openPostId,
  initialFocusCommentId = null,
  focusCommentNonce = 0,
  initialOpenCommunityPage = null,
  rankingSignals,
  rankingEpoch = 0,
  onClearInitialCommunityPage,
  onOpenPost,
  onOpenPostAnalytics,
  onOpenProfile,
  onSearchHashtag,
  onComposeInCommunity,
  onVote,
  onToggleJoin,
  onAddComment,
  onDeleteComment,
  onToggleCommentLike,
  onToggleCommentRepost,
  onToggleCommentBookmark,
  onQuoteComment,
  onShareComment,
  onToggleBookmarkSquad,
  onDeletePost,
  onEditPost,
  onEditComment,
  onOpenEditHistory,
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
  const [commFlairs, setCommFlairs] = useState<CommunityFlair[]>([]);
  const [commRequireFlair, setCommRequireFlair] = useState(false);
  const [commIsMod, setCommIsMod] = useState(false);
  const [selectedFlairFilter, setSelectedFlairFilter] = useState<string | null>(null);
  const [showManageFlairsModal, setShowManageFlairsModal] = useState(false);

  const openCommunityPage = (slug: string, initialFlairFilter?: string | null) => {
    const clean = slug.trim().toLowerCase();
    const norm = clean.startsWith('k/') ? clean : `k/${clean}`;
    setOpenCommunitySlug(norm);
    setCommunityTab('posts');
    setShowRulesExpanded(false);
    setSelectedFlairFilter(initialFlairFilter ?? null);
  };

  useEffect(() => {
    const slug = openCommunitySlug || (selectedBoard !== 'Popular' ? selectedBoard : '');
    if (!slug) {
      setCommFlairs([]);
      setCommRequireFlair(false);
      setCommIsMod(false);
      return;
    }
    let active = true;
    void listCommunityFlairs(slug).then((res) => {
      if (!active) return;
      if (res.ok) {
        setCommFlairs(res.flairs);
        setCommRequireFlair(res.requirePostFlair);
        setCommIsMod(res.isAdmin);
      }
    });
    return () => { active = false; };
  }, [openCommunitySlug, selectedBoard]);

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
  const [commentMediaUrl, setCommentMediaUrl] = useState<string | null>(null);
  const [commentGifEmojiTab, setCommentGifEmojiTab] = useState<'gif' | 'custom' | 'emoji' | null>(null);
  const [commentLinkPreview, setCommentLinkPreview] = useState<LinkPreviewData | null>(null);
  const [commentFetchingPreview, setCommentFetchingPreview] = useState(false);
  const [commentDismissedUrls, setCommentDismissedUrls] = useState<Set<string>>(() => new Set());
  useEffect(() => {
    const detected = extractFirstUrl(commentText);
    if (!detected || !shouldAutoFetchPreview(detected) || commentDismissedUrls.has(detected)) {
      if (!detected) setCommentLinkPreview(null);
      return;
    }
    if (commentLinkPreview?.url === detected) return;
    const ctrl = new AbortController();
    const timer = window.setTimeout(() => {
      setCommentFetchingPreview(true);
      void fetchLinkPreviewClient(detected, ctrl.signal)
        .then((res) => { if (res) setCommentLinkPreview(res); })
        .finally(() => setCommentFetchingPreview(false));
    }, 450);
    return () => {
      window.clearTimeout(timer);
      ctrl.abort();
    };
  }, [commentDismissedUrls, commentLinkPreview?.url, commentText]);
  const [useMask, setUseMask] = useState(false);
  const [commentSort, setCommentSort] = useState<CommentSort>('Best');
  const [showSortSheet, setShowSortSheet] = useState(false);
  const [commentVotes, setCommentVotes] = useState<Record<string, 1 | -1 | 0>>({});
  const [replyTarget, setReplyTarget] = useState<SquadComment | null>(null);
  const [repostCommentTarget, setRepostCommentTarget] = useState<SquadComment | null>(null);
  const [highlightedCommentId, setHighlightedCommentId] = useState<string | null>(null);
  useEffect(() => {
    if (!openPostId || !initialFocusCommentId) return undefined;
    setHighlightedCommentId(initialFocusCommentId);
    const scrollT = window.setTimeout(() => {
      const el = document.querySelector(`[data-squad-comment-id="${initialFocusCommentId}"]`);
      if (el) el.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }, 120);
    const clearT = window.setTimeout(() => {
      setHighlightedCommentId((cur) => (cur === initialFocusCommentId ? null : cur));
    }, 2700);
    return () => {
      window.clearTimeout(scrollT);
      window.clearTimeout(clearT);
    };
  }, [openPostId, initialFocusCommentId, focusCommentNonce]);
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
    ...(currentUserHandle && post.author.toLowerCase() === currentUserHandle.toLowerCase() && onEditPost && isWithinEditWindow(post.createdAt)
      ? [
          {
            label: 'Edit post',
            icon: <PencilSimpleLine size={17} />,
            onClick: () => onEditPost(post),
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

  const squadIdsKey = useMemo(() => posts.map((p) => p.id).join(','), [posts]);
  const savedDesktopScrollYRef = useRef<number>(0);
  const wasPostOpenRef = useRef<boolean>(false);
  const handleOpenPost = (id: string | null) => {
    if (id && !openPostId && typeof window !== 'undefined' && window.innerWidth >= 768) {
      savedDesktopScrollYRef.current = window.scrollY || 0;
    }
    onOpenPost(id);
  };

  useEffect(() => {
    if (typeof window === 'undefined' || window.innerWidth < 768) return;
    if (openPostId && !wasPostOpenRef.current) {
      if (savedDesktopScrollYRef.current === 0 && window.scrollY > 0) {
        savedDesktopScrollYRef.current = window.scrollY;
      }
      wasPostOpenRef.current = true;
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

  const orderedSquadIds = useMemo(() => {
    const base = posts.filter((p) => {
      if (hiddenIds.includes(p.id) || mutedCommunities.includes(p.community)) return false;
      if (rankingSignals?.hiddenPostIds?.has(p.id)) return false;
      const boardOk = selectedBoard === 'Popular' || p.community === selectedBoard;
      const qOk =
        !query.trim() ||
        p.title.toLowerCase().includes(query.toLowerCase()) ||
        p.community.toLowerCase().includes(query.toLowerCase());
      return boardOk && qOk;
    });
    const netOf = (p: SquadPost) => p.score - (p.downvotes || 0);
    if (sortBy === 'top') return base.slice().sort((a, b) => netOf(b) - netOf(a)).map((p) => p.id);
    if (sortBy === 'new') {
      return base
        .slice()
        .sort((a, b) => {
          const aNow = a.timeAgo === 'now' ? 1 : 0;
          const bNow = b.timeAgo === 'now' ? 1 : 0;
          if (aNow !== bNow) return bNow - aNow;
          return a.id < b.id ? 1 : -1;
        })
        .map((p) => p.id);
    }
    if (sortBy === 'rising') {
      return base
        .slice()
        .sort((a, b) => {
          const aNow = a.timeAgo === 'now' ? 1 : 0;
          const bNow = b.timeAgo === 'now' ? 1 : 0;
          return (bNow * 10000 + ((b.replyCount ?? b.comments.length) + (b.reposts ?? 0)) * 2 + netOf(b) / 4) -
            (aNow * 10000 + ((a.replyCount ?? a.comments.length) + (a.reposts ?? 0)) * 2 + netOf(a) / 4);
        })
        .map((p) => p.id);
    }
    const scores = rankSquadsV16Batch(
      base.map((p) => {
        const up = Math.max(0, p.score);
        const down = Math.max(0, p.downvotes || 0);
        const topics = inferPostTopics(p.flair, p.community, `${p.title} ${p.body}`);
        const { interestOverlap, topicWeight } = rankingSignals
          ? computeTopicAffinityInputs(rankingSignals, topics)
          : { interestOverlap: 0, topicWeight: 0 };
        const joinedBoost = rankingSignals?.joinedSquads.has(p.community.toLowerCase()) || p.joined ? 0.65 : 0;
        return {
          upvotes: up,
          downvotes: down,
          comments: p.replyCount ?? p.comments.length,
          dwellSecs: (p.avgDwellMs ?? 0) / 1000,
          interestMatch: interestOverlap * 0.5 + topicWeight * 0.5 + joinedBoost,
          ageHours: parseRelativeAgeHours(p.timeAgo),
        };
      }),
    );
    return base
      .map((p, i) => ({ id: p.id, score: scores[i] ?? 0, idx: i }))
      .sort((a, b) => b.score - a.score || a.idx - b.idx)
      .map((x) => x.id);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [squadIdsKey, hiddenIds, mutedCommunities, selectedBoard, query, sortBy, rankingEpoch]);

  const visible = useMemo(() => {
    const byId = new Map(posts.map((p) => [p.id, p]));
    return orderedSquadIds.map((id) => byId.get(id)).filter((x): x is SquadPost => Boolean(x));
  }, [orderedSquadIds, posts]);

  const squadFeedVirtual = useVirtualList({
    count: visible.length,
    estimateSize: 220,
    overscan: 6,
    enabled: !openPostId && !openCommunitySlug,
  });

  const squadByIdRef = useRef<Map<string, SquadPost>>(new Map());
  useEffect(() => {
    const m = new Map<string, SquadPost>();
    for (const p of posts) m.set(p.id, p);
    squadByIdRef.current = m;
  }, [posts]);

  useEffect(() => {
    if (openPostId || typeof IntersectionObserver === 'undefined') return undefined;
    const root = squadFeedVirtual.containerRef.current;
    if (!root) return undefined;
    const obs = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          const sid = (entry.target as HTMLElement).dataset.squadId;
          if (!sid) continue;
          if (entry.isIntersecting && entry.intersectionRatio >= 0.5) {
            const sp = squadByIdRef.current.get(sid);
            kruzFeedTelemetry.onCardEnter(sid, sp?.author, sp ? inferPostTopics(sp.flair, sp.community, `${sp.title} ${sp.body}`) : []);
          } else {
            kruzFeedTelemetry.onCardExit(sid);
          }
        }
      },
      { threshold: [0.5] },
    );
    const nodes = root.querySelectorAll('[data-squad-id]');
    nodes.forEach((n) => obs.observe(n));
    return () => {
      nodes.forEach((n) => {
        const id = (n as HTMLElement).dataset.squadId;
        if (id) kruzFeedTelemetry.onCardExit(id);
      });
      obs.disconnect();
    };
  }, [orderedSquadIds, openPostId, squadFeedVirtual.startIndex, squadFeedVirtual.endIndex]);

  useEffect(() => {
    if (!openPostId) return undefined;
    const p = posts.find((x) => x.id === openPostId);
    kruzFeedTelemetry.onDetailOpen(openPostId, p?.author, p ? inferPostTopics(p.flair, p.community, `${p.title} ${p.body}`) : []);
    return () => {
      kruzFeedTelemetry.onDetailClose(openPostId);
    };
  }, [openPostId, posts]);

  const activePost = posts.find((p) => p.id === openPostId) || null;

  const submitComment = () => {
    if (!activePost || (!commentText.trim() && !commentMediaUrl)) return;
    if (commentText.trim()) trackEmojiUsageInText(commentText);
    onAddComment(activePost.id, commentText.trim(), useMask, replyTarget?.id, commentLinkPreview, commentMediaUrl);
    setCommentText('');
    setCommentMediaUrl(null);
    setCommentLinkPreview(null);
    setCommentDismissedUrls(new Set());
    setReplyTarget(null);
  };

  const handleVoteComment = (id: string, dir: 1 | -1) => {
    setCommentVotes((prev) => {
      const cur = (prev[id] ?? 0) as -1 | 0 | 1;
      return { ...prev, [id]: nextSquadVote(cur, dir) };
    });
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
                {(activePost.editedAt || (activePost.editCount ?? 0) > 0) && onOpenEditHistory && (
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      onOpenEditHistory('post', activePost.id, 'Squad post edit history');
                    }}
                    style={{ fontSize: 11.5, color: 'var(--ink-muted)', textDecoration: 'underline', textUnderlineOffset: 2, padding: 0, background: 'transparent', border: 'none', cursor: 'pointer', flexShrink: 0 }}
                  >
                    Edited
                  </button>
                )}
              </button>
              {activePost.flair && activePost.flair.trim() && activePost.flair.trim().toLowerCase() !== 'null' && (
                <FlairPill
                  name={activePost.flair.trim()}
                  bgColor={isAnonFlair ? '#FF4F04' : activePost.flairColor}
                  textColor={isAnonFlair ? '#FFFFFF' : activePost.flairTextColor}
                  onClick={() => {
                    const slug = activePost.community;
                    const fn = activePost.flair.trim();
                    onOpenPost(null);
                    openCommunityPage(slug, fn);
                  }}
                />
              )}
            </div>
            <h1 style={{ margin: 0, fontSize: 19, fontWeight: 700, lineHeight: 1.3, letterSpacing: '-0.02em' }}>
              {activePost.title}
            </h1>
            {(() => {
              const sqBody = activePost.linkPreview ? stripPreviewUrlFromText(activePost.body, activePost.linkPreview) : activePost.body;
              return (
                <>
                  {sqBody ? (
                    <p style={{ margin: 0, fontSize: 14.5, lineHeight: 1.48, color: 'var(--ink-secondary)' }}>
                      <RichText
                        text={sqBody}
                        onMentionClick={(h) => (onOpenProfile ? onOpenProfile(h) : onToast(`@${h}`))}
                        onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast(`#${t}`))}
                        onCommunityClick={(s) => { onOpenPost(null); openCommunityPage(s); }}
                        onUrlClick={onOpenUrl}
                      />
                    </p>
                  ) : null}
                  {activePost.linkPreview && (
                    <LinkPreviewCard preview={activePost.linkPreview} onOpen={onOpenUrl} />
                  )}
                </>
              );
            })()}
            {activePost.mediaItems?.length ? (
              <div style={{ margin: '2px 0 0' }}>
                <MediaGrid
                  media={activePost.mediaItems}
                  maxHeight={240}
                  onOpenMedia={(items, idx) =>
                    onOpenMedia?.(items, idx, {
                      postId: activePost.id,
                      authorName: activePost.anonymousMask ? 'Anonymous' : activePost.community,
                      authorHandle: activePost.anonymousMask ? '' : activePost.author,
                      authorAvatarUrl: activePost.anonymousMask ? undefined : (activePost.authorAvatarUrl || activePost.communityAvatarUrl),
                      authorAvatarShape: !activePost.anonymousMask && activePost.authorAvatarShape === 'square' ? 'square' : 'circle',
                      authorVerified: !activePost.anonymousMask && Boolean(activePost.authorVerified),
                      authorIsOrg: !activePost.anonymousMask && Boolean(activePost.authorIsOrg),
                      authorIsGov: !activePost.anonymousMask && Boolean(activePost.authorIsGov),
                      affiliatedOrg: activePost.anonymousMask ? undefined : activePost.affiliatedOrg,
                      affiliatedOrgAvatarUrl: activePost.anonymousMask ? undefined : activePost.affiliatedOrgAvatarUrl,
                      caption: activePost.title,
                      likes: activePost.score,
                      reposts: activePost.reposts,
                      replies: totalCount,
                      liked: activePost.userVote === 1,
                      reposted: Boolean(activePost.reposted),
                      bookmarked: Boolean(activePost.bookmarked),
                    })
                  }
                />
              </div>
            ) : activePost.imageUrl ? (
              <div
                className="x-media-frame"
                style={{ margin: '2px 0 0', cursor: 'pointer' }}
                onClick={(e) => {
                  e.stopPropagation();
                  onOpenMedia?.([{ url: activePost.imageUrl!, type: 'image' }], 0, {
                    postId: activePost.id,
                    authorName: activePost.anonymousMask ? 'Anonymous' : activePost.community,
                    authorHandle: activePost.anonymousMask ? '' : activePost.author,
                    authorAvatarUrl: activePost.anonymousMask ? undefined : (activePost.authorAvatarUrl || activePost.communityAvatarUrl),
                    authorAvatarShape: !activePost.anonymousMask && activePost.authorAvatarShape === 'square' ? 'square' : 'circle',
                    authorVerified: !activePost.anonymousMask && Boolean(activePost.authorVerified),
                    authorIsOrg: !activePost.anonymousMask && Boolean(activePost.authorIsOrg),
                    authorIsGov: !activePost.anonymousMask && Boolean(activePost.authorIsGov),
                    affiliatedOrg: activePost.anonymousMask ? undefined : activePost.affiliatedOrg,
                    affiliatedOrgAvatarUrl: activePost.anonymousMask ? undefined : activePost.affiliatedOrgAvatarUrl,
                    caption: activePost.title,
                    likes: activePost.score,
                    reposts: activePost.reposts,
                    replies: totalCount,
                    liked: activePost.userVote === 1,
                    reposted: Boolean(activePost.reposted),
                    bookmarked: Boolean(activePost.bookmarked),
                  });
                }}
              >
                <img src={activePost.imageUrl} alt="" />
              </div>
            ) : null}
            <div className="r-actions" style={{ marginTop: 4 }}>
              <div className="r-actions-scroll">
                <div className={`r-vote-pill ${voteClass}`} style={{ height: 34 }}>
                  <button className="r-vote-btn" onClick={() => onVote(activePost.id, 1)} aria-label="Upvote">
                    <VoteUpGlyph size={15} active={activePost.userVote === 1} />
                  </button>
                  <span className="r-vote-count">{formatVoteScore(activePost.score)}</span>
                  <button className="r-vote-btn" onClick={() => onVote(activePost.id, -1)} aria-label="Downvote">
                    <VoteDownGlyph size={15} active={activePost.userVote === -1} />
                  </button>
                </div>
                <button className="r-pill" style={{ height: 34, fontVariantNumeric: 'tabular-nums' }} onClick={() => setReplyTarget(null)}>
                  <ChatCircle size={14.5} />
                  {fmtCompactCount(totalCount)}
                </button>
                <button
                  type="button"
                  className="r-pill"
                  onClick={() => onOpenRepostMenu?.(activePost)}
                  style={{
                    height: 34,
                    gap: 3.5,
                    fontVariantNumeric: 'tabular-nums',
                    background: activePost.reposted ? 'rgba(16,185,129,0.14)' : undefined,
                    color: activePost.reposted ? 'var(--emerald)' : undefined,
                  }}
                  aria-label="Repost or quote"
                >
                  <Repeat size={14} weight={activePost.reposted ? 'bold' : 'regular'} />
                  {fmtCompactCount(activePost.reposts ?? 0)}
                </button>
                {onOpenPostMarket && (
                  <button
                    type="button"
                    className="r-pill"
                    onClick={() => onOpenPostMarket(activePost)}
                    style={{ height: 34, gap: 3.5 }}
                    aria-label="Open KZ post market"
                  >
                    <KzCoinMark size={12} />
                    KZ
                  </button>
                )}
                {!opIsAnon && currentUserHandle && activePost.author.toLowerCase() === currentUserHandle.toLowerCase() && onOpenPostAnalytics && (
                  <button
                    type="button"
                    className="r-pill"
                    onClick={() => onOpenPostAnalytics(activePost.id)}
                    style={{ height: 34, gap: 3.5, fontVariantNumeric: 'tabular-nums' }}
                    aria-label="View post activity"
                    title="View post activity"
                  >
                    <ViewsGlyph size={13.5} />
                    {fmtCompactCount(activePost.views ?? 0)}
                  </button>
                )}
              </div>
              <button className="r-pill r-share-btn" style={{ height: 34, width: 36, minWidth: 36 }} onClick={() => onOpenShareSheet?.(activePost)} aria-label="Share">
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
                    currentUserId={currentUserId}
                    currentUserHandle={currentUserHandle}
                    votes={commentVotes}
                    onVoteComment={handleVoteComment}
                    onReply={(target) => setReplyTarget(target)}
                    onEditComment={onEditComment ? (target) => onEditComment(activePost.id, target) : undefined}
                    onOpenEditHistory={onOpenEditHistory ? (target) => onOpenEditHistory('comment', target.id, 'Comment edit history') : undefined}
                    onDeleteComment={onDeleteComment ? (target) => {
                      onDeleteComment(activePost.id, target.id, target.body);
                      if (replyTarget?.id === target.id) setReplyTarget(null);
                    } : undefined}
                    onLikeComment={(cid) => onToggleCommentLike?.(activePost.id, cid)}
                    onRepostComment={(cid) => onToggleCommentRepost?.(activePost.id, cid)}
                    onBookmarkComment={(cid) => onToggleCommentBookmark?.(activePost.id, cid)}
                    onQuoteComment={onQuoteComment ? (target) => setRepostCommentTarget(target) : undefined}
                    onShareComment={onShareComment ? (target) => onShareComment(activePost, target) : undefined}
                    onOpenProfile={onOpenProfile}
                    onSearchHashtag={onSearchHashtag}
                    onOpenCommunity={(s) => { onOpenPost(null); openCommunityPage(s); }}
                    onOpenUrl={onOpenUrl}
                    onToast={onToast}
                    highlightedCommentId={highlightedCommentId}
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
          {commentFetchingPreview && !commentLinkPreview && (
            <div style={{ fontSize: 11.5, color: 'var(--ink-muted)', padding: '0 4px' }}>Loading link preview...</div>
          )}
          {commentLinkPreview && (
            <LinkPreviewCard
              preview={commentLinkPreview}
              compact
              onRemove={() => {
                const typed = extractFirstUrl(commentText);
                setCommentDismissedUrls((prev) => {
                  const next = new Set(prev);
                  next.add(commentLinkPreview.url);
                  if (typed) next.add(typed);
                  return next;
                });
                setCommentLinkPreview(null);
              }}
            />
          )}
          {replyTarget && (
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12, color: 'var(--ink-muted)', padding: '0 4px' }}>
              <span>Replying to <strong style={{ color: 'var(--brand)', fontWeight: 600 }}>u/{replyTarget.author}</strong></span>
              <button onClick={() => setReplyTarget(null)} aria-label="Cancel reply" style={{ color: 'var(--ink-muted)' }}>
                <X size={13} weight="bold" />
              </button>
            </div>
          )}
          {commentMediaUrl && (
            <div style={{ position: 'relative', display: 'inline-flex', width: 'fit-content', marginBottom: 4 }}>
              <img src={commentMediaUrl} alt="" style={{ height: 58, borderRadius: 10, objectFit: 'cover' }} />
              <button
                type="button"
                onClick={() => setCommentMediaUrl(null)}
                style={{ position: 'absolute', top: 4, right: 4, width: 20, height: 20, borderRadius: '50%', background: 'rgba(0,0,0,0.76)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                aria-label="Remove GIF"
              >
                <X size={12} weight="bold" />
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
              <RichEmojiInput
                singleLine
                style={{ flex: 1, minWidth: 0, background: 'transparent', border: 'none', outline: 'none', fontSize: 14, color: 'var(--ink-primary)' }}
                placeholder={useMask ? 'Add anonymous comment...' : 'Add a comment...'}
                value={commentText}
                onChange={(next) => setCommentText(next)}
                onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); submitComment(); } }}
              />
              <button
                type="button"
                onClick={() => setCommentText((prev) => `${prev}${prev && !prev.endsWith(' ') ? ' ' : ''}@`)}
                aria-label="Mention someone"
                style={{ color: 'var(--ink-secondary)', display: 'inline-flex' }}
              >
                <At size={17} />
              </button>
              <button
                type="button"
                onClick={() => setCommentGifEmojiTab((v) => (v === 'gif' ? null : 'gif'))}
                aria-label="Send GIF"
                style={{ color: commentGifEmojiTab === 'gif' ? 'var(--brand)' : 'var(--ink-secondary)', display: 'inline-flex', alignItems: 'center', fontSize: 10, fontWeight: 800, padding: '2px 4px', borderRadius: 4, border: '1px solid currentColor', lineHeight: 1 }}
              >
                GIF
              </button>
              <button
                type="button"
                onClick={() => setCommentGifEmojiTab((v) => (v === 'custom' ? null : 'custom'))}
                aria-label="Custom emojis"
                style={{ color: commentGifEmojiTab === 'custom' || commentGifEmojiTab === 'emoji' ? 'var(--brand)' : 'var(--ink-secondary)', display: 'inline-flex' }}
              >
                <Smiley size={17} weight={commentGifEmojiTab === 'custom' || commentGifEmojiTab === 'emoji' ? 'fill' : 'regular'} />
              </button>
            </div>
            <button
              type="button"
              disabled={!commentText.trim() && !commentMediaUrl}
              onClick={submitComment}
              className={`k-send-circle ${commentText.trim() || commentMediaUrl ? 'active' : ''}`}
              aria-label="Post comment"
            >
              <ArrowUp size={16} weight="bold" />
            </button>
          </div>
          {(() => {
            const scq = activeEmojiShortcodeQuery(commentText);
            return scq ? (
              <EmojiShortcodeSuggestions
                query={scq}
                onSelect={(em) => setCommentText((t) => insertEmojiToken(t, em))}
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
                setCommentText((t) => t + emText);
                setCommentGifEmojiTab(null);
              }}
              onClose={() => setCommentGifEmojiTab(null)}
            />
          )}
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

        {repostCommentTarget && (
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
                    onToggleCommentRepost?.(activePost.id, repostCommentTarget.id);
                    setRepostCommentTarget(null);
                  }}
                >
                  <Repeat size={21} weight={repostCommentTarget.reposted ? 'bold' : 'regular'} />
                  {repostCommentTarget.reposted ? 'Undo repost' : 'Repost'}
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
                      onQuoteComment(activePost, target);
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

  // Full-Screen Community Page (Banner, info, rules, Posts & live Members tabs)
  if (openCommunitySlug) {
    const comm = commBySlug.get(openCommunitySlug) || communities.find((c) => c.slug.toLowerCase() === openCommunitySlug.toLowerCase()) || null;
    const allCommPosts = posts.filter((p) => p.community.toLowerCase() === openCommunitySlug.toLowerCase());
    const commPosts = selectedFlairFilter
      ? allCommPosts.filter((p) => (p.flair || '').trim().toLowerCase() === selectedFlairFilter.trim().toLowerCase())
      : allCommPosts;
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
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <button
                  type="button"
                  className="r-join-btn"
                  aria-label="Share community link"
                  title="Share community link"
                  style={{ height: 34, width: 34, padding: 0, display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}
                  onClick={() => void nativeShareUrl({
                    title: `${commName} (${openCommunitySlug}) on Kruz`,
                    text: comm?.description || `Join ${openCommunitySlug} on Kruz`,
                    url: communityShareUrl(openCommunitySlug),
                    onToast,
                  })}
                >
                  <ShareFat size={14} weight="bold" />
                </button>
                {(comm?.isAdmin || commIsMod) && (
                  <>
                    <button
                      type="button"
                      className="r-join-btn"
                      style={{ height: 34, padding: '0 12px', fontSize: 12.5, fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 5 }}
                      onClick={() => setShowManageFlairsModal(true)}
                    >
                      <Tag size={13} weight="bold" /> Tags
                    </button>
                    <button
                      type="button"
                      className="r-join-btn"
                      style={{ height: 34, padding: '0 14px', fontSize: 12.5, fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 5 }}
                      onClick={() => setEditingCommunity(comm)}
                    >
                      <PencilSimpleLine size={13} weight="bold" /> Edit
                    </button>
                  </>
                )}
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
            {comm && Array.isArray(comm.rules) && comm.rules.length > 0 && (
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
              Posts ({allCommPosts.length})
            </button>
            <button
              type="button"
              className={`profile-pill-tab ${communityTab === 'members' ? 'active' : ''}`}
              onClick={() => setCommunityTab('members')}
            >
              Members ({commCount})
            </button>
          </div>

          {communityTab === 'posts' && Array.isArray(commFlairs) && commFlairs.length > 0 && (
            <div className="h-scroll" style={{ padding: '0 16px 10px', gap: 6 }}>
              <button
                type="button"
                className={`r-chip ${!selectedFlairFilter ? 'active' : ''}`}
                style={{ height: 28, fontSize: 12 }}
                onClick={() => setSelectedFlairFilter(null)}
              >
                All
              </button>
              {commFlairs.map((fl) => {
                const active = selectedFlairFilter?.toLowerCase() === fl.name.toLowerCase();
                return (
                  <button
                    key={fl.id}
                    type="button"
                    onClick={() => setSelectedFlairFilter(active ? null : fl.name)}
                    style={{ padding: 0, border: 'none', background: 'transparent', cursor: 'pointer', flexShrink: 0 }}
                  >
                    <FlairPill
                      name={fl.name}
                      bgColor={fl.bg_color}
                      textColor={fl.text_color}
                      emoji={fl.emoji}
                      modOnly={fl.mod_only}
                      outlined={!active}
                    />
                  </button>
                );
              })}
            </div>
          )}

          {communityTab === 'posts' ? (
            commPosts.length === 0 ? (
              <div style={{ padding: 36, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>
                {selectedFlairFilter ? `No posts tagged "${selectedFlairFilter}" yet.` : `No posts in ${openCommunitySlug} yet.`}
              </div>
            ) : (
              commPosts.map((post) => (
                <SquadPostCard
                  key={post.id}
                  post={post}
                  allSquads={posts}
                  communities={communities}
                  currentUserHandle={currentUserHandle}
                  hideJoinButton
                  menuItems={buildSquadMenuItems(post)}
                  onOpenPost={onOpenPost}
                  onOpenPostAnalytics={onOpenPostAnalytics}
                  onEditPost={onEditPost}
                  onOpenEditHistory={onOpenEditHistory ? (s) => onOpenEditHistory('post', s.id, 'Squad post edit history') : undefined}
                  onOpenCommunity={(slug) => openCommunityPage(slug)}
                  onClickFlair={(_slug, fn) => setSelectedFlairFilter((cur) => (cur?.toLowerCase() === fn.toLowerCase() ? null : fn))}
                  onOpenProfile={onOpenProfile}
                  onSearchHashtag={onSearchHashtag}
                  onOpenUrl={onOpenUrl}
                  onVote={onVote}
                  onToggleJoin={onToggleJoin}
                  onOpenRepostMenu={onOpenRepostMenu}
                  onOpenPostMarket={onOpenPostMarket}
                  onOpenShareSheet={onOpenShareSheet}
                  onUncrosspost={onUncrosspost}
                  onOpenMedia={onOpenMedia}
                  onToast={onToast}
                />
              ))
            )
          ) : loadingMembers ? (
            <div style={{ padding: 36, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>Loading members...</div>
          ) : communityMembers.length === 0 ? (
            <div style={{ padding: 36, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>No members listed yet.</div>
          ) : (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 10, padding: '4px 14px 0' }}>
              {communityMembers.map((m) => {
                const canManage = Boolean(
                  comm?.isAdmin &&
                  m.role !== 'owner' &&
                  m.userId &&
                  (!currentUserHandle || m.handle.toLowerCase() !== currentUserHandle.toLowerCase()),
                );
                return (
                  <div
                    key={m.userId || m.handle}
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
                      cursor: 'pointer',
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
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6 }} onClick={(e) => e.stopPropagation()}>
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
                      {canManage && (
                        <select
                          aria-label={`Change role for @${m.handle}`}
                          value={m.role || 'member'}
                          onChange={async (e) => {
                            const nextRole = e.target.value as 'admin' | 'mod' | 'vip' | 'member' | 'remove';
                            if (nextRole === 'remove' && !window.confirm(`Remove @${m.handle} from ${openCommunitySlug}?`)) return;
                            const res = await setCommunityMemberRole(openCommunitySlug, m.userId, nextRole);
                            if (res.ok) {
                              setCommunityMembers((prev) =>
                                nextRole === 'remove'
                                  ? prev.filter((row) => row.userId !== m.userId)
                                  : prev.map((row) => (row.userId === m.userId ? { ...row, role: nextRole } : row)),
                              );
                              onToast?.(nextRole === 'remove' ? `Removed @${m.handle}` : `@${m.handle} is now ${nextRole}`);
                            } else {
                              onToast?.(res.error || 'Could not update role');
                            }
                          }}
                          style={{
                            height: 26,
                            padding: '0 8px',
                            borderRadius: 99,
                            background: 'var(--bg-input)',
                            color: 'var(--ink-primary)',
                            border: '1px solid var(--border-hairline)',
                            fontSize: 11,
                            fontWeight: 700,
                            cursor: 'pointer',
                          }}
                        >
                          <option value="admin">Admin</option>
                          <option value="mod">Mod</option>
                          <option value="vip">VIP</option>
                          <option value="member">Member</option>
                          <option value="remove">Remove</option>
                        </select>
                      )}
                    </div>
                  </div>
                );
              })}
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
              {Array.isArray(activeComm.rules) && activeComm.rules.length > 0 && (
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

      {isLoading && visible.length === 0 ? (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10, padding: '6px 0 24px' }}>
          {communities.length === 0 && <SquadCommunityChipsSkeleton />}
          <SquadThreadSkeleton withMedia />
          <SquadThreadSkeleton />
          <SquadThreadSkeleton withMedia />
        </div>
      ) : visible.length === 0 ? (
        <div style={{ padding: '56px 28px', textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14, display: 'flex', flexDirection: 'column', gap: 8, alignItems: 'center' }}>
          <strong style={{ color: 'var(--ink-primary)', fontSize: 17 }}>{selectedBoard === 'Popular' ? 'No Squads yet' : `No posts in ${selectedBoard} yet`}</strong>
          <span>{selectedBoard === 'Popular' ? 'Create a community for your campus, club, or topic.' : 'Start the first discussion in this community.'}</span>
          {selectedBoard === 'Popular' && (
            <button type="button" className="composer-cta" style={{ marginTop: 6 }} onClick={() => setShowCreateCommunity(true)}>
              Create community
            </button>
          )}
        </div>
      ) : (
        <div ref={squadFeedVirtual.containerRef}>
          {squadFeedVirtual.paddingTop > 0 && <div style={{ height: squadFeedVirtual.paddingTop }} aria-hidden="true" />}
          {visible.slice(squadFeedVirtual.startIndex, squadFeedVirtual.endIndex).map((post, sliceIdx) => {
            const realIdx = squadFeedVirtual.startIndex + sliceIdx;
            return (
              <div key={post.id} data-squad-id={post.id} ref={squadFeedVirtual.measureElement(realIdx)}>
                <SquadPostCard
                  post={post}
                  allSquads={posts}
                  communities={communities}
                  currentUserHandle={currentUserHandle}
                  menuItems={buildSquadMenuItems(post)}
                  onOpenPost={handleOpenPost}
                  onOpenPostAnalytics={onOpenPostAnalytics}
                  onEditPost={onEditPost}
                  onOpenEditHistory={onOpenEditHistory ? (s) => onOpenEditHistory('post', s.id, 'Squad post edit history') : undefined}
                  onOpenCommunity={(slug) => openCommunityPage(slug)}
                  onClickFlair={(slug, fn) => openCommunityPage(slug, fn)}
                  onOpenProfile={onOpenProfile}
                  onSearchHashtag={onSearchHashtag}
                  onOpenUrl={onOpenUrl}
                  onVote={(pid, dir) => {
                    kruzFeedTelemetry.onLearn(post.author, inferPostTopics(post.flair, post.community, `${post.title} ${post.body}`), dir > 0 ? 4000 : 800, dir < 0, dir > 0);
                    onVote(pid, dir);
                  }}
                  onToggleJoin={onToggleJoin}
                  onOpenRepostMenu={onOpenRepostMenu}
                  onOpenPostMarket={onOpenPostMarket}
                  onOpenShareSheet={onOpenShareSheet}
                  onUncrosspost={onUncrosspost}
                  onOpenMedia={onOpenMedia}
                  onToast={onToast}
                />
              </div>
            );
          })}
          {squadFeedVirtual.paddingBottom > 0 && <div style={{ height: squadFeedVirtual.paddingBottom }} aria-hidden="true" />}
        </div>
      )}
      {showManageFlairsModal && (openCommunitySlug || selectedBoard !== 'Popular') && (
        <ManageCommunityFlairsModal
          communitySlug={openCommunitySlug || selectedBoard}
          initialFlairs={commFlairs}
          initialRequirePostFlair={commRequireFlair}
          onUpdated={(nextFlairs, nextReq) => {
            setCommFlairs(nextFlairs);
            setCommRequireFlair(nextReq);
          }}
          onToast={onToast}
          onClose={() => setShowManageFlairsModal(false)}
        />
      )}
    </div>
  );
}
