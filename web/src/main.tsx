import { Component, StrictMode, type ErrorInfo, type ReactNode } from 'react';
import { createRoot } from 'react-dom/client';
import './styles/app.css';
import { ChromeProvider } from './contexts/ChromeContext';
import { App } from './App';

class KruzErrorBoundary extends Component<
  { children: ReactNode },
  { hasError: boolean; errorDetail: string }
> {
  state = { hasError: false, errorDetail: '' };

  static getDerivedStateFromError(error: Error): { hasError: boolean; errorDetail: string } {
    const raw = `${error?.name || 'Error'}: ${error?.message || ''}`.trim();
    return { hasError: true, errorDetail: raw.slice(0, 180) };
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error('[KruzErrorBoundary]', error, info.componentStack);
    const msg = String(error?.message || '');
    const isChunkMismatch =
      /Failed to fetch dynamically imported module|Importing a module script failed|Loading chunk/i.test(msg);
    if (isChunkMismatch && typeof window !== 'undefined') {
      try {
        const key = 'kruz_chunk_reload_once';
        if (!window.sessionStorage.getItem(key)) {
          window.sessionStorage.setItem(key, '1');
          window.location.reload();
        }
      } catch {
        // Ignore storage errors
      }
    }
  }

  private clearCacheAndReload = () => {
    try {
      const toRemove: string[] = [];
      for (let i = 0; i < window.localStorage.length; i += 1) {
        const k = window.localStorage.key(i);
        if (k && (k.startsWith('kruz_web_snap_') || k === 'kruz_last_uid')) {
          toRemove.push(k);
        }
      }
      toRemove.forEach((k) => window.localStorage.removeItem(k));
      window.sessionStorage.removeItem('kruz_chunk_reload_once');
    } catch {
      // Ignore storage errors
    }
    if ('serviceWorker' in navigator) {
      void navigator.serviceWorker
        .getRegistrations()
        .then((regs) => Promise.all(regs.map((r) => r.unregister())))
        .finally(() => window.location.reload());
      return;
    }
    window.location.reload();
  };

  render() {
    if (this.state.hasError) {
      return (
        <div
          style={{
            minHeight: '100dvh',
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            justifyContent: 'center',
            gap: 12,
            padding: 24,
            background: 'var(--bg-canvas, #0C0C0E)',
            color: 'var(--ink-primary, #F4F4F6)',
            textAlign: 'center',
          }}
        >
          <strong style={{ fontSize: 18 }}>Something went wrong</strong>
          <span style={{ fontSize: 14, color: 'var(--ink-secondary, #9A9AA3)', maxWidth: 320 }}>
            We hit an unexpected issue while rendering Kruz. Reload to recover.
          </span>
          {this.state.errorDetail ? (
            <span
              style={{
                fontSize: 11,
                fontFamily: 'ui-monospace, SFMono-Regular, Menlo, monospace',
                color: 'var(--ink-muted, #6E6E77)',
                maxWidth: 340,
                wordBreak: 'break-word',
              }}
            >
              {this.state.errorDetail}
            </span>
          ) : null}
          <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', justifyContent: 'center', marginTop: 4 }}>
            <button
              type="button"
              onClick={() => window.location.reload()}
              style={{
                height: 40,
                padding: '0 20px',
                borderRadius: 999,
                background: '#FF5A36',
                color: '#FFFFFF',
                fontSize: 14,
                fontWeight: 700,
                border: 'none',
                cursor: 'pointer',
              }}
            >
              Reload Kruz
            </button>
            <button
              type="button"
              onClick={this.clearCacheAndReload}
              style={{
                height: 40,
                padding: '0 16px',
                borderRadius: 999,
                background: 'rgba(255,255,255,0.08)',
                color: 'var(--ink-primary, #F4F4F6)',
                fontSize: 13,
                fontWeight: 600,
                border: '1px solid rgba(255,255,255,0.14)',
                cursor: 'pointer',
              }}
            >
              Clear cache &amp; reload
            </button>
          </div>
        </div>
      );
    }
    return this.props.children;
  }
}

if (typeof window !== 'undefined' && 'serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js').catch(() => {});
  });
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <KruzErrorBoundary>
      <ChromeProvider>
        <App />
      </ChromeProvider>
    </KruzErrorBoundary>
  </StrictMode>,
);
