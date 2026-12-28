import { useId } from 'react';
import { CaretRight } from '@phosphor-icons/react';
import type { ProfileAchievementsSummary } from '../types';

export interface RimPalette {
  stops: [string, string, string, string, string];
  label: string;
  accent: string;
}

export const RIM_PALETTES: Record<string, RimPalette> = {
  locked: { stops: ['#2B2F38', '#434956', '#21252C', '#383E4A', '#1B1E24'], label: 'Locked', accent: '#64748B' },
  steel: { stops: ['#6B7280', '#D1D5DB', '#4B5563', '#9CA3AF', '#374151'], label: 'Steel', accent: '#94A3B8' },
  bronze: { stops: ['#8C5A32', '#E2B487', '#633C1D', '#C9925F', '#4A2C14'], label: 'Bronze', accent: '#D49A6A' },
  silver: { stops: ['#8A94A6', '#F1F5F9', '#64748B', '#CBD5E1', '#475569'], label: 'Silver', accent: '#CBD5E1' },
  gold: { stops: ['#B57E1A', '#FCE493', '#8C5B0B', '#F0C04E', '#6B4306'], label: 'Gold', accent: '#F2C14E' },
  obsidian: { stops: ['#181B22', '#475569', '#0B0D12', '#FF6A2B', '#14171D'], label: 'Obsidian', accent: '#FF6A2B' },
};

function renderUnifiedEmblem(emblemKey: string, stroke: string) {
  const k = emblemKey.toLowerCase();
  const s = { fill: 'none', stroke, strokeWidth: 4.4, strokeLinecap: 'round' as const, strokeLinejoin: 'round' as const };
  switch (k) {
    case 'flame':
      return <path {...s} d="M60 36c6 9 14 15 14 26a14 14 0 0 1-28 0c0-6 3-11 6-14 0 5 3 7 6 7-1-7 0-13 2-19z" fill={stroke} fillOpacity={0.22} />;
    case 'spark':
    case 'star':
      return <path {...s} d="M60 34l6.5 14.5L81 55l-14.5 6.5L60 76l-6.5-14.5L39 55l14.5-6.5L60 34z" fill={stroke} fillOpacity={0.22} />;
    case 'crown':
      return <path {...s} d="M38 69l3-24 12 10 7-15 7 15 12-10 3 24H38zM40 75h40" fill={stroke} fillOpacity={0.22} />;
    case 'pen':
      return <path {...s} d="M44 74l6-2 22-22a4 4 0 0 0-6-6L44 66l-2 8zm18-26l6 6M39 79h42" />;
    case 'chat':
      return <path {...s} d="M40 42h40a4 4 0 0 1 4 4v20a4 4 0 0 1-4 4H54l-10 8v-8h-4a4 4 0 0 1-4-4V46a4 4 0 0 1 4-4z" />;
    case 'users':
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
          <rect {...s} x="52" y="34" width="16" height="28" rx="8" fill={stroke} fillOpacity={0.2} />
          <path {...s} d="M43 56a17 17 0 0 0 34 0M60 73v9M51 82h18" />
        </>
      );
    case 'bolt':
    case 'rocket':
      return <path {...s} d="M64 33L42 62h15l-4 22 25-31H62l2-20z" fill={stroke} fillOpacity={0.25} />;
    case 'heart':
      return <path {...s} d="M60 78S38 64 38 49a11 11 0 0 1 22-3 11 11 0 0 1 22 3c0 15-22 29-22 29z" fill={stroke} fillOpacity={0.22} />;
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
      return (
        <>
          <path {...s} d="M60 33l20 8v15c0 13-9 21-20 26-11-5-20-13-20-26V41l20-8z" fill={stroke} fillOpacity={0.2} />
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
          <polygon points="60,44 66,58 60,72 54,58" fill={stroke} fillOpacity={0.85} />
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
          <path {...s} d="M44 74V42M76 42L44 58l32 16" />
          <circle cx="77" cy="40" r="4" fill={stroke} />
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
  ringBg = 'var(--bg-canvas)',
}: AchievementMedalProps) {
  const uid = useId().replace(/[^a-zA-Z0-9_-]/g, '');
  const pal = unlocked ? (RIM_PALETTES[rim] || RIM_PALETTES.steel) : RIM_PALETTES.locked;
  const faceTop = unlocked ? enamelTop : '#242830';
  const faceBot = unlocked ? enamelBottom : '#14171D';
  const emblemStroke = unlocked ? '#FFFFFF' : '#64748B';

  return (
    <div style={{ position: 'relative', width: size, height: size, flexShrink: 0, display: 'inline-flex' }}>
      <svg width={size} height={size} viewBox="0 0 120 120" style={{ display: 'block', overflow: 'visible' }}>
        <defs>
          <linearGradient id={`rim-${uid}`} x1="15%" y1="5%" x2="85%" y2="95%">
            <stop offset="0%" stopColor={pal.stops[0]} />
            <stop offset="28%" stopColor={pal.stops[1]} />
            <stop offset="52%" stopColor={pal.stops[2]} />
            <stop offset="76%" stopColor={pal.stops[3]} />
            <stop offset="100%" stopColor={pal.stops[4]} />
          </linearGradient>
          <radialGradient id={`face-${uid}`} cx="50%" cy="34%" r="72%">
            <stop offset="0%" stopColor={faceTop} />
            <stop offset="100%" stopColor={faceBot} />
          </radialGradient>
          <linearGradient id={`sheen-${uid}`} x1="0%" y1="0%" x2="0%" y2="100%">
            <stop offset="0%" stopColor="#FFFFFF" stopOpacity={unlocked ? 0.24 : 0.08} />
            <stop offset="100%" stopColor="#FFFFFF" stopOpacity={0} />
          </linearGradient>
        </defs>

        <circle cx="60" cy="60" r="56" fill={`url(#rim-${uid})`} />
        <circle cx="60" cy="60" r="49.5" fill="rgba(10,12,16,0.58)" />
        <circle cx="60" cy="60" r="45.8" fill={`url(#face-${uid})`} />
        <circle
          cx="60"
          cy="60"
          r="41.2"
          fill="none"
          stroke={unlocked ? 'rgba(255,255,255,0.28)' : 'rgba(255,255,255,0.08)'}
          strokeWidth={1.1}
          strokeDasharray="2.2 4.6"
        />
        <ellipse cx="60" cy="39" rx="34" ry="18" fill={`url(#sheen-${uid})`} />
        <g opacity={unlocked ? 1 : 0.48}>{renderUnifiedEmblem(emblemKey, emblemStroke)}</g>
      </svg>

      {tierLabel && unlocked && size >= 34 && (
        <span
          style={{
            position: 'absolute',
            right: -2,
            bottom: -1,
            padding: '1px 5px',
            borderRadius: 999,
            fontSize: Math.max(9, Math.round(size * 0.17)),
            fontWeight: 800,
            lineHeight: 1.25,
            background: '#111318',
            color: '#FFFFFF',
            border: `2px solid ${ringBg}`,
            letterSpacing: '-0.02em',
          }}
        >
          {tierLabel}
        </span>
      )}
    </div>
  );
}

export function AchievementMedalBack({
  name,
  earnedDate,
  rim,
  size = 164,
}: {
  name: string;
  earnedDate: string;
  rim: string;
  size?: number;
}) {
  const uid = useId().replace(/[^a-zA-Z0-9_-]/g, '');
  const pal = RIM_PALETTES[rim] || RIM_PALETTES.steel;
  return (
    <svg width={size} height={size} viewBox="0 0 120 120" style={{ display: 'block' }}>
      <defs>
        <linearGradient id={`back-rim-${uid}`} x1="15%" y1="5%" x2="85%" y2="95%">
          <stop offset="0%" stopColor={pal.stops[0]} />
          <stop offset="28%" stopColor={pal.stops[1]} />
          <stop offset="52%" stopColor={pal.stops[2]} />
          <stop offset="76%" stopColor={pal.stops[3]} />
          <stop offset="100%" stopColor={pal.stops[4]} />
        </linearGradient>
      </defs>
      <circle cx="60" cy="60" r="56" fill={`url(#back-rim-${uid})`} />
      <circle cx="60" cy="60" r="49" fill="#111318" />
      <circle cx="60" cy="60" r="44" fill="none" stroke="rgba(255,255,255,0.16)" strokeWidth={1.1} strokeDasharray="2 4" />
      <text x="60" y="42" textAnchor="middle" fill={pal.accent} fontSize="7.5" fontWeight="800" letterSpacing="2">
        KRUZ
      </text>
      <text x="60" y="61" textAnchor="middle" fill="#FFFFFF" fontSize="9.2" fontWeight="800">
        {name.length > 16 ? `${name.slice(0, 15)}…` : name}
      </text>
      <text x="60" y="77" textAnchor="middle" fill="rgba(255,255,255,0.62)" fontSize="7.6" fontWeight="600">
        {earnedDate || 'Locked'}
      </text>
    </svg>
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
