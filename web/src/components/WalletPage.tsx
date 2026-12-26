import { useState } from 'react';
import {
  ArrowDownLeft,
  ArrowLeft,
  ArrowUpRight,
  Coins,
  Gift,
  ShieldCheck,
} from '@phosphor-icons/react';
import { formatKz, kzSpotPrice } from '../engine/rustCore';
import type { PostMarketAsset, WalletTransaction } from '../types';
import { Avatar } from './Avatar';
import { KzCoinMark } from './Icons';

const SEVEN_DAY_KZ_REWARDS = [25, 30, 35, 40, 45, 50, 75];

interface WalletPageProps {
  kzBalance: number;
  lifetimeEarnedKz: number;
  streakCount: number;
  claimedToday: boolean;
  positions: PostMarketAsset[];
  transactions: WalletTransaction[];
  onClaimDaily: (rewardKz: number) => void;
  onOpenPostMarket: () => void;
  onOpenAsset?: (assetId: string) => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}

/** Airy non-cash Kruz Points (KZ) Wallet with full Light & Dark mode fidelity and zero `$` prefixes. */
export function WalletPage({
  kzBalance,
  lifetimeEarnedKz,
  streakCount,
  claimedToday,
  positions,
  transactions,
  onClaimDaily,
  onOpenPostMarket,
  onOpenAsset,
  onClose,
  onToast,
}: WalletPageProps) {
  const [filter, setFilter] = useState<'all' | 'claims' | 'market' | 'royalties'>('all');
  const nextDayIdx = Math.min(SEVEN_DAY_KZ_REWARDS.length - 1, streakCount);
  const nextReward = SEVEN_DAY_KZ_REWARDS[nextDayIdx];
  const filtered = transactions.filter((t) => filter === 'all' || t.category === filter);
  const heldPositions = positions.filter((p) => p.ownedShares > 0);

  return (
    <div className="full-page-overlay">
      <header className="full-page-header" style={{ borderBottom: 'none' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <button className="top-circle-btn" onClick={onClose} aria-label="Back">
            <ArrowLeft size={18} weight="bold" />
          </button>
          <div className="full-page-title">KZ Wallet</div>
        </div>
      </header>

      <div className="full-page-scroll" style={{ padding: '6px 16px 28px', display: 'flex', flexDirection: 'column', gap: 12 }}>
        <div className="v11-hero-balance" style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 7, fontSize: 13.5, fontWeight: 700 }}>
              <KzCoinMark size={18} /> Kruz Points
            </span>
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 10.5, fontWeight: 700, padding: '3px 9px', borderRadius: 999, background: 'var(--bg-card)', color: 'var(--ink-muted)' }}>
              <ShieldCheck size={11} weight="fill" /> Non-cash
            </span>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10, flexWrap: 'wrap' }}>
            <div>
              <div style={{ fontSize: 32, fontWeight: 800, letterSpacing: '-0.03em' }}>
                {formatKz(kzBalance)} <span style={{ fontSize: 14, color: 'var(--ink-muted)' }}>KZ</span>
              </div>
              <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2 }}>
                Lifetime {Math.round(lifetimeEarnedKz)} KZ · {streakCount}-day streak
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

        {/* Slim 1-line Cash Payouts Notice */}
        <button
          onClick={() => onToast('Real-money conversion launches in a future phase')}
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
            <Coins size={18} color="var(--ink-secondary)" />
            Cash payouts &amp; conversion
          </span>
          <span style={{ fontSize: 10.5, fontWeight: 700, padding: '3px 9px', borderRadius: 99, background: 'var(--bg-card)', color: 'var(--ink-secondary)' }}>
            Coming soon
          </span>
        </button>

        {/* Active Post Market Positions */}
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
                      <Avatar initials={p.authorInitials} color={p.authorColor} src={p.authorAvatarUrl} size={30} />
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
                    <strong style={{ fontSize: 13.5 }}>{formatKz(liveVal)} KZ</strong>
                  </button>
                </div>
              );
            })}
          </div>
        )}

        <div>
          <div style={{ fontSize: 11, fontWeight: 800, letterSpacing: '0.06em', color: 'var(--ink-muted)', padding: '4px 4px 8px' }}>
            ACTIVITY
          </div>
          <div className="h-scroll" style={{ gap: 8 }}>
            {(['all', 'claims', 'market', 'royalties'] as const).map((f) => (
              <button
                key={f}
                onClick={() => setFilter(f)}
                style={{
                  flexShrink: 0,
                  padding: '6px 13px',
                  borderRadius: 99,
                  fontSize: 12,
                  fontWeight: 700,
                  textTransform: 'capitalize',
                  background: filter === f ? 'var(--btn-solid-bg)' : 'var(--bg-subtle)',
                  color: filter === f ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
                  border: filter === f ? '1px solid transparent' : '1px solid var(--border-hairline)',
                }}
              >
                {f}
              </button>
            ))}
          </div>
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
          {filtered.map((tx) => {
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
                    {credit ? '+' : '-'}{formatKz(Math.abs(tx.amountKz))} KZ
                  </div>
                  <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>{tx.timeAgo}</div>
                </div>
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
}
