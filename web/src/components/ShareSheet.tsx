import { useEffect, useMemo, useState } from 'react';
import {
  BookmarkSimple,
  CaretRight,
  Check,
  Copy,
  DownloadSimple,
  Export,
  Flag,
  LinkSimple,
  MagnifyingGlass,
  PencilSimpleLine,
  PlusCircle,
  Repeat,
  Trash,
  X,
} from '@phosphor-icons/react';
import { Avatar } from './Avatar';
import type { AvatarShape, CommunityItem } from '../types';
import { copyShareUrl, nativeShareUrl } from '../services/shareLinks';
import { supabase } from '../services/supabase';
import { activeMentionQuery, insertMentionHandle, MentionSuggestions } from './RichText';
import { useDraggableSheet } from './useDraggableSheet';

export interface ShareFriendContact {
  userId: string;
  name: string;
  handle: string;
  initials: string;
  color: string;
  avatarUrl?: string;
  isSquare?: boolean;
  verified?: boolean;
  isOrg?: boolean;
  isGov?: boolean;
  conversationId?: string;
}

interface ShareSheetProps {
  mode: 'tiktok' | 'x' | 'reddit' | 'comment';
  title?: string;
  shareUrl?: string;
  shareTitle?: string;
  shareText?: string;
  friends?: ShareFriendContact[];
  currentUserId?: string;
  reposted?: boolean;
  bookmarked?: boolean;
  crossposted?: boolean;
  canDelete?: boolean;
  downloadLabel?: string;
  onDownloadMedia?: () => void;
  onToggleRepost?: () => void;
  onToggleBookmark?: () => void;
  onToggleCrosspost?: () => void;
  onAddToStory?: () => void;
  onDelete?: () => void;
  onSecondaryAction?: () => void; // Quote (X) / Crosspost (Reddit) / Add to Story (TikTok)
  onSendToFriend: (friend: ShareFriendContact) => void;
  onToast: (msg: string) => void;
  onDismiss: () => void;
}

export function ShareSheet({
  mode,
  title = 'Send to',
  shareUrl = '',
  shareTitle = 'Kruz',
  shareText = '',
  friends = [],
  currentUserId = '',
  reposted = false,
  bookmarked = false,
  crossposted = false,
  canDelete = false,
  downloadLabel,
  onDownloadMedia,
  onToggleRepost,
  onToggleBookmark,
  onToggleCrosspost,
  onAddToStory,
  onDelete,
  onSecondaryAction,
  onSendToFriend,
  onToast,
  onDismiss,
}: ShareSheetProps) {
  const { panelStyle, backdropStyle, handleProps } = useDraggableSheet({ onDismiss, allowExpand: false });
  const [query, setQuery] = useState('');
  const [remoteFriends, setRemoteFriends] = useState<ShareFriendContact[]>([]);
  const [sentHandles, setSentHandles] = useState<Record<string, boolean>>({});

  useEffect(() => {
    const q = query.trim().replace(/^@+/, '');
    let alive = true;
    const t = window.setTimeout(() => {
      void supabase
        .rpc('list_share_recipients', { p_query: q, p_limit: 20 })
        .then(({ data }) => {
          if (!alive || !Array.isArray(data)) return;
          setRemoteFriends(
            data
              .filter((r: any) => r.id !== currentUserId)
              .map((r: any) => {
                const tier = String(r.account_tier || 'free').toLowerCase();
                const isOrg = tier.startsWith('org_');
                const isGov = tier === 'gov' || tier === 'gov_school';
                const dn = String(r.display_name || r.handle || 'User');
                return {
                  userId: String(r.id),
                  name: dn,
                  handle: String(r.handle || ''),
                  initials: dn.slice(0, 2).toUpperCase(),
                  color: '#2E323B',
                  avatarUrl: r.avatar_url || undefined,
                  isSquare: isOrg && String(r.avatar_shape || 'circle').toLowerCase() === 'square',
                  verified: tier !== 'free' && tier !== '',
                  isOrg,
                  isGov,
                };
              }),
          );
        });
    }, q ? 180 : 0);
    return () => { alive = false; window.clearTimeout(t); };
  }, [query, currentUserId]);

  const displayedFriends = useMemo(() => {
    const q = query.trim().replace(/^@+/, '').toLowerCase();
    const allowedHandles = new Set(remoteFriends.map((r) => r.handle.toLowerCase()));
    const local = friends.filter((f) => {
      const k = f.handle.toLowerCase();
      const allowed = remoteFriends.length === 0 || allowedHandles.has(k);
      const matches = !q || k.includes(q) || f.name.toLowerCase().includes(q);
      return allowed && matches;
    });
    const seen = new Set<string>();
    const out: ShareFriendContact[] = [];
    for (const f of [...local, ...remoteFriends]) {
      const k = f.handle.toLowerCase();
      if (!k || seen.has(k)) continue;
      seen.add(k);
      out.push(f);
    }
    return out;
  }, [friends, remoteFriends, query]);

  const actions =
    mode === 'comment'
      ? [
          {
            key: 'copy_text',
            label: 'Copy text',
            bg: 'var(--bg-input)',
            fg: 'var(--ink-primary)',
            border: '1px solid var(--border-hairline)',
            icon: <Copy size={20} weight="bold" />,
            onClick: () => {
              const txt = shareText || shareUrl;
              if (txt) void copyShareUrl(txt, 'Comment copied', onToast);
              onDismiss();
            },
          },
          {
            key: 'copy_link',
            label: 'Copy link',
            bg: 'var(--bg-input)',
            fg: 'var(--ink-primary)',
            border: '1px solid var(--border-hairline)',
            icon: <LinkSimple size={20} weight="bold" />,
            onClick: () => {
              if (shareUrl) void copyShareUrl(shareUrl, 'Link copied', onToast);
              onDismiss();
            },
          },
          {
            key: 'more',
            label: 'Share',
            bg: 'var(--bg-input)',
            fg: 'var(--ink-primary)',
            border: '1px solid var(--border-hairline)',
            icon: <Export size={20} weight="bold" />,
            onClick: () => {
              if (shareUrl) void nativeShareUrl({ title: shareTitle, text: shareText, url: shareUrl, onToast });
              onDismiss();
            },
          },
        ]
      : mode === 'tiktok'
        ? [
          {
            key: 'repost',
            label: reposted ? 'Remove repost' : 'Repost',
            bg: reposted ? 'rgba(239,68,68,0.16)' : '#F5B82E',
            fg: reposted ? 'var(--crimson)' : '#0C0C0E',
            border: reposted ? '1px solid rgba(239,68,68,0.35)' : undefined,
            icon: <Repeat size={21} weight="bold" />,
            onClick: () => { onToggleRepost?.(); onDismiss(); },
          },
          {
            key: 'story',
            label: 'Story',
            bg: 'rgba(255,90,54,0.16)',
            fg: 'var(--brand)',
            border: '1px solid rgba(255,90,54,0.32)',
            icon: <PlusCircle size={20} weight="bold" />,
            onClick: () => { (onAddToStory ?? onSecondaryAction)?.(); onDismiss(); },
          },
          ...(onDownloadMedia ? [{
            key: 'download',
            label: downloadLabel || 'Save video',
            bg: 'var(--bg-input)',
            fg: 'var(--ink-primary)',
            border: '1px solid var(--border-hairline)',
            icon: <DownloadSimple size={20} weight="bold" />,
            onClick: () => { onDownloadMedia(); onDismiss(); },
          }] : []),
          {
            key: 'copy',
            label: 'Copy link',
            bg: 'var(--bg-input)',
            fg: 'var(--ink-primary)',
            icon: <LinkSimple size={20} weight="bold" />,
            onClick: () => {
              if (shareUrl) void copyShareUrl(shareUrl, 'Reel link copied', onToast);
              else onToast('Reel link copied');
              onDismiss();
            },
          },
          {
            key: 'save',
            label: onDownloadMedia ? (bookmarked ? 'Bookmarked' : 'Bookmark') : (bookmarked ? 'Saved' : 'Save'),
            bg: bookmarked ? 'rgba(255,90,54,0.16)' : 'var(--bg-input)',
            fg: bookmarked ? 'var(--brand)' : 'var(--ink-primary)',
            border: bookmarked ? '1px solid rgba(255,90,54,0.32)' : '1px solid var(--border-hairline)',
            icon: <BookmarkSimple size={20} weight={bookmarked ? 'fill' : 'bold'} />,
            onClick: () => { onToggleBookmark?.(); onDismiss(); },
          },
          ...(canDelete && onDelete ? [{
            key: 'delete',
            label: 'Delete',
            bg: 'rgba(239,68,68,0.15)',
            fg: 'var(--crimson)',
            border: '1px solid rgba(239,68,68,0.35)',
            icon: <Trash size={20} weight="bold" />,
            onClick: () => { onDelete(); onDismiss(); },
          }] : []),
          {
            key: 'report',
            label: 'Report',
            bg: 'rgba(239,68,68,0.14)',
            fg: 'var(--crimson)',
            icon: <Flag size={20} weight="fill" />,
            onClick: () => { onToast('Report submitted'); onDismiss(); },
          },
        ]
      : mode === 'reddit'
        ? [
            ...(onAddToStory ? [{
              key: 'story',
              label: 'Story',
              bg: 'rgba(255,90,54,0.16)',
              fg: 'var(--brand)',
              border: '1px solid rgba(255,90,54,0.32)',
              icon: <PlusCircle size={20} weight="bold" />,
              onClick: () => { onAddToStory(); onDismiss(); },
            }] : []),
            ...(onDownloadMedia ? [{
              key: 'download',
              label: downloadLabel || 'Save media',
              bg: 'var(--bg-input)',
              fg: 'var(--ink-primary)',
              border: '1px solid var(--border-hairline)',
              icon: <DownloadSimple size={20} weight="bold" />,
              onClick: () => { onDownloadMedia(); onDismiss(); },
            }] : []),
            {
              key: 'crosspost',
              label: crossposted ? 'Uncrosspost' : 'Crosspost',
              bg: crossposted ? 'rgba(239,68,68,0.14)' : 'var(--bg-input)',
              fg: crossposted ? 'var(--crimson)' : 'var(--ink-primary)',
              border: crossposted ? '1px solid rgba(239,68,68,0.32)' : '1px solid var(--border-hairline)',
              icon: <Repeat size={20} weight="bold" />,
              onClick: () => { (onToggleCrosspost ?? onSecondaryAction)?.(); onDismiss(); },
            },
            {
              key: 'copy',
              label: 'Copy link',
              bg: 'var(--bg-input)',
              fg: 'var(--ink-primary)',
              border: '1px solid var(--border-hairline)',
              icon: <LinkSimple size={20} weight="bold" />,
              onClick: () => {
                if (shareUrl) void copyShareUrl(shareUrl, 'Thread link copied', onToast);
                else onToast('Thread link copied');
                onDismiss();
              },
            },
            {
              key: 'save',
              label: bookmarked ? 'Saved' : 'Save',
              bg: bookmarked ? 'rgba(255,90,54,0.16)' : 'var(--bg-input)',
              fg: bookmarked ? 'var(--brand)' : 'var(--ink-primary)',
              border: bookmarked ? '1px solid rgba(255,90,54,0.32)' : '1px solid var(--border-hairline)',
              icon: <BookmarkSimple size={20} weight={bookmarked ? 'fill' : 'bold'} />,
              onClick: () => { onToggleBookmark?.(); onDismiss(); },
            },
            {
              key: 'more',
              label: 'More',
              bg: 'var(--bg-input)',
              fg: 'var(--ink-primary)',
              border: '1px solid var(--border-hairline)',
              icon: <Export size={20} weight="bold" />,
              onClick: () => {
                if (shareUrl) void nativeShareUrl({ title: shareTitle, text: shareText, url: shareUrl, onToast });
                else onToast('Opened system share');
                onDismiss();
              },
            },
          ]
        : [
            ...(onAddToStory ? [{
              key: 'story',
              label: 'Story',
              bg: 'rgba(255,90,54,0.16)',
              fg: 'var(--brand)',
              border: '1px solid rgba(255,90,54,0.32)',
              icon: <PlusCircle size={20} weight="bold" />,
              onClick: () => { onAddToStory(); onDismiss(); },
            }] : []),
            ...(onDownloadMedia ? [{
              key: 'download',
              label: downloadLabel || 'Save media',
              bg: 'var(--bg-input)',
              fg: 'var(--ink-primary)',
              border: '1px solid var(--border-hairline)',
              icon: <DownloadSimple size={20} weight="bold" />,
              onClick: () => { onDownloadMedia(); onDismiss(); },
            }] : []),
            {
              key: 'quote',
              label: 'Quote',
              bg: 'var(--bg-input)',
              fg: 'var(--ink-primary)',
              border: '1px solid var(--border-hairline)',
              icon: <PencilSimpleLine size={20} weight="bold" />,
              onClick: () => { onSecondaryAction?.(); onDismiss(); },
            },
            {
              key: 'repost',
              label: reposted ? 'Undo' : 'Repost',
              bg: reposted ? 'rgba(16,185,129,0.18)' : 'var(--bg-input)',
              fg: reposted ? 'var(--emerald)' : 'var(--ink-primary)',
              border: reposted ? '1px solid rgba(16,185,129,0.35)' : '1px solid var(--border-hairline)',
              icon: <Repeat size={20} weight="bold" />,
              onClick: () => { onToggleRepost?.(); onDismiss(); },
            },
            {
              key: 'copy',
              label: 'Copy link',
              bg: 'var(--bg-input)',
              fg: 'var(--ink-primary)',
              border: '1px solid var(--border-hairline)',
              icon: <Copy size={20} weight="bold" />,
              onClick: () => {
                if (shareUrl) void copyShareUrl(shareUrl, 'Post link copied', onToast);
                else onToast('Post link copied');
                onDismiss();
              },
            },
            {
              key: 'save',
              label: bookmarked ? 'Saved' : 'Save',
              bg: bookmarked ? 'rgba(255,90,54,0.16)' : 'var(--bg-input)',
              fg: bookmarked ? 'var(--brand)' : 'var(--ink-primary)',
              border: bookmarked ? '1px solid rgba(255,90,54,0.32)' : '1px solid var(--border-hairline)',
              icon: <BookmarkSimple size={20} weight={bookmarked ? 'fill' : 'bold'} />,
              onClick: () => { onToggleBookmark?.(); onDismiss(); },
            },
            {
              key: 'more',
              label: 'Share',
              bg: 'var(--bg-input)',
              fg: 'var(--ink-primary)',
              border: '1px solid var(--border-hairline)',
              icon: <Export size={20} weight="bold" />,
              onClick: () => {
                if (shareUrl) void nativeShareUrl({ title: shareTitle, text: shareText, url: shareUrl, onToast });
                else onToast('Opened system share');
                onDismiss();
              },
            },
          ];

  return (
    <div className="sheet-backdrop" style={{ ...backdropStyle, zIndex: 260 }} onClick={onDismiss}>
      <div
        className="sheet-panel verified-sheet-panel"
        style={panelStyle}
        onClick={(e) => e.stopPropagation()}
        role="dialog"
        aria-modal="true"
        aria-label={title}
      >
        <div {...handleProps} style={{ paddingTop: 10, paddingBottom: 4, display: 'flex', justifyContent: 'center' }}>
          <div className="sheet-handle" />
        </div>

        <div style={{ padding: '4px 0 22px', display: 'flex', flexDirection: 'column', gap: 16 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 20px' }}>
            <strong style={{ fontSize: 16, fontWeight: 800, color: 'var(--ink-primary)' }}>{title}</strong>
            <button type="button" className="top-circle-btn" style={{ width: 30, height: 30 }} onClick={onDismiss} aria-label="Close">
              <X size={15} weight="bold" />
            </button>
          </div>

          <div style={{ margin: '0 20px', height: 38, borderRadius: 99, background: 'var(--bg-input)', display: 'flex', alignItems: 'center', gap: 8, padding: '0 13px' }}>
            <MagnifyingGlass size={15} color="var(--ink-muted)" weight="bold" />
            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search friends to send..."
              style={{ flex: 1, background: 'transparent', border: 'none', outline: 'none', color: 'var(--ink-primary)', fontSize: 13.5 }}
            />
          </div>

          {displayedFriends.length === 0 ? (
            <div style={{ padding: '4px 20px', fontSize: 12.5, color: 'var(--ink-muted)' }}>
              {query.trim() ? 'No matching friends or following' : 'Only friends and people you follow can receive shared posts'}
            </div>
          ) : (
            <div className="h-scroll" style={{ gap: 14, padding: '0 20px 2px' }}>
              {displayedFriends.map((c) => {
                const wasSent = Boolean(sentHandles[c.handle.toLowerCase()]);
                return (
                  <button
                    key={c.handle}
                    type="button"
                    disabled={wasSent}
                    onClick={() => {
                      setSentHandles((prev) => ({ ...prev, [c.handle.toLowerCase()]: true }));
                      onSendToFriend(c);
                    }}
                    style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 6, flexShrink: 0, width: 68 }}
                  >
                    <span style={{ position: 'relative', display: 'inline-flex' }}>
                      <Avatar initials={c.initials} color={c.color} src={c.avatarUrl} shape={c.isSquare && c.isOrg ? 'square' : 'circle'} size={50} />
                      {wasSent && (
                        <span style={{ position: 'absolute', right: -1, bottom: -1, width: 18, height: 18, borderRadius: '50%', background: '#FF5A36', border: '1.5px solid var(--sheet-bg, #15171F)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                          <Check size={10} weight="bold" />
                        </span>
                      )}
                    </span>
                    <span style={{ fontSize: 11.5, fontWeight: 600, color: wasSent ? '#FF5A36' : 'var(--ink-secondary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis', maxWidth: 68 }}>
                      {wasSent ? 'Sent' : c.name}
                    </span>
                  </button>
                );
              })}
            </div>
          )}

          <div className="verified-sheet-divider" style={{ margin: '0 20px' }} />

          <div className="h-scroll" style={{ gap: 12, padding: '0 20px 2px' }}>
            {actions.map((a) => (
              <button
                key={a.key}
                type="button"
                onClick={a.onClick}
                style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 7, flexShrink: 0, width: 70 }}
              >
                <span
                  style={{
                    width: 50,
                    height: 50,
                    borderRadius: '50%',
                    background: a.bg,
                    color: a.fg,
                    border: ('border' in a && a.border) ? String(a.border) : 'none',
                    display: 'inline-flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                  }}
                >
                  {a.icon}
                </span>
                <span style={{ fontSize: 11.5, fontWeight: 600, color: 'var(--ink-secondary)', textAlign: 'center', whiteSpace: 'nowrap' }}>
                  {a.label}
                </span>
              </button>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}

interface ReelRepostNoteSheetProps {
  creatorHandle: string;
  initialNote: string;
  userInitials: string;
  userColor: string;
  userAvatarUrl?: string;
  userAvatarShape?: AvatarShape;
  onSaveNote: (note: string) => void;
  onRemoveRepost: () => void;
  onDismiss: () => void;
}

const QUICK_REPOST_NOTES = ['😂', '🔥', '😭', '💀', '💯', 'Real'];

export function ReelRepostNoteSheet({
  creatorHandle,
  initialNote,
  userInitials,
  userColor,
  userAvatarUrl,
  userAvatarShape = 'circle',
  onSaveNote,
  onRemoveRepost,
  onDismiss,
}: ReelRepostNoteSheetProps) {
  const [draft, setDraft] = useState(initialNote);
  const { panelStyle, backdropStyle, handleProps } = useDraggableSheet({ onDismiss, allowExpand: false });
  const mentionQuery = activeMentionQuery(draft);

  return (
    <div className="sheet-backdrop" style={{ ...backdropStyle, zIndex: 265 }} onClick={onDismiss}>
      <div
        className="sheet-panel verified-sheet-panel"
        style={panelStyle}
        onClick={(e) => e.stopPropagation()}
        role="dialog"
        aria-modal="true"
        aria-label="Add a thought"
      >
        <div {...handleProps} style={{ paddingTop: 10, paddingBottom: 4, display: 'flex', justifyContent: 'center' }}>
          <div className="sheet-handle" />
        </div>

        <div style={{ padding: '4px 20px 20px', display: 'flex', flexDirection: 'column', gap: 14 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
              <span style={{ position: 'relative', display: 'inline-flex' }}>
                <Avatar initials={userInitials} color={userColor} src={userAvatarUrl} shape={userAvatarShape} size={34} />
                <span style={{ position: 'absolute', right: -1, bottom: -1, width: 15, height: 15, borderRadius: '50%', background: '#F5B82E', color: '#0C0C0E', border: '1.5px solid var(--bg-sheet, var(--bg-canvas))', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
                  <Repeat size={9} weight="bold" />
                </span>
              </span>
              <div>
                <div style={{ fontSize: 16, fontWeight: 800, color: 'var(--ink-primary)' }}>
                  {initialNote ? 'Edit thought' : 'Add a thought'}
                </div>
                <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>
                  Friends see this note on @{creatorHandle}&apos;s reel
                </div>
              </div>
            </div>
            <button type="button" className="top-circle-btn" style={{ width: 30, height: 30 }} onClick={onDismiss} aria-label="Close">
              <X size={15} weight="bold" />
            </button>
          </div>

          {mentionQuery !== null && (
            <MentionSuggestions
              query={mentionQuery}
              onSelect={(handle) => setDraft((prev) => insertMentionHandle(prev, handle).slice(0, 80))}
            />
          )}

          <div
            style={{
              borderRadius: 16,
              background: 'var(--bg-input)',
              border: '1px solid var(--border-hairline)',
              padding: '12px 14px',
              display: 'flex',
              flexDirection: 'column',
              gap: 6,
            }}
          >
            <textarea
              value={draft}
              maxLength={80}
              rows={2}
              placeholder="Say something about this reel..."
              onChange={(e) => setDraft(e.target.value.slice(0, 80))}
              style={{
                width: '100%',
                border: 'none',
                outline: 'none',
                resize: 'none',
                background: 'transparent',
                color: 'var(--ink-primary)',
                caretColor: 'var(--brand)',
                fontSize: 14.5,
                lineHeight: 1.4,
                fontFamily: 'inherit',
              }}
            />
            <span style={{ alignSelf: 'flex-end', fontSize: 11, color: 'var(--ink-muted)' }}>{draft.length}/80</span>
          </div>

          <div className="h-scroll" style={{ gap: 8 }}>
            {QUICK_REPOST_NOTES.map((chip) => (
              <button
                key={chip}
                type="button"
                onClick={() => {
                  const next = draft.trim() ? `${draft} ${chip}` : chip;
                  if (next.length <= 80) setDraft(next);
                }}
                style={{
                  flexShrink: 0,
                  padding: '6px 12px',
                  borderRadius: 99,
                  background: 'var(--bg-input)',
                  border: '1px solid var(--border-hairline)',
                  color: 'var(--ink-primary)',
                  fontSize: 13,
                  fontWeight: 600,
                }}
              >
                {chip}
              </button>
            ))}
          </div>

          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', paddingTop: 2 }}>
            <button
              type="button"
              onClick={onRemoveRepost}
              style={{ color: 'var(--crimson)', fontSize: 13.5, fontWeight: 700, padding: '8px 6px' }}
            >
              Remove repost
            </button>
            <button
              type="button"
              onClick={() => onSaveNote(draft.trim())}
              style={{
                height: 40,
                padding: '0 22px',
                borderRadius: 99,
                background: 'var(--brand)',
                color: '#FFFFFF',
                fontSize: 14,
                fontWeight: 700,
              }}
            >
              {draft.trim() ? (initialNote ? 'Save' : 'Post note') : 'Done'}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}

interface CrosspostPickerSheetProps {
  sourceCommunity: string;
  postTitle: string;
  communities?: CommunityItem[];
  onSelectCommunity: (community: string, color: string) => void;
  onDismiss: () => void;
}

export function CrosspostPickerSheet({
  sourceCommunity,
  postTitle,
  communities = [],
  onSelectCommunity,
  onDismiss,
}: CrosspostPickerSheetProps) {
  const { panelStyle, backdropStyle, handleProps } = useDraggableSheet({ onDismiss, allowExpand: false });
  const targets = communities.filter((c) => c.slug !== sourceCommunity);

  return (
    <div className="sheet-backdrop" style={{ ...backdropStyle, zIndex: 265 }} onClick={onDismiss}>
      <div
        className="sheet-panel verified-sheet-panel"
        style={panelStyle}
        onClick={(e) => e.stopPropagation()}
        role="dialog"
        aria-modal="true"
        aria-label="Crosspost to Squad"
      >
        <div {...handleProps} style={{ paddingTop: 10, paddingBottom: 4, display: 'flex', justifyContent: 'center' }}>
          <div className="sheet-handle" />
        </div>
        <div style={{ padding: '4px 20px 22px', display: 'flex', flexDirection: 'column', gap: 12 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
            <div style={{ minWidth: 0 }}>
              <div style={{ fontSize: 16, fontWeight: 800, color: 'var(--ink-primary)' }}>Crosspost to Squad</div>
              <div style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                {postTitle}
              </div>
            </div>
            <button type="button" className="top-circle-btn" style={{ width: 30, height: 30, flexShrink: 0 }} onClick={onDismiss} aria-label="Close">
              <X size={15} weight="bold" />
            </button>
          </div>
          <div className="verified-sheet-divider" />
          <div style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
            {targets.length === 0 ? (
              <div style={{ padding: '18px 6px', fontSize: 13.5, color: 'var(--ink-muted)' }}>
                Create or join another Squad to crosspost.
              </div>
            ) : targets.map((target) => {
              const mono = (target.name || target.slug.replace(/^k\//, '')).slice(0, 2).toUpperCase();
              return (
                <button
                  key={target.slug}
                  type="button"
                  onClick={() => { onSelectCommunity(target.slug, target.accentColor); onDismiss(); }}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 12,
                    padding: '10px 6px',
                    borderRadius: 14,
                    textAlign: 'left',
                    width: '100%',
                  }}
                >
                  <Avatar initials={mono} color={target.accentColor} src={target.avatarUrl} shape="circle" size={34} />
                  <div style={{ flex: 1, minWidth: 0 }}>
                    <div style={{ fontSize: 14.5, fontWeight: 700, color: 'var(--ink-primary)' }}>{target.slug}</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{target.membersCount} members</div>
                  </div>
                  <CaretRight size={14} weight="bold" color="var(--ink-muted)" />
                </button>
              );
            })}
          </div>
        </div>
      </div>
    </div>
  );
}
