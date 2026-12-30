import React from 'react';
import {
  AbsoluteFill,
  Audio,
  Easing,
  interpolate,
  interpolateColors,
  spring,
  staticFile,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';
import { ANTON_FAMILY, ARCHIVO_FAMILY, INTER_FAMILY, MONO_FAMILY } from './fonts';
import { KruzSvgMark, KruzWordmark } from './KruzMark';

// 100% Pure Kruz Brand Palette (from website/src/index.css & Kruz app)
const KRUZ_ORANGE = '#FF5A36';
const KRUZ_FLAME = '#FF4F04';
const KRUZ_BLACK = '#0C0C0E';
const KRUZ_SURFACE = '#161619';
const KRUZ_WHITE = '#FFFFFF';
const KRUZ_PILL_BG = '#F4F4F5';
const KRUZ_MUTED = '#7A7A85';
const KRUZ_EMERALD = '#16A34A';

// Natural human keystroke rhythm for "yourname" (8 chars, f=114..156)
const HANDLE_TEXT = 'yourname';
export const KEYSTROKE_FRAMES = [114, 120, 125, 131, 137, 143, 149, 156];

const easeOutExpo = Easing.bezier(0.16, 1, 0.3, 1);
const easeInOutQuart = Easing.bezier(0.76, 0, 0.24, 1);
const easeOutQuart = Easing.bezier(0.25, 1, 0.5, 1);

/** Crisp verified seal matching Kruz app verified creator badge */
const KruzVerifiedBadge: React.FC<{ size: number; color?: string; checkColor?: string }> = ({
  size,
  color = KRUZ_ORANGE,
  checkColor = KRUZ_WHITE,
}) => (
  <svg width={size} height={size} viewBox="0 0 24 24" fill="none" style={{ flexShrink: 0, display: 'block' }}>
    <circle cx="12" cy="12" r="10.5" fill={color} />
    <path
      d="M7.5 12.2L10.6 15.3L16.8 8.9"
      stroke={checkColor}
      strokeWidth="2.6"
      strokeLinecap="round"
      strokeLinejoin="round"
    />
  </svg>
);

export const KruzWaitlistPromo: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps, width, height } = useVideoConfig();
  const isVertical = height > width;
  const s = isVertical ? width / 1080 : height / 1080;

  // ═══════════════════════════════════════════════════════════════════════
  // BEAT 1 (f=0..92, 0.00s–1.53s): Solid Kruz Flame Orange + Morphing Matte-Black Identity Card
  // ═══════════════════════════════════════════════════════════════════════
  const b1Expand = spring({
    frame: frame - 5,
    fps,
    config: { damping: 17, stiffness: 125, mass: 0.88 },
  });
  const b1CardW = interpolate(b1Expand, [0, 1], [230 * s, (isVertical ? 820 : 860) * s]);
  const b1CardH = interpolate(b1Expand, [0, 1], [104 * s, 232 * s]);
  const b1Radius = interpolate(b1Expand, [0, 1], [999, 38 * s]);

  const b1ContentReveal = interpolate(frame, [18, 36], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: easeOutExpo,
  });
  const b1SubReveal = interpolate(frame, [26, 44], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: easeOutExpo,
  });
  const b1CheckPop = spring({
    frame: frame - 52,
    fps,
    config: { damping: 13, stiffness: 250, mass: 0.62 },
  });
  const b1Blink =
    frame >= 66 && frame <= 74
      ? interpolate(frame, [66, 70, 74], [1, 0.08, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' })
      : 1;

  // ═══════════════════════════════════════════════════════════════════════
  // BEAT 2 (f=93..221, 1.55s–3.68s): Pure Gallery White + Real Kruz Waitlist Pill Bar
  // ═══════════════════════════════════════════════════════════════════════
  const b2Enter = spring({
    frame: frame - 93,
    fps,
    config: { damping: 19, stiffness: 175, mass: 0.78 },
  });
  const b2AtPop = spring({
    frame: frame - 102,
    fps,
    config: { damping: 16, stiffness: 210, mass: 0.65 },
  });
  const typedCount = KEYSTROKE_FRAMES.filter((kf) => frame >= kf).length;
  const typedText = HANDLE_TEXT.slice(0, typedCount);

  const b2Available = frame >= 166;
  const b2AvailPop = spring({
    frame: frame - 166,
    fps,
    config: { damping: 15, stiffness: 240, mass: 0.6 },
  });

  // Tactile press on embedded "Claim" pill (f=183..197)
  const b2ClaimPress =
    frame >= 183 && frame <= 197
      ? interpolate(frame, [183, 187, 197], [1, 0.91, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' })
      : 1;
  const b2Claimed = frame >= 186;

  const showCaret = frame >= 106 && frame < 166 && (typedCount > 0 || Math.floor((frame - 106) / 14) % 2 === 0);

  // Smooth momentum horizontal sweep right (f=203..222)
  const b2ExitT = interpolate(frame, [203, 222], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: easeInOutQuart,
  });
  const b2ExitX = b2ExitT * (isVertical ? 1160 * s : 1540 * s);

  // ═══════════════════════════════════════════════════════════════════════
  // BEAT 3 (f=222..326, 3.70s–5.43s): True Matte Black + Crisp Kruz Kinetic Slot-Roll
  // "Claim first" -> color ignite -> "Claim yours"
  // ═══════════════════════════════════════════════════════════════════════
  const b3Enter = interpolate(frame, [223, 239], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: easeOutExpo,
  });
  const b3FirstColor = interpolateColors(frame, [226, 250, 270], ['#6E6E78', '#B8B8C2', KRUZ_ORANGE]);
  const b3SwapT = interpolate(frame, [272, 292], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: easeOutExpo,
  });

  // ═══════════════════════════════════════════════════════════════════════
  // BEAT 4 (f=327..416, 5.45s–6.93s): Pure White + 3 Real Kruz Handle Profile Cards
  // ═══════════════════════════════════════════════════════════════════════
  const b4StackZoom = interpolate(frame, [327, 417], [0.97, 1.035], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.bezier(0.22, 0.61, 0.36, 1),
  });

  const b4Cards = [
    {
      handle: '@tobi',
      meta: 'Reserved · Spot #012',
      badge: 'LOCKED',
      dark: false,
      verified: true,
      icon: 'kruz-orange' as const,
      delay: 0,
    },
    {
      handle: '@yourname',
      meta: 'Available · Locking now',
      badge: 'CLAIMING',
      dark: true,
      verified: false,
      icon: 'at-orange' as const,
      delay: 5,
    },
    {
      handle: '@zainab',
      meta: 'Reserved · Spot #013',
      badge: 'LOCKED',
      dark: false,
      verified: true,
      icon: 'kruz-dark' as const,
      delay: 10,
    },
  ];

  // ═══════════════════════════════════════════════════════════════════════
  // BEAT 5 & 6 (f=417..630, 6.95s–10.50s):
  // Real #FF5A36 Kruz Spot Pass on #0C0C0E -> Macro Camera Zoom -> Seamless Edge-to-Edge
  // Match-Cut Expansion into Full-Bleed #FF5A36 Brand Lockup + "Reserve now ↗" Pill
  // ═══════════════════════════════════════════════════════════════════════
  const passPop = spring({
    frame: frame - 417,
    fps,
    config: { damping: 16, stiffness: 145, mass: 0.85 },
  });
  const passY = interpolate(passPop, [0, 1], [150 * s, 0]);
  const passRotX = interpolate(passPop, [0, 1], [12, 0]);
  const passRotY = interpolate(passPop, [0, 1], [-8, 0]);

  // Kinetic macro camera punch-in onto the Spot Pass (f=468..516)
  const macroZoomT = interpolate(frame, [468, 496], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: easeOutExpo,
  });
  const macroDrift = interpolate(frame, [496, 518], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const passSheenX = interpolate(frame, [438, 506], [-130, 210], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.bezier(0.25, 0.1, 0.25, 1),
  });

  // Seamless full-bleed #FF5A36 expansion match-cut (f=514..536)
  const expandT = interpolate(frame, [514, 536], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: easeInOutQuart,
  });
  const passContentFade = interpolate(frame, [512, 524], [1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const basePassW = (isVertical ? 880 : 940) * s;
  const basePassH = (isVertical ? 548 : 500) * s;
  const zoomedScale = interpolate(macroZoomT, [0, 1], [1, isVertical ? 1.24 : 1.22]) + macroDrift * 0.04;
  const passScale = interpolate(expandT, [0, 1], [zoomedScale, 1]);
  const passW = interpolate(expandT, [0, 1], [basePassW, width]);
  const passH = interpolate(expandT, [0, 1], [basePassH, height]);
  const passRadius = interpolate(expandT, [0, 1], [40 * s, 0]);

  // Beat 6 end lockup animations (f=532..630)
  const b6LockupPop = spring({
    frame: frame - 534,
    fps,
    config: { damping: 17, stiffness: 155, mass: 0.78 },
  });
  const b6DotPop = spring({
    frame: frame - 548,
    fps,
    config: { damping: 12, stiffness: 260, mass: 0.55 },
  });
  const b6PillGlideX = interpolate(frame, [542, 566], [130 * s, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: easeOutExpo,
  });
  const b6PillExpand = interpolate(frame, [550, 574], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: easeOutQuart,
  });
  const b6ArrowPop = spring({
    frame: frame - 564,
    fps,
    config: { damping: 14, stiffness: 230, mass: 0.62 },
  });
  const b6UrlFade = interpolate(frame, [568, 588], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: easeOutExpo,
  });
  const b6EyeBlink =
    frame >= 596 && frame <= 604
      ? interpolate(frame, [596, 600, 604], [1, 0.08, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' })
      : 1;

  const b6PillW = interpolate(b6PillExpand, [0, 1], [320 * s, (isVertical ? 488 : 510) * s]);

  return (
    <AbsoluteFill style={{ backgroundColor: KRUZ_BLACK, fontFamily: INTER_FAMILY, overflow: 'hidden' }}>
      <Audio src={staticFile('audio/kruz-waitlist-sound.wav')} />

      {/* ────────────────────────── BEAT 1 (0..92): SOLID KRUZ ORANGE + MORPHING BLACK CARD ────────────────────────── */}
      {frame < 93 && (
        <AbsoluteFill
          style={{
            background: `radial-gradient(circle at 50% 42%, ${KRUZ_ORANGE} 0%, ${KRUZ_FLAME} 100%)`,
            justifyContent: 'center',
            alignItems: 'center',
          }}
        >
          <div
            style={{
              width: b1CardW,
              height: b1CardH,
              borderRadius: b1Radius,
              backgroundColor: KRUZ_BLACK,
              border: `${2 * s}px solid rgba(255, 255, 255, 0.09)`,
              boxShadow: `0 ${32 * s}px ${80 * s}px rgba(12, 12, 14, 0.34)`,
              paddingLeft: 50 * s,
              paddingRight: 46 * s,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              overflow: 'hidden',
            }}
          >
            {/* Left: Official Kruz Mark + Wordmark + Subtitle */}
            <div style={{ display: 'flex', alignItems: 'center', gap: 28 * s, minWidth: 0 }}>
              <div style={{ flexShrink: 0 }}>
                <KruzSvgMark size={64 * s} bodyFill={KRUZ_ORANGE} eyeFill={KRUZ_WHITE} eyeBlinkY={b1Blink} />
              </div>

              <div
                style={{
                  display: 'flex',
                  flexDirection: 'column',
                  gap: 8 * s,
                  opacity: b1ContentReveal,
                  transform: `translate3d(${((1 - b1ContentReveal) * 20 * s).toFixed(1)}px, 0, 0)`,
                }}
              >
                <KruzWordmark size={54 * s} textColor={KRUZ_WHITE} dotColor={KRUZ_ORANGE} />
                <div
                  style={{
                    fontFamily: INTER_FAMILY,
                    fontWeight: 500,
                    fontSize: 30 * s,
                    letterSpacing: '-0.015em',
                    color: 'rgba(255, 255, 255, 0.56)',
                    lineHeight: 1.15,
                    whiteSpace: 'nowrap',
                    opacity: b1SubReveal,
                  }}
                >
                  Reserve your @handle
                </div>
              </div>
            </div>

            {/* Right: Crisp Kruz Orange circular checkmark */}
            <div
              style={{
                width: 60 * s,
                height: 60 * s,
                borderRadius: '50%',
                backgroundColor: KRUZ_ORANGE,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                flexShrink: 0,
                transform: `scale(${b1CheckPop.toFixed(3)})`,
                opacity: b1CheckPop > 0.02 ? 1 : 0,
              }}
            >
              <svg width={28 * s} height={28 * s} viewBox="0 0 24 24" fill="none">
                <path
                  d="M5.5 12.5L10 17L18.5 7.5"
                  stroke={KRUZ_BLACK}
                  strokeWidth="3"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
              </svg>
            </div>
          </div>
        </AbsoluteFill>
      )}

      {/* ────────────────────────── BEAT 2 (93..221): PURE WHITE + REAL KRUZ HANDLE PILL BAR ────────────────────────── */}
      {frame >= 93 && frame < 222 && (
        <AbsoluteFill
          style={{
            backgroundColor: KRUZ_WHITE,
            justifyContent: 'center',
            alignItems: 'center',
          }}
        >
          <div
            style={{
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              transform: `translate3d(${b2ExitX.toFixed(1)}px, 0, 0) scale(${(0.95 + b2Enter * 0.05).toFixed(3)})`,
              opacity: interpolate(frame, [93, 101], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }),
            }}
          >
            {/* Authentic Kruz Waitlist Pill Bar (matches WaitlistSection.tsx) */}
            <div
              style={{
                width: (isVertical ? 916 : 1040) * s,
                height: 128 * s,
                borderRadius: 9999,
                backgroundColor: typedCount > 0 ? KRUZ_WHITE : KRUZ_PILL_BG,
                border: `${2.8 * s}px solid ${KRUZ_BLACK}`,
                boxShadow: `0 ${20 * s}px ${54 * s}px rgba(12, 12, 14, 0.08)`,
                paddingLeft: 42 * s,
                paddingRight: 16 * s,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                gap: 16 * s,
              }}
            >
              <div style={{ display: 'flex', alignItems: 'center', flex: 1, minWidth: 0 }}>
                <span
                  style={{
                    fontFamily: INTER_FAMILY,
                    fontWeight: 900,
                    fontSize: 48 * s,
                    color: KRUZ_ORANGE,
                    marginRight: 10 * s,
                    lineHeight: 1,
                    transform: `scale(${b2AtPop.toFixed(3)})`,
                    display: 'inline-block',
                  }}
                >
                  @
                </span>

                <span
                  style={{
                    fontFamily: INTER_FAMILY,
                    fontWeight: 800,
                    fontSize: 44 * s,
                    letterSpacing: '-0.03em',
                    color: KRUZ_BLACK,
                    lineHeight: 1,
                    whiteSpace: 'nowrap',
                  }}
                >
                  {typedText}
                </span>

                {showCaret && (
                  <span
                    style={{
                      display: 'inline-block',
                      width: 3.5 * s,
                      height: 46 * s,
                      borderRadius: 2 * s,
                      backgroundColor: KRUZ_ORANGE,
                      marginLeft: 4 * s,
                    }}
                  />
                )}
              </div>

              {/* Right: Available indicator + Embedded Solid Black -> Kruz Orange Claim Pill */}
              <div style={{ display: 'flex', alignItems: 'center', gap: 18 * s, flexShrink: 0 }}>
                {b2Available && !b2Claimed && (
                  <div
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: 8 * s,
                      opacity: b2AvailPop,
                      transform: `translate3d(${((1 - b2AvailPop) * 10 * s).toFixed(1)}px, 0, 0)`,
                    }}
                  >
                    <span
                      style={{
                        width: 10 * s,
                        height: 10 * s,
                        borderRadius: '50%',
                        backgroundColor: KRUZ_EMERALD,
                        display: 'inline-block',
                      }}
                    />
                    <span
                      style={{
                        fontFamily: INTER_FAMILY,
                        fontWeight: 700,
                        fontSize: 25 * s,
                        color: KRUZ_EMERALD,
                        letterSpacing: '-0.015em',
                      }}
                    >
                      Available
                    </span>
                  </div>
                )}

                <div
                  style={{
                    height: 94 * s,
                    paddingLeft: 40 * s,
                    paddingRight: 40 * s,
                    borderRadius: 9999,
                    backgroundColor: b2Claimed ? KRUZ_ORANGE : KRUZ_BLACK,
                    color: b2Claimed ? KRUZ_BLACK : KRUZ_WHITE,
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    gap: 10 * s,
                    fontFamily: INTER_FAMILY,
                    fontWeight: 800,
                    fontSize: 29 * s,
                    letterSpacing: '-0.02em',
                    transform: `scale(${b2ClaimPress.toFixed(3)})`,
                  }}
                >
                  {b2Claimed && (
                    <svg width={24 * s} height={24 * s} viewBox="0 0 24 24" fill="none">
                      <path
                        d="M5 12.5L9.8 17.3L19 7.5"
                        stroke={KRUZ_BLACK}
                        strokeWidth="3"
                        strokeLinecap="round"
                        strokeLinejoin="round"
                      />
                    </svg>
                  )}
                  <span>{b2Claimed ? 'Claimed' : 'Claim'}</span>
                </div>
              </div>
            </div>
          </div>
        </AbsoluteFill>
      )}

      {/* ────────────────────────── BEAT 3 (222..326): MATTE BLACK + CRISP KRUZ KINETIC SWAP ────────────────────────── */}
      {frame >= 222 && frame < 327 && (
        <AbsoluteFill
          style={{
            backgroundColor: KRUZ_BLACK,
            justifyContent: 'center',
            alignItems: 'center',
          }}
        >
          <div
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 24 * s,
              fontFamily: INTER_FAMILY,
              fontWeight: 800,
              fontSize: (isVertical ? 88 : 98) * s,
              letterSpacing: '-0.04em',
              lineHeight: 1.12,
              opacity: b3Enter,
              transform: `translate3d(0, ${((1 - b3Enter) * 22 * s).toFixed(1)}px, 0)`,
            }}
          >
            <span style={{ color: KRUZ_WHITE }}>Claim</span>

            {/* Vertical slot-roll mask: "first" -> "yours" */}
            <div
              style={{
                position: 'relative',
                height: (isVertical ? 110 : 122) * s,
                width: (isVertical ? 260 : 292) * s,
                overflow: 'hidden',
                display: 'flex',
                alignItems: 'center',
              }}
            >
              <span
                style={{
                  position: 'absolute',
                  left: 0,
                  color: b3FirstColor,
                  transform: `translate3d(0, ${(-b3SwapT * 108).toFixed(1)}%, 0)`,
                  opacity: interpolate(b3SwapT, [0, 0.55, 1], [1, 0.15, 0]),
                  whiteSpace: 'nowrap',
                }}
              >
                first
              </span>
              <span
                style={{
                  position: 'absolute',
                  left: 0,
                  color: KRUZ_ORANGE,
                  transform: `translate3d(0, ${((1 - b3SwapT) * 108).toFixed(1)}%, 0)`,
                  opacity: interpolate(b3SwapT, [0, 0.35, 1], [0, 0.75, 1]),
                  whiteSpace: 'nowrap',
                }}
              >
                yours
              </span>
            </div>
          </div>
        </AbsoluteFill>
      )}

      {/* ────────────────────────── BEAT 4 (327..416): PURE WHITE + 3 REAL KRUZ HANDLE CARDS ────────────────────────── */}
      {frame >= 327 && frame < 417 && (
        <AbsoluteFill
          style={{
            backgroundColor: KRUZ_WHITE,
            justifyContent: 'center',
            alignItems: 'center',
          }}
        >
          <div
            style={{
              display: 'flex',
              flexDirection: 'column',
              gap: 36 * s,
              transform: `scale(${b4StackZoom.toFixed(4)})`,
            }}
          >
            {b4Cards.map((card) => {
              const cardSpring = spring({
                frame: frame - (327 + card.delay),
                fps,
                config: { damping: 17, stiffness: 155, mass: 0.82 },
              });
              const yOffset = interpolate(cardSpring, [0, 1], [56 * s, 0]);
              const opacity = interpolate(frame, [327 + card.delay, 335 + card.delay], [0, 1], {
                extrapolateLeft: 'clamp',
                extrapolateRight: 'clamp',
              });

              return (
                <div
                  key={card.handle}
                  style={{
                    width: (isVertical ? 840 : 880) * s,
                    height: 184 * s,
                    borderRadius: 34 * s,
                    backgroundColor: card.dark ? KRUZ_BLACK : KRUZ_PILL_BG,
                    border: card.dark
                      ? `${2 * s}px solid ${KRUZ_BLACK}`
                      : `${2 * s}px solid rgba(12, 12, 14, 0.08)`,
                    boxShadow: card.dark
                      ? `0 ${28 * s}px ${70 * s}px rgba(12, 12, 14, 0.22)`
                      : `0 ${10 * s}px ${30 * s}px rgba(12, 12, 14, 0.04)`,
                    paddingLeft: 34 * s,
                    paddingRight: 36 * s,
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'space-between',
                    gap: 24 * s,
                    opacity,
                    transform: `translate3d(0, ${yOffset.toFixed(1)}px, 0)`,
                  }}
                >
                  {/* Left: Kruz Avatar Tile + Handle + Meta */}
                  <div style={{ display: 'flex', alignItems: 'center', gap: 28 * s, minWidth: 0 }}>
                    <div
                      style={{
                        width: 96 * s,
                        height: 96 * s,
                        borderRadius: 24 * s,
                        backgroundColor:
                          card.icon === 'kruz-dark' ? KRUZ_BLACK : KRUZ_ORANGE,
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        flexShrink: 0,
                      }}
                    >
                      {card.icon === 'at-orange' ? (
                        <span
                          style={{
                            fontFamily: INTER_FAMILY,
                            fontWeight: 900,
                            fontSize: 50 * s,
                            color: KRUZ_BLACK,
                            lineHeight: 1,
                          }}
                        >
                          @
                        </span>
                      ) : (
                        <KruzSvgMark
                          size={48 * s}
                          bodyFill={KRUZ_WHITE}
                          eyeFill={card.icon === 'kruz-dark' ? KRUZ_BLACK : KRUZ_ORANGE}
                        />
                      )}
                    </div>

                    <div style={{ display: 'flex', flexDirection: 'column', gap: 6 * s, minWidth: 0 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 10 * s }}>
                        <span
                          style={{
                            fontFamily: INTER_FAMILY,
                            fontWeight: 800,
                            fontSize: 38 * s,
                            letterSpacing: '-0.03em',
                            color: card.dark ? KRUZ_WHITE : KRUZ_BLACK,
                            lineHeight: 1.1,
                            whiteSpace: 'nowrap',
                          }}
                        >
                          {card.handle}
                        </span>
                        {card.verified && <KruzVerifiedBadge size={28 * s} />}
                      </div>

                      <span
                        style={{
                          fontFamily: INTER_FAMILY,
                          fontWeight: 500,
                          fontSize: 26 * s,
                          letterSpacing: '-0.01em',
                          color: card.dark ? 'rgba(255, 255, 255, 0.58)' : KRUZ_MUTED,
                          lineHeight: 1.15,
                          whiteSpace: 'nowrap',
                        }}
                      >
                        {card.meta}
                      </span>
                    </div>
                  </div>

                  {/* Right: Crisp Kruz Status Pill */}
                  <div
                    style={{
                      padding: `${12 * s}px ${24 * s}px`,
                      borderRadius: 9999,
                      backgroundColor: card.dark ? KRUZ_ORANGE : KRUZ_WHITE,
                      border: card.dark ? 'none' : `${1.5 * s}px solid rgba(12, 12, 14, 0.12)`,
                      color: KRUZ_BLACK,
                      fontFamily: INTER_FAMILY,
                      fontWeight: 800,
                      fontSize: 20 * s,
                      letterSpacing: '0.06em',
                      textTransform: 'uppercase',
                      flexShrink: 0,
                    }}
                  >
                    {card.badge}
                  </div>
                </div>
              );
            })}
          </div>
        </AbsoluteFill>
      )}

      {/* ────────────────────────── BEAT 5 & 6 (417..630): REAL KRUZ SPOT PASS -> MACRO ZOOM -> FULL-BLEED LOCKUP ────────────────────────── */}
      {frame >= 417 && (
        <AbsoluteFill
          style={{
            backgroundColor: KRUZ_BLACK,
            justifyContent: 'center',
            alignItems: 'center',
            perspective: 1400,
          }}
        >
          <div
            style={{
              position: 'relative',
              width: passW,
              height: passH,
              borderRadius: passRadius,
              background:
                expandT > 0.5
                  ? `radial-gradient(circle at 50% 42%, ${KRUZ_ORANGE} 0%, ${KRUZ_FLAME} 100%)`
                  : KRUZ_ORANGE,
              overflow: 'hidden',
              boxShadow: expandT < 0.85 ? `0 ${44 * s}px ${110 * s}px rgba(0, 0, 0, 0.65)` : 'none',
              transform:
                expandT > 0.02
                  ? `scale(${passScale.toFixed(4)})`
                  : `translate3d(0, ${passY.toFixed(1)}px, 0) scale(${passScale.toFixed(4)}) rotateX(${passRotX.toFixed(2)}deg) rotateY(${passRotY.toFixed(2)}deg)`,
            }}
          >
            {/* Tactile physical studio sheen gliding across the matte-orange pass */}
            {expandT < 0.25 && (
              <div
                style={{
                  position: 'absolute',
                  inset: '-30%',
                  background:
                    'linear-gradient(115deg, transparent 36%, rgba(255,255,255,0.22) 50%, transparent 64%)',
                  transform: `translate3d(${passSheenX.toFixed(1)}%, 0, 0)`,
                  pointerEvents: 'none',
                }}
              />
            )}

            {/* BEAT 5: Authentic Kruz Spot Pass (faithful to website/src/components/WaitlistSection.tsx) */}
            {passContentFade > 0.01 && (
              <div
                style={{
                  position: 'absolute',
                  inset: 0,
                  padding: `${52 * s}px ${58 * s}px`,
                  display: 'flex',
                  flexDirection: 'column',
                  justifyContent: 'space-between',
                  color: KRUZ_BLACK,
                  opacity: passContentFade,
                }}
              >
                {/* Header: SPOT #001 + RESERVED */}
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                  <span
                    style={{
                      fontFamily: ANTON_FAMILY,
                      fontSize: 44 * s,
                      letterSpacing: '0.02em',
                      lineHeight: 1,
                      color: KRUZ_BLACK,
                    }}
                  >
                    SPOT #001
                  </span>
                  <span
                    style={{
                      padding: `${11 * s}px ${26 * s}px`,
                      borderRadius: 9999,
                      backgroundColor: KRUZ_BLACK,
                      color: KRUZ_WHITE,
                      fontFamily: INTER_FAMILY,
                      fontWeight: 800,
                      fontSize: 21 * s,
                      letterSpacing: '0.08em',
                      textTransform: 'uppercase',
                    }}
                  >
                    RESERVED
                  </span>
                </div>

                {/* Centerpiece: Archivo Black Italic @YOURNAME */}
                <div>
                  <div
                    style={{
                      fontFamily: ARCHIVO_FAMILY,
                      fontWeight: 900,
                      fontStyle: 'italic',
                      fontSize: (isVertical ? 88 : 96) * s,
                      lineHeight: 0.94,
                      letterSpacing: '-0.03em',
                      textTransform: 'uppercase',
                      color: KRUZ_BLACK,
                    }}
                  >
                    @{HANDLE_TEXT}
                  </div>
                  <div
                    style={{
                      marginTop: 18 * s,
                      fontFamily: INTER_FAMILY,
                      fontWeight: 600,
                      fontSize: 26 * s,
                      lineHeight: 1.38,
                      color: 'rgba(12, 12, 14, 0.80)',
                      maxWidth: 680 * s,
                    }}
                  >
                    One handle per email &amp; phone. Held exclusively for you until Kruz launches.
                  </div>
                </div>

                {/* Footer: Referral Code + Official Kruz Mark */}
                <div
                  style={{
                    paddingTop: 26 * s,
                    borderTop: `${2 * s}px solid rgba(12, 12, 14, 0.16)`,
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'space-between',
                  }}
                >
                  <span
                    style={{
                      fontFamily: MONO_FAMILY,
                      fontWeight: 700,
                      fontSize: 24 * s,
                      letterSpacing: '0.06em',
                      color: KRUZ_BLACK,
                    }}
                  >
                    KRUZ-7F4A2C
                  </span>
                  <KruzSvgMark size={48 * s} bodyFill={KRUZ_BLACK} eyeFill={KRUZ_ORANGE} />
                </div>
              </div>
            )}

            {/* BEAT 6: Full-Bleed Kruz Brand Lockup + Expanding Matte-Black "Reserve now ↗" Pill */}
            {frame >= 530 && (
              <div
                style={{
                  position: 'absolute',
                  inset: 0,
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  justifyContent: 'center',
                  padding: `${60 * s}px`,
                }}
              >
                {/* Official Kruz Mark + Optical Wordmark */}
                <div
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 22 * s,
                    marginBottom: 52 * s,
                    transform: `scale(${(0.92 + b6LockupPop * 0.08).toFixed(3)}) translate3d(0, ${((1 - b6LockupPop) * 26 * s).toFixed(1)}px, 0)`,
                    opacity: interpolate(frame, [530, 544], [0, 1], {
                      extrapolateLeft: 'clamp',
                      extrapolateRight: 'clamp',
                    }),
                  }}
                >
                  <KruzSvgMark
                    size={(isVertical ? 96 : 102) * s}
                    bodyFill={KRUZ_BLACK}
                    eyeFill={KRUZ_ORANGE}
                    eyeBlinkY={b6EyeBlink}
                  />
                  <KruzWordmark
                    size={(isVertical ? 106 : 114) * s}
                    textColor={KRUZ_BLACK}
                    dotColor={KRUZ_WHITE}
                    dotScale={b6DotPop}
                  />
                </div>

                {/* Expanding Matte-Black Hero Pill CTA: "Reserve" -> "Reserve now ↗" */}
                <div
                  style={{
                    width: b6PillW,
                    height: 122 * s,
                    borderRadius: 9999,
                    backgroundColor: KRUZ_BLACK,
                    boxShadow: `0 ${26 * s}px ${64 * s}px rgba(12, 12, 14, 0.28)`,
                    paddingLeft: 50 * s,
                    paddingRight: 42 * s,
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'space-between',
                    transform: `translate3d(${b6PillGlideX.toFixed(1)}px, 0, 0)`,
                    opacity: interpolate(frame, [542, 552], [0, 1], {
                      extrapolateLeft: 'clamp',
                      extrapolateRight: 'clamp',
                    }),
                    overflow: 'hidden',
                  }}
                >
                  <div
                    style={{
                      fontFamily: INTER_FAMILY,
                      fontWeight: 700,
                      fontSize: 42 * s,
                      letterSpacing: '-0.025em',
                      color: KRUZ_WHITE,
                      whiteSpace: 'nowrap',
                      display: 'flex',
                      alignItems: 'center',
                    }}
                  >
                    <span>Reserve</span>
                    <span
                      style={{
                        marginLeft: 12 * s,
                        opacity: interpolate(b6PillExpand, [0.22, 0.78], [0, 1], {
                          extrapolateLeft: 'clamp',
                          extrapolateRight: 'clamp',
                        }),
                        transform: `translate3d(${interpolate(b6PillExpand, [0.22, 0.85], [-10 * s, 0], {
                          extrapolateLeft: 'clamp',
                          extrapolateRight: 'clamp',
                        }).toFixed(1)}px, 0, 0)`,
                        display: 'inline-block',
                      }}
                    >
                      now
                    </span>
                  </div>

                  {/* Crisp Kruz-Orange diagonal arrow */}
                  <div
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      transform: `scale(${b6ArrowPop.toFixed(3)}) translate3d(${((1 - b6ArrowPop) * -8 * s).toFixed(1)}px, ${((1 - b6ArrowPop) * 8 * s).toFixed(1)}px, 0)`,
                      opacity: b6ArrowPop > 0.02 ? 1 : 0,
                    }}
                  >
                    <svg width={38 * s} height={38 * s} viewBox="0 0 24 24" fill="none">
                      <path
                        d="M7 17L17 7M17 7H8.5M17 7V15.5"
                        stroke={KRUZ_ORANGE}
                        strokeWidth="2.6"
                        strokeLinecap="round"
                        strokeLinejoin="round"
                      />
                    </svg>
                  </div>
                </div>

                {/* Clean Domain resting quietly beneath */}
                <div
                  style={{
                    marginTop: 34 * s,
                    fontFamily: INTER_FAMILY,
                    fontWeight: 700,
                    fontSize: 30 * s,
                    letterSpacing: '-0.01em',
                    color: KRUZ_BLACK,
                    opacity: b6UrlFade * 0.88,
                    transform: `translate3d(0, ${((1 - b6UrlFade) * 14 * s).toFixed(1)}px, 0)`,
                  }}
                >
                  kruzsocial.xyz
                </div>
              </div>
            )}
          </div>
        </AbsoluteFill>
      )}
    </AbsoluteFill>
  );
};
