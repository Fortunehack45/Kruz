import type { CSSProperties } from 'react';
import { Avatar } from './Avatar';
import { VerifiedSeal } from './Icons';

export interface MentionUser {
  name: string;
  handle: string;
  initials: string;
  color: string;
  avatarUrl?: string;
  verified?: boolean;
  isOrg?: boolean;
}

export const MENTION_USERS: MentionUser[] = [];

export function activeMentionQuery(text: string): string | null {
  const m = text.match(/(?:^|\s)@([A-Za-z0-9_]*)$/);
  return m ? m[1] : null;
}

export function insertMentionHandle(text: string, handle: string): string {
  return text.replace(/(^|\s)@[A-Za-z0-9_]*$/, `$1@${handle} `);
}

interface RichTextProps {
  text: string;
  style?: CSSProperties;
  className?: string;
  onMentionClick?: (handle: string) => void;
  onHashtagClick?: (tag: string) => void;
  onCommunityClick?: (slug: string) => void;
  onUrlClick?: (url: string) => void;
}

/** Highlights `#hashtags`, `@mentions`, `k/communities`, and `https://` URLs in Kruz orange (`var(--brand)`). */
export function RichText({ text, style, className, onMentionClick, onHashtagClick, onCommunityClick, onUrlClick }: RichTextProps) {
  const parts = text.split(/(https?:\/\/[A-Za-z0-9._~:/?#[\]@!$&'()*+,;=%-]+|[@#][A-Za-z0-9_]{1,32}|k\/[A-Za-z0-9_-]{2,32})/g);
  return (
    <span className={className} style={style}>
      {parts.map((part, i) => {
        if (/^https?:\/\//i.test(part)) {
          return (
            <span
              key={i}
              style={{ color: 'var(--brand)', fontWeight: 600, cursor: 'pointer', textDecoration: 'underline', textDecorationColor: 'rgba(255,79,4,0.35)' }}
              onClick={(e) => {
                e.stopPropagation();
                if (onUrlClick) onUrlClick(part);
                else window.open(part, '_blank', 'noopener,noreferrer');
              }}
            >
              {part}
            </span>
          );
        }
        if (part.startsWith('@') && part.length > 1) {
          const handle = part.slice(1);
          return (
            <span
              key={i}
              style={{ color: 'var(--brand)', fontWeight: 600, cursor: onMentionClick ? 'pointer' : 'inherit' }}
              onClick={
                onMentionClick
                  ? (e) => {
                      e.stopPropagation();
                      onMentionClick(handle);
                    }
                  : undefined
              }
            >
              {part}
            </span>
          );
        }
        if (/^k\/[A-Za-z0-9_-]{2,32}$/i.test(part)) {
          const slug = part.toLowerCase();
          return (
            <span
              key={i}
              style={{ color: 'var(--brand)', fontWeight: 600, cursor: onCommunityClick ? 'pointer' : 'inherit' }}
              onClick={
                onCommunityClick
                  ? (e) => {
                      e.stopPropagation();
                      onCommunityClick(slug);
                    }
                  : undefined
              }
            >
              {part}
            </span>
          );
        }
        if (part.startsWith('#') && part.length > 1) {
          const tag = part.slice(1);
          return (
            <span
              key={i}
              style={{ color: 'var(--brand)', fontWeight: 600, cursor: onHashtagClick ? 'pointer' : 'inherit' }}
              onClick={
                onHashtagClick
                  ? (e) => {
                      e.stopPropagation();
                      onHashtagClick(tag);
                    }
                  : undefined
              }
            >
              {part}
            </span>
          );
        }
        return <span key={i}>{part}</span>;
      })}
    </span>
  );
}

export function MentionSuggestions({
  query,
  onSelect,
}: {
  query: string;
  onSelect: (handle: string) => void;
}) {
  const q = query.trim().toLowerCase();
  const matches = MENTION_USERS.filter(
    (u) => !q || u.handle.toLowerCase().includes(q) || u.name.toLowerCase().includes(q),
  ).slice(0, 4);
  if (matches.length === 0) return null;

  return (
    <div
      style={{
        margin: '4px 12px',
        borderRadius: 16,
        background: 'var(--sheet-bg, var(--bg-subtle))',
        border: '1px solid var(--border-hairline)',
        overflow: 'hidden',
      }}
    >
      {matches.map((u, idx) => (
        <button
          key={u.handle}
          type="button"
          onClick={() => onSelect(u.handle)}
          style={{
            width: '100%',
            display: 'flex',
            alignItems: 'center',
            gap: 10,
            padding: '10px 12px',
            textAlign: 'left',
            borderTop: idx === 0 ? 'none' : '1px solid var(--border-hairline)',
          }}
        >
          <Avatar initials={u.initials} color={u.color} src={u.avatarUrl} shape={u.isOrg ? 'square' : 'circle'} size={34} />
          <div style={{ minWidth: 0, flex: 1 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)' }}>{u.name}</strong>
              {u.verified && <VerifiedSeal size={12} variant={u.isOrg ? 'org' : 'premium'} />}
            </div>
            <div style={{ fontSize: 12, color: 'var(--brand)', fontWeight: 500 }}>@{u.handle}</div>
          </div>
        </button>
      ))}
    </div>
  );
}
