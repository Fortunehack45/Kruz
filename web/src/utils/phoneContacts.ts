export interface CountryDialCode {
  code: string;
  dial: string;
  label: string;
}

export interface HashedContactEntry {
  phone_hash: string;
  contact_name: string;
}

export interface MatchedContactFriend {
  id: string;
  handle: string;
  display_name: string;
  avatar_url?: string | null;
  avatar_shape?: string | null;
  account_tier?: string | null;
  contact_name: string;
  is_following: boolean;
}

export const COUNTRY_DIAL_CODES: CountryDialCode[] = [
  { code: 'NG', dial: '+234', label: 'NG +234' },
  { code: 'GH', dial: '+233', label: 'GH +233' },
  { code: 'KE', dial: '+254', label: 'KE +254' },
  { code: 'ZA', dial: '+27', label: 'ZA +27' },
  { code: 'GB', dial: '+44', label: 'UK +44' },
  { code: 'US', dial: '+1', label: 'US +1' },
  { code: 'CA', dial: '+1', label: 'CA +1' },
  { code: 'IN', dial: '+91', label: 'IN +91' },
  { code: 'DE', dial: '+49', label: 'DE +49' },
  { code: 'FR', dial: '+33', label: 'FR +33' },
];

const E164_RE = /^\+[1-9][0-9]{6,14}$/;
const HASH_PREFIX = 'kruz_phone_v1:';
const CONTACTS_SYNC_KEY = 'kruz_contacts_sync_enabled';

export function isContactsSyncEnabledWeb(): boolean {
  try {
    const raw = window.localStorage.getItem(CONTACTS_SYNC_KEY);
    if (raw === null) return true;
    return raw === 'true';
  } catch {
    return true;
  }
}

export function setContactsSyncEnabledWeb(enabled: boolean): void {
  try {
    window.localStorage.setItem(CONTACTS_SYNC_KEY, enabled ? 'true' : 'false');
  } catch {
    // ignore storage errors
  }
}

export function normalizePhoneE164(raw: string, defaultDialCode = '+234'): string | null {
  const input = String(raw || '').trim();
  if (!input) return null;
  const cleaned = input.replace(/[^\d+]/g, '');
  let candidate = cleaned;
  if (candidate.startsWith('00')) {
    candidate = `+${candidate.slice(2)}`;
  } else if (!candidate.startsWith('+')) {
    const dial = String(defaultDialCode || '+234').replace(/\D/g, '') || '234';
    let local = candidate.replace(/\D/g, '');
    if (local.startsWith('0')) local = local.slice(1);
    if (local.startsWith(dial) && local.length > dial.length + 6) {
      candidate = `+${local}`;
    } else {
      candidate = `+${dial}${local}`;
    }
  } else {
    candidate = `+${candidate.slice(1).replace(/\D/g, '')}`;
  }
  return E164_RE.test(candidate) ? candidate : null;
}

export function looksLikePhoneNumber(input: string): boolean {
  const t = String(input || '').trim();
  if (!t || t.includes('@')) return false;
  const digits = t.replace(/\D/g, '');
  return digits.length >= 7 && digits.length <= 15 && /^[+\d\s\-()]+$/.test(t);
}

export async function hashPhoneE164(e164: string): Promise<string> {
  const data = new TextEncoder().encode(`${HASH_PREFIX}${e164}`);
  const digest = await crypto.subtle.digest('SHA-256', data);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

export function isWebContactPickerSupported(): boolean {
  return (
    typeof navigator !== 'undefined' &&
    'contacts' in navigator &&
    typeof (navigator as unknown as { contacts?: { select?: unknown } }).contacts?.select === 'function'
  );
}

export async function pickDeviceContactsWeb(defaultDialCode = '+234'): Promise<HashedContactEntry[]> {
  if (!isWebContactPickerSupported()) return [];
  const api = (navigator as unknown as {
    contacts: {
      select: (props: string[], opts: { multiple: boolean }) => Promise<Array<{ name?: string[]; tel?: string[] }>>;
    };
  }).contacts;
  const rows = await api.select(['name', 'tel'], { multiple: true });
  const dedup = new Map<string, string>();
  for (const row of rows || []) {
    const name = String(row.name?.[0] || '').trim().slice(0, 80);
    if (!name) continue;
    for (const tel of row.tel || []) {
      const e164 = normalizePhoneE164(tel, defaultDialCode);
      if (!e164) continue;
      const hash = await hashPhoneE164(e164);
      if (!dedup.has(hash)) {
        dedup.set(hash, name);
      }
    }
  }
  return Array.from(dedup.entries()).map(([phone_hash, contact_name]) => ({ phone_hash, contact_name }));
}
