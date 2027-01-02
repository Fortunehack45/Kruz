import { KRUZ_SUPABASE_PUBLISHABLE_KEY, KRUZ_SUPABASE_URL, supabase, uploadKruzMedia } from './supabase';
import { friendlyError } from '../utils/friendlyError';
import { validateKruzHandle } from '../utils/handleValidation';
import { normalizeLinkPreview, type LinkPreviewData } from '../utils/linkPreview';
import {
  assemblePulseReplyTree,
  assembleReelCommentTree,
  assembleSquadCommentTree,
} from '../utils/commentTree';
import {
  getCachedProfile,
  resolveEffectiveAccountStatus,
  seedProfilesFromFeeds,
  setCachedProfile,
  setCachedRelationship,
  setFollowingHandles,
  setFollowState,
} from './kruzCache';
import type {
  AccountAppeal,
  AccountModerationStatus,
  AccountStatus,
  AchievementItem,
  AudioSpace,
  ChatMessage,
  ChatThread,
  NotificationItem,
  NotificationPrefs,
  PostMarketAsset,
  PostMediaItem,
  ProfileAchievementsSummary,
  PulsePost,
  ReelItem,
  SquadPost,
  StoryGroup,
  UserProfile,
  VibePeer,
  WalletTransaction,
} from '../types';
import { EMPTY_PROFILE } from '../data/constants';

export function assemblePulseThreads(rawPosts: PulsePost[]): PulsePost[] {
  if (!rawPosts.length) return [];
  const byId = new Map<string, PulsePost>();
  for (const p of rawPosts) byId.set(p.id, p);

  const childrenByRoot = new Map<string, Array<{ pos: number; idx: number; item: PulsePost }>>();
  const attachedIds = new Set<string>();

  for (let i = rawPosts.length - 1; i >= 0; i -= 1) {
    const post = rawPosts[i];
    const rootKey = (post.threadRootId && post.threadRootId.trim()) || (post.parentPostId && post.parentPostId.trim()) || '';
    if (!rootKey || rootKey === post.id) continue;
    const root = byId.get(rootKey);
    if (!root) continue;
    if ((root.author.handle || '').toLowerCase() !== (post.author.handle || '').toLowerCase()) continue;
    const list = childrenByRoot.get(rootKey) || [];
    list.push({ pos: Number(post.threadPosition ?? 0), idx: rawPosts.length - 1 - i, item: post });
    childrenByRoot.set(rootKey, list);
    attachedIds.add(post.id);
  }

  const out: PulsePost[] = [];
  for (const post of rawPosts) {
    if (attachedIds.has(post.id)) continue;
    const kids = childrenByRoot.get(post.id);
    if (!kids || !kids.length) {
      out.push({ ...post, threadChildren: [] });
    } else {
      kids.sort((a, b) => (a.pos !== b.pos ? a.pos - b.pos : a.idx - b.idx));
      out.push({ ...post, threadChildren: kids.map((k) => ({ ...k.item, threadChildren: [] })) });
    }
  }
  return out;
}

export function updatePulseOrThreadChild(
  posts: PulsePost[],
  targetId: string,
  transform: (post: PulsePost) => PulsePost,
): PulsePost[] {
  return posts.map((post) => {
    const nextSelf = post.id === targetId ? transform(post) : post;
    if (!nextSelf.threadChildren?.length) return nextSelf;
    let changed = false;
    const nextKids = nextSelf.threadChildren.map((child) => {
      if (child.id === targetId) {
        changed = true;
        return transform(child);
      }
      return child;
    });
    return changed ? { ...nextSelf, threadChildren: nextKids } : nextSelf;
  });
}

export function findPulseOrThreadChild(posts: PulsePost[], targetId: string): PulsePost | undefined {
  for (const post of posts) {
    if (post.id === targetId) return post;
    const child = post.threadChildren?.find((c) => c.id === targetId);
    if (child) return child;
  }
  return undefined;
}

export function findThreadRootForPost(posts: PulsePost[], postId: string): PulsePost | undefined {
  for (const post of posts) {
    if (post.id === postId) return post;
    if (post.threadChildren?.some((c) => c.id === postId)) return post;
  }
  return undefined;
}

export function removePulseOrThreadChild(posts: PulsePost[], targetId: string): PulsePost[] {
  const out: PulsePost[] = [];
  for (const post of posts) {
    if (post.id === targetId) continue;
    if (post.threadChildren?.some((c) => c.id === targetId)) {
      out.push({ ...post, threadChildren: post.threadChildren.filter((c) => c.id !== targetId) });
    } else {
      out.push(post);
    }
  }
  return out;
}

export function resolveAvatarShape(tier?: string | null, shape?: string | null): 'circle' | 'square' {
  const t = String(tier || 'free').trim().toLowerCase();
  if (!t.startsWith('org_')) return 'circle';
  const s = shape == null || String(shape).trim() === '' ? 'square' : String(shape).trim().toLowerCase();
  return s === 'square' ? 'square' : 'circle';
}

export function mapProfileRow(row: Record<string, any>): UserProfile {
  const name = String(row.display_name || row.handle || 'Kruz User').slice(0, 50);
  const handle = String(row.handle || 'kruz_user');
  const initials = name
    .split(/\s+/)
    .map((w) => w[0] || '')
    .join('')
    .slice(0, 2)
    .toUpperCase() || 'K';
  const tier = (row.account_tier || 'free') as UserProfile['subscriptionTier'];
  const effStatus: AccountStatus = resolveEffectiveAccountStatus(row);
  const restrictedFeatures = Array.isArray(row.restricted_features)
    ? row.restricted_features.map((f: any) => String(f || '').trim().toLowerCase()).filter(Boolean)
    : [];
  const profileObj: UserProfile = {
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
    avatarShape: resolveAvatarShape(tier, row.avatar_shape),
    passFinish: row.pass_finish === 'obsidian' || row.pass_finish === 'chalk' ? row.pass_finish : 'flame',
    verified: (tier || 'free') !== 'free' && effStatus !== 'suspended',
    kycVerified: (tier || 'free') !== 'free' && effStatus !== 'suspended',
    subscriptionTier: tier || 'free',
    affiliatedOrg: (effStatus === 'suspended' || (tier || 'free') === 'free') ? undefined : (
      (row.affiliated_org && String(row.affiliated_org).trim() !== '' && String(row.affiliated_org).trim().toLowerCase() !== 'null')
        ? String(row.affiliated_org).trim()
        : undefined
    ),
    affiliatedOrgAvatarUrl: (effStatus === 'suspended' || (tier || 'free') === 'free') ? undefined : (
      (row.affiliated_org_avatar_url && String(row.affiliated_org_avatar_url).trim() !== '' && String(row.affiliated_org_avatar_url).trim().toLowerCase() !== 'null')
        ? String(row.affiliated_org_avatar_url).trim()
        : undefined
    ),
    followers: effStatus === 'suspended' ? 0 : Number(row.followers_count || 0),
    following: effStatus === 'suspended' ? 0 : Number(row.following_count || 0),
    karmaScore: effStatus === 'suspended' ? 0 : Number(row.karma_score ?? row.karma ?? 0),
    joinedDate: row.created_at ? formatProfileDayMonthYear(String(row.created_at)) : undefined,
    verifiedSince: row.verified_since ? formatProfileDayMonthYear(String(row.verified_since)) : undefined,
    accountStatus: effStatus,
    isBanned: effStatus === 'suspended',
    banReason: row.ban_reason ? String(row.ban_reason) : undefined,
    restrictedUntil: row.restricted_until ? String(row.restricted_until) : undefined,
    restrictionReason: row.restriction_reason ? String(row.restriction_reason) : undefined,
    restrictedFeatures,
    suspendedAt: row.suspended_at ? String(row.suspended_at) : undefined,
  };
  return profileObj;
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
  repostedReelNotes: Record<string, string>;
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

  const [{ data: rawPostRows }, { data: dedicatedReelRows }, { data: storyRows }, { data: spaceRows }, { data: marketRows }, { data: commIconRows }, joinedCommRes, reminderRes] = await Promise.all([
    supabase
      .from('posts')
      .select('*, author:profiles!posts_author_id_fkey(*), space:audio_spaces!posts_space_id_fkey(*, host:profiles!audio_spaces_host_id_fkey(*))')
      .is('deleted_at', null)
      .order('created_at', { ascending: false })
      .limit(60),
    supabase
      .from('posts')
      .select('*, author:profiles!posts_author_id_fkey(*), space:audio_spaces!posts_space_id_fkey(*, host:profiles!audio_spaces_host_id_fkey(*))')
      .eq('kind', 'reel')
      .eq('status', 'published')
      .is('deleted_at', null)
      .order('created_at', { ascending: false })
      .limit(25),
    supabase
      .from('v_active_stories')
      .select('*')
      .order('created_at', { ascending: false })
      .limit(40),
    supabase
      .from('audio_spaces')
      .select('*, host:profiles!audio_spaces_host_id_fkey(*)')
      .order('started_at', { ascending: false })
      .limit(30),
    supabase.from('v_trending_markets').select('*').limit(30),
    supabase.from('communities').select('slug,icon_url').limit(120),
    currentUserId
      ? supabase.from('community_members').select('community_slug').eq('user_id', currentUserId)
      : Promise.resolve({ data: [] as any[] }),
    currentUserId
      ? supabase.from('space_reminders').select('space_id').eq('user_id', currentUserId)
      : Promise.resolve({ data: [] as any[] }),
  ]);
  const joinedCommSet = new Set<string>(
    ((joinedCommRes as any)?.data || []).map((m: any) => String(m.community_slug || '').toLowerCase()),
  );
  const myReminderIds = new Set<string>(
    ((reminderRes as any)?.data || []).map((r: any) => String(r.space_id || '')).filter(Boolean),
  );
  const commIconMap = new Map<string, string>();
  for (const cr of commIconRows || []) {
    const slug = String((cr as any)?.slug || '').trim().toLowerCase();
    const icon = (cr as any)?.icon_url ? String((cr as any).icon_url).trim() : '';
    if (slug && icon && icon.toLowerCase() !== 'null') {
      commIconMap.set(slug, icon);
      if (slug.startsWith('k/')) commIconMap.set(slug.slice(2), icon);
      else commIconMap.set(`k/${slug}`, icon);
    }
  }

  const seenPostIds = new Set<string>();
  const postRows: any[] = [];
  for (const r of [...(rawPostRows || []), ...(dedicatedReelRows || [])]) {
    const rid = r?.id ? String(r.id) : '';
    if (!rid || seenPostIds.has(rid)) continue;
    seenPostIds.add(rid);
    postRows.push(r);
  }
  const rawPostsById = new Map<string, any>();
  for (const r of postRows || []) {
    if (r?.id) rawPostsById.set(String(r.id), r);
  }
  const missingQuotedPostIds = new Set<string>();
  const missingThreadRootIds = new Set<string>();
  const pulseRootIds = new Set<string>();
  const quotedCommentIds = new Set<string>();
  const quotesCountByPostId = new Map<string, number>();
  for (const r of postRows || []) {
    if (r?.kind === 'pulse' || !r?.kind) {
      if (r?.thread_root_id) {
        const rid = String(r.thread_root_id);
        if (!rawPostsById.has(rid)) missingThreadRootIds.add(rid);
        pulseRootIds.add(rid);
      } else if (r?.parent_post_id) {
        const pid = String(r.parent_post_id);
        if (!rawPostsById.has(pid)) missingThreadRootIds.add(pid);
        pulseRootIds.add(pid);
      } else if (r?.id) {
        pulseRootIds.add(String(r.id));
      }
    }
    if (r?.quoted_post_id) {
      const qpid = String(r.quoted_post_id);
      quotesCountByPostId.set(qpid, (quotesCountByPostId.get(qpid) ?? 0) + 1);
      if (!rawPostsById.has(qpid)) missingQuotedPostIds.add(qpid);
    }
    if (r?.quoted_comment_id) {
      quotedCommentIds.add(String(r.quoted_comment_id));
    }
  }

  const [
    extraThreadRootsRes,
    threadChildrenRes,
    missingQuotedPostsRes,
    quotedCommentsRes,
    engRes,
    svRes,
    pvRes,
    cEngRes,
    myStoryViewsRes,
  ] = await Promise.all([
    missingThreadRootIds.size
      ? supabase
          .from('posts')
          .select('*, author:profiles!posts_author_id_fkey(*)')
          .in('id', Array.from(missingThreadRootIds))
          .is('deleted_at', null)
          .eq('status', 'published')
      : Promise.resolve({ data: [] as any[] }),
    pulseRootIds.size
      ? supabase
          .from('posts')
          .select('*, author:profiles!posts_author_id_fkey(*)')
          .in('thread_root_id', Array.from(pulseRootIds).slice(0, 60))
          .is('deleted_at', null)
          .eq('status', 'published')
          .order('thread_position', { ascending: true })
          .order('created_at', { ascending: true })
      : Promise.resolve({ data: [] as any[] }),
    missingQuotedPostIds.size
      ? supabase.from('posts').select('*, author:profiles!posts_author_id_fkey(*), space:audio_spaces!posts_space_id_fkey(*, host:profiles!audio_spaces_host_id_fkey(*))').in('id', Array.from(missingQuotedPostIds))
      : Promise.resolve({ data: [] as any[] }),
    quotedCommentIds.size
      ? supabase
          .from('post_comments')
          .select('id,post_id,author_id,body,media_url,created_at,author:profiles!post_comments_author_id_fkey(id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url),post:posts!post_comments_post_id_fkey(id,kind,community_slug)')
          .in('id', Array.from(quotedCommentIds))
      : Promise.resolve({ data: [] as any[] }),
    currentUserId
      ? supabase.from('post_engagements').select('post_id,kind,note').eq('user_id', currentUserId)
      : Promise.resolve({ data: [] as any[] }),
    currentUserId
      ? supabase.from('squad_votes').select('post_id,vote').eq('user_id', currentUserId)
      : Promise.resolve({ data: [] as any[] }),
    currentUserId
      ? supabase.from('poll_votes').select('post_id,option_id').eq('user_id', currentUserId)
      : Promise.resolve({ data: [] as any[] }),
    currentUserId
      ? supabase.from('comment_engagements').select('comment_id,kind').eq('user_id', currentUserId)
      : Promise.resolve({ data: [] as any[] }),
    currentUserId
      ? supabase.from('story_views').select('story_id,liked').eq('viewer_id', currentUserId)
      : Promise.resolve({ data: [] as any[] }),
  ]);

  const mergedPostRows: any[] = [...(postRows || [])];
  for (const extra of [...(extraThreadRootsRes.data || []), ...(threadChildrenRes.data || [])]) {
    if (extra?.id && !rawPostsById.has(String(extra.id))) {
      rawPostsById.set(String(extra.id), extra);
      mergedPostRows.push(extra);
    }
  }
  const mergedPostIds = Array.from(new Set(mergedPostRows.map((r: any) => String(r?.id || '')).filter(Boolean)));
  const commentRes = mergedPostIds.length
    ? await supabase
        .from('post_comments')
        .select('id,post_id,author_id,parent_comment_id,body,media_url,link_preview_json,likes_count,reposts_count,bookmarks_count,quotes_count,anonymous_mask,created_at,edited_at,edit_count,author:profiles!post_comments_author_id_fkey(id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url)')
        .in('post_id', mergedPostIds.slice(0, 100))
        .order('created_at', { ascending: true })
    : { data: [] as any[] };

  const commentsByPost = new Map<string, any[]>();
  for (const c of commentRes.data || []) {
    const pid = String(c.post_id);
    const arr = commentsByPost.get(pid) || [];
    arr.push(c);
    commentsByPost.set(pid, arr);
  }
  for (const qr of missingQuotedPostsRes.data || []) {
    if (qr?.id) rawPostsById.set(String(qr.id), qr);
  }
  const quotedCommentsById = new Map<string, any>();
  for (const qc of quotedCommentsRes.data || []) {
    if (qc?.id) quotedCommentsById.set(String(qc.id), qc);
  }

  const likedPosts = new Set<string>();
  const repostedPosts = new Set<string>();
  const bookmarkedPosts = new Set<string>();
  const repostedReelNotes: Record<string, string> = {};
  for (const e of engRes.data || []) {
    const pid = String(e.post_id);
    if (e.kind === 'like') likedPosts.add(pid);
    else if (e.kind === 'repost') {
      repostedPosts.add(pid);
      repostedReelNotes[pid] = typeof (e as any).note === 'string' ? String((e as any).note) : '';
    }
    else if (e.kind === 'bookmark') bookmarkedPosts.add(pid);
  }
  const squadVoteMap = new Map<string, 1 | -1>();
  for (const sv of svRes.data || []) {
    if (sv.vote === 1 || sv.vote === -1) squadVoteMap.set(String(sv.post_id), sv.vote);
  }
  const pollVoteMap = new Map<string, string>();
  for (const pv of pvRes.data || []) {
    if (pv.option_id) pollVoteMap.set(String(pv.post_id), String(pv.option_id));
  }
  const likedComments = new Set<string>();
  const repostedComments = new Set<string>();
  const bookmarkedComments = new Set<string>();
  for (const ce of cEngRes.data || []) {
    const cid = String(ce.comment_id);
    if (ce.kind === 'like') likedComments.add(cid);
    else if (ce.kind === 'repost') repostedComments.add(cid);
    else if (ce.kind === 'bookmark') bookmarkedComments.add(cid);
  }
  const viewedStoryIds = new Set<string>();
  const likedStoryIds = new Set<string>();
  for (const sv of myStoryViewsRes.data || []) {
    const sid = String(sv.story_id);
    viewedStoryIds.add(sid);
    if (sv.liked) likedStoryIds.add(sid);
  }

  const buildQuotedFromPost = (qr: any): PulsePost['quotedPost'] => {
    const qa = qr.author ? mapProfileRow(qr.author) : { ...EMPTY_PROFILE, id: qr.author_id, name: 'Kruz User', handle: 'kruz_user' };
    const qMedia: PostMediaItem[] = Array.isArray(qr.media_json)
      ? qr.media_json.map((m: any) => ({
          url: String(m.url || ''),
          type: m.type === 'video' || /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(String(m.url || '')) ? 'video' : 'image',
          thumbnailUrl: m.thumbnail_url || m.poster_url || m.cover_url || undefined,
        }))
      : [];
    const qAuthorSuspended = qa.accountStatus === 'suspended' || Boolean(qa.isBanned);
    const qDeleted = Boolean(qr.deleted_at);
    return {
      id: String(qr.id),
      authorName: qDeleted ? 'Deleted post' : qAuthorSuspended ? 'Suspended account' : qa.name,
      handle: qDeleted ? '' : qa.handle,
      campus: String(qr.campus || qa.campus || 'ALL'),
      avatarUrl: qDeleted || qAuthorSuspended ? undefined : qa.avatarUrl,
      avatarShape: qa.avatarShape,
      initials: qa.initials,
      accentColor: qa.accentColor,
      verified: qDeleted || qAuthorSuspended ? false : qa.verified,
      isGov: qDeleted || qAuthorSuspended ? false : qa.isGov,
      affiliatedOrg: qDeleted || qAuthorSuspended ? undefined : qa.affiliatedOrg,
      affiliatedOrgAvatarUrl: qDeleted || qAuthorSuspended ? undefined : qa.affiliatedOrgAvatarUrl,
      timeAgo: qDeleted ? '' : relativeTime(qr.created_at),
      imageUrl: qDeleted || qAuthorSuspended ? undefined : qMedia[0]?.url,
      mediaItems: qDeleted || qAuthorSuspended ? [] : qMedia,
      space: qDeleted || qAuthorSuspended || !qr.space ? undefined : mapSpaceRow(qr.space, myReminderIds),
      body: qDeleted || qAuthorSuspended ? '' : String(qr.body || ''),
      authorSuspended: qAuthorSuspended,
      isDeleted: qDeleted,
      deletedReason: qr.deleted_reason
        ? (String(qr.deleted_reason).toLowerCase() as 'author' | 'moderator' | 'suspended' | 'system' | 'not_found')
        : undefined,
    };
  };

  const buildQuotedFromComment = (qc: any): PulsePost['quotedPost'] => {
    const qa = qc.author ? mapProfileRow(qc.author) : { ...EMPTY_PROFILE, id: qc.author_id, name: 'Kruz User', handle: 'kruz_user' };
    return {
      id: String(qc.id),
      authorName: qa.name,
      handle: qa.handle,
      campus: qa.campus || 'ALL',
      avatarUrl: qa.avatarUrl,
      avatarShape: qa.avatarShape,
      initials: qa.initials,
      accentColor: qa.accentColor,
      verified: qa.verified,
      isGov: qa.isGov,
      affiliatedOrg: qa.affiliatedOrg,
      affiliatedOrgAvatarUrl: qa.affiliatedOrgAvatarUrl,
      timeAgo: relativeTime(qc.created_at),
      imageUrl: qc.media_url || undefined,
      body: String(qc.body || ''),
      isComment: true,
      parentPostId: qc.post_id ? String(qc.post_id) : undefined,
      parentPostKind:
        qc.post?.kind === 'squad' || qc.post?.kind === 'reel' || qc.post?.kind === 'pulse'
          ? qc.post.kind
          : undefined,
      parentCommunitySlug: qc.post?.community_slug ? String(qc.post.community_slug) : undefined,
    };
  };

  const posts: PulsePost[] = [];
  const squadPosts: SquadPost[] = [];
  const reels: ReelItem[] = [];

  for (const r of mergedPostRows) {
    if (r?.deleted_at || (r?.status && r.status !== 'published')) continue;
    const author = r.author ? mapProfileRow(r.author) : { ...EMPTY_PROFILE, id: r.author_id, name: 'Kruz User', handle: 'kruz_user' };
    if (author.accountStatus === 'suspended' || author.isBanned) continue;
    const mediaList: PostMediaItem[] = Array.isArray(r.media_json)
      ? r.media_json.map((m: any) => ({
          url: String(m.url || ''),
          type: m.type === 'video' || /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(String(m.url || '')) ? 'video' : 'image',
          thumbnailUrl: m.thumbnail_url || m.poster_url || m.cover_url || undefined,
          durationLabel: m.duration_label || undefined,
          alt: m.alt || undefined,
        }))
      : [];
    const rawComments = commentsByPost.get(String(r.id)) || [];
    if (r.kind === 'pulse') {
      const replyItems = assemblePulseReplyTree(
        rawComments.map((c: any) => {
          const isAnonC = Boolean(c.anonymous_mask);
          const cAuthorId = String(c.author_id || '');
          const ca = !isAnonC && c.author ? mapProfileRow(c.author) : { ...EMPTY_PROFILE, id: (!isAnonC || (currentUserId && cAuthorId === currentUserId)) ? cAuthorId : '', name: 'Anonymous', handle: 'anonymous', initials: '?', accentColor: '#2C2C32', avatarUrl: undefined, avatarShape: 'circle' as const, verified: false, isGov: false, affiliatedOrg: undefined, affiliatedOrgAvatarUrl: undefined };
          const cid = String(c.id);
          return {
            parentId: c.parent_comment_id ? String(c.parent_comment_id) : null,
            item: {
              id: cid,
              authorId: !isAnonC || (currentUserId && cAuthorId === currentUserId) ? cAuthorId : '',
              author: {
                name: isAnonC ? 'Anonymous' : ca.name,
                handle: isAnonC ? 'anonymous' : ca.handle,
                campus: ca.campus,
                initials: isAnonC ? '?' : ca.initials,
                avatarUrl: isAnonC ? undefined : ca.avatarUrl,
                accentColor: isAnonC ? '#2C2C32' : ca.accentColor,
                avatarShape: isAnonC ? 'circle' : ca.avatarShape,
                verified: !isAnonC && ca.verified,
                isGov: !isAnonC && ca.isGov,
                affiliatedOrg: isAnonC ? undefined : ca.affiliatedOrg,
                affiliatedOrgAvatarUrl: isAnonC ? undefined : ca.affiliatedOrgAvatarUrl,
              },
              body: String(c.body || ''),
              timeAgo: relativeTime(c.created_at),
              createdAt: c.created_at || undefined,
              imageUrl: c.media_url ? String(c.media_url) : undefined,
              mediaItems: c.media_url ? [{ url: String(c.media_url), type: 'image' }] : undefined,
              linkPreview: normalizeLinkPreview(c.link_preview_json),
              likes: Number(c.likes_count || 0),
              liked: likedComments.has(cid),
              reposts: Number(c.reposts_count || 0),
              reposted: repostedComments.has(cid),
              quotes: Number(c.quotes_count || 0),
              bookmarks: Number(c.bookmarks_count || 0),
              bookmarked: bookmarkedComments.has(cid),
              editedAt: c.edited_at || undefined,
              editCount: Number(c.edit_count || 0),
              anonymousMask: isAnonC,
              replies: [],
            },
          };
        }),
      );
      const quoted = r.quoted_comment_id && quotedCommentsById.has(String(r.quoted_comment_id))
        ? buildQuotedFromComment(quotedCommentsById.get(String(r.quoted_comment_id)))
        : r.quoted_post_id && rawPostsById.has(String(r.quoted_post_id))
          ? buildQuotedFromPost(rawPostsById.get(String(r.quoted_post_id)))
          : undefined;
      const pid = String(r.id);
      const pollObj = r.poll_json
        ? { ...r.poll_json, userVotedId: pollVoteMap.get(pid) || r.poll_json.userVotedId }
        : undefined;
      const embeddedSpace = r.space ? mapSpaceRow(r.space, myReminderIds) : undefined;
      posts.push({
        id: r.id,
        author,
        timeAgo: relativeTime(r.created_at),
        createdAt: r.created_at || undefined,
        category: 'for-you',
        topic: r.topic || undefined,
        tags: [],
        body: r.body || '',
        imageUrl: mediaList[0]?.url,
        mediaItems: mediaList,
        linkPreview: normalizeLinkPreview(r.link_preview_json),
        views: Number(r.views_count || 0),
        likes: Number(r.likes_count || 0),
        liked: likedPosts.has(pid),
        reposts: Number(r.reposts_count || 0),
        reposted: repostedPosts.has(pid),
        quotes: quotesCountByPostId.get(pid) ?? 0,
        bookmarks: Number(r.bookmarks_count || 0),
        bookmarked: bookmarkedPosts.has(pid),
        replies: replyItems,
        poll: pollObj,
        quotedPost: quoted,
        space: embeddedSpace,
        subscriberOnly: Boolean(r.subscriber_only),
        parentPostId: r.parent_post_id ? String(r.parent_post_id) : undefined,
        threadRootId: r.thread_root_id ? String(r.thread_root_id) : undefined,
        threadPosition: Number(r.thread_position || 0),
        threadChildren: [],
        avgDwellMs: Number(r.avg_dwell_ms || 0),
        watchCompletions: Number(r.watch_completions_count || 0),
        rewatches: Number(r.rewatches_count || 0),
        skips: Number(r.skips_count || 0),
        editedAt: r.edited_at || undefined,
        editCount: Number(r.edit_count || 0),
      });
    } else if (r.kind === 'squad') {
      const pid = String(r.id);
      const isAnonPost = Boolean(r.anonymous_mask);
      const slugRaw = String(r.community_slug || 'k/general');
      const commIcon = commIconMap.get(slugRaw.toLowerCase()) || commIconMap.get(`k/${slugRaw.toLowerCase()}`);
      const aTier = String(r.author?.account_tier || 'free');
      const postAuthorId = String(r.author_id || '');
      const sqComments = assembleSquadCommentTree(
        rawComments.map((c: any) => {
          const isAnonC = Boolean(c.anonymous_mask);
          const ca = c.author ? mapProfileRow(c.author) : null;
          const cTier = String(c.author?.account_tier || 'free');
          const cid = String(c.id);
          const cAuthorId = String(c.author_id || '');
          return {
            parentId: c.parent_comment_id ? String(c.parent_comment_id) : null,
            item: {
              id: cid,
              authorId: !isAnonC || (currentUserId && cAuthorId === currentUserId) ? cAuthorId : '',
              author: isAnonC ? 'Anonymous' : (ca?.handle || 'kruz_user'),
              authorAvatarUrl: isAnonC ? undefined : ca?.avatarUrl,
              authorAvatarShape: isAnonC ? undefined : ca?.avatarShape,
              authorVerified: !isAnonC && cTier !== 'free' && cTier !== '',
              authorIsOrg: !isAnonC && cTier.startsWith('org_'),
              authorIsGov: !isAnonC && (cTier === 'gov' || cTier === 'gov_school'),
              affiliatedOrg: isAnonC ? undefined : ca?.affiliatedOrg,
              affiliatedOrgAvatarUrl: isAnonC ? undefined : ca?.affiliatedOrgAvatarUrl,
              campus: r.campus || 'ALL',
              timeAgo: relativeTime(c.created_at),
              createdAt: c.created_at || undefined,
              body: String(c.body || ''),
              mediaUrl: c.media_url ? String(c.media_url) : undefined,
              linkPreview: normalizeLinkPreview(c.link_preview_json),
              score: Number(c.likes_count || 0),
              liked: likedComments.has(cid),
              reposts: Number(c.reposts_count || 0),
              reposted: repostedComments.has(cid),
              quotes: Number(c.quotes_count || 0),
              bookmarked: bookmarkedComments.has(cid),
              isOp: Boolean(postAuthorId && cAuthorId === postAuthorId),
              anonymousMask: isAnonC,
              editedAt: c.edited_at || undefined,
              editCount: Number(c.edit_count || 0),
              children: [],
            },
          };
        }),
      );
      squadPosts.push({
        id: r.id,
        community: slugRaw,
        communityColor: '#FF4F04',
        communityAvatarUrl: commIcon,
        author: isAnonPost ? 'Anonymous' : author.handle,
        authorAvatarUrl: isAnonPost ? undefined : author.avatarUrl,
        authorAvatarShape: isAnonPost ? undefined : author.avatarShape,
        authorVerified: !isAnonPost && aTier !== 'free' && aTier !== '',
        authorIsOrg: !isAnonPost && aTier.startsWith('org_'),
        authorIsGov: !isAnonPost && (aTier === 'gov' || aTier === 'gov_school'),
        campus: r.campus || 'ALL',
        timeAgo: relativeTime(r.created_at),
        createdAt: r.created_at || undefined,
        flair: r.flair || (isAnonPost ? 'Anonymous' : ''),
        flairId: r.flair_id || null,
        flairColor: r.flair_color || null,
        flairTextColor: r.flair_text_color || null,
        title: r.title || '',
        body: r.body || '',
        imageUrl: mediaList[0]?.url,
        mediaItems: mediaList,
        linkPreview: normalizeLinkPreview(r.link_preview_json),
        affiliatedOrg: isAnonPost ? undefined : author.affiliatedOrg,
        affiliatedOrgAvatarUrl: isAnonPost ? undefined : author.affiliatedOrgAvatarUrl,
        score: Number(r.upvotes_count || 0),
        downvotes: Number(r.downvotes_count || 0),
        replyCount: Math.max(Number(r.replies_count || 0), rawComments.length),
        userVote: squadVoteMap.get(pid) || 0,
        joined: joinedCommSet.has(slugRaw.toLowerCase()),
        bookmarked: bookmarkedPosts.has(pid),
        reposts: Number(r.reposts_count || 0),
        reposted: repostedPosts.has(pid),
        anonymousMask: isAnonPost,
        comments: sqComments,
        views: Number(r.views_count || 0),
        avgDwellMs: Number(r.avg_dwell_ms || 0),
        skips: Number(r.skips_count || 0),
        editedAt: r.edited_at || undefined,
        editCount: Number(r.edit_count || 0),
      });
    } else if (r.kind === 'reel') {
      const pid = String(r.id);
      const videoItem = mediaList.find((m) => m.type === 'video') || mediaList[0];
      const thumbUrl = mediaList.find((m) => m.thumbnailUrl)?.thumbnailUrl;
      const reelAuthorId = String(r.author_id || '');
      const rlComments = assembleReelCommentTree(
        rawComments.map((c: any) => {
          const isAnonC = Boolean(c.anonymous_mask);
          const ca = !isAnonC && c.author ? mapProfileRow(c.author) : null;
          const cTier = isAnonC ? 'free' : String(c.author?.account_tier || 'free');
          const cid = String(c.id);
          const cAuthorId = String(c.author_id || '');
          return {
            parentId: c.parent_comment_id ? String(c.parent_comment_id) : null,
            item: {
              id: cid,
              authorId: !isAnonC || (currentUserId && cAuthorId === currentUserId) ? cAuthorId : '',
              user: isAnonC ? 'Anonymous' : (ca?.handle || 'kruz_user'),
              avatarUrl: isAnonC ? undefined : ca?.avatarUrl,
              avatarShape: isAnonC ? 'circle' : ca?.avatarShape,
              initials: isAnonC ? '?' : (ca?.initials || 'K'),
              color: isAnonC ? '#2C2C32' : (ca?.accentColor || '#2E323B'),
              text: String(c.body || ''),
              mediaUrl: c.media_url ? String(c.media_url) : undefined,
              timeAgo: relativeTime(c.created_at),
              likes: Number(c.likes_count || 0),
              liked: likedComments.has(cid),
              reposts: Number(c.reposts_count || 0),
              reposted: repostedComments.has(cid),
              bookmarks: Number(c.bookmarks_count || 0),
              bookmarked: bookmarkedComments.has(cid),
              quotes: Number(c.quotes_count || 0),
              verified: !isAnonC && cTier !== 'free' && cTier !== '',
              isOrg: !isAnonC && cTier.startsWith('org_'),
              isGov: !isAnonC && (cTier === 'gov' || cTier === 'gov_school'),
              isCreator: !isAnonC && Boolean(reelAuthorId && cAuthorId === reelAuthorId),
              affiliatedOrg: isAnonC ? undefined : ca?.affiliatedOrg,
              affiliatedOrgAvatarUrl: isAnonC ? undefined : ca?.affiliatedOrgAvatarUrl,
              editedAt: c.edited_at || undefined,
              editCount: Number(c.edit_count || 0),
              anonymousMask: isAnonC,
              replies: [],
            },
          };
        }),
      );
      reels.push({
        id: r.id,
        creator: author,
        caption: r.body || '',
        soundTitle: r.sound_title || 'Original audio',
        videoPosterUrl: thumbUrl || videoItem?.url || '',
        videoUrl: videoItem?.url || '',
        thumbnailUrl: thumbUrl,
        badgeText: r.is_live_pk ? 'LIVE PK' : 'REEL',
        category: r.is_live_pk ? 'live' : 'for-you',
        durationSec: Number(r.duration_sec || 15),
        timeAgo: relativeTime(r.created_at),
        createdAt: r.created_at || undefined,
        likes: Number(r.likes_count || 0),
        liked: likedPosts.has(pid),
        bookmarked: bookmarkedPosts.has(pid),
        comments: rlComments,
        commentCount: Math.max(Number(r.replies_count || 0), rawComments.length),
        reposts: Number(r.reposts_count || 0),
        shares: Number(r.reposts_count || 0),
        editedAt: r.edited_at || undefined,
        editCount: Number(r.edit_count || 0),
        isLivePk: Boolean(r.is_live_pk),
        views: Number(r.views_count || 0),
        avgDwellMs: Number(r.avg_dwell_ms || 0),
        watchCompletions: Number(r.watch_completions_count || 0),
        rewatches: Number(r.rewatches_count || 0),
        skips: Number(r.skips_count || 0),
      });
    }
  }

  const storyMap = new Map<string, StoryGroup>();
  for (const s of storyRows || []) {
    if (resolveEffectiveAccountStatus(s) === 'suspended') continue;
    const gid = s.author_id;
    const isSelf = Boolean(currentUserId && gid === currentUserId);
    const tier = String(s.account_tier || 'free');
    if (!storyMap.has(gid)) {
      const name = String(s.display_name || s.handle || 'User').slice(0, 16);
      storyMap.set(gid, {
        id: gid,
        authorName: name,
        handle: String(s.handle || 'user'),
        campus: String(s.campus || 'ALL'),
        initials: name.slice(0, 2).toUpperCase(),
        accentColor: '#2E323B',
        avatarUrl: s.avatar_url || undefined,
        avatarShape: resolveAvatarShape(tier, s.avatar_shape),
        verified: Boolean(tier && tier !== 'free'),
        isGov: tier === 'gov' || tier === 'gov_school',
        affiliatedOrg: (s.affiliated_org && String(s.affiliated_org).trim().toLowerCase() !== 'null') ? s.affiliated_org : undefined,
        affiliatedOrgAvatarUrl: (s.affiliated_org_avatar_url && String(s.affiliated_org_avatar_url).trim().toLowerCase() !== 'null') ? s.affiliated_org_avatar_url : undefined,
        isCloseFriends: Boolean(s.is_close_friends),
        isSelf,
        seen: false,
        slides: [],
      });
    }
    const sid = String(s.id);
    storyMap.get(gid)!.slides.push({
      id: sid,
      type: s.slide_type || 'photo',
      mediaUrl: s.media_url || undefined,
      mediaFit: s.media_fit === 'fill' ? 'fill' : 'fit',
      sharedPost: s.shared_post && typeof s.shared_post === 'object' ? {
        postId: String(s.shared_post.post_id || s.shared_post.postId || ''),
        postKind: (s.shared_post.post_kind || s.shared_post.postKind || 'pulse') as 'pulse' | 'squad' | 'reel',
        authorName: String(s.shared_post.author_name || s.shared_post.authorName || ''),
        authorHandle: String(s.shared_post.author_handle || s.shared_post.authorHandle || ''),
        authorAvatarUrl: s.shared_post.author_avatar_url || s.shared_post.authorAvatarUrl || undefined,
        authorIsSquare: Boolean(s.shared_post.author_is_square ?? s.shared_post.authorIsSquare),
        authorVerified: Boolean(s.shared_post.author_verified ?? s.shared_post.authorVerified),
        authorIsGov: Boolean(s.shared_post.author_is_gov ?? s.shared_post.authorIsGov),
        authorAffiliatedOrg: s.shared_post.author_affiliated_org || s.shared_post.authorAffiliatedOrg || undefined,
        authorAffiliatedOrgAvatarUrl: s.shared_post.author_affiliated_org_avatar_url || s.shared_post.authorAffiliatedOrgAvatarUrl || undefined,
        community: s.shared_post.community || undefined,
        title: s.shared_post.title || '',
        body: s.shared_post.body || '',
        mediaUrl: s.shared_post.media_url || s.shared_post.mediaUrl || undefined,
        thumbnailUrl: s.shared_post.thumbnail_url || s.shared_post.thumbnailUrl || undefined,
        isVideo: Boolean(s.shared_post.is_video ?? s.shared_post.isVideo),
        offsetX: Number(s.shared_post.offset_x ?? s.shared_post.offsetX ?? 0),
        offsetY: Number(s.shared_post.offset_y ?? s.shared_post.offsetY ?? 0),
        scale: Number(s.shared_post.scale ?? 1),
      } : undefined,
      bgStart: s.bg_hex_start || undefined,
      bgEnd: s.bg_hex_end || undefined,
      caption: s.caption || '',
      textOverlay: s.text_overlay || '',
      textStyle: s.text_style === 'white' ? 1 : s.text_style === 'coral' ? 2 : Number(s.text_style || 0),
      textOffsetX: Number(s.text_offset_x || 0),
      textOffsetY: Number(s.text_offset_y || 0),
      campusSticker: s.location_label || undefined,
      locationStyle: s.location_style === 'dark' ? 1 : s.location_style === 'coral' ? 2 : Number(s.location_style || 0),
      locationOffsetX: Number(s.location_offset_x || 0),
      locationOffsetY: Number(s.location_offset_y || 0),
      musicTag: s.music_tag || undefined,
      stickers: Array.isArray(s.stickers_json) ? s.stickers_json : undefined,
      filterId: s.filter_id || undefined,
      timeAgo: relativeTime(s.created_at),
      durationMs: 5500,
      liked: likedStoryIds.has(sid),
      viewsCount: Number(s.views_count || 0),
    });
  }
  for (const g of storyMap.values()) {
    if (!g.isSelf) {
      g.seen = g.slides.length > 0 && g.slides.every((sl) => viewedStoryIds.has(sl.id));
    }
  }

  const spaces: AudioSpace[] = (spaceRows || []).map((sp: any) => mapSpaceRow(sp, myReminderIds));

  const marketAssets: PostMarketAsset[] = (marketRows || []).map((m: any) => {
    const firstM = Array.isArray(m.media_json) ? m.media_json[0] : null;
    const mUrl = firstM?.url || undefined;
    const mThumb = firstM?.thumbnail_url || firstM?.poster_url || firstM?.cover_url || undefined;
    const mTier = String(m.author_tier || 'free');
    const isVid = firstM?.type === 'video' || Boolean(mUrl && /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(mUrl));
    const resolvedPostId = String(m.post_id || m.id || '');
    return {
      id: resolvedPostId.startsWith('pm-') ? resolvedPostId : `pm-${resolvedPostId}`,
      ticker: m.ticker || 'POST',
      postSnippet: m.post_snippet || '',
      authorName: m.author_name || m.author_handle || 'Creator',
      authorHandle: m.author_handle || 'user',
      authorInitials: String(m.author_name || 'K').slice(0, 2).toUpperCase(),
      authorAvatarUrl: m.author_avatar_url || undefined,
      authorIsSquare: resolveAvatarShape(mTier, m.author_avatar_shape) === 'square',
      authorColor: '#2E323B',
      authorTier: mTier as any,
      affiliatedOrg: (m.affiliated_org && String(m.affiliated_org).trim().toLowerCase() !== 'null') ? m.affiliated_org : undefined,
      affiliatedOrgAvatarUrl: (m.affiliated_org_avatar_url && String(m.affiliated_org_avatar_url).trim().toLowerCase() !== 'null') ? m.affiliated_org_avatar_url : undefined,
      campus: m.campus || 'ALL',
      sharesSupply: Number(m.shares_supply || 0),
      heatScore: Number(m.heat_score || 0),
      ageHours: Math.max(0.2, (Date.now() - Date.parse(m.created_at || '')) / 3_600_000 || 1),
      spotKz: m.spot_kz != null ? Number(m.spot_kz) : undefined,
      priceFloorKz: Number(m.price_floor_kz || 0.1),
      change24hPct: Number(m.change_24h_pct || 0),
      volumeKz: Number(m.volume_kz || 0),
      volume24hKz: Number(m.volume_24h_kz || 0),
      trades24h: Number(m.trades_24h || 0),
      marketCapKz: Number(m.market_cap_kz || 0),
      holders: Number(m.holders_count || 0),
      ownedShares: 0,
      avgEntryKz: 0,
      sparkline: Array.isArray(m.sparkline_json)
        ? m.sparkline_json.map(Number).filter((n: number) => Number.isFinite(n))
        : [],
      views: Number(m.views_count || 0),
      category: 'campus',
      mediaUrl: mUrl,
      mediaItems: Array.isArray(m.media_json)
        ? m.media_json
            .map((it: any) => ({
              url: String(it?.url || ''),
              type: (it?.type === 'video' ? 'video' : 'image') as 'image' | 'video',
              thumbnailUrl: it?.thumbnail_url || it?.poster_url || undefined,
              durationLabel: it?.duration_label || undefined,
            }))
            .filter((it: any) => Boolean(it.url))
        : mUrl
          ? [{ url: mUrl, type: isVid ? 'video' : 'image', thumbnailUrl: mThumb }]
          : [],
      thumbnailUrl: mThumb,
      mediaCount: Array.isArray(m.media_json) ? m.media_json.length : 0,
      isVideo: isVid,
      postKind: (['pulse', 'squad', 'reel'].includes(String(m.post_kind || '').toLowerCase())
        ? String(m.post_kind).toLowerCase()
        : 'pulse') as 'pulse' | 'squad' | 'reel',
      traderChat: [],
    };
  });

  let walletTxs: WalletTransaction[] = [];
  let notifications: NotificationItem[] = [];
  let threads: ChatThread[] = [];

  if (currentUserId) {
    const [{ data: txRows }, { data: notifRows }, , { data: memberRows }] = await Promise.all([
      supabase.from('wallet_transactions').select('*').eq('user_id', currentUserId).order('created_at', { ascending: false }).limit(40),
      supabase.from('notifications').select('*, actor:profiles!notifications_actor_id_fkey(*)').eq('user_id', currentUserId).order('created_at', { ascending: false }).limit(40),
      supabase.rpc('ensure_the_square_membership').then(() => null, () => null),
      supabase.from('conversation_members').select('conversation_id, unread_count, role, pinned, pinned_at, muted_until, notify_member_joins').eq('user_id', currentUserId),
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

    notifications = mapNotificationRows(notifRows || []);

    const convIds = (memberRows || []).map((m: any) => m.conversation_id);
    if (convIds.length) {
      const boundedConvIds = convIds.slice(0, 25);
      const [{ data: convRows }, { data: allMembers }, perConvMsgResults, { data: pinnedRows }] = await Promise.all([
        supabase
          .from('conversations')
          .select('id,kind,title,description,rules,avatar_url,banner_url,accent_color,invite_code,is_public,is_global_square,slow_mode_seconds,is_read_only,members_count,created_by,last_message_at,updated_at,created_at')
          .in('id', convIds),
        supabase
          .from('conversation_members')
          .select('conversation_id,user_id')
          .in('conversation_id', convIds),
        Promise.all(
          boundedConvIds.map((cid: string) =>
            supabase
              .from('messages')
              .select('*')
              .eq('conversation_id', cid)
              .order('created_at', { ascending: false })
              .limit(40)
              .then((res) => (Array.isArray(res.data) ? res.data.slice().reverse() : [])),
          ),
        ),
        supabase
          .from('pinned_messages')
          .select('conversation_id,message_id,pinned_at')
          .in('conversation_id', convIds)
          .order('pinned_at', { ascending: false }),
      ]);
      const msgRows = perConvMsgResults.flat();

      const pinnedByConv = new Map<string, string[]>();
      for (const pm of pinnedRows || []) {
        const cid = String(pm.conversation_id);
        const list = pinnedByConv.get(cid) || [];
        list.push(String(pm.message_id));
        pinnedByConv.set(cid, list);
      }

      const peerIds = Array.from(
        new Set([
          ...(allMembers || []).map((am: any) => String(am.user_id)),
          ...(msgRows || []).map((msg: any) => String(msg.sender_id || '')),
        ].filter((uid: string) => uid)),
      );
      const profileById = new Map<string, any>();
      if (peerIds.length) {
        const { data: peerProfs } = await supabase
          .from('profiles')
          .select('id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url,is_online')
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

      const rawMsgById = new Map<string, any>((msgRows || []).map((mr: any) => [String(mr.id), mr]));
      const byConv = new Map<string, ChatMessage[]>();
      for (const m of msgRows || []) {
        const list = byConv.get(m.conversation_id) || [];
        const srRaw = m.story_reply && typeof m.story_reply === 'object' ? m.story_reply : null;
        const storyReply = srRaw
          ? {
              storyId: String(srRaw.story_id || srRaw.storyId || ''),
              authorName: String(srRaw.author_name || srRaw.authorName || ''),
              authorHandle: String(srRaw.author_handle || srRaw.authorHandle || ''),
              slideType: (srRaw.slide_type || srRaw.slideType || 'photo') as 'photo' | 'video' | 'text',
              mediaUrl: srRaw.media_url || srRaw.mediaUrl || undefined,
              caption: srRaw.caption || '',
              textOverlay: srRaw.text_overlay || srRaw.textOverlay || '',
              bgHexStart: srRaw.bg_hex_start || srRaw.bgHexStart || '#141720',
              bgHexEnd: srRaw.bg_hex_end || srRaw.bgHexEnd || '#281816',
            }
          : undefined;
        const attRaw = m.attachment && typeof m.attachment === 'object' ? m.attachment : null;
        const attachment: import('../types').ChatAttachment | undefined = attRaw
          ? {
              kind: (attRaw.kind || 'post') as 'video' | 'location' | 'post' | 'wallet_transfer',
              thumbnailUrl: attRaw.thumbnail_url || attRaw.thumbnailUrl || undefined,
              durationLabel: attRaw.duration_label || attRaw.durationLabel || undefined,
              label: attRaw.label || undefined,
              address: attRaw.address || undefined,
              lat: typeof attRaw.lat === 'number' ? attRaw.lat : undefined,
              lng: typeof attRaw.lng === 'number' ? attRaw.lng : undefined,
              postId: attRaw.post_id || attRaw.postId || undefined,
              postKind: attRaw.post_kind || attRaw.postKind || undefined,
              authorName: attRaw.author_name || attRaw.authorName || undefined,
              authorHandle: attRaw.author_handle || attRaw.authorHandle || undefined,
              authorAvatarUrl: attRaw.author_avatar_url || attRaw.authorAvatarUrl || undefined,
              authorIsSquare: Boolean(attRaw.author_is_square ?? attRaw.authorIsSquare),
              authorVerified: Boolean(attRaw.author_verified ?? attRaw.authorVerified),
              authorIsGov: Boolean(attRaw.author_is_gov ?? attRaw.authorIsGov),
              authorAffiliatedOrg: attRaw.author_affiliated_org || attRaw.authorAffiliatedOrg || undefined,
              authorAffiliatedOrgAvatarUrl: attRaw.author_affiliated_org_avatar_url || attRaw.authorAffiliatedOrgAvatarUrl || undefined,
              body: attRaw.body || undefined,
              mediaUrl: attRaw.media_url || attRaw.mediaUrl || undefined,
              isVideo: Boolean(attRaw.is_video ?? attRaw.isVideo),
              amountKobo: typeof attRaw.amount_kobo === 'number' ? attRaw.amount_kobo : (typeof attRaw.amountKobo === 'number' ? attRaw.amountKobo : undefined),
              reference: attRaw.reference || undefined,
              note: attRaw.note || undefined,
              senderHandle: attRaw.sender_handle || attRaw.senderHandle || undefined,
              senderName: attRaw.sender_name || attRaw.senderName || undefined,
              recipientHandle: attRaw.recipient_handle || attRaw.recipientHandle || undefined,
              recipientName: attRaw.recipient_name || attRaw.recipientName || undefined,
            }
          : undefined;
        const rawBody = m.unsent_at ? '' : (m.body || '');
        const rawMt = String(m.media_type || '').toLowerCase();
        const trimmedBody = rawBody.trim();
        const isSysEvent = !m.unsent_at && (
          rawMt === 'system'
          || trimmedBody === 'Joined the group.'
          || trimmedBody === 'Joined the group'
          || trimmedBody === 'Left the group.'
          || trimmedBody === 'Left the group'
          || /^Created group .+\.?$/.test(trimmedBody)
          || /^.+ joined( the group| using an invite link)\.?$/.test(trimmedBody)
          || /^.+ left\.?$/.test(trimmedBody)
        );
        const isMine = m.sender_id === currentUserId;
        const cleanSys = trimmedBody.replace(/\.$/, '');
        const sysText = isMine && cleanSys === 'Joined the group'
          ? 'You joined the group'
          : isMine && cleanSys === 'Left the group'
            ? 'You left'
            : isMine && cleanSys.startsWith('Created group ')
              ? `You created group ${cleanSys.slice('Created group '.length)}`
              : cleanSys;
        const senderProf = profileById.get(String(m.sender_id || ''));
        const senderTier = String(senderProf?.account_tier || 'free').toLowerCase();
        const senderAffOrg = senderProf?.affiliated_org && String(senderProf.affiliated_org).trim().toLowerCase() !== 'null'
          ? String(senderProf.affiliated_org)
          : undefined;
        const senderAffUrl = senderProf?.affiliated_org_avatar_url && String(senderProf.affiliated_org_avatar_url).trim().toLowerCase() !== 'null'
          ? String(senderProf.affiliated_org_avatar_url)
          : undefined;
        const replyRefRaw = m.reply_to_id ? rawMsgById.get(String(m.reply_to_id)) : null;
        const replyRefProf = replyRefRaw ? profileById.get(String(replyRefRaw.sender_id || '')) : null;
        const replyRefTier = String(replyRefProf?.account_tier || 'free').toLowerCase();
        const replyRefAffOrg = replyRefProf?.affiliated_org && String(replyRefProf.affiliated_org).trim().toLowerCase() !== 'null'
          ? String(replyRefProf.affiliated_org)
          : undefined;
        const replyRefAffUrl = replyRefProf?.affiliated_org_avatar_url && String(replyRefProf.affiliated_org_avatar_url).trim().toLowerCase() !== 'null'
          ? String(replyRefProf.affiliated_org_avatar_url)
          : undefined;
        const replyTo = replyRefRaw
          ? {
              messageId: String(replyRefRaw.id),
              author: replyRefRaw.sender_id === currentUserId
                ? 'You'
                : String(replyRefProf?.display_name || replyRefProf?.handle || 'Member'),
              text: replyRefRaw.unsent_at
                ? 'Message unsent'
                : String(replyRefRaw.body || (replyRefRaw.is_voice_note ? 'Voice note' : replyRefRaw.media_type === 'video' ? 'Video' : replyRefRaw.media_type === 'image' ? 'Photo' : 'Message')),
              authorVerified: replyRefRaw.sender_id !== currentUserId ? (replyRefTier !== 'free' && replyRefTier !== '') : undefined,
              authorIsOrg: replyRefRaw.sender_id !== currentUserId ? replyRefTier.startsWith('org_') : undefined,
              authorIsGov: replyRefRaw.sender_id !== currentUserId ? replyRefTier === 'gov_school' : undefined,
              authorAffiliatedOrg: replyRefRaw.sender_id !== currentUserId ? replyRefAffOrg : undefined,
              authorAffiliatedOrgAvatarUrl: replyRefRaw.sender_id !== currentUserId ? replyRefAffUrl : undefined,
            }
          : undefined;
        list.push({
          id: m.id,
          sender: isSysEvent ? 'system' : (isMine ? 'me' : 'them'),
          senderId: m.sender_id ? String(m.sender_id) : undefined,
          senderName: !isMine && senderProf ? String(senderProf.display_name || senderProf.handle || '') : undefined,
          senderAvatarUrl: !isMine && senderProf?.avatar_url ? String(senderProf.avatar_url) : undefined,
          senderIsSquare: !isMine && resolveAvatarShape(senderTier, senderProf?.avatar_shape) === 'square',
          senderVerified: !isMine && senderTier !== 'free' && senderTier !== '',
          senderIsOrg: !isMine && senderTier.startsWith('org_'),
          senderIsGov: !isMine && senderTier === 'gov_school',
          senderAffiliatedOrg: !isMine ? senderAffOrg : undefined,
          senderAffiliatedOrgAvatarUrl: !isMine ? senderAffUrl : undefined,
          text: isSysEvent ? sysText : rawBody,
          time: new Date(m.created_at).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
          createdAtIso: m.created_at ? String(m.created_at) : undefined,
          isVoiceNote: Boolean(m.is_voice_note) || rawMt === 'audio' || rawMt === 'voice',
          voiceDuration: m.voice_duration || undefined,
          mediaUrl: m.media_url || undefined,
          mediaType: isSysEvent ? undefined : ((m.media_type || undefined) as 'image' | 'video' | 'audio' | 'gif' | 'sticker' | undefined),
          linkPreview: isSysEvent || m.unsent_at ? null : normalizeLinkPreview(m.link_preview_json),
          attachment,
          replyTo,
          storyReply,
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
          : String(peerProfile?.display_name || peerProfile?.handle || 'Direct message');
        const formatGameSub = (raw: string): string => {
          const gm = String(raw || '').trim().match(/^\[KRUZ_GAME:[0-9a-fA-F-]+:([a-z0-9_]+)\]$/i);
          if (!gm) return raw;
          const gt = gm[1].toLowerCase();
          if (gt === 'chess') return 'Challenged you to a 3D Chess match';
          if (gt === 'checkers') return 'Challenged you to Checkers';
          if (gt === 'connect4') return 'Challenged you to Connect 4';
          if (gt === 'tictactoe') return 'Challenged you to Tic-Tac-Toe';
          return 'Sent a Campus Game challenge';
        };
        const previewText = last?.unsent
          ? 'Message unsent'
          : last?.storyReply
            ? `Replied to story: ${formatGameSub(last.text)}`
            : last?.isVoiceNote
              ? `Voice note (${last.voiceDuration || '0:05'})`
              : last?.mediaType === 'sticker' || last?.attachment?.kind === 'sticker'
                ? 'Sticker'
                : last?.mediaType === 'gif'
                  ? 'GIF'
                  : last?.mediaType === 'image'
                    ? (last.text || 'Photo')
                    : last?.mediaType === 'video'
                      ? (last.text || 'Video')
                      : last?.attachment?.kind === 'location'
                        ? `Location: ${last.attachment.label || 'Pin'}`
                        : last?.attachment?.kind === 'post'
                          ? 'Shared a post'
                          : (last?.text ? formatGameSub(last.text) : (isGroup ? String(conv?.description || 'Start chatting') : (peerProfile?.handle ? `@${peerProfile.handle}` : 'Direct message')));
        return {
          id: cid,
          type: isGroup ? 'group' : 'dm',
          name: displayName,
          subtitle: previewText,
          initials: displayName.split(/\s+/).map((w) => w[0] || '').join('').slice(0, 2).toUpperCase() || (isGroup ? 'GC' : 'DM'),
          accentColor: isGroup ? String(conv?.accent_color || '#FF4F04') : '#2E323B',
          avatarUrl: isGroup ? (conv?.avatar_url || undefined) : (peerProfile?.avatar_url || undefined),
          bannerUrl: isGroup ? (conv?.banner_url || undefined) : undefined,
          description: isGroup ? String(conv?.description || '') : undefined,
          rules: isGroup && Array.isArray(conv?.rules) ? conv.rules.map(String) : undefined,
          inviteCode: isGroup ? (conv?.invite_code || undefined) : undefined,
          isPublic: isGroup ? Boolean(conv?.is_public) : undefined,
          isAdmin: isGroup
            ? (
                (Boolean(conv?.is_global_square)
                  ? ['owner', 'admin', 'mod']
                  : ['owner', 'admin']
                ).includes(String(m.role || '').toLowerCase()) ||
                conv?.created_by === currentUserId
              )
            : false,
          creatorId: conv?.created_by || undefined,
          isGlobalSquare: Boolean(conv?.is_global_square),
          slowModeSeconds: Number(conv?.slow_mode_seconds || 0),
          isReadOnly: Boolean(conv?.is_read_only),
          myRole: String(m.role || 'member').toLowerCase(),
          mutedUntil: m.muted_until ? String(m.muted_until) : null,
          notifyMemberJoins: m.notify_member_joins !== false,
          peerUserId: !isGroup && peerProfile?.id ? String(peerProfile.id) : undefined,
          peerHandle: !isGroup && peerProfile?.handle ? String(peerProfile.handle) : undefined,
          memberCount: isGroup ? Number(conv?.members_count || 1) : undefined,
          avatarShape: isGroup ? 'square' : resolveAvatarShape(peerProfile?.account_tier, peerProfile?.avatar_shape),
          verified: !isGroup && Boolean(peerProfile?.account_tier && peerProfile.account_tier !== 'free'),
          affiliatedOrg: !isGroup ? (peerProfile?.affiliated_org || undefined) : undefined,
          affiliatedOrgAvatarUrl: !isGroup ? (peerProfile?.affiliated_org_avatar_url || undefined) : undefined,
          unread: Number(m.unread_count || 0),
          lastTime: last?.time || 'now',
          lastActivityAtMs: (() => {
            const raw = conv?.last_message_at || conv?.updated_at || conv?.created_at;
            const t = raw ? Date.parse(String(raw)) : NaN;
            return Number.isFinite(t) ? t : 0;
          })(),
          pinnedAtMs: (() => {
            const raw = m?.pinned_at;
            const t = raw ? Date.parse(String(raw)) : NaN;
            return Number.isFinite(t) ? t : 0;
          })(),
          encrypted: !isGroup,
          online: !isGroup && Boolean(peerProfile?.is_online),
          pinned: Boolean(m.pinned),
          pinnedMessageIds: pinnedByConv.get(cid) || [],
          messages: msgs,
        };
      });
    }
  }

  const storiesList = Array.from(storyMap.values());
  if (reels.length > 0) {
    const reelIds = reels.map((rl) => rl.id).filter((id) => /^[0-9a-f-]{36}$/i.test(id)).slice(0, 100);
    if (reelIds.length > 0) {
      const { data: frRows } = await supabase.rpc('list_reel_friend_reposts', { p_post_ids: reelIds });
      if (Array.isArray(frRows) && frRows.length > 0) {
        const frMap = new Map<string, any>();
        for (const fr of frRows) {
          if (fr?.post_id) frMap.set(String(fr.post_id), fr);
        }
        for (let i = 0; i < reels.length; i += 1) {
          const fr = frMap.get(reels[i].id);
          if (!fr) continue;
          const dn = String(fr.display_name || fr.handle || 'User');
          const tier = String(fr.account_tier || 'free').toLowerCase();
          reels[i] = {
            ...reels[i],
            friendRepost: {
              author: dn,
              initials: dn.split(/\s+/).map((w) => w[0]).join('').slice(0, 2).toUpperCase() || 'K',
              color: '#2E323B',
              avatarUrl: fr.avatar_url || undefined,
              avatarShape: resolveAvatarShape(tier, fr.avatar_shape),
              note: fr.note ? String(fr.note) : undefined,
            },
          };
        }
      }
    }
  }
  seedProfilesFromFeeds(posts, squadPosts, reels, threads);

  const assembledPosts = assemblePulseThreads(posts);
  return {
    profile,
    posts: assembledPosts,
    squadPosts,
    reels,
    repostedReelNotes,
    stories: storiesList,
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
    .select('slug,name,description,campus,accent_color,icon_url,banner_url,rules,is_private,require_post_flair,creator_id,members_count')
    .order('members_count', { ascending: false })
    .limit(60);
  let joinedSet = new Set<string>();
  const roleMap = new Map<string, string>();
  if (currentUserId) {
    const { data: mem } = await supabase.from('community_members').select('community_slug,role').eq('user_id', currentUserId);
    joinedSet = new Set((mem || []).map((m: any) => String(m.community_slug || '').toLowerCase()));
    (mem || []).forEach((m: any) => {
      roleMap.set(String(m.community_slug).toLowerCase(), String(m.role || 'member').toLowerCase());
    });
  }
  return (rows || []).map((c: any) => {
    const slug = String(c.slug);
    const myRole = roleMap.get(slug.toLowerCase()) || '';
    return {
      slug,
      name: String(c.name || slug),
      description: String(c.description || ''),
      rules: Array.isArray(c.rules) ? c.rules.map(String) : [],
      campus: String(c.campus || 'ALL'),
      accentColor: String(c.accent_color || '#FF4F04'),
      avatarUrl: c.icon_url || undefined,
      bannerUrl: c.banner_url || undefined,
      creatorId: c.creator_id || undefined,
      membersCount: Number(c.members_count || 0),
      joined: joinedSet.has(slug.toLowerCase()),
      isAdmin: Boolean(currentUserId && (c.creator_id === currentUserId || ['owner', 'admin', 'mod'].includes(myRole))),
      isPrivate: Boolean(c.is_private),
      requirePostFlair: Boolean(c.require_post_flair),
    };
  });
}

export async function updateUserProfile(userId: string, patch: Record<string, any>) {
  return supabase.from('profiles').update(patch).eq('id', userId);
}

export interface HandleCheckResult {
  handle: string;
  valid: boolean;
  available: boolean;
  reason: 'available' | 'reserved_for_you' | 'waitlist_reserved' | 'public_figure_reserved' | 'taken' | 'reserved' | 'invalid' | 'error';
  reserved_for_you?: boolean;
  message?: string;
}

export async function checkHandleAvailabilityWeb(
  handle: string,
  email?: string,
  phoneE164?: string,
): Promise<HandleCheckResult> {
  const v = validateKruzHandle(handle);
  if (!v.valid) {
    return {
      handle: v.handle,
      valid: false,
      available: false,
      reason: 'invalid',
      message: v.error || undefined,
    };
  }
  const clean = v.handle;
  try {
    const { data, error } = await supabase.rpc('check_handle_availability', {
      p_handle: clean,
      p_email: email?.trim().toLowerCase() || null,
      p_phone_e164: phoneE164?.trim() || null,
    });
    if (error || !data) {
      return { handle: clean, valid: true, available: false, reason: 'error' };
    }
    const obj = data as {
      handle?: string;
      valid?: boolean;
      available?: boolean;
      reason?: string;
      reserved_for_you?: boolean;
      message?: string;
    };
    const validReasons = ['available', 'reserved_for_you', 'waitlist_reserved', 'public_figure_reserved', 'taken', 'reserved', 'invalid'] as const;
    const reason = (validReasons as readonly string[]).includes(obj.reason || '')
      ? (obj.reason as HandleCheckResult['reason'])
      : 'error';
    return {
      handle: obj.handle || clean,
      valid: Boolean(obj.valid),
      available: Boolean(obj.available),
      reason,
      reserved_for_you: Boolean(obj.reserved_for_you),
      message: obj.message,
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

export async function fetchProfileByHandle(handle: string): Promise<UserProfile | null> {
  const clean = handle.trim().replace(/^@+/, '').toLowerCase();
  if (!clean) return null;
  const { data } = await supabase.from('profiles').select('*').ilike('handle', clean).maybeSingle();
  if (!data) return getCachedProfile(clean);
  const mapped = mapProfileRow(data);
  setCachedProfile(mapped);
  return mapped;
}

export async function fetchMyModerationStatus(): Promise<AccountModerationStatus | null> {
  const { data, error } = await supabase.rpc('get_my_account_moderation_status');
  if (error || !data || (data as any).ok === false) return null;
  const d = data as any;
  const rawAppeal = d.latest_appeal;
  const latestAppeal: AccountAppeal | null = rawAppeal && typeof rawAppeal === 'object' && rawAppeal.id
    ? {
        id: String(rawAppeal.id),
        appealType: rawAppeal.appeal_type === 'restricted' ? 'restricted' : 'suspended',
        message: String(rawAppeal.message || ''),
        status: (rawAppeal.status || 'pending') as AccountAppeal['status'],
        reviewerNote: rawAppeal.reviewer_note ? String(rawAppeal.reviewer_note) : undefined,
        reviewedAt: rawAppeal.reviewed_at ? String(rawAppeal.reviewed_at) : undefined,
        createdAt: rawAppeal.created_at ? String(rawAppeal.created_at) : undefined,
      }
    : null;
  return {
    accountStatus: resolveEffectiveAccountStatus(d),
    isBanned: Boolean(d.is_banned),
    banReason: d.ban_reason ? String(d.ban_reason) : undefined,
    restrictionReason: d.restriction_reason ? String(d.restriction_reason) : undefined,
    restrictedUntil: d.restricted_until ? String(d.restricted_until) : undefined,
    restrictedFeatures: Array.isArray(d.restricted_features) ? d.restricted_features.map(String) : [],
    suspendedAt: d.suspended_at ? String(d.suspended_at) : undefined,
    latestAppeal,
  };
}

export async function submitAccountAppeal(message: string): Promise<{ ok: boolean; error?: string; appeal?: AccountAppeal }> {
  const { data, error } = await supabase.rpc('submit_account_appeal', { p_message: message.trim() });
  if (error) return { ok: false, error: error.message || 'Could not submit your appeal right now.' };
  const a = (data as any)?.appeal;
  return {
    ok: true,
    appeal: a
      ? {
          id: String(a.id),
          appealType: a.appeal_type === 'restricted' ? 'restricted' : 'suspended',
          message: String(a.message || ''),
          status: (a.status || 'pending') as AccountAppeal['status'],
          reviewerNote: a.reviewer_note ? String(a.reviewer_note) : undefined,
          reviewedAt: a.reviewed_at ? String(a.reviewed_at) : undefined,
          createdAt: a.created_at ? String(a.created_at) : undefined,
        }
      : undefined,
  };
}

export async function fetchMyFollowingHandles(): Promise<string[]> {
  const { data: sessionData } = await supabase.auth.getSession();
  if (!sessionData?.session?.user) return [];
  const { data, error } = await supabase.rpc('get_my_following_handles');
  if (error || !Array.isArray(data)) return [];
  const handles = data.map((h: any) => String(h || '').trim().replace(/^@+/, '').toLowerCase()).filter(Boolean);
  setFollowingHandles(handles);
  return handles;
}

export async function searchProfiles(query: string, limit = 20): Promise<Array<UserProfile & { isFollowing?: boolean }>> {
  const clean = query.trim().replace(/^@+/, '');
  const { data: rpcData, error: rpcErr } = await supabase.rpc('search_profiles_with_follow_state', {
    p_query: clean,
    p_limit: limit,
  });
  if (!rpcErr && Array.isArray(rpcData)) {
    return rpcData.map((row: any) => {
      const mapped = mapProfileRow(row);
      const isFol = Boolean(row.is_following);
      setFollowState(mapped.handle, isFol, mapped.followers);
      return { ...mapped, isFollowing: isFol, followsMe: Boolean(row.follows_me) };
    });
  }
  const base = supabase
    .from('profiles')
    .select('id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url,campus,bio,followers_count,following_count')
    .limit(limit);
  const { data } = clean
    ? await base.or(`handle.ilike.%${clean}%,display_name.ilike.%${clean}%`)
    : await base.order('followers_count', { ascending: false });
  return (data || []).map((row: any) => mapProfileRow(row));
}

export async function listShareRecipients(query: string, limit = 20): Promise<Array<Record<string, any>>> {
  const clean = query.trim().replace(/^@+/, '');
  const { data, error } = await supabase.rpc('list_share_recipients', {
    p_query: clean,
    p_limit: limit,
  });
  if (error || !Array.isArray(data)) return [];
  return data;
}

export async function getProfileRelationship(handle: string): Promise<{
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
} | null> {
  const clean = handle.trim().replace(/^@+/, '').toLowerCase();
  if (!clean) return null;
  const { data, error } = await supabase.rpc('get_profile_relationship', { p_target_handle: clean });
  if (error || !data) return null;
  const d = data as any;
  const rel = {
    following: Boolean(d.following),
    followsMe: Boolean(d.follows_me),
    followersCount: Number(d.followers_count || 0),
    followingCount: Number(d.following_count || 0),
    postNotificationMode: (d.post_notification_mode || d.notif_mode || 'off') as 'all_posts' | 'all_posts_and_replies' | 'live_only' | 'off',
    accountStatus: resolveEffectiveAccountStatus(d),
    isBanned: Boolean(d.is_banned),
    restrictedUntil: d.restricted_until ? String(d.restricted_until) : undefined,
    restrictedFeatures: Array.isArray(d.restricted_features) ? d.restricted_features.map(String) : [],
    dmAccess: (d.dm_access || 'direct') as 'direct' | 'request' | 'restricted',
    dmReasonCode: d.dm_reason_code ? String(d.dm_reason_code) : undefined,
    isBlocked: Boolean(d.is_blocked),
    blockedByMe: Boolean(d.blocked_by_me),
  };
  setCachedRelationship(clean, rel);
  setFollowState(clean, rel.following, rel.followersCount);
  return rel;
}

export async function toggleFollow(handle: string): Promise<{ following: boolean; followersCount: number } | null> {
  const clean = handle.trim().replace(/^@+/, '').toLowerCase();
  if (!clean) return null;
  const { data, error } = await supabase.rpc('toggle_follow', { p_target_handle: clean });
  if (error || !data) return null;
  const d = data as any;
  const res = {
    following: Boolean(d.following),
    followersCount: Number(d.followers_count ?? 0),
  };
  setFollowState(clean, res.following, res.followersCount);
  return res;
}

export async function setPostNotificationMode(
  handle: string,
  mode: 'all_posts' | 'all_posts_and_replies' | 'live_only' | 'off',
): Promise<boolean> {
  const clean = handle.trim().replace(/^@+/, '').toLowerCase();
  const { error } = await supabase.rpc('set_post_notification_mode', {
    p_target_handle: clean,
    p_mode: mode,
  });
  return !error;
}

export async function listCommunityMembers(slug: string, limit = 60): Promise<Array<{
  userId: string;
  handle: string;
  displayName: string;
  avatarUrl?: string;
  role: string;
  verified: boolean;
  isOrg: boolean;
  isGov: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
}>> {
  const norm = slug.startsWith('k/') ? slug : `k/${slug}`;
  const { data, error } = await supabase.rpc('list_community_members', { p_slug: norm, p_limit: limit });
  if (error || !Array.isArray(data)) return [];
  return data.map((o: any) => {
    const tier = String(o.account_tier || 'free');
    return {
      userId: String(o.user_id || ''),
      handle: String(o.handle || ''),
      displayName: String(o.display_name || o.handle || ''),
      avatarUrl: o.avatar_url || undefined,
      role: String(o.role || 'member'),
      verified: tier !== 'free' && tier !== '',
      isOrg: tier.startsWith('org_') || o.badge_shape === 'square',
      isGov: tier === 'gov' || tier === 'gov_school',
      affiliatedOrg: o.affiliated_org || undefined,
      affiliatedOrgAvatarUrl: o.affiliated_org_avatar_url || undefined,
    };
  });
}

export async function setCommunityMemberRole(
  slug: string,
  targetUserId: string,
  role: 'admin' | 'mod' | 'vip' | 'member' | 'remove',
): Promise<{ ok: boolean; error?: string }> {
  const norm = slug.startsWith('k/') ? slug : `k/${slug}`;
  const { error } = await supabase.rpc('set_community_member_role', {
    p_slug: norm,
    p_target_user_id: targetUserId,
    p_role: role,
  });
  return { ok: !error, error: error?.message };
}

export async function listGroupMembers(conversationId: string, limit = 60): Promise<Array<{
  userId: string;
  handle: string;
  displayName: string;
  avatarUrl?: string;
  role: string;
  verified: boolean;
  isOrg: boolean;
  isGov: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
}>> {
  const { data, error } = await supabase.rpc('list_group_members', {
    p_conversation_id: conversationId,
    p_limit: limit,
  });
  if (error || !Array.isArray(data)) return [];
  return data.map((o: any) => {
    const tier = String(o.account_tier || 'free');
    return {
      userId: String(o.user_id || ''),
      handle: String(o.handle || ''),
      displayName: String(o.display_name || o.handle || ''),
      avatarUrl: o.avatar_url || undefined,
      role: String(o.role || 'member').toLowerCase(),
      verified: tier !== 'free' && tier !== '',
      isOrg: tier.startsWith('org_'),
      isGov: tier === 'gov' || tier === 'gov_school',
      affiliatedOrg: o.affiliated_org || undefined,
      affiliatedOrgAvatarUrl: o.affiliated_org_avatar_url || undefined,
    };
  });
}

export async function setGroupMemberRole(
  conversationId: string,
  targetUserId: string,
  role: 'admin' | 'mod' | 'vip' | 'member' | 'remove',
): Promise<{ ok: boolean; error?: string }> {
  const { error } = await supabase.rpc('set_group_member_role', {
    p_conversation_id: conversationId,
    p_target_user_id: targetUserId,
    p_role: role,
  });
  return { ok: !error, error: error?.message };
}

export const WALLET_NOTIFICATION_KINDS = new Set([
  'tip',
  'transfer',
  'subscribe',
  'market_trade',
  'withdrawal',
  'kz_reward',
]);

export function allowsNotificationKind(kind: string, prefs: NotificationPrefs): boolean {
  const k = String(kind || 'system').toLowerCase();
  if (k === 'login_alert') return true;
  if (!prefs.push_enabled) return false;
  if (k === 'profile_visit') return prefs.profile_visits;
  if (['mention', 'reply', 'comment', 'comment_reply'].includes(k)) return prefs.mentions_replies;
  if (['like', 'repost', 'quote', 'story_like', 'comment_like'].includes(k)) return prefs.likes_reposts;
  if (k === 'follow') return prefs.new_followers;
  if (k === 'contact_joined') return prefs.contact_joined;
  if (k === 'draft_reminder' || k === 'scheduled_published') return prefs.draft_reminders;
  if (['message', 'message_reaction', 'pinned_message', 'group_join'].includes(k)) return prefs.direct_messages;
  if (k === 'vibe' || k === 'call' || k === 'missed_call') return prefs.vibe_calls;
  if (k === 'live' || k === 'space') return prefs.live_spaces;
  if (k === 'post') return prefs.posts && prefs.campus_highlights;
  if (k === 'suggested_post' || k === 'suggested') return prefs.suggested_posts;
  if (k === 'community_post') return prefs.community_posts && prefs.campus_highlights;
  if (k === 'campus' || k === 'community_join') return prefs.campus_highlights;
  if (WALLET_NOTIFICATION_KINDS.has(k)) return prefs.wallet_monetization;
  if (['verification', 'affiliate', 'account'].includes(k)) return prefs.account_alerts;
  return true;
}

export function resolveNotificationRoute(n: Pick<NotificationItem, 'type' | 'targetTab' | 'targetPostId' | 'metadata'>): {
  kind: 'wallet' | 'verified' | 'pulse' | 'compose_draft' | 'other';
  walletSection?: 'cash' | 'kz';
  postId?: string;
  draftId?: string;
} {
  if (n.type === 'draft_reminder') {
    const draftId = n.metadata?.draft_id ? String(n.metadata.draft_id) : undefined;
    return { kind: 'compose_draft', draftId };
  }
  if (n.type === 'scheduled_published' && n.targetPostId) {
    return { kind: 'pulse', postId: n.targetPostId };
  }
  const txType = String(n.metadata?.tx_type || '').toLowerCase();
  if (n.type === 'subscribe' && txType === 'org_verification') {
    return { kind: 'verified' };
  }
  if (n.type === 'kz_reward') {
    return { kind: 'wallet', walletSection: 'kz' };
  }
  if (n.type === 'withdrawal' || n.type === 'tip' || n.type === 'transfer' || n.type === 'subscribe') {
    return { kind: 'wallet', walletSection: 'cash' };
  }
  if (n.type === 'market_trade') {
    if (n.targetPostId) return { kind: 'pulse', postId: n.targetPostId };
    return { kind: 'wallet', walletSection: 'kz' };
  }
  return { kind: 'other' };
}

export function mapNotificationRows(rows: any[]): NotificationItem[] {
  const allowedKinds: NotificationItem['type'][] = [
    'like', 'reply', 'comment', 'comment_reply', 'comment_like', 'mention', 'quote',
    'follow', 'contact_joined', 'profile_visit', 'story_like', 'message', 'message_reaction', 'pinned_message',
    'community_join', 'group_join', 'tip', 'transfer', 'subscribe', 'market_trade',
    'withdrawal', 'kz_reward',
    'call', 'missed_call', 'game', 'vibe', 'space', 'live', 'repost', 'post', 'suggested_post', 'suggested',
    'community_post', 'campus', 'verification', 'affiliate', 'achievement', 'draft_reminder', 'scheduled_published', 'login_alert', 'system',
  ];
  return (rows || [])
    .filter((n): n is Record<string, any> => Boolean(n && typeof n === 'object'))
    .map((n: any) => {
      const actor = n.actor ? mapProfileRow(n.actor) : null;
      const rawKind = String(n.kind || 'system').toLowerCase();
      const kind = (allowedKinds.includes(rawKind as NotificationItem['type']) ? rawKind : 'system') as NotificationItem['type'];
      const cat: NotificationItem['category'] =
        kind === 'profile_visit'
          ? 'visit'
          : kind === 'mention' || kind === 'quote'
            ? 'mention'
            : kind === 'reply' || kind === 'comment' || kind === 'comment_reply'
              ? 'reply'
              : kind === 'follow'
                ? 'follow'
                : kind === 'space' || kind === 'live'
                  ? 'space'
                  : kind === 'post' || kind === 'suggested_post' || kind === 'suggested' || kind === 'community_post' || kind === 'campus' || kind === 'community_join'
                    ? 'campus'
                    : WALLET_NOTIFICATION_KINDS.has(kind)
                      ? 'wallet'
                      : kind === 'verification' || kind === 'affiliate' || kind === 'login_alert' || kind === 'system'
                        ? 'account'
                        : kind === 'game'
                          ? 'social'
                          : kind === 'message' || kind === 'message_reaction' || kind === 'pinned_message' || kind === 'group_join' || kind === 'call' || kind === 'missed_call' || kind === 'vibe'
                            ? 'chat'
                            : 'like';
      const defaultTab: NotificationItem['targetTab'] =
        kind === 'message' || kind === 'call' || kind === 'missed_call'
          ? 'chat'
          : kind === 'game'
            ? 'games'
            : kind === 'withdrawal' || kind === 'kz_reward' || kind === 'tip' || kind === 'transfer' || kind === 'subscribe'
              ? 'wallet'
              : 'pulse';
      const meta = n.metadata && typeof n.metadata === 'object' ? n.metadata : undefined;
      const targetMediaArr = Array.isArray(n.target_post?.media_json) ? n.target_post.media_json : [];
      const firstMedia = targetMediaArr[0] && typeof targetMediaArr[0] === 'object' ? targetMediaArr[0] : undefined;
      const postMediaUrl =
        (typeof meta?.post_media_url === 'string' && meta.post_media_url.trim()) ||
        (typeof firstMedia?.thumbnail_url === 'string' && firstMedia.thumbnail_url.trim()) ||
        (typeof firstMedia?.url === 'string' && firstMedia.url.trim()) ||
        undefined;
      const postMediaCount =
        (typeof meta?.post_media_count === 'number' && meta.post_media_count > 0 ? meta.post_media_count : 0) ||
        targetMediaArr.length ||
        (postMediaUrl ? 1 : 0);
      const postMediaIsVideo =
        typeof meta?.post_media_is_video === 'boolean'
          ? meta.post_media_is_video
          : String(firstMedia?.type || '').toLowerCase() === 'video';
      const mediaType =
        (typeof meta?.media_type === 'string' && meta.media_type.trim()) ||
        undefined;
      const stickerUrl =
        (typeof meta?.sticker_url === 'string' && meta.sticker_url.trim()) ||
        (mediaType?.toLowerCase() === 'sticker' && typeof meta?.media_url === 'string' && meta.media_url.trim()) ||
        undefined;
      const customEmojiUrl =
        (typeof meta?.custom_emoji_url === 'string' && meta.custom_emoji_url.trim()) ||
        undefined;
      return {
        id: String(n.id || `n-${Math.random()}`),
        type: kind,
        category: cat,
        actorName: actor?.name || (meta?.actor_name ? String(meta.actor_name) : 'Kruz'),
        actorHandle: actor?.handle || (meta?.actor_handle ? String(meta.actor_handle) : 'kruz'),
        actorInitials: actor?.initials || String(meta?.actor_name || 'K').slice(0, 2).toUpperCase() || 'K',
        actorAvatarUrl: actor?.avatarUrl || (meta?.actor_avatar_url ? String(meta.actor_avatar_url) : undefined),
        actorIsSquare: actor?.avatarShape === 'square',
        actorVerified: Boolean(actor?.verified),
        actorIsGov: Boolean(actor?.isGov),
        affiliatedOrg: actor?.affiliatedOrg,
        affiliatedOrgAvatarUrl: actor?.affiliatedOrgAvatarUrl,
        actorColor: actor?.accentColor || (cat === 'account' ? '#FF4F04' : '#2E323B'),
        title: String(n.title || ''),
        body: String(n.body || ''),
        timeAgo: relativeTime(n.created_at),
        read: Boolean(n.read_at),
        actorId: n.actor_id || actor?.id || undefined,
        targetTab: (n.target_tab || defaultTab) as NotificationItem['targetTab'],
        targetPostId: n.target_post_id || undefined,
        targetCommentId: meta?.comment_id ? String(meta.comment_id) : undefined,
        targetConversationId: n.target_conversation_id || undefined,
        targetCommunitySlug: n.target_community_slug || undefined,
        metadata: meta,
        postMediaUrl,
        postMediaCount,
        postMediaIsVideo,
        stickerUrl,
        mediaType: mediaType || (stickerUrl ? 'sticker' : undefined),
        customEmojiUrl,
      };
    });
}

export async function fetchNotificationsWeb(userId: string, limit = 60): Promise<any[]> {
  const { data, error } = await supabase
    .from('notifications')
    .select('id,actor_id,kind,title,body,target_post_id,target_tab,target_conversation_id,target_community_slug,metadata,read_at,created_at,actor:profiles!notifications_actor_id_fkey(id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url),target_post:posts!notifications_target_post_id_fkey(media_json)')
    .eq('user_id', userId)
    .order('created_at', { ascending: false })
    .limit(limit);
  if (error || !Array.isArray(data)) return [];
  return data;
}

export async function markNotificationsReadWeb(notificationId: string | null = null): Promise<boolean> {
  const { error } = await supabase.rpc('mark_notifications_read', {
    p_notification_id: notificationId,
  });
  return !error;
}

export async function markCallMissedWeb(callId: string): Promise<boolean> {
  if (!callId) return false;
  const { error } = await supabase.rpc('mark_call_missed', {
    p_call_id: callId,
  });
  return !error;
}

export async function sendPasswordResetEmailWeb(email: string): Promise<boolean> {
  const clean = email.trim();
  if (!clean || !clean.includes('@')) return false;
  const { error } = await supabase.auth.resetPasswordForEmail(clean, {
    redirectTo: 'https://app.kruzsocial.xyz?reset_password=1',
  });
  return !error;
}

export async function listProfileConnections(
  handle: string,
  kind: 'followers' | 'following',
  limit = 60,
): Promise<UserProfile[]> {
  const clean = handle.trim().replace(/^@+/, '').toLowerCase();
  const { data, error } = await supabase.rpc('list_profile_connections', {
    p_handle: clean,
    p_kind: kind,
    p_limit: limit,
  });
  if (error || !Array.isArray(data)) return [];
  return data.map((row: any) => ({
    ...mapProfileRow({ ...row, id: row.user_id || row.id }),
    followsMe: Boolean(row.follows_me),
  }));
}

export async function joinCommunity(slug: string): Promise<{ membersCount?: number; ok: boolean }> {
  const { data, error } = await supabase.rpc('join_community', { p_slug: slug });
  if (error) return { ok: false };
  const mc = (data as any)?.members_count;
  return { ok: true, membersCount: typeof mc === 'number' ? mc : undefined };
}

export async function leaveCommunity(slug: string): Promise<{ membersCount?: number; ok: boolean }> {
  const { data, error } = await supabase.rpc('leave_community', { p_slug: slug });
  if (error) return { ok: false };
  const mc = (data as any)?.members_count;
  return { ok: true, membersCount: typeof mc === 'number' ? mc : undefined };
}

export async function insertComment(
  postId: string,
  authorId: string,
  body: string,
  parentId?: string | null,
  anonymousMask = false,
  mediaUrl?: string | null,
  linkPreview?: LinkPreviewData | null,
): Promise<{ id: string } | null> {
  const payload: Record<string, unknown> = {
    post_id: postId,
    author_id: authorId,
    parent_comment_id: parentId || null,
    body,
    anonymous_mask: anonymousMask,
  };
  if (mediaUrl) payload.media_url = mediaUrl;
  if (linkPreview) payload.link_preview_json = linkPreview;
  const { data, error } = await supabase
    .from('post_comments')
    .insert(payload)
    .select('id')
    .single();
  if (error || !data) return null;
  return { id: String(data.id) };
}

export async function editOwnComment(
  commentId: string,
  bodyOrOpts: string | { body?: string; mediaUrl?: string | null; clearMedia?: boolean },
): Promise<{ ok: boolean; body?: string; mediaUrl?: string | null; editedAt?: string; editCount?: number; editsRemaining?: number; error?: string }> {
  const opts = typeof bodyOrOpts === 'string' ? { body: bodyOrOpts } : bodyOrOpts;
  let uploadedUrl: string | null | undefined = opts.mediaUrl;
  if (uploadedUrl && /^(blob:|data:)/i.test(uploadedUrl)) {
    const { data: userData } = await supabase.auth.getUser();
    const uid = userData?.user?.id;
    if (uid) {
      try {
        const blob = await fetch(uploadedUrl).then((r) => r.blob());
        const ext = (blob.type.split('/')[1] || 'jpg').replace(/[^a-z0-9]/gi, '') || 'jpg';
        const file = new File([blob], `edit-${Date.now()}.${ext}`, { type: blob.type || 'image/jpeg' });
        const up = await uploadKruzMedia(uid, file, 'comments');
        if (up) uploadedUrl = up;
      } catch {
        // leave uploadedUrl as-is on fetch failure
      }
    }
  }
  const { data, error } = await supabase.rpc('edit_own_comment', {
    p_comment_id: commentId,
    p_body: opts.body ?? null,
    p_media_url: opts.clearMedia ? null : (uploadedUrl ?? null),
    p_clear_media: Boolean(opts.clearMedia),
  });
  if (error) return { ok: false, error: error.message };
  const row = (data && typeof data === 'object') ? (data as any) : {};
  return {
    ok: true,
    body: row.body,
    mediaUrl: row.media_url ?? null,
    editedAt: row.edited_at,
    editCount: Number(row.edit_count ?? 0),
    editsRemaining: Number(row.edits_remaining ?? 0),
  };
}

export async function deleteOwnCommentAny(
  commentId?: string | null,
  postId?: string | null,
  body?: string | null,
): Promise<boolean> {
  const uuidRe = /^[0-9a-fA-F-]{36}$/;
  const cleanCommentId = commentId && commentId.trim() ? commentId.trim() : null;
  const cleanPostId = postId && uuidRe.test(postId) ? postId : null;
  const { data, error } = await supabase.rpc('delete_own_comment_any', {
    p_comment_id: cleanCommentId,
    p_post_id: cleanPostId,
    p_body: body ?? null,
  });
  if (!error && data && typeof data === 'object') {
    const rawDel = (data as Record<string, unknown>).deleted;
    if (typeof rawDel === 'number') return rawDel > 0;
    if (typeof rawDel === 'boolean') return rawDel;
  }
  if (cleanCommentId && uuidRe.test(cleanCommentId)) {
    const fallback = await supabase.from('post_comments').delete({ count: 'exact' }).eq('id', cleanCommentId);
    return !fallback.error && (fallback.count ?? 0) > 0;
  }
  return false;
}

export interface EngagementResult {
  ok: boolean;
  active?: boolean;
  code?: string;
  deletedReason?: string;
  message?: string;
}

export async function fetchPostAvailability(postId: string): Promise<{ status: string; kind?: string; community_slug?: string | null } | null> {
  if (!postId) return null;
  const { data, error } = await supabase.rpc('get_post_availability', { p_post_id: postId });
  if (error || !data || typeof data !== 'object') return null;
  return data as any;
}

export async function togglePostEngagementDetailed(
  postId: string,
  kind: 'like' | 'repost' | 'bookmark',
  note?: string | null,
): Promise<EngagementResult> {
  const { data, error } = await supabase.rpc('toggle_post_engagement', {
    p_post_id: postId,
    p_kind: kind,
    p_note: note ?? null,
  });
  if (error) return { ok: false, code: 'NETWORK', message: error.message };
  if (!data || typeof data !== 'object') return { ok: false, code: 'UNKNOWN' };
  const d = data as any;
  return {
    ok: Boolean(d.ok),
    active: d.active != null ? Boolean(d.active) : undefined,
    code: d.code ? String(d.code) : undefined,
    deletedReason: d.deleted_reason ? String(d.deleted_reason) : undefined,
    message: d.message ? String(d.message) : undefined,
  };
}

export async function togglePostEngagement(postId: string, kind: 'like' | 'repost' | 'bookmark'): Promise<boolean> {
  return (await togglePostEngagementDetailed(postId, kind)).ok;
}

export interface ReelRepostResult {
  ok: boolean;
  active?: boolean;
  note?: string;
  repostsCount?: number;
  code?: string;
  message?: string;
}

export async function setPostRepost(
  postId: string,
  active: boolean,
  note?: string | null,
): Promise<ReelRepostResult> {
  const { data, error } = await supabase.rpc('set_post_repost', {
    p_post_id: postId,
    p_active: active,
    p_note: note === undefined ? null : note,
  });
  if (error) return { ok: false, code: 'NETWORK', message: error.message };
  if (!data || typeof data !== 'object') return { ok: false, code: 'UNKNOWN' };
  const d = data as any;
  return {
    ok: Boolean(d.ok),
    active: d.active != null ? Boolean(d.active) : active,
    note: typeof d.note === 'string' ? d.note : '',
    repostsCount: typeof d.reposts_count === 'number' ? d.reposts_count : undefined,
    code: d.code ? String(d.code) : undefined,
    message: d.message ? String(d.message) : undefined,
  };
}

export interface ProfileRepostedReelRow {
  reel: import('../types').ReelItem;
  repostNote: string;
  repostedAt: string;
}

export async function listProfileRepostedReels(handle: string, limit = 40): Promise<ProfileRepostedReelRow[]> {
  const clean = String(handle || '').trim().replace(/^@+/, '');
  if (!clean) return [];
  const { data, error } = await supabase.rpc('list_profile_reposted_reels', {
    p_handle: clean,
    p_limit: Math.max(1, Math.min(100, limit)),
  });
  if (error || !Array.isArray(data)) return [];
  return data.map((r: any) => {
    const mediaArr: any[] = Array.isArray(r.media_json) ? r.media_json : [];
    const videoItem = mediaArr.find((m) => m?.type === 'video' || /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(String(m?.url || '')));
    const firstMedia = videoItem || mediaArr[0];
    const thumbUrl = firstMedia?.thumbnail_url || firstMedia?.poster_url || firstMedia?.cover_url || firstMedia?.url || '';
    const tier = String(r.author_tier || 'free').toLowerCase();
    const dn = String(r.author_name || r.author_handle || 'User');
    return {
      repostNote: typeof r.repost_note === 'string' ? r.repost_note : '',
      repostedAt: String(r.reposted_at || ''),
      reel: {
        id: String(r.post_id),
        creator: {
          id: String(r.author_id || ''),
          name: dn,
          handle: String(r.author_handle || 'creator'),
          initials: dn.split(/\s+/).map((w: string) => w[0]).join('').slice(0, 2).toUpperCase() || 'K',
          accentColor: '#2E323B',
          avatarUrl: r.author_avatar_url || undefined,
          avatarShape: resolveAvatarShape(tier, r.author_avatar_shape),
          campus: String(r.campus || 'ALL'),
          department: '',
          level: '',
          bio: '',
          verified: tier !== 'free' && tier !== '',
          kycVerified: false,
          isOrg: tier.startsWith('org_'),
          isGov: tier === 'gov' || tier === 'gov_school',
          affiliatedOrg: r.affiliated_org || undefined,
          affiliatedOrgAvatarUrl: r.affiliated_org_avatar_url || undefined,
          following: 0,
          followers: 0,
          karma: 0,
          subscriptionTier: tier as any,
        },
        caption: String(r.caption || ''),
        soundTitle: String(r.sound_title || 'Original audio'),
        videoPosterUrl: String(thumbUrl || ''),
        videoUrl: String(videoItem?.url || firstMedia?.url || ''),
        thumbnailUrl: thumbUrl ? String(thumbUrl) : undefined,
        badgeText: r.is_live_pk ? 'LIVE PK' : 'REEL',
        category: r.is_live_pk ? 'live' : 'for-you',
        durationSec: 15,
        timeAgo: relativeTime(r.created_at),
        createdAt: r.created_at || undefined,
        likes: Number(r.likes_count || 0),
        comments: [],
        commentCount: Number(r.replies_count || 0),
        reposts: Number(r.reposts_count || 0),
        shares: Number(r.reposts_count || 0),
        isLivePk: Boolean(r.is_live_pk),
        views: Number(r.views_count || 0),
      },
    };
  });
}

/** Account ID registered with fortunedomination@gmail.com — always pinned #1 in Who to Follow. */
export const PINNED_WHO_TO_FOLLOW_ID = 'b388ea86-562a-4059-93e1-a396942860a1';
export const MAX_WHO_TO_FOLLOW = 10;

/**
 * 1-tap Squads vote toggle/switch for silent downvote UX:
 *  - Tapping the active arrow removes the vote (0).
 *  - Tapping the opposite arrow switches straight to that direction (-1 <-> +1) in 1 tap.
 */
export function nextSquadVote(currentVote: -1 | 0 | 1, direction: -1 | 1): -1 | 0 | 1 {
  return currentVote === direction ? 0 : direction;
}

/**
 * Computes optimistic silent-downvote state with equal 1:1 ranking weight:
 *  - Displayed count (`upvotes`) only reflects upvotes (never drops on silent downvote, never goes negative).
 *  - `downvotes` tracks real downvotes silently so `netScore = upvotes - downvotes` gives exact 1:1 weight.
 */
export function applySilentSquadVote(
  upvotes: number,
  downvotes: number,
  currentVote: -1 | 0 | 1,
  direction: -1 | 1,
): { vote: -1 | 0 | 1; upvotes: number; downvotes: number; netScore: number } {
  const vote = nextSquadVote(currentVote, direction);
  const upDelta = (vote === 1 ? 1 : 0) - (currentVote === 1 ? 1 : 0);
  const downDelta = (vote === -1 ? 1 : 0) - (currentVote === -1 ? 1 : 0);
  const nextUp = Math.max(0, upvotes + upDelta);
  const nextDown = Math.max(0, downvotes + downDelta);
  return { vote, upvotes: nextUp, downvotes: nextDown, netScore: nextUp - nextDown };
}

/**
 * Builds the Who to Follow list:
 *  - Deduplicates by handle and excludes `selfHandle`.
 *  - Pins `fortunedomination@gmail.com` (`PINNED_WHO_TO_FOLLOW_ID` / `isFeatured` / `@fortune`) at index 0.
 *  - Returns all eligible users when total <= `maxCount` (10).
 *  - Shuffles the non-pinned pool when total > `maxCount` and caps at `maxCount`.
 */
export function buildWhoToFollowList<T extends { id?: string; handle: string; isFeatured?: boolean }>(
  items: T[],
  selfHandle?: string,
  maxCount = MAX_WHO_TO_FOLLOW,
  rng: () => number = Math.random,
): T[] {
  const selfKey = (selfHandle || '').replace(/^@/, '').toLowerCase();
  const seen = new Set<string>();
  const unique: T[] = [];
  for (const item of items) {
    const h = (item?.handle || '').replace(/^@/, '').toLowerCase();
    if (!h || h === selfKey || seen.has(h)) continue;
    seen.add(h);
    unique.push(item);
  }
  const isPinned = (item: T) =>
    item.id === PINNED_WHO_TO_FOLLOW_ID ||
    Boolean(item.isFeatured) ||
    (item.handle || '').replace(/^@/, '').toLowerCase() === 'fortune';

  const pinned = unique.find(isPinned);
  const others = unique.filter((x) => x !== pinned);

  if (unique.length > maxCount) {
    for (let i = others.length - 1; i > 0; i -= 1) {
      const j = Math.floor(rng() * (i + 1));
      const tmp = others[i];
      others[i] = others[j];
      others[j] = tmp;
    }
  }

  const limit = Math.max(0, maxCount - (pinned ? 1 : 0));
  return pinned ? [pinned, ...others.slice(0, limit)] : others.slice(0, maxCount);
}

export async function setSquadVote(
  postId: string,
  direction: -1 | 0 | 1,
): Promise<{ ok: boolean; vote: -1 | 0 | 1; upvotes: number; downvotes: number; score: number } | null> {
  const { data, error } = await supabase.rpc('set_squad_vote', { p_post_id: postId, p_direction: direction });
  if (error || !data) return null;
  const r: any = data;
  const v = Number(r.vote ?? direction);
  const up = Number(r.upvotes_count ?? Math.max(0, Number(r.score ?? 0)));
  const down = Number(r.downvotes_count ?? 0);
  return {
    ok: Boolean(r.ok),
    vote: v === 1 ? 1 : v === -1 ? -1 : 0,
    upvotes: up,
    downvotes: down,
    score: Number(r.score ?? (up - down)),
  };
}

export async function togglePollVote(postId: string, optionId: string): Promise<boolean> {
  const { error } = await supabase.rpc('toggle_poll_vote', { p_post_id: postId, p_option_id: optionId });
  return !error;
}

export async function sendMessageDetailed(
  conversationId: string,
  senderId: string,
  body: string,
  storyReply?: Record<string, any> | null,
  opts?: {
    replyToId?: string | null;
    mediaUrl?: string;
    mediaType?: 'image' | 'video' | 'audio' | 'gif' | 'sticker' | 'post';
    isVoiceNote?: boolean;
    voiceDuration?: string;
    attachment?: Record<string, any> | null;
    linkPreview?: LinkPreviewData | null;
  },
): Promise<{ ok: true; id: string } | { ok: false; error: string }> {
  const payload: Record<string, any> = { conversation_id: conversationId, sender_id: senderId, body };
  if (opts?.replyToId && /^[0-9a-f-]{36}$/i.test(opts.replyToId)) {
    payload.reply_to_id = opts.replyToId;
  }
  if (storyReply) payload.story_reply = storyReply;
  if (opts?.mediaUrl) payload.media_url = opts.mediaUrl;
  if (opts?.mediaType) payload.media_type = opts.mediaType;
  if (opts?.isVoiceNote) {
    payload.is_voice_note = true;
    if (opts.voiceDuration) payload.voice_duration = opts.voiceDuration;
  }
  if (opts?.attachment) payload.attachment = opts.attachment;
  if (opts?.linkPreview) payload.link_preview_json = opts.linkPreview;
  const { data, error } = await supabase
    .from('messages')
    .insert(payload)
    .select('id')
    .single();
  if (error || !data) {
    return { ok: false, error: error?.message || 'Message could not be sent.' };
  }
  return { ok: true, id: String(data.id) };
}

export async function sendMessage(
  conversationId: string,
  senderId: string,
  body: string,
  storyReply?: Record<string, any> | null,
  opts?: {
    replyToId?: string | null;
    mediaUrl?: string;
    mediaType?: 'image' | 'video' | 'audio' | 'gif' | 'sticker' | 'post';
    isVoiceNote?: boolean;
    voiceDuration?: string;
    attachment?: Record<string, any> | null;
    linkPreview?: LinkPreviewData | null;
  },
): Promise<{ id: string } | null> {
  const res = await sendMessageDetailed(conversationId, senderId, body, storyReply, opts);
  return res.ok ? { id: res.id } : null;
}

export async function fetchConversationMessages(conversationId: string, limit = 60): Promise<any[]> {
  const { data } = await supabase
    .from('messages')
    .select('*')
    .eq('conversation_id', conversationId)
    .order('created_at', { ascending: false })
    .limit(limit);
  return Array.isArray(data) ? data.slice().reverse() : [];
}

/** Ephemeral Snapchat-style DM-only typing push alert (no DB notification row). */
export async function triggerDmTypingPush(conversationId: string): Promise<void> {
  if (!conversationId) return;
  try {
    const { data } = await supabase.auth.getSession();
    const token = data?.session?.access_token;
    if (!token) return;
    const base = String(((import.meta as any)?.env?.VITE_KRUZ_API_URL) || KRUZ_API_BASE).replace(/\/+$/, '');
    await fetch(`${base}/v1/chat/typing-push`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${token}`,
      },
      body: JSON.stringify({ conversationId }),
    });
  } catch {
    // non-fatal best-effort ephemeral push
  }
}

export async function getTheSquareOverview(args?: { msgLimit?: number; memberQuery?: string; memberLimit?: number }) {
  const { data, error } = await supabase.rpc('get_the_square_admin_overview', {
    p_msg_limit: args?.msgLimit ?? 60,
    p_member_query: args?.memberQuery ?? '',
    p_member_limit: args?.memberLimit ?? 80,
  });
  if (error || !data) return { ok: false as const, error: error?.message || 'Could not load The Square.' };
  return data as {
    ok: boolean;
    error?: string;
    can_admin?: boolean;
    square?: {
      id: string;
      title: string;
      description: string;
      avatar_url?: string | null;
      slow_mode_seconds: number;
      is_read_only: boolean;
      members_count: number;
      moderators_count: number;
      banned_count: number;
    };
    messages?: any[];
    members?: any[];
    bans?: any[];
  };
}

export async function updateTheSquareSettings(patch: {
  title?: string | null;
  description?: string | null;
  avatarUrl?: string | null;
  slowModeSeconds?: number | null;
  isReadOnly?: boolean | null;
}) {
  const { data, error } = await supabase.rpc('update_the_square_settings', {
    p_title: patch.title ?? null,
    p_description: patch.description ?? null,
    p_avatar_url: patch.avatarUrl === undefined ? null : patch.avatarUrl,
    p_slow_mode_seconds: patch.slowModeSeconds ?? null,
    p_is_read_only: patch.isReadOnly ?? null,
  });
  if (error || !data) return { ok: false, error: error?.message || 'Could not update The Square.' };
  return data as { ok: boolean; error?: string; square?: any };
}

export async function setGroupJoinNotifications(conversationId: string, enabled: boolean) {
  const { data, error } = await supabase.rpc('set_group_join_notifications', {
    p_conversation_id: conversationId,
    p_enabled: enabled,
  });
  if (error || !data) return { ok: false, error: error?.message || 'Could not update notification preference.' };
  return data as { ok: boolean; notify_member_joins?: boolean; error?: string };
}

export async function setGroupSlowMode(conversationId: string, seconds: number) {
  const { data, error } = await supabase.rpc('set_group_slow_mode', {
    p_conversation_id: conversationId,
    p_seconds: seconds,
  });
  if (error || !data) return { ok: false, error: error?.message || 'Could not update slow mode.' };
  return data as { ok: boolean; slow_mode_seconds?: number; error?: string };
}

export async function manageSquareMember(args: {
  targetUserId: string;
  action: 'promote_mod' | 'demote_mod' | 'mute' | 'unmute' | 'ban' | 'unban';
  durationMinutes?: number;
  reason?: string;
}) {
  const { data, error } = await supabase.rpc('manage_square_member', {
    p_target_user_id: args.targetUserId,
    p_action: args.action,
    p_duration_minutes: args.durationMinutes ?? null,
    p_reason: args.reason ?? '',
  });
  if (error || !data) return { ok: false, error: error?.message || 'Could not update member.' };
  return data as { ok: boolean; error?: string; muted_until?: string | null; members_count?: number };
}

export async function squareDeleteMessage(messageId: string) {
  const { data, error } = await supabase.rpc('square_delete_message', { p_message_id: messageId });
  if (error || !data) return { ok: false, error: error?.message || 'Could not delete message.' };
  return data as { ok: boolean; error?: string };
}

export async function squarePinMessage(messageId: string, pin?: boolean | null) {
  const { data, error } = await supabase.rpc('square_pin_message', {
    p_message_id: messageId,
    p_pin: pin ?? null,
  });
  if (error || !data) return { ok: false, error: error?.message || 'Could not pin message.' };
  return data as { ok: boolean; pinned?: boolean; error?: string };
}

export async function editMessage(messageId: string, body: string): Promise<boolean> {
  const { error } = await supabase
    .from('messages')
    .update({ body, edited_at: new Date().toISOString() })
    .eq('id', messageId);
  return !error;
}

export async function unsendMessage(messageId: string): Promise<boolean> {
  const { error } = await supabase
    .from('messages')
    .update({ unsent_at: new Date().toISOString(), body: '' })
    .eq('id', messageId);
  return !error;
}

export async function markConversationRead(conversationId: string, userId: string): Promise<boolean> {
  const { error: rpcErr } = await supabase.rpc('mark_conversation_messages_read', { p_conversation_id: conversationId });
  if (!rpcErr) return true;
  const { error } = await supabase
    .from('conversation_members')
    .update({ unread_count: 0 })
    .eq('conversation_id', conversationId)
    .eq('user_id', userId);
  return !error;
}

export async function markConversationDelivered(conversationId: string): Promise<boolean> {
  if (!conversationId) return false;
  const { error } = await supabase.rpc('mark_conversation_messages_delivered', { p_conversation_id: conversationId });
  return !error;
}

export interface DmPrivacySettings {
  dm_policy: 'everyone' | 'verified' | 'campus' | 'following' | 'mutuals' | 'subscribers' | 'nobody';
  dm_min_account_age_days: 0 | 7 | 30;
  dm_route_non_mutuals_to_requests: boolean;
  dm_allow_media_in_requests: boolean;
  dm_read_receipts_in_requests: boolean;
  dm_allow_group_invites: 'everyone' | 'following' | 'mutuals' | 'nobody';
}

export interface MessageRequestItem {
  conversation_id: string;
  other_user_id: string;
  display_name: string;
  handle: string;
  avatar_url?: string;
  account_tier: string;
  verified: boolean;
  campus?: string;
  affiliated_org?: string;
  account_age_days: number;
  dm_request_reason: string;
  last_message_body: string;
  last_message_at?: string;
  last_message_has_media?: boolean;
}

export const DEFAULT_DM_PRIVACY_SETTINGS: DmPrivacySettings = {
  dm_policy: 'everyone',
  dm_min_account_age_days: 0,
  dm_route_non_mutuals_to_requests: true,
  dm_allow_media_in_requests: false,
  dm_read_receipts_in_requests: false,
  dm_allow_group_invites: 'following',
};

export async function getDmPrivacySettings(): Promise<DmPrivacySettings | null> {
  const { data, error } = await supabase.rpc('get_dm_privacy_settings');
  if (error || !data) return null;
  const d = data as Record<string, any>;
  return {
    dm_policy: d.dm_policy || 'everyone',
    dm_min_account_age_days: (Number(d.dm_min_account_age_days || 0) as 0 | 7 | 30),
    dm_route_non_mutuals_to_requests: d.dm_route_non_mutuals_to_requests !== false,
    dm_allow_media_in_requests: Boolean(d.dm_allow_media_in_requests),
    dm_read_receipts_in_requests: Boolean(d.dm_read_receipts_in_requests),
    dm_allow_group_invites: d.dm_allow_group_invites || 'following',
  };
}

export async function updateDmPrivacySettings(
  next: DmPrivacySettings,
): Promise<{ ok: boolean; error?: string }> {
  const { error } = await supabase.rpc('update_dm_privacy_settings', {
    p_dm_policy: next.dm_policy,
    p_min_account_age_days: next.dm_min_account_age_days,
    p_route_non_mutuals: next.dm_route_non_mutuals_to_requests,
    p_allow_media_in_requests: next.dm_allow_media_in_requests,
    p_read_receipts_in_requests: next.dm_read_receipts_in_requests,
    p_allow_group_invites: next.dm_allow_group_invites,
  });
  if (error) return { ok: false, error: error.message };
  return { ok: true };
}

export async function listMessageRequests(): Promise<{ allowMedia: boolean; requests: MessageRequestItem[] }> {
  const { data, error } = await supabase.rpc('list_message_requests');
  if (error || !data) return { allowMedia: false, requests: [] };
  const d = data as Record<string, any>;
  return {
    allowMedia: Boolean(d.allow_media),
    requests: Array.isArray(d.requests) ? (d.requests as MessageRequestItem[]) : [],
  };
}

export async function respondToMessageRequest(
  conversationId: string,
  action: 'accept' | 'decline' | 'block',
): Promise<{ ok: boolean; error?: string }> {
  const { error } = await supabase.rpc('respond_to_message_request', {
    p_conversation_id: conversationId,
    p_action: action,
  });
  if (error) return { ok: false, error: error.message };
  return { ok: true };
}

export async function markConversationUnread(conversationId: string, userId: string): Promise<boolean> {
  const { error: rpcErr } = await supabase.rpc('mark_conversation_unread', { p_conversation_id: conversationId });
  if (!rpcErr) return true;
  const { error } = await supabase
    .from('conversation_members')
    .update({ unread_count: 1 })
    .eq('conversation_id', conversationId)
    .eq('user_id', userId);
  return !error;
}

export async function togglePinMessage(
  conversationId: string,
  messageId: string,
): Promise<{ ok: boolean; pinned?: boolean; count?: number; limit?: number; error?: string }> {
  const { data, error } = await supabase.rpc('toggle_pin_message', {
    p_conversation_id: conversationId,
    p_message_id: messageId,
  });
  if (error || !data) return { ok: false, error: 'Could not update pin right now.' };
  return data as any;
}

export async function togglePinConversation(
  conversationId: string,
): Promise<{ ok: boolean; pinned?: boolean; count?: number; limit?: number; error?: string }> {
  const { data, error } = await supabase.rpc('toggle_pin_conversation', {
    p_conversation_id: conversationId,
  });
  if (error || !data) return { ok: false, error: 'Could not pin chat right now.' };
  return data as any;
}

export async function listMessageReaders(
  messageId: string,
): Promise<{ totalMembers: number; readers: import('../types').MessageReader[] }> {
  const { data, error } = await supabase.rpc('list_message_readers', { p_message_id: messageId });
  if (error || !data || !(data as any).ok) return { totalMembers: 0, readers: [] };
  const rows = Array.isArray((data as any).readers) ? (data as any).readers : [];
  return {
    totalMembers: Number((data as any).total_members || 0),
    readers: rows.map((r: any) => {
      const tier = String(r.account_tier || 'free').toLowerCase();
      return {
        userId: String(r.user_id || ''),
        handle: String(r.handle || ''),
        displayName: String(r.display_name || r.handle || ''),
        avatarUrl: r.avatar_url || undefined,
        isSquare: resolveAvatarShape(tier, r.avatar_shape) === 'square',
        verified: tier !== 'free' && tier !== '',
        isGov: tier === 'gov' || tier === 'gov_school',
        affiliatedOrg: r.affiliated_org || undefined,
        affiliatedOrgAvatarUrl: r.affiliated_org_avatar_url || undefined,
        readAt: r.read_at ? relativeTime(r.read_at) : '',
      };
    }),
  };
}

export async function recordProfileVisit(targetHandle: string): Promise<void> {
  const clean = targetHandle.trim().replace(/^@+/, '');
  if (!clean) return;
  await supabase.rpc('record_profile_visit', { p_target_handle: clean, p_target_user_id: null }).then(() => {}, () => {});
}

export async function recordStoryView(storyId: string): Promise<{ ok: boolean; viewsCount?: number; likesCount?: number }> {
  const { data, error } = await supabase.rpc('record_story_view', { p_story_id: storyId });
  if (error || !data) return { ok: false };
  return { ok: Boolean((data as any).ok), viewsCount: Number((data as any).views_count ?? 0), likesCount: Number((data as any).likes_count ?? 0) };
}

export async function batchRecordPostViews(
  events: Array<{
    post_id: string;
    dwell_ms: number;
    watch_ratio?: number;
    completed?: boolean;
    rewatches?: number;
    skipped?: boolean;
    detail_opened?: boolean;
  }>,
): Promise<Record<string, number> | null> {
  if (!events.length) return null;
  const { data, error } = await supabase.rpc('batch_record_post_views', { p_events: events });
  if (error || !data || !(data as any).ok) return null;
  const counts = (data as any).counts;
  if (!counts || typeof counts !== 'object') return {};
  const out: Record<string, number> = {};
  for (const [k, v] of Object.entries(counts)) {
    const n = Number(v);
    if (Number.isFinite(n) && n >= 0) out[k] = n;
  }
  return out;
}

export async function fetchMyRankingSignals(): Promise<import('./feedTelemetry').RankingSignals | null> {
  const { data, error } = await supabase.rpc('get_my_ranking_signals');
  if (error || !data || !(data as any).ok) return null;
  const d = data as any;
  const authorSignals: Record<string, import('./feedTelemetry').AuthorSignal> = {};
  if (d.author_signals && typeof d.author_signals === 'object') {
    for (const [handle, raw] of Object.entries(d.author_signals)) {
      const r = raw as any;
      authorSignals[handle.toLowerCase()] = {
        score: Number(r?.score || 0),
        dwellMs: Number(r?.dwell_ms || 0),
        views: Number(r?.views || 0),
        skips: Number(r?.skips || 0),
        engagements: Number(r?.engagements || 0),
      };
    }
  }
  const topicWeights: Record<string, number> = {};
  if (d.topic_weights && typeof d.topic_weights === 'object') {
    for (const [topic, score] of Object.entries(d.topic_weights)) {
      const n = Number(score);
      if (Number.isFinite(n)) topicWeights[topic.toLowerCase()] = n;
    }
  }
  return {
    interests: Array.isArray(d.interests) ? d.interests.map((x: any) => String(x)) : [],
    campus: String(d.campus || ''),
    homeHub: String(d.home_hub || ''),
    followingHandles: new Set(Array.isArray(d.following_handles) ? d.following_handles.map((x: any) => String(x).toLowerCase()) : []),
    joinedSquads: new Set(Array.isArray(d.joined_squads) ? d.joined_squads.map((x: any) => String(x).toLowerCase()) : []),
    blockedUserIds: new Set(Array.isArray(d.blocked_user_ids) ? d.blocked_user_ids.map((x: any) => String(x)) : []),
    hiddenPostIds: new Set(Array.isArray(d.hidden_post_ids) ? d.hidden_post_ids.map((x: any) => String(x)) : []),
    topicWeights,
    authorSignals,
  };
}

export async function seedOnboardingInterestSignals(interests: string[]): Promise<boolean> {
  const clean = interests.map((s) => s.trim()).filter(Boolean);
  if (!clean.length) return true;
  const { data, error } = await supabase.rpc('seed_onboarding_interest_signals', { p_interests: clean });
  return !error && Boolean((data as any)?.ok);
}

export async function toggleStoryLike(storyId: string): Promise<{ ok: boolean; liked?: boolean; viewsCount?: number; likesCount?: number }> {
  const { data, error } = await supabase.rpc('toggle_story_like', { p_story_id: storyId });
  if (error || !data) return { ok: false };
  return {
    ok: Boolean((data as any).ok),
    liked: Boolean((data as any).liked),
    viewsCount: Number((data as any).views_count ?? 0),
    likesCount: Number((data as any).likes_count ?? 0),
  };
}

export async function listStoryViewers(storyId: string): Promise<import('../types').StoryViewerRow[]> {
  const { data, error } = await supabase.rpc('list_story_viewers', { p_story_id: storyId });
  if (error || !Array.isArray(data)) return [];
  return data.map((v: any) => {
    const tier = String(v.account_tier || 'free');
    return {
      id: String(v.id),
      handle: String(v.handle || ''),
      displayName: String(v.display_name || v.handle || ''),
      avatarUrl: v.avatar_url || undefined,
      avatarShape: resolveAvatarShape(tier, v.avatar_shape),
      verified: tier !== 'free' && tier !== '',
      isOrg: tier.startsWith('org_'),
      isGov: tier === 'gov' || tier === 'gov_school',
      affiliatedOrg: v.affiliated_org && String(v.affiliated_org).toLowerCase() !== 'null' ? String(v.affiliated_org) : undefined,
      affiliatedOrgAvatarUrl: v.affiliated_org_avatar_url && String(v.affiliated_org_avatar_url).toLowerCase() !== 'null' ? String(v.affiliated_org_avatar_url) : undefined,
      liked: Boolean(v.liked),
      viewedAt: v.viewed_at ? relativeTime(v.viewed_at) : undefined,
    };
  });
}

export async function deleteOwnStory(storyId: string): Promise<boolean> {
  const { data, error } = await supabase.rpc('delete_own_story', { p_story_id: storyId });
  return !error && Boolean((data as any)?.deleted ?? true);
}

export async function toggleCommentEngagement(
  commentId: string,
  kind: 'like' | 'repost' | 'bookmark',
): Promise<{ ok: boolean; active?: boolean; likesCount?: number; repostsCount?: number; bookmarksCount?: number; quotesCount?: number }> {
  const { data, error } = await supabase.rpc('toggle_comment_engagement', { p_comment_id: commentId, p_kind: kind });
  if (error || !data) return { ok: false };
  return {
    ok: Boolean((data as any).ok),
    active: Boolean((data as any).active),
    likesCount: Number((data as any).likes_count ?? 0),
    repostsCount: Number((data as any).reposts_count ?? 0),
    bookmarksCount: Number((data as any).bookmarks_count ?? 0),
    quotesCount: Number((data as any).quotes_count ?? 0),
  };
}

function mapRepostedCommentRows(data: any[]): import('../types').RepostedCommentItem[] {
  return data
    .filter((o) => o?.id && o?.post_id)
    .map((o) => {
      const tier = String(o.account_tier || 'free');
      const isAnon = Boolean(o.anonymous_mask);
      const rHandle = String(o.reposter_handle || '');
      const cid = String(o.id);
      const repAt = String(o.reposted_at || '');
      const kind = o.post_kind === 'squad' || o.post_kind === 'reel' ? o.post_kind : 'pulse';
      return {
        id: cid,
        repostKey: `${rHandle}:${cid}:${repAt}`,
        reposterHandle: rHandle,
        reposterName: String(o.reposter_name || rHandle || 'Someone'),
        repostedAt: repAt || undefined,
        parentPostId: String(o.post_id),
        parentPostKind: kind,
        parentCommunitySlug: o.community_slug ? String(o.community_slug) : undefined,
        parentPostSnippet: String(o.post_body || ''),
        parentPostAuthorHandle: String(o.post_author_handle || ''),
        authorName: isAnon ? 'Anonymous' : String(o.display_name || o.handle || 'Member'),
        handle: isAnon ? 'anonymous' : String(o.handle || ''),
        avatarUrl: isAnon ? undefined : o.avatar_url || undefined,
        avatarShape: isAnon ? 'circle' : resolveAvatarShape(tier, o.avatar_shape),
        verified: !isAnon && tier !== 'free' && tier !== '',
        isOrg: !isAnon && tier.startsWith('org_'),
        isGov: !isAnon && (tier === 'gov' || tier === 'gov_school'),
        affiliatedOrg: !isAnon && o.affiliated_org && String(o.affiliated_org).toLowerCase() !== 'null' ? String(o.affiliated_org) : undefined,
        affiliatedOrgAvatarUrl: !isAnon && o.affiliated_org_avatar_url && String(o.affiliated_org_avatar_url).toLowerCase() !== 'null' ? String(o.affiliated_org_avatar_url) : undefined,
        body: String(o.body || ''),
        mediaUrl: o.media_url || undefined,
        timeAgo: relativeTime(o.created_at),
        likes: Number(o.likes_count || 0),
        reposts: Number(o.reposts_count || 0),
        quotes: Number(o.quotes_count || 0),
        liked: Boolean(o.viewer_liked),
        reposted: Boolean(o.viewer_reposted),
        bookmarked: Boolean(o.viewer_bookmarked),
      };
    });
}

export async function listProfileRepostedComments(handle: string, limit = 40): Promise<import('../types').RepostedCommentItem[]> {
  const clean = String(handle || '').trim().replace(/^@+/, '');
  if (!clean) return [];
  const { data, error } = await supabase.rpc('list_profile_reposted_comments', { p_handle: clean, p_limit: limit });
  if (error || !Array.isArray(data)) return [];
  return mapRepostedCommentRows(data);
}

export async function listFeedRepostedComments(limit = 20): Promise<import('../types').RepostedCommentItem[]> {
  const { data, error } = await supabase.rpc('list_feed_reposted_comments', { p_limit: limit });
  if (error || !Array.isArray(data)) return [];
  return mapRepostedCommentRows(data);
}

export async function fetchSinglePostByIdWithComments(
  postId: string,
  currentUserId?: string | null,
): Promise<{ kind: 'pulse' | 'squad' | 'reel'; communitySlug?: string; pulse?: PulsePost; squad?: SquadPost; reel?: ReelItem } | null> {
  if (!postId || !/^[0-9a-fA-F-]{36}$/.test(postId)) return null;
  const [postRes, commentRes] = await Promise.all([
    supabase.from('posts').select('*, author:profiles!posts_author_id_fkey(*)').eq('id', postId).maybeSingle(),
    supabase
      .from('post_comments')
      .select('id,post_id,author_id,parent_comment_id,body,media_url,link_preview_json,likes_count,reposts_count,bookmarks_count,quotes_count,anonymous_mask,created_at,author:profiles!post_comments_author_id_fkey(id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url)')
      .eq('post_id', postId)
      .order('created_at', { ascending: true }),
  ]);
  const r: any = postRes.data;
  if (!r?.id) return null;
  const author = r.author ? mapProfileRow(r.author) : { ...EMPTY_PROFILE, id: r.author_id, name: 'Kruz User', handle: 'kruz_user' };
  const cRows: any[] = Array.isArray(commentRes.data) ? commentRes.data : [];
  const mediaItems: PostMediaItem[] = Array.isArray(r.media_json)
    ? r.media_json.map((m: any) => ({
        url: String(m.url || ''),
        type: m.type === 'video' ? 'video' : 'image',
        thumbnailUrl: m.thumbnail_url || m.poster_url || undefined,
      })).filter((m: PostMediaItem) => Boolean(m.url))
    : [];
  const kind: 'pulse' | 'squad' | 'reel' = r.kind === 'squad' ? 'squad' : r.kind === 'reel' ? 'reel' : 'pulse';

  if (kind === 'reel') {
    const reelAuthorId = String(r.author_id || '');
    const comments = assembleReelCommentTree(
      cRows.map((c) => {
        const isAnon = Boolean(c.anonymous_mask);
        const ca = !isAnon && c.author ? mapProfileRow(c.author) : { ...EMPTY_PROFILE, name: 'Anonymous', handle: 'Anonymous' };
        const cAuthorId = String(c.author_id || '');
        return {
          parentId: c.parent_comment_id ? String(c.parent_comment_id) : null,
          item: {
            id: String(c.id),
            authorId: !isAnon || (currentUserId && cAuthorId === currentUserId) ? cAuthorId : '',
            user: isAnon ? 'Anonymous' : ca.handle,
            initials: isAnon ? '?' : ca.initials,
            color: isAnon ? '#2C2C32' : ca.accentColor,
            avatarUrl: isAnon ? undefined : ca.avatarUrl,
            verified: !isAnon && ca.verified,
            isOrg: !isAnon && Boolean(ca.subscriptionTier?.startsWith('org_')),
            isGov: !isAnon && ca.isGov,
            isCreator: !isAnon && Boolean(reelAuthorId && cAuthorId === reelAuthorId),
            affiliatedOrg: isAnon ? undefined : ca.affiliatedOrg,
            affiliatedOrgAvatarUrl: isAnon ? undefined : ca.affiliatedOrgAvatarUrl,
            text: String(c.body || ''),
            timeAgo: relativeTime(c.created_at),
            likes: Number(c.likes_count || 0),
            reposts: Number(c.reposts_count || 0),
            anonymousMask: isAnon,
            replies: [],
          },
        };
      }),
    );
    const vid = mediaItems.find((m) => m.type === 'video')?.url || mediaItems[0]?.url;
    const poster = mediaItems[0]?.thumbnailUrl || mediaItems.find((m) => m.type === 'image')?.url;
    return {
      kind: 'reel',
      reel: {
        id: String(r.id),
        creator: author,
        caption: String(r.body || ''),
        soundTitle: String(r.sound_title || 'Original audio'),
        videoUrl: vid,
        thumbnailUrl: poster,
        videoPosterUrl: poster || '',
        durationSec: Number(r.duration_sec || 0),
        likes: Number(r.likes_count || 0),
        commentCount: Math.max(Number(r.replies_count || 0), cRows.length),
        reposts: Number(r.reposts_count || 0),
        shares: 0,
        badgeText: r.is_live_pk ? 'LIVE PK' : 'REEL',
        category: r.is_live_pk ? 'live' : 'for-you',
        timeAgo: relativeTime(r.created_at),
        comments,
      },
    };
  }

  if (kind === 'squad') {
    const postAuthorId = String(r.author_id || '');
    const comments = assembleSquadCommentTree(
      cRows.map((c) => {
        const isAnon = Boolean(c.anonymous_mask);
        const ca = !isAnon && c.author ? mapProfileRow(c.author) : { ...EMPTY_PROFILE, name: 'Anonymous', handle: 'Anonymous' };
        const cAuthorId = String(c.author_id || '');
        return {
          parentId: c.parent_comment_id ? String(c.parent_comment_id) : null,
          item: {
            id: String(c.id),
            authorId: !isAnon || (currentUserId && cAuthorId === currentUserId) ? cAuthorId : '',
            author: isAnon ? 'Anonymous' : ca.handle,
            authorAvatarUrl: isAnon ? undefined : ca.avatarUrl,
            authorAvatarShape: isAnon ? 'circle' : ca.avatarShape,
            authorVerified: !isAnon && Boolean(ca.verified),
            authorIsGov: !isAnon && Boolean(ca.isGov),
            affiliatedOrg: isAnon ? undefined : ca.affiliatedOrg,
            affiliatedOrgAvatarUrl: isAnon ? undefined : ca.affiliatedOrgAvatarUrl,
            campus: r.campus || 'ALL',
            timeAgo: relativeTime(c.created_at),
            body: String(c.body || ''),
            linkPreview: normalizeLinkPreview(c.link_preview_json),
            score: Number(c.likes_count || 0),
            reposts: Number(c.reposts_count || 0),
            quotes: Number(c.quotes_count || 0),
            isOp: Boolean(postAuthorId && cAuthorId === postAuthorId),
            anonymousMask: isAnon,
            children: [],
          },
        };
      }),
    );
    return {
      kind: 'squad',
      communitySlug: r.community_slug || 'k/general',
      squad: {
        id: String(r.id),
        community: String(r.community_slug || 'k/general'),
        communityColor: '#2C2C32',
        campus: r.campus || 'ALL',
        author: r.anonymous_mask ? 'Anonymous' : author.handle,
        authorAvatarUrl: r.anonymous_mask ? undefined : author.avatarUrl,
        authorAvatarShape: r.anonymous_mask ? 'circle' : author.avatarShape,
        authorVerified: !r.anonymous_mask && Boolean(author.verified),
        authorIsGov: !r.anonymous_mask && Boolean(author.isGov),
        anonymousMask: Boolean(r.anonymous_mask),
        timeAgo: relativeTime(r.created_at),
        flair: r.flair || (r.anonymous_mask ? 'Anonymous' : ''),
        flairId: r.flair_id || null,
        flairColor: r.flair_color || null,
        flairTextColor: r.flair_text_color || null,
        title: String(r.title || ''),
        body: String(r.body || ''),
        mediaItems,
        imageUrl: mediaItems[0]?.url,
        linkPreview: normalizeLinkPreview(r.link_preview_json),
        score: Number(r.upvotes_count || 0),
        downvotes: Number(r.downvotes_count || 0),
        replyCount: Math.max(Number(r.replies_count || 0), cRows.length),
        reposts: Number(r.reposts_count || 0),
        comments,
      },
    };
  }

  const pReplies = assemblePulseReplyTree(
    cRows.map((c) => {
      const isAnon = Boolean(c.anonymous_mask);
      const ca = !isAnon && c.author
        ? mapProfileRow(c.author)
        : { ...EMPTY_PROFILE, name: 'Anonymous', handle: 'anonymous', initials: '?', accentColor: '#2C2C32', avatarUrl: undefined, avatarShape: 'circle' as const, verified: false, isGov: false, affiliatedOrg: undefined, affiliatedOrgAvatarUrl: undefined };
      const cAuthorId = String(c.author_id || '');
      return {
        parentId: c.parent_comment_id ? String(c.parent_comment_id) : null,
        item: {
          id: String(c.id),
          authorId: !isAnon || (currentUserId && cAuthorId === currentUserId) ? cAuthorId : '',
          author: ca,
          body: String(c.body || ''),
          timeAgo: relativeTime(c.created_at),
          likes: Number(c.likes_count || 0),
          reposts: Number(c.reposts_count || 0),
          bookmarks: Number(c.bookmarks_count || 0),
          quotes: Number(c.quotes_count || 0),
          imageUrl: c.media_url ? String(c.media_url) : undefined,
          mediaItems: c.media_url ? [{ url: String(c.media_url), type: 'image' }] : undefined,
          linkPreview: normalizeLinkPreview(c.link_preview_json),
          anonymousMask: isAnon,
          replies: [],
        },
      };
    }),
  );
  return {
    kind: 'pulse',
    pulse: {
      id: String(r.id),
      author,
      timeAgo: relativeTime(r.created_at),
      timestampFull: relativeTime(r.created_at),
      body: String(r.body || ''),
      category: 'for-you',
      tags: [],
      views: Number(r.views_count || 0),
      likes: Number(r.likes_count || 0),
      reposts: Number(r.reposts_count || 0),
      bookmarks: Number(r.bookmarks_count || 0),
      mediaItems,
      imageUrl: mediaItems[0]?.url,
      replies: pReplies,
    } as PulsePost,
  };
}

export async function listBookmarkedComments(limit = 50): Promise<import('../types').BookmarkedCommentItem[]> {
  const { data, error } = await supabase.rpc('list_bookmarked_comments', { p_limit: limit });
  if (error || !Array.isArray(data)) return [];
  return data.map((b: any) => {
    const tier = String(b.account_tier || 'free');
    return {
      id: String(b.id),
      postId: String(b.post_id),
      postKind: (b.post_kind === 'squad' || b.post_kind === 'reel' ? b.post_kind : 'pulse'),
      postBody: String(b.post_body || ''),
      postAuthorHandle: String(b.post_author_handle || ''),
      authorName: String(b.display_name || b.handle || ''),
      handle: String(b.handle || ''),
      avatarUrl: b.avatar_url || undefined,
      avatarShape: resolveAvatarShape(tier, b.avatar_shape),
      verified: tier !== 'free' && tier !== '',
      isOrg: tier.startsWith('org_'),
      isGov: tier === 'gov' || tier === 'gov_school',
      affiliatedOrg: b.affiliated_org && String(b.affiliated_org).toLowerCase() !== 'null' ? String(b.affiliated_org) : undefined,
      affiliatedOrgAvatarUrl: b.affiliated_org_avatar_url && String(b.affiliated_org_avatar_url).toLowerCase() !== 'null' ? String(b.affiliated_org_avatar_url) : undefined,
      body: String(b.body || ''),
      likes: Number(b.likes_count || 0),
      reposts: Number(b.reposts_count || 0),
      quotes: Number(b.quotes_count || 0),
      viewerLiked: Boolean(b.viewer_liked),
      viewerReposted: Boolean(b.viewer_reposted),
      timeAgo: relativeTime(b.created_at),
    };
  });
}

export function mapSpaceRow(sp: any, myReminderIds: Set<string> = new Set()): AudioSpace {
  const host = sp?.host ? mapProfileRow(sp.host) : EMPTY_PROFILE;
  const statusRaw = String(sp?.status || (sp?.is_live ? 'live' : sp?.ended_at ? 'ended' : 'scheduled')).toLowerCase();
  const status: 'scheduled' | 'live' | 'ended' =
    statusRaw === 'scheduled' ? 'scheduled' : statusRaw === 'ended' ? 'ended' : 'live';
  const hostTier = String(sp?.host?.account_tier || 'free').toLowerCase();
  const hostIsOrg = hostTier.startsWith('org_');
  const hostIsSquare = resolveAvatarShape(hostTier, sp?.host?.avatar_shape) === 'square';
  const hostVerified = hostTier !== 'free' && hostTier.length > 0;
  const hostIsGov = hostTier === 'gov' || hostTier === 'gov_school';
  return {
    id: String(sp.id),
    title: String(sp.title || 'Kruz Space'),
    campus: String(sp.campus || 'ALL'),
    hostId: sp.host_id ? String(sp.host_id) : host.id || undefined,
    hostName: host.name || host.handle || 'Host',
    hostHandle: host.handle || undefined,
    hostInitials: host.initials || (host.name || 'H').slice(0, 2).toUpperCase(),
    hostAvatarUrl: host.avatarUrl,
    hostIsSquare,
    hostVerified,
    hostIsGov,
    hostAffiliatedOrg: host.affiliatedOrg,
    hostAffiliatedOrgAvatarUrl: host.affiliatedOrgAvatarUrl,
    hostColor: host.accentColor || '#2E323B',
    listeners: Number(sp.listeners_count ?? (status === 'live' ? 1 : 0)),
    peakListeners: Number(sp.peak_listeners ?? Math.max(1, Number(sp.listeners_count || 0))),
    remindersCount: Number(sp.reminders_count || 0),
    reminded: myReminderIds.has(String(sp.id)),
    recordSpace: Boolean(sp.record_space),
    status,
    scheduledFor: sp.scheduled_for || undefined,
    startedAt: sp.started_at || undefined,
    endedAt: sp.ended_at || undefined,
    postId: sp.post_id || undefined,
    audioUrl: sp.audio_url || undefined,
    durationSec: typeof sp.duration_sec === 'number' ? sp.duration_sec : undefined,
    topic: String(sp.topic || 'General'),
    isLive: status === 'live',
    speakers: [
      {
        name: host.name || host.handle || 'Host',
        role: 'Host',
        initials: host.initials || 'H',
        avatarUrl: host.avatarUrl,
        isSquare: hostIsSquare,
        color: host.accentColor || '#2E323B',
        speaking: status === 'live',
      },
    ],
  };
}

export async function createSpace(args: {
  title: string;
  topic: string;
  campus: string;
  scheduledForIso: string | null;
  recordSpace: boolean;
  postBody: string | null;
}): Promise<{ data: any | null; error: string | null }> {
  const { data, error } = await supabase.rpc('create_space', {
    p_title: args.title,
    p_topic: args.topic,
    p_campus: args.campus,
    p_scheduled_for: args.scheduledForIso,
    p_record_space: args.recordSpace,
    p_post_body: args.postBody,
  });
  if (error || !data) {
    return { data: null, error: error?.message || 'Could not create Space' };
  }
  return { data, error: null };
}

export async function startScheduledSpace(spaceId: string): Promise<any | null> {
  const { data, error } = await supabase.rpc('start_scheduled_space', { p_space_id: spaceId });
  if (error || !data) return null;
  return data;
}

export async function endSpace(spaceId: string): Promise<any | null> {
  const { data, error } = await supabase.rpc('end_space', { p_space_id: spaceId });
  if (error || !data) return null;
  return data;
}

export async function joinSpace(spaceId: string): Promise<{ ok: boolean; listenersCount?: number; peakListeners?: number }> {
  const { data, error } = await supabase.rpc('join_space', { p_space_id: spaceId });
  if (error || !data) return { ok: false };
  return {
    ok: Boolean((data as any).ok ?? true),
    listenersCount: Number((data as any).listeners_count ?? 1),
    peakListeners: Number((data as any).peak_listeners ?? 1),
  };
}

export async function leaveSpace(spaceId: string): Promise<{ ok: boolean; listenersCount?: number }> {
  const { data, error } = await supabase.rpc('leave_space', { p_space_id: spaceId });
  if (error || !data) return { ok: false };
  return { ok: true, listenersCount: Number((data as any).listeners_count ?? 0) };
}

export async function toggleSpaceReminder(spaceId: string): Promise<{ ok: boolean; reminded?: boolean; remindersCount?: number }> {
  const { data, error } = await supabase.rpc('toggle_space_reminder', { p_space_id: spaceId });
  if (error || !data) return { ok: false };
  return {
    ok: true,
    reminded: Boolean((data as any).reminded),
    remindersCount: Number((data as any).reminders_count ?? 0),
  };
}

export async function getPostMarketActivity(postId: string): Promise<{
  hasMarket: boolean;
  ticker?: string;
  sharesSupply: number;
  spotKz: number;
  volumeKz: number;
  creatorRoyaltiesKz: number;
  protocolFeesKz: number;
  holdersCount: number;
  heatScore: number;
  priceFloorKz: number;
  topHoldersPct: number;
  ownedShares: number;
  avgEntryKz: number;
  holders: Array<{
    userId: string;
    name: string;
    handle: string;
    avatarUrl?: string;
    accountTier: string;
    avatarShape: 'circle' | 'square';
    affiliatedOrg?: string;
    affiliatedOrgAvatarUrl?: string;
    shares: number;
    pct: number;
    isCreator: boolean;
    isYou: boolean;
  }>;
  recentTrades: Array<{
    id: string;
    traderName: string;
    traderHandle: string;
    traderAvatarUrl?: string;
    traderTier: string;
    traderShape: 'circle' | 'square';
    side: 'buy' | 'sell';
    shares: number;
    kzAmount: number;
    spotAfterKz: number;
    createdAt: string;
  }>;
  priceHistory: Array<{ t: string; p: number }>;
} | null> {
  const { data, error } = await supabase.rpc('get_post_market_activity', { p_post_id: postId });
  if (error || !data || typeof data !== 'object') return null;
  const r = data as Record<string, any>;
  return {
    hasMarket: Boolean(r.has_market),
    ticker: r.ticker ? String(r.ticker) : undefined,
    sharesSupply: Number(r.shares_supply || 0),
    spotKz: Number(r.spot_kz ?? (1 + 0.04 * Math.max(0, Number(r.shares_supply || 0)))),
    volumeKz: Number(r.volume_kz || 0),
    creatorRoyaltiesKz: Number(r.creator_royalties_kz || 0),
    protocolFeesKz: Number(r.protocol_fees_kz || 0),
    holdersCount: Number(r.holders_count || 0),
    heatScore: Number(r.heat_score || 0),
    priceFloorKz: Number(r.price_floor_kz || 0.1),
    topHoldersPct: Number(r.top_holders_pct || 0),
    ownedShares: Number(r.owned_shares || 0),
    avgEntryKz: Number(r.avg_entry_kz || 0),
    holders: Array.isArray(r.holders)
      ? r.holders.map((h: any) => ({
          userId: String(h.user_id || ''),
          name: String(h.name || h.handle || 'User'),
          handle: String(h.handle || 'user'),
          avatarUrl: h.avatar_url || undefined,
          accountTier: String(h.account_tier || 'free'),
          avatarShape: String(h.avatar_shape || 'circle') === 'square' && String(h.account_tier || '').startsWith('org_') ? 'square' : 'circle',
          affiliatedOrg: h.affiliated_org || undefined,
          affiliatedOrgAvatarUrl: h.affiliated_org_avatar_url || undefined,
          shares: Number(h.shares || 0),
          pct: Number(h.pct || 0),
          isCreator: Boolean(h.is_creator),
          isYou: Boolean(h.is_you),
        }))
      : [],
    recentTrades: Array.isArray(r.recent_trades)
      ? r.recent_trades.map((tr: any) => ({
          id: String(tr.id || ''),
          traderName: String(tr.trader_name || tr.trader_handle || 'User'),
          traderHandle: String(tr.trader_handle || 'user'),
          traderAvatarUrl: tr.trader_avatar_url || undefined,
          traderTier: String(tr.trader_tier || 'free'),
          traderShape: String(tr.trader_shape || 'circle') === 'square' && String(tr.trader_tier || '').startsWith('org_') ? 'square' : 'circle',
          side: tr.side === 'sell' ? 'sell' : 'buy',
          shares: Number(tr.shares || 0),
          kzAmount: Number(tr.kz_amount || 0),
          spotAfterKz: Number(tr.spot_after_kz || 0),
          createdAt: String(tr.created_at || ''),
        }))
      : [],
    priceHistory: Array.isArray(r.price_history)
      ? r.price_history.map((pt: any) => ({ t: String(pt.t || ''), p: Number(pt.p || 0) }))
      : [],
  };
}

export async function fetchPostMarketsHub(limit = 40): Promise<{ kzBalance: number; assets: PostMarketAsset[] } | null> {
  const { data, error } = await supabase.rpc('list_post_markets_hub', { p_limit: limit });
  if (error || !data || typeof data !== 'object') return null;
  const obj = data as Record<string, any>;
  const rows = Array.isArray(obj.markets) ? obj.markets : [];
  const assets: PostMarketAsset[] = rows.map((m: any) => {
    const firstM = Array.isArray(m.media_json) ? m.media_json[0] : null;
    const mUrl = firstM?.url || undefined;
    const mThumb = firstM?.thumbnail_url || firstM?.poster_url || firstM?.cover_url || undefined;
    const mTier = String(m.author_tier || 'free');
    const isVid = firstM?.type === 'video' || Boolean(mUrl && /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(mUrl));
    const postId = String(m.post_id || m.market_id || '');
    const supply = Number(m.shares_supply || 0);
    return {
      id: `pm-${postId}`,
      ticker: m.ticker || 'POST',
      postSnippet: String(m.post_snippet || ''),
      authorName: m.author_name || m.author_handle || 'Creator',
      authorHandle: m.author_handle || 'user',
      authorInitials: String(m.author_name || m.author_handle || 'K').slice(0, 2).toUpperCase(),
      authorAvatarUrl: m.author_avatar_url || undefined,
      authorIsSquare: resolveAvatarShape(mTier, m.author_avatar_shape) === 'square',
      authorColor: '#2E323B',
      authorTier: mTier as any,
      affiliatedOrg: m.affiliated_org && String(m.affiliated_org).trim().toLowerCase() !== 'null' ? String(m.affiliated_org) : undefined,
      affiliatedOrgAvatarUrl: m.affiliated_org_avatar_url && String(m.affiliated_org_avatar_url).trim().toLowerCase() !== 'null' ? String(m.affiliated_org_avatar_url) : undefined,
      campus: m.campus || 'ALL',
      sharesSupply: supply,
      heatScore: Number(m.heat_score || 0),
      ageHours: Math.max(0.2, (Date.now() - Date.parse(m.created_at || '')) / 3_600_000 || 1),
      spotKz: m.spot_kz != null ? Number(m.spot_kz) : 1 + 0.04 * supply,
      priceFloorKz: Number(m.price_floor_kz || 0.1),
      change24hPct: Number(m.change_24h_pct || 0),
      volumeKz: Number(m.volume_kz || 0),
      volume24hKz: Number(m.volume_24h_kz || 0),
      trades24h: Number(m.trades_24h || 0),
      marketCapKz: Number(m.market_cap_kz || 0),
      holders: Number(m.holders_count || 0),
      ownedShares: Number(m.owned_shares || 0),
      avgEntryKz: Number(m.avg_entry_kz || 0),
      sparkline: Array.isArray(m.sparkline_json)
        ? m.sparkline_json.map(Number).filter((n: number) => Number.isFinite(n))
        : [],
      views: Number(m.views_count || 0),
      category: 'campus',
      mediaUrl: mUrl,
      mediaItems: Array.isArray(m.media_json)
        ? m.media_json
            .map((it: any) => ({
              url: String(it?.url || ''),
              type: (it?.type === 'video' ? 'video' : 'image') as 'image' | 'video',
              thumbnailUrl: it?.thumbnail_url || it?.poster_url || undefined,
              durationLabel: it?.duration_label || undefined,
            }))
            .filter((it: any) => Boolean(it.url))
        : mUrl
          ? [{ url: mUrl, type: isVid ? 'video' : 'image', thumbnailUrl: mThumb }]
          : [],
      thumbnailUrl: mThumb,
      mediaCount: Array.isArray(m.media_json) ? m.media_json.length : 0,
      isVideo: isVid,
      postKind: (['pulse', 'squad', 'reel'].includes(String(m.post_kind || '').toLowerCase())
        ? String(m.post_kind).toLowerCase()
        : 'pulse') as 'pulse' | 'squad' | 'reel',
      traderChat: [],
    };
  });
  return { kzBalance: Number(obj.kz_balance ?? 0), assets };
}

export interface SpaceRoomParticipant {
  userId: string;
  name: string;
  handle: string;
  avatarUrl?: string;
  accountTier: string;
  avatarShape: 'circle' | 'square';
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  role: 'host' | 'cohost' | 'speaker' | 'listener';
  isMuted: boolean;
  handRaised: boolean;
  speaking: boolean;
}

export interface SpaceRoomMessage {
  id: string;
  userId: string;
  name: string;
  handle: string;
  avatarUrl?: string;
  accountTier: string;
  avatarShape: 'circle' | 'square';
  body: string;
  createdAt: string;
}

export interface SpaceRoomReaction {
  id: string;
  userId: string;
  emoji: string;
  createdAt: string;
}

export interface SpaceRoomState {
  ok: boolean;
  status: 'scheduled' | 'live' | 'ended';
  hostId?: string;
  listenersCount: number;
  participants: SpaceRoomParticipant[];
  messages: SpaceRoomMessage[];
  reactions: SpaceRoomReaction[];
}

export async function getSpaceRoomState(spaceId: string): Promise<SpaceRoomState | null> {
  const { data, error } = await supabase.rpc('get_space_room_state', { p_space_id: spaceId });
  if (error || !data) return null;
  const r: any = data;
  return {
    ok: Boolean(r.ok),
    status: r.status === 'ended' ? 'ended' : r.status === 'scheduled' ? 'scheduled' : 'live',
    hostId: r.host_id ? String(r.host_id) : undefined,
    listenersCount: Number(r.listeners_count || 0),
    participants: Array.isArray(r.participants)
      ? r.participants.map((p: any) => {
          const tier = String(p.account_tier || 'free').toLowerCase();
          return {
            userId: String(p.user_id || ''),
            name: String(p.name || p.handle || 'User'),
            handle: String(p.handle || 'user'),
            avatarUrl: p.avatar_url || undefined,
            accountTier: tier,
            avatarShape: resolveAvatarShape(tier, p.avatar_shape),
            affiliatedOrg: p.affiliated_org || undefined,
            affiliatedOrgAvatarUrl: p.affiliated_org_avatar_url || undefined,
            role: p.role === 'host' || p.role === 'cohost' || p.role === 'speaker' ? p.role : 'listener',
            isMuted: Boolean(p.is_muted),
            handRaised: Boolean(p.hand_raised),
            speaking: Boolean(p.speaking),
          };
        })
      : [],
    messages: Array.isArray(r.messages)
      ? r.messages.map((m: any) => {
          const tier = String(m.account_tier || 'free').toLowerCase();
          return {
            id: String(m.id || ''),
            userId: String(m.user_id || ''),
            name: String(m.name || m.handle || 'User'),
            handle: String(m.handle || 'user'),
            avatarUrl: m.avatar_url || undefined,
            accountTier: tier,
            avatarShape: resolveAvatarShape(tier, m.avatar_shape),
            body: String(m.body || ''),
            createdAt: String(m.created_at || ''),
          };
        })
      : [],
    reactions: Array.isArray(r.reactions)
      ? r.reactions.map((rx: any) => ({
          id: String(rx.id || ''),
          userId: String(rx.user_id || ''),
          emoji: String(rx.emoji || '🔥'),
          createdAt: String(rx.created_at || ''),
        }))
      : [],
  };
}

export async function setSpaceMute(spaceId: string, muted: boolean, targetUserId?: string): Promise<boolean> {
  const { error } = await supabase.rpc('set_space_mute', {
    p_space_id: spaceId,
    p_muted: muted,
    p_target_user_id: targetUserId ?? null,
  });
  return !error;
}

export async function toggleSpaceHand(spaceId: string, raised: boolean): Promise<boolean> {
  const { error } = await supabase.rpc('toggle_space_hand', {
    p_space_id: spaceId,
    p_raised: raised,
  });
  return !error;
}

export async function moderateSpaceParticipant(
  spaceId: string,
  targetUserId: string | null,
  action: 'approve_speaker' | 'invite_speaker' | 'move_to_listener' | 'decline_hand' | 'mute' | 'mute_all' | 'make_cohost' | 'remove',
): Promise<boolean> {
  const { error } = await supabase.rpc('moderate_space_participant', {
    p_space_id: spaceId,
    p_target_user_id: targetUserId,
    p_action: action,
  });
  return !error;
}

export async function sendSpaceMessage(spaceId: string, body: string): Promise<{ ok: boolean; id?: string }> {
  const { data, error } = await supabase.rpc('send_space_message', { p_space_id: spaceId, p_body: body });
  if (error) return { ok: false };
  return { ok: true, id: (data as any)?.id };
}

export async function sendSpaceReaction(spaceId: string, emoji: string): Promise<{ ok: boolean; id?: string }> {
  const { data, error } = await supabase.rpc('send_space_reaction', { p_space_id: spaceId, p_emoji: emoji });
  if (error) return { ok: false };
  return { ok: true, id: (data as any)?.id };
}

export async function saveSpaceRecording(
  spaceId: string,
  audioUrl: string,
  durationSec?: number,
): Promise<boolean> {
  const { error } = await supabase.rpc('save_space_recording', {
    p_space_id: spaceId,
    p_audio_url: audioUrl,
    p_duration_sec: typeof durationSec === 'number' ? Math.round(durationSec) : null,
  });
  return !error;
}

export type CallVisualKindWeb = 'direct' | 'group' | 'multi';

export function resolveCallVisualKind(call: {
  group_name?: string | null;
  conversation_id?: string | null;
  mode?: string | null;
  participants?: Array<unknown> | null;
}): CallVisualKindWeb {
  if (call?.group_name && String(call.group_name).trim().length > 0) return 'group';
  if (call?.conversation_id && call.mode !== 'direct') return 'group';
  const count = Array.isArray(call?.participants) ? call.participants.length : 0;
  if (
    call?.mode === 'multi' ||
    (call?.mode !== 'direct' && count >= 3) ||
    (call?.mode === 'group' && count >= 2)
  ) {
    return 'multi';
  }
  return 'direct';
}

export function filterInvitableFriends<T extends { id: string }>(
  friends: T[],
  participants: Array<{ user_id: string; status: string }>,
): T[] {
  const activeIds = new Set(
    (participants || [])
      .filter((p) => p && p.status !== 'left' && p.status !== 'declined')
      .map((p) => p.user_id),
  );
  return (friends || []).filter((f) => Boolean(f?.id) && !activeIds.has(f.id));
}

export interface ParsedVibeJoinResult {
  matched: boolean;
  queued: boolean;
  sessionId: string | null;
  roomKey: string | null;
  peer: VibePeer | null;
}

const DEFAULT_VIBE_ICEBREAKERS = [
  'What are you working on or listening to right now?',
  'Best spot on your campus or city?',
  'Hot take you genuinely stand by?',
];

export function mapVibePeerPayload(raw: unknown): VibePeer | null {
  if (!raw || typeof raw !== 'object') return null;
  const r = raw as Record<string, any>;
  const id = String(r.id || '').trim();
  if (!id) return null;
  const isAnon = Boolean(r.is_anonymous);
  const handle = isAnon ? 'anonymous' : String(r.handle || 'kruz_user').replace(/^@+/, '');
  const name = isAnon ? 'Anonymous' : String(r.display_name || r.name || handle || 'Kruz User');
  const initials = isAnon
    ? '?'
    : name
        .split(/\s+/)
        .map((w) => w[0] || '')
        .join('')
        .slice(0, 2)
        .toUpperCase() || 'K';
  const tier = isAnon ? 'free' : String(r.account_tier || 'free').toLowerCase();
  const affOrg = !isAnon && r.affiliated_org && String(r.affiliated_org).trim().toLowerCase() !== 'null'
    ? String(r.affiliated_org)
    : undefined;
  const affUrl = !isAnon && r.affiliated_org_avatar_url && String(r.affiliated_org_avatar_url).trim().toLowerCase() !== 'null'
    ? String(r.affiliated_org_avatar_url)
    : undefined;
  return {
    id,
    name,
    handle,
    campus: String(r.campus || 'ALL'),
    course: isAnon ? '' : String(r.department || r.course || ''),
    level: isAnon ? '' : String(r.academic_level || r.level || ''),
    initials,
    videoPosterUrl: isAnon ? '' : String(r.avatar_url || ''),
    avatarUrl: isAnon ? '' : String(r.avatar_url || ''),
    avatarShape: isAnon ? 'circle' : resolveAvatarShape(tier, r.avatar_shape),
    accentColor: isAnon ? '#2C2C32' : '#FF4F04',
    verifiedEdu: !isAnon && Boolean(r.verified_edu || (tier !== 'free' && tier !== '')),
    kycVerified: !isAnon && tier !== 'free' && tier !== '',
    isOrg: !isAnon && tier.startsWith('org_'),
    isGov: !isAnon && tier.startsWith('gov_'),
    affiliatedOrg: affOrg,
    affiliatedOrgAvatarUrl: affUrl,
    onlineStatus: 'Live now',
    interests: Array.isArray(r.interests) ? r.interests.map(String) : [],
    icebreakers: DEFAULT_VIBE_ICEBREAKERS,
    vibeTag: String(r.topic || 'VibeMatch'),
    isAnonymous: isAnon,
  };
}

export function parseJoinVibeQueueResult(data: unknown): ParsedVibeJoinResult {
  if (!data || typeof data !== 'object') {
    return { matched: false, queued: false, sessionId: null, roomKey: null, peer: null };
  }
  const d = data as Record<string, any>;
  const sessionId = d.session_id ? String(d.session_id) : d.id ? String(d.id) : null;
  const roomKey = d.room_key
    ? String(d.room_key)
    : sessionId
      ? `vibe:${sessionId.replace(/-/g, '')}`
      : null;
  const peer = mapVibePeerPayload(d.peer);
  const matched = Boolean(d.matched && sessionId && peer);
  return {
    matched,
    queued: Boolean(d.queued ?? !matched),
    sessionId,
    roomKey,
    peer,
  };
}

export function formatProfileDayMonthYear(iso?: string | null): string {
  if (!iso) return '';
  const clean = String(iso).trim();
  if (!clean) return '';
  const m = clean.match(/^(\d{4})-(\d{2})-(\d{2})/);
  const months = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  if (m) {
    const year = Number(m[1]);
    const monthIdx = Number(m[2]) - 1;
    const day = Number(m[3]);
    if (monthIdx >= 0 && monthIdx < 12 && day >= 1 && day <= 31) {
      return `${day} ${months[monthIdx]} ${year}`;
    }
  }
  const ms = Date.parse(clean);
  if (Number.isFinite(ms)) {
    const d = new Date(ms);
    return `${d.getUTCDate()} ${months[d.getUTCMonth()]} ${d.getUTCFullYear()}`;
  }
  return clean;
}

export async function fetchAchievementsSummary(handle: string): Promise<ProfileAchievementsSummary | null> {
  const clean = String(handle || '').trim().replace(/^@+/, '');
  if (!clean) return null;
  const { data, error } = await supabase.rpc('get_profile_achievements_summary', { p_handle: clean });
  if (error || !data || typeof data !== 'object') return null;
  const d = data as any;
  return {
    totalCatalog: Math.max(0, Number(d.total_catalog ?? 29)),
    unlockedCount: Math.max(0, Number(d.unlocked_count ?? 0)),
    pinned: Array.isArray(d.pinned)
      ? d.pinned.map((o: any) => ({
          slug: String(o.slug || ''),
          name: String(o.name || ''),
          difficulty: String(o.difficulty || 'starter'),
          difficultyRank: Number(o.difficulty_rank ?? 1),
          emblemKey: String(o.emblem_key || 'star'),
          enamelTop: String(o.enamel_top || '#475569'),
          enamelBottom: String(o.enamel_bottom || '#1E293B'),
          rim: String(o.rim || 'steel'),
          tierLevel: Number(o.tier_level ?? 1),
          isPinned: Boolean(o.is_pinned),
        }))
      : [],
  };
}

export async function fetchProfileAchievements(handle: string): Promise<{ isOwner: boolean; items: AchievementItem[] }> {
  const clean = String(handle || '').trim().replace(/^@+/, '');
  if (!clean) return { isOwner: false, items: [] };
  const { data, error } = await supabase.rpc('list_profile_achievements', { p_handle: clean });
  if (error || !data || typeof data !== 'object') return { isOwner: false, items: [] };
  const d = data as any;
  const items: AchievementItem[] = Array.isArray(d.items)
    ? d.items.map((o: any) => ({
        slug: String(o.slug || ''),
        name: String(o.name || ''),
        category: String(o.category || 'started'),
        difficulty: String(o.difficulty || 'starter'),
        difficultyRank: Number(o.difficulty_rank ?? 1),
        description: String(o.description || ''),
        emblemKey: String(o.emblem_key || 'star'),
        enamelTop: String(o.enamel_top || '#475569'),
        enamelBottom: String(o.enamel_bottom || '#1E293B'),
        baseRim: String(o.base_rim || 'steel'),
        isStacked: Boolean(o.is_stacked),
        tiers: Array.isArray(o.tier_thresholds)
          ? o.tier_thresholds.map((t: any, idx: number) => ({
              tier: Number(t.tier ?? idx + 1),
              label: String(t.label || `x${idx + 1}`),
              threshold: Number(t.threshold ?? 1),
              rim: String(t.rim || 'steel'),
              title: String(t.title || o.name || ''),
            }))
          : [],
        rewardKz: Number(o.reward_kz ?? 0),
        sortOrder: Number(o.sort_order ?? 100),
        unlocked: Boolean(o.unlocked),
        tierLevel: Number(o.tier_level ?? 0),
        rim: String(o.rim || 'locked'),
        progress: Number(o.progress ?? 0),
        target: Math.max(1, Number(o.target ?? 1)),
        unlockedAt: o.unlocked_at && String(o.unlocked_at) !== 'null' ? String(o.unlocked_at) : undefined,
        isPinned: Boolean(o.is_pinned),
        earnedMeta: o.earned_meta && typeof o.earned_meta === 'object' ? o.earned_meta : undefined,
      }))
    : [];
  return { isOwner: Boolean(d.is_owner), items };
}

export async function togglePinAchievement(slug: string): Promise<{ ok: boolean; error?: string }> {
  const { data, error } = await supabase.rpc('toggle_pin_achievement', { p_slug: String(slug || '').trim() });
  if (error) return { ok: false, error: error.message || 'Could not update pinned achievement.' };
  if (data && typeof data === 'object' && (data as any).ok === false) {
    return { ok: false, error: String((data as any).error || 'Could not update pinned achievement.') };
  }
  return { ok: true };
}

export { uploadKruzMedia };

export const KRUZ_API_BASE = 'https://kruz-production.up.railway.app';

export async function signUpWithPhoneWeb(payload: {
  phone: string;
  dial_code: string;
  country_code: string;
  email?: string;
  password: string;
  data?: Record<string, unknown>;
}): Promise<{ ok: boolean; error?: string; access_token?: string; refresh_token?: string; user?: unknown }> {
  try {
    const cleanBody: Record<string, unknown> = { ...payload };
    if (payload.email && payload.email.trim()) {
      cleanBody.email = payload.email.trim().toLowerCase();
    } else {
      delete cleanBody.email;
    }
    const res = await fetch(`${KRUZ_API_BASE}/v1/auth/phone-signup`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(cleanBody),
    });
    const json = await res.json().catch(() => ({}));
    if (!res.ok || json.ok === false) {
      return { ok: false, error: json.error || 'Could not create your account. Please try again.' };
    }
    if (json.access_token && json.refresh_token) {
      await supabase.auth.setSession({
        access_token: json.access_token,
        refresh_token: json.refresh_token,
      });
    }
    return { ok: true, ...json };
  } catch {
    return { ok: false, error: 'Could not connect. Check your internet and try again.' };
  }
}

export async function signInWithPhoneWeb(payload: {
  phone: string;
  dial_code: string;
  password: string;
}): Promise<{ ok: boolean; error?: string; access_token?: string; refresh_token?: string; user?: unknown }> {
  try {
    const res = await fetch(`${KRUZ_API_BASE}/v1/auth/phone-login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    });
    const json = await res.json().catch(() => ({}));
    if (!res.ok || json.ok === false) {
      return { ok: false, error: json.error || 'Incorrect phone number or password.' };
    }
    if (json.access_token && json.refresh_token) {
      await supabase.auth.setSession({
        access_token: json.access_token,
        refresh_token: json.refresh_token,
      });
    }
    return { ok: true, ...json };
  } catch {
    return { ok: false, error: 'Could not connect. Check your internet and try again.' };
  }
}

export async function registerUserPhoneWeb(phoneE164: string, countryCode = 'NG'): Promise<{ ok: boolean; error?: string }> {
  const { data, error } = await supabase.rpc('register_user_phone', {
    p_phone_e164: phoneE164,
    p_country_code: countryCode,
    p_verified: false,
  });
  if (error) return { ok: false, error: 'Could not save your phone number.' };
  if (data && typeof data === 'object' && (data as { ok?: boolean }).ok === false) {
    return { ok: false, error: String((data as { error?: string }).error || 'Could not save your phone number.') };
  }
  return { ok: true };
}

export async function syncUserContactsWeb(
  contacts: Array<{ phone_hash: string; contact_name: string }>,
): Promise<{ ok: boolean; syncedCount: number; matches: import('../utils/phoneContacts').MatchedContactFriend[]; error?: string }> {
  const { data, error } = await supabase.rpc('sync_user_contacts', { p_contacts: contacts.slice(0, 2000) });
  if (error) return { ok: false, syncedCount: 0, matches: [], error: 'Could not sync contacts right now.' };
  const d = (data && typeof data === 'object' ? data : {}) as Record<string, unknown>;
  if (d.ok === false) return { ok: false, syncedCount: 0, matches: [], error: String(d.error || 'Could not sync contacts.') };
  return {
    ok: true,
    syncedCount: Number(d.synced_count ?? 0),
    matches: Array.isArray(d.matches) ? (d.matches as import('../utils/phoneContacts').MatchedContactFriend[]) : [],
  };
}

export async function deleteSyncedContactsWeb(): Promise<{ ok: boolean; error?: string }> {
  const { error } = await supabase.rpc('delete_synced_contacts');
  if (error) return { ok: false, error: 'Could not delete synced contacts.' };
  return { ok: true };
}

export async function fetchOlderMessages(
  conversationId: string,
  beforeIso: string,
  limit = 40,
): Promise<any[]> {
  const { data, error } = await supabase
    .from('messages')
    .select('*')
    .eq('conversation_id', conversationId)
    .lt('created_at', beforeIso)
    .order('created_at', { ascending: false })
    .limit(limit);
  if (error || !Array.isArray(data)) return [];
  return data.slice().reverse();
}

export async function fetchFeedPage(args: {
  kind?: 'pulse' | 'squad' | 'reel';
  tab?: 'for-you' | 'campus' | 'following';
  campus?: string;
  cursorTs?: string | null;
  cursorId?: string | null;
  limit?: number;
}): Promise<{
  items: PulsePost[];
  nextCursorTs: string | null;
  nextCursorId: string | null;
  hasMore: boolean;
}> {
  const { data, error } = await supabase.rpc('fetch_feed_page', {
    p_kind: args.kind || 'pulse',
    p_tab: args.tab || 'for-you',
    p_campus: args.campus || 'ALL',
    p_cursor_ts: args.cursorTs ?? null,
    p_cursor_id: args.cursorId ?? null,
    p_limit: args.limit ?? 30,
  });
  if (error || !data || typeof data !== 'object') {
    return { items: [], nextCursorTs: null, nextCursorId: null, hasMore: false };
  }
  const d = data as Record<string, any>;
  const rawItems = Array.isArray(d.items) ? d.items : [];
  const mapped: PulsePost[] = rawItems
    .filter((r: any) => !r?.deleted_at && (!r?.status || r.status === 'published'))
    .map((r: any) => {
    const author = r.author
      ? mapProfileRow(r.author)
      : { ...EMPTY_PROFILE, id: String(r.author_id || ''), name: 'Kruz User', handle: 'kruz_user' };
    const mediaList: PostMediaItem[] = Array.isArray(r.media_json)
      ? r.media_json.map((m: any) => ({
          url: String(m.url || ''),
          type: m.type === 'video' ? 'video' : 'image',
          thumbnailUrl: m.thumbnail_url || m.poster_url || undefined,
          durationLabel: m.duration_label || undefined,
          alt: m.alt || undefined,
        }))
      : [];
    return {
      id: String(r.id),
      author,
      timeAgo: relativeTime(r.published_at || r.created_at),
      category: 'for-you',
      topic: r.topic || undefined,
      tags: [],
      body: String(r.body || ''),
      imageUrl: mediaList[0]?.url,
      mediaItems: mediaList,
      views: Number(r.views_count || 0),
      likes: Number(r.likes_count || 0),
      reposts: Number(r.reposts_count || 0),
      quotes: Number(r.quotes_count || 0),
      bookmarks: Number(r.bookmarks_count || 0),
      replies: [],
      poll: r.poll_json || undefined,
      subscriberOnly: Boolean(r.subscriber_only),
      parentPostId: r.parent_post_id ? String(r.parent_post_id) : undefined,
      threadRootId: r.thread_root_id ? String(r.thread_root_id) : undefined,
      threadPosition: Number(r.thread_position || 0),
      threadChildren: [],
      avgDwellMs: Number(r.avg_dwell_ms || 0),
      watchCompletions: Number(r.watch_completions_count || 0),
      rewatches: Number(r.rewatches_count || 0),
      skips: Number(r.skips_count || 0),
    };
  });
  return {
    items: assemblePulseThreads(mapped),
    nextCursorTs: d.next_cursor_ts ? String(d.next_cursor_ts) : null,
    nextCursorId: d.next_cursor_id ? String(d.next_cursor_id) : null,
    hasMore: Boolean(d.has_more),
  };
}

export async function listPostDrafts(userId?: string | null): Promise<import('../types').PostDraftItem[]> {
  if (!userId) return [];
  const { data, error } = await supabase
    .from('post_drafts')
    .select('*')
    .eq('user_id', userId)
    .order('updated_at', { ascending: false })
    .limit(50);
  if (error || !Array.isArray(data)) return [];
  return data.map((d: any) => ({
    id: String(d.id),
    user_id: String(d.user_id),
    kind: (d.kind === 'squad' || d.kind === 'reel' ? d.kind : 'pulse') as 'pulse' | 'squad' | 'reel',
    thread_items_json: Array.isArray(d.thread_items_json) ? d.thread_items_json : [],
    title: d.title ?? null,
    community_slug: d.community_slug ?? null,
    flair: d.flair ?? null,
    flair_id: d.flair_id ?? null,
    anonymous_mask: Boolean(d.anonymous_mask),
    poll_json: d.poll_json ?? null,
    reply_policy: (d.reply_policy || 'everyone') as 'everyone' | 'following' | 'verified' | 'mentioned',
    location_tag: d.location_tag ?? null,
    quoted_post_id: d.quoted_post_id ?? null,
    quoted_comment_id: d.quoted_comment_id ?? null,
    subscriber_only: Boolean(d.subscriber_only),
    sound_title: d.sound_title ?? null,
    duration_sec: Number(d.duration_sec || 0),
    is_live_pk: Boolean(d.is_live_pk),
    media_json: Array.isArray(d.media_json) ? d.media_json : [],
    link_preview_json: normalizeLinkPreview(d.link_preview_json),
    scheduled_for: d.scheduled_for ?? null,
    reminder_at: d.reminder_at ?? null,
    last_reminded_at: d.last_reminded_at ?? null,
    reminder_count: Number(d.reminder_count || 0),
    created_at: String(d.created_at || new Date().toISOString()),
    updated_at: String(d.updated_at || new Date().toISOString()),
  }));
}

export async function upsertPostDraft(
  userId: string,
  draft: Partial<import('../types').PostDraftItem> & { id?: string },
): Promise<import('../types').PostDraftItem | null> {
  const nowIso = new Date().toISOString();
  const payload: Record<string, any> = {
    user_id: userId,
    kind: draft.kind || 'pulse',
    thread_items_json: draft.thread_items_json || [],
    title: draft.title ?? null,
    community_slug: draft.community_slug ?? null,
    flair: draft.flair ?? null,
    flair_id: draft.flair_id ?? null,
    anonymous_mask: Boolean(draft.anonymous_mask),
    poll_json: draft.poll_json ?? null,
    reply_policy: draft.reply_policy === 'mentioned' ? 'mentions' : (draft.reply_policy || 'everyone'),
    location_tag: draft.location_tag ?? null,
    quoted_post_id: draft.quoted_post_id ?? null,
    quoted_comment_id: draft.quoted_comment_id ?? null,
    subscriber_only: Boolean(draft.subscriber_only),
    sound_title: draft.sound_title ?? null,
    duration_sec: Number(draft.duration_sec || 0),
    is_live_pk: Boolean(draft.is_live_pk),
    media_json: draft.media_json || [],
    link_preview_json: draft.link_preview_json ?? null,
    scheduled_for: draft.scheduled_for ?? null,
    reminder_at: draft.reminder_at ?? null,
    updated_at: nowIso,
  };
  const isExistingUuid = Boolean(draft.id && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(draft.id));
  const query = isExistingUuid
    ? supabase.from('post_drafts').update(payload).eq('id', draft.id!).eq('user_id', userId).select('*').maybeSingle()
    : supabase.from('post_drafts').insert(payload).select('*').maybeSingle();
  const { data, error } = await query;
  if (error || !data) return null;
  const d: any = data;
  return {
    id: String(d.id),
    user_id: String(d.user_id),
    kind: d.kind || 'pulse',
    thread_items_json: Array.isArray(d.thread_items_json) ? d.thread_items_json : [],
    title: d.title ?? null,
    community_slug: d.community_slug ?? null,
    flair: d.flair ?? null,
    flair_id: d.flair_id ?? null,
    anonymous_mask: Boolean(d.anonymous_mask),
    poll_json: d.poll_json ?? null,
    reply_policy: d.reply_policy || 'everyone',
    location_tag: d.location_tag ?? null,
    quoted_post_id: d.quoted_post_id ?? null,
    quoted_comment_id: d.quoted_comment_id ?? null,
    subscriber_only: Boolean(d.subscriber_only),
    sound_title: d.sound_title ?? null,
    duration_sec: Number(d.duration_sec || 0),
    is_live_pk: Boolean(d.is_live_pk),
    media_json: Array.isArray(d.media_json) ? d.media_json : [],
    link_preview_json: normalizeLinkPreview(d.link_preview_json),
    scheduled_for: d.scheduled_for ?? null,
    reminder_at: d.reminder_at ?? null,
    last_reminded_at: d.last_reminded_at ?? null,
    reminder_count: Number(d.reminder_count || 0),
    created_at: String(d.created_at || nowIso),
    updated_at: String(d.updated_at || nowIso),
  };
}

export async function deletePostDraft(draftId: string, userId?: string | null): Promise<boolean> {
  if (!draftId) return false;
  let q = supabase.from('post_drafts').delete().eq('id', draftId);
  if (userId) q = q.eq('user_id', userId);
  const { error } = await q;
  return !error;
}

export async function listMyScheduledPosts(userId?: string | null): Promise<import('../types').ScheduledPostItem[]> {
  if (!userId) return [];
  const { data, error } = await supabase
    .from('posts')
    .select('id,kind,title,body,community_slug,flair,flair_id,anonymous_mask,reply_policy,media_json,poll_json,link_preview_json,sound_title,scheduled_for,created_at,status')
    .eq('author_id', userId)
    .eq('status', 'scheduled')
    .is('deleted_at', null)
    .is('thread_root_id', null)
    .order('scheduled_for', { ascending: true })
    .limit(50);
  if (error || !Array.isArray(data)) return [];
  const rootIds = data.map((r: any) => String(r.id));
  const childrenByRoot = new Map<string, any[]>();
  if (rootIds.length > 0) {
    const { data: childRows } = await supabase
      .from('posts')
      .select('id,thread_root_id,thread_position,body,media_json,created_at')
      .eq('author_id', userId)
      .eq('status', 'scheduled')
      .is('deleted_at', null)
      .in('thread_root_id', rootIds)
      .order('thread_position', { ascending: true });
    for (const c of childRows || []) {
      const rid = String((c as any).thread_root_id || '');
      if (!rid) continue;
      const list = childrenByRoot.get(rid) || [];
      list.push(c);
      childrenByRoot.set(rid, list);
    }
  }
  return data.map((r: any) => {
    const rid = String(r.id);
    const rootMedia = Array.isArray(r.media_json) ? r.media_json : [];
    const childList = childrenByRoot.get(rid) || [];
    const threadItems = [
      { id: rid, text: String(r.body || ''), media_items: rootMedia },
      ...childList.map((c: any) => ({
        id: String(c.id),
        text: String(c.body || ''),
        media_items: Array.isArray(c.media_json) ? c.media_json : [],
      })),
    ];
    return {
      id: rid,
      kind: (r.kind === 'squad' || r.kind === 'reel' ? r.kind : 'pulse') as 'pulse' | 'squad' | 'reel',
      title: r.title ?? null,
      body: String(r.body || ''),
      community_slug: r.community_slug ?? null,
      flair: r.flair ?? null,
      flair_id: r.flair_id ?? null,
      anonymous_mask: Boolean(r.anonymous_mask),
      reply_policy: r.reply_policy ?? 'everyone',
      media_json: rootMedia,
      poll_json: r.poll_json ?? null,
      link_preview_json: normalizeLinkPreview(r.link_preview_json),
      sound_title: r.sound_title ?? null,
      scheduled_for: String(r.scheduled_for || r.created_at),
      created_at: String(r.created_at || ''),
      status: 'scheduled',
      thread_items: threadItems,
    };
  });
}

export async function editOwnPost(
  postId: string,
  bodyOrOpts: string | {
    body?: string | null;
    title?: string | null;
    mediaItems?: PostMediaItem[] | null;
    flair?: string | null;
    flairId?: string | null;
    soundTitle?: string | null;
    linkPreview?: LinkPreviewData | null;
    clearLinkPreview?: boolean;
  },
  title?: string | null,
): Promise<{
  ok: boolean;
  body?: string;
  title?: string | null;
  mediaItems?: PostMediaItem[];
  linkPreview?: LinkPreviewData | null;
  flair?: string | null;
  flairId?: string | null;
  flairColor?: string | null;
  flairTextColor?: string | null;
  soundTitle?: string | null;
  editedAt?: string;
  editCount?: number;
  editsRemaining?: number;
  error?: string;
}> {
  const opts = typeof bodyOrOpts === 'string'
    ? { body: bodyOrOpts, title: title ?? null }
    : bodyOrOpts;

  let finalMedia: PostMediaItem[] | null = null;
  if (opts.mediaItems !== undefined && opts.mediaItems !== null) {
    const { data: userData } = await supabase.auth.getUser();
    const uid = userData?.user?.id;
    finalMedia = [];
    for (const m of opts.mediaItems.slice(0, 4)) {
      let url = m.url;
      if (url && /^(blob:|data:)/i.test(url) && uid) {
        try {
          const blob = await fetch(url).then((r) => r.blob());
          const ext = (blob.type.split('/')[1] || (m.type === 'video' ? 'mp4' : 'jpg')).replace(/[^a-z0-9]/gi, '') || 'jpg';
          const file = new File([blob], `edit-${Date.now()}.${ext}`, { type: blob.type || (m.type === 'video' ? 'video/mp4' : 'image/jpeg') });
          const up = await uploadKruzMedia(uid, file, 'posts');
          if (up) url = up;
        } catch {
          // keep original url
        }
      }
      if (url) finalMedia.push({ ...m, url });
    }
  }

  const { data, error } = await supabase.rpc('edit_own_post', {
    p_post_id: postId,
    p_body: opts.body ?? null,
    p_title: opts.title ?? null,
    p_media_json: finalMedia,
    p_flair: opts.flair ?? null,
    p_flair_id: opts.flairId ?? null,
    p_sound_title: opts.soundTitle ?? null,
    p_link_preview_json: opts.clearLinkPreview
      ? {}
      : opts.linkPreview !== undefined
        ? (opts.linkPreview ?? {})
        : null,
  });
  if (error) return { ok: false, error: error.message };
  if (data && typeof data === 'object' && (data as any).ok === false) {
    return { ok: false, error: String((data as any).error || 'Could not edit post.') };
  }
  const r = (data && typeof data === 'object') ? (data as any) : {};
  const mappedMedia: PostMediaItem[] | undefined = Array.isArray(r.media_json)
    ? r.media_json.map((m: any) => ({
        url: String(m.url || ''),
        type: m.type === 'video' || /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(String(m.url || '')) ? 'video' : 'image',
        thumbnailUrl: m.thumbnail_url || m.poster_url || undefined,
        durationLabel: m.duration_label || undefined,
        alt: m.alt || undefined,
      }))
    : undefined;
  return {
    ok: true,
    body: r.body,
    title: r.title ?? null,
    mediaItems: mappedMedia,
    flair: r.flair ?? null,
    flairId: r.flair_id ?? null,
    flairColor: r.flair_color ?? null,
    flairTextColor: r.flair_text_color ?? null,
    soundTitle: r.sound_title ?? null,
    linkPreview: normalizeLinkPreview(r.link_preview_json),
    editedAt: r.edited_at,
    editCount: Number(r.edit_count ?? 0),
    editsRemaining: Number(r.edits_remaining ?? 0),
  };
}

export async function fetchPostEditHistory(postId: string): Promise<import('../types').EditHistoryPayload | null> {
  const { data, error } = await supabase.rpc('get_post_edit_history', { p_post_id: postId });
  if (error || !data || typeof data !== 'object') return null;
  const d = data as any;
  if (d.ok === false) return null;
  return {
    ok: true,
    post_id: d.post_id,
    kind: d.kind,
    edit_count: Number(d.edit_count || 0),
    edited_at: d.edited_at ?? null,
    created_at: d.created_at,
    versions: Array.isArray(d.versions)
      ? d.versions.map((v: any) => ({
          version_number: Number(v.version_number || 1),
          body: String(v.body || ''),
          title: v.title ?? null,
          flair: v.flair ?? null,
          flair_color: v.flair_color ?? null,
          flair_text_color: v.flair_text_color ?? null,
          sound_title: v.sound_title ?? null,
          media_json: Array.isArray(v.media_json) ? v.media_json : [],
          created_at: String(v.created_at || ''),
          is_latest: Boolean(v.is_latest),
          is_original: Boolean(v.is_original),
        }))
      : [],
  };
}

export async function fetchCommentEditHistory(commentId: string): Promise<import('../types').EditHistoryPayload | null> {
  const { data, error } = await supabase.rpc('get_comment_edit_history', { p_comment_id: commentId });
  if (error || !data || typeof data !== 'object') return null;
  const d = data as any;
  if (d.ok === false) return null;
  return {
    ok: true,
    comment_id: d.comment_id,
    post_id: d.post_id,
    kind: 'comment',
    edit_count: Number(d.edit_count || 0),
    edited_at: d.edited_at ?? null,
    created_at: d.created_at,
    versions: Array.isArray(d.versions)
      ? d.versions.map((v: any) => ({
          version_number: Number(v.version_number || 1),
          body: String(v.body || ''),
          media_url: v.media_url ?? null,
          created_at: String(v.created_at || ''),
          is_latest: Boolean(v.is_latest),
          is_original: Boolean(v.is_original),
        }))
      : [],
  };
}

export async function listProfileOrgAffiliates(orgHandle: string): Promise<UserProfile[]> {
  const clean = String(orgHandle || '').trim().replace(/^@+/, '');
  if (!clean) return [];
  const { data, error } = await supabase.rpc('list_profile_org_affiliates', { p_org_handle: clean });
  if (error || !Array.isArray(data)) return [];
  return data.map((row: any) => mapProfileRow(row));
}

const WEB_DEVICE_KEY_STORAGE = 'kruz_device_key_v1';

export function getOrCreateWebDeviceKey(): string {
  if (typeof window === 'undefined') return 'web-ssr';
  try {
    const existing = window.localStorage.getItem(WEB_DEVICE_KEY_STORAGE);
    if (existing && existing.length >= 8) return existing;
    const id = (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function')
      ? `web-${crypto.randomUUID()}`
      : `web-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`;
    window.localStorage.setItem(WEB_DEVICE_KEY_STORAGE, id);
    return id;
  } catch {
    return `web-${Date.now()}`;
  }
}

export function detectWebDeviceInfo(): {
  platform: 'web' | 'android' | 'ios' | 'desktop';
  deviceName: string;
  osName: string;
  osVersion: string;
  browserOrApp: string;
  userAgent: string;
} {
  const ua = typeof navigator !== 'undefined' ? navigator.userAgent : '';
  let osName = 'Unknown OS';
  let osVersion = '';
  let browser = 'Browser';
  let platform: 'web' | 'android' | 'ios' | 'desktop' = 'web';

  if (/android/i.test(ua)) {
    osName = 'Android';
    const m = ua.match(/Android\s+([\d.]+)/i);
    if (m) osVersion = m[1];
  } else if (/iPhone|iPad|iPod/i.test(ua)) {
    osName = /iPad/i.test(ua) ? 'iPadOS' : 'iOS';
    const m = ua.match(/OS\s+([\d_]+)/i);
    if (m) osVersion = m[1].replace(/_/g, '.');
  } else if (/Windows NT/i.test(ua)) {
    osName = 'Windows';
    const m = ua.match(/Windows NT\s+([\d.]+)/i);
    if (m) osVersion = m[1] === '10.0' ? '10/11' : m[1];
  } else if (/Mac OS X/i.test(ua)) {
    osName = 'macOS';
    const m = ua.match(/Mac OS X\s+([\d_]+)/i);
    if (m) osVersion = m[1].replace(/_/g, '.');
  } else if (/Linux/i.test(ua)) {
    osName = 'Linux';
  }

  if (/Edg\//i.test(ua)) {
    const m = ua.match(/Edg\/(\d+)/i);
    browser = m ? `Edge ${m[1]}` : 'Edge';
  } else if (/OPR\/|Opera/i.test(ua)) {
    const m = ua.match(/(?:OPR|Opera)\/(\d+)/i);
    browser = m ? `Opera ${m[1]}` : 'Opera';
  } else if (/Chrome\//i.test(ua) && !/Chromium/i.test(ua)) {
    const m = ua.match(/Chrome\/(\d+)/i);
    browser = m ? `Chrome ${m[1]}` : 'Chrome';
  } else if (/Firefox\//i.test(ua)) {
    const m = ua.match(/Firefox\/(\d+)/i);
    browser = m ? `Firefox ${m[1]}` : 'Firefox';
  } else if (/Safari\//i.test(ua) && !/Chrome/i.test(ua)) {
    const m = ua.match(/Version\/([\d.]+)/i);
    browser = m ? `Safari ${m[1]}` : 'Safari';
  }

  const deviceName = `${browser} on ${osName}${osVersion ? ` ${osVersion}` : ''}`;
  return { platform, deviceName, osName, osVersion, browserOrApp: browser, userAgent: ua.slice(0, 360) };
}

export async function registerWebLoginSession(isNewLogin = true): Promise<import('../types').DeviceSessionItem | null> {
  const { data: sessionData } = await supabase.auth.getSession();
  const accessToken = sessionData?.session?.access_token;
  if (!accessToken) return null;
  const deviceKey = getOrCreateWebDeviceKey();
  const info = detectWebDeviceInfo();
  const apiBase = String(((import.meta as any)?.env?.VITE_KRUZ_API_URL) || 'https://kruz-production.up.railway.app').replace(/\/+$/, '');
  try {
    const res = await fetch(`${apiBase}/v1/auth/register-session`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${accessToken}`,
      },
      body: JSON.stringify({
        device_key: deviceKey,
        platform: info.platform,
        device_name: info.deviceName,
        os_name: info.osName,
        os_version: info.osVersion,
        browser_or_app: info.browserOrApp,
        app_version: 'web-1.0',
        user_agent: info.userAgent,
        is_new_login: isNewLogin,
      }),
    });
    if (res.ok) {
      const json = await res.json().catch(() => null);
      if (json?.ok && json?.data?.session) return json.data.session as import('../types').DeviceSessionItem;
      if (json?.ok && json?.session) return json.session as import('../types').DeviceSessionItem;
    }
  } catch {
    // fallback directly to Supabase RPC
  }
  const { data } = await supabase.rpc('register_login_session', {
    p_device_key: deviceKey,
    p_platform: info.platform,
    p_device_name: info.deviceName,
    p_os_name: info.osName,
    p_os_version: info.osVersion,
    p_browser_or_app: info.browserOrApp,
    p_app_version: 'web-1.0',
    p_user_agent: info.userAgent,
    p_is_new_login: isNewLogin,
  });
  return (data && typeof data === 'object' && (data as any).session) ? ((data as any).session as import('../types').DeviceSessionItem) : null;
}

export async function listMyDeviceSessions(): Promise<{
  active: import('../types').DeviceSessionItem[];
  recentRevoked: import('../types').DeviceSessionItem[];
}> {
  const deviceKey = getOrCreateWebDeviceKey();
  const { data, error } = await supabase.rpc('list_my_device_sessions', { p_current_device_key: deviceKey });
  if (error || !data || typeof data !== 'object') return { active: [], recentRevoked: [] };
  const d = data as any;
  return {
    active: Array.isArray(d.active) ? d.active : [],
    recentRevoked: Array.isArray(d.recent_revoked) ? d.recent_revoked : [],
  };
}

export async function checkMyDeviceSession(): Promise<{ active: boolean; revoked: boolean; revokedReason?: string }> {
  const deviceKey = getOrCreateWebDeviceKey();
  const { data, error } = await supabase.rpc('check_my_device_session', { p_device_key: deviceKey });
  if (error || !data || typeof data !== 'object') return { active: true, revoked: false };
  const d = data as any;
  return { active: d.active !== false, revoked: Boolean(d.revoked), revokedReason: d.revoked_reason || undefined };
}

export async function confirmLoginSession(sessionId: string): Promise<boolean> {
  const { data, error } = await supabase.rpc('confirm_login_session', { p_session_id: sessionId });
  return !error && Boolean(data && (data as any).ok !== false);
}

export async function revokeDeviceSession(sessionId: string): Promise<{ ok: boolean; deviceKey?: string }> {
  const { data, error } = await supabase.rpc('revoke_device_session', { p_session_id: sessionId });
  if (error) return { ok: false };
  const d = (data && typeof data === 'object') ? (data as any) : {};
  return { ok: d.ok !== false, deviceKey: d.device_key || undefined };
}

export async function revokeAllOtherDeviceSessions(includeCurrent = false): Promise<{ ok: boolean; revokedCount: number }> {
  const deviceKey = getOrCreateWebDeviceKey();
  const { data, error } = await supabase.rpc('revoke_all_other_device_sessions', {
    p_keep_device_key: deviceKey,
    p_include_current: includeCurrent,
  });
  if (error) return { ok: false, revokedCount: 0 };
  const d = (data && typeof data === 'object') ? (data as any) : {};
  return { ok: d.ok !== false, revokedCount: Number(d.revoked_count || 0) };
}

export async function updateOwnScheduledPost(args: {
  postId: string;
  body?: string | null;
  title?: string | null;
  scheduledFor?: string | null;
  mediaJson?: PostMediaItem[] | null;
  pollJson?: any;
  replyPolicy?: string | null;
  communitySlug?: string | null;
  flair?: string | null;
  linkPreviewJson?: LinkPreviewData | null;
  clearLinkPreview?: boolean;
  threadItems?: Array<{ id?: string; text: string; media_items?: PostMediaItem[] }> | null;
}): Promise<{ ok: boolean; error?: string }> {
  const { data, error } = await supabase.rpc('update_own_scheduled_post', {
    p_post_id: args.postId,
    p_body: args.body ?? null,
    p_title: args.title ?? null,
    p_scheduled_for: args.scheduledFor ?? null,
    p_media_json: args.mediaJson ?? null,
    p_poll_json: args.pollJson ?? null,
    p_reply_policy: args.replyPolicy === 'mentioned' ? 'mentions' : (args.replyPolicy ?? null),
    p_community_slug: args.communitySlug ?? null,
    p_flair: args.flair ?? null,
    p_link_preview_json: args.clearLinkPreview ? {} : (args.linkPreviewJson ?? null),
    p_thread_items_json: args.threadItems ?? null,
  });
  if (error) return { ok: false, error: error.message };
  if (data && typeof data === 'object' && (data as any).ok === false) {
    return { ok: false, error: String((data as any).error || 'Could not update scheduled post.') };
  }
  return { ok: true };
}

export async function publishScheduledPostNow(postId: string): Promise<{ ok: boolean; error?: string }> {
  const { data, error } = await supabase.rpc('publish_scheduled_post_now', {
    p_post_id: postId,
  });
  if (error) return { ok: false, error: error.message };
  if (data && typeof data === 'object' && (data as any).ok === false) {
    return { ok: false, error: String((data as any).error || 'Could not publish scheduled post.') };
  }
  return { ok: true };
}

export async function deleteOwnScheduledPost(postId: string): Promise<boolean> {
  const { error } = await supabase.rpc('delete_own_post', { p_post_id: postId });
  return !error;
}

export async function fetchPostAnalytics(postId: string): Promise<import('../types').PostAnalyticsData> {
  const { data, error } = await supabase.rpc('fetch_post_analytics', { p_post_id: postId });
  if (error) throw new Error(error.message);
  if (!data || typeof data !== 'object') throw new Error('Post analytics unavailable.');
  return data as import('../types').PostAnalyticsData;
}

export async function recordPostAnalyticsEvent(
  postId: string,
  kind: 'detail_expand' | 'profile_visit' | 'link_click' | 'follow',
): Promise<void> {
  if (!postId || !/^[0-9a-f-]{36}$/i.test(postId)) return;
  try {
    await supabase.rpc('record_post_analytics_event', { p_post_id: postId, p_kind: kind });
  } catch {
    // Non-blocking telemetry
  }
}

export async function listProfileReplies(
  handle: string,
  limit = 40,
): Promise<import('../types').ProfileReplyThread[]> {
  const clean = handle.trim().replace(/^@+/, '');
  if (!clean) return [];
  const { data, error } = await supabase.rpc('list_profile_replies', { p_handle: clean, p_limit: limit });
  if (error || !Array.isArray(data)) return [];
  return data as import('../types').ProfileReplyThread[];
}

export async function listCommunityFlairs(communitySlug: string): Promise<{
  ok: boolean;
  communitySlug: string;
  requirePostFlair: boolean;
  isAdmin: boolean;
  flairs: import('../types').CommunityFlair[];
}> {
  const { data, error } = await supabase.rpc('list_community_flairs', { p_community_slug: communitySlug });
  if (error || !data || typeof data !== 'object') {
    return { ok: false, communitySlug, requirePostFlair: false, isAdmin: false, flairs: [] };
  }
  const d = data as Record<string, any>;
  return {
    ok: Boolean(d.ok),
    communitySlug: String(d.community_slug || communitySlug),
    requirePostFlair: Boolean(d.require_post_flair),
    isAdmin: Boolean(d.is_admin),
    flairs: Array.isArray(d.flairs) ? (d.flairs as import('../types').CommunityFlair[]) : [],
  };
}

export async function createCommunityFlair(args: {
  communitySlug: string;
  name: string;
  bgColor?: string;
  textColor?: string;
  emoji?: string | null;
  modOnly?: boolean;
}): Promise<{ ok: boolean; flair?: import('../types').CommunityFlair; error?: string }> {
  const { data, error } = await supabase.rpc('create_community_flair', {
    p_community_slug: args.communitySlug,
    p_name: args.name,
    p_bg_color: args.bgColor || '#FF4F04',
    p_text_color: args.textColor || '#FFFFFF',
    p_emoji: args.emoji ?? null,
    p_mod_only: Boolean(args.modOnly),
  });
  if (error) return { ok: false, error: error.message };
  const d = data as Record<string, any>;
  if (!d?.ok) return { ok: false, error: String(d?.error || 'Could not create tag.') };
  return { ok: true, flair: d.flair as import('../types').CommunityFlair };
}

export async function updateCommunityFlair(args: {
  flairId: string;
  name?: string;
  bgColor?: string;
  textColor?: string;
  emoji?: string | null;
  modOnly?: boolean;
}): Promise<{ ok: boolean; flair?: import('../types').CommunityFlair; error?: string }> {
  const { data, error } = await supabase.rpc('update_community_flair', {
    p_flair_id: args.flairId,
    p_name: args.name ?? null,
    p_bg_color: args.bgColor ?? null,
    p_text_color: args.textColor ?? null,
    p_emoji: args.emoji ?? null,
    p_mod_only: typeof args.modOnly === 'boolean' ? args.modOnly : null,
    p_sort_order: null,
  });
  if (error) return { ok: false, error: error.message };
  const d = data as Record<string, any>;
  if (!d?.ok) return { ok: false, error: String(d?.error || 'Could not update tag.') };
  return { ok: true, flair: d.flair as import('../types').CommunityFlair };
}

export async function deleteCommunityFlair(flairId: string): Promise<{ ok: boolean; error?: string }> {
  const { error } = await supabase.rpc('delete_community_flair', { p_flair_id: flairId });
  if (error) return { ok: false, error: error.message };
  return { ok: true };
}

export async function setCommunityFlairSettings(
  communitySlug: string,
  requirePostFlair: boolean,
): Promise<{ ok: boolean; error?: string }> {
  const { error } = await supabase.rpc('set_community_flair_settings', {
    p_community_slug: communitySlug,
    p_require_post_flair: requirePostFlair,
  });
  if (error) return { ok: false, error: error.message };
  return { ok: true };
}

export const KRUZ_APPLE_OAUTH_ENABLED = false;

export interface OAuthOnboardingState {
  ok: boolean;
  onboarding_completed: boolean;
  provider: string;
  providers: string[];
  is_oauth: boolean;
  email: string;
  display_name: string;
  avatar_url: string;
  handle: string;
  campus: string;
  home_hub: string;
  has_phone: boolean;
}

export async function isOAuthProviderEnabledWeb(provider: 'google' | 'apple'): Promise<boolean> {
  if (provider === 'apple' && !KRUZ_APPLE_OAUTH_ENABLED) return false;
  try {
    const res = await fetch(`${KRUZ_SUPABASE_URL}/auth/v1/settings`, {
      headers: { apikey: KRUZ_SUPABASE_PUBLISHABLE_KEY },
    });
    if (!res.ok) return false;
    const json = await res.json().catch(() => ({}));
    return Boolean(json?.external?.[provider] === true);
  } catch {
    return false;
  }
}

export async function startOAuthSignInWeb(
  provider: 'google' | 'apple',
): Promise<{ ok: boolean; error?: string }> {
  if (provider === 'apple' && !KRUZ_APPLE_OAUTH_ENABLED) {
    return { ok: false, error: 'Sign in with Apple is coming soon.' };
  }
  const enabled = await isOAuthProviderEnabledWeb(provider);
  if (!enabled) {
    return {
      ok: false,
      error:
        provider === 'apple'
          ? 'Sign in with Apple is coming soon.'
          : 'Google sign-in is being enabled right now. Please try again shortly or continue with your email and phone.',
    };
  }
  const { error } = await supabase.auth.signInWithOAuth({
    provider,
    options: {
      redirectTo: window.location.origin,
      queryParams: provider === 'google' ? { prompt: 'select_account' } : undefined,
    },
  });
  if (error) {
    return { ok: false, error: friendlyError(error, 'Could not start sign-in. Please try again.') };
  }
  return { ok: true };
}

export async function fetchMyOnboardingStateWeb(): Promise<OAuthOnboardingState | null> {
  const { data, error } = await supabase.rpc('get_my_onboarding_state');
  if (error || !data || typeof data !== 'object') return null;
  const d = data as Record<string, any>;
  if (d.ok === false) return null;
  return {
    ok: true,
    onboarding_completed: Boolean(d.onboarding_completed),
    provider: String(d.provider || 'email').toLowerCase(),
    providers: Array.isArray(d.providers) ? d.providers.map((x: unknown) => String(x).toLowerCase()) : [],
    is_oauth: Boolean(d.is_oauth),
    email: String(d.email || ''),
    display_name: String(d.display_name || ''),
    avatar_url: String(d.avatar_url || ''),
    handle: String(d.handle || ''),
    campus: String(d.campus || 'ALL'),
    home_hub: String(d.home_hub || 'Lagos'),
    has_phone: Boolean(d.has_phone),
  };
}

export async function completeOAuthOnboardingWeb(payload: {
  displayName: string;
  handle: string;
  phoneE164: string;
  countryCode: string;
  dobIso: string;
  gender: string;
  campus: string;
  homeHub: string;
  interests: string[];
  avatarUrl?: string | null;
  clearAvatar?: boolean;
}): Promise<{ ok: boolean; field?: string; reason?: string; error?: string; profile?: Record<string, any> }> {
  const { data, error } = await supabase.rpc('complete_oauth_onboarding', {
    p_display_name: payload.displayName,
    p_handle: payload.handle,
    p_phone_e164: payload.phoneE164,
    p_country_code: payload.countryCode || 'NG',
    p_dob: payload.dobIso,
    p_gender: payload.gender,
    p_campus: payload.campus || 'ALL',
    p_home_hub: payload.homeHub || payload.campus || 'Lagos',
    p_interests: payload.interests,
    p_avatar_url: payload.avatarUrl ?? null,
    p_clear_avatar: Boolean(payload.clearAvatar),
  });
  if (error) return { ok: false, error: friendlyError(error, 'Could not finish account setup.') };
  const d = (data && typeof data === 'object' ? data : {}) as Record<string, any>;
  if (d.ok === false) {
    return {
      ok: false,
      field: d.field ? String(d.field) : undefined,
      reason: d.reason ? String(d.reason) : undefined,
      error: String(d.error || 'Could not finish account setup.'),
    };
  }
  return { ok: true, profile: d.profile as Record<string, any> | undefined };
}

// ─────────────────────────────────────────────────────────────────────────────
// v101: Live in a Space presence on Profile
// ─────────────────────────────────────────────────────────────────────────────
export interface ActiveSpacePresence {
  spaceId: string;
  title: string;
  topic: string;
  campus: string;
  listenersCount: number;
  role: string;
  hostId: string;
  startedAt?: string;
}

export async function fetchUserActiveSpace(userId: string): Promise<ActiveSpacePresence | null> {
  if (!userId) return null;
  const { data, error } = await supabase.rpc('get_user_active_space', { p_user_id: userId });
  if (error || !data || typeof data !== 'object') return null;
  const d = data as Record<string, any>;
  if (!d.space_id) return null;
  return {
    spaceId: String(d.space_id),
    title: String(d.title || 'Live Space'),
    topic: String(d.topic || ''),
    campus: String(d.campus || 'ALL'),
    listenersCount: Number(d.listeners_count || 0),
    role: String(d.role || 'speaker'),
    hostId: String(d.host_id || ''),
    startedAt: d.started_at ? String(d.started_at) : undefined,
  };
}

export async function updateLiveSpaceVisibility(show: boolean): Promise<boolean> {
  const { data: uData } = await supabase.auth.getUser();
  const uid = uData?.user?.id;
  if (!uid) return false;
  const { error } = await supabase.from('profiles').update({ show_live_space_on_profile: show }).eq('id', uid);
  return !error;
}

// ─────────────────────────────────────────────────────────────────────────────
// v102: Campus Spark (Low-Key Opt-In 18+ Dating) & Secret Crush
// ─────────────────────────────────────────────────────────────────────────────
export type SparkIntent = 'vibing' | 'study_date' | 'dating' | 'friends';
export type SparkAction = 'pass' | 'like' | 'super_spark' | 'secret_crush';

export interface SparkCard {
  userId: string;
  handle: string;
  displayName: string;
  avatarUrl?: string;
  avatarShape?: 'circle' | 'square';
  accountTier?: string;
  affiliatedOrg?: string;
  campus: string;
  department: string;
  academicLevel: string;
  bio: string;
  age?: number | null;
  intent: SparkIntent;
  gender: string;
  prompts: { question: string; answer: string }[];
  photos: string[];
  interests: string[];
  isOnline: boolean;
  sameCampus: boolean;
  sharedInterests: number;
}

export interface SparkMatchItem {
  matchId: string;
  matchSource: 'spark' | 'secret_crush';
  conversationId?: string;
  matchedAt: string;
  peer: {
    userId: string;
    handle: string;
    displayName: string;
    avatarUrl?: string;
    campus: string;
    accountTier?: string;
    isOnline: boolean;
  };
}

export async function upsertDatingProfile(payload: {
  enabled: boolean;
  intent: SparkIntent;
  gender: 'woman' | 'man' | 'nonbinary' | 'prefer_not_to_say';
  interestedIn: 'everyone' | 'women' | 'men' | 'nonbinary';
  campusOnly: boolean;
  hideFollowing: boolean;
  ageMin?: number;
  ageMax?: number;
  prompts?: { question: string; answer: string }[];
  photos?: string[];
  bioSpark?: string;
}): Promise<{ ok: boolean; error?: string; profile?: Record<string, any> }> {
  const { data, error } = await supabase.rpc('upsert_dating_profile', {
    p_enabled: payload.enabled,
    p_intent: payload.intent,
    p_gender: payload.gender,
    p_interested_in: payload.interestedIn,
    p_campus_only: payload.campusOnly,
    p_hide_following: payload.hideFollowing,
    p_age_min: payload.ageMin ?? 18,
    p_age_max: payload.ageMax ?? 28,
    p_prompts_json: payload.prompts ?? [],
    p_photos_json: payload.photos ?? [],
    p_bio_spark: payload.bioSpark ?? '',
  });
  if (error) return { ok: false, error: friendlyError(error, 'Could not save Spark profile.') };
  const d = (data || {}) as Record<string, any>;
  return { ok: d.ok !== false, error: d.error ? String(d.error) : undefined, profile: d.profile };
}

export async function fetchSparkDeck(limit = 20): Promise<{ enabled: boolean; cards: SparkCard[]; myProfile?: Record<string, any> }> {
  const { data, error } = await supabase.rpc('get_spark_deck', { p_limit: limit });
  if (error || !data) return { enabled: false, cards: [] };
  const d = data as Record<string, any>;
  const rawCards = Array.isArray(d.cards) ? d.cards : [];
  return {
    enabled: Boolean(d.enabled),
    myProfile: d.my_profile,
    cards: rawCards.map((c: any) => ({
      userId: String(c.user_id),
      handle: String(c.handle || ''),
      displayName: String(c.display_name || c.handle || 'Student'),
      avatarUrl: c.avatar_url ? String(c.avatar_url) : undefined,
      avatarShape: c.avatar_shape === 'square' && String(c.account_tier || '').startsWith('org_') ? 'square' : 'circle',
      accountTier: c.account_tier ? String(c.account_tier) : 'free',
      affiliatedOrg: c.affiliated_org ? String(c.affiliated_org) : undefined,
      campus: String(c.campus || 'ALL'),
      department: String(c.department || ''),
      academicLevel: String(c.academic_level || ''),
      bio: String(c.bio || ''),
      age: typeof c.age === 'number' ? c.age : null,
      intent: (c.intent || 'vibing') as SparkIntent,
      gender: String(c.gender || 'prefer_not_to_say'),
      prompts: Array.isArray(c.prompts) ? c.prompts : [],
      photos: Array.isArray(c.photos) ? c.photos : [],
      interests: Array.isArray(c.interests) ? c.interests : [],
      isOnline: Boolean(c.is_online),
      sameCampus: Boolean(c.same_campus),
      sharedInterests: Number(c.shared_interests || 0),
    })),
  };
}

export async function submitSparkAction(targetId: string, action: SparkAction): Promise<{
  ok: boolean;
  matched?: boolean;
  matchSource?: 'spark' | 'secret_crush';
  conversationId?: string;
  peer?: { userId: string; handle: string; displayName: string; avatarUrl?: string; campus: string };
  error?: string;
}> {
  const { data, error } = await supabase.rpc('submit_spark_action', { p_target_id: targetId, p_action: action });
  if (error) return { ok: false, error: friendlyError(error, 'Action failed.') };
  const d = (data || {}) as Record<string, any>;
  if (d.ok === false) return { ok: false, error: String(d.error || 'Action failed.') };
  return {
    ok: true,
    matched: Boolean(d.matched),
    matchSource: d.match_source === 'secret_crush' ? 'secret_crush' : 'spark',
    conversationId: d.conversation_id ? String(d.conversation_id) : undefined,
    peer: d.peer
      ? {
          userId: String(d.peer.user_id),
          handle: String(d.peer.handle || ''),
          displayName: String(d.peer.display_name || ''),
          avatarUrl: d.peer.avatar_url ? String(d.peer.avatar_url) : undefined,
          campus: String(d.peer.campus || 'ALL'),
        }
      : undefined,
  };
}

export async function getSecretCrushStatus(targetId: string): Promise<{ canCrush: boolean; hasCrushed: boolean; isMatched: boolean }> {
  if (!targetId) return { canCrush: false, hasCrushed: false, isMatched: false };
  const { data, error } = await supabase.rpc('get_secret_crush_status', { p_target_id: targetId });
  if (error || !data) return { canCrush: false, hasCrushed: false, isMatched: false };
  const d = data as Record<string, any>;
  return { canCrush: Boolean(d.can_crush), hasCrushed: Boolean(d.has_crushed), isMatched: Boolean(d.is_matched) };
}

export async function fetchSparkMatches(): Promise<SparkMatchItem[]> {
  const { data, error } = await supabase.rpc('list_spark_matches');
  if (error || !Array.isArray(data)) return [];
  return data.map((m: any) => ({
    matchId: String(m.match_id),
    matchSource: m.match_source === 'secret_crush' ? 'secret_crush' : 'spark',
    conversationId: m.conversation_id ? String(m.conversation_id) : undefined,
    matchedAt: String(m.matched_at || ''),
    peer: {
      userId: String(m.peer?.user_id || ''),
      handle: String(m.peer?.handle || ''),
      displayName: String(m.peer?.display_name || ''),
      avatarUrl: m.peer?.avatar_url ? String(m.peer.avatar_url) : undefined,
      campus: String(m.peer?.campus || 'ALL'),
      accountTier: m.peer?.account_tier ? String(m.peer.account_tier) : 'free',
      isOnline: Boolean(m.peer?.is_online),
    },
  }));
}

export async function unmatchSpark(matchId: string): Promise<boolean> {
  const { data, error } = await supabase.rpc('unmatch_spark', { p_match_id: matchId });
  return !error && Boolean((data as any)?.ok);
}

// ─────────────────────────────────────────────────────────────────────────────
// v103: Real-time Multiplayer Games (Chess, Tic-Tac-Toe, Connect 4, Checkers)
// ─────────────────────────────────────────────────────────────────────────────
export async function createGameSession(payload: {
  gameType: 'chess' | 'tictactoe' | 'connect4' | 'checkers';
  guestId?: string | null;
  conversationId?: string | null;
  timeControlSec?: number;
  initialBoard: Record<string, any>;
}): Promise<{ ok: boolean; session?: Record<string, any>; error?: string }> {
  const { data, error } = await supabase.rpc('create_game_session', {
    p_game_type: payload.gameType,
    p_guest_id: payload.guestId ?? null,
    p_conversation_id: payload.conversationId ?? null,
    p_time_control_sec: payload.timeControlSec ?? 300,
    p_initial_board: payload.initialBoard,
  });
  if (error) return { ok: false, error: friendlyError(error, 'Could not start game.') };
  const d = (data || {}) as Record<string, any>;
  return { ok: d.ok !== false, session: d.session, error: d.error ? String(d.error) : undefined };
}

export async function acceptGameSession(sessionId: string): Promise<{ ok: boolean; session?: Record<string, any>; error?: string; full?: boolean; can_spectate?: boolean }> {
  const { data, error } = await supabase.rpc('accept_game_session', { p_session_id: sessionId });
  if (error) return { ok: false, error: friendlyError(error, 'Could not join game.') };
  const d = (data || {}) as Record<string, any>;
  return {
    ok: d.ok !== false,
    session: d.session,
    error: d.error ? String(d.error) : undefined,
    full: Boolean(d.full),
    can_spectate: Boolean(d.can_spectate),
  };
}

export async function fetchLiveCampusGames(gameType?: string, campus?: string): Promise<Record<string, any>[]> {
  const { data, error } = await supabase.rpc('list_live_campus_games', {
    p_game_type: gameType || null,
    p_campus: campus && campus !== 'ALL' ? campus : null,
  });
  if (error || !Array.isArray(data)) return [];
  return data as Record<string, any>[];
}

export async function submitGameMove(payload: {
  sessionId: string;
  moveJson: Record<string, any>;
  nextBoard: Record<string, any>;
  nextTurnUserId?: string | null;
  winnerId?: string | null;
  resultReason?: string | null;
  isDraw?: boolean;
}): Promise<{ ok: boolean; session?: Record<string, any>; error?: string }> {
  const { data, error } = await supabase.rpc('submit_game_move', {
    p_session_id: payload.sessionId,
    p_move_json: payload.moveJson,
    p_next_board: payload.nextBoard,
    p_next_turn_user_id: payload.nextTurnUserId ?? null,
    p_winner_id: payload.winnerId ?? null,
    p_result_reason: payload.resultReason ?? null,
    p_is_draw: Boolean(payload.isDraw),
  });
  if (error) return { ok: false, error: friendlyError(error, 'Could not submit move.') };
  const d = (data || {}) as Record<string, any>;
  return { ok: d.ok !== false, session: d.session, error: d.error ? String(d.error) : undefined };
}

export async function resignGameSession(sessionId: string): Promise<{ ok: boolean; session?: Record<string, any> }> {
  const { data, error } = await supabase.rpc('resign_game_session', { p_session_id: sessionId });
  if (error) return { ok: false };
  const d = (data || {}) as Record<string, any>;
  return { ok: d.ok !== false, session: d.session };
}

export async function offerOrRespondDraw(sessionId: string, action: 'offer' | 'accept' | 'decline'): Promise<{ ok: boolean; session?: Record<string, any> }> {
  const { data, error } = await supabase.rpc('offer_or_respond_draw', { p_session_id: sessionId, p_action: action });
  if (error) return { ok: false };
  const d = (data || {}) as Record<string, any>;
  return { ok: d.ok !== false, session: d.session };
}

export async function restartGameSession(
  sessionId: string,
  initialBoard: Record<string, any>,
): Promise<{ ok: boolean; session?: Record<string, any>; error?: string }> {
  const { data, error } = await supabase.rpc('restart_game_session', {
    p_session_id: sessionId,
    p_initial_board: initialBoard,
  });
  if (error) return { ok: false, error: friendlyError(error, 'Could not restart game.') };
  const d = (data || {}) as Record<string, any>;
  return { ok: d.ok !== false, session: d.session, error: d.error ? String(d.error) : undefined };
}

export async function fetchMyGames(): Promise<Record<string, any>[]> {
  const { data, error } = await supabase.rpc('list_my_games', { p_limit: 30 });
  if (error || !Array.isArray(data)) return [];
  return data;
}

export async function fetchOpenCampusGames(gameType?: string, campus?: string): Promise<Record<string, any>[]> {
  const { data, error } = await supabase.rpc('list_open_campus_games', {
    p_game_type: gameType || null,
    p_campus: campus && campus !== 'ALL' ? campus : null,
  });
  if (error || !Array.isArray(data)) return [];
  return data;
}

export async function fetchGameLeaderboard(
  gameType: string = 'all',
  campus?: string | null,
  limit = 50,
): Promise<Record<string, any>[]> {
  const { data, error } = await supabase.rpc('list_game_leaderboard', {
    p_game_type: gameType || 'all',
    p_campus: campus && campus !== 'ALL' ? campus : null,
    p_limit: limit,
  });
  if (error || !Array.isArray(data)) return [];
  return data;
}

export async function fetchMyGameStats(): Promise<Record<string, any> | null> {
  const { data, error } = await supabase.rpc('get_my_game_stats');
  if (error || !data) return null;
  return data as Record<string, any>;
}

export async function fetchGameSessionDetail(sessionId: string): Promise<Record<string, any> | null> {
  if (!sessionId) return null;
  const { data, error } = await supabase.rpc('get_game_session_detail', { p_session_id: sessionId });
  if (!error && data) return data as Record<string, any>;
  const fallback = await supabase.from('game_sessions').select('*').eq('id', sessionId).single();
  return fallback.data ? (fallback.data as Record<string, any>) : null;
}

// ─────────────────────────────────────────────────────────────────────────────
// v104: Stories+ Interactive Stickers, Highlights & Close Friends
// ─────────────────────────────────────────────────────────────────────────────
export async function submitStoryStickerResponse(storyId: string, stickerId: string, responseJson: Record<string, any>) {
  const { data, error } = await supabase.rpc('submit_story_sticker_response', {
    p_story_id: storyId,
    p_sticker_id: stickerId,
    p_response_json: responseJson,
  });
  if (error) return null;
  return data as Record<string, any>;
}

export async function fetchStoryStickerSummary(storyId: string, stickerId: string) {
  const { data, error } = await supabase.rpc('get_story_sticker_summary', {
    p_story_id: storyId,
    p_sticker_id: stickerId,
  });
  if (error) return null;
  return data as Record<string, any>;
}

export async function fetchProfileHighlights(userId: string): Promise<Record<string, any>[]> {
  if (!userId) return [];
  const { data, error } = await supabase.rpc('list_profile_highlights', { p_user_id: userId });
  if (error || !Array.isArray(data)) return [];
  return data;
}

export async function createOrAddStoryHighlight(payload: {
  title: string;
  storyId?: string | null;
  highlightId?: string | null;
  coverUrl?: string | null;
  slideType?: string;
  mediaUrl?: string | null;
  caption?: string | null;
  textOverlay?: string | null;
  bgHexStart?: string | null;
  bgHexEnd?: string | null;
  stickersJson?: Record<string, any>[];
  filterId?: string | null;
}) {
  const { data, error } = await supabase.rpc('create_or_add_story_highlight', {
    p_title: payload.title,
    p_story_id: payload.storyId ?? null,
    p_highlight_id: payload.highlightId ?? null,
    p_cover_url: payload.coverUrl ?? null,
    p_slide_type: payload.slideType ?? 'photo',
    p_media_url: payload.mediaUrl ?? null,
    p_caption: payload.caption ?? null,
    p_text_overlay: payload.textOverlay ?? null,
    p_bg_hex_start: payload.bgHexStart ?? null,
    p_bg_hex_end: payload.bgHexEnd ?? null,
    p_stickers_json: payload.stickersJson ?? [],
    p_filter_id: payload.filterId ?? null,
  });
  if (error) return { ok: false };
  return data as Record<string, any>;
}

export async function toggleCloseFriend(friendId: string): Promise<{ ok: boolean; isCloseFriend?: boolean }> {
  const { data, error } = await supabase.rpc('toggle_close_friend', { p_friend_id: friendId });
  if (error) return { ok: false };
  const d = (data || {}) as Record<string, any>;
  return { ok: d.ok !== false, isCloseFriend: Boolean(d.is_close_friend) };
}
