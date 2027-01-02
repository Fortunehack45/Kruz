import { useEffect, useMemo, useRef, useState } from 'react';
import { validateKruzHandle } from '../utils/handleValidation';
import {
  getCachedAchievementsSummary,
  getCachedMonetization,
  getCachedProfile,
  getCachedRelationship,
  getFollowingHandles,
  isFollowingHandle,
  resolveEffectiveAccountStatus,
  setCachedAchievementsSummary,
  setCachedMonetization,
  setFollowState,
  subscribeFollowingHandles,
} from '../services/kruzCache';
import { KruzRulesModal } from './AccountModerationViews';
import { ProfileAchievementsMinimalRow } from './AchievementMedal';
import {
  ShieldWarning,
  UserCircle,
  Warning,
} from '@phosphor-icons/react';
import {
  ArrowLeft,
  ArrowUp,
  Bell,
  BellSlash,
  CalendarBlank,
  Camera,
  CaretRight,
  ChatCircle,
  Check,
  Clock,
  Coins,
  Crown,
  DeviceMobile,
  Export,
  EyeSlash,
  Flag,
  Globe,
  GraduationCap,
  LinkSimple,
  MapPin,
  Play,
  Repeat,
  ShieldCheck,
  Sparkle,
  Broadcast,
  SpeakerSimpleHigh,
  X,
} from '@phosphor-icons/react';
import { EMPTY_PROFILE } from '../data/constants';
import { kzSpotPrice } from '../engine/rustCore';
import {
  checkHandleAvailabilityWeb,
  checkHandleAvailableWeb,
  fetchAchievementsSummary,
  fetchProfileByHandle,
  fetchProfileHighlights,
  fetchUserActiveSpace,
  formatProfileDayMonthYear,
  getProfileRelationship,
  listProfileConnections,
  listProfileOrgAffiliates,
  listProfileReplies,
  listProfileRepostedComments,
  listProfileRepostedReels,
  recordProfileVisit,
  setPostNotificationMode,
  toggleFollow,
  uploadKruzMedia,
  type ActiveSpacePresence,
  type ProfileRepostedReelRow,
} from '../services/kruzApi';
import type { AvatarShape, CommunityItem, PostMarketAsset, PostMediaItem, ProfileAchievementsSummary, ProfileReplyThread, PulsePost, ReelItem, RepostedCommentItem, SquadPost, UserProfile } from '../types';
import { Avatar } from './Avatar';
import { CampusPickerSheet } from './CampusPickerSheet';
import { AffiliateBadge, BookmarkGlyph, HeartGlyph, KzCoinMark, ReplyGlyph, RepostGlyph, ShareUpGlyph, VerifiedSeal } from './Icons';
import { nativeShareUrl, profileShareUrl } from '../services/shareLinks';
import { friendlyError } from '../utils/friendlyError';
import { ImageCropModal, type CropAspect } from './ImageCropModal';
import { ProfileShareCardModal } from './ProfileShareCardModal';
import { KruzMoreMenu } from './KruzMoreMenu';
import { KruzPullToRefresh } from './KruzBrandMotion';
import { MediaGrid } from './MediaGrid';
import { PulsePostCard, RepostedCommentCard } from './PulsePostCard';
import { RichText } from './RichText';
import { SquadPostCard } from './SquadPostCard';
import { PersonRowSkeleton, ProfilePageSkeleton } from './KruzSkeleton';
import { VerifiedAccountSheet } from './VerifiedAccountSheet';

const LEVELS = ['100L', '200L', '300L', '400L', '500L'];

interface ProfilePageProps {
  profile: UserProfile;
  isSelf: boolean;
  posts: PulsePost[];
  squads?: SquadPost[];
  communities?: CommunityItem[];
  reels: ReelItem[];
  repostedReelNotes?: Record<string, string>;
  marketAssets?: PostMarketAsset[];
  kzBalance?: number;
  initialTab?: 'posts' | 'affiliates' | 'squads' | 'reels' | 'reposts' | 'replies' | 'likes' | 'kz';
  initialEditOpen?: boolean;
  initialVerifiedSheetOpen?: boolean;
  isLoading?: boolean;
  pinnedPostId?: string | null;
  onTogglePinPost?: (postId: string) => void;
  onDeletePost?: (postId: string) => void;
  onEditPost?: (post: PulsePost) => void;
  onEditSquad?: (post: SquadPost) => void;
  onOpenEditHistory?: (kind: 'post' | 'comment', id: string, title?: string) => void;
  onOpenPost?: (postId: string) => void;
  onOpenPostAnalytics?: (postId: string) => void;
  onOpenQuotedPost?: (quoted: NonNullable<PulsePost['quotedPost']>) => void;
  onOpenCommentTarget?: (postId: string, commentId: string, postKind: 'pulse' | 'squad' | 'reel', communitySlug?: string) => void;
  onToggleLike?: (postId: string) => void;
  onOpenRepostMenu?: (post: PulsePost) => void;
  onToggleBookmark?: (postId: string) => void;
  onOpenPostMarket?: (post: PulsePost) => void;
  onOpenShareSheet?: (post: PulsePost) => void;
  onVotePoll?: (postId: string, optionId: string) => void;
  onPlaySpaceReplay?: (space: import('../types').AudioSpace) => void;
  onOpenSquad?: (postId: string) => void;
  onVoteSquad?: (postId: string, dir: 1 | -1) => void;
  onToggleJoinSquad?: (postId: string) => void;
  onToggleBookmarkSquad?: (postId: string) => void;
  onDeleteSquad?: (postId: string) => void;
  onOpenSquadMarket?: (post: SquadPost) => void;
  onOpenSquadRepostMenu?: (post: SquadPost) => void;
  onOpenSquadShareSheet?: (post: SquadPost) => void;
  onUncrosspostSquad?: (post: SquadPost) => void;
  onOpenReels?: () => void;
  onOpenReel?: (reelId: string) => void;
  onOpenProfile?: (handle: string) => void;
  onSearchHashtag?: (tag: string) => void;
  onOpenCommunity?: (slug: string) => void;
  onFollowChanged?: (nowFollowing: boolean) => void;
  onBack: () => void;
  onUpdateProfile: (patch: Partial<UserProfile>) => void;
  onMessageUser: () => void;
  onOpenPremium?: () => void;
  onOpenAchievements?: (handle: string, slug?: string | null) => void;
  onOpenMonetization?: () => void;
  onOpenTip?: (target: UserProfile) => void;
  onOpenSubscribe?: (target: UserProfile, plan: import('../types').CreatorSubscriptionPlan) => void;
  onOpenMarketAsset?: (assetId: string) => void;
  onOpenMedia?: (items: PostMediaItem[], initialIndex: number, meta?: Omit<import('./MediaLightbox').MediaLightboxPayload, 'items' | 'initialIndex'>) => void;
  onOpenUrl?: (url: string) => void;
  onNavScroll?: (hidden: boolean) => void;
  onToast: (msg: string) => void;
  onJoinLiveSpace?: (space: ActiveSpacePresence) => void;
  ownerModeration?: import('../types').AccountModerationStatus | null;
  onOpenAppeal?: () => void;
}

export function ProfilePage({
  profile: initialProfile,
  isSelf,
  posts,
  squads = [],
  communities = [],
  reels,
  repostedReelNotes = {},
  marketAssets = [],
  kzBalance = 0,
  initialTab = 'posts',
  initialEditOpen = false,
  initialVerifiedSheetOpen = false,
  isLoading = false,
  pinnedPostId = null,
  onTogglePinPost,
  onDeletePost,
  onEditPost,
  onEditSquad,
  onOpenEditHistory,
  onOpenPost,
  onOpenPostAnalytics,
  onOpenQuotedPost,
  onOpenCommentTarget,
  onToggleLike,
  onOpenRepostMenu,
  onToggleBookmark,
  onOpenPostMarket,
  onOpenShareSheet,
  onVotePoll,
  onPlaySpaceReplay,
  onOpenSquad,
  onVoteSquad,
  onToggleJoinSquad,
  onToggleBookmarkSquad,
  onDeleteSquad,
  onOpenSquadMarket,
  onOpenSquadRepostMenu,
  onOpenSquadShareSheet,
  onUncrosspostSquad,
  onOpenReels,
  onOpenReel,
  onOpenProfile,
  onSearchHashtag,
  onOpenCommunity,
  onFollowChanged,
  onBack,
  onUpdateProfile,
  onMessageUser,
  onOpenPremium,
  onOpenAchievements,
  onOpenMonetization,
  onOpenTip,
  onOpenSubscribe,
  onOpenMarketAsset,
  onOpenMedia,
  onOpenUrl,
  onNavScroll,
  onToast,
  onJoinLiveSpace,
  ownerModeration,
  onOpenAppeal,
}: ProfilePageProps) {
  const initialCachedProf = !isSelf && initialProfile.handle ? getCachedProfile(initialProfile.handle) : null;
  const initialCachedRel = !isSelf && initialProfile.handle ? getCachedRelationship(initialProfile.handle) : null;
  const initialCachedMon = !isSelf && initialProfile.handle ? getCachedMonetization(initialProfile.handle) : undefined;
  const [liveProfile, setLiveProfile] = useState<UserProfile | null>(initialCachedProf);
  const [remoteLoading, setRemoteLoading] = useState(!isSelf && !initialCachedProf && Boolean(initialProfile.handle));
  const profile = !isSelf && liveProfile ? liveProfile : initialProfile;
  const [tab, setTab] = useState<'posts' | 'affiliates' | 'squads' | 'reels' | 'reposts' | 'replies' | 'likes' | 'kz'>(initialTab);
  const [following, setFollowing] = useState(() =>
    Boolean(initialCachedRel?.following || (!isSelf && initialProfile.handle && isFollowingHandle(initialProfile.handle))),
  );
  const [followsMe, setFollowsMe] = useState(Boolean(initialCachedRel?.followsMe));
  const [followersLive, setFollowersLive] = useState<number | null>(initialCachedRel?.followersCount ?? initialCachedProf?.followers ?? null);
  const [followingLive, setFollowingLive] = useState<number | null>(initialCachedRel?.followingCount ?? initialCachedProf?.following ?? null);
  const [postNotifMode, setPostNotifMode] = useState<'all_posts' | 'all_posts_and_replies' | 'live_only' | 'off'>(initialCachedRel?.postNotificationMode ?? 'off');
  const [dmAccess, setDmAccess] = useState<'direct' | 'request' | 'restricted'>(initialCachedRel?.dmAccess ?? 'direct');
  const [dmReasonCode, setDmReasonCode] = useState(initialCachedRel?.dmReasonCode ?? '');
  const [creatorMon, setCreatorMon] = useState<import('../types').CreatorPublicMonetization | null>(initialCachedMon ?? null);
  const [achievementsSummary, setAchievementsSummary] = useState<ProfileAchievementsSummary | null>(() =>
    initialProfile.handle ? getCachedAchievementsSummary(initialProfile.handle) : null,
  );
  const [profileRepostedComments, setProfileRepostedComments] = useState<RepostedCommentItem[]>([]);
  const [profileRepostedReels, setProfileRepostedReels] = useState<ProfileRepostedReelRow[]>([]);
  const [liveOrgAffiliates, setLiveOrgAffiliates] = useState<UserProfile[]>([]);
  const [remoteReplies, setRemoteReplies] = useState<ProfileReplyThread[] | null>(null);
  const [repliesLoading, setRepliesLoading] = useState(false);
  const [revealedRestricted, setRevealedRestricted] = useState(false);
  const [showRulesModal, setShowRulesModal] = useState(false);
  const [showNotifSheet, setShowNotifSheet] = useState(false);
  const [editOpen, setEditOpen] = useState(initialEditOpen);
  const [showVerifiedSheet, setShowVerifiedSheet] = useState(initialVerifiedSheetOpen);
  useEffect(() => {
    if (initialVerifiedSheetOpen) setShowVerifiedSheet(true);
  }, [initialVerifiedSheetOpen]);
  const [showAboutAccount, setShowAboutAccount] = useState(false);
  const [showShareCard, setShowShareCard] = useState(false);
  const [connectionsTab, setConnectionsTab] = useState<'Followers' | 'Following' | 'Verified' | 'Karma' | null>(null);
  const [connectionsList, setConnectionsList] = useState<UserProfile[]>([]);
  const [connectionsLoading, setConnectionsLoading] = useState(false);
  const [followedHandles, setFollowedHandles] = useState<string[]>(() => Array.from(getFollowingHandles()));

  useEffect(() => {
    return subscribeFollowingHandles((set) => {
      setFollowedHandles(Array.from(set));
      const h = (profile.handle || initialProfile.handle || '').trim().replace(/^@+/, '').toLowerCase();
      if (!isSelf && h) setFollowing(set.has(h));
    });
  }, [isSelf, profile.handle, initialProfile.handle]);
  const [scrollY, setScrollY] = useState(0);
  const [tabsPinned, setTabsPinned] = useState(false);
  const scrollRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const h = profile.handle || initialProfile.handle;
    if (!h) return;
    if (tab !== 'replies') return;
    let active = true;
    setRepliesLoading(true);
    void listProfileReplies(h, 40)
      .then((rows) => {
        if (!active) return;
        setRemoteReplies(rows);
      })
      .catch(() => {
        if (!active) return;
        setRemoteReplies([]);
      })
      .finally(() => {
        if (active) setRepliesLoading(false);
      });
    return () => { active = false; };
  }, [tab, profile.handle, initialProfile.handle]);

  useEffect(() => {
    const h = profile.handle || initialProfile.handle;
    if (!h) return;
    const cached = getCachedAchievementsSummary(h);
    if (cached) setAchievementsSummary(cached);
    let active = true;
    void fetchAchievementsSummary(h).then((res) => {
      if (!active || !res) return;
      setCachedAchievementsSummary(h, res);
      setAchievementsSummary(res);
    });
    void listProfileRepostedComments(h, 40).then((items) => {
      if (!active) return;
      setProfileRepostedComments(items);
    });
    void listProfileRepostedReels(h, 40).then((items) => {
      if (!active) return;
      setProfileRepostedReels(items);
    });
    return () => {
      active = false;
    };
  }, [profile.handle, initialProfile.handle]);

  useEffect(() => {
    setRevealedRestricted(false);
    const cachedProf = !isSelf && initialProfile.handle ? getCachedProfile(initialProfile.handle) : null;
    const cachedRel = !isSelf && initialProfile.handle ? getCachedRelationship(initialProfile.handle) : null;
    const cachedMon = !isSelf && initialProfile.handle ? getCachedMonetization(initialProfile.handle) : undefined;
    setLiveProfile(cachedProf);
    setFollowersLive(cachedRel?.followersCount ?? cachedProf?.followers ?? null);
    setFollowingLive(cachedRel?.followingCount ?? cachedProf?.following ?? null);
    setFollowing(Boolean(cachedRel?.following));
    setFollowsMe(Boolean(cachedRel?.followsMe));
    setPostNotifMode(cachedRel?.postNotificationMode ?? 'off');
    setCreatorMon(cachedMon ?? null);
    if (isSelf || !initialProfile.handle) {
      setRemoteLoading(false);
      return;
    }
    void recordProfileVisit(initialProfile.handle);
    let active = true;
    setRemoteLoading(!cachedProf);
    (async () => {
      try {
        const [pRow, rel, mon] = await Promise.all([
          fetchProfileByHandle(initialProfile.handle),
          getProfileRelationship(initialProfile.handle),
          import('../services/monetizationApi').then((m) => m.getCreatorMonetizationPublic(initialProfile.handle)),
        ]);
        if (!active) return;
        setCreatorMon(mon);
        setCachedMonetization(initialProfile.handle, mon);
        if (pRow) {
          setLiveProfile(pRow);
          setFollowersLive(pRow.followers);
          setFollowingLive(pRow.following);
        }
        if (rel) {
          setFollowing(rel.following);
          setFollowsMe(rel.followsMe);
          setFollowersLive(rel.followersCount);
          setFollowingLive(rel.followingCount);
          setPostNotifMode(rel.postNotificationMode);
          setDmAccess(rel.dmAccess || 'direct');
          setDmReasonCode(rel.dmReasonCode || '');
          if (rel.accountStatus && rel.accountStatus !== 'active') {
            setLiveProfile((prev) => {
              const base = prev || pRow || initialProfile;
              return {
                ...base,
                accountStatus: rel.accountStatus,
                isBanned: rel.accountStatus === 'suspended',
                restrictedUntil: rel.restrictedUntil,
                restrictedFeatures: rel.restrictedFeatures,
              };
            });
          }
        }
      } catch {
        // ignore offline
      } finally {
        if (active) setRemoteLoading(false);
      }
    })();
    return () => { active = false; };
  }, [isSelf, initialProfile.handle]);

  useEffect(() => {
    if (!connectionsTab || connectionsTab === 'Karma' || !profile.handle) {
      setConnectionsList([]);
      return;
    }
    let active = true;
    setConnectionsLoading(true);
    const kind = connectionsTab === 'Following' ? 'following' : 'followers';
    listProfileConnections(profile.handle, kind)
      .then((rows) => {
        if (!active) return;
        setConnectionsList(rows);
        setConnectionsLoading(false);
        rows.forEach((r) => {
          getProfileRelationship(r.handle)
            .then((rel) => {
              if (!active || !rel) return;
              if (rel.following) {
                setFollowedHandles((prev) => (prev.includes(r.handle) ? prev : [...prev, r.handle]));
              }
            })
            .catch(() => {});
        });
      })
      .catch(() => {
        if (!active) return;
        setConnectionsList([]);
        setConnectionsLoading(false);
      });
    return () => { active = false; };
  }, [connectionsTab, profile.handle]);

  const tabsRef = useRef<HTMLDivElement>(null);
  const tabsSentinelRef = useRef<HTMLDivElement>(null);
  const lastScrollTopRef = useRef(0);
  useEffect(() => {
    const sentinel = tabsSentinelRef.current;
    if (!sentinel || typeof IntersectionObserver === 'undefined') return undefined;
    const obs = new IntersectionObserver(
      (entries) => {
        const entry = entries[0];
        if (!entry) return;
        setTabsPinned(!entry.isIntersecting && entry.boundingClientRect.top <= 64);
      },
      { threshold: [0, 1], rootMargin: '-58px 0px 0px 0px' },
    );
    obs.observe(sentinel);
    return () => obs.disconnect();
  }, [profile.handle, isSelf]);

  useEffect(() => {
    if (typeof window === 'undefined' || window.innerWidth < 768) return undefined;
    let raf = 0;
    const onWinScroll = () => {
      if (raf) return;
      raf = window.requestAnimationFrame(() => {
        raf = 0;
        const st = window.scrollY || 0;
        setScrollY(st);
      });
    };
    window.addEventListener('scroll', onWinScroll, { passive: true });
    return () => {
      if (raf) window.cancelAnimationFrame(raf);
      window.removeEventListener('scroll', onWinScroll);
    };
  }, []);
  const collapseProgress = Math.min(1, Math.max(0, scrollY / 100));
  const headerAlpha = Math.min(1, Math.max(0, (collapseProgress - 0.15) / 0.7));
  const titleAlpha = Math.min(1, Math.max(0, (collapseProgress - 0.45) / 0.45));
  const avatarScale = 1 - 0.42 * collapseProgress;
  const avatarAlpha = Math.max(0, 1 - Math.max(0, collapseProgress - 0.72) / 0.28);
  const isOrg = Boolean(profile.subscriptionTier?.startsWith('org_'));
  useEffect(() => {
    const cleanHandle = (profile.handle || initialProfile.handle || '').trim().replace(/^@+/, '');
    if (!isOrg || !cleanHandle) {
      setLiveOrgAffiliates([]);
      return;
    }
    let active = true;
    void listProfileOrgAffiliates(cleanHandle)
      .then((rows) => {
        if (active) setLiveOrgAffiliates(rows);
      })
      .catch(() => {
        if (active) setLiveOrgAffiliates([]);
      });
    return () => {
      active = false;
    };
  }, [isOrg, profile.handle, initialProfile.handle]);
  const isGov = Boolean(profile.subscriptionTier === 'gov_school' || profile.isGov);
  const sealVariant: 'premium' | 'org' | 'gov' = isOrg ? 'org' : isGov ? 'gov' : 'premium';

  const [editName, setEditName] = useState(profile.name);
  const [editHandle, setEditHandle] = useState(profile.handle);
  const [handleState, setHandleState] = useState<'current' | 'checking' | 'available' | 'taken' | 'invalid'>('current');
  const [handleErrMsg, setHandleErrMsg] = useState<string | null>(null);
  const editHandleCheck = useMemo(() => validateKruzHandle(editHandle), [editHandle]);
  const [editBio, setEditBio] = useState(profile.bio);
  const [editCampus, setEditCampus] = useState(profile.campus);
  const [showEditCampusPicker, setShowEditCampusPicker] = useState(false);
  const [editDept, setEditDept] = useState(profile.department);
  const [editLevel, setEditLevel] = useState(profile.level);
  const [editLocation, setEditLocation] = useState(profile.location || '');
  const [editWebsite, setEditWebsite] = useState(profile.website || '');
  const [editBanner, setEditBanner] = useState(profile.bannerUrl || '');
  const [editBannerFile, setEditBannerFile] = useState<File | undefined>();
  const [editAvatar, setEditAvatar] = useState(profile.avatarUrl || '');
  const [editAvatarFile, setEditAvatarFile] = useState<File | undefined>();
  const [editShape, setEditShape] = useState<AvatarShape>(profile.avatarShape);
  const [cropReq, setCropReq] = useState<{ src: string; aspect: CropAspect; kind: 'avatar' | 'banner' } | null>(null);

  useEffect(() => {
    setTab(initialTab);
  }, [initialTab]);

  useEffect(() => {
    if (editOpen) {
      setEditName(profile.name);
      setEditHandle(profile.handle);
      setHandleState('current');
      setEditBio(profile.bio);
      setEditCampus(profile.campus);
      setEditDept(profile.department);
      setEditLevel(profile.level);
      setEditLocation(profile.location || '');
      setEditWebsite(profile.website || '');
      setEditBanner(profile.bannerUrl || '');
      setEditBannerFile(undefined);
      setEditAvatar(profile.avatarUrl || '');
      setEditAvatarFile(undefined);
      setEditShape(profile.avatarShape);
    }
  }, [editOpen, profile]);

  useEffect(() => {
    if (!editOpen) return;
    if (editHandleCheck.valid && editHandleCheck.handle === profile.handle.toLowerCase()) {
      setHandleState('current');
      setHandleErrMsg(null);
      return;
    }
    if (!editHandleCheck.valid) {
      setHandleState('invalid');
      setHandleErrMsg(editHandleCheck.error);
      return;
    }
    setHandleState('checking');
    setHandleErrMsg(null);
    const timer = window.setTimeout(async () => {
      const res = await checkHandleAvailabilityWeb(editHandleCheck.handle);
      if (res.reason === 'error') {
        setHandleState('current');
        setHandleErrMsg(null);
      } else if (res.reason === 'invalid') {
        setHandleState('invalid');
        setHandleErrMsg(res.message || null);
      } else if (res.available) {
        setHandleState('available');
        setHandleErrMsg(null);
      } else {
        setHandleState('taken');
        setHandleErrMsg(res.message || null);
      }
    }, 360);
    return () => window.clearTimeout(timer);
  }, [editHandleCheck, editOpen, profile.handle]);

  const userPosts = posts.filter((p) => p.author.handle === profile.handle);
  const userMedia = [
    ...userPosts.filter((p) => p.imageUrl).map((p) => ({ id: p.id, url: p.imageUrl! })),
    ...reels.filter((r) => r.creator.handle === profile.handle).map((r) => ({ id: r.id, url: r.videoPosterUrl })),
  ];
  const savedPosts = posts.filter((p) => p.bookmarked);

  const avatarFileRef = useRef<HTMLInputElement | null>(null);
  const bannerFileRef = useRef<HTMLInputElement | null>(null);
  const handlePickCropSource = (e: React.ChangeEvent<HTMLInputElement>, kind: 'avatar' | 'banner') => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        setCropReq({
          src: reader.result,
          aspect: kind === 'banner' ? 'banner' : editShape === 'square' ? 'avatar-square' : 'avatar-circle',
          kind,
        });
      }
    };
    reader.readAsDataURL(file);
    e.target.value = '';
  };

  const isOrgAccount = Boolean(profile.subscriptionTier?.startsWith('org_'));
  const effectiveShape: AvatarShape = isOrgAccount && profile.avatarShape === 'square' ? 'square' : 'circle';

  const [liveSpace, setLiveSpace] = useState<ActiveSpacePresence | null>(null);
  const [profileHighlights, setProfileHighlights] = useState<Record<string, any>[]>([]);

  useEffect(() => {
    const uid = profile.id;
    if (!uid) {
      setLiveSpace(null);
      setProfileHighlights([]);
      return;
    }
    let alive = true;
    void fetchUserActiveSpace(uid).then((sp) => {
      if (alive) setLiveSpace(sp);
    });
    void fetchProfileHighlights(uid).then((rows) => {
      if (alive) setProfileHighlights(rows);
    });
    return () => { alive = false; };
  }, [profile.id, isSelf]);

  const saveEdit = async () => {
    let nextAvatarUrl = editAvatar || undefined;
    let nextBannerUrl = editBanner || undefined;
    if (profile.id && editAvatarFile) {
      const uploaded = await uploadKruzMedia(profile.id, editAvatarFile, 'avatars');
      if (uploaded) nextAvatarUrl = uploaded;
    }
    if (profile.id && editBannerFile) {
      const uploaded = await uploadKruzMedia(profile.id, editBannerFile, 'banners');
      if (uploaded) nextBannerUrl = uploaded;
    }
    onUpdateProfile({
      name: (editName.trim() || profile.name).slice(0, 50),
      handle: editHandleCheck.valid ? editHandleCheck.handle : profile.handle,
      bio: editBio.trim(),
      campus: editCampus,
      department: editDept.trim() || profile.department,
      level: editLevel,
      location: editLocation.trim(),
      website: editWebsite.trim(),
      bannerUrl: nextBannerUrl,
      avatarUrl: nextAvatarUrl,
      avatarShape: isOrgAccount ? editShape : 'circle',
    });
    setEditOpen(false);
    onToast('Profile updated');
  };

  // Full-Screen X-Style Edit Profile Page (NOT floating modal)
  if (editOpen) {
    const canSave = handleState !== 'taken' && handleState !== 'invalid' && handleState !== 'checking';
    return (
      <div className="edit-profile-page">
        {cropReq && (
          <ImageCropModal
            src={cropReq.src}
            aspect={cropReq.aspect}
            title={cropReq.kind === 'banner' ? 'Adjust banner' : 'Adjust photo'}
            onCancel={() => setCropReq(null)}
            onApply={({ dataUrl, file }) => {
              if (cropReq.kind === 'banner') {
                setEditBanner(dataUrl);
                setEditBannerFile(file);
              } else {
                setEditAvatar(dataUrl);
                setEditAvatarFile(file);
              }
              setCropReq(null);
            }}
          />
        )}
        <header className="edit-profile-header">
          <button
            onClick={() => setEditOpen(false)}
            style={{ fontSize: 15, fontWeight: 500, color: 'var(--ink-secondary)' }}
          >
            Cancel
          </button>
          <span style={{ fontSize: 16, fontWeight: 700, color: 'var(--ink-primary)' }}>
            Edit profile
          </span>
          <button className="composer-cta" disabled={!canSave} onClick={saveEdit}>
            Save
          </button>
        </header>

        <div className="edit-profile-scroll">
          <input ref={bannerFileRef} type="file" accept="image/*" style={{ display: 'none' }} onChange={(e) => handlePickCropSource(e, 'banner')} />
          {/* Editable 3:1 cover banner with X-style crop/adjust */}
          <div className="edit-banner-box" onClick={() => bannerFileRef.current?.click()} role="button" aria-label="Change cover photo">
            {editBanner && <img src={editBanner} alt="" />}
            <div className="edit-media-overlay">
              <span className="edit-cam-btn">
                <Camera size={20} weight="bold" />
              </span>
            </div>
          </div>

          {/* Editable overlapping avatar (real device photo picker + crop/adjust) */}
          <div className="edit-avatar-row">
            <input
              ref={avatarFileRef}
              type="file"
              accept="image/*"
              style={{ display: 'none' }}
              onChange={(e) => handlePickCropSource(e, 'avatar')}
            />
            <div
              className={`edit-avatar-box ${editShape}`}
              onClick={() => avatarFileRef.current?.click()}
              role="button"
              aria-label="Change profile photo"
            >
              {editAvatar ? (
                <img src={editAvatar} alt="" />
              ) : (
                <div style={{ width: '100%', height: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center', background: 'var(--bg-card)', fontSize: 22, fontWeight: 800 }}>
                  {profile.initials}
                </div>
              )}
              <div className="edit-media-overlay">
                <span className="edit-cam-btn" style={{ width: 34, height: 34 }}>
                  <Camera size={16} weight="bold" />
                </span>
              </div>
            </div>

            {isOrgAccount ? (
              <div style={{ display: 'flex', gap: 6, paddingBottom: 6 }}>
                {(['circle', 'square'] as const).map((s) => (
                  <button
                    key={s}
                    className={`r-chip ${editShape === s ? 'active' : ''}`}
                    style={{ height: 30, padding: '0 13px', textTransform: 'capitalize' }}
                    onClick={() => setEditShape(s)}
                  >
                    {s}
                  </button>
                ))}
              </div>
            ) : (
              <div style={{ fontSize: 11.5, color: 'var(--ink-muted)', paddingBottom: 10 }}>
                Square frame is for verified organizations
              </div>
            )}
          </div>

          <div className="edit-fields-wrap">
            <label className="edit-field-group">
              <div className="edit-field-head">
                <span>Name</span>
                <span>{editName.length}/16</span>
              </div>
              <input
                className="edit-field-input"
                maxLength={16}
                placeholder="Add your name"
                value={editName}
                onChange={(e) => setEditName(e.target.value)}
              />
            </label>

            <label className="edit-field-group">
              <div className="edit-field-head">
                <span>Username</span>
                <span style={{ color: handleState === 'available' ? 'var(--emerald)' : handleState === 'taken' || handleState === 'invalid' ? 'var(--crimson)' : 'var(--ink-muted)' }}>
                  {handleState === 'checking' ? 'Checking...' : handleState === 'available' ? 'Available' : handleState === 'taken' ? 'Unavailable' : handleState === 'invalid' ? 'Invalid' : 'Current'}
                </span>
              </div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 2 }}>
                <span style={{ color: 'var(--brand)', fontWeight: 800, fontSize: 15 }}>@</span>
                <input
                  className="edit-field-input"
                  maxLength={24}
                  placeholder="username"
                  value={editHandle}
                  onChange={(e) => setEditHandle(e.target.value.replace(/[\r\n]/g, '').slice(0, 24))}
                />
              </div>
              {(handleState === 'invalid' || handleState === 'taken') && handleErrMsg && (
                <div style={{ fontSize: 12, fontWeight: 600, color: 'var(--crimson)', marginTop: 6 }}>
                  {handleErrMsg}
                </div>
              )}
            </label>

            <label className="edit-field-group">
              <div className="edit-field-head">
                <span>Bio</span>
                <span>{editBio.length}/160</span>
              </div>
              <textarea
                className="edit-field-input"
                rows={3}
                maxLength={160}
                placeholder="Add a bio to your profile"
                value={editBio}
                onChange={(e) => setEditBio(e.target.value)}
              />
            </label>

            <button
              type="button"
              className="edit-field-group"
              style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', textAlign: 'left', width: '100%' }}
              onClick={() => setShowEditCampusPicker(true)}
            >
              <div>
                <div className="edit-field-head"><span>Campus</span></div>
                <div style={{ fontSize: 15, fontWeight: 700, color: 'var(--ink-primary)', paddingTop: 2 }}>
                  {editCampus || 'Choose your university'}
                </div>
              </div>
              <CaretRight size={14} weight="bold" color="var(--ink-muted)" />
            </button>

            <label className="edit-field-group">
              <div className="edit-field-head">
                <span>Department</span>
              </div>
              <input
                className="edit-field-input"
                placeholder="e.g. Computer Science"
                value={editDept}
                onChange={(e) => setEditDept(e.target.value)}
              />
            </label>

            <div className="edit-field-group">
              <div className="edit-field-head">
                <span>Level</span>
              </div>
              <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', paddingTop: 2 }}>
                {LEVELS.map((lvl) => (
                  <button
                    key={lvl}
                    type="button"
                    className={`r-chip ${editLevel === lvl ? 'active' : ''}`}
                    style={{ height: 30, padding: '0 13px', fontSize: 12.5 }}
                    onClick={() => setEditLevel(lvl)}
                  >
                    {lvl}
                  </button>
                ))}
              </div>
            </div>

            <label className="edit-field-group">
              <div className="edit-field-head">
                <span>Location</span>
              </div>
              <input
                className="edit-field-input"
                placeholder="e.g. Lagos, Nigeria"
                value={editLocation}
                onChange={(e) => setEditLocation(e.target.value)}
              />
            </label>

            <label className="edit-field-group">
              <div className="edit-field-head">
                <span>Website</span>
              </div>
              <input
                className="edit-field-input"
                placeholder="Add your link"
                value={editWebsite}
                onChange={(e) => setEditWebsite(e.target.value)}
              />
            </label>
          </div>
        </div>
        {showEditCampusPicker && (
          <CampusPickerSheet
            activeCampus={editCampus}
            onSelect={(c) => { setEditCampus(c); setShowEditCampusPicker(false); }}
            onClose={() => setShowEditCampusPicker(false)}
          />
        )}
      </div>
    );
  }

  // Full-Screen X-Style "About this account" Page (Kruz style)
  if (showAboutAccount) {
    const tierLabel =
      profile.subscriptionTier === 'org_custom'
        ? 'Organization Custom'
        : profile.subscriptionTier === 'org_scale'
          ? 'Organization Scale'
          : profile.subscriptionTier === 'org_growth'
            ? 'Organization Growth'
            : profile.subscriptionTier === 'org_starter'
              ? 'Organization Starter'
              : profile.subscriptionTier === 'premium_pro'
                ? 'Premium Pro'
                : profile.subscriptionTier === 'premium'
                  ? 'Premium'
                  : 'Free';
    return (
      <div className="edit-profile-page">
        <header className="edit-profile-header" style={{ justifyContent: 'flex-start', gap: 12 }}>
          <button className="top-circle-btn" onClick={() => setShowAboutAccount(false)} aria-label="Back">
            <ArrowLeft size={18} weight="bold" />
          </button>
          <span style={{ fontSize: 17, fontWeight: 800, color: 'var(--ink-primary)' }}>
            About this account
          </span>
        </header>

        <div className="edit-profile-scroll" style={{ padding: '12px 16px 32px', display: 'flex', flexDirection: 'column', gap: 16 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 12, padding: 16, borderRadius: 20, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}>
            <Avatar initials={profile.initials} color={profile.accentColor} src={profile.avatarUrl} shape={profile.avatarShape} size={52} />
            <div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                <strong style={{ fontSize: 16.5, fontWeight: 800, color: 'var(--ink-primary)' }}>{profile.name}</strong>
                {profile.verified && <VerifiedSeal size={15} variant={sealVariant} />}
              </div>
              <div style={{ fontSize: 13.5, color: 'var(--ink-muted)' }}>@{profile.handle}</div>
            </div>
          </div>

          <div style={{ borderRadius: 20, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', padding: '6px 16px' }}>
            {[
              { icon: <CalendarBlank size={18} />, label: 'Date joined', value: profile.joinedDate || 'Not set' },
              { icon: <MapPin size={18} />, label: 'Account based in', value: profile.location || (profile.campus && profile.campus !== 'ALL' ? profile.campus : 'Not set') },
              { icon: <DeviceMobile size={18} />, label: 'Connected via', value: 'Kruz for Web' },
              { icon: <Clock size={18} />, label: 'Username changes', value: '0 changes · Never renamed' },
              { icon: <GraduationCap size={18} />, label: 'Campus verification', value: [profile.campus && profile.campus !== 'ALL' ? profile.campus : '', profile.department, profile.level].filter(Boolean).join(' · ') || 'Not set' },
            ].map((row, idx) => (
              <div key={row.label} style={{ display: 'flex', alignItems: 'center', gap: 14, padding: '14px 0', borderTop: idx === 0 ? 'none' : '1px solid var(--border-hairline)' }}>
                <span style={{ width: 36, height: 36, borderRadius: '50%', background: 'var(--bg-input)', color: 'var(--ink-secondary)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                  {row.icon}
                </span>
                <div>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)', fontWeight: 500 }}>{row.label}</div>
                  <div style={{ fontSize: 14.5, color: 'var(--ink-primary)', fontWeight: 700 }}>{row.value}</div>
                </div>
              </div>
            ))}
            <button
              type="button"
              onClick={() => { setShowAboutAccount(false); onOpenPremium?.(); }}
              style={{ width: '100%', textAlign: 'left', display: 'flex', alignItems: 'center', gap: 14, padding: '14px 0', borderTop: '1px solid var(--border-hairline)' }}
            >
              <span style={{ width: 36, height: 36, borderRadius: '50%', background: 'var(--bg-input)', color: 'var(--brand)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                <ShieldCheck size={18} weight="fill" />
              </span>
              <div style={{ flex: 1 }}>
                <div style={{ fontSize: 12, color: 'var(--ink-muted)', fontWeight: 500 }}>Subscription & Verification</div>
                <div style={{ fontSize: 14.5, color: 'var(--ink-primary)', fontWeight: 700 }}>{tierLabel}</div>
              </div>
              <CaretRight size={14} weight="bold" color="var(--ink-muted)" />
            </button>
          </div>

          <p style={{ margin: 0, padding: '0 4px', fontSize: 12.5, lineHeight: 1.48, color: 'var(--ink-muted)' }}>
            To help keep Kruz transparent, account details such as join date, region, and app platform are shown based on recent verified campus activity and account settings.
          </p>
        </div>
      </div>
    );
  }

  // Full-Screen X-Style Connections Page (Followers / Following / Verified / Karma)
  if (connectionsTab) {
    const filteredPeople =
      connectionsTab === 'Verified'
        ? connectionsList.filter((u) => u.verified)
        : connectionsList;
    const totalKarma = (profile as any).karma ?? 0;

    return (
      <div className="edit-profile-page">
        <header className="edit-profile-header" style={{ justifyContent: 'flex-start', gap: 12 }}>
          <button className="top-circle-btn" onClick={() => setConnectionsTab(null)} aria-label="Back">
            <ArrowLeft size={18} weight="bold" />
          </button>
          <div>
            <div style={{ fontSize: 16, fontWeight: 800, color: 'var(--ink-primary)' }}>{profile.name}</div>
            <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>@{profile.handle}</div>
          </div>
        </header>

        <div style={{ display: 'flex', gap: 8, padding: '8px 14px 10px', background: 'var(--bg-canvas)', overflowX: 'auto', scrollbarWidth: 'none', flexShrink: 0 }}>
          {(['Followers', 'Following', 'Verified', 'Karma'] as const).map((tLabel) => (
            <button
              key={tLabel}
              type="button"
              className={`profile-pill-tab ${connectionsTab === tLabel ? 'active' : ''}`}
              onClick={() => setConnectionsTab(tLabel)}
            >
              {tLabel}
            </button>
          ))}
        </div>

        <div className="edit-profile-scroll" style={{ padding: '6px 14px 32px', display: 'flex', flexDirection: 'column', gap: 10 }}>
          {connectionsTab === 'Karma' ? (
            <>
              <div style={{ borderRadius: 20, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', padding: 18 }}>
                <div style={{ fontSize: 13, color: 'var(--ink-muted)', fontWeight: 500 }}>Total Karma</div>
                <div style={{ fontSize: 32, fontWeight: 800, letterSpacing: '-0.03em', margin: '4px 0', color: 'var(--ink-primary)' }}>
                  {Number(totalKarma).toLocaleString()}
                </div>
                <div style={{ fontSize: 13, fontWeight: 600, color: 'var(--brand)' }}>{profile.campus}</div>
              </div>
              <div style={{ borderRadius: 20, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', padding: '6px 16px' }}>
                {[
                  { icon: <ChatCircle size={18} />, label: 'Pulse & Squads Posts', value: `${userPosts.length} posts` },
                  { icon: <ArrowUp size={18} weight="bold" />, label: 'Followers', value: `${(followersLive ?? profile.followers).toLocaleString()}` },
                  { icon: <Sparkle size={18} weight="fill" />, label: 'Following', value: `${(followingLive ?? profile.following).toLocaleString()}` },
                ].map((row, idx) => (
                  <div key={row.label} style={{ display: 'flex', alignItems: 'center', gap: 14, padding: '14px 0', borderTop: idx === 0 ? 'none' : '1px solid var(--border-hairline)' }}>
                    <span style={{ width: 36, height: 36, borderRadius: '50%', background: 'var(--bg-input)', color: 'var(--ink-secondary)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
                      {row.icon}
                    </span>
                    <div>
                      <div style={{ fontSize: 12, color: 'var(--ink-muted)', fontWeight: 500 }}>{row.label}</div>
                      <div style={{ fontSize: 14.5, color: 'var(--ink-primary)', fontWeight: 700 }}>{row.value}</div>
                    </div>
                  </div>
                ))}
              </div>
            </>
          ) : connectionsLoading ? (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              {[0, 1, 2, 3, 4, 5].map((i) => <PersonRowSkeleton key={i} />)}
            </div>
          ) : filteredPeople.length === 0 ? (
            <div style={{ padding: 36, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>
              No {connectionsTab.toLowerCase()} yet.
            </div>
          ) : (
            filteredPeople.map((person) => {
              const isFol = followedHandles.includes(person.handle);
              const pIsOrg = Boolean(person.subscriptionTier?.startsWith('org_'));
              const pIsGov = Boolean(person.subscriptionTier === 'gov_school' || person.isGov);
              return (
                <div
                  key={person.handle}
                  onClick={() => {
                    setConnectionsTab(null);
                    onOpenProfile?.(person.handle);
                  }}
                  style={{ display: 'flex', alignItems: 'flex-start', gap: 12, padding: 14, borderRadius: 18, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', cursor: 'pointer' }}
                >
                  <Avatar initials={person.initials} color={person.accentColor} src={person.avatarUrl} shape={pIsOrg ? 'square' : 'circle'} size={44} />
                  <div style={{ flex: 1, minWidth: 0 }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                      <strong style={{ fontSize: 14.5, color: 'var(--ink-primary)' }}>{person.name}</strong>
                      {person.verified && <VerifiedSeal size={13.5} variant={pIsOrg ? 'org' : pIsGov ? 'gov' : 'premium'} />}
                      {person.affiliatedOrg && (
                        <AffiliateBadge orgName={person.affiliatedOrg} avatarUrl={person.affiliatedOrgAvatarUrl} size={13} />
                      )}
                    </div>
                    <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>@{person.handle}</div>
                    {person.bio && (
                      <div style={{ fontSize: 13, color: 'var(--ink-secondary)', marginTop: 3, lineHeight: 1.38 }}>{person.bio}</div>
                    )}
                  </div>
                  {!(isSelf && person.handle.toLowerCase() === profile.handle.toLowerCase()) && (
                    <button
                      type="button"
                      className={isFol ? 'r-chip' : 'btn-primary'}
                      style={{ height: 32, padding: '0 14px', fontSize: 12.5, fontWeight: 700 }}
                      onClick={async (e) => {
                        e.stopPropagation();
                        const prevFol = isFol;
                        setFollowedHandles((prev) => (prevFol ? prev.filter((x) => x !== person.handle) : [...prev, person.handle]));
                        const res = await toggleFollow(person.handle);
                        if (!res) {
                          setFollowedHandles((prev) => (prevFol ? (prev.includes(person.handle) ? prev : [...prev, person.handle]) : prev.filter((x) => x !== person.handle)));
                          onToast('Could not update follow');
                        } else {
                          setFollowState(person.handle, res.following);
    setFollowedHandles((prev) => {
      const k = person.handle.toLowerCase();
      return res.following ? (prev.includes(k) ? prev : [...prev, k]) : prev.filter((x) => x.toLowerCase() !== k);
    });
                          onToast(res.following ? `Following @${person.handle}` : `Unfollowed @${person.handle}`);
                        }
                      }}
                    >
                      {isFol ? 'Following' : (person.followsMe || (isSelf && (connectionsTab === 'Followers' || connectionsTab === 'Verified'))) ? 'Follow back' : 'Follow'}
                    </button>
                  )}
                </div>
              );
            })
          )}
        </div>
      </div>
    );
  }

  if ((isLoading && isSelf && !initialProfile.handle) || (!isSelf && remoteLoading && !liveProfile)) {
    return <ProfilePageSkeleton isOrg={initialProfile.avatarShape === 'square'} />;
  }

  const effectiveModStatus = resolveEffectiveAccountStatus(
    isSelf && ownerModeration ? ownerModeration : profile,
  );
  const restrictedFeaturesList = isSelf && ownerModeration
    ? ownerModeration.restrictedFeatures
    : (profile.restrictedFeatures || []);

  // Visitor View — Suspended Account (X-style normal frame + real banner, matte Kruz style)
  if (!isSelf && effectiveModStatus === 'suspended') {
    const isOrgShape = profile.avatarShape === 'square';
    const outerRadius = isOrgShape ? 'calc(80px * 0.24 + 4px)' : '50%';
    const innerRadius = isOrgShape ? 'calc(80px * 0.24)' : '50%';
    return (
      <div style={{ display: 'flex', flexDirection: 'column', height: '100%', background: 'var(--bg-canvas)' }}>
        <div style={{ position: 'relative', height: 156, width: '100%', background: 'var(--bg-subtle)', flexShrink: 0, overflow: 'hidden' }}>
          {profile.bannerUrl && (
            <>
              <img src={profile.bannerUrl} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }} />
              <div style={{ position: 'absolute', inset: 0, background: 'rgba(0,0,0,0.22)' }} />
            </>
          )}
          <button
            type="button"
            className="profile-overlay-btn"
            style={{ position: 'absolute', top: 12, left: 16, background: 'rgba(0,0,0,0.48)', color: '#FFFFFF' }}
            onClick={onBack}
            aria-label="Back"
          >
            <ArrowLeft size={19} weight="bold" />
          </button>
        </div>
        <div style={{ position: 'relative', height: 52, padding: '0 16px' }}>
          <div
            style={{
              position: 'absolute',
              left: 16,
              top: -40,
              width: 88,
              height: 88,
              borderRadius: outerRadius,
              background: 'var(--bg-canvas)',
              padding: 4,
              boxSizing: 'border-box',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
            }}
          >
            <div
              style={{
                width: 80,
                height: 80,
                borderRadius: innerRadius,
                background: 'var(--bg-card)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                color: 'var(--ink-muted)',
              }}
            >
              <UserCircle size={40} weight="fill" />
            </div>
          </div>
        </div>
        <div style={{ padding: '4px 16px 18px' }}>
          {profile.name && profile.name !== `@${profile.handle}` && (
            <div style={{ fontSize: 20, fontWeight: 800, letterSpacing: '-0.02em', color: 'var(--ink-primary)' }}>{profile.name}</div>
          )}
          <div style={{ fontSize: 13.5, color: 'var(--ink-muted)' }}>@{profile.handle}</div>
        </div>
        <div style={{ padding: '40px 28px', textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 10 }}>
          <h2 style={{ margin: 0, fontSize: 23, fontWeight: 800, letterSpacing: '-0.03em', color: 'var(--ink-primary)' }}>
            Account suspended
          </h2>
          <p style={{ margin: 0, fontSize: 14.5, lineHeight: 1.45, color: 'var(--ink-muted)', maxWidth: 320 }}>
            Kruz suspends accounts that violate the Kruz Rules.
          </p>
          <button
            type="button"
            onClick={() => setShowRulesModal(true)}
            style={{
              marginTop: 10,
              height: 36,
              padding: '0 18px',
              borderRadius: 999,
              background: 'var(--bg-subtle)',
              border: '1px solid var(--border-strong)',
              color: 'var(--ink-primary)',
              fontSize: 13.5,
              fontWeight: 700,
            }}
          >
            Learn more
          </button>
        </div>
        {showRulesModal && <KruzRulesModal onClose={() => setShowRulesModal(false)} />}
      </div>
    );
  }

  // Visitor View — Temporarily Restricted Interstitial Gate (X-style normal frame + real banner)
  if (!isSelf && effectiveModStatus === 'restricted' && !revealedRestricted) {
    const isOrgShape = profile.avatarShape === 'square';
    const outerRadius = isOrgShape ? 'calc(80px * 0.24 + 4px)' : '50%';
    const innerRadius = isOrgShape ? 'calc(80px * 0.24)' : '50%';
    return (
      <div style={{ display: 'flex', flexDirection: 'column', height: '100%', background: 'var(--bg-canvas)' }}>
        <div style={{ position: 'relative', height: 156, width: '100%', background: 'var(--bg-subtle)', flexShrink: 0, overflow: 'hidden' }}>
          {profile.bannerUrl && (
            <>
              <img src={profile.bannerUrl} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }} />
              <div style={{ position: 'absolute', inset: 0, background: 'rgba(0,0,0,0.22)' }} />
            </>
          )}
          <button
            type="button"
            className="profile-overlay-btn"
            style={{ position: 'absolute', top: 12, left: 16, background: 'rgba(0,0,0,0.48)', color: '#FFFFFF' }}
            onClick={onBack}
            aria-label="Back"
          >
            <ArrowLeft size={19} weight="bold" />
          </button>
        </div>
        <div style={{ position: 'relative', height: 52, padding: '0 16px' }}>
          <div
            style={{
              position: 'absolute',
              left: 16,
              top: -40,
              width: 88,
              height: 88,
              borderRadius: outerRadius,
              background: 'var(--bg-canvas)',
              padding: 4,
              boxSizing: 'border-box',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
            }}
          >
            <div
              style={{
                width: 80,
                height: 80,
                borderRadius: innerRadius,
                background: 'var(--bg-card)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                color: 'var(--ink-muted)',
              }}
            >
              <UserCircle size={40} weight="fill" />
            </div>
          </div>
        </div>
        <div style={{ padding: '4px 16px 12px' }}>
          {profile.name && profile.name !== `@${profile.handle}` && (
            <div style={{ fontSize: 20, fontWeight: 800, letterSpacing: '-0.02em', color: 'var(--ink-primary)' }}>{profile.name}</div>
          )}
          <div style={{ fontSize: 13.5, color: 'var(--ink-muted)' }}>@{profile.handle}</div>
        </div>
        <div style={{ padding: '36px 28px', textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 12 }}>
          <div
            style={{
              width: 48,
              height: 48,
              borderRadius: 14,
              background: 'rgba(255, 79, 4, 0.12)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
            }}
          >
            <ShieldWarning size={26} weight="fill" color="#FF4F04" />
          </div>
          <h2 style={{ margin: 0, fontSize: 21, fontWeight: 800, letterSpacing: '-0.025em', color: 'var(--ink-primary)', maxWidth: 340 }}>
            Caution: This account is temporarily restricted
          </h2>
          <p style={{ margin: 0, fontSize: 14, lineHeight: 1.5, color: 'var(--ink-muted)', maxWidth: 340 }}>
            You&apos;re seeing this warning because there has been some unusual activity from this account. Do you still want to view it?
          </p>
          <button
            type="button"
            onClick={() => setRevealedRestricted(true)}
            style={{
              marginTop: 8,
              height: 40,
              padding: '0 22px',
              borderRadius: 999,
              background: 'var(--btn-solid-bg)',
              color: 'var(--btn-solid-ink)',
              fontSize: 14,
              fontWeight: 700,
            }}
          >
            Yes, view profile
          </button>
          <button
            type="button"
            onClick={onBack}
            style={{ fontSize: 13.5, fontWeight: 600, color: 'var(--ink-muted)', padding: '6px 12px' }}
          >
            Go back
          </button>
        </div>
      </div>
    );
  }

  useEffect(() => {
    const el = scrollRef.current;
    if (typeof window === 'undefined') return;
    const onWinScroll = () => {
      if (el && getComputedStyle(el).overflowY !== 'visible') return;
      const st = window.scrollY || 0;
      const delta = st - lastScrollTopRef.current;
      setScrollY(st);
      if (onNavScroll) {
        if (st <= 28) onNavScroll(false);
        else if (delta > 14 && st > 56) onNavScroll(true);
        else if (delta < -10) onNavScroll(false);
      }
      lastScrollTopRef.current = st;
    };
    window.addEventListener('scroll', onWinScroll, { passive: true });
    return () => window.removeEventListener('scroll', onWinScroll);
  }, [onNavScroll]);

  return (
    <KruzPullToRefresh onRefresh={() => onToast('Profile refreshed')}>
    <div
      ref={scrollRef}
      className="profile-scroll-shell"
      onScroll={() => {
        const st = scrollRef.current?.scrollTop ?? 0;
        const delta = st - lastScrollTopRef.current;
        setScrollY(st);
        if (onNavScroll) {
          if (st <= 28) {
            onNavScroll(false);
          } else if (delta > 14 && st > 56) {
            onNavScroll(true);
          } else if (delta < -10) {
            onNavScroll(false);
          }
        }
        lastScrollTopRef.current = st;
      }}
    >
      {/* Sticky X-style collapsing top header (borderless, fades softly beneath pill tabs) */}
      <div
        className="profile-sticky-header"
        style={{
          background: headerAlpha > 0.02 ? `color-mix(in srgb, var(--bg-canvas) ${Math.round(headerAlpha * 100)}%, transparent)` : 'transparent',
        }}
      >
        <button
          className="profile-overlay-btn"
          style={{
            background: headerAlpha > 0.55 ? 'var(--bg-input)' : 'rgba(0,0,0,0.54)',
            color: headerAlpha > 0.55 ? 'var(--ink-primary)' : '#FFFFFF',
          }}
          onClick={onBack}
          aria-label="Back"
        >
          <ArrowLeft size={19} weight="bold" />
        </button>

        <div
          className="profile-sticky-title"
          style={{ opacity: titleAlpha, transform: `translateY(${(1 - titleAlpha) * 14}px)` }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
            <strong style={{ fontSize: 16, fontWeight: 800, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
              {profile.name}
            </strong>
            {profile.verified && (
              <button
                type="button"
                className="verified-badge-btn"
                onClick={() => setShowVerifiedSheet(true)}
                aria-label="About this verified account"
                disabled={titleAlpha < 0.5}
              >
                <VerifiedSeal size={14} variant={isOrg ? 'org' : 'premium'} />
              </button>
            )}
          </div>
          <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{userPosts.length} posts</span>
        </div>

        <button
          className="profile-overlay-btn"
          style={{
            background: headerAlpha > 0.55 ? 'var(--bg-input)' : 'rgba(0,0,0,0.54)',
            color: headerAlpha > 0.55 ? 'var(--ink-primary)' : '#FFFFFF',
          }}
          onClick={() => setShowShareCard(true)}
          aria-label="Share profile"
        >
          <Export size={18} weight="bold" />
        </button>
      </div>

      {/* Parallax cover banner (pulled behind sticky 56px header) */}
      <div style={{ height: 156, width: '100%', marginTop: -56, flexShrink: 0, background: '#151518', overflow: 'hidden', position: 'relative' }}>
        {profile.bannerUrl && (
          <img
            src={profile.bannerUrl}
            alt=""
            style={{ width: '100%', height: '100%', objectFit: 'cover', opacity: 0.94, transform: `translateY(${scrollY * 0.42}px)` }}
          />
        )}
        <div
          style={{
            position: 'absolute',
            inset: 0,
            background: `rgba(0, 0, 0, ${0.14 + collapseProgress * 0.46})`,
            pointerEvents: 'none',
          }}
        />
      </div>

      {/* Decoupled avatar + action buttons (clean 12px gap below banner) */}
      <div style={{ position: 'relative', height: 56, padding: '0 16px', flexShrink: 0 }}>
        <div
          style={{
            position: 'absolute',
            left: 16,
            top: -40,
            zIndex: 2,
            borderRadius: effectiveShape === 'square' ? '24%' : '50%',
            padding: liveSpace ? 3 : 0,
            border: liveSpace ? 'none' : '4px solid var(--bg-canvas)',
            background: liveSpace ? 'linear-gradient(135deg, #FF4F04, #A855F7)' : 'var(--bg-canvas)',
            boxShadow: liveSpace ? '0 0 0 3px var(--bg-canvas), 0 0 22px rgba(255,79,4,0.48)' : 'none',
            transform: `scale(${avatarScale})`,
            transformOrigin: 'left bottom',
            opacity: avatarAlpha,
            cursor: liveSpace ? 'pointer' : 'default',
          }}
          onClick={() => {
            if (!liveSpace) return;
            if (onJoinLiveSpace) onJoinLiveSpace(liveSpace);
            else onToast(`Live in "${liveSpace.title}"`);
          }}
          title={liveSpace ? `Live in ${liveSpace.title}` : undefined}
        >
          <div style={{ borderRadius: effectiveShape === 'square' ? '22%' : '50%', border: liveSpace ? '3px solid var(--bg-canvas)' : 'none', overflow: 'hidden' }}>
            <Avatar
              initials={profile.initials}
              color={profile.accentColor}
              src={profile.avatarUrl}
              shape={effectiveShape}
              size={80}
            />
          </div>
          {liveSpace && (
            <span
              style={{
                position: 'absolute',
                left: '50%',
                bottom: -8,
                transform: 'translateX(-50%)',
                padding: '2px 8px',
                borderRadius: 999,
                background: 'linear-gradient(90deg, #FF4F04, #D946EF)',
                color: '#FFFFFF',
                fontSize: 9.5,
                fontWeight: 900,
                letterSpacing: '0.06em',
                border: '2px solid var(--bg-canvas)',
                whiteSpace: 'nowrap',
              }}
            >
              LIVE
            </span>
          )}
        </div>

        <div style={{ display: 'flex', justifyContent: 'flex-end', alignItems: 'center', gap: 6, paddingTop: 12 }}>
          {isSelf ? (
            <>
              {onOpenMonetization && (
                <button
                  className="r-chip"
                  style={{ height: 34, padding: '0 12px', fontSize: 12.5, fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 5, whiteSpace: 'nowrap' }}
                  onClick={onOpenMonetization}
                >
                  <Coins size={14} weight="fill" color="var(--brand)" /> Earn
                </button>
              )}
              <button
                className="r-chip"
                style={{ height: 34, padding: '0 16px', fontSize: 13, fontWeight: 700, whiteSpace: 'nowrap' }}
                onClick={() => setEditOpen(true)}
              >
                Edit profile
              </button>
            </>
          ) : (
            <>
              <button
                type="button"
                className="top-circle-btn"
                onClick={() => setShowNotifSheet(true)}
                aria-label="Post notifications"
                style={{ width: 34, height: 34, flexShrink: 0, background: postNotifMode !== 'off' ? 'rgba(255,79,4,0.14)' : 'var(--bg-card)', color: postNotifMode !== 'off' ? 'var(--brand)' : 'var(--ink-primary)' }}
              >
                {postNotifMode !== 'off' ? <Bell size={16} weight="fill" /> : <BellSlash size={16} />}
              </button>
              <button
                type="button"
                className="top-circle-btn"
                onClick={() => {
                  if (!isSelf && effectiveModStatus === 'restricted' && restrictedFeaturesList.includes('messaging')) {
                    onToast("This account can't receive messages right now");
                    return;
                  }
                  if (!isSelf && dmAccess === 'restricted') {
                    onToast(friendlyError(dmReasonCode, "This account isn't accepting new messages right now."));
                    return;
                  }
                  onMessageUser();
                }}
                aria-label={dmAccess === 'request' && !isSelf ? 'Send message request' : 'Message'}
                title={dmAccess === 'request' && !isSelf ? 'Send message request' : 'Message'}
                style={{ width: 34, height: 34, flexShrink: 0, opacity: !isSelf && dmAccess === 'restricted' ? 0.5 : 1 }}
              >
                <ChatCircle size={17} />
              </button>
              <button
                className={following ? 'r-chip' : 'btn-primary'}
                style={{ height: 34, padding: '0 15px', fontSize: 13, fontWeight: 700, whiteSpace: 'nowrap', flexShrink: 0 }}
                onClick={async () => {
                  const prev = following;
                  const prevCount = followersLive ?? profile.followers;
                  setFollowing(!prev);
                  setFollowersLive(Math.max(0, prevCount + (prev ? -1 : 1)));
                  const res = await toggleFollow(profile.handle);
                  if (!res) {
                    setFollowing(prev);
                    setFollowersLive(prevCount);
                    onToast('Could not update follow');
                  } else {
                    setFollowing(res.following);
                    setFollowersLive(res.followersCount);
                    onFollowChanged?.(res.following);
                  }
                }}
              >
                {following ? 'Following' : followsMe ? 'Follow back' : 'Follow'}
              </button>
            </>
          )}
        </div>
      </div>

      <div style={{ padding: '2px 16px 12px', flexShrink: 0 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
          <h1 style={{ margin: 0, fontSize: 21, fontWeight: 800, letterSpacing: '-0.025em' }}>
            {profile.name}
          </h1>
          {profile.verified && (
            <button
              type="button"
              className="verified-badge-btn"
              onClick={() => setShowVerifiedSheet(true)}
              aria-label="About this verified account"
            >
              <VerifiedSeal size={17} variant={sealVariant} />
            </button>
          )}
          {profile.verified && profile.affiliatedOrg && (
            <AffiliateBadge
              orgName={profile.affiliatedOrg}
              avatarUrl={profile.affiliatedOrgAvatarUrl}
              size={16}
              onClick={() => setShowVerifiedSheet(true)}
            />
          )}
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
          <span style={{ fontSize: 13.5, color: 'var(--ink-muted)' }}>@{profile.handle}</span>
          {!isSelf && followsMe && (
            <span
              style={{
                fontSize: 11,
                fontWeight: 600,
                color: 'var(--ink-secondary)',
                background: 'var(--bg-subtle)',
                border: '1px solid var(--border-hairline)',
                borderRadius: 6,
                padding: '1px 6px',
                lineHeight: 1.4,
              }}
            >
              Follows you
            </span>
          )}
        </div>

        {isSelf && ownerModeration && effectiveModStatus === 'restricted' && (
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: 10,
              margin: '10px 0 6px',
              padding: '10px 13px',
              borderRadius: 14,
              background: 'var(--bg-subtle)',
              border: '1px solid var(--border-hairline)',
            }}
          >
            <Warning size={18} weight="fill" color="#FF4F04" style={{ flexShrink: 0 }} />
            <div style={{ flex: 1, minWidth: 0, fontSize: 12.5, lineHeight: 1.35, color: 'var(--ink-secondary)' }}>
              <strong style={{ color: 'var(--ink-primary)' }}>Account temporarily restricted.</strong>{' '}
              {ownerModeration.restrictionReason || 'Some features are limited.'}
            </div>
            {onOpenAppeal && (
              <button
                type="button"
                onClick={onOpenAppeal}
                style={{ height: 28, padding: '0 12px', borderRadius: 999, background: 'var(--bg-input)', color: 'var(--ink-primary)', fontSize: 12, fontWeight: 700, flexShrink: 0 }}
              >
                Appeal
              </button>
            )}
          </div>
        )}
        {!isSelf && effectiveModStatus === 'restricted' && (
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: 8,
              margin: '10px 0 6px',
              padding: '8px 12px',
              borderRadius: 12,
              background: 'var(--bg-subtle)',
              fontSize: 12.5,
              color: 'var(--ink-muted)',
            }}
          >
            <Warning size={15} weight="fill" color="#FF4F04" style={{ flexShrink: 0 }} />
            <span>Temporarily restricted account · Some actions may be limited.</span>
          </div>
        )}
        {profile.bio && (
          <p style={{ margin: '10px 0', fontSize: 14.5, lineHeight: 1.44, color: 'var(--ink-primary)' }}>
            <RichText
              text={profile.bio}
              onMentionClick={(h) => (onOpenProfile ? onOpenProfile(h) : onToast(`@${h}`))}
              onHashtagClick={(t) => (onSearchHashtag ? onSearchHashtag(`#${t}`) : onToast(`#${t}`))}
              onCommunityClick={(slug) => (onOpenCommunity ? onOpenCommunity(slug) : onToast(slug))}
            />
          </p>
        )}

        {(() => {
          const locDisplay = (profile.location || '').trim() || (profile.campus && profile.campus !== 'ALL' ? profile.campus : '');
          const deptLevel = [profile.department, profile.level].filter((s) => Boolean(s && s.trim())).join(' · ');
          return (
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 12, fontSize: 12.5, color: 'var(--ink-muted)', marginBottom: 12 }}>
              {locDisplay && (
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                  <MapPin size={14} /> {locDisplay}
                </span>
              )}
              {deptLevel && (
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                  <GraduationCap size={14} /> {deptLevel}
                </span>
              )}
              {profile.website && (
                <button
                  type="button"
                  onClick={() => onOpenUrl?.(profile.website!.startsWith('http') ? profile.website! : `https://${profile.website}`)}
                  style={{ display: 'inline-flex', alignItems: 'center', gap: 4, color: 'var(--brand)', fontSize: 12.5, padding: 0 }}
                >
                  <LinkSimple size={14} /> {profile.website}
                </button>
              )}
              {profile.joinedDate && (
                <button
                  type="button"
                  onClick={() => setShowAboutAccount(true)}
                  style={{ display: 'inline-flex', alignItems: 'center', gap: 4, color: 'var(--ink-muted)', fontSize: 12.5, padding: 0 }}
                >
                  <CalendarBlank size={14} /> Joined {formatProfileDayMonthYear(profile.joinedDate)}
                </button>
              )}
            </div>
          );
        })()}

        <div style={{ display: 'flex', gap: 16, fontSize: 13.5, marginTop: 4 }}>
          <button type="button" onClick={() => setConnectionsTab('Following')} style={{ fontSize: 13.5, color: 'var(--ink-primary)', padding: 0 }}>
            <strong>{(followingLive ?? profile.following).toLocaleString()}</strong> <span style={{ color: 'var(--ink-muted)' }}>Following</span>
          </button>
          <button type="button" onClick={() => setConnectionsTab('Followers')} style={{ fontSize: 13.5, color: 'var(--ink-primary)', padding: 0 }}>
            <strong>{(followersLive ?? profile.followers).toLocaleString()}</strong> <span style={{ color: 'var(--ink-muted)' }}>Followers</span>
          </button>
          <button type="button" onClick={() => setConnectionsTab('Karma')} style={{ fontSize: 13.5, color: 'var(--ink-primary)', padding: 0 }}>
            <strong>{Number(profile.karmaScore ?? 0).toLocaleString()}</strong> <span style={{ color: 'var(--ink-muted)' }}>Karma</span>
          </button>
        </div>

        {onOpenAchievements && achievementsSummary && (isSelf || achievementsSummary.unlockedCount > 0) && (
          <ProfileAchievementsMinimalRow
            summary={achievementsSummary}
            onClick={() => onOpenAchievements(profile.handle)}
          />
        )}

        {liveSpace && (
          <button
            type="button"
            onClick={() => {
              if (onJoinLiveSpace) onJoinLiveSpace(liveSpace);
              else onToast(`Joining "${liveSpace.title}"...`);
            }}
            style={{
              marginTop: 12,
              width: '100%',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: 10,
              padding: '10px 14px',
              borderRadius: 16,
              background: 'linear-gradient(90deg, rgba(255,79,4,0.16), rgba(168,85,247,0.14))',
              border: '1px solid rgba(255,79,4,0.34)',
              color: 'var(--ink-primary)',
              textAlign: 'left',
              cursor: 'pointer',
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
              <span style={{ width: 32, height: 32, borderRadius: '50%', background: 'linear-gradient(135deg,#FF4F04,#A855F7)', color: '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                <Broadcast size={16} weight="fill" />
              </span>
              <div style={{ minWidth: 0 }}>
                <div style={{ fontSize: 12.5, fontWeight: 800, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                  Live in Space · {liveSpace.title}
                </div>
                <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>
                  {liveSpace.role === 'host' ? 'Hosting' : liveSpace.role === 'speaker' ? 'Speaking' : 'Listening'} · {liveSpace.listenersCount} listening
                </div>
              </div>
            </div>
            <span style={{ padding: '5px 12px', borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 11.5, fontWeight: 800, flexShrink: 0 }}>
              Join
            </span>
          </button>
        )}

        {profileHighlights.length > 0 && (
          <div style={{ display: 'flex', gap: 12, overflowX: 'auto', marginTop: 14, paddingBottom: 4 }}>
            {profileHighlights.map((hl) => (
              <button
                key={String(hl.id)}
                type="button"
                onClick={() => onToast(`${String(hl.title || 'Highlight')} · ${Array.isArray(hl.items) ? hl.items.length : 0} stories`)}
                style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 5, flexShrink: 0, background: 'none', border: 'none', padding: 0, cursor: 'pointer' }}
              >
                <span style={{ width: 56, height: 56, borderRadius: '50%', padding: 2.5, background: 'linear-gradient(135deg,#FF4F04,#A855F7)', display: 'inline-flex' }}>
                  <span style={{ width: '100%', height: '100%', borderRadius: '50%', overflow: 'hidden', background: 'var(--bg-card)', border: '2px solid var(--bg-canvas)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', fontSize: 18, fontWeight: 800, color: 'var(--ink-primary)' }}>
                    {hl.cover_url ? (
                      <img src={String(hl.cover_url)} alt={String(hl.title || '')} style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                    ) : (
                      String(hl.title || 'H').slice(0, 1).toUpperCase()
                    )}
                  </span>
                </span>
                <span style={{ fontSize: 11, fontWeight: 600, color: 'var(--ink-secondary)', maxWidth: 64, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                  {String(hl.title || 'Highlight')}
                </span>
              </button>
            ))}
          </div>
        )}

        {!isSelf && ((creatorMon?.tips_enabled && onOpenTip) || (creatorMon?.subscription_plan?.enabled && onOpenSubscribe)) && (
          <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 8, marginTop: 12 }}>
            {creatorMon?.tips_enabled && onOpenTip && (
              <button
                type="button"
                onClick={() => onOpenTip(profile)}
                style={{
                  height: 33,
                  padding: '0 15px',
                  fontSize: 12.5,
                  fontWeight: 700,
                  borderRadius: 999,
                  border: 'none',
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 6,
                  whiteSpace: 'nowrap',
                  background: 'var(--brand)',
                  color: '#FFFFFF',
                  cursor: 'pointer',
                }}
              >
                <Coins size={15} weight="fill" color="#FFFFFF" />
                Tip
              </button>
            )}
            {creatorMon?.subscription_plan?.enabled && onOpenSubscribe && (
              <button
                type="button"
                onClick={() => onOpenSubscribe(profile, creatorMon.subscription_plan!)}
                style={{
                  height: 33,
                  padding: '0 14px',
                  fontSize: 12.5,
                  fontWeight: 700,
                  borderRadius: 999,
                  border: 'none',
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 5,
                  whiteSpace: 'nowrap',
                  background: creatorMon.is_subscribed ? 'rgba(16, 185, 129, 0.14)' : 'var(--bg-card)',
                  color: creatorMon.is_subscribed ? 'var(--emerald)' : 'var(--ink-primary)',
                  cursor: 'pointer',
                }}
              >
                <Crown size={14} weight="fill" color={creatorMon.is_subscribed ? 'var(--emerald)' : 'var(--brand)'} />
                {creatorMon.is_subscribed
                  ? 'Subscribed'
                  : `Subscribe · ₦${(creatorMon.subscription_plan.monthly_price_kobo / 100).toLocaleString()}/mo`}
              </button>
            )}
          </div>
        )}
      </div>

      {/* Sticky Kruz rounded pill tabs with soft borderless top edge fade */}
      {(() => {
        const orgAffiliates = isOrg
          ? Array.from(
              new Map(
                [
                  ...liveOrgAffiliates,
                  ...posts
                    .filter((p) => {
                      const aff = (p.author.affiliatedOrg || '').trim().toLowerCase();
                      return aff && (aff === profile.name.toLowerCase() || aff === profile.handle.toLowerCase());
                    })
                    .map((p) => p.author),
                ].map((u) => [u.handle.toLowerCase(), u]),
              ).values(),
            )
          : [];
        const profileTabs = [
          'posts',
          ...(orgAffiliates.length > 0 ? ['affiliates'] : []),
          'squads',
          'reels',
          'reposts',
          'replies',
          ...(isSelf ? ['likes'] : []),
          'kz',
        ] as const;
        return (
          <>
            <div ref={tabsSentinelRef} style={{ height: 1, width: '100%', pointerEvents: 'none' }} aria-hidden="true" />
            <div ref={tabsRef} className={`profile-pill-tabs ${tabsPinned ? 'faded' : ''}`}>
              {profileTabs.map((t) => (
                <button
                  key={t}
                  type="button"
                  className={`profile-pill-tab ${tab === t ? 'active' : ''}`}
                  style={{ flex: '0 0 auto', padding: '0 15px' }}
                  onClick={() => setTab(t as typeof tab)}
                >
                  {t === 'kz' ? 'KZ' : t.charAt(0).toUpperCase() + t.slice(1)}
                </button>
              ))}
            </div>
            {tab === 'affiliates' && orgAffiliates.length > 0 && (
              <div style={{ padding: '6px 14px 88px', display: 'flex', flexDirection: 'column', gap: 10 }}>
                {orgAffiliates.map((aff) => (
                  <div key={aff.handle} className="k-card" style={{ display: 'flex', alignItems: 'center', gap: 12, cursor: 'pointer' }} onClick={() => onOpenProfile?.(aff.handle)}>
                    <Avatar initials={aff.initials} color={aff.accentColor} src={aff.avatarUrl} shape={aff.avatarShape} size={42} />
                    <div>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                        <strong style={{ fontSize: 14.5, color: 'var(--ink-primary)' }}>{aff.name}</strong>
                        {aff.verified && <VerifiedSeal size={13.5} />}
                        {aff.affiliatedOrg && <AffiliateBadge orgName={aff.affiliatedOrg} avatarUrl={aff.affiliatedOrgAvatarUrl} size={14} />}
                      </div>
                      <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>@{aff.handle}</div>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </>
        );
      })()}

      <div style={{ flex: 1, paddingTop: 6, paddingBottom: 88 }}>
        {tab === 'posts' && (
          userPosts.length === 0 ? (
            <div style={{ padding: 36, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>No posts yet.</div>
          ) : (
            userPosts
              .slice()
              .sort((a, b) => (a.id === pinnedPostId ? -1 : b.id === pinnedPostId ? 1 : 0))
              .map((post) => (
                <PulsePostCard
                  key={post.id}
                  post={post}
                  allPosts={posts}
                  currentUserHandle={isSelf ? profile.handle : ''}
                  isPinned={post.id === pinnedPostId}
                  onOpenPost={onOpenPost}
                  onOpenPostAnalytics={onOpenPostAnalytics}
                  onOpenQuotedPost={onOpenQuotedPost}
                  onOpenProfile={(u) => onOpenProfile?.(u.handle)}
                  onSearchHashtag={onSearchHashtag}
                  onOpenCommunity={onOpenCommunity}
                  onOpenUrl={onOpenUrl}
                  onToggleLike={onToggleLike}
                  onOpenRepostMenu={onOpenRepostMenu}
                  onToggleBookmark={onToggleBookmark}
                  onOpenPostMarket={onOpenPostMarket}
                  onOpenShareSheet={onOpenShareSheet}
                  onVotePoll={onVotePoll}
                  onPlaySpaceReplay={onPlaySpaceReplay}
                  onTogglePinPost={isSelf ? onTogglePinPost : undefined}
                  onDeletePost={isSelf ? onDeletePost : undefined}
                  onEditPost={isSelf ? onEditPost : undefined}
                  onOpenEditHistory={onOpenEditHistory ? (p) => onOpenEditHistory('post', p.id, 'Post edit history') : undefined}
                  onOpenMedia={onOpenMedia}
                  onToast={onToast}
                />
              ))
          )
        )}

        {tab === 'squads' && (() => {
          const userSquads = squads.filter((s) => s.author.toLowerCase() === profile.handle.toLowerCase());
          return userSquads.length === 0 ? (
            <div style={{ padding: 36, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>No Squad posts yet.</div>
          ) : (
            userSquads.map((sq) => (
              <SquadPostCard
                key={sq.id}
                post={sq}
                allSquads={squads}
                communities={communities}
                currentUserHandle={isSelf ? profile.handle : ''}
                onOpenPost={onOpenSquad}
                onOpenPostAnalytics={onOpenPostAnalytics}
                onOpenCommunity={onOpenCommunity}
                onOpenProfile={onOpenProfile}
                onSearchHashtag={onSearchHashtag}
                onOpenUrl={onOpenUrl}
                onVote={onVoteSquad}
                onToggleJoin={onToggleJoinSquad}
                onToggleBookmark={onToggleBookmarkSquad}
                onDeletePost={isSelf ? onDeleteSquad : undefined}
                onEditPost={isSelf ? onEditSquad : undefined}
                onOpenEditHistory={onOpenEditHistory ? (s) => onOpenEditHistory('post', s.id, 'Squad post edit history') : undefined}
                onOpenRepostMenu={onOpenSquadRepostMenu}
                onOpenPostMarket={onOpenSquadMarket}
                onOpenShareSheet={onOpenSquadShareSheet}
                onUncrosspost={onUncrosspostSquad}
                onOpenMedia={onOpenMedia}
                onToast={onToast}
              />
            ))
          );
        })()}

        {tab === 'reels' && (() => {
          const userReels = reels.filter((r) => r.creator.handle.toLowerCase() === profile.handle.toLowerCase());
          return userReels.length === 0 ? (
            <div style={{ padding: 36, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>No Reels yet.</div>
          ) : (
            <div className="desktop-media-grid" style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10, padding: '4px 14px' }}>
              {userReels.map((rl) => {
                const cover = rl.thumbnailUrl || rl.videoPosterUrl || rl.videoUrl || '';
                const isVid = Boolean(cover && /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(cover));
                return (
                  <button
                    key={rl.id}
                    type="button"
                    onClick={() => (onOpenReel ? onOpenReel(rl.id) : onOpenReels?.())}
                    style={{ position: 'relative', aspectRatio: '9 / 13', borderRadius: 16, overflow: 'hidden', border: '1px solid var(--border-hairline)', background: '#141418', padding: 0, textAlign: 'left', cursor: 'pointer' }}
                  >
                    {cover ? (
                      isVid ? (
                        <video src={`${cover}#t=0.5`} muted playsInline preload="metadata" style={{ width: '100%', height: '100%', objectFit: 'cover', pointerEvents: 'none' }} />
                      ) : (
                        <img src={cover} alt={rl.caption} style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                      )
                    ) : null}
                    <div style={{ position: 'absolute', left: 0, right: 0, bottom: 0, height: 84, background: 'linear-gradient(0deg, rgba(0,0,0,0.85), transparent)' }} />
                    <div style={{ position: 'absolute', left: 9, right: 9, bottom: 9, color: '#fff', display: 'flex', alignItems: 'flex-end', justifyContent: 'space-between', gap: 6 }}>
                      <div style={{ minWidth: 0, flex: 1 }}>
                        <div style={{ fontSize: 12, fontWeight: 700, lineHeight: 1.3, display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>{(rl.caption || 'Reel').slice(0, 44)}</div>
                        <span
                          role={isSelf && onOpenPostAnalytics ? 'button' : undefined}
                          tabIndex={isSelf && onOpenPostAnalytics ? 0 : undefined}
                          onClick={isSelf && onOpenPostAnalytics ? (e) => { e.stopPropagation(); onOpenPostAnalytics(rl.id); } : undefined}
                          onKeyDown={isSelf && onOpenPostAnalytics ? (e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); e.stopPropagation(); onOpenPostAnalytics(rl.id); } } : undefined}
                          style={{ fontSize: 10.5, opacity: 0.9, fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 3, cursor: isSelf && onOpenPostAnalytics ? 'pointer' : 'inherit' }}
                        >
                          ▶ {(() => { const v = Math.max(0, Number(rl.views || 0)); return v >= 1_000_000 ? `${(v / 1_000_000).toFixed(1)}M` : v >= 1_000 ? `${(v / 1_000).toFixed(1)}K` : String(v); })()}
                        </span>
                      </div>
                      {rl.timeAgo && (
                        <span style={{ fontSize: 10, fontWeight: 600, color: 'rgba(255,255,255,0.9)', background: 'rgba(0,0,0,0.6)', padding: '2px 5px', borderRadius: 6, flexShrink: 0 }}>
                          {rl.timeAgo}
                        </span>
                      )}
                    </div>
                  </button>
                );
              })}
            </div>
          );
        })()}

        {tab === 'reposts' && (() => {
          const repostEntries: Array<{ post: PulsePost; banner?: string }> = [];
          const seen = new Set<string>();
          if (isSelf) {
            for (const p of posts) {
              if (p.reposted && !seen.has(p.id)) {
                seen.add(p.id);
                repostEntries.push({ post: p, banner: 'You reposted' });
              }
            }
          }
          for (const p of userPosts) {
            if (p.quotedPost && !seen.has(p.id)) {
              seen.add(p.id);
              repostEntries.push({ post: p });
            }
          }
          const mergedRepostedReels: ProfileRepostedReelRow[] = [];
          const seenReelIds = new Set<string>();
          for (const rr of profileRepostedReels) {
            const rid = rr.reel.id;
            if (!rid || seenReelIds.has(rid)) continue;
            if (isSelf && !Object.prototype.hasOwnProperty.call(repostedReelNotes, rid) && Object.keys(repostedReelNotes).length > 0 && reels.some((r) => r.id === rid)) {
              continue;
            }
            seenReelIds.add(rid);
            const liveNote = isSelf && Object.prototype.hasOwnProperty.call(repostedReelNotes, rid)
              ? repostedReelNotes[rid]
              : rr.repostNote;
            mergedRepostedReels.push({ ...rr, repostNote: liveNote ?? '' });
          }
          if (isSelf) {
            for (const rl of reels) {
              if (Object.prototype.hasOwnProperty.call(repostedReelNotes, rl.id) && !seenReelIds.has(rl.id)) {
                seenReelIds.add(rl.id);
                mergedRepostedReels.unshift({
                  reel: rl,
                  repostNote: repostedReelNotes[rl.id] ?? '',
                  repostedAt: '',
                });
              }
            }
          }
          return repostEntries.length === 0 && profileRepostedComments.length === 0 && mergedRepostedReels.length === 0 ? (
            <div style={{ padding: 36, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>Reposts and quote posts appear here.</div>
          ) : (
            <>
              {mergedRepostedReels.length > 0 && (
                <div style={{ padding: '8px 14px 12px', borderBottom: '1px solid var(--border-hairline)' }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6, marginBottom: 8, fontSize: 12.5, fontWeight: 700, color: 'var(--ink-secondary)' }}>
                    <Repeat size={14} weight="bold" color="#F5B82E" />
                    <span>Reposted reels</span>
                  </div>
                  <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, minmax(0, 1fr))', gap: 8 }}>
                    {mergedRepostedReels.map((rr) => {
                      const rl = rr.reel;
                      const cover = rl.thumbnailUrl || rl.videoPosterUrl || rl.videoUrl || '';
                      const isVid = Boolean(cover && /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(cover));
                      const views = Math.max(0, Number(rl.views || 0));
                      const viewsLabel = views >= 1_000_000 ? `${(views / 1_000_000).toFixed(1)}M` : views >= 1_000 ? `${(views / 1_000).toFixed(1)}K` : String(views);
                      return (
                        <button
                          key={`rr-${rl.id}`}
                          type="button"
                          onClick={() => (onOpenReel ? onOpenReel(rl.id) : onOpenReels?.())}
                          style={{
                            position: 'relative',
                            aspectRatio: '9 / 16',
                            borderRadius: 12,
                            overflow: 'hidden',
                            border: '1px solid var(--border-hairline)',
                            background: '#141418',
                            padding: 0,
                            textAlign: 'left',
                            cursor: 'pointer',
                          }}
                        >
                          {cover ? (
                            isVid ? (
                              <video src={`${cover}#t=0.5`} muted playsInline preload="metadata" style={{ width: '100%', height: '100%', objectFit: 'cover', pointerEvents: 'none' }} />
                            ) : (
                              <img src={cover} alt={rl.caption || 'Reposted reel'} style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                            )
                          ) : null}
                          <div style={{ position: 'absolute', inset: 0, background: 'linear-gradient(180deg, rgba(0,0,0,0.28) 0%, transparent 35%, rgba(0,0,0,0.82) 100%)', pointerEvents: 'none' }} />
                          <div
                            style={{
                              position: 'absolute',
                              top: 6,
                              left: 6,
                              display: 'inline-flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                              width: 20,
                              height: 20,
                              borderRadius: 999,
                              background: '#F5B82E',
                              color: '#0C0C0E',
                            }}
                          >
                            <Repeat size={11} weight="bold" />
                          </div>
                          <div style={{ position: 'absolute', left: 6, right: 6, bottom: 6, color: '#FFFFFF', display: 'flex', flexDirection: 'column', gap: 3 }}>
                            {rr.repostNote ? (
                              <div
                                style={{
                                  fontSize: 10,
                                  lineHeight: 1.25,
                                  fontWeight: 600,
                                  background: 'rgba(18,18,22,0.8)',
                                  padding: '2px 5px',
                                  borderRadius: 6,
                                  display: '-webkit-box',
                                  WebkitLineClamp: 2,
                                  WebkitBoxOrient: 'vertical',
                                  overflow: 'hidden',
                                }}
                              >
                                {rr.repostNote}
                              </div>
                            ) : null}
                            <div style={{ display: 'inline-flex', alignItems: 'center', gap: 3, fontSize: 10.5, fontWeight: 700 }}>
                              <Play size={10} weight="fill" />
                              <span>{viewsLabel}</span>
                            </div>
                          </div>
                        </button>
                      );
                    })}
                  </div>
                </div>
              )}
              {profileRepostedComments.map((rc) => (
                <RepostedCommentCard
                  key={`prc-${rc.repostKey}`}
                  item={rc}
                  isSelfReposter={isSelf}
                  onOpenTarget={(item) =>
                    onOpenCommentTarget
                      ? onOpenCommentTarget(item.parentPostId, item.id, item.parentPostKind, item.parentCommunitySlug)
                      : onOpenPost?.(item.parentPostId)
                  }
                  onOpenProfile={onOpenProfile}
                />
              ))}
              {repostEntries.map(({ post: rp, banner }) => (
              <PulsePostCard
                key={rp.id}
                post={rp}
                allPosts={posts}
                currentUserHandle={isSelf ? profile.handle : ''}
                repostBannerText={banner}
                onOpenPost={onOpenPost}
                onOpenPostAnalytics={onOpenPostAnalytics}
                onOpenQuotedPost={onOpenQuotedPost}
                onOpenProfile={(u) => onOpenProfile?.(u.handle)}
                onSearchHashtag={onSearchHashtag}
                onOpenCommunity={onOpenCommunity}
                onOpenUrl={onOpenUrl}
                onToggleLike={onToggleLike}
                onOpenRepostMenu={onOpenRepostMenu}
                onToggleBookmark={onToggleBookmark}
                onOpenPostMarket={onOpenPostMarket}
                onOpenShareSheet={onOpenShareSheet}
                onVotePoll={onVotePoll}
                onPlaySpaceReplay={onPlaySpaceReplay}
                onTogglePinPost={isSelf ? onTogglePinPost : undefined}
                onDeletePost={isSelf ? onDeletePost : undefined}
                onEditPost={isSelf ? onEditPost : undefined}
                onOpenEditHistory={onOpenEditHistory ? (p) => onOpenEditHistory('post', p.id, 'Post edit history') : undefined}
                onOpenMedia={onOpenMedia}
                onToast={onToast}
              />
              ))}
            </>
          );
        })()}

        {tab === 'likes' && isSelf && (() => {
          const liked = posts.filter((p) => p.liked);
          return (
            <>
              <div style={{ padding: '4px 16px 8px', fontSize: 12, color: 'var(--ink-muted)' }}>
                Only you can see posts you&apos;ve liked
              </div>
              {liked.length === 0 ? (
                <div style={{ padding: 36, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>No liked posts yet.</div>
              ) : (
                liked.map((lp) => (
                  <PulsePostCard
                    key={lp.id}
                    post={lp}
                    allPosts={posts}
                    currentUserHandle={profile.handle}
                    onOpenPost={onOpenPost}
                    onOpenQuotedPost={onOpenQuotedPost}
                    onOpenProfile={(u) => onOpenProfile?.(u.handle)}
                    onSearchHashtag={onSearchHashtag}
                    onOpenCommunity={onOpenCommunity}
                    onOpenUrl={onOpenUrl}
                    onToggleLike={onToggleLike}
                    onOpenRepostMenu={onOpenRepostMenu}
                    onToggleBookmark={onToggleBookmark}
                    onOpenPostMarket={onOpenPostMarket}
                    onOpenShareSheet={onOpenShareSheet}
                    onVotePoll={onVotePoll}
                    onPlaySpaceReplay={onPlaySpaceReplay}
                    onTogglePinPost={onTogglePinPost}
                    onDeletePost={onDeletePost}
                    onEditPost={onEditPost}
                    onOpenEditHistory={onOpenEditHistory ? (p) => onOpenEditHistory('post', p.id, 'Post edit history') : undefined}
                    onOpenMedia={onOpenMedia}
                    onToast={onToast}
                  />
                ))
              )}
            </>
          );
        })()}

        {tab === 'replies' && (() => {
          const fallbackItems: ProfileReplyThread[] = posts.flatMap((post) =>
            post.replies
              .filter((r) => r.author.handle.toLowerCase() === profile.handle.toLowerCase())
              .map((reply) => ({
                reply_id: reply.id,
                post_id: post.id,
                parent_comment_id: null,
                created_at: reply.timeAgo,
                body: reply.body,
                media_url: null,
                likes_count: reply.likes ?? 0,
                reposts_count: reply.reposts ?? 0,
                bookmarks_count: reply.bookmarks ?? 0,
                quotes_count: reply.quotes ?? 0,
                author: {
                  handle: reply.author.handle,
                  display_name: reply.author.name,
                  avatar_url: reply.author.avatarUrl ?? null,
                  avatar_shape: reply.author.avatarShape,
                  account_tier: reply.author.verified ? (reply.author.isGov ? 'gov_school' : reply.author.avatarShape === 'square' ? 'org_starter' : 'premium') : 'free',
                },
                parent_post: {
                  id: post.id,
                  kind: 'pulse' as const,
                  community_slug: null,
                  title: null,
                  body: post.body,
                  media_json: post.imageUrl ? [{ url: post.imageUrl, type: 'image' }] : [],
                  created_at: post.timeAgo,
                  deleted: false,
                  author: {
                    handle: post.author.handle,
                    display_name: post.author.name,
                    avatar_url: post.author.avatarUrl ?? null,
                    avatar_shape: post.author.avatarShape,
                    account_tier: post.author.verified ? (post.author.isGov ? 'gov_school' : post.author.avatarShape === 'square' ? 'org_starter' : 'premium') : 'free',
                  },
                },
                parent_comment: null,
              })),
          );
          const list = remoteReplies !== null ? remoteReplies : fallbackItems;
          const isTierVerified = (tier?: string | null) => Boolean(tier && tier !== 'free');
          const isTierOrg = (tier?: string | null) => Boolean(tier && tier.startsWith('org_'));
          const isTierGov = (tier?: string | null) => tier === 'gov_school';
          const fmtShortTime = (raw?: string | null) => {
            if (!raw) return '';
            const d = new Date(raw);
            if (Number.isNaN(d.getTime())) return raw;
            const diffMin = Math.floor((Date.now() - d.getTime()) / 60000);
            if (diffMin < 1) return 'now';
            if (diffMin < 60) return `${diffMin}m`;
            if (diffMin < 1440) return `${Math.floor(diffMin / 60)}h`;
            if (diffMin < 10080) return `${Math.floor(diffMin / 1440)}d`;
            return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric' });
          };
          if (repliesLoading && remoteReplies === null && fallbackItems.length === 0) {
            return (
              <div style={{ padding: 32, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 13.5 }}>
                Loading replies…
              </div>
            );
          }
          if (list.length === 0) {
            return (
              <div style={{ padding: 32, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>
                Replies appear here as you join threads.
              </div>
            );
          }
          return list.map((item) => {
            const pp = item.parent_post;
            const pAuth = pp.author;
            const rAuth = item.author;
            const targetKind: 'pulse' | 'squad' | 'reel' =
              pp.kind === 'squad' || pp.kind === 'reel' ? pp.kind : 'pulse';
            const parentMediaUrl = pp.media_json?.[0]?.thumbnail_url || pp.media_json?.[0]?.url || null;
            const openParent = () => {
              if (!pp.id || pp.deleted) return;
              if (targetKind === 'squad') onOpenSquad?.(pp.id);
              else if (targetKind === 'reel') onOpenReel ? onOpenReel(pp.id) : onOpenReels?.();
              else onOpenPost?.(pp.id);
            };
            const openReply = () => {
              if (!pp.id) return;
              if (onOpenCommentTarget) {
                onOpenCommentTarget(pp.id, item.reply_id, targetKind, pp.community_slug ?? undefined);
              } else {
                openParent();
              }
            };
            return (
              <div
                key={item.reply_id}
                style={{
                  padding: '12px 16px',
                  borderBottom: '1px solid var(--border-hairline)',
                  display: 'flex',
                  flexDirection: 'column',
                }}
              >
                {/* Parent post row */}
                <div
                  role="button"
                  tabIndex={0}
                  onClick={openParent}
                  onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); openParent(); } }}
                  style={{ display: 'flex', gap: 11, cursor: pp.deleted ? 'default' : 'pointer' }}
                >
                  <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', width: 38, flexShrink: 0 }}>
                    {pp.deleted ? (
                      <div style={{ width: 38, height: 38, borderRadius: '50%', background: 'var(--bg-card)', border: '1px solid var(--border-hairline)', display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--ink-muted)', fontSize: 13 }}>
                        —
                      </div>
                    ) : (
                      <Avatar
                        initials={(pAuth?.display_name || pAuth?.handle || 'K').slice(0, 2).toUpperCase()}
                        color="#2C2C32"
                        src={pAuth?.avatar_url || undefined}
                        shape={isTierOrg(pAuth?.account_tier) ? 'square' : 'circle'}
                        size={38}
                      />
                    )}
                    <div style={{ width: 2, flex: 1, minHeight: 16, background: 'var(--border-strong)', margin: '4px 0', borderRadius: 2 }} />
                  </div>
                  <div style={{ flex: 1, minWidth: 0, paddingBottom: 12 }}>
                    {pp.deleted ? (
                      <div style={{ fontSize: 13.5, color: 'var(--ink-muted)', fontStyle: 'italic', padding: '8px 12px', borderRadius: 12, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}>
                        This post is unavailable.
                      </div>
                    ) : (
                      <>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 4, flexWrap: 'wrap', fontSize: 13.5 }}>
                          <strong style={{ color: 'var(--ink-primary)', fontWeight: 700 }}>
                            {pAuth?.display_name || pAuth?.handle || 'Kruz User'}
                          </strong>
                          {isTierVerified(pAuth?.account_tier) && (
                            <VerifiedSeal size={13} variant={isTierOrg(pAuth?.account_tier) ? 'org' : isTierGov(pAuth?.account_tier) ? 'gov' : 'premium'} />
                          )}
                          <span style={{ color: 'var(--ink-muted)', fontSize: 12.5 }}>
                            @{pAuth?.handle || 'kruz'} · {fmtShortTime(pp.created_at)}
                          </span>
                          {pp.community_slug && (
                            <span style={{ fontSize: 11, fontWeight: 700, color: 'var(--brand)', background: 'rgba(255,79,4,0.12)', padding: '1px 7px', borderRadius: 99 }}>
                              {pp.community_slug}
                            </span>
                          )}
                        </div>
                        {pp.title && (
                          <div style={{ fontSize: 14, fontWeight: 700, color: 'var(--ink-primary)', marginTop: 2 }}>
                            {pp.title}
                          </div>
                        )}
                        {pp.body && (
                          <div style={{ fontSize: 14, color: 'var(--ink-secondary)', marginTop: 2, lineHeight: 1.4, display: '-webkit-box', WebkitLineClamp: 3, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>
                            {pp.body}
                          </div>
                        )}
                        {parentMediaUrl && (
                          <img
                            src={parentMediaUrl}
                            alt=""
                            style={{ marginTop: 7, maxHeight: 160, borderRadius: 12, objectFit: 'cover', border: '1px solid var(--border-hairline)', maxWidth: '100%' }}
                          />
                        )}
                      </>
                    )}
                  </div>
                </div>

                {/* X-style dotted thread gap indicator when replies sit between parent post and parent comment */}
                {(item.hidden_replies_count ?? 0) > 0 && (
                  <button
                    type="button"
                    onClick={openReply}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: 11,
                      padding: '2px 0 8px',
                      background: 'transparent',
                      border: 'none',
                      cursor: 'pointer',
                      textAlign: 'left',
                    }}
                  >
                    <div
                      style={{
                        width: 38,
                        flexShrink: 0,
                        display: 'flex',
                        flexDirection: 'column',
                        alignItems: 'center',
                        justifyContent: 'center',
                        gap: 4,
                      }}
                      aria-hidden="true"
                    >
                      <span style={{ width: 3.5, height: 3.5, borderRadius: '50%', background: 'var(--border-strong)' }} />
                      <span style={{ width: 3.5, height: 3.5, borderRadius: '50%', background: 'var(--border-strong)' }} />
                      <span style={{ width: 3.5, height: 3.5, borderRadius: '50%', background: 'var(--border-strong)' }} />
                    </div>
                    <div style={{ display: 'inline-flex', alignItems: 'center', gap: 7, minWidth: 0 }}>
                      {Array.isArray(item.hidden_reply_authors) && item.hidden_reply_authors.length > 0 && (
                        <div style={{ display: 'inline-flex', alignItems: 'center' }}>
                          {item.hidden_reply_authors.slice(0, 3).map((ha, hi) => (
                            <span
                              key={ha.id || ha.handle || hi}
                              style={{
                                marginLeft: hi === 0 ? 0 : -6,
                                borderRadius: isTierOrg(ha.account_tier) ? 5 : '50%',
                                border: '1.5px solid var(--bg-canvas)',
                                display: 'inline-flex',
                              }}
                            >
                              <Avatar
                                initials={(ha.display_name || ha.handle || 'U').slice(0, 2).toUpperCase()}
                                color="#3B3B44"
                                src={ha.avatar_url || undefined}
                                shape={isTierOrg(ha.account_tier) ? 'square' : 'circle'}
                                size={18}
                              />
                            </span>
                          ))}
                        </div>
                      )}
                      <span style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--brand)' }}>
                        {item.hidden_replies_count === 1
                          ? '1 more reply'
                          : `${item.hidden_replies_count} more replies`}
                      </span>
                      <CaretRight size={12} weight="bold" color="var(--brand)" />
                    </div>
                  </button>
                )}

                {/* Optional intermediate parent comment (including deleted placeholder) */}
                {item.parent_comment && (item.parent_comment.deleted || item.parent_comment.body) && (
                  <div style={{ display: 'flex', gap: 11 }}>
                    <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', width: 38, flexShrink: 0 }}>
                      {item.parent_comment.deleted ? (
                        <div style={{ width: 30, height: 30, borderRadius: '50%', background: 'var(--bg-card)', border: '1px solid var(--border-hairline)', display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--ink-muted)', fontSize: 12 }}>
                          —
                        </div>
                      ) : (
                        <Avatar
                          initials={(item.parent_comment.author?.display_name || item.parent_comment.author?.handle || 'U').slice(0, 2).toUpperCase()}
                          color="#3B3B44"
                          src={item.parent_comment.author?.avatar_url || undefined}
                          shape={isTierOrg(item.parent_comment.author?.account_tier) ? 'square' : 'circle'}
                          size={30}
                        />
                      )}
                      <div style={{ width: 2, flex: 1, minHeight: 14, background: 'var(--border-strong)', margin: '4px 0', borderRadius: 2 }} />
                    </div>
                    <div style={{ flex: 1, minWidth: 0, paddingBottom: 10 }}>
                      {item.parent_comment.deleted ? (
                        <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', fontStyle: 'italic' }}>
                          This reply was deleted.
                        </div>
                      ) : (
                        <>
                          <div style={{ display: 'flex', alignItems: 'center', gap: 4, fontSize: 13 }}>
                            <strong style={{ color: 'var(--ink-primary)' }}>
                              {item.parent_comment.author?.display_name || item.parent_comment.author?.handle || 'User'}
                            </strong>
                            {isTierVerified(item.parent_comment.author?.account_tier) && <VerifiedSeal size={12} />}
                            <span style={{ color: 'var(--ink-muted)', fontSize: 12 }}>@{item.parent_comment.author?.handle || 'user'}</span>
                          </div>
                          {item.parent_comment_reply_to_handle && (
                            <div style={{ fontSize: 11.5, color: 'var(--ink-muted)', marginTop: 1 }}>
                              Replying to <span style={{ color: 'var(--brand)', fontWeight: 600 }}>@{item.parent_comment_reply_to_handle}</span>
                            </div>
                          )}
                          <div style={{ fontSize: 13.5, color: 'var(--ink-secondary)', marginTop: 2, lineHeight: 1.38 }}>
                            {item.parent_comment.body}
                          </div>
                        </>
                      )}
                    </div>
                  </div>
                )}

                {/* User's reply row */}
                <div
                  role="button"
                  tabIndex={0}
                  onClick={openReply}
                  onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); openReply(); } }}
                  style={{ display: 'flex', gap: 11, cursor: 'pointer' }}
                >
                  <div style={{ width: 38, flexShrink: 0 }}>
                    <Avatar
                      initials={(rAuth.display_name || rAuth.handle || 'U').slice(0, 2).toUpperCase()}
                      color={profile.accentColor || '#FF4F04'}
                      src={rAuth.avatar_url || undefined}
                      shape={isTierOrg(rAuth.account_tier) ? 'square' : 'circle'}
                      size={38}
                    />
                  </div>
                  <div style={{ flex: 1, minWidth: 0 }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 4, flexWrap: 'wrap', fontSize: 13.5 }}>
                      <strong style={{ color: 'var(--ink-primary)', fontWeight: 700 }}>{rAuth.display_name || rAuth.handle}</strong>
                      {isTierVerified(rAuth.account_tier) && (
                        <VerifiedSeal size={13} variant={isTierOrg(rAuth.account_tier) ? 'org' : isTierGov(rAuth.account_tier) ? 'gov' : 'premium'} />
                      )}
                      <span style={{ color: 'var(--ink-muted)', fontSize: 12.5 }}>
                        @{rAuth.handle} · {fmtShortTime(item.created_at)}
                      </span>
                    </div>
                    {!pp.deleted && (item.parent_comment?.author?.handle || pAuth?.handle) && (
                      <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 1 }}>
                        Replying to <span style={{ color: 'var(--brand)' }}>@{item.parent_comment?.author?.handle || pAuth?.handle}</span>
                      </div>
                    )}
                    <div style={{ fontSize: 14.5, color: 'var(--ink-primary)', marginTop: 3, lineHeight: 1.42 }}>
                      {item.body}
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 18, marginTop: 8, fontSize: 12, color: 'var(--ink-muted)' }}>
                      <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                        <RepostGlyph size={14} /> {item.reposts_count || 0}
                      </span>
                      <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                        <HeartGlyph size={14} /> {item.likes_count || 0}
                      </span>
                    </div>
                  </div>
                </div>
              </div>
            );
          });
        })()}

        {tab === 'kz' && (() => {
          const invested = marketAssets.filter((a) => a.ownedShares > 0);
          const entries = invested.map((asset) => {
            const spot = kzSpotPrice(asset.sharesSupply, asset.heatScore, asset.ageHours);
            const value = asset.ownedShares * spot;
            const cost = asset.ownedShares * asset.avgEntryKz;
            const pnl = value - cost;
            const pnlPct = cost > 0 ? (pnl / cost) * 100 : 0;
            return { asset, value, cost, pnl, pnlPct };
          });
          const totalInvested = entries.reduce((acc, e) => acc + e.cost, 0);
          const totalPnl = entries.reduce((acc, e) => acc + e.pnl, 0);
          const pnlPos = totalPnl >= 0;

          return (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 12, padding: '10px 14px 0' }}>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr auto 1fr auto 1fr', alignItems: 'center', padding: '14px 8px', borderRadius: 20, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}>
                <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 4 }}>
                  <span style={{ fontSize: 11.5, color: 'var(--ink-muted)', fontWeight: 500 }}>Balance</span>
                  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 13.5, fontWeight: 800, color: 'var(--ink-primary)' }}>
                    <KzCoinMark size={13} /> {kzBalance.toFixed(1)} KZ
                  </span>
                </div>
                <span style={{ width: 1, height: 32, background: 'var(--border-hairline)' }} />
                <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 4 }}>
                  <span style={{ fontSize: 11.5, color: 'var(--ink-muted)', fontWeight: 500 }}>Invested</span>
                  <span style={{ fontSize: 13.5, fontWeight: 800, color: 'var(--ink-primary)' }}>{totalInvested.toFixed(1)} KZ</span>
                </div>
                <span style={{ width: 1, height: 32, background: 'var(--border-hairline)' }} />
                <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 4 }}>
                  <span style={{ fontSize: 11.5, color: 'var(--ink-muted)', fontWeight: 500 }}>Profit / Loss</span>
                  <span style={{ fontSize: 13.5, fontWeight: 800, color: pnlPos ? 'var(--emerald)' : 'var(--crimson)' }}>
                    {pnlPos ? '+' : ''}{totalPnl.toFixed(1)} KZ
                  </span>
                </div>
              </div>

              {entries.length === 0 ? (
                <div style={{ padding: 36, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>
                  Posts you back with KZ appear here.
                </div>
              ) : (
                entries.map(({ asset, value, pnlPct }) => {
                  const up = pnlPct >= 0;
                  const thumb = posts.find((p) => p.body === asset.postSnippet)?.imageUrl;
                  const authorVariant: 'premium' | 'org' | 'gov' = asset.authorTier.startsWith('org_') ? 'org' : asset.authorTier === 'gov_school' ? 'gov' : 'premium';
                  return (
                    <button
                      key={asset.id}
                      type="button"
                      onClick={() => onOpenMarketAsset?.(asset.id)}
                      style={{ textAlign: 'left', width: '100%', padding: 14, borderRadius: 20, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', display: 'flex', flexDirection: 'column', gap: 10 }}
                    >
                      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
                          <Avatar initials={asset.authorInitials} color={asset.authorColor} src={asset.authorAvatarUrl} shape={asset.authorTier.startsWith('org_') ? 'square' : 'circle'} size={32} />
                          <div style={{ minWidth: 0 }}>
                            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                              <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{asset.authorName}</strong>
                              {asset.authorTier !== 'free' && <VerifiedSeal size={13} variant={authorVariant} />}
                            </div>
                            <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>@{asset.authorHandle}</div>
                          </div>
                        </div>
                        <span style={{ fontSize: 11, fontWeight: 700, color: 'var(--ink-secondary)', background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', borderRadius: 99, padding: '3px 9px' }}>
                          {asset.holders} holders
                        </span>
                      </div>

                      <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                        <div style={{ flex: 1, fontSize: 13.5, lineHeight: 1.4, color: 'var(--ink-secondary)', display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>
                          {asset.postSnippet}
                        </div>
                        {thumb && (
                          <img src={thumb} alt="" style={{ width: 54, height: 54, borderRadius: 12, objectFit: 'cover', flexShrink: 0 }} />
                        )}
                      </div>

                      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
                        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 12, color: 'var(--ink-muted)', fontWeight: 500 }}>
                          <KzCoinMark size={14} /> {asset.ownedShares.toFixed(1)} sh · Avg {asset.avgEntryKz.toFixed(2)} KZ
                        </span>
                        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                          <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)' }}>{value.toFixed(1)} KZ</strong>
                          <span style={{ fontSize: 11.5, fontWeight: 700, color: up ? 'var(--emerald)' : 'var(--crimson)', background: up ? 'rgba(16,185,129,0.14)' : 'rgba(239,68,68,0.14)', borderRadius: 99, padding: '2px 7px' }}>
                            {up ? '+' : ''}{pnlPct.toFixed(1)}%
                          </span>
                        </span>
                      </div>
                    </button>
                  );
                })
              )}
            </div>
          );
        })()}
      </div>

      {showVerifiedSheet && (
        <VerifiedAccountSheet
          accountName={profile.name}
          handle={profile.handle}
          tier={profile.subscriptionTier || (isOrg ? 'org_starter' : 'premium_pro')}
          isSelf={isSelf}
          affiliatedOrg={profile.affiliatedOrg || undefined}
          affiliatedOrgAvatarUrl={profile.affiliatedOrgAvatarUrl}
          onOpenPremium={() => onOpenPremium?.()}
          onDismiss={() => setShowVerifiedSheet(false)}
        />
      )}

      {showNotifSheet && (
        <div
          className="sheet-backdrop"
          style={{ backdropFilter: 'none', WebkitBackdropFilter: 'none', zIndex: 120 }}
          onClick={() => setShowNotifSheet(false)}
        >
          <div
            className="sheet-panel"
            style={{ background: 'var(--bg-subtle)', borderTop: '1px solid var(--border-hairline)', paddingBottom: 'calc(20px + var(--safe-bottom))' }}
            onClick={(e) => e.stopPropagation()}
            role="dialog"
            aria-modal="true"
            aria-label="Post notifications"
          >
            <div className="sheet-handle" />
            <div style={{ padding: '8px 20px 14px', borderBottom: '1px solid var(--border-hairline)' }}>
              <div style={{ fontSize: 20, fontWeight: 800, color: 'var(--ink-primary)' }}>Don&apos;t miss a thing</div>
              <div style={{ fontSize: 13.5, color: 'var(--ink-muted)', marginTop: 4 }}>
                Get notified when @{profile.handle} posts.
              </div>
            </div>
            <div style={{ display: 'flex', flexDirection: 'column', padding: '6px 12px 0' }}>
              {([
                { mode: 'all_posts' as const, label: 'All Posts', desc: 'Receive notifications for all new posts' },
                { mode: 'all_posts_and_replies' as const, label: 'All Posts & Replies', desc: 'Receive notifications for posts and replies' },
                { mode: 'live_only' as const, label: 'Only live video', desc: 'Receive notifications only when going live' },
                { mode: 'off' as const, label: 'Off', desc: 'Turn off post notifications' },
              ]).map((opt) => {
                const selected = postNotifMode === opt.mode;
                return (
                  <button
                    key={opt.mode}
                    type="button"
                    onClick={async () => {
                      const prevMode = postNotifMode;
                      setPostNotifMode(opt.mode);
                      setShowNotifSheet(false);
                      const ok = await setPostNotificationMode(profile.handle, opt.mode);
                      if (!ok) {
                        setPostNotifMode(prevMode);
                        onToast('Could not update notification preference');
                      } else {
                        onToast(opt.mode === 'off' ? `Notifications off for @${profile.handle}` : `Notifications: ${opt.label}`);
                      }
                    }}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      gap: 12,
                      padding: '13px 12px',
                      borderRadius: 14,
                      background: selected ? 'var(--bg-input)' : 'transparent',
                      textAlign: 'left',
                    }}
                  >
                    <div style={{ minWidth: 0 }}>
                      <div style={{ fontSize: 15, fontWeight: 700, color: 'var(--ink-primary)' }}>{opt.label}</div>
                      <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', marginTop: 2 }}>{opt.desc}</div>
                    </div>
                    <span
                      style={{
                        width: 22,
                        height: 22,
                        borderRadius: '50%',
                        border: selected ? 'none' : '2px solid var(--border-strong)',
                        background: selected ? 'var(--brand)' : 'transparent',
                        display: 'inline-flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        flexShrink: 0,
                      }}
                    >
                      {selected && <Check size={13} weight="bold" color="#FFFFFF" />}
                    </span>
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      )}
      {showShareCard && (
        <ProfileShareCardModal
          profile={profile}
          followersCount={followersLive ?? profile.followers}
          followingCount={followingLive ?? profile.following}
          karmaCount={profile.karmaScore ?? (profile as any).karma ?? 0}
          achievementsCount={achievementsSummary?.unlockedCount ?? 0}
          isSelf={isSelf}
          onFinishChange={(next) => {
            if (isSelf) onUpdateProfile({ passFinish: next });
          }}
          onToast={onToast}
          onClose={() => setShowShareCard(false)}
        />
      )}
    </div>
    </KruzPullToRefresh>
  );
}
