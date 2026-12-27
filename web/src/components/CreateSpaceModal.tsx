import { useMemo, useState } from 'react';
import { Broadcast, CalendarBlank, X } from '@phosphor-icons/react';
import type { AudioSpace } from '../types';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';

const SPACE_TOPICS = ['General', 'Campus', 'Tech', 'Music', 'Sports', 'Crypto & KZ', 'Night Talk', 'Study'];

function toLocalInputValue(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

export function formatSpaceSchedule(iso?: string): string {
  if (!iso) return 'Scheduled';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return 'Scheduled';
  return d.toLocaleString(undefined, { weekday: 'short', day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' });
}

export function formatSpaceDuration(startIso?: string, endIso?: string): string | null {
  if (!startIso || !endIso) return null;
  const ms = Date.parse(endIso) - Date.parse(startIso);
  if (!Number.isFinite(ms) || ms <= 0) return null;
  const mins = Math.max(1, Math.round(ms / 60_000));
  return mins >= 60 ? `${Math.floor(mins / 60)}h ${mins % 60}m` : `${mins}m`;
}

export function CreateSpaceModal({
  campus,
  onCreate,
  onClose,
}: {
  campus: string;
  onCreate: (args: {
    title: string;
    topic: string;
    scheduledForIso: string | null;
    recordSpace: boolean;
    postBody: string | null;
  }) => void;
  onClose: () => void;
}) {
  const [title, setTitle] = useState('');
  const [topic, setTopic] = useState('General');
  const [postBody, setPostBody] = useState('');
  const [recordSpace, setRecordSpace] = useState(true);
  const [mode, setMode] = useState<'now' | 'schedule'>('now');

  const defaultSched = useMemo(() => {
    const d = new Date(Date.now() + 60 * 60_000);
    d.setMinutes(Math.ceil(d.getMinutes() / 15) * 15, 0, 0);
    return toLocalInputValue(d);
  }, []);
  const [schedLocal, setSchedLocal] = useState(defaultSched);

  const canSubmit = title.trim().length >= 2;

  const submit = () => {
    if (!canSubmit) return;
    let scheduledForIso: string | null = null;
    if (mode === 'schedule' && schedLocal) {
      const d = new Date(schedLocal);
      if (!Number.isNaN(d.getTime()) && d.getTime() > Date.now() + 60_000) {
        scheduledForIso = d.toISOString();
      }
    }
    onCreate({
      title: title.trim(),
      topic,
      scheduledForIso,
      recordSpace,
      postBody: postBody.trim() || null,
    });
  };

  return (
    <div className="sheet-backdrop" onClick={onClose} style={{ zIndex: 1300 }}>
      <div
        className="sheet-panel"
        onClick={(e) => e.stopPropagation()}
        style={{
          maxWidth: 480,
          width: '100%',
          borderRadius: '22px 22px 0 0',
          background: 'var(--sheet-bg, var(--bg-subtle))',
          border: '1px solid var(--border-hairline)',
          overflow: 'hidden',
        }}
      >
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '14px 18px',
            borderBottom: '0.5px solid var(--border-hairline)',
          }}
        >
          <button type="button" onClick={onClose} style={{ color: 'var(--ink-secondary)', fontSize: 14, fontWeight: 500 }}>
            Cancel
          </button>
          <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontWeight: 800, fontSize: 15.5, color: 'var(--ink-primary)' }}>
            <Broadcast size={18} color="var(--brand)" />
            Kruz Space
          </div>
          <button type="button" onClick={onClose} className="icon-btn" aria-label="Close" style={{ width: 28, height: 28 }}>
            <X size={16} />
          </button>
        </div>

        <div style={{ padding: 18, display: 'flex', flexDirection: 'column', gap: 15, maxHeight: '72vh', overflowY: 'auto' }}>
          <div style={{ display: 'flex', background: 'var(--bg-card)', borderRadius: 12, padding: 4, gap: 4 }}>
            <button
              type="button"
              onClick={() => setMode('now')}
              style={{
                flex: 1,
                height: 36,
                borderRadius: 9,
                fontSize: 13.5,
                fontWeight: 700,
                background: mode === 'now' ? 'var(--btn-solid-bg)' : 'transparent',
                color: mode === 'now' ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
              }}
            >
              Start now
            </button>
            <button
              type="button"
              onClick={() => setMode('schedule')}
              style={{
                flex: 1,
                height: 36,
                borderRadius: 9,
                fontSize: 13.5,
                fontWeight: 700,
                background: mode === 'schedule' ? 'var(--btn-solid-bg)' : 'transparent',
                color: mode === 'schedule' ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
              }}
            >
              Schedule
            </button>
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12.5, color: 'var(--ink-secondary)', fontWeight: 600 }}>
              <span>What do you want to talk about?</span>
              <span style={{ color: 'var(--ink-muted)' }}>{title.length}/120</span>
            </div>
            <input
              className="input-field"
              placeholder="Name your Space..."
              value={title}
              maxLength={120}
              onChange={(e) => setTitle(e.target.value)}
              style={{ fontSize: 16, fontWeight: 700, borderRadius: 12, padding: '12px 14px' }}
            />
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            <span style={{ fontSize: 12.5, color: 'var(--ink-secondary)', fontWeight: 600 }}>Topic ({campus})</span>
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 7 }}>
              {SPACE_TOPICS.map((t) => (
                <button
                  key={t}
                  type="button"
                  onClick={() => setTopic(t)}
                  style={{
                    height: 32,
                    padding: '0 13px',
                    borderRadius: 99,
                    fontSize: 12.5,
                    fontWeight: 600,
                    background: topic === t ? 'var(--brand)' : 'var(--bg-card)',
                    color: topic === t ? '#FFFFFF' : 'var(--ink-secondary)',
                  }}
                >
                  {t}
                </button>
              ))}
            </div>
          </div>

          {mode === 'schedule' && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              <label style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 12.5, fontWeight: 700, color: 'var(--ink-primary)' }}>
                <CalendarBlank size={15} color="var(--brand)" /> Date & Time
              </label>
              <input
                type="datetime-local"
                className="input-field"
                value={schedLocal}
                min={toLocalInputValue(new Date(Date.now() + 2 * 60_000))}
                onChange={(e) => setSchedLocal(e.target.value)}
                style={{ borderRadius: 12, padding: '10px 12px' }}
              />
            </div>
          )}

          <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
            <span style={{ fontSize: 12.5, color: 'var(--ink-secondary)', fontWeight: 600 }}>Feed post caption (optional)</span>
            <textarea
              className="input-field"
              rows={2}
              maxLength={240}
              placeholder="Invite your crowd on Pulse..."
              value={postBody}
              onChange={(e) => setPostBody(e.target.value)}
              style={{ borderRadius: 12, padding: '10px 12px', resize: 'none' }}
            />
          </div>

          <label
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: 12,
              padding: '12px 14px',
              borderRadius: 12,
              background: 'var(--bg-card)',
              cursor: 'pointer',
            }}
          >
            <div>
              <div style={{ fontSize: 13.5, fontWeight: 700, color: 'var(--ink-primary)' }}>Record Space</div>
              <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Save an X-style replay on the post card when the Space ends</div>
            </div>
            <input type="checkbox" checked={recordSpace} onChange={(e) => setRecordSpace(e.target.checked)} style={{ width: 18, height: 18, accentColor: 'var(--brand)' }} />
          </label>
        </div>

        <div style={{ padding: '12px 18px 18px', borderTop: '0.5px solid var(--border-hairline)' }}>
          <button
            type="button"
            disabled={!canSubmit}
            onClick={submit}
            style={{
              width: '100%',
              height: 46,
              borderRadius: 99,
              fontSize: 14.5,
              fontWeight: 800,
              background: canSubmit ? 'var(--brand)' : 'var(--bg-card)',
              color: canSubmit ? '#FFFFFF' : 'var(--ink-muted)',
              cursor: canSubmit ? 'pointer' : 'not-allowed',
            }}
          >
            {mode === 'schedule' ? 'Schedule Space' : 'Start your Space'}
          </button>
        </div>
      </div>
    </div>
  );
}

export function EmbeddedSpaceCard({
  space,
  currentUserId,
  activeSpaceId,
  onJoin,
  onStartScheduled,
  onToggleReminder,
  onPlayReplay,
  onOpenHost,
}: {
  space: AudioSpace;
  currentUserId?: string | null;
  activeSpaceId?: string | null;
  onJoin?: (sp: AudioSpace) => void;
  onStartScheduled?: (sp: AudioSpace) => void;
  onToggleReminder?: (sp: AudioSpace) => void;
  onPlayReplay?: (sp: AudioSpace) => void;
  onOpenHost?: (handle: string) => void;
}) {
  const status = space.status || (space.isLive ? 'live' : space.endedAt ? 'ended' : 'scheduled');
  const isHost = Boolean(currentUserId && space.hostId && space.hostId === currentUserId);
  const isActiveHere = activeSpaceId === space.id;
  const dur = formatSpaceDuration(space.startedAt, space.endedAt);

  const bg =
    status === 'live'
      ? 'linear-gradient(135deg, #3E1608 0%, #191215 100%)'
      : status === 'scheduled'
        ? 'linear-gradient(135deg, #181F3D 0%, #11131D 100%)'
        : 'var(--bg-card)';
  const borderColor =
    status === 'live'
      ? 'rgba(255,79,4,0.42)'
      : status === 'scheduled'
        ? 'rgba(93,118,255,0.35)'
        : 'var(--border-hairline)';
  const ink = status === 'ended' ? 'var(--ink-primary)' : '#FFFFFF';
  const muted = status === 'ended' ? 'var(--ink-muted)' : '#D0D4DC';

  return (
    <div
      onClick={(e) => {
        e.stopPropagation();
        if (status === 'live') onJoin?.(space);
      }}
      style={{
        marginTop: 8,
        borderRadius: 16,
        background: bg,
        border: `1px solid ${borderColor}`,
        padding: 14,
        display: 'flex',
        flexDirection: 'column',
        gap: 9,
        cursor: status === 'live' ? 'pointer' : 'default',
      }}
    >
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
        <span
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            gap: 5,
            padding: '3px 9px',
            borderRadius: 99,
            fontSize: 10.5,
            fontWeight: 800,
            letterSpacing: '0.04em',
            background:
              status === 'live'
                ? 'var(--brand)'
                : status === 'scheduled'
                  ? 'rgba(79,107,255,0.28)'
                  : 'var(--bg-subtle)',
            color: status === 'live' ? '#FFFFFF' : status === 'scheduled' ? '#B5C4FF' : 'var(--ink-muted)',
          }}
        >
          {status === 'live' && <span className="live-dot" style={{ width: 6, height: 6, background: '#FFFFFF' }} />}
          {status === 'scheduled' && <CalendarBlank size={11} weight="bold" />}
          {status === 'ended' && <Broadcast size={11} weight="bold" />}
          {status.toUpperCase()}
        </span>
        <span style={{ fontSize: 11.5, fontWeight: 600, color: muted }}>
          {status === 'live'
            ? `${space.listeners} listening`
            : status === 'scheduled'
              ? `${space.remindersCount || 0} interested`
              : `${Math.max(space.peakListeners || 0, space.listeners || 0)} tuned in`}
        </span>
      </div>

      <strong style={{ fontSize: 15.5, lineHeight: 1.3, color: ink }}>{space.title}</strong>

      <div
        onClick={(e) => {
          if (space.hostHandle) {
            e.stopPropagation();
            onOpenHost?.(space.hostHandle);
          }
        }}
        style={{ display: 'flex', alignItems: 'center', gap: 6, cursor: space.hostHandle ? 'pointer' : 'inherit' }}
      >
        <Avatar
          initials={space.hostInitials || 'H'}
          color={space.hostColor || '#2E323B'}
          src={space.hostAvatarUrl}
          shape={space.hostIsSquare ? 'square' : 'circle'}
          size={20}
        />
        <strong style={{ fontSize: 12.5, color: ink }}>{space.hostName}</strong>
        {space.hostVerified && (
          <VerifiedSeal size={11} variant={space.hostIsGov ? 'gov' : space.hostIsSquare ? 'org' : 'premium'} />
        )}
        {space.hostAffiliatedOrg && (
          <AffiliateBadge orgName={space.hostAffiliatedOrg} avatarUrl={space.hostAffiliatedOrgAvatarUrl} size={11} />
        )}
        <span
          style={{
            fontSize: 10.5,
            fontWeight: 600,
            padding: '1px 6px',
            borderRadius: 99,
            background: status === 'ended' ? 'var(--bg-subtle)' : 'rgba(255,255,255,0.14)',
            color: muted,
          }}
        >
          Host
        </span>
        <span style={{ fontSize: 12, color: muted }}>· {space.topic || 'General'}</span>
      </div>

      {status === 'live' && (
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            onJoin?.(space);
          }}
          style={{
            height: 36,
            borderRadius: 99,
            fontSize: 13,
            fontWeight: 800,
            background: isActiveHere ? 'rgba(255,255,255,0.18)' : '#FFFFFF',
            color: isActiveHere ? '#FFFFFF' : '#000000',
          }}
        >
          {isActiveHere ? 'Open Space' : 'Join live'}
        </button>
      )}

      {status === 'scheduled' && (
        <>
          <div style={{ fontSize: 12.5, fontWeight: 600, color: '#B5C4FF' }}>
            {formatSpaceSchedule(space.scheduledFor)}
          </div>
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              if (isHost) onStartScheduled?.(space);
              else onToggleReminder?.(space);
            }}
            style={{
              height: 36,
              borderRadius: 99,
              fontSize: 13,
              fontWeight: 800,
              background: isHost ? 'var(--brand)' : space.reminded ? 'rgba(255,255,255,0.16)' : '#FFFFFF',
              color: isHost || space.reminded ? '#FFFFFF' : '#000000',
            }}
          >
            {isHost ? 'Start Space now' : space.reminded ? 'Reminder set' : 'Set reminder'}
          </button>
        </>
      )}

      {status === 'ended' && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
          <div style={{ fontSize: 12, color: 'var(--ink-muted)', fontWeight: 500 }}>
            Space ended{space.durationSec && space.durationSec > 0 ? ` · ${space.durationSec >= 60 ? `${Math.floor(space.durationSec / 60)}m ${space.durationSec % 60}s` : `${space.durationSec}s`}` : dur ? ` · ${dur}` : ''}{space.audioUrl ? ' · Replay ready' : ' · No recording saved'}
          </div>
          {space.audioUrl && (
            onPlayReplay ? (
              <button
                type="button"
                onClick={(e) => {
                  e.stopPropagation();
                  onPlayReplay(space);
                }}
                style={{
                  height: 38,
                  borderRadius: 99,
                  background: 'var(--bg-subtle)',
                  border: '1px solid var(--border-hairline)',
                  color: 'var(--ink-primary)',
                  fontSize: 13,
                  fontWeight: 700,
                  cursor: 'pointer',
                }}
              >
                ▶ Play recording
              </button>
            ) : (
              <audio
                controls
                preload="metadata"
                src={space.audioUrl}
                onClick={(e) => e.stopPropagation()}
                style={{ width: '100%', height: 34, borderRadius: 99 }}
              />
            )
          )}
        </div>
      )}
    </div>
  );
}
