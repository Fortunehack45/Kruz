import { useId } from 'react';
import {
  BookmarkSimple,
  ChatCircle,
  ChatCircleDots,
  Export,
  Heart,
  House,
  PaperPlaneTilt,
  PlayCircle,
  Repeat,
  ShareFat,
  UsersThree,
  VideoCamera,
} from '@phosphor-icons/react';

interface GlyphProps {
  active?: boolean;
  size?: number;
  color?: string;
}

import { KruzOfficialLogo } from './KruzBrandMotion';

/** Kruz signature official logo + lowercase Inter ExtraBold wordmark with warm coral period. */
export function KruzWordmark() {
  return (
    <span className="kruz-wordmark" aria-label="Kruz" style={{ display: 'inline-flex', alignItems: 'center', gap: 8 }}>
      <KruzOfficialLogo size={24} radius={7} />
      <span>kruz<span className="kruz-wordmark-dot">.</span></span>
    </span>
  );
}

export function HomeGlyph({ active = false, size = 24 }: GlyphProps) {
  return <House size={size} weight={active ? 'fill' : 'regular'} aria-hidden="true" />;
}

export function SquadsGlyph({ active = false, size = 24 }: GlyphProps) {
  return <UsersThree size={size} weight={active ? 'fill' : 'regular'} aria-hidden="true" />;
}

export function VibeGlyph({ active = false, size = 24 }: GlyphProps) {
  return <VideoCamera size={size} weight={active ? 'fill' : 'regular'} aria-hidden="true" />;
}

export function ReelsGlyph({ active = false, size = 24 }: GlyphProps) {
  return <PlayCircle size={size} weight={active ? 'fill' : 'regular'} aria-hidden="true" />;
}

export function ChatGlyph({ active = false, size = 24 }: GlyphProps) {
  return <ChatCircle size={size} weight={active ? 'fill' : 'regular'} aria-hidden="true" />;
}

export function HeartGlyph({ active = false, size = 20, color }: GlyphProps) {
  return (
    <Heart
      size={size}
      weight={active ? 'fill' : 'regular'}
      color={active ? color || '#FF2D55' : color}
      aria-hidden="true"
    />
  );
}

export function ReplyGlyph({ size = 20, color }: GlyphProps) {
  return <ChatCircle size={size} weight="regular" color={color} aria-hidden="true" />;
}

export function CommentFillGlyph({ size = 26, color = '#FFFFFF' }: GlyphProps) {
  return <ChatCircleDots size={size} weight="fill" color={color} aria-hidden="true" />;
}

export function RepostGlyph({ active = false, size = 20, color }: GlyphProps) {
  return (
    <Repeat
      size={size}
      weight={active ? 'bold' : 'regular'}
      color={color}
      aria-hidden="true"
    />
  );
}

export function ShareGlyph({ size = 19, color }: GlyphProps) {
  return <PaperPlaneTilt size={size} weight="regular" color={color} aria-hidden="true" />;
}

export function ShareUpGlyph({ size = 17, color }: GlyphProps) {
  return <Export size={size} weight="regular" color={color} aria-hidden="true" />;
}

/** Crisp minimal X-style 3-bar analytics/views glyph (no heavy boxed baseline). */
export function ViewsGlyph({ size = 17, color }: GlyphProps) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      aria-hidden="true"
      style={{ display: 'block', flexShrink: 0, color }}
    >
      <path d="M6.5 19V11" stroke="currentColor" strokeWidth="2.1" strokeLinecap="round" />
      <path d="M12 19V5" stroke="currentColor" strokeWidth="2.1" strokeLinecap="round" />
      <path d="M17.5 19V14" stroke="currentColor" strokeWidth="2.1" strokeLinecap="round" />
    </svg>
  );
}

export function ShareFatFillGlyph({ size = 25, color = '#FFFFFF' }: GlyphProps) {
  return <ShareFat size={size} weight="fill" color={color} aria-hidden="true" />;
}

export function BookmarkGlyph({ active = false, size = 19 }: GlyphProps) {
  return (
    <BookmarkSimple
      size={size}
      weight={active ? 'fill' : 'regular'}
      aria-hidden="true"
    />
  );
}

/** Smooth curved-tip rounded fat upvote / downvote arrow — 1:1 with Android KruzVoteArrow. */
export function VoteUpGlyph({ active = false, size = 18 }: GlyphProps) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" aria-hidden="true" style={{ display: 'block' }}>
      <path
        d="M10.6 4.2 Q12 2.5 13.4 4.2 L19.6 11.3 Q20.6 12.5 19.0 12.5 L16.1 12.5 Q15.2 12.5 15.2 13.4 L15.2 18.6 Q15.2 20.5 13.3 20.5 L10.7 20.5 Q8.8 20.5 8.8 18.6 L8.8 13.4 Q8.8 12.5 7.9 12.5 L5.0 12.5 Q3.4 12.5 4.4 11.3 Z"
        fill={active ? 'currentColor' : 'none'}
        stroke="currentColor"
        strokeWidth="1.9"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
}

export function VoteDownGlyph({ active = false, size = 18 }: GlyphProps) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" aria-hidden="true" style={{ display: 'block', transform: 'rotate(180deg)' }}>
      <path
        d="M10.6 4.2 Q12 2.5 13.4 4.2 L19.6 11.3 Q20.6 12.5 19.0 12.5 L16.1 12.5 Q15.2 12.5 15.2 13.4 L15.2 18.6 Q15.2 20.5 13.3 20.5 L10.7 20.5 Q8.8 20.5 8.8 18.6 L8.8 13.4 Q8.8 12.5 7.9 12.5 L5.0 12.5 Q3.4 12.5 4.4 11.3 Z"
        fill={active ? 'currentColor' : 'none'}
        stroke="currentColor"
        strokeWidth="1.9"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
}

const EXES_SEAL_PATH =
  'M20.396 11c-.018-.646-.215-1.275-.57-1.816-.354-.54-.852-.972-1.438-1.246.223-.607.27-1.264.14-1.897-.131-.634-.437-1.218-.882-1.687-.47-.445-1.053-.75-1.687-.882-.633-.13-1.29-.083-1.897.14-.273-.587-.704-1.086-1.245-1.44S11.647 1.62 11 1.604c-.646.017-1.273.213-1.813.568s-.969.854-1.24 1.44c-.608-.223-1.267-.272-1.902-.14-.635.13-1.22.436-1.69.882-.445.47-.749 1.055-.878 1.688-.13.633-.08 1.29.144 1.896-.587.274-1.087.705-1.443 1.245-.356.54-.555 1.17-.574 1.817.02.647.218 1.276.574 1.817.356.54.856.972 1.443 1.245-.224.606-.274 1.263-.144 1.896.13.634.433 1.218.877 1.688.47.443 1.054.747 1.687.878.633.132 1.29.084 1.897-.136.274.586.705 1.084 1.246 1.439.54.354 1.17.551 1.816.569.647-.016 1.276-.213 1.817-.567s.972-.854 1.245-1.44c.604.239 1.266.296 1.903.164.636-.132 1.22-.447 1.68-.907.46-.46.776-1.044.908-1.681s.075-1.299-.165-1.903c.586-.274 1.084-.705 1.439-1.246.354-.54.551-1.17.569-1.816z';

const EXES_CHECK_PATH = 'M9.662 14.85l-3.429-3.428 1.293-1.302 2.072 2.072 4.4-4.794 1.347 1.246z';

/**
 * Smooth 8-lobe rosette verification seal (22x22) in Kruz theme colors:
 * - 'premium': Kruz Orange (var(--brand)) + white checkmark
 * - 'org': Shining Kruz Orange gradient (NO gold) + Exes animated diagonal flash sweep + twinkling glint + white checkmark
 * - 'gov': Orange-Gray gradient (warm muted Kruz orange blended with official slate gray) + white checkmark
 */
export function VerifiedSeal({
  size = 14,
  variant = 'premium',
}: {
  size?: number;
  variant?: 'premium' | 'org' | 'gov';
}) {
  const uid = useId().replace(/:/g, '');
  const isOrg = variant === 'org';
  const isGov = variant === 'gov';
  const orgGradId = `kz-org-${uid}`;
  const sheenGradId = `kz-org-sheen-${uid}`;
  const flashGradId = `kz-org-flash-${uid}`;
  const govGradId = `kz-gov-${uid}`;
  const clipId = `kz-clip-${uid}`;
  const label = isOrg ? 'Verified Organization' : isGov ? 'Official Campus & SUG' : 'Verified';

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 22 22"
      fill="none"
      aria-label={label}
      style={{ flexShrink: 0, display: 'inline-block', verticalAlign: 'middle' }}
    >
      {(isOrg || isGov) && (
        <defs>
          {isOrg && (
            <>
              <linearGradient id={orgGradId} x1="2.5" y1="2" x2="19.5" y2="20" gradientUnits="userSpaceOnUse">
                <stop offset="0%" stopColor="#FFD1B3" />
                <stop offset="30%" stopColor="#FF7A45" />
                <stop offset="68%" stopColor="#FF4F04" />
                <stop offset="100%" stopColor="#C93300" />
              </linearGradient>
              <linearGradient id={sheenGradId} x1="4" y1="1.5" x2="17" y2="16" gradientUnits="userSpaceOnUse">
                <stop offset="0%" stopColor="#FFFFFF" stopOpacity="0.62" />
                <stop offset="40%" stopColor="#FFE1CE" stopOpacity="0.18" />
                <stop offset="68%" stopColor="#FFFFFF" stopOpacity="0" />
                <stop offset="100%" stopColor="#FFC7A6" stopOpacity="0.28" />
              </linearGradient>
              <linearGradient id={flashGradId} x1="0" y1="0" x2="1" y2="0.35">
                <stop offset="0%" stopColor="#FFFFFF" stopOpacity="0" />
                <stop offset="38%" stopColor="#FFFFFF" stopOpacity="0.28" />
                <stop offset="50%" stopColor="#FFFFFF" stopOpacity="0.96" />
                <stop offset="62%" stopColor="#FFE1CE" stopOpacity="0.38" />
                <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0" />
              </linearGradient>
              <clipPath id={clipId}>
                <path d={EXES_SEAL_PATH} />
              </clipPath>
            </>
          )}
          {isGov && (
            <>
              <linearGradient id={govGradId} x1="0%" y1="0%" x2="100%" y2="100%">
                <stop offset="0%" stopColor="#E89A72" />
                <stop offset="48%" stopColor="#9E8278" />
                <stop offset="100%" stopColor="#6B7280" />
              </linearGradient>
              <clipPath id={clipId}>
                <path d={EXES_SEAL_PATH} />
              </clipPath>
            </>
          )}
        </defs>
      )}
      <path
        d={EXES_SEAL_PATH}
        fill={isOrg ? `url(#${orgGradId})` : isGov ? `url(#${govGradId})` : 'var(--brand)'}
      />
      {isOrg && (
        <g clipPath={`url(#${clipId})`}>
          <polygon points="0,0 13,0 3,15 0,15" fill={`url(#${sheenGradId})`} />
          <polygon points="15,0 20,0 8,22 3,22" fill="#FFFFFF" fillOpacity="0.22" />
          <g>
            <polygon points="-8,0 -1,0 -10,22 -17,22" fill={`url(#${flashGradId})`} />
            <animateTransform attributeName="transform" type="translate" from="0 0" to="38 0" dur="1.9s" repeatCount="indefinite" />
          </g>
          <path d="M6.2 3.8 L6.8 5.4 L8.4 6.0 L6.8 6.6 L6.2 8.2 L5.6 6.6 L4.0 6.0 L5.6 5.4 Z" fill="#FFFFFF">
            <animate attributeName="opacity" values="0.18;1;0.18" dur="1.9s" repeatCount="indefinite" />
          </path>
        </g>
      )}
      {isGov && (
        <g clipPath={`url(#${clipId})`}>
          <polygon points="0,0 12,0 2,16 0,16" fill="#FFFFFF" fillOpacity="0.14" />
        </g>
      )}
      <path d={EXES_CHECK_PATH} fill="#FFFFFF" />
    </svg>
  );
}

function affiliateVisualFor(orgName: string): { img?: string; bg: string; fg: string; mono: string } {
  const key = orgName.trim().toLowerCase();
  const initials = orgName
    .split(' ')
    .map((w) => w[0] || '')
    .join('')
    .slice(0, 2)
    .toUpperCase() || 'KZ';
  return { bg: '#22252E', fg: '#F4F5F7', mono: initials };
}

/** X-style rounded-square mini affiliation badge directly beside VerifiedSeal. */
export function AffiliateBadge({
  orgName,
  size = 14,
  avatarUrl,
  onClick,
}: {
  orgName: string;
  size?: number;
  avatarUrl?: string;
  onClick?: () => void;
}) {
  const v = affiliateVisualFor(orgName);
  const src = avatarUrl || v.img;
  const style = {
    width: size,
    height: size,
    borderRadius: Math.max(3, Math.round(size * 0.25)),
    background: v.bg,
    border: 'none',
    boxShadow: 'inset 0 0 0 0.35px var(--aff-badge-border)',
    color: v.fg,
    display: 'inline-flex',
    alignItems: 'center',
    justifyContent: 'center',
    fontSize: Math.max(7, Math.round(size * 0.44)),
    fontWeight: 800,
    letterSpacing: '-0.03em',
    overflow: 'hidden',
    flexShrink: 0,
    padding: 0,
    cursor: onClick ? 'pointer' : 'inherit',
  } as const;

  if (onClick) {
    return (
      <button
        type="button"
        title={`Affiliated with ${orgName}`}
        aria-label={`Affiliated with ${orgName}`}
        onClick={(e) => {
          e.stopPropagation();
          onClick();
        }}
        style={style}
      >
        {src ? <img src={src} alt={orgName} style={{ width: '100%', height: '100%', objectFit: 'cover' }} /> : v.mono}
      </button>
    );
  }
  return (
    <span title={`Affiliated with ${orgName}`} style={style}>
      {src ? <img src={src} alt={orgName} style={{ width: '100%', height: '100%', objectFit: 'cover' }} /> : v.mono}
    </span>
  );
}

/** Kruz Points (KZ) non-cash in-app coin medallion: minimalist hairline circle + stylized K + coral spark dot. */
export function KzCoinMark({ size = 18 }: { size?: number }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      aria-label="Kruz Points (KZ)"
      style={{ flexShrink: 0, display: 'inline-block' }}
    >
      <circle cx="12" cy="12" r="10.25" fill="#18181D" stroke="rgba(255,255,255,0.22)" strokeWidth="1.5" />
      <path
        d="M8.7 7.2v9.6M8.9 12.1l5.2-4.8M11.1 10.2l3.8 6.6"
        stroke="#FFFFFF"
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <circle cx="16.9" cy="7.6" r="1.7" fill="#FF5A36" />
    </svg>
  );
}
