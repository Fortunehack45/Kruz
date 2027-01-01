import { useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowLeft,
  Camera,
  ChartLineUp,
  Check,
  Eye,
  EyeSlash,
  Flame,
  GraduationCap,
  Lightbulb,
  Lightning,
  MagnifyingGlass,
  MapPin,
  Moon,
  MusicNotes,
  PaintBrush,
  PlayCircle,
  Smiley,
  Sparkle,
  TrendUp,
  X,
} from '@phosphor-icons/react';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';
import { KruzLogoMark, KruzOfficialLogo } from './KruzBrandMotion';
import { CampusLogoBadge, campusMonoColor, campusMonogram } from './CampusPickerSheet';
import type { CampusInfo } from '../types';
import { KRUZ_SUPABASE_PUBLISHABLE_KEY, KRUZ_SUPABASE_URL, supabase, uploadKruzMedia } from '../services/supabase';
import { validateKruzHandle } from '../utils/handleValidation';
import {
  buildWhoToFollowList,
  checkHandleAvailabilityWeb,
  completeOAuthOnboardingWeb,
  MAX_WHO_TO_FOLLOW,
  registerUserPhoneWeb,
  signInWithPhoneWeb,
  signUpWithPhoneWeb,
  startOAuthSignInWeb,
  suggestAvailableHandlesWeb,
  syncUserContactsWeb,
} from '../services/kruzApi';
import {
  COUNTRY_DIAL_CODES,
  isWebContactPickerSupported,
  looksLikePhoneNumber,
  normalizePhoneE164,
  pickDeviceContactsWeb,
  setContactsSyncEnabledWeb,
  type HashedContactEntry,
} from '../utils/phoneContacts';
import { friendlyError } from '../utils/friendlyError';

interface HubItem {
  id: string;
  name: string;
  subtitle: string;
  kind: 'city' | 'community' | 'University' | 'Polytechnic' | 'College';
  mono: string;
  bg: string;
  logoUrl?: string;
}

const CITY_HUBS: HubItem[] = [
  { id: 'Lagos', name: 'Lagos', subtitle: 'City', kind: 'city', mono: 'LG', bg: '#FF4F04' },
  { id: 'Abuja', name: 'Abuja', subtitle: 'City', kind: 'city', mono: 'AB', bg: '#0F766E' },
  { id: 'Port Harcourt', name: 'Port Harcourt', subtitle: 'City', kind: 'city', mono: 'PH', bg: '#0369A1' },
  { id: 'Ibadan', name: 'Ibadan', subtitle: 'City', kind: 'city', mono: 'IB', bg: '#B45309' },
  { id: 'Enugu', name: 'Enugu', subtitle: 'Enugu State', kind: 'city', mono: 'EN', bg: '#1D4ED8' },
  { id: 'Diaspora', name: 'Diaspora', subtitle: 'Community', kind: 'community', mono: 'NG', bg: '#4338CA' },
];

function buildHomeHubs(universities: CampusInfo[]): HubItem[] {
  return [
    ...CITY_HUBS,
    ...universities
      .filter((c) => c.code.toUpperCase() !== 'ALL')
      .map((c) => ({
        id: c.code,
        name: c.code,
        subtitle: `${c.fullName} · ${c.city}`,
        kind: (c.institutionType && c.institutionType !== 'All' ? c.institutionType : 'University') as HubItem['kind'],
        mono: campusMonogram(c.code, c.fullName),
        bg: campusMonoColor(c.code),
        logoUrl: c.logoUrl || '',
      })),
  ];
}

const INTEREST_CATEGORIES = [
  {
    title: 'Trending & Local',
    items: [
      { id: 'Trending NG', sub: 'Top talk right now', icon: TrendUp },
      { id: 'Campus Life', sub: 'Schools & gists', icon: GraduationCap },
    ],
  },
  {
    title: 'Culture & Vibes',
    items: [
      { id: 'Afrobeats', sub: 'Music & live sets', icon: MusicNotes },
      { id: 'Memes', sub: 'Daily laughs', icon: Smiley },
      { id: 'Nightlife', sub: 'Events & spots', icon: Moon },
      { id: 'Film & TV', sub: 'Reviews & clips', icon: PlayCircle },
    ],
  },
  {
    title: 'Tech & Money',
    items: [
      { id: 'Tech & AI', sub: 'Apps & gadgets', icon: Sparkle },
      { id: 'Startups', sub: 'Founders & builds', icon: Lightbulb },
      { id: 'Business', sub: 'Markets & deals', icon: ChartLineUp },
      { id: 'Gaming', sub: 'Clips & streams', icon: Lightning },
    ],
  },
  {
    title: 'Lifestyle & Sports',
    items: [
      { id: 'Sports', sub: 'Match talk & clips', icon: Flame },
      { id: 'Style', sub: 'Fits & drops', icon: PaintBrush },
      { id: 'Photography', sub: 'Frames & edits', icon: Camera },
      { id: 'Food', sub: 'Spots & recipes', icon: MapPin },
    ],
  },
];

interface OnboardSquadItem {
  id: string;
  name: string;
  desc: string;
  mono: string;
  bg: string;
  iconUrl?: string;
  membersCount?: number;
}

interface OnboardCreatorItem {
  id: string;
  name: string;
  handle: string;
  hub: string;
  avatar?: string;
  initials: string;
  color: string;
  verified: boolean;
  isOrg?: boolean;
  isGov?: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  isFeatured?: boolean;
}

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

const AVATAR_PLACEHOLDER_COLORS = ['#2E323B'];
void AVATAR_PLACEHOLDER_COLORS;

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
const DAYS = Array.from({ length: 31 }, (_, i) => i + 1);
const YEARS = Array.from({ length: 43 }, (_, i) => 2012 - i);

function smoothStep(t: number) {
  const c = Math.max(0, Math.min(1, t));
  return c * c * (3 - 2 * c);
}

function blinkCurve(t: number) {
  const u = Math.max(0, Math.min(1, t));
  return Math.max(0.06, 1 - 0.94 * Math.sin(u * Math.PI));
}

function useMascotAnimation(enabled: boolean, cycleMs = 4600) {
  const [phase, setPhase] = useState(0);
  useEffect(() => {
    if (!enabled) return;
    let raf = 0;
    const start = performance.now();
    const tick = (now: number) => {
      setPhase(((now - start) % cycleMs) / cycleMs);
      raf = requestAnimationFrame(tick);
    };
    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, [enabled, cycleMs]);

  const lookX =
    phase < 0.16 ? -4.2 * smoothStep(phase / 0.16)
      : phase < 0.34 ? -4.2
        : phase < 0.46 ? -4.2 * (1 - smoothStep((phase - 0.34) / 0.12))
          : phase < 0.56 ? 4.2 * smoothStep((phase - 0.46) / 0.10)
            : phase < 0.74 ? 4.2
              : phase < 0.86 ? 4.2 * (1 - smoothStep((phase - 0.74) / 0.12))
                : 0;
  const lookY = -1.5 * (0.5 + 0.5 * Math.sin(phase * 2 * Math.PI));
  const blinkY =
    phase >= 0.42 && phase <= 0.48 ? blinkCurve((phase - 0.42) / 0.06)
      : phase >= 0.83 && phase <= 0.88 ? blinkCurve((phase - 0.83) / 0.05)
        : phase >= 0.90 && phase <= 0.95 ? blinkCurve((phase - 0.90) / 0.05)
          : 1;
  return { lookX, lookY, blinkY, phase };
}

function GoogleLogoMark() {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" aria-hidden="true">
      <path fill="#EA4335" d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z" />
      <path fill="#4285F4" d="M23.49 12.27c0-.79-.07-1.54-.19-2.27H12v4.51h6.47c-.29 1.48-1.14 2.73-2.4 3.58l3.76 2.91c2.2-2.02 3.66-5 3.66-8.73z" />
      <path fill="#FBBC05" d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l3.66-2.84z" />
      <path fill="#34A853" d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.76-2.91c-.98.66-2.23 1.06-3.52 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z" />
    </svg>
  );
}

function AppleLogoMark() {
  return (
    <svg width="17" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
      <path d="M17.05 20.28c-.98.95-2.05.8-3.08.35-1.09-.46-2.09-.48-3.24 0-1.44.62-2.2.44-3.06-.35C2.79 15.25 3.51 7.59 9.05 7.31c1.35.07 2.29.74 3.08.8 1.18-.24 2.31-.93 3.57-.84 1.51.12 2.65.72 3.4 1.8-3.12 1.87-2.38 5.98.48 7.13-.57 1.5-1.31 2.99-2.54 4.09zM12.03 7.25c-.15-2.23 1.66-4.07 3.74-4.25.29 2.58-2.34 4.5-3.74 4.25z" />
    </svg>
  );
}

export interface OAuthOnboardingSeed {
  provider: 'google' | 'apple';
  email: string;
  fullName: string;
  avatarUrl: string;
  handle?: string;
}

export type AuthStage =
  | 'welcome'
  | 'login'
  | 'signup_1'
  | 'signup_2'
  | 'signup_3'
  | 'signup_4'
  | 'signup_5'
  | 'signup_6'
  | 'signup_7';

/**
 * Welcome + Auth + X/Reddit-Style Sign-Up Onboarding (1:1 with Android OnboardingAuthScreen).
 * Google OAuth skips ONLY Step 2 (Password); all other steps remain required/standard.
 */
export function OnboardingAuth({
  initialStage = 'welcome',
  initialCampus = 'Lagos',
  oauthSeed = null,
  onCancelOAuth,
  onStageChange,
  onCancelToApp,
  onComplete,
  onOpenUrl: _onOpenUrl,
}: {
  initialStage?: AuthStage;
  initialCampus?: string;
  oauthSeed?: OAuthOnboardingSeed | null;
  onCancelOAuth?: () => void;
  onStageChange?: (stage: AuthStage) => void;
  onCancelToApp?: () => void;
  onComplete: (name: string, handle: string, campus: string, avatarUrl: string, isNewSignup: boolean) => void;
  onOpenUrl?: (url: string) => void;
}) {
  const isOAuthMode = Boolean(oauthSeed);
  const oauthProviderLabel = oauthSeed?.provider === 'apple' ? 'Apple' : 'Google';
  const [stage, setStageState] = useState<AuthStage>(initialStage);
  const [oauthBusy, setOauthBusy] = useState(false);
  const [welcomeNotice, setWelcomeNotice] = useState<string | null>(null);
  const [avatarCleared, setAvatarCleared] = useState(false);
  const setStage = (next: AuthStage) => {
    setStageState(next);
    onStageChange?.(next);
  };
  const [introP, setIntroP] = useState(0);
  useEffect(() => {
    setStageState(initialStage);
  }, [initialStage]);

  useEffect(() => {
    if (isOAuthMode && stage === 'signup_2') {
      setStage('signup_3');
    }
  }, [isOAuthMode, stage]);

  useEffect(() => {
    if (stage !== 'welcome') return;
    let raf = 0;
    const start = performance.now();
    const step = (now: number) => {
      const t = Math.min(1, (now - start) / 650);
      setIntroP(1 - Math.pow(1 - t, 3));
      if (t < 1) raf = requestAnimationFrame(step);
    };
    raf = requestAnimationFrame(step);
    return () => cancelAnimationFrame(raf);
  }, [stage]);

  const { lookX, lookY, blinkY, phase } = useMascotAnimation(stage === 'welcome' || stage === 'login', stage === 'welcome' ? 4600 : 4400);
  const bobPx = Math.sin(phase * 2 * Math.PI) * 4;
  const microTilt = Math.sin(phase * 2 * Math.PI + 0.6) * 1.1;

  // Login state
  const [loginId, setLoginId] = useState('');
  const [loginPw, setLoginPw] = useState('');
  const [loginShowPw, setLoginShowPw] = useState(false);
  const [loginErr, setLoginErr] = useState<string | null>(null);
  const [loginBusy, setLoginBusy] = useState(false);
  const [forgotSent, setForgotSent] = useState(false);
  const [signupErr, setSignupErr] = useState<string | null>(null);
  const [signupBusy, setSignupBusy] = useState(false);
  const [handleStatus, setHandleStatus] = useState<'idle' | 'checking' | 'available' | 'reserved_for_you' | 'waitlist_reserved' | 'public_figure_reserved' | 'taken' | 'reserved' | 'invalid' | 'error'>('idle');
  const [handleErrMsg, setHandleErrMsg] = useState<string | null>(null);
  const [handleRetryNonce, setHandleRetryNonce] = useState(0);
  const [verifiedSuggestions, setVerifiedSuggestions] = useState<string[]>([]);
  const [suggestionsLoading, setSuggestionsLoading] = useState(false);
  const justPickedHandleRef = useRef<string | null>(null);
  const avatarFileRef = useRef<File | null>(null);

  // Signup state
  const [fullName, setFullName] = useState('');
  const [countryCode, setCountryCode] = useState('NG');
  const [dialCode, setDialCode] = useState('+234');
  const [showCountryPicker, setShowCountryPicker] = useState(false);
  const [pendingContacts, setPendingContacts] = useState<HashedContactEntry[]>([]);
  const [contactsSyncOn, setContactsSyncOn] = useState(true);
  const [contactsBusy, setContactsBusy] = useState(false);
  const [contactsStatus, setContactsStatus] = useState<string | null>(null);
  const [phoneNumber, setPhoneNumber] = useState('');
  const [optionalEmail, setOptionalEmail] = useState('');
  const [dobMonthIdx, setDobMonthIdx] = useState(2); // Mar
  const [dobDay, setDobDay] = useState(14);
  const [dobYear, setDobYear] = useState(2004);
  const [dobPicker, setDobPicker] = useState<null | 'month' | 'day' | 'year'>(null);
  const [gender, setGender] = useState(''); // required: female | male | non_binary | prefer_not_to_say
  const [pw, setPw] = useState('');
  const [showPw, setShowPw] = useState(false);
  const [handle, setHandle] = useState('');
  const [avatarUrl, setAvatarUrl] = useState('');
  const avatarInputRef = useRef<HTMLInputElement | null>(null);
  const handlePickAvatarFile = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    avatarFileRef.current = file;
    setAvatarCleared(false);
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') setAvatarUrl(reader.result);
    };
    reader.readAsDataURL(file);
    e.target.value = '';
  };

  useEffect(() => {
    if (!oauthSeed) return;
    if (oauthSeed.email) setOptionalEmail(oauthSeed.email.trim().toLowerCase());
    if (oauthSeed.fullName) {
      setFullName((prev) => prev.trim() ? prev : oauthSeed.fullName.trim().slice(0, 16));
    }
    if (oauthSeed.avatarUrl && !avatarFileRef.current) {
      setAvatarUrl((prev) => prev || oauthSeed.avatarUrl);
      setAvatarCleared(false);
    }
    setHandle((prev) => {
      if (prev.trim()) return prev;
      const base = (oauthSeed.handle || oauthSeed.fullName || oauthSeed.email.split('@')[0] || 'kruz_user')
        .trim()
        .toLowerCase()
        .replace(/[^a-z0-9]/g, '_')
        .replace(/_+/g, '_')
        .replace(/^_|_$/g, '')
        .slice(0, 14);
      return base || 'kruz_user';
    });
  }, [oauthSeed]);

  const handleOAuthClick = async (provider: 'google' | 'apple', target: 'welcome' | 'login' | 'signup') => {
    if (oauthBusy) return;
    setOauthBusy(true);
    if (target === 'welcome') setWelcomeNotice(null);
    if (target === 'login') setLoginErr(null);
    if (target === 'signup') setSignupErr(null);
    const res = await startOAuthSignInWeb(provider);
    if (!res.ok) {
      const msg = res.error || (provider === 'apple' ? 'Sign in with Apple is coming soon.' : 'Could not start Google sign-in.');
      if (target === 'welcome') setWelcomeNotice(msg);
      if (target === 'login') setLoginErr(msg);
      if (target === 'signup') setSignupErr(msg);
      setOauthBusy(false);
      return;
    }
    setOauthBusy(false);
  };
  const [hub, setHub] = useState('');
  const [hubQ, setHubQ] = useState('');
  const [hubFilter, setHubFilter] = useState<'All' | 'Cities' | 'Universities' | 'Polytechnics' | 'Colleges'>('All');
  const [interests, setInterests] = useState<string[]>([]);
  const [squads, setSquads] = useState<string[]>([]);
  const [creators, setCreators] = useState<string[]>([]);
  const [focusedField, setFocusedField] = useState<string | null>(null);

  const handleValidation = useMemo(() => validateKruzHandle(handle), [handle]);

  useEffect(() => {
    if (stage !== 'signup_3') return;
    let cancelled = false;
    if (!handle.trim()) {
      setHandleStatus('idle');
      setHandleErrMsg(null);
      return;
    }
    if (!handleValidation.valid) {
      setHandleStatus('invalid');
      setHandleErrMsg(handleValidation.error);
      return;
    }
    const clean = handleValidation.handle;
    if (justPickedHandleRef.current === clean && handleRetryNonce === 0) {
      justPickedHandleRef.current = null;
      setHandleStatus('available');
      setHandleErrMsg(null);
      return;
    }
    setHandleStatus('checking');
    setHandleErrMsg(null);
    const timer = window.setTimeout(async () => {
      const normalized = normalizePhoneE164(phoneNumber.trim(), dialCode) || undefined;
      const cleanEmail = optionalEmail.trim().toLowerCase() || undefined;
      const res = await checkHandleAvailabilityWeb(clean, cleanEmail, normalized);
      if (!cancelled) {
        setHandleStatus(res.reason);
        setHandleErrMsg(res.reason === 'invalid' ? (res.message || null) : null);
      }
    }, 260);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [handle, handleValidation, stage, handleRetryNonce, optionalEmail, phoneNumber, dialCode]);

  useEffect(() => {
    if (stage !== 'signup_3') return;
    const isUnavailable = handleStatus === 'taken' || handleStatus === 'reserved' || handleStatus === 'waitlist_reserved' || handleStatus === 'public_figure_reserved';
    const shouldFetch = verifiedSuggestions.length === 0 || isUnavailable || handleRetryNonce > 0;
    if (!shouldFetch) return;
    let cancelled = false;
    const baseSeed = isUnavailable ? handle : (fullName.trim() || handle.trim() || 'kruz');
    setSuggestionsLoading(true);
    suggestAvailableHandlesWeb(baseSeed, isUnavailable ? handle : undefined, 5).then((list) => {
      if (cancelled) return;
      if (list) setVerifiedSuggestions(list);
      setSuggestionsLoading(false);
    });
    return () => {
      cancelled = true;
    };
  }, [stage, fullName, handleStatus, handleRetryNonce]);

  const [starterSquads, setStarterSquads] = useState<OnboardSquadItem[]>([]);
  const [starterCreators, setStarterCreators] = useState<OnboardCreatorItem[]>([]);
  const [starterLoading, setStarterLoading] = useState(false);
  const [starterError, setStarterError] = useState<string | null>(null);
  const [starterRetry, setStarterRetry] = useState(0);

  useEffect(() => {
    if (stage !== 'signup_6') return;
    let cancelled = false;
    setStarterLoading(true);
    setStarterError(null);
    supabase
      .rpc('get_onboarding_suggestions', { p_limit_squads: 12, p_limit_creators: MAX_WHO_TO_FOLLOW })
      .then(({ data, error }) => {
        if (cancelled) return;
        if (error || !data) {
          setStarterError("Can't load favorites right now. Check your connection and retry.");
          setStarterLoading(false);
          return;
        }
        const sqRows: any[] = Array.isArray((data as any).squads) ? (data as any).squads : [];
        const crRows: any[] = Array.isArray((data as any).creators) ? (data as any).creators : [];
        setStarterSquads(
          sqRows.map((s) => {
            const name = String(s.name || s.slug || 'Squad');
            return {
              id: String(s.slug),
              name,
              desc: String(s.description || 'Community on Kruz'),
              mono: name.split(/\s+/).map((w) => w[0] || '').join('').slice(0, 2).toUpperCase() || 'KZ',
              bg: String(s.accent_color || '#FF4F04'),
              iconUrl: s.icon_url || undefined,
              membersCount: Number(s.members_count || 0),
            };
          }),
        );
        setStarterCreators(
          buildWhoToFollowList(
            crRows.map((c) => {
              const name = String(c.display_name || c.handle || 'Kruz User');
              const handle = String(c.handle || 'kruz_user');
              const tier = String(c.account_tier || 'free');
              return {
                id: String(c.id),
                name,
                handle,
                hub: (c.campus && c.campus !== 'ALL' ? String(c.campus) : String(c.home_hub || 'Nigeria')),
                avatar: c.avatar_url || undefined,
                initials: name.split(/\s+/).map((w) => w[0] || '').join('').slice(0, 2).toUpperCase() || 'K',
                color: campusMonoColor(handle),
                verified: Boolean(c.verified || tier !== 'free'),
                isOrg: tier.startsWith('org_'),
                isGov: tier === 'gov_school',
                affiliatedOrg: c.affiliated_org || undefined,
                affiliatedOrgAvatarUrl: c.affiliated_org_avatar_url || undefined,
                isFeatured: Boolean(c.is_featured),
              };
            }),
            undefined,
            MAX_WHO_TO_FOLLOW,
          ),
        );
        setStarterLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [stage, starterRetry]);

  const [homeHubs, setHomeHubs] = useState<HubItem[]>(CITY_HUBS);
  useEffect(() => {
    if (stage !== 'signup_4' && homeHubs.length > CITY_HUBS.length) return;
    let active = true;
    void import('../data/nigerianUniversities').then((mod) => {
      if (active) setHomeHubs(buildHomeHubs(mod.NIGERIAN_UNIVERSITIES));
    });
    return () => { active = false; };
  }, [stage, homeHubs.length]);

  const filteredHubs = useMemo(
    () =>
      homeHubs.filter((h) => {
        const kindOk =
          hubFilter === 'Cities' ? h.kind === 'city' || h.kind === 'community'
            : hubFilter === 'Universities' ? h.kind === 'University'
              : hubFilter === 'Polytechnics' ? h.kind === 'Polytechnic'
                : hubFilter === 'Colleges' ? h.kind === 'College'
                  : true;
        const qOk =
          !hubQ.trim() ||
          h.name.toLowerCase().includes(hubQ.toLowerCase()) ||
          h.subtitle.toLowerCase().includes(hubQ.toLowerCase());
        return kindOk && qOk;
      }),
    [homeHubs, hubQ, hubFilter],
  );

  const fieldStyle = (id: string): React.CSSProperties => ({
    height: 52,
    borderRadius: 14,
    background: 'var(--bg-subtle)',
    border: `${focusedField === id ? '1.5px' : '1px'} solid ${focusedField === id ? '#FF4F04' : 'var(--border-hairline)'}`,
    padding: '0 15px',
    display: 'flex',
    alignItems: 'center',
    gap: 8,
    transition: 'border-color 0.14s',
  });

  const primaryBtn = (label: string, onClick: () => void, enabled = true, type: 'button' | 'submit' = 'button') => (
    <button
      type={type}
      onClick={type === 'submit' ? undefined : onClick}
      disabled={!enabled}
      style={{
        width: '100%',
        height: 52,
        borderRadius: 999,
        background: 'var(--ink-primary)',
        color: 'var(--bg-canvas)',
        fontWeight: 800,
        fontSize: 15.5,
        opacity: enabled ? 1 : 0.38,
        cursor: enabled ? 'pointer' : 'default',
        border: 'none',
        flexShrink: 0,
      }}
    >
      {label}
    </button>
  );

  const finishSignup = async () => {
    if (signupBusy) return;
    const cleanName = fullName.trim().slice(0, 50) || 'Kruz User';
    const hv = validateKruzHandle(handle);
    if (!hv.valid) {
      setSignupErr(hv.error || 'Choose a valid username.');
      setStage('signup_3');
      return;
    }
    const cleanHandle = hv.handle;
    const normalizedPhone = normalizePhoneE164(phoneNumber.trim(), dialCode);
    const cleanOptionalEmail = (isOAuthMode ? (oauthSeed?.email || optionalEmail) : optionalEmail).trim().toLowerCase();
    if (!normalizedPhone) {
      setSignupErr('Please enter a valid phone number in step 1 to create your account.');
      setStage('signup_1');
      return;
    }
    if (!cleanOptionalEmail || !EMAIL_RE.test(cleanOptionalEmail)) {
      setSignupErr('Please enter a valid email address in step 1 to create your account.');
      setStage('signup_1');
      return;
    }
    if (!isOAuthMode && pw.length < 8) {
      setSignupErr('Password must be at least 8 characters.');
      setStage('signup_2');
      return;
    }
    if (starterCreators.length > 0 && creators.length === 0) {
      setSignupErr('Follow at least 1 person to continue.');
      return;
    }
    if (!gender) {
      setSignupErr('Please select your gender to continue.');
      setStage('signup_1');
      return;
    }
    setSignupBusy(true);
    setSignupErr(null);
    try {
      const recheck = await checkHandleAvailabilityWeb(cleanHandle, cleanOptionalEmail, normalizedPhone);
      if (!recheck.available && recheck.reason !== 'error') {
        setHandleStatus(recheck.reason);
        setSignupErr(
          recheck.reason === 'public_figure_reserved'
            ? `@${cleanHandle} is reserved for a notable public figure or brand. Contact verification to claim it.`
            : recheck.reason === 'waitlist_reserved'
              ? `@${cleanHandle} has been reserved on the waitlist. Please choose another.`
              : recheck.reason === 'reserved'
                ? `@${cleanHandle} is reserved by Kruz. Pick another username.`
                : `@${cleanHandle} has already been used. Pick one of the available suggestions.`,
        );
        setSignupBusy(false);
        setStage('signup_3');
        return;
      }
      const month = String(dobMonthIdx + 1).padStart(2, '0');
      const day = String(safeDay).padStart(2, '0');
      const dobIso = `${dobYear}-${month}-${day}`;

      if (isOAuthMode) {
        const { data: authData } = await supabase.auth.getUser();
        const uid = authData?.user?.id;
        if (!uid) {
          setSignupErr('Your sign-in session expired. Please sign in with Google again.');
          setSignupBusy(false);
          return;
        }
        let uploadedAvatar = '';
        if (avatarFileRef.current) {
          uploadedAvatar = (await uploadKruzMedia(uid, avatarFileRef.current, 'avatars')) || '';
        }
        const finalAvatar = uploadedAvatar || (avatarCleared ? '' : (avatarUrl || oauthSeed?.avatarUrl || ''));
        const done = await completeOAuthOnboardingWeb({
          displayName: cleanName,
          handle: cleanHandle,
          phoneE164: normalizedPhone,
          countryCode,
          dobIso,
          gender,
          campus: hub,
          homeHub: hub,
          interests,
          avatarUrl: avatarCleared ? null : (finalAvatar || null),
          clearAvatar: avatarCleared && !uploadedAvatar,
        });
        if (!done.ok) {
          setSignupErr(done.error || 'Could not finish account setup.');
          if (done.field === 'phone' || done.field === 'dob' || done.field === 'gender' || done.field === 'display_name') {
            setStage('signup_1');
          } else if (done.field === 'handle') {
            if (done.reason) setHandleStatus(done.reason as any);
            setStage('signup_3');
          }
          setSignupBusy(false);
          return;
        }
        await supabase.auth.updateUser({
          data: { onboarding_completed: true, handle: cleanHandle, display_name: cleanName },
        }).catch(() => {});
        setContactsSyncEnabledWeb(contactsSyncOn);
        if (contactsSyncOn && pendingContacts.length > 0) {
          await syncUserContactsWeb(pendingContacts).catch(() => {});
        }
        for (const sq of squads) {
          await supabase.from('community_members').upsert({ community_slug: sq, user_id: uid }).then(() => {}, () => {});
        }
        for (const h of creators) {
          await supabase.rpc('toggle_follow', { p_target_handle: h }).then(() => {}, () => {});
        }
        onComplete(cleanName, cleanHandle, hub, finalAvatar, true);
        return;
      }

      const meta = {
        handle: cleanHandle,
        display_name: cleanName,
        campus: hub,
        home_hub: hub,
        dob: dobIso,
        gender,
        interests,
      };
      const res = await signUpWithPhoneWeb({
        phone: normalizedPhone,
        dial_code: dialCode,
        country_code: countryCode,
        email: cleanOptionalEmail,
        password: pw,
        data: meta,
      });
      if (!res.ok) {
        setSignupErr(res.error || 'Could not create account.');
        setSignupBusy(false);
        return;
      }
      let uid = (res.user as { id?: string } | undefined)?.id;
      let hasSession = Boolean(res.access_token && uid);
      if (!hasSession) {
        const retryLogin = await supabase.auth.signInWithPassword({ email: cleanOptionalEmail, password: pw });
        if (!retryLogin.error && retryLogin.data.session?.user?.id) {
          uid = retryLogin.data.session.user.id;
          hasSession = true;
        }
      }
      if (uid && hasSession) {
        let uploadedAvatar = '';
        if (avatarFileRef.current) {
          uploadedAvatar = (await uploadKruzMedia(uid, avatarFileRef.current, 'avatars')) || '';
        }
        await supabase.from('profiles').upsert({
          id: uid,
          handle: cleanHandle,
          display_name: cleanName,
          campus: hub,
          home_hub: hub,
          dob: dobIso,
          gender,
          interests,
          avatar_shape: 'circle',
          avatar_url: uploadedAvatar || null,
          onboarding_completed: true,
        });
        await registerUserPhoneWeb(normalizedPhone, countryCode).catch(() => {});
        setContactsSyncEnabledWeb(contactsSyncOn);
        if (contactsSyncOn && pendingContacts.length > 0) {
          await syncUserContactsWeb(pendingContacts).catch(() => {});
        }
        for (const sq of squads) {
          await supabase.from('community_members').upsert({ community_slug: sq, user_id: uid }).then(() => {}, () => {});
        }
        for (const h of creators) {
          await supabase.rpc('toggle_follow', { p_target_handle: h }).then(() => {}, () => {});
        }
        onComplete(cleanName, cleanHandle, hub, uploadedAvatar || avatarUrl, true);
      } else {
        setLoginErr('Account created. Log in with your phone number or email to finish setup.');
        setStage('login');
      }
    } catch (err) {
      setSignupErr(friendlyError(err, 'Could not create account.'));
    } finally {
      setSignupBusy(false);
    }
  };

  // --- WELCOME ---
  if (stage === 'welcome') {
    const stripLeftX = (1 - introP) * -18;
    const stripRightX = (1 - introP) * 18;
    const mascotIntroY = (1 - introP) * 26;
    const ctaAlpha = Math.max(0, Math.min(1, (introP - 0.12) / 0.88));
    return (
      <div className="auth-welcome-card" style={{ position: 'absolute', inset: 0, zIndex: 120, background: '#000000', overflow: 'hidden', display: 'flex', flexDirection: 'column' }}>
        <div className="auth-welcome-mobile-brand" style={{ padding: '32px 24px 0', display: 'flex', alignItems: 'center', justifyContent: 'flex-start', zIndex: 2 }}>
          <div style={{ fontSize: 21, fontWeight: 800, letterSpacing: '-0.9px', color: '#FFFFFF' }}>
            kruz<span style={{ color: '#FF4F04' }}>.</span>
          </div>
        </div>

        <div className="auth-welcome-mobile-copy" style={{ marginTop: 28, display: 'flex', flexDirection: 'column', alignItems: 'center', padding: '0 24px', zIndex: 2 }}>
          <div style={{ background: '#F5F5F7', color: '#000000', fontWeight: 800, fontSize: 30, letterSpacing: '-1.1px', padding: '7px 18px', borderRadius: 10, transform: `translateX(${stripLeftX.toFixed(1)}px) rotate(-3deg)`, opacity: Math.min(1, introP * 1.4) }}>
            Your crowd
          </div>
          <div style={{ background: '#FF4F04', color: '#FFFFFF', fontWeight: 800, fontSize: 30, letterSpacing: '-1.1px', padding: '7px 18px', borderRadius: 10, transform: `translate(${(8 + stripRightX).toFixed(1)}px, -6px) rotate(2.2deg)`, opacity: Math.min(1, introP * 1.4) }}>
            all right here
          </div>
          <div style={{ marginTop: 14, fontSize: 14, lineHeight: '20px', color: 'rgba(255,255,255,0.68)', textAlign: 'center', maxWidth: 260, opacity: ctaAlpha }}>
            Hang out, share moments, stay close.
          </div>
        </div>

        {/* Desktop X-style right welcome panel (left side renders crisp official Kruz logo) */}
        <div className="auth-welcome-desktop-copy">
          <div className="auth-welcome-desktop-mobilelogo">
            <KruzOfficialLogo size={48} radius={12} />
          </div>
          <h2>Happening now</h2>
          <p className="auth-welcome-desktop-sub">Join Kruz today.</p>
        </div>

        {/* Pure single triangle (NO bottom rectangle!) — wide straight diagonal edges bleed seamlessly past both sides and bottom */}
        <div
          className="auth-welcome-mascot-wrap"
          style={{
            position: 'absolute',
            left: '-10%',
            right: '-10%',
            top: '46%',
            bottom: -42,
            transform: `translateY(${(mascotIntroY + bobPx * 0.7).toFixed(2)}px) rotate(${(microTilt * 0.75).toFixed(2)}deg)`,
            transformOrigin: '50% 100%',
            pointerEvents: 'none',
            zIndex: 1,
          }}
        >
          <svg viewBox="0 0 100 100" preserveAspectRatio="xMidYMin slice" style={{ width: '100%', height: '100%', display: 'block', overflow: 'visible' }}>
            <path fill="#FF4F04" d="M 44.5 14.0 Q 50 5.0 55.5 14.0 L 132 146 L -32 146 Z" />
            <g transform={`translate(${lookX.toFixed(2)}, ${lookY.toFixed(2)})`}>
              <g transform={`translate(42.5, 42.5) rotate(23) scale(1, ${blinkY.toFixed(2)})`}>
                <rect x="-2.8" y="-6.4" width="5.6" height="12.8" rx="2.8" fill="#FFFFFF" />
              </g>
              <g transform={`translate(57.5, 42.5) rotate(-23) scale(1, ${blinkY.toFixed(2)})`}>
                <rect x="-2.8" y="-6.4" width="5.6" height="12.8" rx="2.8" fill="#FFFFFF" />
              </g>
            </g>
          </svg>
        </div>

        <div className="auth-welcome-actions" style={{ position: 'absolute', left: 0, right: 0, bottom: 0, padding: '0 24px 28px', zIndex: 3, display: 'flex', flexDirection: 'column', gap: 10, alignItems: 'center', opacity: ctaAlpha }}>
          {welcomeNotice && (
            <div style={{ fontSize: 12.5, fontWeight: 600, color: '#FFFFFF', background: 'rgba(24,24,28,0.92)', border: '1px solid rgba(255,255,255,0.14)', borderRadius: 999, padding: '7px 14px', textAlign: 'center', maxWidth: 360 }}>
              {welcomeNotice}
            </div>
          )}
          <div style={{ width: '100%', display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
            <button
              type="button"
              disabled={oauthBusy}
              onClick={() => { void handleOAuthClick('google', 'welcome'); }}
              style={{ height: 48, borderRadius: 999, background: 'rgba(24,24,28,0.92)', border: '1px solid rgba(255,255,255,0.18)', display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 8, fontWeight: 700, fontSize: 14, color: '#FFFFFF', cursor: oauthBusy ? 'wait' : 'pointer' }}
            >
              <GoogleLogoMark />
              Google
            </button>
            <button
              type="button"
              onClick={() => { void handleOAuthClick('apple', 'welcome'); }}
              style={{ height: 48, borderRadius: 999, background: 'rgba(24,24,28,0.78)', border: '1px solid rgba(255,255,255,0.14)', display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 7, fontWeight: 600, fontSize: 14, color: 'rgba(255,255,255,0.88)', cursor: 'pointer' }}
            >
              <AppleLogoMark />
              <span>Apple</span>
              <span style={{ fontSize: 10, fontWeight: 700, padding: '2px 6px', borderRadius: 999, background: 'rgba(255,255,255,0.14)', color: 'rgba(255,255,255,0.82)' }}>Soon</span>
            </button>
          </div>
          <button
            type="button"
            className="auth-welcome-primary-btn"
            onClick={() => setStage('signup_1')}
            style={{ width: '100%', height: 52, borderRadius: 999, background: '#FFFFFF', color: '#000000', fontWeight: 800, fontSize: 16, border: 'none', cursor: 'pointer' }}
          >
            Get Started
          </button>
          <button
            type="button"
            className="auth-welcome-secondary-btn"
            onClick={() => setStage('login')}
          >
            Log in
          </button>
          <button type="button" className="auth-welcome-mobile-login-link" onClick={() => setStage('login')} style={{ fontSize: 13.5, color: 'rgba(255,255,255,0.9)', background: 'none', border: 'none', cursor: 'pointer' }}>
            Already have an account? <strong style={{ color: '#FFFFFF', textDecoration: 'underline' }}>Log in</strong>
          </button>
        </div>
      </div>
    );
  }

  // --- LOGIN ---
  if (stage === 'login') {
    const canLogin = loginId.trim().length >= 2 && loginPw.length >= 4;
    const handleLoginSubmit = async () => {
      if (loginBusy || !canLogin) return;
      const rawId = loginId.trim();
      const isPhone = looksLikePhoneNumber(rawId);
      if (!isPhone && !rawId.includes('@')) {
        setLoginErr('Enter your email address or phone number.');
        return;
      }
      if (loginPw.length < 6) {
        setLoginErr('Password must be at least 6 characters.');
        return;
      }
      setLoginBusy(true);
      setLoginErr(null);
      try {
        let uid: string | undefined;
        if (isPhone) {
          const res = await signInWithPhoneWeb({ phone: rawId, dial_code: dialCode, password: loginPw });
          if (!res.ok) {
            setLoginErr(res.error || 'Incorrect phone number or password.');
            return;
          }
          uid = (res.user as { id?: string } | undefined)?.id;
        } else {
          const { data, error } = await supabase.auth.signInWithPassword({ email: rawId, password: loginPw });
          if (error) {
            setLoginErr(friendlyError(error, 'Unable to log in right now.'));
            return;
          }
          uid = data.user?.id;
        }
        const { data: prof } = uid
          ? await supabase.from('profiles').select('display_name, handle, campus, avatar_url').eq('id', uid).maybeSingle()
          : { data: null };
        onComplete(
          String(prof?.display_name || 'Kruz User').slice(0, 50),
          String(prof?.handle || rawId.split('@')[0] || 'kruz_user'),
          String(prof?.campus || hub),
          String(prof?.avatar_url || ''),
          false,
        );
      } catch (err) {
        setLoginErr(friendlyError(err, 'Unable to log in right now.'));
      } finally {
        setLoginBusy(false);
      }
    };
    return (
      <div className="auth-step-container" style={{ position: 'absolute', inset: 0, zIndex: 120, background: 'var(--bg-canvas)', display: 'flex', flexDirection: 'column', padding: '24px 24px 20px' }}>
        <div style={{ height: 48, flexShrink: 0, position: 'relative', display: 'flex', alignItems: 'center' }}>
          <button type="button" className="top-circle-btn" onClick={() => (onCancelToApp ? onCancelToApp() : setStage('welcome'))} aria-label="Back"><ArrowLeft size={16} weight="bold" /></button>
          <div style={{ position: 'absolute', left: '50%', transform: 'translateX(-50%)' }}>
            <KruzOfficialLogo size={34} radius={9} />
          </div>
        </div>

        <form
          onSubmit={(e) => {
            e.preventDefault();
            void handleLoginSubmit();
          }}
          style={{ flex: 1, minHeight: 0, display: 'flex', flexDirection: 'column' }}
        >
          <div style={{ flex: 1, minHeight: 0, overflowY: 'auto', paddingBottom: 12 }}>
            <h1 style={{ fontSize: 28, fontWeight: 800, letterSpacing: '-0.9px', margin: '20px 0 5px', color: 'var(--ink-primary)' }}>Welcome back</h1>
            <p style={{ fontSize: 14, color: 'var(--ink-muted)', margin: '0 0 24px' }}>Pick up right where you left off.</p>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
              <div style={fieldStyle('loginId')}>
                <input
                  value={loginId}
                  onChange={(e) => { setLoginId(e.target.value); setLoginErr(null); setForgotSent(false); }}
                  onFocus={() => setFocusedField('loginId')}
                  onBlur={() => setFocusedField(null)}
                  placeholder="Email, phone, or @username"
                  autoComplete="username"
                  style={{ width: '100%', background: 'none', border: 'none', outline: 'none', color: 'var(--ink-primary)', fontSize: 15 }}
                />
              </div>
              <div style={fieldStyle('loginPw')}>
                <input
                  type={loginShowPw ? 'text' : 'password'}
                  value={loginPw}
                  onChange={(e) => { setLoginPw(e.target.value); setLoginErr(null); }}
                  onFocus={() => setFocusedField('loginPw')}
                  onBlur={() => setFocusedField(null)}
                  placeholder="Password"
                  autoComplete="current-password"
                  style={{ width: '100%', background: 'none', border: 'none', outline: 'none', color: 'var(--ink-primary)', fontSize: 15 }}
                />
                <button
                  type="button"
                  onClick={() => setLoginShowPw((v) => !v)}
                  aria-label={loginShowPw ? 'Hide password' : 'Show password'}
                  style={{ color: 'var(--ink-muted)', display: 'flex', alignItems: 'center', background: 'none', border: 'none', cursor: 'pointer', padding: 4 }}
                >
                  {loginShowPw ? <EyeSlash size={18} /> : <Eye size={18} />}
                </button>
              </div>
            </div>

            {loginErr && <div style={{ color: '#FF4F04', fontSize: 12.5, marginTop: 8 }}>{loginErr}</div>}

            <div style={{ textAlign: 'right', margin: '12px 0 20px' }}>
              <button
                type="button"
                onClick={async () => {
                  const id = loginId.trim();
                  if (!id) {
                    setLoginErr('Enter your account email or @username to receive a reset link.');
                    return;
                  }
                  setLoginErr('');
                  try {
                    const res = await fetch('https://kruz-production.up.railway.app/v1/auth/forgot-password', {
                      method: 'POST',
                      headers: { 'Content-Type': 'application/json' },
                      body: JSON.stringify({ identifier: id }),
                    });
                    const data = await res.json().catch(() => ({}));
                    if (res.ok && data?.ok !== false) {
                      setForgotSent(true);
                      return;
                    }
                    if (res.status === 503 || res.status === 429) {
                      setLoginErr(data?.error || 'Password reset email is temporarily unavailable.');
                      return;
                    }
                  } catch {
                    // Network fallback to direct Supabase recovery below for email logins
                  }
                  if (!id.includes('@') || id.startsWith('@')) {
                    setLoginErr('Enter your account email to receive a reset link.');
                    return;
                  }
                  const { error } = await supabase.auth.resetPasswordForEmail(id, {
                    redirectTo: 'https://app.kruzsocial.xyz?reset_password=1',
                  });
                  if (error) setLoginErr(friendlyError(error, 'Could not send reset link.'));
                  else setForgotSent(true);
                }}
                style={{ color: forgotSent ? '#10B981' : '#FF4F04', fontSize: 13, fontWeight: 600, background: 'none', border: 'none', cursor: 'pointer' }}
              >
                {forgotSent ? 'Reset link sent — check inbox & spam' : 'Forgot password?'}
              </button>
            </div>

            {primaryBtn(loginBusy ? 'Signing in...' : 'Log in', () => { void handleLoginSubmit(); }, canLogin && !loginBusy, 'submit')}

            <div style={{ display: 'flex', alignItems: 'center', gap: 12, margin: '22px 0 16px', color: 'var(--ink-muted)', fontSize: 12, fontWeight: 500 }}>
              <div style={{ flex: 1, height: 1, background: 'var(--border-hairline)' }} />
              or continue with
              <div style={{ flex: 1, height: 1, background: 'var(--border-hairline)' }} />
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
              <button
                type="button"
                disabled={oauthBusy}
                onClick={() => { void handleOAuthClick('google', 'login'); }}
                style={{ height: 48, borderRadius: 999, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 9, fontWeight: 600, fontSize: 14.5, color: 'var(--ink-primary)', cursor: oauthBusy ? 'wait' : 'pointer' }}
              >
                <GoogleLogoMark />
                Google
              </button>
              <button
                type="button"
                onClick={() => { void handleOAuthClick('apple', 'login'); }}
                style={{ height: 48, borderRadius: 999, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 7, fontWeight: 600, fontSize: 14.5, color: 'var(--ink-primary)', cursor: 'pointer' }}
              >
                <AppleLogoMark />
                <span>Apple</span>
                <span style={{ fontSize: 10, fontWeight: 700, padding: '2px 6px', borderRadius: 999, background: 'var(--bg-card)', color: 'var(--ink-muted)' }}>Soon</span>
              </button>
            </div>
          </div>

          <div style={{ flexShrink: 0, textAlign: 'center', paddingTop: 12, borderTop: '1px solid var(--border-hairline)', fontSize: 13.5, color: 'var(--ink-muted)' }}>
            Don&apos;t have an account?{' '}
            <button type="button" onClick={() => setStage('signup_1')} style={{ color: '#FF4F04', fontWeight: 700, background: 'none', border: 'none', cursor: 'pointer' }}>Sign up</button>
          </div>
        </form>
      </div>
    );
  }

  // --- SIGN-UP ONBOARDING (7 STEPS; 6 FOR OAUTH, SKIPPING ONLY PASSWORD) ---
  const step = Number(stage.replace('signup_', '')) || 1;
  const oauthSteps = [1, 3, 4, 5, 6, 7];
  const progressTotal = isOAuthMode ? 6 : 7;
  const progressIdx = isOAuthMode ? Math.max(1, oauthSteps.indexOf(step) + 1) : step;
  const goBack = () => {
    if (step <= 1) {
      if (isOAuthMode && onCancelOAuth) onCancelOAuth();
      else setStage('welcome');
      return;
    }
    if (isOAuthMode && step === 3) {
      setStage('signup_1');
      return;
    }
    setStage(`signup_${step - 1}` as AuthStage);
  };
  const skip = () => (step < 7 ? setStage(`signup_${step + 1}` as AuthStage) : finishSignup());
  const isLeapYear = (y: number) => (y % 4 === 0 && y % 100 !== 0) || y % 400 === 0;
  const daysInMonth = (mIdx: number, y: number) =>
    mIdx === 1 ? (isLeapYear(y) ? 29 : 28) : [3, 5, 8, 10].includes(mIdx) ? 30 : 31;
  const maxDay = daysInMonth(dobMonthIdx, dobYear);
  const safeDay = Math.min(dobDay, maxDay);
  const now = new Date();
  let rawAge = now.getFullYear() - dobYear;
  if (now.getMonth() < dobMonthIdx || (now.getMonth() === dobMonthIdx && now.getDate() < safeDay)) rawAge -= 1;
  const age = Math.max(13, Math.min(99, rawAge));
  const validDays = Array.from({ length: maxDay }, (_, i) => i + 1);

  const pwLen = pw.length >= 8;
  const pwSym = /\d|[^a-zA-Z0-9]/.test(pw);
  const pwScore = [pwLen, pwSym, pw.length >= 11 && /[A-Z]/.test(pw)].filter(Boolean).length;
  const pwColor = pwScore <= 1 ? '#FF4F04' : pwScore === 2 ? '#F59E0B' : '#10B981';
  const pwLabel = !pw ? '' : pwScore <= 1 ? 'Weak' : pwScore === 2 ? 'Good' : 'Strong';

  const handleSuggestions = verifiedSuggestions;

  return (
    <div className="auth-step-container" style={{ position: 'absolute', inset: 0, zIndex: 120, background: 'var(--bg-canvas)', display: 'flex', flexDirection: 'column', padding: '18px 22px 16px' }}>
      {/* Header: back button + 7-segment thin 3px progress bar + optional Skip */}
      <div style={{ display: 'flex', alignItems: 'center', gap: 12, height: 40, marginBottom: 8, flexShrink: 0 }}>
        <button className="top-circle-btn" onClick={goBack} aria-label="Back"><ArrowLeft size={16} weight="bold" /></button>
        <div style={{ flex: 1, display: 'flex', gap: 5 }}>
          {Array.from({ length: progressTotal }, (_, idx) => idx + 1).map((i) => (
            <div key={i} style={{ flex: 1, height: 3, borderRadius: 99, background: i <= progressIdx ? '#FF4F04' : 'var(--border-hairline)' }} />
          ))}
        </div>
        {step >= 4 && step <= 6 ? (
          <button onClick={skip} style={{ color: 'var(--ink-muted)', fontSize: 13.5, fontWeight: 600, background: 'none', border: 'none', cursor: 'pointer', minWidth: 42, textAlign: 'right' }}>Skip</button>
        ) : step === 1 ? (
          <button type="button" onClick={() => setStage('login')} style={{ color: '#FF4F04', fontSize: 13.5, fontWeight: 700, background: 'none', border: 'none', cursor: 'pointer', whiteSpace: 'nowrap' }}>Log in</button>
        ) : (
          <span style={{ width: 38 }} />
        )}
      </div>

      {/* Step 1: Account & Age */}
      {step === 1 && (
        <>
          <div style={{ flex: 1, overflowY: 'auto', minHeight: 0, paddingBottom: 4 }}>
            <h1 style={{ fontSize: 24, fontWeight: 800, letterSpacing: '-0.8px', margin: '0 0 2px', color: 'var(--ink-primary)' }}>Create your account</h1>
            <p style={{ fontSize: 13.5, color: 'var(--ink-muted)', margin: '0 0 14px' }}>
              {isOAuthMode ? `Finish setting up your Kruz account. Your ${oauthProviderLabel} email is verified, so you can skip creating a password.` : 'Tell us a few basics to get started.'}
            </p>

            {isOAuthMode ? (
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, padding: '10px 12px', borderRadius: 12, background: 'rgba(16,185,129,0.12)', border: '1px solid rgba(16,185,129,0.28)', color: '#10B981', fontSize: 12.5, fontWeight: 600, marginBottom: 12 }}>
                <Check size={14} weight="bold" />
                <span>Signed in with {oauthProviderLabel}. Just complete your details below.</span>
              </div>
            ) : (
              <>
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8, marginBottom: 10 }}>
                  <button
                    type="button"
                    disabled={oauthBusy}
                    onClick={() => { void handleOAuthClick('google', 'signup'); }}
                    style={{ height: 44, borderRadius: 999, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 8, fontWeight: 600, fontSize: 13.5, color: 'var(--ink-primary)', cursor: oauthBusy ? 'wait' : 'pointer' }}
                  >
                    <GoogleLogoMark />
                    Google
                  </button>
                  <button
                    type="button"
                    onClick={() => { void handleOAuthClick('apple', 'signup'); }}
                    style={{ height: 44, borderRadius: 999, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 6, fontWeight: 600, fontSize: 13.5, color: 'var(--ink-primary)', cursor: 'pointer' }}
                  >
                    <AppleLogoMark />
                    <span>Apple</span>
                    <span style={{ fontSize: 9.5, fontWeight: 700, padding: '2px 5px', borderRadius: 999, background: 'var(--bg-card)', color: 'var(--ink-muted)' }}>Soon</span>
                  </button>
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 12, color: 'var(--ink-muted)', fontSize: 11.5, fontWeight: 500 }}>
                  <div style={{ flex: 1, height: 1, background: 'var(--border-hairline)' }} />
                  or sign up with email
                  <div style={{ flex: 1, height: 1, background: 'var(--border-hairline)' }} />
                </div>
              </>
            )}

            <div style={{ ...fieldStyle('fullName'), height: 48 }}>
              <input
                value={fullName}
                maxLength={16}
                onChange={(e) => e.target.value.length <= 16 && setFullName(e.target.value)}
                onFocus={() => setFocusedField('fullName')}
                onBlur={() => setFocusedField(null)}
                placeholder="Full name"
                style={{ width: '100%', background: 'none', border: 'none', outline: 'none', color: 'var(--ink-primary)', fontSize: 15 }}
              />
              <span style={{ fontSize: 11.5, color: 'var(--ink-muted)', fontWeight: 500, flexShrink: 0 }}>{fullName.length}/16</span>
            </div>

            <div style={{ marginTop: 12 }}>
              <div style={{ marginBottom: 6 }}>
                <span style={{ fontSize: 13.5, fontWeight: 700, color: 'var(--ink-primary)' }}>Phone number</span>
              </div>
              <div style={{ display: 'flex', gap: 8 }}>
                <button
                  type="button"
                  onClick={() => setShowCountryPicker((v) => !v)}
                  style={{
                    height: 48,
                    padding: '0 12px',
                    borderRadius: 14,
                    background: 'var(--bg-subtle)',
                    border: `1px solid ${showCountryPicker ? '#FF4F04' : 'var(--border-hairline)'}`,
                    color: 'var(--ink-primary)',
                    fontSize: 13,
                    fontWeight: 700,
                    whiteSpace: 'nowrap',
                    flexShrink: 0,
                  }}
                >
                  {countryCode} {dialCode}
                </button>
                <div style={{ ...fieldStyle('contact'), height: 48, flex: 1 }}>
                  <input
                    value={phoneNumber}
                    onChange={(e) => { setPhoneNumber(e.target.value); setSignupErr(null); }}
                    onFocus={() => setFocusedField('contact')}
                    onBlur={() => setFocusedField(null)}
                    placeholder="803 123 4567"
                    inputMode="tel"
                    style={{ width: '100%', background: 'none', border: 'none', outline: 'none', color: 'var(--ink-primary)', fontSize: 15 }}
                  />
                </div>
              </div>
              {showCountryPicker && (
                <div style={{ display: 'flex', gap: 6, overflowX: 'auto', paddingTop: 8, scrollbarWidth: 'none' }}>
                  {COUNTRY_DIAL_CODES.map((cc) => {
                    const active = cc.code === countryCode && cc.dial === dialCode;
                    return (
                      <button
                        key={`${cc.code}-${cc.dial}`}
                        type="button"
                        onClick={() => { setCountryCode(cc.code); setDialCode(cc.dial); setShowCountryPicker(false); }}
                        style={{
                          flexShrink: 0,
                          whiteSpace: 'nowrap',
                          padding: '6px 12px',
                          borderRadius: 999,
                          fontSize: 12,
                          fontWeight: 600,
                          background: active ? '#FF4F04' : 'var(--bg-subtle)',
                          color: active ? '#FFFFFF' : 'var(--ink-primary)',
                          border: '1px solid var(--border-hairline)',
                        }}
                      >
                        {cc.label}
                      </button>
                    );
                  })}
                </div>
              )}
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: 12, marginBottom: 6 }}>
                <span style={{ fontSize: 13.5, fontWeight: 700, color: 'var(--ink-primary)' }}>Email address</span>
                {isOAuthMode && (
                  <span style={{ fontSize: 11.5, fontWeight: 600, color: '#10B981' }}>
                    Verified via {oauthProviderLabel}
                  </span>
                )}
              </div>
              <div style={{ ...fieldStyle('optEmail'), height: 48, marginBottom: 12, opacity: isOAuthMode ? 0.85 : 1 }}>
                <input
                  value={optionalEmail}
                  readOnly={isOAuthMode}
                  onChange={(e) => { if (!isOAuthMode) { setOptionalEmail(e.target.value); setSignupErr(null); } }}
                  onFocus={() => setFocusedField('optEmail')}
                  onBlur={() => setFocusedField(null)}
                  placeholder="Email address"
                  inputMode="email"
                  style={{ width: '100%', background: 'none', border: 'none', outline: 'none', color: 'var(--ink-primary)', fontSize: 15 }}
                />
                {isOAuthMode && <Check size={15} weight="bold" color="#10B981" style={{ flexShrink: 0 }} />}
              </div>
            </div>

            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 8 }}>
              <span style={{ fontSize: 14, fontWeight: 700, color: 'var(--ink-primary)' }}>Date of birth</span>
              <span style={{ fontSize: 11.5, fontWeight: 700, color: '#FF4F04', background: 'rgba(255,79,4,0.14)', borderRadius: 999, padding: '3px 9px' }}>
                {age} years old
              </span>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1.2fr 0.9fr 1.1fr', gap: 8 }}>
              {([
                { key: 'month' as const, label: 'Month', val: MONTHS[dobMonthIdx] },
                { key: 'day' as const, label: 'Day', val: String(safeDay) },
                { key: 'year' as const, label: 'Year', val: String(dobYear) },
              ]).map((item) => (
                <button
                  key={item.key}
                  onClick={() => setDobPicker((cur) => (cur === item.key ? null : item.key))}
                  style={{
                    height: 48,
                    borderRadius: 14,
                    background: 'var(--bg-subtle)',
                    border: `${dobPicker === item.key ? '1.5px' : '1px'} solid ${dobPicker === item.key ? '#FF4F04' : 'var(--border-hairline)'}`,
                    padding: '5px 12px',
                    textAlign: 'left',
                    cursor: 'pointer',
                    display: 'flex',
                    flexDirection: 'column',
                    justifyContent: 'center',
                  }}
                >
                  <span style={{ fontSize: 10, fontWeight: 500, color: dobPicker === item.key ? '#FF4F04' : 'var(--ink-muted)' }}>{item.label}</span>
                  <span style={{ fontSize: 14.5, fontWeight: 700, color: 'var(--ink-primary)' }}>{item.val}</span>
                </button>
              ))}
            </div>

            {dobPicker && (
              <div style={{ display: 'flex', gap: 7, overflowX: 'auto', padding: '10px 0 4px', scrollbarWidth: 'none' }}>
                {dobPicker === 'month' && MONTHS.map((m, i) => (
                  <button key={m} onClick={() => { setDobMonthIdx(i); setDobDay((d) => Math.min(d, daysInMonth(i, dobYear))); setDobPicker(null); }} style={{ padding: '7px 13px', borderRadius: 999, flexShrink: 0, fontSize: 13, fontWeight: 600, background: i === dobMonthIdx ? '#FF4F04' : 'var(--bg-subtle)', color: i === dobMonthIdx ? '#fff' : 'var(--ink-primary)', border: '1px solid var(--border-hairline)', cursor: 'pointer' }}>{m}</button>
                ))}
                {dobPicker === 'day' && validDays.map((d) => (
                  <button key={d} onClick={() => { setDobDay(d); setDobPicker(null); }} style={{ padding: '7px 13px', borderRadius: 999, flexShrink: 0, fontSize: 13, fontWeight: 600, background: d === safeDay ? '#FF4F04' : 'var(--bg-subtle)', color: d === safeDay ? '#fff' : 'var(--ink-primary)', border: '1px solid var(--border-hairline)', cursor: 'pointer' }}>{d}</button>
                ))}
                {dobPicker === 'year' && YEARS.map((y) => (
                  <button key={y} onClick={() => { setDobYear(y); setDobDay((d) => Math.min(d, daysInMonth(dobMonthIdx, y))); setDobPicker(null); }} style={{ padding: '7px 13px', borderRadius: 999, flexShrink: 0, fontSize: 13, fontWeight: 600, background: y === dobYear ? '#FF4F04' : 'var(--bg-subtle)', color: y === dobYear ? '#fff' : 'var(--ink-primary)', border: '1px solid var(--border-hairline)', cursor: 'pointer' }}>{y}</button>
                ))}
              </div>
            )}

            <p style={{ fontSize: 12, color: 'var(--ink-muted)', margin: '8px 0 12px' }}>Phone number and birthday stay private.</p>
            <div style={{ marginBottom: 6 }}>
              <span style={{ fontSize: 14, fontWeight: 700, color: 'var(--ink-primary)' }}>Gender</span>
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 6, marginBottom: 8 }}>
              {[
                { value: 'female', label: 'Female' },
                { value: 'male', label: 'Male' },
                { value: 'non_binary', label: 'Non-binary' },
                { value: 'prefer_not_to_say', label: 'Prefer not to say' },
              ].map((opt) => {
                const active = gender === opt.value;
                return (
                  <button
                    key={opt.value}
                    type="button"
                    onClick={() => { setGender(opt.value); setSignupErr(null); }}
                    style={{
                      height: 38,
                      borderRadius: 12,
                      background: active ? 'rgba(255,79,4,0.14)' : 'var(--bg-subtle)',
                      border: `${active ? '1.5px' : '1px'} solid ${active ? '#FF4F04' : 'var(--border-hairline)'}`,
                      color: active ? '#FF4F04' : 'var(--ink-primary)',
                      fontSize: 13,
                      fontWeight: active ? 700 : 600,
                      cursor: 'pointer',
                    }}
                  >
                    {opt.label}
                  </button>
                );
              })}
            </div>
            {signupErr && <div style={{ color: '#FF4F04', fontSize: 12.5, marginTop: 6 }}>{signupErr}</div>}
          </div>
          <p style={{ fontSize: 11.5, color: 'var(--ink-muted)', textAlign: 'center', margin: '0 0 8px', lineHeight: '16px' }}>
            {(() => {
              const siteBase = (
                (import.meta as unknown as { env?: Record<string, string | undefined> }).env?.VITE_WEBSITE_URL ||
                'https://kruzsocial.xyz'
              ).replace(/\/+$/, '');
              return (
                <>
                  By continuing, you agree to Kruz&apos;s{' '}
                  <a
                    href={`${siteBase}/terms`}
                    target="_blank"
                    rel="noopener noreferrer"
                    style={{ color: 'var(--brand)', fontWeight: 600, textDecoration: 'underline' }}
                  >
                    Terms
                  </a>
                  {' '}and{' '}
                  <a
                    href={`${siteBase}/privacy`}
                    target="_blank"
                    rel="noopener noreferrer"
                    style={{ color: 'var(--brand)', fontWeight: 600, textDecoration: 'underline' }}
                  >
                    Privacy Policy
                  </a>.
                </>
              );
            })()}
          </p>
          {primaryBtn('Next', () => {
            setSignupErr(null);
            if (fullName.trim() && !handle.trim()) {
              setHandle(fullName.trim().toLowerCase().replace(/[^a-z0-9]/g, '_').replace(/_+/g, '_').replace(/^_|_$/g, '').slice(0, 14) || 'kruz_user');
            }
            setStage(isOAuthMode ? 'signup_3' : 'signup_2');
          }, Boolean(fullName.trim()) && Boolean(normalizePhoneE164(phoneNumber.trim(), dialCode)) && EMAIL_RE.test(optionalEmail.trim()) && Boolean(gender))}
        </>
      )}

      {/* Step 2: Password */}
      {step === 2 && (
        <>
          <div style={{ flex: 1, minHeight: 0, overflowY: 'auto', paddingBottom: 12 }}>
            <h1 style={{ fontSize: 27, fontWeight: 800, letterSpacing: '-0.8px', margin: '0 0 4px', color: 'var(--ink-primary)' }}>You&apos;ll need a password</h1>
            <p style={{ fontSize: 14, color: 'var(--ink-muted)', margin: '0 0 24px' }}>Make sure it&apos;s 8 characters or more.</p>

            <div style={fieldStyle('signupPw')}>
              <input
                type={showPw ? 'text' : 'password'}
                value={pw}
                onChange={(e) => setPw(e.target.value)}
                onFocus={() => setFocusedField('signupPw')}
                onBlur={() => setFocusedField(null)}
                placeholder="Create password"
                style={{ width: '100%', background: 'none', border: 'none', outline: 'none', color: 'var(--ink-primary)', fontSize: 15 }}
              />
              <button
                onClick={() => setShowPw((v) => !v)}
                aria-label={showPw ? 'Hide password' : 'Show password'}
                style={{ color: 'var(--ink-muted)', display: 'flex', alignItems: 'center', background: 'none', border: 'none', cursor: 'pointer', padding: 4 }}
              >
                {showPw ? <EyeSlash size={18} /> : <Eye size={18} />}
              </button>
            </div>

            <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginTop: 14 }}>
              <div style={{ flex: 1, display: 'flex', gap: 6 }}>
                {[1, 2, 3].map((i) => (
                  <div key={i} style={{ flex: 1, height: 4, borderRadius: 99, background: pw && i <= Math.max(1, pwScore) ? pwColor : 'var(--bg-card)' }} />
                ))}
              </div>
              {pwLabel && <span style={{ fontSize: 12, fontWeight: 700, color: pwColor }}>{pwLabel}</span>}
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 10, marginTop: 18 }}>
              {([
                { label: 'At least 8 characters', met: pwLen },
                { label: 'Contains a number or symbol', met: pwSym },
                { label: '11+ characters with uppercase', met: pw.length >= 11 && /[A-Z]/.test(pw) },
              ]).map((chk) => (
                <div key={chk.label} style={{ display: 'flex', alignItems: 'center', gap: 10, fontSize: 13.5, fontWeight: 500, color: chk.met ? 'var(--ink-primary)' : 'var(--ink-muted)' }}>
                  <span style={{ width: 20, height: 20, borderRadius: '50%', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', background: chk.met ? 'rgba(16,185,129,0.16)' : 'var(--bg-subtle)', border: `1px solid ${chk.met ? '#10B981' : 'var(--border-hairline)'}` }}>
                    {chk.met && <Check size={11} weight="bold" color="#10B981" />}
                  </span>
                  {chk.label}
                </div>
              ))}
            </div>
          </div>
          <p style={{ fontSize: 12, color: 'var(--ink-muted)', textAlign: 'center', margin: '0 0 12px' }}>
            Use a password you don&apos;t use anywhere else.
          </p>
          {primaryBtn('Next', () => setStage('signup_3'), pwLen)}
        </>
      )}

      {/* Step 3: @Username & Photo */}
      {step === 3 && (
        <>
          <div style={{ flex: 1, overflowY: 'auto', minHeight: 0, paddingBottom: 8 }}>
            <h1 style={{ fontSize: 26, fontWeight: 800, letterSpacing: '-0.8px', margin: '0 0 4px', color: 'var(--ink-primary)' }}>What should we call you?</h1>
            <p style={{ fontSize: 13.5, color: 'var(--ink-muted)', margin: '0 0 18px' }}>Your @username is unique. You can change it up to twice every 14 days.</p>

            {/* Hidden real device image picker */}
            <input
              ref={avatarInputRef}
              type="file"
              accept="image/*"
              style={{ display: 'none' }}
              onChange={handlePickAvatarFile}
            />

            {/* Live Kruz mini profile preview card with real device photo picker */}
            <div style={{ display: 'flex', alignItems: 'center', gap: 14, padding: 14, borderRadius: 16, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', marginBottom: 22 }}>
              <button
                type="button"
                onClick={() => avatarInputRef.current?.click()}
                aria-label="Pick profile picture"
                style={{ position: 'relative', flexShrink: 0, background: 'none', border: 'none', padding: 0, cursor: 'pointer' }}
              >
                <Avatar initials={(fullName || 'K').slice(0, 2).toUpperCase()} color="#2E323B" src={avatarUrl || undefined} shape="circle" size={64} />
                <span style={{ position: 'absolute', right: -2, bottom: -2, width: 24, height: 24, borderRadius: '50%', background: '#FF4F04', border: '2px solid var(--bg-subtle)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                  <Camera size={12} weight="bold" color="#FFFFFF" />
                </span>
              </button>
              <div style={{ minWidth: 0, flex: 1 }}>
                <div style={{ fontSize: 16, fontWeight: 800, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                  {fullName.trim() || 'Your name'}
                </div>
                <div style={{ fontSize: 13, color: 'var(--ink-muted)', marginTop: 1 }}>@{handle || 'username'}</div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginTop: 8 }}>
                  <button
                    type="button"
                    onClick={() => avatarInputRef.current?.click()}
                    style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 11.5, fontWeight: 700, color: '#FF4F04', background: 'rgba(255,79,4,0.14)', borderRadius: 999, padding: '5px 11px', border: 'none', cursor: 'pointer' }}
                  >
                    <Camera size={12} weight="bold" />
                    {avatarUrl ? 'Change' : 'Add photo'}
                  </button>
                  {avatarUrl && (
                    <button
                      type="button"
                      onClick={() => { avatarFileRef.current = null; setAvatarUrl(''); setAvatarCleared(true); }}
                      style={{ fontSize: 12, fontWeight: 600, color: 'var(--ink-muted)', background: 'none', border: 'none', cursor: 'pointer', padding: 0 }}
                    >
                      Remove
                    </button>
                  )}
                </div>
              </div>
            </div>

            <div style={fieldStyle('handle')}>
              <span style={{ color: '#FF4F04', fontSize: 17, fontWeight: 800 }}>@</span>
              <input
                value={handle}
                onChange={(e) => {
                  justPickedHandleRef.current = null;
                  setHandle(e.target.value.replace(/[\r\n]/g, '').slice(0, 24));
                }}
                onFocus={() => setFocusedField('handle')}
                onBlur={() => setFocusedField(null)}
                placeholder="username"
                style={{ width: '100%', background: 'none', border: 'none', outline: 'none', color: 'var(--ink-primary)', fontSize: 15 }}
              />
              {handleStatus === 'checking' && (
                <span className="kruz-spin" style={{ width: 16, height: 16, borderRadius: '50%', border: '2px solid var(--border-strong)', borderTopColor: 'var(--ink-muted)', flexShrink: 0 }} />
              )}
              {(handleStatus === 'available' || handleStatus === 'reserved_for_you') && handleValidation.valid && (
                <span style={{ width: 20, height: 20, borderRadius: '50%', background: '#10B981', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                  <Check size={11} weight="bold" color="#FFFFFF" />
                </span>
              )}
              {(handleStatus === 'taken' || handleStatus === 'waitlist_reserved' || handleStatus === 'public_figure_reserved' || handleStatus === 'reserved' || handleStatus === 'invalid') && (
                <span style={{ width: 20, height: 20, borderRadius: '50%', background: '#EF4444', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                  <X size={10} weight="bold" color="#FFFFFF" />
                </span>
              )}
            </div>
            {handle.length > 0 && handleStatus !== 'idle' && (
              <div
                onClick={handleStatus === 'error' ? () => setHandleRetryNonce((n) => n + 1) : undefined}
                style={{
                  fontSize: 12.5,
                  fontWeight: 600,
                  color: (handleStatus === 'taken' || handleStatus === 'waitlist_reserved' || handleStatus === 'public_figure_reserved' || handleStatus === 'reserved' || handleStatus === 'invalid') ? '#EF4444' : handleStatus === 'error' ? '#FF4F04' : handleStatus === 'checking' ? 'var(--ink-muted)' : '#10B981',
                  marginTop: 8,
                  paddingLeft: 4,
                  cursor: handleStatus === 'error' ? 'pointer' : 'default',
                }}
              >
                {handleStatus === 'checking'
                  ? `Checking @${handle}...`
                  : handleStatus === 'reserved_for_you'
                    ? `@${handle} is reserved for you on the waitlist!`
                    : handleStatus === 'public_figure_reserved'
                      ? `@${handle} is reserved for a notable public figure or brand. Contact verification to claim it.`
                      : handleStatus === 'waitlist_reserved'
                        ? `@${handle} has been reserved on the waitlist. Please choose another.`
                        : handleStatus === 'taken'
                          ? `@${handle} has already been used. Please choose another.`
                          : handleStatus === 'reserved'
                            ? `@${handle} is reserved by Kruz. Pick another username.`
                            : handleStatus === 'invalid'
                              ? (handleErrMsg || 'Only letters, numbers, and underscores (_) are allowed — no spaces or signs.')
                              : handleStatus === 'error'
                                ? "Couldn't check username · Tap to retry"
                                : `@${handle} is available`}
              </div>
            )}

            <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 12, fontWeight: 600, color: 'var(--ink-muted)', marginTop: 16, marginBottom: 8 }}>
              <span>Available suggestions</span>
              {suggestionsLoading && <span className="kruz-spin" style={{ width: 11, height: 11, borderRadius: '50%', border: '1.5px solid var(--border-strong)', borderTopColor: 'var(--ink-muted)' }} />}
            </div>
            <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
              {handleSuggestions.map((s) => (
                <button
                  key={s}
                  type="button"
                  onClick={() => {
                    justPickedHandleRef.current = s;
                    setHandle(s);
                    setHandleStatus('available');
                  }}
                  style={{ padding: '7px 13px', borderRadius: 999, fontSize: 12.5, fontWeight: 600, background: handle === s ? 'var(--ink-primary)' : 'var(--bg-subtle)', color: handle === s ? 'var(--bg-canvas)' : 'var(--ink-primary)', border: 'none', cursor: 'pointer', whiteSpace: 'nowrap', flexShrink: 0 }}
                >
                  @{s}
                </button>
              ))}
            </div>
            {!suggestionsLoading && handleSuggestions.length === 0 && (
              <button
                type="button"
                onClick={() => setHandleRetryNonce((n) => n + 1)}
                style={{ marginTop: 6, background: 'none', border: 'none', color: '#FF4F04', fontSize: 12, fontWeight: 600, padding: 0, cursor: 'pointer' }}
              >
                Tap to refresh suggestions
              </button>
            )}
          </div>
          {primaryBtn('Next', () => setStage('signup_4'), handleValidation.valid && (handleStatus === 'available' || handleStatus === 'reserved_for_you'))}
        </>
      )}

      {/* Step 4: Home Hub (editorial hairline list — NOT university-only) */}
      {step === 4 && (
        <>
          <h1 style={{ fontSize: 27, fontWeight: 800, letterSpacing: '-0.8px', margin: '0 0 4px', color: 'var(--ink-primary)' }}>Pick your home hub</h1>
          <p style={{ fontSize: 14, color: 'var(--ink-muted)', margin: '0 0 14px' }}>Follow local trends in your city, campus, or community. You can only change your school or hub once every 14 days.</p>

          <div className="search-pill" style={{ marginBottom: 10, height: 44 }}>
            <MagnifyingGlass size={16} />
            <input value={hubQ} onChange={(e) => setHubQ(e.target.value)} placeholder="Search cities, campuses, or hubs..." />
          </div>

          <div style={{ display: 'flex', gap: 8, marginBottom: 8, overflowX: 'auto', scrollbarWidth: 'none' }}>
            {(['All', 'Cities', 'Universities', 'Polytechnics', 'Colleges'] as const).map((tab) => (
              <button
                key={tab}
                onClick={() => setHubFilter(tab)}
                style={{ flexShrink: 0, whiteSpace: 'nowrap', padding: '7px 14px', borderRadius: 999, fontSize: 12.5, fontWeight: 700, border: 'none', cursor: 'pointer', background: hubFilter === tab ? 'var(--ink-primary)' : 'var(--bg-subtle)', color: hubFilter === tab ? 'var(--bg-canvas)' : 'var(--ink-secondary)' }}
              >
                {tab}
              </button>
            ))}
          </div>

          <div style={{ flex: 1, overflowY: 'auto', marginBottom: 12 }}>
            {filteredHubs.map((h) => {
              const sel = hub.toLowerCase() === h.id.toLowerCase();
              return (
                <button
                  key={h.id}
                  onClick={() => setHub(h.id)}
                  style={{ width: '100%', display: 'flex', alignItems: 'center', gap: 12, padding: '11px 0', borderBottom: '1px solid var(--border-hairline)', textAlign: 'left', background: 'none', borderLeft: 'none', borderRight: 'none', borderTop: 'none', cursor: 'pointer' }}
                >
                  <CampusLogoBadge code={h.id} name={h.name} logoUrl={h.logoUrl} size={38} />
                  <div style={{ flex: 1, minWidth: 0 }}>
                    <div style={{ fontSize: 15, fontWeight: 700, color: 'var(--ink-primary)' }}>{h.name}</div>
                    <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{h.subtitle}</div>
                  </div>
                  <span style={{ width: 22, height: 22, borderRadius: '50%', background: sel ? '#FF4F04' : 'transparent', border: sel ? 'none' : '1.5px solid var(--border-hairline)', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                    {sel && <Check size={12} weight="bold" color="#fff" />}
                  </span>
                </button>
              );
            })}
          </div>
          {primaryBtn(hub ? `Continue with ${hub}` : 'Choose your school or hub', () => setStage('signup_5'), Boolean(hub))}
        </>
      )}

      {/* Step 5: Interests — Kruz 2-column categorized editorial bento grid */}
      {step === 5 && (() => {
        const ready = interests.length >= 3;
        return (
          <>
            <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', gap: 10, marginBottom: 14, flexShrink: 0 }}>
              <div style={{ minWidth: 0 }}>
                <h1 style={{ fontSize: 25, fontWeight: 800, letterSpacing: '-0.7px', lineHeight: '30px', margin: '0 0 4px', color: 'var(--ink-primary)' }}>
                  What do you want to see?
                </h1>
                <p style={{ fontSize: 13.5, color: 'var(--ink-muted)', margin: 0 }}>
                  Pick at least 3 to shape your feed.
                </p>
              </div>
              <span
                style={{
                  marginTop: 4,
                  flexShrink: 0,
                  borderRadius: 999,
                  padding: '5px 10px',
                  fontSize: 12,
                  fontWeight: 700,
                  background: ready ? 'rgba(255,79,4,0.14)' : 'var(--bg-subtle)',
                  color: ready ? '#FF4F04' : 'var(--ink-muted)',
                }}
              >
                {ready ? `${interests.length} picked` : `${interests.length}/3`}
              </span>
            </div>

            <div style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 14, paddingBottom: 12 }}>
              {INTEREST_CATEGORIES.map((cat) => (
                <div key={cat.title} style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--ink-secondary)', letterSpacing: '0.2px', paddingLeft: 2 }}>
                    {cat.title}
                  </div>
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 9 }}>
                    {cat.items.map((tile) => {
                      const sel = interests.includes(tile.id);
                      const Icon = tile.icon;
                      return (
                        <button
                          key={tile.id}
                          onClick={() => setInterests((prev) => (sel ? prev.filter((x) => x !== tile.id) : [...prev, tile.id]))}
                          style={{
                            position: 'relative',
                            textAlign: 'left',
                            borderRadius: 16,
                            padding: '12px 12px',
                            background: sel ? 'rgba(255,79,4,0.08)' : 'var(--bg-subtle)',
                            border: `${sel ? '1.5px' : '1px'} solid ${sel ? '#FF4F04' : 'var(--border-hairline)'}`,
                            display: 'flex',
                            flexDirection: 'column',
                            gap: 8,
                            cursor: 'pointer',
                            transition: 'background 0.12s, border-color 0.12s',
                          }}
                        >
                          <span
                            style={{
                              position: 'absolute',
                              top: 10,
                              right: 10,
                              width: 18,
                              height: 18,
                              borderRadius: '50%',
                              background: sel ? '#FF4F04' : 'transparent',
                              border: sel ? 'none' : '1.3px solid var(--border-hairline)',
                              display: 'inline-flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                            }}
                          >
                            {sel && <Check size={10} weight="bold" color="#FFFFFF" />}
                          </span>

                          <span
                            style={{
                              width: 30,
                              height: 30,
                              borderRadius: 9,
                              background: sel ? 'rgba(255,79,4,0.16)' : 'var(--bg-card)',
                              display: 'inline-flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                            }}
                          >
                            <Icon size={16} weight={sel ? 'fill' : 'regular'} color={sel ? '#FF4F04' : 'var(--ink-secondary)'} />
                          </span>

                          <div style={{ minWidth: 0, paddingRight: 16 }}>
                            <div style={{ fontSize: 13.5, fontWeight: 700, color: 'var(--ink-primary)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                              {tile.id}
                            </div>
                            <div style={{ fontSize: 11, color: 'var(--ink-muted)', marginTop: 1, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                              {tile.sub}
                            </div>
                          </div>
                        </button>
                      );
                    })}
                  </div>
                </div>
              ))}
              <div style={{ fontSize: 12, color: 'var(--ink-muted)', textAlign: 'center', paddingTop: 2 }}>
                You can change these anytime in Settings.
              </div>
            </div>
            <div style={{ paddingTop: 8, flexShrink: 0 }}>
              {primaryBtn('Continue', () => setStage('signup_6'), ready)}
            </div>
          </>
        );
      })()}

      {/* Step 6: Opt-in Contacts Discovery (skippable) */}
      {step === 6 && (
        <>
          <div style={{ flex: 1, overflowY: 'auto', minHeight: 0, display: 'flex', flexDirection: 'column', gap: 14, paddingTop: 12 }}>
            <h1 style={{ fontSize: 26, fontWeight: 800, letterSpacing: '-0.8px', margin: 0, color: 'var(--ink-primary)' }}>
              Find friends from your contacts
            </h1>
            <p style={{ fontSize: 14, lineHeight: 1.5, color: 'var(--ink-secondary)', margin: 0 }}>
              Get notified right away when someone you know joins Kruz — using the exact name you saved them under.
            </p>
            <div style={{ padding: 14, borderRadius: 16, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)', fontSize: 12.5, lineHeight: 1.5, color: 'var(--ink-muted)' }}>
              <strong style={{ display: 'block', color: 'var(--ink-primary)', fontSize: 13.5, marginBottom: 4 }}>Private by design</strong>
              Phone numbers are hashed privately on your device before syncing. Your address book is never shown publicly, and you can delete synced contacts anytime in Settings.
            </div>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12, padding: 14, borderRadius: 16, background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}>
              <div style={{ minWidth: 0 }}>
                <div style={{ color: 'var(--ink-primary)', fontSize: 14, fontWeight: 700 }}>Sync contacts automatically</div>
                <div style={{ color: 'var(--ink-muted)', fontSize: 12, marginTop: 2 }}>
                  {contactsSyncOn ? 'On · finds friends and notifies you when they join' : 'Off · you can turn this on anytime in Settings'}
                </div>
              </div>
              <button
                type="button"
                className={`toggle-btn ${contactsSyncOn ? 'on' : ''}`}
                onClick={() => {
                  const next = !contactsSyncOn;
                  setContactsSyncOn(next);
                  setContactsSyncEnabledWeb(next);
                }}
                aria-label="Toggle automatic contacts sync"
              >
                <span className="toggle-knob" />
              </button>
            </div>
            {contactsStatus && (
              <div style={{ fontSize: 13, fontWeight: 600, color: pendingContacts.length > 0 ? '#10B981' : 'var(--ink-secondary)' }}>
                {contactsStatus}
              </div>
            )}
          </div>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 8, paddingTop: 8, flexShrink: 0 }}>
            {isWebContactPickerSupported() && pendingContacts.length === 0 ? (
              primaryBtn(contactsBusy ? 'Reading contacts...' : 'Choose contacts to sync', async () => {
                setContactsBusy(true);
                setContactsStatus(null);
                try {
                  const picked = await pickDeviceContactsWeb(dialCode);
                  setPendingContacts(picked);
                  setContactsStatus(
                    picked.length > 0
                      ? `${picked.length} contact${picked.length === 1 ? '' : 's'} ready. We'll notify you when friends join!`
                      : 'No valid phone contacts selected.',
                  );
                } catch {
                  setContactsStatus('No problem — you can sync contacts later on the Kruz app.');
                } finally {
                  setContactsBusy(false);
                }
              }, !contactsBusy)
            ) : (
              primaryBtn('Continue', () => setStage('signup_7'), true)
            )}
            {pendingContacts.length === 0 && (
              <button
                type="button"
                onClick={() => setStage('signup_7')}
                style={{ color: 'var(--ink-muted)', fontSize: 13.5, fontWeight: 600, padding: '8px 0' }}
              >
                Continue without contacts
              </button>
            )}
          </div>
        </>
      )}

      {/* Step 7: Starter Pack (clean hairline list rows) */}
      {step === 7 && (
        <>
          <h1 style={{ fontSize: 26, fontWeight: 800, letterSpacing: '-0.8px', margin: '0 0 4px', color: 'var(--ink-primary)' }}>Start with a few favorites</h1>
          <p style={{ fontSize: 13.5, color: 'var(--ink-muted)', margin: '0 0 14px' }}>Follow at least 1 person to personalize your feed, and join Squads you like.</p>

          <div style={{ flex: 1, overflowY: 'auto', marginBottom: 12 }}>
            {starterError && !starterLoading && starterSquads.length === 0 && starterCreators.length === 0 ? (
              <div style={{ background: 'var(--bg-subtle)', borderRadius: 16, padding: 16, textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 10 }}>
                <div style={{ fontSize: 13, color: 'var(--ink-secondary)' }}>{starterError}</div>
                <button
                  type="button"
                  onClick={() => setStarterRetry((n) => n + 1)}
                  style={{ padding: '7px 16px', borderRadius: 999, fontSize: 12.5, fontWeight: 700, background: 'var(--ink-primary)', color: 'var(--bg-canvas)', border: 'none', cursor: 'pointer' }}
                >
                  Retry
                </button>
              </div>
            ) : (
              <>
                <div style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--ink-secondary)', marginBottom: 6 }}>Popular Squads</div>
                {starterLoading && starterSquads.length === 0 ? (
                  [0, 1].map((i) => (
                    <div key={i} style={{ display: 'flex', alignItems: 'center', gap: 12, padding: '11px 0' }}>
                      <div className="kruz-skeleton" style={{ width: 40, height: 40, borderRadius: 12 }} />
                      <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: 6 }}>
                        <div className="kruz-skeleton" style={{ width: '42%', height: 12, borderRadius: 6 }} />
                        <div className="kruz-skeleton" style={{ width: '70%', height: 10, borderRadius: 6 }} />
                      </div>
                    </div>
                  ))
                ) : starterSquads.length === 0 ? (
                  <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', padding: '8px 0' }}>No public Squads yet.</div>
                ) : (
                  starterSquads.map((sq) => {
                    const joined = squads.includes(sq.id);
                    return (
                      <div key={sq.id} style={{ display: 'flex', alignItems: 'center', gap: 12, padding: '11px 0', borderBottom: '1px solid var(--border-hairline)' }}>
                        <Avatar initials={sq.mono} color={sq.bg} src={sq.iconUrl} size={40} shape="square" />
                        <div style={{ flex: 1, minWidth: 0 }}>
                          <div style={{ fontWeight: 700, fontSize: 14.5, color: 'var(--ink-primary)' }}>{sq.name}</div>
                          <div style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                            {sq.desc}{sq.membersCount ? ` · ${sq.membersCount} members` : ''}
                          </div>
                        </div>
                        <button
                          onClick={() => setSquads((prev) => (joined ? prev.filter((x) => x !== sq.id) : [...prev, sq.id]))}
                          style={{ padding: '7px 14px', borderRadius: 999, fontSize: 12.5, fontWeight: 700, background: joined ? 'var(--bg-card)' : 'var(--ink-primary)', color: joined ? 'var(--ink-primary)' : 'var(--bg-canvas)', border: 'none', cursor: 'pointer', flexShrink: 0 }}
                        >
                          {joined ? 'Joined' : 'Join'}
                        </button>
                      </div>
                    );
                  })
                )}

                <div style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--ink-secondary)', margin: '18px 0 6px' }}>Creators to follow</div>
                {starterLoading && starterCreators.length === 0 ? (
                  [0, 1, 2].map((i) => (
                    <div key={i} style={{ display: 'flex', alignItems: 'center', gap: 12, padding: '11px 0' }}>
                      <div className="kruz-skeleton" style={{ width: 40, height: 40, borderRadius: '50%' }} />
                      <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: 6 }}>
                        <div className="kruz-skeleton" style={{ width: '40%', height: 12, borderRadius: 6 }} />
                        <div className="kruz-skeleton" style={{ width: '62%', height: 10, borderRadius: 6 }} />
                      </div>
                    </div>
                  ))
                ) : (
                  starterCreators.map((cr) => {
                    const fol = creators.includes(cr.handle);
                    return (
                      <div key={cr.handle} style={{ display: 'flex', alignItems: 'center', gap: 12, padding: '11px 0', borderBottom: '1px solid var(--border-hairline)' }}>
                        <Avatar initials={cr.initials} color={cr.color} src={cr.avatar} size={40} shape={cr.isOrg ? 'square' : 'circle'} />
                        <div style={{ flex: 1, minWidth: 0 }}>
                          <div style={{ display: 'flex', alignItems: 'center', gap: 4, fontWeight: 700, fontSize: 14, color: 'var(--ink-primary)' }}>
                            {cr.name}
                            {cr.verified && <VerifiedSeal size={13} variant={cr.isGov ? 'gov' : cr.isOrg ? 'org' : 'premium'} />}
                            {cr.affiliatedOrg && <AffiliateBadge orgName={cr.affiliatedOrg} avatarUrl={cr.affiliatedOrgAvatarUrl} size={13} />}
                          </div>
                          <div style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>@{cr.handle} · {cr.hub}</div>
                        </div>
                        <button
                          onClick={() => setCreators((prev) => (fol ? prev.filter((x) => x !== cr.handle) : [...prev, cr.handle]))}
                          style={{ padding: '7px 14px', borderRadius: 999, fontSize: 12.5, fontWeight: 700, background: fol ? 'var(--bg-card)' : 'var(--ink-primary)', color: fol ? 'var(--ink-primary)' : 'var(--bg-canvas)', border: 'none', cursor: 'pointer', flexShrink: 0 }}
                        >
                          {fol ? 'Following' : 'Follow'}
                        </button>
                      </div>
                    );
                  })
                )}
              </>
            )}
          </div>
          {(() => {
            const needsFollow = starterCreators.length > 0 && creators.length === 0;
            const canFinish = !signupBusy && !starterLoading && !needsFollow && !(Boolean(starterError) && starterCreators.length === 0);
            return (
              <>
                {signupErr ? (
                  <div style={{ color: '#FF4F04', fontSize: 12.5, marginBottom: 8 }}>{signupErr}</div>
                ) : needsFollow ? (
                  <div style={{ color: '#FF4F04', fontSize: 12.5, fontWeight: 600, marginBottom: 8 }}>Follow at least 1 person to continue</div>
                ) : creators.length > 0 ? (
                  <div style={{ color: '#10B981', fontSize: 12.5, fontWeight: 600, marginBottom: 8 }}>
                    Following {creators.length} {creators.length === 1 ? 'person' : 'people'}
                  </div>
                ) : null}
                {primaryBtn(signupBusy ? 'Creating account...' : 'Enter Kruz', () => { void finishSignup(); }, canFinish)}
              </>
            );
          })()}
        </>
      )}
    </div>
  );
}
