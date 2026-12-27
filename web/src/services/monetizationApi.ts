import { supabase } from './supabase';
import type { MonetizationStatus, NigerianBank } from '../types';

const env = (import.meta as ImportMeta & { env?: Record<string, string | undefined> }).env ?? {};
export const KRUZ_API_URL = (env.VITE_KRUZ_API_URL || 'https://kruz-production.up.railway.app').replace(/\/+$/, '');

export function formatNgn(kobo: number): string {
  const ngn = (Number(kobo) || 0) / 100;
  return `₦${ngn.toLocaleString('en-NG', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
}

export function formatNgnCompact(kobo: number): string {
  const ngn = (Number(kobo) || 0) / 100;
  return `₦${ngn.toLocaleString('en-NG', { minimumFractionDigits: ngn % 1 === 0 ? 0 : 2, maximumFractionDigits: 2 })}`;
}

export function calcWithdrawalFeesKobo(amountKobo: number): {
  transferFeeKobo: number;
  stampDutyKobo: number;
  netKobo: number;
} {
  const amt = Math.max(0, Math.floor(Number(amountKobo) || 0));
  const transferFeeKobo = amt <= 500_000 ? 1_000 : amt <= 5_000_000 ? 2_500 : 5_000;
  const stampDutyKobo = amt >= 1_000_000 ? 5_000 : 0;
  const netKobo = Math.max(0, amt - transferFeeKobo - stampDutyKobo);
  return { transferFeeKobo, stampDutyKobo, netKobo };
}

async function getBearer(): Promise<string | null> {
  const { data } = await supabase.auth.getSession();
  return data.session?.access_token || null;
}

async function apiJson<T>(path: string, init: RequestInit = {}): Promise<{ ok: true; data: T } | { ok: false; error: string }> {
  const token = await getBearer();
  if (!token) return { ok: false, error: 'Sign in required' };
  try {
    const res = await fetch(`${KRUZ_API_URL}${path}`, {
      ...init,
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${token}`,
        ...(init.headers || {}),
      },
    });
    const json = await res.json().catch(() => ({}));
    if (!res.ok || json.ok === false) {
      return { ok: false, error: String(json.error || json.message || `Request failed (${res.status})`) };
    }
    return { ok: true, data: (json.data !== undefined ? json.data : json) as T };
  } catch (err) {
    return { ok: false, error: err instanceof Error ? err.message : 'Network error' };
  }
}

export async function fetchMonetizationStatus(): Promise<MonetizationStatus | null> {
  const token = await getBearer();
  if (!token) return null;
  const { data, error } = await supabase.rpc('get_my_monetization_status');
  if (!error && data && typeof data === 'object') {
    return data as MonetizationStatus;
  }
  const remote = await apiJson<MonetizationStatus>('/v1/monetization/status');
  return remote.ok ? remote.data : null;
}

export async function enrollCreatorProgram(program: 'tips' | 'rewards'): Promise<{ ok: boolean; error?: string }> {
  const res = await apiJson('/v1/monetization/enroll', {
    method: 'POST',
    body: JSON.stringify({ program }),
  });
  return res.ok ? { ok: true } : { ok: false, error: res.error };
}

export async function initializePaystackCheckout(params: {
  kind: string;
  billingCycle?: 'monthly' | 'annual';
  amountKobo?: number;
  recipientId?: string;
  verificationRequestId?: string;
  callbackUrl?: string;
}): Promise<{ ok: true; reference: string; authorizationUrl: string; amountKobo: number } | { ok: false; error: string }> {
  const res = await apiJson<{
    reference: string;
    authorization_url: string;
    amount_kobo: number;
  }>('/v1/payments/paystack/initialize', {
    method: 'POST',
    body: JSON.stringify({
      ...params,
      source: 'web',
      callbackUrl: params.callbackUrl || `${window.location.origin}/`,
    }),
  });
  if (!res.ok) return res;
  if (!res.data.authorization_url) {
    return { ok: false, error: 'Paystack did not return a checkout URL' };
  }
  return {
    ok: true,
    reference: res.data.reference,
    authorizationUrl: res.data.authorization_url,
    amountKobo: res.data.amount_kobo,
  };
}

export async function verifyPaystackPayment(reference: string): Promise<{ ok: boolean; status?: string; planId?: string; purpose?: string; error?: string }> {
  const res = await apiJson<{ status?: string; plan_id?: string; purpose?: string; error?: string }>(
    `/v1/payments/paystack/verify?reference=${encodeURIComponent(reference)}`,
  );
  if (!res.ok) return { ok: false, error: res.error };
  return { ok: true, status: res.data.status, planId: res.data.plan_id, purpose: res.data.purpose };
}

export async function listNigerianBanks(): Promise<{ ok: true; banks: NigerianBank[] } | { ok: false; error: string }> {
  const res = await apiJson<NigerianBank[]>('/v1/payouts/banks');
  if (!res.ok) return res;
  return { ok: true, banks: Array.isArray(res.data) ? res.data : [] };
}

export async function resolveBankAccountRemote(accountNumber: string, bankCode: string): Promise<{ ok: true; accountName: string } | { ok: false; error: string }> {
  const res = await apiJson<{ account_name: string }>('/v1/payouts/resolve-account', {
    method: 'POST',
    body: JSON.stringify({ accountNumber, bankCode }),
  });
  if (!res.ok) return res;
  return { ok: true, accountName: String(res.data.account_name || '') };
}

export async function saveBankAccountRemote(params: {
  bankCode: string;
  bankName: string;
  accountNumber: string;
}): Promise<{ ok: boolean; error?: string }> {
  const res = await apiJson('/v1/payouts/bank-account', {
    method: 'POST',
    body: JSON.stringify(params),
  });
  return res.ok ? { ok: true } : { ok: false, error: res.error };
}

export async function submitWithdrawalRemote(payoutAccountId: string, amountKobo: number): Promise<{ ok: boolean; error?: string }> {
  const res = await apiJson('/v1/payouts/withdraw', {
    method: 'POST',
    body: JSON.stringify({ payoutAccountId, amountKobo }),
  });
  return res.ok ? { ok: true } : { ok: false, error: res.error };
}
