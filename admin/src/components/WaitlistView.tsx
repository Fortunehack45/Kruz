import { useMemo, useState } from 'react';
import {
  ArrowCounterClockwise,
  Check,
  DownloadSimple,
  MagnifyingGlass,
  Prohibit,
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
  status: 'reserved' | 'claimed' | 'released';
  created_at: string;
  claimed_at?: string | null;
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
  const [busyId, setBusyId] = useState<string | null>(null);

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
    </div>
  );
}
