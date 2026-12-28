import { useId } from 'react';
import { CaretRight } from '@phosphor-icons/react';
import type { ProfileAchievementsSummary } from '../types';
import { KruzLogoMark } from './KruzBrandMotion';

export interface RimPalette {
  stops: [string, string, string, string, string];
  edgeDark: string;
  edgeLight: string;
  label: string;
  accent: string;
}

export const RIM_PALETTES: Record<string, RimPalette> = {
  locked: { stops: ['#434752', '#23262E', '#4F5461', '#181A20', '#343842'], edgeDark: '#15171C', edgeLight: '#5A606E', label: 'Locked', accent: '#64748B' },
  steel: { stops: ['#C2CAD6', '#697282', '#E0E6F0', '#464E5B', '#8E97A8'], edgeDark: '#3D4552', edgeLight: '#E2E8F2', label: 'Common', accent: '#94A3B8' },
  bronze: { stops: ['#F3CA9F', '#9E5B2D', '#FCE0C0', '#623414', '#C8834B'], edgeDark: '#5A2F13', edgeLight: '#F7D5B1', label: 'Bronze', accent: '#D49A6A' },
  silver: { stops: ['#F6F9FC', '#8892A0', '#FFFFFF', '#535C69', '#C9D2DC'], edgeDark: '#47505C', edgeLight: '#FFFFFF', label: 'Silver', accent: '#CBD5E1' },
  gold: { stops: ['#FFF3BC', '#C48617', '#FFF9DC', '#7A4B05', '#E7B644'], edgeDark: '#6D4204', edgeLight: '#FFF1B8', label: 'Gold', accent: '#F2C14E' },
  obsidian: { stops: ['#FFE4A3', '#C87B2C', '#FFF2C8', '#5C360D', '#E5AC4E'], edgeDark: '#4B2B0A', edgeLight: '#FFE9B2', label: 'Legendary', accent: '#F5B82E' },
};

function mixHex(hexA: string, hexB: string, ratioB: number): string {
  const parse = (h: string): [number, number, number] => {
    const c = h.replace('#', '');
    if (c.length !== 6) return [40, 44, 52];
    return [parseInt(c.slice(0, 2), 16), parseInt(c.slice(2, 4), 16), parseInt(c.slice(4, 6), 16)];
  };
  const [ar, ag, ab] = parse(hexA);
  const [br, bg, bb] = parse(hexB);
  const t = Math.max(0, Math.min(1, ratioB));
  const inv = 1 - t;
  const r = Math.round(ar * inv + br * t);
  const g = Math.round(ag * inv + bg * t);
  const b = Math.round(ab * inv + bb * t);
  return `#${r.toString(16).padStart(2, '0')}${g.toString(16).padStart(2, '0')}${b.toString(16).padStart(2, '0')}`;
}

function renderUnifiedEmblem(emblemKey: string, stroke: string) {
  const k = emblemKey.toLowerCase();
  const s = { fill: 'none', stroke, strokeWidth: 4.4, strokeLinecap: 'round' as const, strokeLinejoin: 'round' as const };
  switch (k) {
    case 'og':
      return (
        <g transform="translate(33, 33) scale(0.54)">
          <path
            fill={stroke}
            d="M 44.8 18.8 Q 50 10 55.2 18.8 L 89.2 78.6 Q 94.2 87.3 84.2 87.3 L 15.8 87.3 Q 5.8 87.3 10.8 78.6 Z"
          />
          <rect x="41.6" y="37.2" width="4.2" height="9.2" rx="2.1" fill="#16161A" transform="rotate(23 43.7 41.8)" />
          <rect x="54.2" y="37.2" width="4.2" height="9.2" rx="2.1" fill="#16161A" transform="rotate(-23 56.3 41.8)" />
        </g>
      );
    case 'flame':
    case 'streak':
      return <path {...s} d="M60 36c6 9 14 15 14 26a14 14 0 0 1-28 0c0-6 3-11 6-14 0 5 3 7 6 7-1-7 0-13 2-19z" fill={stroke} fillOpacity={0.28} />;
    case 'spark':
    case 'star':
    case 'viral':
      return <path {...s} d="M60 34l6.5 14.5L81 55l-14.5 6.5L60 76l-6.5-14.5L39 55l14.5-6.5L60 34z" fill={stroke} fillOpacity={0.28} />;
    case 'crown':
      return <path {...s} d="M38 69l3-24 12 10 7-15 7 15 12-10 3 24H38zM40 75h40" fill={stroke} fillOpacity={0.26} />;
    case 'pen':
      return <path {...s} d="M44 74l6-2 22-22a4 4 0 0 0-6-6L44 66l-2 8zm18-26l6 6M39 79h42" />;
    case 'chat':
      return <path {...s} d="M40 42h40a4 4 0 0 1 4 4v20a4 4 0 0 1-4 4H54l-10 8v-8h-4a4 4 0 0 1-4-4V46a4 4 0 0 1 4-4z" />;
    case 'users':
    case 'squad':
    case 'users_plus':
      return (
        <>
          <circle {...s} cx="52" cy="49" r="8" />
          <path {...s} d="M37 74c0-8 7-13 15-13s15 5 15 13M68 44a7 7 0 0 1 0 13M72 62c6 1 11 5 11 12" />
        </>
      );
    case 'camera':
    case 'reel':
      return (
        <>
          <rect {...s} x="36" y="42" width="48" height="34" rx="8" />
          <polygon points="55,51 70,59 55,67" fill={stroke} />
        </>
      );
    case 'mic':
      return (
        <>
          <rect {...s} x="52" y="34" width="16" height="28" rx="8" fill={stroke} fillOpacity={0.24} />
          <path {...s} d="M43 56a17 17 0 0 0 34 0M60 73v9M51 82h18" />
        </>
      );
    case 'bolt':
    case 'rocket':
      return <path {...s} d="M64 33L42 62h15l-4 22 25-31H62l2-20z" fill={stroke} fillOpacity={0.28} />;
    case 'heart':
      return <path {...s} d="M60 78S38 64 38 49a11 11 0 0 1 22-3 11 11 0 0 1 22 3c0 15-22 29-22 29z" fill={stroke} fillOpacity={0.28} />;
    case 'coin':
      return (
        <>
          <circle {...s} cx="60" cy="58" r="19" />
          <path {...s} d="M54 48v20M66 48l-11 10 11 10" />
        </>
      );
    case 'trophy':
      return <path {...s} d="M46 37h28v15a14 14 0 0 1-28 0V37zM46 43h-8a8 8 0 0 0 8 10M74 43h8a8 8 0 0 1-8 10M60 66v10M49 77h22" />;
    case 'shield':
    case 'check':
    case 'verified':
    case 'shield_check':
      return (
        <>
          <path {...s} d="M60 33l20 8v15c0 13-9 21-20 26-11-5-20-13-20-26V41l20-8z" fill={stroke} fillOpacity={0.22} />
          <path {...s} d="M51 58l6 6 13-13" />
        </>
      );
    case 'trend':
    case 'chart':
      return <path {...s} d="M38 71l14-14 9 9 19-22M71 44h9v9" />;
    case 'compass':
    case 'campus':
      return (
        <>
          <circle {...s} cx="60" cy="58" r="20" />
          <polygon points="60,44 66,58 60,72 54,58" fill={stroke} fillOpacity={0.88} />
        </>
      );
    case 'repeat':
      return <path {...s} d="M42 52h34l-8-8M78 66H44l8 8" />;
    case 'globe':
    case 'eye':
      return (
        <>
          <path {...s} d="M34 58s10-16 26-16 26 16 26 16-10 16-26 16-26-16-26-16z" />
          <circle {...s} cx="60" cy="58" r="7" fill={stroke} />
        </>
      );
    default:
      return (
        <>
          <circle {...s} cx="60" cy="48" r="9" fill={stroke} fillOpacity={0.24} />
          <path {...s} d="M42 78c2-12 9-17 18-17s16 5 18 17z" fill={stroke} fillOpacity={0.24} />
        </>
      );
  }
}

export interface AchievementMedalProps {
  emblemKey: string;
  enamelTop: string;
  enamelBottom: string;
  rim: string;
  size?: number;
  unlocked?: boolean;
  tierLabel?: string | null;
  ringBg?: string;
}

export function AchievementMedal({
  emblemKey,
  enamelTop,
  enamelBottom,
  rim,
  size = 52,
  unlocked = true,
  tierLabel,
}: AchievementMedalProps) {
  const uid = useId().replace(/[^a-zA-Z0-9_-]/g, '');
  const pal = unlocked ? (RIM_PALETTES[rim] || RIM_PALETTES.steel) : RIM_PALETTES.locked;
  const faceTop = unlocked ? enamelTop : mixHex('#282B34', enamelTop, 0.14);
  const faceBot = unlocked ? enamelBottom : mixHex('#17191F', enamelBottom, 0.12);
  const emblemStroke = unlocked ? '#FFFFFF' : '#7A8291';

  return (
    <div style={{ position: 'relative', width: size, height: size, flexShrink: 0, display: 'inline-flex' }}>
      <svg
        width={size}
        height={size}
        viewBox="0 0 120 120"
        style={{
          display: 'block',
          overflow: 'visible',
          filter: size >= 40 ? 'drop-shadow(0 4px 7px rgba(0,0,0,0.34))' : undefined,
        }}
      >
        <defs>
          <linearGradient id={`rim-${uid}`} x1="15%" y1="5%" x2="85%" y2="95%">
            <stop offset="0%" stopColor={pal.stops[0]} />
            <stop offset="28%" stopColor={pal.stops[1]} />
            <stop offset="52%" stopColor={pal.stops[2]} />
            <stop offset="76%" stopColor={pal.stops[3]} />
            <stop offset="100%" stopColor={pal.stops[4]} />
          </linearGradient>
          <radialGradient id={`face-${uid}`} cx="40%" cy="30%" r="76%">
            <stop offset="0%" stopColor={faceTop} />
            <stop offset="100%" stopColor={faceBot} />
          </radialGradient>
          <linearGradient id={`bevel-${uid}`} x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stopColor="#FFFFFF" stopOpacity={unlocked ? 0.62 : 0.22} />
            <stop offset="50%" stopColor="#FFFFFF" stopOpacity={0} />
            <stop offset="100%" stopColor="#000000" stopOpacity={0.42} />
          </linearGradient>
          <linearGradient id={`sheen-${uid}`} x1="0%" y1="0%" x2="0%" y2="100%">
            <stop offset="0%" stopColor="#FFFFFF" stopOpacity={unlocked ? 0.28 : 0.08} />
            <stop offset="100%" stopColor="#FFFFFF" stopOpacity={0} />
          </linearGradient>
        </defs>

        <circle cx="60" cy="60" r="56" fill={`url(#rim-${uid})`} />
        <circle cx="60" cy="60" r="55.3" fill="none" stroke="rgba(0,0,0,0.30)" strokeWidth="1.2" />
        <circle cx="60" cy="60" r="49.5" fill="none" stroke={`url(#bevel-${uid})`} strokeWidth="2.1" />
        <circle cx="60" cy="60" r="46" fill={`url(#face-${uid})`} />
        <circle cx="60" cy="60" r="45.8" fill="none" stroke="rgba(0,0,0,0.50)" strokeWidth="2.2" />
        <ellipse cx="60" cy="39" rx="34" ry="17" fill={`url(#sheen-${uid})`} />
        {/* 3D Embossed shadow + foreground emblem */}
        <g transform="translate(1.2, 2.1)" opacity={unlocked ? 0.40 : 0.24}>
          {renderUnifiedEmblem(emblemKey, '#000000')}
        </g>
        <g opacity={unlocked ? 1 : 0.54}>{renderUnifiedEmblem(emblemKey, emblemStroke)}</g>
      </svg>

      {tierLabel && unlocked && size >= 34 && (
        <span
          style={{
            position: 'absolute',
            right: -2,
            bottom: -1,
            padding: '2px 6px',
            borderRadius: 999,
            fontSize: Math.max(9, Math.round(size * 0.16)),
            fontWeight: 800,
            lineHeight: 1.2,
            background: pal.accent,
            color: pal.label === 'Gold' || pal.label === 'Legendary' ? '#1A1303' : '#FFFFFF',
            letterSpacing: '-0.02em',
          }}
        >
          {tierLabel}
        </span>
      )}
    </div>
  );
}

/** Sculpted reverse coin face with the official color-matched Kruz mascot logo & full multi-line title. */
export function AchievementMedalBack({
  name,
  earnedDate,
  rim,
  enamelTop = '#FF4F04',
  enamelBottom = '#B52E10',
  unlocked = true,
  size = 164,
}: {
  name: string;
  earnedDate: string;
  rim: string;
  enamelTop?: string;
  enamelBottom?: string;
  unlocked?: boolean;
  size?: number;
}) {
  const uid = useId().replace(/[^a-zA-Z0-9_-]/g, '');
  const pal = RIM_PALETTES[rim] || RIM_PALETTES.steel;
  const wellTop = mixHex('#1F232C', enamelTop, unlocked ? 0.24 : 0.10);
  const wellBot = mixHex('#0E1015', enamelBottom, unlocked ? 0.18 : 0.08);
  const logoColor = unlocked ? enamelTop : mixHex(enamelTop, '#6B7280', 0.52);
  const stampColor = unlocked ? mixHex(enamelTop, '#FFFFFF', 0.26) : mixHex(enamelTop, '#9CA3AF', 0.45);
  const titleFontSize = name.length <= 12 ? size * 0.060 : name.length <= 18 ? size * 0.054 : size * 0.048;

  return (
    <div style={{ position: 'relative', width: size, height: size, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
      <svg width={size} height={size} viewBox="0 0 120 120" style={{ display: 'block' }}>
        <defs>
          <linearGradient id={`back-rim-${uid}`} x1="15%" y1="5%" x2="85%" y2="95%">
            <stop offset="0%" stopColor={pal.stops[0]} />
            <stop offset="28%" stopColor={pal.stops[1]} />
            <stop offset="52%" stopColor={pal.stops[2]} />
            <stop offset="76%" stopColor={pal.stops[3]} />
            <stop offset="100%" stopColor={pal.stops[4]} />
          </linearGradient>
          <radialGradient id={`back-well-${uid}`} cx="42%" cy="36%" r="72%">
            <stop offset="0%" stopColor={wellTop} />
            <stop offset="100%" stopColor={wellBot} />
          </radialGradient>
        </defs>
        <circle cx="60" cy="60" r="56" fill={`url(#back-rim-${uid})`} />
        <circle cx="60" cy="60" r="46" fill={`url(#back-well-${uid})`} />
        <circle cx="60" cy="60" r="45.8" fill="none" stroke="rgba(0,0,0,0.52)" strokeWidth="2.2" />
        <circle cx="60" cy="60" r="41" fill="none" stroke={pal.edgeLight} strokeOpacity={unlocked ? 0.22 : 0.10} strokeWidth="0.8" />
      </svg>

      {/* Non-overlapping 3-zone reverse plate layout strictly inside inner ring */}
      <div
        style={{
          position: 'absolute',
          width: size * 0.52,
          height: size * 0.53,
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          transform: 'translateY(-1px)',
          pointerEvents: 'none',
        }}
      >
        <div style={{ height: size * 0.20, display: 'flex', alignItems: 'center', justifyContent: 'center', filter: 'drop-shadow(0 2px 3px rgba(0,0,0,0.48))' }}>
          <KruzLogoMark size={Math.round(size * 0.175)} color={logoColor} />
        </div>
        <div
          style={{
            height: size * 0.18,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            width: '100%',
            fontSize: Math.max(8, titleFontSize),
            fontWeight: 800,
            lineHeight: 1.14,
            letterSpacing: '0.02em',
            textTransform: 'uppercase',
            color: '#F4F5F8',
            textAlign: 'center',
            overflow: 'hidden',
            WebkitLineClamp: 2,
            WebkitBoxOrient: 'vertical',
            overflowWrap: 'anywhere',
          }}
        >
          {name}
        </div>
        <div
          style={{
            height: size * 0.15,
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            justifyContent: 'flex-start',
            gap: 1.5,
          }}
        >
          <span
            style={{
              fontSize: Math.max(7, size * 0.047),
              fontWeight: 600,
              textTransform: 'uppercase',
              color: '#B1B6C2',
              whiteSpace: 'nowrap',
            }}
          >
            {earnedDate || 'Locked'}
          </span>
          <span
            style={{
              fontSize: Math.max(6.5, size * 0.044),
              fontWeight: 800,
              letterSpacing: '0.14em',
              color: stampColor,
            }}
          >
            KRUZ
          </span>
        </div>
      </div>
    </div>
  );
}

/** Minimal 36px profile row directly under stats: 4 overlapping 24px medals + count + chevron. */
export function ProfileAchievementsMinimalRow({
  summary,
  onClick,
}: {
  summary: ProfileAchievementsSummary;
  onClick: () => void;
}) {
  const shown = summary.pinned.slice(0, 4);
  return (
    <button
      type="button"
      onClick={onClick}
      aria-label="Open achievements"
      style={{
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'space-between',
        width: '100%',
        minHeight: 36,
        marginTop: 8,
        padding: '4px 2px',
        background: 'transparent',
        border: 'none',
        cursor: 'pointer',
        textAlign: 'left',
      }}
    >
      <span style={{ display: 'inline-flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
        <span style={{ display: 'inline-flex', alignItems: 'center' }}>
          {shown.length > 0 ? (
            shown.map((b, idx) => (
              <span
                key={b.slug}
                style={{
                  display: 'inline-flex',
                  marginLeft: idx === 0 ? 0 : -8,
                  borderRadius: '50%',
                  border: '2px solid var(--bg-canvas)',
                  background: 'var(--bg-canvas)',
                  zIndex: shown.length - idx,
                }}
              >
                <AchievementMedal
                  emblemKey={b.emblemKey}
                  enamelTop={b.enamelTop}
                  enamelBottom={b.enamelBottom}
                  rim={b.rim}
                  size={24}
                  unlocked
                />
              </span>
            ))
          ) : (
            <AchievementMedal
              emblemKey="star"
              enamelTop="#475569"
              enamelBottom="#1E293B"
              rim="locked"
              size={24}
              unlocked={false}
            />
          )}
        </span>
        <span style={{ fontSize: 13, fontWeight: 600, color: 'var(--ink-secondary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
          {summary.unlockedCount === 1 ? '1 achievement' : `${summary.unlockedCount} achievements`}
        </span>
      </span>
      <CaretRight size={14} weight="bold" color="var(--ink-muted)" />
    </button>
  );
}
