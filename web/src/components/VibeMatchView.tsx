import { useCallback, useEffect, useRef, useState } from 'react';
import {
  ArrowRight,
  CameraRotate,
  CaretDown,
  ChatCircle,
  EyeSlash,
  Flag,
  Microphone,
  MicrophoneSlash,
  PaperPlaneRight,
  PhoneDisconnect,
  ShieldCheck,
  SlidersHorizontal,
  VideoCamera,
  VideoCameraSlash,
  Waveform,
  X,
} from '@phosphor-icons/react';
import type { AvatarShape, VibePeer } from '../types';
import { Avatar } from './Avatar';
import { CampusSparkPanel } from './CampusSparkPanel';
import { AffiliateBadge, VerifiedSeal } from './Icons';
import { KruzRtcSession, type KruzRtcState } from '../services/kruzRtcEngine';
import { mapVibePeerPayload, parseJoinVibeQueueResult, type ParsedVibeJoinResult } from '../services/kruzApi';
import { supabase } from '../services/supabase';
import { friendlyError } from '../utils/friendlyError';

export type { ParsedVibeJoinResult };
export { mapVibePeerPayload, parseJoinVibeQueueResult };

const VIBE_TOPICS = ['Any', 'Late Night', 'Music', 'Tech', 'Study', 'Banter'];
const REGION_OPTIONS = ['All Regions', 'Lagos', 'Abuja', 'UNILAG', 'OAU', 'UI', 'Port Harcourt'];

const DEFAULT_ICEBREAKERS = [
  'What are you working on or listening to right now?',
  'Best spot on your campus or city?',
  'Hot take you genuinely stand by?',
];

export interface ActiveVibeSession {
  id: string;
  roomKey: string;
  peer: VibePeer;
}

interface VibeMatchViewProps {
  campus: string;
  dataSaver: boolean;
  currentUserId?: string | null;
  currentUserName?: string;
  currentUserHandle?: string;
  currentUserAvatarUrl?: string;
  currentUserAvatarShape?: AvatarShape;
  currentUserVerified?: boolean;
  currentUserIsOrg?: boolean;
  currentUserIsGov?: boolean;
  currentUserAffiliatedOrg?: string;
  currentUserAffiliatedOrgAvatarUrl?: string;
  onAddFriend: (peer: VibePeer) => void;
  onToast: (msg: string) => void;
  onOpenChat?: (conversationId: string) => void;
}

function resolveBadgeVariant(isGov?: boolean, isOrg?: boolean, shape?: AvatarShape): 'gov' | 'org' | 'premium' {
  if (isGov) return 'gov';
  if (isOrg || shape === 'square') return 'org';
  return 'premium';
}

/**
 * VibeMatch with TikTok LIVE style two-sides split stage (mobile & desktop),
 * real Supabase queue/session pairing, WebRTC audio/video, verified & affiliate
 * badges on both sides, docked desktop match chat rail, and low-key opt-in Campus Spark tab.
 */
export function VibeMatchView({
  campus,
  currentUserId = null,
  currentUserName = 'Kruz User',
  currentUserHandle = '',
  currentUserAvatarUrl,
  currentUserAvatarShape = 'circle',
  currentUserVerified = false,
  currentUserIsOrg = false,
  currentUserIsGov = false,
  currentUserAffiliatedOrg,
  currentUserAffiliatedOrgAvatarUrl,
  onAddFriend,
  onToast,
  onOpenChat,
}: VibeMatchViewProps) {
  const [matchMode, setMatchMode] = useState<'vibe' | 'spark'>('vibe');
  const [phase, setPhase] = useState<'lobby' | 'matching' | 'connected'>('lobby');
  const [voiceOnly, setVoiceOnly] = useState(false);
  const [privacyVeil, setPrivacyVeil] = useState(false);
  const [frontCamera, setFrontCamera] = useState(true);
  const [micMuted, setMicMuted] = useState(false);
  const [camOff, setCamOff] = useState(false);
  const [chatOpen, setChatOpen] = useState(false);
  const [unreadChat, setUnreadChat] = useState(0);
  const [activeSession, setActiveSession] = useState<ActiveVibeSession | null>(null);
  const [addedIds, setAddedIds] = useState<string[]>([]);
  const [whispers, setWhispers] = useState<{ id?: string; mine: boolean; text: string }[]>([]);
  const [draft, setDraft] = useState('');
  const [callSeconds, setCallSeconds] = useState(0);
  const [showFilterSheet, setShowFilterSheet] = useState(false);
  const [selectedTopic, setSelectedTopic] = useState('Any');
  const [filterRegion, setFilterRegion] = useState('All Regions');
  const [verifiedOnly, setVerifiedOnly] = useState(true);
  const [anonymousMode, setAnonymousMode] = useState(false);
  const [lobbyCameraError, setLobbyCameraError] = useState(false);

  const [rtcState, setRtcState] = useState<KruzRtcState>({
    connected: false,
    peerCount: 0,
    statusText: 'Connecting...',
    speakingIds: [],
    remoteStreams: new Map(),
    localStream: null,
    error: null,
  });

  const lobbyVideoRef = useRef<HTMLVideoElement | null>(null);
  const lobbyStreamRef = useRef<MediaStream | null>(null);
  const localRtcVideoRef = useRef<HTMLVideoElement | null>(null);
  const remoteRtcVideoRef = useRef<HTMLVideoElement | null>(null);
  const rtcRef = useRef<KruzRtcSession | null>(null);
  const phaseRef = useRef(phase);
  const sessionRef = useRef(activeSession);
  const chatOpenRef = useRef(chatOpen);
  const endingSelfRef = useRef(false);
  const mountedRef = useRef(true);
  const queueAttemptRef = useRef(0);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      queueAttemptRef.current += 1;
    };
  }, []);

  useEffect(() => {
    phaseRef.current = phase;
  }, [phase]);

  useEffect(() => {
    sessionRef.current = activeSession;
  }, [activeSession]);

  useEffect(() => {
    chatOpenRef.current = chatOpen;
    if (chatOpen) setUnreadChat(0);
  }, [chatOpen]);

  const stopLobbyCamera = useCallback(() => {
    if (lobbyStreamRef.current) {
      lobbyStreamRef.current.getTracks().forEach((t) => t.stop());
      lobbyStreamRef.current = null;
    }
    if (lobbyVideoRef.current) {
      lobbyVideoRef.current.srcObject = null;
    }
  }, []);

  useEffect(() => {
    if (phase !== 'lobby' || voiceOnly || privacyVeil) {
      stopLobbyCamera();
      return;
    }
    if (typeof navigator === 'undefined' || !navigator.mediaDevices?.getUserMedia) {
      setLobbyCameraError(true);
      return;
    }
    let cancelled = false;
    setLobbyCameraError(false);
    navigator.mediaDevices
      .getUserMedia({
        video: {
          facingMode: frontCamera ? 'user' : 'environment',
          width: { ideal: 960 },
          height: { ideal: 1280 },
        },
        audio: false,
      })
      .then((stream) => {
        if (cancelled) {
          stream.getTracks().forEach((t) => t.stop());
          return;
        }
        stopLobbyCamera();
        lobbyStreamRef.current = stream;
        if (lobbyVideoRef.current) {
          lobbyVideoRef.current.srcObject = stream;
          void lobbyVideoRef.current.play().catch(() => {});
        }
      })
      .catch(() => {
        if (!cancelled) setLobbyCameraError(true);
      });
    return () => {
      cancelled = true;
      stopLobbyCamera();
    };
  }, [phase, voiceOnly, privacyVeil, frontCamera, stopLobbyCamera]);

  useEffect(() => {
    if (phase !== 'connected') return;
    const t = window.setInterval(() => setCallSeconds((s) => s + 1), 1000);
    return () => window.clearInterval(t);
  }, [phase, activeSession?.id]);

  useEffect(() => {
    if (phase !== 'matching') return;
    const id = window.setInterval(() => {
      void supabase.rpc('heartbeat_vibe_queue');
    }, 20_000);
    return () => window.clearInterval(id);
  }, [phase]);

  useEffect(() => {
    const onUnload = () => {
      if (phaseRef.current === 'matching') {
        void supabase.rpc('leave_vibe_queue');
      } else if (phaseRef.current === 'connected' && sessionRef.current?.id) {
        void supabase.rpc('end_vibe_session', { p_session_id: sessionRef.current.id, p_reason: 'ended' });
      }
    };
    window.addEventListener('beforeunload', onUnload);
    return () => {
      window.removeEventListener('beforeunload', onUnload);
      onUnload();
    };
  }, []);

  useEffect(() => {
    if (phase !== 'connected' || !activeSession?.roomKey) {
      if (rtcRef.current) {
        rtcRef.current.destroy();
        rtcRef.current = null;
      }
      return;
    }
    const rtc = new KruzRtcSession({
      room: activeSession.roomKey,
      mode: 'call',
      role: 'caller',
      displayName: currentUserName || 'Kruz User',
      initialMuted: micMuted,
      initialCamOn: !voiceOnly && !camOff,
      onStateChange: (next) => setRtcState(next),
    });
    rtcRef.current = rtc;
    return () => {
      rtc.destroy();
      rtcRef.current = null;
    };
  }, [phase, activeSession?.id, activeSession?.roomKey]);

  useEffect(() => {
    rtcRef.current?.setMuted(micMuted);
  }, [micMuted]);

  useEffect(() => {
    void rtcRef.current?.setCamera(!voiceOnly && !camOff);
  }, [voiceOnly, camOff]);

  const remoteStream = Array.from(rtcState.remoteStreams.values())[0] || null;
  const hasRemoteVideo = Boolean(
    !voiceOnly && remoteStream && remoteStream.getVideoTracks().some((t) => t.enabled && t.readyState === 'live'),
  );
  const hasLocalVideo = Boolean(
    !voiceOnly && !camOff && rtcState.localStream && rtcState.localStream.getVideoTracks().some((t) => t.enabled && t.readyState === 'live'),
  );

  useEffect(() => {
    if (localRtcVideoRef.current && rtcState.localStream && hasLocalVideo) {
      if (localRtcVideoRef.current.srcObject !== rtcState.localStream) {
        localRtcVideoRef.current.srcObject = rtcState.localStream;
      }
      void localRtcVideoRef.current.play().catch(() => {});
    }
  }, [rtcState.localStream, hasLocalVideo, frontCamera]);

  useEffect(() => {
    if (remoteRtcVideoRef.current && remoteStream && hasRemoteVideo) {
      if (remoteRtcVideoRef.current.srcObject !== remoteStream) {
        remoteRtcVideoRef.current.srcObject = remoteStream;
      }
      void remoteRtcVideoRef.current.play().catch(() => {});
    }
  }, [remoteStream, hasRemoteVideo]);

  const handleFlipCamera = useCallback(() => {
    const nextFront = !frontCamera;
    setFrontCamera(nextFront);
    if (phase === 'connected' && !voiceOnly && !camOff) {
      void rtcRef.current?.setFacingMode(nextFront ? 'user' : 'environment');
    }
  }, [camOff, frontCamera, phase, voiceOnly]);

  const startMatch = useCallback(
    async (nextPeer = false) => {
      if (!currentUserId) {
        onToast('Sign in to use VibeMatch.');
        return;
      }
      stopLobbyCamera();
      if (nextPeer && sessionRef.current?.id) {
        endingSelfRef.current = true;
        const prevId = sessionRef.current.id;
        setActiveSession(null);
        void supabase.rpc('end_vibe_session', { p_session_id: prevId, p_reason: 'skipped' });
      }
      setWhispers([]);
      setUnreadChat(0);
      setChatOpen(false);
      setCallSeconds(0);
      setPhase('matching');
      const attemptId = ++queueAttemptRef.current;

      const { data, error } = await supabase.rpc('join_vibe_queue', {
        p_mode: voiceOnly ? 'voice' : 'video',
        p_campus: filterRegion === 'All Regions' ? campus : filterRegion,
        p_topic: selectedTopic,
        p_verified_only: verifiedOnly && !anonymousMode,
        p_anonymous: anonymousMode,
      });

      if (!mountedRef.current || queueAttemptRef.current !== attemptId) {
        const cancelledMatch = !error ? parseJoinVibeQueueResult(data) : null;
        if (cancelledMatch?.matched && cancelledMatch.sessionId) {
          void supabase.rpc('end_vibe_session', { p_session_id: cancelledMatch.sessionId, p_reason: 'ended' });
        } else {
          void supabase.rpc('leave_vibe_queue');
        }
        return;
      }

      if (error) {
        setPhase('lobby');
        onToast(friendlyError(error, 'Could not start VibeMatch right now.'));
        return;
      }

      const parsed = parseJoinVibeQueueResult(data);
      if (parsed.matched && parsed.sessionId && parsed.roomKey && parsed.peer) {
        endingSelfRef.current = false;
        setActiveSession({
          id: parsed.sessionId,
          roomKey: parsed.roomKey,
          peer: parsed.peer,
        });
        setPhase('connected');
      }
    },
    [anonymousMode, campus, currentUserId, filterRegion, onToast, selectedTopic, stopLobbyCamera, verifiedOnly, voiceOnly],
  );

  useEffect(() => {
    if (!currentUserId) return;
    const channel = supabase
      .channel(`vibe-live-${currentUserId}`)
      .on(
        'postgres_changes',
        { event: 'INSERT', schema: 'public', table: 'vibe_sessions' },
        async (payload) => {
          const row = payload.new as Record<string, any>;
          if (!row || row.status !== 'active') return;
          if (row.user_a !== currentUserId && row.user_b !== currentUserId) return;
          if (sessionRef.current?.id === row.id) return;
          const peerId = row.user_a === currentUserId ? String(row.user_b) : String(row.user_a);
          const { data: prof } = await supabase
            .from('profiles')
            .select('id,display_name,handle,avatar_url,avatar_shape,campus,department,academic_level,account_tier,affiliated_org,affiliated_org_avatar_url')
            .eq('id', peerId)
            .maybeSingle();
          const peer = mapVibePeerPayload(prof || { id: peerId, handle: 'kruz_user', display_name: 'Kruz Match' });
          if (!peer) return;
          endingSelfRef.current = false;
          setCallSeconds(0);
          setWhispers([]);
          setUnreadChat(0);
          setActiveSession({
            id: String(row.id),
            roomKey: String(row.room_key || `vibe:${String(row.id).replace(/-/g, '')}`),
            peer,
          });
          setPhase('connected');
        },
      )
      .on(
        'postgres_changes',
        { event: 'UPDATE', schema: 'public', table: 'vibe_sessions' },
        (payload) => {
          const row = payload.new as Record<string, any>;
          if (!row || !sessionRef.current || row.id !== sessionRef.current.id) return;
          const st = String(row.status || '').toLowerCase();
          if (st === 'ended' || st === 'skipped' || st === 'reported') {
            if (endingSelfRef.current) {
              endingSelfRef.current = false;
              return;
            }
            setActiveSession(null);
            setWhispers([]);
            setUnreadChat(0);
            setChatOpen(false);
            if (st === 'skipped') {
              onToast('Partner moved to next. Finding a new match...');
              void startMatch(false);
            } else {
              onToast('Match ended');
              setPhase('lobby');
            }
          }
        },
      )
      .subscribe();

    return () => {
      void supabase.removeChannel(channel);
    };
  }, [currentUserId, onToast, startMatch]);

  useEffect(() => {
    if (phase !== 'connected' || !activeSession?.id) return;
    const sid = activeSession.id;
    const channel = supabase
      .channel(`vibe-msg-${sid}`)
      .on(
        'postgres_changes',
        { event: 'INSERT', schema: 'public', table: 'vibe_messages', filter: `session_id=eq.${sid}` },
        (payload) => {
          const row = payload.new as Record<string, any>;
          if (!row || row.sender_id === currentUserId) return;
          const text = String(row.body || '').trim();
          if (!text) return;
          setWhispers((prev) => {
            if (row.id && prev.some((w) => w.id === row.id)) return prev;
            return [...prev, { id: String(row.id || ''), mine: false, text }];
          });
          if (!chatOpenRef.current) {
            setUnreadChat((c) => c + 1);
          }
        },
      )
      .subscribe();
    return () => {
      void supabase.removeChannel(channel);
    };
  }, [phase, activeSession?.id, currentUserId]);

  const sendWhisper = async (text: string) => {
    const clean = text.trim();
    if (!clean || !activeSession?.id) return;
    const tempId = `local-${Date.now()}`;
    setWhispers((prev) => [...prev, { id: tempId, mine: true, text: clean }]);
    const { error } = await supabase.rpc('send_vibe_message', {
      p_session_id: activeSession.id,
      p_body: clean,
    });
    if (error) {
      onToast(friendlyError(error, 'Could not send message.'));
    }
  };

  const cancelQueue = () => {
    queueAttemptRef.current += 1;
    void supabase.rpc('leave_vibe_queue');
    setPhase('lobby');
  };

  const endCurrentSession = () => {
    const sid = activeSession?.id;
    endingSelfRef.current = true;
    setActiveSession(null);
    setWhispers([]);
    setUnreadChat(0);
    setChatOpen(false);
    setPhase('lobby');
    if (sid) {
      void supabase.rpc('end_vibe_session', { p_session_id: sid, p_reason: 'ended' });
    }
  };

  const reportCurrentSession = async () => {
    const sid = activeSession?.id;
    endingSelfRef.current = true;
    setActiveSession(null);
    setWhispers([]);
    setUnreadChat(0);
    setChatOpen(false);
    setPhase('lobby');
    if (sid) {
      const { error } = await supabase.rpc('report_vibe_session', { p_session_id: sid, p_reason: 'inappropriate' });
      if (error) onToast(friendlyError(error, 'Could not submit report.'));
      else onToast('Report submitted. Thank you for keeping Kruz safe.');
    }
  };

  const peer = activeSession?.peer || null;
  const fmt = (s: number) => `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;
  const hasFilter = filterRegion !== 'All Regions' || !verifiedOnly || anonymousMode;
  const regions = Array.from(new Set([...REGION_OPTIONS, campus]));
  const selfBadgeVariant = resolveBadgeVariant(currentUserIsGov, currentUserIsOrg, currentUserAvatarShape);
  const selfInitials = (currentUserName || 'Y').slice(0, 2).toUpperCase();
  const cleanSelfHandle = currentUserHandle.replace(/^@+/, '');

  if (phase === 'lobby') {
    return (
      <div className="vibe-desktop-stage" style={{ position: 'relative', flex: 1, height: '100%', background: '#0B0C0F', color: '#F7F8FA', overflow: 'hidden', display: 'flex', flexDirection: 'column' }}>
        <div
          style={{
            position: 'absolute',
            top: 'calc(12px + var(--safe-top))',
            left: '50%',
            transform: 'translateX(-50%)',
            zIndex: 20,
            display: 'inline-flex',
            background: 'rgba(18,20,26,0.78)',
            backdropFilter: 'blur(12px)',
            border: '1px solid rgba(255,255,255,0.12)',
            borderRadius: 999,
            padding: 3,
            gap: 2,
          }}
        >
          <button
            type="button"
            onClick={() => setMatchMode('vibe')}
            style={{
              height: 30,
              padding: '0 14px',
              borderRadius: 999,
              fontSize: 12.5,
              fontWeight: 800,
              background: matchMode === 'vibe' ? '#FF4F04' : 'transparent',
              color: '#FFFFFF',
              border: 'none',
              cursor: 'pointer',
            }}
          >
            Live Vibe
          </button>
          <button
            type="button"
            onClick={() => setMatchMode('spark')}
            style={{
              height: 30,
              padding: '0 14px',
              borderRadius: 999,
              fontSize: 12.5,
              fontWeight: 800,
              background: matchMode === 'spark' ? '#FF4F04' : 'transparent',
              color: '#FFFFFF',
              border: 'none',
              cursor: 'pointer',
            }}
          >
            Spark
          </button>
        </div>
        {matchMode === 'spark' ? (
          <CampusSparkPanel campus={campus} onToast={onToast} onOpenChat={onOpenChat} />
        ) : (
        <div className="vibe-lobby-frame">
          {!voiceOnly ? (
            <>
              <div style={{ position: 'absolute', inset: 0, background: 'radial-gradient(circle at 50% 35%, #1F2430 0%, #0B0C0F 72%)' }} />
              {!privacyVeil && !lobbyCameraError && (
                <video
                  ref={lobbyVideoRef}
                  autoPlay
                  playsInline
                  muted
                  controls={false}
                  disablePictureInPicture
                  poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"
                  style={{
                    position: 'absolute',
                    inset: 0,
                    width: '100%',
                    height: '100%',
                    objectFit: 'cover',
                    background: 'transparent',
                    transform: frontCamera ? 'scaleX(-1)' : 'none',
                  }}
                />
              )}
              {!privacyVeil && lobbyCameraError && (
                <div
                  style={{
                    position: 'absolute',
                    inset: 0,
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    justifyContent: 'center',
                    gap: 10,
                    padding: '0 32px 90px',
                    textAlign: 'center',
                  }}
                >
                  <VideoCameraSlash size={30} color="#9CA3AF" />
                  <div style={{ fontSize: 14.5, fontWeight: 700, color: '#E5E7EB' }}>Camera preview unavailable</div>
                  <div style={{ fontSize: 12.5, color: '#9CA3AF', maxWidth: 280 }}>
                    Allow camera access in your browser settings or switch to Voice mode below.
                  </div>
                </div>
              )}
              {privacyVeil && (
                <div
                  style={{
                    position: 'absolute',
                    inset: 0,
                    background: 'rgba(12,14,19,0.88)',
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    justifyContent: 'center',
                    gap: 10,
                  }}
                >
                  <EyeSlash size={28} weight="fill" color="#D1D5DB" />
                  <span style={{ fontSize: 14, fontWeight: 600, color: '#E5E7EB' }}>Camera hidden until match</span>
                </div>
              )}
              <div style={{ position: 'absolute', top: 0, left: 0, right: 0, height: 124, background: 'linear-gradient(180deg, rgba(0,0,0,0.65), transparent)', pointerEvents: 'none' }} />
              <div style={{ position: 'absolute', bottom: 0, left: 0, right: 0, height: 290, background: 'linear-gradient(0deg, rgba(8,9,12,0.94), transparent)', pointerEvents: 'none' }} />
            </>
          ) : (
            <div style={{ position: 'absolute', inset: 0, background: '#0B0C0F', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', paddingBottom: 140, gap: 14 }}>
              <div style={{ padding: 4, borderRadius: currentUserAvatarShape === 'square' ? '26%' : '50%', border: '1.5px solid rgba(255,255,255,0.14)' }}>
                <Avatar initials={selfInitials} color="#2E323B" src={currentUserAvatarUrl} shape={currentUserAvatarShape} size={96} />
              </div>
              <div style={{ display: 'inline-flex', alignItems: 'center', gap: 5 }}>
                <strong style={{ fontSize: 15, color: '#FFFFFF' }}>{currentUserName}</strong>
                {currentUserVerified && <VerifiedSeal size={13.5} variant={selfBadgeVariant} />}
                {currentUserAffiliatedOrg && (
                  <AffiliateBadge orgName={currentUserAffiliatedOrg} avatarUrl={currentUserAffiliatedOrgAvatarUrl} size={14} />
                )}
              </div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 4, height: 18 }}>
                {[7, 13, 18, 11, 8].map((h, i) => (
                  <span key={i} style={{ width: 3, height: h, borderRadius: 99, background: '#FF4F04' }} />
                ))}
              </div>
              <div style={{ textAlign: 'center' }}>
                <div style={{ fontSize: 20, fontWeight: 800, letterSpacing: '-0.025em' }}>Voice Match</div>
                <div style={{ fontSize: 13, color: '#9CA3AF', marginTop: 4 }}>Audio only · Camera stays off</div>
              </div>
            </div>
          )}

          {/* Top bar */}
          <div style={{ position: 'absolute', top: 0, left: 0, right: 0, padding: 'calc(12px + var(--safe-top)) 16px 0', display: 'flex', justifyContent: 'space-between', alignItems: 'center', zIndex: 2 }}>
            <button
              type="button"
              onClick={() => setShowFilterSheet(true)}
              style={{ textAlign: 'left', display: 'flex', flexDirection: 'column', gap: 2 }}
            >
              <span style={{ fontSize: 19, fontWeight: 800, letterSpacing: '-0.03em', color: '#FFFFFF' }}>VibeMatch</span>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 12, fontWeight: 500, color: 'rgba(255,255,255,0.82)' }}>
                <span style={{ width: 6, height: 6, borderRadius: '50%', background: '#22C55E' }} />
                Live · {filterRegion} <CaretDown size={10} weight="bold" />
              </span>
            </button>

            <div style={{ display: 'flex', gap: 8 }}>
              {!voiceOnly && (
                <>
                  <button
                    type="button"
                    onClick={handleFlipCamera}
                    aria-label="Flip camera"
                    style={{ width: 38, height: 38, borderRadius: '50%', background: 'rgba(18,20,26,0.62)', border: '1px solid rgba(255,255,255,0.12)', color: '#FFFFFF', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                  >
                    <CameraRotate size={17} weight="fill" />
                  </button>
                  <button
                    type="button"
                    onClick={() => setPrivacyVeil((v) => !v)}
                    aria-label="Hide camera until match"
                    style={{ width: 38, height: 38, borderRadius: '50%', background: privacyVeil ? '#FFFFFF' : 'rgba(18,20,26,0.62)', border: '1px solid rgba(255,255,255,0.12)', color: privacyVeil ? '#0A0B0E' : '#FFFFFF', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                  >
                    {privacyVeil ? <EyeSlash size={17} weight="fill" /> : <ShieldCheck size={17} weight="fill" />}
                  </button>
                </>
              )}
              <button
                type="button"
                onClick={() => setShowFilterSheet(true)}
                aria-label="Match filters"
                style={{ position: 'relative', width: 38, height: 38, borderRadius: '50%', background: 'rgba(18,20,26,0.62)', border: '1px solid rgba(255,255,255,0.12)', color: '#FFFFFF', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
              >
                <SlidersHorizontal size={17} />
                {hasFilter && <span style={{ position: 'absolute', top: 7, right: 7, width: 7, height: 7, borderRadius: '50%', background: '#FF4F04' }} />}
              </button>
            </div>
          </div>

          {/* Bottom controls */}
          <div style={{ position: 'absolute', left: 0, right: 0, bottom: 'calc(18px + var(--vibe-bottom-clearance, 0px))', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 12, zIndex: 2 }}>
            <div style={{ width: 184, height: 38, borderRadius: 99, background: 'rgba(20,22,28,0.78)', border: '1px solid rgba(255,255,255,0.12)', padding: 3, display: 'flex' }}>
              {([false, true] as const).map((isVoice) => {
                const active = voiceOnly === isVoice;
                return (
                  <button
                    key={String(isVoice)}
                    type="button"
                    onClick={() => setVoiceOnly(isVoice)}
                    style={{ flex: 1, borderRadius: 99, background: active ? '#FFFFFF' : 'transparent', color: active ? '#0A0B0E' : '#C7CCD6', fontSize: 12.5, fontWeight: 700, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 5 }}
                  >
                    {isVoice ? <Waveform size={13.5} weight="bold" /> : <VideoCamera size={13.5} weight="fill" />}
                    {isVoice ? 'Voice' : 'Video'}
                  </button>
                );
              })}
            </div>

            <div style={{ width: '100%', display: 'flex', justifyContent: 'center', gap: 7, overflowX: 'auto', padding: '0 18px', scrollbarWidth: 'none' }}>
              {VIBE_TOPICS.map((t) => {
                const active = selectedTopic === t;
                return (
                  <button
                    key={t}
                    type="button"
                    onClick={() => setSelectedTopic(t)}
                    style={{
                      flexShrink: 0,
                      borderRadius: 99,
                      padding: '7px 14px',
                      fontSize: 12.5,
                      fontWeight: active ? 700 : 500,
                      background: active ? '#FFFFFF' : 'rgba(22,24,32,0.72)',
                      color: active ? '#0A0B0E' : '#D1D5DB',
                      border: active ? '1px solid #FFFFFF' : '1px solid rgba(255,255,255,0.10)',
                    }}
                  >
                    {t}
                  </button>
                );
              })}
            </div>

            <div style={{ width: '100%', maxWidth: 420, padding: '0 18px', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 7 }}>
              <button
                type="button"
                onClick={() => void startMatch(false)}
                style={{ width: '100%', height: 52, borderRadius: 26, background: '#FFFFFF', color: '#0A0B0E', fontSize: 15, fontWeight: 800, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 8 }}
              >
                {voiceOnly ? 'Start voice match' : 'Start video match'}
                <ArrowRight size={16} weight="bold" />
              </button>
              <span style={{ fontSize: 11.5, color: 'rgba(255,255,255,0.58)' }}>Verified accounts · Instant skip anytime</span>
            </div>
          </div>
        </div>
        )}

        {showFilterSheet && (
          <div className="sheet-backdrop" onClick={() => setShowFilterSheet(false)}>
            <div className="sheet-panel" onClick={(e) => e.stopPropagation()} style={{ padding: '16px 20px 24px', display: 'flex', flexDirection: 'column', gap: 16 }}>
              <strong style={{ fontSize: 18 }}>Match filters</strong>
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
                {regions.map((c) => (
                  <button
                    key={c}
                    type="button"
                    onClick={() => setFilterRegion(c)}
                    style={{
                      borderRadius: 99,
                      padding: '7px 14px',
                      fontSize: 12.5,
                      fontWeight: 700,
                      background: filterRegion === c ? 'var(--btn-solid-bg)' : 'var(--bg-card)',
                      color: filterRegion === c ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
                    }}
                  >
                    {c}
                  </button>
                ))}
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <div>
                  <div style={{ fontSize: 14.5, fontWeight: 700 }}>Verified accounts only</div>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Match with confirmed profiles first</div>
                </div>
                <button type="button" className={`toggle-btn ${verifiedOnly && !anonymousMode ? 'on' : ''}`} onClick={() => setVerifiedOnly((v) => !v)}><span className="toggle-knob" /></button>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <div>
                  <div style={{ fontSize: 14.5, fontWeight: 700 }}>Join Anonymously</div>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Hide your name, handle &amp; photo during match</div>
                </div>
                <button type="button" className={`toggle-btn ${anonymousMode ? 'on' : ''}`} onClick={() => setAnonymousMode((v) => !v)}><span className="toggle-knob" /></button>
              </div>
              <button type="button" onClick={() => setShowFilterSheet(false)} style={{ height: 46, borderRadius: 99, background: 'var(--btn-solid-bg)', color: 'var(--btn-solid-ink)', fontSize: 14.5, fontWeight: 700 }}>
                Done
              </button>
            </div>
          </div>
        )}
      </div>
    );
  }

  if (phase === 'matching' || !peer) {
    return (
      <div className="vibe-desktop-stage" style={{ flex: 1, height: '100%', background: '#0B0C0F', color: '#fff', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 16, padding: '0 28px', textAlign: 'center' }}>
        <div style={{ position: 'relative', width: 96, height: 96, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
          <span style={{ position: 'absolute', inset: 0, borderRadius: currentUserAvatarShape === 'square' ? '26%' : '50%', border: '2px solid rgba(255,255,255,0.09)', borderTopColor: '#FF4F04', animation: 'spinDisc 0.9s linear infinite' }} />
          <Avatar initials={selfInitials} color="#2E323B" src={currentUserAvatarUrl} shape={currentUserAvatarShape} size={80} />
        </div>
        <div style={{ display: 'inline-flex', alignItems: 'center', gap: 5 }}>
          <strong style={{ fontSize: 15, color: '#FFFFFF' }}>{currentUserName}</strong>
          {currentUserVerified && <VerifiedSeal size={13.5} variant={selfBadgeVariant} />}
          {currentUserAffiliatedOrg && (
            <AffiliateBadge orgName={currentUserAffiliatedOrg} avatarUrl={currentUserAffiliatedOrgAvatarUrl} size={14} />
          )}
        </div>
        <div>
          <div style={{ fontSize: 17, fontWeight: 800 }}>Finding someone live...</div>
          <div style={{ fontSize: 13, color: '#9CA3AF', marginTop: 4 }}>
            {voiceOnly ? 'Voice' : 'Video'} · {filterRegion} · {selectedTopic}{anonymousMode ? ' · Anonymous' : ''}. You will pair automatically as soon as someone compatible joins.
          </div>
        </div>
        <button type="button" onClick={cancelQueue} style={{ borderRadius: 99, border: '1px solid rgba(255,255,255,0.22)', color: '#fff', padding: '10px 24px', fontSize: 13.5, fontWeight: 600 }}>
          Cancel
        </button>
      </div>
    );
  }

  const alreadyAdded = addedIds.includes(peer.id);
  const peerBadgeVariant = resolveBadgeVariant(peer.isGov, peer.isOrg, peer.avatarShape);
  const selfSpeaking = !micMuted && rtcState.speakingIds.includes(currentUserId || '__self__');
  const peerSpeaking = rtcState.speakingIds.some((id) => id !== '__self__' && id !== currentUserId);

  return (
    <div className="vibe-desktop-stage vibe-duet-shell">
      {/* Dedicated non-overlapping top header */}
      <header className="vibe-duet-header">
        <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
          <Avatar initials={peer.isAnonymous ? '?' : peer.initials} color={peer.isAnonymous ? '#2C2C32' : peer.accentColor} src={peer.isAnonymous ? undefined : peer.avatarUrl} shape={peer.isAnonymous ? 'circle' : peer.avatarShape} size={34} />
          <div style={{ minWidth: 0 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 4, minWidth: 0 }}>
              <strong style={{ fontSize: 14, color: '#FFFFFF', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                {peer.isAnonymous ? 'Anonymous' : peer.name}
              </strong>
              {!peer.isAnonymous && peer.verifiedEdu && <VerifiedSeal size={13} variant={peerBadgeVariant} />}
              {!peer.isAnonymous && peer.affiliatedOrg && (
                <AffiliateBadge orgName={peer.affiliatedOrg} avatarUrl={peer.affiliatedOrgAvatarUrl} size={13.5} />
              )}
            </div>
            <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 11.5, color: 'rgba(255,255,255,0.74)' }}>
              <span style={{ width: 6, height: 6, borderRadius: '50%', background: rtcState.connected ? '#22C55E' : '#F59E0B' }} />
              <span>{peer.campus}</span>
              <span>·</span>
              <span style={{ fontVariantNumeric: 'tabular-nums' }}>{fmt(callSeconds)}</span>
              <span>·</span>
              <span>{rtcState.connected ? 'Live' : rtcState.statusText}</span>
            </div>
          </div>
        </div>

        <div style={{ display: 'flex', gap: 7, alignItems: 'center', flexShrink: 0 }}>
          {!peer.isAnonymous && (
            <button
              type="button"
              onClick={() => {
                if (!alreadyAdded) {
                  setAddedIds((p) => [...p, peer.id]);
                  onAddFriend(peer);
                }
              }}
              style={{ borderRadius: 99, background: alreadyAdded ? 'rgba(255,255,255,0.12)' : '#FFFFFF', color: alreadyAdded ? '#fff' : '#0A0B0E', padding: '7px 13px', fontSize: 12, fontWeight: 700 }}
            >
              {alreadyAdded ? 'Added' : '+ Add'}
            </button>
          )}
          <button
            type="button"
            onClick={() => void reportCurrentSession()}
            aria-label="Report"
            style={{ width: 34, height: 34, borderRadius: '50%', background: 'rgba(255,255,255,0.08)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
          >
            <Flag size={15} weight="fill" />
          </button>
        </div>
      </header>

      {/* Main area: TikTok LIVE Two-Sides Split + optional docked desktop chat rail */}
      <div className="vibe-duet-body">
        <div className="vibe-duet-stage">
          {/* Left Side: Matched Peer */}
          <div className={`vibe-duet-pane ${peerSpeaking ? 'is-speaking' : ''}`} style={{ background: '#11131A' }}>
            {hasRemoteVideo ? (
              <video
                ref={remoteRtcVideoRef}
                data-kruz-call="true"
                autoPlay
                playsInline
                controls={false}
                disablePictureInPicture
                poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"
                style={{ width: '100%', height: '100%', objectFit: 'cover', background: 'transparent' }}
              />
            ) : (
              <div className="vibe-duet-fallback">
                <div className={`vibe-avatar-ring ${peerSpeaking ? 'is-speaking' : ''} ${!peer.isAnonymous && peer.avatarShape === 'square' ? 'is-square' : ''}`}>
                  <Avatar
                    initials={peer.isAnonymous ? '?' : peer.initials}
                    color={peer.isAnonymous ? '#2C2C32' : peer.accentColor}
                    src={peer.isAnonymous ? undefined : peer.avatarUrl}
                    shape={peer.isAnonymous ? 'circle' : peer.avatarShape}
                    size={92}
                  />
                </div>
                <span className="vibe-duet-status">
                  {voiceOnly ? 'Voice live' : rtcState.connected ? 'Camera off' : rtcState.statusText}
                </span>
              </div>
            )}
            <div className="vibe-duet-scrim" />
            <div className="vibe-duet-id-pill">
              <div style={{ display: 'flex', alignItems: 'center', gap: 4, minWidth: 0 }}>
                <strong style={{ fontSize: 13, color: '#FFFFFF', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                  {peer.isAnonymous ? 'Anonymous' : peer.name}
                </strong>
                {!peer.isAnonymous && peer.verifiedEdu && <VerifiedSeal size={12.5} variant={peerBadgeVariant} />}
                {!peer.isAnonymous && peer.affiliatedOrg && (
                  <AffiliateBadge orgName={peer.affiliatedOrg} avatarUrl={peer.affiliatedOrgAvatarUrl} size={13} />
                )}
              </div>
              <div className="vibe-duet-subline">
                {peer.isAnonymous ? `Anonymous · ${peer.campus}` : `@${peer.handle || 'member'} · ${peer.campus}`}
              </div>
            </div>
          </div>

          {/* Right Side: You */}
          <div className={`vibe-duet-pane ${selfSpeaking ? 'is-speaking-self' : ''}`} style={{ background: '#151822' }}>
            {hasLocalVideo ? (
              <video
                ref={localRtcVideoRef}
                data-kruz-call="true"
                autoPlay
                playsInline
                muted
                controls={false}
                disablePictureInPicture
                poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"
                style={{
                  width: '100%',
                  height: '100%',
                  objectFit: 'cover',
                  background: 'transparent',
                  transform: frontCamera ? 'scaleX(-1)' : 'none',
                }}
              />
            ) : (
              <div className="vibe-duet-fallback">
                <div className={`vibe-avatar-ring ${selfSpeaking ? 'is-speaking-self' : ''} ${currentUserAvatarShape === 'square' ? 'is-square' : ''}`}>
                  <Avatar
                    initials={selfInitials}
                    color="#2E323B"
                    src={currentUserAvatarUrl}
                    shape={currentUserAvatarShape}
                    size={92}
                  />
                </div>
                <span className="vibe-duet-status">
                  {micMuted ? 'Muted' : voiceOnly ? 'Voice live' : 'Camera off'}
                </span>
              </div>
            )}
            {micMuted && (
              <div className="vibe-duet-muted-chip" aria-label="Muted">
                <MicrophoneSlash size={13} weight="fill" />
              </div>
            )}
            <div className="vibe-duet-scrim" />
            <div className="vibe-duet-id-pill">
              <div style={{ display: 'flex', alignItems: 'center', gap: 4, minWidth: 0 }}>
                <strong style={{ fontSize: 13, color: '#FFFFFF', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                  {currentUserName || 'You'}
                </strong>
                {currentUserVerified && <VerifiedSeal size={12.5} variant={selfBadgeVariant} />}
                {currentUserAffiliatedOrg && (
                  <AffiliateBadge orgName={currentUserAffiliatedOrg} avatarUrl={currentUserAffiliatedOrgAvatarUrl} size={13} />
                )}
                <span className="vibe-duet-you-tag">You</span>
              </div>
              {cleanSelfHandle && (
                <div className="vibe-duet-subline">
                  @{cleanSelfHandle} · {campus}
                </div>
              )}
            </div>
          </div>
        </div>

        {/* Docked Desktop Match Chat Rail (>= 1024px) */}
        {chatOpen && (
          <aside className="vibe-desktop-chat-rail" aria-label="Match chat">
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '12px 14px', borderBottom: '1px solid rgba(255,255,255,0.08)' }}>
              <strong style={{ fontSize: 14, color: '#FFFFFF' }}>Match chat</strong>
              <button
                type="button"
                aria-label="Close chat"
                onClick={() => setChatOpen(false)}
                style={{ width: 28, height: 28, borderRadius: '50%', background: 'rgba(255,255,255,0.08)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
              >
                <X size={14} weight="bold" />
              </button>
            </div>
            <div style={{ flex: 1, minHeight: 0, overflowY: 'auto', padding: 12, display: 'flex', flexDirection: 'column', gap: 8 }}>
              {whispers.length === 0 ? (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginTop: 4 }}>
                  <div style={{ fontSize: 12, color: 'rgba(255,255,255,0.58)' }}>Quick icebreakers</div>
                  {(peer.icebreakers.length ? peer.icebreakers : DEFAULT_ICEBREAKERS).map((prompt) => (
                    <button
                      key={prompt}
                      type="button"
                      onClick={() => void sendWhisper(prompt)}
                      style={{
                        textAlign: 'left',
                        padding: '8px 11px',
                        borderRadius: 12,
                        background: 'rgba(255,255,255,0.06)',
                        border: '1px solid rgba(255,255,255,0.08)',
                        color: '#E5E7EB',
                        fontSize: 12.5,
                      }}
                    >
                      {prompt}
                    </button>
                  ))}
                </div>
              ) : (
                whispers.map((w, i) => (
                  <div
                    key={w.id || i}
                    style={{
                      alignSelf: w.mine ? 'flex-end' : 'flex-start',
                      maxWidth: '86%',
                      borderRadius: 14,
                      background: w.mine ? '#FF4F04' : 'rgba(255,255,255,0.10)',
                      padding: '8px 12px',
                      fontSize: 13,
                      lineHeight: 1.38,
                      color: '#FFFFFF',
                    }}
                  >
                    {w.text}
                  </div>
                ))
              )}
            </div>
            <div style={{ padding: 10, borderTop: '1px solid rgba(255,255,255,0.08)', display: 'flex', alignItems: 'center', gap: 8 }}>
              <input
                value={draft}
                onChange={(e) => setDraft(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && draft.trim()) {
                    void sendWhisper(draft);
                    setDraft('');
                  }
                }}
                placeholder="Send ephemeral message..."
                style={{ flex: 1, minWidth: 0, height: 38, borderRadius: 99, border: '1px solid rgba(255,255,255,0.14)', background: 'rgba(255,255,255,0.06)', padding: '0 13px', outline: 'none', color: '#fff', fontSize: 13, caretColor: '#FF4F04' }}
              />
              <button
                type="button"
                aria-label="Send message"
                onClick={() => { if (draft.trim()) { void sendWhisper(draft); setDraft(''); } }}
                style={{ width: 36, height: 36, borderRadius: '50%', background: draft.trim() ? '#FF4F04' : 'rgba(255,255,255,0.08)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}
              >
                <PaperPlaneRight size={16} weight="fill" />
              </button>
            </div>
          </aside>
        )}
      </div>

      {/* Mobile Ephemeral Chat Overlay (< 1024px) */}
      <div className="vibe-mobile-chat-overlay">
        {whispers.length > 0 && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
            {whispers.slice(-3).map((w, i) => (
              <div key={w.id || i} style={{ alignSelf: w.mine ? 'flex-end' : 'flex-start', borderRadius: 14, background: w.mine ? '#FF4F04' : 'rgba(21,24,33,0.9)', padding: '7px 12px', fontSize: 13 }}>
                {w.text}
              </div>
            ))}
          </div>
        )}
        {!chatOpen && whispers.length === 0 && (
          <button
            type="button"
            onClick={() => void sendWhisper(peer.icebreakers[0] || DEFAULT_ICEBREAKERS[0])}
            style={{ alignSelf: 'flex-start', borderRadius: 99, background: 'rgba(18,20,26,0.85)', border: '1px solid rgba(255,255,255,0.12)', color: '#fff', padding: '7px 13px', fontSize: 12, display: 'inline-flex', alignItems: 'center', gap: 6 }}
          >
            <ChatCircle size={13} color="#D1D5DB" /> Prompt: {peer.icebreakers[0] || DEFAULT_ICEBREAKERS[0]}
          </button>
        )}
        {chatOpen && (
          <div style={{ height: 44, borderRadius: 99, background: 'rgba(18,20,26,0.95)', border: '1px solid rgba(255,255,255,0.16)', display: 'flex', alignItems: 'center', padding: '0 14px', gap: 8 }}>
            <input
              value={draft}
              onChange={(e) => setDraft(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && draft.trim()) {
                  void sendWhisper(draft);
                  setDraft('');
                }
              }}
              placeholder="Send ephemeral message..."
              style={{ flex: 1, background: 'transparent', border: 'none', outline: 'none', color: '#fff', fontSize: 14, caretColor: '#FF4F04' }}
            />
            <button type="button" onClick={() => { if (draft.trim()) { void sendWhisper(draft); setDraft(''); } }}>
              <PaperPlaneRight size={18} weight="fill" color={draft.trim() ? '#FF4F04' : '#6B7280'} />
            </button>
          </div>
        )}
      </div>

      {/* Dedicated Bottom Call Dock */}
      <footer className="vibe-duet-footer">
        <div className="vibe-duet-dock">
          <button
            type="button"
            onClick={() => setMicMuted((v) => !v)}
            aria-label="Toggle mic"
            style={{ width: 40, height: 40, borderRadius: '50%', background: micMuted ? 'rgba(255,255,255,0.22)' : 'transparent', color: micMuted ? '#fff' : '#D1D5DB', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
          >
            {micMuted ? <MicrophoneSlash size={19} weight="fill" /> : <Microphone size={19} weight="fill" />}
          </button>
          <button
            type="button"
            onClick={() => !voiceOnly && setCamOff((v) => !v)}
            aria-label="Toggle camera"
            style={{ width: 40, height: 40, borderRadius: '50%', background: camOff || voiceOnly ? 'rgba(255,255,255,0.18)' : 'transparent', color: voiceOnly ? '#6B7280' : '#D1D5DB', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
          >
            {camOff || voiceOnly ? <VideoCameraSlash size={19} weight="fill" /> : <VideoCamera size={19} weight="fill" />}
          </button>
          {!voiceOnly && (
            <button
              type="button"
              onClick={handleFlipCamera}
              aria-label="Flip camera"
              style={{ width: 40, height: 40, borderRadius: '50%', background: 'transparent', color: '#D1D5DB', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
            >
              <CameraRotate size={19} weight="fill" />
            </button>
          )}
          <button
            type="button"
            onClick={() => setChatOpen((v) => !v)}
            aria-label="Ephemeral chat"
            style={{ position: 'relative', width: 40, height: 40, borderRadius: '50%', background: chatOpen ? 'rgba(255,79,4,0.22)' : 'transparent', color: chatOpen ? '#FF4F04' : '#D1D5DB', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
          >
            <ChatCircle size={19} weight="fill" />
            {!chatOpen && unreadChat > 0 && (
              <span style={{ position: 'absolute', top: 6, right: 6, width: 8, height: 8, borderRadius: '50%', background: '#FF4F04' }} />
            )}
          </button>
          <button
            type="button"
            onClick={endCurrentSession}
            aria-label="End match"
            style={{ width: 42, height: 42, borderRadius: '50%', background: '#EF4444', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
          >
            <PhoneDisconnect size={19} weight="fill" />
          </button>
          <button
            type="button"
            onClick={() => void startMatch(true)}
            style={{ height: 40, borderRadius: 99, background: '#FFFFFF', color: '#0A0B0E', padding: '0 16px', fontSize: 13.5, fontWeight: 800, display: 'inline-flex', alignItems: 'center', gap: 5 }}
          >
            Next <ArrowRight size={14} weight="bold" />
          </button>
        </div>
      </footer>
    </div>
  );
}
