export const KRUZ_API_URL = (
  import.meta.env.VITE_KRUZ_API_URL || 'https://kruz-production.up.railway.app'
).replace(/\/+$/, '');

const SESSION_KEY = 'kruz-admin-railway-session';

export interface AdminSession {
  accessToken: string;
  refreshToken: string;
  email: string;
}

export function getAdminSession(): AdminSession | null {
  try {
    const raw = window.localStorage.getItem(SESSION_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<AdminSession>;
    if (!parsed.accessToken || !parsed.email) return null;
    return {
      accessToken: parsed.accessToken,
      refreshToken: parsed.refreshToken || '',
      email: parsed.email,
    };
  } catch {
    return null;
  }
}

function saveAdminSession(session: AdminSession | null) {
  if (!session) {
    window.localStorage.removeItem(SESSION_KEY);
  } else {
    window.localStorage.setItem(SESSION_KEY, JSON.stringify(session));
  }
}

export async function adminLogin(
  email: string,
  password: string,
): Promise<{ ok: true; session: AdminSession } | { ok: false; error: string }> {
  try {
    const res = await fetch(`${KRUZ_API_URL}/v1/admin/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: email.trim(), password }),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || !data?.ok || !data?.access_token) {
      return { ok: false, error: data?.error || 'Sign in failed' };
    }
    const session: AdminSession = {
      accessToken: data.access_token,
      refreshToken: data.refresh_token || '',
      email: data.email || email.trim(),
    };
    saveAdminSession(session);
    return { ok: true, session };
  } catch (err) {
    return { ok: false, error: err instanceof Error ? err.message : 'Network error' };
  }
}

export function adminLogout() {
  saveAdminSession(null);
}

async function tryRefreshSession(): Promise<AdminSession | null> {
  const cur = getAdminSession();
  if (!cur?.refreshToken) return null;
  try {
    const res = await fetch(`${KRUZ_API_URL}/v1/admin/refresh`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refresh_token: cur.refreshToken }),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || !data?.ok || !data?.access_token) {
      saveAdminSession(null);
      return null;
    }
    const next: AdminSession = {
      accessToken: data.access_token,
      refreshToken: data.refresh_token || cur.refreshToken,
      email: data.email || cur.email,
    };
    saveAdminSession(next);
    return next;
  } catch {
    return null;
  }
}

export async function adminFetch<T = any>(
  path: string,
  options: RequestInit = {},
  allowRetry = true,
): Promise<{ ok: true; data: T } | { ok: false; status: number; error: string }> {
  const session = getAdminSession();
  if (!session?.accessToken) {
    return { ok: false, status: 401, error: 'Not signed in' };
  }
  const headers: Record<string, string> = {
    Authorization: `Bearer ${session.accessToken}`,
    ...(options.body ? { 'Content-Type': 'application/json' } : {}),
    ...((options.headers as Record<string, string>) || {}),
  };
  try {
    const res = await fetch(`${KRUZ_API_URL}${path}`, { ...options, headers });
    if (res.status === 401 && allowRetry) {
      const refreshed = await tryRefreshSession();
      if (refreshed) return adminFetch<T>(path, options, false);
      saveAdminSession(null);
    }
    const json = await res.json().catch(() => ({}));
    if (!res.ok) {
      const errMsg =
        typeof json?.error === 'string'
          ? json.error
          : json?.data?.message || json?.message || `Request failed (${res.status})`;
      return { ok: false, status: res.status, error: errMsg };
    }
    return { ok: true, data: json as T };
  } catch (err) {
    return { ok: false, status: 0, error: err instanceof Error ? err.message : 'Network error' };
  }
}

export async function adminCheckSession(): Promise<string | null> {
  const session = getAdminSession();
  if (!session) return null;
  const res = await adminFetch<{ ok: boolean; email: string }>('/v1/admin/me');
  if (!res.ok) {
    if (res.status === 401 || res.status === 403) saveAdminSession(null);
    return null;
  }
  return res.data.email || session.email;
}
