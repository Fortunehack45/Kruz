import { useEffect, useState } from 'react';
import { Bank, Check, CheckCircle, Copy, Crown, Lock, PaperPlaneTilt, ShieldCheck, X } from '@phosphor-icons/react';
import {
  chargeWalletDeposit,
  type DirectDepositCharge,
  formatNgn,
  formatNgnCompact,
  initializePaystackCheckout,
  initializeWalletDeposit,
  requestVirtualAccount,
  sendWalletP2PRemote,
  setWalletPinRemote,
  subscribeToCreatorWallet,
  tipCreatorFromWalletRemote,
  verifyPaystackPayment,
} from '../services/monetizationApi';
import type { CreatorSubscriptionPlan, VirtualAccount } from '../types';

const DEPOSIT_PRESETS = [1000, 2500, 5000, 10000, 25000];
const P2P_PRESETS = [500, 1000, 2500, 5000, 10000];
const TIP_PRESETS = [200, 500, 1000, 2500, 5000];

export function SetWalletPinModal({
  hasPin,
  onSuccess,
  onClose,
  onToast,
}: {
  hasPin: boolean;
  onSuccess: () => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}) {
  const [currentPin, setCurrentPin] = useState('');
  const [pin, setPin] = useState('');
  const [confirmPin, setConfirmPin] = useState('');
  const [busy, setBusy] = useState(false);

  const handleSave = async () => {
    if (!/^[0-9]{4}$/.test(pin)) { onToast('Enter a 4-digit PIN'); return; }
    if (pin !== confirmPin) { onToast('PINs do not match'); return; }
    if (hasPin && !/^[0-9]{4}$/.test(currentPin)) { onToast('Enter your current 4-digit PIN'); return; }
    setBusy(true);
    const res = await setWalletPinRemote(pin, hasPin ? currentPin : undefined);
    setBusy(false);
    if (!res.ok) { onToast(res.error || 'Could not save PIN'); return; }
    onToast(hasPin ? 'Wallet PIN updated' : '4-digit Wallet PIN set!');
    onSuccess();
    onClose();
  };

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet-card" onClick={(e) => e.stopPropagation()} style={{ maxWidth: 400, width: '92%', padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <strong style={{ fontSize: 16, display: 'inline-flex', alignItems: 'center', gap: 7 }}>
            <Lock size={17} weight="fill" color="var(--brand)" /> {hasPin ? 'Change Wallet PIN' : 'Set 4-Digit Wallet PIN'}
          </strong>
          <button className="top-circle-btn" onClick={onClose}><X size={16} weight="bold" /></button>
        </div>
        <p style={{ margin: 0, fontSize: 12.5, color: 'var(--ink-secondary)', lineHeight: 1.45 }}>
          Your PIN protects instant P2P transfers, creator tips, and subscriptions from your Cash Wallet.
        </p>
        {hasPin && (
          <input
            type="password"
            inputMode="numeric"
            maxLength={4}
            placeholder="Current 4-digit PIN"
            value={currentPin}
            onChange={(e) => setCurrentPin(e.target.value.replace(/\D/g, '').slice(0, 4))}
            style={{ height: 44, padding: '0 14px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 16, letterSpacing: 6, textAlign: 'center' }}
          />
        )}
        <input
          type="password"
          inputMode="numeric"
          maxLength={4}
          placeholder="New 4-digit PIN"
          value={pin}
          onChange={(e) => setPin(e.target.value.replace(/\D/g, '').slice(0, 4))}
          style={{ height: 44, padding: '0 14px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 16, letterSpacing: 6, textAlign: 'center' }}
        />
        <input
          type="password"
          inputMode="numeric"
          maxLength={4}
          placeholder="Confirm 4-digit PIN"
          value={confirmPin}
          onChange={(e) => setConfirmPin(e.target.value.replace(/\D/g, '').slice(0, 4))}
          style={{ height: 44, padding: '0 14px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 16, letterSpacing: 6, textAlign: 'center' }}
        />
        <button className="btn-primary" disabled={busy || pin.length !== 4} onClick={() => void handleSave()} style={{ justifyContent: 'center' }}>
          {busy ? 'Saving...' : 'Save Wallet PIN'}
        </button>
      </div>
    </div>
  );
}

const USSD_BANKS = [
  { code: '737', label: 'GTBank *737#' },
  { code: '919', label: 'UBA *919#' },
  { code: '966', label: 'Zenith *966#' },
  { code: '822', label: 'Sterling *822#' },
];

export function DepositModal({
  virtualAccount,
  onVirtualAccountCreated,
  onClose,
  onToast,
}: {
  virtualAccount?: VirtualAccount | null;
  onVirtualAccountCreated: () => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}) {
  const [mode, setMode] = useState<'transfer' | 'ussd' | 'account'>(virtualAccount ? 'account' : 'transfer');
  const [amountNgn, setAmountNgn] = useState('5000');
  const [ussdType, setUssdType] = useState('737');
  const [firstName, setFirstName] = useState('');
  const [lastName, setLastName] = useState('');
  const [phone, setPhone] = useState('');
  const [busy, setBusy] = useState(false);
  const [checking, setChecking] = useState(false);
  const [dvaMsg, setDvaMsg] = useState('');
  const [copied, setCopied] = useState(false);
  const [activeCharge, setActiveCharge] = useState<DirectDepositCharge | null>(null);
  const [confirmed, setConfirmed] = useState(false);
  const [remainingSec, setRemainingSec] = useState(0);

  useEffect(() => {
    if (!activeCharge || confirmed) return;
    const expMs = activeCharge.expires_at ? Date.parse(activeCharge.expires_at) : Date.now() + 30 * 60 * 1000;
    let ticks = 0;
    const timer = window.setInterval(async () => {
      setRemainingSec(Math.max(0, Math.floor((expMs - Date.now()) / 1000)));
      ticks += 1;
      if (ticks % 5 === 0) {
        const res = await verifyPaystackPayment(activeCharge.reference);
        if (res.ok && res.status === 'success') {
          setConfirmed(true);
          onToast(`Deposit confirmed! ${formatNgnCompact(activeCharge.amount_kobo)} credited.`);
          onVirtualAccountCreated();
        }
      }
    }, 1000);
    setRemainingSec(Math.max(0, Math.floor((expMs - Date.now()) / 1000)));
    return () => window.clearInterval(timer);
  }, [activeCharge, confirmed, onToast, onVirtualAccountCreated]);

  const handleGenerateCharge = async () => {
    const kobo = Math.floor((Number(amountNgn) || 0) * 100);
    if (kobo < 20_000 || kobo > 100_000_000) {
      onToast('Deposit must be between ₦200 and ₦1,000,000');
      return;
    }
    setBusy(true);
    const res = await chargeWalletDeposit({
      amountKobo: kobo,
      channel: mode === 'ussd' ? 'ussd' : 'bank_transfer',
      ussdType: mode === 'ussd' ? ussdType : undefined,
    });
    setBusy(false);
    if (!res.ok) { onToast(res.error || 'Could not generate payment details'); return; }
    if (!res.charge.account_number && !res.charge.ussd_code) {
      onToast(res.charge.display_text || 'Payment channel unavailable right now.');
      return;
    }
    setActiveCharge(res.charge);
  };

  const handleVerifyNow = async () => {
    if (!activeCharge) return;
    setChecking(true);
    const res = await verifyPaystackPayment(activeCharge.reference);
    setChecking(false);
    if (res.ok && res.status === 'success') {
      setConfirmed(true);
      onToast(`Deposit confirmed! ${formatNgnCompact(activeCharge.amount_kobo)} credited.`);
      onVirtualAccountCreated();
    } else {
      onToast('Not received yet — we will keep checking automatically.');
    }
  };

  const handleCardFallback = async () => {
    const kobo = Math.floor((Number(amountNgn) || 0) * 100);
    if (kobo < 20_000 || kobo > 100_000_000) {
      onToast('Deposit must be between ₦200 and ₦1,000,000');
      return;
    }
    setBusy(true);
    const res = await initializeWalletDeposit(kobo);
    setBusy(false);
    if (!res.ok) { onToast(res.error || 'Could not start card checkout'); return; }
    window.location.assign(res.authorizationUrl);
  };

  const handleRequestDva = async () => {
    if (!firstName.trim() || !lastName.trim() || !phone.trim()) {
      onToast('Enter your legal first name, last name, and phone number');
      return;
    }
    setBusy(true);
    const res = await requestVirtualAccount({ firstName: firstName.trim(), lastName: lastName.trim(), phone: phone.trim() });
    setBusy(false);
    if (!res.ok) { onToast(res.error || 'Could not request bank account'); return; }
    if (res.available && res.virtualAccount) {
      onToast('Dedicated bank transfer account activated!');
      onVirtualAccountCreated();
    } else {
      setDvaMsg(res.message || 'Use Bank Transfer right now while DVA is being activated.');
      setMode('transfer');
    }
  };

  const copyValue = (val: string, label: string) => {
    if (!val) return;
    navigator.clipboard?.writeText(val).catch(() => {});
    setCopied(true);
    onToast(`${label} copied`);
    window.setTimeout(() => setCopied(false), 1800);
  };

  const fmtTimer = (s: number) => `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet-card" onClick={(e) => e.stopPropagation()} style={{ maxWidth: 440, width: '92%', padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <strong style={{ fontSize: 16, display: 'inline-flex', alignItems: 'center', gap: 7 }}>
            <Bank size={18} weight="fill" color="var(--brand)" /> Add Money (NGN)
          </strong>
          <button className="top-circle-btn" onClick={onClose}><X size={16} weight="bold" /></button>
        </div>

        {confirmed && activeCharge ? (
          <>
            <div style={{ padding: 20, borderRadius: 18, background: 'rgba(16,185,129,0.14)', textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 8 }}>
              <CheckCircle size={40} weight="fill" color="var(--emerald)" />
              <strong style={{ fontSize: 17 }}>Deposit Confirmed</strong>
              <span style={{ fontSize: 13, color: 'var(--ink-secondary)' }}>
                {formatNgnCompact(activeCharge.amount_kobo)} has been added to your Cash Wallet.
              </span>
            </div>
            <button className="btn-primary" onClick={onClose} style={{ justifyContent: 'center' }}>Done</button>
          </>
        ) : activeCharge ? (
          <>
            {activeCharge.channel === 'ussd' ? (
              <div style={{ padding: 15, borderRadius: 16, background: 'var(--bg-subtle)', display: 'flex', flexDirection: 'column', gap: 8 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <span style={{ fontSize: 10.5, fontWeight: 700, color: 'var(--ink-muted)' }}>DIAL THIS USSD CODE</span>
                  <strong style={{ fontSize: 13, color: 'var(--brand)' }}>{formatNgnCompact(activeCharge.amount_kobo)}</strong>
                </div>
                <strong style={{ fontSize: 21, letterSpacing: '0.02em' }}>{activeCharge.ussd_code || activeCharge.display_text}</strong>
                {activeCharge.display_text && <span style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>{activeCharge.display_text}</span>}
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
                  <button className="btn-secondary" style={{ justifyContent: 'center', padding: '8px 12px', fontSize: 12.5 }} onClick={() => copyValue(activeCharge.ussd_code || activeCharge.display_text || '', 'USSD code')}>
                    {copied ? <Check size={14} weight="bold" /> : <Copy size={14} />} {copied ? 'Copied' : 'Copy Code'}
                  </button>
                  {activeCharge.ussd_code && (
                    <a
                      href={`tel:${encodeURIComponent(activeCharge.ussd_code)}`}
                      className="btn-primary"
                      style={{ justifyContent: 'center', padding: '8px 12px', fontSize: 12.5, textDecoration: 'none', background: 'var(--brand)', color: '#fff' }}
                    >
                      Dial Now
                    </a>
                  )}
                </div>
              </div>
            ) : (
              <div style={{ padding: 15, borderRadius: 16, background: 'var(--bg-subtle)', display: 'flex', flexDirection: 'column', gap: 7 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <span style={{ fontSize: 10.5, fontWeight: 700, color: 'var(--ink-muted)' }}>TRANSFER EXACT AMOUNT</span>
                  <span style={{ fontSize: 11.5, fontWeight: 700, color: 'var(--brand)', fontVariantNumeric: 'tabular-nums' }}>Expires {fmtTimer(remainingSec)}</span>
                </div>
                <strong style={{ fontSize: 24, fontVariantNumeric: 'tabular-nums' }}>{formatNgnCompact(activeCharge.amount_kobo)}</strong>
                <span style={{ fontSize: 13, fontWeight: 600, color: 'var(--ink-secondary)' }}>{activeCharge.bank_name || 'Bank Transfer'}</span>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <strong style={{ fontSize: 22, letterSpacing: '0.04em', fontVariantNumeric: 'tabular-nums' }}>{activeCharge.account_number}</strong>
                  <button
                    onClick={() => copyValue(activeCharge.account_number || '', 'Account number')}
                    style={{ padding: '6px 13px', borderRadius: 99, border: 'none', background: 'var(--brand)', color: '#fff', fontSize: 12, fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 5, cursor: 'pointer' }}
                  >
                    {copied ? <Check size={13} weight="bold" /> : <Copy size={13} />} {copied ? 'Copied' : 'Copy'}
                  </button>
                </div>
                {activeCharge.account_name && <span style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>Account name: <strong>{activeCharge.account_name}</strong></span>}
                <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>Waiting for bank confirmation…</span>
              </div>
            )}
            <button className="btn-primary" disabled={checking} onClick={() => void handleVerifyNow()} style={{ justifyContent: 'center' }}>
              {checking ? 'Checking...' : "I've Sent the Money"}
            </button>
            <button
              type="button"
              onClick={() => setActiveCharge(null)}
              style={{ background: 'transparent', border: 'none', color: 'var(--ink-secondary)', fontSize: 12.5, fontWeight: 600, cursor: 'pointer', padding: '2px 0' }}
            >
              Change amount or method
            </button>
          </>
        ) : (
          <>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: 4, padding: 3, borderRadius: 99, background: 'var(--bg-subtle)' }}>
              {([['transfer', 'Transfer'], ['ussd', 'USSD'], ['account', 'Account']] as const).map(([id, label]) => (
                <button
                  key={id}
                  onClick={() => setMode(id)}
                  style={{ height: 34, borderRadius: 99, fontSize: 12.5, fontWeight: 700, background: mode === id ? 'var(--btn-solid-bg)' : 'transparent', color: mode === id ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)', border: 'none', cursor: 'pointer' }}
                >
                  {label}
                </button>
              ))}
            </div>

            {dvaMsg && (
              <div style={{ padding: '9px 12px', borderRadius: 12, background: 'rgba(255,90,54,0.12)', fontSize: 12, color: 'var(--ink-primary)' }}>
                {dvaMsg}
              </div>
            )}

            {(mode === 'transfer' || mode === 'ussd') ? (
              <>
                <div style={{ fontSize: 12.5, color: 'var(--ink-secondary)' }}>
                  {mode === 'transfer'
                    ? 'Get a one-time transfer account right inside Kruz. Credits immediately.'
                    : 'Choose your bank to get a USSD dial code right inside Kruz.'}
                </div>
                {mode === 'ussd' && (
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                    {USSD_BANKS.map((b) => (
                      <button
                        key={b.code}
                        onClick={() => setUssdType(b.code)}
                        style={{
                          padding: '6px 12px',
                          borderRadius: 99,
                          fontSize: 12,
                          fontWeight: 700,
                          border: 'none',
                          background: ussdType === b.code ? 'var(--brand)' : 'var(--bg-subtle)',
                          color: ussdType === b.code ? '#fff' : 'var(--ink-primary)',
                          cursor: 'pointer',
                        }}
                      >
                        {b.label}
                      </button>
                    ))}
                  </div>
                )}
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                  {DEPOSIT_PRESETS.map((n) => (
                    <button
                      key={n}
                      onClick={() => setAmountNgn(String(n))}
                      style={{
                        padding: '6px 12px',
                        borderRadius: 99,
                        fontSize: 12,
                        fontWeight: 700,
                        border: 'none',
                        background: amountNgn === String(n) ? 'rgba(255,90,54,0.16)' : 'var(--bg-subtle)',
                        color: amountNgn === String(n) ? 'var(--brand)' : 'var(--ink-primary)',
                        cursor: 'pointer',
                      }}
                    >
                      ₦{n.toLocaleString()}
                    </button>
                  ))}
                </div>
                <input
                  type="number"
                  min={200}
                  max={1000000}
                  placeholder="Amount in ₦ (min ₦200)"
                  value={amountNgn}
                  onChange={(e) => setAmountNgn(e.target.value)}
                  style={{ height: 46, padding: '0 14px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 16, fontWeight: 700 }}
                />
                <button className="btn-primary" disabled={busy} onClick={() => void handleGenerateCharge()} style={{ justifyContent: 'center' }}>
                  {busy
                    ? 'Generating...'
                    : mode === 'ussd'
                      ? `Get USSD Code · ₦${(Number(amountNgn) || 0).toLocaleString()}`
                      : `Get Transfer Account · ₦${(Number(amountNgn) || 0).toLocaleString()}`}
                </button>
                {mode === 'transfer' && (
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => void handleCardFallback()}
                    style={{ background: 'transparent', border: 'none', color: 'var(--ink-muted)', fontSize: 12, cursor: 'pointer', padding: '2px 0' }}
                  >
                    Prefer debit card? Pay securely by Card
                  </button>
                )}
              </>
            ) : virtualAccount ? (
              <div style={{ padding: 14, borderRadius: 16, background: 'var(--bg-subtle)', display: 'flex', flexDirection: 'column', gap: 8 }}>
                <div style={{ fontSize: 11.5, color: 'var(--ink-muted)', fontWeight: 700 }}>PERMANENT TRANSFER ACCOUNT</div>
                <div style={{ fontSize: 13.5, fontWeight: 700 }}>{virtualAccount.bank_name}</div>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <strong style={{ fontSize: 24, letterSpacing: '0.04em', fontVariantNumeric: 'tabular-nums' }}>{virtualAccount.account_number}</strong>
                  <button
                    style={{ padding: '6px 12px', borderRadius: 99, border: 'none', background: 'var(--brand)', color: '#fff', fontSize: 12, fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 5, cursor: 'pointer' }}
                    onClick={() => copyValue(virtualAccount.account_number, 'Account number')}
                  >
                    {copied ? <Check size={14} weight="bold" /> : <Copy size={14} />} {copied ? 'Copied' : 'Copy'}
                  </button>
                </div>
                <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>Account name: <strong>{virtualAccount.account_name}</strong></div>
                <div style={{ fontSize: 11.5, color: 'var(--emerald)', display: 'inline-flex', alignItems: 'center', gap: 5 }}>
                  <ShieldCheck size={14} weight="fill" /> Transfers from any Nigerian bank auto-credit your wallet.
                </div>
              </div>
            ) : (
              <>
                <p style={{ margin: 0, fontSize: 12.5, color: 'var(--ink-secondary)', lineHeight: 1.45 }}>
                  Generate your permanent Paystack-Titan / Wema Bank account number for one-tap transfers anytime.
                </p>
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
                  <input placeholder="First name" value={firstName} onChange={(e) => setFirstName(e.target.value)} style={{ height: 42, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)' }} />
                  <input placeholder="Last name" value={lastName} onChange={(e) => setLastName(e.target.value)} style={{ height: 42, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)' }} />
                </div>
                <input placeholder="Phone number (e.g. 08012345678)" value={phone} onChange={(e) => setPhone(e.target.value)} style={{ height: 42, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)' }} />
                <button className="btn-primary" disabled={busy} onClick={() => void handleRequestDva()} style={{ justifyContent: 'center' }}>
                  {busy ? 'Creating account...' : 'Activate Permanent Account'}
                </button>
              </>
            )}
          </>
        )}
      </div>
    </div>
  );
}

export function SendMoneyModal({
  initialHandle = '',
  conversationId,
  availableKobo,
  hasPin,
  onNeedPin,
  onSuccess,
  onClose,
  onToast,
}: {
  initialHandle?: string;
  conversationId?: string;
  availableKobo: number;
  hasPin: boolean;
  onNeedPin: () => void;
  onSuccess: () => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}) {
  const [handle, setHandle] = useState(initialHandle.replace(/^@+/, ''));
  const [amountNgn, setAmountNgn] = useState('1000');
  const [note, setNote] = useState('');
  const [pin, setPin] = useState('');
  const [busy, setBusy] = useState(false);

  const kobo = Math.floor((Number(amountNgn) || 0) * 100);

  const handleSend = async () => {
    if (!hasPin) { onNeedPin(); return; }
    if (!handle.trim()) { onToast('Enter recipient @username'); return; }
    if (kobo < 10_000) { onToast('Minimum transfer is ₦100'); return; }
    if (kobo > availableKobo) { onToast('Insufficient Cash Wallet balance'); return; }
    if (pin.length !== 4) { onToast('Enter your 4-digit Wallet PIN'); return; }
    setBusy(true);
    const res = await sendWalletP2PRemote({
      recipientHandle: handle.trim(),
      amountKobo: kobo,
      note: note.trim(),
      pin,
      conversationId,
    });
    setBusy(false);
    if (!res.ok) { onToast(res.error || 'Transfer failed'); return; }
    onToast(`Sent ${formatNgnCompact(kobo)} to @${handle.trim()}!`);
    onSuccess();
    onClose();
  };

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet-card" onClick={(e) => e.stopPropagation()} style={{ maxWidth: 420, width: '92%', padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <strong style={{ fontSize: 16, display: 'inline-flex', alignItems: 'center', gap: 7 }}>
            <PaperPlaneTilt size={17} weight="fill" color="var(--brand)" /> Send Money (Free)
          </strong>
          <button className="top-circle-btn" onClick={onClose}><X size={16} weight="bold" /></button>
        </div>
        <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
          Available: <strong style={{ color: 'var(--emerald)' }}>{formatNgn(availableKobo)}</strong> · Instant · ₦0 fee
        </div>
        <input
          placeholder="Recipient @username"
          value={handle}
          onChange={(e) => setHandle(e.target.value.replace(/^@+/, ''))}
          style={{ height: 42, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)' }}
        />
        <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
          {P2P_PRESETS.map((n) => (
            <button key={n} onClick={() => setAmountNgn(String(n))} style={{ padding: '5px 11px', borderRadius: 99, fontSize: 12, fontWeight: 700, background: amountNgn === String(n) ? 'rgba(255,90,54,0.16)' : 'var(--bg-subtle)', color: amountNgn === String(n) ? 'var(--brand)' : 'var(--ink-primary)', border: `1px solid ${amountNgn === String(n) ? 'var(--brand)' : 'var(--border-hairline)'}` }}>
              ₦{n.toLocaleString()}
            </button>
          ))}
        </div>
        <input type="number" min={100} placeholder="Amount in ₦" value={amountNgn} onChange={(e) => setAmountNgn(e.target.value)} style={{ height: 44, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 16, fontWeight: 700 }} />
        <input placeholder="Note (optional)" maxLength={120} value={note} onChange={(e) => setNote(e.target.value)} style={{ height: 40, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 13 }} />
        {!hasPin ? (
          <button className="btn-secondary" onClick={onNeedPin} style={{ justifyContent: 'center' }}>Set 4-Digit Wallet PIN First</button>
        ) : (
          <input type="password" inputMode="numeric" maxLength={4} placeholder="4-digit Wallet PIN" value={pin} onChange={(e) => setPin(e.target.value.replace(/\D/g, '').slice(0, 4))} style={{ height: 44, padding: '0 14px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 16, letterSpacing: 6, textAlign: 'center' }} />
        )}
        <button className="btn-primary" disabled={busy || !hasPin || pin.length !== 4 || kobo < 10_000} onClick={() => void handleSend()} style={{ justifyContent: 'center' }}>
          {busy ? 'Sending...' : `Send ${formatNgnCompact(kobo)}`}
        </button>
      </div>
    </div>
  );
}

export function TipCreatorModal({
  creatorId,
  creatorHandle,
  postId,
  availableKobo,
  hasPin,
  onNeedPin,
  onSuccess,
  onClose,
  onToast,
}: {
  creatorId: string;
  creatorHandle: string;
  postId?: string;
  availableKobo: number;
  hasPin: boolean;
  onNeedPin: () => void;
  onSuccess: () => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}) {
  const [method, setMethod] = useState<'wallet' | 'paystack'>(availableKobo >= 20_000 ? 'wallet' : 'paystack');
  const [amountNgn, setAmountNgn] = useState('500');
  const [note, setNote] = useState('');
  const [pin, setPin] = useState('');
  const [busy, setBusy] = useState(false);

  const kobo = Math.floor((Number(amountNgn) || 0) * 100);

  const handleTip = async () => {
    if (kobo < 20_000 || kobo > 50_000_000) { onToast('Tip must be between ₦200 and ₦500,000'); return; }
    if (method === 'wallet') {
      if (!hasPin) { onNeedPin(); return; }
      if (kobo > availableKobo) { onToast('Insufficient Cash Wallet balance'); return; }
      if (pin.length !== 4) { onToast('Enter your 4-digit Wallet PIN'); return; }
      setBusy(true);
      const res = await tipCreatorFromWalletRemote({ creatorId, amountKobo: kobo, note: note.trim(), postId, pin });
      setBusy(false);
      if (!res.ok) { onToast(res.error || 'Could not send tip'); return; }
      onToast(`Tipped @${creatorHandle} ${formatNgnCompact(kobo)}!`);
      onSuccess();
      onClose();
    } else {
      setBusy(true);
      const res = await initializePaystackCheckout({ kind: 'creator_tip', recipientId: creatorId, amountKobo: kobo });
      setBusy(false);
      if (!res.ok) { onToast(res.error || 'Could not open Paystack'); return; }
      window.location.assign(res.authorizationUrl);
    }
  };

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet-card" onClick={(e) => e.stopPropagation()} style={{ maxWidth: 420, width: '92%', padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <strong style={{ fontSize: 16 }}>Tip @{creatorHandle}</strong>
          <button className="top-circle-btn" onClick={onClose}><X size={16} weight="bold" /></button>
        </div>
        <div style={{ fontSize: 12, color: 'var(--ink-secondary)' }}>Creator keeps 95% (5% platform fee).</div>
        <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
          {TIP_PRESETS.map((n) => (
            <button key={n} onClick={() => setAmountNgn(String(n))} style={{ padding: '5px 11px', borderRadius: 99, fontSize: 12, fontWeight: 700, background: amountNgn === String(n) ? 'rgba(255,90,54,0.16)' : 'var(--bg-subtle)', color: amountNgn === String(n) ? 'var(--brand)' : 'var(--ink-primary)', border: `1px solid ${amountNgn === String(n) ? 'var(--brand)' : 'var(--border-hairline)'}` }}>
              ₦{n.toLocaleString()}
            </button>
          ))}
        </div>
        <input type="number" min={200} value={amountNgn} onChange={(e) => setAmountNgn(e.target.value)} style={{ height: 44, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 16, fontWeight: 700 }} />
        <input placeholder="Say something nice (optional)" value={note} onChange={(e) => setNote(e.target.value)} style={{ height: 40, padding: '0 12px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 13 }} />
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 4, padding: 3, borderRadius: 99, background: 'var(--bg-subtle)' }}>
          <button onClick={() => setMethod('wallet')} style={{ height: 34, borderRadius: 99, fontSize: 12, fontWeight: 700, background: method === 'wallet' ? 'var(--btn-solid-bg)' : 'transparent', color: method === 'wallet' ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)' }}>
            Wallet ({formatNgnCompact(availableKobo)})
          </button>
          <button onClick={() => setMethod('paystack')} style={{ height: 34, borderRadius: 99, fontSize: 12, fontWeight: 700, background: method === 'paystack' ? 'var(--btn-solid-bg)' : 'transparent', color: method === 'paystack' ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)' }}>
            Paystack
          </button>
        </div>
        {method === 'wallet' && (hasPin ? (
          <input type="password" inputMode="numeric" maxLength={4} placeholder="4-digit Wallet PIN" value={pin} onChange={(e) => setPin(e.target.value.replace(/\D/g, '').slice(0, 4))} style={{ height: 44, padding: '0 14px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 16, letterSpacing: 6, textAlign: 'center' }} />
        ) : (
          <button className="btn-secondary" onClick={onNeedPin} style={{ justifyContent: 'center' }}>Set Wallet PIN First</button>
        ))}
        <button className="btn-primary" disabled={busy} onClick={() => void handleTip()} style={{ justifyContent: 'center' }}>
          {busy ? 'Processing...' : method === 'wallet' ? `Tip ${formatNgnCompact(kobo)} from Wallet` : `Tip ${formatNgnCompact(kobo)} via Paystack`}
        </button>
      </div>
    </div>
  );
}

export function CreatorSubscribeModal({
  creatorId,
  creatorHandle,
  plan,
  availableKobo,
  hasPin,
  onNeedPin,
  onSuccess,
  onClose,
  onToast,
}: {
  creatorId: string;
  creatorHandle: string;
  plan: CreatorSubscriptionPlan;
  availableKobo: number;
  hasPin: boolean;
  onNeedPin: () => void;
  onSuccess: () => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}) {
  const [method, setMethod] = useState<'wallet' | 'paystack'>(availableKobo >= plan.monthly_price_kobo ? 'wallet' : 'paystack');
  const [pin, setPin] = useState('');
  const [busy, setBusy] = useState(false);

  const handleSubscribe = async () => {
    if (method === 'wallet') {
      if (!hasPin) { onNeedPin(); return; }
      if (availableKobo < plan.monthly_price_kobo) { onToast('Insufficient Cash Wallet balance'); return; }
      if (pin.length !== 4) { onToast('Enter your 4-digit Wallet PIN'); return; }
      setBusy(true);
      const res = await subscribeToCreatorWallet(creatorId, pin);
      setBusy(false);
      if (!res.ok) { onToast(res.error || 'Could not subscribe'); return; }
      onToast(`Subscribed to @${creatorHandle}!`);
      onSuccess();
      onClose();
    } else {
      setBusy(true);
      const res = await initializePaystackCheckout({ kind: 'creator_subscription', recipientId: creatorId });
      setBusy(false);
      if (!res.ok) { onToast(res.error || 'Could not open Paystack'); return; }
      window.location.assign(res.authorizationUrl);
    }
  };

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet-card" onClick={(e) => e.stopPropagation()} style={{ maxWidth: 420, width: '92%', padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <strong style={{ fontSize: 16, display: 'inline-flex', alignItems: 'center', gap: 7 }}>
            <Crown size={17} weight="fill" color="var(--brand)" /> Subscribe to @{creatorHandle}
          </strong>
          <button className="top-circle-btn" onClick={onClose}><X size={16} weight="bold" /></button>
        </div>
        <div style={{ padding: 14, borderRadius: 16, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', display: 'flex', flexDirection: 'column', gap: 8 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <strong style={{ fontSize: 15 }}>{plan.title}</strong>
            <strong style={{ fontSize: 15, color: 'var(--brand)' }}>{formatNgnCompact(plan.monthly_price_kobo)}/mo</strong>
          </div>
          <div style={{ fontSize: 12.5, color: 'var(--ink-secondary)' }}>{plan.description}</div>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 5, marginTop: 4 }}>
            {(plan.perks || []).map((perk) => (
              <div key={perk} style={{ display: 'flex', alignItems: 'center', gap: 7, fontSize: 12.5 }}>
                <CheckCircle size={14} weight="fill" color="var(--emerald)" /> {perk}
              </div>
            ))}
          </div>
        </div>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 4, padding: 3, borderRadius: 99, background: 'var(--bg-subtle)' }}>
          <button onClick={() => setMethod('wallet')} style={{ height: 34, borderRadius: 99, fontSize: 12, fontWeight: 700, background: method === 'wallet' ? 'var(--btn-solid-bg)' : 'transparent', color: method === 'wallet' ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)' }}>
            Wallet ({formatNgnCompact(availableKobo)})
          </button>
          <button onClick={() => setMethod('paystack')} style={{ height: 34, borderRadius: 99, fontSize: 12, fontWeight: 700, background: method === 'paystack' ? 'var(--btn-solid-bg)' : 'transparent', color: method === 'paystack' ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)' }}>
            Paystack
          </button>
        </div>
        {method === 'wallet' && (hasPin ? (
          <input type="password" inputMode="numeric" maxLength={4} placeholder="4-digit Wallet PIN" value={pin} onChange={(e) => setPin(e.target.value.replace(/\D/g, '').slice(0, 4))} style={{ height: 44, padding: '0 14px', borderRadius: 12, background: 'var(--bg-input)', border: '1px solid var(--border-hairline)', color: 'var(--ink-primary)', fontSize: 16, letterSpacing: 6, textAlign: 'center' }} />
        ) : (
          <button className="btn-secondary" onClick={onNeedPin} style={{ justifyContent: 'center' }}>Set Wallet PIN First</button>
        ))}
        <button className="btn-primary" disabled={busy} onClick={() => void handleSubscribe()} style={{ justifyContent: 'center' }}>
          {busy ? 'Processing...' : method === 'wallet' ? `Subscribe · ${formatNgnCompact(plan.monthly_price_kobo)}/mo` : `Pay via Paystack · ${formatNgnCompact(plan.monthly_price_kobo)}`}
        </button>
      </div>
    </div>
  );
}
