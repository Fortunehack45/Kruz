import React, { useEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { Check, ChevronDown, MapPin, Search, X } from 'lucide-react';
import {
  CAMPUS_CATEGORIES,
  campusMonoColor,
  campusMonogram,
  countNigerianCampuses,
  filterNigerianCampuses,
  findCampusByCode,
  INSTITUTION_TYPES,
  type CampusCategoryFilter,
  type InstitutionTypeFilter,
  type WebsiteCampusInfo,
} from '../utils/campusFilter';

function CampusLogoBadge({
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

  useEffect(() => {
    setStage('direct');
  }, [logoUrl, code]);

  const proxyUrl = code && code !== 'ALL' ? `https://kruz-production.up.railway.app/v1/campus-logo/${encodeURIComponent(code.toUpperCase())}` : '';
  const activeSrc = stage === 'direct' ? (logoUrl || '').trim() : stage === 'proxy' ? proxyUrl : '';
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
        border: hasLogo ? '1px solid rgba(12,12,14,0.1)' : 'none',
        color: '#FFFFFF',
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        fontSize: Math.max(10, Math.round(size * 0.34)),
        fontWeight: 800,
        overflow: 'hidden',
        flexShrink: 0,
      }}
    >
      {hasLogo ? (
        <img
          src={activeSrc}
          alt=""
          loading="lazy"
          referrerPolicy="no-referrer"
          onError={() => setStage((s) => (s === 'direct' && proxyUrl ? 'proxy' : 'failed'))}
          style={{ width: '100%', height: '100%', objectFit: 'contain', padding: size >= 32 ? 3 : 2 }}
        />
      ) : (
        mono
      )}
    </span>
  );
}

export function WaitlistCampusPicker({
  value,
  onChange,
}: {
  value: string;
  onChange: (code: string) => void;
}) {
  const [open, setOpen] = useState(false);
  const [campuses, setCampuses] = useState<WebsiteCampusInfo[]>([]);
  const [loading, setLoading] = useState(false);
  const [query, setQuery] = useState('');
  const [instType, setInstType] = useState<InstitutionTypeFilter>('All');
  const [category, setCategory] = useState<CampusCategoryFilter>('All');
  const searchInputRef = useRef<HTMLInputElement>(null);

  const ensureLoaded = () => {
    if (campuses.length > 0 || loading) return;
    setLoading(true);
    void import('../data/nigerianUniversities')
      .then((mod) => {
        setCampuses(mod.NIGERIAN_UNIVERSITIES);
      })
      .finally(() => {
        setLoading(false);
      });
  };

  useEffect(() => {
    if (value && value !== 'ALL' && value !== 'OTHER') {
      ensureLoaded();
    }
  }, [value]);

  useEffect(() => {
    if (!open) return;
    ensureLoaded();
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false);
    };
    document.addEventListener('keydown', onKey);

    const isDesktop = typeof window !== 'undefined' && window.innerWidth >= 640;
    const focusTimer = isDesktop
      ? window.setTimeout(() => searchInputRef.current?.focus(), 40)
      : undefined;

    return () => {
      document.body.style.overflow = prevOverflow;
      document.removeEventListener('keydown', onKey);
      if (focusTimer !== undefined) window.clearTimeout(focusTimer);
    };
  }, [open]);

  const typeCounts = useMemo(() => countNigerianCampuses(campuses), [campuses]);

  const filtered = useMemo(
    () => filterNigerianCampuses(campuses, { query, instType, category }),
    [campuses, query, instType, category],
  );

  const selectedCampus = useMemo(
    () => findCampusByCode(campuses, value),
    [campuses, value],
  );

  const upperValue = (value || 'ALL').toUpperCase();
  const triggerLabel =
    upperValue === 'ALL'
      ? 'Any campus'
      : upperValue === 'OTHER'
        ? 'Other / Outside Nigeria'
        : selectedCampus?.code || upperValue;

  const showTriggerBadge = upperValue !== 'ALL' && upperValue !== 'OTHER';

  const handleSelect = (code: string) => {
    onChange(code);
    setOpen(false);
  };

  return (
    <>
      <button
        type="button"
        aria-label="Select campus"
        aria-haspopup="dialog"
        aria-expanded={open}
        onClick={() => {
          ensureLoaded();
          setOpen(true);
        }}
        className="w-full h-12 sm:h-[52px] px-4 rounded-full bg-[#F4F4F5] hover:bg-[#EBEBED] border border-transparent focus:border-[#0C0C0E] focus:bg-white text-[#0C0C0E] text-[14px] font-bold flex items-center justify-between gap-2 transition-colors cursor-pointer outline-none"
      >
        <span className="flex items-center gap-2 min-w-0">
          {showTriggerBadge && (
            <CampusLogoBadge
              code={upperValue}
              name={selectedCampus?.fullName || upperValue}
              logoUrl={selectedCampus?.logoUrl}
              size={24}
            />
          )}
          <span className="truncate">{triggerLabel}</span>
        </span>
        <ChevronDown
          className={`w-4 h-4 text-[#0C0C0E]/55 shrink-0 transition-transform ${
            open ? 'rotate-180' : ''
          }`}
        />
      </button>

      {open &&
        typeof document !== 'undefined' &&
        createPortal(
          <div
            role="dialog"
            aria-modal="true"
            aria-label="Select campus"
            onClick={() => setOpen(false)}
            className="fixed inset-0 z-[80] bg-[#0C0C0E]/55 backdrop-blur-[2px] flex items-end sm:items-center justify-center sm:p-4"
          >
            <div
              onClick={(e) => e.stopPropagation()}
              className="w-full sm:max-w-[540px] max-h-[86vh] sm:max-h-[82vh] bg-white text-[#0C0C0E] rounded-t-[28px] sm:rounded-[28px] shadow-2xl border border-[#0C0C0E]/10 flex flex-col overflow-hidden"
            >
              {/* Mobile drag indicator */}
              <div className="sm:hidden pt-2.5 flex justify-center">
                <div className="w-10 h-1 rounded-full bg-[#0C0C0E]/15" />
              </div>

              {/* Header */}
              <div className="px-5 pt-4 pb-3 flex items-center justify-between gap-3">
                <div className="flex items-center gap-2 min-w-0">
                  <MapPin className="w-4 h-4 text-[#FF5A36] shrink-0" />
                  <h3 className="text-[16px] font-extrabold tracking-tight text-[#0C0C0E] truncate">
                    Select campus
                  </h3>
                  {typeCounts.All > 0 && (
                    <span className="text-[11.5px] font-bold text-[#0C0C0E]/60 bg-[#F4F4F5] rounded-full px-2.5 py-0.5 tabular-nums shrink-0">
                      {typeCounts.All}
                    </span>
                  )}
                </div>
                <button
                  type="button"
                  onClick={() => setOpen(false)}
                  aria-label="Close campus picker"
                  className="w-8 h-8 rounded-full bg-[#F4F4F5] hover:bg-[#E4E4E7] flex items-center justify-center text-[#0C0C0E]/75 transition-colors cursor-pointer shrink-0"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>

              {/* Search + filter chips */}
              <div className="px-5 pb-3 space-y-2.5 border-b border-[#0C0C0E]/8">
                <div className="h-11 px-4 rounded-full bg-[#F4F4F5] focus-within:bg-white focus-within:ring-2 focus-within:ring-[#0C0C0E] flex items-center gap-2.5 transition-all">
                  <Search className="w-4 h-4 text-[#0C0C0E]/45 shrink-0" />
                  <input
                    ref={searchInputRef}
                    type="text"
                    value={query}
                    onChange={(e) => setQuery(e.target.value)}
                    placeholder="Search university, polytechnic, acronym, or state..."
                    aria-label="Search Nigerian institutions"
                    className="flex-1 min-w-0 bg-transparent text-[14px] font-medium text-[#0C0C0E] placeholder:text-[#0C0C0E]/40 outline-none"
                  />
                  {query && (
                    <button
                      type="button"
                      onClick={() => setQuery('')}
                      aria-label="Clear search"
                      className="text-[#0C0C0E]/45 hover:text-[#0C0C0E] cursor-pointer shrink-0"
                    >
                      <X className="w-4 h-4" />
                    </button>
                  )}
                </div>

                {/* Institution type pills */}
                <div className="flex gap-1.5 overflow-x-auto [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
                  {INSTITUTION_TYPES.map((t) => {
                    const active = instType === t;
                    const count = typeCounts[t];
                    const label =
                      t === 'All'
                        ? `All${count ? ` (${count})` : ''}`
                        : t === 'University'
                          ? `Universities${count ? ` (${count})` : ''}`
                          : t === 'Polytechnic'
                            ? `Polytechnics${count ? ` (${count})` : ''}`
                            : `Colleges${count ? ` (${count})` : ''}`;
                    return (
                      <button
                        key={t}
                        type="button"
                        onClick={() => setInstType(t)}
                        className={`shrink-0 whitespace-nowrap rounded-full px-3 py-1.5 text-[11.5px] font-bold transition-colors cursor-pointer ${
                          active
                            ? 'bg-[#0C0C0E] text-white'
                            : 'bg-[#F4F4F5] text-[#0C0C0E]/75 hover:bg-[#E4E4E7]'
                        }`}
                      >
                        {label}
                      </button>
                    );
                  })}
                </div>

                {/* Category pills */}
                <div className="flex gap-1.5 overflow-x-auto [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
                  {CAMPUS_CATEGORIES.map((cat) => {
                    const active = category === cat;
                    return (
                      <button
                        key={cat}
                        type="button"
                        onClick={() => setCategory(cat)}
                        className={`shrink-0 whitespace-nowrap rounded-full px-3 py-1 text-[11.5px] transition-colors cursor-pointer ${
                          active
                            ? 'bg-[#FF5A36]/15 text-[#E04320] font-bold'
                            : 'bg-[#F4F4F5] text-[#0C0C0E]/60 font-semibold hover:bg-[#E4E4E7]'
                        }`}
                      >
                        {cat === 'All' ? 'Any type' : cat}
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* Scrollable results list */}
              <div className="overflow-y-auto flex-1 divide-y divide-[#0C0C0E]/8">
                {loading && campuses.length === 0 ? (
                  <div className="py-12 text-center text-[13.5px] font-medium text-[#0C0C0E]/55">
                    Loading Nigerian campuses...
                  </div>
                ) : (
                  filtered.map((c) => {
                    const isSelected = upperValue === c.code.toUpperCase();
                    const isSpecial = c.code.toUpperCase() === 'ALL' || c.code.toUpperCase() === 'OTHER';
                    return (
                      <button
                        key={c.code}
                        type="button"
                        onClick={() => handleSelect(c.code.toUpperCase())}
                        className={`w-full px-5 py-3 text-left flex items-center gap-3 transition-colors cursor-pointer ${
                          isSelected ? 'bg-[#FF5A36]/8' : 'hover:bg-[#F4F4F5]/75'
                        }`}
                      >
                        <CampusLogoBadge
                          code={c.code}
                          name={c.fullName}
                          logoUrl={c.logoUrl}
                          size={38}
                        />
                        <div className="flex-1 min-w-0">
                          <div className="flex items-center gap-1.5 flex-wrap">
                            <span className="text-[14px] font-extrabold text-[#0C0C0E]">
                              {c.code === 'ALL' ? 'Any campus' : c.code === 'OTHER' ? 'Other' : c.code}
                            </span>
                            {c.category && c.category !== 'All' && c.category !== 'Other' && (
                              <span
                                className={`text-[10px] font-bold rounded-full px-2 py-0.5 ${
                                  c.category === 'Private'
                                    ? 'bg-[#FF5A36]/12 text-[#E04320]'
                                    : 'bg-[#F4F4F5] text-[#0C0C0E]/60'
                                }`}
                              >
                                {c.category}
                              </span>
                            )}
                            {c.institutionType &&
                              c.institutionType !== 'All' &&
                              c.institutionType !== 'Other' &&
                              c.institutionType !== 'University' && (
                                <span className="text-[10px] font-semibold text-[#0C0C0E]/45">
                                  {c.institutionType}
                                </span>
                              )}
                          </div>
                          <div className="text-[12.5px] text-[#0C0C0E]/60 truncate mt-0.5">
                            {isSpecial ? c.fullName : `${c.fullName} · ${c.city}`}
                          </div>
                        </div>
                        {isSelected && <Check className="w-4 h-4 text-[#FF5A36] shrink-0 stroke-[2.6]" />}
                      </button>
                    );
                  })
                )}

                {!loading && campuses.length > 0 && filtered.length === 0 && (
                  <div className="py-10 px-6 text-center space-y-3">
                    <p className="text-[13.5px] font-medium text-[#0C0C0E]/60">
                      No institutions match &ldquo;{query}&rdquo;.
                    </p>
                    <button
                      type="button"
                      onClick={() => handleSelect('OTHER')}
                      className="rounded-full bg-[#F4F4F5] hover:bg-[#0C0C0E] hover:text-white text-[#0C0C0E] px-4 py-2 text-[13px] font-bold transition-colors cursor-pointer"
                    >
                      Use &ldquo;Other / Outside Nigeria&rdquo;
                    </button>
                  </div>
                )}
              </div>
            </div>
          </div>,
          document.body,
        )}
    </>
  );
}
