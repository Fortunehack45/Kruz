import { useEffect, useRef, useState } from 'react';
import {
  At,
  Broadcast,
  CalendarBlank,
  Camera,
  CameraRotate,
  CaretDown,
  ChartBar,
  Check,
  EyeSlash,
  Globe,
  Hash,
  Image as ImageIcon,
  MapPin,
  MusicNotes,
  SealCheck,
  SlidersHorizontal,
  Smiley,
  Timer,
  Users,
  VideoCamera,
  X,
} from '@phosphor-icons/react';
import type { CommunityFlair, CommunityItem, PostDraftItem, PostMediaItem, PulsePost, ScheduledPostItem, UserProfile } from '../types';
import { listCommunityFlairs } from '../services/kruzApi';
import { FlairPickerModal, FlairPill, ManageCommunityFlairsModal } from './CommunityFlairModals';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';
import { MediaGrid } from './MediaGrid';
import { LinkPreviewCard } from './LinkPreviewCard';
import { extractFirstUrl, fetchLinkPreviewClient, shouldAutoFetchPreview, type LinkPreviewData } from '../utils/linkPreview';
import { activeMentionQuery, insertMentionHandle, MentionSuggestions } from './RichText';
import { EmojiShortcodeSuggestions, GifAndEmojiPicker } from './GifAndEmojiPicker';
import { RichEmojiInput } from './RichEmojiInput';
import { activeEmojiShortcodeQuery, insertEmojiToken, trackEmojiUsageInText } from '../services/customEmojiStore';
import { useDraggableSheet } from './useDraggableSheet';
import { KruzCameraModal } from './KruzCameraModal';

type ComposeMode = 'post' | 'reel' | 'squad';

const SOUNDS = [
  'Original audio',
  'Ambient Lo-Fi',
  'Afro Instrumental',
];

const COMMUNITIES: { id: string; label: string; bg: string; mono: string }[] = [];

interface ComposeThreadDraft {
  id: string;
  text: string;
  mediaItems: PostMediaItem[];
}

interface ComposeModalProps {
  initialMode?: ComposeMode;
  quotedPost?: PulsePost | null;
  initialDraft?: PostDraftItem | null;
  editingScheduled?: ScheduledPostItem | null;
  initialOpenSchedule?: boolean;
  initialText?: string;
  draftsCount?: number;
  scheduledCount?: number;
  communities?: CommunityItem[];
  user: UserProfile;
  campus: string;
  onCreatePulse: (
    body: string,
    options?: {
      pollOptions?: string[];
      imageUrl?: string;
      mediaItems?: PostMediaItem[];
      topic?: string;
      replyPolicy?: 'everyone' | 'following' | 'verified' | 'mentioned';
      scheduledForIso?: string | null;
      extraThreadReplies?: { text: string; imageUrl?: string; mediaItems?: PostMediaItem[] }[];
      quotedPost?: PulsePost['quotedPost'];
      linkPreview?: LinkPreviewData | null;
    },
  ) => void;
  onCreateReel: (caption: string, soundTitle: string, posterUrl: string, isLivePk: boolean, scheduledForIso?: string | null) => void;
  onCreateSquad: (community: string, color: string, title: string, body: string, flair: string, maskMode: boolean, imageUrl?: string, mediaItems?: PostMediaItem[], scheduledForIso?: string | null, flairId?: string | null, linkPreview?: LinkPreviewData | null) => void;
  onSaveDraft?: (draft: Partial<PostDraftItem> & { id?: string }) => Promise<PostDraftItem | null> | void;
  onUpdateScheduled?: (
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
      flairId?: string | null;
      linkPreviewJson?: LinkPreviewData | null;
      clearLinkPreview?: boolean;
      threadItems?: Array<{ id?: string; text: string; media_items: PostMediaItem[] }> | null;
    },
  ) => Promise<void> | void;
  onOpenDraftsManager?: () => void;
  onOpenCreateSpace?: () => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}

function toLocalDtInput(iso?: string | null): string {
  const d = iso ? new Date(iso) : new Date(Date.now() + 3600_000);
  if (Number.isNaN(d.getTime())) return '';
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/** Clean X-style Post / Quote / Reel / Squad composer. */
export function ComposeModal({
  initialMode = 'post',
  quotedPost = null,
  initialDraft = null,
  editingScheduled = null,
  initialOpenSchedule = false,
  initialText = '',
  draftsCount = 0,
  scheduledCount = 0,
  communities = [],
  user,
  campus,
  onCreatePulse,
  onCreateReel,
  onCreateSquad,
  onSaveDraft,
  onUpdateScheduled,
  onOpenDraftsManager,
  onOpenCreateSpace,
  onClose,
  onToast,
}: ComposeModalProps) {
  const resolvedInitMode: ComposeMode = quotedPost
    ? 'post'
    : editingScheduled
      ? (editingScheduled.kind === 'squad' ? 'squad' : editingScheduled.kind === 'reel' ? 'reel' : 'post')
      : initialDraft
        ? (initialDraft.kind === 'squad' ? 'squad' : initialDraft.kind === 'reel' ? 'reel' : 'post')
        : initialMode;
  const [mode, setMode] = useState<ComposeMode>(resolvedInitMode);

  // Post state
  const [replyPolicy, setReplyPolicy] = useState<'everyone' | 'following' | 'verified' | 'mentioned'>(
    (initialDraft?.reply_policy || editingScheduled?.reply_policy || 'everyone') as 'everyone' | 'following' | 'verified' | 'mentioned',
  );
  const [showReplyPolicySheet, setShowReplyPolicySheet] = useState(false);
  const [threadItems, setThreadItems] = useState<ComposeThreadDraft[]>(() => {
    if (initialDraft && initialDraft.kind === 'pulse' && initialDraft.thread_items_json?.length) {
      return initialDraft.thread_items_json.map((it, idx) => ({
        id: `t-d-${idx}`,
        text: it.text || '',
        mediaItems: Array.isArray(it.media_items) ? it.media_items : [],
      }));
    }
    if (editingScheduled && editingScheduled.kind === 'pulse') {
      if (editingScheduled.thread_items?.length) {
        return editingScheduled.thread_items.map((it, idx) => ({
          id: it.id || `t-sched-${idx}`,
          text: it.text || '',
          mediaItems: Array.isArray(it.media_items) ? it.media_items : [],
        }));
      }
      return [{ id: editingScheduled.id || 't-sched-0', text: editingScheduled.body || '', mediaItems: editingScheduled.media_json || [] }];
    }
    return [{ id: 't-0', text: initialText || '', mediaItems: [] }];
  });
  const [activeThreadIdx, setActiveThreadIdx] = useState(0);
  const [showGallery, setShowGallery] = useState(false);
  const [showArCamera, setShowArCamera] = useState(false);
  const [gifEmojiTab, setGifEmojiTab] = useState<'gif' | 'custom' | 'emoji' | null>(null);
  const [mediaTrayTab, setMediaTrayTab] = useState<'photos' | 'videos'>('photos');
  const [addPoll, setAddPoll] = useState(Boolean(initialDraft?.poll_json?.options?.length || editingScheduled?.poll_json?.options?.length));
  const [pollOpts, setPollOpts] = useState<string[]>(() => {
    const rawOpts = initialDraft?.poll_json?.options || editingScheduled?.poll_json?.options;
    if (Array.isArray(rawOpts) && rawOpts.length >= 2) {
      return rawOpts.map((o: any) => String(o.label || o || ''));
    }
    return ['', ''];
  });
  const [pollDays, setPollDays] = useState(1);
  const [pollHours, setPollHours] = useState(0);
  const [pollMinutes, setPollMinutes] = useState(0);
  const [locationTag, setLocationTag] = useState<string | null>(initialDraft?.location_tag ?? null);
  const [showScheduleSheet, setShowScheduleSheet] = useState(initialOpenSchedule);
  const [schedIso, setSchedIso] = useState<string | null>(
    editingScheduled?.scheduled_for || initialDraft?.scheduled_for || null,
  );
  const [schedDtInput, setSchedDtInput] = useState<string>(() =>
    toLocalDtInput(editingScheduled?.scheduled_for || initialDraft?.scheduled_for),
  );
  const [draftReminderIso, setDraftReminderIso] = useState<string | null>(initialDraft?.reminder_at ?? null);
  const [scheduled, setScheduled] = useState<string | null>(() => {
    const iso = editingScheduled?.scheduled_for || initialDraft?.scheduled_for;
    if (!iso) return null;
    const d = new Date(iso);
    return Number.isNaN(d.getTime()) ? null : d.toLocaleString([], { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' });
  });
  const [linkPreview, setLinkPreview] = useState<LinkPreviewData | null>(
    () => editingScheduled?.link_preview_json ?? initialDraft?.link_preview_json ?? null,
  );
  const [dismissedPreviewUrls, setDismissedPreviewUrls] = useState<Set<string>>(() => new Set());
  const [fetchingPreview, setFetchingPreview] = useState(false);
  const [savingDraft, setSavingDraft] = useState(false);
  const [showUnsavedDialog, setShowUnsavedDialog] = useState(false);

  // Reel state
  const [soundIdx, setSoundIdx] = useState(() => {
    const st = editingScheduled?.sound_title || initialDraft?.sound_title;
    const idx = st ? SOUNDS.indexOf(st) : -1;
    return idx >= 0 ? idx : 0;
  });
  const [durationMode, setDurationMode] = useState<'15s' | '60s' | 'Photo' | 'Live'>(
    initialDraft?.is_live_pk ? 'Live' : '15s',
  );
  const [speed, setSpeed] = useState<'1x' | '2x'>('1x');
  const [timerOn, setTimerOn] = useState(false);
  const [filterMode, setFilterMode] = useState<'Natural' | 'Warm' | 'Moody'>('Natural');
  const [frontCamera, setFrontCamera] = useState(false);
  const [recording, setRecording] = useState(false);
  const [recPct, setRecPct] = useState(0);
  const [reelReady, setReelReady] = useState(Boolean(
    (initialDraft?.kind === 'reel' && (initialDraft.media_json?.length || initialDraft.thread_items_json?.[0]?.text)) ||
    (editingScheduled?.kind === 'reel'),
  ));
  const [reelCaption, setReelCaption] = useState(
    initialDraft?.kind === 'reel'
      ? (initialDraft.thread_items_json?.[0]?.text || '')
      : editingScheduled?.kind === 'reel'
        ? (editingScheduled.body || '')
        : '',
  );
  const [reelShowEdit, setReelShowEdit] = useState(false);
  const [reelMute, setReelMute] = useState(false);
  const [reelTrimStart, setReelTrimStart] = useState(0);
  const [reelTrimEnd, setReelTrimEnd] = useState(100);
  const [liveCam, setLiveCam] = useState(false);
  const [reelVideoUrl, setReelVideoUrl] = useState(
    initialDraft?.kind === 'reel'
      ? (initialDraft.media_json?.[0]?.url || '')
      : editingScheduled?.kind === 'reel'
        ? (editingScheduled.media_json?.[0]?.url || '')
        : '',
  );
  const objectUrlsRef = useRef<string[]>([]);
  const trackObjectUrl = (url: string) => {
    objectUrlsRef.current.push(url);
    return url;
  };
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const reelRecorderRef = useRef<MediaRecorder | null>(null);
  const reelChunksRef = useRef<Blob[]>([]);
  const photoInputRef = useRef<HTMLInputElement | null>(null);
  const videoInputRef = useRef<HTMLInputElement | null>(null);
  const postTextareaRefs = useRef<(HTMLDivElement | null)[]>([]);
  const focusPostCursor = (idx: number, _pos: number) => {
    window.requestAnimationFrame(() => {
      const el = postTextareaRefs.current[idx];
      if (!el) return;
      el.focus();
      try {
        const sel = window.getSelection();
        if (!sel) return;
        const range = document.createRange();
        range.selectNodeContents(el);
        range.collapse(false);
        sel.removeAllRanges();
        sel.addRange(range);
      } catch {}
    });
  };

  // Squad state
  const [selectedCommSlug, setSelectedCommSlug] = useState<string>(
    initialDraft?.community_slug || editingScheduled?.community_slug || communities[0]?.slug || '',
  );
  useEffect(() => {
    if (!selectedCommSlug && communities.length > 0) {
      setSelectedCommSlug(communities[0].slug);
    } else if (selectedCommSlug && communities.length > 0 && !communities.some((c) => c.slug === selectedCommSlug)) {
      setSelectedCommSlug(communities[0].slug);
    }
  }, [communities, selectedCommSlug]);
  const selectedComm = communities.find((c) => c.slug === selectedCommSlug) || communities[0] || null;
  const [showCommPicker, setShowCommPicker] = useState(false);
  const [squadTitle, setSquadTitle] = useState(
    initialDraft?.kind === 'squad'
      ? (initialDraft.title || '')
      : editingScheduled?.kind === 'squad'
        ? (editingScheduled.title || '')
        : '',
  );
  const [squadBody, setSquadBody] = useState(
    initialDraft?.kind === 'squad'
      ? (initialDraft.thread_items_json?.[0]?.text || '')
      : editingScheduled?.kind === 'squad'
        ? (editingScheduled.body || '')
        : '',
  );
  const [flair, setFlair] = useState(
    initialDraft?.flair || editingScheduled?.flair || '',
  );
  const [selectedFlairId, setSelectedFlairId] = useState<string | null>(
    initialDraft?.flair_id || editingScheduled?.flair_id || null,
  );
  const [commFlairs, setCommFlairs] = useState<CommunityFlair[]>([]);
  const [commRequireFlair, setCommRequireFlair] = useState(false);
  const [commIsMod, setCommIsMod] = useState(false);
  const [showFlairPicker, setShowFlairPicker] = useState(false);
  const [showManageFlairs, setShowManageFlairs] = useState(false);
  const [maskMode, setMaskMode] = useState(
    Boolean(initialDraft?.anonymous_mask || editingScheduled?.anonymous_mask),
  );
  useEffect(() => {
    if (mode !== 'squad' || !selectedCommSlug) return;
    let active = true;
    void listCommunityFlairs(selectedCommSlug).then((res) => {
      if (!active) return;
      if (res.ok) {
        setCommFlairs(res.flairs);
        setCommRequireFlair(res.requirePostFlair);
        setCommIsMod(res.isAdmin);
      } else {
        setCommFlairs([]);
        setCommRequireFlair(Boolean(communities.find((c) => c.slug === selectedCommSlug)?.requirePostFlair));
        setCommIsMod(Boolean(communities.find((c) => c.slug === selectedCommSlug)?.isAdmin));
      }
    });
    return () => { active = false; };
  }, [mode, selectedCommSlug, communities]);
  const selectedFlairObj = commFlairs.find((f) => f.id === selectedFlairId)
    || (flair ? commFlairs.find((f) => f.name.toLowerCase() === flair.trim().toLowerCase()) : undefined)
    || null;
  const needsRequiredFlair = Boolean(
    mode === 'squad' && commRequireFlair && !maskMode && !selectedFlairId && !flair.trim(),
  );
  const [squadMedia, setSquadMedia] = useState<PostMediaItem[]>(
    initialDraft?.kind === 'squad'
      ? (initialDraft.media_json || [])
      : editingScheduled?.kind === 'squad'
        ? (editingScheduled.media_json || [])
        : [],
  );

  useEffect(() => {
    if (!recording) return;
    const t = window.setInterval(() => {
      setRecPct((p) => {
        if (p >= 100) {
          setRecording(false);
          setReelReady(true);
          return 100;
        }
        return p + 4;
      });
    }, 100);
    return () => window.clearInterval(t);
  }, [recording]);

  useEffect(() => () => {
    streamRef.current?.getTracks().forEach((tr) => tr.stop());
    objectUrlsRef.current.forEach((u) => {
      try { URL.revokeObjectURL(u); } catch { /* ignore */ }
    });
    objectUrlsRef.current = [];
  }, []);

  const tryEnableCam = async () => {
    setFrontCamera((v) => !v);
    try {
      if (!navigator.mediaDevices?.getUserMedia) {
        onToast(!frontCamera ? 'Switched to front camera' : 'Switched to rear camera');
        return;
      }
      const stream = await navigator.mediaDevices.getUserMedia({ video: true, audio: false });
      streamRef.current = stream;
      if (videoRef.current) videoRef.current.srcObject = stream;
      setLiveCam(true);
    } catch {
      onToast(!frontCamera ? 'Switched to front camera' : 'Switched to rear camera');
    }
  };

  const safeActiveIdx = Math.min(Math.max(activeThreadIdx, 0), threadItems.length - 1);
  const mainItem = threadItems[0];
  const activeItem = threadItems[safeActiveIdx];
  const mainText = mainItem.text;
  const currentText = activeItem.text;
  const previewSourceText = mode === 'post' ? mainText : mode === 'squad' ? squadBody : '';

  useEffect(() => {
    if (mode === 'reel' || (mode === 'post' && quotedPost)) return;
    const detected = extractFirstUrl(previewSourceText);
    if (!detected || !shouldAutoFetchPreview(detected)) return;
    if (dismissedPreviewUrls.has(detected)) return;
    if (linkPreview?.url === detected) return;
    const controller = new AbortController();
    const timer = window.setTimeout(() => {
      setFetchingPreview(true);
      void fetchLinkPreviewClient(detected, controller.signal)
        .then((res) => {
          if (res) setLinkPreview(res);
        })
        .finally(() => setFetchingPreview(false));
    }, 550);
    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [dismissedPreviewUrls, linkPreview?.url, mode, previewSourceText, quotedPost]);
  const mentionQuery = mode === 'post' ? activeMentionQuery(currentText) : mode === 'squad' ? activeMentionQuery(squadBody) : null;
  const charCount = currentText.length;
  const maxChars = 280;
  const ringRatio = Math.min(1, charCount / maxChars);
  const ringCircumference = 2 * Math.PI * 9;
  const ringColor = charCount > maxChars ? '#FF3B30' : charCount > 240 ? '#FF9F0A' : 'var(--brand)';
  const replyPolicyMeta = {
    everyone: { label: 'Everyone can reply', icon: <Globe size={15} weight="bold" /> },
    following: { label: 'Accounts you follow can reply', icon: <Users size={15} weight="bold" /> },
    verified: { label: 'Only verified accounts can reply', icon: <SealCheck size={15} weight="fill" /> },
    mentioned: { label: 'Only accounts you mention can reply', icon: <At size={15} weight="bold" /> },
  }[replyPolicy];
  const pollDurationLabel = [pollDays > 0 ? `${pollDays}d` : '', pollHours > 0 ? `${pollHours}h` : '', (pollMinutes > 0 || (pollDays === 0 && pollHours === 0)) ? `${pollMinutes}m` : ''].filter(Boolean).join(' ');
  const policySheet = useDraggableSheet({ allowExpand: false, onDismiss: () => setShowReplyPolicySheet(false) });
  const schedSheet = useDraggableSheet({ allowExpand: false, onDismiss: () => setShowScheduleSheet(false) });

  const canSubmit =
    mode === 'post'
      ? (threadItems.some((it) => it.text.trim().length > 0 || it.mediaItems.length > 0) || Boolean(quotedPost)) &&
        threadItems.every((it) => it.text.length <= maxChars)
      : mode === 'squad'
        ? squadTitle.trim().length > 0 && selectedComm !== null && !needsRequiredFlair
        : reelReady || reelCaption.trim().length > 0;

  const submit = async () => {
    if (!canSubmit) return;
    if (editingScheduled && onUpdateScheduled) {
      const validPolls = addPoll ? pollOpts.map((o) => o.trim()).filter(Boolean) : [];
      const bodyOut = mode === 'post' ? mainText.trim() : mode === 'squad' ? squadBody.trim() : reelCaption.trim();
      const mediaOut = mode === 'post' ? mainItem.mediaItems : mode === 'squad' ? squadMedia : (reelVideoUrl ? [{ url: reelVideoUrl, type: 'video' as const }] : []);
      await onUpdateScheduled(editingScheduled.id, {
        body: bodyOut,
        title: mode === 'squad' ? squadTitle.trim() : null,
        scheduledFor: schedIso || editingScheduled.scheduled_for,
        mediaJson: mediaOut,
        pollJson: validPolls.length >= 2 ? { totalVotes: 0, endsIn: '24h left', options: validPolls.map((label, i) => ({ id: `opt-${i}`, label, votes: 0 })) } : null,
        replyPolicy,
        communitySlug: mode === 'squad' ? selectedComm?.slug : null,
        flair: mode === 'squad' ? (maskMode ? 'Anonymous' : flair) : null,
        flairId: mode === 'squad' ? (maskMode ? null : (selectedFlairObj?.id ?? selectedFlairId)) : null,
        linkPreviewJson: mode !== 'reel' ? linkPreview : null,
        clearLinkPreview: mode !== 'reel' && !linkPreview && Boolean(editingScheduled.link_preview_json),
        threadItems: mode === 'post'
          ? threadItems
              .filter((it, idx) => idx === 0 || it.text.trim().length > 0 || it.mediaItems.length > 0)
              .map((it) => ({
                id: /^[0-9a-f-]{36}$/i.test(it.id) ? it.id : undefined,
                text: it.text.trim(),
                media_items: it.mediaItems,
              }))
          : null,
      });
      onClose();
      return;
    }
    if (mode === 'post') {
      const validPolls = addPoll ? pollOpts.map((o) => o.trim()).filter(Boolean) : [];
      const extraReplies = threadItems
        .slice(1)
        .filter((it) => it.text.trim().length > 0 || it.mediaItems.length > 0)
        .map((it) => ({ text: it.text.trim(), imageUrl: it.mediaItems[0]?.url, mediaItems: it.mediaItems }));
      const quoteSnapshot = quotedPost
        ? (quotedPost.quotedPost?.isComment && quotedPost.id === quotedPost.quotedPost.id
            ? quotedPost.quotedPost
            : {
                id: quotedPost.id,
                authorName: quotedPost.author.name,
                handle: quotedPost.author.handle,
                campus: quotedPost.author.campus,
                avatarUrl: quotedPost.author.avatarUrl,
                avatarShape: quotedPost.author.avatarShape,
                initials: quotedPost.author.initials,
                accentColor: quotedPost.author.accentColor,
                verified: quotedPost.author.verified,
                isGov: quotedPost.author.isGov,
                affiliatedOrg: quotedPost.author.affiliatedOrg,
                affiliatedOrgAvatarUrl: quotedPost.author.affiliatedOrgAvatarUrl,
                timeAgo: quotedPost.timeAgo,
                imageUrl: quotedPost.imageUrl,
                mediaItems: quotedPost.mediaItems,
                space: quotedPost.space,
                body: quotedPost.body,
              })
        : undefined;

      onCreatePulse(mainText.trim() || (quotedPost ? '' : mainItem.mediaItems.length > 1 ? `Shared ${mainItem.mediaItems.length} photos.` : mainItem.mediaItems[0]?.type === 'video' ? 'Shared a video.' : 'Shared a photo.'), {
        pollOptions: validPolls.length >= 2 ? validPolls : undefined,
        imageUrl: mainItem.mediaItems[0]?.url,
        mediaItems: mainItem.mediaItems.length ? mainItem.mediaItems : undefined,
        topic: locationTag || undefined,
        replyPolicy,
        scheduledForIso: schedIso,
        extraThreadReplies: extraReplies.length > 0 ? extraReplies : undefined,
        quotedPost: quoteSnapshot,
        linkPreview: !quotedPost ? linkPreview : null,
      });
      onClose();
    } else if (mode === 'squad') {
      if (!selectedComm) {
        onToast('Create a community in Squads first');
        return;
      }
      if (needsRequiredFlair) {
        setShowFlairPicker(true);
        onToast(`Select a tag for ${selectedComm.slug}`);
        return;
      }
      onCreateSquad(
        selectedComm.slug,
        selectedComm.accentColor || '#FF5A36',
        squadTitle.trim(),
        squadBody.trim(),
        maskMode ? 'Anonymous' : (selectedFlairObj?.name || flair),
        maskMode,
        squadMedia[0]?.url,
        squadMedia.length ? squadMedia : undefined,
        schedIso,
        maskMode ? null : (selectedFlairObj?.id ?? selectedFlairId),
        linkPreview,
      );
      onClose();
    } else {
      onCreateReel(
        reelCaption.trim(),
        SOUNDS[soundIdx],
        reelVideoUrl,
        durationMode === 'Live',
        schedIso,
      );
      onClose();
    }
  };

  const hasDraftableContent =
    mode === 'post'
      ? threadItems.some((it) => it.text.trim().length > 0 || it.mediaItems.length > 0)
      : mode === 'squad'
        ? Boolean(squadTitle.trim() || squadBody.trim() || squadMedia.length > 0)
        : Boolean(reelCaption.trim() || reelVideoUrl);

  const handleSaveDraftClick = async () => {
    if (!hasDraftableContent) {
      if (onOpenDraftsManager) {
        onOpenDraftsManager();
      }
      return;
    }
    if (!onSaveDraft) return;
    setSavingDraft(true);
    const validPolls = addPoll ? pollOpts.map((o) => o.trim()).filter(Boolean) : [];
    const mappedKind: 'pulse' | 'squad' | 'reel' = mode === 'squad' ? 'squad' : mode === 'reel' ? 'reel' : 'pulse';
    await onSaveDraft({
      id: initialDraft?.id,
      kind: mappedKind,
      thread_items_json:
        mappedKind === 'pulse'
          ? threadItems.map((t) => ({ text: t.text, media_items: t.mediaItems }))
          : mappedKind === 'squad'
            ? [{ text: squadBody, media_items: squadMedia }]
            : [{ text: reelCaption, media_items: reelVideoUrl ? [{ url: reelVideoUrl, type: 'video' }] : [] }],
      title: mappedKind === 'squad' ? squadTitle.trim() || null : null,
      community_slug: mappedKind === 'squad' ? selectedComm?.slug || null : null,
      flair: mappedKind === 'squad' ? (selectedFlairObj?.name || flair || null) : null,
      flair_id: mappedKind === 'squad' ? (selectedFlairObj?.id ?? selectedFlairId) : null,
      anonymous_mask: mappedKind === 'squad' ? maskMode : false,
      poll_json: validPolls.length >= 2 ? { options: validPolls.map((label, i) => ({ id: `opt-${i}`, label, votes: 0 })) } : null,
      reply_policy: replyPolicy,
      location_tag: locationTag,
      sound_title: mappedKind === 'reel' ? SOUNDS[soundIdx] : null,
      is_live_pk: mappedKind === 'reel' && durationMode === 'Live',
      media_json: mappedKind === 'squad' ? squadMedia : mappedKind === 'reel' ? (reelVideoUrl ? [{ url: reelVideoUrl, type: 'video' }] : []) : mainItem.mediaItems,
      link_preview_json: mappedKind !== 'reel' ? linkPreview : null,
      scheduled_for: schedIso,
      reminder_at: draftReminderIso,
    });
    setSavingDraft(false);
    onClose();
  };

  const currentSnapshot = JSON.stringify({
    mode,
    threadItems: threadItems.map((t) => ({ text: t.text, media: t.mediaItems.map((m) => m.url) })),
    squadTitle,
    squadBody,
    squadMedia: squadMedia.map((m) => m.url),
    selectedCommSlug,
    flair,
    maskMode,
    reelCaption,
    reelVideoUrl,
    soundIdx,
    addPoll,
    pollOpts,
    replyPolicy,
    locationTag,
    schedIso,
    linkUrl: linkPreview?.url ?? null,
  });
  const initialSnapshotRef = useRef<string | null>(null);
  if (initialSnapshotRef.current === null) {
    initialSnapshotRef.current = currentSnapshot;
  }
  const isDirty = currentSnapshot !== initialSnapshotRef.current;

  const requestClose = () => {
    if (!isDirty) {
      onClose();
      return;
    }
    setShowUnsavedDialog(true);
  };

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        if (showUnsavedDialog) {
          setShowUnsavedDialog(false);
          return;
        }
        e.preventDefault();
        requestClose();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  });

  const unsavedDialogOverlay = showUnsavedDialog && (
    <div
      className="sheet-backdrop"
      style={{ zIndex: 180 }}
      onClick={() => setShowUnsavedDialog(false)}
    >
      <div
        className="sheet-panel"
        onClick={(e) => e.stopPropagation()}
        style={{
          width: '100%',
          maxWidth: 380,
          margin: 'auto',
          borderRadius: 20,
          padding: 20,
          display: 'flex',
          flexDirection: 'column',
          gap: 12,
        }}
      >
        <strong style={{ fontSize: 17.5, fontWeight: 800, color: 'var(--ink-primary)' }}>
          {editingScheduled ? 'Save changes?' : initialDraft ? 'Update draft?' : 'Save draft?'}
        </strong>
        <p style={{ fontSize: 13.5, color: 'var(--ink-secondary)', margin: 0, lineHeight: 1.45 }}>
          {editingScheduled
            ? 'You have unsaved edits to this scheduled post.'
            : initialDraft
              ? 'You have unsaved changes to this draft.'
              : 'You can save this as a draft to finish it later.'}
        </p>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginTop: 4 }}>
          {editingScheduled ? (
            <button
              type="button"
              className="composer-cta"
              style={{ height: 42, width: '100%' }}
              disabled={!canSubmit}
              onClick={() => {
                setShowUnsavedDialog(false);
                void submit();
              }}
            >
              Save changes
            </button>
          ) : (
            onSaveDraft && (
              <button
                type="button"
                className="composer-cta"
                style={{ height: 42, width: '100%' }}
                disabled={savingDraft || !hasDraftableContent}
                onClick={() => {
                  setShowUnsavedDialog(false);
                  void handleSaveDraftClick();
                }}
              >
                {initialDraft ? 'Update draft' : 'Save draft'}
              </button>
            )
          )}
          <button
            type="button"
            onClick={() => {
              setShowUnsavedDialog(false);
              onClose();
            }}
            style={{
              height: 40,
              width: '100%',
              borderRadius: 999,
              background: 'var(--bg-subtle)',
              color: 'var(--crimson)',
              fontSize: 14,
              fontWeight: 700,
            }}
          >
            {editingScheduled || initialDraft ? 'Discard changes' : 'Discard'}
          </button>
          <button
            type="button"
            onClick={() => setShowUnsavedDialog(false)}
            style={{
              height: 40,
              width: '100%',
              borderRadius: 999,
              background: 'transparent',
              color: 'var(--ink-secondary)',
              fontSize: 14,
              fontWeight: 600,
            }}
          >
            Keep editing
          </button>
        </div>
      </div>
    </div>
  );

  const scheduleSheetOverlay = showScheduleSheet && (
    <div className="sheet-backdrop" style={{ ...schedSheet.backdropStyle, zIndex: 265 }} onClick={() => setShowScheduleSheet(false)}>
      <div className="sheet-panel verified-sheet-panel" style={schedSheet.panelStyle} onClick={(e) => e.stopPropagation()}>
        <div {...schedSheet.handleProps}><div className="sheet-handle" /></div>
        <div style={{ padding: '6px 20px max(28px, calc(18px + var(--safe-bottom)))', display: 'flex', flexDirection: 'column', gap: 14, overflowY: 'auto', flex: '1 1 auto' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <strong style={{ fontSize: 18, fontWeight: 800 }}>Schedule post</strong>
            {scheduled && (
              <button
                type="button"
                style={{ fontSize: 13.5, fontWeight: 600, color: 'var(--crimson)' }}
                onClick={() => {
                  setScheduled(null);
                  setSchedIso(null);
                  setShowScheduleSheet(false);
                }}
              >
                Clear
              </button>
            )}
          </div>
          <div className="h-scroll" style={{ gap: 8 }}>
            {[
              { label: 'In 1 hour', ms: 3600_000 },
              { label: 'In 3 hours', ms: 3 * 3600_000 },
              { label: 'Tomorrow 9:00 AM', ms: null as number | null },
            ].map((preset) => (
              <button
                key={preset.label}
                type="button"
                className="r-chip"
                onClick={() => {
                  let target: Date;
                  if (preset.ms !== null) {
                    target = new Date(Date.now() + preset.ms);
                  } else {
                    target = new Date(Date.now() + 86400_000);
                    target.setHours(9, 0, 0, 0);
                  }
                  setSchedDtInput(toLocalDtInput(target.toISOString()));
                }}
              >
                {preset.label}
              </button>
            ))}
          </div>
          <input
            type="datetime-local"
            value={schedDtInput}
            onChange={(e) => setSchedDtInput(e.target.value)}
            style={{
              width: '100%',
              height: 44,
              borderRadius: 12,
              border: '1px solid var(--border-strong)',
              background: 'var(--bg-subtle)',
              color: 'var(--ink-primary)',
              padding: '0 12px',
              fontSize: 14,
            }}
          />
          {onSaveDraft && !editingScheduled && (
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', fontSize: 12.5, color: 'var(--ink-secondary)' }}>
              <span>Or set a draft reminder instead</span>
              <button
                type="button"
                style={{ fontWeight: 700, color: 'var(--brand)' }}
                onClick={() => {
                  const d = new Date(schedDtInput);
                  if (Number.isNaN(d.getTime()) || d.getTime() <= Date.now()) {
                    onToast('Choose a future date and time');
                    return;
                  }
                  setDraftReminderIso(d.toISOString());
                  setShowScheduleSheet(false);
                  onToast(`Draft reminder set for ${d.toLocaleString([], { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' })}`);
                }}
              >
                Set as Reminder
              </button>
            </div>
          )}
          <button
            type="button"
            className="verified-sheet-cta"
            onClick={() => {
              const targetDate = new Date(schedDtInput);
              if (Number.isNaN(targetDate.getTime()) || targetDate.getTime() <= Date.now()) {
                onToast('Pick a future date and time');
                return;
              }
              const iso = targetDate.toISOString();
              const lbl = targetDate.toLocaleString([], { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' });
              setSchedIso(iso);
              setScheduled(lbl);
              setShowScheduleSheet(false);
              onToast(`Post scheduled for ${lbl}`);
            }}
          >
            Confirm Schedule
          </button>
        </div>
      </div>
    </div>
  );

  if (mode === 'reel') {
    const filterCss =
      filterMode === 'Warm'
        ? 'sepia(0.25) saturate(1.18)'
        : filterMode === 'Moody'
          ? 'contrast(1.15) brightness(0.88)'
          : 'none';

    return (
      <div className="composer-fullscreen" style={{ background: '#000000', color: '#FFFFFF' }}>
        <div className="tt-studio">
          {liveCam ? (
            <video
              ref={videoRef}
              autoPlay
              muted
              playsInline
              className="reel-bg"
              style={{ transform: frontCamera ? 'scaleX(-1)' : 'none', filter: filterCss }}
            />
          ) : reelVideoUrl ? (
            <video
              src={reelVideoUrl}
              muted={reelMute}
              loop
              autoPlay
              playsInline
              onTimeUpdate={(e) => {
                const v = e.currentTarget;
                if (v.duration > 1 && reelTrimEnd < 99 && v.currentTime >= (v.duration * reelTrimEnd) / 100) {
                  v.currentTime = (v.duration * reelTrimStart) / 100;
                }
              }}
              className="reel-bg"
              style={{ transform: frontCamera ? 'scaleX(-1)' : 'none', filter: filterCss, opacity: reelReady ? 0.92 : 0.96 }}
            />
          ) : (
            <div className="reel-bg" style={{ background: '#0A0B0E', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 12 }}>
              <VideoCamera size={32} weight="fill" color="#FF4F04" />
              <div style={{ fontSize: 15, fontWeight: 700 }}>Pick a video from your device</div>
              <button
                type="button"
                onClick={() => videoInputRef.current?.click()}
                style={{ borderRadius: 999, padding: '8px 18px', background: '#fff', color: '#0A0B0E', fontSize: 13, fontWeight: 700, border: 'none', cursor: 'pointer' }}
              >
                Open Gallery
              </button>
              <input
                ref={videoInputRef}
                type="file"
                accept="video/*"
                style={{ display: 'none' }}
                onChange={(e) => {
                  const file = e.target.files?.[0];
                  if (!file) return;
                  setReelVideoUrl(trackObjectUrl(URL.createObjectURL(file)));
                  setReelReady(true);
                  e.target.value = '';
                }}
              />
            </div>
          )}
          <div className="reel-scrim-top" />
          <div className="reel-scrim-bottom" />

          {(recording || recPct > 0) && (
            <div style={{ position: 'absolute', top: 'calc(6px + var(--safe-top))', left: 10, right: 10, height: 3, borderRadius: 99, background: 'rgba(255,255,255,0.28)', zIndex: 15 }}>
              <div style={{ width: `${recPct}%`, height: '100%', borderRadius: 99, background: '#FF5A36' }} />
            </div>
          )}

          <div style={{ position: 'relative', zIndex: 12, display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: 'calc(16px + var(--safe-top)) 14px 0' }}>
            <button className="vibe-circle-btn" style={{ width: 34, height: 34 }} onClick={requestClose} aria-label="Close camera">
              <X size={18} weight="bold" />
            </button>

            <button className="vibe-quiet-pill" onClick={() => setSoundIdx((i) => (i + 1) % SOUNDS.length)} style={{ fontSize: 12.5 }}>
              <MusicNotes size={14} weight="fill" />
              {SOUNDS[soundIdx]}
            </button>

            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              {!editingScheduled && onOpenDraftsManager && (
                <button type="button" className="vibe-quiet-pill" style={{ fontSize: 12 }} onClick={onOpenDraftsManager}>
                  Drafts{(draftsCount + scheduledCount) > 0 ? ` (${draftsCount + scheduledCount})` : ''}
                </button>
              )}
              <button className="vibe-quiet-pill" style={{ fontSize: 12 }} onClick={() => setMode('post')}>
                Post
              </button>
            </div>
          </div>

          {!reelReady && (
            <div style={{ position: 'absolute', right: 12, top: 'calc(76px + var(--safe-top))', zIndex: 12, display: 'flex', flexDirection: 'column', gap: 18, alignItems: 'center' }}>
              <button className="tk-rail-btn" onClick={tryEnableCam}>
                <CameraRotate size={24} weight="fill" />
                <span style={{ fontSize: 10.5 }}>Flip</span>
              </button>
              <button className="tk-rail-btn" onClick={() => setSpeed((s) => (s === '1x' ? '2x' : '1x'))}>
                <span style={{ fontSize: 12.5, fontWeight: 800, padding: '2px 5px', border: '1.8px solid #fff', borderRadius: 6 }}>{speed}</span>
                <span style={{ fontSize: 10.5 }}>Speed</span>
              </button>
              <button className="tk-rail-btn" onClick={() => { setTimerOn((v) => !v); onToast(!timerOn ? '3s timer ON' : 'Timer OFF'); }}>
                <Timer size={24} weight="fill" color={timerOn ? '#FF5A36' : '#FFFFFF'} />
                <span style={{ fontSize: 10.5 }}>Timer</span>
              </button>
              <button
                className="tk-rail-btn"
                onClick={() => {
                  const list: ('Natural' | 'Warm' | 'Moody')[] = ['Natural', 'Warm', 'Moody'];
                  setFilterMode(list[(list.indexOf(filterMode) + 1) % list.length]);
                }}
              >
                <SlidersHorizontal size={23} weight="bold" />
                <span style={{ fontSize: 10.5 }}>{filterMode}</span>
              </button>
            </div>
          )}

          <div style={{ position: 'relative', zIndex: 12, marginTop: 'auto', padding: '0 18px calc(22px + var(--safe-bottom))', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 14 }}>
            {reelReady ? (
              <div style={{ width: '100%', display: 'flex', flexDirection: 'column', gap: 10 }}>
                {reelShowEdit && (
                  <div style={{ borderRadius: 16, background: 'rgba(18,18,22,0.9)', border: '1px solid rgba(255,255,255,0.16)', padding: '10px 12px', display: 'flex', flexDirection: 'column', gap: 9 }}>
                    <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                      {(['Natural', 'Warm', 'Moody'] as const).map((f) => (
                        <button
                          key={f}
                          type="button"
                          onClick={() => setFilterMode(f)}
                          style={{ padding: '5px 11px', borderRadius: 99, fontSize: 11.5, fontWeight: 700, background: filterMode === f ? '#FF4F04' : 'rgba(255,255,255,0.16)', color: '#fff' }}
                        >
                          {f}
                        </button>
                      ))}
                      <button
                        type="button"
                        onClick={() => setReelMute((v) => !v)}
                        style={{ padding: '5px 11px', borderRadius: 99, fontSize: 11.5, fontWeight: 700, background: reelMute ? '#FF4F04' : 'rgba(255,255,255,0.16)', color: '#fff', marginLeft: 'auto' }}
                      >
                        {reelMute ? 'Muted' : 'Sound on'}
                      </button>
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 11, color: 'rgba(255,255,255,0.75)' }}>
                      <span>Trim</span>
                      <input type="range" min={0} max={Math.max(0, reelTrimEnd - 10)} value={reelTrimStart} onChange={(e) => setReelTrimStart(Number(e.target.value))} style={{ flex: 1 }} />
                      <input type="range" min={Math.min(100, reelTrimStart + 10)} max={100} value={reelTrimEnd} onChange={(e) => setReelTrimEnd(Number(e.target.value))} style={{ flex: 1 }} />
                    </div>
                  </div>
                )}
                {(scheduled || draftReminderIso) && (
                  <button
                    type="button"
                    onClick={() => setShowScheduleSheet(true)}
                    style={{
                      alignSelf: 'flex-start',
                      display: 'inline-flex',
                      alignItems: 'center',
                      gap: 6,
                      fontSize: 12,
                      fontWeight: 600,
                      color: '#FF5A36',
                      background: 'rgba(255,90,54,0.14)',
                      border: '1px solid rgba(255,90,54,0.35)',
                      padding: '5px 10px',
                      borderRadius: 99,
                    }}
                  >
                    <CalendarBlank size={13} weight="bold" />
                    {scheduled ? `Scheduled: ${scheduled}` : 'Draft reminder set'}
                  </button>
                )}
                {(() => {
                  const reelMentionQ = activeMentionQuery(reelCaption);
                  if (reelMentionQ === null) return null;
                  return (
                    <div style={{ borderRadius: 12, overflow: 'hidden', background: 'rgba(18,18,22,0.96)', border: '1px solid rgba(255,255,255,0.16)' }}>
                      <MentionSuggestions
                        query={reelMentionQ}
                        onSelect={(handle) => setReelCaption((prev) => insertMentionHandle(prev, handle))}
                      />
                    </div>
                  );
                })()}
                <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                  <RichEmojiInput
                    singleLine
                    className="input-field"
                    style={{ flex: 1, minWidth: 0, background: 'rgba(18,18,22,0.9)', color: '#FFFFFF', borderRadius: 12 }}
                    placeholder="Write a caption for your reel (optional)..."
                    value={reelCaption}
                    onChange={(next) => setReelCaption(next)}
                  />
                  <button
                    type="button"
                    aria-label="Mention someone"
                    onClick={() => setReelCaption((prev) => `${prev}${prev && !prev.endsWith(' ') ? ' ' : ''}@`)}
                    style={{ width: 38, height: 38, borderRadius: 10, border: '1px solid rgba(255,255,255,0.22)', background: 'rgba(18,18,22,0.9)', color: '#FFFFFF', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}
                  >
                    <At size={17} weight="bold" />
                  </button>
                  <button
                    type="button"
                    aria-label="Add hashtag"
                    onClick={() => setReelCaption((prev) => `${prev}${prev && !prev.endsWith(' ') ? ' ' : ''}#${campus} `)}
                    style={{ width: 38, height: 38, borderRadius: 10, border: '1px solid rgba(255,255,255,0.22)', background: 'rgba(18,18,22,0.9)', color: '#FFFFFF', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}
                  >
                    <Hash size={17} weight="bold" />
                  </button>
                </div>
                <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                  <button
                    className="btn-outline"
                    style={{ borderColor: 'rgba(255,255,255,0.3)', color: '#FFFFFF' }}
                    onClick={() => { setReelReady(false); setRecPct(0); setReelShowEdit(false); }}
                  >
                    Retake
                  </button>
                  <button
                    type="button"
                    className="btn-outline"
                    style={{ borderColor: reelShowEdit ? '#FF4F04' : 'rgba(255,255,255,0.3)', background: reelShowEdit ? '#FF4F04' : 'transparent', color: '#FFFFFF' }}
                    onClick={() => setReelShowEdit((v) => !v)}
                  >
                    Edit
                  </button>
                  <button
                    type="button"
                    className="btn-outline"
                    style={{ borderColor: scheduled ? '#FF5A36' : 'rgba(255,255,255,0.3)', color: scheduled ? '#FF5A36' : '#FFFFFF', display: 'inline-flex', alignItems: 'center', gap: 5 }}
                    onClick={() => {
                      if (!schedDtInput) setSchedDtInput(toLocalDtInput(editingScheduled?.scheduled_for));
                      setShowScheduleSheet(true);
                    }}
                  >
                    <CalendarBlank size={15} weight="bold" />
                    {scheduled ? 'Scheduled' : 'Schedule'}
                  </button>
                  {!editingScheduled && hasDraftableContent && onSaveDraft && (
                    <button
                      type="button"
                      className="btn-outline"
                      disabled={savingDraft}
                      style={{ borderColor: 'rgba(255,255,255,0.3)', color: '#FFFFFF' }}
                      onClick={() => void handleSaveDraftClick()}
                    >
                      {savingDraft ? 'Saving…' : initialDraft ? 'Update Draft' : 'Save Draft'}
                    </button>
                  )}
                  <button className="btn-primary" style={{ flex: 1, minWidth: 120, background: '#FFFFFF', color: '#000000' }} onClick={() => void submit()}>
                    {editingScheduled ? 'Save changes' : scheduled ? 'Schedule Reel' : 'Publish Reel'}
                  </button>
                </div>
              </div>
            ) : (
              <>
                <div style={{ display: 'flex', gap: 18, fontSize: 13.5, fontWeight: 600 }}>
                  {(['15s', '60s', 'Photo', 'Live'] as const).map((d) => (
                    <button key={d} onClick={() => setDurationMode(d)} style={{ color: durationMode === d ? '#FFFFFF' : 'rgba(255,255,255,0.52)' }}>
                      {d}
                    </button>
                  ))}
                </div>

                <div style={{ width: '100%', display: 'grid', gridTemplateColumns: '1fr auto 1fr', alignItems: 'center' }}>
                  <button
                    style={{ justifySelf: 'start', color: '#FFFFFF', fontSize: 12.5, fontWeight: 600, display: 'inline-flex', alignItems: 'center', gap: 6 }}
                    onClick={() => setReelReady(true)}
                  >
                    <ImageIcon size={20} weight="fill" />
                    Upload
                  </button>

                  <button
                    className="tt-shutter-outer"
                    onClick={() => {
                      if (recording) {
                        setRecording(false);
                        try { reelRecorderRef.current?.stop(); } catch {}
                        setReelReady(true);
                      } else {
                        setRecPct(4);
                        setRecording(true);
                        if (streamRef.current && typeof MediaRecorder !== 'undefined') {
                          try {
                            reelChunksRef.current = [];
                            const mr = new MediaRecorder(streamRef.current);
                            mr.ondataavailable = (ev) => {
                              if (ev.data && ev.data.size > 0) reelChunksRef.current.push(ev.data);
                            };
                            mr.onstop = () => {
                              const blob = new Blob(reelChunksRef.current, { type: mr.mimeType || 'video/webm' });
                              if (blob.size > 0) {
                                setReelVideoUrl(trackObjectUrl(URL.createObjectURL(blob)));
                                setLiveCam(false);
                              }
                            };
                            mr.start();
                            reelRecorderRef.current = mr;
                          } catch {}
                        }
                      }
                    }}
                    aria-label="Record reel"
                  >
                    <div className={`tt-shutter-inner ${recording ? 'recording' : ''}`} />
                  </button>

                  <button
                    style={{ justifySelf: 'end', color: 'rgba(255,255,255,0.88)', fontSize: 12.5, fontWeight: 600 }}
                    onClick={() => setMode('squad')}
                  >
                    Squad
                  </button>
                </div>
              </>
            )}
          </div>
        </div>
        {scheduleSheetOverlay}
      {unsavedDialogOverlay}
      </div>
    );
  }

  return (
    <div className="composer-fullscreen">
      {/* Clean X-style Header: Cancel left · Drafts + Post right */}
      <header
        style={{
          height: 'calc(54px + var(--safe-top))',
          paddingTop: 'var(--safe-top)',
          paddingLeft: 16,
          paddingRight: 16,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          background: 'var(--bg-canvas)',
          borderBottom: quotedPost ? '1px solid var(--border-hairline)' : 'none',
          flexShrink: 0,
        }}
      >
        <button onClick={requestClose} style={{ fontSize: 15, color: 'var(--ink-secondary)', fontWeight: 500 }}>
          Cancel
        </button>

        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          {!editingScheduled && (
            <>
              {onOpenDraftsManager && (
                <button
                  type="button"
                  onClick={onOpenDraftsManager}
                  style={{ fontSize: 13.5, fontWeight: 600, color: 'var(--ink-secondary)' }}
                >
                  Drafts{(draftsCount + scheduledCount) > 0 ? ` (${draftsCount + scheduledCount})` : ''}
                </button>
              )}
              {hasDraftableContent && onSaveDraft && (
                <button
                  type="button"
                  disabled={savingDraft}
                  onClick={() => void handleSaveDraftClick()}
                  style={{ fontSize: 13.5, fontWeight: 700, color: 'var(--brand)' }}
                >
                  {savingDraft ? 'Saving…' : initialDraft ? 'Update Draft' : 'Save Draft'}
                </button>
              )}
            </>
          )}
          <button
            className="composer-cta"
            disabled={!canSubmit}
            onClick={() => void submit()}
          >
            {editingScheduled ? 'Save changes' : quotedPost ? 'Quote' : scheduled ? 'Schedule' : 'Post'}
          </button>
        </div>
      </header>

      {/* Flat underline mode tabs (hidden when quoting) */}
      {!quotedPost && (
        <div
          style={{
            display: 'grid',
            gridTemplateColumns: 'repeat(3, 1fr)',
            borderBottom: '1px solid var(--border-hairline)',
            background: 'var(--bg-canvas)',
            flexShrink: 0,
          }}
        >
          {(['post', 'reel', 'squad'] as const).map((m) => {
            const active = mode === m;
            return (
              <button
                key={m}
                onClick={() => setMode(m)}
                style={{
                  height: 40,
                  fontSize: 13.5,
                  fontWeight: active ? 700 : 500,
                  color: active ? 'var(--ink-primary)' : 'var(--ink-muted)',
                  position: 'relative',
                  textTransform: 'capitalize',
                }}
              >
                {m}
                {active && (
                  <span style={{ position: 'absolute', left: '28%', right: '28%', bottom: 0, height: 2, borderRadius: 99, background: 'var(--ink-primary)' }} />
                )}
              </button>
            );
          })}
        </div>
      )}

      <div className="composer-body" style={{ padding: '16px 16px 26px' }}>
        {mode === 'post' && (
          <>
            {scheduled && (
              <button
                type="button"
                onClick={() => setShowScheduleSheet(true)}
                style={{ display: 'inline-flex', alignItems: 'center', gap: 6, marginLeft: 52, marginBottom: 10, fontSize: 12.5, fontWeight: 600, color: 'var(--ink-secondary)' }}
              >
                <CalendarBlank size={14} color="var(--brand)" weight="bold" />
                <span>Will send {scheduled}</span>
                <span style={{ color: 'var(--brand)', fontWeight: 700, marginLeft: 4 }}>Edit</span>
              </button>
            )}
            {threadItems.map((item, idx) => {
              const isActive = idx === safeActiveIdx;
              const dimOpacity = threadItems.length > 1 && !isActive ? 0.58 : 1;
              return (
                <div
                  key={item.id}
                  className="t-post-grid"
                  style={{ opacity: dimOpacity, transition: 'opacity 0.14s ease' }}
                  onClick={() => setActiveThreadIdx(idx)}
                >
                  <div className="t-avatar-col" style={{ width: 40 }}>
                    <Avatar
                      initials={user.initials}
                      color={user.accentColor}
                      src={user.avatarUrl}
                      shape={user.avatarShape}
                      size={idx === 0 ? 40 : 34}
                    />
                    <div className="t-connector" style={{ marginBottom: 4 }} />
                  </div>

                  <div style={{ paddingBottom: idx < threadItems.length - 1 ? 16 : (quotedPost != null ? 6 : 12), minWidth: 0 }}>
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 6 }}>
                      <span style={{ display: 'inline-flex', alignItems: 'center', gap: 7 }}>
                        <strong style={{ fontSize: 14.5, color: 'var(--ink-primary)' }}>{user.handle}</strong>
                        {threadItems.length > 1 && (
                          <span
                            style={{
                              fontSize: 11,
                              fontWeight: 600,
                              color: 'var(--ink-muted)',
                              background: 'var(--bg-card)',
                              borderRadius: 999,
                              padding: '2px 7px',
                            }}
                          >
                            {idx + 1}/{threadItems.length}
                          </span>
                        )}
                      </span>
                      {idx > 0 && (
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            setThreadItems((prev) => {
                              const next = prev.filter((_, i) => i !== idx);
                              setActiveThreadIdx(Math.min(safeActiveIdx, next.length - 1));
                              return next;
                            });
                          }}
                          style={{ color: 'var(--ink-muted)' }}
                          aria-label="Remove thread item"
                        >
                          <X size={15} weight="bold" />
                        </button>
                      )}
                    </div>

                    <RichEmojiInput
                      inputRef={(el) => { postTextareaRefs.current[idx] = el; }}
                      className="composer-textarea"
                      style={{
                        minHeight: item.mediaItems.length > 0 || (idx === 0 && (quotedPost || addPoll || locationTag)) ? 24 : 52,
                      }}
                      placeholder={idx === 0 ? (quotedPost ? 'Add a comment...' : addPoll ? 'Ask a question...' : "What's happening?") : 'Add to this thread...'}
                      value={item.text}
                      onFocus={() => setActiveThreadIdx(idx)}
                      onChange={(nextText) => {
                        setActiveThreadIdx(idx);
                        setThreadItems((prev) => prev.map((x, i) => (i === idx ? { ...x, text: nextText } : x)));
                      }}
                    />

                    {/* Per-thread-item multi-media grid (1 video or 1-4 photos) locked to THIS item */}
                    {item.mediaItems.length > 0 && (
                      <div style={{ marginTop: 8, marginBottom: 4 }}>
                        <MediaGrid
                          media={item.mediaItems}
                          maxHeight={228}
                          onRemoveAt={(remIdx) =>
                            setThreadItems((prev) =>
                              prev.map((x, i) =>
                                i === idx ? { ...x, mediaItems: x.mediaItems.filter((_, mI) => mI !== remIdx) } : x,
                              ),
                            )
                          }
                        />
                      </div>
                    )}

                    {/* Item-0-only attachments (Link Preview, Quote, Poll, Location) stay anchored to post #1 */}
                    {idx === 0 && (
                      <>
                        {!quotedPost && fetchingPreview && !linkPreview && (
                          <div style={{ fontSize: 12, color: 'var(--ink-muted)', padding: '6px 2px' }}>Loading link preview…</div>
                        )}
                        {!quotedPost && linkPreview && (
                          <LinkPreviewCard
                            preview={linkPreview}
                            compact
                            onRemove={() => {
                              const typed = extractFirstUrl(item.text);
                              setDismissedPreviewUrls((prev) => {
                                const next = new Set(prev);
                                next.add(linkPreview.url);
                                if (typed) next.add(typed);
                                return next;
                              });
                              setLinkPreview(null);
                            }}
                          />
                        )}
                        {quotedPost && (
                          <div
                            style={{
                              marginTop: 8,
                              marginBottom: 4,
                              borderRadius: 16,
                              border: '1px solid var(--border-hairline)',
                              background: 'var(--bg-subtle)',
                              padding: 12,
                              display: 'flex',
                              flexDirection: 'column',
                              gap: 6,
                            }}
                          >
                            <div style={{ display: 'flex', alignItems: 'center', gap: 6, minWidth: 0 }}>
                              <Avatar
                                initials={quotedPost.author.initials}
                                color={quotedPost.author.accentColor}
                                src={quotedPost.author.avatarUrl}
                                shape={quotedPost.author.avatarShape}
                                size={18}
                              />
                              <strong style={{ fontSize: 13, color: 'var(--ink-primary)' }}>{quotedPost.author.name}</strong>
                              {quotedPost.author.verified && (
                                <VerifiedSeal
                                  size={12}
                                  variant={quotedPost.author.isGov ? 'gov' : quotedPost.author.avatarShape === 'square' ? 'org' : 'premium'}
                                />
                              )}
                              {quotedPost.author.affiliatedOrg && (
                                <AffiliateBadge
                                  orgName={quotedPost.author.affiliatedOrg}
                                  avatarUrl={quotedPost.author.affiliatedOrgAvatarUrl}
                                  size={12}
                                />
                              )}
                              {quotedPost.quotedPost?.isComment && (
                                <span style={{ fontSize: 10, fontWeight: 700, color: 'var(--brand)', background: 'rgba(255,90,54,0.14)', borderRadius: 99, padding: '1px 6px' }}>
                                  Comment
                                </span>
                              )}
                              <span style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                                @{quotedPost.author.handle}{quotedPost.timeAgo && !quotedPost.quotedPost?.isComment ? ` · ${quotedPost.timeAgo}` : ''}
                              </span>
                            </div>
                            {quotedPost.body && (
                              <div style={{ fontSize: 13.5, lineHeight: 1.4, color: 'var(--ink-secondary)', display: '-webkit-box', WebkitLineClamp: 3, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>
                                {quotedPost.body}
                              </div>
                            )}
                            {quotedPost.space && (
                              <div style={{ marginTop: 4 }}>
                                <strong style={{ fontSize: 12.5, color: 'var(--brand)' }}>Space: {quotedPost.space.title}</strong>
                              </div>
                            )}
                            {quotedPost.mediaItems?.length ? (
                              <MediaGrid media={quotedPost.mediaItems} maxHeight={200} flush />
                            ) : quotedPost.imageUrl ? (
                              <MediaGrid media={[{ url: quotedPost.imageUrl, type: 'image' }]} maxHeight={200} flush />
                            ) : null}
                          </div>
                        )}

                        {addPoll && (
                          <div className="tonal-card" style={{ display: 'flex', flexDirection: 'column', gap: 10, marginTop: 8, marginBottom: 4, padding: 14, borderRadius: 16 }}>
                            {pollOpts.map((opt, pIdx) => (
                              <div key={pIdx} style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                                <div style={{ flex: 1, display: 'flex', alignItems: 'center', justifyContent: 'space-between', background: 'var(--bg-canvas)', border: '1px solid var(--border-hairline)', borderRadius: 10, padding: '8px 12px' }}>
                                  <input
                                    style={{ flex: 1, minWidth: 0, background: 'transparent', border: 'none', outline: 'none', fontSize: 14, color: 'var(--ink-primary)' }}
                                    placeholder={`Choice ${pIdx + 1}${pIdx >= 2 ? ' (optional)' : ''}`}
                                    maxLength={25}
                                    value={opt}
                                    onChange={(e) => setPollOpts((prev) => prev.map((x, i) => (i === pIdx ? e.target.value : x)))}
                                  />
                                  <span style={{ fontSize: 11, color: 'var(--ink-muted)', marginLeft: 8 }}>{opt.length}/25</span>
                                </div>
                                {pIdx >= 2 && (
                                  <button type="button" onClick={() => setPollOpts((prev) => prev.filter((_, i) => i !== pIdx))} aria-label="Remove choice">
                                    <X size={15} color="var(--ink-muted)" />
                                  </button>
                                )}
                              </div>
                            ))}
                            {pollOpts.length < 4 && (
                              <button
                                type="button"
                                style={{ alignSelf: 'flex-start', fontSize: 13, fontWeight: 700, color: 'var(--brand)' }}
                                onClick={() => setPollOpts((prev) => [...prev, ''])}
                              >
                                + Add choice
                              </button>
                            )}
                            <div style={{ height: 1, background: 'var(--border-hairline)' }} />
                            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                              <span style={{ fontSize: 13, fontWeight: 700, color: 'var(--ink-primary)' }}>Poll length</span>
                              <span style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--brand)' }}>{pollDurationLabel}</span>
                            </div>
                            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 8 }}>
                              {[
                                { label: 'Days', val: pollDays, min: 0, max: 7, set: setPollDays },
                                { label: 'Hours', val: pollHours, min: 0, max: 23, set: setPollHours },
                                { label: 'Min', val: pollMinutes, min: pollDays === 0 && pollHours === 0 ? 5 : 0, max: 59, set: setPollMinutes },
                              ].map((s) => (
                                <div key={s.label} style={{ background: 'var(--bg-canvas)', borderRadius: 12, padding: '7px 8px', textAlign: 'center' }}>
                                  <div style={{ fontSize: 11, fontWeight: 600, color: 'var(--ink-muted)', marginBottom: 4 }}>{s.label}</div>
                                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                                    <button type="button" disabled={s.val <= s.min} onClick={() => s.set(Math.max(s.min, s.val - 1))} style={{ fontWeight: 800, padding: '0 6px', color: s.val > s.min ? 'var(--ink-primary)' : 'var(--ink-muted)' }}>−</button>
                                    <strong style={{ fontSize: 14 }}>{s.val}</strong>
                                    <button type="button" disabled={s.val >= s.max} onClick={() => s.set(Math.min(s.max, s.val + 1))} style={{ fontWeight: 800, padding: '0 6px', color: s.val < s.max ? 'var(--ink-primary)' : 'var(--ink-muted)' }}>+</button>
                                  </div>
                                </div>
                              ))}
                            </div>
                            <button type="button" onClick={() => setAddPoll(false)} style={{ paddingTop: 4, fontSize: 13, fontWeight: 600, color: 'var(--crimson)' }}>
                              Remove poll
                            </button>
                          </div>
                        )}

                        {locationTag && (
                          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, marginTop: 4, marginBottom: 2 }}>
                            <button type="button" className="r-chip" style={{ height: 28, fontSize: 12, display: 'inline-flex', alignItems: 'center', gap: 4 }} onClick={() => setLocationTag(null)}>
                              <MapPin size={12} /> {locationTag} ×
                            </button>
                          </div>
                        )}
                      </>
                    )}
                  </div>
                </div>
              );
            })}

            {/* Connected Add to thread row */}
            <button
              type="button"
              className="composer-add-thread"
              onClick={() => {
                setThreadItems((prev) => {
                  const next = [...prev, { id: `t-${Date.now()}`, text: '', mediaItems: [] }];
                  setActiveThreadIdx(next.length - 1);
                  return next;
                });
              }}
            >
              <div style={{ width: 40, display: 'flex', justifyContent: 'center', opacity: 0.45 }}>
                <Avatar
                  initials={user.initials}
                  color={user.accentColor}
                  src={user.avatarUrl}
                  shape={user.avatarShape}
                  size={24}
                />
              </div>
              <span>Add to thread</span>
            </button>
          </>
        )}

        {mode === 'squad' && (
          <>
            {scheduled && (
              <button
                type="button"
                onClick={() => setShowScheduleSheet(true)}
                style={{
                  alignSelf: 'flex-start',
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 6,
                  fontSize: 12.5,
                  fontWeight: 600,
                  color: 'var(--brand)',
                  background: 'rgba(255,90,54,0.12)',
                  padding: '5px 11px',
                  borderRadius: 99,
                  marginBottom: 10,
                }}
              >
                <CalendarBlank size={13.5} weight="bold" />
                Scheduled for {scheduled}
              </button>
            )}
            <button
              className="tonal-card"
              style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', textAlign: 'left', padding: '11px 14px' }}
              onClick={() => setShowCommPicker((v) => !v)}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                <span className="r-comm-avatar" style={{ width: 28, height: 28, background: selectedComm?.accentColor || '#2E323B' }}>
                  {selectedComm ? selectedComm.name.slice(0, 2).toUpperCase() : 'K/'}
                </span>
                <div>
                  <div style={{ fontWeight: 700, fontSize: 14.5 }}>
                    {selectedComm ? selectedComm.slug : 'No community yet'}
                  </div>
                </div>
              </div>
              <CaretDown size={16} weight="bold" color="var(--ink-muted)" />
            </button>

            {showCommPicker && (
              <div className="tonal-card" style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                {communities.length === 0 ? (
                  <div style={{ padding: '10px 6px', fontSize: 13, color: 'var(--ink-muted)' }}>
                    Create a community in Squads to post here.
                  </div>
                ) : communities.map((c) => (
                  <button
                    key={c.slug}
                    style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '8px 6px', textAlign: 'left' }}
                    onClick={() => {
                      setSelectedCommSlug(c.slug);
                      setSelectedFlairId(null);
                      setFlair('');
                      setShowCommPicker(false);
                    }}
                  >
                    <span style={{ display: 'inline-flex', alignItems: 'center', gap: 9, fontWeight: 600, fontSize: 14 }}>
                      <span className="r-comm-avatar" style={{ background: c.accentColor || '#FF5A36' }}>
                        {c.name.slice(0, 2).toUpperCase()}
                      </span>
                      {c.slug}
                    </span>
                  </button>
                ))}
              </div>
            )}

            <input
              className="composer-title-input"
              placeholder="Title"
              value={squadTitle}
              onChange={(e) => setSquadTitle(e.target.value)}
            />

            {selectedComm && (
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap', marginTop: 2, marginBottom: 4 }}>
                {selectedFlairObj || flair.trim() ? (
                  <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                    <FlairPill
                      name={selectedFlairObj?.name || flair.trim()}
                      bgColor={selectedFlairObj?.bg_color}
                      textColor={selectedFlairObj?.text_color}
                      emoji={selectedFlairObj?.emoji}
                      modOnly={selectedFlairObj?.mod_only}
                      onClick={() => setShowFlairPicker(true)}
                    />
                    <button
                      type="button"
                      onClick={() => { setSelectedFlairId(null); setFlair(''); }}
                      aria-label="Clear tag"
                      style={{ fontSize: 12, color: 'var(--ink-muted)', padding: '2px 5px', cursor: 'pointer' }}
                    >
                      ×
                    </button>
                  </div>
                ) : (
                  <button
                    type="button"
                    onClick={() => setShowFlairPicker(true)}
                    className="r-chip"
                    style={{
                      height: 30,
                      fontSize: 12.5,
                      fontWeight: 700,
                      border: needsRequiredFlair ? '1px solid var(--brand)' : undefined,
                      color: needsRequiredFlair ? 'var(--brand)' : undefined,
                    }}
                  >
                    + Add flair &amp; tag{commRequireFlair && !maskMode ? ' (required)' : ''}
                  </button>
                )}
                {(commIsMod || selectedComm.isAdmin) && (
                  <button
                    type="button"
                    onClick={() => setShowManageFlairs(true)}
                    style={{ fontSize: 12, fontWeight: 700, color: 'var(--brand)', padding: '2px 4px', cursor: 'pointer' }}
                  >
                    Manage tags
                  </button>
                )}
              </div>
            )}

            <RichEmojiInput
              className="composer-textarea"
              style={{ minHeight: 110 }}
              placeholder="Body text (optional)"
              value={squadBody}
              onChange={(next) => setSquadBody(next)}
            />

            {squadMedia.length > 0 && (
              <div style={{ marginTop: 4 }}>
                <MediaGrid
                  media={squadMedia}
                  maxHeight={220}
                  onRemoveAt={(remIdx) => setSquadMedia((prev) => prev.filter((_, i) => i !== remIdx))}
                />
              </div>
            )}

            {fetchingPreview && !linkPreview && (
              <div style={{ fontSize: 12, color: 'var(--ink-muted)', padding: '4px 2px' }}>Loading link preview…</div>
            )}
            {linkPreview && (
              <LinkPreviewCard
                preview={linkPreview}
                compact
                onRemove={() => {
                  const typed = extractFirstUrl(squadBody);
                  setDismissedPreviewUrls((prev) => {
                    const next = new Set(prev);
                    next.add(linkPreview.url);
                    if (typed) next.add(typed);
                    return next;
                  });
                  setLinkPreview(null);
                }}
              />
            )}

            <div className="tonal-card" style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8, fontSize: 13.5, fontWeight: 600 }}>
                <EyeSlash size={17} />
                Post anonymously (Mask Mode)
              </span>
              <button className={`toggle-btn ${maskMode ? 'on' : ''}`} onClick={() => setMaskMode((v) => !v)}>
                <span className="toggle-knob" />
              </button>
            </div>
          </>
        )}
      </div>

      {(mode === 'post' || mode === 'squad') && showGallery && (() => {
        const curList = mode === 'post' ? activeItem.mediaItems : squadMedia;
        const photoCount = curList.filter((m) => m.type === 'image').length;
        const applyList = (updater: (prev: PostMediaItem[]) => PostMediaItem[]) => {
          if (mode === 'post') {
            setThreadItems((prev) => prev.map((x, i) => (i === safeActiveIdx ? { ...x, mediaItems: updater(x.mediaItems) } : x)));
          } else {
            setSquadMedia(updater);
          }
        };
        return (
          <div className="composer-quick-gallery">
            <div style={{ display: 'flex', gap: 14, alignItems: 'center', marginBottom: 8 }}>
              <button
                type="button"
                onClick={() => setMediaTrayTab('photos')}
                style={{ fontSize: 12, fontWeight: mediaTrayTab === 'photos' ? 800 : 600, color: mediaTrayTab === 'photos' ? 'var(--ink-primary)' : 'var(--ink-muted)' }}
              >
                Photos ({photoCount}/4)
              </button>
              <button
                type="button"
                onClick={() => setMediaTrayTab('videos')}
                style={{ fontSize: 12, fontWeight: mediaTrayTab === 'videos' ? 800 : 600, color: mediaTrayTab === 'videos' ? 'var(--ink-primary)' : 'var(--ink-muted)' }}
              >
                Videos
              </button>
            </div>
            <div className="gallery-tray">
              <input
                ref={photoInputRef}
                type="file"
                accept="image/*"
                multiple
                style={{ display: 'none' }}
                onChange={(e) => {
                  const files = Array.from(e.target.files || []).slice(0, 4);
                  if (!files.length) return;
                  Promise.all(
                    files.map(
                      (file) =>
                        new Promise<PostMediaItem>((resolve) => {
                          const r = new FileReader();
                          r.onload = () => resolve({ type: 'image', url: String(r.result || ''), alt: file.name });
                          r.readAsDataURL(file);
                        }),
                    ),
                  ).then((items) => {
                    applyList((prev) => [...prev.filter((m) => m.type === 'image'), ...items.filter((i) => i.url)].slice(0, 4));
                    if (mode === 'post' && safeActiveIdx === 0) setAddPoll(false);
                  });
                  e.target.value = '';
                }}
              />
              <input
                ref={videoInputRef}
                type="file"
                accept="video/*"
                style={{ display: 'none' }}
                onChange={(e) => {
                  const file = e.target.files?.[0];
                  if (!file) return;
                  const url = trackObjectUrl(URL.createObjectURL(file));
                  applyList(() => [{ type: 'video', url, durationLabel: '', alt: file.name }]);
                  if (mode === 'post' && safeActiveIdx === 0) setAddPoll(false);
                  setShowGallery(false);
                  e.target.value = '';
                }}
              />
              <button
                type="button"
                className="gallery-thumb"
                style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 4, background: 'var(--bg-card)', color: 'var(--ink-primary)', fontSize: 11, fontWeight: 700, border: '1px solid var(--border-hairline)' }}
                onClick={() => (mediaTrayTab === 'photos' ? photoInputRef.current?.click() : videoInputRef.current?.click())}
              >
                {mediaTrayTab === 'photos' ? <ImageIcon size={18} /> : <VideoCamera size={18} />}
                <span>{mediaTrayTab === 'photos' ? 'Choose photos' : 'Choose video'}</span>
              </button>
              {curList.filter((m) => (mediaTrayTab === 'photos' ? m.type === 'image' : m.type === 'video')).map((m, idx) => (
                <button
                  key={`${m.url}-${idx}`}
                  type="button"
                  className="gallery-thumb selected"
                  onClick={() => applyList((prev) => prev.filter((x) => x.url !== m.url))}
                >
                  {m.type === 'video' ? <video src={m.url} muted style={{ width: '100%', height: '100%', objectFit: 'cover' }} /> : <img src={m.url} alt={m.alt || ''} />}
                  <span className="gallery-check">{idx + 1}</span>
                </button>
              ))}
              {curList.length === 0 && (
                <div style={{ display: 'flex', alignItems: 'center', fontSize: 12, color: 'var(--ink-muted)', paddingLeft: 8 }}>
                  Pick from your device
                </div>
              )}
            </div>
          </div>
        );
      })()}

      {mentionQuery !== null && (
        <MentionSuggestions
          query={mentionQuery}
          onSelect={(handle) => {
            if (mode === 'post') {
              setThreadItems((prev) => {
                const cur = prev[safeActiveIdx]?.text ?? '';
                const next = insertMentionHandle(cur, handle);
                focusPostCursor(safeActiveIdx, next.length);
                return prev.map((x, i) => (i === safeActiveIdx ? { ...x, text: next } : x));
              });
            } else {
              setSquadBody((prev) => insertMentionHandle(prev, handle));
            }
          }}
        />
      )}

      {(mode === 'post' || mode === 'squad') && (
        <>
          {mode === 'post' && (
            <button
              type="button"
              onClick={() => setShowReplyPolicySheet(true)}
              style={{
                width: '100%',
                display: 'flex',
                alignItems: 'center',
                gap: 7,
                padding: '10px 16px',
                background: 'var(--bg-canvas)',
                color: 'var(--brand)',
                fontSize: 13.5,
                fontWeight: 700,
                textAlign: 'left',
              }}
            >
              {replyPolicyMeta.icon}
              <span>{replyPolicyMeta.label}</span>
            </button>
          )}

          <div className="composer-toolbar">
            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <button
                className="icon-btn"
                onClick={() => {
                  if (mode === 'post' && addPoll && safeActiveIdx === 0) {
                    onToast('Remove the poll to attach photos');
                  } else {
                    setMediaTrayTab('photos');
                    setShowGallery((v) => !v || mediaTrayTab !== 'photos');
                  }
                }}
                aria-label="Attach photos"
              >
                <ImageIcon size={21} weight={showGallery && mediaTrayTab === 'photos' ? 'fill' : 'regular'} color={showGallery && mediaTrayTab === 'photos' ? 'var(--brand)' : (addPoll && safeActiveIdx === 0) ? 'var(--ink-muted)' : 'var(--ink-secondary)'} />
              </button>
              <button
                className="icon-btn"
                onClick={() => {
                  if (mode === 'post' && addPoll && safeActiveIdx === 0) {
                    onToast('Remove the poll to attach photos');
                  } else {
                    setShowArCamera(true);
                  }
                }}
                aria-label="Take photo with camera"
                title="Take photo / AR filters"
              >
                <Camera size={21} weight="regular" color="var(--ink-secondary)" />
              </button>
              <button
                className="icon-btn"
                onClick={() => {
                  if (mode === 'post' && addPoll && safeActiveIdx === 0) {
                    onToast('Remove the poll to attach a video');
                  } else {
                    setMediaTrayTab('videos');
                    setShowGallery((v) => !v || mediaTrayTab !== 'videos');
                  }
                }}
                aria-label="Attach video"
              >
                <VideoCamera size={21} weight={showGallery && mediaTrayTab === 'videos' ? 'fill' : 'regular'} color={showGallery && mediaTrayTab === 'videos' ? 'var(--brand)' : (addPoll && safeActiveIdx === 0) ? 'var(--ink-muted)' : 'var(--ink-secondary)'} />
              </button>
              <button
                type="button"
                className="icon-btn"
                onClick={() => {
                  if (mode === 'post' && addPoll && safeActiveIdx === 0) {
                    onToast('Remove the poll to attach a GIF');
                  } else {
                    setGifEmojiTab((v) => (v === 'gif' ? null : 'gif'));
                  }
                }}
                aria-label="Attach GIF"
                style={{ fontSize: 10.5, fontWeight: 800, color: gifEmojiTab === 'gif' ? 'var(--brand)' : 'var(--ink-secondary)' }}
              >
                <span style={{ border: '1.2px solid currentColor', borderRadius: 4, padding: '1px 4px', lineHeight: 1.15 }}>GIF</span>
              </button>
              <button
                type="button"
                className="icon-btn"
                onClick={() => setGifEmojiTab((v) => (v === 'custom' ? null : 'custom'))}
                aria-label="Insert emoji"
              >
                <Smiley size={20} weight={gifEmojiTab === 'custom' || gifEmojiTab === 'emoji' ? 'fill' : 'regular'} color={gifEmojiTab === 'custom' || gifEmojiTab === 'emoji' ? 'var(--brand)' : 'var(--ink-secondary)'} />
              </button>
              {(() => {
                const draftText = mode === 'post' ? currentText : squadBody;
                const scq = activeEmojiShortcodeQuery(draftText);
                return scq ? (
                  <EmojiShortcodeSuggestions
                    query={scq}
                    onSelect={(em) => {
                      if (mode === 'post') {
                        setThreadItems((prev) => prev.map((x, i) => (i === safeActiveIdx ? { ...x, text: insertEmojiToken(x.text, em) } : x)));
                      } else {
                        setSquadBody((b) => insertEmojiToken(b, em));
                      }
                    }}
                  />
                ) : null;
              })()}
              {gifEmojiTab && (
                <GifAndEmojiPicker
                  initialTab={gifEmojiTab}
                  allowGif={true}
                  onSelectGif={(gif) => {
                    const item: PostMediaItem = { url: gif.url, type: 'image' };
                    if (mode === 'post') {
                      setThreadItems((prev) => prev.map((x, i) => (i === safeActiveIdx ? { ...x, mediaItems: [...x.mediaItems.slice(0, 3), item] } : x)));
                    } else {
                      setSquadMedia((prev) => [...prev.slice(0, 3), item]);
                    }
                    setGifEmojiTab(null);
                  }}
                  onSelectEmoji={(emText) => {
                    trackEmojiUsageInText(emText);
                    if (mode === 'post') {
                      setThreadItems((prev) => prev.map((x, i) => (i === safeActiveIdx ? { ...x, text: x.text + emText } : x)));
                    } else {
                      setSquadBody((b) => b + emText);
                    }
                    setGifEmojiTab(null);
                  }}
                  onClose={() => setGifEmojiTab(null)}
                />
              )}
              {mode === 'post' && (
                <>
                  <button
                    className="icon-btn"
                    onClick={() => {
                      if (mainItem.mediaItems.length > 0 && !addPoll) {
                        setThreadItems((prev) => prev.map((x, i) => (i === 0 ? { ...x, mediaItems: [] } : x)));
                        setShowGallery(false);
                      }
                      setActiveThreadIdx(0);
                      setAddPoll((v) => !v);
                    }}
                    aria-label="Poll"
                  >
                    <ChartBar size={21} weight={addPoll ? 'fill' : 'regular'} color={addPoll ? 'var(--brand)' : 'var(--ink-secondary)'} />
                  </button>
                  <button
                    className="icon-btn"
                    onClick={() => setLocationTag((l) => (l ? null : `Akoka, ${campus}`))}
                    aria-label="Location"
                  >
                    <MapPin size={20} weight={locationTag ? 'fill' : 'regular'} color={locationTag ? 'var(--brand)' : 'var(--ink-secondary)'} />
                  </button>
                  <button
                    className="icon-btn"
                    onClick={() => {
                      if (addPoll) {
                        onToast('Polls publish immediately — remove poll to schedule');
                      } else {
                        setShowScheduleSheet(true);
                      }
                    }}
                    aria-label="Schedule"
                  >
                    <CalendarBlank size={20} weight={scheduled ? 'fill' : 'regular'} color={scheduled ? 'var(--brand)' : 'var(--ink-secondary)'} />
                  </button>
                  <button
                    className="icon-btn"
                    onClick={() =>
                      setThreadItems((prev) => {
                        const cur = prev[safeActiveIdx]?.text ?? '';
                        const next = `${cur}${cur && !cur.endsWith(' ') ? ' ' : ''}@`;
                        focusPostCursor(safeActiveIdx, next.length);
                        return prev.map((x, i) => (i === safeActiveIdx ? { ...x, text: next } : x));
                      })
                    }
                    aria-label="Mention someone"
                  >
                    <At size={20} weight="regular" color="var(--ink-secondary)" />
                  </button>
                  <button
                    className="icon-btn"
                    onClick={() =>
                      setThreadItems((prev) => {
                        const cur = prev[safeActiveIdx]?.text ?? '';
                        const next = `${cur}${cur && !cur.endsWith(' ') ? ' ' : ''}#${campus} `;
                        focusPostCursor(safeActiveIdx, next.length);
                        return prev.map((x, i) => (i === safeActiveIdx ? { ...x, text: next } : x));
                      })
                    }
                    aria-label="Insert campus tag"
                  >
                    <Hash size={20} weight="regular" color="var(--ink-secondary)" />
                  </button>
                  {onOpenCreateSpace && (
                    <button
                      className="icon-btn"
                      onClick={() => {
                        onClose();
                        onOpenCreateSpace();
                      }}
                      aria-label="Start or schedule Space"
                      title="Start or schedule Space"
                    >
                      <Broadcast size={20} weight="regular" color="var(--brand)" />
                    </button>
                  )}
                </>
              )}
            </div>

            {mode === 'post' && (
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                {charCount > 240 && (
                  <span style={{ fontSize: 12, fontWeight: 600, color: ringColor }}>
                    {maxChars - charCount}
                  </span>
                )}
                <svg width="24" height="24" viewBox="0 0 24 24" aria-label={`${charCount} of ${maxChars} characters`}>
                  <circle cx="12" cy="12" r="9" fill="none" stroke="var(--border-strong)" strokeWidth="2.2" />
                  <circle
                    cx="12"
                    cy="12"
                    r="9"
                    fill="none"
                    stroke={ringColor}
                    strokeWidth="2.2"
                    strokeDasharray={ringCircumference}
                    strokeDashoffset={ringCircumference * (1 - ringRatio)}
                    strokeLinecap="round"
                    transform="rotate(-90 12 12)"
                  />
                </svg>
              </div>
            )}
          </div>
        </>
      )}

      {showReplyPolicySheet && (
        <div className="sheet-backdrop" style={{ ...policySheet.backdropStyle, zIndex: 265 }} onClick={() => setShowReplyPolicySheet(false)}>
          <div className="sheet-panel verified-sheet-panel" style={policySheet.panelStyle} onClick={(e) => e.stopPropagation()}>
            <div {...policySheet.handleProps}><div className="sheet-handle" /></div>
            <div style={{ padding: '6px 20px max(28px, calc(18px + var(--safe-bottom)))', display: 'flex', flexDirection: 'column', gap: 6, overflowY: 'auto', flex: '1 1 auto' }}>
              <strong style={{ fontSize: 19, fontWeight: 800, color: 'var(--ink-primary)' }}>Who can reply?</strong>
              <span style={{ fontSize: 13.5, color: 'var(--ink-muted)', marginBottom: 8 }}>
                Choose who can reply to this post. Anyone mentioned can always reply.
              </span>
              {([
                { key: 'everyone', title: 'Everyone', icon: <Globe size={20} color="#fff" weight="bold" /> },
                { key: 'following', title: 'Accounts you follow', icon: <Users size={20} color="#fff" weight="bold" /> },
                { key: 'verified', title: 'Verified accounts', icon: <SealCheck size={20} color="#fff" weight="fill" /> },
                { key: 'mentioned', title: 'Only accounts you mention', icon: <At size={20} color="#fff" weight="bold" /> },
              ] as const).map((opt) => (
                <button
                  key={opt.key}
                  type="button"
                  onClick={() => { setReplyPolicy(opt.key); setShowReplyPolicySheet(false); }}
                  style={{ display: 'flex', alignItems: 'center', gap: 14, padding: '10px 4px', textAlign: 'left' }}
                >
                  <span style={{ width: 40, height: 40, borderRadius: '50%', background: 'var(--brand)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                    {opt.icon}
                  </span>
                  <strong style={{ flex: 1, fontSize: 15, color: 'var(--ink-primary)' }}>{opt.title}</strong>
                  {replyPolicy === opt.key && <Check size={18} weight="bold" color="var(--brand)" />}
                </button>
              ))}
            </div>
          </div>
        </div>
      )}

      {scheduleSheetOverlay}
      {unsavedDialogOverlay}

      {showFlairPicker && selectedComm && (
        <FlairPickerModal
          communitySlug={selectedComm.slug}
          flairs={commFlairs}
          selectedFlairId={selectedFlairObj?.id ?? selectedFlairId}
          requirePostFlair={commRequireFlair && !maskMode}
          isAdmin={Boolean(commIsMod || selectedComm.isAdmin)}
          onSelect={(f) => {
            if (!f) {
              setSelectedFlairId(null);
              setFlair('');
            } else {
              setSelectedFlairId(f.id);
              setFlair(f.name);
            }
          }}
          onOpenManage={() => {
            setShowFlairPicker(false);
            setShowManageFlairs(true);
          }}
          onClose={() => setShowFlairPicker(false)}
        />
      )}

      {showManageFlairs && selectedComm && (
        <ManageCommunityFlairsModal
          communitySlug={selectedComm.slug}
          initialFlairs={commFlairs}
          initialRequirePostFlair={commRequireFlair}
          onUpdated={(nextFlairs, nextReq) => {
            setCommFlairs(nextFlairs);
            setCommRequireFlair(nextReq);
            if (selectedFlairId && !nextFlairs.some((f) => f.id === selectedFlairId)) {
              setSelectedFlairId(null);
              setFlair('');
            }
          }}
          onToast={onToast}
          onClose={() => setShowManageFlairs(false)}
        />
      )}
      {showArCamera && (
        <KruzCameraModal
          onClose={() => setShowArCamera(false)}
          onToast={onToast}
          onCapture={({ previewUrl, type, filterId }) => {
            setShowArCamera(false);
            if (mode === 'post') {
              setThreadItems((prev) =>
                prev.map((it, idx) =>
                  idx === safeActiveIdx && it.mediaItems.length < 4
                    ? { ...it, mediaItems: [...it.mediaItems, { url: previewUrl, type }] }
                    : it,
                ),
              );
              onToast(filterId !== 'none' ? 'Captured with lens' : 'Captured from camera');
            } else if (mode === 'squad') {
              setSquadMedia((prev) => (prev.length < 4 ? [...prev, { url: previewUrl, type }] : prev));
              onToast(filterId !== 'none' ? 'Captured with lens' : 'Captured from camera');
            } else if (mode === 'reel') {
              setReelVideoUrl(previewUrl);
              setReelReady(true);
              onToast('Reel media captured');
            }
          }}
        />
      )}
    </div>
  );
}
