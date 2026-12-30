import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertCircle,
  ArrowLeft,
  ArrowRight,
  Check,
  ChevronDown,
  Copy,
  Loader2,
} from 'lucide-react';
import { KRUZ_CAMPUSES } from '../data/yuboData';
import {
  checkWaitlistHandle,
  DIAL_CODES,
  fetchWaitlistStats,
  lookupWaitlistReservation,
  normalizePhoneE164,
  reserveWaitlistUsername,
  suggestWaitlistHandles,
} from '../services/kruzWebsiteApi';
import type {
  HandleCheckResult,
  WaitlistLookupResult,
  WaitlistReservationResult,
} from '../services/kruzWebsiteApi';
import { useScrollReveal } from '../utils/useScrollReveal';

interface BuiltInOption {
  value: string;
  label: string;
  sub?: string;
}

function LightPillDropdown({
  value,
  options,
  onChange,
  ariaLabel,
  className = '',
  menuWidthClass = 'w-full min-w-[200px]',
}: {
  value: string;
  options: BuiltInOption[];
  onChange: (val: string) => void;
  ariaLabel: string;
  className?: string;
  menuWidthClass?: string;
}) {
  const [open, setOpen] = useState(false);
  const rootRef = useRef<HTMLDivElement>(null);
  const selected = options.find((o) => o.value === value) || options[0];

  useEffect(() => {
    if (!open) return;
    const onDocClick = (e: MouseEvent) => {
      if (rootRef.current && !rootRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false);
    };
    document.addEventListener('mousedown', onDocClick);
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('mousedown', onDocClick);
      document.removeEventListener('keydown', onKey);
    };
  }, [open]);

  return (
    <div ref={rootRef} className={`relative ${className}`}>
      <button
        type="button"
        aria-label={ariaLabel}
        aria-haspopup="listbox"
        aria-expanded={open}
        onClick={() => setOpen((v) => !v)}
        className="w-full h-12 sm:h-[52px] px-4 rounded-full bg-[#F4F4F5] hover:bg-[#EBEBED] border border-transparent focus:border-[#0C0C0E] focus:bg-white text-[#0C0C0E] text-[14px] font-bold flex items-center justify-between gap-2 transition-colors cursor-pointer outline-none"
      >
        <span className="truncate">{selected?.label}</span>
        <ChevronDown
          className={`w-4 h-4 text-[#0C0C0E]/55 shrink-0 transition-transform ${
            open ? 'rotate-180' : ''
          }`}
        />
      </button>

      {open && (
        <div
          role="listbox"
          className={`absolute left-0 top-[calc(100%+8px)] z-30 ${menuWidthClass} max-h-60 overflow-y-auto rounded-[20px] bg-white border border-[#0C0C0E]/12 shadow-xl p-1.5`}
        >
          {options.map((opt) => {
            const active = opt.value === value;
            return (
              <button
                key={`${opt.value}-${opt.label}`}
                type="button"
                role="option"
                aria-selected={active}
                onClick={() => {
                  onChange(opt.value);
                  setOpen(false);
                }}
                className={`w-full px-3.5 py-2.5 rounded-[14px] text-left flex items-center justify-between gap-2 text-[13.5px] transition-colors cursor-pointer ${
                  active
                    ? 'bg-[#FF5A36] text-[#0C0C0E] font-bold'
                    : 'text-[#0C0C0E]/85 hover:bg-[#F4F4F5]'
                }`}
              >
                <span className="truncate">
                  {opt.label}
                  {opt.sub ? (
                    <span className={`font-normal ml-1.5 ${active ? 'text-[#0C0C0E]/75' : 'text-[#0C0C0E]/45'}`}>
                      {opt.sub}
                    </span>
                  ) : null}
                </span>
                {active && <Check className="w-3.5 h-3.5 shrink-0" />}
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
}

const CAMPUS_OPTIONS: BuiltInOption[] = [
  { value: 'ALL', label: 'Any campus' },
  ...KRUZ_CAMPUSES.map((c) => ({ value: c.toUpperCase(), label: c })),
  { value: 'OTHER', label: 'Other' },
];

function SpotPass({
  handle,
  position,
  status,
  referralCode,
  copied,
  onCopy,
  onReset,
  resetLabel,
}: {
  handle: string;
  position?: number;
  status?: string;
  referralCode?: string;
  copied: boolean;
  onCopy: (code: string) => void;
  onReset: () => void;
  resetLabel: string;
}) {
  return (
    <div className="rounded-[32px] bg-[#FF5A36] text-[#0C0C0E] p-7 sm:p-9 animate-yubo-fade-slide">
      <div className="flex items-center justify-between gap-4">
        <span className="font-yubo-condensed text-[22px] sm:text-[24px] tracking-wide leading-none">
          {position ? `SPOT #${position}` : 'WAITLIST PASS'}
        </span>
        <span className="px-3.5 py-1 rounded-full bg-[#0C0C0E] text-white text-[11px] font-extrabold uppercase tracking-wider">
          {status || 'RESERVED'}
        </span>
      </div>

      <div className="mt-5 font-yubo-display text-[#0C0C0E] text-[34px] sm:text-[48px] leading-[0.95] break-all">
        @{handle}
      </div>

      <p className="mt-4 text-[15px] sm:text-[16px] font-medium text-[#0C0C0E]/85 leading-[1.45] max-w-[440px]">
        Sign up in the Kruz app with this same email and phone number to claim it.
      </p>

      <div className="mt-7 pt-5 border-t border-[#0C0C0E]/15 flex flex-wrap items-center justify-between gap-4">
        {referralCode ? (
          <div className="flex flex-wrap items-center gap-3">
            <span className="font-mono text-[14px] font-bold tracking-wide text-[#0C0C0E]">
              {referralCode}
            </span>
            <button
              type="button"
              onClick={() => onCopy(referralCode)}
              className="yubo-btn-violet h-10 px-5 text-[13px] font-bold inline-flex items-center gap-2 cursor-pointer"
            >
              {copied ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
              <span>{copied ? 'Copied' : 'Copy invite link'}</span>
            </button>
          </div>
        ) : <span />}

        <button
          type="button"
          onClick={onReset}
          className="text-[13.5px] font-bold text-[#0C0C0E] underline underline-offset-4 hover:opacity-70 transition-opacity cursor-pointer"
        >
          {resetLabel}
        </button>
      </div>
    </div>
  );
}

export function WaitlistSection() {
  const reveal = useScrollReveal<HTMLElement>(0.15);
  const handleInputRef = useRef<HTMLInputElement>(null);
  const emailInputRef = useRef<HTMLInputElement>(null);

  const [mode, setMode] = useState<'reserve' | 'lookup'>('reserve');
  const [stepTwoOpen, setStepTwoOpen] = useState(false);
  const [totalReserved, setTotalReserved] = useState<number>(0);

  // Reserve form state
  const [handle, setHandle] = useState('');
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [dialCode, setDialCode] = useState('NG:+234');
  const [phone, setPhone] = useState('');
  const [campus, setCampus] = useState('ALL');
  const [referredBy, setReferredBy] = useState<string | null>(null);

  const [checking, setChecking] = useState(false);
  const [handleCheck, setHandleCheck] = useState<HandleCheckResult | null>(null);
  const [suggestions, setSuggestions] = useState<string[]>([]);
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState('');
  const [confirmation, setConfirmation] = useState<WaitlistReservationResult | null>(null);
  const [copiedRef, setCopiedRef] = useState(false);

  // Lookup form state
  const [lookupEmail, setLookupEmail] = useState('');
  const [lookupDialCode, setLookupDialCode] = useState('NG:+234');
  const [lookupPhone, setLookupPhone] = useState('');
  const [lookupBusy, setLookupBusy] = useState(false);
  const [lookupError, setLookupError] = useState('');
  const [lookupResult, setLookupResult] = useState<WaitlistLookupResult | null>(null);

  const dialOptions = useMemo<BuiltInOption[]>(
    () =>
      DIAL_CODES.map((d) => ({
        value: `${d.code}:${d.dial}`,
        label: `${d.flag} ${d.dial}`,
        sub: d.label,
      })),
    [],
  );

  const activeDial = dialCode.split(':')[1] || '+234';
  const activeLookupDial = lookupDialCode.split(':')[1] || '+234';

  useEffect(() => {
    void fetchWaitlistStats().then((stats) => {
      if (stats) setTotalReserved(stats.total_count);
    });
    if (typeof window !== 'undefined') {
      const ref = new URLSearchParams(window.location.search).get('ref');
      if (ref) setReferredBy(ref.trim().toUpperCase().slice(0, 20));
    }
  }, []);

  const cleanHandle = handle
    .replace(/^@+/, '')
    .replace(/[^a-zA-Z0-9_]/g, '')
    .toLowerCase()
    .slice(0, 15);

  useEffect(() => {
    if (!cleanHandle) {
      setHandleCheck(null);
      setSuggestions([]);
      setChecking(false);
      return;
    }
    if (cleanHandle.length < 4) {
      setHandleCheck({
        handle: cleanHandle,
        valid: false,
        available: false,
        reason: 'invalid',
        message: 'Use 4 to 15 letters, numbers, or underscores.',
      });
      setSuggestions([]);
      setChecking(false);
      return;
    }

    let cancelled = false;
    setChecking(true);
    const timer = window.setTimeout(async () => {
      const e164 = normalizePhoneE164(phone, activeDial) || undefined;
      const result = await checkWaitlistHandle(cleanHandle, email || undefined, e164);
      if (cancelled) return;
      setHandleCheck(result);
      setChecking(false);
      if (result && !result.available && result.reason !== 'invalid') {
        const list = await suggestWaitlistHandles(cleanHandle, cleanHandle);
        if (!cancelled) setSuggestions(list);
      } else {
        setSuggestions([]);
      }
    }, 300);

    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [cleanHandle, email, phone, activeDial]);

  const handleOpenStepTwo = () => {
    setSubmitError('');
    if (cleanHandle.length < 4) {
      setSubmitError('Enter at least 4 characters to reserve a username.');
      handleInputRef.current?.focus();
      return;
    }
    if (checking) return;
    if (handleCheck && !handleCheck.available && handleCheck.reason !== 'reserved_for_you') {
      setSubmitError(handleCheck.message || 'That username is not available.');
      handleInputRef.current?.focus();
      return;
    }
    setStepTwoOpen(true);
    window.setTimeout(() => emailInputRef.current?.focus(), 60);
  };

  const handleReserveSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitError('');

    if (cleanHandle.length < 4) {
      setSubmitError('Choose a username between 4 and 15 characters.');
      handleInputRef.current?.focus();
      return;
    }
    if (handleCheck && !handleCheck.available && handleCheck.reason !== 'reserved_for_you') {
      setSubmitError(handleCheck.message || 'That username is not available.');
      handleInputRef.current?.focus();
      return;
    }
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(email.trim())) {
      setSubmitError('Enter a valid email address.');
      emailInputRef.current?.focus();
      return;
    }
    const phoneE164 = normalizePhoneE164(phone, activeDial);
    if (!phoneE164) {
      setSubmitError('Enter a valid phone number.');
      return;
    }

    setSubmitting(true);
    const res = await reserveWaitlistUsername({
      handle: cleanHandle,
      email,
      phoneE164,
      fullName,
      campus,
      referredBy,
    });
    setSubmitting(false);

    if (!res.ok) {
      setSubmitError(res.error || 'Could not reserve username. Please try again.');
      return;
    }
    setConfirmation(res);
    if (typeof res.total_reserved === 'number') setTotalReserved(res.total_reserved);
  };

  const handleLookupSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLookupError('');
    setLookupResult(null);

    if (!/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(lookupEmail.trim())) {
      setLookupError('Enter the exact email you reserved with.');
      return;
    }
    const phoneE164 = normalizePhoneE164(lookupPhone, activeLookupDial);
    if (!phoneE164) {
      setLookupError('Enter a valid phone number.');
      return;
    }

    setLookupBusy(true);
    const res = await lookupWaitlistReservation(lookupEmail, phoneE164);
    setLookupBusy(false);

    if (!res.ok) {
      setLookupError(res.error || 'Could not look up your reservation.');
      return;
    }
    setLookupResult(res);
  };

  const copyReferralLink = (code: string) => {
    if (typeof window === 'undefined') return;
    const url = `${window.location.origin}/?ref=${encodeURIComponent(code)}#waitlist`;
    void navigator.clipboard?.writeText(url).then(() => {
      setCopiedRef(true);
      window.setTimeout(() => setCopiedRef(false), 2000);
    });
  };

  return (
    <section
      id="waitlist"
      ref={reveal.ref}
      className="relative w-full bg-white text-[#0C0C0E] py-24 sm:py-32 px-6 sm:px-10"
    >
      <div className="max-w-[1140px] mx-auto grid grid-cols-1 lg:grid-cols-12 gap-12 lg:gap-16 items-start lg:items-center">
        {/* Left editorial column */}
        <div
          className={`lg:col-span-5 yubo-reveal ${
            reveal.isVisible ? 'is-visible' : ''
          }`}
        >
          <h2 className="font-yubo-condensed text-[#0C0C0E] text-[60px] sm:text-[78px] lg:text-[86px] leading-[0.88] tracking-[-0.01em]">
            <span className="block">Lock your</span>
            <span className="block text-[#FF5A36]">@handle.</span>
          </h2>

          <p className="mt-6 text-[17px] sm:text-[19px] font-medium text-[#0C0C0E]/75 leading-[1.42] max-w-[400px]">
            Reserve your username before public launch. One handle per email and phone number — held strictly for you until you sign up.
          </p>

          {totalReserved > 0 && (
            <p className="mt-5 text-[14px] font-bold text-[#0C0C0E]/55 tabular-nums">
              {totalReserved.toLocaleString()} {totalReserved === 1 ? 'handle' : 'handles'} already reserved
            </p>
          )}

          <button
            type="button"
            onClick={() => {
              setSubmitError('');
              setLookupError('');
              setLookupResult(null);
              setMode((prev) => (prev === 'reserve' ? 'lookup' : 'reserve'));
            }}
            className="mt-6 inline-flex items-center gap-1.5 text-[14.5px] font-bold text-[#0C0C0E] underline underline-offset-4 decoration-[#0C0C0E]/35 hover:decoration-[#FF5A36] hover:text-[#FF5A36] transition-colors cursor-pointer"
          >
            {mode === 'reserve' ? (
              <>
                <span>Already reserved? Check your spot</span>
                <ArrowRight className="w-4 h-4" />
              </>
            ) : (
              <>
                <ArrowLeft className="w-4 h-4" />
                <span>Reserve a new handle</span>
              </>
            )}
          </button>
        </div>

        {/* Right column: clean progressive handle bar (no dark card wrapper) */}
        <div
          className={`lg:col-span-7 yubo-reveal ${
            reveal.isVisible ? 'is-visible' : ''
          }`}
          style={{ transitionDelay: '100ms' }}
        >
          {mode === 'reserve' && confirmation ? (
            <SpotPass
              handle={confirmation.handle || cleanHandle}
              position={confirmation.position}
              status={confirmation.status}
              referralCode={confirmation.referral_code}
              copied={copiedRef}
              onCopy={copyReferralLink}
              onReset={() => {
                setConfirmation(null);
                setMode('lookup');
                setLookupEmail(email);
                setLookupDialCode(dialCode);
                setLookupPhone(phone);
              }}
              resetLabel="Check status"
            />
          ) : mode === 'reserve' ? (
            <form onSubmit={handleReserveSubmit} className="space-y-4">
              {referredBy && (
                <p className="text-[13px] font-bold text-[#0C0C0E]/70">
                  Invite applied: <span className="text-[#FF5A36] font-mono">{referredBy}</span>
                </p>
              )}

              {/* Step 1: Tactile oversized pill handle bar */}
              <div className="h-[64px] sm:h-[72px] rounded-full bg-[#F4F4F5] focus-within:bg-white focus-within:ring-2 focus-within:ring-[#0C0C0E] pl-6 pr-2.5 flex items-center gap-2 transition-all">
                <span className="text-[#FF5A36] font-extrabold text-[22px] sm:text-[26px] select-none shrink-0">
                  @
                </span>
                <input
                  ref={handleInputRef}
                  type="text"
                  required
                  value={handle}
                  onChange={(e) => {
                    setHandle(e.target.value);
                    setSubmitError('');
                  }}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' && !stepTwoOpen) {
                      e.preventDefault();
                      handleOpenStepTwo();
                    }
                  }}
                  placeholder="yourhandle"
                  autoComplete="username"
                  maxLength={16}
                  aria-label="Desired username"
                  className="flex-1 min-w-0 bg-transparent text-[20px] sm:text-[25px] font-extrabold text-[#0C0C0E] placeholder:text-[#0C0C0E]/25 tracking-tight outline-none"
                />

                <div className="flex items-center gap-2.5 shrink-0">
                  {checking && (
                    <Loader2 className="w-5 h-5 text-[#0C0C0E]/45 animate-spin" />
                  )}
                  {!checking && handleCheck?.available && (
                    <span className="w-7 h-7 rounded-full bg-[#15803D] text-white inline-flex items-center justify-center">
                      <Check className="w-4 h-4 stroke-[2.8]" />
                    </span>
                  )}
                  {!checking && handleCheck && !handleCheck.available && (
                    <AlertCircle className="w-5 h-5 text-[#DC2626]" />
                  )}

                  {!stepTwoOpen && (
                    <button
                      type="button"
                      onClick={handleOpenStepTwo}
                      className="yubo-btn-violet px-6 h-11 sm:h-12 text-[14px] sm:text-[15px] font-bold cursor-pointer inline-flex items-center justify-center"
                    >
                      Claim
                    </button>
                  )}
                </div>
              </div>

              {/* Availability status line & suggestion pills */}
              {(handleCheck || suggestions.length > 0) && (
                <div className="px-2 space-y-2.5">
                  {handleCheck && (
                    <p
                      className={`text-[13.5px] font-bold ${
                        handleCheck.available
                          ? 'text-[#15803D]'
                          : handleCheck.reason === 'invalid'
                            ? 'text-[#B45309]'
                            : 'text-[#DC2626]'
                      }`}
                    >
                      {handleCheck.reason === 'available'
                        ? `@${cleanHandle} is available`
                        : handleCheck.message}
                    </p>
                  )}

                  {suggestions.length > 0 && (
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-[12.5px] font-semibold text-[#0C0C0E]/50">
                        Try:
                      </span>
                      {suggestions.map((sug) => (
                        <button
                          key={sug}
                          type="button"
                          onClick={() => {
                            setHandle(sug);
                            setSubmitError('');
                          }}
                          className="bg-[#F4F4F5] hover:bg-[#0C0C0E] hover:text-white text-[#0C0C0E] rounded-full px-3.5 py-1.5 text-[13px] font-bold transition-colors cursor-pointer"
                        >
                          @{sug}
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              )}

              {/* Step 2: Clean progressive reveal */}
              {stepTwoOpen && (
                <div className="pt-2 space-y-3 animate-yubo-fade-slide">
                  <input
                    ref={emailInputRef}
                    type="email"
                    required
                    value={email}
                    onChange={(e) => {
                      setEmail(e.target.value);
                      setSubmitError('');
                    }}
                    placeholder="Email address"
                    autoComplete="email"
                    aria-label="Email address"
                    className="w-full h-12 sm:h-[52px] px-5 rounded-full bg-[#F4F4F5] focus:bg-white border border-transparent focus:border-[#0C0C0E] text-[#0C0C0E] placeholder:text-[#0C0C0E]/40 text-[15px] font-medium outline-none transition-colors"
                  />

                  <div className="flex gap-2.5">
                    <LightPillDropdown
                      value={dialCode}
                      options={dialOptions}
                      onChange={setDialCode}
                      ariaLabel="Country dial code"
                      className="w-[126px] shrink-0"
                      menuWidthClass="w-[240px]"
                    />
                    <input
                      type="tel"
                      required
                      value={phone}
                      onChange={(e) => {
                        setPhone(e.target.value);
                        setSubmitError('');
                      }}
                      placeholder="Phone number"
                      autoComplete="tel"
                      aria-label="Phone number"
                      className="flex-1 min-w-0 h-12 sm:h-[52px] px-5 rounded-full bg-[#F4F4F5] focus:bg-white border border-transparent focus:border-[#0C0C0E] text-[#0C0C0E] placeholder:text-[#0C0C0E]/40 text-[15px] font-medium outline-none transition-colors"
                    />
                  </div>

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                    <input
                      type="text"
                      value={fullName}
                      onChange={(e) => setFullName(e.target.value)}
                      placeholder="Full name (optional)"
                      maxLength={60}
                      aria-label="Full name"
                      className="w-full h-12 sm:h-[52px] px-5 rounded-full bg-[#F4F4F5] focus:bg-white border border-transparent focus:border-[#0C0C0E] text-[#0C0C0E] placeholder:text-[#0C0C0E]/40 text-[15px] font-medium outline-none transition-colors"
                    />
                    <LightPillDropdown
                      value={campus}
                      options={CAMPUS_OPTIONS}
                      onChange={setCampus}
                      ariaLabel="Select campus"
                    />
                  </div>

                  {submitError && (
                    <p className="px-2 text-[13.5px] font-bold text-[#DC2626]">
                      {submitError}
                    </p>
                  )}

                  <div className="pt-2 flex flex-wrap items-center gap-4">
                    <button
                      type="submit"
                      disabled={submitting || checking}
                      className="yubo-btn-violet h-[52px] px-8 text-[15px] font-bold inline-flex items-center justify-center gap-2 disabled:opacity-60 cursor-pointer"
                    >
                      {submitting ? (
                        <>
                          <Loader2 className="w-4 h-4 animate-spin" />
                          <span>Reserving...</span>
                        </>
                      ) : (
                        <>
                          <span>Reserve @{cleanHandle || 'handle'}</span>
                          <ArrowRight className="w-4 h-4" />
                        </>
                      )}
                    </button>
                    <span className="text-[12.5px] text-[#0C0C0E]/45 font-medium">
                      Email and phone are never shown publicly.
                    </span>
                  </div>
                </div>
              )}

              {!stepTwoOpen && submitError && (
                <p className="px-2 text-[13.5px] font-bold text-[#DC2626]">
                  {submitError}
                </p>
              )}
            </form>
          ) : lookupResult && lookupResult.found ? (
            <SpotPass
              handle={lookupResult.handle || ''}
              position={lookupResult.position}
              status={lookupResult.status}
              referralCode={lookupResult.referral_code}
              copied={copiedRef}
              onCopy={copyReferralLink}
              onReset={() => setLookupResult(null)}
              resetLabel="Look up another"
            />
          ) : (
            <form onSubmit={handleLookupSubmit} className="space-y-3 animate-yubo-fade-slide">
              <input
                type="email"
                required
                value={lookupEmail}
                onChange={(e) => {
                  setLookupEmail(e.target.value);
                  setLookupError('');
                }}
                placeholder="Email used when reserving"
                aria-label="Email address"
                className="w-full h-12 sm:h-[52px] px-5 rounded-full bg-[#F4F4F5] focus:bg-white border border-transparent focus:border-[#0C0C0E] text-[#0C0C0E] placeholder:text-[#0C0C0E]/40 text-[15px] font-medium outline-none transition-colors"
              />

              <div className="flex gap-2.5">
                <LightPillDropdown
                  value={lookupDialCode}
                  options={dialOptions}
                  onChange={setLookupDialCode}
                  ariaLabel="Country dial code"
                  className="w-[126px] shrink-0"
                  menuWidthClass="w-[240px]"
                />
                <input
                  type="tel"
                  required
                  value={lookupPhone}
                  onChange={(e) => {
                    setLookupPhone(e.target.value);
                    setLookupError('');
                  }}
                  placeholder="Phone number"
                  aria-label="Phone number"
                  className="flex-1 min-w-0 h-12 sm:h-[52px] px-5 rounded-full bg-[#F4F4F5] focus:bg-white border border-transparent focus:border-[#0C0C0E] text-[#0C0C0E] placeholder:text-[#0C0C0E]/40 text-[15px] font-medium outline-none transition-colors"
                />
              </div>

              {lookupError && (
                <p className="px-2 text-[13.5px] font-bold text-[#DC2626]">
                  {lookupError}
                </p>
              )}

              {lookupResult && !lookupResult.found && (
                <p className="px-2 text-[13.5px] font-bold text-[#0C0C0E]/65">
                  No reservation matched both that email and phone number.
                </p>
              )}

              <div className="pt-2">
                <button
                  type="submit"
                  disabled={lookupBusy}
                  className="yubo-btn-violet h-[52px] px-8 text-[15px] font-bold inline-flex items-center justify-center gap-2 disabled:opacity-60 cursor-pointer"
                >
                  {lookupBusy && <Loader2 className="w-4 h-4 animate-spin" />}
                  <span>{lookupBusy ? 'Checking...' : 'Find my spot'}</span>
                </button>
              </div>
            </form>
          )}
        </div>
      </div>
    </section>
  );
}
