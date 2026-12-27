export const MAX_SAVED_ACCOUNTS = 10;
const STORAGE_KEY = 'kruz_saved_accounts_v1';

export interface SavedWebAccount {
  userId: string;
  email: string;
  displayName: string;
  handle: string;
  avatarUrl?: string;
  accountTier?: string;
  avatarShape?: 'circle' | 'square';
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  accessToken: string;
  refreshToken: string;
}

export function listSavedWebAccounts(): SavedWebAccount[] {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.filter((a) => a?.userId && a?.accessToken) : [];
  } catch {
    return [];
  }
}

export function upsertSavedWebAccount(entry: SavedWebAccount): SavedWebAccount[] {
  const existing = listSavedWebAccounts().filter((a) => a.userId !== entry.userId);
  if (existing.length >= MAX_SAVED_ACCOUNTS) return listSavedWebAccounts();
  const next = [entry, ...existing].slice(0, MAX_SAVED_ACCOUNTS);
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
  } catch {
    // ignore storage quota errors
  }
  return next;
}

export function removeSavedWebAccount(userId: string): SavedWebAccount[] {
  const next = listSavedWebAccounts().filter((a) => a.userId !== userId);
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
  } catch {
    // ignore
  }
  return next;
}
