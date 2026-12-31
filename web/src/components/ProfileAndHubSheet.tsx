import { useEffect, useState } from 'react';
import {
  ArrowLeft,
  Bell,
  CaretRight,
  ChatCircle,
  Check,
  Copy,
  Desktop,
  DeviceMobile,
  Info,
  LockSimple,
  MagnifyingGlass,
  Moon,
  PaintBrush,
  ShieldCheck,
  SignOut,
  Sun,
  User,
  X,
} from '@phosphor-icons/react';
import {
  confirmLoginSession,
  DEFAULT_DM_PRIVACY_SETTINGS,
  getDmPrivacySettings,
  listMyDeviceSessions,
  revokeAllOtherDeviceSessions,
  revokeDeviceSession,
  updateDmPrivacySettings,
  type DmPrivacySettings,
} from '../services/kruzApi';
import { isContactsSyncEnabledWeb, setContactsSyncEnabledWeb } from '../utils/phoneContacts';
import { friendlyError } from '../utils/friendlyError';
import { BRAND } from '../config/brand';
import {
  DEFAULT_NOTIFICATION_PREFS,
  type AiAgentSwitch,
  type AvatarShape,
  type DeviceSessionItem,
  type NotificationPrefs,
  type ThemeMode,
  type UserProfile,
} from '../types';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';

export type SettingsSection = null | 'account' | 'devices' | 'dm_privacy' | 'privacy' | 'notifications' | 'display' | 'about';

const AI_HUMAN_LABELS: Record<string, string> = {
  allow_post_media: 'Post media',
  allow_account_profiles: 'Account profiles',
  allow_bio_websites: 'Bio websites',
  allow_account_mentions: 'Account mentions',
  allow_user_location: 'Campus location',
};

const TIER_LABELS: Record<string, string> = {
  free: 'Standard (Free)',
  premium: 'Premium',
  premium_pro: 'Premium Pro',
  gov_school: 'Official School / Gov',
  org_starter: 'Organization Starter',
  org_growth: 'Organization Growth',
  org_scale: 'Organization Scale',
  org_custom: 'Organization Custom',
};

const NOTIF_TOGGLE_ITEMS: Array<{ key: keyof NotificationPrefs; title: string; sub: string }> = [
  { key: 'push_enabled', title: 'Push notifications', sub: 'Master switch for live alerts across devices' },
  { key: 'posts', title: 'New posts from people you follow', sub: 'Posts from accounts you have alerts enabled for' },
  { key: 'suggested_posts', title: 'Suggested posts', sub: 'Trending posts picked for your feed' },
  { key: 'community_posts', title: 'Squad & community posts', sub: 'Fresh threads in communities you follow' },
  { key: 'mentions_replies', title: 'Mentions & replies', sub: 'When someone mentions you or replies to your post' },
  { key: 'likes_reposts', title: 'Likes, reposts & quotes', sub: 'Reactions and quote activity on your posts' },
  { key: 'new_followers', title: 'New followers', sub: 'When someone starts following your account' },
  { key: 'contact_joined', title: 'Contacts joined Kruz', sub: 'Get notified using your saved contact name when friends join' },
  { key: 'profile_visits', title: 'Profile visits', sub: 'When someone views your profile' },
  { key: 'direct_messages', title: 'Direct & group messages', sub: 'Messages, reactions, pinned messages & group joins' },
  { key: 'vibe_calls', title: 'VibeMatch & calls', sub: 'Incoming voice/video calls and new matches' },
  { key: 'live_spaces', title: 'Live Spaces', sub: 'When people you follow start hosting audio' },
  { key: 'campus_highlights', title: 'Campus highlights', sub: 'Campus news & community joins' },
  { key: 'wallet_monetization', title: 'Wallet, tips & subscriptions', sub: 'Deposits, withdrawals, P2P transfers, tips, subs & KZ rewards' },
  { key: 'draft_reminders', title: 'Draft & schedule reminders', sub: 'Gentle reminders for saved drafts and scheduled posts' },
  { key: 'account_alerts', title: 'Account & verification', sub: 'Verification updates, affiliations & security alerts' },
];

interface ProfileAndHubSheetProps {
  user: UserProfile;
  userEmail?: string;
  karmaCount?: number;
  kzBalance?: number;
  bookmarkedCount: number;
  initialSection?: SettingsSection;
  theme: ThemeMode;
  dataSaver: boolean;
  aiSwitches: AiAgentSwitch[];
  notifPrefs?: NotificationPrefs;
  onUpdateNotifPrefs?: (next: NotificationPrefs) => void;
  onSendTestNotification?: () => void;
  onEditProfile?: () => void;
  onSendPasswordReset?: () => void;
  onChangeTheme: (mode: ThemeMode) => void;
  onToggleDataSaver: () => void;
  onChangeAvatarShape: (shape: AvatarShape) => void;
  onToggleAiSwitch: (key: string) => void;
  onLogout?: () => void;
  onToast?: (msg: string) => void;
  onClose: () => void;
}

/** Full-Screen X-Style Settings & Privacy Page (no floating modal). */
export function ProfileAndHubSheet({
  user,
  userEmail,
  karmaCount = 0,
  kzBalance = 0,
  bookmarkedCount,
  initialSection = null,
  theme,
  dataSaver,
  aiSwitches,
  notifPrefs = DEFAULT_NOTIFICATION_PREFS,
  onUpdateNotifPrefs,
  onSendTestNotification,
  onEditProfile,
  onSendPasswordReset,
  onChangeTheme,
  onToggleDataSaver,
  onChangeAvatarShape,
  onToggleAiSwitch,
  onLogout,
  onToast,
  onClose,
}: ProfileAndHubSheetProps) {
  const [section, setSection] = useState<SettingsSection>(initialSection);
  const [query, setQuery] = useState('');
  const [dmSettings, setDmSettings] = useState<DmPrivacySettings>(DEFAULT_DM_PRIVACY_SETTINGS);
  const [dmLoaded, setDmLoaded] = useState(false);
  const [dmSaving, setDmSaving] = useState(false);
  const [contactsSyncEnabled, setContactsSyncEnabled] = useState(() => isContactsSyncEnabledWeb());
  const [activeSessions, setActiveSessions] = useState<DeviceSessionItem[]>([]);
  const [revokedSessions, setRevokedSessions] = useState<DeviceSessionItem[]>([]);
  const [sessionsLoading, setSessionsLoading] = useState(false);
  const [sessionBusyId, setSessionBusyId] = useState<string | null>(null);

  const loadSessions = async () => {
    setSessionsLoading(true);
    try {
      const res = await listMyDeviceSessions();
      setActiveSessions(res.active);
      setRevokedSessions(res.recentRevoked);
    } finally {
      setSessionsLoading(false);
    }
  };

  useEffect(() => {
    if (section !== 'devices') return;
    void loadSessions();
  }, [section]);

  useEffect(() => {
    if (section !== 'dm_privacy' || dmLoaded) return;
    let active = true;
    getDmPrivacySettings().then((s) => {
      if (!active) return;
      if (s) setDmSettings(s);
      setDmLoaded(true);
    });
    return () => { active = false; };
  }, [section, dmLoaded]);

  const persistDmSettings = async (next: DmPrivacySettings) => {
    const prev = dmSettings;
    setDmSettings(next);
    setDmSaving(true);
    const res = await updateDmPrivacySettings(next);
    setDmSaving(false);
    if (!res.ok) {
      setDmSettings(prev);
      onToast?.(friendlyError(res.error, 'Could not update message privacy.'));
    }
  };

  const aiEnabledCount = aiSwitches.filter((s) => s.enabled).length;
  const themeLabel = theme === 'dark' ? 'Black' : theme === 'oled' ? 'Dim' : 'Light';
  const emailDisplay = userEmail || user.email || 'Not linked';
  const isOrg = Boolean(user.subscriptionTier?.startsWith('org_'));
  const isGov = user.subscriptionTier === 'gov_school';
  const tierLabel = TIER_LABELS[user.subscriptionTier || 'free'] || 'Standard (Free)';

  const categories = [
    {
      id: 'account' as const,
      icon: User,
      title: 'Your account',
      subtitle: 'Email, username, campus, verification & account actions',
    },
    {
      id: 'devices' as const,
      icon: ShieldCheck,
      title: 'Devices & active sessions',
      subtitle: 'See every device logged into your account & log out remotely',
    },
    {
      id: 'dm_privacy' as const,
      icon: ChatCircle,
      title: 'Direct messages',
      subtitle: 'Choose who can message you & manage requests',
    },
    {
      id: 'privacy' as const,
      icon: LockSimple,
      title: 'Privacy & AI permissions',
      subtitle: `Manage what AI agents can access · ${aiEnabledCount}/${aiSwitches.length} ON`,
    },
    {
      id: 'notifications' as const,
      icon: Bell,
      title: 'Notifications',
      subtitle: `Push alerts ${notifPrefs.push_enabled ? 'ON' : 'OFF'} · Manage every category`,
    },
    {
      id: 'display' as const,
      icon: PaintBrush,
      title: 'Display & data saver',
      subtitle: `${themeLabel} theme · Data Saver ${dataSaver ? 'ON' : 'OFF'}`,
    },
    {
      id: 'about' as const,
      icon: Info,
      title: 'Additional resources',
      subtitle: 'About Kruz · Version 1.0 · Campus terms',
    },
  ];

  const queryTokens = query
    .trim()
    .toLowerCase()
    .split(/\s+/)
    .filter(Boolean);
  const isSearching = queryTokens.length > 0;

  const subSettings: Array<{
    id: string;
    sectionId: Exclude<SettingsSection, null>;
    sectionTitle: string;
    title: string;
    subtitle: string;
    icon: typeof User;
    keywords: string[];
  }> = [
    // Account
    { id: 'acc-name', sectionId: 'account', sectionTitle: 'Your account', title: 'Display name', subtitle: 'View your profile display name', icon: User, keywords: ['name', 'profile', 'identity'] },
    { id: 'acc-handle', sectionId: 'account', sectionTitle: 'Your account', title: 'Username', subtitle: user.handle ? `@${user.handle}` : 'Your unique handle', icon: User, keywords: ['username', 'handle', '@', 'tag'] },
    { id: 'acc-email', sectionId: 'account', sectionTitle: 'Your account', title: 'Email', subtitle: emailDisplay, icon: User, keywords: ['email', 'mail', 'login'] },
    { id: 'acc-campus', sectionId: 'account', sectionTitle: 'Your account', title: 'Campus / School', subtitle: user.campus || 'Selected university or campus', icon: User, keywords: ['school', 'university', 'campus', 'college'] },
    { id: 'acc-dept', sectionId: 'account', sectionTitle: 'Your account', title: 'Department & level', subtitle: 'Academic department and current level', icon: User, keywords: ['department', 'faculty', 'level', 'study'] },
    { id: 'acc-bio', sectionId: 'account', sectionTitle: 'Your account', title: 'Bio', subtitle: 'About text shown on your profile', icon: User, keywords: ['bio', 'about', 'description'] },
    { id: 'acc-location', sectionId: 'account', sectionTitle: 'Your account', title: 'Location', subtitle: 'City or campus location', icon: User, keywords: ['location', 'city', 'area'] },
    { id: 'acc-website', sectionId: 'account', sectionTitle: 'Your account', title: 'Website', subtitle: 'External link on your profile', icon: User, keywords: ['website', 'link', 'url'] },
    { id: 'acc-tier', sectionId: 'account', sectionTitle: 'Your account', title: 'Account tier & verification', subtitle: `${tierLabel} · Verification status`, icon: User, keywords: ['tier', 'verified', 'verification', 'badge', 'premium', 'pro', 'subscription', 'plan'] },
    ...(user.affiliatedOrg ? [{ id: 'acc-aff', sectionId: 'account' as const, sectionTitle: 'Your account', title: 'Affiliated organization', subtitle: user.affiliatedOrg, icon: User, keywords: ['affiliate', 'organization', 'org', 'badge'] }] : []),
    { id: 'acc-id', sectionId: 'account', sectionTitle: 'Your account', title: 'Account ID', subtitle: 'Copy your unique account identifier', icon: User, keywords: ['id', 'uuid', 'copy', 'support'] },
    ...(isOrg ? [{ id: 'acc-shape', sectionId: 'account' as const, sectionTitle: 'Your account', title: 'Avatar shape', subtitle: 'Organizations can choose square or circle', icon: PaintBrush, keywords: ['avatar', 'square', 'circle', 'frame', 'shape', 'org'] }] : []),
    ...(onEditProfile ? [{ id: 'acc-edit', sectionId: 'account' as const, sectionTitle: 'Your account', title: 'Edit profile', subtitle: 'Update name, photo, banner, bio & campus', icon: User, keywords: ['edit', 'photo', 'banner', 'picture', 'avatar'] }] : []),
    ...(onSendPasswordReset ? [{ id: 'acc-reset', sectionId: 'account' as const, sectionTitle: 'Your account', title: 'Send password reset email', subtitle: 'Reset your account password via email', icon: LockSimple, keywords: ['password', 'reset', 'forgot', 'security', 'change password'] }] : []),
    // Devices
    { id: 'dev-active', sectionId: 'devices', sectionTitle: 'Devices & active sessions', title: 'Active logged-in devices', subtitle: 'Review browsers & phones signed into your account', icon: ShieldCheck, keywords: ['device', 'devices', 'session', 'sessions', 'login', 'logged in', 'active', 'security', 'phone', 'browser'] },
    { id: 'dev-confirm', sectionId: 'devices', sectionTitle: 'Devices & active sessions', title: 'Verify login (Yes, it was me)', subtitle: 'Confirm recognized devices from security alerts', icon: ShieldCheck, keywords: ['verify', 'recognize', 'was me', 'alert', 'login alert'] },
    { id: 'dev-revoke', sectionId: 'devices', sectionTitle: 'Devices & active sessions', title: 'Log out a device remotely', subtitle: 'Sign out any individual browser or phone', icon: ShieldCheck, keywords: ['revoke', 'remote', 'sign out', 'kick', 'remove'] },
    { id: 'dev-revoke-all', sectionId: 'devices', sectionTitle: 'Devices & active sessions', title: 'Log out all other devices', subtitle: 'Sign out everywhere else or on all devices', icon: ShieldCheck, keywords: ['logout all', 'log out all', 'everywhere', 'sessions', 'security'] },
    { id: 'dev-recent', sectionId: 'devices', sectionTitle: 'Devices & active sessions', title: 'Recently logged out devices', subtitle: 'View recently revoked sessions', icon: ShieldCheck, keywords: ['recent', 'revoked', 'signed out', 'history'] },
    // DM Privacy
    { id: 'dm-who', sectionId: 'dm_privacy', sectionTitle: 'Direct messages', title: 'Who can message you', subtitle: 'Everyone, verified, campus, following, mutuals, subscribers or no one', icon: ChatCircle, keywords: ['dm', 'dms', 'message', 'messages', 'inbox', 'everyone', 'verified', 'campus', 'following', 'mutuals', 'subscribers', 'nobody', 'no one'] },
    { id: 'dm-age', sectionId: 'dm_privacy', sectionTitle: 'Direct messages', title: 'Minimum account age', subtitle: 'Block throwaway accounts (Any age, 7+ days, 30+ days)', icon: ChatCircle, keywords: ['spam', 'throwaway', 'new accounts', 'age', 'filter', '7', '30', 'days'] },
    { id: 'dm-route', sectionId: 'dm_privacy', sectionTitle: 'Direct messages', title: 'Filter non-mutuals to Requests', subtitle: 'Review first messages before they enter your inbox', icon: ChatCircle, keywords: ['requests', 'non-mutual', 'filter', 'inbox', 'spam'] },
    { id: 'dm-media', sectionId: 'dm_privacy', sectionTitle: 'Direct messages', title: 'Allow media in requests', subtitle: 'Photos, videos & voice notes from pending senders', icon: ChatCircle, keywords: ['media', 'photos', 'videos', 'voice', 'requests'] },
    { id: 'dm-receipts', sectionId: 'dm_privacy', sectionTitle: 'Direct messages', title: 'Read receipts in requests', subtitle: 'Keep pending messages unseen until accepted', icon: ChatCircle, keywords: ['read', 'receipts', 'seen', 'requests'] },
    { id: 'dm-groups', sectionId: 'dm_privacy', sectionTitle: 'Direct messages', title: 'Who can add you to groups', subtitle: 'Control group chat invite permissions', icon: ChatCircle, keywords: ['group', 'groups', 'invite', 'add', 'chat'] },
    // AI Privacy (dynamic)
    ...aiSwitches.map((sw) => ({
      id: `ai-${sw.key}`,
      sectionId: 'privacy' as const,
      sectionTitle: 'Privacy & AI permissions',
      title: AI_HUMAN_LABELS[sw.key] || sw.label,
      subtitle: sw.description,
      icon: LockSimple,
      keywords: ['ai', 'agent', 'agents', 'privacy', 'permission', 'permissions', 'data', sw.key, sw.label],
    })),
    // Notifications (all toggles + contacts + test)
    ...NOTIF_TOGGLE_ITEMS.map((item) => ({
      id: `nt-${item.key}`,
      sectionId: 'notifications' as const,
      sectionTitle: 'Notifications',
      title: item.title,
      subtitle: item.sub,
      icon: Bell,
      keywords: ['notification', 'notifications', 'alert', 'alerts', 'push', String(item.key).replace(/_/g, ' ')],
    })),
    { id: 'nt-contacts', sectionId: 'notifications', sectionTitle: 'Notifications', title: 'Contacts & Discovery', subtitle: 'Sync or delete hashed contacts to find friends', icon: Bell, keywords: ['contacts', 'sync', 'discovery', 'phonebook', 'address book', 'delete contacts', 'friends'] },
    ...(onSendTestNotification ? [{ id: 'nt-test', sectionId: 'notifications' as const, sectionTitle: 'Notifications', title: 'Send test notification', subtitle: 'Verify alerts appear immediately', icon: Bell, keywords: ['test', 'diagnostics', 'debug', 'push'] }] : []),
    // Display
    { id: 'dsp-theme', sectionId: 'display', sectionTitle: 'Display & data saver', title: 'Appearance & theme', subtitle: `Choose Black, Dim or Light (currently ${themeLabel})`, icon: PaintBrush, keywords: ['appearance', 'theme', 'dark', 'dark mode', 'light', 'dim', 'black', 'amoled', 'oled', 'color', 'contrast'] },
    { id: 'dsp-saver', sectionId: 'display', sectionTitle: 'Display & data saver', title: 'Data Saver Mode', subtitle: `Drops Reels to 360p & defaults VibeMatch to Voice (${dataSaver ? 'ON' : 'OFF'})`, icon: PaintBrush, keywords: ['data', 'saver', 'bandwidth', '360p', 'video', 'low data', 'voice', 'reels'] },
    // About
    { id: 'abt-ver', sectionId: 'about', sectionTitle: 'Additional resources', title: 'Kruz Social version & terms', subtitle: 'Version 1.0.0 · About Kruz & campus terms', icon: Info, keywords: ['about', 'version', 'build', 'kruz', 'info', 'terms'] },
  ];

  const visibleCategories = categories.filter((c) => {
    if (!isSearching) return true;
    const hay = `${c.title} ${c.subtitle}`.toLowerCase();
    return queryTokens.every((tok) => hay.includes(tok));
  });

  const visibleSubSettings = isSearching
    ? subSettings.filter((item) => {
        const hay = `${item.title} ${item.subtitle} ${item.sectionTitle} ${item.keywords.join(' ')}`.toLowerCase();
        return queryTokens.every((tok) => hay.includes(tok));
      })
    : [];

  const headerTitle =
    section === 'account'
      ? 'Your account'
      : section === 'devices'
        ? 'Devices & active sessions'
        : section === 'dm_privacy'
        ? 'Direct messages'
        : section === 'privacy'
        ? 'Privacy & AI permissions'
        : section === 'notifications'
          ? 'Notifications'
          : section === 'display'
            ? 'Display & data saver'
            : section === 'about'
              ? 'Additional resources'
              : 'Settings';

  const accountRows: Array<{ label: string; value: string; copyValue?: string }> = [
    { label: 'Display name', value: user.name || '—' },
    { label: 'Username', value: user.handle ? `@${user.handle}` : '—' },
    { label: 'Email', value: emailDisplay },
    { label: 'Campus', value: user.campus || 'ALL' },
    ...(user.department || user.level ? [{ label: 'Department & level', value: [user.department, user.level].filter(Boolean).join(' · ') }] : []),
    ...(user.bio ? [{ label: 'Bio', value: user.bio }] : []),
    ...(user.location ? [{ label: 'Location', value: user.location }] : []),
    ...(user.website ? [{ label: 'Website', value: user.website }] : []),
    { label: 'Account tier', value: tierLabel },
    ...(user.verified && user.verifiedSince ? [{ label: 'Verified since', value: user.verifiedSince }] : []),
    ...(user.affiliatedOrg ? [{ label: 'Affiliated with', value: user.affiliatedOrg }] : []),
    ...(user.joinedDate ? [{ label: 'Joined', value: user.joinedDate }] : []),
    { label: 'Account ID', value: user.id || '—', copyValue: user.id || undefined },
  ];

  return (
    <div className="full-page-overlay k-desktop-centered-page">
      <header className="full-page-header">
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <button
            className="top-circle-btn"
            onClick={() => (section ? setSection(null) : onClose())}
            aria-label="Back"
          >
            <ArrowLeft size={18} weight="bold" />
          </button>
          <div>
            <div className="full-page-title" style={{ lineHeight: 1.15 }}>{headerTitle}</div>
            <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', marginTop: 1 }}>
              @{user.handle}
            </div>
          </div>
        </div>
      </header>

      <div className="full-page-scroll">
        {section === null && (
          <>
            <div style={{ padding: '12px 16px 8px' }}>
              <div
                className="search-pill"
                style={{
                  background: 'var(--bg-card)',
                  border: '1px solid var(--border-hairline)',
                  height: 44,
                }}
              >
                <MagnifyingGlass size={16} />
                <input
                  placeholder="Search settings & options"
                  value={query}
                  onChange={(e) => setQuery(e.target.value)}
                />
                {query.length > 0 && (
                  <button
                    type="button"
                    aria-label="Clear search"
                    onClick={() => setQuery('')}
                    style={{
                      width: 22,
                      height: 22,
                      borderRadius: '50%',
                      background: 'var(--bg-subtle)',
                      color: 'var(--ink-secondary)',
                      display: 'inline-flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      flexShrink: 0,
                    }}
                  >
                    <X size={11} weight="bold" />
                  </button>
                )}
              </div>
            </div>

            <div className="settings-list">
              {!isSearching ? (
                <>
                  {categories.map((c) => {
                    const Icon = c.icon;
                    return (
                      <button
                        key={c.id}
                        className="settings-row"
                        onClick={() => setSection(c.id)}
                      >
                        <Icon size={22} weight="regular" color="var(--ink-secondary)" style={{ flexShrink: 0 }} />
                        <div className="settings-row-copy">
                          <div className="settings-row-title">{c.title}</div>
                          <div className="settings-row-sub">{c.subtitle}</div>
                        </div>
                        <CaretRight size={16} weight="bold" color="var(--ink-muted)" style={{ flexShrink: 0 }} />
                      </button>
                    );
                  })}
                  {onLogout && (
                    <button
                      className="settings-row"
                      onClick={onLogout}
                      style={{ marginTop: 8, borderTop: '1px solid var(--border-hairline)' }}
                    >
                      <SignOut size={22} weight="regular" color="#FF4F04" style={{ flexShrink: 0 }} />
                      <div className="settings-row-copy">
                        <div className="settings-row-title" style={{ color: '#FF4F04' }}>Log out</div>
                        <div className="settings-row-sub">Return to welcome &amp; sign in again</div>
                      </div>
                    </button>
                  )}
                </>
              ) : visibleCategories.length === 0 && visibleSubSettings.length === 0 ? (
                <div style={{ padding: '48px 24px', textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 10 }}>
                  <MagnifyingGlass size={28} color="var(--ink-muted)" />
                  <div style={{ fontSize: 15, fontWeight: 700, color: 'var(--ink-primary)' }}>
                    No settings match &ldquo;{query}&rdquo;
                  </div>
                  <div style={{ fontSize: 13, color: 'var(--ink-muted)' }}>
                    Try searching for theme, password, devices, push, DMs, AI, or data saver.
                  </div>
                  <button
                    type="button"
                    onClick={() => setQuery('')}
                    style={{
                      marginTop: 4,
                      padding: '8px 18px',
                      borderRadius: 99,
                      background: 'var(--btn-solid-bg)',
                      color: 'var(--btn-solid-ink)',
                      fontSize: 13,
                      fontWeight: 700,
                    }}
                  >
                    Clear search
                  </button>
                </div>
              ) : (
                <>
                  {visibleCategories.length > 0 && visibleSubSettings.length > 0 && (
                    <div style={{ padding: '14px 16px 6px', fontSize: 11.5, fontWeight: 700, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: 0.5 }}>
                      Sections
                    </div>
                  )}
                  {visibleCategories.map((c) => {
                    const Icon = c.icon;
                    return (
                      <button
                        key={`cat-${c.id}`}
                        className="settings-row"
                        onClick={() => setSection(c.id)}
                      >
                        <Icon size={21} weight="regular" color="var(--ink-secondary)" style={{ flexShrink: 0 }} />
                        <div className="settings-row-copy">
                          <div className="settings-row-title">{c.title}</div>
                          <div className="settings-row-sub">{c.subtitle}</div>
                        </div>
                        <CaretRight size={15} weight="bold" color="var(--ink-muted)" style={{ flexShrink: 0 }} />
                      </button>
                    );
                  })}
                  {visibleSubSettings.length > 0 && (
                    <>
                      <div style={{ padding: '14px 16px 6px', fontSize: 11.5, fontWeight: 700, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: 0.5 }}>
                        Settings
                      </div>
                      {visibleSubSettings.map((item) => {
                        const Icon = item.icon;
                        return (
                          <button
                            key={`sub-${item.id}`}
                            className="settings-row"
                            onClick={() => setSection(item.sectionId)}
                          >
                            <Icon size={20} weight="regular" color="var(--ink-secondary)" style={{ flexShrink: 0 }} />
                            <div className="settings-row-copy">
                              <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                                <span className="settings-row-title">{item.title}</span>
                                <span style={{ fontSize: 10.5, fontWeight: 600, color: 'var(--ink-secondary)', background: 'var(--bg-card)', borderRadius: 99, padding: '2px 8px' }}>
                                  {item.sectionTitle}
                                </span>
                              </div>
                              <div className="settings-row-sub">{item.subtitle}</div>
                            </div>
                            <CaretRight size={14} weight="bold" color="var(--ink-muted)" style={{ flexShrink: 0 }} />
                          </button>
                        );
                      })}
                    </>
                  )}
                </>
              )}
            </div>
          </>
        )}

        {section === 'account' && (
          <div className="settings-sub-wrap" style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
            <div className="settings-account-card">
              <Avatar initials={user.initials} color={user.accentColor} src={user.avatarUrl} shape={user.avatarShape} size={54} />
              <div style={{ minWidth: 0, flex: 1 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 5, flexWrap: 'wrap' }}>
                  <strong style={{ fontSize: 16 }}>{user.name}</strong>
                  {user.verified && <VerifiedSeal size={14} variant={isGov ? 'gov' : isOrg ? 'org' : 'premium'} />}
                  {user.affiliatedOrg && (
                    <AffiliateBadge orgName={user.affiliatedOrg} avatarUrl={user.affiliatedOrgAvatarUrl} size={14} />
                  )}
                </div>
                <div style={{ fontSize: 13, color: 'var(--ink-muted)' }}>
                  @{user.handle} · {user.campus}
                </div>
                <div style={{ fontSize: 12, color: 'var(--ink-secondary)', marginTop: 2 }}>
                  {emailDisplay}
                </div>
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(5, 1fr)', gap: 6, padding: '0 16px' }}>
              {[
                { label: 'Followers', val: user.followers },
                { label: 'Following', val: user.following },
                { label: 'Karma', val: karmaCount },
                { label: 'Saved', val: bookmarkedCount },
                { label: 'KZ', val: kzBalance.toFixed(0) },
              ].map((st) => (
                <div
                  key={st.label}
                  style={{
                    background: 'var(--bg-subtle)',
                    border: '1px solid var(--border-hairline)',
                    borderRadius: 12,
                    padding: '10px 4px',
                    textAlign: 'center',
                  }}
                >
                  <div style={{ fontSize: 14, fontWeight: 800, color: 'var(--ink-primary)' }}>{st.val}</div>
                  <div style={{ fontSize: 10.5, color: 'var(--ink-muted)' }}>{st.label}</div>
                </div>
              ))}
            </div>

            <div style={{ margin: '0 16px', background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', borderRadius: 16, overflow: 'hidden' }}>
              {accountRows.map((row, idx) => (
                <div
                  key={row.label}
                  style={{
                    display: 'flex',
                    justifyContent: 'space-between',
                    alignItems: 'center',
                    gap: 12,
                    padding: '12px 14px',
                    borderTop: idx > 0 ? '1px solid var(--border-hairline)' : 'none',
                  }}
                >
                  <span style={{ fontSize: 12.5, color: 'var(--ink-muted)', flexShrink: 0 }}>{row.label}</span>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6, minWidth: 0 }}>
                    <span style={{ fontSize: 13, color: 'var(--ink-primary)', fontWeight: 600, textAlign: 'right', wordBreak: 'break-word' }}>
                      {row.value}
                    </span>
                    {row.copyValue && (
                      <button
                        type="button"
                        aria-label={`Copy ${row.label}`}
                        onClick={() => {
                          navigator.clipboard?.writeText(row.copyValue!).catch(() => {});
                          onToast?.('Account ID copied');
                        }}
                        style={{ color: 'var(--ink-muted)', padding: 2 }}
                      >
                        <Copy size={13} weight="bold" />
                      </button>
                    )}
                  </div>
                </div>
              ))}
            </div>

            {isOrg && (
              <div className="settings-toggle-row">
                <div>
                  <div className="settings-row-title">Avatar shape</div>
                  <div className="settings-row-sub">Organizations can choose square or circle</div>
                </div>
                <div style={{ display: 'flex', gap: 6 }}>
                  {(['circle', 'square'] as const).map((shape) => (
                    <button
                      key={shape}
                      className={`k-filter-pill ${user.avatarShape === shape ? 'active' : ''}`}
                      style={{ height: 32, padding: '0 13px', textTransform: 'capitalize', display: 'inline-flex', alignItems: 'center', gap: 4 }}
                      onClick={() => onChangeAvatarShape(shape)}
                    >
                      {user.avatarShape === shape && <Check size={12} weight="bold" />}
                      {shape}
                    </button>
                  ))}
                </div>
              </div>
            )}

            <div style={{ padding: '4px 16px 12px', display: 'flex', flexDirection: 'column', gap: 8 }}>
              {onEditProfile && (
                <button
                  type="button"
                  onClick={onEditProfile}
                  style={{ height: 42, borderRadius: 99, background: 'var(--btn-solid-bg)', color: 'var(--btn-solid-ink)', fontWeight: 700, fontSize: 14 }}
                >
                  Edit profile
                </button>
              )}
              {onSendPasswordReset && (
                <button
                  type="button"
                  onClick={onSendPasswordReset}
                  style={{ height: 42, borderRadius: 99, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontWeight: 700, fontSize: 13.5 }}
                >
                  Send password reset email
                </button>
              )}
              {onLogout && (
                <button
                  type="button"
                  onClick={onLogout}
                  style={{ height: 42, borderRadius: 99, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', color: '#FF4F04', fontWeight: 700, fontSize: 13.5 }}
                >
                  Log out
                </button>
              )}
            </div>
          </div>
        )}

        {section === 'dm_privacy' && (
          <div className="settings-sub-wrap">
            <div className="settings-note">
              Choose who can start a new chat with you. Existing conversations stay open unless you block the account, and wallet transfer receipts still arrive.
            </div>
            {!dmLoaded && (
              <div style={{ padding: '8px 16px', fontSize: 13, color: 'var(--ink-muted)' }}>
                Loading your message privacy settings...
              </div>
            )}
            <div style={{ padding: '10px 16px 6px', fontSize: 12, fontWeight: 700, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: 0.4 }}>
              Who can message you
            </div>
            {[
              { id: 'everyone', title: 'Everyone', sub: 'Anyone on Kruz can message you (non-mutuals can go to Requests)' },
              { id: 'verified', title: 'Verified users', sub: 'Only verified accounts and people you follow' },
              { id: 'campus', title: 'Same campus', sub: 'Only people from your campus and people you follow' },
              { id: 'following', title: 'People you follow', sub: 'Only accounts you follow can start a new chat' },
              { id: 'mutuals', title: 'Mutual followers', sub: 'Only people who follow you back' },
              { id: 'subscribers', title: 'Subscribers & following', sub: 'Active paid subscribers and people you follow' },
              { id: 'nobody', title: 'No one', sub: 'Pause all new message requests' },
            ].map((opt) => {
              const active = dmSettings.dm_policy === opt.id;
              return (
                <button
                  key={opt.id}
                  type="button"
                  disabled={dmSaving}
                  className="settings-toggle-row"
                  style={{ width: '100%', textAlign: 'left' }}
                  onClick={() => persistDmSettings({ ...dmSettings, dm_policy: opt.id as DmPrivacySettings['dm_policy'] })}
                >
                  <div style={{ minWidth: 0, paddingRight: 12 }}>
                    <div className="settings-row-title">{opt.title}</div>
                    <div className="settings-row-sub">{opt.sub}</div>
                  </div>
                  <span
                    style={{
                      width: 20,
                      height: 20,
                      borderRadius: '50%',
                      border: `2px solid ${active ? 'var(--brand)' : 'var(--border-hairline)'}`,
                      display: 'inline-flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      flexShrink: 0,
                    }}
                  >
                    {active && <span style={{ width: 10, height: 10, borderRadius: '50%', background: 'var(--brand)' }} />}
                  </span>
                </button>
              );
            })}
            <div style={{ padding: '14px 16px', borderBottom: '1px solid var(--border-hairline)' }}>
              <div className="settings-row-title">Minimum account age</div>
              <div className="settings-row-sub" style={{ marginBottom: 10 }}>
                Block new throwaway accounts from messaging you unless you follow them
              </div>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                {([
                  [0, 'Any age'],
                  [7, '7+ days'],
                  [30, '30+ days'],
                ] as const).map(([days, label]) => (
                  <button
                    key={days}
                    type="button"
                    disabled={dmSaving}
                    className={`k-filter-pill ${dmSettings.dm_min_account_age_days === days ? 'active' : ''}`}
                    onClick={() => persistDmSettings({ ...dmSettings, dm_min_account_age_days: days })}
                  >
                    {label}
                  </button>
                ))}
              </div>
            </div>
            {[
              {
                key: 'dm_route_non_mutuals_to_requests' as const,
                title: 'Filter non-mutuals to Requests',
                sub: "Review first messages from people you don't follow before they enter your inbox",
              },
              {
                key: 'dm_allow_media_in_requests' as const,
                title: 'Allow media in requests',
                sub: 'Let pending senders attach photos, videos, or voice notes before you accept',
              },
              {
                key: 'dm_read_receipts_in_requests' as const,
                title: 'Read receipts in requests',
                sub: 'Keep pending messages unseen until you accept them when turned off',
              },
            ].map((item) => (
              <div key={item.key} className="settings-toggle-row">
                <div style={{ minWidth: 0, paddingRight: 12 }}>
                  <div className="settings-row-title">{item.title}</div>
                  <div className="settings-row-sub">{item.sub}</div>
                </div>
                <button
                  type="button"
                  disabled={dmSaving}
                  className={`toggle-btn ${dmSettings[item.key] ? 'on' : ''}`}
                  onClick={() => persistDmSettings({ ...dmSettings, [item.key]: !dmSettings[item.key] })}
                  aria-label={`Toggle ${item.title}`}
                >
                  <span className="toggle-knob" />
                </button>
              </div>
            ))}
            <div style={{ padding: '14px 16px' }}>
              <div className="settings-row-title">Who can add you to groups</div>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', marginTop: 10 }}>
                {([
                  ['everyone', 'Everyone'],
                  ['following', 'Following'],
                  ['mutuals', 'Mutuals'],
                  ['nobody', 'No one'],
                ] as const).map(([id, label]) => (
                  <button
                    key={id}
                    type="button"
                    disabled={dmSaving}
                    className={`k-filter-pill ${dmSettings.dm_allow_group_invites === id ? 'active' : ''}`}
                    onClick={() => persistDmSettings({ ...dmSettings, dm_allow_group_invites: id })}
                  >
                    {label}
                  </button>
                ))}
              </div>
            </div>
          </div>
        )}

        {section === 'privacy' && (
          <div className="settings-sub-wrap">
            <div className="settings-note">
              Zero data leaves your account for connected AI agents unless you explicitly turn a permission ON.
            </div>
            {aiSwitches.map((sw) => (
              <div key={sw.key} className="settings-toggle-row">
                <div style={{ minWidth: 0, paddingRight: 12 }}>
                  <div className="settings-row-title">{AI_HUMAN_LABELS[sw.key] || sw.label}</div>
                  <div className="settings-row-sub">{sw.description}</div>
                  <div style={{ fontSize: 11, color: 'var(--ink-muted)', opacity: 0.72, marginTop: 2 }}>{sw.key}</div>
                </div>
                <button
                  className={`toggle-btn ${sw.enabled ? 'on' : ''}`}
                  onClick={() => onToggleAiSwitch(sw.key)}
                  aria-label={`Toggle ${sw.label}`}
                >
                  <span className="toggle-knob" />
                </button>
              </div>
            ))}
          </div>
        )}

        {section === 'notifications' && (
          <div className="settings-sub-wrap">
            <div className="settings-note">
              Your notification preferences sync directly to your Kruz account and apply across Android and Web.
            </div>
            {NOTIF_TOGGLE_ITEMS.map((item) => (
              <div key={item.key} className="settings-toggle-row">
                <div style={{ minWidth: 0, paddingRight: 12 }}>
                  <div className="settings-row-title">{item.title}</div>
                  <div className="settings-row-sub">{item.sub}</div>
                </div>
                <button
                  className={`toggle-btn ${notifPrefs[item.key] ? 'on' : ''}`}
                  onClick={() => onUpdateNotifPrefs?.({ ...notifPrefs, [item.key]: !notifPrefs[item.key] })}
                  aria-label={`Toggle ${item.title}`}
                >
                  <span className="toggle-knob" />
                </button>
              </div>
            ))}
            <div style={{ padding: '14px 16px', borderTop: '1px solid var(--border-hairline)', display: 'flex', flexDirection: 'column', gap: 8 }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12 }}>
                <div style={{ minWidth: 0 }}>
                  <div className="settings-row-title">Contacts &amp; Discovery</div>
                  <div className="settings-row-sub">
                    Get notified using your saved contact name when friends join Kruz. Phone numbers are hashed privately on your device.
                  </div>
                </div>
                <button
                  type="button"
                  className={`toggle-btn ${contactsSyncEnabled ? 'on' : ''}`}
                  onClick={() => {
                    const next = !contactsSyncEnabled;
                    setContactsSyncEnabled(next);
                    setContactsSyncEnabledWeb(next);
                    onToast?.(next ? 'Automatic contacts sync turned on.' : 'Automatic contacts sync turned off.');
                  }}
                  aria-label="Toggle contacts sync"
                >
                  <span className="toggle-knob" />
                </button>
              </div>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', paddingTop: 4 }}>
                <button
                  type="button"
                  className="k-pill-btn primary"
                  onClick={async () => {
                    const { isWebContactPickerSupported, pickDeviceContactsWeb } = await import('../utils/phoneContacts');
                    if (!isWebContactPickerSupported()) {
                      onToast?.('Use the Kruz mobile app to sync your full address book.');
                      return;
                    }
                    try {
                      const picked = await pickDeviceContactsWeb('+234');
                      if (picked.length === 0) {
                        onToast?.('No contacts selected.');
                        return;
                      }
                      const { syncUserContactsWeb } = await import('../services/kruzApi');
                      const res = await syncUserContactsWeb(picked);
                      onToast?.(
                        res.ok
                          ? `Synced ${res.syncedCount} contacts · ${res.matches.length} on Kruz`
                          : res.error || 'Could not sync contacts right now.',
                      );
                    } catch {
                      onToast?.('Could not read contacts right now.');
                    }
                  }}
                >
                  Sync contacts now
                </button>
                <button
                  type="button"
                  className="k-pill-btn"
                  onClick={async () => {
                    const { deleteSyncedContactsWeb } = await import('../services/kruzApi');
                    const res = await deleteSyncedContactsWeb();
                    onToast?.(res.ok ? 'Synced contacts deleted.' : res.error || 'Could not delete synced contacts.');
                  }}
                >
                  Delete synced contacts
                </button>
              </div>
            </div>
            {onSendTestNotification && (
              <div style={{ padding: '14px 16px' }}>
                <button
                  type="button"
                  className="k-pill-btn primary"
                  onClick={onSendTestNotification}
                >
                  Send test notification
                </button>
              </div>
            )}
          </div>
        )}

        {section === 'devices' && (
          <div className="settings-sub-wrap" style={{ display: 'flex', flexDirection: 'column', gap: 14, padding: '14px 16px 32px' }}>
            <div style={{ fontSize: 13, color: 'var(--ink-secondary)', lineHeight: 1.45 }}>
              Review every browser and app signed into your Kruz account. If you see a device you don&apos;t recognize, log it out immediately.
            </div>

            {sessionsLoading ? (
              <div style={{ padding: 28, textAlign: 'center', fontSize: 13.5, color: 'var(--ink-muted)' }}>
                Loading active sessions…
              </div>
            ) : (
              <>
                {activeSessions.length === 0 ? (
                  <div style={{ padding: 20, borderRadius: 14, background: 'var(--bg-card)', fontSize: 13, color: 'var(--ink-muted)', textAlign: 'center' }}>
                    No active session records yet.
                  </div>
                ) : (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                    <div style={{ fontSize: 12, fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.04em', color: 'var(--ink-muted)' }}>
                      Active devices ({activeSessions.length})
                    </div>
                    {activeSessions.map((s) => {
                      const isMobile = s.platform === 'android' || s.platform === 'ios';
                      const osStr = [s.os_name, s.os_version].filter(Boolean).join(' ');
                      const subParts = [osStr, s.browser_or_app, s.location_label, s.ip_address].filter(Boolean).join(' · ');
                      const lastActive = s.is_current
                        ? 'Active now'
                        : s.last_active_at
                          ? `Last active ${new Date(s.last_active_at).toLocaleString(undefined, { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' })}`
                          : '';
                      const busy = sessionBusyId === s.id;
                      return (
                        <div
                          key={s.id}
                          style={{
                            borderRadius: 14,
                            padding: 13,
                            background: 'var(--bg-card)',
                            border: `1px solid ${s.is_current ? 'rgba(16,185,129,0.35)' : 'var(--border-hairline)'}`,
                            display: 'flex',
                            flexDirection: 'column',
                            gap: 8,
                          }}
                        >
                          <div style={{ display: 'flex', alignItems: 'flex-start', gap: 11 }}>
                            <span
                              style={{
                                width: 38,
                                height: 38,
                                borderRadius: 12,
                                background: s.is_current ? 'rgba(16,185,129,0.14)' : 'var(--bg-subtle)',
                                color: s.is_current ? 'var(--emerald)' : 'var(--ink-secondary)',
                                display: 'inline-flex',
                                alignItems: 'center',
                                justifyContent: 'center',
                                flexShrink: 0,
                              }}
                            >
                              {isMobile ? <DeviceMobile size={20} weight="fill" /> : <Desktop size={20} weight="fill" />}
                            </span>
                            <div style={{ minWidth: 0, flex: 1 }}>
                              <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
                                <strong style={{ fontSize: 14, color: 'var(--ink-primary)' }}>{s.device_name}</strong>
                                {s.is_current && (
                                  <span style={{ fontSize: 10.5, fontWeight: 700, padding: '2px 7px', borderRadius: 99, background: 'rgba(16,185,129,0.16)', color: 'var(--emerald)' }}>
                                    This device
                                  </span>
                                )}
                                {!s.is_current && s.verified_by_user && (
                                  <span style={{ fontSize: 10.5, fontWeight: 700, padding: '2px 7px', borderRadius: 99, background: 'rgba(255,255,255,0.08)', color: 'var(--ink-secondary)' }}>
                                    Verified
                                  </span>
                                )}
                              </div>
                              {subParts && <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 2 }}>{subParts}</div>}
                              {lastActive && <div style={{ fontSize: 11.5, color: s.is_current ? 'var(--emerald)' : 'var(--ink-muted)', marginTop: 2 }}>{lastActive}</div>}
                            </div>
                          </div>
                          {!s.is_current && (
                            <div style={{ display: 'flex', alignItems: 'center', gap: 8, paddingLeft: 49 }}>
                              {!s.verified_by_user && (
                                <button
                                  type="button"
                                  disabled={busy}
                                  onClick={async () => {
                                    setSessionBusyId(s.id);
                                    const ok = await confirmLoginSession(s.id);
                                    setSessionBusyId(null);
                                    if (ok) {
                                      onToast?.('Device marked as recognized');
                                      void loadSessions();
                                    }
                                  }}
                                  style={{ fontSize: 12, fontWeight: 700, padding: '5px 11px', borderRadius: 99, border: '1px solid var(--border-hairline)', background: 'var(--bg-subtle)', color: 'var(--ink-primary)', cursor: 'pointer' }}
                                >
                                  Yes, it was me
                                </button>
                              )}
                              <button
                                type="button"
                                disabled={busy}
                                onClick={async () => {
                                  setSessionBusyId(s.id);
                                  const res = await revokeDeviceSession(s.id);
                                  setSessionBusyId(null);
                                  if (res.ok) {
                                    onToast?.('Device logged out');
                                    void loadSessions();
                                  } else {
                                    onToast?.('Could not log out device');
                                  }
                                }}
                                style={{ fontSize: 12, fontWeight: 700, padding: '5px 11px', borderRadius: 99, border: '1px solid rgba(239,68,68,0.32)', background: 'rgba(239,68,68,0.14)', color: 'var(--crimson)', cursor: 'pointer' }}
                              >
                                {busy ? 'Logging out…' : 'Log out'}
                              </button>
                            </div>
                          )}
                        </div>
                      );
                    })}
                  </div>
                )}

                <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginTop: 4 }}>
                  {activeSessions.some((s) => !s.is_current) && (
                    <button
                      type="button"
                      disabled={sessionBusyId === '__all_other__'}
                      onClick={async () => {
                        setSessionBusyId('__all_other__');
                        const res = await revokeAllOtherDeviceSessions(false);
                        setSessionBusyId(null);
                        if (res.ok) {
                          onToast?.(`Logged out ${res.revokedCount} other ${res.revokedCount === 1 ? 'device' : 'devices'}`);
                          void loadSessions();
                        }
                      }}
                      style={{
                        width: '100%',
                        padding: '11px 16px',
                        borderRadius: 12,
                        border: '1px solid rgba(239,68,68,0.35)',
                        background: 'rgba(239,68,68,0.12)',
                        color: 'var(--crimson)',
                        fontSize: 13.5,
                        fontWeight: 700,
                        cursor: 'pointer',
                      }}
                    >
                      Log out all other devices
                    </button>
                  )}
                  <button
                    type="button"
                    disabled={sessionBusyId === '__all__'}
                    onClick={async () => {
                      setSessionBusyId('__all__');
                      await revokeAllOtherDeviceSessions(true);
                      setSessionBusyId(null);
                      onToast?.('Signed out of all devices');
                      onLogout?.();
                    }}
                    style={{
                      width: '100%',
                      padding: '11px 16px',
                      borderRadius: 12,
                      border: '1px solid var(--border-hairline)',
                      background: 'var(--bg-card)',
                      color: 'var(--ink-primary)',
                      fontSize: 13.5,
                      fontWeight: 700,
                      cursor: 'pointer',
                    }}
                  >
                    Log out all devices (including this one)
                  </button>
                </div>

                {revokedSessions.length > 0 && (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginTop: 8 }}>
                    <div style={{ fontSize: 12, fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.04em', color: 'var(--ink-muted)' }}>
                      Recently logged out
                    </div>
                    {revokedSessions.slice(0, 5).map((s) => (
                      <div key={s.id} style={{ padding: '10px 12px', borderRadius: 12, background: 'var(--bg-subtle)', fontSize: 12.5, color: 'var(--ink-muted)', display: 'flex', justifyContent: 'space-between', gap: 8 }}>
                        <span style={{ minWidth: 0, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{s.device_name}</span>
                        <span style={{ flexShrink: 0 }}>
                          {s.revoked_at ? new Date(s.revoked_at).toLocaleDateString(undefined, { month: 'short', day: 'numeric' }) : 'Logged out'}
                        </span>
                      </div>
                    ))}
                  </div>
                )}
              </>
            )}
          </div>
        )}

        {section === 'display' && (
          <div className="settings-sub-wrap">
            <div style={{ padding: '14px 16px', borderBottom: '1px solid var(--border-hairline)' }}>
              <div className="settings-row-title" style={{ marginBottom: 4 }}>Appearance</div>
              <div className="settings-row-sub" style={{ marginBottom: 12 }}>Choose your preferred background contrast</div>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 8 }}>
                {(
                  [
                    { id: 'dark', label: 'Black', icon: Moon },
                    { id: 'oled', label: 'Dim', icon: Moon },
                    { id: 'light', label: 'Light', icon: Sun },
                  ] as const
                ).map(({ id, label, icon: Icon }) => (
                  <button
                    key={id}
                    className={`k-filter-pill ${theme === id ? 'active' : ''}`}
                    style={{ height: 40, justifyContent: 'center', display: 'inline-flex', alignItems: 'center', gap: 6 }}
                    onClick={() => onChangeTheme(id)}
                  >
                    <Icon size={15} weight={theme === id ? 'fill' : 'regular'} />
                    {label}
                  </button>
                ))}
              </div>
            </div>

            <div className="settings-toggle-row">
              <div style={{ minWidth: 0, paddingRight: 12 }}>
                <div className="settings-row-title">Data Saver Mode</div>
                <div className="settings-row-sub">Drops Reels to 360p & defaults VibeMatch to Voice</div>
              </div>
              <button className={`toggle-btn ${dataSaver ? 'on' : ''}`} onClick={onToggleDataSaver}>
                <span className="toggle-knob" />
              </button>
            </div>
          </div>
        )}

        {section === 'about' && (
          <div className="settings-sub-wrap">
            <div className="settings-toggle-row">
              <div>
                <div className="settings-row-title">Kruz Social</div>
                <div className="settings-row-sub">Version 1.0.0 · Working codename</div>
              </div>
              <span className="r-chip" style={{ height: 26, fontSize: 11.5 }}>v10</span>
            </div>
            <div className="settings-note">
              Shortlisted names: {BRAND.nameShortlist.slice(1).join(' · ')}. Built with zero blur shaders for crisp 60fps speed across campus devices.
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
