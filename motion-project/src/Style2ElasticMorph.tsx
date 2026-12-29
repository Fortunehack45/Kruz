import React, { useMemo } from 'react';
import {
  AbsoluteFill,
  Easing,
  interpolate,
  spring,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';
import { CameraMotionBlur } from '@remotion/motion-blur';
import { interpolate as flubberInterpolate } from 'flubber';
import { INTER_FAMILY } from './fonts';
import {
  KRUZ_BODY_CENTERED_PATH,
  KRUZ_ORANGE,
  KruzSvgMark,
} from './KruzMark';

const CIRCLE_PATH =
  'M 0 -20 C 11.05 -20 20 -11.05 20 0 C 20 11.05 11.05 20 0 20 C -11.05 20 -20 11.05 -20 0 C -20 -11.05 -11.05 -20 0 -20 Z';
const TEARDROP_PATH =
  'M 0 -42 C 9 -20 30 0 30 18 C 30 32 16 36 0 36 C -16 36 -30 32 -30 18 C -30 0 -9 -20 0 -42 Z';

const Style2Inner: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = frame / fps; // 0..5.0s

  const { toDrop, toKruz } = useMemo(
    () => ({
      toDrop: flubberInterpolate(CIRCLE_PATH, TEARDROP_PATH, { maxSegmentLength: 2 }),
      toKruz: flubberInterpolate(TEARDROP_PATH, KRUZ_BODY_CENTERED_PATH, { maxSegmentLength: 2 }),
    }),
    []
  );

  // Clean crisp white flash wipe intro (frames 0-7)
  const flashOp = t < 0.12 ? interpolate(t, [0, 0.12], [1, 0], { easing: Easing.out(Easing.cubic) }) : 0;

  // Beat 1: 0.12-1.25s — Vertical stacked totem bounce + Flubber morph + cel splash droplets
  const inBeat1 = t < 1.25;
  // Beat 2-3: 1.25-3.55s — Arched elastic wave whip into dead-center pure white [mascot] kruz.
  // Beat 4: 3.55-5.00s — Curved comet stretch exit for invisible 5s loop

  // Playful 8-frame blink during hold (2.82s - 2.95s)
  const blink =
    t >= 2.80 && t <= 2.94
      ? t < 2.87
        ? interpolate(t, [2.80, 2.87], [1, 0.08])
        : interpolate(t, [2.87, 2.94], [0.08, 1])
      : 1;

  // Cel splash droplets during Beat 1 peak squash
  const splashP = interpolate(t, [0.44, 1.05], [0, 1], {
    easing: Easing.out(Easing.cubic),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const splashOp = splashP > 0 && splashP < 1 ? (1 - splashP) * 0.95 : 0;

  // Hold dot pop sparks
  const sparkP = interpolate(t, [2.05, 2.55], [0, 1], {
    easing: Easing.out(Easing.cubic),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  // Final horizontal lockup metrics (dead-center, ~56% of 1080 width = ~604px)
  const letterGlyphs = [
    { ch: 'k', finalX: -94, startY: -120 },
    { ch: 'r', finalX: -12, startY: 18 },
    { ch: 'u', finalX: 50, startY: -220 },
    { ch: 'z', finalX: 138, startY: 140 },
  ];

  // Morph progress for the mascot in Beat 1
  const mP1 = interpolate(t, [0.10, 0.62], [0, 1], {
    easing: Easing.inOut(Easing.cubic),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const mP2 = interpolate(t, [0.62, 1.18], [0, 1], {
    easing: Easing.out(Easing.back(1.4)),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const morphD = t < 0.62 ? toDrop(mP1) : toKruz(Math.min(1, Math.max(0, mP2)));

  // Volume-preserving bounce squash during Beat 1
  const bCycle = Math.sin(interpolate(t, [0.12, 1.25], [0, Math.PI * 2.5], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }));
  const squashY1 = 1 - Math.abs(bCycle) * 0.16 * (1 - interpolate(t, [0.95, 1.25], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }));
  const squashX1 = 1 / Math.max(0.7, squashY1);

  return (
    <AbsoluteFill
      style={{
        background:
          'radial-gradient(circle at 50% 42%, #FF6A1F 0%, #FF4F04 52%, #C93200 100%)',
        justifyContent: 'center',
        alignItems: 'center',
        overflow: 'hidden',
      }}
    >
      {/* Subtle luminous radial ring highlight */}
      <div
        style={{
          position: 'absolute',
          width: 720,
          height: 720,
          borderRadius: '50%',
          background: 'radial-gradient(circle, rgba(255,255,255,0.12) 0%, rgba(255,255,255,0) 68%)',
          pointerEvents: 'none',
        }}
      />

      {inBeat1 ? (
        <div style={{ position: 'relative', width: 1080, height: 1080 }}>
          {/* Vertical stacked totem letters k, r, u, z */}
          {(['k', 'r', 'u', 'z'] as const).map((ch, idx) => {
            const enter = spring({
              frame: Math.max(0, frame - 6 - idx * 3),
              fps,
              config: { damping: 10, stiffness: 220 },
            });
            const yBase = 448 + idx * 108;
            const bounceOff = (1 - Math.abs(Math.sin((t - 0.12) * 7.8 + idx * 0.42))) * 22;
            const sy = 0.88 + 0.14 * enter;
            const sx = 1 / sy;
            return (
              <div
                key={ch}
                style={{
                  position: 'absolute',
                  left: '50%',
                  top: yBase + bounceOff,
                  transform: `translate(-50%, -50%) scale(${sx.toFixed(3)}, ${sy.toFixed(3)})`,
                  fontFamily: INTER_FAMILY,
                  fontWeight: 900,
                  fontSize: 122,
                  lineHeight: 1,
                  color: '#FFFFFF',
                  opacity: interpolate(t, [0.10, 0.22], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }),
                }}
              >
                {ch}
              </div>
            );
          })}

          {/* Flubber-morphed mascot bouncing cleanly on top of the totem */}
          <svg
            viewBox="-120 -120 240 240"
            width={240}
            height={240}
            style={{
              position: 'absolute',
              left: 540 - 120,
              top: interpolate(bCycle, [-1, 1], [142, 192]),
              overflow: 'visible',
            }}
          >
            <g transform={`scale(${(1.85 * squashX1).toFixed(3)}, ${(1.85 * squashY1).toFixed(3)})`}>
              <path d={morphD} fill="#FFFFFF" />
              {t > 0.78 && (
                <g opacity={interpolate(t, [0.78, 0.96], [0, 1], { extrapolateRight: 'clamp' })}>
                  <g transform="translate(-6.3, -10.2) rotate(23)">
                    <rect x="-2.1" y="-4.6" width="4.2" height="9.2" rx="2.1" fill={KRUZ_ORANGE} />
                  </g>
                  <g transform="translate(6.3, -10.2) rotate(-23)">
                    <rect x="-2.1" y="-4.6" width="4.2" height="9.2" rx="2.1" fill={KRUZ_ORANGE} />
                  </g>
                </g>
              )}
            </g>
          </svg>

          {/* Hand-crafted asymmetric tapered cel splash droplets (step_35_shot_2) */}
          {splashOp > 0.01 && (
            <svg
              viewBox="0 0 1080 1080"
              width={1080}
              height={1080}
              style={{ position: 'absolute', inset: 0, opacity: splashOp }}
            >
              {/* Right upper liquid tear */}
              <path
                d="M 0 0 C 16 -10 38 -8 42 4 C 46 16 24 18 0 0 Z"
                fill="#FFFFFF"
                transform={`translate(${620 + splashP * 115}, ${430 - splashP * 68}) rotate(-24) scale(${1 - splashP * 0.35})`}
              />
              {/* Left streak droplet */}
              <path
                d="M 0 0 C -18 -8 -34 -2 -36 10 C -38 20 -18 14 0 0 Z"
                fill="#FFFFFF"
                transform={`translate(${455 - splashP * 120}, ${560 + splashP * 42}) rotate(-18) scale(${0.95 - splashP * 0.3})`}
              />
              {/* Crisp curved speed flicks */}
              <circle cx={685 + splashP * 92} cy={520 - splashP * 28} r={7 * (1 - splashP * 0.5)} fill="#FFFFFF" />
              <circle cx={402 - splashP * 85} cy={432 - splashP * 48} r={5.5 * (1 - splashP * 0.5)} fill="#FFFFFF" />
              <path
                d={`M ${640 + splashP * 60} ${610 + splashP * 30} Q ${695 + splashP * 75} ${628 + splashP * 22} ${732 + splashP * 88} ${602 + splashP * 8}`}
                fill="none"
                stroke="#FFFFFF"
                strokeWidth={5 * (1 - splashP * 0.5)}
                strokeLinecap="round"
              />
            </svg>
          )}
        </div>
      ) : (
        /* Beat 2-4: Arched elastic wave whip -> dead-center hold -> curved comet stretch exit */
        <div
          style={{
            position: 'relative',
            width: 1080,
            height: 1080,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
          }}
        >
          {/* Tapered cel arc motion trail behind the whip */}
          {t >= 1.25 && t < 1.95 && (
            <svg viewBox="0 0 1080 1080" width={1080} height={1080} style={{ position: 'absolute', inset: 0 }}>
              <path
                d="M 270 590 Q 510 410 770 555"
                fill="none"
                stroke="rgba(255,255,255,0.42)"
                strokeWidth={interpolate(t, [1.25, 1.95], [14, 0])}
                strokeLinecap="round"
                opacity={interpolate(t, [1.25, 1.55, 1.95], [0, 0.75, 0])}
              />
            </svg>
          )}

          {/* Lockup container centered at (540, 540) */}
          <div style={{ position: 'relative', width: 640, height: 220 }}>
            {/* Kruz mascot kicking left with -22° anticipation lean */}
            {(() => {
              const mIn = spring({
                frame: Math.max(0, frame - 75),
                fps,
                config: { damping: 10, stiffness: 210 },
              });
              const mOut = interpolate(t, [3.95, 4.78], [0, 1], {
                easing: Easing.in(Easing.exp),
                extrapolateLeft: 'clamp',
                extrapolateRight: 'clamp',
              });
              const mx = interpolate(mIn, [0, 1], [190, 0]) + mOut * 860;
              const my = Math.sin(Math.min(1, Math.max(0, mIn)) * Math.PI) * -72 - mOut * 160;
              const mRot = interpolate(mIn, [0, 0.5, 1], [-22, -8, 0]) + mOut * 28;
              const sx = 1 + mOut * 0.65;
              const sy = 1 - mOut * 0.28;

              return (
                <div
                  style={{
                    position: 'absolute',
                    left: 38 + mx,
                    top: 38 + my,
                    transform: `rotate(${mRot.toFixed(2)}deg) scale(${sx.toFixed(3)}, ${sy.toFixed(3)})`,
                    transformOrigin: '50% 80%',
                  }}
                >
                  <KruzSvgMark
                    size={134}
                    bodyFill="#FFFFFF"
                    eyeFill={KRUZ_ORANGE}
                    eyeBlinkY={blink}
                  />
                </div>
              );
            })()}

            {/* Whiplashed geometric lowercase letters k, r, u, z */}
            {letterGlyphs.map((g, i) => {
              const inP = spring({
                frame: Math.max(0, frame - 77 - i * 3),
                fps,
                config: { damping: 10, stiffness: 215 },
              });
              const outDelay = 3.55 + (3 - i) * 0.055;
              const outP = interpolate(t, [outDelay, outDelay + 0.62], [0, 1], {
                easing: Easing.in(Easing.exp),
                extrapolateLeft: 'clamp',
                extrapolateRight: 'clamp',
              });
              const archY = Math.sin(Math.min(1, Math.max(0, inP)) * Math.PI) * -86;
              const lx = 310 + g.finalX + interpolate(inP, [0, 1], [-180, 0]) + outP * 760;
              const ly = 34 + interpolate(inP, [0, 1], [g.startY * 0.45, 0]) + archY - outP * 110;
              const skewX = interpolate(inP, [0, 0.5, 1], [-22, 8, 0]) - outP * 32;
              const rot = interpolate(inP, [0, 1], [i % 2 === 0 ? -18 : 16, 0]) + outP * 16;

              return (
                <span
                  key={g.ch}
                  style={{
                    position: 'absolute',
                    left: lx,
                    top: ly,
                    fontFamily: INTER_FAMILY,
                    fontWeight: 800,
                    fontSize: 152,
                    lineHeight: 1,
                    color: '#FFFFFF',
                    transform: `rotate(${rot.toFixed(2)}deg) skewX(${skewX.toFixed(2)}deg)`,
                    display: 'inline-block',
                  }}
                >
                  {g.ch}
                </span>
              );
            })}

            {/* Period dot — pops on hold, stretches into a liquid comet smear on exit */}
            {(() => {
              const dotIn = spring({
                frame: Math.max(0, frame - 92),
                fps,
                config: { damping: 9, stiffness: 260 },
              });
              const dotOut = interpolate(t, [3.50, 4.30], [0, 1], {
                easing: Easing.in(Easing.exp),
                extrapolateLeft: 'clamp',
                extrapolateRight: 'clamp',
              });
              const dx = 548 + dotOut * 780;
              const dy = 140 - dotOut * 140;
              const stretchW = 26 + dotOut * 140;
              const rot = -dotOut * 22;

              return (
                <>
                  <div
                    style={{
                      position: 'absolute',
                      left: dx,
                      top: dy,
                      width: stretchW,
                      height: 26,
                      borderRadius: 999,
                      backgroundColor: '#FFFFFF',
                      transform: `scale(${Math.max(0, dotIn).toFixed(3)}) rotate(${rot.toFixed(2)}deg)`,
                      transformOrigin: 'left center',
                    }}
                  />
                  {/* Delicate cel spark flecks popping off dot during hold */}
                  {sparkP > 0 && sparkP < 1 && (
                    <svg
                      viewBox="0 0 120 120"
                      width={120}
                      height={120}
                      style={{
                        position: 'absolute',
                        left: 515,
                        top: 90,
                        overflow: 'visible',
                        opacity: 1 - sparkP,
                      }}
                    >
                      <path
                        d={`M ${68 + sparkP * 26} ${46 - sparkP * 24} L ${76 + sparkP * 36} ${38 - sparkP * 34}`}
                        stroke="#FFFFFF"
                        strokeWidth={4.5 * (1 - sparkP * 0.4)}
                        strokeLinecap="round"
                      />
                      <circle cx={82 + sparkP * 30} cy={62 - sparkP * 8} r={4.2 * (1 - sparkP * 0.5)} fill="#FFFFFF" />
                    </svg>
                  )}
                </>
              );
            })()}
          </div>
        </div>
      )}

      {/* Crisp white flash wipe intro */}
      {flashOp > 0.01 && <AbsoluteFill style={{ backgroundColor: '#FFFFFF', opacity: flashOp }} />}
    </AbsoluteFill>
  );
};

export const Style2ElasticMorph: React.FC = () => {
  return (
    <CameraMotionBlur shutterAngle={180} samples={6}>
      <Style2Inner />
    </CameraMotionBlur>
  );
};
