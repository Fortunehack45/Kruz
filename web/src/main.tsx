import { Component, StrictMode, type ErrorInfo, type ReactNode } from 'react';
import { createRoot } from 'react-dom/client';
import './styles/app.css';
import { ChromeProvider } from './contexts/ChromeContext';
import { App } from './App';

class KruzErrorBoundary extends Component<
  { children: ReactNode },
  { hasError: boolean }
> {
  state = { hasError: false };

  static getDerivedStateFromError(): { hasError: boolean } {
    return { hasError: true };
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error('[KruzErrorBoundary]', error, info.componentStack);
  }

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
