import { useState } from 'react';
import {
  ArrowLeft,
  Bell,
  CaretRight,
  Check,
  Info,
  LockSimple,
  MagnifyingGlass,
  Moon,
  PaintBrush,
  SignOut,
  Sun,
  User,
} from '@phosphor-icons/react';
import { BRAND } from '../config/brand';
import type { AiAgentSwitch, AvatarShape, ThemeMode, UserProfile } from '../types';
import { Avatar } from './Avatar';
import { VerifiedSeal } from './Icons';

type SettingsSection = null | 'account' | 'privacy' | 'notifications' | 'display' | 'about';

const AI_HUMAN_LABELS: Record<string, string> = {
  allow_post_media: 'Post media',
  allow_account_profiles: 'Account profiles',
  allow_bio_websites: 'Bio websites',
  allow_account_mentions: 'Account mentions',
  allow_user_location: 'Campus location',
};

interface ProfileAndHubSheetProps {
  user: UserProfile;
  theme: ThemeMode;
  dataSaver: boolean;
  aiSwitches: AiAgentSwitch[];
  bookmarkedCount: number;
  onChangeTheme: (mode: ThemeMode) => void;
  onToggleDataSaver: () => void;
  onChangeAvatarShape: (shape: AvatarShape) => void;
  onToggleAiSwitch: (key: string) => void;
  onLogout?: () => void;
  onClose: () => void;
}

/** Full-Screen X-Style Settings & Privacy Page (no floating modal). */
export function ProfileAndHubSheet({
  user,
  theme,
  dataSaver,
  aiSwitches,
  bookmarkedCount,
  onChangeTheme,
  onToggleDataSaver,
  onChangeAvatarShape,
  onToggleAiSwitch,
  onLogout,
  onClose,
}: ProfileAndHubSheetProps) {
  const [section, setSection] = useState<SettingsSection>(null);
  const [query, setQuery] = useState('');
  const [notifPrefs, setNotifPrefs] = useState({
    mentions: true,
    vibe: true,
    spaces: true,
    campus: false,
  });

  const aiEnabledCount = aiSwitches.filter((s) => s.enabled).length;
  const themeLabel = theme === 'dark' ? 'Black' : theme === 'oled' ? 'Dim' : 'Light';

  const categories = [
    {
      id: 'account' as const,
      icon: User,
      title: 'Your account',
      subtitle: 'See account details, campus & avatar style',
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
      subtitle: 'Select the alerts you receive on Kruz',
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

  const visibleCategories = categories.filter(
    (c) =>
      !query.trim() ||
      c.title.toLowerCase().includes(query.toLowerCase()) ||
      c.subtitle.toLowerCase().includes(query.toLowerCase()),
  );

  const headerTitle =
    section === 'account'
      ? 'Your account'
      : section === 'privacy'
        ? 'Privacy & AI permissions'
        : section === 'notifications'
          ? 'Notifications'
          : section === 'display'
            ? 'Display & data saver'
            : section === 'about'
              ? 'Additional resources'
              : 'Settings';

  return (
    <div className="full-page-overlay">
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
              <div className="search-pill">
                <MagnifyingGlass size={16} />
                <input
                  placeholder="Search settings"
                  value={query}
                  onChange={(e) => setQuery(e.target.value)}
                />
              </div>
            </div>

            <div className="settings-list">
              {visibleCategories.map((c) => {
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
              {onLogout && !query.trim() && (
                <button
                  className="settings-row"
                  onClick={onLogout}
                  style={{ marginTop: 8, borderTop: '1px solid var(--border-hairline)' }}
                >
                  <SignOut size={22} weight="regular" color="#FF4F04" style={{ flexShrink: 0 }} />
                  <div className="settings-row-copy">
                    <div className="settings-row-title" style={{ color: '#FF4F04' }}>Log out</div>
                    <div className="settings-row-sub">Return to welcome & sign in again</div>
                  </div>
                </button>
              )}
            </div>
          </>
        )}

        {section === 'account' && (
          <div className="settings-sub-wrap">
            <div className="settings-account-card">
              <Avatar initials={user.initials} color={user.accentColor} src={user.avatarUrl} shape={user.avatarShape} size={52} />
              <div style={{ minWidth: 0 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                  <strong style={{ fontSize: 16 }}>{user.name}</strong>
                  {user.verified && <VerifiedSeal size={14} />}
                </div>
                <div style={{ fontSize: 13, color: 'var(--ink-muted)' }}>
                  @{user.handle} · {user.campus}
                </div>
                <div style={{ fontSize: 12.5, color: 'var(--ink-secondary)', marginTop: 2 }}>
                  {user.department} ({user.level}) · {bookmarkedCount} saved
                </div>
              </div>
            </div>

            <div className="settings-toggle-row">
              <div>
                <div className="settings-row-title">Avatar shape</div>
                <div className="settings-row-sub">Choose how your avatar appears across Kruz</div>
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
            {(
              [
                { key: 'mentions', title: 'Mentions & replies', sub: 'Alerts when someone replies or mentions you' },
                { key: 'vibe', title: 'VibeMatch alerts', sub: 'New matches and friend requests from calls' },
                { key: 'spaces', title: 'Live Spaces', sub: 'When people you follow start hosting audio' },
                { key: 'campus', title: 'Campus highlights', sub: 'Trending Squad threads from your campus' },
              ] as const
            ).map((item) => (
              <div key={item.key} className="settings-toggle-row">
                <div style={{ minWidth: 0, paddingRight: 12 }}>
                  <div className="settings-row-title">{item.title}</div>
                  <div className="settings-row-sub">{item.sub}</div>
                </div>
                <button
                  className={`toggle-btn ${notifPrefs[item.key] ? 'on' : ''}`}
                  onClick={() => setNotifPrefs((prev) => ({ ...prev, [item.key]: !prev[item.key] }))}
                >
                  <span className="toggle-knob" />
                </button>
              </div>
            ))}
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
