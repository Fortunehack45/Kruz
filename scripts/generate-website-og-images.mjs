import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createRequire } from 'node:module';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const repoRoot = path.resolve(__dirname, '..');
const backendRequire = createRequire(path.join(repoRoot, 'backend', 'package.json'));
const { Resvg } = backendRequire('@resvg/resvg-js');

const outDir = path.join(repoRoot, 'website', 'public', 'assets', 'og');
fs.mkdirSync(outDir, { recursive: true });

const fontsDir = path.join(repoRoot, 'backend', 'fonts');
const fontFiles = [
  path.join(fontsDir, 'inter_regular.ttf'),
  path.join(fontsDir, 'inter_medium.ttf'),
  path.join(fontsDir, 'inter_semibold.ttf'),
  path.join(fontsDir, 'inter_bold.ttf'),
  path.join(fontsDir, 'inter_extrabold.ttf'),
].filter((f) => fs.existsSync(f));

function esc(s) {
  return String(s || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function wrapLines(text, maxChars, maxLines = 3) {
  const words = String(text || '').trim().split(/\s+/).filter(Boolean);
  const lines = [];
  let cur = '';
  for (const w of words) {
    const next = cur ? `${cur} ${w}` : w;
    if (next.length > maxChars && cur) {
      lines.push(cur);
      cur = w;
      if (lines.length === maxLines - 1) break;
    } else {
      cur = next;
    }
  }
  const used = lines.join(' ').split(/\s+/).filter(Boolean).length;
  if (used < words.length) {
    const rest = words.slice(used).join(' ');
    lines.push(rest.length > maxChars + 2 ? `${rest.slice(0, maxChars).trimEnd()}…` : rest);
  }
  return lines.slice(0, maxLines);
}

// Kruz rounded-triangle mascot with eyes
function mascotSvg(cx, cy, size, fill = '#FF4F04', eyeFill = '#0C0C0E', tilt = -6) {
  const s = size / 100;
  return `
    <g transform="translate(${cx} ${cy}) rotate(${tilt}) scale(${s}) translate(-50 -52)">
      <path d="M 44.6 15.5 Q 50 6.5 55.4 15.5 L 91.5 79.2 Q 96.8 88.5 86.2 88.5 L 13.8 88.5 Q 3.2 88.5 8.5 79.2 Z" fill="${fill}"/>
      <rect x="38.2" y="42.5" width="6.2" height="14.5" rx="3.1" fill="${eyeFill}" transform="rotate(-12 41.3 49.7)"/>
      <rect x="55.6" y="42.5" width="6.2" height="14.5" rx="3.1" fill="${eyeFill}" transform="rotate(-12 58.7 49.7)"/>
    </g>
  `;
}

// Distinct architectural vector motifs per category/page
function renderMotif(motif, palette) {
  const a = palette.accent;
  const s = palette.subtle;
  switch (motif) {
    case 'hero':
      return `
        <circle cx="1010" cy="315" r="245" fill="${palette.cardBg}" stroke="${palette.border}" stroke-width="2"/>
        <circle cx="1010" cy="315" r="185" fill="none" stroke="${s}" stroke-width="1.5" stroke-dasharray="10 10"/>
        ${mascotSvg(1010, 320, 250, palette.mascotFill, palette.mascotEye, -8)}
      `;
    case 'hiring':
      return `
        <g transform="translate(825 145)">
          <rect x="0" y="0" width="305" height="92" rx="22" fill="${palette.cardBg}" stroke="${palette.border}" stroke-width="2"/>
          <circle cx="44" cy="46" r="16" fill="${a}"/>
          <rect x="76" y="28" width="160" height="14" rx="7" fill="${palette.text}"/>
          <rect x="76" y="52" width="110" height="10" rx="5" fill="${palette.muted}"/>
          <rect x="-24" y="114" width="305" height="92" rx="22" fill="${palette.cardBg}" stroke="${a}" stroke-width="2.5"/>
          <circle cx="20" cy="160" r="16" fill="#22C55E"/>
          <rect x="52" y="142" width="180" height="14" rx="7" fill="${palette.text}"/>
          <rect x="52" y="166" width="130" height="10" rx="5" fill="${palette.muted}"/>
          <rect x="18" y="228" width="286" height="92" rx="22" fill="${palette.cardBg}" stroke="${palette.border}" stroke-width="2"/>
          <circle cx="62" cy="274" r="16" fill="#818CF8"/>
          <rect x="94" y="256" width="150" height="14" rx="7" fill="${palette.text}"/>
          <rect x="94" y="280" width="96" height="10" rx="5" fill="${palette.muted}"/>
        </g>
      `;
    case 'shield':
      return `
        <g transform="translate(995 315)">
          <circle cx="0" cy="0" r="210" fill="${palette.cardBg}" stroke="${palette.border}" stroke-width="2"/>
          <path d="M 0 -118 L 96 -74 L 96 6 C 96 72 48 112 0 132 C -48 112 -96 72 -96 6 L -96 -74 Z" fill="none" stroke="${a}" stroke-width="10" stroke-linejoin="round"/>
          <path d="M -32 6 L -8 30 L 38 -22" fill="none" stroke="${palette.text}" stroke-width="12" stroke-linecap="round" stroke-linejoin="round"/>
        </g>
      `;
    case 'editorial':
      return `
        <g transform="translate(835 125)">
          <rect x="0" y="0" width="295" height="380" rx="26" fill="${palette.cardBg}" stroke="${palette.border}" stroke-width="2"/>
          <rect x="28" y="30" width="239" height="130" rx="16" fill="${a}"/>
          ${mascotSvg(147, 96, 86, palette.bg === '#FFFFFF' ? '#FFFFFF' : '#0C0C0E', a, 5)}
          <rect x="28" y="186" width="205" height="18" rx="9" fill="${palette.text}"/>
          <rect x="28" y="218" width="239" height="11" rx="5.5" fill="${palette.muted}"/>
          <rect x="28" y="242" width="220" height="11" rx="5.5" fill="${palette.muted}"/>
          <rect x="28" y="266" width="165" height="11" rx="5.5" fill="${palette.muted}"/>
          <rect x="28" y="316" width="96" height="32" rx="16" fill="${palette.text}"/>
        </g>
      `;
    case 'document':
      return `
        <g transform="translate(855 125)">
          <rect x="20" y="18" width="248" height="348" rx="22" fill="none" stroke="${palette.border}" stroke-width="2"/>
          <rect x="0" y="0" width="248" height="348" rx="22" fill="${palette.cardBg}" stroke="${a}" stroke-width="2.5"/>
          <rect x="30" y="36" width="84" height="12" rx="6" fill="${a}"/>
          <rect x="30" y="72" width="188" height="18" rx="9" fill="${palette.text}"/>
          <rect x="30" y="106" width="144" height="12" rx="6" fill="${palette.muted}"/>
          <line x1="30" y1="142" x2="218" y2="142" stroke="${palette.border}" stroke-width="2"/>
          <rect x="30" y="168" width="188" height="10" rx="5" fill="${palette.muted}"/>
          <rect x="30" y="192" width="170" height="10" rx="5" fill="${palette.muted}"/>
          <rect x="30" y="216" width="180" height="10" rx="5" fill="${palette.muted}"/>
          <rect x="30" y="256" width="132" height="10" rx="5" fill="${palette.muted}"/>
          <rect x="30" y="280" width="160" height="10" rx="5" fill="${palette.muted}"/>
        </g>
      `;
    case 'bars':
      return `
        <g transform="translate(830 150)">
          <rect x="0" y="0" width="300" height="320" rx="24" fill="${palette.cardBg}" stroke="${palette.border}" stroke-width="2"/>
          <line x1="34" y1="258" x2="266" y2="258" stroke="${palette.border}" stroke-width="2"/>
          <rect x="48" y="162" width="34" height="96" rx="8" fill="${palette.muted}"/>
          <rect x="102" y="114" width="34" height="144" rx="8" fill="${palette.text}"/>
          <rect x="156" y="138" width="34" height="120" rx="8" fill="#22C55E"/>
          <rect x="210" y="66" width="34" height="192" rx="8" fill="${a}"/>
          <circle cx="227" cy="48" r="7" fill="${a}"/>
        </g>
      `;
    case 'device':
      return `
        <g transform="translate(895 95)">
          <rect x="0" y="0" width="215" height="440" rx="38" fill="${palette.cardBg}" stroke="${palette.text}" stroke-width="5"/>
          <rect x="74" y="18" width="67" height="16" rx="8" fill="${palette.bg}"/>
          <rect x="20" y="54" width="175" height="185" rx="22" fill="${a}"/>
          ${mascotSvg(107, 148, 92, palette.mascotEye, palette.mascotFill, -4)}
          <rect x="20" y="262" width="142" height="14" rx="7" fill="${palette.text}"/>
          <rect x="20" y="288" width="175" height="10" rx="5" fill="${palette.muted}"/>
          <rect x="20" y="310" width="128" height="10" rx="5" fill="${palette.muted}"/>
          <rect x="20" y="352" width="175" height="46" rx="23" fill="${palette.text}"/>
        </g>
      `;
    case 'chat':
      return `
        <g transform="translate(825 140)">
          <rect x="0" y="0" width="265" height="122" rx="26" fill="${palette.cardBg}" stroke="${palette.border}" stroke-width="2"/>
          <rect x="28" y="34" width="160" height="14" rx="7" fill="${palette.text}"/>
          <rect x="28" y="62" width="205" height="11" rx="5.5" fill="${palette.muted}"/>
          <rect x="28" y="84" width="140" height="11" rx="5.5" fill="${palette.muted}"/>
          <rect x="42" y="156" width="265" height="132" rx="26" fill="${a}"/>
          <rect x="72" y="192" width="175" height="14" rx="7" fill="${palette.mascotEye}"/>
          <rect x="72" y="220" width="198" height="11" rx="5.5" fill="${palette.mascotEye}" opacity="0.65"/>
          <rect x="72" y="242" width="125" height="11" rx="5.5" fill="${palette.mascotEye}" opacity="0.65"/>
        </g>
      `;
    case 'faq':
      return `
        <g transform="translate(990 315)">
          <circle cx="0" cy="0" r="210" fill="${palette.cardBg}" stroke="${palette.border}" stroke-width="2"/>
          <text x="0" y="76" text-anchor="middle" font-family="Inter" font-weight="800" font-size="250" fill="${a}">?</text>
          <circle cx="98" cy="-98" r="22" fill="${palette.text}"/>
        </g>
      `;
    default:
      return `
        <circle cx="1010" cy="315" r="215" fill="${palette.cardBg}" stroke="${palette.border}" stroke-width="2"/>
        ${mascotSvg(1010, 320, 210, a, palette.mascotEye, 6)}
      `;
  }
}

const PALETTES = {
  flame: {
    bg: '#FF5A36',
    text: '#0C0C0E',
    muted: 'rgba(12,12,14,0.68)',
    subtle: 'rgba(12,12,14,0.22)',
    accent: '#0C0C0E',
    pillBg: '#0C0C0E',
    pillText: '#FF5A36',
    cardBg: 'rgba(255,255,255,0.22)',
    border: 'rgba(12,12,14,0.20)',
    mascotFill: '#0C0C0E',
    mascotEye: '#FFFFFF',
  },
  obsidian: {
    bg: '#0C0C0E',
    text: '#FFFFFF',
    muted: 'rgba(255,255,255,0.66)',
    subtle: 'rgba(255,255,255,0.14)',
    accent: '#FF5A36',
    pillBg: '#FF5A36',
    pillText: '#0C0C0E',
    cardBg: '#16161A',
    border: 'rgba(255,255,255,0.12)',
    mascotFill: '#FF5A36',
    mascotEye: '#0C0C0E',
  },
  chalk: {
    bg: '#FFFFFF',
    text: '#0C0C0E',
    muted: '#52525B',
    subtle: 'rgba(12,12,14,0.10)',
    accent: '#FF5A36',
    pillBg: '#0C0C0E',
    pillText: '#FFFFFF',
    cardBg: '#F4F4F6',
    border: 'rgba(12,12,14,0.12)',
    mascotFill: '#FF5A36',
    mascotEye: '#FFFFFF',
  },
  emeraldDark: {
    bg: '#0A110E',
    text: '#FFFFFF',
    muted: 'rgba(255,255,255,0.68)',
    subtle: 'rgba(34,197,94,0.18)',
    accent: '#22C55E',
    pillBg: '#22C55E',
    pillText: '#062814',
    cardBg: '#111C17',
    border: 'rgba(34,197,94,0.25)',
    mascotFill: '#22C55E',
    mascotEye: '#0A110E',
  },
  slateDark: {
    bg: '#0E1016',
    text: '#FFFFFF',
    muted: 'rgba(255,255,255,0.66)',
    subtle: 'rgba(129,140,248,0.20)',
    accent: '#818CF8',
    pillBg: '#818CF8',
    pillText: '#0E1016',
    cardBg: '#161A24',
    border: 'rgba(129,140,248,0.25)',
    mascotFill: '#818CF8',
    mascotEye: '#0E1016',
  },
  amberDark: {
    bg: '#12100B',
    text: '#FFFFFF',
    muted: 'rgba(255,255,255,0.68)',
    subtle: 'rgba(255,159,10,0.20)',
    accent: '#FF9F0A',
    pillBg: '#FF9F0A',
    pillText: '#12100B',
    cardBg: '#1C1810',
    border: 'rgba(255,159,10,0.25)',
    mascotFill: '#FF9F0A',
    mascotEye: '#12100B',
  },
};

const PAGES = [
  { file: 'home.png', palette: 'flame', motif: 'hero', eyebrow: 'KRUZ SOCIAL', title: 'Connect, share, and go live with your squad.', sub: 'Posts, campus Squads, Reels, live audio Spaces, and direct creator support.', path: 'kruzsocial.xyz' },
  { file: 'about-us.png', palette: 'obsidian', motif: 'hero', eyebrow: 'ABOUT US', title: 'Built for real communities.', sub: 'One fast native app for campus life, live rooms, private messaging, and payouts.', path: 'kruzsocial.xyz/about-us' },
  { file: 'careers.png', palette: 'flame', motif: 'hiring', eyebrow: 'WE ARE HIRING', title: 'Careers at Kruz.', sub: 'Help build fast, dependable social software across Kotlin, Swift, Rust, and Web.', path: 'kruzsocial.xyz/careers' },
  { file: 'newsroom.png', palette: 'chalk', motif: 'editorial', eyebrow: 'NEWSROOM', title: 'Official updates and press.', sub: 'Product announcements, milestones, and media resources from the Kruz team.', path: 'kruzsocial.xyz/newsroom' },
  { file: 'blog.png', palette: 'obsidian', motif: 'editorial', eyebrow: 'THE KRUZ BLOG', title: 'Stories, engineering, and culture.', sub: 'Deep dives on Post Market, live Spaces, low-RAM mobile craft, and safety.', path: 'kruzsocial.xyz/blog' },
  { file: 'contact-us.png', palette: 'flame', motif: 'chat', eyebrow: 'CONTACT US', title: 'Talk directly to Kruz.', sub: 'Questions about accounts, reserved handles, partnerships, payouts, or press.', path: 'kruzsocial.xyz/contact-us' },
  { file: 'download.png', palette: 'obsidian', motif: 'device', eyebrow: 'GET THE APP', title: 'Kruz on Android and iOS.', sub: 'Reserve your @username on the waitlist and get early access at launch.', path: 'kruzsocial.xyz/download' },
  { file: 'download-ios.png', palette: 'chalk', motif: 'device', eyebrow: 'IOS & IPADOS', title: 'Kruz for iPhone and iPad.', sub: 'Native SwiftUI speed, CallKit calling, background Spaces, and Dynamic Island.', path: 'kruzsocial.xyz/download/ios' },
  { file: 'download-android.png', palette: 'emeraldDark', motif: 'device', eyebrow: 'ANDROID APP', title: 'Kruz for Android.', sub: 'Jetpack Compose architecture built smooth for everyday 2 GB RAM devices.', path: 'kruzsocial.xyz/download/android' },
  { file: 'help-center.png', palette: 'chalk', motif: 'document', eyebrow: 'SUPPORT HUB', title: 'Kruz Help Center.', sub: 'Guides on accounts, reserved usernames, Squads, Spaces, Wallet, and privacy.', path: 'kruzsocial.xyz/help-center' },
  { file: 'faq.png', palette: 'flame', motif: 'faq', eyebrow: 'SUPPORT · FAQ', title: 'Frequently Asked Questions.', sub: 'Clear answers about Kruz features, safety tools, and creator monetization.', path: 'kruzsocial.xyz/faq' },
  { file: 'terms.png', palette: 'obsidian', motif: 'document', eyebrow: 'LEGAL', title: 'Terms of Service.', sub: 'Rules governing Kruz accounts, usernames, Squads, Wallet, and Post Market.', path: 'kruzsocial.xyz/terms' },
  { file: 'privacy-policy.png', palette: 'emeraldDark', motif: 'shield', eyebrow: 'PRIVACY HUB', title: 'Privacy Policy.', sub: 'How Kruz collects, protects, and minimizes personal data across platforms.', path: 'kruzsocial.xyz/privacy' },
  { file: 'cookies-policy.png', palette: 'amberDark', motif: 'document', eyebrow: 'PRIVACY HUB', title: 'Cookies Policy.', sub: 'Strictly necessary browser storage for sessions, preferences, and caching.', path: 'kruzsocial.xyz/cookies' },
  { file: 'legal-notice.png', palette: 'chalk', motif: 'document', eyebrow: 'LEGAL', title: 'Legal Notice.', sub: 'Intellectual property, copyright, and licensing notices for Kruz software.', path: 'kruzsocial.xyz/legal-notice' },
  { file: 'law-enforcement.png', palette: 'slateDark', motif: 'shield', eyebrow: 'LEGAL PROCESS', title: 'Law Enforcement Guidelines.', sub: 'Verification, preservation, and due-process standards for official requests.', path: 'kruzsocial.xyz/law-enforcement' },
  { file: 'community-guidelines.png', palette: 'flame', motif: 'shield', eyebrow: 'STANDARDS', title: 'Community Guidelines.', sub: 'What is welcome across posts, Squads, Mask Mode, Reels, and live Spaces.', path: 'kruzsocial.xyz/community-guidelines' },
  { file: 'our-approach.png', palette: 'emeraldDark', motif: 'shield', eyebrow: 'SAFETY HUB', title: 'Our Approach to Safety.', sub: 'Privacy boundaries, accountable anonymity, and human appeals by design.', path: 'kruzsocial.xyz/our-approach' },
  { file: 'safety-guidance.png', palette: 'slateDark', motif: 'shield', eyebrow: 'SAFETY HUB', title: 'Safety Guidance.', sub: 'Practical steps to protect your account, Wallet PIN, Spaces, and inbox.', path: 'kruzsocial.xyz/safety-guidance' },
  { file: 'safety-tools.png', palette: 'obsidian', motif: 'shield', eyebrow: 'SAFETY HUB', title: 'Safety Tools.', sub: 'Message Requests, Hide Balance, co-host controls, and verified badges.', path: 'kruzsocial.xyz/safety-tools' },
  { file: 'resources.png', palette: 'chalk', motif: 'chat', eyebrow: 'SAFETY HUB', title: 'Safety Resources.', sub: 'Crisis helplines, moderator standards, and quiet-control guides.', path: 'kruzsocial.xyz/resources' },
  { file: 'transparency-report.png', palette: 'obsidian', motif: 'bars', eyebrow: 'SAFETY HUB', title: 'Transparency Report.', sub: 'Operational accountability across moderation, ledger audits, and appeals.', path: 'kruzsocial.xyz/transparency-report' },
  { file: 'report.png', palette: 'flame', motif: 'shield', eyebrow: 'TRUST & SAFETY', title: 'Report an Issue.', sub: 'Submit a confidential safety, impersonation, or fraud report to Kruz.', path: 'kruzsocial.xyz/report' },
  { file: 'us-privacy-notice.png', palette: 'slateDark', motif: 'document', eyebrow: 'PRIVACY HUB', title: 'Regional Privacy Notice.', sub: 'Statutory rights disclosures under NDPA 2023, GDPR, and US privacy laws.', path: 'kruzsocial.xyz/us-privacy-notice' },
  { file: 'privacy-tips.png', palette: 'emeraldDark', motif: 'shield', eyebrow: 'PRIVACY HUB', title: 'Privacy & Security Tips.', sub: 'Harden your account, Wallet PIN, sessions, and lock-screen previews.', path: 'kruzsocial.xyz/privacy-tips' },
  { file: 'data-rights.png', palette: 'chalk', motif: 'document', eyebrow: 'PRIVACY HUB', title: 'Your Rights Over Your Data.', sub: 'Export, correct, or delete your personal data and waitlist reservations.', path: 'kruzsocial.xyz/data-rights' },
  { file: 'moderation-decisions.png', palette: 'amberDark', motif: 'bars', eyebrow: 'PRIVACY HUB', title: 'Moderation Decision-Making.', sub: 'How automated signals, Squad mods, and human reviewers enforce rules.', path: 'kruzsocial.xyz/moderation-decisions' },
];

for (const page of PAGES) {
  const p = PALETTES[page.palette];
  const titleLines = wrapLines(page.title, 20, 3);
  const subLines = wrapLines(page.sub, 44, 2);
  const titleSize = titleLines.length >= 3 ? 56 : titleLines.some((l) => l.length > 17) ? 62 : 70;
  const lineH = Math.round(titleSize * 1.06);
  const titleStartY = titleLines.length === 1 ? 278 : titleLines.length === 2 ? 256 : 238;
  const subStartY = titleStartY + titleLines.length * lineH + 20;

  const svg = `<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" width="1200" height="630" viewBox="0 0 1200 630">
  <rect width="1200" height="630" fill="${p.bg}"/>
  <!-- Subtle architectural grid -->
  <g stroke="${p.subtle}" stroke-width="1" opacity="0.45">
    <line x1="0" y1="90" x2="1200" y2="90"/>
    <line x1="0" y1="540" x2="1200" y2="540"/>
    <line x1="72" y1="0" x2="72" y2="630"/>
    <line x1="1128" y1="0" x2="1128" y2="630"/>
  </g>
  <!-- Brand top-left lockup -->
  ${mascotSvg(96, 46, 38, page.palette === 'flame' ? '#0C0C0E' : '#FF5A36', page.palette === 'flame' ? '#FFFFFF' : '#0C0C0E', -5)}
  <text x="128" y="57" font-family="Inter" font-weight="800" font-size="30" fill="${p.text}" letter-spacing="-0.8">kruz.</text>

  <!-- Right-side page-specific vector graphic -->
  ${renderMotif(page.motif, p)}

  <!-- Category pill -->
  <rect x="72" y="122" width="${Math.max(132, page.eyebrow.length * 10.8 + 42)}" height="36" rx="18" fill="${p.pillBg}"/>
  <text x="${72 + Math.max(132, page.eyebrow.length * 10.8 + 42) / 2}" y="145" text-anchor="middle" font-family="Inter" font-weight="800" font-size="13.5" fill="${p.pillText}" letter-spacing="1.4">${esc(page.eyebrow)}</text>

  <!-- Title -->
  ${titleLines
    .map(
      (line, idx) =>
        `<text x="72" y="${titleStartY + idx * lineH}" font-family="Inter" font-weight="800" font-size="${titleSize}" fill="${p.text}" letter-spacing="-2">${esc(line)}</text>`,
    )
    .join('\n  ')}

  <!-- Subtitle -->
  ${subLines
    .map(
      (line, idx) =>
        `<text x="72" y="${subStartY + idx * 33}" font-family="Inter" font-weight="500" font-size="22.5" fill="${p.muted}" letter-spacing="-0.2">${esc(line)}</text>`,
    )
    .join('\n  ')}

  <!-- Footer route & brand mark -->
  <text x="72" y="592" font-family="Inter" font-weight="700" font-size="20" fill="${p.text}">${esc(page.path)}</text>
  <text x="1128" y="592" text-anchor="end" font-family="Inter" font-weight="600" font-size="16" fill="${p.muted}">Android · iOS · Web</text>
</svg>`;

  const resvg = new Resvg(svg, {
    fitTo: { mode: 'width', value: 1200 },
    font: {
      fontFiles,
      loadSystemFonts: false,
      defaultFontFamily: 'Inter',
    },
  });
  const png = resvg.render().asPng();
  fs.writeFileSync(path.join(outDir, page.file), png);
}

console.log(`Generated ${PAGES.length} unique 1200x630 OG preview images in ${outDir}`);
