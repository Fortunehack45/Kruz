import { lazy, Suspense, useEffect, useMemo, useRef, useState } from 'react';
import { normalizeLinkPreview } from './utils/linkPreview';
import { useLocalYear } from './utils/useLocalYear';
import {
  Bell,
  BookmarkSimple,
  Broadcast,
  ChartLineUp,
  ChatCircle,
  Crown,
  DotsThree,
  Eye,
  EyeSlash,
  FilmSlate,
  GearSix,
  House,
  MagnifyingGlass,
  MapPin,
  Moon,
  NotePencil,
  Phone,
  Plus,
  Sun,
  TrendUp,
  User,
  UsersThree,
  VideoCamera,
  Wallet,
} from '@phosphor-icons/react';
import { PencilSimpleLine, Repeat } from '@phosphor-icons/react';
import { BRAND } from './config/brand';
import { useChrome, useChromeActions } from './contexts/ChromeContext';
import { initRustCore, kzSpotPrice } from './engine/rustCore';
import { createEmptyRankingSignals, kruzFeedTelemetry, type RankingSignals } from './services/feedTelemetry';
import {
  DEFAULT_AI_SWITCHES,
  EMPTY_PROFILE,
} from './data/constants';
import { supabase } from './services/supabase';
import { fetchMonetizationStatus, verifyPaystackPayment } from './services/monetizationApi';
import type { CreatorSubscriptionPlan, MonetizationStatus } from './types';
import {
  allowsNotificationKind,
  createSpace,
  deleteOwnCommentAny,
  deleteOwnScheduledPost,
  deleteOwnStory,
  deletePostDraft,
  endSpace,
  fetchAchievementsSummary,
  fetchAllLiveData,
  fetchCommunities,
  fetchFeedPage,
  fetchMyFollowingHandles,
  fetchMyModerationStatus,
  fetchMyOnboardingStateWeb,
  fetchNotificationsWeb,
  fetchOlderMessages,
  fetchProfileAchievements,
  fetchProfileByHandle,
  fetchSinglePostByIdWithComments,
  insertComment,
  joinCommunity,
  joinSpace,
  leaveCommunity,
  leaveSpace,
  listBookmarkedComments,
  listFeedRepostedComments,
  listMessageReaders,
  listMyScheduledPosts,
  listPostDrafts,
  listStoryViewers,
  mapNotificationRows,
  mapProfileRow,
  findPulseOrThreadChild,
  findThreadRootForPost,
  mapSpaceRow,
  markConversationDelivered,
  markConversationRead,
  fetchConversationMessages,
  markConversationUnread,
  markNotificationsReadWeb,
  publishScheduledPostNow,
  recordPostAnalyticsEvent,
  recordStoryView,
  applySilentSquadVote,
  batchRecordPostViews,
  buildWhoToFollowList,
  fetchMyRankingSignals,
  MAX_WHO_TO_FOLLOW,
  seedOnboardingInterestSignals,
  removePulseOrThreadChild,
  togglePinAchievement,
  togglePostEngagementDetailed,
  resolveNotificationRoute,
  checkMyDeviceSession,
  confirmLoginSession,
  getOrCreateWebDeviceKey,
  registerWebLoginSession,
  revokeDeviceSession,
  sendMessage,
  sendMessageDetailed,
  sendPasswordResetEmailWeb,
  setGroupJoinNotifications,
  setGroupSlowMode,
  setPostRepost,
  setSquadVote,
  startScheduledSpace,
  submitAccountAppeal,
  toggleCommentEngagement,
  toggleFollow,
  togglePinConversation,
  togglePinMessage,
  toggleSpaceReminder,
  toggleStoryLike,
  updateOwnScheduledPost,
  updatePulseOrThreadChild,
  uploadKruzMedia,
  upsertPostDraft,
  WALLET_NOTIFICATION_KINDS,
} from './services/kruzApi';
import { friendlyError, sanitizeToastMessage } from './utils/friendlyError';
import { postShareUrl } from './services/shareLinks';
import { downloadMediaBatch } from './services/mediaDownload';
import type { CallRecordWeb, MutualFriendWeb } from './components/CallsHubPage';
import {
  listSavedWebAccounts,
  MAX_SAVED_ACCOUNTS,
  upsertSavedWebAccount,
  type SavedWebAccount,
} from './services/accountVault';
import { Avatar } from './components/Avatar';
import { AffiliateBadge, VerifiedSeal } from './components/Icons';
import type { MediaLightboxPayload } from './components/MediaLightbox';
import {
  clearUserCache,
  loadWebSnapshot,
  saveWebSnapshot,
  seedProfilesFromFeeds,
  setCachedAchievementsSummary,
} from './services/kruzCache';
import { RestrictedOwnerBanner } from './components/AccountModerationViews';
import {
  DEFAULT_NOTIFICATION_PREFS,
  type AccountModerationStatus,
  type AiAgentSwitch,
  type AppTab,
  type AudioSpace,
  type AvatarShape,
  type BookmarkedCommentItem,
  type ChatAttachment,
  type ChatThread,
  type CommunityItem,
  type DiscordServer,
  type NotificationItem,
  type NotificationPrefs,
  type PostDraftItem,
  type PostMarketAsset,
  type PostMediaItem,
  type PostReply,
  type PulsePost,
  type ReelComment,
  type ReelItem,
  type ScheduledPostItem,
  type SquadComment,
  type SquadPost,
  type StoryGroup,
  type StorySharedPost,
  type StorySlide,
  type SubscriptionTier,
  type ThemeMode,
  type UserProfile,
  type VibePeer,
  type WalletTransaction,
} from './types';
import {
  appendReelReplyTree,
  countReelCommentsAll,
  countSquadCommentsAll,
  removePulseReplyTree,
  removeReelCommentTree,
  removeSquadCommentTree,
} from './utils/commentTree';
import { BottomTabBar } from './components/BottomTabBar';
import { useDraggableSheet } from './components/useDraggableSheet';
import { DeletedPostPage, resolveTombstoneReason, type PostTombstoneReason } from './components/PostTombstone';
import { CreateSpaceModal } from './components/CreateSpaceModal';
import { KruzOfficialLogo, KruzPullToRefresh, KruzSplashOverlay } from './components/KruzBrandMotion';
import type { SettingsSection } from './components/ProfileAndHubSheet';
import { PulseFeedView } from './components/PulseFeedView';
import type { ShareFriendContact } from './components/ShareSheet';
import { StoryComposerModal, StoryViewerModal } from './components/StoriesRail';
import { TopBar } from './components/TopBar';

const CampusPickerSheet = lazy(() => import('./components/CampusPickerSheet').then((m) => ({ default: m.CampusPickerSheet })));
const InAppBrowserSheet = lazy(() => import('./components/InAppBrowserSheet').then((m) => ({ default: m.InAppBrowserSheet })));
const MediaLightbox = lazy(() => import('./components/MediaLightbox').then((m) => ({ default: m.MediaLightbox })));
const SideDrawer = lazy(() => import('./components/SideDrawer').then((m) => ({ default: m.SideDrawer })));
const SpaceMiniPlayer = lazy(() => import('./components/SpaceMiniPlayer').then((m) => ({ default: m.SpaceMiniPlayer })));
const CrosspostPickerSheet = lazy(() => import('./components/ShareSheet').then((m) => ({ default: m.CrosspostPickerSheet })));
const ReelRepostNoteSheet = lazy(() => import('./components/ShareSheet').then((m) => ({ default: m.ReelRepostNoteSheet })));
const ShareSheet = lazy(() => import('./components/ShareSheet').then((m) => ({ default: m.ShareSheet })));
const AccountAppealModal = lazy(() => import('./components/AccountModerationViews').then((m) => ({ default: m.AccountAppealModal })));
const SuspendedAccountGate = lazy(() => import('./components/AccountModerationViews').then((m) => ({ default: m.SuspendedAccountGate })));

const BookmarksPage = lazy(() => import('./components/BookmarksPage').then((m) => ({ default: m.BookmarksPage })));
const AchievementsPage = lazy(() => import('./components/AchievementsPage').then((m) => ({ default: m.AchievementsPage })));
const NotificationsPage = lazy(() => import('./components/NotificationsPage').then((m) => ({ default: m.NotificationsPage })));
const PremiumPage = lazy(() => import('./components/PremiumPage').then((m) => ({ default: m.PremiumPage })));
const ProfileAndHubSheet = lazy(() => import('./components/ProfileAndHubSheet').then((m) => ({ default: m.ProfileAndHubSheet })));
const SearchPage = lazy(() => import('./components/SearchPage').then((m) => ({ default: m.SearchPage })));
const SpaceReplayModal = lazy(() => import('./components/SpaceReplayModal').then((m) => ({ default: m.SpaceReplayModal })));

const ChatHubView = lazy(() => import('./components/ChatHubView').then((m) => ({ default: m.ChatHubView })));
const ProfilePage = lazy(() => import('./components/ProfilePage').then((m) => ({ default: m.ProfilePage })));
const SquadsView = lazy(() => import('./components/SquadsView').then((m) => ({ default: m.SquadsView })));
const ReelsView = lazy(() => import('./components/ReelsView').then((m) => ({ default: m.ReelsView })));
const CreatorStudioPage = lazy(() => import('./components/CreatorStudioPage').then((m) => ({ default: m.CreatorStudioPage })));
const WalletPage = lazy(() => import('./components/WalletPage').then((m) => ({ default: m.WalletPage })));
const VibeMatchView = lazy(() => import('./components/VibeMatchView').then((m) => ({ default: m.VibeMatchView })));
const CallsHubPage = lazy(() => import('./components/CallsHubPage').then((m) => ({ default: m.CallsHubPage })));
const ActiveCallOverlay = lazy(() => import('./components/CallsHubPage').then((m) => ({ default: m.ActiveCallOverlay })));
const IncomingCallOverlay = lazy(() => import('./components/CallsHubPage').then((m) => ({ default: m.IncomingCallOverlay })));
const ComposeModal = lazy(() => import('./components/ComposeModal').then((m) => ({ default: m.ComposeModal })));
const OnboardingAuth = lazy(() => import('./components/OnboardingAuth').then((m) => ({ default: m.OnboardingAuth })));
const PostMarketSheet = lazy(() => import('./components/PostMarketSheet').then((m) => ({ default: m.PostMarketSheet })));
const CreatorSubscribeModal = lazy(() => import('./components/MonetizationModals').then((m) => ({ default: m.CreatorSubscribeModal })));
const SendMoneyModal = lazy(() => import('./components/MonetizationModals').then((m) => ({ default: m.SendMoneyModal })));
const SetWalletPinModal = lazy(() => import('./components/MonetizationModals').then((m) => ({ default: m.SetWalletPinModal })));
const GamesHubModal = lazy(() => import('./components/GamesHubModal').then((m) => ({ default: m.GamesHubModal })));
const GameBoardModal = lazy(() => import('./components/GameBoardModal').then((m) => ({ default: m.GameBoardModal })));
const TipCreatorModal = lazy(() => import('./components/MonetizationModals').then((m) => ({ default: m.TipCreatorModal })));
const DraftsScheduledModal = lazy(() => import('./components/DraftsScheduledModal').then((m) => ({ default: m.DraftsScheduledModal })));
const PostAnalyticsModal = lazy(() => import('./components/PostAnalyticsModal').then((m) => ({ default: m.PostAnalyticsModal })));
const EditContentModal = lazy(() => import('./components/EditContentModal').then((m) => ({ default: m.EditContentModal })));
const EditHistoryModal = lazy(() => import('./components/EditHistoryModal').then((m) => ({ default: m.EditHistoryModal })));
import type { OAuthOnboardingSeed } from './components/OnboardingAuth';
import type { EditContentSavedPayload, EditContentTarget } from './components/EditContentModal';
import type { EditHistoryTarget } from './components/EditHistoryModal';

function ConnectedToast({
  toastMsg,
  onClear,
  showBottomBar,
  autoHideBottomBar,
  hasActiveSpace,
  isFullBleed,
  isThreadOpen,
  isChatRoomOpen,
}: {
  toastMsg: string | null;
  onClear: () => void;
  showBottomBar: boolean;
  autoHideBottomBar: boolean;
  hasActiveSpace: boolean;
  isFullBleed: boolean;
  isThreadOpen: boolean;
  isChatRoomOpen: boolean;
}) {
  const { chromeHidden } = useChrome();
  if (!toastMsg || !toastMsg.trim()) return null;
  return (
    <div
      className="toast"
      style={{
        bottom:
          !showBottomBar || (autoHideBottomBar && chromeHidden)
            ? 'calc(var(--safe-bottom) + 14px)'
            : hasActiveSpace && !isFullBleed && !isThreadOpen && !isChatRoomOpen
              ? 'calc(var(--bottom-bar-h) + var(--safe-bottom) + 70px)'
              : 'calc(var(--bottom-bar-h) + var(--safe-bottom) + 12px)',
      }}
      role="status"
      aria-live="polite"
      onClick={onClear}
    >
      <span className="toast-dot" aria-hidden="true" />
      <span className="toast-text">{toastMsg}</span>
    </div>
  );
}

function ConnectedTopBar(
  props: Omit<Parameters<typeof TopBar>[0], 'hidden' | 'scrolled' | 'offsetPx'> & { autoHide: boolean },
) {
  const { chromeHidden, feedScrolled, headerOffsetPx } = useChrome();
  return (
    <TopBar
      {...props}
      hidden={chromeHidden}
      scrolled={feedScrolled}
      offsetPx={props.autoHide ? headerOffsetPx : undefined}
    />
  );
}

function ConnectedTopEdgeFade() {
  const { headerOffsetPx } = useChrome();
  return (
    <div
      className="top-edge-fade"
      style={{ opacity: Math.min(1, (headerOffsetPx / 56) * 1.35) }}
      aria-hidden="true"
    />
  );
}

function ConnectedBottomTabBar(
  props: Omit<Parameters<typeof BottomTabBar>[0], 'hidden' | 'hideFraction'> & { autoHide: boolean; autoHideChrome: boolean },
) {
  const { chromeHidden, headerOffsetPx } = useChrome();
  return (
    <BottomTabBar
      activeTab={props.activeTab}
      unreadMessages={props.unreadMessages}
      autoHide={props.autoHide}
      hidden={chromeHidden}
      hideFraction={props.autoHide && props.autoHideChrome ? headerOffsetPx / 56 : undefined}
      onSelectTab={props.onSelectTab}
    />
  );
}

export function App() {
  const localYear = useLocalYear();
  const params = new URLSearchParams(window.location.search);
  const initialTabParam = params.get('tab');
  const initialComposeRaw = params.get('compose');
  const initialCompose =
    initialComposeRaw === 'post' || initialComposeRaw === 'reel' || initialComposeRaw === 'squad'
      ? initialComposeRaw
      : null;
  const initialSheetParam = params.get('sheet');
  const initialView = params.get('view');
  const initialThread = params.get('thread');
  const hashParams =
    typeof window !== 'undefined'
      ? new URLSearchParams(window.location.hash.replace(/^#/, ''))
      : new URLSearchParams();
  const rawTokenHash = params.get('token_hash');
  const rawTypeParam = params.get('type');
  const isRecoveryEntry =
    params.get('reset_password') === '1' ||
    (rawTypeParam === 'recovery' && Boolean(rawTokenHash)) ||
    (typeof window !== 'undefined' && window.location.hash.includes('type=recovery'));
  const initialRecoveryTokenHash =
    rawTokenHash && (rawTypeParam === 'recovery' || params.get('reset_password') === '1')
      ? rawTokenHash
      : null;
  const urlErrorCode = params.get('error_code') || hashParams.get('error_code') || '';
  const urlError = params.get('error') || hashParams.get('error') || '';
  const urlErrorDesc = params.get('error_description') || hashParams.get('error_description') || '';
  const isRecoveryError =
    Boolean(urlErrorCode || urlError) &&
    (isRecoveryEntry || urlErrorCode === 'otp_expired');
  const initialRecoveryUrlError = isRecoveryError
    ? (urlErrorCode === 'otp_expired' || /expired|invalid/i.test(urlErrorDesc)
        ? 'This reset link has expired or was already used. Request a fresh link from Log in → Forgot password?.'
        : urlErrorDesc || 'This reset link could not be verified. Request a fresh link from Log in → Forgot password?.')
    : null;

  const [activeTab, setActiveTab] = useState<AppTab>(() => {
    if (initialView === 'chat-room') return 'chat';
    if (initialThread === 'pulse') return 'pulse';
    if (initialThread === 'squad') return 'squads';
    if (initialThread === 'reel-comments') return 'reels';
    return initialTabParam === 'pulse' || initialTabParam === 'squads' || initialTabParam === 'vibe' || initialTabParam === 'reels' || initialTabParam === 'chat'
      ? initialTabParam
      : 'pulse';
  });
  const [openPulsePostId, setOpenPulsePostId] = useState<string | null>(
    initialThread === 'pulse' ? 'p-0' : null,
  );
  const [openSquadPostId, setOpenSquadPostId] = useState<string | null>(
    initialThread === 'squad' ? 'sq-1' : null,
  );
  const [openCommunityPageSlug, setOpenCommunityPageSlug] = useState<string | null>(null);
  const [chatInitialThreadId, setChatInitialThreadId] = useState<string | null>(
    initialView === 'chat-room' ? 'ch-1' : null,
  );
  const [chatRoomOpen, setChatRoomOpen] = useState<boolean>(initialView === 'chat-room');
  const chatRoomOpenRef = useRef<boolean>(chatRoomOpen);
  useEffect(() => { chatRoomOpenRef.current = chatRoomOpen; }, [chatRoomOpen]);
  const receiptRank = (st?: string | null): number => (st === 'seen' ? 3 : st === 'delivered' ? 2 : 1);
  const maxReceiptStatus = (a?: string | null, b?: string | null): 'sent' | 'delivered' | 'seen' => {
    const pick = receiptRank(a) >= receiptRank(b) ? a : b;
    return pick === 'seen' ? 'seen' : pick === 'delivered' ? 'delivered' : 'sent';
  };
  const promoteOutgoingReceipts = <T extends { sender: string; unsent?: boolean; status?: 'sent' | 'delivered' | 'seen' }>(msgs: T[]): T[] => {
    if (!msgs.length) return msgs;
    let maxRank = 1;
    let changed = false;
    const out = msgs.slice();
    for (let i = out.length - 1; i >= 0; i -= 1) {
      const m = out[i];
      if (m.sender === 'me' && !m.unsent) {
        const r = receiptRank(m.status);
        if (r > maxRank) {
          maxRank = r;
        } else if (r < maxRank) {
          out[i] = { ...m, status: maxRank === 3 ? 'seen' : 'delivered' };
          changed = true;
        }
      }
    }
    return changed ? out : msgs;
  };
  const { setChromeHidden, resetChrome, handleMainScroll } = useChromeActions();
  const [showCampusPicker, setShowCampusPicker] = useState<boolean>(false);
  const [theme, setTheme] = useState<ThemeMode>(() => {
    try {
      const saved = window.localStorage.getItem('kruz_theme_mode');
      if (saved === 'dark' || saved === 'oled' || saved === 'light') return saved;
    } catch {
      // ignore storage errors
    }
    return 'dark';
  });
  const [campus, setCampus] = useState<string>(BRAND.defaultCampus);
  const [dataSaver, setDataSaver] = useState<boolean>(true);
  const [user, setUser] = useState<UserProfile>(EMPTY_PROFILE);
  const [profileViewUser, setProfileViewUser] = useState<UserProfile | null>(null);
  const [profileInitialTab, setProfileInitialTab] = useState<'posts' | 'replies' | 'kz' | 'saved'>('posts');
  const [profileInitialEdit, setProfileInitialEdit] = useState(initialView === 'edit-profile');
  const [profileInitialVerifiedSheet, setProfileInitialVerifiedSheet] = useState(false);
  const [achievementsView, setAchievementsView] = useState<{ handle: string; initialSlug?: string | null } | null>(null);
  const [achievementsItems, setAchievementsItems] = useState<import('./types').AchievementItem[]>([]);
  const [achievementsIsOwner, setAchievementsIsOwner] = useState(false);
  const [achievementsLoading, setAchievementsLoading] = useState(false);
  const [unavailablePostReason, setUnavailablePostReason] = useState<PostTombstoneReason | null>(null);

  useEffect(() => {
    if (!achievementsView?.handle) return;
    let active = true;
    setAchievementsLoading(true);
    void fetchProfileAchievements(achievementsView.handle)
      .then((res) => {
        if (!active) return;
        setAchievementsIsOwner(res.isOwner || (Boolean(user.handle) && achievementsView.handle.toLowerCase() === user.handle.toLowerCase()));
        setAchievementsItems(res.items);
      })
      .finally(() => {
        if (active) setAchievementsLoading(false);
      });
    return () => {
      active = false;
    };
  }, [achievementsView?.handle, user.handle]);
  const [showCreateSpace, setShowCreateSpace] = useState(false);
  const [openReelId, setOpenReelId] = useState<string | null>(null);
  const [openReelComments, setOpenReelComments] = useState(false);
  const [openPulseCommentId, setOpenPulseCommentId] = useState<string | null>(null);
  const [openSquadCommentId, setOpenSquadCommentId] = useState<string | null>(null);
  const [openReelCommentId, setOpenReelCommentId] = useState<string | null>(null);
  const [commentFocusNonce, setCommentFocusNonce] = useState(0);
  const tempToRealCommentIdRef = useRef<Map<string, string>>(new Map());
  const [feedRepostedComments, setFeedRepostedComments] = useState<import('./types').RepostedCommentItem[]>([]);
  const [expandSpacesNonce, setExpandSpacesNonce] = useState(0);
  const [drawerOpen, setDrawerOpen] = useState(initialView === 'drawer');
  const [squadSearchOpen, setSquadSearchOpen] = useState(false);
  const [stories, setStories] = useState<StoryGroup[]>([]);
  const [selfStory, setSelfStory] = useState<StoryGroup | null>(null);
  const [openStoryIdx, setOpenStoryIdx] = useState<number | null>(null);
  const [openStorySlideId, setOpenStorySlideId] = useState<string | null>(null);
  const [storySharedPostForComposer, setStorySharedPostForComposer] = useState<StorySharedPost | null>(null);
  const [replaySpace, setReplaySpace] = useState<AudioSpace | null>(null);
  const [replaySpaceExpanded, setReplaySpaceExpanded] = useState(true);
  const [liveNotifBanner, setLiveNotifBanner] = useState<NotificationItem | null>(null);
  const [showStoryComposer, setShowStoryComposer] = useState<boolean>(initialView === 'story-composer');
  const [showGamesHub, setShowGamesHub] = useState<boolean>(false);
  const [activeGlobalGameId, setActiveGlobalGameId] = useState<string | null>(null);
  const [showSearch, setShowSearch] = useState<boolean>(initialView === 'search');
  const [searchInitialTab, setSearchInitialTab] = useState<'top' | 'posts' | 'reels' | 'squads' | 'people'>('top');
  const [searchInitialQuery, setSearchInitialQuery] = useState<string>('');
  const [desktopSearchDraft, setDesktopSearchDraft] = useState<string>('');
  const [showDesktopMore, setShowDesktopMore] = useState<boolean>(false);
  const moreBtnRef = useRef<HTMLButtonElement | null>(null);
  const [morePopoverPos, setMorePopoverPos] = useState<{ left: number; bottom: number } | null>(null);

  useEffect(() => {
    if (!showDesktopMore) return;
    const syncPos = () => {
      const rect = moreBtnRef.current?.getBoundingClientRect();
      if (!rect) return;
      setMorePopoverPos({
        left: Math.max(12, Math.min(rect.left, window.innerWidth - 272)),
        bottom: Math.max(16, window.innerHeight - rect.top + 8),
      });
    };
    syncPos();
    window.addEventListener('resize', syncPos);
    return () => window.removeEventListener('resize', syncPos);
  }, [showDesktopMore]);
  const [ownerModeration, setOwnerModeration] = useState<AccountModerationStatus | null>(null);
  const [showAppealModal, setShowAppealModal] = useState<boolean>(false);
  const [rightFollowedHandles, setRightFollowedHandles] = useState<Record<string, boolean>>({});
  const [suggestedWhoToFollow, setSuggestedWhoToFollow] = useState<(UserProfile & { isFeatured?: boolean })[]>([]);
  const squadVoteSeqRef = useRef<Record<string, number>>({});
  const [lightbox, setLightbox] = useState<MediaLightboxPayload | null>(null);
  const [browserUrl, setBrowserUrl] = useState<string | null>(null);
  const [authUserId, setAuthUserId] = useState<string | null>(null);
  const [spaces, setSpaces] = useState<AudioSpace[]>([]);
  const [authStage, setAuthStage] = useState<null | 'welcome' | 'login' | 'signup_1' | 'signup_2' | 'signup_3' | 'signup_4' | 'signup_5' | 'signup_6' | 'signup_7'>(() => {
    if (initialView === 'welcome') return 'welcome';
    if (initialView === 'login') return 'login';
    if (initialView === 'signup' || initialView === 'signup-account') return 'signup_1';
    if (initialView === 'signup-password') return 'signup_2';
    if (initialView === 'signup-username') return 'signup_3';
    if (initialView === 'signup-hub' || initialView === 'signup-campus') return 'signup_4';
    if (initialView === 'signup-interests') return 'signup_5';
    if (initialView === 'signup-starter' || initialView === 'signup-squads') return 'signup_6';
    const path = window.location.pathname || '/';
    const isDeepLink = /^\/(post|p|u|k|g)\/[^/]+/i.test(path);
    if (isDeepLink) return null;
    return initialTabParam || initialView || initialThread || initialCompose || initialSheetParam ? null : 'welcome';
  });
  const [oauthOnboardingSeed, setOauthOnboardingSeed] = useState<OAuthOnboardingSeed | null>(null);
  const authStageRef = useRef(authStage);
  const oauthSeedRef = useRef<OAuthOnboardingSeed | null>(null);
  useEffect(() => { authStageRef.current = authStage; }, [authStage]);
  useEffect(() => { oauthSeedRef.current = oauthOnboardingSeed; }, [oauthOnboardingSeed]);
  const [showSplash, setShowSplash] = useState<boolean>(
    () => !initialView && !initialTabParam && !initialThread && !initialCompose && !initialSheetParam && !isRecoveryEntry && !isRecoveryError,
  );

  const [isHydratingFeed, setIsHydratingFeed] = useState(true);
  const [posts, setPosts] = useState<PulsePost[]>([]);
  const [squadPosts, setSquadPosts] = useState<SquadPost[]>([]);
  const [communities, setCommunities] = useState<CommunityItem[]>([]);
  const [reels, setReels] = useState<ReelItem[]>([]);
  const [threads, setThreads] = useState<ChatThread[]>([]);
  const [servers, setServers] = useState<DiscordServer[]>([]);
  const [marketAssets, setMarketAssets] = useState<PostMarketAsset[]>([]);
  const [openMarketAssetId, setOpenMarketAssetId] = useState<string | null>(null);
  const [kzBalance, setKzBalance] = useState<number>(0);
  const [lifetimeEarnedKz, setLifetimeEarnedKz] = useState<number>(0);
  const [streakCount, setStreakCount] = useState<number>(0);
  const [claimedToday, setClaimedToday] = useState<boolean>(false);
  const [walletTxs, setWalletTxs] = useState<WalletTransaction[]>([]);
  const [monetizationStatus, setMonetizationStatus] = useState<MonetizationStatus | null>(null);
  const [tipTarget, setTipTarget] = useState<{ creatorId: string; handle: string; postId?: string } | null>(null);
  const [subTarget, setSubTarget] = useState<{ creatorId: string; handle: string; plan: CreatorSubscriptionPlan } | null>(null);
  const [chatSendTarget, setChatSendTarget] = useState<{ handle: string; conversationId?: string } | null>(null);
  const [rootShowPinModal, setRootShowPinModal] = useState(false);
  const [bookmarkedComments, setBookmarkedComments] = useState<BookmarkedCommentItem[]>([]);
  const [aiSwitches, setAiSwitches] = useState<AiAgentSwitch[]>(DEFAULT_AI_SWITCHES);
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const [postDrafts, setPostDrafts] = useState<PostDraftItem[]>([]);
  const [scheduledPosts, setScheduledPosts] = useState<ScheduledPostItem[]>([]);
  const [showDraftsModal, setShowDraftsModal] = useState<null | 'drafts' | 'scheduled'>(null);
  const [editingDraft, setEditingDraft] = useState<PostDraftItem | null>(null);
  const [editingScheduledPost, setEditingScheduledPost] = useState<ScheduledPostItem | null>(null);
  const [composeQuickOpts, setComposeQuickOpts] = useState<{ text?: string; openSchedule?: boolean; openPoll?: boolean; location?: string } | null>(null);
  const [pulseNextCursorTs, setPulseNextCursorTs] = useState<string | null>(null);
  const [pulseNextCursorId, setPulseNextCursorId] = useState<string | null>(null);
  const [pulseHasMore, setPulseHasMore] = useState<boolean>(false);
  const [loadingMorePulse, setLoadingMorePulse] = useState<boolean>(false);
  const threadsRef = useRef<ChatThread[]>([]);
  useEffect(() => { threadsRef.current = threads; }, [threads]);
  const postDraftsRef = useRef<PostDraftItem[]>([]);
  useEffect(() => { postDraftsRef.current = postDrafts; }, [postDrafts]);
  const hydratedUserIdRef = useRef<string | null | undefined>(undefined);
  const hydrateInFlightRef = useRef<{ uid: string | null; promise: Promise<void> } | null>(null);
  const [activeSpace, setActiveSpace] = useState<AudioSpace | null>(null);
  const [spaceInitialExpanded, setSpaceInitialExpanded] = useState(initialView === 'space');

  const [sheet, setSheet] = useState<
    null | 'settings' | 'notifications' | 'compose' | 'premium' | 'premium-org' | 'creator-studio' | 'post-market' | 'analytics' | 'wallet' | 'bookmarks'
  >(() => {
    if (initialCompose || initialView === 'compose-quote') return 'compose';
    if (initialView === 'settings' || initialSheetParam === 'settings') return 'settings';
    if (initialView === 'notifications' || initialSheetParam === 'notifications') return 'notifications';
    if (initialView === 'premium') return 'premium';
    if (initialView === 'premium-org') return 'premium-org';
    if (initialView === 'creator-studio') return 'creator-studio';
    if (initialView === 'post-market') return 'post-market';
    if (initialView === 'analytics') return 'analytics';
    if (initialView === 'wallet') return 'wallet';
    if (initialView === 'bookmarks') return 'bookmarks';
    return null;
  });
  const [composeMode, setComposeMode] = useState<'post' | 'reel' | 'squad'>(initialCompose || 'post');
  const [quotedPostForCompose, setQuotedPostForCompose] = useState<PulsePost | null>(null);
  const [repostSheetPost, setRepostSheetPost] = useState<PulsePost | null>(null);
  const [repostSheetSquad, setRepostSheetSquad] = useState<SquadPost | null>(null);
  const [shareSheetPulseId, setShareSheetPulseId] = useState<string | null>(null);
  const [shareSheetSquadId, setShareSheetSquadId] = useState<string | null>(null);
  const [shareSheetReelId, setShareSheetReelId] = useState<string | null>(null);
  const [shareSheetComment, setShareSheetComment] = useState<{ authorName: string; authorHandle: string; body: string; postId: string; postKind: 'pulse' | 'squad' | 'reel' } | null>(null);
  const [crosspostPickerSquad, setCrosspostPickerSquad] = useState<SquadPost | null>(null);
  const [repostedReelNotes, setRepostedReelNotes] = useState<Record<string, string>>({});
  const [repostNoteReelId, setRepostNoteReelId] = useState<string | null>(null);
  const [pinnedPostId, setPinnedPostId] = useState<string | null>(null);
  const [rankingSignals, setRankingSignals] = useState<RankingSignals>(() => createEmptyRankingSignals(''));
  const [rankingEpoch, setRankingEpoch] = useState<number>(0);
  const [editTarget, setEditTarget] = useState<EditContentTarget | null>(null);
  const [editHistoryTarget, setEditHistoryTarget] = useState<EditHistoryTarget | null>(null);
  const [toastMsg, setToastMsg] = useState<string | null>(null);
  const toastTimerRef = useRef<number | null>(null);

  useEffect(() => {
    return () => {
      if (toastTimerRef.current !== null) {
        window.clearTimeout(toastTimerRef.current);
        toastTimerRef.current = null;
      }
    };
  }, []);

  useEffect(() => {
    const pauseBackgroundMedia = () => {
      const pipEl = document.pictureInPictureElement;
      const nodes = document.querySelectorAll<HTMLMediaElement>('video, audio');
      nodes.forEach((el) => {
        if (pipEl && (el === pipEl || pipEl.contains(el))) return;
        if (el.closest('[data-kruz-call="true"]') || el.dataset.kruzCall === 'true') return;
        if (!el.paused) {
          try {
            el.pause();
          } catch {
            // ignore playback pause errors on detached elements
          }
        }
      });
      window.dispatchEvent(new CustomEvent('kruz:pause-background-media'));
    };
    const onVisibility = () => {
      if (document.hidden) pauseBackgroundMedia();
    };
    document.addEventListener('visibilitychange', onVisibility);
    window.addEventListener('pagehide', pauseBackgroundMedia);
    return () => {
      document.removeEventListener('visibilitychange', onVisibility);
      window.removeEventListener('pagehide', pauseBackgroundMedia);
    };
  }, []);

  const isPremiumPlus = Boolean(user.subscriptionTier && user.subscriptionTier !== 'free');
  const openEditContent = (target: EditContentTarget) => {
    if (!isPremiumPlus) {
      showToast('Editing posts & replies requires Kruz Premium or higher');
      setSheet('premium');
      return;
    }
    setEditTarget(target);
  };
  const openEditHistory = (kind: 'post' | 'comment', id: string, label?: string) => {
    setEditHistoryTarget({ kind, id, label });
  };
  const handleEditSaved = (updated: EditContentSavedPayload) => {
    const editedAt = updated.editedAt || new Date().toISOString();
    const bumpReplyTree = (list: PostReply[]): PostReply[] =>
      list.map((r) =>
        r.id === updated.id
          ? {
              ...r,
              body: updated.body,
              imageUrl: updated.mediaItems?.[0]?.url,
              editedAt,
              editCount: updated.editCount ?? ((r.editCount ?? 0) + 1),
            }
          : r.replies?.length
            ? { ...r, replies: bumpReplyTree(r.replies) }
            : r,
      );
    const bumpSquadTree = (list: SquadComment[]): SquadComment[] =>
      list.map((c) =>
        c.id === updated.id
          ? {
              ...c,
              body: updated.body,
              editedAt,
              editCount: updated.editCount ?? ((c.editCount ?? 0) + 1),
            }
          : c.children?.length
            ? { ...c, children: bumpSquadTree(c.children) }
            : c,
      );
    const bumpReelTree = (list: ReelComment[]): ReelComment[] =>
      list.map((c) =>
        c.id === updated.id
          ? {
              ...c,
              text: updated.body,
              editedAt,
              editCount: updated.editCount ?? ((c.editCount ?? 0) + 1),
            }
          : c.replies?.length
            ? { ...c, replies: bumpReelTree(c.replies) }
            : c,
      );

    if (updated.kind === 'pulse') {
      setPosts((prev) =>
        prev.map((p) => {
          if (p.id === updated.id) {
            const mediaItems = updated.mediaItems;
            return {
              ...p,
              body: updated.body,
              mediaItems,
              imageUrl: mediaItems?.[0]?.type === 'image' ? mediaItems[0].url : undefined,
              linkPreview: updated.linkPreview !== undefined ? updated.linkPreview : p.linkPreview,
              editedAt,
              editCount: updated.editCount ?? ((p.editCount ?? 0) + 1),
            };
          }
          if (p.threadChildren?.some((tc) => tc.id === updated.id)) {
            return {
              ...p,
              threadChildren: p.threadChildren.map((tc) =>
                tc.id === updated.id
                  ? {
                      ...tc,
                      body: updated.body,
                      mediaItems: updated.mediaItems,
                      imageUrl: updated.mediaItems?.[0]?.type === 'image' ? updated.mediaItems[0].url : undefined,
                      editedAt,
                      editCount: updated.editCount ?? ((tc.editCount ?? 0) + 1),
                    }
                  : tc,
              ),
            };
          }
          return p;
        }),
      );
    } else if (updated.kind === 'squad') {
      setSquadPosts((prev) =>
        prev.map((s) =>
          s.id === updated.id
            ? {
                ...s,
                title: updated.title ?? s.title,
                body: updated.body,
                flair: updated.flair !== undefined ? (updated.flair || '') : s.flair,
                mediaItems: updated.mediaItems,
                imageUrl: updated.mediaItems?.[0]?.type === 'image' ? updated.mediaItems[0].url : undefined,
                linkPreview: updated.linkPreview !== undefined ? updated.linkPreview : s.linkPreview,
                editedAt,
                editCount: updated.editCount ?? ((s.editCount ?? 0) + 1),
              }
            : s,
        ),
      );
    } else if (updated.kind === 'reel') {
      setReels((prev) =>
        prev.map((r) => {
          if (r.id !== updated.id) return r;
          const nextVid = updated.mediaItems?.find((m) => m.type === 'video')?.url;
          const nextImg = updated.mediaItems?.find((m) => m.type === 'image')?.url;
          return {
            ...r,
            caption: updated.body,
            soundTitle: updated.soundTitle ?? r.soundTitle,
            videoUrl: nextVid ?? r.videoUrl,
            thumbnailUrl: nextImg ?? r.thumbnailUrl,
            editedAt,
            editCount: updated.editCount ?? ((r.editCount ?? 0) + 1),
          };
        }),
      );
    } else if (updated.kind === 'comment') {
      setPosts((prev) => prev.map((p) => ({ ...p, replies: bumpReplyTree(p.replies) })));
      setSquadPosts((prev) => prev.map((s) => ({ ...s, comments: bumpSquadTree(s.comments) })));
      setReels((prev) => prev.map((r) => ({ ...r, comments: bumpReelTree(r.comments) })));
    }
  };

  useEffect(() => {
    void initRustCore();
    kruzFeedTelemetry.configure({
      flush: batchRecordPostViews,
      onView: (postId, confirmedCount) => {
        if (typeof confirmedCount !== 'number') return;
        const patch = (_cur: number) => confirmedCount;
        setPosts((prev) => {
          let changed = false;
          const next = prev.map((p) => {
            if (p.id === postId) {
              const nv = patch(p.views);
              if (nv !== p.views) { changed = true; return { ...p, views: nv }; }
            }
            return p;
          });
          return changed ? next : prev;
        });
        setSquadPosts((prev) => {
          let changed = false;
          const next = prev.map((p) => {
            if (p.id === postId) {
              const nv = patch(p.views ?? 0);
              if (nv !== (p.views ?? 0)) { changed = true; return { ...p, views: nv }; }
            }
            return p;
          });
          return changed ? next : prev;
        });
        setReels((prev) => {
          let changed = false;
          const next = prev.map((r) => {
            if (r.id === postId) {
              const nv = patch(r.views ?? 0);
              if (nv !== (r.views ?? 0)) { changed = true; return { ...r, views: nv }; }
            }
            return r;
          });
          return changed ? next : prev;
        });
      },
      onLearn: (authorHandle, topics, dwellMs, skipped, engaged) => {
        const delta = engaged || dwellMs >= 6000
          ? Math.min(0.65, 0.14 + dwellMs / 25000 + (engaged ? 0.2 : 0))
          : skipped && dwellMs < 1500
            ? -0.16
            : 0;
        if (delta === 0 && dwellMs < 1500) return;
        setRankingSignals((prev) => {
          const nextTopics = { ...prev.topicWeights };
          for (const t of topics) {
            const k = t.trim().toLowerCase();
            if (!k) continue;
            nextTopics[k] = Math.max(-1.5, Math.min(4.0, (nextTopics[k] ?? 1.0) + delta));
          }
          const nextAuthors = { ...prev.authorSignals };
          const ah = (authorHandle || '').replace(/^@/, '').toLowerCase();
          if (ah) {
            const cur = nextAuthors[ah] ?? { score: 0, dwellMs: 0, views: 0, skips: 0, engagements: 0 };
            nextAuthors[ah] = {
              score: Math.max(-1.5, Math.min(4.0, cur.score + delta)),
              dwellMs: cur.dwellMs + dwellMs,
              views: cur.views + 1,
              skips: cur.skips + (skipped ? 1 : 0),
              engagements: cur.engagements + (engaged ? 1 : 0),
            };
          }
          return { ...prev, topicWeights: nextTopics, authorSignals: nextAuthors };
        });
      },
    });
    return undefined;
  }, []);

  const [showResetPassword, setShowResetPassword] = useState(
    () => isRecoveryEntry || isRecoveryError,
  );
  const [newPasswordInput, setNewPasswordInput] = useState('');
  const [confirmPasswordInput, setConfirmPasswordInput] = useState('');
  const [showNewPassword, setShowNewPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [resetTokenHash, setResetTokenHash] = useState<string | null>(() => initialRecoveryTokenHash);
  const [resetError, setResetError] = useState<string | null>(() => initialRecoveryUrlError);
  const [resetLinkExpired, setResetLinkExpired] = useState<boolean>(() => isRecoveryError);
  const [resetBusy, setResetBusy] = useState(false);
  const [showCallsHub, setShowCallsHub] = useState(false);
  const [activePostAnalyticsId, setActivePostAnalyticsId] = useState<string | null>(null);
  const [myCalls, setMyCalls] = useState<CallRecordWeb[]>([]);
  const [mutualFriends, setMutualFriends] = useState<MutualFriendWeb[]>([]);
  const [activeCall, setActiveCall] = useState<CallRecordWeb | null>(null);
  const [incomingCall, setIncomingCall] = useState<CallRecordWeb | null>(null);
  const [showAccountSwitcher, setShowAccountSwitcher] = useState(false);
  const [savedAccounts, setSavedAccounts] = useState<SavedWebAccount[]>(() => listSavedWebAccounts());
  const [userEmail, setUserEmail] = useState('');
  const [notifPrefs, setNotifPrefs] = useState<NotificationPrefs>(DEFAULT_NOTIFICATION_PREFS);
  const notifPrefsRef = useRef<NotificationPrefs>(DEFAULT_NOTIFICATION_PREFS);
  useEffect(() => { notifPrefsRef.current = notifPrefs; }, [notifPrefs]);
  const [walletInitialSection, setWalletInitialSection] = useState<'cash' | 'kz'>('cash');
  const [settingsInitialSection, setSettingsInitialSection] = useState<SettingsSection>(null);

  const refreshCallsAndFriends = async () => {
    const [cRes, fRes] = await Promise.all([
      supabase.rpc('list_my_calls'),
      supabase.rpc('list_mutual_friends'),
    ]);
    if (Array.isArray(cRes.data)) {
      const list = cRes.data as CallRecordWeb[];
      setMyCalls(list);
      const ringing = list.find(
        (c) => c.my_status === 'ringing' && !['ended', 'declined', 'missed'].includes(String(c.status || '').toLowerCase()),
      );
      setIncomingCall((cur) => {
        if (!ringing) return null;
        if (cur && cur.id === ringing.id) return ringing;
        return cur && list.some((c) => c.id === cur.id && c.my_status === 'ringing' && !['ended', 'declined', 'missed'].includes(String(c.status || '').toLowerCase()))
          ? cur
          : ringing;
      });
    }
    if (Array.isArray(fRes.data)) {
      setMutualFriends(fRes.data as MutualFriendWeb[]);
    }
  };

  const resetAccountUiState = () => {
    setUser(EMPTY_PROFILE);
    setOwnerModeration(null);
    setShowAppealModal(false);
    setShowDesktopMore(false);
    setRightFollowedHandles({});
    setSuggestedWhoToFollow([]);
    squadVoteSeqRef.current = {};
    setUserEmail('');
    setNotifPrefs(DEFAULT_NOTIFICATION_PREFS);
    setSettingsInitialSection(null);
    setPinnedPostId(null);
    setProfileViewUser(null);
    setProfileInitialEdit(false);
    setProfileInitialTab('posts');
    setOpenPulsePostId(null);
    setOpenSquadPostId(null);
    setOpenCommunityPageSlug(null);
    setChatInitialThreadId(null);
    setOpenMarketAssetId(null);
    setThreads([]);
    setNotifications([]);
    setPostDrafts([]);
    setScheduledPosts([]);
    setEditingDraft(null);
    setEditingScheduledPost(null);
    setComposeQuickOpts(null);
    setPulseNextCursorTs(null);
    setPulseNextCursorId(null);
    setPulseHasMore(false);
    hydratedUserIdRef.current = undefined;
    setStories([]);
    setSelfStory(null);
    setKzBalance(0);
    setMonetizationStatus(null);
    setLifetimeEarnedKz(0);
    setStreakCount(0);
    setClaimedToday(false);
    setWalletTxs([]);
    setBookmarkedComments([]);
    setSheet(null);
    setDrawerOpen(false);
    setShowSearch(false);
    setChatRoomOpen(false);
  };

  const openCommunityPage = (slug: string) => {
    const clean = slug.trim().toLowerCase();
    const norm = clean.startsWith('k/') ? clean : `k/${clean}`;
    setShowSearch(false);
    setProfileViewUser(null);
    setOpenPulsePostId(null);
    setOpenSquadPostId(null);
    setActiveTab('squads');
    setOpenCommunityPageSlug(norm);
  };

  const openProfileByHandle = (handle: string, fallbackName?: string, fallbackAvatarUrl?: string) => {
    const clean = handle.trim().replace(/^@+/, '').toLowerCase();
    if (!clean) return;
    setProfileInitialEdit(false);
    setProfileInitialTab('posts');
    if (user.handle && user.handle.toLowerCase() === clean) {
      setProfileViewUser(user);
      return;
    }
    const existing =
      posts.find((p) => p.author.handle.toLowerCase() === clean)?.author ||
      reels.find((r) => r.creator.handle.toLowerCase() === clean)?.creator;
    if (existing) {
      setProfileViewUser(existing);
    } else {
      setProfileViewUser({
        ...EMPTY_PROFILE,
        id: `u-${clean}`,
        name: fallbackName || clean,
        handle: clean,
        initials: (fallbackName || clean).slice(0, 2).toUpperCase(),
        avatarUrl: fallbackAvatarUrl,
        bannerUrl: undefined,
        campus,
      });
    }
    void fetchProfileByHandle(clean).then((fresh) => {
      if (fresh) {
        setProfileViewUser((cur) => (cur && cur.handle.toLowerCase() === clean ? fresh : cur));
      }
    });
  };

  const toggleJoinCommunityBySlug = async (slug: string) => {
    const norm = slug.toLowerCase().startsWith('k/') ? slug : `k/${slug}`;
    const target = communities.find((c) => c.slug.toLowerCase() === norm.toLowerCase());
    const nextJoined = !target?.joined;
    setCommunities((prev) =>
      prev.map((c) =>
        c.slug.toLowerCase() !== norm.toLowerCase()
          ? c
          : { ...c, joined: nextJoined, membersCount: Math.max(0, c.membersCount + (nextJoined ? 1 : -1)) },
      ),
    );
    setSquadPosts((prev) =>
      prev.map((p) => (p.community.toLowerCase() !== norm.toLowerCase() ? p : { ...p, joined: nextJoined })),
    );
    if (authUserId) {
      const res = nextJoined ? await joinCommunity(norm) : await leaveCommunity(norm);
      if (!res.ok) {
        setCommunities((prev) =>
          prev.map((c) =>
            c.slug.toLowerCase() !== norm.toLowerCase()
              ? c
              : { ...c, joined: !nextJoined, membersCount: target?.membersCount ?? c.membersCount },
          ),
        );
        setSquadPosts((prev) =>
          prev.map((p) => (p.community.toLowerCase() !== norm.toLowerCase() ? p : { ...p, joined: !nextJoined })),
        );
        showToast('Could not update membership');
        return;
      }
      if (typeof res.membersCount === 'number') {
        setCommunities((prev) =>
          prev.map((c) =>
            c.slug.toLowerCase() !== norm.toLowerCase() ? c : { ...c, membersCount: res.membersCount! },
          ),
        );
      }
    }
    showToast(nextJoined ? `Joined ${norm}` : `Left ${norm}`);
  };

  const hydrateLiveData = async (uid?: string | null, opts?: { force?: boolean }) => {
    const targetUid = uid ?? null;
    if (!opts?.force && hydrateInFlightRef.current && hydrateInFlightRef.current.uid === targetUid) {
      return hydrateInFlightRef.current.promise;
    }
    let runPromise: Promise<void> | null = null;
    runPromise = (async () => {
    try {
      const [data, commList, rSig, draftsList, schedList] = await Promise.all([
        fetchAllLiveData(uid || undefined),
        fetchCommunities(uid || undefined),
        uid ? fetchMyRankingSignals().catch(() => null) : Promise.resolve(null),
        uid ? listPostDrafts(uid).catch(() => []) : Promise.resolve([]),
        uid ? listMyScheduledPosts(uid).catch(() => []) : Promise.resolve([]),
      ]);
      if (rSig) {
        setRankingSignals(rSig);
        setRankingEpoch((n) => n + 1);
      }
      const blockedIds = rSig?.blockedUserIds;
      const hiddenIds = rSig?.hiddenPostIds;
      const visiblePosts = (blockedIds?.size || hiddenIds?.size)
        ? data.posts.filter((p) => !hiddenIds?.has(p.id) && !(p.author.id && blockedIds?.has(p.author.id)))
        : data.posts;
      const visibleSquads = hiddenIds?.size
        ? data.squadPosts.filter((s) => !hiddenIds.has(s.id))
        : data.squadPosts;
      const visibleReels = (blockedIds?.size || hiddenIds?.size)
        ? data.reels.filter((r) => !hiddenIds?.has(r.id) && !(r.creator.id && blockedIds?.has(r.creator.id)))
        : data.reels;
      if (uid) {
        setPostDrafts(draftsList);
        setScheduledPosts(schedList);
      }
      if (data.profile) {
        setUser(data.profile);
        const rawPin = (data.profile as any).pinnedPostId;
        if (rawPin !== undefined) setPinnedPostId(rawPin || null);
        const sessRes = await supabase.auth.getSession();
        const s = sessRes.data.session;
        if (s?.user?.id && s.access_token) {
          setSavedAccounts(
            upsertSavedWebAccount({
              userId: s.user.id,
              email: s.user.email || '',
              displayName: data.profile.name,
              handle: data.profile.handle,
              avatarUrl: data.profile.avatarUrl,
              accountTier: data.profile.subscriptionTier || (data.profile.isGov ? 'gov_school' : data.profile.verified ? 'premium' : 'free'),
              avatarShape: data.profile.avatarShape,
              affiliatedOrg: data.profile.affiliatedOrg,
              affiliatedOrgAvatarUrl: data.profile.affiliatedOrgAvatarUrl,
              accessToken: s.access_token,
              refreshToken: s.refresh_token || '',
            }),
          );
        }
      }
      if (uid) {
        void refreshCallsAndFriends();
        supabase.auth.getUser().then(({ data: authData }) => {
          if (authData?.user?.email) setUserEmail(authData.user.email);
        }).catch(() => {});
        supabase
          .from('profiles')
          .select('notification_preferences,ai_preferences,data_saver,theme_mode,created_at,verified_since')
          .eq('id', uid)
          .maybeSingle()
          .then(({ data: prof }) => {
            if (!prof) return;
            if (prof.notification_preferences && typeof prof.notification_preferences === 'object') {
              setNotifPrefs({ ...DEFAULT_NOTIFICATION_PREFS, ...(prof.notification_preferences as Partial<NotificationPrefs>) });
            }
            if (prof.ai_preferences && typeof prof.ai_preferences === 'object') {
              const ap = prof.ai_preferences as Record<string, boolean>;
              setAiSwitches((prev) => prev.map((sw) => (typeof ap[sw.key] === 'boolean' ? { ...sw, enabled: ap[sw.key] } : sw)));
            }
            if (typeof prof.data_saver === 'boolean') setDataSaver(prof.data_saver);
            let hasLocalTheme = false;
            try { hasLocalTheme = Boolean(window.localStorage.getItem('kruz_theme_mode')); } catch { /* ignore */ }
            if (!hasLocalTheme && (prof.theme_mode === 'dark' || prof.theme_mode === 'oled' || prof.theme_mode === 'light')) {
              setTheme(prof.theme_mode);
            }
            if (prof.created_at || prof.verified_since) {
              setUser((u) => ({
                ...u,
                joinedDate: prof.created_at ? new Date(prof.created_at).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' }) : u.joinedDate,
                verifiedSince: prof.verified_since ? new Date(prof.verified_since).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' }) : u.verifiedSince,
              }));
            }
          });
      }
      setPosts(visiblePosts);
      setPulseHasMore(visiblePosts.length >= 25);
      setSquadPosts(visibleSquads);
      setCommunities(commList);
      setReels(visibleReels);
      if (data.repostedReelNotes) setRepostedReelNotes(data.repostedReelNotes);
      const nextSelf = data.stories.find((s) => s.isSelf) || null;
      const nextOthers = data.stories.filter((s) => !s.isSelf);
      setSelfStory(nextSelf);
      setStories(nextOthers);
      if (uid) {
        void listBookmarkedComments(60).then(setBookmarkedComments);
      }
      void listFeedRepostedComments(20).then(setFeedRepostedComments);
      setSpaces(data.spaces);
      setThreads(data.threads);
      setMarketAssets(data.marketAssets);
      setWalletTxs(data.walletTxs);
      setNotifications(data.notifications);
      setKzBalance(data.kzBalance);
      setLifetimeEarnedKz(data.lifetimeEarnedKz);
      setStreakCount(data.streakCount);
      setClaimedToday(data.claimedToday);
      seedProfilesFromFeeds(data.posts, data.squadPosts, data.reels, data.threads);
      let nextMod: AccountModerationStatus | null = null;
      if (uid) {
        nextMod = await fetchMyModerationStatus();
        void fetchMyFollowingHandles();
        setOwnerModeration(nextMod);
        saveWebSnapshot(uid, {
          profile: data.profile || null,
          posts: data.posts,
          squadPosts: data.squadPosts,
          communities: commList,
          reels: data.reels,
          stories: data.stories,
          spaces: data.spaces,
          threads: data.threads,
          notifications: data.notifications,
          marketAssets: data.marketAssets,
          kzBalance: data.kzBalance,
          lifetimeEarnedKz: data.lifetimeEarnedKz,
          streakCount: data.streakCount,
          claimedToday: data.claimedToday,
          moderationStatus: nextMod,
        });
      } else {
        setOwnerModeration(null);
      }
    } catch {
      // Keep calm empty state if offline
    } finally {
      setIsHydratingFeed(false);
      if (hydrateInFlightRef.current?.promise === runPromise) {
        hydrateInFlightRef.current = null;
      }
    }
    })();
    hydrateInFlightRef.current = { uid: targetUid, promise: runPromise };
    return runPromise;
  };

  useEffect(() => {
    let active = true;
    const applySnap = (snap: ReturnType<typeof loadWebSnapshot>) => {
      if (!snap) return false;
      if (snap.profile) setUser(snap.profile);
      if (Array.isArray(snap.posts) && snap.posts.length) setPosts(snap.posts);
      if (Array.isArray(snap.squadPosts) && snap.squadPosts.length) setSquadPosts(snap.squadPosts);
      if (Array.isArray(snap.communities) && snap.communities.length) setCommunities(snap.communities);
      if (Array.isArray(snap.reels) && snap.reels.length) setReels(snap.reels);
      if (Array.isArray(snap.stories) && snap.stories.length) {
        setSelfStory(snap.stories.find((s) => s.isSelf) || null);
        setStories(snap.stories.filter((s) => !s.isSelf));
      }
      if (Array.isArray(snap.spaces) && snap.spaces.length) setSpaces(snap.spaces);
      if (Array.isArray(snap.threads) && snap.threads.length) setThreads(snap.threads);
      if (Array.isArray(snap.notifications) && snap.notifications.length) setNotifications(snap.notifications);
      if (Array.isArray(snap.marketAssets) && snap.marketAssets.length) setMarketAssets(snap.marketAssets);
      if (typeof snap.kzBalance === 'number') setKzBalance(snap.kzBalance);
      if (typeof snap.lifetimeEarnedKz === 'number') setLifetimeEarnedKz(snap.lifetimeEarnedKz);
      if (typeof snap.streakCount === 'number') setStreakCount(snap.streakCount);
      if (typeof snap.claimedToday === 'boolean') setClaimedToday(snap.claimedToday);
      if (snap.moderationStatus) setOwnerModeration(snap.moderationStatus);
      seedProfilesFromFeeds(snap.posts, snap.squadPosts, snap.reels, snap.threads);
      setIsHydratingFeed(false);
      return true;
    };
    const bootSnap = loadWebSnapshot(null);
    if (bootSnap?.profile?.id) applySnap(bootSnap);
    const resolvePostAuthOnboarding = async (uid: string) => {
      const state = await fetchMyOnboardingStateWeb();
      if (!active) return false;
      if (state && !state.onboarding_completed) {
        const seed: OAuthOnboardingSeed = {
          provider: state.provider === 'apple' ? 'apple' : 'google',
          email: state.email || '',
          fullName: state.display_name || '',
          avatarUrl: state.avatar_url || '',
          handle: state.handle || '',
        };
        setOauthOnboardingSeed(seed);
        setAuthStage((cur) => (cur && cur.startsWith('signup_') && cur !== 'signup_2' ? cur : 'signup_1'));
        setIsHydratingFeed(false);
        return false;
      }
      setOauthOnboardingSeed(null);
      setAuthStage(null);
      if (!bootSnap || bootSnap.profile?.id !== uid) {
        applySnap(loadWebSnapshot(uid));
      }
      if (hydratedUserIdRef.current !== uid) {
        hydratedUserIdRef.current = uid;
        void hydrateLiveData(uid);
      }
      return true;
    };
    supabase.auth.getSession().then(({ data }) => {
      if (!active) return;
      const uid = data.session?.user?.id ?? null;
      setAuthUserId(uid);
      if (uid) {
        void checkMyDeviceSession().then((sess) => {
          if (sess?.revoked) {
            clearUserCache(uid);
            void supabase.auth.signOut();
            setAuthUserId(null);
            setOauthOnboardingSeed(null);
            resetAccountUiState();
            setPosts([]);
            setSquadPosts([]);
            setReels([]);
            setMarketAssets([]);
            setAuthStage('welcome');
            showToast('This device was signed out from another session.');
          } else {
            void registerWebLoginSession(false);
          }
        });
        void resolvePostAuthOnboarding(uid);
      } else if (hydratedUserIdRef.current !== uid) {
        hydratedUserIdRef.current = uid;
        void hydrateLiveData(uid);
      }
    });
    const { data: sub } = supabase.auth.onAuthStateChange((event, session) => {
      if (event === 'PASSWORD_RECOVERY') {
        setResetTokenHash(null);
        setResetError(null);
        setResetLinkExpired(false);
        setShowResetPassword(true);
      }
      const uid = session?.user?.id ?? null;
      setAuthUserId(uid);
      if (event === 'SIGNED_IN' && uid) {
        void registerWebLoginSession(true);
        const curStage = authStageRef.current;
        if (!(curStage && curStage.startsWith('signup_') && !oauthSeedRef.current)) {
          void resolvePostAuthOnboarding(uid);
        }
        return;
      }
      if (event === 'INITIAL_SESSION' && hydratedUserIdRef.current === uid) return;
      if (event === 'TOKEN_REFRESHED') return;
      if (uid && hydratedUserIdRef.current !== uid) {
        hydratedUserIdRef.current = uid;
        void hydrateLiveData(uid);
      } else if (!uid && hydratedUserIdRef.current !== null) {
        hydratedUserIdRef.current = null;
      }
    });
    return () => {
      active = false;
      sub.subscription.unsubscribe();
    };
  }, []);

  const refreshMonetization = async () => {
    const status = await fetchMonetizationStatus();
    if (status) setMonetizationStatus(status);
  };

  useEffect(() => {
    if (!authUserId) return;
    void refreshMonetization();
    const qs = new URLSearchParams(window.location.search);
    const ref = qs.get('paystack_ref') || qs.get('reference') || qs.get('trxref');
    if (!ref) return;
    qs.delete('paystack_ref');
    qs.delete('reference');
    qs.delete('trxref');
    const nextSearch = qs.toString();
    window.history.replaceState({}, '', `${window.location.pathname}${nextSearch ? `?${nextSearch}` : ''}${window.location.hash}`);
    void verifyPaystackPayment(ref).then((res) => {
      if (res.ok && res.status === 'success') {
        showToast(res.purpose === 'creator_tip' ? 'Tip sent!' : 'Payment verified! Subscription activated.');
        void hydrateLiveData(authUserId);
        void refreshMonetization();
      } else {
        showToast(friendlyError(res.error, 'Payment verification pending.'));
      }
    });
  }, [authUserId]);

  useEffect(() => {
    if (!showAccountSwitcher) return;
    const ids = savedAccounts.map((a) => a.userId).filter((id) => isUuid(id));
    if (!ids.length) return;
    let cancelled = false;
    supabase
      .from('profiles')
      .select('id,display_name,handle,avatar_url,account_tier,avatar_shape,affiliated_org,affiliated_org_avatar_url')
      .in('id', ids)
      .then(({ data }) => {
        if (cancelled || !Array.isArray(data) || !data.length) return;
        const byId = new Map<string, any>(data.map((r: any) => [String(r.id), r]));
        let nextList = listSavedWebAccounts();
        for (const acc of nextList) {
          const r = byId.get(acc.userId);
          if (!r) continue;
          nextList = upsertSavedWebAccount({
            ...acc,
            displayName: r.display_name || acc.displayName,
            handle: r.handle || acc.handle,
            avatarUrl: r.avatar_url || undefined,
            accountTier: r.account_tier || acc.accountTier,
            avatarShape: r.avatar_shape === 'square' ? 'square' : 'circle',
            affiliatedOrg: r.affiliated_org || undefined,
            affiliatedOrgAvatarUrl: r.affiliated_org_avatar_url || undefined,
          });
        }
        setSavedAccounts(nextList);
      });
    return () => { cancelled = true; };
  }, [showAccountSwitcher]);

  // Supabase Realtime: instant updates for profile verification/affiliate, notifications, and incoming calls (no reload needed!)
  useEffect(() => {
    if (sheet !== 'notifications' || !authUserId) return;
    let active = true;
    void fetchNotificationsWeb(authUserId, 60).then((rows) => {
      if (active) setNotifications(mapNotificationRows(rows));
    });
    return () => {
      active = false;
    };
  }, [sheet, authUserId]);

  useEffect(() => {
    if (!authUserId) return;
    if (typeof Notification !== 'undefined' && Notification.permission === 'default') {
      void Notification.requestPermission().catch(() => {});
    }
    const channel = supabase
      .channel(`kruz-live-${authUserId}`)
      .on(
        'postgres_changes',
        { event: 'UPDATE', schema: 'public', table: 'profiles', filter: `id=eq.${authUserId}` },
        (payload) => {
          const row = payload.new as Record<string, any> | undefined;
          if (!row) return;
          setUser((prev) => ({ ...prev, ...mapProfileRow(row) }));
        },
      )
      .on(
        'postgres_changes',
        { event: 'INSERT', schema: 'public', table: 'notifications', filter: `user_id=eq.${authUserId}` },
        (payload) => {
          const row = payload.new as Record<string, any>;
          const nKind = String(row?.kind || 'system').toLowerCase();
          const nTitle = String(row?.title || 'Kruz');
          const nBody = String(row?.body || '');
          const nMeta = row?.metadata && typeof row.metadata === 'object' ? row.metadata : undefined;
          const isWalletTx = WALLET_NOTIFICATION_KINDS.has(nKind);
          const nextItem: NotificationItem = {
            id: String(row?.id || `live-${Date.now()}`),
            type: nKind as NotificationItem['type'],
            category: nKind === 'profile_visit' ? 'visit' : isWalletTx ? 'wallet' : 'social',
            actorName: nTitle,
            actorHandle: String(row?.metadata?.visitor_handle || row?.metadata?.follower_handle || ''),
            actorInitials: nTitle.slice(0, 2).toUpperCase() || 'K',
            actorColor: '#FF5A36',
            title: nTitle,
            body: nBody,
            timeAgo: 'now',
            read: false,
            actorId: row?.actor_id ? String(row.actor_id) : undefined,
            targetTab: (row?.target_tab || (isWalletTx ? 'wallet' : 'pulse')) as NotificationItem['targetTab'],
            targetPostId: row?.target_post_id ? String(row.target_post_id) : undefined,
            targetConversationId: row?.target_conversation_id ? String(row.target_conversation_id) : undefined,
            targetCommunitySlug: row?.target_community_slug ? String(row.target_community_slug) : undefined,
            metadata: nMeta,
          };
          setNotifications((prev) => (prev.some((x) => x.id === nextItem.id) ? prev : [nextItem, ...prev]));
          const isOtherDeviceLoginAlert =
            nKind === 'login_alert' &&
            String(nMeta?.device_key || '') !== getOrCreateWebDeviceKey();
          if (isOtherDeviceLoginAlert) {
            showToast(`New login detected: ${nBody || nTitle}`);
          }
          if (isOtherDeviceLoginAlert || allowsNotificationKind(nKind, notifPrefsRef.current)) {
            setLiveNotifBanner(nextItem);
            window.setTimeout(() => setLiveNotifBanner((cur) => (cur?.id === nextItem.id ? null : cur)), 4600);
            if (typeof Notification !== 'undefined' && Notification.permission === 'granted' && (document.hidden || isWalletTx)) {
              const showBrowserPush = () => {
                try {
                  new Notification(nTitle, { body: nBody, icon: '/icon-512.png', tag: nextItem.id });
                } catch {
                  // ignore browser restriction
                }
              };
              if ('serviceWorker' in navigator && navigator.serviceWorker.controller) {
                void navigator.serviceWorker.ready
                  .then((reg) => reg.showNotification(nTitle, { body: nBody, icon: '/icon-512.png', tag: nextItem.id }))
                  .catch(showBrowserPush);
              } else {
                showBrowserPush();
              }
            }
          }
          if (isWalletTx) void refreshMonetization();
        },
      )
      .on(
        'postgres_changes',
        { event: 'INSERT', schema: 'public', table: 'messages' },
        (payload) => {
          const row = payload.new as Record<string, any> | undefined;
          if (!row?.conversation_id) return;
          const convId = String(row.conversation_id);
          if (!threadsRef.current.some((t) => t.id === convId)) {
            void hydrateLiveData(authUserId, { force: true });
            return;
          }
          const senderId = String(row.sender_id || '');
          const isMe = senderId === authUserId;
          const msgId = String(row.id || `rt-${Date.now()}`);
          const textBody = String(row.body || '');
          const mediaUrl = row.media_url ? String(row.media_url) : undefined;
          const rawMediaType = row.media_type ? String(row.media_type).toLowerCase() : undefined;
          const isVoiceNote = Boolean(row.is_voice_note) || rawMediaType === 'audio' || rawMediaType === 'voice';
          const mediaType =
            rawMediaType === 'image' || rawMediaType === 'video' || rawMediaType === 'audio' || rawMediaType === 'gif'
              ? (rawMediaType as 'image' | 'video' | 'audio' | 'gif')
              : undefined;
          const att =
            row.attachment && typeof row.attachment === 'object'
              ? row.attachment
              : row.attachment_json && typeof row.attachment_json === 'object'
                ? row.attachment_json
                : undefined;
          const srRaw = row.story_reply && typeof row.story_reply === 'object' ? row.story_reply : null;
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
          const preview = isVoiceNote
            ? 'Voice note'
            : mediaType === 'gif'
              ? 'GIF'
              : mediaType === 'image'
                ? 'Photo'
                : mediaType === 'video'
                  ? 'Video'
                  : textBody || 'New message';
          const dbStatus = (row.status === 'seen' || row.status === 'delivered' || row.status === 'sent' ? row.status : 'sent') as 'sent' | 'delivered' | 'seen';
          const rowCreatedIso = row.created_at ? String(row.created_at) : new Date().toISOString();
          const rowTime = row.created_at ? new Date(row.created_at).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : 'now';
          if (!isMe && isUuid(convId) && !chatRoomOpenRef.current) {
            void markConversationDelivered(convId);
          }
          setThreads((prev) =>
            prev.map((t) => {
              if (t.id !== convId) return t;
              if (t.messages.some((m) => m.id === msgId)) return t;
              if (isMe) {
                const optIdx = t.messages.findIndex(
                  (m) => m.sender === 'me' && m.id.startsWith('m-') && m.text === textBody && Boolean(m.isVoiceNote) === isVoiceNote,
                );
                if (optIdx >= 0) {
                  const patched = t.messages.slice();
                  patched[optIdx] = {
                    ...patched[optIdx],
                    id: msgId,
                    createdAtIso: rowCreatedIso,
                    mediaUrl: mediaUrl || patched[optIdx].mediaUrl,
                    status: maxReceiptStatus(patched[optIdx].status, dbStatus),
                  };
                  return { ...t, messages: promoteOutgoingReceipts(patched) };
                }
              }
              const replyToId = row.reply_to_id ? String(row.reply_to_id) : '';
              const rTarget = replyToId ? t.messages.find((m) => m.id === replyToId) : undefined;
              const replyTo = rTarget
                ? {
                    author: rTarget.sender === 'me' ? 'You' : rTarget.senderName || t.name,
                    text: rTarget.text || (rTarget.isVoiceNote ? 'Voice note' : rTarget.mediaType === 'gif' ? 'GIF' : 'Message'),
                    messageId: rTarget.id,
                  }
                : undefined;
              return {
                ...t,
                subtitle: preview,
                lastTime: 'now', lastActivityAtMs: Date.now(),
                unread: isMe ? t.unread : t.unread + 1,
                messages: promoteOutgoingReceipts([
                  ...t.messages,
                  {
                    id: msgId,
                    sender: isMe ? 'me' : 'them',
                    senderId,
                    senderName: isMe ? user.name : t.name,
                    text: textBody,
                    time: rowTime,
                    createdAtIso: rowCreatedIso,
                    mediaUrl,
                    mediaType,
                    linkPreview: normalizeLinkPreview(row.link_preview_json),
                    isVoiceNote,
                    voiceDuration: row.voice_duration ? String(row.voice_duration) : undefined,
                    attachment: att,
                    storyReply,
                    replyTo,
                    status: dbStatus,
                  },
                ]),
              };
            }),
          );
        },
      )
      .on(
        'postgres_changes',
        { event: 'UPDATE', schema: 'public', table: 'messages' },
        (payload) => {
          const row = payload.new as Record<string, any> | undefined;
          if (!row?.id || !row?.conversation_id) return;
          const convId = String(row.conversation_id);
          const msgId = String(row.id);
          const unsent = Boolean(row.unsent_at);
          const nextStatus = (row.status === 'seen' || row.status === 'delivered' || row.status === 'sent' ? row.status : undefined) as 'sent' | 'delivered' | 'seen' | undefined;
          setThreads((prev) =>
            prev.map((t) => {
              if (t.id !== convId) return t;
              if (!t.messages.some((m) => m.id === msgId)) return t;
              return {
                ...t,
                messages: promoteOutgoingReceipts(
                  t.messages.map((m) => {
                    if (m.id !== msgId) return m;
                    return {
                      ...m,
                      text: unsent ? '' : (row.body !== undefined ? String(row.body || '') : m.text),
                      edited: Boolean(row.edited_at) || m.edited,
                      unsent: unsent || m.unsent,
                      status: nextStatus ? maxReceiptStatus(m.status, nextStatus) : m.status,
                    };
                  }),
                ),
              };
            }),
          );
        },
      )
      .on(
        'postgres_changes',
        { event: '*', schema: 'public', table: 'call_participants', filter: `user_id=eq.${authUserId}` },
        () => {
          void refreshCallsAndFriends();
        },
      )
      .on(
        'postgres_changes',
        { event: 'UPDATE', schema: 'public', table: 'calls' },
        (payload) => {
          const row = payload.new as Record<string, any> | undefined;
          const st = String(row?.status || '').toLowerCase();
          if (row?.id && ['ended', 'declined', 'missed'].includes(st)) {
            setIncomingCall((cur) => (cur?.id === row.id ? null : cur));
          }
          void refreshCallsAndFriends();
        },
      )
      .on(
        'postgres_changes',
        { event: 'UPDATE', schema: 'public', table: 'user_device_sessions', filter: `user_id=eq.${authUserId}` },
        (payload) => {
          const row = payload.new as Record<string, any> | undefined;
          if (!row) return;
          if (String(row.device_key || '') === getOrCreateWebDeviceKey() && String(row.status || '').toLowerCase() === 'revoked') {
            clearUserCache(authUserId);
            void supabase.auth.signOut();
            setAuthUserId(null);
            resetAccountUiState();
            setPosts([]);
            setSquadPosts([]);
            setReels([]);
            setMarketAssets([]);
            setAuthStage('welcome');
            showToast('This device was signed out from another session.');
          }
        },
      )
      .subscribe();
    return () => {
      void supabase.removeChannel(channel);
    };
  }, [authUserId]);

  const deepLinkHandledRef = useRef(false);

  useEffect(() => {
    if (deepLinkHandledRef.current) return;
    const rawPath = window.location.pathname || '/';
    const match = rawPath.match(/^\/(post|p|u|k|g)\/([^/?#]+)/i);
    if (!match) return;
    const kind = match[1].toLowerCase();
    const target = decodeURIComponent(match[2]).trim();
    if (!target) return;

    if (kind === 'post' || kind === 'p') {
      const hitPulse = posts.find((p) => p.id === target);
      if (hitPulse) {
        deepLinkHandledRef.current = true;
        setActiveTab('pulse');
        setOpenPulsePostId(hitPulse.id);
        return;
      }
      const hitSquad = squadPosts.find((s) => s.id === target);
      if (hitSquad) {
        deepLinkHandledRef.current = true;
        setActiveTab('squads');
        setOpenSquadPostId(hitSquad.id);
        return;
      }
      const hitReel = reels.find((r) => r.id === target);
      if (hitReel) {
        deepLinkHandledRef.current = true;
        setActiveTab('reels');
        return;
      }
      if (isUuid(target)) {
        deepLinkHandledRef.current = true;
        supabase
          .from('posts')
          .select('*,author:profiles!posts_author_id_fkey(*)')
          .eq('id', target)
          .is('deleted_at', null)
          .eq('status', 'published')
          .maybeSingle()
          .then(({ data: r }) => {
            if (!r) return;
            const a = (r as any).author || {};
            const aName = String(a.display_name || a.handle || 'Kruz User');
            const aHandle = String(a.handle || 'kruz_user');
            const aInit = aName.split(/\s+/).map((w) => w[0] || '').join('').slice(0, 2).toUpperCase() || 'K';
            if ((r as any).kind === 'squad') {
              setSquadPosts((prev) => prev.some((x) => x.id === r.id) ? prev : [{
                id: r.id,
                community: String(r.community_slug || 'k/general'),
                communityMono: String(r.community_slug || 'k/g').slice(2, 4).toUpperCase() || 'KG',
                communityColor: '#2C2C32',
                author: r.anonymous_mask ? 'Anonymous' : aHandle,
                campus: String(r.campus || 'ALL'),
                timeAgo: 'now',
                flair: String(r.flair || 'Discussion'),
                anonymousMask: Boolean(r.anonymous_mask),
                title: String(r.title || ''),
                body: String(r.body || ''),
                score: Number(r.upvotes_count || 0) - Number(r.downvotes_count || 0),
                userVote: 0,
                joined: false,
                commentCount: Number(r.replies_count || 0),
                comments: [],
              }, ...prev]);
              setActiveTab('squads');
              setOpenSquadPostId(r.id);
            } else if ((r as any).kind === 'reel') {
              setActiveTab('reels');
            } else {
              const mappedAuthor = mapProfileRow({ ...a, id: a.id || r.author_id });
              setPosts((prev) => prev.some((x) => x.id === r.id) ? prev : [{
                id: r.id,
                author: mappedAuthor,
                timeAgo: 'now',
                timestampFull: String(r.created_at || ''),
                category: 'for-you',
                body: String(r.body || ''),
                tags: [],
                mediaItems: Array.isArray(r.media_json) ? r.media_json.filter((m: any) => m?.url).map((m: any) => ({ url: m.url, type: m.type === 'video' ? 'video' : 'image' })) : [],
                views: Number(r.views_count || 0),
                likes: Number(r.likes_count || 0),
                reposts: Number(r.reposts_count || 0),
                replies: [],
              }, ...prev]);
              setActiveTab('pulse');
              setOpenPulsePostId(r.id);
            }
          });
      }
      return;
    }

    if (kind === 'u') {
      deepLinkHandledRef.current = true;
      const cleanHandle = target.replace(/^@+/, '').toLowerCase();
      const achMatch = rawPath.match(/^\/u\/[^/?#]+\/achievements(?:\/([^/?#]+))?/i);
      supabase
        .from('profiles')
        .select('*')
        .ilike('handle', cleanHandle)
        .maybeSingle()
        .then(({ data: prof }) => {
          if (prof) {
            setProfileViewUser(mapProfileRow(prof));
            setProfileInitialTab('posts');
          }
          if (achMatch) {
            const slug = achMatch[1] ? decodeURIComponent(achMatch[1]).trim() : null;
            setAchievementsView({ handle: cleanHandle, initialSlug: slug });
          }
        });
      return;
    }

    if (kind === 'k') {
      deepLinkHandledRef.current = true;
      openCommunityPage(target);
      return;
    }

    if (kind === 'g') {
      deepLinkHandledRef.current = true;
      setActiveTab('chat');
      showToast(`Group invite: ${target}`);
    }
  }, [posts, squadPosts, reels]);

  useEffect(() => {
    document.documentElement.setAttribute('data-theme', theme);
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) {
      meta.setAttribute('content', theme === 'light' ? '#F5F5F7' : theme === 'oled' ? '#12151C' : '#0C0C0E');
    }
  }, [theme]);

  useEffect(() => {
    const vv = window.visualViewport;
    const syncViewport = () => {
      const h = vv ? vv.height : window.innerHeight;
      document.documentElement.style.setProperty('--kruz-vh', `${Math.round(h)}px`);
      if (!vv) return;
      const kbdInset = Math.max(0, Math.round(window.innerHeight - vv.height - vv.offsetTop));
      document.documentElement.style.setProperty('--kruz-kbd-inset', `${kbdInset}px`);
      document.documentElement.style.setProperty('--kruz-vv-height', `${Math.round(vv.height)}px`);
      if (kbdInset > 80) {
        const ae = document.activeElement as HTMLElement | null;
        if (ae && (ae.tagName === 'INPUT' || ae.tagName === 'TEXTAREA' || ae.isContentEditable)) {
          window.setTimeout(() => ae.scrollIntoView({ block: 'nearest', behavior: 'smooth' }), 60);
        }
      }
    };
    syncViewport();
    vv?.addEventListener('resize', syncViewport);
    vv?.addEventListener('scroll', syncViewport);
    window.addEventListener('resize', syncViewport);
    return () => {
      vv?.removeEventListener('resize', syncViewport);
      vv?.removeEventListener('scroll', syncViewport);
      window.removeEventListener('resize', syncViewport);
    };
  }, []);

  const openDraftById = (draftId: string) => {
    const found = postDraftsRef.current.find((d) => d.id === draftId);
    if (found) {
      setEditingScheduledPost(null);
      setEditingDraft(found);
      setComposeMode(found.kind === 'squad' ? 'squad' : found.kind === 'reel' ? 'reel' : 'post');
      setSheet('compose');
      return;
    }
    if (authUserId) {
      void listPostDrafts(authUserId).then((rows) => {
        setPostDrafts(rows);
        const match = rows.find((d) => d.id === draftId);
        if (match) {
          setEditingScheduledPost(null);
          setEditingDraft(match);
          setComposeMode(match.kind === 'squad' ? 'squad' : match.kind === 'reel' ? 'reel' : 'post');
          setSheet('compose');
        } else {
          setShowDraftsModal('drafts');
        }
      });
    }
  };

  useEffect(() => {
    const qs = new URLSearchParams(window.location.search);
    const draftParam = qs.get('composeDraft');
    if (draftParam && authUserId) {
      qs.delete('composeDraft');
      const nextQs = qs.toString();
      window.history.replaceState({}, '', `${window.location.pathname}${nextQs ? `?${nextQs}` : ''}${window.location.hash}`);
      openDraftById(draftParam);
    }
  }, [authUserId, postDrafts.length]);

  useEffect(() => {
    if (typeof navigator === 'undefined' || !('serviceWorker' in navigator)) return;
    const onSwMsg = (e: MessageEvent) => {
      if (e.data?.type === 'KRUZ_NAVIGATE' && typeof e.data?.url === 'string') {
        try {
          const parsed = new URL(e.data.url, window.location.origin);
          const draftId = parsed.searchParams.get('composeDraft');
          if (draftId) openDraftById(draftId);
        } catch {
          // ignore invalid url
        }
      }
    };
    navigator.serviceWorker.addEventListener('message', onSwMsg);
    return () => navigator.serviceWorker.removeEventListener('message', onSwMsg);
  }, [authUserId]);

  const showToast = (msg: string) => {
    const trimmed = (msg || '').trim();
    if (!trimmed) return;
    const clean = sanitizeToastMessage(trimmed).trim();
    if (!clean) return;
    if (toastTimerRef.current !== null) {
      window.clearTimeout(toastTimerRef.current);
      toastTimerRef.current = null;
    }
    setToastMsg(clean);
    toastTimerRef.current = window.setTimeout(() => {
      toastTimerRef.current = null;
      setToastMsg(null);
    }, 3000);
  };

  const handleSetReelRepost = (
    reelId: string,
    active: boolean,
    note?: string | null,
    openNoteSheetOnRepost = false,
  ) => {
    const wasActive = Object.prototype.hasOwnProperty.call(repostedReelNotes, reelId);
    const prevNote = repostedReelNotes[reelId];
    const target = reels.find((r) => r.id === reelId);
    const prevReposts = target?.reposts ?? 0;
    const prevShares = target?.shares ?? 0;
    const countDelta = active && !wasActive ? 1 : !active && wasActive ? -1 : 0;

    setRepostedReelNotes((prev) => {
      const next = { ...prev };
      if (active) {
        next[reelId] = note !== undefined ? (note ?? '') : (prev[reelId] ?? '');
      } else {
        delete next[reelId];
      }
      return next;
    });
    if (countDelta !== 0) {
      setReels((prev) =>
        prev.map((r) =>
          r.id === reelId
            ? {
                ...r,
                reposts: Math.max(0, r.reposts + countDelta),
                shares: Math.max(0, r.shares + countDelta),
              }
            : r,
        ),
      );
    }
    if (active && openNoteSheetOnRepost) {
      setRepostNoteReelId(reelId);
    }
    if (!isUuid(reelId)) return;
    void setPostRepost(reelId, active, note).then((res) => {
      if (res.ok) {
        setRepostedReelNotes((prev) => {
          const next = { ...prev };
          if (res.active) {
            next[reelId] = res.note ?? '';
          } else {
            delete next[reelId];
          }
          return next;
        });
        if (typeof res.repostsCount === 'number') {
          const exactCount = Math.max(0, res.repostsCount);
          setReels((prev) =>
            prev.map((r) => (r.id === reelId ? { ...r, reposts: exactCount, shares: exactCount } : r)),
          );
        }
      } else {
        setRepostedReelNotes((prev) => {
          const next = { ...prev };
          if (wasActive) {
            next[reelId] = prevNote ?? '';
          } else {
            delete next[reelId];
          }
          return next;
        });
        setReels((prev) =>
          prev.map((r) =>
            r.id === reelId ? { ...r, reposts: prevReposts, shares: prevShares } : r,
          ),
        );
        showToast(res.message || 'Could not update repost');
      }
    });
  };

  const shareFriends: ShareFriendContact[] = threads.slice(0, 20).map((t) => ({
    userId: t.peerUserId || t.id,
    name: t.name,
    handle: t.peerHandle || t.name.toLowerCase().replace(/[^a-z0-9]+/g, '_'),
    initials: t.initials,
    color: t.accentColor,
    avatarUrl: t.avatarUrl,
    isSquare: t.avatarShape === 'square',
    verified: t.verified,
    isOrg: t.avatarShape === 'square',
    conversationId: t.id,
  }));

  const sendSharedItemToFriend = async (friend: ShareFriendContact, attachment: ChatAttachment, previewText: string) => {
    if (!authUserId) {
      showToast('Sign in to send messages');
      return;
    }
    let cid = friend.conversationId && isUuid(friend.conversationId) ? friend.conversationId : undefined;
    if (!cid && friend.userId && isUuid(friend.userId)) {
      const { data } = await supabase.rpc('start_or_get_dm', { p_other_user_id: friend.userId });
      if (data && isUuid(String(data))) cid = String(data);
    }
    if (!cid) {
      showToast(`Could not message ${friend.name}`);
      return;
    }
    const res = await sendMessage(cid, authUserId, '', null, { attachment: attachment as Record<string, any> });
    const msgObj = {
      id: res?.id || `m-sh-${Date.now()}`,
      sender: 'me' as const,
      senderName: user.name,
      text: '',
      time: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
      attachment,
      status: 'sent' as const,
    };
    setThreads((prev) =>
      prev.map((t) => (t.id !== cid ? t : { ...t, subtitle: previewText, lastTime: 'now', lastActivityAtMs: Date.now(), messages: [...t.messages, msgObj] })),
    );
    showToast(`Sent to ${friend.name}`);
  };

  const openContentTarget = async (
    rawPostId: string,
    rawCommentId?: string | null,
    rawKind?: 'pulse' | 'squad' | 'reel' | string | null,
    rawSlug?: string | null,
  ) => {
    const postId = String(rawPostId || '').trim();
    const commentId = rawCommentId ? String(rawCommentId).trim() : null;
    if (!postId) return;
    setProfileViewUser(null);
    setShowSearch(false);
    setSheet(null);
    setLightbox(null);

    const hasPulseReply = (list: any[], target: string): boolean =>
      list.some((r) => r.id === target || (r.replies?.length ? hasPulseReply(r.replies, target) : false));
    const hasSquadComment = (list: any[], target: string): boolean =>
      list.some((c) => c.id === target || (c.children?.length ? hasSquadComment(c.children, target) : false));
    const hasReelComment = (list: any[], target: string): boolean =>
      list.some((c) => c.id === target || (c.replies?.length ? c.replies.some((rep: any) => rep.id === target) : false));

    const routeLocal = (resolvedKind: 'pulse' | 'squad' | 'reel', slug?: string | null) => {
      setCommentFocusNonce((n) => n + 1);
      if (resolvedKind === 'reel') {
        setActiveTab('reels');
        setOpenReelId(postId);
        setOpenReelComments(Boolean(commentId));
        setOpenReelCommentId(commentId);
      } else if (resolvedKind === 'squad') {
        if (slug) openCommunityPage(slug);
        else setActiveTab('squads');
        setOpenSquadPostId(postId);
        setOpenSquadCommentId(commentId);
      } else {
        setActiveTab('pulse');
        setOpenPulsePostId(postId);
        setOpenPulseCommentId(commentId);
      }
    };

    const localPulse = findThreadRootForPost(posts, postId);
    const localSquad = squadPosts.find((s) => s.id === postId);
    const localReel = reels.find((r) => r.id === postId);
    const needFetch = localReel
      ? Boolean(commentId && !hasReelComment(localReel.comments || [], commentId))
      : localSquad
        ? Boolean(commentId && !hasSquadComment(localSquad.comments || [], commentId))
        : localPulse
          ? Boolean(commentId && !hasPulseReply(localPulse.replies || [], commentId))
          : true;

    if (!needFetch) {
      routeLocal(
        localReel ? 'reel' : localSquad ? 'squad' : 'pulse',
        rawSlug || localSquad?.community,
      );
      return;
    }

    if (isUuid(postId)) {
      const fetched = await fetchSinglePostByIdWithComments(postId, authUserId);
      if (!fetched) {
        setUnavailablePostReason('not_found');
        return;
      }
      const rawDel = (fetched as any)?.pulse?.isDeleted || (fetched as any)?.squad?.isDeleted;
      if (rawDel) {
        setUnavailablePostReason(resolveTombstoneReason((fetched as any)?.pulse?.deletedReason || (fetched as any)?.squad?.deletedReason));
        return;
      }
      if (fetched.kind === 'reel' && fetched.reel) {
        setReels((prev) =>
          prev.some((r) => r.id === postId)
            ? prev.map((r) => (r.id === postId ? fetched.reel! : r))
            : [fetched.reel!, ...prev],
        );
      } else if (fetched.kind === 'squad' && fetched.squad) {
        setSquadPosts((prev) =>
          prev.some((s) => s.id === postId)
            ? prev.map((s) => (s.id === postId ? fetched.squad! : s))
            : [fetched.squad!, ...prev],
        );
      } else if (fetched.pulse) {
        setPosts((prev) =>
          prev.some((p) => p.id === postId)
            ? prev.map((p) => (p.id === postId ? fetched.pulse! : p))
            : [...prev, fetched.pulse!],
        );
      }
      routeLocal(fetched.kind, fetched.communitySlug || rawSlug);
      return;
    }

    routeLocal(
      rawKind === 'reel' || rawKind === 'squad' ? rawKind : 'pulse',
      rawSlug,
    );
  };

  const openQuotedPostTarget = (quoted: NonNullable<PulsePost['quotedPost']>) => {
    const postId = quoted.parentPostId || quoted.id || '';
    const commentId = quoted.isComment && quoted.parentPostId ? quoted.id || null : null;
    void openContentTarget(postId, commentId, quoted.parentPostKind, quoted.parentCommunitySlug);
  };

  const handleSelectNotificationTarget = (n: NotificationItem) => {
    setNotifications((prev) => prev.map((item) => (item.id === n.id ? { ...item, read: true } : item)));
    if (authUserId) void markNotificationsReadWeb(n.id);
    setLiveNotifBanner(null);
    setSheet(null);
    setProfileViewUser(null);
    setProfileInitialVerifiedSheet(false);
    const txRoute = resolveNotificationRoute(n);
    if (txRoute.kind === 'compose_draft') {
      openDraftById(txRoute.draftId || '');
    } else if (txRoute.kind === 'verified') {
      setProfileInitialEdit(false);
      setProfileInitialTab('posts');
      setProfileInitialVerifiedSheet(true);
      setProfileViewUser(user);
    } else if (txRoute.kind === 'wallet') {
      setWalletInitialSection(txRoute.walletSection || 'cash');
      setSheet('wallet');
    } else if (txRoute.kind === 'pulse' && txRoute.postId) {
      setActiveTab('pulse');
      setOpenPulsePostId(txRoute.postId);
    } else if (['message', 'message_reaction', 'pinned_message', 'group_join'].includes(n.type)) {
      const exact = n.targetConversationId || threads.find((t) => (n.actorId && t.peerUserId === n.actorId) || (n.actorHandle && t.peerHandle?.toLowerCase() === n.actorHandle.toLowerCase()))?.id;
      if (exact) {
        setChatInitialThreadId(exact);
        setActiveTab('chat');
      } else if (n.actorId && authUserId && isUuid(n.actorId)) {
        void supabase.rpc('start_or_get_dm', { p_other_user_id: n.actorId }).then(({ data }) => {
          if (data) setChatInitialThreadId(String(data));
          setActiveTab('chat');
        });
      } else {
        setActiveTab('chat');
      }
    } else if (n.type === 'story_like') {
      if (selfStory && selfStory.slides.length > 0) {
        setOpenStorySlideId(null);
        setOpenStoryIdx(-1);
      } else {
        setProfileInitialEdit(false);
        setProfileInitialTab('posts');
        setProfileViewUser(user);
      }
    } else if (n.type === 'call' || n.type === 'missed_call') {
      void refreshCallsAndFriends();
      setShowCallsHub(true);
    } else if (n.type === 'game' || n.targetTab === 'games') {
      const meta = (n.metadata && typeof n.metadata === 'object') ? n.metadata : {};
      const sid = String((meta as Record<string, unknown>).game_session_id || (meta as Record<string, unknown>).session_id || '').trim();
      if (sid) {
        setShowGamesHub(false);
        setActiveGlobalGameId(sid);
      } else {
        setShowGamesHub(true);
      }
    } else if (n.type === 'achievement') {
      const targetHandle = user.handle || '';
      if (targetHandle) {
        setAchievementsView({ handle: targetHandle, initialSlug: null });
      }
    } else if (n.type === 'verification' || n.type === 'affiliate') {
      setProfileInitialEdit(false);
      setProfileInitialTab('posts');
      setProfileInitialVerifiedSheet(true);
      setProfileViewUser(user);
    } else if ((n.type === 'follow' || n.type === 'profile_visit') && n.actorHandle) {
      openProfileByHandle(n.actorHandle, n.actorName, n.actorAvatarUrl);
    } else if (n.type === 'space' || n.type === 'live') {
      const targetSp = spaces.find((s) => s.postId && s.postId === n.targetPostId)
        || spaces.find((s) => s.status === 'live' || s.isLive)
        || spaces[0];
      if (targetSp) {
        setSpaceInitialExpanded(true);
        setActiveSpace(targetSp);
      } else {
        setActiveTab('pulse');
        setExpandSpacesNonce((x) => x + 1);
      }
    } else if (n.targetTab === 'vibe') {
      setActiveTab('vibe');
    } else if (n.targetTab === 'reels') {
      if (n.targetPostId) {
        void openContentTarget(n.targetPostId, n.targetCommentId || n.metadata?.comment_id || null, 'reel');
      } else {
        setActiveTab('reels');
      }
    } else if (n.targetTab === 'squads' || n.type === 'community_join') {
      if (n.targetPostId) {
        void openContentTarget(n.targetPostId, n.targetCommentId || n.metadata?.comment_id || null, 'squad', n.targetCommunitySlug);
      } else {
        if (n.targetCommunitySlug) openCommunityPage(n.targetCommunitySlug);
        else setActiveTab('squads');
      }
    } else if (n.targetCommunitySlug) {
      openCommunityPage(n.targetCommunitySlug);
    } else if (n.targetTab === 'chat') {
      setActiveTab('chat');
    } else if (n.targetPostId) {
      void openContentTarget(n.targetPostId, n.targetCommentId || n.metadata?.comment_id || null, n.targetTab, n.targetCommunitySlug);
    } else if (n.actorHandle) {
      openProfileByHandle(n.actorHandle, n.actorName, n.actorAvatarUrl);
    } else {
      setActiveTab('pulse');
    }
  };

  const deletePostEverywhere = (postId: string) => {
    setPosts((prev) =>
      removePulseOrThreadChild(prev, postId).map((p) =>
        p.quotedPost?.id === postId
          ? {
              ...p,
              quotedPost: {
                ...p.quotedPost,
                isDeleted: true,
                deletedReason: 'author',
                body: '',
                mediaItems: [],
                avatarUrl: undefined,
              },
            }
          : p,
      ),
    );
    setSquadPosts((prev) => prev.filter((s) => s.id !== postId));
    setReels((prev) => prev.filter((r) => r.id !== postId));
    setOpenPulsePostId((cur) => (cur === postId ? null : cur));
    setOpenSquadPostId((cur) => (cur === postId ? null : cur));
    if (authUserId && isUuid(postId)) {
      void supabase.rpc('delete_own_post', { p_post_id: postId }).then(({ error }) => {
        if (error) showToast(friendlyError(error, 'Could not delete post'));
      });
    }
    showToast('Post deleted');
  };

  const handlePost = async (mode: 'pulse' | 'squad' | 'reel', payload: Record<string, any>) => {
    if (!authUserId) return;
    const finalPayload: Record<string, any> = { ...payload };
    if (finalPayload.scheduled_for) {
      finalPayload.status = 'scheduled';
    }
    if (Array.isArray(finalPayload.media_json) && finalPayload.media_json.length > 0) {
      const uploaded: Array<{ url: string; type: string }> = [];
      for (const item of finalPayload.media_json) {
        let u = String(item?.url || '');
        const t = item?.type === 'video' ? 'video' : 'image';
        if (u && (u.startsWith('blob:') || u.startsWith('data:'))) {
          try {
            const resp = await fetch(u);
            const blob = await resp.blob();
            const ext = t === 'video' ? (blob.type.includes('webm') ? 'webm' : 'mp4') : (blob.type.includes('png') ? 'png' : 'jpg');
            const file = new File([blob], `media_${Date.now()}.${ext}`, { type: blob.type || (t === 'video' ? 'video/mp4' : 'image/jpeg') });
            const folder = mode === 'reel' ? 'reels' : mode === 'squad' ? 'squads' : 'posts';
            const pubUrl = await uploadKruzMedia(authUserId, file, folder);
            if (pubUrl) u = pubUrl;
          } catch {
            // keep original if fetch fails
          }
        }
        if (u) uploaded.push({ url: u, type: t });
      }
      finalPayload.media_json = uploaded;
    }
    const { data, error } = await supabase
      .from('posts')
      .insert({
        author_id: authUserId,
        kind: mode,
        campus,
        ...finalPayload,
      })
      .select('id')
      .maybeSingle();
    if (error) showToast(friendlyError(error, 'Could not sync post'));
    return data?.id as string | undefined;
  };

  const handleLoadMorePulse = async () => {
    if (loadingMorePulse || !pulseHasMore) return;
    setLoadingMorePulse(true);
    try {
      const page = await fetchFeedPage({
        kind: 'pulse',
        tab: 'for-you',
        campus,
        cursorTs: pulseNextCursorTs,
        cursorId: pulseNextCursorId,
        limit: 30,
      });
      if (page.items.length > 0) {
        setPosts((prev) => {
          const seen = new Set(prev.map((p) => p.id));
          const extra = page.items.filter((p) => !seen.has(p.id));
          return extra.length ? [...prev, ...extra] : prev;
        });
      }
      setPulseNextCursorTs(page.nextCursorTs);
      setPulseNextCursorId(page.nextCursorId);
      setPulseHasMore(page.hasMore);
    } finally {
      setLoadingMorePulse(false);
    }
  };

  const handleSaveDraft = async (draftPatch: Partial<PostDraftItem> & { id?: string }) => {
    if (!authUserId) {
      showToast('Sign in to save drafts');
      return null;
    }
    const saved = await upsertPostDraft(authUserId, draftPatch);
    if (saved) {
      setPostDrafts((prev) => {
        const idx = prev.findIndex((d) => d.id === saved.id);
        if (idx >= 0) return prev.map((d) => (d.id === saved.id ? saved : d));
        return [saved, ...prev];
      });
      showToast(saved.reminder_at ? 'Draft & reminder saved' : 'Draft saved');
    } else {
      showToast('Could not save draft');
    }
    return saved;
  };

  const handleDeleteDraft = async (draftId: string) => {
    if (!authUserId) return;
    const prev = postDrafts;
    setPostDrafts((cur) => cur.filter((d) => d.id !== draftId));
    const ok = await deletePostDraft(draftId, authUserId);
    if (!ok) {
      setPostDrafts(prev);
      showToast('Could not delete draft');
      return;
    }
    showToast('Draft deleted');
  };

  const handleSetDraftReminder = async (draft: PostDraftItem, reminderAtIso: string | null) => {
    if (!authUserId) return;
    const saved = await upsertPostDraft(authUserId, { ...draft, reminder_at: reminderAtIso });
    if (saved) {
      setPostDrafts((prev) => prev.map((d) => (d.id === saved.id ? saved : d)));
      showToast(reminderAtIso ? 'Reminder scheduled' : 'Reminder cleared');
    }
  };

  const handleEditDraft = (draft: PostDraftItem) => {
    setShowDraftsModal(null);
    setEditingScheduledPost(null);
    setEditingDraft(draft);
    setComposeMode(draft.kind === 'squad' ? 'squad' : draft.kind === 'reel' ? 'reel' : 'post');
    setSheet('compose');
  };

  const handleEditScheduled = (sp: ScheduledPostItem) => {
    setShowDraftsModal(null);
    setEditingDraft(null);
    setEditingScheduledPost(sp);
    setComposeMode(sp.kind === 'squad' ? 'squad' : sp.kind === 'reel' ? 'reel' : 'post');
    setSheet('compose');
  };

  const handleUpdateScheduled = async (
    postId: string,
    patch: {
      body: string;
      title?: string | null;
      scheduledFor?: string | null;
      mediaJson?: PostMediaItem[];
      pollJson?: any;
      replyPolicy?: string;
      communitySlug?: string | null;
      flair?: string | null;
      linkPreviewJson?: import('./utils/linkPreview').LinkPreviewData | null;
      clearLinkPreview?: boolean;
      threadItems?: Array<{ id?: string; text: string; media_items: PostMediaItem[] }> | null;
    },
  ) => {
    const res = await updateOwnScheduledPost({ postId, ...patch });
    if (!res.ok) {
      showToast(res.error || 'Could not update scheduled post');
      return;
    }
    if (authUserId) void listMyScheduledPosts(authUserId).then(setScheduledPosts);
    showToast('Scheduled post updated');
  };

  const handlePublishScheduledNow = async (sp: ScheduledPostItem) => {
    const res = await publishScheduledPostNow(sp.id);
    if (!res.ok) {
      showToast(res.error || 'Could not publish scheduled post');
      return;
    }
    setScheduledPosts((prev) => prev.filter((x) => x.id !== sp.id));
    if (authUserId) void hydrateLiveData(authUserId, { force: true });
    showToast('Published now');
  };

  const handleDeleteScheduled = async (postId: string) => {
    const prev = scheduledPosts;
    setScheduledPosts((cur) => cur.filter((x) => x.id !== postId));
    const ok = await deleteOwnScheduledPost(postId);
    if (!ok) {
      setScheduledPosts(prev);
      showToast('Could not delete scheduled post');
      return;
    }
    showToast('Scheduled post deleted');
  };

  const syncEngagement = (postId: string, kind: 'like' | 'repost' | 'bookmark', active: boolean) => {
    if (!authUserId || !isUuid(postId)) return;
    void togglePostEngagementDetailed(postId, kind).then((res) => {
      if (res.ok) return;
      if (res.code === 'POST_DELETED' || res.code === 'POST_NOT_FOUND') {
        setPosts((prev) =>
          removePulseOrThreadChild(prev, postId).map((p) =>
            p.quotedPost?.id === postId
              ? { ...p, quotedPost: { ...p.quotedPost, isDeleted: true, deletedReason: (res.deletedReason as any) || 'author', body: '', mediaItems: [] } }
              : p,
          ),
        );
        setSquadPosts((prev) => prev.filter((s) => s.id !== postId));
        setReels((prev) => prev.filter((r) => r.id !== postId));
        showToast(res.message || 'This post is no longer available.');
        return;
      }
      // Roll back optimistic state on transient error
      setPosts((prev) =>
        prev.map((p) => {
          if (p.id !== postId) return p;
          if (kind === 'like') return { ...p, liked: !active, likes: Math.max(0, p.likes + (active ? -1 : 1)) };
          if (kind === 'repost') return { ...p, reposted: !active, reposts: Math.max(0, p.reposts + (active ? -1 : 1)) };
          return { ...p, bookmarked: !active };
        }),
      );
    });
  };

  const isUuid = (id: string) => /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id);

  const cycleCampus = () => {
    setShowCampusPicker(true);
  };

  const handleCrosspostSquad = (source: SquadPost, targetCommunity: string, targetColor: string) => {
    const tNorm = targetCommunity.toLowerCase();
    const commIcon = communities.find((c) => c.slug.toLowerCase() === tNorm || c.slug.toLowerCase() === `k/${tNorm}`)?.avatarUrl;
    const isOrg = Boolean(user.subscriptionTier?.startsWith('org_') || user.avatarShape === 'square');
    const copy: SquadPost = {
      id: `sq-xp-${Date.now()}`,
      community: targetCommunity,
      communityColor: targetColor,
      communityAvatarUrl: commIcon,
      author: user.handle,
      authorAvatarUrl: user.avatarUrl,
      authorAvatarShape: user.avatarShape,
      authorVerified: user.verified,
      authorIsOrg: isOrg,
      authorIsGov: user.isGov,
      affiliatedOrg: user.affiliatedOrg,
      affiliatedOrgAvatarUrl: user.affiliatedOrgAvatarUrl,
      campus,
      timeAgo: 'now',
      flair: source.flair,
      title: source.title,
      body: source.body,
      imageUrl: source.imageUrl,
      mediaItems: source.mediaItems,
      score: 1,
      replyCount: 0,
      userVote: 1,
      joined: true,
      anonymousMask: false,
      comments: [],
      crosspostSourceId: source.id,
      crosspostOriginCommunity: source.community,
      crosspostOriginAuthor: source.author,
    };
    setSquadPosts((prev) => [
      copy,
      ...prev.map((s) => (s.id === source.id ? { ...s, crosspostedTo: targetCommunity } : s)),
    ]);
    showToast(`Crossposted to ${targetCommunity}`);
  };

  const handleUncrosspostSquad = (target: SquadPost) => {
    const sourceId = target.crosspostSourceId ?? target.id;
    const removedCommunity = target.crosspostedTo ?? target.community;
    const removedIds = new Set(
      squadPosts
        .filter((s) => s.crosspostSourceId === sourceId || (target.crosspostSourceId && s.id === target.id))
        .map((s) => s.id),
    );
    setSquadPosts((prev) =>
      prev
        .filter((s) => !removedIds.has(s.id))
        .map((s) => (s.id === sourceId ? { ...s, crosspostedTo: undefined } : s)),
    );
    if (openSquadPostId && removedIds.has(openSquadPostId)) {
      setOpenSquadPostId(null);
    }
    showToast(`Removed crosspost from ${removedCommunity}`);
  };

  const cycleTheme = () => {
    const order: ThemeMode[] = ['dark', 'oled', 'light'];
    const next = order[(order.indexOf(theme) + 1) % order.length];
    setTheme(next);
    try { window.localStorage.setItem('kruz_theme_mode', next); } catch { /* ignore */ }
    showToast(`Theme: ${next === 'dark' ? 'Black' : next === 'oled' ? 'Dim' : 'Light'}`);
  };

  const updateSpaceAcrossState = (sid: string, fn: (sp: AudioSpace) => AudioSpace) => {
    setSpaces((prev) => prev.map((s) => (s.id === sid ? fn(s) : s)));
    setPosts((prev) => prev.map((p) => (p.space?.id === sid ? { ...p, space: fn(p.space) } : p)));
    setActiveSpace((cur) => (cur && cur.id === sid ? fn(cur) : cur));
  };

  const handleJoinSpace = (sp: AudioSpace) => {
    setSpaceInitialExpanded(true);
    setActiveSpace(sp);
    if (authUserId && isUuid(sp.id)) {
      void joinSpace(sp.id).then((res) => {
        if (res.ok && typeof res.listenersCount === 'number') {
          updateSpaceAcrossState(sp.id, (cur) => ({
            ...cur,
            listeners: res.listenersCount!,
            peakListeners: Math.max(cur.peakListeners ?? 0, res.peakListeners ?? res.listenersCount!),
          }));
        }
      });
    }
  };

  const handleStartScheduledSpace = (sp: AudioSpace) => {
    updateSpaceAcrossState(sp.id, (cur) => ({ ...cur, status: 'live', isLive: true, listeners: Math.max(1, cur.listeners) }));
    setSpaceInitialExpanded(true);
    setActiveSpace({ ...sp, status: 'live', isLive: true, listeners: Math.max(1, sp.listeners) });
    if (authUserId && isUuid(sp.id)) {
      void startScheduledSpace(sp.id);
    }
    showToast('Space is now live');
  };

  const handleEndSpace = async (sp: AudioSpace) => {
    updateSpaceAcrossState(sp.id, (cur) => ({ ...cur, status: 'ended', isLive: false, listeners: 0 }));
    setActiveSpace((cur) => (cur?.id === sp.id ? null : cur));
    setSpaceInitialExpanded(false);
    if (authUserId && isUuid(sp.id)) {
      await endSpace(sp.id);
    }
    showToast('Space ended');
  };

  const handleLeaveSpace = () => {
    const cur = activeSpace;
    setActiveSpace(null);
    setSpaceInitialExpanded(false);
    if (cur && authUserId && isUuid(cur.id)) {
      void leaveSpace(cur.id).then((res) => {
        if (res.ok && typeof res.listenersCount === 'number') {
          updateSpaceAcrossState(cur.id, (s) => ({ ...s, listeners: res.listenersCount! }));
        }
      });
    }
  };

  const handleToggleSpaceReminder = (sp: AudioSpace) => {
    const nextRem = !sp.reminded;
    updateSpaceAcrossState(sp.id, (cur) => ({
      ...cur,
      reminded: nextRem,
      remindersCount: Math.max(0, (cur.remindersCount ?? 0) + (nextRem ? 1 : -1)),
    }));
    if (authUserId && isUuid(sp.id)) {
      void toggleSpaceReminder(sp.id).then((res) => {
        if (res.ok) {
          updateSpaceAcrossState(sp.id, (cur) => ({
            ...cur,
            reminded: Boolean(res.reminded),
            remindersCount: typeof res.remindersCount === 'number' ? res.remindersCount : cur.remindersCount,
          }));
        }
      });
    }
    showToast(nextRem ? 'Reminder set for Space' : 'Reminder removed');
  };

  const handleCreateSpace = async (args: {
    title: string;
    topic: string;
    scheduledForIso: string | null;
    recordSpace: boolean;
    postBody: string | null;
  }) => {
    setShowCreateSpace(false);
    if (!authUserId) {
      showToast('Sign in to host a Space');
      return;
    }
    const { data: created, error: createErr } = await createSpace({ ...args, campus });
    if (!created?.id) {
      showToast(friendlyError(createErr, 'Could not start Space. Please try again.'));
      return;
    }
    const isLiveNow = !args.scheduledForIso;
    const mapped = mapSpaceRow({
      ...created,
      host: {
        id: authUserId,
        display_name: user.name,
        handle: user.handle,
        avatar_url: user.avatarUrl,
        account_tier: user.subscriptionTier || 'free',
        avatar_shape: user.avatarShape,
        affiliated_org: user.affiliatedOrg,
        affiliated_org_avatar_url: user.affiliatedOrgAvatarUrl,
      },
    });
    setSpaces((prev) => [mapped, ...prev.filter((s) => s.id !== mapped.id)]);
    if (mapped.postId) {
      setPosts((prev) => [
        {
          id: mapped.postId!,
          author: { ...user, campus },
          timeAgo: 'now',
          timestampFull: 'Just now',
          category: 'for-you',
          body: args.postBody || (isLiveNow ? `Live now on Kruz Spaces: ${args.title}` : `Scheduled a Kruz Space: ${args.title}`),
          tags: [],
          space: mapped,
          views: 1,
          likes: 0,
          reposts: 0,
          replies: [],
        },
        ...prev,
      ]);
    }
    if (isLiveNow) {
      setSpaceInitialExpanded(true);
      setActiveSpace(mapped);
    }
    showToast(isLiveNow ? "You're live!" : 'Space scheduled');
  };

  const handleTradeMarket = (
    assetId: string,
    side: 'buy' | 'sell',
    shares: number,
    kzDelta: number,
    newSupply: number,
  ) => {
    setMarketAssets((prev) =>
      prev.map((a) =>
        a.id !== assetId
          ? a
          : {
              ...a,
              sharesSupply: newSupply,
              volumeKz: a.volumeKz + Math.abs(kzDelta),
              ownedShares: side === 'buy' ? a.ownedShares + shares : Math.max(0, a.ownedShares - shares),
              avgEntryKz:
                side === 'buy' && a.ownedShares === 0
                  ? Math.abs(kzDelta) / Math.max(0.01, shares)
                  : a.avgEntryKz,
            },
      ),
    );
    setKzBalance((b) => Math.max(0, b + kzDelta));
    const rawPostId = assetId.startsWith('pm-') ? assetId.slice(3) : assetId;
    if (authUserId && isUuid(rawPostId)) {
      const idemKey = `web-${authUserId}-${rawPostId}-${Date.now()}`;
      void supabase.rpc('execute_kz_trade_v2', {
        p_post_id: rawPostId,
        p_side: side,
        p_amount_kz: side === 'buy' ? Number(Math.abs(kzDelta).toFixed(2)) : null,
        p_shares_to_sell: side === 'sell' ? Number(shares.toFixed(6)) : null,
        p_idempotency_key: idemKey,
      }).then(({ data, error }) => {
        if (error) {
          showToast(friendlyError(error, 'Trade could not be completed.'));
          return;
        }
        if (data && typeof data === 'object') {
          const r = data as Record<string, any>;
          if (typeof r.new_balance_kz === 'number') setKzBalance(r.new_balance_kz);
          if (typeof r.owned_shares === 'number') {
            setMarketAssets((prev) =>
              prev.map((a) =>
                a.id !== assetId
                  ? a
                  : {
                      ...a,
                      ownedShares: Number(r.owned_shares),
                      holders: Number(r.holders_count ?? a.holders),
                    },
              ),
            );
          }
        }
      });
    }
  };

  const handleSendTraderChat = (assetId: string, text: string) => {
    setMarketAssets((prev) =>
      prev.map((a) =>
        a.id !== assetId
          ? a
          : {
              ...a,
              traderChat: [
                ...a.traderChat,
                {
                  id: `tc-${Date.now()}`,
                  author: user.name,
                  handle: user.handle,
                  initials: user.initials,
                  avatarUrl: user.avatarUrl,
                  avatarShape: user.avatarShape,
                  color: user.accentColor,
                  text,
                  time: 'now',
                  shares: a.ownedShares,
                  pnlPct: 0,
                },
              ],
            },
      ),
    );
  };

  const openMarketForPulsePost = (post: PulsePost) => {
    const firstMedia = post.mediaItems?.[0];
    const isOrg = Boolean(post.author.subscriptionTier?.startsWith('org_') || post.author.avatarShape === 'square');
    const resolvedMedia = post.mediaItems?.length ? post.mediaItems : post.imageUrl ? [{ url: post.imageUrl, type: 'image' as const }] : [];
    const existing = marketAssets.find(
      (a) => a.id === `pm-${post.id}` || a.id === post.id,
    );
    if (existing) {
      const refreshed: PostMarketAsset = {
        ...existing,
        postSnippet: post.body,
        authorName: post.author.name,
        authorHandle: post.author.handle,
        authorInitials: post.author.initials,
        authorAvatarUrl: post.author.avatarUrl || existing.authorAvatarUrl,
        authorIsSquare: isOrg && post.author.avatarShape === 'square',
        authorColor: post.author.accentColor,
        authorTier: post.author.subscriptionTier || (post.author.isGov ? 'gov_school' : post.author.verified ? 'premium' : 'free'),
        affiliatedOrg: post.author.affiliatedOrg,
        affiliatedOrgAvatarUrl: post.author.affiliatedOrgAvatarUrl,
        views: Math.max(existing.views, post.views),
        mediaUrl: firstMedia?.url || post.imageUrl,
        mediaItems: resolvedMedia,
        thumbnailUrl: firstMedia?.thumbnailUrl,
        mediaCount: resolvedMedia.length,
        isVideo: firstMedia?.type === 'video',
        videoDurationLabel: firstMedia?.durationLabel || '',
        postKind: 'pulse',
      };
      setMarketAssets((prev) => prev.map((a) => (a.id === existing.id ? refreshed : a)));
      setOpenMarketAssetId(refreshed.id);
      return;
    }
    const newAsset: PostMarketAsset = {
      id: `pm-${post.id}`,
      ticker: post.author.handle.toUpperCase().slice(0, 4) || 'POST',
      postSnippet: post.body,
      authorName: post.author.name,
      authorHandle: post.author.handle,
      authorInitials: post.author.initials,
      authorAvatarUrl: post.author.avatarUrl,
      authorIsSquare: isOrg && post.author.avatarShape === 'square',
      authorColor: post.author.accentColor,
      authorTier: post.author.subscriptionTier || (post.author.isGov ? 'gov_school' : post.author.verified ? 'premium' : 'free'),
      affiliatedOrg: post.author.affiliatedOrg,
      affiliatedOrgAvatarUrl: post.author.affiliatedOrgAvatarUrl,
      campus: post.author.campus,
      sharesSupply: 0,
      heatScore: 0,
      ageHours: 0,
      priceFloorKz: 0.1,
      change24hPct: 0,
      volumeKz: 0,
      holders: 0,
      ownedShares: 0,
      avgEntryKz: 0,
      sparkline: [],
      views: post.views,
      category: 'campus',
      mediaUrl: firstMedia?.url || post.imageUrl,
      mediaItems: resolvedMedia,
      thumbnailUrl: firstMedia?.thumbnailUrl,
      mediaCount: resolvedMedia.length,
      isVideo: firstMedia?.type === 'video',
      videoDurationLabel: firstMedia?.durationLabel || '',
      postKind: 'pulse',
      traderChat: [],
    };
    setMarketAssets((prev) => [newAsset, ...prev]);
    setOpenMarketAssetId(newAsset.id);
  };

  const openMarketForSquadPost = (sq: SquadPost) => {
    const firstMedia = sq.mediaItems?.[0];
    const cleanHandle = sq.author.replace(/^u\//, '').replace(/^@/, '');
    const knownPost = !sq.anonymousMask ? posts.find((p) => p.author.handle.toLowerCase() === cleanHandle.toLowerCase()) : undefined;
    const isOrg = !sq.anonymousMask && Boolean(sq.authorIsOrg || knownPost?.author.subscriptionTier?.startsWith('org_'));
    const isGov = !sq.anonymousMask && Boolean(sq.authorIsGov || knownPost?.author.isGov);
    const isVerified = !sq.anonymousMask && Boolean(sq.authorVerified || knownPost?.author.verified);
    const tier: SubscriptionTier = isGov ? 'gov_school' : isOrg ? 'org_starter' : isVerified ? 'premium' : 'free';
    const resolvedMedia = sq.mediaItems?.length ? sq.mediaItems : sq.imageUrl ? [{ url: sq.imageUrl, type: 'image' as const }] : [];
    const resolvedSnippet = sq.body ? `${sq.title}\n${sq.body}` : sq.title;
    const existing = marketAssets.find((a) => a.id === `pm-${sq.id}`);
    if (existing) {
      const refreshed: PostMarketAsset = {
        ...existing,
        postSnippet: resolvedSnippet,
        authorName: sq.anonymousMask ? 'Anonymous' : (knownPost?.author.name || cleanHandle),
        authorHandle: sq.anonymousMask ? 'anonymous' : cleanHandle,
        authorInitials: sq.anonymousMask ? 'AN' : cleanHandle.slice(0, 2).toUpperCase(),
        authorAvatarUrl: sq.anonymousMask ? undefined : (sq.authorAvatarUrl || knownPost?.author.avatarUrl || existing.authorAvatarUrl),
        authorIsSquare: !sq.anonymousMask && isOrg && (sq.authorAvatarShape === 'square' || knownPost?.author.avatarShape === 'square'),
        authorColor: sq.anonymousMask ? '#2E323B' : (knownPost?.author.accentColor || sq.communityColor || '#2E323B'),
        authorTier: tier,
        affiliatedOrg: sq.anonymousMask ? undefined : (sq.affiliatedOrg || knownPost?.author.affiliatedOrg),
        affiliatedOrgAvatarUrl: sq.anonymousMask ? undefined : (sq.affiliatedOrgAvatarUrl || knownPost?.author.affiliatedOrgAvatarUrl),
        mediaUrl: firstMedia?.url || sq.imageUrl,
        mediaItems: resolvedMedia,
        thumbnailUrl: firstMedia?.thumbnailUrl,
        mediaCount: resolvedMedia.length,
        isVideo: firstMedia?.type === 'video',
        videoDurationLabel: firstMedia?.durationLabel || '',
        postKind: 'squad',
      };
      setMarketAssets((prev) => prev.map((a) => (a.id === existing.id ? refreshed : a)));
      setOpenMarketAssetId(refreshed.id);
      return;
    }
    const newAsset: PostMarketAsset = {
      id: `pm-${sq.id}`,
      ticker: cleanHandle.toUpperCase().slice(0, 4) || 'POST',
      postSnippet: resolvedSnippet,
      authorName: sq.anonymousMask ? 'Anonymous' : (knownPost?.author.name || cleanHandle),
      authorHandle: sq.anonymousMask ? 'anonymous' : cleanHandle,
      authorInitials: sq.anonymousMask ? 'AN' : cleanHandle.slice(0, 2).toUpperCase(),
      authorAvatarUrl: sq.anonymousMask ? undefined : (sq.authorAvatarUrl || knownPost?.author.avatarUrl),
      authorIsSquare: !sq.anonymousMask && isOrg && (sq.authorAvatarShape === 'square' || knownPost?.author.avatarShape === 'square'),
      authorColor: sq.anonymousMask ? '#2E323B' : (knownPost?.author.accentColor || sq.communityColor || '#2E323B'),
      authorTier: tier,
      affiliatedOrg: sq.anonymousMask ? undefined : (sq.affiliatedOrg || knownPost?.author.affiliatedOrg),
      affiliatedOrgAvatarUrl: sq.anonymousMask ? undefined : (sq.affiliatedOrgAvatarUrl || knownPost?.author.affiliatedOrgAvatarUrl),
      campus: sq.campus,
      sharesSupply: 0,
      heatScore: 0,
      ageHours: 0,
      priceFloorKz: 0.1,
      change24hPct: 0,
      volumeKz: 0,
      holders: 0,
      ownedShares: 0,
      avgEntryKz: 0,
      sparkline: [],
      views: 0,
      category: 'campus',
      mediaUrl: firstMedia?.url || sq.imageUrl,
      mediaItems: resolvedMedia,
      thumbnailUrl: firstMedia?.thumbnailUrl,
      mediaCount: resolvedMedia.length,
      isVideo: firstMedia?.type === 'video',
      videoDurationLabel: firstMedia?.durationLabel || '',
      postKind: 'squad',
      traderChat: [],
    };
    setMarketAssets((prev) => [newAsset, ...prev]);
    setOpenMarketAssetId(newAsset.id);
  };

  const openMarketForReel = (reel: ReelItem) => {
    const isOrg = Boolean(reel.creator.subscriptionTier?.startsWith('org_') || reel.creator.avatarShape === 'square');
    const resolvedMedia = (reel.videoUrl || reel.videoPosterUrl || reel.thumbnailUrl)
      ? [{ url: (reel.videoUrl || reel.videoPosterUrl || reel.thumbnailUrl)!, type: (reel.videoUrl ? 'video' : 'image') as 'video' | 'image', thumbnailUrl: reel.thumbnailUrl || reel.videoPosterUrl }]
      : [];
    const existing = marketAssets.find((a) => a.id === `pm-${reel.id}`);
    if (existing) {
      const refreshed: PostMarketAsset = {
        ...existing,
        postSnippet: reel.caption,
        authorName: reel.creator.name,
        authorHandle: reel.creator.handle,
        authorInitials: reel.creator.initials,
        authorAvatarUrl: reel.creator.avatarUrl || existing.authorAvatarUrl,
        authorIsSquare: isOrg && reel.creator.avatarShape === 'square',
        authorColor: reel.creator.accentColor,
        authorTier: reel.creator.subscriptionTier || (reel.creator.isGov ? 'gov_school' : reel.creator.verified ? 'premium' : 'free'),
        affiliatedOrg: reel.creator.affiliatedOrg,
        affiliatedOrgAvatarUrl: reel.creator.affiliatedOrgAvatarUrl,
        mediaUrl: reel.videoUrl || reel.videoPosterUrl || reel.thumbnailUrl,
        mediaItems: resolvedMedia,
        thumbnailUrl: reel.thumbnailUrl || reel.videoPosterUrl,
        mediaCount: resolvedMedia.length,
        isVideo: true,
        postKind: 'reel',
      };
      setMarketAssets((prev) => prev.map((a) => (a.id === existing.id ? refreshed : a)));
      setOpenMarketAssetId(refreshed.id);
      return;
    }
    const newAsset: PostMarketAsset = {
      id: `pm-${reel.id}`,
      ticker: reel.creator.handle.toUpperCase().slice(0, 4) || 'REEL',
      postSnippet: reel.caption,
      authorName: reel.creator.name,
      authorHandle: reel.creator.handle,
      authorInitials: reel.creator.initials,
      authorAvatarUrl: reel.creator.avatarUrl,
      authorIsSquare: isOrg && reel.creator.avatarShape === 'square',
      authorColor: reel.creator.accentColor,
      authorTier: reel.creator.subscriptionTier || (reel.creator.isGov ? 'gov_school' : reel.creator.verified ? 'premium' : 'free'),
      affiliatedOrg: reel.creator.affiliatedOrg,
      affiliatedOrgAvatarUrl: reel.creator.affiliatedOrgAvatarUrl,
      campus: reel.creator.campus,
      sharesSupply: 0,
      heatScore: 0,
      ageHours: 0,
      priceFloorKz: 0.1,
      change24hPct: 0,
      volumeKz: 0,
      holders: 0,
      ownedShares: 0,
      avgEntryKz: 0,
      sparkline: [],
      views: 0,
      category: 'trending',
      mediaUrl: reel.videoUrl || reel.videoPosterUrl || reel.thumbnailUrl,
      mediaItems: resolvedMedia,
      thumbnailUrl: reel.thumbnailUrl || reel.videoPosterUrl,
      mediaCount: resolvedMedia.length,
      isVideo: true,
      videoDurationLabel: '',
      postKind: 'reel',
      traderChat: [],
    };
    setMarketAssets((prev) => [newAsset, ...prev]);
    setOpenMarketAssetId(newAsset.id);
  };

  const unreadMessages = threads.reduce((acc, t) => acc + t.unread, 0);
  const unreadNotifs = notifications.filter((n) => !n.read).length;
  const bookmarkedCount =
    posts.filter((p) => p.bookmarked).length +
    squadPosts.filter((s) => s.bookmarked).length +
    reels.filter((r) => r.bookmarked).length +
    bookmarkedComments.length;

  const isFullBleed = !profileViewUser && (activeTab === 'reels' || activeTab === 'vibe');
  const [isMobileViewport, setIsMobileViewport] = useState<boolean>(() =>
    typeof window !== 'undefined' ? window.innerWidth < 768 : true,
  );
  useEffect(() => {
    if (typeof window === 'undefined' || !window.matchMedia) return;
    const mq = window.matchMedia('(max-width: 767px)');
    const sync = () => setIsMobileViewport(mq.matches);
    sync();
    mq.addEventListener?.('change', sync);
    return () => mq.removeEventListener?.('change', sync);
  }, []);

  const isThreadOpen =
    !profileViewUser &&
    ((activeTab === 'pulse' && Boolean(openPulsePostId)) ||
      (activeTab === 'squads' && (Boolean(openSquadPostId) || Boolean(openCommunityPageSlug))));
  const showTopBar = !profileViewUser && !isFullBleed && !isThreadOpen && activeTab !== 'chat';
  const isChatRoomOpen = !profileViewUser && activeTab === 'chat' && chatRoomOpen;
  const showBottomBar = !isThreadOpen && !isChatRoomOpen;
  const autoHideChrome =
    !profileViewUser && !isFullBleed && !isThreadOpen && (activeTab === 'pulse' || activeTab === 'squads');
  const autoHideBottomBar = autoHideChrome || Boolean(profileViewUser && !isThreadOpen && !isChatRoomOpen);
  const drawerAllowed =
    isMobileViewport &&
    !authStage &&
    !profileViewUser &&
    !isThreadOpen &&
    !sheet &&
    !showSearch &&
    !showStoryComposer &&
    openStoryIdx === null &&
    (activeTab === 'pulse' || activeTab === 'squads' || (activeTab === 'chat' && !chatRoomOpen));
  const drawerSwipeRef = useRef<{ startX: number; startY: number } | null>(null);
  const statusTimersRef = useRef<number[]>([]);

  useEffect(() => {
    if (!drawerAllowed && drawerOpen) {
      setDrawerOpen(false);
    }
  }, [drawerAllowed, drawerOpen]);

  useEffect(() => () => {
    statusTimersRef.current.forEach((id) => window.clearTimeout(id));
    statusTimersRef.current = [];
  }, []);

  useEffect(() => {
    resetChrome();
  }, [activeTab, openPulsePostId, openSquadPostId, profileViewUser, drawerOpen, resetChrome]);

  const updateReplyTree = (list: PostReply[], replyId: string, updater: (r: PostReply) => PostReply): PostReply[] =>
    list.map((r) => {
      if (r.id === replyId) return updater(r);
      if (r.replies?.length) return { ...r, replies: updateReplyTree(r.replies, replyId, updater) };
      return r;
    });

  const appendReplyTree = (list: PostReply[], parentId: string, entry: PostReply): PostReply[] =>
    list.map((r) => {
      if (r.id === parentId) return { ...r, replies: [...(r.replies ?? []), entry] };
      if (r.replies?.length) return { ...r, replies: appendReplyTree(r.replies, parentId, entry) };
      return r;
    });

  const updateSquadCommentTree = (list: SquadComment[], commentId: string, updater: (c: SquadComment) => SquadComment): SquadComment[] =>
    list.map((c) => {
      if (c.id === commentId) return updater(c);
      if (c.children?.length) return { ...c, children: updateSquadCommentTree(c.children, commentId, updater) };
      return c;
    });

  const openCommentQuote = (snap: NonNullable<PulsePost['quotedPost']>) => {
    setQuotedPostForCompose({
      id: snap.id || `qc-${Date.now()}`,
      author: {
        id: snap.id || '',
        name: snap.authorName,
        handle: snap.handle,
        campus: snap.campus,
        department: '',
        level: '',
        initials: snap.initials,
        avatarUrl: snap.avatarUrl,
        accentColor: snap.accentColor,
        avatarShape: snap.avatarShape || 'circle',
        verified: Boolean(snap.verified),
        isGov: Boolean(snap.isGov),
        kycVerified: false,
        affiliatedOrg: snap.affiliatedOrg,
        affiliatedOrgAvatarUrl: snap.affiliatedOrgAvatarUrl,
        bio: '',
        followers: 0,
        following: 0,
      },
      timeAgo: snap.timeAgo || '',
      body: snap.body,
      category: 'for-you',
      tags: [],
      views: 0,
      likes: 0,
      reposts: 0,
      replies: [],
      imageUrl: snap.imageUrl,
      mediaItems: snap.mediaItems,
      quotedPost: { ...snap, isComment: true },
    });
    setComposeMode('post');
    setSheet('compose');
  };

  const openComposer = (defaultMode: 'post' | 'reel' | 'squad') => {
    setComposeMode(defaultMode);
    setSheet('compose');
  };

  const handleStartConversationCall = async (thread: ChatThread, callType: 'voice' | 'video') => {
    if (!authUserId) {
      showToast('Sign in to start a call');
      return;
    }
    let convId: string | null = isUuid(thread.id) ? thread.id : null;
    if (!convId && thread.peerUserId && isUuid(thread.peerUserId)) {
      const { data: dmId } = await supabase.rpc('start_or_get_dm', { p_other_user_id: thread.peerUserId });
      if (dmId && isUuid(String(dmId))) convId = String(dmId);
    }
    const inviteeIds = !convId && thread.peerUserId && isUuid(thread.peerUserId) ? [thread.peerUserId] : [];
    const { data, error } = await supabase.rpc('create_call', {
      p_call_type: callType,
      p_title: thread.name,
      p_invitee_ids: inviteeIds,
      p_scheduled_for: null,
      p_conversation_id: convId,
    });
    if (error) {
      showToast(friendlyError(error, 'Could not start call.'));
      return;
    }
    await refreshCallsAndFriends();
    if (data?.id) {
      const cRes = await supabase.rpc('list_my_calls');
      const found = Array.isArray(cRes.data)
        ? (cRes.data as CallRecordWeb[]).find((c) => c.id === data.id)
        : null;
      if (found) {
        setActiveCall(found);
      } else {
        setActiveCall({
          id: String(data.id),
          host_id: authUserId,
          call_type: callType,
          mode: thread.type === 'group' ? 'group' : 'direct',
          title: thread.name,
          status: 'ringing',
          invite_code: String(data.invite_code || ''),
          conversation_id: convId,
          group_name: thread.type === 'group' ? thread.name : null,
          group_avatar_url: thread.type === 'group' ? thread.avatarUrl || null : null,
          my_status: 'joined',
          my_role: 'host',
          participants: thread.peerUserId
            ? [
                {
                  user_id: thread.peerUserId,
                  role: 'participant',
                  status: 'ringing',
                  display_name: thread.name,
                  handle: thread.peerHandle || thread.name,
                  avatar_url: thread.avatarUrl || null,
                },
              ]
            : [],
        });
      }
    }
  };

  const isWideStage =
    !authStage &&
    (showCallsHub ||
      sheet === 'wallet' ||
      sheet === 'creator-studio' ||
      sheet === 'post-market' ||
      sheet === 'analytics' ||
      sheet === 'premium' ||
      sheet === 'premium-org' ||
      (!profileViewUser && (activeTab === 'chat' || activeTab === 'reels' || activeTab === 'vibe')));

  const isViewportLocked =
    !authStage &&
    (Boolean(showSearch) ||
      sheet === 'notifications' ||
      sheet === 'bookmarks' ||
      sheet === 'wallet' ||
      sheet === 'settings' ||
      sheet === 'creator-studio' ||
      sheet === 'post-market' ||
      sheet === 'analytics' ||
      sheet === 'premium' ||
      sheet === 'premium-org' ||
      Boolean(achievementsView) ||
      (!profileViewUser && (activeTab === 'chat' || activeTab === 'reels' || activeTab === 'vibe' || showCallsHub || isThreadOpen || Boolean(openCommunityPageSlug))));

  useEffect(() => {
    if (typeof window === 'undefined') return;
    if (profileViewUser && window.location.pathname.startsWith('/post/')) {
      window.history.replaceState({}, '', `/u/${profileViewUser.handle.replace(/^@+/, '')}`);
    } else if (!isThreadOpen && window.location.pathname.startsWith('/post/') && !openPulsePostId && !openSquadPostId) {
      window.history.replaceState({}, '', '/');
    }
  }, [profileViewUser, isThreadOpen, openPulsePostId, openSquadPostId]);

  const submitDesktopSearch = (rawQuery: string) => {
    const q = rawQuery.trim();
    setShowCallsHub(false);
    setSheet(null);
    setSearchInitialTab('top');
    setSearchInitialQuery(q);
    setShowSearch(true);
  };

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const { data: sugRows } = await supabase.rpc('get_suggested_creators', { p_limit: MAX_WHO_TO_FOLLOW });
        if (!active || !Array.isArray(sugRows) || sugRows.length === 0) return;
        const preFol: Record<string, boolean> = {};
        const mapped = sugRows.map((u: any) => {
          const name = String(u.display_name || u.handle || 'Kruz User');
          const handle = String(u.handle || 'kruz_user');
          const tier = String(u.account_tier || 'free');
          if (u.is_following && handle) preFol[handle.toLowerCase()] = true;
          const shape = (tier.startsWith('org_') && u.avatar_shape === 'square') ? 'square' : 'circle';
          return {
            id: String(u.id || handle),
            name,
            handle,
            campus: String(u.campus || 'ALL'),
            department: '',
            level: '',
            initials: name.split(/\s+/).map((w: string) => w[0] || '').join('').slice(0, 2).toUpperCase() || 'K',
            avatarUrl: u.avatar_url || undefined,
            accentColor: '#FF4F04',
            avatarShape: shape as 'circle' | 'square',
            verified: Boolean(u.verified || (tier !== 'free' && tier !== '')),
            isGov: tier === 'gov_school',
            kycVerified: false,
            subscriptionTier: tier as UserProfile['subscriptionTier'],
            affiliatedOrg: u.affiliated_org || undefined,
            affiliatedOrgAvatarUrl: u.affiliated_org_avatar_url || undefined,
            bio: String(u.bio || ''),
            followers: Number(u.followers_count || 0),
            following: 0,
            isFeatured: Boolean(u.is_featured),
          };
        });
        if (Object.keys(preFol).length > 0) {
          setRightFollowedHandles((prev) => ({ ...preFol, ...prev }));
        }
        setSuggestedWhoToFollow(buildWhoToFollowList(mapped, user.handle, MAX_WHO_TO_FOLLOW));
      } catch {
        // non-fatal
      }
    })();
    return () => {
      active = false;
    };
  }, [authUserId, user.handle]);

  const whoToFollow: UserProfile[] = (() => {
    if (suggestedWhoToFollow.length > 0) {
      return buildWhoToFollowList(suggestedWhoToFollow, user.handle, MAX_WHO_TO_FOLLOW);
    }
    const candidates: (UserProfile & { isFeatured?: boolean })[] = [];
    posts.forEach((p) => {
      if (p.author && p.author.accountStatus !== 'suspended' && !p.author.isBanned) {
        candidates.push(p.author);
      }
    });
    reels.forEach((r) => {
      if (r.creator && r.creator.accountStatus !== 'suspended' && !r.creator.isBanned) {
        candidates.push(r.creator);
      }
    });
    return buildWhoToFollowList(candidates, user.handle, MAX_WHO_TO_FOLLOW);
  })();

  const activeLiveSpace = spaces.find((s) => s.status === 'live' || s.isLive) || spaces.find((s) => s.status === 'scheduled') || null;
  const draftsScheduledCount = postDrafts.length + scheduledPosts.length;
  const desktopTrending = useMemo(() => {
    const counts = new Map<string, { label: string; query: string; count: number; sub: string }>();
    const bump = (label: string, query: string, sub: string) => {
      const k = label.toLowerCase();
      const prev = counts.get(k);
      if (prev) prev.count += 1;
      else counts.set(k, { label, query, count: 1, sub });
    };
    posts.forEach((p) => {
      const tags = p.body.match(/#[a-zA-Z0-9_]{2,30}/g) || [];
      tags.forEach((t) => bump(t, t, `${p.author.campus || campus} · Trending`));
      if (p.topic) bump(p.topic, p.topic, 'Topic');
    });
    squadPosts.forEach((s) => {
      if (s.community) bump(s.community, s.community, `${s.campus || campus} · Squad`);
    });
    return Array.from(counts.values())
      .sort((a, b) => b.count - a.count)
      .slice(0, 4);
  }, [posts, squadPosts, campus]);

  const topMarketMovers = useMemo(
    () =>
      [...marketAssets]
        .sort((a, b) => {
          const volDiff = (b.volume24hKz ?? 0) - (a.volume24hKz ?? 0);
          if (volDiff !== 0) return volDiff;
          const activeDiff = (b.sharesSupply > 0 ? 1 : 0) - (a.sharesSupply > 0 ? 1 : 0);
          if (activeDiff !== 0) return activeDiff;
          const chgDiff = Math.abs(b.change24hPct) - Math.abs(a.change24hPct);
          if (chgDiff !== 0) return chgDiff;
          return b.volumeKz - a.volumeKz;
        })
        .slice(0, 3),
    [marketAssets],
  );

  return (
    <div className={`app-outer ${authStage ? 'is-auth-stage' : ''} ${authStage === 'welcome' ? 'is-auth-welcome' : ''} ${isViewportLocked ? 'is-viewport-locked' : ''}`}>
      {authStage && (
        <section className="desktop-auth-hero" aria-hidden="true">
          <div className="desktop-auth-hero-inner">
            <KruzOfficialLogo size={240} radius={52} className="desktop-auth-mascot" />
            <div className="desktop-auth-wordmark">
              kruz<span style={{ color: '#FF4F04' }}>.</span>
            </div>
            <p className="desktop-auth-tagline">Your crowd, all right here.</p>
          </div>
        </section>
      )}
      {!authStage && (
        <aside className="desktop-rail-left" aria-label="Primary navigation">
          <div style={{ display: 'flex', flexDirection: 'column', gap: 4, flex: 1, minHeight: 0 }}>
            <button
              type="button"
              className="desktop-brand-btn"
              onClick={() => { setShowDesktopMore(false); setShowCallsHub(false); setShowSearch(false); setSheet(null); setProfileViewUser(null); setOpenPulsePostId(null); setActiveTab('pulse'); }}
              aria-label="Kruz Home"
            >
              <KruzOfficialLogo size={32} radius={9} />
              <span className="desktop-nav-label kruz-wordmark">
                kruz<span className="kruz-wordmark-dot">.</span>
              </span>
            </button>
            {[
              { id: 'pulse', label: 'Home', icon: House, active: !profileViewUser && !showCallsHub && !showSearch && !sheet && activeTab === 'pulse', onClick: () => { setShowDesktopMore(false); setShowCallsHub(false); setShowSearch(false); setSheet(null); setProfileViewUser(null); setOpenPulsePostId(null); setActiveTab('pulse'); } },
              { id: 'search', label: 'Explore', icon: MagnifyingGlass, active: showSearch, onClick: () => { setShowDesktopMore(false); setShowCallsHub(false); setSheet(null); setSearchInitialTab('top'); setSearchInitialQuery(''); setShowSearch(true); } },
              { id: 'notifs', label: 'Notifications', icon: Bell, badge: unreadNotifs, active: sheet === 'notifications', onClick: () => { setShowDesktopMore(false); setShowCallsHub(false); setShowSearch(false); setSheet('notifications'); } },
              { id: 'chat', label: 'Messages', icon: ChatCircle, badge: unreadMessages, active: !profileViewUser && !showCallsHub && !showSearch && !sheet && activeTab === 'chat', onClick: () => { setShowDesktopMore(false); setShowCallsHub(false); setShowSearch(false); setSheet(null); setProfileViewUser(null); setActiveTab('chat'); } },
              { id: 'squads', label: 'Squads', icon: UsersThree, active: !profileViewUser && !showCallsHub && !showSearch && !sheet && activeTab === 'squads', onClick: () => { setShowDesktopMore(false); setShowCallsHub(false); setShowSearch(false); setSheet(null); setProfileViewUser(null); setOpenSquadPostId(null); setActiveTab('squads'); } },
              { id: 'reels', label: 'Reels', icon: FilmSlate, active: !profileViewUser && !showCallsHub && !showSearch && !sheet && activeTab === 'reels', onClick: () => { setShowDesktopMore(false); setShowCallsHub(false); setShowSearch(false); setSheet(null); setProfileViewUser(null); setActiveTab('reels'); } },
              { id: 'drafts', label: 'Drafts', icon: NotePencil, badge: draftsScheduledCount, active: showDraftsModal !== null, onClick: () => { setShowDesktopMore(false); setShowDraftsModal(postDrafts.length > 0 ? 'drafts' : scheduledPosts.length > 0 ? 'scheduled' : 'drafts'); } },
              { id: 'wallet', label: 'Wallet', icon: Wallet, active: sheet === 'wallet', onClick: () => { setShowDesktopMore(false); setShowCallsHub(false); setShowSearch(false); setWalletInitialSection('cash'); setSheet('wallet'); } },
              { id: 'profile', label: 'Profile', icon: User, active: !showCallsHub && !showSearch && !sheet && Boolean(profileViewUser && profileViewUser.id === user.id), onClick: () => { setShowDesktopMore(false); setShowCallsHub(false); setShowSearch(false); setSheet(null); setProfileInitialEdit(false); setProfileInitialTab('posts'); setProfileViewUser(user); } },
            ].map((item) => {
              const IconComp = item.icon;
              return (
                <button
                  key={item.id}
                  type="button"
                  className={`desktop-nav-item ${item.active ? 'active' : ''}`}
                  onClick={item.onClick}
                  title={item.label}
                >
                  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 14, minWidth: 0 }}>
                    <span className="desktop-nav-icon-wrap">
                      <IconComp size={22} weight={item.active ? 'fill' : 'regular'} />
                      {item.badge ? <span className="desktop-nav-badge">{item.badge > 99 ? '99+' : item.badge}</span> : null}
                    </span>
                    <span className="desktop-nav-label">{item.label}</span>
                  </span>
                </button>
              );
            })}

            <button
              ref={moreBtnRef}
              type="button"
              className={`desktop-nav-item ${showDesktopMore ? 'active' : ''}`}
              onClick={() => setShowDesktopMore((v) => !v)}
              aria-expanded={showDesktopMore}
              title="More"
            >
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 14, minWidth: 0 }}>
                <DotsThree size={22} weight="bold" />
                <span className="desktop-nav-label">More</span>
              </span>
            </button>

            <button
              type="button"
              className="desktop-compose-cta"
              onClick={() => { setShowDesktopMore(false); openComposer(activeTab === 'squads' ? 'squad' : 'post'); }}
              title="New Post"
            >
              <Plus size={18} weight="bold" />
              <span className="desktop-nav-label">Post</span>
            </button>
          </div>
          <button
            type="button"
            className="desktop-account-pill"
            onClick={() => {
              setShowDesktopMore(false);
              setSavedAccounts(listSavedWebAccounts());
              setShowAccountSwitcher(true);
            }}
            title="Switch or add account"
          >
            <Avatar
              initials={user.initials}
              color={user.accentColor || '#2E323B'}
              src={user.avatarUrl}
              shape={user.avatarShape === 'square' ? 'square' : 'circle'}
              size={38}
            />
            <span className="desktop-nav-label" style={{ flex: 1, minWidth: 0, textAlign: 'left' }}>
              <strong style={{ display: 'block', fontSize: 13.5, color: 'var(--ink-primary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{user.name || 'Kruz User'}</strong>
              <span style={{ display: 'block', fontSize: 12, color: 'var(--ink-muted)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>@{user.handle || 'kruz'}</span>
            </span>
            <DotsThree size={18} weight="bold" className="desktop-nav-label" style={{ color: 'var(--ink-muted)', flexShrink: 0 }} />
          </button>
        </aside>
      )}
      {showDesktopMore && !authStage && (
        <>
          <div style={{ position: 'fixed', inset: 0, zIndex: 205 }} onClick={() => setShowDesktopMore(false)} />
          <div
            className="desktop-more-popover"
            role="menu"
            aria-label="More navigation"
            style={morePopoverPos ? { left: morePopoverPos.left, bottom: morePopoverPos.bottom } : undefined}
          >
            {[
              { label: 'Calls', icon: Phone, onClick: () => { setShowSearch(false); setSheet(null); void refreshCallsAndFriends(); setShowCallsHub(true); } },
              { label: 'VibeMatch', icon: VideoCamera, onClick: () => { setShowCallsHub(false); setShowSearch(false); setSheet(null); setProfileViewUser(null); setActiveTab('vibe'); } },
              { label: 'Live Spaces', icon: Broadcast, onClick: () => { setShowCallsHub(false); setShowSearch(false); setSheet(null); setProfileViewUser(null); setOpenPulsePostId(null); setActiveTab('pulse'); setExpandSpacesNonce((n) => n + 1); } },
              { label: 'Post Market', icon: TrendUp, onClick: () => { setShowCallsHub(false); setShowSearch(false); setSheet('post-market'); } },
              { label: 'Creator Studio', icon: ChartLineUp, onClick: () => { setShowCallsHub(false); setShowSearch(false); setSheet('creator-studio'); } },
              { label: 'Bookmarks', icon: BookmarkSimple, onClick: () => { setShowCallsHub(false); setShowSearch(false); setSheet('bookmarks'); } },
              { label: 'Premium', icon: Crown, onClick: () => { setShowCallsHub(false); setShowSearch(false); setSheet('premium'); } },
              { label: `Campus (${campus})`, icon: MapPin, onClick: cycleCampus },
              { label: `Theme (${theme === 'dark' ? 'Black' : theme === 'oled' ? 'Dim' : 'Light'})`, icon: theme === 'light' ? Sun : Moon, onClick: cycleTheme },
              { label: 'Settings & Privacy', icon: GearSix, onClick: () => { setShowCallsHub(false); setShowSearch(false); setSheet('settings'); } },
            ].map((mi) => {
              const IconComp = mi.icon;
              return (
                <button
                  key={mi.label}
                  type="button"
                  role="menuitem"
                  className="desktop-more-item"
                  onClick={() => { setShowDesktopMore(false); mi.onClick(); }}
                >
                  <IconComp size={18} />
                  <span>{mi.label}</span>
                </button>
              );
            })}
          </div>
        </>
      )}
      <div
        className={`mobile-shell ${isWideStage ? 'is-wide-stage' : ''}`}
        onTouchStart={(e) => {
          if (!drawerAllowed || drawerOpen || e.touches.length !== 1) return;
          const rect = e.currentTarget.getBoundingClientRect();
          const localX = e.touches[0].clientX - rect.left;
          if (localX <= 28) {
            drawerSwipeRef.current = { startX: localX, startY: e.touches[0].clientY };
          }
        }}
        onTouchEnd={(e) => {
          const s = drawerSwipeRef.current;
          drawerSwipeRef.current = null;
          if (!s || !drawerAllowed || drawerOpen || e.changedTouches.length !== 1) return;
          const rect = e.currentTarget.getBoundingClientRect();
          const dx = e.changedTouches[0].clientX - rect.left - s.startX;
          const dy = e.changedTouches[0].clientY - s.startY;
          if (dx >= 56 && Math.abs(dy) < 40) {
            setDrawerOpen(true);
          }
        }}
      >
        <ConnectedToast
          toastMsg={toastMsg}
          onClear={() => {
            if (toastTimerRef.current !== null) {
              window.clearTimeout(toastTimerRef.current);
              toastTimerRef.current = null;
            }
            setToastMsg(null);
          }}
          showBottomBar={!authStage && showBottomBar}
          autoHideBottomBar={autoHideBottomBar}
          hasActiveSpace={Boolean(activeSpace)}
          isFullBleed={isFullBleed}
          isThreadOpen={isThreadOpen}
          isChatRoomOpen={isChatRoomOpen}
        />
        {authStage ? (
          <Suspense fallback={null}>
            <OnboardingAuth
              initialStage={authStage}
            initialCampus={campus}
            oauthSeed={oauthOnboardingSeed}
            onCancelOAuth={() => {
              void supabase.auth.signOut();
              setOauthOnboardingSeed(null);
              setAuthUserId(null);
              setAuthStage('welcome');
            }}
            onStageChange={(next) => setAuthStage(next)}
            onCancelToApp={authUserId && !oauthOnboardingSeed ? () => setAuthStage(null) : undefined}
            onOpenUrl={(url) => setBrowserUrl(url)}
            onComplete={(name, handle, chosenCampus, chosenAvatarUrl, isNewSignup) => {
              setOauthOnboardingSeed(null);
              resetAccountUiState();
              setUser({
                ...EMPTY_PROFILE,
                name: name || EMPTY_PROFILE.name,
                handle: handle || EMPTY_PROFILE.handle,
                initials: (name || handle || 'K').slice(0, 2).toUpperCase(),
                campus: chosenCampus || campus,
                avatarUrl: chosenAvatarUrl || undefined,
                bannerUrl: undefined,
              });
              setCampus(chosenCampus || campus);
              // Reset all sub-screens/overlays so auth ALWAYS lands on clean main Home Pulse feed
              setOpenPulsePostId(null);
              setOpenSquadPostId(null);
              setOpenCommunityPageSlug(null);
              setOpenMarketAssetId(null);
              setSheet(null);
              setProfileViewUser(null);
              setProfileInitialEdit(false);
              setShowSearch(false);
              setOpenStoryIdx(null);
              setShowStoryComposer(false);
              setChatRoomOpen(false);
              setDrawerOpen(false);
              setRepostSheetPost(null);
              setRepostSheetSquad(null);
              setShareSheetPulseId(null);
              setShareSheetSquadId(null);
              setShareSheetReelId(null);
              setCrosspostPickerSquad(null);
              setRepostNoteReelId(null);
              setActiveTab('pulse');
              void supabase.auth.getSession().then(({ data }) => {
                const uid = data.session?.user?.id ?? null;
                setAuthUserId(uid);
                if (uid) {
                  void hydrateLiveData(uid).then(() => {
                    if (isNewSignup) {
                      void supabase
                        .from('profiles')
                        .select('interests')
                        .eq('id', uid)
                        .maybeSingle()
                        .then(({ data: p }) => {
                          const ints = Array.isArray((p as any)?.interests) ? (p as any).interests.map(String) : [];
                          if (ints.length) void seedOnboardingInterestSignals(ints).then(() => fetchMyRankingSignals().then((s) => { if (s) { setRankingSignals(s); setRankingEpoch((n) => n + 1); } }));
                        });
                    }
                  });
                }
              });
              if (isNewSignup) {
                setShowSplash(true);
              } else {
                showToast(`Welcome back, @${handle || 'kruz_user'}`);
              }
              setAuthStage(null);
            }}
          />
          </Suspense>
        ) : (
        <>
        {showTopBar && (
          <ConnectedTopBar
            activeTab={activeTab}
            user={user}
            campus={campus}
            unreadNotifs={unreadNotifs}
            autoHide={autoHideChrome}
            onOpenDrawer={() => setDrawerOpen(true)}
            onOpenNotifications={() => {
              setSheet('notifications');
            }}
            onOpenCompose={() => openComposer(activeTab === 'squads' ? 'squad' : 'post')}
            onOpenSearch={() => {
              setSearchInitialTab('top');
              setShowSearch(true);
            }}
            onToggleSquadSearch={() => {
              setSearchInitialTab('squads');
              setShowSearch(true);
            }}
            onOpenCampusPicker={cycleCampus}
            onOpenSpaces={() => {
              setProfileViewUser(null);
              setOpenPulsePostId(null);
              setActiveTab('pulse');
              setExpandSpacesNonce((n) => n + 1);
            }}
          />
        )}

        {autoHideChrome && <ConnectedTopEdgeFade />}

        {!isFullBleed && activeTab !== 'chat' && ownerModeration?.accountStatus === 'restricted' && (
          <RestrictedOwnerBanner moderation={ownerModeration} onAppeal={() => setShowAppealModal(true)} />
        )}

        <main
          className={`shell-main ${isFullBleed || isThreadOpen || (!profileViewUser && activeTab === 'chat') ? 'no-scroll' : ''} ${autoHideChrome ? 'has-floating-chrome' : ''} ${showBottomBar ? 'has-bottom-bar' : ''}`}
          onScroll={(e) => {
            if (!autoHideChrome) return;
            handleMainScroll(e.currentTarget, autoHideChrome);
          }}
        >
          <Suspense fallback={null}>
          {unavailablePostReason ? (
            <DeletedPostPage
              reason={unavailablePostReason}
              onBack={() => setUnavailablePostReason(null)}
              onGoHome={() => {
                setUnavailablePostReason(null);
                setOpenPulsePostId(null);
                setOpenSquadPostId(null);
                setOpenReelId(null);
                setActiveTab('pulse');
              }}
              onSearch={() => {
                setUnavailablePostReason(null);
                setShowSearch(true);
              }}
            />
          ) : achievementsView ? (
            <AchievementsPage
              handle={achievementsView.handle}
              items={achievementsItems}
              isOwner={achievementsIsOwner}
              initialSlug={achievementsView.initialSlug}
              loading={achievementsLoading}
              onTogglePin={(slug) => {
                const target = achievementsItems.find((i) => i.slug === slug);
                if (!target || !target.unlocked) return;
                const pinnedCount = achievementsItems.filter((i) => i.isPinned).length;
                if (!target.isPinned && pinnedCount >= 4) {
                  showToast('You can pin up to 4 achievements on your profile.');
                  return;
                }
                const nextPin = !target.isPinned;
                setAchievementsItems((prev) => prev.map((i) => (i.slug === slug ? { ...i, isPinned: nextPin } : i)));
                void togglePinAchievement(slug).then(async (res) => {
                  if (!res.ok) {
                    setAchievementsItems((prev) => prev.map((i) => (i.slug === slug ? { ...i, isPinned: !nextPin } : i)));
                    showToast(res.error || 'Could not update pinned achievement.');
                    return;
                  }
                  const sum = await fetchAchievementsSummary(achievementsView.handle);
                  if (sum) setCachedAchievementsSummary(achievementsView.handle, sum);
                });
              }}
              onShareBadge={(badge) => {
                const url = `${window.location.origin}/u/${achievementsView.handle.replace(/^@+/, '')}/achievements/${badge.slug}`;
                const text = badge.unlocked
                  ? `Earned "${badge.name}" on Kruz! ${url}`
                  : `Check out the "${badge.name}" achievement on Kruz: ${url}`;
                if (navigator.share) {
                  void navigator.share({ title: badge.name, text, url }).catch(() => {});
                } else {
                  void navigator.clipboard?.writeText(text);
                  showToast('Achievement link copied');
                }
              }}
              onBack={() => setAchievementsView(null)}
            />
          ) : profileViewUser ? (
            <ProfilePage
              profile={profileViewUser.id === user.id ? user : profileViewUser}
              isSelf={profileViewUser.id === user.id}
              isLoading={isHydratingFeed}
              posts={posts}
              squads={squadPosts}
              communities={communities}
              reels={reels}
              repostedReelNotes={repostedReelNotes}
              marketAssets={marketAssets}
              kzBalance={kzBalance}
              initialTab={profileInitialTab === 'saved' ? 'likes' : profileInitialTab}
              initialEditOpen={profileInitialEdit}
              initialVerifiedSheetOpen={profileInitialVerifiedSheet}
              pinnedPostId={pinnedPostId}
              onJoinLiveSpace={(sp) => {
                const existing = spaces.find((x) => x.id === sp.spaceId);
                setProfileViewUser(null);
                if (existing) {
                  handleJoinSpace(existing);
                } else {
                  const target = profileViewUser.id === user.id ? user : profileViewUser;
                  handleJoinSpace({
                    id: sp.spaceId,
                    title: sp.title,
                    topic: sp.topic,
                    campus: sp.campus,
                    hostId: target.id,
                    hostName: target.name,
                    hostHandle: target.handle,
                    hostInitials: target.initials,
                    hostAvatarUrl: target.avatarUrl,
                    hostIsSquare: target.avatarShape === 'square',
                    hostVerified: target.verified,
                    hostIsGov: target.isGov,
                    hostColor: target.accentColor || '#FF4F04',
                    listeners: sp.listenersCount,
                    isLive: true,
                    status: 'live',
                    speakers: [],
                  });
                }
              }}
              onTogglePinPost={(id) => {
                const nextPin = pinnedPostId === id ? null : id;
                setPinnedPostId(nextPin);
                if (authUserId) void supabase.from('profiles').update({ pinned_post_id: nextPin }).eq('id', authUserId);
              }}
              onDeletePost={deletePostEverywhere}
              onEditPost={(post) =>
                openEditContent({
                  kind: 'pulse',
                  id: post.id,
                  body: post.body,
                  mediaItems: post.mediaItems ?? (post.imageUrl ? [{ url: post.imageUrl, type: 'image' }] : []),
                  linkPreview: post.linkPreview ?? null,
                  editCount: post.editCount,
                  campus: post.author.campus,
                })
              }
              onEditSquad={(sq) =>
                openEditContent({
                  kind: 'squad',
                  id: sq.id,
                  title: sq.title,
                  body: sq.body,
                  flair: sq.flair ?? null,
                  mediaItems: sq.mediaItems ?? (sq.imageUrl ? [{ url: sq.imageUrl, type: 'image' }] : []),
                  linkPreview: sq.linkPreview ?? null,
                  editCount: sq.editCount,
                })
              }
              onOpenEditHistory={openEditHistory}
              onOpenPost={(id) => {
                setProfileViewUser(null);
                setActiveTab('pulse');
                setOpenPulseCommentId(null);
                setOpenPulsePostId(id);
                if (isUuid(id)) void recordPostAnalyticsEvent(id, 'detail_expand');
              }}
              onOpenPostAnalytics={(id) => setActivePostAnalyticsId(id)}
              onOpenQuotedPost={openQuotedPostTarget}
              onOpenCommentTarget={(postId, commentId, postKind, commSlug) => {
                void openContentTarget(postId, commentId, postKind, commSlug);
              }}
              onToggleLike={(id) => {
                const target = posts.find((p) => p.id === id);
                const nextLiked = !target?.liked;
                setPosts((prev) =>
                  prev.map((p) =>
                    p.id === id ? { ...p, liked: nextLiked, likes: Math.max(0, p.likes + (nextLiked ? 1 : -1)) } : p,
                  ),
                );
                if (isUuid(id)) syncEngagement(id, 'like', nextLiked);
              }}
              onOpenRepostMenu={(post) => setRepostSheetPost(post)}
              onToggleBookmark={(id) => {
                const target = posts.find((p) => p.id === id);
                const nextSaved = !target?.bookmarked;
                setPosts((prev) => prev.map((p) => (p.id === id ? { ...p, bookmarked: nextSaved } : p)));
                if (isUuid(id)) syncEngagement(id, 'bookmark', nextSaved);
                showToast(nextSaved ? 'Added to Bookmarks' : 'Removed from Bookmarks');
              }}
              onOpenPostMarket={openMarketForPulsePost}
              onOpenShareSheet={(post) => setShareSheetPulseId(post.id)}
              onPlaySpaceReplay={(sp) => setReplaySpace(sp)}
              onVotePoll={(postId, optionId) => {
                if (authUserId && isUuid(postId)) {
                  void supabase.rpc('toggle_poll_vote', { p_post_id: postId, p_option_id: optionId });
                }
                setPosts((prev) =>
                  prev.map((p) => {
                    if (p.id !== postId || !p.poll) return p;
                    const prevId = p.poll.userVotedId;
                    if (prevId === optionId) {
                      return {
                        ...p,
                        poll: {
                          ...p.poll,
                          userVotedId: undefined,
                          totalVotes: Math.max(0, p.poll.totalVotes - 1),
                          options: p.poll.options.map((o) =>
                            o.id === optionId ? { ...o, votes: Math.max(0, o.votes - 1) } : o,
                          ),
                        },
                      };
                    }
                    return {
                      ...p,
                      poll: {
                        ...p.poll,
                        userVotedId: optionId,
                        totalVotes: prevId ? p.poll.totalVotes : p.poll.totalVotes + 1,
                        options: p.poll.options.map((o) => {
                          if (o.id === optionId) return { ...o, votes: o.votes + 1 };
                          if (o.id === prevId) return { ...o, votes: Math.max(0, o.votes - 1) };
                          return o;
                        }),
                      },
                    };
                  }),
                );
              }}
              onOpenSquad={(sqId) => {
                setProfileViewUser(null);
                setActiveTab('squads');
                setOpenSquadPostId(sqId);
              }}
              onVoteSquad={(id, dir) => {
                const target = squadPosts.find((p) => p.id === id);
                const cur = (target?.userVote || 0) as -1 | 0 | 1;
                const updated = applySilentSquadVote(target?.score || 0, target?.downvotes || 0, cur, dir);
                const seq = (squadVoteSeqRef.current[id] || 0) + 1;
                squadVoteSeqRef.current[id] = seq;
                setSquadPosts((prev) =>
                  prev.map((p) =>
                    p.id === id ? { ...p, userVote: updated.vote, score: updated.upvotes, downvotes: updated.downvotes } : p,
                  ),
                );
                if (authUserId && isUuid(id)) {
                  void setSquadVote(id, updated.vote).then((res) => {
                    if (res && res.ok && squadVoteSeqRef.current[id] === seq) {
                      setSquadPosts((prev) =>
                        prev.map((p) =>
                          p.id === id ? { ...p, userVote: res.vote, score: res.upvotes, downvotes: res.downvotes } : p,
                        ),
                      );
                    }
                  });
                }
              }}
              onToggleJoinSquad={(id) => {
                const target = squadPosts.find((p) => p.id === id);
                if (target) void toggleJoinCommunityBySlug(target.community);
              }}
              onToggleBookmarkSquad={(id) => {
                const target = squadPosts.find((p) => p.id === id);
                const nextSaved = !target?.bookmarked;
                setSquadPosts((prev) => prev.map((s) => (s.id === id ? { ...s, bookmarked: nextSaved } : s)));
                if (isUuid(id)) syncEngagement(id, 'bookmark', nextSaved);
                showToast(nextSaved ? 'Added to Bookmarks' : 'Removed from Bookmarks');
              }}
              onDeleteSquad={deletePostEverywhere}
              onOpenSquadMarket={openMarketForSquadPost}
              onOpenSquadRepostMenu={(sq) => setRepostSheetSquad(sq)}
              onOpenSquadShareSheet={(sq) => setShareSheetSquadId(sq.id)}
              onUncrosspostSquad={handleUncrosspostSquad}
              onOpenReels={() => {
                setProfileViewUser(null);
                setActiveTab('reels');
              }}
              onOpenReel={(reelId) => {
                setProfileViewUser(null);
                setOpenReelId(reelId);
                setActiveTab('reels');
              }}
              onOpenProfile={openProfileByHandle}
              onSearchHashtag={(tag) => {
                setProfileViewUser(null);
                setSearchInitialTab('top');
                setShowSearch(true);
                showToast(`Searching ${tag}`);
              }}
              onOpenCommunity={openCommunityPage}
              onBack={() => { setProfileInitialEdit(false); setProfileInitialVerifiedSheet(false); setProfileInitialTab('posts'); setProfileViewUser(null); }}
              onUpdateProfile={(patch) => {
                const prevHandle = user.handle;
                const applyPatch = () => {
                  const merged = { ...user, ...patch };
                  const oldNorm = prevHandle.replace(/^@+/, '').toLowerCase();
                  const newNorm = merged.handle.replace(/^@+/, '').toLowerCase();
                  const isMine = (h?: string) => {
                    const clean = (h || '').replace(/^@+/, '').toLowerCase();
                    return Boolean(clean) && (clean === oldNorm || clean === newNorm);
                  };
                  const isOrg = Boolean(merged.subscriptionTier?.startsWith('org_') || merged.avatarShape === 'square');
                  setUser(merged);
                  setProfileViewUser((prev) => (prev ? { ...prev, ...patch } : prev));
                  if (patch.campus !== undefined) setCampus(patch.campus);
                  // Propagate identity changes across existing surfaces (NEVER rewrite historical campus on old posts!)
                  setPosts((prev) => prev.map((p) => {
                    const nextReplies = p.replies.map((r) =>
                      isMine(r.author.handle) ? { ...r, author: { ...r.author, name: merged.name, handle: merged.handle, avatarUrl: merged.avatarUrl, avatarShape: merged.avatarShape, verified: merged.verified, isGov: merged.isGov, affiliatedOrg: merged.affiliatedOrg, affiliatedOrgAvatarUrl: merged.affiliatedOrgAvatarUrl } } : r,
                    );
                    const nextQuote = p.quotedPost && isMine(p.quotedPost.handle)
                      ? { ...p.quotedPost, authorName: merged.name, handle: merged.handle, avatarUrl: merged.avatarUrl, avatarShape: merged.avatarShape, verified: merged.verified, isGov: merged.isGov, affiliatedOrg: merged.affiliatedOrg, affiliatedOrgAvatarUrl: merged.affiliatedOrgAvatarUrl }
                      : p.quotedPost;
                    if (isMine(p.author.handle)) {
                      return { ...p, author: { ...p.author, name: merged.name, handle: merged.handle, avatarUrl: merged.avatarUrl, avatarShape: merged.avatarShape, verified: merged.verified, isGov: merged.isGov, affiliatedOrg: merged.affiliatedOrg, affiliatedOrgAvatarUrl: merged.affiliatedOrgAvatarUrl }, replies: nextReplies, quotedPost: nextQuote };
                    }
                    return nextReplies !== p.replies || nextQuote !== p.quotedPost ? { ...p, replies: nextReplies, quotedPost: nextQuote } : p;
                  }));
                  const patchSqComments = (list: SquadComment[]): SquadComment[] => list.map((c) => {
                    const nextKids = c.children?.length ? patchSqComments(c.children) : c.children;
                    if (!c.anonymousMask && isMine(c.author)) {
                      return { ...c, author: merged.handle, authorAvatarUrl: merged.avatarUrl, authorAvatarShape: merged.avatarShape, authorVerified: merged.verified, authorIsOrg: isOrg, authorIsGov: merged.isGov, affiliatedOrg: merged.affiliatedOrg, affiliatedOrgAvatarUrl: merged.affiliatedOrgAvatarUrl, children: nextKids };
                    }
                    return nextKids !== c.children ? { ...c, children: nextKids } : c;
                  });
                  setSquadPosts((prev) => prev.map((t) => {
                    const nextComments = patchSqComments(t.comments);
                    if (!t.anonymousMask && isMine(t.author)) {
                      return { ...t, author: merged.handle, authorAvatarUrl: merged.avatarUrl, authorAvatarShape: merged.avatarShape, authorVerified: merged.verified, authorIsOrg: isOrg, authorIsGov: merged.isGov, affiliatedOrg: merged.affiliatedOrg, affiliatedOrgAvatarUrl: merged.affiliatedOrgAvatarUrl, comments: nextComments };
                    }
                    return nextComments !== t.comments ? { ...t, comments: nextComments } : t;
                  }));
                  setReels((prev) => prev.map((r) => isMine(r.creator.handle) ? { ...r, creator: { ...r.creator, name: merged.name, handle: merged.handle, avatarUrl: merged.avatarUrl, avatarShape: merged.avatarShape, verified: merged.verified, isGov: merged.isGov, affiliatedOrg: merged.affiliatedOrg, affiliatedOrgAvatarUrl: merged.affiliatedOrgAvatarUrl } } : r));
                  setSelfStory((prev) => prev ? { ...prev, authorName: merged.name, handle: merged.handle, campus: merged.campus, avatarUrl: merged.avatarUrl, avatarShape: merged.avatarShape, verified: merged.verified, isGov: merged.isGov, affiliatedOrg: merged.affiliatedOrg, affiliatedOrgAvatarUrl: merged.affiliatedOrgAvatarUrl } : prev);
                  setStories((prev) => prev.map((s) => (s.isSelf || isMine(s.handle)) ? { ...s, authorName: merged.name, handle: merged.handle, campus: merged.campus, avatarUrl: merged.avatarUrl, avatarShape: merged.avatarShape, verified: merged.verified, isGov: merged.isGov, affiliatedOrg: merged.affiliatedOrg, affiliatedOrgAvatarUrl: merged.affiliatedOrgAvatarUrl } : s));
                };
                if (authUserId) {
                  void supabase.from('profiles').update({
                    ...(patch.name !== undefined ? { display_name: patch.name.slice(0, 16) } : {}),
                    ...(patch.handle !== undefined ? { handle: patch.handle.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 24) } : {}),
                    ...(patch.bio !== undefined ? { bio: patch.bio } : {}),
                    ...(patch.campus !== undefined ? { campus: patch.campus } : {}),
                    ...(patch.department !== undefined ? { department: patch.department } : {}),
                    ...(patch.level !== undefined ? { academic_level: patch.level } : {}),
                    ...(patch.location !== undefined ? { location: patch.location } : {}),
                    ...(patch.website !== undefined ? { website: patch.website } : {}),
                    ...(patch.avatarUrl !== undefined ? { avatar_url: patch.avatarUrl || null } : {}),
                    ...(patch.bannerUrl !== undefined ? { banner_url: patch.bannerUrl || null } : {}),
                    ...(patch.avatarShape !== undefined ? { avatar_shape: user.subscriptionTier?.startsWith('org_') && patch.avatarShape === 'square' ? 'square' : 'circle' } : {}),
                    ...(patch.passFinish !== undefined ? { pass_finish: patch.passFinish } : {}),
                  }).eq('id', authUserId).then(({ error }) => {
                    if (error) {
                      showToast(friendlyError(error, 'Could not update profile'));
                    } else {
                      applyPatch();
                    }
                  });
                } else {
                  applyPatch();
                }
              }}
              onMessageUser={async () => {
                const target = profileViewUser;
                setProfileInitialEdit(false);
                setProfileViewUser(null);
                setActiveTab('chat');
                if (authUserId && target && target.id !== user.id && isUuid(target.id)) {
                  const { data, error } = await supabase.rpc('start_or_get_dm', { p_other_user_id: target.id });
                  if (error || !data) {
                    showToast(friendlyError(error, 'Could not open chat'));
                    return;
                  }
                  const convId = String(data);
                  setThreads((prev) =>
                    prev.some((t) => t.id === convId)
                      ? prev
                      : [
                          {
                            id: convId,
                            type: 'dm',
                            name: target.name,
                            subtitle: `@${target.handle}`,
                            initials: target.initials,
                            avatarUrl: target.avatarUrl,
                            accentColor: target.accentColor || '#2E323B',
                            avatarShape: target.avatarShape || 'circle',
                            verified: target.verified,
                            affiliatedOrg: target.affiliatedOrg,
                            affiliatedOrgAvatarUrl: target.affiliatedOrgAvatarUrl,
                            peerUserId: target.id,
                            peerHandle: target.handle,
                            unread: 0,
                            lastTime: 'now', lastActivityAtMs: Date.now(),
                            encrypted: true,
                            messages: [],
                          },
                          ...prev,
                        ],
                  );
                  setChatInitialThreadId(convId);
                }
              }}
              onOpenPremium={() => {
                setProfileInitialEdit(false);
                setProfileInitialVerifiedSheet(false);
                setProfileViewUser(null);
                setSheet('premium');
              }}
              onOpenAchievements={(h, slug) => {
                const clean = h.replace(/^@+/, '') || user.handle;
                setAchievementsView({ handle: clean, initialSlug: slug ?? null });
              }}
              onOpenMonetization={() => { setProfileViewUser(null); setSheet('creator-studio'); }}
              onOpenTip={(target) => {
                if (!target.id || !isUuid(target.id)) { showToast('Sign in to tip creators'); return; }
                setTipTarget({ creatorId: target.id, handle: target.handle });
              }}
              onOpenSubscribe={(target, plan) => {
                if (!target.id || !isUuid(target.id)) { showToast('Sign in to subscribe'); return; }
                setSubTarget({ creatorId: target.id, handle: target.handle, plan });
              }}
              onOpenMarketAsset={(id) => setOpenMarketAssetId(id)}
              onOpenMedia={(items, idx, meta) => setLightbox({ items, initialIndex: idx, ...meta })}
              onOpenUrl={(url) => setBrowserUrl(url)}
              onNavScroll={setChromeHidden}
              ownerModeration={ownerModeration}
              onOpenAppeal={() => setShowAppealModal(true)}
              onToast={showToast}
            />
          ) : (
            <>
              {activeTab === 'pulse' && (
                <KruzPullToRefresh onRefresh={() => {
                  void kruzFeedTelemetry.flush();
                  setRankingEpoch((n) => n + 1);
                  if (authUserId) void hydrateLiveData(authUserId);
                  showToast('Pulse refreshed');
                }}>
                <PulseFeedView
                  posts={posts}
                  marketAssets={marketAssets}
                  isLoading={isHydratingFeed}
                  hasMore={pulseHasMore}
                  loadingMore={loadingMorePulse}
                  onLoadMore={() => void handleLoadMorePulse()}
                  draftsCount={postDrafts.length}
                  scheduledCount={scheduledPosts.length}
                  onOpenDraftsManager={() => setShowDraftsModal(postDrafts.length > 0 ? 'drafts' : 'scheduled')}
                  onOpenFullComposerWithOptions={(opts) => {
                    setEditingDraft(null);
                    setEditingScheduledPost(null);
                    setComposeQuickOpts(opts);
                    setComposeMode('post');
                    setSheet('compose');
                  }}
                  spaces={spaces}
                  stories={stories}
                  selfStory={selfStory}
                  campus={campus}
                  currentUser={user}
                  openPostId={openPulsePostId}
                  initialFocusedReplyId={openPulseCommentId}
                  focusCommentNonce={commentFocusNonce}
                  expandSpacesNonce={expandSpacesNonce}
                  repostedComments={feedRepostedComments}
                  rankingSignals={rankingSignals}
                  rankingEpoch={rankingEpoch}
                  onOpenRepostedComment={(rc) => {
                    void openContentTarget(rc.parentPostId, rc.id, rc.parentPostKind, rc.parentCommunitySlug);
                  }}
                  onOpenPost={(id) => {
                    setOpenPulseCommentId(null);
                    setOpenPulsePostId(id);
                    if (id && isUuid(id)) void recordPostAnalyticsEvent(id, 'detail_expand');
                  }}
                  onOpenPostAnalytics={(id) => setActivePostAnalyticsId(id)}
                  onOpenQuotedPost={openQuotedPostTarget}
                  onOpenStory={(idx) => setOpenStoryIdx(idx)}
                  onOpenStoryComposer={() => setShowStoryComposer(true)}
                  onJoinSpace={handleJoinSpace}
                  currentUserId={authUserId}
                  onOpenCreateSpace={() => setShowCreateSpace(true)}
                  onStartScheduledSpace={handleStartScheduledSpace}
                  onToggleSpaceReminder={handleToggleSpaceReminder}
                  onPlaySpaceReplay={(sp) => setReplaySpace(sp)}
                  onShareReply={(parentPost, reply) => setShareSheetComment({
                    authorName: reply.author.name,
                    authorHandle: reply.author.handle,
                    body: reply.body,
                    postId: parentPost.id,
                    postKind: 'pulse',
                  })}
                  onOpenProfile={(p) => { setOpenPulsePostId(null); setProfileInitialEdit(false); setProfileInitialVerifiedSheet(false); setProfileInitialTab('posts'); setProfileViewUser(p); }}
                  onOpenPostMarket={openMarketForPulsePost}
                  onOpenMedia={(items, idx, meta) => setLightbox({ items, initialIndex: idx, ...meta })}
                  onOpenUrl={(url) => setBrowserUrl(url)}
                  onOpenRepostMenu={(post) => setRepostSheetPost(post)}
                  onOpenShareSheet={(post) => setShareSheetPulseId(post.id)}
                  onQuotePost={(post) => {
                    setQuotedPostForCompose(post);
                    setComposeMode('post');
                    setSheet('compose');
                  }}
                  onDeletePost={deletePostEverywhere}
                  onEditPost={(post) =>
                    openEditContent({
                      kind: 'pulse',
                      id: post.id,
                      body: post.body,
                      mediaItems: post.mediaItems ?? (post.imageUrl ? [{ url: post.imageUrl, type: 'image' }] : []),
                      editCount: post.editCount,
                      campus: post.author.campus,
                    })
                  }
                  onEditReply={(postId, reply) =>
                    openEditContent({
                      kind: 'comment',
                      id: reply.id,
                      postId,
                      body: reply.body,
                      mediaItems: reply.imageUrl ? [{ url: reply.imageUrl, type: 'image' }] : [],
                      editCount: reply.editCount,
                    })
                  }
                  onOpenEditHistory={openEditHistory}
                  pinnedPostId={pinnedPostId}
                  onTogglePinPost={(id) => {
                    const nextPin = pinnedPostId === id ? null : id;
                    setPinnedPostId(nextPin);
                    if (authUserId) void supabase.from('profiles').update({ pinned_post_id: nextPin }).eq('id', authUserId);
                  }}
                  onOpenPremium={() => { setOpenPulsePostId(null); setSheet('premium'); }}
                  onOpenFullComposer={() => openComposer('post')}
                  onQuickCreatePost={(body) => {
                    const clean = body.trim();
                    if (!clean) return;
                    if (!authUserId) { showToast('Sign in to post'); return; }
                    const tempId = `p-${Date.now()}`;
                    setPosts((prev) => [
                      {
                        id: tempId,
                        author: { ...user, campus },
                        timeAgo: 'now',
                        category: 'for-you',
                        tags: [],
                        body: clean,
                        views: 1,
                        likes: 0,
                        reposts: 0,
                        quotes: 0,
                        replies: [],
                      },
                      ...prev,
                    ]);
                    void handlePost('pulse', { body: clean }).then((realId) => {
                      if (realId) setPosts((prev) => prev.map((p) => (p.id === tempId ? { ...p, id: realId } : p)));
                    });
                    showToast('Posted');
                  }}
                  onToggleLike={(id) => {
                    const target = findPulseOrThreadChild(posts, id);
                    const nextActive = !target?.liked;
                    setPosts((prev) => updatePulseOrThreadChild(prev, id, (p) => ({ ...p, liked: nextActive, likes: Math.max(0, p.likes + (nextActive ? 1 : -1)) })));
                    if (isUuid(id)) syncEngagement(id, 'like', nextActive);
                  }}
                  onToggleRepost={(id) => {
                    const target = findPulseOrThreadChild(posts, id);
                    const nextActive = !target?.reposted;
                    setPosts((prev) => updatePulseOrThreadChild(prev, id, (p) => ({ ...p, reposted: nextActive, reposts: Math.max(0, p.reposts + (nextActive ? 1 : -1)) })));
                    if (isUuid(id)) syncEngagement(id, 'repost', nextActive);
                  }}
                  onToggleBookmark={(id) => {
                    const target = findPulseOrThreadChild(posts, id);
                    const nextActive = !target?.bookmarked;
                    setPosts((prev) => updatePulseOrThreadChild(prev, id, (p) => ({ ...p, bookmarked: nextActive })));
                    if (isUuid(id)) syncEngagement(id, 'bookmark', nextActive);
                    showToast(target?.bookmarked ? 'Removed from Bookmarks' : 'Added to Bookmarks');
                  }}
                  onToggleReplyLike={(postId, replyId) => {
                    setPosts((prev) =>
                      updatePulseOrThreadChild(prev, postId, (p) => ({
                        ...p,
                        replies: updateReplyTree(p.replies, replyId, (r) => ({
                          ...r,
                          liked: !r.liked,
                          likes: Math.max(0, r.likes + (r.liked ? -1 : 1)),
                        })),
                      })),
                    );
                    if (authUserId && isUuid(replyId)) void toggleCommentEngagement(replyId, 'like');
                  }}
                  onToggleReplyRepost={(postId, replyId) => {
                    setPosts((prev) =>
                      updatePulseOrThreadChild(prev, postId, (p) => ({
                        ...p,
                        replies: updateReplyTree(p.replies, replyId, (r) => ({
                          ...r,
                          reposted: !r.reposted,
                          reposts: Math.max(0, (r.reposts ?? 0) + (r.reposted ? -1 : 1)),
                        })),
                      })),
                    );
                    if (authUserId && isUuid(replyId)) {
                      void toggleCommentEngagement(replyId, 'repost').then(() =>
                        listFeedRepostedComments(20).then(setFeedRepostedComments),
                      );
                    }
                  }}
                  onToggleReplyBookmark={(postId, replyId) => {
                    let nowSaved = false;
                    setPosts((prev) =>
                      updatePulseOrThreadChild(prev, postId, (p) => ({
                        ...p,
                        replies: updateReplyTree(p.replies, replyId, (r) => {
                          nowSaved = !r.bookmarked;
                          return { ...r, bookmarked: nowSaved };
                        }),
                      })),
                    );
                    if (authUserId && isUuid(replyId)) {
                      void toggleCommentEngagement(replyId, 'bookmark').then(() =>
                        listBookmarkedComments(60).then(setBookmarkedComments),
                      );
                    }
                    showToast(nowSaved ? 'Comment bookmarked' : 'Removed from Bookmarks');
                  }}
                  onQuoteReply={(parentPost, reply) =>
                    openCommentQuote({
                      id: reply.id,
                      authorName: reply.author.name,
                      handle: reply.author.handle,
                      campus: reply.author.campus,
                      avatarUrl: reply.author.avatarUrl,
                      avatarShape: reply.author.avatarShape,
                      initials: reply.author.initials,
                      accentColor: reply.author.accentColor,
                      verified: reply.author.verified,
                      isGov: reply.author.isGov,
                      affiliatedOrg: reply.author.affiliatedOrg,
                      affiliatedOrgAvatarUrl: reply.author.affiliatedOrgAvatarUrl,
                      timeAgo: reply.timeAgo,
                      imageUrl: reply.imageUrl,
                      mediaItems: reply.mediaItems,
                      body: reply.body,
                      isComment: true,
                      parentPostId: parentPost.id,
                      parentPostKind: 'pulse',
                    })
                  }
                  onVotePoll={(postId, optionId) => {
                    if (authUserId && isUuid(postId)) {
                      void supabase.rpc('toggle_poll_vote', { p_post_id: postId, p_option_id: optionId });
                    }
                    setPosts((prev) =>
                      updatePulseOrThreadChild(prev, postId, (p) => {
                        if (!p.poll) return p;
                        const prevId = p.poll.userVotedId;
                        if (prevId === optionId) {
                          return {
                            ...p,
                            poll: {
                              ...p.poll,
                              userVotedId: undefined,
                              totalVotes: Math.max(0, p.poll.totalVotes - 1),
                              options: p.poll.options.map((o) =>
                                o.id === optionId ? { ...o, votes: Math.max(0, o.votes - 1) } : o,
                              ),
                            },
                          };
                        }
                        return {
                          ...p,
                          poll: {
                            ...p.poll,
                            userVotedId: optionId,
                            totalVotes: prevId ? p.poll.totalVotes : p.poll.totalVotes + 1,
                            options: p.poll.options.map((o) => {
                              if (o.id === optionId) return { ...o, votes: o.votes + 1 };
                              if (o.id === prevId) return { ...o, votes: Math.max(0, o.votes - 1) };
                              return o;
                            }),
                          },
                        };
                      }),
                    );
                  }}
                  onAddReply={(postId, body, parentReplyId, imageUrl, linkPreview, anonymousMask) => {
                    const useAnon = Boolean(anonymousMask);
                    const tempId = `r-${Date.now()}`;
                    const newEntry: PostReply = {
                      id: tempId,
                      authorId: authUserId || undefined,
                      author: {
                        name: useAnon ? 'Anonymous' : user.name,
                        handle: useAnon ? 'anonymous' : user.handle,
                        campus,
                        initials: useAnon ? '?' : user.initials,
                        avatarUrl: useAnon ? undefined : user.avatarUrl,
                        accentColor: useAnon ? '#2C2C32' : user.accentColor,
                        avatarShape: useAnon ? 'circle' : user.avatarShape,
                        verified: !useAnon && user.verified,
                      },
                      body,
                      imageUrl,
                      linkPreview: linkPreview ?? null,
                      timeAgo: 'now',
                      likes: 0,
                      reposts: 0,
                      views: 1,
                      anonymousMask: useAnon,
                      replies: [],
                    };
                    setPosts((prev) =>
                      updatePulseOrThreadChild(prev, postId, (p) => ({
                        ...p,
                        replies: parentReplyId
                          ? appendReplyTree(p.replies, parentReplyId, newEntry)
                          : [...p.replies, newEntry],
                      })),
                    );
                    if (authUserId && isUuid(postId)) {
                      const mappedParent = parentReplyId ? (tempToRealCommentIdRef.current.get(parentReplyId) || parentReplyId) : null;
                      const resolvedParent = mappedParent && isUuid(mappedParent) ? mappedParent : null;
                      void insertComment(postId, authUserId, body, resolvedParent, useAnon, imageUrl || null, linkPreview).then((res) => {
                        if (res?.id) {
                          tempToRealCommentIdRef.current.set(tempId, res.id);
                          setPosts((prev) =>
                            updatePulseOrThreadChild(prev, postId, (p) => ({
                              ...p,
                              replies: updateReplyTree(p.replies, tempId, (r) => ({ ...r, id: res.id })),
                            })),
                          );
                        }
                      });
                    }
                    showToast('Reply posted');
                  }}
                  onDeleteReply={async (postId, replyId, body) => {
                    const prevPosts = posts;
                    setPosts((prev) =>
                      updatePulseOrThreadChild(prev, postId, (p) => {
                        const { next } = removePulseReplyTree(p.replies, replyId);
                        return { ...p, replies: next };
                      }),
                    );
                    if (authUserId) {
                      const resolvedId = tempToRealCommentIdRef.current.get(replyId) || replyId;
                      const ok = await deleteOwnCommentAny(resolvedId, postId, body);
                      if (!ok) {
                        setPosts(prevPosts);
                        showToast('Could not delete reply');
                        return;
                      }
                    }
                    showToast('Reply deleted');
                  }}
                  onAppendToThread={(rootPostId, lastPostId, nextPosition, body) => {
                    const clean = body.trim();
                    if (!clean) return;
                    const tempChildId = `p-thr-${Date.now()}`;
                    const root = findThreadRootForPost(posts, rootPostId);
                    const newChild: PulsePost = {
                      id: tempChildId,
                      author: { ...user, campus: root?.author.campus || campus },
                      timeAgo: 'now',
                      category: 'for-you',
                      tags: [],
                      body: clean,
                      views: 1,
                      likes: 0,
                      reposts: 0,
                      quotes: 0,
                      replies: [],
                      parentPostId: lastPostId,
                      threadRootId: rootPostId,
                      threadPosition: nextPosition,
                      threadChildren: [],
                    };
                    setPosts((prev) =>
                      prev.map((p) =>
                        p.id === rootPostId
                          ? { ...p, threadChildren: [...(p.threadChildren ?? []), newChild] }
                          : p,
                      ),
                    );
                    if (authUserId && isUuid(rootPostId)) {
                      void handlePost('pulse', {
                        body: clean,
                        parent_post_id: isUuid(lastPostId) ? lastPostId : rootPostId,
                        thread_root_id: rootPostId,
                        thread_position: nextPosition,
                      }).then((realId) => {
                        if (realId) {
                          setPosts((prev) =>
                            updatePulseOrThreadChild(prev, tempChildId, (c) => ({ ...c, id: realId })),
                          );
                        }
                      });
                    }
                    showToast('Added to thread');
                  }}
                  onToast={showToast}
                />
                </KruzPullToRefresh>
              )}

              {activeTab === 'squads' && (
                <SquadsView
                  posts={squadPosts}
                  communities={communities}
                  isLoading={isHydratingFeed}
                  currentUserId={authUserId ?? undefined}
                  currentUserHandle={user.handle}
                  showSearch={squadSearchOpen}
                  openPostId={openSquadPostId}
                  initialFocusCommentId={openSquadCommentId}
                  focusCommentNonce={commentFocusNonce}
                  initialOpenCommunityPage={openCommunityPageSlug}
                  rankingSignals={rankingSignals}
                  rankingEpoch={rankingEpoch}
                  onClearInitialCommunityPage={() => setOpenCommunityPageSlug(null)}
                  onOpenPost={(id) => {
                    setOpenSquadPostId(id);
                    if (id && isUuid(id)) void recordPostAnalyticsEvent(id, 'detail_expand');
                  }}
                  onOpenPostAnalytics={(id) => setActivePostAnalyticsId(id)}
                  onOpenProfile={openProfileByHandle}
                  onSearchHashtag={(tag) => {
                    setSearchInitialTab('top');
                    setShowSearch(true);
                    showToast(`Searching ${tag}`);
                  }}
                  onComposeInCommunity={() => {
                    setComposeMode('squad');
                    setSheet('compose');
                  }}
                  onDeletePost={deletePostEverywhere}
                  onEditPost={(sq) =>
                    openEditContent({
                      kind: 'squad',
                      id: sq.id,
                      title: sq.title,
                      body: sq.body,
                      flair: sq.flair ?? null,
                      mediaItems: sq.mediaItems ?? (sq.imageUrl ? [{ url: sq.imageUrl, type: 'image' }] : []),
                      editCount: sq.editCount,
                    })
                  }
                  onEditComment={(postId, comment) =>
                    openEditContent({
                      kind: 'comment',
                      id: comment.id,
                      postId,
                      body: comment.body,
                      editCount: comment.editCount,
                    })
                  }
                  onOpenEditHistory={openEditHistory}
                  onCreateCommunity={async (form) => {
                    if (!authUserId) { showToast('Sign in to create a community'); return; }
                    const iconUrl = form.avatarFile ? await uploadKruzMedia(authUserId, form.avatarFile, 'communities') : null;
                    const bannerUrl = form.bannerFile ? await uploadKruzMedia(authUserId, form.bannerFile, 'communities') : null;
                    const { error } = await supabase.rpc('create_community', {
                      p_slug: form.slug,
                      p_name: form.name,
                      p_description: form.description,
                      p_campus: form.campus,
                      p_accent_color: '#FF4F04',
                      p_icon_url: iconUrl,
                      p_banner_url: bannerUrl,
                      p_rules: form.rules,
                      p_is_private: form.toggleValue,
                    });
                    if (error) { showToast(friendlyError(error, 'Could not create community')); return; }
                    setCommunities((prev) => [{
                      slug: form.slug,
                      name: form.name,
                      description: form.description,
                      rules: form.rules,
                      campus: form.campus,
                      accentColor: '#FF4F04',
                      avatarUrl: iconUrl || form.avatarDataUrl,
                      bannerUrl: bannerUrl || form.bannerDataUrl,
                      creatorId: authUserId,
                      membersCount: 1,
                      joined: true,
                      isAdmin: true,
                      isPrivate: form.toggleValue,
                    }, ...prev]);
                    showToast(`Created ${form.slug}`);
                  }}
                  onUpdateCommunity={async (slug, form) => {
                    if (!authUserId) return;
                    const iconUrl = form.avatarFile ? await uploadKruzMedia(authUserId, form.avatarFile, 'communities') : null;
                    const bannerUrl = form.bannerFile ? await uploadKruzMedia(authUserId, form.bannerFile, 'communities') : null;
                    const { error } = await supabase.rpc('update_community', {
                      p_slug: slug,
                      p_name: form.name,
                      p_description: form.description,
                      p_icon_url: iconUrl,
                      p_banner_url: bannerUrl,
                      p_rules: form.rules,
                      p_is_private: form.toggleValue,
                    });
                    if (error) { showToast(friendlyError(error, 'Could not update community')); return; }
                    setCommunities((prev) => prev.map((c) => c.slug !== slug ? c : {
                      ...c,
                      name: form.name,
                      description: form.description,
                      rules: form.rules,
                      isPrivate: form.toggleValue,
                      avatarUrl: iconUrl || form.avatarDataUrl || c.avatarUrl,
                      bannerUrl: bannerUrl || form.bannerDataUrl || c.bannerUrl,
                    }));
                    showToast(`Updated ${slug}`);
                  }}
                  onToggleJoinCommunity={toggleJoinCommunityBySlug}
                  onVote={(id, dir) => {
                    const target = squadPosts.find((p) => p.id === id);
                    const cur = (target?.userVote || 0) as -1 | 0 | 1;
                    const updated = applySilentSquadVote(target?.score || 0, target?.downvotes || 0, cur, dir);
                    const seq = (squadVoteSeqRef.current[id] || 0) + 1;
                    squadVoteSeqRef.current[id] = seq;
                    setSquadPosts((prev) =>
                      prev.map((p) =>
                        p.id === id ? { ...p, userVote: updated.vote, score: updated.upvotes, downvotes: updated.downvotes } : p,
                      ),
                    );
                    if (authUserId && isUuid(id)) {
                      void setSquadVote(id, updated.vote).then((res) => {
                        if (res && res.ok && squadVoteSeqRef.current[id] === seq) {
                          setSquadPosts((prev) =>
                            prev.map((p) =>
                              p.id === id ? { ...p, userVote: res.vote, score: res.upvotes, downvotes: res.downvotes } : p,
                            ),
                          );
                        }
                      });
                    }
                  }}
                  onToggleJoin={(id) => {
                    const target = squadPosts.find((p) => p.id === id);
                    if (target) void toggleJoinCommunityBySlug(target.community);
                  }}
                  onAddComment={(id, body, mask, parentCommentId, linkPreview, mediaUrl) => {
                    const tempId = `sc-${Date.now()}`;
                    const isOrg = Boolean(user.subscriptionTier?.startsWith('org_') || user.avatarShape === 'square');
                    const newComment: SquadComment = {
                      id: tempId,
                      authorId: authUserId || undefined,
                      author: mask ? 'Anonymous' : user.handle,
                      authorAvatarUrl: mask ? undefined : user.avatarUrl,
                      authorAvatarShape: mask ? undefined : user.avatarShape,
                      authorVerified: !mask && user.verified,
                      authorIsOrg: !mask && isOrg,
                      authorIsGov: !mask && user.isGov,
                      affiliatedOrg: mask ? undefined : user.affiliatedOrg,
                      affiliatedOrgAvatarUrl: mask ? undefined : user.affiliatedOrgAvatarUrl,
                      campus,
                      timeAgo: 'now',
                      body,
                      mediaUrl: mediaUrl || undefined,
                      linkPreview: linkPreview ?? null,
                      score: 1,
                      anonymousMask: mask,
                    };
                    const insertNested = (list: SquadComment[]): SquadComment[] =>
                      list.map((c) => {
                        if (c.id === parentCommentId) {
                          return { ...c, children: [...(c.children ?? []), newComment] };
                        }
                        if (c.children?.length) {
                          return { ...c, children: insertNested(c.children) };
                        }
                        return c;
                      });
                    const replaceId = (list: SquadComment[], realId: string): SquadComment[] =>
                      list.map((c) => ({
                        ...c,
                        id: c.id === tempId ? realId : c.id,
                        children: c.children?.length ? replaceId(c.children, realId) : c.children,
                      }));
                    setSquadPosts((prev) =>
                      prev.map((p) =>
                        p.id === id
                          ? {
                              ...p,
                              replyCount: Math.max(p.replyCount ?? 0, countSquadCommentsAll(p.comments)) + 1,
                              comments: parentCommentId
                                ? insertNested(p.comments)
                                : [...p.comments, newComment],
                            }
                          : p,
                      ),
                    );
                    if (authUserId && isUuid(id)) {
                      const mappedParent = parentCommentId ? (tempToRealCommentIdRef.current.get(parentCommentId) || parentCommentId) : null;
                      const resolvedParent = mappedParent && isUuid(mappedParent) ? mappedParent : null;
                      void insertComment(id, authUserId, body, resolvedParent, mask, mediaUrl || null, linkPreview).then((res) => {
                        if (res?.id) {
                          tempToRealCommentIdRef.current.set(tempId, res.id);
                          setSquadPosts((prev) =>
                            prev.map((p) => (p.id === id ? { ...p, comments: replaceId(p.comments, res.id) } : p)),
                          );
                        }
                      });
                    }
                    showToast(mask ? 'Posted anonymously' : 'Comment posted');
                  }}
                  onDeleteComment={async (postId, commentId, body) => {
                    const prevSquad = squadPosts;
                    setSquadPosts((prev) =>
                      prev.map((p) => {
                        if (p.id !== postId) return p;
                        const { next, removed } = removeSquadCommentTree(p.comments, commentId);
                        return {
                          ...p,
                          comments: next,
                          replyCount: Math.max(countSquadCommentsAll(next), (p.replyCount ?? 0) - removed),
                        };
                      }),
                    );
                    if (authUserId) {
                      const resolvedId = tempToRealCommentIdRef.current.get(commentId) || commentId;
                      const ok = await deleteOwnCommentAny(resolvedId, postId, body);
                      if (!ok) {
                        setSquadPosts(prevSquad);
                        showToast('Could not delete comment');
                        return;
                      }
                    }
                    showToast('Comment deleted');
                  }}
                  onToggleCommentLike={(postId, commentId) => {
                    setSquadPosts((prev) =>
                      prev.map((s) =>
                        s.id === postId
                          ? {
                              ...s,
                              comments: updateSquadCommentTree(s.comments, commentId, (c) => ({
                                ...c,
                                liked: !c.liked,
                                score: Math.max(0, c.score + (c.liked ? -1 : 1)),
                              })),
                            }
                          : s,
                      ),
                    );
                    if (authUserId && isUuid(commentId)) void toggleCommentEngagement(commentId, 'like');
                  }}
                  onToggleCommentRepost={(postId, commentId) => {
                    setSquadPosts((prev) =>
                      prev.map((s) =>
                        s.id === postId
                          ? {
                              ...s,
                              comments: updateSquadCommentTree(s.comments, commentId, (c) => ({
                                ...c,
                                reposted: !c.reposted,
                                reposts: Math.max(0, (c.reposts ?? 0) + (c.reposted ? -1 : 1)),
                              })),
                            }
                          : s,
                      ),
                    );
                    if (authUserId && isUuid(commentId)) {
                      void toggleCommentEngagement(commentId, 'repost').then(() =>
                        listFeedRepostedComments(20).then(setFeedRepostedComments),
                      );
                    }
                  }}
                  onToggleCommentBookmark={(postId, commentId) => {
                    let nowSaved = false;
                    setSquadPosts((prev) =>
                      prev.map((s) =>
                        s.id === postId
                          ? {
                              ...s,
                              comments: updateSquadCommentTree(s.comments, commentId, (c) => {
                                nowSaved = !c.bookmarked;
                                return { ...c, bookmarked: nowSaved };
                              }),
                            }
                          : s,
                      ),
                    );
                    if (authUserId && isUuid(commentId)) {
                      void toggleCommentEngagement(commentId, 'bookmark').then(() =>
                        listBookmarkedComments(60).then(setBookmarkedComments),
                      );
                    }
                    showToast(nowSaved ? 'Comment bookmarked' : 'Removed from Bookmarks');
                  }}
                  onQuoteComment={(sq, c) =>
                    openCommentQuote({
                      id: c.id,
                      authorName: c.author,
                      handle: c.author.replace(/^u\//, ''),
                      campus: c.campus,
                      initials: c.author.slice(0, 2).toUpperCase(),
                      accentColor: '#2C2C32',
                      timeAgo: c.timeAgo,
                      body: c.body,
                      isComment: true,
                      parentPostId: sq.id,
                      parentPostKind: 'squad',
                      parentCommunitySlug: sq.community,
                    })
                  }
                  onToggleBookmarkSquad={(id) => {
                    const target = squadPosts.find((s) => s.id === id);
                    const nextActive = !target?.bookmarked;
                    setSquadPosts((prev) => prev.map((s) => (s.id === id ? { ...s, bookmarked: nextActive } : s)));
                    if (isUuid(id)) syncEngagement(id, 'bookmark', nextActive);
                    showToast(target?.bookmarked ? 'Removed from Bookmarks' : 'Added to Bookmarks');
                  }}
                  onOpenPostMarket={openMarketForSquadPost}
                  onOpenRepostMenu={(sq) => setRepostSheetSquad(sq)}
                  onOpenShareSheet={(sq) => setShareSheetSquadId(sq.id)}
                  onShareComment={(sq, c) => setShareSheetComment({
                    authorName: c.author,
                    authorHandle: c.author.replace(/^u\//, ''),
                    body: c.body,
                    postId: sq.id,
                    postKind: 'squad',
                  })}
                  onOpenMedia={(items, idx, meta) => setLightbox({ items, initialIndex: idx, ...meta })}
                  onOpenUrl={(url) => setBrowserUrl(url)}
                  onUncrosspost={handleUncrosspostSquad}
                  onToast={showToast}
                />
              )}

              {activeTab === 'vibe' && (
                <VibeMatchView
                  campus={campus}
                  dataSaver={dataSaver}
                  currentUserId={authUserId}
                  currentUserName={user.name}
                  currentUserHandle={user.handle}
                  currentUserAvatarUrl={user.avatarUrl}
                  currentUserAvatarShape={user.avatarShape}
                  currentUserVerified={user.verified}
                  currentUserIsOrg={Boolean(user.subscriptionTier?.startsWith('org_'))}
                  currentUserIsGov={Boolean(user.isGov || user.subscriptionTier?.startsWith('gov_'))}
                  currentUserAffiliatedOrg={user.affiliatedOrg}
                  currentUserAffiliatedOrgAvatarUrl={user.affiliatedOrgAvatarUrl}
                  onAddFriend={(peer: VibePeer) => {
                    if (authUserId && peer.handle) {
                      void toggleFollow(peer.handle);
                    }
                    setThreads((prev) => {
                      if (prev.some((t) => t.peerUserId === peer.id || t.name === peer.name)) return prev;
                      return [
                        {
                          id: `ch-vibe-${peer.id}`,
                          type: 'dm',
                          name: peer.name,
                          subtitle: `Matched on VibeMatch · ${peer.campus}`,
                          initials: peer.initials,
                          avatarUrl: peer.avatarUrl,
                          accentColor: peer.accentColor,
                          avatarShape: peer.avatarShape || 'circle',
                          verified: peer.verifiedEdu,
                          peerUserId: peer.id,
                          peerHandle: peer.handle,
                          unread: 1,
                          lastTime: 'now', lastActivityAtMs: Date.now(),
                          encrypted: true,
                          online: true,
                          messages: [{ id: `sys-${Date.now()}`, sender: 'system', text: `Added ${peer.name} from VibeMatch.`, time: 'now' }],
                        },
                        ...prev,
                      ];
                    });
                    showToast(`Added ${peer.name} to DMs`);
                  }}
                  onToast={showToast}
                />
              )}

              {activeTab === 'reels' && (
                <ReelsView
                  reels={reels}
                  currentUser={user}
                  currentUserId={authUserId ?? undefined}
                  dataSaver={dataSaver}
                  initialReelId={openReelId}
                  initialOpenComments={openReelComments}
                  initialCommentId={openReelCommentId}
                  focusCommentNonce={commentFocusNonce}
                  initialCommentReelId={initialThread === 'reel-comments' ? 'rl-1' : null}
                  repostedReelNotes={repostedReelNotes}
                  rankingSignals={rankingSignals}
                  rankingEpoch={rankingEpoch}
                  onToggleLike={(id) => {
                    const target = reels.find((r) => r.id === id);
                    const nextActive = !target?.liked;
                    setReels((prev) => prev.map((r) => (r.id === id ? { ...r, liked: nextActive, likes: r.likes + (nextActive ? 1 : -1) } : r)));
                    if (isUuid(id)) syncEngagement(id, 'like', nextActive);
                  }}
                  onToggleBookmark={(id) => {
                    const target = reels.find((r) => r.id === id);
                    const nextActive = !target?.bookmarked;
                    setReels((prev) => prev.map((r) => (r.id === id ? { ...r, bookmarked: nextActive } : r)));
                    if (isUuid(id)) syncEngagement(id, 'bookmark', nextActive);
                    showToast(target?.bookmarked ? 'Removed from Bookmarks' : 'Added to Bookmarks');
                  }}
                  onToggleReelRepost={(r) => {
                    const isRep = Object.prototype.hasOwnProperty.call(repostedReelNotes, r.id);
                    handleSetReelRepost(r.id, !isRep, undefined, false);
                    showToast(isRep ? 'Removed repost' : 'Reposted · Tap pill to add a thought');
                  }}
                  onToggleCommentLike={(reelId, commentId) => {
                    setReels((prev) =>
                      prev.map((r) =>
                        r.id !== reelId
                          ? r
                          : {
                              ...r,
                              comments: r.comments.map((c) =>
                                c.id === commentId
                                  ? { ...c, liked: !c.liked, likes: Math.max(0, c.likes + (c.liked ? -1 : 1)) }
                                  : {
                                      ...c,
                                      replies: c.replies?.map((rep) =>
                                        rep.id === commentId
                                          ? { ...rep, liked: !rep.liked, likes: Math.max(0, rep.likes + (rep.liked ? -1 : 1)) }
                                          : rep,
                                      ),
                                    },
                              ),
                            },
                      ),
                    );
                    if (authUserId && isUuid(commentId)) void toggleCommentEngagement(commentId, 'like');
                  }}
                  onToggleCommentRepost={(reelId, commentId) => {
                    setReels((prev) =>
                      prev.map((r) =>
                        r.id !== reelId
                          ? r
                          : {
                              ...r,
                              comments: r.comments.map((c) =>
                                c.id === commentId
                                  ? { ...c, reposted: !c.reposted, reposts: Math.max(0, (c.reposts ?? 0) + (c.reposted ? -1 : 1)) }
                                  : {
                                      ...c,
                                      replies: c.replies?.map((rep) =>
                                        rep.id === commentId
                                          ? { ...rep, reposted: !rep.reposted, reposts: Math.max(0, (rep.reposts ?? 0) + (rep.reposted ? -1 : 1)) }
                                          : rep,
                                      ),
                                    },
                              ),
                            },
                      ),
                    );
                    if (authUserId && isUuid(commentId)) {
                      void toggleCommentEngagement(commentId, 'repost').then(() =>
                        listFeedRepostedComments(20).then(setFeedRepostedComments),
                      );
                    }
                  }}
                  onToggleCommentBookmark={(reelId, commentId) => {
                    let nowSaved = false;
                    setReels((prev) =>
                      prev.map((r) =>
                        r.id !== reelId
                          ? r
                          : {
                              ...r,
                              comments: r.comments.map((c) => {
                                if (c.id === commentId) {
                                  nowSaved = !c.bookmarked;
                                  return { ...c, bookmarked: nowSaved };
                                }
                                return {
                                  ...c,
                                  replies: c.replies?.map((rep) => {
                                    if (rep.id === commentId) {
                                      nowSaved = !rep.bookmarked;
                                      return { ...rep, bookmarked: nowSaved };
                                    }
                                    return rep;
                                  }),
                                };
                              }),
                            },
                      ),
                    );
                    if (authUserId && isUuid(commentId)) {
                      void toggleCommentEngagement(commentId, 'bookmark').then(() =>
                        listBookmarkedComments(60).then(setBookmarkedComments),
                      );
                    }
                    showToast(nowSaved ? 'Comment bookmarked' : 'Removed from Bookmarks');
                  }}
                  onQuoteComment={(reel, c) =>
                    openCommentQuote({
                      id: c.id,
                      authorName: c.user,
                      handle: c.user.replace(/^@/, ''),
                      campus: reel.creator.campus,
                      avatarUrl: c.avatarUrl,
                      avatarShape: c.isOrg ? 'square' : 'circle',
                      initials: c.initials,
                      accentColor: c.color,
                      verified: c.verified,
                      isGov: c.isGov,
                      affiliatedOrg: c.affiliatedOrg,
                      affiliatedOrgAvatarUrl: c.affiliatedOrgAvatarUrl,
                      timeAgo: c.timeAgo,
                      body: c.text,
                      isComment: true,
                      parentPostId: reel.id,
                      parentPostKind: 'reel',
                    })
                  }
                  onToggleFollow={async (id) => {
                    const target = reels.find((r) => r.id === id);
                    const nextFol = !target?.followingCreator;
                    setReels((prev) => prev.map((r) => (r.id === id ? { ...r, followingCreator: nextFol } : r)));
                    if (target?.creator.handle && authUserId) {
                      const res = await toggleFollow(target.creator.handle);
                      if (!res) {
                        setReels((prev) => prev.map((r) => (r.id === id ? { ...r, followingCreator: !nextFol } : r)));
                        showToast('Could not update follow');
                      } else {
                        setReels((prev) => prev.map((r) => (r.creator.handle === target.creator.handle ? { ...r, followingCreator: res.following } : r)));
                      }
                    }
                  }}
                  onAddComment={(id, text, parentCommentId, anonymousMask, mediaUrl) => {
                    const useAnon = Boolean(anonymousMask);
                    const tempId = `rc-${Date.now()}`;
                    const targetReel = reels.find((r) => r.id === id);
                    const normalizedParentId = parentCommentId
                      ? (targetReel?.comments.find((c) => c.id === parentCommentId || (c.replies || []).some((rp) => rp.id === parentCommentId))?.id || parentCommentId)
                      : undefined;
                    setReels((prev) =>
                      prev.map((r) => {
                        if (r.id !== id) return r;
                        const entry = {
                          id: tempId,
                          authorId: authUserId || undefined,
                          user: useAnon ? 'Anonymous' : user.handle,
                          avatarUrl: useAnon ? undefined : user.avatarUrl,
                          avatarShape: useAnon ? ('circle' as const) : user.avatarShape,
                          initials: useAnon ? '?' : user.initials,
                          color: useAnon ? '#2C2C32' : user.accentColor,
                          verified: !useAnon && Boolean(user.verified),
                          isOrg: !useAnon && Boolean(user.subscriptionTier?.startsWith('org_')),
                          isGov: !useAnon && (user.subscriptionTier === 'gov_school' || Boolean(user.isGov)),
                          affiliatedOrg: useAnon ? undefined : user.affiliatedOrg,
                          affiliatedOrgAvatarUrl: useAnon ? undefined : user.affiliatedOrgAvatarUrl,
                          text,
                          mediaUrl: mediaUrl || undefined,
                          timeAgo: 'now',
                          likes: 0,
                          isCreator: !useAnon && r.creator.handle === user.handle,
                          anonymousMask: useAnon,
                        };
                        return {
                          ...r,
                          commentCount: Math.max(r.commentCount ?? 0, countReelCommentsAll(r.comments)) + 1,
                          comments: normalizedParentId
                            ? appendReelReplyTree(r.comments, normalizedParentId, entry)
                            : [...r.comments, entry],
                        };
                      }),
                    );
                    if (authUserId && isUuid(id)) {
                      const mappedParent = normalizedParentId ? (tempToRealCommentIdRef.current.get(normalizedParentId) || normalizedParentId) : null;
                      const resolvedParent = mappedParent && isUuid(mappedParent) ? mappedParent : null;
                      void insertComment(id, authUserId, text, resolvedParent, useAnon, mediaUrl || null).then((res) => {
                        if (res?.id) {
                          tempToRealCommentIdRef.current.set(tempId, res.id);
                          setReels((prev) =>
                            prev.map((r) =>
                              r.id !== id
                                ? r
                                : {
                                    ...r,
                                    comments: r.comments.map((c) => ({
                                      ...c,
                                      id: c.id === tempId ? res.id : c.id,
                                      replies: c.replies?.map((rp) => (rp.id === tempId ? { ...rp, id: res.id } : rp)),
                                    })),
                                  },
                            ),
                          );
                        } else {
                          showToast('Could not save comment');
                        }
                      });
                    }
                  }}
                  onDeleteComment={async (reelId, commentId, body) => {
                    const snapshot = reels;
                    setReels((prev) =>
                      prev.map((r) => {
                        if (r.id !== reelId) return r;
                        const { next, removed } = removeReelCommentTree(r.comments, commentId);
                        return {
                          ...r,
                          commentCount: Math.max(countReelCommentsAll(next), (r.commentCount ?? 0) - removed),
                          comments: next,
                        };
                      }),
                    );
                    if (authUserId) {
                      const resolvedId = tempToRealCommentIdRef.current.get(commentId) || commentId;
                      const ok = await deleteOwnCommentAny(resolvedId, reelId, body);
                      if (!ok) {
                        setReels(snapshot);
                        showToast('Could not delete comment');
                        return;
                      }
                    }
                    showToast('Comment deleted');
                  }}
                  onOpenPostMarket={openMarketForReel}
                  onOpenPostAnalytics={(id) => setActivePostAnalyticsId(id)}
                  onTipCreator={(reel) => {
                    if (!reel.creator.id || !isUuid(reel.creator.id)) { showToast('Sign in to tip creators'); return; }
                    setTipTarget({ creatorId: reel.creator.id, handle: reel.creator.handle, postId: isUuid(reel.id) ? reel.id : undefined });
                  }}
                  onOpenShareSheet={(r) => setShareSheetReelId(r.id)}
                  onShareComment={(reel, c) => setShareSheetComment({
                    authorName: c.user,
                    authorHandle: c.user.replace(/^@+/, ''),
                    body: c.text,
                    postId: reel.id,
                    postKind: 'reel',
                  })}
                  onOpenRepostNote={(r) => setRepostNoteReelId(r.id)}
                  onOpenProfile={openProfileByHandle}
                  onSearchHashtag={(tag) => {
                    setSearchInitialTab('top');
                    setShowSearch(true);
                    showToast(`Searching ${tag}`);
                  }}
                  onOpenCommunity={openCommunityPage}
                  onEditReel={(r) =>
                    openEditContent({
                      kind: 'reel',
                      id: r.id,
                      body: r.caption,
                      soundTitle: r.soundTitle,
                      mediaItems: r.videoUrl
                        ? [{ url: r.videoUrl, type: 'video', thumbnailUrl: r.thumbnailUrl }]
                        : r.thumbnailUrl
                          ? [{ url: r.thumbnailUrl, type: 'image' }]
                          : [],
                      editCount: r.editCount,
                    })
                  }
                  onEditComment={(reelId, c) =>
                    openEditContent({
                      kind: 'comment',
                      id: c.id,
                      postId: reelId,
                      body: c.text,
                      editCount: c.editCount,
                    })
                  }
                  onOpenEditHistory={(r) => openEditHistory('post', r.id, 'Reel edit history')}
                  onOpenCommentEditHistory={(c) => openEditHistory('comment', c.id, 'Comment edit history')}
                  onDeleteReel={deletePostEverywhere}
                  onToast={showToast}
                />
              )}

              {activeTab === 'chat' && (
                <ChatHubView
                  threads={threads}
                  servers={servers}
                  isLoading={isHydratingFeed}
                  initialThreadId={chatInitialThreadId}
                  authUserId={authUserId}
                  onRefreshChats={() => {
                    if (authUserId) void hydrateLiveData(authUserId, { force: true });
                  }}
                  onOpenUrl={(url) => setBrowserUrl(url)}
                  onLoadOlderMessages={async (threadId: string) => {
                    if (!authUserId || !isUuid(threadId)) return false;
                    const targetThread = threadsRef.current.find((t) => t.id === threadId);
                    const oldestIso = targetThread?.messages?.find((m) => m.createdAtIso)?.createdAtIso || new Date().toISOString();
                    const rows = await fetchOlderMessages(threadId, oldestIso, 40);
                    if (!rows.length) return false;
                    setThreads((prev) =>
                      prev.map((t) => {
                        if (t.id !== threadId) return t;
                        const existingIds = new Set(t.messages.map((m) => m.id));
                        const older = rows
                          .filter((r: any) => !existingIds.has(String(r.id)))
                          .map((r: any) => {
                            const isMe = String(r.sender_id) === authUserId;
                            return {
                              id: String(r.id),
                              sender: (isMe ? 'me' : 'them') as 'me' | 'them',
                              senderName: isMe ? user.name : t.name,
                              text: String(r.body || ''),
                              time: r.created_at ? new Date(r.created_at).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : '',
                              createdAtIso: r.created_at ? String(r.created_at) : undefined,
                              mediaUrl: r.media_url ? String(r.media_url) : undefined,
                              mediaType: (r.media_type === 'image' || r.media_type === 'video' ? r.media_type : undefined) as 'image' | 'video' | undefined,
                              isVoiceNote: r.media_type === 'voice',
                              voiceDuration: r.voice_duration ? String(r.voice_duration) : undefined,
                              attachment: r.attachment_json || undefined,
                              status: 'seen' as const,
                            };
                          });
                        return { ...t, messages: [...older, ...t.messages] };
                      }),
                    );
                    return rows.length >= 40;
                  }}
                  currentUserHandle={user.handle}
                  currentUserTier={user.subscriptionTier || 'free'}
                  currentUserVerified={Boolean(user.verified)}
                  currentUserIsOrg={Boolean(user.subscriptionTier?.startsWith('org_') || user.avatarShape === 'square')}
                  currentUserIsGov={user.subscriptionTier === 'gov_school' || Boolean(user.isGov)}
                  currentUserAffiliatedOrg={user.affiliatedOrg}
                  currentUserAffiliatedOrgAvatarUrl={user.affiliatedOrgAvatarUrl}
                  onToggleJoinAlerts={(tid, enabled) => {
                    const cur = threads.find((t) => t.id === tid);
                    if (!cur) return;
                    const prevVal = cur.notifyMemberJoins !== false;
                    setThreads((prev) => prev.map((t) => (t.id === tid ? { ...t, notifyMemberJoins: enabled } : t)));
                    if (authUserId && isUuid(tid)) {
                      void setGroupJoinNotifications(tid, enabled).then((res) => {
                        if (!res.ok) {
                          setThreads((prev) => prev.map((t) => (t.id === tid ? { ...t, notifyMemberJoins: prevVal } : t)));
                          showToast(res.error || 'Could not update member alert setting.');
                        } else {
                          showToast(enabled ? 'New member alerts enabled' : 'New member alerts turned off');
                        }
                      });
                    } else {
                      showToast(enabled ? 'New member alerts enabled' : 'New member alerts turned off');
                    }
                  }}
                  onSetGroupSlowMode={(tid, seconds) => {
                    const cur = threads.find((t) => t.id === tid);
                    if (!cur) return;
                    const prevVal = cur.slowModeSeconds || 0;
                    const label = seconds <= 0
                      ? 'Slow mode turned off'
                      : `Slow mode set to ${seconds >= 60 && seconds % 60 === 0 ? `${seconds / 60}m` : `${seconds}s`}`;
                    setThreads((prev) => prev.map((t) => (t.id === tid ? { ...t, slowModeSeconds: seconds } : t)));
                    if (authUserId && isUuid(tid)) {
                      void setGroupSlowMode(tid, seconds).then((res) => {
                        if (!res.ok) {
                          setThreads((prev) => prev.map((t) => (t.id === tid ? { ...t, slowModeSeconds: prevVal } : t)));
                          showToast(res.error || 'Could not update slow mode.');
                        } else {
                          showToast(label);
                        }
                      });
                    } else {
                      showToast(label);
                    }
                  }}
                  onTogglePinThread={(tid) => {
                    const cur = threads.find((t) => t.id === tid);
                    if (!cur) return;
                    const nextPinned = !cur.pinned;
                    setThreads((prev) => prev.map((t) => (t.id === tid ? { ...t, pinned: nextPinned } : t)));
                    if (authUserId && isUuid(tid)) {
                      void togglePinConversation(tid).then((res) => {
                        if (!res.ok) {
                          setThreads((prev) => prev.map((t) => (t.id === tid ? { ...t, pinned: !nextPinned } : t)));
                          showToast(res.error === 'limit_reached' ? `Pin limit reached (${res.limit} chats). Upgrade for more.` : 'Could not update pinned chat.');
                        } else {
                          showToast(nextPinned ? 'Chat pinned' : 'Chat unpinned');
                        }
                      });
                    } else {
                      showToast(nextPinned ? 'Chat pinned' : 'Chat unpinned');
                    }
                  }}
                  onTogglePinMessage={(tid, mid) => {
                    const cur = threads.find((t) => t.id === tid);
                    if (!cur) return;
                    const prevIds = cur.pinnedMessageIds || [];
                    const already = prevIds.includes(mid);
                    const nextIds = already ? prevIds.filter((x) => x !== mid) : [mid, ...prevIds];
                    setThreads((prev) => prev.map((t) => (t.id === tid ? { ...t, pinnedMessageIds: nextIds } : t)));
                    if (authUserId && isUuid(tid) && isUuid(mid)) {
                      void togglePinMessage(tid, mid).then((res) => {
                        if (!res.ok) {
                          setThreads((prev) => prev.map((t) => (t.id === tid ? { ...t, pinnedMessageIds: prevIds } : t)));
                          showToast(res.error === 'limit_reached' ? `Pin limit reached (${res.limit} messages). Upgrade for more.` : 'Could not update pinned message.');
                        } else {
                          showToast(already ? 'Message unpinned' : 'Message pinned');
                        }
                      });
                    } else {
                      showToast(already ? 'Message unpinned' : 'Message pinned');
                    }
                  }}
                  onOpenStoryReply={({ storyId, authorHandle, mediaUrl, isVideo, authorName, caption }) => {
                    const allGroups = selfStory && selfStory.slides.length > 0 ? [selfStory, ...stories] : stories;
                    let hitIdx = -1;
                    let hitSlideId: string | null = null;
                    if (storyId) {
                      allGroups.forEach((g, gi) => {
                        const s = g.slides.find((sl) => sl.id === storyId);
                        if (s) { hitIdx = gi; hitSlideId = s.id; }
                      });
                    }
                    if (hitIdx < 0 && authorHandle) {
                      const clean = authorHandle.replace(/^@+/, '').toLowerCase();
                      hitIdx = allGroups.findIndex((g) => g.handle.toLowerCase() === clean);
                    }
                    if (hitIdx >= 0) {
                      setOpenStorySlideId(hitSlideId);
                      setOpenStoryIdx(selfStory && selfStory.slides.length > 0 ? (hitIdx === 0 ? -1 : hitIdx - 1) : hitIdx);
                    } else if (mediaUrl) {
                      setLightbox({
                        items: [{ url: mediaUrl, type: isVideo ? 'video' : 'image' }],
                        initialIndex: 0,
                        authorName: authorName || authorHandle || 'Story',
                        authorHandle: authorHandle || '',
                        caption: caption || '',
                        isChatMedia: true,
                      });
                    } else {
                      showToast('This story has expired');
                    }
                  }}
                  onLoadMessageReaders={(mid) => (authUserId && isUuid(mid) ? listMessageReaders(mid) : Promise.resolve({ totalMembers: 0, readers: [] }))}
                  feedPosts={posts}
                  feedSquads={squadPosts}
                  campus={campus}
                  onOpenMedia={(items, idx, meta) => setLightbox({ items, initialIndex: idx, ...meta, isChatMedia: true })}
                  onSendMoneyInChat={(thread) => setChatSendTarget({ handle: thread.peerHandle || thread.name, conversationId: isUuid(thread.id) ? thread.id : undefined })}
                  onOpenWallet={() => setSheet('wallet')}
                  onOpenSharedPost={(pid, kind) => {
                    setChatRoomOpen(false);
                    void openContentTarget(pid, null, kind, null);
                  }}
                  onSendRichMessage={(threadId, opts) => {
                    const msgId = `m-${Date.now()}`;
                    const nowIso = new Date().toISOString();
                    const previewLabel = opts.isVoiceNote
                      ? `Voice note (${opts.voiceDuration || '0:01'})`
                      : opts.mediaType === 'gif'
                        ? 'GIF'
                        : opts.mediaType === 'image'
                          ? 'Photo'
                          : opts.mediaType === 'video'
                            ? 'Video'
                            : opts.attachment?.kind === 'location'
                              ? `Location: ${opts.attachment.label || 'Pin'}`
                              : opts.attachment?.kind === 'post'
                                ? 'Shared a post'
                                : opts.text;
                    setThreads((prev) =>
                      prev.map((t) =>
                        t.id !== threadId
                          ? t
                          : {
                              ...t,
                              subtitle: previewLabel,
                              lastTime: 'now', lastActivityAtMs: Date.now(),
                              messages: [
                                ...t.messages,
                                {
                                  id: msgId,
                                  sender: 'me',
                                  senderName: user.name,
                                  text: opts.text,
                                  time: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
                                  createdAtIso: nowIso,
                                  mediaUrl: opts.mediaUrl,
                                  mediaType: opts.mediaType,
                                  isVoiceNote: opts.isVoiceNote,
                                  voiceDuration: opts.voiceDuration,
                                  attachment: opts.attachment,
                                  status: 'sent',
                                },
                              ],
                            },
                      ),
                    );
                    if (authUserId && isUuid(threadId)) {
                      void sendMessageDetailed(threadId, authUserId, opts.text, null, {
                        mediaUrl: opts.mediaUrl,
                        mediaType: opts.mediaType,
                        isVoiceNote: opts.isVoiceNote,
                        voiceDuration: opts.voiceDuration,
                        attachment: opts.attachment as Record<string, any> | undefined,
                      }).then((res) => {
                        if (res.ok) {
                          setThreads((prev) =>
                            prev.map((t) => {
                              if (t.id !== threadId) return t;
                              if (t.messages.some((m) => m.id === res.id)) {
                                return { ...t, messages: t.messages.filter((m) => m.id !== msgId) };
                              }
                              return { ...t, messages: t.messages.map((m) => (m.id === msgId ? { ...m, id: res.id } : m)) };
                            }),
                          );
                        } else {
                          setThreads((prev) =>
                            prev.map((t) =>
                              t.id !== threadId
                                ? t
                                : { ...t, messages: t.messages.filter((m) => m.id !== msgId) },
                            ),
                          );
                          const rawErr = res.error || '';
                          const msg = rawErr.includes('dm_request_media_disabled')
                            ? 'Recipient only accepts text in message requests.'
                            : friendlyError(rawErr, 'Message could not be sent.');
                          showToast(msg);
                        }
                      });
                    }
                  }}
                  onCreateGroup={async (form) => {
                    if (!authUserId) { showToast('Sign in to create a group chat'); return; }
                    const avatarUrl = form.avatarFile ? await uploadKruzMedia(authUserId, form.avatarFile, 'groups') : null;
                    const bannerUrl = form.bannerFile ? await uploadKruzMedia(authUserId, form.bannerFile, 'groups') : null;
                    const { data, error } = await supabase.rpc('create_group_chat', {
                      p_title: form.name,
                      p_description: form.description,
                      p_rules: form.rules,
                      p_avatar_url: avatarUrl,
                      p_banner_url: bannerUrl,
                      p_accent_color: '#FF4F04',
                      p_is_public: form.toggleValue,
                    });
                    if (error || !data) { showToast(friendlyError(error, 'Could not create group')); return; }
                    setThreads((prev) => [{
                      id: String(data.id),
                      type: 'group',
                      name: form.name,
                      subtitle: form.description || 'Group created',
                      initials: form.name.slice(0, 2).toUpperCase(),
                      avatarUrl: avatarUrl || form.avatarDataUrl,
                      bannerUrl: bannerUrl || form.bannerDataUrl,
                      description: form.description,
                      rules: form.rules,
                      inviteCode: data.invite_code || undefined,
                      isPublic: form.toggleValue,
                      isAdmin: true,
                      creatorId: authUserId,
                      accentColor: '#FF4F04',
                      avatarShape: 'square',
                      unread: 0,
                      lastTime: 'now', lastActivityAtMs: Date.now(),
                      encrypted: false,
                      memberCount: 1,
                      messages: [{ id: `sys-${Date.now()}`, sender: 'system', text: `Created group ${form.name}.`, time: 'now' }],
                    }, ...prev]);
                    showToast(`Group created${data.invite_code ? ` (${data.invite_code})` : ''}`);
                  }}
                  onUpdateGroup={async (groupId, form) => {
                    if (!authUserId) return;
                    const avatarUrl = form.avatarFile ? await uploadKruzMedia(authUserId, form.avatarFile, 'groups') : null;
                    const bannerUrl = form.bannerFile ? await uploadKruzMedia(authUserId, form.bannerFile, 'groups') : null;
                    const { error } = await supabase.rpc('update_group_chat', {
                      p_conversation_id: groupId,
                      p_title: form.name,
                      p_description: form.description,
                      p_rules: form.rules,
                      p_avatar_url: avatarUrl,
                      p_banner_url: bannerUrl,
                      p_is_public: form.toggleValue,
                    });
                    if (error) { showToast(friendlyError(error, 'Could not update group')); return; }
                    setThreads((prev) => prev.map((t) => t.id !== groupId ? t : {
                      ...t,
                      name: form.name,
                      description: form.description,
                      rules: form.rules,
                      isPublic: form.toggleValue,
                      avatarUrl: avatarUrl || form.avatarDataUrl || t.avatarUrl,
                      bannerUrl: bannerUrl || form.bannerDataUrl || t.bannerUrl,
                    }));
                    showToast('Group updated');
                  }}
                  onJoinGroupByCode={async (code) => {
                    if (!authUserId) { showToast('Sign in to join groups'); return; }
                    const { data, error } = await supabase.rpc('join_group_chat', { p_conversation_id: null, p_invite_code: code });
                    if (error || !data) { showToast(friendlyError(error, 'Invalid invite code')); return; }
                    setThreads((prev) => prev.some((t) => t.id === data.id) ? prev : [{
                      id: String(data.id),
                      type: 'group',
                      name: String(data.title || 'Group'),
                      subtitle: String(data.description || 'Joined group'),
                      initials: String(data.title || 'GC').slice(0, 2).toUpperCase(),
                      avatarUrl: data.avatar_url || undefined,
                      bannerUrl: data.banner_url || undefined,
                      description: String(data.description || ''),
                      rules: Array.isArray(data.rules) ? data.rules : [],
                      inviteCode: data.invite_code || undefined,
                      isPublic: Boolean(data.is_public),
                      isAdmin: Boolean(data.is_admin),
                      accentColor: String(data.accent_color || '#FF4F04'),
                      avatarShape: 'square',
                      unread: 0,
                      lastTime: 'now', lastActivityAtMs: Date.now(),
                      encrypted: false,
                      memberCount: Number(data.members_count || 1),
                      messages: [],
                    }, ...prev]);
                    showToast(`Joined ${data.title}`);
                  }}
                  onJoinPublicGroup={async (grp) => {
                    if (!authUserId) { showToast('Sign in to join groups'); return; }
                    const { error } = await supabase.rpc('join_group_chat', { p_conversation_id: grp.id, p_invite_code: null });
                    if (error) { showToast(friendlyError(error, 'Could not join group')); return; }
                    setThreads((prev) => prev.some((t) => t.id === grp.id) ? prev : [{ ...grp, memberCount: (grp.memberCount || 1) + 1, lastTime: 'now', lastActivityAtMs: Date.now() }, ...prev]);
                    showToast(`Joined ${grp.name}`);
                  }}
                  onLeaveGroup={async (groupId) => {
                    setThreads((prev) => prev.filter((t) => t.id !== groupId));
                    if (authUserId) await supabase.rpc('leave_group_chat', { p_conversation_id: groupId });
                    showToast('Left group');
                  }}
                  onStartDmWithUser={async (otherId, dName, dHandle) => {
                    if (!authUserId) { showToast('Sign in to start a chat'); return; }
                    const { data, error } = await supabase.rpc('start_or_get_dm', { p_other_user_id: otherId });
                    if (error || !data) { showToast(friendlyError(error, 'Could not start chat')); return; }
                    const convId = String(data);
                    const peer = await fetchProfileByHandle(dHandle).catch(() => null);
                    setThreads((prev) => prev.some((t) => t.id === convId) ? prev : [{
                      id: convId,
                      type: 'dm',
                      name: peer?.name || dName,
                      subtitle: `@${peer?.handle || dHandle}`,
                      initials: (peer?.name || dName).slice(0, 2).toUpperCase(),
                      avatarUrl: peer?.avatarUrl,
                      accentColor: peer?.accentColor || '#2E323B',
                      avatarShape: peer?.avatarShape || 'circle',
                      verified: peer?.verified,
                      affiliatedOrg: peer?.affiliatedOrg,
                      affiliatedOrgAvatarUrl: peer?.affiliatedOrgAvatarUrl,
                      peerUserId: peer?.id || otherId,
                      peerHandle: peer?.handle || dHandle,
                      unread: 0,
                      lastTime: 'now', lastActivityAtMs: Date.now(),
                      encrypted: true,
                      messages: [],
                    }, ...prev]);
                    setChatInitialThreadId(convId);
                    void hydrateLiveData(authUserId);
                    showToast(`Started chat with ${peer?.name || dName}`);
                  }}
                  onSendMessage={(threadId, text, replyTo, linkPreview) => {
                    const msgId = `m-${Date.now()}`;
                    const targetThread = threads.find((t) => t.id === threadId);
                    if (authUserId) {
                      void (async () => {
                        let targetConvId = isUuid(threadId) ? threadId : '';
                        if (!targetConvId && targetThread?.peerUserId && isUuid(targetThread.peerUserId)) {
                          const { data } = await supabase.rpc('start_or_get_dm', { p_other_user_id: targetThread.peerUserId });
                          if (data && isUuid(String(data))) targetConvId = String(data);
                        }
                        if (!targetConvId) {
                          showToast('Message could not be sent. Please try again.');
                          return;
                        }
                        const res = await sendMessageDetailed(targetConvId, authUserId, text, null, { replyToId: replyTo?.messageId || null, linkPreview: linkPreview ?? null });
                        if (res.ok) {
                          setThreads((prev) =>
                            prev.map((t) => {
                              if (t.id !== threadId) return t;
                              if (t.messages.some((m) => m.id === res.id)) {
                                return { ...t, id: targetConvId, messages: t.messages.filter((m) => m.id !== msgId) };
                              }
                              return { ...t, id: targetConvId, messages: t.messages.map((m) => (m.id === msgId ? { ...m, id: res.id } : m)) };
                            }),
                          );
                        } else {
                          setThreads((prev) =>
                            prev.map((t) =>
                              t.id !== threadId
                                ? t
                                : { ...t, messages: t.messages.filter((m) => m.id !== msgId) },
                            ),
                          );
                          const rawErr = res.error || '';
                          const cleanMsg =
                            rawErr.includes('group_slow_mode') ? rawErr.replace(/^.*group_slow_mode:\s*/i, '')
                            : rawErr.includes('square_slow_mode') ? rawErr.replace(/^.*square_slow_mode:\s*/i, '')
                            : rawErr.includes('square_muted') ? 'You are currently timed out in The Square.'
                            : rawErr.includes('square_read_only') ? 'The Square is currently read-only.'
                            : rawErr.includes('square_banned') ? 'You have been removed from The Square.'
                            : 'Message could not be sent. Please try again.';
                          showToast(cleanMsg);
                        }
                      })();
                    }
                    setThreads((prev) =>
                      prev.map((t) =>
                        t.id === threadId
                          ? {
                              ...t,
                              subtitle: text,
                              lastTime: 'now', lastActivityAtMs: Date.now(),
                              messages: [
                                ...t.messages,
                                {
                                  id: msgId,
                                  sender: 'me',
                                  senderName: user.name,
                                  senderVerified: Boolean(user.verified),
                                  senderIsOrg: Boolean(user.subscriptionTier?.startsWith('org_') || user.avatarShape === 'square'),
                                  senderIsGov: user.subscriptionTier === 'gov_school' || Boolean(user.isGov),
                                  senderAffiliatedOrg: user.affiliatedOrg,
                                  senderAffiliatedOrgAvatarUrl: user.affiliatedOrgAvatarUrl,
                                  text,
                                  linkPreview: linkPreview ?? null,
                                  time: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
                                  createdAtIso: new Date().toISOString(),
                                  replyTo,
                                  status: 'sent',
                                },
                              ],
                            }
                          : t,
                      ),
                    );
                    if (!authUserId && targetThread?.online) {
                      const t1 = window.setTimeout(() => {
                        setThreads((prev) =>
                          prev.map((t) =>
                            t.id !== threadId
                              ? t
                              : {
                                  ...t,
                                  messages: t.messages.map((m) => (m.id === msgId && !m.unsent ? { ...m, status: 'delivered' } : m)),
                                },
                          ),
                        );
                      }, 850);
                      const t2 = window.setTimeout(() => {
                        setThreads((prev) =>
                          prev.map((t) =>
                            t.id !== threadId
                              ? t
                              : {
                                  ...t,
                                  messages: t.messages.map((m) => (m.id === msgId && !m.unsent ? { ...m, status: 'seen' } : m)),
                                },
                          ),
                        );
                      }, 2600);
                      statusTimersRef.current.push(t1, t2);
                    }
                  }}
                  onToggleReaction={(threadId, msgId, emoji) => {
                    if (authUserId && isUuid(msgId)) {
                      void supabase.from('message_reactions').upsert({ message_id: msgId, user_id: authUserId, emoji });
                    }
                    setThreads((prev) =>
                      prev.map((t) =>
                        t.id !== threadId
                          ? t
                          : {
                              ...t,
                              messages: t.messages.map((m) => {
                                if (m.id !== msgId) return m;
                                const list = m.reactions ?? [];
                                const next = list.includes(emoji) ? list.filter((e) => e !== emoji) : [...list, emoji];
                                return { ...m, reactions: next };
                              }),
                            },
                      ),
                    );
                  }}
                  onEditMessage={(threadId, msgId, newText) => {
                    const prevThreads = threads;
                    setThreads((prev) =>
                      prev.map((t) => {
                        if (t.id !== threadId) return t;
                        const updated = t.messages.map((m) =>
                          m.id === msgId ? { ...m, text: newText, edited: true } : m,
                        );
                        const last = updated[updated.length - 1];
                        return { ...t, messages: updated, subtitle: last?.id === msgId ? newText : t.subtitle };
                      }),
                    );
                    if (authUserId && isUuid(msgId)) {
                      void supabase
                        .rpc('edit_chat_message', { p_message_id: msgId, p_body: newText })
                        .then(({ error }) => {
                          if (error) {
                            setThreads(prevThreads);
                            showToast(error.message || 'Messages can only be edited within 15 minutes');
                          } else {
                            showToast('Message edited');
                          }
                        });
                    } else {
                      showToast('Message edited');
                    }
                  }}
                  onUnsendMessage={(threadId, msgId) => {
                    if (authUserId && isUuid(msgId)) {
                      void supabase.from('messages').update({ unsent_at: new Date().toISOString(), body: '' }).eq('id', msgId).eq('sender_id', authUserId);
                    }
                    setThreads((prev) =>
                      prev.map((t) => {
                        if (t.id !== threadId) return t;
                        const updated = t.messages.map((m) =>
                          m.id === msgId ? { ...m, unsent: true, text: '', reactions: [], discordReactions: [] } : m,
                        );
                        const last = updated[updated.length - 1];
                        return { ...t, messages: updated, subtitle: last?.id === msgId ? 'Message unsent' : t.subtitle };
                      }),
                    );
                    showToast('Message unsent');
                  }}
                  onToast={showToast}
                  onSendServerMessage={(serverId, channelId, text, replyTo) =>
                    setServers((prev) =>
                      prev.map((srv) =>
                        srv.id !== serverId
                          ? srv
                          : {
                              ...srv,
                              channels: srv.channels.map((ch) =>
                                ch.id !== channelId
                                  ? ch
                                  : {
                                      ...ch,
                                      messages: [
                                        ...ch.messages,
                                        {
                                          id: `sm-${Date.now()}`,
                                          sender: 'me',
                                          senderName: user.name,
                                          text,
                                          time: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
                                          replyTo,
                                        },
                                      ],
                                    },
                              ),
                            },
                      ),
                    )
                  }
                  onSyncThread={(threadId) => {
                    if (!authUserId || !isUuid(threadId)) return;
                    void fetchConversationMessages(threadId, 80).then((rows) => {
                      if (!rows.length) return;
                      const hasUnseenIncoming = rows.some((r) => {
                        const sid = String(r.sender_id || '');
                        const st = String(r.status || 'sent').toLowerCase();
                        return sid && sid !== authUserId && !r.unsent_at && st !== 'seen';
                      });
                      if (hasUnseenIncoming) {
                        void markConversationRead(threadId, authUserId);
                      }
                      setThreads((prev) =>
                        prev.map((t) => {
                          if (t.id !== threadId) return t;
                          const nextMsgs = t.messages.slice();
                          let changed = false;
                          for (const r of rows) {
                            const rid = String(r.id || '');
                            if (!rid) continue;
                            const isMe = String(r.sender_id || '') === authUserId;
                            const unsent = Boolean(r.unsent_at);
                            const edited = Boolean(r.edited_at);
                            const rawMt = r.media_type ? String(r.media_type).toLowerCase() : undefined;
                            const isVn = Boolean(r.is_voice_note) || rawMt === 'audio' || rawMt === 'voice';
                            const mt = rawMt === 'image' || rawMt === 'video' || rawMt === 'audio' || rawMt === 'gif' ? (rawMt as 'image' | 'video' | 'audio' | 'gif') : undefined;
                            const mediaUrl = r.media_url ? String(r.media_url) : undefined;
                            const voiceDur = r.voice_duration ? String(r.voice_duration) : undefined;
                            const status = (r.status === 'seen' || r.status === 'delivered' || r.status === 'sent' ? r.status : 'sent') as 'sent' | 'delivered' | 'seen';
                            const bodyText = unsent ? '' : String(r.body || '');
                            const createdIso = r.created_at ? String(r.created_at) : undefined;
                            const idx = nextMsgs.findIndex((x) => x.id === rid);
                            if (idx >= 0) {
                              const prevM = nextMsgs[idx];
                              const mergedStatus = maxReceiptStatus(prevM.status, status);
                              if (
                                prevM.status !== mergedStatus ||
                                prevM.unsent !== unsent ||
                                (edited && !prevM.edited) ||
                                prevM.text !== bodyText ||
                                (mediaUrl && prevM.mediaUrl !== mediaUrl) ||
                                (isVn && !prevM.isVoiceNote) ||
                                (createdIso && !prevM.createdAtIso)
                              ) {
                                nextMsgs[idx] = {
                                  ...prevM,
                                  text: bodyText,
                                  mediaUrl: mediaUrl || prevM.mediaUrl,
                                  mediaType: mt || prevM.mediaType,
                                  isVoiceNote: isVn || prevM.isVoiceNote,
                                  voiceDuration: voiceDur || prevM.voiceDuration,
                                  createdAtIso: createdIso || prevM.createdAtIso,
                                  edited: edited || prevM.edited,
                                  unsent,
                                  status: mergedStatus,
                                };
                                changed = true;
                              }
                            } else {
                              const optIdx = isMe
                                ? nextMsgs.findIndex(
                                    (x) =>
                                      x.sender === 'me' &&
                                      x.id.startsWith('m-') &&
                                      Boolean(x.isVoiceNote) === isVn &&
                                      (x.text === bodyText || (mediaUrl && x.mediaUrl === mediaUrl)),
                                  )
                                : -1;
                              const srRaw = r.story_reply && typeof r.story_reply === 'object' ? r.story_reply : null;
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
                              const mappedMsg = {
                                id: rid,
                                sender: (isMe ? 'me' : 'them') as 'me' | 'them',
                                senderId: String(r.sender_id || ''),
                                senderName: isMe ? user.name : t.name,
                                text: bodyText,
                                time: r.created_at ? new Date(r.created_at).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : 'now',
                                createdAtIso: createdIso,
                                mediaUrl,
                                mediaType: mt,
                                isVoiceNote: isVn,
                                voiceDuration: voiceDur,
                                attachment: r.attachment && typeof r.attachment === 'object' ? r.attachment : undefined,
                                linkPreview: unsent ? null : normalizeLinkPreview(r.link_preview_json),
                                storyReply,
                                edited,
                                unsent,
                                status,
                              };
                              if (optIdx >= 0) {
                                nextMsgs[optIdx] = {
                                  ...mappedMsg,
                                  status: maxReceiptStatus(nextMsgs[optIdx].status, status),
                                  replyTo: nextMsgs[optIdx].replyTo,
                                };
                              } else {
                                nextMsgs.push(mappedMsg);
                              }
                              changed = true;
                            }
                          }
                          if (!changed) {
                            const promoted = promoteOutgoingReceipts(t.messages);
                            return promoted === t.messages ? t : { ...t, messages: promoted };
                          }
                          const seenIds = new Set<string>();
                          const deduped = nextMsgs.filter((m) => {
                            if (seenIds.has(m.id)) return false;
                            seenIds.add(m.id);
                            return true;
                          });
                          deduped.sort((a, b) => (a.createdAtIso || '9999').localeCompare(b.createdAtIso || '9999'));
                          const promoted = promoteOutgoingReceipts(deduped);
                          const last = promoted[promoted.length - 1];
                          const sub = last?.unsent
                            ? 'Message unsent'
                            : last?.isVoiceNote
                              ? `Voice note (${last.voiceDuration || '0:05'})`
                              : last?.mediaType === 'gif'
                                ? 'GIF'
                                : last?.mediaType === 'video'
                                  ? last.text || 'Video'
                                  : last?.mediaType === 'image'
                                    ? last.text || 'Photo'
                                    : last?.text || t.subtitle;
                          const lastTs = last?.createdAtIso ? Date.parse(last.createdAtIso) : 0;
                          return {
                            ...t,
                            subtitle: sub,
                            lastTime: last?.time || t.lastTime,
                            lastActivityAtMs: Math.max(t.lastActivityAtMs || 0, Number.isFinite(lastTs) ? lastTs : 0),
                            messages: promoted,
                          };
                        }),
                      );
                    });
                  }}
                  onMarkRead={(threadId) => {
                    setThreads((prev) => prev.map((t) => (t.id === threadId ? { ...t, unread: 0 } : t)));
                    if (authUserId && isUuid(threadId)) {
                      void markConversationRead(threadId, authUserId);
                      void fetchConversationMessages(threadId, 80).then((rows) => {
                        if (!rows.length) return;
                        setThreads((prev) =>
                          prev.map((t) => {
                            if (t.id !== threadId) return t;
                            const nextMsgs = t.messages.slice();
                            let changed = false;
                            for (const r of rows) {
                              const rid = String(r.id || '');
                              if (!rid) continue;
                              const isMe = String(r.sender_id || '') === authUserId;
                              const unsent = Boolean(r.unsent_at);
                              const edited = Boolean(r.edited_at);
                              const status = (r.status === 'seen' || r.status === 'delivered' || r.status === 'sent' ? r.status : 'sent') as 'sent' | 'delivered' | 'seen';
                              const rawMt = r.media_type ? String(r.media_type).toLowerCase() : undefined;
                              const isVn = Boolean(r.is_voice_note) || rawMt === 'audio' || rawMt === 'voice';
                              const mt = rawMt === 'image' || rawMt === 'video' || rawMt === 'audio' || rawMt === 'gif' ? (rawMt as 'image' | 'video' | 'audio' | 'gif') : undefined;
                              const mediaUrl = r.media_url ? String(r.media_url) : undefined;
                              const voiceDur = r.voice_duration ? String(r.voice_duration) : undefined;
                              const bodyText = unsent ? '' : String(r.body || '');
                              const createdIso = r.created_at ? String(r.created_at) : undefined;
                              const idx = nextMsgs.findIndex((x) => x.id === rid);
                              if (idx >= 0) {
                                const prevM = nextMsgs[idx];
                                const mergedStatus = maxReceiptStatus(prevM.status, status);
                                if (prevM.status !== mergedStatus || prevM.unsent !== unsent || (edited && !prevM.edited) || (isVn && !prevM.isVoiceNote) || (mediaUrl && prevM.mediaUrl !== mediaUrl)) {
                                  nextMsgs[idx] = {
                                    ...prevM,
                                    text: bodyText,
                                    mediaUrl: mediaUrl || prevM.mediaUrl,
                                    mediaType: mt || prevM.mediaType,
                                    isVoiceNote: isVn || prevM.isVoiceNote,
                                    voiceDuration: voiceDur || prevM.voiceDuration,
                                    createdAtIso: createdIso || prevM.createdAtIso,
                                    edited: edited || prevM.edited,
                                    unsent,
                                    status: mergedStatus,
                                  };
                                  changed = true;
                                }
                              } else {
                                const optIdx = isMe
                                  ? nextMsgs.findIndex(
                                      (x) =>
                                        x.sender === 'me' &&
                                        x.id.startsWith('m-') &&
                                        Boolean(x.isVoiceNote) === isVn &&
                                        (x.text === bodyText || (mediaUrl && x.mediaUrl === mediaUrl)),
                                    )
                                  : -1;
                                const mappedMsg = {
                                  id: rid,
                                  sender: (isMe ? 'me' : 'them') as 'me' | 'them',
                                  senderId: String(r.sender_id || ''),
                                  senderName: isMe ? user.name : t.name,
                                  text: bodyText,
                                  time: r.created_at ? new Date(r.created_at).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : 'now',
                                  createdAtIso: createdIso,
                                  mediaUrl,
                                  mediaType: mt,
                                  isVoiceNote: isVn,
                                  voiceDuration: voiceDur,
                                  attachment: r.attachment && typeof r.attachment === 'object' ? r.attachment : undefined,
                                  linkPreview: unsent ? null : normalizeLinkPreview(r.link_preview_json),
                                  edited,
                                  unsent,
                                  status,
                                };
                                if (optIdx >= 0) {
                                  nextMsgs[optIdx] = {
                                    ...mappedMsg,
                                    status: maxReceiptStatus(nextMsgs[optIdx].status, status),
                                    replyTo: nextMsgs[optIdx].replyTo,
                                  };
                                } else {
                                  nextMsgs.push(mappedMsg);
                                }
                                changed = true;
                              }
                            }
                            if (!changed) {
                              const promoted = promoteOutgoingReceipts(t.messages);
                              return promoted === t.messages ? t : { ...t, messages: promoted };
                            }
                            const seenIds = new Set<string>();
                            const deduped = nextMsgs.filter((m) => {
                              if (seenIds.has(m.id)) return false;
                              seenIds.add(m.id);
                              return true;
                            });
                            deduped.sort((a, b) => (a.createdAtIso || '9999').localeCompare(b.createdAtIso || '9999'));
                            const promoted = promoteOutgoingReceipts(deduped);
                            const last = promoted[promoted.length - 1];
                            return { ...t, lastTime: last?.time || t.lastTime, messages: promoted };
                          }),
                        );
                      });
                    }
                  }}
                  onMarkUnread={(threadId) => {
                    setThreads((prev) => prev.map((t) => (t.id === threadId ? { ...t, unread: Math.max(t.unread, 1) } : t)));
                    if (authUserId && isUuid(threadId)) void markConversationUnread(threadId, authUserId);
                  }}
                  onDeleteThread={(threadId) => setThreads((prev) => prev.filter((t) => t.id !== threadId))}
                  onOpenProfile={(handle, name, avatarUrl) => openProfileByHandle(handle, name, avatarUrl)}
                  onStartConversationCall={(thread, callType) => void handleStartConversationCall(thread, callType)}
                  onThreadOpenChange={setChatRoomOpen}
                />
              )}
            </>
          )}
          </Suspense>
        </main>

        {activeSpace && !isFullBleed && !isThreadOpen && !isChatRoomOpen && (
          <Suspense fallback={null}>
            <SpaceMiniPlayer
              space={activeSpace}
              currentUserId={authUserId || ''}
              initialExpanded={spaceInitialExpanded}
              isHost={Boolean(activeSpace.hostId && activeSpace.hostId === authUserId)}
              onLeave={handleLeaveSpace}
              onEndSpace={() => void handleEndSpace(activeSpace)}
              onRecordingSaved={(spaceId, audioUrl, durationSec) => {
                setSpaces((prev) => prev.map((s) => (s.id === spaceId ? { ...s, audioUrl, durationSec } : s)));
                setPosts((prev) => prev.map((p) => (p.space?.id === spaceId ? { ...p, space: { ...p.space, audioUrl, durationSec } } : p)));
              }}
              onOpenProfile={(h) => openProfileByHandle(h)}
              onToast={showToast}
            />
          </Suspense>
        )}

        {replaySpace && (
          <Suspense fallback={null}>
            <SpaceReplayModal
              space={replaySpace}
              expanded={replaySpaceExpanded}
              onToggleExpand={setReplaySpaceExpanded}
              onOpenHost={(h) => { setReplaySpace(null); openProfileByHandle(h); }}
              onClose={() => { setReplaySpace(null); setReplaySpaceExpanded(true); }}
            />
          </Suspense>
        )}

        {showBottomBar && (
          <ConnectedBottomTabBar
            activeTab={activeTab}
            unreadMessages={unreadMessages}
            autoHide={autoHideBottomBar}
            autoHideChrome={autoHideChrome}
            onSelectTab={(tab) => {
              setProfileViewUser(null);
              setOpenPulsePostId(null);
              setOpenSquadPostId(null);
              setChatRoomOpen(false);
              resetChrome();
              setActiveTab(tab);
            }}
          />
        )}

        <Suspense fallback={null}>
        {tipTarget && (
          <TipCreatorModal
            creatorId={tipTarget.creatorId}
            creatorHandle={tipTarget.handle}
            postId={tipTarget.postId}
            availableKobo={monetizationStatus?.balances.available_kobo ?? 0}
            hasPin={Boolean(monetizationStatus?.has_pin)}
            onNeedPin={() => setRootShowPinModal(true)}
            onSuccess={() => void refreshMonetization()}
            onClose={() => setTipTarget(null)}
            onToast={showToast}
          />
        )}
        {subTarget && (
          <CreatorSubscribeModal
            creatorId={subTarget.creatorId}
            creatorHandle={subTarget.handle}
            plan={subTarget.plan}
            availableKobo={monetizationStatus?.balances.available_kobo ?? 0}
            hasPin={Boolean(monetizationStatus?.has_pin)}
            onNeedPin={() => setRootShowPinModal(true)}
            onSuccess={() => void refreshMonetization()}
            onClose={() => setSubTarget(null)}
            onToast={showToast}
          />
        )}
        {chatSendTarget && (
          <SendMoneyModal
            initialHandle={chatSendTarget.handle}
            conversationId={chatSendTarget.conversationId}
            availableKobo={monetizationStatus?.balances.available_kobo ?? 0}
            hasPin={Boolean(monetizationStatus?.has_pin)}
            onNeedPin={() => setRootShowPinModal(true)}
            onSuccess={() => {
              void refreshMonetization();
              if (authUserId) void hydrateLiveData(authUserId);
            }}
            onClose={() => setChatSendTarget(null)}
            onToast={showToast}
          />
        )}
        {rootShowPinModal && (
          <SetWalletPinModal
            hasPin={Boolean(monetizationStatus?.has_pin)}
            onSuccess={() => void refreshMonetization()}
            onClose={() => setRootShowPinModal(false)}
            onToast={showToast}
          />
        )}
        {drawerOpen && (
          <SideDrawer
            user={user}
            campus={campus}
            bookmarkedCount={bookmarkedCount}
            availableNgnKobo={monetizationStatus?.balances.available_kobo ?? 0}
            rewardsActive={Boolean(monetizationStatus?.enrollment.rewards_enabled)}
            draftsScheduledCount={draftsScheduledCount}
            theme={theme}
            dataSaver={dataSaver}
            onClose={() => setDrawerOpen(false)}
            onOpenProfile={() => { setProfileInitialEdit(false); setProfileInitialTab('posts'); setProfileViewUser(user); }}
            onOpenBookmarks={() => setSheet('bookmarks')}
            onOpenDraftsScheduled={() => setShowDraftsModal(postDrafts.length > 0 ? 'drafts' : 'scheduled')}
            onOpenSquads={() => { setProfileViewUser(null); setOpenPulsePostId(null); setActiveTab('squads'); }}
            onOpenSpaces={() => { setProfileViewUser(null); setOpenPulsePostId(null); setActiveTab('pulse'); setExpandSpacesNonce((n) => n + 1); }}
            onOpenGames={() => setShowGamesHub(true)}
            onOpenPremium={() => setSheet('premium')}
            onOpenCreatorStudio={() => setSheet('creator-studio')}
            onOpenMonetization={() => setSheet('creator-studio')}
            onOpenPostMarket={() => setSheet('post-market')}
            onOpenWallet={() => setSheet('wallet')}
            onOpenSettings={() => setSheet('settings')}
            onCycleCampus={cycleCampus}
            onCycleTheme={cycleTheme}
            onToggleDataSaver={() => setDataSaver((v) => !v)}
          />
        )}

        {(sheet === 'premium' || sheet === 'premium-org') && (
          <PremiumPage
            currentTier={user.subscriptionTier || 'free'}
            initialTab={sheet === 'premium-org' ? 'organizations' : 'individual'}
            availableWalletKobo={monetizationStatus?.balances.available_kobo ?? 0}
            hasWalletPin={Boolean(monetizationStatus?.has_pin)}
            onNeedPin={() => setRootShowPinModal(true)}
            onSelectTier={(tier: SubscriptionTier) =>
              setUser((u) => ({
                ...u,
                subscriptionTier: tier,
                verified: tier !== 'free',
                avatarShape: tier.startsWith('org_') ? 'square' : 'circle',
              }))
            }
            onClose={() => setSheet(null)}
            onToast={showToast}
          />
        )}

        {(sheet === 'creator-studio' || sheet === 'post-market' || sheet === 'analytics') && (
          <CreatorStudioPage
            initialView={sheet === 'post-market' ? 'market' : sheet === 'analytics' ? 'analytics' : 'home'}
            currentTier={user.subscriptionTier || 'free'}
            currentUser={user}
            posts={posts}
            squads={squadPosts}
            communities={communities}
            reels={reels}
            followersCount={user.followers ?? 0}
            marketAssets={marketAssets}
            inspiration={[]}
            kzBalance={kzBalance}
            monetizationStatus={monetizationStatus}
            onTradeMarket={handleTradeMarket}
            onSendTraderChat={handleSendTraderChat}
            onOpenWallet={() => setSheet('wallet')}
            onOpenPremium={() => setSheet('premium')}
            onOpenPostAnalytics={(id) => setActivePostAnalyticsId(id)}
            onOpenPost={(pid, kind) => {
              setSheet(null);
              void openContentTarget(pid, null, kind || 'pulse', null);
            }}
            draftsScheduledCount={draftsScheduledCount}
            onOpenDraftsScheduled={() => setShowDraftsModal(postDrafts.length > 0 ? 'drafts' : 'scheduled')}
            onUseIdea={(prompt) => {
              showToast(`Loaded hook: ${prompt.slice(0, 26)}…`);
              setComposeMode('post');
              setSheet('compose');
            }}
            onClose={() => setSheet(null)}
            onToast={showToast}
          />
        )}

        {sheet === 'wallet' && (
          <WalletPage
            initialSection={walletInitialSection}
            kzBalance={kzBalance}
            lifetimeEarnedKz={lifetimeEarnedKz}
            streakCount={streakCount}
            claimedToday={claimedToday}
            positions={marketAssets}
            transactions={walletTxs}
            monetizationStatus={monetizationStatus}
            onRefreshMonetization={refreshMonetization}
            onClaimDaily={(reward) => {
              if (authUserId) {
                void supabase.rpc('claim_daily_kz_reward').then(({ data, error }) => {
                  if (error) showToast(friendlyError(error, 'Claim failed'));
                  else if (data) void hydrateLiveData(authUserId);
                });
              }
              setKzBalance((b) => b + reward);
              setLifetimeEarnedKz((e) => e + reward);
              setStreakCount((s) => s + 1);
              setClaimedToday(true);
              setWalletTxs((prev) => [
                {
                  id: `wt-${Date.now()}`,
                  title: `Daily Streak Reward (Day ${streakCount + 1})`,
                  subtitle: 'Non-cash Kruz Points bonus',
                  amountKz: reward,
                  category: 'claims',
                  timeAgo: 'now',
                  status: 'completed',
                },
                ...prev,
              ]);
            }}
            onOpenPostMarket={() => setSheet('post-market')}
            onOpenPremium={() => setSheet('premium')}
            onOpenAsset={(assetId) => setOpenMarketAssetId(assetId)}
            onClose={() => setSheet(null)}
            onToast={showToast}
          />
        )}

        {sheet === 'bookmarks' && (
          <BookmarksPage
            posts={posts}
            squads={squadPosts}
            reels={reels}
            onOpenPulsePost={(postId) => {
              setSheet(null);
              setProfileViewUser(null);
              setActiveTab('pulse');
              setOpenPulsePostId(postId);
            }}
            onOpenSquadPost={(postId) => {
              setSheet(null);
              setProfileViewUser(null);
              setActiveTab('squads');
              setOpenSquadPostId(postId);
            }}
            onOpenReels={() => {
              setSheet(null);
              setProfileViewUser(null);
              setActiveTab('reels');
            }}
            savedComments={bookmarkedComments}
            onOpenCommentPost={(postKind, postId, commentId) => {
              void openContentTarget(postId, commentId || null, postKind);
            }}
            onOpenQuotedPost={openQuotedPostTarget}
            onToggleBookmarkPulse={(id) => {
              const target = posts.find((p) => p.id === id);
              const nextActive = !target?.bookmarked;
              setPosts((prev) => prev.map((p) => (p.id === id ? { ...p, bookmarked: nextActive } : p)));
              if (isUuid(id)) syncEngagement(id, 'bookmark', nextActive);
              showToast(nextActive ? 'Added to Bookmarks' : 'Removed from Bookmarks');
            }}
            onToggleBookmarkSquad={(id) => {
              const target = squadPosts.find((s) => s.id === id);
              const nextActive = !target?.bookmarked;
              setSquadPosts((prev) => prev.map((s) => (s.id === id ? { ...s, bookmarked: nextActive } : s)));
              if (isUuid(id)) syncEngagement(id, 'bookmark', nextActive);
              showToast(nextActive ? 'Added to Bookmarks' : 'Removed from Bookmarks');
            }}
            onToggleBookmarkReel={(id) => {
              const target = reels.find((r) => r.id === id);
              const nextActive = !target?.bookmarked;
              setReels((prev) => prev.map((r) => (r.id === id ? { ...r, bookmarked: nextActive } : r)));
              if (isUuid(id)) syncEngagement(id, 'bookmark', nextActive);
              showToast(nextActive ? 'Added to Bookmarks' : 'Removed from Bookmarks');
            }}
            onToggleBookmarkComment={(commentId) => {
              setBookmarkedComments((prev) => prev.filter((c) => c.id !== commentId));
              setPosts((prev) => prev.map((p) => ({ ...p, replies: updateReplyTree(p.replies, commentId, (r) => ({ ...r, bookmarked: false })) })));
              setSquadPosts((prev) => prev.map((s) => ({ ...s, comments: updateSquadCommentTree(s.comments, commentId, (c) => ({ ...c, bookmarked: false })) })));
              setReels((prev) => prev.map((r) => ({ ...r, comments: r.comments.map((c) => (c.id === commentId ? { ...c, bookmarked: false } : { ...c, replies: c.replies?.map((rep) => (rep.id === commentId ? { ...rep, bookmarked: false } : rep)) })) })));
              if (authUserId && isUuid(commentId)) void toggleCommentEngagement(commentId, 'bookmark');
              showToast('Removed from Bookmarks');
            }}
            onClearAll={() => {
              const pIds = posts.filter((p) => p.bookmarked && isUuid(p.id)).map((p) => p.id);
              const sIds = squadPosts.filter((s) => s.bookmarked && isUuid(s.id)).map((s) => s.id);
              const rIds = reels.filter((r) => r.bookmarked && isUuid(r.id)).map((r) => r.id);
              const cIds = bookmarkedComments.filter((c) => isUuid(c.id)).map((c) => c.id);
              setPosts((prev) => prev.map((p) => ({ ...p, bookmarked: false })));
              setSquadPosts((prev) => prev.map((s) => ({ ...s, bookmarked: false })));
              setReels((prev) => prev.map((r) => ({ ...r, bookmarked: false })));
              setBookmarkedComments([]);
              [...pIds, ...sIds, ...rIds].forEach((id) => syncEngagement(id, 'bookmark', false));
              if (authUserId) cIds.forEach((cid) => void toggleCommentEngagement(cid, 'bookmark'));
              showToast('Cleared all bookmarks');
            }}
            onBack={() => setSheet(null)}
          />
        )}

        {repostSheetPost && (
          <RepostSheetWeb
            reposted={Boolean(repostSheetPost.reposted)}
            onRepost={() => {
              const target = repostSheetPost;
              const nextRep = !target.reposted;
              setPosts((prev) => prev.map((p) => (p.id === target.id ? { ...p, reposted: nextRep, reposts: Math.max(0, p.reposts + (nextRep ? 1 : -1)) } : p)));
              if (isUuid(target.id)) syncEngagement(target.id, 'repost', nextRep);
              showToast(target.reposted ? 'Removed repost' : 'Reposted');
              setRepostSheetPost(null);
            }}
            onQuote={() => {
              const target = repostSheetPost;
              setRepostSheetPost(null);
              setQuotedPostForCompose(target);
              setComposeMode('post');
              setSheet('compose');
            }}
            onClose={() => setRepostSheetPost(null)}
          />
        )}

        {repostSheetSquad && (
          <RepostSheetWeb
            reposted={Boolean(repostSheetSquad.reposted)}
            onRepost={() => {
              const target = repostSheetSquad;
              const nextRep = !target.reposted;
              setSquadPosts((prev) => prev.map((s) => (s.id === target.id ? { ...s, reposted: nextRep, reposts: Math.max(0, (s.reposts ?? 0) + (nextRep ? 1 : -1)) } : s)));
              if (isUuid(target.id)) syncEngagement(target.id, 'repost', nextRep);
              showToast(target.reposted ? 'Removed repost' : `Reposted ${target.community}`);
              setRepostSheetSquad(null);
            }}
            onQuote={() => {
              const target = repostSheetSquad;
              setRepostSheetSquad(null);
              setQuotedPostForCompose({
                id: target.id,
                author: {
                  ...user,
                  id: `sq-auth-${target.id}`,
                  name: target.community,
                  handle: target.author.replace(/\s+/g, '_').toLowerCase(),
                  campus: target.campus,
                  initials: target.community.slice(2, 4).toUpperCase(),
                  avatarUrl: undefined,
                  accentColor: target.communityColor,
                  avatarShape: 'circle',
                  verified: false,
                },
                timeAgo: target.timeAgo,
                category: 'for-you',
                tags: [],
                body: `${target.title}\n${target.body}`,
                imageUrl: target.imageUrl,
                views: target.score * 14,
                likes: target.score,
                reposts: target.reposts ?? 0,
                replies: [],
              });
              setComposeMode('post');
              setSheet('compose');
            }}
            onClose={() => setRepostSheetSquad(null)}
          />
        )}

        {shareSheetPulseId && (() => {
          const sp = posts.find((p) => p.id === shareSheetPulseId);
          if (!sp) return null;
          const dlItems =
            sp.mediaItems && sp.mediaItems.length > 0
              ? sp.mediaItems.filter((m) => m.url).map((m) => ({ url: m.url, isVideo: m.type === 'video' }))
              : sp.imageUrl
                ? [{ url: sp.imageUrl, isVideo: false }]
                : [];
          return (
            <ShareSheet
              mode="x"
              title="Share post"
              shareUrl={postShareUrl(sp.id)}
              shareTitle={`${sp.author.name} (@${sp.author.handle}) on Kruz`}
              shareText={sp.body.slice(0, 140)}
              reposted={Boolean(sp.reposted)}
              bookmarked={Boolean(sp.bookmarked)}
              downloadLabel={dlItems.length > 0 ? (dlItems.length > 1 ? `Save all (${dlItems.length})` : dlItems[0].isVideo ? 'Save video' : 'Save photo') : undefined}
              onDownloadMedia={dlItems.length > 0 ? () => { void downloadMediaBatch(dlItems, sp.author.handle || 'kruz', showToast); } : undefined}
              onToggleRepost={() => {
                const nextRep = !sp.reposted;
                setPosts((prev) => prev.map((p) => (p.id === sp.id ? { ...p, reposted: nextRep, reposts: Math.max(0, p.reposts + (nextRep ? 1 : -1)) } : p)));
                if (isUuid(sp.id)) syncEngagement(sp.id, 'repost', nextRep);
                showToast(sp.reposted ? 'Removed repost' : 'Reposted');
              }}
              onToggleBookmark={() => {
                const nextBm = !sp.bookmarked;
                setPosts((prev) => prev.map((p) => (p.id === sp.id ? { ...p, bookmarked: nextBm } : p)));
                if (isUuid(sp.id)) syncEngagement(sp.id, 'bookmark', nextBm);
                showToast(sp.bookmarked ? 'Removed from Bookmarks' : 'Added to Bookmarks');
              }}
              friends={shareFriends}
              currentUserId={authUserId || ''}
              onAddToStory={() => {
                const firstM = sp.mediaItems?.[0];
                setStorySharedPostForComposer({
                  postId: sp.id,
                  postKind: 'pulse',
                  authorName: sp.author.name,
                  authorHandle: sp.author.handle,
                  authorAvatarUrl: sp.author.avatarUrl,
                  authorIsSquare: sp.author.avatarShape === 'square',
                  authorVerified: Boolean(sp.author.verified),
                  authorIsGov: Boolean(sp.author.isGov),
                  authorAffiliatedOrg: sp.author.affiliatedOrg,
                  authorAffiliatedOrgAvatarUrl: sp.author.affiliatedOrgAvatarUrl,
                  body: sp.body,
                  mediaUrl: firstM?.thumbnailUrl || sp.imageUrl || firstM?.url,
                  isVideo: firstM?.type === 'video',
                });
                setShareSheetPulseId(null);
                setShowStoryComposer(true);
              }}
              onSecondaryAction={() => {
                setQuotedPostForCompose(sp);
                setComposeMode('post');
                setSheet('compose');
              }}
              onSendToFriend={(friend) => {
                const firstM = sp.mediaItems?.[0];
                void sendSharedItemToFriend(
                  friend,
                  {
                    kind: 'post',
                    postId: sp.id,
                    postKind: 'pulse',
                    authorName: sp.author.name,
                    authorHandle: sp.author.handle,
                    authorAvatarUrl: sp.author.avatarUrl,
                    authorIsSquare: sp.author.avatarShape === 'square',
                    authorVerified: sp.author.verified,
                    authorIsGov: sp.author.isGov,
                    authorAffiliatedOrg: sp.author.affiliatedOrg,
                    authorAffiliatedOrgAvatarUrl: sp.author.affiliatedOrgAvatarUrl,
                    body: sp.body,
                    mediaUrl: firstM?.thumbnailUrl || sp.imageUrl || firstM?.url,
                    isVideo: firstM?.type === 'video',
                  },
                  'Shared a post',
                );
              }}
              onToast={showToast}
              onDismiss={() => setShareSheetPulseId(null)}
            />
          );
        })()}

        {shareSheetSquadId && (() => {
          const sp = squadPosts.find((s) => s.id === shareSheetSquadId);
          if (!sp) return null;
          const isCrossposted = Boolean(sp.crosspostedTo || sp.crosspostSourceId);
          const dlItems =
            sp.mediaItems && sp.mediaItems.length > 0
              ? sp.mediaItems.filter((m) => m.url).map((m) => ({ url: m.url, isVideo: m.type === 'video' }))
              : sp.imageUrl
                ? [{ url: sp.imageUrl, isVideo: false }]
                : [];
          return (
            <ShareSheet
              mode="reddit"
              title="Share thread"
              shareUrl={postShareUrl(sp.id)}
              shareTitle={`${sp.title} (${sp.community}) on Kruz`}
              shareText={sp.body.slice(0, 140)}
              reposted={Boolean(sp.reposted)}
              bookmarked={Boolean(sp.bookmarked)}
              crossposted={isCrossposted}
              downloadLabel={dlItems.length > 0 ? (dlItems.length > 1 ? `Save all (${dlItems.length})` : dlItems[0].isVideo ? 'Save video' : 'Save photo') : undefined}
              onDownloadMedia={dlItems.length > 0 ? () => { void downloadMediaBatch(dlItems, sp.author || 'kruz', showToast); } : undefined}
              onToggleRepost={() => {
                const nextRep = !sp.reposted;
                setSquadPosts((prev) => prev.map((s) => (s.id === sp.id ? { ...s, reposted: nextRep, reposts: Math.max(0, (s.reposts ?? 0) + (nextRep ? 1 : -1)) } : s)));
                if (isUuid(sp.id)) syncEngagement(sp.id, 'repost', nextRep);
                showToast(sp.reposted ? 'Removed repost' : 'Reposted thread');
              }}
              onToggleBookmark={() => {
                const nextBm = !sp.bookmarked;
                setSquadPosts((prev) => prev.map((s) => (s.id === sp.id ? { ...s, bookmarked: nextBm } : s)));
                if (isUuid(sp.id)) syncEngagement(sp.id, 'bookmark', nextBm);
                showToast(sp.bookmarked ? 'Removed from Bookmarks' : 'Added to Bookmarks');
              }}
              onToggleCrosspost={() => {
                if (isCrossposted) {
                  handleUncrosspostSquad(sp);
                } else {
                  setCrosspostPickerSquad(sp);
                }
              }}
              friends={shareFriends}
              currentUserId={authUserId || ''}
              onAddToStory={() => {
                const firstM = sp.mediaItems?.[0];
                setStorySharedPostForComposer({
                  postId: sp.id,
                  postKind: 'squad',
                  authorName: sp.community,
                  authorHandle: sp.author,
                  authorAvatarUrl: sp.communityAvatarUrl || sp.authorAvatarUrl,
                  authorIsSquare: Boolean(sp.authorIsOrg),
                  authorVerified: Boolean(sp.authorVerified),
                  authorIsGov: Boolean(sp.authorIsGov),
                  authorAffiliatedOrg: sp.affiliatedOrg,
                  authorAffiliatedOrgAvatarUrl: sp.affiliatedOrgAvatarUrl,
                  body: sp.title || sp.body,
                  mediaUrl: firstM?.thumbnailUrl || sp.imageUrl || firstM?.url,
                  isVideo: firstM?.type === 'video',
                });
                setShareSheetSquadId(null);
                setShowStoryComposer(true);
              }}
              onSendToFriend={(friend) => {
                const firstM = sp.mediaItems?.[0];
                void sendSharedItemToFriend(
                  friend,
                  {
                    kind: 'post',
                    postId: sp.id,
                    postKind: 'squad',
                    authorName: sp.community,
                    authorHandle: sp.author,
                    authorAvatarUrl: sp.communityAvatarUrl || sp.authorAvatarUrl,
                    authorIsSquare: Boolean(sp.authorIsOrg),
                    authorVerified: Boolean(sp.authorVerified),
                    authorIsGov: Boolean(sp.authorIsGov),
                    authorAffiliatedOrg: sp.affiliatedOrg,
                    authorAffiliatedOrgAvatarUrl: sp.affiliatedOrgAvatarUrl,
                    body: sp.title || sp.body,
                    mediaUrl: firstM?.thumbnailUrl || sp.imageUrl || firstM?.url,
                    isVideo: firstM?.type === 'video',
                  },
                  'Shared a thread',
                );
              }}
              onToast={showToast}
              onDismiss={() => setShareSheetSquadId(null)}
            />
          );
        })()}

        {crosspostPickerSquad && (
          <CrosspostPickerSheet
            sourceCommunity={crosspostPickerSquad.community}
            postTitle={crosspostPickerSquad.title}
            communities={communities}
            onSelectCommunity={(targetComm, targetColor) => handleCrosspostSquad(crosspostPickerSquad, targetComm, targetColor)}
            onDismiss={() => setCrosspostPickerSquad(null)}
          />
        )}

        {shareSheetReelId && (() => {
          const sr = reels.find((r) => r.id === shareSheetReelId);
          if (!sr) return null;
          const isRep = Object.prototype.hasOwnProperty.call(repostedReelNotes, sr.id);
          const reelMediaUrl = sr.videoUrl || sr.thumbnailUrl || sr.videoPosterUrl;
          return (
            <ShareSheet
              mode="tiktok"
              title="Send to"
              shareUrl={postShareUrl(sr.id)}
              shareTitle={`@${sr.creator.handle} on Kruz Reels`}
              shareText={sr.caption.slice(0, 140)}
              reposted={isRep}
              bookmarked={Boolean(sr.bookmarked)}
              downloadLabel={reelMediaUrl ? (sr.videoUrl ? 'Save video' : 'Save photo') : undefined}
              onDownloadMedia={reelMediaUrl ? () => { void downloadMediaBatch([{ url: reelMediaUrl, isVideo: Boolean(sr.videoUrl) }], sr.creator.handle || 'kruz', showToast); } : undefined}
              onToggleRepost={() => {
                if (isRep) {
                  handleSetReelRepost(sr.id, false);
                  showToast('Removed repost');
                } else {
                  handleSetReelRepost(sr.id, true, undefined, true);
                }
              }}
              onToggleBookmark={() => {
                const nextBm = !sr.bookmarked;
                setReels((prev) => prev.map((r) => (r.id === sr.id ? { ...r, bookmarked: nextBm } : r)));
                if (isUuid(sr.id)) syncEngagement(sr.id, 'bookmark', nextBm);
                showToast(sr.bookmarked ? 'Removed from Bookmarks' : 'Added to Bookmarks');
              }}
              friends={shareFriends}
              currentUserId={authUserId || ''}
              canDelete={Boolean(user.handle && sr.creator.handle.toLowerCase() === user.handle.toLowerCase())}
              onDelete={() => {
                setShareSheetReelId(null);
                deletePostEverywhere(sr.id);
              }}
              onAddToStory={() => {
                setStorySharedPostForComposer({
                  postId: sr.id,
                  postKind: 'reel',
                  authorName: sr.creator.name,
                  authorHandle: sr.creator.handle,
                  authorAvatarUrl: sr.creator.avatarUrl,
                  authorIsSquare: sr.creator.avatarShape === 'square',
                  authorVerified: Boolean(sr.creator.verified),
                  authorIsGov: Boolean(sr.creator.isGov),
                  authorAffiliatedOrg: sr.creator.affiliatedOrg,
                  authorAffiliatedOrgAvatarUrl: sr.creator.affiliatedOrgAvatarUrl,
                  body: sr.caption,
                  mediaUrl: sr.thumbnailUrl || sr.videoPosterUrl || sr.videoUrl,
                  isVideo: Boolean(sr.videoUrl),
                });
                setShareSheetReelId(null);
                setShowStoryComposer(true);
              }}
              onSendToFriend={(friend) => {
                void sendSharedItemToFriend(
                  friend,
                  {
                    kind: 'post',
                    postId: sr.id,
                    postKind: 'reel',
                    authorName: sr.creator.name,
                    authorHandle: sr.creator.handle,
                    authorAvatarUrl: sr.creator.avatarUrl,
                    authorIsSquare: sr.creator.avatarShape === 'square',
                    authorVerified: Boolean(sr.creator.verified),
                    authorIsGov: Boolean(sr.creator.isGov),
                    authorAffiliatedOrg: sr.creator.affiliatedOrg,
                    authorAffiliatedOrgAvatarUrl: sr.creator.affiliatedOrgAvatarUrl,
                    body: sr.caption,
                    mediaUrl: sr.thumbnailUrl || sr.videoPosterUrl || sr.videoUrl,
                    isVideo: Boolean(sr.videoUrl),
                  },
                  'Shared a reel',
                );
              }}
              onToast={showToast}
              onDismiss={() => setShareSheetReelId(null)}
            />
          );
        })()}

        {shareSheetComment && (
          <ShareSheet
            mode="comment"
            title="Share comment"
            shareUrl={postShareUrl(shareSheetComment.postId)}
            shareTitle={`@${shareSheetComment.authorHandle} on Kruz`}
            shareText={shareSheetComment.body.slice(0, 140)}
            friends={shareFriends}
            currentUserId={authUserId || ''}
            onSendToFriend={(friend) => {
              void sendSharedItemToFriend(
                friend,
                {
                  kind: 'post',
                  postId: shareSheetComment.postId,
                  postKind: shareSheetComment.postKind,
                  authorName: shareSheetComment.authorName,
                  authorHandle: shareSheetComment.authorHandle,
                  body: shareSheetComment.body,
                },
                'Shared a comment',
              );
            }}
            onToast={showToast}
            onDismiss={() => setShareSheetComment(null)}
          />
        )}

        {repostNoteReelId && (() => {
          const nr = reels.find((r) => r.id === repostNoteReelId);
          if (!nr) return null;
          return (
            <ReelRepostNoteSheet
              creatorHandle={nr.creator.handle}
              initialNote={repostedReelNotes[nr.id] ?? ''}
              userInitials={user.initials}
              userColor={user.accentColor}
              userAvatarUrl={user.avatarUrl}
              userAvatarShape={user.avatarShape}
              onSaveNote={(text) => {
                handleSetReelRepost(nr.id, true, text);
                setRepostNoteReelId(null);
                showToast(text ? 'Repost note saved' : 'Reposted to followers');
              }}
              onRemoveRepost={() => {
                handleSetReelRepost(nr.id, false);
                setRepostNoteReelId(null);
                showToast('Removed repost');
              }}
              onDismiss={() => setRepostNoteReelId(null)}
            />
          );
        })()}

        {openMarketAssetId && (() => {
          const mAsset = marketAssets.find((a) => a.id === openMarketAssetId);
          if (!mAsset) return null;
          const rawPid = mAsset.id.replace(/^pm-/, '');
          const pPost = posts.find((p) => p.id === rawPid || (p.threadChildren?.some((c) => c.id === rawPid)));
          const sPost = squadPosts.find((s) => s.id === rawPid);
          const rItem = reels.find((r) => r.id === rawPid);
          return (
            <PostMarketSheet
              asset={mAsset}
              kzBalance={kzBalance}
              pulsePost={pPost}
              squadPost={sPost}
              reelItem={rItem}
              communities={communities}
              currentUserHandle={user.handle}
              onOpenPost={(pid, kind) => {
                setOpenMarketAssetId(null);
                void openContentTarget(pid, null, kind || mAsset.postKind || 'pulse', null);
              }}
              onTradeMarket={handleTradeMarket}
              onSendTraderChat={handleSendTraderChat}
              onClose={() => setOpenMarketAssetId(null)}
              onToast={showToast}
            />
          );
        })()}

        {showCampusPicker && (
          <CampusPickerSheet
            activeCampus={campus}
            onSelect={(code) => {
              const prevCampus = campus;
              setCampus(code);
              setUser((u) => ({ ...u, campus: code }));
              setSelfStory((prev) => (prev ? { ...prev, campus: code } : prev));
              showToast(`Switched campus to ${code}`);
              if (authUserId) {
                void supabase
                  .from('profiles')
                  .update({ campus: code })
                  .eq('id', authUserId)
                  .then(({ error }) => {
                    if (error) {
                      setCampus(prevCampus);
                      setUser((u) => ({ ...u, campus: prevCampus }));
                      setSelfStory((prev) => (prev ? { ...prev, campus: prevCampus } : prev));
                      showToast(friendlyError(error, 'Could not switch school (limit: 1x per 14 days)'));
                    }
                  });
              }
            }}
            onClose={() => setShowCampusPicker(false)}
          />
        )}

        {sheet === 'settings' && (
          <ProfileAndHubSheet
            user={user}
            userEmail={userEmail}
            kzBalance={kzBalance}
            initialSection={settingsInitialSection}
            theme={theme}
            dataSaver={dataSaver}
            aiSwitches={aiSwitches}
            notifPrefs={notifPrefs}
            bookmarkedCount={bookmarkedCount}
            onUpdateNotifPrefs={(next) => {
              setNotifPrefs(next);
              if (authUserId) {
                void supabase.from('profiles').update({ notification_preferences: next }).eq('id', authUserId);
              }
            }}
            onSendTestNotification={() => {
              const testItem: NotificationItem = {
                id: `test-${Date.now()}`,
                type: 'system',
                category: 'account',
                actorName: 'Kruz',
                actorHandle: 'kruz',
                actorInitials: 'K',
                actorColor: '#FF4F04',
                title: 'Kruz Notifications Active',
                body: "You're all set to receive live alerts.",
                timeAgo: 'now',
                read: false,
              };
              setLiveNotifBanner(testItem);
              window.setTimeout(() => setLiveNotifBanner((cur) => (cur?.id === testItem.id ? null : cur)), 4200);
              if (typeof Notification !== 'undefined') {
                if (Notification.permission === 'granted') {
                  try {
                    new Notification(testItem.title, { body: testItem.body, icon: '/icon-512.png' });
                  } catch {
                    // ignore browser restriction
                  }
                } else if (Notification.permission === 'default') {
                  void Notification.requestPermission().then((perm) => {
                    if (perm === 'granted') {
                      try {
                        new Notification(testItem.title, { body: testItem.body, icon: '/icon-512.png' });
                      } catch {
                        // ignore browser restriction
                      }
                    }
                  }).catch(() => {});
                }
              }
              showToast('Test notification sent');
            }}
            onEditProfile={() => {
              setSettingsInitialSection(null);
              setSheet(null);
              setProfileInitialEdit(true);
              setProfileInitialTab('posts');
              setProfileViewUser(user);
            }}
            onSendPasswordReset={() => {
              void sendPasswordResetEmailWeb(userEmail).then((ok) => {
                showToast(ok ? `Password reset link sent to ${userEmail}` : 'Could not send reset email');
              });
            }}
            onChangeTheme={(mode) => {
              setTheme(mode);
              try { window.localStorage.setItem('kruz_theme_mode', mode); } catch { /* ignore */ }
              showToast(`Theme: ${mode === 'dark' ? 'Black' : mode === 'oled' ? 'Dim' : 'Light'}`);
              if (authUserId) {
                void supabase.from('profiles').update({ theme_mode: mode }).eq('id', authUserId);
              }
            }}
            onToggleDataSaver={() => {
              setDataSaver((v) => {
                const next = !v;
                if (authUserId) void supabase.from('profiles').update({ data_saver: next }).eq('id', authUserId);
                return next;
              });
            }}
            onChangeAvatarShape={(shape: AvatarShape) => {
              const safeShape: AvatarShape = user.subscriptionTier?.startsWith('org_') && shape === 'square' ? 'square' : 'circle';
              setUser((u) => ({ ...u, avatarShape: safeShape }));
              if (authUserId) void supabase.from('profiles').update({ avatar_shape: safeShape }).eq('id', authUserId);
            }}
            onToggleAiSwitch={(key) => {
              setAiSwitches((prev) => {
                const next = prev.map((s) => (s.key === key ? { ...s, enabled: !s.enabled } : s));
                if (authUserId) {
                  const map: Record<string, boolean> = {};
                  next.forEach((s) => { map[s.key] = s.enabled; });
                  void supabase.from('profiles').update({ ai_preferences: map }).eq('id', authUserId);
                }
                return next;
              });
            }}
            onLogout={() => {
              clearUserCache(authUserId);
              void supabase.auth.signOut();
              setAuthUserId(null);
              resetAccountUiState();
              setPosts([]);
              setSquadPosts([]);
              setReels([]);
              setMarketAssets([]);
              setAuthStage('welcome');
            }}
            onToast={showToast}
            onClose={() => { setSettingsInitialSection(null); setSheet(null); }}
          />
        )}

        {sheet === 'notifications' && (
          <NotificationsPage
            notifications={notifications}
            onMarkAllRead={() => {
              setNotifications((prev) => prev.map((n) => ({ ...n, read: true })));
              if (authUserId) void markNotificationsReadWeb(null);
              showToast('All caught up');
            }}
            onMarkNotificationsRead={(ids) => {
              const idSet = new Set(ids);
              setNotifications((prev) => prev.map((n) => (idSet.has(n.id) ? { ...n, read: true } : n)));
              if (authUserId) {
                for (const id of idSet) void markNotificationsReadWeb(id);
              }
            }}
            onSelectNotification={(n) => handleSelectNotificationTarget(n)}
            onOpenProfile={(handle) => {
              setSheet(null);
              openProfileByHandle(handle);
            }}
            onConfirmLoginSession={async (sid) => {
              const ok = await confirmLoginSession(sid);
              if (ok) {
                setNotifications((prev) =>
                  prev.map((n) =>
                    String(n.metadata?.session_id || '') === sid
                      ? { ...n, metadata: { ...(n.metadata || {}), verified_by_user: true, resolved_status: 'verified' } }
                      : n,
                  ),
                );
                showToast('Marked as you');
              } else {
                showToast('Could not confirm session');
              }
            }}
            onRevokeLoginSession={async (sid) => {
              const ok = await revokeDeviceSession(sid);
              if (ok) {
                setNotifications((prev) =>
                  prev.map((n) =>
                    String(n.metadata?.session_id || '') === sid
                      ? { ...n, metadata: { ...(n.metadata || {}), resolved_status: 'revoked' } }
                      : n,
                  ),
                );
                showToast('Device signed out');
              } else {
                showToast('Could not sign out device');
              }
            }}
            onOpenSecurityDevices={() => {
              setSettingsInitialSection('devices');
              setSheet('settings');
            }}
            onOpenSettings={() => {
              setSettingsInitialSection('notifications');
              setSheet('settings');
            }}
            onBack={() => setSheet(null)}
          />
        )}

        {showDraftsModal && (
          <DraftsScheduledModal
            initialTab={showDraftsModal}
            drafts={postDrafts}
            scheduledPosts={scheduledPosts}
            user={user}
            campus={campus}
            communities={communities}
            onEditDraft={handleEditDraft}
            onSetDraftReminder={handleSetDraftReminder}
            onDeleteDraft={handleDeleteDraft}
            onEditScheduled={handleEditScheduled}
            onReschedulePost={async (sp, scheduledForIso) => {
              await handleUpdateScheduled(sp.id, { body: sp.body, scheduledFor: scheduledForIso });
            }}
            onPublishScheduledNow={handlePublishScheduledNow}
            onDeleteScheduled={handleDeleteScheduled}
            onClose={() => setShowDraftsModal(null)}
            onToast={showToast}
          />
        )}

        {editTarget && (
          <EditContentModal
            target={editTarget}
            onSaved={handleEditSaved}
            onClose={() => setEditTarget(null)}
            onToast={showToast}
          />
        )}

        {editHistoryTarget && (
          <EditHistoryModal
            target={editHistoryTarget}
            onClose={() => setEditHistoryTarget(null)}
            onOpenProfile={(handle) => {
              setEditHistoryTarget(null);
              openProfileByHandle(handle);
            }}
            onSearchHashtag={(tag) => {
              setEditHistoryTarget(null);
              setSearchInitialTab('top');
              setShowSearch(true);
              showToast(`Searching ${tag}`);
            }}
          />
        )}

        {sheet === 'compose' && (
          <ComposeModal
            initialMode={composeMode}
            quotedPost={quotedPostForCompose}
            initialDraft={editingDraft}
            editingScheduled={editingScheduledPost}
            initialOpenSchedule={Boolean(composeQuickOpts?.openSchedule)}
            initialText={composeQuickOpts?.text || (composeQuickOpts?.location ? `📍 ${composeQuickOpts.location} ` : '')}
            draftsCount={postDrafts.length}
            scheduledCount={scheduledPosts.length}
            communities={communities}
            user={user}
            campus={campus}
            onSaveDraft={handleSaveDraft}
            onUpdateScheduled={handleUpdateScheduled}
            onOpenDraftsManager={() => {
              setSheet(null);
              setShowDraftsModal(postDrafts.length > 0 ? 'drafts' : 'scheduled');
            }}
            onOpenCreateSpace={() => { setSheet(null); setShowCreateSpace(true); }}
            onCreatePulse={(body, opts) => {
              const tempId = `p-${Date.now()}`;
              const qp = opts?.quotedPost;
              const quotePayload: Record<string, any> = {};
              if (qp?.id && isUuid(qp.id)) {
                if (qp.isComment) quotePayload.quoted_comment_id = qp.id;
                else quotePayload.quoted_post_id = qp.id;
              }
              const ts = Date.now();
              const extraEntries = opts?.extraThreadReplies ?? [];
              const scheduledForIso = opts?.scheduledForIso || null;
              const activeDraftId = editingDraft?.id;
              if (scheduledForIso) {
                void handlePost('pulse', {
                  body,
                  topic: opts?.topic || null,
                  reply_policy: opts?.replyPolicy || 'everyone',
                  scheduled_for: scheduledForIso,
                  status: 'scheduled',
                  media_json: opts?.mediaItems ?? (opts?.imageUrl ? [{ url: opts.imageUrl, type: 'image' }] : []),
                  link_preview_json: opts?.linkPreview ?? null,
                  thread_position: 0,
                  poll_json: opts?.pollOptions
                    ? {
                        totalVotes: 0,
                        endsIn: '24h left',
                        options: opts.pollOptions.map((label, i) => ({ id: `opt-${i}`, label, votes: 0 })),
                      }
                    : null,
                  ...quotePayload,
                }).then(async (realRootId) => {
                  if (realRootId && extraEntries.length > 0) {
                    let prevSavedId = realRootId;
                    for (let idx = 0; idx < extraEntries.length; idx += 1) {
                      const entry = extraEntries[idx];
                      const childMedia = entry.mediaItems ?? (entry.imageUrl ? [{ url: entry.imageUrl, type: 'image' }] : []);
                      const realChildId = await handlePost('pulse', {
                        body: entry.text || '',
                        topic: opts?.topic || null,
                        reply_policy: opts?.replyPolicy || 'everyone',
                        scheduled_for: scheduledForIso,
                        status: 'scheduled',
                        media_json: childMedia,
                        parent_post_id: prevSavedId,
                        thread_root_id: realRootId,
                        thread_position: idx + 1,
                      });
                      if (realChildId) prevSavedId = realChildId;
                    }
                  }
                  if (realRootId && authUserId) {
                    void listMyScheduledPosts(authUserId).then(setScheduledPosts);
                  }
                });
                if (activeDraftId && authUserId) {
                  void handleDeleteDraft(activeDraftId);
                }
                setEditingDraft(null);
                setComposeQuickOpts(null);
                setQuotedPostForCompose(null);
                showToast('Post scheduled');
                return;
              }
              const threadChildren: PulsePost[] = extraEntries.map((entry, idx) => {
                const childId = `p-thr-${ts}-${idx}`;
                const parentId = idx === 0 ? tempId : `p-thr-${ts}-${idx - 1}`;
                return {
                  id: childId,
                  author: { ...user, campus },
                  timeAgo: 'now',
                  category: 'for-you',
                  topic: opts?.topic,
                  tags: [],
                  body: entry.text || '',
                  imageUrl: entry.imageUrl ?? entry.mediaItems?.[0]?.url,
                  mediaItems: entry.mediaItems ?? (entry.imageUrl ? [{ url: entry.imageUrl, type: 'image' }] : []),
                  views: 1,
                  likes: 0,
                  reposts: 0,
                  quotes: 0,
                  replies: [],
                  parentPostId: parentId,
                  threadRootId: tempId,
                  threadPosition: idx + 1,
                  threadChildren: [],
                };
              });
              void handlePost('pulse', {
                body,
                topic: opts?.topic || null,
                reply_policy: opts?.replyPolicy || 'everyone',
                media_json: opts?.mediaItems ?? (opts?.imageUrl ? [{ url: opts.imageUrl, type: 'image' }] : []),
                link_preview_json: opts?.linkPreview ?? null,
                thread_position: 0,
                poll_json: opts?.pollOptions
                  ? {
                      totalVotes: 0,
                      endsIn: '24h left',
                      options: opts.pollOptions.map((label, i) => ({ id: `opt-${i}`, label, votes: 0 })),
                    }
                  : null,
                ...quotePayload,
              }).then(async (realRootId) => {
                if (!realRootId) return;
                if (activeDraftId && authUserId) {
                  void handleDeleteDraft(activeDraftId);
                }
                setPosts((prev) =>
                  prev.map((p) =>
                    p.id === tempId
                      ? {
                          ...p,
                          id: realRootId,
                          threadChildren: (p.threadChildren ?? []).map((c, idx) => ({
                            ...c,
                            threadRootId: realRootId,
                            parentPostId: idx === 0 ? realRootId : c.parentPostId,
                          })),
                        }
                      : p,
                  ),
                );
                let prevSavedId = realRootId;
                for (let idx = 0; idx < extraEntries.length; idx += 1) {
                  const entry = extraEntries[idx];
                  const tempChildId = threadChildren[idx].id;
                  const childMedia = entry.mediaItems ?? (entry.imageUrl ? [{ url: entry.imageUrl, type: 'image' }] : []);
                  const realChildId = await handlePost('pulse', {
                    body: entry.text || '',
                    topic: opts?.topic || null,
                    media_json: childMedia,
                    parent_post_id: prevSavedId,
                    thread_root_id: realRootId,
                    thread_position: idx + 1,
                  });
                  if (realChildId) {
                    const savedParent = prevSavedId;
                    prevSavedId = realChildId;
                    setPosts((prev) =>
                      prev.map((p) =>
                        p.id !== realRootId
                          ? p
                          : {
                              ...p,
                              threadChildren: (p.threadChildren ?? []).map((c, ci) => {
                                if (c.id === tempChildId) {
                                  return { ...c, id: realChildId, parentPostId: savedParent, threadRootId: realRootId };
                                }
                                if (ci === idx + 1) {
                                  return { ...c, parentPostId: realChildId };
                                }
                                return c;
                              }),
                            },
                      ),
                    );
                  }
                }
              });
              setPosts((prev) => {
                const updatedPrev = qp && !qp.isComment && qp.id
                  ? prev.map((p) => (p.id === qp.id ? { ...p, quotes: (p.quotes ?? 0) + 1 } : p))
                  : prev;
                return [
                  {
                    id: tempId,
                    author: { ...user, campus },
                    timeAgo: 'now',
                    category: 'for-you',
                    topic: opts?.topic,
                    tags: [],
                    body,
                    imageUrl: opts?.imageUrl,
                    mediaItems: opts?.mediaItems,
                    linkPreview: opts?.linkPreview ?? null,
                    quotedPost: opts?.quotedPost,
                    views: 1,
                    likes: 0,
                    reposts: 0,
                    quotes: 0,
                    replies: [],
                    threadPosition: 0,
                    threadChildren,
                    poll: opts?.pollOptions
                      ? {
                          totalVotes: 0,
                          endsIn: '24h left',
                          options: opts.pollOptions.map((label, i) => ({ id: `opt-${i}`, label, votes: 0 })),
                        }
                      : undefined,
                  },
                  ...updatedPrev,
                ];
              });
              setEditingDraft(null);
              setComposeQuickOpts(null);
              setQuotedPostForCompose(null);
              setProfileViewUser(null);
              setActiveTab('pulse');
              showToast(
                extraEntries.length > 0
                  ? `Thread posted (${extraEntries.length + 1} posts)`
                  : opts?.quotedPost
                    ? 'Quote posted'
                    : 'Posted',
              );
            }}
            onCreateReel={(caption, soundTitle, posterUrl, isLivePk, scheduledForIso) => {
              const tempId = `rl-${Date.now()}`;
              const activeDraftId = editingDraft?.id;
              if (scheduledForIso) {
                void handlePost('reel', {
                  body: caption,
                  sound_title: soundTitle,
                  media_json: posterUrl ? [{ url: posterUrl, type: 'video' }] : [],
                  is_live_pk: Boolean(isLivePk),
                  scheduled_for: scheduledForIso,
                  status: 'scheduled',
                }).then((realId) => {
                  if (realId && authUserId) void listMyScheduledPosts(authUserId).then(setScheduledPosts);
                });
                if (activeDraftId && authUserId) void handleDeleteDraft(activeDraftId);
                setEditingDraft(null);
                setComposeQuickOpts(null);
                showToast('Reel scheduled');
                return;
              }
              void handlePost('reel', {
                body: caption,
                sound_title: soundTitle,
                media_json: posterUrl ? [{ url: posterUrl, type: 'video' }] : [],
                is_live_pk: Boolean(isLivePk),
              }).then((realId) => {
                if (activeDraftId && authUserId) void handleDeleteDraft(activeDraftId);
                if (realId) setReels((prev) => prev.map((r) => (r.id === tempId ? { ...r, id: realId } : r)));
              });
              setReels((prev) => [
                {
                  id: tempId,
                  creator: user,
                  caption,
                  soundTitle,
                  videoPosterUrl: posterUrl,
                  badgeText: isLivePk ? 'LIVE PK' : 'NEW',
                  category: isLivePk ? 'live' : 'for-you',
                  durationSec: 15,
                  timeAgo: 'now',
                  likes: 1,
                  comments: [],
                  reposts: 0,
                  shares: 0,
                  isLivePk,
                },
                ...prev,
              ]);
              setEditingDraft(null);
              setComposeQuickOpts(null);
              setProfileViewUser(null);
              setActiveTab('reels');
              showToast('Reel published');
            }}
            onCreateSquad={(community, color, title, body, flair, maskMode, imageUrl, mediaItems?: PostMediaItem[], scheduledForIso?: string | null, flairId?: string | null, linkPreview?: import('./utils/linkPreview').LinkPreviewData | null) => {
              const tempId = `sq-${Date.now()}`;
              const activeDraftId = editingDraft?.id;
              if (scheduledForIso) {
                void handlePost('squad', {
                  community_slug: community,
                  title,
                  body,
                  flair,
                  ...(flairId ? { flair_id: flairId } : {}),
                  anonymous_mask: maskMode,
                  scheduled_for: scheduledForIso,
                  status: 'scheduled',
                  media_json: mediaItems ?? (imageUrl ? [{ url: imageUrl, type: 'image' }] : []),
                  link_preview_json: linkPreview ?? null,
                }).then((realId) => {
                  if (realId && authUserId) void listMyScheduledPosts(authUserId).then(setScheduledPosts);
                });
                if (activeDraftId && authUserId) void handleDeleteDraft(activeDraftId);
                setEditingDraft(null);
                setComposeQuickOpts(null);
                showToast('Squad post scheduled');
                return;
              }
              void handlePost('squad', {
                community_slug: community,
                title,
                body,
                flair,
                ...(flairId ? { flair_id: flairId } : {}),
                anonymous_mask: maskMode,
                media_json: mediaItems ?? (imageUrl ? [{ url: imageUrl, type: 'image' }] : []),
                link_preview_json: linkPreview ?? null,
              }).then((realId) => {
                if (activeDraftId && authUserId) void handleDeleteDraft(activeDraftId);
                if (realId) setSquadPosts((prev) => prev.map((s) => (s.id === tempId ? { ...s, id: realId } : s)));
              });
              const commNorm = community.toLowerCase();
              const commIcon = communities.find((c) => c.slug.toLowerCase() === commNorm || c.slug.toLowerCase() === `k/${commNorm}`)?.avatarUrl;
              const isOrg = Boolean(user.subscriptionTier?.startsWith('org_') || user.avatarShape === 'square');
              setSquadPosts((prev) => [
                {
                  id: tempId,
                  community,
                  communityColor: color,
                  communityAvatarUrl: commIcon,
                  author: maskMode ? 'Anonymous' : user.handle,
                  authorAvatarUrl: maskMode ? undefined : user.avatarUrl,
                  authorAvatarShape: maskMode ? undefined : user.avatarShape,
                  authorVerified: !maskMode && user.verified,
                  authorIsOrg: !maskMode && isOrg,
                  authorIsGov: !maskMode && user.isGov,
                  affiliatedOrg: maskMode ? undefined : user.affiliatedOrg,
                  affiliatedOrgAvatarUrl: maskMode ? undefined : user.affiliatedOrgAvatarUrl,
                  campus,
                  timeAgo: 'now',
                  flair,
                  title,
                  body,
                  imageUrl,
                  mediaItems,
                  linkPreview: linkPreview ?? null,
                  score: 1,
                  replyCount: 0,
                  userVote: 1,
                  joined: true,
                  anonymousMask: maskMode,
                  comments: [],
                },
                ...prev,
              ]);
              setEditingDraft(null);
              setComposeQuickOpts(null);
              setProfileViewUser(null);
              setActiveTab('squads');
              showToast(`Posted in ${community}`);
            }}
            onClose={() => {
              setQuotedPostForCompose(null);
              setEditingDraft(null);
              setEditingScheduledPost(null);
              setComposeQuickOpts(null);
              setSheet(null);
            }}
            onToast={showToast}
          />
        )}

        {openStoryIdx !== null && (() => {
          const allGroups = selfStory && selfStory.slides.length > 0 ? [selfStory, ...stories] : stories;
          const mappedIdx = openStoryIdx === -1 ? 0 : (selfStory && selfStory.slides.length > 0 ? openStoryIdx + 1 : openStoryIdx);
          return (
            <StoryViewerModal
              groups={allGroups}
              initialGroupIdx={mappedIdx}
              initialSlideId={openStorySlideId}
              onOpenSharedPost={(kind, pid) => {
                setOpenStoryIdx(null);
                setOpenStorySlideId(null);
                void openContentTarget(pid, null, kind, null);
              }}
              onMarkSeen={(gid) => {
                if (selfStory && gid === selfStory.id) return;
                setStories((prev) => prev.map((g) => (g.id === gid ? { ...g, seen: true } : g)));
              }}
              onViewSlide={(gid, sid) => {
                if (!authUserId || !isUuid(sid)) return;
                void recordStoryView(sid).then((res) => {
                  if (res.ok && typeof res.viewsCount === 'number') {
                    setStories((prev) =>
                      prev.map((g) =>
                        g.id === gid
                          ? { ...g, slides: g.slides.map((s) => (s.id === sid ? { ...s, viewsCount: res.viewsCount } : s)) }
                          : g,
                      ),
                    );
                  }
                });
              }}
              onLoadViewers={async (sid) => {
                if (!authUserId || !isUuid(sid)) return [];
                return listStoryViewers(sid);
              }}
              onToggleSlideLike={(gid, sid) => {
                setStories((prev) =>
                  prev.map((g) =>
                    g.id === gid
                      ? { ...g, slides: g.slides.map((s) => (s.id === sid ? { ...s, liked: !s.liked } : s)) }
                      : g,
                  ),
                );
                if (authUserId && isUuid(sid)) {
                  void toggleStoryLike(sid).then((res) => {
                    if (res.ok) {
                      setStories((prev) =>
                        prev.map((g) =>
                          g.id === gid
                            ? { ...g, slides: g.slides.map((s) => (s.id === sid ? { ...s, liked: res.liked, viewsCount: res.viewsCount ?? s.viewsCount } : s)) }
                            : g,
                        ),
                      );
                    }
                  });
                }
              }}
              onSendReply={(group, slide, text) => {
                const storyReply = {
                  storyId: slide.id,
                  authorName: group.authorName,
                  authorHandle: group.handle,
                  slideType: slide.type,
                  mediaUrl: slide.mediaUrl,
                  caption: slide.caption,
                  textOverlay: slide.textOverlay,
                  bgHexStart: slide.bgStart,
                  bgHexEnd: slide.bgEnd,
                };
                const existing = threads.find(
                  (t) =>
                    (isUuid(group.id) && t.peerUserId === group.id) ||
                    (group.handle && t.peerHandle?.toLowerCase() === group.handle.toLowerCase()) ||
                    t.name.toLowerCase() === group.authorName.toLowerCase(),
                );
                setThreads((prev) =>
                  prev.map((t) =>
                    t.id !== existing?.id
                      ? t
                      : {
                          ...t,
                          subtitle: `Replied to story: ${text}`,
                          lastTime: 'now', lastActivityAtMs: Date.now(),
                          messages: [
                            ...t.messages,
                            { id: `m-st-${Date.now()}`, sender: 'me' as const, senderName: user.name, text, time: 'now', storyReply },
                          ],
                        },
                  ),
                );
                if (authUserId && isUuid(group.id)) {
                  void (async () => {
                    let cid = existing && isUuid(existing.id) ? existing.id : undefined;
                    if (!cid) {
                      const { data } = await supabase.rpc('start_or_get_dm', { p_other_user_id: group.id });
                      if (data && isUuid(String(data))) cid = String(data);
                    }
                    if (cid) {
                      await sendMessage(cid, authUserId, text, {
                        story_id: slide.id,
                        author_name: group.authorName,
                        author_handle: group.handle,
                        slide_type: slide.type,
                        media_url: slide.mediaUrl || null,
                        caption: slide.caption || '',
                        text_overlay: slide.textOverlay || '',
                        bg_hex_start: slide.bgStart || '#141720',
                        bg_hex_end: slide.bgEnd || '#281816',
                      });
                    }
                  })();
                }
                showToast(`Sent reply to ${group.authorName.split(' ')[0]}`);
              }}
              onOpenComposer={() => {
                setOpenStoryIdx(null);
                setShowStoryComposer(true);
              }}
              onDeleteSlide={(gid, sid) => {
                if (selfStory && gid === selfStory.id) {
                  const rem = selfStory.slides.filter((s) => s.id !== sid);
                  setSelfStory(rem.length ? { ...selfStory, slides: rem } : null);
                  if (!rem.length) setOpenStoryIdx(null);
                }
                if (authUserId && isUuid(sid)) void deleteOwnStory(sid);
              }}
              onToast={showToast}
              onClose={() => { setOpenStoryIdx(null); setOpenStorySlideId(null); }}
            />
          );
        })()}

        {showStoryComposer && (
          <StoryComposerModal
            campus={campus}
            initialSharedPost={storySharedPostForComposer}
            onPostToFeed={(mediaUrl, isVideo, cap) => {
              const tempId = `p-cam-${Date.now()}`;
              const mediaType: 'image' | 'video' = isVideo ? 'video' : 'image';
              setPosts((prev) => [
                {
                  id: tempId,
                  author: user,
                  campus,
                  timeAgo: 'now',
                  timestampFull: 'Just now',
                  category: 'for-you',
                  body: cap,
                  tags: [],
                  mediaItems: [{ url: mediaUrl, type: mediaType }],
                  likes: 0,
                  reposts: 0,
                  views: 1,
                  replies: [],
                  liked: false,
                  reposted: false,
                  bookmarked: false,
                },
                ...prev,
              ]);
              setShowStoryComposer(false);
              setActiveTab('pulse');
              showToast('Posted to feed');
              if (authUserId) {
                void (async () => {
                  let finalUrl = mediaUrl;
                  if (finalUrl.startsWith('data:') || finalUrl.startsWith('blob:')) {
                    try {
                      const resp = await fetch(finalUrl);
                      const blob = await resp.blob();
                      const ext = isVideo ? 'mp4' : (blob.type.includes('png') ? 'png' : 'jpg');
                      const file = new File([blob], `post_${Date.now()}.${ext}`, { type: blob.type || (isVideo ? 'video/mp4' : 'image/jpeg') });
                      const pub = await uploadKruzMedia(authUserId, file, 'posts');
                      if (pub) finalUrl = pub;
                    } catch {
                      // keep local preview URL
                    }
                  }
                  const realId = await handlePost('pulse', {
                    campus,
                    body: cap,
                    media_json: [{ url: finalUrl, type: mediaType }],
                  });
                  if (realId) {
                    setPosts((prev) => prev.map((p) => (p.id === tempId ? { ...p, id: realId, mediaItems: [{ url: finalUrl, type: mediaType }] } : p)));
                  }
                })();
              }
            }}
            onPublish={(slide: StorySlide, closeFriends: boolean) => {
              const myId = authUserId || 'st-self';
              setSelfStory((prev) =>
                prev
                  ? {
                      ...prev,
                      avatarUrl: user.avatarUrl,
                      avatarShape: user.avatarShape,
                      verified: user.verified,
                      isGov: user.isGov,
                      affiliatedOrg: user.affiliatedOrg,
                      affiliatedOrgAvatarUrl: user.affiliatedOrgAvatarUrl,
                      isCloseFriends: closeFriends,
                      slides: [...prev.slides, slide],
                    }
                  : {
                      id: myId,
                      authorName: user.name,
                      handle: user.handle,
                      campus,
                      initials: user.initials,
                      accentColor: user.accentColor,
                      avatarUrl: user.avatarUrl,
                      avatarShape: user.avatarShape,
                      verified: user.verified,
                      isGov: user.isGov,
                      affiliatedOrg: user.affiliatedOrg,
                      affiliatedOrgAvatarUrl: user.affiliatedOrgAvatarUrl,
                      isCloseFriends: closeFriends,
                      isSelf: true,
                      seen: false,
                      slides: [slide],
                    },
              );
              if (authUserId) {
                void (async () => {
                  let finalMediaUrl = slide.mediaUrl || null;
                  if (finalMediaUrl && (finalMediaUrl.startsWith('data:') || finalMediaUrl.startsWith('blob:'))) {
                    try {
                      const resp = await fetch(finalMediaUrl);
                      const blob = await resp.blob();
                      const ext = slide.type === 'video' ? 'mp4' : (blob.type.includes('png') ? 'png' : 'jpg');
                      const file = new File([blob], `story_${Date.now()}.${ext}`, { type: blob.type || 'image/jpeg' });
                      const pub = await uploadKruzMedia(authUserId, file, 'stories');
                      if (pub) finalMediaUrl = pub;
                    } catch {
                      // fallback to original
                    }
                  }
                  const { data: ins, error: storyErr } = await supabase
                    .from('stories')
                    .insert({
                      author_id: authUserId,
                      slide_type: slide.type,
                      media_url: finalMediaUrl,
                      caption: slide.caption || '',
                      text_overlay: slide.textOverlay || '',
                      text_style: slide.textStyle ?? 0,
                      text_offset_x: slide.textOffsetX ?? 0,
                      text_offset_y: slide.textOffsetY ?? 0,
                      location_label: slide.campusSticker || null,
                      location_style: slide.locationStyle ?? 0,
                      location_offset_x: slide.locationOffsetX ?? 0,
                      location_offset_y: slide.locationOffsetY ?? 0,
                      music_tag: slide.musicTag || null,
                      media_fit: slide.mediaFit || 'fit',
                      bg_hex_start: slide.bgStart || '#141720',
                      bg_hex_end: slide.bgEnd || '#0A0B0E',
                      shared_post: slide.sharedPost || null,
                      stickers_json: slide.stickers ?? [],
                      filter_id: slide.filterId ?? null,
                      is_close_friends: closeFriends,
                      expires_at: new Date(Date.now() + 24 * 3600 * 1000).toISOString(),
                    })
                    .select('id')
                    .maybeSingle();
                  if (storyErr || !ins?.id) {
                    setSelfStory((prev) => {
                      if (!prev) return prev;
                      const rem = prev.slides.filter((s) => s.id !== slide.id);
                      return rem.length === 0 ? null : { ...prev, slides: rem };
                    });
                    showToast('Story failed to save — please try again');
                    return;
                  }
                  const realId = String(ins.id);
                  setSelfStory((prev) =>
                    prev
                      ? {
                          ...prev,
                          slides: prev.slides.map((s) => (s.id === slide.id ? { ...s, id: realId, mediaUrl: finalMediaUrl || s.mediaUrl } : s)),
                        }
                      : prev,
                  );
                })();
              }
              setShowStoryComposer(false);
              showToast(closeFriends ? 'Shared to Close Friends' : 'Story published');
            }}
            onClose={() => { setShowStoryComposer(false); setStorySharedPostForComposer(null); }}
          />
        )}

        {showGamesHub && (
          <GamesHubModal
            campus={campus}
            currentUserId={authUserId || user.id}
            onOpenProfile={(handle) => {
              setShowGamesHub(false);
              openProfileByHandle(handle);
            }}
            onClose={() => setShowGamesHub(false)}
            onToast={showToast}
            onOpenGame={(sid) => {
              setShowGamesHub(false);
              setActiveGlobalGameId(sid);
            }}
          />
        )}

        {activeGlobalGameId && (
          <GameBoardModal
            sessionId={activeGlobalGameId}
            currentUserId={authUserId || user.id}
            onClose={() => setActiveGlobalGameId(null)}
            onToast={showToast}
          />
        )}

        {showSearch && (
          <SearchPage
            key={`search-${searchInitialTab}-${searchInitialQuery}`}
            posts={posts}
            reels={reels}
            squads={squadPosts}
            communities={communities}
            isLoading={isHydratingFeed}
            initialTab={searchInitialTab}
            initialQuery={searchInitialQuery}
            onOpenPost={(id) => {
              setShowSearch(false);
              setProfileViewUser(null);
              setActiveTab('pulse');
              setOpenPulsePostId(id);
            }}
            onOpenReel={() => {
              setShowSearch(false);
              setProfileViewUser(null);
              setActiveTab('reels');
            }}
            onOpenSquad={(id) => {
              setShowSearch(false);
              setProfileViewUser(null);
              setActiveTab('squads');
              setOpenSquadPostId(id);
            }}
            onOpenCommunity={(slug) => openCommunityPage(slug)}
            onToggleJoinCommunity={toggleJoinCommunityBySlug}
            onJoinPublicGroup={async (groupId, title) => {
              setShowSearch(false);
              setProfileViewUser(null);
              setActiveTab('chat');
              try {
                await supabase.rpc('join_group_chat', { p_conversation_id: groupId });
                showToast(`Joined ${title}`);
              } catch {
                showToast(`Opened ${title}`);
              }
            }}
            onOpenProfile={(handle) => {
              setShowSearch(false);
              openProfileByHandle(handle);
            }}
            onOpenMedia={(items, idx, meta) => setLightbox({ items, initialIndex: idx, ...meta })}
            onClose={() => { setShowSearch(false); setSearchInitialQuery(''); }}
            onToast={showToast}
          />
        )}

        {showCreateSpace && (
          <CreateSpaceModal
            campus={campus}
            onCreate={(args) => void handleCreateSpace(args)}
            onClose={() => setShowCreateSpace(false)}
          />
        )}
        {lightbox && (() => {
          const synced = lightbox.postId ? posts.find((p) => p.id === lightbox.postId) : null;
          const syncedSq = !synced && lightbox.postId ? squadPosts.find((s) => s.id === lightbox.postId) : null;
          const livePayload: MediaLightboxPayload = synced
            ? {
                ...lightbox,
                authorAvatarUrl: synced.author.avatarUrl || lightbox.authorAvatarUrl,
                authorAvatarShape: synced.author.avatarShape,
                authorVerified: synced.author.verified,
                authorIsOrg: Boolean(synced.author.subscriptionTier?.startsWith('org_') || synced.author.avatarShape === 'square'),
                authorIsGov: synced.author.isGov,
                affiliatedOrg: synced.author.affiliatedOrg,
                affiliatedOrgAvatarUrl: synced.author.affiliatedOrgAvatarUrl,
                likes: synced.likes,
                reposts: synced.reposts,
                replies: synced.replies.length,
                liked: Boolean(synced.liked),
                reposted: Boolean(synced.reposted),
                bookmarked: Boolean(synced.bookmarked),
              }
            : syncedSq
              ? {
                  ...lightbox,
                  authorAvatarUrl: syncedSq.anonymousMask ? undefined : (syncedSq.authorAvatarUrl || syncedSq.communityAvatarUrl || lightbox.authorAvatarUrl),
                  authorAvatarShape: syncedSq.anonymousMask ? undefined : syncedSq.authorAvatarShape,
                  authorVerified: !syncedSq.anonymousMask && syncedSq.authorVerified,
                  authorIsOrg: !syncedSq.anonymousMask && syncedSq.authorIsOrg,
                  authorIsGov: !syncedSq.anonymousMask && syncedSq.authorIsGov,
                  affiliatedOrg: syncedSq.anonymousMask ? undefined : syncedSq.affiliatedOrg,
                  affiliatedOrgAvatarUrl: syncedSq.anonymousMask ? undefined : syncedSq.affiliatedOrgAvatarUrl,
                  likes: syncedSq.score,
                  reposts: syncedSq.reposts || 0,
                  replies: (syncedSq.replyCount ?? 0),
                  liked: syncedSq.userVote === 1,
                  reposted: Boolean(syncedSq.reposted),
                  bookmarked: Boolean(syncedSq.bookmarked),
                }
              : lightbox;
          return (
            <MediaLightbox
              payload={livePayload}
              onClose={() => setLightbox(null)}
              onOpenProfile={(handle) => {
                setLightbox(null);
                openProfileByHandle(handle);
              }}
              onToggleLike={(pid) => {
                const target = posts.find((p) => p.id === pid);
                if (target) {
                  const nextActive = !target.liked;
                  setPosts((prev) => prev.map((p) => (p.id === pid ? { ...p, liked: nextActive, likes: Math.max(0, p.likes + (nextActive ? 1 : -1)) } : p)));
                  if (isUuid(pid)) syncEngagement(pid, 'like', nextActive);
                } else {
                  const sq = squadPosts.find((s) => s.id === pid);
                  if (sq) {
                    const cur = (sq.userVote ?? 0) as -1 | 0 | 1;
                    const updated = applySilentSquadVote(sq.score || 0, sq.downvotes || 0, cur, 1);
                    setSquadPosts((prev) =>
                      prev.map((s) =>
                        s.id === pid ? { ...s, userVote: updated.vote, score: updated.upvotes, downvotes: updated.downvotes } : s,
                      ),
                    );
                    if (authUserId && isUuid(pid)) void setSquadVote(pid, updated.vote);
                  }
                }
              }}
              onToggleRepost={(pid) => {
                const target = posts.find((p) => p.id === pid);
                if (target) {
                  const nextActive = !target.reposted;
                  setPosts((prev) => prev.map((p) => (p.id === pid ? { ...p, reposted: nextActive, reposts: Math.max(0, p.reposts + (nextActive ? 1 : -1)) } : p)));
                  if (isUuid(pid)) syncEngagement(pid, 'repost', nextActive);
                } else {
                  const sq = squadPosts.find((s) => s.id === pid);
                  if (sq) {
                    const nextActive = !sq.reposted;
                    setSquadPosts((prev) => prev.map((s) => (s.id === pid ? { ...s, reposted: nextActive, reposts: Math.max(0, (s.reposts || 0) + (nextActive ? 1 : -1)) } : s)));
                    if (isUuid(pid)) syncEngagement(pid, 'repost', nextActive);
                  }
                }
              }}
              onToggleBookmark={(pid) => {
                const target = posts.find((p) => p.id === pid);
                const sq = squadPosts.find((s) => s.id === pid);
                const was = Boolean(target?.bookmarked ?? sq?.bookmarked);
                const nextActive = !was;
                if (target) {
                  setPosts((prev) => prev.map((p) => (p.id === pid ? { ...p, bookmarked: nextActive } : p)));
                } else if (sq) {
                  setSquadPosts((prev) => prev.map((s) => (s.id === pid ? { ...s, bookmarked: nextActive } : s)));
                }
                if (isUuid(pid)) syncEngagement(pid, 'bookmark', nextActive);
                showToast(was ? 'Removed from Bookmarks' : 'Added to Bookmarks');
              }}
              onToast={showToast}
            />
          );
        })()}
        {browserUrl && (
          <InAppBrowserSheet url={browserUrl} onClose={() => setBrowserUrl(null)} onToast={showToast} />
        )}
        {showCallsHub && (
          <CallsHubPage
            currentUserId={authUserId}
            calls={myCalls}
            friends={mutualFriends}
            onStartCall={async (cType, cTitle, fIds, schedIso) => {
              const { data, error } = await supabase.rpc('create_call', {
                p_call_type: cType,
                p_title: cTitle,
                p_invitee_ids: fIds,
                p_scheduled_for: schedIso,
              });
              if (error) { showToast(friendlyError(error, 'Could not start call.')); return; }
              await refreshCallsAndFriends();
              if (schedIso) {
                showToast(`Call scheduled · Code ${data?.invite_code || ''}`);
              } else if (data?.id) {
                const cRes = await supabase.rpc('list_my_calls');
                const found = Array.isArray(cRes.data) ? (cRes.data as CallRecordWeb[]).find((c) => c.id === data.id) : null;
                if (found) setActiveCall(found);
              }
            }}
            onJoinByCode={async (code) => {
              const { data, error } = await supabase.rpc('join_call_by_code', { p_invite_code: code });
              if (error) { showToast(friendlyError(error, 'Invalid call code.')); return; }
              await refreshCallsAndFriends();
              const cRes = await supabase.rpc('list_my_calls');
              const found = Array.isArray(cRes.data) ? (cRes.data as CallRecordWeb[]).find((c) => c.id === data?.id) : null;
              if (found) setActiveCall(found);
            }}
            onRejoinCall={async (call) => {
              const { error } = await supabase.rpc('respond_to_call', { p_call_id: call.id, p_action: 'join' });
              if (error) { showToast(friendlyError(error, 'Could not join call.')); return; }
              setActiveCall(call);
            }}
            onStartScheduledCall={async (call) => {
              const { error } = await supabase.rpc('respond_to_call', { p_call_id: call.id, p_action: 'start' });
              if (error) { showToast(friendlyError(error, 'Could not start scheduled call.')); return; }
              setActiveCall({ ...call, status: 'active' });
              void refreshCallsAndFriends();
            }}
            onCancelCall={async (call) => {
              const { error } = await supabase.rpc('respond_to_call', { p_call_id: call.id, p_action: 'end' });
              if (error) { showToast(friendlyError(error, 'Could not cancel call.')); return; }
              showToast('Scheduled call cancelled');
              await refreshCallsAndFriends();
            }}
            onBack={() => setShowCallsHub(false)}
          />
        )}
        {activeCall && (
          <ActiveCallOverlay
            call={activeCall}
            currentUserId={authUserId}
            currentUserName={user.name}
            currentUserAvatarUrl={user.avatarUrl}
            currentUserAvatarShape={user.avatarShape}
            friends={mutualFriends}
            onInviteFriend={async (fid) => {
              const { error } = await supabase.rpc('invite_to_call', { p_call_id: activeCall.id, p_invitee_id: fid });
              if (error) showToast(friendlyError(error, 'Could not send invite.'));
              else {
                showToast('Invite sent');
                await refreshCallsAndFriends();
              }
            }}
            onEnd={async () => {
              const action = activeCall.host_id === authUserId ? 'end' : 'leave';
              await supabase.rpc('respond_to_call', { p_call_id: activeCall.id, p_action: action });
              setActiveCall(null);
              void refreshCallsAndFriends();
            }}
            onToast={showToast}
          />
        )}
        {incomingCall && !activeCall && (
          <IncomingCallOverlay
            call={incomingCall}
            currentUserId={authUserId}
            onAccept={async () => {
              await supabase.rpc('respond_to_call', { p_call_id: incomingCall.id, p_action: 'join' });
              setActiveCall(incomingCall);
              setIncomingCall(null);
            }}
            onDecline={async () => {
              await supabase.rpc('respond_to_call', { p_call_id: incomingCall.id, p_action: 'decline' });
              setIncomingCall(null);
              void refreshCallsAndFriends();
            }}
          />
        )}
        {showAccountSwitcher && (
          <div className="sheet-backdrop" style={{ zIndex: 265, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20 }} onClick={() => setShowAccountSwitcher(false)}>
            <div style={{ width: '100%', maxWidth: 390, borderRadius: 22, background: 'var(--bg-subtle)', padding: 20, display: 'flex', flexDirection: 'column', gap: 10 }} onClick={(e) => e.stopPropagation()}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <strong style={{ fontSize: 18 }}>Accounts</strong>
                <span style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--ink-muted)' }}>{savedAccounts.length}/{MAX_SAVED_ACCOUNTS}</span>
              </div>
              {savedAccounts.map((acc) => {
                const isCur = acc.userId === authUserId;
                const tier = (acc.accountTier || 'free').toLowerCase();
                const isVerified = tier !== 'free' && tier !== '';
                const isOrg = tier.startsWith('org_');
                const isGov = tier === 'gov' || tier === 'gov_school';
                const accShape: AvatarShape = isOrg && acc.avatarShape === 'square' ? 'square' : 'circle';
                const accInit = (acc.displayName || acc.handle || 'K').split(' ').map((w) => w[0] || '').join('').slice(0, 2).toUpperCase() || 'K';
                return (
                  <button
                    key={acc.userId}
                    type="button"
                    onClick={async () => {
                      if (!isCur) {
                        const { error } = await supabase.auth.setSession({
                          access_token: acc.accessToken,
                          refresh_token: acc.refreshToken,
                        });
                        if (error) {
                          showToast('Session expired — please sign in again');
                          setAuthStage('login');
                        } else {
                          clearUserCache(authUserId);
                          resetAccountUiState();
                          setAuthUserId(acc.userId);
                          void hydrateLiveData(acc.userId);
                          showToast(`Switched to @${acc.handle}`);
                        }
                      }
                      setShowAccountSwitcher(false);
                    }}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      gap: 10,
                      padding: '10px 12px',
                      borderRadius: 14,
                      background: isCur ? 'var(--bg-input)' : 'transparent',
                      textAlign: 'left',
                    }}
                  >
                    <span style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
                      <Avatar initials={accInit} color="#2E323B" src={acc.avatarUrl} shape={accShape} size={38} />
                      <span style={{ minWidth: 0 }}>
                        <span style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                          <strong style={{ fontSize: 14, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                            {acc.displayName}
                          </strong>
                          {isVerified && <VerifiedSeal size={13.5} variant={isOrg ? 'org' : isGov ? 'gov' : 'premium'} />}
                          {acc.affiliatedOrg && (
                            <AffiliateBadge orgName={acc.affiliatedOrg} avatarUrl={acc.affiliatedOrgAvatarUrl} size={13} />
                          )}
                        </span>
                        <span style={{ display: 'block', fontSize: 12, color: 'var(--ink-muted)' }}>@{acc.handle}</span>
                      </span>
                    </span>
                    {isCur && <span style={{ fontSize: 12, fontWeight: 800, color: 'var(--brand)', flexShrink: 0 }}>Active</span>}
                  </button>
                );
              })}
              {savedAccounts.length < MAX_SAVED_ACCOUNTS ? (
                <div style={{ display: 'flex', gap: 10, marginTop: 6 }}>
                  <button type="button" className="r-chip" style={{ flex: 1, height: 40 }} onClick={() => { setShowAccountSwitcher(false); setAuthStage('login'); }}>
                    Add existing
                  </button>
                  <button type="button" className="btn-primary" style={{ flex: 1, height: 40 }} onClick={() => { setShowAccountSwitcher(false); setAuthStage('signup_1'); }}>
                    Create account
                  </button>
                </div>
              ) : (
                <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>Maximum 10 accounts reached.</div>
              )}
            </div>
          </div>
        )}
        </Suspense>
        </>
        )}
      </div>

      {!isWideStage && !authStage && (
        <aside className="desktop-rail-right" aria-label="Discover and market">
          <div className="desktop-search-sticky">
            <form
              className="desktop-search-form"
              onSubmit={(e) => {
                e.preventDefault();
                submitDesktopSearch(desktopSearchDraft);
              }}
            >
              <MagnifyingGlass size={16} weight="bold" style={{ flexShrink: 0 }} />
              <input
                type="search"
                value={desktopSearchDraft}
                onChange={(e) => setDesktopSearchDraft(e.target.value)}
                placeholder="Search Kruz"
                aria-label="Search Kruz"
              />
            </form>
          </div>

          {activeLiveSpace && (
            <button
              type="button"
              className="desktop-side-card"
              style={{ textAlign: 'left', cursor: 'pointer' }}
              onClick={() => handleJoinSpace(activeLiveSpace)}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: 7, fontSize: 12, fontWeight: 700, color: 'var(--brand)' }}>
                <Broadcast size={15} weight="fill" />
                <span>{activeLiveSpace.isLive || activeLiveSpace.status === 'live' ? 'Live Space' : 'Scheduled Space'}</span>
              </div>
              <strong style={{ fontSize: 14.5, color: 'var(--ink-primary)', lineHeight: 1.3 }}>{activeLiveSpace.title}</strong>
              <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
                Hosted by @{activeLiveSpace.hostHandle || 'kruz'} · {activeLiveSpace.listeners || 0} listening
              </span>
            </button>
          )}

          {desktopTrending.length > 0 && (
            <div className="desktop-side-card">
              <div className="desktop-side-title">Campus Trending</div>
              {desktopTrending.map((tr) => (
                <button
                  key={tr.label}
                  type="button"
                  className="desktop-trending-row"
                  onClick={() => submitDesktopSearch(tr.query)}
                >
                  <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{tr.sub}</span>
                  <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)' }}>{tr.label}</strong>
                  <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{tr.count} {tr.count === 1 ? 'post' : 'posts'}</span>
                </button>
              ))}
            </div>
          )}

          {topMarketMovers.length > 0 && (
            <div className="desktop-side-card">
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
                <span className="desktop-side-title">Post Market Movers</span>
                <button
                  type="button"
                  onClick={() => setSheet('post-market')}
                  style={{ fontSize: 11.5, fontWeight: 700, color: 'var(--brand)' }}
                >
                  View all
                </button>
              </div>
              {topMarketMovers.map((asset) => {
                const spot = asset.spotKz != null && Number.isFinite(asset.spotKz)
                  ? asset.spotKz
                  : kzSpotPrice(asset.sharesSupply, asset.heatScore, asset.ageHours);
                const chg = Number(asset.change24hPct || 0);
                const isFlat = Math.abs(chg) < 0.05;
                const up = chg > 0;
                const vol24 = Number(asset.volume24hKz || 0);
                const pts = Array.isArray(asset.sparkline) ? asset.sparkline.filter((n) => Number.isFinite(n)) : [];
                let sparkPath = '';
                if (pts.length >= 2) {
                  const minP = Math.min(...pts);
                  const maxP = Math.max(...pts);
                  const span = maxP - minP;
                  sparkPath = pts
                    .map((p, idx) => {
                      const x = (idx / (pts.length - 1)) * 44;
                      const y = span < 0.0001 ? 10 : 18 - ((p - minP) / span) * 16;
                      return `${idx === 0 ? 'M' : 'L'}${x.toFixed(1)},${y.toFixed(1)}`;
                    })
                    .join(' ');
                }
                const deltaColor = isFlat ? 'var(--ink-muted)' : up ? 'var(--emerald)' : 'var(--crimson, var(--danger, #FF453A))';
                return (
                  <button
                    key={asset.id}
                    type="button"
                    className="desktop-market-row"
                    onClick={() => setOpenMarketAssetId(asset.id)}
                  >
                    <Avatar
                      initials={asset.authorInitials || (asset.authorName || asset.authorHandle || 'K').slice(0, 2).toUpperCase()}
                      color={asset.authorColor || '#2E323B'}
                      src={asset.authorAvatarUrl}
                      shape={asset.authorIsSquare ? 'square' : 'circle'}
                      size={32}
                    />
                    <span style={{ minWidth: 0, textAlign: 'left', flex: 1 }}>
                      <strong style={{ display: 'block', fontSize: 13.5, color: 'var(--ink-primary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                        {asset.authorName || asset.authorHandle}
                      </strong>
                      <span style={{ display: 'block', fontSize: 11.5, color: 'var(--ink-muted)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                        {vol24 > 0 ? `@${asset.authorHandle} · ${vol24.toFixed(1)} KZ 24h` : `@${asset.authorHandle}`}
                      </span>
                    </span>
                    {sparkPath && (
                      <svg width="44" height="20" viewBox="0 0 44 20" aria-hidden="true" style={{ flexShrink: 0, overflow: 'visible' }}>
                        <path
                          d={sparkPath}
                          fill="none"
                          stroke={isFlat ? 'var(--ink-muted)' : up ? 'var(--emerald)' : 'var(--crimson, #FF453A)'}
                          strokeWidth="1.75"
                          strokeLinecap="round"
                          strokeLinejoin="round"
                        />
                      </svg>
                    )}
                    <span style={{ textAlign: 'right', flexShrink: 0 }}>
                      <strong style={{ display: 'block', fontSize: 13, color: 'var(--ink-primary)' }}>{spot.toFixed(2)} KZ</strong>
                      <span style={{ display: 'block', fontSize: 11.5, fontWeight: 700, color: deltaColor }}>
                        {up ? '+' : ''}{chg.toFixed(1)}%
                      </span>
                    </span>
                  </button>
                );
              })}
            </div>
          )}

          {whoToFollow.length > 0 && (
            <div className="desktop-side-card">
              <div className="desktop-side-title">Who to follow</div>
              {whoToFollow.map((person) => {
                const isFol = Boolean(rightFollowedHandles[person.handle.toLowerCase()]);
                const isOrg = Boolean(person.subscriptionTier?.startsWith('org_') || person.avatarShape === 'square');
                return (
                  <div key={person.handle} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
                    <button
                      type="button"
                      onClick={() => openProfileByHandle(person.handle, person.name, person.avatarUrl)}
                      style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0, flex: 1, textAlign: 'left' }}
                    >
                      <Avatar
                        initials={person.initials}
                        color={person.accentColor || '#2E323B'}
                        src={person.avatarUrl}
                        shape={person.avatarShape === 'square' ? 'square' : 'circle'}
                        size={38}
                      />
                      <span style={{ minWidth: 0, display: 'flex', flexDirection: 'column' }}>
                        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, minWidth: 0 }}>
                          <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                            {person.name}
                          </strong>
                          {person.verified && (
                            <VerifiedSeal size={13} variant={isOrg ? 'org' : person.isGov ? 'gov' : 'premium'} />
                          )}
                          {person.affiliatedOrg && (
                            <AffiliateBadge orgName={person.affiliatedOrg} avatarUrl={person.affiliatedOrgAvatarUrl} size={13} />
                          )}
                        </span>
                        <span style={{ fontSize: 12, color: 'var(--ink-muted)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                          @{person.handle}
                        </span>
                      </span>
                    </button>
                    <button
                      type="button"
                      onClick={async () => {
                        if (!authUserId) { showToast('Sign in to follow'); return; }
                        const hKey = person.handle.toLowerCase();
                        setRightFollowedHandles((prev) => ({ ...prev, [hKey]: !isFol }));
                        const res = await toggleFollow(person.handle);
                        if (!res) {
                          setRightFollowedHandles((prev) => ({ ...prev, [hKey]: isFol }));
                          showToast('Could not update follow');
                        } else {
                          setRightFollowedHandles((prev) => ({ ...prev, [hKey]: res.following }));
                        }
                      }}
                      style={{
                        height: 32,
                        padding: '0 14px',
                        borderRadius: 999,
                        fontSize: 12.5,
                        fontWeight: 700,
                        flexShrink: 0,
                        background: isFol ? 'transparent' : 'var(--btn-solid-bg)',
                        color: isFol ? 'var(--ink-primary)' : 'var(--btn-solid-ink)',
                        border: isFol ? '1px solid var(--border-strong)' : 'none',
                      }}
                    >
                      {isFol ? 'Following' : 'Follow'}
                    </button>
                  </div>
                );
              })}
            </div>
          )}

          <div className="desktop-side-card">
            <div className="desktop-side-title">Active Communities</div>
            {communities.length === 0 ? (
              <div style={{ fontSize: 13, color: 'var(--ink-muted)' }}>No communities yet. Create one in Squads.</div>
            ) : (
              communities.slice(0, 3).map((c) => (
                <button
                  key={c.slug}
                  type="button"
                  className="desktop-comm-row"
                  onClick={() => openCommunityPage(c.slug)}
                >
                  <span style={{ fontWeight: 700, color: 'var(--ink-primary)', fontSize: 13.5 }}>{c.slug}</span>
                  <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{c.membersCount} {c.membersCount === 1 ? 'member' : 'members'}</span>
                </button>
              ))
            )}
          </div>

          {authUserId && (
            <div className="desktop-side-card">
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
                <span className="desktop-side-title">Wallet</span>
              </div>
              <div style={{ display: 'flex', gap: 8 }}>
                <button type="button" className="desktop-side-btn" style={{ flex: 1 }} onClick={() => setSheet('post-market')}>
                  Post Market
                </button>
                <button
                  type="button"
                  style={{
                    flex: 1,
                    height: 36,
                    borderRadius: 999,
                    border: '1px solid var(--border-strong)',
                    color: 'var(--ink-primary)',
                    fontSize: 13.5,
                    fontWeight: 700,
                  }}
                  onClick={() => { setWalletInitialSection('cash'); setSheet('wallet'); }}
                >
                  Open Wallet
                </button>
              </div>
            </div>
          )}

          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 8px', fontSize: 11.5, color: 'var(--ink-muted)' }}>
            <button
              type="button"
              onClick={cycleCampus}
              style={{ fontSize: 11.5, fontWeight: 700, color: 'var(--ink-secondary)', display: 'inline-flex', alignItems: 'center', gap: 4 }}
            >
              <MapPin size={12} weight="bold" /> {campus}
            </button>
            <span>© {localYear} Kruz</span>
          </div>
        </aside>
      )}
      {authUserId && ownerModeration?.accountStatus === 'suspended' && (
        <Suspense fallback={null}>
          <SuspendedAccountGate
            handle={user.handle || 'kruz_user'}
            moderation={ownerModeration}
            onSubmitAppeal={async (msg) => {
              const res = await submitAccountAppeal(msg);
              if (res.ok && res.appeal) {
                setOwnerModeration((cur) => (cur ? { ...cur, latestAppeal: res.appeal } : cur));
                showToast('Appeal submitted');
              }
              return res;
            }}
            onSwitchAccount={savedAccounts.length > 1 ? () => setShowAccountSwitcher(true) : undefined}
            onSignOut={() => {
              clearUserCache(authUserId);
              void supabase.auth.signOut();
              setAuthUserId(null);
              resetAccountUiState();
              setPosts([]);
              setSquadPosts([]);
              setReels([]);
              setMarketAssets([]);
              setAuthStage('welcome');
            }}
          />
        </Suspense>
      )}
      {showAppealModal && ownerModeration && (
        <Suspense fallback={null}>
          <AccountAppealModal
            moderation={ownerModeration}
            onSubmit={async (msg) => {
              const res = await submitAccountAppeal(msg);
              if (res.ok && res.appeal) {
                setOwnerModeration((cur) => (cur ? { ...cur, latestAppeal: res.appeal } : cur));
                showToast('Appeal submitted');
              }
              return res;
            }}
            onClose={() => setShowAppealModal(false)}
          />
        </Suspense>
      )}
      {liveNotifBanner && (
        <button
          type="button"
          className="kchat-live-banner"
          onClick={() => handleSelectNotificationTarget(liveNotifBanner)}
        >
          <Avatar
            initials={liveNotifBanner.actorInitials}
            color={liveNotifBanner.actorColor}
            src={liveNotifBanner.actorAvatarUrl}
            shape={liveNotifBanner.actorIsSquare ? 'square' : 'circle'}
            size={34}
          />
          <span style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column', gap: 1 }}>
            <strong style={{ fontSize: 13, color: 'var(--ink-primary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{liveNotifBanner.title}</strong>
            {liveNotifBanner.body && (
              <span style={{ fontSize: 11.5, color: 'var(--ink-secondary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{liveNotifBanner.body}</span>
            )}
          </span>
        </button>
      )}
      {activePostAnalyticsId && (
        <Suspense fallback={null}>
          <PostAnalyticsModal
            postId={activePostAnalyticsId}
            onClose={() => setActivePostAnalyticsId(null)}
            onOpenPost={(pid, kind) => {
              setActivePostAnalyticsId(null);
              if (kind === 'squad') {
                setProfileViewUser(null);
                setActiveTab('squads');
                setOpenSquadPostId(pid);
              } else if (kind === 'reel') {
                setProfileViewUser(null);
                setOpenReelId(pid);
                setActiveTab('reels');
              } else {
                setProfileViewUser(null);
                setActiveTab('pulse');
                setOpenPulsePostId(pid);
              }
            }}
          />
        </Suspense>
      )}
      {showResetPassword && (
        <div
          className="sheet-backdrop"
          style={{ zIndex: 200, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20 }}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="kruz-reset-password-title"
            style={{
              width: '100%',
              maxWidth: 400,
              borderRadius: 20,
              background: 'var(--bg-subtle)',
              border: '1px solid var(--border-hairline)',
              padding: 24,
              display: 'flex',
              flexDirection: 'column',
              gap: 14,
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
              <KruzOfficialLogo size={32} radius={9} />
              <h2
                id="kruz-reset-password-title"
                style={{ margin: 0, fontSize: 19, fontWeight: 800, color: 'var(--ink-primary)' }}
              >
                Set new password
              </h2>
            </div>
            <p style={{ margin: 0, fontSize: 13.5, lineHeight: 1.45, color: 'var(--ink-muted)' }}>
              Choose a new password (at least 8 characters) for your Kruz account.
            </p>
            <form
              style={{ display: 'flex', flexDirection: 'column', gap: 12 }}
              onSubmit={async (e) => {
                e.preventDefault();
                if (resetBusy) return;
                setResetError(null);
                if (newPasswordInput.length < 8) {
                  setResetError('Password must be at least 8 characters.');
                  return;
                }
                if (newPasswordInput !== confirmPasswordInput) {
                  setResetError('Passwords do not match.');
                  return;
                }
                setResetBusy(true);
                try {
                  if (resetTokenHash) {
                    const { error: otpErr } = await supabase.auth.verifyOtp({
                      token_hash: resetTokenHash,
                      type: 'recovery',
                    });
                    if (otpErr) {
                      setResetLinkExpired(true);
                      setResetTokenHash(null);
                      setResetError(
                        friendlyError(
                          otpErr,
                          'This reset link has expired or was already used. Request a fresh reset link from Log in.',
                        ),
                      );
                      return;
                    }
                    setResetTokenHash(null);
                    setResetLinkExpired(false);
                  }
                  const { data: sessData } = await supabase.auth.getSession();
                  if (!sessData.session) {
                    setResetLinkExpired(true);
                    setResetError(
                      'Your reset link expired or is missing a valid session. Request a fresh link from Log in → Forgot password?.',
                    );
                    return;
                  }
                  const { error } = await supabase.auth.updateUser({ password: newPasswordInput });
                  if (error) {
                    setResetError(friendlyError(error, 'Could not update password. Please try again.'));
                    return;
                  }
                  setNewPasswordInput('');
                  setConfirmPasswordInput('');
                  setShowNewPassword(false);
                  setShowConfirmPassword(false);
                  setResetError(null);
                  setResetTokenHash(null);
                  setResetLinkExpired(false);
                  setShowResetPassword(false);
                  setAuthStage(null);
                  window.history.replaceState({}, '', '/');
                  showToast('Password updated');
                } finally {
                  setResetBusy(false);
                }
              }}
            >
              <div style={{ position: 'relative', display: 'flex', alignItems: 'center' }}>
                <input
                  type={showNewPassword ? 'text' : 'password'}
                  autoComplete="new-password"
                  value={newPasswordInput}
                  onChange={(e) => {
                    setNewPasswordInput(e.target.value);
                    if (resetError && !resetLinkExpired) setResetError(null);
                  }}
                  placeholder="New password"
                  style={{
                    width: '100%',
                    height: 46,
                    borderRadius: 12,
                    border: '1px solid var(--border-hairline)',
                    background: 'var(--bg-canvas)',
                    color: 'var(--ink-primary)',
                    padding: '0 44px 0 14px',
                    fontSize: 14.5,
                    outline: 'none',
                  }}
                />
                <button
                  type="button"
                  onClick={() => setShowNewPassword((v) => !v)}
                  aria-label={showNewPassword ? 'Hide new password' : 'Show new password'}
                  style={{
                    position: 'absolute',
                    right: 8,
                    color: 'var(--ink-muted)',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    background: 'none',
                    border: 'none',
                    cursor: 'pointer',
                    padding: 6,
                  }}
                >
                  {showNewPassword ? <EyeSlash size={18} /> : <Eye size={18} />}
                </button>
              </div>
              <div style={{ position: 'relative', display: 'flex', alignItems: 'center' }}>
                <input
                  type={showConfirmPassword ? 'text' : 'password'}
                  autoComplete="new-password"
                  value={confirmPasswordInput}
                  onChange={(e) => {
                    setConfirmPasswordInput(e.target.value);
                    if (resetError && !resetLinkExpired) setResetError(null);
                  }}
                  placeholder="Confirm new password"
                  style={{
                    width: '100%',
                    height: 46,
                    borderRadius: 12,
                    border: '1px solid var(--border-hairline)',
                    background: 'var(--bg-canvas)',
                    color: 'var(--ink-primary)',
                    padding: '0 44px 0 14px',
                    fontSize: 14.5,
                    outline: 'none',
                  }}
                />
                <button
                  type="button"
                  onClick={() => setShowConfirmPassword((v) => !v)}
                  aria-label={showConfirmPassword ? 'Hide confirm password' : 'Show confirm password'}
                  style={{
                    position: 'absolute',
                    right: 8,
                    color: 'var(--ink-muted)',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    background: 'none',
                    border: 'none',
                    cursor: 'pointer',
                    padding: 6,
                  }}
                >
                  {showConfirmPassword ? <EyeSlash size={18} /> : <Eye size={18} />}
                </button>
              </div>
              {resetError && (
                <div
                  role="alert"
                  style={{
                    fontSize: 12.5,
                    lineHeight: 1.4,
                    color: '#FF4F04',
                    background: 'rgba(255, 79, 4, 0.1)',
                    border: '1px solid rgba(255, 79, 4, 0.28)',
                    borderRadius: 10,
                    padding: '9px 12px',
                  }}
                >
                  {resetError}
                </div>
              )}
              <div style={{ display: 'flex', gap: 10, marginTop: 4 }}>
                <button
                  type="button"
                  className="r-chip"
                  style={{ flex: 1, height: 44 }}
                  onClick={() => {
                    setNewPasswordInput('');
                    setConfirmPasswordInput('');
                    setShowNewPassword(false);
                    setShowConfirmPassword(false);
                    setResetError(null);
                    setResetTokenHash(null);
                    setResetLinkExpired(false);
                    setShowResetPassword(false);
                    window.history.replaceState({}, '', '/');
                    if (!authUserId) setAuthStage('login');
                  }}
                >
                  {authUserId ? 'Cancel' : 'Back to Log in'}
                </button>
                <button
                  type="submit"
                  className="btn-primary"
                  style={{ flex: 1, height: 44 }}
                  disabled={
                    resetBusy ||
                    newPasswordInput.length < 8 ||
                    confirmPasswordInput.length === 0 ||
                    (resetLinkExpired && !resetTokenHash && !authUserId)
                  }
                >
                  {resetBusy ? 'Updating...' : 'Update password'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
      {showSplash && <KruzSplashOverlay onFinished={() => setShowSplash(false)} />}
    </div>
  );
}

function RepostSheetWeb({
  reposted,
  onRepost,
  onQuote,
  onClose,
}: {
  reposted: boolean;
  onRepost: () => void;
  onQuote: () => void;
  onClose: () => void;
}) {
  const sheet = useDraggableSheet({ allowExpand: false, onDismiss: onClose });
  return (
    <div className="sheet-backdrop" style={{ ...sheet.backdropStyle, zIndex: 265, transition: 'opacity 140ms ease' }} onClick={onClose}>
      <div
        className="sheet-panel"
        style={{ ...sheet.panelStyle, paddingBottom: 'calc(18px + var(--safe-bottom))', willChange: 'transform' }}
        onClick={(e) => e.stopPropagation()}
      >
        <div {...sheet.handleProps}>
          <div className="sheet-handle" />
        </div>
        <div style={{ padding: '10px 8px 0', display: 'flex', flexDirection: 'column' }}>
          <button
            onClick={onRepost}
            style={{ display: 'flex', alignItems: 'center', gap: 14, padding: '14px 16px', fontSize: 15.5, fontWeight: 600, color: reposted ? 'var(--emerald)' : 'var(--ink-primary)', textAlign: 'left' }}
          >
            <Repeat size={21} weight={reposted ? 'bold' : 'regular'} />
            {reposted ? 'Undo repost' : 'Repost'}
          </button>
          <button
            onClick={onQuote}
            style={{ display: 'flex', alignItems: 'center', gap: 14, padding: '14px 16px', fontSize: 15.5, fontWeight: 600, color: 'var(--ink-primary)', textAlign: 'left' }}
          >
            <PencilSimpleLine size={21} />
            Quote
          </button>
        </div>
      </div>
    </div>
  );
}
