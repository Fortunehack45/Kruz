import type { AppTab } from '../types';
import { ChatGlyph, HomeGlyph, ReelsGlyph, SquadsGlyph, VibeGlyph } from './Icons';

interface BottomTabBarProps {
  activeTab: AppTab;
  unreadMessages: number;
  autoHide?: boolean;
  hidden?: boolean;
  hideFraction?: number;
  onSelectTab: (tab: AppTab) => void;
}

const TABS: { id: AppTab; label: string }[] = [
  { id: 'pulse', label: 'Home' },
  { id: 'squads', label: 'Squads' },
  { id: 'vibe', label: 'Vibe' },
  { id: 'reels', label: 'Reels' },
  { id: 'chat', label: 'Chat' },
];

export function BottomTabBar({ activeTab, unreadMessages, autoHide = false, hidden = false, hideFraction, onSelectTab }: BottomTabBarProps) {
  const isFullBleedDark = activeTab === 'reels' || activeTab === 'vibe';
  const linked = autoHide && hideFraction !== undefined;

  return (
    <nav
      className={`bottom-bar ${isFullBleedDark ? 'dark-surface' : ''} ${autoHide ? 'auto-hide' : ''} ${linked ? 'is-linked' : ''} ${!linked && autoHide && hidden ? 'is-hidden' : ''}`}
      style={linked ? { transform: `translateY(${(hideFraction * 100).toFixed(1)}%)` } : undefined}
      aria-label="Primary navigation"
    >
      {TABS.map((tab) => {
        const active = activeTab === tab.id;
        return (
          <button
            key={tab.id}
            className={`tab-btn ${active ? 'active' : ''}`}
            onClick={() => onSelectTab(tab.id)}
            aria-current={active ? 'page' : undefined}
            aria-label={tab.id === 'vibe' ? 'Vibe random video chat' : tab.label}
          >
            <span className="tab-pill-wrap">
              {tab.id === 'pulse' && <HomeGlyph active={active} size={20} />}
              {tab.id === 'squads' && <SquadsGlyph active={active} size={20} />}
              {tab.id === 'vibe' && <VibeGlyph active={active} size={21} />}
              {tab.id === 'reels' && <ReelsGlyph active={active} size={20} />}
              {tab.id === 'chat' && <ChatGlyph active={active} size={20} />}
              {tab.id === 'chat' && unreadMessages > 0 && (
                <span className="tab-badge">{unreadMessages > 99 ? '99+' : unreadMessages}</span>
              )}
            </span>
            <span className="tab-label">{tab.label}</span>
          </button>
        );
      })}
    </nav>
  );
}
