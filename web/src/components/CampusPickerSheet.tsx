import { useMemo, useState } from 'react';
import { Check, MagnifyingGlass, MapPin, X } from '@phosphor-icons/react';
import type { CampusInfo } from '../types';
import { useDraggableSheet } from './useDraggableSheet';

interface CampusPickerSheetProps {
  campuses: CampusInfo[];
  activeCampus: string;
  onSelect: (code: string) => void;
  onClose: () => void;
}

const CATEGORIES = ['All', 'Federal', 'State', 'Private'] as const;

/** Complete searchable Nigerian universities directory (Federal, State, and Private) with zero bottom dead space. */
export function CampusPickerSheet({ campuses, activeCampus, onSelect, onClose }: CampusPickerSheetProps) {
  const [query, setQuery] = useState('');
  const [category, setCategory] = useState<(typeof CATEGORIES)[number]>('All');
  const sheet = useDraggableSheet({ allowExpand: true, defaultHeight: '80%', expandedHeight: '94%', onDismiss: onClose });

  const counts = useMemo(
    () => ({
      All: campuses.filter((c) => c.code.toUpperCase() !== 'ALL').length,
      Federal: campuses.filter((c) => c.category === 'Federal').length,
      State: campuses.filter((c) => c.category === 'State').length,
      Private: campuses.filter((c) => c.category === 'Private').length,
    }),
    [campuses],
  );

  const q = query.trim().toLowerCase();
  const filtered = useMemo(
    () =>
      campuses.filter((c) => {
        const catOk = category === 'All' || c.category === category;
        const qOk =
          !q ||
          c.code.toLowerCase().includes(q) ||
          c.fullName.toLowerCase().includes(q) ||
          c.city.toLowerCase().includes(q) ||
          (c.category || '').toLowerCase().includes(q);
        return catOk && qOk;
      }),
    [campuses, category, q],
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
                {counts.All}
              </span>
            </div>
            <button onClick={onClose} aria-label="Close">
              <X size={18} weight="bold" />
            </button>
          </div>
        </div>

        <div style={{ padding: '0 16px 8px', display: 'flex', flexDirection: 'column', gap: 10 }}>
          <div className="search-pill">
            <MagnifyingGlass size={15} weight="bold" />
            <input
              placeholder="Search university, acronym, or state..."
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
                    padding: '6px 10px',
                    fontSize: 11,
                    fontWeight: active ? 700 : 600,
                    background: active ? 'var(--btn-solid-bg)' : 'var(--bg-subtle)',
                    color: active ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
                  }}
                >
                  {cat} ({counts[cat]})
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
                  justifyContent: 'space-between',
                  gap: 12,
                  padding: '12px 18px',
                  textAlign: 'left',
                  borderBottom: '1px solid var(--border-hairline)',
                }}
              >
                <div style={{ minWidth: 0 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <strong style={{ fontSize: 14.5, color: 'var(--ink-primary)' }}>{c.code}</strong>
                    {c.studentsCount && <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{c.studentsCount}</span>}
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
              No universities match "{query}".
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
