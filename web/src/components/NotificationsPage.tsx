import { useState, type ReactNode } from 'react';
import {
  ArrowLeft,
  At,
  Bell,
  Broadcast,
  ChatCircle,
  ChatCircleDots,
  Coins,
  GearSix,
  Heart,
  MapPin,
  PencilSimpleLine,
  PushPin,
  Repeat,
  ShieldCheck,
  User,
  UserPlus,
  UsersThree,
  VideoCamera,
} from '@phosphor-icons/react';
import type { NotificationItem } from '../types';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';

type NotifFilter = 'all' | 'visits' | 'mentions' | 'replies' | 'follows' | 'wallet' | 'campus';

interface NotificationsPageProps {
  notifications: NotificationItem[];
  onMarkAllRead: () => void;
  onSelectNotification: (item: NotificationItem) => void;
  onOpenSettings?: () => void;
  onBack: () => void;
}

function TypeBadge({ type }: { type: NotificationItem['type'] }) {
  const map: Record<string, { bg: string; icon: ReactNode }> = {
    like: { bg: '#FF5A36', icon: <Heart size={10} weight="fill" color="#FFFFFF" /> },
    story_like: { bg: '#FF5A36', icon: <Heart size={10} weight="fill" color="#FFFFFF" /> },
    comment_like: { bg: '#FF5A36', icon: <Heart size={10} weight="fill" color="#FFFFFF" /> },
    reply: { bg: '#FF5A36', icon: <ChatCircle size={10} weight="fill" color="#FFFFFF" /> },
    comment: { bg: '#FF5A36', icon: <ChatCircle size={10} weight="fill" color="#FFFFFF" /> },
    comment_reply: { bg: '#FF5A36', icon: <ChatCircle size={10} weight="fill" color="#FFFFFF" /> },
    mention: { bg: '#FF5A36', icon: <At size={10} weight="bold" color="#FFFFFF" /> },
    quote: { bg: '#22C55E', icon: <PencilSimpleLine size={10} weight="bold" color="#FFFFFF" /> },
    follow: { bg: '#3B82F6', icon: <UserPlus size={10} weight="fill" color="#FFFFFF" /> },
    profile_visit: { bg: '#8B5CF6', icon: <User size={10} weight="fill" color="#FFFFFF" /> },
    message: { bg: '#6366F1', icon: <ChatCircleDots size={10} weight="fill" color="#FFFFFF" /> },
    message_reaction: { bg: '#0EA5E9', icon: <ChatCircleDots size={10} weight="fill" color="#FFFFFF" /> },
    pinned_message: { bg: '#FF5A36', icon: <PushPin size={10} weight="fill" color="#FFFFFF" /> },
    group_join: { bg: '#0EA5E9', icon: <UsersThree size={10} weight="fill" color="#FFFFFF" /> },
    community_join: { bg: '#F59E0B', icon: <UsersThree size={10} weight="fill" color="#FFFFFF" /> },
    tip: { bg: '#22C55E', icon: <Coins size={10} weight="fill" color="#FFFFFF" /> },
    transfer: { bg: '#22C55E', icon: <Coins size={10} weight="fill" color="#FFFFFF" /> },
    subscribe: { bg: '#22C55E', icon: <Coins size={10} weight="fill" color="#FFFFFF" /> },
    market_trade: { bg: '#22C55E', icon: <Coins size={10} weight="fill" color="#FFFFFF" /> },
    withdrawal: { bg: '#22C55E', icon: <Coins size={10} weight="fill" color="#FFFFFF" /> },
    kz_reward: { bg: '#F59E0B', icon: <Coins size={10} weight="fill" color="#FFFFFF" /> },
    call: { bg: '#818CF8', icon: <VideoCamera size={10} weight="fill" color="#FFFFFF" /> },
    repost: { bg: '#22C55E', icon: <Repeat size={10} weight="bold" color="#FFFFFF" /> },
    vibe: { bg: '#818CF8', icon: <VideoCamera size={10} weight="fill" color="#FFFFFF" /> },
    space: { bg: '#FF5A36', icon: <Broadcast size={10} weight="fill" color="#FFFFFF" /> },
    live: { bg: '#FF5A36', icon: <Broadcast size={10} weight="fill" color="#FFFFFF" /> },
    post: { bg: '#F59E0B', icon: <MapPin size={10} weight="fill" color="#FFFFFF" /> },
    suggested_post: { bg: '#F59E0B', icon: <MapPin size={10} weight="fill" color="#FFFFFF" /> },
    suggested: { bg: '#F59E0B', icon: <MapPin size={10} weight="fill" color="#FFFFFF" /> },
    community_post: { bg: '#F59E0B', icon: <UsersThree size={10} weight="fill" color="#FFFFFF" /> },
    campus: { bg: '#F59E0B', icon: <MapPin size={10} weight="fill" color="#FFFFFF" /> },
    verification: { bg: '#FF4F04', icon: <ShieldCheck size={10} weight="fill" color="#FFFFFF" /> },
    affiliate: { bg: '#FF4F04', icon: <ShieldCheck size={10} weight="fill" color="#FFFFFF" /> },
    system: { bg: '#64748B', icon: <Bell size={10} weight="fill" color="#FFFFFF" /> },
  };
  const cfg = map[type] || map.system;
  return (
    <span className="notif-type-badge" style={{ background: cfg.bg }}>
      {cfg.icon}
    </span>
  );
}

/** Full-Screen Notifications Page — Kruz Breathe aesthetic. */
export function NotificationsPage({
  notifications,
  onMarkAllRead,
  onSelectNotification,
  onOpenSettings,
  onBack,
}: NotificationsPageProps) {
  const [filter, setFilter] = useState<NotifFilter>('all');

  const filtered = notifications.filter((n) => {
    if (filter === 'all') return true;
    if (filter === 'visits') return n.category === 'visit' || n.type === 'profile_visit';
    if (filter === 'mentions') return n.category === 'mention' || n.type === 'mention' || n.type === 'quote';
    if (filter === 'replies') return n.category === 'reply' || n.type === 'reply' || n.type === 'comment' || n.type === 'comment_reply';
    if (filter === 'follows') return n.category === 'follow' || n.type === 'follow';
    if (filter === 'wallet') return n.category === 'wallet' || ['tip', 'transfer', 'subscribe', 'market_trade', 'withdrawal', 'kz_reward'].includes(n.type);
    return n.category === 'campus' || n.category === 'space' || ['post', 'suggested_post', 'suggested', 'community_post', 'live', 'space', 'community_join', 'campus'].includes(n.type);
  });

  const unreadItems = filtered.filter((n) => !n.read);
  const earlierItems = filtered.filter((n) => n.read);

  const renderRow = (n: NotificationItem) => {
    const isSystemAlert = n.type === 'verification' || n.type === 'affiliate' || n.type === 'system';
    const isFollowGeneric = n.type === 'follow' && n.title.trim().toLowerCase() === 'new follower';
    const cleanTitle = isFollowGeneric
      ? ''
      : n.actorName && n.title.toLowerCase().startsWith(n.actorName.toLowerCase())
        ? n.title.slice(n.actorName.length).trim()
        : n.title;
    return (
      <button
        key={n.id}
        className={`notif-row ${!n.read ? 'unread' : ''}`}
        onClick={() => onSelectNotification(n)}
      >
        <div className="notif-avatar-wrap">
          <Avatar
            initials={n.actorInitials}
            color={n.actorColor}
            src={n.actorAvatarUrl}
            shape={n.actorIsSquare ? 'square' : 'circle'}
            size={42}
          />
          <TypeBadge type={n.type} />
        </div>

        <div className="notif-copy">
          <div className="notif-line" style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 4 }}>
            <strong style={{ color: 'var(--ink-primary)' }}>{isSystemAlert ? (n.title || n.actorName) : n.actorName}</strong>
            {!isSystemAlert && n.actorVerified && (
              <VerifiedSeal
                size={12.5}
                variant={n.actorIsGov ? 'gov' : n.actorIsSquare ? 'org' : 'premium'}
              />
            )}
            {!isSystemAlert && n.affiliatedOrg && (
              <AffiliateBadge orgName={n.affiliatedOrg} avatarUrl={n.affiliatedOrgAvatarUrl} size={12.5} />
            )}
            {!isSystemAlert && cleanTitle && <span style={{ color: 'var(--ink-secondary)' }}>{cleanTitle}</span>}
          </div>
          {n.body && <div className="notif-body">{n.body}</div>}
          <div className="notif-time">{n.timeAgo}</div>
        </div>

        {!n.read && <span className="notif-unread-dot" />}
      </button>
    );
  };

  return (
    <div className="full-page-overlay k-desktop-centered-page">
      <header className="full-page-header" style={{ borderBottom: 'none' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <button className="top-circle-btn" onClick={onBack} aria-label="Back">
            <ArrowLeft size={18} weight="bold" />
          </button>
          <span className="full-page-title">Notifications</span>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          {notifications.some((n) => !n.read) && (
            <button className="notif-mark-btn" onClick={onMarkAllRead}>
              Mark all read
            </button>
          )}
          {onOpenSettings && (
            <button className="top-circle-btn" onClick={onOpenSettings} aria-label="Notification settings">
              <GearSix size={18} weight="bold" />
            </button>
          )}
        </div>
      </header>

      <div className="k-filter-row" style={{ paddingTop: 4, paddingBottom: 10 }}>
        {(
          [
            { id: 'all', label: 'All' },
            { id: 'visits', label: 'Visits' },
            { id: 'mentions', label: 'Mentions' },
            { id: 'replies', label: 'Replies' },
            { id: 'follows', label: 'Follows' },
            { id: 'wallet', label: 'Wallet' },
            { id: 'campus', label: 'Campus' },
          ] as const
        ).map((t) => (
          <button
            key={t.id}
            className={`k-filter-pill ${filter === t.id ? 'active' : ''}`}
            onClick={() => setFilter(t.id)}
          >
            {t.label}
          </button>
        ))}
      </div>

      <div className="full-page-scroll">
        {filtered.length === 0 ? (
          <div style={{ padding: 48, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>
            Nothing here yet.
          </div>
        ) : (
          <>
            {unreadItems.length > 0 && (
              <section>
                <div className="notif-group-label">New</div>
                {unreadItems.map(renderRow)}
              </section>
            )}
            {earlierItems.length > 0 && (
              <section>
                <div className="notif-group-label">Earlier</div>
                {earlierItems.map(renderRow)}
              </section>
            )}
          </>
        )}
      </div>
    </div>
  );
}
