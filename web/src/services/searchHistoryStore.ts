import { supabase } from './supabase';

export type SearchHistoryScope = 'global' | 'gif';

export interface UserSearchHistoryItem {
  id: string;
  scope: SearchHistoryScope;
  query: string;
  resultType: 'query' | 'profile' | 'hashtag' | 'community' | 'gif';
  targetHandle?: string;
  targetLabel?: string;
  targetAvatarUrl?: string;
  updatedAt?: string;
}

const KEY_PREFIX = 'kruz_search_hist_v1';

function storageKey(scope: SearchHistoryScope, userId?: string | null): string {
  const uid = (userId || 'anon').trim() || 'anon';
  return `${KEY_PREFIX}:${uid}:${scope}`;
}

export function loadLocalSearchHistory(scope: SearchHistoryScope, userId?: string | null): UserSearchHistoryItem[] {
  try {
    const raw = localStorage.getItem(storageKey(scope, userId));
    if (!raw) return [];
    const arr = JSON.parse(raw);
    return Array.isArray(arr) ? arr.slice(0, 25) : [];
  } catch {
    return [];
  }
}

export function saveLocalSearchHistory(
  scope: SearchHistoryScope,
  items: UserSearchHistoryItem[],
  userId?: string | null,
) {
  try {
    localStorage.setItem(storageKey(scope, userId), JSON.stringify(items.slice(0, 25)));
  } catch {}
}

export async function fetchUserSearchHistory(
  scope: SearchHistoryScope,
  limit = 20,
  userId?: string | null,
): Promise<UserSearchHistoryItem[]> {
  try {
    const { data, error } = await supabase.rpc('get_user_search_history', {
      p_scope: scope,
      p_limit: limit,
    });
    if (!error && Array.isArray(data)) {
      const mapped: UserSearchHistoryItem[] = data.map((row: Record<string, unknown>) => ({
        id: String(row.id || ''),
        scope: (row.scope === 'gif' ? 'gif' : 'global') as SearchHistoryScope,
        query: String(row.query || ''),
        resultType: (String(row.result_type || 'query') as UserSearchHistoryItem['resultType']),
        targetHandle: row.target_handle ? String(row.target_handle) : undefined,
        targetLabel: row.target_label ? String(row.target_label) : undefined,
        targetAvatarUrl: row.target_avatar_url ? String(row.target_avatar_url) : undefined,
        updatedAt: row.updated_at ? String(row.updated_at) : undefined,
      }));
      saveLocalSearchHistory(scope, mapped, userId);
      return mapped;
    }
  } catch {}
  return loadLocalSearchHistory(scope, userId);
}

export async function recordUserSearch(args: {
  scope: SearchHistoryScope;
  query: string;
  resultType?: UserSearchHistoryItem['resultType'];
  targetHandle?: string;
  targetLabel?: string;
  targetAvatarUrl?: string;
  userId?: string | null;
}): Promise<UserSearchHistoryItem[]> {
  const clean = args.query.trim();
  if (!clean) return loadLocalSearchHistory(args.scope, args.userId);
  const rt = args.resultType || 'query';
  const prev = loadLocalSearchHistory(args.scope, args.userId);
  const normQ = clean.toLowerCase();
  const normH = (args.targetHandle || '').toLowerCase();
  const optimistic: UserSearchHistoryItem = {
    id: `tmp-${rt}-${normQ}-${Date.now()}`,
    scope: args.scope,
    query: clean,
    resultType: rt,
    targetHandle: args.targetHandle,
    targetLabel: args.targetLabel,
    targetAvatarUrl: args.targetAvatarUrl,
    updatedAt: new Date().toISOString(),
  };
  const nextLocal = [
    optimistic,
    ...prev.filter((it) => {
      if (rt === 'profile' && it.resultType === 'profile') {
        return (it.targetHandle || '').toLowerCase() !== normH;
      }
      return !(it.resultType === rt && it.query.toLowerCase() === normQ);
    }),
  ].slice(0, 25);
  saveLocalSearchHistory(args.scope, nextLocal, args.userId);

  try {
    const { data, error } = await supabase.rpc('record_user_search', {
      p_scope: args.scope,
      p_query: clean,
      p_result_type: rt,
      p_target_handle: args.targetHandle ?? null,
      p_target_label: args.targetLabel ?? null,
      p_target_avatar_url: args.targetAvatarUrl ?? null,
    });
    if (!error && data && typeof data === 'object' && 'id' in (data as Record<string, unknown>)) {
      const realId = String((data as Record<string, unknown>).id);
      const synced = nextLocal.map((it) => (it.id === optimistic.id ? { ...it, id: realId } : it));
      saveLocalSearchHistory(args.scope, synced, args.userId);
      return synced;
    }
  } catch {}
  return nextLocal;
}

export async function deleteUserSearchItem(
  scope: SearchHistoryScope,
  item: UserSearchHistoryItem,
  userId?: string | null,
): Promise<UserSearchHistoryItem[]> {
  const prev = loadLocalSearchHistory(scope, userId);
  const next = prev.filter((x) => x.id !== item.id);
  saveLocalSearchHistory(scope, next, userId);
  if (/^[0-9a-f-]{36}$/i.test(item.id)) {
    try {
      await supabase.rpc('delete_user_search_item', { p_id: item.id });
    } catch {}
  }
  return next;
}

export async function clearUserSearchHistory(
  scope: SearchHistoryScope,
  userId?: string | null,
): Promise<UserSearchHistoryItem[]> {
  saveLocalSearchHistory(scope, [], userId);
  try {
    await supabase.rpc('clear_user_search_history', { p_scope: scope });
  } catch {}
  return [];
}
