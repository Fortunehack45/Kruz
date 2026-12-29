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
} from '@phosphor-icons/react';
import type { AvatarShape, VibePeer } from '../types';
import { Avatar } from './Avatar';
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
  currentUserAvatarUrl?: string;
  currentUserAvatarShape?: AvatarShape;
  onAddFriend: (peer: VibePeer) => void;
  onToast: (msg: string) => void;
}

/**
 * Full-bleed editorial VibeMatch with real Supabase queue/session pairing,
 * Realtime match/teardown, KruzRtcSession WebRTC audio/video, and ephemeral whispers.
 */
export function VibeMatchView({
  campus,
  currentUserId = null,
  currentUserName = 'Kruz User',
  currentUserAvatarUrl,
  currentUserAvatarShape = 'circle',
  onAddFriend,
  onToast,
}: VibeMatchViewProps) {
  const [phase, setPhase] = useState<'lobby' | 'matching' | 'connected'>('lobby');
  const [voiceOnly, setVoiceOnly] = useState(false);
  const [privacyVeil, setPrivacyVeil] = useState(false);
  const [frontCamera, setFrontCamera] = useState(true);
  const [splitScreen, setSplitScreen] = useState(false);
  const [micMuted, setMicMuted] = useState(false);
  const [camOff, setCamOff] = useState(false);
  const [chatOpen, setChatOpen] = useState(false);
  const [activeSession, setActiveSession] = useState<ActiveVibeSession | null>(null);
  const [addedIds, setAddedIds] = useState<string[]>([]);
  const [whispers, setWhispers] = useState<{ id?: string; mine: boolean; text: string }[]>([]);
  const [draft, setDraft] = useState('');
  const [callSeconds, setCallSeconds] = useState(0);
  const [showFilterSheet, setShowFilterSheet] = useState(false);
  const [selectedTopic, setSelectedTopic] = useState('Any');
  const [filterRegion, setFilterRegion] = useState('All Regions');
  const [verifiedOnly, setVerifiedOnly] = useState(true);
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

  const stopLobbyCamera = useCallback(() => {
    if (lobbyStreamRef.current) {
      lobbyStreamRef.current.getTracks().forEach((t) => t.stop());
      lobbyStreamRef.current = null;
    }
    if (lobbyVideoRef.current) {
      lobbyVideoRef.current.srcObject = null;
    }
  }, []);

  // Acquire lobby getUserMedia preview cleanly with permission-denied fallback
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

  // Call elapsed timer
  useEffect(() => {
    if (phase !== 'connected') return;
    const t = window.setInterval(() => setCallSeconds((s) => s + 1), 1000);
    return () => window.clearInterval(t);
  }, [phase, activeSession?.id]);

  // 20s queue heartbeat while waiting for a live match
  useEffect(() => {
    if (phase !== 'matching') return;
    const id = window.setInterval(() => {
      void supabase.rpc('heartbeat_vibe_queue');
    }, 20_000);
    return () => window.clearInterval(id);
  }, [phase]);

  // Unmount & beforeunload cleanup so stale queue/sessions never linger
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

  // Mount real KruzRtcSession when connected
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

  useEffect(() => {
    if (localRtcVideoRef.current && rtcState.localStream && !voiceOnly && !camOff) {
      if (localRtcVideoRef.current.srcObject !== rtcState.localStream) {
        localRtcVideoRef.current.srcObject = rtcState.localStream;
      }
      void localRtcVideoRef.current.play().catch(() => {});
    }
  }, [rtcState.localStream, voiceOnly, camOff, splitScreen]);

  const remoteStream = Array.from(rtcState.remoteStreams.values())[0] || null;
  const hasRemoteVideo = Boolean(
    remoteStream && remoteStream.getVideoTracks().some((t) => t.enabled && t.readyState === 'live'),
  );

  useEffect(() => {
    if (remoteRtcVideoRef.current && remoteStream && hasRemoteVideo) {
      if (remoteRtcVideoRef.current.srcObject !== remoteStream) {
        remoteRtcVideoRef.current.srcObject = remoteStream;
      }
      void remoteRtcVideoRef.current.play().catch(() => {});
    }
  }, [remoteStream, hasRemoteVideo, splitScreen]);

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
      setChatOpen(false);
      setCallSeconds(0);
      setPhase('matching');
      const attemptId = ++queueAttemptRef.current;

      const { data, error } = await supabase.rpc('join_vibe_queue', {
        p_mode: voiceOnly ? 'voice' : 'video',
        p_campus: filterRegion === 'All Regions' ? campus : filterRegion,
        p_topic: selectedTopic,
        p_verified_only: verifiedOnly,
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
    [campus, currentUserId, filterRegion, onToast, selectedTopic, stopLobbyCamera, verifiedOnly, voiceOnly],
  );

  // Subscribe to Realtime vibe_sessions (INSERT & UPDATE) + vibe_messages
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
            setChatOpen(false);
            if (st === 'skipped') {
              onToast('Partner moved to next — finding a new match...');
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

  // Subscribe to ephemeral whispers in active session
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
  const hasFilter = filterRegion !== 'All Regions' || !verifiedOnly;
  const regions = Array.from(new Set([...REGION_OPTIONS, campus]));

  if (phase === 'lobby') {
    return (
      <div className="vibe-desktop-stage" style={{ position: 'relative', flex: 1, height: '100%', background: '#0B0C0F', color: '#F7F8FA', overflow: 'hidden' }}>
        {!voiceOnly ? (
          <>
            <div style={{ position: 'absolute', inset: 0, background: 'radial-gradient(circle at 50% 35%, #1F2430 0%, #0B0C0F 72%)' }} />
            {!privacyVeil && !lobbyCameraError && (
              <video
                ref={lobbyVideoRef}
                autoPlay
                playsInline
                muted
                style={{
                  position: 'absolute',
                  inset: 0,
                  width: '100%',
                  height: '100%',
                  objectFit: 'cover',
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
          <div style={{ position: 'absolute', inset: 0, background: '#0B0C0F', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', paddingBottom: 140, gap: 16 }}>
            <div style={{ padding: 4, borderRadius: currentUserAvatarShape === 'square' ? '26%' : '50%', border: '1.5px solid rgba(255,255,255,0.14)' }}>
              <Avatar initials={currentUserName.slice(0, 2).toUpperCase() || 'K'} color="#2E323B" src={currentUserAvatarUrl} shape={currentUserAvatarShape} size={96} />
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
                  onClick={() => setFrontCamera((v) => !v)}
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
        <div style={{ position: 'absolute', left: 0, right: 0, bottom: 18, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 12, zIndex: 2 }}>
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
                <button type="button" className={`toggle-btn ${verifiedOnly ? 'on' : ''}`} onClick={() => setVerifiedOnly((v) => !v)}><span className="toggle-knob" /></button>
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
      <div className="vibe-desktop-stage" style={{ flex: 1, height: '100%', background: '#0B0C0F', color: '#fff', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 18, padding: '0 28px', textAlign: 'center' }}>
        <div style={{ position: 'relative', width: 96, height: 96, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
          <span style={{ position: 'absolute', inset: 0, borderRadius: currentUserAvatarShape === 'square' ? '26%' : '50%', border: '2px solid rgba(255,255,255,0.09)', borderTopColor: '#FF4F04', animation: 'spinDisc 0.9s linear infinite' }} />
          <Avatar initials={currentUserName.slice(0, 2).toUpperCase() || 'K'} color="#2E323B" src={currentUserAvatarUrl} shape={currentUserAvatarShape} size={80} />
        </div>
        <div>
          <div style={{ fontSize: 17, fontWeight: 800 }}>Finding someone live...</div>
          <div style={{ fontSize: 13, color: '#9CA3AF', marginTop: 4 }}>
            {voiceOnly ? 'Voice' : 'Video'} · {filterRegion} · {selectedTopic}. You&apos;ll pair automatically as soon as someone compatible joins.
          </div>
        </div>
        <button type="button" onClick={cancelQueue} style={{ borderRadius: 99, border: '1px solid rgba(255,255,255,0.22)', color: '#fff', padding: '10px 24px', fontSize: 13.5, fontWeight: 600 }}>
          Cancel
        </button>
      </div>
    );
  }

  const alreadyAdded = addedIds.includes(peer.id);

  return (
    <div className="vibe-desktop-stage" style={{ position: 'relative', flex: 1, height: '100%', background: '#0B0C0F', color: '#fff', overflow: 'hidden' }}>
      {voiceOnly ? (
        <div style={{ width: '100%', height: '100%', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 20 }}>
          <div style={{ display: 'flex', gap: 24, alignItems: 'center' }}>
            <Avatar initials={currentUserName.slice(0, 2).toUpperCase() || 'ME'} color="#2E323B" src={currentUserAvatarUrl} shape={currentUserAvatarShape} size={88} />
            <Avatar initials={peer.initials} color={peer.accentColor} src={peer.avatarUrl} shape={peer.avatarShape} size={88} />
          </div>
          <div style={{ fontSize: 13, color: '#9CA3AF' }}>{peer.campus}{peer.course ? ` · ${peer.course}` : ''} · {rtcState.statusText}</div>
          <div style={{ fontSize: 20, fontWeight: 800 }}>{fmt(callSeconds)}</div>
        </div>
      ) : splitScreen ? (
        <div className="vibe-split-stage" style={{ display: 'grid', gridTemplateRows: '1fr 1fr', width: '100%', height: '100%' }}>
          <div style={{ position: 'relative', background: '#111319', overflow: 'hidden' }}>
            {hasRemoteVideo ? (
              <video ref={remoteRtcVideoRef} autoPlay playsInline style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
            ) : (
              <div style={{ width: '100%', height: '100%', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 8 }}>
                <Avatar initials={peer.initials} color={peer.accentColor} src={peer.avatarUrl} shape={peer.avatarShape} size={76} />
                <span style={{ fontSize: 12.5, color: '#9CA3AF' }}>{rtcState.statusText}</span>
              </div>
            )}
          </div>
          <div style={{ position: 'relative', background: '#151821', borderTop: '2px solid #000', overflow: 'hidden' }}>
            {!camOff && rtcState.localStream ? (
              <video ref={localRtcVideoRef} autoPlay playsInline muted style={{ width: '100%', height: '100%', objectFit: 'cover', transform: 'scaleX(-1)' }} />
            ) : (
              <div style={{ width: '100%', height: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                <Avatar initials={(currentUserName || 'ME').slice(0, 2).toUpperCase()} color="#2E323B" src={currentUserAvatarUrl} shape={currentUserAvatarShape} size={64} />
              </div>
            )}
          </div>
        </div>
      ) : (
        <>
          {hasRemoteVideo ? (
            <video ref={remoteRtcVideoRef} autoPlay playsInline style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', objectFit: 'cover' }} />
          ) : (
            <div style={{ position: 'absolute', inset: 0, background: 'radial-gradient(circle at 50% 40%, #1C202C 0%, #0B0C0F 74%)', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 12 }}>
              <Avatar initials={peer.initials} color={peer.accentColor} src={peer.avatarUrl} shape={peer.avatarShape} size={96} />
              <span style={{ fontSize: 13, color: '#9CA3AF' }}>{rtcState.statusText}</span>
            </div>
          )}
          <div style={{ position: 'absolute', top: 0, left: 0, right: 0, height: 130, background: 'linear-gradient(180deg, rgba(0,0,0,0.72), transparent)', pointerEvents: 'none' }} />
          <div style={{ position: 'absolute', bottom: 0, left: 0, right: 0, height: 220, background: 'linear-gradient(0deg, rgba(0,0,0,0.85), transparent)', pointerEvents: 'none' }} />
          {!camOff && (
            <button type="button" onClick={() => setSplitScreen(true)} style={{ position: 'absolute', top: 'calc(68px + var(--safe-top))', right: 14, width: 92, height: 124, borderRadius: 16, overflow: 'hidden', border: '1.5px solid rgba(255,255,255,0.82)', padding: 0, background: '#151821' }}>
              {rtcState.localStream ? (
                <video ref={localRtcVideoRef} autoPlay playsInline muted style={{ width: '100%', height: '100%', objectFit: 'cover', transform: 'scaleX(-1)' }} />
              ) : (
                <div style={{ width: '100%', height: '100%', background: '#151821' }} />
              )}
            </button>
          )}
        </>
      )}

      {/* Top identity bar */}
      <div style={{ position: 'absolute', top: 0, left: 0, right: 0, padding: 'calc(12px + var(--safe-top)) 14px 0', display: 'flex', justifyContent: 'space-between', alignItems: 'center', zIndex: 3 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <Avatar initials={peer.initials} color={peer.accentColor} src={peer.avatarUrl} shape={peer.avatarShape} size={36} />
          <div>
            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <strong style={{ fontSize: 14.5 }}>{peer.name}</strong>
              {peer.verifiedEdu && <VerifiedSeal size={13} />}
              {peer.affiliatedOrg && <AffiliateBadge orgName={peer.affiliatedOrg} avatarUrl={peer.affiliatedOrgAvatarUrl} size={14} />}
            </div>
            <div style={{ fontSize: 11.5, opacity: 0.82 }}>
              {peer.campus}{peer.course ? ` · ${peer.course}` : ''} · {fmt(callSeconds)} · {rtcState.connected ? 'Live' : rtcState.statusText}
            </div>
          </div>
        </div>
        <div style={{ display: 'flex', gap: 7, alignItems: 'center' }}>
          <button
            type="button"
            onClick={() => {
              if (!alreadyAdded) {
                setAddedIds((p) => [...p, peer.id]);
                onAddFriend(peer);
              }
            }}
            style={{ borderRadius: 99, background: alreadyAdded ? 'rgba(21,24,33,0.82)' : '#FFFFFF', color: alreadyAdded ? '#fff' : '#0A0B0E', padding: '7px 13px', fontSize: 12, fontWeight: 700 }}
          >
            {alreadyAdded ? 'Added' : '+ Add'}
          </button>
          <button type="button" onClick={() => void reportCurrentSession()} style={{ width: 34, height: 34, borderRadius: '50%', background: 'rgba(18,20,26,0.6)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }} aria-label="Report">
            <Flag size={15} weight="fill" />
          </button>
        </div>
      </div>

      {/* Bottom Prompt + Ephemeral Chat + Call Dock */}
      <div style={{ position: 'absolute', left: 14, right: 14, bottom: 14, display: 'flex', flexDirection: 'column', gap: 10, zIndex: 3, maxWidth: 560, margin: '0 auto' }}>
        {whispers.length > 0 ? (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
            {whispers.slice(-3).map((w, i) => (
              <div key={w.id || i} style={{ alignSelf: w.mine ? 'flex-end' : 'flex-start', borderRadius: 14, background: w.mine ? '#FF4F04' : 'rgba(21,24,33,0.86)', padding: '7px 12px', fontSize: 13 }}>{w.text}</div>
            ))}
          </div>
        ) : (
          <button type="button" onClick={() => void sendWhisper(peer.icebreakers[0] || DEFAULT_ICEBREAKERS[0])} style={{ alignSelf: 'flex-start', borderRadius: 99, background: 'rgba(18,20,26,0.8)', border: '1px solid rgba(255,255,255,0.12)', color: '#fff', padding: '7px 13px', fontSize: 12, display: 'inline-flex', alignItems: 'center', gap: 6 }}>
            <ChatCircle size={13} color="#D1D5DB" /> Prompt: {peer.icebreakers[0] || DEFAULT_ICEBREAKERS[0]}
          </button>
        )}

        {chatOpen && (
          <div style={{ height: 44, borderRadius: 99, background: 'rgba(18,20,26,0.92)', border: '1px solid rgba(255,255,255,0.16)', display: 'flex', alignItems: 'center', padding: '0 16px', gap: 8 }}>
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

        <div style={{ height: 58, borderRadius: 29, background: 'rgba(18,20,26,0.92)', border: '1px solid rgba(255,255,255,0.1)', padding: '0 10px', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <button type="button" onClick={() => setMicMuted((v) => !v)} aria-label="Toggle mic" style={{ width: 40, height: 40, borderRadius: '50%', background: micMuted ? 'rgba(255,255,255,0.22)' : 'transparent', color: micMuted ? '#fff' : '#D1D5DB', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            {micMuted ? <MicrophoneSlash size={19} weight="fill" /> : <Microphone size={19} weight="fill" />}
          </button>
          <button type="button" onClick={() => !voiceOnly && setCamOff((v) => !v)} aria-label="Toggle camera" style={{ width: 40, height: 40, borderRadius: '50%', background: camOff || voiceOnly ? 'rgba(255,255,255,0.22)' : 'transparent', color: '#D1D5DB', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            {camOff || voiceOnly ? <VideoCameraSlash size={19} weight="fill" /> : <VideoCamera size={19} weight="fill" />}
          </button>
          <button type="button" onClick={() => setChatOpen((v) => !v)} aria-label="Ephemeral chat" style={{ width: 40, height: 40, borderRadius: '50%', background: chatOpen ? 'rgba(255,79,4,0.22)' : 'transparent', color: chatOpen ? '#FF4F04' : '#D1D5DB', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            <ChatCircle size={19} weight="fill" />
          </button>
          <button type="button" onClick={endCurrentSession} aria-label="End match" style={{ width: 42, height: 42, borderRadius: '50%', background: '#EF4444', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            <PhoneDisconnect size={19} weight="fill" />
          </button>
          <button type="button" onClick={() => void startMatch(true)} style={{ height: 40, borderRadius: 99, background: '#FFFFFF', color: '#0A0B0E', padding: '0 16px', fontSize: 13.5, fontWeight: 800, display: 'inline-flex', alignItems: 'center', gap: 5 }}>
            Next <ArrowRight size={14} weight="bold" />
          </button>
        </div>
      </div>
    </div>
  );
}
