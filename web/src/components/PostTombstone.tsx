import { ArrowLeft, EyeSlash, Flag } from '@phosphor-icons/react';

export type PostTombstoneReason =
  | 'deleted_author'
  | 'deleted_moderator'
  | 'author_suspended'
  | 'unavailable'
  | 'not_found';

export function resolveTombstoneReason(raw?: string | null): PostTombstoneReason {
  const clean = String(raw || '').trim().toLowerCase();
  if (clean === 'author' || clean === 'deleted_author') return 'deleted_author';
  if (clean === 'moderator' || clean === 'deleted_moderator') return 'deleted_moderator';
  if (clean === 'suspended' || clean === 'author_suspended') return 'author_suspended';
  if (clean === 'not_found') return 'not_found';
  return 'unavailable';
}

export function tombstoneMessage(reason: PostTombstoneReason): string {
  switch (reason) {
    case 'deleted_author':
      return 'This post was deleted by the post author.';
    case 'deleted_moderator':
      return 'This post is unavailable because it violated the Kruz Rules.';
    case 'author_suspended':
      return 'This post is from a suspended account.';
    case 'not_found':
      return "Hmm... this post doesn't exist.";
    default:
      return 'This post is unavailable.';
  }
}

export function InlinePostTombstone({
  reason,
  onLearnMore,
}: {
  reason: PostTombstoneReason;
  onLearnMore?: () => void;
}) {
  return (
    <div
      style={{
        width: '100%',
        marginTop: 8,
        padding: '12px 14px',
        borderRadius: 14,
        border: '1px solid var(--border-hairline)',
        background: 'var(--bg-subtle)',
        fontSize: 13.5,
        lineHeight: 1.4,
        color: 'var(--ink-muted)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'space-between',
        gap: 10,
      }}
    >
      <span>{tombstoneMessage(reason)}</span>
      {onLearnMore && reason === 'deleted_moderator' && (
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            onLearnMore();
          }}
          style={{
            color: 'var(--brand)',
            fontSize: 12.5,
            fontWeight: 700,
            background: 'transparent',
            border: 'none',
            padding: 0,
            cursor: 'pointer',
            flexShrink: 0,
          }}
        >
          Learn more
        </button>
      )}
    </div>
  );
}

export function DeletedPostPage({
  reason,
  onBack,
  onGoHome,
  onSearch,
  onLearnMore,
}: {
  reason: PostTombstoneReason;
  onBack: () => void;
  onGoHome?: () => void;
  onSearch?: () => void;
  onLearnMore?: () => void;
}) {
  const headline = tombstoneMessage(reason);
  const subtitle =
    reason === 'not_found'
      ? 'It may have been deleted, or the link is no longer valid.'
      : reason === 'deleted_moderator'
        ? 'Kruz removes posts that violate the Kruz Rules to keep campuses safe.'
        : reason === 'author_suspended'
          ? 'Kruz suspends accounts that violate the Kruz Rules.'
          : 'The author removed this post, so its content is no longer available.';

  return (
    <div
      style={{
        display: 'flex',
        flexDirection: 'column',
        minHeight: '100%',
        background: 'var(--bg-canvas)',
        color: 'var(--ink-primary)',
      }}
    >
      <div
        style={{
          position: 'sticky',
          top: 0,
          zIndex: 10,
          display: 'flex',
          alignItems: 'center',
          gap: 10,
          height: 54,
          padding: '0 14px',
          background: 'var(--bg-canvas)',
          borderBottom: '1px solid var(--border-hairline)',
        }}
      >
        <button
          type="button"
          onClick={onBack}
          aria-label="Back"
          style={{
            width: 34,
            height: 34,
            borderRadius: '50%',
            background: 'var(--bg-card)',
            color: 'var(--ink-primary)',
            border: 'none',
            display: 'inline-flex',
            alignItems: 'center',
            justifyContent: 'center',
            cursor: 'pointer',
          }}
        >
          <ArrowLeft size={18} weight="bold" />
        </button>
        <strong style={{ fontSize: 17, fontWeight: 800, letterSpacing: '-0.02em' }}>Post</strong>
      </div>

      <div
        style={{
          flex: 1,
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          justifyContent: 'center',
          padding: '60px 28px',
          textAlign: 'center',
        }}
      >
        <div
          style={{
            width: 56,
            height: 56,
            borderRadius: '50%',
            background: 'var(--bg-subtle)',
            border: '1px solid var(--border-hairline)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            color: 'var(--ink-muted)',
            marginBottom: 18,
          }}
        >
          {reason === 'deleted_moderator' ? <Flag size={24} weight="fill" /> : <EyeSlash size={24} />}
        </div>
        <h2 style={{ margin: 0, fontSize: 21, fontWeight: 800, letterSpacing: '-0.03em' }}>{headline}</h2>
        <p style={{ margin: '8px 0 22px', fontSize: 14, lineHeight: 1.45, color: 'var(--ink-muted)', maxWidth: 340 }}>
          {subtitle}
        </p>
        <div style={{ display: 'flex', flexWrap: 'wrap', gap: 10, justifyContent: 'center' }}>
          {onGoHome && (
            <button
              type="button"
              onClick={onGoHome}
              style={{
                height: 38,
                padding: '0 18px',
                borderRadius: 999,
                border: 'none',
                background: 'var(--btn-solid-bg, var(--ink-primary))',
                color: 'var(--btn-solid-ink, var(--bg-canvas))',
                fontSize: 13.5,
                fontWeight: 700,
                cursor: 'pointer',
              }}
            >
              Go home
            </button>
          )}
          {onSearch && (
            <button
              type="button"
              onClick={onSearch}
              style={{
                height: 38,
                padding: '0 18px',
                borderRadius: 999,
                border: '1px solid var(--border-strong)',
                background: 'var(--bg-subtle)',
                color: 'var(--ink-primary)',
                fontSize: 13.5,
                fontWeight: 700,
                cursor: 'pointer',
              }}
            >
              Search posts
            </button>
          )}
        </div>
        {onLearnMore && (reason === 'deleted_moderator' || reason === 'author_suspended') && (
          <button
            type="button"
            onClick={onLearnMore}
            style={{
              marginTop: 14,
              background: 'transparent',
              border: 'none',
              color: 'var(--brand)',
              fontSize: 13,
              fontWeight: 600,
              cursor: 'pointer',
            }}
          >
            Learn more
          </button>
        )}
      </div>
    </div>
  );
}
