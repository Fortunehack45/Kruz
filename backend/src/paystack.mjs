import crypto from 'node:crypto';

const PAYSTACK_BASE = 'https://api.paystack.co';

// Single source of truth for Kruz NGN pricing in integer kobo (100 kobo = 1.00 NGN).
// Matches PremiumPage.tsx & PremiumScreen.kt exactly.
export const PLAN_PRICING_KOBO = {
  premium: {
    monthly: 4500 * 100,
    annual: 3780 * 12 * 100,
  },
  premium_pro: {
    monthly: 12500 * 100,
    annual: 10500 * 12 * 100,
  },
  org_starter: {
    monthly: 28000 * 100,
    annual: 23500 * 12 * 100,
  },
  org_growth: {
    monthly: 75000 * 100,
    annual: 63000 * 12 * 100,
  },
  org_scale: {
    monthly: 195000 * 100,
    annual: 163800 * 12 * 100,
  },
};

export const MIN_TIP_KOBO = 200 * 100;       // ₦200
export const MAX_TIP_KOBO = 500000 * 100;    // ₦500,000
export const MIN_DEPOSIT_KOBO = 200 * 100;   // ₦200
export const MAX_DEPOSIT_KOBO = 1000000 * 100; // ₦1,000,000

function getSecretKey() {
  return String(process.env.PAYSTACK_SECRET_KEY || '').trim();
}

export function isPaystackConfigured() {
  const k = getSecretKey();
  return k.startsWith('sk_test_') || k.startsWith('sk_live_');
}

export function getPaystackPublicKey() {
  return String(process.env.PAYSTACK_PUBLIC_KEY || '').trim();
}

/**
 * Exact Paystack Nigeria transfer fee + NTA stamp duty in integer kobo.
 * Matches formal/KruzEconomy.lean KruzMonetization & Postgres private.calc_withdrawal_fees_kobo.
 */
export function calcWithdrawalFeesKobo(amountKobo) {
  const amt = Math.max(0, Math.floor(Number(amountKobo) || 0));
  const transferFeeKobo = amt <= 500_000 ? 1_000 : amt <= 5_000_000 ? 2_500 : 5_000;
  const stampDutyKobo = amt >= 1_000_000 ? 5_000 : 0;
  const netKobo = Math.max(0, amt - transferFeeKobo - stampDutyKobo);
  return { transferFeeKobo, stampDutyKobo, netKobo };
}

/**
 * Resolves exact server-side kobo price for subscription/org plan purchases.
 * Returns null if plan/cycle is invalid.
 */
export function resolvePlanAmountKobo(planId, billingCycle) {
  const plan = PLAN_PRICING_KOBO[String(planId || '').trim()];
  if (!plan) return null;
  const cycle = billingCycle === 'annual' ? 'annual' : 'monthly';
  return { amountKobo: plan[cycle], billingCycle: cycle };
}

/**
 * Verifies Paystack webhook `x-paystack-signature` using HMAC-SHA512 & timingSafeEqual.
 */
export function verifyPaystackSignature(rawBuffer, signatureHeader, secretOverride) {
  const secret = secretOverride !== undefined ? String(secretOverride || '').trim() : getSecretKey();
  if (!secret || !rawBuffer || !signatureHeader) return false;
  const sigHex = String(signatureHeader).trim().toLowerCase();
  if (!/^[0-9a-f]{128}$/.test(sigHex)) return false;
  const expected = crypto.createHmac('sha512', secret).update(rawBuffer).digest();
  const received = Buffer.from(sigHex, 'hex');
  if (expected.length !== received.length) return false;
  return crypto.timingSafeEqual(expected, received);
}

async function paystackRequest(method, path, body) {
  const secret = getSecretKey();
  if (!secret) {
    return { ok: false, status: 503, error: 'Paystack is not configured on this server (set PAYSTACK_SECRET_KEY).' };
  }
  const res = await fetch(`${PAYSTACK_BASE}${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${secret}`,
      'Content-Type': 'application/json',
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
    signal: AbortSignal.timeout(5000),
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || json.status === false) {
    return { ok: false, status: res.status || 400, error: json.message || `Paystack error (${res.status})`, raw: json };
  }
  return { ok: true, status: res.status, data: json.data };
}

export async function initializeTransaction({ email, amountKobo, reference, callbackUrl, channels, metadata }) {
  return paystackRequest('POST', '/transaction/initialize', {
    email: String(email || '').trim(),
    amount: Math.floor(amountKobo),
    currency: 'NGN',
    reference,
    ...(Array.isArray(channels) && channels.length > 0 ? { channels } : {}),
    ...(callbackUrl ? { callback_url: callbackUrl } : {}),
    metadata: metadata || {},
  });
}

export async function chargeBankTransfer({ email, amountKobo, reference, expiresAtIso, metadata }) {
  const expiresAt = expiresAtIso || new Date(Date.now() + 30 * 60 * 1000).toISOString();
  return paystackRequest('POST', '/charge', {
    email: String(email || '').trim(),
    amount: Math.floor(amountKobo),
    currency: 'NGN',
    reference,
    bank_transfer: { account_expires_at: expiresAt },
    metadata: metadata || {},
  });
}

export async function chargeUssd({ email, amountKobo, reference, ussdType, metadata }) {
  const allowed = new Set(['737', '919', '822', '966']);
  const code = String(ussdType || '').trim();
  if (!allowed.has(code)) {
    return { ok: false, status: 400, error: 'Choose a supported USSD bank (GTBank 737, UBA 919, Sterling 822, or Zenith 966).' };
  }
  return paystackRequest('POST', '/charge', {
    email: String(email || '').trim(),
    amount: Math.floor(amountKobo),
    currency: 'NGN',
    reference,
    ussd: { type: code },
    metadata: metadata || {},
  });
}

export async function createOrUpdateCustomer({ email, firstName, lastName, phone }) {
  return paystackRequest('POST', '/customer', {
    email: String(email || '').trim(),
    first_name: String(firstName || 'Kruz').trim().slice(0, 60),
    last_name: String(lastName || 'User').trim().slice(0, 60),
    ...(phone ? { phone: String(phone).trim() } : {}),
  });
}

export async function createDedicatedVirtualAccount({ customerCode, preferredBank = 'titan-paystack' }) {
  return paystackRequest('POST', '/dedicated_account', {
    customer: String(customerCode || '').trim(),
    preferred_bank: String(preferredBank || 'titan-paystack').trim(),
  });
}

export async function fetchDedicatedVirtualAccount(dvaId) {
  return paystackRequest('GET', `/dedicated_account/${encodeURIComponent(String(dvaId || ''))}`);
}

export async function verifyTransaction(reference) {
  return paystackRequest('GET', `/transaction/verify/${encodeURIComponent(String(reference || '').trim())}`);
}

let cachedBanks = null;
let cachedBanksAt = 0;

export async function listNigerianBanks() {
  if (cachedBanks && Date.now() - cachedBanksAt < 3600_000) {
    return { ok: true, data: cachedBanks };
  }
  const res = await paystackRequest('GET', '/bank?country=nigeria&use_cursor=false&perPage=100');
  if (!res.ok || !Array.isArray(res.data)) return res;
  const normalized = res.data
    .filter((b) => b && b.code && b.name && b.active !== false)
    .map((b) => ({ code: String(b.code), name: String(b.name), slug: String(b.slug || '') }))
    .sort((a, b) => a.name.localeCompare(b.name));
  cachedBanks = normalized;
  cachedBanksAt = Date.now();
  return { ok: true, data: normalized };
}

export async function resolveBankAccount(accountNumber, bankCode) {
  const acct = String(accountNumber || '').replace(/\D/g, '');
  const code = String(bankCode || '').trim();
  if (!/^[0-9]{10}$/.test(acct) || !code) {
    return { ok: false, status: 400, error: 'Enter a valid 10-digit NUBAN account number and bank.' };
  }
  return paystackRequest(
    'GET',
    `/bank/resolve?account_number=${encodeURIComponent(acct)}&bank_code=${encodeURIComponent(code)}`,
  );
}

export async function createTransferRecipient({ name, accountNumber, bankCode }) {
  return paystackRequest('POST', '/transferrecipient', {
    type: 'nuban',
    name: String(name || '').trim(),
    account_number: String(accountNumber || '').replace(/\D/g, ''),
    bank_code: String(bankCode || '').trim(),
    currency: 'NGN',
  });
}

export async function initiateTransfer({ amountKobo, recipientCode, reference, reason }) {
  return paystackRequest('POST', '/transfer', {
    source: 'balance',
    amount: Math.floor(amountKobo),
    recipient: String(recipientCode || '').trim(),
    reference: String(reference || '').trim(),
    reason: String(reason || 'Kruz Creator Payout').slice(0, 100),
  });
}
