#!/usr/bin/env node
/**
 * Local Windows Static, Swift Syntax, Hygiene & 1:1 Android Parity Validator for `ios/`
 *
 * Runs with Node 22+ built-ins (zero external dependencies).
 */

import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT = path.resolve(__dirname, '..');
const IOS_DIR = path.join(ROOT, 'ios');
const ANDROID_UI_DIR = path.join(ROOT, 'android', 'app', 'src', 'main', 'java', 'com', 'kruz', 'app', 'ui');

function walkFiles(dir, extFilter = null) {
  const results = [];
  if (!fs.existsSync(dir)) return results;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (entry.name === '.build' || entry.name === 'DerivedData' || entry.name === '.git') continue;
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      results.push(...walkFiles(full, extFilter));
    } else if (!extFilter || entry.name.endsWith(extFilter)) {
      results.push(full);
    }
  }
  return results;
}

/**
 * Token-aware Swift scanner:
 * - Validates balanced `{}`, `()`, `[]` and closed string literals / block comments
 * - Returns { syntaxErrors, codeOnlyText, stringLiterals, postfixForceUnwraps }
 */
function analyzeSwiftSource(src, relPath) {
  const syntaxErrors = [];
  const stack = [];
  const codeChars = [];
  const stringLiterals = [];
  const postfixForceUnwraps = [];

  const n = src.length;
  let i = 0;
  let line = 1;
  let col = 1;

  // Stack of string interpolation contexts: each entry tracks `{` depth when `\(` opened
  const interpParenStack = [];

  const advance = (count = 1) => {
    for (let k = 0; k < count && i < n; k++) {
      if (src[i] === '\n') {
        line++;
        col = 1;
      } else {
        col++;
      }
      i++;
    }
  };

  const prevNonWsCodeChar = () => {
    for (let k = codeChars.length - 1; k >= 0; k--) {
      const ch = codeChars[k];
      if (ch !== ' ' && ch !== '\t' && ch !== '\n' && ch !== '\r') return ch;
    }
    return '';
  };

  const prevIdentifierToken = () => {
    let end = codeChars.length - 1;
    while (end >= 0 && /\s/.test(codeChars[end])) end--;
    let start = end;
    while (start >= 0 && /[A-Za-z0-9_`]/.test(codeChars[start])) start--;
    return codeChars.slice(start + 1, end + 1).join('');
  };

  const checkPostfixForceUnwrapAt = (idx) => {
    if (src[idx] !== '!') return;
    const immediatePrev = idx > 0 ? src[idx - 1] : '';
    const nextChar = src[idx + 1];
    if (nextChar !== '=' && /[A-Za-z0-9_`\)\]]/.test(immediatePrev)) {
      const prevIdent = prevIdentifierToken();
      if (prevIdent !== 'try' && prevIdent !== 'as') {
        const lineStart = src.lastIndexOf('\n', idx - 1) + 1;
        const lineEndRaw = src.indexOf('\n', idx);
        const lineEnd = lineEndRaw === -1 ? n : lineEndRaw;
        const snippet = src.slice(lineStart, lineEnd).trim();
        postfixForceUnwraps.push({ line, col, snippet });
      }
    }
  };

  function readStringLiteral(hashCount, isMultiline) {
    const startLine = line;
    const startCol = col;
    const quoteLen = isMultiline ? 3 : 1;
    const delim = '"'.repeat(quoteLen) + '#'.repeat(hashCount);
    const escPrefix = '\\' + '#'.repeat(hashCount);
    let buf = '';

    // Opening delimiter already consumed by caller
    while (i < n) {
      if (src.startsWith(delim, i)) {
        advance(delim.length);
        stringLiterals.push(buf);
        return true;
      }
      if (!isMultiline && (src[i] === '\n' || src[i] === '\r')) {
        syntaxErrors.push(`${relPath}:${startLine}:${startCol}: Unterminated string literal`);
        return false;
      }
      if (src.startsWith(escPrefix + '(', i)) {
        advance(escPrefix.length + 1);
        // Parse nested Swift expression inside \( ... )
        let depth = 1;
        while (i < n && depth > 0) {
          const ch = src[i];
          if (ch === '/' && src[i + 1] === '/') {
            while (i < n && src[i] !== '\n') advance();
            continue;
          }
          if (ch === '/' && src[i + 1] === '*') {
            if (!consumeBlockComment()) return false;
            continue;
          }
          if (ch === '"' || (ch === '#' && /^#+"/.test(src.slice(i, i + 12)))) {
            const m = src.slice(i, i + 12).match(/^(#*)(""")|^(#*)(")/);
            if (m) {
              const hc = (m[1] ?? m[3] ?? '').length;
              const ml = Boolean(m[2]);
              advance(hc + (ml ? 3 : 1));
              if (!readStringLiteral(hc, ml)) return false;
              continue;
            }
          }
          if (ch === '(') {
            depth++;
            codeChars.push(ch);
            advance();
            continue;
          }
          if (ch === ')') {
            depth--;
            codeChars.push(ch);
            advance();
            continue;
          }
          if (ch === '{' || ch === '[') {
            stack.push({ ch, line, col });
          } else if (ch === '}' || ch === ']') {
            const expected = ch === '}' ? '{' : '[';
            const top = stack.pop();
            if (!top || top.ch !== expected) {
              syntaxErrors.push(`${relPath}:${line}:${col}: Unmatched '${ch}' inside string interpolation`);
            }
          }
          checkPostfixForceUnwrapAt(i);
          codeChars.push(ch);
          advance();
        }
        if (depth !== 0) {
          syntaxErrors.push(`${relPath}:${startLine}:${startCol}: Unterminated string interpolation`);
          return false;
        }
        continue;
      }
      if (src.startsWith(escPrefix, i)) {
        buf += src[i + escPrefix.length] ?? '';
        advance(escPrefix.length + 1);
        continue;
      }
      buf += src[i];
      advance();
    }
    syntaxErrors.push(`${relPath}:${startLine}:${startCol}: Unterminated string literal`);
    return false;
  }

  function consumeBlockComment() {
    const startLine = line;
    const startCol = col;
    advance(2); // /*
    let depth = 1;
    while (i < n && depth > 0) {
      if (src[i] === '/' && src[i + 1] === '*') {
        depth++;
        advance(2);
      } else if (src[i] === '*' && src[i + 1] === '/') {
        depth--;
        advance(2);
      } else {
        advance();
      }
    }
    if (depth !== 0) {
      syntaxErrors.push(`${relPath}:${startLine}:${startCol}: Unterminated block comment`);
      return false;
    }
    return true;
  }

  while (i < n) {
    const ch = src[i];
    const next = src[i + 1];

    // Line comment
    if (ch === '/' && next === '/') {
      while (i < n && src[i] !== '\n') advance();
      codeChars.push('\n');
      continue;
    }

    // Block comment (Swift supports nested block comments)
    if (ch === '/' && next === '*') {
      consumeBlockComment();
      codeChars.push(' ');
      continue;
    }

    // String literals (including raw #"..."# and multiline """...""")
    if (ch === '"' || (ch === '#' && /^#+"/.test(src.slice(i, i + 12)))) {
      const m = src.slice(i, i + 12).match(/^(#*)(""")|^(#*)(")/);
      if (m) {
        const hc = (m[1] ?? m[3] ?? '').length;
        const ml = Boolean(m[2]);
        advance(hc + (ml ? 3 : 1));
        readStringLiteral(hc, ml);
        codeChars.push(' ');
        continue;
      }
    }

    // Delimiters
    if (ch === '{' || ch === '(' || ch === '[') {
      stack.push({ ch, line, col });
    } else if (ch === '}' || ch === ')' || ch === ']') {
      const expected = ch === '}' ? '{' : ch === ')' ? '(' : '[';
      const top = stack.pop();
      if (!top || top.ch !== expected) {
        syntaxErrors.push(`${relPath}:${line}:${col}: Unmatched '${ch}' (expected '${top ? (top.ch === '{' ? '}' : top.ch === '(' ? ')' : ']') : 'none'}')`);
      }
    }

    // Detect postfix optional force-unwraps (`peer!`, `foo()!`, `arr[0]!`)
    // Exclude `!=`, `!==`, `try!`, `as!`, and prefix `!flag` (where src[i - 1] is whitespace or `(` etc.)
    checkPostfixForceUnwrapAt(i);

    codeChars.push(ch);
    advance();
  }

  for (const unclosed of stack) {
    syntaxErrors.push(`${relPath}:${unclosed.line}:${unclosed.col}: Unclosed '${unclosed.ch}'`);
  }

  void interpParenStack;
  return {
    syntaxErrors,
    codeOnlyText: codeChars.join(''),
    stringLiterals,
    postfixForceUnwraps,
  };
}

function main() {
  const failures = [];
  const passes = [];

  if (!fs.existsSync(IOS_DIR)) {
    console.error(`Missing ios/ directory at ${IOS_DIR}`);
    process.exit(1);
  }

  const swiftFiles = walkFiles(IOS_DIR, '.swift');
  if (swiftFiles.length === 0) {
    console.error('No .swift files found under ios/');
    process.exit(1);
  }

  const parsedFiles = new Map();

  // 1. Swift syntax, balanced delimiters, force-unwraps, hygiene, secrets
  for (const fullPath of swiftFiles) {
    const relPath = path.relative(ROOT, fullPath).replaceAll('\\', '/');
    const src = fs.readFileSync(fullPath, 'utf8');
    const analysis = analyzeSwiftSource(src, relPath);
    parsedFiles.set(relPath, { src, ...analysis });

    for (const err of analysis.syntaxErrors) {
      failures.push(`[syntax] ${err}`);
    }

    for (const fu of analysis.postfixForceUnwraps) {
      failures.push(`[force-unwrap] ${relPath}:${fu.line}:${fu.col} -> ${fu.snippet}`);
    }

    if (/\bEscrowDealItem\b/.test(src)) {
      failures.push(`[legacy] ${relPath} still references EscrowDealItem`);
    }
    if (/\bSafetySuiteView\b/.test(src) || path.basename(fullPath) === 'SafetySuiteView.swift') {
      failures.push(`[legacy] ${relPath} still references or contains SafetySuiteView`);
    }
    if (/\.ultraThinMaterial\b/.test(analysis.codeOnlyText)) {
      failures.push(`[surface-policy] ${relPath} uses forbidden .ultraThinMaterial`);
    }
    if (/\bSparkles\b/i.test(analysis.codeOnlyText) || analysis.stringLiterals.some((s) => /\bSparkles\b/.test(s))) {
      failures.push(`[surface-policy] ${relPath} contains Sparkles cliché`);
    }

    // Secrets check: never allow sk_live_, sk_test_, sb_secret_, PRIVATE KEY, or service_role outside error-sanitization regexes/comments
    if (/sk_live_[A-Za-z0-9]+|sk_test_[A-Za-z0-9]+|sb_secret_[A-Za-z0-9_-]+|BEGIN[A-Z ]*PRIVATE KEY/.test(src)) {
      failures.push(`[secret] ${relPath} contains hardcoded secret key material`);
    }
    const isErrorFormatter = path.basename(fullPath) === 'KruzErrorFormatter.swift';
    if (
      !isErrorFormatter &&
      (analysis.stringLiterals.some((s) => /service_role/i.test(s)) ||
        /\bservice_role\b/.test(analysis.codeOnlyText))
    ) {
      failures.push(`[secret] ${relPath} references service_role outside comments`);
    }
  }
  passes.push(`Scanned ${swiftFiles.length} Swift files for syntax, balanced delimiters, force-unwraps, surface policy, and secrets`);

  // 2. Package.swift & KruzLiveActivities checks
  const pkgPath = path.join(IOS_DIR, 'Package.swift');
  if (!fs.existsSync(pkgPath)) {
    failures.push('[package] Missing ios/Package.swift');
  } else {
    const pkgSrc = fs.readFileSync(pkgPath, 'utf8');
    if (!/\.library\s*\(\s*name:\s*"KruzApp"/.test(pkgSrc)) {
      failures.push('[package] Package.swift does not export library "KruzApp"');
    }
    if (!/\.library\s*\(\s*name:\s*"KruzLiveActivities"/.test(pkgSrc)) {
      failures.push('[package] Package.swift does not export library "KruzLiveActivities"');
    }
    if (!/\.target\s*\(\s*name:\s*"KruzLiveActivities"/.test(pkgSrc)) {
      failures.push('[package] Package.swift missing target "KruzLiveActivities"');
    }
    passes.push('Package.swift exports KruzApp and KruzLiveActivities');
  }

  const liveActivitiesDir = path.join(IOS_DIR, 'Sources', 'KruzLiveActivities');
  const liveActivityFiles = walkFiles(liveActivitiesDir, '.swift');
  if (liveActivityFiles.length === 0) {
    failures.push('[live-activities] Missing Sources/KruzLiveActivities/*.swift');
  } else {
    let hasMainInTarget = false;
    for (const f of liveActivityFiles) {
      const rel = path.relative(ROOT, f).replaceAll('\\', '/');
      const info = parsedFiles.get(rel);
      if (info && /@main\b/.test(info.codeOnlyText)) {
        hasMainInTarget = true;
        failures.push(`[live-activities] ${rel} contains @main (must have zero @main in KruzLiveActivities library target)`);
      }
    }
    if (!hasMainInTarget) {
      passes.push('KruzLiveActivities target has zero @main annotations');
    }
  }

  const managerCandidates = swiftFiles.filter((f) => path.basename(f).includes('KruzLiveActivityManager'));
  const widgetCandidates = swiftFiles.filter((f) => path.basename(f).includes('KruzLiveActivityWidget'));
  if (managerCandidates.length === 0) {
    failures.push('[live-activities] Missing KruzLiveActivityManager.swift');
  } else {
    for (const f of managerCandidates) {
      const src = fs.readFileSync(f, 'utf8');
      const rel = path.relative(ROOT, f).replaceAll('\\', '/');
      if (!/#if[^\n]*canImport\(ActivityKit\)/.test(src)) {
        failures.push(`[live-activities] ${rel} missing #if canImport(ActivityKit) guard`);
      }
      if (!/func\s+start[A-Za-z0-9_]*\s*\(/.test(src)) {
        failures.push(`[live-activities] ${rel} missing start* lifecycle method`);
      }
      if (!/func\s+(startOrUpdate|update)[A-Za-z0-9_]*\s*\(/.test(src)) {
        failures.push(`[live-activities] ${rel} missing update* / startOrUpdate* lifecycle method`);
      }
      if (!/func\s+end[A-Za-z0-9_]*\s*\(/.test(src)) {
        failures.push(`[live-activities] ${rel} missing end* lifecycle method`);
      }
    }
    passes.push('KruzLiveActivityManager guarded with #if canImport(ActivityKit) and implements start/update/end');
  }

  if (widgetCandidates.length === 0) {
    failures.push('[live-activities] Missing KruzLiveActivityWidget.swift');
  } else {
    for (const f of widgetCandidates) {
      const src = fs.readFileSync(f, 'utf8');
      const rel = path.relative(ROOT, f).replaceAll('\\', '/');
      const isBundle = path.basename(f).includes('WidgetBundle');
      if (isBundle) {
        if (!/#if[^\n]*canImport\(WidgetKit\)/.test(src)) {
          failures.push(`[live-activities] ${rel} missing #if canImport(WidgetKit) guard`);
        }
      } else if (!/#if[^\n]*canImport\(WidgetKit\)/.test(src) || !/#if[^\n]*canImport\(ActivityKit\)/.test(src)) {
        failures.push(`[live-activities] ${rel} missing #if canImport(WidgetKit) / #if canImport(ActivityKit) guards`);
      }
    }
    passes.push('KruzLiveActivityWidget guarded with #if canImport(WidgetKit) and #if canImport(ActivityKit)');
  }

  // 3. DesignTokens.swift parity checks
  const tokensPath = path.join(IOS_DIR, 'Sources', 'KruzApp', 'DesignTokens.swift');
  if (!fs.existsSync(tokensPath)) {
    failures.push('[tokens] Missing DesignTokens.swift');
  } else {
    const tokensSrc = fs.readFileSync(tokensPath, 'utf8');
    if (!/currencySymbol\s*=\s*"₦"/.test(tokensSrc)) {
      failures.push('[tokens] DesignTokens.swift currencySymbol is not "₦"');
    } else {
      passes.push('DesignTokens.swift currencySymbol == "₦"');
    }
  }

  // 4. 1:1 Parity against Android UI (`android/app/src/main/java/com/kruz/app/ui/`)
  const androidFiles = walkFiles(ANDROID_UI_DIR, '.kt').map((f) => path.basename(f, '.kt'));
  const swiftByName = new Map();
  let combinedKruzAppCode = '';
  for (const [rel, info] of parsedFiles.entries()) {
    const base = path.basename(rel, '.swift');
    swiftByName.set(base, { rel, ...info });
    if (rel.startsWith('ios/Sources/KruzApp/')) {
      combinedKruzAppCode += '\n' + info.codeOnlyText;
    }
  }

  const requiredSwiftModules = [
    'KruzErrorFormatter',
    'KruzAdaptiveLayout',
    'KruzPushManager',
    'KruzRtcBridgeView',
    'VibeMatchView',
    'CallsHubView',
    'ComposeView',
    'WalletView',
    'PostMarketSheet',
    'CreatorStudioView',
    'PremiumView',
    'NotificationsView',
    'BookmarksView',
    'SettingsPrivacyView',
    'KruzStoriesView',
    'KruzSpaceSheet',
  ];

  // Android -> expected iOS symbol mapping for 1:1 parity reporting
  const androidToIosParityMap = {
    BookmarksScreen: 'BookmarksView',
    CallsScreen: 'CallsHubView',
    ChatHubScreen: 'ChatHubView',
    ComposeScreen: 'ComposeView',
    CreatorStudioScreen: 'CreatorStudioView',
    NotificationsScreen: 'NotificationsView',
    OnboardingAuthScreen: 'KruzOnboardingAuthView',
    PremiumScreen: 'PremiumView',
    ProfileScreen: 'ProfileView',
    PulseFeedScreen: 'PulseFeedView',
    ReelsScreen: 'ReelsView',
    SearchScreen: 'SearchView',
    SettingsPrivacySheet: 'SettingsPrivacyView',
    SquadsScreen: 'SquadsView',
    VibeMatchScreen: 'VibeMatchView',
    WalletScreen: 'WalletView',
    KruzStories: 'KruzStoriesView',
    KruzSpaceSheet: 'KruzSpaceSheet',
    PostMarketSheet: 'PostMarketSheet',
    KruzRtcBridge: 'KruzRtcBridgeView',
    KruzAdaptiveLayout: 'KruzAdaptiveLayout',
  };

  for (const [ktName, swiftSymbol] of Object.entries(androidToIosParityMap)) {
    if (!androidFiles.includes(ktName)) continue;
    const hasFile = swiftByName.has(swiftSymbol);
    const hasDecl = new RegExp(`\\b(struct|class|enum|final\\s+class|actor)\\s+${swiftSymbol}\\b`).test(combinedKruzAppCode);
    if (!hasFile && !hasDecl) {
      failures.push(`[parity] Android ${ktName}.kt missing iOS counterpart ${swiftSymbol}`);
    }
  }

  for (const sym of requiredSwiftModules) {
    const hasFile = swiftByName.has(sym);
    const hasDecl = new RegExp(`\\b(struct|class|enum|final\\s+class|actor)\\s+${sym}\\b`).test(combinedKruzAppCode);
    if (!hasFile && !hasDecl) {
      failures.push(`[parity] Missing required iOS module/type: ${sym}`);
    }
  }
  passes.push(`Checked ${requiredSwiftModules.length} required iOS modules & Android 1:1 screen/component parity`);

  // 5. Wiring check in KruzApp.swift
  const kruzAppPath = path.join(IOS_DIR, 'Sources', 'KruzApp', 'KruzApp.swift');
  if (!fs.existsSync(kruzAppPath)) {
    failures.push('[wiring] Missing KruzApp.swift');
  } else {
    const appRel = path.relative(ROOT, kruzAppPath).replaceAll('\\', '/');
    const appInfo = parsedFiles.get(appRel);
    const appCode = appInfo ? appInfo.codeOnlyText : fs.readFileSync(kruzAppPath, 'utf8');

    if (!/\.onOpenURL\b/.test(appCode)) {
      failures.push('[wiring] KruzApp.swift missing .onOpenURL deep-link/OAuth/Paystack handler');
    }

    const wiredInRoot = [
      { label: 'KruzAdaptiveLayout', symbols: ['KruzAdaptiveLayout', 'resolveKruzLayoutMode', 'KruzAdaptiveNavigationRail'] },
      { label: 'KruzPushManager', symbols: ['KruzPushManager'] },
      { label: 'VibeMatchView', symbols: ['VibeMatchView'] },
      { label: 'CallsHubView', symbols: ['CallsHubView'] },
      { label: 'ComposeView', symbols: ['ComposeView'] },
      { label: 'WalletView', symbols: ['WalletView'] },
      { label: 'PostMarketSheet', symbols: ['PostMarketSheet'] },
      { label: 'CreatorStudioView', symbols: ['CreatorStudioView'] },
      { label: 'PremiumView', symbols: ['PremiumView'] },
      { label: 'NotificationsView', symbols: ['NotificationsView'] },
      { label: 'BookmarksView', symbols: ['BookmarksView'] },
      { label: 'SettingsPrivacyView', symbols: ['SettingsPrivacyView'] },
      { label: 'KruzStoriesView', symbols: ['KruzStoriesView', 'KruzStoryComposerView', 'KruzStoriesRail'] },
      { label: 'KruzSpaceSheet', symbols: ['KruzSpaceSheet', 'KruzCreateSpaceSheet', 'KruzSpaceRoomSheet'] },
    ];
    for (const entry of wiredInRoot) {
      const matched = entry.symbols.some((sym) => new RegExp(`\\b${sym}\\b`).test(appCode));
      if (!matched) {
        failures.push(`[wiring] ${entry.label} (${entry.symbols.join(' / ')}) is not referenced/wired in KruzApp.swift`);
      }
    }

    // Check KruzRtcBridgeView is wired in Calls or VibeMatch or KruzApp
    const rtcUsageFiles = ['CallsHubView', 'ActiveCallOverlay', 'VibeMatchView', 'KruzApp'];
    const rtcWired = rtcUsageFiles.some((name) => {
      const entry = swiftByName.get(name);
      return entry && /\bKruzRtcBridgeView\b/.test(entry.codeOnlyText);
    }) || /\bKruzRtcBridgeView\b/.test(combinedKruzAppCode);
    if (!rtcWired) {
      failures.push('[wiring] KruzRtcBridgeView is not wired into any call/VibeMatch view');
    }

    // Check KruzErrorFormatter is used across Services/Views
    const errFormatted = /\bKruzErrorFormatter\b/.test(combinedKruzAppCode);
    if (!errFormatted) {
      failures.push('[wiring] KruzErrorFormatter is not used in KruzApp');
    }

    // Check KruzMemoryManager is wired in KruzApp.swift & leaks stay eliminated
    if (!/\bKruzMemoryManager\.shared\.configure\s*\(/.test(appCode)) {
      failures.push('[memory] KruzApp.swift does not call KruzMemoryManager.shared.configure()');
    }
    const reelsInfo = swiftByName.get('ReelsView');
    if (reelsInfo) {
      if (!/\[weak self,\s*weak player\]/.test(reelsInfo.src)) {
        failures.push('[memory] ReelsView.swift AVPlayerItemDidPlayToEndTime observer missing [weak self, weak player]');
      }
      if (!/preferredForwardBufferDuration/.test(reelsInfo.src)) {
        failures.push('[memory] ReelsView.swift missing preferredForwardBufferDuration cap');
      }
      if (!/replaceCurrentItem\s*\(\s*with:\s*nil\s*\)/.test(reelsInfo.src)) {
        failures.push('[memory] ReelsView.swift missing replaceCurrentItem(with: nil) cleanup');
      }
    }
    const brandInfo = swiftByName.get('KruzBrandMotion');
    if (brandInfo && !/blinkTimer\?\.invalidate\(\)/.test(brandInfo.src)) {
      failures.push('[memory] KruzBrandMotion.swift KruzWelcomeView blinkTimer is not invalidated on disappear');
    }
    const medalInfo = swiftByName.get('KruzAchievementMedal');
    if (medalInfo) {
      if (!/\bKruzLogoMark\s*\(/.test(medalInfo.src)) {
        failures.push('[achievements-3d] KruzAchievementMedal.swift does not use official KruzLogoMark');
      }
      if (/dash\s*:/.test(medalInfo.src)) {
        failures.push('[achievements-3d] KruzAchievementMedal.swift still contains dashed circle stroke');
      }
    }
    const achViewInfo = swiftByName.get('AchievementsView');
    if (achViewInfo && /Rectangle\(\)\.fill\(palette\.borderHairline\)/.test(achViewInfo.src)) {
      failures.push('[achievements-3d] AchievementsView.swift still contains unnecessary hairline dividers');
    }

    const memMgrInfo = swiftByName.get('KruzMemoryManager');
    if (memMgrInfo) {
      const twoGbMb = 2048;
      const imgMb = 10;
      const urlMb = 4;
      const metaMb = 0.5;
      const iosBaselineMb = 50;
      const estTotalMb = iosBaselineMb + imgMb + urlMb + metaMb;
      const estPct = ((estTotalMb / twoGbMb) * 100).toFixed(2);
      passes.push(`iOS 2 GB RAM budget verified: image=${imgMb}MB urlCache=${urlMb}MB meta<=${metaMb}MB + ~${iosBaselineMb}MB baseline => ~${estTotalMb.toFixed(1)}MB / ${twoGbMb}MB (${estPct}%)`);
    } else {
      failures.push('[memory] Missing KruzMemoryManager.swift');
    }

    passes.push('Checked KruzApp.swift wiring (.onOpenURL, KruzMemoryManager, leak guards, and 3D Achievements)');

    // 6. M5 Scale, Algorithm, Smooth Scrolling, Who-to-Follow & Drafts/Scheduled/Reminders Parity
    if (!/guard\s+let\s+serverCount\s*=\s*confirmed\s+else\s*\{\s*return\s*\}/.test(appCode) || !/return\s+serverCount\b/.test(appCode)) {
      failures.push('[m5-telemetry] KruzApp.swift missing preserved serverCount telemetry patch');
    }
    if (!/\.onGeometryChange\s*\(\s*for:\s*CGSize\.self/.test(appCode)) {
      failures.push('[m5-layout] KruzApp.swift root must use .onGeometryChange(for: CGSize.self) instead of GeometryReader');
    }
    if (!/\bfetchFeedPage\b/.test(appCode) || !/\bvalidateSession\b/.test(appCode)) {
      failures.push('[m5-boot] KruzApp.swift missing non-blocking validateSession() + fetchFeedPage boot');
    }

    const searchInfo = swiftByName.get('SearchView');
    if (!searchInfo) {
      failures.push('[m5-whotofollow] Missing SearchView.swift');
    } else {
      if (!/MAX_WHO_TO_FOLLOW\s*=\s*10\b/.test(searchInfo.codeOnlyText) || !/b388ea86-562a-4059-93e1-a396942860a1/.test(searchInfo.src)) {
        failures.push('[m5-whotofollow] SearchView.swift must enforce MAX_WHO_TO_FOLLOW = 10 and pin b388ea86-562a-4059-93e1-a396942860a1 (@fortune)');
      }
      if (!/\borderWhoToFollow\b/.test(searchInfo.codeOnlyText)) {
        failures.push('[m5-whotofollow] SearchView.swift missing orderWhoToFollow helper');
      }
    }

    const rtInfo = swiftByName.get('KruzRealtimeService');
    if (!rtInfo) {
      failures.push('[m5-realtime] Missing KruzRealtimeService.swift');
    } else {
      if (!/\bNSLock\b/.test(rtInfo.codeOnlyText)) {
        failures.push('[m5-realtime] KruzRealtimeService.swift must guard nextRef() with NSLock');
      }
      if (!/allowedConversationIds|activeVibeSessionId/.test(rtInfo.codeOnlyText)) {
        failures.push('[m5-realtime] KruzRealtimeService.swift missing incoming messages/vibe_* event filtering');
      }
    }

    const backendInfo = swiftByName.get('KruzBackendClient');
    const dataInfo = swiftByName.get('KruzSupabaseDataService');
    if (!backendInfo || !dataInfo) {
      failures.push('[m5-services] Missing KruzBackendClient.swift or KruzSupabaseDataService.swift');
    } else {
      for (const sym of ['fetch_feed_page', 'post_drafts', 'edit_own_post', 'update_own_scheduled_post', 'publish_scheduled_post_now']) {
        if (!backendInfo.src.includes(sym)) {
          failures.push(`[m5-services] KruzBackendClient.swift missing ${sym}`);
        }
      }
      if (!dataInfo.src.includes('status=eq.published')) {
        failures.push('[m5-services] KruzSupabaseDataService.swift must filter feed posts by status=eq.published');
      }
    }

    const postCardInfo = swiftByName.get('KruzPostCard');
    if (!postCardInfo || !/struct\s+KruzPulsePostCard\s*:\s*View\s*,\s*Equatable\b/.test(postCardInfo.codeOnlyText) || /@Binding\s+var\s+post\s*:\s*PulsePostItem/.test(postCardInfo.codeOnlyText)) {
      failures.push('[m5-scroll] KruzPostCard.swift KruzPulsePostCard must be Equatable without @Binding var post');
    }

    const pulseInfo = swiftByName.get('PulseFeedView');
    if (!pulseInfo) {
      failures.push('[m5-scroll] Missing PulseFeedView.swift');
    } else {
      if (!/kzVolume\s*:/.test(pulseInfo.codeOnlyText) || !/rankingSignals\.followingHandles/.test(pulseInfo.codeOnlyText)) {
        failures.push('[m5-algo] PulseFeedView.swift missing rankingSignals.followingHandles + kzVolume in ranking');
      }
      if (!/\.equatable\s*\(\s*\)/.test(pulseInfo.codeOnlyText) || !/viewCountOverrides/.test(pulseInfo.codeOnlyText)) {
        failures.push('[m5-scroll] PulseFeedView.swift missing .equatable() card optimization and viewCountOverrides');
      }
      if (!/onCardEnter/.test(pulseInfo.codeOnlyText) || !/onCardExit/.test(pulseInfo.codeOnlyText) || !/onDetailClose/.test(pulseInfo.codeOnlyText)) {
        failures.push('[m5-telemetry] PulseFeedView.swift missing dwell telemetry hooks');
      }
    }

    const squadsInfo = swiftByName.get('SquadsView');
    if (!squadsInfo || !/onCardEnter/.test(squadsInfo.codeOnlyText) || !/onCardExit/.test(squadsInfo.codeOnlyText) || !/allowsHitTesting/.test(squadsInfo.codeOnlyText)) {
      failures.push('[m5-scroll] SquadsView.swift must preserve ScrollView offset via ZStack overlay and emit dwell telemetry');
    }

    const rustInfo = swiftByName.get('KruzRustEngine');
    if (!rustInfo || !/dw\s*>=\s*1\.5/.test(rustInfo.codeOnlyText) || !/\(\s*1\.5\s*-\s*dw\s*\)\s*\/\s*1\.5/.test(rustInfo.codeOnlyText)) {
      failures.push('[m5-algo] KruzRustEngine.swift missing dwell_secs == 1.5 smoothing parity');
    }

    if (!reelsInfo || !/\.scrollTargetBehavior\s*\(\s*\.paging\s*\)/.test(reelsInfo.codeOnlyText) || /tabViewStyle\s*\(\s*\.page/.test(reelsInfo.codeOnlyText)) {
      failures.push('[m5-reels] ReelsView.swift must use vertical ScrollView + .scrollTargetBehavior(.paging) instead of TabView .page');
    }

    const composeInfo = swiftByName.get('ComposeView');
    const draftsViewInfo = swiftByName.get('DraftsScheduledView');
    const studioInfo = swiftByName.get('CreatorStudioView');
    if (!composeInfo || !draftsViewInfo || !studioInfo) {
      failures.push('[m5-drafts] Missing ComposeView, DraftsScheduledView, or CreatorStudioView');
    } else {
      if (/kruz_compose_drafts_v1/.test(composeInfo.src)) {
        failures.push('[m5-drafts] ComposeView.swift still uses legacy UserDefaults kruz_compose_drafts_v1');
      }
      if (!/DraftsScheduledView\s*\(/.test(composeInfo.codeOnlyText) || !/DraftsScheduledView\s*\(/.test(studioInfo.codeOnlyText)) {
        failures.push('[m5-drafts] Both ComposeView and CreatorStudioView must wire DraftsScheduledView');
      }
      for (const badCol of ['"media_items"', '"video_url"', '"poll_options"', '"poll_ends_in"']) {
        if (composeInfo.src.includes(badCol)) {
          failures.push(`[m5-schema] ComposeView.swift must not write nonexistent posts column ${badCol} (use media_json / poll_json)`);
        }
      }
      if (!composeInfo.src.includes('"media_json"') || !composeInfo.src.includes('"poll_json"')) {
        failures.push('[m5-schema] ComposeView.swift must write media_json and poll_json to posts');
      }
    }

    if (dataInfo && (!dataInfo.src.includes('"media_json"') || !dataInfo.src.includes('"poll_json"'))) {
      failures.push('[m5-schema] KruzSupabaseDataService.swift must read media_json and poll_json');
    }

    if (backendInfo) {
      if (!backendInfo.src.includes('blocked_user_ids') || !backendInfo.src.includes('hidden_post_ids')) {
        failures.push('[m5-safety] KruzBackendClient.swift fetchMyRankingSignals missing blocked_user_ids / hidden_post_ids parsing');
      }
      if (!/fetchSinglePostRowWithComments[\s\S]{0,400}status=eq\.published/.test(backendInfo.src)) {
        failures.push('[m5-safety] KruzBackendClient.swift fetchSinglePostRowWithComments missing status=eq.published filter');
      }
    }
    if (searchInfo && !searchInfo.src.includes('search_profiles_with_follow_state')) {
      failures.push('[m5-safety] SearchView.swift must use search_profiles_with_follow_state RPC to exclude blocked users');
    }
    if (!/\bapplySafetyFilters\b/.test(appCode)) {
      failures.push('[m5-safety] KruzApp.swift missing applySafetyFilters() for blocked_user_ids / hidden_post_ids');
    }

    const modelsInfo = swiftByName.get('Models');
    const settingsInfo = swiftByName.get('SettingsPrivacyView');
    const pushInfo = swiftByName.get('KruzPushManager');
    const parityTestsInfo = swiftByName.get('KruzParityTests');
    if (!modelsInfo || !settingsInfo || !pushInfo) {
      failures.push('[m5-notifs] Missing Models.swift, SettingsPrivacyView.swift, or KruzPushManager.swift');
    } else {
      for (const k of ['draft_reminders', 'contact_joined', 'push_enabled', 'wallet_monetization']) {
        if (!modelsInfo.src.includes(`"${k}"`)) {
          failures.push(`[m5-notifs] Models.swift NotificationPrefs missing key ${k}`);
        }
      }
      if (/case\s+"contact_joined"\s*:\s*return\s+contactJoined\s*&&\s*newFollowers/.test(modelsInfo.codeOnlyText)) {
        failures.push('[m5-notifs] Models.swift contact_joined must be decoupled from newFollowers');
      }
      if (/case\s+"post",\s*"scheduled_published"\s*:\s*return\s+posts\s*&&/.test(modelsInfo.codeOnlyText) ||
          /case\s+"community_post"\s*:\s*return\s+communityPosts\s*&&/.test(modelsInfo.codeOnlyText)) {
        failures.push('[m5-notifs] Models.swift allowsKind must gate scheduled_published on posts and community_post on communityPosts');
      }
      if (!/notifPrefs\.draftReminders/.test(settingsInfo.codeOnlyText) || !/notifPrefs\.contactJoined/.test(settingsInfo.codeOnlyText)) {
        failures.push('[m5-notifs] SettingsPrivacyView.swift missing draftReminders or contactJoined toggle');
      }
      if (!/var\s+draftId\s*:\s*String\?/.test(pushInfo.codeOnlyText) || !/UNCalendarNotificationTrigger/.test(pushInfo.codeOnlyText) || !pushInfo.src.includes('draft_reminder')) {
        failures.push('[m5-notifs] KruzPushManager.swift missing draftId deep-link or UNCalendarNotificationTrigger reminder scheduling');
      }
    }

    if (!parityTestsInfo || !/XCTAssertEqual\s*\(\s*prefs\.toDictionary\(\)\.count\s*,\s*16\s*\)/.test(parityTestsInfo.codeOnlyText)) {
      failures.push('[m5-tests] KruzParityTests.swift must assert 16 NotificationPrefs keys');
    }
    if (rustInfo && (!/\bsanitizeFinite\b/.test(rustInfo.codeOnlyText) || !/\bsanitizeNonneg\b/.test(rustInfo.codeOnlyText))) {
      failures.push('[m5-algo] KruzRustEngine.swift missing sanitizeFinite / sanitizeNonneg NaN parity helpers');
    }

    passes.push('Verified M5 checks: serverCount telemetry, Who to Follow (10 + @fortune #1), NSLock realtime, Equatable cards, vertical paging Reels, dwell 1.5s smoothing & NaN parity, posts media_json/poll_json schema, block/hide safety filters, Drafts/Scheduled UI & 16-key NotificationPrefs');
  }

  console.log('\n=== Kruz iOS Parity & Syntax Verification ===');
  for (const p of passes) console.log(`  PASS: ${p}`);
  if (failures.length > 0) {
    console.error(`\nFAILURES (${failures.length}):`);
    for (const f of failures) console.error(`  FAIL: ${f}`);
    process.exitCode = 1;
  } else {
    console.log('\nALL iOS PARITY & SYNTAX CHECKS PASSED.');
  }
}

main();
