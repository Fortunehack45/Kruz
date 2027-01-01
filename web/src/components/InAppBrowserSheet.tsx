import { useEffect, useMemo, useState } from 'react';
import {
  ArrowLeft,
  ArrowSquareOut,
  Copy,
  DotsThree,
  Export,
  LockSimple,
  Repeat,
  ShieldCheck,
  X,
} from '@phosphor-icons/react';

const TRACKING_PARAMS = new Set([
  'fbclid', 'gclid', 'gclsrc', 'dclid', 'msclkid', 'twclid', 'yclid', 'igshid',
  'mc_cid', 'mc_eid', '_hsenc', '_hsmi', 'mkt_tok', 'oly_anon_id', 'oly_enc_id',
  'vero_id', 'vero_conv', 'wickedid', 'spm', 'si', 'feature',
]);

function stripTrackingParams(rawUrl: string): { url: string; strippedCount: number } {
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return { url: rawUrl, strippedCount: 0 };
    const toDelete: string[] = [];
    parsed.searchParams.forEach((_v, k) => {
      const lower = k.toLowerCase();
      if (lower.startsWith('utm_') || lower.startsWith('ref_') || TRACKING_PARAMS.has(lower)) {
        toDelete.push(k);
      }
    });
    for (const k of toDelete) parsed.searchParams.delete(k);
    return { url: parsed.toString(), strippedCount: toDelete.length };
  } catch {
    return { url: rawUrl, strippedCount: 0 };
  }
}

function normalizeUrl(raw: string): { url: string; strippedCount: number } {
  const trimmed = raw.trim();
  const candidate = /^https?:\/\//i.test(trimmed) ? trimmed : `https://${trimmed}`;
  try {
    const parsed = new URL(candidate);
    if (parsed.protocol === 'http:' || parsed.protocol === 'https:') {
      return stripTrackingParams(parsed.toString());
    }
  } catch {}
  return { url: 'https://app.kruzsocial.xyz', strippedCount: 0 };
}

function detectIsLightTheme(): boolean {
  if (typeof document === 'undefined') return false;
  const ds = (document.documentElement.dataset.theme || document.body.dataset.theme || '').toLowerCase();
  if (ds === 'light') return true;
  if (ds === 'dim' || ds === 'oled' || ds === 'dark' || ds === 'black') return false;
  try {
    const bg = getComputedStyle(document.documentElement).getPropertyValue('--bg-canvas').trim();
    if (/^#([0-9a-f]{6})$/i.test(bg)) {
      const r = parseInt(bg.slice(1, 3), 16);
      const g = parseInt(bg.slice(3, 5), 16);
      const b = parseInt(bg.slice(5, 7), 16);
      return (0.299 * r + 0.587 * g + 0.114 * b) > 140;
    }
  } catch {}
  return false;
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
  const normalized = useMemo(() => normalizeUrl(url), [url]);
  const safeUrl = normalized.url;
  const parsed = (() => { try { return new URL(safeUrl); } catch { return null; } })();
  const domain = parsed?.hostname.replace(/^www\./, '') || safeUrl;
  const isHttps = parsed?.protocol === 'https:';
  const isLight = useMemo(() => detectIsLightTheme(), []);

  const [menuOpen, setMenuOpen] = useState(false);
  const [iframeKey, setIframeKey] = useState(0);
  const [loading, setLoading] = useState(true);
  const [progress, setProgress] = useState(25);
  const [showFallbackHint, setShowFallbackHint] = useState(false);

  useEffect(() => {
    setLoading(true);
    setProgress(28);
    setShowFallbackHint(false);
    const step1 = window.setTimeout(() => setProgress((p) => (p < 72 ? 72 : p)), 260);
    const hintTimer = window.setTimeout(() => setShowFallbackHint(true), 4500);
    return () => {
      window.clearTimeout(step1);
      window.clearTimeout(hintTimer);
    };
  }, [safeUrl, iframeKey]);

  const copyLink = () => {
    navigator.clipboard?.writeText(safeUrl).catch(() => {});
    onToast('Clean link copied');
  };

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 118, background: 'var(--bg-canvas)', display: 'flex', flexDirection: 'column', colorScheme: isLight ? 'light' : 'dark' }}>
      <div style={{ minHeight: 54, paddingTop: 'max(8px, env(safe-area-inset-top))', paddingLeft: 10, paddingRight: 10, paddingBottom: 6, display: 'flex', alignItems: 'center', gap: 6, flexShrink: 0, position: 'relative', background: 'var(--bg-canvas)' }}>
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
        <div
          title={normalized.strippedCount > 0 ? `Stripped ${normalized.strippedCount} tracking parameter(s) · Sandboxed` : 'Tracker protection & sandbox active'}
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            gap: 4,
            padding: '4px 8px',
            borderRadius: 99,
            background: 'rgba(16, 185, 129, 0.14)',
            border: '1px solid rgba(16, 185, 129, 0.35)',
            color: '#10B981',
            fontSize: 11,
            fontWeight: 700,
            flexShrink: 0,
          }}
        >
          <ShieldCheck size={13} weight="fill" />
          {normalized.strippedCount > 0 ? normalized.strippedCount : 'ON'}
        </div>
        <button type="button" onClick={() => setIframeKey((k) => k + 1)} aria-label="Reload" style={{ width: 34, height: 34, borderRadius: '50%', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: 'var(--ink-primary)' }}>
          <Repeat size={16} weight="bold" />
        </button>
        <button type="button" onClick={() => setMenuOpen((v) => !v)} aria-label="Menu" style={{ width: 34, height: 34, borderRadius: '50%', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: 'var(--ink-primary)' }}>
          <DotsThree size={20} weight="bold" />
        </button>
        {menuOpen && (
          <div style={{ position: 'absolute', top: 50, right: 12, minWidth: 190, borderRadius: 14, background: 'var(--bg-sheet, var(--bg-subtle))', border: '1px solid var(--border-strong)', boxShadow: '0 10px 28px rgba(0,0,0,0.3)', zIndex: 10, overflow: 'hidden' }}>
            <a href={safeUrl} target="_blank" rel="noopener noreferrer" onClick={() => setMenuOpen(false)} style={{ display: 'block', padding: '12px 15px', fontSize: 14, color: 'var(--ink-primary)', textDecoration: 'none' }}>Open in new tab</a>
            <button type="button" onClick={() => { setMenuOpen(false); copyLink(); }} style={{ width: '100%', textAlign: 'left', padding: '12px 15px', fontSize: 14, color: 'var(--ink-primary)' }}>Copy clean link</button>
          </div>
        )}
      </div>

      <div style={{ height: 2, background: 'var(--border-hairline)', flexShrink: 0, overflow: 'hidden' }}>
        <div
          style={{
            width: `${loading ? progress : 100}%`,
            height: '100%',
            background: 'var(--brand)',
            opacity: loading ? 1 : 0,
            transition: 'width 240ms ease, opacity 320ms ease',
          }}
        />
      </div>

      {showFallbackHint && (
        <div style={{ padding: '7px 14px', background: 'var(--bg-subtle)', borderBottom: '1px solid var(--border-hairline)', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10, fontSize: 12, color: 'var(--ink-secondary)' }}>
          <span>If {domain} blocks embedded viewing, open it directly.</span>
          <a href={safeUrl} target="_blank" rel="noopener noreferrer" style={{ color: 'var(--brand)', fontWeight: 700, textDecoration: 'none', flexShrink: 0 }}>
            Open externally
          </a>
        </div>
      )}

      <div style={{ flex: 1, minHeight: 0, position: 'relative', background: 'var(--bg-canvas)' }}>
        <iframe
          key={iframeKey}
          src={safeUrl}
          title={domain}
          referrerPolicy="no-referrer"
          sandbox="allow-scripts allow-same-origin allow-forms"
          onLoad={() => {
            setProgress(100);
            setLoading(false);
            setShowFallbackHint(false);
          }}
          style={{ width: '100%', height: '100%', border: 0, display: 'block', background: 'var(--bg-canvas)', colorScheme: isLight ? 'light' : 'dark' }}
        />
      </div>

      <div style={{ minHeight: 50, paddingTop: 8, paddingLeft: 22, paddingRight: 22, paddingBottom: 'max(10px, env(safe-area-inset-bottom))', borderTop: '1px solid var(--border-hairline)', background: 'var(--bg-canvas)', display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexShrink: 0 }}>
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
