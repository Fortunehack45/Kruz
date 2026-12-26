import { Bell, MagnifyingGlass, Plus } from '@phosphor-icons/react';
import type { AppTab, UserProfile } from '../types';
import { Avatar } from './Avatar';
import { KruzWordmark } from './Icons';

interface TopBarProps {
  activeTab: AppTab;
  user: UserProfile;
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
}

export function TopBar({
  activeTab,
  user,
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
}: TopBarProps) {
  const linked = autoHide && offsetPx !== undefined;
  return (
    <header
      className={`top-bar ${autoHide ? 'auto-hide' : ''} ${linked ? 'is-linked' : ''} ${!linked && autoHide && hidden ? 'is-hidden' : ''} ${scrolled ? 'is-scrolled' : ''}`}
      style={linked ? { transform: `translateY(${-offsetPx}px)` } : undefined}
    >
      <div className="top-bar-left">
        {activeTab === 'pulse' && <KruzWordmark />}
        {activeTab === 'squads' && <span className="top-bar-title">Squads</span>}
        {activeTab === 'chat' && <span className="top-bar-title">Messages</span>}
      </div>

      <div className="top-bar-right">
        {activeTab === 'pulse' && (
          <>
            <button className="top-circle-btn" onClick={onOpenSearch} aria-label="Search Kruz">
              <MagnifyingGlass size={16} weight="bold" />
            </button>
            <button className="top-circle-btn" onClick={onOpenCompose} aria-label="Create post">
              <Plus size={18} weight="bold" />
            </button>
            <button className="top-circle-btn" onClick={onOpenNotifications} aria-label="Notifications">
              <span style={{ position: 'relative', display: 'inline-flex', width: 20, height: 20, alignItems: 'center', justifyContent: 'center' }}>
                <Bell size={18} weight="regular" />
                {unreadNotifs > 0 && <span className="badge-dot" />}
              </span>
            </button>
          </>
        )}
        {activeTab === 'squads' && (
          <>
            <button className="top-circle-btn" onClick={onOpenCompose} aria-label="Create thread">
              <Plus size={18} weight="bold" />
            </button>
            <button className="top-circle-btn" onClick={onToggleSquadSearch} aria-label="Search communities">
              <MagnifyingGlass size={17} weight="bold" />
            </button>
          </>
        )}
        <button
          onClick={onOpenDrawer}
          aria-label="Open menu"
          style={{ display: 'inline-flex', borderRadius: '50%' }}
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
