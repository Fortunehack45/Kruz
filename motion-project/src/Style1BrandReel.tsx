import React from 'react';
import {
  AbsoluteFill,
  Easing,
  interpolate,
  Sequence,
  spring,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';
import { CameraMotionBlur } from '@remotion/motion-blur';
import { INTER_FAMILY, MONO_FAMILY } from './fonts';
import {
  KRUZ_BODY_PATH,
  KRUZ_ORANGE,
  KruzSvgMark,
  KruzWordmark,
} from './KruzMark';
import { KruzPrismGlassCanvas } from './KruzPrismGlassCanvas';

/** Scene 1 (0-119): Monochrome 3-facet architectural assembly on pure #000000 */
const Scene1Assembly: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const p1 = interpolate(frame, [6, 46], [0, 1], {
    easing: Easing.out(Easing.exp),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const p2 = interpolate(frame, [14, 54], [0, 1], {
    easing: Easing.out(Easing.exp),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const p3 = interpolate(frame, [22, 62], [0, 1], {
    easing: Easing.out(Easing.exp),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const lockOp = interpolate(frame, [52, 72], [0, 1], {
    easing: Easing.out(Easing.cubic),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const eyeOp = interpolate(frame, [62, 78], [0, 1], {
    easing: Easing.out(Easing.cubic),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const scale = interpolate(frame, [54, 118], [0.97, 1.03], {
    easing: Easing.inOut(Easing.cubic),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const barProg = interpolate(frame, [12, 108], [0, 1], {
    easing: Easing.inOut(Easing.cubic),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  // Faceted greyscale diagonal offsets matching Framer geometric assembly
  const f1x = interpolate(p1, [0, 1], [-18, 0]);
  const f1y = interpolate(p1, [0, 1], [-18, 0]);
  const f2x = interpolate(p2, [0, 1], [22, 0]);
  const f2y = interpolate(p2, [0, 1], [-14, 0]);
  const f3x = interpolate(p3, [0, 1], [-14, 0]);
  const f3y = interpolate(p3, [0, 1], [20, 0]);

  return (
    <AbsoluteFill
      style={{
        backgroundColor: '#000000',
        justifyContent: 'center',
        alignItems: 'center',
      }}
    >
      <div
        style={{
          width: 300,
          height: 300,
          transform: `scale(${scale})`,
          position: 'relative',
        }}
      >
        <svg viewBox="0 0 100 100" width={300} height={300} style={{ overflow: 'visible' }}>
          <defs>
            <clipPath id="s1-kruz-clip">
              <path d={KRUZ_BODY_PATH} />
            </clipPath>
            <linearGradient id="s1-facet-a" x1="0%" y1="0%" x2="100%" y2="100%">
              <stop offset="0%" stopColor="#FFFFFF" />
              <stop offset="100%" stopColor="#C8C8CE" />
            </linearGradient>
            <linearGradient id="s1-facet-b" x1="0%" y1="0%" x2="100%" y2="100%">
              <stop offset="0%" stopColor="#B4B4BC" />
              <stop offset="100%" stopColor="#72727A" />
            </linearGradient>
          </defs>

          {/* Facet 1: Upper bright wedge */}
          <g
            clipPath="url(#s1-kruz-clip)"
            transform={`translate(${f1x.toFixed(2)}, ${f1y.toFixed(2)})`}
            opacity={interpolate(p1, [0, 0.25], [0, 1], { extrapolateRight: 'clamp' })}
          >
            <polygon points="0,0 100,0 50,52 0,52" fill="url(#s1-facet-a)" />
          </g>

          {/* Facet 2: Right mid-grey plane */}
          <g
            clipPath="url(#s1-kruz-clip)"
            transform={`translate(${f2x.toFixed(2)}, ${f2y.toFixed(2)})`}
            opacity={interpolate(p2, [0, 0.25], [0, 1], { extrapolateRight: 'clamp' })}
          >
            <polygon points="50,0 100,0 100,100 50,52" fill="url(#s1-facet-b)" />
          </g>

          {/* Facet 3: Lower charcoal base plane */}
          <g
            clipPath="url(#s1-kruz-clip)"
            transform={`translate(${f3x.toFixed(2)}, ${f3y.toFixed(2)})`}
            opacity={interpolate(p3, [0, 0.25], [0, 1], { extrapolateRight: 'clamp' })}
          >
            <polygon points="0,52 50,52 100,100 0,100" fill="#484850" />
          </g>

          {/* Clean architectural hairline lock */}
          <path
            d={KRUZ_BODY_PATH}
            fill="none"
            stroke="rgba(255,255,255,0.45)"
            strokeWidth={0.4}
            opacity={lockOp}
          />

          {/* Official 4.2x9.2 eyes reveal */}
          <g opacity={eyeOp}>
            <g transform="translate(43.7, 41.8) rotate(23)">
              <rect x="-2.1" y="-4.6" width="4.2" height="9.2" rx="2.1" fill="#0A0A0C" />
            </g>
            <g transform="translate(56.3, 41.8) rotate(-23)">
              <rect x="-2.1" y="-4.6" width="4.2" height="9.2" rx="2.1" fill="#0A0A0C" />
            </g>
          </g>
        </svg>
      </div>

      {/* Minimalist 1px scrubber hairline below (Framer step_20_shot_1) */}
      <div
        style={{
          position: 'absolute',
          bottom: 136,
          width: 320,
          height: 2,
          backgroundColor: 'rgba(255,255,255,0.14)',
          borderRadius: 2,
          overflow: 'hidden',
        }}
      >
        <div
          style={{
            width: `${Math.round(barProg * 100)}%`,
            height: '100%',
            backgroundColor: 'rgba(255,255,255,0.72)',
          }}
        />
      </div>

      {/* Subtle corner index */}
      <div
        style={{
          position: 'absolute',
          bottom: 130,
          right: 380 - 320,
          fontFamily: MONO_FAMILY,
          fontSize: 12,
          color: 'rgba(255,255,255,0.28)',
          opacity: interpolate(frame, [20, 40], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }),
        }}
      >
        {String(Math.min(Math.floor(frame / fps * 10), 19)).padStart(2, '0')}
      </div>
    </AbsoluteFill>
  );
};

/** Scene 2 (120-239): Diagonal 45° wireframe construction + frosted dark context menu */
const Scene2WireframeMenu: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const enter = interpolate(frame, [0, 22], [0, 1], {
    easing: Easing.out(Easing.exp),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const menuY = interpolate(frame, [10, 38], [32, 0], {
    easing: Easing.out(Easing.exp),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const menuOp = interpolate(frame, [10, 28], [0, 1], {
    easing: Easing.out(Easing.cubic),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const launchPulse = spring({
    frame: Math.max(0, frame - Math.round(0.7 * fps)),
    fps,
    config: { damping: 14, stiffness: 200 },
  });
  const activeScale = frame >= 42 && frame <= 54 ? 0.97 + 0.03 * launchPulse : 1;

  return (
    <AbsoluteFill
      style={{
        backgroundColor: '#000000',
        overflow: 'hidden',
      }}
    >
      {/* Subtle dark-orange radial light bleed behind lower fold */}
      <div
        style={{
          position: 'absolute',
          inset: 0,
          background:
            'radial-gradient(ellipse 62% 52% at 52% 48%, rgba(255,79,4,0.20) 0%, rgba(255,79,4,0.06) 44%, rgba(0,0,0,0) 78%)',
          opacity: enter,
        }}
      />

      {/* Whisper-thin dotted 45° architectural construction lines */}
      <svg viewBox="0 0 1080 1080" width={1080} height={1080} style={{ position: 'absolute', inset: 0 }}>
        <line
          x1="-40"
          y1="260"
          x2="820"
          y2="1120"
          stroke="rgba(255,255,255,0.26)"
          strokeWidth={1.2}
          strokeDasharray="4 7"
        />
        <line
          x1="280"
          y1="-40"
          x2="1120"
          y2="800"
          stroke="rgba(255,255,255,0.22)"
          strokeWidth={1.2}
          strokeDasharray="4 7"
        />
        <line
          x1="540"
          y1="0"
          x2="540"
          y2="1080"
          stroke="rgba(255,255,255,0.06)"
          strokeWidth={1}
        />
        <line
          x1="0"
          y1="540"
          x2="1080"
          y2="540"
          stroke="rgba(255,255,255,0.06)"
          strokeWidth={1}
        />
      </svg>

      {/* Oversized architectural glowing #FF4F04 outlined Kruz mark */}
      <div
        style={{
          position: 'absolute',
          left: '50%',
          top: '44%',
          transform: `translate(-50%, -50%) scale(${interpolate(enter, [0, 1], [0.92, 1])})`,
        }}
      >
        <KruzSvgMark
          size={620}
          bodyFill="rgba(255,79,4,0.08)"
          stroke={KRUZ_ORANGE}
          strokeWidth={0.55}
          eyeFill="rgba(255,255,255,0.12)"
        />
      </div>

      {/* Minimal top-left frame label echoing Framer editorial specs */}
      <div
        style={{
          position: 'absolute',
          left: 56,
          top: 52,
          fontFamily: MONO_FAMILY,
          fontSize: 13,
          fontWeight: 500,
          letterSpacing: '0.1em',
          color: 'rgba(255,255,255,0.42)',
          opacity: interpolate(frame, [4, 22], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }),
        }}
      >
        KRUZ / SYSTEM 01
      </div>

      {/* Sleek frosted dark context menu card (no cartoon cursor!) */}
      <div
        style={{
          position: 'absolute',
          left: 356,
          top: 562,
          width: 292,
          padding: 12,
          borderRadius: 18,
          backgroundColor: 'rgba(18, 18, 22, 0.92)',
          border: '1px solid rgba(255, 255, 255, 0.13)',
          boxShadow: '0 28px 80px rgba(0,0,0,0.65), inset 0 1px 0 rgba(255,255,255,0.08)',
          backdropFilter: 'blur(24px)',
          opacity: menuOp,
          transform: `translateY(${menuY}px)`,
          display: 'flex',
          flexDirection: 'column',
          gap: 4,
          fontFamily: INTER_FAMILY,
        }}
      >
        {/* Active LAUNCH row with minimalist yellow play triangle */}
        <div
          style={{
            height: 52,
            borderRadius: 12,
            backgroundColor: KRUZ_ORANGE,
            padding: '0 18px',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            transform: `scale(${activeScale})`,
          }}
        >
          <span
            style={{
              fontSize: 16,
              fontWeight: 700,
              letterSpacing: '0.06em',
              color: '#FFFFFF',
            }}
          >
            LAUNCH
          </span>
          <svg width="14" height="14" viewBox="0 0 16 16" fill="none">
            <path d="M4 2.5L13.5 8L4 13.5V2.5Z" fill="#FFD60A" />
          </svg>
        </div>

        {[
          { label: 'SHARE', opacity: 0.62 },
          { label: 'EDIT', opacity: 0.40 },
          { label: 'DUPLICATE', opacity: 0.22 },
        ].map((item) => (
          <div
            key={item.label}
            style={{
              height: 46,
              borderRadius: 10,
              padding: '0 18px',
              display: 'flex',
              alignItems: 'center',
              fontSize: 15,
              fontWeight: 600,
              letterSpacing: '0.06em',
              color: `rgba(255,255,255,${item.opacity})`,
            }}
          >
            {item.label}
          </div>
        ))}
      </div>
    </AbsoluteFill>
  );
};

/** Scene 3 (240-359): Electric #FF4F04 blueprint graph-paper grid + pure black lockup */
const Scene3BlueprintGrid: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const trackingP = spring({
    frame,
    fps,
    config: { damping: 16, stiffness: 120, mass: 1.0 },
  });
  const tracking = interpolate(trackingP, [0, 1], [0.22, -0.055]);
  const slideX = interpolate(trackingP, [0, 1], [48, 0]);
  const guideOp = interpolate(frame, [0, 16], [0, 1], { extrapolateRight: 'clamp' });

  return (
    <AbsoluteFill
      style={{
        backgroundColor: KRUZ_ORANGE,
        justifyContent: 'center',
        alignItems: 'center',
        overflow: 'hidden',
      }}
    >
      {/* Fine architectural graph-paper grid matching Framer step_20_shot_2 */}
      <svg viewBox="0 0 1080 1080" width={1080} height={1080} style={{ position: 'absolute', inset: 0 }}>
        <defs>
          <pattern id="s3-minor" width="24" height="24" patternUnits="userSpaceOnUse">
            <path d="M 24 0 L 0 0 0 24" fill="none" stroke="rgba(0,0,0,0.09)" strokeWidth="1" />
          </pattern>
          <pattern id="s3-major" width="96" height="96" patternUnits="userSpaceOnUse">
            <rect width="96" height="96" fill="url(#s3-minor)" />
            <path d="M 96 0 L 0 0 0 96" fill="none" stroke="rgba(0,0,0,0.18)" strokeWidth="1.2" />
          </pattern>
        </defs>
        <rect width="1080" height="1080" fill="url(#s3-major)" opacity={guideOp} />

        {/* Full-width horizontal typographic cap-height & baseline guides */}
        <line x1="0" y1="454" x2="1080" y2="454" stroke="rgba(0,0,0,0.34)" strokeWidth="1.5" opacity={guideOp} />
        <line x1="0" y1="622" x2="1080" y2="622" stroke="rgba(0,0,0,0.34)" strokeWidth="1.5" opacity={guideOp} />
        <line x1="0" y1="538" x2="1080" y2="538" stroke="rgba(0,0,0,0.16)" strokeWidth="1" strokeDasharray="6 6" opacity={guideOp} />
      </svg>

      {/* Crisp pure #000000 horizontal lockup sliding along blueprint guides */}
      <div
        style={{
          display: 'inline-flex',
          alignItems: 'center',
          gap: 32,
          transform: `translateX(${slideX}px)`,
        }}
      >
        <KruzSvgMark size={164} bodyFill="#000000" eyeFill={KRUZ_ORANGE} />
        <KruzWordmark
          size={172}
          textColor="#000000"
          dotColor="#000000"
          letterSpacing={`${tracking.toFixed(4)}em`}
          dotMarginLeftRatio={0.055}
        />
      </div>
    </AbsoluteFill>
  );
};

/** Scene 4 (360-479): Pitch black solo Kruz mark -> agency-scale white horizontal lockup */
const Scene4LuxuryLockup: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  const reveal = spring({
    frame: Math.max(0, frame - Math.round(0.32 * fps)),
    fps,
    config: { damping: 18, stiffness: 150 },
  });
  const soloPop = spring({
    frame,
    fps,
    config: { damping: 15, stiffness: 190 },
  });
  const markOffsetX = interpolate(reveal, [0, 1], [116, 0]);
  const textClip = interpolate(reveal, [0, 1], [100, 0]);
  const textShiftX = interpolate(reveal, [0, 1], [0, 0]);
  const textOp = interpolate(reveal, [0.18, 0.55], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' });

  return (
    <AbsoluteFill
      style={{
        backgroundColor: '#000000',
        justifyContent: 'center',
        alignItems: 'center',
      }}
    >
      {/* Tasteful agency scale (~38% of frame width, abundant luxury whitespace) */}
      <div
        style={{
          display: 'inline-flex',
          alignItems: 'center',
          gap: 24,
          transform: `scale(${interpolate(soloPop, [0, 1], [0.88, 1])})`,
        }}
      >
        <div style={{ transform: `translateX(${markOffsetX}px)` }}>
          <KruzSvgMark size={86} bodyFill={KRUZ_ORANGE} eyeFill="#FFFFFF" />
        </div>
        <div
          style={{
            overflow: 'hidden',
            clipPath: `inset(0 ${textClip.toFixed(2)}% 0 0)`,
            transform: `translateX(${textShiftX}px)`,
            opacity: textOp,
          }}
        >
          <KruzWordmark size={102} textColor="#FFFFFF" dotColor={KRUZ_ORANGE} dotMarginLeftRatio={0.052} />
        </div>
      </div>
    </AbsoluteFill>
  );
};

/** Scene 5 (480-599): Studio light-grey 4-column touching rectangular swatch spec card */
const Scene5SwatchSpec: React.FC = () => {
  const frame = useCurrentFrame();

  const swatches = [
    { hex: '#FF6B2B', text: '#FFFFFF', height: 590 },
    { hex: '#FF4F04', text: '#FFFFFF', height: 616 },
    { hex: '#FFFFFF', text: '#111114', height: 616 },
    { hex: '#000000', text: '#FFFFFF', height: 590 },
  ];

  return (
    <AbsoluteFill
      style={{
        background: 'radial-gradient(circle at 50% 48%, #ECEEF2 0%, #E0E3E9 58%, #CFD3DA 100%)',
        justifyContent: 'center',
        alignItems: 'center',
      }}
    >
      {/* Crisp touching rectangular vertical columns matching Framer step_20_shot_4 */}
      <div
        style={{
          display: 'flex',
          flexDirection: 'row',
          alignItems: 'center',
          boxShadow: '0 36px 90px rgba(17,18,22,0.16)',
        }}
      >
        {swatches.map((sw, i) => {
          const p = interpolate(frame, [i * 5, i * 5 + 28], [0, 1], {
            easing: Easing.out(Easing.exp),
            extrapolateLeft: 'clamp',
            extrapolateRight: 'clamp',
          });
          const ty = interpolate(p, [0, 1], [i % 2 === 0 ? 110 : -110, 0]);
          return (
            <div
              key={sw.hex}
              style={{
                width: 146,
                height: sw.height,
                backgroundColor: sw.hex,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                transform: `translateY(${ty}px)`,
                opacity: interpolate(p, [0, 0.3], [0, 1], { extrapolateRight: 'clamp' }),
              }}
            >
              <span
                style={{
                  fontFamily: MONO_FAMILY,
                  fontSize: 20,
                  fontWeight: 600,
                  letterSpacing: '0.08em',
                  color: sw.text,
                  transform: 'rotate(-90deg)',
                  whiteSpace: 'nowrap',
                }}
              >
                {sw.hex}
              </span>
            </div>
          );
        })}
      </div>
    </AbsoluteFill>
  );
};

/** Scene 6 (600-719): Real Three.js GLSL Chromatic Prism Glass Climax on Electric #FF4F04 */
const Scene6PrismClimax: React.FC = () => {
  const frame = useCurrentFrame();
  const total = 120;
  const p = interpolate(frame, [0, total - 1], [0, 1], { extrapolateRight: 'clamp' });
  const enter = interpolate(frame, [0, 20], [0, 1], {
    easing: Easing.out(Easing.exp),
    extrapolateRight: 'clamp',
  });
  const loopOut = interpolate(frame, [106, 119], [1, 0], {
    easing: Easing.inOut(Easing.cubic),
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  return (
    <AbsoluteFill
      style={{
        background:
          'radial-gradient(circle at 50% 44%, #FF641F 0%, #E03A00 56%, #9E2100 100%)',
        justifyContent: 'center',
        alignItems: 'center',
      }}
    >
      {/* Subtle spectral caustic glow behind the 3D glass prism */}
      <div
        style={{
          position: 'absolute',
          width: 460,
          height: 460,
          borderRadius: '50%',
          background:
            'radial-gradient(circle, rgba(160,235,255,0.28) 0%, rgba(255,90,210,0.14) 40%, rgba(255,79,4,0) 72%)',
          filter: 'blur(36px)',
          transform: 'translateY(-36px)',
          opacity: enter,
        }}
      />

      {/* True WebGL Three.js Chromatic Prism Glass Kruz Mascot */}
      <div
        style={{
          transform: `translateY(-40px) scale(${interpolate(enter, [0, 1], [0.92, 1])})`,
          opacity: enter,
        }}
      >
        <KruzPrismGlassCanvas width={580} height={580} progress={p} />
      </div>

      {/* Tasteful crisp white wordmark cleanly separated below */}
      <div
        style={{
          position: 'absolute',
          bottom: 162,
          opacity: interpolate(frame, [10, 32], [0, 0.96], {
            easing: Easing.out(Easing.cubic),
            extrapolateLeft: 'clamp',
            extrapolateRight: 'clamp',
          }),
          transform: `translateY(${interpolate(enter, [0, 1], [16, 0])}px)`,
        }}
      >
        <KruzWordmark size={76} textColor="#FFFFFF" dotColor="#111114" dotMarginLeftRatio={0.058} />
      </div>

      {/* Clean loop fade to #000000 */}
      <AbsoluteFill style={{ backgroundColor: '#000000', opacity: 1 - loopOut }} />
    </AbsoluteFill>
  );
};

export const Style1BrandReel: React.FC = () => {
  return (
    <AbsoluteFill style={{ backgroundColor: '#000000' }}>
      <Sequence from={0} durationInFrames={120}>
        <CameraMotionBlur shutterAngle={160} samples={5}>
          <Scene1Assembly />
        </CameraMotionBlur>
      </Sequence>
      <Sequence from={120} durationInFrames={120}>
        <Scene2WireframeMenu />
      </Sequence>
      <Sequence from={240} durationInFrames={120}>
        <CameraMotionBlur shutterAngle={140} samples={4}>
          <Scene3BlueprintGrid />
        </CameraMotionBlur>
      </Sequence>
      <Sequence from={360} durationInFrames={120}>
        <Scene4LuxuryLockup />
      </Sequence>
      <Sequence from={480} durationInFrames={120}>
        <CameraMotionBlur shutterAngle={150} samples={4}>
          <Scene5SwatchSpec />
        </CameraMotionBlur>
      </Sequence>
      <Sequence from={600} durationInFrames={120}>
        <Scene6PrismClimax />
      </Sequence>
    </AbsoluteFill>
  );
};
