import { useState } from 'react';
import {
  ArrowLeft,
  Bell,
  BellSlash,
  BookmarkSimple,
  CalendarBlank,
  ChatCircle,
  Clock,
  Heart,
  MusicNotes,
  NotePencil,
  PaperPlaneRight,
  Play,
  Repeat,
  ShareFat,
  Trash,
  UploadSimple,
} from '@phosphor-icons/react';
import type { CommunityItem, PostDraftItem, ScheduledPostItem, UserProfile } from '../types';
import { Avatar } from './Avatar';
import { AffiliateBadge, KzCoinMark, VerifiedSeal, VoteDownGlyph, VoteUpGlyph } from './Icons';
import { MediaGrid } from './MediaGrid';
import { LinkPreviewCard } from './LinkPreviewCard';
import { RichText } from './RichText';
import { stripPreviewUrlFromText } from '../utils/linkPreview';

interface DraftsScheduledModalProps {
  initialTab?: 'drafts' | 'scheduled';
  drafts: PostDraftItem[];
  scheduledPosts: ScheduledPostItem[];
  user?: UserProfile;
  campus?: string;
  communities?: CommunityItem[];
  onEditDraft: (draft: PostDraftItem) => void;
  onSetDraftReminder: (draft: PostDraftItem, reminderAtIso: string | null) => Promise<void> | void;
  onDeleteDraft: (draftId: string) => Promise<void> | void;
  onEditScheduled: (post: ScheduledPostItem) => void;
  onReschedulePost: (post: ScheduledPostItem, scheduledForIso: string) => Promise<void> | void;
  onPublishScheduledNow: (post: ScheduledPostItem) => Promise<void> | void;
  onDeleteScheduled: (postId: string) => Promise<void> | void;
  onClose: () => void;
  onToast?: (msg: string) => void;
}

function toLocalDatetimeInputValue(iso?: string | null): string {
  const d = iso ? new Date(iso) : new Date(Date.now() + 3600_000);
  if (Number.isNaN(d.getTime())) return '';
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

function formatReadableWhen(iso?: string | null): string {
  if (!iso) return 'Not set';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return String(iso);
  return d.toLocaleString([], {
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

function formatRelativeCountdown(iso?: string | null): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  const diffMin = Math.round((d.getTime() - Date.now()) / 60_000);
  if (diffMin <= 0) return 'due soon';
  if (diffMin < 60) return `in ${diffMin}m`;
  const diffHr = Math.round(diffMin / 60);
  if (diffHr < 24) return `in ${diffHr}h`;
  const diffDays = Math.round(diffHr / 24);
  return `in ${diffDays}d`;
}

function draftPreviewText(d: PostDraftItem): string {
  if (d.kind === 'squad') {
    const t = (d.title || '').trim();
    const b = (d.thread_items_json?.[0]?.text || '').trim();
    return t && b ? `${t} · ${b}` : t || b || 'Untitled Squad draft';
  }
  const first = (d.thread_items_json?.[0]?.text || '').trim();
  if (first) return first;
  if (d.media_json?.length) return `${d.media_json.length} media attachment${d.media_json.length > 1 ? 's' : ''}`;
  return d.kind === 'reel' ? 'Untitled Reel draft' : 'Empty draft';
}

function ThreadPreviewRail({
  items,
  authorName,
  authorHandle,
  authorInitials,
  authorAccent,
  authorAvatarUrl,
  authorShape,
  verified,
  badgeVariant,
  affiliatedOrg,
  affiliatedOrgAvatarUrl,
  statusLabel,
  pollJson,
  linkPreview,
  showActions = false,
}: {
  items: Array<{ text?: string; media_items?: any[] }>;
  authorName: string;
  authorHandle: string;
  authorInitials: string;
  authorAccent: string;
  authorAvatarUrl?: string;
  authorShape: 'circle' | 'square';
  verified?: boolean;
  badgeVariant: 'gov' | 'org' | 'premium';
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  statusLabel: string;
  pollJson?: any;
  linkPreview?: any;
  showActions?: boolean;
}) {
  const [expanded, setExpanded] = useState(false);
  const safeItems = items.length > 0 ? items : [{ text: '', media_items: [] }];
  const visibleLimit = expanded || safeItems.length <= 3 ? safeItems.length : 2;
  const visible = safeItems.slice(0, visibleLimit);
  const hiddenCount = Math.max(0, safeItems.length - visible.length);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 0 }}>
      {visible.map((part, idx) => {
        const isLastVisible = idx === visible.length - 1;
        const hasLineBelow = !isLastVisible || hiddenCount > 0;
        const rawText = (part.text || '').trim();
        const partBody = idx === 0 && linkPreview ? stripPreviewUrlFromText(rawText, linkPreview) : rawText;
        const partMedia = Array.isArray(part.media_items) ? part.media_items : [];
        return (
          <div key={idx} style={{ display: 'flex', gap: 10 }}>
            <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', width: 38, flexShrink: 0 }}>
              <Avatar
                initials={authorInitials}
                color={authorAccent}
                src={authorAvatarUrl}
                shape={authorShape}
                size={idx === 0 ? 38 : 30}
              />
              {hasLineBelow && (
                <div
                  aria-hidden="true"
                  style={{
                    width: 2,
                    flex: 1,
                    minHeight: 18,
                    marginTop: 4,
                    marginBottom: 4,
                    borderRadius: 99,
                    background: 'var(--border-strong)',
                    opacity: 0.72,
                  }}
                />
              )}
            </div>
            <div style={{ flex: 1, minWidth: 0, paddingBottom: hasLineBelow ? 12 : 0 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 4, flexWrap: 'wrap' }}>
                <strong style={{ fontSize: idx === 0 ? 14.5 : 13.5, color: 'var(--ink-primary)', letterSpacing: '-0.015em' }}>
                  {authorName}
                </strong>
                {verified && <VerifiedSeal size={idx === 0 ? 13 : 11.5} variant={badgeVariant} />}
                {affiliatedOrg && (
                  <AffiliateBadge orgName={affiliatedOrg} avatarUrl={affiliatedOrgAvatarUrl} size={idx === 0 ? 13.5 : 12} />
                )}
                <span style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>
                  @{authorHandle} · {idx === 0 ? statusLabel : `${idx + 1}/${safeItems.length}`}
                </span>
              </div>
              {partBody ? (
                <div style={{ marginTop: 4, fontSize: 14.25, lineHeight: 1.44, color: 'var(--ink-primary)', whiteSpace: 'pre-wrap' }}>
                  <RichText text={partBody} />
                </div>
              ) : null}
              {partMedia.length > 0 && (
                <div style={{ marginTop: 8 }}>
                  <MediaGrid media={partMedia} maxHeight={idx === 0 ? 240 : 180} />
                </div>
              )}
              {idx === 0 && pollJson && <ScheduledPollPreview pollJson={pollJson} />}
              {idx === 0 && linkPreview && (
                <div style={{ marginTop: 8 }}>
                  <LinkPreviewCard preview={linkPreview} />
                </div>
              )}
              {idx === 0 && showActions && safeItems.length === 1 && (
                <div
                  aria-hidden="true"
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'space-between',
                    marginTop: 10,
                    paddingRight: 8,
                    color: 'var(--ink-muted)',
                    opacity: 0.42,
                    pointerEvents: 'none',
                  }}
                >
                  <ChatCircle size={17} />
                  <Heart size={17} />
                  <Repeat size={17} />
                  <KzCoinMark size={15} />
                  <BookmarkSimple size={16} />
                  <UploadSimple size={16} />
                </div>
              )}
            </div>
          </div>
        );
      })}
      {hiddenCount > 0 && (
        <button
          type="button"
          onClick={() => setExpanded(true)}
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: 10,
            paddingTop: 2,
            color: 'var(--brand)',
            fontSize: 13,
            fontWeight: 700,
            textAlign: 'left',
          }}
        >
          <span style={{ width: 38, display: 'inline-flex', justifyContent: 'center', color: 'var(--ink-muted)', fontSize: 11 }}>
            •••
          </span>
          <span>Show {hiddenCount} more {hiddenCount === 1 ? 'post' : 'posts'}</span>
        </button>
      )}
      {expanded && safeItems.length > 3 && (
        <button
          type="button"
          onClick={() => setExpanded(false)}
          style={{
            marginTop: 8,
            marginLeft: 48,
            alignSelf: 'flex-start',
            color: 'var(--ink-muted)',
            fontSize: 12.5,
            fontWeight: 600,
          }}
        >
          Show less
        </button>
      )}
    </div>
  );
}

function ScheduledPollPreview({ pollJson }: { pollJson: any }) {
  const options = Array.isArray(pollJson?.options) ? pollJson.options : [];
  if (options.length < 2) return null;
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 6, marginTop: 8 }}>
      {options.slice(0, 4).map((opt: any, idx: number) => {
        const label = typeof opt === 'string' ? opt : String(opt?.label || `Option ${idx + 1}`);
        return (
          <div
            key={idx}
            style={{
              height: 36,
              borderRadius: 10,
              background: 'var(--bg-card)',
              border: '1px solid var(--border-hairline)',
              padding: '0 12px',
              display: 'flex',
              alignItems: 'center',
              fontSize: 13,
              fontWeight: 600,
              color: 'var(--ink-primary)',
            }}
          >
            {label}
          </div>
        );
      })}
      <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>
        Poll starts when published
      </div>
    </div>
  );
}

export function DraftsScheduledModal({
  initialTab = 'drafts',
  drafts,
  scheduledPosts,
  user,
  campus,
  communities = [],
  onEditDraft,
  onSetDraftReminder,
  onDeleteDraft,
  onEditScheduled,
  onReschedulePost,
  onPublishScheduledNow,
  onDeleteScheduled,
  onClose,
  onToast,
}: DraftsScheduledModalProps) {
  const [tab, setTab] = useState<'drafts' | 'scheduled'>(initialTab);
  const [reminderPickerId, setReminderPickerId] = useState<string | null>(null);
  const [reminderLocalInput, setReminderLocalInput] = useState<string>(() => toLocalDatetimeInputValue());
  const [rescheduleId, setRescheduleId] = useState<string | null>(null);
  const [rescheduleLocalInput, setRescheduleLocalInput] = useState<string>(() => toLocalDatetimeInputValue());
  const [busyId, setBusyId] = useState<string | null>(null);

  const authorName = user?.name || 'You';
  const authorHandle = (user?.handle || 'you').replace(/^@+/, '');
  const authorInitials = user?.initials || authorName.slice(0, 2).toUpperCase() || 'K';
  const authorAccent = user?.accentColor || '#2E323B';
  const isOrgUser = Boolean(user?.subscriptionTier?.startsWith('org_'));
  const isGovUser = Boolean(user?.isGov || user?.subscriptionTier?.startsWith('gov_'));
  const authorShape = user?.avatarShape === 'square' || isOrgUser ? 'square' : 'circle';
  const badgeVariant: 'gov' | 'org' | 'premium' = isGovUser ? 'gov' : isOrgUser ? 'org' : 'premium';

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 140,
        background: 'var(--bg-canvas)',
        display: 'flex',
        flexDirection: 'column',
        width: '100%',
        height: '100dvh',
        overflow: 'hidden',
      }}
    >
      <div
        style={{
          position: 'sticky',
          top: 0,
          zIndex: 10,
          flexShrink: 0,
          background: 'var(--bg-canvas)',
          borderBottom: '1px solid var(--border-hairline)',
          paddingTop: 'var(--safe-top, 0px)',
        }}
      >
        <div
          style={{
            maxWidth: 720,
            width: '100%',
            margin: '0 auto',
            height: 56,
            padding: '0 16px',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            gap: 12,
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 12, minWidth: 0 }}>
            <button
              type="button"
              className="top-circle-btn"
              onClick={onClose}
              aria-label="Back"
            >
              <ArrowLeft size={18} weight="bold" />
            </button>
            <strong style={{ fontSize: 18, fontWeight: 800, letterSpacing: '-0.02em', color: 'var(--ink-primary)' }}>
              Drafts &amp; Scheduled
            </strong>
          </div>
        </div>
        <div
          style={{
            maxWidth: 720,
            width: '100%',
            margin: '0 auto',
            padding: '0 16px',
            display: 'flex',
            gap: 20,
          }}
        >
          <button
            type="button"
            onClick={() => setTab('drafts')}
            style={{
              fontSize: 14.5,
              fontWeight: tab === 'drafts' ? 800 : 600,
              color: tab === 'drafts' ? 'var(--ink-primary)' : 'var(--ink-muted)',
              borderBottom: tab === 'drafts' ? '2px solid var(--brand)' : '2px solid transparent',
              padding: '8px 0 10px',
            }}
          >
            Drafts ({drafts.length})
          </button>
          <button
            type="button"
            onClick={() => setTab('scheduled')}
            style={{
              fontSize: 14.5,
              fontWeight: tab === 'scheduled' ? 800 : 600,
              color: tab === 'scheduled' ? 'var(--ink-primary)' : 'var(--ink-muted)',
              borderBottom: tab === 'scheduled' ? '2px solid var(--brand)' : '2px solid transparent',
              padding: '8px 0 10px',
            }}
          >
            Scheduled ({scheduledPosts.length})
          </button>
        </div>
      </div>

      <div style={{ flex: 1, minHeight: 0, overflowY: 'auto' }}>
        <div
          style={{
            maxWidth: 720,
            width: '100%',
            margin: '0 auto',
            padding: '16px 16px calc(32px + var(--safe-bottom, 0px))',
            display: 'flex',
            flexDirection: 'column',
            gap: 14,
          }}
        >
          {tab === 'drafts' ? (
            drafts.length === 0 ? (
              <div style={{ padding: '44px 16px', textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>
                <NotePencil size={32} style={{ margin: '0 auto 10px', opacity: 0.6 }} />
                <div style={{ fontWeight: 700, color: 'var(--ink-primary)', marginBottom: 4 }}>No saved drafts</div>
                <div>Save a post, thread, Squad discussion, or Reel draft to finish it later.</div>
              </div>
            ) : (
              drafts.map((d) => {
                const isPickingRem = reminderPickerId === d.id;
                const threadLen = Math.max(1, d.thread_items_json?.length || 1);
                return (
                  <div
                    key={d.id}
                    style={{
                      padding: 14,
                      borderRadius: 16,
                      background: 'var(--bg-subtle)',
                      border: '1px solid var(--border-hairline)',
                      display: 'flex',
                      flexDirection: 'column',
                      gap: 10,
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
                        <span
                          style={{
                            fontSize: 11,
                            fontWeight: 700,
                            textTransform: 'uppercase',
                            padding: '2px 8px',
                            borderRadius: 999,
                            background: 'rgba(255,90,54,0.14)',
                            color: 'var(--brand)',
                          }}
                        >
                          {d.kind === 'pulse' ? 'Post' : d.kind === 'squad' ? 'Squad' : 'Reel'}
                        </span>
                        {threadLen > 1 && (
                          <span style={{ fontSize: 11.5, fontWeight: 600, color: 'var(--ink-secondary)' }}>
                            {threadLen}-part thread
                          </span>
                        )}
                        {d.community_slug && (
                          <span style={{ fontSize: 11.5, fontWeight: 600, color: 'var(--ink-secondary)' }}>
                            {d.community_slug}
                          </span>
                        )}
                      </div>
                      <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>
                        Updated {formatReadableWhen(d.updated_at)}
                      </span>
                    </div>

                    {d.kind === 'pulse' ? (
                      <ThreadPreviewRail
                        items={
                          d.thread_items_json?.length
                            ? d.thread_items_json
                            : [{ text: '', media_items: d.media_json || [] }]
                        }
                        authorName={authorName}
                        authorHandle={authorHandle}
                        authorInitials={authorInitials}
                        authorAccent={authorAccent}
                        authorAvatarUrl={user?.avatarUrl}
                        authorShape={authorShape}
                        verified={user?.verified}
                        badgeVariant={badgeVariant}
                        affiliatedOrg={user?.affiliatedOrg}
                        affiliatedOrgAvatarUrl={user?.affiliatedOrgAvatarUrl}
                        statusLabel="Draft"
                        pollJson={d.poll_json}
                        linkPreview={d.link_preview_json}
                      />
                    ) : (
                      <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                        <div style={{ fontSize: 14, color: 'var(--ink-primary)', lineHeight: 1.42 }}>
                          {draftPreviewText(d)}
                        </div>
                        {d.link_preview_json && <LinkPreviewCard preview={d.link_preview_json} />}
                      </div>
                    )}

                    {d.reminder_at && (
                      <div style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 12, fontWeight: 600, color: 'var(--brand)' }}>
                        <Bell size={13} weight="fill" />
                        Reminder set for {formatReadableWhen(d.reminder_at)}
                      </div>
                    )}

                    {isPickingRem && (
                      <div style={{ display: 'flex', flexDirection: 'column', gap: 8, padding: 10, borderRadius: 12, background: 'var(--bg-canvas)', border: '1px solid var(--border-hairline)' }}>
                        <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                          <button
                            type="button"
                            className="r-chip"
                            style={{ height: 28, fontSize: 11.5 }}
                            onClick={async () => {
                              setBusyId(d.id);
                              await onSetDraftReminder(d, new Date(Date.now() + 3600_000).toISOString());
                              setBusyId(null);
                              setReminderPickerId(null);
                            }}
                          >
                            In 1 hour
                          </button>
                          <button
                            type="button"
                            className="r-chip"
                            style={{ height: 28, fontSize: 11.5 }}
                            onClick={async () => {
                              const tom = new Date(Date.now() + 86400_000);
                              tom.setHours(9, 0, 0, 0);
                              setBusyId(d.id);
                              await onSetDraftReminder(d, tom.toISOString());
                              setBusyId(null);
                              setReminderPickerId(null);
                            }}
                          >
                            Tomorrow 9:00 AM
                          </button>
                        </div>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                          <input
                            type="datetime-local"
                            value={reminderLocalInput}
                            onChange={(e) => setReminderLocalInput(e.target.value)}
                            style={{
                              flex: 1,
                              height: 34,
                              borderRadius: 10,
                              border: '1px solid var(--border-strong)',
                              background: 'var(--bg-subtle)',
                              color: 'var(--ink-primary)',
                              padding: '0 10px',
                              fontSize: 12.5,
                            }}
                          />
                          <button
                            type="button"
                            className="composer-cta"
                            style={{ height: 34, padding: '0 14px', fontSize: 12.5 }}
                            disabled={busyId === d.id || !reminderLocalInput}
                            onClick={async () => {
                              const iso = new Date(reminderLocalInput).toISOString();
                              setBusyId(d.id);
                              await onSetDraftReminder(d, iso);
                              setBusyId(null);
                              setReminderPickerId(null);
                            }}
                          >
                            Save
                          </button>
                        </div>
                      </div>
                    )}

                    <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                      <button
                        type="button"
                        className="r-chip active"
                        style={{ height: 32, fontSize: 12.5 }}
                        onClick={() => onEditDraft(d)}
                      >
                        <NotePencil size={14} weight="bold" /> Edit
                      </button>
                      <button
                        type="button"
                        className="r-chip"
                        style={{ height: 32, fontSize: 12.5 }}
                        onClick={() => {
                          if (d.reminder_at && !isPickingRem) {
                            void onSetDraftReminder(d, null);
                          } else {
                            setReminderLocalInput(toLocalDatetimeInputValue(d.reminder_at));
                            setReminderPickerId(isPickingRem ? null : d.id);
                          }
                        }}
                      >
                        {d.reminder_at ? <BellSlash size={14} /> : <Bell size={14} />}
                        {d.reminder_at ? 'Clear reminder' : 'Set reminder'}
                      </button>
                      <button
                        type="button"
                        className="r-chip"
                        style={{ height: 32, fontSize: 12.5, color: 'var(--crimson)', marginLeft: 'auto' }}
                        disabled={busyId === d.id}
                        onClick={async () => {
                          setBusyId(d.id);
                          await onDeleteDraft(d.id);
                          setBusyId(null);
                        }}
                      >
                        <Trash size={14} /> Delete
                      </button>
                    </div>
                  </div>
                );
              })
            )
          ) : scheduledPosts.length === 0 ? (
            <div style={{ padding: '44px 16px', textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>
              <CalendarBlank size={32} style={{ margin: '0 auto 10px', opacity: 0.6 }} />
              <div style={{ fontWeight: 700, color: 'var(--ink-primary)', marginBottom: 4 }}>No scheduled posts</div>
              <div>Pick a future date and time in the composer to queue posts automatically.</div>
            </div>
          ) : (
            scheduledPosts.map((sp) => {
              const isRescheduling = rescheduleId === sp.id;
              const countdown = formatRelativeCountdown(sp.scheduled_for);
              const kindLabel = sp.kind === 'squad' ? 'Squad' : sp.kind === 'reel' ? 'Reel' : 'Post';
              const displayBody = sp.link_preview_json
                ? stripPreviewUrlFromText(sp.body || '', sp.link_preview_json)
                : (sp.body || '');
              const matchedComm = sp.kind === 'squad'
                ? communities.find((c) => c.slug.toLowerCase() === (sp.community_slug || '').toLowerCase())
                : undefined;
              const commSlug = sp.community_slug || 'k/general';
              const commMono = commSlug.replace(/^k\//i, '').slice(0, 2).toUpperCase() || 'k/';
              const isAnonSquad = sp.kind === 'squad' && (Boolean(sp.anonymous_mask) || (sp.flair || '').toLowerCase() === 'anonymous');
              const reelMedia = sp.kind === 'reel' ? sp.media_json?.[0] : undefined;

              return (
                <article
                  key={sp.id}
                  style={{
                    borderRadius: 18,
                    background: 'var(--bg-subtle)',
                    border: '1px solid var(--border-hairline)',
                    overflow: 'hidden',
                  }}
                >
                  {/* Schedule Metadata Header */}
                  <div
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      gap: 8,
                      padding: '9px 14px',
                      background: 'var(--bg-card)',
                      borderBottom: '1px solid var(--border-hairline)',
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6, minWidth: 0 }}>
                      <Clock size={13.5} weight="bold" color="var(--brand)" style={{ flexShrink: 0 }} />
                      <span style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                        {formatReadableWhen(sp.scheduled_for)}
                      </span>
                      {countdown && (
                        <span style={{ fontSize: 11.5, fontWeight: 600, color: 'var(--ink-muted)', whiteSpace: 'nowrap' }}>
                          · {countdown}
                        </span>
                      )}
                    </div>
                    <span
                      style={{
                        fontSize: 11,
                        fontWeight: 700,
                        padding: '2px 9px',
                        borderRadius: 999,
                        background: 'var(--bg-canvas)',
                        border: '1px solid var(--border-hairline)',
                        color: 'var(--ink-secondary)',
                        flexShrink: 0,
                      }}
                    >
                      {kindLabel}
                    </span>
                  </div>

                  {/* Native Feed-Matched Card Preview */}
                  <div style={{ padding: '13px 14px' }}>
                    {sp.kind === 'pulse' && (
                      <ThreadPreviewRail
                        items={
                          sp.thread_items?.length
                            ? sp.thread_items
                            : [{ text: sp.body || '', media_items: sp.media_json || [] }]
                        }
                        authorName={authorName}
                        authorHandle={authorHandle}
                        authorInitials={authorInitials}
                        authorAccent={authorAccent}
                        authorAvatarUrl={user?.avatarUrl}
                        authorShape={authorShape}
                        verified={user?.verified}
                        badgeVariant={badgeVariant}
                        affiliatedOrg={user?.affiliatedOrg}
                        affiliatedOrgAvatarUrl={user?.affiliatedOrgAvatarUrl}
                        statusLabel="Scheduled"
                        pollJson={sp.poll_json}
                        linkPreview={sp.link_preview_json}
                        showActions
                      />
                    )}

                    {sp.kind === 'squad' && (
                      <div style={{ display: 'flex', flexDirection: 'column', gap: 7 }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                          {matchedComm?.avatarUrl ? (
                            <img
                              src={matchedComm.avatarUrl}
                              alt=""
                              style={{ width: 28, height: 28, borderRadius: '50%', objectFit: 'cover', flexShrink: 0 }}
                            />
                          ) : (
                            <span
                              style={{
                                width: 28,
                                height: 28,
                                borderRadius: '50%',
                                background: matchedComm?.accentColor || '#2C2C32',
                                color: '#fff',
                                fontSize: 11,
                                fontWeight: 800,
                                display: 'inline-flex',
                                alignItems: 'center',
                                justifyContent: 'center',
                                flexShrink: 0,
                              }}
                            >
                              {commMono}
                            </span>
                          )}
                          <div style={{ minWidth: 0, display: 'flex', flexDirection: 'column' }}>
                            <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)' }}>{commSlug}</strong>
                            <div style={{ display: 'flex', alignItems: 'center', gap: 4, fontSize: 12, color: 'var(--ink-muted)' }}>
                              <span>{isAnonSquad ? 'Anonymous' : `u/${authorHandle}`}</span>
                              {!isAnonSquad && user?.verified && <VerifiedSeal size={11.5} variant={badgeVariant} />}
                              {!isAnonSquad && user?.affiliatedOrg && (
                                <AffiliateBadge orgName={user.affiliatedOrg} avatarUrl={user.affiliatedOrgAvatarUrl} size={12} />
                              )}
                              <span>· Scheduled</span>
                            </div>
                          </div>
                          {sp.flair && (
                            <span
                              style={{
                                marginLeft: 'auto',
                                fontSize: 11,
                                fontWeight: 700,
                                color: 'var(--ink-secondary)',
                                background: 'var(--bg-card)',
                                border: '1px solid var(--border-hairline)',
                                borderRadius: 999,
                                padding: '2px 9px',
                              }}
                            >
                              {sp.flair}
                            </span>
                          )}
                        </div>
                        {sp.title && (
                          <strong style={{ fontSize: 16, lineHeight: 1.3, color: 'var(--ink-primary)', letterSpacing: '-0.015em' }}>
                            {sp.title}
                          </strong>
                        )}
                        {displayBody && (
                          <div style={{ fontSize: 14, lineHeight: 1.44, color: 'var(--ink-secondary)', whiteSpace: 'pre-wrap' }}>
                            <RichText text={displayBody} />
                          </div>
                        )}
                        {sp.media_json?.length > 0 && (
                          <MediaGrid media={sp.media_json} maxHeight={240} />
                        )}
                        {sp.link_preview_json && <LinkPreviewCard preview={sp.link_preview_json} />}
                        <div
                          aria-hidden="true"
                          style={{
                            display: 'flex',
                            alignItems: 'center',
                            gap: 10,
                            marginTop: 4,
                            color: 'var(--ink-muted)',
                            opacity: 0.45,
                            pointerEvents: 'none',
                          }}
                        >
                          <span
                            style={{
                              display: 'inline-flex',
                              alignItems: 'center',
                              gap: 5,
                              height: 28,
                              padding: '0 10px',
                              borderRadius: 999,
                              background: 'var(--bg-card)',
                              fontSize: 12,
                              fontWeight: 700,
                            }}
                          >
                            <VoteUpGlyph size={14} /> 0 <VoteDownGlyph size={14} />
                          </span>
                          <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 12 }}>
                            <ChatCircle size={15} /> 0
                          </span>
                          <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 12 }}>
                            <Repeat size={15} /> 0
                          </span>
                          <ShareFat size={15} style={{ marginLeft: 'auto' }} />
                        </div>
                      </div>
                    )}

                    {sp.kind === 'reel' && (
                      <div style={{ display: 'flex', gap: 14, alignItems: 'flex-start', flexWrap: 'wrap' }}>
                        <div
                          style={{
                            position: 'relative',
                            width: 176,
                            aspectRatio: '9 / 16',
                            borderRadius: 16,
                            overflow: 'hidden',
                            background: '#0C0D12',
                            border: '1px solid rgba(255,255,255,0.10)',
                            flexShrink: 0,
                          }}
                        >
                          {reelMedia?.url ? (
                            reelMedia.type === 'video' || /\.(mp4|mov|webm|m4v)(\?|$)/i.test(reelMedia.url) ? (
                              <video
                                src={reelMedia.url}
                                muted
                                playsInline
                                preload="metadata"
                                style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                              />
                            ) : (
                              <img
                                src={reelMedia.url}
                                alt=""
                                style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                              />
                            )
                          ) : (
                            <div
                              style={{
                                width: '100%',
                                height: '100%',
                                background: 'radial-gradient(circle at 50% 35%, #1D2230 0%, #0B0C10 75%)',
                              }}
                            />
                          )}
                          <div
                            style={{
                              position: 'absolute',
                              inset: 0,
                              background: 'linear-gradient(180deg, rgba(0,0,0,0.22) 0%, transparent 38%, rgba(0,0,0,0.84) 100%)',
                              pointerEvents: 'none',
                            }}
                          />
                          <div
                            style={{
                              position: 'absolute',
                              top: 10,
                              right: 10,
                              width: 28,
                              height: 28,
                              borderRadius: '50%',
                              background: 'rgba(0,0,0,0.52)',
                              display: 'flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                              color: '#fff',
                            }}
                          >
                            <Play size={13} weight="fill" />
                          </div>
                          <div
                            aria-hidden="true"
                            style={{
                              position: 'absolute',
                              right: 8,
                              bottom: 58,
                              display: 'flex',
                              flexDirection: 'column',
                              gap: 9,
                              color: 'rgba(255,255,255,0.72)',
                              pointerEvents: 'none',
                            }}
                          >
                            <Heart size={16} weight="fill" />
                            <ChatCircle size={16} weight="fill" />
                            <Repeat size={15} />
                            <ShareFat size={15} weight="fill" />
                          </div>
                          <div style={{ position: 'absolute', left: 9, right: 32, bottom: 9, display: 'flex', flexDirection: 'column', gap: 4 }}>
                            <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                              <Avatar initials={authorInitials} color={authorAccent} src={user?.avatarUrl} shape={authorShape} size={20} />
                              <span style={{ fontSize: 11.5, fontWeight: 700, color: '#fff', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                                @{authorHandle}
                              </span>
                              {user?.verified && <VerifiedSeal size={10.5} variant={badgeVariant} />}
                              {user?.affiliatedOrg && (
                                <AffiliateBadge orgName={user.affiliatedOrg} avatarUrl={user.affiliatedOrgAvatarUrl} size={11} />
                              )}
                            </div>
                            {sp.body && (
                              <div style={{ fontSize: 11.5, lineHeight: 1.32, color: 'rgba(255,255,255,0.92)', display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>
                                {sp.body}
                              </div>
                            )}
                            <div style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 10.5, color: 'rgba(255,255,255,0.78)' }}>
                              <MusicNotes size={11} weight="fill" />
                              <span style={{ whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                                {sp.sound_title || 'Original audio'}
                              </span>
                            </div>
                          </div>
                        </div>

                        <div style={{ flex: 1, minWidth: 160, display: 'flex', flexDirection: 'column', gap: 6, paddingTop: 2 }}>
                          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                            <strong style={{ fontSize: 14.5, color: 'var(--ink-primary)' }}>{authorName}</strong>
                            {user?.verified && <VerifiedSeal size={12.5} variant={badgeVariant} />}
                            {user?.affiliatedOrg && (
                              <AffiliateBadge orgName={user.affiliatedOrg} avatarUrl={user.affiliatedOrgAvatarUrl} size={13} />
                            )}
                          </div>
                          <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>
                            Reel preview{campus ? ` · ${campus}` : ''}
                          </div>
                          <div style={{ fontSize: 14, lineHeight: 1.44, color: 'var(--ink-primary)' }}>
                            {sp.body || 'No caption added yet'}
                          </div>
                          <div style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 12.5, color: 'var(--ink-secondary)', marginTop: 2 }}>
                            <MusicNotes size={14} weight="fill" color="var(--brand)" />
                            {sp.sound_title || 'Original audio'}
                          </div>
                        </div>
                      </div>
                    )}
                  </div>

                  {/* Inline Reschedule Picker */}
                  {isRescheduling && (
                    <div
                      style={{
                        display: 'flex',
                        flexDirection: 'column',
                        gap: 8,
                        margin: '0 14px 12px',
                        padding: 10,
                        borderRadius: 12,
                        background: 'var(--bg-canvas)',
                        border: '1px solid var(--border-hairline)',
                      }}
                    >
                      <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                        {[
                          { label: 'In 1h', ms: 3600_000 },
                          { label: 'In 3h', ms: 3 * 3600_000 },
                          { label: 'Tomorrow 9 AM', ms: null as number | null },
                        ].map((preset) => (
                          <button
                            key={preset.label}
                            type="button"
                            className="r-chip"
                            style={{ height: 28, fontSize: 11.5 }}
                            onClick={() => {
                              let target: Date;
                              if (preset.ms !== null) {
                                target = new Date(Date.now() + preset.ms);
                              } else {
                                target = new Date(Date.now() + 86400_000);
                                target.setHours(9, 0, 0, 0);
                              }
                              setRescheduleLocalInput(toLocalDatetimeInputValue(target.toISOString()));
                            }}
                          >
                            {preset.label}
                          </button>
                        ))}
                      </div>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                        <input
                          type="datetime-local"
                          value={rescheduleLocalInput}
                          onChange={(e) => setRescheduleLocalInput(e.target.value)}
                          style={{
                            flex: 1,
                            height: 34,
                            borderRadius: 10,
                            border: '1px solid var(--border-strong)',
                            background: 'var(--bg-subtle)',
                            color: 'var(--ink-primary)',
                            padding: '0 10px',
                            fontSize: 12.5,
                          }}
                        />
                        <button
                          type="button"
                          className="composer-cta"
                          style={{ height: 34, padding: '0 14px', fontSize: 12.5 }}
                          disabled={busyId === sp.id || !rescheduleLocalInput}
                          onClick={async () => {
                            const targetDate = new Date(rescheduleLocalInput);
                            if (Number.isNaN(targetDate.getTime()) || targetDate.getTime() <= Date.now()) {
                              onToast?.('Choose a future date and time');
                              return;
                            }
                            setBusyId(sp.id);
                            await onReschedulePost(sp, targetDate.toISOString());
                            setBusyId(null);
                            setRescheduleId(null);
                          }}
                        >
                          Save
                        </button>
                      </div>
                    </div>
                  )}

                  {/* Bottom Action Bar */}
                  <div
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: 8,
                      flexWrap: 'wrap',
                      padding: '10px 14px',
                      borderTop: '1px solid var(--border-hairline)',
                      background: 'var(--bg-subtle)',
                    }}
                  >
                    <button
                      type="button"
                      className="r-chip active"
                      style={{ height: 32, fontSize: 12.5 }}
                      onClick={() => onEditScheduled(sp)}
                    >
                      <NotePencil size={14} weight="bold" /> Edit
                    </button>
                    <button
                      type="button"
                      className="r-chip"
                      style={{ height: 32, fontSize: 12.5 }}
                      onClick={() => {
                        setRescheduleLocalInput(toLocalDatetimeInputValue(sp.scheduled_for));
                        setRescheduleId(isRescheduling ? null : sp.id);
                      }}
                    >
                      <CalendarBlank size={14} /> Reschedule
                    </button>
                    <button
                      type="button"
                      className="r-chip"
                      style={{ height: 32, fontSize: 12.5, color: 'var(--emerald)' }}
                      disabled={busyId === sp.id}
                      onClick={async () => {
                        setBusyId(sp.id);
                        await onPublishScheduledNow(sp);
                        setBusyId(null);
                      }}
                    >
                      <PaperPlaneRight size={14} weight="fill" /> Publish now
                    </button>
                    <button
                      type="button"
                      className="r-chip"
                      style={{ height: 32, fontSize: 12.5, color: 'var(--crimson)', marginLeft: 'auto' }}
                      disabled={busyId === sp.id}
                      onClick={async () => {
                        setBusyId(sp.id);
                        await onDeleteScheduled(sp.id);
                        setBusyId(null);
                      }}
                    >
                      <Trash size={14} /> Delete
                    </button>
                  </div>
                </article>
              );
            })
          )}
        </div>
      </div>
    </div>
  );
}
