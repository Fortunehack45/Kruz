import { SIDEBAR_NAV_GROUPS, YUBO_ASSETS } from './yuboData';

export type HubId = 'legal' | 'safety-hub' | 'privacy-hub' | 'support';

export interface HubTab {
  id: string;
  label: string;
}

export interface HubConfig {
  id: HubId;
  title: string;
  tabs: HubTab[];
}

export const HUB_CONFIGS: Record<HubId, HubConfig> = {
  legal: {
    id: 'legal',
    title: 'Legal',
    tabs: [
      { id: 'terms', label: 'Terms' },
      { id: 'privacy-policy', label: 'Privacy Policy' },
      { id: 'cookies-policy', label: 'Cookies Policy' },
      { id: 'legal-notice', label: 'Legal Notice' },
      { id: 'law-enforcement', label: 'Law Enforcement' },
    ],
  },
  'safety-hub': {
    id: 'safety-hub',
    title: 'Safety Hub',
    tabs: [
      { id: 'our-approach', label: 'Our Approach' },
      { id: 'safety-guidance', label: 'Safety Guidance' },
      { id: 'safety-tools', label: 'Safety Tools' },
      { id: 'resources', label: 'Resources' },
      { id: 'transparency-report', label: 'Transparency Report' },
      { id: 'report', label: 'Report' },
    ],
  },
  'privacy-hub': {
    id: 'privacy-hub',
    title: 'Privacy Hub',
    tabs: [
      { id: 'privacy-policy', label: 'Privacy Policy' },
      { id: 'us-privacy-notice', label: 'Regional Privacy Notice' },
      { id: 'cookies-policy', label: 'Cookies Policy' },
      { id: 'privacy-tips', label: 'Privacy & Security Tips' },
      { id: 'data-rights', label: 'Your Rights Over Your Data' },
      { id: 'moderation-decisions', label: "Moderation's Decision-Making" },
    ],
  },
  support: {
    id: 'support',
    title: 'Support',
    tabs: [
      { id: 'help-center', label: 'Help Center' },
      { id: 'faq', label: 'FAQ' },
    ],
  },
};

export interface DocumentSection {
  id: string;
  tocLabel: string;
  heading: string;
  paragraphs: string[];
  bullets?: string[];
}

export interface DocumentStat {
  value: string;
  label: string;
  detail: string;
}

export interface HubDocumentPageData {
  id: string;
  defaultHub: HubId | 'standalone';
  bannerTitle?: string;
  title: string;
  lastUpdated?: string;
  layout: 'two-column-toc' | 'single-column';
  sections: DocumentSection[];
  stats?: DocumentStat[];
  hasReportForm?: boolean;
  hasDataRightsRequest?: boolean;
}

export const DOCUMENT_PAGES: Record<string, HubDocumentPageData> = {
  terms: {
    id: 'terms',
    defaultHub: 'legal',
    title: 'Terms of Service',
    lastUpdated: 'Effective 30 December 2026',
    layout: 'two-column-toc',
    sections: [
      {
        id: 'scope',
        tocLabel: '1. Scope & Agreement',
        heading: '1. Scope and Acceptance',
        paragraphs: [
          'These Terms of Service ("Terms") form a binding agreement between you and Kruz ("Kruz", "we", "us") governing your access to the Kruz mobile applications for Android and iOS, the web application at app.kruzsocial.xyz, the website at kruzsocial.xyz, the username waitlist, and all related features including Posts, Squads, Mask Mode, Reels, live Spaces, direct messages, voice and video calls, VibeMatch, and the Kruz Wallet and Post Market (collectively, the "Services").',
          'By reserving a username, registering an account, or using any part of the Services, you agree to be bound by these Terms, our Privacy Policy, our Cookies Policy, our Legal Notice, and our Community Guidelines. If you do not agree, do not use the Services.',
        ],
      },
      {
        id: 'eligibility',
        tocLabel: '2. Eligibility',
        heading: '2. Eligibility and Age Requirements',
        paragraphs: [
          'You must be at least 13 years old (or the minimum digital consent age in your jurisdiction, if higher) to create a Kruz account. If you are under 18, you confirm that your parent or legal guardian has reviewed and agreed to these Terms on your behalf.',
          'Access to Naira Cash Wallet deposits, creator monetization payouts, and bank withdrawals is restricted to users who are at least 18 years old and legally able to hold a bank account and enter into payment agreements.',
        ],
      },
      {
        id: 'accounts',
        tocLabel: '3. Accounts & Security',
        heading: '3. Accounts, Multi-Account Access, and Security',
        paragraphs: [
          'Creating an account requires a valid email address and mobile phone number. Kruz allows you to remain signed into up to 10 accounts on a single device. You are responsible for all activity occurring under every account you control.',
        ],
        bullets: [
          'Provide accurate registration details and keep your password, login codes, and Wallet PIN strictly confidential.',
          'Do not share, sell, lease, or transfer your account credentials to another person without written authorization from Kruz.',
          'Notify Kruz immediately if you suspect unauthorized access to your account or wallet.',
          'You may deactivate or permanently delete your account at any time through in-app Settings.',
        ],
      },
      {
        id: 'usernames',
        tocLabel: '4. Usernames & Waitlist',
        heading: '4. Waitlist Reservations and Username Policy',
        paragraphs: [
          'Our waitlist allows prospective users to reserve one username per unique email address and phone number prior to registration. A reserved handle is held exclusively for the matching email and phone number used to reserve it and becomes permanently claimed once registered to an active profile.',
          'Username squatting, bulk registration, automated reservation scripts, and the sale or brokering of usernames are strictly prohibited. To prevent impersonation, Kruz automatically reserves official system handles and usernames associated with notable public figures, institutions, and registered brands. Verified rights holders may contact Kruz to claim an eligible reserved handle.',
          'Kruz reserves the right to reclaim, modify, or reassign any username that violates trademark rights, impersonates another person or organization, breaches these Terms, or remains inactive.',
        ],
      },
      {
        id: 'conduct',
        tocLabel: '5. Acceptable Use',
        heading: '5. Acceptable Use and Community Standards',
        paragraphs: [
          'You must comply with our Community Guidelines and all applicable laws across every surface of Kruz, including anonymous posts made via Mask Mode, live Spaces, voice and video calls, and direct messages.',
        ],
        bullets: [
          'Do not harass, threaten, defame, dox, or incite violence against any individual or group.',
          'Do not impersonate another person, campus union, brand, verified creator, or Kruz personnel.',
          'Do not upload unlawful, sexually explicit non-consensual, infringing, or deceptive material.',
          'Do not probe, scrape, reverse engineer, overload, or bypass security, rate-limit, or access controls on Kruz infrastructure.',
          'Do not use Kruz to operate phishing schemes, unauthorized lotteries, pyramid schemes, or fraudulent fundraising.',
        ],
      },
      {
        id: 'content',
        tocLabel: '6. User Content',
        heading: '6. Your Content and License to Kruz',
        paragraphs: [
          'You retain ownership of the text, photos, videos, audio, and other content you create and post on Kruz. You represent that you have all rights necessary to share that content without infringing third-party copyright, trademark, or privacy rights.',
          'By posting content to Kruz, you grant Kruz a worldwide, non-exclusive, royalty-free, sublicensable license to host, store, transcode, reproduce, display, and distribute your content solely as required to operate, improve, moderate, and promote the Services. This license ends when you delete your content or account, except for content retained in backups, reposted/quoted by others as permitted by product functionality, or held for legal compliance.',
          'If you speak in a live Kruz Space where recording is enabled by the host, you consent to that session being recorded and made available as a replay on Kruz.',
        ],
      },
      {
        id: 'wallet',
        tocLabel: '7. Wallet & Post Market',
        heading: '7. Kruz Wallet, Payments, and Post Market',
        paragraphs: [
          'Kruz operates two distinct balances: a Naira (NGN) Cash Wallet processed through licensed third-party payment processor Paystack, and non-cash Kruz Points (KZ) used for in-app community engagement and Post Market mechanics.',
          'Kruz Points (KZ) are virtual platform units with no guaranteed monetary value outside published creator reward programs, and they do not constitute deposits, securities, or legal tender.',
        ],
        bullets: [
          'Deposits, tips, paid Squad subscriptions, peer-to-peer transfers, and bank withdrawals are subject to applicable Paystack transfer fees, statutory levies, minimum withdrawal thresholds, and security holds.',
          'All Naira transactions are final once settled unless reversed due to verified technical error or fraud investigation.',
          'Kruz may place temporary holds on payouts to verify identity, investigate chargebacks, or comply with anti-money-laundering and financial regulations.',
          'Creators are solely responsible for reporting and paying any taxes applicable to earnings received through Kruz.',
        ],
      },
      {
        id: 'ip',
        tocLabel: '8. Intellectual Property',
        heading: '8. Kruz Intellectual Property',
        paragraphs: [
          'All Kruz software, mobile and web applications, backend systems, Rust modules, schemas, visual designs, trademarks, logos, and documentation are the proprietary property of Kruz (Copyright © {{CURRENT_YEAR}} Kruz. All Rights Reserved).',
          'Except for the limited, revocable right to use the Services in accordance with these Terms, no license is granted to copy, modify, redistribute, decompile, scrape, or train machine learning models on any part of Kruz.',
        ],
      },
      {
        id: 'enforcement',
        tocLabel: '9. Enforcement & Appeals',
        heading: '9. Moderation, Restrictions, and Termination',
        paragraphs: [
          'We may remove content, restrict specific features (such as posting, messaging, calling, or monetization), freeze disputed wallet payouts, or permanently suspend accounts that violate these Terms or create safety or legal risk for Kruz or other users.',
          'Where practical, we state the reason for account restrictions or suspensions and provide an in-app appeals flow so affected users can request human review.',
        ],
      },
      {
        id: 'liability',
        tocLabel: '10. Disclaimers & Liability',
        heading: '10. Disclaimers, Limitation of Liability, and Indemnity',
        paragraphs: [
          'The Services are provided on an "as is" and "as available" basis without warranties of any kind, whether express or implied, including implied warranties of merchantability, fitness for a particular purpose, or uninterrupted availability.',
          'To the maximum extent permitted by law, Kruz and its officers, employees, and partners shall not be liable for any indirect, incidental, consequential, or punitive damages, or for loss of profits, data, or goodwill arising from your use of the Services. Kruz’s aggregate liability for any claim arising out of these Terms shall not exceed the greater of the fees you paid to Kruz in the 12 months preceding the claim or ₦50,000.',
          'You agree to indemnify and hold Kruz harmless from claims, damages, and reasonable legal expenses arising from your content, your misuse of the Services, or your breach of these Terms.',
        ],
      },
      {
        id: 'governing-law',
        tocLabel: '11. Law & Contact',
        heading: '11. Changes, Governing Law, and Contact',
        paragraphs: [
          'We may revise these Terms to reflect product updates or legal requirements. Material changes will be announced inside the app or on this page before taking effect. Continued use after the effective date constitutes acceptance.',
          'These Terms are governed by the laws of the Federal Republic of Nigeria, without regard to conflict-of-law principles, alongside applicable mandatory consumer protection statutes in your jurisdiction. If any provision is held unenforceable, the remaining provisions remain in full effect.',
          'Legal notices and questions regarding these Terms may be sent to fortunedomination@gmail.com.',
        ],
      },
    ],
  },
  'privacy-policy': {
    id: 'privacy-policy',
    defaultHub: 'privacy-hub',
    title: 'Privacy Policy',
    lastUpdated: 'Effective 30 December 2026',
    layout: 'two-column-toc',
    sections: [
      {
        id: 'scope',
        tocLabel: '1. Scope',
        heading: '1. Scope of This Policy',
        paragraphs: [
          'This Privacy Policy describes how Kruz collects, uses, stores, shares, and protects personal data when you use the Kruz Android and iOS apps, the web app at app.kruzsocial.xyz, the website at kruzsocial.xyz, and the Kruz username waitlist.',
        ],
      },
      {
        id: 'data-provided',
        tocLabel: '2. Data You Provide',
        heading: '2. Information You Provide Directly',
        paragraphs: [
          'We collect the information you supply when creating an account, reserving a username, posting content, or transacting in the Kruz Wallet:',
        ],
        bullets: [
          'Account & Waitlist Details: Email address, mobile phone number (stored in E.164 format and cryptographic hash for lookup), chosen @username, display name, date of birth, gender, campus/hub selection, bio, and profile or banner media.',
          'Content & Communications: Posts, Squad threads (including Mask Mode posts linked internally for safety enforcement), Reels, Stories, comments, live Space audio and saved replays, direct messages, and call signaling metadata.',
          'Wallet & Verification Records: Bank account details submitted for Paystack withdrawals, verification documents submitted for creator or organization badges, and support or appeal submissions.',
        ],
      },
      {
        id: 'contacts',
        tocLabel: '3. Contacts & Discovery',
        heading: '3. Phone Numbers and Optional Contact Discovery',
        paragraphs: [
          'A phone number is required during registration to deter spam, enforce one-per-user waitlist claims, and support optional friend discovery. Your phone number and email address are never displayed publicly on your profile.',
          'If you enable contact access in the mobile app, Kruz hashes phone numbers from your address book using SHA-256 so we can identify contacts who already use Kruz or notify you when a saved contact joins. Your contact labels are used strictly to display notifications to you, are never shared with other users, and contact sync can be disabled at any time in Settings.',
        ],
      },
      {
        id: 'auto-collected',
        tocLabel: '4. Technical Data',
        heading: '4. Information Collected Automatically',
        paragraphs: [
          'To deliver fast feeds, live calls, and multi-account push notifications, our systems process limited technical data:',
        ],
        bullets: [
          'Device & Notification Tokens: Operating system version, app version, and Firebase Cloud Messaging (FCM) or Apple Push Notification service (APNs) tokens mapped to your signed-in account slots.',
          'Usage & Ranking Signals: Feed interactions, views, follows, Squad memberships, and muted keywords used to rank content and prevent duplicate view inflation.',
          'Security & Diagnostics: IP address, request timestamps, rate-limit counters, and crash logs used to block abuse and diagnose app errors.',
        ],
      },
      {
        id: 'permissions',
        tocLabel: '5. Device Permissions',
        heading: '5. Camera, Microphone, and Media Permissions',
        paragraphs: [
          'Kruz requests camera, microphone, and photo library access only when you initiate features that require them, such as recording Stories or Reels, joining voice or video calls, hosting or speaking in a Space, or matching in VibeMatch. You can revoke any permission in your device settings at any time.',
        ],
      },
      {
        id: 'how-we-use',
        tocLabel: '6. How We Use Data',
        heading: '6. How We Use Personal Data',
        paragraphs: [
          'We process personal data solely to operate, secure, and improve Kruz:',
        ],
        bullets: [
          'Authenticate sessions, route notifications to the correct account slot, and match waitlist reservations to legitimate signups.',
          'Deliver feeds, Squads, Reels, Spaces, direct messages, and WebRTC voice/video sessions.',
          'Process Naira deposits, tips, subscriptions, and bank withdrawals through Paystack and issue verifiable receipts.',
          'Detect spam, impersonation, reserved-handle abuse, payment fraud, and violations of our Community Guidelines.',
          'Comply with statutory obligations, including Nigerian financial record-keeping and data protection laws.',
        ],
      },
      {
        id: 'sharing',
        tocLabel: '7. Data Sharing',
        heading: '7. When We Share Information',
        paragraphs: [
          'Kruz does not sell personal data, private messages, contact hashes, or wallet histories to advertisers or data brokers. We share data only in the following circumstances:',
        ],
        bullets: [
          'Infrastructure & Payment Processors: Cloud hosting and database providers, Paystack (for Naira payment processing and bank verification), and Google/Apple push notification gateways under contractual confidentiality obligations.',
          'Public Content: Posts, replies, public profile details, and public Squad activity you choose to publish are visible to other users according to your privacy settings.',
          'Legal & Safety Requirements: When required by valid court order, statutory demand, or to prevent an imminent threat to life or financial fraud.',
        ],
      },
      {
        id: 'security-retention',
        tocLabel: '8. Security & Retention',
        heading: '8. Security Controls and Data Retention',
        paragraphs: [
          'All traffic between Kruz clients and servers is encrypted in transit over TLS. Database access is enforced through row-level security policies, financial ledgers are integrity-checked, and sensitive controls such as Wallet PIN and Hide Balance protect on-device privacy.',
          'We retain account data for as long as your account remains active. Waitlist reservations are retained until claimed, released, or deleted upon request. When you delete your account, profile and social data are removed from active systems within 30 days, while payment ledger and fraud-prevention records are retained only for the period mandated by Nigerian tax, financial, and anti-fraud statutes.',
        ],
      },
      {
        id: 'children',
        tocLabel: '9. Children',
        heading: '9. Children’s Privacy',
        paragraphs: [
          'Kruz is not directed to children under 13, and we do not knowingly collect personal data from anyone under 13. If you believe an underage user has created an account, contact fortunedomination@gmail.com and we will promptly terminate the account and erase its data.',
        ],
      },
      {
        id: 'rights-contact',
        tocLabel: '10. Rights & Contact',
        heading: '10. Your Privacy Rights and Contact',
        paragraphs: [
          'Under the Nigeria Data Protection Act (NDPA) 2023, the EU/UK GDPR, and similar laws, you have the right to request access to your data, correct inaccurate information, export your records, object to certain processing, withdraw consent for optional features (such as contact sync), and delete your account.',
          'Manage settings directly inside the Kruz app or send privacy inquiries and formal requests to fortunedomination@gmail.com.',
        ],
      },
    ],
  },
  'cookies-policy': {
    id: 'cookies-policy',
    defaultHub: 'privacy-hub',
    title: 'Cookies Policy',
    lastUpdated: 'Effective 30 December 2026',
    layout: 'two-column-toc',
    sections: [
      {
        id: 'overview',
        tocLabel: '1. Overview',
        heading: '1. How Kruz Uses Cookies and Browser Storage',
        paragraphs: [
          'When you access kruzsocial.xyz or the web application at app.kruzsocial.xyz, Kruz uses strictly necessary cookies and browser storage (such as localStorage and sessionStorage) to maintain authenticated sessions, preserve user preferences, and keep navigation responsive.',
          'Kruz does not deploy third-party cross-site advertising trackers on its website or web application.',
        ],
      },
      {
        id: 'categories',
        tocLabel: '2. Storage Categories',
        heading: '2. Categories of Storage We Use',
        paragraphs: [
          'Browser storage on Kruz is limited to three functional categories:',
        ],
        bullets: [
          'Strictly Necessary Authentication & Security: Stores encrypted session tokens, CSRF/security state, and isolated account switcher credentials so you remain signed in safely.',
          'User Preferences: Remembers your selected display language on kruzsocial.xyz, theme mode (Dark, OLED, or Light), Hide Balance toggle, and notification settings.',
          'Performance Caching: Temporarily caches recent feed metadata and translations in browser storage to reduce data usage and page load latency.',
        ],
      },
      {
        id: 'controls',
        tocLabel: '3. Browser Controls',
        heading: '3. Managing or Clearing Browser Storage',
        paragraphs: [
          'You can inspect, block, or clear cookies and local storage at any time through your browser settings. Blocking strictly necessary storage will prevent you from staying signed into app.kruzsocial.xyz and will reset saved display preferences.',
        ],
      },
    ],
  },
  'legal-notice': {
    id: 'legal-notice',
    defaultHub: 'legal',
    title: 'Legal Notice',
    lastUpdated: 'Copyright © {{CURRENT_YEAR}} Kruz. All Rights Reserved.',
    layout: 'two-column-toc',
    sections: [
      {
        id: 'ownership',
        tocLabel: '1. Ownership',
        heading: '1. Proprietary Ownership',
        paragraphs: [
          'All source code, compiled binaries, Android and iOS applications, web applications, administrative consoles, backend services, Rust core modules, database schemas, interface designs, icons, logos, brand names, and documentation (collectively, the "Software") are the exclusive intellectual property and confidential property of Kruz.',
          'The Software is proprietary and is not open source. No license—express, implied, or by estoppel—is granted to copy, modify, or redistribute any portion of the Software without prior written authorization signed by the copyright holder.',
        ],
      },
      {
        id: 'prohibited',
        tocLabel: '2. Prohibited Actions',
        heading: '2. Strictly Prohibited Actions',
        paragraphs: [
          'Without express prior written authorization from Kruz, no individual, company, automated tool, or third party may:',
        ],
        bullets: [
          'Copy, clone, mirror, or reproduce any portion of the Software, source code, database schema, or brand assets.',
          'Redistribute, resell, sublicense, rent, or republish the Software in whole or in part.',
          'Modify, adapt, or build derivative works based on Kruz code, architecture, or visual identity.',
          'Reverse engineer, decompile, disassemble, or scrape proprietary code, ranking models, or user data.',
          'Remove or alter any copyright, trademark, or ownership notices.',
          'Use any part of the Software or its assets to train machine learning models or develop competing services.',
        ],
      },
      {
        id: 'enforcement',
        tocLabel: '3. Legal Enforcement',
        heading: '3. Copyright Enforcement',
        paragraphs: [
          'Unauthorized copying, theft, redistribution, or infringement of Kruz intellectual property violates the Nigerian Copyright Act, the Digital Millennium Copyright Act (DMCA), the WIPO Copyright Treaty, and applicable cybercrime statutes.',
          'Kruz enforces its intellectual property rights through formal platform takedowns, app store removal requests, civil injunctive and damages proceedings, and criminal referrals where warranted.',
        ],
      },
      {
        id: 'contact',
        tocLabel: '4. Contact',
        heading: '4. Licensing and Infringement Notices',
        paragraphs: [
          'Direct licensing requests, trademark inquiries, and DMCA or copyright infringement notices to fortunedomination@gmail.com.',
        ],
      },
    ],
  },
  'law-enforcement': {
    id: 'law-enforcement',
    defaultHub: 'legal',
    title: 'Law Enforcement Guidelines',
    lastUpdated: 'Effective 30 December 2026',
    layout: 'two-column-toc',
    sections: [
      {
        id: 'overview',
        tocLabel: '1. Overview',
        heading: '1. Scope and Legal Compliance',
        paragraphs: [
          'Kruz cooperates with authorized law enforcement agencies in compliance with Nigerian law, applicable international treaties, and established due-process safeguards. All requests are reviewed for legal validity and scope before any data is disclosed.',
        ],
      },
      {
        id: 'process',
        tocLabel: '2. Required Process',
        heading: '2. Legal Process Requirements',
        paragraphs: [
          'Non-emergency requests for account metadata, private communications, or wallet transaction records must be supported by binding legal process issued by a court or competent statutory authority.',
        ],
        bullets: [
          'Submit requests from an official government or law enforcement domain to fortunedomination@gmail.com.',
          'Identify the target account precisely using the @username, account ID, email address, phone number, or transaction reference.',
          'Specify the narrowest relevant date range and exact categories of records sought, along with the authorizing statute or court order.',
        ],
      },
      {
        id: 'preservation',
        tocLabel: '3. Preservation',
        heading: '3. Account Preservation Requests',
        paragraphs: [
          'Upon receiving a signed preservation request from an authorized agency, Kruz will preserve a snapshot of existing account records for 90 calendar days pending receipt of formal legal process. Preservation may be extended once for an additional 90 days upon timely written request.',
        ],
      },
      {
        id: 'emergency',
        tocLabel: '4. Emergencies & Notice',
        heading: '4. Emergency Disclosures and User Notice',
        paragraphs: [
          'Where an authorized officer certifies in writing an imminent risk of death or serious physical injury, Kruz may disclose strictly limited records necessary to avert the threat without delay.',
          'Unless prohibited by law, court sealing order, or an active threat to safety or child protection, Kruz’s policy is to notify affected users before producing account records.',
        ],
      },
    ],
  },
  'our-approach': {
    id: 'our-approach',
    defaultHub: 'safety-hub',
    title: 'Our Approach',
    layout: 'two-column-toc',
    sections: [
      {
        id: 'architecture',
        tocLabel: 'Safety by Design',
        heading: 'Safety Built Into the Product',
        paragraphs: [
          'Trust on a social platform comes from clear controls, predictable enforcement, and financial accountability. Rather than bolting moderation on after launch, Kruz embeds privacy boundaries, reporting pipelines, and payment safeguards directly into every surface.',
        ],
      },
      {
        id: 'pillars',
        tocLabel: 'Key Protections',
        heading: 'How Kruz Protects Members',
        paragraphs: [
          'Our safety operations focus on the areas where risk actually occurs on campus and creator networks:',
        ],
        bullets: [
          'Direct Message Boundaries: Messages from accounts you do not follow are routed to Message Requests by default so unwanted media or spam never lands in your primary inbox.',
          'Accountable Anonymity: Mask Mode conceals your username from other members inside participating Squads while preserving internal attribution so moderators and Trust & Safety can act on abuse.',
          'Financial Integrity: Withdrawals require a dedicated Wallet PIN, balances can be masked on screen with Hide Balance, and every Naira deposit, tip, or payout generates a verifiable receipt.',
          'Live Room Moderation: Space hosts and co-hosts control stage access, can mute or remove disruptive speakers immediately, and control whether replays are published.',
        ],
      },
      {
        id: 'enforcement',
        tocLabel: 'Enforcement',
        heading: 'Consistent Enforcement and Human Appeals',
        paragraphs: [
          'Automated checks catch obvious spam, phishing links, and impersonation early, while account restrictions, suspensions, and payout disputes are reviewed by human operators with a structured appeals process.',
        ],
      },
    ],
  },
  'safety-guidance': {
    id: 'safety-guidance',
    defaultHub: 'safety-hub',
    title: 'Safety Guidance',
    layout: 'two-column-toc',
    sections: [
      {
        id: 'account-hygiene',
        tocLabel: 'Account Security',
        heading: 'Securing Your Account',
        paragraphs: [
          'Use a unique password for Kruz and never share one-time verification codes. Kruz staff will never ask for your password, login code, or Wallet PIN in a DM, Space, or email.',
        ],
      },
      {
        id: 'wallet-safety',
        tocLabel: 'Wallet & Payouts',
        heading: 'Protecting Your Wallet',
        paragraphs: [
          'Treat your Kruz Cash Wallet with the same care as your primary banking app:',
        ],
        bullets: [
          'Set a Wallet PIN that differs from your phone unlock code before making transfers or bank withdrawals.',
          'Toggle Hide Balance whenever viewing your wallet in public or sharing your screen.',
          'Verify a creator’s handle and badge before sending tips or subscribing to paid Squads.',
          'Keep downloadable receipts for any transfer or withdrawal you may need to reference later.',
        ],
      },
      {
        id: 'live-rooms',
        tocLabel: 'Spaces & VibeMatch',
        heading: 'Running Safe Live Spaces and Calls',
        paragraphs: [
          'For large campus Spaces, appoint co-hosts before opening the stage so speaker requests and disruptions are handled promptly. In VibeMatch, you can end a session or file a report with a single tap if another participant violates our guidelines.',
        ],
      },
      {
        id: 'boundaries',
        tocLabel: 'Blocking & Muting',
        heading: 'Managing Unwanted Contact',
        paragraphs: [
          'Blocking an account prevents them from viewing your profile, replying to your posts, or messaging you. You can also mute specific keywords or accounts without notifying them.',
        ],
      },
    ],
  },
  'safety-tools': {
    id: 'safety-tools',
    defaultHub: 'safety-hub',
    title: 'Safety Tools',
    layout: 'two-column-toc',
    sections: [
      {
        id: 'dm-privacy',
        tocLabel: 'Message Requests',
        heading: 'DM Privacy and Message Requests',
        paragraphs: [
          'Configure who can send direct messages in Settings → Privacy. Unfamiliar senders are placed in Message Requests where you can read previews, accept, delete, or block without sending read receipts.',
        ],
      },
      {
        id: 'wallet-controls',
        tocLabel: 'Wallet Controls',
        heading: 'Wallet PIN and Hide Balance',
        paragraphs: [
          'Hide Balance masks Naira and KZ amounts across Wallet screens until you explicitly reveal them. Outgoing transfers and Paystack bank withdrawals require Wallet PIN verification.',
        ],
      },
      {
        id: 'space-controls',
        tocLabel: 'Space Controls',
        heading: 'Host and Co-Host Audio Controls',
        paragraphs: [
          'Space hosts can invite or revoke co-hosts, approve or decline speaker requests, mute microphones, remove disruptive listeners, and disable replay saving before ending a session.',
        ],
      },
      {
        id: 'verification',
        tocLabel: 'Verification & Badges',
        heading: 'Verification Badges and Reserved Handles',
        paragraphs: [
          'Verified individual, organization, and campus badges distinguish official accounts from lookalikes, and automated reserved-handle protection blocks squatting on public figure and brand usernames.',
        ],
      },
    ],
  },
  resources: {
    id: 'resources',
    defaultHub: 'safety-hub',
    title: 'Resources',
    layout: 'two-column-toc',
    sections: [
      {
        id: 'controls',
        tocLabel: 'Feed & Quiet Controls',
        heading: 'Managing Notifications and Feed Filters',
        paragraphs: [
          'Customize push notification categories independently per account in Settings → Notifications, mute keywords across your feed, and enable Dark or OLED mode for low-light reading.',
        ],
      },
      {
        id: 'helplines',
        tocLabel: 'Crisis Helplines',
        heading: 'Independent Crisis and Mental Health Helplines',
        paragraphs: [
          'If you or someone you know is in immediate distress, contact a local emergency service or a confidential helpline:',
        ],
        bullets: [
          'Nigeria: Mentally Aware Nigeria Initiative (MANI) — 0809 111 6264 · SURPIN Helpline — 0908 021 7555.',
          'United Kingdom: Samaritans — call 116 123 or text SHOUT to 85258.',
          'United States & Canada: Call or text 988 (Suicide & Crisis Lifeline).',
          'Worldwide Directory: findahelpline.com.',
        ],
      },
      {
        id: 'moderators',
        tocLabel: 'Squad Moderators',
        heading: 'Standards for Squad Administrators',
        paragraphs: [
          'Squad admins can define clear topic flairs, pin community rules, appoint co-moderators, and remove off-topic or abusive posts. Squad rules may be stricter than Kruz’s baseline guidelines, but never more permissive.',
        ],
      },
    ],
  },
  'transparency-report': {
    id: 'transparency-report',
    defaultHub: 'safety-hub',
    title: 'Transparency Report',
    lastUpdated: 'Reporting Period: 2026 Baseline',
    layout: 'two-column-toc',
    stats: [
      {
        value: '24/7',
        label: 'Safety Intake',
        detail: 'Continuous in-app and web reporting intake with escalation for urgent harm and fraud.',
      },
      {
        value: '10',
        label: 'Isolated Account Slots',
        detail: 'Per-account token isolation and targeted push routing on shared devices.',
      },
      {
        value: '100%',
        label: 'Ledger Auditability',
        detail: 'Verifiable receipts for Naira transactions and SHA-256 hash-chained Post Market trades.',
      },
    ],
    sections: [
      {
        id: 'overview',
        tocLabel: 'Overview',
        heading: 'Accountability in Enforcement',
        paragraphs: [
          'This report outlines the operational controls Kruz maintains across moderation, financial safety, and government data requests. As platform volume grows, Kruz will publish periodic enforcement metrics here.',
        ],
      },
      {
        id: 'operations',
        tocLabel: 'Operations',
        heading: 'How Reports Are Processed',
        paragraphs: [
          'Incoming reports are triaged by severity—prioritizing threats of physical harm, non-consensual imagery, child safety, and active wallet scams before routine spam or off-topic disputes.',
        ],
        bullets: [
          'Automated filters block known phishing URLs, bulk spam bursts, and unauthorized impersonation handles.',
          'Squad moderators manage community-specific rules and flairs within their own Squads.',
          'Kruz Trust & Safety handles platform-wide bans, Mask Mode unmasking for severe violations, and payout fraud holds.',
        ],
      },
      {
        id: 'appeals',
        tocLabel: 'Appeals',
        heading: 'Appeals and Reversals',
        paragraphs: [
          'Every restricted or suspended account receives an explanation of the action taken and access to an in-app appeal form reviewed by a human operator.',
        ],
      },
    ],
  },
  report: {
    id: 'report',
    defaultHub: 'safety-hub',
    title: 'Report an Issue',
    layout: 'two-column-toc',
    hasReportForm: true,
    sections: [
      {
        id: 'confidential',
        tocLabel: 'Confidentiality',
        heading: 'Confidential Safety Reporting',
        paragraphs: [
          'Reports submitted to Kruz Trust & Safety are confidential. Your identity is never disclosed to the reported account.',
        ],
      },
      {
        id: 'in-app',
        tocLabel: 'In-App Reporting',
        heading: 'Reporting Directly Inside Kruz',
        paragraphs: [
          'For the fastest review, use the Report option in the three-dot menu on any post, Mask Mode thread, Reel, live Space, profile, or message. In-app reports attach immutable message and post identifiers automatically.',
        ],
      },
      {
        id: 'web-report',
        tocLabel: 'Web Form',
        heading: 'Submit a Report From the Web',
        paragraphs: [
          'If you cannot access the app or are reporting on behalf of another person, use the form below.',
        ],
      },
    ],
  },
  'us-privacy-notice': {
    id: 'us-privacy-notice',
    defaultHub: 'privacy-hub',
    title: 'Regional Privacy Notice',
    lastUpdated: 'Effective 30 December 2026',
    layout: 'two-column-toc',
    sections: [
      {
        id: 'scope',
        tocLabel: 'Jurisdictions',
        heading: 'NDPA 2023, GDPR, and US State Privacy Laws',
        paragraphs: [
          'This notice supplements our Privacy Policy with jurisdiction-specific disclosures for residents of Nigeria under the Nigeria Data Protection Act (NDPA) 2023, the European Economic Area and United Kingdom under the GDPR, and US states with comprehensive consumer privacy statutes (including California under the CCPA/CPRA).',
        ],
      },
      {
        id: 'rights',
        tocLabel: 'Statutory Rights',
        heading: 'Your Statutory Data Rights',
        paragraphs: [
          'Depending on your jurisdiction, you have the right to:',
        ],
        bullets: [
          'Know and Access: Confirm whether we process your personal data and obtain a portable copy of it.',
          'Rectification: Correct inaccurate or incomplete account details.',
          'Erasure: Request deletion of your personal data, subject to statutory financial and fraud-prevention retention requirements.',
          'Restriction & Objection: Object to or restrict non-essential processing and withdraw consent for optional permissions such as contact sync.',
          'No Sale or Cross-Context Behavioral Sharing: Kruz does not sell personal information or share it for cross-context behavioral advertising, and we will never discriminate against you for exercising your privacy rights.',
        ],
      },
      {
        id: 'submit',
        tocLabel: 'Exercising Rights',
        heading: 'How to Submit a Request',
        paragraphs: [
          'Exercise your rights through in-app Settings, the Your Rights Over Your Data portal, or by writing to fortunedomination@gmail.com. We verify account ownership before fulfilling requests and respond within 30 days (or any shorter period mandated by local law).',
        ],
      },
    ],
  },
  'privacy-tips': {
    id: 'privacy-tips',
    defaultHub: 'privacy-hub',
    title: 'Privacy & Security Tips',
    layout: 'two-column-toc',
    sections: [
      {
        id: 'account-security',
        tocLabel: 'Account & Wallet',
        heading: 'Hardening Your Account and Wallet',
        paragraphs: [
          'Review these controls after creating your account:',
        ],
        bullets: [
          'Use a dedicated Wallet PIN that does not match your phone lock code or birth date.',
          'Keep Hide Balance enabled when checking your wallet in shared spaces.',
          'Review your signed-in sessions periodically and remove devices you no longer use.',
          'Ignore messages or external sites offering free Kruz Points or requesting your verification code.',
        ],
      },
      {
        id: 'dm-controls',
        tocLabel: 'Inbox & Notifications',
        heading: 'Controlling Inbox Access and Lock-Screen Previews',
        paragraphs: [
          'Open Settings → Privacy to keep non-followers in Message Requests, disable optional contact sync if you prefer not to be discoverable by phone number, and adjust lock-screen notification previews in your device settings.',
        ],
      },
    ],
  },
  'data-rights': {
    id: 'data-rights',
    defaultHub: 'privacy-hub',
    title: 'Your Rights Over Your Data',
    layout: 'two-column-toc',
    hasDataRightsRequest: true,
    sections: [
      {
        id: 'overview',
        tocLabel: 'Overview',
        heading: 'Managing Your Personal Data',
        paragraphs: [
          'Every Kruz user can review, update, export, or permanently delete their account data at no cost. Most controls are available immediately inside Settings.',
        ],
      },
      {
        id: 'request-types',
        tocLabel: 'Request Types',
        heading: 'Requests You Can Submit',
        paragraphs: [
          'Use the portal below or email fortunedomination@gmail.com to:',
        ],
        bullets: [
          'Export a machine-readable copy of your profile, posts, and wallet receipts.',
          'Correct inaccurate account or verification records.',
          'Permanently delete your account and associated personal data.',
          'Remove a waitlist reservation prior to account signup.',
        ],
      },
      {
        id: 'portal',
        tocLabel: 'Request Portal',
        heading: 'Submit a Privacy Request',
        paragraphs: [
          'Select the request type below and provide the email address registered on your Kruz account or waitlist entry so we can verify your identity.',
        ],
      },
    ],
  },
  'moderation-decisions': {
    id: 'moderation-decisions',
    defaultHub: 'privacy-hub',
    title: "Moderation's Decision-Making",
    layout: 'two-column-toc',
    sections: [
      {
        id: 'process',
        tocLabel: 'Review Pipeline',
        heading: 'How Moderation Decisions Are Made',
        paragraphs: [
          'Content and account enforcement on Kruz uses a layered approach combining automated safety signals, Squad-level community moderators, and human Trust & Safety reviewers.',
        ],
      },
      {
        id: 'automation',
        tocLabel: 'Automated Checks',
        heading: 'Role of Automated Signals',
        paragraphs: [
          'Automated rules handle objective, high-volume threats such as rate-limit abuse, known phishing domains, duplicate spam, and reserved public-figure username protection.',
        ],
      },
      {
        id: 'human-review',
        tocLabel: 'Human Review',
        heading: 'Human Review and Appeals',
        paragraphs: [
          'Context-dependent enforcement—including account restrictions, suspensions, Mask Mode escalations, and disputed payout holds—is reviewed by human operators. When action is taken against an account, the affected user is informed of the policy cited and may submit an appeal for independent review.',
        ],
      },
    ],
  },
  'community-guidelines': {
    id: 'community-guidelines',
    defaultHub: 'standalone',
    bannerTitle: 'Community Guidelines',
    title: 'Community Guidelines',
    lastUpdated: 'Effective 30 December 2026',
    layout: 'single-column',
    sections: [
      {
        id: 'overview',
        tocLabel: 'Overview',
        heading: 'Overview',
        paragraphs: [
          'These Community Guidelines define what is and is not permitted on Kruz. They apply to all accounts and every feature—including public posts, Squads, Mask Mode threads, Reels, Stories, live audio Spaces, VibeMatch, direct messages, and the Post Market.',
        ],
      },
      {
        id: 'authenticity',
        tocLabel: '1. Authenticity',
        heading: '1. Authenticity, Impersonation, and Mask Mode',
        paragraphs: [
          'Mask Mode hides your handle from other members inside participating Squads so you can discuss sensitive topics candidly. Mask Mode is not an exemption from these guidelines; Kruz retains internal attribution for safety enforcement.',
        ],
        bullets: [
          'Do not impersonate another person, student union, public figure, brand, or Kruz staff member.',
          'Do not reserve, squat, or trade usernames intended for other people or organizations.',
          'Do not operate coordinated spam networks, fake engagement rings, or deceptive giveaways.',
        ],
      },
      {
        id: 'harassment',
        tocLabel: '2. Harassment & Privacy',
        heading: '2. No Harassment, Hate Speech, or Doxxing',
        paragraphs: [
          'Critique ideas freely, not people. Targeted abuse, credible threats, slurs, stalking, sexual harassment, non-consensual intimate imagery, and publishing someone’s private phone number, home address, or financial details will result in immediate removal and account action.',
        ],
      },
      {
        id: 'financial',
        tocLabel: '3. Financial Integrity',
        heading: '3. Honest Conduct in the Wallet and Post Market',
        paragraphs: [
          'Scams, phishing for Wallet PINs or login codes, fraudulent payment disputes, wash trading, and deceptive fundraising are strictly prohibited and may result in permanent suspension and payout forfeiture where permitted by law.',
        ],
      },
      {
        id: 'live-media',
        tocLabel: '4. Live & Media Safety',
        heading: '4. Reels, Stories, Spaces, and VibeMatch',
        paragraphs: [
          'Graphic violence, promotion of self-harm or suicide, child exploitation, terrorism, non-consensual recordings of private spaces, and illegal goods or services are banned across all video, audio, and live calling features.',
        ],
      },
      {
        id: 'enforcement',
        tocLabel: '5. Enforcement',
        heading: '5. Enforcement and Appeals',
        paragraphs: [
          'Enforcement scales with severity and history—ranging from content removal and temporary restrictions on posting, messaging, calling, or monetization to permanent account suspension. Users who believe an action was taken in error may submit an appeal in-app for human review.',
        ],
      },
    ],
  },
};

export interface NewsroomArticle {
  id: string;
  date: string;
  category: 'Economy' | 'Product' | 'Safety' | 'Engineering';
  title: string;
  summary: string;
  image: string;
  relatedBlogId?: string;
}

export const NEWSROOM_ARTICLES: NewsroomArticle[] = [
  {
    id: 'post-market-lean4',
    date: 'December 2026',
    category: 'Economy',
    title: 'Kruz Launches Post Market and Direct Naira Wallet Payouts for Creators',
    summary:
      'Creators can receive tips, Squad subscriptions, and direct post backing with Paystack bank withdrawals and downloadable transaction receipts.',
    image: YUBO_ASSETS.heroFriendsGroup,
    relatedBlogId: 'inside-the-kruz-post-market',
  },
  {
    id: 'spaces-dynamic-island',
    date: 'November 2026',
    category: 'Product',
    title: 'Kruz Spaces Adds Recorded Replays and Background Playback on iOS and Android',
    summary:
      'Host live audio rooms with co-host controls, keep listening while switching apps, and publish recorded sessions for your Squad.',
    image: YUBO_ASSETS.friendsMealPortrait,
    relatedBlogId: 'kruz-spaces-vibematch-dynamic-island',
  },
  {
    id: 'dm-privacy-hardening',
    date: 'October 2026',
    category: 'Safety',
    title: 'Expanded Message Requests and DM Privacy Controls Roll Out Across Kruz',
    summary:
      'Default filtering for non-followers and per-account notification privacy give members tighter control over every inbox.',
    image: YUBO_ASSETS.blogObsession,
    relatedBlogId: 'mask-mode-and-dm-privacy',
  },
  {
    id: 'low-ram-architecture',
    date: 'September 2026',
    category: 'Engineering',
    title: 'Building Kruz Natively for Fast Performance on 2 GB RAM Phones',
    summary:
      'How native Kotlin, SwiftUI, and a shared Rust core keep feeds, Reels, and live audio responsive on entry-level hardware.',
    image: YUBO_ASSETS.avatarSquad,
    relatedBlogId: 'engineering-kruz-for-2gb-ram',
  },
];

export type CareerTeam =
  | 'All'
  | 'Mobile (Kotlin & Swift)'
  | 'Rust & Backend'
  | 'Product & Motion'
  | 'Trust & Safety';

export interface CareerOpening {
  id: string;
  title: string;
  team: Exclude<CareerTeam, 'All'>;
  location: string;
  type: string;
  summary: string;
}

export const CAREER_OPENINGS: CareerOpening[] = [
  {
    id: 'staff-android-compose',
    title: 'Staff Android Engineer',
    team: 'Mobile (Kotlin & Swift)',
    location: 'Lagos / Remote',
    type: 'Full-time',
    summary: 'Own Jetpack Compose architecture, low-memory media pipelines, and multi-account push routing on Android.',
  },
  {
    id: 'senior-ios-swiftui',
    title: 'Senior iOS Engineer',
    team: 'Mobile (Kotlin & Swift)',
    location: 'Lagos / Remote',
    type: 'Full-time',
    summary: 'Build SwiftUI surfaces, background Spaces playback, Dynamic Island activities, and iPad layouts.',
  },
  {
    id: 'rust-lean-core',
    title: 'Core Systems Engineer (Rust)',
    team: 'Rust & Backend',
    location: 'Remote',
    type: 'Full-time',
    summary: 'Develop and verify our shared Rust ranking and integer pricing engine across Android, iOS, and WebAssembly.',
  },
  {
    id: 'backend-payments',
    title: 'Senior Backend Engineer, Payments',
    team: 'Rust & Backend',
    location: 'Lagos / Hybrid',
    type: 'Full-time',
    summary: 'Maintain real-time messaging infrastructure, hash-chained transaction ledgers, and Paystack payout settlement.',
  },
  {
    id: 'motion-brand-designer',
    title: 'Senior Product Designer',
    team: 'Product & Motion',
    location: 'Lagos / Remote',
    type: 'Full-time',
    summary: 'Design clear, high-contrast mobile and desktop interfaces across feeds, Spaces, Squads, and creator monetization.',
  },
  {
    id: 'trust-safety-lead',
    title: 'Trust & Safety Operations Lead',
    team: 'Trust & Safety',
    location: 'Lagos / Remote',
    type: 'Full-time',
    summary: 'Run moderation operations, campus safety escalation, impersonation review, and user appeals.',
  },
];

export interface HelpCategory {
  id: string;
  title: string;
  description: string;
  articles: { title: string; answer: string }[];
}

export const HELP_CENTER_CATEGORIES: HelpCategory[] = [
  {
    id: 'getting-started',
    title: 'Accounts, Waitlist & Multi-Account',
    description: 'Username reservations, onboarding, and managing multiple accounts on one phone.',
    articles: [
      {
        title: 'How does username reservation on the waitlist work?',
        answer:
          'You can reserve one @username per email address and phone number on kruzsocial.xyz. Other people see the handle as reserved until you sign up in Kruz with the exact same email and phone number to claim it.',
      },
      {
        title: 'How do I switch between multiple accounts on one phone?',
        answer:
          'You can remain signed into up to 10 accounts under Settings → Accounts. Tapping an incoming notification automatically switches you to the matching account and opens the thread or post.',
      },
      {
        title: 'Which campuses and hubs are supported?',
        answer:
          'Kruz includes dedicated hubs for major Nigerian campuses and cities, and you can browse or create topic-based Squads from any location.',
      },
    ],
  },
  {
    id: 'spaces-reels',
    title: 'Squads, Reels, Spaces & VibeMatch',
    description: 'Live audio rooms, recorded replays, Mask Mode, and Squad tags.',
    articles: [
      {
        title: 'How do Kruz Spaces and Replays work?',
        answer:
          'Start a live audio room immediately or schedule one ahead of time. Hosts can invite co-hosts, manage speaker requests, and optionally publish a recorded replay when the room ends.',
      },
      {
        title: 'How does Mask Mode work in Squads?',
        answer:
          'In participating Squads, enable Mask Mode in the composer to post without displaying your handle to other members. Community Guidelines and moderation still apply.',
      },
    ],
  },
  {
    id: 'wallet-market',
    title: 'Kruz Wallet & Post Market',
    description: 'Naira deposits, creator tips, bank withdrawals, and wallet privacy.',
    articles: [
      {
        title: 'What is the difference between the Naira Wallet and Kruz Points?',
        answer:
          'Your Naira Cash Wallet handles real deposits, peer-to-peer transfers, creator tips, Squad subscriptions, and Paystack bank withdrawals with downloadable receipts. Kruz Points (KZ) are non-cash platform points.',
      },
      {
        title: 'How do I hide my balance or set a Wallet PIN?',
        answer:
          'Tap the visibility toggle in Wallet to mask balances on screen, and set a withdrawal PIN in Settings → Security.',
      },
    ],
  },
  {
    id: 'privacy-safety',
    title: 'Privacy, Messaging & Reporting',
    description: 'Message Requests, blocking, contact sync, and safety reports.',
    articles: [
      {
        title: 'How do I filter messages from people I do not follow?',
        answer:
          'Open Settings → Privacy → DM Privacy to route messages from non-followers into Message Requests before they appear in your primary inbox.',
      },
    ],
  },
];

export interface FaqItem {
  id: string;
  category: 'General' | 'Economy' | 'Safety' | 'Engineering';
  question: string;
  answer: string;
}

export const FAQ_ITEMS: FaqItem[] = [
  {
    id: 'what-is-kruz',
    category: 'General',
    question: 'What is Kruz?',
    answer:
      'Kruz is a social platform for Android, iOS, and the web combining posts, campus Squads, short video Reels, live audio Spaces, private messaging, and direct creator monetization.',
  },
  {
    id: 'is-kruz-free',
    category: 'General',
    question: 'Is Kruz free to use?',
    answer:
      'Yes. Creating an account, posting, joining Squads, watching Reels, hosting live Spaces, and messaging friends are free across Android, iOS, and app.kruzsocial.xyz.',
  },
  {
    id: 'post-market-faq',
    category: 'Economy',
    question: 'How do the Post Market and Kruz Wallet work?',
    answer:
      'The Kruz Wallet supports Naira deposits, creator tips, paid Squad subscriptions, and Paystack bank withdrawals with verifiable receipts. Non-cash Kruz Points (KZ) power community rewards and Post Market activity.',
  },
  {
    id: 'dm-privacy-faq',
    category: 'Safety',
    question: 'How do Message Requests and Mask Mode work?',
    answer:
      'Message Requests separate messages from accounts you do not follow until you accept them. Mask Mode lets you post anonymously inside participating Squads while remaining accountable under our Community Guidelines.',
  },
  {
    id: 'low-ram-faq',
    category: 'Engineering',
    question: 'Does Kruz run well on budget or older phones?',
    answer:
      'Yes. Kruz is built natively in Kotlin for Android and SwiftUI for iOS with strict memory budgets so scrolling, video, and live audio stay smooth on 2 GB RAM devices.',
  },
  {
    id: 'ten-accounts-faq',
    category: 'General',
    question: 'Can I manage multiple accounts on one device?',
    answer:
      'Yes. You can stay signed into up to 10 accounts on one device, and tapping a push notification switches directly to the account it belongs to.',
  },
  {
    id: 'medals-faq',
    category: 'Engineering',
    question: 'What are Kruz Achievement Medals?',
    answer:
      'Achievement Medals are profile badges earned through verified community, creator, and campus milestones across Android, iOS, and Web.',
  },
];

export type PageRenderKind =
  | 'document'
  | 'about-us'
  | 'newsroom'
  | 'careers'
  | 'contact-us'
  | 'support-hub';

export interface ResolvedPageMeta {
  pageId: string;
  kind: PageRenderKind;
  hubId: HubId | null;
}

export function resolvePageRouteMeta(pageId: string, preferredHub?: HubId): ResolvedPageMeta {
  if (pageId === 'about-us') return { pageId, kind: 'about-us', hubId: null };
  if (pageId === 'newsroom') return { pageId, kind: 'newsroom', hubId: null };
  if (pageId === 'careers') return { pageId, kind: 'careers', hubId: null };
  if (pageId === 'contact-us') return { pageId, kind: 'contact-us', hubId: null };
  if (pageId === 'help-center' || pageId === 'faq') {
    return { pageId, kind: 'support-hub', hubId: 'support' };
  }

  const doc = DOCUMENT_PAGES[pageId];
  if (doc) {
    if (doc.defaultHub === 'standalone') {
      return { pageId, kind: 'document', hubId: null };
    }
    if (
      preferredHub &&
      HUB_CONFIGS[preferredHub]?.tabs.some((tab) => tab.id === pageId)
    ) {
      return { pageId, kind: 'document', hubId: preferredHub };
    }
    return { pageId, kind: 'document', hubId: doc.defaultHub };
  }

  return { pageId: 'about-us', kind: 'about-us', hubId: null };
}

export function filterCareersByTeam(
  openings: CareerOpening[],
  team: CareerTeam
): CareerOpening[] {
  if (team === 'All') return openings;
  return openings.filter((role) => role.team === team);
}

export function filterFaqItems(items: FaqItem[], query: string): FaqItem[] {
  const q = query.trim().toLowerCase();
  if (!q) return items;
  return items.filter(
    (item) =>
      item.question.toLowerCase().includes(q) ||
      item.answer.toLowerCase().includes(q) ||
      item.category.toLowerCase().includes(q)
  );
}

export function filterHelpCategories(
  categories: HelpCategory[],
  query: string
): HelpCategory[] {
  const q = query.trim().toLowerCase();
  if (!q) return categories;
  return categories
    .map((cat) => ({
      ...cat,
      articles: cat.articles.filter(
        (a) =>
          a.title.toLowerCase().includes(q) ||
          a.answer.toLowerCase().includes(q) ||
          cat.title.toLowerCase().includes(q)
      ),
    }))
    .filter((cat) => cat.articles.length > 0);
}

export function validateContactForm(input: {
  name: string;
  email: string;
  message: string;
}): { valid: boolean; error?: string } {
  if (input.name.trim().length < 2) {
    return { valid: false, error: 'Please enter your name.' };
  }
  const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
  if (!emailRegex.test(input.email.trim())) {
    return { valid: false, error: 'Please enter a valid email address.' };
  }
  if (input.message.trim().length < 10) {
    return { valid: false, error: 'Please provide at least 10 characters of detail.' };
  }
  return { valid: true };
}

export function validateSafetyReportForm(input: {
  targetUsername: string;
  category: string;
  details: string;
}): { valid: boolean; error?: string } {
  if (input.targetUsername.trim().length < 2) {
    return { valid: false, error: 'Please provide the username, Squad, or Space name to report.' };
  }
  if (!input.category.trim()) {
    return { valid: false, error: 'Please select a report category.' };
  }
  if (input.details.trim().length < 10) {
    return { valid: false, error: 'Please describe what happened (at least 10 characters).' };
  }
  return { valid: true };
}

export function getAllSidebarTargetIds(): string[] {
  return SIDEBAR_NAV_GROUPS.flatMap((group) =>
    group.items
      .filter((item) => item.action === 'info' && item.targetId)
      .map((item) => item.targetId as string)
  );
}
