import { useEffect, useState } from 'react';
import {
  Article,
  ArrowsClockwise,
  Bank,
  Briefcase,
  Check,
  ClockCounterClockwise,
  Flag,
  GearSix,
  Globe,
  List,
  MagnifyingGlass,
  Megaphone,
  NotePencil,
  SealCheck,
  ShieldCheck,
  SidebarSimple,
  SignOut,
  SquaresFour,
  Trash,
  UserPlus,
  Users,
  UsersThree,
  X,
} from '@phosphor-icons/react';
import { adminCheckSession, adminFetch, adminLogin, adminLogout, KRUZ_API_URL } from './adminApi';
import { KruzSelect } from './components/KruzDropdown';
import { DashboardView } from './components/DashboardView';
import type { OverviewData } from './components/DashboardView';
import { WaitlistView } from './components/WaitlistView';
import type { WaitlistRow } from './components/WaitlistView';
import { BlogEditorView } from './components/BlogEditorView';
import type { BlogPostRow } from './components/BlogEditorView';
import { JobsView } from './components/JobsView';
import { SquareView } from './components/SquareView';

type Tab = 'overview' | 'users' | 'waitlist' | 'blog' | 'jobs' | 'square' | 'requests' | 'monetization' | 'appeals' | 'reports' | 'posts' | 'communities' | 'settings' | 'audit';

function KruzTriangleLogo({ size = 24 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 32 32" fill="none" aria-hidden="true">
      <path
        d="M14.2 3.6c.8-1.5 2.8-1.5 3.6 0l11.6 21.8c.7 1.3-.2 2.9-1.8 2.9H4.4c-1.6 0-2.5-1.6-1.8-2.9L14.2 3.6Z"
        fill="#FF4F04"
      />
      <ellipse cx="13.2" cy="18.2" rx="1.6" ry="2.7" transform="rotate(-14 13.2 18.2)" fill="#09090B" />
      <ellipse cx="18.8" cy="18.2" rx="1.6" ry="2.7" transform="rotate(-14 18.8 18.2)" fill="#09090B" />
    </svg>
  );
}

const TIERS = [
  'free',
  'premium',
  'premium_pro',
  'org_starter',
  'org_growth',
  'org_scale',
  'org_custom',
  'gov_school',
];

function tierPillClass(tier: string): string {
  if (tier === 'gov_school') return 'pill pill-gov';
  if (tier.startsWith('org_') || tier.startsWith('premium')) return 'pill pill-orange';
  return 'pill pill-muted';
}

export function AdminApp() {
  const [authReady, setAuthReady] = useState(false);
  const [adminEmail, setAdminEmail] = useState<string | null>(null);
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [authError, setAuthError] = useState('');
  const [authBusy, setAuthBusy] = useState(false);

  const [tab, setTab] = useState<Tab>('overview');
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [cmdOpen, setCmdOpen] = useState(false);
  const [cmdQuery, setCmdQuery] = useState('');
  const [toast, setToast] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const [waitlistRows, setWaitlistRows] = useState<WaitlistRow[]>([]);
  const [waitlistStatus, setWaitlistStatus] = useState('all');
  const [waitlistQuery, setWaitlistQuery] = useState('');
  const [blogPosts, setBlogPosts] = useState<BlogPostRow[]>([]);

  const [overview, setOverview] = useState<OverviewData>({});
  const [chainResult, setChainResult] = useState<any>(null);
  const [requests, setRequests] = useState<any[]>([]);
  const [reqFilter, setReqFilter] = useState<'pending' | 'approved' | 'rejected' | 'all'>('pending');

  const [users, setUsers] = useState<any[]>([]);
  const [userQuery, setUserQuery] = useState('');
  const [editingUser, setEditingUser] = useState<any | null>(null);
  const [editTier, setEditTier] = useState('free');
  const [editAffil, setEditAffil] = useState('');
  const [editClearAffil, setEditClearAffil] = useState(false);
  const [editBan, setEditBan] = useState(false);
  const [editBanReason, setEditBanReason] = useState('');
  const [editStatus, setEditStatus] = useState<'active' | 'restricted' | 'suspended'>('active');
  const [editRestDays, setEditRestDays] = useState<'1' | '3' | '7' | '14' | 'indefinite'>('3');
  const [editRestReason, setEditRestReason] = useState('');
  const [editRestFeatures, setEditRestFeatures] = useState<string[]>(['posting']);
  const [editKzDelta, setEditKzDelta] = useState('0');
  const [appeals, setAppeals] = useState<any[]>([]);
  const [appealFilter, setAppealFilter] = useState<'pending' | 'under_review' | 'approved' | 'rejected' | 'all'>('pending');
  const [appealNotes, setAppealNotes] = useState<Record<string, string>>({});

  const [reports, setReports] = useState<any[]>([]);
  const [reportFilter, setReportFilter] = useState<'open' | 'resolved' | 'dismissed' | 'all'>('open');

  const [posts, setPosts] = useState<any[]>([]);
  const [postKind, setPostKind] = useState<'all' | 'pulse' | 'squad' | 'reel'>('all');
  const [postQuery, setPostQuery] = useState('');

  const [comms, setComms] = useState<{ communities: any[]; groups: any[] }>({ communities: [], groups: [] });

  const [settings, setSettings] = useState({
    maintenance_mode: false,
    signups_enabled: true,
    post_market_enabled: true,
    vibematch_enabled: true,
    announcement_banner: '',
  });
  const [bcTitle, setBcTitle] = useState('');
  const [bcBody, setBcBody] = useState('');
  const [bcCampus, setBcCampus] = useState('ALL');

  const [auditLogs, setAuditLogs] = useState<any[]>([]);

  // Monetization & Paystack state
  const [payList, setPayList] = useState<any[]>([]);
  const [payoutList, setPayoutList] = useState<any[]>([]);
  const [p2pList, setP2pList] = useState<any[]>([]);
  const [subList, setSubList] = useState<any[]>([]);
  const [payoutFilter, setPayoutFilter] = useState<'pending_review' | 'processing' | 'success' | 'rejected' | 'failed' | 'all'>('pending_review');
  const [mConfig, setMConfig] = useState<any | null>(null);
  const [cyclePreview, setCyclePreview] = useState<any | null>(null);
  const [cycleDays, setCycleDays] = useState('14');
  const [cycleLabel, setCycleLabel] = useState('');
  const [cycleBusy, setCycleBusy] = useState(false);

  const showToast = (msg: string) => {
    setToast(msg);
    window.setTimeout(() => setToast((cur) => (cur === msg ? null : cur)), 3200);
  };

  useEffect(() => {
    void adminCheckSession().then((verifiedEmail) => {
      setAdminEmail(verifiedEmail);
      setAuthReady(true);
    });
  }, []);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setCmdOpen((v) => !v);
        setCmdQuery('');
      } else if (e.key === 'Escape') {
        setCmdOpen(false);
        setMobileMenuOpen(false);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setAuthBusy(true);
    setAuthError('');
    const res = await adminLogin(email, password);
    if (!res.ok) {
      setAuthError(res.error);
      setAuthBusy(false);
      return;
    }
    setAdminEmail(res.session.email);
    setPassword('');
    setAuthBusy(false);
  };

  const handleSignOut = () => {
    adminLogout();
    setAdminEmail(null);
  };

  const applySettingsRow = (sRow: any) => {
    if (!sRow) return;
    setSettings({
      maintenance_mode: Boolean(sRow.maintenance_mode),
      signups_enabled: sRow.signups_enabled !== false,
      post_market_enabled: sRow.post_market_enabled !== false,
      vibematch_enabled: sRow.vibematch_enabled !== false,
      announcement_banner: sRow.announcement_banner || '',
    });
  };

  const loadTab = async (target: Tab = tab) => {
    if (!adminEmail) return;
    setLoading(true);
    if (target === 'overview') {
      const res = await adminFetch('/v1/admin/overview');
      if (res.ok) {
        setOverview(res.data?.overview || {});
        applySettingsRow(res.data?.settings);
      } else {
        showToast(res.error);
      }
    } else if (target === 'requests') {
      const res = await adminFetch(`/v1/admin/requests?status=${encodeURIComponent(reqFilter)}`);
      if (res.ok) setRequests(Array.isArray(res.data?.data) ? res.data.data : []);
      else showToast(res.error);
    } else if (target === 'users') {
      const res = await adminFetch(`/v1/admin/users?q=${encodeURIComponent(userQuery.trim())}&limit=80`);
      if (res.ok) setUsers(Array.isArray(res.data?.data) ? res.data.data : []);
      else showToast(res.error);
    } else if (target === 'appeals') {
      const res = await adminFetch(`/v1/admin/appeals?status=${encodeURIComponent(appealFilter)}`);
      if (res.ok) setAppeals(Array.isArray(res.data?.data) ? res.data.data : []);
      else showToast(res.error);
    } else if (target === 'reports') {
      const res = await adminFetch(`/v1/admin/reports?status=${encodeURIComponent(reportFilter)}`);
      if (res.ok) setReports(Array.isArray(res.data?.data) ? res.data.data : []);
      else showToast(res.error);
    } else if (target === 'posts') {
      const res = await adminFetch(`/v1/admin/posts?kind=${encodeURIComponent(postKind)}&q=${encodeURIComponent(postQuery.trim())}&limit=80`);
      if (res.ok) setPosts(Array.isArray(res.data?.data) ? res.data.data : []);
      else showToast(res.error);
    } else if (target === 'communities') {
      const res = await adminFetch('/v1/admin/communities');
      if (res.ok && res.data?.data && typeof res.data.data === 'object') {
        const d: any = res.data.data;
        setComms({
          communities: Array.isArray(d.communities) ? d.communities : [],
          groups: Array.isArray(d.groups) ? d.groups : [],
        });
      } else if (!res.ok) {
        showToast(res.error);
      }
    } else if (target === 'settings') {
      const res = await adminFetch('/v1/admin/overview');
      if (res.ok) applySettingsRow(res.data?.settings);
      else showToast(res.error);
    } else if (target === 'audit') {
      const res = await adminFetch('/v1/admin/audit?limit=100');
      if (res.ok) setAuditLogs(Array.isArray(res.data?.data) ? res.data.data : []);
      else showToast(res.error);
    } else if (target === 'waitlist') {
      const res = await adminFetch(`/v1/admin/waitlist?status=${encodeURIComponent(waitlistStatus)}&q=${encodeURIComponent(waitlistQuery.trim())}&limit=250`);
      if (res.ok) setWaitlistRows(Array.isArray(res.data?.data) ? res.data.data : []);
      else showToast(res.error);
    } else if (target === 'blog') {
      const res = await adminFetch('/v1/admin/blog?limit=150');
      if (res.ok) setBlogPosts(Array.isArray(res.data?.data) ? res.data.data : []);
      else showToast(res.error);
    } else if (target === 'monetization') {
      const [paysRes, outsRes, cfgRes, p2pRes, subRes] = await Promise.all([
        adminFetch('/v1/admin/payments?limit=80'),
        adminFetch(`/v1/admin/payouts?status=${encodeURIComponent(payoutFilter)}&limit=80`),
        adminFetch('/v1/admin/monetization/config'),
        adminFetch('/v1/admin/p2p-transfers?limit=60'),
        adminFetch('/v1/admin/creator-subscriptions?limit=60'),
      ]);
      if (paysRes.ok) setPayList(Array.isArray(paysRes.data?.data) ? paysRes.data.data : []);
      if (outsRes.ok) setPayoutList(Array.isArray(outsRes.data?.data) ? outsRes.data.data : []);
      if (cfgRes.ok && cfgRes.data?.config) setMConfig(cfgRes.data.config);
      if (p2pRes.ok) setP2pList(Array.isArray(p2pRes.data?.data) ? p2pRes.data.data : []);
      if (subRes.ok) setSubList(Array.isArray(subRes.data?.data) ? subRes.data.data : []);
    }
    setLoading(false);
  };

  useEffect(() => {
    if (adminEmail) void loadTab(tab);
  }, [adminEmail, tab, reqFilter, appealFilter, reportFilter, postKind, payoutFilter, waitlistStatus]);

  useEffect(() => {
    if (adminEmail && tab !== 'overview') {
      void adminFetch('/v1/admin/overview').then((res) => {
        if (res.ok) setOverview(res.data?.overview || {});
      });
    }
  }, [adminEmail]);

  const runLedgerCheck = async () => {
    const res = await adminFetch('/v1/admin/ledger-verify');
    if (!res.ok) { showToast(res.error); return; }
    const result = res.data?.data;
    setChainResult(result);
    showToast(result?.valid ? 'SHA-256 ledger chain verified valid' : 'Ledger integrity alert!');
  };

  const reviewRequest = async (id: string, decision: 'approved' | 'rejected') => {
    const note = window.prompt(decision === 'approved' ? 'Optional approval note:' : 'Reason for rejection:') || '';
    const res = await adminFetch('/v1/admin/requests/review', {
      method: 'POST',
      body: JSON.stringify({ requestId: id, decision, adminNote: note }),
    });
    if (!res.ok) { showToast(res.error); return; }
    showToast(`Request ${decision}`);
    void loadTab('requests');
    void loadTab('overview');
  };

  const openEditUser = (u: any) => {
    setEditingUser(u);
    setEditTier(u.account_tier || 'free');
    setEditAffil(u.affiliated_org || '');
    setEditClearAffil(false);
    const st: 'active' | 'restricted' | 'suspended' = u.is_banned || u.account_status === 'suspended'
      ? 'suspended'
      : u.account_status === 'restricted'
        ? 'restricted'
        : 'active';
    setEditStatus(st);
    setEditBan(st === 'suspended');
    setEditBanReason(u.ban_reason || '');
    setEditRestReason(u.restriction_reason || '');
    setEditRestFeatures(Array.isArray(u.restricted_features) && u.restricted_features.length ? u.restricted_features : ['posting']);
    setEditRestDays(u.restricted_until ? '3' : 'indefinite');
    setEditKzDelta('0');
  };

  const saveEditUser = async () => {
    if (!editingUser) return;
    const restrictedUntil = editStatus === 'restricted' && editRestDays !== 'indefinite'
      ? new Date(Date.now() + Number(editRestDays) * 86_400_000).toISOString()
      : null;
    const res = await adminFetch('/v1/admin/users', {
      method: 'PATCH',
      body: JSON.stringify({
        userId: editingUser.id,
        accountTier: editTier,
        affiliatedOrg: editClearAffil ? null : (editAffil.trim() || null),
        clearAffiliation: editClearAffil,
        accountStatus: editStatus,
        isBanned: editStatus === 'suspended',
        banReason: editStatus === 'suspended' ? editBanReason.trim() : '',
        restrictedUntil,
        restrictionReason: editStatus === 'restricted' ? editRestReason.trim() : '',
        restrictedFeatures: editStatus === 'restricted' ? editRestFeatures : [],
        kzDelta: Number(editKzDelta) || 0,
      }),
    });
    if (!res.ok) { showToast(res.error); return; }
    setEditingUser(null);
    showToast(`Updated @${editingUser.handle}`);
    void loadTab('users');
  };

  const reviewAppeal = async (id: string, decision: 'approved' | 'rejected') => {
    const note = (appealNotes[id] || '').trim();
    const res = await adminFetch('/v1/admin/appeals/review', {
      method: 'POST',
      body: JSON.stringify({ appealId: id, decision, reviewerNote: note }),
    });
    if (!res.ok) { showToast(res.error); return; }
    showToast(decision === 'approved' ? 'Appeal approved & account restored' : 'Appeal rejected');
    void loadTab('appeals');
  };

  const resolveReport = async (id: string, status: 'resolved' | 'dismissed', deletePostFlag: boolean) => {
    const res = await adminFetch('/v1/admin/reports/resolve', {
      method: 'POST',
      body: JSON.stringify({ reportId: id, status, deletePost: deletePostFlag }),
    });
    if (!res.ok) { showToast(res.error); return; }
    showToast(deletePostFlag ? 'Post deleted & report resolved' : `Report ${status}`);
    void loadTab('reports');
  };

  const deletePost = async (id: string) => {
    if (!window.confirm('Delete this post permanently?')) return;
    const res = await adminFetch(`/v1/admin/posts?id=${encodeURIComponent(id)}`, { method: 'DELETE' });
    if (!res.ok) { showToast(res.error); return; }
    showToast('Post deleted');
    void loadTab('posts');
  };

  const deleteCommunity = async (slug: string) => {
    if (!window.confirm(`Delete community ${slug}?`)) return;
    const res = await adminFetch(`/v1/admin/communities?slug=${encodeURIComponent(slug)}`, { method: 'DELETE' });
    if (!res.ok) { showToast(res.error); return; }
    showToast(`Deleted ${slug}`);
    void loadTab('communities');
  };

  const deleteGroup = async (id: string, title: string) => {
    if (!window.confirm(`Delete group "${title}"?`)) return;
    const res = await adminFetch(`/v1/admin/groups?id=${encodeURIComponent(id)}`, { method: 'DELETE' });
    if (!res.ok) { showToast(res.error); return; }
    showToast('Group deleted');
    void loadTab('communities');
  };

  const saveSettings = async () => {
    const res = await adminFetch('/v1/admin/settings', {
      method: 'PATCH',
      body: JSON.stringify({
        maintenance_mode: settings.maintenance_mode,
        signups_enabled: settings.signups_enabled,
        post_market_enabled: settings.post_market_enabled,
        vibematch_enabled: settings.vibematch_enabled,
        announcement_banner: settings.announcement_banner.trim(),
      }),
    });
    if (!res.ok) { showToast(res.error); return; }
    showToast('Settings saved');
  };

  const sendBroadcast = async () => {
    if (!bcTitle.trim() || !bcBody.trim()) {
      showToast('Enter a title and message');
      return;
    }
    const res = await adminFetch('/v1/admin/broadcast', {
      method: 'POST',
      body: JSON.stringify({
        title: bcTitle.trim(),
        body: bcBody.trim(),
        campus: bcCampus.trim().toUpperCase() || 'ALL',
      }),
    });
    if (!res.ok) { showToast(res.error); return; }
    setBcTitle('');
    setBcBody('');
    showToast('Broadcast notification sent');
  };

  const formatNgnAdmin = (kobo: number) =>
    `₦${((Number(kobo) || 0) / 100).toLocaleString('en-NG', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;

  const decidePayout = async (id: string, decision: 'approve' | 'reject') => {
    const reason = decision === 'reject' ? (window.prompt('Reason for rejecting & refunding payout:') || 'Rejected by admin') : '';
    if (decision === 'approve' && !window.confirm('Approve and dispatch Paystack bank transfer?')) return;
    const res = await adminFetch('/v1/admin/payouts/decide', {
      method: 'POST',
      body: JSON.stringify({ requestId: id, decision, reason }),
    });
    if (!res.ok) { showToast(res.error); return; }
    showToast(decision === 'approve' ? 'Paystack transfer dispatched' : 'Payout rejected & refunded');
    void loadTab('monetization');
  };

  const saveMonetizationConfig = async () => {
    if (!mConfig) return;
    const res = await adminFetch('/v1/admin/monetization/config', {
      method: 'PATCH',
      body: JSON.stringify(mConfig),
    });
    if (!res.ok) { showToast(res.error); return; }
    showToast('Monetization config saved');
    void loadTab('monetization');
  };

  const previewCycle = async () => {
    setCycleBusy(true);
    const res = await adminFetch(`/v1/admin/monetization/cycle-preview?days=${encodeURIComponent(cycleDays || '14')}`);
    setCycleBusy(false);
    if (!res.ok) { showToast(res.error); return; }
    setCyclePreview(res.data?.data || res.data);
  };

  const finalizeCycle = async () => {
    if (!cyclePreview) { showToast('Run preview first'); return; }
    if (!window.confirm(`Finalize cycle and credit ${formatNgnAdmin(cyclePreview.distributed_kobo || 0)} across creators?`)) return;
    setCycleBusy(true);
    const res = await adminFetch('/v1/admin/monetization/cycle-finalize', {
      method: 'POST',
      body: JSON.stringify({
        label: cycleLabel.trim() || `Cycle ${new Date().toISOString().slice(0, 10)}`,
        days: Number(cycleDays) || 14,
      }),
    });
    setCycleBusy(false);
    if (!res.ok) { showToast(res.error); return; }
    setCyclePreview(null);
    setCycleLabel('');
    showToast('Reward cycle finalized');
    void loadTab('monetization');
  };

  if (!authReady) {
    return (
      <div className="auth-shell">
        <span style={{ color: 'var(--ink-muted)', fontSize: 13.5 }}>Checking admin session...</span>
      </div>
    );
  }

  if (!adminEmail) {
    return (
      <div className="auth-shell">
        <form className="auth-card" onSubmit={handleLogin}>
          <div className="brand-mark">
            <KruzTriangleLogo size={26} />
            <span>Kruz Admin</span>
          </div>
          <p style={{ fontSize: 13, color: 'var(--ink-muted)', lineHeight: 1.5 }}>
            Restricted operations console connected via Railway API. Access is enforced server-side for authorized operators only.
          </p>
          <div className="field">
            <label>Admin email</label>
            <input className="input" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} placeholder="admin@domain.com" />
          </div>
          <div className="field">
            <label>Password</label>
            <input className="input" type="password" required value={password} onChange={(e) => setPassword(e.target.value)} placeholder="Enter password" />
          </div>
          {authError && (
            <div style={{ fontSize: 12.5, color: 'var(--crimson)', background: 'var(--crimson-soft)', padding: '9px 12px', borderRadius: 10 }}>
              {authError}
            </div>
          )}
          <button className="btn btn-primary" type="submit" disabled={authBusy}>
            {authBusy ? 'Verifying...' : 'Sign in to Admin'}
          </button>
        </form>
      </div>
    );
  }

  const navGroups: { title: string; items: { id: Tab; label: string; icon: any; badge?: number }[] }[] = [
    {
      title: 'Platform',
      items: [
        { id: 'overview', label: 'Dashboard', icon: SquaresFour },
        { id: 'users', label: 'Users & Badges', icon: Users },
        { id: 'waitlist', label: 'Waitlist', icon: UserPlus, badge: Number(overview.waitlist_reserved || 0) },
        { id: 'blog', label: 'Website Blog', icon: NotePencil, badge: Number(overview.draft_blogs || 0) },
        { id: 'jobs', label: 'Careers & Jobs', icon: Briefcase, badge: Number(overview.job_applications_new || 0) },
        { id: 'requests', label: 'Verification', icon: SealCheck, badge: Number(overview.pending_verifications ?? overview.pending_requests ?? 0) },
        { id: 'monetization', label: 'Monetization', icon: Bank },
        { id: 'communities', label: 'Squads & Groups', icon: UsersThree },
        { id: 'square', label: 'The Square', icon: Globe },
      ],
    },
    {
      title: 'Moderation',
      items: [
        { id: 'appeals', label: 'Appeals', icon: ShieldCheck, badge: Number(overview.open_appeals ?? appeals.filter((a) => a.status === 'pending').length) },
        { id: 'reports', label: 'Reports', icon: Flag, badge: Number(overview.open_reports || 0) },
        { id: 'posts', label: 'Posts', icon: Article },
      ],
    },
    {
      title: 'System',
      items: [
        { id: 'settings', label: 'Settings & Alerts', icon: GearSix },
        { id: 'audit', label: 'Audit Log', icon: ClockCounterClockwise },
      ],
    },
  ];
  const navItems = navGroups.flatMap((g) => g.items);

  const apiHost = KRUZ_API_URL.replace(/^https?:\/\//, '');
  const selectTab = (next: Tab) => {
    setTab(next);
    setMobileMenuOpen(false);
  };

  return (
    <div className={`layout ${sidebarCollapsed ? 'is-collapsed' : ''}`}>
      {/* Mobile sticky top bar */}
      <div className="mobile-topbar">
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <button type="button" className="mobile-menu-btn" aria-label="Open menu" onClick={() => setMobileMenuOpen(true)}>
            <List size={18} weight="bold" />
          </button>
          <div className="brand-mark" style={{ fontSize: 15 }}>
            <KruzTriangleLogo size={20} />
            <span>Kruz Admin</span>
          </div>
        </div>
        <button type="button" className="mobile-menu-btn" aria-label="Quick search" onClick={() => { setCmdOpen(true); setCmdQuery(''); }}>
          <MagnifyingGlass size={16} />
        </button>
      </div>

      {mobileMenuOpen && <div className="sidebar-scrim" onClick={() => setMobileMenuOpen(false)} />}

      <aside className={`sidebar ${mobileMenuOpen ? 'is-mobile-open' : ''}`}>
        <div className="sidebar-top">
          <div className="brand-mark">
            <KruzTriangleLogo size={24} />
            <span className="sidebar-collapse-hide">Kruz</span>
          </div>
          <button
            type="button"
            className="sidebar-collapse-btn"
            aria-label={sidebarCollapsed ? 'Expand sidebar' : 'Collapse sidebar'}
            onClick={() => {
              if (mobileMenuOpen) setMobileMenuOpen(false);
              else setSidebarCollapsed((c) => !c);
            }}
          >
            <SidebarSimple size={16} />
          </button>
        </div>

        <button type="button" className="cmd-trigger" onClick={() => { setCmdOpen(true); setCmdQuery(''); }}>
          <span className="cmd-trigger-left">
            <MagnifyingGlass size={14} />
            <span className="cmd-text">Search...</span>
          </span>
          <span className="cmd-kbd">⌘K</span>
        </button>

        <nav className="nav-scroll">
          {navGroups.map((group) => (
            <div className="nav-section" key={group.title}>
              <div className="nav-section-label">{group.title}</div>
              {group.items.map((item) => {
                const Icon = item.icon;
                return (
                  <button
                    key={item.id}
                    type="button"
                    className={`nav-item ${tab === item.id ? 'active' : ''}`}
                    title={item.label}
                    onClick={() => selectTab(item.id)}
                  >
                    <span className="nav-item-left">
                      <Icon size={16} weight={tab === item.id ? 'fill' : 'regular'} className="nav-icon" />
                      <span className="sidebar-collapse-hide">{item.label}</span>
                    </span>
                    {item.badge && item.badge > 0 ? <span className="nav-badge">{item.badge}</span> : null}
                  </button>
                );
              })}
            </div>
          ))}
        </nav>

        <div className="sidebar-whatsnew">
          <div className="whatsnew-title">
            <span className="whatsnew-dot" />
            <span>Live console</span>
          </div>
          <ul className="whatsnew-list">
            <li><button type="button" onClick={() => selectTab('waitlist')}>• Waitlist handle locks</button></li>
            <li><button type="button" onClick={() => selectTab('blog')}>• Website Blog CMS</button></li>
            <li><button type="button" onClick={() => selectTab('jobs')}>• Careers &amp; Applicants</button></li>
            <li><button type="button" onClick={() => selectTab('overview')}>• Live user telemetry</button></li>
          </ul>
        </div>

        <div className="sidebar-footer">
          <div className="sidebar-user">
            <span className="sidebar-user-email">{adminEmail}</span>
            <button type="button" className="sidebar-collapse-btn" title="Sign out" aria-label="Sign out" onClick={handleSignOut}>
              <SignOut size={15} />
            </button>
          </div>
        </div>
      </aside>

      <main className="main">
        <div className="page-head">
          <div>
            <h1 className="page-title">{navItems.find((n) => n.id === tab)?.label}</h1>
            <p className="page-sub">Connected via Railway API · {apiHost}</p>
          </div>
          <button type="button" className="btn btn-ghost btn-sm" onClick={() => void loadTab(tab)} disabled={loading}>
            <ArrowsClockwise size={14} /> {loading ? 'Refreshing...' : 'Refresh'}
          </button>
        </div>

        {tab === 'overview' && (
          <DashboardView
            overview={overview}
            chainResult={chainResult}
            onRunLedgerCheck={runLedgerCheck}
            onNavigateTab={selectTab}
          />
        )}

        {tab === 'waitlist' && (
          <WaitlistView
            rows={waitlistRows}
            statusFilter={waitlistStatus}
            query={waitlistQuery}
            onStatusFilterChange={setWaitlistStatus}
            onQueryChange={setWaitlistQuery}
            onRefresh={() => void loadTab('waitlist')}
            onToast={showToast}
          />
        )}

        {tab === 'blog' && (
          <BlogEditorView
            posts={blogPosts}
            onRefresh={() => void loadTab('blog')}
            onToast={showToast}
          />
        )}

        {tab === 'jobs' && (
          <JobsView
            onToast={showToast}
            onCountsChanged={() => {
              void adminFetch('/v1/admin/overview').then((res) => {
                if (res.ok) setOverview(res.data?.overview || {});
              });
            }}
          />
        )}

        {tab === 'square' && <SquareView onToast={showToast} />}

        {tab === 'requests' && (
          <div className="card">
            <div className="toolbar" style={{ marginBottom: 14 }}>
              {(['pending', 'approved', 'rejected', 'all'] as const).map((st) => (
                <button key={st} className={`btn btn-sm ${reqFilter === st ? 'btn-solid' : 'btn-ghost'}`} onClick={() => setReqFilter(st)}>
                  {st.toUpperCase()}
                </button>
              ))}
            </div>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Organization</th>
                    <th>Applicant</th>
                    <th>Tier</th>
                    <th>Campus</th>
                    <th>Email / Proof</th>
                    <th>Status</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {requests.length === 0 ? (
                    <tr><td colSpan={7} style={{ color: 'var(--ink-muted)', textAlign: 'center', padding: 28 }}>No {reqFilter} verification requests.</td></tr>
                  ) : requests.map((r) => (
                    <tr key={r.id}>
                      <td><strong>{r.org_name}</strong><div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{r.category}</div></td>
                      <td>@{r.handle || 'user'}</td>
                      <td><span className={tierPillClass(r.requested_tier || '')}>{String(r.requested_tier || '').replace(/_/g, ' ')}</span></td>
                      <td>{r.campus || 'ALL'}</td>
                      <td>
                        <div>{r.official_email}</div>
                        {r.proof_url && <a href={r.proof_url} target="_blank" rel="noreferrer" style={{ color: 'var(--brand)', fontSize: 11.5 }}>View proof</a>}
                      </td>
                      <td><span className={r.status === 'approved' ? 'pill pill-green' : r.status === 'rejected' ? 'pill pill-red' : 'pill pill-orange'}>{r.status}</span></td>
                      <td>
                        {r.status === 'pending' && (
                          <div style={{ display: 'flex', gap: 6 }}>
                            <button className="btn btn-emerald btn-sm" onClick={() => reviewRequest(r.id, 'approved')}><Check size={13} weight="bold" /> Approve</button>
                            <button className="btn btn-danger btn-sm" onClick={() => reviewRequest(r.id, 'rejected')}><X size={13} weight="bold" /> Reject</button>
                          </div>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {tab === 'users' && (
          <div className="card">
            <div className="toolbar" style={{ marginBottom: 14 }}>
              <input
                className="input"
                style={{ maxWidth: 320 }}
                placeholder="Search by @handle or display name..."
                value={userQuery}
                onChange={(e) => setUserQuery(e.target.value)}
                onKeyDown={(e) => { if (e.key === 'Enter') void loadTab('users'); }}
              />
              <button className="btn btn-solid btn-sm" onClick={() => void loadTab('users')}>Search</button>
            </div>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>User</th>
                    <th>Tier / Badge</th>
                    <th>Frame</th>
                    <th>Affiliated Org</th>
                    <th>KZ Balance</th>
                    <th>Status</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  {users.map((u) => (
                    <tr key={u.id}>
                      <td><strong>{u.display_name}</strong><div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>@{u.handle} · {u.campus}</div></td>
                      <td><span className={tierPillClass(u.account_tier || 'free')}>{String(u.account_tier || 'free').replace(/_/g, ' ')}</span></td>
                      <td>{u.avatar_shape}</td>
                      <td>{u.affiliated_org || <span style={{ color: 'var(--ink-muted)' }}>None</span>}</td>
                      <td style={{ fontVariantNumeric: 'tabular-nums' }}>{Number(u.kz_balance || 0).toFixed(2)}</td>
                      <td>
                        {u.is_banned || u.account_status === 'suspended' ? (
                          <span className="pill pill-red">Suspended</span>
                        ) : u.account_status === 'restricted' ? (
                          <span className="pill pill-orange">Restricted</span>
                        ) : (
                          <span className="pill pill-green">Active</span>
                        )}
                      </td>
                      <td><button className="btn btn-ghost btn-sm" onClick={() => openEditUser(u)}>Manage</button></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {tab === 'appeals' && (
          <div className="card">
            <div className="toolbar" style={{ marginBottom: 14 }}>
              {(['pending', 'under_review', 'approved', 'rejected', 'all'] as const).map((st) => (
                <button key={st} className={`btn btn-sm ${appealFilter === st ? 'btn-solid' : 'btn-ghost'}`} onClick={() => setAppealFilter(st)}>
                  {st.replace('_', ' ').toUpperCase()}
                </button>
              ))}
            </div>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Account</th>
                    <th>Type</th>
                    <th>User message</th>
                    <th>Status</th>
                    <th>Review</th>
                  </tr>
                </thead>
                <tbody>
                  {appeals.length === 0 ? (
                    <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 28 }}>No appeals in this queue.</td></tr>
                  ) : appeals.map((a) => (
                    <tr key={a.id}>
                      <td><strong>{a.display_name || a.handle}</strong><div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>@{a.handle}</div></td>
                      <td><span className={a.appeal_type === 'suspended' ? 'pill pill-red' : 'pill pill-orange'}>{a.appeal_type}</span></td>
                      <td style={{ maxWidth: 320, fontSize: 12.5 }}>
                        <div>{a.message}</div>
                        {a.reason_snapshot && <div style={{ fontSize: 11, color: 'var(--ink-muted)', marginTop: 4 }}>Original reason: {a.reason_snapshot}</div>}
                      </td>
                      <td><span className={a.status === 'approved' ? 'pill pill-green' : a.status === 'rejected' ? 'pill pill-red' : 'pill pill-orange'}>{a.status}</span></td>
                      <td style={{ minWidth: 220 }}>
                        {a.status === 'pending' || a.status === 'under_review' ? (
                          <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                            <input
                              className="input"
                              placeholder="Reviewer note (optional)"
                              value={appealNotes[a.id] || ''}
                              onChange={(e) => setAppealNotes((prev) => ({ ...prev, [a.id]: e.target.value }))}
                            />
                            <div style={{ display: 'flex', gap: 6 }}>
                              <button className="btn btn-primary btn-sm" onClick={() => void reviewAppeal(a.id, 'approved')}>
                                <Check size={13} /> Approve & Restore
                              </button>
                              <button className="btn btn-ghost btn-sm" onClick={() => void reviewAppeal(a.id, 'rejected')}>
                                <X size={13} /> Reject
                              </button>
                            </div>
                          </div>
                        ) : (
                          <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{a.reviewer_note || 'Reviewed'}</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {tab === 'reports' && (
          <div className="card">
            <div className="toolbar" style={{ marginBottom: 14 }}>
              {(['open', 'resolved', 'dismissed', 'all'] as const).map((st) => (
                <button key={st} className={`btn btn-sm ${reportFilter === st ? 'btn-solid' : 'btn-ghost'}`} onClick={() => setReportFilter(st)}>
                  {st.toUpperCase()}
                </button>
              ))}
            </div>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr><th>Reason</th><th>Target</th><th>Status</th><th>Actions</th></tr>
                </thead>
                <tbody>
                  {reports.length === 0 ? (
                    <tr><td colSpan={4} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 28 }}>No {reportFilter} reports.</td></tr>
                  ) : reports.map((r) => (
                    <tr key={r.id}>
                      <td><strong>{r.reason}</strong><div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{r.details}</div></td>
                      <td>{r.target_post_id ? `Post ${String(r.target_post_id).slice(0, 8)}` : r.target_user_id ? `User ${String(r.target_user_id).slice(0, 8)}` : 'General'}</td>
                      <td><span className="pill pill-muted">{r.status}</span></td>
                      <td>
                        {r.status === 'open' && (
                          <div style={{ display: 'flex', gap: 6 }}>
                            {r.target_post_id && <button className="btn btn-danger btn-sm" onClick={() => resolveReport(r.id, 'resolved', true)}>Delete post</button>}
                            <button className="btn btn-emerald btn-sm" onClick={() => resolveReport(r.id, 'resolved', false)}>Resolve</button>
                            <button className="btn btn-ghost btn-sm" onClick={() => resolveReport(r.id, 'dismissed', false)}>Dismiss</button>
                          </div>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {tab === 'posts' && (
          <div className="card">
            <div className="toolbar" style={{ marginBottom: 14 }}>
              {(['all', 'pulse', 'squad', 'reel'] as const).map((k) => (
                <button key={k} className={`btn btn-sm ${postKind === k ? 'btn-solid' : 'btn-ghost'}`} onClick={() => setPostKind(k)}>{k.toUpperCase()}</button>
              ))}
              <input className="input" style={{ maxWidth: 260 }} placeholder="Filter text..." value={postQuery} onChange={(e) => setPostQuery(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter') void loadTab('posts'); }} />
              <button className="btn btn-ghost btn-sm" onClick={() => void loadTab('posts')}>Search</button>
            </div>
            <div className="table-wrap">
              <table>
                <thead><tr><th>Author</th><th>Kind</th><th>Content</th><th>Campus</th><th>Action</th></tr></thead>
                <tbody>
                  {posts.map((p) => (
                    <tr key={p.id}>
                      <td>@{p.author_handle || 'user'}</td>
                      <td><span className="pill pill-muted">{p.kind}</span></td>
                      <td style={{ maxWidth: 400 }}>{p.title ? <strong>{p.title}: </strong> : null}{String(p.body || '').slice(0, 140)}</td>
                      <td>{p.campus}</td>
                      <td><button className="btn btn-danger btn-sm" onClick={() => deletePost(p.id)}><Trash size={13} /> Delete</button></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {tab === 'communities' && (
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(360px, 1fr))', gap: 14 }}>
            <div className="card">
              <strong style={{ fontSize: 15 }}>Communities ({comms.communities.length})</strong>
              <div className="table-wrap" style={{ marginTop: 10 }}>
                <table>
                  <thead><tr><th>Slug</th><th>Members</th><th>Action</th></tr></thead>
                  <tbody>
                    {comms.communities.length === 0 ? <tr><td colSpan={3} style={{ color: 'var(--ink-muted)' }}>No communities yet.</td></tr> : comms.communities.map((c) => (
                      <tr key={c.slug}>
                        <td><strong>{c.name}</strong><div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{c.slug}</div></td>
                        <td>{c.members_count ?? 0}</td>
                        <td><button className="btn btn-danger btn-sm" onClick={() => deleteCommunity(c.slug)}><Trash size={13} /></button></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
            <div className="card">
              <strong style={{ fontSize: 15 }}>Group Chats ({comms.groups.length})</strong>
              <div className="table-wrap" style={{ marginTop: 10 }}>
                <table>
                  <thead><tr><th>Group</th><th>Members</th><th>Action</th></tr></thead>
                  <tbody>
                    {comms.groups.length === 0 ? <tr><td colSpan={3} style={{ color: 'var(--ink-muted)' }}>No group chats yet.</td></tr> : comms.groups.map((g) => (
                      <tr key={g.id}>
                        <td><strong>{g.title}</strong><div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{g.invite_code || 'No code'}</div></td>
                        <td>{g.members_count ?? 0}</td>
                        <td><button className="btn btn-danger btn-sm" onClick={() => deleteGroup(g.id, g.title)}><Trash size={13} /></button></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        )}

        {tab === 'settings' && (
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(340px, 1fr))', gap: 14 }}>
            <div className="card">
              <strong style={{ fontSize: 15 }}>Platform Feature Switches</strong>
              <div style={{ marginTop: 10 }}>
                {([
                  ['maintenance_mode', 'Maintenance mode', 'Temporarily pause normal write traffic'],
                  ['signups_enabled', 'Allow new signups', 'Open or close account registration'],
                  ['post_market_enabled', 'Post Market trading', 'Enable or pause KZ share trading'],
                  ['vibematch_enabled', 'VibeMatch live matching', 'Enable or pause live video matching'],
                ] as const).map(([key, title, desc]) => (
                  <div className="toggle-row" key={key}>
                    <div>
                      <div style={{ fontWeight: 600, fontSize: 13.5 }}>{title}</div>
                      <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{desc}</div>
                    </div>
                    <button
                      className={`switch ${settings[key] ? 'on' : ''}`}
                      onClick={() => setSettings((s) => ({ ...s, [key]: !s[key] }))}
                    >
                      <span className="switch-knob" />
                    </button>
                  </div>
                ))}
                <div className="field" style={{ marginTop: 12 }}>
                  <label>Global announcement banner</label>
                  <input className="input" value={settings.announcement_banner} onChange={(e) => setSettings((s) => ({ ...s, announcement_banner: e.target.value }))} placeholder="Optional announcement shown in-app" />
                </div>
                <button className="btn btn-primary" style={{ marginTop: 14 }} onClick={saveSettings}>Save settings</button>
              </div>
            </div>

            <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontWeight: 700, fontSize: 15 }}>
                <Megaphone size={18} color="var(--brand)" /> Send Broadcast Notification
              </div>
              <div className="field"><label>Title</label><input className="input" value={bcTitle} onChange={(e) => setBcTitle(e.target.value)} placeholder="e.g. Scheduled update tonight" /></div>
              <div className="field"><label>Body</label><textarea className="textarea" rows={3} value={bcBody} onChange={(e) => setBcBody(e.target.value)} placeholder="Write notification text..." /></div>
              <div className="field"><label>Campus (ALL or code like UNILAG)</label><input className="input" value={bcCampus} onChange={(e) => setBcCampus(e.target.value)} /></div>
              <button className="btn btn-solid" onClick={sendBroadcast}>Send broadcast</button>
            </div>
          </div>
        )}

        {tab === 'monetization' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div className="kpi-grid">
              <div className="card">
                <div className="kpi-label">Inbound Revenue (NGN)</div>
                <div className="kpi-value" style={{ color: 'var(--emerald)' }}>
                  {formatNgnAdmin(payList.filter((p) => p.status === 'success').reduce((s, p) => s + Number(p.amount_kobo || 0), 0))}
                </div>
              </div>
              <div className="card">
                <div className="kpi-label">Successful Charges</div>
                <div className="kpi-value">{payList.filter((p) => p.status === 'success').length}</div>
              </div>
              <div className="card">
                <div className="kpi-label">Pending Withdrawals</div>
                <div className="kpi-value" style={{ color: 'var(--brand)' }}>
                  {payoutList.filter((p) => p.status === 'pending_review').length}
                </div>
              </div>
              <div className="card">
                <div className="kpi-label">Pool Share (%)</div>
                <div className="kpi-value">{mConfig ? `${(Number(mConfig.rewards_pool_bps || 0) / 100).toFixed(0)}%` : '40%'}</div>
              </div>
            </div>

            <div className="card">
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 12, flexWrap: 'wrap', gap: 8 }}>
                <strong style={{ fontSize: 15 }}>Creator Withdrawals</strong>
                <div className="toolbar">
                  {(['pending_review', 'processing', 'success', 'rejected', 'failed', 'all'] as const).map((st) => (
                    <button key={st} className={`btn btn-sm ${payoutFilter === st ? 'btn-solid' : 'btn-ghost'}`} onClick={() => setPayoutFilter(st)}>
                      {st.replace('_', ' ').toUpperCase()}
                    </button>
                  ))}
                </div>
              </div>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Creator</th>
                      <th>Bank Account</th>
                      <th>Gross</th>
                      <th>Fees</th>
                      <th>Net</th>
                      <th>Status</th>
                      <th>Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {payoutList.length === 0 ? (
                      <tr><td colSpan={7} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 24 }}>No {payoutFilter.replace('_', ' ')} withdrawals.</td></tr>
                    ) : payoutList.map((r) => (
                      <tr key={r.id}>
                        <td><strong>{r.display_name}</strong><div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>@{r.handle}</div></td>
                        <td>{r.bank_name}<div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{r.account_name} · {r.account_number}</div></td>
                        <td style={{ fontVariantNumeric: 'tabular-nums' }}>{formatNgnAdmin(r.amount_kobo)}</td>
                        <td style={{ fontVariantNumeric: 'tabular-nums', fontSize: 12 }}>{formatNgnAdmin(Number(r.transfer_fee_kobo || 0) + Number(r.stamp_duty_kobo || 0))}</td>
                        <td style={{ fontVariantNumeric: 'tabular-nums', fontWeight: 700 }}>{formatNgnAdmin(r.net_kobo)}</td>
                        <td>
                          <span className={r.status === 'success' ? 'pill pill-green' : r.status === 'rejected' || r.status === 'failed' ? 'pill pill-red' : 'pill pill-orange'}>{r.status}</span>
                          {r.failure_reason ? <div style={{ fontSize: 11, color: '#f87171', marginTop: 4, maxWidth: 220, lineHeight: 1.3 }}>{r.failure_reason}</div> : null}
                        </td>
                        <td>
                          {r.status === 'pending_review' && (
                            <div style={{ display: 'flex', gap: 6 }}>
                              <button className="btn btn-emerald btn-sm" onClick={() => void decidePayout(r.id, 'approve')}><Check size={13} weight="bold" /> Approve &amp; Pay</button>
                              <button className="btn btn-danger btn-sm" onClick={() => void decidePayout(r.id, 'reject')}><X size={13} weight="bold" /> Reject</button>
                            </div>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(360px, 1fr))', gap: 14 }}>
              <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                <strong style={{ fontSize: 15 }}>Bi-Weekly Rewards Cycle</strong>
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
                  <div className="field"><label>Cycle label</label><input className="input" value={cycleLabel} onChange={(e) => setCycleLabel(e.target.value)} placeholder="e.g. Jan 2027 W1" /></div>
                  <div className="field"><label>Lookback days</label><input className="input" type="number" min={1} max={90} value={cycleDays} onChange={(e) => setCycleDays(e.target.value)} /></div>
                </div>
                <div style={{ display: 'flex', gap: 8 }}>
                  <button className="btn btn-ghost" disabled={cycleBusy} onClick={() => void previewCycle()}>Preview Cycle</button>
                  <button className="btn btn-primary" disabled={cycleBusy || !cyclePreview} onClick={() => void finalizeCycle()}>Finalize Cycle</button>
                </div>
                {cyclePreview && (
                  <div style={{ padding: 12, borderRadius: 12, background: 'var(--bg-canvas)', fontSize: 12.5, display: 'flex', flexDirection: 'column', gap: 6 }}>
                    <div>Pool: <strong>{formatNgnAdmin(cyclePreview.pool_kobo || 0)}</strong> · Distributed: <strong style={{ color: 'var(--emerald)' }}>{formatNgnAdmin(cyclePreview.distributed_kobo || 0)}</strong></div>
                    <div>Per-creator cap: <strong>{formatNgnAdmin(cyclePreview.cap_per_creator_kobo || 0)}</strong> · Eligible creators: <strong>{Array.isArray(cyclePreview.creators) ? cyclePreview.creators.length : 0}</strong></div>
                  </div>
                )}
              </div>

              {mConfig && (
                <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                  <strong style={{ fontSize: 15 }}>Monetization &amp; Fee Config</strong>
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
                    <div className="field"><label>Pool share (bps, 4000=40%)</label><input className="input" type="number" value={mConfig.rewards_pool_bps ?? 4000} onChange={(e) => setMConfig({ ...mConfig, rewards_pool_bps: Number(e.target.value) })} /></div>
                    <div className="field"><label>Creator cap (bps, 1500=15%)</label><input className="input" type="number" value={mConfig.rewards_per_creator_cap_bps ?? 1500} onChange={(e) => setMConfig({ ...mConfig, rewards_per_creator_cap_bps: Number(e.target.value) })} /></div>
                    <div className="field"><label>Tip fee (bps, 500=5%)</label><input className="input" type="number" value={mConfig.tips_platform_fee_bps ?? 500} onChange={(e) => setMConfig({ ...mConfig, tips_platform_fee_bps: Number(e.target.value) })} /></div>
                    <div className="field"><label>Min withdrawal (kobo)</label><input className="input" type="number" value={mConfig.min_withdrawal_kobo ?? 500000} onChange={(e) => setMConfig({ ...mConfig, min_withdrawal_kobo: Number(e.target.value) })} /></div>
                    <div className="field"><label>Tips min followers</label><input className="input" type="number" value={mConfig.tips_min_followers ?? 100} onChange={(e) => setMConfig({ ...mConfig, tips_min_followers: Number(e.target.value) })} /></div>
                    <div className="field"><label>Rewards min followers</label><input className="input" type="number" value={mConfig.rewards_min_followers ?? 500} onChange={(e) => setMConfig({ ...mConfig, rewards_min_followers: Number(e.target.value) })} /></div>
                    <div className="field"><label>Rewards min views (90d)</label><input className="input" type="number" value={mConfig.rewards_min_views_90d ?? 50000} onChange={(e) => setMConfig({ ...mConfig, rewards_min_views_90d: Number(e.target.value) })} /></div>
                    <div className="field"><label>Hold days</label><input className="input" type="number" value={mConfig.hold_days ?? 7} onChange={(e) => setMConfig({ ...mConfig, hold_days: Number(e.target.value) })} /></div>
                    <div className="field"><label>Sub fee (bps, 1000=10%)</label><input className="input" type="number" value={mConfig.subscription_platform_fee_bps ?? 1000} onChange={(e) => setMConfig({ ...mConfig, subscription_platform_fee_bps: Number(e.target.value) })} /></div>
                    <div className="field"><label>P2P daily limit (kobo)</label><input className="input" type="number" value={mConfig.p2p_daily_limit_kobo ?? 25000000} onChange={(e) => setMConfig({ ...mConfig, p2p_daily_limit_kobo: Number(e.target.value) })} /></div>
                  </div>
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: 12, fontSize: 12.5 }}>
                    <label style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                      <input type="checkbox" checked={mConfig.wallet_deposits_enabled !== false} onChange={(e) => setMConfig({ ...mConfig, wallet_deposits_enabled: e.target.checked })} /> Deposits
                    </label>
                    <label style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                      <input type="checkbox" checked={mConfig.p2p_transfers_enabled !== false} onChange={(e) => setMConfig({ ...mConfig, p2p_transfers_enabled: e.target.checked })} /> P2P Send ₦
                    </label>
                    <label style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                      <input type="checkbox" checked={mConfig.creator_subscriptions_enabled !== false} onChange={(e) => setMConfig({ ...mConfig, creator_subscriptions_enabled: e.target.checked })} /> Creator Subs
                    </label>
                  </div>
                  <button className="btn btn-solid" onClick={() => void saveMonetizationConfig()}>Save Config</button>
                </div>
              )}
            </div>

            <div className="card">
              <strong style={{ fontSize: 15 }}>Inbound Paystack Payments</strong>
              <div className="table-wrap" style={{ marginTop: 10 }}>
                <table>
                  <thead>
                    <tr>
                      <th>Time</th>
                      <th>User</th>
                      <th>Purpose</th>
                      <th>Plan</th>
                      <th>Amount</th>
                      <th>Channel</th>
                      <th>Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {payList.length === 0 ? (
                      <tr><td colSpan={7} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 24 }}>No Paystack payments recorded yet.</td></tr>
                    ) : payList.map((p) => (
                      <tr key={p.id}>
                        <td style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap' }}>{String(p.created_at || '').slice(0, 16).replace('T', ' ')}</td>
                        <td>@{p.handle || 'user'}</td>
                        <td>{p.purpose}</td>
                        <td>{p.plan_id || '-'}</td>
                        <td style={{ fontVariantNumeric: 'tabular-nums', fontWeight: 700 }}>{formatNgnAdmin(p.amount_kobo)}</td>
                        <td>{p.channel || '-'}</td>
                        <td><span className={p.status === 'success' ? 'pill pill-green' : p.status === 'pending' ? 'pill pill-orange' : 'pill pill-red'}>{p.status}</span></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(360px, 1fr))', gap: 14 }}>
              <div className="card">
                <strong style={{ fontSize: 15 }}>P2P Wallet Transfers ({p2pList.length})</strong>
                <div className="table-wrap" style={{ marginTop: 10 }}>
                  <table>
                    <thead><tr><th>Time</th><th>From</th><th>To</th><th>Amount</th><th>Note</th></tr></thead>
                    <tbody>
                      {p2pList.length === 0 ? (
                        <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 20 }}>No P2P transfers yet.</td></tr>
                      ) : p2pList.map((t) => (
                        <tr key={t.id}>
                          <td style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap' }}>{String(t.created_at || '').slice(0, 16).replace('T', ' ')}</td>
                          <td>@{t.sender_handle || 'user'}</td>
                          <td>@{t.recipient_handle || 'user'}</td>
                          <td style={{ fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>{formatNgnAdmin(t.amount_kobo)}</td>
                          <td style={{ fontSize: 12 }}>{t.note || '-'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>

              <div className="card">
                <strong style={{ fontSize: 15 }}>Creator Subscriptions ({subList.length})</strong>
                <div className="table-wrap" style={{ marginTop: 10 }}>
                  <table>
                    <thead><tr><th>Creator</th><th>Subscriber</th><th>Price</th><th>Via</th><th>Status</th></tr></thead>
                    <tbody>
                      {subList.length === 0 ? (
                        <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 20 }}>No creator subscriptions yet.</td></tr>
                      ) : subList.map((cs) => (
                        <tr key={cs.id}>
                          <td>@{cs.creator_handle || 'creator'}</td>
                          <td>@{cs.subscriber_handle || 'fan'}</td>
                          <td style={{ fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>{formatNgnAdmin(cs.plan_price_kobo)}</td>
                          <td>{cs.provider}</td>
                          <td><span className={cs.status === 'active' ? 'pill pill-green' : 'pill pill-muted'}>{cs.status}</span></td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            </div>
          </div>
        )}

        {tab === 'audit' && (
          <div className="card">
            <div className="table-wrap">
              <table>
                <thead><tr><th>Time</th><th>Admin</th><th>Action</th><th>Target</th><th>Details</th></tr></thead>
                <tbody>
                  {auditLogs.length === 0 ? (
                    <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 28 }}>No audit entries yet.</td></tr>
                  ) : auditLogs.map((l) => (
                    <tr key={l.id}>
                      <td style={{ whiteSpace: 'nowrap', color: 'var(--ink-muted)', fontSize: 12 }}>{String(l.created_at || '').slice(0, 16).replace('T', ' ')}</td>
                      <td>{l.admin_email}</td>
                      <td><span className="pill pill-orange">{l.action}</span></td>
                      <td>{l.target_type} · {String(l.target_id || '').slice(0, 12)}</td>
                      <td style={{ fontSize: 12, color: 'var(--ink-secondary)' }}><code>{JSON.stringify(l.details || {}).slice(0, 80)}</code></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}
      </main>

      {editingUser && (
        <div className="modal-backdrop" onClick={() => setEditingUser(null)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <strong style={{ fontSize: 17 }}>Manage @{editingUser.handle}</strong>
            <div className="field">
              <label>Account tier (Square frame auto-applies only to Org tiers)</label>
              <KruzSelect
                value={editTier}
                onChange={setEditTier}
                ariaLabel="Account tier"
                searchable
                options={TIERS.map((t) => ({ value: t, label: t.replace(/_/g, ' ') }))}
              />
            </div>
            <div className="field">
              <label>Affiliated organization badge</label>
              <input className="input" value={editAffil} disabled={editClearAffil} onChange={(e) => setEditAffil(e.target.value)} placeholder="e.g. Kruz HQ" />
              <label style={{ display: 'inline-flex', alignItems: 'center', gap: 6, marginTop: 4 }}>
                <input type="checkbox" checked={editClearAffil} onChange={(e) => setEditClearAffil(e.target.checked)} /> Clear affiliation
              </label>
            </div>
            <div className="field">
              <label>KZ balance adjustment (+ credit or - debit)</label>
              <input className="input" type="number" step="0.5" value={editKzDelta} onChange={(e) => setEditKzDelta(e.target.value)} />
            </div>
            <div className="field">
              <label>Account moderation status</label>
              <KruzSelect
                value={editStatus}
                ariaLabel="Account moderation status"
                onChange={(val) => {
                  const next = val as 'active' | 'restricted' | 'suspended';
                  setEditStatus(next);
                  setEditBan(next === 'suspended');
                }}
                options={[
                  { value: 'active', label: 'Active (full access)', dotColor: '#34d399' },
                  { value: 'restricted', label: 'Temporarily restricted', dotColor: '#FF4F04' },
                  { value: 'suspended', label: 'Suspended (banned)', dotColor: '#f87171' },
                ]}
              />
              {editStatus === 'restricted' && (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginTop: 8 }}>
                  <KruzSelect
                    value={editRestDays}
                    ariaLabel="Restriction duration"
                    onChange={(val) => setEditRestDays(val as '1' | '3' | '7' | '14' | 'indefinite')}
                    options={[
                      { value: '1', label: '24 hours' },
                      { value: '3', label: '3 days' },
                      { value: '7', label: '7 days' },
                      { value: '14', label: '14 days' },
                      { value: 'indefinite', label: 'Indefinite (until lifted)' },
                    ]}
                  />
                  <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', fontSize: 12.5 }}>
                    {['posting', 'messaging', 'calling', 'monetization'].map((feat) => (
                      <label key={feat} style={{ display: 'inline-flex', alignItems: 'center', gap: 5, textTransform: 'capitalize' }}>
                        <input
                          type="checkbox"
                          checked={editRestFeatures.includes(feat)}
                          onChange={(e) => {
                            setEditRestFeatures((prev) => (e.target.checked ? [...prev, feat] : prev.filter((x) => x !== feat)));
                          }}
                        />
                        {feat}
                      </label>
                    ))}
                  </div>
                  <input className="input" value={editRestReason} onChange={(e) => setEditRestReason(e.target.value)} placeholder="Restriction reason (visible only to user & admins)" />
                </div>
              )}
              {editStatus === 'suspended' && (
                <input className="input" style={{ marginTop: 8 }} value={editBanReason} onChange={(e) => setEditBanReason(e.target.value)} placeholder="Suspension reason (visible only to user & admins)" />
              )}
            </div>
            <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
              <button className="btn btn-ghost" onClick={() => setEditingUser(null)}>Cancel</button>
              <button className="btn btn-primary" onClick={saveEditUser}>Save changes</button>
            </div>
          </div>
        </div>
      )}

      {cmdOpen && (
        <div className="modal-backdrop" onClick={() => setCmdOpen(false)}>
          <div className="modal-card cmd-modal" onClick={(e) => e.stopPropagation()}>
            <div className="cmd-input-row">
              <MagnifyingGlass size={15} />
              <input
                autoFocus
                placeholder="Jump to page..."
                value={cmdQuery}
                onChange={(e) => setCmdQuery(e.target.value)}
              />
            </div>
            <div className="cmd-list">
              {navItems
                .filter((n) => n.label.toLowerCase().includes(cmdQuery.trim().toLowerCase()))
                .map((item) => {
                  const Icon = item.icon;
                  return (
                    <button
                      key={item.id}
                      type="button"
                      className="cmd-item"
                      onClick={() => {
                        selectTab(item.id);
                        setCmdOpen(false);
                      }}
                    >
                      <span style={{ display: 'inline-flex', alignItems: 'center', gap: 9 }}>
                        <Icon size={15} />
                        {item.label}
                      </span>
                      {item.badge && item.badge > 0 ? <span className="nav-badge">{item.badge}</span> : null}
                    </button>
                  );
                })}
            </div>
          </div>
        </div>
      )}

      {toast && <div className="toast">{toast}</div>}
    </div>
  );
}
