import { useEffect, useRef, useState } from 'react';

/** Crisp vector Kruz logo tile (from design-system/kruz-logo.svg) — zero pixelation at any DPI. */
export function KruzOfficialLogo({
  size = 36,
  radius,
  className,
  style,
}: {
  size?: number;
  radius?: number;
  className?: string;
  style?: React.CSSProperties;
}) {
  const r = radius ?? Math.round(size * 0.24);
  return (
    <span
      className={className}
      role="img"
      aria-label="Kruz"
      style={{
        width: size,
        height: size,
        borderRadius: r,
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        flexShrink: 0,
        ...style,
      }}
    >
      <svg xmlns="http://www.w3.org/2000/svg" viewBox="4 10 92 80" width={size} height={Math.round(size * (80 / 92))} fill="none" aria-hidden="true">
        <path fill="#FF4F04" d="M 44.8 18.8 Q 50 10 55.2 18.8 L 89.2 78.6 Q 94.2 87.3 84.2 87.3 L 15.8 87.3 Q 5.8 87.3 10.8 78.6 Z" />
        <g transform="rotate(23 42.2 43.2)">
          <rect x="39.4" y="36.8" width="5.6" height="12.8" rx="2.8" fill="#FFFFFF" />
        </g>
        <g transform="rotate(-23 57.8 43.2)">
          <rect x="55.0" y="36.8" width="5.6" height="12.8" rx="2.8" fill="#FFFFFF" />
        </g>
      </svg>
    </span>
  );
}

/** Exact #FF4F04 Kruz rounded-triangle mascot mark (1:1 with Android ic_launcher_foreground.xml). */
export function KruzLogoMark({
  size = 24,
  eyeOffsetX = 0,
  eyeOffsetY = 0,
  eyeBlinkY = 1,
  color = '#FF4F04',
}: {
  size?: number;
  eyeOffsetX?: number;
  eyeOffsetY?: number;
  eyeBlinkY?: number;
  color?: string;
}) {
  const b = Math.max(0.08, Math.min(1, eyeBlinkY));
  return (
    <svg width={size} height={size} viewBox="0 0 100 100" aria-hidden="true" style={{ display: 'block', flexShrink: 0 }}>
      <path
        fill={color}
        d="M 44.8 18.8 Q 50 10 55.2 18.8 L 89.2 78.6 Q 94.2 87.3 84.2 87.3 L 15.8 87.3 Q 5.8 87.3 10.8 78.6 Z"
      />
      <g transform={`translate(${eyeOffsetX.toFixed(2)}, ${eyeOffsetY.toFixed(2)})`}>
        <g transform={`translate(43.7, 41.8) rotate(23) scale(1, ${b.toFixed(2)})`}>
          <rect x="-2.1" y="-4.6" width="4.2" height="9.2" rx="2.1" fill="#FFFFFF" />
        </g>
        <g transform={`translate(56.3, 41.8) rotate(-23) scale(1, ${b.toFixed(2)})`}>
          <rect x="-2.1" y="-4.6" width="4.2" height="9.2" rx="2.1" fill="#FFFFFF" />
        </g>
      </g>
    </svg>
  );
}

/** Background-less 14-segment tapered comet ring orbiting around the calm Kruz logo. */
export function KruzTaperedRingLoader({
  size = 50,
  pullProgress = null,
}: {
  size?: number;
  pullProgress?: number | null;
}) {
  const [phase, setPhase] = useState(0);

  useEffect(() => {
    if (pullProgress !== null) return;
    let raf = 0;
    const start = performance.now();
    const loop = (now: number) => {
      setPhase(((now - start) % 1150) / 1150);
      raf = requestAnimationFrame(loop);
    };
    raf = requestAnimationFrame(loop);
    return () => cancelAnimationFrame(raf);
  }, [pullProgress]);

  const headRad = phase * Math.PI * 2 + Math.sin(phase * Math.PI * 2) * 0.45 - Math.PI / 2;
  const spanRad = 1.9 + Math.sin(phase * Math.PI * 2) * 0.92;
  const r = 30.1;
  const cx = 32;
  const cy = 32;
  const circ = 2 * Math.PI * r;
  const eyeX = pullProgress === null ? Math.cos(headRad) * 4.4 : 0;
  const eyeY = pullProgress === null ? Math.sin(headRad) * 3.1 : (1 - pullProgress) * 3.5;
  const blink = pullProgress === null && phase > 0.90 && phase < 0.96 ? 0.14 : 1;

  const segs = 14;
  return (
    <div
      style={{
        width: size,
        height: size,
        position: 'relative',
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        background: 'var(--bg-subtle)',
        borderRadius: '50%',
        boxShadow: '0 6px 18px rgba(0, 0, 0, 0.24)',
      }}
    >
      <svg viewBox="0 0 64 64" width={size} height={size} style={{ position: 'absolute', inset: 0, overflow: 'visible' }}>
        <circle cx={cx} cy={cy} r={r} fill="none" stroke="var(--border-strong)" strokeWidth="2.6" />
        {pullProgress !== null ? (
          <circle
            cx={cx}
            cy={cy}
            r={r}
            fill="none"
            stroke="#FF4F04"
            strokeWidth="3.2"
            strokeLinecap="round"
            strokeDasharray={circ}
            strokeDashoffset={circ * (1 - Math.max(0, Math.min(1, pullProgress)))}
            transform={`rotate(-90 ${cx} ${cy})`}
          />
        ) : (
          Array.from({ length: segs }).map((_, i) => {
            const frac = (i + 1) / segs;
            const a0 = headRad - spanRad * (1 - i / segs);
            const a1 = headRad - spanRad * (1 - (i + 1) / segs);
            const x0 = cx + Math.cos(a0) * r;
            const y0 = cy + Math.sin(a0) * r;
            const x1 = cx + Math.cos(a1) * r;
            const y1 = cy + Math.sin(a1) * r;
            return (
              <path
                key={i}
                d={`M ${x0.toFixed(2)} ${y0.toFixed(2)} A ${r} ${r} 0 0 1 ${x1.toFixed(2)} ${y1.toFixed(2)}`}
                fill="none"
                stroke="#FF4F04"
                strokeWidth={(2.0 + frac * 1.6).toFixed(2)}
                strokeOpacity={Math.pow(frac, 1.5).toFixed(2)}
                strokeLinecap="round"
              />
            );
          })
        )}
      </svg>
      <KruzLogoMark size={Math.round(size * 0.48)} eyeOffsetX={eyeX} eyeOffsetY={eyeY} eyeBlinkY={blink} />
    </div>
  );
}

/** Overlaid background-less Reddit-style Pull-to-Refresh wrapper (feed stays locked in place). */
export function KruzPullToRefresh({
  onRefresh,
  children,
}: {
  onRefresh: () => void;
  children: React.ReactNode;
}) {
  const startYRef = useRef<number | null>(null);
  const [pull, setPull] = useState(0);
  const [refreshing, setRefreshing] = useState(false);
  const isFinePointer =
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(pointer: fine)').matches;

  const handleStart = (clientY: number, el: HTMLElement) => {
    if (isFinePointer) return;
    const scroller = el.closest('.shell-main') as HTMLElement | null;
    if (refreshing || (scroller && scroller.scrollTop > 4)) return;
    startYRef.current = clientY;
  };
  const handleMove = (clientY: number) => {
    if (startYRef.current === null || refreshing) return;
    const raw = Math.max(0, clientY - startYRef.current);
    setPull(84 * (1 - Math.exp(-raw * 0.012)));
  };
  const handleEnd = () => {
    if (startYRef.current === null) return;
    startYRef.current = null;
    if (pull >= 56) {
      setRefreshing(true);
      onRefresh();
      window.setTimeout(() => {
        setRefreshing(false);
        setPull(0);
      }, 1450);
    } else {
      setPull(0);
    }
  };

  const prog = Math.max(0, Math.min(1, pull / 60));
  const show = refreshing || pull > 3;

  return (
    <div
      className="kruz-ptr-root"
      style={{ position: 'relative', minHeight: '100%' }}
      onPointerDown={(e) => handleStart(e.clientY, e.currentTarget)}
      onPointerMove={(e) => handleMove(e.clientY)}
      onPointerUp={handleEnd}
      onPointerCancel={handleEnd}
    >
      {show && (
        <div
          style={{
            position: 'absolute',
            top: 162,
            left: '50%',
            zIndex: 24,
            pointerEvents: 'none',
            transform: `translate(-50%, ${refreshing ? 0 : (1 - prog) * -26}px) scale(${refreshing ? 1 : 0.78 + prog * 0.22})`,
            opacity: refreshing ? 1 : Math.min(1, prog * 2),
          }}
        >
          <KruzTaperedRingLoader size={50} pullProgress={refreshing ? null : prog} />
        </div>
      )}
      {children}
    </div>
  );
}

/** Crisp 1.05s Kruz mascot splash transition: scale settle, eye glance, natural blink, and smooth fade-out. */
export function KruzSplashOverlay({ onFinished }: { onFinished: () => void }) {
  const [p, setP] = useState(0);

  useEffect(() => {
    const start = performance.now();
    let raf = 0;
    let done = false;
    const step = (now: number) => {
      const t = Math.min(1, (now - start) / 1050);
      setP(t);
      if (t < 1) {
        raf = requestAnimationFrame(step);
      } else if (!done) {
        done = true;
        onFinished();
      }
    };
    raf = requestAnimationFrame(step);
    return () => {
      cancelAnimationFrame(raf);
    };
  }, [onFinished]);

  const ease = (x: number) => {
    const c = Math.max(0, Math.min(1, x));
    return c < 0.5 ? 2 * c * c : 1 - Math.pow(-2 * c + 2, 2) / 2;
  };
  const scale =
    p < 0.30
      ? 0.84 + ease(p / 0.30) * 0.22
      : p < 0.48
        ? 1.06 - ease((p - 0.30) / 0.18) * 0.06
        : 1;
  const eyeOffsetX =
    p < 0.22
      ? 0
      : p < 0.42
        ? -3.2 * ease((p - 0.22) / 0.20)
        : p < 0.64
          ? -3.2 + 6.4 * ease((p - 0.42) / 0.22)
          : p < 0.76
            ? 3.2 * (1 - ease((p - 0.64) / 0.12))
            : 0;
  const blink =
    p >= 0.74 && p <= 0.86
      ? Math.max(0.1, Math.abs(Math.cos(((p - 0.74) / 0.12) * Math.PI)))
      : 1;
  const opacity = p > 0.86 ? Math.max(0, 1 - (p - 0.86) / 0.14) : 1;

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 130,
        background: 'var(--bg-canvas)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        opacity,
        pointerEvents: opacity > 0.05 ? 'auto' : 'none',
      }}
      onClick={(e) => e.stopPropagation()}
    >
      <div style={{ transform: `scale(${scale.toFixed(3)})` }}>
        <KruzLogoMark size={86} eyeOffsetX={eyeOffsetX} eyeBlinkY={blink} />
      </div>
    </div>
  );
}
