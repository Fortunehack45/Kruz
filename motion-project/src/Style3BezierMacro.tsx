import React from 'react';
import {
  AbsoluteFill,
  Audio,
  Easing,
  interpolate,
  staticFile,
  useCurrentFrame,
} from 'remotion';
import {
  KRUZ_BODY_PATH,
  KRUZ_ORANGE,
  KruzWordmark,
} from './KruzMark';

/**
 * Exact quadratic-to-cubic conversion for official Kruz triangle corners:
 * C1 = P0 + 2/3 * (Q - P0), C2 = P2 + 2/3 * (Q - P2)
 */
function quadToCubic(p0: [number, number], q: [number, number], p2: [number, number]) {
  return {
    p0,
    c1: [p0[0] + (2 / 3) * (q[0] - p0[0]), p0[1] + (2 / 3) * (q[1] - p0[1])] as [number, number],
    c2: [p2[0] + (2 / 3) * (q[0] - p2[0]), p2[1] + (2 / 3) * (q[1] - p2[1])] as [number, number],
    p2,
  };
}

const APEX = quadToCubic([44.8, 18.8], [50, 10], [55.2, 18.8]);
const BR = quadToCubic([89.2, 78.6], [94.2, 87.3], [84.2, 87.3]);
const BL = quadToCubic([15.8, 87.3], [5.8, 87.3], [10.8, 78.6]);

/** Transforms an eye-local point (4.2x9.2 pill) into viewBox="0 0 100 100" coords */
function eyeToWorld(cx: number, cy: number, deg: number, lx: number, ly: number): [number, number] {
  const rad = (deg * Math.PI) / 180;
  return [cx + lx * Math.cos(rad) - ly * Math.sin(rad), cy + lx * Math.sin(rad) + ly * Math.cos(rad)];
}

export const Style3BezierMacro: React.FC = () => {
  const frame = useCurrentFrame();
  const t = frame / 60; // 0..7.0s

  // Silky unbroken macro camera glide (exact Affinity step_47_shot_2 aesthetic)
  // 0.0-2.4s: apex (50, 14) -> right shoulder past right eye (56.3, 41.8)
  // 2.4-4.8s: sweeping right edge -> bottom-right rounded corner (87, 81)
  // 4.8-6.2s: silky easeInOutExp pull-back to full 1:1 mark
  let zoom: number;
  let camX: number;
  let camY: number;

  if (t < 2.4) {
    const p = interpolate(t, [0, 2.4], [0, 1], { easing: Easing.inOut(Easing.cubic) });
    zoom = interpolate(p, [0, 1], [7.8, 8.2]);
    camX = interpolate(p, [0, 1], [50.0, 58.0]);
    camY = interpolate(p, [0, 1], [15.5, 42.5]);
  } else if (t < 4.8) {
    const p = interpolate(t, [2.4, 4.8], [0, 1], { easing: Easing.inOut(Easing.cubic) });
    zoom = interpolate(p, [0, 1], [8.2, 7.2]);
    camX = interpolate(p, [0, 1], [58.0, 82.0]);
    camY = interpolate(p, [0, 1], [42.5, 79.0]);
  } else {
    const p = interpolate(t, [4.8, 6.15], [0, 1], {
      easing: Easing.inOut(Easing.exp),
      extrapolateRight: 'clamp',
    });
    zoom = interpolate(p, [0, 1], [7.2, 1.0]);
    camX = interpolate(p, [0, 1], [82.0, 50.0]);
    camY = interpolate(p, [0, 1], [79.0, 50.0]);
  }

  // Subtle live Bézier handle micro-adjustment as camera passes the right shoulder
  const liveNudge = Math.sin(interpolate(t, [0.5, 2.2], [0, Math.PI], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' })) * 0.45;

  // Color transition on final pull-back
  const fillP = interpolate(t, [5.55, 6.15], [0, 1], {
    easing: Easing.out(Easing.cubic),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const bezierOp = 1 - interpolate(t, [5.45, 6.05], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const wordOp = interpolate(t, [5.68, 6.22], [0, 1], {
    easing: Easing.out(Easing.cubic),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const loopFade = 1 - interpolate(t, [6.68, 6.99], [0, 1], {
    easing: Easing.inOut(Easing.cubic),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  // Screen-space coordinate converter for crisp constant-size anchor squares & circular handles
  const scale = zoom * 4.4;
  const toScreen = (vx: number, vy: number): [number, number] => [
    540 + (vx - camX) * scale,
    540 + (vy - camY) * scale,
  ];

  // Key Bézier nodes & tangent handles in SVG viewBox space
  const handles: Array<{ anchor: [number, number]; cp: [number, number] }> = [
    { anchor: APEX.p0, cp: [APEX.c1[0], APEX.c1[1] - liveNudge * 0.4] },
    { anchor: APEX.p2, cp: [APEX.c2[0], APEX.c2[1] - liveNudge * 0.4] },
    { anchor: BR.p0, cp: [BR.c1[0] + liveNudge * 0.3, BR.c1[1]] },
    { anchor: BR.p2, cp: BR.c2 },
    { anchor: BL.p0, cp: BL.c1 },
    { anchor: BL.p2, cp: BL.c2 },
  ];

  // Add exact cubic Bézier handles for the right eye pill (center 56.3, 41.8, -23°)
  const rTop = eyeToWorld(56.3, 41.8, -23, 0, -4.6);
  const rTopL = eyeToWorld(56.3, 41.8, -23, -1.16, -4.6);
  const rTopR = eyeToWorld(56.3, 41.8, -23, 1.16, -4.6);
  const rBot = eyeToWorld(56.3, 41.8, -23, 0, 4.6);
  const rBotL = eyeToWorld(56.3, 41.8, -23, -1.16, 4.6);
  const rBotR = eyeToWorld(56.3, 41.8, -23, 1.16, 4.6);
  handles.push(
    { anchor: rTop, cp: rTopL },
    { anchor: rTop, cp: rTopR },
    { anchor: rBot, cp: rBotL },
    { anchor: rBot, cp: rBotR }
  );

  // Subtle smart alignment guides ONLY extending from actual curve extrema (no checkerboard!)
  const guideY = [14.4, 87.3, 41.8];
  const guideX = [50.0, 56.3, 89.2];

  // Interpolate charcoal (#1D1D1F) -> #FF4F04
  const bodyHex = fillP < 0.01 ? '#1D1D1F' : KRUZ_ORANGE;

  return (
    <AbsoluteFill
      style={{
        backgroundColor: '#000000',
        overflow: 'hidden',
        opacity: loopFade,
      }}
    >
      <Audio src={staticFile('audio/kruz-style-3-sound.wav')} />
      {/* Main architectural vector composition */}
      <svg viewBox="0 0 1080 1080" width={1080} height={1080} style={{ position: 'absolute', inset: 0 }}>
        {/* Selective smart guides aligned to exact extrema */}
        <g opacity={bezierOp}>
          {guideY.map((gy) => {
            const [, sy] = toScreen(50, gy);
            return <line key={`gy-${gy}`} x1={0} y1={sy} x2={1080} y2={sy} stroke="rgba(255,255,255,0.18)" strokeWidth={0.75} />;
          })}
          {guideX.map((gx) => {
            const [sx] = toScreen(gx, 50);
            return <line key={`gx-${gx}`} x1={sx} y1={0} x2={sx} y2={1080} stroke="rgba(255,255,255,0.18)" strokeWidth={0.75} />;
          })}
        </g>

        {/* Giant vector mark with constant screen-space 1.3px stroke */}
        <g transform={`translate(540, 540) scale(${scale.toFixed(4)}) translate(${(-camX).toFixed(4)}, ${(-camY).toFixed(4)})`}>
          {/* Charcoal base */}
          <path
            d={KRUZ_BODY_PATH}
            fill="#1D1D1F"
            stroke="#FFFFFF"
            strokeWidth={1.3}
            vectorEffect="non-scaling-stroke"
          />
          {/* Final #FF4F04 brand reveal crossfade */}
          {fillP > 0.01 && (
            <path d={KRUZ_BODY_PATH} fill={bodyHex} opacity={fillP} />
          )}

          {/* Exact official 4.2x9.2 eyes */}
          <g transform="translate(43.7, 41.8) rotate(23)">
            <rect
              x="-2.1"
              y="-4.6"
              width="4.2"
              height="9.2"
              rx="2.1"
              fill={fillP > 0.5 ? '#FFFFFF' : '#0E0E11'}
              stroke="#FFFFFF"
              strokeWidth={1.2}
              vectorEffect="non-scaling-stroke"
            />
          </g>
          <g transform="translate(56.3, 41.8) rotate(-23)">
            <rect
              x="-2.1"
              y="-4.6"
              width="4.2"
              height="9.2"
              rx="2.1"
              fill={fillP > 0.5 ? '#FFFFFF' : '#0E0E11'}
              stroke="#FFFFFF"
              strokeWidth={1.2}
              vectorEffect="non-scaling-stroke"
            />
          </g>
        </g>

        {/* Screen-space constant-size #FF4F04 Bézier tangent lines, 6x6 squares & 5px handle dots */}
        <g opacity={bezierOp}>
          {handles.map((h, i) => {
            const [ax, ay] = toScreen(h.anchor[0], h.anchor[1]);
            const [cx, cy] = toScreen(h.cp[0], h.cp[1]);
            return (
              <g key={i}>
                <line x1={ax} y1={ay} x2={cx} y2={cy} stroke={KRUZ_ORANGE} strokeWidth={1.35} />
                <circle cx={cx} cy={cy} r={4.2} fill={KRUZ_ORANGE} />
                <rect x={ax - 3.5} y={ay - 3.5} width={7} height={7} fill="#000000" stroke={KRUZ_ORANGE} strokeWidth={1.6} />
              </g>
            );
          })}
        </g>
      </svg>

      {/* Subtle clean wordmark reveal below full mark */}
      <div
        style={{
          position: 'absolute',
          left: '50%',
          bottom: 185,
          transform: `translate(-50%, ${interpolate(wordOp, [0, 1], [14, 0])}px)`,
          opacity: wordOp,
        }}
      >
        <KruzWordmark size={96} textColor="#FFFFFF" dotColor={KRUZ_ORANGE} dotMarginLeftRatio={0.052} />
      </div>
    </AbsoluteFill>
  );
};
