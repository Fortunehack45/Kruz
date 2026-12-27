import { useState } from 'react';
import {
  Broadcast,
  CaretDown,
  HandPalm,
  MicrophoneSlash,
  PaperPlaneRight,
  Waveform,
  X,
} from '@phosphor-icons/react';
import type { AudioSpace } from '../types';
import { Avatar } from './Avatar';

interface SpaceMiniPlayerProps {
  space: AudioSpace;
  initialExpanded?: boolean;
  isHost?: boolean;
  onLeave: () => void;
  onEndSpace?: () => void;
  onToast: (msg: string) => void;
}

const QUICK_REACTS = ['🔥', '😂', '👏', '💯', '❤️'];

/** Full-Screen Live Audio Space Room with sleek docked mini-player when minimized. */
export function SpaceMiniPlayer({
  space,
  initialExpanded = true,
  isHost = false,
  onLeave,
  onEndSpace,
  onToast,
}: SpaceMiniPlayerProps) {
  const [expanded, setExpanded] = useState(initialExpanded);
  const [handRaised, setHandRaised] = useState(false);
  const [draft, setDraft] = useState('');
  const [messages, setMessages] = useState<{ id: string; name: string; text: string }[]>([]);
  const [confirmEnd, setConfirmEnd] = useState(false);

  const sendMsg = () => {
    if (!draft.trim()) return;
    setMessages((prev) => [...prev, { id: `sm-${Date.now()}`, name: 'You', text: draft.trim() }]);
    setDraft('');
  };

  if (expanded) {
    return (
      <div className="space-room-page">
        <header className="space-room-header">
          <button className="top-circle-btn" onClick={() => setExpanded(false)} aria-label="Minimize space">
            <CaretDown size={18} weight="bold" />
          </button>

          <span className="space-live-pill">
            <span className="live-dot" />
            LIVE · {space.listeners} listening
          </span>

          <button className="space-leave-pill" onClick={() => (isHost ? setConfirmEnd(true) : onLeave())}>
            {isHost ? 'End' : 'Leave'}
          </button>
        </header>

        {confirmEnd && (
          <div style={{ margin: '6px 16px 0', padding: '10px 14px', borderRadius: 14, background: 'var(--bg-subtle)', border: '1px solid rgba(239,68,68,0.45)', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
            <span style={{ fontSize: 13, fontWeight: 600, color: 'var(--ink-primary)' }}>End this Space for everyone?</span>
            <div style={{ display: 'flex', gap: 8 }}>
              <button type="button" onClick={() => setConfirmEnd(false)} style={{ fontSize: 12.5, fontWeight: 600, color: 'var(--ink-secondary)' }}>Cancel</button>
              <button type="button" onClick={() => { setConfirmEnd(false); (onEndSpace || onLeave)(); }} style={{ fontSize: 12.5, fontWeight: 700, color: '#FFFFFF', background: 'var(--crimson, #EF4444)', borderRadius: 99, padding: '4px 12px' }}>End</button>
            </div>
          </div>
        )}

        <div className="full-page-scroll" style={{ padding: '12px 16px 20px', display: 'flex', flexDirection: 'column', gap: 18 }}>
          <div>
            <span className="r-chip" style={{ height: 26, fontSize: 11.5, marginBottom: 8, display: 'inline-flex', alignItems: 'center' }}>
              {space.campus} · {space.topic}
            </span>
            <h1 style={{ margin: '4px 0 0', fontSize: 22, fontWeight: 800, letterSpacing: '-0.025em', lineHeight: 1.25 }}>
              {space.title}
            </h1>
          </div>

          <div>
            <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: '0.04em', marginBottom: 10 }}>
              Stage · {space.speakers.length} speakers
            </div>
            <div className="space-speakers-grid">
              {space.speakers.map((s) => (
                <div key={s.name} className="space-speaker-tile">
                  <div className={`space-avatar-ring ${s.speaking ? 'speaking' : ''}`}>
                    <Avatar initials={s.initials} color={s.color} src={s.avatarUrl} shape={s.isSquare ? 'square' : 'circle'} size={60} />
                    <span className={`space-mic-badge ${s.speaking ? 'speaking' : ''}`}>
                      {s.speaking ? <Waveform size={11} weight="bold" /> : <MicrophoneSlash size={11} weight="bold" />}
                    </span>
                  </div>
                  <strong style={{ fontSize: 13, color: 'var(--ink-primary)' }}>{s.name}</strong>
                  <span style={{ fontSize: 11, color: s.speaking ? 'var(--brand)' : 'var(--ink-muted)', fontWeight: s.speaking ? 600 : 400 }}>
                    {s.speaking ? 'Speaking' : s.role}
                  </span>
                </div>
              ))}
            </div>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '10px 14px', borderRadius: 16, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}>
            <div style={{ display: 'inline-flex' }}>
              {space.speakers.slice(0, 3).map((s, idx) => (
                <span key={s.name} style={{ marginLeft: idx === 0 ? 0 : -8, border: '2px solid var(--bg-subtle)', borderRadius: '50%' }}>
                  <Avatar initials={s.initials} color={s.color} src={s.avatarUrl} size={24} />
                </span>
              ))}
            </div>
            <span style={{ fontSize: 12.5, color: 'var(--ink-secondary)' }}>
              <strong>{Math.max(1, space.listeners - space.speakers.length)}</strong> others listening · Data Saver audio
            </span>
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: '0.04em' }}>
              Live chat
            </div>
            {messages.map((m) => (
              <div key={m.id} className="space-chat-msg">
                <strong style={{ color: m.name === 'You' ? 'var(--brand)' : 'var(--ink-primary)', marginRight: 6 }}>{m.name}</strong>
                <span style={{ color: 'var(--ink-secondary)' }}>{m.text}</span>
              </div>
            ))}
          </div>

          <div style={{ display: 'flex', justifyContent: 'space-between', padding: '4px 6px' }}>
            {QUICK_REACTS.map((em) => (
              <button
                key={em}
                className="top-circle-btn"
                style={{ width: 42, height: 42, fontSize: 19 }}
                onClick={() => onToast(`Sent ${em}`)}
              >
                {em}
              </button>
            ))}
          </div>
        </div>

        <div className="space-room-dock">
          <button
            className="r-chip"
            style={{
              height: 40,
              padding: '0 13px',
              display: 'inline-flex',
              alignItems: 'center',
              gap: 6,
              background: handRaised ? 'var(--btn-solid-bg)' : 'var(--bg-card)',
              color: handRaised ? 'var(--btn-solid-ink)' : 'var(--ink-primary)',
              flexShrink: 0,
            }}
            onClick={() => {
              setHandRaised((v) => !v);
              onToast(!handRaised ? 'Hand raised — host notified' : 'Hand lowered');
            }}
          >
            <HandPalm size={17} weight={handRaised ? 'fill' : 'regular'} />
            <span>{handRaised ? 'Raised' : 'Raise'}</span>
          </button>
          <input
            className="input-field"
            style={{ borderRadius: 99, height: 40, padding: '0 14px' }}
            placeholder="Say something..."
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && sendMsg()}
          />
          <button
            className="top-circle-btn"
            style={{ width: 40, height: 40, background: draft.trim() ? 'var(--brand)' : 'var(--bg-card)', color: draft.trim() ? '#FFFFFF' : 'var(--ink-muted)' }}
            onClick={sendMsg}
            aria-label="Send message"
          >
            <PaperPlaneRight size={17} weight="fill" />
          </button>
        </div>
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
            LIVE · {space.listeners} listening · Tap to open
          </div>
        </div>
      </button>
      <button className="icon-btn" style={{ width: 30, height: 30 }} onClick={onLeave} aria-label="Leave space">
        <X size={16} weight="bold" />
      </button>
    </div>
  );
}
