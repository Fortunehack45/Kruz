import { useState } from 'react';
import {
  BookmarkSimple,
  CaretRight,
  Copy,
  Export,
  EyeSlash,
  Flag,
  LinkSimple,
  PencilSimpleLine,
  PlusCircle,
  Repeat,
  UsersThree,
  X,
} from '@phosphor-icons/react';
import { Avatar } from './Avatar';
import type { CommunityItem } from '../types';
import { copyShareUrl, nativeShareUrl } from '../services/shareLinks';
import { activeMentionQuery, insertMentionHandle, MentionSuggestions } from './RichText';
import { useDraggableSheet } from './useDraggableSheet';

const SHARE_CONTACTS: { name: string; initials: string; color: string; avatar?: string }[] = [];

interface ShareSheetProps {
  mode: 'tiktok' | 'x' | 'reddit';
  title?: string;
  shareUrl?: string;
  shareTitle?: string;
  shareText?: string;
  reposted?: boolean;
  bookmarked?: boolean;
  crossposted?: boolean;
  onToggleRepost?: () => void;
  onToggleBookmark?: () => void;
  onToggleCrosspost?: () => void;
  onSecondaryAction?: () => void; // Quote (X) / Crosspost (Reddit) / Add to Story (TikTok)
  onSendToFriend: (name: string) => void;
  onToast: (msg: string) => void;
  onDismiss: () => void;
}

export function ShareSheet({
  mode,
  title = 'Send to',
  shareUrl = '',
  shareTitle = 'Kruz',
  shareText = '',
  reposted = false,
  bookmarked = false,
  crossposted = false,
  onToggleRepost,
  onToggleBookmark,
  onToggleCrosspost,
  onSecondaryAction,
  onSendToFriend,
  onToast,
  onDismiss,
}: ShareSheetProps) {
  const { panelStyle, backdropStyle, handleProps } = useDraggableSheet({ onDismiss, allowExpand: false });

  const actions =
    mode === 'tiktok'
      ? [
          {
            key: 'repost',
            label: reposted ? 'Reposted' : 'Repost',
            bg: reposted ? '#22C55E' : '#F5B82E',
            fg: '#0C0C0E',
            icon: <Repeat size={21} weight="bold" />,
            onClick: () => { onToggleRepost?.(); onDismiss(); },
          },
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
            key: 'story',
            label: 'Story',
            bg: 'rgba(255,90,54,0.16)',
            fg: 'var(--brand)',
            border: '1px solid rgba(255,90,54,0.32)',
            icon: <PlusCircle size={20} weight="bold" />,
            onClick: () => { onSecondaryAction?.(); onToast('Shared to your Story'); onDismiss(); },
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
            key: 'duet',
            label: 'Duet',
            bg: 'var(--bg-input)',
            fg: 'var(--ink-primary)',
            border: '1px solid var(--border-hairline)',
            icon: <UsersThree size={20} weight="bold" />,
            onClick: () => { onToast('Opening Duet recorder…'); onDismiss(); },
          },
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
            {
              key: 'crosspost',
              label: crossposted ? 'Uncrosspost' : 'Crosspost',
              bg: crossposted ? 'rgba(239,68,68,0.14)' : 'rgba(255,90,54,0.16)',
              fg: crossposted ? 'var(--crimson)' : 'var(--brand)',
              border: crossposted ? '1px solid rgba(239,68,68,0.32)' : '1px solid rgba(255,90,54,0.32)',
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
              key: 'hide',
              label: 'Hide',
              bg: 'var(--bg-input)',
              fg: 'var(--ink-primary)',
              border: '1px solid var(--border-hairline)',
              icon: <EyeSlash size={20} weight="bold" />,
              onClick: () => { onToast('Thread hidden'); onDismiss(); },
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
            {
              key: 'quote',
              label: 'Quote',
              bg: 'rgba(255,90,54,0.16)',
              fg: 'var(--brand)',
              border: '1px solid rgba(255,90,54,0.32)',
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
    <div className="sheet-backdrop" style={{ ...backdropStyle, zIndex: 98 }} onClick={onDismiss}>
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

          <div className="h-scroll" style={{ gap: 14, padding: '0 20px 2px' }}>
            {SHARE_CONTACTS.map((c) => (
              <button
                key={c.name}
                type="button"
                onClick={() => { onSendToFriend(c.name); onDismiss(); }}
                style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 6, flexShrink: 0, width: 68 }}
              >
                <Avatar initials={c.initials} color={c.color} src={c.avatar} shape="circle" size={50} />
                <span style={{ fontSize: 11.5, fontWeight: 600, color: 'var(--ink-secondary)', whiteSpace: 'nowrap' }}>{c.name}</span>
              </button>
            ))}
          </div>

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
  onSaveNote,
  onRemoveRepost,
  onDismiss,
}: ReelRepostNoteSheetProps) {
  const [draft, setDraft] = useState(initialNote);
  const { panelStyle, backdropStyle, handleProps } = useDraggableSheet({ onDismiss, allowExpand: false });
  const mentionQuery = activeMentionQuery(draft);

  return (
    <div className="sheet-backdrop" style={{ ...backdropStyle, zIndex: 99 }} onClick={onDismiss}>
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
                <Avatar initials={userInitials} color={userColor} src={userAvatarUrl} size={34} />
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
    <div className="sheet-backdrop" style={{ ...backdropStyle, zIndex: 99 }} onClick={onDismiss}>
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
