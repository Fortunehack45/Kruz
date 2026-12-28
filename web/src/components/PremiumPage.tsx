import { useEffect, useState } from 'react';
import { ArrowLeft, Check, CheckCircle, Minus, SealCheck, ShieldCheck } from '@phosphor-icons/react';
import type { SubscriptionTier } from '../types';
import { supabase } from '../services/supabase';
import { formatNgnCompact, payKruzPremiumWallet } from '../services/monetizationApi';
import { KruzDirectCheckoutModal } from './MonetizationModals';
import { VerifiedSeal } from './Icons';
import { friendlyError } from '../utils/friendlyError';

interface PremiumPageProps {
  currentTier: SubscriptionTier;
  initialTab?: 'individual' | 'organizations' | 'government';
  availableWalletKobo?: number;
  hasWalletPin?: boolean;
  onNeedPin?: () => void;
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

interface VerificationReqRow {
  id: string;
  requested_tier: string;
  org_name: string;
  status: string;
  billing_cycle?: string | null;
  payment_status?: string | null;
  review_note?: string | null;
  created_at: string;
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
      { text: 'Full Chat, Groups & Live Spaces', included: true },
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
      { text: 'Verified Kruz orange checkmark across feeds', included: true },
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
      { text: 'Higher Post Market KZ royalty rate', included: true },
      { text: 'Priority creator support & early features', included: true },
    ],
  },
];

const ORG_PLANS: PlanSpec[] = [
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
      { text: 'Shining Kruz orange seal + square avatar frame', included: true },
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
      { text: 'Shining Kruz orange seal + 15 affiliate badges', included: true },
      { text: 'Impersonation shield & brand analytics', included: true },
    ],
  },
  {
    id: 'org_scale',
    name: 'Scale Enterprise',
    subtitle: 'Telcos, fintechs & media networks',
    monthlyNgn: 195000,
    annualNgn: 163800,
    showSeal: true,
    isOrg: true,
    perks: [
      { text: 'Shining Kruz orange seal + 50 affiliate badges', included: true },
      { text: 'Dedicated review & webhook support', included: true },
      { text: 'Priority search & impersonation protection', included: true },
    ],
  },
  {
    id: 'org_custom',
    name: 'Custom Enterprise',
    subtitle: 'Tailored SLA & multi-campus rollouts',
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

const GOV_PLANS: PlanSpec[] = [
  {
    id: 'gov_school',
    name: 'Campus & SUG Official',
    subtitle: 'Universities, SUG, faculties & student bodies',
    monthlyNgn: 0,
    annualNgn: 0,
    showSeal: true,
    isGov: true,
    perks: [
      { text: 'Orange-gray official campus & SUG badge (Free)', included: true },
      { text: 'Verified authority for recognized unions & schools', included: true },
      { text: 'Official campus notices & affiliate badges', included: true },
      { text: 'Manual admin review for authenticity', included: true },
    ],
  },
];

export function PremiumPage({
  currentTier,
  initialTab = 'individual',
  availableWalletKobo = 0,
  hasWalletPin = false,
  onNeedPin,
  onSelectTier,
  onClose,
  onToast,
}: PremiumPageProps) {
  const [tab, setTab] = useState<'individual' | 'organizations' | 'government'>(initialTab);
  const [billing, setBilling] = useState<'monthly' | 'annual'>('monthly');
  const [selectedTier, setSelectedTier] = useState<SubscriptionTier>(() => {
    if (initialTab === 'government') return 'gov_school';
    if (initialTab === 'organizations') return currentTier.startsWith('org_') ? currentTier : 'org_starter';
    return currentTier.startsWith('org_') || currentTier === 'gov_school' ? 'premium' : currentTier;
  });

  // Exes-style application form state for Orgs & Government
  const [showApplyForm, setShowApplyForm] = useState(false);
  const [orgName, setOrgName] = useState('');
  const [category, setCategory] = useState('Student Startup');
  const [officialEmail, setOfficialEmail] = useState('');
  const [websiteUrl, setWebsiteUrl] = useState('');
  const [campus, setCampus] = useState('ALL');
  const [proofUrl, setProofUrl] = useState('');
  const [notes, setNotes] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [payingKey, setPayingKey] = useState<string | null>(null);
  const [payMethod, setPayMethod] = useState<'direct' | 'wallet'>('direct');
  const [walletPin, setWalletPin] = useState('');
  const [checkoutTarget, setCheckoutTarget] = useState<{
    title: string;
    subtitle: string;
    amountNgn: number;
    kind: string;
    billingCycle: 'monthly' | 'annual';
    verificationRequestId?: string;
    targetTier?: SubscriptionTier;
  } | null>(null);
  const [myRequests, setMyRequests] = useState<VerificationReqRow[]>([]);

  const loadMyRequests = async () => {
    const { data: sessionData } = await supabase.auth.getSession();
    if (!sessionData?.session) return;
    const { data } = await supabase.rpc('my_verification_requests');
    if (Array.isArray(data)) setMyRequests(data as VerificationReqRow[]);
  };

  useEffect(() => {
    void loadMyRequests();
  }, []);

  const plans = tab === 'individual' ? INDIVIDUAL_PLANS : tab === 'government' ? GOV_PLANS : ORG_PLANS;
  const activePlan = plans.find((p) => p.id === selectedTier) || plans[0];
  const selectedPrice =
    activePlan.monthlyNgn === null ? null : billing === 'annual' ? activePlan.annualNgn! : activePlan.monthlyNgn;
  const selectedChargeTotal =
    selectedPrice === null ? null : billing === 'annual' && selectedPrice > 0 ? selectedPrice * 12 : selectedPrice;
  const isCurrent = currentTier === activePlan.id;
  const fmt = (n: number) => `₦${n.toLocaleString()}`;
  const isApplicationTier = activePlan.id.startsWith('org_') || activePlan.id === 'gov_school';

  const switchTab = (next: 'individual' | 'organizations' | 'government') => {
    setTab(next);
    setShowApplyForm(false);
    if (next === 'government') {
      setSelectedTier('gov_school');
      setCategory('SUG / Student Union');
    } else if (next === 'organizations') {
      setSelectedTier(currentTier.startsWith('org_') ? currentTier : 'org_starter');
      setCategory('Business / Brand');
    } else {
      setSelectedTier(currentTier.startsWith('org_') || currentTier === 'gov_school' ? 'premium' : currentTier);
    }
  };

  const handleConfirm = async () => {
    if (isCurrent) return;
    if (isApplicationTier) {
      setShowApplyForm(true);
      return;
    }
    if (activePlan.id === 'free') {
      onSelectTier('free');
      onToast('Switched to Free plan');
      return;
    }
    if (payMethod === 'wallet') {
      if (!hasWalletPin) { onNeedPin?.(); onToast('Set your 4-digit Wallet PIN first'); return; }
      const neededKobo = (selectedPrice || 0) * (billing === 'annual' ? 12 : 1) * 100;
      if (availableWalletKobo < neededKobo) { onToast('Insufficient Cash Wallet balance'); return; }
      if (walletPin.length !== 4) { onToast('Enter your 4-digit Wallet PIN'); return; }
      setPayingKey(activePlan.id);
      const res = await payKruzPremiumWallet(activePlan.id, billing, walletPin);
      setPayingKey(null);
      if (!res.ok) { onToast(friendlyError(res.error, 'Wallet payment failed')); return; }
      onSelectTier(activePlan.id);
      onToast(`Activated ${activePlan.name} from Cash Wallet!`);
      onClose();
      return;
    }
    if (selectedChargeTotal !== null && selectedChargeTotal > 0) {
      setCheckoutTarget({
        title: activePlan.name,
        subtitle: billing === 'annual' ? `Annual · ${fmt(selectedPrice || 0)}/mo billed yearly` : 'Monthly subscription',
        amountNgn: selectedChargeTotal,
        kind: activePlan.id,
        billingCycle: billing,
        targetTier: activePlan.id,
      });
    }
  };

  const handlePayOrgRequest = (req: VerificationReqRow) => {
    if (!req.requested_tier.startsWith('org_') || req.requested_tier === 'org_custom') return;
    const isAnn = req.billing_cycle === 'annual';
    const unitNgn =
      req.requested_tier === 'org_starter' ? (isAnn ? 23500 : 28000)
        : req.requested_tier === 'org_growth' ? (isAnn ? 63000 : 75000)
          : req.requested_tier === 'org_scale' ? (isAnn ? 163800 : 195000)
            : 0;
    const totalNgn = isAnn ? unitNgn * 12 : unitNgn;
    if (totalNgn <= 0) return;
    setCheckoutTarget({
      title: req.org_name,
      subtitle: isAnn ? `Annual · ${fmt(unitNgn)}/mo billed yearly` : 'Monthly billing',
      amountNgn: totalNgn,
      kind: req.requested_tier,
      billingCycle: isAnn ? 'annual' : 'monthly',
      verificationRequestId: req.id,
      targetTier: req.requested_tier as SubscriptionTier,
    });
  };

  const submitApplication = async () => {
    if (orgName.trim().length < 2) {
      onToast('Enter your organization or body name');
      return;
    }
    if (!officialEmail.includes('@')) {
      onToast('Enter a valid official email address');
      return;
    }
    setSubmitting(true);
    const { data: sessionData } = await supabase.auth.getSession();
    if (!sessionData?.session) {
      setSubmitting(false);
      onToast('Sign in to submit a verification request');
      return;
    }
    const { error } = await supabase.rpc('submit_verification_request', {
      p_requested_tier: activePlan.id,
      p_org_name: orgName.trim(),
      p_category: category.trim() || (tab === 'government' ? 'SUG / School Body' : 'Organization'),
      p_official_email: officialEmail.trim(),
      p_website_url: websiteUrl.trim(),
      p_campus: campus.trim() || 'ALL',
      p_proof_url: proofUrl.trim(),
      p_notes: notes.trim(),
      p_billing_cycle: billing,
    });
    setSubmitting(false);
    if (error) {
      onToast(friendlyError(error, 'Could not submit request'));
      return;
    }
    setShowApplyForm(false);
    setOrgName('');
    setOfficialEmail('');
    setWebsiteUrl('');
    setProofUrl('');
    setNotes('');
    onToast('Verification request submitted for admin review');
    void loadMyRequests();
  };

  return (
    <div className="full-page-overlay">
      <header className="full-page-header" style={{ paddingBottom: 12 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <button className="top-circle-btn" onClick={onClose} aria-label="Back">
            <ArrowLeft size={18} weight="bold" />
          </button>
          <div>
            <div className="full-page-title">Subscriptions & Verification</div>
            <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Individual, Organization & Campus Official</div>
          </div>
        </div>
      </header>

      {/* 3-tab Exes-style switcher: Individual | Orgs | Government */}
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', borderBottom: '1px solid var(--border-hairline)', background: 'var(--bg-canvas)' }}>
        {([
          { id: 'individual', label: 'Individual' },
          { id: 'organizations', label: 'Orgs' },
          { id: 'government', label: 'Government' },
        ] as const).map((t) => {
          const active = tab === t.id;
          return (
            <button
              key={t.id}
              onClick={() => switchTab(t.id)}
              style={{
                height: 44,
                fontSize: 13.5,
                fontWeight: active ? 700 : 500,
                color: active ? 'var(--ink-primary)' : 'var(--ink-muted)',
                position: 'relative',
              }}
            >
              {t.label}
              {active && (
                <span style={{ position: 'absolute', left: '18%', right: '18%', bottom: 0, height: 2.5, borderRadius: 99, background: 'var(--brand)' }} />
              )}
            </button>
          );
        })}
      </div>

      <div className="full-page-scroll" style={{ padding: '14px 16px 24px', display: 'flex', flexDirection: 'column', gap: 12 }}>
        {tab !== 'government' && (
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 2px' }}>
            <span style={{ fontSize: 12.5, color: 'var(--ink-muted)', fontWeight: 500 }}>Billing</span>
            <div style={{ display: 'inline-flex', alignItems: 'center', gap: 14 }}>
              <button
                onClick={() => setBilling('monthly')}
                style={{ fontSize: 13, fontWeight: billing === 'monthly' ? 700 : 500, color: billing === 'monthly' ? 'var(--ink-primary)' : 'var(--ink-muted)' }}
              >
                Monthly
              </button>
              <button
                onClick={() => setBilling('annual')}
                style={{ fontSize: 13, fontWeight: billing === 'annual' ? 700 : 500, color: billing === 'annual' ? 'var(--ink-primary)' : 'var(--ink-muted)', display: 'inline-flex', alignItems: 'center', gap: 5 }}
              >
                Annual
                <span style={{ fontSize: 11, fontWeight: 700, color: 'var(--emerald)' }}>Save 16%</span>
              </button>
            </div>
          </div>
        )}

        <div className={tab === 'individual' ? 'desktop-three-col' : tab === 'organizations' ? 'desktop-two-col' : 'desktop-col-stack'}>
        {plans.map((plan) => {
          const selected = activePlan.id === plan.id;
          const isPlanCurrent = currentTier === plan.id;
          const price = plan.monthlyNgn === null ? null : billing === 'annual' ? plan.annualNgn! : plan.monthlyNgn;
          const activeBorder = plan.isGov ? '#9E8278' : 'var(--brand)';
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
              {billing === 'annual' && price !== null && price > 0 && (
                <div style={{ fontSize: 11.5, fontWeight: 600, color: 'var(--emerald)', marginTop: -6 }}>
                  {fmt(price * 12)} billed yearly · Save 16%
                </div>
              )}

              <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                {plan.perks.map((perk) => (
                  <div key={perk.text} style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 13, color: perk.included ? 'var(--ink-secondary)' : 'var(--ink-muted)' }}>
                    {perk.included ? <Check size={14} weight="bold" color={activeBorder} /> : <Minus size={14} weight="bold" color="var(--ink-muted)" />}
                    <span>{perk.text}</span>
                  </div>
                ))}
              </div>
            </button>
          );
        })}
        </div>

        {showApplyForm && isApplicationTier && (
          <div style={{ padding: 16, borderRadius: 16, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <ShieldCheck size={18} weight="fill" color="var(--brand)" />
              <strong style={{ fontSize: 15 }}>Apply for {activePlan.name}</strong>
            </div>
            <input
              placeholder={tab === 'government' ? 'Official body name (e.g. UNILAG SUG)' : 'Organization or brand name'}
              value={orgName}
              onChange={(e) => setOrgName(e.target.value)}
              style={{ height: 42, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', color: 'var(--ink-primary)', border: '1px solid var(--border-hairline)' }}
            />
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
              <input
                placeholder="Category"
                value={category}
                onChange={(e) => setCategory(e.target.value)}
                style={{ height: 42, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', color: 'var(--ink-primary)', border: '1px solid var(--border-hairline)' }}
              />
              <input
                placeholder="Campus (e.g. UNILAG or ALL)"
                value={campus}
                onChange={(e) => setCampus(e.target.value.toUpperCase())}
                style={{ height: 42, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', color: 'var(--ink-primary)', border: '1px solid var(--border-hairline)' }}
              />
            </div>
            <input
              placeholder="Official email (required)"
              type="email"
              value={officialEmail}
              onChange={(e) => setOfficialEmail(e.target.value)}
              style={{ height: 42, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', color: 'var(--ink-primary)', border: '1px solid var(--border-hairline)' }}
            />
            <input
              placeholder="Website or official social link"
              value={websiteUrl}
              onChange={(e) => setWebsiteUrl(e.target.value)}
              style={{ height: 42, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', color: 'var(--ink-primary)', border: '1px solid var(--border-hairline)' }}
            />
            <input
              placeholder="Proof URL (CAC / ID / school letter)"
              value={proofUrl}
              onChange={(e) => setProofUrl(e.target.value)}
              style={{ height: 42, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', color: 'var(--ink-primary)', border: '1px solid var(--border-hairline)' }}
            />
            <textarea
              placeholder="Short notes for review team"
              rows={2}
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              style={{ padding: 12, borderRadius: 12, background: 'var(--bg-input)', color: 'var(--ink-primary)', border: '1px solid var(--border-hairline)', resize: 'none' }}
            />
            <div style={{ display: 'flex', gap: 8 }}>
              <button
                type="button"
                onClick={() => setShowApplyForm(false)}
                style={{ flex: 1, height: 40, borderRadius: 99, background: 'var(--bg-card)', color: 'var(--ink-primary)', fontWeight: 700, fontSize: 13 }}
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={submitting}
                onClick={submitApplication}
                style={{ flex: 2, height: 40, borderRadius: 99, background: 'var(--brand)', color: '#fff', fontWeight: 700, fontSize: 13, opacity: submitting ? 0.6 : 1 }}
              >
                {submitting ? 'Submitting...' : 'Submit request'}
              </button>
            </div>
          </div>
        )}

        {myRequests.length > 0 && (
          <div style={{ padding: 14, borderRadius: 16, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', display: 'flex', flexDirection: 'column', gap: 8 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
              <SealCheck size={16} weight="fill" color="var(--brand)" />
              <strong style={{ fontSize: 13.5 }}>My verification requests</strong>
            </div>
            {myRequests.map((req) => (
              <div key={req.id} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '8px 10px', borderRadius: 12, background: 'var(--bg-card)' }}>
                <div>
                  <div style={{ fontSize: 13, fontWeight: 700 }}>{req.org_name}</div>
                  <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{req.requested_tier.replace(/_/g, ' ')}{req.review_note ? ` · ${req.review_note}` : ''}</div>
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                  {req.status === 'approved' && req.requested_tier.startsWith('org_') && req.requested_tier !== 'org_custom' && req.payment_status !== 'paid' && (
                    <button
                      type="button"
                      disabled={payingKey === req.id}
                      onClick={() => void handlePayOrgRequest(req)}
                      style={{
                        fontSize: 11,
                        fontWeight: 700,
                        padding: '4px 10px',
                        borderRadius: 99,
                        background: 'var(--brand)',
                        color: '#fff',
                      }}
                    >
                      {payingKey === req.id ? 'Opening...' : 'Pay'}
                    </button>
                  )}
                  <span style={{
                    fontSize: 11,
                    fontWeight: 700,
                    textTransform: 'uppercase',
                    padding: '3px 9px',
                    borderRadius: 99,
                    background: req.status === 'approved' ? 'rgba(52,211,153,0.16)' : req.status === 'rejected' ? 'rgba(239,68,68,0.16)' : 'rgba(255,79,4,0.16)',
                    color: req.status === 'approved' ? 'var(--emerald)' : req.status === 'rejected' ? 'var(--crimson)' : 'var(--brand)',
                  }}>
                    {req.payment_status === 'paid' ? 'Paid' : req.status}
                  </span>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      <div style={{ borderTop: '1px solid var(--border-hairline)', background: 'var(--bg-canvas)', padding: '12px 16px', display: 'flex', flexDirection: 'column', gap: 8 }}>
        {!isCurrent && !isApplicationTier && activePlan.id !== 'free' && (
          <div style={{ display: 'flex', gap: 6, alignItems: 'center' }}>
            <button onClick={() => setPayMethod('direct')} style={{ flex: 1, height: 32, borderRadius: 99, fontSize: 12, fontWeight: 700, background: payMethod === 'direct' ? 'var(--btn-solid-bg)' : 'var(--bg-subtle)', color: payMethod === 'direct' ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)' }}>
              Transfer / USSD
            </button>
            <button onClick={() => setPayMethod('wallet')} style={{ flex: 1, height: 32, borderRadius: 99, fontSize: 12, fontWeight: 700, background: payMethod === 'wallet' ? 'var(--btn-solid-bg)' : 'var(--bg-subtle)', color: payMethod === 'wallet' ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)' }}>
              Wallet ({formatNgnCompact(availableWalletKobo)})
            </button>
            {payMethod === 'wallet' && (
              <input type="password" inputMode="numeric" maxLength={4} placeholder="PIN" value={walletPin} onChange={(e) => setWalletPin(e.target.value.replace(/\D/g, '').slice(0, 4))} style={{ width: 72, height: 32, borderRadius: 99, textAlign: 'center', background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 12, letterSpacing: 3 }} />
            )}
          </div>
        )}
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12.5 }}>
          <div>
            <span style={{ color: 'var(--ink-muted)' }}>Selected: {activePlan.name}</span>
            {billing === 'annual' && selectedPrice !== null && selectedPrice > 0 && (
              <div style={{ fontSize: 11, fontWeight: 600, color: 'var(--emerald)' }}>{fmt(selectedPrice)}/mo billed yearly</div>
            )}
          </div>
          <strong style={{ color: 'var(--ink-primary)', fontSize: 13.5 }}>
            {selectedChargeTotal === null ? 'Custom' : selectedChargeTotal === 0 ? '₦0 / month' : billing === 'annual' ? `${fmt(selectedChargeTotal)} / yr` : `${fmt(selectedChargeTotal)} / mo`}
          </strong>
        </div>
        <button
          type="button"
          disabled={isCurrent || Boolean(payingKey)}
          onClick={() => void handleConfirm()}
          style={{
            height: 46,
            borderRadius: 99,
            background: isCurrent ? 'var(--bg-card)' : 'var(--btn-solid-bg)',
            color: isCurrent ? 'var(--ink-muted)' : 'var(--btn-solid-ink)',
            fontSize: 14.5,
            fontWeight: 700,
            opacity: payingKey ? 0.7 : 1,
          }}
        >
          {payingKey
            ? 'Activating...'
            : isCurrent
              ? 'Current plan'
              : activePlan.id === 'gov_school'
                ? 'Apply free · Campus & SUG'
                : activePlan.id.startsWith('org_')
                  ? `Request ${activePlan.name}`
                  : activePlan.id === 'free'
                    ? 'Switch to Free'
                    : payMethod === 'wallet'
                      ? `Pay with Wallet · ${fmt(selectedChargeTotal!)}/${billing === 'annual' ? 'yr' : 'mo'}`
                      : `Continue · ${fmt(selectedChargeTotal!)}/${billing === 'annual' ? 'yr' : 'mo'}`}
        </button>
      </div>

      {checkoutTarget && (
        <KruzDirectCheckoutModal
          title={checkoutTarget.title}
          subtitle={checkoutTarget.subtitle}
          amountNgn={checkoutTarget.amountNgn}
          kind={checkoutTarget.kind}
          billingCycle={checkoutTarget.billingCycle}
          verificationRequestId={checkoutTarget.verificationRequestId}
          onSuccess={() => {
            if (checkoutTarget.targetTier) onSelectTier(checkoutTarget.targetTier);
            setCheckoutTarget(null);
            onClose();
          }}
          onClose={() => setCheckoutTarget(null)}
          onToast={onToast}
        />
      )}
    </div>
  );
}
