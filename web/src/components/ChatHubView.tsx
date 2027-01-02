import { useEffect, useRef, useState } from 'react';
import { isWithinEditWindow } from '../utils/editWindow';
import { LinkPreviewCard } from './LinkPreviewCard';
import { GamesHubModal } from './GamesHubModal';
import { GameBoardModal } from './GameBoardModal';
import { KruzCameraModal } from './KruzCameraModal';
import { RichText } from './RichText';
import { RichEmojiInput } from './RichEmojiInput';
import { EmojiShortcodeSuggestions, GifAndEmojiPicker } from './GifAndEmojiPicker';
import { activeEmojiShortcodeQuery, insertEmojiToken, trackEmojiUsageInText } from '../services/customEmojiStore';
import { KRUZ_GAMES, parseGameInviteMarker } from '../games/types';
import { extractFirstUrl, fetchLinkPreviewClient, shouldAutoFetchPreview, stripPreviewUrlFromText, type LinkPreviewData } from '../utils/linkPreview';
import {
  ArrowBendUpLeft,
  ArrowLeft,
  Bell,
  BookmarkSimple,
  CaretDown,
  CaretRight,
  ChatCircleDots,
  Check,
  Checks,
  Clock,
  Coins,
  Copy,
  DotsThree,
  Flag,
  Camera,
  GameController,
  Globe,
  HandPalm,
  Hash,
  Image as ImageIcon,
  LockSimple,
  MagnifyingGlass,
  MapPin,
  Microphone,
  Minus,
  PaperPlaneRight,
  Pause,
  PencilSimpleLine,
  Phone,
  Play,
  Plus,
  Prohibit,
  PushPin,
  ShareFat,
  ShieldCheck,
  Smiley,
  Sparkle,
  SpeakerSimpleHigh,
  SpeakerSlash,
  Trash,
  User,
  VideoCamera,
  X,
} from '@phosphor-icons/react';
import type { AvatarShape, ChatAttachment, ChatMessage, ChatThread, DiscordServer, MessageReader, PostMediaItem, PulsePost, SquadPost, SubscriptionTier } from '../types';
import { maxPinnedChatsForTier, maxPinnedMessagesForTier } from '../types';
import { supabase } from '../services/supabase';
import {
  listGroupMembers,
  listMessageRequests,
  manageSquareMember,
  resolveAvatarShape,
  respondToMessageRequest,
  setGroupMemberRole,
  squareDeleteMessage,
  squarePinMessage,
  triggerDmTypingPush,
  uploadKruzMedia,
  type MessageRequestItem,
} from '../services/kruzApi';
import { SquareManageSheet } from './SquareManageSheet';
import { friendlyError } from '../utils/friendlyError';
import { Avatar } from './Avatar';
import { EntityEditorPage, type EntityEditorResult } from './EntityEditorPage';
import { AffiliateBadge, VerifiedSeal } from './Icons';
import { ChatRowSkeleton, PersonRowSkeleton } from './KruzSkeleton';
import { groupShareUrl, nativeShareUrl } from '../services/shareLinks';
import { StickerInfoModal } from './StickerCreatorModal';

const VOICE_BARS = [32, 60, 88, 52, 74, 96, 44, 68, 82, 38, 64, 48];
const ROLE_COLORS: Record<string, string> = {};

function formatGamePreview(raw?: string): string {
  const txt = (raw || '').trim();
  const inv = parseGameInviteMarker(txt);
  if (!inv) return raw || '';
  if (inv.gameType === 'chess') return 'Challenged you to a 3D Chess match';
  if (inv.gameType === 'checkers') return 'Challenged you to Checkers';
  if (inv.gameType === 'connect4') return 'Challenged you to Connect 4';
  if (inv.gameType === 'tictactoe') return 'Challenged you to Tic-Tac-Toe';
  const gm = KRUZ_GAMES.find((g) => g.id === inv.gameType);
  return gm ? `Challenged you to ${gm.label}` : 'Sent a Campus Game challenge';
}

function chatReplyLabel(m: ChatMessage, fallbackText?: string): string {
  const txt = (fallbackText ?? m.text ?? '').trim();
  if (txt) return formatGamePreview(txt);
  if (m.isVoiceNote || m.mediaType === 'audio') return 'Voice note';
  if (m.mediaType === 'sticker' || m.attachment?.kind === 'sticker') return 'Sticker';
  if (m.mediaType === 'gif') return 'GIF';
  if (m.mediaType === 'video') return 'Video';
  if (m.mediaType === 'image') return 'Photo';
  if (m.attachment?.kind === 'location') return m.attachment.label || 'Location';
  if (m.attachment?.kind === 'post') return 'Shared post';
  return 'Message';
}

function resolveThreadHandle(name: string): string {
  return name.toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_|_$/g, '') || 'kruz_user';
}

const GROUP_SLOW_MODES = [0, 10, 15, 30, 60, 120, 300];
function formatSlowMode(sec = 0): string {
  if (sec <= 0) return 'Off';
  return sec >= 60 && sec % 60 === 0 ? `${sec / 60}m` : `${sec}s`;
}
function isSlowModeExempt(thread?: ChatThread | null): boolean {
  if (!thread) return true;
  if (thread.isAdmin) return true;
  const r = (thread.myRole || '').toLowerCase();
  return r === 'owner' || r === 'admin' || (Boolean(thread.isGlobalSquare) && r === 'mod');
}

const SNOOZE_CYCLE = ['Off', '1 hour', '8 hours', '24 hours'];
const QUICK_REACTIONS = ['❤️', '😂', '🔥', '😮', '😢', '👍'];

interface ChatReplyRef {
  author: string;
  text: string;
  messageId?: string;
  authorVerified?: boolean;
  authorIsOrg?: boolean;
  authorIsGov?: boolean;
  authorAffiliatedOrg?: string;
  authorAffiliatedOrgAvatarUrl?: string;
}

interface ChatSenderBadge {
  verified: boolean;
  isOrg: boolean;
  isGov: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
}

function resolveChatSenderBadge(
  m: ChatMessage | undefined,
  openThread: ChatThread | null | undefined,
  selfBadge: ChatSenderBadge,
): ChatSenderBadge {
  if (!m) return { verified: false, isOrg: false, isGov: false };
  if (m.sender === 'me') {
    return {
      verified: Boolean(m.senderVerified || selfBadge.verified),
      isOrg: Boolean(m.senderIsOrg || selfBadge.isOrg),
      isGov: Boolean(m.senderIsGov || selfBadge.isGov),
      affiliatedOrg: m.senderAffiliatedOrg || selfBadge.affiliatedOrg,
      affiliatedOrgAvatarUrl: m.senderAffiliatedOrgAvatarUrl || selfBadge.affiliatedOrgAvatarUrl,
    };
  }
  const dmFallback = openThread?.type === 'dm' ? openThread : undefined;
  return {
    verified: Boolean(m.senderVerified || dmFallback?.verified),
    isOrg: Boolean(m.senderIsOrg || dmFallback?.avatarShape === 'square'),
    isGov: Boolean(m.senderIsGov),
    affiliatedOrg: m.senderAffiliatedOrg || dmFallback?.affiliatedOrg,
    affiliatedOrgAvatarUrl: m.senderAffiliatedOrgAvatarUrl || dmFallback?.affiliatedOrgAvatarUrl,
  };
}

function buildChatReplyRef(
  author: string,
  text: string,
  m: ChatMessage,
  openThread: ChatThread | null | undefined,
  selfBadge: ChatSenderBadge,
): ChatReplyRef {
  const b = resolveChatSenderBadge(m, openThread, selfBadge);
  return {
    author,
    text,
    messageId: m.id,
    authorVerified: b.verified,
    authorIsOrg: b.isOrg,
    authorIsGov: b.isGov,
    authorAffiliatedOrg: b.affiliatedOrg,
    authorAffiliatedOrgAvatarUrl: b.affiliatedOrgAvatarUrl,
  };
}

function resolveReplyQuoteBadge(
  reply: ChatReplyRef,
  messages: ChatMessage[],
  openThread: ChatThread | null | undefined,
  selfBadge: ChatSenderBadge,
): ChatSenderBadge {
  const matched = reply.messageId ? messages.find((x) => x.id === reply.messageId) : undefined;
  if (matched) {
    const mb = resolveChatSenderBadge(matched, openThread, selfBadge);
    return {
      verified: Boolean(reply.authorVerified || mb.verified),
      isOrg: Boolean(reply.authorIsOrg || mb.isOrg),
      isGov: Boolean(reply.authorIsGov || mb.isGov),
      affiliatedOrg: reply.authorAffiliatedOrg || mb.affiliatedOrg,
      affiliatedOrgAvatarUrl: reply.authorAffiliatedOrgAvatarUrl || mb.affiliatedOrgAvatarUrl,
    };
  }
  if (reply.author.toLowerCase() === 'you') {
    return {
      verified: Boolean(reply.authorVerified || selfBadge.verified),
      isOrg: Boolean(reply.authorIsOrg || selfBadge.isOrg),
      isGov: Boolean(reply.authorIsGov || selfBadge.isGov),
      affiliatedOrg: reply.authorAffiliatedOrg || selfBadge.affiliatedOrg,
      affiliatedOrgAvatarUrl: reply.authorAffiliatedOrgAvatarUrl || selfBadge.affiliatedOrgAvatarUrl,
    };
  }
  const dmFallback = openThread?.type === 'dm' ? openThread : undefined;
  return {
    verified: Boolean(reply.authorVerified || dmFallback?.verified),
    isOrg: Boolean(reply.authorIsOrg || dmFallback?.avatarShape === 'square'),
    isGov: Boolean(reply.authorIsGov),
    affiliatedOrg: reply.authorAffiliatedOrg || dmFallback?.affiliatedOrg,
    affiliatedOrgAvatarUrl: reply.authorAffiliatedOrgAvatarUrl || dmFallback?.affiliatedOrgAvatarUrl,
  };
}

interface ChatHubViewProps {
  threads: ChatThread[];
  servers: DiscordServer[];
  isLoading?: boolean;
  initialThreadId?: string | null;
  currentUserHandle?: string;
  currentUserTier?: SubscriptionTier;
  currentUserVerified?: boolean;
  currentUserIsOrg?: boolean;
  currentUserIsGov?: boolean;
  currentUserAffiliatedOrg?: string;
  currentUserAffiliatedOrgAvatarUrl?: string;
  onSendMessage: (threadId: string, text: string, replyTo?: ChatReplyRef, linkPreview?: LinkPreviewData | null) => void;
  onOpenUrl?: (url: string) => void;
  onSendServerMessage: (serverId: string, channelId: string, text: string, replyTo?: ChatReplyRef) => void;
  onMarkRead: (threadId: string) => void;
  onMarkUnread?: (threadId: string) => void;
  onDeleteThread?: (threadId: string) => void;
  onTogglePinThread?: (threadId: string) => void;
  onToggleJoinAlerts?: (threadId: string, enabled: boolean) => void;
  onSetGroupSlowMode?: (threadId: string, seconds: number) => void;
  onTogglePinMessage?: (threadId: string, msgId: string) => void;
  onOpenStoryReply?: (opts: { storyId?: string; authorHandle?: string; mediaUrl?: string; isVideo?: boolean; authorName?: string; caption?: string }) => void;
  onLoadMessageReaders?: (msgId: string) => Promise<{ totalMembers: number; readers: MessageReader[] }>;
  onToggleReaction?: (threadId: string, msgId: string, emoji: string) => void;
  onEditMessage?: (threadId: string, msgId: string, newText: string) => void;
  onUnsendMessage?: (threadId: string, msgId: string) => void;
  onOpenProfile?: (handle: string, name: string, avatarUrl?: string) => void;
  onCreateGroup?: (res: EntityEditorResult) => void;
  onUpdateGroup?: (groupId: string, res: EntityEditorResult) => void;
  onJoinGroupByCode?: (code: string) => void;
  onJoinPublicGroup?: (grp: ChatThread) => void;
  onLeaveGroup?: (groupId: string) => void;
  onStartDmWithUser?: (userId: string, name: string, handle: string) => void;
  onThreadOpenChange?: (open: boolean) => void;
  feedPosts?: PulsePost[];
  feedSquads?: SquadPost[];
  campus?: string;
  onSendRichMessage?: (
    threadId: string,
    opts: {
      text: string;
      mediaUrl?: string;
      mediaType?: 'image' | 'video' | 'audio' | 'gif' | 'sticker';
      isVoiceNote?: boolean;
      voiceDuration?: string;
      attachment?: ChatAttachment;
    },
  ) => void;
  onOpenMedia?: (items: PostMediaItem[], initialIndex: number, meta: any) => void;
  onOpenSharedPost?: (postId: string, postKind: string) => void;
  onSendMoneyInChat?: (thread: ChatThread) => void;
  onStartConversationCall?: (thread: ChatThread, callType: 'voice' | 'video') => void;
  onLoadOlderMessages?: (threadId: string) => Promise<boolean>;
  onOpenWallet?: () => void;
  onRefreshChats?: () => void;
  onSyncThread?: (threadId: string) => void;
  authUserId?: string | null;
  onToast?: (msg: string) => void;
}

/**
 * Kruz Breathe Chat & Messaging UI — primarily Kruz's warm, rounded, card-based style
 * with subtle Discord touches (hub pill switcher, collapsible #channels, reply quotes, reactions).
 */
export function ChatHubView({
  threads,
  servers,
  isLoading = false,
  initialThreadId = null,
  currentUserHandle = '',
  currentUserTier = 'free',
  currentUserVerified = false,
  currentUserIsOrg = false,
  currentUserIsGov = false,
  currentUserAffiliatedOrg,
  currentUserAffiliatedOrgAvatarUrl,
  onSendMessage,
  onOpenUrl,
  onSendServerMessage,
  onMarkRead,
  onMarkUnread,
  onDeleteThread,
  onTogglePinThread,
  onToggleJoinAlerts,
  onSetGroupSlowMode,
  onTogglePinMessage,
  onOpenStoryReply,
  onLoadMessageReaders,
  onToggleReaction,
  onEditMessage,
  onUnsendMessage,
  onOpenProfile,
  onCreateGroup,
  onUpdateGroup,
  onJoinGroupByCode,
  onJoinPublicGroup,
  onLeaveGroup,
  onStartDmWithUser,
  onThreadOpenChange,
  feedPosts = [],
  feedSquads = [],
  campus = 'ALL',
  onSendRichMessage,
  onOpenMedia,
  onOpenSharedPost,
  onSendMoneyInChat,
  onStartConversationCall,
  onLoadOlderMessages,
  onOpenWallet,
  onRefreshChats,
  onSyncThread,
  authUserId = null,
  onToast,
}: ChatHubViewProps) {
  const [loadingOlder, setLoadingOlder] = useState(false);
  const [showSquareManage, setShowSquareManage] = useState(false);
  const [slowModeLeft, setSlowModeLeft] = useState(0);
  const [nowTick, setNowTick] = useState(() => Date.now());
  useEffect(() => {
    if (slowModeLeft <= 0) return;
    const id = window.setInterval(() => {
      setSlowModeLeft((s) => (s > 1 ? s - 1 : 0));
    }, 1000);
    return () => window.clearInterval(id);
  }, [slowModeLeft]);
  useEffect(() => {
    const id = window.setInterval(() => setNowTick(Date.now()), 15_000);
    return () => window.clearInterval(id);
  }, []);
  const [noMoreOlderMap, setNoMoreOlderMap] = useState<Record<string, boolean>>({});
  const stagedPreviewUrlRef = useRef<string | null>(null);
  useEffect(() => {
    return () => {
      if (stagedPreviewUrlRef.current) {
        URL.revokeObjectURL(stagedPreviewUrlRef.current);
        stagedPreviewUrlRef.current = null;
      }
    };
  }, []);
  const [selectedServerId, setSelectedServerId] = useState<string>('dm');
  const [openThreadId, setOpenThreadId] = useState<string | null>(initialThreadId);
  useEffect(() => {
    setSlowModeLeft(0);
  }, [openThreadId]);
  useEffect(() => {
    if (initialThreadId) setOpenThreadId(initialThreadId);
  }, [initialThreadId]);
  const [openChannelId, setOpenChannelId] = useState<string | null>(null);
  const [showRoomInfo, setShowRoomInfo] = useState(false);
  const [mutedIds, setMutedIds] = useState<Record<string, boolean>>({});
  const [pinnedIds, setPinnedIds] = useState<Record<string, boolean>>({});
  const [blockedIds, setBlockedIds] = useState<Record<string, boolean>>({});
  const [snoozeMap, setSnoozeMap] = useState<Record<string, string>>({});
  const [infoSearchOpen, setInfoSearchOpen] = useState(false);
  const [infoSearchQuery, setInfoSearchQuery] = useState('');
  const [query, setQuery] = useState('');
  const [dmFilter, setDmFilter] = useState<'All' | 'Unread' | 'Groups' | 'Requests'>('All');
  const [pendingRequests, setPendingRequests] = useState<MessageRequestItem[]>([]);
  const [requestsLoaded, setRequestsLoaded] = useState(false);
  const [requestBusyId, setRequestBusyId] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    listMessageRequests().then(({ requests }) => {
      if (!active) return;
      setPendingRequests(requests);
      setRequestsLoaded(true);
    });
    return () => { active = false; };
  }, [dmFilter]);
  const [draft, setDraft] = useState('');
  const [draftLinkPreview, setDraftLinkPreview] = useState<LinkPreviewData | null>(null);
  const [draftFetchingPreview, setDraftFetchingPreview] = useState(false);
  const [draftDismissedUrls, setDraftDismissedUrls] = useState<Set<string>>(() => new Set());
  useEffect(() => {
    const detected = extractFirstUrl(draft);
    if (!detected || !shouldAutoFetchPreview(detected) || draftDismissedUrls.has(detected)) {
      if (!detected) setDraftLinkPreview(null);
      return;
    }
    if (draftLinkPreview?.url === detected) return;
    const ctrl = new AbortController();
    const timer = window.setTimeout(() => {
      setDraftFetchingPreview(true);
      void fetchLinkPreviewClient(detected, ctrl.signal)
        .then((res) => { if (res) setDraftLinkPreview(res); })
        .finally(() => setDraftFetchingPreview(false));
    }, 450);
    return () => {
      window.clearTimeout(timer);
      ctrl.abort();
    };
  }, [draft, draftDismissedUrls, draftLinkPreview?.url]);
  const [replyTarget, setReplyTarget] = useState<ChatReplyRef | null>(null);
  const selfBadge: ChatSenderBadge = {
    verified: Boolean(currentUserVerified || (currentUserTier && currentUserTier !== 'free')),
    isOrg: Boolean(currentUserIsOrg || currentUserTier?.startsWith('org_')),
    isGov: Boolean(currentUserIsGov || currentUserTier === 'gov_school'),
    affiliatedOrg: currentUserAffiliatedOrg,
    affiliatedOrgAvatarUrl: currentUserAffiliatedOrgAvatarUrl,
  };
  const [highlightedMsgId, setHighlightedMsgId] = useState<string | null>(null);
  const [activePinnedIdx, setActivePinnedIdx] = useState(0);
  const [showPinnedSheet, setShowPinnedSheet] = useState(false);
  const [seenByMsg, setSeenByMsg] = useState<ChatMessage | null>(null);
  const [seenByReaders, setSeenByReaders] = useState<MessageReader[]>([]);
  const [seenByTotal, setSeenByTotal] = useState(0);
  const [seenByLoading, setSeenByLoading] = useState(false);
  const [inboxActionThread, setInboxActionThread] = useState<ChatThread | null>(null);
  const msgRefs = useRef<Map<string, HTMLDivElement>>(new Map());
  const [playingVoiceId, setPlayingVoiceId] = useState<string | null>(null);
  const [voicePausedId, setVoicePausedId] = useState<string | null>(null);
  const [voiceProgress, setVoiceProgress] = useState(0);
  const [voiceElapsedSec, setVoiceElapsedSec] = useState(0);
  const [voiceSpeed, setVoiceSpeed] = useState<1 | 1.5 | 2>(1);
  const [gifEmojiTab, setGifEmojiTab] = useState<'gif' | 'sticker' | 'custom' | 'emoji' | null>(null);
  const [inspectedStickerMsg, setInspectedStickerMsg] = useState<ChatMessage | null>(null);
  const [isRecordingVoice, setIsRecordingVoice] = useState(false);
  const [recSecs, setRecSecs] = useState(0);
  const [uploadingMedia, setUploadingMedia] = useState(false);
  const [stagedMedia, setStagedMedia] = useState<{ file: File; previewUrl: string; kind: 'image' | 'video' } | null>(null);
  const [showLocationModal, setShowLocationModal] = useState(false);
  const [locLabel, setLocLabel] = useState('');
  const [locAddress, setLocAddress] = useState('');
  const [locCoords, setLocCoords] = useState<{ lat: number; lng: number } | null>(null);
  const [showPostModal, setShowPostModal] = useState(false);
  const [postQuery, setPostQuery] = useState('');
  const photoInputRef = useRef<HTMLInputElement | null>(null);
  const videoInputRef = useRef<HTMLInputElement | null>(null);
  const audioPlayerRef = useRef<HTMLAudioElement | null>(null);
  const playingVoiceUrlRef = useRef<string>('');
  const mediaRecorderRef = useRef<MediaRecorder | null>(null);
  const recChunksRef = useRef<Blob[]>([]);
  const recStartedRef = useRef<number>(0);

  const parseVoiceDurationSec = (label?: string): number => {
    const raw = (label || '').trim();
    if (!raw) return 0;
    const parts = raw.split(':').map((x) => Number(x));
    if (parts.some((n) => !Number.isFinite(n) || n < 0)) return 0;
    if (parts.length === 2) return parts[0] * 60 + parts[1];
    if (parts.length === 3) return parts[0] * 3600 + parts[1] * 60 + parts[2];
    return 0;
  };
  const threadLongPressTimerRef = useRef<number | null>(null);
  const threadLongPressFiredRef = useRef(false);

  useEffect(() => () => {
    if (threadLongPressTimerRef.current !== null) {
      window.clearTimeout(threadLongPressTimerRef.current);
      threadLongPressTimerRef.current = null;
    }
  }, []);

  useEffect(() => {
    const onPauseBg = () => {
      try {
        audioPlayerRef.current?.pause();
      } catch {
        // ignore
      }
    };
    window.addEventListener('kruz:pause-background-media', onPauseBg);
    return () => window.removeEventListener('kruz:pause-background-media', onPauseBg);
  }, []);

  useEffect(() => {
    if (!isRecordingVoice) {
      setRecSecs(0);
      return;
    }
    const id = window.setInterval(() => setRecSecs((s) => s + 1), 1000);
    return () => window.clearInterval(id);
  }, [isRecordingVoice]);

  const startVoiceRecording = async () => {
    if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
      onToast?.('Voice recording not supported here');
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      recChunksRef.current = [];
      const mr = new MediaRecorder(stream);
      mr.ondataavailable = (ev) => { if (ev.data.size > 0) recChunksRef.current.push(ev.data); };
      mr.onstop = () => { stream.getTracks().forEach((t) => t.stop()); };
      mr.start();
      mediaRecorderRef.current = mr;
      recStartedRef.current = Date.now();
      setIsRecordingVoice(true);
    } catch {
      onToast?.('Allow microphone access to record');
    }
  };

  const finishVoiceRecording = async (cancel: boolean) => {
    const mr = mediaRecorderRef.current;
    mediaRecorderRef.current = null;
    setIsRecordingVoice(false);
    if (!mr) return;
    const elapsed = Math.max(1, Math.round((Date.now() - recStartedRef.current) / 1000));
    const durLabel = `${Math.floor(elapsed / 60)}:${String(elapsed % 60).padStart(2, '0')}`;
    await new Promise<void>((resolve) => {
      const prev = mr.onstop;
      mr.onstop = (ev) => { prev?.call(mr, ev); resolve(); };
      try { mr.stop(); } catch { resolve(); }
    });
    if (cancel || !openThread || !onSendRichMessage) return;
    const cleanMime = (mr.mimeType || 'audio/webm').split(';')[0].trim() || 'audio/webm';
    const blob = new Blob(recChunksRef.current, { type: cleanMime });
    if (blob.size < 200) return;
    const ext = cleanMime.includes('mp4') || cleanMime.includes('m4a') || cleanMime.includes('aac')
      ? 'm4a'
      : cleanMime.includes('ogg')
        ? 'ogg'
        : cleanMime.includes('wav')
          ? 'wav'
          : 'webm';
    const file = new File([blob], `vn.${ext}`, { type: cleanMime });
    if (!myAuthUid) {
      onToast?.('Sign in to send voice notes');
      return;
    }
    setUploadingMedia(true);
    const url = await uploadKruzMedia(myAuthUid, file, 'voice-notes');
    setUploadingMedia(false);
    if (!url) {
      onToast?.('Could not upload voice note. Please try again.');
      return;
    }
    onSendRichMessage(openThread.id, { text: '', mediaUrl: url, mediaType: 'audio', isVoiceNote: true, voiceDuration: durLabel });
  };

  const handleChatFilePick = (file: File | undefined, kind: 'image' | 'video') => {
    if (!file || !openThread || !onSendRichMessage) return;
    if (stagedPreviewUrlRef.current) URL.revokeObjectURL(stagedPreviewUrlRef.current);
    const previewUrl = URL.createObjectURL(file);
    stagedPreviewUrlRef.current = previewUrl;
    setStagedMedia({ file, previewUrl, kind });
    setShowAttach(false);
  };

  const sendStagedMedia = async () => {
    if (!stagedMedia || !openThread || !onSendRichMessage) return;
    const pending = stagedMedia;
    const cap = draft.trim();
    if (!myAuthUid) {
      onToast?.('Sign in to send media');
      return;
    }
    setUploadingMedia(true);
    const url = await uploadKruzMedia(myAuthUid, pending.file, 'chat');
    setUploadingMedia(false);
    if (!url) {
      onToast?.('Could not upload media. Please try again.');
      return;
    }
    setStagedMedia(null);
    setDraft('');
    setReplyTarget(null);
    onSendRichMessage(openThread.id, {
      text: cap,
      mediaUrl: url,
      mediaType: pending.kind,
      attachment: pending.kind === 'video' ? { kind: 'video' } : undefined,
    });
  };
  const [reactedMap, setReactedMap] = useState<Record<string, boolean>>({});
  const [showTextCh, setShowTextCh] = useState(true);
  const [showVoiceCh, setShowVoiceCh] = useState(true);
  const [showAttach, setShowAttach] = useState(false);
  const [showEmoji, setShowEmoji] = useState(false);
  const [showScrollDown, setShowScrollDown] = useState(false);
  const [actionMsgId, setActionMsgId] = useState<string | null>(null);
  const [editingMsg, setEditingMsg] = useState<{ id: string; text: string } | null>(null);
  useEffect(() => {
    if (!editingMsg || !openThreadId) return;
    const activeThread = threads.find((x) => x.id === openThreadId);
    if (!activeThread) return;
    const msg = activeThread.messages.find((m) => m.id === editingMsg.id);
    if (msg && !isWithinEditWindow(msg.createdAtIso, nowTick)) {
      setEditingMsg(null);
      setDraft('');
    }
  }, [editingMsg, nowTick, openThreadId, threads]);
  const [showGamesHub, setShowGamesHub] = useState(false);
  const [activeGameSessionId, setActiveGameSessionId] = useState<string | null>(null);
  const [showArCamera, setShowArCamera] = useState(false);
  const [showNewSheet, setShowNewSheet] = useState(false);
  const [showCreateGroup, setShowCreateGroup] = useState(false);
  const [editingGroup, setEditingGroup] = useState<ChatThread | null>(null);
  const [showJoinSheet, setShowJoinSheet] = useState(false);
  const [inviteCodeDraft, setInviteCodeDraft] = useState('');
  const [discoverQuery, setDiscoverQuery] = useState('');
  const [discoverGroups, setDiscoverGroups] = useState<ChatThread[]>([]);
  const [dmSearchQuery, setDmSearchQuery] = useState('');
  const [dmUsers, setDmUsers] = useState<{ id: string; name: string; handle: string; avatarUrl?: string; avatarShape: AvatarShape }[]>([]);
  const [dragState, setDragState] = useState<{ id: string; startX: number; startY: number; dx: number; locked: boolean } | null>(null);
  const [groupMembers, setGroupMembers] = useState<Awaited<ReturnType<typeof listGroupMembers>>>([]);
  const [loadingGroupMembers, setLoadingGroupMembers] = useState(false);
  const [myAuthUid, setMyAuthUid] = useState<string | null>(null);

  useEffect(() => {
    supabase.auth.getUser().then(({ data }) => {
      if (data?.user?.id) setMyAuthUid(data.user.id);
    }).catch(() => {});
  }, []);

  useEffect(() => {
    const t = threads.find((x) => x.id === openThreadId) || null;
    if (!showRoomInfo || !t || t.type !== 'group') return;
    let active = true;
    setLoadingGroupMembers(true);
    listGroupMembers(t.id, 60)
      .then((rows) => {
        if (!active) return;
        setGroupMembers(rows);
        setLoadingGroupMembers(false);
      })
      .catch(() => {
        if (!active) return;
        setGroupMembers([]);
        setLoadingGroupMembers(false);
      });
    return () => { active = false; };
  }, [showRoomInfo, openThreadId, threads]);

  useEffect(() => {
    if (!showJoinSheet) return;
    supabase
      .from('conversations')
      .select('id,title,description,rules,avatar_url,banner_url,accent_color,invite_code,is_public,members_count')
      .eq('kind', 'group')
      .eq('is_public', true)
      .order('members_count', { ascending: false })
      .limit(30)
      .then(({ data }) => {
        const q = discoverQuery.trim().toLowerCase();
        const mapped: ChatThread[] = (data || [])
          .filter((g: any) => !q || `${g.title} ${g.description} ${g.invite_code}`.toLowerCase().includes(q))
          .map((g: any) => ({
            id: g.id,
            type: 'group',
            name: g.title || 'Group',
            subtitle: g.description || 'Public group',
            initials: (g.title || 'GC').slice(0, 2).toUpperCase(),
            accentColor: g.accent_color || '#FF4F04',
            avatarUrl: g.avatar_url || undefined,
            bannerUrl: g.banner_url || undefined,
            description: g.description || '',
            rules: Array.isArray(g.rules) ? g.rules : [],
            inviteCode: g.invite_code || undefined,
            isPublic: Boolean(g.is_public),
            memberCount: Number(g.members_count || 1),
            avatarShape: 'square',
            unread: 0,
            lastTime: '',
            encrypted: false,
            messages: [],
          }));
        setDiscoverGroups(mapped);
      });
  }, [showJoinSheet, discoverQuery]);

  useEffect(() => {
    if (!showNewSheet) return;
    const q = dmSearchQuery.trim().toLowerCase().replace(/^@/, '');
    const queryBuilder = supabase.from('profiles').select('id,handle,display_name,avatar_url,avatar_shape,account_tier').limit(10);
    (q ? queryBuilder.or(`handle.ilike.%${q}%,display_name.ilike.%${q}%`) : queryBuilder).then(({ data }) => {
      setDmUsers((data || []).map((u: any) => ({
        id: u.id,
        name: u.display_name || u.handle,
        handle: u.handle,
        avatarUrl: u.avatar_url || undefined,
        avatarShape: resolveAvatarShape(u.account_tier, u.avatar_shape),
      })));
    });
  }, [showNewSheet, dmSearchQuery]);
  const longPressTimerRef = useRef<number | null>(null);
  const longPressFiredRef = useRef(false);
  const scrollRef = useRef<HTMLDivElement>(null);

  const clearLongPress = () => {
    if (longPressTimerRef.current !== null) {
      window.clearTimeout(longPressTimerRef.current);
      longPressTimerRef.current = null;
    }
  };

  useEffect(() => () => clearLongPress(), []);

  const openThread = threads.find((t) => t.id === openThreadId) || null;
  const activeServer = servers.find((s) => s.id === selectedServerId) || null;
  const openChannel = activeServer?.channels.find((c) => c.id === openChannelId) || null;
  const activeMessages: ChatMessage[] = openThread ? openThread.messages : openChannel ? openChannel.messages : [];
  const activeRoomKey = openThread?.id || openChannel?.id || '';

  useEffect(() => {
    onThreadOpenChange?.(openThreadId !== null || openChannelId !== null);
  }, [openThreadId, openChannelId, onThreadOpenChange]);

  useEffect(() => {
    const el = scrollRef.current;
    if (!el || !activeRoomKey) return;
    el.scrollTop = el.scrollHeight;
    setShowScrollDown(false);
  }, [activeRoomKey]);

  useEffect(() => {
    const el = scrollRef.current;
    if (!el || !activeRoomKey || activeMessages.length === 0) return;
    el.scrollTo({ top: el.scrollHeight, behavior: 'smooth' });
  }, [activeMessages.length, activeRoomKey]);

  useEffect(() => {
    if (!openThreadId) return;
    const t = threads.find((x) => x.id === openThreadId);
    const hasUnseen = activeMessages.some((m) => m.sender === 'them' && !m.unsent && m.status !== 'seen');
    if (hasUnseen || (t?.unread || 0) > 0) {
      onMarkRead(openThreadId);
    }
  }, [openThreadId, activeMessages.length, openThread?.unread]);

  useEffect(() => {
    if (!openThreadId || !onSyncThread) return;
    const id = window.setInterval(() => {
      if (document.visibilityState === 'visible') {
        onSyncThread(openThreadId);
      }
    }, 5000);
    return () => window.clearInterval(id);
  }, [openThreadId, onSyncThread]);

  // ─── WHATSAPP-STYLE TYPING INDICATOR + SNAPCHAT DM-ONLY TYPING PUSH ─────────
  type TypingPeer = { userId: string; name: string; handle: string; avatarUrl?: string; expiresAt: number };
  const [typingPeers, setTypingPeers] = useState<TypingPeer[]>([]);
  const typingChannelRef = useRef<any>(null);
  const lastTypingEmitRef = useRef<number>(0);
  const typingIdleTimerRef = useRef<number | null>(null);
  const isLocallyTypingRef = useRef<boolean>(false);
  const lastDmPushAtRef = useRef<Record<string, number>>({});

  useEffect(() => {
    setTypingPeers([]);
    isLocallyTypingRef.current = false;
    lastTypingEmitRef.current = 0;
    if (typingIdleTimerRef.current !== null) {
      window.clearTimeout(typingIdleTimerRef.current);
      typingIdleTimerRef.current = null;
    }
    if (!openThreadId || !authUserId) {
      typingChannelRef.current = null;
      return;
    }
    const ch = supabase
      .channel(`kruz-typing-${openThreadId}`, {
        config: { broadcast: { self: false } },
      })
      .on('broadcast', { event: 'typing' }, ({ payload }: { payload: any }) => {
        const uid = String(payload?.user_id || '').trim();
        if (!uid || uid === authUserId) return;
        const isTyping = Boolean(payload?.is_typing);
        setTypingPeers((prev) => {
          const rest = prev.filter((p) => p.userId !== uid);
          if (!isTyping) return rest;
          return [
            ...rest,
            {
              userId: uid,
              name: String(payload?.name || payload?.handle || 'Someone').trim(),
              handle: String(payload?.handle || '').replace(/^@+/, ''),
              avatarUrl: payload?.avatar_url ? String(payload.avatar_url) : undefined,
              expiresAt: Date.now() + 5500,
            },
          ];
        });
      })
      .subscribe();
    typingChannelRef.current = ch;

    const sweep = window.setInterval(() => {
      const now = Date.now();
      setTypingPeers((prev) => {
        const next = prev.filter((p) => p.expiresAt > now);
        return next.length === prev.length ? prev : next;
      });
    }, 1000);

    return () => {
      window.clearInterval(sweep);
      if (typingIdleTimerRef.current !== null) {
        window.clearTimeout(typingIdleTimerRef.current);
        typingIdleTimerRef.current = null;
      }
      if (isLocallyTypingRef.current) {
        try {
          ch.send({
            type: 'broadcast',
            event: 'typing',
            payload: { conversation_id: openThreadId, user_id: authUserId, is_typing: false, ts: Date.now() },
          });
        } catch { /* ignore */ }
      }
      try { void supabase.removeChannel(ch); } catch { /* ignore */ }
      if (typingChannelRef.current === ch) typingChannelRef.current = null;
    };
  }, [openThreadId, authUserId]);

  // Clear typing indicator immediately when a new incoming message arrives
  useEffect(() => {
    if (!openThread || openThread.messages.length === 0) return;
    const last = openThread.messages[openThread.messages.length - 1];
    if (last.sender === 'them') {
      const senderKey = String(last.senderName || '').trim().toLowerCase();
      setTypingPeers((prev) => (senderKey ? prev.filter((p) => p.name.toLowerCase() !== senderKey && p.handle.toLowerCase() !== senderKey) : []));
      const el = scrollRef.current;
      if (el) el.scrollTo({ top: el.scrollHeight, behavior: 'smooth' });
    }
  }, [openThread?.messages.length]);

  useEffect(() => {
    if (typingPeers.length === 0) return;
    const el = scrollRef.current;
    if (el && el.scrollHeight - el.scrollTop - el.clientHeight < 180) {
      el.scrollTo({ top: el.scrollHeight, behavior: 'smooth' });
    }
  }, [typingPeers.length]);

  const sendTypingStop = () => {
    if (typingIdleTimerRef.current !== null) {
      window.clearTimeout(typingIdleTimerRef.current);
      typingIdleTimerRef.current = null;
    }
    if (!isLocallyTypingRef.current) return;
    isLocallyTypingRef.current = false;
    lastTypingEmitRef.current = 0;
    const ch = typingChannelRef.current;
    if (ch && openThreadId && authUserId) {
      try {
        void ch.send({
          type: 'broadcast',
          event: 'typing',
          payload: { conversation_id: openThreadId, user_id: authUserId, is_typing: false, ts: Date.now() },
        });
      } catch { /* ignore */ }
    }
  };

  const notifyTypingActivity = (nextText: string) => {
    if (!openThread || !authUserId) return;
    if (!nextText.trim()) {
      sendTypingStop();
      return;
    }
    const now = Date.now();
    const wasIdle = !isLocallyTypingRef.current;
    isLocallyTypingRef.current = true;
    const ch = typingChannelRef.current;
    if (ch && (wasIdle || now - lastTypingEmitRef.current >= 2800)) {
      lastTypingEmitRef.current = now;
      try {
        void ch.send({
          type: 'broadcast',
          event: 'typing',
          payload: {
            conversation_id: openThread.id,
            user_id: authUserId,
            name: currentUserHandle || 'You',
            handle: currentUserHandle || '',
            avatar_url: '',
            is_typing: true,
            ts: now,
          },
        });
      } catch { /* ignore */ }
    }
    // Snapchat-style push-only typing notification: STRICTLY 1:1 DMs only (never groups/global square)
    if (openThread.type !== 'group' && !openThread.isGlobalSquare) {
      const lastPush = lastDmPushAtRef.current[openThread.id] || 0;
      if (now - lastPush >= 20_000) {
        lastDmPushAtRef.current[openThread.id] = now;
        void triggerDmTypingPush(openThread.id);
      }
    }
    if (typingIdleTimerRef.current !== null) window.clearTimeout(typingIdleTimerRef.current);
    typingIdleTimerRef.current = window.setTimeout(() => {
      sendTypingStop();
    }, 3500);
  };

  useEffect(() => {
    if (!highlightedMsgId) return;
    const t = window.setTimeout(() => setHighlightedMsgId(null), 1450);
    return () => window.clearTimeout(t);
  }, [highlightedMsgId]);

  useEffect(() => {
    if (!seenByMsg || !onLoadMessageReaders) return;
    let alive = true;
    setSeenByLoading(true);
    setSeenByReaders([]);
    onLoadMessageReaders(seenByMsg.id)
      .then((res) => {
        if (!alive) return;
        setSeenByTotal(res.totalMembers);
        setSeenByReaders(res.readers);
      })
      .catch(() => {})
      .finally(() => { if (alive) setSeenByLoading(false); });
    return () => { alive = false; };
  }, [seenByMsg?.id]);

  const jumpToMessage = (targetId?: string, fallbackText?: string) => {
    let resolvedId = targetId;
    if (!resolvedId && fallbackText) {
      const hit = [...activeMessages].reverse().find((x) => !x.unsent && (x.text === fallbackText || chatReplyLabel(x) === fallbackText));
      resolvedId = hit?.id;
    }
    if (!resolvedId) {
      onToast?.('Original message not found in this view');
      return;
    }
    const el = msgRefs.current.get(resolvedId);
    if (el) {
      el.scrollIntoView({ behavior: 'smooth', block: 'center' });
      setHighlightedMsgId(resolvedId);
    } else {
      onToast?.('Original message not found in this view');
    }
  };

  const setRoomOpen = (dmId: string | null, chId: string | null) => {
    setOpenThreadId(dmId);
    setOpenChannelId(chId);
    setShowRoomInfo(false);
    setInfoSearchOpen(false);
    setInfoSearchQuery('');
    setReplyTarget(null);
    setShowAttach(false);
    setShowEmoji(false);
    onThreadOpenChange?.(dmId !== null || chId !== null);
  };

  if (showCreateGroup || editingGroup) {
    const editing = editingGroup;
    return (
      <EntityEditorPage
        modeTitle={editing ? 'Edit group' : 'New group chat'}
        ctaLabel={editing ? 'Save' : 'Create'}
        isCommunity={false}
        isEdit={Boolean(editing)}
        initialName={editing?.name}
        initialDescription={editing?.description}
        initialRules={editing?.rules}
        initialAvatarUrl={editing?.avatarUrl}
        initialBannerUrl={editing?.bannerUrl}
        initialToggleValue={editing?.isPublic ?? true}
        toggleLabel="Public group"
        toggleSubtitle="Anyone can discover and join from Join"
        onCancel={() => { setShowCreateGroup(false); setEditingGroup(null); }}
        onSubmit={(res) => {
          if (editing) {
            onUpdateGroup?.(editing.id, res);
            setEditingGroup(null);
          } else {
            onCreateGroup?.(res);
            setShowCreateGroup(false);
          }
        }}
      />
    );
  }

  const handleSend = () => {
    const txt = draft.trim();
    if (!txt) return;
    if (openThread && editingMsg) {
      onEditMessage?.(openThread.id, editingMsg.id, txt);
      setEditingMsg(null);
      setDraft('');
      return;
    }
    if (openThread) {
      if (openThread.isGlobalSquare) {
        const isSquareStaff = isSlowModeExempt(openThread);
        if (!isSquareStaff) {
          if (openThread.isReadOnly) {
            onToast?.('The Square is currently read-only.');
            return;
          }
          if (openThread.mutedUntil && new Date(openThread.mutedUntil).getTime() > Date.now()) {
            onToast?.('You are currently timed out in The Square.');
            return;
          }
        }
      }
      if (openThread.type === 'group' && !isSlowModeExempt(openThread)) {
        if (slowModeLeft > 0) {
          onToast?.(`Slow mode active. Wait ${slowModeLeft}s.`);
          return;
        }
        if ((openThread.slowModeSeconds || 0) > 0) {
          setSlowModeLeft(openThread.slowModeSeconds || 0);
        }
      }
      onSendMessage(openThread.id, txt, replyTarget || undefined, draftLinkPreview);
    } else if (activeServer && openChannel) {
      onSendServerMessage(activeServer.id, openChannel.id, txt, replyTarget || undefined);
    }
    sendTypingStop();
    setDraft('');
    setDraftLinkPreview(null);
    setDraftDismissedUrls(new Set());
    setReplyTarget(null);
  };

  // ─── X-STYLE CONVERSATION / CHANNEL INFO PAGE ──────────────────────────────
  const renderDetailPane = () => {
  if (showRoomInfo && (openThread || (activeServer && openChannel))) {
    const roomKey = openThread ? openThread.id : openChannel!.id;
    const roomTitle = openThread ? openThread.name : `#${openChannel!.name}`;
    const roomHandle = openThread
      ? (openThread.peerHandle || (openThread.type === 'group' ? resolveThreadHandle(openThread.name) : ''))
      : openChannel!.name.toLowerCase();
    const isMuted = Boolean(mutedIds[roomKey]);
    const isPinned = openThread ? Boolean(openThread.pinned) : Boolean(pinnedIds[roomKey]);
    const pinnedChatsCount = threads.filter((t) => t.pinned).length;
    const maxPinnedChats = maxPinnedChatsForTier(currentUserTier);
    const isBlocked = Boolean(blockedIds[roomKey]);
    const snoozeVal = snoozeMap[roomKey] || 'Off';
    const voiceCount = activeMessages.filter((m) => m.isVoiceNote).length;
    const q = infoSearchQuery.trim().toLowerCase();
    const hits = q ? activeMessages.filter((m) => m.sender !== 'system' && m.text.toLowerCase().includes(q)) : [];

    return (
      <div className="kchat-room">
        <div className="kchat-room-header" style={{ justifyContent: 'flex-start', gap: 12 }}>
          <button type="button" className="kchat-icon-btn" onClick={() => { setShowRoomInfo(false); setInfoSearchOpen(false); setInfoSearchQuery(''); }} aria-label="Back">
            <ArrowLeft size={17} weight="bold" />
          </button>
          <strong style={{ fontSize: 18, fontWeight: 800, letterSpacing: '-0.025em' }}>
            {openThread ? 'Conversation info' : 'Channel info'}
          </strong>
        </div>

        <div className="kchat-scroll-body" style={{ gap: 14, paddingTop: 8, paddingBottom: 28 }}>
          <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 6, padding: '6px 0' }}>
            {openThread ? (
              <Avatar initials={openThread.initials} color={openThread.accentColor} src={openThread.avatarUrl} shape={openThread.avatarShape} size={76} />
            ) : (
              <span className="kchat-intro-hash" style={{ width: 76, height: 76, borderRadius: 24 }}>
                <Hash size={34} weight="bold" color="var(--brand)" />
              </span>
            )}
            <div style={{ display: 'flex', alignItems: 'center', gap: 5, marginTop: 4 }}>
              <strong style={{ fontSize: 20, fontWeight: 800, letterSpacing: '-0.025em' }}>{roomTitle}</strong>
              {openThread?.verified && <VerifiedSeal size={15} variant={openThread.avatarShape === 'square' ? 'org' : 'premium'} />}
              {openThread?.affiliatedOrg && <AffiliateBadge orgName={openThread.affiliatedOrg} avatarUrl={openThread.affiliatedOrgAvatarUrl} size={15} />}
            </div>
            <span style={{ fontSize: 13.5, color: 'var(--ink-muted)' }}>
              {openThread?.type === 'group'
                ? `${openThread.memberCount || 1} ${(openThread.memberCount || 1) === 1 ? 'member' : 'members'} · ${openThread.isPublic ? 'Public group' : 'Invite only'}`
                : openThread
                  ? (roomHandle ? `@${roomHandle}` : 'Direct message')
                  : `${activeServer!.name} · ${activeServer!.memberCount} ${activeServer!.memberCount === 1 ? 'member' : 'members'}`}
            </span>
            {openThread?.type === 'group' && openThread.description && (
              <p style={{ margin: '2px 12px', fontSize: 13, color: 'var(--ink-secondary)', textAlign: 'center' }}>{openThread.description}</p>
            )}
            {openThread?.type === 'group' && openThread.inviteCode && (
              <button
                type="button"
                className="kchat-enc-pill"
                style={{ color: 'var(--brand)', fontWeight: 800, cursor: 'pointer' }}
                onClick={() => { navigator.clipboard?.writeText(openThread.inviteCode || '').catch(() => {}); onToast?.(`Copied invite code ${openThread.inviteCode}`); }}
              >
                Invite: {openThread.inviteCode}
              </button>
            )}
            {openThread?.type === 'group' && (
              <div style={{ display: 'flex', gap: 8, marginTop: 4, flexWrap: 'wrap', justifyContent: 'center' }}>
                <button
                  type="button"
                  style={{ height: 32, padding: '0 14px', borderRadius: 99, background: 'var(--bg-card)', color: 'var(--ink-primary)', fontSize: 12.5, fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 5 }}
                  onClick={() => void nativeShareUrl({
                    title: `${openThread.name} on Kruz`,
                    text: openThread.description || `Join ${openThread.name} on Kruz`,
                    url: groupShareUrl(openThread.inviteCode || openThread.id),
                    onToast: (m) => onToast?.(m),
                  })}
                >
                  <ShareFat size={13} weight="bold" /> Share
                </button>
                {openThread.isAdmin && (
                  <button
                    type="button"
                    className="composer-cta"
                    onClick={() => {
                      setShowRoomInfo(false);
                      if (openThread.isGlobalSquare) setShowSquareManage(true);
                      else setEditingGroup(openThread);
                    }}
                  >
                    {openThread.isGlobalSquare ? 'Manage Square' : 'Edit group'}
                  </button>
                )}
                {!openThread.isGlobalSquare && (
                  <button
                    type="button"
                    style={{ height: 32, padding: '0 14px', borderRadius: 99, background: 'var(--bg-card)', color: 'var(--crimson)', fontSize: 12.5, fontWeight: 700 }}
                    onClick={() => { onLeaveGroup?.(openThread.id); setRoomOpen(null, null); }}
                  >
                    Leave group
                  </button>
                )}
              </div>
            )}
            {openThread && openThread.type !== 'group' && (
              <span className="kchat-enc-pill" style={{ color: 'var(--ink-secondary)' }}>
                {openThread.online ? 'Active now' : 'Direct message'}
              </span>
            )}
          </div>
          {openThread?.type === 'group' && openThread.rules && openThread.rules.length > 0 && (
            <div style={{ borderRadius: 18, background: 'var(--bg-subtle)', padding: 14, display: 'flex', flexDirection: 'column', gap: 6 }}>
              <strong style={{ fontSize: 14.5 }}>Group rules</strong>
              {openThread.rules.map((r, i) => (
                <div key={i} style={{ fontSize: 13, color: 'var(--ink-secondary)' }}>{i + 1}. {r}</div>
              ))}
            </div>
          )}

          {openThread?.type === 'group' && !openThread.isGlobalSquare && openThread.isAdmin && (
            <div style={{ borderRadius: 18, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', padding: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                <div>
                  <strong style={{ fontSize: 14.5, display: 'block' }}>Slow mode</strong>
                  <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>Cooldown per member between messages (admins exempt)</span>
                </div>
                <span style={{ fontSize: 11.5, fontWeight: 700, color: (openThread.slowModeSeconds || 0) > 0 ? 'var(--brand)' : 'var(--ink-muted)', background: (openThread.slowModeSeconds || 0) > 0 ? 'rgba(255,79,4,0.12)' : 'var(--bg-input)', padding: '3px 9px', borderRadius: 99, flexShrink: 0 }}>
                  {formatSlowMode(openThread.slowModeSeconds || 0)}
                </span>
              </div>
              <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                {GROUP_SLOW_MODES.map((sec) => {
                  const active = (openThread.slowModeSeconds || 0) === sec;
                  return (
                    <button
                      key={sec}
                      type="button"
                      className={`r-chip ${active ? 'active' : ''}`}
                      onClick={() => onSetGroupSlowMode?.(openThread.id, sec)}
                    >
                      {formatSlowMode(sec)}
                    </button>
                  );
                })}
              </div>
            </div>
          )}

          {openThread?.type === 'group' && (
            <div style={{ borderRadius: 18, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', padding: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <strong style={{ fontSize: 14.5 }}>{openThread.isGlobalSquare ? 'Members' : 'Members & roles'}</strong>
                <span style={{ fontSize: 12, color: 'var(--ink-muted)', fontWeight: 600 }}>
                  {groupMembers.length || openThread.memberCount || 1}
                </span>
              </div>
              {loadingGroupMembers && groupMembers.length === 0 ? (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  {[0, 1, 2, 3].map((i) => <PersonRowSkeleton key={i} showButton={false} />)}
                </div>
              ) : groupMembers.length === 0 ? (
                <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>No members loaded yet.</div>
              ) : (
                groupMembers.map((m) => {
                  const canManage = Boolean(
                    !openThread.isGlobalSquare &&
                    openThread.isAdmin &&
                    m.role !== 'owner' &&
                    m.userId &&
                    (!myAuthUid || m.userId !== myAuthUid),
                  );
                  return (
                    <div
                      key={m.userId || m.handle}
                      onClick={() => { setShowRoomInfo(false); onOpenProfile?.(m.handle, m.displayName, m.avatarUrl); }}
                      style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '4px 0', cursor: 'pointer' }}
                    >
                      <Avatar
                        initials={m.displayName.slice(0, 2).toUpperCase()}
                        color="#2C2C32"
                        src={m.avatarUrl}
                        shape={m.isOrg ? 'square' : 'circle'}
                        size={36}
                      />
                      <div style={{ flex: 1, minWidth: 0 }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                          <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)' }}>{m.displayName}</strong>
                          {m.verified && <VerifiedSeal size={12.5} variant={m.isOrg ? 'org' : m.isGov ? 'gov' : 'premium'} />}
                          {m.affiliatedOrg && (
                            <AffiliateBadge orgName={m.affiliatedOrg} avatarUrl={m.affiliatedOrgAvatarUrl} size={12.5} />
                          )}
                        </div>
                        <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>@{m.handle}</div>
                      </div>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 5 }} onClick={(e) => e.stopPropagation()}>
                        {!openThread.isGlobalSquare && m.role && m.role !== 'member' && (
                          <span style={{ fontSize: 10.5, fontWeight: 700, textTransform: 'capitalize', color: 'var(--brand)', background: 'rgba(255,79,4,0.12)', padding: '2px 8px', borderRadius: 99 }}>
                            {m.role}
                          </span>
                        )}
                        {canManage && (
                          <select
                            aria-label={`Change role for @${m.handle}`}
                            value={m.role || 'member'}
                            onChange={async (e) => {
                              const nextRole = e.target.value as 'admin' | 'mod' | 'vip' | 'member' | 'remove';
                              if (nextRole === 'remove' && !window.confirm(`Remove @${m.handle} from ${openThread.name}?`)) return;
                              const res = await setGroupMemberRole(openThread.id, m.userId, nextRole);
                              if (res.ok) {
                                setGroupMembers((prev) =>
                                  nextRole === 'remove'
                                    ? prev.filter((row) => row.userId !== m.userId)
                                    : prev.map((row) => (row.userId === m.userId ? { ...row, role: nextRole } : row)),
                                );
                                onToast?.(nextRole === 'remove' ? `Removed @${m.handle}` : `@${m.handle} is now ${nextRole}`);
                              } else {
                                onToast?.(res.error || 'Could not update role');
                              }
                            }}
                            style={{
                              height: 24,
                              padding: '0 6px',
                              borderRadius: 99,
                              background: 'var(--bg-input)',
                              color: 'var(--ink-primary)',
                              border: '1px solid var(--border-hairline)',
                              fontSize: 10.5,
                              fontWeight: 700,
                              cursor: 'pointer',
                            }}
                          >
                            <option value="admin">Admin</option>
                            <option value="mod">Mod</option>
                            <option value="vip">VIP</option>
                            <option value="member">Member</option>
                            <option value="remove">Remove</option>
                          </select>
                        )}
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          )}

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 10 }}>
            <button
              type="button"
              onClick={() => {
                if (openThread && openThread.type !== 'group' && roomHandle && onOpenProfile) {
                  setShowRoomInfo(false);
                  onOpenProfile(roomHandle, openThread.name, openThread.avatarUrl);
                }
              }}
              style={{ height: 68, borderRadius: 16, background: 'var(--bg-subtle)', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 5, color: 'var(--ink-primary)', fontSize: 12, fontWeight: 600 }}
            >
              <User size={20} />
              <span>{openThread && openThread.type !== 'group' ? 'Profile' : openThread?.type === 'group' ? 'Group' : 'Hub'}</span>
            </button>
            <button
              type="button"
              onClick={() => setInfoSearchOpen((v) => !v)}
              style={{ height: 68, borderRadius: 16, background: infoSearchOpen ? 'rgba(255,79,4,0.14)' : 'var(--bg-subtle)', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 5, color: infoSearchOpen ? 'var(--brand)' : 'var(--ink-primary)', fontSize: 12, fontWeight: 600 }}
            >
              <MagnifyingGlass size={19} weight="bold" />
              <span>Search</span>
            </button>
            <button
              type="button"
              onClick={() => setMutedIds((prev) => ({ ...prev, [roomKey]: !isMuted }))}
              style={{ height: 68, borderRadius: 16, background: isMuted ? 'rgba(255,79,4,0.14)' : 'var(--bg-subtle)', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 5, color: isMuted ? 'var(--brand)' : 'var(--ink-primary)', fontSize: 12, fontWeight: 600 }}
            >
              <Bell size={19} />
              <span>{isMuted ? 'Muted' : 'Mute'}</span>
            </button>
          </div>

          {infoSearchOpen && (
            <div style={{ borderRadius: 18, background: 'var(--bg-subtle)', padding: 12, display: 'flex', flexDirection: 'column', gap: 8 }}>
              <div className="kchat-search" style={{ height: 40, background: 'var(--bg-input)' }}>
                <MagnifyingGlass size={15} weight="bold" color="var(--ink-muted)" />
                <input
                  type="text"
                  placeholder="Search in conversation..."
                  value={infoSearchQuery}
                  onChange={(e) => setInfoSearchQuery(e.target.value)}
                />
              </div>
              {q && (hits.length === 0 ? (
                <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', padding: '0 4px' }}>No matching messages.</div>
              ) : (
                hits.map((h) => (
                  <div key={h.id} style={{ display: 'flex', justifyContent: 'space-between', gap: 8, padding: '2px 4px', fontSize: 13 }}>
                    <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{h.text}</span>
                    <span style={{ fontSize: 11, color: 'var(--ink-muted)', flexShrink: 0 }}>{h.time}</span>
                  </div>
                ))
              ))}
            </div>
          )}

          <div style={{ borderRadius: 18, background: 'var(--bg-subtle)', padding: '4px 0' }}>
            <button
              type="button"
              onClick={() => {
                const next = SNOOZE_CYCLE[(SNOOZE_CYCLE.indexOf(snoozeVal) + 1) % SNOOZE_CYCLE.length];
                setSnoozeMap((prev) => ({ ...prev, [roomKey]: next }));
              }}
              style={{ width: '100%', padding: '13px 16px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 14.5, color: 'var(--ink-primary)' }}
            >
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 12 }}><Clock size={18} /> Snooze notifications</span>
              <span style={{ borderRadius: 99, background: 'var(--bg-input)', color: snoozeVal === 'Off' ? 'var(--ink-muted)' : 'var(--brand)', fontSize: 12, fontWeight: 600, padding: '3px 10px' }}>{snoozeVal}</span>
            </button>
            {openThread?.type === 'group' && !openThread.isGlobalSquare && (
              <div style={{ padding: '10px 16px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 14.5, color: 'var(--ink-primary)' }}>
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 12 }}>
                  <Bell size={18} color={openThread.notifyMemberJoins !== false ? 'var(--brand)' : undefined} />
                  <span style={{ display: 'flex', flexDirection: 'column' }}>
                    <span>New member alerts</span>
                    <span style={{ fontSize: 11, color: 'var(--ink-muted)' }}>Notify when members join</span>
                  </span>
                </span>
                <button
                  type="button"
                  className={`toggle-btn ${openThread.notifyMemberJoins !== false ? 'on' : ''}`}
                  onClick={() => onToggleJoinAlerts?.(openThread.id, openThread.notifyMemberJoins === false)}
                  aria-label="Toggle new member alerts"
                >
                  <span className="toggle-knob" />
                </button>
              </div>
            )}
            {!openThread?.isGlobalSquare && (
            <div style={{ padding: '10px 16px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 14.5, color: 'var(--ink-primary)' }}>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 12 }}>
                <PushPin size={18} weight={isPinned ? 'fill' : 'regular'} color={isPinned ? 'var(--brand)' : undefined} />
                <span style={{ display: 'flex', flexDirection: 'column' }}>
                  <span>Pin conversation</span>
                  {openThread && <span style={{ fontSize: 11, color: 'var(--ink-muted)' }}>{pinnedChatsCount}/{maxPinnedChats} pinned</span>}
                </span>
              </span>
              <button
                type="button"
                className={`toggle-btn ${isPinned ? 'on' : ''}`}
                onClick={() => {
                  if (openThread && onTogglePinThread) onTogglePinThread(openThread.id);
                  else setPinnedIds((prev) => ({ ...prev, [roomKey]: !isPinned }));
                }}
              >
                <span className="toggle-knob" />
              </button>
            </div>
            )}
            {openThread && (
              <button
                type="button"
                onClick={() => { onMarkUnread?.(openThread.id); setRoomOpen(null, null); }}
                style={{ width: '100%', padding: '13px 16px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 14.5, color: 'var(--ink-primary)' }}
              >
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 12 }}><ChatCircleDots size={18} /> Mark as unread</span>
                <CaretRight size={13} weight="bold" color="var(--ink-muted)" />
              </button>
            )}
          </div>

          <div style={{ borderRadius: 18, background: 'var(--bg-subtle)', padding: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <strong style={{ fontSize: 14.5 }}>Media, voice & links</strong>
              <span style={{ fontSize: 12.5, fontWeight: 600, color: 'var(--ink-muted)' }}>{voiceCount}</span>
            </div>
            {voiceCount > 0 ? (
              <div style={{ display: 'flex', gap: 8 }}>
                <div style={{ width: 64, height: 64, borderRadius: 12, background: 'var(--bg-input)', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 2 }}>
                  <Microphone size={18} weight="fill" color="var(--brand)" />
                  <span style={{ fontSize: 11.5, fontWeight: 700 }}>{voiceCount}</span>
                </div>
              </div>
            ) : (
              <span style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>No shared media yet.</span>
            )}
          </div>

          <div style={{ borderRadius: 18, background: 'var(--bg-subtle)', padding: '4px 0' }}>
            <div style={{ padding: '13px 16px', display: 'flex', alignItems: 'center', gap: 12 }}>
              <LockSimple size={18} weight="fill" color="var(--emerald)" />
              <div>
                <div style={{ fontSize: 14.5, fontWeight: 600 }}>End-to-end encrypted</div>
                <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
                  {openThread ? `Secured between you and ${openThread.name}` : 'Protected with Kruz transport encryption'}
                </div>
              </div>
            </div>
            {openThread && (
              <>
                <button type="button" style={{ width: '100%', padding: '13px 16px', display: 'flex', alignItems: 'center', gap: 12, fontSize: 14.5, fontWeight: 500, color: 'var(--crimson)' }}>
                  <Flag size={17} weight="fill" /> Report @{roomHandle}
                </button>
                <button type="button" onClick={() => setBlockedIds((prev) => ({ ...prev, [roomKey]: !isBlocked }))} style={{ width: '100%', padding: '13px 16px', display: 'flex', alignItems: 'center', gap: 12, fontSize: 14.5, fontWeight: 500, color: 'var(--crimson)' }}>
                  <HandPalm size={17} weight="fill" /> {isBlocked ? `Unblock @${roomHandle}` : `Block @${roomHandle}`}
                </button>
                <button type="button" onClick={() => { onDeleteThread?.(openThread.id); setRoomOpen(null, null); }} style={{ width: '100%', padding: '13px 16px', display: 'flex', alignItems: 'center', gap: 12, fontSize: 14.5, fontWeight: 500, color: 'var(--crimson)' }}>
                  <Minus size={17} weight="bold" /> Delete conversation
                </button>
              </>
            )}
          </div>
        </div>
      </div>
    );
  }

  // ─── FULL-SCREEN KRUZ MESSAGE ROOM ──────────────────────────────────────────
  if (openThread || (activeServer && openChannel)) {
    const isDmRoom = Boolean(openThread);
    const roomTitle = openThread ? openThread.name : `#${openChannel!.name}`;
    const isPeerTyping = Boolean(openThread && typingPeers.length > 0);
    const typingLabel = typingPeers.length === 1
      ? `${openThread?.type === 'group' ? `${typingPeers[0].name.split(' ')[0]} is ` : ''}typing...`
      : typingPeers.length > 1
        ? `${typingPeers.slice(0, 2).map((p) => p.name.split(' ')[0]).join(', ')} typing...`
        : '';
    const roomSub = openThread
      ? (isPeerTyping
          ? typingLabel
          : openThread.isGlobalSquare
          ? `${openThread.memberCount || 0} members${openThread.isReadOnly ? ' · Read-only' : (openThread.slowModeSeconds || 0) > 0 ? ` · Slow mode ${formatSlowMode(openThread.slowModeSeconds)}` : ' · Global public chat'}`
          : openThread.type === 'group'
            ? `${openThread.memberCount || 0} members${(openThread.slowModeSeconds || 0) > 0 ? ` · Slow mode ${formatSlowMode(openThread.slowModeSeconds)}` : ''}`
            : openThread.online ? 'Active now' : openThread.encrypted ? 'End-to-end encrypted' : `${openThread.memberCount || 0} online`)
      : openChannel!.topic;
    const rawMessages: ChatMessage[] = openThread ? openThread.messages : openChannel!.messages;
    const hideJoinRows = Boolean(openThread?.isGlobalSquare || openThread?.notifyMemberJoins === false);
    const messages: ChatMessage[] = hideJoinRows
      ? rawMessages.filter((mm) => !(mm.sender === 'system' && /joined/i.test(mm.text || '')))
      : rawMessages;
    const slowModeActiveForMe = Boolean(openThread?.type === 'group' && !isSlowModeExempt(openThread) && slowModeLeft > 0);
    const pinnedIdSet = new Set(openThread?.pinnedMessageIds || []);
    const pinnedMsgs = openThread
      ? (openThread.pinnedMessageIds || []).map((pid) => messages.find((mm) => mm.id === pid && !mm.unsent)).filter(Boolean) as ChatMessage[]
      : [];
    const maxPinnedMsgs = maxPinnedMessagesForTier(currentUserTier);
    const activePinnedMsg = pinnedMsgs.length ? pinnedMsgs[activePinnedIdx % pinnedMsgs.length] : null;

    return (
      <div className="kchat-room">
        <div className="kchat-room-header">
          <div className="kchat-room-header-left">
            <button type="button" className="kchat-icon-btn" onClick={() => setRoomOpen(null, null)} aria-label="Back">
              <ArrowLeft size={17} weight="bold" />
            </button>
            <button
              type="button"
              onClick={() => setShowRoomInfo(true)}
              style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0, flex: 1, textAlign: 'left', padding: '4px 0', borderRadius: 12 }}
              aria-label="Conversation info"
            >
              {openThread ? (
                <div style={{ position: 'relative', flexShrink: 0 }}>
                  <Avatar initials={openThread.initials} color={openThread.accentColor} src={openThread.avatarUrl} shape={openThread.avatarShape} size={36} />
                  {openThread.online && <span className="kchat-online-dot" />}
                </div>
              ) : (
                <span className="kchat-channel-emblem">
                  <Hash size={18} weight="bold" color="var(--brand)" />
                </span>
              )}
              <div style={{ minWidth: 0 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                  <strong className="kchat-room-title">{roomTitle}</strong>
                  {openThread?.verified && <VerifiedSeal size={13} variant={openThread.avatarShape === 'square' ? 'org' : 'premium'} />}
                  {openThread?.affiliatedOrg && <AffiliateBadge orgName={openThread.affiliatedOrg} avatarUrl={openThread.affiliatedOrgAvatarUrl} size={13.5} />}
                </div>
                <div className={`kchat-room-sub ${isPeerTyping ? 'kruz-typing-sub' : ''}`}>{roomSub}</div>
              </div>
            </button>
          </div>
          <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
            {openThread?.isGlobalSquare && openThread.isAdmin && (
              <button
                type="button"
                className="kchat-icon-btn"
                onClick={() => setShowSquareManage(true)}
                aria-label="Manage The Square"
                title="Manage The Square"
              >
                <ShieldCheck size={17} weight="bold" color="var(--brand)" />
              </button>
            )}
            {openThread?.type === 'group' && !openThread.isGlobalSquare && (
              <div style={{ padding: '10px 16px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 14.5, color: 'var(--ink-primary)' }}>
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 12 }}>
                  <Bell size={18} color={openThread.notifyMemberJoins !== false ? 'var(--brand)' : undefined} />
                  <span style={{ display: 'flex', flexDirection: 'column' }}>
                    <span>New member alerts</span>
                    <span style={{ fontSize: 11, color: 'var(--ink-muted)' }}>Notify when members join</span>
                  </span>
                </span>
                <button
                  type="button"
                  className={`toggle-btn ${openThread.notifyMemberJoins !== false ? 'on' : ''}`}
                  onClick={() => onToggleJoinAlerts?.(openThread.id, openThread.notifyMemberJoins === false)}
                  aria-label="Toggle new member alerts"
                >
                  <span className="toggle-knob" />
                </button>
              </div>
            )}
            {!openThread?.isGlobalSquare && (
              <>
                <button
                  type="button"
                  className="kchat-icon-btn"
                  onClick={() => {
                    if (openThread && onStartConversationCall) onStartConversationCall(openThread, 'voice');
                    else onToast?.('Open a direct or group chat to start a call');
                  }}
                  aria-label="Voice call"
                >
                  <Phone size={16} />
                </button>
                <button
                  type="button"
                  className="kchat-icon-btn"
                  onClick={() => {
                    if (openThread && onStartConversationCall) onStartConversationCall(openThread, 'video');
                    else onToast?.('Open a direct or group chat to start a call');
                  }}
                  aria-label="Video call"
                >
                  <VideoCamera size={17} />
                </button>
              </>
            )}
          </div>
        </div>

        {openThread && activePinnedMsg && (
          <div
            className="kchat-pin-banner"
            onClick={() => {
              jumpToMessage(activePinnedMsg.id);
              setActivePinnedIdx((i) => (i + 1) % pinnedMsgs.length);
            }}
          >
            <span className="kchat-pin-bar" />
            <div style={{ flex: 1, minWidth: 0 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 5, fontSize: 11, fontWeight: 700, color: 'var(--brand)' }}>
                <PushPin size={11} weight="fill" />
                <span>{pinnedMsgs.length > 1 ? `Pinned message ${(activePinnedIdx % pinnedMsgs.length) + 1}/${pinnedMsgs.length}` : 'Pinned message'}</span>
              </div>
              <div style={{ fontSize: 12.5, color: 'var(--ink-primary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                {chatReplyLabel(activePinnedMsg)}
              </div>
            </div>
            <button
              type="button"
              onClick={(e) => { e.stopPropagation(); setShowPinnedSheet(true); }}
              style={{ padding: '4px 10px', borderRadius: 99, background: 'var(--bg-input)', color: 'var(--ink-secondary)', fontSize: 11, fontWeight: 700, flexShrink: 0 }}
            >
              {pinnedMsgs.length > 1 ? `All (${pinnedMsgs.length})` : 'View'}
            </button>
          </div>
        )}

        <div className="kchat-room-scroll-wrap">
          <div
            ref={scrollRef}
            className="kchat-room-scroll"
            onScroll={(e) => {
              const el = e.currentTarget;
              setShowScrollDown(el.scrollHeight - el.scrollTop - el.clientHeight > 64);
            }}
          >
            {/* Centered Kruz Intro (clickable -> Conversation info) */}
            <button type="button" className="kchat-intro" onClick={() => setShowRoomInfo(true)} style={{ width: '100%', padding: '12px 12px 14px', borderRadius: 18 }}>
              {openThread ? (
                <Avatar initials={openThread.initials} color={openThread.accentColor} src={openThread.avatarUrl} shape={openThread.avatarShape} size={56} />
              ) : (
                <span className="kchat-intro-hash">
                  <Hash size={26} weight="bold" color="var(--brand)" />
                </span>
              )}
              <div style={{ display: 'inline-flex', alignItems: 'center', gap: 5, justifyContent: 'center' }}>
                <strong style={{ fontSize: 19, fontWeight: 800, letterSpacing: '-0.025em', color: 'var(--ink-primary)' }}>{roomTitle}</strong>
                {openThread?.verified && <VerifiedSeal size={15} variant={openThread.avatarShape === 'square' ? 'org' : 'premium'} />}
                {openThread?.affiliatedOrg && <AffiliateBadge orgName={openThread.affiliatedOrg} avatarUrl={openThread.affiliatedOrgAvatarUrl} size={15} />}
              </div>
              <span style={{ fontSize: 13, color: 'var(--ink-muted)' }}>
                {openThread ? `Private conversation with ${openThread.name}` : openChannel!.topic}
              </span>
              <span className="kchat-enc-pill">
                <LockSimple size={11} weight="fill" color="var(--emerald)" /> Encrypted · Kruz
              </span>
            </button>

            <div className="kchat-day-pill-wrap">
              <span className="kchat-day-pill">Today</span>
            </div>

            {openThread && onLoadOlderMessages && messages.length >= 40 && !noMoreOlderMap[openThread.id] && (
              <div style={{ display: 'flex', justifyContent: 'center', padding: '4px 0 10px' }}>
                <button
                  type="button"
                  disabled={loadingOlder}
                  onClick={async () => {
                    setLoadingOlder(true);
                    const hasMore = await onLoadOlderMessages(openThread.id);
                    setLoadingOlder(false);
                    if (!hasMore) {
                      setNoMoreOlderMap((prev) => ({ ...prev, [openThread.id]: true }));
                    }
                  }}
                  style={{
                    height: 30,
                    padding: '0 14px',
                    borderRadius: 999,
                    background: 'var(--bg-subtle)',
                    border: '1px solid var(--border-hairline)',
                    fontSize: 12,
                    fontWeight: 700,
                    color: 'var(--ink-secondary)',
                  }}
                >
                  {loadingOlder ? 'Loading…' : 'Load older messages'}
                </button>
              </div>
            )}

            {(() => {
              const lastOutgoingMsgId = [...messages].reverse().find((x) => x.sender === 'me' && !x.unsent)?.id;
              return messages.map((m, idx) => {
              if (m.sender === 'system') {
                return (
                  <div
                    key={m.id}
                    style={{
                      display: 'flex',
                      justifyContent: 'center',
                      padding: '6px 24px',
                    }}
                  >
                    <span
                      style={{
                        maxWidth: '82%',
                        padding: '5px 12px',
                        borderRadius: 10,
                        background: 'var(--bg-card)',
                        border: '0.5px solid var(--border-hairline)',
                        color: 'var(--ink-secondary)',
                        fontSize: 11.5,
                        fontWeight: 500,
                        lineHeight: 1.35,
                        textAlign: 'center',
                      }}
                    >
                      {m.text}
                    </span>
                  </div>
                );
              }
              const isMine = m.sender === 'me';
              const isStoryMsg = Boolean(m.storyReply) || m.text.toLowerCase().startsWith('story reply:');
              const isGroupDm = openThread?.type === 'group';
              const authorName = m.senderName || (isMine ? 'You' : openThread?.name || 'Member');
              const prev = idx > 0 ? messages[idx - 1] : null;
              const next = idx < messages.length - 1 ? messages[idx + 1] : null;
              const prevAuthor = prev && prev.sender !== 'system' ? prev.senderName || (prev.sender === 'me' ? 'You' : openThread?.name || 'Member') : null;
              const nextAuthor = next && next.sender !== 'system' ? next.senderName || (next.sender === 'me' ? 'You' : openThread?.name || 'Member') : null;
              const groupedPrev = prevAuthor === authorName && !m.replyTo && !isStoryMsg;
              const showAvatar = !isMine && (nextAuthor !== authorName || !isDmRoom);
              const initials = authorName.split(' ').map((w) => w[0]).join('').slice(0, 2).toUpperCase();
              const avatarSrc = isMine ? undefined : (isGroupDm ? m.senderAvatarUrl : openThread?.avatarUrl);
              const avatarShape = isGroupDm ? (m.senderIsSquare ? 'square' : 'circle') : (openThread?.avatarShape || 'circle');
              const isPlaying = playingVoiceId === m.id;
              const reactions = m.discordReactions || (m.reactions?.length ? m.reactions.map((e) => ({ emoji: e, count: 1, reacted: true })) : []);

              if (isDmRoom) {
                const isLastOutgoing = isMine && !m.unsent && m.id === lastOutgoingMsgId;
                const isLastMine = isMine && !m.unsent && (nextAuthor !== authorName || isLastOutgoing);
                const msgStatus = m.status || 'sent';
                const dragDx = dragState?.id === m.id ? dragState.dx : 0;
                const dragProgress = Math.min(1, Math.abs(dragDx) / 48);

                if (m.unsent) {
                  return (
                    <div key={m.id} className={`kchat-dm-row ${isMine ? 'mine' : 'theirs'} ${groupedPrev ? 'grouped' : ''}`}>
                      {!isMine && <div className="kchat-dm-avatar-slot" />}
                      <span className="kchat-unsent-pill">
                        {isMine ? 'You unsent a message' : `${authorName.split(' ')[0]} unsent a message`}
                      </span>
                    </div>
                  );
                }

                return (
                  <div
                    key={m.id}
                    ref={(el) => { if (el) msgRefs.current.set(m.id, el); else msgRefs.current.delete(m.id); }}
                    className={`kchat-dm-row ${isMine ? 'mine' : 'theirs'} ${groupedPrev ? 'grouped' : ''} ${highlightedMsgId === m.id ? 'kchat-msg-flash' : ''}`}
                  >
                    <div
                      className="kchat-swipe-wrap"
                      onPointerDown={(e) => {
                        if (e.button === 2) return;
                        longPressFiredRef.current = false;
                        clearLongPress();
                        longPressTimerRef.current = window.setTimeout(() => {
                          longPressFiredRef.current = true;
                          navigator.vibrate?.(16);
                          setActionMsgId(m.id);
                          setDragState(null);
                        }, 460);
                        setDragState({ id: m.id, startX: e.clientX, startY: e.clientY, dx: 0, locked: false });
                      }}
                      onPointerMove={(e) => {
                        if (!dragState || dragState.id !== m.id) return;
                        const rawDx = e.clientX - dragState.startX;
                        const rawDy = e.clientY - dragState.startY;
                        if (Math.abs(rawDx) > 8 || Math.abs(rawDy) > 8) clearLongPress();
                        if (!dragState.locked) {
                          if (rawDx > 8 && Math.abs(rawDx) > Math.abs(rawDy)) {
                            setDragState({ ...dragState, locked: true, dx: Math.min(72, rawDx) });
                          }
                          return;
                        }
                        setDragState({ ...dragState, dx: Math.min(72, Math.max(0, rawDx)) });
                      }}
                      onPointerUp={() => {
                        clearLongPress();
                        if (dragState?.id === m.id && dragState.dx >= 48) {
                          navigator.vibrate?.(12);
                          setEditingMsg(null);
                          setReplyTarget(buildChatReplyRef(authorName, chatReplyLabel(m), m, openThread, selfBadge));
                        }
                        setDragState(null);
                      }}
                      onPointerCancel={() => {
                        clearLongPress();
                        setDragState(null);
                      }}
                      onContextMenu={(e) => {
                        e.preventDefault();
                        clearLongPress();
                        setActionMsgId(m.id);
                      }}
                    >
                      <div
                        className="kchat-swipe-reply-hint"
                        style={{
                          opacity: dragProgress,
                          transform: `scale(${0.65 + 0.35 * dragProgress})`,
                        }}
                        aria-hidden="true"
                      >
                        <ArrowBendUpLeft size={15} weight="bold" />
                      </div>
                      <div
                        className={`kchat-swipe-content ${isMine ? 'mine' : 'theirs'}`}
                        style={{
                          transform: `translateX(${dragDx}px)`,
                          transition: dragState?.id === m.id && dragState.locked ? 'none' : 'transform 220ms cubic-bezier(0.22, 1, 0.36, 1)',
                        }}
                      >
                        {!isMine && (
                          <div className="kchat-dm-avatar-slot">
                            {showAvatar && <Avatar initials={initials} color="#2E323B" src={avatarSrc} shape={avatarShape} size={28} />}
                          </div>
                        )}
                        <div className={`kchat-dm-col ${isMine ? 'mine' : 'theirs'}`}>
                          {isGroupDm && !isMine && !groupedPrev && (() => {
                            const sb = resolveChatSenderBadge(m, openThread, selfBadge);
                            return (
                              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 11.5, fontWeight: 700, color: ROLE_COLORS[authorName] || 'var(--brand)', marginLeft: 4, marginBottom: 3 }}>
                                <span>{authorName}</span>
                                {sb.verified && <VerifiedSeal size={11.5} variant={sb.isGov ? 'gov' : sb.isOrg ? 'org' : 'premium'} />}
                                {sb.affiliatedOrg && <AffiliateBadge orgName={sb.affiliatedOrg} avatarUrl={sb.affiliatedOrgAvatarUrl} size={11.5} />}
                              </span>
                            );
                          })()}
                          {(() => {
                            const sr = m.storyReply;
                            const isLegacyStory = !sr && m.text.toLowerCase().startsWith('story reply:');
                            const displayText = (sr || isLegacyStory)
                              ? m.text.replace(/^story reply:\s*/i, '').trim()
                              : m.text;
                            return (
                              <>
                                {(sr || isLegacyStory) && (
                                  <div
                                    style={{
                                      display: 'flex',
                                      flexDirection: 'column',
                                      alignItems: isMine ? 'flex-end' : 'flex-start',
                                      gap: 4,
                                      marginBottom: 4,
                                    }}
                                  >
                                    <span style={{ fontSize: 11, color: 'var(--ink-muted)', fontWeight: 500 }}>
                                      {isMine
                                        ? sr?.authorName
                                          ? `You replied to ${sr.authorName.split(' ')[0]}'s story`
                                          : 'You replied to a story'
                                        : 'Replied to your story'}
                                    </span>
                                    {sr ? (
                                      <div
                                        onClick={(e) => {
                                          e.stopPropagation();
                                          if (onOpenStoryReply) {
                                            onOpenStoryReply({
                                              storyId: sr.storyId,
                                              authorHandle: sr.authorHandle || (!isMine ? currentUserHandle : openThread?.peerHandle),
                                              mediaUrl: sr.mediaUrl,
                                              isVideo: sr.slideType === 'video',
                                              authorName: sr.authorName || authorName,
                                              caption: sr.textOverlay || sr.caption || '',
                                            });
                                          } else if (sr.mediaUrl && onOpenMedia) {
                                            onOpenMedia(
                                              [{ url: sr.mediaUrl, type: sr.slideType === 'video' ? 'video' : 'image' }],
                                              0,
                                              { authorName: sr.authorName || authorName, authorHandle: sr.authorHandle || '', caption: sr.textOverlay || sr.caption || '' },
                                            );
                                          }
                                        }}
                                        style={{
                                          display: 'flex',
                                          flexDirection: isMine ? 'row-reverse' : 'row',
                                          alignItems: 'stretch',
                                          gap: 7,
                                          cursor: 'pointer',
                                        }}
                                      >
                                        <span style={{ width: 2.5, borderRadius: 99, background: 'var(--brand)' }} />
                                        <div
                                          style={{
                                            position: 'relative',
                                            width: 92,
                                            height: 144,
                                            borderRadius: 14,
                                            overflow: 'hidden',
                                            border: '1px solid rgba(255,90,54,0.45)',
                                            background: `linear-gradient(160deg, ${sr.bgHexStart || '#141720'}, ${sr.bgHexEnd || '#281816'})`,
                                            display: 'flex',
                                            alignItems: 'center',
                                            justifyContent: 'center',
                                          }}
                                        >
                                          {sr.mediaUrl ? (
                                            sr.slideType === 'video' ? (
                                              <>
                                                <video
                                                  src={sr.mediaUrl}
                                                  muted
                                                  playsInline
                                                  preload="metadata"
                                                  style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                                                />
                                                <span
                                                  style={{
                                                    position: 'absolute',
                                                    width: 28,
                                                    height: 28,
                                                    borderRadius: '50%',
                                                    background: 'rgba(0,0,0,0.55)',
                                                    display: 'inline-flex',
                                                    alignItems: 'center',
                                                    justifyContent: 'center',
                                                  }}
                                                >
                                                  <Play size={13} weight="fill" color="#FFFFFF" />
                                                </span>
                                              </>
                                            ) : (
                                              <img
                                                src={sr.mediaUrl}
                                                alt="Story preview"
                                                style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                                              />
                                            )
                                          ) : (
                                            <span
                                              style={{
                                                padding: '8px',
                                                fontSize: 11,
                                                fontWeight: 700,
                                                color: '#FFFFFF',
                                                textAlign: 'center',
                                                display: '-webkit-box',
                                                WebkitLineClamp: 5,
                                                WebkitBoxOrient: 'vertical',
                                                overflow: 'hidden',
                                              }}
                                            >
                                              {sr.textOverlay || sr.caption || 'Story'}
                                            </span>
                                          )}
                                          <span style={{ position: 'absolute', bottom: 6, left: '50%', transform: 'translateX(-50%)', background: 'rgba(0,0,0,0.72)', color: '#fff', fontSize: 9.5, fontWeight: 700, borderRadius: 99, padding: '2px 8px', whiteSpace: 'nowrap' }}>
                                            View story ›
                                          </span>
                                        </div>
                                      </div>
                                    ) : (
                                      <button
                                        type="button"
                                        onClick={(e) => {
                                          e.stopPropagation();
                                          onOpenStoryReply?.({
                                            authorHandle: !isMine ? currentUserHandle : openThread?.peerHandle,
                                            authorName: !isMine ? 'You' : (openThread?.name || authorName),
                                          });
                                        }}
                                        style={{
                                          display: 'inline-flex',
                                          alignItems: 'center',
                                          gap: 8,
                                          padding: '8px 11px',
                                          borderRadius: 12,
                                          background: 'rgba(255,90,54,0.12)',
                                          border: '1px solid rgba(255,90,54,0.35)',
                                          textAlign: 'left',
                                          cursor: 'pointer',
                                        }}
                                      >
                                        <Sparkle size={14} weight="fill" color="var(--brand)" />
                                        <span style={{ display: 'flex', flexDirection: 'column' }}>
                                          <strong style={{ fontSize: 12, color: 'var(--ink-primary)' }}>Story highlight</strong>
                                          <span style={{ fontSize: 10.5, fontWeight: 600, color: 'var(--brand)' }}>Tap to view story ›</span>
                                        </span>
                                      </button>
                                    )}
                                  </div>
                                )}
                                <button
                                  type="button"
                                  className={`kchat-bubble ${isMine ? 'mine' : 'theirs'}`}
                                  style={
                                    (m.mediaType === 'sticker' || m.attachment?.kind === 'sticker') && m.mediaUrl
                                      ? { background: 'transparent', border: 'none', boxShadow: 'none', padding: 2 }
                                      : undefined
                                  }
                                  onClick={() => {
                                    if (longPressFiredRef.current) {
                                      longPressFiredRef.current = false;
                                      return;
                                    }
                                    if ((m.mediaType === 'sticker' || m.attachment?.kind === 'sticker') && m.mediaUrl) {
                                      setInspectedStickerMsg(m);
                                      return;
                                    }
                                    setEditingMsg(null);
                                    setReplyTarget(buildChatReplyRef(authorName, chatReplyLabel(m, displayText), m, openThread, selfBadge));
                                  }}
                                >
                                  {m.replyTo && (() => {
                                    const rb = resolveReplyQuoteBadge(m.replyTo, messages, openThread, selfBadge);
                                    return (
                                      <div
                                        className={`kchat-reply-quote ${isMine ? 'mine' : ''}`}
                                        onClick={(e) => {
                                          e.stopPropagation();
                                          jumpToMessage(m.replyTo?.messageId, m.replyTo?.text);
                                        }}
                                        style={{ cursor: 'pointer' }}
                                      >
                                        <span className="kchat-reply-bar" />
                                        <div style={{ minWidth: 0 }}>
                                          <strong style={{ display: 'inline-flex', alignItems: 'center', gap: 4, maxWidth: '100%' }}>
                                            <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{m.replyTo.author}</span>
                                            {rb.verified && <VerifiedSeal size={11.5} variant={rb.isGov ? 'gov' : rb.isOrg ? 'org' : 'premium'} />}
                                            {rb.affiliatedOrg && <AffiliateBadge orgName={rb.affiliatedOrg} avatarUrl={rb.affiliatedOrgAvatarUrl} size={11.5} />}
                                          </strong>
                                          <span>{formatGamePreview(m.replyTo.text)}</span>
                                        </div>
                                      </div>
                                    );
                                  })()}
                                  {m.isVoiceNote ? (
                                    <div
                                      className="kchat-voice"
                                      onClick={(e) => {
                                        e.stopPropagation();
                                        if (!m.mediaUrl) {
                                          onToast?.('Audio unavailable');
                                          return;
                                        }
                                        if (!audioPlayerRef.current) audioPlayerRef.current = new Audio();
                                        const audio = audioPlayerRef.current;
                                        if (playingVoiceId === m.id && voicePausedId !== m.id && !audio.paused) {
                                          audio.pause();
                                          setVoicePausedId(m.id);
                                          return;
                                        }
                                        if (voicePausedId === m.id && playingVoiceUrlRef.current === m.mediaUrl) {
                                          audio.playbackRate = voiceSpeed;
                                          audio.play().catch(() => {
                                            playingVoiceUrlRef.current = '';
                                            setPlayingVoiceId(null);
                                            setVoicePausedId(null);
                                            onToast?.('Could not play audio');
                                          });
                                          setVoicePausedId(null);
                                          setPlayingVoiceId(m.id);
                                          return;
                                        }
                                        audio.pause();
                                        playingVoiceUrlRef.current = m.mediaUrl;
                                        audio.src = m.mediaUrl;
                                        audio.playbackRate = voiceSpeed;
                                        const fallbackDur = parseVoiceDurationSec(m.voiceDuration);
                                        audio.ontimeupdate = () => {
                                          const dur = Number.isFinite(audio.duration) && audio.duration > 0 ? audio.duration : fallbackDur;
                                          if (dur > 0) {
                                            setVoiceProgress(Math.max(0, Math.min(1, audio.currentTime / dur)));
                                          }
                                          setVoiceElapsedSec(Math.floor(audio.currentTime || 0));
                                        };
                                        audio.onended = () => {
                                          playingVoiceUrlRef.current = '';
                                          setPlayingVoiceId(null);
                                          setVoicePausedId(null);
                                          setVoiceProgress(0);
                                          setVoiceElapsedSec(0);
                                        };
                                        audio.onerror = () => {
                                          playingVoiceUrlRef.current = '';
                                          setPlayingVoiceId(null);
                                          setVoicePausedId(null);
                                          onToast?.('Could not play audio');
                                        };
                                        setVoiceProgress(0);
                                        setVoiceElapsedSec(0);
                                        setVoicePausedId(null);
                                        setPlayingVoiceId(m.id);
                                        audio.play().catch(() => {
                                          playingVoiceUrlRef.current = '';
                                          setPlayingVoiceId(null);
                                          setVoicePausedId(null);
                                          onToast?.('Could not play audio');
                                        });
                                      }}
                                    >
                                      <span className={`kchat-voice-btn ${isMine ? 'mine' : ''}`}>
                                        {isPlaying && voicePausedId !== m.id ? <Pause size={12} weight="fill" /> : <Play size={12} weight="fill" />}
                                      </span>
                                      <div className="kchat-voice-bars">
                                        {VOICE_BARS.map((h, bi) => {
                                          const activeBars = isPlaying ? Math.round(VOICE_BARS.length * voiceProgress) : 0;
                                          return (
                                            <span
                                              key={bi}
                                              onClick={(e) => {
                                                e.stopPropagation();
                                                if (!m.mediaUrl) {
                                                  onToast?.('Audio unavailable');
                                                  return;
                                                }
                                                const frac = (bi + 0.5) / VOICE_BARS.length;
                                                if (!audioPlayerRef.current) audioPlayerRef.current = new Audio();
                                                const audio = audioPlayerRef.current;
                                                const fallbackDur = parseVoiceDurationSec(m.voiceDuration);
                                                if (playingVoiceId !== m.id || playingVoiceUrlRef.current !== m.mediaUrl) {
                                                  audio.pause();
                                                  playingVoiceUrlRef.current = m.mediaUrl;
                                                  audio.src = m.mediaUrl;
                                                  audio.playbackRate = voiceSpeed;
                                                  audio.ontimeupdate = () => {
                                                    const durNow = Number.isFinite(audio.duration) && audio.duration > 0 ? audio.duration : fallbackDur;
                                                    if (durNow > 0) {
                                                      setVoiceProgress(Math.max(0, Math.min(1, audio.currentTime / durNow)));
                                                    }
                                                    setVoiceElapsedSec(Math.floor(audio.currentTime || 0));
                                                  };
                                                  audio.onended = () => {
                                                    playingVoiceUrlRef.current = '';
                                                    setPlayingVoiceId(null);
                                                    setVoicePausedId(null);
                                                    setVoiceProgress(0);
                                                    setVoiceElapsedSec(0);
                                                  };
                                                  audio.onerror = () => {
                                                    playingVoiceUrlRef.current = '';
                                                    setPlayingVoiceId(null);
                                                    setVoicePausedId(null);
                                                    onToast?.('Could not play audio');
                                                  };
                                                  const seekOnMeta = () => {
                                                    const d = Number.isFinite(audio.duration) && audio.duration > 0 ? audio.duration : fallbackDur;
                                                    if (d > 0) {
                                                      try { audio.currentTime = frac * d; } catch { /* ignore */ }
                                                    }
                                                  };
                                                  audio.addEventListener('loadedmetadata', seekOnMeta, { once: true });
                                                  setVoiceProgress(frac);
                                                  setVoiceElapsedSec(fallbackDur > 0 ? Math.floor(frac * fallbackDur) : 0);
                                                  setVoicePausedId(null);
                                                  setPlayingVoiceId(m.id);
                                                  audio.play().catch(() => {
                                                    playingVoiceUrlRef.current = '';
                                                    setPlayingVoiceId(null);
                                                    setVoicePausedId(null);
                                                    onToast?.('Could not play audio');
                                                  });
                                                  return;
                                                }
                                                const dur = Number.isFinite(audio.duration) && audio.duration > 0 ? audio.duration : fallbackDur;
                                                if (dur > 0) {
                                                  try { audio.currentTime = frac * dur; } catch { /* ignore */ }
                                                  setVoiceElapsedSec(Math.floor(frac * dur));
                                                }
                                                setVoiceProgress(frac);
                                              }}
                                              className={`kchat-voice-bar ${bi < activeBars ? 'active' : ''} ${isMine ? 'mine' : ''}`}
                                              style={{ height: `${Math.round(h * 0.22)}px`, cursor: 'pointer' }}
                                            />
                                          );
                                        })}
                                      </div>
                                      <span className="kchat-voice-dur">
                                        {isPlaying
                                          ? `${Math.floor(voiceElapsedSec / 60)}:${String(voiceElapsedSec % 60).padStart(2, '0')}`
                                          : (m.voiceDuration || '0:05')}
                                      </span>
                                      {isPlaying && (
                                        <button
                                          type="button"
                                          onClick={(e) => {
                                            e.stopPropagation();
                                            const next = voiceSpeed === 1 ? 1.5 : voiceSpeed === 1.5 ? 2 : 1;
                                            setVoiceSpeed(next);
                                            if (audioPlayerRef.current) audioPlayerRef.current.playbackRate = next;
                                          }}
                                          style={{
                                            fontSize: 10,
                                            fontWeight: 800,
                                            padding: '2px 5px',
                                            borderRadius: 99,
                                            background: isMine ? 'rgba(255,255,255,0.22)' : 'var(--bg-card)',
                                            color: isMine ? '#FFFFFF' : 'var(--ink-primary)',
                                          }}
                                        >
                                          {voiceSpeed}x
                                        </button>
                                      )}
                                    </div>
                                  ) : (m.mediaType === 'sticker' || m.attachment?.kind === 'sticker') && m.mediaUrl ? (
                                    <img
                                      src={m.mediaUrl}
                                      alt={m.attachment?.label || 'Sticker'}
                                      onClick={(e) => {
                                        e.stopPropagation();
                                        setInspectedStickerMsg(m);
                                      }}
                                      style={{ width: 156, height: 156, objectFit: 'contain', display: 'block', cursor: 'pointer' }}
                                    />
                                  ) : (m.mediaType === 'gif' || (m.mediaType === 'image' && Boolean(m.mediaUrl && /\.gif(\?|$)/i.test(m.mediaUrl)))) && m.mediaUrl ? (
                                    <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                                      <div style={{ position: 'relative', borderRadius: 12, overflow: 'hidden', maxWidth: 230, background: 'rgba(0,0,0,0.2)' }}>
                                        <img
                                          src={m.mediaUrl}
                                          alt="GIF"
                                          onClick={(e) => {
                                            e.stopPropagation();
                                            onOpenMedia?.([{ url: m.mediaUrl!, type: 'image' }], 0, { authorName, authorHandle: '', caption: displayText });
                                          }}
                                          style={{ maxWidth: 230, maxHeight: 240, width: '100%', height: 'auto', objectFit: 'contain', display: 'block', cursor: 'pointer' }}
                                        />
                                        <span style={{ position: 'absolute', left: 6, bottom: 6, background: 'rgba(10,11,14,0.72)', color: '#FFFFFF', fontSize: 9.5, fontWeight: 800, padding: '2px 5px', borderRadius: 5 }}>
                                          GIF
                                        </span>
                                      </div>
                                      {displayText && <RichText text={displayText} jumboIfEmojiOnly />}
                                    </div>
                                  ) : m.mediaType === 'image' && m.mediaUrl ? (
                                    <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                                      <img
                                        src={m.mediaUrl}
                                        alt="Photo"
                                        onClick={(e) => {
                                          e.stopPropagation();
                                          onOpenMedia?.([{ url: m.mediaUrl!, type: 'image' }], 0, { authorName, authorHandle: '', caption: displayText });
                                        }}
                                        style={{ width: 220, maxHeight: 260, objectFit: 'cover', borderRadius: 12, cursor: 'pointer' }}
                                      />
                                      {displayText && <RichText text={displayText} jumboIfEmojiOnly />}
                                    </div>
                                  ) : m.mediaType === 'video' && m.mediaUrl ? (
                                    <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                                      <div
                                        onClick={(e) => {
                                          e.stopPropagation();
                                          onOpenMedia?.([{ url: m.mediaUrl!, type: 'video', thumbnailUrl: m.attachment?.thumbnailUrl }], 0, { authorName, authorHandle: '', caption: displayText });
                                        }}
                                        style={{ position: 'relative', width: 220, height: 168, borderRadius: 12, overflow: 'hidden', background: '#000', cursor: 'pointer' }}
                                      >
                                        <video src={m.mediaUrl} muted playsInline preload="metadata" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                                        <span style={{ position: 'absolute', left: '50%', top: '50%', transform: 'translate(-50%,-50%)', width: 42, height: 42, borderRadius: '50%', background: 'rgba(0,0,0,0.6)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
                                          <Play size={19} weight="fill" color="#FFFFFF" />
                                        </span>
                                      </div>
                                      {displayText && <span>{displayText}</span>}
                                    </div>
                                  ) : m.attachment?.kind === 'location' ? (
                                    <a
                                      href={m.attachment.lat != null && m.attachment.lng != null ? `https://maps.google.com/?q=${m.attachment.lat},${m.attachment.lng}` : `https://maps.google.com/?q=${encodeURIComponent(m.attachment.label || m.attachment.address || campus)}`}
                                      target="_blank"
                                      rel="noreferrer"
                                      onClick={(e) => e.stopPropagation()}
                                      style={{ display: 'flex', alignItems: 'center', gap: 9, textDecoration: 'none', color: 'inherit', minWidth: 185 }}
                                    >
                                      <span style={{ width: 32, height: 32, borderRadius: '50%', background: isMine ? '#FFFFFF' : 'var(--brand)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                                        <MapPin size={16} weight="fill" color={isMine ? 'var(--brand)' : '#FFFFFF'} />
                                      </span>
                                      <span style={{ display: 'flex', flexDirection: 'column', textAlign: 'left' }}>
                                        <strong style={{ fontSize: 13 }}>{m.attachment.label || 'Location'}</strong>
                                        <span style={{ fontSize: 11.5, opacity: 0.78 }}>{m.attachment.address || 'Tap to open map'}</span>
                                      </span>
                                    </a>
                                  ) : m.attachment?.kind === 'wallet_transfer' ? (
                                    <div
                                      onClick={(e) => {
                                        e.stopPropagation();
                                        onOpenWallet?.();
                                      }}
                                      style={{
                                        display: 'flex',
                                        flexDirection: 'column',
                                        gap: 6,
                                        minWidth: 195,
                                        padding: '10px 12px',
                                        borderRadius: 12,
                                        background: isMine ? 'rgba(255,255,255,0.16)' : 'rgba(16,185,129,0.12)',
                                        border: `1px solid ${isMine ? 'rgba(255,255,255,0.28)' : 'rgba(16,185,129,0.35)'}`,
                                        textAlign: 'left',
                                        cursor: 'pointer',
                                      }}
                                    >
                                      <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 11, fontWeight: 700, opacity: 0.9 }}>
                                        <Coins size={14} weight="fill" color={isMine ? '#FFFFFF' : '#10B981'} />
                                        <span>Kruz Wallet Transfer</span>
                                      </div>
                                      <strong style={{ fontSize: 20, letterSpacing: '-0.02em', fontVariantNumeric: 'tabular-nums' }}>
                                        ₦{((Number(m.attachment.amountKobo || 0)) / 100).toLocaleString('en-NG', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}
                                      </strong>
                                      {m.attachment.note && <span style={{ fontSize: 12, opacity: 0.9 }}>{m.attachment.note}</span>}
                                      <span style={{ fontSize: 10.5, opacity: 0.78 }}>Instant · Tap to view wallet →</span>
                                    </div>
                                  ) : m.attachment?.kind === 'post' ? (() => {
                                    const att = m.attachment;
                                    const normHandle = (att.authorHandle || '').replace(/^@+/, '').toLowerCase();
                                    const fallbackPost = !att.authorAffiliatedOrg
                                      ? feedPosts.find((fp) => (att.postId && fp.id === att.postId) || (normHandle && fp.author.handle.replace(/^@+/, '').toLowerCase() === normHandle))
                                      : undefined;
                                    const fallbackSquad = !att.authorAffiliatedOrg && !fallbackPost
                                      ? feedSquads.find((fs) => !fs.anonymousMask && ((att.postId && fs.id === att.postId) || (normHandle && fs.author.replace(/^@+/, '').toLowerCase() === normHandle)))
                                      : undefined;
                                    const resolvedAffOrg = att.authorAffiliatedOrg || fallbackPost?.author.affiliatedOrg || fallbackSquad?.affiliatedOrg;
                                    const resolvedAffUrl = att.authorAffiliatedOrgAvatarUrl || fallbackPost?.author.affiliatedOrgAvatarUrl || fallbackSquad?.affiliatedOrgAvatarUrl;
                                    return (
                                      <div
                                        onClick={(e) => {
                                          e.stopPropagation();
                                          if (att.postId) onOpenSharedPost?.(att.postId, att.postKind || 'pulse');
                                        }}
                                        style={{ display: 'flex', flexDirection: 'column', gap: 5, minWidth: 195, maxWidth: 240, textAlign: 'left', cursor: 'pointer' }}
                                      >
                                        <div style={{ display: 'flex', alignItems: 'center', gap: 5, minWidth: 0 }}>
                                          <Avatar initials={(att.authorName || 'K').slice(0, 2).toUpperCase()} color="#2E323B" src={att.authorAvatarUrl} shape={att.authorIsSquare ? 'square' : 'circle'} size={18} />
                                          <strong style={{ fontSize: 12.5, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{att.authorName || 'Post'}</strong>
                                          {att.authorVerified && (
                                            <VerifiedSeal size={12} variant={att.authorIsGov ? 'gov' : att.authorIsSquare ? 'org' : 'premium'} />
                                          )}
                                          {resolvedAffOrg && (
                                            <AffiliateBadge orgName={resolvedAffOrg} avatarUrl={resolvedAffUrl} size={12} />
                                          )}
                                        </div>
                                        {att.body && <span style={{ fontSize: 12.5, opacity: 0.92 }}>{att.body}</span>}
                                        {att.mediaUrl && <img src={att.mediaUrl} alt="" style={{ width: '100%', height: 104, objectFit: 'cover', borderRadius: 8 }} />}
                                      </div>
                                    );
                                  })() : (() => {
                                    const rawMsgText = displayText || m.text;
                                    const gameInvite = parseGameInviteMarker(rawMsgText);
                                    if (gameInvite) {
                                      const gm = KRUZ_GAMES.find((g) => g.id === gameInvite.gameType);
                                      return (
                                        <div
                                          onClick={(e) => {
                                            e.stopPropagation();
                                            setActiveGameSessionId(gameInvite.sessionId);
                                          }}
                                          style={{
                                            minWidth: 200,
                                            padding: '10px 12px',
                                            borderRadius: 14,
                                            background: isMine ? 'rgba(0,0,0,0.22)' : 'var(--bg-subtle)',
                                            border: '1px solid rgba(255,79,4,0.42)',
                                            display: 'flex',
                                            flexDirection: 'column',
                                            gap: 6,
                                            cursor: 'pointer',
                                            textAlign: 'left',
                                          }}
                                        >
                                          <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 11.5, fontWeight: 800, color: '#FF7A45' }}>
                                            <GameController size={14} weight="fill" /> KRUZ ARCADE
                                          </div>
                                          <div style={{ fontSize: 14.5, fontWeight: 800 }}>{gm?.label || gameInvite.gameType}</div>
                                          <div style={{ fontSize: 12, opacity: 0.78 }}>{isMine ? 'Tap to open match' : 'Tap to accept & play'}</div>
                                        </div>
                                      );
                                    }
                                    const msgBody = m.linkPreview ? stripPreviewUrlFromText(rawMsgText, m.linkPreview) : rawMsgText;
                                    return (
                                      <span style={{ display: 'flex', flexDirection: 'column', gap: msgBody ? 4 : 0 }}>
                                        {msgBody ? <RichText text={msgBody} jumboIfEmojiOnly /> : null}
                                        {m.linkPreview && (
                                          <div onClick={(e) => e.stopPropagation()} style={{ maxWidth: 260, textAlign: 'left' }}>
                                            <LinkPreviewCard preview={m.linkPreview} onOpen={onOpenUrl} compact />
                                          </div>
                                        )}
                                      </span>
                                    );
                                  })()}
                                </button>
                              </>
                            );
                          })()}

                          {(reactions.length > 0 || nextAuthor !== authorName || m.edited || isLastMine) && (
                            <div className="kchat-meta-row">
                              {reactions.map((rx) => {
                                const key = `${m.id}-${rx.emoji}`;
                                const active = reactedMap[key] ?? rx.reacted;
                                const count = rx.count + (active && !rx.reacted ? 1 : !active && rx.reacted ? -1 : 0);
                                return (
                                  <button
                                    key={key}
                                    type="button"
                                    className={`kchat-rx-pill ${active ? 'active' : ''}`}
                                    onClick={() => {
                                      if (openThread && onToggleReaction && !m.discordReactions) {
                                        onToggleReaction(openThread.id, m.id, rx.emoji);
                                      } else {
                                        setReactedMap((prevMap) => ({ ...prevMap, [key]: !active }));
                                      }
                                    }}
                                  >
                                    <span><RichText text={rx.emoji} /></span>
                                    <strong>{count}</strong>
                                  </button>
                                );
                              })}
                              {pinnedIdSet.has(m.id) && <PushPin size={10.5} weight="fill" color="var(--brand)" />}
                              {m.edited && <span className="kchat-edited-tag">Edited</span>}
                              {nextAuthor !== authorName && <span className="kchat-time">{m.time}</span>}
                              {isLastMine && (
                                <span className={`kchat-status-wrap ${msgStatus === 'seen' ? 'seen' : ''}`} title={msgStatus === 'seen' ? 'Seen' : msgStatus === 'delivered' ? 'Delivered' : 'Sent'}>
                                  {msgStatus === 'sent' ? <Check size={12} weight="bold" /> : <Checks size={13} weight="bold" />}
                                  {isLastOutgoing && (
                                    <span style={{ fontSize: 10, fontWeight: msgStatus === 'seen' ? 600 : 500 }}>
                                      {msgStatus === 'seen' ? 'Seen' : msgStatus === 'delivered' ? 'Delivered' : 'Sent'}
                                    </span>
                                  )}
                                  {isLastOutgoing && msgStatus === 'seen' && openThread && openThread.type !== 'group' && (
                                    <Avatar initials={openThread.initials} color={openThread.accentColor} src={openThread.avatarUrl} shape="circle" size={13} />
                                  )}
                                </span>
                              )}
                            </div>
                          )}
                        </div>
                      </div>
                    </div>
                  </div>
                );
              }

              // Subtle Discord grouped layout inside Kruz tonal cards for #channels
              return (
                <div
                  key={m.id}
                  ref={(el) => { if (el) msgRefs.current.set(m.id, el); else msgRefs.current.delete(m.id); }}
                  className={`kchat-channel-card ${highlightedMsgId === m.id ? 'kchat-msg-flash' : ''}`}
                  style={{ marginTop: groupedPrev ? 0 : 4 }}
                  onClick={() => setReplyTarget(buildChatReplyRef(authorName, chatReplyLabel(m), m, openThread, selfBadge))}
                >
                  {m.replyTo && (() => {
                    const rb = resolveReplyQuoteBadge(m.replyTo, messages, openThread, selfBadge);
                    return (
                      <div
                        className="kchat-ch-reply"
                        onClick={(e) => {
                          e.stopPropagation();
                          jumpToMessage(m.replyTo?.messageId, m.replyTo?.text);
                        }}
                        style={{ cursor: 'pointer' }}
                      >
                        <span className="kchat-reply-bar" />
                        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, minWidth: 0 }}>
                          <strong style={{ flexShrink: 0 }}>{m.replyTo.author}</strong>
                          {rb.verified && <VerifiedSeal size={11} variant={rb.isGov ? 'gov' : rb.isOrg ? 'org' : 'premium'} />}
                          {rb.affiliatedOrg && <AffiliateBadge orgName={rb.affiliatedOrg} avatarUrl={rb.affiliatedOrgAvatarUrl} size={11} />}
                          <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>: {formatGamePreview(m.replyTo.text)}</span>
                        </span>
                      </div>
                    );
                  })()}
                  <div style={{ display: 'flex', gap: 10, alignItems: 'flex-start' }}>
                    <Avatar initials={initials} color="#2E323B" src={avatarSrc} shape="circle" size={32} />
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 6, marginBottom: 2 }}>
                        <strong style={{ fontSize: 13.5, color: ROLE_COLORS[authorName] || 'var(--ink-primary)' }}>{authorName}</strong>
                        <span className="kchat-time">{m.time}</span>
                      </div>
                      <div style={{ fontSize: 14, lineHeight: 1.4, color: 'var(--ink-primary)' }}>{m.text}</div>
                      {reactions.length > 0 && (
                        <div style={{ display: 'flex', gap: 6, marginTop: 6 }}>
                          {reactions.map((rx) => {
                            const key = `${m.id}-${rx.emoji}`;
                            const active = reactedMap[key] ?? rx.reacted;
                            const count = rx.count + (active && !rx.reacted ? 1 : !active && rx.reacted ? -1 : 0);
                            return (
                              <button
                                key={key}
                                type="button"
                                className={`kchat-rx-pill ${active ? 'active' : ''}`}
                                onClick={(e) => {
                                  e.stopPropagation();
                                  setReactedMap((prevMap) => ({ ...prevMap, [key]: !active }));
                                }}
                              >
                                <span>{rx.emoji}</span>
                                <strong>{count}</strong>
                              </button>
                            );
                          })}
                        </div>
                      )}
                    </div>
                  </div>
                </div>
              );
            });
            })()}
            {openThread && typingPeers.length > 0 && (
              <div className="kruz-typing-row" role="status" aria-live="polite" aria-label={typingLabel}>
                <div style={{ display: 'flex', alignItems: 'center', flexShrink: 0 }}>
                  {typingPeers.slice(0, 3).map((tp, idx) => (
                    <span key={tp.userId} style={{ marginLeft: idx === 0 ? 0 : -8, display: 'inline-flex', borderRadius: '50%', border: '1.5px solid var(--bg-canvas)' }}>
                      <Avatar
                        initials={(tp.name || tp.handle || 'K').slice(0, 2).toUpperCase()}
                        color="#2E323B"
                        src={tp.avatarUrl || (openThread.type !== 'group' ? openThread.avatarUrl : undefined)}
                        shape="circle"
                        size={24}
                      />
                    </span>
                  ))}
                </div>
                <div className="kruz-typing-stack">
                  {openThread.type === 'group' && (
                    <span className="kruz-typing-label">
                      {typingPeers.length === 1
                        ? typingPeers[0].name.split(' ')[0]
                        : `${typingPeers.slice(0, 2).map((p) => p.name.split(' ')[0]).join(', ')}`}
                    </span>
                  )}
                  <div className="kruz-typing-bubble">
                    <span className="kruz-typing-dot" />
                    <span className="kruz-typing-dot" />
                    <span className="kruz-typing-dot" />
                  </div>
                </div>
              </div>
            )}
          </div>
          <div className="kchat-top-fade" aria-hidden="true" />
          {showScrollDown && (
            <button
              type="button"
              className="kchat-scroll-fab"
              onClick={() => {
                const el = scrollRef.current;
                if (el) el.scrollTo({ top: el.scrollHeight, behavior: 'smooth' });
              }}
              aria-label="Scroll to latest message"
            >
              <CaretDown size={17} weight="bold" />
            </button>
          )}
        </div>

        <input ref={photoInputRef} type="file" accept="image/*" style={{ display: 'none' }} onChange={(e) => { void handleChatFilePick(e.target.files?.[0], 'image'); e.target.value = ''; }} />
        <input ref={videoInputRef} type="file" accept="video/*" style={{ display: 'none' }} onChange={(e) => { void handleChatFilePick(e.target.files?.[0], 'video'); e.target.value = ''; }} />

        {uploadingMedia && (
          <div style={{ padding: '4px 16px', fontSize: 12, fontWeight: 600, color: 'var(--brand)' }}>Uploading media...</div>
        )}

        {showAttach && (
          <div className="kchat-strip h-scroll">
            {[
              { label: 'Camera', icon: <Camera size={14} color="var(--brand)" />, act: () => setShowArCamera(true) },
              { label: 'Photo', icon: <ImageIcon size={14} color="var(--brand)" />, act: () => photoInputRef.current?.click() },
              { label: 'Video', icon: <VideoCamera size={14} color="var(--brand)" />, act: () => videoInputRef.current?.click() },
              { label: 'Game', icon: <GameController size={14} weight="fill" color="var(--brand)" />, act: () => setShowGamesHub(true) },
              { label: 'Voice', icon: <Microphone size={14} color="var(--brand)" />, act: () => { void startVoiceRecording(); } },
              ...(openThread?.type === 'dm' && onSendMoneyInChat ? [{ label: 'Send ₦', icon: <Coins size={14} weight="fill" color="var(--emerald)" />, act: () => onSendMoneyInChat(openThread) }] : []),
              { label: 'Location', icon: <MapPin size={14} color="var(--brand)" />, act: () => { setShowLocationModal(true); navigator.geolocation?.getCurrentPosition((pos) => setLocCoords({ lat: pos.coords.latitude, lng: pos.coords.longitude }), () => {}); } },
              { label: 'Post', icon: <ShareFat size={14} color="var(--brand)" />, act: () => setShowPostModal(true) },
            ].map((item) => (
              <button key={item.label} type="button" className="kchat-strip-pill" onClick={() => { setShowAttach(false); item.act(); }}>
                {item.icon}
                <span>{item.label}</span>
              </button>
            ))}
          </div>
        )}

        {showLocationModal && openThread && (
          <div className="sheet-backdrop" onClick={() => setShowLocationModal(false)}>
            <div className="sheet-panel" onClick={(e) => e.stopPropagation()} style={{ padding: 18, display: 'flex', flexDirection: 'column', gap: 10 }}>
              <strong style={{ fontSize: 16 }}>Share Location</strong>
              <input className="input-field" placeholder={`Place name (e.g. Library, ${campus})`} value={locLabel} onChange={(e) => setLocLabel(e.target.value)} />
              <input className="input-field" placeholder="Address or landmark" value={locAddress} onChange={(e) => setLocAddress(e.target.value)} />
              <button
                type="button"
                className="btn-primary"
                onClick={() => {
                  onSendRichMessage?.(openThread.id, {
                    text: '',
                    attachment: {
                      kind: 'location',
                      label: locLabel.trim() || 'Current Location',
                      address: locAddress.trim() || (locCoords ? `${locCoords.lat.toFixed(4)}, ${locCoords.lng.toFixed(4)}` : campus),
                      lat: locCoords?.lat,
                      lng: locCoords?.lng,
                    },
                  });
                  setShowLocationModal(false);
                  setLocLabel('');
                  setLocAddress('');
                }}
              >
                Send location
              </button>
            </div>
          </div>
        )}

        {showPostModal && openThread && (() => {
          const meH = currentUserHandle.trim().toLowerCase().replace(/^@/, '').replace(/^u\//, '');
          const isMine = (h: string) => {
            const ch = (h || '').trim().toLowerCase().replace(/^@/, '').replace(/^u\//, '');
            return meH ? ch === meH : true;
          };
          const items = [
            ...feedPosts
              .filter((fp) => isMine(fp.author.handle))
              .map((fp) => {
                const firstM = fp.mediaItems?.[0];
                return {
                  id: fp.id, kind: 'pulse' as const, authorName: fp.author.name, authorHandle: fp.author.handle,
                  avatarUrl: fp.author.avatarUrl, isSquare: fp.author.avatarShape === 'square',
                  verified: fp.author.verified, isGov: fp.author.isGov,
                  affiliatedOrg: fp.author.affiliatedOrg, affiliatedOrgAvatarUrl: fp.author.affiliatedOrgAvatarUrl,
                  body: fp.body || fp.space?.title || 'Post',
                  mediaUrl: firstM?.thumbnailUrl || fp.imageUrl || firstM?.url,
                  isVideo: firstM?.type === 'video',
                };
              }),
            ...feedSquads
              .filter((sq) => !sq.anonymousMask && isMine(sq.author))
              .map((sq) => {
                const firstM = sq.mediaItems?.[0];
                return {
                  id: sq.id, kind: 'squad' as const, authorName: sq.community, authorHandle: sq.author,
                  avatarUrl: sq.communityAvatarUrl || sq.authorAvatarUrl, isSquare: Boolean(sq.authorIsOrg),
                  verified: Boolean(sq.authorVerified), isGov: Boolean(sq.authorIsGov),
                  affiliatedOrg: sq.affiliatedOrg, affiliatedOrgAvatarUrl: sq.affiliatedOrgAvatarUrl,
                  body: sq.title || sq.body,
                  mediaUrl: firstM?.thumbnailUrl || sq.imageUrl || firstM?.url,
                  isVideo: firstM?.type === 'video',
                };
              }),
          ].filter((x) => !postQuery.trim() || `${x.authorName} ${x.body}`.toLowerCase().includes(postQuery.toLowerCase())).slice(0, 25);

          return (
            <div className="sheet-backdrop" onClick={() => setShowPostModal(false)}>
              <div className="sheet-panel" onClick={(e) => e.stopPropagation()} style={{ padding: '16px 16px calc(14px + var(--safe-bottom))', display: 'flex', flexDirection: 'column', gap: 10, maxHeight: '72vh' }}>
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                  <strong style={{ fontSize: 16 }}>Share a post</strong>
                  <button type="button" onClick={() => setShowPostModal(false)} aria-label="Close">
                    <X size={18} weight="bold" color="var(--ink-muted)" />
                  </button>
                </div>
                <input className="input-field" placeholder="Search your posts..." value={postQuery} onChange={(e) => setPostQuery(e.target.value)} />
                <div style={{ overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 8 }}>
                  {items.length === 0 ? (
                    <div style={{ padding: '24px 12px', textAlign: 'center', fontSize: 13.5, color: 'var(--ink-muted)' }}>
                      You haven&apos;t posted anything yet
                    </div>
                  ) : items.map((item) => (
                    <button
                      key={`${item.kind}-${item.id}`}
                      type="button"
                      onClick={() => {
                        onSendRichMessage?.(openThread.id, {
                          text: '',
                          attachment: {
                            kind: 'post', postId: item.id, postKind: item.kind,
                            authorName: item.authorName, authorHandle: item.authorHandle,
                            authorAvatarUrl: item.avatarUrl, authorIsSquare: item.isSquare,
                            authorVerified: item.verified, authorIsGov: item.isGov,
                            authorAffiliatedOrg: item.affiliatedOrg, authorAffiliatedOrgAvatarUrl: item.affiliatedOrgAvatarUrl,
                            body: item.body, mediaUrl: item.mediaUrl, isVideo: item.isVideo,
                          },
                        });
                        setShowPostModal(false);
                      }}
                      style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '9px 10px', borderRadius: 12, background: 'var(--bg-card)', textAlign: 'left' }}
                    >
                      <Avatar initials={item.authorName.slice(0, 2).toUpperCase()} color="#2E323B" src={item.avatarUrl} shape={item.isSquare ? 'square' : 'circle'} size={34} />
                      <div style={{ flex: 1, minWidth: 0 }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                          <strong style={{ fontSize: 13.5, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{item.authorName}</strong>
                          {item.verified && <VerifiedSeal size={11.5} variant={item.isGov ? 'gov' : item.isSquare ? 'org' : 'premium'} />}
                          {item.affiliatedOrg && <AffiliateBadge orgName={item.affiliatedOrg} avatarUrl={item.affiliatedOrgAvatarUrl} size={12} />}
                          <span style={{ fontSize: 10, fontWeight: 700, color: 'var(--brand)' }}>{item.kind === 'squad' ? 'Squad' : 'Post'}</span>
                        </div>
                        <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{item.body}</div>
                      </div>
                      {item.mediaUrl && (
                        <div style={{ position: 'relative', width: 42, height: 42, borderRadius: 8, overflow: 'hidden', background: '#14161C', flexShrink: 0 }}>
                          {item.isVideo ? (
                            <video src={`${item.mediaUrl}#t=0.5`} muted playsInline preload="metadata" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                          ) : (
                            <img src={item.mediaUrl} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                          )}
                          {item.isVideo && (
                            <span style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', background: 'rgba(0,0,0,0.35)' }}>
                              <Play size={13} weight="fill" color="#fff" />
                            </span>
                          )}
                        </div>
                      )}
                    </button>
                  ))}
                </div>
              </div>
            </div>
          );
        })()}

        {showEmoji && (
          <div className="kchat-strip">
            {['🔥', '😂', '❤️', '🙌', '🫡', '💯'].map((em) => (
              <button key={em} type="button" className="kchat-emoji-btn" onClick={() => { setDraft((d) => d + em); setShowEmoji(false); }}>
                {em}
              </button>
            ))}
          </div>
        )}

        {editingMsg && (
          <div className="kchat-reply-banner" style={{ borderRadius: 14, padding: '8px 12px', border: '1px solid var(--border-hairline)', margin: '5px 12px' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 9, minWidth: 0, flex: 1 }}>
              <PencilSimpleLine size={16} color="var(--brand)" weight="bold" />
              <div style={{ minWidth: 0 }}>
                <div style={{ fontSize: 11.5, color: 'var(--brand)', fontWeight: 700 }}>Editing message</div>
                <div style={{ fontSize: 12.5, color: 'var(--ink-secondary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                  <RichText text={formatGamePreview(editingMsg.text)} />
                </div>
              </div>
            </div>
            <button type="button" onClick={() => { setEditingMsg(null); setDraft(''); }} aria-label="Cancel edit" style={{ width: 24, height: 24, borderRadius: '50%', background: 'var(--bg-input)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
              <X size={12} weight="bold" color="var(--ink-muted)" />
            </button>
          </div>
        )}

        {!editingMsg && replyTarget && (() => {
          const rb = resolveReplyQuoteBadge(replyTarget, messages, openThread, selfBadge);
          return (
            <div className="kchat-reply-banner" style={{ borderRadius: 14, padding: '8px 12px', border: '1px solid var(--border-hairline)', margin: '5px 12px' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 9, minWidth: 0, flex: 1 }}>
                <span className="kchat-reply-bar" style={{ height: 28, width: 2.5, borderRadius: 99, flexShrink: 0 }} />
                <div style={{ minWidth: 0 }}>
                  <div style={{ display: 'inline-flex', alignItems: 'center', gap: 4, maxWidth: '100%', fontSize: 11.5, color: 'var(--brand)', fontWeight: 700 }}>
                    <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>Replying to {replyTarget.author}</span>
                    {rb.verified && <VerifiedSeal size={11.5} variant={rb.isGov ? 'gov' : rb.isOrg ? 'org' : 'premium'} />}
                    {rb.affiliatedOrg && <AffiliateBadge orgName={rb.affiliatedOrg} avatarUrl={rb.affiliatedOrgAvatarUrl} size={11.5} />}
                  </div>
                  <div style={{ fontSize: 12.5, color: 'var(--ink-secondary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                    <RichText text={formatGamePreview(replyTarget.text)} />
                  </div>
                </div>
              </div>
              <button type="button" onClick={() => setReplyTarget(null)} aria-label="Cancel reply" style={{ width: 24, height: 24, borderRadius: '50%', background: 'var(--bg-input)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                <X size={12} weight="bold" color="var(--ink-muted)" />
              </button>
            </div>
          );
        })()}

        {actionMsgId && openThread && (() => {
          const target = openThread.messages.find((msg) => msg.id === actionMsgId);
          if (!target || target.unsent) return null;
          const isMine = target.sender === 'me';
          const targetAuthor = target.senderName || (isMine ? 'You' : openThread.name);
          const currentReactions = new Set(target.reactions ?? []);
          return (
            <div className="kchat-action-backdrop" onClick={() => setActionMsgId(null)}>
              <div className="kchat-reaction-tray" onClick={(e) => e.stopPropagation()}>
                {QUICK_REACTIONS.map((em) => (
                  <button
                    key={em}
                    type="button"
                    className={currentReactions.has(em) ? 'selected' : ''}
                    onClick={() => {
                      onToggleReaction?.(openThread.id, target.id, em);
                      setActionMsgId(null);
                    }}
                  >
                    {em}
                  </button>
                ))}
              </div>
              <div className="kchat-action-card" onClick={(e) => e.stopPropagation()}>
                <button
                  type="button"
                  className="kchat-action-row"
                  onClick={() => {
                    setEditingMsg(null);
                    setReplyTarget(buildChatReplyRef(targetAuthor, chatReplyLabel(target), target, openThread, selfBadge));
                    setActionMsgId(null);
                  }}
                >
                  <ArrowBendUpLeft size={17} /> Reply
                </button>
                {(!openThread.isGlobalSquare || openThread.isAdmin) && (
                <button
                  type="button"
                  className="kchat-action-row"
                  onClick={() => {
                    const tid = openThread.id;
                    const mid = target.id;
                    setActionMsgId(null);
                    if (openThread.isGlobalSquare) {
                      void squarePinMessage(mid).then((res) => {
                        if (res.ok) {
                          onToast?.(res.pinned ? 'Message pinned in The Square' : 'Message unpinned');
                          onRefreshChats?.();
                        } else {
                          onToast?.(res.error || 'Could not update pin');
                        }
                      });
                    } else {
                      onTogglePinMessage?.(tid, mid);
                    }
                  }}
                >
                  <PushPin size={17} weight={pinnedIdSet.has(target.id) ? 'fill' : 'regular'} color={pinnedIdSet.has(target.id) ? 'var(--brand)' : undefined} />
                  {pinnedIdSet.has(target.id) ? 'Unpin message' : 'Pin message'}
                </button>
                )}
                {openThread.isGlobalSquare && openThread.isAdmin && !isMine && (
                  <>
                    <button
                      type="button"
                      className="kchat-action-row danger"
                      onClick={() => {
                        const mid = target.id;
                        setActionMsgId(null);
                        void squareDeleteMessage(mid).then((res) => {
                          if (res.ok) {
                            onToast?.('Message deleted');
                            onRefreshChats?.();
                          } else {
                            onToast?.(res.error || 'Could not delete message');
                          }
                        });
                      }}
                    >
                      <Trash size={17} /> Delete message (Mod)
                    </button>
                    {target.senderId && (
                      <>
                        <button
                          type="button"
                          className="kchat-action-row"
                          onClick={() => {
                            const sid = target.senderId!;
                            setActionMsgId(null);
                            void manageSquareMember({ targetUserId: sid, action: 'mute', durationMinutes: 60 }).then((res) => {
                              onToast?.(res.ok ? `Timed out ${targetAuthor} for 1h` : (res.error || 'Could not time out'));
                              if (res.ok) onRefreshChats?.();
                            });
                          }}
                        >
                          <SpeakerSlash size={17} /> Timeout 1h
                        </button>
                        <button
                          type="button"
                          className="kchat-action-row danger"
                          onClick={() => {
                            const sid = target.senderId!;
                            setActionMsgId(null);
                            const reason = window.prompt(`Reason for banning ${targetAuthor} from The Square:`, 'Violation of room guidelines');
                            if (reason === null) return;
                            void manageSquareMember({ targetUserId: sid, action: 'ban', reason }).then((res) => {
                              onToast?.(res.ok ? `${targetAuthor} removed & banned` : (res.error || 'Could not ban user'));
                              if (res.ok) onRefreshChats?.();
                            });
                          }}
                        >
                          <Prohibit size={17} /> Remove &amp; Ban
                        </button>
                      </>
                    )}
                  </>
                )}
                {openThread.type === 'group' && isMine && (
                  <button
                    type="button"
                    className="kchat-action-row"
                    onClick={() => {
                      setSeenByMsg(target);
                      setActionMsgId(null);
                    }}
                  >
                    <Checks size={17} weight="bold" color="var(--brand)" /> Message info · Seen by
                  </button>
                )}
                {!target.isVoiceNote && (
                  <button
                    type="button"
                    className="kchat-action-row"
                    onClick={() => {
                      navigator.clipboard?.writeText(target.text).catch(() => {});
                      onToast?.('Copied message');
                      setActionMsgId(null);
                    }}
                  >
                    <Copy size={17} /> Copy text
                  </button>
                )}
                {isMine && !target.isVoiceNote && isWithinEditWindow(target.createdAtIso, nowTick) && (
                  <button
                    type="button"
                    className="kchat-action-row"
                    onClick={() => {
                      setReplyTarget(null);
                      setEditingMsg({ id: target.id, text: target.text });
                      setDraft(target.text);
                      setActionMsgId(null);
                    }}
                  >
                    <PencilSimpleLine size={17} /> Edit message
                  </button>
                )}
                {isMine && (
                  <button
                    type="button"
                    className="kchat-action-row danger"
                    onClick={() => {
                      onUnsendMessage?.(openThread.id, target.id);
                      setActionMsgId(null);
                    }}
                  >
                    <Trash size={17} /> Unsend
                  </button>
                )}
              </div>
            </div>
          );
        })()}

        {isRecordingVoice ? (
          <div className="kchat-composer">
            <button type="button" className="kchat-comp-circle" onClick={() => { void finishVoiceRecording(true); }} aria-label="Cancel recording" style={{ color: 'var(--crimson, #EF4444)' }}>
              <X size={17} weight="bold" />
            </button>
            <div className="kchat-comp-input-wrap" style={{ justifyContent: 'flex-start', gap: 8 }}>
              <span className="live-dot" style={{ width: 8, height: 8 }} />
              <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)' }}>
                Recording {Math.floor(recSecs / 60)}:{String(recSecs % 60).padStart(2, '0')}
              </strong>
            </div>
            <button type="button" className="kchat-comp-circle send" onClick={() => { void finishVoiceRecording(false); }} aria-label="Send voice note">
              <PaperPlaneRight size={17} weight="fill" />
            </button>
          </div>
        ) : (
        <>
        {draftFetchingPreview && !draftLinkPreview && !stagedMedia && !editingMsg && (
          <div style={{ padding: '6px 14px 0', fontSize: 11.5, color: 'var(--ink-muted)' }}>Loading link preview...</div>
        )}
        {draftLinkPreview && !stagedMedia && !editingMsg && (
          <div style={{ padding: '4px 14px 6px' }}>
            <LinkPreviewCard
              preview={draftLinkPreview}
              compact
              onRemove={() => {
                const typed = extractFirstUrl(draft);
                setDraftDismissedUrls((prev) => {
                  const next = new Set(prev);
                  next.add(draftLinkPreview.url);
                  if (typed) next.add(typed);
                  return next;
                });
                setDraftLinkPreview(null);
              }}
            />
          </div>
        )}
        {stagedMedia && (
          <div style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '8px 14px', background: 'var(--bg-subtle)', borderTop: '1px solid var(--border-hairline)' }}>
            <div style={{ position: 'relative', width: 46, height: 46, borderRadius: 10, overflow: 'hidden', background: '#000', flexShrink: 0 }}>
              {stagedMedia.kind === 'video' ? (
                <video src={`${stagedMedia.previewUrl}#t=0.3`} muted playsInline style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
              ) : (
                <img src={stagedMedia.previewUrl} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
              )}
              {stagedMedia.kind === 'video' && (
                <span style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', background: 'rgba(0,0,0,0.35)' }}>
                  <Play size={14} weight="fill" color="#fff" />
                </span>
              )}
            </div>
            <div style={{ flex: 1, minWidth: 0 }}>
              <strong style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 13 }}>
                {stagedMedia.kind === 'video' ? 'Video ready' : 'Photo ready'}
                <span style={{ fontSize: 9.5, fontWeight: 800, padding: '1px 5px', borderRadius: 5, background: 'rgba(255,90,54,0.16)', color: '#FF5A36' }}>HD</span>
              </strong>
              <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>Add a caption below or tap send</span>
            </div>
            <button
              type="button"
              onClick={() => { URL.revokeObjectURL(stagedMedia.previewUrl); setStagedMedia(null); }}
              aria-label="Remove media"
              style={{ width: 28, height: 28, borderRadius: '50%', background: 'var(--bg-card)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}
            >
              <X size={12} weight="bold" />
            </button>
          </div>
        )}
        {openThread?.isGlobalSquare && !openThread.isAdmin && openThread.isReadOnly ? (
          <div className="kchat-composer" style={{ justifyContent: 'center', gap: 8, color: 'var(--ink-muted)', fontSize: 13, fontWeight: 600 }}>
            <LockSimple size={15} weight="fill" />
            <span>The Square is currently read-only. Only admins can post.</span>
          </div>
        ) : openThread?.isGlobalSquare && !openThread.isAdmin && openThread.mutedUntil && new Date(openThread.mutedUntil).getTime() > nowTick ? (
          <div className="kchat-composer" style={{ justifyContent: 'center', gap: 8, color: 'var(--crimson)', fontSize: 13, fontWeight: 600 }}>
            <SpeakerSlash size={15} weight="fill" />
            <span>
              Timed out in The Square ({Math.max(1, Math.ceil((new Date(openThread.mutedUntil).getTime() - nowTick) / 60_000))}m remaining)
            </span>
          </div>
        ) : (
        <div className="kchat-composer">
          <button
            type="button"
            className={`kchat-comp-circle ${showAttach ? 'active' : ''}`}
            onClick={() => { setShowAttach((v) => !v); setShowEmoji(false); }}
            aria-label="Attach"
          >
            {showAttach ? <X size={17} weight="bold" /> : <Plus size={17} weight="bold" />}
          </button>
          <div className="kchat-comp-input-wrap">
            <RichEmojiInput
              singleLine
              className="kchat-comp-input"
              placeholder={
                stagedMedia
                  ? 'Add a caption...'
                  : slowModeActiveForMe
                    ? `Slow mode: wait ${slowModeLeft}s...`
                    : openThread
                      ? `Message ${openThread.isGlobalSquare ? openThread.name : openThread.name.split(' ')[0]}`
                      : `Message #${openChannel!.name}`
              }
              value={draft}
              onChange={(next) => {
                setDraft(next);
                notifyTypingActivity(next);
              }}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                  e.preventDefault();
                  if (slowModeActiveForMe) {
                    onToast?.(`Slow mode active. Wait ${slowModeLeft}s.`);
                    return;
                  }
                  if (stagedMedia) void sendStagedMedia();
                  else handleSend();
                }
              }}
            />
            {slowModeActiveForMe && (
              <span style={{ fontSize: 11, fontWeight: 700, color: 'var(--brand)', paddingRight: 4, whiteSpace: 'nowrap' }}>
                {slowModeLeft}s
              </span>
            )}
            {(() => {
              const scq = activeEmojiShortcodeQuery(draft);
              const dmPeerUserId = openThread && openThread.type === 'dm' ? openThread.peerUserId : undefined;
              return scq ? (
                <EmojiShortcodeSuggestions
                  query={scq}
                  dmPeerUserId={dmPeerUserId}
                  onSelect={(em) => setDraft((d) => insertEmojiToken(d, em))}
                />
              ) : null;
            })()}
            {gifEmojiTab && openThread && (
              <GifAndEmojiPicker
                initialTab={gifEmojiTab}
                allowGif={true}
                dmPeerUserId={openThread.type === 'dm' ? openThread.peerUserId : undefined}
                dmPeerLabel={openThread.type === 'dm' ? openThread.name.split(' ')[0] : undefined}
                onSelectGif={(gif) => {
                  onSendRichMessage?.(openThread.id, {
                    text: draft.trim(),
                    mediaUrl: gif.url,
                    mediaType: 'gif',
                  });
                  if (draft.trim()) trackEmojiUsageInText(draft);
                  setDraft('');
                  setGifEmojiTab(null);
                }}
                onSelectSticker={(st) => {
                  onSendRichMessage?.(openThread.id, {
                    text: '',
                    mediaUrl: st.imageUrl,
                    mediaType: 'sticker',
                    attachment: {
                      kind: 'sticker',
                      label: st.title,
                      body: st.packName,
                      postId: st.id,
                      authorHandle: st.creatorHandle,
                      mediaUrl: st.imageUrl,
                    },
                  });
                  setGifEmojiTab(null);
                }}
                onSelectEmoji={(emText) => {
                  setDraft((d) => d + emText);
                  setGifEmojiTab(null);
                }}
                onClose={() => setGifEmojiTab(null)}
                onToast={onToast}
              />
            )}
            {inspectedStickerMsg?.mediaUrl && (
              <StickerInfoModal
                stickerId={inspectedStickerMsg.attachment?.postId}
                imageUrl={inspectedStickerMsg.mediaUrl}
                title={inspectedStickerMsg.attachment?.label || ''}
                packName={inspectedStickerMsg.attachment?.body || 'Kruz Stickers'}
                creatorHandle={inspectedStickerMsg.attachment?.authorHandle}
                onClose={() => setInspectedStickerMsg(null)}
                onToast={onToast}
              />
            )}
            <button
              type="button"
              onClick={() => { setGifEmojiTab('gif'); setShowAttach(false); setShowEmoji(false); }}
              aria-label="Send GIF"
              style={{
                fontSize: 10.5,
                fontWeight: 800,
                padding: '3px 6px',
                borderRadius: 6,
                background: 'var(--bg-card)',
                color: 'var(--ink-secondary)',
                marginRight: 4,
                letterSpacing: '0.03em',
              }}
            >
              GIF
            </button>
            <button
              type="button"
              onClick={() => { setGifEmojiTab('custom'); setShowAttach(false); setShowEmoji(false); }}
              aria-label="Emoji"
              style={{ color: gifEmojiTab ? 'var(--brand)' : 'var(--ink-secondary)', display: 'inline-flex' }}
            >
              <Smiley size={20} />
            </button>
          </div>
          <button
            type="button"
            className={`kchat-comp-circle ${draft.trim() || stagedMedia ? 'send' : ''}`}
            disabled={slowModeActiveForMe}
            onClick={() => {
              if (stagedMedia) void sendStagedMedia();
              else if (draft.trim()) handleSend();
              else void startVoiceRecording();
            }}
            aria-label={draft.trim() || stagedMedia ? 'Send message' : 'Record voice note'}
          >
            {draft.trim() || stagedMedia ? <PaperPlaneRight size={17} weight="fill" /> : <Microphone size={17} weight="fill" />}
          </button>
        </div>
        )}
        </>
        )}

        {showPinnedSheet && openThread && (
          <div className="sheet-backdrop" style={{ zIndex: 260 }} onClick={() => setShowPinnedSheet(false)}>
            <div className="sheet-panel" onClick={(e) => e.stopPropagation()} style={{ padding: '16px 16px calc(18px + var(--safe-bottom))', display: 'flex', flexDirection: 'column', gap: 10, maxHeight: '72vh' }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                <strong style={{ display: 'inline-flex', alignItems: 'center', gap: 7, fontSize: 16.5 }}>
                  <PushPin size={16} weight="fill" color="var(--brand)" /> Pinned messages
                </strong>
                <span style={{ fontSize: 12, fontWeight: 700, color: 'var(--ink-muted)' }}>{pinnedMsgs.length}/{maxPinnedMsgs}</span>
              </div>
              <div style={{ overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 8 }}>
                {pinnedMsgs.length === 0 ? (
                  <div style={{ padding: '16px 4px', fontSize: 13, color: 'var(--ink-muted)' }}>No pinned messages yet.</div>
                ) : pinnedMsgs.map((pm) => (
                  <div
                    key={pm.id}
                    onClick={() => { setShowPinnedSheet(false); jumpToMessage(pm.id); }}
                    style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '10px 12px', borderRadius: 14, background: 'var(--bg-card)', cursor: 'pointer' }}
                  >
                    <span className="kchat-pin-bar" />
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ fontSize: 11.5, fontWeight: 700, color: 'var(--brand)' }}>{pm.senderName || (pm.sender === 'me' ? 'You' : 'Member')}</div>
                      <div style={{ fontSize: 13, color: 'var(--ink-primary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{chatReplyLabel(pm)}</div>
                    </div>
                    <button
                      type="button"
                      onClick={(e) => { e.stopPropagation(); onTogglePinMessage?.(openThread.id, pm.id); }}
                      style={{ padding: '4px 10px', borderRadius: 99, background: 'var(--bg-input)', fontSize: 11.5, fontWeight: 700, color: 'var(--ink-secondary)' }}
                    >
                      Unpin
                    </button>
                  </div>
                ))}
              </div>
            </div>
          </div>
        )}

        {seenByMsg && (
          <div className="sheet-backdrop" style={{ zIndex: 260 }} onClick={() => setSeenByMsg(null)}>
            <div className="sheet-panel" onClick={(e) => e.stopPropagation()} style={{ padding: '16px 16px calc(18px + var(--safe-bottom))', display: 'flex', flexDirection: 'column', gap: 12, maxHeight: '72vh' }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                <strong style={{ fontSize: 17 }}>Message info</strong>
                <button type="button" onClick={() => setSeenByMsg(null)} aria-label="Close"><X size={18} weight="bold" color="var(--ink-muted)" /></button>
              </div>
              <div style={{ padding: '10px 14px', borderRadius: 14, background: 'var(--brand)', color: '#FFFFFF', fontSize: 13.5 }}>
                <div>{chatReplyLabel(seenByMsg)}</div>
                <div style={{ fontSize: 10.5, opacity: 0.78, marginTop: 2 }}>{seenByMsg.time}</div>
              </div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 13.5, fontWeight: 700 }}>
                <Checks size={15} weight="bold" color="var(--brand)" />
                <span>{seenByTotal > 0 ? `Seen by ${seenByReaders.length} of ${seenByTotal}` : `Seen by ${seenByReaders.length}`}</span>
              </div>
              <div style={{ overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 6 }}>
                {seenByLoading ? (
                  <div style={{ fontSize: 13, color: 'var(--ink-muted)', padding: '8px 2px' }}>Checking who has seen this message…</div>
                ) : seenByReaders.length === 0 ? (
                  <div style={{ fontSize: 13, color: 'var(--ink-muted)', padding: '8px 2px' }}>No one has seen this message yet.</div>
                ) : seenByReaders.map((r) => (
                  <button
                    key={r.userId || r.handle}
                    type="button"
                    onClick={() => { setSeenByMsg(null); onOpenProfile?.(r.handle, r.displayName, r.avatarUrl); }}
                    style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '6px 4px', textAlign: 'left', width: '100%' }}
                  >
                    <Avatar initials={r.displayName.slice(0, 2).toUpperCase()} color="#2E323B" src={r.avatarUrl} shape={r.isSquare ? 'square' : 'circle'} size={36} />
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                        <strong style={{ fontSize: 13.5 }}>{r.displayName}</strong>
                        {r.verified && <VerifiedSeal size={12} variant={r.isGov ? 'gov' : r.isSquare ? 'org' : 'premium'} />}
                        {r.affiliatedOrg && <AffiliateBadge orgName={r.affiliatedOrg} avatarUrl={r.affiliatedOrgAvatarUrl} size={12.5} />}
                      </div>
                      <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>@{r.handle}</div>
                    </div>
                    {r.readAt && <span style={{ fontSize: 11, color: 'var(--ink-muted)' }}>{r.readAt}</span>}
                  </button>
                ))}
              </div>
            </div>
          </div>
        )}
      </div>
    );
  }

  return (
    <div className="kchat-empty-detail">
      <div style={{ width: 64, height: 64, borderRadius: 20, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
        <ChatCircleDots size={28} weight="fill" color="var(--brand)" />
      </div>
      <strong style={{ fontSize: 18, fontWeight: 800, color: 'var(--ink-primary)' }}>Select a conversation</strong>
      <span style={{ fontSize: 13.5, color: 'var(--ink-muted)', maxWidth: 280, textAlign: 'center', lineHeight: 1.45 }}>
        Pick a thread on the left to read and reply, or start a new DM or group chat.
      </span>
      <button
        type="button"
        onClick={() => setShowNewSheet(true)}
        style={{ height: 40, padding: '0 20px', borderRadius: 999, background: 'var(--btn-solid-bg)', color: 'var(--btn-solid-ink)', fontSize: 13.5, fontWeight: 700, marginTop: 4 }}
      >
        New message
      </button>
    </div>
  );
  };

  // ─── FULL-WIDTH KRUZ BREATHE MESSAGES HUB (No left vertical server rail!) ───
  const filteredThreads = threads
    .filter((t) => {
      const q = query.trim().toLowerCase();
      const qOk = !q || t.name.toLowerCase().includes(q) || t.subtitle.toLowerCase().includes(q);
      const fOk = dmFilter === 'All' ? true : dmFilter === 'Unread' ? t.unread > 0 : t.type !== 'dm';
      return qOk && fOk;
    })
    .sort((a, b) => {
      const sqDiff = Number(Boolean(b.isGlobalSquare)) - Number(Boolean(a.isGlobalSquare));
      if (sqDiff !== 0) return sqDiff;
      const pinDiff = Number(Boolean(b.pinned)) - Number(Boolean(a.pinned));
      if (pinDiff !== 0) return pinDiff;
      const timeDiff = (b.lastActivityAtMs || 0) - (a.lastActivityAtMs || 0);
      if (timeDiff !== 0) return timeDiff;
      return (b.pinnedAtMs || 0) - (a.pinnedAtMs || 0);
    });
  const activeNow = threads.filter((t) => t.online);
  const totalDmUnread = threads.reduce((acc, t) => acc + t.unread, 0);

  const hasOpenRoom = Boolean(openThread || (activeServer && openChannel));

  return (
    <div className={`kchat-split-shell ${hasOpenRoom ? 'has-room' : ''}`}>
    <div className="kchat-hub kchat-hub-list-pane">
      <div className="kchat-hub-header">
        <span className="kchat-hub-title">Messages</span>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          <button
            type="button"
            className="kchat-new-btn"
            style={{ background: 'rgba(255,79,4,0.14)', color: 'var(--brand)' }}
            onClick={() => setShowCreateGroup(true)}
          >
            <Plus size={13} weight="bold" /> New group
          </button>
          <button
            type="button"
            className="kchat-new-btn"
            onClick={() => setShowNewSheet(true)}
          >
            <Plus size={14} weight="bold" /> New
          </button>
        </div>
      </div>

      {/* Horizontal Kruz Hub Switcher Pills (subtle Discord access) */}
      <div className="kchat-hub-pills h-scroll">
        <button
          type="button"
          className={`kchat-hub-pill ${selectedServerId === 'dm' ? 'active' : ''}`}
          onClick={() => { setSelectedServerId('dm'); setOpenChannelId(null); }}
        >
          <span>Direct</span>
          {totalDmUnread > 0 && <span className="kchat-pill-badge">{totalDmUnread > 99 ? '99+' : totalDmUnread}</span>}
        </button>
        {servers.map((srv) => {
          const active = selectedServerId === srv.id;
          const unread = srv.channels.reduce((a, c) => a + (c.unread ?? 0), 0);
          return (
            <button
              key={srv.id}
              type="button"
              className={`kchat-hub-pill with-avatar ${active ? 'active' : ''}`}
              onClick={() => { setSelectedServerId(srv.id); setOpenChannelId(null); }}
            >
              <Avatar initials={srv.initials} color={srv.color} src={srv.avatarUrl} shape="circle" size={24} />
              <span>{srv.name}</span>
              {unread > 0 && <span className="kchat-pill-dot" />}
            </button>
          );
        })}
        <button
          type="button"
          className="kchat-hub-pill"
          style={{ background: 'var(--bg-subtle)' }}
          onClick={() => setShowJoinSheet(true)}
        >
          <Plus size={13} weight="bold" color="var(--brand)" /> Join
        </button>
      </div>

      {showNewSheet && (
        <div className="sheet-backdrop" style={{ zIndex: 260 }} onClick={() => setShowNewSheet(false)}>
          <div className="sheet-panel" style={{ padding: 20, display: 'flex', flexDirection: 'column', gap: 12 }} onClick={(e) => e.stopPropagation()}>
            <strong style={{ fontSize: 18 }}>New message</strong>
            <button
              type="button"
              onClick={() => { setShowNewSheet(false); setShowCreateGroup(true); }}
              style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: 14, borderRadius: 16, background: 'var(--bg-card)', color: 'var(--ink-primary)', fontWeight: 700, fontSize: 14.5 }}
            >
              <span>Create group chat</span>
              <CaretRight size={14} weight="bold" />
            </button>
            <div className="kchat-search">
              <MagnifyingGlass size={15} weight="bold" color="var(--ink-muted)" />
              <input placeholder="Search @username..." value={dmSearchQuery} onChange={(e) => setDmSearchQuery(e.target.value)} />
            </div>
            {dmUsers.map((u) => (
              <button
                key={u.id}
                type="button"
                onClick={() => { setShowNewSheet(false); onStartDmWithUser?.(u.id, u.name, u.handle); }}
                style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '8px 4px', textAlign: 'left', color: 'var(--ink-primary)' }}
              >
                <Avatar initials={u.name.slice(0, 2).toUpperCase()} color="#2E323B" src={u.avatarUrl} shape={u.avatarShape} size={34} />
                <div>
                  <div style={{ fontSize: 14, fontWeight: 700 }}>{u.name}</div>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>@{u.handle}</div>
                </div>
              </button>
            ))}
          </div>
        </div>
      )}

      {showJoinSheet && (
        <div className="sheet-backdrop" style={{ zIndex: 260 }} onClick={() => setShowJoinSheet(false)}>
          <div className="sheet-panel" style={{ padding: 20, display: 'flex', flexDirection: 'column', gap: 12 }} onClick={(e) => e.stopPropagation()}>
            <strong style={{ fontSize: 18 }}>Join a group chat</strong>
            <div style={{ display: 'flex', gap: 8 }}>
              <input
                className="edit-field-input"
                style={{ flex: 1, height: 42, padding: '0 12px', borderRadius: 12, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}
                placeholder="Invite code (e.g. KRZ-7X2M)"
                value={inviteCodeDraft}
                onChange={(e) => setInviteCodeDraft(e.target.value.toUpperCase().slice(0, 12))}
              />
              <button
                type="button"
                className="composer-cta"
                disabled={inviteCodeDraft.trim().length < 4}
                onClick={() => { onJoinGroupByCode?.(inviteCodeDraft.trim()); setInviteCodeDraft(''); setShowJoinSheet(false); }}
              >
                Join
              </button>
            </div>
            <div className="kchat-search">
              <MagnifyingGlass size={15} weight="bold" color="var(--ink-muted)" />
              <input placeholder="Search public groups..." value={discoverQuery} onChange={(e) => setDiscoverQuery(e.target.value)} />
            </div>
            {discoverGroups.length === 0 ? (
              <div style={{ fontSize: 13, color: 'var(--ink-muted)', padding: '10px 4px' }}>No public groups yet.</div>
            ) : discoverGroups.map((g) => (
              <div key={g.id} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: 12, borderRadius: 14, background: 'var(--bg-card)' }}>
                <div>
                  <div style={{ fontSize: 14, fontWeight: 700 }}>{g.name}</div>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{g.memberCount} members</div>
                </div>
                <button type="button" className="composer-cta" onClick={() => { onJoinPublicGroup?.(g); setShowJoinSheet(false); }}>Join</button>
              </div>
            ))}
          </div>
        </div>
      )}

      {selectedServerId === 'dm' ? (
        <div className="kchat-scroll-body">
          <div className="kchat-search">
            <MagnifyingGlass size={16} weight="bold" color="var(--ink-muted)" />
            <input
              type="text"
              placeholder="Search conversations..."
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          </div>

          {activeNow.length > 0 && (
            <div className="kchat-active-row h-scroll">
              {activeNow.map((t) => (
                <button
                  key={t.id}
                  type="button"
                  className="kchat-active-item"
                  onClick={() => { onMarkRead(t.id); setRoomOpen(t.id, null); }}
                >
                  <div style={{ position: 'relative' }}>
                    <Avatar initials={t.initials} color={t.accentColor} src={t.avatarUrl} shape="circle" size={50} />
                    <span className="kchat-online-dot lg" />
                  </div>
                  <span>{t.name.split(' ')[0]}</span>
                </button>
              ))}
            </div>
          )}

          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            {(['All', 'Unread', 'Groups', 'Requests'] as const).map((m) => {
              const count = m === 'Unread'
                ? threads.filter((t) => t.unread > 0).length
                : m === 'Groups'
                  ? threads.filter((t) => t.type !== 'dm').length
                  : m === 'Requests'
                    ? pendingRequests.length
                    : 0;
              return (
                <button
                  key={m}
                  type="button"
                  className={`kchat-filter-pill ${dmFilter === m ? 'active' : ''}`}
                  onClick={() => setDmFilter(m)}
                  style={{ display: 'inline-flex', alignItems: 'center', gap: 5 }}
                >
                  <span>{m}</span>
                  {count > 0 && (
                    <span style={{ fontSize: 11.5, fontWeight: 700, opacity: dmFilter === m ? 0.85 : 0.72 }}>
                      {count > 99 ? '99+' : count}
                    </span>
                  )}
                </button>
              );
            })}
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            {dmFilter === 'Requests' ? (
              !requestsLoaded && pendingRequests.length === 0 ? (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                  {[0, 1, 2].map((i) => <ChatRowSkeleton key={i} isGroup={false} />)}
                </div>
              ) : pendingRequests.length === 0 ? (
                <div style={{ textAlign: 'center', padding: '32px 16px', color: 'var(--ink-muted)' }}>
                  <div style={{ fontSize: 15.5, fontWeight: 800, color: 'var(--ink-primary)', marginBottom: 6 }}>
                    No message requests
                  </div>
                  <div style={{ fontSize: 13 }}>
                    Messages from people you don&apos;t follow appear here for you to review first.
                  </div>
                </div>
              ) : (
                pendingRequests.map((req) => {
                  const reasonLabel =
                    req.dm_request_reason === 'campus_match'
                      ? req.campus ? `Same campus · ${req.campus}` : 'Same campus'
                      : req.dm_request_reason === 'verified_sender'
                        ? 'Verified account'
                        : req.dm_request_reason === 'subscriber'
                          ? 'Subscriber'
                          : 'Not following';
                  const ageLabel = req.account_age_days < 1 ? 'New today' : `Joined ${req.account_age_days}d ago`;
                  const busy = requestBusyId === req.conversation_id;
                  const act = async (action: 'accept' | 'decline' | 'block', okMsg: string) => {
                    setRequestBusyId(req.conversation_id);
                    const res = await respondToMessageRequest(req.conversation_id, action);
                    setRequestBusyId(null);
                    if (res.ok) {
                      setPendingRequests((prev) => prev.filter((x) => x.conversation_id !== req.conversation_id));
                      onToast?.(okMsg);
                    } else {
                      onToast?.(friendlyError(res.error));
                    }
                  };
                  return (
                    <div
                      key={req.conversation_id}
                      style={{
                        background: 'var(--bg-card)',
                        border: '1px solid var(--border-hairline)',
                        borderRadius: 16,
                        padding: 14,
                        display: 'flex',
                        flexDirection: 'column',
                        gap: 10,
                      }}
                    >
                      <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                        <Avatar
                          initials={req.display_name.slice(0, 1).toUpperCase()}
                          color="var(--brand)"
                          src={req.avatar_url}
                          shape={req.account_tier.startsWith('org_') ? 'square' : 'circle'}
                          size={44}
                        />
                        <div style={{ minWidth: 0, flex: 1 }}>
                          <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                            <strong style={{ fontSize: 14.5, color: 'var(--ink-primary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                              {req.display_name}
                            </strong>
                            {req.verified && (
                              <VerifiedSeal
                                size={13}
                                variant={req.account_tier === 'gov_school' ? 'gov' : req.account_tier.startsWith('org_') ? 'org' : 'premium'}
                              />
                            )}
                          </div>
                          <div style={{ fontSize: 11.5, color: 'var(--ink-muted)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                            @{req.handle} · {reasonLabel} · {ageLabel}
                          </div>
                        </div>
                      </div>
                      <div style={{ fontSize: 13.5, color: 'var(--ink-secondary)', lineHeight: 1.4 }}>
                        {(() => {
                          const gm = parseGameInviteMarker(req.last_message_body || '');
                          if (!gm) return req.last_message_body;
                          const label = KRUZ_GAMES.find((g) => g.id === gm.gameType)?.label || 'Campus Game';
                          return `Challenged you to ${label}`;
                        })()}
                      </div>
                      <div style={{ display: 'flex', gap: 8 }}>
                        <button
                          type="button"
                          disabled={busy}
                          onClick={() => act('accept', 'Message request accepted')}
                          style={{ height: 32, padding: '0 16px', borderRadius: 99, background: 'var(--btn-solid-bg)', color: 'var(--btn-solid-ink)', fontSize: 12.5, fontWeight: 700 }}
                        >
                          Accept
                        </button>
                        <button
                          type="button"
                          disabled={busy}
                          onClick={() => act('decline', 'Request deleted')}
                          style={{ height: 32, padding: '0 16px', borderRadius: 99, background: 'var(--bg-subtle)', color: 'var(--ink-primary)', fontSize: 12.5, fontWeight: 600 }}
                        >
                          Delete
                        </button>
                        <button
                          type="button"
                          disabled={busy}
                          onClick={() => act('block', `Blocked @${req.handle}`)}
                          style={{ height: 32, padding: '0 16px', borderRadius: 99, background: 'var(--bg-subtle)', color: '#FF4F04', fontSize: 12.5, fontWeight: 600 }}
                        >
                          Block
                        </button>
                      </div>
                    </div>
                  );
                })
              )
            ) : isLoading && filteredThreads.length === 0 ? (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                {[0, 1, 2, 3, 4, 5].map((i) => <ChatRowSkeleton key={i} isGroup={i === 1 || i === 4} />)}
              </div>
            ) : filteredThreads.length === 0 ? (
              <div style={{ padding: '44px 24px', textAlign: 'center', color: 'var(--ink-muted)', fontSize: 13.5, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 8 }}>
                <strong style={{ color: 'var(--ink-primary)', fontSize: 16 }}>
                  {dmFilter === 'Groups' ? 'No group chats yet' : 'No messages yet'}
                </strong>
                <span>Start a direct message, create a group chat, or join with an invite code.</span>
                <div style={{ display: 'flex', gap: 10, marginTop: 8 }}>
                  <button
                    type="button"
                    onClick={() => setShowCreateGroup(true)}
                    style={{ height: 38, padding: '0 18px', borderRadius: 99, background: 'var(--btn-solid-bg)', color: 'var(--btn-solid-ink)', fontSize: 13, fontWeight: 700 }}
                  >
                    Create group chat
                  </button>
                  <button
                    type="button"
                    onClick={() => setShowJoinSheet(true)}
                    style={{ height: 38, padding: '0 18px', borderRadius: 99, background: 'var(--bg-card)', color: 'var(--ink-primary)', fontSize: 13, fontWeight: 700 }}
                  >
                    Join group
                  </button>
                </div>
              </div>
            ) : filteredThreads.map((t) => (
              <div
                key={t.id}
                role="button"
                tabIndex={0}
                className="kchat-thread-card"
                onClick={() => {
                  if (threadLongPressFiredRef.current) {
                    threadLongPressFiredRef.current = false;
                    return;
                  }
                  onMarkRead(t.id);
                  setRoomOpen(t.id, null);
                }}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    onMarkRead(t.id);
                    setRoomOpen(t.id, null);
                  }
                }}
                onContextMenu={(e) => { e.preventDefault(); setInboxActionThread(t); }}
                onPointerDown={(e) => {
                  if (e.pointerType === 'mouse' && e.button !== 0) return;
                  threadLongPressFiredRef.current = false;
                  if (threadLongPressTimerRef.current !== null) window.clearTimeout(threadLongPressTimerRef.current);
                  threadLongPressTimerRef.current = window.setTimeout(() => {
                    threadLongPressFiredRef.current = true;
                    setInboxActionThread(t);
                  }, 520);
                }}
                onPointerUp={() => {
                  if (threadLongPressTimerRef.current !== null) {
                    window.clearTimeout(threadLongPressTimerRef.current);
                    threadLongPressTimerRef.current = null;
                  }
                }}
                onPointerCancel={() => {
                  if (threadLongPressTimerRef.current !== null) {
                    window.clearTimeout(threadLongPressTimerRef.current);
                    threadLongPressTimerRef.current = null;
                  }
                }}
                onPointerLeave={() => {
                  if (threadLongPressTimerRef.current !== null) {
                    window.clearTimeout(threadLongPressTimerRef.current);
                    threadLongPressTimerRef.current = null;
                  }
                }}
              >
                <div style={{ position: 'relative', flexShrink: 0 }}>
                  <Avatar initials={t.initials} color={t.accentColor} src={t.avatarUrl} shape={t.avatarShape} size={46} />
                  {t.online && <span className="kchat-online-dot on-card" />}
                </div>
                <div className="kchat-thread-mid">
                  <div className="kchat-thread-top">
                    <strong className="kchat-thread-name">{t.name}</strong>
                    {t.isGlobalSquare && (
                      <span style={{ fontSize: 10, fontWeight: 800, color: 'var(--brand)', background: 'rgba(255,79,4,0.14)', padding: '1px 6px', borderRadius: 999 }}>
                        Global
                      </span>
                    )}
                    {t.isGlobalSquare && t.isReadOnly && (
                      <LockSimple size={11} weight="fill" color="var(--ink-muted)" />
                    )}
                    {t.verified && <VerifiedSeal size={13} variant={t.avatarShape === 'square' ? 'org' : 'premium'} />}
                    {t.affiliatedOrg && <AffiliateBadge orgName={t.affiliatedOrg} avatarUrl={t.affiliatedOrgAvatarUrl} size={13.5} />}
                    {t.encrypted && <LockSimple size={11} weight="fill" color="var(--ink-muted)" />}
                  </div>
                  <div className={`kchat-thread-sub ${t.unread > 0 ? 'unread' : ''}`}><RichText text={formatGamePreview(t.subtitle)} /></div>
                </div>
                <div className="kchat-thread-right">
                  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                    {t.pinned && <PushPin size={11} weight="fill" color="var(--brand)" />}
                    <span className={`kchat-thread-time ${t.unread > 0 ? 'unread' : ''}`}>{t.lastTime}</span>
                    <button
                      type="button"
                      aria-label={`More actions for ${t.name}`}
                      onClick={(e) => {
                        e.stopPropagation();
                        setInboxActionThread(t);
                      }}
                      style={{
                        display: 'inline-flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        width: 28,
                        height: 28,
                        borderRadius: '50%',
                        color: 'var(--ink-muted)',
                      }}
                    >
                      <DotsThree size={18} weight="bold" />
                    </button>
                  </span>
                  {t.unread > 0 && <span className="kchat-unread-pill">{t.unread > 99 ? '99+' : t.unread}</span>}
                </div>
              </div>
            ))}
          </div>
        </div>
      ) : activeServer ? (
        <div className="kchat-scroll-body">
          <div className="kchat-server-hero">
            <Avatar initials={activeServer.initials} color={activeServer.color} src={activeServer.avatarUrl} shape="square" size={46} />
            <div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                <strong style={{ fontSize: 17, fontWeight: 800 }}>{activeServer.name}</strong>
                {activeServer.verifiedOrg && <VerifiedSeal size={14} variant="org" />}
              </div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 12.5, color: 'var(--ink-muted)', marginTop: 2 }}>
                <span style={{ width: 7, height: 7, borderRadius: '50%', background: 'var(--emerald)' }} />
                {activeServer.onlineCount} online · {activeServer.memberCount} members
              </div>
            </div>
          </div>

          <div className="kchat-section-card">
            <button type="button" className="kchat-section-head" onClick={() => setShowTextCh((v) => !v)}>
              {showTextCh ? <CaretDown size={12} weight="bold" /> : <CaretRight size={12} weight="bold" />}
              <span>CHANNELS</span>
            </button>
            {showTextCh && activeServer.channels.filter((c) => c.type !== 'voice').map((ch) => (
              <button key={ch.id} type="button" className="kchat-ch-row" onClick={() => setRoomOpen(null, ch.id)}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
                  <Hash size={17} color={(ch.unread ?? 0) > 0 ? 'var(--brand)' : 'var(--ink-muted)'} />
                  <div style={{ textAlign: 'left', minWidth: 0 }}>
                    <div style={{ fontSize: 14, fontWeight: (ch.unread ?? 0) > 0 ? 700 : 600, color: 'var(--ink-primary)' }}>{ch.name}</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-muted)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{ch.topic}</div>
                  </div>
                </div>
                {(ch.unread ?? 0) > 0 && <span className="kchat-unread-pill">{ch.unread}</span>}
              </button>
            ))}
          </div>

          {activeServer.channels.some((c) => c.type === 'voice') && (
            <div className="kchat-section-card">
              <button type="button" className="kchat-section-head" onClick={() => setShowVoiceCh((v) => !v)}>
                {showVoiceCh ? <CaretDown size={12} weight="bold" /> : <CaretRight size={12} weight="bold" />}
                <span>VOICE LOUNGES</span>
              </button>
              {showVoiceCh && activeServer.channels.filter((c) => c.type === 'voice').map((ch) => (
                <div key={ch.id} className="kchat-ch-row">
                  <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                    <SpeakerSimpleHigh size={17} color="var(--emerald)" />
                    <span style={{ fontSize: 14, fontWeight: 600 }}>{ch.name}</span>
                  </div>
                  <span style={{ fontSize: 12, fontWeight: 600, color: 'var(--emerald)' }}>{ch.activeCount} live</span>
                </div>
              ))}
            </div>
          )}
        </div>
      ) : null}

      {inboxActionThread && (
        <div className="sheet-backdrop" style={{ zIndex: 260 }} onClick={() => setInboxActionThread(null)}>
          <div className="sheet-panel" onClick={(e) => e.stopPropagation()} style={{ padding: '16px 16px calc(20px + var(--safe-bottom))', display: 'flex', flexDirection: 'column', gap: 8 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 4 }}>
              <Avatar initials={inboxActionThread.initials} color={inboxActionThread.accentColor} src={inboxActionThread.avatarUrl} shape={inboxActionThread.avatarShape} size={38} />
              <div style={{ minWidth: 0 }}>
                <strong style={{ fontSize: 15.5 }}>{inboxActionThread.name}</strong>
                <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
                  {threads.filter((x) => x.pinned).length}/{maxPinnedChatsForTier(currentUserTier)} chats pinned
                </div>
              </div>
            </div>
            {!inboxActionThread.isGlobalSquare && (
            <button
              type="button"
              onClick={() => { const id = inboxActionThread.id; setInboxActionThread(null); onTogglePinThread?.(id); }}
              style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '12px 14px', borderRadius: 14, background: 'var(--bg-card)', fontSize: 14.5, fontWeight: 600 }}
            >
              <span>{inboxActionThread.pinned ? 'Unpin chat' : 'Pin chat'}</span>
              <PushPin size={16} weight={inboxActionThread.pinned ? 'fill' : 'regular'} color={inboxActionThread.pinned ? 'var(--brand)' : undefined} />
            </button>
            )}
            <button
              type="button"
              onClick={() => { const id = inboxActionThread.id; setInboxActionThread(null); onMarkUnread?.(id); }}
              style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '12px 14px', borderRadius: 14, background: 'var(--bg-card)', fontSize: 14.5, fontWeight: 600 }}
            >
              <span>Mark as unread</span>
              <ChatCircleDots size={16} />
            </button>
            {!inboxActionThread.isGlobalSquare && (
            <button
              type="button"
              onClick={() => {
                const t = inboxActionThread;
                setInboxActionThread(null);
                if (t.type === 'group') onLeaveGroup?.(t.id);
                else onDeleteThread?.(t.id);
              }}
              style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '12px 14px', borderRadius: 14, background: 'var(--bg-card)', color: 'var(--crimson)', fontSize: 14.5, fontWeight: 600 }}
            >
              <span>{inboxActionThread.type === 'group' ? 'Leave group' : 'Delete chat'}</span>
              <Trash size={16} />
            </button>
            )}
          </div>
        </div>
      )}
      {showSquareManage && (
        <SquareManageSheet
          authUserId={authUserId}
          onClose={() => setShowSquareManage(false)}
          onUpdated={() => onRefreshChats?.()}
          onToast={onToast}
        />
      )}
      {showGamesHub && (
        <GamesHubModal
          campus={campus}
          currentUserId={authUserId || ''}
          conversationId={openThread?.id || null}
          onOpenGame={(sid) => {
            setShowGamesHub(false);
            setActiveGameSessionId(sid);
          }}
          onClose={() => setShowGamesHub(false)}
          onToast={(m) => onToast?.(m)}
        />
      )}
      {activeGameSessionId && (
        <GameBoardModal
          sessionId={activeGameSessionId}
          currentUserId={authUserId || ''}
          onClose={() => setActiveGameSessionId(null)}
          onToast={(m) => onToast?.(m)}
        />
      )}
      {showArCamera && (
        <KruzCameraModal
          onCapture={({ file, previewUrl, type }) => {
            setStagedMedia({ file, previewUrl, kind: type === 'video' ? 'video' : 'image' });
            setShowArCamera(false);
          }}
          onClose={() => setShowArCamera(false)}
          onToast={onToast}
        />
      )}
    </div>
    <div className="kchat-hub-detail-pane">
      {renderDetailPane()}
    </div>
    </div>
  );
}
