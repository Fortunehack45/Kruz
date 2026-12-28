import { useState } from 'react';
import { ShieldWarning, Warning, X } from '@phosphor-icons/react';
import type { AccountAppeal, AccountModerationStatus } from '../types';
import { KruzOfficialLogo } from './KruzBrandMotion';

function fmtDate(iso?: string): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  return d.toLocaleDateString('en-NG', { month: 'short', day: 'numeric', year: 'numeric' });
}

export function KruzRulesModal({ onClose }: { onClose: () => void }) {
  return (
    <div className="sheet-backdrop" style={{ zIndex: 220 }} onClick={onClose}>
      <div
        className="sheet-panel"
        style={{ padding: 22, display: 'flex', flexDirection: 'column', gap: 14, maxWidth: 460 }}
        onClick={(e) => e.stopPropagation()}
      >
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <strong style={{ fontSize: 18, fontWeight: 800, color: 'var(--ink-primary)' }}>Kruz Rules</strong>
          <button type="button" className="top-circle-btn" onClick={onClose} aria-label="Close">
            <X size={16} weight="bold" />
          </button>
        </div>
        <p style={{ margin: 0, fontSize: 14, lineHeight: 1.5, color: 'var(--ink-secondary)' }}>
          Kruz suspends or temporarily restricts accounts that violate community safety rules, including:
        </p>
        <ul style={{ margin: 0, paddingLeft: 18, fontSize: 13.5, lineHeight: 1.65, color: 'var(--ink-secondary)' }}>
          <li>Impersonation, scams, or fraudulent wallet activity</li>
          <li>Harassment, hate speech, threats, or non-consensual content</li>
          <li>Automated spam, manipulation, or repeated policy violations</li>
        </ul>
        <button
          type="button"
          onClick={onClose}
          style={{ height: 44, borderRadius: 999, background: 'var(--btn-solid-bg)', color: 'var(--btn-solid-ink)', fontSize: 14, fontWeight: 700 }}
        >
          Got it
        </button>
      </div>
    </div>
  );
}

export function AccountAppealModal({
  moderation,
  onSubmit,
  onClose,
}: {
  moderation: AccountModerationStatus;
  onSubmit: (message: string) => Promise<{ ok: boolean; error?: string; appeal?: AccountAppeal }>;
  onClose: () => void;
}) {
  const [msg, setMsg] = useState('');
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const existing = moderation.latestAppeal;
  const hasOpen = existing && (existing.status === 'pending' || existing.status === 'under_review');

  return (
    <div className="sheet-backdrop" style={{ zIndex: 230 }} onClick={onClose}>
      <div
        className="sheet-panel"
        style={{ padding: 22, display: 'flex', flexDirection: 'column', gap: 14, maxWidth: 480 }}
        onClick={(e) => e.stopPropagation()}
      >
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <strong style={{ fontSize: 18, fontWeight: 800, color: 'var(--ink-primary)' }}>Appeal account action</strong>
          <button type="button" className="top-circle-btn" onClick={onClose} aria-label="Close">
            <X size={16} weight="bold" />
          </button>
        </div>

        {hasOpen ? (
          <div style={{ borderRadius: 16, background: 'var(--bg-subtle)', padding: 16, display: 'flex', flexDirection: 'column', gap: 6 }}>
            <strong style={{ fontSize: 14.5, color: 'var(--brand)' }}>
              {existing.status === 'under_review' ? 'Under review' : 'Appeal submitted'}
            </strong>
            <p style={{ margin: 0, fontSize: 13.5, color: 'var(--ink-secondary)', lineHeight: 1.45 }}>
              Our safety team is reviewing your request. We will notify you as soon as a decision is made.
            </p>
            <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', marginTop: 4 }}>{existing.message}</div>
          </div>
        ) : (
          <>
            <p style={{ margin: 0, fontSize: 13.5, lineHeight: 1.45, color: 'var(--ink-secondary)' }}>
              If you believe this action was a mistake, briefly explain why your account should be restored.
            </p>
            <textarea
              value={msg}
              onChange={(e) => { setMsg(e.target.value.slice(0, 1500)); setErr(null); }}
              placeholder="Write your appeal (at least 10 characters)..."
              rows={5}
              style={{
                width: '100%',
                borderRadius: 14,
                border: '1px solid var(--border-strong)',
                background: 'var(--bg-subtle)',
                color: 'var(--ink-primary)',
                padding: '12px 14px',
                fontSize: 14,
                resize: 'vertical',
                outline: 'none',
              }}
            />
            {err && <div style={{ fontSize: 12.5, color: 'var(--crimson)' }}>{err}</div>}
            <button
              type="button"
              disabled={busy || msg.trim().length < 10}
              onClick={async () => {
                setBusy(true);
                setErr(null);
                const res = await onSubmit(msg.trim());
                setBusy(false);
                if (!res.ok) setErr(res.error || 'Could not submit your appeal right now.');
                else onClose();
              }}
              style={{
                height: 46,
                borderRadius: 999,
                background: msg.trim().length >= 10 ? 'var(--brand)' : 'var(--bg-input)',
                color: msg.trim().length >= 10 ? '#FFFFFF' : 'var(--ink-muted)',
                fontSize: 14.5,
                fontWeight: 700,
              }}
            >
              {busy ? 'Submitting...' : 'Submit appeal'}
            </button>
          </>
        )}
      </div>
    </div>
  );
}

export function RestrictedOwnerBanner({
  moderation,
  onAppeal,
}: {
  moderation: AccountModerationStatus;
  onAppeal: () => void;
}) {
  const untilLabel = fmtDate(moderation.restrictedUntil);
  const feats = moderation.restrictedFeatures?.length ? moderation.restrictedFeatures.join(', ') : 'posting';
  return (
    <div
      style={{
        display: 'flex',
        alignItems: 'center',
        gap: 12,
        padding: '11px 16px',
        background: 'var(--bg-subtle)',
        borderBottom: '1px solid var(--border-hairline)',
      }}
    >
      <Warning size={20} weight="fill" color="#FF4F04" style={{ flexShrink: 0 }} />
      <div style={{ flex: 1, minWidth: 0 }}>
        <strong style={{ display: 'block', fontSize: 13.5, color: 'var(--ink-primary)' }}>
          Account temporarily restricted{untilLabel ? ` · Until ${untilLabel}` : ''}
        </strong>
        <span style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>
          Limited: {feats}.{moderation.restrictionReason ? ` ${moderation.restrictionReason}` : ''}
        </span>
      </div>
      <button
        type="button"
        onClick={onAppeal}
        style={{
          height: 30,
          padding: '0 13px',
          borderRadius: 999,
          background: 'var(--bg-input)',
          color: 'var(--ink-primary)',
          fontSize: 12.5,
          fontWeight: 700,
          flexShrink: 0,
        }}
      >
        Appeal
      </button>
    </div>
  );
}

export function SuspendedAccountGate({
  handle,
  moderation,
  onSubmitAppeal,
  onSwitchAccount,
  onSignOut,
}: {
  handle: string;
  moderation: AccountModerationStatus;
  onSubmitAppeal: (message: string) => Promise<{ ok: boolean; error?: string; appeal?: AccountAppeal }>;
  onSwitchAccount?: () => void;
  onSignOut: () => void;
}) {
  const [appealMsg, setAppealMsg] = useState('');
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [showAppealForm, setShowAppealForm] = useState(false);
  const existing = moderation.latestAppeal;
  const suspendedDate = fmtDate(moderation.suspendedAt);

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 250,
        background: 'var(--bg-canvas)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 24,
        overflowY: 'auto',
      }}
    >
      <div
        style={{
          width: '100%',
          maxWidth: 460,
          borderRadius: 24,
          background: 'var(--bg-subtle)',
          border: '1px solid var(--border-hairline)',
          padding: 28,
          display: 'flex',
          flexDirection: 'column',
          gap: 16,
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <KruzOfficialLogo size={40} radius={10} />
          <div>
            <strong style={{ display: 'block', fontSize: 19, fontWeight: 800, color: 'var(--ink-primary)', letterSpacing: '-0.02em' }}>
              Your account is suspended
            </strong>
            <span style={{ fontSize: 13, color: 'var(--ink-muted)' }}>
              @{handle}{suspendedDate ? ` · Since ${suspendedDate}` : ''}
            </span>
          </div>
        </div>

        <p style={{ margin: 0, fontSize: 14, lineHeight: 1.5, color: 'var(--ink-secondary)' }}>
          {moderation.banReason || 'Your account was suspended because it violated the Kruz Rules. While suspended, you cannot post, message, or appear in feeds.'}
        </p>

        {existing && (
          <div style={{ borderRadius: 16, background: 'var(--bg-canvas)', border: '1px solid var(--border-hairline)', padding: 14, display: 'flex', flexDirection: 'column', gap: 4 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 7, fontSize: 13.5, fontWeight: 700, color: existing.status === 'rejected' ? 'var(--crimson)' : 'var(--brand)' }}>
              <ShieldWarning size={16} weight="fill" />
              <span>
                {existing.status === 'pending'
                  ? 'Appeal pending review'
                  : existing.status === 'under_review'
                    ? 'Appeal under review'
                    : existing.status === 'approved'
                      ? 'Appeal approved'
                      : 'Appeal rejected'}
              </span>
            </div>
            {existing.reviewerNote && (
              <div style={{ fontSize: 12.5, color: 'var(--ink-secondary)' }}>{existing.reviewerNote}</div>
            )}
            <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{fmtDate(existing.createdAt)}</div>
          </div>
        )}

        {(!existing || existing.status === 'rejected') && (
          showAppealForm ? (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
              <textarea
                value={appealMsg}
                onChange={(e) => { setAppealMsg(e.target.value.slice(0, 1500)); setErr(null); }}
                placeholder="Tell us why this suspension should be reviewed..."
                rows={4}
                style={{
                  width: '100%',
                  borderRadius: 14,
                  border: '1px solid var(--border-strong)',
                  background: 'var(--bg-canvas)',
                  color: 'var(--ink-primary)',
                  padding: '12px 14px',
                  fontSize: 14,
                  outline: 'none',
                  resize: 'vertical',
                }}
              />
              {err && <div style={{ fontSize: 12.5, color: 'var(--crimson)' }}>{err}</div>}
              <button
                type="button"
                disabled={busy || appealMsg.trim().length < 10}
                onClick={async () => {
                  setBusy(true);
                  setErr(null);
                  const res = await onSubmitAppeal(appealMsg.trim());
                  setBusy(false);
                  if (!res.ok) setErr(res.error || 'Could not submit your appeal right now.');
                  else { setShowAppealForm(false); setAppealMsg(''); }
                }}
                style={{
                  height: 46,
                  borderRadius: 999,
                  background: appealMsg.trim().length >= 10 ? 'var(--brand)' : 'var(--bg-input)',
                  color: appealMsg.trim().length >= 10 ? '#FFFFFF' : 'var(--ink-muted)',
                  fontSize: 14.5,
                  fontWeight: 700,
                }}
              >
                {busy ? 'Submitting...' : 'Submit appeal'}
              </button>
            </div>
          ) : (
            <button
              type="button"
              onClick={() => setShowAppealForm(true)}
              style={{
                height: 46,
                borderRadius: 999,
                background: 'var(--brand)',
                color: '#FFFFFF',
                fontSize: 14.5,
                fontWeight: 700,
              }}
            >
              Submit an appeal
            </button>
          )
        )}

        <div style={{ display: 'flex', gap: 10 }}>
          {onSwitchAccount && (
            <button
              type="button"
              onClick={onSwitchAccount}
              style={{
                flex: 1,
                height: 42,
                borderRadius: 999,
                background: 'var(--bg-input)',
                color: 'var(--ink-primary)',
                fontSize: 13.5,
                fontWeight: 700,
              }}
            >
              Switch account
            </button>
          )}
          <button
            type="button"
            onClick={onSignOut}
            style={{
              flex: 1,
              height: 42,
              borderRadius: 999,
              border: '1px solid var(--border-strong)',
              color: 'var(--ink-primary)',
              fontSize: 13.5,
              fontWeight: 700,
            }}
          >
            Log out
          </button>
        </div>
      </div>
    </div>
  );
}
