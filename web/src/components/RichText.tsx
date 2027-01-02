import { type CSSProperties, useEffect, useState } from 'react';
import { searchProfiles } from '../services/kruzApi';
import {
  getCachedEmojiById,
  isEmojiOnlyText,
  requestEmojiById,
  useCustomEmojis,
  type CustomEmojiItem,
} from '../services/customEmojiStore';
import { Avatar } from './Avatar';
import { EmojiInspectorModal } from './CustomEmojiStudioModal';
import { AffiliateBadge, VerifiedSeal } from './Icons';
import { AppleEmoji, splitTextWithUnicodeEmojis } from '../utils/appleEmoji';

export interface MentionUser {
  name: string;
  handle: string;
  initials: string;
  color: string;
  avatarUrl?: string;
  verified?: boolean;
  isOrg?: boolean;
  isGov?: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  followersCount?: number;
}

const MENTION_CACHE = new Map<string, { ts: number; items: MentionUser[] }>();
const MENTION_CACHE_TTL_MS = 60_000;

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
  jumboIfEmojiOnly?: boolean;
  onMentionClick?: (handle: string) => void;
  onHashtagClick?: (tag: string) => void;
  onCommunityClick?: (slug: string) => void;
  onUrlClick?: (url: string) => void;
}

const TOKEN_SPLIT_RE = /(<a?:[a-z0-9_]{2,32}:[0-9a-f-]{36}>|https?:\/\/[A-Za-z0-9._~:/?#[\]@!$&'()*+,;=%-]+|[@#][A-Za-z0-9_]{1,32}|k\/[A-Za-z0-9_-]{2,32})/gi;
const EMOJI_PART_RE = /^<(a?):([a-z0-9_]{2,32}):([0-9a-f-]{36})>$/i;

/** Highlights `#hashtags`, `@mentions`, `k/communities`, URLs, and Discord-style custom static/animated emojis. */
export function RichText({
  text,
  style,
  className,
  jumboIfEmojiOnly = false,
  onMentionClick,
  onHashtagClick,
  onCommunityClick,
  onUrlClick,
}: RichTextProps) {
  useCustomEmojis();
  const [inspectEmoji, setInspectEmoji] = useState<CustomEmojiItem | null>(null);
  const parts = (text || '').split(TOKEN_SPLIT_RE);
  const jumbo = jumboIfEmojiOnly && isEmojiOnlyText(text || '');

  return (
    <>
      <span className={className} style={style}>
        {parts.map((part, i) => {
          const emMatch = part.match(EMOJI_PART_RE);
          if (emMatch) {
            const isAnim = emMatch[1].toLowerCase() === 'a';
            const code = emMatch[2];
            const id = emMatch[3];
            const found = getCachedEmojiById(id);
            if (!found) requestEmojiById(id);
            const sz = jumbo ? 44 : 22;
            if (!found?.imageUrl) {
              return <span key={i} style={{ color: 'var(--ink-muted)', fontSize: jumbo ? 16 : 'inherit' }}>:{code}:</span>;
            }
            return (
              <img
                key={i}
                src={found.imageUrl}
                alt={`:${code}:`}
                title={`:${code}:${isAnim ? ' (GIF)' : ''}`}
                onClick={(e) => {
                  e.stopPropagation();
                  setInspectEmoji(found);
                }}
                style={{
                  width: sz,
                  height: sz,
                  objectFit: 'contain',
                  display: 'inline-block',
                  verticalAlign: jumbo ? 'middle' : '-5px',
                  margin: jumbo ? '0 3px' : '0 1px',
                  cursor: 'pointer',
                }}
              />
            );
          }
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
          return (
            <span key={i}>
              {splitTextWithUnicodeEmojis(part).map((seg, j) =>
                seg.type === 'emoji' ? (
                  <AppleEmoji key={j} emoji={seg.value} size={jumbo ? 44 : 20} />
                ) : (
                  <span key={j}>{seg.value}</span>
                ),
              )}
            </span>
          );
        })}
      </span>
      {inspectEmoji && (
        <EmojiInspectorModal emoji={inspectEmoji} onClose={() => setInspectEmoji(null)} />
      )}
    </>
  );
}

export function MentionSuggestions({
  query,
  onSelect,
}: {
  query: string;
  onSelect: (handle: string) => void;
}) {
  const q = query.trim().toLowerCase().replace(/^@+/, '');
  const [matches, setMatches] = useState<MentionUser[]>([]);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    let active = true;
    const cached = MENTION_CACHE.get(q);
    if (cached && Date.now() - cached.ts < MENTION_CACHE_TTL_MS) {
      setMatches(cached.items);
      setLoading(false);
      return;
    }
    setLoading(true);
    const timer = window.setTimeout(() => {
      searchProfiles(q, 10)
        .then((profiles) => {
          if (!active) return;
          const mapped: MentionUser[] = profiles.map((p) => {
            const tier = String(p.subscriptionTier || 'free').toLowerCase();
            const isOrg = tier.startsWith('org_') || p.avatarShape === 'square';
            const isGov = Boolean(p.isGov || tier === 'gov' || tier === 'gov_school');
            return {
              name: p.name || p.handle,
              handle: p.handle,
              initials: p.initials || (p.name || p.handle).slice(0, 2).toUpperCase(),
              color: isOrg ? '#1F2430' : '#2E323B',
              avatarUrl: p.avatarUrl,
              verified: Boolean(p.verified || (tier !== 'free' && tier.length > 0)),
              isOrg,
              isGov,
              affiliatedOrg: p.affiliatedOrg,
              affiliatedOrgAvatarUrl: p.affiliatedOrgAvatarUrl,
              followersCount: p.followers || 0,
            };
          });
          mapped.sort((a, b) => {
            const rank = (u: MentionUser) => {
              const h = u.handle.toLowerCase();
              const n = u.name.toLowerCase();
              if (q && h === q) return 0;
              if (q && h.startsWith(q)) return 1;
              if (q && n.startsWith(q)) return 2;
              return 3;
            };
            const diff = rank(a) - rank(b);
            if (diff !== 0) return diff;
            const va = a.verified || a.isOrg ? 1 : 0;
            const vb = b.verified || b.isOrg ? 1 : 0;
            if (va !== vb) return vb - va;
            return (b.followersCount || 0) - (a.followersCount || 0);
          });
          const top = mapped.slice(0, 6);
          MENTION_CACHE.set(q, { ts: Date.now(), items: top });
          setMatches(top);
          setLoading(false);
        })
        .catch(() => {
          if (!active) return;
          setLoading(false);
        });
    }, q ? 140 : 0);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [q]);

  if (!loading && matches.length === 0) return null;

  return (
    <div
      style={{
        margin: '4px 12px',
        borderRadius: 16,
        background: 'var(--sheet-bg, var(--bg-subtle))',
        border: '1px solid var(--border-hairline)',
        overflow: 'hidden',
        maxHeight: 240,
        overflowY: 'auto',
      }}
    >
      {loading && matches.length === 0
        ? [0, 1].map((idx) => (
            <div
              key={idx}
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: 10,
                padding: '10px 12px',
                borderTop: idx === 0 ? 'none' : '0.5px solid var(--border-hairline)',
              }}
            >
              <div style={{ width: 38, height: 38, borderRadius: '50%', background: 'var(--bg-card)', flexShrink: 0 }} />
              <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                <div style={{ width: 120, height: 11, borderRadius: 6, background: 'var(--bg-card)' }} />
                <div style={{ width: 84, height: 9, borderRadius: 5, background: 'var(--bg-card)', opacity: 0.7 }} />
              </div>
            </div>
          ))
        : matches.map((u, idx) => (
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
                borderTop: idx === 0 ? 'none' : '0.5px solid var(--border-hairline)',
              }}
            >
              <Avatar initials={u.initials} color={u.color} src={u.avatarUrl} shape={u.isOrg ? 'square' : 'circle'} size={38} />
              <div style={{ minWidth: 0, flex: 1 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                  <strong
                    style={{
                      fontSize: 14,
                      color: 'var(--ink-primary)',
                      whiteSpace: 'nowrap',
                      overflow: 'hidden',
                      textOverflow: 'ellipsis',
                    }}
                  >
                    {u.name}
                  </strong>
                  {u.verified && <VerifiedSeal size={13} variant={u.isGov ? 'gov' : u.isOrg ? 'org' : 'premium'} />}
                  {u.affiliatedOrg && (
                    <AffiliateBadge orgName={u.affiliatedOrg} avatarUrl={u.affiliatedOrgAvatarUrl} size={13} />
                  )}
                </div>
                <div
                  style={{
                    fontSize: 12.5,
                    color: 'var(--ink-muted)',
                    whiteSpace: 'nowrap',
                    overflow: 'hidden',
                    textOverflow: 'ellipsis',
                  }}
                >
                  @{u.handle}
                </div>
              </div>
            </button>
          ))}
    </div>
  );
}
