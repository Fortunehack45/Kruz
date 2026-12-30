import { useEffect, useMemo, useState } from 'react';
import {
  ArrowCounterClockwise,
  Check,
  DownloadSimple,
  MagnifyingGlass,
  Plus,
  Prohibit,
  ShieldCheck,
  Trash,
} from '@phosphor-icons/react';
import { adminFetch } from '../adminApi';
import { KruzActionMenu, KruzSelect } from './KruzDropdown';

export interface WaitlistRow {
  id: string;
  position: number;
  handle: string;
  email: string;
  phone_e164: string;
  full_name: string;
  campus: string;
  referral_code: string;
  referred_by?: string | null;
  pass_finish?: 'flame' | 'obsidian' | 'chalk';
  qualified_invites_count?: number;
  free_premium_granted?: boolean;
  free_premium_granted_at?: string | null;
  status: 'reserved' | 'claimed' | 'released';
  created_at: string;
  claimed_at?: string | null;
}

export interface ReservedHandleRow {
  handle: string;
  category: 'public_figure' | 'brand' | 'official' | 'policy';
  entity_name: string;
  entity_source: 'wikidata' | 'admin' | 'system';
  entity_id?: string | null;
  confidence: number;
  sitelinks_count: number;
  match_reason: string;
  status: 'active' | 'allowed_override' | 'claimed_verified';
  assigned_email?: string | null;
  assigned_phone_e164?: string | null;
  notes?: string;
  updated_at?: string;
}

function csvSafe(val: unknown): string {
  const s = String(val ?? '');
  const guarded = /^[=+\-@\t\r]/.test(s) ? `'${s}` : s;
  return `"${guarded.replace(/"/g, '""')}"`;
}

export function WaitlistView({
  rows,
  statusFilter,
  query,
  onStatusFilterChange,
  onQueryChange,
  onRefresh,
  onToast,
}: {
  rows: WaitlistRow[];
  statusFilter: string;
  query: string;
  onStatusFilterChange: (next: string) => void;
  onQueryChange: (next: string) => void;
  onRefresh: () => void;
  onToast: (msg: string) => void;
}) {
  const [subTab, setSubTab] = useState<'waitlist' | 'reserved'>('waitlist');
  const [busyId, setBusyId] = useState<string | null>(null);

  // Reserved handles state
  const [reservedRows, setReservedRows] = useState<ReservedHandleRow[]>([]);
  const [resStatus, setResStatus] = useState('all');
  const [resQuery, setResQuery] = useState('');
  const [resLoading, setResLoading] = useState(false);
  const [showAdd, setShowAdd] = useState(false);
  const [newHandle, setNewHandle] = useState('');
  const [newCat, setNewCat] = useState<'public_figure' | 'brand' | 'official' | 'policy'>('public_figure');
  const [newEntity, setNewEntity] = useState('');
  const [newEmail, setNewEmail] = useState('');
  const [newPhone, setNewPhone] = useState('');
  const [newNotes, setNewNotes] = useState('');
  const [newBusy, setNewBusy] = useState(false);

  const loadReserved = async (st = resStatus, q = resQuery) => {
    setResLoading(true);
    const res = await adminFetch<{ ok: boolean; data?: ReservedHandleRow[] }>(
      `/v1/admin/reserved-handles?status=${encodeURIComponent(st)}&q=${encodeURIComponent(q.trim())}&limit=250`,
    );
    setResLoading(false);
    if (res.ok) setReservedRows(Array.isArray(res.data?.data) ? res.data.data : []);
    else onToast(res.error);
  };

  useEffect(() => {
    if (subTab === 'reserved') {
      void loadReserved(resStatus, resQuery);
    }
  }, [subTab, resStatus]);

  const counts = useMemo(() => {
    let reserved = 0;
    let claimed = 0;
    let released = 0;
    for (const r of rows) {
      if (r.status === 'reserved') reserved += 1;
      else if (r.status === 'claimed') claimed += 1;
      else if (r.status === 'released') released += 1;
    }
    return { total: rows.length, reserved, claimed, released };
  }, [rows]);

  const updateStatus = async (id: string, status: 'reserved' | 'claimed' | 'released', handle: string) => {
    setBusyId(id);
    const res = await adminFetch('/v1/admin/waitlist', {
      method: 'PATCH',
      body: JSON.stringify({ id, status }),
    });
    setBusyId(null);
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    onToast(`@${handle} marked ${status}`);
    onRefresh();
  };

  const deleteRow = async (id: string, handle: string) => {
    if (!window.confirm(`Delete waitlist reservation for @${handle}?`)) return;
    setBusyId(id);
    const res = await adminFetch(`/v1/admin/waitlist?id=${encodeURIComponent(id)}`, {
      method: 'DELETE',
    });
    setBusyId(null);
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    onToast(`Removed @${handle}`);
    onRefresh();
  };

  const saveReservedHandle = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleaned = newHandle.replace(/^@+/, '').toLowerCase().replace(/[^a-z0-9_]/g, '');
    if (cleaned.length < 4 || cleaned.length > 15) {
      onToast('Handle must be 4–15 letters, numbers, or underscores.');
      return;
    }
    setNewBusy(true);
    const res = await adminFetch('/v1/admin/reserved-handles', {
      method: 'POST',
      body: JSON.stringify({
        handle: cleaned,
        category: newCat,
        entity_name: newEntity.trim(),
        status: 'active',
        assigned_email: newEmail.trim() || null,
        assigned_phone_e164: newPhone.trim() || null,
        notes: newNotes.trim(),
      }),
    });
    setNewBusy(false);
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    setShowAdd(false);
    setNewHandle('');
    setNewEntity('');
    setNewEmail('');
    setNewPhone('');
    setNewNotes('');
    onToast(`Reserved @${cleaned}`);
    void loadReserved();
  };

  const updateReservedStatus = async (row: ReservedHandleRow, nextStatus: 'active' | 'allowed_override' | 'claimed_verified') => {
    const res = await adminFetch('/v1/admin/reserved-handles', {
      method: 'POST',
      body: JSON.stringify({
        handle: row.handle,
        category: row.category,
        entity_name: row.entity_name,
        status: nextStatus,
        assigned_email: row.assigned_email || null,
        assigned_phone_e164: row.assigned_phone_e164 || null,
        notes: row.notes || '',
      }),
    });
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    onToast(`@${row.handle} -> ${nextStatus.replace('_', ' ')}`);
    void loadReserved();
  };

  const deleteReservedHandle = async (handle: string) => {
    if (!window.confirm(`Remove @${handle} from reserved handles and clear cache?`)) return;
    const res = await adminFetch(`/v1/admin/reserved-handles?handle=${encodeURIComponent(handle)}`, {
      method: 'DELETE',
    });
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    onToast(`Deleted @${handle}`);
    void loadReserved();
  };

  const exportCsv = () => {
    const header = ['Position', 'Handle', 'Full Name', 'Email', 'Phone', 'Campus', 'Status', 'Referral Code', 'Referred By', 'Created At'];
    const lines = [
      header.map(csvSafe).join(','),
      ...rows.map((r) =>
        [r.position, `@${r.handle}`, r.full_name, r.email, r.phone_e164, r.campus, r.status, r.referral_code, r.referred_by || '', r.created_at]
          .map(csvSafe)
          .join(','),
      ),
    ];
    const blob = new Blob([lines.join('\n')], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `kruz-waitlist-${new Date().toISOString().slice(0, 10)}.csv`;
    a.click();
    URL.revokeObjectURL(url);
    onToast(`Exported ${rows.length} waitlist entries`);
  };

  return (
    <div className="dash-stack">
      <div className="obs-card" style={{ padding: '10px 14px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 10 }}>
        <div className="seg-group">
          <button type="button" className={`seg-btn ${subTab === 'waitlist' ? 'is-active' : ''}`} onClick={() => setSubTab('waitlist')}>
            Waitlist Queue ({rows.length})
          </button>
          <button type="button" className={`seg-btn ${subTab === 'reserved' ? 'is-active' : ''}`} onClick={() => setSubTab('reserved')}>
            Reserved Handles ({reservedRows.length})
          </button>
        </div>
        {subTab === 'reserved' && (
          <button type="button" className="btn btn-primary btn-sm" onClick={() => setShowAdd((v) => !v)}>
            <Plus size={14} weight="bold" /> Add Reserved Handle
          </button>
        )}
      </div>

      {subTab === 'waitlist' ? (
        <>
          <div className="kpi-grid-obs">
            <div className="obs-card kpi-obs">
              <div className="kpi-obs-top"><span className="kpi-obs-label">Loaded Entries</span></div>
              <div className="kpi-obs-row"><span className="kpi-obs-value">{counts.total}</span></div>
            </div>
            <div className="obs-card kpi-obs">
              <div className="kpi-obs-top"><span className="kpi-obs-label">Reserved</span><span className="delta-pill is-brand">Active</span></div>
              <div className="kpi-obs-row"><span className="kpi-obs-value">{counts.reserved}</span></div>
            </div>
            <div className="obs-card kpi-obs">
              <div className="kpi-obs-top"><span className="kpi-obs-label">Claimed</span><span className="delta-pill is-up">Converted</span></div>
              <div className="kpi-obs-row"><span className="kpi-obs-value">{counts.claimed}</span></div>
            </div>
            <div className="obs-card kpi-obs">
              <div className="kpi-obs-top"><span className="kpi-obs-label">Released</span></div>
              <div className="kpi-obs-row"><span className="kpi-obs-value">{counts.released}</span></div>
            </div>
          </div>

          <div className="obs-card">
            <div className="toolbar" style={{ marginBottom: 14, justifyContent: 'space-between' }}>
              <div className="toolbar" style={{ flex: 1 }}>
                <div className="search-input-wrap" style={{ flex: 1, maxWidth: 320 }}>
                  <MagnifyingGlass size={14} className="search-input-icon" />
                  <input
                    className="input search-input-pad"
                    placeholder="Search @handle, email, phone, campus..."
                    value={query}
                    onChange={(e) => onQueryChange(e.target.value)}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter') onRefresh();
                    }}
                  />
                </div>
                <KruzSelect
                  value={statusFilter}
                  onChange={onStatusFilterChange}
                  ariaLabel="Filter waitlist status"
                  options={[
                    { value: 'all', label: 'All statuses' },
                    { value: 'reserved', label: 'Reserved', dotColor: '#FF4F04' },
                    { value: 'claimed', label: 'Claimed', dotColor: '#34d399' },
                    { value: 'released', label: 'Released', dotColor: '#f87171' },
                  ]}
                />
                <button type="button" className="btn btn-ghost btn-sm" onClick={onRefresh}>
                  Search
                </button>
              </div>
              <button type="button" className="btn btn-solid btn-sm" onClick={exportCsv} disabled={rows.length === 0}>
                <DownloadSimple size={14} weight="bold" /> Export CSV
              </button>
            </div>

            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Spot</th>
                    <th>Handle</th>
                    <th>Email &amp; Phone</th>
                    <th>Campus</th>
                    <th>Status</th>
                    <th>Reserved</th>
                    <th style={{ textAlign: 'right' }}>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {rows.length === 0 ? (
                    <tr>
                      <td colSpan={7} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 32 }}>
                        No waitlist reservations found.
                      </td>
                    </tr>
                  ) : (
                    rows.map((r) => (
                      <tr key={r.id}>
                        <td style={{ fontVariantNumeric: 'tabular-nums', color: 'var(--ink-muted)' }}>#{r.position}</td>
                        <td>
                          <strong>@{r.handle}</strong>
                          {r.full_name && <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{r.full_name}</div>}
                        </td>
                        <td>
                          <div style={{ fontSize: 12.5 }}>{r.email}</div>
                          <div style={{ fontSize: 11.5, color: 'var(--ink-muted)', fontFamily: 'monospace' }}>{r.phone_e164}</div>
                        </td>
                        <td>{r.campus || 'ALL'}</td>
                        <td>
                          <span
                            className={
                              r.status === 'claimed'
                                ? 'pill pill-green'
                                : r.status === 'released'
                                  ? 'pill pill-red'
                                  : 'pill pill-orange'
                            }
                          >
                            {r.status}
                          </span>
                        </td>
                        <td style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap' }}>
                          {String(r.created_at || '').slice(0, 10)}
                        </td>
                        <td style={{ textAlign: 'right' }}>
                          <KruzActionMenu
                            ariaLabel={`Actions for @${r.handle}`}
                            items={[
                              ...(r.status !== 'reserved'
                                ? [{ label: 'Restore Reserved', icon: <ArrowCounterClockwise size={14} />, onClick: () => void updateStatus(r.id, 'reserved', r.handle), disabled: busyId === r.id }]
                                : []),
                              ...(r.status !== 'claimed'
                                ? [{ label: 'Mark Claimed', icon: <Check size={14} />, onClick: () => void updateStatus(r.id, 'claimed', r.handle), disabled: busyId === r.id }]
                                : []),
                              ...(r.status !== 'released'
                                ? [{ label: 'Release Username', icon: <Prohibit size={14} />, onClick: () => void updateStatus(r.id, 'released', r.handle), disabled: busyId === r.id }]
                                : []),
                              { label: 'Delete Reservation', icon: <Trash size={14} />, danger: true, onClick: () => void deleteRow(r.id, r.handle), disabled: busyId === r.id },
                            ]}
                          />
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </>
      ) : (
        <>
          {showAdd && (
            <form className="obs-card" onSubmit={saveReservedHandle} style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontWeight: 700, fontSize: 14 }}>
                <ShieldCheck size={17} color="#FF4F04" weight="fill" />
                Reserve or Assign Verified Handle
              </div>
              <div className="editor-meta-grid-3">
                <div className="field">
                  <label>Username</label>
                  <input className="input" required value={newHandle} onChange={(e) => setNewHandle(e.target.value)} placeholder="handle" />
                </div>
                <div className="field">
                  <label>Category</label>
                  <KruzSelect
                    value={newCat}
                    onChange={(v) => setNewCat(v as ReservedHandleRow['category'])}
                    options={[
                      { value: 'public_figure', label: 'Public Figure', dotColor: '#FF4F04' },
                      { value: 'brand', label: 'Brand / Org', dotColor: '#818cf8' },
                      { value: 'official', label: 'Official Kruz', dotColor: '#34d399' },
                      { value: 'policy', label: 'Policy Hold', dotColor: '#fbbf24' },
                    ]}
                  />
                </div>
                <div className="field">
                  <label>Entity Name</label>
                  <input className="input" value={newEntity} onChange={(e) => setNewEntity(e.target.value)} placeholder="e.g. Verified Creator / Brand" />
                </div>
              </div>
              <div className="editor-meta-grid-3">
                <div className="field">
                  <label>Assigned Email (optional, lets owner claim)</label>
                  <input className="input" type="email" value={newEmail} onChange={(e) => setNewEmail(e.target.value)} placeholder="owner@example.com" />
                </div>
                <div className="field">
                  <label>Assigned Phone E.164 (optional)</label>
                  <input className="input" value={newPhone} onChange={(e) => setNewPhone(e.target.value)} placeholder="+2348012345678" />
                </div>
                <div className="field">
                  <label>Notes</label>
                  <input className="input" value={newNotes} onChange={(e) => setNewNotes(e.target.value)} placeholder="Verification reference" />
                </div>
              </div>
              <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
                <button type="button" className="btn btn-ghost btn-sm" onClick={() => setShowAdd(false)}>Cancel</button>
                <button type="submit" className="btn btn-primary btn-sm" disabled={newBusy}>{newBusy ? 'Saving...' : 'Save Reserved Handle'}</button>
              </div>
            </form>
          )}

          <div className="obs-card">
            <div className="toolbar" style={{ marginBottom: 14 }}>
              <div className="search-input-wrap" style={{ flex: 1, maxWidth: 320 }}>
                <MagnifyingGlass size={14} className="search-input-icon" />
                <input
                  className="input search-input-pad"
                  placeholder="Search detected or manual handles..."
                  value={resQuery}
                  onChange={(e) => setResQuery(e.target.value)}
                  onKeyDown={(e) => { if (e.key === 'Enter') void loadReserved(); }}
                />
              </div>
              <KruzSelect
                value={resStatus}
                onChange={setResStatus}
                ariaLabel="Filter reserved status"
                options={[
                  { value: 'all', label: 'All statuses' },
                  { value: 'active', label: 'Active Block', dotColor: '#FF4F04' },
                  { value: 'allowed_override', label: 'Allowed Override', dotColor: '#34d399' },
                  { value: 'claimed_verified', label: 'Claimed Verified', dotColor: '#818cf8' },
                ]}
              />
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => void loadReserved()} disabled={resLoading}>
                {resLoading ? 'Loading...' : 'Search'}
              </button>
            </div>

            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Handle</th>
                    <th>Entity &amp; Source</th>
                    <th>Category</th>
                    <th>Reason / Score</th>
                    <th>Assigned Owner</th>
                    <th>Status</th>
                    <th style={{ textAlign: 'right' }}>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {reservedRows.length === 0 ? (
                    <tr>
                      <td colSpan={7} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 32 }}>
                        No reserved public-figure or brand handles recorded yet. Handles are auto-detected live when checked.
                      </td>
                    </tr>
                  ) : (
                    reservedRows.map((r) => (
                      <tr key={r.handle}>
                        <td><strong>@{r.handle}</strong></td>
                        <td>
                          <div>{r.entity_name || '—'}</div>
                          <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>
                            {r.entity_source}{r.entity_id ? ` · ${r.entity_id}` : ''}{r.sitelinks_count ? ` · ${r.sitelinks_count} wikis` : ''}
                          </div>
                        </td>
                        <td><span className="pill pill-muted">{r.category.replace('_', ' ')}</span></td>
                        <td style={{ fontSize: 12 }}>
                          <div>{r.match_reason || 'auto'}</div>
                          <div style={{ color: 'var(--ink-muted)' }}>{Math.round((Number(r.confidence) || 0) * 100)}% conf.</div>
                        </td>
                        <td style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>
                          {r.assigned_email ? (
                            <>
                              <div>{r.assigned_email}</div>
                              {r.assigned_phone_e164 && <div style={{ color: 'var(--ink-muted)', fontFamily: 'monospace' }}>{r.assigned_phone_e164}</div>}
                            </>
                          ) : <span style={{ color: 'var(--ink-muted)' }}>Unassigned</span>}
                        </td>
                        <td>
                          <span className={r.status === 'allowed_override' ? 'pill pill-green' : r.status === 'claimed_verified' ? 'pill pill-gov' : 'pill pill-orange'}>
                            {r.status.replace(/_/g, ' ')}
                          </span>
                        </td>
                        <td style={{ textAlign: 'right' }}>
                          <KruzActionMenu
                            ariaLabel={`Actions for @${r.handle}`}
                            items={[
                              ...(r.status !== 'allowed_override'
                                ? [{ label: 'Allow / Override', icon: <Check size={14} />, onClick: () => void updateReservedStatus(r, 'allowed_override') }]
                                : []),
                              ...(r.status !== 'active'
                                ? [{ label: 'Restore Block', icon: <ArrowCounterClockwise size={14} />, onClick: () => void updateReservedStatus(r, 'active') }]
                                : []),
                              { label: 'Delete & Clear Cache', icon: <Trash size={14} />, danger: true, onClick: () => void deleteReservedHandle(r.handle) },
                            ]}
                          />
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}
    </div>
  );
}
