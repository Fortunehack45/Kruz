import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT = path.resolve(__dirname, '..');
const PREVIEWS_DIR = path.join(ROOT, 'android', 'app', 'build', 'outputs', 'android_previews');
const HOST = '127.0.0.1';
const PORT = 5174;
const VITE_ORIGIN = 'http://127.0.0.1:5173';

const sseClients = new Set();

function broadcast(event, payload) {
  const data = `event: ${event}\ndata: ${JSON.stringify(payload)}\n\n`;
  for (const res of sseClients) {
    try {
      res.write(data);
    } catch {
      sseClients.delete(res);
    }
  }
}

let watchTimer = null;
function startPreviewWatcher() {
  try {
    fs.mkdirSync(PREVIEWS_DIR, { recursive: true });
    fs.watch(PREVIEWS_DIR, (_eventType, filename) => {
      if (!filename || !filename.endsWith('.png')) return;
      if (watchTimer) clearTimeout(watchTimer);
      watchTimer = setTimeout(() => {
        broadcast('preview-update', { file: filename, ts: Date.now() });
      }, 250);
    });
  } catch (err) {
    console.warn('[preview-studio] watcher warning:', err?.message ?? err);
  }
}

const SCREENS = [
  { id: 'welcome', label: 'Welcome', webQuery: '?view=welcome', apkFile: 'android_62_welcome.png' },
  { id: 'login', label: 'Log in', webQuery: '?view=login', apkFile: 'android_63_login.png' },
  { id: 'signup_account', label: 'Sign up 1: Account & Age', webQuery: '?view=signup', apkFile: 'android_64_signup_account.png' },
  { id: 'signup_password', label: 'Sign up 2: Password', webQuery: '?view=signup-password', apkFile: 'android_65_signup_password.png' },
  { id: 'signup_username', label: 'Sign up 3: @Username', webQuery: '?view=signup-username', apkFile: 'android_66_signup_username.png' },
  { id: 'signup_hub', label: 'Sign up 4: Home Hub', webQuery: '?view=signup-hub', apkFile: 'android_67_signup_hub.png' },
  { id: 'signup_interests', label: 'Sign up 5: Interests', webQuery: '?view=signup-interests', apkFile: 'android_68_signup_interests.png' },
  { id: 'signup_starter', label: 'Sign up 6: Starter Pack', webQuery: '?view=signup-starter', apkFile: 'android_69_signup_starter.png' },
  { id: 'pulse_ptr', label: 'Pulse PTR (Dark)', webQuery: '?tab=pulse', apkFile: 'android_70_pulse_ptr.png' },
  { id: 'pulse_ptr_dim', label: 'Pulse PTR (Dim)', webQuery: '?tab=pulse', apkFile: 'android_70_pulse_ptr_dim.png' },
  { id: 'pulse_ptr_light', label: 'Pulse PTR (Light)', webQuery: '?tab=pulse', apkFile: 'android_70_pulse_ptr_light.png' },
  { id: 'empty_pulse_launch', label: 'Empty Launch (Zero-Mock)', webQuery: '?tab=pulse', apkFile: 'android_76_empty_pulse_launch.png' },
  { id: 'empty_pulse_swipe_locked', label: 'Empty Swipe-Up Locked', webQuery: '?tab=pulse', apkFile: 'android_77_empty_pulse_swipe_locked.png' },
  { id: 'empty_profile_zero', label: 'Empty Profile (Zero Stats)', webQuery: '?view=profile', apkFile: 'android_78_empty_profile_zero_stats.png' },
  { id: 'empty_creator_studio', label: 'Empty Creator Studio', webQuery: '?view=creator-studio', apkFile: 'android_79_empty_creator_studio.png' },
  { id: 'compose_real_gallery', label: 'Compose Real Gallery', webQuery: '?compose=post', apkFile: 'android_80_compose_real_gallery.png' },
  { id: 'story_composer_clean', label: 'Story Composer Clean', webQuery: '?tab=pulse', apkFile: 'android_81_story_composer_clean.png' },
  { id: 'create_community', label: 'Create Community', webQuery: '?tab=squads', apkFile: 'android_82_create_community.png' },
  { id: 'create_group', label: 'Create Group Chat', webQuery: '?tab=chat', apkFile: 'android_83_create_group.png' },
  { id: 'join_group', label: 'Join Group Sheet', webQuery: '?tab=chat', apkFile: 'android_84_join_group.png' },
  { id: 'image_cropper', label: 'X-Style Image Crop', webQuery: '?view=edit-profile', apkFile: 'android_85_image_cropper.png' },
  { id: 'squads_empty', label: 'Squads Empty Clean', webQuery: '?tab=squads', apkFile: 'android_86_squads_empty_clean.png' },
  { id: 'pulse', label: 'Home (Pulse)', webQuery: '?tab=pulse', apkFile: 'android_01_pulse.png' },
  { id: 'x_thread', label: 'X Thread', webQuery: '?thread=pulse', apkFile: 'android_02_x_thread.png' },
  { id: 'squads', label: 'Squads', webQuery: '?tab=squads', apkFile: 'android_03_squads.png' },
  { id: 'reddit_thread', label: 'Reddit Thread', webQuery: '?thread=squad', apkFile: 'android_04_reddit_thread.png' },
  { id: 'vibe', label: 'VibeMatch', webQuery: '?tab=vibe', apkFile: 'android_05_vibe.png' },
  { id: 'reels', label: 'Reels', webQuery: '?tab=reels', apkFile: 'android_06_reels.png' },
  { id: 'tiktok_comments', label: 'TikTok Comments', webQuery: '?thread=reel-comments', apkFile: 'android_07_tiktok_comments.png' },
  { id: 'chat', label: 'Messages', webQuery: '?tab=chat', apkFile: 'android_08_chat.png' },
  { id: 'profile', label: 'Profile', webQuery: '?view=profile', apkFile: 'android_09_profile.png' },
  { id: 'drawer', label: 'Side Drawer', webQuery: '?view=drawer', apkFile: 'android_10_drawer.png' },
  { id: 'compose_post', label: 'Compose Post', webQuery: '?compose=post', apkFile: 'android_11_compose_post.png' },
  { id: 'compose_reel', label: 'Compose Reel', webQuery: '?compose=reel', apkFile: 'android_12_compose_reel.png' },
  { id: 'settings', label: 'Settings & Privacy', webQuery: '?sheet=settings', apkFile: 'android_13_settings.png' },
  { id: 'edit_profile', label: 'Edit Profile', webQuery: '?view=edit-profile', apkFile: 'android_14_edit_profile.png' },
  { id: 'notifications', label: 'Notifications', webQuery: '?view=notifications', apkFile: 'android_15_notifications.png' },
  { id: 'space', label: 'Live Space', webQuery: '?view=space', apkFile: 'android_16_space.png' },
  { id: 'chat_room', label: 'Chat Room', webQuery: '?view=chat-room', apkFile: 'android_17_chat_room.png' },
  { id: 'chat_dm_info', label: 'Chat Info (X)', webQuery: '?view=chat-room', apkFile: 'android_71_chat_dm_info.png' },
  { id: 'chat_msg_actions', label: 'Chat Actions', webQuery: '?view=chat-room', apkFile: 'android_73_chat_message_actions.png' },
  { id: 'campus_picker', label: 'Campus Picker (264)', webQuery: '?tab=pulse', apkFile: 'android_72_campus_picker.png' },
  { id: 'media_lightbox', label: 'Media Lightbox', webQuery: '?tab=pulse', apkFile: 'android_74_media_lightbox.png' },
  { id: 'in_app_browser', label: 'In-App Browser', webQuery: '?tab=pulse', apkFile: 'android_75_in_app_browser.png' },
  { id: 'premium', label: 'Premium', webQuery: '?view=premium', apkFile: 'android_18_premium.png' },
  { id: 'premium_org', label: 'Verified Orgs', webQuery: '?view=premium-org', apkFile: 'android_19_premium_org.png' },
  { id: 'creator_studio', label: 'Creator Studio', webQuery: '?view=creator-studio', apkFile: 'android_20_creator_studio.png' },
  { id: 'post_market', label: 'Post Market', webQuery: '?view=post-market', apkFile: 'android_21_post_market.png' },
  { id: 'wallet', label: 'KZ Wallet', webQuery: '?view=wallet', apkFile: 'android_22_wallet.png' },
  { id: 'analytics', label: 'Analytics', webQuery: '?view=analytics', apkFile: 'android_23_analytics.png' },
  { id: 'post_market_sheet', label: 'Post Market Sheet', webQuery: '?view=post-market-sheet', apkFile: 'android_24_post_market_sheet.png' },
  { id: 'compose_quote', label: 'Quote Post Edit', webQuery: '?view=compose-quote', apkFile: 'android_25_compose_quote.png' },
  { id: 'bookmarks', label: 'Bookmarks', webQuery: '?view=bookmarks', apkFile: 'android_26_bookmarks.png' },
  { id: 'chat_light', label: 'Chat (Light)', webQuery: '?tab=chat', apkFile: 'android_27_chat_light.png' },
  { id: 'post_market_light', label: 'Market (Light)', webQuery: '?view=post-market-sheet', apkFile: 'android_28_post_market_light.png' },
  { id: 'verified_sheet', label: 'Verified Badge', webQuery: '?view=profile', apkFile: 'android_29_verified_sheet.png' },
  { id: 'search', label: 'Search', webQuery: '?view=search', apkFile: 'android_60_search_explore.png' },
  { id: 'story_viewer', label: 'Story Viewer', webQuery: '?view=story-viewer', apkFile: 'android_56_story_viewer.png' },
];

const HTML = `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>Kruz — Android Studio Preview</title>
  <style>
    :root {
      --ide-bg: #141517;
      --ide-bar: #1e1f22;
      --ide-surface: #26282e;
      --ide-border: #2b2d30;
      --ide-border-hi: #3f434a;
      --ide-ink: #ebecf0;
      --ide-muted: #9da0a8;
      --ide-blue: #3574f0;
      --ide-green: #57965c;
      --ide-cyan: #ff5a36;
    }
    * { box-sizing: border-box; }
    html, body {
      margin: 0;
      padding: 0;
      height: 100%;
      background: var(--ide-bg);
      color: var(--ide-ink);
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Inter, Roboto, sans-serif;
      font-size: 12.5px;
      overflow: hidden;
    }
    button, select {
      font: inherit;
      color: inherit;
      background: none;
      border: none;
      cursor: pointer;
    }
    .ide-shell {
      display: flex;
      flex-direction: column;
      height: 100vh;
      width: 100vw;
    }
    .toolbar {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 10px;
      min-height: 46px;
      padding: 6px 14px;
      background: var(--ide-bar);
      border-bottom: 1px solid var(--ide-border);
      flex-wrap: wrap;
    }
    .tb-group {
      display: flex;
      align-items: center;
      gap: 8px;
    }
    .brand-chip {
      display: inline-flex;
      align-items: center;
      gap: 7px;
      font-weight: 700;
      font-size: 13px;
      padding-right: 10px;
      border-right: 1px solid var(--ide-border);
    }
    .brand-dot {
      width: 10px;
      height: 10px;
      border-radius: 3px;
      background: var(--ide-cyan);
    }
    .seg {
      display: inline-flex;
      background: var(--ide-bg);
      border: 1px solid var(--ide-border);
      border-radius: 6px;
      padding: 2px;
      gap: 2px;
    }
    .seg button {
      padding: 4px 10px;
      border-radius: 4px;
      color: var(--ide-muted);
      font-weight: 600;
      font-size: 12px;
      white-space: nowrap;
      transition: background 0.12s, color 0.12s;
    }
    .seg button:hover { color: var(--ide-ink); }
    .seg button.active {
      background: var(--ide-blue);
      color: #fff;
    }
    .tb-select {
      background: var(--ide-surface);
      border: 1px solid var(--ide-border-hi);
      border-radius: 5px;
      padding: 4px 8px;
      font-size: 12px;
      color: var(--ide-ink);
    }
    .tb-btn {
      background: var(--ide-surface);
      border: 1px solid var(--ide-border-hi);
      border-radius: 5px;
      padding: 4px 9px;
      font-size: 12px;
      color: var(--ide-ink);
      display: inline-flex;
      align-items: center;
      gap: 5px;
    }
    .tb-btn:hover { background: #31343b; }
    .status-pill {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      padding: 3px 9px;
      border-radius: 999px;
      background: rgba(87, 150, 92, 0.16);
      border: 1px solid rgba(87, 150, 92, 0.45);
      color: #8fd194;
      font-size: 11.5px;
      font-weight: 600;
      white-space: nowrap;
    }
    .status-dot {
      width: 6px;
      height: 6px;
      border-radius: 50%;
      background: #6cc973;
    }
    .status-pill.flash {
      background: rgba(29, 155, 240, 0.25);
      border-color: var(--ide-cyan);
      color: #8fd4ff;
    }
    .screen-strip {
      display: flex;
      align-items: center;
      gap: 4px;
      padding: 6px 14px;
      background: #191a1d;
      border-bottom: 1px solid var(--ide-border);
      overflow-x: auto;
      scrollbar-width: thin;
      flex-shrink: 0;
    }
    .screen-pill {
      padding: 4px 10px;
      border-radius: 5px;
      font-size: 11.5px;
      font-weight: 500;
      color: var(--ide-muted);
      white-space: nowrap;
      border: 1px solid transparent;
    }
    .screen-pill:hover {
      background: var(--ide-surface);
      color: var(--ide-ink);
    }
    .screen-pill.active {
      background: rgba(53, 116, 240, 0.18);
      border-color: rgba(53, 116, 240, 0.55);
      color: #a8c7ff;
      font-weight: 600;
    }
    .canvas {
      flex: 1;
      overflow: auto;
      display: flex;
      align-items: flex-start;
      justify-content: center;
      gap: 28px;
      padding: 20px 20px 28px;
      background-color: var(--ide-bg);
      background-image: radial-gradient(rgba(255,255,255,0.065) 1px, transparent 1px);
      background-size: 18px 18px;
    }
    .pane {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 10px;
      flex-shrink: 0;
    }
    .pane.hidden { display: none; }
    .pane-label {
      display: inline-flex;
      align-items: center;
      gap: 8px;
      font-size: 12px;
      font-weight: 600;
      color: var(--ide-muted);
    }
    .pane-tag {
      font-size: 10.5px;
      padding: 2px 7px;
      border-radius: 4px;
      background: var(--ide-surface);
      border: 1px solid var(--ide-border-hi);
      color: var(--ide-ink);
    }
    .pane-tag.live { border-color: rgba(87,150,92,0.5); color: #8fd194; }
    .pane-tag.apk { border-color: rgba(29,155,240,0.5); color: #7ecbff; }

    /* Realistic Pixel 9 Pro titanium bezel */
    .phone-frame {
      position: relative;
      padding: 11px;
      border-radius: 46px;
      background: linear-gradient(145deg, #43474f 0%, #24262b 42%, #3a3e46 100%);
      box-shadow:
        0 26px 70px rgba(0, 0, 0, 0.72),
        inset 0 0 0 1.5px rgba(255, 255, 255, 0.14),
        inset 0 0 0 3px #101113;
    }
    .phone-frame::before {
      content: '';
      position: absolute;
      right: -3px;
      top: 138px;
      width: 3px;
      height: 52px;
      background: #4e535c;
      border-radius: 0 3px 3px 0;
    }
    .phone-frame::after {
      content: '';
      position: absolute;
      right: -3px;
      top: 208px;
      width: 3px;
      height: 92px;
      background: #4e535c;
      border-radius: 0 3px 3px 0;
    }
    .phone-screen-wrap {
      position: relative;
      border-radius: 36px;
      overflow: hidden;
      background: #000000;
      display: flex;
      flex-direction: column;
      box-shadow: inset 0 0 0 1px rgba(255,255,255,0.06);
    }
    .android-statusbar {
      position: relative;
      height: 30px;
      background: #000000;
      color: #f5f5f7;
      display: flex;
      align-items: center;
      justify-content: space-between;
      padding: 0 22px;
      font-size: 11.5px;
      font-weight: 600;
      flex-shrink: 0;
      user-select: none;
    }
    .punch-hole {
      position: absolute;
      left: 50%;
      top: 9px;
      transform: translateX(-50%);
      width: 12px;
      height: 12px;
      border-radius: 50%;
      background: #141517;
      box-shadow: inset 0 0 0 1.5px #222428;
    }
    .sb-icons {
      display: inline-flex;
      align-items: center;
      gap: 5px;
      font-size: 10.5px;
      letter-spacing: 0.02em;
    }
    .sb-bat {
      display: inline-flex;
      align-items: center;
      gap: 2px;
    }
    .sb-bat-body {
      width: 18px;
      height: 9.5px;
      border: 1.2px solid #f5f5f7;
      border-radius: 2px;
      padding: 1px;
      display: flex;
      align-items: center;
    }
    .sb-bat-fill {
      width: 82%;
      height: 100%;
      background: #f5f5f7;
      border-radius: 1px;
    }
    .screen-body {
      position: relative;
      flex: 1;
      width: 100%;
      background: #000;
      overflow: hidden;
    }
    .screen-body iframe {
      width: 100%;
      height: 100%;
      border: 0;
      display: block;
      background: #000;
    }
    .apk-stage {
      position: relative;
      width: 100%;
      height: 100%;
      background: #000;
      overflow: hidden;
    }
    .apk-stage img {
      width: 100%;
      height: 100%;
      object-fit: fill;
      display: block;
      user-select: none;
    }
    .hotspot {
      position: absolute;
      background: transparent;
      border: 0;
      padding: 0;
      cursor: pointer;
      transition: background 0.12s;
    }
    .hotspot:hover {
      background: rgba(29, 155, 240, 0.12);
      outline: 1px dashed rgba(29, 155, 240, 0.55);
    }
    .show-hotspots .hotspot {
      background: rgba(29, 155, 240, 0.10);
      outline: 1px dashed rgba(29, 155, 240, 0.55);
    }
    .android-navbar {
      height: 20px;
      background: #000000;
      display: flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
    }
    .gesture-pill {
      width: 118px;
      height: 4px;
      border-radius: 99px;
      background: rgba(255, 255, 255, 0.85);
    }
    .phone-footer-actions {
      display: flex;
      align-items: center;
      gap: 6px;
    }
  </style>
</head>
<body>
  <div class="ide-shell">
    <header class="toolbar">
      <div class="tb-group">
        <div class="brand-chip">
          <span class="brand-dot"></span>
          <span>Kruz · Device Preview</span>
        </div>
        <div class="seg" role="tablist" aria-label="Preview mode">
          <button id="mode-live" class="active" data-mode="live">Interactive Live (HMR)</button>
          <button id="mode-apk" data-mode="apk">Native Compose APK</button>
          <button id="mode-split" data-mode="split">Side-by-Side</button>
        </div>
      </div>

      <div class="tb-group">
        <select id="device-select" class="tb-select" aria-label="Device preset">
          <option value="390x844">Pixel 9 (390×844)</option>
          <option value="360x780">Small Phone (360×780)</option>
          <option value="412x915">Large Phone (412×915)</option>
        </select>
        <select id="screen-select" class="tb-select" aria-label="Jump to screen"></select>
        <button id="btn-back" class="tb-btn" title="Back">← Back</button>
        <button id="btn-home" class="tb-btn" title="Home">⌂ Home</button>
        <button id="btn-reload" class="tb-btn" title="Reload preview">↻ Reload</button>
        <span id="sync-status" class="status-pill"><span class="status-dot"></span><span id="sync-text">HMR + SSE Live</span></span>
      </div>
    </header>

    <div id="screen-strip" class="screen-strip"></div>

    <main class="canvas">
      <section id="pane-live" class="pane">
        <div class="pane-label">
          <span class="pane-tag live">LIVE HMR</span>
          <span id="live-meta">127.0.0.1:5173 · Reflects edits instantly</span>
        </div>
        <div class="phone-frame">
          <div class="phone-screen-wrap" data-screen-wrap>
            <div class="android-statusbar">
              <span class="sb-time">17:45</span>
              <span class="punch-hole"></span>
              <span class="sb-icons"><span>5G</span><span class="sb-bat"><span class="sb-bat-body"><span class="sb-bat-fill"></span></span></span></span>
            </div>
            <div class="screen-body">
              <iframe id="live-iframe" title="Kruz Interactive Live Preview" src="${VITE_ORIGIN}/?tab=pulse"></iframe>
            </div>
            <div class="android-navbar"><div class="gesture-pill"></div></div>
          </div>
        </div>
      </section>

      <section id="pane-apk" class="pane hidden">
        <div class="pane-label">
          <span class="pane-tag apk">NATIVE COMPOSE</span>
          <span id="apk-meta">Kotlin · Skia Render · Clickable Hotspots</span>
          <button id="btn-hotspots" class="tb-btn" style="padding:2px 7px;font-size:11px;">Show zones</button>
        </div>
        <div class="phone-frame">
          <div class="phone-screen-wrap" data-screen-wrap>
            <div class="android-statusbar">
              <span class="sb-time">17:45</span>
              <span class="punch-hole"></span>
              <span class="sb-icons"><span>5G</span><span class="sb-bat"><span class="sb-bat-body"><span class="sb-bat-fill"></span></span></span></span>
            </div>
            <div class="screen-body">
              <div id="apk-stage" class="apk-stage">
                <img id="apk-img" alt="Native Jetpack Compose APK screen preview" src="/apk-preview/android_01_pulse.png" />
                <div id="apk-hotspots"></div>
              </div>
            </div>
            <div class="android-navbar"><div class="gesture-pill"></div></div>
          </div>
        </div>
      </section>
    </main>
  </div>

  <script>
    const VITE_ORIGIN = ${JSON.stringify(VITE_ORIGIN)};
    const SCREENS = ${JSON.stringify(SCREENS)};

    const HOTSPOTS = {
      pulse: [
        { left: 66, top: 1, width: 10, height: 6, to: 'compose_post', title: 'Compose Post' },
        { left: 77, top: 1, width: 10, height: 6, to: 'notifications', title: 'Notifications' },
        { left: 88, top: 1, width: 10, height: 6, to: 'drawer', title: 'Open Drawer' },
        { left: 4, top: 18, width: 92, height: 20, to: 'x_thread', title: 'Open Thread' },
      ],
      chat: [
        { left: 2, top: 20, width: 96, height: 10, to: 'chat_room', title: 'Open Adaeze DM' },
      ],
      chat_room: [
        { left: 2, top: 1, width: 12, height: 6, to: 'chat', title: 'Back to Messages' },
      ],
      notifications: [
        { left: 2, top: 1, width: 12, height: 6, to: 'pulse', title: 'Back to Home' },
      ],
      space: [
        { left: 2, top: 1, width: 12, height: 6, to: 'pulse', title: 'Minimize Space' },
      ],
      x_thread: [
        { left: 2, top: 1, width: 12, height: 6, to: 'pulse', title: 'Back to Home' },
      ],
      squads: [
        { left: 66, top: 1, width: 10, height: 6, to: 'compose_post', title: 'Create Thread' },
        { left: 88, top: 1, width: 10, height: 6, to: 'drawer', title: 'Open Drawer' },
        { left: 4, top: 53, width: 92, height: 22, to: 'reddit_thread', title: 'Open Thread' },
      ],
      reddit_thread: [
        { left: 2, top: 1, width: 12, height: 6, to: 'squads', title: 'Back to Squads' },
      ],
      reels: [
        { left: 84, top: 68, width: 14, height: 9, to: 'tiktok_comments', title: 'Open Comments' },
      ],
      tiktok_comments: [
        { left: 88, top: 34, width: 10, height: 5, to: 'reels', title: 'Close Comments' },
      ],
      profile: [
        { left: 2, top: 1, width: 12, height: 6, to: 'pulse', title: 'Back to Home' },
        { left: 68, top: 16, width: 29, height: 6, to: 'edit_profile', title: 'Edit profile' },
      ],
      edit_profile: [
        { left: 2, top: 1, width: 18, height: 6, to: 'profile', title: 'Cancel' },
      ],
      compose_post: [
        { left: 2, top: 1, width: 18, height: 6, to: 'pulse', title: 'Cancel' },
        { left: 34, top: 7, width: 32, height: 5, to: 'compose_reel', title: 'Reel Mode' },
      ],
      compose_reel: [
        { left: 2, top: 1, width: 18, height: 6, to: 'pulse', title: 'Cancel' },
        { left: 3, top: 7, width: 31, height: 5, to: 'compose_post', title: 'Post Mode' },
      ],
      drawer: [
        { left: 0, top: 20, width: 72, height: 7, to: 'profile', title: 'Profile' },
        { left: 0, top: 41, width: 72, height: 7, to: 'settings', title: 'Settings & Privacy' },
        { left: 74, top: 0, width: 26, height: 92, to: 'pulse', title: 'Close Drawer' },
      ],
      settings: [
        { left: 88, top: 15, width: 10, height: 6, to: 'pulse', title: 'Close' },
      ],
    };

    const BOTTOM_NAV_SCREENS = new Set(['pulse', 'squads', 'vibe', 'reels', 'tiktok_comments', 'chat']);
    const BOTTOM_TABS = [
      { left: 0, width: 20, to: 'pulse', title: 'Home' },
      { left: 20, width: 20, to: 'squads', title: 'Squads' },
      { left: 40, width: 20, to: 'vibe', title: 'VibeMatch' },
      { left: 60, width: 20, to: 'reels', title: 'Reels' },
      { left: 80, width: 20, to: 'chat', title: 'Messages' },
    ];

    let state = {
      mode: 'live',
      screenId: 'pulse',
      history: ['pulse'],
      cacheBust: Date.now(),
      showHotspots: false,
      device: '390x844',
    };

    const stripEl = document.getElementById('screen-strip');
    const selectEl = document.getElementById('screen-select');
    const deviceEl = document.getElementById('device-select');
    const iframeEl = document.getElementById('live-iframe');
    const apkImgEl = document.getElementById('apk-img');
    const apkHotspotsEl = document.getElementById('apk-hotspots');
    const apkStageEl = document.getElementById('apk-stage');
    const paneLive = document.getElementById('pane-live');
    const paneApk = document.getElementById('pane-apk');
    const syncStatus = document.getElementById('sync-status');
    const syncText = document.getElementById('sync-text');

    for (const s of SCREENS) {
      const opt = document.createElement('option');
      opt.value = s.id;
      opt.textContent = s.label;
      selectEl.appendChild(opt);

      const pill = document.createElement('button');
      pill.className = 'screen-pill';
      pill.dataset.screen = s.id;
      pill.textContent = s.label;
      pill.addEventListener('click', () => navigateTo(s.id));
      stripEl.appendChild(pill);
    }

    function applyDeviceSize() {
      const [w, h] = state.device.split('x').map(Number);
      document.querySelectorAll('[data-screen-wrap]').forEach((el) => {
        el.style.width = w + 'px';
        el.style.height = (h + 50) + 'px';
      });
    }

    function renderHotspots(screenId) {
      apkHotspotsEl.innerHTML = '';
      const zones = [...(HOTSPOTS[screenId] || [])];
      if (BOTTOM_NAV_SCREENS.has(screenId)) {
        for (const t of BOTTOM_TABS) {
          zones.push({ left: t.left, top: 93, width: t.width, height: 7, to: t.to, title: t.title });
        }
      }
      for (const z of zones) {
        const btn = document.createElement('button');
        btn.className = 'hotspot';
        btn.title = z.title;
        btn.style.left = z.left + '%';
        btn.style.top = z.top + '%';
        btn.style.width = z.width + '%';
        btn.style.height = z.height + '%';
        btn.addEventListener('click', () => navigateTo(z.to));
        apkHotspotsEl.appendChild(btn);
      }
    }

    function applyMode() {
      document.querySelectorAll('.seg button[data-mode]').forEach((b) => {
        b.classList.toggle('active', b.dataset.mode === state.mode);
      });
      paneLive.classList.toggle('hidden', state.mode === 'apk');
      paneApk.classList.toggle('hidden', state.mode === 'live');
    }

    function navigateTo(screenId, pushHistory = true) {
      const scr = SCREENS.find((s) => s.id === screenId) || SCREENS[0];
      if (pushHistory && state.screenId !== scr.id) {
        state.history.push(scr.id);
      }
      state.screenId = scr.id;
      selectEl.value = scr.id;
      stripEl.querySelectorAll('.screen-pill').forEach((p) => {
        p.classList.toggle('active', p.dataset.screen === scr.id);
      });
      const sep = scr.webQuery.includes('?') ? '&' : '?';
      iframeEl.src = VITE_ORIGIN + '/' + scr.webQuery + sep + '_r=' + state.cacheBust;
      apkImgEl.src = '/apk-preview/' + scr.apkFile + '?t=' + state.cacheBust;
      renderHotspots(scr.id);
    }

    document.querySelectorAll('.seg button[data-mode]').forEach((btn) => {
      btn.addEventListener('click', () => {
        state.mode = btn.dataset.mode;
        applyMode();
      });
    });

    deviceEl.addEventListener('change', () => {
      state.device = deviceEl.value;
      applyDeviceSize();
    });

    selectEl.addEventListener('change', () => navigateTo(selectEl.value));
    document.getElementById('btn-home').addEventListener('click', () => navigateTo('pulse'));
    document.getElementById('btn-back').addEventListener('click', () => {
      if (state.history.length > 1) {
        state.history.pop();
        navigateTo(state.history[state.history.length - 1], false);
      } else {
        navigateTo('pulse', false);
      }
    });
    document.getElementById('btn-reload').addEventListener('click', () => {
      state.cacheBust = Date.now();
      navigateTo(state.screenId, false);
    });
    document.getElementById('btn-hotspots').addEventListener('click', (e) => {
      state.showHotspots = !state.showHotspots;
      apkStageEl.classList.toggle('show-hotspots', state.showHotspots);
      e.currentTarget.textContent = state.showHotspots ? 'Hide zones' : 'Show zones';
    });

    // Live SSE clock & APK preview auto-sync
    function updateClock() {
      const now = new Date();
      const t = now.toTimeString().slice(0, 5);
      document.querySelectorAll('.sb-time').forEach((el) => { el.textContent = t; });
    }
    updateClock();
    setInterval(updateClock, 30000);

    try {
      const es = new EventSource('/events');
      es.addEventListener('preview-update', (ev) => {
        state.cacheBust = Date.now();
        const scr = SCREENS.find((s) => s.id === state.screenId);
        if (scr) {
          apkImgEl.src = '/apk-preview/' + scr.apkFile + '?t=' + state.cacheBust;
        }
        syncStatus.classList.add('flash');
        syncText.textContent = 'APK Preview Synced';
        setTimeout(() => {
          syncStatus.classList.remove('flash');
          syncText.textContent = 'HMR + SSE Live';
        }, 2500);
      });
    } catch {}

    applyDeviceSize();
    applyMode();
    navigateTo('pulse', false);
  </script>
</body>
</html>`;

const server = http.createServer((req, res) => {
  const url = new URL(req.url || '/', `http://${HOST}:${PORT}`);

  if (url.pathname === '/events') {
    res.writeHead(200, {
      'Content-Type': 'text/event-stream',
      'Cache-Control': 'no-cache, no-store',
      Connection: 'keep-alive',
    });
    res.write(': connected\n\n');
    sseClients.add(res);
    req.on('close', () => sseClients.delete(res));
    return;
  }

  if (url.pathname.startsWith('/apk-preview/')) {
    const requested = path.basename(url.pathname.slice('/apk-preview/'.length));
    if (!requested.endsWith('.png')) {
      res.writeHead(400);
      res.end('Bad request');
      return;
    }
    const filePath = path.join(PREVIEWS_DIR, requested);
    if (!fs.existsSync(filePath)) {
      res.writeHead(404);
      res.end('Preview not found');
      return;
    }
    res.writeHead(200, {
      'Content-Type': 'image/png',
      'Cache-Control': 'no-store',
    });
    fs.createReadStream(filePath).pipe(res);
    return;
  }

  if (url.pathname === '/' || url.pathname === '/index.html') {
    res.writeHead(200, {
      'Content-Type': 'text/html; charset=utf-8',
      'Cache-Control': 'no-store',
    });
    res.end(HTML);
    return;
  }

  res.writeHead(404);
  res.end('Not found');
});

startPreviewWatcher();
server.listen(PORT, HOST, () => {
  console.log(`Kruz Android Studio Preview running at http://${HOST}:${PORT}/`);
});
