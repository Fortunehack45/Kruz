import { ArrowRight, Play } from '@phosphor-icons/react';
import type { StorySharedPost } from '../types';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';

export function StorySharedPostCard({
  post,
  showTapPrompt = false,
  onCardClick,
  onOpenClick,
}: {
  post: StorySharedPost;
  showTapPrompt?: boolean;
  onCardClick?: () => void;
  onOpenClick?: () => void;
}) {
  const kindLabel = post.postKind === 'reel' ? 'Watch reel' : post.postKind === 'squad' ? 'View thread' : 'View post';
  const previewUrl = post.thumbnailUrl || post.mediaUrl;
  const hasMedia = Boolean(previewUrl);

  return (
    <div
      onClick={(e) => {
        e.stopPropagation();
        onCardClick?.();
      }}
      style={{
        width: 'min(82vw, 304px)',
        borderRadius: 22,
        overflow: 'hidden',
        background: 'rgba(21,23,31,0.95)',
        border: '1px solid rgba(255,255,255,0.14)',
        boxShadow: '0 16px 36px rgba(0,0,0,0.48)',
        cursor: 'pointer',
      }}
    >
      {hasMedia && (
        <div
          style={{
            position: 'relative',
            width: '100%',
            minHeight: 140,
            maxHeight: 260,
            background: '#0A0B0E',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            overflow: 'hidden',
          }}
        >
          <img
            src={previewUrl}
            alt={post.title || post.body}
            style={{ width: '100%', maxHeight: 260, objectFit: 'contain', display: 'block' }}
          />
          {(post.isVideo || post.postKind === 'reel') && (
            <span
              style={{
                position: 'absolute',
                width: 42,
                height: 42,
                borderRadius: '50%',
                background: 'rgba(0,0,0,0.65)',
                border: '1px solid rgba(255,255,255,0.28)',
                color: '#fff',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              <Play size={19} weight="fill" />
            </span>
          )}
          {post.community && (
            <span
              style={{
                position: 'absolute',
                top: 10,
                left: 10,
                background: 'rgba(0,0,0,0.72)',
                color: '#fff',
                fontSize: 10.5,
                fontWeight: 700,
                padding: '3px 9px',
                borderRadius: 99,
              }}
            >
              {post.community}
            </span>
          )}
        </div>
      )}

      <div style={{ padding: '12px 14px', display: 'flex', flexDirection: 'column', gap: 8 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          <Avatar
            initials={(post.authorName || post.authorHandle || 'K').slice(0, 2).toUpperCase()}
            color="#2E323B"
            src={post.authorAvatarUrl}
            shape={post.authorIsSquare ? 'square' : 'circle'}
            size={28}
          />
          <div style={{ minWidth: 0, flex: 1 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <strong style={{ color: '#fff', fontSize: 13, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                {post.authorName || `@${post.authorHandle}`}
              </strong>
              {post.authorVerified && (
                <VerifiedSeal size={11.5} variant={post.authorIsGov ? 'gov' : post.authorIsSquare ? 'org' : 'premium'} />
              )}
              {post.authorAffiliatedOrg && (
                <AffiliateBadge orgName={post.authorAffiliatedOrg} avatarUrl={post.authorAffiliatedOrgAvatarUrl} size={12} />
              )}
            </div>
            <div style={{ color: 'rgba(255,255,255,0.62)', fontSize: 11, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
              {post.authorHandle ? `@${post.authorHandle}` : ''}{!hasMedia && post.community ? ` · ${post.community}` : ''}
            </div>
          </div>
        </div>

        {post.title && (
          <div style={{ color: '#fff', fontSize: 14, fontWeight: 800, lineHeight: 1.25 }}>
            {post.title}
          </div>
        )}

        {post.body && (
          <div
            style={{
              color: 'rgba(255,255,255,0.88)',
              fontSize: 13,
              lineHeight: 1.38,
              display: '-webkit-box',
              WebkitLineClamp: hasMedia ? 3 : 6,
              WebkitBoxOrient: 'vertical',
              overflow: 'hidden',
            }}
          >
            {post.body}
          </div>
        )}

        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', paddingTop: 2 }}>
          <span style={{ color: 'rgba(255,255,255,0.56)', fontSize: 11, fontWeight: 600, textTransform: 'capitalize' }}>
            {post.postKind}
          </span>
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              (onOpenClick || onCardClick)?.();
            }}
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 4,
              padding: '5px 11px',
              borderRadius: 99,
              background: showTapPrompt ? '#FF5A36' : 'rgba(255,255,255,0.14)',
              color: '#fff',
              fontSize: 11,
              fontWeight: 700,
              border: 'none',
              cursor: 'pointer',
            }}
          >
            {kindLabel} <ArrowRight size={10} weight="bold" />
          </button>
        </div>
      </div>
    </div>
  );
}
