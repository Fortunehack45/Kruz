import { useState } from 'react';
import {
  ArrowLeft,
  ArrowSquareOut,
  Copy,
  DotsThree,
  Export,
  LockSimple,
  Repeat,
  X,
} from '@phosphor-icons/react';

function normalizeUrl(raw: string): string {
  const trimmed = raw.trim();
  const candidate = /^https?:\/\//i.test(trimmed) ? trimmed : `https://${trimmed}`;
  try {
    const parsed = new URL(candidate);
    if (parsed.protocol === 'http:' || parsed.protocol === 'https:') return parsed.toString();
  } catch {}
  return 'https://app.kruzsocial.xyz';
}

export function InAppBrowserSheet({
  url,
  onClose,
  onToast,
}: {
  url: string;
  onClose: () => void;
  onToast: (msg: string) => void;
}) {
  const safeUrl = normalizeUrl(url);
  const parsed = (() => { try { return new URL(safeUrl); } catch { return null; } })();
  const domain = parsed?.hostname.replace(/^www\./, '') || safeUrl;
  const isHttps = parsed?.protocol === 'https:';
  const [menuOpen, setMenuOpen] = useState(false);
  const [iframeKey, setIframeKey] = useState(0);

  const copyLink = () => {
    navigator.clipboard?.writeText(safeUrl).catch(() => {});
    onToast('Link copied');
  };

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 118, background: 'var(--bg-canvas)', display: 'flex', flexDirection: 'column' }}>
      <div style={{ height: 54, padding: '0 10px', display: 'flex', alignItems: 'center', gap: 8, flexShrink: 0, position: 'relative' }}>
        <button type="button" onClick={onClose} aria-label="Close browser" style={{ width: 36, height: 36, borderRadius: '50%', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: 'var(--ink-primary)' }}>
          <X size={18} weight="bold" />
        </button>
        <div style={{ flex: 1, minWidth: 0 }}>
          <div style={{ fontSize: 14, fontWeight: 700, color: 'var(--ink-primary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{domain}</div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 4, fontSize: 11.5, color: 'var(--ink-muted)' }}>
            <LockSimple size={10} weight="fill" color={isHttps ? '#10B981' : 'var(--ink-muted)'} />
            <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{safeUrl}</span>
          </div>
        </div>
        <button type="button" onClick={() => setIframeKey((k) => k + 1)} aria-label="Reload" style={{ width: 34, height: 34, borderRadius: '50%', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: 'var(--ink-primary)' }}>
          <Repeat size={16} weight="bold" />
        </button>
        <button type="button" onClick={() => setMenuOpen((v) => !v)} aria-label="Menu" style={{ width: 34, height: 34, borderRadius: '50%', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: 'var(--ink-primary)' }}>
          <DotsThree size={20} weight="bold" />
        </button>
        {menuOpen && (
          <div style={{ position: 'absolute', top: 50, right: 12, minWidth: 180, borderRadius: 14, background: 'var(--bg-sheet, var(--bg-subtle))', border: '1px solid var(--border-strong)', boxShadow: '0 10px 28px rgba(0,0,0,0.3)', zIndex: 10, overflow: 'hidden' }}>
            <a href={safeUrl} target="_blank" rel="noopener noreferrer" onClick={() => setMenuOpen(false)} style={{ display: 'block', padding: '12px 15px', fontSize: 14, color: 'var(--ink-primary)', textDecoration: 'none' }}>Open in new tab</a>
            <button type="button" onClick={() => { setMenuOpen(false); copyLink(); }} style={{ width: '100%', textAlign: 'left', padding: '12px 15px', fontSize: 14, color: 'var(--ink-primary)' }}>Copy link</button>
          </div>
        )}
      </div>

      <div style={{ height: 2, background: 'var(--border-hairline)', flexShrink: 0 }}>
        <div style={{ width: '100%', height: '100%', background: 'var(--brand)', opacity: 0.75 }} />
      </div>

      <div style={{ flex: 1, minHeight: 0, position: 'relative', background: '#FFFFFF' }}>
        <iframe
          key={iframeKey}
          src={safeUrl}
          title={domain}
          sandbox="allow-scripts allow-same-origin allow-forms"
          style={{ width: '100%', height: '100%', border: 0, display: 'block' }}
        />
      </div>

      <div style={{ height: 50, padding: '0 22px', borderTop: '1px solid var(--border-hairline)', background: 'var(--bg-canvas)', display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexShrink: 0 }}>
        <button type="button" onClick={onClose} style={{ color: 'var(--ink-primary)', display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 13.5, fontWeight: 600 }}>
          <ArrowLeft size={17} weight="bold" /> Back
        </button>
        <button type="button" onClick={() => {
          if (navigator.share) navigator.share({ url: safeUrl }).catch(() => {});
          else copyLink();
        }} style={{ color: 'var(--ink-primary)', display: 'inline-flex' }} aria-label="Share link">
          <Export size={18} />
        </button>
        <button type="button" onClick={copyLink} style={{ color: 'var(--ink-primary)', display: 'inline-flex' }} aria-label="Copy link">
          <Copy size={18} />
        </button>
        <a href={safeUrl} target="_blank" rel="noopener noreferrer" style={{ color: 'var(--brand)', display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 13.5, fontWeight: 700, textDecoration: 'none' }}>
          Open <ArrowSquareOut size={15} weight="bold" />
        </a>
      </div>
    </div>
  );
}
