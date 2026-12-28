import { Bell, Broadcast, MagnifyingGlass, MapPin, Plus } from '@phosphor-icons/react';
import type { AppTab, UserProfile } from '../types';
import { Avatar } from './Avatar';
import { KruzWordmark } from './Icons';

interface TopBarProps {
  activeTab: AppTab;
  user: UserProfile;
  campus?: string;
  unreadNotifs: number;
  autoHide?: boolean;
  hidden?: boolean;
  scrolled?: boolean;
  offsetPx?: number;
  onOpenDrawer: () => void;
  onOpenNotifications: () => void;
  onOpenCompose: () => void;
  onOpenSearch?: () => void;
  onToggleSquadSearch?: () => void;
  onOpenCampusPicker?: () => void;
  onOpenSpaces?: () => void;
}

export function TopBar({
  activeTab,
  user,
  campus,
  unreadNotifs,
  autoHide = false,
  hidden = false,
  scrolled = false,
  offsetPx,
  onOpenDrawer,
  onOpenNotifications,
  onOpenCompose,
  onOpenSearch,
  onToggleSquadSearch,
  onOpenCampusPicker,
  onOpenSpaces,
}: TopBarProps) {
  const linked = autoHide && offsetPx !== undefined;
  return (
    <header
      className={`top-bar ${autoHide ? 'auto-hide' : ''} ${linked ? 'is-linked' : ''} ${!linked && autoHide && hidden ? 'is-hidden' : ''} ${scrolled ? 'is-scrolled' : ''}`}
      style={linked ? { transform: `translateY(${-offsetPx}px)` } : undefined}
    >
      <div className="top-bar-left">
        {activeTab === 'pulse' && (
          <>
            <span className="top-bar-mobile-only"><KruzWordmark /></span>
            <span className="top-bar-desktop-title">Home</span>
          </>
        )}
        {activeTab === 'squads' && <span className="top-bar-title">Squads</span>}
        {activeTab === 'chat' && <span className="top-bar-title">Messages</span>}
      </div>

      <div className="top-bar-right">
        {activeTab === 'pulse' && (
          <>
            {onOpenSpaces && (
              <button type="button" className="top-bar-desktop-pill" onClick={onOpenSpaces} aria-label="Live Spaces">
                <Broadcast size={14} weight="bold" color="var(--brand)" />
                <span>Spaces</span>
              </button>
            )}
            {onOpenCampusPicker && campus && (
              <button type="button" className="top-bar-desktop-pill" onClick={onOpenCampusPicker} aria-label="Switch Campus">
                <MapPin size={14} weight="bold" color="var(--brand)" />
                <span>{campus}</span>
              </button>
            )}
            <button className="top-circle-btn top-bar-mobile-only" onClick={onOpenSearch} aria-label="Search Kruz">
              <MagnifyingGlass size={16} weight="bold" />
            </button>
            <button className="top-circle-btn top-bar-mobile-only" onClick={onOpenCompose} aria-label="Create post">
              <Plus size={18} weight="bold" />
            </button>
            <button className="top-circle-btn top-bar-mobile-only" onClick={onOpenNotifications} aria-label="Notifications">
              <span style={{ position: 'relative', display: 'inline-flex', width: 20, height: 20, alignItems: 'center', justifyContent: 'center' }}>
                <Bell size={18} weight="regular" />
                {unreadNotifs > 0 && <span className="badge-dot" />}
              </span>
            </button>
          </>
        )}
        {activeTab === 'squads' && (
          <>
            <button className="top-circle-btn top-bar-mobile-only" onClick={onOpenCompose} aria-label="Create thread">
              <Plus size={18} weight="bold" />
            </button>
            <button className="top-circle-btn" onClick={onToggleSquadSearch} aria-label="Search communities">
              <MagnifyingGlass size={17} weight="bold" />
            </button>
          </>
        )}
        <button
          className="top-bar-mobile-only"
          onClick={onOpenDrawer}
          aria-label="Open menu"
          style={{ borderRadius: '50%' }}
        >
          <Avatar
            initials={user.initials}
            color={user.accentColor}
            src={user.avatarUrl}
            shape={user.avatarShape}
            size={34}
          />
        </button>
      </div>
    </header>
  );
}
