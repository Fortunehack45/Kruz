import { useEffect, useState } from 'react';

export const KRUZ_EDIT_WINDOW_MS = 15 * 60 * 1000;

/**
 * Returns true if the content created at `createdAt` is still inside the 15-minute edit window.
 * If no parseable timestamp is provided, returns false so expired/unknown items cannot show stale Edit buttons.
 */
export function isWithinEditWindow(createdAt?: string | number | null, nowMs: number = Date.now()): boolean {
  if (createdAt === null || createdAt === undefined || createdAt === '') return false;
  const ts = typeof createdAt === 'number' ? createdAt : Date.parse(String(createdAt));
  if (!Number.isFinite(ts) || ts <= 0) return false;
  const elapsed = nowMs - ts;
  return elapsed >= -60_000 && elapsed < KRUZ_EDIT_WINDOW_MS;
}

/**
 * Remaining edit window in whole seconds (0 once expired).
 */
export function editWindowRemainingSec(createdAt?: string | number | null, nowMs: number = Date.now()): number {
  if (createdAt === null || createdAt === undefined || createdAt === '') return 0;
  const ts = typeof createdAt === 'number' ? createdAt : Date.parse(String(createdAt));
  if (!Number.isFinite(ts) || ts <= 0) return 0;
  const remaining = KRUZ_EDIT_WINDOW_MS - (nowMs - ts);
  return remaining > 0 ? Math.ceil(remaining / 1000) : 0;
}

/**
 * Lightweight shared clock hook so Edit menu options disappear automatically when 15 min passes.
 */
export function useEditWindowNow(intervalMs = 15_000): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const id = window.setInterval(() => setNow(Date.now()), intervalMs);
    return () => window.clearInterval(id);
  }, [intervalMs]);
  return now;
}
