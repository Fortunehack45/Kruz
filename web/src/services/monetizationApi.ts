import { supabase } from './supabase';
import { friendlyError } from '../utils/friendlyError';
import type { CreatorPublicMonetization, MonetizationStatus, NigerianBank, VirtualAccount } from '../types';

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
      return { ok: false, error: friendlyError(json.error || json.message, 'Something went wrong. Please try again.') };
    }
    return { ok: true, data: (json.data !== undefined ? json.data : json) as T };
  } catch (err) {
    return { ok: false, error: friendlyError(err, 'Check your internet connection and try again.') };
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

export async function startDirectCharge(params: {
  kind: string;
  channel: 'bank_transfer' | 'ussd';
  billingCycle?: 'monthly' | 'annual';
  amountKobo?: number;
  recipientId?: string;
  verificationRequestId?: string;
  ussdType?: string;
}): Promise<{
  ok: true;
  reference: string;
  channel: 'bank_transfer' | 'ussd';
  status: string;
  amountKobo: number;
  bankName: string;
  accountNumber: string;
  accountName: string;
  expiresAt: string;
  ussdCode: string;
  displayText: string;
} | { ok: false; error: string }> {
  const res = await apiJson<{
    reference: string;
    channel: 'bank_transfer' | 'ussd';
    status: string;
    amount_kobo: number;
    bank_name: string;
    account_number: string;
    account_name: string;
    expires_at: string;
    ussd_code: string;
    display_text: string;
  }>('/v1/payments/direct-charge', {
    method: 'POST',
    body: JSON.stringify({ ...params, source: 'web' }),
  });
  if (!res.ok) return res;
  return {
    ok: true,
    reference: res.data.reference,
    channel: res.data.channel,
    status: res.data.status,
    amountKobo: Number(res.data.amount_kobo || 0),
    bankName: String(res.data.bank_name || ''),
    accountNumber: String(res.data.account_number || ''),
    accountName: String(res.data.account_name || ''),
    expiresAt: String(res.data.expires_at || ''),
    ussdCode: String(res.data.ussd_code || ''),
    displayText: String(res.data.display_text || ''),
  };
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
    return { ok: false, error: 'Checkout is temporarily unavailable. Please try again.' };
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

export async function submitWithdrawalRemote(payoutAccountId: string, amountKobo: number): Promise<{ ok: boolean; status?: string; error?: string }> {
  const res = await apiJson('/v1/payouts/withdraw', {
    method: 'POST',
    body: JSON.stringify({ payoutAccountId, amountKobo }),
  });
  if (!res.ok) return { ok: false, error: res.error };
  const st = (res.data as { request?: { status?: string } } | undefined)?.request?.status;
  return { ok: true, status: st };
}

// ─── v42: Bank-Transfer Deposits, DVA, PIN, P2P Send, Tips & Creator Subscriptions ─
export interface DirectDepositCharge {
  reference: string;
  channel: 'bank_transfer' | 'ussd';
  status: string;
  amount_kobo: number;
  bank_name?: string;
  account_number?: string;
  account_name?: string;
  expires_at?: string;
  ussd_code?: string;
  display_text?: string;
}

export async function chargeWalletDeposit(params: {
  amountKobo: number;
  channel: 'bank_transfer' | 'ussd';
  ussdType?: string;
}): Promise<{ ok: true; charge: DirectDepositCharge } | { ok: false; error: string }> {
  const res = await apiJson<DirectDepositCharge>('/v1/wallet/deposit/charge', {
    method: 'POST',
    body: JSON.stringify({ ...params, source: 'web' }),
  });
  if (!res.ok) return res;
  return { ok: true, charge: res.data };
}

export async function initializeWalletDeposit(amountKobo: number): Promise<
  { ok: true; reference: string; authorizationUrl: string } | { ok: false; error: string }
> {
  const res = await apiJson<{ reference: string; authorization_url: string }>('/v1/wallet/deposit/initialize', {
    method: 'POST',
    body: JSON.stringify({ amountKobo, source: 'web', callbackUrl: `${window.location.origin}/` }),
  });
  if (!res.ok) return res;
  if (!res.data.authorization_url) return { ok: false, error: 'Deposit checkout is temporarily unavailable. Please try again.' };
  return { ok: true, reference: res.data.reference, authorizationUrl: res.data.authorization_url };
}

export async function requestVirtualAccount(params: {
  firstName: string;
  lastName: string;
  phone: string;
}): Promise<{ ok: boolean; available?: boolean; virtualAccount?: VirtualAccount | null; message?: string; error?: string }> {
  const res = await apiJson<{ available?: boolean; virtual_account?: VirtualAccount | null; message?: string }>(
    '/v1/wallet/virtual-account/request',
    { method: 'POST', body: JSON.stringify(params) },
  );
  if (!res.ok) return { ok: false, error: res.error };
  return {
    ok: true,
    available: Boolean(res.data.available),
    virtualAccount: res.data.virtual_account || null,
    message: res.data.message,
  };
}

export async function setWalletPinRemote(pin: string, currentPin?: string): Promise<{ ok: boolean; error?: string }> {
  const { error } = await supabase.rpc('set_wallet_pin', {
    p_pin: pin,
    p_current_pin: currentPin || null,
  });
  return error ? { ok: false, error: friendlyError(error, 'Could not update your wallet PIN.') } : { ok: true };
}

export async function sendWalletP2PRemote(params: {
  recipientHandle: string;
  amountKobo: number;
  note?: string;
  pin: string;
  conversationId?: string;
}): Promise<{ ok: boolean; reference?: string; conversationId?: string; error?: string }> {
  const { data, error } = await supabase.rpc('send_wallet_p2p', {
    p_recipient_handle: params.recipientHandle,
    p_amount_kobo: Math.floor(params.amountKobo),
    p_note: params.note || '',
    p_pin: params.pin,
    p_conversation_id: params.conversationId || null,
  });
  if (error) return { ok: false, error: friendlyError(error, 'Could not complete transfer.') };
  const obj = (data || {}) as Record<string, any>;
  return { ok: true, reference: obj.reference, conversationId: obj.conversation_id };
}

export async function tipCreatorFromWalletRemote(params: {
  creatorId: string;
  amountKobo: number;
  note?: string;
  postId?: string;
  pin: string;
}): Promise<{ ok: boolean; error?: string }> {
  const { error } = await supabase.rpc('tip_creator_from_wallet', {
    p_creator_id: params.creatorId,
    p_amount_kobo: Math.floor(params.amountKobo),
    p_note: params.note || '',
    p_post_id: params.postId || null,
    p_pin: params.pin,
  });
  return error ? { ok: false, error: friendlyError(error, 'Could not send tip.') } : { ok: true };
}

export async function getCreatorMonetizationPublic(handle: string): Promise<CreatorPublicMonetization | null> {
  const clean = handle.replace(/^@+/, '').trim();
  if (!clean) return null;
  const { data, error } = await supabase.rpc('get_creator_monetization_public', { p_handle: clean });
  if (error || !data || typeof data !== 'object' || (data as any).ok === false) return null;
  return data as CreatorPublicMonetization;
}

export async function upsertMyCreatorSubPlan(params: {
  enabled: boolean;
  title: string;
  description: string;
  monthlyPriceKobo: number;
  perks: string[];
}): Promise<{ ok: boolean; error?: string }> {
  const { error } = await supabase.rpc('upsert_my_creator_subscription_plan', {
    p_enabled: params.enabled,
    p_title: params.title,
    p_description: params.description,
    p_monthly_price_kobo: Math.floor(params.monthlyPriceKobo),
    p_perks: params.perks,
  });
  return error ? { ok: false, error: friendlyError(error, 'Could not save subscription plan.') } : { ok: true };
}

export async function listMyCreatorSubscribers(): Promise<Array<{
  id: string;
  subscriber_id: string;
  handle: string;
  display_name: string;
  avatar_url?: string;
  plan_price_kobo: number;
  provider: string;
  expires_at: string;
}>> {
  const { data, error } = await supabase.rpc('list_my_creator_subscribers');
  if (error || !Array.isArray(data)) return [];
  return data as any;
}

export async function subscribeToCreatorWallet(creatorId: string, pin: string): Promise<{ ok: boolean; error?: string }> {
  const { error } = await supabase.rpc('subscribe_to_creator_from_wallet', {
    p_creator_id: creatorId,
    p_pin: pin,
  });
  return error ? { ok: false, error: friendlyError(error, 'Could not subscribe.') } : { ok: true };
}

export async function payKruzPremiumWallet(planId: string, billingCycle: 'monthly' | 'annual', pin: string): Promise<{ ok: boolean; error?: string }> {
  const { error } = await supabase.rpc('pay_kruz_premium_from_wallet', {
    p_plan_id: planId,
    p_billing_cycle: billingCycle,
    p_pin: pin,
  });
  return error ? { ok: false, error: friendlyError(error, 'Wallet payment failed.') } : { ok: true };
}
