export const SITE_ORIGIN = 'https://kruzsocial.xyz';

export interface PageMetaEntry {
  title: string;
  description: string;
  path: string;
  image: string; // relative path starting with /assets/og/
  alt: string;
  type?: 'website' | 'article';
}

export const DEFAULT_PAGE_META: PageMetaEntry = {
  title: 'Kruz — Your campus. Your people.',
  description:
    'Built for university students & Gen Z across 523+ campuses. Posts, Squads, AR Stories, live Spaces, low-key Campus Spark, and multiplayer games in chat.',
  path: '/',
  image: '/assets/og/home.png',
  alt: 'Kruz — Your campus. Your people.',
  type: 'website',
};

export const PAGE_META_MAP: Record<string, PageMetaEntry> = {
  home: DEFAULT_PAGE_META,
  'about-us': {
    title: 'About Kruz — Built for University Students & Gen Z.',
    description:
      'One fast social home for 523+ campuses: Squads, AR camera Stories, live audio Spaces, opt-in Campus Spark, multiplayer games, and creator payouts.',
    path: '/about-us',
    image: '/assets/og/about-us.png',
    alt: 'About Kruz — Built for University Students & Gen Z.',
  },
  careers: {
    title: 'Careers at Kruz — Open Roles & Applications',
    description:
      'Help build fast, dependable social software across Kotlin, Swift, Rust, Backend, Design, and Trust & Safety.',
    path: '/careers',
    image: '/assets/og/careers.png',
    alt: 'Careers at Kruz — We are hiring.',
  },
  newsroom: {
    title: 'Kruz Newsroom — Official Updates & Press',
    description: 'Product announcements, company milestones, and press resources from Kruz.',
    path: '/newsroom',
    image: '/assets/og/newsroom.png',
    alt: 'Kruz Newsroom — Official updates and press.',
  },
  blog: {
    title: 'The Kruz Blog — Stories, Engineering & Culture',
    description:
      'Deep dives on Post Market, live Spaces, low-RAM mobile engineering, and campus safety at Kruz.',
    path: '/blog',
    image: '/assets/og/blog.png',
    alt: 'The Kruz Blog.',
  },
  'contact-us': {
    title: 'Contact Kruz — Support, Press & Partnerships',
    description:
      'Reach the Kruz team for account help, reserved handles, campus partnerships, creator payouts, or legal inquiries.',
    path: '/contact-us',
    image: '/assets/og/contact-us.png',
    alt: 'Contact Kruz.',
  },
  download: {
    title: 'Get Kruz — Android & iOS Coming Soon',
    description:
      'Reserve your @username on the Kruz waitlist and be first to access the Android and iOS apps.',
    path: '/download',
    image: '/assets/og/download.png',
    alt: 'Get Kruz for Android and iOS.',
  },
  'download-ios': {
    title: 'Kruz for iOS — iPhone & iPad App',
    description: 'Native SwiftUI speed, CallKit calling, background Spaces playback, and Dynamic Island activities.',
    path: '/download/ios',
    image: '/assets/og/download-ios.png',
    alt: 'Kruz for iPhone and iPad.',
  },
  'download-android': {
    title: 'Kruz for Android — Built for Everyday Phones',
    description: 'Native Jetpack Compose architecture engineered smooth for 2 GB RAM devices and variable networks.',
    path: '/download/android',
    image: '/assets/og/download-android.png',
    alt: 'Kruz for Android.',
  },
  'help-center': {
    title: 'Help Center — Kruz Support',
    description: 'Guides for accounts, reserved usernames, Squads, Spaces, Kruz Wallet, and privacy controls.',
    path: '/help-center',
    image: '/assets/og/help-center.png',
    alt: 'Kruz Help Center.',
  },
  faq: {
    title: 'FAQ — Kruz Support',
    description: 'Clear answers to frequently asked questions about Kruz features, safety, and monetization.',
    path: '/faq',
    image: '/assets/og/faq.png',
    alt: 'Kruz Frequently Asked Questions.',
  },
  terms: {
    title: 'Terms of Service — Kruz Legal',
    description: 'Rules governing Kruz accounts, reserved usernames, Squads, Wallet, and the Post Market.',
    path: '/terms',
    image: '/assets/og/terms.png',
    alt: 'Kruz Terms of Service.',
  },
  'privacy-policy': {
    title: 'Privacy Policy — Kruz Privacy Hub',
    description: 'How Kruz collects, protects, and minimizes personal data across mobile, web, and the waitlist.',
    path: '/privacy',
    image: '/assets/og/privacy-policy.png',
    alt: 'Kruz Privacy Policy.',
  },
  'cookies-policy': {
    title: 'Cookies Policy — Kruz Privacy Hub',
    description: 'Strictly necessary cookies and browser storage used for authentication, preferences, and caching.',
    path: '/cookies',
    image: '/assets/og/cookies-policy.png',
    alt: 'Kruz Cookies Policy.',
  },
  'legal-notice': {
    title: 'Legal Notice — Kruz',
    description: 'Intellectual property, copyright, trademark, and licensing notices for Kruz software.',
    path: '/legal-notice',
    image: '/assets/og/legal-notice.png',
    alt: 'Kruz Legal Notice.',
  },
  'law-enforcement': {
    title: 'Law Enforcement Guidelines — Kruz Legal',
    description: 'Verification, preservation, and due-process requirements for authorized legal requests.',
    path: '/law-enforcement',
    image: '/assets/og/law-enforcement.png',
    alt: 'Kruz Law Enforcement Guidelines.',
  },
  'community-guidelines': {
    title: 'Community Guidelines — Kruz',
    description: 'Standards covering authenticity, Mask Mode, harassment, financial integrity, and live safety.',
    path: '/community-guidelines',
    image: '/assets/og/community-guidelines.png',
    alt: 'Kruz Community Guidelines.',
  },
  'our-approach': {
    title: 'Our Approach — Kruz Safety Hub',
    description: 'How Kruz builds privacy boundaries, accountable anonymity, and human appeals into every surface.',
    path: '/our-approach',
    image: '/assets/og/our-approach.png',
    alt: 'Kruz Safety Hub — Our Approach.',
  },
  'safety-guidance': {
    title: 'Safety Guidance — Kruz Safety Hub',
    description: 'Practical guidance for securing your account, Wallet PIN, live Spaces, and direct messages.',
    path: '/safety-guidance',
    image: '/assets/og/safety-guidance.png',
    alt: 'Kruz Safety Guidance.',
  },
  'safety-tools': {
    title: 'Safety Tools — Kruz Safety Hub',
    description: 'Message Requests, Hide Balance, co-host controls, reserved handles, and verification badges.',
    path: '/safety-tools',
    image: '/assets/og/safety-tools.png',
    alt: 'Kruz Safety Tools.',
  },
  resources: {
    title: 'Safety Resources — Kruz Safety Hub',
    description: 'Independent crisis helplines, Squad moderator standards, and notification controls.',
    path: '/resources',
    image: '/assets/og/resources.png',
    alt: 'Kruz Safety Resources.',
  },
  'transparency-report': {
    title: 'Transparency Report — Kruz Safety Hub',
    description: 'Operational accountability across moderation, ledger integrity, and user appeals.',
    path: '/transparency-report',
    image: '/assets/og/transparency-report.png',
    alt: 'Kruz Transparency Report.',
  },
  report: {
    title: 'Report an Issue — Kruz Trust & Safety',
    description: 'Submit a confidential safety, impersonation, harassment, or fraud report to Kruz.',
    path: '/report',
    image: '/assets/og/report.png',
    alt: 'Report an Issue on Kruz.',
  },
  'us-privacy-notice': {
    title: 'Regional Privacy Notice — Kruz Privacy Hub',
    description: 'Statutory disclosures under NDPA 2023, GDPR, and US state privacy laws.',
    path: '/us-privacy-notice',
    image: '/assets/og/us-privacy-notice.png',
    alt: 'Kruz Regional Privacy Notice.',
  },
  'privacy-tips': {
    title: 'Privacy & Security Tips — Kruz Privacy Hub',
    description: 'Tips for hardening your Kruz account, Wallet PIN, sessions, and lock-screen previews.',
    path: '/privacy-tips',
    image: '/assets/og/privacy-tips.png',
    alt: 'Kruz Privacy & Security Tips.',
  },
  'data-rights': {
    title: 'Your Rights Over Your Data — Kruz Privacy Hub',
    description: 'Export, correct, or delete your personal data and waitlist reservations on Kruz.',
    path: '/data-rights',
    image: '/assets/og/data-rights.png',
    alt: 'Your Rights Over Your Data on Kruz.',
  },
  'moderation-decisions': {
    title: "Moderation's Decision-Making — Kruz Privacy Hub",
    description: 'How automated signals, Squad moderators, and human reviewers enforce Kruz guidelines.',
    path: '/moderation-decisions',
    image: '/assets/og/moderation-decisions.png',
    alt: 'Kruz Moderation Decision-Making.',
  },
};

const PATH_TO_META_KEY: Record<string, string> = {
  '': 'home',
  terms: 'terms',
  'terms-of-service': 'terms',
  'terms-and-conditions': 'terms',
  privacy: 'privacy-policy',
  'privacy-policy': 'privacy-policy',
  cookies: 'cookies-policy',
  'cookies-policy': 'cookies-policy',
  legal: 'legal-notice',
  'legal-notice': 'legal-notice',
  'law-enforcement': 'law-enforcement',
  guidelines: 'community-guidelines',
  'community-guidelines': 'community-guidelines',
  safety: 'our-approach',
  'our-approach': 'our-approach',
  'safety-guidance': 'safety-guidance',
  'safety-tools': 'safety-tools',
  resources: 'resources',
  'transparency-report': 'transparency-report',
  report: 'report',
  about: 'about-us',
  'about-us': 'about-us',
  contact: 'contact-us',
  'contact-us': 'contact-us',
  support: 'help-center',
  'help-center': 'help-center',
  faq: 'faq',
  careers: 'careers',
  career: 'careers',
  'career-page': 'careers',
  'careers-page': 'careers',
  jobs: 'careers',
  'open-roles': 'careers',
  newsroom: 'newsroom',
  blog: 'blog',
  download: 'download',
  'download/ios': 'download-ios',
  'download/android': 'download-android',
  'us-privacy-notice': 'us-privacy-notice',
  'privacy-tips': 'privacy-tips',
  'data-rights': 'data-rights',
  'moderation-decisions': 'moderation-decisions',
};

export function resolveStaticMetaByPath(pathname: string): PageMetaEntry {
  const clean = String(pathname || '').replace(/^\/+|\/+$/g, '').toLowerCase();
  if (clean.startsWith('blog/')) return PAGE_META_MAP.blog;
  if (
    clean.startsWith('careers/') ||
    clean.startsWith('career-page/') ||
    clean.startsWith('jobs/')
  ) {
    return PAGE_META_MAP.careers;
  }
  const key = PATH_TO_META_KEY[clean] || 'home';
  return PAGE_META_MAP[key] || DEFAULT_PAGE_META;
}

export function resolveAbsoluteImageUrl(img: string, originOverride?: string): string {
  const trimmed = String(img || '').trim();
  if (/^https?:\/\//i.test(trimmed)) return trimmed;
  const origin = (originOverride && /^https?:\/\/[^/]+$/i.test(originOverride.trim())
    ? originOverride.trim()
    : SITE_ORIGIN
  ).replace(/\/+$/, '');
  return `${origin}${trimmed.startsWith('/') ? '' : '/'}${trimmed}`;
}

export function escapeHtmlAttr(str: string): string {
  return String(str || '')
    .replace(/&/g, '&amp;')
    .replace(/"/g, '&quot;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;');
}

export function injectMetaIntoHtml(
  html: string,
  meta: PageMetaEntry,
  originOverride?: string,
): string {
  const origin = (originOverride && /^https?:\/\/[^/]+$/i.test(originOverride.trim())
    ? originOverride.trim()
    : SITE_ORIGIN
  ).replace(/\/+$/, '');
  const fullUrl = `${origin}${meta.path.startsWith('/') ? meta.path : `/${meta.path}`}`;
  const imageUrl = resolveAbsoluteImageUrl(meta.image, origin);
  const title = escapeHtmlAttr(meta.title);
  const desc = escapeHtmlAttr(meta.description);
  const alt = escapeHtmlAttr(meta.alt || meta.title);
  const ogType = meta.type || 'website';

  const replaceMeta = (source: string, pattern: RegExp, replacement: string) =>
    pattern.test(source) ? source.replace(pattern, replacement) : source;

  let out = html;
  out = replaceMeta(out, /<title>[\s\S]*?<\/title>/i, `<title>${title}</title>`);
  out = replaceMeta(
    out,
    /<meta\s+name="description"\s+content="[^"]*"\s*\/?>/i,
    `<meta name="description" content="${desc}" />`,
  );
  out = replaceMeta(
    out,
    /<meta\s+property="og:url"\s+content="[^"]*"\s*\/?>/i,
    `<meta property="og:url" content="${escapeHtmlAttr(fullUrl)}" />`,
  );
  out = replaceMeta(
    out,
    /<meta\s+property="og:title"\s+content="[^"]*"\s*\/?>/i,
    `<meta property="og:title" content="${title}" />`,
  );
  out = replaceMeta(
    out,
    /<meta\s+property="og:description"\s+content="[^"]*"\s*\/?>/i,
    `<meta property="og:description" content="${desc}" />`,
  );
  out = replaceMeta(
    out,
    /<meta\s+property="og:type"\s+content="[^"]*"\s*\/?>/i,
    `<meta property="og:type" content="${ogType}" />`,
  );
  out = replaceMeta(
    out,
    /<meta\s+property="og:image"\s+content="[^"]*"\s*\/?>/i,
    `<meta property="og:image" content="${escapeHtmlAttr(imageUrl)}" />`,
  );
  out = replaceMeta(
    out,
    /<meta\s+property="og:image:secure_url"\s+content="[^"]*"\s*\/?>/i,
    `<meta property="og:image:secure_url" content="${escapeHtmlAttr(imageUrl)}" />`,
  );
  out = replaceMeta(
    out,
    /<meta\s+property="og:image:alt"\s+content="[^"]*"\s*\/?>/i,
    `<meta property="og:image:alt" content="${alt}" />`,
  );
  out = replaceMeta(
    out,
    /<meta\s+name="twitter:title"\s+content="[^"]*"\s*\/?>/i,
    `<meta name="twitter:title" content="${title}" />`,
  );
  out = replaceMeta(
    out,
    /<meta\s+name="twitter:description"\s+content="[^"]*"\s*\/?>/i,
    `<meta name="twitter:description" content="${desc}" />`,
  );
  out = replaceMeta(
    out,
    /<meta\s+name="twitter:image"\s+content="[^"]*"\s*\/?>/i,
    `<meta name="twitter:image" content="${escapeHtmlAttr(imageUrl)}" />`,
  );
  out = replaceMeta(
    out,
    /<meta\s+name="twitter:image:alt"\s+content="[^"]*"\s*\/?>/i,
    `<meta name="twitter:image:alt" content="${alt}" />`,
  );
  return out;
}
