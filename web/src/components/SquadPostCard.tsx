import { memo } from 'react';
import {
  BookmarkSimple,
  ChatCircle,
  EyeSlash,
  Flag,
  PencilSimple,
  Repeat,
  ShareFat,
  X,
} from '@phosphor-icons/react';
import type { CommunityItem, PostMediaItem, SquadComment, SquadPost } from '../types';
import { recordPostAnalyticsEvent } from '../services/kruzApi';
import { fmtCompactCount } from '../utils/formatCount';
import { isWithinEditWindow } from '../utils/editWindow';
import { Avatar } from './Avatar';
import { AffiliateBadge, KzCoinMark, VerifiedSeal, ViewsGlyph, VoteDownGlyph, VoteUpGlyph } from './Icons';
import { KruzMoreMenu, type KruzMenuAction } from './KruzMoreMenu';
import { MediaGrid } from './MediaGrid';
import { LinkPreviewCard } from './LinkPreviewCard';
import { RichText } from './RichText';
import { stripPreviewUrlFromText } from '../utils/linkPreview';

export function countSquadCommentsTree(c: SquadComment): number {
  return 1 + (c.children ? c.children.reduce((s, ch) => s + countSquadCommentsTree(ch), 0) : 0);
}

/** Reddit-style compact vote formatter: visual floor at 0, K/M/B safe. */
export function formatVoteScore(score: number): string {
  return fmtCompactCount(score);
}

export interface SquadPostCardProps {
  post: SquadPost;
  allSquads?: SquadPost[];
  communities?: CommunityItem[];
  currentUserHandle?: string;
  hideJoinButton?: boolean;
  menuItems?: KruzMenuAction[];
  onOpenPost?: (postId: string) => void;
  onOpenCommunity?: (slug: string) => void;
  onClickFlair?: (communitySlug: string, flairName: string) => void;
  onOpenProfile?: (handle: string) => void;
  onSearchHashtag?: (tag: string) => void;
  onOpenUrl?: (url: string) => void;
  onVote?: (postId: string, dir: 1 | -1) => void;
  onToggleJoin?: (postId: string) => void;
  onToggleBookmark?: (postId: string) => void;
  onOpenRepostMenu?: (post: SquadPost) => void;
  onOpenPostMarket?: (post: SquadPost) => void;
  onOpenPostAnalytics?: (postId: string) => void;
  onOpenShareSheet?: (post: SquadPost) => void;
  onUncrosspost?: (post: SquadPost) => void;
  onEditPost?: (post: SquadPost) => void;
  onOpenEditHistory?: (post: SquadPost) => void;
  onDeletePost?: (postId: string) => void;
  onOpenMedia?: (
    items: PostMediaItem[],
    initialIndex: number,
    meta?: Omit<import('./MediaLightbox').MediaLightboxPayload, 'items' | 'initialIndex'>,
  ) => void;
  onToast?: (msg: string) => void;
}

export const SquadPostCard = memo(function SquadPostCard({
  post,
  allSquads = [],
  communities = [],
  currentUserHandle = '',
  hideJoinButton = false,
  menuItems,
  onOpenPost,
  onOpenCommunity,
  onClickFlair,
  onOpenProfile,
  onSearchHashtag,
  onOpenUrl,
  onVote,
  onToggleJoin,
  onToggleBookmark,
  onOpenRepostMenu,
  onOpenPostMarket,
  onOpenPostAnalytics,
  onOpenShareSheet,
  onUncrosspost,
  onEditPost,
  onOpenEditHistory,
  onDeletePost,
  onOpenMedia,
  onToast,
}: SquadPostCardProps) {
  const voteClass = post.userVote === 1 ? 'up' : post.userVote === -1 ? 'down' : '';
  const count = Math.max(post.replyCount ?? 0, post.comments.reduce((s, c) => s + countSquadCommentsTree(c), 0));
  const pAnon = Boolean(post.anonymousMask) || (post.flair || '').trim().toLowerCase() === 'anonymous';
  const cleanFlair =
    post.flair && post.flair.trim() && post.flair.trim().toLowerCase() !== 'null'
      ? post.flair.trim()
      : '';
  const matchedComm = communities.find(
    (c) => c.slug.toLowerCase() === post.community.toLowerCase(),
  );
  const feedCommImg = post.communityAvatarUrl || matchedComm?.avatarUrl;
  const commBg = matchedComm?.accentColor || post.communityColor || '#2C2C32';
  const commMono = post.community.replace(/^k\//i, '').slice(0, 2).toUpperCase() || 'k/';
  const pShape = !pAnon && (post.authorAvatarShape === 'square' || post.authorIsOrg) ? 'square' : 'circle';
  const isOwn =
    !pAnon &&
    Boolean(currentUserHandle) &&
    post.author.toLowerCase() === currentUserHandle.replace(/^@+/, '').toLowerCase();

  const resolvedMenuItems: KruzMenuAction[] =
    menuItems ?? [
      ...(onToggleBookmark
        ? [
            {
              label: post.bookmarked ? 'Remove bookmark' : 'Bookmark',
              icon: <BookmarkSimple size={17} weight={post.bookmarked ? 'fill' : 'regular'} />,
              onClick: () => onToggleBookmark(post.id),
            },
          ]
        : []),
      ...(isOwn && onEditPost && isWithinEditWindow(post.createdAt)
        ? [
            {
              label: 'Edit post',
              icon: <PencilSimple size={17} />,
              onClick: () => onEditPost(post),
            },
          ]
        : []),
      ...(isOwn && onDeletePost
        ? [
            {
              label: 'Delete post',
              icon: <X size={17} weight="bold" />,
              destructive: true,
              onClick: () => {
                onDeletePost(post.id);
                onToast?.('Post deleted');
              },
            },
          ]
        : [
            {
              label: 'Report post',
              icon: <Flag size={17} weight="fill" />,
              destructive: true,
              onClick: () => onToast?.('Report submitted'),
            },
          ]),
    ];

  return (
    <article
      className="r-post"
      style={{ cursor: onOpenPost ? 'pointer' : undefined }}
      onClick={() => onOpenPost?.(post.id)}
    >
      <div className="r-post-meta-row">
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            onOpenCommunity?.(post.community);
          }}
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: 8,
            fontSize: 12.5,
            color: 'var(--ink-secondary)',
            padding: 0,
            textAlign: 'left',
            minWidth: 0,
          }}
        >
          <span className="r-comm-avatar" style={{ background: commBg }}>
            {feedCommImg ? (
              <img src={feedCommImg} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
            ) : (
              commMono
            )}
          </span>
          <span style={{ whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
            <strong style={{ color: 'var(--ink-primary)', fontWeight: 700 }}>{post.community}</strong> · {post.timeAgo}
            {(post.editedAt || (post.editCount ?? 0) > 0) && (
              <>
                {' · '}
                <span
                  role="button"
                  tabIndex={0}
                  onClick={(e) => {
                    e.stopPropagation();
                    onOpenEditHistory?.(post);
                  }}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ' ') {
                      e.stopPropagation();
                      e.preventDefault();
                      onOpenEditHistory?.(post);
                    }
                  }}
                  style={{ color: 'var(--ink-muted)', textDecoration: 'underline', textDecorationStyle: 'dotted', cursor: 'pointer' }}
                >
                  Edited
                </span>
              </>
            )}
          </span>
        </button>
        <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
          {!hideJoinButton && onToggleJoin && (
            <button
              type="button"
              className={`r-join-btn ${post.joined ? 'joined' : ''}`}
              onClick={(e) => {
                e.stopPropagation();
                onToggleJoin(post.id);
              }}
            >
              {post.joined ? 'Joined' : 'Join'}
            </button>
          )}
          <KruzMoreMenu items={resolvedMenuItems} iconSize={18} ariaLabel="Post options" />
        </div>
      </div>

      <button
        type="button"
        onClick={(e) => {
          e.stopPropagation();
          if (!pAnon) {
            const isSelfSq = Boolean(currentUserHandle && post.author.toLowerCase() === currentUserHandle.toLowerCase());
            if (!isSelfSq && post.id) void recordPostAnalyticsEvent(post.id, 'profile_visit');
            onOpenProfile?.(post.author);
          }
        }}
        style={{
          display: 'inline-flex',
          alignItems: 'center',
          gap: 6,
          fontSize: 12,
          color: 'var(--ink-muted)',
          marginTop: 2,
          marginBottom: 4,
          padding: 0,
          alignSelf: 'flex-start',
        }}
      >
        {pAnon ? (
          <span
            style={{
              width: 18,
              height: 18,
              borderRadius: '50%',
              background: 'var(--bg-card)',
              border: '1px solid var(--border-hairline)',
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
              flexShrink: 0,
            }}
          >
            <EyeSlash size={10} weight="bold" color="var(--ink-secondary)" />
          </span>
        ) : (
          <Avatar
            initials={post.author.slice(0, 2).toUpperCase()}
            color="#2C2C32"
            src={post.authorAvatarUrl}
            shape={pShape}
            size={18}
          />
        )}
        <span style={{ color: 'var(--ink-secondary)', fontWeight: 600 }}>u/{post.author}</span>
        {!pAnon && post.authorVerified && (
          <VerifiedSeal
            size={12}
            variant={post.authorIsOrg ? 'org' : post.authorIsGov ? 'gov' : 'premium'}
          />
        )}
        {!pAnon && post.affiliatedOrg && (
          <AffiliateBadge
            orgName={post.affiliatedOrg}
            avatarUrl={post.affiliatedOrgAvatarUrl}
            size={11.5}
          />
        )}
      </button>

      {post.crosspostOriginCommunity && (
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            if (post.crosspostSourceId && allSquads.some((x) => x.id === post.crosspostSourceId)) {
              onOpenPost?.(post.crosspostSourceId);
            }
          }}
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            gap: 5,
            fontSize: 12,
            color: 'var(--ink-muted)',
            marginBottom: 6,
            textAlign: 'left',
          }}
        >
          <Repeat size={13} />
          Crossposted from {post.crosspostOriginCommunity} · u/{post.crosspostOriginAuthor || post.author}
        </button>
      )}
      {post.crosspostedTo && (
        <div
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            gap: 6,
            fontSize: 12.5,
            color: 'var(--ink-muted)',
            marginBottom: 6,
          }}
        >
          <Repeat size={13} />
          <span>Crossposted to {post.crosspostedTo}</span>
          {onUncrosspost && (
            <button
              type="button"
              onClick={(e) => {
                e.stopPropagation();
                onUncrosspost(post);
              }}
              style={{ color: 'var(--brand)', fontWeight: 700, fontSize: 12.5 }}
            >
              Undo
            </button>
          )}
        </div>
      )}

      <h3 className="r-title">{post.title}</h3>
      {cleanFlair && (
        <span
          className="r-flair-pill"
          onClick={(e) => {
            if (!onClickFlair) return;
            e.stopPropagation();
            onClickFlair(post.community, cleanFlair);
          }}
          style={
            post.flairColor && /^#[0-9a-f]{6}$/i.test(post.flairColor)
              ? {
                  background: post.flairColor,
                  color: post.flairTextColor && /^#[0-9a-f]{6}$/i.test(post.flairTextColor) ? post.flairTextColor : '#FFFFFF',
                  cursor: onClickFlair ? 'pointer' : undefined,
                }
              : pAnon
                ? { background: 'rgba(255, 90, 54, 0.14)', color: 'var(--brand)' }
                : onClickFlair
                  ? { cursor: 'pointer' }
                  : undefined
          }
        >
          {cleanFlair}
        </span>
      )}

      {post.mediaItems?.length ? (
        <div style={{ marginTop: 8, marginBottom: 10 }}>
          <MediaGrid
            media={post.mediaItems}
            maxHeight={220}
            onOpenMedia={(items, idx) =>
              onOpenMedia?.(items, idx, {
                postId: post.id,
                authorName: post.anonymousMask ? 'Anonymous' : post.community,
                authorHandle: post.anonymousMask ? '' : post.author,
                authorAvatarUrl: post.anonymousMask ? undefined : (post.authorAvatarUrl || post.communityAvatarUrl),
                authorAvatarShape: !post.anonymousMask && post.authorAvatarShape === 'square' ? 'square' : 'circle',
                authorVerified: !post.anonymousMask && Boolean(post.authorVerified),
                authorIsOrg: !post.anonymousMask && Boolean(post.authorIsOrg),
                authorIsGov: !post.anonymousMask && Boolean(post.authorIsGov),
                affiliatedOrg: post.anonymousMask ? undefined : post.affiliatedOrg,
                affiliatedOrgAvatarUrl: post.anonymousMask ? undefined : post.affiliatedOrgAvatarUrl,
                caption: post.title,
                likes: post.score,
                reposts: post.reposts,
                replies: post.replyCount || post.comments.length,
                liked: post.userVote === 1,
                reposted: Boolean(post.reposted),
                bookmarked: Boolean(post.bookmarked),
              })
            }
          />
        </div>
      ) : post.imageUrl ? (
        <div
          className="x-media-frame"
          style={{ marginTop: 8, marginBottom: 10, cursor: onOpenMedia ? 'pointer' : undefined }}
          onClick={(e) => {
            if (!onOpenMedia) return;
            e.stopPropagation();
            onOpenMedia([{ url: post.imageUrl!, type: 'image' }], 0, {
              postId: post.id,
              authorName: post.anonymousMask ? 'Anonymous' : post.community,
              authorHandle: post.anonymousMask ? '' : post.author,
              authorAvatarUrl: post.anonymousMask ? undefined : (post.authorAvatarUrl || post.communityAvatarUrl),
              authorAvatarShape: !post.anonymousMask && post.authorAvatarShape === 'square' ? 'square' : 'circle',
              authorVerified: !post.anonymousMask && Boolean(post.authorVerified),
              authorIsOrg: !post.anonymousMask && Boolean(post.authorIsOrg),
              authorIsGov: !post.anonymousMask && Boolean(post.authorIsGov),
              affiliatedOrg: post.anonymousMask ? undefined : post.affiliatedOrg,
              affiliatedOrgAvatarUrl: post.anonymousMask ? undefined : post.affiliatedOrgAvatarUrl,
              caption: post.title,
            });
          }}
        >
          <img src={post.imageUrl} alt="" loading="lazy" />
        </div>
      ) : (() => {
        const displayBody = post.linkPreview ? stripPreviewUrlFromText(post.body, post.linkPreview) : post.body;
        return (
          <>
            {displayBody ? (
              <p className="r-body-preview">
                <RichText
                  text={displayBody}
                  onMentionClick={(h) => (onOpenProfile ? onOpenProfile(h) : onToast?.(`@${h}`))}
                  onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast?.(`#${t}`))}
                  onCommunityClick={(s) => (onOpenCommunity ? onOpenCommunity(s) : onToast?.(s))}
                  onUrlClick={onOpenUrl}
                />
              </p>
            ) : null}
            {post.linkPreview && (
              <div onClick={(e) => e.stopPropagation()} style={{ marginTop: displayBody ? 6 : 2 }}>
                <LinkPreviewCard preview={post.linkPreview} onOpen={onOpenUrl} compact />
              </div>
            )}
          </>
        );
      })()}

      <div className="r-actions" onClick={(e) => e.stopPropagation()}>
        <div className="r-actions-scroll">
          <div className={`r-vote-pill ${voteClass}`}>
            <button
              type="button"
              className="r-vote-btn"
              onClick={() => onVote?.(post.id, 1)}
              aria-label={post.userVote === 1 ? 'Remove upvote' : 'Upvote'}
              aria-pressed={post.userVote === 1}
            >
              <VoteUpGlyph size={15} active={post.userVote === 1} />
            </button>
            <span className="r-vote-count">{formatVoteScore(post.score)}</span>
            <button
              type="button"
              className="r-vote-btn"
              onClick={() => onVote?.(post.id, -1)}
              aria-label={post.userVote === -1 ? 'Remove downvote' : 'Downvote'}
              aria-pressed={post.userVote === -1}
            >
              <VoteDownGlyph size={15} active={post.userVote === -1} />
            </button>
          </div>

          <button type="button" className="r-pill" onClick={() => onOpenPost?.(post.id)}>
            <ChatCircle size={14.5} weight="regular" />
            {fmtCompactCount(count)}
          </button>

          <button
            type="button"
            className="r-pill"
            onClick={() => onOpenRepostMenu?.(post)}
            style={{
              gap: 3.5,
              background: post.reposted ? 'rgba(16,185,129,0.14)' : undefined,
              color: post.reposted ? 'var(--emerald)' : undefined,
            }}
            aria-label="Repost or quote"
          >
            <Repeat size={14} weight={post.reposted ? 'bold' : 'regular'} />
            {fmtCompactCount(post.reposts ?? 0)}
          </button>

          {onOpenPostMarket && (
            <button
              type="button"
              className="r-pill"
              onClick={() => onOpenPostMarket(post)}
              style={{ gap: 3.5 }}
              aria-label="Open KZ post market"
            >
              <KzCoinMark size={12} />
              KZ
            </button>
          )}

          {isOwn && onOpenPostAnalytics && (
            <button
              type="button"
              className="r-pill"
              onClick={() => onOpenPostAnalytics(post.id)}
              style={{ gap: 3.5 }}
              aria-label="Post analytics"
            >
              <ViewsGlyph size={14} />
              {fmtCompactCount(post.views ?? 0)}
            </button>
          )}
        </div>

        <button
          type="button"
          className="r-pill r-share-btn"
          onClick={() => onOpenShareSheet?.(post)}
          aria-label="Share"
        >
          <ShareFat size={15} weight="regular" />
        </button>
      </div>
    </article>
  );
});
