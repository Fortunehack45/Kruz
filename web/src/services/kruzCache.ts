import type {
  AccountModerationStatus,
  AccountStatus,
  AudioSpace,
  ChatThread,
  CommunityItem,
  CreatorPublicMonetization,
  NotificationItem,
  PostMarketAsset,
  ProfileAchievementsSummary,
  PulsePost,
  ReelItem,
  SquadPost,
  StoryGroup,
  UserProfile,
} from '../types';

export interface ProfileRelationshipSnapshot {
  following: boolean;
  followsMe: boolean;
  followersCount: number;
  followingCount: number;
  postNotificationMode: 'all_posts' | 'all_posts_and_replies' | 'live_only' | 'off';
  accountStatus?: AccountStatus;
  isBanned?: boolean;
  restrictedUntil?: string;
  restrictedFeatures?: string[];
  dmAccess?: 'direct' | 'request' | 'restricted';
  dmReasonCode?: string;
  isBlocked?: boolean;
  blockedByMe?: boolean;
}

export interface KruzWebSnapshot {
  profile: UserProfile | null;
  posts: PulsePost[];
  squadPosts: SquadPost[];
  communities: CommunityItem[];
  reels: ReelItem[];
  stories: StoryGroup[];
  spaces: AudioSpace[];
  threads: ChatThread[];
  notifications: NotificationItem[];
  marketAssets: PostMarketAsset[];
  kzBalance: number;
  lifetimeEarnedKz: number;
  streakCount: number;
  claimedToday: boolean;
  moderationStatus?: AccountModerationStatus | null;
  ts: number;
}

const SNAP_PREFIX = 'kruz_web_snap_v2_';
const LAST_UID_KEY = 'kruz_last_uid';
const CACHE_TTL_MS = 5 * 60_000;

const profileCache = new Map<string, { data: UserProfile; ts: number }>();
const relCache = new Map<string, { data: ProfileRelationshipSnapshot; ts: number }>();
const monCache = new Map<string, { data: CreatorPublicMonetization | null; ts: number }>();
const achSummaryCache = new Map<string, { data: ProfileAchievementsSummary; ts: number }>();
const followingSet = new Set<string>();
const followingListeners = new Set<(handles: Set<string>) => void>();

function notifyFollowingListeners(): void {
  const snap = new Set(followingSet);
  followingListeners.forEach((cb) => cb(snap));
}

export function getFollowingHandles(): Set<string> {
  return new Set(followingSet);
}

export function isFollowingHandle(handle: string): boolean {
  const key = normHandle(handle);
  return Boolean(key) && followingSet.has(key);
}

export function setFollowingHandles(handles: string[]): void {
  followingSet.clear();
  for (const h of handles) {
    const key = normHandle(h);
    if (key) followingSet.add(key);
  }
  notifyFollowingListeners();
}

export function setFollowState(handle: string, following: boolean, followersCount?: number): void {
  const key = normHandle(handle);
  if (!key) return;
  if (following) followingSet.add(key);
  else followingSet.delete(key);
  const existing = relCache.get(key)?.data;
  relCache.set(key, {
    data: {
      following,
      followsMe: existing?.followsMe ?? false,
      followersCount: typeof followersCount === 'number' && followersCount >= 0 ? followersCount : (existing?.followersCount ?? 0),
      followingCount: existing?.followingCount ?? 0,
      postNotificationMode: existing?.postNotificationMode ?? 'off',
      accountStatus: existing?.accountStatus,
      isBanned: existing?.isBanned,
      restrictedUntil: existing?.restrictedUntil,
      restrictedFeatures: existing?.restrictedFeatures,
    },
    ts: Date.now(),
  });
  notifyFollowingListeners();
}

export function subscribeFollowingHandles(cb: (handles: Set<string>) => void): () => void {
  followingListeners.add(cb);
  return () => {
    followingListeners.delete(cb);
  };
}

function normHandle(handle: string): string {
  return String(handle || '').trim().replace(/^@+/, '').toLowerCase();
}

export function resolveEffectiveAccountStatus(input?: {
  accountStatus?: string | null;
  account_status?: string | null;
  isBanned?: boolean | null;
  is_banned?: boolean | null;
  restrictedUntil?: string | null;
  restricted_until?: string | null;
}): AccountStatus {
  if (!input) return 'active';
  const raw = String(input.accountStatus ?? input.account_status ?? 'active').toLowerCase();
  if (input.isBanned || input.is_banned || raw === 'suspended') return 'suspended';
  if (raw === 'restricted') {
    const until = input.restrictedUntil ?? input.restricted_until;
    if (until) {
      const ms = Date.parse(until);
      if (Number.isFinite(ms) && ms <= Date.now()) return 'active';
    }
    return 'restricted';
  }
  return 'active';
}

export function getCachedProfile(handle: string): UserProfile | null {
  const key = normHandle(handle);
  if (!key) return null;
  const hit = profileCache.get(key);
  if (!hit) return null;
  if (Date.now() - hit.ts > CACHE_TTL_MS) {
    profileCache.delete(key);
    return null;
  }
  return hit.data;
}

export function setCachedProfile(profile: UserProfile | null | undefined): void {
  if (!profile?.handle) return;
  const key = normHandle(profile.handle);
  if (!key) return;
  profileCache.set(key, { data: profile, ts: Date.now() });
}

export function getCachedRelationship(handle: string): ProfileRelationshipSnapshot | null {
  const key = normHandle(handle);
  if (!key) return null;
  const hit = relCache.get(key);
  if (!hit) return null;
  if (Date.now() - hit.ts > CACHE_TTL_MS) {
    relCache.delete(key);
    return null;
  }
  return hit.data;
}

export function setCachedRelationship(handle: string, rel: ProfileRelationshipSnapshot | null): void {
  const key = normHandle(handle);
  if (!key || !rel) return;
  relCache.set(key, { data: rel, ts: Date.now() });
}

export function getCachedMonetization(handle: string): CreatorPublicMonetization | null | undefined {
  const key = normHandle(handle);
  if (!key) return undefined;
  const hit = monCache.get(key);
  if (!hit) return undefined;
  if (Date.now() - hit.ts > CACHE_TTL_MS) {
    monCache.delete(key);
    return undefined;
  }
  return hit.data;
}

export function setCachedMonetization(handle: string, data: CreatorPublicMonetization | null): void {
  const key = normHandle(handle);
  if (!key) return;
  monCache.set(key, { data, ts: Date.now() });
}

export function seedProfilesFromFeeds(
  posts: PulsePost[] = [],
  squads: SquadPost[] = [],
  reels: ReelItem[] = [],
  threads: ChatThread[] = [],
): void {
  const now = Date.now();
  for (const p of posts) {
    const a = p.author;
    if (a?.handle && !profileCache.has(normHandle(a.handle))) {
      profileCache.set(normHandle(a.handle), { data: a, ts: now });
    }
  }
  for (const s of squads) {
    if (s.anonymousMask || !s.author) continue;
    const key = normHandle(s.author);
    if (!key || profileCache.has(key)) continue;
    const initials = key.slice(0, 2).toUpperCase() || 'K';
    profileCache.set(key, {
      data: {
        id: '',
        name: s.author.slice(0, 16),
        handle: s.author.replace(/^@+|^u\//, ''),
        campus: s.campus || 'ALL',
        department: '',
        level: '',
        initials,
        avatarUrl: s.authorAvatarUrl,
        accentColor: s.communityColor || '#2E323B',
        avatarShape: s.authorAvatarShape || 'circle',
        verified: Boolean(s.authorVerified),
        isGov: Boolean(s.authorIsGov),
        kycVerified: Boolean(s.authorVerified),
        subscriptionTier: s.authorIsGov ? 'gov_school' : s.authorIsOrg ? 'org_starter' : s.authorVerified ? 'premium' : 'free',
        affiliatedOrg: s.affiliatedOrg,
        affiliatedOrgAvatarUrl: s.affiliatedOrgAvatarUrl,
        bio: '',
        followers: 0,
        following: 0,
      },
      ts: now,
    });
  }
  for (const r of reels) {
    const a = r.creator;
    if (a?.handle && !profileCache.has(normHandle(a.handle))) {
      profileCache.set(normHandle(a.handle), { data: a, ts: now });
    }
  }
  for (const t of threads) {
    if (t.type === 'dm' && t.peerHandle && !profileCache.has(normHandle(t.peerHandle))) {
      profileCache.set(normHandle(t.peerHandle), {
        data: {
          id: t.peerUserId || '',
          name: t.name,
          handle: t.peerHandle,
          campus: 'ALL',
          department: '',
          level: '',
          initials: t.initials,
          avatarUrl: t.avatarUrl,
          accentColor: t.accentColor,
          avatarShape: t.avatarShape,
          verified: Boolean(t.verified),
          kycVerified: Boolean(t.verified),
          affiliatedOrg: t.affiliatedOrg,
          affiliatedOrgAvatarUrl: t.affiliatedOrgAvatarUrl,
          bio: '',
          followers: 0,
          following: 0,
        },
        ts: now,
      });
    }
  }
}

export function saveWebSnapshot(uid: string, snap: Omit<KruzWebSnapshot, 'ts'>): void {
  if (!uid || typeof globalThis.localStorage === 'undefined') return;
  try {
    globalThis.localStorage.setItem(LAST_UID_KEY, uid);
    globalThis.localStorage.setItem(
      `${SNAP_PREFIX}${uid}`,
      JSON.stringify({
        profile: snap.profile || null,
        posts: (snap.posts || []).slice(0, 30),
        squadPosts: (snap.squadPosts || []).slice(0, 30),
        communities: (snap.communities || []).slice(0, 50),
        reels: (snap.reels || []).slice(0, 15),
        stories: (snap.stories || []).slice(0, 20),
        spaces: (snap.spaces || []).slice(0, 15),
        threads: (snap.threads || []).slice(0, 30),
        notifications: (snap.notifications || []).slice(0, 40),
        marketAssets: (snap.marketAssets || []).slice(0, 25),
        kzBalance: Number(snap.kzBalance || 0),
        lifetimeEarnedKz: Number(snap.lifetimeEarnedKz || 0),
        streakCount: Number(snap.streakCount || 0),
        claimedToday: Boolean(snap.claimedToday),
        moderationStatus: snap.moderationStatus ?? null,
        ts: Date.now(),
      }),
    );
  } catch {
    // Ignore storage quota errors
  }
}

export function loadWebSnapshot(uid?: string | null): KruzWebSnapshot | null {
  if (typeof globalThis.localStorage === 'undefined') return null;
  try {
    const resolvedUid = uid || globalThis.localStorage.getItem(LAST_UID_KEY);
    if (!resolvedUid) return null;
    const raw = globalThis.localStorage.getItem(`${SNAP_PREFIX}${resolvedUid}`);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as KruzWebSnapshot;
    if (!parsed || typeof parsed !== 'object') return null;
    if (parsed.profile?.id && parsed.profile.id !== resolvedUid) return null;
    if (Array.isArray(parsed.posts)) {
      parsed.posts = parsed.posts
        .filter((p) => p && typeof p === 'object' && p.id && p.author && typeof p.author.handle === 'string')
        .map((p) => ({
          ...p,
          replies: Array.isArray(p.replies) ? p.replies : [],
        }));
    } else {
      parsed.posts = [];
    }
    return parsed;
  } catch {
    return null;
  }
}

export function getCachedAchievementsSummary(handle: string): ProfileAchievementsSummary | null {
  const key = normHandle(handle);
  if (!key) return null;
  const hit = achSummaryCache.get(key);
  if (!hit) return null;
  if (Date.now() - hit.ts > CACHE_TTL_MS) {
    achSummaryCache.delete(key);
    return null;
  }
  return hit.data;
}

export function setCachedAchievementsSummary(handle: string, summary: ProfileAchievementsSummary | null): void {
  const key = normHandle(handle);
  if (!key || !summary) return;
  achSummaryCache.set(key, { data: summary, ts: Date.now() });
}

export function clearUserCache(uid?: string | null): void {
  profileCache.clear();
  relCache.clear();
  monCache.clear();
  achSummaryCache.clear();
  followingSet.clear();
  notifyFollowingListeners();
  if (typeof globalThis.localStorage === 'undefined') return;
  try {
    if (uid) globalThis.localStorage.removeItem(`${SNAP_PREFIX}${uid}`);
    globalThis.localStorage.removeItem(LAST_UID_KEY);
    if (typeof globalThis.sessionStorage !== 'undefined' && uid) {
      globalThis.sessionStorage.removeItem(`kruz_web_snap_${uid}`);
    }
  } catch {
    // Ignore storage errors
  }
}
