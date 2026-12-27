import { useMemo, useState } from 'react';
import { BookmarkSimple, Flame, PaperPlaneRight, X } from '@phosphor-icons/react';
import {
  formatKz,
  kzBuyShares,
  kzFee,
  kzSellProceeds,
  kzSpotPrice,
} from '../engine/rustCore';
import type { PostMarketAsset } from '../types';
import { Avatar } from './Avatar';
import { AffiliateBadge, KzCoinMark, VerifiedSeal } from './Icons';
import { useDraggableSheet } from './useDraggableSheet';

function formatViewsShort(n: number): string {
  if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(1)}M`;
  if (n >= 1_000) return `${(n / 1_000).toFixed(1)}K`;
  return String(n);
}

const BUY_PRESETS = [10, 25, 50, 100];
const SELL_PCT_PRESETS = [25, 50, 75, 100];
const TIMEFRAMES = ['1H', '24H', '7D', 'ALL'] as const;
type Timeframe = (typeof TIMEFRAMES)[number];

interface TapeEntry {
  id: string;
  trader: string;
  side: 'buy' | 'sell';
  shares: number;
  kzAmount: number;
  time: string;
}

export function AreaLineChart({
  points,
  positive = true,
  height = 92,
}: {
  points: number[];
  positive?: boolean;
  height?: number;
}) {
  const min = Math.min(...points);
  const max = Math.max(...points);
  const span = Math.max(0.05, max - min);
  const w = 360;
  const h = height;
  const pad = 8;
  const coords = points.map((p, i) => ({
    x: pad + (i / Math.max(1, points.length - 1)) * (w - pad * 2),
    y: h - pad - ((p - min) / span) * (h - pad * 2),
  }));
  const lineD = coords
    .map((c, i) => `${i === 0 ? 'M' : 'L'}${c.x.toFixed(1)},${c.y.toFixed(1)}`)
    .join(' ');
  const areaD = `${lineD} L${coords[coords.length - 1].x.toFixed(1)},${h - pad} L${coords[0].x.toFixed(1)},${h - pad} Z`;
  const stroke = positive ? 'var(--emerald)' : 'var(--crimson)';
  const gradId = positive ? 'kz-area-up' : 'kz-area-dn';

  return (
    <svg width="100%" height={h} viewBox={`0 0 ${w} ${h}`} preserveAspectRatio="none" aria-hidden="true">
      <defs>
        <linearGradient id={gradId} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor={positive ? '#10B981' : '#EF4444'} stopOpacity="0.18" />
          <stop offset="100%" stopColor={positive ? '#10B981' : '#EF4444'} stopOpacity="0" />
        </linearGradient>
      </defs>
      <path d={areaD} fill={`url(#${gradId})`} />
      <path d={lineD} fill="none" stroke={stroke} strokeWidth="2.1" strokeLinecap="round" strokeLinejoin="round" />
      <circle cx={coords[coords.length - 1].x} cy={coords[coords.length - 1].y} r="3.2" fill={stroke} />
    </svg>
  );
}

function buildTimeframeSeries(base: number[], tf: Timeframe): number[] {
  if (base.length < 4) return base;
  if (tf === '1H') {
    const tail = base.slice(-5);
    return [tail[0], tail[0] * 1.02, tail[1] * 0.99, tail[2], tail[3] * 1.01, tail[4]];
  }
  if (tf === '7D') {
    return base.flatMap((v, i) =>
      i < base.length - 1 ? [v, Number(((v + base[i + 1]) / 2 + (i % 2 === 0 ? -0.07 : 0.08)).toFixed(2))] : [v],
    );
  }
  if (tf === 'ALL') {
    const start = Math.max(0.5, base[0] * 0.62);
    return [start, start * 1.18, start * 1.09, ...base];
  }
  return base;
}

interface PostMarketSheetProps {
  asset: PostMarketAsset;
  kzBalance: number;
  onTradeMarket: (
    assetId: string,
    side: 'buy' | 'sell',
    shares: number,
    kzDelta: number,
    newSupply: number,
  ) => void;
  onSendTraderChat: (assetId: string, text: string) => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}

/** Tight, zero-dead-space flat editorial Post Market sheet (`Overview | Activity | Chat`) powered by non-cash KZ. */
export function PostMarketSheet({
  asset,
  kzBalance,
  onTradeMarket,
  onSendTraderChat,
  onClose,
  onToast,
}: PostMarketSheetProps) {
  const [sheetTab, setSheetTab] = useState<'overview' | 'activity' | 'chat'>('overview');
  const [timeframe, setTimeframe] = useState<Timeframe>('24H');
  const [tradeMode, setTradeMode] = useState<'buy' | 'sell'>('buy');
  const [buyAmountKz, setBuyAmountKz] = useState<number>(25);
  const [customInput, setCustomInput] = useState('25');
  const [sellPct, setSellPct] = useState<number>(50);
  const [chatDraft, setChatDraft] = useState('');
  const [watchlisted, setWatchlisted] = useState(false);
  const [expandPreviewMedia, setExpandPreviewMedia] = useState(false);
  const sheet = useDraggableSheet({
    allowExpand: true,
    defaultHeight: 'min(84%, 700px)',
    expandedHeight: '94%',
    onDismiss: onClose,
  });
  const [tradeTape, setTradeTape] = useState<TapeEntry[]>([]);

  const spot = kzSpotPrice(asset.sharesSupply, asset.heatScore, asset.ageHours);
  const marketCapKz = spot * asset.sharesSupply;
  const chartPoints = useMemo(() => buildTimeframeSeries(asset.sparkline, timeframe), [asset.sparkline, timeframe]);
  const lowPt = Math.min(...chartPoints);
  const highPt = Math.max(...chartPoints);
  const deltaPct = useMemo(() => {
    if (timeframe === '24H') return asset.change24hPct;
    const first = chartPoints[0] || spot;
    const last = chartPoints[chartPoints.length - 1] || spot;
    return first > 0 ? ((last - first) / first) * 100 : asset.change24hPct;
  }, [asset.change24hPct, chartPoints, spot, timeframe]);
  const up = deltaPct >= 0;
  const effectiveBuyKz = Math.max(0, buyAmountKz);
  const buyShares = effectiveBuyKz > 0 ? kzBuyShares(asset.sharesSupply, effectiveBuyKz, asset.heatScore, asset.ageHours, 300) : 0;
  const sellQty = Math.round(((asset.ownedShares * sellPct) / 100) * 100) / 100;
  const sellOut = sellQty > 0 ? kzSellProceeds(asset.sharesSupply, sellQty, asset.heatScore, asset.ageHours, 300) : 0;
  const fee = tradeMode === 'buy' ? kzFee(effectiveBuyKz, 300) : kzFee(sellOut / 0.97, 300);
  const newSupplyPreview = tradeMode === 'buy' ? asset.sharesSupply + buyShares : Math.max(0, asset.sharesSupply - sellQty);
  const postTradeSpot = kzSpotPrice(newSupplyPreview, asset.heatScore, asset.ageHours);
  const impactPct = spot > 0 ? ((postTradeSpot - spot) / spot) * 100 : 0;
  const pnlKz = asset.ownedShares > 0 ? (spot - asset.avgEntryKz) * asset.ownedShares : 0;

  const holders = useMemo(() => {
    if (asset.sharesSupply <= 0 && asset.ownedShares <= 0) return [];
    const total = Math.max(0.01, asset.sharesSupply);
    const list = [
      ...(asset.ownedShares > 0
        ? [{ name: 'You', handle: 'you', initials: 'Y', color: '#2E323B', avatarUrl: undefined, shares: asset.ownedShares, pct: Math.min(100, (asset.ownedShares / total) * 100), isCreator: false, isYou: true }]
        : []),
    ];
    return list.sort((a, b) => b.shares - a.shares).slice(0, 5);
  }, [asset]);

  return (
    <div className="sheet-backdrop" onClick={onClose} style={{ ...sheet.backdropStyle, zIndex: 96 }}>
      <div
        className="sheet-panel"
        style={{
          ...sheet.panelStyle,
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
          background: 'var(--bg-subtle)',
        }}
        onClick={(e) => e.stopPropagation()}
      >
        <div {...sheet.handleProps} style={{ flexShrink: 0 }}>
          <div className="sheet-handle" />

          {/* Row 1: Compact Ticker + Campus Pill | Watchlist & Close */}
          <div style={{ padding: '8px 18px 10px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 6, flex: 1, minWidth: 0 }}>
              <strong style={{ fontSize: 16, fontWeight: 800, letterSpacing: '-0.02em', flexShrink: 0 }}>Post {asset.ticker.replace(/^\$/, '')}</strong>
              {asset.authorTier !== 'free' && (
                <VerifiedSeal size={13.5} variant={asset.authorTier.startsWith('org_') ? 'org' : asset.authorTier === 'gov_school' ? 'gov' : 'premium'} />
              )}
              {asset.affiliatedOrg && asset.affiliatedOrg.toLowerCase() !== 'null' && <AffiliateBadge orgName={asset.affiliatedOrg} avatarUrl={asset.affiliatedOrgAvatarUrl} size={14} />}
              <span
                style={{
                  fontSize: 10.5,
                  fontWeight: 700,
                  color: 'var(--ink-secondary)',
                  background: 'var(--bg-input)',
                  padding: '2px 8px',
                  borderRadius: 999,
                }}
              >
                {asset.campus}
              </span>
            </div>
            <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexShrink: 0 }}>
              <button
                className="top-circle-btn"
                style={{
                  width: 32,
                  height: 32,
                  background: watchlisted ? 'rgba(255,90,54,0.14)' : 'var(--bg-input)',
                  color: watchlisted ? 'var(--brand)' : 'var(--ink-secondary)',
                }}
                onClick={() => {
                  setWatchlisted((v) => {
                    const next = !v;
                    onToast(next ? `Added Post ${asset.ticker.replace(/^\$/, '')} to watchlist` : 'Removed from watchlist');
                    return next;
                  });
                }}
                aria-label="Watchlist"
              >
                <BookmarkSimple size={16} weight={watchlisted ? 'fill' : 'regular'} />
              </button>
              <button className="top-circle-btn" style={{ width: 32, height: 32 }} onClick={onClose} aria-label="Close">
                <X size={15} weight="bold" />
              </button>
            </div>
          </div>

          {/* Row 2: Clean Editorial Post Preview Card with crisp Media Thumbnail + tap-to-expand */}
          <div
            style={{
              margin: '0 18px 8px',
              padding: 10,
              borderRadius: 14,
              background: 'var(--dc-card-bg)',
              border: '1px solid var(--border-hairline)',
              display: 'flex',
              flexDirection: 'column',
              gap: 8,
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
              <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column', gap: 5 }}>
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 6 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6, minWidth: 0 }}>
                    <Avatar
                      initials={asset.authorInitials}
                      color={asset.authorColor}
                      src={asset.authorAvatarUrl}
                      size={20}
                      shape={asset.authorTier.startsWith('org_') ? 'square' : 'circle'}
                    />
                    <strong style={{ fontSize: 12, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                      {asset.authorName}
                    </strong>
                    <span style={{ fontSize: 11, color: 'var(--ink-muted)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                      @{asset.authorHandle}
                    </span>
                  </div>
                  <span style={{ fontSize: 10.5, color: 'var(--ink-muted)', fontWeight: 500, flexShrink: 0 }}>
                    {formatViewsShort(asset.views)} {asset.views === 1 ? 'view' : 'views'}
                  </span>
                </div>
                <div
                  style={{
                    fontSize: 12.5,
                    lineHeight: 1.4,
                    color: 'var(--ink-primary)',
                    display: '-webkit-box',
                    WebkitLineClamp: 2,
                    WebkitBoxOrient: 'vertical',
                    overflow: 'hidden',
                  }}
                >
                  {asset.postSnippet}
                </div>
              </div>

              {asset.mediaUrl && !expandPreviewMedia && (
                <button
                  type="button"
                  onClick={() => setExpandPreviewMedia(true)}
                  aria-label="Expand post media"
                  style={{
                    position: 'relative',
                    width: 58,
                    height: 58,
                    borderRadius: 10,
                    overflow: 'hidden',
                    flexShrink: 0,
                    border: '1px solid var(--border-hairline)',
                    padding: 0,
                  }}
                >
                  <img src={asset.mediaUrl} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                  {(asset.isVideo || (asset.mediaCount ?? 0) > 1) && (
                    <span
                      style={{
                        position: 'absolute',
                        right: 4,
                        bottom: 4,
                        borderRadius: 6,
                        background: 'rgba(10,11,14,0.82)',
                        color: '#FFFFFF',
                        fontSize: 9,
                        fontWeight: 700,
                        padding: '1.5px 4px',
                      }}
                    >
                      {asset.isVideo ? `▶ ${asset.videoDurationLabel || 'Video'}` : `+${(asset.mediaCount ?? 1) - 1}`}
                    </span>
                  )}
                </button>
              )}
            </div>

            {asset.mediaUrl && expandPreviewMedia && (
              <button
                type="button"
                onClick={() => setExpandPreviewMedia(false)}
                aria-label="Collapse post media"
                style={{
                  position: 'relative',
                  width: '100%',
                  height: 164,
                  borderRadius: 12,
                  overflow: 'hidden',
                  border: '1px solid var(--border-hairline)',
                  padding: 0,
                }}
              >
                <img src={asset.mediaUrl} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                <span
                  style={{
                    position: 'absolute',
                    right: 8,
                    bottom: 8,
                    borderRadius: 99,
                    background: 'rgba(10,11,14,0.82)',
                    color: '#FFFFFF',
                    fontSize: 10.5,
                    fontWeight: 600,
                    padding: '4px 9px',
                  }}
                >
                  {asset.isVideo ? `▶ ${asset.videoDurationLabel || 'Video'}` : (asset.mediaCount ?? 0) > 1 ? `${asset.mediaCount} photos · Tap to shrink` : 'Tap to shrink'}
                </span>
              </button>
            )}
          </div>
        </div>

        {/* 3 flat underline tabs: Overview | Activity | Chat */}
        <div style={{ display: 'flex', gap: 24, padding: '0 18px', borderBottom: '1px solid var(--border-hairline)', flexShrink: 0 }}>
          {(['overview', 'activity', 'chat'] as const).map((st) => (
            <button
              key={st}
              onClick={() => setSheetTab(st)}
              style={{
                padding: '10px 0',
                position: 'relative',
                fontSize: 13.5,
                fontWeight: sheetTab === st ? 700 : 500,
                color: sheetTab === st ? 'var(--ink-primary)' : 'var(--ink-muted)',
              }}
            >
              {st === 'overview' ? 'Overview' : st === 'activity' ? 'Activity' : `Chat (${asset.traderChat.length})`}
              {sheetTab === st && (
                <span style={{ position: 'absolute', left: 0, right: 0, bottom: 0, height: 2, background: 'var(--ink-primary)', borderRadius: 99 }} />
              )}
            </button>
          ))}
        </div>

        {sheetTab === 'overview' && (
          <div style={{ display: 'flex', flexDirection: 'column', flex: 1, minHeight: 0 }}>
          <div style={{ display: 'flex', flexDirection: 'column', flex: 1, minHeight: 0, overflowY: 'auto' }}>
            {/* Hero Price + Heat pill */}
            <div style={{ padding: '14px 18px 4px', display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
              <div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 7 }}>
                  <KzCoinMark size={21} />
                  <strong style={{ fontSize: 28, fontWeight: 800, letterSpacing: '-0.03em', fontVariantNumeric: 'tabular-nums' }}>
                    {formatKz(spot)}
                  </strong>
                  <span style={{ fontSize: 13.5, fontWeight: 700, color: 'var(--ink-muted)' }}>KZ</span>
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 6, marginTop: 3, fontSize: 12, fontWeight: 600 }}>
                  <span style={{ width: 6, height: 6, borderRadius: '50%', background: up ? 'var(--emerald)' : 'var(--crimson)' }} />
                  <span className={up ? 'v11-pos' : 'v11-neg'} style={{ fontVariantNumeric: 'tabular-nums' }}>
                    {up ? '+' : ''}
                    {deltaPct.toFixed(1)}%
                  </span>
                  <span style={{ color: 'var(--ink-muted)' }}>
                    {timeframe === '1H' ? 'past hour' : timeframe === '24H' ? 'today' : timeframe === '7D' ? 'past week' : 'all time'}
                  </span>
                </div>
              </div>
              <span
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 4,
                  padding: '4px 9px',
                  borderRadius: 999,
                  background: 'rgba(255,90,54,0.14)',
                  border: '1px solid rgba(255,90,54,0.35)',
                  color: 'var(--brand)',
                  fontSize: 11,
                  fontWeight: 700,
                }}
              >
                <Flame size={12} weight="fill" /> Heat {asset.heatScore}
              </span>
            </div>

            <div style={{ padding: '2px 0' }}>
              <AreaLineChart points={chartPoints} positive={up} height={92} />
            </div>

            {/* Timeframe switcher + L/H range */}
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '4px 18px 12px' }}>
              <div style={{ display: 'flex', gap: 4 }}>
                {TIMEFRAMES.map((tf) => {
                  const active = timeframe === tf;
                  return (
                    <button
                      key={tf}
                      onClick={() => setTimeframe(tf)}
                      style={{
                        padding: '4px 9px',
                        borderRadius: 6,
                        fontSize: 11,
                        fontWeight: active ? 700 : 600,
                        color: active ? (up ? 'var(--emerald)' : 'var(--crimson)') : 'var(--ink-muted)',
                        background: active ? (up ? 'rgba(16,185,129,0.14)' : 'rgba(239,68,68,0.14)') : 'transparent',
                      }}
                    >
                      {tf}
                    </button>
                  );
                })}
              </div>
              <span style={{ fontSize: 11, color: 'var(--ink-muted)', fontWeight: 500, fontVariantNumeric: 'tabular-nums' }}>
                L {formatKz(lowPt)} · H {formatKz(highPt)}
              </span>
            </div>

            {/* Flat 4-column hairline metric strip */}
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: 'repeat(4, 1fr)',
                borderTop: '1px solid var(--border-hairline)',
                borderBottom: '1px solid var(--border-hairline)',
              }}
            >
              {[
                { label: 'Volume', value: formatKz(asset.volumeKz) },
                { label: 'Mkt Cap', value: formatKz(marketCapKz) },
                { label: 'Holders', value: `${asset.holders}` },
                { label: 'Floor', value: '0.10' },
              ].map((stat, idx) => (
                <div key={stat.label} style={{ padding: '10px', borderRight: idx < 3 ? '1px solid var(--border-hairline)' : 'none' }}>
                  <div style={{ fontSize: 10.5, color: 'var(--ink-muted)', fontWeight: 500 }}>{stat.label}</div>
                  <div style={{ fontSize: 12.5, fontWeight: 700, marginTop: 1, fontVariantNumeric: 'tabular-nums' }}>{stat.value}</div>
                </div>
              ))}
            </div>

            {asset.ownedShares > 0 && (
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '10px 18px', borderBottom: '1px solid var(--border-hairline)' }}>
                <div>
                  <div style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--ink-primary)' }}>Position · {asset.ownedShares.toFixed(2)} sh</div>
                  <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>Avg entry {formatKz(asset.avgEntryKz)} KZ</div>
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                  <span className={pnlKz >= 0 ? 'v11-pos' : 'v11-neg'} style={{ fontWeight: 700, fontSize: 12.5, fontVariantNumeric: 'tabular-nums' }}>
                    {pnlKz >= 0 ? '+' : ''}
                    {formatKz(pnlKz)} KZ
                  </span>
                  <button
                    onClick={() => setTradeMode('sell')}
                    style={{ fontSize: 11, fontWeight: 700, padding: '4px 10px', borderRadius: 999, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)' }}
                  >
                    Sell
                  </button>
                </div>
              </div>
            )}

            {/* Compact Trade Panel */}
            <div style={{ padding: '12px 18px 16px', display: 'flex', flexDirection: 'column', gap: 10 }}>
              <div style={{ display: 'flex', gap: 20, borderBottom: '1px solid var(--border-hairline)' }}>
                {(['buy', 'sell'] as const).map((m) => (
                  <button
                    key={m}
                    onClick={() => setTradeMode(m)}
                    style={{
                      paddingBottom: 7,
                      position: 'relative',
                      fontSize: 13.5,
                      fontWeight: tradeMode === m ? 700 : 500,
                      color: tradeMode === m ? 'var(--ink-primary)' : 'var(--ink-muted)',
                    }}
                  >
                    {m === 'buy' ? 'Buy' : 'Sell'}
                    {tradeMode === m && (
                      <span style={{ position: 'absolute', left: 0, right: 0, bottom: 0, height: 2, background: 'var(--ink-primary)', borderRadius: 99 }} />
                    )}
                  </button>
                ))}
              </div>

              {tradeMode === 'buy' ? (
                <>
                  <div style={{ display: 'flex', gap: 6 }}>
                    {BUY_PRESETS.map((amt) => {
                      const sel = buyAmountKz === amt;
                      return (
                        <button
                          key={amt}
                          onClick={() => { setBuyAmountKz(amt); setCustomInput(String(amt)); }}
                          style={{
                            flex: 1,
                            height: 33,
                            borderRadius: 8,
                            fontSize: 12,
                            fontWeight: 700,
                            border: `1px solid ${sel ? 'var(--ink-primary)' : 'var(--border-hairline)'}`,
                            background: sel ? 'var(--btn-solid-bg)' : 'transparent',
                            color: sel ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
                          }}
                        >
                          {amt}
                        </button>
                      );
                    })}
                    <button
                      onClick={() => { const m = Math.floor(kzBalance); setBuyAmountKz(m); setCustomInput(String(m)); }}
                      style={{
                        flex: 1,
                        height: 33,
                        borderRadius: 8,
                        fontSize: 11.5,
                        fontWeight: 800,
                        border: `1px solid ${kzBalance > 0 && Math.abs(buyAmountKz - kzBalance) < 0.01 ? 'var(--ink-primary)' : 'var(--border-hairline)'}`,
                        background: kzBalance > 0 && Math.abs(buyAmountKz - kzBalance) < 0.01 ? 'var(--btn-solid-bg)' : 'transparent',
                        color: kzBalance > 0 && Math.abs(buyAmountKz - kzBalance) < 0.01 ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
                      }}
                    >
                      MAX
                    </button>
                  </div>

                  <div
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      height: 40,
                      borderRadius: 10,
                      background: 'var(--dc-input-bg)',
                      border: '1px solid var(--border-hairline)',
                      padding: '0 12px',
                    }}
                  >
                    <span style={{ fontSize: 12.5, color: 'var(--ink-muted)', fontWeight: 500 }}>Amount</span>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                      <input
                        value={customInput}
                        inputMode="decimal"
                        onChange={(e) => {
                          const cleaned = e.target.value.replace(/[^0-9.]/g, '').slice(0, 8);
                          setCustomInput(cleaned);
                          setBuyAmountKz(parseFloat(cleaned) || 0);
                        }}
                        style={{
                          width: 86,
                          textAlign: 'right',
                          background: 'transparent',
                          border: 'none',
                          outline: 'none',
                          fontSize: 14,
                          fontWeight: 700,
                          color: 'var(--ink-primary)',
                        }}
                      />
                      <span style={{ fontSize: 12, fontWeight: 700, color: 'var(--ink-secondary)' }}>KZ</span>
                    </div>
                  </div>
                </>
              ) : (
                <>
                  <div style={{ display: 'flex', gap: 8 }}>
                    {SELL_PCT_PRESETS.map((pct) => {
                      const sel = sellPct === pct;
                      return (
                        <button
                          key={pct}
                          onClick={() => setSellPct(pct)}
                          style={{
                            flex: 1,
                            height: 33,
                            borderRadius: 8,
                            fontSize: 12.5,
                            fontWeight: 700,
                            border: `1px solid ${sel ? 'var(--ink-primary)' : 'var(--border-hairline)'}`,
                            background: sel ? 'var(--btn-solid-bg)' : 'transparent',
                            color: sel ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
                          }}
                        >
                          {pct}%
                        </button>
                      );
                    })}
                  </div>
                  <div
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      height: 40,
                      borderRadius: 10,
                      background: 'var(--dc-input-bg)',
                      border: '1px solid var(--border-hairline)',
                      padding: '0 12px',
                    }}
                  >
                    <span style={{ fontSize: 12.5, color: 'var(--ink-muted)', fontWeight: 500 }}>Shares</span>
                    <strong style={{ fontSize: 14, fontWeight: 700, color: 'var(--ink-primary)', fontVariantNumeric: 'tabular-nums' }}>
                      {sellQty.toFixed(2)} sh
                    </strong>
                  </div>
                </>
              )}
            </div>
          </div>

          {/* Sticky bottom order dock (keeps sheet height locked across every tab) */}
          <div
            style={{
              flexShrink: 0,
              borderTop: '1px solid var(--border-hairline)',
              background: 'var(--bg-subtle)',
              padding: '12px 18px 14px',
              display: 'flex',
              flexDirection: 'column',
              gap: 8,
            }}
          >
            <div style={{ display: 'flex', flexDirection: 'column', gap: 3, fontSize: 11.5, fontVariantNumeric: 'tabular-nums' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                <span style={{ color: 'var(--ink-primary)', fontWeight: 600 }}>
                  {tradeMode === 'buy' ? `Est. receive ${buyShares.toFixed(2)} sh` : `Est. proceeds ${formatKz(sellOut)} KZ`}
                </span>
                <span style={{ fontWeight: 700, color: impactPct >= 0 ? 'var(--emerald)' : 'var(--crimson)' }}>
                  Impact {impactPct >= 0 ? '+' : ''}
                  {impactPct.toFixed(1)}%
                </span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--ink-muted)' }}>
                <span>Fee 3% (1% creator · {formatKz(fee)} KZ)</span>
                <span>Bal: {formatKz(kzBalance)} KZ</span>
              </div>
            </div>

            <button
              className="btn-primary"
              style={{ height: 44, borderRadius: 999, fontSize: 14.5 }}
              disabled={tradeMode === 'buy' ? effectiveBuyKz <= 0 || kzBalance < effectiveBuyKz : sellQty <= 0}
              onClick={() => {
                if (tradeMode === 'buy') {
                  onTradeMarket(asset.id, 'buy', buyShares, -effectiveBuyKz, asset.sharesSupply + buyShares);
                  setTradeTape((prev) => [
                    { id: `t-${Date.now()}`, trader: 'you', side: 'buy', shares: buyShares, kzAmount: effectiveBuyKz, time: 'now' },
                    ...prev,
                  ]);
                  onToast(`Bought ${buyShares.toFixed(2)} sh for ${formatKz(effectiveBuyKz)} KZ`);
                } else {
                  onTradeMarket(asset.id, 'sell', sellQty, sellOut, Math.max(0, asset.sharesSupply - sellQty));
                  setTradeTape((prev) => [
                    { id: `t-${Date.now()}`, trader: 'you', side: 'sell', shares: sellQty, kzAmount: sellOut, time: 'now' },
                    ...prev,
                  ]);
                  onToast(`Sold ${sellQty.toFixed(2)} sh for ${formatKz(sellOut)} KZ`);
                }
              }}
            >
              {tradeMode === 'buy' ? `Buy ${formatKz(effectiveBuyKz)} KZ` : `Sell ${sellPct}%`}
            </button>

            <div style={{ fontSize: 11, color: 'var(--ink-muted)', textAlign: 'center' }}>
              Non-cash Kruz Points (KZ) · No cash conversion yet
            </div>
          </div>
          </div>
        )}

        {sheetTab === 'activity' && (
          <div style={{ flex: 1, minHeight: 0, overflowY: 'auto', padding: '12px 0 18px' }}>
            <div style={{ padding: '0 18px 10px' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12, marginBottom: 6 }}>
                <strong style={{ color: 'var(--ink-primary)' }}>Top 5 holders</strong>
                <span style={{ color: 'var(--ink-muted)' }}>62% of supply · 0.10 KZ floor</span>
              </div>
              <div style={{ height: 6, borderRadius: 99, background: 'var(--bg-input)', overflow: 'hidden' }}>
                <div style={{ width: '62%', height: '100%', borderRadius: 99, background: 'var(--emerald)' }} />
              </div>
            </div>

            {holders.map((h) => (
              <div
                key={`${h.handle}-${h.isYou}`}
                style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '8px 18px' }}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                  <Avatar initials={h.initials} color={h.color} src={h.avatarUrl} size={30} />
                  <div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                      <strong style={{ fontSize: 13 }}>{h.name}</strong>
                      {h.isCreator && (
                        <span style={{ fontSize: 9.5, fontWeight: 700, color: 'var(--brand)', background: 'rgba(255,90,54,0.14)', padding: '1px 6px', borderRadius: 99 }}>
                          Creator
                        </span>
                      )}
                      {h.isYou && (
                        <span style={{ fontSize: 9.5, fontWeight: 700, color: 'var(--emerald)', background: 'rgba(16,185,129,0.14)', padding: '1px 6px', borderRadius: 99 }}>
                          You
                        </span>
                      )}
                    </div>
                    <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>@{h.handle}</div>
                  </div>
                </div>
                <div style={{ textAlign: 'right', fontVariantNumeric: 'tabular-nums' }}>
                  <div style={{ fontSize: 12.5, fontWeight: 700 }}>{h.shares.toFixed(2)} sh</div>
                  <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>{h.pct.toFixed(1)}%</div>
                </div>
              </div>
            ))}

            <div className="dc-cat-label" style={{ padding: '14px 18px 6px', borderTop: '1px solid var(--border-hairline)', marginTop: 8 }}>
              Recent Trades
            </div>
            {tradeTape.map((t) => (
              <div
                key={t.id}
                style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '8px 18px', fontSize: 12.5 }}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <span
                    style={{
                      fontSize: 10,
                      fontWeight: 800,
                      padding: '2px 7px',
                      borderRadius: 6,
                      color: t.side === 'buy' ? 'var(--emerald)' : 'var(--crimson)',
                      background: t.side === 'buy' ? 'rgba(16,185,129,0.14)' : 'rgba(239,68,68,0.14)',
                    }}
                  >
                    {t.side.toUpperCase()}
                  </span>
                  <strong>{t.trader}</strong>
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10, fontVariantNumeric: 'tabular-nums' }}>
                  <span style={{ color: 'var(--ink-secondary)', fontWeight: 600 }}>
                    {t.shares.toFixed(2)} sh · {formatKz(t.kzAmount)} KZ
                  </span>
                  <span style={{ color: 'var(--ink-muted)', fontSize: 11 }}>{t.time}</span>
                </div>
              </div>
            ))}
          </div>
        )}

        {sheetTab === 'chat' && (
          <div style={{ display: 'flex', flexDirection: 'column', flex: 1, minHeight: 0 }}>
            <div className="sheet-body" style={{ flex: 1, minHeight: 0, overflowY: 'auto', gap: 14 }}>
              {asset.traderChat.length === 0 ? (
                <div style={{ padding: 28, textAlign: 'center', fontSize: 13, color: 'var(--ink-muted)' }}>
                  No trader comments yet. Start the conversation.
                </div>
              ) : (
                asset.traderChat.map((m) => (
                  <div key={m.id} style={{ display: 'flex', gap: 10 }}>
                    <Avatar initials={m.initials} color={m.color} src={m.avatarUrl} size={32} />
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
                        <strong style={{ fontSize: 13 }}>{m.author}</strong>
                        <span
                          style={{
                            fontSize: 10.5,
                            fontWeight: 700,
                            color: m.pnlPct >= 0 ? 'var(--emerald)' : 'var(--crimson)',
                            fontVariantNumeric: 'tabular-nums',
                          }}
                        >
                          {m.shares.toFixed(1)} sh · {m.pnlPct >= 0 ? '+' : ''}
                          {m.pnlPct}%
                        </span>
                        <span style={{ fontSize: 11, color: 'var(--ink-muted)' }}>{m.time}</span>
                      </div>
                      <div style={{ fontSize: 13.5, color: 'var(--ink-secondary)', marginTop: 2 }}>{m.text}</div>
                    </div>
                  </div>
                ))
              )}
            </div>
            <div className="dc-composer" style={{ flexShrink: 0 }}>
              <div className="dc-input-box">
                <input
                  placeholder="Say something to holders..."
                  value={chatDraft}
                  onChange={(e) => setChatDraft(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' && chatDraft.trim()) {
                      onSendTraderChat(asset.id, chatDraft.trim());
                      setChatDraft('');
                    }
                  }}
                />
              </div>
              <button
                className="top-circle-btn"
                style={{
                  width: 36,
                  height: 36,
                  background: chatDraft.trim() ? 'var(--brand)' : 'var(--bg-input)',
                  color: chatDraft.trim() ? '#FFFFFF' : 'var(--ink-muted)',
                }}
                onClick={() => {
                  if (!chatDraft.trim()) return;
                  onSendTraderChat(asset.id, chatDraft.trim());
                  setChatDraft('');
                }}
              >
                <PaperPlaneRight size={16} weight="fill" />
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
