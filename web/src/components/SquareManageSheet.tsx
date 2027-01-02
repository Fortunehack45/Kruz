import { useEffect, useRef, useState } from 'react';
import {
  ArrowCounterClockwise,
  FloppyDisk,
  Globe,
  Image as ImageIcon,
  MagnifyingGlass,
  Prohibit,
  ShieldCheck,
  SpeakerSlash,
  X,
} from '@phosphor-icons/react';
import {
  getTheSquareOverview,
  manageSquareMember,
  updateTheSquareSettings,
  uploadKruzMedia,
} from '../services/kruzApi';
import { Avatar } from './Avatar';

interface SquareManageSheetProps {
  authUserId?: string | null;
  onClose: () => void;
  onUpdated?: () => void;
  onToast?: (msg: string) => void;
}

const SLOW_MODES = [0, 10, 15, 30, 60, 120, 300];
const formatSlowMode = (sec: number) =>
  sec <= 0 ? 'Off' : sec >= 60 && sec % 60 === 0 ? `${sec / 60}m` : `${sec}s`;

function isFutureIso(iso?: string | null): boolean {
  if (!iso) return false;
  const d = new Date(iso);
  return !Number.isNaN(d.getTime()) && d.getTime() > Date.now();
}

export function SquareManageSheet({ authUserId, onClose, onUpdated, onToast }: SquareManageSheetProps) {
  const [tab, setTab] = useState<'settings' | 'members' | 'bans'>('settings');
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [canAdmin, setCanAdmin] = useState(false);
  const [title, setTitle] = useState('The Square');
  const [description, setDescription] = useState('');
  const [avatarUrl, setAvatarUrl] = useState('');
  const [slowMode, setSlowMode] = useState(0);
  const [readOnly, setReadOnly] = useState(false);
  const [members, setMembers] = useState<any[]>([]);
  const [bans, setBans] = useState<any[]>([]);
  const [memberQuery, setMemberQuery] = useState('');
  const [timeoutMins, setTimeoutMins] = useState(60);
  const [uploadingAvatar, setUploadingAvatar] = useState(false);
  const fileRef = useRef<HTMLInputElement | null>(null);

  const load = async (q = memberQuery) => {
    setLoading(true);
    const res = await getTheSquareOverview({ msgLimit: 20, memberQuery: q, memberLimit: 100 });
    setLoading(false);
    if (!res.ok) {
      onToast?.(res.error || 'Could not load Square settings');
      return;
    }
    setCanAdmin(Boolean(res.can_admin));
    if (res.square) {
      setTitle(res.square.title || 'The Square');
      setDescription(res.square.description || '');
      setAvatarUrl(res.square.avatar_url || '');
      setSlowMode(Number(res.square.slow_mode_seconds || 0));
      setReadOnly(Boolean(res.square.is_read_only));
    }
    setMembers(Array.isArray(res.members) ? res.members : []);
    setBans(Array.isArray(res.bans) ? res.bans : []);
    if (!res.can_admin && tab === 'settings') setTab('members');
  };

  useEffect(() => {
    void load('');
  }, []);

  const handleSave = async () => {
    setSaving(true);
    const res = await updateTheSquareSettings({
      title: title.trim() || 'The Square',
      description: description.trim(),
      avatarUrl: avatarUrl.trim(),
      slowModeSeconds: slowMode,
      isReadOnly: readOnly,
    });
    setSaving(false);
    if (!res.ok) {
      onToast?.(res.error || 'Could not save settings');
      return;
    }
    onToast?.('The Square updated');
    onUpdated?.();
    void load();
  };

  const handleAction = async (
    userId: string,
    handle: string,
    action: 'promote_mod' | 'demote_mod' | 'mute' | 'unmute' | 'ban' | 'unban',
  ) => {
    let reason = '';
    if (action === 'ban') {
      const promptRes = window.prompt(`Reason for removing and banning @${handle} from The Square:`, 'Violation of room guidelines');
      if (promptRes === null) return;
      reason = promptRes.trim();
    }
    const res = await manageSquareMember({
      targetUserId: userId,
      action,
      durationMinutes: action === 'mute' ? timeoutMins : undefined,
      reason,
    });
    if (!res.ok) {
      onToast?.(res.error || 'Action failed');
      return;
    }
    onToast?.(
      action === 'promote_mod' ? `@${handle} promoted to Moderator`
        : action === 'demote_mod' ? `@${handle} demoted to Member`
        : action === 'mute' ? `@${handle} timed out`
        : action === 'unmute' ? `@${handle} timeout cleared`
        : action === 'ban' ? `@${handle} removed & banned`
        : `@${handle} unbanned`,
    );
    onUpdated?.();
    void load();
  };

  return (
    <div className="sheet-backdrop" style={{ zIndex: 260 }} onClick={onClose}>
      <div
        className="sheet-panel"
        onClick={(e) => e.stopPropagation()}
        style={{
          width: '100%',
          maxWidth: 520,
          maxHeight: '86dvh',
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
          padding: '14px 16px calc(18px + var(--safe-bottom, 0px))',
          gap: 12,
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <Globe size={18} weight="bold" color="var(--brand)" />
            <strong style={{ fontSize: 17, fontWeight: 800 }}>Manage The Square</strong>
          </div>
          <button type="button" className="kchat-icon-btn" onClick={onClose} aria-label="Close">
            <X size={16} weight="bold" />
          </button>
        </div>

        <div style={{ display: 'flex', gap: 8 }}>
          {canAdmin && (
            <button type="button" className={`r-chip ${tab === 'settings' ? 'active' : ''}`} onClick={() => setTab('settings')}>
              Settings
            </button>
          )}
          <button type="button" className={`r-chip ${tab === 'members' ? 'active' : ''}`} onClick={() => setTab('members')}>
            Members ({members.length})
          </button>
          <button type="button" className={`r-chip ${tab === 'bans' ? 'active' : ''}`} onClick={() => setTab('bans')}>
            Banned ({bans.length})
          </button>
        </div>

        <div style={{ flex: 1, minHeight: 0, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 12 }}>
          {loading ? (
            <div style={{ padding: 28, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 13.5 }}>Loading...</div>
          ) : tab === 'settings' && canAdmin ? (
            <>
              <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                <Avatar initials="TS" color="#FF4F04" src={avatarUrl || undefined} shape="square" size={54} />
                <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: 6 }}>
                  <input
                    className="input-field"
                    value={avatarUrl}
                    onChange={(e) => setAvatarUrl(e.target.value)}
                    placeholder="Profile image URL"
                  />
                  <button
                    type="button"
                    className="r-chip"
                    style={{ alignSelf: 'flex-start', height: 30, fontSize: 12 }}
                    disabled={uploadingAvatar}
                    onClick={() => fileRef.current?.click()}
                  >
                    <ImageIcon size={13} /> {uploadingAvatar ? 'Uploading...' : 'Upload image'}
                  </button>
                  <input
                    ref={fileRef}
                    type="file"
                    accept="image/*"
                    style={{ display: 'none' }}
                    onChange={async (e) => {
                      const f = e.target.files?.[0];
                      e.target.value = '';
                      if (!f || !authUserId) return;
                      setUploadingAvatar(true);
                      const url = await uploadKruzMedia(authUserId, f, 'avatar');
                      setUploadingAvatar(false);
                      if (url) setAvatarUrl(url);
                      else onToast?.('Could not upload image');
                    }}
                  />
                </div>
              </div>

              <div>
                <label style={{ fontSize: 12, fontWeight: 700, color: 'var(--ink-secondary)', display: 'block', marginBottom: 4 }}>Room name</label>
                <input className="input-field" maxLength={40} value={title} onChange={(e) => setTitle(e.target.value)} />
              </div>

              <div>
                <label style={{ fontSize: 12, fontWeight: 700, color: 'var(--ink-secondary)', display: 'block', marginBottom: 4 }}>Description</label>
                <textarea
                  className="input-field"
                  rows={3}
                  maxLength={240}
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  style={{ height: 'auto', padding: '10px 12px' }}
                />
              </div>

              <div>
                <label style={{ fontSize: 12, fontWeight: 700, color: 'var(--ink-secondary)', display: 'block', marginBottom: 6 }}>Slow mode</label>
                <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                  {SLOW_MODES.map((sec) => (
                    <button
                      key={sec}
                      type="button"
                      className={`r-chip ${slowMode === sec ? 'active' : ''}`}
                      onClick={() => setSlowMode(sec)}
                    >
                      {formatSlowMode(sec)}
                    </button>
                  ))}
                </div>
              </div>

              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '10px 12px', borderRadius: 12, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}>
                <div>
                  <div style={{ fontSize: 14, fontWeight: 700 }}>Read-only lock</div>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Only admins and moderators can send messages</div>
                </div>
                <button type="button" className={`toggle-btn ${readOnly ? 'on' : ''}`} onClick={() => setReadOnly((v) => !v)}>
                  <span className="toggle-knob" />
                </button>
              </div>

              <button type="button" className="composer-cta" disabled={saving} onClick={() => void handleSave()} style={{ height: 42, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 6 }}>
                <FloppyDisk size={15} weight="bold" /> {saving ? 'Saving...' : 'Save changes'}
              </button>
            </>
          ) : tab === 'members' ? (
            <>
              <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                <div style={{ position: 'relative', flex: 1 }}>
                  <MagnifyingGlass size={14} style={{ position: 'absolute', left: 11, top: '50%', transform: 'translateY(-50%)', color: 'var(--ink-muted)' }} />
                  <input
                    className="input-field"
                    value={memberQuery}
                    onChange={(e) => setMemberQuery(e.target.value)}
                    onKeyDown={(e) => { if (e.key === 'Enter') void load(memberQuery); }}
                    placeholder="Search @handle..."
                    style={{ paddingLeft: 32, width: '100%' }}
                  />
                </div>
                <select
                  value={timeoutMins}
                  onChange={(e) => setTimeoutMins(Number(e.target.value))}
                  style={{ height: 38, borderRadius: 10, background: 'var(--bg-subtle)', color: 'var(--ink-primary)', border: '1px solid var(--border-hairline)', padding: '0 8px', fontSize: 12.5, fontWeight: 700 }}
                >
                  <option value={10}>10m</option>
                  <option value={60}>1h</option>
                  <option value={1440}>24h</option>
                  <option value={10080}>7d</option>
                </select>
                <button type="button" className="r-chip" onClick={() => void load(memberQuery)}>Find</button>
              </div>
              {members.map((m) => {
                const isAdminRole = m.role === 'admin' || m.role === 'owner';
                const isMuted = isFutureIso(m.muted_until);
                return (
                  <div
                    key={m.user_id}
                    style={{
                      display: 'flex',
                      flexDirection: 'column',
                      gap: 8,
                      padding: 12,
                      borderRadius: 14,
                      background: 'var(--bg-subtle)',
                      border: '1px solid var(--border-hairline)',
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                      <Avatar initials={(m.display_name || 'U').slice(0, 2).toUpperCase()} color="#2C2C32" src={m.avatar_url || undefined} size={36} />
                      <div style={{ flex: 1, minWidth: 0 }}>
                        <strong style={{ fontSize: 14 }}>{m.display_name}</strong>
                        <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>@{m.handle} · {m.role}</div>
                      </div>
                      {isMuted && (
                        <span style={{ fontSize: 11, fontWeight: 700, color: 'var(--crimson)', background: 'rgba(239,68,68,0.12)', padding: '2px 8px', borderRadius: 999 }}>
                          Timed out
                        </span>
                      )}
                    </div>
                    {!isAdminRole && (
                      <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                        {canAdmin && (
                          <button
                            type="button"
                            className="r-chip"
                            style={{ height: 28, fontSize: 11.5 }}
                            onClick={() => void handleAction(m.user_id, m.handle, m.role === 'mod' ? 'demote_mod' : 'promote_mod')}
                          >
                            <ShieldCheck size={12} /> {m.role === 'mod' ? 'Demote' : 'Make Mod'}
                          </button>
                        )}
                        <button
                          type="button"
                          className="r-chip"
                          style={{ height: 28, fontSize: 11.5 }}
                          onClick={() => void handleAction(m.user_id, m.handle, isMuted ? 'unmute' : 'mute')}
                        >
                          <SpeakerSlash size={12} /> {isMuted ? 'Unmute' : `Timeout`}
                        </button>
                        <button
                          type="button"
                          className="r-chip"
                          style={{ height: 28, fontSize: 11.5, color: 'var(--crimson)' }}
                          onClick={() => void handleAction(m.user_id, m.handle, 'ban')}
                        >
                          <Prohibit size={12} /> Remove &amp; Ban
                        </button>
                      </div>
                    )}
                  </div>
                );
              })}
            </>
          ) : bans.length === 0 ? (
            <div style={{ padding: 28, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 13.5 }}>No banned accounts.</div>
          ) : (
            bans.map((b) => (
              <div
                key={b.user_id}
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  gap: 10,
                  padding: 12,
                  borderRadius: 14,
                  background: 'var(--bg-subtle)',
                  border: '1px solid var(--border-hairline)',
                }}
              >
                <Avatar initials={(b.display_name || 'U').slice(0, 2).toUpperCase()} color="#2C2C32" src={b.avatar_url || undefined} size={36} />
                <div style={{ flex: 1, minWidth: 0 }}>
                  <strong style={{ fontSize: 14 }}>{b.display_name}</strong>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>@{b.handle} · {b.reason || 'Banned'}</div>
                </div>
                <button
                  type="button"
                  className="r-chip"
                  style={{ height: 30, fontSize: 12 }}
                  onClick={() => void handleAction(b.user_id, b.handle, 'unban')}
                >
                  <ArrowCounterClockwise size={13} /> Unban
                </button>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
}
