import { useEffect, useRef, useState } from 'react';
import {
  ArrowCounterClockwise,
  Clock,
  FloppyDisk,
  Globe,
  Image as ImageIcon,
  LockSimple,
  MagnifyingGlass,
  Prohibit,
  PushPin,
  ShieldCheck,
  SpeakerSlash,
  Trash,
  Users,
} from '@phosphor-icons/react';
import { adminFetch } from '../adminApi';
import { KruzSelect } from './KruzDropdown';

interface SquareSettings {
  id: string;
  title: string;
  description: string;
  avatar_url?: string | null;
  slow_mode_seconds: number;
  is_read_only: boolean;
  members_count: number;
  moderators_count: number;
  banned_count: number;
  updated_at?: string;
}

interface SquareMessage {
  id: string;
  sender_id: string;
  sender_handle: string;
  sender_name: string;
  sender_avatar_url?: string | null;
  sender_role: string;
  body: string;
  media_url?: string | null;
  media_type?: string | null;
  is_voice_note?: boolean;
  created_at: string;
  is_pinned: boolean;
}

interface SquareMember {
  user_id: string;
  handle: string;
  display_name: string;
  avatar_url?: string | null;
  account_tier: string;
  role: string;
  muted_until?: string | null;
  joined_at: string;
}

interface SquareBan {
  user_id: string;
  handle: string;
  display_name: string;
  avatar_url?: string | null;
  reason: string;
  banned_at: string;
  banned_by_handle: string;
}

const SLOW_MODE_OPTIONS = [0, 10, 15, 30, 60, 120, 300];
const formatSlowMode = (sec: number) =>
  sec <= 0 ? 'Off' : sec >= 60 && sec % 60 === 0 ? `${sec / 60}m` : `${sec}s`;
const TIMEOUT_OPTIONS = [
  { value: '10', label: '10m' },
  { value: '60', label: '1h' },
  { value: '1440', label: '24h' },
  { value: '10080', label: '7d' },
];

function formatTime(iso?: string | null): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  return d.toLocaleString([], { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' });
}

function isFutureIso(iso?: string | null): boolean {
  if (!iso) return false;
  const d = new Date(iso);
  return !Number.isNaN(d.getTime()) && d.getTime() > Date.now();
}

export function SquareView({ onToast }: { onToast: (msg: string) => void }) {
  const [subTab, setSubTab] = useState<'messages' | 'members' | 'bans'>('messages');
  const [square, setSquare] = useState<SquareSettings | null>(null);
  const [messages, setMessages] = useState<SquareMessage[]>([]);
  const [members, setMembers] = useState<SquareMember[]>([]);
  const [bans, setBans] = useState<SquareBan[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [memberQuery, setMemberQuery] = useState('');
  const [busyKey, setBusyKey] = useState<string | null>(null);
  const [timeoutMins, setTimeoutMins] = useState('60');

  const [title, setTitle] = useState('The Square');
  const [description, setDescription] = useState('');
  const [avatarUrl, setAvatarUrl] = useState('');
  const [slowMode, setSlowMode] = useState(0);
  const [readOnly, setReadOnly] = useState(false);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const loadSquare = async (q = memberQuery) => {
    setLoading(true);
    const res = await adminFetch(`/v1/admin/square?msg_limit=80&member_limit=100&q=${encodeURIComponent(q.trim())}`);
    setLoading(false);
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    const d = res.data;
    if (d?.square) {
      setSquare(d.square);
      setTitle(d.square.title || 'The Square');
      setDescription(d.square.description || '');
      setAvatarUrl(d.square.avatar_url || '');
      setSlowMode(Number(d.square.slow_mode_seconds || 0));
      setReadOnly(Boolean(d.square.is_read_only));
    }
    setMessages(Array.isArray(d?.messages) ? d.messages : []);
    setMembers(Array.isArray(d?.members) ? d.members : []);
    setBans(Array.isArray(d?.bans) ? d.bans : []);
  };

  useEffect(() => {
    void loadSquare('');
  }, []);

  const handleSaveSettings = async () => {
    setSaving(true);
    const res = await adminFetch('/v1/admin/square', {
      method: 'PATCH',
      body: JSON.stringify({
        title: title.trim() || 'The Square',
        description: description.trim(),
        avatar_url: avatarUrl.trim(),
        slow_mode_seconds: slowMode,
        is_read_only: readOnly,
      }),
    });
    setSaving(false);
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    onToast('The Square settings saved');
    void loadSquare();
  };

  const handleAvatarUpload = async (file: File) => {
    if (!file.type.startsWith('image/')) {
      onToast('Please choose an image file.');
      return;
    }
    const reader = new FileReader();
    reader.onload = async () => {
      const dataUrl = typeof reader.result === 'string' ? reader.result : '';
      if (!dataUrl) return;
      setBusyKey('avatar');
      const res = await adminFetch('/v1/admin/blog/upload-image', {
        method: 'POST',
        body: JSON.stringify({ dataUrl, filename: file.name, contentType: file.type }),
      });
      setBusyKey(null);
      if (!res.ok || !res.data?.url) {
        onToast(res.ok ? 'Upload failed' : res.error);
        return;
      }
      setAvatarUrl(String(res.data.url));
      onToast('Image uploaded. Click Save settings to apply.');
    };
    reader.readAsDataURL(file);
  };

  const handleMemberAction = async (
    userId: string,
    handle: string,
    action: 'promote_mod' | 'demote_mod' | 'mute' | 'unmute' | 'ban' | 'unban',
    durationMinutes?: number,
  ) => {
    let reason = '';
    if (action === 'ban') {
      const input = window.prompt(`Reason for removing and banning @${handle} from The Square:`, 'Violation of room guidelines');
      if (input === null) return;
      reason = input.trim();
    }
    setBusyKey(`${action}:${userId}`);
    const res = await adminFetch('/v1/admin/square/member', {
      method: 'POST',
      body: JSON.stringify({ user_id: userId, action, duration_minutes: durationMinutes, reason }),
    });
    setBusyKey(null);
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    const labelMap: Record<string, string> = {
      promote_mod: `@${handle} promoted to Moderator`,
      demote_mod: `@${handle} moved back to Member`,
      mute: `@${handle} timed out`,
      unmute: `@${handle} timeout cleared`,
      ban: `@${handle} removed & banned from The Square`,
      unban: `@${handle} unbanned and rejoined`,
    };
    onToast(labelMap[action] || 'Updated');
    void loadSquare();
  };

  const handleTogglePin = async (msg: SquareMessage) => {
    setBusyKey(`pin:${msg.id}`);
    const res = await adminFetch('/v1/admin/square/pin', {
      method: 'POST',
      body: JSON.stringify({ message_id: msg.id, pin: !msg.is_pinned }),
    });
    setBusyKey(null);
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    onToast(msg.is_pinned ? 'Message unpinned' : 'Message pinned in The Square');
    void loadSquare();
  };

  const handleDeleteMsg = async (msgId: string) => {
    if (!window.confirm('Delete this message from The Square for everyone?')) return;
    setBusyKey(`del:${msgId}`);
    const res = await adminFetch(`/v1/admin/square/message?id=${encodeURIComponent(msgId)}`, {
      method: 'DELETE',
    });
    setBusyKey(null);
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    onToast('Message deleted');
    void loadSquare();
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
      {/* Live Stats Row */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 12 }}>
        {[
          { label: 'Members', value: square?.members_count ?? 0, icon: Users },
          { label: 'Moderators', value: square?.moderators_count ?? 0, icon: ShieldCheck },
          { label: 'Banned', value: square?.banned_count ?? 0, icon: Prohibit },
          { label: 'Slow Mode', value: formatSlowMode(slowMode), icon: Clock },
          { label: 'Room Status', value: readOnly ? 'Read-only' : 'Open', icon: readOnly ? LockSimple : Globe },
        ].map((stat) => {
          const Icon = stat.icon;
          return (
            <div key={stat.label} className="card" style={{ padding: '14px 16px', display: 'flex', alignItems: 'center', gap: 12 }}>
              <div style={{ width: 36, height: 36, borderRadius: 10, background: 'var(--bg-subtle)', display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--brand)' }}>
                <Icon size={18} weight="bold" />
              </div>
              <div>
                <div style={{ fontSize: 11.5, color: 'var(--ink-muted)', fontWeight: 600 }}>{stat.label}</div>
                <div style={{ fontSize: 18, fontWeight: 800, color: 'var(--ink-primary)' }}>{stat.value}</div>
              </div>
            </div>
          );
        })}
      </div>

      {/* Room Settings Card */}
      <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 10 }}>
          <div>
            <h2 style={{ fontSize: 16, fontWeight: 800, margin: 0 }}>Room Settings</h2>
            <p style={{ fontSize: 12.5, color: 'var(--ink-muted)', margin: '2px 0 0' }}>
              Pinned at the top of every eligible user's Chat hub. All non-banned accounts auto-join.
            </p>
          </div>
          <button type="button" className="btn btn-primary btn-sm" onClick={() => void handleSaveSettings()} disabled={saving}>
            <FloppyDisk size={14} weight="bold" /> {saving ? 'Saving...' : 'Save settings'}
          </button>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(240px, 1fr))', gap: 14 }}>
          <div className="field">
            <label>Room Name</label>
            <input className="input" maxLength={40} value={title} onChange={(e) => setTitle(e.target.value)} placeholder="The Square" />
          </div>

          <div className="field">
            <label>Profile Picture URL</label>
            <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
              <div style={{ width: 36, height: 36, borderRadius: 10, overflow: 'hidden', background: '#FF4F04', display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                {avatarUrl ? (
                  <img src={avatarUrl} alt="Square avatar" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                ) : (
                  <Globe size={18} color="#fff" weight="bold" />
                )}
              </div>
              <input className="input" value={avatarUrl} onChange={(e) => setAvatarUrl(e.target.value)} placeholder="https://..." style={{ flex: 1 }} />
              <button
                type="button"
                className="btn btn-ghost btn-sm"
                onClick={() => fileInputRef.current?.click()}
                disabled={busyKey === 'avatar'}
              >
                <ImageIcon size={14} /> {busyKey === 'avatar' ? '...' : 'Upload'}
              </button>
              <input
                ref={fileInputRef}
                type="file"
                accept="image/*"
                style={{ display: 'none' }}
                onChange={(e) => {
                  const f = e.target.files?.[0];
                  if (f) void handleAvatarUpload(f);
                  e.target.value = '';
                }}
              />
            </div>
          </div>
        </div>

        <div className="field">
          <label>Description</label>
          <textarea
            className="input"
            rows={2}
            maxLength={240}
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            placeholder="Global public chat description..."
            style={{ resize: 'vertical' }}
          />
        </div>

        <div style={{ display: 'flex', flexWrap: 'wrap', gap: 20, alignItems: 'center', justifyContent: 'space-between', paddingTop: 4 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
            <span style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--ink-secondary)' }}>Slow mode:</span>
            {SLOW_MODE_OPTIONS.map((sec) => (
              <button
                key={sec}
                type="button"
                className={`btn btn-sm ${slowMode === sec ? 'btn-solid' : 'btn-ghost'}`}
                onClick={() => setSlowMode(sec)}
              >
                {formatSlowMode(sec)}
              </button>
            ))}
          </div>

          <label style={{ display: 'inline-flex', alignItems: 'center', gap: 8, fontSize: 13, fontWeight: 700, cursor: 'pointer' }}>
            <input type="checkbox" checked={readOnly} onChange={(e) => setReadOnly(e.target.checked)} />
            Read-only lock (only admins &amp; mods can send)
          </label>
        </div>
      </div>

      {/* Sub-tabs */}
      <div className="card">
        <div className="toolbar" style={{ marginBottom: 14, justifyContent: 'space-between', flexWrap: 'wrap', gap: 10 }}>
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            <button type="button" className={`btn btn-sm ${subTab === 'messages' ? 'btn-solid' : 'btn-ghost'}`} onClick={() => setSubTab('messages')}>
              Recent Messages ({messages.length})
            </button>
            <button type="button" className={`btn btn-sm ${subTab === 'members' ? 'btn-solid' : 'btn-ghost'}`} onClick={() => setSubTab('members')}>
              Members &amp; Mods ({square?.members_count ?? members.length})
            </button>
            <button type="button" className={`btn btn-sm ${subTab === 'bans' ? 'btn-solid' : 'btn-ghost'}`} onClick={() => setSubTab('bans')}>
              Banned ({bans.length})
            </button>
          </div>
          {subTab === 'members' && (
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Timeout duration:</span>
              <KruzSelect value={timeoutMins} onChange={setTimeoutMins} options={TIMEOUT_OPTIONS} />
              <div style={{ position: 'relative' }}>
                <MagnifyingGlass size={14} style={{ position: 'absolute', left: 10, top: '50%', transform: 'translateY(-50%)', color: 'var(--ink-muted)' }} />
                <input
                  className="input"
                  value={memberQuery}
                  onChange={(e) => setMemberQuery(e.target.value)}
                  onKeyDown={(e) => { if (e.key === 'Enter') void loadSquare(memberQuery); }}
                  placeholder="Search @handle..."
                  style={{ paddingLeft: 30, width: 190 }}
                />
              </div>
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => void loadSquare(memberQuery)}>Search</button>
            </div>
          )}
        </div>

        {loading ? (
          <div style={{ padding: 28, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 13 }}>Loading The Square...</div>
        ) : subTab === 'messages' ? (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Sender</th>
                  <th>Message</th>
                  <th>Sent</th>
                  <th>Status</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {messages.length === 0 ? (
                  <tr><td colSpan={5} style={{ textAlign: 'center', padding: 28, color: 'var(--ink-muted)' }}>No messages in The Square yet.</td></tr>
                ) : messages.map((m) => (
                  <tr key={m.id}>
                    <td>
                      <strong>{m.sender_name}</strong>
                      <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>@{m.sender_handle} · {m.sender_role}</div>
                    </td>
                    <td style={{ maxWidth: 360 }}>
                      <div style={{ wordBreak: 'break-word' }}>{m.body || (m.media_type ? `[${m.media_type}]` : '')}</div>
                    </td>
                    <td style={{ whiteSpace: 'nowrap', fontSize: 12, color: 'var(--ink-muted)' }}>{formatTime(m.created_at)}</td>
                    <td>{m.is_pinned ? <span className="pill pill-orange">Pinned</span> : <span className="pill pill-muted">Normal</span>}</td>
                    <td>
                      <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                        <button type="button" className="btn btn-ghost btn-sm" disabled={busyKey === `pin:${m.id}`} onClick={() => void handleTogglePin(m)}>
                          <PushPin size={13} weight={m.is_pinned ? 'fill' : 'regular'} /> {m.is_pinned ? 'Unpin' : 'Pin'}
                        </button>
                        <button type="button" className="btn btn-ghost btn-sm" style={{ color: 'var(--crimson)' }} disabled={busyKey === `del:${m.id}`} onClick={() => void handleDeleteMsg(m.id)}>
                          <Trash size={13} /> Delete
                        </button>
                        {m.sender_role !== 'admin' && m.sender_role !== 'owner' && (
                          <>
                            <button type="button" className="btn btn-ghost btn-sm" onClick={() => void handleMemberAction(m.sender_id, m.sender_handle, 'mute', 60)}>
                              <SpeakerSlash size={13} /> 1h
                            </button>
                            <button type="button" className="btn btn-ghost btn-sm" style={{ color: 'var(--crimson)' }} onClick={() => void handleMemberAction(m.sender_id, m.sender_handle, 'ban')}>
                              <Prohibit size={13} /> Ban
                            </button>
                          </>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : subTab === 'members' ? (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Member</th>
                  <th>Role</th>
                  <th>Timeout</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {members.length === 0 ? (
                  <tr><td colSpan={4} style={{ textAlign: 'center', padding: 28, color: 'var(--ink-muted)' }}>No matching members found.</td></tr>
                ) : members.map((mb) => {
                  const isAdminRole = mb.role === 'admin' || mb.role === 'owner';
                  const muted = isFutureIso(mb.muted_until);
                  return (
                    <tr key={mb.user_id}>
                      <td>
                        <strong>{mb.display_name}</strong>
                        <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>@{mb.handle}</div>
                      </td>
                      <td>
                        <span className={isAdminRole ? 'pill pill-orange' : mb.role === 'mod' ? 'pill pill-gov' : 'pill pill-muted'}>
                          {mb.role}
                        </span>
                      </td>
                      <td>
                        {muted ? <span className="pill pill-red">Until {formatTime(mb.muted_until)}</span> : <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>None</span>}
                      </td>
                      <td>
                        {isAdminRole ? (
                          <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Protected admin</span>
                        ) : (
                          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                            <button
                              type="button"
                              className="btn btn-ghost btn-sm"
                              onClick={() => void handleMemberAction(mb.user_id, mb.handle, mb.role === 'mod' ? 'demote_mod' : 'promote_mod')}
                            >
                              <ShieldCheck size={13} /> {mb.role === 'mod' ? 'Demote' : 'Make Mod'}
                            </button>
                            {muted ? (
                              <button type="button" className="btn btn-ghost btn-sm" onClick={() => void handleMemberAction(mb.user_id, mb.handle, 'unmute')}>
                                Clear timeout
                              </button>
                            ) : (
                              <button type="button" className="btn btn-ghost btn-sm" onClick={() => void handleMemberAction(mb.user_id, mb.handle, 'mute', Number(timeoutMins) || 60)}>
                                <SpeakerSlash size={13} /> Timeout
                              </button>
                            )}
                            <button type="button" className="btn btn-ghost btn-sm" style={{ color: 'var(--crimson)' }} onClick={() => void handleMemberAction(mb.user_id, mb.handle, 'ban')}>
                              <Prohibit size={13} /> Remove &amp; Ban
                            </button>
                          </div>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>User</th>
                  <th>Reason</th>
                  <th>Banned By</th>
                  <th>Date</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {bans.length === 0 ? (
                  <tr><td colSpan={5} style={{ textAlign: 'center', padding: 28, color: 'var(--ink-muted)' }}>No users are banned from The Square.</td></tr>
                ) : bans.map((b) => (
                  <tr key={b.user_id}>
                    <td>
                      <strong>{b.display_name}</strong>
                      <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>@{b.handle}</div>
                    </td>
                    <td>{b.reason || 'No reason provided'}</td>
                    <td>{b.banned_by_handle ? `@${b.banned_by_handle}` : 'Admin'}</td>
                    <td style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap' }}>{formatTime(b.banned_at)}</td>
                    <td>
                      <button type="button" className="btn btn-ghost btn-sm" onClick={() => void handleMemberAction(b.user_id, b.handle, 'unban')}>
                        <ArrowCounterClockwise size={13} /> Unban
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
