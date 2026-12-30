import { useMemo, useState } from 'react';
import {
  ArrowDown,
  ArrowUp,
  Info,
  ShieldCheck,
} from '@phosphor-icons/react';
import { KruzActionMenu, KruzSelect } from './KruzDropdown';

export interface DailyPoint {
  date: string;
  label: string;
  users: number;
  waitlist: number;
  posts: number;
}

export interface OverviewData {
  users?: number;
  total_users?: number;
  verified_users?: number;
  org_accounts?: number;
  gov_accounts?: number;
  banned_users?: number;
  restricted_users?: number;
  posts?: number;
  total_posts?: number;
  total_pulse_posts?: number;
  total_squad_threads?: number;
  total_reels?: number;
  communities?: number;
  total_communities?: number;
  groups?: number;
  total_groups?: number;
  open_reports?: number;
  open_appeals?: number;
  pending_requests?: number;
  pending_verifications?: number;
  total_kz_supply?: number;
  market_volume_kz?: number;
  waitlist_total?: number;
  waitlist_reserved?: number;
  waitlist_claimed?: number;
  waitlist_released?: number;
  published_blogs?: number;
  draft_blogs?: number;
  total_jobs?: number;
  open_jobs?: number;
  draft_jobs?: number;
  job_applications_total?: number;
  job_applications_new?: number;
  job_applications_last_7d?: number;
  users_last_7d?: number;
  users_prev_7d?: number;
  waitlist_last_7d?: number;
  waitlist_prev_7d?: number;
  posts_last_7d?: number;
  posts_prev_7d?: number;
  daily_series?: DailyPoint[];
  tier_breakdown?: { tier: string; count: number }[];
  campus_breakdown?: { campus: string; count: number }[];
}

function pctDelta(cur = 0, prev = 0): { pct: string; up: boolean } {
  if (prev === 0 && cur === 0) return { pct: '0.0%', up: true };
  if (prev === 0 && cur > 0) return { pct: '+100%', up: true };
  const diff = ((cur - prev) / prev) * 100;
  const rounded = Math.abs(diff).toFixed(1);
  return { pct: `${rounded}%`, up: diff >= 0 };
}

function shortDateLabel(raw: string): string {
  return raw || '';
}

interface DashboardViewProps {
  overview: OverviewData;
  chainResult: any;
  onRunLedgerCheck: () => void;
  onNavigateTab: (tab: any) => void;
}

export function DashboardView({
  overview,
  chainResult,
  onRunLedgerCheck,
  onNavigateTab,
}: DashboardViewProps) {
  const [chartMetric, setChartMetric] = useState<'users' | 'waitlist' | 'posts'>('users');
  const [chartRange, setChartRange] = useState<'7' | '14' | '30'>('30');
  const [hoverIdx, setHoverIdx] = useState<number | null>(null);
  const [mgmtTab, setMgmtTab] = useState<'moderation' | 'content' | 'tiers'>('moderation');

  const totalUsers = Number(overview.total_users ?? overview.users ?? 0);
  const totalPosts = Number(overview.total_posts ?? overview.posts ?? 0);
  const totalCommunities = Number(overview.total_communities ?? overview.communities ?? 0);
  const totalGroups = Number(overview.total_groups ?? overview.groups ?? 0);
  const pendingVerif = Number(overview.pending_verifications ?? overview.pending_requests ?? 0);
  const waitlistTotal = Number(overview.waitlist_total ?? 0);
  const waitlistReserved = Number(overview.waitlist_reserved ?? 0);
  const publishedBlogs = Number(overview.published_blogs ?? 0);
  const draftBlogs = Number(overview.draft_blogs ?? 0);
  const openReports = Number(overview.open_reports ?? 0);
  const openAppeals = Number(overview.open_appeals ?? 0);
  const restrictedUsers = Number(overview.restricted_users ?? 0);
  const bannedUsers = Number(overview.banned_users ?? 0);

  const userDelta = pctDelta(overview.users_last_7d ?? 0, overview.users_prev_7d ?? 0);
  const waitlistDelta = pctDelta(overview.waitlist_last_7d ?? 0, overview.waitlist_prev_7d ?? 0);
  const postDelta = pctDelta(overview.posts_last_7d ?? 0, overview.posts_prev_7d ?? 0);
  const activeRatio = totalUsers > 0
    ? Math.round(((totalUsers - bannedUsers) / totalUsers) * 100)
    : 100;

  const series = useMemo<DailyPoint[]>(() => {
    const raw = Array.isArray(overview.daily_series) ? overview.daily_series : [];
    const days = Number(chartRange);
    if (raw.length === 0) {
      const fallback: DailyPoint[] = [];
      for (let i = days - 1; i >= 0; i -= 1) {
        const d = new Date(Date.now() - i * 86_400_000);
        fallback.push({
          date: d.toISOString().slice(0, 10),
          label: d.toLocaleDateString('en-US', { month: 'short', day: '2-digit' }),
          users: 0,
          waitlist: 0,
          posts: 0,
        });
      }
      return fallback;
    }
    return raw.slice(-days);
  }, [overview.daily_series, chartRange]);

  const metricHeadline = useMemo(() => {
    const sum = series.reduce((acc, pt) => acc + Number(pt[chartMetric] || 0), 0);
    if (chartMetric === 'users') return `${totalUsers.toLocaleString()} total`;
    if (chartMetric === 'waitlist') return `${waitlistTotal.toLocaleString()} reserved`;
    return `${sum.toLocaleString()} posts`;
  }, [series, chartMetric, totalUsers, waitlistTotal]);

  const activeDelta =
    chartMetric === 'users' ? userDelta : chartMetric === 'waitlist' ? waitlistDelta : postDelta;

  // SVG chart dimensions
  const W = 760;
  const H = 220;
  const PAD_L = 38;
  const PAD_R = 16;
  const PAD_T = 20;
  const PAD_B = 18;
  const plotW = W - PAD_L - PAD_R;
  const plotH = H - PAD_T - PAD_B;

  const values = series.map((d) => Number(d[chartMetric] || 0));
  const rawMax = Math.max(...values, 4);
  const niceMax = Math.ceil(rawMax / 4) * 4;
  const stepX = series.length > 1 ? plotW / (series.length - 1) : plotW;

  const points = series.map((d, i) => {
    const v = Number(d[chartMetric] || 0);
    const x = PAD_L + i * stepX;
    const y = PAD_T + plotH - (v / niceMax) * plotH;
    return { x, y, v, label: d.label, date: d.date };
  });

  const linePath = points
    .map((p, i) => `${i === 0 ? 'M' : 'L'} ${p.x.toFixed(1)} ${p.y.toFixed(1)}`)
    .join(' ');
  const areaPath = points.length > 0
    ? `${linePath} L ${points[points.length - 1].x.toFixed(1)} ${(PAD_T + plotH).toFixed(1)} L ${points[0].x.toFixed(1)} ${(PAD_T + plotH).toFixed(1)} Z`
    : '';

  const defaultIdx = Math.max(0, points.length - 1);
  const selectedIdx = hoverIdx !== null && points[hoverIdx] ? hoverIdx : defaultIdx;
  const activePoint = points[selectedIdx] ?? null;

  const xTickIndices = useMemo(() => {
    if (series.length <= 6) return series.map((_, i) => i);
    const stride = Math.max(1, Math.floor((series.length - 1) / 5));
    const list: number[] = [];
    for (let i = 0; i < series.length; i += stride) list.push(i);
    if (list[list.length - 1] !== series.length - 1) list.push(series.length - 1);
    return list;
  }, [series]);

  // Grouped bars for campus breakdown (or content pillars fallback)
  const campusBars = useMemo(() => {
    const cb = Array.isArray(overview.campus_breakdown) ? overview.campus_breakdown : [];
    if (cb.length > 0) return cb.slice(0, 8);
    return [
      { campus: 'Pulse', count: Number(overview.total_pulse_posts ?? 0) },
      { campus: 'Squads', count: Number(overview.total_squad_threads ?? 0) },
      { campus: 'Reels', count: Number(overview.total_reels ?? 0) },
      { campus: 'Groups', count: totalGroups },
    ];
  }, [overview, totalGroups]);

  const maxBar = Math.max(...campusBars.map((b) => Number(b.count || 0)), 1);

  return (
    <div className="dash-stack">
      {/* Top 4 KPI cards matching obsidian screenshot style */}
      <div className="kpi-grid-obs">
        <button type="button" className="obs-card kpi-obs" onClick={() => onNavigateTab('users')}>
          <div className="kpi-obs-top">
            <span className="kpi-obs-label">Total Users</span>
            <span className={`delta-pill ${userDelta.up ? 'is-up' : 'is-down'}`}>
              {userDelta.up ? <ArrowUp size={10} weight="bold" /> : <ArrowDown size={10} weight="bold" />}
              {userDelta.pct}
            </span>
          </div>
          <div className="kpi-obs-row">
            <span className="kpi-obs-value">{totalUsers.toLocaleString()}</span>
            <span className="kpi-obs-meta">
              <strong className="tone-emerald">+{overview.users_last_7d ?? 0}</strong> vs last week
            </span>
          </div>
        </button>

        <button type="button" className="obs-card kpi-obs" onClick={() => onNavigateTab('waitlist')}>
          <div className="kpi-obs-top">
            <span className="kpi-obs-label">Waitlist Reserved</span>
            <span className={`delta-pill ${waitlistDelta.up ? 'is-up' : 'is-down'}`}>
              {waitlistDelta.up ? <ArrowUp size={10} weight="bold" /> : <ArrowDown size={10} weight="bold" />}
              {waitlistDelta.pct}
            </span>
          </div>
          <div className="kpi-obs-row">
            <span className="kpi-obs-value">{waitlistReserved.toLocaleString()}</span>
            <span className="kpi-obs-meta">
              <strong className="tone-emerald">+{overview.waitlist_last_7d ?? 0}</strong> this week
            </span>
          </div>
        </button>

        <button type="button" className="obs-card kpi-obs" onClick={() => onNavigateTab('posts')}>
          <div className="kpi-obs-top">
            <span className="kpi-obs-label">Live Posts</span>
            <span className={`delta-pill ${postDelta.up ? 'is-up' : 'is-down'}`}>
              {postDelta.up ? <ArrowUp size={10} weight="bold" /> : <ArrowDown size={10} weight="bold" />}
              {postDelta.pct}
            </span>
          </div>
          <div className="kpi-obs-row">
            <span className="kpi-obs-value">{totalPosts.toLocaleString()}</span>
            <span className="kpi-obs-meta">
              <strong className="tone-emerald">+{overview.posts_last_7d ?? 0}</strong> vs last week
            </span>
          </div>
        </button>

        <button type="button" className="obs-card kpi-obs" onClick={() => onNavigateTab('blog')}>
          <div className="kpi-obs-top">
            <span className="kpi-obs-label">
              Website Blog <Info size={12} style={{ verticalAlign: -1, opacity: 0.55 }} />
            </span>
            <span className="delta-pill is-brand">{draftBlogs} drafts</span>
          </div>
          <div className="kpi-obs-row">
            <span className="kpi-obs-value">{publishedBlogs}</span>
            <span className="kpi-obs-meta">
              <strong className="tone-brand">{overview.verified_users ?? 0}</strong> verified users
            </span>
          </div>
        </button>
      </div>

      {/* Main full-width interactive area chart card */}
      <div className="obs-card chart-card">
        <div className="chart-head">
          <div>
            <div className="chart-eyebrow">
              {chartMetric === 'users'
                ? 'Users over time'
                : chartMetric === 'waitlist'
                  ? 'Waitlist reservations over time'
                  : 'Posts published over time'}
              <Info size={13} style={{ opacity: 0.45 }} />
            </div>
            <div className="chart-headline">{metricHeadline}</div>
          </div>

          <div className="chart-controls">
            <span className={`delta-pill ${activeDelta.up ? 'is-up' : 'is-down'}`}>
              {activeDelta.up ? <ArrowUp size={10} weight="bold" /> : <ArrowDown size={10} weight="bold" />}
              {activeDelta.pct} vs prev 7d
            </span>
            <div className="seg-group">
              {(['users', 'waitlist', 'posts'] as const).map((m) => (
                <button
                  key={m}
                  type="button"
                  onClick={() => setChartMetric(m)}
                  className={`seg-btn ${chartMetric === m ? 'is-active' : ''}`}
                >
                  {m === 'users' ? 'Users' : m === 'waitlist' ? 'Waitlist' : 'Posts'}
                </button>
              ))}
            </div>
            <KruzSelect
              compact
              value={chartRange}
              onChange={(v) => setChartRange(v as '7' | '14' | '30')}
              ariaLabel="Timeframe"
              options={[
                { value: '7', label: 'Last 7 days' },
                { value: '14', label: 'Last 14 days' },
                { value: '30', label: 'Last 30 days' },
              ]}
            />
          </div>
        </div>

        <div className="chart-stage">
          <svg
            viewBox={`0 0 ${W} ${H}`}
            className="chart-svg"
            onMouseLeave={() => setHoverIdx(null)}
          >
            <defs>
              <linearGradient id="kruzAreaGrad" x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stopColor={chartMetric === 'waitlist' ? '#FF4F04' : '#ffffff'} stopOpacity="0.22" />
                <stop offset="100%" stopColor={chartMetric === 'waitlist' ? '#FF4F04' : '#ffffff'} stopOpacity="0.01" />
              </linearGradient>
            </defs>

            {/* Horizontal grid lines & Y axis labels */}
            {[0, 0.25, 0.5, 0.75, 1].map((t) => {
              const y = PAD_T + plotH * (1 - t);
              const val = Math.round(niceMax * t);
              return (
                <g key={t}>
                  <line
                    x1={PAD_L}
                    x2={W - PAD_R}
                    y1={y}
                    y2={y}
                    stroke="rgba(255,255,255,0.06)"
                    strokeWidth="1"
                  />
                  <text
                    x={PAD_L - 8}
                    y={y + 4}
                    textAnchor="end"
                    fill="#71717a"
                    fontSize="10.5"
                    fontFamily="Inter, sans-serif"
                  >
                    {val}
                  </text>
                </g>
              );
            })}

            {areaPath && <path d={areaPath} fill="url(#kruzAreaGrad)" />}
            {linePath && (
              <path
                d={linePath}
                fill="none"
                stroke={chartMetric === 'waitlist' ? '#FF4F04' : '#e4e4e7'}
                strokeWidth="2"
                strokeLinejoin="round"
                strokeLinecap="round"
              />
            )}

            {/* Vertical crosshair on selected point */}
            {activePoint && (
              <g>
                <line
                  x1={activePoint.x}
                  x2={activePoint.x}
                  y1={PAD_T}
                  y2={PAD_T + plotH}
                  stroke="rgba(255,255,255,0.55)"
                  strokeWidth="1"
                />
                <circle
                  cx={activePoint.x}
                  cy={activePoint.y}
                  r="5.5"
                  fill="#09090b"
                  stroke="#fff"
                  strokeWidth="2"
                />
              </g>
            )}

            {/* Invisible hover hit bands */}
            {points.map((p, i) => (
              <rect
                key={p.date}
                x={Math.max(PAD_L, p.x - stepX / 2)}
                y={PAD_T}
                width={Math.max(12, stepX)}
                height={plotH}
                fill="transparent"
                onMouseEnter={() => setHoverIdx(i)}
                onClick={() => setHoverIdx(i)}
                style={{ cursor: 'crosshair' }}
              />
            ))}
          </svg>

          {/* Floating tooltip styled like reference screenshot */}
          {activePoint && (
            <div
              className="chart-tooltip"
              style={{
                left: `${Math.min(78, Math.max(12, (activePoint.x / W) * 100))}%`,
              }}
            >
              <div className="chart-tooltip-date">{shortDateLabel(activePoint.label)}</div>
              <div className="chart-tooltip-row">
                <span
                  className="chart-tooltip-dot"
                  style={{ background: chartMetric === 'waitlist' ? '#FF4F04' : '#fff' }}
                />
                <span className="chart-tooltip-name">
                  {chartMetric === 'users' ? 'New Users' : chartMetric === 'waitlist' ? 'Waitlist' : 'Posts'}
                </span>
                <strong className="chart-tooltip-val">{activePoint.v}</strong>
              </div>
            </div>
          )}

          {/* X-axis ticks with white active pill */}
          <div className="chart-xaxis">
            {xTickIndices.map((idx) => {
              const p = points[idx];
              if (!p) return null;
              const isAct = idx === selectedIdx;
              return (
                <button
                  key={p.date}
                  type="button"
                  onClick={() => setHoverIdx(idx)}
                  className={`chart-tick ${isAct ? 'is-active' : ''}`}
                >
                  {p.label}
                </button>
              );
            })}
          </div>
        </div>
      </div>

      {/* Lower 2-column grid matching screenshot */}
      <div className="lower-grid">
        {/* Left: Platform Management with underlined tabs */}
        <div className="obs-card mgmt-card">
          <div className="mgmt-head">
            <span className="mgmt-title">Platform Management</span>
            <KruzActionMenu
              ariaLabel="Management shortcuts"
              items={[
                { label: 'Review Verifications', onClick: () => onNavigateTab('requests') },
                { label: 'Open Appeals Queue', onClick: () => onNavigateTab('appeals') },
                { label: 'Manage Waitlist', onClick: () => onNavigateTab('waitlist') },
                { label: 'Open Website Blog CMS', onClick: () => onNavigateTab('blog') },
                { label: 'Careers & Job Applications', onClick: () => onNavigateTab('jobs') },
              ]}
            />
          </div>

          <div className="underline-tabs">
            {([
              ['moderation', 'Moderation'],
              ['content', 'Content'],
              ['tiers', 'Tiers'],
            ] as const).map(([key, label]) => (
              <button
                key={key}
                type="button"
                onClick={() => setMgmtTab(key)}
                className={`underline-tab ${mgmtTab === key ? 'is-active' : ''}`}
              >
                {label}
              </button>
            ))}
          </div>

          <div className="progress-track">
            <span className="progress-seg seg-1" style={{ width: `${Math.min(48, Math.max(12, activeRatio * 0.48))}%` }} />
            <span className="progress-seg seg-2" style={{ width: '24%' }} />
            <span className="progress-seg seg-3" style={{ width: '16%' }} />
          </div>

          {mgmtTab === 'moderation' && (
            <div className="mini-stat-grid">
              <button type="button" className="mini-stat" onClick={() => onNavigateTab('requests')}>
                <span className="mini-stat-bar" style={{ background: '#FF4F04' }} />
                <span className="mini-stat-label">Pending Verifications</span>
                <span className="mini-stat-val">{pendingVerif} <small>requests</small></span>
              </button>
              <button type="button" className="mini-stat" onClick={() => onNavigateTab('reports')}>
                <span className="mini-stat-bar" style={{ background: '#f87171' }} />
                <span className="mini-stat-label">Open Reports</span>
                <span className="mini-stat-val">{openReports} <small>open</small></span>
              </button>
              <button type="button" className="mini-stat" onClick={() => onNavigateTab('appeals')}>
                <span className="mini-stat-bar" style={{ background: '#fbbf24' }} />
                <span className="mini-stat-label">Open Appeals</span>
                <span className="mini-stat-val">{openAppeals} <small>queued</small></span>
              </button>
              <button type="button" className="mini-stat" onClick={() => onNavigateTab('users')}>
                <span className="mini-stat-bar" style={{ background: '#71717a' }} />
                <span className="mini-stat-label">Restricted / Banned</span>
                <span className="mini-stat-val">{restrictedUsers + bannedUsers} <small>accounts</small></span>
              </button>
            </div>
          )}

          {mgmtTab === 'content' && (
            <div className="mini-stat-grid">
              <button type="button" className="mini-stat" onClick={() => onNavigateTab('posts')}>
                <span className="mini-stat-bar" style={{ background: '#e4e4e7' }} />
                <span className="mini-stat-label">Pulse Posts</span>
                <span className="mini-stat-val">{overview.total_pulse_posts ?? 0} <small>live</small></span>
              </button>
              <button type="button" className="mini-stat" onClick={() => onNavigateTab('posts')}>
                <span className="mini-stat-bar" style={{ background: '#FF4F04' }} />
                <span className="mini-stat-label">Squad Threads</span>
                <span className="mini-stat-val">{overview.total_squad_threads ?? 0} <small>live</small></span>
              </button>
              <button type="button" className="mini-stat" onClick={() => onNavigateTab('posts')}>
                <span className="mini-stat-bar" style={{ background: '#34d399' }} />
                <span className="mini-stat-label">Reels</span>
                <span className="mini-stat-val">{overview.total_reels ?? 0} <small>videos</small></span>
              </button>
              <button type="button" className="mini-stat" onClick={() => onNavigateTab('communities')}>
                <span className="mini-stat-bar" style={{ background: '#818cf8' }} />
                <span className="mini-stat-label">Communities &amp; Groups</span>
                <span className="mini-stat-val">{totalCommunities + totalGroups} <small>active</small></span>
              </button>
            </div>
          )}

          {mgmtTab === 'tiers' && (
            <div className="mini-stat-grid">
              {(Array.isArray(overview.tier_breakdown) && overview.tier_breakdown.length > 0
                ? overview.tier_breakdown.slice(0, 4)
                : [{ tier: 'free', count: totalUsers }]
              ).map((tb) => (
                <button key={tb.tier} type="button" className="mini-stat" onClick={() => onNavigateTab('users')}>
                  <span
                    className="mini-stat-bar"
                    style={{ background: tb.tier === 'free' ? '#71717a' : '#FF4F04' }}
                  />
                  <span className="mini-stat-label" style={{ textTransform: 'capitalize' }}>
                    {tb.tier.replace(/_/g, ' ')}
                  </span>
                  <span className="mini-stat-val">{tb.count} <small>users</small></span>
                </button>
              ))}
            </div>
          )}
        </div>

        {/* Right: Campus Distribution grouped bar chart */}
        <div className="obs-card mgmt-card">
          <div className="mgmt-head">
            <span className="mgmt-title">Account Health &amp; Campuses</span>
            <KruzActionMenu
              ariaLabel="Campus chart options"
              items={[
                { label: 'View Users List', onClick: () => onNavigateTab('users') },
                { label: 'Verify Ledger Chain', onClick: onRunLedgerCheck },
              ]}
            />
          </div>

          <div className="bar-headline-row">
            <span className="bar-big">{activeRatio}%</span>
            <span className="kpi-obs-meta">
              <strong className="tone-emerald">Active</strong> accounts in good standing
            </span>
          </div>

          <div className="bar-legend">
            <span><i style={{ background: '#f4f4f5' }} />Members</span>
            <span><i style={{ background: '#FF4F04' }} />Active Share</span>
            <span><i style={{ background: '#52525b' }} />Reserve</span>
          </div>

          <div className="bar-chart">
            {campusBars.map((item) => {
              const h1 = Math.max(10, Math.round((Number(item.count || 0) / maxBar) * 100));
              const h2 = Math.max(8, Math.round(h1 * 0.72));
              const h3 = Math.max(6, Math.round(h1 * 0.44));
              return (
                <div key={item.campus} className="bar-col" title={`${item.campus}: ${item.count}`}>
                  <div className="bar-pair">
                    <span className="bar bar-light" style={{ height: `${h1}%` }} />
                    <span className="bar bar-brand" style={{ height: `${h2}%` }} />
                    <span className="bar bar-dim" style={{ height: `${h3}%` }} />
                  </div>
                  <span className="bar-label">{String(item.campus).slice(0, 6)}</span>
                </div>
              );
            })}
          </div>
        </div>
      </div>

      {/* Ledger audit compact strip */}
      <div className="obs-card ledger-strip">
        <div className="ledger-left">
          <div className="ledger-icon">
            <ShieldCheck size={19} weight="fill" color="#FF4F04" />
          </div>
          <div>
            <div className="ledger-title">Cryptographic Post Market Ledger</div>
            <div className="ledger-sub">
              Market Volume: <strong>{Number(overview.market_volume_kz ?? 0).toFixed(2)} KZ</strong> · Total KZ Supply: <strong>{Number(overview.total_kz_supply ?? 0).toFixed(2)}</strong>
            </div>
            {chainResult && (
              <div style={{ marginTop: 6, display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
                <span className={chainResult.valid ? 'pill pill-green' : 'pill pill-red'}>
                  {chainResult.valid ? 'CHAIN VALID' : `BROKEN AT SEQ ${chainResult.broken_at_seq}`}
                </span>
                <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
                  Checked {chainResult.checked} entries · Head <code>{String(chainResult.head_hash || 'GENESIS').slice(0, 12)}</code>
                </span>
              </div>
            )}
          </div>
        </div>
        <button type="button" className="btn btn-primary btn-sm" onClick={onRunLedgerCheck}>
          Verify SHA-256 Chain
        </button>
      </div>
    </div>
  );
}
