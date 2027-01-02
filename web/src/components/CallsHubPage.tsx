import { useEffect, useRef, useState } from 'react';
import {
  ArrowLeft,
  CalendarBlank,
  Check,
  LinkSimple,
  Microphone,
  MicrophoneSlash,
  Phone,
  PhoneDisconnect,
  Plus,
  SpeakerHigh,
  SpeakerSlash,
  VideoCamera,
  VideoCameraSlash,
  X,
} from '@phosphor-icons/react';
import { Avatar } from './Avatar';
import type { AvatarShape } from '../types';
import { KruzRtcSession, type KruzRtcState } from '../services/kruzRtcEngine';
import {
  filterInvitableFriends,
  resolveAvatarShape,
  resolveCallVisualKind,
  type CallVisualKindWeb,
} from '../services/kruzApi';

export type { CallVisualKindWeb };
export { filterInvitableFriends, resolveCallVisualKind };

export interface MutualFriendWeb {
  id: string;
  display_name: string;
  handle: string;
  avatar_url?: string | null;
  avatar_shape?: string | null;
  account_tier?: string | null;
  campus?: string;
}

export interface CallParticipantWeb {
  user_id: string;
  role: string;
  status: string;
  display_name: string;
  handle: string;
  avatar_url?: string | null;
  avatar_shape?: string | null;
  account_tier?: string | null;
}

export interface CallRecordWeb {
  id: string;
  host_id: string;
  call_type: 'voice' | 'video';
  mode: 'direct' | 'group' | 'scheduled' | 'multi';
  title: string;
  status: 'ringing' | 'active' | 'scheduled' | 'ended' | 'missed' | 'declined';
  invite_code: string;
  conversation_id?: string | null;
  group_name?: string | null;
  group_avatar_url?: string | null;
  scheduled_for?: string | null;
  my_status: string;
  my_role: string;
  participants: CallParticipantWeb[];
}

function CallVisualAvatar({
  call,
  currentUserId,
  size = 44,
}: {
  call: CallRecordWeb;
  currentUserId: string | null;
  size?: number;
}) {
  const participants = Array.isArray(call.participants) ? call.participants : [];
  const kind = resolveCallVisualKind(call);
  const others = participants.filter((p) => p.user_id !== currentUserId);
  const headerTitle = call.group_name?.trim() || call.title || 'Call';
  if (kind === 'group') {
    return (
      <Avatar
        initials={headerTitle.slice(0, 2).toUpperCase() || 'GC'}
        color="#23232A"
        src={call.group_avatar_url || undefined}
        shape="square"
        size={size}
      />
    );
  }
  if (kind === 'multi' && participants.length >= 2) {
    const first = others[0] || participants[0];
    const second = others[1] || participants[1];
    const firstShape = resolveAvatarShape(first.account_tier, first.avatar_shape);
    const secondShape = resolveAvatarShape(second.account_tier, second.avatar_shape);
    const subSize = Math.round(size * 0.72);
    return (
      <div style={{ position: 'relative', width: size + 10, height: size, flexShrink: 0 }}>
        <div style={{ position: 'absolute', left: 0, top: Math.round((size - subSize) / 2) }}>
          <Avatar initials={first.display_name.slice(0, 2).toUpperCase()} color="#2E323B" src={first.avatar_url || undefined} shape={firstShape} size={subSize} />
        </div>
        <div style={{ position: 'absolute', right: 0, top: Math.round((size - subSize) / 2), borderRadius: secondShape === 'square' ? '24%' : '50%', border: '2px solid var(--bg-subtle)' }}>
          <Avatar initials={second.display_name.slice(0, 2).toUpperCase()} color="#3F4450" src={second.avatar_url || undefined} shape={secondShape} size={subSize} />
        </div>
      </div>
    );
  }
  const peer = others[0] || participants[0];
  const label = peer?.display_name || headerTitle;
  return (
    <Avatar
      initials={label.slice(0, 2).toUpperCase() || 'KC'}
      color="#2E323B"
      src={peer?.avatar_url || undefined}
      shape={resolveAvatarShape(peer?.account_tier, peer?.avatar_shape)}
      size={size}
    />
  );
}

export function CallsHubPage({
  currentUserId,
  calls,
  friends,
  onStartCall,
  onJoinByCode,
  onRejoinCall,
  onStartScheduledCall,
  onCancelCall,
  onBack,
}: {
  currentUserId: string | null;
  calls: CallRecordWeb[];
  friends: MutualFriendWeb[];
  onStartCall: (callType: 'voice' | 'video', title: string, friendIds: string[], scheduledForIso: string | null) => void;
  onJoinByCode: (code: string) => void;
  onRejoinCall: (call: CallRecordWeb) => void;
  onStartScheduledCall?: (call: CallRecordWeb) => void;
  onCancelCall?: (call: CallRecordWeb) => void;
  onBack: () => void;
}) {
  const [filter, setFilter] = useState<'all' | 'missed' | 'scheduled'>('all');
  const [showNew, setShowNew] = useState(false);
  const [scheduleMode, setScheduleMode] = useState(false);
  const [showJoinCode, setShowJoinCode] = useState(false);
  const [joinCode, setJoinCode] = useState('');
  const [callType, setCallType] = useState<'voice' | 'video'>('voice');
  const [title, setTitle] = useState('');
  const [selectedFriends, setSelectedFriends] = useState<string[]>([]);
  const [schedDate, setSchedDate] = useState(() => new Date(Date.now() + 3600_000).toISOString().slice(0, 10));
  const [schedTime, setSchedTime] = useState(() => {
    const d = new Date(Date.now() + 3600_000);
    return `${String(d.getHours()).padStart(2, '0')}:${String(Math.floor(d.getMinutes() / 15) * 15).padStart(2, '0')}`;
  });

  const filtered = calls.filter((c) => {
    if (filter === 'missed') return c.my_status === 'missed' || c.status === 'missed';
    if (filter === 'scheduled') return c.status === 'scheduled';
    return true;
  });

  return (
    <div className="full-page-overlay">
      <header className="full-page-header" style={{ borderBottom: 'none' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <button className="top-circle-btn" onClick={onBack} aria-label="Back">
            <ArrowLeft size={18} weight="bold" />
          </button>
          <span style={{ fontSize: 19, fontWeight: 800, letterSpacing: '-0.03em' }}>Calls</span>
        </div>
        <button
          className="top-circle-btn"
          onClick={() => {
            setScheduleMode(false);
            setShowNew(true);
          }}
          aria-label="New call"
        >
          <Plus size={18} weight="bold" />
        </button>
      </header>

      <div className="calls-desktop-layout" style={{ flex: 1, overflowY: 'auto', padding: '4px 16px 32px' }}>
        <div className="calls-desktop-left">
          {/* WhatsApp-style Quick Actions */}
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 10 }}>
            {[
              { label: 'New Call', icon: <Phone size={20} color="var(--brand)" weight="bold" />, onClick: () => { setScheduleMode(false); setShowNew(true); } },
              { label: 'Schedule', icon: <CalendarBlank size={20} color="var(--brand)" weight="bold" />, onClick: () => { setScheduleMode(true); setShowNew(true); } },
              { label: 'Join Code', icon: <LinkSimple size={20} color="var(--brand)" weight="bold" />, onClick: () => setShowJoinCode(true) },
            ].map((a) => (
              <button
                key={a.label}
                type="button"
                onClick={a.onClick}
                style={{
                  borderRadius: 16,
                  background: 'var(--bg-subtle)',
                  padding: '14px 8px',
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  gap: 6,
                  fontSize: 12.5,
                  fontWeight: 700,
                  color: 'var(--ink-primary)',
                }}
              >
                {a.icon}
                <span>{a.label}</span>
              </button>
            ))}
          </div>

          <div className="calls-desktop-info-card">
            <strong style={{ fontSize: 14, color: 'var(--ink-primary)' }}>Mutual Friends ({friends.length})</strong>
            <span style={{ fontSize: 12.5, color: 'var(--ink-muted)', lineHeight: 1.45 }}>
              Start direct, multi-friend, or group conversation calls with end-to-end encrypted signaling.
            </span>
          </div>
        </div>

        <div className="calls-desktop-right">
          {/* Filter pills */}
          <div style={{ display: 'flex', gap: 8 }}>
            {(['all', 'missed', 'scheduled'] as const).map((f) => (
              <button
                key={f}
                type="button"
                className={`r-chip ${filter === f ? 'active' : ''}`}
                onClick={() => setFilter(f)}
                style={{ textTransform: 'capitalize' }}
              >
                {f}
              </button>
            ))}
          </div>

          {filtered.length === 0 ? (
            <div style={{ padding: '48px 20px', textAlign: 'center', color: 'var(--ink-muted)', fontSize: 13.5 }}>
              <div style={{ fontWeight: 800, fontSize: 16, color: 'var(--ink-primary)', marginBottom: 6 }}>
                {filter === 'missed' ? 'No missed calls' : filter === 'scheduled' ? 'No scheduled calls' : 'No calls yet'}
              </div>
              Start a voice, video, or group call with mutual friends, or schedule one in advance.
            </div>
          ) : (
            filtered.map((call) => {
              const participants = Array.isArray(call.participants) ? call.participants : [];
              const missed = call.my_status === 'missed' || call.status === 'missed';
              const others = participants.filter((p) => p.user_id !== currentUserId);
              const label = call.group_name?.trim() || others.map((p) => p.display_name).join(', ') || call.title;
              const isScheduled = call.status === 'scheduled';
              const isHost = Boolean(currentUserId && call.host_id === currentUserId);
              const visualKind = resolveCallVisualKind(call);
              return (
                <div
                  key={call.id}
                  onClick={() => (isScheduled && onStartScheduledCall ? onStartScheduledCall(call) : onRejoinCall(call))}
                  style={{
                    borderRadius: 18,
                    background: 'var(--bg-subtle)',
                    padding: 14,
                    display: 'flex',
                    alignItems: 'center',
                    gap: 12,
                    cursor: 'pointer',
                  }}
                >
                  <CallVisualAvatar call={call} currentUserId={currentUserId} size={44} />
                  <div style={{ flex: 1, minWidth: 0 }}>
                    <div style={{ fontWeight: 700, fontSize: 14.5, color: missed ? 'var(--crimson)' : 'var(--ink-primary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                      {label}
                    </div>
                    <div style={{ fontSize: 12, color: missed ? 'var(--crimson)' : 'var(--ink-muted)' }}>
                      {call.call_type === 'video' ? 'Video' : 'Voice'}
                      {visualKind === 'group' ? ` · Group (${participants.length})` : visualKind === 'multi' ? ` · Multi (${participants.length})` : ''}
                      {missed ? ' · Missed' : isScheduled ? ` · Scheduled · Code ${call.invite_code}` : call.status === 'active' ? ' · Live' : ''}
                    </div>
                  </div>
                  {isScheduled && (
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6 }} onClick={(e) => e.stopPropagation()}>
                      <button
                        type="button"
                        onClick={() => (onStartScheduledCall ? onStartScheduledCall(call) : onRejoinCall(call))}
                        style={{ padding: '6px 12px', borderRadius: 99, background: 'var(--brand)', color: '#fff', fontSize: 12, fontWeight: 700 }}
                      >
                        Start
                      </button>
                      {isHost && onCancelCall && (
                        <button
                          type="button"
                          onClick={() => onCancelCall(call)}
                          style={{ padding: '6px 10px', borderRadius: 99, background: 'var(--bg-input)', color: 'var(--crimson)', fontSize: 12, fontWeight: 700 }}
                        >
                          Cancel
                        </button>
                      )}
                    </div>
                  )}
                  <span className="top-circle-btn" style={{ color: 'var(--brand)' }}>
                    {call.call_type === 'video' ? <VideoCamera size={17} weight="fill" /> : <Phone size={17} weight="bold" />}
                  </span>
                </div>
              );
            })
          )}
        </div>
      </div>

      {showNew && (
        <div className="sheet-backdrop" style={{ zIndex: 260, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }} onClick={() => setShowNew(false)}>
          <div style={{ width: '100%', maxWidth: 420, borderRadius: 22, background: 'var(--bg-subtle)', padding: 20, display: 'flex', flexDirection: 'column', gap: 12 }} onClick={(e) => e.stopPropagation()}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <strong style={{ fontSize: 17 }}>{scheduleMode ? 'Schedule a Call' : 'Start a Call'}</strong>
              <button type="button" onClick={() => setShowNew(false)} style={{ color: 'var(--ink-muted)' }}><X size={18} weight="bold" /></button>
            </div>
            <div style={{ display: 'flex', gap: 8 }}>
              {(['voice', 'video'] as const).map((t) => (
                <button
                  key={t}
                  type="button"
                  className={`r-chip ${callType === t ? 'active' : ''}`}
                  style={{ flex: 1, height: 36, textTransform: 'capitalize' }}
                  onClick={() => setCallType(t)}
                >
                  {t} Call
                </button>
              ))}
            </div>
            <input
              value={title}
              onChange={(e) => setTitle(e.target.value.slice(0, 50))}
              placeholder="Call title (optional)"
              style={{ width: '100%', height: 42, borderRadius: 12, border: 'none', background: 'var(--bg-input)', color: 'var(--ink-primary)', padding: '0 14px', fontSize: 14 }}
            />
            {scheduleMode && (
              <div style={{ display: 'grid', gridTemplateColumns: '1.2fr 1fr', gap: 10 }}>
                <label style={{ display: 'flex', flexDirection: 'column', gap: 4, fontSize: 11.5, fontWeight: 700, color: 'var(--ink-muted)' }}>
                  Date
                  <input
                    type="date"
                    value={schedDate}
                    min={new Date().toISOString().slice(0, 10)}
                    onChange={(e) => setSchedDate(e.target.value)}
                    style={{ height: 42, borderRadius: 12, border: 'none', background: 'var(--bg-input)', color: 'var(--ink-primary)', padding: '0 12px', fontSize: 13.5, fontWeight: 600 }}
                  />
                </label>
                <label style={{ display: 'flex', flexDirection: 'column', gap: 4, fontSize: 11.5, fontWeight: 700, color: 'var(--ink-muted)' }}>
                  Time
                  <input
                    type="time"
                    value={schedTime}
                    onChange={(e) => setSchedTime(e.target.value)}
                    style={{ height: 42, borderRadius: 12, border: 'none', background: 'var(--bg-input)', color: 'var(--ink-primary)', padding: '0 12px', fontSize: 13.5, fontWeight: 600 }}
                  />
                </label>
              </div>
            )}
            <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--ink-muted)' }}>Invite friends (mutual followers only)</div>
            <div style={{ maxHeight: 180, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 6 }}>
              {friends.length === 0 ? (
                <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>Follow each other to become friends and invite them, or create a call code to share.</div>
              ) : (
                friends.map((fr) => {
                  const picked = selectedFriends.includes(fr.id);
                  return (
                    <button
                      key={fr.id}
                      type="button"
                      onClick={() => setSelectedFriends((prev) => (picked ? prev.filter((x) => x !== fr.id) : [...prev, fr.id]))}
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        padding: '9px 12px',
                        borderRadius: 12,
                        background: picked ? 'rgba(255,90,54,0.14)' : 'var(--bg-input)',
                        textAlign: 'left',
                      }}
                    >
                      <span style={{ fontSize: 13.5, fontWeight: 700, color: 'var(--ink-primary)' }}>{fr.display_name} <span style={{ color: 'var(--ink-muted)', fontWeight: 500 }}>@{fr.handle}</span></span>
                      {picked && <Check size={16} weight="bold" color="var(--brand)" />}
                    </button>
                  );
                })
              )}
            </div>
            <button
              type="button"
              className="btn-primary"
              style={{ width: '100%', height: 44, background: 'var(--brand)', color: '#fff' }}
              onClick={() => {
                const schedIso = scheduleMode
                  ? new Date(`${schedDate}T${schedTime || '12:00'}:00`).toISOString()
                  : null;
                onStartCall(callType, title.trim(), selectedFriends, schedIso);
                setShowNew(false);
                setTitle('');
                setSelectedFriends([]);
              }}
            >
              {scheduleMode ? 'Schedule Call' : `Start ${callType === 'video' ? 'Video' : 'Voice'} Call`}
            </button>
          </div>
        </div>
      )}

      {showJoinCode && (
        <div className="sheet-backdrop" style={{ zIndex: 260, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }} onClick={() => setShowJoinCode(false)}>
          <div style={{ width: '100%', maxWidth: 360, borderRadius: 22, background: 'var(--bg-subtle)', padding: 20, display: 'flex', flexDirection: 'column', gap: 12 }} onClick={(e) => e.stopPropagation()}>
            <strong style={{ fontSize: 17 }}>Join call by code</strong>
            <input
              value={joinCode}
              onChange={(e) => setJoinCode(e.target.value.toUpperCase().slice(0, 12))}
              placeholder="Enter 8-character call code"
              style={{ width: '100%', height: 44, borderRadius: 12, border: 'none', background: 'var(--bg-input)', color: 'var(--ink-primary)', padding: '0 14px', fontSize: 15, fontWeight: 700 }}
            />
            <button
              type="button"
              className="btn-primary"
              disabled={joinCode.trim().length < 4}
              style={{ width: '100%', height: 42, background: 'var(--brand)', color: '#fff' }}
              onClick={() => {
                onJoinByCode(joinCode.trim());
                setJoinCode('');
                setShowJoinCode(false);
              }}
            >
              Join Call
            </button>
          </div>
        </div>
      )}
    </div>
  );
}

/** Full-screen Kruz Active Voice / Video / Group Call with highest-quality camera & mid-call friend invite. */
export function ActiveCallOverlay({
  call,
  currentUserId = null,
  currentUserName,
  currentUserAvatarUrl,
  currentUserAvatarShape = 'circle',
  friends,
  onInviteFriend,
  onEnd,
  onToast,
}: {
  call: CallRecordWeb;
  currentUserId?: string | null;
  currentUserName?: string;
  currentUserAvatarUrl?: string;
  currentUserAvatarShape?: AvatarShape;
  friends: MutualFriendWeb[];
  onInviteFriend: (friendId: string) => void;
  onEnd: () => void;
  onToast?: (msg: string) => void;
}) {
  const [muted, setMuted] = useState(false);
  const [camOn, setCamOn] = useState(call.call_type === 'video');
  const [speakerOn, setSpeakerOn] = useState(call.call_type === 'video');
  const [showInvite, setShowInvite] = useState(false);
  const [elapsed, setElapsed] = useState(0);
  const [rtcState, setRtcState] = useState<KruzRtcState>({
    connected: false,
    peerCount: 0,
    statusText: 'Connecting...',
    speakingIds: [],
    remoteStreams: new Map(),
    localStream: null,
    error: null,
  });
  const localVideoRef = useRef<HTMLVideoElement | null>(null);
  const rtcRef = useRef<KruzRtcSession | null>(null);

  useEffect(() => {
    const id = window.setInterval(() => setElapsed((s) => s + 1), 1000);
    return () => window.clearInterval(id);
  }, [call.id]);

  useEffect(() => {
    const rtc = new KruzRtcSession({
      room: `call:${call.id}`,
      mode: 'call',
      role: 'caller',
      displayName: call.group_name || call.title || 'Caller',
      initialMuted: muted,
      initialCamOn: camOn,
      onStateChange: (next) => setRtcState(next),
    });
    rtcRef.current = rtc;
    return () => {
      rtc.destroy();
      rtcRef.current = null;
    };
  }, [call.id]);

  useEffect(() => {
    rtcRef.current?.setMuted(muted);
  }, [muted]);

  useEffect(() => {
    void rtcRef.current?.setCamera(camOn);
  }, [camOn]);

  useEffect(() => {
    if (localVideoRef.current && rtcState.localStream && camOn) {
      if (localVideoRef.current.srcObject !== rtcState.localStream) {
        localVideoRef.current.srcObject = rtcState.localStream;
      }
      void localVideoRef.current.play().catch(() => {});
    }
  }, [rtcState.localStream, camOn]);

  const timer = `${String(Math.floor(elapsed / 60)).padStart(2, '0')}:${String(elapsed % 60).padStart(2, '0')}`;
  const headerTitle = call.group_name?.trim() || call.title;
  const participants = Array.isArray(call.participants) ? call.participants : [];
  const invitableFriends = filterInvitableFriends(friends, participants);
  const visibleParticipants = participants
    .filter((p) => p.status !== 'left' && (!currentUserId || p.user_id !== currentUserId))
    .slice(0, 5);

  const toggleSpeaker = () => {
    const next = !speakerOn;
    setSpeakerOn(next);
    document.querySelectorAll('audio').forEach((el) => {
      try {
        el.volume = next ? 1.0 : 0.45;
      } catch {
        // ignore
      }
    });
    onToast?.(next ? 'Speaker output active' : 'Standard audio output');
  };

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 200, background: '#0C0C0E', display: 'flex', flexDirection: 'column', justifyContent: 'space-between', padding: '24px 20px calc(24px + var(--safe-bottom))' }}>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 12 }}>
        <CallVisualAvatar call={call} currentUserId={currentUserId} size={42} />
        <div style={{ textAlign: 'left' }}>
          <div style={{ fontSize: 19, fontWeight: 800, color: '#fff' }}>{headerTitle}</div>
          <div style={{ fontSize: 13, color: rtcState.error ? '#F59E0B' : rtcState.connected ? '#22C55E' : '#9CA3AF', marginTop: 2 }}>
            {call.call_type === 'video' ? 'Video' : 'Voice'} · {timer} · {rtcState.error || rtcState.statusText} · Code {call.invite_code}
          </div>
        </div>
      </div>

      <div style={{ flex: 1, display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: 14, alignContent: 'center', maxWidth: 900, width: '100%', margin: '0 auto', padding: '20px 0' }}>
        <div style={{ borderRadius: 22, background: '#151519', overflow: 'hidden', position: 'relative', minHeight: 220, display: 'flex', alignItems: 'center', justifyContent: 'center', border: rtcState.speakingIds.length > 0 && !muted ? '2px solid #FF5A36' : '2px solid transparent' }}>
          {camOn && rtcState.localStream ? (
            <video
              ref={localVideoRef}
              data-kruz-call="true"
              autoPlay
              playsInline
              muted
              controls={false}
              disablePictureInPicture
              poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"
              style={{ width: '100%', height: '100%', objectFit: 'cover', background: 'transparent', transform: 'scaleX(-1)' }}
            />
          ) : (
            <div style={{ textAlign: 'center', color: '#fff', padding: 16 }}>
              <Avatar
                initials={(currentUserName || 'ME').slice(0, 2).toUpperCase()}
                color="#2E323B"
                src={currentUserAvatarUrl}
                shape={currentUserAvatarShape}
                size={64}
              />
              <div style={{ marginTop: 10, fontWeight: 700, fontSize: 14 }}>You</div>
              <div style={{ fontSize: 11.5, color: rtcState.error ? '#F59E0B' : muted ? '#9CA3AF' : '#22C55E', marginTop: 2 }}>
                {rtcState.error ? rtcState.error : muted ? 'Muted' : 'Mic live'}
              </div>
            </div>
          )}
        </div>
        {visibleParticipants.map((pt) => {
          const remoteStream = rtcState.remoteStreams.get(pt.user_id);
          const hasRemoteVideo = Boolean(remoteStream && remoteStream.getVideoTracks().some((t) => t.enabled && t.readyState === 'live'));
          const isSpeaking = rtcState.speakingIds.includes(pt.user_id);
          return (
            <div
              key={pt.user_id}
              style={{
                borderRadius: 22,
                background: '#151519',
                minHeight: 220,
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'center',
                justifyContent: 'center',
                gap: 10,
                padding: hasRemoteVideo ? 0 : 16,
                overflow: 'hidden',
                position: 'relative',
                border: isSpeaking ? '2px solid #FF5A36' : '2px solid transparent',
              }}
            >
              {hasRemoteVideo && remoteStream ? (
                <video
                  data-kruz-call="true"
                  autoPlay
                  playsInline
                  muted
                  controls={false}
                  disablePictureInPicture
                  poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"
                  ref={(el) => {
                    if (el && el.srcObject !== remoteStream) {
                      el.srcObject = remoteStream;
                      void el.play().catch(() => {});
                    }
                  }}
                  style={{ width: '100%', height: '100%', objectFit: 'cover', background: 'transparent' }}
                />
              ) : (
                <>
                  <Avatar initials={pt.display_name.slice(0, 2).toUpperCase()} color="#2E323B" src={pt.avatar_url || undefined} shape={resolveAvatarShape(pt.account_tier, pt.avatar_shape)} size={64} />
                  <div style={{ fontWeight: 700, color: '#fff', fontSize: 14.5 }}>{pt.display_name}</div>
                  <div style={{ fontSize: 12, color: isSpeaking ? '#FF5A36' : remoteStream ? '#22C55E' : '#9CA3AF' }}>
                    {isSpeaking ? 'Speaking...' : remoteStream ? 'Audio live' : pt.status === 'joined' ? 'Connecting audio...' : pt.status === 'ringing' ? 'Ringing...' : pt.status}
                  </div>
                </>
              )}
            </div>
          );
        })}
      </div>

      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 14, background: '#17171C', borderRadius: 32, padding: '14px 22px', width: 'fit-content', margin: '0 auto' }}>
        <button type="button" onClick={() => setMuted((v) => !v)} aria-label={muted ? 'Unmute' : 'Mute'} style={{ width: 48, height: 48, borderRadius: '50%', background: muted ? '#fff' : '#26262E', color: muted ? '#000' : '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
          {muted ? <MicrophoneSlash size={21} weight="bold" /> : <Microphone size={21} weight="bold" />}
        </button>
        <button type="button" onClick={() => setCamOn((v) => !v)} aria-label={camOn ? 'Turn off camera' : 'Turn on camera'} style={{ width: 48, height: 48, borderRadius: '50%', background: camOn ? '#fff' : '#26262E', color: camOn ? '#000' : '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
          {camOn ? <VideoCamera size={21} weight="fill" /> : <VideoCameraSlash size={21} weight="bold" />}
        </button>
        <button type="button" onClick={toggleSpeaker} aria-label="Toggle speaker output" style={{ width: 48, height: 48, borderRadius: '50%', background: speakerOn ? '#fff' : '#26262E', color: speakerOn ? '#000' : '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
          {speakerOn ? <SpeakerHigh size={21} weight="fill" /> : <SpeakerSlash size={21} weight="bold" />}
        </button>
        <button type="button" onClick={() => setShowInvite(true)} style={{ width: 48, height: 48, borderRadius: '50%', background: '#26262E', color: '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }} aria-label="Add friend">
          <Plus size={21} weight="bold" />
        </button>
        <button type="button" onClick={onEnd} style={{ width: 52, height: 52, borderRadius: '50%', background: '#FF453A', color: '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }} aria-label="End call">
          <PhoneDisconnect size={22} weight="fill" />
        </button>
      </div>

      {showInvite && (
        <div className="sheet-backdrop" style={{ zIndex: 265, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }} onClick={() => setShowInvite(false)}>
          <div style={{ width: '100%', maxWidth: 380, borderRadius: 22, background: '#151519', padding: 20, display: 'flex', flexDirection: 'column', gap: 10 }} onClick={(e) => e.stopPropagation()}>
            <strong style={{ color: '#fff', fontSize: 17 }}>Add friends to call</strong>
            <div style={{ fontSize: 12.5, color: '#FF5A36', fontWeight: 700 }}>Call code: {call.invite_code}</div>
            {invitableFriends.length === 0 ? (
              <div style={{ fontSize: 13, color: '#9CA3AF' }}>All mutual friends are already in this call, or share the call code above.</div>
            ) : (
              invitableFriends.map((fr) => (
                <div key={fr.id} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '9px 12px', borderRadius: 12, background: '#1F1F26', gap: 10 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 9, minWidth: 0 }}>
                    <Avatar initials={fr.display_name.slice(0, 2).toUpperCase()} color="#2E323B" src={fr.avatar_url || undefined} shape={resolveAvatarShape(fr.account_tier, fr.avatar_shape)} size={32} />
                    <span style={{ color: '#fff', fontSize: 13.5, fontWeight: 600, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{fr.display_name} (@{fr.handle})</span>
                  </div>
                  <button type="button" onClick={() => { onInviteFriend(fr.id); setShowInvite(false); }} style={{ padding: '5px 12px', borderRadius: 99, background: '#FF5A36', color: '#fff', fontSize: 12, fontWeight: 700, flexShrink: 0 }}>
                    Invite
                  </button>
                </div>
              ))
            )}
          </div>
        </div>
      )}
    </div>
  );
}

export function IncomingCallOverlay({
  call,
  currentUserId = null,
  onAccept,
  onDecline,
}: {
  call: CallRecordWeb;
  currentUserId?: string | null;
  onAccept: () => void;
  onDecline: () => void;
}) {
  const participants = Array.isArray(call.participants) ? call.participants : [];
  const host = participants.find((p) => p.role === 'host') || participants[0];
  const headerTitle = call.group_name?.trim() || host?.display_name || call.title;
  const visualKind = resolveCallVisualKind(call);

  useEffect(() => {
    const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
    if (!AudioCtx) return;
    let ctx: AudioContext | null = null;
    let timer: number | null = null;
    let stopped = false;

    const playRingBurst = () => {
      if (stopped || !ctx) return;
      try {
        if (ctx.state === 'suspended') {
          void ctx.resume().catch(() => {});
        }
        const now = ctx.currentTime;
        const gain = ctx.createGain();
        gain.gain.setValueAtTime(0.0001, now);
        gain.gain.linearRampToValueAtTime(0.11, now + 0.04);
        gain.gain.setValueAtTime(0.11, now + 1.65);
        gain.gain.exponentialRampToValueAtTime(0.0001, now + 1.8);
        gain.connect(ctx.destination);

        const osc1 = ctx.createOscillator();
        const osc2 = ctx.createOscillator();
        osc1.type = 'sine';
        osc2.type = 'sine';
        osc1.frequency.setValueAtTime(440, now);
        osc2.frequency.setValueAtTime(480, now);
        osc1.connect(gain);
        osc2.connect(gain);
        osc1.start(now);
        osc2.start(now);
        osc1.stop(now + 1.82);
        osc2.stop(now + 1.82);
      } catch {
        // Ignore browser autoplay restrictions until user interacts
      }
    };

    try {
      ctx = new AudioCtx();
      playRingBurst();
      timer = window.setInterval(playRingBurst, 4000);
    } catch {
      ctx = null;
    }

    return () => {
      stopped = true;
      if (timer !== null) window.clearInterval(timer);
      if (ctx) void ctx.close().catch(() => {});
    };
  }, [call.id]);

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 210, background: 'rgba(12,12,14,0.96)', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'space-between', padding: '72px 24px 56px' }}>
      <div style={{ textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
        <CallVisualAvatar call={call} currentUserId={currentUserId} size={92} />
        <div style={{ fontSize: 24, fontWeight: 800, color: '#fff', marginTop: 14 }}>{headerTitle}</div>
        <div style={{ fontSize: 14, color: '#9CA3AF', marginTop: 4 }}>
          Incoming {visualKind === 'group' ? 'group ' : visualKind === 'multi' ? 'multi-user ' : ''}{call.call_type} call on Kruz
        </div>
      </div>
      <div style={{ display: 'flex', gap: 56 }}>
        <button type="button" onClick={onDecline} style={{ width: 64, height: 64, borderRadius: '50%', background: '#FF453A', color: '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }} aria-label="Decline">
          <X size={26} weight="bold" />
        </button>
        <button type="button" onClick={onAccept} style={{ width: 64, height: 64, borderRadius: '50%', background: '#22C55E', color: '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }} aria-label="Accept">
          {call.call_type === 'video' ? <VideoCamera size={26} weight="fill" /> : <SpeakerHigh size={26} weight="fill" />}
        </button>
      </div>
    </div>
  );
}
