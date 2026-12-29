import React from 'react';
import {
  AbsoluteFill,
  Easing,
  interpolate,
  useCurrentFrame,
} from 'remotion';
import { INTER_FAMILY } from './fonts';
import { KRUZ_ORANGE, KruzSvgMark, KruzWordmark } from './KruzMark';

/**
 * Exact Idem Haus Fixed-Anchor Match-Cut Reel (1080x1920, 60fps, 7.0s = 420 frames).
 * Official 136px Kruz mascot is PIXEL-LOCKED at exact dead-center (540, 960) across ALL 7 cuts!
 */
export const Style4MatchCut: React.FC = () => {
  const frame = useCurrentFrame();
  const cut = Math.floor(frame / 60); // 0..6 (exact 1.0s rhythmic cuts)
  const localFrame = frame % 60;
  const ct = localFrame / 60; // 0..1 within cut

  const isEditorial = cut === 5;
  const markColor = isEditorial ? '#FFFFFF' : KRUZ_ORANGE;
  const eyeColor = isEditorial ? KRUZ_ORANGE : '#FFFFFF';

  return (
    <AbsoluteFill style={{ overflow: 'hidden', fontFamily: INTER_FAMILY }}>
      {/* CUT 1 (0-59): Dark #0A0A0C pixel grid + giant oversized outlined stacked "kruz / app" */}
      {cut === 0 && (
        <AbsoluteFill style={{ backgroundColor: '#0A0A0C' }}>
          <svg viewBox="0 0 1080 1920" width={1080} height={1920} style={{ position: 'absolute', inset: 0 }}>
            <defs>
              <pattern id="s4-grid" width="48" height="48" patternUnits="userSpaceOnUse">
                <path d="M 48 0 L 0 0 0 48" fill="none" stroke="rgba(255,255,255,0.045)" strokeWidth="1" />
              </pattern>
            </defs>
            <rect width="1080" height="1920" fill="url(#s4-grid)" />
            {/* Oversized stacked letterforms bleeding off all 4 edges */}
            <text
              x="540"
              y="760"
              textAnchor="middle"
              fontFamily={INTER_FAMILY}
              fontWeight={900}
              fontSize="660"
              letterSpacing="-0.06em"
              fill="#141417"
              stroke="rgba(255,255,255,0.22)"
              strokeWidth="1.5"
            >
              kruz
            </text>
            <text
              x="540"
              y="1520"
              textAnchor="middle"
              fontFamily={INTER_FAMILY}
              fontWeight={900}
              fontSize="660"
              letterSpacing="-0.06em"
              fill="#141417"
              stroke="rgba(255,255,255,0.22)"
              strokeWidth="1.5"
            >
              app
            </text>
            {/* Tiny 5px white square vertices matching step_53_shot_1 */}
            {[
              [140, 290], [920, 290], [220, 760], [860, 760],
              [180, 1080], [900, 1080], [260, 1520], [820, 1520],
            ].map(([vx, vy], i) => (
              <rect key={i} x={vx - 3} y={vy - 3} width={6} height={6} fill="#FFFFFF" opacity={0.55} />
            ))}
          </svg>
        </AbsoluteFill>
      )}

      {/* CUT 2 (60-119): Crisp off-white #F1F1F3 + razor-thin #FF4F04 crosshairs + 3 minimalist stacked pills */}
      {cut === 1 && (
        <AbsoluteFill style={{ backgroundColor: '#F1F1F3' }}>
          <svg viewBox="0 0 1080 1920" width={1080} height={1920} style={{ position: 'absolute', inset: 0 }}>
            {/* Hairline crosshairs stopping 110px outside center (540, 960) */}
            <line x1="0" y1="960" x2="430" y2="960" stroke={KRUZ_ORANGE} strokeWidth="1.2" opacity={0.78} />
            <line x1="650" y1="960" x2="1080" y2="960" stroke={KRUZ_ORANGE} strokeWidth="1.2" opacity={0.78} />
            <line x1="540" y1="0" x2="540" y2="850" stroke={KRUZ_ORANGE} strokeWidth="1.2" opacity={0.78} />
            <line x1="540" y1="1070" x2="540" y2="1920" stroke={KRUZ_ORANGE} strokeWidth="1.2" opacity={0.78} />
          </svg>

          <div
            style={{
              position: 'absolute',
              left: 0,
              right: 0,
              top: 560,
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              gap: 16,
            }}
          >
            {[
              { icon: '✓', label: 'campus social', active: false },
              { icon: '✓', label: 'live spaces', active: false },
              { icon: '◉', label: 'designing kruz.', active: true },
            ].map((pill, i) => {
              const op = interpolate(localFrame, [i * 6, i * 6 + 14], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });
              const ty = interpolate(localFrame, [i * 6, i * 6 + 18], [16, 0], {
                easing: Easing.out(Easing.exp),
                extrapolateLeft: 'clamp',
                extrapolateRight: 'clamp',
              });
              return (
                <div
                  key={pill.label}
                  style={{
                    padding: '12px 24px',
                    borderRadius: 999,
                    backgroundColor: '#FFFFFF',
                    border: pill.active ? `1px solid ${KRUZ_ORANGE}` : '1px solid rgba(17,18,22,0.12)',
                    boxShadow: '0 6px 20px rgba(0,0,0,0.04)',
                    fontSize: 22,
                    fontWeight: 600,
                    color: '#111114',
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: 10,
                    opacity: op,
                    transform: `translateY(${ty}px)`,
                  }}
                >
                  <span style={{ color: pill.active ? KRUZ_ORANGE : 'rgba(17,18,22,0.52)', fontSize: 18 }}>
                    {pill.icon}
                  </span>
                  <span>{pill.label}</span>
                </div>
              );
            })}
          </div>
        </AbsoluteFill>
      )}

      {/* CUT 3 (120-179): Asymmetric edge-cropped macOS browser card (step_59_shot_2) */}
      {cut === 2 && (
        <AbsoluteFill style={{ backgroundColor: '#F1F1F3' }}>
          {/* Cropped off the right edge: left starts at x=120, runs past 1080 */}
          <div
            style={{
              position: 'absolute',
              left: 118,
              top: 760,
              width: 1100,
              height: 410,
              borderRadius: '36px 0 0 36px',
              backgroundColor: '#FFFFFF',
              border: '1.5px solid rgba(17,18,22,0.12)',
              boxShadow: '0 24px 60px rgba(17,18,22,0.06)',
            }}
          >
            {/* Traffic lights on left aligned to vertical center (y = 960 global -> 200 local) */}
            <div
              style={{
                position: 'absolute',
                left: 62,
                top: 184,
                display: 'flex',
                gap: 16,
              }}
            >
              <div style={{ width: 30, height: 30, borderRadius: '50%', backgroundColor: '#FF5F56' }} />
              <div style={{ width: 30, height: 30, borderRadius: '50%', backgroundColor: '#FFBD2E' }} />
              <div style={{ width: 30, height: 30, borderRadius: '50%', backgroundColor: '#27C93F' }} />
            </div>

            {/* kruz. wordmark immediately right of dead-center mascot (mascot right edge ≈ 608 global = 490 local) */}
            <div style={{ position: 'absolute', left: 520, top: 158 }}>
              <KruzWordmark size={78} textColor="#111114" dotColor={KRUZ_ORANGE} dotMarginLeftRatio={0.052} />
            </div>

            {/* Sleek pill URL field tucked underneath */}
            <div
              style={{
                position: 'absolute',
                left: 448,
                top: 288,
                padding: '18px 38px',
                borderRadius: 999,
                border: '1.5px solid rgba(17,18,22,0.28)',
                backgroundColor: '#FAFAFB',
                fontSize: 30,
                fontWeight: 500,
                color: '#111114',
                whiteSpace: 'nowrap',
              }}
            >
              https://app.kruzsocial.xyz
            </div>
          </div>
        </AbsoluteFill>
      )}

      {/* CUT 4 (180-239): Asymmetric edge-cropped mobile chat composer pill (step_59_shot_3) */}
      {cut === 3 && (
        <AbsoluteFill style={{ backgroundColor: '#F1F1F3' }}>
          {/* Delicate floating mini rows above */}
          <div
            style={{
              position: 'absolute',
              left: 468,
              top: 678,
              display: 'flex',
              flexDirection: 'column',
              gap: 18,
              color: 'rgba(17,18,22,0.58)',
              fontSize: 22,
              fontWeight: 500,
            }}
          >
            {['+  add video', '+  add image', '+  add file'].map((item) => (
              <div key={item} style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                <span>{item}</span>
              </div>
            ))}
          </div>

          {/* Edge-cropped pill extending off right edge */}
          <div
            style={{
              position: 'absolute',
              left: 428,
              top: 856,
              width: 780,
              height: 208,
              borderRadius: '104px 0 0 104px',
              backgroundColor: '#E6E6EA',
              border: '1px solid rgba(17,18,22,0.08)',
              display: 'flex',
              alignItems: 'center',
              paddingLeft: 214,
            }}
          >
            {/* Blinking caret + placeholder */}
            <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
              <div
                style={{
                  width: 3,
                  height: 46,
                  backgroundColor: '#111114',
                  opacity: Math.floor(localFrame / 12) % 2 === 0 ? 1 : 0.15,
                }}
              />
              <span style={{ fontSize: 36, fontWeight: 400, color: 'rgba(17,18,22,0.56)' }}>
                Send message...
              </span>
            </div>
          </div>
        </AbsoluteFill>
      )}

      {/* CUT 5 (240-299): Minimalist flat-line iPhone outline cropped off bottom-right (step_53_shot_3) */}
      {cut === 4 && (
        <AbsoluteFill style={{ backgroundColor: '#F1F1F3' }}>
          <div
            style={{
              position: 'absolute',
              left: 332,
              top: 560,
              width: 860,
              height: 1560,
              borderRadius: 112,
              border: '10px solid #111114',
              backgroundColor: '#F7F7F8',
            }}
          >
            <span
              style={{
                position: 'absolute',
                left: 62,
                top: 66,
                fontSize: 32,
                fontWeight: 700,
                color: '#111114',
              }}
            >
              09:57
            </span>
            {/* Sleek black Dynamic Island pill top-right */}
            <div
              style={{
                position: 'absolute',
                left: 318,
                top: 54,
                width: 224,
                height: 62,
                borderRadius: 999,
                backgroundColor: '#111114',
              }}
            />
          </div>

          {/* Stacked identity lockup directly below dead-center mascot */}
          <div
            style={{
              position: 'absolute',
              left: 0,
              right: 0,
              top: 1054,
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              gap: 10,
            }}
          >
            <KruzWordmark size={64} textColor="#111114" dotColor={KRUZ_ORANGE} dotMarginLeftRatio={0.052} />
            <span style={{ fontSize: 22, fontWeight: 500, color: 'rgba(17,18,22,0.58)', letterSpacing: '0.01em' }}>
              campus · creators · live
            </span>
            <span style={{ fontSize: 18, fontWeight: 500, color: 'rgba(17,18,22,0.42)' }}>
              app.kruzsocial.xyz
            </span>
          </div>
        </AbsoluteFill>
      )}

      {/* CUT 6 (300-359): Full-bleed saturated #FF4F04 editorial scrolling list (step_59_shot_4) */}
      {cut === 5 && (
        <AbsoluteFill style={{ backgroundColor: KRUZ_ORANGE }}>
          <span
            style={{
              position: 'absolute',
              top: 112,
              left: 68,
              fontSize: 28,
              fontWeight: 700,
              color: 'rgba(45,7,0,0.62)',
              letterSpacing: '0.04em',
            }}
          >
            2026
          </span>

          {/* Left-aligned bold scrolling feature list positioned right of center */}
          <div
            style={{
              position: 'absolute',
              left: 440,
              top: 0,
              bottom: 0,
              display: 'flex',
              flexDirection: 'column',
              gap: 32,
              transform: `translateY(${interpolate(ct, [0, 1], [320, -40])}px)`,
            }}
          >
            {['Posts', 'Reels', 'Spaces', 'Squads', 'Vibe', 'Wallet', 'Chats', 'Stories', 'Market'].map((w) => (
              <span
                key={w}
                style={{
                  fontSize: 96,
                  fontWeight: 800,
                  lineHeight: 1.05,
                  letterSpacing: '-0.04em',
                  color: 'rgba(45, 7, 0, 0.44)',
                  whiteSpace: 'nowrap',
                }}
              >
                {w}
              </span>
            ))}
          </div>
        </AbsoluteFill>
      )}

      {/* CUT 7 (360-419): Pure dark #09090B edge-cropped iPhone Kruz Stories UI (step_53_shot_4) */}
      {cut === 6 && (
        <AbsoluteFill style={{ backgroundColor: '#09090B' }}>
          <div
            style={{
              position: 'absolute',
              left: 222,
              top: 472,
              width: 1020,
              height: 1580,
              borderRadius: 96,
              border: '10px solid #26262C',
              backgroundColor: '#0E0E11',
            }}
          >
            {/* Status time */}
            <span
              style={{
                position: 'absolute',
                left: 88,
                top: 94,
                fontSize: 28,
                fontWeight: 600,
                color: 'rgba(255,255,255,0.82)',
              }}
            >
              09:57
            </span>
            {/* + icon & brand mark row */}
            <span
              style={{
                position: 'absolute',
                left: 72,
                top: 230,
                fontSize: 66,
                fontWeight: 300,
                color: '#FFFFFF',
                lineHeight: 1,
              }}
            >
              +
            </span>
            <div style={{ position: 'absolute', left: 530, top: 236 }}>
              <KruzWordmark size={56} textColor="#FFFFFF" dotColor={KRUZ_ORANGE} dotMarginLeftRatio={0.052} />
            </div>

            {/* Muted dark sibling story circle on the right */}
            <div
              style={{
                position: 'absolute',
                left: 486,
                top: 378,
                width: 222,
                height: 222,
                borderRadius: '50%',
                backgroundColor: '#19191E',
                border: '1.5px solid rgba(255,255,255,0.06)',
              }}
            />
            <div
              style={{
                position: 'absolute',
                left: 742,
                top: 378,
                width: 222,
                height: 222,
                borderRadius: '50%',
                backgroundColor: '#19191E',
                border: '1.5px solid rgba(255,255,255,0.06)',
              }}
            />
          </div>

          {/* Gradient Story Ring centered precisely around (540, 960) */}
          <svg
            viewBox="0 0 280 280"
            width={280}
            height={280}
            style={{ position: 'absolute', left: 540 - 140, top: 960 - 140 }}
          >
            <defs>
              <linearGradient id="s4-story-ring" x1="0%" y1="100%" x2="100%" y2="0%">
                <stop offset="0%" stopColor="#FFB800" />
                <stop offset="48%" stopColor={KRUZ_ORANGE} />
                <stop offset="100%" stopColor="#FF2E7E" />
              </linearGradient>
            </defs>
            <circle cx="140" cy="140" r="126" fill="#0E0E11" stroke="url(#s4-story-ring)" strokeWidth="7" />
            <circle cx="140" cy="140" r="110" fill="#18181D" />
          </svg>

          {/* @kruz + verified orange badge directly below ring */}
          <div
            style={{
              position: 'absolute',
              left: 0,
              right: 0,
              top: 1122,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              gap: 8,
            }}
          >
            <span style={{ fontSize: 28, fontWeight: 600, color: '#FFFFFF' }}>@kruz</span>
            <svg width="24" height="24" viewBox="0 0 24 24" fill="none">
              <circle cx="12" cy="12" r="10" fill={KRUZ_ORANGE} />
              <path d="M7.5 12.4L10.5 15.2L16.8 8.8" stroke="#FFFFFF" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" />
            </svg>
          </div>
        </AbsoluteFill>
      )}

      {/* DEAD-CENTER PIXEL-LOCKED OFFICIAL KRUZ MASCOT (136px at exact 540, 960 across ALL 7 cuts!) */}
      <div
        style={{
          position: 'absolute',
          left: 540 - 68,
          top: 960 - 68,
          width: 136,
          height: 136,
          pointerEvents: 'none',
        }}
      >
        <KruzSvgMark size={136} bodyFill={markColor} eyeFill={eyeColor} />
      </div>
    </AbsoluteFill>
  );
};
