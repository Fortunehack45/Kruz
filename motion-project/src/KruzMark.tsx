import React from 'react';
import { INTER_FAMILY } from './fonts';

export const KRUZ_ORANGE = '#FF4F04';
export const KRUZ_ORANGE_LIGHT = '#FF6B2B';
export const KRUZ_ORANGE_DEEP = '#C93200';

/** Official Kruz body path in viewBox="0 0 100 100" */
export const KRUZ_BODY_PATH =
  'M 44.8 18.8 Q 50 10 55.2 18.8 L 89.2 78.6 Q 94.2 87.3 84.2 87.3 L 15.8 87.3 Q 5.8 87.3 10.8 78.6 Z';

/** Centered around (50, 52) for morphing & scaling transforms */
export const KRUZ_BODY_CENTERED_PATH =
  'M -5.2 -33.2 Q 0 -42.0 5.2 -33.2 L 39.2 26.6 Q 44.2 35.3 34.2 35.3 L -34.2 35.3 Q -44.2 35.3 -39.2 26.6 Z';

export interface KruzSvgMarkProps {
  size?: number;
  bodyFill?: string;
  eyeFill?: string;
  stroke?: string;
  strokeWidth?: number;
  eyeBlinkY?: number;
  eyeOffsetX?: number;
  eyeOffsetY?: number;
  showEyes?: boolean;
  className?: string;
  style?: React.CSSProperties;
}

/** Exact official Kruz rounded-triangle mark with refined 4.2x9.2 eyes at (43.7, 41.8) (+23deg) and (56.3, 41.8) (-23deg). */
export const KruzSvgMark: React.FC<KruzSvgMarkProps> = ({
  size = 100,
  bodyFill = KRUZ_ORANGE,
  eyeFill = '#FFFFFF',
  stroke,
  strokeWidth = 0,
  eyeBlinkY = 1,
  eyeOffsetX = 0,
  eyeOffsetY = 0,
  showEyes = true,
  className,
  style,
}) => {
  const b = Math.max(0.06, Math.min(1, eyeBlinkY));
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 100 100"
      className={className}
      style={{ display: 'block', flexShrink: 0, overflow: 'visible', ...style }}
      aria-hidden="true"
    >
      <path
        d={KRUZ_BODY_PATH}
        fill={bodyFill}
        stroke={stroke}
        strokeWidth={strokeWidth}
        strokeLinejoin="round"
        strokeLinecap="round"
      />
      {showEyes && (
        <g transform={`translate(${eyeOffsetX.toFixed(2)}, ${eyeOffsetY.toFixed(2)})`}>
          <g transform={`translate(43.7, 41.8) rotate(23) scale(1, ${b.toFixed(3)})`}>
            <rect x="-2.1" y="-4.6" width="4.2" height="9.2" rx="2.1" fill={eyeFill} />
          </g>
          <g transform={`translate(56.3, 41.8) rotate(-23) scale(1, ${b.toFixed(3)})`}>
            <rect x="-2.1" y="-4.6" width="4.2" height="9.2" rx="2.1" fill={eyeFill} />
          </g>
        </g>
      )}
    </svg>
  );
};

export interface KruzWordmarkProps {
  size?: number;
  textColor?: string;
  dotColor?: string;
  letterSpacing?: string;
  dotScale?: number;
  dotMarginLeftRatio?: number;
  opacity?: number;
  style?: React.CSSProperties;
}

/** Optical Kruz wordmark: tight tracking strictly on "kruz", clean circular dot aligned flush on baseline. */
export const KruzWordmark: React.FC<KruzWordmarkProps> = ({
  size = 128,
  textColor = '#FFFFFF',
  dotColor = KRUZ_ORANGE,
  letterSpacing = '-0.055em',
  dotScale = 1,
  dotMarginLeftRatio = 0.052,
  opacity = 1,
  style,
}) => {
  const dotSize = size * 0.168;
  return (
    <div
      style={{
        display: 'inline-flex',
        alignItems: 'baseline',
        fontFamily: INTER_FAMILY,
        fontWeight: 800,
        fontSize: size,
        lineHeight: 1,
        color: textColor,
        opacity,
        userSelect: 'none',
        whiteSpace: 'nowrap',
        ...style,
      }}
    >
      <span style={{ letterSpacing, display: 'inline-block' }}>kruz</span>
      <span
        style={{
          display: 'inline-block',
          width: dotSize,
          height: dotSize,
          borderRadius: '50%',
          backgroundColor: dotColor,
          marginLeft: size * dotMarginLeftRatio,
          transform: `scale(${dotScale})`,
          transformOrigin: 'center bottom',
          flexShrink: 0,
        }}
      />
    </div>
  );
};
