import { useEffect, useState } from 'react';
import {
  ArrowDownLeft,
  ArrowLeft,
  ArrowUpRight,
  Bank,
  CaretRight,
  CheckCircle,
  Clock,
  Eye,
  EyeSlash,
  Gift,
  Info,
  Lock,
  MagnifyingGlass,
  PaperPlaneTilt,
  Plus,
  ShieldCheck,
  X,
} from '@phosphor-icons/react';
import { formatKz, kzSpotPrice } from '../engine/rustCore';
import { DepositModal, ReceiptModal, SendMoneyModal, SetWalletPinModal } from './MonetizationModals';
import { type KruzReceiptData, ledgerEntryToReceipt } from '../services/receiptExport';
import {
  calcWithdrawalFeesKobo,
  enrollCreatorProgram,
  formatNgn,
  formatNgnCompact,
  listNigerianBanks,
  resolveBankAccountRemote,
  saveBankAccountRemote,
  submitWithdrawalRemote,
} from '../services/monetizationApi';
import type {
  MonetizationGate,
  MonetizationStatus,
  NigerianBank,
  PostMarketAsset,
  WalletTransaction,
} from '../types';
import { Avatar } from './Avatar';
import { KzCoinMark } from './Icons';

const SEVEN_DAY_KZ_REWARDS = [25, 30, 35, 40, 45, 50, 75];

interface WalletPageProps {
  initialSection?: 'cash' | 'kz';
  kzBalance: number;
  lifetimeEarnedKz: number;
  streakCount: number;
  claimedToday: boolean;
  positions: PostMarketAsset[];
  transactions: WalletTransaction[];
  monetizationStatus: MonetizationStatus | null;
  onRefreshMonetization: () => Promise<void> | void;
  onClaimDaily: (rewardKz: number) => void;
  onOpenPostMarket: () => void;
  onOpenPremium: () => void;
  onOpenAsset?: (assetId: string) => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}

function GateRow({ gate }: { gate: MonetizationGate }) {
  const pct = gate.target > 0 ? Math.min(100, Math.round((gate.current / gate.target) * 100)) : 100;
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12.5 }}>
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, color: gate.met ? 'var(--ink-primary)' : 'var(--ink-secondary)', fontWeight: gate.met ? 700 : 500 }}>
          {gate.met ? (
            <CheckCircle size={14} weight="fill" color="var(--emerald)" />
          ) : (
            <span style={{ width: 13, height: 13, borderRadius: '50%', border: '1.5px solid var(--border-strong)', display: 'inline-block' }} />
          )}
          {gate.label}
        </span>
        <span style={{ fontSize: 11.5, color: gate.met ? 'var(--emerald)' : 'var(--ink-muted)', fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>
          {gate.target === 1 ? (gate.met ? 'Done' : 'Required') : `${gate.current.toLocaleString()} / ${gate.target.toLocaleString()}`}
        </span>
      </div>
      {gate.target > 1 && (
        <div style={{ height: 5, borderRadius: 99, background: 'var(--bg-card)', overflow: 'hidden' }}>
          <div style={{ width: `${pct}%`, height: '100%', borderRadius: 99, background: gate.met ? 'var(--emerald)' : 'var(--brand)', transition: 'width 0.25s ease' }} />
        </div>
      )}
    </div>
  );
}

/** Dual Wallet: Cash (₦) backed by Paystack Transfers & non-cash Kruz Points (KZ). */
export function WalletPage({
  initialSection = 'cash',
  kzBalance,
  lifetimeEarnedKz,
  streakCount,
  claimedToday,
  positions,
  transactions,
  monetizationStatus,
  onRefreshMonetization,
  onClaimDaily,
  onOpenPostMarket,
  onOpenPremium,
  onOpenAsset,
  onClose,
  onToast,
}: WalletPageProps) {
  const [section, setSection] = useState<'cash' | 'kz'>(initialSection);
  useEffect(() => {
    setSection(initialSection);
  }, [initialSection]);
  const [kzFilter, setKzFilter] = useState<'all' | 'claims' | 'market' | 'royalties'>('all');
  const [cashFilter, setCashFilter] = useState<'all' | 'deposits' | 'transfers' | 'rewards' | 'tips' | 'withdrawals'>('all');
  const [showHowEarnings, setShowHowEarnings] = useState(false);
  const [hideBalance, setHideBalance] = useState<boolean>(() => {
    try {
      return window.localStorage.getItem('kruz_wallet_hide_balance') === 'true';
    } catch {
      return false;
    }
  });
  const toggleHideBalance = () => {
    setHideBalance((prev) => {
      const next = !prev;
      try {
        window.localStorage.setItem('kruz_wallet_hide_balance', String(next));
      } catch {
        // ignore storage errors
      }
      return next;
    });
  };
  const maskBalance = (visible: string, dots = '••••••') => (hideBalance ? dots : visible);
  const [showDepositModal, setShowDepositModal] = useState(false);
  const [showSendModal, setShowSendModal] = useState(false);
  const [showPinModal, setShowPinModal] = useState(false);
  const [activeReceipt, setActiveReceipt] = useState<KruzReceiptData | null>(null);

  // Link bank modal state
  const [showBankModal, setShowBankModal] = useState(false);
  const [banks, setBanks] = useState<NigerianBank[]>([]);
  const [banksLoading, setBanksLoading] = useState(false);
  const [bankQuery, setBankQuery] = useState('');
  const [selectedBank, setSelectedBank] = useState<NigerianBank | null>(null);
  const [accountNumber, setAccountNumber] = useState('');
  const [resolvedName, setResolvedName] = useState('');
  const [bankBusy, setBankBusy] = useState(false);

  // Withdraw modal state
  const [showWithdrawModal, setShowWithdrawModal] = useState(false);
  const [withdrawNgn, setWithdrawNgn] = useState('');
  const [withdrawBusy, setWithdrawBusy] = useState(false);
  const [enrollBusy, setEnrollBusy] = useState<'tips' | 'rewards' | null>(null);

  useEffect(() => {
    void onRefreshMonetization();
  }, []);

  const openBankModal = async () => {
    setShowBankModal(true);
    setSelectedBank(null);
    setAccountNumber('');
    setResolvedName('');
    setBankQuery('');
    if (banks.length === 0) {
      setBanksLoading(true);
      const res = await listNigerianBanks();
      setBanksLoading(false);
      if (res.ok) setBanks(res.banks);
      else onToast(res.error);
    }
  };

  const handleResolveAccount = async () => {
    if (!selectedBank) { onToast('Pick a bank first'); return; }
    const digits = accountNumber.replace(/\D/g, '');
    if (digits.length !== 10) { onToast('Enter a 10-digit NUBAN account number'); return; }
    setBankBusy(true);
    const res = await resolveBankAccountRemote(digits, selectedBank.code);
    setBankBusy(false);
    if (!res.ok) { onToast(res.error); setResolvedName(''); return; }
    setResolvedName(res.accountName);
  };

  const handleSaveBank = async () => {
    if (!selectedBank || !resolvedName) return;
    setBankBusy(true);
    const res = await saveBankAccountRemote({
      bankCode: selectedBank.code,
      bankName: selectedBank.name,
      accountNumber: accountNumber.replace(/\D/g, ''),
    });
    setBankBusy(false);
    if (!res.ok) { onToast(res.error || 'Could not link bank account'); return; }
    setShowBankModal(false);
    onToast(`Linked ${selectedBank.name} (${resolvedName})`);
    void onRefreshMonetization();
  };

  const balances = monetizationStatus?.balances;
  const enrollment = monetizationStatus?.enrollment;
  const cfg = monetizationStatus?.config;
  const accounts = monetizationStatus?.accounts || [];
  const defaultAccount = accounts.find((a) => a.is_default) || accounts[0] || null;
  const ledger = monetizationStatus?.ledger || [];
  const minWithdrawalKobo = cfg?.min_withdrawal_kobo ?? 200_000;
  const hasPin = Boolean(monetizationStatus?.has_pin);
  const virtualAccount = monetizationStatus?.virtual_account || null;
  const availableKobo = balances?.available_kobo ?? 0;
  const pendingKobo = balances?.pending_kobo ?? 0;
  const lifetimeKobo = balances?.lifetime_earned_kobo ?? 0;

  const withdrawKobo = Math.floor((Number(withdrawNgn) || 0) * 100);
  const feeBreakdown = calcWithdrawalFeesKobo(withdrawKobo);

  const handleWithdraw = async () => {
    if (!defaultAccount) { onToast('Link a bank account first'); return; }
    if (withdrawKobo < minWithdrawalKobo) {
      onToast(`Minimum withdrawal is ${formatNgnCompact(minWithdrawalKobo)}`);
      return;
    }
    if (withdrawKobo > availableKobo) {
      onToast('Amount exceeds available balance');
      return;
    }
    setWithdrawBusy(true);
    const res = await submitWithdrawalRemote(defaultAccount.id, withdrawKobo);
    setWithdrawBusy(false);
    if (!res.ok) { onToast(res.error || 'Withdrawal failed'); return; }
    setShowWithdrawModal(false);
    setWithdrawNgn('');
    onToast(
      res.status === 'processing'
        ? 'Withdrawal sent to your bank. Track status in Cash activity.'
        : 'Withdrawal queued for review before bank payout.',
    );
    void onRefreshMonetization();
  };

  const handleEnroll = async (program: 'tips' | 'rewards') => {
    setEnrollBusy(program);
    const res = await enrollCreatorProgram(program);
    setEnrollBusy(null);
    if (!res.ok) { onToast(res.error || 'Complete all milestones first'); return; }
    onToast(program === 'tips' ? 'Creator Tips activated!' : 'Content Rewards activated!');
    void onRefreshMonetization();
  };

  const filteredBanks = banks.filter((b) =>
    !bankQuery.trim() || b.name.toLowerCase().includes(bankQuery.trim().toLowerCase()),
  );

  const filteredLedger = ledger.filter((entry) => {
    if (cashFilter === 'all') return true;
    if (cashFilter === 'deposits') return entry.entry_type === 'wallet_deposit';
    if (cashFilter === 'transfers') return entry.entry_type === 'p2p_sent' || entry.entry_type === 'p2p_received';
    if (cashFilter === 'rewards') return entry.entry_type === 'content_reward';
    if (cashFilter === 'tips') return entry.entry_type === 'creator_tip' || entry.entry_type === 'tip_sent';
    return entry.entry_type.startsWith('withdrawal');
  });

  const nextDayIdx = Math.min(SEVEN_DAY_KZ_REWARDS.length - 1, streakCount);
  const nextReward = SEVEN_DAY_KZ_REWARDS[nextDayIdx];
  const filteredKz = transactions.filter((t) => kzFilter === 'all' || t.category === kzFilter);
  const heldPositions = positions.filter((p) => p.ownedShares > 0);

  return (
    <div className="full-page-overlay">
      <header className="full-page-header" style={{ borderBottom: 'none' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <button className="top-circle-btn" onClick={onClose} aria-label="Back">
            <ArrowLeft size={18} weight="bold" />
          </button>
          <div className="full-page-title">Wallet</div>
        </div>
        <button
          className="top-circle-btn"
          onClick={() => setShowHowEarnings(true)}
          aria-label="How earnings work"
          title="How earnings work"
        >
          <Info size={18} weight="bold" />
        </button>
      </header>

      <div className="full-page-scroll" style={{ padding: '4px 16px 32px', display: 'flex', flexDirection: 'column', gap: 12 }}>
        {/* Dual Wallet Segmented Switch */}
        <div
          style={{
            display: 'grid',
            gridTemplateColumns: '1fr 1fr',
            gap: 4,
            padding: 4,
            borderRadius: 99,
            background: 'var(--bg-subtle)',
          }}
        >
          <button
            onClick={() => setSection('cash')}
            style={{
              height: 36,
              borderRadius: 99,
              fontSize: 13,
              fontWeight: 700,
              background: section === 'cash' ? 'var(--btn-solid-bg)' : 'transparent',
              color: section === 'cash' ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
            }}
          >
            Cash (₦)
          </button>
          <button
            onClick={() => setSection('kz')}
            style={{
              height: 36,
              borderRadius: 99,
              fontSize: 13,
              fontWeight: 700,
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
              gap: 6,
              background: section === 'kz' ? 'var(--btn-solid-bg)' : 'transparent',
              color: section === 'kz' ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
            }}
          >
            <KzCoinMark size={15} /> KZ Points
          </button>
        </div>

        {/* ─── CASH WALLET (REAL NGN VIA PAYSTACK) ─── */}
        {section === 'cash' && (
          <div className="desktop-two-col">
            <div className="desktop-col-stack">
              <div className="v11-hero-balance" style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 7, fontSize: 13, fontWeight: 700 }}>
                  <Bank size={17} weight="fill" color="var(--emerald)" /> Available Balance
                  <button
                    type="button"
                    onClick={toggleHideBalance}
                    aria-label={hideBalance ? 'Show balance' : 'Hide balance'}
                    title={hideBalance ? 'Show balance' : 'Hide balance'}
                    style={{
                      width: 26,
                      height: 26,
                      borderRadius: '50%',
                      background: 'var(--bg-card)',
                      color: 'var(--ink-secondary)',
                      display: 'inline-flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      border: 'none',
                      cursor: 'pointer',
                    }}
                  >
                    {hideBalance ? <Eye size={14} weight="bold" /> : <EyeSlash size={14} weight="bold" />}
                  </button>
                </span>
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 10.5, fontWeight: 700, padding: '3px 9px', borderRadius: 999, background: 'var(--bg-card)', color: 'var(--ink-muted)' }}>
                  <ShieldCheck size={11} weight="fill" color="var(--emerald)" /> Paystack NGN
                </span>
              </div>

              <div>
                <div style={{ fontSize: 32, fontWeight: 800, letterSpacing: '-0.03em', fontVariantNumeric: 'tabular-nums' }}>
                  {maskBalance(formatNgn(availableKobo))}
                </div>
                <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 3, display: 'flex', gap: 12, flexWrap: 'wrap' }}>
                  <span>Pending: <strong style={{ color: 'var(--ink-primary)' }}>{maskBalance(formatNgn(pendingKobo), '••••')}</strong></span>
                  <span>Lifetime: <strong style={{ color: 'var(--ink-primary)' }}>{maskBalance(formatNgn(lifetimeKobo), '••••')}</strong></span>
                </div>
              </div>

              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 8 }}>
                <button
                  className="btn-primary"
                  style={{ justifyContent: 'center', padding: '10px 8px', fontSize: 12.5, gap: 5 }}
                  onClick={() => setShowDepositModal(true)}
                >
                  <Plus size={14} weight="bold" /> Deposit
                </button>
                <button
                  className="btn-secondary"
                  style={{ justifyContent: 'center', padding: '10px 8px', fontSize: 12.5, gap: 5 }}
                  onClick={() => setShowSendModal(true)}
                >
                  <PaperPlaneTilt size={14} weight="fill" /> Send ₦
                </button>
                <button
                  className="btn-secondary"
                  style={{ justifyContent: 'center', padding: '10px 8px', fontSize: 12.5, gap: 5 }}
                  onClick={() => {
                    if (!defaultAccount) void openBankModal();
                    else setShowWithdrawModal(true);
                  }}
                >
                  Withdraw
                </button>
              </div>

              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                <button
                  className="r-chip"
                  style={{ height: 30, fontSize: 11.5, display: 'inline-flex', alignItems: 'center', gap: 5, padding: '0 11px' }}
                  onClick={() => setShowPinModal(true)}
                >
                  <Lock size={12} weight="fill" color={hasPin ? 'var(--emerald)' : 'var(--brand)'} />
                  {hasPin ? 'Change Wallet PIN' : 'Set Wallet PIN'}
                </button>
                <button
                  className="r-chip"
                  style={{ height: 30, fontSize: 11.5, display: 'inline-flex', alignItems: 'center', gap: 5, padding: '0 11px' }}
                  onClick={() => void openBankModal()}
                >
                  <Bank size={12} />
                  {defaultAccount ? 'Change Bank' : 'Link Bank'}
                </button>
              </div>

              {defaultAccount && (
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '9px 12px', borderRadius: 12, background: 'var(--bg-card)', fontSize: 12 }}>
                  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 7, fontWeight: 600 }}>
                    <CheckCircle size={14} weight="fill" color="var(--emerald)" />
                    {defaultAccount.bank_name} · {defaultAccount.account_name}
                  </span>
                  <span style={{ color: 'var(--ink-muted)', fontVariantNumeric: 'tabular-nums' }}>••••{defaultAccount.account_number.slice(-4)}</span>
                </div>
              )}
            </div>

            {/* Current Cycle Estimate Card — clean 2-row borderless layout */}
            <button
              onClick={() => setShowHowEarnings(true)}
              style={{
                width: '100%',
                textAlign: 'left',
                padding: '16px 18px',
                borderRadius: 20,
                background: 'var(--bg-subtle)',
                border: 'none',
                display: 'flex',
                flexDirection: 'column',
                gap: 10,
              }}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10, width: '100%' }}>
                <span style={{ fontSize: 12.5, color: 'var(--ink-secondary)', fontWeight: 500 }}>
                  Bi-weekly pool estimate
                </span>
                <span style={{ fontSize: 12, color: 'var(--brand)', fontWeight: 600, whiteSpace: 'nowrap', flexShrink: 0 }}>
                  How it works ›
                </span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-end', gap: 12, width: '100%' }}>
                <span style={{ fontSize: 24, fontWeight: 800, letterSpacing: '-0.03em', fontVariantNumeric: 'tabular-nums', color: 'var(--ink-primary)' }}>
                  {maskBalance(formatNgn(balances?.estimated_cycle_kobo ?? 0))}
                </span>
                <span style={{ fontSize: 11.5, color: 'var(--ink-secondary)', fontWeight: 600, background: 'var(--bg-card)', padding: '4px 10px', borderRadius: 999, whiteSpace: 'nowrap' }}>
                  Score {balances?.current_cycle_quality_score ?? 0} · {((balances?.tier_multiplier_bps ?? 10000) / 10000).toFixed(2)}×
                </span>
              </div>
            </button>
            </div>

            <div className="desktop-col-stack">
            {/* Tier 1: Creator Tips Milestones */}
            <div style={{ borderRadius: 20, background: 'var(--bg-subtle)', padding: '16px 18px', display: 'flex', flexDirection: 'column', gap: 12 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
                <div style={{ minWidth: 0, flex: 1 }}>
                  <strong style={{ fontSize: 14.5 }}>Tier 1: Creator Tips</strong>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 1 }}>Receive direct Naira tips (95% yours)</div>
                </div>
                {enrollment?.tips_enabled ? (
                  <span style={{ fontSize: 11, fontWeight: 700, color: 'var(--emerald)', background: 'rgba(16,185,129,0.14)', borderRadius: 99, padding: '3px 9px' }}>Active</span>
                ) : (
                  <button
                    className={enrollment?.tier1_eligible ? 'btn-primary' : 'btn-secondary'}
                    style={{ padding: '6px 12px', fontSize: 11.5 }}
                    disabled={!enrollment?.tier1_eligible || enrollBusy === 'tips'}
                    onClick={() => void handleEnroll('tips')}
                  >
                    {enrollBusy === 'tips' ? 'Activating...' : enrollment?.tier1_eligible ? 'Activate' : 'Locked'}
                  </button>
                )}
              </div>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 9 }}>
                {(monetizationStatus?.tier1_gates || []).map((g) => <GateRow key={g.key} gate={g} />)}
              </div>
            </div>

            {/* Tier 2: Content Rewards Milestones */}
            <div style={{ borderRadius: 20, background: 'var(--bg-subtle)', padding: '16px 18px', display: 'flex', flexDirection: 'column', gap: 12 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
                <div style={{ minWidth: 0, flex: 1 }}>
                  <strong style={{ fontSize: 14.5 }}>Tier 2: Content Rewards</strong>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 1 }}>Share 40% of net Premium revenue pool</div>
                </div>
                {enrollment?.rewards_enabled ? (
                  <span style={{ fontSize: 11, fontWeight: 700, color: 'var(--emerald)', background: 'rgba(16,185,129,0.14)', borderRadius: 99, padding: '3px 9px' }}>Active</span>
                ) : (
                  <button
                    className={enrollment?.tier2_eligible ? 'btn-primary' : 'btn-secondary'}
                    style={{ padding: '6px 12px', fontSize: 11.5 }}
                    disabled={!enrollment?.tier2_eligible || enrollBusy === 'rewards'}
                    onClick={() => void handleEnroll('rewards')}
                  >
                    {enrollBusy === 'rewards' ? 'Activating...' : enrollment?.tier2_eligible ? 'Activate' : 'Locked'}
                  </button>
                )}
              </div>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 9 }}>
                {(monetizationStatus?.tier2_gates || []).map((g) => <GateRow key={g.key} gate={g} />)}
              </div>
              {!(monetizationStatus?.tier2_gates?.find((g) => g.key === 'paid_tier')?.met) && (
                <button className="btn-outline" style={{ alignSelf: 'flex-start', padding: '6px 12px', fontSize: 12 }} onClick={onOpenPremium}>
                  Upgrade to Premium →
                </button>
              )}
            </div>

            {/* Bank Withdrawal Requests */}
            {(monetizationStatus?.payout_requests?.length ?? 0) > 0 && (
              <div>
                <div style={{ fontSize: 11, fontWeight: 800, letterSpacing: '0.06em', color: 'var(--ink-muted)', padding: '4px 4px 8px' }}>
                  BANK WITHDRAWALS
                </div>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  {(monetizationStatus?.payout_requests || []).slice(0, 5).map((req) => {
                    const stLabel = req.status === 'success'
                      ? 'Sent to bank'
                      : req.status === 'processing'
                        ? 'Sending to bank'
                        : req.status === 'failed'
                          ? 'Failed · Refunded'
                          : req.status === 'reversed'
                            ? 'Reversed · Refunded'
                            : req.status === 'rejected'
                              ? 'Rejected · Refunded'
                              : 'Awaiting review';
                    const isBad = req.status === 'failed' || req.status === 'reversed' || req.status === 'rejected';
                    const isOk = req.status === 'success';
                    const stColor = isOk ? 'var(--emerald)' : isBad ? 'var(--crimson)' : 'var(--brand)';
                    const stBg = isOk ? 'rgba(16,185,129,0.14)' : isBad ? 'rgba(239,68,68,0.14)' : 'rgba(255,90,54,0.14)';
                    return (
                      <div key={req.id} style={{ padding: '12px 14px', borderRadius: 16, background: 'var(--bg-subtle)', display: 'flex', flexDirection: 'column', gap: 4 }}>
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                          <strong style={{ fontSize: 14, color: 'var(--ink-primary)' }}>{maskBalance(formatNgn(req.amount_kobo))}</strong>
                          <span style={{ fontSize: 11, fontWeight: 700, color: stColor, background: stBg, borderRadius: 99, padding: '3px 9px' }}>
                            {stLabel}
                          </span>
                        </div>
                        <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>
                          Net {maskBalance(formatNgn(req.net_kobo), '••••')} · Fee {maskBalance(formatNgn((req.transfer_fee_kobo || 0) + (req.stamp_duty_kobo || 0)), '••••')}
                        </span>
                        {req.failure_reason ? (
                          <span style={{ fontSize: 11.5, fontWeight: 500, color: 'var(--crimson)' }}>{req.failure_reason}</span>
                        ) : null}
                      </div>
                    );
                  })}
                </div>
              </div>
            )}

            {/* Cash Ledger */}
            <div>
              <div style={{ fontSize: 11, fontWeight: 800, letterSpacing: '0.06em', color: 'var(--ink-muted)', padding: '4px 4px 8px' }}>
                CASH ACTIVITY
              </div>
              <div className="h-scroll" style={{ gap: 8 }}>
                {(['all', 'deposits', 'transfers', 'rewards', 'tips', 'withdrawals'] as const).map((f) => (
                  <button
                    key={f}
                    onClick={() => setCashFilter(f)}
                    style={{
                      flexShrink: 0,
                      padding: '7px 14px',
                      borderRadius: 99,
                      fontSize: 12.5,
                      fontWeight: 600,
                      textTransform: 'capitalize',
                      background: cashFilter === f ? 'var(--btn-solid-bg)' : 'var(--bg-subtle)',
                      color: cashFilter === f ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
                      border: 'none',
                    }}
                  >
                    {f}
                  </button>
                ))}
              </div>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              {filteredLedger.length === 0 ? (
                <div style={{ padding: '26px 20px', textAlign: 'center', borderRadius: 18, background: 'var(--bg-subtle)' }}>
                  <strong style={{ display: 'block', fontSize: 14, color: 'var(--ink-primary)' }}>No cash activity yet</strong>
                  <span style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>Complete milestones to start earning Naira.</span>
                </div>
              ) : filteredLedger.map((entry) => {
                const credit = entry.amount_kobo >= 0;
                const isPending = entry.status === 'pending';
                return (
                  <button
                    type="button"
                    key={entry.id}
                    onClick={() => setActiveReceipt(ledgerEntryToReceipt(entry))}
                    style={{
                      width: '100%',
                      border: 'none',
                      textAlign: 'left',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      gap: 10,
                      padding: '13px 14px',
                      borderRadius: 18,
                      background: 'var(--bg-subtle)',
                      cursor: 'pointer',
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
                      <span style={{ width: 34, height: 34, borderRadius: '50%', background: isPending ? 'rgba(255,90,54,0.14)' : credit ? 'rgba(16,185,129,0.14)' : 'var(--bg-card)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                        {isPending ? <Clock size={16} weight="bold" color="var(--brand)" /> : credit ? <ArrowDownLeft size={16} weight="bold" color="var(--emerald)" /> : <ArrowUpRight size={16} weight="bold" color="var(--ink-muted)" />}
                      </span>
                      <div style={{ minWidth: 0 }}>
                        <div style={{ fontSize: 13.5, fontWeight: 700, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{entry.title}</div>
                        <div style={{ fontSize: 11.5, color: 'var(--ink-muted)', marginTop: 1 }}>{entry.subtitle || (isPending ? 'Pending hold' : 'Settled')}</div>
                      </div>
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexShrink: 0 }}>
                      <div style={{ textAlign: 'right' }}>
                        <div className={credit && !isPending ? 'v11-pos' : ''} style={{ fontSize: 13.5, fontWeight: 700, fontVariantNumeric: 'tabular-nums', color: credit && !isPending ? 'var(--emerald)' : 'var(--ink-primary)' }}>
                          {credit ? '+' : '-'}{maskBalance(formatNgn(Math.abs(entry.amount_kobo)), '••••')}
                        </div>
                        <div style={{ fontSize: 10.5, color: isPending || entry.entry_type === 'withdrawal_hold' ? 'var(--brand)' : entry.entry_type === 'withdrawal_refund' ? 'var(--emerald)' : 'var(--ink-muted)', textTransform: 'capitalize' }}>
                          {entry.entry_type === 'withdrawal_hold' ? 'Held' : entry.entry_type === 'withdrawal_refund' ? 'Refunded' : entry.status}
                        </div>
                      </div>
                      <CaretRight size={13} weight="bold" color="var(--ink-muted)" />
                    </div>
                  </button>
                );
              })}
            </div>
            </div>
          </div>
        )}

        {/* ─── NON-CASH KZ POINTS WALLET ─── */}
        {section === 'kz' && (
          <div className="desktop-two-col">
            <div className="desktop-col-stack">
            <div className="v11-hero-balance" style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 7, fontSize: 13.5, fontWeight: 700 }}>
                  <KzCoinMark size={18} /> Kruz Points
                  <button
                    type="button"
                    onClick={toggleHideBalance}
                    aria-label={hideBalance ? 'Show balance' : 'Hide balance'}
                    title={hideBalance ? 'Show balance' : 'Hide balance'}
                    style={{
                      width: 26,
                      height: 26,
                      borderRadius: '50%',
                      background: 'var(--bg-card)',
                      color: 'var(--ink-secondary)',
                      display: 'inline-flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      border: 'none',
                      cursor: 'pointer',
                    }}
                  >
                    {hideBalance ? <Eye size={14} weight="bold" /> : <EyeSlash size={14} weight="bold" />}
                  </button>
                </span>
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 10.5, fontWeight: 700, padding: '3px 9px', borderRadius: 999, background: 'var(--bg-card)', color: 'var(--ink-muted)' }}>
                  <ShieldCheck size={11} weight="fill" /> Non-cash
                </span>
              </div>

              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10, flexWrap: 'wrap' }}>
                <div>
                  <div style={{ fontSize: 32, fontWeight: 800, letterSpacing: '-0.03em' }}>
                    {maskBalance(formatKz(kzBalance), '••••')} <span style={{ fontSize: 14, color: 'var(--ink-muted)' }}>KZ</span>
                  </div>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2 }}>
                    Lifetime {maskBalance(String(Math.round(lifetimeEarnedKz)), '••••')} KZ · {streakCount}-day streak
                  </div>
                </div>

                <button
                  className={claimedToday ? 'btn-secondary' : 'btn-primary'}
                  disabled={claimedToday}
                  style={{ padding: '9px 14px', fontSize: 12.5 }}
                  onClick={() => {
                    onClaimDaily(nextReward);
                    onToast(`Claimed +${nextReward} KZ (Day ${streakCount + 1} streak)!`);
                  }}
                >
                  <Gift size={14} weight="fill" />
                  {claimedToday ? 'Claimed' : `Claim +${nextReward} KZ`}
                </button>
              </div>

              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(7, 1fr)', gap: 6 }}>
                {SEVEN_DAY_KZ_REWARDS.map((r, i) => {
                  const done = i < streakCount;
                  const today = !claimedToday && i === nextDayIdx;
                  return (
                    <div
                      key={i}
                      style={{
                        padding: '8px 2px',
                        borderRadius: 12,
                        textAlign: 'center',
                        background: done ? 'rgba(16,185,129,0.14)' : today ? 'rgba(255,90,54,0.14)' : 'var(--bg-canvas)',
                        border: `1px solid ${done ? 'rgba(16,185,129,0.42)' : today ? 'var(--brand)' : 'var(--border-hairline)'}`,
                      }}
                    >
                      <div style={{ fontSize: 9.5, color: 'var(--ink-muted)', fontWeight: 700 }}>D{i + 1}</div>
                      <div style={{ fontSize: 12, fontWeight: 800, color: done ? 'var(--emerald)' : today ? 'var(--brand)' : 'var(--ink-primary)', marginTop: 1 }}>
                        {r}
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>

            <button
              onClick={() => setSection('cash')}
              style={{
                width: '100%',
                display: 'flex',
                justifyContent: 'space-between',
                alignItems: 'center',
                padding: '12px 14px',
                borderRadius: 14,
                background: 'var(--bg-subtle)',
                border: '1px solid var(--border-hairline)',
              }}
            >
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 9, fontSize: 13.5, fontWeight: 600, color: 'var(--ink-primary)' }}>
                <Bank size={18} color="var(--emerald)" />
                Creator Cash Wallet ({maskBalance(formatNgnCompact(availableKobo), '••••')})
              </span>
              <span style={{ fontSize: 11, fontWeight: 700, color: 'var(--brand)' }}>Open →</span>
            </button>
            </div>

            <div className="desktop-col-stack">
            {heldPositions.length > 0 && (
              <div style={{ borderRadius: 18, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', padding: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <strong style={{ fontSize: 14 }}>Active positions ({heldPositions.length})</strong>
                  <button onClick={onOpenPostMarket} style={{ fontSize: 12, fontWeight: 700, color: 'var(--brand)' }}>
                    Market →
                  </button>
                </div>
                {heldPositions.map((p, i) => {
                  const liveVal = kzSpotPrice(p.sharesSupply, p.heatScore, p.ageHours) * p.ownedShares;
                  return (
                    <div key={p.id}>
                      {i > 0 && <div style={{ height: 1, background: 'var(--border-hairline)', marginBottom: 10 }} />}
                      <button
                        onClick={() => (onOpenAsset ? onOpenAsset(p.id) : onOpenPostMarket())}
                        style={{ width: '100%', display: 'flex', justifyContent: 'space-between', alignItems: 'center', textAlign: 'left', color: 'var(--ink-primary)' }}
                      >
                        <span style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                          <Avatar initials={p.authorInitials} color={p.authorColor} src={p.authorAvatarUrl} shape={p.authorIsSquare ? 'square' : 'circle'} size={30} />
                          <span>
                            <span style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                              <span style={{ fontSize: 11, fontWeight: 800, color: 'var(--brand)', background: 'rgba(255,90,54,0.14)', borderRadius: 5, padding: '1px 6px' }}>
                                {p.ticker.replace(/^\$/, '')}
                              </span>
                              <strong style={{ fontSize: 13 }}>@{p.authorHandle}</strong>
                            </span>
                            <span style={{ fontSize: 11, color: 'var(--ink-muted)' }}>{p.ownedShares.toFixed(2)} sh held</span>
                          </span>
                        </span>
                        <strong style={{ fontSize: 13.5 }}>{maskBalance(formatKz(liveVal), '••••')} KZ</strong>
                      </button>
                    </div>
                  );
                })}
              </div>
            )}

            <div>
              <div style={{ fontSize: 11, fontWeight: 800, letterSpacing: '0.06em', color: 'var(--ink-muted)', padding: '4px 4px 8px' }}>
                KZ ACTIVITY
              </div>
              <div className="h-scroll" style={{ gap: 8 }}>
                {(['all', 'claims', 'market', 'royalties'] as const).map((f) => (
                  <button
                    key={f}
                    onClick={() => setKzFilter(f)}
                    style={{
                      flexShrink: 0,
                      padding: '6px 13px',
                      borderRadius: 99,
                      fontSize: 12,
                      fontWeight: 700,
                      textTransform: 'capitalize',
                      background: kzFilter === f ? 'var(--btn-solid-bg)' : 'var(--bg-subtle)',
                      color: kzFilter === f ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
                      border: kzFilter === f ? '1px solid transparent' : '1px solid var(--border-hairline)',
                    }}
                  >
                    {f}
                  </button>
                ))}
              </div>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              {filteredKz.map((tx) => {
                const credit = tx.amountKz >= 0;
                const cleanTitle = tx.title.replace(/\$/g, '');
                return (
                  <div
                    key={tx.id}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      gap: 10,
                      padding: '12px 13px',
                      borderRadius: 16,
                      background: 'var(--bg-subtle)',
                      border: '1px solid var(--border-hairline)',
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
                      <span style={{ width: 34, height: 34, borderRadius: '50%', background: credit ? 'rgba(16,185,129,0.14)' : 'var(--bg-card)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                        {credit ? <ArrowDownLeft size={16} weight="bold" color="var(--emerald)" /> : <ArrowUpRight size={16} weight="bold" color="var(--ink-muted)" />}
                      </span>
                      <div style={{ minWidth: 0 }}>
                        <div style={{ fontSize: 13.5, fontWeight: 700, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{cleanTitle}</div>
                        <div style={{ fontSize: 11.5, color: 'var(--ink-muted)', marginTop: 1 }}>{tx.subtitle}</div>
                      </div>
                    </div>
                    <div style={{ textAlign: 'right', flexShrink: 0 }}>
                      <div className={credit ? 'v11-pos' : ''} style={{ fontSize: 13.5, fontWeight: 700 }}>
                        {credit ? '+' : '-'}{maskBalance(formatKz(Math.abs(tx.amountKz)), '••••')} KZ
                      </div>
                      <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>{tx.timeAgo}</div>
                    </div>
                  </div>
                );
              })}
            </div>
            </div>
          </div>
        )}
      </div>

      {/* Link Bank Account Modal */}
      {showBankModal && (
        <div className="sheet-backdrop" onClick={() => setShowBankModal(false)}>
          <div className="sheet-card" onClick={(e) => e.stopPropagation()} style={{ maxWidth: 460, width: '92%', maxHeight: '85vh', overflowY: 'auto', padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <strong style={{ fontSize: 16 }}>Link Nigerian Bank Account</strong>
              <button className="top-circle-btn" onClick={() => setShowBankModal(false)}><X size={16} weight="bold" /></button>
            </div>
            <div className="search-pill" style={{ background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', height: 40 }}>
              <MagnifyingGlass size={14} weight="bold" />
              <input placeholder="Search banks (GTBank, OPay, Kuda, Access...)" value={bankQuery} onChange={(e) => setBankQuery(e.target.value)} />
            </div>
            {!selectedBank ? (
              <div style={{ maxHeight: 220, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 4 }}>
                {banksLoading ? (
                  <div style={{ padding: 16, textAlign: 'center', fontSize: 13, color: 'var(--ink-muted)' }}>Loading Nigerian banks...</div>
                ) : filteredBanks.length === 0 ? (
                  <div style={{ padding: 16, textAlign: 'center', fontSize: 13, color: 'var(--ink-muted)' }}>No banks found.</div>
                ) : filteredBanks.map((b) => (
                  <button
                    key={b.code}
                    onClick={() => { setSelectedBank(b); setResolvedName(''); }}
                    style={{ textAlign: 'left', padding: '10px 12px', borderRadius: 12, background: 'var(--bg-subtle)', fontSize: 13.5, fontWeight: 600, color: 'var(--ink-primary)' }}
                  >
                    {b.name}
                  </button>
                ))}
              </div>
            ) : (
              <>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '10px 12px', borderRadius: 12, background: 'var(--bg-subtle)' }}>
                  <strong style={{ fontSize: 13.5 }}>{selectedBank.name}</strong>
                  <button style={{ fontSize: 12, fontWeight: 700, color: 'var(--brand)' }} onClick={() => { setSelectedBank(null); setResolvedName(''); }}>Change</button>
                </div>
                <input
                  placeholder="10-digit NUBAN account number"
                  inputMode="numeric"
                  maxLength={10}
                  value={accountNumber}
                  onChange={(e) => { setAccountNumber(e.target.value.replace(/\D/g, '').slice(0, 10)); setResolvedName(''); }}
                  style={{ height: 44, padding: '0 14px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 15, fontVariantNumeric: 'tabular-nums' }}
                />
                {resolvedName && (
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8, padding: '10px 12px', borderRadius: 12, background: 'rgba(16,185,129,0.12)', color: 'var(--emerald)', fontSize: 13, fontWeight: 700 }}>
                    <CheckCircle size={16} weight="fill" /> {resolvedName}
                  </div>
                )}
                {!resolvedName ? (
                  <button className="btn-primary" disabled={bankBusy || accountNumber.length !== 10} onClick={() => void handleResolveAccount()} style={{ justifyContent: 'center' }}>
                    {bankBusy ? 'Verifying...' : 'Verify Account Name'}
                  </button>
                ) : (
                  <button className="btn-primary" disabled={bankBusy} onClick={() => void handleSaveBank()} style={{ justifyContent: 'center' }}>
                    {bankBusy ? 'Saving...' : 'Save Bank Account'}
                  </button>
                )}
              </>
            )}
          </div>
        </div>
      )}

      {/* Withdraw Modal */}
      {showWithdrawModal && defaultAccount && (
        <div className="sheet-backdrop" onClick={() => setShowWithdrawModal(false)}>
          <div className="sheet-card" onClick={(e) => e.stopPropagation()} style={{ maxWidth: 440, width: '92%', padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <strong style={{ fontSize: 16 }}>Withdraw to Bank</strong>
              <button className="top-circle-btn" onClick={() => setShowWithdrawModal(false)}><X size={16} weight="bold" /></button>
            </div>
            <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>
              {defaultAccount.bank_name} · {defaultAccount.account_name} (••••{defaultAccount.account_number.slice(-4)})
            </div>
            <input
              type="number"
              min={minWithdrawalKobo / 100}
              step="100"
              placeholder={`Amount in ₦ (min ${formatNgnCompact(minWithdrawalKobo)})`}
              value={withdrawNgn}
              onChange={(e) => setWithdrawNgn(e.target.value)}
              style={{ height: 46, padding: '0 14px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 16, fontWeight: 700 }}
            />
            {withdrawKobo > 0 && (
              <div style={{ padding: 12, borderRadius: 14, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', display: 'flex', flexDirection: 'column', gap: 6, fontSize: 12.5 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                  <span style={{ color: 'var(--ink-muted)' }}>Paystack transfer fee</span>
                  <strong>{formatNgn(feeBreakdown.transferFeeKobo)}</strong>
                </div>
                <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                  <span style={{ color: 'var(--ink-muted)' }}>Stamp duty (≥ ₦10,000)</span>
                  <strong>{formatNgn(feeBreakdown.stampDutyKobo)}</strong>
                </div>
                <div style={{ height: 1, background: 'var(--border-hairline)' }} />
                <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 14 }}>
                  <strong>You receive</strong>
                  <strong style={{ color: 'var(--emerald)' }}>{formatNgn(feeBreakdown.netKobo)}</strong>
                </div>
              </div>
            )}
            <button
              className="btn-primary"
              disabled={withdrawBusy || withdrawKobo < minWithdrawalKobo || withdrawKobo > availableKobo}
              onClick={() => void handleWithdraw()}
              style={{ justifyContent: 'center' }}
            >
              {withdrawBusy ? 'Submitting...' : 'Confirm Withdrawal'}
            </button>
          </div>
        </div>
      )}

      {/* How Earnings Work Modal */}
      {showDepositModal && (
        <DepositModal
          virtualAccount={virtualAccount}
          onVirtualAccountCreated={() => void onRefreshMonetization()}
          onViewReceipt={(rec) => {
            setShowDepositModal(false);
            setActiveReceipt(rec);
          }}
          onClose={() => setShowDepositModal(false)}
          onToast={onToast}
        />
      )}
      {showSendModal && (
        <SendMoneyModal
          availableKobo={availableKobo}
          hasPin={hasPin}
          onNeedPin={() => { setShowSendModal(false); setShowPinModal(true); }}
          onSuccess={() => void onRefreshMonetization()}
          onViewReceipt={(rec) => {
            setShowSendModal(false);
            setActiveReceipt(rec);
          }}
          onClose={() => setShowSendModal(false)}
          onToast={onToast}
        />
      )}
      {activeReceipt && (
        <ReceiptModal
          receipt={activeReceipt}
          onClose={() => setActiveReceipt(null)}
          onToast={onToast}
        />
      )}
      {showPinModal && (
        <SetWalletPinModal
          hasPin={hasPin}
          onSuccess={() => void onRefreshMonetization()}
          onClose={() => setShowPinModal(false)}
          onToast={onToast}
        />
      )}
      {showHowEarnings && (
        <div className="sheet-backdrop" onClick={() => setShowHowEarnings(false)}>
          <div className="sheet-card" onClick={(e) => e.stopPropagation()} style={{ maxWidth: 460, width: '92%', maxHeight: '82vh', overflowY: 'auto', padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <strong style={{ fontSize: 16 }}>How Kruz Earnings Work</strong>
              <button className="top-circle-btn" onClick={() => setShowHowEarnings(false)}><X size={16} weight="bold" /></button>
            </div>
            <p style={{ margin: 0, fontSize: 13, color: 'var(--ink-secondary)', lineHeight: 1.5 }}>
              Kruz separates real Naira earnings from non-cash KZ points. Payouts are solvency-capped from actual Paystack Premium revenue, never arbitrary inflation.
            </p>
            <div style={{ padding: 12, borderRadius: 14, background: 'var(--bg-subtle)', display: 'flex', flexDirection: 'column', gap: 6, fontSize: 12.5 }}>
              <strong>1. Creator Tips (Tier 1)</strong>
              <span style={{ color: 'var(--ink-secondary)' }}>Fans tip ₦200 to ₦500,000 via Paystack. You keep 95% after a 5% platform fee. Funds clear after a 7-day hold.</span>
            </div>
            <div style={{ padding: 12, borderRadius: 14, background: 'var(--bg-subtle)', display: 'flex', flexDirection: 'column', gap: 6, fontSize: 12.5 }}>
              <strong>2. Content Rewards Pool (Tier 2)</strong>
              <span style={{ color: 'var(--ink-secondary)' }}>Every 14 days, 40% of net Premium revenue enters the Creator Pool. Your share scales with Quality Score (deduplicated views + Premium engagement + thoughtful replies + bookmarks), multiplied by 1.0x (Premium) or 1.25x (Premium Pro / Org), capped at 15% per creator.</span>
            </div>
            <div style={{ padding: 12, borderRadius: 14, background: 'var(--bg-subtle)', display: 'flex', flexDirection: 'column', gap: 6, fontSize: 12.5 }}>
              <strong>3. Bank Withdrawals</strong>
              <span style={{ color: 'var(--ink-secondary)' }}>Minimum withdrawal is {formatNgnCompact(minWithdrawalKobo)}. Paystack transfer fee: ₦10 (up to ₦5,000), ₦25 (₦5,001 to ₦50,000), ₦50 (above ₦50,000). NTA stamp duty: ₦50 on transfers of ₦10,000 or more. Failed transfers refund automatically.</span>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
