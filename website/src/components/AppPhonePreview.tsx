import React, { useEffect, useId, useMemo, useState } from 'react';
import {
  ArrowLeft,
  BarChart2,
  Bell,
  Bookmark,
  Camera,
  CheckCircle2,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  Eye,
  EyeOff,
  Forward,
  Heart,
  Home,
  Lock,
  MessageCircle,
  Mic,
  MoreHorizontal,
  Music2,
  Phone,
  Pin,
  PlayCircle,
  Plus,
  Radio,
  Repeat2,
  Search,
  Send,
  Shield,
  SlidersHorizontal,
  Smile,
  Users,
  Video,
} from 'lucide-react';
import { YUBO_ASSETS } from '../data/yuboData';
import './appPhonePreview.css';

type AppTab = 'pulse' | 'squads' | 'vibe' | 'reels' | 'chat';
const AUTO_CYCLE_TABS: AppTab[] = ['pulse', 'squads', 'vibe', 'reels', 'chat'];

// Exact SVG marks from web/src/components/KruzBrandMotion.tsx & web/src/components/Icons.tsx
function KruzOfficialTile({ size = 20, radius = 6 }: { size?: number; radius?: number }) {
  return (
    <span
      role="img"
      aria-label="Kruz"
      style={{
        width: size,
        height: size,
        borderRadius: radius,
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        flexShrink: 0,
      }}
    >
      <svg viewBox="4 10 92 80" width={size} height={Math.round(size * (80 / 92))} fill="none" aria-hidden="true">
        <path
          fill="#FF4F04"
          d="M 44.8 18.8 Q 50 10 55.2 18.8 L 89.2 78.6 Q 94.2 87.3 84.2 87.3 L 15.8 87.3 Q 5.8 87.3 10.8 78.6 Z"
        />
        <g transform="rotate(23 42.2 43.2)">
          <rect x="39.4" y="36.8" width="5.6" height="12.8" rx="2.8" fill="#FFFFFF" />
        </g>
        <g transform="rotate(-23 57.8 43.2)">
          <rect x="55.0" y="36.8" width="5.6" height="12.8" rx="2.8" fill="#FFFFFF" />
        </g>
      </svg>
    </span>
  );
}

const SEAL_PATH =
  'M20.396 11c-.018-.646-.215-1.275-.57-1.816-.354-.54-.852-.972-1.438-1.246.223-.607.27-1.264.14-1.897-.131-.634-.437-1.218-.882-1.687-.47-.445-1.053-.75-1.687-.882-.633-.13-1.29-.083-1.897.14-.273-.587-.704-1.086-1.245-1.44S11.647 1.62 11 1.604c-.646.017-1.273.213-1.813.568s-.969.854-1.24 1.44c-.608-.223-1.267-.272-1.902-.14-.635.13-1.22.436-1.69.882-.445.47-.749 1.055-.878 1.688-.13.633-.08 1.29.144 1.896-.587.274-1.087.705-1.443 1.245-.356.54-.555 1.17-.574 1.817.02.647.218 1.276.574 1.817.356.54.856.972 1.443 1.245-.224.606-.274 1.263-.144 1.896.13.634.433 1.218.877 1.688.47.443 1.054.747 1.687.878.633.132 1.29.084 1.897-.136.274.586.705 1.084 1.246 1.439.54.354 1.17.551 1.816.569.647-.016 1.276-.213 1.817-.567s.972-.854 1.245-1.44c.604.239 1.266.296 1.903.164.636-.132 1.22-.447 1.68-.907.46-.46.776-1.044.908-1.681s.075-1.299-.165-1.903c.586-.274 1.084-.705 1.439-1.246.354-.54.551-1.17.569-1.816z';
const CHECK_PATH = 'M9.662 14.85l-3.429-3.428 1.293-1.302 2.072 2.072 4.4-4.794 1.347 1.246z';

function VerifiedSeal({ size = 11.5, org = false }: { size?: number; org?: boolean }) {
  const uid = useId().replace(/:/g, '');
  return (
    <svg width={size} height={size} viewBox="0 0 22 22" fill="none" aria-label="Verified" style={{ flexShrink: 0 }}>
      {org && (
        <defs>
          <linearGradient id={`kzo-${uid}`} x1="2.5" y1="2" x2="19.5" y2="20" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stopColor="#FFD1B3" />
            <stop offset="35%" stopColor="#FF7A45" />
            <stop offset="75%" stopColor="#FF4F04" />
            <stop offset="100%" stopColor="#C93300" />
          </linearGradient>
        </defs>
      )}
      <path d={SEAL_PATH} fill={org ? `url(#kzo-${uid})` : '#FF5A36'} />
      <path d={CHECK_PATH} fill="#FFFFFF" />
    </svg>
  );
}

function KzCoinMark({ size = 10.5 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" aria-hidden="true" style={{ flexShrink: 0 }}>
      <circle cx="12" cy="12" r="10.25" fill="#18181D" stroke="rgba(255,255,255,0.22)" strokeWidth="1.5" />
      <path
        d="M8.7 7.2v9.6M8.9 12.1l5.2-4.8M11.1 10.2l3.8 6.6"
        stroke="#FFFFFF"
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <circle cx="16.9" cy="7.6" r="1.7" fill="#FF5A36" />
    </svg>
  );
}

function VoteArrow({ active = false, down = false, size = 12 }: { active?: boolean; down?: boolean; size?: number }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      aria-hidden="true"
      style={{ display: 'block', transform: down ? 'rotate(180deg)' : undefined }}
    >
      <path
        d="M10.6 4.2 Q12 2.5 13.4 4.2 L19.6 11.3 Q20.6 12.5 19.0 12.5 L16.1 12.5 Q15.2 12.5 15.2 13.4 L15.2 18.6 Q15.2 20.5 13.3 20.5 L10.7 20.5 Q8.8 20.5 8.8 18.6 L8.8 13.4 Q8.8 12.5 7.9 12.5 L5.0 12.5 Q3.4 12.5 4.4 11.3 Z"
        fill={active ? 'currentColor' : 'none'}
        stroke="currentColor"
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
}

function DemoAvatar({
  src,
  initials,
  color = '#2E323B',
  size = 32,
  square = false,
}: {
  src?: string;
  initials?: string;
  color?: string;
  size?: number;
  square?: boolean;
}) {
  const radius = square ? Math.round(size * 0.26) : size;
  if (src) {
    return (
      <img
        src={src}
        alt=""
        style={{
          width: size,
          height: size,
          borderRadius: radius,
          objectFit: 'cover',
          flexShrink: 0,
          display: 'block',
        }}
      />
    );
  }
  return (
    <span
      style={{
        width: size,
        height: size,
        borderRadius: radius,
        background: color,
        color: '#F4F4F6',
        fontSize: Math.round(size * 0.36),
        fontWeight: 800,
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        flexShrink: 0,
      }}
    >
      {initials}
    </span>
  );
}

// ── Rich 100% Original Demo Data (zero data from user screenshots) ──

interface DemoPulsePost {
  id: string;
  author: string;
  handle: string;
  timeAgo: string;
  campus: 'UNILAG' | 'OAU' | 'UI';
  following: boolean;
  verified?: boolean;
  org?: boolean;
  src?: string;
  initials?: string;
  color?: string;
  body: string;
  replies: number;
  likes: number;
  reposts: number;
  views: number;
  image?: string;
  space?: { title: string; listeners: number; host: string; campus: string };
  quote?: { name: string; handle: string; body: string; color: string; initials: string };
  poll?: { endsIn: string; options: { id: string; label: string; votes: number }[] };
}

const DEMO_STORIES = [
  { id: 'self', label: 'Your story', src: YUBO_ASSETS.friendsMealPortrait, self: true },
  { id: 'ada', label: 'Ada', src: YUBO_ASSETS.avatarBeanie },
  { id: 'zainab', label: 'Zainab', src: YUBO_ASSETS.avatarSmile },
  { id: 'chidi', label: 'Chidi', src: YUBO_ASSETS.blogObsession },
  { id: 'dami', label: 'Dami', src: YUBO_ASSETS.avatarHoney },
  { id: 'seyi', label: 'Seyi', src: YUBO_ASSETS.avatarLiveFriends },
];

const DEMO_PULSE_POSTS: DemoPulsePost[] = [
  {
    id: 'p1',
    author: 'Ada Okafor',
    handle: 'adaokafor',
    timeAgo: '12m',
    campus: 'UNILAG',
    following: true,
    verified: true,
    src: YUBO_ASSETS.avatarBeanie,
    body: 'Who is joining the late-night design critique on campus tonight? Dropping the deck shortly.',
    replies: 7,
    likes: 48,
    reposts: 9,
    views: 312,
  },
  {
    id: 'p2',
    author: 'Chidi Nnadi',
    handle: 'chidi',
    timeAgo: '38m',
    campus: 'UNILAG',
    following: true,
    initials: 'CN',
    color: '#1F3A32',
    body: '',
    replies: 5,
    likes: 21,
    reposts: 3,
    views: 184,
    space: { title: 'Exam week study playlist & Q&A', listeners: 34, host: 'Chidi Nnadi', campus: 'UNILAG' },
  },
  {
    id: 'p3',
    author: 'Zainab Bello',
    handle: 'zainab',
    timeAgo: '1h',
    campus: 'OAU',
    following: true,
    verified: true,
    src: YUBO_ASSETS.avatarSmile,
    body: 'Sunset by the lagoon hit different after today’s studio session.',
    image: YUBO_ASSETS.heroFriendsGroup,
    replies: 14,
    likes: 126,
    reposts: 18,
    views: 640,
  },
  {
    id: 'p4',
    author: 'Dami Adeyemi',
    handle: 'dami_live',
    timeAgo: '2h',
    campus: 'UNILAG',
    following: false,
    src: YUBO_ASSETS.avatarHoney,
    body: 'Which hangout should host Friday’s acoustic listening room?',
    replies: 19,
    likes: 57,
    reposts: 6,
    views: 420,
    poll: {
      endsIn: '18h left',
      options: [
        { id: 'a', label: 'New Hall Courtyard', votes: 64 },
        { id: 'b', label: 'Lagoon Front', votes: 112 },
        { id: 'c', label: 'Online Audio Space', votes: 38 },
      ],
    },
  },
  {
    id: 'p5',
    author: 'Tobi Mensah',
    handle: 'tobi_m',
    timeAgo: '3h',
    campus: 'UI',
    following: true,
    verified: true,
    org: true,
    initials: 'TM',
    color: '#312E81',
    body: 'Top spot for quick lunch between lectures?',
    quote: {
      name: 'Campus Eats',
      handle: 'campuseats',
      body: 'Weekly student ranking: 6 affordable spots open past 8pm.',
      color: '#FF5A36',
      initials: 'CE',
    },
    replies: 9,
    likes: 63,
    reposts: 11,
    views: 508,
  },
  {
    id: 'p6',
    author: 'Seyi Balogun',
    handle: 'seyib',
    timeAgo: '5h',
    campus: 'UNILAG',
    following: false,
    src: YUBO_ASSETS.avatarLiveFriends,
    body: 'Just posted our indie film teaser to Reels — shot everything on a single phone.',
    replies: 11,
    likes: 84,
    reposts: 15,
    views: 729,
  },
];

const DEMO_SQUAD_POSTS = [
  {
    id: 's1',
    comm: 'k/builders',
    mono: 'BL',
    bg: '#312E81',
    time: '1h',
    author: 'dami_live',
    src: YUBO_ASSETS.avatarHoney,
    verified: false,
    anon: false,
    title: 'Shipped our campus shuttle tracker overnight',
    flair: 'Showcase',
    flairBg: 'rgba(255,90,54,0.16)',
    flairInk: '#FF5A36',
    body: 'Live ETA updates for Akoka and Yaba stops — open for UI feedback.',
    baseScore: 27,
    replies: 8,
    reposts: 5,
    views: 194,
  },
  {
    id: 's2',
    comm: 'k/unilag',
    mono: 'UL',
    bg: '#FF5A36',
    time: '3h',
    author: 'adaokafor',
    src: YUBO_ASSETS.avatarBeanie,
    verified: true,
    anon: false,
    title: 'Best quiet spot with fast Wi-Fi around 7pm?',
    flair: 'Campus Life',
    flairBg: 'rgba(129,140,248,0.16)',
    flairInk: '#A5B4FC',
    body: 'Need a calm corner for a quick group Space tonight before rehearsals.',
    baseScore: 15,
    replies: 11,
    reposts: 2,
    views: 126,
  },
  {
    id: 's3',
    comm: 'k/confessions',
    mono: 'CF',
    bg: '#1F2937',
    time: '4h',
    author: 'anonymous',
    src: undefined,
    verified: false,
    anon: true,
    title: 'Hot take: 8am Monday labs should be illegal',
    flair: 'Mask Mode',
    flairBg: 'rgba(255,90,54,0.14)',
    flairInk: '#FF5A36',
    body: 'Half the row is still mentally on Sunday evening.',
    baseScore: 44,
    replies: 23,
    reposts: 7,
    views: 412,
  },
  {
    id: 's4',
    comm: 'k/music',
    mono: 'MS',
    bg: '#065F46',
    time: '6h',
    author: 'zainab',
    src: YUBO_ASSETS.avatarSmile,
    verified: true,
    anon: false,
    title: 'Drop one track that never leaves your study queue',
    flair: 'Playlist',
    flairBg: 'rgba(34,197,94,0.16)',
    flairInk: '#4ADE80',
    body: 'Building a 2-hour lo-fi + alté mix for the weekend Space.',
    baseScore: 31,
    replies: 19,
    reposts: 4,
    views: 288,
  },
];

const DEMO_REELS = [
  {
    id: 'r1',
    name: 'Zainab',
    handle: 'zainab',
    campus: 'UNILAG',
    verified: true,
    avatar: YUBO_ASSETS.avatarSmile,
    image: YUBO_ASSETS.heroFriendsGroup,
    caption: 'Golden hour walk by the lagoon',
    audio: 'Lagos Dusk — Live',
    likes: 141,
    comments: 18,
    saves: 28,
    shares: 11,
  },
  {
    id: 'r2',
    name: 'Seyi',
    handle: 'seyib',
    campus: 'OAU',
    verified: false,
    avatar: YUBO_ASSETS.avatarLiveFriends,
    image: YUBO_ASSETS.friendsMealPortrait,
    caption: 'Behind the scenes: night market food run',
    audio: 'Friday Groove — Mix',
    likes: 96,
    comments: 12,
    saves: 19,
    shares: 7,
  },
  {
    id: 'r3',
    name: 'Ada',
    handle: 'adaokafor',
    campus: 'UI',
    verified: true,
    avatar: YUBO_ASSETS.avatarBeanie,
    image: YUBO_ASSETS.blogObsession,
    caption: 'Three camera tricks for cleaner portraits',
    audio: 'Studio Beat 04',
    likes: 204,
    comments: 29,
    saves: 54,
    shares: 22,
  },
];

interface DemoInboxItem {
  id: string;
  name: string;
  initials: string;
  color: string;
  src?: string;
  preview: string;
  time: string;
  pinned?: boolean;
  verified?: boolean;
  unread?: number;
  isGroup?: boolean;
  isRequest?: boolean;
  isPayment?: boolean;
}

const DEMO_INBOX: DemoInboxItem[] = [
  { id: 'ada', name: 'Ada Okafor', initials: 'AO', color: '#2B3A42', src: YUBO_ASSETS.avatarBeanie, preview: 'Are we still jumping on the Space?', time: '14:22', pinned: true, verified: true, unread: 2 },
  { id: 'study', name: 'Design Crew', initials: 'DC', color: '#312E81', preview: 'Dami shared tonight’s deck', time: '13:05', pinned: true, isGroup: true },
  { id: 'zainab', name: 'Zainab Bello', initials: 'ZB', color: '#3F2B38', src: YUBO_ASSETS.avatarSmile, preview: 'Sent ₦2,500.00 · Split dinner', time: '11:48', verified: true, isPayment: true },
  { id: 'chidi', name: 'Chidi Nnadi', initials: 'CN', color: '#1F3A32', preview: 'Catch up after the lab?', time: '09:14', unread: 1 },
  { id: 'music', name: 'Late Night Radio', initials: 'LR', color: '#7C2D12', preview: 'Audio Space starts at 9pm', time: 'Yesterday', isGroup: true },
  { id: 'kelvin', name: 'Kelvin O.', initials: 'KO', color: '#334155', preview: 'Hey, saw your Squad post!', time: 'Yesterday', isRequest: true },
];

interface ThreadMsg {
  id: string;
  sender: string;
  text: string;
  mine?: boolean;
  amount?: string;
}

const INITIAL_THREADS: Record<string, ThreadMsg[]> = {
  ada: [
    { id: 'a1', sender: 'Ada Okafor', text: 'Hey! Are we still jumping on the Space tonight?' },
    { id: 'a2', sender: 'You', text: 'Yes, logging in around 8pm.', mine: true },
    { id: 'a3', sender: 'Ada Okafor', text: 'For snacks & drinks', amount: '₦2,500.00' },
  ],
  zainab: [
    { id: 'z1', sender: 'Zainab Bello', text: 'Split dinner receipt', amount: '₦2,500.00' },
    { id: 'z2', sender: 'You', text: 'Got it, thanks!', mine: true },
  ],
};

function fmtCount(n: number) {
  if (n >= 1000) return `${(n / 1000).toFixed(1).replace(/\.0$/, '')}K`;
  return String(n);
}

export function AppPhonePreview() {
  const [activeTab, setActiveTab] = useState<AppTab>('pulse');
  const [autoPlay, setAutoPlay] = useState(true);

  // Home / Pulse state
  const [pulseFilter, setPulseFilter] = useState<'For You' | 'UNILAG' | 'Following' | 'Live'>('For You');
  const [likedIds, setLikedIds] = useState<Record<string, boolean>>({ p1: true, p3: true });
  const [repostedIds, setRepostedIds] = useState<Record<string, boolean>>({ p3: true });
  const [savedIds, setSavedIds] = useState<Record<string, boolean>>({});
  const [pollVotes, setPollVotes] = useState<Record<string, string>>({ p4: 'b' });

  // Squads state
  const [squadFilter, setSquadFilter] = useState<'All' | 'k/builders' | 'k/unilag'>('All');
  const [squadVotes, setSquadVotes] = useState<Record<string, -1 | 0 | 1>>({ s1: 1, s2: 0, s3: 1, s4: 0 });
  const [squadJoined, setSquadJoined] = useState<Record<string, boolean>>({ s1: true, s2: false, s3: true, s4: false });

  // VibeMatch state
  const [vibeMode, setVibeMode] = useState<'video' | 'voice'>('video');
  const [vibeTopic, setVibeTopic] = useState('Any');
  const [vibeMatching, setVibeMatching] = useState(false);

  // Reels state
  const [reelIdx, setReelIdx] = useState(0);
  const [reelLikes, setReelLikes] = useState<Record<string, boolean>>({ r1: true });
  const [reelSaves, setReelSaves] = useState<Record<string, boolean>>({});

  // Chat state
  const [chatTab, setChatTab] = useState<'All' | 'Unread' | 'Groups' | 'Requests'>('All');
  const [chatSearch, setChatSearch] = useState('');
  const [openThreadId, setOpenThreadId] = useState<string | null>(null);
  const [chatDraft, setChatDraft] = useState('');
  const [threads, setThreads] = useState<Record<string, ThreadMsg[]>>(INITIAL_THREADS);

  useEffect(() => {
    if (!autoPlay || openThreadId || vibeMatching) return;
    const timer = window.setInterval(() => {
      setActiveTab((prev) => {
        const idx = AUTO_CYCLE_TABS.indexOf(prev);
        return AUTO_CYCLE_TABS[(idx + 1) % AUTO_CYCLE_TABS.length];
      });
    }, 5200);
    return () => window.clearInterval(timer);
  }, [autoPlay, openThreadId, vibeMatching]);

  const selectTab = (tab: AppTab) => {
    setAutoPlay(false);
    setOpenThreadId(null);
    setVibeMatching(false);
    setActiveTab(tab);
  };

  const visiblePulsePosts = useMemo(() => {
    if (pulseFilter === 'For You') return DEMO_PULSE_POSTS;
    if (pulseFilter === 'UNILAG') return DEMO_PULSE_POSTS.filter((p) => p.campus === 'UNILAG');
    if (pulseFilter === 'Following') return DEMO_PULSE_POSTS.filter((p) => p.following);
    return DEMO_PULSE_POSTS.filter((p) => Boolean(p.space));
  }, [pulseFilter]);

  const visibleSquadPosts = useMemo(() => {
    if (squadFilter === 'All') return DEMO_SQUAD_POSTS;
    return DEMO_SQUAD_POSTS.filter((p) => p.comm === squadFilter);
  }, [squadFilter]);

  const visibleInbox = useMemo(() => {
    const q = chatSearch.trim().toLowerCase();
    return DEMO_INBOX.filter((item) => {
      if (chatTab === 'Unread' && !item.unread) return false;
      if (chatTab === 'Groups' && !item.isGroup) return false;
      if (chatTab === 'Requests' && !item.isRequest) return false;
      if (q && !`${item.name} ${item.preview}`.toLowerCase().includes(q)) return false;
      return true;
    });
  }, [chatTab, chatSearch]);

  const activeReel = DEMO_REELS[reelIdx];
  const openThreadPeer = DEMO_INBOX.find((i) => i.id === openThreadId) || DEMO_INBOX[0];
  const openThreadMsgs = openThreadId
    ? threads[openThreadId] || [{ id: 'init', sender: openThreadPeer.name, text: openThreadPeer.preview }]
    : [];

  const sendMessage = (e: React.FormEvent) => {
    e.preventDefault();
    const clean = chatDraft.trim();
    if (!clean || !openThreadId) return;
    setAutoPlay(false);
    setThreads((prev) => ({
      ...prev,
      [openThreadId]: [
        ...(prev[openThreadId] || [{ id: 'init', sender: openThreadPeer.name, text: openThreadPeer.preview }]),
        { id: `m-${Date.now()}`, sender: 'You', text: clean, mine: true },
      ],
    }));
    setChatDraft('');
  };

  return (
    <div className="kz-phone-app">
      {/* ─── TOP BAR (Home / Squads / Chat Inbox) ─── */}
      {(activeTab === 'pulse' || activeTab === 'squads' || (activeTab === 'chat' && !openThreadId)) && (
        <div className="kz-top-bar">
          <div className="kz-top-bar-left">
            {activeTab === 'pulse' && (
              <span className="kz-wordmark">
                <KruzOfficialTile size={19} radius={5} />
                <span>
                  kruz<span className="kz-wordmark-dot">.</span>
                </span>
              </span>
            )}
            {activeTab === 'squads' && <span className="kz-top-title">Squads</span>}
            {activeTab === 'chat' && <span className="kz-top-title">Messages</span>}
          </div>

          <div className="kz-top-right">
            {activeTab === 'pulse' && (
              <>
                <span className="kz-top-circle-btn" aria-hidden="true"><Search size={13} /></span>
                <span className="kz-top-circle-btn" aria-hidden="true"><Plus size={14} /></span>
                <span className="kz-top-circle-btn" aria-hidden="true">
                  <Bell size={13} />
                  <span className="kz-badge-dot" />
                </span>
                <DemoAvatar src={YUBO_ASSETS.friendsMealPortrait} size={27} />
              </>
            )}
            {activeTab === 'squads' && (
              <>
                <span className="kz-top-circle-btn" aria-hidden="true"><Plus size={14} /></span>
                <span className="kz-top-circle-btn" aria-hidden="true"><Search size={13} /></span>
                <DemoAvatar src={YUBO_ASSETS.friendsMealPortrait} size={27} />
              </>
            )}
            {activeTab === 'chat' && (
              <>
                <button type="button" className="kz-top-pill-accent" onClick={() => setAutoPlay(false)}>
                  <Users size={11} />
                  New group
                </button>
                <button type="button" className="kz-top-pill-muted" onClick={() => setAutoPlay(false)}>
                  <Plus size={11} />
                  New
                </button>
              </>
            )}
          </div>
        </div>
      )}

      {/* ─── HOME / PULSE TAB ─── */}
      {activeTab === 'pulse' && (
        <div className="flex-1 flex flex-col min-h-0">
          <div className="kz-pill-strip">
            {(['For You', 'UNILAG', 'Following', 'Live'] as const).map((pill) => (
              <button
                key={pill}
                type="button"
                className={`kz-filter-pill ${pulseFilter === pill ? 'active' : ''}`}
                onClick={() => {
                  setAutoPlay(false);
                  setPulseFilter(pill);
                }}
              >
                {pill === 'Live' && <span style={{ width: 6, height: 6, borderRadius: '50%', background: '#FF5A36' }} />}
                {pill === 'Live' ? 'Live (3)' : pill}
              </button>
            ))}
          </div>

          <div className="kz-scroll-body">
            {/* Stories Rail */}
            <div className="kz-stories-rail">
              {DEMO_STORIES.map((st) => (
                <button key={st.id} type="button" className="kz-story-item" onClick={() => setAutoPlay(false)}>
                  <div className={`kz-story-ring ${st.self ? 'is-self' : 'has-story'}`}>
                    <img src={st.src} alt="" className="kz-story-img" />
                    {st.self && (
                      <span className="kz-story-plus">
                        <Plus size={9} strokeWidth={3} />
                      </span>
                    )}
                  </div>
                  <span className="kz-story-label">{st.label}</span>
                </button>
              ))}
            </div>

            {visiblePulsePosts.map((post) => {
              const liked = Boolean(likedIds[post.id]);
              const reposted = Boolean(repostedIds[post.id]);
              const saved = Boolean(savedIds[post.id]);
              const userChoice = pollVotes[post.id];
              const totalVotes = post.poll
                ? post.poll.options.reduce((s, o) => s + o.votes + (userChoice === o.id ? 1 : 0), 0)
                : 0;
              const maxVotes = post.poll
                ? Math.max(...post.poll.options.map((o) => o.votes + (userChoice === o.id ? 1 : 0)))
                : 0;

              return (
                <article key={post.id} className="kz-card">
                  <div className="kz-card-head">
                    <DemoAvatar src={post.src} initials={post.initials} color={post.color} size={31} square={post.org} />
                    <div style={{ minWidth: 0, flex: 1 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 3, minWidth: 0 }}>
                        <span className="kz-author-name">{post.author}</span>
                        {post.verified && <VerifiedSeal size={11} org={post.org} />}
                      </div>
                      <div className="kz-author-sub">@{post.handle} · {post.timeAgo}</div>
                    </div>
                    <MoreHorizontal size={14} color="#6E6E78" style={{ flexShrink: 0 }} />
                  </div>

                  {post.body && <div className="kz-card-body">{post.body}</div>}

                  {post.image && (
                    <div className="kz-media-frame">
                      <img src={post.image} alt="" loading="lazy" />
                    </div>
                  )}

                  {post.space && (
                    <div className="kz-space-card">
                      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                        <span className="kz-space-pill"><Radio size={9.5} /> LIVE</span>
                        <span style={{ fontSize: 10, color: '#9A9AA3', fontWeight: 600 }}>{post.space.listeners} tuned in</span>
                      </div>
                      <div style={{ fontSize: 12.5, fontWeight: 700, color: '#F4F4F6' }}>{post.space.title}</div>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 5, fontSize: 10, color: '#9A9AA3' }}>
                        <DemoAvatar initials="CN" color="#1F3A32" size={16} />
                        <strong style={{ color: '#F4F4F6' }}>{post.space.host}</strong>
                        <span style={{ padding: '1px 5px', borderRadius: 99, background: '#1E1E23', fontSize: 9 }}>Host</span>
                        <span>· {post.space.campus}</span>
                      </div>
                    </div>
                  )}

                  {post.poll && (
                    <div className="kz-poll">
                      {post.poll.options.map((opt) => {
                        const votes = opt.votes + (userChoice === opt.id ? 1 : 0);
                        const pct = totalVotes > 0 ? Math.round((votes / totalVotes) * 100) : 0;
                        const isWinner = Boolean(userChoice) && votes === maxVotes;
                        return (
                          <button
                            key={opt.id}
                            type="button"
                            className={`kz-poll-row ${userChoice ? 'voted' : ''} ${isWinner ? 'winner' : ''}`}
                            onClick={() => {
                              setAutoPlay(false);
                              setPollVotes((p) => ({ ...p, [post.id]: opt.id }));
                            }}
                          >
                            {userChoice && <span className="kz-poll-bar" style={{ width: `${pct}%` }} />}
                            <span>
                              {opt.label}
                              {userChoice === opt.id && <CheckCircle2 size={12} color="#FF5A36" />}
                            </span>
                            {userChoice && <span>{pct}%</span>}
                          </button>
                        );
                      })}
                      <span style={{ fontSize: 9.5, color: '#6E6E78' }}>
                        {totalVotes} votes · {post.poll.endsIn}
                      </span>
                    </div>
                  )}

                  {post.quote && (
                    <div className="kz-quote-card">
                      <div style={{ display: 'flex', alignItems: 'center', gap: 4, fontSize: 10 }}>
                        <DemoAvatar initials={post.quote.initials} color={post.quote.color} size={15} square />
                        <strong style={{ color: '#F4F4F6' }}>{post.quote.name}</strong>
                        <span style={{ color: '#6E6E78' }}>@{post.quote.handle}</span>
                      </div>
                      <div style={{ fontSize: 11, color: '#9A9AA3' }}>{post.quote.body}</div>
                    </div>
                  )}

                  <div className="kz-card-footer">
                    <div className="kz-footer-left">
                      <span className="kz-action"><MessageCircle size={12.5} /> {post.replies}</span>
                      <button
                        type="button"
                        className={`kz-action ${liked ? 'liked' : ''}`}
                        onClick={() => {
                          setAutoPlay(false);
                          setLikedIds((p) => ({ ...p, [post.id]: !p[post.id] }));
                        }}
                      >
                        <Heart size={12.5} fill={liked ? '#FF5A36' : 'none'} />
                        {fmtCount(post.likes + (liked ? 1 : 0))}
                      </button>
                      <button
                        type="button"
                        className={`kz-action ${reposted ? 'reposted' : ''}`}
                        onClick={() => {
                          setAutoPlay(false);
                          setRepostedIds((p) => ({ ...p, [post.id]: !p[post.id] }));
                        }}
                      >
                        <Repeat2 size={13.5} />
                        {fmtCount(post.reposts + (reposted ? 1 : 0))}
                      </button>
                      <span className="kz-action"><BarChart2 size={12} /> {fmtCount(post.views)}</span>
                    </div>
                    <div className="kz-footer-right">
                      <span className="kz-pill-btn"><KzCoinMark size={9.5} /> KZ</span>
                      <button
                        type="button"
                        className={`kz-action ${saved ? 'bookmarked' : ''}`}
                        onClick={() => {
                          setAutoPlay(false);
                          setSavedIds((p) => ({ ...p, [post.id]: !p[post.id] }));
                        }}
                        aria-label="Bookmark"
                      >
                        <Bookmark size={12} fill={saved ? '#F4F4F6' : 'none'} />
                      </button>
                      <span className="kz-action"><Forward size={12} /></span>
                    </div>
                  </div>
                </article>
              );
            })}
          </div>
        </div>
      )}

      {/* ─── SQUADS TAB ─── */}
      {activeTab === 'squads' && (
        <div className="flex-1 flex flex-col min-h-0">
          <div className="kz-pill-strip">
            <span className="kz-filter-pill">Hot <ChevronDown size={11} /></span>
            {(['All', 'k/builders', 'k/unilag'] as const).map((f) => (
              <button
                key={f}
                type="button"
                className={`kz-filter-pill ${squadFilter === f ? 'active' : ''}`}
                onClick={() => {
                  setAutoPlay(false);
                  setSquadFilter(f);
                }}
              >
                {f}
              </button>
            ))}
            <span className="kz-filter-pill" style={{ color: '#FF5A36' }}>+ Create</span>
          </div>

          <div className="kz-scroll-body">
            {visibleSquadPosts.map((post) => {
              const vote = squadVotes[post.id] ?? 0;
              const score = Math.max(0, post.baseScore + vote);
              const joined = Boolean(squadJoined[post.id]);
              return (
                <article key={post.id} className="kz-r-post">
                  <div className="kz-r-meta">
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6, minWidth: 0 }}>
                      <span className="kz-r-comm-avatar" style={{ background: post.bg }}>
                        {post.mono}
                      </span>
                      <span style={{ fontSize: 10.5, color: '#9A9AA3', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                        <strong style={{ color: '#F4F4F6' }}>{post.comm}</strong> · {post.time}
                      </span>
                    </div>
                    <button
                      type="button"
                      className={`kz-r-join ${joined ? 'joined' : ''}`}
                      onClick={() => {
                        setAutoPlay(false);
                        setSquadJoined((p) => ({ ...p, [post.id]: !p[post.id] }));
                      }}
                    >
                      {joined ? 'Joined' : 'Join'}
                    </button>
                  </div>

                  <div style={{ display: 'flex', alignItems: 'center', gap: 5, fontSize: 10.5, color: '#9A9AA3' }}>
                    {post.anon ? (
                      <span style={{ width: 16, height: 16, borderRadius: '50%', background: '#1E1E23', display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
                        <EyeOff size={9} color="#9A9AA3" />
                      </span>
                    ) : (
                      <DemoAvatar src={post.src} size={16} />
                    )}
                    <span style={{ fontWeight: 600 }}>u/{post.author}</span>
                    {!post.anon && post.verified && <VerifiedSeal size={10} />}
                  </div>

                  <h4 className="kz-r-title">{post.title}</h4>
                  <span className="kz-r-flair" style={{ background: post.flairBg, color: post.flairInk }}>
                    {post.flair}
                  </span>
                  <p className="kz-r-body">{post.body}</p>

                  <div className="kz-r-actions">
                    <div className="kz-r-actions-scroll">
                      <div className={`kz-r-vote-pill ${vote === 1 ? 'up' : vote === -1 ? 'down' : ''}`}>
                        <button
                          type="button"
                          className="kz-r-vote-btn"
                          onClick={() => {
                            setAutoPlay(false);
                            setSquadVotes((p) => ({ ...p, [post.id]: p[post.id] === 1 ? 0 : 1 }));
                          }}
                          aria-label="Upvote"
                        >
                          <VoteArrow size={10.5} active={vote === 1} />
                        </button>
                        <span className="kz-r-vote-count">{score}</span>
                        <button
                          type="button"
                          className="kz-r-vote-btn"
                          onClick={() => {
                            setAutoPlay(false);
                            setSquadVotes((p) => ({ ...p, [post.id]: p[post.id] === -1 ? 0 : -1 }));
                          }}
                          aria-label="Downvote"
                        >
                          <VoteArrow size={10.5} down active={vote === -1} />
                        </button>
                      </div>
                      <span className="kz-r-pill"><MessageCircle size={10} /> {post.replies}</span>
                      <span className="kz-r-pill"><Repeat2 size={10.5} /> {post.reposts}</span>
                      <span className="kz-r-pill"><KzCoinMark size={9.5} /> KZ</span>
                      <span className="kz-r-pill"><BarChart2 size={10} /> {post.views}</span>
                    </div>
                    <button type="button" className="kz-r-pill kz-r-share-btn" aria-label="Share">
                      <Forward size={10.5} />
                    </button>
                  </div>
                </article>
              );
            })}
          </div>
        </div>
      )}

      {/* ─── VIBE MATCH TAB ─── */}
      {activeTab === 'vibe' && (
        <div className="kz-vibe-stage">
          <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', gap: 8 }}>
            <div>
              <div style={{ fontSize: 18, fontWeight: 800, letterSpacing: '-0.03em' }}>VibeMatch</div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 5, fontSize: 10.5, color: 'rgba(255,255,255,0.82)', marginTop: 2 }}>
                <span style={{ width: 6, height: 6, borderRadius: '50%', background: '#22C55E' }} />
                <span>Live · All Regions</span>
                <ChevronDown size={11} />
              </div>
            </div>
            <div style={{ display: 'flex', gap: 6 }}>
              {[Camera, Shield, SlidersHorizontal].map((Ic, i) => (
                <span
                  key={i}
                  style={{
                    width: 28,
                    height: 28,
                    borderRadius: '50%',
                    background: 'rgba(255,255,255,0.12)',
                    display: 'inline-flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                  }}
                >
                  <Ic size={13} />
                </span>
              ))}
            </div>
          </div>

          {vibeMatching && (
            <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 8, textAlign: 'center' }}>
              <div style={{ width: 66, height: 66, borderRadius: '50%', border: '2px solid #22C55E', padding: 3, boxShadow: '0 0 28px rgba(34,197,94,0.35)' }}>
                <img src={YUBO_ASSETS.friendsMealPortrait} alt="" style={{ width: '100%', height: '100%', borderRadius: '50%', objectFit: 'cover' }} />
              </div>
              <div style={{ fontSize: 13, fontWeight: 700 }}>Finding a {vibeMode} match...</div>
              <div style={{ fontSize: 10.5, color: 'rgba(255,255,255,0.72)' }}>Topic: {vibeTopic} · Verified only</div>
            </div>
          )}

          <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 9, width: '100%' }}>
            <div style={{ display: 'inline-flex', padding: 3, borderRadius: 999, background: 'rgba(0,0,0,0.45)', border: '1px solid rgba(255,255,255,0.12)' }}>
              {(['video', 'voice'] as const).map((m) => (
                <button
                  key={m}
                  type="button"
                  onClick={() => {
                    setAutoPlay(false);
                    setVibeMode(m);
                  }}
                  style={{
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: 4,
                    padding: '5px 13px',
                    borderRadius: 999,
                    background: vibeMode === m ? '#F4F4F6' : 'transparent',
                    color: vibeMode === m ? '#0C0C0E' : '#F4F4F6',
                    fontSize: 10.5,
                    fontWeight: 700,
                    border: 'none',
                    cursor: 'pointer',
                  }}
                >
                  {m === 'video' ? <Video size={11} /> : <Mic size={11} />}
                  {m === 'video' ? 'Video' : 'Voice'}
                </button>
              ))}
            </div>

            <div style={{ display: 'flex', gap: 5, width: '100%', overflowX: 'auto', paddingBottom: 2, justifyContent: 'flex-start' }}>
              {['Any', 'Late Night', 'Music', 'Tech', 'Study', 'Banter'].map((topic) => (
                <button
                  key={topic}
                  type="button"
                  onClick={() => {
                    setAutoPlay(false);
                    setVibeTopic(topic);
                  }}
                  style={{
                    padding: '4px 10px',
                    borderRadius: 999,
                    background: vibeTopic === topic ? '#F4F4F6' : 'rgba(255,255,255,0.12)',
                    color: vibeTopic === topic ? '#0C0C0E' : '#F4F4F6',
                    fontSize: 10,
                    fontWeight: 700,
                    border: 'none',
                    whiteSpace: 'nowrap',
                    flexShrink: 0,
                    cursor: 'pointer',
                  }}
                >
                  {topic}
                </button>
              ))}
            </div>

            <button
              type="button"
              onClick={() => {
                setAutoPlay(false);
                setVibeMatching((v) => !v);
              }}
              style={{
                width: '100%',
                height: 40,
                borderRadius: 999,
                background: vibeMatching ? '#1E1E23' : '#F4F4F6',
                color: vibeMatching ? '#F4F4F6' : '#0C0C0E',
                fontSize: 12.5,
                fontWeight: 800,
                border: vibeMatching ? '1px solid rgba(255,255,255,0.18)' : 'none',
                cursor: 'pointer',
              }}
            >
              {vibeMatching ? 'Cancel match' : `Start ${vibeMode} match →`}
            </button>
            <div style={{ fontSize: 9.5, color: 'rgba(255,255,255,0.62)', fontWeight: 600 }}>
              Verified accounts · Instant skip anytime
            </div>
          </div>
        </div>
      )}

      {/* ─── REELS TAB ─── */}
      {activeTab === 'reels' && (
        <div className="kz-reels-stage">
          <img
            src={activeReel.image}
            alt=""
            style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', objectFit: 'cover', opacity: 0.82 }}
          />
          <div style={{ position: 'absolute', inset: 0, background: 'linear-gradient(to bottom, rgba(0,0,0,0.58) 0%, transparent 32%, transparent 56%, rgba(0,0,0,0.92) 100%)' }} />

          {/* Top Reels Tabs */}
          <div style={{ position: 'relative', zIndex: 2, display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '12px 10px 0' }}>
            <button
              type="button"
              className="kz-top-circle-btn"
              style={{ background: 'rgba(0,0,0,0.45)', borderColor: 'rgba(255,255,255,0.18)', width: 24, height: 24 }}
              onClick={() => {
                setAutoPlay(false);
                setReelIdx((i) => (i - 1 + DEMO_REELS.length) % DEMO_REELS.length);
              }}
              aria-label="Previous reel"
            >
              <ChevronLeft size={13} />
            </button>
            <div style={{ display: 'flex', gap: 14, fontSize: 11.5, fontWeight: 700 }}>
              <span style={{ color: 'rgba(255,255,255,0.65)' }}>Following</span>
              <span style={{ color: '#FFF', borderBottom: '2px solid #FFF', paddingBottom: 3 }}>For You</span>
              <span style={{ color: 'rgba(255,255,255,0.65)' }}>Live</span>
            </div>
            <button
              type="button"
              className="kz-top-circle-btn"
              style={{ background: 'rgba(0,0,0,0.45)', borderColor: 'rgba(255,255,255,0.18)', width: 24, height: 24 }}
              onClick={() => {
                setAutoPlay(false);
                setReelIdx((i) => (i + 1) % DEMO_REELS.length);
              }}
              aria-label="Next reel"
            >
              <ChevronRight size={13} />
            </button>
          </div>

          {/* Right Action Rail */}
          <div className="kz-reel-rail">
            <DemoAvatar src={activeReel.avatar} size={31} />
            <button
              type="button"
              className="kz-reel-action"
              onClick={() => {
                setAutoPlay(false);
                setReelLikes((p) => ({ ...p, [activeReel.id]: !p[activeReel.id] }));
              }}
            >
              <Heart size={19} color={reelLikes[activeReel.id] ? '#FF5A36' : '#FFF'} fill={reelLikes[activeReel.id] ? '#FF5A36' : 'none'} />
              <span>{activeReel.likes + (reelLikes[activeReel.id] ? 1 : 0)}</span>
            </button>
            <span className="kz-reel-action"><MessageCircle size={18} /> <span>{activeReel.comments}</span></span>
            <button
              type="button"
              className="kz-reel-action"
              onClick={() => {
                setAutoPlay(false);
                setReelSaves((p) => ({ ...p, [activeReel.id]: !p[activeReel.id] }));
              }}
            >
              <Bookmark size={18} fill={reelSaves[activeReel.id] ? '#FFF' : 'none'} />
              <span>{activeReel.saves + (reelSaves[activeReel.id] ? 1 : 0)}</span>
            </button>
            <span className="kz-reel-action"><KzCoinMark size={17} /> <span>KZ</span></span>
            <span className="kz-reel-action"><Forward size={17} /> <span>{activeReel.shares}</span></span>
            <span className="kz-reel-action"><Eye size={16} /> <span>{reelIdx === 0 ? '1.2K' : reelIdx === 1 ? '840' : '2.1K'}</span></span>
          </div>

          {/* Bottom Creator Caption */}
          <div style={{ position: 'relative', zIndex: 2, padding: '0 50px 15px 12px', display: 'flex', flexDirection: 'column', gap: 5 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 4, flexWrap: 'wrap' }}>
              <span style={{ fontSize: 12.5, fontWeight: 800 }}>{activeReel.name}</span>
              <span style={{ fontSize: 10.5, color: 'rgba(255,255,255,0.78)' }}>@{activeReel.handle}</span>
              {activeReel.verified && <VerifiedSeal size={10.5} />}
              <span style={{ padding: '1px 6px', borderRadius: 99, background: 'rgba(255,255,255,0.18)', fontSize: 9, fontWeight: 700 }}>{activeReel.campus}</span>
            </div>
            <div style={{ fontSize: 11.5, fontWeight: 600, lineHeight: 1.3 }}>{activeReel.caption}</div>
            <div style={{ display: 'inline-flex', alignSelf: 'flex-start', alignItems: 'center', gap: 4, padding: '3px 9px', borderRadius: 99, background: 'rgba(0,0,0,0.68)', fontSize: 9.5, fontWeight: 600 }}>
              <Music2 size={9.5} /> {activeReel.audio}
            </div>
          </div>
        </div>
      )}

      {/* ─── CHAT TAB (INBOX) ─── */}
      {activeTab === 'chat' && !openThreadId && (
        <div className="flex-1 flex flex-col min-h-0">
          <div className="kz-pill-strip">
            <span className="kz-filter-pill active">Direct</span>
            <span className="kz-filter-pill" style={{ color: '#FF5A36' }}>+ Join</span>
          </div>
          <div style={{ padding: '0 11px 7px', flexShrink: 0 }}>
            <div style={{ height: 30, borderRadius: 999, background: '#151518', border: '1px solid rgba(255,255,255,0.065)', display: 'flex', alignItems: 'center', gap: 6, padding: '0 11px' }}>
              <Search size={12} color="#6E6E78" />
              <input
                type="text"
                value={chatSearch}
                onChange={(e) => {
                  setAutoPlay(false);
                  setChatSearch(e.target.value);
                }}
                placeholder="Search conversations..."
                style={{ flex: 1, minWidth: 0, background: 'transparent', border: 'none', outline: 'none', color: '#F4F4F6', fontSize: 11 }}
              />
            </div>
          </div>
          <div className="kz-pill-strip" style={{ paddingBottom: 8 }}>
            {([
              { id: 'All', label: 'All' },
              { id: 'Unread', label: 'Unread' },
              { id: 'Groups', label: 'Groups 2' },
              { id: 'Requests', label: 'Requests' },
            ] as const).map((t) => (
              <button
                key={t.id}
                type="button"
                className={`kz-filter-pill ${chatTab === t.id ? 'active' : ''}`}
                onClick={() => {
                  setAutoPlay(false);
                  setChatTab(t.id);
                }}
              >
                {t.label}
              </button>
            ))}
          </div>

          <div className="kz-scroll-body">
            {visibleInbox.map((item) => (
              <button
                key={item.id}
                type="button"
                className="kz-chat-row"
                onClick={() => {
                  setAutoPlay(false);
                  setOpenThreadId(item.id);
                }}
              >
                <DemoAvatar initials={item.initials} color={item.color} src={item.src} size={34} />
                <div style={{ minWidth: 0, flex: 1 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                    <span style={{ fontSize: 12, fontWeight: 700, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                      {item.name}
                    </span>
                    {item.verified && <VerifiedSeal size={10} />}
                    <Lock size={9} color="#6E6E78" style={{ flexShrink: 0 }} />
                  </div>
                  <div style={{ fontSize: 10.5, color: item.isPayment ? '#22C55E' : '#9A9AA3', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                    {item.preview}
                  </div>
                </div>
                <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'flex-end', gap: 3, fontSize: 9.5, color: '#6E6E78', flexShrink: 0 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 2 }}>
                    {item.pinned && <Pin size={9} color="#FF5A36" />}
                    <span>{item.time}</span>
                  </div>
                  {item.unread && (
                    <span style={{ minWidth: 14, height: 14, padding: '0 4px', borderRadius: 99, background: '#FF5A36', color: '#FFF', fontSize: 8.5, fontWeight: 800, display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}>
                      {item.unread}
                    </span>
                  )}
                </div>
              </button>
            ))}
          </div>
        </div>
      )}

      {/* ─── CHAT THREAD ─── */}
      {activeTab === 'chat' && openThreadId && (
        <div className="flex-1 flex flex-col min-h-0">
          <div className="kz-top-bar" style={{ borderBottom: '1px solid rgba(255,255,255,0.065)' }}>
            <div className="kz-top-bar-left">
              <button type="button" className="kz-top-circle-btn" onClick={() => setOpenThreadId(null)} aria-label="Back to messages">
                <ArrowLeft size={13} />
              </button>
              <DemoAvatar initials={openThreadPeer.initials} color={openThreadPeer.color} src={openThreadPeer.src} size={26} />
              <div style={{ minWidth: 0 }}>
                <div style={{ fontSize: 12, fontWeight: 800, lineHeight: 1.1, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                  {openThreadPeer.name}
                </div>
                <div style={{ fontSize: 9.5, color: '#22C55E', lineHeight: 1.1 }}>Online</div>
              </div>
            </div>
            <div className="kz-top-right">
              <span className="kz-top-circle-btn"><Phone size={12} /></span>
              <span className="kz-top-circle-btn"><Video size={12} /></span>
            </div>
          </div>

          <div className="kz-scroll-body" style={{ paddingTop: 10 }}>
            <div style={{ alignSelf: 'center', display: 'inline-flex', alignItems: 'center', gap: 4, padding: '3px 9px', borderRadius: 99, background: '#151518', fontSize: 9.5, fontWeight: 700, color: '#22C55E' }}>
              <Lock size={9} /> Encrypted chat
            </div>
            {openThreadMsgs.map((msg) => (
              <div
                key={msg.id}
                style={{
                  alignSelf: msg.mine ? 'flex-end' : 'flex-start',
                  maxWidth: '84%',
                  padding: '7px 11px',
                  borderRadius: 14,
                  background: msg.mine ? '#FF5A36' : '#1E1E23',
                  color: '#FFF',
                  fontSize: 11.5,
                  lineHeight: 1.35,
                }}
              >
                {msg.amount && (
                  <div style={{ fontSize: 10.5, fontWeight: 800, color: '#22C55E', marginBottom: 2 }}>
                    Sent {msg.amount}
                  </div>
                )}
                {msg.text}
              </div>
            ))}
          </div>

          <form onSubmit={sendMessage} style={{ display: 'flex', alignItems: 'center', gap: 6, padding: '6px 10px 8px', flexShrink: 0 }}>
            <span className="kz-top-circle-btn"><Plus size={13} /></span>
            <div style={{ flex: 1, minWidth: 0, display: 'flex', alignItems: 'center', gap: 5, height: 32, borderRadius: 999, background: '#1E1E23', padding: '0 10px' }}>
              <input
                type="text"
                value={chatDraft}
                onChange={(e) => setChatDraft(e.target.value)}
                placeholder={`Message ${openThreadPeer.name.split(' ')[0]}...`}
                style={{ flex: 1, minWidth: 0, background: 'transparent', border: 'none', outline: 'none', color: '#F4F4F6', fontSize: 11 }}
              />
              <Smile size={13} color="#6E6E78" />
            </div>
            <button
              type="submit"
              className="kz-top-circle-btn"
              style={{ background: chatDraft.trim() ? '#FF5A36' : '#1E1E23' }}
              aria-label="Send message"
            >
              {chatDraft.trim() ? <Send size={12} /> : <Mic size={12} />}
            </button>
          </form>
        </div>
      )}

      {/* Subtle auto-cycle bar */}
      {autoPlay && !openThreadId && !vibeMatching && (
        <div style={{ padding: '0 16px 2px', flexShrink: 0, background: activeTab === 'reels' ? '#000000' : undefined }} aria-hidden="true">
          <div style={{ height: 2, width: '100%', background: 'rgba(255,255,255,0.08)', borderRadius: 99, overflow: 'hidden' }}>
            <div key={activeTab} className="h-full bg-[#FF5A36] animate-yubo-progress" />
          </div>
        </div>
      )}

      {/* ─── BOTTOM TAB BAR (Exact 5-column grid from web/src/components/BottomTabBar.tsx) ─── */}
      <nav className={`kz-bottom-bar ${activeTab === 'reels' ? 'dark-surface' : ''}`} aria-label="Kruz app navigation preview">
        {(
          [
            { id: 'pulse', label: 'Home', Icon: Home },
            { id: 'squads', label: 'Squads', Icon: Users },
            { id: 'vibe', label: 'Vibe', Icon: Video },
            { id: 'reels', label: 'Reels', Icon: PlayCircle },
            { id: 'chat', label: 'Chat', Icon: MessageCircle },
          ] as const
        ).map(({ id, label, Icon }) => {
          const active = activeTab === id;
          return (
            <button
              key={id}
              type="button"
              className={`kz-tab-btn ${active ? 'active' : ''}`}
              onClick={() => selectTab(id)}
              aria-current={active ? 'page' : undefined}
            >
              <span className="kz-tab-pill-wrap">
                <Icon size={17} strokeWidth={active ? 2.4 : 1.9} />
                {id === 'chat' && <span className="kz-tab-badge">3</span>}
              </span>
              <span className="kz-tab-label">{label}</span>
            </button>
          );
        })}
      </nav>
    </div>
  );
}
