import { memo } from 'react';
import { CaretRight, CheckCircle, Coins, Crown, EyeSlash, Flag, Globe, PencilSimple, PushPin, Repeat, SpeakerSimpleHigh, X } from '@phosphor-icons/react';
import { recordPostAnalyticsEvent } from '../services/kruzApi';
import { EmbeddedSpaceCard } from './CreateSpaceModal';
import type { AudioSpace, PostMediaItem, PostReply, PulsePost, RepostedCommentItem, UserProfile } from '../types';
import { fmtCompactCount } from '../utils/formatCount';
import { isWithinEditWindow } from '../utils/editWindow';
import { Avatar } from './Avatar';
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
import { KruzMoreMenu, type KruzMenuAction } from './KruzMoreMenu';
import { MediaGrid } from './MediaGrid';
import { LinkPreviewCard } from './LinkPreviewCard';
import { stripPreviewUrlFromText } from '../utils/linkPreview';
import { InlinePostTombstone, resolveTombstoneReason } from './PostTombstone';
import { RichText } from './RichText';

function fmtCount(n: number) {
  return fmtCompactCount(n);
}

export function totalPulseRepliesCount(replies: PostReply[]): number {
  return replies.reduce((acc, r) => acc + 1 + (r.replies ? totalPulseRepliesCount(r.replies) : 0), 0);
}

export function EmbeddedQuoteCard({
  quoted,
  currentUserId,
  activeSpaceId,
  compactMedia = false,
  onJoinSpace,
  onStartScheduledSpace,
  onToggleSpaceReminder,
  onOpenHost,
  onClick,
}: {
  quoted: NonNullable<PulsePost['quotedPost']>;
  currentUserId?: string | null;
  activeSpaceId?: string | null;
  compactMedia?: boolean;
  onJoinSpace?: (space: AudioSpace) => void;
  onStartScheduledSpace?: (space: AudioSpace) => void;
  onToggleSpaceReminder?: (space: AudioSpace) => void;
  onOpenHost?: (user: UserProfile) => void;
  onClick?: () => void;
}) {
  if (quoted.isDeleted) {
    return <InlinePostTombstone reason={resolveTombstoneReason(quoted.deletedReason)} />;
  }
  if ((quoted as any).authorSuspended || (quoted as any).isBanned) {
    return <InlinePostTombstone reason="author_suspended" />;
  }
  const qMedia: PostMediaItem[] = quoted.mediaItems?.length
    ? quoted.mediaItems
    : quoted.imageUrl
      ? [{ url: quoted.imageUrl, type: 'image' }]
      : [];

  return (
    <button
      type="button"
      onClick={(e) => {
        e.stopPropagation();
        onClick?.();
      }}
      style={{
        width: '100%',
        textAlign: 'left',
        marginTop: 8,
        padding: 0,
        borderRadius: 14,
        border: '1px solid var(--border-hairline)',
        background: 'var(--bg-canvas)',
        overflow: 'hidden',
        display: 'flex',
        flexDirection: 'column',
      }}
    >
      <div style={{ padding: qMedia.length ? '10px 12px 8px' : '11px 12px', display: 'flex', flexDirection: 'column', gap: qMedia.length ? 5 : 6 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 5, minWidth: 0 }}>
          <Avatar
            initials={quoted.initials}
            color={quoted.accentColor}
            src={quoted.avatarUrl}
            shape={quoted.avatarShape === 'square' ? 'square' : 'circle'}
            size={18}
          />
          <strong style={{ fontSize: 13, color: 'var(--ink-primary)' }}>{quoted.authorName}</strong>
          {quoted.verified && (
            <VerifiedSeal
              size={12}
              variant={quoted.isGov ? 'gov' : quoted.avatarShape === 'square' ? 'org' : 'premium'}
            />
          )}
          {quoted.affiliatedOrg && (
            <AffiliateBadge orgName={quoted.affiliatedOrg} avatarUrl={quoted.affiliatedOrgAvatarUrl} size={12.5} />
          )}
          {quoted.isComment && (
            <span
              style={{
                fontSize: 10,
                fontWeight: 700,
                color: 'var(--brand)',
                background: 'rgba(255,90,54,0.14)',
                borderRadius: 99,
                padding: '1px 6px',
              }}
            >
              Comment
            </span>
          )}
          <span
            style={{
              fontSize: 12,
              color: 'var(--ink-muted)',
              whiteSpace: 'nowrap',
              overflow: 'hidden',
              textOverflow: 'ellipsis',
            }}
          >
            @{quoted.handle}
            {quoted.timeAgo ? ` · ${quoted.timeAgo}` : ''}
          </span>
        </div>
        {quoted.body && !(compactMedia && qMedia.length > 0) && (
          <div
            style={{
              fontSize: 13.5,
              lineHeight: 1.4,
              color: 'var(--ink-secondary)',
              display: '-webkit-box',
              WebkitLineClamp: qMedia.length ? 3 : 4,
              WebkitBoxOrient: 'vertical',
              overflow: 'hidden',
            }}
          >
            {quoted.body}
          </div>
        )}
        {compactMedia && qMedia.length > 0 && (
          <div style={{ display: 'flex', alignItems: 'flex-start', gap: 10, marginTop: 2 }}>
            <div
              style={{
                position: 'relative',
                width: 80,
                height: 80,
                flexShrink: 0,
                borderRadius: 10,
                overflow: 'hidden',
                background: 'var(--bg-subtle)',
                border: '1px solid var(--border-hairline)',
              }}
            >
              {qMedia[0].type === 'video' && !qMedia[0].thumbnailUrl ? (
                <video src={qMedia[0].url} muted playsInline preload="metadata" style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }} />
              ) : (
                <img src={qMedia[0].thumbnailUrl || qMedia[0].url} alt={qMedia[0].alt || 'Quoted media'} loading="lazy" style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }} />
              )}
              {qMedia.length > 1 && (
                <div
                  style={{
                    position: 'absolute',
                    inset: 0,
                    background: 'rgba(0,0,0,0.52)',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    color: '#FFFFFF',
                    fontSize: 15,
                    fontWeight: 800,
                  }}
                >
                  +{qMedia.length - 1}
                </div>
              )}
            </div>
            <div
              style={{
                fontSize: 13.5,
                lineHeight: 1.38,
                color: 'var(--ink-secondary)',
                display: '-webkit-box',
                WebkitLineClamp: 3,
                WebkitBoxOrient: 'vertical',
                overflow: 'hidden',
                flex: 1,
                minWidth: 0,
              }}
            >
              {quoted.body || (qMedia.length > 1 ? `${qMedia.length} attachments` : qMedia[0].type === 'video' ? 'Video' : 'Photo')}
            </div>
          </div>
        )}
        {quoted.space && (
          <div onClick={(e) => e.stopPropagation()} style={{ marginTop: 2 }}>
            <EmbeddedSpaceCard
              space={quoted.space}
              currentUserId={currentUserId}
              activeSpaceId={activeSpaceId}
              onJoin={onJoinSpace}
              onStartScheduled={onStartScheduledSpace}
              onToggleReminder={onToggleSpaceReminder}
              onOpenHost={() => onOpenHost?.({
                id: quoted.space?.hostId || '',
                name: quoted.space?.hostName || 'Host',
                handle: quoted.space?.hostHandle || 'host',
                campus: quoted.space?.campus || 'ALL',
                department: '',
                level: '',
                initials: (quoted.space?.hostName || 'H').slice(0, 2).toUpperCase(),
                avatarUrl: quoted.space?.hostAvatarUrl,
                accentColor: quoted.space?.hostColor || '#2E323B',
                avatarShape: quoted.space?.hostIsSquare ? 'square' : 'circle',
                verified: Boolean(quoted.space?.hostVerified),
                isGov: quoted.space?.hostIsGov,
                kycVerified: false,
                bio: '',
                followers: 0,
                following: 0,
              })}
            />
          </div>
        )}
      </div>
      {qMedia.length > 0 && !compactMedia && <MediaGrid media={qMedia} maxHeight={185} flush />}
    </button>
  );
}

export interface PulsePostCardProps {
  post: PulsePost;
  allPosts?: PulsePost[];
  currentUserHandle?: string;
  isPinned?: boolean;
  repostBannerText?: string;
  menuItems?: KruzMenuAction[];
  onOpenPost?: (postId: string) => void;
  onOpenQuotedPost?: (quoted: NonNullable<PulsePost['quotedPost']>) => void;
  onOpenProfile?: (user: UserProfile) => void;
  onSearchHashtag?: (tag: string) => void;
  onOpenCommunity?: (slug: string) => void;
  onOpenUrl?: (url: string) => void;
  onToggleLike?: (postId: string) => void;
  onToggleRepost?: (postId: string) => void;
  onOpenRepostMenu?: (post: PulsePost) => void;
  onToggleBookmark?: (postId: string) => void;
  onOpenPostMarket?: (post: PulsePost) => void;
  onOpenPostAnalytics?: (postId: string) => void;
  onTipCreator?: (post: PulsePost) => void;
  onUnlockSubscriberPost?: (post: PulsePost) => void;
  onOpenShareSheet?: (post: PulsePost) => void;
  onVotePoll?: (postId: string, optionId: string) => void;
  onTogglePinPost?: (postId: string) => void;
  onEditPost?: (post: PulsePost) => void;
  onOpenEditHistory?: (post: PulsePost) => void;
  onDeletePost?: (postId: string) => void;
  currentUserId?: string | null;
  activeSpaceId?: string | null;
  onJoinSpace?: (space: AudioSpace) => void;
  onStartScheduledSpace?: (space: AudioSpace) => void;
  onToggleSpaceReminder?: (space: AudioSpace) => void;
  onPlaySpaceReplay?: (space: AudioSpace) => void;
  onOpenMedia?: (
    items: PostMediaItem[],
    initialIndex: number,
    meta: {
      postId?: string;
      authorName: string;
      authorHandle: string;
      authorAvatarUrl?: string;
      authorAvatarShape?: 'circle' | 'square';
      authorVerified?: boolean;
      authorIsOrg?: boolean;
      authorIsGov?: boolean;
      affiliatedOrg?: string;
      affiliatedOrgAvatarUrl?: string;
      caption: string;
      likes?: number;
      reposts?: number;
      replies?: number;
      liked?: boolean;
      reposted?: boolean;
      bookmarked?: boolean;
    },
  ) => void;
  onToast?: (msg: string) => void;
}

export const PulsePostCard = memo(function PulsePostCard({
  post,
  currentUserHandle = '',
  isPinned = false,
  repostBannerText,
  menuItems,
  onOpenPost,
  onOpenQuotedPost,
  onOpenProfile,
  onSearchHashtag,
  onOpenCommunity,
  onOpenUrl,
  onToggleLike,
  onToggleRepost,
  onOpenRepostMenu,
  onToggleBookmark,
  onOpenPostMarket,
  onOpenPostAnalytics,
  onTipCreator,
  onUnlockSubscriberPost,
  onOpenShareSheet,
  onVotePoll,
  onTogglePinPost,
  onEditPost,
  onOpenEditHistory,
  onDeletePost,
  currentUserId,
  activeSpaceId,
  onJoinSpace,
  onStartScheduledSpace,
  onToggleSpaceReminder,
  onPlaySpaceReplay,
  onOpenMedia,
  onToast,
}: PulsePostCardProps) {
  const replyCount = totalPulseRepliesCount(post.replies);
  const maxVotes = post.poll ? Math.max(...post.poll.options.map((o) => o.votes), 0) : 0;
  const hasThread = (post.threadChildren?.length ?? 0) > 0;
  const inlineParts = hasThread ? [post, ...(post.threadChildren || []).slice(0, 1)] : [];
  const hasMoreParts = (post.threadChildren?.length ?? 0) >= 2;
  const isOwn =
    Boolean(currentUserHandle) &&
    post.author.handle.toLowerCase() === currentUserHandle.replace(/^@+/, '').toLowerCase();

  const resolvedMenuItems: KruzMenuAction[] =
    menuItems ??
    (isOwn
      ? [
          ...(onTogglePinPost
            ? [
                {
                  label: isPinned ? 'Unpin from profile' : 'Pin to profile',
                  icon: <PushPin size={17} weight={isPinned ? 'fill' : 'regular'} />,
                  onClick: () => {
                    onTogglePinPost(post.id);
                    onToast?.(isPinned ? 'Unpinned' : 'Pinned to profile');
                  },
                },
              ]
            : []),
          ...(onEditPost && isWithinEditWindow(post.createdAt)
            ? [
                {
                  label: 'Edit post',
                  icon: <PencilSimple size={17} />,
                  onClick: () => onEditPost(post),
                },
              ]
            : []),
          {
            label: 'Change who can reply',
            icon: <Globe size={17} />,
            onClick: () => onToast?.('Reply permission updated'),
          },
          ...(onDeletePost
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
            : []),
        ]
      : [
          { label: 'Not interested', icon: <EyeSlash size={17} />, onClick: () => onToast?.('Showing less like this') },
          {
            label: `Mute @${post.author.handle}`,
            icon: <SpeakerSimpleHigh size={17} />,
            onClick: () => onToast?.(`Muted @${post.author.handle}`),
          },
          {
            label: 'Report post',
            icon: <Flag size={17} weight="fill" />,
            destructive: true,
            onClick: () => onToast?.('Report submitted'),
          },
        ]);

  const combinedRepostCount = (post.reposts ?? 0) + (post.quotes ?? 0);

  return (
    <article
      className="k-card"
      data-post-id={post.id}
      style={{ cursor: onOpenPost ? 'pointer' : undefined }}
      onClick={() => onOpenPost?.(post.id)}
    >
      {isPinned && (
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: 5,
            fontSize: 12,
            fontWeight: 600,
            color: 'var(--ink-muted)',
            marginBottom: 6,
          }}
        >
          <PushPin size={13} weight="fill" />
          Pinned
        </div>
      )}
      {repostBannerText && (
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: 5,
            fontSize: 12,
            fontWeight: 600,
            color: 'var(--emerald)',
            marginBottom: 6,
          }}
        >
          <Repeat size={13} weight="bold" />
          {repostBannerText}
        </div>
      )}

      {!hasThread ? (
        <>
          <div style={{ display: 'flex', alignItems: 'center', gap: 11, marginBottom: 8 }}>
            <button
              type="button"
              onClick={(e) => {
                e.stopPropagation();
                const selfClick = Boolean(currentUserHandle && post.author.handle.toLowerCase() === currentUserHandle.toLowerCase());
                if (!selfClick && post.id) void recordPostAnalyticsEvent(post.id, 'profile_visit');
                onOpenProfile?.(post.author);
              }}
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
              type="button"
              onClick={(e) => {
                e.stopPropagation();
                const selfClick = Boolean(currentUserHandle && post.author.handle.toLowerCase() === currentUserHandle.toLowerCase());
                if (!selfClick && post.id) void recordPostAnalyticsEvent(post.id, 'profile_visit');
                onOpenProfile?.(post.author);
              }}
              style={{ textAlign: 'left', minWidth: 0, flex: 1 }}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                <span className="t-author" style={{ fontSize: 14.5 }}>
                  {post.author.name}
                </span>
                {post.author.verified && (
                  <VerifiedSeal
                    size={13.5}
                    variant={post.author.isGov ? 'gov' : post.author.avatarShape === 'square' ? 'org' : 'premium'}
                  />
                )}
                {post.author.affiliatedOrg && (
                  <AffiliateBadge
                    orgName={post.author.affiliatedOrg}
                    avatarUrl={post.author.affiliatedOrgAvatarUrl}
                    size={14}
                  />
                )}
              </div>
              <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>
                @{post.author.handle} · {post.timeAgo}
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
              </div>
            </button>
            <KruzMoreMenu items={resolvedMenuItems} iconSize={19} ariaLabel="Post options" />
          </div>

          {(() => {
            const displayBody = post.linkPreview && !post.quotedPost
              ? stripPreviewUrlFromText(post.body, post.linkPreview)
              : post.body;
            return displayBody ? (
              <p className="t-body">
                <RichText
                  text={displayBody}
                  onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast?.(`#${t}`))}
                  onCommunityClick={(s) => (onOpenCommunity ? onOpenCommunity(s) : onToast?.(s))}
                  onUrlClick={onOpenUrl}
                />
              </p>
            ) : null;
          })()}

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
                    authorAvatarUrl: post.author.avatarUrl,
                    authorAvatarShape: post.author.avatarShape,
                    authorVerified: post.author.verified,
                    authorIsOrg: Boolean(post.author.subscriptionTier?.startsWith('org_') || post.author.avatarShape === 'square'),
                    authorIsGov: post.author.isGov,
                    affiliatedOrg: post.author.affiliatedOrg,
                    affiliatedOrgAvatarUrl: post.author.affiliatedOrgAvatarUrl,
                    caption: post.body,
                    likes: post.likes,
                    reposts: combinedRepostCount,
                    replies: replyCount,
                    liked: Boolean(post.liked),
                    reposted: Boolean(post.reposted),
                    bookmarked: Boolean(post.bookmarked),
                  })
                }
              />
            </div>
          ) : post.imageUrl ? (
            <div
              className="x-media-frame"
              style={{ cursor: onOpenMedia ? 'pointer' : undefined }}
              onClick={(e) => {
                if (!onOpenMedia) return;
                e.stopPropagation();
                onOpenMedia([{ url: post.imageUrl!, type: 'image' }], 0, {
                  postId: post.id,
                  authorName: post.author.name,
                  authorHandle: post.author.handle,
                  authorAvatarUrl: post.author.avatarUrl,
                  authorAvatarShape: post.author.avatarShape,
                  authorVerified: post.author.verified,
                  authorIsOrg: Boolean(post.author.subscriptionTier?.startsWith('org_') || post.author.avatarShape === 'square'),
                  authorIsGov: post.author.isGov,
                  affiliatedOrg: post.author.affiliatedOrg,
                  affiliatedOrgAvatarUrl: post.author.affiliatedOrgAvatarUrl,
                  caption: post.body,
                  likes: post.likes,
                  reposts: post.reposts,
                  replies: post.replies.length,
                  liked: post.liked,
                  reposted: post.reposted,
                  bookmarked: post.bookmarked,
                });
              }}
            >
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
                    type="button"
                    className={`x-poll-row ${voted ? 'voted' : ''} ${isWinner ? 'winner' : ''}`}
                    onClick={() => onVotePoll?.(post.id, opt.id)}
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

          {post.space && (
            <EmbeddedSpaceCard
              space={post.space}
              currentUserId={currentUserId}
              activeSpaceId={activeSpaceId}
              onJoin={onJoinSpace}
              onStartScheduled={onStartScheduledSpace}
              onToggleReminder={onToggleSpaceReminder}
              onPlayReplay={onPlaySpaceReplay}
              onOpenHost={(h) => onOpenProfile?.({
                id: '',
                name: post.space?.hostName || h,
                handle: h,
                campus: post.space?.campus || 'ALL',
                department: '',
                level: '',
                initials: post.space?.hostInitials || h.slice(0, 2).toUpperCase(),
                avatarUrl: post.space?.hostAvatarUrl,
                accentColor: post.space?.hostColor || '#2E323B',
                avatarShape: post.space?.hostIsSquare ? 'square' : 'circle',
                verified: Boolean(post.space?.hostVerified),
                isGov: post.space?.hostIsGov,
                kycVerified: false,
                bio: '',
                followers: 0,
                following: 0,
              })}
            />
          )}

          {post.linkPreview && !post.quotedPost && (
            <div onClick={(e) => e.stopPropagation()}>
              <LinkPreviewCard preview={post.linkPreview} onOpen={onOpenUrl} compact />
            </div>
          )}

          {post.quotedPost && (
            <EmbeddedQuoteCard
              quoted={post.quotedPost}
              currentUserId={currentUserId}
              activeSpaceId={activeSpaceId}
              compactMedia={Boolean(post.mediaItems?.length || post.imageUrl)}
              onJoinSpace={onJoinSpace}
              onStartScheduledSpace={onStartScheduledSpace}
              onToggleSpaceReminder={onToggleSpaceReminder}
              onOpenHost={onOpenProfile}
              onClick={() => {
                if (!post.quotedPost) return;
                if (onOpenQuotedPost) {
                  onOpenQuotedPost(post.quotedPost);
                } else {
                  const targetId = post.quotedPost.parentPostId || post.quotedPost.id;
                  if (targetId) onOpenPost?.(targetId);
                }
              }}
            />
          )}

          <div className="k-card-footer" onClick={(e) => e.stopPropagation()}>
            <div className="k-footer-left">
              <button type="button" className="x-action" onClick={() => onOpenPost?.(post.id)} aria-label="Reply">
                <ReplyGlyph size={18} />
                {replyCount > 0 && <span>{fmtCount(replyCount)}</span>}
              </button>
              <button
                type="button"
                className={`x-action ${post.liked ? 'liked' : ''}`}
                onClick={() => onToggleLike?.(post.id)}
                aria-label="Like"
              >
                <HeartGlyph active={Boolean(post.liked)} size={18} color="var(--brand)" />
                <span>{fmtCount(post.likes)}</span>
              </button>
              <button
                type="button"
                className={`x-action ${post.reposted ? 'reposted' : ''}`}
                onClick={() => (onOpenRepostMenu ? onOpenRepostMenu(post) : onToggleRepost?.(post.id))}
                aria-label="Repost or quote"
              >
                <RepostGlyph active={Boolean(post.reposted)} size={18} />
                <span>{fmtCount(combinedRepostCount)}</span>
              </button>
              <button
                type="button"
                className="x-action"
                onClick={(e) => {
                  if (isOwn && onOpenPostAnalytics) {
                    e.stopPropagation();
                    onOpenPostAnalytics(post.id);
                  }
                }}
                style={{ cursor: isOwn && onOpenPostAnalytics ? 'pointer' : 'default' }}
                aria-label={isOwn && onOpenPostAnalytics ? `View analytics (${post.views} views)` : `${post.views} views`}
              >
                <ViewsGlyph size={16} />
                <span>{fmtCount(post.views)}</span>
              </button>
            </div>
            <div className="k-footer-right">
              {post.subscriberOnly && !isOwn && onUnlockSubscriberPost && (
                <button
                  type="button"
                  className="k-kz-pill"
                  onClick={() => onUnlockSubscriberPost(post)}
                  style={{ color: 'var(--brand)' }}
                  aria-label="Subscribe to unlock"
                >
                  <Crown size={11} weight="fill" />
                  Sub
                </button>
              )}
              {onTipCreator && !isOwn && (
                <button
                  type="button"
                  className="k-kz-pill"
                  onClick={() => onTipCreator(post)}
                  aria-label="Tip creator Naira"
                  style={{ color: 'var(--emerald)' }}
                >
                  <Coins size={11} weight="fill" />
                  ₦
                </button>
              )}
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
                type="button"
                className={`x-action ${post.bookmarked ? 'bookmarked' : ''}`}
                onClick={() => onToggleBookmark?.(post.id)}
                aria-label="Bookmark"
              >
                <BookmarkGlyph active={Boolean(post.bookmarked)} size={17} />
              </button>
              <button
                type="button"
                className="x-action"
                onClick={() => onOpenShareSheet?.(post)}
                aria-label="Share"
              >
                <ShareUpGlyph size={17} />
              </button>
            </div>
          </div>
        </>
      ) : (
        <div className="k-thread-stack">
          {inlineParts.map((part, idx) => {
            const drawRail = idx < inlineParts.length - 1 || hasMoreParts;
            const partReplyCount = totalPulseRepliesCount(part.replies);
            const partRepostTotal = (part.reposts ?? 0) + (part.quotes ?? 0);
            return (
              <div
                key={part.id}
                className="k-thread-part"
                onClick={(e) => {
                  e.stopPropagation();
                  onOpenPost?.(part.id);
                }}
              >
                <div className="k-thread-avatar-col">
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      const partIsSelf = Boolean(currentUserHandle && part.author.handle.toLowerCase() === currentUserHandle.toLowerCase());
                      if (!partIsSelf && part.id) void recordPostAnalyticsEvent(part.id, 'profile_visit');
                      onOpenProfile?.(part.author);
                    }}
                    aria-label={`View ${part.author.name}'s profile`}
                  >
                    <Avatar
                      initials={part.author.initials}
                      color={part.author.accentColor}
                      src={part.author.avatarUrl}
                      shape={part.author.avatarShape}
                      size={38}
                    />
                  </button>
                  {drawRail && <span className="k-thread-rail" />}
                </div>
                <div className="k-thread-body-col" style={{ paddingBottom: drawRail ? 14 : 0 }}>
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, marginBottom: 4 }}>
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        const partIsSelf = Boolean(currentUserHandle && part.author.handle.toLowerCase() === currentUserHandle.toLowerCase());
                        if (!partIsSelf && part.id) void recordPostAnalyticsEvent(part.id, 'profile_visit');
                        onOpenProfile?.(part.author);
                      }}
                      style={{ textAlign: 'left', minWidth: 0, flex: 1 }}
                    >
                      <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                        <span className="t-author" style={{ fontSize: 14.5 }}>{part.author.name}</span>
                        {part.author.verified && (
                          <VerifiedSeal
                            size={13.5}
                            variant={part.author.isGov ? 'gov' : part.author.avatarShape === 'square' ? 'org' : 'premium'}
                          />
                        )}
                        {part.author.affiliatedOrg && (
                          <AffiliateBadge orgName={part.author.affiliatedOrg} avatarUrl={part.author.affiliatedOrgAvatarUrl} size={14} />
                        )}
                      </div>
                      <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>
                        @{part.author.handle} · {part.timeAgo}
                        {(part.editedAt || (part.editCount ?? 0) > 0) && (
                          <>
                            {' · '}
                            <span
                              role="button"
                              tabIndex={0}
                              onClick={(e) => {
                                e.stopPropagation();
                                onOpenEditHistory?.(part);
                              }}
                              onKeyDown={(e) => {
                                if (e.key === 'Enter' || e.key === ' ') {
                                  e.stopPropagation();
                                  e.preventDefault();
                                  onOpenEditHistory?.(part);
                                }
                              }}
                              style={{ color: 'var(--ink-muted)', textDecoration: 'underline', textDecorationStyle: 'dotted', cursor: 'pointer' }}
                            >
                              Edited
                            </span>
                          </>
                        )}
                      </div>
                    </button>
                    {idx === 0 && <KruzMoreMenu items={resolvedMenuItems} iconSize={19} ariaLabel="Post options" />}
                  </div>

                  {(() => {
                    const partBody = part.linkPreview && !part.quotedPost
                      ? stripPreviewUrlFromText(part.body, part.linkPreview)
                      : part.body;
                    return partBody ? (
                      <p className="t-body" style={{ marginTop: 2 }}>
                        <RichText
                          text={partBody}
                          onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast?.(`#${t}`))}
                          onCommunityClick={(s) => (onOpenCommunity ? onOpenCommunity(s) : onToast?.(s))}
                          onUrlClick={onOpenUrl}
                        />
                      </p>
                    ) : null;
                  })()}

                  {part.mediaItems?.length ? (
                    <div style={{ marginTop: 6 }}>
                      <MediaGrid
                        media={part.mediaItems}
                        maxHeight={220}
                        onOpenMedia={(items, midx) =>
                          onOpenMedia?.(items, midx, {
                            postId: part.id,
                            authorName: part.author.name,
                            authorHandle: part.author.handle,
                            authorAvatarUrl: part.author.avatarUrl,
                            authorAvatarShape: part.author.avatarShape,
                            authorVerified: part.author.verified,
                            authorIsOrg: Boolean(part.author.subscriptionTier?.startsWith('org_') || part.author.avatarShape === 'square'),
                            authorIsGov: part.author.isGov,
                            affiliatedOrg: part.author.affiliatedOrg,
                            affiliatedOrgAvatarUrl: part.author.affiliatedOrgAvatarUrl,
                            caption: part.body,
                            likes: part.likes,
                            reposts: partRepostTotal,
                            replies: partReplyCount,
                            liked: Boolean(part.liked),
                            reposted: Boolean(part.reposted),
                            bookmarked: Boolean(part.bookmarked),
                          })
                        }
                      />
                    </div>
                  ) : part.imageUrl ? (
                    <div className="x-media-frame" style={{ marginTop: 6 }}>
                      <img src={part.imageUrl} alt={part.imageAlt || ''} loading="lazy" />
                    </div>
                  ) : null}

                  {part.linkPreview && !part.quotedPost && (
                    <div onClick={(e) => e.stopPropagation()}>
                      <LinkPreviewCard preview={part.linkPreview} onOpen={onOpenUrl} compact />
                    </div>
                  )}

                  {part.quotedPost && (
                    <EmbeddedQuoteCard
                      quoted={part.quotedPost}
                      compactMedia={Boolean(part.mediaItems?.length || part.imageUrl)}
                      onClick={() => {
                        if (!part.quotedPost) return;
                        if (onOpenQuotedPost) {
                          onOpenQuotedPost(part.quotedPost);
                        } else {
                          const targetId = part.quotedPost.parentPostId || part.quotedPost.id;
                          if (targetId) onOpenPost?.(targetId);
                        }
                      }}
                    />
                  )}

                  <div className="k-card-footer" style={{ marginTop: 8 }} onClick={(e) => e.stopPropagation()}>
                    <div className="k-footer-left">
                      <button type="button" className="x-action" onClick={() => onOpenPost?.(part.id)} aria-label="Reply">
                        <ReplyGlyph size={18} />
                        {partReplyCount > 0 && <span>{fmtCount(partReplyCount)}</span>}
                      </button>
                      <button
                        type="button"
                        className={`x-action ${part.liked ? 'liked' : ''}`}
                        onClick={() => onToggleLike?.(part.id)}
                        aria-label="Like"
                      >
                        <HeartGlyph active={Boolean(part.liked)} size={18} color="var(--brand)" />
                        <span>{fmtCount(part.likes)}</span>
                      </button>
                      <button
                        type="button"
                        className={`x-action ${part.reposted ? 'reposted' : ''}`}
                        onClick={() => (onOpenRepostMenu ? onOpenRepostMenu(part) : onToggleRepost?.(part.id))}
                        aria-label="Repost or quote"
                      >
                        <RepostGlyph active={Boolean(part.reposted)} size={18} />
                        <span>{fmtCount(partRepostTotal)}</span>
                      </button>
                      <button
                        type="button"
                        className="x-action"
                        onClick={(e) => {
                          if (isOwn && onOpenPostAnalytics) {
                            e.stopPropagation();
                            onOpenPostAnalytics(part.id);
                          }
                        }}
                        style={{ cursor: isOwn && onOpenPostAnalytics ? 'pointer' : 'default' }}
                        aria-label={isOwn && onOpenPostAnalytics ? `View analytics (${part.views} views)` : `${part.views} views`}
                      >
                        <ViewsGlyph size={16} />
                        <span>{fmtCount(part.views)}</span>
                      </button>
                    </div>
                    <div className="k-footer-right">
                      {onOpenPostMarket && (
                        <button type="button" className="k-kz-pill" onClick={() => onOpenPostMarket(part)} aria-label="Open KZ post market">
                          <KzCoinMark size={11} />
                          KZ
                        </button>
                      )}
                      <button
                        type="button"
                        className={`x-action ${part.bookmarked ? 'bookmarked' : ''}`}
                        onClick={() => onToggleBookmark?.(part.id)}
                        aria-label="Bookmark"
                      >
                        <BookmarkGlyph active={Boolean(part.bookmarked)} size={17} />
                      </button>
                      <button type="button" className="x-action" onClick={() => onOpenShareSheet?.(part)} aria-label="Share">
                        <ShareUpGlyph size={17} />
                      </button>
                    </div>
                  </div>
                </div>
              </div>
            );
          })}

          {hasMoreParts && (
            <button
              type="button"
              className="k-show-thread-row"
              onClick={(e) => {
                e.stopPropagation();
                onOpenPost?.(post.id);
              }}
            >
              <span className="k-thread-avatar-col" style={{ alignItems: 'center', justifyContent: 'center' }}>
                <Avatar
                  initials={post.author.initials}
                  color={post.author.accentColor}
                  src={post.author.avatarUrl}
                  shape={post.author.avatarShape}
                  size={22}
                />
              </span>
              <span className="k-show-thread-label">Show this thread</span>
            </button>
          )}
        </div>
      )}
    </article>
  );
});

/** Matte Kruz card for a reposted comment/reply across Home feed and Profile Reposts tab. */
export function RepostedCommentCard({
  item,
  isSelfReposter = false,
  onOpenTarget,
  onOpenProfile,
}: {
  item: RepostedCommentItem;
  isSelfReposter?: boolean;
  onOpenTarget: (item: RepostedCommentItem) => void;
  onOpenProfile?: (handle: string) => void;
}) {
  const kindLabel =
    item.parentPostKind === 'reel'
      ? 'Reel comment'
      : item.parentPostKind === 'squad'
        ? 'Squad comment'
        : 'reply';
  const parentLabel =
    item.parentPostKind === 'reel'
      ? 'reel'
      : item.parentPostKind === 'squad'
        ? 'Squad post'
        : 'post';
  const initials =
    item.authorName
      .split(' ')
      .map((s) => s[0])
      .filter(Boolean)
      .join('')
      .slice(0, 2)
      .toUpperCase() || 'K';
  return (
    <article
      className="k-card"
      style={{ cursor: 'pointer', display: 'flex', flexDirection: 'column', gap: 9 }}
      onClick={() => onOpenTarget(item)}
    >
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          gap: 6,
          fontSize: 12,
          fontWeight: 600,
          color: 'var(--emerald)',
        }}
      >
        <Repeat size={13} weight="bold" />
        <span>
          {isSelfReposter
            ? `You reposted a ${kindLabel}`
            : `${item.reposterName || `@${item.reposterHandle}`} reposted a ${kindLabel}`}
        </span>
      </div>
      <div
        style={{ display: 'flex', alignItems: 'center', gap: 9 }}
        onClick={(e) => {
          if (!onOpenProfile || !item.handle) return;
          e.stopPropagation();
          onOpenProfile(item.handle);
        }}
      >
        <Avatar
          initials={initials}
          color={item.isOrg ? '#1F2430' : '#2E323B'}
          src={item.avatarUrl}
          shape={item.avatarShape === 'square' ? 'square' : 'circle'}
          size={34}
        />
        <div style={{ minWidth: 0, flex: 1 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
            <span className="t-author" style={{ fontSize: 14 }}>
              {item.authorName || `@${item.handle}`}
            </span>
            {item.verified && (
              <VerifiedSeal
                size={13}
                variant={item.isGov ? 'gov' : item.isOrg ? 'org' : 'premium'}
              />
            )}
            {item.affiliatedOrg && (
              <AffiliateBadge
                orgName={item.affiliatedOrg}
                avatarUrl={item.affiliatedOrgAvatarUrl}
                size={13}
              />
            )}
          </div>
          <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
            @{item.handle}
            {item.timeAgo ? ` · ${item.timeAgo}` : ''}
          </div>
        </div>
      </div>
      {item.body && (
        <div style={{ fontSize: 14.5, lineHeight: 1.45, color: 'var(--ink-primary)' }}>
          {item.body}
        </div>
      )}
      {item.mediaUrl && (
        <img
          src={item.mediaUrl}
          alt=""
          style={{ width: '100%', maxHeight: 180, objectFit: 'cover', borderRadius: 12 }}
        />
      )}
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          gap: 8,
          padding: '9px 11px',
          borderRadius: 12,
          border: '1px solid var(--border-hairline)',
          background: 'var(--bg-canvas)',
        }}
      >
        <div style={{ minWidth: 0, flex: 1 }}>
          <div
            style={{
              fontSize: 11.5,
              fontWeight: 700,
              color: 'var(--brand)',
              whiteSpace: 'nowrap',
              overflow: 'hidden',
              textOverflow: 'ellipsis',
            }}
          >
            {`View ${kindLabel} on ${item.parentPostAuthorHandle ? `@${item.parentPostAuthorHandle}'s ` : ''}${parentLabel}`}
          </div>
          {item.parentPostSnippet && (
            <div
              style={{
                fontSize: 12,
                color: 'var(--ink-muted)',
                whiteSpace: 'nowrap',
                overflow: 'hidden',
                textOverflow: 'ellipsis',
                marginTop: 2,
              }}
            >
              {item.parentPostSnippet}
            </div>
          )}
        </div>
        <CaretRight size={14} color="var(--ink-muted)" />
      </div>
    </article>
  );
}
