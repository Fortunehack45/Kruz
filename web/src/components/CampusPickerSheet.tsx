import { useEffect, useMemo, useState } from 'react';
import { Check, MagnifyingGlass, MapPin, X } from '@phosphor-icons/react';
import type { CampusInfo } from '../types';
import { useDraggableSheet } from './useDraggableSheet';

interface CampusPickerSheetProps {
  campuses?: CampusInfo[];
  activeCampus: string;
  onSelect: (code: string) => void;
  onClose: () => void;
}

const INST_TYPES = ['All', 'University', 'Polytechnic', 'College'] as const;
const CATEGORIES = ['All', 'Federal', 'State', 'Private'] as const;

const MONO_COLORS = ['#FF4F04', '#0F766E', '#0369A1', '#B45309', '#4338CA', '#1D4ED8', '#7C3AED', '#15803D', '#C2410C', '#BE123C', '#334155'];

export function campusMonoColor(code: string): string {
  let h = 0;
  for (let i = 0; i < code.length; i += 1) h = (h * 31 + code.charCodeAt(i)) | 0;
  return MONO_COLORS[Math.abs(h) % MONO_COLORS.length];
}

export function campusMonogram(code: string, name: string): string {
  const clean = code.trim().toUpperCase().replace(/[^A-Z0-9]/g, '');
  if (clean.length >= 2) return clean.slice(0, 2);
  const words = name.trim().split(/\s+/).filter(Boolean);
  return words.length >= 2 ? (words[0][0] + words[1][0]).toUpperCase() : (clean || 'NG').slice(0, 2);
}

/** Rounded-square badge showing a verified school crest/logo with seamless alphabet monogram fallback. */
export function CampusLogoBadge({
  code,
  name,
  logoUrl,
  size = 38,
}: {
  code: string;
  name: string;
  logoUrl?: string;
  size?: number;
}) {
  const [stage, setStage] = useState<'direct' | 'proxy' | 'failed'>('direct');
  useEffect(() => { setStage('direct'); }, [logoUrl, code]);
  const cleanLogo = (logoUrl || '').trim();
  const proxyUrl = cleanLogo && code && code !== 'ALL' ? `https://kruz-production.up.railway.app/v1/campus-logo/${encodeURIComponent(code.toUpperCase())}?v=20270102` : '';
  const activeSrc = stage === 'direct' ? cleanLogo : stage === 'proxy' ? proxyUrl : '';
  const hasLogo = Boolean(activeSrc && stage !== 'failed');
  const mono = campusMonogram(code, name);
  const radius = Math.round(size * 0.28);

  return (
    <span
      style={{
        width: size,
        height: size,
        borderRadius: radius,
        background: hasLogo ? '#FFFFFF' : campusMonoColor(code),
        border: hasLogo ? '1px solid var(--border-hairline)' : 'none',
        color: '#FFFFFF',
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        fontSize: Math.round(size * 0.32),
        fontWeight: 800,
        overflow: 'hidden',
        flexShrink: 0,
      }}
    >
      {hasLogo ? (
        <img
          src={activeSrc}
          alt={name}
          loading="lazy"
          referrerPolicy="no-referrer"
          onError={() => setStage((s) => (s === 'direct' && proxyUrl ? 'proxy' : 'failed'))}
          style={{ width: '100%', height: '100%', objectFit: 'contain', padding: 3 }}
        />
      ) : (
        mono
      )}
    </span>
  );
}

/** Complete searchable Nigerian tertiary institutions directory (Universities, Polytechnics & Colleges of Education). */
export function CampusPickerSheet({ campuses: providedCampuses, activeCampus, onSelect, onClose }: CampusPickerSheetProps) {
  const [loadedCampuses, setLoadedCampuses] = useState<CampusInfo[]>(providedCampuses && providedCampuses.length > 0 ? providedCampuses : []);
  useEffect(() => {
    if (providedCampuses && providedCampuses.length > 0) {
      setLoadedCampuses(providedCampuses);
      return;
    }
    let active = true;
    void import('../data/nigerianUniversities').then((mod) => {
      if (active) setLoadedCampuses(mod.NIGERIAN_UNIVERSITIES);
    });
    return () => { active = false; };
  }, [providedCampuses]);
  const campuses = loadedCampuses;
  const [query, setQuery] = useState('');
  const [instType, setInstType] = useState<(typeof INST_TYPES)[number]>('All');
  const [category, setCategory] = useState<(typeof CATEGORIES)[number]>('All');
  const sheet = useDraggableSheet({ allowExpand: true, defaultHeight: '84%', expandedHeight: '94%', onDismiss: onClose });

  const typeCounts = useMemo(
    () => ({
      All: campuses.filter((c) => c.code.toUpperCase() !== 'ALL').length,
      University: campuses.filter((c) => (c.institutionType || 'University') === 'University' && c.code.toUpperCase() !== 'ALL').length,
      Polytechnic: campuses.filter((c) => c.institutionType === 'Polytechnic').length,
      College: campuses.filter((c) => c.institutionType === 'College').length,
    }),
    [campuses],
  );

  const q = query.trim().toLowerCase();
  const filtered = useMemo(
    () =>
      campuses.filter((c) => {
        if (c.code.toUpperCase() === 'ALL') {
          return instType === 'All' && category === 'All' && !q;
        }
        const tOk = instType === 'All' || (c.institutionType || 'University') === instType;
        const catOk = category === 'All' || c.category === category;
        const qOk =
          !q ||
          c.code.toLowerCase().includes(q) ||
          c.fullName.toLowerCase().includes(q) ||
          c.city.toLowerCase().includes(q) ||
          (c.category || '').toLowerCase().includes(q) ||
          (c.institutionType || '').toLowerCase().includes(q);
        return tOk && catOk && qOk;
      }),
    [campuses, instType, category, q],
  );

  return (
    <div className="sheet-backdrop" style={sheet.backdropStyle} onClick={onClose}>
      <div className="sheet-panel" style={{ ...sheet.panelStyle, display: 'flex', flexDirection: 'column', overflow: 'hidden' }} onClick={(e) => e.stopPropagation()}>
        <div {...sheet.handleProps}>
          <div className="sheet-handle" />
          <div className="sheet-header" style={{ borderBottom: 'none', paddingBottom: 8 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <MapPin size={17} weight="regular" />
              <span className="sheet-title">Switch campus</span>
              <span style={{ fontSize: 11.5, fontWeight: 600, color: 'var(--ink-muted)', background: 'var(--bg-subtle)', borderRadius: 99, padding: '2px 8px' }}>
                {typeCounts.All}
              </span>
            </div>
            <button onClick={onClose} aria-label="Close">
              <X size={18} weight="bold" />
            </button>
          </div>
        </div>

        <div style={{ padding: '0 16px 8px', display: 'flex', flexDirection: 'column', gap: 8 }}>
          <div className="search-pill">
            <MagnifyingGlass size={15} weight="bold" />
            <input
              placeholder="Search school, acronym, or state..."
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
            {query && (
              <button type="button" onClick={() => setQuery('')} aria-label="Clear search">
                <X size={13} weight="bold" />
              </button>
            )}
          </div>
          <div style={{ display: 'flex', gap: 6, overflowX: 'auto', scrollbarWidth: 'none' }}>
            {INST_TYPES.map((t) => {
              const active = instType === t;
              const label =
                t === 'All' ? `All (${typeCounts.All})`
                  : t === 'University' ? `Universities (${typeCounts.University})`
                    : t === 'Polytechnic' ? `Polytechnics (${typeCounts.Polytechnic})`
                      : `Colleges (${typeCounts.College})`;
              return (
                <button
                  key={t}
                  type="button"
                  onClick={() => setInstType(t)}
                  style={{
                    flexShrink: 0,
                    whiteSpace: 'nowrap',
                    borderRadius: 99,
                    padding: '6px 10px',
                    fontSize: 11,
                    fontWeight: active ? 700 : 600,
                    background: active ? 'var(--btn-solid-bg)' : 'var(--bg-subtle)',
                    color: active ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
                  }}
                >
                  {label}
                </button>
              );
            })}
          </div>
          <div style={{ display: 'flex', gap: 6, overflowX: 'auto', scrollbarWidth: 'none' }}>
            {CATEGORIES.map((cat) => {
              const active = category === cat;
              return (
                <button
                  key={cat}
                  type="button"
                  onClick={() => setCategory(cat)}
                  style={{
                    flexShrink: 0,
                    whiteSpace: 'nowrap',
                    borderRadius: 99,
                    padding: '5px 10px',
                    fontSize: 11,
                    fontWeight: active ? 700 : 500,
                    background: active ? 'rgba(255,79,4,0.14)' : 'var(--bg-subtle)',
                    color: active ? '#FF4F04' : 'var(--ink-muted)',
                  }}
                >
                  {cat === 'All' ? 'Any type' : cat}
                </button>
              );
            })}
          </div>
        </div>

        <div className="sheet-body" style={{ padding: '4px 0 12px', gap: 0, flex: 1 }}>
          {filtered.map((c) => {
            const selected = activeCampus === c.code;
            return (
              <button
                key={c.code}
                onClick={() => {
                  onSelect(c.code);
                  onClose();
                }}
                style={{
                  width: '100%',
                  display: 'flex',
                  alignItems: 'center',
                  gap: 12,
                  padding: '10px 16px',
                  textAlign: 'left',
                  borderBottom: '1px solid var(--border-hairline)',
                }}
              >
                <CampusLogoBadge code={c.code} name={c.fullName} logoUrl={c.logoUrl} size={38} />
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <strong style={{ fontSize: 14.5, color: 'var(--ink-primary)' }}>{c.code}</strong>
                    {c.category && c.category !== 'All' && (
                      <span
                        style={{
                          fontSize: 10,
                          fontWeight: 600,
                          borderRadius: 6,
                          padding: '1.5px 6px',
                          background: c.category === 'Private' ? 'rgba(255,79,4,0.12)' : 'var(--bg-subtle)',
                          color: c.category === 'Private' ? 'var(--brand)' : 'var(--ink-secondary)',
                        }}
                      >
                        {c.category}
                      </span>
                    )}
                    {c.institutionType && c.institutionType !== 'All' && c.institutionType !== 'University' && (
                      <span style={{ fontSize: 10, fontWeight: 500, color: 'var(--ink-muted)' }}>
                        {c.institutionType}
                      </span>
                    )}
                  </div>
                  <div style={{ fontSize: 12.5, color: 'var(--ink-secondary)', marginTop: 1, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                    {c.fullName} · {c.city}
                  </div>
                </div>
                {selected && <Check size={17} weight="bold" color="var(--brand)" />}
              </button>
            );
          })}
          {filtered.length === 0 && (
            <div style={{ padding: 28, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 13.5 }}>
              No institutions match "{query}".
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
