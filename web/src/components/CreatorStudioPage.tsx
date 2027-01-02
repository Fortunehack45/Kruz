import { useEffect, useState } from 'react';
import {
  ArrowLeft,
  ArrowUpRight,
  BookOpen,
  CaretRight,
  ChartLineUp,
  Check,
  Coins,
  Crown,
  Headset,
  Heart,
  Lightbulb,
  MagnifyingGlass,
  MusicNotes,
  NotePencil,
  Wallet,
  X,
} from '@phosphor-icons/react';
import {
  formatKz,
  kzSpotPrice,
  rustEngagementRatePct,
} from '../engine/rustCore';
import { supabase } from '../services/supabase';
import { fetchPostMarketsHub } from '../services/kruzApi';
import { formatNgn, listMyCreatorSubscribers, upsertMyCreatorSubPlan } from '../services/monetizationApi';
import type {
  CommunityItem,
  InspirationItem,
  MonetizationStatus,
  PostMarketAsset,
  PostMediaItem,
  PulsePost,
  ReelItem,
  SquadPost,
  SubscriptionTier,
  UserProfile,
} from '../types';
import { fmtCompactCount } from '../utils/formatCount';
import { Avatar } from './Avatar';
import { AffiliateBadge, CommentFillGlyph, KzCoinMark, ShareFatFillGlyph, VerifiedSeal, ViewsGlyph } from './Icons';
import { AreaLineChart, PostMarketSheet } from './PostMarketSheet';
import { PulsePostCard } from './PulsePostCard';
import { RichText } from './RichText';
import { SquadPostCard } from './SquadPostCard';

export type StudioView = 'home' | 'analytics' | 'market' | 'inspiration' | 'academy' | 'payouts' | 'subscriptions';

interface CreatorStudioPageProps {
  initialView?: StudioView;
  currentTier: SubscriptionTier;
  currentUser?: UserProfile;
  posts?: PulsePost[];
  squads?: SquadPost[];
  communities?: CommunityItem[];
  reels?: ReelItem[];
  followersCount?: number;
  marketAssets: PostMarketAsset[];
  inspiration: InspirationItem[];
  kzBalance: number;
  monetizationStatus?: MonetizationStatus | null;
  onTradeMarket: (
    assetId: string,
    side: 'buy' | 'sell',
    shares: number,
    kzDelta: number,
    newSupply: number,
  ) => void;
  onSendTraderChat: (assetId: string, text: string) => void;
  onOpenWallet: () => void;
  onOpenPremium: () => void;
  onOpenPostAnalytics?: (postId: string) => void;
  onOpenPost?: (postId: string, kind?: 'pulse' | 'squad' | 'reel') => void;
  onOpenDraftsScheduled?: () => void;
  draftsScheduledCount?: number;
  onUseIdea: (prompt: string) => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}

const ACADEMY_LESSONS = [
  {
    id: 'hook',
    tag: 'Growth · 3 min',
    title: 'Hook, Story & Payoff: Writing posts people bookmark',
    summary: 'Strong first lines stop the scroll on mobile. Lead with one sharp claim or metric, keep spacing airy, and close with a takeaway.',
  },
  {
    id: 'kz-market',
    tag: 'Post Market · 3 min',
    title: 'How Kruz Points (KZ) Post Market pricing works',
    summary: 'Every post starts on an Exes-style bonding curve with a 0.10 KZ strict floor. Demand and live engagement heat raise the spot price deterministically in Rust.',
  },
  {
    id: 'analytics',
    tag: 'Analytics · 2 min',
    title: 'Reading impressions vs. engagement rate',
    summary: 'Reach tells you how far a post traveled; engagement rate and profile visits show whether readers actually trust your voice.',
  },
];

function MiniSparkline({ points, positive }: { points: number[]; positive: boolean }) {
  const min = Math.min(...points);
  const max = Math.max(...points);
  const span = Math.max(0.05, max - min);
  const d = points
    .map((p, i) => {
      const x = (i / Math.max(1, points.length - 1)) * 52;
      const y = 19 - ((p - min) / span) * 16;
      return `${i === 0 ? 'M' : 'L'}${x.toFixed(1)},${y.toFixed(1)}`;
    })
    .join(' ');
  return (
    <svg width="52" height="20" viewBox="0 0 52 20" aria-hidden="true">
      <path d={d} fill="none" stroke={positive ? 'var(--emerald)' : 'var(--crimson)'} strokeWidth="1.9" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}

function BarSeriesChart({ points, height = 122 }: { points: number[]; height?: number }) {
  const rawMax = Math.max(0, ...points);
  const hasPositive = rawMax > 0;
  const max = hasPositive ? rawMax : 1;
  const w = 320;
  const slot = w / Math.max(1, points.length);
  const barW = Math.max(6, slot * 0.58);
  return (
    <svg viewBox={`0 0 ${w} ${height}`} width="100%" height={height} style={{ display: 'block' }} aria-hidden="true">
      <line x1="0" y1="0" x2={w} y2="0" stroke="var(--border-hairline)" strokeWidth="1" />
      <line x1="0" y1={height / 2} x2={w} y2={height / 2} stroke="var(--border-hairline)" strokeWidth="1" />
      <line x1="0" y1={height} x2={w} y2={height} stroke="var(--border-hairline)" strokeWidth="1" />
      {points.map((v, i) => {
        const bh = !hasPositive || v <= 0 ? 4 : Math.max(4, (v / max) * (height - 8));
        const x = i * slot + (slot - barW) / 2;
        const y = height - bh;
        const isPeak = hasPositive && v === rawMax;
        return (
          <rect
            key={i}
            x={x}
            y={y}
            width={barW}
            height={bh}
            rx={barW / 3}
            fill={!hasPositive || v <= 0 ? 'var(--ink-muted)' : isPeak ? 'var(--brand)' : 'var(--emerald)'}
            fillOpacity={!hasPositive || v <= 0 ? 0.25 : isPeak ? 1 : 0.78}
          />
        );
      })}
    </svg>
  );
}

function fmtAnalyticsRelTime(iso?: string): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  const sec = Math.max(0, Math.floor((Date.now() - d.getTime()) / 1000));
  if (sec < 60) return 'now';
  if (sec < 3600) return `${Math.floor(sec / 60)}m`;
  if (sec < 86400) return `${Math.floor(sec / 3600)}h`;
  const days = Math.floor(sec / 86400);
  if (days < 7) return `${days}d`;
  return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric' });
}

function parseTopPostMedia(raw: unknown, fallbackUrl?: string | null): PostMediaItem[] {
  if (Array.isArray(raw) && raw.length > 0) {
    const out: PostMediaItem[] = [];
    for (const m of raw) {
      if (!m || typeof m !== 'object') continue;
      const obj = m as Record<string, any>;
      const url = String(obj.url || obj.thumbnail_url || '').trim();
      if (!url) continue;
      const type = String(obj.type || '').toLowerCase() === 'video' || /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(url) ? 'video' : 'image';
      out.push({
        url,
        type,
        thumbnailUrl: obj.thumbnail_url ? String(obj.thumbnail_url) : undefined,
      });
    }
    if (out.length > 0) return out;
  }
  if (fallbackUrl) {
    const type = /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(fallbackUrl) ? 'video' : 'image';
    return [{ url: fallbackUrl, type }];
  }
  return [];
}

function AnalyticsReelCard({
  reel,
  viewsOverride,
  onOpenStats,
}: {
  reel: ReelItem;
  viewsOverride?: number;
  onOpenStats?: () => void;
}) {
  const cover = reel.thumbnailUrl || reel.videoPosterUrl || '';
  const hasVideoOnly = !cover && Boolean(reel.videoUrl);
  const views = viewsOverride ?? reel.views ?? 0;
  const commentTotal = Math.max(reel.commentCount ?? 0, reel.comments?.length ?? 0);
  return (
    <div
      role="button"
      tabIndex={0}
      onClick={onOpenStats}
      onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); onOpenStats?.(); } }}
      style={{
        position: 'relative',
        width: '100%',
        height: 300,
        borderRadius: 20,
        overflow: 'hidden',
        background: '#141418',
        border: '1px solid rgba(255,255,255,0.08)',
        cursor: onOpenStats ? 'pointer' : 'default',
        textAlign: 'left',
      }}
    >
      {cover ? (
        /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(cover) ? (
          <video src={`${cover}#t=0.5`} muted playsInline preload="metadata" style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', objectFit: 'cover', pointerEvents: 'none' }} />
        ) : (
          <img src={cover} alt={reel.caption || 'Reel'} style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', objectFit: 'cover' }} />
        )
      ) : hasVideoOnly ? (
        <video src={`${reel.videoUrl}#t=0.5`} muted playsInline preload="metadata" style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', objectFit: 'cover', pointerEvents: 'none' }} />
      ) : (
        <div style={{ position: 'absolute', inset: 0, background: 'linear-gradient(160deg, #1E1E26 0%, #0C0C0E 100%)' }} />
      )}
      <div style={{ position: 'absolute', inset: 0, background: 'linear-gradient(180deg, rgba(0,0,0,0.28) 0%, rgba(0,0,0,0.05) 38%, rgba(0,0,0,0.82) 100%)' }} />

      {/* Top-left REEL badge */}
      <div style={{ position: 'absolute', top: 12, left: 12, display: 'inline-flex', alignItems: 'center', gap: 5, padding: '3px 9px', borderRadius: 99, background: 'rgba(12,12,14,0.68)', color: '#fff', fontSize: 10.5, fontWeight: 800, letterSpacing: '0.04em' }}>
        {reel.badgeText || 'REEL'}
      </div>

      {/* Bottom-left Creator + caption + sound */}
      <div style={{ position: 'absolute', left: 14, right: 64, bottom: 14, display: 'flex', flexDirection: 'column', gap: 7, color: '#fff' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
          <Avatar
            initials={reel.creator.initials || reel.creator.name.slice(0, 2).toUpperCase()}
            color={reel.creator.accentColor || '#2E323B'}
            src={reel.creator.avatarUrl}
            shape={reel.creator.avatarShape}
            size={32}
          />
          <div style={{ minWidth: 0 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <strong style={{ fontSize: 13.5, fontWeight: 800, color: '#fff', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                {reel.creator.name}
              </strong>
              {reel.creator.verified && (
                <VerifiedSeal size={12.5} variant={reel.creator.isGov ? 'gov' : reel.creator.avatarShape === 'square' ? 'org' : 'premium'} />
              )}
              {reel.creator.affiliatedOrg && (
                <AffiliateBadge orgName={reel.creator.affiliatedOrg} avatarUrl={reel.creator.affiliatedOrgAvatarUrl} size={12.5} />
              )}
            </div>
            <div style={{ fontSize: 11.5, color: 'rgba(255,255,255,0.78)' }}>
              @{reel.creator.handle}{reel.timeAgo ? ` · ${reel.timeAgo}` : ''}
            </div>
          </div>
        </div>
        {reel.caption.trim().length > 0 && (
          <div style={{ fontSize: 13, lineHeight: 1.38, color: 'rgba(255,255,255,0.95)', display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>
            <RichText text={reel.caption} />
          </div>
        )}
        <div style={{ display: 'inline-flex', alignItems: 'center', gap: 5, alignSelf: 'flex-start', padding: '4px 10px', borderRadius: 99, background: 'rgba(12,12,14,0.62)', fontSize: 11, fontWeight: 600, color: '#fff' }}>
          <MusicNotes size={12} weight="fill" />
          <span>{reel.soundTitle || 'Original audio'}</span>
        </div>
      </div>

      {/* Right Action Rail (matches ReelsView) */}
      <div style={{ position: 'absolute', right: 12, bottom: 14, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 11, color: '#fff' }}>
        <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 2 }}>
          <Heart size={22} weight="fill" color={reel.liked ? 'var(--brand)' : '#fff'} />
          <span style={{ fontSize: 10.5, fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>{fmtCompactCount(reel.likes)}</span>
        </div>
        <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 2 }}>
          <CommentFillGlyph size={20} color="#fff" />
          <span style={{ fontSize: 10.5, fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>{fmtCompactCount(commentTotal)}</span>
        </div>
        <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 2 }}>
          <ShareFatFillGlyph size={20} color="#fff" />
          <span style={{ fontSize: 10.5, fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>{fmtCompactCount(reel.shares)}</span>
        </div>
        <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 2 }}>
          <ViewsGlyph size={16} color="rgba(255,255,255,0.92)" />
          <span style={{ fontSize: 10.5, fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>{fmtCompactCount(views)}</span>
        </div>
      </div>
    </div>
  );
}

/** Airy X × Exes × Kruz Breathe Creator Studio, Account Analytics & Non-Cash KZ Post Market. */
export function CreatorStudioPage({
  initialView = 'home',
  currentTier,
  currentUser,
  posts = [],
  squads = [],
  communities = [],
  reels = [],
  followersCount = 0,
  marketAssets,
  inspiration,
  kzBalance,
  monetizationStatus,
  onTradeMarket,
  onSendTraderChat,
  onOpenWallet,
  onOpenPremium,
  onOpenPostAnalytics,
  onOpenPost,
  onOpenDraftsScheduled,
  draftsScheduledCount = 0,
  onUseIdea,
  onClose,
  onToast,
}: CreatorStudioPageProps) {
  const [view, setView] = useState<StudioView>(initialView);
  const [range, setRange] = useState<'7D' | '28D' | '90D' | '1Y'>('28D');
  const [analyticsMetric, setAnalyticsMetric] = useState<
    'impressions' | 'engagements' | 'visits' | 'followers' | 'likes' | 'replies' | 'reposts' | 'bookmarks'
  >('impressions');
  const [chartMode, setChartMode] = useState<'line' | 'bar'>('line');
  const [scrubIndex, setScrubIndex] = useState<number | null>(null);
  const [analyticsLoading, setAnalyticsLoading] = useState(false);
  const [analyticsError, setAnalyticsError] = useState<string | null>(null);
  const [analyticsReloadTick, setAnalyticsReloadTick] = useState(0);
  const [marketFilter, setMarketFilter] = useState<'all' | 'trending' | 'early' | 'campus' | 'owned'>('all');
  const [marketQuery, setMarketQuery] = useState('');
  const [selectedAssetId, setSelectedAssetId] = useState<string | null>(null);
  const [showMarketGuide, setShowMarketGuide] = useState(false);
  const [liveHubAssets, setLiveHubAssets] = useState<PostMarketAsset[] | null>(null);
  const [completedLessons, setCompletedLessons] = useState<string[]>([]);
  const existingPlan = monetizationStatus?.subscription_plan;
  const [subEnabled, setSubEnabled] = useState<boolean>(Boolean(existingPlan?.enabled));
  const [subTitle, setSubTitle] = useState<string>(existingPlan?.title || 'Supporter Tier');
  const [subDesc, setSubDesc] = useState<string>(existingPlan?.description || 'Exclusive posts, early drops & supporter badge.');
  const [subPriceNgn, setSubPriceNgn] = useState<string>(String((existingPlan?.monthly_price_kobo ?? 150000) / 100));
  const [subPerksText, setSubPerksText] = useState<string>((existingPlan?.perks || ['Subscriber-only posts', 'Supporter badge on replies', 'Priority DM attention']).join('\n'));
  const [subSaving, setSubSaving] = useState(false);
  const [subscribers, setSubscribers] = useState<Array<{ id: string; handle: string; display_name: string; plan_price_kobo: number; expires_at: string }>>([]);

  useEffect(() => {
    if (view === 'subscriptions') {
      void listMyCreatorSubscribers().then(setSubscribers);
    }
    if (view === 'market') {
      let alive = true;
      void fetchPostMarketsHub(40).then((res) => {
        if (alive && res?.assets?.length) setLiveHubAssets(res.assets);
      });
      return () => { alive = false; };
    }
  }, [view]);

  const effectiveMarketAssets = liveHubAssets && liveHubAssets.length > 0 ? liveHubAssets : marketAssets;
  const verified = currentTier !== 'free';
  const selectedAsset = effectiveMarketAssets.find((a) => a.id === selectedAssetId) || marketAssets.find((a) => a.id === selectedAssetId) || null;
  const ownedAssets = effectiveMarketAssets.filter((a) => a.ownedShares > 0);
  const portfolioValKz = ownedAssets.reduce(
    (sum, a) => sum + (1.0 + 0.04 * Math.max(0, a.sharesSupply)) * a.ownedShares,
    0,
  );
  const portfolioPnlKz = ownedAssets.reduce(
    (sum, a) => sum + ((1.0 + 0.04 * Math.max(0, a.sharesSupply)) - a.avgEntryKz) * a.ownedShares,
    0,
  );
  const filteredMarket = effectiveMarketAssets.filter((a) => {
    const catOk =
      marketFilter === 'all' ? true
        : marketFilter === 'owned' ? a.ownedShares > 0
          : marketFilter === 'trending' ? (a.volumeKz > 0 || a.holders > 0 || a.heatScore > 0)
            : marketFilter === 'early' ? (a.holders <= 2)
              : true;
    const q = marketQuery.trim().toLowerCase();
    const qOk = !q || a.ticker.toLowerCase().includes(q) || a.authorHandle.toLowerCase().includes(q) || a.authorName.toLowerCase().includes(q) || a.postSnippet.toLowerCase().includes(q);
    return catOk && qOk;
  });

  const [remoteTotals, setRemoteTotals] = useState<{
    views?: number;
    impressions?: number;
    likes?: number;
    replies?: number;
    reposts?: number;
    bookmarks?: number;
    followers?: number;
    profile_visits?: number;
    new_followers?: number;
    detail_expands?: number;
    link_clicks?: number;
    engagements?: number;
    engagement_rate?: number;
  } | null>(null);
  const [remoteDeltas, setRemoteDeltas] = useState<{
    views_pct?: number | null;
    engagements_pct?: number | null;
    profile_visits_pct?: number | null;
    new_followers_pct?: number | null;
  } | null>(null);
  const [remoteBreakdown, setRemoteBreakdown] = useState<{
    posts_count?: number;
    pulse_count?: number;
    squad_count?: number;
    reel_count?: number;
    total_posts_count?: number;
    total_pulse_count?: number;
    total_squad_count?: number;
    total_reel_count?: number;
  } | null>(null);
  const [remoteTopPosts, setRemoteTopPosts] = useState<Array<{
    id: string;
    kind: string;
    title?: string | null;
    body: string;
    community_slug?: string | null;
    community_icon_url?: string | null;
    flair?: string | null;
    flair_color?: string | null;
    flair_text_color?: string | null;
    sound_title?: string | null;
    campus?: string | null;
    anonymous_mask?: boolean;
    edited_at?: string | null;
    edit_count?: number;
    created_at?: string | null;
    media_url?: string | null;
    media_json?: PostMediaItem[];
    views: number;
    likes: number;
    upvotes_count: number;
    downvotes_count: number;
    replies: number;
    reposts: number;
    bookmarks: number;
    engagements: number;
    engagement_rate: number;
  }>>([]);
  const [remoteSeries, setRemoteSeries] = useState<Array<{
    label: string;
    views: number;
    impressions: number;
    engagements: number;
    profile_visits: number;
    new_followers: number;
    likes: number;
    replies: number;
    reposts: number;
    bookmarks: number;
  }>>([]);

  useEffect(() => {
    setScrubIndex(null);
  }, [range, analyticsMetric]);

  const selfHandleClean = (currentUser?.handle || '').trim().replace(/^@+/, '').toLowerCase();
  const myPosts = selfHandleClean ? posts.filter((p) => (p.author.handle || '').toLowerCase() === selfHandleClean) : [];
  const mySquads = selfHandleClean ? squads.filter((s) => (s.author || '').toLowerCase() === selfHandleClean) : [];
  const myReels = selfHandleClean ? reels.filter((r) => (r.creator.handle || '').toLowerCase() === selfHandleClean) : [];

  useEffect(() => {
    let active = true;
    setAnalyticsLoading(true);
    setAnalyticsError(null);
    void supabase.rpc('fetch_my_analytics', { p_range: range }).then(({ data, error }) => {
      if (!active) return;
      if (error) {
        setAnalyticsError(error.message || 'Could not load analytics right now.');
        setAnalyticsLoading(false);
        return;
      }
      if (!data || typeof data !== 'object') {
        setAnalyticsLoading(false);
        return;
      }
      const d = data as Record<string, any>;
      setRemoteTotals(d.totals && typeof d.totals === 'object' ? d.totals : d);
      if (d.deltas && typeof d.deltas === 'object') setRemoteDeltas(d.deltas);
      if (d.content_breakdown && typeof d.content_breakdown === 'object') setRemoteBreakdown(d.content_breakdown);
      if (Array.isArray(d.top_posts)) {
        setRemoteTopPosts(
          d.top_posts.map((tp: any) => ({
            id: String(tp.id || ''),
            kind: String(tp.kind || 'pulse').toLowerCase(),
            title: tp.title || null,
            body: String(tp.body || ''),
            community_slug: tp.community_slug || null,
            community_icon_url: tp.community_icon_url || null,
            flair: tp.flair || null,
            flair_color: tp.flair_color || null,
            flair_text_color: tp.flair_text_color || null,
            sound_title: tp.sound_title || null,
            campus: tp.campus || null,
            anonymous_mask: Boolean(tp.anonymous_mask),
            edited_at: tp.edited_at || null,
            edit_count: Number(tp.edit_count ?? 0),
            created_at: tp.created_at || null,
            media_url: tp.media_url || null,
            media_json: parseTopPostMedia(tp.media_json, tp.media_url),
            views: Number(tp.views ?? tp.impressions ?? 0),
            likes: Number(tp.likes ?? 0),
            upvotes_count: Number(tp.upvotes_count ?? 0),
            downvotes_count: Number(tp.downvotes_count ?? 0),
            replies: Number(tp.replies ?? 0),
            reposts: Number(tp.reposts ?? 0),
            bookmarks: Number(tp.bookmarks ?? 0),
            engagements: Number(tp.engagements ?? 0),
            engagement_rate: Number(tp.engagement_rate ?? 0),
          })),
        );
      }
      if (Array.isArray(d.series)) {
        setRemoteSeries(
          d.series.map((pt: any) => ({
            label: String(pt.label ?? ''),
            views: Number(pt.impressions ?? pt.views ?? 0),
            impressions: Number(pt.impressions ?? pt.views ?? 0),
            engagements: Number(pt.engagements ?? 0),
            profile_visits: Number(pt.profile_visits ?? 0),
            new_followers: Number(pt.new_followers ?? 0),
            likes: Number(pt.likes ?? 0),
            replies: Number(pt.replies ?? 0),
            reposts: Number(pt.reposts ?? 0),
            bookmarks: Number(pt.bookmarks ?? 0),
          })),
        );
      }
      setAnalyticsLoading(false);
    });
    return () => {
      active = false;
    };
  }, [range, myPosts.length, mySquads.length, myReels.length, analyticsReloadTick]);

  const localViews =
    myPosts.reduce((s, p) => s + (p.views || 0), 0) +
    mySquads.reduce((s, sq) => s + (sq.views || 0), 0) +
    myReels.reduce((s, r) => s + (r.views || 0), 0);
  const localLikes =
    myPosts.reduce((s, p) => s + (p.likes || 0), 0) +
    mySquads.reduce((s, sq) => s + Math.max(0, sq.score || 0), 0) +
    myReels.reduce((s, r) => s + (r.likes || 0), 0);
  const localReplies =
    myPosts.reduce((s, p) => s + (p.replies?.length || 0), 0) +
    mySquads.reduce((s, sq) => s + (sq.replyCount || 0), 0) +
    myReels.reduce((s, r) => s + (r.commentCount || 0), 0);
  const localReposts =
    myPosts.reduce((s, p) => s + (p.reposts || 0), 0) +
    mySquads.reduce((s, sq) => s + (sq.reposts || 0), 0) +
    myReels.reduce((s, r) => s + (r.shares || 0), 0);
  const localBookmarks = myPosts.filter((p) => p.bookmarked).length;

  const views = remoteTotals?.impressions ?? remoteTotals?.views ?? localViews;
  const likes = remoteTotals?.likes ?? localLikes;
  const replies = remoteTotals?.replies ?? localReplies;
  const reposts = remoteTotals?.reposts ?? localReposts;
  const visits = remoteTotals?.profile_visits ?? 0;
  const newFollowers = remoteTotals?.new_followers ?? 0;
  const detailExpands = remoteTotals?.detail_expands ?? 0;
  const linkClicks = remoteTotals?.link_clicks ?? 0;
  const followers = remoteTotals?.followers ?? followersCount;
  const bookmarks = remoteTotals?.bookmarks ?? localBookmarks;
  const engTotal = remoteTotals?.engagements ?? (likes + replies + reposts + bookmarks + detailExpands + linkClicks);
  const engPct = remoteTotals?.engagement_rate !== undefined
    ? Number(remoteTotals.engagement_rate)
    : views > 0 ? rustEngagementRatePct(likes, replies, reposts, views) : 0;

  const fmtPctDelta = (pct?: number | null) =>
    pct === null || pct === undefined || Number.isNaN(Number(pct))
      ? range
      : `${Number(pct) >= 0 ? '+' : ''}${Number(pct).toFixed(1)}%`;

  const bucketCount = range === '7D' ? 7 : range === '28D' ? 14 : 12;
  const reachCurve =
    remoteSeries.length >= 2
      ? remoteSeries.map((pt) => pt.impressions)
      : Array.from({ length: bucketCount }, (_, i) => (i === bucketCount - 1 ? localViews : 0));

  const activeSeries =
    remoteSeries.length >= 2
      ? analyticsMetric === 'engagements'
        ? remoteSeries.map((pt) => pt.engagements)
        : analyticsMetric === 'visits'
          ? remoteSeries.map((pt) => pt.profile_visits)
          : analyticsMetric === 'followers'
            ? remoteSeries.map((pt) => pt.new_followers)
            : analyticsMetric === 'likes'
              ? remoteSeries.map((pt) => pt.likes)
              : analyticsMetric === 'replies'
                ? remoteSeries.map((pt) => pt.replies)
                : analyticsMetric === 'reposts'
                  ? remoteSeries.map((pt) => pt.reposts)
                  : analyticsMetric === 'bookmarks'
                    ? remoteSeries.map((pt) => pt.bookmarks)
                    : remoteSeries.map((pt) => pt.impressions)
      : analyticsMetric === 'engagements'
        ? Array.from({ length: bucketCount }, (_, i) => (i === bucketCount - 1 ? engTotal : 0))
        : analyticsMetric === 'visits'
          ? Array.from({ length: bucketCount }, (_, i) => (i === bucketCount - 1 ? visits : 0))
          : analyticsMetric === 'followers'
            ? Array.from({ length: bucketCount }, (_, i) => (i === bucketCount - 1 ? newFollowers : 0))
            : analyticsMetric === 'likes'
              ? Array.from({ length: bucketCount }, (_, i) => (i === bucketCount - 1 ? likes : 0))
              : analyticsMetric === 'replies'
                ? Array.from({ length: bucketCount }, (_, i) => (i === bucketCount - 1 ? replies : 0))
                : analyticsMetric === 'reposts'
                  ? Array.from({ length: bucketCount }, (_, i) => (i === bucketCount - 1 ? reposts : 0))
                  : analyticsMetric === 'bookmarks'
                    ? Array.from({ length: bucketCount }, (_, i) => (i === bucketCount - 1 ? bookmarks : 0))
                    : reachCurve;

  const activeHeadline =
    analyticsMetric === 'engagements'
      ? engTotal.toLocaleString()
      : analyticsMetric === 'visits'
        ? visits.toLocaleString()
        : analyticsMetric === 'followers'
          ? newFollowers.toLocaleString()
          : analyticsMetric === 'likes'
            ? likes.toLocaleString()
            : analyticsMetric === 'replies'
              ? replies.toLocaleString()
              : analyticsMetric === 'reposts'
                ? reposts.toLocaleString()
                : analyticsMetric === 'bookmarks'
                  ? bookmarks.toLocaleString()
                  : views >= 1_000_000
                    ? `${(views / 1_000_000).toFixed(2)}M`
                    : views >= 1_000
                      ? `${(views / 1000).toFixed(1)}K`
                      : views.toLocaleString();

  const activeDeltaRaw =
    analyticsMetric === 'engagements'
      ? remoteDeltas?.engagements_pct
      : analyticsMetric === 'visits'
        ? remoteDeltas?.profile_visits_pct
        : analyticsMetric === 'followers'
          ? remoteDeltas?.new_followers_pct
          : remoteDeltas?.views_pct;
  const activeDelta =
    activeDeltaRaw !== null && activeDeltaRaw !== undefined
      ? `${fmtPctDelta(activeDeltaRaw)} vs prev`
      : views > 0 || engTotal > 0 || visits > 0
        ? range
        : 'No data yet';

  const fallbackXLabels = (): [string, string, string] => {
    const now = new Date();
    const fmt = (d: Date) =>
      range === '1Y'
        ? d.toLocaleDateString('en-US', { month: 'short' })
        : d.toLocaleDateString('en-US', { month: 'short', day: 'numeric' });
    const mid = new Date(now);
    const start = new Date(now);
    if (range === '7D') {
      mid.setDate(mid.getDate() - 3);
      start.setDate(start.getDate() - 6);
    } else if (range === '28D') {
      mid.setDate(mid.getDate() - 14);
      start.setDate(start.getDate() - 27);
    } else if (range === '90D') {
      mid.setDate(mid.getDate() - 45);
      start.setDate(start.getDate() - 89);
    } else {
      mid.setMonth(mid.getMonth() - 6);
      start.setMonth(start.getMonth() - 11);
    }
    return [fmt(start), fmt(mid), fmt(now)];
  };

  const xLabels: [string, string, string] =
    remoteSeries.length >= 3
      ? [
          remoteSeries[0].label,
          remoteSeries[Math.floor(remoteSeries.length / 2)].label,
          remoteSeries[remoteSeries.length - 1].label,
        ]
      : fallbackXLabels();

  const titleMap: Record<StudioView, string> = {
    home: 'Creator Studio',
    analytics: 'Account Analytics',
    market: 'Post Market',
    inspiration: 'Inspiration',
    academy: 'Creator Academy',
    payouts: 'Content Rewards',
    subscriptions: 'Subscriptions',
  };

  const CompactRow = ({
    icon,
    title,
    badge,
    onClick,
  }: {
    icon: React.ReactNode;
    title: string;
    badge?: string;
    onClick: () => void;
  }) => (
    <button
      onClick={onClick}
      style={{
        width: '100%',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'space-between',
        padding: '14px',
        textAlign: 'left',
      }}
    >
      <span style={{ display: 'flex', alignItems: 'center', gap: 12, fontSize: 14.5, fontWeight: 600, color: 'var(--ink-primary)' }}>
        {icon}
        {title}
      </span>
      <span style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
        {badge && (
          <span style={{ padding: '3px 8px', borderRadius: 99, fontSize: 11, fontWeight: 700, background: 'var(--bg-card)', color: 'var(--ink-secondary)' }}>
            {badge}
          </span>
        )}
        <CaretRight size={13} weight="bold" color="var(--ink-muted)" />
      </span>
    </button>
  );

  return (
    <div className="full-page-overlay">
      <header className="full-page-header" style={{ borderBottom: 'none' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <button
            className="top-circle-btn"
            onClick={() => (view === 'home' ? onClose() : setView('home'))}
            aria-label="Back"
          >
            <ArrowLeft size={18} weight="bold" />
          </button>
          <div className="full-page-title">{titleMap[view]}</div>
        </div>
        <button
          onClick={onOpenWallet}
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            gap: 6,
            padding: '5px 10px',
            borderRadius: 999,
            background: 'var(--bg-subtle)',
            border: '1px solid var(--border-hairline)',
            fontSize: 12,
            fontWeight: 700,
          }}
          aria-label="Open KZ Wallet"
        >
          <KzCoinMark size={15} />
          {formatKz(kzBalance)}
        </button>
      </header>

      <div className="full-page-scroll" style={{ padding: '6px 16px 28px', display: 'flex', flexDirection: 'column', gap: 12 }}>
        {/* AIRY CREATOR STUDIO HOME */}
        {view === 'home' && (
          <div className="desktop-two-col">
            <div className="desktop-col-stack">
            <button
              onClick={() => setView('analytics')}
              style={{
                width: '100%',
                textAlign: 'left',
                borderRadius: 20,
                background: 'var(--bg-subtle)',
                border: '1px solid var(--border-hairline)',
                padding: 16,
                display: 'flex',
                flexDirection: 'column',
                gap: 12,
              }}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12 }}>
                <span style={{ color: 'var(--ink-muted)', fontWeight: 600 }}>
                  {range === '7D' ? '7-day reach' : range === '90D' ? '90-day reach' : range === '1Y' ? '12-month reach' : '28-day reach'}
                </span>
                <span style={{ color: 'var(--brand)', fontWeight: 700 }}>Analytics →</span>
              </div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                <strong style={{ fontSize: 32, fontWeight: 800, letterSpacing: '-0.03em', color: 'var(--ink-primary)' }}>{views >= 1000 ? `${(views / 1000).toFixed(1)}K` : views.toLocaleString()}</strong>
                {(() => {
                  const totalMyPosts = remoteBreakdown?.total_posts_count ?? remoteBreakdown?.posts_count ?? (myPosts.length + mySquads.length + myReels.length);
                  const vp = remoteDeltas?.views_pct;
                  if (vp !== null && vp !== undefined && !Number.isNaN(Number(vp))) {
                    const isNeg = Number(vp) < 0;
                    return (
                      <span style={{ fontSize: 11.5, fontWeight: 700, color: isNeg ? 'var(--crimson)' : 'var(--emerald)', background: isNeg ? 'rgba(239,68,68,0.14)' : 'rgba(16,185,129,0.14)', borderRadius: 99, padding: '3px 8px' }}>
                        {isNeg ? '' : '+'}{Number(vp).toFixed(1)}%
                      </span>
                    );
                  }
                  if (totalMyPosts > 0) {
                    return (
                      <span style={{ fontSize: 11.5, fontWeight: 700, color: 'var(--emerald)', background: 'rgba(16,185,129,0.14)', borderRadius: 99, padding: '3px 8px' }}>
                        {totalMyPosts} {totalMyPosts === 1 ? 'post' : 'posts'}
                      </span>
                    );
                  }
                  return null;
                })()}
              </div>
              <AreaLineChart points={reachCurve} positive={(remoteDeltas?.views_pct ?? 0) >= 0} height={64} />
              <div style={{ height: 1, background: 'var(--border-hairline)' }} />
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12.5 }}>
                <span><span style={{ color: 'var(--ink-muted)' }}>Eng. rate </span><strong>{engPct.toFixed(1)}%</strong></span>
                <span>
                  <span style={{ color: 'var(--ink-muted)' }}>Followers </span>
                  <strong>{followers.toLocaleString()}</strong>
                  {newFollowers > 0 && <strong style={{ color: 'var(--emerald)', marginLeft: 4 }}>+{newFollowers}</strong>}
                </span>
              </div>
            </button>
            </div>

            <div className="desktop-col-stack">
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
              {[
                { key: 'analytics', icon: <ChartLineUp size={19} />, title: 'Analytics', caption: 'Reach & posts', onClick: () => setView('analytics') },
                { key: 'market', icon: <KzCoinMark size={20} />, title: 'Post Market', caption: `${marketAssets.length} active`, badge: 'Live', onClick: () => setView('market') },
                { key: 'wallet', icon: <Wallet size={19} />, title: 'KZ Wallet', caption: `${formatKz(kzBalance)} KZ`, onClick: onOpenWallet },
                { key: 'inspiration', icon: <Lightbulb size={19} />, title: 'Inspiration', caption: `${inspiration.length} viral hooks`, onClick: () => setView('inspiration') },
              ].map((tile) => (
                <button
                  key={tile.key}
                  onClick={tile.onClick}
                  style={{
                    textAlign: 'left',
                    borderRadius: 18,
                    background: 'var(--bg-subtle)',
                    border: '1px solid var(--border-hairline)',
                    padding: 14,
                    display: 'flex',
                    flexDirection: 'column',
                    gap: 12,
                  }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
                    <span style={{ width: 36, height: 36, borderRadius: '50%', background: 'var(--bg-card)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: 'var(--ink-primary)' }}>
                      {tile.icon}
                    </span>
                    {tile.badge && (
                      <span style={{ fontSize: 10, fontWeight: 700, color: 'var(--emerald)', background: 'rgba(16,185,129,0.14)', borderRadius: 99, padding: '2px 7px' }}>
                        {tile.badge}
                      </span>
                    )}
                  </div>
                  <div>
                    <div style={{ fontSize: 14.5, fontWeight: 700, color: 'var(--ink-primary)' }}>{tile.title}</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2 }}>{tile.caption}</div>
                  </div>
                </button>
              ))}
            </div>

            <div>
              <div style={{ fontSize: 11, fontWeight: 800, letterSpacing: '0.06em', color: 'var(--ink-muted)', padding: '4px 4px 8px' }}>
                TOOLS &amp; PROGRAMS
              </div>
              <div style={{ borderRadius: 18, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', overflow: 'hidden' }}>
                {onOpenDraftsScheduled && (
                  <>
                    <CompactRow icon={<NotePencil size={19} />} title="Drafts & Scheduled" badge={draftsScheduledCount > 0 ? String(draftsScheduledCount) : undefined} onClick={onOpenDraftsScheduled} />
                    <div style={{ height: 1, background: 'var(--border-hairline)', margin: '0 14px' }} />
                  </>
                )}
                <CompactRow icon={<BookOpen size={19} />} title="Creator Academy" badge={`${completedLessons.length}/${ACADEMY_LESSONS.length}`} onClick={() => setView('academy')} />
                <div style={{ height: 1, background: 'var(--border-hairline)', margin: '0 14px' }} />
                <CompactRow icon={<Coins size={19} />} title="Content Rewards" badge={monetizationStatus?.enrollment.rewards_enabled ? 'Live' : 'Enroll'} onClick={() => setView('payouts')} />
                <div style={{ height: 1, background: 'var(--border-hairline)', margin: '0 14px' }} />
                <CompactRow icon={<Crown size={19} />} title="Subscriptions" badge={existingPlan?.enabled ? `${existingPlan.subscribers_count ?? 0} subs` : 'Set up'} onClick={() => setView('subscriptions')} />
                <div style={{ height: 1, background: 'var(--border-hairline)', margin: '0 14px' }} />
                <CompactRow icon={<Headset size={19} />} title="Creator Support" onClick={() => onToast('Creator Support opens in next release')} />
              </div>
            </div>
            </div>
          </div>
        )}

        {/* AIRY BENTO ACCOUNT ANALYTICS */}
        {view === 'analytics' && (
          <>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 4, padding: 4, borderRadius: 99, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}>
              {(['7D', '28D', '90D', '1Y'] as const).map((r) => (
                <button
                  key={r}
                  onClick={() => setRange(r)}
                  style={{
                    height: 34,
                    borderRadius: 99,
                    background: range === r ? 'var(--btn-solid-bg)' : 'transparent',
                    color: range === r ? 'var(--btn-solid-ink)' : 'var(--ink-muted)',
                    fontSize: 13,
                    fontWeight: range === r ? 800 : 600,
                  }}
                >
                  {r}
                </button>
              ))}
            </div>

            {analyticsError && !remoteTotals && (
              <div style={{ borderRadius: 14, background: 'var(--bg-subtle)', border: '1px solid rgba(239,68,68,0.35)', padding: '12px 14px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
                <span style={{ fontSize: 12.5, color: 'var(--ink-secondary)' }}>{analyticsError}</span>
                <button type="button" onClick={() => setAnalyticsReloadTick((t) => t + 1)} style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--brand)' }}>Retry</button>
              </div>
            )}

            <div style={{ borderRadius: 20, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', padding: 16, display: 'flex', flexDirection: 'column', gap: 12 }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
                <div className="h-scroll" style={{ gap: 4 }}>
                  {([
                    ['impressions', 'Impressions'],
                    ['engagements', 'Engagements'],
                    ['visits', 'Visits'],
                    ['followers', 'Followers'],
                    ['likes', 'Likes'],
                    ['replies', 'Replies'],
                    ['reposts', 'Reposts'],
                    ['bookmarks', 'Saves'],
                  ] as const).map(([id, lbl]) => (
                    <button
                      key={id}
                      onClick={() => setAnalyticsMetric(id)}
                      style={{
                        flexShrink: 0,
                        padding: '5px 10px',
                        borderRadius: 99,
                        background: analyticsMetric === id ? 'var(--bg-card)' : 'transparent',
                        color: analyticsMetric === id ? 'var(--ink-primary)' : 'var(--ink-muted)',
                        fontSize: 11.5,
                        fontWeight: analyticsMetric === id ? 700 : 500,
                      }}
                    >
                      {lbl}
                    </button>
                  ))}
                </div>
                <div style={{ display: 'flex', padding: 2, borderRadius: 99, background: 'var(--bg-card)', flexShrink: 0 }}>
                  {(['line', 'bar'] as const).map((m) => (
                    <button
                      key={m}
                      onClick={() => setChartMode(m)}
                      style={{
                        padding: '4px 8px',
                        borderRadius: 99,
                        fontSize: 10.5,
                        fontWeight: 700,
                        background: chartMode === m ? 'var(--bg-subtle)' : 'transparent',
                        color: chartMode === m ? 'var(--ink-primary)' : 'var(--ink-muted)',
                        textTransform: 'capitalize',
                      }}
                    >
                      {m}
                    </button>
                  ))}
                </div>
              </div>

              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                  {scrubIndex !== null && activeSeries[scrubIndex] !== undefined ? (
                    <>
                      <strong style={{ fontSize: 30, fontWeight: 800, letterSpacing: '-0.03em' }}>
                        {Math.round(activeSeries[scrubIndex]).toLocaleString()}
                      </strong>
                      <span style={{ fontSize: 11.5, fontWeight: 700, color: 'var(--brand)', background: 'rgba(255,90,54,0.14)', borderRadius: 99, padding: '3px 8px' }}>
                        {remoteSeries[scrubIndex]?.label || ''}
                      </span>
                    </>
                  ) : (
                    <>
                      <strong style={{ fontSize: 30, fontWeight: 800, letterSpacing: '-0.03em' }}>{activeHeadline}</strong>
                      <span
                        style={{
                          fontSize: 11.5,
                          fontWeight: 700,
                          color: activeDeltaRaw !== null && activeDeltaRaw !== undefined ? (Number(activeDeltaRaw) < 0 ? 'var(--crimson)' : 'var(--emerald)') : 'var(--ink-muted)',
                          background: activeDeltaRaw !== null && activeDeltaRaw !== undefined ? (Number(activeDeltaRaw) < 0 ? 'rgba(239,68,68,0.14)' : 'rgba(16,185,129,0.14)') : 'var(--bg-card)',
                          borderRadius: 99,
                          padding: '3px 8px',
                        }}
                      >
                        {activeDelta}
                      </span>
                    </>
                  )}
                </div>
                {analyticsLoading && (
                  <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>Updating…</span>
                )}
              </div>

              {chartMode === 'bar' ? (
                <BarSeriesChart points={activeSeries} height={124} />
              ) : (
                <AreaLineChart
                  points={activeSeries}
                  positive={activeDeltaRaw === null || activeDeltaRaw === undefined || Number(activeDeltaRaw) >= 0}
                  height={124}
                  scrubIndex={scrubIndex}
                  onScrub={setScrubIndex}
                />
              )}

              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 11, color: 'var(--ink-muted)' }}>
                <span>{xLabels[0]}</span>
                <span>{xLabels[1]}</span>
                <span>{xLabels[2]}</span>
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
              {[
                { label: 'Engagement rate', value: `${engPct.toFixed(1)}%`, delta: fmtPctDelta(remoteDeltas?.engagements_pct) },
                { label: 'Engagements', value: engTotal.toLocaleString(), delta: fmtPctDelta(remoteDeltas?.engagements_pct) },
                { label: 'Profile visits', value: visits.toLocaleString(), delta: fmtPctDelta(remoteDeltas?.profile_visits_pct) },
                { label: 'New followers', value: newFollowers.toLocaleString(), delta: fmtPctDelta(remoteDeltas?.new_followers_pct) },
                { label: 'Detail expands', value: detailExpands.toLocaleString(), delta: range },
                { label: 'Link clicks', value: linkClicks.toLocaleString(), delta: range },
              ].map((m) => (
                <div key={m.label} style={{ borderRadius: 16, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', padding: 14 }}>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{m.label}</div>
                  <div style={{ fontSize: 21, fontWeight: 800, marginTop: 3 }}>{m.value}</div>
                  <div style={{ fontSize: 11.5, fontWeight: 700, marginTop: 2, color: m.delta.startsWith('-') ? 'var(--crimson)' : m.delta.startsWith('+') ? 'var(--emerald)' : 'var(--ink-muted)' }}>
                    {m.delta}
                  </div>
                </div>
              ))}
            </div>

            {(() => {
              const maxEng = Math.max(1, likes, replies, reposts, bookmarks);
              return (
                <div style={{ borderRadius: 16, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', padding: 14, display: 'flex', flexDirection: 'column', gap: 9 }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                    <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)' }}>Engagement breakdown</strong>
                    <span style={{ fontSize: 11.5, color: 'var(--ink-muted)', fontWeight: 600 }}>
                      {remoteBreakdown?.total_posts_count ?? remoteBreakdown?.posts_count ?? (myPosts.length + mySquads.length + myReels.length)} published
                    </span>
                  </div>
                  {[
                    { label: 'Likes & upvotes', value: likes, color: 'var(--brand)' },
                    { label: 'Replies', value: replies, color: 'var(--emerald)' },
                    { label: 'Reposts', value: reposts, color: '#3B82F6' },
                    { label: 'Bookmarks', value: bookmarks, color: '#A855F7' },
                  ].map((row) => (
                    <div key={row.label} style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
                      <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12 }}>
                        <span style={{ color: 'var(--ink-secondary)' }}>{row.label}</span>
                        <strong style={{ color: 'var(--ink-primary)' }}>{row.value.toLocaleString()}</strong>
                      </div>
                      <div style={{ height: 5, borderRadius: 99, background: 'var(--bg-card)', overflow: 'hidden' }}>
                        <div style={{ width: `${row.value > 0 ? Math.max(4, (row.value / maxEng) * 100) : 0}%`, height: '100%', background: row.color, borderRadius: 99 }} />
                      </div>
                    </div>
                  ))}
                  {remoteBreakdown && (
                    <div style={{ display: 'flex', justifyContent: 'space-between', paddingTop: 6, borderTop: '1px solid var(--border-hairline)', fontSize: 11.5, color: 'var(--ink-muted)' }}>
                      <span>Pulse: {remoteBreakdown.total_pulse_count ?? remoteBreakdown.pulse_count ?? 0}</span>
                      <span>Squads: {remoteBreakdown.total_squad_count ?? remoteBreakdown.squad_count ?? 0}</span>
                      <span>Reels: {remoteBreakdown.total_reel_count ?? remoteBreakdown.reel_count ?? 0}</span>
                    </div>
                  )}
                </div>
              );
            })()}

            <div style={{ fontSize: 15, fontWeight: 800, paddingTop: 4 }}>Top performing posts</div>
            {remoteTopPosts.length === 0 ? (
              <div style={{ padding: '12px 4px', fontSize: 13, color: 'var(--ink-muted)' }}>
                Publish posts in this period to see your top performers.
              </div>
            ) : (
              remoteTopPosts.map((tp) => {
                const selfAuthor: UserProfile = currentUser ?? {
                  id: '',
                  name: 'You',
                  handle: '',
                  campus: tp.campus || 'ALL',
                  department: '',
                  level: '',
                  initials: 'K',
                  accentColor: '#2E323B',
                  avatarShape: currentTier.startsWith('org_') ? 'square' : 'circle',
                  verified: currentTier !== 'free',
                  isGov: currentTier === 'gov_school',
                  kycVerified: false,
                  bio: '',
                  followers: followersCount,
                  following: 0,
                  subscriptionTier: currentTier,
                };
                const kind = tp.kind.toLowerCase();
                let cardNode: React.ReactNode;
                if (kind === 'squad') {
                  const foundSq = squads.find((s) => s.id === tp.id);
                  const sq: SquadPost = foundSq
                    ? { ...foundSq, views: Math.max(foundSq.views ?? 0, tp.views) }
                    : {
                        id: tp.id,
                        community: tp.community_slug || 'k/general',
                        communityColor: '#2C2C32',
                        communityAvatarUrl: tp.community_icon_url || undefined,
                        author: tp.anonymous_mask ? 'Anonymous' : selfAuthor.handle,
                        authorAvatarUrl: tp.anonymous_mask ? undefined : selfAuthor.avatarUrl,
                        authorAvatarShape: tp.anonymous_mask ? 'circle' : selfAuthor.avatarShape,
                        authorVerified: !tp.anonymous_mask && selfAuthor.verified,
                        authorIsOrg: !tp.anonymous_mask && Boolean(selfAuthor.subscriptionTier?.startsWith('org_')),
                        authorIsGov: !tp.anonymous_mask && Boolean(selfAuthor.isGov),
                        affiliatedOrg: tp.anonymous_mask ? undefined : selfAuthor.affiliatedOrg,
                        affiliatedOrgAvatarUrl: tp.anonymous_mask ? undefined : selfAuthor.affiliatedOrgAvatarUrl,
                        campus: tp.campus || selfAuthor.campus,
                        timeAgo: fmtAnalyticsRelTime(tp.created_at || undefined),
                        flair: tp.flair || (tp.anonymous_mask ? 'Anonymous' : ''),
                        flairColor: tp.flair_color || undefined,
                        flairTextColor: tp.flair_text_color || undefined,
                        anonymousMask: Boolean(tp.anonymous_mask),
                        title: tp.title || '',
                        body: tp.body,
                        imageUrl: tp.media_json?.[0]?.type === 'image' ? tp.media_json[0].url : undefined,
                        mediaItems: tp.media_json?.length ? tp.media_json : undefined,
                        score: tp.upvotes_count - tp.downvotes_count,
                        downvotes: tp.downvotes_count,
                        reposts: tp.reposts,
                        replyCount: tp.replies,
                        comments: [],
                        views: tp.views,
                        editedAt: tp.edited_at || undefined,
                        editCount: tp.edit_count ?? 0,
                      };
                  cardNode = (
                    <div style={{ margin: '0 -14px' }}>
                      <SquadPostCard
                        post={sq}
                        allSquads={squads}
                        communities={communities}
                        currentUserHandle={selfAuthor.handle}
                        hideJoinButton
                        onOpenPost={(id) => onOpenPostAnalytics?.(id)}
                        onOpenPostAnalytics={onOpenPostAnalytics}
                        onToast={onToast}
                      />
                    </div>
                  );
                } else if (kind === 'reel') {
                  const foundRl = reels.find((r) => r.id === tp.id);
                  const rl: ReelItem = foundRl
                    ? { ...foundRl, views: Math.max(foundRl.views ?? 0, tp.views) }
                    : {
                        id: tp.id,
                        creator: selfAuthor,
                        caption: tp.body,
                        soundTitle: tp.sound_title || 'Original audio',
                        videoPosterUrl: tp.media_json?.[0]?.thumbnailUrl || tp.media_url || '',
                        videoUrl: tp.media_json?.find((m) => m.type === 'video')?.url,
                        thumbnailUrl: tp.media_json?.[0]?.thumbnailUrl || (tp.media_json?.[0]?.type === 'image' ? tp.media_json[0].url : tp.media_url || undefined),
                        badgeText: 'REEL',
                        durationSec: 15,
                        timeAgo: fmtAnalyticsRelTime(tp.created_at || undefined),
                        likes: tp.likes,
                        commentCount: tp.replies,
                        comments: [],
                        reposts: tp.reposts,
                        shares: tp.reposts,
                        views: tp.views,
                        category: 'for-you',
                        editedAt: tp.edited_at || undefined,
                        editCount: tp.edit_count ?? 0,
                      };
                  cardNode = (
                    <AnalyticsReelCard
                      reel={rl}
                      viewsOverride={tp.views}
                      onOpenStats={() => onOpenPostAnalytics?.(tp.id)}
                    />
                  );
                } else {
                  const foundP = posts.find((p) => p.id === tp.id);
                  const pulse: PulsePost = foundP
                    ? { ...foundP, views: Math.max(foundP.views ?? 0, tp.views) }
                    : {
                        id: tp.id,
                        author: selfAuthor,
                        timeAgo: fmtAnalyticsRelTime(tp.created_at || undefined),
                        timestampFull: tp.created_at || '',
                        category: 'for-you',
                        body: tp.body,
                        imageUrl: tp.media_json?.[0]?.type === 'image' ? tp.media_json[0].url : undefined,
                        mediaItems: tp.media_json?.length ? tp.media_json : undefined,
                        views: tp.views,
                        likes: tp.likes,
                        reposts: tp.reposts,
                        bookmarks: tp.bookmarks,
                        replies: [],
                        tags: [],
                        editedAt: tp.edited_at || undefined,
                        editCount: tp.edit_count ?? 0,
                      };
                  cardNode = (
                    <div style={{ margin: '0 -14px' }}>
                      <PulsePostCard
                        post={pulse}
                        allPosts={posts}
                        currentUserHandle={selfAuthor.handle}
                        onOpenPost={(id) => onOpenPostAnalytics?.(id)}
                        onOpenPostAnalytics={onOpenPostAnalytics}
                        onToast={onToast}
                      />
                    </div>
                  );
                }
                return (
                  <div key={tp.id} style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                    {cardNode}
                    <button
                      type="button"
                      onClick={() => onOpenPostAnalytics?.(tp.id)}
                      style={{
                        width: '100%',
                        borderRadius: 12,
                        background: 'var(--bg-subtle)',
                        border: '1px solid var(--border-hairline)',
                        padding: '8px 12px',
                        display: 'flex',
                        justifyContent: 'space-between',
                        alignItems: 'center',
                        gap: 10,
                        cursor: 'pointer',
                      }}
                    >
                      <span style={{ fontSize: 12, color: 'var(--ink-muted)', fontWeight: 600, fontVariantNumeric: 'tabular-nums' }}>
                        {fmtCompactCount(tp.views)} views · {fmtCompactCount(tp.engagements)} eng ({tp.engagement_rate.toFixed(1)}%)
                      </span>
                      <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 11.5, fontWeight: 800, color: 'var(--brand)', background: 'rgba(255,90,54,0.12)', borderRadius: 99, padding: '3px 10px' }}>
                        <ViewsGlyph size={12.5} color="var(--brand)" />
                        View stats
                      </span>
                    </button>
                  </div>
                );
              })
            )}
          </>
        )}

        {/* CLEAN EDITORIAL POST MARKET HUB */}
        {view === 'market' && (
          <>
            <div
              style={{
                borderRadius: 20,
                background: 'var(--bg-subtle)',
                border: '1px solid var(--border-hairline)',
                padding: 16,
                display: 'flex',
                flexDirection: 'column',
                gap: 12,
              }}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 12 }}>
                <div>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)', fontWeight: 600 }}>Portfolio value</div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginTop: 4 }}>
                    <strong style={{ fontSize: 24, fontWeight: 800, letterSpacing: '-0.02em', fontVariantNumeric: 'tabular-nums' }}>
                      {formatKz(portfolioValKz)} KZ
                    </strong>
                    {ownedAssets.length > 0 && (
                      <span
                        style={{
                          fontSize: 11.5,
                          fontWeight: 700,
                          color: portfolioPnlKz >= 0 ? 'var(--emerald)' : 'var(--crimson)',
                          background: portfolioPnlKz >= 0 ? 'rgba(16,185,129,0.14)' : 'rgba(239,68,68,0.14)',
                          borderRadius: 99,
                          padding: '2px 7px',
                        }}
                      >
                        {portfolioPnlKz >= 0 ? '+' : ''}{formatKz(portfolioPnlKz)}
                      </span>
                    )}
                  </div>
                </div>
                <div style={{ textAlign: 'right', display: 'flex', flexDirection: 'column', gap: 3, alignItems: 'flex-end' }}>
                  <div style={{ fontSize: 11.5, color: 'var(--ink-muted)', fontWeight: 600 }}>Available</div>
                  <strong style={{ fontSize: 15, fontWeight: 800, color: 'var(--ink-primary)', fontVariantNumeric: 'tabular-nums' }}>
                    {formatKz(kzBalance)} KZ
                  </strong>
                  <span style={{ fontSize: 11, color: 'var(--ink-muted)' }}>{ownedAssets.length} backed</span>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setShowMarketGuide((v) => !v)}
                style={{
                  alignSelf: 'flex-start',
                  fontSize: 12,
                  fontWeight: 700,
                  color: 'var(--brand)',
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 4,
                  padding: 0,
                }}
              >
                {showMarketGuide ? 'Hide guide' : 'How Post Market works'}
              </button>
              {showMarketGuide && (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 6, fontSize: 12.5, color: 'var(--ink-secondary)', lineHeight: 1.4, paddingTop: 4, borderTop: '1px solid var(--border-hairline)' }}>
                  <div><strong style={{ color: 'var(--ink-primary)' }}>1. Back posts you love</strong> — start from 0.10 KZ (non-cash Kruz Points).</div>
                  <div><strong style={{ color: 'var(--ink-primary)' }}>2. Price moves with demand</strong> — each buy raises the share price; sell anytime.</div>
                  <div><strong style={{ color: 'var(--ink-primary)' }}>3. Creators earn 1%</strong> — every trade sends a 1% KZ royalty to the author.</div>
                </div>
              )}
            </div>

            <div className="search-pill" style={{ background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', height: 40 }}>
              <MagnifyingGlass size={15} weight="bold" />
              <input
                placeholder="Search posts or @creators..."
                value={marketQuery}
                onChange={(e) => setMarketQuery(e.target.value)}
                style={{ fontSize: 13.5 }}
              />
              {marketQuery && (
                <button type="button" onClick={() => setMarketQuery('')} aria-label="Clear" style={{ color: 'var(--ink-muted)', display: 'inline-flex' }}>
                  <X size={12} weight="bold" />
                </button>
              )}
            </div>

            <div className="h-scroll" style={{ gap: 8 }}>
              {(['all', 'trending', 'early', 'campus', 'owned'] as const).map((f) => {
                const active = marketFilter === f;
                return (
                  <button
                    key={f}
                    onClick={() => setMarketFilter(f)}
                    style={{
                      flexShrink: 0,
                      padding: '7px 13px',
                      borderRadius: 99,
                      fontSize: 12.5,
                      fontWeight: active ? 700 : 600,
                      background: active ? 'var(--btn-solid-bg)' : 'var(--bg-subtle)',
                      color: active ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
                      border: active ? '1px solid transparent' : '1px solid var(--border-hairline)',
                      textTransform: 'capitalize',
                    }}
                  >
                    {f === 'owned' ? `Backed (${ownedAssets.length})` : f}
                  </button>
                );
              })}
            </div>

            {filteredMarket.map((asset) => {
              const spot = 1.0 + 0.04 * Math.max(0, asset.sharesSupply);
              const up = asset.change24hPct >= 0;
              const isNew = asset.holders === 0 && asset.volumeKz <= 0;
              const snippetText = (asset.postSnippet || '').trim() || (asset.isVideo ? 'Video post' : asset.mediaUrl ? 'Photo post' : 'Campus post');
              const isVerified = asset.authorTier !== 'free';
              return (
                <button
                  key={asset.id}
                  onClick={() => setSelectedAssetId(asset.id)}
                  style={{
                    width: '100%',
                    textAlign: 'left',
                    borderRadius: 18,
                    background: 'var(--bg-subtle)',
                    border: '1px solid var(--border-hairline)',
                    padding: 14,
                    display: 'flex',
                    flexDirection: 'column',
                    gap: 10,
                  }}
                >
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0, flex: 1 }}>
                      <Avatar
                        initials={asset.authorInitials}
                        color={asset.authorColor}
                        src={asset.authorAvatarUrl}
                        size={36}
                        shape={asset.authorTier.startsWith('org_') && asset.authorIsSquare ? 'square' : 'circle'}
                      />
                      <div style={{ minWidth: 0, flex: 1 }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 4, minWidth: 0 }}>
                          <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                            {asset.authorName || `@${asset.authorHandle}`}
                          </strong>
                          {isVerified && (
                            <VerifiedSeal size={12} variant={asset.authorTier.startsWith('org_') ? 'org' : asset.authorTier === 'gov_school' ? 'gov' : 'premium'} />
                          )}
                          {asset.affiliatedOrg && (
                            <AffiliateBadge orgName={asset.affiliatedOrg} avatarUrl={asset.affiliatedOrgAvatarUrl} size={12} />
                          )}
                        </div>
                        <div style={{ fontSize: 11.5, color: 'var(--ink-muted)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                          @{asset.authorHandle}{asset.campus && asset.campus !== 'ALL' ? ` · ${asset.campus}` : ''}
                        </div>
                      </div>
                    </div>
                    <div style={{ textAlign: 'right', flexShrink: 0 }}>
                      <div style={{ fontSize: 14.5, fontWeight: 800, color: 'var(--ink-primary)', fontVariantNumeric: 'tabular-nums' }}>
                        {formatKz(spot)} KZ
                      </div>
                      <span
                        style={{
                          display: 'inline-block',
                          marginTop: 2,
                          fontSize: 10.5,
                          fontWeight: 700,
                          color: isNew ? 'var(--brand)' : up ? 'var(--emerald)' : 'var(--crimson)',
                          background: isNew ? 'rgba(255,79,4,0.12)' : up ? 'rgba(16,185,129,0.14)' : 'rgba(239,68,68,0.14)',
                          borderRadius: 99,
                          padding: '2px 7px',
                        }}
                      >
                        {isNew ? 'New' : `${up ? '+' : ''}${asset.change24hPct.toFixed(1)}%`}
                      </span>
                    </div>
                  </div>

                  <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                    <div
                      style={{
                        flex: 1,
                        minWidth: 0,
                        fontSize: 13.5,
                        fontWeight: 500,
                        color: 'var(--ink-primary)',
                        lineHeight: 1.38,
                        display: '-webkit-box',
                        WebkitLineClamp: 2,
                        WebkitBoxOrient: 'vertical',
                        overflow: 'hidden',
                      }}
                    >
                      {snippetText}
                    </div>
                    {(asset.thumbnailUrl || asset.mediaUrl) && !asset.isVideo && (
                      <img
                        src={asset.thumbnailUrl || asset.mediaUrl}
                        alt=""
                        style={{ width: 48, height: 48, borderRadius: 10, objectFit: 'cover', flexShrink: 0 }}
                      />
                    )}
                  </div>

                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', paddingTop: 6, borderTop: '1px solid var(--border-hairline)' }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 11.5, color: 'var(--ink-muted)' }}>
                      <span>{asset.holders} {asset.holders === 1 ? 'backer' : 'backers'}</span>
                      {asset.volumeKz > 0 && <span>· Vol {formatKz(asset.volumeKz)}</span>}
                      {asset.ownedShares > 0 && (
                        <span style={{ color: 'var(--emerald)', fontWeight: 700 }}>· You hold {asset.ownedShares.toFixed(2)} sh</span>
                      )}
                    </div>
                    <MiniSparkline points={asset.sparkline.length >= 2 ? asset.sparkline : [spot, spot]} positive={up} />
                  </div>
                </button>
              );
            })}
            {filteredMarket.length === 0 && (
              <div style={{ padding: 28, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 13.5 }}>
                No matching posts yet.
              </div>
            )}
          </>
        )}

        {view === 'inspiration' && inspiration.map((item) => (
          <div key={item.id} className="v11-card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span className="v11-tier-badge"><Lightbulb size={12} weight="fill" /> {item.tag}</span>
              <span className="v11-pos" style={{ fontSize: 12, fontWeight: 700 }}>{item.growthLabel}</span>
            </div>
            <strong style={{ fontSize: 15.5 }}>{item.title}</strong>
            <p style={{ margin: 0, fontSize: 13.5, color: 'var(--ink-secondary)', lineHeight: 1.4 }}>{item.hook}</p>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{item.sound} · {item.postsCount}</span>
              <button className="btn-outline" style={{ padding: '5px 12px', fontSize: 12 }} onClick={() => onUseIdea(item.title)}>
                Use hook <ArrowUpRight size={12} weight="bold" />
              </button>
            </div>
          </div>
        ))}

        {view === 'academy' && ACADEMY_LESSONS.map((lesson) => {
          const done = completedLessons.includes(lesson.id);
          return (
            <div key={lesson.id} className="v11-card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <span className="v11-tier-badge">{lesson.tag}</span>
                <button
                  className="r-chip"
                  style={{ height: 26, fontSize: 11.5, display: 'inline-flex', alignItems: 'center', gap: 4 }}
                  onClick={() => setCompletedLessons((prev) => (done ? prev.filter((x) => x !== lesson.id) : [...prev, lesson.id]))}
                >
                  {done && <Check size={12} weight="bold" color="var(--emerald)" />}
                  {done ? 'Done' : 'Mark read'}
                </button>
              </div>
              <strong style={{ fontSize: 15 }}>{lesson.title}</strong>
              <p style={{ margin: 0, fontSize: 13.5, color: 'var(--ink-secondary)', lineHeight: 1.45 }}>{lesson.summary}</p>
            </div>
          );
        })}

        {view === 'payouts' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
            <div className="v11-card" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
              <span className="v11-tier-badge" style={{ alignSelf: 'flex-start' }}>
                {monetizationStatus?.enrollment.rewards_enabled ? 'Enrolled' : 'Bi-weekly NGN pool'}
              </span>
              <strong style={{ fontSize: 18 }}>Content Rewards</strong>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
                <div style={{ padding: 10, borderRadius: 12, background: 'var(--bg-card)' }}>
                  <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>Available cash</div>
                  <strong style={{ fontSize: 15, fontVariantNumeric: 'tabular-nums' }}>
                    {formatNgn(monetizationStatus?.balances.available_kobo ?? 0)}
                  </strong>
                </div>
                <div style={{ padding: 10, borderRadius: 12, background: 'var(--bg-card)' }}>
                  <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>Estimated cycle</div>
                  <strong style={{ fontSize: 15, color: 'var(--emerald)', fontVariantNumeric: 'tabular-nums' }}>
                    {formatNgn(monetizationStatus?.balances.estimated_cycle_kobo ?? 0)}
                  </strong>
                </div>
              </div>
              <p style={{ margin: 0, fontSize: 12.5, color: 'var(--ink-secondary)', lineHeight: 1.45 }}>
                Quality score: <strong>{monetizationStatus?.balances.current_cycle_quality_score ?? 0}</strong> ({monetizationStatus?.balances.current_cycle_qualified_views ?? 0} qualified views, {((monetizationStatus?.balances.tier_multiplier_bps ?? 10000) / 10000).toFixed(2)}x tier multiplier). 40% of net Premium revenue enters the pool every 14 days, capped at 15% per creator.
              </p>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                <button className="btn-primary" style={{ padding: '8px 14px', fontSize: 13 }} onClick={onOpenWallet}>
                  Open Cash Wallet
                </button>
                <button className="btn-outline" style={{ padding: '8px 14px', fontSize: 13 }} onClick={onOpenPremium}>
                  View Premium Plans
                </button>
              </div>
            </div>

            {monetizationStatus && (
              <>
                <div className="v11-card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  <strong style={{ fontSize: 14 }}>Tier 1 · Tips Milestones</strong>
                  {monetizationStatus.tier1_gates.map((g) => (
                    <div key={g.key} style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12.5 }}>
                      <span style={{ color: g.met ? 'var(--ink-primary)' : 'var(--ink-secondary)' }}>{g.label}</span>
                      <strong style={{ color: g.met ? 'var(--emerald)' : 'var(--ink-muted)', fontVariantNumeric: 'tabular-nums' }}>
                        {g.target === 1 ? (g.met ? 'Done' : 'Required') : `${g.current.toLocaleString()} / ${g.target.toLocaleString()}`}
                      </strong>
                    </div>
                  ))}
                </div>
                <div className="v11-card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  <strong style={{ fontSize: 14 }}>Tier 2 · Rewards Milestones</strong>
                  {monetizationStatus.tier2_gates.map((g) => (
                    <div key={g.key} style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12.5 }}>
                      <span style={{ color: g.met ? 'var(--ink-primary)' : 'var(--ink-secondary)' }}>{g.label}</span>
                      <strong style={{ color: g.met ? 'var(--emerald)' : 'var(--ink-muted)', fontVariantNumeric: 'tabular-nums' }}>
                        {g.target === 1 ? (g.met ? 'Done' : 'Required') : `${g.current.toLocaleString()} / ${g.target.toLocaleString()}`}
                      </strong>
                    </div>
                  ))}
                </div>
              </>
            )}
          </div>
        )}

        {view === 'subscriptions' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
            <div className="v11-card" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <div>
                  <strong style={{ fontSize: 17 }}>Creator Subscriptions</strong>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Keep 90% of monthly recurring revenue (10% fee)</div>
                </div>
                <button
                  className={`toggle-btn ${monetizationStatus?.enrollment.rewards_enabled && subEnabled ? 'on' : ''}`}
                  onClick={() => {
                    if (!monetizationStatus?.enrollment.rewards_enabled) {
                      onToast('Complete Tier 2 Creator Rewards milestones first');
                      return;
                    }
                    setSubEnabled((v) => !v);
                  }}
                  aria-label="Enable Creator Subscriptions"
                  aria-pressed={Boolean(monetizationStatus?.enrollment.rewards_enabled && subEnabled)}
                >
                  <span className="toggle-knob" />
                </button>
              </div>
              {!monetizationStatus?.enrollment.rewards_enabled && (
                <div style={{ padding: '8px 12px', borderRadius: 10, background: 'rgba(255, 90, 54, 0.12)', color: 'var(--brand)', fontSize: 12, fontWeight: 600 }}>
                  Locked · Complete Tier 2 Creator Rewards milestones in Content Rewards to enable Subscriptions.
                </div>
              )}
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
                <div style={{ padding: 10, borderRadius: 12, background: 'var(--bg-card)' }}>
                  <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>Active subscribers</div>
                  <strong style={{ fontSize: 16 }}>{subscribers.length}</strong>
                </div>
                <div style={{ padding: 10, borderRadius: 12, background: 'var(--bg-card)' }}>
                  <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>Monthly net est.</div>
                  <strong style={{ fontSize: 16, color: 'var(--emerald)' }}>
                    {formatNgn(Math.round(subscribers.reduce((s, r) => s + Number(r.plan_price_kobo || 0), 0) * 0.9))}
                  </strong>
                </div>
              </div>
              <input placeholder="Tier title" value={subTitle} onChange={(e) => setSubTitle(e.target.value)} style={{ height: 42, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)' }} />
              <textarea rows={2} placeholder="Tier description" value={subDesc} onChange={(e) => setSubDesc(e.target.value)} style={{ padding: 12, borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', resize: 'none' }} />
              <input type="number" min={500} max={100000} placeholder="Monthly price in ₦ (500 to 100,000)" value={subPriceNgn} onChange={(e) => setSubPriceNgn(e.target.value)} style={{ height: 42, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontWeight: 700 }} />
              <textarea rows={3} placeholder="One perk per line" value={subPerksText} onChange={(e) => setSubPerksText(e.target.value)} style={{ padding: 12, borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', resize: 'none', fontSize: 13 }} />
              <div style={{ display: 'flex', gap: 8 }}>
                <button
                  className="btn-primary"
                  disabled={subSaving}
                  onClick={async () => {
                    const priceKobo = Math.floor((Number(subPriceNgn) || 0) * 100);
                    if (priceKobo < 50_000 || priceKobo > 10_000_000) {
                      onToast('Price must be between ₦500 and ₦100,000/month');
                      return;
                    }
                    setSubSaving(true);
                    const perks = subPerksText.split('\n').map((s) => s.trim()).filter(Boolean).slice(0, 6);
                    const res = await upsertMyCreatorSubPlan({
                      enabled: subEnabled,
                      title: subTitle.trim() || 'Supporter Tier',
                      description: subDesc.trim(),
                      monthlyPriceKobo: priceKobo,
                      perks: perks.length ? perks : ['Subscriber-only posts'],
                    });
                    setSubSaving(false);
                    if (!res.ok) onToast(res.error || 'Could not save subscription tier');
                    else onToast(subEnabled ? 'Creator Subscriptions is LIVE!' : 'Subscription tier saved (paused)');
                  }}
                >
                  {subSaving ? 'Saving...' : 'Save Subscription Tier'}
                </button>
                <button className="btn-outline" onClick={onOpenWallet}>Open Wallet</button>
              </div>
            </div>

            <div className="v11-card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              <strong style={{ fontSize: 14 }}>Subscribers ({subscribers.length})</strong>
              {subscribers.length === 0 ? (
                <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>No active subscribers yet. Share your profile link or post subscriber-only content.</div>
              ) : subscribers.map((sub) => (
                <div key={sub.id} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 13 }}>
                  <div><strong>{sub.display_name}</strong> <span style={{ color: 'var(--ink-muted)' }}>@{sub.handle}</span></div>
                  <span style={{ color: 'var(--emerald)', fontWeight: 700 }}>{formatNgn(sub.plan_price_kobo)}/mo</span>
                </div>
              ))}
            </div>
          </div>
        )}
      </div>

      {selectedAsset && (() => {
        const rawPid = selectedAsset.id.replace(/^pm-/, '');
        const pPost = posts.find((p) => p.id === rawPid);
        const sPost = squads.find((s) => s.id === rawPid);
        const rItem = reels.find((r) => r.id === rawPid);
        return (
          <PostMarketSheet
            asset={selectedAsset}
            kzBalance={kzBalance}
            pulsePost={pPost}
            squadPost={sPost}
            reelItem={rItem}
            communities={communities}
            currentUserHandle={currentUser?.handle || ''}
            onOpenPost={onOpenPost ? (pid, kind) => {
              setSelectedAssetId(null);
              onOpenPost(pid, kind);
            } : undefined}
            onTradeMarket={onTradeMarket}
            onSendTraderChat={onSendTraderChat}
            onClose={() => setSelectedAssetId(null)}
            onToast={onToast}
          />
        );
      })()}
    </div>
  );
}
