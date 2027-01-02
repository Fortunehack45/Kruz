import { useEffect, useMemo, useState } from 'react';
import {
  ArrowLeft,
  ArrowUpRight,
  Clock,
  MagnifyingGlass,
  Play,
  SlidersHorizontal,
  X,
} from '@phosphor-icons/react';
import type { CommunityItem, PostMediaItem, PulsePost, ReelItem, SquadPost } from '../types';
import { supabase } from '../services/supabase';
import { buildWhoToFollowList, fetchMyFollowingHandles, MAX_WHO_TO_FOLLOW, searchProfiles, toggleFollow } from '../services/kruzApi';
import { getFollowingHandles, subscribeFollowingHandles } from '../services/kruzCache';
import {
  clearUserSearchHistory,
  deleteUserSearchItem,
  fetchUserSearchHistory,
  loadLocalSearchHistory,
  recordUserSearch,
  type UserSearchHistoryItem,
} from '../services/searchHistoryStore';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';
import { PersonRowSkeleton, PulsePostSkeleton, SearchCommunityStripSkeleton, SearchReelGridSkeleton, SquadThreadSkeleton } from './KruzSkeleton';
import { MediaGrid } from './MediaGrid';

const TRENDS: { topic: string; subtitle: string; count: string }[] = [];

const isVideoUrl = (url?: string) => Boolean(url && /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(url));

function ReelCover({ url, alt }: { url?: string; alt: string }) {
  if (!url) return <div style={{ width: '100%', height: '100%', background: '#171920' }} />;
  if (isVideoUrl(url)) {
    return (
      <video
        src={`${url}#t=0.5`}
        muted
        playsInline
        preload="metadata"
        style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block', pointerEvents: 'none' }}
      />
    );
  }
  return <img src={url} alt={alt} style={{ width: '100%', height: '100%', objectFit: 'cover' }} />;
}

function fmt(n: number) {
  return n >= 1000 ? `${(n / 1000).toFixed(1).replace(/\.0$/, '')}K` : String(n);
}

export function SearchPage({
  posts,
  reels,
  squads,
  communities = [],
  isLoading = false,
  initialQuery = '',
  initialTab = 'top',
  onOpenPost,
  onOpenReel,
  onOpenSquad,
  onOpenCommunity,
  onToggleJoinCommunity,
  onJoinPublicGroup,
  onOpenProfile,
  onOpenMedia,
  onClose,
  onToast,
}: {
  posts: PulsePost[];
  reels: ReelItem[];
  squads: SquadPost[];
  communities?: CommunityItem[];
  isLoading?: boolean;
  initialQuery?: string;
  initialTab?: 'top' | 'posts' | 'reels' | 'squads' | 'people';
  onOpenPost: (id: string) => void;
  onOpenReel: (id: string) => void;
  onOpenSquad: (id: string) => void;
  onOpenCommunity?: (slug: string) => void;
  onToggleJoinCommunity?: (slug: string) => void;
  onJoinPublicGroup?: (groupId: string, title: string) => void;
  onOpenProfile: (handle: string) => void;
  onOpenMedia?: (items: PostMediaItem[], initialIndex: number, meta?: Omit<import('./MediaLightbox').MediaLightboxPayload, 'items' | 'initialIndex'>) => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}) {
  const [query, setQuery] = useState(initialQuery);
  const [tab, setTab] = useState<'top' | 'posts' | 'reels' | 'squads' | 'people'>(initialTab);
  const [currentUid, setCurrentUid] = useState<string | null>(null);
  const [historyItems, setHistoryItems] = useState<UserSearchHistoryItem[]>(() => loadLocalSearchHistory('global'));
  const [followed, setFollowed] = useState<Record<string, boolean>>(() => {
    const map: Record<string, boolean> = {};
    getFollowingHandles().forEach((h) => { map[h] = true; });
    return map;
  });

  useEffect(() => {
    void supabase.auth.getUser().then(({ data }) => {
      const uid = data.user?.id ?? null;
      setCurrentUid(uid);
      setHistoryItems(loadLocalSearchHistory('global', uid));
      void fetchUserSearchHistory('global', 20, uid).then(setHistoryItems);
    });
  }, []);

  useEffect(() => {
    return subscribeFollowingHandles((set) => {
      const next: Record<string, boolean> = {};
      set.forEach((h) => { next[h] = true; });
      setFollowed(next);
    });
  }, []);
  const [showFilter, setShowFilter] = useState(false);
  const [campusFilter, setCampusFilter] = useState('All');
  const [sortBy, setSortBy] = useState<'relevant' | 'latest'>('relevant');
  const [remoteCommunities, setRemoteCommunities] = useState<CommunityItem[]>([]);
  const [publicGroups, setPublicGroups] = useState<{ id: string; title: string; mono: string; bg: string; img?: string; membersCount: number; members: string; desc: string; inviteCode: string }[]>([]);
  const [livePeople, setLivePeople] = useState<{ name: string; handle: string; initials: string; color: string; img?: string; verified: boolean; isOrg?: boolean; isGov?: boolean; org?: string; orgAvatarUrl?: string }[]>([]);
  const [suggestedPeople, setSuggestedPeople] = useState<{ id?: string; isFeatured?: boolean; name: string; handle: string; initials: string; color: string; img?: string; verified: boolean; isOrg?: boolean; isGov?: boolean; org?: string; orgAvatarUrl?: string }[]>([]);
  const [isSearchingPeople, setIsSearchingPeople] = useState(false);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const { data: sessionData } = await supabase.auth.getSession();
        const myId = sessionData?.session?.user?.id;
        const [{ data: commRows }, { data: grpRows }, { data: sugRows }, followRes] = await Promise.all([
          supabase.from('communities').select('slug,name,description,campus,accent_color,icon_url,banner_url,members_count,is_private').eq('is_private', false).order('members_count', { ascending: false }).limit(60),
          supabase.from('conversations').select('id,title,description,avatar_url,accent_color,invite_code,members_count').eq('kind', 'group').eq('is_public', true).order('members_count', { ascending: false }).limit(40),
          supabase.rpc('get_suggested_creators', { p_limit: MAX_WHO_TO_FOLLOW }),
          myId ? supabase.from('follows').select('followee:profiles!follows_followee_id_fkey(handle)').eq('follower_id', myId) : Promise.resolve({ data: null }),
        ]);
        if (!active) return;
        const nextFollowed: Record<string, boolean> = {};
        if (Array.isArray((followRes as any)?.data)) {
          for (const row of (followRes as any).data) {
            const h = row?.followee?.handle;
            if (h) nextFollowed[String(h).toLowerCase()] = true;
          }
        }
        if (myId) void fetchMyFollowingHandles();
        if (Array.isArray(sugRows) && sugRows.length > 0) {
          for (const u of sugRows as any[]) {
            if (u.is_following && u.handle) nextFollowed[String(u.handle).toLowerCase()] = true;
          }
          setSuggestedPeople(
            buildWhoToFollowList(
              sugRows.map((u: any) => {
                const name = String(u.display_name || u.handle || 'Kruz User');
                const handle = String(u.handle || 'kruz_user');
                const tier = String(u.account_tier || 'free');
                return {
                  id: u.id ? String(u.id) : undefined,
                  isFeatured: Boolean(u.is_featured),
                  name,
                  handle,
                  initials: name.split(/\s+/).map((w: string) => w[0] || '').join('').slice(0, 2).toUpperCase() || 'K',
                  color: '#FF4F04',
                  img: u.avatar_url || undefined,
                  verified: Boolean(u.verified || tier !== 'free'),
                  isOrg: tier.startsWith('org_'),
                  isGov: tier === 'gov_school',
                  org: u.affiliated_org || undefined,
                  orgAvatarUrl: u.affiliated_org_avatar_url || undefined,
                };
              }),
              undefined,
              MAX_WHO_TO_FOLLOW,
            ),
          );
        }
        if (Object.keys(nextFollowed).length > 0) {
          setFollowed((prev) => ({ ...prev, ...nextFollowed }));
        }
        if (commRows?.length) {
          setRemoteCommunities(commRows.map((c: any) => ({
            slug: c.slug,
            name: c.name || c.slug.replace(/^k\//, ''),
            description: c.description || '',
            campus: c.campus || 'ALL',
            accentColor: c.accent_color || '#FF4F04',
            avatarUrl: c.icon_url || undefined,
            bannerUrl: c.banner_url || undefined,
            membersCount: c.members_count || 0,
            rules: [],
            joined: false,
            isAdmin: false,
            isPrivate: false,
          })));
        }
        if (grpRows?.length) {
          setPublicGroups(grpRows.map((g: any) => ({
            id: g.id,
            title: g.title || 'Group',
            mono: String(g.title || 'GR').split(' ').map((w: string) => w[0] || '').join('').slice(0, 2).toUpperCase() || 'GR',
            bg: g.accent_color || '#FF4F04',
            img: g.avatar_url || undefined,
            membersCount: Number(g.members_count || 1),
            members: fmt(g.members_count || 1),
            desc: g.description || 'Public group chat',
            inviteCode: g.invite_code || '',
          })));
        }
      } catch {
        // ignore offline
      }
    })();
    return () => { active = false; };
  }, []);

  const q = query.trim().toLowerCase();

  useEffect(() => {
    if (!q) { setLivePeople([]); setIsSearchingPeople(false); return; }
    let active = true;
    setIsSearchingPeople(true);
    (async () => {
      try {
        const list = await searchProfiles(q, 20);
        if (!active) return;
        setLivePeople(list.map((u) => ({
          name: u.name,
          handle: u.handle,
          initials: u.initials,
          color: u.accentColor || '#2E323B',
          img: u.avatarUrl,
          verified: u.verified,
          isOrg: u.avatarShape === 'square',
          isGov: u.isGov,
          org: u.affiliatedOrg,
          orgAvatarUrl: u.affiliatedOrgAvatarUrl,
        })));
      } catch {
        // ignore offline
      } finally {
        if (active) setIsSearchingPeople(false);
      }
    })();
    return () => { active = false; };
  }, [q]);

  const matchedPosts = useMemo(() => {
    if (!q) return [];
    const list = posts.filter((p) => {
      const okCampus = campusFilter === 'All' || p.author.campus.toLowerCase() === campusFilter.toLowerCase();
      return okCampus && (p.body.toLowerCase().includes(q) || p.author.name.toLowerCase().includes(q) || p.author.handle.toLowerCase().includes(q) || p.author.campus.toLowerCase().includes(q));
    });
    return sortBy === 'latest' ? list : [...list].sort((a, b) => (b.likes + b.reposts * 2) - (a.likes + a.reposts * 2));
  }, [q, posts, campusFilter, sortBy]);

  const matchedReels = useMemo(() => {
    if (!q) return [];
    return reels.filter((r) => {
      const okCampus = campusFilter === 'All' || r.creator.campus.toLowerCase() === campusFilter.toLowerCase();
      return okCampus && (r.caption.toLowerCase().includes(q) || r.creator.handle.toLowerCase().includes(q) || r.soundTitle.toLowerCase().includes(q) || r.creator.campus.toLowerCase().includes(q));
    });
  }, [q, reels, campusFilter]);

  const liveCommunities = useMemo(() => {
    const map = new Map<string, CommunityItem>();
    for (const c of communities) {
      if (!c.isPrivate) map.set(c.slug.toLowerCase(), c);
    }
    for (const c of remoteCommunities) {
      if (!c.isPrivate && !map.has(c.slug.toLowerCase())) map.set(c.slug.toLowerCase(), c);
    }
    return Array.from(map.values()).map((c) => ({
      id: c.slug,
      name: c.slug,
      title: c.name,
      campus: c.campus || 'ALL',
      mono: (c.name || c.slug.replace(/^k\//, '')).split(' ').map((w) => w[0] || '').join('').slice(0, 2).toUpperCase() || 'KZ',
      bg: c.accentColor || '#FF4F04',
      img: c.avatarUrl,
      membersCount: Number(c.membersCount || 0),
      members: fmt(c.membersCount || 0),
      joined: Boolean(c.joined),
      desc: c.description || `${c.name} community`,
    }));
  }, [communities, remoteCommunities]);

  const matchedComms = useMemo(() => {
    if (!q) return [];
    return liveCommunities.filter((c) => c.name.toLowerCase().includes(q) || c.title.toLowerCase().includes(q) || c.desc.toLowerCase().includes(q) || c.campus.toLowerCase().includes(q));
  }, [q, liveCommunities]);

  const matchedGroups = useMemo(() => {
    if (!q) return [];
    return publicGroups.filter((g) => g.title.toLowerCase().includes(q) || g.desc.toLowerCase().includes(q) || g.inviteCode.toLowerCase().includes(q));
  }, [q, publicGroups]);

  const matchedSquads = useMemo(() => {
    if (!q) return [];
    return squads.filter((s) => s.title.toLowerCase().includes(q) || s.body.toLowerCase().includes(q) || s.community.toLowerCase().includes(q) || s.campus.toLowerCase().includes(q));
  }, [q, squads]);

  const matchedPeople = useMemo(() => (q ? livePeople : []), [q, livePeople]);

  const recordEntry = (
    rawQuery: string,
    resultType: UserSearchHistoryItem['resultType'] = 'query',
    targetHandle?: string,
    targetLabel?: string,
    targetAvatarUrl?: string,
  ) => {
    void recordUserSearch({
      scope: 'global',
      query: rawQuery,
      resultType,
      targetHandle,
      targetLabel,
      targetAvatarUrl,
      userId: currentUid,
    }).then(setHistoryItems);
  };

  useEffect(() => {
    const clean = query.trim();
    if (clean.length < 2) return;
    const t = window.setTimeout(() => {
      recordEntry(clean, 'query');
    }, 1400);
    return () => window.clearTimeout(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [query, currentUid]);

  const selectQuery = (term: string) => {
    setQuery(term);
    recordEntry(term, 'query');
  };

  return (
    <div className="full-page-overlay k-desktop-centered-page" style={{ zIndex: 70 }}>
      <header style={{ paddingTop: 'var(--safe-top)', background: 'var(--bg-canvas)', borderBottom: '1px solid var(--border-hairline)', flexShrink: 0 }}>
        <div style={{ height: 58, padding: '0 12px', display: 'flex', alignItems: 'center', gap: 8 }}>
          <button type="button" onClick={onClose} aria-label="Back" style={{ width: 36, height: 36, borderRadius: '50%', display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--ink-primary)' }}>
            <ArrowLeft size={19} weight="bold" />
          </button>
          <div style={{ flex: 1, height: 40, borderRadius: 99, background: 'var(--bg-card)', border: '1px solid var(--border-hairline)', display: 'flex', alignItems: 'center', padding: '0 14px', gap: 8 }}>
            <MagnifyingGlass size={16} weight="bold" color="var(--ink-muted)" />
            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search posts, reels, k/squads, people..."
              style={{ flex: 1, minWidth: 0, background: 'transparent', border: 'none', outline: 'none', color: 'var(--ink-primary)', fontSize: 13.5, caretColor: 'var(--brand)' }}
            />
            {query && (
              <button type="button" onClick={() => setQuery('')} aria-label="Clear search" style={{ color: 'var(--ink-muted)', display: 'flex' }}>
                <X size={15} weight="bold" />
              </button>
            )}
          </div>
          <button type="button" onClick={() => setShowFilter(true)} aria-label="Filter search" style={{ width: 36, height: 36, borderRadius: '50%', background: 'var(--bg-card)', display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--ink-primary)', position: 'relative' }}>
            <SlidersHorizontal size={17} />
            {(campusFilter !== 'All' || sortBy !== 'relevant') && (
              <span style={{ position: 'absolute', top: 6, right: 6, width: 7, height: 7, borderRadius: '50%', background: 'var(--brand)' }} />
            )}
          </button>
        </div>

        {q && (
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(5, 1fr)', padding: '0 6px' }}>
            {(['top', 'posts', 'reels', 'squads', 'people'] as const).map((t) => (
              <button
                key={t}
                type="button"
                onClick={() => setTab(t)}
                style={{ height: 40, fontSize: 13, fontWeight: tab === t ? 700 : 500, color: tab === t ? 'var(--ink-primary)' : 'var(--ink-muted)', position: 'relative', textTransform: 'capitalize' }}
              >
                {t}
                {tab === t && <span style={{ position: 'absolute', left: '22%', right: '22%', bottom: 0, height: 2, borderRadius: 99, background: 'var(--brand)' }} />}
              </button>
            ))}
          </div>
        )}
      </header>

      <div style={{ flex: 1, overflowY: 'auto', padding: '12px 0 28px', display: 'flex', flexDirection: 'column', gap: 14 }}>
        {!q ? (
          <>
            {historyItems.length > 0 && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '0 16px 4px' }}>
                  <strong style={{ fontSize: 14.5 }}>Recent</strong>
                  <button
                    type="button"
                    onClick={() => void clearUserSearchHistory('global', currentUid).then(setHistoryItems)}
                    style={{ fontSize: 12.5, fontWeight: 600, color: 'var(--brand)' }}
                  >
                    Clear all
                  </button>
                </div>
                {historyItems.map((item) => {
                  const isProfile = item.resultType === 'profile' && Boolean(item.targetHandle);
                  const primary = isProfile ? (item.targetLabel || item.query) : item.query;
                  const secondary = isProfile ? `@${item.targetHandle}` : null;
                  const initials = primary.slice(0, 2).toUpperCase();
                  return (
                    <div key={item.id} style={{ display: 'flex', alignItems: 'center', gap: 11, padding: '6px 16px' }}>
                      <button
                        type="button"
                        onClick={() => {
                          if (isProfile && item.targetHandle) {
                            recordEntry(primary, 'profile', item.targetHandle, primary, item.targetAvatarUrl);
                            onOpenProfile(item.targetHandle);
                          } else {
                            selectQuery(item.query);
                          }
                        }}
                        style={{ display: 'flex', alignItems: 'center', gap: 11, flex: 1, minWidth: 0, textAlign: 'left' }}
                      >
                        {isProfile ? (
                          <Avatar initials={initials} color="#FF4F04" src={item.targetAvatarUrl} size={38} />
                        ) : (
                          <span style={{ width: 38, height: 38, borderRadius: '50%', background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: 'var(--ink-muted)', flexShrink: 0 }}>
                            <Clock size={16} weight="bold" />
                          </span>
                        )}
                        <div style={{ minWidth: 0 }}>
                          <div style={{ fontSize: 14, fontWeight: isProfile ? 700 : 500, color: 'var(--ink-primary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{primary}</div>
                          {secondary && <div style={{ fontSize: 12, color: 'var(--ink-muted)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{secondary}</div>}
                        </div>
                      </button>
                      <button
                        type="button"
                        aria-label="Remove recent search"
                        onClick={() => void deleteUserSearchItem('global', item, currentUid).then(setHistoryItems)}
                        style={{ width: 28, height: 28, borderRadius: '50%', color: 'var(--ink-muted)', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}
                      >
                        <X size={13} weight="bold" />
                      </button>
                    </div>
                  );
                })}
              </div>
            )}

            <strong style={{ fontSize: 15, padding: '0 16px' }}>Trending on Campus</strong>
            {TRENDS.map((tr) => (
              <button key={tr.topic} type="button" onClick={() => selectQuery(tr.topic)} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '4px 16px', textAlign: 'left' }}>
                <div>
                  <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{tr.subtitle}</div>
                  <div style={{ fontSize: 15, fontWeight: 700, color: 'var(--ink-primary)' }}>{tr.topic}</div>
                  <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>{tr.count}</div>
                </div>
                <ArrowUpRight size={16} color="var(--ink-muted)" />
              </button>
            ))}

            {suggestedPeople.length > 0 && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <strong style={{ fontSize: 15, padding: '0 16px' }}>Who to follow</strong>
                {suggestedPeople.slice(0, MAX_WHO_TO_FOLLOW).map((u) => {
                  const isFol = Boolean(followed[u.handle.toLowerCase()] ?? followed[u.handle]);
                  return (
                  <div key={u.handle} style={{ display: 'flex', alignItems: 'center', gap: 11, padding: '4px 16px' }}>
                    <button type="button" onClick={() => { recordEntry(u.name, 'profile', u.handle, u.name, u.img); onOpenProfile(u.handle); }} style={{ display: 'flex', alignItems: 'center', gap: 11, flex: 1, textAlign: 'left' }}>
                      <Avatar initials={u.initials} color={u.color} src={u.img} shape={u.isOrg ? 'square' : 'circle'} size={40} />
                      <div>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                          <strong style={{ fontSize: 14 }}>{u.name}</strong>
                          {u.verified && <VerifiedSeal size={13} variant={u.isGov ? 'gov' : u.isOrg ? 'org' : 'premium'} />}
                          {u.org && <AffiliateBadge orgName={u.org} avatarUrl={u.orgAvatarUrl} size={13} />}
                        </div>
                        <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>@{u.handle}</div>
                      </div>
                    </button>
                    <button
                      type="button"
                      onClick={async () => {
                        const key = u.handle.toLowerCase();
                        const prev = Boolean(followed[key] ?? followed[u.handle]);
                        setFollowed((p) => ({ ...p, [key]: !prev }));
                        const res = await toggleFollow(u.handle);
                        if (!res) {
                          setFollowed((p) => ({ ...p, [key]: prev }));
                          onToast('Could not update follow');
                        } else {
                          setFollowed((p) => ({ ...p, [key]: res.following }));
                        }
                      }}
                      style={{ borderRadius: 99, padding: '6px 14px', fontSize: 12.5, fontWeight: 700, background: isFol ? 'var(--bg-card)' : 'var(--btn-solid-bg)', color: isFol ? 'var(--ink-secondary)' : 'var(--btn-solid-ink)' }}
                    >
                      {isFol ? 'Following' : 'Follow'}
                    </button>
                  </div>
                  );
                })}
              </div>
            )}

            <strong style={{ fontSize: 15, padding: '4px 16px 0' }}>Explore Squads</strong>
            {liveCommunities.length === 0 && isLoading ? (
              <SearchCommunityStripSkeleton />
            ) : liveCommunities.length === 0 ? (
              <div style={{ padding: '4px 16px', fontSize: 13, color: 'var(--ink-muted)' }}>No communities yet. Create one in Squads.</div>
            ) : (
            <div style={{ display: 'flex', gap: 10, overflowX: 'auto', padding: '0 16px' }}>
              {liveCommunities.map((c) => (
                <div
                  key={c.id}
                  onClick={() => onOpenCommunity?.(c.id)}
                  style={{ width: 172, flexShrink: 0, cursor: 'pointer', borderRadius: 16, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', padding: 12, display: 'flex', flexDirection: 'column', gap: 8 }}
                >
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                    <Avatar initials={c.mono} color={c.bg} src={c.img} size={32} />
                    <div style={{ minWidth: 0 }}>
                      <div style={{ fontSize: 13, fontWeight: 700, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{c.name}</div>
                      <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>{c.members} {c.membersCount === 1 ? 'member' : 'members'}</div>
                    </div>
                  </div>
                  <div style={{ fontSize: 12, color: 'var(--ink-secondary)', lineHeight: 1.35 }}>{c.desc}</div>
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      if (onToggleJoinCommunity) onToggleJoinCommunity(c.id);
                      else onOpenCommunity?.(c.id);
                    }}
                    style={{ height: 30, borderRadius: 99, background: c.joined ? 'var(--bg-card)' : 'var(--btn-solid-bg)', color: c.joined ? 'var(--ink-secondary)' : 'var(--btn-solid-ink)', fontSize: 12, fontWeight: 700 }}
                  >
                    {c.joined ? 'Joined' : 'Join'}
                  </button>
                </div>
              ))}
            </div>
            )}

            <strong style={{ fontSize: 15, padding: '4px 16px 0' }}>Trending Reels</strong>
            {reels.length === 0 && isLoading ? (
              <SearchReelGridSkeleton />
            ) : (
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10, padding: '0 14px' }}>
              {reels.slice(0, 2).map((r) => (
                <button key={r.id} type="button" onClick={() => onOpenReel(r.id)} style={{ position: 'relative', aspectRatio: '9 / 13', borderRadius: 16, overflow: 'hidden', border: '1px solid var(--border-hairline)', textAlign: 'left', padding: 0, background: '#141418' }}>
                  <ReelCover url={r.thumbnailUrl || r.videoPosterUrl || r.videoUrl} alt={r.caption} />
                  <div style={{ position: 'absolute', left: 0, right: 0, bottom: 0, height: 100, background: 'linear-gradient(0deg, rgba(0,0,0,0.85), transparent)' }} />
                  <span style={{ position: 'absolute', top: 8, left: 8, borderRadius: 99, background: 'rgba(0,0,0,0.65)', color: '#fff', fontSize: 10.5, fontWeight: 700, padding: '3px 8px', display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                    <Play size={10} weight="fill" /> {fmt(r.likes)}
                  </span>
                  <div style={{ position: 'absolute', left: 9, right: 9, bottom: 9, color: '#fff', display: 'flex', alignItems: 'flex-end', justifyContent: 'space-between', gap: 6 }}>
                    <div style={{ minWidth: 0, flex: 1 }}>
                      <div style={{ fontSize: 11.5, fontWeight: 600, lineHeight: 1.3, display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>{r.caption.slice(0, 52)}</div>
                      <div style={{ fontSize: 10.5, opacity: 0.78 }}>@{r.creator.handle}</div>
                    </div>
                    {r.timeAgo && (
                      <span style={{ fontSize: 10, fontWeight: 600, color: 'rgba(255,255,255,0.9)', background: 'rgba(0,0,0,0.6)', padding: '2px 5px', borderRadius: 6, flexShrink: 0 }}>
                        {r.timeAgo}
                      </span>
                    )}
                  </div>
                </button>
              ))}
            </div>
            )}
          </>
        ) : (
          <>
            {(tab === 'top' || tab === 'people') && isSearchingPeople && matchedPeople.length === 0 && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8, padding: '0 14px' }}>
                <PersonRowSkeleton />
                <PersonRowSkeleton />
                <PersonRowSkeleton />
              </div>
            )}
            {(tab === 'top' || tab === 'posts') && isLoading && matchedPosts.length === 0 && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 10, padding: '0 12px' }}>
                <PulsePostSkeleton withMedia />
                <PulsePostSkeleton />
              </div>
            )}
            {(tab === 'top' || tab === 'squads') && isLoading && matchedSquads.length === 0 && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 10, padding: '0 12px' }}>
                <SquadThreadSkeleton withMedia />
              </div>
            )}
            {(tab === 'top' || tab === 'people') && matchedPeople.length > 0 && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <strong style={{ fontSize: 14.5, padding: '0 16px' }}>People</strong>
                {(tab === 'top' ? matchedPeople.slice(0, 2) : matchedPeople).map((u) => {
                  const isFol = Boolean(followed[u.handle.toLowerCase()] ?? followed[u.handle]);
                  return (
                  <div key={u.handle} style={{ display: 'flex', alignItems: 'center', gap: 11, padding: '4px 16px' }}>
                    <button type="button" onClick={() => { recordEntry(u.name, 'profile', u.handle, u.name, u.img); onOpenProfile(u.handle); }} style={{ display: 'flex', alignItems: 'center', gap: 11, flex: 1, textAlign: 'left' }}>
                      <Avatar initials={u.initials} color={u.color} src={u.img} shape={u.isOrg ? 'square' : 'circle'} size={40} />
                      <div>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                          <strong style={{ fontSize: 14 }}>{u.name}</strong>
                          {u.verified && <VerifiedSeal size={13} variant={u.isGov ? 'gov' : u.isOrg ? 'org' : 'premium'} />}
                          {u.org && <AffiliateBadge orgName={u.org} avatarUrl={u.orgAvatarUrl} size={13} />}
                        </div>
                        <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>@{u.handle}</div>
                      </div>
                    </button>
                    <button
                      type="button"
                      onClick={async () => {
                        const key = u.handle.toLowerCase();
                        const prev = Boolean(followed[key] ?? followed[u.handle]);
                        setFollowed((p) => ({ ...p, [key]: !prev }));
                        const res = await toggleFollow(u.handle);
                        if (!res) {
                          setFollowed((p) => ({ ...p, [key]: prev }));
                          onToast('Could not update follow');
                        } else {
                          setFollowed((p) => ({ ...p, [key]: res.following }));
                        }
                      }}
                      style={{ borderRadius: 99, padding: '6px 14px', fontSize: 12.5, fontWeight: 700, background: isFol ? 'var(--bg-card)' : 'var(--btn-solid-bg)', color: isFol ? 'var(--ink-secondary)' : 'var(--btn-solid-ink)' }}
                    >
                      {isFol ? 'Following' : 'Follow'}
                    </button>
                  </div>
                  );
                })}
              </div>
            )}

            {(tab === 'top' || tab === 'squads') && matchedComms.length > 0 && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8, padding: '0 14px' }}>
                <strong style={{ fontSize: 14.5, padding: '0 2px' }}>Communities</strong>
                {matchedComms.map((c) => (
                  <div key={c.id} onClick={() => onOpenCommunity?.(c.id)} style={{ cursor: 'pointer', display: 'flex', alignItems: 'center', gap: 10, padding: 12, borderRadius: 16, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}>
                    <Avatar initials={c.mono} color={c.bg} src={c.img} size={38} />
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ fontSize: 14, fontWeight: 700 }}>{c.name}</div>
                      <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{c.title} · {c.members} {c.membersCount === 1 ? 'member' : 'members'}</div>
                    </div>
                    <button type="button" onClick={(e) => { e.stopPropagation(); onOpenCommunity?.(c.id); }} style={{ borderRadius: 99, padding: '6px 13px', fontSize: 12, fontWeight: 700, background: 'var(--btn-solid-bg)', color: 'var(--btn-solid-ink)' }}>
                      {c.joined ? 'Open' : 'View'}
                    </button>
                  </div>
                ))}
              </div>
            )}

            {(tab === 'top' || tab === 'squads') && matchedGroups.length > 0 && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8, padding: '0 14px' }}>
                <strong style={{ fontSize: 14.5, padding: '0 2px' }}>Groups</strong>
                {matchedGroups.map((g) => (
                  <div key={g.id} onClick={() => onJoinPublicGroup?.(g.id, g.title)} style={{ cursor: 'pointer', display: 'flex', alignItems: 'center', gap: 10, padding: 12, borderRadius: 16, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}>
                    <Avatar initials={g.mono} color={g.bg} src={g.img} shape="square" size={38} />
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ fontSize: 14, fontWeight: 700 }}>{g.title}</div>
                      <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{g.members} {g.membersCount === 1 ? 'member' : 'members'} · {g.desc}</div>
                    </div>
                    <button type="button" onClick={(e) => { e.stopPropagation(); onJoinPublicGroup?.(g.id, g.title); }} style={{ borderRadius: 99, padding: '6px 13px', fontSize: 12, fontWeight: 700, background: 'var(--btn-solid-bg)', color: 'var(--btn-solid-ink)' }}>
                      Join
                    </button>
                  </div>
                ))}
              </div>
            )}

            {(tab === 'top' || tab === 'reels') && matchedReels.length > 0 && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <strong style={{ fontSize: 14.5, padding: '0 16px' }}>Reels</strong>
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10, padding: '0 14px' }}>
                  {(tab === 'top' ? matchedReels.slice(0, 2) : matchedReels).map((r) => (
                    <button key={r.id} type="button" onClick={() => onOpenReel(r.id)} style={{ position: 'relative', aspectRatio: '9 / 13', borderRadius: 16, overflow: 'hidden', border: '1px solid var(--border-hairline)', textAlign: 'left', padding: 0, background: '#141418' }}>
                      <ReelCover url={r.thumbnailUrl || r.videoPosterUrl || r.videoUrl} alt={r.caption} />
                      <div style={{ position: 'absolute', left: 0, right: 0, bottom: 0, height: 100, background: 'linear-gradient(0deg, rgba(0,0,0,0.85), transparent)' }} />
                      <span style={{ position: 'absolute', top: 8, left: 8, borderRadius: 99, background: 'rgba(0,0,0,0.65)', color: '#fff', fontSize: 10.5, fontWeight: 700, padding: '3px 8px', display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                        <Play size={10} weight="fill" /> {fmt(r.likes)}
                      </span>
                      <div style={{ position: 'absolute', left: 9, right: 9, bottom: 9, color: '#fff', display: 'flex', alignItems: 'flex-end', justifyContent: 'space-between', gap: 6 }}>
                        <div style={{ minWidth: 0, flex: 1, fontSize: 11.5, fontWeight: 600, lineHeight: 1.3 }}>{r.caption.slice(0, 50)}</div>
                        {r.timeAgo && (
                          <span style={{ fontSize: 10, fontWeight: 600, color: 'rgba(255,255,255,0.9)', background: 'rgba(0,0,0,0.6)', padding: '2px 5px', borderRadius: 6, flexShrink: 0 }}>
                            {r.timeAgo}
                          </span>
                        )}
                      </div>
                    </button>
                  ))}
                </div>
              </div>
            )}

            {(tab === 'top' || tab === 'posts') && matchedPosts.length > 0 && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 10, padding: '0 14px' }}>
                <strong style={{ fontSize: 14.5, padding: '0 2px' }}>Posts</strong>
                {(tab === 'top' ? matchedPosts.slice(0, 3) : matchedPosts).map((p) => (
                  <button key={p.id} type="button" onClick={() => onOpenPost(p.id)} style={{ textAlign: 'left', borderRadius: 18, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', padding: 14, display: 'flex', flexDirection: 'column', gap: 8 }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 9 }}>
                      <Avatar initials={p.author.initials} color={p.author.accentColor} src={p.author.avatarUrl} shape={p.author.avatarShape} size={34} />
                      <div>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                          <strong style={{ fontSize: 13.5 }}>{p.author.name}</strong>
                          {p.author.verified && <VerifiedSeal size={12.5} variant={p.author.isGov ? 'gov' : p.author.subscriptionTier?.startsWith('org_') ? 'org' : 'premium'} />}
                          {p.author.affiliatedOrg && <AffiliateBadge orgName={p.author.affiliatedOrg} avatarUrl={p.author.affiliatedOrgAvatarUrl} size={13} />}
                        </div>
                        <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>@{p.author.handle} · {p.author.campus} · {p.timeAgo}</div>
                      </div>
                    </div>
                    <div style={{ fontSize: 14, lineHeight: 1.4, color: 'var(--ink-primary)' }}>{p.body}</div>
                    {(p.mediaItems?.length || p.imageUrl) && (
                      <MediaGrid
                        media={p.mediaItems?.length ? p.mediaItems : [{ url: p.imageUrl!, type: 'image' }]}
                        maxHeight={160}
                        onOpenMedia={(items, idx) =>
                          onOpenMedia?.(items, idx, {
                            postId: p.id,
                            authorName: p.author.name,
                            authorHandle: p.author.handle,
                            authorAvatarUrl: p.author.avatarUrl,
                            authorAvatarShape: p.author.avatarShape,
                            authorVerified: p.author.verified,
                            authorIsOrg: Boolean(p.author.subscriptionTier?.startsWith('org_') || p.author.avatarShape === 'square'),
                            authorIsGov: p.author.isGov,
                            affiliatedOrg: p.author.affiliatedOrg,
                            affiliatedOrgAvatarUrl: p.author.affiliatedOrgAvatarUrl,
                            caption: p.body,
                            likes: p.likes,
                            reposts: p.reposts,
                            replies: p.replies.length,
                            liked: Boolean(p.liked),
                            reposted: Boolean(p.reposted),
                            bookmarked: Boolean(p.bookmarked),
                          })
                        }
                      />
                    )}
                  </button>
                ))}
              </div>
            )}

            {(tab === 'top' || tab === 'squads') && matchedSquads.length > 0 && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 10, padding: '0 14px' }}>
                <strong style={{ fontSize: 14.5, padding: '0 2px' }}>Discussions</strong>
                {(tab === 'top' ? matchedSquads.slice(0, 2) : matchedSquads).map((sq) => (
                  <button key={sq.id} type="button" onClick={() => onOpenSquad(sq.id)} style={{ textAlign: 'left', borderRadius: 18, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', padding: 14, display: 'flex', flexDirection: 'column', gap: 5 }}>
                    <div style={{ fontSize: 12, fontWeight: 700 }}>{sq.community} <span style={{ color: 'var(--ink-muted)', fontWeight: 400 }}>· {sq.timeAgo}</span></div>
                    <div style={{ fontSize: 14.5, fontWeight: 700, color: 'var(--ink-primary)' }}>{sq.title}</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{sq.score} votes · {sq.replyCount || sq.comments.length} comments</div>
                  </button>
                ))}
              </div>
            )}
          </>
        )}
      </div>

      {showFilter && (
        <div className="sheet-backdrop" onClick={() => setShowFilter(false)}>
          <div className="sheet-panel" onClick={(e) => e.stopPropagation()} style={{ padding: '16px 20px 24px', display: 'flex', flexDirection: 'column', gap: 14 }}>
            <strong style={{ fontSize: 18 }}>Filter search</strong>
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
              {['All', 'UNILAG', 'OAU', 'UI', 'ABU'].map((c) => (
                <button key={c} type="button" onClick={() => setCampusFilter(c)} style={{ borderRadius: 99, padding: '7px 13px', fontSize: 12.5, fontWeight: 700, background: campusFilter === c ? 'var(--btn-solid-bg)' : 'var(--bg-card)', color: campusFilter === c ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)' }}>
                  {c}
                </button>
              ))}
            </div>
            <div style={{ display: 'flex', gap: 8 }}>
              {(['relevant', 'latest'] as const).map((s) => (
                <button key={s} type="button" onClick={() => setSortBy(s)} style={{ borderRadius: 99, padding: '7px 14px', fontSize: 12.5, fontWeight: 700, textTransform: 'capitalize', background: sortBy === s ? 'var(--btn-solid-bg)' : 'var(--bg-card)', color: sortBy === s ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)' }}>
                  {s}
                </button>
              ))}
            </div>
            <button type="button" onClick={() => setShowFilter(false)} style={{ height: 44, borderRadius: 99, background: 'var(--btn-solid-bg)', color: 'var(--btn-solid-ink)', fontSize: 14, fontWeight: 700 }}>
              Apply filters
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
