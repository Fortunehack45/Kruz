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
  VideoCamera,
  VideoCameraSlash,
  X,
} from '@phosphor-icons/react';
import { Avatar } from './Avatar';
import { KruzRtcSession, type KruzRtcState } from '../services/kruzRtcEngine';

export interface MutualFriendWeb {
  id: string;
  display_name: string;
  handle: string;
  avatar_url?: string | null;
  campus?: string;
}

export interface CallParticipantWeb {
  user_id: string;
  role: string;
  status: string;
  display_name: string;
  handle: string;
  avatar_url?: string | null;
}

export interface CallRecordWeb {
  id: string;
  host_id: string;
  call_type: 'voice' | 'video';
  mode: 'direct' | 'group' | 'scheduled';
  title: string;
  status: 'ringing' | 'active' | 'scheduled' | 'ended' | 'missed';
  invite_code: string;
  scheduled_for?: string | null;
  my_status: string;
  my_role: string;
  participants: CallParticipantWeb[];
}

export function CallsHubPage({
  currentUserId,
  calls,
  friends,
  onStartCall,
  onJoinByCode,
  onRejoinCall,
  onBack,
}: {
  currentUserId: string | null;
  calls: CallRecordWeb[];
  friends: MutualFriendWeb[];
  onStartCall: (callType: 'voice' | 'video', title: string, friendIds: string[], scheduledForIso: string | null) => void;
  onJoinByCode: (code: string) => void;
  onRejoinCall: (call: CallRecordWeb) => void;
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

      <div style={{ flex: 1, overflowY: 'auto', padding: '4px 16px 32px', display: 'flex', flexDirection: 'column', gap: 12 }}>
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
            const missed = call.my_status === 'missed' || call.status === 'missed';
            const others = call.participants.filter((p) => p.user_id !== currentUserId);
            const label = others.map((p) => p.display_name).join(', ') || call.title;
            return (
              <div
                key={call.id}
                onClick={() => onRejoinCall(call)}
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
                <Avatar
                  initials={label.slice(0, 2).toUpperCase()}
                  color="#2E323B"
                  src={others[0]?.avatar_url || undefined}
                  size={44}
                />
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ fontWeight: 700, fontSize: 14.5, color: missed ? 'var(--crimson)' : 'var(--ink-primary)', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                    {label}
                  </div>
                  <div style={{ fontSize: 12, color: missed ? 'var(--crimson)' : 'var(--ink-muted)' }}>
                    {call.call_type === 'video' ? 'Video' : 'Voice'}
                    {call.mode === 'group' ? ` · Group (${call.participants.length})` : ''}
                    {missed ? ' · Missed' : call.status === 'scheduled' ? ` · Scheduled · Code ${call.invite_code}` : call.status === 'active' ? ' · Live' : ''}
                  </div>
                </div>
                <span className="top-circle-btn" style={{ color: 'var(--brand)' }}>
                  {call.call_type === 'video' ? <VideoCamera size={17} weight="fill" /> : <Phone size={17} weight="bold" />}
                </span>
              </div>
            );
          })
        )}
      </div>

      {showNew && (
        <div className="sheet-backdrop" style={{ zIndex: 130, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }} onClick={() => setShowNew(false)}>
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
        <div className="sheet-backdrop" style={{ zIndex: 130, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }} onClick={() => setShowJoinCode(false)}>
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
  friends,
  onInviteFriend,
  onEnd,
}: {
  call: CallRecordWeb;
  friends: MutualFriendWeb[];
  onInviteFriend: (friendId: string) => void;
  onEnd: () => void;
}) {
  const [muted, setMuted] = useState(false);
  const [camOn, setCamOn] = useState(call.call_type === 'video');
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
      displayName: call.title || 'Caller',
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

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 200, background: '#0C0C0E', display: 'flex', flexDirection: 'column', justifyContent: 'space-between', padding: '24px 20px calc(24px + var(--safe-bottom))' }}>
      <div style={{ textAlign: 'center' }}>
        <div style={{ fontSize: 19, fontWeight: 800, color: '#fff' }}>{call.title}</div>
        <div style={{ fontSize: 13, color: rtcState.connected ? '#22C55E' : '#9CA3AF', marginTop: 4 }}>
          {call.call_type === 'video' ? 'Video' : 'Voice'} · {timer} · {rtcState.statusText} · Code {call.invite_code}
        </div>
      </div>

      <div style={{ flex: 1, display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: 14, alignContent: 'center', maxWidth: 820, width: '100%', margin: '0 auto', padding: '20px 0' }}>
        <div style={{ borderRadius: 22, background: '#151519', overflow: 'hidden', position: 'relative', minHeight: 220, display: 'flex', alignItems: 'center', justifyContent: 'center', border: rtcState.speakingIds.length > 0 && !muted ? '2px solid #FF5A36' : '2px solid transparent' }}>
          {camOn && rtcState.localStream ? (
            <video ref={localVideoRef} autoPlay playsInline muted style={{ width: '100%', height: '100%', objectFit: 'cover', background: '#000', transform: 'scaleX(-1)' }} />
          ) : (
            <div style={{ textAlign: 'center', color: '#fff' }}>
              <Avatar initials="ME" color="#2E323B" size={64} />
              <div style={{ marginTop: 10, fontWeight: 700, fontSize: 14 }}>You</div>
              <div style={{ fontSize: 11.5, color: muted ? '#9CA3AF' : '#22C55E', marginTop: 2 }}>{muted ? 'Muted' : 'Mic live'}</div>
            </div>
          )}
        </div>
        {call.participants.filter((p) => p.status !== 'left').slice(0, 5).map((pt) => {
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
                  autoPlay
                  playsInline
                  muted
                  ref={(el) => {
                    if (el && el.srcObject !== remoteStream) {
                      el.srcObject = remoteStream;
                      void el.play().catch(() => {});
                    }
                  }}
                  style={{ width: '100%', height: '100%', objectFit: 'cover', background: '#000' }}
                />
              ) : (
                <>
                  <Avatar initials={pt.display_name.slice(0, 2).toUpperCase()} color="#2E323B" src={pt.avatar_url || undefined} size={64} />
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

      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 16, background: '#17171C', borderRadius: 32, padding: '14px 22px', width: 'fit-content', margin: '0 auto' }}>
        <button type="button" onClick={() => setMuted((v) => !v)} style={{ width: 48, height: 48, borderRadius: '50%', background: muted ? '#fff' : '#26262E', color: muted ? '#000' : '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
          {muted ? <MicrophoneSlash size={21} weight="bold" /> : <Microphone size={21} weight="bold" />}
        </button>
        <button type="button" onClick={() => setCamOn((v) => !v)} style={{ width: 48, height: 48, borderRadius: '50%', background: camOn ? '#fff' : '#26262E', color: camOn ? '#000' : '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
          {camOn ? <VideoCamera size={21} weight="fill" /> : <VideoCameraSlash size={21} weight="bold" />}
        </button>
        <button type="button" onClick={() => setShowInvite(true)} style={{ width: 48, height: 48, borderRadius: '50%', background: '#26262E', color: '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }} aria-label="Add friend">
          <Plus size={21} weight="bold" />
        </button>
        <button type="button" onClick={onEnd} style={{ width: 52, height: 52, borderRadius: '50%', background: '#FF453A', color: '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }} aria-label="End call">
          <PhoneDisconnect size={22} weight="fill" />
        </button>
      </div>

      {showInvite && (
        <div className="sheet-backdrop" style={{ zIndex: 210, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }} onClick={() => setShowInvite(false)}>
          <div style={{ width: '100%', maxWidth: 380, borderRadius: 22, background: '#151519', padding: 20, display: 'flex', flexDirection: 'column', gap: 10 }} onClick={(e) => e.stopPropagation()}>
            <strong style={{ color: '#fff', fontSize: 17 }}>Add friends to call</strong>
            <div style={{ fontSize: 12.5, color: '#FF5A36', fontWeight: 700 }}>Call code: {call.invite_code}</div>
            {friends.length === 0 ? (
              <div style={{ fontSize: 13, color: '#9CA3AF' }}>Only mutual followers (friends) can be invited directly.</div>
            ) : (
              friends.map((fr) => (
                <div key={fr.id} style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '9px 12px', borderRadius: 12, background: '#1F1F26' }}>
                  <span style={{ color: '#fff', fontSize: 13.5, fontWeight: 600 }}>{fr.display_name} (@{fr.handle})</span>
                  <button type="button" onClick={() => { onInviteFriend(fr.id); setShowInvite(false); }} style={{ padding: '5px 12px', borderRadius: 99, background: '#FF5A36', color: '#fff', fontSize: 12, fontWeight: 700 }}>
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
  onAccept,
  onDecline,
}: {
  call: CallRecordWeb;
  onAccept: () => void;
  onDecline: () => void;
}) {
  const host = call.participants.find((p) => p.role === 'host') || call.participants[0];
  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 210, background: 'rgba(12,12,14,0.96)', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'space-between', padding: '72px 24px 56px' }}>
      <div style={{ textAlign: 'center' }}>
        <Avatar initials={(host?.display_name || call.title).slice(0, 2).toUpperCase()} color="#2E323B" src={host?.avatar_url || undefined} size={92} />
        <div style={{ fontSize: 24, fontWeight: 800, color: '#fff', marginTop: 14 }}>{host?.display_name || call.title}</div>
        <div style={{ fontSize: 14, color: '#9CA3AF', marginTop: 4 }}>Incoming {call.call_type} call on Kruz</div>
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
