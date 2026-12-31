import { useState } from 'react';
import {
  ArrowLeft,
  Bell,
  BellSlash,
  CalendarBlank,
  Clock,
  NotePencil,
  PaperPlaneRight,
  Trash,
} from '@phosphor-icons/react';
import type { PostDraftItem, ScheduledPostItem } from '../types';

interface DraftsScheduledModalProps {
  initialTab?: 'drafts' | 'scheduled';
  drafts: PostDraftItem[];
  scheduledPosts: ScheduledPostItem[];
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

function draftPreviewText(d: PostDraftItem): string {
  if (d.kind === 'squad') {
    const t = (d.title || '').trim();
    const b = (d.thread_items_json?.[0]?.text || '').trim();
    return t && b ? `${t} — ${b}` : t || b || 'Untitled Squad draft';
  }
  const first = (d.thread_items_json?.[0]?.text || '').trim();
  if (first) return first;
  if (d.media_json?.length) return `${d.media_json.length} media attachment${d.media_json.length > 1 ? 's' : ''}`;
  return d.kind === 'reel' ? 'Untitled Reel draft' : 'Empty draft';
}

export function DraftsScheduledModal({
  initialTab = 'drafts',
  drafts,
  scheduledPosts,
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
            gap: 10,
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
                          {d.kind}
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

                    <div style={{ fontSize: 14, color: 'var(--ink-primary)', lineHeight: 1.42 }}>
                      {draftPreviewText(d)}
                    </div>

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
              return (
                <div
                  key={sp.id}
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
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                      <span
                        style={{
                          fontSize: 11,
                          fontWeight: 700,
                          textTransform: 'uppercase',
                          padding: '2px 8px',
                          borderRadius: 999,
                          background: 'rgba(34,197,94,0.14)',
                          color: 'var(--emerald)',
                        }}
                      >
                        {sp.kind}
                      </span>
                      <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 12, fontWeight: 700, color: 'var(--brand)' }}>
                        <Clock size={13} weight="bold" />
                        {formatReadableWhen(sp.scheduled_for)}
                      </span>
                    </div>
                  </div>

                  {sp.title && (
                    <strong style={{ fontSize: 14.5, color: 'var(--ink-primary)' }}>{sp.title}</strong>
                  )}
                  <div style={{ fontSize: 14, color: 'var(--ink-primary)', lineHeight: 1.42 }}>
                    {sp.body || 'Media post'}
                  </div>

                  {isRescheduling && (
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8, padding: 10, borderRadius: 12, background: 'var(--bg-canvas)', border: '1px solid var(--border-hairline)' }}>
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
                  )}

                  <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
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
                      <PaperPlaneRight size={14} weight="fill" /> Publish Now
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
                </div>
              );
            })
          )}
        </div>
      </div>
    </div>
  );
}
