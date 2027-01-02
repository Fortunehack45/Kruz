import { useMemo, useState, type ReactNode } from 'react';
import {
  ArrowLeft,
  At,
  Bell,
  Broadcast,
  CalendarBlank,
  ChatCircle,
  ChatCircleDots,
  Coins,
  GameController,
  GearSix,
  Heart,
  MapPin,
  NotePencil,
  PencilSimpleLine,
  PhoneDisconnect,
  Play,
  PushPin,
  Repeat,
  ShieldCheck,
  Sparkle,
  Trophy,
  User,
  UsersThree,
  VideoCamera,
} from '@phosphor-icons/react';
import type { NotificationItem } from '../types';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';
import { RichText } from './RichText';

type NotifFilter = 'all' | 'visits' | 'mentions' | 'replies' | 'follows' | 'wallet' | 'campus';

export interface GroupedNotification {
  key: string;
  type: string;
  items: NotificationItem[];
  uniqueActors: NotificationItem[];
  latest: NotificationItem;
  headline: string;
  preview: string;
  unread: boolean;
  isSingleTarget: boolean;
}

function groupKeyFor(n: NotificationItem): string | null {
  const t = String(n.type || '').toLowerCase();
  if (t === 'post') return 'post';
  if (t === 'like' || t === 'comment_like' || t === 'story_like') {
    const target = (n.targetPostId && n.targetPostId.trim()) || (n.body || '').trim().slice(0, 40).toLowerCase();
    return `like:${t}:${target}`;
  }
  if (t === 'repost') {
    const target = (n.targetPostId && n.targetPostId.trim()) || (n.body || '').trim().slice(0, 40).toLowerCase();
    return `repost:${target}`;
  }
  if (t === 'follow') return 'follow';
  if (t === 'contact_joined') return 'contact_joined';
  if (t === 'profile_visit') return 'profile_visit';
  if (t === 'community_post') {
    const slug = (n.targetCommunitySlug && n.targetCommunitySlug.trim()) || (n.title || '').trim().toLowerCase();
    return `community_post:${slug}`;
  }
  return null;
}

function actorLabelOf(n: NotificationItem): string {
  return (n.actorName || '').trim() || (n.actorHandle || '').trim() || 'Someone';
}

function buildGroupHeadline(type: string, items: NotificationItem[], uniqueActors: NotificationItem[]): string {
  const primary = actorLabelOf(uniqueActors[0] || items[0]);
  const second = uniqueActors[1] ? actorLabelOf(uniqueActors[1]) : '';
  const actorCount = uniqueActors.length;
  const totalCount = items.length;
  const t = type.toLowerCase();

  if (t === 'post') {
    if (actorCount <= 1) return `${totalCount} new posts from ${primary}`;
    if (actorCount === 2 && second) return `New post notifications for ${primary} and ${second}`;
    return `New post notifications for ${primary} and ${actorCount - 1} others`;
  }
  if (t === 'like' || t === 'comment_like' || t === 'story_like') {
    const noun = t === 'comment_like' ? 'reply' : t === 'story_like' ? 'story' : 'post';
    if (actorCount <= 1) return `${primary} liked ${totalCount} of your ${noun === 'reply' ? 'replies' : `${noun}s`}`;
    if (actorCount === 2 && second) return `${primary} and ${second} liked your ${noun}`;
    return `${primary} and ${actorCount - 1} others liked your ${noun}`;
  }
  if (t === 'repost') {
    if (actorCount <= 1) return `${primary} reposted ${totalCount} times`;
    if (actorCount === 2 && second) return `${primary} and ${second} reposted your post`;
    return `${primary} and ${actorCount - 1} others reposted your post`;
  }
  if (t === 'follow') {
    if (actorCount === 2 && second) return `${primary} and ${second} followed you`;
    if (actorCount > 2) return `${primary} and ${actorCount - 1} others followed you`;
    return `${primary} followed you`;
  }
  if (t === 'contact_joined') {
    if (actorCount === 2 && second) return `${primary} and ${second} joined Kruz`;
    if (actorCount > 2) return `${primary} and ${actorCount - 1} other contacts joined Kruz`;
    return items[0].title || `${primary} just joined Kruz!`;
  }
  if (t === 'profile_visit') {
    if (actorCount === 2 && second) return `${primary} and ${second} viewed your profile`;
    if (actorCount > 2) return `${primary} and ${actorCount - 1} others viewed your profile`;
    return `${primary} viewed your profile`;
  }
  if (t === 'community_post') {
    const latest = items[0];
    const commName = (latest.targetCommunitySlug && latest.targetCommunitySlug.trim())
      || (latest.title || '').replace(/^New post in\s+/i, '').trim()
      || 'Community';
    if (actorCount <= 1) return `${totalCount} new posts in ${commName}`;
    if (actorCount === 2 && second) return `New posts in ${commName} from ${primary} and ${second}`;
    return `New posts in ${commName} from ${primary} and ${actorCount - 1} others`;
  }
  return items[0].title || '';
}

export function groupNotifications(items: NotificationItem[]): GroupedNotification[] {
  const buckets = new Map<string, NotificationItem[]>();
  for (const item of items) {
    const key = groupKeyFor(item) || `single:${item.id}`;
    const existing = buckets.get(key);
    if (existing) existing.push(item);
    else buckets.set(key, [item]);
  }
  const result: GroupedNotification[] = [];
  for (const [key, list] of buckets.entries()) {
    const latest = list[0];
    const seen = new Set<string>();
    const uniqueActors: NotificationItem[] = [];
    for (const n of list) {
      const aid = (n.actorHandle || '').trim().toLowerCase() || (n.actorName || '').trim().toLowerCase() || n.id;
      if (!seen.has(aid)) {
        seen.add(aid);
        uniqueActors.push(n);
      }
    }
    const t = String(latest.type || '').toLowerCase();
    const dedupItems = t === 'follow' || t === 'profile_visit' ? uniqueActors : list;
    const isSingleTarget = (t === 'like' || t === 'comment_like' || t === 'story_like' || t === 'repost') && Boolean(latest.targetPostId);
    result.push({
      key,
      type: t,
      items: dedupItems,
      uniqueActors,
      latest,
      headline: dedupItems.length >= 2 ? buildGroupHeadline(t, dedupItems, uniqueActors) : latest.title,
      preview: latest.body || '',
      unread: list.some((i) => !i.read),
      isSingleTarget,
    });
  }
  return result;
}

interface NotificationsPageProps {
  notifications: NotificationItem[];
  onMarkAllRead: () => void;
  onMarkNotificationsRead?: (ids: string[]) => void;
  onSelectNotification: (item: NotificationItem) => void;
  onOpenProfile?: (handle: string) => void;
  onConfirmLoginSession?: (sessionId: string) => Promise<void> | void;
  onRevokeLoginSession?: (sessionId: string) => Promise<void> | void;
  onOpenSecurityDevices?: () => void;
  onOpenSettings?: () => void;
  onBack: () => void;
}

function getTypeStyle(type: string, iconSize = 10): { bg: string; icon: ReactNode } {
  const map: Record<string, { bg: string; icon: ReactNode }> = {
    like: { bg: '#F91880', icon: <Heart size={iconSize} weight="fill" color="currentColor" /> },
    story_like: { bg: '#F91880', icon: <Heart size={iconSize} weight="fill" color="currentColor" /> },
    comment_like: { bg: '#F91880', icon: <Heart size={iconSize} weight="fill" color="currentColor" /> },
    reply: { bg: '#FF5A36', icon: <ChatCircle size={iconSize} weight="fill" color="currentColor" /> },
    comment: { bg: '#FF5A36', icon: <ChatCircle size={iconSize} weight="fill" color="currentColor" /> },
    comment_reply: { bg: '#FF5A36', icon: <ChatCircle size={iconSize} weight="fill" color="currentColor" /> },
    mention: { bg: '#FF5A36', icon: <At size={iconSize} weight="bold" color="currentColor" /> },
    quote: { bg: '#22C55E', icon: <PencilSimpleLine size={iconSize} weight="bold" color="currentColor" /> },
    follow: { bg: '#1D9BF0', icon: <User size={iconSize} weight="fill" color="currentColor" /> },
    contact_joined: { bg: '#10B981', icon: <User size={iconSize} weight="fill" color="currentColor" /> },
    profile_visit: { bg: '#8B5CF6', icon: <User size={iconSize} weight="fill" color="currentColor" /> },
    message: { bg: '#6366F1', icon: <ChatCircleDots size={iconSize} weight="fill" color="currentColor" /> },
    message_reaction: { bg: '#0EA5E9', icon: <ChatCircleDots size={iconSize} weight="fill" color="currentColor" /> },
    pinned_message: { bg: '#FF5A36', icon: <PushPin size={iconSize} weight="fill" color="currentColor" /> },
    group_join: { bg: '#0EA5E9', icon: <UsersThree size={iconSize} weight="fill" color="currentColor" /> },
    community_join: { bg: '#F59E0B', icon: <UsersThree size={iconSize} weight="fill" color="currentColor" /> },
    tip: { bg: '#22C55E', icon: <Coins size={iconSize} weight="fill" color="currentColor" /> },
    transfer: { bg: '#22C55E', icon: <Coins size={iconSize} weight="fill" color="currentColor" /> },
    subscribe: { bg: '#22C55E', icon: <Coins size={iconSize} weight="fill" color="currentColor" /> },
    market_trade: { bg: '#22C55E', icon: <Coins size={iconSize} weight="fill" color="currentColor" /> },
    withdrawal: { bg: '#22C55E', icon: <Coins size={iconSize} weight="fill" color="currentColor" /> },
    kz_reward: { bg: '#F59E0B', icon: <Coins size={iconSize} weight="fill" color="currentColor" /> },
    call: { bg: '#818CF8', icon: <VideoCamera size={iconSize} weight="fill" color="currentColor" /> },
    missed_call: { bg: '#EF4444', icon: <PhoneDisconnect size={iconSize} weight="fill" color="currentColor" /> },
    game: { bg: '#FF4F04', icon: <GameController size={iconSize} weight="fill" color="currentColor" /> },
    repost: { bg: '#22C55E', icon: <Repeat size={iconSize} weight="bold" color="currentColor" /> },
    vibe: { bg: '#818CF8', icon: <VideoCamera size={iconSize} weight="fill" color="currentColor" /> },
    space: { bg: '#FF5A36', icon: <Broadcast size={iconSize} weight="fill" color="currentColor" /> },
    live: { bg: '#FF5A36', icon: <Broadcast size={iconSize} weight="fill" color="currentColor" /> },
    post: { bg: '#FF5A36', icon: <Bell size={iconSize} weight="fill" color="currentColor" /> },
    suggested_post: { bg: '#F59E0B', icon: <Sparkle size={iconSize} weight="fill" color="currentColor" /> },
    suggested: { bg: '#F59E0B', icon: <Sparkle size={iconSize} weight="fill" color="currentColor" /> },
    community_post: { bg: '#FF5A36', icon: <UsersThree size={iconSize} weight="fill" color="currentColor" /> },
    campus: { bg: '#F59E0B', icon: <MapPin size={iconSize} weight="fill" color="currentColor" /> },
    verification: { bg: '#FF4F04', icon: <ShieldCheck size={iconSize} weight="fill" color="currentColor" /> },
    affiliate: { bg: '#FF4F04', icon: <ShieldCheck size={iconSize} weight="fill" color="currentColor" /> },
    achievement: { bg: '#F59E0B', icon: <Trophy size={iconSize} weight="fill" color="currentColor" /> },
    draft_reminder: { bg: '#FF5A36', icon: <NotePencil size={iconSize} weight="fill" color="currentColor" /> },
    scheduled_published: { bg: '#22C55E', icon: <CalendarBlank size={iconSize} weight="fill" color="currentColor" /> },
    login_alert: { bg: '#FF4F04', icon: <ShieldCheck size={iconSize} weight="fill" color="currentColor" /> },
    system: { bg: '#64748B', icon: <Bell size={iconSize} weight="fill" color="currentColor" /> },
  };
  return map[type] || map.system;
}

function TypeBadge({ type }: { type: NotificationItem['type'] }) {
  const cfg = getTypeStyle(type, 10);
  return (
    <span className="notif-type-badge" style={{ background: cfg.bg, color: '#FFFFFF' }}>
      {cfg.icon}
    </span>
  );
}

/** Full-Screen Notifications Page — X-style grouped stacks in Kruz Breathe aesthetic. */
export function NotificationsPage({
  notifications,
  onMarkAllRead,
  onMarkNotificationsRead,
  onSelectNotification,
  onOpenProfile,
  onConfirmLoginSession,
  onRevokeLoginSession,
  onOpenSecurityDevices,
  onOpenSettings,
  onBack,
}: NotificationsPageProps) {
  const [filter, setFilter] = useState<NotifFilter>('all');
  const [expandedKeys, setExpandedKeys] = useState<Record<string, boolean>>({});
  const [busySessionId, setBusySessionId] = useState<string | null>(null);
  const [localResolutions, setLocalResolutions] = useState<Record<string, 'confirmed' | 'revoked'>>({});

  const openActorProfile = (e: React.MouseEvent, actor: NotificationItem) => {
    const clean = (actor.actorHandle || '').trim().replace(/^@+/, '');
    const isSystem = ['verification', 'affiliate', 'achievement', 'kz_reward', 'login_alert', 'system'].includes(actor.type);
    if (!onOpenProfile || !clean || isSystem) return;
    e.stopPropagation();
    if (!actor.read && onMarkNotificationsRead) onMarkNotificationsRead([actor.id]);
    onOpenProfile(clean);
  };

  const filtered = useMemo(() => notifications.filter((n) => {
    if (filter === 'all') return true;
    if (filter === 'visits') return n.category === 'visit' || n.type === 'profile_visit';
    if (filter === 'mentions') return n.category === 'mention' || n.type === 'mention' || n.type === 'quote';
    if (filter === 'replies') return n.category === 'reply' || n.type === 'reply' || n.type === 'comment' || n.type === 'comment_reply';
    if (filter === 'follows') return n.category === 'follow' || n.type === 'follow';
    if (filter === 'wallet') return n.category === 'wallet' || ['tip', 'transfer', 'subscribe', 'market_trade', 'withdrawal', 'kz_reward'].includes(n.type);
    return n.category === 'campus' || n.category === 'space' || ['post', 'suggested_post', 'suggested', 'community_post', 'live', 'space', 'community_join', 'campus'].includes(n.type);
  }), [notifications, filter]);

  const unreadGroups = useMemo(() => groupNotifications(filtered.filter((n) => !n.read)), [filtered]);
  const earlierGroups = useMemo(() => groupNotifications(filtered.filter((n) => n.read)), [filtered]);

  const handleGroupClick = (g: GroupedNotification) => {
    const unreadIds = g.items.filter((i) => !i.read).map((i) => i.id);
    if (unreadIds.length > 0 && onMarkNotificationsRead) onMarkNotificationsRead(unreadIds);
    if (g.items.length === 1 || g.isSingleTarget) {
      onSelectNotification(g.latest);
    } else {
      setExpandedKeys((prev) => ({ ...prev, [g.key]: !prev[g.key] }));
    }
  };

  const renderSingleRow = (n: NotificationItem, compact = false) => {
    if (n.type === 'login_alert' && !compact) {
      const meta = (n.metadata && typeof n.metadata === 'object') ? n.metadata : {};
      const sessionId = meta.session_id ? String(meta.session_id) : '';
      const deviceName = String(meta.device_name || n.body || 'New device');
      const osLabel = [meta.os_name, meta.os_version].filter(Boolean).join(' ');
      const browserOrApp = String(meta.browser_or_app || '');
      const locOrIp = [meta.location_label, meta.ip_address].filter(Boolean).join(' · ');
      const resolution = (sessionId && localResolutions[sessionId]) || String(meta.resolution || 'pending');
      const isBusy = Boolean(sessionId && busySessionId === sessionId);

      return (
        <div
          key={n.id}
          className={`notif-row ${!n.read ? 'unread' : ''}`}
          style={{ alignItems: 'flex-start', flexDirection: 'column', gap: 10, cursor: 'default' }}
        >
          <div style={{ display: 'flex', alignItems: 'flex-start', gap: 12, width: '100%' }}>
            <span
              className="notif-avatar-wrap"
              style={{
                width: 42,
                height: 42,
                borderRadius: '50%',
                background: 'rgba(255,79,4,0.16)',
                color: '#FF4F04',
                display: 'inline-flex',
                alignItems: 'center',
                justifyContent: 'center',
                flexShrink: 0,
              }}
            >
              <ShieldCheck size={22} weight="fill" />
            </span>
            <div className="notif-copy" style={{ gap: 3 }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
                <strong style={{ color: 'var(--ink-primary)', fontSize: 14.5 }}>
                  {n.title || 'New login to your Kruz account'}
                </strong>
                {!n.read && <span className="notif-unread-dot" />}
              </div>
              <div style={{ fontSize: 13.5, fontWeight: 600, color: 'var(--ink-primary)' }}>{deviceName}</div>
              {(osLabel || browserOrApp || locOrIp) && (
                <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>
                  {[osLabel, browserOrApp, locOrIp].filter(Boolean).join(' · ')}
                </div>
              )}
              <div className="notif-time">{n.timeAgo}</div>
            </div>
          </div>

          <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 8, paddingLeft: 54 }}>
            {resolution === 'confirmed' ? (
              <span style={{ fontSize: 12, fontWeight: 700, padding: '5px 11px', borderRadius: 99, background: 'rgba(16,185,129,0.14)', color: 'var(--emerald)' }}>
                Verified by you
              </span>
            ) : resolution === 'revoked' ? (
              <span style={{ fontSize: 12, fontWeight: 700, padding: '5px 11px', borderRadius: 99, background: 'rgba(239,68,68,0.14)', color: 'var(--crimson)' }}>
                Device logged out
              </span>
            ) : sessionId ? (
              <>
                <button
                  type="button"
                  disabled={isBusy}
                  onClick={async () => {
                    if (!onConfirmLoginSession) return;
                    setBusySessionId(sessionId);
                    try {
                      await onConfirmLoginSession(sessionId);
                      setLocalResolutions((prev) => ({ ...prev, [sessionId]: 'confirmed' }));
                    } finally {
                      setBusySessionId(null);
                    }
                  }}
                  style={{
                    fontSize: 12.5,
                    fontWeight: 700,
                    padding: '6px 13px',
                    borderRadius: 99,
                    background: 'var(--bg-card)',
                    border: '1px solid var(--border-hairline)',
                    color: 'var(--ink-primary)',
                    cursor: 'pointer',
                  }}
                >
                  Yes, it was me
                </button>
                <button
                  type="button"
                  disabled={isBusy}
                  onClick={async () => {
                    if (!onRevokeLoginSession) return;
                    setBusySessionId(sessionId);
                    try {
                      await onRevokeLoginSession(sessionId);
                      setLocalResolutions((prev) => ({ ...prev, [sessionId]: 'revoked' }));
                    } finally {
                      setBusySessionId(null);
                    }
                  }}
                  style={{
                    fontSize: 12.5,
                    fontWeight: 700,
                    padding: '6px 13px',
                    borderRadius: 99,
                    background: 'rgba(239,68,68,0.14)',
                    border: '1px solid rgba(239,68,68,0.32)',
                    color: 'var(--crimson)',
                    cursor: 'pointer',
                  }}
                >
                  Log out device
                </button>
              </>
            ) : null}
            {onOpenSecurityDevices && (
              <button
                type="button"
                onClick={onOpenSecurityDevices}
                style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--brand)', background: 'none', border: 'none', padding: '4px 6px', cursor: 'pointer' }}
              >
                Manage devices
              </button>
            )}
          </div>
        </div>
      );
    }

    const stripDollarTicker = (s: string) => s.replace(/\$([A-Z0-9]{2,10})/g, '$1');
    const formatGameBody = (raw: string) => {
      const m = String(raw || '').trim().match(/^\[KRUZ_GAME:[0-9a-fA-F-]+:([a-z0-9_]+)\]$/);
      if (!m) return stripDollarTicker(raw);
      const gt = m[1].toLowerCase();
      if (gt === 'chess') return 'Challenged you to a 3D Chess match';
      if (gt === 'checkers') return 'Challenged you to Checkers';
      if (gt === 'connect4') return 'Challenged you to Connect 4';
      if (gt === 'tictactoe') return 'Challenged you to Tic-Tac-Toe';
      return 'Sent a Campus Game challenge';
    };
    const isMarketSelfReceipt = n.type === 'market_trade' && (
      !(n.actorHandle || '').trim() ||
      n.title.toLowerCase().startsWith('you ') ||
      (n.metadata && (n.metadata as Record<string, unknown>).is_self_receipt === true)
    );
    const isSystemAlert = n.type === 'verification' || n.type === 'affiliate' || n.type === 'system' || isMarketSelfReceipt;
    const canOpenActor = !isSystemAlert && Boolean(onOpenProfile && (n.actorHandle || '').trim());
    const safeTitle = stripDollarTicker(n.title || '');
    const safeBody = n.body ? formatGameBody(n.body) : '';
    const isFollowGeneric = n.type === 'follow' && safeTitle.trim().toLowerCase() === 'new follower';
    const cleanTitle = isFollowGeneric
      ? ''
      : n.actorName && safeTitle.toLowerCase().startsWith(n.actorName.toLowerCase())
        ? safeTitle.slice(n.actorName.length).trim()
        : safeTitle;
    const useGutter = !compact && ['suggested_post', 'suggested', 'post', 'like', 'comment_like', 'story_like', 'follow'].includes(n.type);
    const cfg = getTypeStyle(n.type, 19);

    const isStickerNotif = Boolean(n.stickerUrl || n.mediaType?.toLowerCase() === 'sticker');
    const renderMediaSquare = (url: string, count = 1, isVideo = false, sz = 46) => (
      <div
        style={{
          position: 'relative',
          width: sz,
          height: sz,
          borderRadius: 8,
          overflow: 'hidden',
          flexShrink: 0,
          background: 'var(--bg-subtle)',
          border: '0.5px solid var(--border-hairline)',
        }}
      >
        <img
          src={url}
          alt={isVideo ? 'Video thumbnail' : 'Post media'}
          loading="lazy"
          style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }}
        />
        {isVideo && (
          <span
            style={{
              position: 'absolute',
              inset: 0,
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
              background: 'rgba(0,0,0,0.3)',
            }}
          >
            <span
              style={{
                width: 20,
                height: 20,
                borderRadius: '50%',
                background: 'rgba(0,0,0,0.62)',
                display: 'inline-flex',
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              <Play size={10} weight="fill" color="#fff" />
            </span>
          </span>
        )}
        {count > 1 && (
          <span
            style={{
              position: 'absolute',
              right: 2,
              bottom: 2,
              fontSize: 9,
              fontWeight: 800,
              lineHeight: 1.2,
              padding: '1px 3.5px',
              borderRadius: 4,
              color: '#fff',
              background: 'rgba(0,0,0,0.72)',
            }}
          >
            +{count - 1}
          </span>
        )}
      </div>
    );

    return (
      <div
        key={n.id}
        role="button"
        tabIndex={0}
        className={`notif-row ${!compact && !n.read ? 'unread' : ''} ${compact ? 'compact' : ''}`}
        onClick={() => onSelectNotification(n)}
        onKeyDown={(e) => {
          if (e.key === 'Enter' || e.key === ' ') {
            e.preventDefault();
            onSelectNotification(n);
          }
        }}
      >
        {useGutter && (
          <span className="notif-gutter-icon" style={{ color: cfg.bg }}>
            {cfg.icon}
          </span>
        )}
        {canOpenActor ? (
          <button
            type="button"
            className="notif-avatar-btn notif-avatar-wrap"
            style={{ borderRadius: n.actorIsSquare ? '9px' : '50%' }}
            onClick={(e) => openActorProfile(e, n)}
            aria-label={`View @${n.actorHandle}'s profile`}
          >
            <Avatar
              initials={n.actorInitials}
              color={n.actorColor}
              src={n.actorAvatarUrl}
              shape={n.actorIsSquare ? 'square' : 'circle'}
              size={compact ? 34 : useGutter ? 36 : 42}
            />
            {!useGutter && <TypeBadge type={n.type} />}
          </button>
        ) : (
          <div className="notif-avatar-wrap">
            <Avatar
              initials={isMarketSelfReceipt ? 'KZ' : n.actorInitials}
              color={isMarketSelfReceipt ? '#22C55E' : n.actorColor}
              src={isMarketSelfReceipt ? undefined : n.actorAvatarUrl}
              shape={n.actorIsSquare ? 'square' : 'circle'}
              size={compact ? 34 : useGutter ? 36 : 42}
            />
            {!useGutter && <TypeBadge type={n.type} />}
          </div>
        )}

        <div className="notif-copy">
          <div className="notif-line" style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 4 }}>
            <strong style={{ color: 'var(--ink-primary)' }}>{isSystemAlert ? (safeTitle || n.actorName) : n.actorName}</strong>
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
            {useGutter && <span className="notif-time">· {n.timeAgo}</span>}
          </div>
          {isStickerNotif && n.stickerUrl ? (
            <img
              src={n.stickerUrl}
              alt="Sticker"
              loading="lazy"
              style={{ width: 48, height: 48, objectFit: 'contain', borderRadius: 8, marginTop: 2, display: 'block' }}
            />
          ) : isStickerNotif ? (
            <div className="notif-body">Sticker</div>
          ) : safeBody ? (
            <div className="notif-body">
              <RichText text={safeBody} />
            </div>
          ) : null}
          {!useGutter && <div className="notif-time">{n.timeAgo}</div>}
        </div>

        {n.postMediaUrl && renderMediaSquare(n.postMediaUrl, n.postMediaCount || 1, Boolean(n.postMediaIsVideo), compact ? 40 : 46)}

        {!compact && !n.read && <span className="notif-unread-dot" />}
      </div>
    );
  };

  const renderGroup = (g: GroupedNotification, section: string) => {
    if (g.items.length < 2) return renderSingleRow(g.latest);
    const primary = g.uniqueActors[0] || g.latest;
    const shownActors = g.uniqueActors.slice(0, 6);
    const overflow = Math.max(0, g.uniqueActors.length - shownActors.length);
    const cfg = getTypeStyle(g.type, 21);
    const expanded = Boolean(expandedKeys[g.key]);
    const showExpandLink = !g.isSingleTarget && (
      !['follow', 'profile_visit'].includes(g.type) || g.uniqueActors.length > 2
    );

    return (
      <div key={`${section}:${g.key}`} className={`notif-group-block ${g.unread ? 'unread' : ''}`}>
        <div
          role="button"
          tabIndex={0}
          className="notif-row notif-grouped-row"
          onClick={() => handleGroupClick(g)}
          onKeyDown={(e) => {
            if (e.key === 'Enter' || e.key === ' ') {
              e.preventDefault();
              handleGroupClick(g);
            }
          }}
        >
          <span className="notif-gutter-icon" style={{ color: cfg.bg }}>
            {cfg.icon}
          </span>
          <div className="notif-copy" style={{ gap: 6 }}>
            <div className={`notif-avatar-stack ${shownActors.length > 4 ? 'tight' : ''}`}>
              {shownActors.map((actor) => {
                const canTap = Boolean(onOpenProfile && (actor.actorHandle || '').trim());
                return canTap ? (
                  <button
                    key={actor.id}
                    type="button"
                    className="notif-stack-item notif-avatar-btn"
                    style={{ borderRadius: actor.actorIsSquare ? '9.18px' : '50%' }}
                    onClick={(e) => openActorProfile(e, actor)}
                    aria-label={`View @${actor.actorHandle}'s profile`}
                  >
                    <Avatar
                      initials={actor.actorInitials}
                      color={actor.actorColor}
                      src={actor.actorAvatarUrl}
                      shape={actor.actorIsSquare ? 'square' : 'circle'}
                      size={32}
                    />
                  </button>
                ) : (
                  <span key={actor.id} className="notif-stack-item" style={{ borderRadius: actor.actorIsSquare ? '9.18px' : '50%' }}>
                    <Avatar
                      initials={actor.actorInitials}
                      color={actor.actorColor}
                      src={actor.actorAvatarUrl}
                      shape={actor.actorIsSquare ? 'square' : 'circle'}
                      size={32}
                    />
                  </span>
                );
              })}
              {overflow > 0 && <span className="notif-stack-more">+{overflow}</span>}
            </div>
            <div className="notif-line" style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 4 }}>
              <strong style={{ color: 'var(--ink-primary)' }}>{g.headline}</strong>
              {primary.actorVerified && (
                <VerifiedSeal
                  size={12.5}
                  variant={primary.actorIsGov ? 'gov' : primary.actorIsSquare ? 'org' : 'premium'}
                />
              )}
              {primary.affiliatedOrg && (
                <AffiliateBadge orgName={primary.affiliatedOrg} avatarUrl={primary.affiliatedOrgAvatarUrl} size={12.5} />
              )}
              <span className="notif-time" style={{ whiteSpace: 'nowrap' }}>·&nbsp;{g.latest.timeAgo}</span>
            </div>
            {g.preview && ['like', 'comment_like', 'story_like', 'repost', 'community_post'].includes(g.type) && (
              <div className="notif-body" style={{ color: 'var(--ink-muted)' }}>
                <RichText text={g.preview} />
              </div>
            )}
            {showExpandLink && (
              <span className="notif-expand-label">{expanded ? 'Hide details' : `Show all ${g.items.length}`}</span>
            )}
          </div>
          {g.isSingleTarget && g.latest.postMediaUrl && (
            <div
              style={{
                position: 'relative',
                width: 46,
                height: 46,
                borderRadius: 8,
                overflow: 'hidden',
                flexShrink: 0,
                background: 'var(--bg-subtle)',
                border: '0.5px solid var(--border-hairline)',
              }}
            >
              <img
                src={g.latest.postMediaUrl}
                alt={g.latest.postMediaIsVideo ? 'Video thumbnail' : 'Post media'}
                loading="lazy"
                style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }}
              />
              {g.latest.postMediaIsVideo && (
                <span
                  style={{
                    position: 'absolute',
                    inset: 0,
                    display: 'inline-flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    background: 'rgba(0,0,0,0.3)',
                  }}
                >
                  <Play size={12} weight="fill" color="#fff" />
                </span>
              )}
              {(g.latest.postMediaCount || 1) > 1 && (
                <span
                  style={{
                    position: 'absolute',
                    right: 2,
                    bottom: 2,
                    fontSize: 9,
                    fontWeight: 800,
                    lineHeight: 1.2,
                    padding: '1px 3.5px',
                    borderRadius: 4,
                    color: '#fff',
                    background: 'rgba(0,0,0,0.72)',
                  }}
                >
                  +{(g.latest.postMediaCount || 1) - 1}
                </span>
              )}
            </div>
          )}
          {g.unread && <span className="notif-unread-dot" />}
        </div>
        {expanded && showExpandLink && (
          <div className="notif-group-expanded">
            {g.items.map((child) => renderSingleRow(child, true))}
          </div>
        )}
      </div>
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
            {unreadGroups.length > 0 && (
              <section>
                <div className="notif-group-label">New</div>
                {unreadGroups.map((g) => renderGroup(g, 'new'))}
              </section>
            )}
            {earlierGroups.length > 0 && (
              <section>
                <div className="notif-group-label">Earlier</div>
                {earlierGroups.map((g) => renderGroup(g, 'earlier'))}
              </section>
            )}
          </>
        )}
      </div>
    </div>
  );
}
