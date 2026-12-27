import { supabase, uploadKruzMedia } from './supabase';
import type {
  AudioSpace,
  ChatMessage,
  ChatThread,
  NotificationItem,
  PostMarketAsset,
  PostMediaItem,
  PulsePost,
  ReelItem,
  SquadPost,
  StoryGroup,
  UserProfile,
  WalletTransaction,
} from '../types';
import { EMPTY_PROFILE } from '../data/constants';

export function mapProfileRow(row: Record<string, any>): UserProfile {
  const name = String(row.display_name || row.handle || 'Kruz User').slice(0, 16);
  const handle = String(row.handle || 'kruz_user');
  const initials = name
    .split(/\s+/)
    .map((w) => w[0] || '')
    .join('')
    .slice(0, 2)
    .toUpperCase() || 'K';
  const tier = (row.account_tier || 'free') as UserProfile['subscriptionTier'];
  return {
    ...EMPTY_PROFILE,
    id: String(row.id || ''),
    name,
    handle,
    campus: String(row.campus || 'ALL'),
    department: String(row.department || ''),
    level: String(row.academic_level || ''),
    bio: String(row.bio || ''),
    location: String(row.location || ''),
    website: String(row.website || ''),
    initials,
    avatarUrl: (row.avatar_url && row.avatar_url !== 'null') ? row.avatar_url : undefined,
    bannerUrl: (row.banner_url && row.banner_url !== 'null') ? row.banner_url : undefined,
    avatarShape: (tier || 'free').startsWith('org_') ? 'square' : 'circle',
    verified: (tier || 'free') !== 'free',
    kycVerified: (tier || 'free') !== 'free',
    subscriptionTier: tier || 'free',
    affiliatedOrg: (row.affiliated_org && String(row.affiliated_org).trim() !== '' && String(row.affiliated_org).trim().toLowerCase() !== 'null')
      ? String(row.affiliated_org).trim()
      : undefined,
    followers: Number(row.followers_count || 0),
    following: Number(row.following_count || 0),
  };
}

function relativeTime(iso?: string): string {
  if (!iso) return 'now';
  const ms = Date.now() - Date.parse(iso);
  if (!Number.isFinite(ms) || ms < 60_000) return 'now';
  const mins = Math.floor(ms / 60_000);
  if (mins < 60) return `${mins}m`;
  const hrs = Math.floor(mins / 60);
  if (hrs < 24) return `${hrs}h`;
  return `${Math.floor(hrs / 24)}d`;
}

export async function fetchAllLiveData(currentUserId?: string): Promise<{
  profile: UserProfile | null;
  posts: PulsePost[];
  squadPosts: SquadPost[];
  reels: ReelItem[];
  stories: StoryGroup[];
  spaces: AudioSpace[];
  threads: ChatThread[];
  marketAssets: PostMarketAsset[];
  walletTxs: WalletTransaction[];
  notifications: NotificationItem[];
  kzBalance: number;
  lifetimeEarnedKz: number;
  streakCount: number;
  claimedToday: boolean;
}> {
  let profile: UserProfile | null = null;
  let kzBalance = 0;
  let lifetimeEarnedKz = 0;
  let streakCount = 0;
  let claimedToday = false;

  if (currentUserId) {
    const { data: prof } = await supabase.from('profiles').select('*').eq('id', currentUserId).maybeSingle();
    if (prof) {
      profile = mapProfileRow(prof);
      kzBalance = Number(prof.kz_balance || 0);
      lifetimeEarnedKz = Number(prof.lifetime_earned_kz || 0);
      streakCount = Number(prof.streak_count || 0);
      const todayUtc = new Date().toISOString().slice(0, 10);
      claimedToday = prof.last_daily_claim_date === todayUtc;
    }
  }

  const [{ data: postRows }, { data: storyRows }, { data: spaceRows }, { data: marketRows }] = await Promise.all([
    supabase
      .from('posts')
      .select('*, author:profiles!posts_author_id_fkey(*)')
      .order('created_at', { ascending: false })
      .limit(60),
    supabase
      .from('v_active_stories')
      .select('*')
      .order('created_at', { ascending: false })
      .limit(40),
    supabase
      .from('audio_spaces')
      .select('*, host:profiles!audio_spaces_host_id_fkey(*)')
      .eq('is_live', true)
      .order('started_at', { ascending: false })
      .limit(20),
    supabase.from('v_trending_markets').select('*').limit(30),
  ]);

  const posts: PulsePost[] = [];
  const squadPosts: SquadPost[] = [];
  const reels: ReelItem[] = [];

  for (const r of postRows || []) {
    const author = r.author ? mapProfileRow(r.author) : { ...EMPTY_PROFILE, id: r.author_id, name: 'Kruz User', handle: 'kruz_user' };
    const mediaList: PostMediaItem[] = Array.isArray(r.media_json) ? r.media_json : [];
    if (r.kind === 'pulse') {
      posts.push({
        id: r.id,
        author,
        timeAgo: relativeTime(r.created_at),
        category: 'for-you',
        topic: r.topic || undefined,
        tags: [],
        body: r.body || '',
        imageUrl: mediaList[0]?.url,
        mediaItems: mediaList,
        views: Number(r.views_count || 0),
        likes: Number(r.likes_count || 0),
        reposts: Number(r.reposts_count || 0),
        replies: [],
        poll: r.poll_json || undefined,
      });
    } else if (r.kind === 'squad') {
      squadPosts.push({
        id: r.id,
        community: r.community_slug || 'k/general',
        communityColor: '#FF4F04',
        author: r.anonymous_mask ? 'Anonymous' : author.handle,
        campus: r.campus || 'ALL',
        timeAgo: relativeTime(r.created_at),
        flair: r.flair || 'Discussion',
        title: r.title || '',
        body: r.body || '',
        imageUrl: mediaList[0]?.url,
        mediaItems: mediaList,
        score: Number(r.upvotes_count || 0) - Number(r.downvotes_count || 0),
        replyCount: Number(r.replies_count || 0),
        userVote: 0,
        joined: false,
        reposts: Number(r.reposts_count || 0),
        anonymousMask: Boolean(r.anonymous_mask),
        comments: [],
      });
    } else if (r.kind === 'reel') {
      reels.push({
        id: r.id,
        creator: author,
        caption: r.body || '',
        soundTitle: r.sound_title || 'Original audio',
        videoPosterUrl: mediaList[0]?.url || '',
        badgeText: r.is_live_pk ? 'LIVE PK' : 'REEL',
        category: r.is_live_pk ? 'live' : 'for-you',
        durationSec: Number(r.duration_sec || 15),
        likes: Number(r.likes_count || 0),
        comments: [],
        commentCount: Number(r.replies_count || 0),
        reposts: Number(r.reposts_count || 0),
        shares: 0,
        isLivePk: Boolean(r.is_live_pk),
      });
    }
  }

  const storyMap = new Map<string, StoryGroup>();
  for (const s of storyRows || []) {
    const gid = s.author_id;
    if (!storyMap.has(gid)) {
      const name = String(s.display_name || s.handle || 'User').slice(0, 16);
      storyMap.set(gid, {
        id: gid,
        authorName: name,
        handle: String(s.handle || 'user'),
        campus: 'ALL',
        initials: name.slice(0, 2).toUpperCase(),
        accentColor: '#2E323B',
        avatarUrl: s.avatar_url || undefined,
        verified: Boolean(s.account_tier && s.account_tier !== 'free'),
        affiliatedOrg: (s.affiliated_org && String(s.affiliated_org).trim().toLowerCase() !== 'null') ? s.affiliated_org : undefined,
        isCloseFriends: Boolean(s.is_close_friends),
        seen: false,
        slides: [],
      });
    }
    storyMap.get(gid)!.slides.push({
      id: s.id,
      type: s.slide_type || 'photo',
      mediaUrl: s.media_url || undefined,
      caption: s.caption || '',
      textOverlay: s.text_overlay || '',
      textStyle: Number(s.text_style || 0),
      campusSticker: s.location_label || undefined,
      locationStyle: Number(s.location_style || 0),
      locationOffsetX: Number(s.location_offset_x || 0),
      locationOffsetY: Number(s.location_offset_y || 0),
      musicTag: s.music_tag || undefined,
      timeAgo: relativeTime(s.created_at),
      durationMs: 5500,
    });
  }

  const spaces: AudioSpace[] = (spaceRows || []).map((sp: any) => {
    const host = sp.host ? mapProfileRow(sp.host) : EMPTY_PROFILE;
    return {
      id: sp.id,
      title: sp.title || 'Live Space',
      campus: sp.campus || 'ALL',
      hostName: host.name || 'Host',
      hostInitials: host.initials || 'H',
      hostAvatarUrl: host.avatarUrl,
      hostColor: host.accentColor,
      listeners: Number(sp.listeners_count || 1),
      topic: sp.topic || '',
      isLive: Boolean(sp.is_live),
      speakers: [],
    };
  });

  const marketAssets: PostMarketAsset[] = (marketRows || []).map((m: any) => ({
    id: m.id,
    ticker: m.ticker || 'KRUZ',
    postSnippet: m.post_snippet || '',
    authorName: m.author_name || m.author_handle || 'Creator',
    authorHandle: m.author_handle || 'user',
    authorInitials: String(m.author_name || 'K').slice(0, 2).toUpperCase(),
    authorAvatarUrl: m.author_avatar_url || undefined,
    authorColor: '#2E323B',
    authorTier: (m.author_tier || 'free'),
    affiliatedOrg: (m.affiliated_org && String(m.affiliated_org).trim().toLowerCase() !== 'null') ? m.affiliated_org : undefined,
    campus: m.campus || 'ALL',
    sharesSupply: Number(m.shares_supply || 1),
    heatScore: Number(m.heat_score || 10),
    ageHours: Math.max(0.2, (Date.now() - Date.parse(m.created_at || '')) / 3_600_000 || 1),
    priceFloorKz: Number(m.price_floor_kz || 0.1),
    change24hPct: 0,
    volumeKz: Number(m.volume_kz || 0),
    holders: Number(m.holders_count || 0),
    ownedShares: 0,
    avgEntryKz: 0,
    sparkline: [1.0, 1.0],
    views: Number(m.views_count || 0),
    category: 'campus',
    mediaUrl: Array.isArray(m.media_json) ? m.media_json[0]?.url : undefined,
    mediaCount: Array.isArray(m.media_json) ? m.media_json.length : 0,
    isVideo: Array.isArray(m.media_json) ? m.media_json[0]?.type === 'video' : false,
    traderChat: [],
  }));

  let walletTxs: WalletTransaction[] = [];
  let notifications: NotificationItem[] = [];
  let threads: ChatThread[] = [];

  if (currentUserId) {
    const [{ data: txRows }, { data: notifRows }, { data: memberRows }] = await Promise.all([
      supabase.from('wallet_transactions').select('*').eq('user_id', currentUserId).order('created_at', { ascending: false }).limit(40),
      supabase.from('notifications').select('*, actor:profiles!notifications_actor_id_fkey(*)').eq('user_id', currentUserId).order('created_at', { ascending: false }).limit(40),
      supabase.from('conversation_members').select('conversation_id, unread_count, role').eq('user_id', currentUserId),
    ]);

    walletTxs = (txRows || []).map((t: any) => ({
      id: t.id,
      title: t.title,
      subtitle: t.subtitle || '',
      amountKz: Number(t.amount_kz || 0),
      category: t.category || 'market',
      timeAgo: relativeTime(t.created_at),
      status: t.status || 'completed',
    }));

    notifications = (notifRows || []).map((n: any) => {
      const actor = n.actor ? mapProfileRow(n.actor) : null;
      const kind = (['like', 'reply', 'vibe', 'space', 'repost', 'campus'].includes(n.kind) ? n.kind : 'like') as NotificationItem['type'];
      const cat = (kind === 'repost' ? 'mention' : kind) as NotificationItem['category'];
      return {
        id: n.id,
        type: kind,
        category: cat,
        actorName: actor?.name || 'Kruz',
        actorHandle: actor?.handle || 'kruz',
        actorInitials: actor?.initials || 'K',
        actorAvatarUrl: actor?.avatarUrl,
        actorColor: actor?.accentColor || '#2E323B',
        title: n.title || '',
        body: n.body || '',
        timeAgo: relativeTime(n.created_at),
        read: Boolean(n.read_at),
        targetTab: (n.target_tab || 'pulse') as NotificationItem['targetTab'],
        targetPostId: n.target_post_id || undefined,
      };
    });

    const convIds = (memberRows || []).map((m: any) => m.conversation_id);
    if (convIds.length) {
      const [{ data: convRows }, { data: allMembers }, { data: msgRows }] = await Promise.all([
        supabase
          .from('conversations')
          .select('id,kind,title,description,rules,avatar_url,banner_url,accent_color,invite_code,is_public,members_count,created_by')
          .in('id', convIds),
        supabase
          .from('conversation_members')
          .select('conversation_id,user_id')
          .in('conversation_id', convIds),
        supabase
          .from('messages')
          .select('*')
          .in('conversation_id', convIds)
          .order('created_at', { ascending: true }),
      ]);

      const peerIds = Array.from(
        new Set(
          (allMembers || [])
            .map((am: any) => String(am.user_id))
            .filter((uid: string) => uid && uid !== currentUserId),
        ),
      );
      const profileById = new Map<string, any>();
      if (peerIds.length) {
        const { data: peerProfs } = await supabase
          .from('profiles')
          .select('id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,is_online')
          .in('id', peerIds);
        for (const pf of peerProfs || []) profileById.set(String(pf.id), pf);
      }

      const convById = new Map<string, any>((convRows || []).map((c: any) => [String(c.id), c]));
      const peersByConv = new Map<string, string[]>();
      for (const am of allMembers || []) {
        const cid = String(am.conversation_id);
        const uid = String(am.user_id);
        if (uid === currentUserId) continue;
        const arr = peersByConv.get(cid) || [];
        arr.push(uid);
        peersByConv.set(cid, arr);
      }

      const byConv = new Map<string, ChatMessage[]>();
      for (const m of msgRows || []) {
        const list = byConv.get(m.conversation_id) || [];
        list.push({
          id: m.id,
          sender: m.sender_id === currentUserId ? 'me' : 'them',
          text: m.unsent_at ? '' : (m.body || ''),
          time: new Date(m.created_at).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
          isVoiceNote: Boolean(m.is_voice_note),
          voiceDuration: m.voice_duration || undefined,
          edited: Boolean(m.edited_at),
          unsent: Boolean(m.unsent_at),
          status: m.status || 'sent',
        });
        byConv.set(m.conversation_id, list);
      }
      threads = (memberRows || []).map((m: any) => {
        const cid = String(m.conversation_id);
        const conv = convById.get(cid);
        const msgs = byConv.get(cid) || [];
        const last = msgs[msgs.length - 1];
        const isGroup = conv?.kind === 'group';
        const peerProfile = !isGroup ? profileById.get((peersByConv.get(cid) || [])[0] || '') : null;
        const displayName = isGroup
          ? String(conv?.title || 'Group chat')
          : String(peerProfile?.display_name || peerProfile?.handle || 'Conversation');
        return {
          id: cid,
          type: isGroup ? 'group' : 'dm',
          name: displayName,
          subtitle: last?.unsent ? 'Message unsent' : (last?.text || (isGroup ? String(conv?.description || 'Start chatting') : `@${peerProfile?.handle || 'user'}`)),
          initials: displayName.split(/\s+/).map((w) => w[0] || '').join('').slice(0, 2).toUpperCase() || (isGroup ? 'GC' : 'DM'),
          accentColor: isGroup ? String(conv?.accent_color || '#FF4F04') : '#2E323B',
          avatarUrl: isGroup ? (conv?.avatar_url || undefined) : (peerProfile?.avatar_url || undefined),
          bannerUrl: isGroup ? (conv?.banner_url || undefined) : undefined,
          description: isGroup ? String(conv?.description || '') : undefined,
          rules: isGroup && Array.isArray(conv?.rules) ? conv.rules.map(String) : undefined,
          inviteCode: isGroup ? (conv?.invite_code || undefined) : undefined,
          isPublic: isGroup ? Boolean(conv?.is_public) : undefined,
          isAdmin: isGroup ? (m.role === 'admin' || conv?.created_by === currentUserId) : false,
          creatorId: conv?.created_by || undefined,
          memberCount: isGroup ? Number(conv?.members_count || 1) : undefined,
          avatarShape: isGroup || String(peerProfile?.account_tier || '').startsWith('org_') ? 'square' : 'circle',
          verified: !isGroup && Boolean(peerProfile?.account_tier && peerProfile.account_tier !== 'free'),
          affiliatedOrg: !isGroup ? (peerProfile?.affiliated_org || undefined) : undefined,
          unread: Number(m.unread_count || 0),
          lastTime: last?.time || 'now',
          encrypted: !isGroup,
          online: !isGroup && Boolean(peerProfile?.is_online),
          messages: msgs,
        };
      });
    }
  }

  return {
    profile,
    posts,
    squadPosts,
    reels,
    stories: Array.from(storyMap.values()),
    spaces,
    threads,
    marketAssets,
    walletTxs,
    notifications,
    kzBalance,
    lifetimeEarnedKz,
    streakCount,
    claimedToday,
  };
}

export async function fetchCommunities(currentUserId?: string) {
  const { data: rows } = await supabase
    .from('communities')
    .select('slug,name,description,campus,accent_color,icon_url,banner_url,rules,is_private,creator_id,members_count')
    .order('members_count', { ascending: false })
    .limit(60);
  let joinedSet = new Set<string>();
  if (currentUserId) {
    const { data: mem } = await supabase.from('community_members').select('community_slug').eq('user_id', currentUserId);
    joinedSet = new Set((mem || []).map((m: any) => String(m.community_slug)));
  }
  return (rows || []).map((c: any) => ({
    slug: String(c.slug),
    name: String(c.name || c.slug),
    description: String(c.description || ''),
    rules: Array.isArray(c.rules) ? c.rules.map(String) : [],
    campus: String(c.campus || 'ALL'),
    accentColor: String(c.accent_color || '#FF4F04'),
    avatarUrl: c.icon_url || undefined,
    bannerUrl: c.banner_url || undefined,
    creatorId: c.creator_id || undefined,
    membersCount: Number(c.members_count || 0),
    joined: joinedSet.has(String(c.slug)),
    isAdmin: Boolean(currentUserId && c.creator_id === currentUserId),
    isPrivate: Boolean(c.is_private),
  }));
}

export async function updateUserProfile(userId: string, patch: Record<string, any>) {
  return supabase.from('profiles').update(patch).eq('id', userId);
}

export interface HandleCheckResult {
  handle: string;
  valid: boolean;
  available: boolean;
  reason: 'available' | 'taken' | 'reserved' | 'invalid' | 'error';
}

export async function checkHandleAvailabilityWeb(handle: string): Promise<HandleCheckResult> {
  const clean = handle.trim().replace(/^@+/, '').toLowerCase().replace(/[^a-z0-9_]/g, '');
  if (!/^[a-z0-9_]{3,24}$/.test(clean)) {
    return { handle: clean, valid: false, available: false, reason: 'invalid' };
  }
  try {
    const { data, error } = await supabase.rpc('check_handle_availability', { p_handle: clean });
    if (error || !data) {
      return { handle: clean, valid: true, available: false, reason: 'error' };
    }
    const obj = data as { handle?: string; valid?: boolean; available?: boolean; reason?: string };
    const reason = (obj.reason === 'available' || obj.reason === 'taken' || obj.reason === 'reserved' || obj.reason === 'invalid')
      ? obj.reason
      : 'error';
    return {
      handle: obj.handle || clean,
      valid: Boolean(obj.valid),
      available: Boolean(obj.available),
      reason,
    };
  } catch {
    return { handle: clean, valid: true, available: false, reason: 'error' };
  }
}

export async function suggestAvailableHandlesWeb(
  base: string,
  exclude?: string,
  limit = 5,
): Promise<string[] | null> {
  try {
    const { data, error } = await supabase.rpc('suggest_available_handles', {
      p_base: base,
      p_exclude: exclude ? exclude.trim().replace(/^@+/, '').toLowerCase() : null,
      p_limit: Math.min(8, Math.max(1, limit)),
    });
    if (error || !Array.isArray(data)) return null;
    return data.filter((x): x is string => typeof x === 'string' && x.length >= 3);
  } catch {
    return null;
  }
}

export async function checkHandleAvailableWeb(handle: string): Promise<boolean | 'error'> {
  const res = await checkHandleAvailabilityWeb(handle);
  if (res.reason === 'error') return 'error';
  return res.available;
}

export { uploadKruzMedia };
