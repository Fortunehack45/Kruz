import { useEffect, useMemo, useRef, useState } from 'react';
import { ArrowLeft, ArrowRight, PushPin, ShareNetwork } from '@phosphor-icons/react';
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
  const [isFlipped, setIsFlipped] = useState(false);
  const [tierOverride, setTierOverride] = useState<number | null>(null);
  const dragStartRef = useRef<{ x: number; startRot: number } | null>(null);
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

  const navigateTo = (target: AchievementItem, dir: number) => {
    if (target.slug === selectedSlug) return;
    setTierOverride(null);
    setIsFlipped(false);
    setSelectedSlug(target.slug);
    setRotY((prev) => prev + (dir >= 0 ? 360 : -360));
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

  const handleFlip = () => {
    setIsFlipped((prev) => {
      const next = !prev;
      setRotY((r) => Math.round(r / 360) * 360 + (next ? 180 : 0));
      return next;
    });
  };

  const displayTierObj =
    active && tierOverride != null
      ? active.tiers.find((t) => t.tier === tierOverride) || null
      : active && active.unlocked && active.tierLevel > 0
        ? active.tiers.find((t) => t.tier === active.tierLevel) || null
        : null;
  const displayRim = displayTierObj?.rim || active?.rim || 'locked';
  const displayRimPal = RIM_PALETTES[displayRim] || RIM_PALETTES.steel;
  const displayTierLabel = displayTierObj?.label || (active?.unlocked && active.isStacked ? `x${active.tierLevel}` : null);
  const earnedDate = active?.unlockedAt ? formatProfileDayMonthYear(active.unlockedAt) : '';

  const grouped = useMemo(() => {
    const sections = DIFFICULTY_TABS.filter((t) => t.key !== 'all');
    return sections
      .map((sec) => ({
        ...sec,
        items: filtered.filter((i) => i.difficulty.toLowerCase() === sec.key),
      }))
      .filter((s) => s.items.length > 0);
  }, [filtered]);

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
      <div
        style={{
          position: 'sticky',
          top: 0,
          zIndex: 12,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          height: 56,
          padding: '0 16px',
          background: 'var(--bg-canvas)',
          borderBottom: '1px solid var(--border-hairline)',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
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
            }}
          >
            <ArrowLeft size={18} weight="bold" />
          </button>
          <div>
            <div style={{ fontSize: 18, fontWeight: 800, letterSpacing: '-0.02em' }}>Achievements</div>
            <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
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
          {/* Inspector Stage */}
          <div
            style={{
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              padding: '28px 20px 20px',
              borderBottom: '1px solid var(--border-hairline)',
            }}
          >
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                gap: 24,
                width: '100%',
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
                }}
              >
                <ArrowLeft size={16} weight="bold" />
              </button>

              <div
                style={{
                  perspective: 1100,
                  width: 168,
                  height: 168,
                  cursor: dragging ? 'grabbing' : 'grab',
                  userSelect: 'none',
                  touchAction: 'pan-y',
                }}
                onPointerDown={(e) => {
                  (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
                  dragStartRef.current = { x: e.clientX, startRot: rotY };
                  setDragging(true);
                }}
                onPointerMove={(e) => {
                  if (!dragStartRef.current) return;
                  const dx = e.clientX - dragStartRef.current.x;
                  setRotY(dragStartRef.current.startRot + dx * 0.9);
                }}
                onPointerUp={() => {
                  if (!dragStartRef.current) return;
                  dragStartRef.current = null;
                  setDragging(false);
                  const snapped = Math.round(rotY / 180) * 180;
                  setRotY(snapped);
                  setIsFlipped(((Math.abs(Math.round(snapped / 180)) % 2) === 1));
                }}
                onClick={() => {
                  if (!dragging) handleFlip();
                }}
              >
                <div
                  style={{
                    position: 'relative',
                    width: '100%',
                    height: '100%',
                    transformStyle: 'preserve-3d',
                    transform: `rotateY(${rotY}deg)`,
                    transition: dragging ? 'none' : 'transform 560ms cubic-bezier(0.22, 1, 0.36, 1)',
                  }}
                >
                  <div style={{ position: 'absolute', inset: 0, backfaceVisibility: 'hidden', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                    <AchievementMedal
                      emblemKey={active.emblemKey}
                      enamelTop={active.enamelTop}
                      enamelBottom={active.enamelBottom}
                      rim={displayRim}
                      size={164}
                      unlocked={active.unlocked || tierOverride != null}
                      tierLabel={displayTierLabel}
                    />
                  </div>
                  <div style={{ position: 'absolute', inset: 0, backfaceVisibility: 'hidden', transform: 'rotateY(180deg)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                    <AchievementMedalBack name={active.name} earnedDate={earnedDate} rim={displayRim} size={164} />
                  </div>
                </div>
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
                }}
              >
                <ArrowRight size={16} weight="bold" />
              </button>
            </div>

            <div style={{ marginTop: 18, display: 'inline-flex', alignItems: 'center', gap: 8, fontSize: 11.5, fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.05em', color: displayRimPal.accent }}>
              <span>{active.difficulty}</span>
              <span style={{ color: 'var(--ink-muted)' }}>·</span>
              <span>{displayRimPal.label}</span>
              {active.unlocked && earnedDate && (
                <>
                  <span style={{ color: 'var(--ink-muted)' }}>·</span>
                  <span style={{ color: 'var(--ink-muted)', textTransform: 'none', letterSpacing: 0 }}>Earned {earnedDate}</span>
                </>
              )}
            </div>

            <h2 style={{ margin: '6px 0 4px', fontSize: 22, fontWeight: 800, letterSpacing: '-0.03em', textAlign: 'center' }}>
              {active.name}
            </h2>
            <p style={{ margin: 0, fontSize: 13.5, lineHeight: 1.45, color: 'var(--ink-secondary)', textAlign: 'center', maxWidth: 380 }}>
              {active.description}
            </p>

            {isOwner && !active.unlocked && (
              <div style={{ width: '100%', maxWidth: 300, marginTop: 14 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 11.5, color: 'var(--ink-muted)', marginBottom: 5 }}>
                  <span>Progress</span>
                  <span>{Math.min(active.progress, active.target)} / {active.target}</span>
                </div>
                <div style={{ height: 6, borderRadius: 999, background: 'var(--bg-card)', overflow: 'hidden' }}>
                  <div
                    style={{
                      width: `${Math.min(100, Math.round((Math.min(active.progress, active.target) / Math.max(1, active.target)) * 100))}%`,
                      height: '100%',
                      background: 'var(--brand)',
                      borderRadius: 999,
                    }}
                  />
                </div>
              </div>
            )}

            {active.isStacked && active.tiers.length > 0 && (
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, justifyContent: 'center', marginTop: 14 }}>
                {active.tiers.map((t) => {
                  const selected = (tierOverride ?? active.tierLevel) === t.tier;
                  return (
                    <button
                      key={t.tier}
                      type="button"
                      onClick={() => setTierOverride(t.tier)}
                      style={{
                        height: 28,
                        padding: '0 11px',
                        borderRadius: 999,
                        fontSize: 12,
                        fontWeight: 700,
                        border: selected ? '1px solid var(--brand)' : '1px solid var(--border-hairline)',
                        background: selected ? 'var(--brand-soft, rgba(255,79,4,0.12))' : 'var(--bg-card)',
                        color: selected ? 'var(--brand)' : 'var(--ink-secondary)',
                        cursor: 'pointer',
                      }}
                    >
                      {t.label} · {t.title}
                    </button>
                  );
                })}
              </div>
            )}

            <div style={{ display: 'flex', gap: 10, marginTop: 16 }}>
              {isOwner && active.unlocked && (
                <button
                  type="button"
                  onClick={() => onTogglePin(active.slug)}
                  style={{
                    height: 36,
                    padding: '0 16px',
                    borderRadius: 999,
                    border: active.isPinned ? 'none' : '1px solid var(--border-strong)',
                    background: active.isPinned ? 'var(--ink-primary)' : 'transparent',
                    color: active.isPinned ? 'var(--bg-canvas)' : 'var(--ink-primary)',
                    fontSize: 13,
                    fontWeight: 700,
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: 6,
                    cursor: 'pointer',
                  }}
                >
                  <PushPin size={14} weight={active.isPinned ? 'fill' : 'regular'} />
                  {active.isPinned ? 'Pinned' : 'Pin'}
                </button>
              )}
              <button
                type="button"
                onClick={() => onShareBadge(active)}
                style={{
                  height: 36,
                  padding: '0 16px',
                  borderRadius: 999,
                  border: '1px solid var(--border-strong)',
                  background: 'transparent',
                  color: 'var(--ink-primary)',
                  fontSize: 13,
                  fontWeight: 700,
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 6,
                  cursor: 'pointer',
                }}
              >
                <ShareNetwork size={14} weight="bold" />
                Share
              </button>
            </div>
          </div>

          {/* Difficulty Filter Pills */}
          <div style={{ display: 'flex', gap: 6, overflowX: 'auto', padding: '12px 16px', borderBottom: '1px solid var(--border-hairline)' }}>
            {DIFFICULTY_TABS.map((tab) => {
              const sel = activeDiff === tab.key;
              return (
                <button
                  key={tab.key}
                  type="button"
                  onClick={() => setActiveDiff(tab.key)}
                  style={{
                    height: 30,
                    padding: '0 13px',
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

          {/* Shelf Grouped by Difficulty */}
          {grouped.map((section) => (
            <div key={section.key} style={{ paddingTop: 14 }}>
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
                        padding: '10px 6px',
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
                        size={52}
                        unlocked={item.unlocked}
                        tierLabel={item.unlocked && item.isStacked ? `x${item.tierLevel}` : null}
                        ringBg={isSel ? 'var(--bg-card)' : 'var(--bg-canvas)'}
                      />
                      <span
                        style={{
                          fontSize: 11,
                          fontWeight: 600,
                          color: item.unlocked ? 'var(--ink-primary)' : 'var(--ink-muted)',
                          maxWidth: '100%',
                          overflow: 'hidden',
                          textOverflow: 'ellipsis',
                          whiteSpace: 'nowrap',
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
