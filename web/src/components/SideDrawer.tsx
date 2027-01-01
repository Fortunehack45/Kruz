import {
  BookmarkSimple,
  Broadcast,
  CaretRight,
  ChartLineUp,
  Coins,
  Crown,
  GameController,
  GearSix,
  MapPin,
  Moon,
  NotePencil,
  Sun,
  TrendUp,
  User,
  UsersThree,
  Wallet,
} from '@phosphor-icons/react';
import type { ThemeMode, UserProfile } from '../types';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';

interface SideDrawerProps {
  user: UserProfile;
  campus: string;
  bookmarkedCount: number;
  availableNgnKobo?: number;
  rewardsActive?: boolean;
  draftsScheduledCount?: number;
  theme: ThemeMode;
  dataSaver: boolean;
  onClose: () => void;
  onOpenProfile: () => void;
  onOpenBookmarks: () => void;
  onOpenDraftsScheduled?: () => void;
  onOpenSquads: () => void;
  onOpenSpaces: () => void;
  onOpenGames?: () => void;
  onOpenPremium: () => void;
  onOpenCreatorStudio: () => void;
  onOpenMonetization?: () => void;
  onOpenPostMarket: () => void;
  onOpenWallet: () => void;
  onOpenSettings: () => void;
  onCycleCampus: () => void;
  onCycleTheme: () => void;
  onToggleDataSaver: () => void;
}

/** X-style account sidebar in Kruz Breathe aesthetic. */
export function SideDrawer({
  user,
  campus,
  bookmarkedCount,
  availableNgnKobo: _availableNgnKobo,
  rewardsActive = false,
  draftsScheduledCount = 0,
  theme,
  dataSaver,
  onClose,
  onOpenProfile,
  onOpenBookmarks,
  onOpenDraftsScheduled,
  onOpenSquads,
  onOpenSpaces,
  onOpenGames,
  onOpenPremium,
  onOpenCreatorStudio,
  onOpenMonetization,
  onOpenPostMarket,
  onOpenWallet,
  onOpenSettings,
  onCycleCampus,
  onCycleTheme,
  onToggleDataSaver,
}: SideDrawerProps) {
  return (
    <div className="drawer-backdrop" onClick={onClose}>
      <aside className="drawer-panel" onClick={(e) => e.stopPropagation()} aria-label="Account menu">
        <div className="drawer-profile">
          <div className="drawer-top-row">
            <button onClick={() => { onClose(); onOpenProfile(); }} aria-label="View profile">
              <Avatar
                initials={user.initials}
                color={user.accentColor}
                src={user.avatarUrl}
                shape={user.avatarShape}
                size={44}
              />
            </button>
          </div>

          <button style={{ textAlign: 'left', display: 'block', width: '100%' }} onClick={() => { onClose(); onOpenProfile(); }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <strong style={{ fontSize: 18, fontWeight: 800, letterSpacing: '-0.025em' }}>{user.name}</strong>
              {user.verified && <VerifiedSeal size={15} variant={user.subscriptionTier?.startsWith('org_') ? 'org' : 'premium'} />}
              {user.affiliatedOrg && <AffiliateBadge orgName={user.affiliatedOrg} avatarUrl={user.affiliatedOrgAvatarUrl} size={15} />}
            </div>
            <div style={{ fontSize: 13.5, color: 'var(--ink-muted)', marginTop: 1 }}>
              @{user.handle}
            </div>
            <div style={{ display: 'flex', gap: 14, marginTop: 12, fontSize: 13.5 }}>
              <span>
                <strong>{user.following.toLocaleString()}</strong>{' '}
                <span style={{ color: 'var(--ink-muted)' }}>Following</span>
              </span>
              <span>
                <strong>{user.followers.toLocaleString()}</strong>{' '}
                <span style={{ color: 'var(--ink-muted)' }}>Followers</span>
              </span>
            </div>
          </button>
        </div>

        <nav className="drawer-nav">
          <button className="drawer-item" onClick={() => { onClose(); onOpenProfile(); }}>
            <span className="drawer-item-left"><User size={22} weight="regular" /> Profile</span>
          </button>

          <button className="drawer-item" onClick={() => { onClose(); onOpenPremium(); }}>
            <span className="drawer-item-left"><Crown size={22} weight="regular" /> Premium</span>
            <span className={`v11-tier-badge ${user.subscriptionTier?.startsWith('org_') ? 'gold' : ''}`}>
              {user.subscriptionTier === 'free' ? 'Upgrade' : user.subscriptionTier?.startsWith('org_') ? 'Org' : 'Pro'}
            </span>
          </button>

          <button className="drawer-item" onClick={() => { onClose(); (onOpenMonetization || onOpenCreatorStudio)(); }}>
            <span className="drawer-item-left"><Coins size={22} weight="regular" /> Monetization</span>
            <span className="v11-tier-badge">{rewardsActive ? 'Active' : 'Earn'}</span>
          </button>

          <button className="drawer-item" onClick={() => { onClose(); onOpenCreatorStudio(); }}>
            <span className="drawer-item-left"><ChartLineUp size={22} weight="regular" /> Creator Studio</span>
          </button>

          <button className="drawer-item" onClick={() => { onClose(); onOpenPostMarket(); }}>
            <span className="drawer-item-left"><TrendUp size={22} weight="regular" /> Post Market</span>
          </button>

          <button className="drawer-item" onClick={() => { onClose(); onOpenWallet(); }}>
            <span className="drawer-item-left"><Wallet size={22} weight="regular" /> Wallet</span>
          </button>

          <button className="drawer-item" onClick={() => { onClose(); onOpenBookmarks(); }}>
            <span className="drawer-item-left"><BookmarkSimple size={22} weight="regular" /> Bookmarks</span>
            {bookmarkedCount > 0 && <span className="drawer-item-meta">{bookmarkedCount}</span>}
          </button>

          {onOpenDraftsScheduled && (
            <button className="drawer-item" onClick={() => { onClose(); onOpenDraftsScheduled(); }}>
              <span className="drawer-item-left"><NotePencil size={22} weight="regular" /> Drafts &amp; Scheduled</span>
              {draftsScheduledCount > 0 && <span className="drawer-item-meta">{draftsScheduledCount}</span>}
            </button>
          )}

          <button className="drawer-item" onClick={() => { onClose(); onOpenSquads(); }}>
            <span className="drawer-item-left"><UsersThree size={22} weight="regular" /> Squads</span>
          </button>

          <button className="drawer-item" onClick={() => { onClose(); onOpenSpaces(); }}>
            <span className="drawer-item-left"><Broadcast size={22} weight="regular" /> Live Spaces</span>
          </button>

          {onOpenGames && (
            <button className="drawer-item" onClick={() => { onClose(); onOpenGames(); }}>
              <span className="drawer-item-left"><GameController size={22} weight="regular" /> Campus Games</span>
              <span className="v11-tier-badge">Play</span>
            </button>
          )}

          <button className="drawer-item" onClick={() => { onClose(); onCycleCampus(); }}>
            <span className="drawer-item-left"><MapPin size={22} weight="regular" /> Campus</span>
            <span
              className="r-chip"
              style={{ display: 'inline-flex', alignItems: 'center', gap: 3, height: 26, padding: '0 10px', fontSize: 12 }}
            >
              {campus}
              <CaretRight size={11} weight="bold" />
            </span>
          </button>

          <div className="drawer-divider" />

          <button className="drawer-item secondary" onClick={() => { onClose(); onOpenSettings(); }}>
            <span className="drawer-item-left"><GearSix size={20} weight="regular" /> Settings & Privacy</span>
          </button>
        </nav>

        <div className="drawer-footer">
          <button
            className="kruz-theme-pill"
            onClick={onCycleTheme}
            aria-label="Switch theme"
            title={`Theme: ${theme === 'dark' ? 'Black' : theme === 'oled' ? 'Dim' : 'Light'}`}
          >
            <span className="kruz-theme-icon">
              {theme === 'light' ? (
                <Sun size={18} weight="regular" color="var(--ink-primary)" />
              ) : (
                <Moon size={18} weight="regular" color={theme === 'oled' ? 'var(--ink-secondary)' : 'var(--ink-primary)'} />
              )}
            </span>
          </button>

          <div style={{ display: 'inline-flex', alignItems: 'center', gap: 10 }}>
            <span style={{ fontSize: 13, fontWeight: 600, color: 'var(--ink-secondary)' }}>Data Saver</span>
            <button
              className={`toggle-btn ${dataSaver ? 'on' : ''}`}
              onClick={onToggleDataSaver}
              aria-label="Toggle Data Saver"
              aria-pressed={dataSaver}
            >
              <span className="toggle-knob" />
            </button>
          </div>
        </div>
      </aside>
    </div>
  );
}
