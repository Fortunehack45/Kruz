import { useEffect, useMemo, useRef, useState } from 'react';
import { ArrowLeft, ArrowRight, LockSimple } from '@phosphor-icons/react';
import type { AchievementItem } from '../types';
import { formatProfileDayMonthYear } from '../services/kruzApi';
import { AchievementMedal, AchievementMedalBack, RIM_PALETTES } from './AchievementMedal';

const DIFFICULTY_TABS: Array<{ key: string; label: string; sub: string }> = [
  { key: 'all', label: 'All', sub: '' },
  { key: 'starter', label: 'Starter', sub: 'First steps' },
  { key: 'easy', label: 'Easy', sub: 'Everyday campus' },
  { key: 'medium', label: 'Medium', sub: 'Regular momentum' },
  { key: 'hard', label: 'Hard', sub: 'Rare milestones' },
  { key: 'legendary', label: 'Legendary', sub: 'Signature feats' },
];

const EDGE_SLICES_Z = [-5, -3.6, -2.2, -0.8, 0.8, 2.2, 3.6, 5];

export interface AchievementsPageProps {
  handle: string;
  items: AchievementItem[];
  isOwner: boolean;
  initialSlug?: string | null;
  loading?: boolean;
  onTogglePin: (slug: string) => void;
  onShareBadge: (badge: AchievementItem) => void;
  onBack: () => void;
}

export function AchievementsPage({
  handle,
  items,
  isOwner,
  initialSlug,
  loading = false,
  onTogglePin,
  onShareBadge,
  onBack,
}: AchievementsPageProps) {
  const [activeDiff, setActiveDiff] = useState<string>('all');
  const [selectedSlug, setSelectedSlug] = useState<string>(() => {
    if (initialSlug && items.some((i) => i.slug === initialSlug)) return initialSlug;
    return items.find((i) => i.unlocked)?.slug || items[0]?.slug || '';
  });
  const [rotY, setRotY] = useState(0);
  const canonicalRotRef = useRef(0);
  const [tierOverride, setTierOverride] = useState<number | null>(null);
  const dragStartRef = useRef<{ x: number; startRot: number; moved: number } | null>(null);
  const [dragging, setDragging] = useState(false);

  useEffect(() => {
    if (initialSlug && items.some((i) => i.slug === initialSlug)) {
      setSelectedSlug(initialSlug);
    } else if (!selectedSlug && items.length > 0) {
      setSelectedSlug(items.find((i) => i.unlocked)?.slug || items[0].slug);
    }
  }, [initialSlug, items, selectedSlug]);

  const filtered = useMemo(
    () => (activeDiff === 'all' ? items : items.filter((i) => i.difficulty.toLowerCase() === activeDiff)),
    [items, activeDiff],
  );
  const activeIdx = useMemo(() => {
    const idx = filtered.findIndex((i) => i.slug === selectedSlug);
    return idx >= 0 ? idx : 0;
  }, [filtered, selectedSlug]);
  const active = filtered[activeIdx] || items[0] || null;
  const unlockedCount = useMemo(() => items.filter((i) => i.unlocked).length, [items]);

  const setCanonicalAngle = (target: number) => {
    canonicalRotRef.current = target;
    setRotY(target);
  };

  const navigateTo = (target: AchievementItem, dir: number) => {
    if (target.slug === selectedSlug) return;
    setTierOverride(null);
    setSelectedSlug(target.slug);
    const base = Math.round(canonicalRotRef.current / 360) * 360;
    setCanonicalAngle(base + (dir >= 0 ? 360 : -360));
  };

  const handleFlip = () => {
    setCanonicalAngle(canonicalRotRef.current + 180);
  };

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        onBack();
        return;
      }
      if (filtered.length <= 1) return;
      if (e.key === 'ArrowRight') {
        const next = filtered[(activeIdx + 1) % filtered.length];
        if (next) navigateTo(next, 1);
      } else if (e.key === 'ArrowLeft') {
        const prev = filtered[(activeIdx - 1 + filtered.length) % filtered.length];
        if (prev) navigateTo(prev, -1);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  });

  const hasStackedTiers = Boolean(active && active.isStacked && active.tiers.length > 1);
  const defaultTierNum = active
    ? active.unlocked && active.tierLevel > 0
      ? active.tierLevel
      : (active.tiers[0]?.tier ?? null)
    : null;
  const selectedTierNum = hasStackedTiers ? (tierOverride ?? defaultTierNum) : null;
  const displayTierObj =
    active && selectedTierNum != null
      ? active.tiers.find((t) => t.tier === selectedTierNum) || null
      : null;
  const isShownTierUnlocked = active
    ? displayTierObj
      ? active.unlocked && displayTierObj.tier <= active.tierLevel
      : active.unlocked
    : false;
  const displayRim = isShownTierUnlocked ? (displayTierObj?.rim || active?.rim || 'steel') : 'locked';
  const displayRimPal = RIM_PALETTES[displayRim] || RIM_PALETTES.locked;
  const displayTierLabel = isShownTierUnlocked
    ? displayTierObj?.label || (active?.isStacked ? `x${active.tierLevel}` : null)
    : null;
  const earnedDate = active?.unlockedAt ? formatProfileDayMonthYear(active.unlockedAt) : '';

  useEffect(() => {
    setTierOverride(null);
  }, [active?.slug]);

  const grouped = useMemo(() => {
    const sections = DIFFICULTY_TABS.filter((t) => t.key !== 'all');
    return sections
      .map((sec) => ({
        ...sec,
        items: filtered.filter((i) => i.difficulty.toLowerCase() === sec.key),
      }))
      .filter((s) => s.items.length > 0);
  }, [filtered]);

  const finishDrag = (currentRot: number) => {
    dragStartRef.current = null;
    setDragging(false);
    const snapped = Math.round(currentRot / 180) * 180;
    setCanonicalAngle(snapped);
  };

  return (
    <div
      className="achievements-page"
      style={{
        display: 'flex',
        flexDirection: 'column',
        minHeight: '100%',
        background: 'var(--bg-canvas)',
        color: 'var(--ink-primary)',
      }}
    >
      {/* Borderless Matte Header */}
      <div
        style={{
          position: 'sticky',
          top: 0,
          zIndex: 12,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          height: 58,
          padding: '0 16px',
          background: 'var(--bg-canvas)',
          gap: 12,
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: 12, minWidth: 0, flex: 1 }}>
          <button
            type="button"
            onClick={onBack}
            aria-label="Back"
            style={{
              width: 34,
              height: 34,
              borderRadius: '50%',
              background: 'var(--bg-card)',
              color: 'var(--ink-primary)',
              border: 'none',
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
              cursor: 'pointer',
              flexShrink: 0,
            }}
          >
            <ArrowLeft size={18} weight="bold" />
          </button>
          <div style={{ minWidth: 0 }}>
            <div style={{ fontSize: 18, fontWeight: 800, letterSpacing: '-0.02em', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
              Achievements
            </div>
            <div style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
              @{handle.replace(/^@+/, '')} · {unlockedCount} of {items.length} unlocked
            </div>
          </div>
        </div>
        {active && (
          <button
            type="button"
            onClick={handleFlip}
            style={{
              height: 32,
              padding: '0 14px',
              borderRadius: 999,
              background: 'var(--bg-card)',
              color: 'var(--ink-primary)',
              border: 'none',
              fontSize: 12.5,
              fontWeight: 700,
              cursor: 'pointer',
              flexShrink: 0,
            }}
          >
            Flip
          </button>
        )}
      </div>

      {loading && items.length === 0 ? (
        <div style={{ padding: 40, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>
          Loading achievements…
        </div>
      ) : active ? (
        <div style={{ maxWidth: 680, width: '100%', margin: '0 auto', paddingBottom: 40 }}>
          {/* Fixed-Height Hero Inspector Stage (0px vertical shift across all 29 coins) */}
          <div
            style={{
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              padding: '8px 16px 0',
            }}
          >
            {/* Fixed Slot 1: 3D Bullion Coin Stage (196px) */}
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                width: '100%',
                height: 196,
              }}
            >
              <button
                type="button"
                aria-label="Previous achievement"
                onClick={() => {
                  if (filtered.length <= 1) return;
                  const prev = filtered[(activeIdx - 1 + filtered.length) % filtered.length];
                  if (prev) navigateTo(prev, -1);
                }}
                style={{
                  width: 36,
                  height: 36,
                  borderRadius: '50%',
                  background: 'var(--bg-card)',
                  color: 'var(--ink-primary)',
                  border: 'none',
                  display: 'inline-flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  cursor: 'pointer',
                  opacity: filtered.length > 1 ? 1 : 0.35,
                  flexShrink: 0,
                }}
              >
                <ArrowLeft size={16} weight="bold" />
              </button>

              <div
                style={{
                  position: 'relative',
                  perspective: 1100,
                  width: 176,
                  height: 184,
                  cursor: dragging ? 'grabbing' : 'grab',
                  userSelect: 'none',
                  touchAction: 'pan-y',
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  justifyContent: 'center',
                }}
                onPointerDown={(e) => {
                  (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
                  dragStartRef.current = { x: e.clientX, startRot: rotY, moved: 0 };
                  setDragging(true);
                }}
                onPointerMove={(e) => {
                  if (!dragStartRef.current) return;
                  const dx = e.clientX - dragStartRef.current.x;
                  dragStartRef.current.moved = Math.max(dragStartRef.current.moved, Math.abs(dx));
                  setRotY(dragStartRef.current.startRot + dx * 0.9);
                }}
                onPointerUp={() => {
                  if (!dragStartRef.current) return;
                  const moved = dragStartRef.current.moved;
                  if (moved < 6) {
                    dragStartRef.current = null;
                    setDragging(false);
                    handleFlip();
                  } else {
                    finishDrag(rotY);
                  }
                }}
                onPointerCancel={() => {
                  if (!dragStartRef.current) return;
                  finishDrag(rotY);
                }}
              >
                <div
                  style={{
                    position: 'relative',
                    width: 164,
                    height: 164,
                    transformStyle: 'preserve-3d',
                    transform: `rotateY(${rotY}deg)`,
                    transition: dragging ? 'none' : 'transform 520ms cubic-bezier(0.22, 1, 0.36, 1)',
                  }}
                >
                  {/* Extruded 3D milled metallic coin edge stack */}
                  {EDGE_SLICES_Z.map((z) => (
                    <div
                      key={z}
                      style={{
                        position: 'absolute',
                        inset: 4,
                        borderRadius: '50%',
                        background: `repeating-conic-gradient(${displayRimPal.edgeLight} 0deg 4deg, ${displayRimPal.edgeDark} 4deg 8deg)`,
                        transform: `translateZ(${z}px)`,
                        pointerEvents: 'none',
                      }}
                    />
                  ))}
                  {/* Front Hard-Enamel Face */}
                  <div
                    style={{
                      position: 'absolute',
                      inset: 0,
                      backfaceVisibility: 'hidden',
                      transform: 'translateZ(6px)',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                    }}
                  >
                    <AchievementMedal
                      emblemKey={active.emblemKey}
                      enamelTop={active.enamelTop}
                      enamelBottom={active.enamelBottom}
                      rim={displayRim}
                      size={164}
                      unlocked={isShownTierUnlocked}
                      tierLabel={displayTierLabel}
                    />
                  </div>
                  {/* Reverse Color-Matched Kruz Logo Face */}
                  <div
                    style={{
                      position: 'absolute',
                      inset: 0,
                      backfaceVisibility: 'hidden',
                      transform: 'rotateY(180deg) translateZ(6px)',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                    }}
                  >
                    <AchievementMedalBack
                      name={active.name}
                      earnedDate={isShownTierUnlocked ? (earnedDate || 'Unlocked') : 'Locked'}
                      rim={displayRim}
                      enamelTop={active.enamelTop}
                      enamelBottom={active.enamelBottom}
                      unlocked={isShownTierUnlocked}
                      size={164}
                    />
                  </div>
                </div>
                {/* Grounded elliptical studio contact shadow */}
                <div
                  style={{
                    width: `${Math.round(76 + 58 * Math.abs(Math.cos((rotY * Math.PI) / 180)))}px`,
                    height: 12,
                    marginTop: 4,
                    borderRadius: '50%',
                    background: 'radial-gradient(ellipse at center, rgba(0,0,0,0.34) 0%, rgba(0,0,0,0) 72%)',
                    transition: dragging ? 'none' : 'width 520ms cubic-bezier(0.22, 1, 0.36, 1)',
                    pointerEvents: 'none',
                  }}
                />
              </div>

              <button
                type="button"
                aria-label="Next achievement"
                onClick={() => {
                  if (filtered.length <= 1) return;
                  const next = filtered[(activeIdx + 1) % filtered.length];
                  if (next) navigateTo(next, 1);
                }}
                style={{
                  width: 36,
                  height: 36,
                  borderRadius: '50%',
                  background: 'var(--bg-card)',
                  color: 'var(--ink-primary)',
                  border: 'none',
                  display: 'inline-flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  cursor: 'pointer',
                  opacity: filtered.length > 1 ? 1 : 0.35,
                  flexShrink: 0,
                }}
              >
                <ArrowRight size={16} weight="bold" />
              </button>
            </div>

            {/* Fixed Slot 2: Eyebrow + Title + 2-Line Description (104px) */}
            <div
              style={{
                height: 104,
                width: '100%',
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'center',
                gap: 5,
                padding: '0 12px',
              }}
            >
              <div
                style={{
                  height: 22,
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 6,
                  fontSize: 11,
                  fontWeight: 800,
                  letterSpacing: '0.05em',
                  textTransform: 'uppercase',
                  color: isShownTierUnlocked ? displayRimPal.accent : 'var(--ink-muted)',
                }}
              >
                <span>
                  {isShownTierUnlocked
                    ? `${displayRimPal.label}${displayTierLabel ? ` · ${displayTierLabel}` : ''}`
                    : displayTierObj
                      ? `Locked · ${displayTierObj.label}`
                      : active.difficulty}
                </span>
                <span style={{ color: 'var(--ink-muted)' }}>·</span>
                <span style={{ color: 'var(--ink-muted)', textTransform: 'none', letterSpacing: 0, fontWeight: 600 }}>
                  {isShownTierUnlocked
                    ? (earnedDate ? `Earned ${earnedDate}` : 'Unlocked')
                    : displayTierObj
                      ? (isOwner
                          ? `${Math.min(active.progress, displayTierObj.threshold)} / ${displayTierObj.threshold}`
                          : `Need ${displayTierObj.threshold}`)
                      : 'Locked'}
                </span>
              </div>

              <h2
                style={{
                  margin: 0,
                  fontSize: 20,
                  fontWeight: 800,
                  letterSpacing: '-0.03em',
                  textAlign: 'center',
                  maxWidth: '100%',
                  overflow: 'hidden',
                  textOverflow: 'ellipsis',
                  whiteSpace: 'nowrap',
                }}
              >
                {active.name}
              </h2>

              <p
                style={{
                  margin: 0,
                  fontSize: 13.5,
                  lineHeight: '19px',
                  height: 42,
                  color: 'var(--ink-secondary)',
                  textAlign: 'center',
                  maxWidth: 360,
                  overflow: 'hidden',
                  display: '-webkit-box',
                  WebkitLineClamp: 2,
                  WebkitBoxOrient: 'vertical',
                }}
              >
                {active.description}
              </p>
            </div>

            {/* Fixed Slot 3: Unified Footer (76px — zero shift) */}
            <div
              style={{
                height: 76,
                width: '100%',
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'center',
                justifyContent: 'center',
                gap: hasStackedTiers && !isShownTierUnlocked ? 6 : 8,
              }}
            >
              {hasStackedTiers && (
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, justifyContent: 'center' }}>
                  {active.tiers.map((t) => {
                    const isTierEarned = active.unlocked && t.tier <= active.tierLevel;
                    const selected = selectedTierNum === t.tier;
                    return (
                      <button
                        key={t.tier}
                        type="button"
                        onClick={() => {
                          setTierOverride(t.tier);
                          const base = Math.round(canonicalRotRef.current / 360) * 360;
                          setCanonicalAngle(base + 360);
                        }}
                        style={{
                          height: 24,
                          padding: '0 10px',
                          borderRadius: 999,
                          fontSize: 11,
                          fontWeight: 700,
                          display: 'inline-flex',
                          alignItems: 'center',
                          gap: 4,
                          border: selected && !isTierEarned ? '1px solid var(--ink-muted)' : 'none',
                          background: selected && isTierEarned ? 'var(--ink-primary)' : 'var(--bg-card)',
                          color: selected && isTierEarned
                            ? 'var(--bg-canvas)'
                            : selected
                              ? 'var(--ink-primary)'
                              : isTierEarned
                                ? 'var(--ink-secondary)'
                                : 'var(--ink-muted)',
                          opacity: !selected && !isTierEarned ? 0.6 : 1,
                          cursor: 'pointer',
                        }}
                      >
                        {!isTierEarned && <LockSimple size={10} weight="bold" />}
                        <span>{t.label} · {t.threshold}</span>
                      </button>
                    );
                  })}
                </div>
              )}

              {isShownTierUnlocked ? (
                <div style={{ display: 'flex', gap: 8 }}>
                  {isOwner && (
                    <button
                      type="button"
                      onClick={() => onTogglePin(active.slug)}
                      style={{
                        height: 32,
                        padding: '0 18px',
                        borderRadius: 999,
                        border: 'none',
                        background: active.isPinned ? 'var(--ink-primary)' : 'var(--bg-card)',
                        color: active.isPinned ? 'var(--bg-canvas)' : 'var(--ink-primary)',
                        fontSize: 13,
                        fontWeight: 700,
                        cursor: 'pointer',
                      }}
                    >
                      {active.isPinned ? 'Pinned' : 'Pin'}
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => onShareBadge(active)}
                    style={{
                      height: 32,
                      padding: '0 18px',
                      borderRadius: 999,
                      border: 'none',
                      background: isOwner && !active.isPinned ? 'var(--ink-primary)' : 'var(--bg-card)',
                      color: isOwner && !active.isPinned ? 'var(--bg-canvas)' : 'var(--ink-primary)',
                      fontSize: 13,
                      fontWeight: 700,
                      cursor: 'pointer',
                    }}
                  >
                    Share
                  </button>
                </div>
              ) : isOwner ? (
                (() => {
                  const tierTarget = Math.max(1, displayTierObj?.threshold ?? active.target);
                  const clamped = Math.min(Math.max(0, active.progress), tierTarget);
                  const pct = Math.min(100, Math.round((clamped / tierTarget) * 100));
                  return (
                    <div style={{ width: '100%', maxWidth: 260, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: hasStackedTiers ? 4 : 6 }}>
                      <div style={{ width: '100%', height: 6, borderRadius: 999, background: 'var(--bg-card)', overflow: 'hidden' }}>
                        <div
                          style={{
                            width: `${pct}%`,
                            height: '100%',
                            background: 'var(--brand)',
                            borderRadius: 999,
                          }}
                        />
                      </div>
                      <span style={{ fontSize: 11.5, fontWeight: 600, color: 'var(--ink-muted)' }}>
                        {clamped} / {tierTarget} ({pct}%)
                      </span>
                    </div>
                  );
                })()
              ) : (
                <span style={{ fontSize: 12, fontWeight: 600, color: 'var(--ink-muted)' }}>
                  {displayTierObj
                    ? `Locked · Need ${displayTierObj.threshold}`
                    : `Locked · ${active.difficulty.charAt(0).toUpperCase() + active.difficulty.slice(1)} tier`}
                </span>
              )}
            </div>
          </div>

          {/* Borderless Difficulty Filter Pills */}
          <div style={{ display: 'flex', gap: 8, overflowX: 'auto', padding: '10px 16px' }}>
            {DIFFICULTY_TABS.map((tab) => {
              const sel = activeDiff === tab.key;
              return (
                <button
                  key={tab.key}
                  type="button"
                  onClick={() => {
                    setActiveDiff(tab.key);
                    setTierOverride(null);
                  }}
                  style={{
                    height: 32,
                    padding: '0 14px',
                    borderRadius: 999,
                    border: 'none',
                    whiteSpace: 'nowrap',
                    background: sel ? 'var(--ink-primary)' : 'var(--bg-card)',
                    color: sel ? 'var(--bg-canvas)' : 'var(--ink-secondary)',
                    fontSize: 12.5,
                    fontWeight: 700,
                    cursor: 'pointer',
                  }}
                >
                  {tab.label}
                </button>
              );
            })}
          </div>

          {/* Shelf Grouped by Difficulty — Complete 2-Line Labels */}
          {grouped.map((section) => (
            <div key={section.key} style={{ paddingTop: 12 }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 16px 8px' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <span style={{ fontSize: 11.5, fontWeight: 800, letterSpacing: '0.06em', textTransform: 'uppercase' }}>{section.label}</span>
                  <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{section.sub}</span>
                </div>
                <span style={{ fontSize: 11.5, fontWeight: 700, color: 'var(--ink-muted)' }}>
                  {section.items.filter((i) => i.unlocked).length}/{section.items.length}
                </span>
              </div>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, minmax(0, 1fr))', gap: 6, padding: '0 12px' }}>
                {section.items.map((item) => {
                  const isSel = item.slug === active.slug;
                  const idxInFiltered = filtered.findIndex((f) => f.slug === item.slug);
                  return (
                    <button
                      key={item.slug}
                      type="button"
                      onClick={() => navigateTo(item, idxInFiltered >= activeIdx ? 1 : -1)}
                      style={{
                        display: 'flex',
                        flexDirection: 'column',
                        alignItems: 'center',
                        gap: 6,
                        padding: '10px 4px',
                        borderRadius: 16,
                        border: 'none',
                        background: isSel ? 'var(--bg-card)' : 'transparent',
                        cursor: 'pointer',
                      }}
                    >
                      <AchievementMedal
                        emblemKey={item.emblemKey}
                        enamelTop={item.enamelTop}
                        enamelBottom={item.enamelBottom}
                        rim={item.rim}
                        size={50}
                        unlocked={item.unlocked}
                        tierLabel={item.unlocked && item.isStacked ? `x${item.tierLevel}` : null}
                        ringBg={isSel ? 'var(--bg-card)' : 'var(--bg-canvas)'}
                      />
                      <span
                        style={{
                          fontSize: 10.5,
                          lineHeight: '13px',
                          minHeight: 26,
                          fontWeight: 600,
                          color: item.unlocked ? 'var(--ink-primary)' : 'var(--ink-muted)',
                          maxWidth: '100%',
                          textAlign: 'center',
                          overflow: 'hidden',
                          display: '-webkit-box',
                          WebkitLineClamp: 2,
                          WebkitBoxOrient: 'vertical',
                        }}
                      >
                        {item.name}
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>
          ))}
        </div>
      ) : (
        <div style={{ padding: 48, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>
          No achievements available yet.
        </div>
      )}
    </div>
  );
}
