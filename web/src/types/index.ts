import type { LinkPreviewData } from '../utils/linkPreview';

export type AppTab = 'pulse' | 'squads' | 'vibe' | 'reels' | 'chat';
export type ThemeMode = 'oled' | 'dark' | 'light';
export type AvatarShape = 'circle' | 'square';
export type SubscriptionTier =
  | 'free'
  | 'premium'
  | 'premium_pro'
  | 'gov_school'
  | 'org_starter'
  | 'org_growth'
  | 'org_scale'
  | 'org_custom';

export type AccountStatus = 'active' | 'restricted' | 'suspended';

export interface AccountAppeal {
  id: string;
  appealType: 'suspended' | 'restricted';
  message: string;
  status: 'pending' | 'under_review' | 'approved' | 'rejected';
  reviewerNote?: string;
  reviewedAt?: string;
  createdAt?: string;
}

export interface AccountModerationStatus {
  accountStatus: AccountStatus;
  isBanned: boolean;
  banReason?: string;
  restrictionReason?: string;
  restrictedUntil?: string;
  restrictedFeatures: string[];
  suspendedAt?: string;
  latestAppeal?: AccountAppeal | null;
}

export interface UserProfile {
  id: string;
  name: string;
  handle: string;
  campus: string;
  department: string;
  level: string;
  initials: string;
  avatarUrl?: string;
  bannerUrl?: string;
  accentColor: string;
  avatarShape: AvatarShape;
  passFinish?: 'flame' | 'obsidian' | 'chalk';
  verified: boolean;
  isGov?: boolean;
  kycVerified: boolean;
  subscriptionTier?: SubscriptionTier;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  bio: string;
  location?: string;
  website?: string;
  followers: number;
  following: number;
  karmaScore?: number;
  followsMe?: boolean;
  email?: string;
  joinedDate?: string;
  verifiedSince?: string;
  accountStatus?: AccountStatus;
  isBanned?: boolean;
  banReason?: string;
  restrictedUntil?: string;
  restrictionReason?: string;
  restrictedFeatures?: string[];
  suspendedAt?: string;
}

export interface PollOption {
  id: string;
  label: string;
  votes: number;
}

export interface CashtagCard {
  ticker: string;
  label: string;
  priceNgn: number;
  changePct: number;
  sparkline: number[];
}

export interface PostMediaItem {
  url: string;
  type: 'image' | 'video';
  thumbnailUrl?: string;
  durationLabel?: string;
  alt?: string;
}

export interface StoryViewerRow {
  id: string;
  handle: string;
  displayName: string;
  avatarUrl?: string;
  avatarShape?: AvatarShape;
  verified?: boolean;
  isOrg?: boolean;
  isGov?: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  liked?: boolean;
  viewedAt?: string;
}

export interface StorySharedPost {
  postId: string;
  postKind: 'pulse' | 'squad' | 'reel';
  authorName: string;
  authorHandle: string;
  authorAvatarUrl?: string;
  authorIsSquare?: boolean;
  authorVerified?: boolean;
  authorIsGov?: boolean;
  authorAffiliatedOrg?: string;
  authorAffiliatedOrgAvatarUrl?: string;
  community?: string;
  title?: string;
  body: string;
  mediaUrl?: string;
  mediaItems?: PostMediaItem[];
  thumbnailUrl?: string;
  isVideo?: boolean;
  offsetX?: number;
  offsetY?: number;
  scale?: number;
}

export interface StorySlide {
  id: string;
  type: 'photo' | 'video' | 'text' | 'post';
  mediaUrl?: string;
  mediaItems?: PostMediaItem[];
  mediaFit?: 'fit' | 'fill';
  sharedPost?: StorySharedPost;
  caption: string;
  bgStart?: string;
  bgEnd?: string;
  musicTag?: string;
  campusSticker?: string;
  locationStyle?: number;
  locationOffsetX?: number;
  locationOffsetY?: number;
  textOverlay?: string;
  textStyle?: number;
  textOffsetX?: number;
  textOffsetY?: number;
  timeAgo: string;
  durationMs?: number;
  liked?: boolean;
  viewsCount?: number;
  viewers?: string[];
  viewerItems?: StoryViewerRow[];
  stickers?: Array<{ id: string; type: 'poll' | 'question' | 'slider'; prompt: string; options?: string[]; emoji?: string }>;
  filterId?: string;
}

export interface StoryGroup {
  id: string;
  authorName: string;
  handle: string;
  campus: string;
  initials: string;
  accentColor: string;
  avatarUrl?: string;
  avatarShape?: AvatarShape;
  verified?: boolean;
  isGov?: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  isCloseFriends?: boolean;
  isSelf?: boolean;
  seen?: boolean;
  slides: StorySlide[];
}

export interface PostReply {
  id: string;
  authorId?: string;
  author: Pick<
    UserProfile,
    'name' | 'handle' | 'campus' | 'initials' | 'avatarUrl' | 'accentColor' | 'avatarShape' | 'verified' | 'isGov' | 'affiliatedOrg' | 'affiliatedOrgAvatarUrl'
  >;
  body: string;
  timeAgo: string;
  createdAt?: string;
  likes: number;
  liked?: boolean;
  reposts?: number;
  reposted?: boolean;
  quotes?: number;
  bookmarks?: number;
  bookmarked?: boolean;
  imageUrl?: string;
  mediaItems?: PostMediaItem[];
  linkPreview?: LinkPreviewData | null;
  views?: number;
  editedAt?: string;
  editCount?: number;
  anonymousMask?: boolean;
  replies?: PostReply[];
}

export interface PulsePost {
  id: string;
  author: UserProfile;
  isDeleted?: boolean;
  deletedReason?: 'author' | 'moderator' | 'suspended' | 'system' | 'not_found';
  collabUsers?: Pick<UserProfile, 'name' | 'initials' | 'avatarUrl' | 'accentColor'>[];
  timeAgo: string;
  createdAt?: string;
  timestampFull?: string;
  body: string;
  category: 'for-you' | 'campus' | 'following';
  topic?: string;
  tags: string[];
  views: number;
  likes: number;
  liked?: boolean;
  reposts: number;
  quotes?: number;
  bookmarks?: number;
  reposted?: boolean;
  bookmarked?: boolean;
  replies: PostReply[];
  imageUrl?: string;
  imageAlt?: string;
  mediaItems?: PostMediaItem[];
  linkPreview?: LinkPreviewData | null;
  poll?: {
    totalVotes: number;
    endsIn: string;
    userVotedId?: string;
    options: PollOption[];
  };
  cashtag?: CashtagCard;
  quotedPost?: {
    id?: string;
    authorName: string;
    handle: string;
    campus: string;
    avatarUrl?: string;
    avatarShape?: AvatarShape;
    initials: string;
    accentColor: string;
    verified?: boolean;
    isGov?: boolean;
    affiliatedOrg?: string;
    affiliatedOrgAvatarUrl?: string;
    timeAgo?: string;
    imageUrl?: string;
    mediaItems?: PostMediaItem[];
    space?: AudioSpace;
    body: string;
    isComment?: boolean;
    parentPostId?: string;
    parentPostKind?: 'pulse' | 'squad' | 'reel';
    parentCommunitySlug?: string;
    authorSuspended?: boolean;
    isDeleted?: boolean;
    deletedReason?: 'author' | 'moderator' | 'suspended' | 'system' | 'not_found';
  };
  mediaCard?: {
    title: string;
    subtitle: string;
    badge: string;
  };
  space?: AudioSpace;
  subscriberOnly?: boolean;
  parentPostId?: string;
  threadRootId?: string;
  threadPosition?: number;
  threadChildren?: PulsePost[];
  avgDwellMs?: number;
  watchCompletions?: number;
  rewatches?: number;
  skips?: number;
  editedAt?: string;
  editCount?: number;
}

export interface SquadComment {
  id: string;
  authorId?: string;
  author: string;
  authorAvatarUrl?: string;
  authorAvatarShape?: AvatarShape;
  authorVerified?: boolean;
  authorIsOrg?: boolean;
  authorIsGov?: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  campus: string;
  timeAgo: string;
  createdAt?: string;
  body: string;
  score: number;
  downvotes?: number;
  replyCount?: number;
  userVote?: 1 | -1 | 0;
  liked?: boolean;
  reposted?: boolean;
  reposts?: number;
  bookmarked?: boolean;
  quotes?: number;
  isOp?: boolean;
  anonymousMask?: boolean;
  editedAt?: string;
  editCount?: number;
  linkPreview?: LinkPreviewData | null;
  mediaUrl?: string;
  mediaItems?: PostMediaItem[];
  children?: SquadComment[];
}

export interface SquadPost {
  id: string;
  community: string;
  isDeleted?: boolean;
  deletedReason?: 'author' | 'moderator' | 'suspended' | 'system' | 'not_found';
  communityColor: string;
  communityAvatarUrl?: string;
  author: string;
  authorAvatarUrl?: string;
  authorAvatarShape?: AvatarShape;
  authorVerified?: boolean;
  authorIsOrg?: boolean;
  authorIsGov?: boolean;
  campus: string;
  timeAgo: string;
  createdAt?: string;
  flair: string;
  flairId?: string | null;
  flairColor?: string | null;
  flairTextColor?: string | null;
  title: string;
  body: string;
  imageUrl?: string;
  mediaItems?: PostMediaItem[];
  linkPreview?: LinkPreviewData | null;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  score: number;
  downvotes?: number;
  replyCount?: number;
  userVote?: 1 | -1 | 0;
  joined?: boolean;
  bookmarked?: boolean;
  reposts?: number;
  reposted?: boolean;
  anonymousMask?: boolean;
  comments: SquadComment[];
  crosspostedTo?: string;
  crosspostSourceId?: string;
  crosspostOriginCommunity?: string;
  crosspostOriginAuthor?: string;
  views?: number;
  avgDwellMs?: number;
  skips?: number;
  editedAt?: string;
  editCount?: number;
}

export interface VibePeer {
  id: string;
  name: string;
  handle: string;
  campus: string;
  course: string;
  level: string;
  initials: string;
  videoPosterUrl: string;
  avatarUrl: string;
  avatarShape?: AvatarShape;
  accentColor: string;
  verifiedEdu: boolean;
  kycVerified: boolean;
  isOrg?: boolean;
  isGov?: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  onlineStatus: string;
  interests: string[];
  icebreakers: string[];
  vibeTag: string;
  isAnonymous?: boolean;
}

export interface ReelComment {
  id: string;
  authorId?: string;
  user: string;
  avatarUrl?: string;
  avatarShape?: AvatarShape;
  initials: string;
  color: string;
  text: string;
  timeAgo: string;
  likes: number;
  liked?: boolean;
  reposts?: number;
  reposted?: boolean;
  bookmarks?: number;
  bookmarked?: boolean;
  quotes?: number;
  verified?: boolean;
  isOrg?: boolean;
  isGov?: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  isCreator?: boolean;
  likedByCreator?: boolean;
  editedAt?: string;
  editCount?: number;
  mediaUrl?: string;
  mediaItems?: PostMediaItem[];
  anonymousMask?: boolean;
  replies?: Omit<ReelComment, 'replies'>[];
}

export interface RepostedCommentItem {
  id: string;
  repostKey: string;
  reposterHandle: string;
  reposterName: string;
  repostedAt?: string;
  parentPostId: string;
  parentPostKind: 'pulse' | 'squad' | 'reel';
  parentCommunitySlug?: string;
  parentPostSnippet?: string;
  parentPostAuthorHandle?: string;
  authorName: string;
  handle: string;
  avatarUrl?: string;
  avatarShape?: AvatarShape;
  verified?: boolean;
  isOrg?: boolean;
  isGov?: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  body: string;
  mediaUrl?: string;
  mediaItems?: PostMediaItem[];
  timeAgo: string;
  likes: number;
  reposts: number;
  quotes: number;
  liked?: boolean;
  reposted?: boolean;
  bookmarked?: boolean;
}

export interface BookmarkedCommentItem {
  id: string;
  postId: string;
  postKind: 'pulse' | 'squad' | 'reel';
  postBody: string;
  postAuthorHandle: string;
  authorName: string;
  handle: string;
  avatarUrl?: string;
  avatarShape?: AvatarShape;
  verified?: boolean;
  isOrg?: boolean;
  isGov?: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  body: string;
  likes: number;
  reposts: number;
  quotes: number;
  viewerLiked?: boolean;
  viewerReposted?: boolean;
  timeAgo: string;
}

export interface ReelItem {
  id: string;
  creator: UserProfile;
  caption: string;
  soundTitle: string;
  videoPosterUrl: string;
  videoUrl?: string;
  thumbnailUrl?: string;
  badgeText: string;
  durationSec: number;
  timeAgo?: string;
  createdAt?: string;
  likes: number;
  liked?: boolean;
  bookmarked?: boolean;
  followingCreator?: boolean;
  commentCount?: number;
  comments: ReelComment[];
  reposts: number;
  shares: number;
  friendRepost?: {
    author: string;
    initials: string;
    color: string;
    avatarUrl?: string;
    avatarShape?: AvatarShape;
    note?: string;
  };
  isLivePk?: boolean;
  category: 'for-you' | 'following' | 'live';
  pkOpponent?: {
    name: string;
    campus: string;
    initials: string;
    avatarUrl?: string;
    accentColor: string;
    score: number;
  };
  pkHostScore?: number;
  viewers?: number;
  views?: number;
  avgDwellMs?: number;
  watchCompletions?: number;
  rewatches?: number;
  skips?: number;
  editedAt?: string;
  editCount?: number;
}

export interface ChatReaction {
  emoji: string;
  count: number;
  reacted?: boolean;
}

export interface StoryReplyAttachment {
  storyId: string;
  authorName: string;
  authorHandle: string;
  slideType: 'photo' | 'video' | 'text' | 'post';
  mediaUrl?: string;
  mediaItems?: PostMediaItem[];
  caption?: string;
  textOverlay?: string;
  bgHexStart?: string;
  bgHexEnd?: string;
}

export interface ChatAttachment {
  kind: 'video' | 'location' | 'post' | 'wallet_transfer' | 'sticker';
  thumbnailUrl?: string;
  durationLabel?: string;
  label?: string;
  address?: string;
  lat?: number;
  lng?: number;
  postId?: string;
  postKind?: string;
  authorName?: string;
  authorHandle?: string;
  authorAvatarUrl?: string;
  authorIsSquare?: boolean;
  authorVerified?: boolean;
  authorIsGov?: boolean;
  authorAffiliatedOrg?: string;
  authorAffiliatedOrgAvatarUrl?: string;
  body?: string;
  mediaUrl?: string;
  mediaItems?: PostMediaItem[];
  isVideo?: boolean;
  amountKobo?: number;
  reference?: string;
  note?: string;
  senderHandle?: string;
  senderName?: string;
  recipientHandle?: string;
  recipientName?: string;
}

export interface MessageReader {
  userId: string;
  handle: string;
  displayName: string;
  avatarUrl?: string;
  isSquare?: boolean;
  verified?: boolean;
  isGov?: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  readAt?: string;
}

export function maxPinnedMessagesForTier(tier?: SubscriptionTier | string): number {
  const t = String(tier || 'free').toLowerCase();
  if (t === 'premium') return 8;
  if (t === 'premium_pro' || t === 'gov' || t === 'gov_school' || t.startsWith('org_')) return 12;
  return 5;
}

export function maxPinnedChatsForTier(tier?: SubscriptionTier | string): number {
  const t = String(tier || 'free').toLowerCase();
  if (t === 'premium') return 5;
  if (t === 'premium_pro' || t === 'gov' || t === 'gov_school' || t.startsWith('org_')) return 10;
  return 3;
}

export interface ChatMessage {
  id: string;
  sender: 'me' | 'them' | 'system';
  senderName?: string;
  text: string;
  time: string;
  createdAtIso?: string;
  isVoiceNote?: boolean;
  voiceDuration?: string;
  mediaUrl?: string;
  mediaItems?: PostMediaItem[];
  mediaType?: 'image' | 'video' | 'audio' | 'gif' | 'sticker';
  linkPreview?: LinkPreviewData | null;
  attachment?: ChatAttachment;
  reactions?: string[];
  discordReactions?: ChatReaction[];
  senderId?: string;
  senderAvatarUrl?: string;
  senderIsSquare?: boolean;
  senderVerified?: boolean;
  senderIsOrg?: boolean;
  senderIsGov?: boolean;
  senderAffiliatedOrg?: string;
  senderAffiliatedOrgAvatarUrl?: string;
  replyTo?: {
    author: string;
    text: string;
    messageId?: string;
    authorVerified?: boolean;
    authorIsOrg?: boolean;
    authorIsGov?: boolean;
    authorAffiliatedOrg?: string;
    authorAffiliatedOrgAvatarUrl?: string;
  };
  storyReply?: StoryReplyAttachment;
  edited?: boolean;
  unsent?: boolean;
  status?: 'sent' | 'delivered' | 'seen';
}

export interface DiscordChannel {
  id: string;
  name: string;
  type: 'text' | 'voice' | 'announcement';
  topic: string;
  unread?: number;
  activeCount?: number;
  messages: ChatMessage[];
}

export interface DiscordServer {
  id: string;
  name: string;
  initials: string;
  color: string;
  avatarUrl?: string;
  onlineCount: number;
  memberCount: number;
  verifiedOrg?: boolean;
  channels: DiscordChannel[];
}

export interface CommunityItem {
  slug: string;
  name: string;
  description: string;
  rules: string[];
  campus: string;
  accentColor: string;
  avatarUrl?: string;
  bannerUrl?: string;
  creatorId?: string;
  membersCount: number;
  joined: boolean;
  isAdmin: boolean;
  isPrivate: boolean;
  requirePostFlair?: boolean;
}

export interface CommunityFlair {
  id: string;
  community_slug: string;
  name: string;
  bg_color: string;
  text_color: string;
  emoji?: string | null;
  mod_only: boolean;
  sort_order: number;
  created_at?: string;
}

export interface ProfileReplyAuthor {
  id?: string | null;
  handle: string;
  display_name: string;
  avatar_url?: string | null;
  avatar_shape?: AvatarShape;
  account_tier?: string;
  verified_since?: string | null;
  affiliated_org?: string | null;
  affiliated_org_avatar_url?: string | null;
}

export interface ProfileReplyThread {
  reply_id: string;
  post_id: string;
  parent_comment_id?: string | null;
  hidden_replies_count?: number;
  parent_comment_reply_to_handle?: string | null;
  hidden_reply_authors?: ProfileReplyAuthor[];
  created_at: string;
  body: string;
  media_url?: string | null;
  likes_count: number;
  reposts_count: number;
  bookmarks_count: number;
  quotes_count: number;
  author: ProfileReplyAuthor;
  parent_post: {
    id: string;
    kind: 'pulse' | 'squad' | 'reel';
    community_slug?: string | null;
    title?: string | null;
    body: string;
    flair?: string | null;
    flair_color?: string | null;
    flair_text_color?: string | null;
    media_json?: Array<{ url?: string; thumbnail_url?: string; type?: string }>;
    created_at?: string;
    deleted: boolean;
    deleted_reason?: string | null;
    author?: ProfileReplyAuthor | null;
  };
  parent_comment?: {
    id: string;
    body: string;
    created_at?: string;
    deleted: boolean;
    author?: ProfileReplyAuthor | null;
  } | null;
}

export interface PostAnalyticsData {
  ok: boolean;
  post: {
    id: string;
    kind: 'pulse' | 'squad' | 'reel';
    title?: string | null;
    body: string;
    media_json?: Array<{ url?: string; thumbnail_url?: string; type?: string }>;
    community_slug?: string | null;
    community_icon_url?: string | null;
    flair?: string | null;
    flair_color?: string | null;
    flair_text_color?: string | null;
    sound_title?: string | null;
    campus?: string | null;
    anonymous_mask?: boolean;
    edited_at?: string | null;
    edit_count?: number;
    created_at: string;
    published_at: string;
    author: ProfileReplyAuthor;
  };
  impressions: number;
  views: number;
  engagements: number;
  engagement_rate: number;
  likes: number;
  upvotes: number;
  downvotes: number;
  score: number;
  replies: number;
  reposts: number;
  quotes: number;
  bookmarks: number;
  detail_expands: number;
  profile_visits: number;
  link_clicks: number;
  new_followers: number;
  avg_dwell_sec: number;
  watch_completions: number;
  series: Array<{ label: string; views: number; impressions: number }>;
}

export interface ChatThread {
  id: string;
  type: 'dm' | 'group' | 'world';
  name: string;
  subtitle: string;
  initials: string;
  avatarUrl?: string;
  bannerUrl?: string;
  description?: string;
  rules?: string[];
  inviteCode?: string;
  isPublic?: boolean;
  isAdmin?: boolean;
  creatorId?: string;
  peerUserId?: string;
  peerHandle?: string;
  accentColor: string;
  avatarShape: AvatarShape;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  verified?: boolean;
  unread: number;
  lastTime: string;
  encrypted: boolean;
  online?: boolean;
  memberCount?: number;
  pinned?: boolean;
  lastActivityAtMs?: number;
  pinnedAtMs?: number;
  pinnedMessageIds?: string[];
  isGlobalSquare?: boolean;
  slowModeSeconds?: number;
  isReadOnly?: boolean;
  myRole?: string;
  mutedUntil?: string | null;
  notifyMemberJoins?: boolean;
  messages: ChatMessage[];
}

export interface AudioSpace {
  id: string;
  title: string;
  campus: string;
  hostId?: string;
  hostName: string;
  hostHandle?: string;
  hostInitials: string;
  hostAvatarUrl?: string;
  hostIsSquare?: boolean;
  hostVerified?: boolean;
  hostIsGov?: boolean;
  hostAffiliatedOrg?: string;
  hostAffiliatedOrgAvatarUrl?: string;
  hostColor: string;
  listeners: number;
  peakListeners?: number;
  remindersCount?: number;
  reminded?: boolean;
  recordSpace?: boolean;
  status?: 'scheduled' | 'live' | 'ended';
  scheduledFor?: string;
  startedAt?: string;
  endedAt?: string;
  postId?: string;
  audioUrl?: string;
  durationSec?: number;
  topic: string;
  isLive: boolean;
  speakers: { name: string; role: string; initials: string; avatarUrl?: string; isSquare?: boolean; color: string; speaking?: boolean }[];
}

export interface MarketTraderMessage {
  id: string;
  author: string;
  handle: string;
  initials: string;
  avatarUrl?: string;
  avatarShape?: AvatarShape;
  color: string;
  text: string;
  time: string;
  shares: number;
  pnlPct: number;
}

export interface PostMarketAsset {
  id: string;
  ticker: string;
  postSnippet: string;
  authorName: string;
  authorHandle: string;
  authorInitials: string;
  authorAvatarUrl?: string;
  authorIsSquare?: boolean;
  authorColor: string;
  authorTier: SubscriptionTier;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  campus: string;
  sharesSupply: number;
  heatScore: number;
  ageHours: number;
  spotKz?: number;
  priceFloorKz: number;
  change24hPct: number;
  volumeKz: number;
  volume24hKz?: number;
  trades24h?: number;
  marketCapKz?: number;
  holders: number;
  ownedShares: number;
  avgEntryKz: number;
  sparkline: number[];
  views: number;
  category: 'trending' | 'early' | 'campus';
  mediaUrl?: string;
  mediaItems?: PostMediaItem[];
  thumbnailUrl?: string;
  mediaCount?: number;
  isVideo?: boolean;
  videoDurationLabel?: string;
  postKind?: 'pulse' | 'squad' | 'reel';
  traderChat: MarketTraderMessage[];
}

export interface WalletTransaction {
  id: string;
  title: string;
  subtitle: string;
  amountKz: number;
  category: 'claims' | 'market' | 'royalties';
  timeAgo: string;
  status: 'completed' | 'pending';
}

export interface CampusInfo {
  code: string;
  fullName: string;
  city: string;
  studentsCount: string;
  category?: 'All' | 'Federal' | 'State' | 'Private';
  institutionType?: 'All' | 'University' | 'Polytechnic' | 'College';
  logoUrl?: string;
}

export interface InspirationItem {
  id: string;
  tag: string;
  title: string;
  hook: string;
  sound: string;
  growthLabel: string;
  postsCount: string;
}

export interface AiAgentSwitch {
  key: string;
  label: string;
  description: string;
  enabled: boolean;
}

export interface NotificationPrefs {
  push_enabled: boolean;
  posts: boolean;
  suggested_posts: boolean;
  community_posts: boolean;
  mentions_replies: boolean;
  likes_reposts: boolean;
  new_followers: boolean;
  contact_joined: boolean;
  profile_visits: boolean;
  direct_messages: boolean;
  vibe_calls: boolean;
  live_spaces: boolean;
  campus_highlights: boolean;
  wallet_monetization: boolean;
  account_alerts: boolean;
  draft_reminders: boolean;
}

export const DEFAULT_NOTIFICATION_PREFS: NotificationPrefs = {
  push_enabled: true,
  posts: true,
  suggested_posts: true,
  community_posts: true,
  mentions_replies: true,
  likes_reposts: true,
  new_followers: true,
  contact_joined: true,
  profile_visits: true,
  direct_messages: true,
  vibe_calls: true,
  live_spaces: true,
  campus_highlights: true,
  wallet_monetization: true,
  account_alerts: true,
  draft_reminders: true,
};

export interface NotificationItem {
  id: string;
  type:
    | 'like'
    | 'reply'
    | 'comment'
    | 'comment_reply'
    | 'comment_like'
    | 'mention'
    | 'quote'
    | 'follow'
    | 'contact_joined'
    | 'profile_visit'
    | 'story_like'
    | 'message'
    | 'message_reaction'
    | 'pinned_message'
    | 'community_join'
    | 'group_join'
    | 'tip'
    | 'transfer'
    | 'subscribe'
    | 'market_trade'
    | 'withdrawal'
    | 'kz_reward'
    | 'call'
    | 'missed_call'
    | 'game'
    | 'vibe'
    | 'space'
    | 'live'
    | 'repost'
    | 'post'
    | 'suggested_post'
    | 'suggested'
    | 'community_post'
    | 'campus'
    | 'verification'
    | 'affiliate'
    | 'achievement'
    | 'draft_reminder'
    | 'scheduled_published'
    | 'login_alert'
    | 'system';
  category: 'mention' | 'reply' | 'follow' | 'visit' | 'campus' | 'like' | 'vibe' | 'space' | 'chat' | 'wallet' | 'account' | 'social';
  actorName: string;
  actorHandle: string;
  actorInitials: string;
  actorAvatarUrl?: string;
  actorIsSquare?: boolean;
  actorVerified?: boolean;
  actorIsGov?: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  actorColor: string;
  title: string;
  body: string;
  timeAgo: string;
  read: boolean;
  actorId?: string;
  targetTab?: AppTab | 'wallet' | 'games';
  targetPostId?: string;
  targetCommentId?: string;
  targetConversationId?: string;
  targetCommunitySlug?: string;
  metadata?: Record<string, any>;
  postMediaUrl?: string;
  postMediaCount?: number;
  postMediaIsVideo?: boolean;
  stickerUrl?: string;
  mediaType?: string;
  customEmojiUrl?: string;
}

export interface MonetizationGate {
  key: string;
  label: string;
  current: number;
  target: number;
  met: boolean;
}

export interface PayoutAccount {
  id: string;
  bank_code: string;
  bank_name: string;
  account_number: string;
  account_name: string;
  is_default: boolean;
  verified_at?: string;
}

export interface PayoutRequestItem {
  id: string;
  reference: string;
  amount_kobo: number;
  transfer_fee_kobo: number;
  stamp_duty_kobo: number;
  net_kobo: number;
  status: string;
  failure_reason?: string;
  created_at: string;
}

export interface CashLedgerEntry {
  id: string;
  entry_type: string;
  amount_kobo: number;
  status: string;
  available_at?: string;
  source_ref?: string;
  metadata?: Record<string, any>;
  title: string;
  subtitle?: string;
  created_at: string;
}

export interface VirtualAccount {
  user_id?: string;
  bank_name: string;
  bank_slug?: string;
  account_number: string;
  account_name: string;
  active?: boolean;
}

export interface CreatorSubscriptionPlan {
  creator_id?: string;
  enabled: boolean;
  title: string;
  description: string;
  monthly_price_kobo: number;
  perks: string[];
  subscribers_count?: number;
}

export interface CreatorPublicMonetization {
  ok?: boolean;
  creator_id: string;
  handle: string;
  tips_enabled: boolean;
  subscription_plan: CreatorSubscriptionPlan | null;
  is_subscribed: boolean;
  expires_at?: string | null;
}

export interface MonetizationStatus {
  has_pin?: boolean;
  virtual_account?: VirtualAccount | null;
  subscription_plan?: CreatorSubscriptionPlan | null;
  my_subscriptions?: Array<{
    id: string;
    creator_id: string;
    handle: string;
    display_name: string;
    avatar_url?: string;
    plan_price_kobo: number;
    expires_at: string;
  }>;
  balances: {
    available_kobo: number;
    pending_kobo: number;
    lifetime_earned_kobo: number;
    estimated_cycle_kobo: number;
    current_cycle_pool_kobo: number;
    current_cycle_quality_score: number;
    current_cycle_qualified_views: number;
    current_cycle_verified_views: number;
    tier_multiplier_bps: number;
  };
  enrollment: {
    tips_enabled: boolean;
    rewards_enabled: boolean;
    suspended: boolean;
    tier1_eligible: boolean;
    tier2_eligible: boolean;
  };
  config: {
    tips_min_followers: number;
    tips_min_views_90d: number;
    tips_min_account_days: number;
    tips_min_posts_30d: number;
    tips_platform_fee_bps: number;
    rewards_min_followers: number;
    rewards_min_verified_followers: number;
    rewards_min_views_90d: number;
    rewards_min_account_days: number;
    rewards_min_posts_30d: number;
    rewards_pool_bps: number;
    rewards_per_creator_cap_bps: number;
    min_withdrawal_kobo: number;
    daily_withdrawal_limit_kobo: number;
    hold_days: number;
    wallet_deposits_enabled?: boolean;
    p2p_transfers_enabled?: boolean;
    creator_subscriptions_enabled?: boolean;
    subscription_platform_fee_bps?: number;
    p2p_min_kobo?: number;
    p2p_max_tx_kobo?: number;
    p2p_daily_limit_kobo?: number;
  };
  tier1_gates: MonetizationGate[];
  tier2_gates: MonetizationGate[];
  accounts: PayoutAccount[];
  payout_requests: PayoutRequestItem[];
  ledger: CashLedgerEntry[];
}

export interface NigerianBank {
  code: string;
  name: string;
  slug?: string;
}

export type AchievementDifficulty = 'starter' | 'easy' | 'medium' | 'hard' | 'legendary';

export interface AchievementTier {
  tier: number;
  label: string;
  threshold: number;
  rim: string;
  title: string;
}

export interface AchievementBadgeSummary {
  slug: string;
  name: string;
  difficulty: AchievementDifficulty | string;
  difficultyRank: number;
  emblemKey: string;
  enamelTop: string;
  enamelBottom: string;
  rim: string;
  tierLevel: number;
  isPinned: boolean;
}

export interface ProfileAchievementsSummary {
  totalCatalog: number;
  unlockedCount: number;
  pinned: AchievementBadgeSummary[];
}

export interface AchievementItem {
  slug: string;
  name: string;
  category: string;
  difficulty: AchievementDifficulty | string;
  difficultyRank: number;
  description: string;
  emblemKey: string;
  enamelTop: string;
  enamelBottom: string;
  baseRim: string;
  isStacked: boolean;
  tiers: AchievementTier[];
  rewardKz: number;
  sortOrder: number;
  unlocked: boolean;
  tierLevel: number;
  rim: string;
  progress: number;
  target: number;
  unlockedAt?: string;
  isPinned: boolean;
  earnedMeta?: Record<string, string>;
}

export interface DraftThreadEntry {
  id?: string;
  text: string;
  media_items: PostMediaItem[];
}

export interface PostDraftItem {
  id: string;
  user_id: string;
  kind: 'pulse' | 'squad' | 'reel';
  thread_items_json: DraftThreadEntry[];
  title?: string | null;
  community_slug?: string | null;
  flair?: string | null;
  flair_id?: string | null;
  anonymous_mask: boolean;
  poll_json?: {
    totalVotes?: number;
    endsIn?: string;
    options: Array<{ id?: string; label: string; votes?: number }>;
  } | null;
  reply_policy: 'everyone' | 'following' | 'verified' | 'mentioned';
  location_tag?: string | null;
  quoted_post_id?: string | null;
  quoted_comment_id?: string | null;
  subscriber_only: boolean;
  sound_title?: string | null;
  duration_sec: number;
  is_live_pk: boolean;
  media_json: PostMediaItem[];
  link_preview_json?: import('../utils/linkPreview').LinkPreviewData | null;
  scheduled_for?: string | null;
  reminder_at?: string | null;
  last_reminded_at?: string | null;
  reminder_count: number;
  created_at: string;
  updated_at: string;
}

export interface ScheduledPostItem {
  id: string;
  kind: 'pulse' | 'squad' | 'reel';
  title?: string | null;
  body: string;
  community_slug?: string | null;
  flair?: string | null;
  flair_id?: string | null;
  anonymous_mask: boolean;
  reply_policy?: string | null;
  media_json: PostMediaItem[];
  poll_json?: any;
  link_preview_json?: import('../utils/linkPreview').LinkPreviewData | null;
  sound_title?: string | null;
  scheduled_for: string;
  created_at: string;
  status: 'scheduled';
  thread_items?: DraftThreadEntry[];
}

export interface EditHistoryVersion {
  version_number: number;
  body: string;
  title?: string | null;
  flair?: string | null;
  flair_color?: string | null;
  flair_text_color?: string | null;
  sound_title?: string | null;
  media_json?: PostMediaItem[];
  media_url?: string | null;
  created_at: string;
  is_latest: boolean;
  is_original: boolean;
}

export interface EditHistoryPayload {
  ok: boolean;
  post_id?: string;
  comment_id?: string;
  kind?: 'pulse' | 'squad' | 'reel' | 'comment';
  edit_count: number;
  edited_at?: string | null;
  created_at?: string;
  versions: EditHistoryVersion[];
}

export interface DeviceSessionItem {
  id: string;
  device_key: string;
  platform: 'android' | 'ios' | 'web' | 'desktop' | 'unknown';
  device_name: string;
  os_name: string;
  os_version: string;
  browser_or_app: string;
  app_version: string;
  ip_address?: string | null;
  location_label?: string | null;
  status: 'active' | 'revoked';
  verified_by_user: boolean;
  verified_at?: string | null;
  login_count: number;
  created_at: string;
  last_active_at: string;
  revoked_at?: string | null;
  revoked_reason?: string | null;
  is_current?: boolean;
}
