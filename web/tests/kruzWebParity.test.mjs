import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const webRoot = path.resolve(__dirname, '..');
const srcRoot = path.join(webRoot, 'src');

const requireFromWeb = createRequire(path.join(webRoot, 'package.json'));
const ts = requireFromWeb('typescript');

/**
 * Minimal in-memory TypeScript loader executing in the current Node realm
 * so web/src/*.ts modules can be tested directly with node --test.
 */
function createTsLoader(stubs = {}) {
  const cache = new Map();

  function resolveTsFile(fromDir, spec) {
    if (stubs[spec]) return `__stub__:${spec}`;
    if (!spec.startsWith('.')) return null;
    const base = path.resolve(fromDir, spec);
    const candidates = [
      base,
      `${base}.ts`,
      `${base}.tsx`,
      path.join(base, 'index.ts'),
      path.join(base, 'index.tsx'),
    ];
    for (const candidate of candidates) {
      if (fs.existsSync(candidate) && fs.statSync(candidate).isFile()) {
        return candidate;
      }
    }
    return null;
  }

  function loadModule(entryPath) {
    const absPath = path.isAbsolute(entryPath)
      ? entryPath
      : path.resolve(srcRoot, entryPath);

    if (cache.has(absPath)) {
      return cache.get(absPath).exports;
    }

    const mod = { exports: {} };
    cache.set(absPath, mod);

    const rawSource = fs.readFileSync(absPath, 'utf8').replace(/\bimport\.meta\b/g, '({ env: {} })');
    const transpiled = ts.transpileModule(rawSource, {
      fileName: absPath,
      compilerOptions: {
        module: ts.ModuleKind.CommonJS,
        target: ts.ScriptTarget.ES2022,
        esModuleInterop: true,
        allowSyntheticDefaultImports: true,
        jsx: ts.JsxEmit.ReactJSX,
      },
    });

    const dir = path.dirname(absPath);
    const localRequire = (spec) => {
      if (stubs[spec]) return stubs[spec];
      const resolved = resolveTsFile(dir, spec);
      if (resolved && resolved.startsWith('__stub__:')) {
        return stubs[spec];
      }
      if (resolved) {
        return loadModule(resolved);
      }
      return requireFromWeb(spec);
    };

    const fn = vm.runInThisContext(
      `(function (exports, require, module, __filename, __dirname) {\n${transpiled.outputText}\n})`,
      { filename: absPath },
    );

    fn(mod.exports, localRequire, mod, absPath, dir);
    return mod.exports;
  }

  return { loadModule };
}

const { loadModule } = createTsLoader({
  './supabase': {
    supabase: {
      rpc: async () => ({ data: null, error: null }),
      from: () => ({ select: () => ({ eq: () => ({}) }) }),
      auth: { getUser: async () => ({ data: { user: null } }) },
    },
    isSupabaseConfigured: () => false,
    SUPABASE_URL: 'https://example.invalid',
  },
  './kruzRtcEngine': {
    uploadKruzMedia: async () => '',
  },
  '../services/supabase': {
    supabase: { rpc: async () => ({ data: null, error: null }) },
    isSupabaseConfigured: () => false,
  },
  '@phosphor-icons/react': new Proxy({}, { get: () => () => null }),
  './Avatar': { Avatar: () => null },
  './Icons': { AffiliateBadge: () => null, VerifiedSeal: () => null },
});

const friendlyErrorMod = loadModule('utils/friendlyError.ts');
const typesMod = loadModule('types/index.ts');
const kruzApiMod = loadModule('services/kruzApi.ts');
const notificationsPageMod = loadModule('components/NotificationsPage.tsx');
const rustCoreMod = loadModule('engine/rustCore.ts');

const { friendlyError, sanitizeToastMessage } = friendlyErrorMod;
const { DEFAULT_NOTIFICATION_PREFS } = typesMod;
const {
  WALLET_NOTIFICATION_KINDS,
  allowsNotificationKind,
  resolveNotificationRoute,
  mapNotificationRows,
  resolveCallVisualKind,
  filterInvitableFriends,
  mapVibePeerPayload,
  parseJoinVibeQueueResult,
  MAX_WHO_TO_FOLLOW,
  buildWhoToFollowList,
} = kruzApiMod;
const { rankForYouV16 } = rustCoreMod;

test('friendlyError & sanitizeToastMessage scrub backend leaks and preserve user messages', () => {
  assert.equal(
    friendlyError(new Error('PGRST204: Could not find the function public.join_vibe_queue in schema cache')),
    'Something went wrong. Please try again.',
  );
  assert.equal(
    friendlyError({ message: 'permission denied for table calls' }),
    "You don't have permission to do that.",
  );
  assert.equal(
    friendlyError({ message: 'new row violates row-level security policy for table "calls"' }),
    'Something went wrong. Please try again.',
  );
  assert.equal(
    friendlyError({ message: 'Failed to fetch from railway.app' }),
    'Check your internet connection and try again.',
  );
  assert.equal(
    friendlyError({ message: 'rpc send_wallet_p2p failed: insufficient wallet balance' }),
    'Your wallet balance is too low for this.',
  );
  assert.equal(
    friendlyError({ message: 'Invalid PIN provided to Supabase RPC' }),
    'Incorrect wallet PIN. Please try again.',
  );
  assert.equal(
    friendlyError({ message: 'PostgREST error on Paystack charge initialization' }),
    'Something went wrong. Please try again.',
  );
  assert.equal(
    friendlyError({ message: 'Cannot withdraw more than your available balance' }),
    'Cannot withdraw more than your available balance',
  );
  assert.equal(
    sanitizeToastMessage('Paystack webhook 502 for uuid 123e4567-e89b-12d3-a456-426614174000'),
    'Something went wrong. Please try again.',
  );
  assert.equal(
    sanitizeToastMessage('Call started'),
    'Call started',
  );
  assert.equal(friendlyError(null, 'Custom fallback'), 'Custom fallback');
});

test('DEFAULT_NOTIFICATION_PREFS includes all 16 keys and allowsNotificationKind enforces every category', () => {
  const expectedKeys = [
    'push_enabled',
    'posts',
    'suggested_posts',
    'community_posts',
    'mentions_replies',
    'likes_reposts',
    'new_followers',
    'contact_joined',
    'profile_visits',
    'direct_messages',
    'vibe_calls',
    'live_spaces',
    'campus_highlights',
    'wallet_monetization',
    'account_alerts',
    'draft_reminders',
  ];
  assert.deepEqual(Object.keys(DEFAULT_NOTIFICATION_PREFS).sort(), expectedKeys.sort());
  for (const key of expectedKeys) {
    assert.equal(DEFAULT_NOTIFICATION_PREFS[key], true);
  }

  // Master kill-switch blocks all kinds
  assert.equal(
    allowsNotificationKind('tip', { ...DEFAULT_NOTIFICATION_PREFS, push_enabled: false }),
    false,
  );

  // All 6 wallet transaction kinds obey wallet_monetization
  for (const kind of ['tip', 'transfer', 'subscribe', 'market_trade', 'withdrawal', 'kz_reward']) {
    assert.equal(WALLET_NOTIFICATION_KINDS.has(kind), true);
    assert.equal(allowsNotificationKind(kind, DEFAULT_NOTIFICATION_PREFS), true);
    assert.equal(
      allowsNotificationKind(kind, { ...DEFAULT_NOTIFICATION_PREFS, wallet_monetization: false }),
      false,
    );
  }

  // Post / suggested / community notification keys
  assert.equal(allowsNotificationKind('post', { ...DEFAULT_NOTIFICATION_PREFS, posts: false }), false);
  assert.equal(
    allowsNotificationKind('suggested_post', { ...DEFAULT_NOTIFICATION_PREFS, suggested_posts: false }),
    false,
  );
  assert.equal(
    allowsNotificationKind('suggested', { ...DEFAULT_NOTIFICATION_PREFS, suggested_posts: false }),
    false,
  );
  assert.equal(
    allowsNotificationKind('community_post', { ...DEFAULT_NOTIFICATION_PREFS, community_posts: false }),
    false,
  );

  // Social / call / space / account keys
  assert.equal(allowsNotificationKind('mention', { ...DEFAULT_NOTIFICATION_PREFS, mentions_replies: false }), false);
  assert.equal(allowsNotificationKind('like', { ...DEFAULT_NOTIFICATION_PREFS, likes_reposts: false }), false);
  assert.equal(allowsNotificationKind('follow', { ...DEFAULT_NOTIFICATION_PREFS, new_followers: false }), false);
  assert.equal(allowsNotificationKind('contact_joined', { ...DEFAULT_NOTIFICATION_PREFS, contact_joined: false }), false);
  assert.equal(allowsNotificationKind('draft_reminder', { ...DEFAULT_NOTIFICATION_PREFS, draft_reminders: false }), false);
  assert.equal(allowsNotificationKind('scheduled_published', { ...DEFAULT_NOTIFICATION_PREFS, draft_reminders: false }), false);
  assert.equal(allowsNotificationKind('profile_visit', { ...DEFAULT_NOTIFICATION_PREFS, profile_visits: false }), false);
  assert.equal(allowsNotificationKind('message', { ...DEFAULT_NOTIFICATION_PREFS, direct_messages: false }), false);
  assert.equal(allowsNotificationKind('call', { ...DEFAULT_NOTIFICATION_PREFS, vibe_calls: false }), false);
  assert.equal(allowsNotificationKind('vibe', { ...DEFAULT_NOTIFICATION_PREFS, vibe_calls: false }), false);
  assert.equal(allowsNotificationKind('space', { ...DEFAULT_NOTIFICATION_PREFS, live_spaces: false }), false);
  assert.equal(allowsNotificationKind('campus', { ...DEFAULT_NOTIFICATION_PREFS, campus_highlights: false }), false);
  assert.equal(allowsNotificationKind('verification', { ...DEFAULT_NOTIFICATION_PREFS, account_alerts: false }), false);
  assert.equal(allowsNotificationKind('affiliate', { ...DEFAULT_NOTIFICATION_PREFS, account_alerts: false }), false);
});

test('mapNotificationRows handles transaction, post, unknown, and malformed rows safely', () => {
  const rows = [
    null,
    undefined,
    { id: 'n-unknown', kind: 'legacy_future_kind', body: 'fallback to system', created_at: new Date().toISOString() },
    {
      id: 'n-tip',
      kind: 'tip',
      title: 'Received a tip',
      body: '@ada sent you ₦2,500',
      actor_name: 'Ada',
      actor_handle: 'ada',
      created_at: new Date().toISOString(),
      metadata: { amount: 2500 },
    },
    {
      id: 'n-withdraw',
      kind: 'withdrawal',
      title: 'Withdrawal Completed',
      body: '₦5,000 sent to your bank',
      created_at: new Date().toISOString(),
    },
    {
      id: 'n-kz',
      kind: 'kz_reward',
      title: 'KruzCoin Reward',
      body: '+50 KZ earned',
      created_at: new Date().toISOString(),
    },
    {
      id: 'n-market',
      kind: 'market_trade',
      title: 'Market Vote',
      body: 'Backed YES on your market',
      target_post_id: 'post-42',
      created_at: new Date().toISOString(),
    },
    {
      id: 'n-comm',
      kind: 'community_post',
      body: 'New post in k/csc',
      target_tab: 'squads',
      created_at: new Date().toISOString(),
    },
    {
      id: 'n-sug',
      kind: 'suggested_post',
      body: 'Trending post on campus',
      created_at: new Date().toISOString(),
    },
  ];

  const mapped = mapNotificationRows(rows);
  assert.equal(mapped.length, 7);

  const byId = Object.fromEntries(mapped.map((item) => [item.id, item]));
  assert.equal(byId['n-unknown'].type, 'system');
  assert.equal(byId['n-unknown'].category, 'account');

  assert.equal(byId['n-tip'].category, 'wallet');
  assert.equal(byId['n-tip'].targetTab, 'wallet');
  assert.deepEqual(byId['n-tip'].metadata, { amount: 2500 });

  assert.equal(byId['n-withdraw'].type, 'withdrawal');
  assert.equal(byId['n-withdraw'].category, 'wallet');
  assert.equal(byId['n-withdraw'].targetTab, 'wallet');

  assert.equal(byId['n-kz'].type, 'kz_reward');
  assert.equal(byId['n-kz'].category, 'wallet');

  assert.equal(byId['n-market'].type, 'market_trade');
  assert.equal(byId['n-market'].category, 'wallet');
  assert.equal(byId['n-market'].targetPostId, 'post-42');

  assert.equal(byId['n-comm'].type, 'community_post');
  assert.equal(byId['n-comm'].category, 'campus');
  assert.equal(byId['n-comm'].targetTab, 'squads');

  assert.equal(byId['n-sug'].type, 'suggested_post');
  assert.equal(byId['n-sug'].category, 'campus');
  assert.equal(byId['n-sug'].targetTab, 'pulse');

  assert.deepEqual(mapNotificationRows(null), []);
});

test('resolveNotificationRoute routes transaction and verification notifications cleanly', () => {
  assert.deepEqual(resolveNotificationRoute({ type: 'withdrawal' }), {
    kind: 'wallet',
    walletSection: 'cash',
  });
  assert.deepEqual(resolveNotificationRoute({ type: 'tip' }), {
    kind: 'wallet',
    walletSection: 'cash',
  });
  assert.deepEqual(resolveNotificationRoute({ type: 'kz_reward' }), {
    kind: 'wallet',
    walletSection: 'kz',
  });
  assert.deepEqual(resolveNotificationRoute({ type: 'market_trade', targetPostId: 'p-1' }), {
    kind: 'pulse',
    postId: 'p-1',
  });
  assert.deepEqual(resolveNotificationRoute({ type: 'market_trade' }), {
    kind: 'wallet',
    walletSection: 'kz',
  });
  assert.deepEqual(
    resolveNotificationRoute({ type: 'subscribe', metadata: { tx_type: 'org_verification' } }),
    { kind: 'verified' },
  );
  assert.deepEqual(resolveNotificationRoute({ type: 'like', targetPostId: 'p-9', targetTab: 'pulse' }), {
    kind: 'other',
  });
});

test('resolveCallVisualKind and filterInvitableFriends support DM, Group, Multi-user, and participants: null', () => {
  assert.equal(resolveCallVisualKind({ mode: 'direct', participants: [{}, {}] }), 'direct');
  assert.equal(resolveCallVisualKind({ mode: 'direct', participants: null }), 'direct');
  assert.equal(resolveCallVisualKind({ group_name: 'CSC 400 Study', mode: 'group', participants: null }), 'group');
  assert.equal(resolveCallVisualKind({ conversation_id: 'conv-1', mode: 'group', participants: undefined }), 'group');
  assert.equal(resolveCallVisualKind({ mode: 'multi', participants: [{}, {}] }), 'multi');
  assert.equal(resolveCallVisualKind({ mode: 'multi', participants: null }), 'multi');
  assert.equal(resolveCallVisualKind({ mode: 'video', participants: [{}, {}, {}] }), 'multi');

  const friends = [
    { id: 'u1', name: 'Ada' },
    { id: 'u2', name: 'Tunde' },
    { id: 'u3', name: 'Chidi' },
    { id: 'u4', name: 'Zainab' },
  ];
  const participants = [
    { user_id: 'u1', status: 'joined' },
    { user_id: 'u2', status: 'ringing' },
    { user_id: 'u3', status: 'left' },
    { user_id: 'u4', status: 'declined' },
  ];
  const invitable = filterInvitableFriends(friends, participants);
  assert.deepEqual(
    invitable.map((f) => f.id),
    ['u3', 'u4'],
  );
  assert.deepEqual(
    filterInvitableFriends(friends, null).map((f) => f.id),
    ['u1', 'u2', 'u3', 'u4'],
  );
  assert.deepEqual(filterInvitableFriends(null, null), []);
});

test('mapVibePeerPayload and parseJoinVibeQueueResult handle matched, queued, and invalid payloads', () => {
  assert.equal(mapVibePeerPayload(null), null);
  assert.equal(mapVibePeerPayload({}), null);

  const mappedPeer = mapVibePeerPayload({
    id: 'user-99',
    handle: '@nina_dev',
    display_name: 'Nina Okafor',
    campus: 'UNILAG',
    department: 'Computer Science',
    academic_level: '400L',
    account_tier: 'org_verified',
    affiliated_org: 'Kruz',
    affiliated_org_avatar_url: 'null',
    interests: ['AI', 'Afrobeats'],
    topic: 'Late Night Study',
  });
  assert.ok(mappedPeer);
  assert.equal(mappedPeer.id, 'user-99');
  assert.equal(mappedPeer.handle, 'nina_dev');
  assert.equal(mappedPeer.initials, 'NO');
  assert.equal(mappedPeer.affiliatedOrg, 'Kruz');
  assert.equal(mappedPeer.affiliatedOrgAvatarUrl, undefined);
  assert.deepEqual(mappedPeer.interests, ['AI', 'Afrobeats']);
  assert.equal(mappedPeer.vibeTag, 'Late Night Study');

  const queued = parseJoinVibeQueueResult({ queued: true, matched: false });
  assert.equal(queued.matched, false);
  assert.equal(queued.queued, true);
  assert.equal(queued.peer, null);

  const matched = parseJoinVibeQueueResult({
    matched: true,
    session_id: '11111111-2222-3333-4444-555555555555',
    peer: {
      id: 'user-99',
      handle: 'nina_dev',
      display_name: 'Nina',
    },
  });
  assert.equal(matched.matched, true);
  assert.equal(matched.queued, false);
  assert.equal(matched.sessionId, '11111111-2222-3333-4444-555555555555');
  assert.equal(matched.roomKey, 'vibe:11111111222233334444555555555555');
  assert.equal(matched.peer?.id, 'user-99');

  // Guard against malformed matched=true without peer
  const corruptMatch = parseJoinVibeQueueResult({ matched: true, session_id: 'abc', peer: null });
  assert.equal(corruptMatch.matched, false);
});

test('groupNotifications stacks post, comment_like, follow, and leaves replies individual', () => {
  const { groupNotifications } = notificationsPageMod;
  const base = {
    actorInitials: 'KR',
    actorColor: '#FF4F04',
    timeAgo: '2m',
    read: false,
    category: 'campus',
    targetTab: 'pulse',
    title: 'New post',
    body: 'Update',
  };
  const items = [
    { ...base, id: 'p1', type: 'post', actorName: 'MoonPay', actorHandle: 'moonpay', targetPostId: 'pa' },
    { ...base, id: 'p2', type: 'post', actorName: 'Ada', actorHandle: 'ada', targetPostId: 'pb' },
    { ...base, id: 'p3', type: 'post', actorName: 'Tobi', actorHandle: 'tobi', targetPostId: 'pc' },
    { ...base, id: 'l1', type: 'comment_like', category: 'like', actorName: 'Odds', actorHandle: 'odds', targetPostId: 'prep', body: 'Reply body' },
    { ...base, id: 'l2', type: 'comment_like', category: 'like', actorName: 'Sam', actorHandle: 'sam', targetPostId: 'prep', body: 'Reply body' },
    { ...base, id: 'r1', type: 'reply', category: 'reply', actorName: 'Chidi', actorHandle: 'chidi', targetPostId: 'pa' },
    { ...base, id: 'r2', type: 'reply', category: 'reply', actorName: 'Zainab', actorHandle: 'zainab', targetPostId: 'pa' },
    { ...base, id: 'f1', type: 'follow', category: 'follow', actorName: 'Bola', actorHandle: 'bola' },
    { ...base, id: 'f1b', type: 'follow', category: 'follow', actorName: 'Bola', actorHandle: 'bola' },
    { ...base, id: 'f2', type: 'follow', category: 'follow', actorName: 'Kola', actorHandle: 'kola' },
  ];
  const groups = groupNotifications(items);
  assert.equal(groups.length, 5);
  assert.equal(groups[0].headline, 'New post notifications for MoonPay and 2 others');
  assert.equal(groups[0].uniqueActors.length, 3);
  assert.equal(groups[1].headline, 'Odds and Sam liked your reply');
  assert.equal(groups[1].isSingleTarget, true);
  assert.equal(groups[2].items.length, 1);
  assert.equal(groups[3].items.length, 1);
  assert.equal(groups[4].headline, 'Bola and Kola followed you');
  assert.equal(groups[4].items.length, 2);
});

test('resolveEffectiveAccountStatus & kruzCache provide <10ms hits and accurate moderation states', () => {
  const kruzCacheMod = loadModule('services/kruzCache.ts');
  const {
    resolveEffectiveAccountStatus,
    setCachedProfile,
    getCachedProfile,
    clearUserCache,
  } = kruzCacheMod;

  assert.equal(resolveEffectiveAccountStatus({ account_status: 'active' }), 'active');
  assert.equal(resolveEffectiveAccountStatus({ is_banned: true, account_status: 'active' }), 'suspended');
  assert.equal(resolveEffectiveAccountStatus({ account_status: 'suspended' }), 'suspended');
  const futureIso = new Date(Date.now() + 86_400_000).toISOString();
  const pastIso = new Date(Date.now() - 86_400_000).toISOString();
  assert.equal(resolveEffectiveAccountStatus({ account_status: 'restricted', restricted_until: futureIso }), 'restricted');
  assert.equal(resolveEffectiveAccountStatus({ account_status: 'restricted', restricted_until: null }), 'restricted');
  assert.equal(resolveEffectiveAccountStatus({ account_status: 'restricted', restricted_until: pastIso }), 'active');

  clearUserCache();
  assert.equal(getCachedProfile('fast_user'), null);
  setCachedProfile({
    id: 'u-1',
    name: 'Fast User',
    handle: 'fast_user',
    campus: 'UNILAG',
    department: '',
    level: '',
    initials: 'FU',
    accentColor: '#2E323B',
    avatarShape: 'circle',
    verified: false,
    kycVerified: false,
    bio: '',
    followers: 0,
    following: 0,
  });
  const t0 = performance.now();
  const hit = getCachedProfile('@Fast_User');
  const dtMs = performance.now() - t0;
  assert.equal(hit?.name, 'Fast User');
  assert.ok(dtMs < 10, `expected <10ms cache hit, got ${dtMs.toFixed(3)}ms`);
  clearUserCache();
  assert.equal(getCachedProfile('fast_user'), null);
});

test('assemblePulseThreads & updatePulseOrThreadChild group linked posts and isolate from comments', () => {
  const {
    assemblePulseThreads,
    updatePulseOrThreadChild,
    findPulseOrThreadChild,
    removePulseOrThreadChild,
  } = kruzApiMod;
  const author = {
    id: 'u-fortune',
    name: 'Fortune',
    handle: 'fortune',
    campus: 'FUTA',
    department: '',
    level: '',
    initials: 'FT',
    accentColor: '#FF4F04',
    avatarShape: 'circle',
    verified: true,
    kycVerified: true,
    bio: '',
    followers: 0,
    following: 0,
  };
  const base = { author, timeAgo: '2m', category: 'for-you', tags: [], views: 10, likes: 1, reposts: 0, replies: [] };
  const root = { ...base, id: 'r1', body: 'Part 1', threadPosition: 0 };
  const c1 = { ...base, id: 'c1', body: 'Part 2', parentPostId: 'r1', threadRootId: 'r1', threadPosition: 1 };
  const c2 = { ...base, id: 'c2', body: 'Part 3', parentPostId: 'c1', threadRootId: 'r1', threadPosition: 2 };
  const other = {
    ...base,
    id: 'o1',
    author: { ...author, id: 'u-ada', handle: 'ada', name: 'Ada' },
    body: 'Hijack attempt',
    parentPostId: 'r1',
    threadRootId: 'r1',
    threadPosition: 3,
  };
  const assembled = assemblePulseThreads([c2, other, c1, root]);
  assert.equal(assembled.length, 2);
  const groupedRoot = assembled.find((p) => p.id === 'r1');
  assert.deepEqual(groupedRoot.threadChildren.map((c) => c.id), ['c1', 'c2']);
  assert.equal(findPulseOrThreadChild(assembled, 'c2')?.body, 'Part 3');

  const liked = updatePulseOrThreadChild(assembled, 'c1', (p) => ({ ...p, liked: true, likes: p.likes + 1 }));
  assert.equal(findPulseOrThreadChild(liked, 'c1')?.liked, true);
  assert.equal(findPulseOrThreadChild(liked, 'c1')?.likes, 2);
  assert.equal(findPulseOrThreadChild(liked, 'r1')?.likes, 1);

  const removed = removePulseOrThreadChild(liked, 'c2');
  assert.deepEqual(removed.find((p) => p.id === 'r1').threadChildren.map((c) => c.id), ['c1']);
});

test('v65 space friendly error scrub and reposted/quoted comment deep-link contract', () => {
  assert.equal(
    friendlyError('record "new" has no field "sender_id"', 'Could not start Space. Please try again.'),
    'Could not start Space. Please try again.',
  );
  assert.equal(
    friendlyError('column "foo" does not exist', 'Fallback'),
    'Fallback',
  );
  assert.equal(
    friendlyError('Your account is suspended and cannot perform this action', 'Fallback'),
    'Your account is suspended and cannot perform this action',
  );
  const kruzApiSrc = fs.readFileSync(path.join(webRoot, 'src/services/kruzApi.ts'), 'utf8');
  assert.ok(kruzApiSrc.includes('post:posts!post_comments_post_id_fkey(id,kind,community_slug)'));
  assert.ok(kruzApiSrc.includes('list_profile_reposted_comments'));
  assert.ok(kruzApiSrc.includes('list_feed_reposted_comments'));
  assert.ok(kruzApiSrc.includes('fetchSinglePostByIdWithComments'));
  const cardSrc = fs.readFileSync(path.join(webRoot, 'src/components/PulsePostCard.tsx'), 'utf8');
  assert.ok(cardSrc.includes('onOpenQuotedPost'));
  assert.ok(cardSrc.includes('RepostedCommentCard'));
  assert.ok(!cardSrc.includes('allPosts.some((x) => x.id === targetId)'));
});

test('v70 3D achievement coin, Kruz logo backplate, zero-shift hero, and pointer-cancel snap', () => {
  const medalSrc = fs.readFileSync(path.join(webRoot, 'src/components/AchievementMedal.tsx'), 'utf8');
  const pageSrc = fs.readFileSync(path.join(webRoot, 'src/components/AchievementsPage.tsx'), 'utf8');

  // Official color-matched KruzLogoMark on reverse plate, strict inner-ring safe bounds, & zero dashed rings
  assert.match(medalSrc, /<KruzLogoMark\b[^>]*color=\{logoColor\}/);
  assert.match(medalSrc, /width:\s*size\s*\*\s*0\.52/);
  assert.match(medalSrc, /height:\s*size\s*\*\s*0\.53/);
  assert.doesNotMatch(medalSrc, /strokeDasharray/);
  assert.doesNotMatch(medalSrc, /name\.slice\(0,\s*15\)/);

  // 3D extruded coin edge stack, grounded shadow, pointer cancel snap, and zero hairline dividers
  assert.match(pageSrc, /EDGE_SLICES_Z/);
  assert.match(pageSrc, /onPointerCancel=/);
  assert.match(pageSrc, /canonicalRotRef/);
  assert.doesNotMatch(pageSrc, /borderBottom:\s*'1px solid var\(--border-hairline\)'/);
  assert.match(pageSrc, /height:\s*196/);
  assert.match(pageSrc, /height:\s*104/);
  assert.match(pageSrc, /height:\s*76/);
});

test('v71 wallet hide balance toggle persists preference and masks values', () => {
  const walletSrc = fs.readFileSync(path.join(webRoot, 'src/components/WalletPage.tsx'), 'utf8');
  assert.ok(walletSrc.includes('kruz_wallet_hide_balance'));
  assert.ok(walletSrc.includes('EyeSlash'));
  assert.ok(walletSrc.includes('maskBalance'));
  assert.ok(walletSrc.includes('Hide balance'));
  assert.ok(walletSrc.includes('Show balance'));
  const drawerSrc = fs.readFileSync(path.join(webRoot, 'src/components/SideDrawer.tsx'), 'utf8');
  assert.ok(!drawerSrc.includes('₦{(availableNgnKobo'));
});

test('M3 Who to Follow 10-user rule with @fortune pinned #1, draft_reminder routing, and dwell 1.5s continuity', () => {
  assert.equal(MAX_WHO_TO_FOLLOW, 10);

  const candidates = Array.from({ length: 14 }, (_, idx) => ({
    id: idx === 7 ? 'b388ea86-562a-4059-93e1-a396942860a1' : `u-${idx}`,
    name: idx === 7 ? 'Fortune' : `Creator ${idx}`,
    handle: idx === 7 ? 'fortune' : `creator_${idx}`,
    campus: 'UNILAG',
    department: '',
    level: '',
    initials: 'KR',
    accentColor: '#FF5A36',
    verified: false,
    bio: '',
    followers: 10 + idx,
    following: 5,
    isFeatured: idx === 7,
  }));

  const capped = buildWhoToFollowList(candidates, 'me_user', MAX_WHO_TO_FOLLOW);
  assert.equal(capped.length, 10);
  assert.equal(capped[0].id, 'b388ea86-562a-4059-93e1-a396942860a1');
  assert.equal(capped[0].handle, 'fortune');

  const small = buildWhoToFollowList(candidates.slice(5, 11), 'me_user', MAX_WHO_TO_FOLLOW);
  assert.equal(small.length, 6);
  assert.equal(small[0].handle, 'fortune');

  // Draft reminder & scheduled published notification routing + mapping
  const mappedDraftRows = mapNotificationRows([
    {
      id: 'n-draft-1',
      kind: 'draft_reminder',
      title: 'Draft reminder',
      body: 'Ready to post your draft?',
      created_at: new Date().toISOString(),
      metadata: { draft_id: 'draft-abc' },
    },
    {
      id: 'n-sched-1',
      kind: 'scheduled_published',
      title: 'Scheduled post live',
      body: 'Your scheduled post was published.',
      target_tab: 'pulse',
      target_post_id: 'post-sched-1',
      created_at: new Date().toISOString(),
    },
  ]);
  assert.equal(mappedDraftRows.length, 2);
  assert.deepEqual(resolveNotificationRoute(mappedDraftRows[0]), {
    kind: 'compose_draft',
    draftId: 'draft-abc',
  });
  assert.deepEqual(resolveNotificationRoute(mappedDraftRows[1]), {
    kind: 'pulse',
    postId: 'post-sched-1',
  });

  // Rust core fallback dwell_secs == 1.5 boundary continuity
  const basePost = {
    likes: 10,
    replies: 2,
    reposts: 2,
    quotes: 1,
    bookmarks: 1,
    views: 100,
    ageHours: 1,
    authorVerified: false,
    followingAuthor: false,
    sameCampus: true,
    hasMedia: false,
    hasVideo: false,
    threadRepliesCount: 0,
    topicAffinity: 0.5,
    authorAffinity: 0.5,
    negativeSignal: 0,
    kzVolume: 0,
    skips: 1,
  };
  const s14 = rankForYouV16({ ...basePost, dwellSecs: 1.4 });
  const s15 = rankForYouV16({ ...basePost, dwellSecs: 1.5 });
  const s16 = rankForYouV16({ ...basePost, dwellSecs: 1.6 });
  assert.ok(s16 >= s15 && s15 > s14, `Expected monotonic dwell transition around 1.5s: ${s14}, ${s15}, ${s16}`);
});
