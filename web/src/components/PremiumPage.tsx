import { useState } from 'react';
import { ArrowLeft, Check, CheckCircle, Minus } from '@phosphor-icons/react';
import type { SubscriptionTier } from '../types';
import { VerifiedSeal } from './Icons';

interface PremiumPageProps {
  currentTier: SubscriptionTier;
  initialTab?: 'individual' | 'organizations';
  onSelectTier: (tier: SubscriptionTier) => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}

interface PlanSpec {
  id: SubscriptionTier;
  name: string;
  subtitle: string;
  monthlyNgn: number | null;
  annualNgn: number | null;
  perks: { text: string; included: boolean }[];
  showSeal?: boolean;
  isOrg?: boolean;
  isGov?: boolean;
}

const INDIVIDUAL_PLANS: PlanSpec[] = [
  {
    id: 'free',
    name: 'Free',
    subtitle: 'Essential Kruz experience',
    monthlyNgn: 0,
    annualNgn: 0,
    showSeal: false,
    perks: [
      { text: 'Pulse, Squads, VibeMatch & Reels', included: true },
      { text: 'Full Discord-style Chat & Live Spaces', included: true },
      { text: 'Trade non-cash KZ on Post Market', included: true },
      { text: 'No verification badge', included: false },
    ],
  },
  {
    id: 'premium',
    name: 'Premium',
    subtitle: 'For everyday creators',
    monthlyNgn: 4500,
    annualNgn: 3780,
    showSeal: true,
    perks: [
      { text: 'Verified checkmark on profile & feeds', included: true },
      { text: 'Edit posts & 4,000-char threads', included: true },
      { text: 'Creator Studio & Account Analytics', included: true },
      { text: '50% fewer ads & reply priority', included: true },
    ],
  },
  {
    id: 'premium_pro',
    name: 'Premium Pro',
    subtitle: 'Maximum reach & royalties',
    monthlyNgn: 12500,
    annualNgn: 10500,
    showSeal: true,
    perks: [
      { text: 'Everything in Premium', included: true },
      { text: 'Ad-free Pulse, Squads & Reels', included: true },
      { text: '5% Post Market KZ royalty rate', included: true },
      { text: 'Priority creator support & early features', included: true },
    ],
  },
];

const ORG_PLANS: PlanSpec[] = [
  {
    id: 'gov_school',
    name: 'Campus & SUG Official',
    subtitle: 'Universities, SUG & recognized faculties',
    monthlyNgn: 0,
    annualNgn: 0,
    showSeal: true,
    isGov: true,
    perks: [
      { text: 'Official graphite-silver campus seal (Free)', included: true },
      { text: 'Verified student union & faculty authority', included: true },
      { text: 'Campus announcements & affiliate badges', included: true },
    ],
  },
  {
    id: 'org_starter',
    name: 'Starter Org',
    subtitle: 'Campus clubs & student startups',
    monthlyNgn: 28000,
    annualNgn: 23500,
    showSeal: true,
    isOrg: true,
    perks: [
      { text: 'Everything in Premium Pro', included: true },
      { text: 'Gold seal + square organization avatar', included: true },
      { text: '3 affiliate badges & 2 team seats', included: true },
    ],
  },
  {
    id: 'org_growth',
    name: 'Growth Business',
    subtitle: 'SMEs, collectives & brands',
    monthlyNgn: 75000,
    annualNgn: 63000,
    showSeal: true,
    isOrg: true,
    perks: [
      { text: 'Everything in Starter Org + boosted reach', included: true },
      { text: '15 affiliate badges & 8 admin seats', included: true },
      { text: 'Impersonation shield & brand analytics', included: true },
    ],
  },
  {
    id: 'org_scale',
    name: 'Scale Enterprise',
    subtitle: 'Universities, telcos & media',
    monthlyNgn: 195000,
    annualNgn: 163800,
    showSeal: true,
    isOrg: true,
    perks: [
      { text: 'Everything in Growth Business', included: true },
      { text: '50 affiliate badges & API webhooks', included: true },
      { text: 'Dedicated account engineer', included: true },
    ],
  },
  {
    id: 'org_custom',
    name: 'Custom Enterprise',
    subtitle: 'Tailored SLA & campus rollouts',
    monthlyNgn: null,
    annualNgn: null,
    showSeal: true,
    isOrg: true,
    perks: [
      { text: 'Custom affiliate caps, SSO & audit logs', included: true },
      { text: 'Bespoke Post Market launch campaigns', included: true },
      { text: 'Direct engineering support channel', included: true },
    ],
  },
];

export function PremiumPage({
  currentTier,
  initialTab = 'individual',
  onSelectTier,
  onClose,
  onToast,
}: PremiumPageProps) {
  const [tab, setTab] = useState<'individual' | 'organizations'>(initialTab);
  const [billing, setBilling] = useState<'monthly' | 'annual'>('monthly');
  const [selectedTier, setSelectedTier] = useState<SubscriptionTier>(() =>
    initialTab === 'organizations'
      ? currentTier.startsWith('org_') || currentTier === 'gov_school' ? currentTier : 'org_starter'
      : currentTier.startsWith('org_') || currentTier === 'gov_school' ? 'premium' : currentTier,
  );
  const [orgName, setOrgName] = useState('');

  const plans = tab === 'individual' ? INDIVIDUAL_PLANS : ORG_PLANS;
  const activePlan = plans.find((p) => p.id === selectedTier) || plans[0];
  const selectedPrice =
    activePlan.monthlyNgn === null ? null : billing === 'annual' ? activePlan.annualNgn! : activePlan.monthlyNgn;
  const isCurrent = currentTier === activePlan.id;
  const fmt = (n: number) => `₦${n.toLocaleString()}`;

  const switchTab = (next: 'individual' | 'organizations') => {
    setTab(next);
    if (next === 'organizations') {
      setSelectedTier(currentTier.startsWith('org_') || currentTier === 'gov_school' ? currentTier : 'org_starter');
    } else {
      setSelectedTier(currentTier.startsWith('org_') || currentTier === 'gov_school' ? 'premium' : currentTier);
    }
  };

  const handleConfirm = () => {
    if (isCurrent) return;
    onSelectTier(activePlan.id);
    if (activePlan.id === 'org_custom') {
      onToast(`Quote requested for ${orgName.trim() || 'your organization'}`);
    } else if (activePlan.id === 'gov_school') {
      onToast('Campus & SUG verification requested');
    } else if (activePlan.id === 'free') {
      onToast('Switched to Free plan');
    } else {
      onToast(`Activated ${activePlan.name}`);
    }
  };

  return (
    <div className="full-page-overlay">
      <header className="full-page-header" style={{ paddingBottom: 12 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <button className="top-circle-btn" onClick={onClose} aria-label="Back">
            <ArrowLeft size={18} weight="bold" />
          </button>
          <div>
            <div className="full-page-title">Subscriptions</div>
            <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Choose a plan for your Kruz account</div>
          </div>
        </div>
      </header>

      {/* Flat underline tabs */}
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', borderBottom: '1px solid var(--border-hairline)', background: 'var(--bg-canvas)' }}>
        {([
          { id: 'individual', label: 'Individual' },
          { id: 'organizations', label: 'Organizations' },
        ] as const).map((t) => {
          const active = tab === t.id;
          return (
            <button
              key={t.id}
              onClick={() => switchTab(t.id)}
              style={{
                height: 44,
                fontSize: 14,
                fontWeight: active ? 700 : 500,
                color: active ? 'var(--ink-primary)' : 'var(--ink-muted)',
                position: 'relative',
              }}
            >
              {t.label}
              {active && (
                <span style={{ position: 'absolute', left: '22%', right: '22%', bottom: 0, height: 2.5, borderRadius: 99, background: 'var(--ink-primary)' }} />
              )}
            </button>
          );
        })}
      </div>

      <div className="full-page-scroll" style={{ padding: '14px 16px 24px', display: 'flex', flexDirection: 'column', gap: 12 }}>
        {/* Clean inline billing toggle */}
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 2px' }}>
          <span style={{ fontSize: 12.5, color: 'var(--ink-muted)', fontWeight: 500 }}>Billing</span>
          <div style={{ display: 'inline-flex', alignItems: 'center', gap: 14 }}>
            <button
              onClick={() => setBilling('monthly')}
              style={{
                fontSize: 13,
                fontWeight: billing === 'monthly' ? 700 : 500,
                color: billing === 'monthly' ? 'var(--ink-primary)' : 'var(--ink-muted)',
              }}
            >
              Monthly
            </button>
            <button
              onClick={() => setBilling('annual')}
              style={{
                fontSize: 13,
                fontWeight: billing === 'annual' ? 700 : 500,
                color: billing === 'annual' ? 'var(--ink-primary)' : 'var(--ink-muted)',
                display: 'inline-flex',
                alignItems: 'center',
                gap: 5,
              }}
            >
              Annual
              <span style={{ fontSize: 11, fontWeight: 700, color: 'var(--emerald)' }}>Save 16%</span>
            </button>
          </div>
        </div>

        {/* Selectable tier cards */}
        {plans.map((plan) => {
          const selected = activePlan.id === plan.id;
          const isPlanCurrent = currentTier === plan.id;
          const price = plan.monthlyNgn === null ? null : billing === 'annual' ? plan.annualNgn! : plan.monthlyNgn;
          const activeBorder = plan.isOrg ? '#F59E0B' : plan.isGov ? '#8C92A1' : 'var(--brand)';
          return (
            <button
              key={plan.id}
              onClick={() => setSelectedTier(plan.id)}
              style={{
                textAlign: 'left',
                width: '100%',
                padding: '16px',
                borderRadius: 16,
                background: selected ? 'var(--bg-subtle)' : 'transparent',
                border: `${selected ? 1.5 : 1}px solid ${selected ? activeBorder : 'var(--border-hairline)'}`,
                display: 'flex',
                flexDirection: 'column',
                gap: 10,
              }}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10, width: '100%' }}>
                <div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <strong style={{ fontSize: 16.5, fontWeight: 800, color: 'var(--ink-primary)' }}>{plan.name}</strong>
                    {plan.showSeal && <VerifiedSeal size={15} variant={plan.isOrg ? 'org' : plan.isGov ? 'gov' : 'premium'} />}
                    {isPlanCurrent && (
                      <span style={{ fontSize: 11, fontWeight: 600, color: 'var(--ink-muted)' }}>· Current</span>
                    )}
                  </div>
                  <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', marginTop: 2 }}>{plan.subtitle}</div>
                </div>
                {selected ? (
                  <CheckCircle size={22} weight="fill" color={activeBorder} />
                ) : (
                  <span style={{ width: 20, height: 20, borderRadius: '50%', border: '1.5px solid var(--border-strong)', marginTop: 1, flexShrink: 0 }} />
                )}
              </div>

              <div style={{ fontSize: 22, fontWeight: 800, color: 'var(--ink-primary)', letterSpacing: '-0.025em', fontVariantNumeric: 'tabular-nums' }}>
                {price === null ? (
                  'Custom pricing'
                ) : price === 0 ? (
                  <>
                    ₦0 <span style={{ fontSize: 12.5, fontWeight: 500, color: 'var(--ink-muted)' }}>/ month</span>
                  </>
                ) : (
                  <>
                    {fmt(price)} <span style={{ fontSize: 12.5, fontWeight: 500, color: 'var(--ink-muted)' }}>/ mo</span>
                  </>
                )}
              </div>

              <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                {plan.perks.map((perk) => (
                  <div
                    key={perk.text}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: 8,
                      fontSize: 13,
                      color: perk.included ? 'var(--ink-secondary)' : 'var(--ink-muted)',
                    }}
                  >
                    {perk.included ? (
                      <Check size={14} weight="bold" color={plan.isOrg ? '#F59E0B' : plan.isGov ? '#8C92A1' : 'var(--brand)'} />
                    ) : (
                      <Minus size={14} weight="bold" color="var(--ink-muted)" />
                    )}
                    <span>{perk.text}</span>
                  </div>
                ))}
              </div>
            </button>
          );
        })}

        {activePlan.id === 'org_custom' && (
          <input
            className="input-field"
            placeholder="Organization or brand name"
            value={orgName}
            onChange={(e) => setOrgName(e.target.value)}
            style={{ marginTop: 4 }}
          />
        )}
      </div>

      {/* Single sticky bottom CTA bar */}
      <div
        style={{
          padding: '12px 16px calc(14px + var(--safe-bottom))',
          borderTop: '1px solid var(--border-hairline)',
          background: 'var(--bg-canvas)',
          display: 'flex',
          flexDirection: 'column',
          gap: 8,
        }}
      >
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12.5 }}>
          <span style={{ color: 'var(--ink-muted)' }}>Selected: <strong style={{ color: 'var(--ink-primary)' }}>{activePlan.name}</strong></span>
          <span style={{ color: 'var(--ink-primary)', fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>
            {selectedPrice === null ? 'Custom' : selectedPrice === 0 ? '₦0 / month' : `${fmt(selectedPrice)} / mo`}
          </span>
        </div>
        <button
          className={isCurrent ? 'btn-outline' : 'btn-primary'}
          disabled={isCurrent}
          style={{ width: '100%', height: 46, borderRadius: 999, fontSize: 14.5, opacity: isCurrent ? 0.55 : 1 }}
          onClick={handleConfirm}
        >
          {isCurrent
            ? 'Current plan'
            : activePlan.id === 'org_custom'
              ? 'Request custom quote'
              : activePlan.id === 'gov_school'
                ? 'Apply free · Campus & SUG'
                : activePlan.id === 'free'
                  ? 'Switch to Free'
                  : `Subscribe · ${fmt(selectedPrice!)}/mo`}
        </button>
      </div>
    </div>
  );
}
