import type { ChessPiece } from '../games/chessEngine';

interface ChessPiece3DProps {
  piece: ChessPiece;
  size?: string | number;
  selected?: boolean;
  upright3d?: boolean;
}

/**
 * High-contrast sculpted 3D SVG Staunton chess pieces.
 * White: warm ivory gradient (#FFFDF7 -> #D4C8B5) with crisp dark espresso outline (#1A1410).
 * Black: obsidian slate gradient (#363846 -> #09090D) with crisp champagne rim (#F2E5CE).
 * Guarantees instant visual clarity on both light and dark squares with zero contrast glitches.
 */
export function ChessPiece3D({ piece, size = '86%', selected = false, upright3d = false }: ChessPiece3DProps) {
  if (!piece) return null;
  const isWhite = piece === piece.toUpperCase();
  const kind = piece.toUpperCase();
  const gradId = `cp-${isWhite ? 'w' : 'b'}-${kind}`;
  const shineId = `cps-${isWhite ? 'w' : 'b'}-${kind}`;
  const stroke = isWhite ? '#1B1410' : '#F3E7D3';
  const strokeW = isWhite ? 1.8 : 1.55;
  const detail = isWhite ? '#5C4636' : '#C8B89A';
  const baseFill = isWhite ? '#C5B8A3' : '#111218';

  const transformVal = upright3d
    ? selected
      ? 'rotateX(-18deg) translateY(-16%) scale(1.09)'
      : 'rotateX(-18deg) translateY(-8%)'
    : selected
      ? 'translateY(-4px) scale(1.08)'
      : 'translateY(0) scale(1)';

  return (
    <svg
      viewBox="0 0 45 45"
      width={size}
      height={size}
      aria-label={`${isWhite ? 'White' : 'Black'} ${kind}`}
      style={{
        display: 'block',
        overflow: 'visible',
        filter: selected
          ? 'drop-shadow(0 8px 10px rgba(0,0,0,0.48))'
          : 'drop-shadow(0 3px 3px rgba(0,0,0,0.34))',
        transform: transformVal,
        transformOrigin: upright3d ? '50% 88%' : '50% 50%',
        transition: 'transform 140ms cubic-bezier(0.2, 0.9, 0.3, 1.2), filter 140ms ease',
        pointerEvents: 'none',
      }}
    >
      <defs>
        <linearGradient id={gradId} x1="0%" y1="0%" x2="100%" y2="100%">
          {isWhite ? (
            <>
              <stop offset="0%" stopColor="#FFFDF8" />
              <stop offset="52%" stopColor="#F2E9DA" />
              <stop offset="100%" stopColor="#C9BCA7" />
            </>
          ) : (
            <>
              <stop offset="0%" stopColor="#3B3D4C" />
              <stop offset="48%" stopColor="#1A1B23" />
              <stop offset="100%" stopColor="#09090D" />
            </>
          )}
        </linearGradient>
        <linearGradient id={shineId} x1="0%" y1="0%" x2="0%" y2="100%">
          <stop offset="0%" stopColor={isWhite ? '#FFFFFF' : '#94A3B8'} stopOpacity={isWhite ? 0.8 : 0.45} />
          <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0" />
        </linearGradient>
      </defs>

      {/* Subtle 3D ground contact shadow */}
      <ellipse cx="22.5" cy="40.2" rx="13.5" ry="3.2" fill="rgba(0,0,0,0.34)" />

      {kind === 'P' && (
        <g strokeLinejoin="round" strokeLinecap="round">
          <path d="M12.5 39 H32.5 C32.5 34.5 29 31.8 27 29.8 C29.5 27.6 30.2 23.8 26.8 21 C28.8 19.6 29.7 17.2 29.7 14.8 C29.7 10.6 26.5 7.4 22.5 7.4 C18.5 7.4 15.3 10.6 15.3 14.8 C15.3 17.2 16.2 19.6 18.2 21 C14.8 23.8 15.5 27.6 18 29.8 C16 31.8 12.5 34.5 12.5 39 Z" fill={`url(#${gradId})`} stroke={stroke} strokeWidth={strokeW} />
          <ellipse cx="22.5" cy="38.2" rx="10.2" ry="1.8" fill={baseFill} stroke={stroke} strokeWidth={1.1} />
          <ellipse cx="20.4" cy="12.2" rx="2.6" ry="1.8" fill={`url(#${shineId})`} />
        </g>
      )}

      {kind === 'R' && (
        <g strokeLinejoin="round" strokeLinecap="round">
          <path d="M10 39 H35 V35.5 L31.2 32.5 V18 L34.2 15 V9 H29.5 V12.5 H25.2 V9 H19.8 V12.5 H15.5 V9 H10.8 V15 L13.8 18 V32.5 L10 35.5 Z" fill={`url(#${gradId})`} stroke={stroke} strokeWidth={strokeW} />
          <path d="M13.8 18 H31.2 M13.8 32.5 H31.2 M10.6 36 H34.4" stroke={detail} strokeWidth={1.25} fill="none" />
          <rect x="16.5" y="19.2" width="4" height="11.5" rx="2" fill={`url(#${shineId})`} />
        </g>
      )}

      {kind === 'N' && (
        <g strokeLinejoin="round" strokeLinecap="round">
          <path d="M11.5 39 H34.5 C34.5 34.5 31.5 32.5 31.5 28 C31.5 20.5 32.5 12.5 24 8.5 L20.5 6.5 L19.2 10.2 C16 11.2 13 13.8 10.8 18.8 C9.8 21.1 10.2 23.6 12.8 24.1 C15 24.5 16.5 22.8 18 21.8 L19.8 21.2 C18.5 26 14 29.8 11.5 35.5 Z" fill={`url(#${gradId})`} stroke={stroke} strokeWidth={strokeW} />
          <circle cx="17.8" cy="14.5" r="1.45" fill={stroke} />
          <path d="M24.2 10.8 C29.5 14.5 29.8 21.2 29.5 27.8" stroke={detail} strokeWidth={1.3} fill="none" />
          <path d="M12.2 36.2 H33.8" stroke={detail} strokeWidth={1.25} fill="none" />
        </g>
      )}

      {kind === 'B' && (
        <g strokeLinejoin="round" strokeLinecap="round">
          <circle cx="22.5" cy="7.4" r="2.6" fill={`url(#${gradId})`} stroke={stroke} strokeWidth={strokeW} />
          <path d="M11.8 39 H33.2 L32.2 35.4 C29 33.4 27 31 26.8 28.5 C30 24.5 31 19 27.2 13.8 C25.8 11.9 24.2 10.4 22.5 9.6 C20.8 10.4 19.2 11.9 17.8 13.8 C14 19 15 24.5 18.2 28.5 C18 31 16 33.4 12.8 35.4 Z" fill={`url(#${gradId})`} stroke={stroke} strokeWidth={strokeW} />
          <path d="M19.5 18.5 L25.5 24.5 M22.5 16.5 V26" stroke={detail} strokeWidth={1.45} fill="none" />
          <path d="M15.8 31 H29.2 M13 35.8 H32" stroke={detail} strokeWidth={1.2} fill="none" />
          <ellipse cx="19.6" cy="16.5" rx="2.1" ry="3.8" transform="rotate(-18 19.6 16.5)" fill={`url(#${shineId})`} />
        </g>
      )}

      {kind === 'Q' && (
        <g strokeLinejoin="round" strokeLinecap="round">
          <path d="M10 39 H35 L33.2 34 C32 30.8 31 28.8 30.8 26.8 L35.5 14 L27.8 22.2 L22.5 11.2 L17.2 22.2 L9.5 14 L14.2 26.8 C14 28.8 13 30.8 11.8 34 Z" fill={`url(#${gradId})`} stroke={stroke} strokeWidth={strokeW} />
          <circle cx="8.6" cy="12.2" r="2.2" fill={`url(#${gradId})`} stroke={stroke} strokeWidth={1.4} />
          <circle cx="22.5" cy="8.4" r="2.5" fill={`url(#${gradId})`} stroke={stroke} strokeWidth={1.4} />
          <circle cx="36.4" cy="12.2" r="2.2" fill={`url(#${gradId})`} stroke={stroke} strokeWidth={1.4} />
          <path d="M13.5 31.2 C18 29.4 27 29.4 31.5 31.2 M11.8 35.2 C17.2 33.4 27.8 33.4 33.2 35.2" stroke={detail} strokeWidth={1.25} fill="none" />
          <ellipse cx="19.5" cy="24.5" rx="2.2" ry="4.2" fill={`url(#${shineId})`} />
        </g>
      )}

      {kind === 'K' && (
        <g strokeLinejoin="round" strokeLinecap="round">
          <path d="M22.5 4.2 V10.8 M19.2 7.2 H25.8" stroke={stroke} strokeWidth={2.5} />
          <path d="M10.5 39 H34.5 L33 34 C32.2 31.5 31.5 29.5 31.5 27.8 C35.5 24 37.5 17 33 13 C29.5 10 25 12 22.5 16.5 C20 12 15.5 10 12 13 C7.5 17 9.5 24 13.5 27.8 C13.5 29.5 12.8 31.5 12 34 Z" fill={`url(#${gradId})`} stroke={stroke} strokeWidth={strokeW} />
          <path d="M13.5 27.8 C18 25.8 27 25.8 31.5 27.8 M12.2 34.4 C17.5 32.5 27.5 32.5 32.8 34.4" stroke={detail} strokeWidth={1.3} fill="none" />
          <path d="M22.5 16.5 V26" stroke={detail} strokeWidth={1.35} fill="none" />
          <ellipse cx="16" cy="18.2" rx="2.4" ry="3.8" transform="rotate(-15 16 18.2)" fill={`url(#${shineId})`} />
        </g>
      )}
    </svg>
  );
}
