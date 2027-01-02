import { useEffect, useMemo, useRef, useState } from 'react';
import {
  Broadcast,
  CaretDown,
  CaretRight,
  HandPalm,
  Microphone,
  MicrophoneSlash,
  PaperPlaneRight,
  Waveform,
  X,
} from '@phosphor-icons/react';
import { supabase } from '../services/supabase';
import {
  getSpaceRoomState,
  moderateSpaceParticipant,
  saveSpaceRecording,
  sendSpaceMessage,
  sendSpaceReaction,
  setSpaceMute,
  toggleSpaceHand,
  uploadKruzMedia,
  type SpaceRoomMessage,
  type SpaceRoomParticipant,
} from '../services/kruzApi';
import type { AudioSpace } from '../types';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';
import { KruzRtcSession } from '../services/kruzRtcEngine';
import { clearWebMediaSession, updateWebMediaSession } from '../services/mediaSession';

interface SpaceMiniPlayerProps {
  space: AudioSpace;
  currentUserId?: string;
  initialExpanded?: boolean;
  isHost?: boolean;
  onLeave: () => void;
  onEndSpace?: () => void;
  onRecordingSaved?: (spaceId: string, audioUrl: string, durationSec?: number) => void;
  onOpenProfile?: (handle: string) => void;
  onToast: (msg: string) => void;
}

interface FloatingReaction {
  localId: string;
  emoji: string;
  xPct: number;
}

const QUICK_REACTS = ['🔥', '😂', '👏', '💯', '❤️'];
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Full-Screen X-style Live Audio Space Room with matching-shape speaking rings, real mic/moderation controls & live floating reactions. */
export function SpaceMiniPlayer({
  space,
  currentUserId = '',
  initialExpanded = true,
  isHost = false,
  onLeave,
  onEndSpace,
  onRecordingSaved,
  onOpenProfile,
  onToast,
}: SpaceMiniPlayerProps) {
  const [expanded, setExpanded] = useState(initialExpanded);
  const [handRaised, setHandRaised] = useState(false);
  const [selfMuted, setSelfMuted] = useState(!isHost);
  const [draft, setDraft] = useState('');
  const [confirmEnd, setConfirmEnd] = useState(false);
  const [modTarget, setModTarget] = useState<SpaceRoomParticipant | null>(null);
  const [participants, setParticipants] = useState<SpaceRoomParticipant[]>([]);
  const [messages, setMessages] = useState<SpaceRoomMessage[]>([]);
  const [listenerCount, setListenerCount] = useState(Math.max(1, space.listeners));
  const [floatingReactions, setFloatingReactions] = useState<FloatingReaction[]>([]);
  const [avatarReactions, setAvatarReactions] = useState<Record<string, string>>({});
  const seenRxRef = useRef<Set<string>>(new Set());
  const firstPollRef = useRef(true);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const chunksRef = useRef<BlobPart[]>([]);
  const recStartRef = useRef<number>(0);
  const [isRecordingAudio, setIsRecordingAudio] = useState(false);
  const [isUploadingReplay, setIsUploadingReplay] = useState(false);
  const [rtcConnected, setRtcConnected] = useState(false);
  const [rtcSpeakingIds, setRtcSpeakingIds] = useState<string[]>([]);
  const rtcRef = useRef<KruzRtcSession | null>(null);
  const isUuidSpace = UUID_RE.test(space.id);

  // Real browser microphone recording for Host when Record Space is enabled (stays active even when minimized)
  useEffect(() => {
    if (!isHost || !isUuidSpace || !space.recordSpace) return;
    if (recorderRef.current || typeof navigator === 'undefined' || !navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
      return;
    }
    let cancelled = false;
    let watchdog: number | null = null;
    void navigator.mediaDevices.getUserMedia({ audio: true }).then((stream) => {
      if (cancelled) {
        stream.getTracks().forEach((t) => t.stop());
        return;
      }
      streamRef.current = stream;
      const mime = MediaRecorder.isTypeSupported('audio/mp4')
        ? 'audio/mp4'
        : MediaRecorder.isTypeSupported('audio/webm;codecs=opus')
          ? 'audio/webm;codecs=opus'
          : MediaRecorder.isTypeSupported('audio/webm')
            ? 'audio/webm'
            : MediaRecorder.isTypeSupported('audio/ogg')
              ? 'audio/ogg'
              : '';
      const startRecorder = (selectedMime: string) => {
        const mr = selectedMime
          ? new MediaRecorder(stream, { mimeType: selectedMime, audioBitsPerSecond: 48000 })
          : new MediaRecorder(stream);
        chunksRef.current = [];
        mr.ondataavailable = (ev) => {
          if (ev.data && ev.data.size > 0) chunksRef.current.push(ev.data);
        };
        mr.start(1000);
        recorderRef.current = mr;
        recStartRef.current = Date.now();
        setIsRecordingAudio(true);
        return mr;
      };
      const firstMr = startRecorder(mime);
      watchdog = window.setTimeout(() => {
        if (!cancelled && recorderRef.current === firstMr && chunksRef.current.length === 0 && mime) {
          try { firstMr.stop(); } catch { /* ignore */ }
          try { startRecorder(''); } catch { /* ignore */ }
        }
      }, 2500);
    }).catch(() => {
      setIsRecordingAudio(false);
    });
    return () => {
      cancelled = true;
      if (watchdog !== null) window.clearTimeout(watchdog);
    };
  }, [space.id, isHost, isUuidSpace, space.recordSpace]);

  useEffect(() => {
    return () => {
      try {
        if (recorderRef.current && recorderRef.current.state !== 'inactive') recorderRef.current.stop();
      } catch { /* ignore */ }
      streamRef.current?.getTracks().forEach((t) => t.stop());
      recorderRef.current = null;
      streamRef.current = null;
    };
  }, []);

  const stopAndUploadRecording = async (): Promise<void> => {
    const mr = recorderRef.current;
    const stream = streamRef.current;
    const started = recStartRef.current;
    recorderRef.current = null;
    streamRef.current = null;
    setIsRecordingAudio(false);
    if (!mr) {
      stream?.getTracks().forEach((t) => t.stop());
      return;
    }
    const blob: Blob = await new Promise((resolve) => {
      mr.onstop = () => {
        const mime = mr.mimeType || 'audio/webm';
        resolve(new Blob(chunksRef.current, { type: mime }));
      };
      try {
        if (mr.state !== 'inactive') mr.stop();
        else resolve(new Blob(chunksRef.current, { type: mr.mimeType || 'audio/webm' }));
      } catch {
        resolve(new Blob([]));
      }
    });
    stream?.getTracks().forEach((t) => t.stop());
    if (blob.size < 64 || !currentUserId || !isUuidSpace) return;
    setIsUploadingReplay(true);
    try {
      const cleanMime = (blob.type || 'audio/mp4').split(';')[0].trim() || 'audio/mp4';
      const safeMime = ['audio/mp4', 'audio/webm', 'audio/ogg', 'audio/mpeg'].includes(cleanMime) ? cleanMime : 'audio/mp4';
      const ext = safeMime.includes('mp4') ? 'm4a' : safeMime.includes('ogg') ? 'ogg' : 'webm';
      const file = new File([blob], `replay_${space.id}.${ext}`, { type: safeMime });
      const url = await uploadKruzMedia(currentUserId, file, 'spaces');
      if (url) {
        const durSec = started > 0 ? Math.max(1, Math.round((Date.now() - started) / 1000)) : undefined;
        await saveSpaceRecording(space.id, url, durSec);
        onRecordingSaved?.(space.id, url, durSec);
        onToast('Space replay saved');
      } else {
        onToast('Could not save Space recording');
      }
    } catch {
      onToast('Could not save Space recording');
    } finally {
      setIsUploadingReplay(false);
    }
  };

  const spawnFloatingEmoji = (emoji: string, userId?: string) => {
    const localId = `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
    const xPct = 14 + Math.random() * 72;
    setFloatingReactions((prev) => [...prev.slice(-16), { localId, emoji, xPct }]);
    if (userId) {
      setAvatarReactions((prev) => ({ ...prev, [userId]: emoji }));
      window.setTimeout(() => {
        setAvatarReactions((prev) => {
          if (prev[userId] !== emoji) return prev;
          const next = { ...prev };
          delete next[userId];
          return next;
        });
      }, 2800);
    }
    window.setTimeout(() => {
      setFloatingReactions((prev) => prev.filter((r) => r.localId !== localId));
    }, 2400);
  };

  useEffect(() => {
    if (!isUuidSpace || !expanded) return;
    let active = true;
    const refreshState = async () => {
      const res = await getSpaceRoomState(space.id);
      if (!active || !res || !res.ok) return;
      if (res.status === 'ended' && !isHost) {
        onToast('This Space has ended');
        onLeave();
        return;
      }
      setListenerCount(Math.max(1, res.listenersCount));
      if (res.participants.length > 0) {
        setParticipants(res.participants);
        const mine = res.participants.find((pt) => pt.userId === currentUserId);
        if (mine) {
          setSelfMuted(mine.isMuted);
          setHandRaised(mine.handRaised);
        }
      }
      setMessages(res.messages);
      for (const rx of res.reactions) {
        if (!rx.id || seenRxRef.current.has(rx.id)) continue;
        seenRxRef.current.add(rx.id);
        if (!firstPollRef.current) {
          spawnFloatingEmoji(rx.emoji, rx.userId);
        }
      }
      firstPollRef.current = false;
    };
    void refreshState();

    const channel = supabase
      .channel(`space-room-${space.id}`)
      .on(
        'postgres_changes',
        { event: '*', schema: 'public', table: 'space_participants', filter: `space_id=eq.${space.id}` },
        () => { void refreshState(); },
      )
      .on(
        'postgres_changes',
        { event: 'INSERT', schema: 'public', table: 'space_messages', filter: `space_id=eq.${space.id}` },
        () => { void refreshState(); },
      )
      .on(
        'postgres_changes',
        { event: 'INSERT', schema: 'public', table: 'space_reactions', filter: `space_id=eq.${space.id}` },
        (payload) => {
          const row = payload.new as Record<string, any> | undefined;
          if (row?.id && !seenRxRef.current.has(String(row.id))) {
            seenRxRef.current.add(String(row.id));
            spawnFloatingEmoji(String(row.emoji || '🔥'), row.user_id ? String(row.user_id) : undefined);
          }
        },
      )
      .on(
        'postgres_changes',
        { event: 'UPDATE', schema: 'public', table: 'audio_spaces', filter: `id=eq.${space.id}` },
        (payload) => {
          const row = payload.new as Record<string, any> | undefined;
          if (row && (row.status === 'ended' || row.is_live === false) && !isHost) {
            onToast('This Space has ended');
            onLeave();
          }
        },
      )
      .subscribe();

    return () => {
      active = false;
      void supabase.removeChannel(channel);
    };
  }, [space.id, isUuidSpace, expanded, currentUserId, isHost]);

  const effectiveParticipants = useMemo<SpaceRoomParticipant[]>(() => {
    if (participants.length > 0) return participants;
    const h = space.speakers[0];
    const isSq = Boolean(space.hostIsSquare || h?.isSquare);
    const tier = space.hostIsGov ? 'gov_school' : isSq ? 'org_starter' : space.hostVerified ? 'premium' : 'free';
    return [{
      userId: space.hostId || (isHost ? currentUserId : 'host'),
      name: h?.name || space.hostName || 'Host',
      handle: space.hostHandle || 'host',
      avatarUrl: h?.avatarUrl || space.hostAvatarUrl,
      accountTier: tier,
      avatarShape: isSq ? 'square' : 'circle',
      affiliatedOrg: space.hostAffiliatedOrg,
      affiliatedOrgAvatarUrl: space.hostAffiliatedOrgAvatarUrl,
      role: 'host',
      isMuted: isHost ? selfMuted : !(h?.speaking ?? true),
      handRaised: false,
      speaking: isHost ? !selfMuted : (h?.speaking ?? space.isLive),
    }];
  }, [participants, space, selfMuted, isHost, currentUserId]);

  const meRow = effectiveParticipants.find((pt) => pt.userId === currentUserId);
  const iAmHost = isHost || Boolean(space.hostId && space.hostId === currentUserId) || meRow?.role === 'host';
  const iAmModerator = iAmHost || meRow?.role === 'cohost';
  const iAmOnStage = iAmHost || meRow?.role === 'cohost' || meRow?.role === 'speaker';

  // Real-time WebRTC audio session for this Space (listeners do NOT get prompted for mic)
  useEffect(() => {
    if (!isUuidSpace) return;
    const rtc = new KruzRtcSession({
      room: `space:${space.id}`,
      mode: 'space',
      role: iAmOnStage ? 'speaker' : 'listener',
      displayName: meRow?.name || space.hostName || 'Listener',
      initialMuted: selfMuted,
      initialCamOn: false,
      onStateChange: (next) => {
        setRtcConnected(next.connected);
        setRtcSpeakingIds(next.speakingIds);
      },
    });
    rtcRef.current = rtc;
    return () => {
      rtc.destroy();
      rtcRef.current = null;
      setRtcConnected(false);
      setRtcSpeakingIds([]);
    };
  }, [space.id, isUuidSpace]);

  useEffect(() => {
    rtcRef.current?.setMuted(selfMuted);
  }, [selfMuted]);

  useEffect(() => {
    void rtcRef.current?.setRole(iAmOnStage ? 'speaker' : 'listener');
  }, [iAmOnStage]);

  useEffect(() => {
    updateWebMediaSession({
      title: space.title || 'Live Space',
      artist: `Live Space · ${Math.max(1, listenerCount)} listening`,
      artworkUrl: space.hostAvatarUrl,
      isPlaying: true,
      canSeek: false,
      onPlayPause: () => { void handleToggleMic(); },
      onStop: () => (iAmHost ? setConfirmEnd(true) : onLeave()),
    });
    return () => { clearWebMediaSession(); };
  }, [space.id, space.title, listenerCount]);

  const stageParticipants = effectiveParticipants.filter((pt) => pt.role === 'host' || pt.role === 'cohost' || pt.role === 'speaker');
  const requestParticipants = effectiveParticipants.filter((pt) => pt.role === 'listener' && pt.handRaised);
  const listenerParticipants = effectiveParticipants.filter((pt) => pt.role === 'listener' && !pt.handRaised);
  const totalListening = Math.max(1, listenerCount, effectiveParticipants.length);
  const othersListening = Math.max(0, totalListening - stageParticipants.length);

  const handleToggleMic = async () => {
    const next = !selfMuted;
    setSelfMuted(next);
    const mr = recorderRef.current;
    if (mr) {
      try {
        if (next && mr.state === 'recording') mr.pause();
        else if (!next && mr.state === 'paused') mr.resume();
      } catch { /* ignore */ }
    }
    setParticipants((prev) => prev.map((pt) => (pt.userId === currentUserId ? { ...pt, isMuted: next, speaking: !next } : pt)));
    if (isUuidSpace) {
      const ok = await setSpaceMute(space.id, next);
      if (!ok) {
        setSelfMuted(!next);
        onToast('Could not update microphone');
        return;
      }
    }
    onToast(next ? 'Microphone muted' : "You're live — mic on");
  };

  const handleToggleHand = async () => {
    const next = !handRaised;
    setHandRaised(next);
    if (isUuidSpace) {
      const ok = await toggleSpaceHand(space.id, next);
      if (!ok) {
        setHandRaised(!next);
        onToast('Could not update request');
        return;
      }
    }
    onToast(next ? 'Requested to speak — host notified' : 'Request cancelled');
  };

  const handleModerate = async (
    target: SpaceRoomParticipant | null,
    action: 'approve_speaker' | 'invite_speaker' | 'move_to_listener' | 'decline_hand' | 'mute' | 'mute_all' | 'make_cohost' | 'remove',
    msg: string,
  ) => {
    if (!isUuidSpace) {
      onToast(msg);
      setModTarget(null);
      return;
    }
    const ok = await moderateSpaceParticipant(space.id, target?.userId ?? null, action);
    if (ok) {
      onToast(msg);
      setModTarget(null);
      const latest = await getSpaceRoomState(space.id);
      if (latest?.ok) {
        setParticipants(latest.participants);
        setListenerCount(Math.max(1, latest.listenersCount));
      }
    } else {
      onToast('Action failed');
    }
  };

  const handleReact = async (emoji: string) => {
    spawnFloatingEmoji(emoji, currentUserId || effectiveParticipants[0]?.userId);
    if (isUuidSpace) {
      const res = await sendSpaceReaction(space.id, emoji);
      if (res.id) seenRxRef.current.add(res.id);
    }
  };

  const sendMsg = async () => {
    const clean = draft.trim();
    if (!clean) return;
    setDraft('');
    setMessages((prev) => [...prev, {
      id: `local-${Date.now()}`,
      userId: currentUserId,
      name: 'You',
      handle: 'you',
      accountTier: 'free',
      avatarShape: 'circle',
      body: clean,
      createdAt: new Date().toISOString(),
    }]);
    if (isUuidSpace) {
      await sendSpaceMessage(space.id, clean);
    }
  };

  if (expanded) {
    return (
      <div className="space-room-page" style={{ overflow: 'hidden' }}>
        <header className="space-room-header">
          <button className="top-circle-btn" onClick={() => setExpanded(false)} aria-label="Minimize space">
            <CaretDown size={18} weight="bold" />
          </button>

          <span className="space-live-pill">
            <span className="live-dot" />
            {rtcConnected ? 'LIVE AUDIO' : 'LIVE'} · {totalListening} listening{isRecordingAudio ? ' · REC' : isUploadingReplay ? ' · Saving' : ''}
          </span>

          <button className="space-leave-pill" onClick={() => (iAmHost ? setConfirmEnd(true) : onLeave())}>
            {iAmHost ? 'End' : 'Leave'}
          </button>
        </header>

        {confirmEnd && (
          <div style={{ margin: '6px 16px 0', padding: '12px 16px', borderRadius: 16, background: 'var(--bg-subtle)', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
            <span style={{ fontSize: 13, fontWeight: 600, color: 'var(--ink-primary)' }}>End this Space for everyone?</span>
            <div style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
              <button type="button" onClick={() => setConfirmEnd(false)} style={{ fontSize: 12.5, fontWeight: 600, color: 'var(--ink-secondary)' }}>Cancel</button>
              <button
                type="button"
                disabled={isUploadingReplay}
                onClick={() => {
                  setConfirmEnd(false);
                  void (async () => {
                    if (recorderRef.current) await stopAndUploadRecording();
                    (onEndSpace || onLeave)();
                  })();
                }}
                style={{ fontSize: 12.5, fontWeight: 700, color: '#FFFFFF', background: 'var(--crimson, #EF4444)', borderRadius: 99, padding: '5px 14px' }}
              >
                {isUploadingReplay ? 'Saving...' : 'End'}
              </button>
            </div>
          </div>
        )}

        <div className="full-page-scroll" style={{ padding: '10px 16px 20px', display: 'flex', flexDirection: 'column', gap: 18 }}>
          <div>
            <span className="r-chip" style={{ height: 26, fontSize: 11.5, marginBottom: 8, display: 'inline-flex', alignItems: 'center' }}>
              {space.campus} · {space.topic}
            </span>
            <h1 style={{ margin: '4px 0 0', fontSize: 22, fontWeight: 800, letterSpacing: '-0.025em', lineHeight: 1.25 }}>
              {space.title}
            </h1>
          </div>

          {/* STAGE */}
          <div>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 12 }}>
              <span style={{ fontSize: 11, fontWeight: 700, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: '0.06em' }}>
                Stage · {stageParticipants.length} {stageParticipants.length === 1 ? 'speaker' : 'speakers'}
              </span>
              {iAmModerator && stageParticipants.some((pt) => pt.userId !== space.hostId && !pt.isMuted) && (
                <button
                  type="button"
                  onClick={() => void handleModerate(null, 'mute_all', 'Muted all speakers')}
                  style={{ fontSize: 11.5, fontWeight: 600, color: 'var(--ink-secondary)', background: 'var(--bg-card)', borderRadius: 99, padding: '4px 11px' }}
                >
                  Mute all
                </button>
              )}
            </div>
            <div className="space-speakers-grid" style={{ gridTemplateColumns: stageParticipants.length === 2 || stageParticipants.length === 4 ? 'repeat(2, minmax(0, 1fr))' : undefined }}>
              {stageParticipants.map((s) => {
                const isSq = s.avatarShape === 'square';
                const canManage = iAmModerator && s.userId !== currentUserId;
                const activeEmoji = avatarReactions[s.userId];
                const isOrg = s.accountTier.startsWith('org_');
                const isGov = s.accountTier === 'gov_school' || s.accountTier === 'gov';
                const isActivelySpeaking = rtcSpeakingIds.includes(s.userId) || (!s.isMuted && s.speaking);
                const roleLabel = isActivelySpeaking ? 'Speaking' : s.role === 'host' ? 'Host · Muted' : s.role === 'cohost' ? 'Co-host' : 'Speaker';
                return (
                  <button
                    key={s.userId}
                    type="button"
                    disabled={!canManage && !s.handle}
                    onClick={() => {
                      if (canManage) setModTarget(s);
                      else if (s.handle) {
                        setExpanded(false);
                        onOpenProfile?.(s.handle);
                      }
                    }}
                    className="space-speaker-tile"
                    style={{
                      border: 'none',
                      padding: '16px 10px',
                      borderRadius: 20,
                      cursor: canManage ? 'pointer' : 'default',
                    }}
                  >
                    <div
                      className={`space-avatar-ring ${isActivelySpeaking ? 'speaking' : ''} ${isSq ? 'is-square' : ''}`}
                      style={{ borderRadius: isSq ? '26%' : '50%' }}
                    >
                      <Avatar initials={s.name.slice(0, 2).toUpperCase()} color="#2E323B" src={s.avatarUrl} shape={s.avatarShape} size={58} />
                      {activeEmoji && (
                        <span className="space-avatar-react-bubble">{activeEmoji}</span>
                      )}
                      <span className={`space-mic-badge ${isActivelySpeaking ? 'speaking' : ''}`} style={{ borderRadius: isSq ? 7 : '50%' }}>
                        {isActivelySpeaking ? <Waveform size={11} weight="bold" /> : <MicrophoneSlash size={11} weight="bold" />}
                      </span>
                    </div>
                    <div style={{ display: 'inline-flex', alignItems: 'center', gap: 3, maxWidth: '100%' }}>
                      <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                        {s.name}
                      </strong>
                      {s.accountTier !== 'free' && <VerifiedSeal size={12} variant={isOrg ? 'org' : isGov ? 'gov' : 'premium'} />}
                      {s.affiliatedOrg && <AffiliateBadge orgName={s.affiliatedOrg} avatarUrl={s.affiliatedOrgAvatarUrl} size={12} />}
                    </div>
                    <span style={{ fontSize: 11.5, color: isActivelySpeaking ? 'var(--brand)' : 'var(--ink-muted)', fontWeight: isActivelySpeaking ? 600 : 500 }}>
                      {roleLabel}
                    </span>
                  </button>
                );
              })}
            </div>
          </div>

          {/* HOST SPEAKER REQUESTS */}
          {iAmModerator && requestParticipants.length > 0 && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--brand)', letterSpacing: '0.06em' }}>
                REQUESTS TO SPEAK · {requestParticipants.length}
              </div>
              {requestParticipants.map((req) => (
                <div
                  key={req.userId}
                  style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '10px 12px', borderRadius: 16, background: 'var(--bg-subtle)' }}
                >
                  <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                    <Avatar initials={req.name.slice(0, 2).toUpperCase()} color="#2E323B" src={req.avatarUrl} shape={req.avatarShape} size={36} />
                    <div>
                      <strong style={{ fontSize: 13, display: 'block' }}>{req.name}</strong>
                      <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>@{req.handle}</span>
                    </div>
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <button
                      type="button"
                      onClick={() => void handleModerate(req, 'approve_speaker', `${req.name} can now speak`)}
                      style={{ background: 'var(--brand)', color: '#FFFFFF', borderRadius: 99, padding: '6px 12px', fontSize: 12, fontWeight: 700 }}
                    >
                      Allow
                    </button>
                    <button
                      type="button"
                      onClick={() => void handleModerate(req, 'decline_hand', 'Dismissed request')}
                      style={{ width: 28, height: 28, borderRadius: '50%', background: 'var(--bg-card)', color: 'var(--ink-secondary)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}
                      aria-label="Decline"
                    >
                      <X size={12} weight="bold" />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}

          {/* LISTENERS */}
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '11px 14px', borderRadius: 16, background: 'var(--bg-subtle)' }}>
              <div style={{ display: 'inline-flex' }}>
                {effectiveParticipants.slice(0, 3).map((s, idx) => (
                  <span key={s.userId} style={{ marginLeft: idx === 0 ? 0 : -8, border: '2px solid var(--bg-subtle)', borderRadius: s.avatarShape === 'square' ? 7 : '50%' }}>
                    <Avatar initials={s.name.slice(0, 2).toUpperCase()} color="#2E323B" src={s.avatarUrl} shape={s.avatarShape} size={24} />
                  </span>
                ))}
              </div>
              <span style={{ fontSize: 12.5, color: 'var(--ink-secondary)' }}>
                {othersListening === 0 ? "You're the first here · Data Saver audio" : (
                  <><strong>{othersListening}</strong> {othersListening === 1 ? 'other' : 'others'} listening · Data Saver audio</>
                )}
              </span>
            </div>

            {listenerParticipants.length > 0 && (
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, minmax(0, 1fr))', gap: 8 }}>
                {listenerParticipants.map((lp) => {
                  const canInvite = iAmModerator && lp.userId !== currentUserId;
                  return (
                    <button
                      key={lp.userId}
                      type="button"
                      disabled={!canInvite && !lp.handle}
                      onClick={() => {
                        if (canInvite) setModTarget(lp);
                        else if (lp.handle) {
                          setExpanded(false);
                          onOpenProfile?.(lp.handle);
                        }
                      }}
                      style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 4, padding: '6px 2px', cursor: canInvite ? 'pointer' : 'default' }}
                    >
                      <div style={{ position: 'relative' }}>
                        <Avatar initials={lp.name.slice(0, 2).toUpperCase()} color="#2E323B" src={lp.avatarUrl} shape={lp.avatarShape} size={40} />
                        {avatarReactions[lp.userId] && (
                          <span className="space-avatar-react-bubble" style={{ width: 20, height: 20, fontSize: 11, left: 'auto', right: -4, top: -4 }}>
                            {avatarReactions[lp.userId]}
                          </span>
                        )}
                      </div>
                      <span style={{ fontSize: 11.5, color: 'var(--ink-secondary)', maxWidth: '100%', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                        {lp.name}
                      </span>
                    </button>
                  );
                })}
              </div>
            )}
          </div>

          {/* LIVE CHAT */}
          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: '0.06em' }}>
              Live chat
            </div>
            {messages.length === 0 ? (
              <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>No messages yet. Say hello!</div>
            ) : messages.map((m) => (
              <div key={m.id} className="space-chat-msg">
                <strong style={{ color: m.userId === currentUserId || m.name === 'You' ? 'var(--brand)' : 'var(--ink-primary)', marginRight: 6 }}>{m.name}</strong>
                <span style={{ color: 'var(--ink-secondary)' }}>{m.body}</span>
              </div>
            ))}
          </div>

          {/* REACTIONS */}
          <div style={{ display: 'flex', justifyContent: 'space-between', padding: '4px' }}>
            {QUICK_REACTS.map((em) => (
              <button
                key={em}
                type="button"
                className="top-circle-btn"
                style={{ width: 46, height: 46, fontSize: 20, background: 'var(--bg-subtle)' }}
                onClick={() => void handleReact(em)}
              >
                {em}
              </button>
            ))}
          </div>
        </div>

        {/* FLOATING REACTIONS LAYER */}
        <div className="space-floating-reactions" aria-hidden="true">
          {floatingReactions.map((rx) => (
            <span
              key={rx.localId}
              className="space-floating-emoji"
              style={{ left: `${rx.xPct}%` }}
            >
              {rx.emoji}
            </span>
          ))}
        </div>

        {/* BOTTOM DOCK */}
        <div className="space-room-dock">
          {iAmOnStage ? (
            <button
              type="button"
              className="r-chip"
              style={{
                height: 42,
                padding: '0 14px',
                display: 'inline-flex',
                alignItems: 'center',
                gap: 6,
                background: !selfMuted ? 'var(--brand)' : 'var(--bg-card)',
                color: !selfMuted ? '#FFFFFF' : 'var(--ink-primary)',
                flexShrink: 0,
              }}
              onClick={() => void handleToggleMic()}
            >
              {!selfMuted ? <Microphone size={17} weight="fill" /> : <MicrophoneSlash size={17} weight="fill" />}
              <span>{!selfMuted ? 'Mic on' : 'Muted'}</span>
            </button>
          ) : (
            <button
              type="button"
              className="r-chip"
              style={{
                height: 42,
                padding: '0 13px',
                display: 'inline-flex',
                alignItems: 'center',
                gap: 6,
                background: handRaised ? 'var(--btn-solid-bg)' : 'var(--bg-card)',
                color: handRaised ? 'var(--btn-solid-ink)' : 'var(--ink-primary)',
                flexShrink: 0,
              }}
              onClick={() => void handleToggleHand()}
            >
              <HandPalm size={17} weight={handRaised ? 'fill' : 'regular'} />
              <span>{handRaised ? 'Requested' : 'Request'}</span>
            </button>
          )}
          <input
            className="input-field"
            style={{ borderRadius: 99, height: 42, padding: '0 15px' }}
            placeholder="Say something..."
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && void sendMsg()}
          />
          <button
            type="button"
            className="top-circle-btn"
            style={{ width: 42, height: 42, background: draft.trim() ? 'var(--brand)' : 'var(--bg-card)', color: draft.trim() ? '#FFFFFF' : 'var(--ink-muted)' }}
            onClick={() => void sendMsg()}
            aria-label="Send message"
          >
            <PaperPlaneRight size={17} weight="fill" />
          </button>
        </div>

        {/* HOST MODERATION ACTION SHEET */}
        {modTarget && (
          <div className="sheet-backdrop" onClick={() => setModTarget(null)} style={{ zIndex: 265 }}>
            <div
              className="sheet-card"
              onClick={(e) => e.stopPropagation()}
              style={{ width: '100%', maxWidth: 460, padding: '18px 20px 24px', display: 'flex', flexDirection: 'column', gap: 10, borderRadius: '24px 24px 0 0' }}
            >
              <button
                type="button"
                onClick={() => {
                  if (!modTarget.handle) return;
                  const h = modTarget.handle;
                  setModTarget(null);
                  setExpanded(false);
                  onOpenProfile?.(h);
                }}
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  gap: 12,
                  marginBottom: 4,
                  width: '100%',
                  padding: '6px 4px',
                  borderRadius: 14,
                  background: 'transparent',
                  border: 'none',
                  textAlign: 'left',
                  cursor: modTarget.handle ? 'pointer' : 'default',
                }}
              >
                <Avatar initials={modTarget.name.slice(0, 2).toUpperCase()} color="#2E323B" src={modTarget.avatarUrl} shape={modTarget.avatarShape} size={44} />
                <div style={{ flex: 1, minWidth: 0 }}>
                  <strong style={{ fontSize: 15.5, display: 'block', color: 'var(--ink-primary)' }}>{modTarget.name}</strong>
                  <span style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>@{modTarget.handle} · {modTarget.role}</span>
                </div>
                {modTarget.handle && (
                  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 3, fontSize: 12, fontWeight: 600, color: 'var(--ink-muted)' }}>
                    Profile <CaretRight size={13} weight="bold" />
                  </span>
                )}
              </button>
              {modTarget.role === 'listener' && (
                <button
                  type="button"
                  onClick={() => void handleModerate(modTarget, 'invite_speaker', `${modTarget.name} moved to stage`)}
                  style={{ height: 46, borderRadius: 14, background: 'rgba(255,79,4,0.14)', color: 'var(--brand)', fontWeight: 600, fontSize: 14, textAlign: 'left', padding: '0 16px' }}
                >
                  {modTarget.handRaised ? 'Approve request to speak' : 'Invite to speak'}
                </button>
              )}
              {(modTarget.role === 'speaker' || modTarget.role === 'cohost') && !modTarget.isMuted && (
                <button
                  type="button"
                  onClick={() => void handleModerate(modTarget, 'mute', `Muted ${modTarget.name}`)}
                  style={{ height: 46, borderRadius: 14, background: 'var(--bg-card)', color: 'var(--ink-primary)', fontWeight: 600, fontSize: 14, textAlign: 'left', padding: '0 16px' }}
                >
                  Mute microphone
                </button>
              )}
              {(modTarget.role === 'speaker' || modTarget.role === 'cohost') && (
                <button
                  type="button"
                  onClick={() => void handleModerate(modTarget, 'move_to_listener', `${modTarget.name} moved to listeners`)}
                  style={{ height: 46, borderRadius: 14, background: 'var(--bg-card)', color: 'var(--ink-primary)', fontWeight: 600, fontSize: 14, textAlign: 'left', padding: '0 16px' }}
                >
                  Move back to listeners
                </button>
              )}
              {iAmHost && modTarget.role !== 'cohost' && modTarget.role !== 'host' && (
                <button
                  type="button"
                  onClick={() => void handleModerate(modTarget, 'make_cohost', `${modTarget.name} is now a co-host`)}
                  style={{ height: 46, borderRadius: 14, background: 'var(--bg-card)', color: 'var(--ink-primary)', fontWeight: 600, fontSize: 14, textAlign: 'left', padding: '0 16px' }}
                >
                  Make co-host
                </button>
              )}
              {modTarget.role !== 'host' && (
                <button
                  type="button"
                  onClick={() => void handleModerate(modTarget, 'remove', `Removed ${modTarget.name}`)}
                  style={{ height: 46, borderRadius: 14, background: 'rgba(239,68,68,0.12)', color: 'var(--crimson)', fontWeight: 600, fontSize: 14, textAlign: 'left', padding: '0 16px' }}
                >
                  Remove from Space
                </button>
              )}
            </div>
          </div>
        )}
      </div>
    );
  }

  return (
    <div className="space-mini-player">
      <button
        style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0, flex: 1, textAlign: 'left' }}
        onClick={() => setExpanded(true)}
      >
        <Broadcast size={19} weight="regular" color="var(--brand)" />
        <div style={{ minWidth: 0 }}>
          <div style={{ fontSize: 13, fontWeight: 700, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
            {space.title}
          </div>
          <div style={{ fontSize: 11.5, color: 'var(--ink-muted)', fontWeight: 500 }}>
            LIVE · {totalListening} listening · Tap to open
          </div>
        </div>
      </button>
      {iAmOnStage && (
        <button
          type="button"
          className="icon-btn"
          style={{ width: 30, height: 30, borderRadius: '50%', background: !selfMuted ? 'var(--brand)' : 'var(--bg-card)', color: !selfMuted ? '#FFFFFF' : 'var(--ink-primary)' }}
          onClick={() => void handleToggleMic()}
          aria-label="Toggle microphone"
        >
          {!selfMuted ? <Microphone size={14} weight="fill" /> : <MicrophoneSlash size={14} weight="fill" />}
        </button>
      )}
      <button
        className="icon-btn"
        style={{ width: 30, height: 30 }}
        disabled={isUploadingReplay}
        onClick={() => {
          if (iAmHost) {
            void (async () => {
              if (recorderRef.current) await stopAndUploadRecording();
              (onEndSpace || onLeave)();
            })();
          } else {
            onLeave();
          }
        }}
        aria-label={iAmHost ? 'End space' : 'Leave space'}
      >
        <X size={16} weight="bold" />
      </button>
    </div>
  );
}
