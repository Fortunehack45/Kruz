import { useEffect, useMemo, useState } from 'react';
import { ArrowLeft, BookmarkSimple, Flame, PaperPlaneRight, Play, X } from '@phosphor-icons/react';
import { formatKz } from '../engine/rustCore';
import { MediaGrid } from './MediaGrid';
import { PulsePostCard } from './PulsePostCard';
import { SquadPostCard } from './SquadPostCard';
import type { CommunityItem, PostMediaItem, PulsePost, ReelItem, SquadPost } from '../types';

// Exact linear bonding-curve math matching Postgres `execute_kz_trade_v2`:
// spot(S) = 1.00 + 0.04 * S, cost(S, d) = d * (1 + 0.04 * S) + 0.02 * d^2, fee = 3% (1% creator, 2% protocol).
const CURVE_BASE_KZ = 1.0;
const CURVE_SLOPE_KZ = 0.04;
const TOTAL_FEE_RATE = 0.03;
const CREATOR_FEE_RATE = 0.01;
const WATCHLIST_KEY = 'kruz_market_watchlist_v1';

function curveSpotPrice(supply: number): number {
  return CURVE_BASE_KZ + CURVE_SLOPE_KZ * Math.max(0, supply);
}

function curveBuyQuote(supply: number, grossKz: number): { shares: number; totalFee: number; creatorFee: number; protocolFee: number; net: number } {
  const s = Math.max(0, supply);
  const gross = Math.max(0, grossKz);
  const totalFee = gross * TOTAL_FEE_RATE;
  const creatorFee = gross * CREATOR_FEE_RATE;
  const protocolFee = totalFee - creatorFee;
  const net = Math.max(0, gross - totalFee);
  const b = CURVE_BASE_KZ + CURVE_SLOPE_KZ * s;
  const shares = net > 0 ? (-b + Math.sqrt(b * b + 0.08 * net)) / CURVE_SLOPE_KZ : 0;
  return { shares: Math.max(0, shares), totalFee, creatorFee, protocolFee, net };
}

function curveSellQuote(supply: number, sharesToSell: number): { gross: number; totalFee: number; creatorFee: number; protocolFee: number; net: number } {
  const s = Math.max(0, supply);
  const d = Math.max(0, Math.min(s, sharesToSell));
  const nextS = Math.max(0, s - d);
  const gross = d > 0 ? d * (CURVE_BASE_KZ + CURVE_SLOPE_KZ * nextS) + 0.02 * d * d : 0;
  const totalFee = gross * TOTAL_FEE_RATE;
  const creatorFee = gross * CREATOR_FEE_RATE;
  const protocolFee = totalFee - creatorFee;
  return { gross, totalFee, creatorFee, protocolFee, net: Math.max(0, gross - totalFee) };
}

function readWatchlist(): Set<string> {
  try {
    const raw = localStorage.getItem(WATCHLIST_KEY);
    const parsed = raw ? JSON.parse(raw) : [];
    return new Set(Array.isArray(parsed) ? parsed.map(String) : []);
  } catch {
    return new Set();
  }
}

function writeWatchlist(set: Set<string>) {
  try {
    localStorage.setItem(WATCHLIST_KEY, JSON.stringify(Array.from(set).slice(0, 200)));
  } catch {}
}
import { getPostMarketActivity } from '../services/kruzApi';
import type { PostMarketAsset } from '../types';
import { Avatar } from './Avatar';
import { AffiliateBadge, KzCoinMark, VerifiedSeal } from './Icons';
import { PersonRowSkeleton } from './KruzSkeleton';

function formatViewsShort(n: number): string {
  if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(1)}M`;
  if (n >= 1_000) return `${(n / 1_000).toFixed(1)}K`;
  return String(n);
}

function fmtTradeAge(iso?: string): string {
  if (!iso) return 'now';
  const ms = Date.parse(iso);
  if (!Number.isFinite(ms)) return 'now';
  const sec = Math.max(0, Math.floor((Date.now() - ms) / 1000));
  if (sec < 60) return 'now';
  if (sec < 3600) return `${Math.floor(sec / 60)}m`;
  if (sec < 86400) return `${Math.floor(sec / 3600)}h`;
  return `${Math.floor(sec / 86400)}d`;
}

const BUY_PRESETS = [1, 5, 10, 25];
const SELL_PCT_PRESETS = [25, 50, 75, 100];
const TIMEFRAMES = ['1H', '24H', '7D', 'ALL'] as const;
type Timeframe = (typeof TIMEFRAMES)[number];
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const VIDEO_URL_RE = /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i;

function MarketMediaThumb({
  mediaUrl,
  thumbnailUrl,
  isVideo,
}: {
  mediaUrl?: string;
  thumbnailUrl?: string;
  isVideo?: boolean;
}) {
  const [failed, setFailed] = useState(false);
  const src = thumbnailUrl || mediaUrl;
  const srcIsVideo = Boolean(src && VIDEO_URL_RE.test(src));

  if (!src || failed) {
    return (
      <div style={{ width: '100%', height: '100%', background: '#14161C', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
        {isVideo ? <Play size={16} weight="fill" color="#FFFFFF" /> : null}
      </div>
    );
  }
  if (srcIsVideo) {
    return (
      <video
        src={`${src}#t=0.5`}
        muted
        playsInline
        preload="metadata"
        onError={() => setFailed(true)}
        style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block', pointerEvents: 'none' }}
      />
    );
  }
  return (
    <img
      src={src}
      alt=""
      onError={() => setFailed(true)}
      style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }}
    />
  );
}

export function AreaLineChart({
  points,
  positive = true,
  height = 116,
  scrubIndex = null,
  onScrub,
}: {
  points: number[];
  positive?: boolean;
  height?: number;
  scrubIndex?: number | null;
  onScrub?: (idx: number | null) => void;
}) {
  const safe = points.length >= 2 ? points : [points[0] ?? 1, points[0] ?? 1];
  const min = Math.min(...safe);
  const max = Math.max(...safe);
  const span = max - min;
  const isFlat = span < 0.001;
  const w = 360;
  const h = height;
  const padH = 14;
  const padV = 14;
  const coords = safe.map((p, i) => ({
    x: padH + (i / Math.max(1, safe.length - 1)) * (w - padH * 2),
    y: isFlat ? h / 2 : h - padV - ((p - min) / span) * (h - padV * 2),
  }));

  let lineD = `M${coords[0].x.toFixed(1)},${coords[0].y.toFixed(1)}`;
  for (let i = 0; i < coords.length - 1; i++) {
    const c0 = coords[i];
    const c1 = coords[i + 1];
    const cx = (c0.x + c1.x) / 2;
    lineD += ` C${cx.toFixed(1)},${c0.y.toFixed(1)} ${cx.toFixed(1)},${c1.y.toFixed(1)} ${c1.x.toFixed(1)},${c1.y.toFixed(1)}`;
  }
  const areaD = `${lineD} L${coords[coords.length - 1].x.toFixed(1)},${h} L${coords[0].x.toFixed(1)},${h} Z`;
  const stroke = positive ? 'var(--emerald)' : 'var(--crimson)';
  const gradId = positive ? 'kz-area-up-v41' : 'kz-area-dn-v41';
  const activePt = scrubIndex !== null ? coords[Math.max(0, Math.min(coords.length - 1, scrubIndex))] : coords[coords.length - 1];

  return (
    <svg
      width="100%"
      height={h}
      viewBox={`0 0 ${w} ${h}`}
      preserveAspectRatio="none"
      aria-hidden="true"
      onPointerMove={(e) => {
        if (!onScrub) return;
        const rect = e.currentTarget.getBoundingClientRect();
        const frac = Math.max(0, Math.min(1, (e.clientX - rect.left) / Math.max(1, rect.width)));
        onScrub(Math.round(frac * (safe.length - 1)));
      }}
      onPointerLeave={() => onScrub?.(null)}
      style={{ display: 'block', touchAction: 'none' }}
    >
      <defs>
        <linearGradient id={gradId} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor={positive ? '#10B981' : '#EF4444'} stopOpacity={isFlat ? '0.08' : '0.22'} />
          <stop offset="100%" stopColor={positive ? '#10B981' : '#EF4444'} stopOpacity="0" />
        </linearGradient>
      </defs>
      <line
        x1={padH}
        y1={coords[0].y}
        x2={w - padH}
        y2={coords[0].y}
        stroke="var(--ink-muted)"
        strokeOpacity="0.22"
        strokeWidth="1"
        strokeDasharray="4 4"
      />
      <path d={areaD} fill={`url(#${gradId})`} />
      <path d={lineD} fill="none" stroke={stroke} strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" />
      {scrubIndex !== null && (
        <line
          x1={activePt.x}
          y1={6}
          x2={activePt.x}
          y2={h - 6}
          stroke="var(--ink-muted)"
          strokeOpacity="0.35"
          strokeWidth="1"
        />
      )}
      <circle cx={activePt.x} cy={activePt.y} r="7" fill={positive ? '#10B981' : '#EF4444'} fillOpacity="0.24" />
      <circle cx={activePt.x} cy={activePt.y} r="3.6" fill={stroke} />
    </svg>
  );
}

interface PostMarketSheetProps {
  asset: PostMarketAsset;
  kzBalance: number;
  pulsePost?: PulsePost;
  squadPost?: SquadPost;
  reelItem?: ReelItem;
  communities?: CommunityItem[];
  currentUserHandle?: string;
  onOpenPost?: (postId: string, kind?: 'pulse' | 'squad' | 'reel') => void;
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

/** Minimalist borderless Kruz Post Market sheet backed strictly by live Supabase holders & trades. */
export function PostMarketSheet({
  asset,
  kzBalance,
  pulsePost,
  squadPost,
  reelItem,
  communities = [],
  currentUserHandle = '',
  onOpenPost,
  onTradeMarket,
  onSendTraderChat,
  onClose,
  onToast,
}: PostMarketSheetProps) {
  const [sheetTab, setSheetTab] = useState<'overview' | 'activity' | 'chat'>('overview');
  const [timeframe, setTimeframe] = useState<Timeframe>('24H');
  const [tradeMode, setTradeMode] = useState<'buy' | 'sell'>('buy');
  const [buyAmountKz, setBuyAmountKz] = useState<number>(() => {
    const safeMax = Math.max(0.1, Math.floor(kzBalance * 100) / 100);
    return kzBalance >= 5 ? 5 : safeMax;
  });
  const [customInput, setCustomInput] = useState(() => {
    const safeMax = Math.max(0.1, Math.floor(kzBalance * 100) / 100);
    const init = kzBalance >= 5 ? 5 : safeMax;
    return Number.isInteger(init) ? String(init) : init.toFixed(2);
  });
  const [sellPct, setSellPct] = useState<number>(50);
  const [chatDraft, setChatDraft] = useState('');
  const [watchlisted, setWatchlisted] = useState(() => readWatchlist().has(asset.id));
  const [cooldownUntil, setCooldownUntil] = useState(0);
  const [cooldownSec, setCooldownSec] = useState(0);
  const [expandPreviewMedia, setExpandPreviewMedia] = useState(false);
  const [scrubIdx, setScrubIdx] = useState<number | null>(null);
  const [refreshNonce, setRefreshNonce] = useState(0);

  const rawPostId = asset.id.startsWith('pm-') ? asset.id.slice(3) : asset.id;
  const isRealPost = UUID_RE.test(rawPostId);

  const [activityLoading, setActivityLoading] = useState(isRealPost);
  const [liveSupply, setLiveSupply] = useState(asset.sharesSupply);
  const [liveVolume, setLiveVolume] = useState(asset.volumeKz);
  const [liveCreatorRoyalties, setLiveCreatorRoyalties] = useState(0);
  const [liveProtocolFees, setLiveProtocolFees] = useState(0);
  const [liveHoldersCount, setLiveHoldersCount] = useState(asset.holders);
  const [liveHeat, setLiveHeat] = useState(asset.heatScore);
  const [liveFloor, setLiveFloor] = useState(asset.priceFloorKz || 0.1);
  const [liveTopPct, setLiveTopPct] = useState(0);
  const [liveOwnedShares, setLiveOwnedShares] = useState(asset.ownedShares);
  const [liveAvgEntryKz, setLiveAvgEntryKz] = useState(asset.avgEntryKz);
  const [holders, setHolders] = useState<NonNullable<Awaited<ReturnType<typeof getPostMarketActivity>>>['holders']>([]);
  const [recentTrades, setRecentTrades] = useState<NonNullable<Awaited<ReturnType<typeof getPostMarketActivity>>>['recentTrades']>([]);
  const [priceHistory, setPriceHistory] = useState<Array<{ t: string; p: number }>>([]);

  useEffect(() => {
    setLiveOwnedShares(asset.ownedShares);
    setLiveAvgEntryKz(asset.avgEntryKz);
  }, [asset.ownedShares, asset.avgEntryKz]);

  useEffect(() => {
    if (cooldownUntil <= Date.now()) {
      setCooldownSec(0);
      return;
    }
    const tick = () => {
      const rem = Math.max(0, Math.ceil((cooldownUntil - Date.now()) / 1000));
      setCooldownSec(rem);
    };
    tick();
    const id = window.setInterval(tick, 250);
    return () => window.clearInterval(id);
  }, [cooldownUntil]);

  useEffect(() => {
    let active = true;
    if (!isRealPost) {
      setActivityLoading(false);
      return;
    }
    setActivityLoading(holders.length === 0 && recentTrades.length === 0);
    void getPostMarketActivity(rawPostId).then((res) => {
      if (!active || !res) {
        if (active) setActivityLoading(false);
        return;
      }
      if (res.hasMarket) {
        setLiveSupply(res.sharesSupply);
        setLiveVolume(res.volumeKz);
        setLiveCreatorRoyalties(res.creatorRoyaltiesKz || 0);
        setLiveProtocolFees(res.protocolFeesKz || 0);
        setLiveHoldersCount(res.holdersCount);
        setLiveHeat(res.heatScore);
        setLiveFloor(res.priceFloorKz);
        setLiveTopPct(res.topHoldersPct);
        setLiveOwnedShares(res.ownedShares ?? 0);
        setLiveAvgEntryKz(res.avgEntryKz ?? 0);
      }
      setHolders(res.holders);
      setRecentTrades(res.recentTrades);
      setPriceHistory(res.priceHistory);
      setActivityLoading(false);
    });
    return () => { active = false; };
  }, [rawPostId, isRealPost, refreshNonce]);

  const spot = curveSpotPrice(liveSupply);
  const marketCapKz = spot * liveSupply;

  const chartPoints = useMemo(() => {
    const now = Date.now();
    const windowMs =
      timeframe === '1H' ? 3_600_000 : timeframe === '24H' ? 86_400_000 : timeframe === '7D' ? 7 * 86_400_000 : Number.POSITIVE_INFINITY;
    const filtered = priceHistory.filter((pt) => {
      if (!Number.isFinite(windowMs)) return true;
      const ms = Date.parse(pt.t);
      return Number.isFinite(ms) && now - ms <= windowMs;
    });
    if (filtered.length >= 2) return filtered.map((pt) => pt.p);
    if (filtered.length === 1) return [CURVE_BASE_KZ, filtered[0].p];
    return [spot, spot];
  }, [priceHistory, timeframe, spot]);

  const displayPrice = scrubIdx !== null ? (chartPoints[scrubIdx] ?? spot) : spot;
  const lowPt = Math.min(...chartPoints);
  const highPt = Math.max(...chartPoints);
  const firstPt = timeframe === 'ALL' ? CURVE_BASE_KZ : (chartPoints[0] || CURVE_BASE_KZ);
  const lastPt = chartPoints[chartPoints.length - 1] || spot;
  const deltaPct = firstPt > 0 && Math.abs(lastPt - firstPt) > 0.0001 ? ((lastPt - firstPt) / firstPt) * 100 : 0;
  const up = deltaPct >= 0;
  const accentColor = up ? 'var(--emerald)' : 'var(--crimson)';

  const effectiveBuyKz = Math.max(0, Math.min(500, buyAmountKz));
  const buyQuote = curveBuyQuote(liveSupply, effectiveBuyKz);
  const buyShares = buyQuote.shares;
  const sellQty = Math.round(((liveOwnedShares * sellPct) / 100) * 10000) / 10000;
  const sellQuote = curveSellQuote(liveSupply, sellQty);
  const sellOut = sellQuote.net;
  const creatorFeeEst = tradeMode === 'buy' ? buyQuote.creatorFee : sellQuote.creatorFee;
  const protocolFeeEst = tradeMode === 'buy' ? buyQuote.protocolFee : sellQuote.protocolFee;
  const newSupplyPreview = tradeMode === 'buy' ? liveSupply + buyShares : Math.max(0, liveSupply - sellQty);
  const postTradeSpot = curveSpotPrice(newSupplyPreview);
  const impactPct = spot > 0 ? ((postTradeSpot - spot) / spot) * 100 : 0;
  const pnlKz = liveOwnedShares > 0 ? (spot - liveAvgEntryKz) * liveOwnedShares : 0;
  const pnlPct = liveOwnedShares > 0 && liveAvgEntryKz > 0 ? ((spot - liveAvgEntryKz) / liveAvgEntryKz) * 100 : 0;
  const breakEvenKz = liveOwnedShares > 0 && liveAvgEntryKz > 0 ? liveAvgEntryKz / (1 - TOTAL_FEE_RATE) : 0;

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 270,
        background: 'var(--bg-canvas)',
        display: 'flex',
        flexDirection: 'column',
        overflow: 'hidden',
      }}
    >
      <div
        style={{
          width: '100%',
          maxWidth: 680,
          margin: '0 auto',
          height: '100%',
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
          background: 'var(--bg-canvas)',
          paddingBottom: 'env(safe-area-inset-bottom, 0px)',
        }}
      >
        <div style={{ flexShrink: 0 }}>
          {/* Sticky Standalone Top Header */}
          <div
            style={{
              height: 56,
              padding: '0 16px',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: 10,
              borderBottom: '1px solid var(--border-hairline)',
              background: 'var(--bg-canvas)',
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
              <button
                type="button"
                className="top-circle-btn"
                style={{ width: 34, height: 34 }}
                onClick={onClose}
                aria-label="Back"
              >
                <ArrowLeft size={18} weight="bold" />
              </button>
              <KzCoinMark size={18} />
              <strong style={{ fontSize: 18, fontWeight: 800, letterSpacing: '-0.03em' }}>Post Market</strong>
              {asset.campus && (
                <span
                  style={{
                    fontSize: 11,
                    fontWeight: 700,
                    color: 'var(--ink-secondary)',
                    background: 'var(--bg-input)',
                    padding: '2.5px 8px',
                    borderRadius: 999,
                  }}
                >
                  {asset.campus}
                </span>
              )}
            </div>
            <button
              type="button"
              className="top-circle-btn"
              style={{
                width: 34,
                height: 34,
                background: watchlisted ? 'rgba(255,79,4,0.14)' : 'var(--bg-input)',
                color: watchlisted ? 'var(--brand)' : 'var(--ink-secondary)',
              }}
              onClick={() => {
                setWatchlisted((v) => {
                  const next = !v;
                  const wl = readWatchlist();
                  if (next) wl.add(asset.id);
                  else wl.delete(asset.id);
                  writeWatchlist(wl);
                  onToast(next ? `Watching ${asset.authorName || `@${asset.authorHandle}`}` : `Removed ${asset.authorName || `@${asset.authorHandle}`} from watchlist`);
                  return next;
                });
              }}
              aria-label="Watchlist"
            >
              <BookmarkSimple size={16} weight={watchlisted ? 'fill' : 'regular'} />
            </button>
          </div>
          <div style={{ height: 10 }} />

          {/* Compact Exes-style Post Market preview card — avatar + text + right square thumbnail, tap to open */}
          {(() => {
            const previewMedia: PostMediaItem[] = pulsePost?.mediaItems?.length
              ? pulsePost.mediaItems
              : pulsePost?.imageUrl
                ? [{ url: pulsePost.imageUrl, type: 'image' }]
                : squadPost?.mediaItems?.length
                  ? squadPost.mediaItems
                  : squadPost?.imageUrl
                    ? [{ url: squadPost.imageUrl, type: 'image' }]
                    : reelItem
                      ? [{ url: reelItem.thumbnailUrl || reelItem.videoPosterUrl || reelItem.videoUrl || '', type: 'video' }]
                      : asset.mediaItems?.length
                        ? asset.mediaItems
                        : asset.mediaUrl
                          ? [{ url: asset.mediaUrl, type: asset.isVideo || VIDEO_URL_RE.test(asset.mediaUrl) ? 'video' : 'image', thumbnailUrl: asset.thumbnailUrl, durationLabel: asset.videoDurationLabel }]
                          : asset.thumbnailUrl
                            ? [{ url: asset.thumbnailUrl, type: 'image' }]
                            : [];
            const resolvedKind: 'pulse' | 'squad' | 'reel' = pulsePost
              ? 'pulse'
              : squadPost
                ? 'squad'
                : reelItem
                  ? 'reel'
                  : (asset.postKind || 'pulse');
            const openTargetPost = () => {
              if (rawPostId && onOpenPost) onOpenPost(rawPostId, resolvedKind);
            };
            const cardName = pulsePost
              ? pulsePost.author.name
              : squadPost
                ? (squadPost.anonymousMask ? 'Anonymous' : squadPost.author.replace(/^u\//, ''))
                : reelItem
                  ? (reelItem.creator.name || `@${reelItem.creator.handle}`)
                  : asset.authorName;
            const cardHandle = pulsePost
              ? `@${pulsePost.author.handle}`
              : squadPost
                ? squadPost.community
                : reelItem
                  ? `@${reelItem.creator.handle}`
                  : `@${asset.authorHandle}`;
            const cardInitials = pulsePost
              ? pulsePost.author.initials
              : squadPost
                ? (squadPost.community.replace(/^k\//i, '').slice(0, 2).toUpperCase() || 'SQ')
                : reelItem
                  ? reelItem.creator.initials
                  : asset.authorInitials;
            const cardColor = pulsePost
              ? pulsePost.author.accentColor
              : squadPost
                ? (squadPost.communityColor || '#2E323B')
                : reelItem
                  ? reelItem.creator.accentColor
                  : asset.authorColor;
            const cardAvatar = pulsePost
              ? pulsePost.author.avatarUrl
              : squadPost
                ? (squadPost.anonymousMask ? undefined : squadPost.authorAvatarUrl)
                : reelItem
                  ? reelItem.creator.avatarUrl
                  : asset.authorAvatarUrl;
            const cardSquare = pulsePost
              ? pulsePost.author.avatarShape === 'square'
              : squadPost
                ? true
                : reelItem
                  ? reelItem.creator.avatarShape === 'square'
                  : (asset.authorTier.startsWith('org_') && asset.authorIsSquare);
            const cardVerified = pulsePost
              ? pulsePost.author.verified
              : squadPost
                ? (!squadPost.anonymousMask && Boolean(squadPost.authorVerified))
                : reelItem
                  ? reelItem.creator.verified
                  : asset.authorTier !== 'free';
            const cardVariant: 'org' | 'gov' | 'premium' = pulsePost
              ? (pulsePost.author.isGov ? 'gov' : pulsePost.author.avatarShape === 'square' ? 'org' : 'premium')
              : squadPost
                ? (squadPost.authorIsGov ? 'gov' : squadPost.authorIsOrg ? 'org' : 'premium')
                : reelItem
                  ? (reelItem.creator.isGov ? 'gov' : reelItem.creator.avatarShape === 'square' ? 'org' : 'premium')
                  : (asset.authorTier.startsWith('org_') ? 'org' : asset.authorTier === 'gov_school' ? 'gov' : 'premium');
            const rawAffOrg = pulsePost
              ? pulsePost.author.affiliatedOrg
              : squadPost
                ? (squadPost.anonymousMask ? undefined : squadPost.affiliatedOrg)
                : reelItem
                  ? reelItem.creator.affiliatedOrg
                  : asset.affiliatedOrg;
            const cardAffOrg = rawAffOrg && rawAffOrg.toLowerCase() !== 'null' ? rawAffOrg : undefined;
            const cardAffUrl = pulsePost
              ? pulsePost.author.affiliatedOrgAvatarUrl
              : squadPost
                ? (squadPost.anonymousMask ? undefined : squadPost.affiliatedOrgAvatarUrl)
                : reelItem
                  ? reelItem.creator.affiliatedOrgAvatarUrl
                  : asset.affiliatedOrgAvatarUrl;
            const rawSnippet = (pulsePost
              ? pulsePost.body
              : squadPost
                ? (squadPost.title || squadPost.body)
                : reelItem
                  ? reelItem.caption
                  : asset.postSnippet || '').trim();
            const cardSnippet = rawSnippet === 'Media post' ? '' : rawSnippet;
            const firstThumb = previewMedia[0];
            const firstThumbUrl = firstThumb ? (firstThumb.thumbnailUrl || firstThumb.url) : '';
            const extraCount = Math.max(0, previewMedia.length - 1);

            return (
              <div
                onClick={openTargetPost}
                style={{
                  margin: '0 16px 10px',
                  padding: '10px 12px',
                  borderRadius: 16,
                  background: 'var(--bg-subtle)',
                  border: '1px solid var(--border-hairline)',
                  display: 'flex',
                  alignItems: 'center',
                  gap: 10,
                  cursor: onOpenPost ? 'pointer' : 'default',
                }}
              >
                <div style={{ alignSelf: 'flex-start', paddingTop: 1, flexShrink: 0 }}>
                  <Avatar
                    initials={cardInitials}
                    color={cardColor}
                    src={cardAvatar}
                    size={36}
                    shape={cardSquare ? 'square' : 'circle'}
                  />
                </div>
                <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column', gap: 3 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 4, minWidth: 0 }}>
                    <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                      {cardName}
                    </strong>
                    {cardVerified && <VerifiedSeal size={12} variant={cardVariant} />}
                    {cardAffOrg && <AffiliateBadge orgName={cardAffOrg} avatarUrl={cardAffUrl} size={12.5} />}
                    <span style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                      {cardHandle}
                    </span>
                    {(resolvedKind === 'squad' || resolvedKind === 'reel') && (
                      <span style={{ fontSize: 8.5, fontWeight: 800, color: 'var(--brand)', background: 'rgba(255,79,4,0.14)', padding: '1.5px 5px', borderRadius: 999, flexShrink: 0 }}>
                        {resolvedKind === 'squad' ? 'SQUAD' : 'REEL'}
                      </span>
                    )}
                  </div>
                  <div
                    style={{
                      fontSize: 13,
                      lineHeight: 1.35,
                      color: cardSnippet ? 'var(--ink-secondary)' : 'var(--ink-muted)',
                      display: '-webkit-box',
                      WebkitLineClamp: 2,
                      WebkitBoxOrient: 'vertical',
                      overflow: 'hidden',
                    }}
                  >
                    {cardSnippet || (previewMedia.length > 0 ? (resolvedKind === 'reel' ? 'Reel' : previewMedia.length > 1 ? `${previewMedia.length} attachments` : firstThumb.type === 'video' ? 'Video' : 'Photo') : '')}
                  </div>
                </div>
                {firstThumb && firstThumbUrl && (
                  <div
                    style={{
                      position: 'relative',
                      width: 56,
                      height: 56,
                      flexShrink: 0,
                      borderRadius: 10,
                      overflow: 'hidden',
                      background: firstThumb.type === 'video' ? '#000' : 'var(--bg-card)',
                      border: '1px solid var(--border-hairline)',
                    }}
                  >
                    {firstThumb.type === 'video' && !firstThumb.thumbnailUrl ? (
                      <video src={firstThumbUrl} muted playsInline preload="metadata" style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }} />
                    ) : (
                      <img src={firstThumbUrl} alt={firstThumb.alt || 'Post preview'} style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }} />
                    )}
                    {extraCount > 0 ? (
                      <div style={{ position: 'absolute', inset: 0, background: 'rgba(0,0,0,0.54)', display: 'flex', alignItems: 'center', justifyContent: 'center', color: '#fff', fontSize: 13, fontWeight: 800 }}>
                        +{extraCount}
                      </div>
                    ) : (firstThumb.type === 'video' || resolvedKind === 'reel') ? (
                      <div style={{ position: 'absolute', top: '50%', left: '50%', transform: 'translate(-50%, -50%)', width: 22, height: 22, borderRadius: '50%', background: 'rgba(0,0,0,0.72)', display: 'flex', alignItems: 'center', justifyContent: 'center', color: '#fff' }}>
                        <Play size={10} weight="fill" />
                      </div>
                    ) : null}
                  </div>
                )}
              </div>
            );
          })()}
        </div>

        {/* Minimal borderless segmented tabs */}
        <div
          style={{
            display: 'flex',
            gap: 4,
            margin: '0 18px 2px',
            padding: 3,
            borderRadius: 12,
            background: 'var(--bg-input)',
            flexShrink: 0,
          }}
        >
          {(['overview', 'activity', 'chat'] as const).map((st) => {
            const active = sheetTab === st;
            return (
              <button
                key={st}
                type="button"
                onClick={() => setSheetTab(st)}
                style={{
                  flex: 1,
                  height: 34,
                  borderRadius: 9,
                  fontSize: 13,
                  fontWeight: active ? 700 : 500,
                  background: active ? 'var(--bg-card)' : 'transparent',
                  color: active ? 'var(--ink-primary)' : 'var(--ink-muted)',
                }}
              >
                {st === 'overview'
                  ? 'Overview'
                  : st === 'activity'
                    ? (liveHoldersCount > 0 ? `Activity (${liveHoldersCount})` : 'Activity')
                    : (asset.traderChat.length > 0 ? `Chat (${asset.traderChat.length})` : 'Chat')}
              </button>
            );
          })}
        </div>

        {sheetTab === 'overview' && (
          <div style={{ display: 'flex', flexDirection: 'column', flex: 1, minHeight: 0 }}>
            <div style={{ display: 'flex', flexDirection: 'column', flex: 1, minHeight: 0, overflowY: 'auto' }}>
              <div style={{ padding: '16px 20px 4px', display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
                <div>
                  <div style={{ display: 'flex', alignItems: 'baseline', gap: 6 }}>
                    <strong style={{ fontSize: 32, fontWeight: 800, letterSpacing: '-0.03em', fontVariantNumeric: 'tabular-nums' }}>
                      {formatKz(displayPrice)}
                    </strong>
                    <span style={{ fontSize: 14, fontWeight: 700, color: 'var(--ink-muted)' }}>KZ</span>
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6, marginTop: 3, fontSize: 12.5, fontWeight: 600 }}>
                    <span style={{ width: 6, height: 6, borderRadius: '50%', background: accentColor }} />
                    <span style={{ color: accentColor, fontVariantNumeric: 'tabular-nums' }}>
                      {up ? '+' : ''}
                      {deltaPct.toFixed(1)}%
                    </span>
                    <span style={{ color: 'var(--ink-muted)', fontWeight: 500 }}>
                      {scrubIdx !== null ? 'selected point' : timeframe === '1H' ? 'past hour' : timeframe === '24H' ? 'today' : timeframe === '7D' ? 'past week' : 'all time'}
                    </span>
                  </div>
                </div>
                {liveHeat > 0 && (
                  <span
                    style={{
                      display: 'inline-flex',
                      alignItems: 'center',
                      gap: 4,
                      padding: '5px 10px',
                      borderRadius: 999,
                      background: 'rgba(255,79,4,0.14)',
                      color: 'var(--brand)',
                      fontSize: 11.5,
                      fontWeight: 700,
                    }}
                  >
                    <Flame size={12} weight="fill" /> Heat {liveHeat}
                  </span>
                )}
              </div>

              <AreaLineChart points={chartPoints} positive={up} height={116} scrubIndex={scrubIdx} onScrub={setScrubIdx} />

              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '6px 20px' }}>
                <div style={{ display: 'flex', gap: 6 }}>
                  {TIMEFRAMES.map((tf) => {
                    const active = timeframe === tf;
                    return (
                      <button
                        key={tf}
                        type="button"
                        onClick={() => { setTimeframe(tf); setScrubIdx(null); }}
                        style={{
                          padding: '4px 10px',
                          borderRadius: 999,
                          fontSize: 11.5,
                          fontWeight: active ? 700 : 600,
                          color: active ? accentColor : 'var(--ink-muted)',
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

              {/* Borderless 4-stat row */}
              <div style={{ display: 'flex', justifyContent: 'space-between', padding: '14px 20px', fontVariantNumeric: 'tabular-nums' }}>
                {[
                  { label: 'VOLUME', value: formatKz(liveVolume) },
                  { label: 'MKT CAP', value: formatKz(marketCapKz) },
                  { label: 'HOLDERS', value: String(liveHoldersCount) },
                  { label: 'FLOOR', value: liveFloor.toFixed(2) },
                ].map((stat) => (
                  <div key={stat.label}>
                    <div style={{ fontSize: 10, color: 'var(--ink-muted)', fontWeight: 700, letterSpacing: '0.05em' }}>{stat.label}</div>
                    <div style={{ fontSize: 14, fontWeight: 800, marginTop: 2 }}>{stat.value}</div>
                  </div>
                ))}
              </div>

              {liveOwnedShares > 0 && (
                <div
                  style={{
                    margin: '0 18px 12px',
                    padding: '11px 14px',
                    borderRadius: 14,
                    background: 'var(--bg-card)',
                    display: 'flex',
                    justifyContent: 'space-between',
                    alignItems: 'center',
                  }}
                >
                  <div>
                    <div style={{ fontSize: 12.5, fontWeight: 700 }}>Your position · {liveOwnedShares.toFixed(2)} sh</div>
                    <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>
                      Avg buy {formatKz(liveAvgEntryKz)} · Break-even {formatKz(breakEvenKz)} KZ
                    </div>
                  </div>
                  <div style={{ textAlign: 'right' }}>
                    <span style={{ fontWeight: 800, fontSize: 13, color: pnlKz >= 0 ? 'var(--emerald)' : 'var(--crimson)', fontVariantNumeric: 'tabular-nums' }}>
                      {pnlKz >= 0 ? '+' : ''}
                      {formatKz(pnlKz)} KZ
                    </span>
                    <div style={{ fontSize: 11, fontWeight: 700, color: pnlPct >= 0 ? 'var(--emerald)' : 'var(--crimson)', fontVariantNumeric: 'tabular-nums' }}>
                      {pnlPct >= 0 ? '+' : ''}
                      {pnlPct.toFixed(1)}%
                    </div>
                  </div>
                </div>
              )}

              {/* Borderless Trade Panel */}
              <div style={{ padding: '4px 18px 12px', display: 'flex', flexDirection: 'column', gap: 12 }}>
                <div style={{ display: 'flex', gap: 4, padding: 3, borderRadius: 12, background: 'var(--bg-input)' }}>
                  {(['buy', 'sell'] as const).map((m) => (
                    <button
                      key={m}
                      type="button"
                      onClick={() => setTradeMode(m)}
                      style={{
                        flex: 1,
                        height: 34,
                        borderRadius: 9,
                        fontSize: 13,
                        fontWeight: 700,
                        background: tradeMode === m ? 'var(--btn-solid-bg)' : 'transparent',
                        color: tradeMode === m ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
                      }}
                    >
                      {m === 'buy' ? 'Buy' : 'Sell'}
                    </button>
                  ))}
                </div>

                {tradeMode === 'buy' ? (
                  <>
                    <div style={{ display: 'flex', gap: 8 }}>
                      {BUY_PRESETS.map((amt) => {
                        const sel = buyAmountKz === amt;
                        return (
                          <button
                            key={amt}
                            type="button"
                            onClick={() => { setBuyAmountKz(amt); setCustomInput(String(amt)); }}
                            style={{
                              flex: 1,
                              height: 36,
                              borderRadius: 10,
                              fontSize: 12.5,
                              fontWeight: 700,
                              background: sel ? 'rgba(255,79,4,0.16)' : 'var(--bg-card)',
                              color: sel ? 'var(--brand)' : 'var(--ink-primary)',
                            }}
                          >
                            {amt}
                          </button>
                        );
                      })}
                      <button
                        type="button"
                        onClick={() => {
                          const m = Math.max(0, Math.floor(kzBalance * 100) / 100);
                          setBuyAmountKz(m);
                          setCustomInput(m > 0 ? (Number.isInteger(m) ? String(m) : m.toFixed(2)) : '0');
                        }}
                        style={{
                          flex: 1,
                          height: 36,
                          borderRadius: 10,
                          fontSize: 11.5,
                          fontWeight: 800,
                          background: kzBalance > 0 && Math.abs(buyAmountKz - Math.floor(kzBalance * 100) / 100) < 0.005 ? 'rgba(255,79,4,0.16)' : 'var(--bg-card)',
                          color: kzBalance > 0 && Math.abs(buyAmountKz - Math.floor(kzBalance * 100) / 100) < 0.005 ? 'var(--brand)' : 'var(--ink-primary)',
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
                        height: 44,
                        borderRadius: 12,
                        background: 'var(--bg-card)',
                        padding: '0 14px',
                      }}
                    >
                      <span style={{ fontSize: 13, color: 'var(--ink-muted)', fontWeight: 500 }}>Amount</span>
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
                            width: 92,
                            textAlign: 'right',
                            background: 'transparent',
                            border: 'none',
                            outline: 'none',
                            fontSize: 15,
                            fontWeight: 700,
                            color: 'var(--ink-primary)',
                          }}
                        />
                        <span style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--ink-secondary)' }}>KZ</span>
                      </div>
                    </div>
                    {kzBalance < effectiveBuyKz && (
                      <div style={{ fontSize: 11.5, color: 'var(--crimson)', fontWeight: 600 }}>
                        Not enough KZ — tap MAX ({formatKz(Math.floor(kzBalance * 100) / 100)} KZ) or claim daily KZ in Wallet.
                      </div>
                    )}
                  </>
                ) : (
                  <>
                    <div style={{ display: 'flex', gap: 8 }}>
                      {SELL_PCT_PRESETS.map((pct) => {
                        const sel = sellPct === pct;
                        return (
                          <button
                            key={pct}
                            type="button"
                            onClick={() => setSellPct(pct)}
                            style={{
                              flex: 1,
                              height: 36,
                              borderRadius: 10,
                              fontSize: 12.5,
                              fontWeight: 700,
                              background: sel ? 'rgba(255,79,4,0.16)' : 'var(--bg-card)',
                              color: sel ? 'var(--brand)' : 'var(--ink-primary)',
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
                        height: 44,
                        borderRadius: 12,
                        background: 'var(--bg-card)',
                        padding: '0 14px',
                      }}
                    >
                      <span style={{ fontSize: 13, color: 'var(--ink-muted)', fontWeight: 500 }}>Shares</span>
                      <strong style={{ fontSize: 15, fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>
                        {sellQty.toFixed(2)} sh
                      </strong>
                    </div>
                  </>
                )}
              </div>
            </div>

            <div style={{ flexShrink: 0, background: 'var(--bg-subtle)', padding: '12px 18px 14px', display: 'flex', flexDirection: 'column', gap: 8 }}>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 3, fontSize: 12, fontVariantNumeric: 'tabular-nums' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                  <span style={{ fontWeight: 600 }}>
                    {tradeMode === 'buy' ? `Est. receive ${buyShares.toFixed(2)} sh` : `Est. proceeds ${formatKz(sellOut)} KZ`}
                  </span>
                  <span style={{ fontWeight: 700, color: impactPct >= 0 ? 'var(--emerald)' : 'var(--crimson)' }}>
                    Impact {impactPct >= 0 ? '+' : ''}
                    {impactPct.toFixed(1)}%
                  </span>
                </div>
                <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--ink-muted)', fontSize: 11.5 }}>
                  <span>Fee 3% ({formatKz(creatorFeeEst)} creator · {formatKz(protocolFeeEst)} platform)</span>
                  <span>Bal: {formatKz(kzBalance)} KZ</span>
                </div>
                {liveCreatorRoyalties > 0 && (
                  <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>
                    Creator earned {formatKz(liveCreatorRoyalties)} KZ · Platform {formatKz(liveProtocolFees)} KZ
                  </div>
                )}
              </div>

              <button
                className="btn-primary"
                style={{ height: 46, borderRadius: 999, fontSize: 14.5 }}
                disabled={cooldownSec > 0 || (tradeMode === 'buy' ? effectiveBuyKz < 0.1 || kzBalance < effectiveBuyKz : sellQty <= 0)}
                onClick={() => {
                  if (cooldownSec > 0) return;
                  if (tradeMode === 'buy') {
                    onTradeMarket(asset.id, 'buy', buyShares, -effectiveBuyKz, liveSupply + buyShares);
                  } else {
                    onTradeMarket(asset.id, 'sell', sellQty, sellOut, Math.max(0, liveSupply - sellQty));
                  }
                  setCooldownUntil(Date.now() + 2200);
                  window.setTimeout(() => setRefreshNonce((n) => n + 1), 900);
                }}
              >
                {cooldownSec > 0
                  ? `Wait ${cooldownSec}s…`
                  : tradeMode === 'buy'
                    ? `Back post · ${formatKz(effectiveBuyKz)} KZ`
                    : `Sell ${sellPct}% (${sellQty.toFixed(2)} sh)`}
              </button>

              <div style={{ fontSize: 11, color: 'var(--ink-muted)', textAlign: 'center' }}>
                Min 0.10 KZ · 1% goes straight to the creator
              </div>
            </div>
          </div>
        )}

        {sheetTab === 'activity' && (
          <div style={{ flex: 1, minHeight: 0, overflowY: 'auto', padding: '14px 18px 20px', display: 'flex', flexDirection: 'column', gap: 10 }}>
            {activityLoading ? (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                {[0, 1, 2, 3].map((i) => <PersonRowSkeleton key={i} showButton={false} />)}
              </div>
            ) : holders.length === 0 ? (
              <div style={{ borderRadius: 16, background: 'var(--bg-card)', padding: '22px 20px', textAlign: 'center' }}>
                <strong style={{ display: 'block', fontSize: 14, color: 'var(--ink-primary)' }}>No holders yet</strong>
                <span style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>Be the first to back this post.</span>
              </div>
            ) : (
              <>
                <div>
                  <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12.5, marginBottom: 7 }}>
                    <strong>{holders.length === 1 ? 'Top holder' : `Top ${holders.length} holders`}</strong>
                    <span style={{ color: 'var(--ink-muted)' }}>{liveTopPct.toFixed(1)}% of supply</span>
                  </div>
                  <div style={{ height: 5, borderRadius: 99, background: 'var(--bg-input)', overflow: 'hidden' }}>
                    <div style={{ width: `${Math.max(0, Math.min(100, liveTopPct))}%`, height: '100%', borderRadius: 99, background: 'var(--emerald)' }} />
                  </div>
                </div>

                {holders.map((h) => {
                  const isOrg = h.accountTier.startsWith('org_');
                  const isGov = h.accountTier === 'gov' || h.accountTier === 'gov_school';
                  return (
                    <div
                      key={`${h.userId}-${h.handle}`}
                      style={{
                        display: 'flex',
                        justifyContent: 'space-between',
                        alignItems: 'center',
                        padding: '10px 12px',
                        borderRadius: 14,
                        background: 'var(--bg-card)',
                      }}
                    >
                      <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                        <Avatar initials={h.name.slice(0, 2).toUpperCase()} color="#2E323B" src={h.avatarUrl} shape={h.avatarShape} size={34} />
                        <div>
                          <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                            <strong style={{ fontSize: 13 }}>{h.name}</strong>
                            {h.accountTier !== 'free' && <VerifiedSeal size={12} variant={isOrg ? 'org' : isGov ? 'gov' : 'premium'} />}
                            {h.affiliatedOrg && <AffiliateBadge orgName={h.affiliatedOrg} avatarUrl={h.affiliatedOrgAvatarUrl} size={12} />}
                            {h.isCreator && (
                              <span style={{ fontSize: 9.5, fontWeight: 700, color: 'var(--brand)', background: 'rgba(255,79,4,0.14)', padding: '1px 6px', borderRadius: 99 }}>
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
                  );
                })}
              </>
            )}

            <div style={{ fontSize: 10.5, fontWeight: 700, letterSpacing: '0.06em', color: 'var(--ink-muted)', marginTop: 8 }}>
              RECENT TRADES
            </div>
            {!activityLoading && recentTrades.length === 0 ? (
              <div style={{ fontSize: 13, color: 'var(--ink-muted)', padding: '4px 0' }}>No trades yet.</div>
            ) : (
              recentTrades.map((t) => (
                <div
                  key={t.id}
                  style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '5px 0', fontSize: 12.5 }}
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
                    <span style={{ fontWeight: 600 }}>{t.traderName}</span>
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 10, fontVariantNumeric: 'tabular-nums' }}>
                    <span style={{ color: 'var(--ink-secondary)', fontSize: 12 }}>
                      {t.shares.toFixed(2)} sh · {formatKz(t.kzAmount)} KZ
                    </span>
                    <span style={{ color: 'var(--ink-muted)', fontSize: 11 }}>{fmtTradeAge(t.createdAt)}</span>
                  </div>
                </div>
              ))
            )}
          </div>
        )}

        {sheetTab === 'chat' && (
          <div style={{ display: 'flex', flexDirection: 'column', flex: 1, minHeight: 0 }}>
            <div style={{ flex: 1, minHeight: 0, overflowY: 'auto', padding: '14px 18px', display: 'flex', flexDirection: 'column', gap: 10 }}>
              {asset.traderChat.length === 0 ? (
                <div style={{ borderRadius: 16, background: 'var(--bg-card)', padding: 24, textAlign: 'center' }}>
                  <strong style={{ display: 'block', fontSize: 14, color: 'var(--ink-primary)' }}>No trader messages yet</strong>
                  <span style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>Share your take on this post.</span>
                </div>
              ) : (
                asset.traderChat.map((m) => (
                  <div key={m.id} style={{ display: 'flex', gap: 10, padding: 12, borderRadius: 14, background: 'var(--bg-card)' }}>
                    <Avatar initials={m.initials} color={m.color} src={m.avatarUrl} shape={m.avatarShape} size={30} />
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ display: 'flex', gap: 6, alignItems: 'center', fontSize: 12 }}>
                        <strong>{m.author}</strong>
                        <span style={{ color: 'var(--ink-muted)', fontSize: 11 }}>@{m.handle} · {m.time}</span>
                      </div>
                      <div style={{ fontSize: 13, lineHeight: 1.4, marginTop: 2 }}>{m.text}</div>
                    </div>
                  </div>
                ))
              )}
            </div>

            <div style={{ display: 'flex', alignItems: 'center', gap: 8, padding: '10px 16px 14px', background: 'var(--bg-subtle)' }}>
              <input
                value={chatDraft}
                onChange={(e) => setChatDraft(e.target.value)}
                placeholder="Message traders..."
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && chatDraft.trim()) {
                    onSendTraderChat(asset.id, chatDraft.trim());
                    setChatDraft('');
                  }
                }}
                style={{
                  flex: 1,
                  height: 42,
                  borderRadius: 999,
                  background: 'var(--bg-card)',
                  border: 'none',
                  outline: 'none',
                  color: 'var(--ink-primary)',
                  padding: '0 16px',
                  fontSize: 13.5,
                }}
              />
              <button
                type="button"
                disabled={!chatDraft.trim()}
                onClick={() => {
                  if (!chatDraft.trim()) return;
                  onSendTraderChat(asset.id, chatDraft.trim());
                  setChatDraft('');
                }}
                aria-label="Send"
                style={{
                  width: 40,
                  height: 40,
                  borderRadius: '50%',
                  background: chatDraft.trim() ? 'var(--brand)' : 'var(--bg-input)',
                  color: chatDraft.trim() ? '#FFFFFF' : 'var(--ink-muted)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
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
