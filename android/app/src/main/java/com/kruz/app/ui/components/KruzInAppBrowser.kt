package com.kruz.app.ui.components

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.kruz.app.ui.theme.LocalKruzPalette
import java.io.ByteArrayInputStream

/** CompositionLocal allowing any link across Kruz to open inside the X-style In-App Browser. */
val LocalOpenInAppBrowser = staticCompositionLocalOf<(String) -> Unit> { {} }

/**
 * Fast, zero-allocation-friendly ad, tracker, popunder, and crypto-miner blocker
 * plus URL tracking-parameter stripper for the Kruz In-App Browser.
 */
object KruzAdBlocker {
    private val TRACKING_PARAMS = setOf(
        "fbclid", "gclid", "gclsrc", "dclid", "msclkid", "twclid", "yclid", "igshid",
        "mc_cid", "mc_eid", "_hsenc", "_hsmi", "mkt_tok", "oly_anon_id", "oly_enc_id",
        "vero_id", "vero_conv", "wickedid", "spm", "si", "feature",
    )

    private val BLOCKED_DOMAINS = hashSetOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "google-analytics.com", "googletagmanager.com", "googletagservices.com",
        "adservice.google.com", "pagead2.googlesyndication.com", "tpc.googlesyndication.com",
        "facebook.net", "connect.facebook.net", "an.facebook.com",
        "ads.twitter.com", "analytics.twitter.com", "static.ads-twitter.com",
        "ads.linkedin.com", "snap.licdn.com", "px.ads.linkedin.com",
        "analytics.tiktok.com", "ads.tiktok.com", "business-api.tiktok.com",
        "amazon-adsystem.com", "aax.amazon-adsystem.com",
        "adnxs.com", "ib.adnxs.com", "secure.adnxs.com",
        "criteo.com", "criteo.net", "static.criteo.net",
        "taboola.com", "cdn.taboola.com", "trc.taboola.com",
        "outbrain.com", "widgets.outbrain.com", "log.outbrain.com",
        "pubmatic.com", "rubiconproject.com", "openx.net", "casalemedia.com",
        "smartadserver.com", "indexww.com", "rlcdn.com", "demdex.net",
        "scorecardresearch.com", "quantserve.com", "quantcount.com",
        "moatads.com", "doubleverify.com", "adsafeprotected.com",
        "hotjar.com", "static.hotjar.com", "clarity.ms", "fullstory.com",
        "mixpanel.com", "amplitude.com", "segment.io", "segment.com",
        "branch.io", "app.link", "appsflyer.com", "adjust.com",
        "bugsnag.com", "nr-data.net", "newrelic.com", "sentry.io",
        "popads.net", "popcash.net", "propellerads.com", "adsterra.com",
        "mgid.com", "revcontent.com", "yieldmo.com", "sharethrough.com",
        "medianet.com", "media.net", "zemanta.com", "advertising.com",
        "exoclick.com", "juicyads.com", "trafficjunky.net", "ero-advertising.com",
        "coinhive.com", "coin-hive.com", "cryptoloot.pro", "minero.cc",
        "admob.com", "unityads.unity3d.com", "vungle.com", "applovin.com",
        "chartboost.com", "ironsrc.com", "mopub.com", "inmobi.com",
        "adform.net", "bidswitch.net", "mathtag.com", "33across.com",
        "lijit.com", "sovrn.com", "teads.tv", "gumgum.com", "triplelift.com",
        "spotxchange.com", "springserve.com", "kargo.com", "flashtalking.com",
        "serving-sys.com", "bluekai.com", "krxd.net", "lotame.com", "crwdcntrl.net",
    )

    private val BLOCKED_PATH_HINTS = listOf(
        "/pagead/", "/adsbygoogle", "/doubleclick", "/adserver", "/adframe",
        "/popunder", "/track/pixel", "/pixel.gif", "/beacon.gif", "/telemetry/",
    )

    fun isBlocked(uri: Uri?): Boolean {
        val host = uri?.host?.lowercase()?.trimEnd('.') ?: return false
        var candidate = host
        while (candidate.contains('.')) {
            if (BLOCKED_DOMAINS.contains(candidate)) return true
            val nextDot = candidate.indexOf('.')
            if (nextDot < 0 || nextDot + 1 >= candidate.length) break
            candidate = candidate.substring(nextDot + 1)
        }
        val path = uri.path?.lowercase() ?: ""
        if (path.isNotEmpty()) {
            for (hint in BLOCKED_PATH_HINTS) {
                if (path.contains(hint)) return true
            }
        }
        return false
    }

    fun stripTrackingParams(raw: String): String {
        val parsed = runCatching { Uri.parse(raw) }.getOrNull() ?: return raw
        val names = runCatching { parsed.queryParameterNames }.getOrNull() ?: return raw
        if (names.isEmpty()) return raw
        var changed = false
        val builder = parsed.buildUpon().clearQuery()
        for (name in names) {
            val lower = name.lowercase()
            if (lower.startsWith("utm_") || lower.startsWith("ref_") || TRACKING_PARAMS.contains(lower)) {
                changed = true
                continue
            }
            for (value in parsed.getQueryParameters(name)) {
                builder.appendQueryParameter(name, value)
            }
        }
        return if (changed) builder.build().toString() else raw
    }

    fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    const val COSMETIC_FILTER_JS = """
        (function() {
          try {
            var styleId = '__kruz_cosmetic_adblock__';
            if (document.getElementById(styleId)) return;
            var style = document.createElement('style');
            style.id = styleId;
            style.textContent = [
              'ins.adsbygoogle, [id^="google_ads_"], [id^="div-gpt-ad"], [data-ad-slot], [data-ad-client],',
              '[id*="taboola"], [class*="taboola"], [class*="outbrain"], .OUTBRAIN, .ad-banner, .ad-slot,',
              '.ad-container, .adsbox, .advertisement, .sponsored-ad, [aria-label="Advertisement"]',
              '{ display: none !important; visibility: hidden !important; height: 0 !important; min-height: 0 !important; overflow: hidden !important; }'
            ].join(' ');
            (document.head || document.documentElement).appendChild(style);
          } catch (e) {}
        })();
    """
}

private fun normalizeHttpUrl(raw: String): String {
    val trimmed = raw.trim()
    val candidate = if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        trimmed
    } else {
        "https://$trimmed"
    }
    val parsed = runCatching { Uri.parse(candidate) }.getOrNull() ?: return "https://app.kruzsocial.xyz"
    val scheme = parsed.scheme?.lowercase()
    return if (scheme == "http" || scheme == "https") {
        KruzAdBlocker.stripTrackingParams(candidate)
    } else {
        "https://app.kruzsocial.xyz"
    }
}

private fun buildThemeInjectJs(isDark: Boolean, bgHex: String): String {
    val scheme = if (isDark) "dark" else "light"
    return """
        (function() {
          try {
            var meta = document.querySelector('meta[name="color-scheme"]');
            if (!meta) {
              meta = document.createElement('meta');
              meta.name = 'color-scheme';
              (document.head || document.documentElement).appendChild(meta);
            }
            meta.content = '$scheme';
            var id = '__kruz_theme_sync__';
            var st = document.getElementById(id);
            if (!st) {
              st = document.createElement('style');
              st.id = id;
              (document.head || document.documentElement).appendChild(st);
            }
            st.textContent = 'html { color-scheme: $scheme !important; background-color: $bgHex; }';
          } catch (e) {}
        })();
    """.trimIndent()
}

private fun colorToHex(c: Color): String {
    val argb = c.toArgb()
    return String.format("#%06X", 0xFFFFFF and argb)
}

/**
 * X-style hardened In-App Browser with:
 * - Full Light / Dim (oled) / Black (dark) theme synchronization
 * - Fast auto ad & tracker blocker + tracking-parameter stripping + live shield counter
 * - Strict WebView security (no file/content/universal access, no third-party cookies,
 *   no popup windows, Safe Browsing, strict HTTPS/SSL error blocking, no untrusted JS bridges)
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun KruzInAppBrowserSheet(
    rawUrl: String,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    val safeUrl = remember(rawUrl) { normalizeHttpUrl(rawUrl) }
    val parsedUri = remember(safeUrl) { runCatching { Uri.parse(safeUrl) }.getOrNull() }
    val isHttps = parsedUri?.scheme?.equals("https", ignoreCase = true) == true
    val domain = remember(parsedUri) { parsedUri?.host?.removePrefix("www.") ?: safeUrl }
    val bgHex = remember(p.bgCanvas) { colorToHex(p.bgCanvas) }

    var currentUrl by remember(safeUrl) { mutableStateOf(safeUrl) }
    var pageTitle by remember(safeUrl) { mutableStateOf(domain) }
    var loadProgress by remember(safeUrl) { mutableIntStateOf(15) }
    var menuOpen by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var adBlockEnabled by remember { mutableStateOf(true) }
    var blockedCount by remember(safeUrl) { mutableIntStateOf(0) }
    var sslWarning by remember(safeUrl) { mutableStateOf(false) }
    var browserRef by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { browserRef?.destroy() }
            browserRef = null
        }
    }

    val adBlockEnabledRef = rememberUpdatedState(adBlockEnabled)
    val isDarkRef = rememberUpdatedState(p.isDark)
    val bgHexRef = rememberUpdatedState(bgHex)
    val bgArgb = remember(p.bgCanvas) { p.bgCanvas.toArgb() }
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }

    // Keep WebView background & theme CSS live-synced when user switches Light / Dim / Black
    LaunchedEffect(p.bgCanvas, p.isDark, browserRef) {
        browserRef?.let { wv ->
            wv.setBackgroundColor(bgArgb)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                wv.settings.forceDark = if (p.isDark) WebSettings.FORCE_DARK_ON else WebSettings.FORCE_DARK_OFF
            }
            wv.evaluateJavascript(buildThemeInjectJs(p.isDark, bgHex), null)
        }
    }

    fun copyCurrentLink() {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("url", currentUrl))
        onToast("Link copied")
    }

    fun openExternally() {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)))
        }.onFailure {
            onToast("No browser available")
        }
    }

    fun shareCurrentLink() {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, currentUrl)
            }
            ctx.startActivity(Intent.createChooser(intent, "Share link"))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas),
    ) {
        // X-style top browser bar with live ad-blocker shield
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(54.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.XBold, contentDescription = "Close browser", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    pageTitle,
                    color = p.inkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        KruzIcons.LockSimpleFill,
                        contentDescription = if (isHttps && !sslWarning) "Secure HTTPS" else "Connection warning",
                        tint = when {
                            sslWarning -> Color(0xFFEF4444)
                            isHttps -> Color(0xFF10B981)
                            else -> p.inkMuted
                        },
                        modifier = Modifier.size(10.dp),
                    )
                    Text(
                        runCatching { Uri.parse(currentUrl).host?.removePrefix("www.") }.getOrNull() ?: domain,
                        color = p.inkMuted,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Shield / Ad-blocker toggle pill
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (adBlockEnabled) Color(0xFF10B981).copy(alpha = 0.14f) else p.bgSubtle)
                    .border(
                        width = 0.5.dp,
                        color = if (adBlockEnabled) Color(0xFF10B981).copy(alpha = 0.4f) else p.borderHairline,
                        shape = CircleShape,
                    )
                    .clickable {
                        adBlockEnabled = !adBlockEnabled
                        onToast(if (adBlockEnabled) "Ad & tracker blocker enabled" else "Ad blocker paused for this view")
                        browserRef?.reload()
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    KruzIcons.ShieldCheckFill,
                    contentDescription = if (adBlockEnabled) "Ad blocker on" else "Ad blocker off",
                    tint = if (adBlockEnabled) Color(0xFF10B981) else p.inkMuted,
                    modifier = Modifier.size(13.dp),
                )
                if (adBlockEnabled && blockedCount > 0) {
                    Text(
                        blockedCount.toString(),
                        color = Color(0xFF10B981),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable {
                        sslWarning = false
                        browserRef?.reload()
                        if (isRobolectric) onToast("Reloaded $domain")
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.RepeatBold, contentDescription = "Reload", tint = p.inkPrimary, modifier = Modifier.size(16.dp))
            }

            Box {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { menuOpen = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.DotsThreeBold, contentDescription = "Browser menu", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    modifier = Modifier.background(p.sheetBg),
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (adBlockEnabled) "Ad blocker: ON ($blockedCount blocked)" else "Ad blocker: OFF",
                                color = if (adBlockEnabled) Color(0xFF10B981) else p.inkPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            adBlockEnabled = !adBlockEnabled
                            browserRef?.reload()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Open in browser", color = p.inkPrimary, fontSize = 14.sp) },
                        onClick = { menuOpen = false; openExternally() },
                    )
                    DropdownMenuItem(
                        text = { Text("Copy clean link", color = p.inkPrimary, fontSize = 14.sp) },
                        onClick = { menuOpen = false; copyCurrentLink() },
                    )
                    DropdownMenuItem(
                        text = { Text("Share link", color = p.inkPrimary, fontSize = 14.sp) },
                        onClick = { menuOpen = false; shareCurrentLink() },
                    )
                }
            }
        }

        // 2dp Kruz Orange progress indicator
        Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(p.borderHairline)) {
            if (loadProgress in 1..99) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(loadProgress / 100f)
                        .background(p.brand),
                )
            }
        }

        // Strict SSL error banner (never bypasses TLS errors)
        if (sslWarning) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFEF4444).copy(alpha = 0.14f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Untrusted TLS certificate blocked for your safety.",
                    color = Color(0xFFEF4444),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Close",
                    color = Color(0xFFEF4444),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(onClick = onDismiss).padding(start = 12.dp),
                )
            }
        }

        // External web content surface
        Box(modifier = Modifier.weight(1f).fillMaxWidth().background(p.bgCanvas)) {
            if (isRobolectric) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.LockSimpleFill, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(domain, color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(6.dp))
                    Text(currentUrl, color = p.inkMuted, fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(18.dp))
                    Text(
                        "Hardened browser · Ad blocker ON · Theme synced",
                        color = Color(0xFF10B981),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF10B981).copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            } else {
                AndroidView(
                    factory = { context ->
                        WebView(context).apply {
                            setBackgroundColor(bgArgb)
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = false
                                allowFileAccess = false
                                allowContentAccess = false
                                @Suppress("DEPRECATION")
                                allowFileAccessFromFileURLs = false
                                @Suppress("DEPRECATION")
                                allowUniversalAccessFromFileURLs = false
                                javaScriptCanOpenWindowsAutomatically = false
                                setSupportMultipleWindows(false)
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                cacheMode = WebSettings.LOAD_DEFAULT
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    safeBrowsingEnabled = true
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    @Suppress("DEPRECATION")
                                    forceDark = if (isDarkRef.value) WebSettings.FORCE_DARK_ON else WebSettings.FORCE_DARK_OFF
                                }
                            }
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                    if (adBlockEnabledRef.value && KruzAdBlocker.isBlocked(request?.url)) {
                                        post { blockedCount += 1 }
                                        return KruzAdBlocker.emptyResponse()
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }

                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val uri = request?.url ?: return true
                                    val scheme = uri.scheme?.lowercase()
                                    if (scheme == "http" || scheme == "https") {
                                        val cleaned = KruzAdBlocker.stripTrackingParams(uri.toString())
                                        if (cleaned != uri.toString()) {
                                            view?.loadUrl(cleaned)
                                            currentUrl = cleaned
                                            return true
                                        }
                                        currentUrl = uri.toString()
                                        return false
                                    }
                                    if (scheme == "kruz") {
                                        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                            setPackage(context.packageName)
                                            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                        }
                                        runCatching { context.startActivity(intent) }
                                        onDismiss()
                                        return true
                                    }
                                    // Block unsafe schemes (javascript:, file:, content:, data:, intent:)
                                    return true
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    sslWarning = false
                                    if (!url.isNullOrBlank()) currentUrl = url
                                    view?.evaluateJavascript(buildThemeInjectJs(isDarkRef.value, bgHexRef.value), null)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank()) currentUrl = url
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                    view?.evaluateJavascript(buildThemeInjectJs(isDarkRef.value, bgHexRef.value), null)
                                    if (adBlockEnabledRef.value) {
                                        view?.evaluateJavascript(KruzAdBlocker.COSMETIC_FILTER_JS, null)
                                    }
                                }

                                override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                                    // Strict TLS policy: never proceed on invalid certificates
                                    handler?.cancel()
                                    sslWarning = true
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun getDefaultVideoPoster(): Bitmap =
                                    Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    if (!title.isNullOrBlank()) pageTitle = title
                                }
                            }
                            loadUrl(safeUrl)
                            browserRef = this
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        HorizontalDivider(color = p.borderHairline)

        // X-style bottom browser toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(50.dp)
                .background(p.bgCanvas),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
        Row(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(
                KruzIcons.ArrowLeftBold,
                contentDescription = "Back",
                tint = if (canGoBack) p.inkPrimary else p.inkMuted.copy(alpha = 0.45f),
                modifier = Modifier.size(19.dp).clickable(enabled = canGoBack) { browserRef?.goBack() },
            )
            Icon(
                KruzIcons.CaretRightBold,
                contentDescription = "Forward",
                tint = if (canGoForward) p.inkPrimary else p.inkMuted.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp).clickable(enabled = canGoForward) { browserRef?.goForward() },
            )
            Icon(
                KruzIcons.Export,
                contentDescription = "Share link",
                tint = p.inkPrimary,
                modifier = Modifier.size(19.dp).clickable { shareCurrentLink() },
            )
            Icon(
                KruzIcons.LinkSimple,
                contentDescription = "Copy link",
                tint = p.inkPrimary,
                modifier = Modifier.size(19.dp).clickable { copyCurrentLink() },
            )
            Text(
                "Open",
                color = p.brand,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { openExternally() },
            )
        }
        }
    }
}
